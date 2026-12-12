package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;

/**
 * The S.OTT hand: a mouse pointer for web pages, driven by the remote, that feels like a computer mouse.
 * - The hand is a native layer on top of everything (also over full-screen video), moved every frame: a held arrow
 *   glides and speeds up, letting go stops it at once.
 * - OK is a real tap where the fingertip is (so videos open, a search box gets the keyboard, buttons work as on a phone).
 * - At the screen edge the arrow keeps going as a real swipe: up/down scrolls the page or the list under the hand,
 *   left/right slides the row of thumbnails under the hand (every carousel understands a swipe).
 * - Moving sends real mouse-hover events, so sites show their own hover look.
 */
final class ClaudeHand {
    private ClaudeHand() {}

    /** The site's full-screen view (set by ClaudeWebHub while a video is full screen): taps and swipes go there. */
    static View fullscreen;

    private static HandView view;
    private static WebView wv;
    private static float x = -1, y = -1;
    private static int hx, hy;                    // held direction: -1, 0, 1
    private static long holdStart, lastFrame, lastHover, lastKeyBeatMs;
    private static boolean running;
    private static final long HOLD_DEBOUNCE_MS = 120L;
    private static final long MAX_HOLD_WATCHDOG_MS = 1500L;
    private static final long TAP_GAP_MS = 45L;

    // a swipe in progress (edge scrolling)
    private static boolean dragging;
    private static volatile boolean injectingTouch;
    static boolean isInjectingTouch() { return injectingTouch; }
    private static float dragX, dragY, dragX0, dragY0;
    private static int lastSx, lastSy;
    private static long dragDown;
    private static View dragTarget;
    private static Runnable pendingTapUp;
    private static View pendingTapTarget;
    private static float pendingTapX, pendingTapY;
    private static long pendingTapDownTime;
    private static java.lang.ref.WeakReference<View> focusDecorRef;
    private static android.view.ViewTreeObserver.OnWindowFocusChangeListener focusListener;

    private static float uiScale(Context c) {
        if (c == null) return 1f;
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        return Math.max(0.75f, Math.min(dm.widthPixels, dm.heightPixels) / 1080f);
    }

    /** Arrows and OK for a web page (not YouTube). Returns true when the key was used. */
    static boolean key(final WebView w, KeyEvent e) {
        int k = e.getKeyCode();
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (dx == 0 && dy == 0 && !ok) return false;
        if (e.isCanceled()) {
            clearHoldState();
            return false;
        }
        attach(w);
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            long now = SystemClock.uptimeMillis();
            if (e.getRepeatCount() > 0) {
                // Only keep hold alive if matching active axis; watchdog reset stays cleared
                if ((dx != 0 && dx == hx) || (dy != 0 && dy == hy)) {
                    lastKeyBeatMs = now;
                }
                return true;
            }
            if (dx != 0 || dy != 0) {
                boolean wasIdle = (hx == 0 && hy == 0);
                if (dx != 0) hx = dx;
                if (dy != 0) hy = dy;
                lastKeyBeatMs = now;
                if (wasIdle) holdStart = now;
                // a short press still moves a clear step — or scrolls smoothly if already at screen edge
                float sc0 = uiScale(w.getContext());
                int[] b0 = bounds();
                boolean edgeTap = (dx != 0 && ((dx > 0 && x >= b0[2] - 2) || (dx < 0 && x <= b0[0] + 2)))
                        || (dy != 0 && ((dy > 0 && y >= b0[3] - 2) || (dy < 0 && y <= b0[1] + 2)));
                if (edgeTap) {
                    edgeTapScroll(dx, dy, sc0);
                } else {
                    move(dx * 28f * sc0, dy * 28f * sc0);
                }
                if (!running && view != null) {
                    view.removeCallbacks(startHold);
                    view.postDelayed(startHold, HOLD_DEBOUNCE_MS);
                }
            }
            scheduleAutoHide();
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (dx != 0 && hx == dx) hx = 0;
            if (dy != 0 && hy == dy) hy = 0;
            if (hx == 0 && hy == 0) {
                running = false;
                lastFrame = 0;
                if (view != null) view.removeCallbacks(startHold);
                try { Choreographer.getInstance().removeFrameCallback(frame); } catch (Throwable ignore) {}
                endDrag();
            }
            if (ok) click();
            scheduleAutoHide();
            return true;
        }
        return true;
    }

    private static final Runnable startHold = new Runnable() {
        @Override public void run() {
            if ((hx == 0 && hy == 0) || wv == null || view == null || !wv.isShown() || !wv.hasWindowFocus()
                    || ClaudeSet.showing() || ClaudeForm.showing() || ClaudeHome.showing()) {
                clearHoldState();
                return;
            }
            start();
        }
    };

    private static void clearHoldState() {
        hx = 0;
        hy = 0;
        running = false;
        lastFrame = 0;
        if (view != null) view.removeCallbacks(startHold);
        try { Choreographer.getInstance().removeFrameCallback(frame); } catch (Throwable ignore) {}
        cancelDrag();
    }

    private static final Runnable autoHide = new Runnable() {
        @Override public void run() {
            hide();
        }
    };

    private static void scheduleAutoHide() {
        if (view != null) {
            view.removeCallbacks(autoHide);
            view.postDelayed(autoHide, 6500);
        }
    }

    /** Drops references to the hub's WebView / full-screen view (hub stopped). */
    static void release() {
        hide();
        detachFocusListener();
        wv = null;
        fullscreen = null;
        dragTarget = null;
        if (view != null && view.getParent() instanceof ViewGroup) {
            try { ((ViewGroup) view.getParent()).removeView(view); } catch (Throwable ignore) {}
        }
        view = null;
    }

    /** Hides the hand (S.OTT closed or direct touch interaction). */
    static void hide() {
        if (view != null) {
            view.removeCallbacks(autoHide);
            view.setVisibility(View.GONE);
        }
        clearHoldState();
        cancelPendingTap();
    }

    /** Clears cursor state if it still points to a destroyed popup WebView. */
    static void clearIf(WebView w) {
        if (w != null && wv == w) {
            hide();
            wv = null;
        }
    }

    private static void detachFocusListener() {
        try {
            View prev = focusDecorRef != null ? focusDecorRef.get() : null;
            if (prev != null && focusListener != null) {
                android.view.ViewTreeObserver vto = prev.getViewTreeObserver();
                if (vto != null && vto.isAlive()) vto.removeOnWindowFocusChangeListener(focusListener);
            }
        } catch (Throwable ignore) {}
        focusDecorRef = null;
        focusListener = null;
    }

    // ---- the hand layer

    private static void attach(WebView w) {
        wv = w;
        Context c = w.getContext();
        if (!(c instanceof Activity) && c instanceof android.content.ContextWrapper) {
            Context base = c;
            for (int depth = 0; depth < 8 && base instanceof android.content.ContextWrapper && !(base instanceof Activity); depth++) {
                base = ((android.content.ContextWrapper) base).getBaseContext();
            }
            c = base;
        }
        if (!(c instanceof Activity)) return;
        ViewGroup decor = (ViewGroup) ((Activity) c).getWindow().getDecorView();
        View prevDecor = focusDecorRef != null ? focusDecorRef.get() : null;
        if (prevDecor != decor) {
            detachFocusListener();
            focusListener = new android.view.ViewTreeObserver.OnWindowFocusChangeListener() {
                @Override public void onWindowFocusChanged(boolean hasFocus) {
                    if (!hasFocus) {
                        clearHoldState();
                        cancelPendingTap();
                    }
                }
            };
            try {
                decor.getViewTreeObserver().addOnWindowFocusChangeListener(focusListener);
                focusDecorRef = new java.lang.ref.WeakReference<View>(decor);
            } catch (Throwable ignore) {}
        }
        if (view == null || view.getParent() != decor) {
            if (view != null && view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            view = new HandView(c);
            int s = Math.round(44 * uiScale(c));
            decor.addView(view, new FrameLayout.LayoutParams(s, s));
            view.setElevation(1000f);
        }
        view.setVisibility(View.VISIBLE);
        view.bringToFront();
        if (x < 0) {
            int[] l = new int[2];
            w.getLocationOnScreen(l);
            x = l[0] + w.getWidth() * 0.5f;
            y = l[1] + w.getHeight() * 0.45f;
        }
        place();
    }

    private static View target() {
        return fullscreen != null && fullscreen.isShown() ? fullscreen : wv;
    }

    /** Tip hotspot inside HandView so exact pointer tip sits squarely at (x, y). */
    private static float tipPad() { return view == null ? 0f : view.getWidth() * 0.14f; }

    private static void place() {
        if (view == null) return;
        int dx = 0, dy = 0;
        if (view.getParent() instanceof View) {
            int[] dl = new int[2];
            ((View) view.getParent()).getLocationOnScreen(dl);
            dx = dl[0];
            dy = dl[1];
        }
        float pad = tipPad();
        view.setTranslationX(x - dx - pad);
        view.setTranslationY(y - dy - pad);
    }

    private static int[] bounds() {
        View t = target();
        if (t == null || t.getWidth() <= 0 || t.getHeight() <= 0) return new int[] {0, 0, 1280, 720};
        int[] l = new int[2];
        t.getLocationOnScreen(l);
        int pad = Math.max(8, Math.round(12 * uiScale(t.getContext())));
        return new int[] {l[0] + 6, l[1] + 6, l[0] + t.getWidth() - pad, l[1] + t.getHeight() - pad};
    }

    private static void move(float mx, float my) {
        if (wv == null) return;
        int[] b = bounds();
        x = Math.max(b[0], Math.min(b[2], x + mx));
        y = Math.max(b[1], Math.min(b[3], y + my));
        place();
        hover();
    }

    // ---- frame loop: glide while a key is held

    private static void start() {
        if (running) return;
        running = true;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    private static final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            long now = SystemClock.uptimeMillis();
            boolean watchdogExpired = (now - lastKeyBeatMs > MAX_HOLD_WATCHDOG_MS);
            if ((hx == 0 && hy == 0) || wv == null || view == null || !wv.isShown() || !wv.hasWindowFocus()
                    || ClaudeSet.showing() || ClaudeForm.showing() || ClaudeHome.showing() || watchdogExpired) {
                boolean abortDrag = watchdogExpired || wv == null || !wv.hasWindowFocus();
                hx = hy = 0;
                running = false;
                lastFrame = 0;
                if (abortDrag) cancelDrag(); else endDrag();
                return;
            }
            if (now - holdStart < HOLD_DEBOUNCE_MS) {
                lastFrame = nanos;
                Choreographer.getInstance().postFrameCallback(this);
                return;
            }
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (nanos - lastFrame) / 1e9f);
            lastFrame = nanos;
            float held = (now - holdStart) / 1000f;
            float scale = uiScale(view.getContext());
            // smooth controllable curve: 260..950 px/s
            float v = (260f + 690f * Math.max(0f, Math.min(1f, (held - 0.15f) / 0.9f))) * scale;
            int[] b = bounds();
            boolean atX = (hx > 0 && x >= b[2] - 1) || (hx < 0 && x <= b[0] + 1);
            boolean atY = (hy > 0 && y >= b[3] - 1) || (hy < 0 && y <= b[1] + 1);
            if ((hx != 0 && atX) || (hy != 0 && atY)) {
                // at the edge: keep going as a swipe of what is under the hand
                float sv = (1200f + 1800f * Math.max(0f, Math.min(1f, held / 1.0f))) * scale;
                swipe(atX ? hx : 0, atY ? hy : 0, sv * dt);
                if (!atX && hx != 0) move(hx * v * dt, 0);
                if (!atY && hy != 0) move(0, hy * v * dt);
            } else {
                endDrag();
                move(hx * v * dt, hy * v * dt);
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    // ---- real touch input into the page

    private static void touch(View t, int action, float sx, float sy, long down) {
        touchAt(t, action, sx, sy, down, SystemClock.uptimeMillis());
    }

    private static void touchAt(View t, int action, float sx, float sy, long down, long eventTime) {
        if (t == null) return;
        int[] l = new int[2];
        t.getLocationOnScreen(l);
        boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0;
        pp[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = sx - l[0];
        pc[0].y = sy - l[1];
        pc[0].pressure = end ? 0f : 1.0f;
        pc[0].size = end ? 0f : 0.08f;
        pc[0].touchMajor = end ? 0f : 14f;
        pc[0].touchMinor = end ? 0f : 14f;
        MotionEvent ev = MotionEvent.obtain(down, eventTime, action, 1, pp, pc, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        injectingTouch = true;
        try { t.dispatchTouchEvent(ev); } catch (Throwable ignore) {} finally { injectingTouch = false; }
        ev.recycle();
    }

    /** One step of an edge swipe: the content moves the way the arrow points (the finger moves the other way). */
    private static void swipe(int sx, int sy, float dist) {
        View t = target();
        int[] b = bounds();
        if (!dragging || dragTarget != t) {
            endDrag();
            dragging = true;
            dragTarget = t;
            dragDown = SystemClock.uptimeMillis();
            // start the finger a little inside the screen, on the row / list under the hand
            dragX = sx > 0 ? b[2] - 40 : sx < 0 ? b[0] + 40 : x;
            dragY = sy > 0 ? b[3] - 40 : sy < 0 ? b[1] + 40 : y;
            dragX0 = dragX;
            dragY0 = dragY;
            touch(t, MotionEvent.ACTION_DOWN, dragX, dragY, dragDown);
        }
        lastSx = sx;
        lastSy = sy;
        dragX -= sx * dist;
        dragY -= sy * dist;
        touch(t, MotionEvent.ACTION_MOVE, dragX, dragY, dragDown);
        // the finger reached the other side: lift (a smooth fling) and start again
        float spanX = (b[2] - b[0]) * 0.75f, spanY = (b[3] - b[1]) * 0.7f;
        if ((sx != 0 && Math.abs((sx > 0 ? b[2] - 40 : b[0] + 40) - dragX) > spanX)
                || (sy != 0 && Math.abs((sy > 0 ? b[3] - 40 : b[1] + 40) - dragY) > spanY)) {
            endDrag();
        }
    }

    private static void cancelDrag() {
        if (!dragging) return;
        dragging = false;
        if (dragTarget != null) {
            touchAt(dragTarget, MotionEvent.ACTION_CANCEL, dragX, dragY, dragDown, Math.max(dragDown + 1L, SystemClock.uptimeMillis()));
        }
        dragTarget = null;
    }

    private static void endDrag() {
        if (!dragging) return;
        dragging = false;
        if (dragTarget != null) {
            // a swipe must never look like a tap: a short one (one press at the edge) is carried on to a clear swipe
            float min = 140f * uiScale(dragTarget.getContext());
            float done = Math.abs(dragX - dragX0) + Math.abs(dragY - dragY0);
            long tNow = SystemClock.uptimeMillis();
            if (done < min) {
                for (int i = 1; i <= 4; i++) {
                    dragX = dragX0 - lastSx * min * i / 4f;
                    dragY = dragY0 - lastSy * min * i / 4f;
                    touchAt(dragTarget, MotionEvent.ACTION_MOVE, dragX, dragY, dragDown, tNow + i * 12L);
                }
                tNow += 60L;
            }
            // End with ACTION_UP after a >min drag so carousels (e.g. Hotstar/Swiper) commit the slide instead of snapping back on ACTION_CANCEL
            touchAt(dragTarget, MotionEvent.ACTION_UP, dragX, dragY, dragDown, tNow);
        }
        dragTarget = null;
    }

    /** Single D-pad press while already at a screen edge dispatches a smooth wheel scroll + fallback swipe. */
    private static void edgeTapScroll(int sx, int sy, float sc) {
        View t = target();
        if (t == null) return;
        int[] l = new int[2];
        t.getLocationOnScreen(l);
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0;
        pp[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = x - l[0];
        pc[0].y = y - l[1];
        pc[0].setAxisValue(MotionEvent.AXIS_VSCROLL, -sy * 3.2f);
        pc[0].setAxisValue(MotionEvent.AXIS_HSCROLL, sx * 3.2f);
        boolean scrolled = false;
        MotionEvent wheel = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, pp, pc, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try { scrolled = t.dispatchGenericMotionEvent(wheel); } catch (Throwable ignore) {}
        wheel.recycle();
        if (!scrolled || sx != 0) {
            int[] b = bounds();
            float x0 = sx > 0 ? b[2] - 48 * sc : sx < 0 ? b[0] + 48 * sc : x;
            float y0 = sy > 0 ? b[3] - 48 * sc : sy < 0 ? b[1] + 48 * sc : y;
            float dist = 240f * sc;
            touchAt(t, MotionEvent.ACTION_DOWN, x0, y0, now, now);
            for (int i = 1; i <= 4; i++) {
                touchAt(t, MotionEvent.ACTION_MOVE, x0 - sx * dist * i / 4f, y0 - sy * dist * i / 4f, now, now + i * 12L);
            }
            touchAt(t, MotionEvent.ACTION_UP, x0 - sx * dist, y0 - sy * dist, now, now + 60L);
        }
    }

    private static void hoverAt(int action) {
        View t = target();
        if (t == null) return;
        int[] l = new int[2];
        t.getLocationOnScreen(l);
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0;
        pp[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = x - l[0];
        pc[0].y = y - l[1];
        MotionEvent ev = MotionEvent.obtain(now, now, action, 1, pp, pc, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try { t.dispatchGenericMotionEvent(ev); } catch (Throwable ignore) {}
        ev.recycle();
    }

    /** A real mouse hover where the pointer tip is, so sites trigger hover states cleanly. */
    private static void hover() {
        long now = SystemClock.uptimeMillis();
        if (now - lastHover < 32) return;
        lastHover = now;
        hoverAt(MotionEvent.ACTION_HOVER_MOVE);
    }

    /** OK: instant crisp tap directly under the pointer tip (zero JS round-trip lag). */
    private static void click() {
        if (wv == null) return;
        final HandView hv = view;
        if (hv != null) {
            hv.animate().scaleX(0.84f).scaleY(0.84f).setDuration(60).withEndAction(new Runnable() {
                @Override public void run() { hv.animate().scaleX(1f).scaleY(1f).setDuration(110).start(); }
            }).start();
            hv.ripple();
        }
        hoverAt(MotionEvent.ACTION_HOVER_EXIT);
        final View t = target();
        if (t != null) tap(t);
    }

    private static void cancelPendingTap() {
        if (pendingTapUp != null && pendingTapTarget != null) {
            pendingTapTarget.removeCallbacks(pendingTapUp);
            touchAt(pendingTapTarget, MotionEvent.ACTION_CANCEL, pendingTapX, pendingTapY, pendingTapDownTime,
                    Math.max(pendingTapDownTime + 1L, SystemClock.uptimeMillis()));
        }
        pendingTapUp = null;
        pendingTapTarget = null;
    }

    private static void flushPendingTapUp() {
        if (pendingTapUp != null && pendingTapTarget != null) {
            pendingTapTarget.removeCallbacks(pendingTapUp);
            touchAt(pendingTapTarget, MotionEvent.ACTION_UP, pendingTapX, pendingTapY, pendingTapDownTime,
                    Math.max(pendingTapDownTime + TAP_GAP_MS, SystemClock.uptimeMillis()));
        }
        pendingTapUp = null;
        pendingTapTarget = null;
    }

    private static void tap(final View t) {
        flushPendingTapUp();
        final long d = SystemClock.uptimeMillis();
        final float tx = x, ty = y;
        touchAt(t, MotionEvent.ACTION_DOWN, tx, ty, d, d);
        pendingTapTarget = t;
        pendingTapX = tx;
        pendingTapY = ty;
        pendingTapDownTime = d;
        pendingTapUp = new Runnable() {
            @Override public void run() {
                pendingTapUp = null;
                pendingTapTarget = null;
                if (!t.isAttachedToWindow()) return;
                long upTime = Math.max(d + TAP_GAP_MS, SystemClock.uptimeMillis());
                touchAt(t, MotionEvent.ACTION_UP, tx, ty, d, upTime);
                final WebView wv = ClaudeHand.wv;
                if (t == wv && wv != null) {
                    // a text box got the focus: the keyboard comes up (some pages focus it a moment later)
                    wv.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (!wv.isAttachedToWindow()) return;
                            wv.evaluateJavascript("(function(){var a=document.activeElement;return a&&(a.tagName==='TEXTAREA'||a.isContentEditable||(a.tagName==='INPUT'&&!/^(button|submit|checkbox|radio|range|image|reset|file|color)$/i.test(a.type||'')))?'kbd':'';})()",
                                    new android.webkit.ValueCallback<String>() {
                                        @Override public void onReceiveValue(String r) { if (r != null && r.contains("kbd") && wv.isAttachedToWindow()) ClaudeWebNav.showKeyboard(wv); }
                                    });
                        }
                    }, 300);
                }
            }
        };
        if (!t.postDelayed(pendingTapUp, TAP_GAP_MS)) {
            pendingTapUp.run();
        }
    }

    // ---- modern sleek crystal pointer cursor

    static final class HandView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
                shadow = new Paint(Paint.ANTI_ALIAS_FLAG), shine = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path pointer = new Path();
        private float rip = -1f;
        private int lastW;

        HandView(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_HARDWARE, null);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setStrokeCap(Paint.Cap.ROUND);
            shadow.setStyle(Paint.Style.STROKE);
            shadow.setStrokeJoin(Paint.Join.ROUND);
            shadow.setStrokeCap(Paint.Cap.ROUND);
            ring.setStyle(Paint.Style.STROKE);
            setClickable(false);
            setFocusable(false);
        }

        @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            if (!hasWindowFocus) {
                clearHoldState();
                cancelPendingTap();
            }
        }

        @Override protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility != View.VISIBLE) {
                clearHoldState();
            }
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            clearHoldState();
            cancelPendingTap();
        }

        void ripple() {
            rip = 0f;
            invalidate();
        }

        private void build(float w) {
            float p = w * 0.14f;
            pointer.reset();
            pointer.moveTo(p, p);
            pointer.lineTo(w * 0.80f, w * 0.42f);
            pointer.lineTo(w * 0.51f, w * 0.52f);
            pointer.lineTo(w * 0.40f, w * 0.82f);
            pointer.close();
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth();
            if (w <= 0) return;
            if (wv == null || !wv.isShown()) {
                setVisibility(View.GONE);
                return;
            }
            if (lastW != (int) w) {
                lastW = (int) w;
                build(w);
            }
            float u = w / 32f;
            float tipX = w * 0.14f, tipY = w * 0.14f;
            // Subtle dark halo behind pointer so it stays 100% crisp over bright white AND pitch-black sites
            shadow.setStrokeWidth(3.6f * u);
            shadow.setColor(0xaa040814);
            cv.save();
            cv.translate(0.8f * u, 1.2f * u);
            cv.drawPath(pointer, shadow);
            cv.restore();
            // Sleek frosted white -> cyan-ice crystal body
            fill.setShader(new LinearGradient(tipX, tipY, w * 0.78f, w * 0.78f,
                    new int[] {0xffffffff, 0xffe0f2fe, 0xff38bdf8},
                    new float[] {0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            cv.drawPath(pointer, fill);
            fill.setShader(null);
            // Crisp specular top sheen inside chevron
            shine.setShader(new LinearGradient(tipX, tipY, w * 0.55f, w * 0.55f,
                    0x99ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
            cv.save();
            cv.clipPath(pointer);
            cv.drawRect(0, 0, w * 0.65f, w * 0.52f, shine);
            cv.restore();
            shine.setShader(null);
            // Crisp luminous border
            line.setStrokeWidth(1.5f * u);
            line.setColor(0xf2ffffff);
            cv.drawPath(pointer, line);
            // Precision cyan pinpoint at hotspot tip
            fill.setColor(0xff00f5ff);
            cv.drawCircle(tipX, tipY, 1.4f * u, fill);
            // Click ripple expanding cleanly from pointer tip
            if (rip >= 0f) {
                ring.setStrokeWidth(1.8f * u);
                ring.setColor((Math.round(230 * (1f - rip)) << 24) | 0x0022d3ee);
                cv.drawCircle(tipX, tipY, (2.2f + 9.5f * rip) * u, ring);
                rip += 0.10f;
                if (rip <= 1f) postInvalidateDelayed(16);
                else rip = -1f;
            }
        }
    }
}
