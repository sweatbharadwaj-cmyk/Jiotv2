package com.jio.jioplay.jiotvplustwo;

import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.SeekBar;

/**
 * Remote control for screens built for touch (Video Player+, Music Player+): every tappable view becomes focusable
 * with a bright frame and a small grow, the first one gets focus, and this is re-applied whenever the screen changes
 * (a folder opened, a list refreshed). OK on a focused view clicks it (standard Android behaviour).
 */
final class ClaudeKeyNav {
    private static final java.util.WeakHashMap<ViewGroup, Boolean> ATTACHED = new java.util.WeakHashMap<ViewGroup, Boolean>();

    private ClaudeKeyNav() {}

    static void attach(final ViewGroup root) {
        if (root == null) return;
        if (Boolean.TRUE.equals(ATTACHED.get(root))) {
            root.post(new Runnable() {
                @Override public void run() { recoverFocus(root, null); }
            });
            return;
        }
        ATTACHED.put(root, Boolean.TRUE);
        final long[] last = {0};
        @SuppressWarnings("unchecked")
        final java.lang.ref.WeakReference<View>[] lastFocus = new java.lang.ref.WeakReference[1];
        final Runnable apply = new Runnable() {
            @Override public void run() {
                if (!root.isAttachedToWindow() && root.getWindowToken() == null) return;
                last[0] = android.os.SystemClock.uptimeMillis();
                walk(root, lastFocus);
                if (!recoverFocus(root, lastFocus[0])) {
                    root.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (root.isAttachedToWindow()) {
                                walk(root, lastFocus);
                                recoverFocus(root, lastFocus[0]);
                            }
                        }
                    }, 150);
                }
            }
        };
        final ViewTreeObserver.OnGlobalLayoutListener layoutListener = new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                root.removeCallbacks(apply);
                long since = android.os.SystemClock.uptimeMillis() - last[0];
                root.postDelayed(apply, Math.max(40, 120 - since));
            }
        };
        root.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                root.post(apply);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                root.removeCallbacks(apply);
                ATTACHED.remove(root);
                try {
                    ViewTreeObserver vto = root.getViewTreeObserver();
                    if (vto.isAlive()) vto.removeOnGlobalLayoutListener(layoutListener);
                } catch (Throwable ignore) {}
            }
        });
        root.post(apply);
    }

    private static boolean validFocusTarget(View v) {
        return v != null && v.isShown() && v.isFocusable() && v.getWidth() > 0 && v.getHeight() > 0
                && !"nofocus".equals(v.getTag())
                && !(v instanceof ScrollView) && !(v instanceof HorizontalScrollView) && !(v instanceof AbsListView);
    }

    private static boolean recoverFocus(ViewGroup root, java.lang.ref.WeakReference<View> prevRef) {
        View f = root.findFocus();
        if (f != null && f != root && validFocusTarget(f)) return true;
        View prev = prevRef != null ? prevRef.get() : null;
        if (validFocusTarget(prev) && prev.isAttachedToWindow() && prev.requestFocus()) return true;
        View first = firstFocusable(root);
        return first != null && first.requestFocus();
    }

    private static boolean hasExplicitFocusableChild(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.isFocusable() && !(c instanceof EditText)) return true;
            if (c instanceof ViewGroup && hasExplicitFocusableChild((ViewGroup) c)) return true;
        }
        return false;
    }

    private static void walk(View v, final java.lang.ref.WeakReference<View>[] lastFocus) {
        if (v.getVisibility() != View.VISIBLE || "nofocus".equals(v.getTag())) return;
        if (v instanceof AbsListView) {
            AbsListView lv = (AbsListView) v;
            if (v instanceof android.widget.ListView) {
                android.widget.ListView list = (android.widget.ListView) v;
                if (!list.getItemsCanFocus()) list.setItemsCanFocus(true);
            }
            if (lv.getTag(0x7f0b0001) == null) {
                lv.setTag(0x7f0b0001, Boolean.TRUE);
                lv.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                    @Override public void onChildViewAdded(View parent, View child) { walk(child, lastFocus); }
                    @Override public void onChildViewRemoved(View parent, View child) {}
                });
            }
        }
        boolean interactive = (v.isClickable() || v instanceof SeekBar)
                && !(v instanceof ScrollView) && !(v instanceof HorizontalScrollView)
                && !(v instanceof AbsListView) && !(v instanceof EditText)
                && v.getWidth() > 0 && v.getHeight() > 0;
        if (interactive) {
            if (!v.isFocusable()) v.setFocusable(true);
            if (!(v.getOnFocusChangeListener() instanceof Ring)) {
                v.setOnFocusChangeListener(new Ring(v.getOnFocusChangeListener(), lastFocus));
            }
            if (v instanceof ViewGroup && !hasExplicitFocusableChild((ViewGroup) v)) {
                return;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), lastFocus);
        }
    }

    static View firstFocusable(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE || "nofocus".equals(v.getTag())) return null;
        if (v.isFocusable() && (v.isClickable() || v instanceof SeekBar) && v.getWidth() > 0 && v.getHeight() > 0
                && !(v instanceof ScrollView) && !(v instanceof HorizontalScrollView)
                && !(v instanceof AbsListView) && !(v instanceof EditText)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = firstFocusable(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private static final class Ring implements View.OnFocusChangeListener {
        private final View.OnFocusChangeListener prev;
        private final java.lang.ref.WeakReference<View>[] lastFocus;
        private float baseZ = Float.NaN;
        private android.graphics.drawable.Drawable origFg;
        private boolean origFgSaved = false;

        Ring(View.OnFocusChangeListener prev, java.lang.ref.WeakReference<View>[] lastFocus) {
            this.prev = prev;
            this.lastFocus = lastFocus;
        }

        @Override public void onFocusChange(View v, boolean has) {
            if (prev != null) prev.onFocusChange(v, has);
            if (has && lastFocus != null) lastFocus[0] = new java.lang.ref.WeakReference<View>(v);
            if (Float.isNaN(baseZ)) baseZ = v.getTranslationZ();
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(100).start();
            v.setTranslationZ(has ? baseZ + 12f : baseZ);
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                if (!origFgSaved) {
                    origFg = v.getForeground();
                    origFgSaved = true;
                }
                if (has) {
                    float dens = v.getResources().getDisplayMetrics().density;
                    GradientDrawable fg = new GradientDrawable();
                    fg.setCornerRadius(Math.max(14f, Math.min(v.getWidth(), v.getHeight()) * 0.14f));
                    fg.setStroke(Math.max(Math.round(3.5f * dens), Math.round(Math.min(v.getWidth(), v.getHeight()) * 0.045f)), 0xff22d3ee);
                    fg.setColor(0x2822d3ee);
                    v.setForeground(fg);
                } else {
                    v.setForeground(origFg);
                }
            }
            if (has) {
                v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), false);
            }
            v.invalidate();
        }
    }
}
