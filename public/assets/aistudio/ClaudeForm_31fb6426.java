package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Glass-style input form (replaces the plain system pop-ups): rounded fields, round buttons, tap outside to cancel. */
final class ClaudeForm {
    private ClaudeForm() {}

    interface Ok {
        void ok(Handle h, String[] values);
    }

    /** Lets the caller show progress / errors in the form and close it. */
    static final class Handle {
        private final Activity act;
        private final FrameLayout layer;
        private final TextView status;

        Handle(Activity a, FrameLayout l, TextView s) {
            act = a;
            layer = l;
            status = s;
        }

        void say(String t, boolean error) {
            status.setText(t);
            status.setTextColor(error ? 0xffffe45a : 0xffffffff);
        }

        void close() {
            ClaudeForm.close(layer);
        }
    }

    private static FrameLayout current;

    static boolean showing() {
        return current != null && current.getParent() != null;
    }

    static void closeCurrent() {
        close(current);
    }

    private static void close(final FrameLayout l) {
        if (l == null) return;
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) l.getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            im.hideSoftInputFromWindow(l.getWindowToken(), 0);
        } catch (Throwable ignore) {
        }
        if (current == l) current = null;
        if (l.getParent() != null) ((ViewGroup) l.getParent()).removeView(l);
        try {
            if (!Boolean.TRUE.equals(l.getTag()) && l.getContext() instanceof Activity
                    && !ClaudeSet.hasParentSecure() && !ClaudeX.isLoginSecureActive()) {
                ((Activity) l.getContext()).getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable ignore) {}
        ClaudeHome.wallResume();
    }

    /** secret[i] hides the text of field i (password). */
    static void show(final Activity a, String title, String[] hints, boolean[] secret, String[] initial, String okLabel, final Ok ok) {
        closeCurrent();
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final int sp = Math.min(dm.widthPixels, dm.heightPixels);
        final FrameLayout layer = new FrameLayout(a);
        boolean hadSecure = false;
        try {
            hadSecure = (a.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0;
            a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        } catch (Throwable ignore) {}
        layer.setTag(hadSecure);
        layer.setBackgroundColor(0xb8000000);
        layer.setClickable(true);
        layer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(layer); }
        });

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Math.round(sp * 0.03f), Math.round(sp * 0.022f), Math.round(sp * 0.03f), Math.round(sp * 0.024f));
        ClaudeSet.GlassSpec gs = ClaudeSet.activeGlass(a);
        int tint = (gs != null && gs.gradientColors != null && gs.gradientColors.length > 0) ? gs.gradientColors[0] : 0xff162038;
        int acc = gs != null ? gs.accent : 0xff22d3ee;
        panel.setBackground(new ClaudeGlass.GlassPanel(tint, acc, 224, sp * 0.045f));
        panel.setClickable(true);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);      // a focused (bigger) button is not cut at the panel edge
        panel.setElevation(40f);

        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setShadowLayer(8f, 0f, 2f, 0x99000000);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * 0.030f);
        t.setPadding(0, 0, 0, Math.round(sp * 0.012f));
        panel.addView(t);

        final TextView status = new TextView(a);
        final EditText[] f = new EditText[hints.length];
        final View[] mics = new View[hints.length];
        for (int i = 0; i < hints.length; i++) {
            EditText e = new EditText(a);
            e.setHint(hints[i]);
            e.setHintTextColor(0xccf3e5f5);
            e.setTextColor(Color.WHITE);
            e.setSingleLine(true);
            e.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * 0.024f);
            e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            boolean isNum = hints[i] != null && (hints[i].toLowerCase().contains("number") || hints[i].toLowerCase().contains("otp") || hints[i].toLowerCase().contains("digit") || hints[i].toLowerCase().contains("phone"));
            if (isNum) {
                e.setInputType(InputType.TYPE_CLASS_NUMBER);
            } else if (secret != null && secret[i]) {
                e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            } else {
                e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            }
            if (initial != null && initial[i] != null) e.setText(initial[i]);
            GradientDrawable eg = new GradientDrawable();
            eg.setColor(0x40ffffff);
            eg.setCornerRadius(sp * 0.035f);
            eg.setStroke(2, 0x88ffffff);
            e.setBackground(eg);
            e.setFocusable(true);
            e.setFocusableInTouchMode(true);
            e.setImeOptions(i == hints.length - 1 ? android.view.inputmethod.EditorInfo.IME_ACTION_DONE : android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
            final GradientDrawable egf = eg;
            e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean has) {
                    egf.setStroke(has ? 5 : 2, has ? 0xFFFFD35A : 0x88ffffff);      // a gold frame shows which field is active
                }
            });
            e.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showKeyboard(v); }
            });
            e.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent ev) {
                    if (ev.getAction() == android.view.KeyEvent.ACTION_UP && (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER)) { showKeyboard(v); return true; }
                    return false;
                }
            });
            e.setPadding(Math.round(sp * 0.025f), Math.round(sp * 0.014f), Math.round(sp * 0.025f), Math.round(sp * 0.014f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Math.round(sp * 0.010f);
            
            boolean isSearchOrSingle = !isNum && (hints.length == 1 || (hints[i] != null && (hints[i].toLowerCase().contains("search") || hints[i].toLowerCase().contains("channel") || hints[i].toLowerCase().contains("movie"))));
            if (isSearchOrSingle) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -2, 1.0f);
                row.addView(e, elp);
                
                final EditText targetE = e;
                final View micBtn = new ClaudeGlass.Orb(a, ClaudeIcon.MIC, 0xffff7a45);
                int ms = Math.round(sp * 0.08f);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ms, ms);
                mlp.leftMargin = Math.round(sp * 0.02f);
                micBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {
                            @Override public void onResult(String text) {
                                if (text == null || layer.getParent() == null) return;   // no result, or the form was closed meanwhile
                                targetE.setText(text);
                                targetE.setSelection(text.length());
                                if (ok != null && (hints.length == 1 || (hints[0] != null && (hints[0].toLowerCase().contains("search") || hints[0].toLowerCase().contains("channel") || hints[0].toLowerCase().contains("movie"))))) {
                                    String[] vals = new String[f.length];
                                    for (int k = 0; k < f.length; k++) vals[k] = (f[k] != null ? f[k].getText().toString() : "").trim();
                                    ok.ok(new Handle(a, layer, status), vals);
                                }
                            }
                            @Override public void onError(String msg) {}
                        });
                    }
                });
                row.addView(micBtn, mlp);
                panel.addView(row, lp);
                mics[i] = micBtn;
            } else {
                panel.addView(e, lp);
            }
            f[i] = e;
        }
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * 0.020f);
        status.setShadowLayer(4f, 0f, 1f, 0x99000000);
        status.setPadding(Math.round(sp * 0.01f), 0, 0, Math.round(sp * 0.012f));
        panel.addView(status);

        LinearLayout btns = new LinearLayout(a);
        btns.setGravity(Gravity.END);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        btns.setPadding(Math.round(sp * 0.012f), Math.round(sp * 0.008f), Math.round(sp * 0.012f), Math.round(sp * 0.008f));
        TextView cancel = button(a, "Cancel", 0xffe91e8c, sp);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(layer); }
        });
        btns.addView(cancel);
        TextView go = button(a, okLabel, 0xffff7a00, sp);
        final Handle h = new Handle(a, layer, status);
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] vals = new String[f.length];
                for (int i = 0; i < f.length; i++) vals[i] = f[i].getText().toString().trim();
                ok.ok(h, vals);
            }
        });
        btns.addView(go);
        // the remote stays inside this form: Up / Down walk the fields and then Cancel and Connect, Left / Right move between the two buttons, and nothing escapes to the screen behind
        final int[] ids = new int[f.length + 2];
        for (int q = 0; q < f.length; q++) { f[q].setId(ids[q] = View.generateViewId()); }
        cancel.setId(ids[f.length] = View.generateViewId());
        go.setId(ids[f.length + 1] = View.generateViewId());
        for (int q = 0; q < f.length; q++) {
            if (mics[q] != null) {
                int mid = View.generateViewId();
                mics[q].setId(mid);
                f[q].setNextFocusLeftId(ids[q]);
                f[q].setNextFocusRightId(mid);
                mics[q].setNextFocusLeftId(ids[q]);
                mics[q].setNextFocusRightId(mid);
                mics[q].setNextFocusUpId(q == 0 ? mid : ids[q - 1]);
                mics[q].setNextFocusDownId(q == f.length - 1 ? ids[f.length + 1] : ids[q + 1]);
            } else {
                f[q].setNextFocusLeftId(ids[q]);
                f[q].setNextFocusRightId(ids[q]);
            }
            f[q].setNextFocusUpId(q == 0 ? ids[0] : ids[q - 1]);
            f[q].setNextFocusDownId(q == f.length - 1 ? ids[f.length + 1] : ids[q + 1]);
        }
        int lastField = f.length - 1;
        cancel.setNextFocusUpId(ids[lastField]);
        cancel.setNextFocusDownId(ids[f.length]);
        cancel.setNextFocusLeftId(ids[f.length]);
        cancel.setNextFocusRightId(ids[f.length + 1]);
        go.setNextFocusUpId(ids[lastField]);
        go.setNextFocusDownId(ids[f.length + 1]);
        go.setNextFocusLeftId(ids[f.length]);
        go.setNextFocusRightId(ids[f.length + 1]);
        for (int fi = 0; fi < f.length; fi++) {
            final EditText fe = f[fi];
            final boolean last = fi == f.length - 1;
            fe.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(android.widget.TextView tv, int actionId, android.view.KeyEvent ev) {
                    if (last) { go.performClick(); return true; }      // Done on the keyboard connects
                    View nx = tv.focusSearch(View.FOCUS_DOWN);
                    if (nx != null) nx.requestFocus();
                    return true;
                }
            });
        }
        layer.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent ev) {
                if (keyCode == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                    close(layer);
                    return true;
                }
                return false;
            }
        });
        for (int fi = 0; fi < f.length; fi++) {
            final EditText fe = f[fi];
            fe.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent ev) {
                    if (keyCode == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP) { close(layer); return true; }
                    if (ev.getAction() == android.view.KeyEvent.ACTION_UP && (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER)) { showKeyboard(v); return true; }
                    return false;
                }
            });
        }
        panel.addView(btns);

        int pw = Math.min(dm.widthPixels - Math.round(sp * 0.08f),
                Math.round((sp / dm.density < 560f) ? (dm.widthPixels * 0.86f) : (sp * 0.60f)));      // readable on phones/split-screen while staying compact on tablets/TV
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(pw, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        plp.topMargin = Math.round(dm.heightPixels * 0.07f);
        layer.addView(panel, plp);
        current = layer;
        ((ViewGroup) a.getWindow().getDecorView()).addView(layer, new FrameLayout.LayoutParams(-1, -1));
        layer.bringToFront();
        panel.setAlpha(0f);
        panel.setTranslationY(-sp * 0.03f);
        panel.animate().alpha(1f).translationY(0f).setDuration(200).start();
        try { a.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN); } catch (Throwable ignore) {}
        if (f.length > 0) {
            final EditText first = f[0];
            first.post(new Runnable() { @Override public void run() { first.requestFocus(); } });
        }
    }

    /** Opens the on-screen keyboard for this field (the remote's OK press on a field, or the field getting the focus). */
    static void showKeyboard(final View v) {
        v.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    v.requestFocus();
                    android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) v.getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                    im.showSoftInput(v, android.view.inputmethod.InputMethodManager.SHOW_FORCED);
                } catch (Throwable ignore) {
                }
            }
        }, 250);
    }

    private static TextView button(Activity a, String label, int color, int sp) {
        TextView b = new TextView(a);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * 0.024f);
        b.setGravity(Gravity.CENTER);
        b.setBackground(new ClaudeGloss(color, false, -1));
        b.setPadding(Math.round(sp * 0.05f), Math.round(sp * 0.016f), Math.round(sp * 0.05f), Math.round(sp * 0.016f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Math.round(sp * 0.02f);
        b.setLayoutParams(lp);
        b.setClickable(true);
        b.setFocusable(true);                      // the remote can reach Cancel and Connect, and OK presses them
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) {
                v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
                v.setElevation(has ? 24f : 0f);
                if (v.getBackground() instanceof ClaudeGloss) ((ClaudeGloss) v.getBackground()).setState(has ? new int[]{android.R.attr.state_focused} : new int[0]);
                if (has) {
                    try {
                        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) v.getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                        im.hideSoftInputFromWindow(v.getWindowToken(), 0);      // the keyboard steps aside when a button is reached
                    } catch (Throwable ignore) {}
                }
            }
        });
        b.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent ev) {
                if (ev.getAction() == android.view.KeyEvent.ACTION_UP && (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER)) { v.performClick(); return true; }
                return false;
            }
        });
        return b;
    }
}
