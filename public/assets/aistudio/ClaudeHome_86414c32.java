package com.jio.jioplay.jiotvplustwo;



import android.animation.ObjectAnimator;

import android.app.Activity;

import android.graphics.Color;

import android.graphics.Typeface;

import android.graphics.drawable.GradientDrawable;

import android.os.Handler;

import android.os.Looper;

import android.util.DisplayMetrics;

import android.view.Gravity;

import android.view.KeyEvent;

import android.view.View;

import android.view.ViewGroup;

import android.view.animation.AccelerateInterpolator;

import android.view.animation.LinearInterpolator;

import android.view.animation.OvershootInterpolator;

import android.widget.FrameLayout;

import android.widget.ImageView;

import android.widget.LinearLayout;

import android.widget.TextView;



import java.util.ArrayList;

import java.util.Collections;

import java.util.List;



/** Start screen: four 3D round tiles over a live picture. Same layout on phone, tablet and TV. */

public final class ClaudeHome {

    private ClaudeHome() {}



    private static FrameLayout view;
    private static java.lang.ref.WeakReference<Activity> actRef;

    public static Activity getActivity() {
        return actRef != null ? actRef.get() : (view != null && view.getContext() instanceof Activity ? (Activity) view.getContext() : null);
    }

    private static boolean started;

    private static final Handler H = new Handler(Looper.getMainLooper());

    private static final List<ObjectAnimator> LOOPS = new ArrayList<ObjectAnimator>();

    private static ClaudeIntro intro;

    public static final List<View> homeTiles = new ArrayList<View>();
    public static int selectedTileIndex = 0;
    public static View cornerMenuRef;
    public static ClaudeCornerGear gearRef;
    private static ClaudeWheel wheelRef;
    private static ClaudePills pillsRef;
    private static final List<View> topBarViews = new ArrayList<View>();
    private static final List<View> bottomBarViews = new ArrayList<View>();
    private static View widgetModal;
    private static Runnable homeTickRef, musicTickRef;
    private static Runnable orientTick;
    private static Runnable weatherCbRef, festCbRef, sportsCbRef;
    private static int lastBottomIdx = Integer.MAX_VALUE;

    static void stopLoops() {
        started = false;
        if (orientTick != null) { H.removeCallbacks(orientTick); orientTick = null; }
        if (homeTickRef != null) { H.removeCallbacks(homeTickRef); homeTickRef = null; }
        if (musicTickRef != null) { H.removeCallbacks(musicTickRef); }
        if (barAnim != null) { barAnim.cancel(); barAnim = null; }
        if (homeRing != null) { homeRing.stop(); }
        H.removeCallbacksAndMessages(null);
    }

    static void bringVisible(Activity a) {
        if (view != null) {
            if (view.getVisibility() != View.VISIBLE) view.setVisibility(View.VISIBLE);
            view.setAlpha(1f);
            view.bringToFront();
            if (ClaudeSet.showing()) ClaudeSet.keepModalOnTopAndLocked(a);
        }
    }

    private static boolean isChildOrSelf(View v, View anc) {
        for (View c = v; c != null; ) {
            if (c == anc) return true;
            android.view.ViewParent p = c.getParent();
            c = p instanceof View ? (View) p : null;
        }
        return false;
    }

    static void focusWheel() {
        if (!showing() || wheelRef == null || homeTiles.isEmpty()) return;
        for (View v : topBarViews) {
            if (v != null && v.hasFocus()) v.clearFocus();
        }
        for (View v : bottomBarViews) {
            if (v != null && v.hasFocus()) v.clearFocus();
        }
        updateTileFocus(lastWheelIdx, false);
    }

    static void resumeLoops(final Activity a) {
        if (!showing() || view == null || a == null || a.isFinishing() || a.isDestroyed()) return;
        started = true;
        bringVisible(a);
        ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
        if (orientTick == null) {
            orientTick = new Runnable() {
                @Override public void run() {
                    if (!ClaudeLife.visible || a.isFinishing() || a.isDestroyed()) { orientTick = null; return; }
                    try {
                        if (!ClaudeYt.isPortraitRequested() && a.getRequestedOrientation() != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
                            a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    } catch (Throwable ignore) {}
                    H.postDelayed(this, 2000);
                }
            };
            H.post(orientTick);
        }
        if (homeTickRef == null && weatherCbRef != null) {
            homeTickRef = new Runnable() {
                @Override public void run() {
                    if (!ClaudeLife.visible || !showing() || view == null) { homeTickRef = null; return; }
                    if (weatherCbRef != null) { try { weatherCbRef.run(); } catch (Throwable ignore) {} }
                    H.postDelayed(this, 1000L);
                }
            };
            H.post(homeTickRef);
        }
        if (musicTickRef != null) {
            H.removeCallbacks(musicTickRef);
            H.post(musicTickRef);
        }
        if (!ClaudeSet.showing() && !ClaudeJioGuide.isShowing()) {
            if (pillsRef != null) pillsRef.animate(true);
            View cur = a.getCurrentFocus();
            boolean valid = cur != null && ((wheelRef != null && isChildOrSelf(cur, wheelRef))
                    || topBarViews.contains(cur)
                    || bottomBarViews.contains(cur));
            if (!valid) focusWheel();
        }
    }

    static void trimCaches() {
        if (!showing() || !ClaudeLife.visible) {
            LOGOS.clear();
            ClaudeWheel.clearCache();
            TINT_CACHE.clear();
            tintCacheW = 0;
            tintCacheH = 0;
            barRingFg = null;
            if (!showing()) {
                barTiles = null;
                barTileLefts = null;
                barHsv = null;
                barSeen = null;
                barPendingRetry = null;
                barSlidUp = null;
                barFxSet.clear();
                barFxNow.clear();
            }
        }
        try { ClaudeSet.trimCaches(); } catch (Throwable ignore) {}
        try { ClaudeCornerFrame.clearCache(); } catch (Throwable ignore) {}
    }

    private static boolean isJioChannelBarOpen() {
        try {
            Class<?> cb = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar");
            return cb.getField("bar").get(null) != null;
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static boolean isJioTvGuideOpen() {
        try {
            if (Class.forName("com.jio.jioplay.jiotvplustwo.PlayerGestureController").getField("isTvGuideOpen").getBoolean(null)) return true;
        } catch (Throwable ignore) {}
        try {
            Class<?> r9 = Class.forName("J1.R9");
            Object u5;
            try { u5 = r9.getField("a").get(null); } catch (Throwable t) { u5 = r9.getField("f2680a").get(null); }
            if (u5 != null) {
                Object e2 = u5.getClass().getField("E2").get(u5);
                if (e2 != null && Boolean.TRUE.equals(e2.getClass().getMethod("getValue").invoke(e2))) return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }
    static int lastWheelIdx = 0;
    /** Which TILES entry each place on the wheel shows (odd ring: one repeated card, four on each side). */
    private static int[] posToTile;
    private static View tintView, tintView2;
    private static boolean tintFront;

    public static void clearTileFocus() {
        if (wheelRef != null) {
            if (selectedTileIndex >= 0 && selectedTileIndex < homeTiles.size()) {
                lastWheelIdx = selectedTileIndex;
                homeTiles.get(selectedTileIndex).setSelected(false);
            }
            selectedTileIndex = -1;
            return;
        }
        if (homeRing != null) homeRing.setVisibility(View.GONE);
        if (selectedTileIndex >= 0 && selectedTileIndex < homeTiles.size()) {
            View prev = homeTiles.get(selectedTileIndex);
            if (prev != null) {
                try { prev.setElevation(0f); } catch (Throwable ignore) {}
                prev.animate().cancel();
                            prev.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                prev.setSelected(false);
            }
        }
        selectedTileIndex = -1;
    }



    // tile -> {name, unused, unused, brand kind, target mode, shows the neon "+", shows "free" under it}

    private static final Object[][] TILES = {

        {"IPTV", "", 0, ClaudeLogo.IPTV, 5, true, false, new int[] {0xff6a45ff, 0xff1f8bff}},

        {"Jio TV", "", 0, -1, 0, true, false, new int[] {0xffff3550, 0xffc00028}},

        {"S.OTT", "", 0, ClaudeLogo.S_OTT, 11, true, false, new int[] {0xfff59e0b, 0xffd97706}},

        {"S.MUSIC", "", 0, ClaudeLogo.S_ONLINE_MUSIC, 12, true, false, new int[] {0xff10b981, 0xff065f46}},

        {"YT TV", "", 0, ClaudeLogo.YOUTUBE, 7, true, true, new int[] {0xffff2a2a, 0xffb91c1c}},

        {"Music Player+", "", 0, ClaudeLogo.OFFLINE_MUSIC, 9, true, true, new int[] {0xff06b6d4, 0xff0e7490}},

        {"Video Player+", "", 0, ClaudeLogo.OFFLINE_VIDEO, 10, true, true, new int[] {0xff8b5cf6, 0xff6d28d9}},

        {"Radio & Music", "", 0, ClaudeLogo.RADIO, 1, true, true, new int[] {0xff18c29a, 0xff9a45f5}},

        {"S.TV", "", 0, ClaudeLogo.STV, 4, true, true, new int[] {0xff1e88ff, 0xffff9f1c}},

    };



    public static boolean showing() {

        return view != null && view.getParent() != null;

    }



    private static void setWindowCrystalBg(Activity a) {
        if (a == null || a.getWindow() == null) return;
        try {
            a.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            a.overridePendingTransition(0, 0);
        } catch (Throwable ignore) {}
    }

    /** Called once from MainActivity.onCreate: the app opens on Home, not on Jio TV. */

    public static void launch(final Activity a) {
        setWindowCrystalBg(a);
        if (a == null) return;
        Activity prevAct = actRef != null ? actRef.get() : null;
        if (started && prevAct == a && !a.isFinishing() && !a.isDestroyed()) return;
        actRef = new java.lang.ref.WeakReference<Activity>(a);
        started = true;
        ClaudeLife.register(a);

        final Activity act = a;
        if (orientTick != null) H.removeCallbacks(orientTick);
        orientTick = new Runnable() {                // the app always runs sideways (either landscape), never upright; Jio's own code may change it, so it is set again and again
            @Override public void run() {
                try {
                    if (!ClaudeLife.visible || act.isFinishing() || act.isDestroyed()) { orientTick = null; return; }
                    if (!ClaudeYt.isPortraitRequested() && act.getRequestedOrientation() != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
                        act.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                } catch (Throwable ignore) {
                }
                H.postDelayed(this, 2000);
            }
        };
        H.post(orientTick);

        if (!a.isFinishing()) {
            show(a);
        }

        // Defer non-UI-critical warmups slightly after Frame 1 renders so opening S.TV+ shows zero black frame.
        H.post(new Runnable() {
            @Override public void run() {
                if (act.isFinishing() || act.isDestroyed()) return;
                try { ClaudeYt.prewarm(act); } catch (Throwable ignore) {}
                try { ClaudeMode.initLogosAsync(act); } catch (Throwable ignore) {}
                try { ClaudeMode.askNotif(act); } catch (Throwable ignore) {}
                try { ClaudeAutoTest.register(act); } catch (Throwable ignore) {}
                try { ClaudeSwipe.lockBrightness(act); } catch (Throwable ignore) {}
            }
        });
    }

    /** Called by ClaudeLife.onActivityDestroyed when the active MainActivity truly exits. */
    public static void onMainDestroyed(Activity a) {
        Activity curAct = actRef != null ? actRef.get() : null;
        if (curAct == null || a == null || curAct == a) {
            stopLoops();
            started = false;
            if (a != null && curAct == a) {
                hide(a);
                actRef = null;
            }
        }
    }

    /** Called from MainActivity.onNewIntent on singleTask Launcher relaunch to restore Home when not cleanly active. */
    public static void onNewMainIntent(Activity a, android.content.Intent intent) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        actRef = new java.lang.ref.WeakReference<Activity>(a);
        setWindowCrystalBg(a);
        String act = intent != null ? intent.getAction() : null;
        boolean hasDeepLink = android.content.Intent.ACTION_VIEW.equals(act)
                || android.content.Intent.ACTION_SEARCH.equals(act)
                || (intent != null && intent.getData() != null);
        if (hasDeepLink) return;
        boolean isLauncherRelaunch = intent == null
                || android.content.Intent.ACTION_MAIN.equals(act)
                || intent.hasCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER)
                || intent.hasCategory(android.content.Intent.CATEGORY_LAUNCHER);
        if (!isLauncherRelaunch) return;
        if (showing()) {
            started = true;
            bringVisible(a);
            resumeLoops(a);
            if (!ClaudeSet.showing()) focusWheel();
            return;
        }
        if (!ClaudeYt.showing() && (!started || ClaudeMode.cur <= 0)) {
            started = true;
            show(a);
        }
    }



    public static void updateTileFocus(final int newIdx, final boolean animate) {
        if (homeTiles == null || homeTiles.isEmpty()) return;
        if (wheelRef != null) {                      // the wheel turns to the tile; it does the sizing itself
            int n = homeTiles.size(), idx = ((newIdx % n) + n) % n;
            if (selectedTileIndex >= 0 && selectedTileIndex < n && selectedTileIndex != idx) homeTiles.get(selectedTileIndex).setSelected(false);
            selectedTileIndex = idx;
            lastWheelIdx = idx;
            View c = homeTiles.get(idx);
            c.setSelected(true);
            c.requestFocus();
            wheelRef.moveTo(idx, animate);
            tintFor(idx);
            return;
        }
        final int targetIdx = Math.max(0, Math.min(newIdx, homeTiles.size() - 1));
        final int prevIdx = selectedTileIndex;
        selectedTileIndex = targetIdx;

        H.post(new Runnable() {
            @Override
            public void run() {
                if (prevIdx >= 0 && prevIdx < homeTiles.size() && prevIdx != targetIdx) {
                    View prev = homeTiles.get(prevIdx);
                    if (prev != null) {
                        try { prev.setElevation(0f); } catch (Throwable ignore) {}
                        if (animate) {
                            prev.animate().cancel();
                            prev.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                        } else {
                            prev.setScaleX(1.0f);
                            prev.setScaleY(1.0f);
                        }
                        prev.setSelected(false);
                    }
                }
                View cur = homeTiles.get(targetIdx);
                if (cur != null) {
                    // DO NOT call cur.bringToFront(): it changes LinearLayout child order and rearranges tiles!
                    try { cur.setElevation(25f); } catch (Throwable ignore) {}
                    if (animate) {             // launcher-style springy grow
                        cur.animate().cancel();
                        cur.animate().scaleX(1.16f).scaleY(1.16f).setDuration(180)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
                    } else {
                        cur.setScaleX(1.16f);
                        cur.setScaleY(1.16f);
                    }
                    cur.setSelected(true);
                    cur.requestFocus();
                    moveRing(cur);

                    // Scroll to ensure tile is completely in view
                    if (cur.getParent() != null && cur.getParent().getParent() instanceof ViewGroup) {
                        ViewGroup parent = (ViewGroup) cur.getParent().getParent();
                        if (parent.getParent() instanceof android.widget.ScrollView) {
                            android.widget.ScrollView sv = (android.widget.ScrollView) parent.getParent();
                            int top = cur.getTop();
                            if (cur.getParent() instanceof View) {
                                top += ((View) cur.getParent()).getTop();
                            }
                            sv.smoothScrollTo(0, Math.max(0, top - 80));
                        }
                    }
                }
            }
        });
    }

    // ---- Launcher-style glide: one highlight frame springs from pill to pill (same motion as the TV launcher)
    private static HomeRing homeRing;

    private static void moveRing(final View tile) {
        if (view == null || tile == null) return;
        if (homeRing == null || homeRing.getParent() != view) {
            homeRing = new HomeRing(tile.getContext());
            view.addView(homeRing, new FrameLayout.LayoutParams(-1, -1));
        }
        final HomeRing ring = homeRing;
        ring.setVisibility(View.VISIBLE);
        Runnable go = new Runnable() {
            @Override public void run() {
                if (tile.getWidth() == 0 || !tile.isAttachedToWindow()) return;
                int[] p = new int[2];
                tile.getLocationInWindow(p);
                int[] q = new int[2];
                ring.getLocationInWindow(q);
                float w = tile.getWidth() * 1.16f, h = tile.getHeight() * 1.16f;
                float cx = p[0] - q[0] + tile.getWidth() * tile.getScaleX() / 2f;
                float cy = p[1] - q[1] + tile.getHeight() * tile.getScaleY() / 2f;
                ring.glideTo(cx - w / 2f, cy - h / 2f, w, h);
            }
        };
        tile.post(go);
        tile.postDelayed(go, 260);              // again once the pill finished growing and the page finished scrolling
    }

    private static final class HomeRing extends View {
        private final android.graphics.Paint stroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint glowOuter = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint glowInner = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        private float fx, fy, fw, fh, tx, ty, tw, th;
        private boolean placed;
        private android.animation.ValueAnimator an;

        HomeRing(android.content.Context c) {
            super(c);
            setClickable(false);
            setFocusable(false);
            float sw = 5f * c.getResources().getDisplayMetrics().density;
            glowOuter.setStyle(android.graphics.Paint.Style.STROKE);
            glowOuter.setStrokeWidth(sw * 2.6f);
            glowOuter.setColor(0x2822d3ee);
            glowInner.setStyle(android.graphics.Paint.Style.STROKE);
            glowInner.setStrokeWidth(sw * 1.6f);
            glowInner.setColor(0x5822d3ee);
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
            stroke.setStrokeWidth(sw);
            stroke.setColor(0xff22d3ee);
            fill.setColor(0x1a22d3ee);
        }

        void stop() {
            if (an != null) { an.cancel(); an = null; }
        }

        void glideTo(float x, float y, float w, float h) {
            if (placed && Math.abs(x - tx) < 2 && Math.abs(y - ty) < 2 && Math.abs(w - tw) < 2) return;
            fx = r.left; fy = r.top; fw = r.width(); fh = r.height();
            tx = x; ty = y; tw = w; th = h;
            if (!placed) { fx = tx; fy = ty; fw = tw; fh = th; placed = true; r.set(tx, ty, tx + tw, ty + th); invalidate(); return; }
            if (an != null) an.cancel();
            an = android.animation.ValueAnimator.ofFloat(0f, 1f);
            an.setDuration(520);
            an.setInterpolator(new android.animation.TimeInterpolator() {
                @Override public float getInterpolation(float t) {      // damped spring: a small overshoot, then rest
                    return (float) (1.0 - Math.exp(-6.5 * t) * Math.cos(10.0 * t));
                }
            });
            an.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                    float k = (Float) a.getAnimatedValue();
                    float x2 = fx + (tx - fx) * k, y2 = fy + (ty - fy) * k, w2 = fw + (tw - fw) * k, h2 = fh + (th - fh) * k;
                    r.set(x2, y2, x2 + Math.max(10f, w2), y2 + Math.max(10f, h2));
                    invalidate();
                }
            });
            an.start();
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            if (!placed || r.width() < 20) return;
            float rad = Math.min(r.width(), r.height()) * 0.12f;
            cv.drawRoundRect(r, rad, rad, fill);
            cv.drawRoundRect(r, rad, rad, glowOuter);
            cv.drawRoundRect(r, rad, rad, glowInner);
            cv.drawRoundRect(r, rad, rad, stroke);
        }
    }
    /** Back key & TV Remote Navigation handling. */

    // ---- Menu from anywhere: press OK three times quickly, LEFT three times, or REWIND three times (every pill, also YouTube and Jio TV)
    private static final long DOUBLE_MS = 450;
    private static long lastOkMs, lastRightMs;
    private static int streakKey, streakCount;
    private static int swallowUp = -1;

    private static int lastTintIdx = -1;
    private static final android.util.SparseArray<android.graphics.drawable.Drawable[]> TINT_CACHE =
            new android.util.SparseArray<android.graphics.drawable.Drawable[]>();
    private static int tintCacheW, tintCacheH;

    private static android.graphics.drawable.Drawable cachedPremiumBg(int color, int w, int h, int slot) {
        if (w <= 0 || h <= 0) return ClaudePills.premiumBg(color, Math.max(1, w), Math.max(1, h));
        if (w != tintCacheW || h != tintCacheH) {
            TINT_CACHE.clear();
            tintCacheW = w;
            tintCacheH = h;
        }
        android.graphics.drawable.Drawable[] pair = TINT_CACHE.get(color);
        if (pair == null) {
            pair = new android.graphics.drawable.Drawable[2];
            TINT_CACHE.put(color, pair);
        }
        int s = slot & 1;
        if (pair[s] == null) {
            pair[s] = ClaudePills.premiumBg(color, w, h);
        }
        return pair[s];
    }

    private static boolean wheelMoving = false;
    private static int pendingTintIdx = -1;
    private static final Runnable PENDING_TINT_RUN = new Runnable() {
        @Override public void run() {
            if (wheelMoving) return;
            int pi = pendingTintIdx;
            if (pi >= 0) {
                pendingTintIdx = -1;
                tintFor(pi);
            }
        }
    };

    /** Fade the whole Home background to the colour of this tile (the colour of its logo card): two full-screen layers cross-fade. */
    private static void tintFor(int idx) {
        if (posToTile != null && idx >= 0 && idx < posToTile.length) idx = posToTile[idx];   // ring place -> TILES entry
        if (tintView == null || tintView2 == null || idx < 0 || idx >= TILES.length) return;
        View curView = tintFront ? tintView : tintView2;
        if (idx == lastTintIdx && curView.getAlpha() >= 0.99f && curView.getBackground() != null) return;
        lastTintIdx = idx;
        int c = tileColor[idx] != 0 ? tileColor[idx] : ((int[]) TILES[idx][7])[0];
        final int slot = tintFront ? 1 : 0;
        final View in = tintFront ? tintView2 : tintView, out = tintFront ? tintView : tintView2;
        tintFront = !tintFront;
        android.util.DisplayMetrics pdm = in.getResources().getDisplayMetrics();
        in.setBackground(cachedPremiumBg(c, pdm.widthPixels, pdm.heightPixels, slot));     // cached gradient per tile color & layer slot
        in.animate().cancel();
        out.animate().cancel();
        in.setAlpha(0f);
        in.animate().alpha(1f).setDuration(380).start();
        out.animate().alpha(0f).setDuration(380).start();
    }

    /** One tile round the wheel (Left / Right; a held key keeps turning it). */
    private static void wheelStep(int dir) {
        if (wheelRef == null) return;
        wheelRef.step(dir);
        int s = wheelRef.selected();
        tintFor(s);
        if (selectedTileIndex >= 0 && selectedTileIndex < homeTiles.size() && selectedTileIndex != s) homeTiles.get(selectedTileIndex).setSelected(false);
        selectedTileIndex = s;
        lastWheelIdx = s;
        View c = homeTiles.get(s);
        c.setSelected(true);
        c.requestFocus();
    }

    private static boolean isOk(int k) {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private static boolean jioBarOpen() {
        try {
            return Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar").getField("bar").get(null) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean typing(Activity a) {
        try {
            if (ClaudeForm.showing()) return true;
            View f = a.getCurrentFocus();
            return f instanceof android.widget.EditText;
        } catch (Throwable t) {
            return false;
        }
    }

    static void openMenuHere(Activity a) {
        ClaudeSet.section = ClaudeYt.showing() ? "YT"
                : showing() ? "HOME"
                : ClaudeMode.cur == 5 ? "IPTV"
                : (ClaudeMode.cur == 3 || ClaudeMode.cur == 4) ? "STV"
                : (ClaudeMode.cur == 1 || ClaudeMode.cur == 2) ? "RADIO"
                : ClaudeMode.cur == 8 ? "CINEMA"
                : ClaudeMode.cur == 9 ? "OFFMUSIC"
                : ClaudeMode.cur == 10 ? "OFFVIDEO"
                : ClaudeMode.cur == 11 ? "OTT"
                : ClaudeMode.cur == 12 ? "OMUSIC"
                : ClaudeMode.cur == 0 ? "JIO"
                : "";
        if (!ClaudeSet.showing()) ClaudeSet.show(a);
    }

    private static long lastJioOk;

    private static boolean menuGesture(Activity a, KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (k == swallowUp) { swallowUp = -1; return true; }
            return false;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0) return false;
        if (typing(a)) return false;
        long now = e.getEventTime();
        boolean ok = isOk(k), left = k == KeyEvent.KEYCODE_DPAD_LEFT, rew = k == KeyEvent.KEYCODE_MEDIA_REWIND, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (ClaudeMode.cur == 0 && !showing() && !ClaudeYt.showing() && ClaudeX.onLoginScreen(a)) return false;
        boolean jioPlayer = ClaudeMode.cur == 0 && !showing() && !ClaudeYt.showing() && !ClaudeX.onLoginScreen(a);
        boolean bar = jioPlayer && jioBarOpen();
        // the menu: OK pressed FOUR times quickly, in every section (each section shows its own menu). This is counted
        // before the double-OK actions, so the fourth press always opens the menu.
        if (ok) {
            okRun = (now - lastOkMs < DOUBLE_MS) ? okRun + 1 : 1;
            lastOkMs = now;
            if (okRun >= 4) {
                okRun = 0;
                lastOkMs = 0;
                lastJioOk = 0;
                swallowUp = k;
                if (jioPlayer && jioBarOpen()) ClaudeX.toggleBarFromKey(a);      // the channel bar the double OKs opened goes away
                openMenuHere(a);
                return true;
            }
        } else {
            okRun = 0;
        }
        // Jio TV: OK twice quickly = all channels (and again = away), like the double tap of the tablet
        if (ok && jioPlayer) {
            if (now - lastJioOk < DOUBLE_MS) {
                lastJioOk = 0;
                swallowUp = k;
                ClaudeX.toggleBarFromKey(a);
                H.postDelayed(new Runnable() { @Override public void run() { barOpened(); } }, 350);
                return true;
            }
            lastJioOk = now;
        }
        // Jio TV: RIGHT twice quickly = channel list (like the double tap on the picture)
        if (right && jioPlayer && !bar && now - lastRightMs < DOUBLE_MS) {
            lastRightMs = 0;
            swallowUp = k;
            ClaudeX.toggleBarFromKey(a);
            return true;
        }
        lastRightMs = right ? now : 0;
        // (the old "Left / OK / Rewind three times" menu is gone: OK four times is the one way now)
        return false;
    }

    private static int okRun = 0;

    /**
     * Home root that throttles redraws while nobody touches the remote: 3 s after the last key every redraw request from
     * the pills / wheel / tints is collected and passed on at most twice a second, so looping animations drop to 2 fps
     * (same look, slower frames only when idle). Any key passes the pending redraw on at once and full speed resumes.
     */
    static final class IdleRoot extends FrameLayout {
        private boolean pending;
        private final java.util.ArrayList<View> pc = new java.util.ArrayList<View>(), pt = new java.util.ArrayList<View>();
        IdleRoot(android.content.Context c) { super(c); }
        private static boolean idle() {
            if (wheelMoving || ClaudeSet.showing()) return false;
            return android.os.SystemClock.uptimeMillis() - ClaudeLife.lastInput > 3000;
        }
        private final Runnable flush = new Runnable() {
            @Override public void run() {
                pending = false;
                for (int i = 0; i < pc.size(); i++) {
                    View c = pc.get(i);
                    if (c.getParent() == IdleRoot.this) { try { IdleRoot.super.onDescendantInvalidated(c, pt.get(i)); } catch (Throwable t) { invalidate(); } }
                }
                pc.clear(); pt.clear();
            }
        };
        void wake() { if (pending) { removeCallbacks(flush); flush.run(); } }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
            ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
            wake();
            if (ClaudeSet.showing() || ClaudeJioGuide.isShowing()) {
                if (wheelRef != null) wheelRef.cancelTouch();
                if (ev != null && ev.getActionMasked() != android.view.MotionEvent.ACTION_CANCEL) {
                    android.view.MotionEvent cancel = android.view.MotionEvent.obtain(ev);
                    cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
                return false;
            }
            return super.dispatchTouchEvent(ev);
        }
        private static boolean isSmoothAnimView(View v) {
            return v != null && (Boolean.TRUE.equals(v.getTag(0x7f0a0ffe)) || "SkyArt".equals(v.getClass().getSimpleName()));
        }
        @Override public void onDescendantInvalidated(View child, View target) {
            if (!idle() || isSmoothAnimView(target) || (child != null && Boolean.TRUE.equals(child.getTag(0x7f0a0ffe)))) {
                super.onDescendantInvalidated(child, target);
                return;
            }
            if (!pc.contains(child)) { pc.add(child); pt.add(target); }
            if (!pending) { pending = true; postDelayed(flush, 500); }
        }
        @Override protected void onDetachedFromWindow() { removeCallbacks(flush); pending = false; pc.clear(); pt.clear(); super.onDetachedFromWindow(); }
    }

    /** True for dedicated remote TV Settings hardware keys (TCL Gear 4077/scan 233, SETTINGS 176, 83, 308). */
    public static boolean isTvSettingsKey(android.view.KeyEvent e) {
        if (e == null) return false;
        int kc = e.getKeyCode();
        return kc == 4077
                || kc == KeyEvent.KEYCODE_SETTINGS
                || kc == 83
                || kc == 308
                || e.getScanCode() == 233;
    }

    /** Dismisses transient Home/Menu overlays without exiting the active mode and opens Android TV System Settings. */
    public static boolean openTvSettings(final Activity a) {
        final Activity act = a != null ? a : getActivity();
        if (act == null) return false;
        try { closeWidgetModal(); } catch (Throwable ignore) {}
        try { if (pillsRef != null) pillsRef.closeOverlay(); } catch (Throwable ignore) {}
        try { if (ClaudeSet.showing()) ClaudeSet.close(act); } catch (Throwable ignore) {}
        try {
            android.content.Intent intent = new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                            | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
            act.startActivity(intent);
            return true;
        } catch (Throwable t) {
            try { android.widget.Toast.makeText(act, "Unable to open TV Settings", android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable ignore) {}
            return false;
        }
    }

    private static boolean handleTvSettingsKey(Activity a, android.view.KeyEvent e) {
        if (!ClaudeTv.is(a) || !isTvSettingsKey(e)) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) return true;
        if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
            openTvSettings(a);
        }
        return true;
    }

    /** Attaches global TV Settings key handling to any Dialog window whose Window.Callback bypasses MainActivity. */
    public static void attachTvSettingsKey(final android.app.Dialog d, final Activity a) {
        if (d == null) return;
        d.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() {
            @Override public boolean onKey(android.content.DialogInterface dialog, int keyCode, android.view.KeyEvent event) {
                Activity host = a != null ? a : getActivity();
                if (handleTvSettingsKey(host, event)) return true;
                return false;
            }
        });
    }

    public static boolean key(Activity a, KeyEvent e) {
        ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
        if (view instanceof IdleRoot) ((IdleRoot) view).wake();
        int vk = e.getKeyCode();
        // Volume & Home keys go straight to Android / TV Launcher's single VolumePill bar (no duplicate in-app volume bar)
        if (vk == KeyEvent.KEYCODE_VOLUME_UP || vk == KeyEvent.KEYCODE_VOLUME_DOWN || vk == KeyEvent.KEYCODE_VOLUME_MUTE || vk == KeyEvent.KEYCODE_HOME) {
            return false;
        }
        if (handleTvSettingsKey(a, e)) return true;
        if (ClaudeForm.showing() && e.getKeyCode() != KeyEvent.KEYCODE_BACK && e.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;      // a form has the remote: its fields and buttons get every key, nothing behind it
        if (ClaudeX.handleLoginKey(a, e)) return true;

        if (e.getAction() == KeyEvent.ACTION_UP && e.getKeyCode() == swallowUp) {   // release of the press that opened the menu
            swallowUp = -1;
            return true;
        }

        // Music Player+ / Video Player+: holding OK on a folder, song or video = its file menu (Play, Rename, Move,
        // Copy, Hide, Delete, Properties). Caught here because the key never reaches the card's own listener.
        // the focus can be parked on a full-screen container after a section switch: the first key brings it to the first card
        if ((ClaudeMode.cur == 9 || ClaudeMode.cur == 10) && !ClaudeSet.showing() && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            int k0 = e.getKeyCode();
            boolean nav = isOk(k0) || k0 == KeyEvent.KEYCODE_DPAD_UP || k0 == KeyEvent.KEYCODE_DPAD_DOWN || k0 == KeyEvent.KEYCODE_DPAD_LEFT || k0 == KeyEvent.KEYCODE_DPAD_RIGHT;
            View f0 = a.getCurrentFocus();
            android.util.DisplayMetrics dm0 = a.getResources().getDisplayMetrics();
            boolean parked = f0 == null || (f0 instanceof ViewGroup && !f0.isLongClickable() && f0.getWidth() >= dm0.widthPixels * 0.9f && f0.getHeight() >= dm0.heightPixels * 0.9f);
            if (nav && parked) {
                View t = firstLongClickable(a.getWindow().getDecorView());
                if (t == null) t = ClaudeKeyNav.firstFocusable(a.getWindow().getDecorView());
                if (t != null) {
                    t.requestFocus();
                    if (isOk(k0)) swallowUp = k0;          // this press only brought the focus; holding it on still opens the menu
                    return true;
                }
            }
        }
        if ((ClaudeMode.cur == 9 || ClaudeMode.cur == 10) && isOk(e.getKeyCode()) && e.getAction() == KeyEvent.ACTION_DOWN) {
            // its release went to the pop-up: a fresh press must not lose its own release
            if (e.getRepeatCount() == 0 && swallowUp == e.getKeyCode()) swallowUp = -1;
            if (e.getRepeatCount() == 1) {
                View f = a.getCurrentFocus();
                if (f != null && f.isLongClickable()) {
                    f.cancelLongPress();
                    f.setPressed(false);
                    swallowUp = e.getKeyCode();
                    f.performLongClick();
                    return true;
                }
            } else if (e.getRepeatCount() > 1 && swallowUp == e.getKeyCode()) {
                return true;
            }
        }

        if (ClaudeSet.showing()) {
            return ClaudeSet.handleKey(a, e);
        }

        if (menuGesture(a, e)) return true;

        if (ClaudeYt.showing()) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                // short press: back inside YouTube (at its home it asks to exit); hold BACK: straight to S.TV Home
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 3) {
                    swallowUp = KeyEvent.KEYCODE_BACK;      // its release must not minimise the app from Home
                    ClaudeYt.forceClose(a);
                    show(a);
                } else if (e.getAction() == KeyEvent.ACTION_UP) {
                    ClaudeYt.back(a);
                }
                return true;
            }
            if (ClaudeYt.handleRemoteKey(a, e)) return true;
        }

        if (showing()) {
            if (pillsRef != null && pillsRef.dispatch(e)) return true;
            int code = e.getKeyCode();
            int action = e.getAction();

            if (widgetModal != null && widgetModal.getParent() != null) {
                if (code == KeyEvent.KEYCODE_BACK && action == KeyEvent.ACTION_UP) {
                    closeWidgetModal();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BACK && action == KeyEvent.ACTION_DOWN) return true;
                return false; // let modal buttons handle D-Pad
            }

            if (pillsRef != null && pillsRef.hasFocus()) {
                View pf = a.getCurrentFocus();
                if (action == KeyEvent.ACTION_DOWN) {
                    if (isOk(code) && e.getRepeatCount() == 0 && pf != null && pf.isClickable()) {
                        pf.performClick();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && code == KeyEvent.KEYCODE_SETTINGS)) {
                        openMenuHere(a);
                        return true;
                    }
                } else if (action == KeyEvent.ACTION_UP && isOk(code)) {
                    return true;
                }
                if (code != KeyEvent.KEYCODE_BACK) return true;
            }

            if (action == KeyEvent.ACTION_DOWN) {
                View f = a.getCurrentFocus();
                int ti = topBarViews.indexOf(f);
                int bi = bottomBarViews.indexOf(f);
                if (ti >= 0) {
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT && ti > 0) {
                        topBarViews.get(ti - 1).requestFocus();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT && ti < topBarViews.size() - 1) {
                        topBarViews.get(ti + 1).requestFocus();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                        updateTileFocus(lastWheelIdx, true);
                        return true;
                    }
                    if (isOk(code) && e.getRepeatCount() == 0) {
                        f.performClick();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && code == KeyEvent.KEYCODE_SETTINGS)) {
                        openMenuHere(a);
                        return true;
                    }
                    return code != KeyEvent.KEYCODE_BACK;
                }
                if (bi >= 0) {
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT && bi > 0) {
                        lastBottomIdx = bi - 1;
                        bottomBarViews.get(lastBottomIdx).requestFocus();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT && bi < bottomBarViews.size() - 1) {
                        lastBottomIdx = bi + 1;
                        bottomBarViews.get(lastBottomIdx).requestFocus();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_DPAD_UP) {
                        updateTileFocus(lastWheelIdx, true);
                        return true;
                    }
                    if (isOk(code) && e.getRepeatCount() == 0) {
                        f.performClick();
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && code == KeyEvent.KEYCODE_SETTINGS)) {
                        openMenuHere(a);
                        return true;
                    }
                    return code != KeyEvent.KEYCODE_BACK;
                }

                if (wheelRef != null) {
                    if (selectedTileIndex < 0 && (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_LEFT
                            || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP || isOk(code))) {
                        updateTileFocus(lastWheelIdx, false);
                        if (isOk(code)) return true;
                    }
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { wheelStep(1); return true; }
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT) { wheelStep(-1); return true; }
                    if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                        if (!bottomBarViews.isEmpty()) {
                            clearTileFocus();
                            int bIdx = Math.max(0, Math.min(lastBottomIdx, bottomBarViews.size() - 1));
                            lastBottomIdx = bIdx;
                            bottomBarViews.get(bIdx).requestFocus();
                        }
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_DPAD_UP) {
                        if (pillsRef != null) {
                            clearTileFocus();
                            pillsRef.focusTop();
                        } else if (!topBarViews.isEmpty()) {
                            clearTileFocus();
                            topBarViews.get(0).requestFocus();
                        }
                        return true;
                    }
                    if (isOk(code) && e.getRepeatCount() == 0) {
                        if (selectedTileIndex >= 0 && selectedTileIndex < homeTiles.size()) {
                            homeTiles.get(selectedTileIndex).performClick();
                        }
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && code == KeyEvent.KEYCODE_SETTINGS)) {
                        openMenuHere(a);
                        return true;
                    }
                }
            } else if (action == KeyEvent.ACTION_UP) {
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (widgetModal != null && widgetModal.getParent() != null) {
                        closeWidgetModal();
                        return true;
                    }
                    if (pillsRef != null && pillsRef.overlayOpen()) {
                        pillsRef.closeOverlay();
                        return true;
                    }
                    if (!ClaudeSet.justClosed()) a.moveTaskToBack(true);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_LEFT
                        || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP
                        || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                        || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                        || code == KeyEvent.KEYCODE_MENU
                        || (!ClaudeTv.is(a) && code == KeyEvent.KEYCODE_SETTINGS)) {
                    return true;
                }
            }
        }

        if (ClaudeMode.cur == 0 && !showing()) {
            int k = e.getKeyCode();
            boolean barOpen = isJioChannelBarOpen();
            boolean guideOpen = isJioTvGuideOpen();

            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (!barOpen) {
                    if (k == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && k == KeyEvent.KEYCODE_SETTINGS)) {
                        openMenuHere(a);
                        return true;
                    }
                    if (!guideOpen && !ClaudeX.onLoginScreen(a) && (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN)) {
                        ClaudeX.stepChannel(a, k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1);
                        return true;
                    }
                    if (!guideOpen && !ClaudeX.onLoginScreen(a) && (k == KeyEvent.KEYCODE_GUIDE || k == KeyEvent.KEYCODE_INFO)) {
                        ClaudeX.toggleBarFromKey(a);
                        return true;
                    }
                } else {
                    if (k == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && k == KeyEvent.KEYCODE_SETTINGS)) {
                        ClaudeSet.show(a);
                        return true;
                    }
                    if (!guideOpen && !ClaudeX.onLoginScreen(a) && (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN)) {
                        ClaudeX.stepChannel(a, k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1);
                        return true;
                    }
                    if (k == KeyEvent.KEYCODE_BACK) return true;
                    if (barKey(e)) return true;
                }
            } else if (barOpen && e.getAction() == KeyEvent.ACTION_UP && isBarNavKey(k)) {
                View curBar = jioBar();
                if (curBar == null || curBar.getTag(0x7f0b0070) == null) return true; // handled on key-down for legacy bar
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                if (k == KeyEvent.KEYCODE_BACK) {
                    if (barOpen) {
                        ClaudeX.toggleBarFromKey(a);
                        return true;
                    }
                    if (guideOpen) return false;
                    if (ClaudeJioPad.handleBack(a)) {
                        ClaudeX.cancelPromptLogin();
                        return true;
                    }
                    if (ClaudeX.isNativeLoginOpen()) {
                        ClaudeX.cancelPromptLogin();
                        ClaudeX.closeNativeLogin(a);
                        show(a);
                        return true;
                    }
                    boolean handledBack = false;          // B9: a channel picked in JioTV's guide: Back returns to JioTV's own screen
                    try { handledBack = ClaudeX.handleJioBack(a); } catch (Throwable ignoreBack) {}
                    if (!handledBack) show(a);
                    return true;
                }
            }
        }

        if (ClaudeMode.cur == 11 && !showing() && !ClaudeYt.showing() && ClaudeOtt.handleKey(e)) return true;      // S.OTT app pages: remote moves through them
        if (ClaudeMode.cur == 12 && !showing() && !ClaudeYt.showing() && ClaudeOnlineMusic.handleKey(e)) return true; // S.Music app pages

        if (ClaudeMode.onRemoteKey(a, e)) return true;

        if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return false;

        boolean up = e.getAction() == KeyEvent.ACTION_UP;

        if (ClaudeForm.showing()) {

            if (up) ClaudeForm.closeCurrent();

            return true;

        }

        if (ClaudeSet.showing()) {

            if (up) ClaudeSet.back(a);

            return true;

        }

        if (ClaudeYt.showing()) {

            if (up) ClaudeYt.back(a);

            return true;

        }

        if (showing() && pillsRef != null && pillsRef.overlayOpen()) {

            if (up) pillsRef.closeOverlay();

            return true;

        }

        if (showing()) {

            if (up && !ClaudeSet.justClosed()) a.moveTaskToBack(true);                    // Back on Home minimises the app

            return true;

        }

        if (ClaudeMode.cur == 8 && e.getKeyCode() == KeyEvent.KEYCODE_BACK && ClaudeCinema.handleBack(a, up)) return true;

        if (ClaudeMode.cur == 5 && ClaudeMode.iptvBackToGrid(a, up)) return true;

        if (ClaudeMode.cur == 9 && ClaudeOfflineMusic.handleBack(a, up)) return true;

        if (ClaudeMode.cur == 10 && ClaudeOfflineVideo.handleBack(a, up)) return true;

        if (ClaudeMode.cur == 11 && ClaudeOtt.handleBack(a, up)) return true;

        if (ClaudeMode.cur == 12 && ClaudeOnlineMusic.handleBack(a, up)) return true;

        if (ClaudeMode.cur == 0) {

            try {

                if (Class.forName("com.jio.jioplay.jiotvplustwo.PlayerGestureController").getField("isTvGuideOpen").getBoolean(null)) return false;

            } catch (Throwable ignore) {

            }

            if (ClaudeJioPad.handleBack(a)) {
                if (up) ClaudeX.cancelPromptLogin();
                return true;
            }

            if (ClaudeX.isNativeLoginOpen()) {
                if (up) {
                    ClaudeX.cancelPromptLogin();
                    ClaudeX.closeNativeLogin(a);
                    show(a);
                }
                return true;
            }

            if (up) {          // B9: Back after a channel picked in JioTV's guide returns to JioTV's own screen, else our home
                boolean handledBack = false;
                try { handledBack = ClaudeX.handleJioBack(a); } catch (Throwable ignoreBack) {}
                if (!handledBack) show(a);
            }

            return true;

        }

        if (ClaudeMode.cur != 0) {

            if (up) {
                if (ClaudeMode.cur == 9) {
                    try { ClaudeMode.removeLayer(a); } catch (Throwable ignore) {}
                } else {
                    try { ClaudeMode.stopAudio(); } catch (Throwable ignore) {}
                }
                show(a);
            }

            return true;

        }

        return false;

    }



    /** Direct back callback for Android gesture navigation. */

    public static boolean backPressed(Activity a) {

        if (ClaudeForm.showing()) {

            ClaudeForm.closeCurrent();

            return true;

        }

        if (ClaudeSet.showing()) {

            ClaudeSet.back(a);

            return true;

        }

        if (ClaudeYt.showing()) {
            ClaudeYt.back(a);
            return true;
        }

        if (showing()) {
            if (widgetModal != null && widgetModal.getParent() != null) {
                closeWidgetModal();
                return true;
            }
            if (pillsRef != null && pillsRef.overlayOpen()) {
                pillsRef.closeOverlay();
                return true;
            }
            if (!ClaudeSet.justClosed()) a.moveTaskToBack(true);
            return true;
        }


        if (ClaudeMode.cur == 8 && ClaudeCinema.handleBack(a, true)) return true;

        if (ClaudeMode.cur == 0) {
            if (ClaudeX.takeNativeBack()) return false;   // menu "JioTV+ Home": this one Back runs JioTV's own flow
            if (isJioChannelBarOpen()) {
                ClaudeX.toggleBarFromKey(a);
                return true;
            }
            if (isJioTvGuideOpen()) return false;
            if (ClaudeJioPad.handleBack(a)) {
                ClaudeX.cancelPromptLogin();
                return true;
            }
            if (ClaudeX.isNativeLoginOpen()) {
                ClaudeX.cancelPromptLogin();
                ClaudeX.closeNativeLogin(a);
                show(a);
                return true;
            }
            // B9: a channel picked in JioTV's guide / category window: Back returns to JioTV's own previous screen; the plain
            // live player still goes to our home (ClaudeX.handleJioBack decides, and shows the home itself otherwise)
            try { return ClaudeX.handleJioBack(a); } catch (Throwable ignoreBack) {}
            show(a);
            return true;
        }

        if (ClaudeMode.cur == 5 && ClaudeMode.iptvGridBackHome(a)) return true;
        if (ClaudeMode.cur == 5 && ClaudeMode.iptvBackToGrid(a, true)) return true;

        if (ClaudeMode.cur == 9 && ClaudeOfflineMusic.handleBack(a, true)) return true;
        if (ClaudeMode.cur == 10 && ClaudeOfflineVideo.handleBack(a, true)) return true;

        if (ClaudeMode.cur == 11 && ClaudeOtt.handleBack(a, true)) return true;

        if (ClaudeMode.cur == 12 && ClaudeOnlineMusic.handleBack(a, true)) return true;

        if (ClaudeMode.cur != 0) {

            if (ClaudeMode.cur == 9) {
                try { ClaudeMode.removeLayer(a); } catch (Throwable ignore) {}
            } else {
                ClaudeMode.stopAudio();
                ClaudeVideo.stop();
            }

            show(a);

            return true;

        }

        return false;

    }



    private static boolean splashDone;
    private static boolean rebuilding;



    /** Opening: the gold S.TV+ logo flies in while channel logos stream out behind it, like Jio TV's own opening. */

    private static void splash(final Activity a) {

        if (splashDone) return;

        splashDone = true;

        final ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();

        final FrameLayout sp = new FrameLayout(a);

        sp.setBackgroundColor(0x00000000);       // nothing of its own behind the intro, so its fade shows Home directly

        sp.setClickable(true);


        final StvIntro iv = new StvIntro(a);
        sp.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        decor.addView(sp, new FrameLayout.LayoutParams(-1, -1));
        sp.bringToFront();
        iv.onFirst = new Runnable() { @Override public void run() { H.postDelayed(new Runnable() {
            @Override public void run() {
                sp.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    @Override public void run() {
                        try {
                            decor.removeView(sp);
                        } catch (Throwable ignore) {
                        }
                    }
                }).start();
            }
        }, StvIntro.TOTAL); } };

    }



    /** The first visible card that has a long-press menu (offline players' folders / videos). */
    private static View firstLongClickable(View v) {
        if (v == null || !v.isShown()) return null;
        if (v.isLongClickable() && v.isFocusable() && v.getWidth() > 0) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = firstLongClickable(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    // ---- Jio TV channel bar: remote navigation (it had none, so the arrows moved Jio's banner behind it)
    private static int barIdx = -1;
    private static View barSeen = null;

    private static boolean isBarNavKey(int k) {
        return k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private static void collectTiles(View v, java.util.List<View> out) {
        if (v == null || v.getVisibility() != View.VISIBLE) return;
        if (v.isClickable() && v.getWidth() > 0) { out.add(v); return; }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTiles(g.getChildAt(i), out);
        }
    }

    // ---- Jio channel bar as the launcher's wheel: the middle channel big and straight, the ones beside it smaller and
    //      turned towards it; the chosen channel always glides to the middle (round pills stay round)
    private static java.util.List<View> barTiles;
    private static int[] barTileLefts;
    private static android.widget.HorizontalScrollView barHsv;
    private static final java.util.HashSet<View> barFxSet = new java.util.HashSet<View>();
    private static final java.util.HashSet<View> barFxNow = new java.util.HashSet<View>();
    private static android.animation.ValueAnimator barAnim;
    private static float barSpacing = 0f;
    private static java.lang.reflect.Field barPosField;
    private static android.graphics.drawable.Drawable barRingFg;
    private static int barRingW, barRingH;
    private static long lastBarKeyMs;
    private static View barPendingRetry;
    private static View barSlidUp;

    private static View jioBar() {
        try {
            return (View) Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar").getField("bar").get(null);
        } catch (Throwable t) { return null; }
    }

    private static void setBarPosField(int idx) {
        try {
            if (barPosField == null) {
                barPosField = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar").getField("pos");
            }
            barPosField.setInt(null, idx);
        } catch (Throwable ignore) {}
    }

    private static android.graphics.drawable.Drawable barRingDrawable(View v) {
        int w = v.getWidth(), h = v.getHeight();
        if (barRingFg != null && w == barRingW && h == barRingH) return barRingFg;
        barRingW = w;
        barRingH = h;
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(Math.max(8, w / 20), 0xff22d3ee);
        ring.setColor(0x1822d3ee);
        barRingFg = new android.graphics.drawable.InsetDrawable(ring, 0, 0, 0, Math.max(0, h - w));
        return barRingFg;
    }

    private static float leftIn(View v, View anc) {
        float x = 0;
        View c = v;
        while (c != null && c != anc) {
            x += c.getLeft();
            android.view.ViewParent p = c.getParent();
            c = p instanceof View ? (View) p : null;
        }
        return x;
    }

    private static float tileLeftInBar(int idx) {
        if (barTileLefts != null && idx >= 0 && idx < barTileLefts.length) {
            int cached = barTileLefts[idx];
            if (cached >= 0) return cached;
        }
        if (barTiles == null || idx < 0 || idx >= barTiles.size() || barHsv == null) return 0f;
        int lx = Math.round(leftIn(barTiles.get(idx), barHsv));
        if (barTileLefts != null && idx < barTileLefts.length && barTiles.get(idx).getWidth() > 0) {
            barTileLefts[idx] = lx;
        }
        return lx;
    }

    /** Finds the bar's tiles and its scroller once laid out cleanly (never locks barSeen on 0-width tiles). */
    private static boolean barPrep(final View bar) {
        if (bar == null) return false;
        if (bar == barSeen && barTiles != null && !barTiles.isEmpty()
                && barTiles.get(0).getWidth() > 0 && barSpacing > 0f) {
            return true;
        }
        java.util.List<View> tiles = new java.util.ArrayList<View>();
        collectTiles(bar, tiles);
        if (tiles.isEmpty() || tiles.get(0).getWidth() <= 0) {
            if (barPendingRetry != bar) {
                barPendingRetry = bar;
                bar.post(new Runnable() {
                    @Override public void run() {
                        barPendingRetry = null;
                        if (bar == jioBar() && bar.isAttachedToWindow()) barOpened();
                    }
                });
            }
            return false;
        }
        barTiles = tiles;
        barHsv = null;
        for (android.view.ViewParent p = tiles.get(0).getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof android.widget.HorizontalScrollView) { barHsv = (android.widget.HorizontalScrollView) p; break; }
            if (p == bar) break;
        }
        if (bar instanceof android.widget.HorizontalScrollView && barHsv == null) barHsv = (android.widget.HorizontalScrollView) bar;
        barTileLefts = new int[tiles.size()];
        java.util.Arrays.fill(barTileLefts, -1);
        if (barHsv != null) {
            for (int i = 0; i < tiles.size(); i++) {
                if (tiles.get(i).getWidth() > 0) barTileLefts[i] = Math.round(leftIn(tiles.get(i), barHsv));
            }
        }
        barSpacing = tiles.size() > 1 && barHsv != null ? tileLeftInBar(1) - tileLeftInBar(0) : 0f;
        if (barHsv == null || barSpacing <= 0f) return false;

        barSeen = bar;
        barIdx = -1;
        barFxSet.clear();
        barFxNow.clear();
        // Unclip parents (including bar.getParent()) so parabolic center arch (-28dp) and 1.14x focus scale never clip
        View stopAnc = bar.getParent() instanceof View ? (View) bar.getParent() : bar;
        for (View p = tiles.get(0); p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p instanceof ViewGroup) {
                ((ViewGroup) p).setClipChildren(false);
                ((ViewGroup) p).setClipToPadding(false);
            }
            if (p == stopAnc) break;
        }
        final android.widget.HorizontalScrollView hsv = barHsv;
        if (!Boolean.TRUE.equals(hsv.getTag(0x7f0b0060))) {
            hsv.setTag(0x7f0b0060, Boolean.TRUE);
            hsv.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
                @Override public void onScrollChanged() {
                    if (hsv == barHsv && hsv.isAttachedToWindow()) {
                        lastSx = hsv.getScrollX();
                        barFx();
                        if (!barSnapping && android.os.SystemClock.uptimeMillis() - lastBarKeyMs > 260L) {
                            H.removeCallbacks(barSnap);
                            H.postDelayed(barSnap, 80);
                        }
                    }
                }
            });
        }
        if (!Boolean.TRUE.equals(bar.getTag(0x7f0b0062))) {
            bar.setTag(0x7f0b0062, Boolean.TRUE);
            bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) {
                    v.setTag(0x7f0b0061, null);
                    if (barSlidUp == v) barSlidUp = null;
                }
            });
        }
        barFx();
        return true;
    }

    private static final Runnable barSnap = new Runnable() {
        @Override public void run() {
            if (barHsv == null || barTiles == null || barTiles.isEmpty() || !barHsv.isAttachedToWindow()) return;
            if (ClaudeX.barTouching) { H.postDelayed(this, 70); return; }        // finger still on the bar: wait
            if (android.os.SystemClock.uptimeMillis() - lastBarKeyMs <= 260L) return;
            int ci = barCentreIdx();
            View t = barTiles.get(ci);
            final android.widget.HorizontalScrollView hsv = barHsv;
            int hsvW = hsv.getWidth() > 0 ? hsv.getWidth() : Math.round(hsv.getResources().getDisplayMetrics().widthPixels / 0.60f);
            int target = Math.max(0, Math.round(tileLeftInBar(ci) + t.getWidth() / 2f - hsvW / 2f));
            int from = hsv.getScrollX();
            if (Math.abs(from - target) <= 2) return;
            hsv.smoothScrollBy(0, 0);
            if (barAnim != null) barAnim.cancel();
            barSnapping = true;
            barAnim = android.animation.ValueAnimator.ofInt(from, target);
            barAnim.setDuration(Math.min(260, 120 + Math.abs(from - target) / 3));
            barAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f));
            barAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(android.animation.ValueAnimator an) { hsv.scrollTo((Integer) an.getAnimatedValue(), 0); }
            });
            barAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) { barSnapping = false; }
                @Override public void onAnimationCancel(android.animation.Animator an) { barSnapping = false; }
            });
            barAnim.start();
        }
    };
    private static boolean barSnapping;
    private static int lastSx;

    private static int barCentreIdx() {
        if (barTiles == null || barTiles.isEmpty() || barHsv == null || barSpacing <= 0) return 0;
        View t0 = barTiles.get(0);
        int hsvW = barHsv.getWidth() > 0 ? barHsv.getWidth() : Math.round(barHsv.getResources().getDisplayMetrics().widthPixels / 0.60f);
        float mid = barHsv.getScrollX() + hsvW / 2f;
        int i = Math.round((mid - (tileLeftInBar(0) + t0.getWidth() / 2f)) / barSpacing);
        return Math.max(0, Math.min(barTiles.size() - 1, i));
    }

    /** Curved Parabolic 3D Round-Pill Carousel at 60fps: O(1) strictly across ci-9..ci+9 (19 tiles max, zero allocations). */
    private static void barFx() {
        if (barHsv == null || barTiles == null || barTiles.isEmpty()) return;
        if (barSpacing <= 0 && barTiles.size() > 1) {
            barSpacing = tileLeftInBar(1) - tileLeftInBar(0);
        }
        if (barSpacing <= 0) return;
        float dens = barHsv.getResources().getDisplayMetrics().density;
        int hsvW = barHsv.getWidth() > 0 ? barHsv.getWidth() : Math.round(barHsv.getResources().getDisplayMetrics().widthPixels / 0.60f);
        float mid = barHsv.getScrollX() + hsvW / 2f;
        int ci = barCentreIdx();
        barFxNow.clear();
        float barScale = 1f;
        for (View p = barHsv; p != null && p.getParent() instanceof View; p = (View) p.getParent()) barScale *= p.getScaleX();
        float halfC = (barHsv.getResources().getDisplayMetrics().widthPixels / 2f) / Math.max(0.1f, barScale);
        int n = barTiles.size();
        for (int i = Math.max(0, ci - 9); i <= Math.min(n - 1, ci + 9); i++) {
            View t = barTiles.get(i);
            if (t.getLayerType() != View.LAYER_TYPE_HARDWARE) t.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            float w = Math.max(1, t.getWidth());
            float u = (tileLeftInBar(i) + w / 2f - mid) / barSpacing;
            float a = Math.abs(u), sign = u < 0 ? -1f : 1f;
            float first = w * 1.06f, rest = Math.max(w * 0.30f, (halfC - w * 0.30f - first) / 8.5f);   // owner 2026-12-09: wider step, so the bigger cards keep a gap
            float want = first * Math.min(a, 1f) + rest * Math.max(0f, Math.min(a - 1f, 8.4f));
            t.setTranslationX(sign * (want - a * barSpacing));
            // Smooth parabolic arch: center pill rises up (-28dp), side neighbors arc down gracefully
            float archK = Math.min(1f, (a * 0.24f) * (a * 0.24f + 0.35f));
            t.setTranslationY((-44f + 58f * archK) * dens);   // owner 2026-12-09: lift the bigger cards, so their bottom edge is not cut
            t.setPivotX(w * 0.5f);
            t.setPivotY(t.getHeight() * 0.85f);
            t.setCameraDistance(w * 5.0f);
            float turn = a < 1f ? 22f * a : Math.min(52f, 22f + 7f * (a - 1f));
            t.setRotationY(-sign * turn);
            float sc = a < 1f ? 1.34f - 0.30f * a : Math.max(0.58f, 1.04f - 0.05f * (a - 1f));   // owner 2026-12-09: the horizontal wheel was too small to scroll
            t.setScaleX(sc);
            t.setScaleY(sc);
            float edge = a > 8.0f ? Math.max(0f, (9.0f - a)) : 1f;
            t.setAlpha(edge * (a < 1f ? 1f - 0.06f * a : Math.max(0.42f, 0.94f - 0.06f * (a - 1f))));
            barFxNow.add(t);
        }
        for (View o : barFxSet) {
            if (!barFxNow.contains(o)) {
                if (o.getLayerType() != View.LAYER_TYPE_NONE) o.setLayerType(View.LAYER_TYPE_NONE, null);
                o.setRotationY(0f);
                o.setScaleX(1f);
                o.setScaleY(1f);
                o.setAlpha(1f);
                o.setTranslationX(0f);
                o.setTranslationY(0f);
            }
        }
        barFxSet.clear();
        barFxSet.addAll(barFxNow);
    }

    /** Glides the tile to the middle (fast: repeats jump straight there; single tap uses snappy 120ms glide). */
    private static void barCentre(int idx, View v, boolean fast) {
        if (barHsv == null) {
            v.requestRectangleOnScreen(new android.graphics.Rect(-v.getWidth() / 2, 0, v.getWidth() * 3 / 2, v.getHeight()), false);
            return;
        }
        final android.widget.HorizontalScrollView hsv = barHsv;
        int hsvW = hsv.getWidth() > 0 ? hsv.getWidth() : Math.round(hsv.getResources().getDisplayMetrics().widthPixels / 0.60f);
        int target = Math.max(0, Math.round(tileLeftInBar(idx) + v.getWidth() / 2f - hsvW / 2f));
        if (barAnim != null) barAnim.cancel();
        H.removeCallbacks(barSnap);
        barSnapping = false;
        if (fast || Math.abs(hsv.getScrollX() - target) <= 2) {
            hsv.scrollTo(target, 0);
            barFx();
            return;
        }
        barSnapping = true;
        barAnim = android.animation.ValueAnimator.ofInt(hsv.getScrollX(), target);
        barAnim.setDuration(120);
        barAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        barAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator an) { hsv.scrollTo((Integer) an.getAnimatedValue(), 0); }
        });
        barAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) { barSnapping = false; }
            @Override public void onAnimationCancel(android.animation.Animator an) { barSnapping = false; }
        });
        barAnim.start();
    }

    private static void highlightBarTile(View v, boolean on) {
        if (v == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 23) v.setForeground(on ? barRingDrawable(v) : null);
    }

    /** Slides JioTV curved round-pill carousel smoothly DOWN before detaching/hiding. */
    static void barSlideClose(final View bar, final Runnable after) {
        if (bar == null || !bar.isAttachedToWindow()) {
            barSlidUp = null;
            if (after != null) after.run();
            return;
        }
        float h = bar.getHeight() > 0 ? bar.getHeight() : Math.round(160 * bar.getResources().getDisplayMetrics().density);
        bar.animate().cancel();
        bar.animate().translationY(h).setDuration(140)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.6f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        bar.setTranslationY(0f);
                        barSlidUp = null;
                        if (after != null) after.run();
                    }
                }).start();
    }

    /** Called when double-tap JioTV bar opens: applies parabolic curved arch + slides smoothly up from bottom. */
    static void barOpened() {
        View bar = jioBar();
        if (bar != null && bar.getTag(0x7f0b0070) != null) return; // virtualized ClaudeX wheel handles its own animation
        if (!barPrep(bar)) return;
        int ci = barCentreIdx();
        if (barTiles != null && ci >= 0 && ci < barTiles.size()) {
            if (barIdx >= 0 && barIdx < barTiles.size() && barIdx != ci) highlightBarTile(barTiles.get(barIdx), false);
            barIdx = ci;
            highlightBarTile(barTiles.get(ci), true);
            setBarPosField(ci);
        }
        barFx();
        if (!Boolean.TRUE.equals(bar.getTag(0x7f0b0061))) {
            bar.setTag(0x7f0b0061, Boolean.TRUE);
            barSlidUp = bar;
            float h = bar.getHeight() > 0 ? bar.getHeight() : Math.round(160 * bar.getResources().getDisplayMetrics().density);
            bar.animate().cancel();
            bar.setTranslationY(h);
            bar.animate().translationY(0f).setDuration(160)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f)).start();
        }
    }

    private static boolean barKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (!isBarNavKey(k)) return false;
        View bar = jioBar();
        if (bar == null || bar.getTag(0x7f0b0070) != null) return false; // let ClaudeX.handleJioRemoteKey handle virtualized wheel
        if (!barPrep(bar)) return false;
        java.util.List<View> tiles = barTiles;
        if (tiles.isEmpty()) return false;
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            lastBarKeyMs = android.os.SystemClock.uptimeMillis();
            if (barIdx >= 0 && barIdx < tiles.size()) {
                highlightBarTile(tiles.get(barIdx), false);
            }
            int dir = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            int rep = e.getRepeatCount();
            int st = rep < 6 ? 1 : rep < 18 ? 3 : 6;
            barIdx = barIdx < 0 ? barCentreIdx() : Math.max(0, Math.min(tiles.size() - 1, barIdx + dir * st));
            View v = tiles.get(barIdx);
            highlightBarTile(v, true);
            setBarPosField(barIdx);
            barCentre(barIdx, v, rep > 0);
            return true;
        }
        if (barIdx >= 0 && barIdx < tiles.size()) {      // OK: open the highlighted channel
            tiles.get(barIdx).performClick();
            return true;
        }
        return false;
    }



    private static void walkDirty(View v, java.util.HashMap<String, Integer> cnt) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (!(v instanceof ViewGroup) && v.isDirty()) {
            String k = v.getClass().getName();
            k = k.substring(k.lastIndexOf('.') + 1);
            Integer c = cnt.get(k);
            cnt.put(k, c == null ? 1 : c + 1);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walkDirty(g.getChildAt(i), cnt);
        }
    }

    private static boolean warmed = false;

    /** Jio's start-up builds its Ktor HTTP client on the UI thread; loading those classes took ~6s there on this TV.
     *  Load them first on a background thread so the UI thread finds them ready. */
    private static void warmJioClasses() {
        if (warmed) return;
        warmed = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                String[] names = {
                        "io.ktor.client.plugins.HttpClientPluginKt",
                        "io.ktor.client.HttpClientConfig",
                        "io.ktor.client.HttpClient",
                        "io.ktor.client.plugins.logging.LoggingKt",
                        "io.ktor.client.plugins.contentnegotiation.ContentNegotiationKt",
                };
                for (String n : names) {
                    try { Class.forName(n, false, ClaudeHome.class.getClassLoader()); } catch (Throwable ignore) {}
                }
            }
        }, "stv-warm");
        t.setPriority(Thread.NORM_PRIORITY);
        t.start();
    }

    private static boolean iptvPreloaded = false;

    /** Reads the saved IPTV Live list and ranks it in the background, ~8s after start-up (after Jio's own start-up),
     *  so tapping IPTV shows the channels at once instead of parsing 15k lines first. */
    private static void preloadIptv(final Activity a) {
        if (iptvPreloaded) return;
        iptvPreloaded = true;
        final android.content.Context app = a.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try { Thread.sleep(8000); } catch (Throwable ignore) {}
                try {
                    java.util.List<String[]> live = ClaudeIptv.loadTabDisk(app, ClaudeIptv.LIVE);
                    if (live != null && !live.isEmpty()) ClaudeMode.presort(live);
                } catch (Throwable ignore) {}
            }
        }, "stv-iptv-preload");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    private static ClaudeSet.GlassSpec builtGlass;
    private static int builtHomeGrad = -999;

    public static void show(final Activity a) {
        show(a, false);
    }

    static void show(final Activity a, boolean forceRebuild) {
        setWindowCrystalBg(a);
        try {
            a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);      // the screen never turns itself off while the app is open (serials, films)
        } catch (Throwable ignore) {
        }

        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        boolean sameOrient = builtLandscape == (dm.widthPixels > dm.heightPixels);
        ClaudeSet.GlassSpec curGs = ClaudeSet.activeGlass(a);
        int curHg = homeGrad(a);
        boolean sameTheme = (builtGlass == curGs) && (builtHomeGrad == curHg);
        boolean sameAct = actRef != null && actRef.get() == a;
        if (!forceRebuild && view != null && sameAct && sameOrient && sameTheme && !dbgOff("allhome")) {
            ClaudeMode.removeFloatingHeader(a);
            ClaudeMode.homeEnter(a);
            actRef = new java.lang.ref.WeakReference<Activity>(a);
            ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (view.getParent() != decor) {
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                decor.addView(view, new FrameLayout.LayoutParams(-1, -1));
            }
            bringVisible(a);
            try { ClaudeX.syncBackHookNow(a); } catch (Throwable ignore) {}
            if (ClaudeSet.showing()) ClaudeSet.keepModalOnTopAndLocked(a);
            ClaudeMem.sleepJio(a);
            resumeLoops(a);
            if (!ClaudeSet.showing() && !ClaudeJioGuide.isShowing()) focusWheel();
            return;
        }

        ClaudeMode.removeFloatingHeader(a);
        hide(a);

        ClaudeMode.homeEnter(a);

        actRef = new java.lang.ref.WeakReference<Activity>(a);
        ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();      // the intro plays at full speed
        view = dbgOff("allhome") ? new FrameLayout(a) : build(a);
        if (dbgOff("allhome")) view.setBackgroundColor(0xff202020);
        builtGlass = curGs;
        builtHomeGrad = curHg;

        ((ViewGroup) a.getWindow().getDecorView()).addView(view, new FrameLayout.LayoutParams(-1, -1));
        final boolean modalOpenNow = ClaudeSet.showing() || ClaudeJioGuide.isShowing();
        if (modalOpenNow) {
            if (ClaudeSet.showing()) ClaudeSet.keepModalOnTopAndLocked(a);
        } else {
            view.bringToFront();
        }
        try { ClaudeX.syncBackHookNow(a); } catch (Throwable ignore) {}

        view.post(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                try { ClaudeSecurity.guardApp(a); } catch (Throwable ignore) {}
                warmJioClasses();
                preloadIptv(a);
                try { ClaudeMode.startWatchdog(); } catch (Throwable ignore) {}
                try { ClaudeSet.applySavedBrightness(a); } catch (Throwable ignore) {}
            }
        });

        // pills are placed from pixel sizes: if the real Home area differs from the display size (camera cut-out, navigation
        // bar), measure it once after layout and rebuild Home with the real size (once only: the new size is then remembered)
        final FrameLayout measured = view;
        final Activity fitAct = a;
        measured.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            boolean done;
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (done) return;
                int w = r - l, h = b - t;
                if (w <= 0 || h <= 0) return;
                done = true;
                try {
                    android.util.DisplayMetrics dm = fitAct.getResources().getDisplayMetrics();
                    int mw = Math.max(w, h), mh = Math.min(w, h);
                    int exW = ClaudePills.fitW > 0 ? Math.max(ClaudePills.fitW, ClaudePills.fitH) : Math.max(dm.widthPixels, dm.heightPixels);
                    int exH = ClaudePills.fitW > 0 ? Math.min(ClaudePills.fitW, ClaudePills.fitH) : Math.min(dm.widthPixels, dm.heightPixels);
                    if (Math.abs(mw - exW) > 8 || Math.abs(mh - exH) > 8) {
                        ClaudePills.fitW = mw;
                        ClaudePills.fitH = mh;
                        android.util.Log.d("STVFIT", "home area " + mw + "x" + mh + " (display " + exW + "x" + exH + "): rebuilding Home once");
                        H.post(new Runnable() {
                            @Override public void run() { if (showing() && view == measured) show(fitAct, true); }
                        });
                    }
                } catch (Throwable ignore) {
                }
            }
        });

        // owner 2026-11-30: Home was built while the phone was still upright and never rebuilt after it turned sideways (cards stuck at the bottom,
        // music text missing). If the real Home area is landscape/portrait differently from what Home was built for, rebuild it (max 2x).
        measured.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int w = r - l, h = b - t;
                if (w <= 0 || h <= 0) return;
                if ((w > h) == builtLandscape) { orientRebuilds = 0; return; }
                if ((w > h) != builtLandscape && orientRebuilds < 2 && showing() && view == measured
                        && android.os.SystemClock.uptimeMillis() - lastOrientRebuild > 800) {
                    orientRebuilds++;
                    lastOrientRebuild = android.os.SystemClock.uptimeMillis();
                    H.postDelayed(new Runnable() {
                        @Override public void run() { if (showing() && view == measured) show(fitAct, true); }
                    }, 250);
                }
            }
        });

        if (!modalOpenNow) {
            view.requestFocus();
        }

        final int initIdx = (lastWheelIdx >= 0 && lastWheelIdx < homeTiles.size()) ? lastWheelIdx : 0;
        selectedTileIndex = initIdx;
        view.post(new Runnable() {
            @Override public void run() {
                if (ClaudeSet.showing() || ClaudeJioGuide.isShowing()) {
                    if (wheelRef != null) {
                        wheelRef.moveTo(initIdx, false);
                        tintFor(initIdx);
                    }
                    if (ClaudeSet.showing()) ClaudeSet.keepModalOnTopAndLocked(a);
                    return;
                }
                updateTileFocus(initIdx, false);
                if (wheelRef != null) wheelRef.playIntro();
            }
        });

        if (ClaudeSet.showing()) {

            ClaudeSet.keepModalOnTopAndLocked(a);

        }

        // (the S.TV+ opening banner is gone: the app goes straight to Home)

        ClaudeMem.sleepJio(a);
        ClaudeMode.pauseAllTv();
        ClaudeMode.jioSurfaces(false);
        ClaudeMode.watchTv();

        final Activity act = a;
        for (int delay : new int[] {50, 150, 300, 600, 1200}) {
            H.postDelayed(new Runnable() {
                @Override public void run() {
                    if (showing()) {
                        ClaudeMode.pauseAllTv();
                        ClaudeMode.jioSurfaces(false);
                        ClaudeMem.sleepJio(act);
                    }
                }
            }, delay);
        }

    }



    /** Fade Home out (used when a mode starts while Home is still on screen). */

    public static void hideSoon(final Activity a) {

        if (!showing()) return;

        final FrameLayout v = view;

        v.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {

            @Override public void run() { if (view == v) hide(a); }

        }).start();

    }



    public static void hide(Activity a) {
        if (homeTickRef != null) { H.removeCallbacks(homeTickRef); homeTickRef = null; }
        if (musicTickRef != null) { H.removeCallbacks(musicTickRef); musicTickRef = null; }
        if (weatherCbRef != null) { ClaudeWeather.removeListener(weatherCbRef); weatherCbRef = null; }
        if (festCbRef != null) { ClaudeWeather.removeListener(festCbRef); festCbRef = null; }
        if (sportsCbRef != null) { ClaudeSports.removeListener(sportsCbRef); sportsCbRef = null; }
        closeWidgetModal();
        topBarViews.clear();
        bottomBarViews.clear();
        homeTiles.clear();
        posToTile = null;
        cornerMenuRef = null;
        if (pillsRef != null) { pillsRef.destroy(); pillsRef = null; }
        if (barAnim != null) { barAnim.cancel(); barAnim = null; }
        if (homeRing != null) { homeRing.stop(); homeRing = null; }      // moveRing() makes a new one for the next Home
        wheelRef = null;
        tintView = null;
        tintView2 = null;
        if (gearRef != null) {
            try {
                if (gearRef.getParent() instanceof ViewGroup) {
                    ((ViewGroup) gearRef.getParent()).removeView(gearRef);
                }
            } catch (Throwable ignore) {}
            gearRef = null;
        }

        if (intro != null) intro.stop();

        intro = null;

        for (ObjectAnimator o : LOOPS) o.cancel();

        LOOPS.clear();

        try {

            if (view != null) {
                view.animate().cancel();
                if (view.getParent() != null) ((ViewGroup) view.getParent()).removeView(view);
            }

        } catch (Throwable ignore) {

        }

        view = null;
        lastTintIdx = -1;
        TINT_CACHE.clear();
        tintCacheW = 0;
        tintCacheH = 0;
        barTiles = null;
        barTileLefts = null;
        barHsv = null;
        barSeen = null;
        barPendingRetry = null;
        barSlidUp = null;
        barRingFg = null;
        barFxSet.clear();
        barFxNow.clear();
        LOGOS.clear();
        ClaudeWheel.clearCache();

    }



    // ------------------------------------------------------------------ opening a tile

    /** Theme changed: repaint Home's background too. */

    static void applyBg(Activity a) {

        if (view != null) {
            int hg = homeGrad(a);
            view.setBackground(hg < 0 ? ClaudeSet.bgFor(a) : new GradientDrawable(GradientDrawable.Orientation.TL_BR, HOME_GRADS[hg]));
        }

    }



    static void wallResume() {

        if (intro != null && showing()) intro.resume();

    }



    private static void open(final Activity a, final View orb, final ViewGroup column, final int mode) {

        if (view == null) return;

        if (mode == 5) {            // IPTV without a saved server: ask for the login form straight away (no flying-out animation, no lag)

            ClaudeIptv.load(a.getApplicationContext());

            if (!ClaudeIptv.loggedIn()) {

                if (intro != null) intro.pause();

                ClaudeMode.set(a, 5);          // opens the Add-server form

                return;

            }

        }

        if (mode == 8) {            // S.Cinema+: in-app streaming with movies, series and 24x7 TV, movies & shows
            ClaudeMode.removeFloatingHeader(a);
        hide(a);
            ClaudeMode.stopAudio();
            ClaudeVideo.stop();
            ClaudeMode.homeLeave(a, 8);
            return;
        }

        if (mode == 7) {            // YT TV: STV+ built-in Banana Browser web YouTube (arm64-safe, zero Cobalt ABI dependency)
            ClaudeMode.removeFloatingHeader(a);
            hide(a);
            ClaudeMode.stopAudio();
            ClaudeVideo.stop();
            ClaudeMode.homeLeave(a, 7);
            return;
        }

        if (mode == 9) {            // Music Player+: Offline Music
            ClaudeMode.removeFloatingHeader(a);
        hide(a);
            ClaudeMode.homeLeave(a, 9);
            return;
        }

        if (mode == 0) {
            ClaudeMem.wakeJio(a);
            ClaudeMode.jioSurfaces(true);
            ClaudeX.startJioLoop(a);          // Jio TV: picture to full screen, square channel pills
        }

        // Instant mode switch with zero lag:

        ClaudeMode.removeFloatingHeader(a);
        hide(a);

        ClaudeMode.homeLeave(a, mode);

    }

    public static void openGoogleAccounts(final Activity a) {
        if (a == null) return;
        ClaudeMode.removeFloatingHeader(a);
        hide(a);
        ClaudeMode.stopAudio();
        ClaudeVideo.stop();
        ClaudeMode.cur = 7;
        ClaudeYtWeb.showYou(a);
    }

    public static android.graphics.Bitmap createGoogleAccountBitmap() {
        int sz = 384;
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(bm);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        p.setShader(new android.graphics.RadialGradient(sz * 0.35f, sz * 0.35f, sz * 0.55f, 0xff2563eb, 0xff0f172a, android.graphics.Shader.TileMode.CLAMP));
        cv.drawCircle(sz / 2f, sz / 2f, sz * 0.46f, p);
        p.setShader(null);

        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(sz * 0.03f);
        p.setColor(0xff38bdf8);
        cv.drawCircle(sz / 2f, sz / 2f, sz * 0.46f, p);

        p.setStyle(android.graphics.Paint.Style.FILL);
        p.setShader(new android.graphics.LinearGradient(0, sz * 0.1f, 0, sz * 0.45f, 0x55ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP));
        cv.drawOval(new android.graphics.RectF(sz * 0.22f, sz * 0.10f, sz * 0.78f, sz * 0.42f), p);
        p.setShader(null);

        p.setColor(0xffffffff);
        cv.drawCircle(sz / 2f, sz * 0.38f, sz * 0.14f, p);

        android.graphics.RectF body = new android.graphics.RectF(sz * 0.24f, sz * 0.46f, sz * 0.76f, sz * 0.88f);
        cv.drawArc(body, 180, 180, true, p);

        float rDot = sz * 0.05f;
        p.setColor(0xffea4335);
        cv.drawCircle(sz * 0.72f, sz * 0.30f, rDot, p);
        p.setColor(0xff34a853);
        cv.drawCircle(sz * 0.78f, sz * 0.44f, rDot, p);
        p.setColor(0xfffbbc05);
        cv.drawCircle(sz * 0.72f, sz * 0.58f, rDot, p);
        p.setColor(0xff4285f4);
        cv.drawCircle(sz * 0.60f, sz * 0.66f, rDot, p);

        return bm;
    }

    private static boolean containsView(ViewGroup g, View keep) {

        for (int i = 0; i < g.getChildCount(); i++) {

            View c = g.getChildAt(i);

            if (c == keep) return true;

            if (c instanceof ViewGroup && containsView((ViewGroup) c, keep)) return true;

        }

        return false;

    }



    private static void fadeAway(View v, View keep) {

        if (v == keep) return;

        if (v instanceof ViewGroup && containsView((ViewGroup) v, keep)) {

            ViewGroup g = (ViewGroup) v;

            for (int i = 0; i < g.getChildCount(); i++) fadeAway(g.getChildAt(i), keep);

            return;

        }

        v.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(260).start();

    }



    // ------------------------------------------------------------------ layout

    /** Home wallpaper gradients (Settings > Home Wallpaper). -1 = the theme / artwork wallpaper. */
    static final int[][] HOME_GRADS = {
        {0xff1b0836, 0xff8a1f6a, 0xffe2572b}, {0xff0f2027, 0xff203a43, 0xff2c5364}, {0xff42275a, 0xff734b6d, 0xff1f1530},
        {0xff141e30, 0xff243b55, 0xff0b1220}, {0xff3a1c71, 0xffd76d77, 0xffffaf7b}, {0xff0f0c29, 0xff302b63, 0xff24243e},
        {0xff134e5e, 0xff71b280, 0xff0c2a30}, {0xff200122, 0xff6f0000, 0xff120010}, {0xff2b5876, 0xff4e4376, 0xff151a30},
        {0xff1f4037, 0xff99f2c8, 0xff10241f}, {0xff360033, 0xff0b8793, 0xff1a0a24}, {0xff4b134f, 0xffc94b4b, 0xff200a22},
        {0xff1d2b64, 0xfff8cdda, 0xff101838}, {0xff000428, 0xff004e92, 0xff00122e}, {0xff3e5151, 0xffdecba4, 0xff1e2828},
        {0xff8e2de2, 0xff4a00e0, 0xff1a0640}, {0xffcc2b5e, 0xff753a88, 0xff2a0f30}, {0xff16222a, 0xff3a6073, 0xff0c1418},
        {0xffff512f, 0xffdd2476, 0xff3a0a1e}, {0xff11998e, 0xff38ef7d, 0xff06302a}
    };
    static final String[] HOME_GRAD_NAMES = {"Royal Sunset", "Ocean Deep", "Plum Dusk", "Midnight Steel", "Sunset Glow", "Cosmic Purple",
        "Forest Mist", "Ruby Night", "Indigo Haze", "Mint Aurora", "Teal Magenta", "Rose Ember", "Pink Dawn", "Blue Abyss",
        "Sand Stone", "Electric Violet", "Berry Velvet", "Slate Blue", "Fire Rose", "Emerald Neon"};

    static int homeGrad(android.content.Context c) {
        try {
            return c.getSharedPreferences("stv_ui", android.content.Context.MODE_PRIVATE).getInt("home_grad2", -1);
        } catch (Throwable e) {
            return -1;
        }
    }

    private static boolean wPref(android.content.Context c, String key, boolean def) {
        try {
            return c.getSharedPreferences("stv_widgets", android.content.Context.MODE_PRIVATE).getBoolean(key, def);
        } catch (Throwable e) {
            return def;
        }
    }

    private static void setWPref(Activity a, String key, boolean val) {
        try {
            a.getSharedPreferences("stv_widgets", android.content.Context.MODE_PRIVATE).edit().putBoolean(key, val).apply();
        } catch (Throwable ignore) {}
        show(a, true);
    }

    static {
        ClaudeSet.register("HOME", new ClaudeSet.Extra() {
            @Override public String title() {
                return "Home Widgets & Wallpaper";
            }

            @Override public void build(final Activity a, LinearLayout g) {
                final boolean allOn = wPref(a, "show_all", true);
                ClaudeSet.check(a, g, "Top Widgets Bar", allOn ? "Visible" : "Hidden", allOn, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setWPref(a, "show_all", !allOn);
                        ClaudeSet.bringToFront();
                        ClaudeSet.refresh(a);
                    }
                });
                final boolean wcOn = wPref(a, "show_wc", true);
                ClaudeSet.check(a, g, "Weather & Watch Widget", wcOn ? "On" : "Off", wcOn, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setWPref(a, "show_wc", !wcOn);
                        ClaudeSet.bringToFront();
                        ClaudeSet.refresh(a);
                    }
                });
                final boolean spOn = wPref(a, "show_sports", true);
                ClaudeSet.check(a, g, "Cricket & Sports Score", spOn ? "On" : "Off", spOn, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setWPref(a, "show_sports", !spOn);
                        ClaudeSet.bringToFront();
                        ClaudeSet.refresh(a);
                    }
                });
                final boolean ftOn = wPref(a, "show_festival_v2", true);
                ClaudeSet.check(a, g, "Festival Calendar", ftOn ? "On" : "Off", ftOn, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setWPref(a, "show_festival_v2", !ftOn);
                        ClaudeSet.bringToFront();
                        ClaudeSet.refresh(a);
                    }
                });
                final boolean stOn = wPref(a, "show_stats", true);
                ClaudeSet.check(a, g, "RAM & Speed Pill", stOn ? "On" : "Off", stOn, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setWPref(a, "show_stats", !stOn);
                        ClaudeSet.bringToFront();
                        ClaudeSet.refresh(a);
                    }
                });
                final boolean muOn = wPref(a, "show_music_v2", true);
                ClaudeSet.check(a, g, "Music Mini-Player", muOn ? "On" : "Off", muOn, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setWPref(a, "show_music_v2", !muOn);
                        ClaudeSet.bringToFront();
                        ClaudeSet.refresh(a);
                    }
                });
                ClaudeWeather.buildSettings(a, g);       // weather themes
                final int curG = homeGrad(a);
                ClaudeSet.check(a, g, "Glass Theme Wallpaper", curG < 0 ? "Active" : "", curG < 0, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setHomeGrad(a, -1);
                    }
                });
                for (int i = 0; i < HOME_GRADS.length; i++) {
                    final int gi = i;
                    ClaudeSet.check(a, g, HOME_GRAD_NAMES[i], "", curG == i, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            setHomeGrad(a, gi);
                        }
                    });
                }
            }
        });
    }

    static void setHomeGrad(Activity a, int i) {
        try {
            a.getSharedPreferences("stv_ui", android.content.Context.MODE_PRIVATE).edit().putInt("home_grad2", i).apply();
        } catch (Throwable ignore) {
        }
        show(a, true);          // rebuild Home with the new wallpaper; Settings stays open on top
        ClaudeSet.bringToFront();
        ClaudeSet.refresh(a);
    }

    /** Test switch (adb shell setprop debug.stv.off "weather,orbs,stats,mark,bg"): leaves parts of Home out to measure their memory. */
    static boolean dbgOff(String part) {
        try {
            String v = (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, "debug.stv.off");
            return v != null && v.contains(part);
        } catch (Throwable e) {
            return false;
        }
    }

    private static boolean builtLandscape = true;
    private static int orientRebuilds = 0;
    private static long lastOrientRebuild = 0L;

    private static FrameLayout build(final Activity a) {

        DisplayMetrics dm = a.getResources().getDisplayMetrics();

        int sw = dm.widthPixels;
        int sh = dm.heightPixels;
        float den = dm.density;
        int shortPx = Math.min(sw, sh);
        builtLandscape = sw > sh;

        FrameLayout root = new IdleRoot(a);

        root.setBackground(null);

        root.setClickable(false);
        root.setFocusable(false);
        root.setFocusableInTouchMode(false);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        intro = null;

        // Pure vivid full-screen premiumBg (skip blurry home_bg.jpg I/O & dark scrim for instant Frame 1 jewel lighting)
        tintView = new View(a);
        tintView2 = new View(a);
        tintView.setAlpha(1f);
        tintView2.setAlpha(0f);
        root.addView(tintView, new FrameLayout.LayoutParams(-1, -1));
        root.addView(tintView2, new FrameLayout.LayoutParams(-1, -1));
        tintFront = true;

        final boolean showAllTop = wPref(a, "show_all", true);
        final boolean showMusic = wPref(a, "show_music_v2", true);

        // Enlarged, bold 3D/8D Glass Carousel in the center (full 1.0x scale, crisp margins)
        final ClaudeWheel wheel = new ClaudeWheel(a);
        wheel.tvLook = true;
        wheel.maxShown = 4.7f;
        wheel.motion = new ClaudeWheel.Motion() {
            @Override public void moving(boolean on) {
                wheelMoving = on;
                if (pillsRef != null) pillsRef.animate(!on);
                if (!on && pendingTintIdx >= 0) {
                    H.removeCallbacks(PENDING_TINT_RUN);
                    PENDING_TINT_RUN.run();
                }
            }
        };
        wheel.select = new ClaudeWheel.Select() {
            @Override public void selected(int idx) {
                if (homeTiles.isEmpty()) return;
                int n = homeTiles.size();
                int s = ((idx % n) + n) % n;
                if (selectedTileIndex >= 0 && selectedTileIndex < n && selectedTileIndex != s) {
                    homeTiles.get(selectedTileIndex).setSelected(false);
                }
                selectedTileIndex = s;
                lastWheelIdx = s;
                homeTiles.get(s).setSelected(true);
                if (wheelMoving) {
                    pendingTintIdx = s;
                } else {
                    pendingTintIdx = -1;
                    H.removeCallbacks(PENDING_TINT_RUN);
                    tintFor(s);
                }
            }
        };
        homeTiles.clear();
        int ringN = TILES.length + (TILES.length % 2 == 0 ? 1 : 0);
        posToTile = new int[ringN];
        for (int i = 0; i < ringN; i++) {
            int src = i < ringN / 2 ? i : (ringN > TILES.length && i == ringN / 2 ? 0 : (ringN > TILES.length ? i - 1 : i));
            posToTile[i] = src;
            View t = dbgOff("orbs") ? new View(a) : squareCard(a, wheel, TILES[src], src);
            homeTiles.add(t);
            wheel.add(t);
        }
        int initIdx0 = (lastWheelIdx >= 0 && lastWheelIdx < homeTiles.size()) ? lastWheelIdx : 0;
        int mapped0 = (posToTile != null && initIdx0 < posToTile.length) ? posToTile[initIdx0] : 0;
        int initCol0 = (mapped0 >= 0 && mapped0 < TILES.length)
                ? (tileColor[mapped0] != 0 ? tileColor[mapped0] : ((int[]) TILES[mapped0][7])[0])
                : 0xff38bdf8;
        tintView.setBackground(cachedPremiumBg(initCol0, sw, sh, 0));
        lastTintIdx = mapped0;
        wheelRef = wheel;
        wheel.moveTo(initIdx0, false);
        boolean portraitPhone = sw < sh && Math.round(sw / den) < 600;
        boolean phoneLand = sh < Math.round(480 * den) && sw >= Math.round(620 * den);
        boolean tabletLand = !portraitPhone && !phoneLand && shortPx / den >= 600f;
        int topM = portraitPhone ? Math.round(184 * den)
                : (phoneLand ? Math.round(Math.max(104 * den, shortPx * 0.20f))
                : (tabletLand ? Math.round(Math.max(142 * den, shortPx * 0.160f))
                : Math.round(Math.max(144 * den, shortPx * 0.175f))));
        int botM = phoneLand ? Math.round(64 * den)
                : (tabletLand ? Math.round(Math.max(72 * den, shortPx * 0.094f))
                : Math.round(Math.max(66 * den, shortPx * 0.112f)));
        int wheelH = sh - topM - botM;
        if (phoneLand) {                                 // owner 2026-11-30: the card names at the bottom of the wheel were cut off on a phone: give the wheel room below (same centre)
            int ext = Math.round(48 * den);
            topM += ext / 4 - Math.round(16 * den);      // a little higher: clear of the music widget, still clear of the top pills
            wheelH += ext;
        }
        wheelH = Math.max(Math.round(200 * den), wheelH);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(-1, wheelH, Gravity.TOP);
        wlp.topMargin = topM;
        wheel.setTranslationY(0f);
        root.addView(wheel, wlp);

        // Restore Original Rich Top Pills via ClaudePills (Weather, Watch, Cricket/Sports, Festival, RAM/ROM/Speed, Remove) — no Widgets modal button
        topBarViews.clear();
        bottomBarViews.clear();
        pillsRef = new ClaudePills(a, root);
        pillsRef.installTop(new Runnable() {
            @Override public void run() {
                updateTileFocus(lastWheelIdx, true);
            }
        });

        // Fixed Bottom-Left Translucent Glass Music Mini-Player (Gravity.BOTTOM|LEFT, zero translationY/pivot drift!)
        if (showMusic) {
            buildMusicMiniPlayer(a, root, sw, sh, den);
        }

        // Bottom-Right Transparent Frosted Crystal Glass Orbs (3 balanced controls: Search, Mute, Themes)
        gearRef = null;
        buildBottomRightOrbs(a, root, den);

        return root;
    }

    /** Crisp upper 42% specular shine + bottom 3D depth without milky haze. */
    private static android.graphics.drawable.Drawable crystalSheen(final float rad, final boolean oval) {
        return new android.graphics.drawable.Drawable() {
            private final android.graphics.Paint gp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.Paint bmPaint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
            private final android.graphics.Path clip = new android.graphics.Path();
            private final android.graphics.RectF rf = new android.graphics.RectF();
            private final android.graphics.RectF menOval = new android.graphics.RectF();
            private final android.graphics.RectF causOval = new android.graphics.RectF();
            private final android.graphics.RectF arcOval = new android.graphics.RectF();
            private android.graphics.LinearGradient shMen, shCaus;
            private android.graphics.Bitmap cachedBmp;
            private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;
            private float arcStrokeW;

            private void drawVector(android.graphics.Canvas c, int left, int top, int bw, int bh) {
                float w = bw, h = bh;
                rf.set(left + 1f, top + 1f, left + bw - 1f, top + bh - 1f);
                clip.reset();
                if (oval) {
                    clip.addOval(rf, android.graphics.Path.Direction.CW);
                    float menH = Math.max(4f, h * 0.13f);
                    menOval.set(rf.left + w * 0.10f, rf.top + 1f, rf.right - w * 0.10f, rf.top + menH);
                    shMen = new android.graphics.LinearGradient(0, rf.top, 0, rf.top + menH,
                            new int[] {0xecffffff, 0x48ffffff, 0x00ffffff}, new float[] {0f, 0.42f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                    float causH = Math.max(3.5f, h * 0.10f);
                    causOval.set(rf.left + w * 0.14f, rf.bottom - causH, rf.right - w * 0.14f, rf.bottom - 1f);
                    shCaus = new android.graphics.LinearGradient(0, rf.bottom - causH, 0, rf.bottom,
                            new int[] {0x00ffffff, 0x82ffffff}, new float[] {0f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                    arcOval.set(rf.left + 1.5f, rf.top + 1.5f, rf.right - 1.5f, rf.bottom - 1.5f);
                    arcStrokeW = Math.max(1.6f, h * 0.036f);
                } else {
                    float r = Math.min(rad, Math.min(w, h) * 0.5f);
                    clip.addRoundRect(rf, r, r, android.graphics.Path.Direction.CW);
                    float menH = Math.max(4f, h * 0.11f);
                    menOval.set(rf.left - w * 0.06f, rf.top - menH * 0.2f, rf.right + w * 0.06f, rf.top + menH);
                    shMen = new android.graphics.LinearGradient(0, rf.top, 0, rf.top + menH,
                            new int[] {0xecffffff, 0x48ffffff, 0x00ffffff}, new float[] {0f, 0.42f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                    float causH = Math.max(3.5f, h * 0.085f);
                    causOval.set(rf.left + w * 0.06f, rf.bottom - causH, rf.right - w * 0.06f, rf.bottom + causH * 0.30f);
                    shCaus = new android.graphics.LinearGradient(0, rf.bottom - causH, 0, rf.bottom,
                            new int[] {0x00ffffff, 0x82ffffff}, new float[] {0f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                }
                c.save();
                c.clipPath(clip);
                gp.setStyle(android.graphics.Paint.Style.FILL);
                gp.setShader(shMen);
                c.drawOval(menOval, gp);
                gp.setShader(shCaus);
                c.drawOval(causOval, gp);
                gp.setShader(null);
                if (oval) {
                    gp.setStyle(android.graphics.Paint.Style.STROKE);
                    gp.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    gp.setStrokeWidth(arcStrokeW);
                    gp.setColor(0xfaffffff);
                    c.drawArc(arcOval, -140f, 100f, false, gp);
                    gp.setStyle(android.graphics.Paint.Style.FILL);
                }
                c.restore();
            }

            @Override public void draw(android.graphics.Canvas c) {
                android.graphics.Rect b = getBounds();
                int bw = b.width(), bh = b.height();
                if (bw <= 2 || bh <= 2) return;
                if (bw <= 1200 && bh <= 1200) {
                    if (cachedBmp == null || cachedBmp.isRecycled() || bw != lastW || bh != lastH) {
                        lastW = bw; lastH = bh;
                        try {
                            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888);
                            drawVector(new android.graphics.Canvas(bmp), 0, 0, bw, bh);
                            cachedBmp = bmp;
                        } catch (Throwable ignore) {
                            cachedBmp = null;
                        }
                    }
                    if (cachedBmp != null && !cachedBmp.isRecycled()) {
                        c.drawBitmap(cachedBmp, b.left, b.top, bmPaint);
                        return;
                    }
                }
                if (bw != lastW || bh != lastH || b.left != lastL || b.top != lastT || shMen == null) {
                    lastL = b.left; lastT = b.top; lastW = bw; lastH = bh;
                }
                drawVector(c, b.left, b.top, bw, bh);
            }
            @Override public void setAlpha(int a) {}
            @Override public void setColorFilter(android.graphics.ColorFilter f) {}
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** Clean 3D crystal-transparent frosted glass drawable: translucent body, thin double neon rim, top specular. */
    private static android.graphics.drawable.Drawable frostedGlass3D(float rad, int c1, int c2, boolean focused, float den) {
        if (focused) {
            return menuGlassFallback(rad, 0x701e293b, 0x520f172a, 0xff22d3ee, den);
        }
        int a1 = (c1 >>> 24), a2 = (c2 >>> 24);
        int tc1 = (a1 > 0x80 ? a1 : 0x46) << 24 | (c1 & 0x00ffffff);
        int tc2 = (a2 > 0x80 ? a2 : 0x36) << 24 | (c2 & 0x00ffffff);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {tc1, tc2});
        body.setCornerRadius(rad);
        // owner 2026-12-11: thin bright rim (1.1dp) instead of a fat border, so every home pill looks like cut crystal
        body.setStroke(Math.max(1, Math.round(1.1f * den)), a1 > 0x80 ? 0x997dd3fc : 0x7738bdf8);
        GradientDrawable inner = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0x00000000, 0x00000000});
        inner.setCornerRadius(Math.max(0f, rad - 2f * den));
        inner.setStroke(Math.max(1, Math.round(0.7f * den)), 0x3322d3ee);   // faint second hairline = glass depth
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {body, inner, crystalSheen(rad, false)});
        int inset = Math.round(1.7f * den);
        try { ld.setLayerInset(1, inset, inset, inset, inset); } catch (Throwable ignore) {}
        return ld;
    }

    private static android.graphics.drawable.Drawable menuGlassFallback(float rad, int c1, int c2, int stroke, float den) {
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {c1, c2});
        body.setCornerRadius(rad);
        body.setStroke(Math.max(1, Math.round(1.2f * den)), stroke);
        GradientDrawable glowRim = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0x00000000, 0x00000000});
        glowRim.setCornerRadius(Math.max(0f, rad - 2.4f * den));
        glowRim.setStroke(Math.max(1, Math.round(0.8f * den)), 0x55a855f7);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {body, glowRim, crystalSheen(rad, false)});
        int inset = Math.round(2.2f * den);
        try { ld.setLayerInset(1, inset, inset, inset, inset); } catch (Throwable ignore) {}
        return ld;
    }

    /** Builds a 3D/8D glass card drawable with translucent body, top highlight, and bright focus border. */
    private static android.graphics.drawable.Drawable glassWidgetBg(float rad, int c1, int c2, boolean focused, float den) {
        return frostedGlass3D(rad, c1, c2, focused, den);
    }

    private static void wireGlassFocus(final View v, final float rad, final int c1, final int c2, final float den) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(glassWidgetBg(rad, c1, c2, false, den));
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View view, boolean hasFocus) {
                view.setBackground(glassWidgetBg(rad, c1, c2, hasFocus, den));
                view.animate().scaleX(hasFocus ? 1.045f : 1f).scaleY(hasFocus ? 1.045f : 1f).setDuration(140).start();
                view.setElevation(hasFocus ? 16f * den : 8f * den);
            }
        });
    }

    private static void buildTopWidgetsBar(final Activity a, final FrameLayout root, int sw, int sh, final float den, final boolean showAll) {
        int padH = Math.round(14 * den);
        int topM = Math.round(8 * den);
        final boolean compactTwoRow = showAll && sw < Math.round(620 * den);
        boolean phoneLand = sh < Math.round(480 * den) && !compactTwoRow;
        int barH = compactTwoRow
                ? Math.max(Math.round(58 * den), Math.min(Math.round(72 * den), Math.round(sh * 0.090f)))
                : (phoneLand ? Math.round(58 * den) : Math.max(Math.round(74 * den), Math.min(Math.round(104 * den), Math.round(sh * 0.148f))));
        float rad = Math.min(18 * den, barH * 0.26f);
        int gap = Math.round(8 * den);

        LinearLayout outerBar = new LinearLayout(a);
        outerBar.setOrientation(LinearLayout.VERTICAL);
        outerBar.setClipChildren(false);
        outerBar.setClipToPadding(false);

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        outerBar.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row2 = null;
        if (compactTwoRow) {
            row2 = new LinearLayout(a);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setGravity(Gravity.CENTER_VERTICAL);
            row2.setClipChildren(false);
            row2.setClipToPadding(false);
            LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(-1, -2);
            r2lp.topMargin = Math.round(6 * den);
            outerBar.addView(row2, r2lp);
        }
        final LinearLayout secondaryRow = compactTwoRow ? row2 : bar;

        if (!showAll) {
            bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        } else {
            boolean showWc = wPref(a, "show_wc", true);
            boolean showSp = wPref(a, "show_sports", true);
            boolean showFt = wPref(a, "show_festival_v2", true);
            boolean showSt = wPref(a, "show_stats", true);

            // 1. Unified Weather + Watch/Clock 3D/8D Glass Widget (rich inline weather + live clock)
            if (showWc) {
                LinearLayout wc = new LinearLayout(a);
                wc.setOrientation(LinearLayout.HORIZONTAL);
                wc.setGravity(Gravity.CENTER_VERTICAL);
                wc.setPadding(Math.round(10 * den), Math.round(5 * den), Math.round(12 * den), Math.round(5 * den));
                wc.setElevation(8f * den);
                wireGlassFocus(wc, rad, 0x480ea5e9, 0x381e1b4b, den);

                View skyV = ClaudeWeather.createMiniSkyView(a);
                int skySz = Math.round(barH * 0.62f);
                wc.addView(skyV, new LinearLayout.LayoutParams(skySz, skySz));

                LinearLayout wCol = new LinearLayout(a);
                wCol.setOrientation(LinearLayout.VERTICAL);
                wCol.setGravity(Gravity.CENTER_VERTICAL);
                final TextView wTemp = new TextView(a);
                wTemp.setTextColor(Color.WHITE);
                wTemp.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(14 * den, barH * 0.25f));
                wTemp.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                wTemp.setSingleLine(true);
                wTemp.setShadowLayer(4f, 0f, 1f, 0xaa000000);
                wCol.addView(wTemp);

                final TextView wSub = new TextView(a);
                wSub.setTextColor(0xddbae6fd);
                wSub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(9.5f * den, barH * 0.140f));
                wSub.setSingleLine(true);
                wSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                wCol.addView(wSub);

                final TextView wRange = new TextView(a);
                wRange.setTextColor(0xcc93c5fd);
                wRange.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(8.5f * den, barH * 0.122f));
                wRange.setMaxLines(2);
                wRange.setEllipsize(android.text.TextUtils.TruncateAt.END);
                wCol.addView(wRange);

                LinearLayout.LayoutParams wclp = new LinearLayout.LayoutParams(0, -2, 1f);
                wclp.leftMargin = Math.round(6 * den);
                wc.addView(wCol, wclp);

                View div = new View(a);
                div.setBackgroundColor(0x40ffffff);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Math.max(1, Math.round(1 * den)), Math.round(barH * 0.64f));
                dlp.setMargins(Math.round(8 * den), 0, Math.round(8 * den), 0);
                wc.addView(div, dlp);

                LinearLayout cCol = new LinearLayout(a);
                cCol.setOrientation(LinearLayout.VERTICAL);
                cCol.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                final TextView clkTime = new TextView(a);
                clkTime.setTextColor(Color.WHITE);
                clkTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(14 * den, barH * 0.25f));
                clkTime.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                clkTime.setSingleLine(true);
                clkTime.setShadowLayer(4f, 0f, 1f, 0xaa000000);
                cCol.addView(clkTime);

                final TextView clkDate = new TextView(a);
                clkDate.setTextColor(0xddfde68a);
                clkDate.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(9.5f * den, barH * 0.145f));
                clkDate.setSingleLine(true);
                cCol.addView(clkDate);
                wc.addView(cCol, new LinearLayout.LayoutParams(-2, -2));

                final Runnable updateWeatherClock = new Runnable() {
                    @Override public void run() {
                        float t = ClaudeWeather.currentTemp();
                        float fl = ClaudeWeather.currentFeels();
                        wTemp.setText(Float.isNaN(t) ? "--°C" : Math.round(t) + "°C");
                        wSub.setText(ClaudeWeather.currentPlace());
                        float[] his = ClaudeWeather.dailyMax(), los = ClaudeWeather.dailyMin();
                        float hi = (his != null && his.length > 0) ? his[0] : Float.NaN;
                        float lo = (los != null && los.length > 0) ? los[0] : Float.NaN;
                        int[] rns = ClaudeWeather.dailyRain();
                        int rn = (rns != null && rns.length > 0) ? rns[0] : 0;
                        float hum = ClaudeWeather.currentHumidity();
                        String sky = ClaudeWeather.currentSky();
                        String rng = (!Float.isNaN(hi) && !Float.isNaN(lo))
                                ? (sky + " · H:" + Math.round(hi) + "° L:" + Math.round(lo) + "°" + (rn > 0 ? " · " + rn + "%" : ""))
                                : (hum >= 0 ? sky + " · Hum " + Math.round(hum) + "%"
                                : (!Float.isNaN(fl) ? sky + " · Feels " + Math.round(fl) + "°" : sky));
                        wRange.setText(rng);
                        java.util.Date now = new java.util.Date();
                        clkTime.setText(new java.text.SimpleDateFormat("h:mm:ss a", java.util.Locale.ENGLISH).format(now));
                        clkDate.setText(new java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.ENGLISH).format(now));
                    }
                };
                updateWeatherClock.run();
                weatherCbRef = updateWeatherClock;
                ClaudeWeather.ensureLoaded(a, updateWeatherClock);

                wc.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showWeatherClockModal(a); }
                });
                wc.setContentDescription("Weather and Watch");

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, barH, 1.35f);
                lp.rightMargin = gap;
                bar.addView(wc, lp);
                topBarViews.add(wc);

                // Shine overlay on weather widget
                android.view.View wcShine = new android.view.View(a);
                wcShine.setBackground(new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0x33ffffff, 0x00ffffff, 0x33ffffff}));
                wcShine.setClickable(false);
                wcShine.setFocusable(false);
                wcShine.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));
                wc.addView(wcShine);
            }

            // 2. Refined Cricket / Sports Score 3D/8D Glass Widget
            if (showSp) {
                FrameLayout spWrap = new FrameLayout(a);
                spWrap.setElevation(8f * den);
                spWrap.setFocusable(true);
                spWrap.setClickable(true);
                spWrap.setContentDescription("Cricket and Sports Scores");
                final GradientDrawable spFocusRing = new GradientDrawable();
                spFocusRing.setCornerRadius(rad);
                spFocusRing.setStroke(Math.round(2.5f * den), 0xfffacc15);
                spWrap.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override public void onFocusChange(View v, boolean hasFocus) {
                        if (android.os.Build.VERSION.SDK_INT >= 23) v.setForeground(hasFocus ? spFocusRing : null);
                        v.animate().scaleX(hasFocus ? 1.045f : 1f).scaleY(hasFocus ? 1.045f : 1f).setDuration(140).start();
                    }
                });
                ClaudeSports.Ticker ticker = new ClaudeSports.Ticker(a);
                spWrap.addView(ticker, new FrameLayout.LayoutParams(-1, -1));
                spWrap.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showSportsModal(a); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, barH, 1.45f);
                lp.rightMargin = gap;
                secondaryRow.addView(spWrap, lp);
                topBarViews.add(spWrap);

                // Shine overlay on sports widget
                android.view.View spShine = new android.view.View(a);
                spShine.setBackground(new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0x33ffffff, 0x00ffffff, 0x33ffffff}));
                spShine.setClickable(false);
                spShine.setFocusable(false);
                spShine.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
                spWrap.addView(spShine);
            }

            // 3. Refined Festival Calendar 3D/8D Glass Widget
            if (showFt) {
                LinearLayout ft = new LinearLayout(a);
                ft.setOrientation(LinearLayout.HORIZONTAL);
                ft.setGravity(Gravity.CENTER_VERTICAL);
                ft.setPadding(Math.round(10 * den), Math.round(6 * den), Math.round(10 * den), Math.round(6 * den));
                ft.setElevation(8f * den);
                wireGlassFocus(ft, rad, 0x48d97706, 0x387c3aed, den);

                LinearLayout badge = new LinearLayout(a);
                badge.setOrientation(LinearLayout.VERTICAL);
                badge.setGravity(Gravity.CENTER);
                GradientDrawable bgB = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xffffb703, 0xffe85d04});
                bgB.setCornerRadius(10 * den);
                bgB.setStroke(Math.max(1, Math.round(1.2f * den)), 0x77fed7aa);
                badge.setBackground(bgB);
                int bSz = Math.round(barH * 0.62f);
                final TextView fDay = new TextView(a);
                fDay.setText("--");
                fDay.setTextColor(Color.WHITE);
                fDay.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(13 * den, barH * 0.24f));
                fDay.setTypeface(Typeface.DEFAULT_BOLD);
                fDay.setGravity(Gravity.CENTER);
                badge.addView(fDay);
                final TextView fMon = new TextView(a);
                fMon.setText("FEST");
                fMon.setTextColor(0xfffff3c4);
                fMon.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(8 * den, barH * 0.12f));
                fMon.setTypeface(Typeface.DEFAULT_BOLD);
                fMon.setGravity(Gravity.CENTER);
                badge.addView(fMon);
                ft.addView(badge, new LinearLayout.LayoutParams(bSz, bSz));

                // Shine overlay on festival widget
                android.view.View ftShine = new android.view.View(a);
                ftShine.setBackground(new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0x33ffffff, 0x00ffffff, 0x33ffffff}));
                ftShine.setClickable(false);
                ftShine.setFocusable(false);
                ftShine.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));
                ft.addView(ftShine);

                LinearLayout fCol = new LinearLayout(a);
                fCol.setOrientation(LinearLayout.VERTICAL);
                fCol.setGravity(Gravity.CENTER_VERTICAL);
                final TextView fName = new TextView(a);
                fName.setText("Upcoming Festival");
                fName.setTextColor(Color.WHITE);
                fName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(10.5f * den, barH * 0.165f));
                fName.setTypeface(Typeface.DEFAULT_BOLD);
                fName.setMaxLines(2);
                fName.setEllipsize(android.text.TextUtils.TruncateAt.END);
                fCol.addView(fName);
                final TextView fWhen = new TextView(a);
                fWhen.setText("Calendar");
                fWhen.setTextColor(0xfffde68a);
                fWhen.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(8.5f * den, barH * 0.130f));
                fWhen.setSingleLine(true);
                fWhen.setEllipsize(android.text.TextUtils.TruncateAt.END);
                fCol.addView(fWhen);
                final TextView fNext = new TextView(a);
                fNext.setTextColor(0xddfed7aa);
                fNext.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(8f * den, barH * 0.115f));
                fNext.setSingleLine(true);
                fNext.setEllipsize(android.text.TextUtils.TruncateAt.END);
                fCol.addView(fNext);

                LinearLayout.LayoutParams fclp = new LinearLayout.LayoutParams(0, -2, 1f);
                fclp.leftMargin = Math.round(8 * den);
                ft.addView(fCol, fclp);

                final Runnable updateFest = new Runnable() {
                    @Override public void run() {
                        java.util.List<String[]> list = ClaudeWeather.upcomingFestivals();
                        if (!list.isEmpty()) {
                            String[] first = list.get(0);
                            fDay.setText(first[0]);
                            fMon.setText(first[1]);
                            fName.setText(first[3]);
                            fWhen.setText(first[4] + " · " + first[2]);
                            if (list.size() > 1) {
                                String[] sec = list.get(1);
                                fNext.setText("Next: " + sec[3] + " (" + sec[2] + ")");
                                fNext.setVisibility(View.VISIBLE);
                            } else {
                                fNext.setVisibility(View.GONE);
                            }
                        } else {
                            fDay.setText(new java.text.SimpleDateFormat("d", java.util.Locale.ENGLISH).format(new java.util.Date()));
                            fMon.setText(new java.text.SimpleDateFormat("MMM", java.util.Locale.ENGLISH).format(new java.util.Date()).toUpperCase(java.util.Locale.ENGLISH));
                            String fn = ClaudeWeather.currentFestival();
                            fName.setText(fn != null && !fn.isEmpty() ? fn : "No major festival today");
                            fWhen.setText(new java.text.SimpleDateFormat("EEEE, d MMM", java.util.Locale.ENGLISH).format(new java.util.Date()));
                            fNext.setVisibility(View.GONE);
                        }
                    }
                };
                updateFest.run();
                festCbRef = updateFest;
                ClaudeWeather.ensureLoaded(a, updateFest);

                ft.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showFestivalsModal(a); }
                });
                ft.setContentDescription("Upcoming Festivals");

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, barH, 1.30f);
                lp.rightMargin = (compactTwoRow && !showSt) ? 0 : gap;
                secondaryRow.addView(ft, lp);
                topBarViews.add(ft);
            }

            // 4. Compact RAM & Speed Glass Pill (no 4-dial clutter)
            if (showSt) {
                View sys = ClaudeStats.compactPill(a, barH);
                android.widget.FrameLayout sysWrap = new android.widget.FrameLayout(a);
                sysWrap.addView(sys, new android.widget.FrameLayout.LayoutParams(-1, -1));
                android.view.View stShine = new android.view.View(a);
                stShine.setBackground(new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[] {0x33ffffff, 0x00ffffff, 0x33ffffff}));
                stShine.setClickable(false);
                stShine.setFocusable(false);
                stShine.setLayoutParams(new android.widget.FrameLayout.LayoutParams(-1, -1));
                sysWrap.addView(stShine);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, barH);
                lp.rightMargin = compactTwoRow ? 0 : gap;
                secondaryRow.addView(sysWrap, lp);
                topBarViews.add(sys);
            }

            if (compactTwoRow && !showSp && !showFt && !showSt) {
                row2.setVisibility(View.GONE);
            }

            // If user hid Weather+Clock in compact mode or hid all widgets in landscape, keep spacer so Manage stays right-aligned
            if ((compactTwoRow && !showWc) || (!showWc && !showSp && !showFt && !showSt)) {
                bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }

        // 5. Polished Remove / Manage Widgets 3D/8D Glass Button (always accessible at top-right)
        LinearLayout mgr = new LinearLayout(a);
        mgr.setOrientation(LinearLayout.VERTICAL);
        mgr.setGravity(Gravity.CENTER);
        int mgrW = showAll ? Math.round(barH * 0.92f) : -2;
        int mgrH = showAll ? barH : Math.round(38 * den);
        mgr.setPadding(Math.round(10 * den), Math.round(4 * den), Math.round(10 * den), Math.round(4 * den));
        mgr.setElevation(8f * den);
        wireGlassFocus(mgr, showAll ? rad : 19 * den, 0x48334155, 0x380f172a, den);

        TextView mgrIco = new TextView(a);
        mgrIco.setText(showAll ? "⊞" : "＋ Widgets");
        mgrIco.setTextColor(Color.WHITE);
        mgrIco.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, (showAll ? 17f : 12.5f) * den);
        mgrIco.setTypeface(Typeface.DEFAULT_BOLD);
        mgrIco.setGravity(Gravity.CENTER);
        mgr.addView(mgrIco);
        if (showAll) {
            TextView mgrLbl = new TextView(a);
            mgrLbl.setText("Widgets");
            mgrLbl.setTextColor(0xddcbd5e1);
            mgrLbl.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 10f * den);
            mgrLbl.setTypeface(Typeface.DEFAULT_BOLD);
            mgrLbl.setGravity(Gravity.CENTER);
            mgr.addView(mgrLbl);
        }
        mgr.setContentDescription("Remove or Manage Widgets");
        mgr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showManageWidgetsModal(a); }
        });
        mgr.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                setWPref(a, "show_all", !showAll);
                return true;
            }
        });
        bar.addView(mgr, new LinearLayout.LayoutParams(mgrW, mgrH));
        topBarViews.add(mgr);

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        blp.leftMargin = padH;
        blp.rightMargin = padH;
        blp.topMargin = topM;
        root.addView(outerBar, blp);

        // Live 1-second clock ticker for the unified Weather+Watch widget
        if (homeTickRef != null) H.removeCallbacks(homeTickRef);
        homeTickRef = new Runnable() {
            @Override public void run() {
                if (!showing() || view == null || !ClaudeLife.visible) { homeTickRef = null; return; }
                if (weatherCbRef != null) {
                    try { weatherCbRef.run(); } catch (Throwable ignore) {}
                }
                H.postDelayed(this, 1000L);
            }
        };
        H.postDelayed(homeTickRef, 1000L);
    }

    /** Fixed bottom-left Music Mini-Player widget: anchored with Gravity.BOTTOM|LEFT so it NEVER drifts upward. */
    private static void buildMusicMiniPlayer(final Activity a, final FrameLayout root, int sw, int sh, final float den) {
        int mh = Math.max(Math.round((sh < Math.round(480 * den) ? 44 : 54) * den), Math.min(Math.round(68 * den), Math.round(sh * 0.10f)));   // owner 2026-11-30: smaller widget
        int mw = sw < Math.round(500 * den) ? Math.round(sw * 0.72f) : Math.min(Math.round(sw * 0.54f), Math.round(420 * den));

        ClaudeSet.GlassSpec gs = ClaudeSet.activeGlass(a);
        int accent = gs != null ? gs.accent : 0xff7c3aed;

        // Zero outer card frame or corners: 4 unified transparent crystal-glass circular orbs directly over wallpaper.
        boolean phoneShort = sh < Math.round(480 * den);
        final int sz = Math.round((phoneShort ? 42 : 52) * den);
        final int gap = Math.round((phoneShort ? 4 : 8) * den);
        LinearLayout m = new LinearLayout(a);
        m.setOrientation(LinearLayout.HORIZONTAL);
        m.setGravity(Gravity.CENTER_VERTICAL);
        m.setPadding(Math.round(2 * den), Math.round(4 * den), Math.round(2 * den), Math.round(1 * den));
        m.setBackground(null);
        m.setClipChildren(false);
        m.setClipToPadding(false);

        final FrameLayout disc = crystalIconOrb(a, ClaudeIcon.MUSIC, Color.WHITE, false, "Music and Radio", sz, den,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try { hide(a); ClaudeMode.homeLeave(a, 1); } catch (Throwable ignore) {}
                    }
                });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(sz, sz);
        dlp.rightMargin = gap;
        m.addView(disc, dlp);

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        final TextView title = new TextView(a);
        title.setText("Music");
        title.setTextColor(Color.WHITE);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 15.5f * den);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setShadowLayer(6f, 0f, 2f, 0xee000000);
        info.addView(title);

        final TextView sub = new TextView(a);
        sub.setText("Ready · Tap Play");
        sub.setTextColor(0xffe2e8f0);
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 12f * den);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setShadowLayer(6f, 0f, 2f, 0xee000000);
        info.addView(sub);

        // owner 2026-11-30: no text next to the music icon (Music & Radio is the whole app, not one song): icon + prev / play / next only
        info.setVisibility(View.GONE);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, -2, 0f);
        m.addView(info, ilp);

        final FrameLayout prev = crystalIconOrb(a, ClaudeIcon.PREV, Color.WHITE, false, "Previous Track", sz, den, null);
        final FrameLayout play = crystalIconOrb(a, ClaudeIcon.PLAY, Color.WHITE, false, "Play or Pause", sz, den, null);
        final FrameLayout next = crystalIconOrb(a, ClaudeIcon.NEXT, Color.WHITE, false, "Next Track", sz, den, null);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(sz, sz);
        blp.rightMargin = gap;
        m.addView(prev, blp);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(sz, sz);
        plp.rightMargin = gap;
        m.addView(play, plp);
        m.addView(next, new LinearLayout.LayoutParams(sz, sz));

        bottomBarViews.add(disc);
        bottomBarViews.add(prev);
        bottomBarViews.add(play);
        bottomBarViews.add(next);

        final String[] lastMusicText = {null, null};
        final int[] lastMusicPlay = {-1};
        final Runnable syncMusic = new Runnable() {
            @Override public void run() {
                boolean playing = false;
                String tStr = "Music & Radio";
                String sStr = "Ready · Tap Play";
                try {
                    if (ytMusicOwns()) {
                        playing = ClaudeYtWeb.bgMusicPlaying();
                        tStr = ClaudeYtWeb.bgMusicTitle();
                        sStr = "YouTube Music · " + (playing ? "Playing" : "Paused");
                    } else if (ClaudeOfflineMusic.playingNow()) {
                        playing = true;
                        tStr = ClaudeOfflineMusic.currentTitle();
                        sStr = "Music Player+ · Playing";
                    } else if (ClaudeMode.hasAnyAudioSession() || ClaudeMode.isPlaying()) {
                        playing = !ClaudeMode.audioPaused();
                        tStr = ClaudeMode.audioTitle();
                        String kStr = ClaudeMode.audioKind();
                        sStr = (kStr != null && kStr.length() > 0 ? kStr + " · " : "") + (playing ? "Playing" : "Paused");
                    } else {
                        android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(android.content.Context.AUDIO_SERVICE);
                        if (am != null && am.isMusicActive()) {
                            playing = true;
                            tStr = "Background Audio";
                            sStr = "Playing";
                        }
                    }
                } catch (Throwable ignore) {}
                if (tStr == null) tStr = "Music & Radio";
                if (sStr == null) sStr = "Ready · Tap Play";
                if (!tStr.equals(lastMusicText[0])) {
                    lastMusicText[0] = tStr;
                    title.setText(tStr);
                }
                if (!sStr.equals(lastMusicText[1])) {
                    lastMusicText[1] = sStr;
                    sub.setText(sStr);
                }
                int wantPlay = playing ? 1 : 0;
                if (lastMusicPlay[0] != wantPlay) {
                    lastMusicPlay[0] = wantPlay;
                    if (play.getChildCount() > 1 && play.getChildAt(1) instanceof android.widget.ImageView) {
                        ((android.widget.ImageView) play.getChildAt(1)).setImageDrawable(
                                new ClaudeIcon(playing ? ClaudeIcon.PAUSE : ClaudeIcon.PLAY, 0x00000000, Color.WHITE));
                    }
                    play.setContentDescription(playing ? "Pause" : "Play");
                }
            }
        };
        syncMusic.run();

        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { hide(a); ClaudeMode.homeLeave(a, 1); } catch (Throwable ignore) {}
            }
        });

        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (ytMusicOwns()) ClaudeYtWeb.bgMusicStep(a, -1);
                    else if (ClaudeOfflineMusic.playingNow() || ClaudeOfflineMusic.hasSession()) ClaudeOfflineMusic.playPrev(a);
                    else if (ClaudeMode.hasAnyAudioSession()) ClaudeMode.svcStep(a, -1);
                    else ClaudeMode.startAudioFromHome(a, -1);
                } catch (Throwable ignore) {}
                H.postDelayed(syncMusic, 250);
                H.postDelayed(syncMusic, 1200);
            }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (ytMusicOwns()) ClaudeYtWeb.bgMusicToggle(a);
                    else if (ClaudeOfflineMusic.playingNow() || ClaudeOfflineMusic.hasSession()) ClaudeOfflineMusic.togglePlayPause(a);
                    else if (ClaudeMode.hasAnyAudioSession()) ClaudeMode.svcToggle(a);
                    else ClaudeMode.startAudioFromHome(a, 0);
                } catch (Throwable ignore) {}
                H.postDelayed(syncMusic, 250);
                H.postDelayed(syncMusic, 1200);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (ytMusicOwns()) ClaudeYtWeb.bgMusicStep(a, 1);
                    else if (ClaudeOfflineMusic.playingNow() || ClaudeOfflineMusic.hasSession()) ClaudeOfflineMusic.playNext(a);
                    else if (ClaudeMode.hasAnyAudioSession()) ClaudeMode.svcStep(a, 1);
                    else ClaudeMode.startAudioFromHome(a, 1);
                } catch (Throwable ignore) {}
                H.postDelayed(syncMusic, 250);
                H.postDelayed(syncMusic, 1200);
            }
        });

        if (musicTickRef != null) H.removeCallbacks(musicTickRef);
        musicTickRef = new Runnable() {
            @Override public void run() {
                if (!showing() || !m.isAttachedToWindow()) { musicTickRef = null; return; }
                if (!ClaudeLife.visible) return;
                syncMusic.run();
                H.postDelayed(this, 2000L);
            }
        };
        H.postDelayed(musicTickRef, 2000L);

        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
        mlp.leftMargin = Math.round(2 * den);
        mlp.bottomMargin = Math.round(1 * den);
        root.addView(m, mlp);
    }

    /** The home music widget drives YT Music when it is playing in the hidden player, or when it is the last thing played and nothing else plays. */
    static volatile boolean ytOpened;      // TV: Home shows again when S.TV+ comes back from YT TV
    private static boolean ytMusicOwns() {
        try {
            if (ClaudeYtWeb.bgMusicPlaying()) return true;
            if (!ClaudeYtWeb.hasMusicResume()) return false;
            if (ClaudeOfflineMusic.playingNow()) return false;
            if (ClaudeMode.hasAnyAudioSession() && !ClaudeMode.audioPaused()) return false;
            return true;
        } catch (Throwable t) { return false; }
    }

    /** Pure Clear 8D/3D Crystal Orb background (sapphire-obsidian jewel body + continuous prism rim + meniscus sheen). */
    private static android.graphics.drawable.Drawable crystalOrbBg(boolean focused, boolean activeTint, float den) {
        int[] cols = focused
                ? new int[] {0x5c22d3ee, 0x280c4a6e, 0x440ea5e9}
                : activeTint
                    ? new int[] {0x4cfbbf24, 0x2278350f, 0x36b45309}
                    : new int[] {0x4214284b, 0x1e070e1c, 0x2e1e3a8a};
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, cols);
        body.setShape(GradientDrawable.OVAL);
        int rim = focused ? 0xff22d3ee : (activeTint ? 0xeefbbf24 : 0xd0bae6fd);
        body.setStroke(Math.max(1, Math.round((focused ? 2.6f : 1.8f) * den)), rim);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {body, crystalSheen(0f, true)});
    }

    private static android.graphics.drawable.Drawable ovalGlass3D(int c1, int c2, boolean focused, float den) {
        return crystalOrbBg(focused, false, den);
    }

    private static boolean isMusicMuted(android.content.Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(android.content.Context.AUDIO_SERVICE);
            return am != null && (am.isStreamMute(android.media.AudioManager.STREAM_MUSIC)
                    || am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0);
        } catch (Throwable ignore) { return false; }
    }

    private static FrameLayout crystalIconOrb(final Activity a, int iconType, int glyphColor, final boolean activeTint,
            String desc, int sz, final float den, View.OnClickListener onClick) {
        final FrameLayout orb = new FrameLayout(a);
        orb.setBackground(crystalOrbBg(false, activeTint, den));
        orb.setElevation(4f * den);
        orb.setFocusable(true);
        orb.setClickable(true);
        orb.setContentDescription(desc);

        // Tight icon depth shadow (`0x42000000 -> 0x16000000 -> 0x00000000`) strictly behind centered orb glyph
        View cushionV = new View(a);
        GradientDrawable cushion = new GradientDrawable();
        cushion.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        cushion.setColors(new int[] {0x42000000, 0x16000000, 0x00000000});
        cushion.setGradientRadius(sz * 0.28f);
        cushionV.setBackground(cushion);
        orb.addView(cushionV, new FrameLayout.LayoutParams(-1, -1));

        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iv.setImageDrawable(new ClaudeIcon(iconType, 0x00000000, glyphColor));
        int icoPad = Math.round(sz * (sz <= Math.round(38 * den) ? 0.22f : 0.25f));
        iv.setPadding(icoPad, icoPad, icoPad, icoPad);
        orb.addView(iv, new FrameLayout.LayoutParams(-1, -1));

        orb.setTag(activeTint);
        orb.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                boolean tint = Boolean.TRUE.equals(v.getTag());
                v.setBackground(crystalOrbBg(hasFocus, tint, den));
                v.animate().scaleX(hasFocus ? 1.14f : 1f).scaleY(hasFocus ? 1.14f : 1f)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).setDuration(140).start();
                v.setElevation(hasFocus ? 10f * den : 4f * den);
            }
        });
        orb.setOnClickListener(onClick);
        return orb;
    }

    /** Single Transparent Frosted Crystal Glass Menu Orb on bottom-right (Music widget sits bottom-left; Search stays inside IPTV). */
    private static void buildBottomRightOrbs(final Activity a, FrameLayout root, final float den) {
        boolean phoneShort = root.getResources().getDisplayMetrics().heightPixels < Math.round(480 * den);
        final int sz = Math.round((phoneShort ? 42 : 52) * den);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(2 * den), Math.round(4 * den), Math.round(2 * den), Math.round(1 * den));
        row.setClipChildren(false);
        row.setClipToPadding(false);

        FrameLayout menuOrb = crystalIconOrb(a, ClaudeIcon.GEAR, 0xffffffff, false, "Menu and Settings", sz, den,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openMenuHere(a); }
                });

        row.addView(menuOrb, new LinearLayout.LayoutParams(sz, sz));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
        lp.rightMargin = Math.round(2 * den);
        lp.bottomMargin = Math.round(1 * den);
        root.addView(row, lp);

        cornerMenuRef = menuOrb;
        bottomBarViews.add(menuOrb);
    }

    private static void closeWidgetModal() {
        if (widgetModal != null) {
            try {
                if (widgetModal.getParent() instanceof ViewGroup) {
                    ((ViewGroup) widgetModal.getParent()).removeView(widgetModal);
                }
            } catch (Throwable ignore) {}
            widgetModal = null;
            if (showing() && !ClaudeSet.showing() && wheelRef != null) {
                updateTileFocus(lastWheelIdx, false);
            }
        }
    }

    private static FrameLayout openWidgetModal(final Activity a, String title) {
        closeWidgetModal();
        if (view == null) return null;
        float den = a.getResources().getDisplayMetrics().density;
        FrameLayout backdrop = new FrameLayout(a);
        backdrop.setBackgroundColor(0xaa040712);
        backdrop.setClickable(true);
        backdrop.setElevation(60f * den);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeWidgetModal(); }
        });

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setPadding(Math.round(22 * den), Math.round(18 * den), Math.round(22 * den), Math.round(18 * den));
        card.setBackground(glassWidgetBg(24 * den, 0xee0f172a, 0xee1e1b4b, false, den));
        card.setElevation(24f * den);

        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView ttl = new TextView(a);
        ttl.setText(title);
        ttl.setTextColor(Color.WHITE);
        ttl.setTextSize(18f);
        ttl.setTypeface(Typeface.DEFAULT_BOLD);
        hdr.addView(ttl, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView closeBtn = new TextView(a);
        closeBtn.setText("✕");
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setTextSize(15f);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(Math.round(12 * den), Math.round(6 * den), Math.round(12 * den), Math.round(6 * den));
        wireGlassFocus(closeBtn, 14 * den, 0x66ef4444, 0x66991b1b, den);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeWidgetModal(); }
        });
        hdr.addView(closeBtn);
        card.addView(hdr);

        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int mw = Math.min(Math.round(dm.widthPixels * 0.72f), Math.round(560 * den));
        final int mh = Math.round(dm.heightPixels * 0.76f);
        android.widget.ScrollView sv = new android.widget.ScrollView(a) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxSpec = android.view.View.MeasureSpec.makeMeasureSpec(Math.max(120, mh - Math.round(72 * den)), android.view.View.MeasureSpec.AT_MOST);
                super.onMeasure(widthMeasureSpec, Math.min(heightMeasureSpec, maxSpec));
            }
        };
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, Math.round(12 * den), 0, 0);
        sv.addView(body);
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(mw, -2, Gravity.CENTER);
        backdrop.addView(card, clp);
        card.setTag(body);

        view.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        backdrop.bringToFront();
        widgetModal = backdrop;
        closeBtn.requestFocus();
        return backdrop;
    }

    private static void addModalRow(final Activity a, LinearLayout body, String label, String status, int c1, int c2, final Runnable onClick) {
        float den = a.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(16 * den), Math.round(12 * den), Math.round(16 * den), Math.round(12 * den));
        if (onClick != null) {
            wireGlassFocus(row, 16 * den, c1, c2, den);
        } else {
            row.setBackground(glassWidgetBg(16 * den, c1, c2, false, den));
            row.setClickable(false);
            row.setFocusable(false);
        }

        TextView l = new TextView(a);
        l.setText(label);
        l.setTextColor(Color.WHITE);
        l.setTextSize(14.5f);
        l.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView s = new TextView(a);
        s.setText(status);
        s.setTextColor(0xffbae6fd);
        s.setTextSize(13f);
        s.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(s);

        if (onClick != null) {
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onClick.run(); }
            });
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Math.round(8 * den);
        body.addView(row, lp);
    }

    private static void showManageWidgetsModal(final Activity a) {
        FrameLayout m = openWidgetModal(a, "Manage Home Widgets");
        if (m == null) return;
        LinearLayout card = (LinearLayout) m.getChildAt(0);
        LinearLayout body = (LinearLayout) card.getTag();
        final boolean allOn = wPref(a, "show_all", true);
        addModalRow(a, body, allOn ? "Remove All Top Widgets" : "Restore Top Widgets Bar", allOn ? "Hide" : "Show",
                allOn ? 0x99b91c1c : 0x99059669, allOn ? 0x997f1d1d : 0x99065f46, new Runnable() {
            @Override public void run() { closeWidgetModal(); setWPref(a, "show_all", !allOn); }
        });
        final String[][] items = {
            {"show_wc", "Weather + Watch Widget"},
            {"show_sports", "World Sports & News"},
            {"show_festival_v2", "Festival Calendar"},
            {"show_stats", "RAM & Speed Pill"},
            {"show_music_v2", "Home Music Mini-Player"}
        };
        for (final String[] it : items) {
            final boolean on = wPref(a, it[0], true);
            addModalRow(a, body, it[1], on ? "ON" : "OFF",
                    on ? 0x881d4ed8 : 0x661e293b, on ? 0x88312e81 : 0x660f172a, new Runnable() {
                @Override public void run() { closeWidgetModal(); setWPref(a, it[0], !on); }
            });
        }
    }

    private static void showWeatherClockModal(final Activity a) {
        FrameLayout m = openWidgetModal(a, ClaudeWeather.currentPlace() + " · Weather & Watch");
        if (m == null) return;
        LinearLayout card = (LinearLayout) m.getChildAt(0);
        LinearLayout body = (LinearLayout) card.getTag();
        float den = a.getResources().getDisplayMetrics().density;

        TextView now = new TextView(a);
        float t = ClaudeWeather.currentTemp();
        String curLine = (Float.isNaN(t) ? "--°C" : Math.round(t) + "°C") + " · " + ClaudeWeather.currentSky();
        if (!Float.isNaN(ClaudeWeather.currentFeels())) curLine += " · Feels " + Math.round(ClaudeWeather.currentFeels()) + "°C";
        if (ClaudeWeather.currentHumidity() >= 0) curLine += " · " + ClaudeWeather.currentHumidity() + "% RH";
        if (!Float.isNaN(ClaudeWeather.currentWind())) curLine += " · Wind " + Math.round(ClaudeWeather.currentWind()) + " km/h";
        now.setText(curLine);
        now.setTextColor(0xfffde68a);
        now.setTextSize(14f);
        now.setTypeface(Typeface.DEFAULT_BOLD);
        now.setPadding(0, 0, 0, Math.round(10 * den));
        body.addView(now);

        String rain = ClaudeWeather.currentRainNext();
        if (rain != null && !rain.isEmpty()) {
            TextView rTv = new TextView(a);
            rTv.setText("Next rain: " + rain);
            rTv.setTextColor(0xff93c5fd);
            rTv.setTextSize(13f);
            rTv.setPadding(0, 0, 0, Math.round(10 * den));
            body.addView(rTv);
        }

        float[] mx = ClaudeWeather.dailyMax(), mn = ClaudeWeather.dailyMin();
        int[] rn = ClaudeWeather.dailyRain();
        String[] labels = {"Today", "Tomorrow", "Day After"};
        for (int i = 0; i < Math.min(3, mx.length); i++) {
            addModalRow(a, body, labels[i], Math.round(mx[i]) + "° / " + Math.round(mn[i]) + "° · Rain " + (i < rn.length ? rn[i] : 0) + "%",
                    0x661e3a5f, 0x660f172a, null);
        }

        addModalRow(a, body, "Android Date & Time Settings", "Settings →", 0x880284c7, 0x881e40af, new Runnable() {
            @Override public void run() {
                closeWidgetModal();
                try { a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_DATE_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignore) {}
            }
        });
    }

    private static void showSportsModal(final Activity a) {
        FrameLayout m = openWidgetModal(a, "Cricket & Live Sports");
        if (m == null) return;
        LinearLayout card = (LinearLayout) m.getChildAt(0);
        LinearLayout body = (LinearLayout) card.getTag();
        java.util.List<ClaudeSports.Item> list = ClaudeSports.items();
        if (list.isEmpty()) {
            addModalRow(a, body, "Fetching live scores…", "Wait", 0x661e293b, 0x660f172a, null);
        } else {
            int max = Math.min(12, list.size());
            for (int i = 0; i < max; i++) {
                ClaudeSports.Item it = list.get(i);
                addModalRow(a, body, it.text, it.tag, 0x771e293b, 0x770f172a, null);
            }
        }
    }

    private static void showFestivalsModal(final Activity a) {
        FrameLayout m = openWidgetModal(a, "Upcoming Indian Festivals");
        if (m == null) return;
        LinearLayout card = (LinearLayout) m.getChildAt(0);
        LinearLayout body = (LinearLayout) card.getTag();
        java.util.List<String[]> list = ClaudeWeather.upcomingFestivals();
        if (list.isEmpty()) {
            addModalRow(a, body, "Loading festival calendar…", "Wait", 0x663b0f42, 0x661f1648, null);
        } else {
            for (String[] f : list) {
                addModalRow(a, body, f[3] + " (" + f[0] + " " + f[1] + ", " + f[2] + ")", f[4],
                        0x774c1d95, 0x77831843, null);
            }
        }
    }



    private static final int[] tileColor = new int[16];

    /** Which logo picture each Home tile uses. */
    private static String logoFor(Object[] t) {
        String n = (String) t[0];
        if ("Jio TV".equals(n)) return "logo_jio_exact.png";
        if ("IPTV".equals(n)) return "logo_iptv_exact.png";
        if ("S.TV".equals(n)) return "logo_stv_exact.png";
        if ("YT TV".equals(n)) return "logo_yttv_exact.png";
        if (n.startsWith("S.OTT")) return "logo_sott_exact.png";
        if (n.toUpperCase(java.util.Locale.US).startsWith("S.MUSIC")) return "logo_smusic_exact.png";
        if (n.startsWith("Music")) return "logo_music_player_exact.png";
        if (n.startsWith("Video")) return "logo_video_player_exact.png";
        if (n.startsWith("Radio")) return "logo_radio_exact.png";
        return null;
    }

    /** The colour of the rim of a round logo picture, so a card in that colour hides where the circle ends. */
    private static int edgeColor(android.graphics.Bitmap bm, int fallback) {
        int w = bm.getWidth(), h = bm.getHeight();
        float cx = w / 2f, cy = h / 2f, maxR = Math.min(w, h) / 2f;
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int k = 0; k < 24; k++) {
            double ang = k * Math.PI * 2 / 24;
            int found = -1;
            for (float rr = maxR - 1; rr > maxR * 0.35f; rr -= 2) {
                int x = (int) (cx + Math.cos(ang) * rr), y = (int) (cy + Math.sin(ang) * rr);
                if (x < 0 || y < 0 || x >= w || y >= h) continue;
                if (Color.alpha(bm.getPixel(x, y)) >= 235) { found = (int) (rr * 0.90f); break; }
            }
            if (found < 0) continue;
            int p = bm.getPixel((int) (cx + Math.cos(ang) * found), (int) (cy + Math.sin(ang) * found));
            r += Color.red(p); g += Color.green(p); b += Color.blue(p);
            n++;
        }
        return n < 6 ? fallback : Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
    }

    /** A Home tile as a rounded-square card, like the TV launcher app cards: the colour of its logo, the logo, its name, a glass shine. */
    private static View squareCard(final Activity a, final ViewGroup wheel, final Object[] t, int idx) {
        // TABLET: the card is an IPTV-style pill (dark square, logo, name under it)
        {
            int[] g0 = (int[]) t[7];
            android.graphics.Bitmap lb0 = logoFor(t) == null ? null : asset(a, logoFor(t));
            if (lb0 == null && ("Google Accounts".equals(t[0]) || "MicroG".equals(t[0]))) {
                lb0 = createGoogleAccountBitmap();
            }
            if (idx >= 0 && idx < tileColor.length) tileColor[idx] = lb0 == null ? g0[0] : ClaudePills.vivid(lb0, g0[0]);   // background tint still follows the logo
            String rawTitle = (String) t[0];
            String dispTitle = rawTitle == null ? "" : rawTitle.toUpperCase(java.util.Locale.ROOT);
            final View pill = ClaudeWheel.pill(a, lb0, dispTitle);
            pill.setContentDescription(dispTitle);
            final int mode0 = (Integer) t[4];
            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (wheel instanceof ClaudeWheel) {                     // a side card: scroll it to the middle; the middle card opens its app
                        ClaudeWheel w = (ClaudeWheel) wheel;
                        int at = -1;
                        for (int i = 0; i < w.count(); i++) if (w.itemAt(i) == pill) { at = i; break; }
                        if (at >= 0 && at != w.selected()) { w.moveTo(at, true); ClaudeHome.updateTileFocus(at, true); return; }
                    }
                    open(a, pill, wheel, mode0);
                }
            });
            return pill;
        }
    }

    private static View squareCardOld(final Activity a, final ViewGroup wheel, final Object[] t, int idx) {
        final float dn = a.getResources().getDisplayMetrics().density * 1.6f;      // TABLET: bigger cards for fingers
        final int w = Math.round(190 * dn), h = Math.round(250 * dn);
        final float rad = 24 * dn;
        int[] g = (int[]) t[7];

        FrameLayout card = new FrameLayout(a);
        card.setMinimumWidth(w);
        card.setMinimumHeight(h);
        android.graphics.Bitmap lb = logoFor(t) == null ? null : asset(a, logoFor(t));
        if (lb == null && ("Google Accounts".equals(t[0]) || "MicroG".equals(t[0]))) {
            lb = createGoogleAccountBitmap();
        }
        int base = lb == null ? g[0] : ClaudePills.vivid(lb, g[0]);                       // the card is the colour of the logo itself
        if (idx >= 0 && idx < tileColor.length) tileColor[idx] = base;
        card.setBackground(ClaudePills.glassCard(base, rad, dn));                 // TABLET: colourful glass
        card.setLayerType(View.LAYER_TYPE_HARDWARE, null);                       // turned and moved as a picture: much cheaper per frame
        card.setClipToOutline(true);
        card.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); o.setAlpha(0f); }
        });

        if (lb != null) {
            ImageView logo = new ImageView(a);
            logo.setImageBitmap(lb);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = Math.round(8 * dn);
            logo.setPadding(pad, pad, pad, pad);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, Math.round(h * 0.74f), Gravity.TOP);
            lp.topMargin = Math.round(h * 0.04f);
            card.addView(logo, lp);
        }
        TextView name = new TextView(a);
        name.setText((String) t[0]);
        name.setTextColor(0xffffffff);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ((String) t[0]).length() > 11 ? 17 * dn : 20 * dn);
        name.setShadowLayer(8f, 0f, 2f, 0xcc000000);
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER);
        card.addView(name, new FrameLayout.LayoutParams(-2, Math.round(h * 0.2f), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        // crisp subtle 3D crystal top shine on every card (zero milky haze); selected one gets the neon frame
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x2EFFFFFF, 0x0EFFFFFF, 0x00FFFFFF});
        shine.setCornerRadius(rad);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x00000000, 0x28000000});
        shade.setCornerRadius(rad);
        GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(rad);
        rim.setStroke(Math.max(1, Math.round(1.3f * dn)), 0x4438BDF8);
        android.graphics.drawable.LayerDrawable plain = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {shine, shade, rim});
        android.graphics.drawable.LayerDrawable lit = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                shine.getConstantState().newDrawable(), shade.getConstantState().newDrawable(), new ClaudePills.NeonFrame(rad, dn)});
        android.graphics.drawable.StateListDrawable fg = new android.graphics.drawable.StateListDrawable();
        fg.addState(new int[] {android.R.attr.state_selected}, lit);
        fg.addState(new int[] {}, plain);
        card.setForeground(fg);

        final int mode = (Integer) t[4];
        final View self = card;
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { open(a, self, wheel, mode); }
        });
        card.setFocusable(true);
        card.setClickable(true);
        return card;
    }

    private static View tile(final Activity a, final ViewGroup column, final Object[] t, int d, List<ClaudeOrb> orbs) {

        LinearLayout box = new LinearLayout(a);

        box.setOrientation(LinearLayout.VERTICAL);

        box.setGravity(Gravity.CENTER_HORIZONTAL);

        box.setPadding(d / 7, d / 40, d / 7, d / 40);      // wider gap between the pills

        box.setClipChildren(false);

        box.setClipToPadding(false);



        final ClaudeOrb orb = makeOrb(a, t);

        orbs.add(orb);

        box.addView(orb, new LinearLayout.LayoutParams(Math.round(d * 1.1f), Math.round(d * 1.10f)));

        LinearLayout pill = new NeonPill(a, ((int[]) t[7])[0], ((int[]) t[7])[1], orbs.size() * 0.55f);

        pill.setGravity(Gravity.CENTER_VERTICAL);

        GradientDrawable pg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, (int[]) t[7]);

        pg.setCornerRadius(d);

        pg.setStroke(3, ClaudeGloss.mix(((int[]) t[7])[1], 0xffffffff, 0.35f));

        pill.setPadding(Math.round(d * 0.05f), 0, Math.round(d * 0.05f), 0);

        TextView n = new TextView(a);

        n.setText((String) t[0]);

        n.setTextColor(0xffffee58);

        n.setTypeface(Typeface.DEFAULT_BOLD);

        n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(18f, ((String) t[0]).length() > 11 ? d / 11.2f : d / 8.6f));

        n.setShadowLayer(8f, 0f, 2f, 0xff000000);

        n.setSingleLine(true);

        n.setGravity(Gravity.CENTER);

        pill.addView(n);

        if ((Boolean) t[5]) {

            boolean free = (Boolean) t[6];

            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Math.round(d * 0.2f), Math.round(d * 0.23f));

            plp.leftMargin = Math.round(d * 0.03f);

            pill.addView(new PlusView(a, free), plp);

        }

        pill.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams pgp = new LinearLayout.LayoutParams(Math.round(d * 1.12f), Math.round(d * 0.28f));

        pgp.topMargin = Math.round(d * 0.04f);

        box.addView(pill, pgp);

        final int mode = (Integer) t[4];

        View.OnClickListener clicker = new View.OnClickListener() {

            @Override public void onClick(View v) { open(a, orb, column, mode); }

        };

        orb.setOnClickListener(clicker);

        pill.setOnClickListener(clicker);

        box.setOnClickListener(clicker);

        box.setFocusable(true);

        box.setClickable(true);

        return box;

    }



    /** The sphere with the real Jio TV+ logo (from the app's own resources), or our own mark for the others. */

    private static final java.util.Map<String, android.graphics.Bitmap> LOGOS = new java.util.HashMap<String, android.graphics.Bitmap>();



    private static android.graphics.Bitmap asset(Activity a, String name) {
        android.graphics.Bitmap drawn = null;      // the code-drawn logos are switched off: the original 3D logos are back      // the tile logos are drawn in code: sharp at any size
        if (drawn != null) return drawn;

        android.graphics.Bitmap b = LOGOS.get(name);

        if (b != null) return b;

        try {

            java.io.InputStream in = a.getAssets().open(name);

            if ("home_bg.jpg".equals(name) || "intro_bg.jpg".equals(name)) {
                android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
                opts.inSampleSize = 2;
                b = android.graphics.BitmapFactory.decodeStream(in, null, opts);
            } else {
                android.graphics.BitmapFactory.Options bo = new android.graphics.BitmapFactory.Options();
                bo.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeStream(in, null, bo);
                in.close();
                in = a.getAssets().open(name);
                android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
                int maxDim = Math.max(256, Math.min(512, Math.round(Math.min(dm.widthPixels, dm.heightPixels) * 0.48f)));
                int sample = 1;
                while ((bo.outWidth / sample) > maxDim && (bo.outHeight / sample) > maxDim) sample <<= 1;
                android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                opts.inSampleSize = sample;
                b = android.graphics.BitmapFactory.decodeStream(in, null, opts);
            }

            in.close();

            if (b != null) LOGOS.put(name, b);

        } catch (Throwable ignore) {

        }

        return b;

    }



    /** Round tile with the real brand logo; every brand has its own colour and its own moving neon light. */
    private static ClaudeOrb makeOrb(final Activity a, Object[] t) {
        final int kind = (Integer) t[3];
        ClaudeBrand br;
        if ("Jio TV".equals(t[0])) {
            br = new ClaudeBrand(asset(a, "logo_jio_exact.png"), null, 0xffe11d48, 0xff770824, 0xffff2a6d, 0xffff7597, 0xffff3377, 2.4f, 1.2f, 0.94f);
        } else if (kind == ClaudeLogo.IPTV) {
            br = new ClaudeBrand(asset(a, "logo_iptv_exact.png"), null, 0xff2a45d0, 0xff06134a, 0xff00d2ff, 0xff7928ca, 0xff00f0ff, 2.1f, 0.0f, 0.94f);
        } else if (kind == ClaudeLogo.STV) {
            br = new ClaudeBrand(asset(a, "logo_stv_exact.png"), null, 0xff1d4ed8, 0xff0f172a, 0xff38bdf8, 0xfff59e0b, 0xfffbbf24, 2.2f, 5.1f, 0.94f);
        } else if (kind == ClaudeLogo.CINEMA || kind == 10) {
            br = new ClaudeBrand(asset(a, "logo_cinema_exact.png"), new ClaudeLogo(ClaudeLogo.CINEMA, 0xffe11d48, 0xfffb7185), 0xffe11d48, 0xff4c0519, 0xfff43f5e, 0xffffffff, 0xfffda4af, 2.2f, 2.4f, 0.94f);
        } else if (kind == ClaudeLogo.YOUTUBE || kind == 5) {
            br = new ClaudeBrand(asset(a, "logo_yttv_exact.png"), null, 0xffb91c1c, 0xff450a0a, 0xffff0000, 0xffffffff, 0xffff4444, 2.6f, 1.8f, 0.94f);
        } else if (kind == ClaudeLogo.S_OTT || kind == 8) {
            br = new ClaudeBrand(asset(a, "logo_sott_exact.png"), null, 0xffd97706, 0xff3d1a04, 0xffffb703, 0xffff5400, 0xffffc300, 2.5f, 0.8f, 0.94f);
        } else if (kind == ClaudeLogo.S_ONLINE_MUSIC || kind == 9) {
            br = new ClaudeBrand(asset(a, "logo_smusic_exact.png"), null, 0xff059669, 0xff022c22, 0xff10b981, 0xff34d399, 0xff5eead4, 2.0f, 3.2f, 0.94f);
        } else if (kind == ClaudeLogo.OFFLINE_MUSIC || kind == 6) {
            br = new ClaudeBrand(asset(a, "logo_music_player_exact.png"), null, 0xff0284c7, 0xff082f49, 0xff38bdf8, 0xff818cf8, 0xff38bdf8, 2.3f, 4.2f, 0.94f);
        } else if (kind == ClaudeLogo.OFFLINE_VIDEO || kind == 7) {
            br = new ClaudeBrand(asset(a, "logo_video_player_exact.png"), null, 0xff7c3aed, 0xff2e1065, 0xffa855f7, 0xffe879f9, 0xffc084fc, 2.1f, 0.5f, 0.94f);
        } else if (kind == ClaudeLogo.RADIO) {
            br = new ClaudeBrand(asset(a, "logo_radio_exact.png"), null, 0xff0d9488, 0xff134e4a, 0xff2dd4bf, 0xfff43f5e, 0xfff43f5e, 2.7f, 2.7f, 0.94f);
        } else {
            int id = a.getResources().getIdentifier("logo_stv", "drawable", a.getPackageName());
            if (id == 0) id = a.getResources().getIdentifier("app_icon", "mipmap", a.getPackageName());
            android.graphics.drawable.Drawable v = id == 0 ? null : a.getResources().getDrawable(id, null);
            if (v == null) return new ClaudeOrb(a, ClaudeIcon.CHANNELS, 0xff0d62dc, 0xffffffff);
            br = new ClaudeBrand(null, v, 0xff0d62dc, 0xff061a54, 0xffffb02e, 0xff28b8ff, 0.94f);
        }
        return new ClaudeOrb(a, br).animated();
    }

    /** The name pill: rich 3D optical glass dome with corner glint, sweeping light gleam, and glowing perimeter neon. */
    private static final class NeonPill extends LinearLayout {
        private final long t0 = android.os.SystemClock.uptimeMillis();
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int c1, c2;
        private final float phase;

        NeonPill(android.content.Context c, int c1, int c2, float phase) {
            super(c);
            this.c1 = c1;
            this.c2 = c2;
            this.phase = phase;
            setWillNotDraw(false);
            setElevation(18f);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
                    o.setAlpha(1f);
                }
            });
        }

        @Override protected void dispatchDraw(android.graphics.Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w < 10 || h < 10) {
                super.dispatchDraw(cv);
                return;
            }
            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;
            android.graphics.RectF r = new android.graphics.RectF(2f, 2f, w - 2f, h - 2f);
            float rad = h / 2f;

            // 1. Soft drop shadow underneath
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0x55000000);
            cv.drawRoundRect(new android.graphics.RectF(2f, 5f, w - 2f, h + 1.5f), rad, rad, p);

            // 2. Body: horizontal brand colours
            p.setShader(new android.graphics.LinearGradient(0, 0, w, 0, c1, c2, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);

            // 3. Darker underside, giving 3D optical depth
            p.setShader(new android.graphics.LinearGradient(0, h * 0.40f, 0, h, 0x00000000, 0x88000000, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);

            // 4. Glossy cylindrical highlight on the upper half
            android.graphics.RectF g = new android.graphics.RectF(rad * 0.25f, 3.5f, w - rad * 0.25f, h * 0.50f);
            p.setShader(new android.graphics.LinearGradient(0, g.top, 0, g.bottom, 0xccffffff, 0x14ffffff, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(g, g.height() / 2f, g.height() / 2f, p);

            // 5. Corner Glint (8D optical lens glint in top-left curve)
            cv.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            cv.clipPath(clip);
            p.setShader(new android.graphics.RadialGradient(r.left + rad * 0.65f, r.top + rad * 0.40f, rad * 1.1f,
                    new int[] {0xdfffffff, 0x00ffffff}, new float[] {0f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            cv.drawCircle(r.left + rad * 0.65f, r.top + rad * 0.40f, rad * 1.1f, p);
            p.setShader(null);
            cv.restore();

            // 6. Bevelled metallic/glass rim stroke: bright on top, dark at bottom
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(2.8f);
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h, new int[] {0xeeffffff, 0x44ffffff, 0x99000000}, new float[] {0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.FILL);

            // 7. Draw children (pill text and PlusView)
            super.dispatchDraw(cv);

            // 8. Animated sweeping specular light band (3D glass sheen)
            cv.save();
            cv.clipPath(clip);
            float ph = ((t * 0.42f + phase) % 2.6f) / 2.6f;
            float bx = -h + ph * (w + 2f * h);
            p.setShader(new android.graphics.LinearGradient(bx - h, 0, bx + h, h, new int[] {0x00ffffff, 0x77ffffff, 0x00ffffff}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, p);
            p.setShader(null);
            cv.restore();

            // 9. Active glowing perimeter neon runner around the capsule edge
            cv.save();
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(2.2f);
            float neonPh = (t * 0.50f + phase) % 1.0f;
            float sweepX = r.left + neonPh * (r.width());
            int glowC = ClaudeGloss.mix(c1, 0xffffffff, 0.50f);
            p.setShader(new android.graphics.LinearGradient(sweepX - rad * 1.5f, 0, sweepX + rad * 1.5f, 0, new int[] {0x00ffffff & glowC, glowC, 0x00ffffff & glowC}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            cv.restore();

            ClaudeLife.next(this, 35);
        }
    }

    /** The gold S.TV logo: its colour keeps travelling through the whole rainbow, a neon "+" keeps orbiting it, stars flash around it. */

    /**
     * The opening: cola-red, green and black glow; S, then the dot, then TV slides out of the dot, then the + comes out from behind the TV
     * and zooms over the whole screen, and the app starts. "Made by Shwett Kumar" is signed in glass in the bottom right corner.
     */
    private static final class StvIntro extends View {
        static final float SPEED = 1.5f;        // played a little faster: the start-up window already showed the logo
        static final int TOTAL = Math.round(3450 / SPEED);          // ends the moment the plus has filled the screen: straight to Home
        private long t0 = -1;                   // starts at the first frame actually drawn (Jio's start-up can hold the first frame for seconds)
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        private android.graphics.Bitmap bg;

        Runnable onFirst;

        StvIntro(android.content.Context c) {
            super(c);
            bg = asset(c instanceof Activity ? (Activity) c : null, "intro_bg.jpg");      // the S.TV+ artwork; no big blurs anywhere (they held ~850 MB of graphics memory)
        }

        private static float ease(float x) {
            x = Math.max(0f, Math.min(1f, x));
            return 1f - (1f - x) * (1f - x) * (1f - x);
        }

        private static float back(float x) {
            x = Math.max(0f, Math.min(1f, x));
            return 1f + 2.9f * (float) Math.pow(x - 1f, 3) + 1.9f * (float) Math.pow(x - 1f, 2);
        }

        private int hue(float deg, int a) {
            float[] hsv = {((deg % 360f) + 360f) % 360f, 0.8f, 1f};
            return (a << 24) | (android.graphics.Color.HSVToColor(hsv) & 0xffffff);
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (t0 < 0) {
                t0 = android.os.SystemClock.uptimeMillis();
                if (onFirst != null) { Runnable r = onFirst; onFirst = null; r.run(); }
            }
            float t = (android.os.SystemClock.uptimeMillis() - t0) * SPEED / 1000f;
            // background: the S.TV+ artwork, slowly zooming in
            if (bg != null) {
                float sc = Math.max(w / bg.getWidth(), h / bg.getHeight()) * (1f + 0.05f * Math.min(1f, t / 4f));
                float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
                cv.drawBitmap(bg, null, new android.graphics.RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f), p);
            } else {
                p.setShader(new android.graphics.LinearGradient(0, 0, w, h, new int[] {0xff0f8f7a, 0xff3fd0a0, 0xffff9a3c, 0xffb07cf5}, null, android.graphics.Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, w, h, p);
                p.setShader(null);
            }
            // the word
            android.graphics.Typeface tf = Typeface.create("sans-serif-black", Typeface.BOLD);
            p.setTypeface(tf);
            p.setTextSize(100f);
            float wAll = p.measureText("S.TV");
            float size = Math.min(100f * (w * 0.66f) / Math.max(1f, wAll), h * 0.42f);
            p.setTextSize(size);
            float wS = p.measureText("S"), wDot = p.measureText("."), wTV = p.measureText("TV");
            float tw = wS + wDot + wTV, x0 = (w - tw) / 2f, by = h * 0.55f;
            float deg = t * 70f;
            float ks = back(t / 0.6f), kd = ease((t - 0.55f) / 0.3f), kt = ease((t - 0.9f) / 0.7f);
            float kp = ease((t - 1.7f) / 0.6f);                       // the plus comes out from behind the V
            float kz = ease((t - 2.5f) / 1.1f);                       // and zooms over the whole screen
            float fade = 1f - ease((t - 3.2f) / 0.6f);
            float wordScale = 1f + 0.5f * kz;
            if (kz > 0.55f) {                                     // the plus has taken the screen: the word and background are not drawn again
                cv.saveLayerAlpha(0, 0, w, h, (int) (255 * Math.max(0f, 1f - (kz - 0.55f) / 0.45f)));
            } else {
                cv.save();
            }
            cv.save();
            cv.scale(wordScale, wordScale, w / 2f, by - size * 0.35f);
            p.setStyle(android.graphics.Paint.Style.FILL);
            int c1 = hue(deg, 255), c2 = hue(deg + 80f, 255), c3 = hue(deg + 160f, 255), c4 = hue(deg + 240f, 255);
            android.graphics.Shader rainbow = new android.graphics.LinearGradient(x0, 0, x0 + tw, 0, new int[] {c1, c2, c3, c4}, null, android.graphics.Shader.TileMode.CLAMP);
            // S
            if (ks > 0f) {
                cv.save();
                cv.scale(ks, ks, x0 + wS / 2f, by - size * 0.35f);
                glowText(cv, "S", x0, by, size, rainbow, (int) (255 * Math.min(1f, t / 0.25f)), deg);
                cv.restore();
            }
            // dot
            if (kd > 0f) {
                cv.save();
                cv.translate(0, -size * 0.25f * (1f - kd));
                glowText(cv, ".", x0 + wS, by, size, rainbow, (int) (255 * kd), deg);
                cv.restore();
            }
            // TV: slides out of the dot
            if (kt > 0f) {
                cv.save();
                cv.clipRect(x0 + wS + wDot * 0.6f, 0, w, h);
                glowText(cv, "TV", x0 + wS + wDot - wTV * 0.6f * (1f - kt), by, size, rainbow, 255, deg);
                cv.restore();
            }
            // plus: behind the TV, rising out of the V
            if (kp > 0f && kz < 1f) {
                float cx = x0 + tw - wTV * 0.18f, cy = by - size * 0.68f;
                float rise = size * 0.30f * kp;
                float r = size * 0.30f * (0.4f + 0.6f * kp) * (1f + 14f * kz * kz);          // zoom: grows until it fills the screen
                float py = cy - rise * (1f - kz);
                cv.save();
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                android.graphics.SweepGradient sg = new android.graphics.SweepGradient(cx, py, new int[] {0xff4de3ff, 0xffd24dff, 0xffffd24d, 0xffff3d5a, 0xff4de3ff}, null);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setRotate(t * 80f, cx, py);
                sg.setLocalMatrix(m);
                p.setShader(sg);
                p.setStrokeWidth(r * 0.5f);
                p.setAlpha((int) (255 * (1f - 0.55f * kz)));
                cv.drawLine(cx - r, py, cx + r, py, p);
                cv.drawLine(cx, py - r, cx, py + r, p);
                p.setShadowLayer(0, 0, 0, 0);
                p.setShader(null);
                p.setAlpha(255);
                p.setStyle(android.graphics.Paint.Style.FILL);
                cv.restore();
            }
            cv.restore();
            cv.restore();

            // signature in the bottom right corner: glass plate, script lettering
            float ka = ease((t - 1.0f) / 0.7f);
            if (ka > 0f) {
                float dn = getResources().getDisplayMetrics().density;
                android.graphics.Typeface sig = Typeface.create("cursive", Typeface.BOLD_ITALIC);
                p.setTypeface(sig);
                p.setTextSize(20f * dn);
                float w1 = p.measureText("Made by Shwett Kumar");
                p.setTextSize(14f * dn);
                float w2 = p.measureText("(Munger, Bihar)");
                float pw = Math.max(w1, w2) + 36f * dn, ph = 66f * dn;
                float px = w - pw - 14f * dn, py = h - ph - 14f * dn;
                android.graphics.RectF plate = new android.graphics.RectF(px, py, px + pw, py + ph);
                p.setAlpha((int) (255 * ka * fade));
                cv.save();
                cv.translate(0, 18f * dn * (1f - ka));
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setTextAlign(android.graphics.Paint.Align.CENTER);
                p.setTypeface(sig);
                p.setTextSize(20f * dn);
                p.setColor(0xff5a1a00);
                cv.drawText("Made by Shwett Kumar", px + pw / 2f + 2f * dn, py + ph * 0.50f + 2.5f * dn, p);       // dark under-copy: depth
                p.setShader(new android.graphics.LinearGradient(0, py + ph * 0.1f, 0, py + ph * 0.6f, new int[] {0xfffff7c8, 0xffffc83d, 0xffe67e00}, null, android.graphics.Shader.TileMode.CLAMP));
                cv.drawText("Made by Shwett Kumar", px + pw / 2f, py + ph * 0.50f, p);
                p.setShader(null);
                p.setShadowLayer(0, 0, 0, 0);
                p.setTextSize(14f * dn);
                p.setColor(0xeeffffff);
                cv.drawText("(Munger, Bihar)", px + pw / 2f, py + ph * 0.82f, p);
                p.setTextAlign(android.graphics.Paint.Align.LEFT);
                p.setAlpha(255);
                cv.restore();
            }
            if (fade < 1f) {                    // the last moment: everything melts into the dark, and the app is there
                p.setColor(((int) (255 * (1f - fade) * 0f)) << 24);
            }
            if (t * 1000f < TOTAL) postInvalidateOnAnimation();
        }

        /** Polished gold capitals: dark extruded edge for depth, a gold body, a bright top and a thin light rim (no blur, so it stays light on memory). */
        private void glowText(android.graphics.Canvas cv, String txt, float x, float y, float size, android.graphics.Shader fill, int alpha, float deg) {
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setShader(null);
            for (int k = 6; k >= 1; k--) {                                     // extrusion
                p.setColor(k > 3 ? 0xff5a3a06 : 0xff8a5a0c);
                p.setAlpha(alpha);
                cv.drawText(txt, x + size * 0.006f * k, y + size * 0.008f * k, p);
            }
            p.setShader(new android.graphics.LinearGradient(0, y - size * 0.75f, 0, y + size * 0.05f,
                    new int[] {0xfffff6c8, 0xffffd75e, 0xffd99a1e, 0xfff7c948, 0xffa86a08}, new float[] {0f, 0.3f, 0.55f, 0.75f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            p.setAlpha(alpha);
            cv.drawText(txt, x, y, p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, size * 0.012f));
            p.setColor(0xfffff3c4);
            p.setAlpha((int) (alpha * 0.9f));
            cv.drawText(txt, x, y, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setAlpha(255);
        }
    }

    private static final class GlowLogo extends View {

        private final android.graphics.Bitmap bm;

        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);

        private final android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix();

        private final long t0 = android.os.SystemClock.uptimeMillis();



        private final boolean plate;



        GlowLogo(android.content.Context c, android.graphics.Bitmap b, boolean plate) {

            super(c);

            bm = b;

            this.plate = plate;

        }



        private static int hue(float deg, int a) {

            float[] hsv = {((deg % 360f) + 360f) % 360f, 0.85f, 1f};

            return (a << 24) | (android.graphics.Color.HSVToColor(hsv) & 0xffffff);

        }



        private void plus(android.graphics.Canvas cv, float x, float y, float r, int col) {

            p.setStyle(android.graphics.Paint.Style.STROKE);

            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);

            p.setColor(col & 0x55ffffff | 0x55000000);

            p.setStrokeWidth(r * 0.9f);

            cv.drawLine(x - r, y, x + r, y, p);

            cv.drawLine(x, y - r, x, y + r, p);

            p.setColor(col | 0xff000000);

            p.setStrokeWidth(r * 0.5f);

            cv.drawLine(x - r, y, x + r, y, p);

            cv.drawLine(x, y - r, x, y + r, p);

            p.setColor(0xffffffff);

            p.setStrokeWidth(r * 0.2f);

            cv.drawLine(x - r, y, x + r, y, p);

            cv.drawLine(x, y - r, x, y + r, p);

            p.setStyle(android.graphics.Paint.Style.FILL);

        }



        private void star(android.graphics.Canvas cv, float x, float y, float r, float a, int col) {

            if (a < 0.03f) return;

            p.setStyle(android.graphics.Paint.Style.FILL);

            android.graphics.Path st = new android.graphics.Path();

            st.moveTo(x, y - r);

            st.quadTo(x, y, x + r * 0.28f, y - r * 0.28f * 0);

            st.quadTo(x, y, x, y + r);

            st.quadTo(x, y, x - r * 0.28f, y);

            st.quadTo(x, y, x, y - r);

            p.setColor((col & 0xffffff) | ((int) (255 * Math.min(1f, a)) << 24));

            cv.drawPath(st, p);

            android.graphics.Path st2 = new android.graphics.Path();

            st2.moveTo(x - r, y);

            st2.quadTo(x, y, x, y - r * 0.28f);

            st2.quadTo(x, y, x + r, y);

            st2.quadTo(x, y, x, y + r * 0.28f);

            st2.quadTo(x, y, x - r, y);

            cv.drawPath(st2, p);

        }



        /** "S.TV" in a flowing cursive hand: colours travelling through the rainbow, neon glow, a spinning plus on the V, flashing stars. */

        private void cursive(android.graphics.Canvas cv, float w, float h, float t) {

            android.graphics.Paint tp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            tp.setTypeface(Typeface.create("cursive", Typeface.BOLD));

            tp.setTextSize(h * 0.78f);

            tp.setTextAlign(android.graphics.Paint.Align.LEFT);

            String txt = "S.TV";

            float tw = tp.measureText(txt);

            float fit = Math.min(1f, (w * 0.82f) / tw);

            tp.setTextSize(h * 0.78f * fit);

            tw = tp.measureText(txt);

            float x0 = (w - tw) / 2f - w * 0.03f, base = h * 0.72f;

            float deg = t * 70f;

            int c1 = hue(deg, 255), c2 = hue(deg + 80f, 255), c3 = hue(deg + 160f, 255), c4 = hue(deg + 240f, 255);

            // soft neon halo

            tp.setStyle(android.graphics.Paint.Style.FILL);

            tp.setShadowLayer(h * 0.16f * (0.7f + 0.3f * (float) Math.sin(t * 3f)), 0f, 0f, hue(deg + 180f, 255));

            tp.setColor(0xffffffff);

            cv.drawText(txt, x0, base, tp);

            tp.clearShadowLayer();

            // colour fill

            tp.setShader(new android.graphics.LinearGradient(x0, 0, x0 + tw, 0, new int[] {c1, c2, c3, c4}, null, android.graphics.Shader.TileMode.CLAMP));

            cv.drawText(txt, x0, base, tp);

            tp.setShader(null);

            // bright edge

            tp.setStyle(android.graphics.Paint.Style.STROKE);

            tp.setStrokeWidth(Math.max(1.5f, h * 0.012f));

            tp.setColor(0xccffffff);

            cv.drawText(txt, x0, base, tp);

            // sweeping light

            cv.save();

            android.graphics.Path clip = new android.graphics.Path();

            tp.getTextPath(txt, 0, txt.length(), x0, base, clip);

            cv.clipPath(clip);

            float ph = (t % 1.8f) / 1.8f;

            float bx = x0 - h * 0.5f + ph * (tw + h);

            p.setShader(new android.graphics.LinearGradient(bx - h * 0.3f, 0, bx + h * 0.3f, h, new int[] {0x00ffffff, 0xddffffff, 0x00ffffff}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));

            p.setStyle(android.graphics.Paint.Style.FILL);

            cv.drawRect(0, 0, w, h, p);

            p.setShader(null);

            cv.restore();

            // the plus stays on top of the V and spins on its own axis

            float vw = tp.measureText("V");

            float px = x0 + tw - vw * 0.45f, py = base - h * 0.62f;

            float spin = (float) Math.cos(t * 3.2f);

            cv.save();

            cv.translate(px, py);

            cv.scale(Math.max(0.12f, Math.abs(spin)), 1f);

            cv.translate(-px, -py);

            plus(cv, px, py, h * 0.12f, hue(deg + 180f, 255));

            cv.restore();

            // stars

            float[][] sp = {{0.1f, 0.1f}, {0.5f, 0.02f}, {0.9f, 0.12f}, {0.97f, 0.6f}, {0.04f, 0.65f}, {0.7f, 0.97f}, {0.3f, 0.95f}};

            for (int k = 0; k < sp.length; k++) {

                float a = (float) Math.pow(Math.max(0f, Math.sin(t * 3.4f + k * 1.7f)), 3);

                star(cv, w * sp[k][0], h * sp[k][1], h * (0.06f + 0.04f * (k % 3)) * (0.5f + a), a, hue(deg + k * 50f, 255));

            }

            ClaudeLife.next(this, 33);

        }



        @Override protected void onDraw(android.graphics.Canvas cv) {

            if (bm == null) {

                cursive(cv, getWidth(), getHeight(), (android.os.SystemClock.uptimeMillis() - t0) / 1000f);

                return;

            }

            float w = getWidth(), h = getHeight();

            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;

            if (plate) {

                android.graphics.RectF pr = new android.graphics.RectF(2f, 2f, w - 2f, h - 2f);

                float rd = h / 2f;

                p.setStyle(android.graphics.Paint.Style.FILL);

                p.setShader(new android.graphics.LinearGradient(0, 0, w, h, new int[] {0xee3a1070, 0xeeb0208a, 0xeeff7a00}, null, android.graphics.Shader.TileMode.CLAMP));

                cv.drawRoundRect(pr, rd, rd, p);

                p.setShader(new android.graphics.LinearGradient(0, 0, 0, h, new int[] {0x00000000, 0x00000000, 0x66000000}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));

                cv.drawRoundRect(pr, rd, rd, p);

                android.graphics.RectF gl = new android.graphics.RectF(h * 0.3f, 5f, w - h * 0.3f, h * 0.48f);

                p.setShader(new android.graphics.LinearGradient(0, gl.top, 0, gl.bottom, 0xaaffffff, 0x10ffffff, android.graphics.Shader.TileMode.CLAMP));

                cv.drawRoundRect(gl, gl.height() / 2f, gl.height() / 2f, p);

                p.setShader(null);

                p.setStyle(android.graphics.Paint.Style.STROKE);

                p.setStrokeWidth(3f);

                p.setColor(0xccffffff);

                cv.drawRoundRect(pr, rd, rd, p);

                p.setStyle(android.graphics.Paint.Style.FILL);

            }

            float s = Math.min(w / bm.getWidth(), h / bm.getHeight()) * (plate ? 0.86f : 1f);

            float bw = bm.getWidth() * s, bh = bm.getHeight() * s;

            android.graphics.RectF dst = new android.graphics.RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f);

            // the letters: gold turned through every colour, over and over

            cm.reset();

            cm.setRotate(0, t * 70f);

            android.graphics.ColorMatrix hm = new android.graphics.ColorMatrix();

            hm.setSaturation(1f);

            float deg = t * 70f;

            float[] rot = new float[20];

            double rad = Math.toRadians(deg);

            float cs = (float) Math.cos(rad), sn = (float) Math.sin(rad);

            rot[0] = 0.213f + cs * 0.787f - sn * 0.213f; rot[1] = 0.715f - cs * 0.715f - sn * 0.715f; rot[2] = 0.072f - cs * 0.072f + sn * 0.928f;

            rot[5] = 0.213f - cs * 0.213f + sn * 0.143f; rot[6] = 0.715f + cs * 0.285f + sn * 0.140f; rot[7] = 0.072f - cs * 0.072f - sn * 0.283f;

            rot[10] = 0.213f - cs * 0.213f - sn * 0.787f; rot[11] = 0.715f - cs * 0.715f + sn * 0.715f; rot[12] = 0.072f + cs * 0.928f + sn * 0.072f;

            rot[18] = 1f;

            p.setColorFilter(new android.graphics.ColorMatrixColorFilter(new android.graphics.ColorMatrix(rot)));

            // halo breathing in the current colour

            p.setAlpha((int) (110 + 90 * (Math.sin(t * 3f) * 0.5 + 0.5)));

            float grow = 1.035f;

            cv.drawBitmap(bm, null, new android.graphics.RectF(dst.centerX() - bw * grow / 2f, dst.centerY() - bh * grow / 2f, dst.centerX() + bw * grow / 2f, dst.centerY() + bh * grow / 2f), p);

            p.setAlpha(255);

            int layer = cv.saveLayer(0, 0, w, h, null);

            cv.drawBitmap(bm, null, dst, p);

            p.setColorFilter(null);

            float ph = (t % 1.8f) / 1.8f;

            float bx = dst.left - bh + ph * (bw + 2f * bh);

            p.setShader(new android.graphics.LinearGradient(bx - bh * 0.5f, 0, bx + bh * 0.5f, bh, new int[] {0x00ffffff, 0xccffffff, 0x00ffffff}, new float[] {0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));

            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP));

            cv.drawRect(dst, p);

            p.setXfermode(null);

            p.setShader(null);

            cv.restoreToCount(layer);

            // the neon plus sits fixed on top of the V and spins on its own axis

            float px = dst.left + bw * 0.855f, py = dst.top + bh * 0.20f;

            float pr = Math.min(bw, bh) * 0.12f;

            float spin = (float) Math.cos(t * 3.2f);

            cv.save();

            cv.translate(px, py);

            cv.scale(Math.max(0.12f, Math.abs(spin)), 1f);

            cv.translate(-px, -py);

            plus(cv, px, py, pr, hue(deg + 180f, 255));

            cv.restore();

            // stars flashing on top

            float[][] sp = {{0.12f, 0.12f}, {0.5f, 0.02f}, {0.88f, 0.1f}, {0.97f, 0.55f}, {0.04f, 0.6f}, {0.7f, 0.97f}, {0.3f, 0.95f}};

            for (int k = 0; k < sp.length; k++) {

                float a = (float) Math.pow(Math.max(0f, Math.sin(t * 3.4f + k * 1.7f)), 3);

                star(cv, dst.left + bw * sp[k][0], dst.top + bh * sp[k][1], Math.min(bw, bh) * (0.07f + 0.05f * (k % 3)) * (0.5f + a), a, hue(deg + k * 50f, 255));

            }

            ClaudeLife.next(this, 33);

        }

    }





    /** The neon "+" that replaces the word "Plus": its colours keep running round, and an optional small "free" sits under it. */

    private static final class PlusView extends View {

        private final boolean free;

        private final long t0 = android.os.SystemClock.uptimeMillis();

        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);



        PlusView(android.content.Context c, boolean free) {

            super(c);

            this.free = free;

        }



        @Override protected void onDraw(android.graphics.Canvas cv) {

            float w = getWidth(), h = getHeight();

            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;

            float cx = w / 2f, cy = free ? h * 0.38f : h / 2f;

            float r = free ? h * 0.25f : h * 0.32f;

            android.graphics.SweepGradient sg = new android.graphics.SweepGradient(cx, cy, new int[] {0xff4de3ff, 0xffd24dff, 0xffffd24d, 0xff4de3ff}, null);

            android.graphics.Matrix m = new android.graphics.Matrix();

            m.setRotate(t * 45f, cx, cy);

            sg.setLocalMatrix(m);

            p.setStyle(android.graphics.Paint.Style.STROKE);

            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);

            p.setShader(sg);

            p.setAlpha(70);

            p.setStrokeWidth(r * 1.0f);

            cv.drawLine(cx - r, cy, cx + r, cy, p);

            cv.drawLine(cx, cy - r, cx, cy + r, p);

            p.setAlpha(255);

            p.setStrokeWidth(r * 0.6f);

            cv.drawLine(cx - r, cy, cx + r, cy, p);

            cv.drawLine(cx, cy - r, cx, cy + r, p);

            p.setShader(null);

            p.setColor(0xddffffff);

            p.setStrokeWidth(Math.max(1.5f, r * 0.12f));

            cv.drawLine(cx - r, cy, cx + r, cy, p);

            cv.drawLine(cx, cy - r, cx, cy + r, p);

            if (free) {

                p.setStyle(android.graphics.Paint.Style.FILL);

                p.setColor(0xffffe08a);

                p.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD_ITALIC));

                p.setTextAlign(android.graphics.Paint.Align.CENTER);

                p.setTextSize(h * 0.22f);

                cv.drawText("free", cx, h * 0.93f, p);

            }

            ClaudeLife.next(this, 40);

        }

    }

}

