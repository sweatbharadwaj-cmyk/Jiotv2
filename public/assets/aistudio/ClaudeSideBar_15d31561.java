package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

/**
 * Compatibility shim: delegates all legacy ClaudeSideBar calls directly to the single
 * slim polished ClaudeSidePill so two different swipe bars can never appear at once.
 */
final class ClaudeSideBar {
    private ClaudeSideBar() {}

    static void show(Activity a, boolean bright, float level) {
        if (a == null) return;
        try {
            View decor = a.getWindow().getDecorView();
            if (decor instanceof ViewGroup) {
                ClaudeSidePill.show((ViewGroup) decor, bright, level);
            }
        } catch (Throwable ignore) {}
    }

    static void showIn(ViewGroup decor, boolean bright, float level) {
        if (decor != null) {
            ClaudeSidePill.show(decor, bright, level);
        }
    }
}
