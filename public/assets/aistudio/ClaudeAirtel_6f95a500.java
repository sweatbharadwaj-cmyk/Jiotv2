package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Mode 8 Launcher Compat Shim (opens S.CINEMA+ via ClaudeMode.set(a, 8)).
 * Legacy Airtel Xstream branding removed; media playback uses the inbuilt hardware player.
 */
public final class ClaudeAirtel {
    private ClaudeAirtel() {}

    public static void launchAirtelTv(Activity a) {
        ClaudeMode.set(a, 8);
    }

    public static void launchAirtelHome(Activity a) {
        ClaudeMode.set(a, 8);
    }

    public static void launchAirtelLogin(Activity a) {
        ClaudeMode.set(a, 8);
    }

    public static boolean handleBack(Activity a) {
        return handleBack(a, true);
    }

    public static boolean handleBack(Activity a, boolean allowHome) {
        if (allowHome) {
            stop();
            ClaudeHome.show(a);
            return true;
        }
        return false;
    }

    public static void stop() {
    }
}
