package com.jio.jioplay.jiotvplustwo;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

/** One look for every pop-up (search boxes, login forms): a rich cola / green / rose glass panel and glossy buttons, never plain black. */
final class ClaudeDialog {
    private ClaudeDialog() {}

    /** Shows the dialog and dresses it. */
    static AlertDialog show(AlertDialog d) {
        try {
            d.show();
        } catch (Throwable t) {          // BadTokenException when the activity is already finishing
            return d;
        }
        style(d);
        return d;
    }

    static void style(final AlertDialog d) {
        try {
            final float dn = d.getContext().getResources().getDisplayMetrics().density;
            ClaudeSet.GlassSpec gs = ClaudeSet.activeGlass(d.getContext());
            int tint = (gs != null && gs.gradientColors != null && gs.gradientColors.length > 0) ? gs.gradientColors[0] : 0xff162038;
            int acc = gs != null ? gs.accent : 0xff22d3ee;
            d.getWindow().setBackgroundDrawable(new ClaudeGlass.GlassPanel(tint, acc, 224, 22 * dn));
            for (String pn : new String[] {"parentPanel", "topPanel", "contentPanel", "customPanel", "buttonPanel", "scrollView", "custom", "titleDivider", "titleDividerTop", "titleDividerNoCustom"}) {
                int pid = d.getContext().getResources().getIdentifier(pn, "id", "android");
                View pv = pid == 0 ? null : d.findViewById(pid);
                if (pv != null) {
                    if (pn.startsWith("titleDivider")) pv.setVisibility(View.GONE);
                    else pv.setBackground(null);        // let the glass panel show through
                }
            }
            if (d.getWindow() != null) fields(d.getWindow().getDecorView());
            int ti = d.getContext().getResources().getIdentifier("alertTitle", "id", "android");
            View t = ti == 0 ? null : d.findViewById(ti);
            if (t instanceof TextView) {
                ((TextView) t).setTextColor(0xffffffff);
                ((TextView) t).setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                ((TextView) t).setShadowLayer(4f, 0, 1f, 0xaa000000);
            }
            int mi = d.getContext().getResources().getIdentifier("message", "id", "android");
            View m = mi == 0 ? null : d.findViewById(mi);
            if (m instanceof TextView) ((TextView) m).setTextColor(0xffffffff);
            int[][] pal = {{0xff22c55e, 0xff0f766e}, {0xffec4899, 0xff9d174d}, {0xfff59e0b, 0xffb45309}};
            int[] which = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE};
            for (int i = 0; i < which.length; i++) {
                Button b = d.getButton(which[i]);
                if (b == null) continue;
                b.setTextColor(0xffffffff);
                b.setAllCaps(false);
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setShadowLayer(3f, 0, 1f, 0xaa000000);
                b.setPadding(Math.round(18 * dn), 0, Math.round(18 * dn), 0);
                final ClaudeDomeDrawable dome = new ClaudeDomeDrawable(pal[i][0], pal[i][1], false, -1f).withAurora(i * 1.4f);
                b.setBackground(dome);
                b.setFocusable(true);
                b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override public void onFocusChange(View v, boolean hasFocus) {
                        dome.setFocused(hasFocus);
                        v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(110).start();
                    }
                });
                ViewGroup.LayoutParams lp = b.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) lp).setMargins(Math.round(6 * dn), Math.round(6 * dn), Math.round(6 * dn), Math.round(6 * dn));
                    ((ViewGroup.MarginLayoutParams) lp).height = Math.round(42 * dn);
                    b.setLayoutParams(lp);
                }
            }
        } catch (Throwable ignore) {
        }
    }

    private static void fields(View v) {
        if (v instanceof android.widget.EditText) {
            field((android.widget.EditText) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) fields(g.getChildAt(i));
        }
    }

    /** A glossy rounded text-field background for the inputs inside a pop-up. */
    static void field(final android.widget.EditText e) {
        try {
            final float dn = e.getResources().getDisplayMetrics().density;
            final GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x44ffffff, 0x22ffffff});
            g.setCornerRadius(14 * dn);
            g.setStroke(Math.max(1, Math.round(dn)), 0x99ffffff);
            e.setBackground(g);
            e.setTextColor(0xffffffff);
            e.setHintTextColor(0xccffffff);
            e.setPadding(Math.round(14 * dn), Math.round(10 * dn), Math.round(14 * dn), Math.round(10 * dn));
            e.setFocusable(true);
            e.setFocusableInTouchMode(true);
            e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    g.setStroke(Math.max(2, Math.round((hasFocus ? 2.5f : 1f) * dn)), hasFocus ? 0xff22d3ee : 0x99ffffff);
                }
            });
        } catch (Throwable ignore) {
        }
    }
}
