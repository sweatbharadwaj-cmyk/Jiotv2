package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

/** Memory saver: while our own screens cover Jio TV's, Jio's hidden screen and its picture cache are let go. */
final class ClaudeMem {
    private ClaudeMem() {}

    private static View jioRoot() {
        return null;
    }

    private static boolean isAncestorOf(View parent, View target) {
        for (android.view.ViewParent p = target.getParent(); p != null; p = p.getParent()) {
            if (p == parent) return true;
        }
        return false;
    }

    /** True only when an opaque/fullscreen S.TV+ overlay (Home, Mode layer, YT) visibly covers content in decorView. */
    static boolean hasFullscreenOverlay(Activity a) {
        if (ClaudeHome.showing()) return true;
        try {
            if (ClaudeYt.showing()) return true;
        } catch (Throwable ignore) {}
        try {
            if (a == null || a.getWindow() == null) return false;
            ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null || content == null) return false;
            int dw = decor.getWidth(), dh = decor.getHeight();
            for (int i = 0; i < decor.getChildCount(); i++) {
                View child = decor.getChildAt(i);
                if (child == null || child == content || isAncestorOf(child, content)) continue;
                if (child.getVisibility() != View.VISIBLE) continue;
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                boolean matchParent = lp != null
                        && lp.width == ViewGroup.LayoutParams.MATCH_PARENT
                        && lp.height == ViewGroup.LayoutParams.MATCH_PARENT;
                boolean bigEnough = dw > 0 && dh > 0
                        && child.getWidth() >= Math.round(dw * 0.85f)
                        && child.getHeight() >= Math.round(dh * 0.85f);
                if ((matchParent || bigEnough) && (child.getBackground() != null
                        || (child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0))) {
                    return true;
                }
            }
        } catch (Throwable ignore) {}
        return false;
    }

    /** Hides Jio's own (covered) screen ONLY when a fullscreen S.TV+ layer covers it, and empties its image cache. */
    static void sleepJio(Activity a) {
        try {
            ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
            if (content != null && hasFullscreenOverlay(a)) {
                if (content.getVisibility() != View.INVISIBLE) content.setVisibility(View.INVISIBLE);
            }
        } catch (Throwable ignore) {
        }
        clearCoil(a);
    }

    static void wakeJio(Activity a) {
        try {
            ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
            if (content != null && content.getVisibility() != View.VISIBLE) content.setVisibility(View.VISIBLE);
        } catch (Throwable ignore) {
        }
    }

    /** coil3.SingletonImageLoader.get(context).getMemoryCache().clear() */
    static void clearCoil(Activity a) {
        try {
            Class<?> sil = Class.forName("coil3.SingletonImageLoader");
            Object loader = sil.getMethod("get", Class.forName("android.content.Context")).invoke(null, a.getApplicationContext());
            Object mc = loader.getClass().getMethod("getMemoryCache").invoke(loader);
            if (mc != null) mc.getClass().getMethod("clear").invoke(mc);
        } catch (Throwable e) {
            android.util.Log.w("STVMEM", "coil clear: " + e);
        }
    }
}
