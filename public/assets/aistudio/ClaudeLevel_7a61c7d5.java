package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * JioTV player: a vertical swipe that starts in the left 25% of the screen changes the brightness, in the right 25% the volume
 * (with a small level HUD). A swipe anywhere else keeps changing the channel. Used by ClaudeX.loginTouch.
 */
final class ClaudeLevel {
    private ClaudeLevel() {}

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static float startX, startY, base;
    private static int zone;               // 0 centre / none, 1 left, 2 right
    private static int mode;               // 0 undecided, 1 brightness, 2 volume, -1 not a level swipe
    private static boolean engaged;
    private static TextView hud;
    private static final Runnable HIDE = new Runnable() {
        @Override public void run() { if (hud != null) hud.setVisibility(View.GONE); }
    };

    static void down(float x, float y, int width) {
        startX = x;
        startY = y;
        engaged = false;
        zone = x < width * 0.25f ? 1 : x > width * 0.75f ? 2 : 0;
        mode = zone == 0 ? -1 : 0;
    }

    /** Returns true once a level swipe is in progress (the touch is ours). */
    static boolean move(Activity a, float x, float y, int height) {
        if (mode < 0) return false;
        float d = a.getResources().getDisplayMetrics().density;
        float dx = x - startX, dy = y - startY;
        if (mode == 0) {
            if (Math.abs(dy) > 18f * d && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                mode = zone == 1 ? 1 : 2;
                base = mode == 1 ? brightness(a) : volume(a);
                startY = y;
                engaged = true;
            } else {
                if (Math.abs(dx) > 30f * d) mode = -1;
                return false;
            }
        }
        float level = Math.max(0f, Math.min(1f, base - (y - startY) / (height * 0.55f)));
        android.util.Log.d("STVLEVEL", "mode=" + mode + " base=" + base + " y=" + y + " startY=" + startY + " level=" + level);
        if (mode == 1) {
            android.view.WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            lp.screenBrightness = Math.max(0.02f, level);
            a.getWindow().setAttributes(lp);
        } else {
            try {
                AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
            } catch (Throwable ignore) {}
        }
        show(a, mode == 1, level);
        return true;
    }

    /** Touch ended: true when it was a level swipe (so no channel change / tap must follow). */
    static boolean end() {
        boolean was = engaged;
        engaged = false;
        mode = -1;
        return was;
    }

    static boolean active() { return engaged; }

    private static void cancelUnderlying(Activity a) {
        // tell JioTV's views the finger gesture was cancelled, so they do not wait for a finger-up that never comes
        try {
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent c = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_CANCEL, startX, startY, 0);
            View dv = a.getWindow().getDecorView();
            dv.dispatchTouchEvent(c);
            c.recycle();
        } catch (Throwable ignore) {}
    }

    private static float brightness(Activity a) {
        try {
            float b = a.getWindow().getAttributes().screenBrightness;
            if (b >= 0f) return b;
            return android.provider.Settings.System.getInt(a.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (Throwable t) { return 0.5f; }
    }

    private static float volume(Activity a) {
        try {
            AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
            return am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        } catch (Throwable t) { return 0.5f; }
    }

    private static void show(Activity a, boolean bright, float level) {
        if (true) { ClaudeSideBar.show(a, bright, level); return; }      // owner: modern side bars (brightness left, volume right)
        try {
            float d = a.getResources().getDisplayMetrics().density;
            if (hud == null || hud.getParent() == null || hud.getContext() != a) {
                hud = new TextView(a);
                hud.setTextColor(0xffffffff);
                hud.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                hud.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 15f * d);
                hud.setGravity(Gravity.CENTER);
                hud.setPadding((int) (14 * d), (int) (8 * d), (int) (14 * d), (int) (8 * d));
                GradientDrawable g = new GradientDrawable();
                g.setColor(0xaa101828);
                g.setCornerRadius(16 * d);
                hud.setBackground(g);
                hud.setElevation(40f * d);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                lp.topMargin = (int) (48 * d);
                ((ViewGroup) a.getWindow().getDecorView()).addView(hud, lp);
            }
            StringBuilder sb = new StringBuilder(bright ? "Brightness  " : "Volume  ");
            int n = Math.round(level * 12f);
            for (int i = 0; i < 12; i++) sb.append(i < n ? '|' : '.');
            sb.append("  ").append(Math.round(level * 100f)).append('%');
            hud.setText(sb);
            hud.setVisibility(View.VISIBLE);
            hud.bringToFront();
            H.removeCallbacks(HIDE);
            H.postDelayed(HIDE, 900);
        } catch (Throwable ignore) {}
    }
}
