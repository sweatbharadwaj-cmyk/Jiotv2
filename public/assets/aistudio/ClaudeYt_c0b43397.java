package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;

/**
 * YouTube in S.TV+ = Real Banana Browser YouTube + Banana Media Remote (ClaudeYtWeb).
 */
public final class ClaudeYt {
    private ClaudeYt() {}

    private static final String[] SPEEDS = {"0.5", "0.75", "1", "1.25", "1.5", "2"};
    private static int speedAt = 2;
    private static int picAt = 1; // 0 = original fit, 1 = stretch (full screen, default)
    static volatile boolean portraitRequested = false;

    static boolean isPortraitRequested() {
        return showing() && portraitRequested;
    }

    private static void dismissNativeIfShowing() {
        try {
            if (ClaudeYtNative.showing()) ClaudeYtNative.close(null);
        } catch (Throwable ignore) {}
    }

    public static void prewarm(Context c) {
        ClaudeYtWeb.prewarm(c);
    }

    public static boolean showing() {
        return ClaudeYtWeb.showing() || ClaudeYtNative.showing();
    }

    public static void show(final Activity a) {
        if (a == null) return;
        ClaudeHome.hide(a);
        dismissNativeIfShowing();
        ClaudeYtWeb.show(a);
    }

    public static void openHome(final Activity a) {
        if (a == null) return;
        ClaudeSet.close(a);
        ClaudeHome.hide(a);
        dismissNativeIfShowing();
        ClaudeYtWeb.openHome(a);
    }

    public static void openMusic(final Activity a) {
        if (a == null) return;
        ClaudeSet.close(a);
        ClaudeHome.hide(a);
        dismissNativeIfShowing();
        ClaudeYtWeb.openMusic(a);
    }

    public static void openYou(final Activity a) {
        if (a == null) return;
        ClaudeSet.close(a);
        ClaudeHome.hide(a);
        dismissNativeIfShowing();
        ClaudeYtWeb.openYou(a);
    }

    public static void signIn(final Activity a) {
        if (a == null) return;
        ClaudeSet.close(a);
        ClaudeHome.hide(a);
        dismissNativeIfShowing();
        ClaudeYtWeb.showYou(a);
    }

    public static void freshSignIn(final Activity a) {
        if (a == null) return;
        ClaudeSet.close(a);
        ClaudeHome.hide(a);
        dismissNativeIfShowing();
        ClaudeYtWeb.freshSignIn(a);
    }

    public static void clearCache(final Context c) {
        ClaudeYtWeb.clearCache(c);
        try { ClaudeYtNative.clearCache(c); } catch (Throwable ignore) {}
    }

    public static void stopPlayback() {
        ClaudeYtWeb.stopPlayback();
        try { ClaudeYtNative.stopPlayback(); } catch (Throwable ignore) {}
    }

    public static boolean isSignedIn() {
        return ClaudeYtWeb.isSignedIn();
    }

    public static String cacheStats() {
        return ClaudeYtWeb.cacheStats();
    }

    public static void back(Activity a) {
        if (ClaudeYtWeb.showing()) ClaudeYtWeb.back(a);
        else if (ClaudeYtNative.showing()) ClaudeYtNative.back(a);
    }

    public static void close(Activity a) {
        portraitRequested = false;
        if (ClaudeYtWeb.showing()) {
            dismissNativeIfShowing();
            ClaudeYtWeb.close(a);
        } else if (ClaudeYtNative.showing()) {
            ClaudeYtNative.close(a);
        }
    }

    public static void forceClose(Activity a) {
        portraitRequested = false;
        if (ClaudeYtWeb.showing()) ClaudeYtWeb.close(null);
        dismissNativeIfShowing();
    }

    public static void trimMemory() {
        ClaudeYtWeb.trimCaches();
        try { ClaudeYtNative.trimCaches(); } catch (Throwable ignore) {}
    }

    public static boolean handleRemoteKey(Activity a, KeyEvent e) {
        if (ClaudeYtWeb.showing()) return ClaudeYtWeb.handleRemoteKey(a, e);
        if (ClaudeYtNative.showing()) return ClaudeYtNative.handleRemoteKey(a, e);
        return false;
    }

    static {
        try {
            if (ClaudeX.ctx != null) ClaudeYtWeb.prewarm(ClaudeX.ctx);
        } catch (Throwable ignore) {}

        ClaudeSet.register("YT", new ClaudeSet.Extra() {
            @Override public String title() {
                return "YouTube (Banana)";
            }

            @Override public void build(final Activity a, LinearLayout g) {
                ClaudeSet.row(a, g, ClaudeIcon.HOME, 0xffef4444, "YouTube (Banana)", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openHome(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.MUSIC, 0xff06b6d4, "YT Music", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openMusic(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.ABOUT, 0xff8b5cf6, "You / Signed-In Library", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openYou(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.KEY, 0xff10b981, isSignedIn() ? "Switch Google Account" : "Sign In to Google", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        signIn(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.KEY, 0xff38bdf8, "Fresh Google Sign-In (Clear Auth Session)", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        freshSignIn(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xfff59e0b, "Clear YT Cache", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        clearCache(a);
                        ClaudeSet.refresh(a);
                        android.widget.Toast.makeText(a, "YT cache cleared", android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
                for (int si = 0; si < SPEEDS.length; si++) {
                    final int sIdx = si;
                    ClaudeSet.check(a, g, "Speed  " + SPEEDS[si] + "x", "", si == speedAt, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            speedAt = sIdx;
                            float sp = Float.parseFloat(SPEEDS[sIdx]);
                            ClaudeYtWeb.setSpeed(sp);
                            ClaudeSet.refresh(a);
                        }
                    });
                }
                ClaudeSet.check(a, g, "Picture  Original", "", picAt == 0, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        picAt = 0;
                        ClaudeYtWeb.setStretch(false);
                        ClaudeSet.refresh(a);
                    }
                });
                ClaudeSet.check(a, g, "Picture  Stretch (full screen)", "", picAt == 1, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        picAt = 1;
                        ClaudeYtWeb.setStretch(true);
                        ClaudeSet.refresh(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.HOME, 0xff38bdf8, "Return to S.TV+ Home", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeSet.close(a);
                        close(a);
                    }
                });
            }
        });
    }
}
