package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Vertical swipe on the left half = brightness, right half = volume, in TV,
 * Radio and Music.
 */
public final class ClaudeSwipe {
    private static float sx, sy, base, totalDy, totalDx;
    /**
     * True when the last finger-down landed on the TV channel bar (scrolling /
     * tapping there must never count as a double tap).
     */
    public static boolean downInBar;
    private static long downT;
    private static boolean tapPending;
    private static Runnable tapRun;
    private static Runnable barResetRun;
    private static final android.os.Handler TAP_H = new android.os.Handler(android.os.Looper.getMainLooper());
    private static int side; // 1 brightness, 2 volume, 3 channel switch
    private static boolean tracking, active, guideOpenAtDown;
    private static Meter meter;
    private static Runnable hider;

    private static boolean reflInit;
    private static java.lang.reflect.Field fR9a, fU5S, fU5E2, fU5H5, fPgcGuide;
    private static java.lang.reflect.Method mGetVal;

    private static void initRefl() {
        if (reflInit) return;
        reflInit = true;
        try {
            fPgcGuide = Class.forName("com.jio.jioplay.jiotvplustwo.PlayerGestureController").getField("isTvGuideOpen");
        } catch (Throwable ignore) {}
        try {
            Class<?> r9 = Class.forName("J1.R9");
            try { fR9a = r9.getField("a"); } catch (Throwable t) { fR9a = r9.getField("f2680a"); }
        } catch (Throwable ignore) {}
        try {
            Class<?> u5c = Class.forName("J1.U5");
            try { fU5S = u5c.getField("S"); } catch (Throwable ignore) {}
            try { fU5E2 = u5c.getField("E2"); } catch (Throwable ignore) {}
            try { fU5H5 = u5c.getField("H5"); } catch (Throwable ignore) {}
        } catch (Throwable ignore) {}
        try {
            mGetVal = Class.forName("LE4.u0").getMethod("getValue");
        } catch (Throwable ignore) {}
    }

    private static Boolean readFlowBool(Object u5, java.lang.reflect.Field f) {
        if (u5 == null || f == null) return null;
        try {
            Object flow = f.get(u5);
            if (flow == null) return null;
            if (mGetVal == null) mGetVal = flow.getClass().getMethod("getValue");
            Object val = mGetVal.invoke(flow);
            return val instanceof Boolean ? (Boolean) val : null;
        } catch (Throwable ignore) {
            return null;
        }
    }

    /** True on ACTION_DOWN if touch lands inside an Android/Compose scrollable list, rail, or sidebar. */
    private static boolean hasScrollableAt(Activity a, float x, float y) {
        if (a == null || x < 0f || y < 0f) return false;
        try {
            View root = a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (root == null) return false;
            java.util.ArrayDeque<View> q = new java.util.ArrayDeque<View>();
            q.add(root);
            int[] loc = new int[2];
            while (!q.isEmpty()) {
                View v = q.poll();
                if (v == null || v.getVisibility() != View.VISIBLE) continue;
                android.view.accessibility.AccessibilityNodeProvider np = v.getAccessibilityNodeProvider();
                if (np != null) {
                    return scanScrollableNode(np, x, y);
                }
                if (v instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) v;
                    for (int i = 0; i < vg.getChildCount(); i++) {
                        View c = vg.getChildAt(i);
                        if (c == null || c.getVisibility() != View.VISIBLE) continue;
                        c.getLocationOnScreen(loc);
                        if (x >= loc[0] && x <= loc[0] + c.getWidth() && y >= loc[1] && y <= loc[1] + c.getHeight()) {
                            q.add(c);
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static boolean scanScrollableNode(android.view.accessibility.AccessibilityNodeProvider np, float x, float y) {
        try {
            android.view.accessibility.AccessibilityNodeInfo root = np.createAccessibilityNodeInfo(-1);
            if (root == null) return false;
            java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo> q =
                    new java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            q.add(root);
            android.graphics.Rect r = new android.graphics.Rect();
            int steps = 0;
            while (!q.isEmpty() && steps++ < 220) {
                android.view.accessibility.AccessibilityNodeInfo n = q.poll();
                if (n == null) continue;
                boolean matched = false;
                try {
                    if (n.isScrollable()) {
                        n.getBoundsInScreen(r);
                        if (x >= r.left && x <= r.right && y >= r.top && y <= r.bottom) {
                            matched = true;
                        }
                    }
                    if (!matched) {
                        int cc = n.getChildCount();
                        for (int i = 0; i < cc; i++) {
                            android.view.accessibility.AccessibilityNodeInfo ch = n.getChild(i);
                            if (ch != null) {
                                ch.getBoundsInScreen(r);
                                String key = r.left + "," + r.top + "," + r.right + "," + r.bottom + ":" + ch.getClassName() + ":" + ch.getText();
                                if (seen.add(key)) q.add(ch);
                                else ch.recycle();
                            }
                        }
                    }
                } finally {
                    n.recycle();
                }
                if (matched) {
                    while (!q.isEmpty()) q.poll().recycle();
                    return true;
                }
            }
            while (!q.isEmpty()) q.poll().recycle();
        } catch (Throwable ignore) {}
        return false;
    }

    /** True when JioTV native TV Guide (U5.S / E2), Home/Category browse (H5=false), or a scrollable overlay is active. */
    static boolean isJioBrowseOrGuideOpen(Activity a) {
        return isJioBrowseOrGuideOpen(a, -1f, -1f);
    }

    static boolean isJioBrowseOrGuideOpen(Activity a, float x, float y) {
        try {
            if (ClaudeX.isTvGuideOpen() || ClaudeJioGuide.isShowing() || ClaudeX.jioWindowActive() || ClaudeX.homeHold()) {
                return true;
            }
            initRefl();
            if (fPgcGuide != null && fPgcGuide.getBoolean(null)) return true;
            Object u5 = fR9a == null ? null : fR9a.get(null);
            if (u5 != null) {
                if (Boolean.TRUE.equals(readFlowBool(u5, fU5S))) return true;
                if (Boolean.TRUE.equals(readFlowBool(u5, fU5E2))) return true;
                if (Boolean.FALSE.equals(readFlowBool(u5, fU5H5))) return true;
            }
            if (ClaudeMode.cur == 0 && x >= 0f && y >= 0f && hasScrollableAt(a, x, y)) {
                return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    public static boolean handle(Activity a, MotionEvent e) {
        try {
            if (ClaudeJioPad.isShowing()) {
                tracking = false;
                active = false;
                downInBar = false;
                return false;
            }
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                if (tapPending) {               // second tap of a double tap: no single-tap panel
                    TAP_H.removeCallbacks(tapRun);
                    tapPending = false;
                }
                downT = android.os.SystemClock.uptimeMillis();
                tracking = false;
                active = false;
                guideOpenAtDown = ClaudeMode.cur == 0
                        ? isJioBrowseOrGuideOpen(a, e.getRawX(), e.getRawY())
                        : ClaudeX.isTvGuideOpen();
                if (barResetRun != null) {
                    TAP_H.removeCallbacks(barResetRun);
                    barResetRun = null;
                }
                if (guideOpenAtDown) {
                    downInBar = false;
                    return false;
                }
                if (ClaudeSet.showing() || ClaudeForm.showing() || ClaudeHome.showing() || ClaudeYt.showing() || ClaudeJioPad.isShowing())
                    return false; // never inside Settings / forms / Home / YouTube / Login
                downInBar = barHit(e);
                boolean el = eligible(a, e);
                if (!el)
                    return false;
                int w = a.getWindow().getDecorView().getWidth();
                sx = e.getRawX();
                sy = e.getRawY();
                int h0 = a.getWindow().getDecorView().getHeight();
                boolean portrait = h0 > w;
                // keep inner edge inside active touch area while clearing Android's 24dp system edge-back gesture band and TV Guide / Home sidebars
                float dens = a.getResources().getDisplayMetrics().density;
                float sysEdge = Math.round(22f * dens);
                float edge = Math.max(sysEdge + Math.round(44f * dens), Math.min(w * 0.08f, sysEdge + Math.round(64f * dens)));
                boolean middle = sx >= edge && sx <= w - edge;
                if (middle && !(portrait && ClaudeMode.cur >= 3)) return false;      // brightness only on the left edge, volume only on the right edge
                if (!middle && (sx < sysEdge || sx > w - sysEdge)) return false;    // let system edge back gesture work cleanly
                side = middle ? 3 : (sx < edge ? 1 : 2);
                base = side == 1 ? brightness(a) : side == 2 ? volume(a) : 0f;
                totalDy = 0f;
                totalDx = 0f;
                tracking = true;
                return false;
            }
            if (guideOpenAtDown || !tracking) {
                return false;
            }
            if (act == MotionEvent.ACTION_POINTER_DOWN) {
                tracking = false;
                boolean was = active;
                active = false;
                if (was)
                    scheduleHide(a);
                return was;
            }
            View decor = a.getWindow().getDecorView();
            int shortSide = Math.min(decor.getWidth(), decor.getHeight());
            if (act == MotionEvent.ACTION_MOVE) {
                float dy = e.getRawY() - sy, dx = e.getRawX() - sx;
                if (!active && side != 3 && (ClaudeMode.cur == 1 || ClaudeMode.cur == 2) && Math.abs(dx) > shortSide * 0.04f && Math.abs(dx) > Math.abs(dy) * 1.2f) side = 3;      // radio: a swipe sideways changes the station
                if (!active) {
                    float slop = shortSide * 0.025f;
                    if (side == 3) {
                        if (Math.abs(dy) > slop || Math.abs(dx) > slop) {
                            active = true;
                            sy = e.getRawY();
                            sx = e.getRawX();
                            dy = 0;
                            dx = 0;
                            MotionEvent c = MotionEvent.obtain(e);
                            c.setAction(MotionEvent.ACTION_CANCEL);
                            a.getWindow().superDispatchTouchEvent(c);
                            c.recycle();
                        } else {
                            return false;
                        }
                    } else {
                        if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                            active = true;
                            sy = e.getRawY();
                            sx = e.getRawX();
                            dy = 0;
                            MotionEvent c = MotionEvent.obtain(e);
                            c.setAction(MotionEvent.ACTION_CANCEL);
                            a.getWindow().superDispatchTouchEvent(c);
                            c.recycle();
                        } else {
                            if (Math.abs(dx) > slop * 1.5f)
                                tracking = false;
                            return false;
                        }
                    }
                }
                totalDy = dy;
                totalDx = dx;
                if (side == 3)
                    return true;
                float level = clamp(base - dy / (shortSide * 0.6f));
                if (side == 1)
                    setBrightness(a, level);
                else
                    setVolume(a, level);
                show(a, side, side == 1 ? brightness(a) : volume(a));
                return true;
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                boolean was = active;
                tracking = false;
                active = false;
                if (act == MotionEvent.ACTION_CANCEL) {
                    downInBar = false;
                } else if (downInBar) {
                    if (barResetRun != null) TAP_H.removeCallbacks(barResetRun);
                    barResetRun = new Runnable() {
                        @Override public void run() { downInBar = false; }
                    };
                    TAP_H.postDelayed(barResetRun, 400L);
                }
                // a single tap on Jio TV is left to Jio's own controls (Home, Guide, Quality, Channels, Settings at the side)
                if (was && side == 3) {
                    float thresh = shortSide * 0.06f;
                    if (Math.abs(totalDx) > Math.abs(totalDy)) {
                        if (Math.abs(totalDx) > thresh) {
                            ClaudeMode.stepPublic(a, totalDx < 0 ? 1 : -1);
                            return true;
                        }
                    } else {
                        if (Math.abs(totalDy) > thresh) {
                            ClaudeMode.stepPublic(a, totalDy < 0 ? 1 : -1);
                            return true;
                        }
                    }
                }
                if (was)
                    scheduleHide(a);
                return was;
            }
        } catch (Throwable ignore) {
            tracking = false;
            active = false;
        }
        return false;
    }

    private static boolean barHit(MotionEvent e) {
        try {
            View bar = (View) Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar").getField("bar").get(null);
            if (bar == null || bar.getParent() == null)
                return false;
            int[] loc = new int[2];
            bar.getLocationOnScreen(loc);
            float x = e.getRawX(), y = e.getRawY();
            return x >= loc[0] && x <= loc[0] + bar.getWidth() && y >= loc[1] && y <= loc[1] + bar.getHeight();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean eligible(Activity a, MotionEvent e) {
        try {
            if (guideOpenAtDown || isJioBrowseOrGuideOpen(a, e.getRawX(), e.getRawY()))
                return false;
            View decor = a.getWindow().getDecorView();
            float x = e.getRawX(), y = e.getRawY();
            if (ClaudeMode.isGridShowing()) {
                return false;
            }
            if (ClaudeMode.cur != 0) {
                // brightness / volume swipes only on a live TV picture (IPTV, S.TV, Cinema fullscreen) or Radio/Music; never while browsing lists
                boolean cinemaPlay = ClaudeMode.cur == 8 && ClaudeCinema.isPlayingFullscreen();
                if (ClaudeMode.cur != 1 && ClaudeMode.cur != 2 && ClaudeMode.cur != 3 && ClaudeMode.cur != 4 && ClaudeMode.cur != 5 && !cinemaPlay) return false;
                return y < decor.getHeight() * 0.72f; // bubbles + pills live at the bottom
            }
            if (ClaudeX.isLoginScreenNoSync(a))
                return false;
            View bar = (View) Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar").getField("bar").get(null);
            if (bar != null && bar.getParent() != null) {
                int[] loc = new int[2];
                bar.getLocationOnScreen(loc);
                if (x >= loc[0] && x <= loc[0] + bar.getWidth() && y >= loc[1] && y <= loc[1] + bar.getHeight())
                    return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float brightness(Activity a) {
        try {
            float b = a.getWindow().getAttributes().screenBrightness;
            if (b >= 0f)
                return b;
            return Settings.System.getInt(a.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (Throwable t) {
            return 0.5f;
        }
    }

    /** While the app is open the screen keeps one steady brightness: adaptive brightness stops moving it up and down. */
    static void lockBrightness(Activity a) {
        try {
            if (a.getWindow().getAttributes().screenBrightness >= 0f) return;
            float b = -1f;
            try {
                b = Settings.System.getFloat(a.getContentResolver(), "screen_brightness_float");
            } catch (Throwable ignore) {
            }
            if (b < 0f || b > 1f) b = Settings.System.getInt(a.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f;
            setBrightness(a, clamp(b));
        } catch (Throwable ignore) {
        }
    }

    private static void setBrightness(Activity a, float v) {
        Window w = a.getWindow();
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.screenBrightness = Math.max(0.02f, v);
        w.setAttributes(lp);
    }

    private static float volume(Activity a) {
        AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max <= 0 ? 0f : am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max;
    }

    private static void setVolume(Activity a, float v) {
        AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * max), 0);
    }

    private static void show(Activity a, int kind, float level) {
        ClaudeSidePill.show((ViewGroup) a.getWindow().getDecorView(), kind == 1, level);     // the slim edge pill, same everywhere
    }

    private static void scheduleHide(final Activity a) {
        if (meter == null)
            return;
        final Meter m = meter;
        if (hider != null)
            m.removeCallbacks(hider);
        hider = new Runnable() {
            public void run() {
                m.animate().alpha(0f).setDuration(260).start();
            }
        };
        m.postDelayed(hider, 900);
    }

    /**
     * Thin digital level meter hugging the screen edge: a column of LED segments, a
     * small number above and a small icon below.
     */
    private static final class Meter extends View {
        private int kind = 1;
        private float level;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();

        Meter(Context c) {
            super(c);
            setClickable(false);
            setFocusable(false);
        }

        void set(int k, float l) {
            kind = k;
            level = clamp(l);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f;
            int segs = 20;
            float barW = w * 0.34f;
            float top = w * 0.78f, bottom = h - w * 0.78f;
            float gap = (bottom - top) / segs;
            int lit = Math.round(level * segs);
            int c1 = kind == 1 ? 0xFFFFE082 : 0xFFB9F6CA;
            int c2 = kind == 1 ? 0xFFFF8F00 : 0xFF00C853;
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < segs; i++) { // i = 0 is the bottom segment
                float y1 = bottom - i * gap, y0 = y1 - gap * 0.72f;
                rf.set(cx - barW / 2f, y0, cx + barW / 2f, y1);
                boolean on = i < lit;
                if (on) {
                    float t = i / (float) (segs - 1);
                    int col = blend(c2, c1, t);
                    p.setColor(col);
                    p.setShadowLayer(w * 0.12f, 0, 0, col); // soft LED glow
                } else {
                    p.clearShadowLayer();
                    p.setColor(0x33FFFFFF);
                }
                c.drawRoundRect(rf, barW * 0.3f, barW * 0.3f, p);
            }
            p.clearShadowLayer();
            // number above, small digital style
            p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(w * 0.34f);
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(w * 0.08f, 0, w * 0.02f, 0xCC000000);
            c.drawText(String.valueOf(Math.round(level * 100)), cx, w * 0.50f, p);
            p.clearShadowLayer();
            // icon below
            float cy = h - w * 0.40f, s = w * 0.26f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(w * 0.05f);
            p.setColor(0xFFFFFFFF);
            if (kind == 1) {
                c.drawCircle(cx, cy, s * 0.40f, p);
                for (int i = 0; i < 8; i++) {
                    double ang = Math.PI / 4 * i;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    c.drawLine(cx + ca * s * 0.66f, cy + sa * s * 0.66f, cx + ca * s * 0.92f, cy + sa * s * 0.92f, p);
                }
            } else {
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - s * 0.9f, cy - s * 0.3f);
                path.lineTo(cx - s * 0.5f, cy - s * 0.3f);
                path.lineTo(cx - s * 0.05f, cy - s * 0.75f);
                path.lineTo(cx - s * 0.05f, cy + s * 0.75f);
                path.lineTo(cx - s * 0.5f, cy + s * 0.3f);
                path.lineTo(cx - s * 0.9f, cy + s * 0.3f);
                path.close();
                c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                if (level <= 0.001f) {
                    c.drawLine(cx + s * 0.25f, cy - s * 0.35f, cx + s * 0.85f, cy + s * 0.35f, p);
                    c.drawLine(cx + s * 0.85f, cy - s * 0.35f, cx + s * 0.25f, cy + s * 0.35f, p);
                } else {
                    rf.set(cx - s * 0.1f, cy - s * 0.7f, cx + s * 0.9f, cy + s * 0.7f);
                    c.drawArc(rf, -50, 100, false, p);
                }
            }
        }

        private static int blend(int a, int b, float t) {
            int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
            int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
            int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
            return 0xFF000000 | (r << 16) | (g << 8) | bl;
        }
    }
}
