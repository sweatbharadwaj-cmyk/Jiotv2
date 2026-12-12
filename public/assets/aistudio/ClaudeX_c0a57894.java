package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.view.Gravity;

import android.view.KeyEvent;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.Map;

/** Extra features for the S.TV+ build: update indicator, radio / music, tamper guard. */
public final class ClaudeX {
    private ClaudeX() {}

    // ---------------------------------------------------------------- helpers
    private static GradientDrawable shape(int color, float r, int stroke, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        if (stroke > 0) g.setStroke(stroke, strokeColor);
        return g;
    }

    private static TextView tv(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private static void place(Window w) {
        try {
            Class<?> k = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeSettings");
            k.getMethod("place", Window.class).invoke(null, w);
        } catch (Throwable e) {
            w.setLayout(560, -1);
            w.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        }
    }

    // ------------------------------------------------------- channel update flag
    private static int[] chanSig() {
        try {
            Class<?> r9 = Class.forName("J1.R9");
            Field f = r9.getField("a");
            Object u5 = f.get(null);
            if (u5 == null) return null;
            Method m = u5.getClass().getMethod("i1");
            Object map = m.invoke(u5);
            if (!(map instanceof Map)) return null;
            Map<?, ?> mm = (Map<?, ?>) map;
            if (mm.isEmpty()) return null;
            int h = 0;
            for (Object k : mm.keySet()) h += String.valueOf(k).hashCode() * 31;
            return new int[] {mm.size(), h};
        } catch (Throwable e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("claude_x", Context.MODE_PRIVATE);
    }

    /** true when Jio's channel list differs from what the user last acknowledged. */
    public static boolean changed(Context c) {
        int[] s = chanSig();
        if (s == null) return false;
        SharedPreferences p = prefs(c);
        if (!p.contains("n")) {
            p.edit().putInt("n", s[0]).putInt("h", s[1]).apply();
            return false;
        }
        return p.getInt("n", -1) != s[0] || p.getInt("h", 0) != s[1];
    }

    public static String changeText(Context c) {
        int[] s = chanSig();
        if (s == null) return "";
        int d = s[0] - prefs(c).getInt("n", s[0]);
        return d > 0 ? "+" + d + " new" : d < 0 ? (-d) + " removed" : "list changed";
    }

    private static void ack(Context c) {
        keptBar = null;
        int[] s = chanSig();
        if (s != null) prefs(c).edit().putInt("n", s[0]).putInt("h", s[1]).apply();
        try {
            Class<?> k = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar");
            k.getMethod("rebuild").invoke(null);
        } catch (Throwable ignore) {
        }
    }

    // ------------------------------------------------- settings icon grid (sections of round glossy tiles)
    private static final String P = "com.jio.jioplay.jiotvplustwo.";
    static Context ctx;
    public static Object lastItem, lastData;
    public static int lastA, lastB;

    public static int light(int c) {
        return ClaudeGloss.mix(c, 0xffffffff, 0.22f);
    }

    private static View.OnClickListener modeL(final Activity a, final Dialog d, final int m) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    d.dismiss();
                } catch (Throwable ignore) {
                }
                ClaudeMode.set(a, m);
            }
        };
    }

    private static View.OnClickListener quick(Activity a, Dialog d, int code) {
        try {
            return (View.OnClickListener) Class.forName(P + "ClaudeSettings$Quick")
                    .getConstructor(Dialog.class, Activity.class, int.class).newInstance(d, a, code);
        } catch (Throwable e) {
            return null;
        }
    }

    private static View.OnClickListener rowL(Activity a, int code) {
        try {
            return (View.OnClickListener) Class.forName(P + "ClaudeSettings$Row")
                    .getConstructor(Activity.class, int.class).newInstance(a, code);
        } catch (Throwable e) {
            return null;
        }
    }

    private static void applyFocusStyle(final View v, final android.graphics.drawable.Drawable bg, final int glowColor) {
        v.setFocusable(true);
        v.setFocusableInTouchMode(false);
        v.setClickable(true);
        final View.OnFocusChangeListener prev = v.getOnFocusChangeListener();
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View view, boolean hasFocus) {
                if (prev != null) prev.onFocusChange(view, hasFocus);
                if (bg instanceof ClaudeDomeDrawable) {
                    ((ClaudeDomeDrawable) bg).setFocused(hasFocus);
                } else if (bg instanceof ClaudeCornerFrame) {
                    ((ClaudeCornerFrame) bg).setFocused(hasFocus);
                }
                view.animate().cancel();
                view.animate().scaleX(hasFocus ? 1.07f : 1.0f).scaleY(hasFocus ? 1.07f : 1.0f).setDuration(120).start();
                view.setElevation(hasFocus ? 18f : 10f);
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    if (hasFocus) {
                        android.graphics.drawable.GradientDrawable fg = new android.graphics.drawable.GradientDrawable();
                        fg.setCornerRadius(Math.max(18f, Math.min(view.getWidth(), view.getHeight()) * 0.25f));
                        fg.setStroke(4, glowColor);
                        fg.setColor(0x1822d3ee);
                        view.setForeground(fg);
                    } else {
                        view.setForeground(null);
                    }
                }
                if (hasFocus) view.requestRectangleOnScreen(new android.graphics.Rect(0, 0, view.getWidth(), view.getHeight()), false);
            }
        });
        v.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View view, int keyCode, KeyEvent event) {
                boolean okKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
                if (!okKey) return false;
                if (bg instanceof ClaudeDomeDrawable) {
                    ((ClaudeDomeDrawable) bg).setPressed(event.getAction() == KeyEvent.ACTION_DOWN);
                }
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    view.performClick();
                }
                return true;
            }
        });
    }

    private static View tile(Activity a, int icon, String label, int color, View.OnClickListener l) {
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int shortPx = Math.min(dm.widthPixels, dm.heightPixels);
        int orbPx = Math.max(Math.round(44f * dm.density), Math.min(Math.round(72f * dm.density), Math.round(shortPx * 0.115f)));
        return tile(a, icon, label, color, l, orbPx, 12.5f);
    }

    private static View tile(Activity a, int icon, String label, int color, View.OnClickListener l, int size, float tsp) {
        float dens = a.getResources().getDisplayMetrics().density;
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Math.max(2, Math.round(4f * dens));
        t.setPadding(p, p, p, p);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.ImageView c = new android.widget.ImageView(a);
        c.setImageDrawable(new ClaudeIcon(icon, color));
        c.setPadding(size / 4, size / 4, size / 4, size / 4);
        ClaudeDomeDrawable orbBg = new ClaudeDomeDrawable(color, false, size / 2f);
        c.setBackground(orbBg);
        c.setElevation(10f);
        c.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        t.addView(c);
        TextView n = tv(a, label, tsp, 0xfff2f2f7);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        n.setPadding(0, Math.max(4, Math.round(8f * dens)), 0, 0);
        t.addView(n);
        if (l != null) t.setOnClickListener(l);
        applyFocusStyle(t, orbBg, 0xff22d3ee);
        return t;
    }

    private static LinearLayout section(Activity a, String title) {
        LinearLayout sec = new LinearLayout(a);
        sec.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 18;
        sec.setLayoutParams(lp);
        TextView h = tv(a, title, 13.5f, 0xffe3e3ea);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        h.setLetterSpacing(0.14f);
        h.setPadding(10, 0, 0, 12);
        sec.addView(h);
        return sec;
    }

    private static LinearLayout rowBox(Activity a) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.TOP);
        row.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private static View spacer(Activity a) {
        View sp = new View(a);
        sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return sp;
    }

    // ---- inline detail area (replaces the separate pop-ups) ----
    private static LinearLayout detail;
    private static int detailKind = -1;

    private static Object call(String cls, String m, Class<?>[] types, Object... args) throws Exception {
        return Class.forName(P + cls).getMethod(m, types).invoke(null, args);
    }

    private static TextView sub(Activity a, String t) {
        TextView v = tv(a, t, 14f, 0xffe3e3ea);
        v.setPadding(8, 18, 0, 8);
        return v;
    }

    private static String field(String n) {
        try {
            return (String) Class.forName(P + "ClaudeSettings").getField(n).get(null);
        } catch (Throwable e) {
            return "";
        }
    }

    private static View chips(Activity a, String options, int kind) {
        try {
            return (View) call("ClaudeSettings", "chips", new Class<?>[] {Context.class, String.class, int.class}, a, options, kind);
        } catch (Throwable e) {
            return new View(a);
        }
    }

    private static TextView row(Activity a, String text, boolean sel) {
        try {
            return (TextView) call("ClaudeSettings", "rowv", new Class<?>[] {Context.class, String.class, boolean.class}, a, text, sel);
        } catch (Throwable e) {
            return tv(a, text, 14f, Color.WHITE);
        }
    }

    private interface Pick {
        void on(String name);
    }

    private static void chipGrid(final Activity a, LinearLayout box, final java.util.List<String> names, final java.util.List<String> labels, String selected, final int mode, final Pick pick) {
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int cols = (dm.widthPixels / Math.max(1f, dm.density)) < 440f ? 2 : 3;
        LinearLayout row = null;
        for (int i = 0; i < names.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(a);
                box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            final String n = names.get(i);
            boolean on = n.equals(selected);
            TextView c = tv(a, labels.get(i), 13f, Color.WHITE);
            c.setGravity(Gravity.CENTER);
            c.setSingleLine(true);
            c.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            ClaudeDomeDrawable pillBg = new ClaudeDomeDrawable(on ? ClaudeMode.modeColor(mode) : 0xff6b7280, on, -1f);
            c.setBackground(pillBg);
            c.setPadding(14, 20, 14, 20);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(5, 5, 5, 5);
            c.setLayoutParams(lp);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pick.on(n);
                    openDetail(a, 1, true);
                }
            });
            applyFocusStyle(c, pillBg, 0xff22d3ee);
            row.addView(c);
        }
        if (row != null) {
            for (int k = names.size() % 3; k != 0 && k < 3; k++) {
                View sp = new View(a);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                row.addView(sp);
            }
        }
    }

    /** The same two filters (language, category) for Radio, Music, DD Plus, Git TV and IPTV. */
    private static void langChips(final Activity a, LinearLayout box, final int mode) {
        java.util.List<String> names = ClaudeMode.langNames();
        java.util.List<String> labels = new java.util.ArrayList<String>();
        for (String n : names) labels.add(n + "  " + ClaudeMode.langCount(n));
        chipGrid(a, box, names, labels, ClaudeMode.curLang(), mode, new Pick() {
            @Override public void on(String name) { ClaudeMode.pickLang(a, name); }
        });
        java.util.List<String> cats = ClaudeMode.catNames();
        if (cats.size() > 1) {
            box.addView(sub(a, "Category"));
            java.util.List<String> cn = new java.util.ArrayList<String>();
            java.util.List<String> cl = new java.util.ArrayList<String>();
            cn.add("");
            cl.add("All  " + ClaudeMode.catCount(""));
            for (String c : cats) {
                cn.add(c);
                cl.add(c + "  " + ClaudeMode.catCount(c));
            }
            chipGrid(a, box, cn, cl, ClaudeMode.curCat(), mode, new Pick() {
                @Override public void on(String name) { ClaudeMode.pickCat(a, name); }
            });
        }
    }

    /** Selectable option chips for the DD Plus / Git TV video settings. */
    private static View optRows(final Activity a, final String[] labels, int sel, final int code) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(a);
                box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            final int idx = i;
            TextView c = tv(a, labels[i], 13f, Color.WHITE);
            c.setGravity(Gravity.CENTER);
            c.setSingleLine(true);
            c.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            boolean on = i == sel;
            ClaudeDomeDrawable optBg = new ClaudeDomeDrawable(on ? ClaudeMode.modeColor(ClaudeMode.cur) : 0xff6b7280, on, -1f);
            c.setBackground(optBg);
            c.setPadding(14, 20, 14, 20);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(5, 5, 5, 5);
            c.setLayoutParams(lp);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (code == 0) ClaudeVideo.setQuality(idx);
                    else if (code == 1) ClaudeVideo.setRatio(idx);
                    else ClaudeVideo.setSpeed(idx);
                    openDetail(a, 0, true);
                }
            });
            applyFocusStyle(c, optBg, 0xff22d3ee);
            row.addView(c);
        }
        if (row != null) {
            for (int k = labels.length % 3; k != 0 && k < 3; k++) {
                View sp = new View(a);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                row.addView(sp);
            }
        }
        return box;
    }

    private static void fill(final Activity a, int kind) {
        detail.removeAllViews();
        String title = kind == 0 ? "Video" : kind == 1 ? (ClaudeMode.cur == 0 ? "TV channels" : ClaudeMode.cur == 1 ? "Radio stations" : ClaudeMode.cur == 2 ? "Music" : ClaudeMode.modeName(ClaudeMode.cur) + " channels") : kind == 2 ? "Audio and Subtitles" : "About S.TV+";
        TextView h = tv(a, title, 17f, Color.WHITE);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        h.setPadding(8, 20, 0, 4);
        detail.addView(h);
        if (kind == 0 && ClaudeMode.cur >= 3) {
            detail.addView(sub(a, "Quality"));
            detail.addView(optRows(a, ClaudeVideo.QUAL, ClaudeVideo.quality, 0));
            detail.addView(sub(a, "Screen ratio"));
            detail.addView(optRows(a, new String[] {"Fit", "Stretch", "Zoom"}, ClaudeVideo.ratio, 1));
            detail.addView(sub(a, "Playback speed"));
            detail.addView(optRows(a, new String[] {"0.5x", "1x", "1.25x", "1.5x", "2x"}, ClaudeVideo.speedIdx, 2));
        } else if (kind == 0 && ClaudeMode.cur != 0) {
            detail.addView(row(a, "Video options (quality, screen ratio, speed) apply to TV, DD Plus and Git TV.", false));
        } else if (kind == 0) {
            detail.addView(sub(a, "Quality"));
            detail.addView(chips(a, "Auto (4K)|1080p|720p|480p", 0));
            detail.addView(sub(a, "Screen ratio"));
            detail.addView(chips(a, "Fit|Stretch|Zoom", 1));
            detail.addView(sub(a, "Playback speed"));
            detail.addView(chips(a, "0.5x|1x|1.25x|1.5x|2x", 2));
        } else if (kind == 1) {
            if (ClaudeMode.cur == 0) {
                detail.addView(sub(a, "Language  (tap several)"));
                detail.addView(chips(a, field("LANGS"), 3));
                detail.addView(sub(a, "Category  (tap several)"));
                detail.addView(chips(a, field("CATS"), 4));
                detail.addView(sub(a, "Channel bar position"));
                detail.addView(chips(a, field("POSS"), 5));
            } else if (ClaudeMode.cur == 5) {
                detail.addView(sub(a, "IPTV servers"));
                for (int k = 0; k < ClaudeIptv.ACCTS.size(); k++) {
                    final int idx = k;
                    String[] ac = ClaudeIptv.ACCTS.get(k);
                    LinearLayout line = new LinearLayout(a);
                    line.setGravity(Gravity.CENTER_VERTICAL);
                    boolean act = (k == ClaudeIptv.active);
                    TextView nameV = row(a, (act ? "●  " : "○  ") + ac[0] + "   " + ac[2], act);
                    nameV.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                    nameV.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { ClaudeMode.iptvSwitch(a, idx); }
                    });
                    applyFocusStyle(nameV, nameV.getBackground(), 0xff22d3ee);
                    TextView del = row(a, "✕", true);
                    del.setGravity(Gravity.CENTER);
                    del.setLayoutParams(new LinearLayout.LayoutParams(130, -2));
                    del.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { ClaudeMode.iptvRemove(a, idx); }
                    });
                    applyFocusStyle(del, del.getBackground(), 0xffff453a);
                    line.addView(nameV);
                    line.addView(del);
                    detail.addView(line);
                }
                TextView add = row(a, "+  Add server", true);
                add.setGravity(Gravity.CENTER);
                add.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { ClaudeMode.iptvAdd(a); }
                });
                applyFocusStyle(add, add.getBackground(), 0xff30d158);
                detail.addView(add);
                if (ClaudeIptv.info.length() > 0) detail.addView(row(a, ClaudeIptv.info, false));
            } else {
                detail.addView(sub(a, "Language"));
                langChips(a, detail, ClaudeMode.cur);
            }
        } else if (kind == 2 && ClaudeMode.cur != 0) {
            detail.addView(row(a, ClaudeMode.cur >= 3 ? "This channel plays its own audio track." : "Audio is automatic for this station.", false));
        } else if (kind == 2) {
            try {
                Object ex = Class.forName("J1.X6").getField("a").get(null);
                Object pl = ex == null ? null : ex.getClass().getField("a").get(ex);
                if (pl == null) throw new IllegalStateException();
                Class<?> player = Class.forName("androidx.media3.common.Player");
                Object tracks = player.getMethod("getCurrentTracks").invoke(pl);
                Object groups = tracks.getClass().getMethod("getGroups").invoke(tracks);
                Class<?>[] at = {Activity.class, LinearLayout.class, java.util.List.class, int.class};
                detail.addView(sub(a, "Audio language"));
                LinearLayout au = new LinearLayout(a);
                au.setOrientation(LinearLayout.VERTICAL);
                call("ClaudeSettings", "addTracks", at, a, au, groups, 1);
                detail.addView(au);
                detail.addView(sub(a, "Subtitles"));
                LinearLayout su = new LinearLayout(a);
                su.setOrientation(LinearLayout.VERTICAL);
                TextView off = row(a, "Off", false);
                try {
                    Class<?> grp = Class.forName("androidx.media3.common.Tracks$Group");
                    off.setOnClickListener((View.OnClickListener) Class.forName(P + "ClaudeSettings$Trk")
                            .getConstructor(Activity.class, grp, int.class, int.class).newInstance(a, null, -1, 3));
                } catch (Throwable ignore) {
                }
                applyFocusStyle(off, off.getBackground(), 0xff22d3ee);
                su.addView(off);
                call("ClaudeSettings", "addTracks", at, a, su, groups, 3);
                detail.addView(su);
            } catch (Throwable e) {
                detail.addView(row(a, "Play a channel first, then its audio and subtitle tracks appear here.", false));
            }
        } else {
            String verName = "6.0.48";
            try {
                String vn = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
                if (vn != null && !vn.trim().isEmpty()) verName = vn.trim();
            } catch (Throwable ignore) {}
            try {
                Class<?>[] two = {String.class, String.class};
                detail.addView(row(a, (String) call("ClaudeSettings", "line", two, "Version", verName), false));
                detail.addView(row(a, (String) call("ClaudeSettings", "line", two, "Package", a.getPackageName()), false));
                detail.addView(row(a, (String) call("ClaudeSettings", "line", two, "Player", "Google Media3 ExoPlayer"), false));
                long cb = (Long) call("ClaudeSettings", "cacheBytes", new Class<?>[] {Activity.class}, a);
                String mb = (String) call("ClaudeSettings", "mb", new Class<?>[] {long.class}, cb);
                TextView cache = row(a, (String) call("ClaudeSettings", "line", two, "Cache", mb), false);
                detail.addView(cache);
                TextView clear = row(a, "Clear cache", true);
                clear.setGravity(Gravity.CENTER);
                clear.setOnClickListener((View.OnClickListener) Class.forName(P + "ClaudeSettings$Wipe")
                        .getConstructor(Activity.class, TextView.class).newInstance(a, cache));
                applyFocusStyle(clear, clear.getBackground(), 0xffff9f0a);
                detail.addView(clear);
            } catch (Throwable e) {
                detail.addView(row(a, "S.TV+  " + verName, false));
            }
        }
    }

    /** Jio TV language / category / bar position chips, for the new Settings page. */
    public static void jioFilters(Activity a, LinearLayout box) {
        box.addView(sub(a, "Language  (tap several)"));
        box.addView(chips(a, field("LANGS"), 3));
        box.addView(sub(a, "Category  (tap several)"));
        box.addView(chips(a, field("CATS"), 4));
        box.addView(sub(a, "Channel bar position"));
        box.addView(chips(a, field("POSS"), 5));
    }

    static void openDetail(Activity a, int kind, boolean force) {
        if (detail == null) return;
        if (!force && detailKind == kind && detail.getChildCount() > 0) {
            detail.removeAllViews();
            detailKind = -1;
            return;
        }
        detailKind = kind;
        fill(a, kind);
    }

    private static View.OnClickListener open(final Activity a, final int kind) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) { openDetail(a, kind, false); }
        };
    }

    /** Whole icon area of the Settings panel, in three related groups, details open inline below. */
    public static View grid(final Activity a, final Dialog dlg) {
        ctx = a.getApplicationContext();
        detailKind = -1;
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        all.setPadding(0, 0, 0, 8);

        LinearLayout s1 = section(a, "WATCH");
        LinearLayout r1 = rowBox(a);
        r1.addView(tile(a, ClaudeIcon.GUIDE, "TV Guide", 0xffff9f0a, quick(a, dlg, 0)));
        r1.addView(tile(a, ClaudeIcon.HEART, "Favourite", 0xffff375f, quick(a, dlg, 2)));
        r1.addView(tile(a, ClaudeIcon.LOCK, "Lock", 0xffff9f0a, quick(a, dlg, 4)));
        r1.addView(tile(a, ClaudeIcon.POPUP, "Popup", 0xffffb020, quick(a, dlg, 5)));
        s1.addView(r1);
        all.addView(s1);

        LinearLayout s2 = section(a, "PLAYBACK");
        LinearLayout r2 = rowBox(a);
        r2.addView(tile(a, ClaudeIcon.VIDEO, "Video", 0xffff6a3d, open(a, 0)));
        r2.addView(tile(a, ClaudeIcon.CHANNELS, ClaudeMode.cur == 1 ? "Stations" : ClaudeMode.cur == 2 ? "Music" : "Channels", 0xffe91e8c, open(a, 1)));
        r2.addView(tile(a, ClaudeIcon.AUDIO, "Audio", 0xffbf5af2, open(a, 2)));
        r2.addView(spacer(a));
        s2.addView(r2);
        all.addView(s2);

        // the Video / Channels / Audio details open right under their buttons, where the user is looking
        detail = new LinearLayout(a);
        detail.setOrientation(LinearLayout.VERTICAL);
        detail.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        all.addView(detail);

        LinearLayout s3 = section(a, "ACCOUNT & APP");
        LinearLayout r3 = rowBox(a);
        r3.addView(tile(a, ClaudeIcon.KEY, "Login", 0xff30d158, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlg != null) dlg.dismiss();
                showJioTvLogin(a);
            }
        }));
        r3.addView(tile(a, ClaudeIcon.LOGOUT, "Logout", 0xffff453a, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (dlg != null) dlg.dismiss();
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                doLogout(a);
            }
        }));
        boolean ch = changed(a);
        r3.addView(tile(a, ClaudeIcon.UPDATE, ch ? "Update" : "Updated", ch ? 0xffff453a : 0xff34c759,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean was = changed(a);
                        String what = changeText(a);
                        ack(a);
                        if (dlg != null) dlg.dismiss();
                        Toast.makeText(a, was ? "Channel list updated (" + what + ")" : "Everything is up to date", Toast.LENGTH_SHORT).show();
                    }
                }));
        r3.addView(tile(a, ClaudeIcon.ABOUT, "About", 0xff8e8e93, open(a, 3)));
        s3.addView(r3);
        all.addView(s3);

        ClaudeKeyNav.attach(all);
        return all;
    }

    // ------------------------------------------------------------ gear button (iPhone-style)
    public static View fab(final Activity a) {
        View v = new View(a);           // the old round gear is gone: Jio TV uses the corner Settings button
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 0);
        v.setLayoutParams(lp);
        v.setVisibility(View.GONE);
        return v;
    }

    private static final java.util.Map<android.graphics.Bitmap, Integer> DOM_CACHE =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<android.graphics.Bitmap, Integer>());

    // ------------------------------------------- channel name pill takes the colour of its logo
    /** Most prominent saturated colour of the logo, or 0 when the logo is black/white/grey. */
    static int dominant(android.graphics.Bitmap bm) {
        if (bm == null) return 0;
        Integer cached = DOM_CACHE.get(bm);
        if (cached != null) return cached;
        try {
            int w = bm.getWidth(), h = bm.getHeight();
            if (w < 2 || h < 2) return 0;
            int steps = 12;
            float[] hsv = new float[3];
            float[] wt = new float[24];
            long[] sr = new long[24], sg = new long[24], sb = new long[24], sn = new long[24];
            for (int yi = 0; yi < steps; yi++) {
                int y = Math.min(h - 1, yi * h / steps);
                for (int xi = 0; xi < steps; xi++) {
                    int px = bm.getPixel(Math.min(w - 1, xi * w / steps), y);
                    if (((px >>> 24) & 255) < 200) continue;
                    Color.colorToHSV(px, hsv);
                    if (hsv[1] < 0.35f || hsv[2] < 0.25f) continue;
                    int bin = ((int) (hsv[0] / 15f)) % 24;
                    wt[bin] += hsv[1] * hsv[2];
                    sr[bin] += (px >> 16) & 255;
                    sg[bin] += (px >> 8) & 255;
                    sb[bin] += px & 255;
                    sn[bin]++;
                }
            }
            int best = -1;
            float bw = 0;
            for (int i = 0; i < 24; i++) {
                float v = wt[i] + wt[(i + 1) % 24] * 0.5f + wt[(i + 23) % 24] * 0.5f;
                if (v > bw) { bw = v; best = i; }
            }
            int out = 0;
            if (best >= 0 && bw >= 0.4f) {
                int bPrev = (best + 23) % 24, bNext = (best + 1) % 24;
                long cnt = sn[best] + sn[bPrev] + sn[bNext];
                if (cnt > 0) {
                    long r = sr[best] + sr[bPrev] + sr[bNext];
                    long g = sg[best] + sg[bPrev] + sg[bNext];
                    long b = sb[best] + sb[bPrev] + sb[bNext];
                    out = 0xff000000 | ((int) (r / cnt) << 16) | ((int) (g / cnt) << 8) | (int) (b / cnt);
                }
            }
            DOM_CACHE.put(bm, out);
            return out;
        } catch (Throwable e) {
            return 0;
        }
    }

    /** {main, second} colours of a logo, or null for black/white/grey logos. */
    static int[] colors(android.graphics.Bitmap bm) {
        try {
            int w = bm.getWidth(), h = bm.getHeight();
            if (w < 2 || h < 2) return null;
            int steps = 44;
            float[] hsv = new float[3];
            float[] wt = new float[24];
            long[] sr = new long[24], sg = new long[24], sb = new long[24], sn = new long[24];
            for (int yi = 0; yi < steps; yi++) {
                for (int xi = 0; xi < steps; xi++) {
                    int px = bm.getPixel(Math.min(w - 1, xi * w / steps), Math.min(h - 1, yi * h / steps));
                    if (((px >>> 24) & 255) < 200) continue;
                    Color.colorToHSV(px, hsv);
                    if (hsv[1] < 0.3f || hsv[2] < 0.22f) continue;
                    int bin = ((int) (hsv[0] / 15f)) % 24;
                    wt[bin] += hsv[1] * hsv[2];
                    sr[bin] += (px >> 16) & 255;
                    sg[bin] += (px >> 8) & 255;
                    sb[bin] += px & 255;
                    sn[bin]++;
                }
            }
            int b1 = -1;
            float w1 = 0;
            for (int i = 0; i < 24; i++) if (wt[i] > w1) { w1 = wt[i]; b1 = i; }
            if (b1 < 0 || w1 < 3f) return null;
            int b2 = -1;
            float w2 = 0;
            for (int i = 0; i < 24; i++) {
                int dist = Math.min((i - b1 + 24) % 24, (b1 - i + 24) % 24);
                if (dist >= 3 && wt[i] > w2) { w2 = wt[i]; b2 = i; }
            }
            int c1 = 0xff000000 | ((int) (sr[b1] / sn[b1]) << 16) | ((int) (sg[b1] / sn[b1]) << 8) | (int) (sb[b1] / sn[b1]);
            int c2;
            if (b2 >= 0 && w2 > w1 * 0.18f) {
                c2 = 0xff000000 | ((int) (sr[b2] / sn[b2]) << 16) | ((int) (sg[b2] / sn[b2]) << 8) | (int) (sb[b2] / sn[b2]);
            } else {
                c2 = ClaudeGloss.mix(c1, 0xff000000, 0.45f);
            }
            return new int[] {c1, c2};
        } catch (Throwable e) {
            return null;
        }
    }

    /** If the logo is already in memory, draw it right now (no empty circle on first paint). */
    private static final java.util.List<String> seenUrls = new java.util.ArrayList<String>();

    private static void noteUrl(String url) {
        try {
            synchronized (seenUrls) {
                if (seenUrls.size() >= 60 || seenUrls.contains(url)) return;
                seenUrls.add(url);
                if (seenUrls.size() == 60 && ctx != null) {
                    StringBuilder sb = new StringBuilder();
                    for (String u : seenUrls) sb.append(u).append((char) 10);
                    ctx.getSharedPreferences("claude_x", Context.MODE_PRIVATE).edit().putString("warm", sb.toString()).apply();
                }
            }
        } catch (Throwable ignore) {
        }
    }

    /** At app start: load the logos of the first bar screens straight from disk into the bar's memory cache. */
    private static void warmSaved() {
        try {
            if (ctx == null) return;
            String saved = ctx.getSharedPreferences("claude_x", Context.MODE_PRIVATE).getString("warm", "");
            if (saved.isEmpty()) return;
            Class<?> bar = Class.forName(P + "ClaudeChannelBar");
            java.lang.reflect.Field cf = bar.getField("cache");
            if (cf.get(null) == null) {
                cf.set(null, new java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>());
                bar.getField("pool").set(null, java.util.concurrent.Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
                    @Override public Thread newThread(Runnable r) {
                        Thread t = new Thread(r, "stv-bar-pool");
                        t.setPriority(Thread.MIN_PRIORITY);
                        return t;
                    }
                }));
            }
            final java.util.Map<String, Object> cm = (java.util.Map<String, Object>) cf.get(null);
            final Method trim = bar.getMethod("trim", android.graphics.Bitmap.class);
            java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(3);
            for (final String u : saved.split("\\s+")) {
                if (u.isEmpty()) continue;
                ex.execute(new Runnable() {
                    @Override public void run() {
                        try {
                            android.graphics.Bitmap bm = fetch(u);
                            if (bm != null) {
                                Object tr = trim.invoke(null, bm);
                                if (tr != null) cm.put(u, tr);
                            }
                        } catch (Throwable ignore) {
                        }
                    }
                });
            }
            ex.shutdown();
        } catch (Throwable ignore) {
        }
    }

    public static boolean instant(android.widget.ImageView iv, String url) {
        noteUrl(url);
        try {
            Class<?> bar = Class.forName(P + "ClaudeChannelBar");
            Object cache = bar.getField("cache").get(null);
            if (!(cache instanceof Map)) return false;
            Object bm = ((Map<?, ?>) cache).get(url);
            if (!(bm instanceof android.graphics.Bitmap)) return false;
            Runnable r = (Runnable) Class.forName(P + "ClaudeChannelBar$Set").getConstructor(android.widget.ImageView.class, android.graphics.Bitmap.class).newInstance(iv, bm);
            r.run();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public static void tint(View circle, android.graphics.Bitmap logo, int edge) {
        try {
            if (!(circle.getParent() instanceof ViewGroup)) return;
            ViewGroup p = (ViewGroup) circle.getParent();
            if (p.getChildCount() < 2) return;
            View pill = p.getChildAt(1);
            if (!(pill instanceof TextView)) return;
            int c = dominant(logo);
            if (c == 0) {
                c = 0xff000000 | (edge & 0xffffff);
                double l0 = 0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255);
                if (l0 > 225) c = 0xff8e8e96;       // white / near-white logo: neutral grey pill
            }
            pill.setBackground(new ClaudeGloss(c, false, -1));
            double lum = 0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255);
            TextView t = (TextView) pill;
            boolean lightBg = lum > 165;
            t.setTextColor(lightBg ? 0xff15171e : 0xffffffff);
            t.setShadowLayer(lightBg ? 0f : 4f, 0f, 1f, 0xaa000000);
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        } catch (Throwable ignore) {
        }
    }

    // ------------------------------------------------------ logo download with disk cache
    private static String md5(String s) {
        try {
            byte[] h = MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static byte[] readAll(java.io.File f) throws java.io.IOException {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        } finally {
            in.close();
        }
        return bo.toByteArray();
    }

    private static android.graphics.Bitmap decode(byte[] data) {
        if (data == null || data.length == 0) return null;
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int m = Math.max(o.outWidth, o.outHeight), sample = 1;
            // channel logos are shown ~200-300px: 640px ARGB logos (1.6MB each) x hundreds of channels ran the TV out of memory
            while (m / sample > 256) sample *= 2;
            o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = sample;
            return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (OutOfMemoryError oom) {
            return null;
        }
    }

    /** Warm the logo disk cache as soon as Jio's channel list arrives, so the bar fills instantly. */
    public static void prefetch(final Activity a) {
        new Thread(new Runnable() {
            @Override public void run() {
                warmSaved();
                try {
                    Object map = null;
                    for (int i = 0; i < 40 && map == null; i++) {
                        Object u5 = null;
                        try { u5 = getU5(); } catch (Throwable ignore) {}
                        if (u5 != null) {
                            Object m = u5.getClass().getMethod("i1").invoke(u5);
                            if (m instanceof Map && !((Map<?, ?>) m).isEmpty()) { map = m; break; }
                        }
                        Thread.sleep(250);
                    }
                    if (map == null) return;
                    Class<?> bar = Class.forName(P + "ClaudeChannelBar");
                    Method pick = null;
                    java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                        @Override public Thread newThread(Runnable r) {
                            Thread t = new Thread(r, "stv-logo-warm");
                            t.setPriority(Thread.MIN_PRIORITY);
                            return t;
                        }
                    });

                    // make sure the bar's in-memory logo cache exists so the first screens appear instantly
                    try {
                        java.lang.reflect.Field cf = bar.getField("cache");
                        if (cf.get(null) == null) {
                            cf.set(null, new java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>());
                            bar.getField("pool").set(null, java.util.concurrent.Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
                                @Override public Thread newThread(Runnable r) {
                                    Thread t = new Thread(r, "stv-bar-pool");
                                    t.setPriority(Thread.MIN_PRIORITY);
                                    return t;
                                }
                            }));
                        }
                    } catch (Throwable ignore) {
                    }
                    final Method trimM = bar.getMethod("trim", android.graphics.Bitmap.class);
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> memCache = (Map<String, Object>) bar.getField("cache").get(null);
                    @SuppressWarnings("unchecked")
                    Map<String, Object> chMap = (Map<String, Object>) map;
                    java.util.List<String> ordered = sortedKeys(getU5(), chMap);
                    int centerIdx = 0;
                    String curCid = curCidSafe();
                    if (curCid != null) {
                        int ci = ordered.indexOf(curCid);
                        if (ci >= 0) centerIdx = ci;
                    }
                    // Prioritize +/-24 channels around current channel into memory + disk first, then disk-warm the rest
                    final java.util.List<Object> prior = new java.util.ArrayList<Object>(ordered.size());
                    final java.util.HashSet<String> seenKeys = new java.util.HashSet<String>(ordered.size());
                    for (int d = 0; d < ordered.size() && seenKeys.size() < 48; d++) {
                        int[] cand = (d == 0) ? new int[]{centerIdx} : new int[]{centerIdx + d, centerIdx - d};
                        for (int kIdx : cand) {
                            int wrapped = ((kIdx % ordered.size()) + ordered.size()) % ordered.size();
                            String kk = ordered.get(wrapped);
                            if (seenKeys.add(kk)) {
                                Object chObj = chMap.get(kk);
                                if (chObj != null) prior.add(chObj);
                            }
                        }
                    }
                    for (String kk : ordered) {
                        if (seenKeys.add(kk)) {
                            Object chObj = chMap.get(kk);
                            if (chObj != null) prior.add(chObj);
                        }
                    }
                    int order = 0;
                    for (final Object ch : prior) {
                        final int myOrder = order++;
                        if (pick == null) {
                            for (Method mm : bar.getMethods()) {
                                if (mm.getName().equals("pick") && mm.getParameterTypes().length == 1) pick = mm;
                            }
                            if (pick == null) return;
                        }
                        final Method pk = pick;
                        pool.execute(new Runnable() {
                            @Override public void run() {
                                try {
                                    Object url = pk.invoke(null, ch);
                                    if (url instanceof String && ((String) url).startsWith("http")) {
                                        if (myOrder < 48 && memCache != null && !memCache.containsKey(url)) {
                                            android.graphics.Bitmap bm = fetch((String) url);
                                            if (bm != null) {
                                                Object tr = trimM.invoke(null, bm);
                                                if (tr instanceof android.graphics.Bitmap) {
                                                    dominant((android.graphics.Bitmap) tr);
                                                    memCache.put((String) url, tr);
                                                }
                                            }
                                        } else {
                                            warmDisk((String) url);   // disk only, no decode
                                        }
                                    }
                                } catch (Throwable ignore) {
                                }
                            }
                        });
                    }
                    pool.shutdown();
                } catch (Throwable ignore) {
                }
            }
        }, "stv-prefetch").start();
    }

    // ----------------------------------------------- automatic retry when a channel fails to start
    public static final java.util.List<java.lang.ref.WeakReference<Object>> PLAYERS = new java.util.ArrayList<java.lang.ref.WeakReference<Object>>();

    public static void track(Object player) {
        if (player == null) return;
        synchronized (PLAYERS) {
            for (int i = PLAYERS.size() - 1; i >= 0; i--) {
                Object p = PLAYERS.get(i).get();
                if (p == null) PLAYERS.remove(i);
                else if (p == player) return;
            }
            PLAYERS.add(new java.lang.ref.WeakReference<Object>(player));
        }
        try {
            if (ClaudeHome.showing() || ClaudeMode.cur != 0 || ClaudeYt.showing()) {
                Class<?> pc = Class.forName("androidx.media3.common.Player");
                pc.getMethod("setPlayWhenReady", boolean.class).invoke(player, false);
                pc.getMethod("stop").invoke(player);
                android.util.Log.i("STVMODE", "Instantly silenced newly created player in track()");
            }
        } catch (Throwable ignore) {}
    }

    private static void pauseTrackedPlayers() {
        try { ClaudeMode.pauseAllTv(); } catch (Throwable ignore) {}
        synchronized (PLAYERS) {
            for (int i = PLAYERS.size() - 1; i >= 0; i--) {
                Object p = PLAYERS.get(i).get();
                if (p == null) { PLAYERS.remove(i); continue; }
                try {
                    Class<?> pc = Class.forName("androidx.media3.common.Player");
                    pc.getMethod("setPlayWhenReady", boolean.class).invoke(p, false);
                    pc.getMethod("pause").invoke(p);
                } catch (Throwable ignore) {}
            }
        }
    }

    public static void logErr(Object ex) {
        try {
            String code = String.valueOf(ex.getClass().getMethod("getErrorCodeName").invoke(ex));
            Throwable cz = ((Throwable) ex).getCause();
            String dets = "";
            for (Throwable c = cz; c != null && dets.length() < 600; c = c.getCause()) dets += " <- " + c;
            android.util.Log.d("STVERR", "M6 error " + code + " msg=" + ((Throwable) ex).getMessage() + dets);
        } catch (Throwable ignore) {
        }
    }

    private static int replayTries;
    private static Object replayFor;
    private static android.os.Handler replayH;
    private static long lastErrToastMs;

    private static android.widget.Toast activeHintToast;

    private static void showPlaybackHint(final String msg) {
        showPlaybackHint(msg, true);
    }

    private static void showPlaybackHint(final String msg, final boolean throttle) {
        long now = android.os.SystemClock.uptimeMillis();
        if (ctx == null || msg == null || (throttle && now - lastErrToastMs < 8000)) return;
        if (throttle) lastErrToastMs = now;
        if (replayH == null) replayH = new android.os.Handler(android.os.Looper.getMainLooper());
        replayH.post(new Runnable() {
            @Override public void run() {
                try {
                    if (!throttle && activeHintToast != null) {
                        activeHintToast.cancel();
                    }
                    activeHintToast = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT);
                    activeHintToast.show();
                } catch (Throwable ignore) {}
            }
        });
    }

    private static int extractHttpCode(Throwable e) {
        Throwable c = e;
        for (int n = 0; c != null && n < 6; n++, c = c.getCause()) {
            try {
                Object rc = c.getClass().getField("responseCode").get(c);
                if (rc instanceof Integer) return (Integer) rc;
            } catch (Throwable ignore) {}
        }
        return -1;
    }

    /** Jio's CDN sometimes answers 404/timeouts for a moment; re-select the same channel a few times before giving up. */
    private static void replay(Throwable e) {
        try {
            if (ClaudeMode.cur != 0 || lastItem == null) return;
            int httpCode = extractHttpCode(e);
            if (httpCode == 403 || httpCode == 451 || httpCode == 474) {
                showPlaybackHint("JioTV stream blocked (HTTP " + httpCode + ") — Jio network/SIM or valid session required.");
                return;
            }
            if (httpCode == 401) {
                if (syncJioPlatformAndSubs(null, true)) {
                    showPlaybackHint("Refreshing JioTV session (HTTP 401)...");
                } else {
                    showPlaybackHint("JioTV session expired (HTTP 401) — please log in again.");
                }
                return;
            }
            for (Throwable cz = e; cz != null; cz = cz.getCause()) {
                if (cz instanceof java.net.UnknownHostException) {
                    showPlaybackHint("Cannot reach JioTV server — check Wi-Fi / Jio network.");
                    return;
                }
            }
            String code = String.valueOf(e.getClass().getMethod("getErrorCodeName").invoke(e));
            if (code.contains("DECOD") || code.contains("CODEC")) {
                if (ClaudeHwCheck.isMtk() && replayTries >= 1) {
                    ClaudeHwCheck.switchSoftwareOnCodecError();
                }
            } else if (!(code.contains("IO_") || code.contains("NETWORK") || code.contains("TIMEOUT"))) {
                return;
            }
            if (replayFor != lastItem) {
                replayFor = lastItem;
                replayTries = 0;
            }
            if (replayTries >= 4) {
                showPlaybackHint("JioTV stream unavailable (" + code + ") — switch channel or check network.");
                return;
            }
            // Instant fast failover: retry in 150ms-1s instead of 28s (3s, 5s, 8s, 12s)
            long[] wait = {150, 300, 600, 1000};
            final Object want = lastItem;
            if (replayH == null) replayH = new android.os.Handler(android.os.Looper.getMainLooper());
            replayH.postDelayed(new Runnable() {
                @Override public void run() {
                    if (ClaudeMode.cur == 0 && !ClaudeHome.showing() && want == lastItem) resumeTv();
                }
            }, wait[replayTries++]);
        } catch (Throwable ignore) {
        }
    }

    /** Logs the real cause of a playback error (called from the Jio error mapper). */
    public static void err(Throwable e) {
        try {
            StringBuilder sb = new StringBuilder();
            Throwable c = e;
            int n = 0;
            while (c != null && n++ < 5) {
                sb.append(c.getClass().getName()).append(":").append(c.getMessage());
                try {
                    Object rc = c.getClass().getField("responseCode").get(c);
                    sb.append("[http ").append(rc).append("]");
                    Object u = c.getClass().getField("dataSpec").get(c);
                    sb.append("[").append(String.valueOf(u).replaceAll("[?].*", "")).append("]");
                } catch (Throwable ignore) {
                }
                sb.append(" <- ");
                c = c.getCause();
            }
            android.util.Log.d("STVERR", sb.toString());
            replay(e);
        } catch (Throwable ignore) {
        }
    }

public static void attach(final Object player) {
        track(player);
        try {
            final Class<?> pl = Class.forName("androidx.media3.common.Player");
            final Class<?> li = Class.forName("androidx.media3.common.Player$Listener");
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            final int[] tries = {0};

            // Fast tune: cap video size to 1080p so Jio never stalls requesting 4K segments on tablet,
            // and enable smooth adaptive switching without decoder re-init stutters.
            try {
                Object params = pl.getMethod("getTrackSelectionParameters").invoke(player);
                Object bld = params.getClass().getMethod("buildUpon").invoke(params);
                bld.getClass().getMethod("setMaxVideoSize", int.class, int.class).invoke(bld, 1920, 1080);
                try {
                    bld.getClass().getMethod("setPrioritizeTimeOverSizeThresholds", boolean.class).invoke(bld, true);
                } catch (Throwable ignorePri) {}
                try {
                    bld.getClass().getMethod("setAllowVideoNonSeamlessAdaptiveness", boolean.class).invoke(bld, true);
                    bld.getClass().getMethod("setAllowVideoMixedMimeTypeAdaptiveness", boolean.class).invoke(bld, true);
                    bld.getClass().getMethod("setAllowAudioMixedMimeTypeAdaptiveness", boolean.class).invoke(bld, true);
                } catch (Throwable ignoreAdapt) {}
                Object np = bld.getClass().getMethod("build").invoke(bld);
                pl.getMethod("setTrackSelectionParameters", Class.forName("androidx.media3.common.TrackSelectionParameters")).invoke(player, np);
            } catch (Throwable ignoreParams) {
            }
            try {
                // Keep Wi-Fi awake (C.WAKE_MODE_NETWORK = 2) during live TV playback
                player.getClass().getMethod("setWakeMode", int.class).invoke(player, 2);
            } catch (Throwable ignoreWake) {}

            final Runnable[] bufWatch = new Runnable[1];
            bufWatch[0] = new Runnable() {
                @Override public void run() {
                    if (ClaudeMode.cur != 0 || ClaudeHome.showing() || ClaudeYt.showing()) return;
                    try {
                        int st = (Integer) pl.getMethod("getPlaybackState").invoke(player);
                        boolean pwr = Boolean.TRUE.equals(pl.getMethod("getPlayWhenReady").invoke(player));
                        if (st == 2 && pwr) {
                            android.util.Log.d("STVJIO", "Buffering watchdog: snapping to live edge");
                            try { pl.getMethod("seekToDefaultPosition").invoke(player); } catch (Throwable ignoreS) {}
                            pl.getMethod("prepare").invoke(player);
                            pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, true);
                        }
                    } catch (Throwable ignore) {}
                }
            };

            Object proxy = java.lang.reflect.Proxy.newProxyInstance(li.getClassLoader(), new Class<?>[] {li}, new java.lang.reflect.InvocationHandler() {
                @Override public Object invoke(Object o, Method m, Object[] args) {
                    try {
                        String n = m.getName();
                        if (ClaudeHome.showing() || ClaudeMode.cur != 0 || ClaudeYt.showing()) {
                            if (n.equals("onIsPlayingChanged") || n.equals("onPlayWhenReadyChanged") || n.equals("onPlaybackStateChanged") || n.equals("onMediaItemTransition")) {
                                try {
                                    pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, false);
                                    pl.getMethod("stop").invoke(player);
                                } catch (Throwable ignoreSil) {}
                            }
                        }
                        if (n.equals("onPlaybackStateChanged") && args != null && args[0] instanceof Integer) {
                            int st = (Integer) args[0];
                            h.removeCallbacks(bufWatch[0]);
                            if (st == 3) {
                                tries[0] = 0;
                                replayTries = 0;
                            } else if (st == 2 && ClaudeMode.cur == 0 && !ClaudeHome.showing() && !ClaudeYt.showing()) {
                                h.postDelayed(bufWatch[0], 6500L);
                            }
                        } else if (n.equals("onPlayerError") && ClaudeMode.cur == 0 && !ClaudeHome.showing() && !ClaudeYt.showing()) {
                            h.removeCallbacks(bufWatch[0]);
                            Throwable exObj = (args != null && args.length > 0 && args[0] instanceof Throwable) ? (Throwable) args[0] : null;
                            int httpCode = exObj != null ? extractHttpCode(exObj) : -1;
                            String code = "";
                            try {
                                code = exObj != null ? String.valueOf(exObj.getClass().getMethod("getErrorCodeName").invoke(exObj)) : "";
                                Throwable cz = exObj != null ? exObj.getCause() : null;
                                android.util.Log.d("STVERR", "player error " + code + " http=" + httpCode + " cause=" + cz + " cause2=" + (cz == null ? null : cz.getCause()));
                            } catch (Throwable ignore2) {}
                            if (httpCode == 403 || httpCode == 451 || httpCode == 474) {
                                showPlaybackHint("JioTV stream blocked (HTTP " + httpCode + ") — Jio network/SIM or valid session required.");
                            } else if (httpCode == 401) {
                                if (tries[0] == 0) {
                                    tries[0]++;
                                    syncJioPlatformAndSubs(null, true);
                                    h.postDelayed(new Runnable() {
                                        @Override public void run() {
                                            if (ClaudeMode.cur != 0 || ClaudeHome.showing()) return;
                                            resumeTv();
                                        }
                                    }, 1200L);
                                } else {
                                    showPlaybackHint("JioTV session expired (HTTP 401) — please log in again.");
                                }
                            } else if ((code.contains("DECOD") || code.contains("CODEC")) && ClaudeHwCheck.isMtk()) {
                                ClaudeHwCheck.switchSoftwareOnCodecError();
                                if (tries[0] < 2) {
                                    tries[0]++;
                                    h.postDelayed(new Runnable() {
                                        @Override public void run() {
                                            if (ClaudeMode.cur != 0 || ClaudeHome.showing()) return;
                                            try {
                                                pl.getMethod("prepare").invoke(player);
                                                pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, true);
                                            } catch (Throwable ignore) {}
                                        }
                                    }, 250L);
                                } else {
                                    showPlaybackHint("Decoder issue (" + code + ") — switching to software mode.");
                                }
                            } else if (tries[0] < 4) {
                                tries[0]++;
                                h.postDelayed(new Runnable() {
                                    @Override public void run() {
                                        if (ClaudeMode.cur != 0 || ClaudeHome.showing()) return;
                                        try {
                                            // Snap to live edge to eliminate BehindLiveWindowException instantly in 0.1s!
                                            try {
                                                pl.getMethod("seekToDefaultPosition").invoke(player);
                                            } catch (Throwable ignoreSeek) {}
                                            pl.getMethod("prepare").invoke(player);
                                            pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, true);
                                        } catch (Throwable ignore) {}
                                    }
                                }, 100L); // Instant 100ms recovery instead of waiting 1.2s - 3.6s!
                            } else {
                                showPlaybackHint("JioTV playback failed (" + (code.isEmpty() ? "error" : code) + ") — switch channel or check network.");
                            }
                        }
                    } catch (Throwable ignore) {
                    }
                    Class<?> r = m.getReturnType();
                    if (r == boolean.class) return Boolean.FALSE;
                    if (r == int.class) return 0;
                    return null;
                }
            });
            pl.getMethod("addListener", li).invoke(player, proxy);
            if (ClaudeHome.showing() || ClaudeMode.cur != 0 || ClaudeYt.showing()) {
                try {
                    pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, false);
                    pl.getMethod("stop").invoke(player);
                } catch (Throwable ignoreStop) {}
            }
        } catch (Throwable ignore) {
        }
    }

    /** Saves the already downsized logo (<=256 px) instead of the original 640 px file: the bar reads 10x less while scrolling. */
    private static void saveSmall(android.graphics.Bitmap bm, java.io.File f) {
        if (bm == null || f == null) return;
        try {
            java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
            bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fo);
            fo.close();
            tmp.renameTo(f);
        } catch (Throwable ignore) {
        }
    }

    /**
     * owner, 2026-11-20: Jio opened black / froze and the channel bar stuttered on the 2 GB TV. At every start prefetch read
     * and decoded EVERY channel logo from disk and threw the picture away (18-70 MB of garbage, 1-3 s main-thread pauses).
     * Now only missing logos are downloaded, saved small, and nothing already on disk is touched.
     */
    private static void warmDisk(String url) {
        try {
            java.io.File dir = ctx == null ? null : new java.io.File(ctx.getCacheDir(), "logos");
            if (dir == null) return;
            dir.mkdirs();
            java.io.File f = new java.io.File(dir, md5(url));
            if (f.exists() && f.length() > 0) return;
            fetch(url);
        } catch (Throwable ignore) {
        }
    }

    public static android.graphics.Bitmap fetch(String url) {
        try {
            java.io.File dir = ctx == null ? null : new java.io.File(ctx.getCacheDir(), "logos");
            java.io.File f = null;
            if (dir != null) {
                dir.mkdirs();
                f = new java.io.File(dir, md5(url));
                if (f.exists() && f.length() > 0) {
                    android.graphics.Bitmap bm = decode(readAll(f));
                    if (bm != null) {
                        if (f.length() > 48 * 1024) saveSmall(bm, f);      // one-time shrink of old big cached logos
                        return bm;
                    }
                }
            }
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36");
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try {
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) return null;
                java.io.InputStream in = c.getInputStream();
                try {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                } finally {
                    in.close();
                }
            } finally {
                c.disconnect();
            }
            byte[] data = bo.toByteArray();
            android.graphics.Bitmap bm = decode(data);
            if (bm != null && f != null) saveSmall(bm, f);
            return bm;
        } catch (Throwable e) {
            return null;
        }
    }

    // ------------------------------------------------------------- tamper guard
    /** Start the channel that was playing before radio / music took over, or fallback to saved/first channel. */
    public static boolean resumeTv() {
        try {
            Object u5 = getU5();
            if (u5 == null) return false;
            if (lastItem != null) {
                for (Method m : u5.getClass().getMethods()) {
                    if (m.getName().equals("Y1") && m.getParameterTypes().length == 4) {
                        m.invoke(u5, lastItem, lastData, lastA, lastB);
                        return true;
                    }
                }
            }
            if (lastItem == null && ctx != null && !loggedOut()) {
                try {
                    String savedCid = ctx.getSharedPreferences("claude_x", Context.MODE_PRIVATE).getString("last_cid", null);
                    @SuppressWarnings("unchecked")
                    Map<String, Object> chMap = (Map<String, Object>) u5.getClass().getMethod("i1").invoke(u5);
                    if (chMap != null && !chMap.isEmpty()) {
                        String pick = (savedCid != null && chMap.containsKey(savedCid)) ? savedCid : null;
                        if (pick == null) {
                            java.util.List<String> keys = sortedKeys(u5, chMap);
                            if (!keys.isEmpty()) pick = keys.get(0);
                        }
                        if (pick != null) {
                            Object ch = chMap.get(pick);
                            Class<?> chCls = Class.forName(P + "models.Channel");
                            Object item = u5.getClass().getMethod("b0", String.class, chCls).invoke(null, pick, ch);
                            if (item != null) {
                                for (Method m : u5.getClass().getMethods()) {
                                    if (m.getName().equals("Y1") && m.getParameterTypes().length == 4) {
                                        m.invoke(u5, item, null, 0, 0);
                                        lastItem = item;
                                        return true;
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignoreFb) {}
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

/** Play with a safe 12s live offset cushion and 1.0x speed lock so live streams never micro-stutter on resampling. */
    public static void live(Object builder) {
        try {
            if (builder == null) return;
            Class<?> lb = Class.forName("androidx.media3.common.MediaItem$LiveConfiguration$Builder");
            Object b = lb.getConstructor().newInstance();
            lb.getMethod("setTargetOffsetMs", long.class).invoke(b, 12000L);
            try {
                lb.getMethod("setMinOffsetMs", long.class).invoke(b, 5000L);
                lb.getMethod("setMaxOffsetMs", long.class).invoke(b, 30000L);
            } catch (Throwable ignoreBounds) {}
            lb.getMethod("setMinPlaybackSpeed", float.class).invoke(b, 1.0f);
            lb.getMethod("setMaxPlaybackSpeed", float.class).invoke(b, 1.0f);
            Object conf = lb.getMethod("build").invoke(b);
            builder.getClass().getMethod("setLiveConfiguration", Class.forName("androidx.media3.common.MediaItem$LiveConfiguration")).invoke(builder, conf);
        } catch (Throwable ignore) {
        }
    }

    private static boolean hostile(Activity a) {
        return ClaudeSecurity.isDebugged(a) || ClaudeSecurity.hasMaliciousInspector();
    }

    // ---------------------------------------------------------------- login screen touch handling
    // The TV-style login / OTP screens do not take touch. While one is on screen we swallow the raw touch
    // and perform the action ourselves: digits -> key events, buttons / icons -> accessibility click.
    // We NEVER move focus with fake D-pad presses any more (that is what typed stray digits and opened the Terms page).
    private static boolean consuming;
    private static long loginSeen;
    private static float touchStartX;
    private static float touchStartY;
    private static long touchStartTime;
    private static boolean touchMoved;
    private static boolean chSwipeArmed;

    public static boolean isNativeLoginOpen() {
        try {
            Class<?> r9Class = Class.forName("J1.R9");
            Object u5 = null;
            try {
                u5 = r9Class.getField("a").get(null);
            } catch (Throwable t) {
                u5 = r9Class.getField("f2680a").get(null);
            }
            if (u5 != null) {
                Field fo1 = u5.getClass().getField("o1");
                Object w0 = fo1.get(u5);
                if (w0 != null) {
                    Method gv = w0.getClass().getMethod("getValue");
                    Object val = gv.invoke(w0);
                    return Boolean.TRUE.equals(val);
                }
            }
        } catch (Throwable ignore) {}
        return false;
    }

    static void dismissNativeLoginSheetOnly() {
        try {
            Object u5 = getU5();
            if (u5 != null) {
                try { u5.getClass().getMethod("i3").invoke(u5); } catch (Throwable ignore) {}
                Field fo1 = u5.getClass().getField("o1");
                Object w0 = fo1.get(u5);
                if (w0 != null) {
                    try {
                        w0.getClass().getMethod("j", Object.class).invoke(w0, Boolean.FALSE);
                    } catch (Throwable t1) {
                        try {
                            w0.getClass().getMethod("setValue", Object.class).invoke(w0, Boolean.FALSE);
                        } catch (Throwable t2) {
                            w0.getClass().getMethod("k", Object.class, Object.class).invoke(w0, null, Boolean.FALSE);
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
    }

    public static void openKeypadLogin(final Activity a) {
        if (actDead(a)) return;
        cancelPromptLogin();
        if (ClaudeJioPad.shouldUseOverlay(a)) {
            syncLoginSecureFlag(a, false);
            ClaudeJioPad.openExplicit(a);
        } else if (openNativeLogin()) {
            syncLoginSecureFlag(a, true);
            ClaudeJioPad.sync(a);
        } else {
            showJioLogin(a);
        }
    }

    /** Login from the menu: uses ClaudeJioPad keypad Dialog cleanly on phones/tablets without Jio Compose sheet overlap. */
    public static void showJioTvLogin(final Activity a) {
        if (ClaudeJioPad.shouldUseOverlay(a)) {
            openKeypadLogin(a);
            return;
        }
        if (openNativeLogin()) {
            syncLoginSecureFlag(a, true);
            ClaudeJioPad.sync(a);
        } else {
            showJioLogin(a);
        }
    }

    /** Opens Jio's native login screen (the flag that closeNativeLogin clears). */
    /**
     * TABLET: a key for Jio's login pad, sent inside the app straight to Jio's Compose view (the TV uses S.TV+'s accessibility
     * service for this, which is off on the tablet, so the digits never arrived). Not through the Activity, so our own key
     * handlers never see it again (no re-entry loop).
     */
    public static void tkey(final Activity a, final int code) {
        // owner's phone: keys built in-app were ignored by Jio's pad, but a real system key typed fine. Inject a real key into
        // our own window (allowed for the same app), one after another so pad() sequences keep their order.
        // Sent inside the touch handler Jio ignored the key; posted to the next UI turn (after the touch is finished) it types.
        // Posts run in order, so pad() sequences keep their order.
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() { tkeyOld(a, code); }
        });
    }

    private static void tkeyOld(Activity a, int code) {
        try {
            View decor = a.getWindow().getDecorView();
            View target = findComposeView(decor);
            if (target == null) target = decor.findFocus();
            if (target == null) target = decor;
            long t = android.os.SystemClock.uptimeMillis();
            if (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER) {
                // arrows / OK: straight to Jio's window, past S.TV+'s own remote-key handling in the activity (it ate some steps)
                KeyEvent d1 = new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_DPAD);
                KeyEvent u1 = new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_DPAD);
                boolean ok = a.getWindow().superDispatchKeyEvent(d1);
                ok |= a.getWindow().superDispatchKeyEvent(u1);
                android.util.Log.d("STVLOGIN", "tkey " + code + " -> window " + ok);
                return;
            }
            // r15: a key handed straight to AndroidComposeView never reached Jio's number field (Jio reads the digit on the
            // Activity key path), so every tap on the pad was swallowed. Same route as a real remote key / MainActivity.sendKeyEventCustom.
            KeyEvent dn = new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD);
            KeyEvent up = new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD);
            if (a.dispatchKeyEvent(dn) | a.dispatchKeyEvent(up)) {
                android.util.Log.d("STVLOGIN", "tkey " + code + " -> activity");
                return;
            }
            // D-pad / OK: the activity already moved Jio's focus even when it reports false; sending it again moved two steps
            if (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER) {
                android.util.Log.d("STVLOGIN", "tkey " + code + " -> activity only");
                return;
            }
            target.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
            target.dispatchKeyEvent(new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0));
            android.util.Log.d("STVLOGIN", "tkey " + code + " -> " + target.getClass().getSimpleName());
        } catch (Throwable e) {
            android.util.Log.d("STVLOGIN", "tkey failed " + e);
        }
    }

    public static boolean openNativeLogin() {
        try {
            Class<?> r9Class = Class.forName("J1.R9");
            Object u5 = null;
            try { u5 = r9Class.getField("a").get(null); } catch (Throwable t) { u5 = r9Class.getField("f2680a").get(null); }
            if (u5 == null) return false;
            Object w0 = u5.getClass().getField("o1").get(u5);
            if (w0 == null) return false;
            try { w0.getClass().getMethod("j", Object.class).invoke(w0, Boolean.TRUE); }
            catch (Throwable t1) {
                try { w0.getClass().getMethod("setValue", Object.class).invoke(w0, Boolean.TRUE); }
                catch (Throwable t2) { w0.getClass().getMethod("k", Object.class, Object.class).invoke(w0, null, Boolean.TRUE); }
            }
            android.util.Log.d("STVLOGIN", "native login opened");
            typed = 0;
            otpTyped = 0;
            idCache = null;
            return true;
        } catch (Throwable e) {
            android.util.Log.d("STVLOGIN", "native login failed " + e);
            return false;
        }
    }

    private static boolean loginPrompted;
    private static Runnable promptRun;

    static void cancelPromptLogin() {
        try {
            if (promptRun != null) JIO_H.removeCallbacks(promptRun);
        } catch (Throwable ignore) {}
        promptRun = null;
    }

    /** Like the real Jio app: when Jio is not logged in and the user is in JioTV mode, its login screen opens cleanly (never hijacks Home or other modes). */
    public static void promptLoginIfNeeded(final Activity a, final long delay, final boolean again) {
        if (loginPrompted && !again) return;
        cancelPromptLogin();
        promptRun = new Runnable() { @Override public void run() {
            try {
                if (actDead(a) || !loggedOut()) return;
                if (ClaudeMode.cur != 0 || ClaudeHome.showing()) return;
                promptRun = new Runnable() { @Override public void run() {
                    try {
                        if (actDead(a) || !loggedOut()) return;
                        if (ClaudeMode.cur != 0 || ClaudeHome.showing()) return;
                        if (ClaudeForm.showing() || ClaudeSet.showing() || ClaudeYt.showing()) return;
                        loginPrompted = true;
                        android.util.Log.d("STVLOGIN", "not logged in: opening Jio login");
                        ClaudeJioPad.resetBuffers();
                        showJioTvLogin(a);
                    } catch (Throwable ignore) {}
                }};
                JIO_H.postDelayed(promptRun, 2000L);
            } catch (Throwable ignore) {}
        }};
        JIO_H.postDelayed(promptRun, delay);
    }

    public static void closeNativeLogin() {
        closeNativeLogin(null);
    }

    public static void closeNativeLogin(Activity a) {
        cancelPromptLogin();
        ClaudeJioPad.hide();
        try {
            Object u5 = getU5();
            if (u5 != null) {
                try { u5.getClass().getMethod("i3").invoke(u5); } catch (Throwable ignore) {}
                Field fo1 = u5.getClass().getField("o1");
                Object w0 = fo1.get(u5);
                if (w0 != null) {
                    try {
                        Method m = w0.getClass().getMethod("j", Object.class);
                        m.invoke(w0, Boolean.FALSE);
                    } catch (Throwable t1) {
                        try {
                            Method m = w0.getClass().getMethod("setValue", Object.class);
                            m.invoke(w0, Boolean.FALSE);
                        } catch (Throwable t2) {
                            Method m = w0.getClass().getMethod("k", Object.class, Object.class);
                            m.invoke(w0, null, Boolean.FALSE);
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
        syncLoginSecureFlag(a != null ? a : loginSecAct.get(), false);
    }

    /** JioTV's own sign-in state (tokens / U5 flows), or a channel has played in this session. */
    static boolean jioSignedIn() {
        if (ctx == null) {
            try { ctx = ((android.app.Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null)); } catch (Throwable ignore) {}
        }
        return !loggedOut() || playerState() == 3;
    }

    /** One-shot: the next Back goes to JioTV's own flow (minimise player to the JioTV+ tabs home) instead of our wheel. */
    private static boolean nativeBackOnce;

    public static boolean takeNativeBack() {
        boolean b = nativeBackOnce;
        nativeBackOnce = false;
        return b;
    }

    /** Diagnostic: androidx back dispatcher callbacks of the activity (class + enabled). */
    static String backDiag(Activity a) {
        StringBuilder sb = new StringBuilder();
        try {
            java.util.List<Object> cands = new java.util.ArrayList<Object>();
            for (Class<?> c = a.getClass(); c != null && c != Activity.class; c = c.getSuperclass()) {
                for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                    if (m.getParameterTypes().length != 0 || java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                    String rn = m.getReturnType().getName();
                    if (!rn.startsWith("androidx.activity")) continue;
                    try { m.setAccessible(true); Object o = m.invoke(a); if (o != null && !cands.contains(o)) { cands.add(o); sb.append("m:").append(c.getSimpleName()).append('.').append(m.getName()).append("->").append(o.getClass().getName()).append(' '); } } catch (Throwable ignore) {}
                }
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    Object o = f.get(a);
                    if (o == null) continue;
                    try { Object lv = o.getClass().getMethod("getValue").invoke(o); if (lv != null && lv.getClass().getName().startsWith("androidx.activity") && !cands.contains(lv)) cands.add(lv); } catch (Throwable ignore) {}
                    if (o.getClass().getName().startsWith("androidx.activity") && !cands.contains(o)) cands.add(o);
                }
            }
            {
                for (Object o : cands) {
                    String cn = o.getClass().getName();
                    for (java.lang.reflect.Field g : o.getClass().getDeclaredFields()) {
                        if (java.lang.reflect.Modifier.isStatic(g.getModifiers())) continue;
                        g.setAccessible(true);
                        Object v = g.get(o);
                        if (v instanceof java.util.Collection) {
                            sb.append('(').append(cn).append(").").append(g.getName()).append('#').append(((java.util.Collection<?>) v).size()).append('[');
                            for (Object it : (java.util.Collection<?>) v) {
                                sb.append(it.getClass().getName());
                                for (Class<?> b = it.getClass(); b != null && b != Object.class; b = b.getSuperclass())
                                    for (java.lang.reflect.Field bf : b.getDeclaredFields())
                                        if (bf.getType() == boolean.class && !java.lang.reflect.Modifier.isStatic(bf.getModifiers())) { bf.setAccessible(true); sb.append(bf.getBoolean(it) ? "+" : "-"); }
                                sb.append(' ');
                            }
                            sb.append("] ");
                        }
                    }
                }
            }
        } catch (Throwable t) { sb.append("err ").append(t); }
        return sb.toString();
    }

    /** Menu "JioTV+ Home (For You / Digital TV)": runs JioTV's own Back once (ClaudeHome.backPressed lets it through). */
    static int homeCbIdx = 0;

    /**
     * JioTV's "Live TV" layout (what Antigravity got on 2026-11-28 by calling U5.A3(true) in syncJioPlatformAndSubs):
     * top tabs For You / Digital TV / Catchup ..., the Digital TV screen with guide, categories and HD / 4K / Regional
     * filters. Switches the live flag (y2.e.a) at runtime, then minimises the player to that home.
     */
    /** User's chosen JioTV layout (true = Live TV / Digital TV guide with categories). -1 = not loaded yet. */
    private static int wantLiveTv = -1;

    /**
     * owner 2026-11-28 "the guide is intermittent": JioTV itself flips y2.e.a back every few seconds (config refresh,
     * U5.z2), which switches the layout and closes the Live TV guide. Re-assert the user's choice on every loop tick.
     */
    static void enforceJioLayout(Activity a) {
        try {
            if (wantLiveTv < 0) wantLiveTv = a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getBoolean("jio_live_tv", false) ? 1 : 0;   // default to modern JioTV+ mode (y2.e.a=false) so EPG & subscription flows work across installs
            java.lang.reflect.Field f = Class.forName("y2.e").getField("a");
            boolean want = wantLiveTv == 1;
            if (f.getBoolean(null) != want) {
                Object u5 = getU5();
                u5.getClass().getMethod("A3", boolean.class).invoke(u5, want);
                f.setBoolean(null, want);
                android.util.Log.d("STVGUIDE", "layout re-asserted liveTv=" + want);
            }
        } catch (Throwable ignore) {}
    }

    public static void openJioDigitalTv(final Activity a, final boolean liveTv) {
        if (actDead(a)) return;
        wantLiveTv = liveTv ? 1 : 0;
        try { a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit().putBoolean("jio_live_tv", liveTv).apply(); } catch (Throwable ignore) {}
        android.util.Log.d("STVGUIDE", "open via=" + (liveTv ? "digitaltv-row" : "jiotvplus-home-row"));
        try {
            Object u5 = getU5();
            homeHoldCid = (String) u5.getClass().getMethod("p3").invoke(u5);
            u5.getClass().getMethod("A3", boolean.class).invoke(u5, liveTv);
            Class.forName("y2.e").getField("a").setBoolean(null, liveTv);
            android.util.Log.d("STVJIOUI", "live TV layout " + liveTv);
        } catch (Throwable t) {
            android.util.Log.d("STVJIOUI", "live TV layout err " + t);
        }
        JIO_H.postDelayed(new Runnable() { @Override public void run() { openJioHome(a, !liveTv); } }, 400);
    }

    public static void openJioHome(final Activity a) { openJioHome(a, true); }

    /** While JioTV's own home / TV Guide shows, the channel under it must not be auto-skipped (that pulled the user back
     *  into the player). Cleared as soon as another channel is tuned. */
    static String homeHoldCid;

    static boolean homeHold() {
        if (homeHoldCid == null) return false;
        String cid = null;
        try { Object u5 = getU5(); cid = (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable ignore) {}
        if (cid != null && !cid.equals(homeHoldCid)) { homeHoldCid = null; return false; }
        return true;
    }

    public static void openJioHome(final Activity a, final boolean navKey) {
        if (actDead(a)) return;
        try { Object u5 = getU5(); homeHoldCid = (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable ignore) {}
        markGuide();
        hideQrSkipBanner();
        android.util.Log.d("STVJIOUI", "jio home: start; " + backDiag(a));
        boolean handled = false;
        // JioTV's outermost Compose back handler (first enabled androidx back callback; the dispatcher would only run the
        // last one, and smali MainActivity.onBackPressed sends Back to ClaudeHome first). It minimises the full-screen
        // player to the JioTV+ home (For You hero + rails).
        try {
            Object disp = a.getClass().getMethod("getOnBackPressedDispatcher").invoke(a);
            java.util.List<Object> cbs = null;
            for (java.lang.reflect.Field g : disp.getClass().getDeclaredFields()) {
                g.setAccessible(true);
                Object v = g.get(disp);
                if (v instanceof java.util.Collection && !((java.util.Collection<?>) v).isEmpty()) { cbs = new java.util.ArrayList<Object>((java.util.Collection<?>) v); break; }
            }
            int seen = 0;
            if (cbs != null) for (Object cb : cbs) {
                Class<?> base = cb.getClass().getSuperclass();
                java.lang.reflect.Field en = null;
                for (java.lang.reflect.Field bf : base.getDeclaredFields()) if (bf.getType() == boolean.class) { en = bf; break; }
                if (en == null) continue;
                en.setAccessible(true);
                if (!en.getBoolean(cb)) continue;
                if (seen++ != homeCbIdx) continue;
                java.lang.reflect.Method hm = null;
                for (java.lang.reflect.Method bm : base.getDeclaredMethods())
                    if (java.lang.reflect.Modifier.isAbstract(bm.getModifiers()) && bm.getParameterTypes().length == 0 && bm.getReturnType() == void.class) { hm = bm; break; }
                if (hm == null) { android.util.Log.d("STVJIOUI", "jio home: no handler method on " + base.getName()); break; }
                hm.setAccessible(true);
                hm.invoke(cb);
                handled = true;
                android.util.Log.d("STVJIOUI", "jio home: ran enabled callback #" + homeCbIdx + " " + cb.getClass().getName() + "." + hm.getName());
                break;
            }
        } catch (Throwable t) {
            android.util.Log.d("STVJIOUI", "jio home: callback err " + t);
        }
        if (!handled) {
            nativeBackOnce = true;
            try {
                a.onBackPressed();
            } catch (Throwable t) {
                android.util.Log.d("STVJIOUI", "jio home: native back err " + t);
            }
            nativeBackOnce = false;
        }
        android.util.Log.d("STVJIOUI", "jio home: native back done, finishing=" + a.isFinishing());
        // then open JioTV+'s own navigation (Home / Digital TV / Movies / Shows / Kids / Sports / Search): its home
        // screen opens it on D-pad UP
        JIO_H.postDelayed(new Runnable() {
            @Override public void run() {
                if (!navKey || actDead(a) || ClaudeMode.cur != 0 || ClaudeHome.showing() || ClaudeSet.showing()) return;
                long t = android.os.SystemClock.uptimeMillis();
                a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, 0));
                a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_UP, 0));
                android.util.Log.d("STVJIOUI", "jio home: nav menu key sent");
            }
        }, 1500);
    }

    private static boolean loggedOut() {
        try {
            if (ctx != null) {
                android.content.SharedPreferences jp = ctx.getSharedPreferences("jiotv_plus_prefs", Context.MODE_PRIVATE);
                String at = jp.getString("access_token", null);
                String sso = jp.getString("sso_token", null);
                if ((at != null && !at.trim().isEmpty()) || (sso != null && !sso.trim().isEmpty())) return false;
            }
            Object u5 = getU5();
            if (u5 == null) return false;
            try {
                java.lang.reflect.Field fi2 = u5.getClass().getDeclaredField("i2");
                fi2.setAccessible(true);
                Object flow2 = fi2.get(u5);
                if (flow2 != null) {
                    Object loggedIn = flow2.getClass().getMethod("getValue").invoke(flow2);
                    if (Boolean.FALSE.equals(loggedIn)) return true;
                    if (Boolean.TRUE.equals(loggedIn)) return false;
                }
            } catch (Throwable ignore) {}
            java.lang.reflect.Field f = u5.getClass().getDeclaredField("l2");
            f.setAccessible(true);
            Object flow = f.get(u5);
            Method gv = flow.getClass().getMethod("getValue");
            gv.setAccessible(true);
            Object v = gv.invoke(flow);
            return v == null || String.valueOf(v).trim().isEmpty();
        } catch (Throwable e) {
            android.util.Log.d("STVLOGIN", "loggedOut error " + e);
            return false;
        }
    }

    static boolean isLoggedOutSafe() {
        return loggedOut();
    }

    /** Public View traversal fallback when Base ClaudeAcc reflection returns null. */
    private static View findComposeView(View v) {
        if (v == null) return null;
        try {
            View acc = (View) Class.forName(P + "ClaudeAcc").getMethod("findCompose", View.class).invoke(null, v);
            if (acc != null) return acc;
        } catch (Throwable ignore) {}
        return findComposeViewWalk(v);
    }

    private static View findComposeViewWalk(View v) {
        if (v == null) return null;
        String cn = v.getClass().getName();
        if (cn.contains("AndroidComposeView")) return v;
        View fallback = cn.contains("ComposeView") ? v : null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findComposeViewWalk(g.getChildAt(i));
                if (hit != null) {
                    if (hit.getClass().getName().contains("AndroidComposeView")) return hit;
                    if (fallback == null) fallback = hit;
                }
            }
        }
        return fallback;
    }

    private static android.view.accessibility.AccessibilityNodeProvider provider(Activity a, View[] holder) {
        try {
            if (actDead(a) || a.getWindow() == null) return null;
            View decor = a.getWindow().getDecorView();
            View compose = findComposeView(decor);
            if (compose == null) return null;
            holder[0] = compose;
            return compose.getAccessibilityNodeProvider();
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Every accessibility node id of the Compose screen, using only public Android API.
     * (The old tree walk used the hidden AccessibilityNodeInfo.getChildId, which Android 14+ blocks, and its fallback only
     * looked at ids 0..1999: once Jio's screen had re-composed past id 2000 the login screen was no longer seen and the
     * number pad stopped answering touch. That was the "login works sometimes" bug.)
     * Ids are scanned upward until a long run of empty ids follows the last real node, and the list is cached briefly so a
     * tap does not rescan the screen several times.
     */
    private static java.util.List<Integer> idCache;
    private static Object idCacheNp;
    private static long idCacheT;
    private static int idCacheLast;
    private static java.util.List<Integer> ids(android.view.accessibility.AccessibilityNodeProvider np) {
        long now = android.os.SystemClock.uptimeMillis();
        if (idCache != null && idCacheNp == np && now - idCacheT < 1500) return idCache;
        java.util.ArrayList<Integer> out = new java.util.ArrayList<Integer>();
        int last = -1;
        int emptyLimit = idCacheLast > 0 ? Math.min(15000, idCacheLast + 800) : 1500;
        for (int i = 0; i < 15000; i++) {
            android.view.accessibility.AccessibilityNodeInfo n = null;
            try { n = np.createAccessibilityNodeInfo(i); } catch (Throwable ignore) {}
            if (n != null) { out.add(i); last = i; }
            else if (last >= 0 && i - last > 200 && i > 400) break;    // well past the last real node: done
            else if (last < 0 && i >= emptyLimit) break;
        }
        idCache = out;
        idCacheNp = np;
        idCacheT = now;
        if (last >= 0) idCacheLast = last;
        return out;
    }
    /** Sets one of JioTV's boolean state flows (u5.name) by reflection. */
    static boolean setFlag(String name, boolean v) {
        try {
            Object u5 = getU5();
            Object f = u5.getClass().getField(name).get(u5);
            StringBuilder ms = new StringBuilder();
            java.lang.reflect.Method sv = null;
            for (java.lang.reflect.Method m : f.getClass().getMethods()) {
                ms.append(m.getName()).append('/').append(m.getParameterTypes().length).append(' ');
                if (m.getParameterTypes().length == 1 && (m.getName().equals("setValue") || m.getName().equals("j"))) sv = m;
            }
            android.util.Log.d("STVNODES", f.getClass().getName() + " methods: " + ms);
            if (sv != null) sv.invoke(f, Boolean.valueOf(v));
            android.util.Log.d("STVNODES", "setFlag " + name + "=" + v + " via " + sv);
            return true;
        } catch (Throwable t) {
            android.util.Log.d("STVNODES", "setFlag " + name + " err " + t);
            return false;
        }
    }

    private static java.util.List<String> scanNames;
    private static int scanAt;
    /** Debug: switches one true boolean state flow of JioTV off for 1.2 s per call (finds the flag of the centre play/pause button). */
    static void scanFlag() {
        try {
            Object u5 = getU5();
            if (scanNames == null) {
                scanNames = new java.util.ArrayList<String>();
                for (java.lang.reflect.Field f : u5.getClass().getFields()) {
                    try {
                        if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                        Object o = f.get(u5);
                        if (o == null) continue;
                        Object v = o.getClass().getMethod("getValue").invoke(o);
                        if (Boolean.TRUE.equals(v)) scanNames.add(f.getName());
                    } catch (Throwable ignore) {}
                }
                android.util.Log.d("STVSCAN", "candidates " + scanNames);
            }
            if (scanNames.isEmpty()) return;
            final String n = scanNames.get(scanAt++ % scanNames.size());
            android.util.Log.d("STVSCAN", "OFF " + n);
            setFlag(n, false);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() { setFlag(n, true); }
            }, 1300L);
        } catch (Throwable t) { android.util.Log.d("STVSCAN", "err " + t); }
    }

    static void dumpNodes(Activity a) {
        try { ClaudeJioDbg.dump(getU5()); } catch (Throwable ignore) {}
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) { android.util.Log.d("STVNODES", "no provider"); return; }
            idCache = null;
            android.graphics.Rect r = new android.graphics.Rect();
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null) continue;
                n.getBoundsInScreen(r);
                android.util.Log.d("STVNODES", i + " " + n.getClassName() + " t=" + n.getText() + " d=" + n.getContentDescription() + " clk=" + n.isClickable() + " " + r.toShortString());
            }
        } catch (Throwable t) { android.util.Log.d("STVNODES", "err " + t); }
    }

    private static boolean isLoginScreen(Activity a) {
        try {
            if (isNativeLoginOpen()) return true;
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return false;
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null || n.getText() == null) continue;
                String t = n.getText().toString();
                if (t.equals("Get OTP") || t.equals("Submit") || t.startsWith("Resend OTP") || t.equals("Select your Connection")
                        || t.matches("[0-9]{10}") || t.contains("User Login") || t.contains("digit OTP")) return true;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    /** The two icon keys beside "0" have no text: -1 = the clear key on its left, 1 = backspace on its right, 0 = neither. */
    /** Centre of Jio's backspace key (one key right of 0), or null. */
    private static float[] backspacePoint(Activity a) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return null;
            android.graphics.Rect z = null, one = null, two = null, r = new android.graphics.Rect();
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null || n.getText() == null) continue;
                String t = n.getText().toString();
                n.getBoundsInScreen(r);
                if (t.equals("0")) z = new android.graphics.Rect(r);
                else if (t.equals("1")) one = new android.graphics.Rect(r);
                else if (t.equals("2")) two = new android.graphics.Rect(r);
            }
            if (z == null) return null;
            int col = (one != null && two != null) ? Math.abs(two.centerX() - one.centerX()) : 185;
            return new float[]{z.centerX() + col, z.centerY()};
        } catch (Throwable e) {
            return null;
        }
    }

    /** Bounds of the control Jio's focus is on, or null. */
    private static android.graphics.Rect focusedRect(Activity a) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return null;
            android.graphics.Rect best = null, r = new android.graphics.Rect();
            try {
                android.view.accessibility.AccessibilityNodeInfo ff = np.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT);
                if (ff != null) {
                    ff.getBoundsInScreen(r);
                    if (!r.isEmpty()) return new android.graphics.Rect(r);
                }
            } catch (Throwable ignore) {}
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null || !(n.isFocused() || n.isSelected())) continue;
                n.getBoundsInScreen(r);
                if (r.isEmpty()) continue;
                if (best == null || (long) r.width() * r.height() < (long) best.width() * best.height()) best = new android.graphics.Rect(r);
            }
            return best;
        } catch (Throwable e) {
            return null;
        }
    }

    private static int walkGen;

    /**
     * owner's phone: fixed D-pad step counts overshot (Get OTP opened Privacy Policy). Step Jio's focus one key at a time,
     * reading where it really is after each step, until it is on the control at (tx,ty); then press OK `presses` times.
     */
    private static void walkTo(final Activity a, final float tx, final float ty, final int presses) {
        final int gen = ++walkGen;
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.post(new Runnable() {
            int steps = 0;
            @Override public void run() {
                if (gen != walkGen) return;                       // a newer tap took over
                android.graphics.Rect f = focusedRect(a);
                boolean on = f != null && f.contains((int) tx, (int) ty);
                android.util.Log.d("STVLOGIN", "walk " + steps + " focus=" + f + " on=" + on);
                if (on || steps >= 25) {
                    if (!on) return;                              // never press OK on the wrong control
                    for (int i = 0; i < presses; i++) {
                        h.postDelayed(new Runnable() {
                            @Override public void run() { if (gen == walkGen) tkeyOld(a, KeyEvent.KEYCODE_DPAD_CENTER); }
                        }, i * 160L);
                    }
                    return;
                }
                int key;
                if (f == null) key = KeyEvent.KEYCODE_DPAD_DOWN;
                else if (ty < f.top) key = KeyEvent.KEYCODE_DPAD_UP;
                else if (ty > f.bottom) key = KeyEvent.KEYCODE_DPAD_DOWN;
                else if (tx < f.left) key = KeyEvent.KEYCODE_DPAD_LEFT;
                else key = KeyEvent.KEYCODE_DPAD_RIGHT;
                tkeyOld(a, key);
                steps++;
                h.postDelayed(this, 140);
            }
        });
    }

    private static int sideOfZero(Activity a, float x, float y) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return 0;
            android.graphics.Rect z = null, one = null, two = null, r = new android.graphics.Rect();
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null || n.getText() == null) continue;
                String t = n.getText().toString();
                if (t.equals("0") || t.equals("1") || t.equals("2")) {
                    n.getBoundsInScreen(r);
                    if (t.equals("0")) z = new android.graphics.Rect(r);
                    else if (t.equals("1")) one = new android.graphics.Rect(r);
                    else two = new android.graphics.Rect(r);
                }
            }
            if (z == null) return 0;
            float dens = a.getResources().getDisplayMetrics().density;
            int col = (one != null && two != null) ? Math.abs(two.centerX() - one.centerX()) : Math.round(62 * dens);
            if (Math.abs(y - z.centerY()) > Math.max(40, Math.round(28 * dens))) return 0;
            float dx = x - z.centerX();
            if (dx < -col * 0.5f && dx > -col * 1.6f) return -1;
            if (dx > col * 0.5f && dx < col * 1.6f) return 1;
        } catch (Throwable ignore) {
        }
        return 0;
    }

    /** Nearest single-digit key within reach of the finger, or -1. */    private static int digitAt(Activity a, float x, float y) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return -1;
            float dens = a.getResources().getDisplayMetrics().density;
            int padX = Math.max(24, Math.round(30 * dens));
            int padY = Math.max(18, Math.round(20 * dens));
            android.graphics.Rect r = new android.graphics.Rect();
            int best = -1;
            float bd = Float.MAX_VALUE;
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null || n.getText() == null) continue;
                String t = n.getText().toString();
                if (t.length() != 1 || t.charAt(0) < '0' || t.charAt(0) > '9') continue;
                n.getBoundsInScreen(r);
                r.inset(-padX, -padY);
                if (!r.contains((int) x, (int) y)) continue;
                float dx = r.centerX() - x, dy = r.centerY() - y;
                float d = dx * dx + dy * dy;
                if (d < bd) {
                    bd = d;
                    best = t.charAt(0) - '0';
                }
            }
            return best;
        } catch (Throwable e) {
            return -1;
        }
    }

    private static android.os.Handler padH;

    // The pad is steered with the D-pad. Focus is first forced to the "1" key (UP / LEFT clamp at the edge), then moved by
    // an exact number of steps, then CENTER. This cannot overshoot, so no stray digits and no Terms page.
    private static void pad(final Activity a, int down, int right) {
        // owner's phone: Jio drops D-pad presses that arrive all at once, so Get OTP / backspace were never reached.
        // One step every 90 ms; cancel any in-flight sequence so rapid taps do not interleave.
        java.util.ArrayList<Integer> seq = new java.util.ArrayList<Integer>();
        for (int i = 0; i < 6; i++) seq.add(19);       // UP (clamps on the top row)
        for (int i = 0; i < 4; i++) seq.add(21);       // LEFT (clamps on the first column)
        for (int i = 0; i < down; i++) seq.add(20);    // DOWN
        for (int i = 0; i < right; i++) seq.add(22);   // RIGHT
        seq.add(23);                                    // CENTER
        if (padH == null) padH = new android.os.Handler(android.os.Looper.getMainLooper());
        padH.removeCallbacksAndMessages(null);
        for (int i = 0; i < seq.size(); i++) {
            final int code = seq.get(i);
            padH.postDelayed(new Runnable() { @Override public void run() { tkeyOld(a, code); } }, 30 + i * 90L);
        }
        padBusyUntil = android.os.SystemClock.uptimeMillis() + 30 + seq.size() * 90L;
    }

    static long padBusyUntil;
    /** Digits typed on Jio's login pad by touch (Get OTP works only at 10). */
    static int typed;
    /** Digits typed on Jio's OTP pad by touch (Submit works only at full OTP). */
    static int otpTyped;

    static boolean isOtpScreen(android.view.accessibility.AccessibilityNodeProvider np) {
        if (np == null) return false;
        try {
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null || n.getText() == null) continue;
                String t = n.getText().toString();
                if (t.equals("Submit") || t.startsWith("Resend OTP") || t.contains("digit OTP") || t.contains("Enter OTP")) return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static boolean isButton(String t) {
        if (t == null) return false;
        String s = t.trim();
        return s.equalsIgnoreCase("Get OTP") || s.equalsIgnoreCase("Submit")
                || s.equalsIgnoreCase("Verify") || s.equalsIgnoreCase("Verify OTP")
                || s.toLowerCase(java.util.Locale.US).startsWith("resend otp");
    }

    /** True only when (x,y) lands on a digit key, Clear/Backspace beside 0, saved phone tile, or pad CTA button. */
    private static boolean hasPadControlAt(Activity a, float x, float y) {
        if (digitAt(a, x, y) >= 0 || sideOfZero(a, x, y) != 0) return true;
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return false;
            android.graphics.Rect r = new android.graphics.Rect();
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null) continue;
                CharSequence t = n.getText(), d = n.getContentDescription();
                String ts = t == null ? "" : t.toString().trim();
                String ds = d == null ? "" : d.toString().toLowerCase(java.util.Locale.US);
                boolean padNode = isButton(ts) || ts.matches("[0-9]{10}")
                        || ds.contains("backspace") || ds.contains("back space")
                        || ds.contains("clear") || ds.contains("delete") || ds.contains("trash") || ds.contains("remove");
                if (!padNode) continue;
                n.getBoundsInScreen(r);
                if (r.isEmpty()) continue;
                r.inset(-30, -26);
                if (r.contains((int) x, (int) y)) return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    /** True when the tap was handled by stepping the focus. */
    private static boolean padTap(Activity a, float x, float y) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return false;
            android.graphics.Rect r = new android.graphics.Rect();
            String bt = null, bd = null;
            long ba = Long.MAX_VALUE;
            boolean benabled = true;
            int cy = 0;
            java.util.TreeSet<Integer> rows = new java.util.TreeSet<Integer>();
            java.util.ArrayList<Integer> tiles = new java.util.ArrayList<Integer>();
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null) continue;
                CharSequence t = n.getText(), d = n.getContentDescription();
                String ts = t == null ? null : t.toString();
                n.getBoundsInScreen(r);
                if (ts != null && isButton(ts)) {
                    int yy = r.centerY();
                    boolean near = false;
                    for (int ex : rows) if (Math.abs(ex - yy) < 30) near = true;
                    if (!near) rows.add(yy);
                }
                if (ts != null && ts.matches("[0-9]{10}")) tiles.add(r.centerY());
                if (t == null && d == null) continue;
                if (r.isEmpty()) continue;
                android.graphics.Rect e = new android.graphics.Rect(r);
                e.inset(-30, -26);
                if (!e.contains((int) x, (int) y)) continue;
                long area = (long) r.width() * r.height();
                if (area < ba) {
                    ba = area;
                    benabled = n.isEnabled();
                    bt = ts;
                    bd = d == null ? null : d.toString();
                    cy = r.centerY();
                }
            }
            int row = 0;
            for (int ex : rows) if (ex < cy - 30) row++;
            int rank = 0;
            for (int ty : tiles) if (ty < cy - 20) rank++;
            android.util.Log.d("STVLOGIN", "pad text=" + bt + " desc=" + bd + " row=" + row + " rows=" + rows.size() + " rank=" + rank);
            if (bd != null) {
                String l = bd.toLowerCase();
                // owner: after 10 digits the number could not be deleted or cleared any more. A DEL key event goes to whatever has
                // focus, and once the 10th digit is typed Jio moves focus off the pad (to "Get OTP"), so DEL did nothing. Press
                // Jio's own backspace / clear button instead (accessibility click on that very control: works wherever focus is);
                // the key event is only the fallback.
                if (l.contains("backspace")) {
                    if (!a11yTap(a, x, y)) ClaudeX.class.getMethod("tkey", Activity.class, int.class).invoke(null, a, 67);
                    return true;
                }
                if (l.contains("delete") || l.contains("clear") || l.contains("trash") || l.contains("remove")) {
                    if (!a11yTap(a, x, y)) {
                        for (int k = 0; k < 10; k++) {
                            ClaudeX.class.getMethod("tkey", Activity.class, int.class).invoke(null, a, 67);
                        }
                    }
                    return true;
                }
            }
            if (bt != null && bt.toLowerCase().startsWith("resend")) {
                otpTyped = 0; // reset OTP counter when resending
                idCache = null;
                // Resend is not in the D-pad order (stepping lands on the Terms link), so click it directly
                if (!a11yTap(a, x, y)) nativeTap(a, x, y);
                return true;
            }
            if (isButton(bt)) {
                // Allow tap through unconditionally (digits may also arrive from IME, D-pad, autofill, or saved number tiles).
                android.util.Log.d("STVLOGIN", "button " + bt + " enabled=" + benabled + " typed=" + typed + " otpTyped=" + otpTyped);
                idCache = null;
                if (!a11yTap(a, x, y)) {
                    if (!padPress(a, "ACTION")) nativeTap(a, x, y);
                }
                return true;
            }
            if (bt != null && bt.matches("[0-9]{10}")) {
                typed = 10; // saved 10-digit tile fills the number so Get OTP works immediately
                idCache = null;
                if (!a11yTap(a, x, y)) {
                    java.lang.reflect.Method k = ClaudeX.class.getMethod("tkey", Activity.class, int.class);
                    for (int i = 0; i < rank; i++) k.invoke(null, a, 20);
                    k.invoke(null, a, 23);
                }
                return true;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    /** Click the control under the finger through Compose's accessibility actions. */
    private static boolean a11yTap(Activity a, float x, float y) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return false;
            int bestId = -1;
            long bestArea = Long.MAX_VALUE;
            android.graphics.Rect r = new android.graphics.Rect();
            for (int i : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(i);
                if (n == null) continue;
                n.getBoundsInScreen(r);
                if (r.isEmpty() || !r.contains((int) x, (int) y)) continue;
                boolean clk = n.isClickable() || n.isFocusable();
                if (!clk) {
                    for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction ac : n.getActionList()) {
                        if (ac.getId() == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
                            clk = true;
                            break;
                        }
                    }
                }
                if (!clk) continue;
                long area = (long) r.width() * r.height();
                if (area < bestArea) {
                    bestArea = area;
                    bestId = i;
                }
            }
            android.util.Log.d("STVLOGIN", "a11yTap " + x + "," + y + " best=" + bestId);
            if (bestId < 0) return false;
            np.performAction(bestId, android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            np.performAction(bestId, android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS, null);
            boolean okc = np.performAction(bestId, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
            android.util.Log.d("STVLOGIN", "click -> " + okc);
            return okc;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Last resort: give the Compose view a normal touch (DOWN+UP) directly, without going through the activity hook. */
    private static void nativeTap(Activity a, float x, float y) {
        try {
            View[] h = new View[1];
            provider(a, h);
            View c = h[0];
            if (c == null) return;
            int[] loc = new int[2];
            c.getLocationOnScreen(loc);
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent d = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x - loc[0], y - loc[1], 0);
            android.view.MotionEvent u = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x - loc[0], y - loc[1], 0);
            d.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            u.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            c.dispatchTouchEvent(d);
            c.dispatchTouchEvent(u);
            d.recycle();
            u.recycle();
        } catch (Throwable ignore) {
        }
    }

    /** Double tap: open or close the channel bar; when it cannot be built (no Jio login / no network) open Settings so the other modes stay reachable. */
    private static boolean online(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n = cm.getActiveNetwork();
            android.net.NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable e) {
            return true;
        }
    }

    private static boolean prebuilding;

    /** The channel strip flings 3x further and faster: lift the finger and it keeps running. */
    /** TABLET: a finger is on the channel bar (it is not snapped to the middle channel while held). */
    static volatile boolean barTouching;

    private static void fastScroll(View root) {
        if (root instanceof android.widget.HorizontalScrollView || root instanceof android.widget.ScrollView) {
            if (root.getTag(0x7f0b0001) != null) return;
            root.setTag(0x7f0b0001, Boolean.TRUE);
            final boolean horiz = root instanceof android.widget.HorizontalScrollView;
            final View sv = root;
            final android.view.VelocityTracker[] vt = new android.view.VelocityTracker[1];
            root.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                    int act = e.getActionMasked();
                    if (horiz) barTouching = act != android.view.MotionEvent.ACTION_UP && act != android.view.MotionEvent.ACTION_CANCEL;
                    if (act == android.view.MotionEvent.ACTION_DOWN) {
                        if (vt[0] != null) vt[0].recycle();
                        vt[0] = android.view.VelocityTracker.obtain();
                    }
                    if (vt[0] != null) vt[0].addMovement(e);
                    if (act == android.view.MotionEvent.ACTION_UP && vt[0] != null) {
                        vt[0].computeCurrentVelocity(1000);
                        final float vel = horiz ? vt[0].getXVelocity() : vt[0].getYVelocity();
                        vt[0].recycle();
                        vt[0] = null;
                        // TABLET: no extra boost. The x2.6 second fling threw the 1001-channel bar 50-100 channels per swipe and the
                        // snap then pulled it to some far channel: it looked like it ran off left / right. The bar's own fling follows the finger.
                        if (!horiz && Math.abs(vel) > 500f) {
                            final int boost = Math.round(-vel * 2.6f);
                            sv.post(new Runnable() {
                                @Override public void run() {
                                    if (horiz) ((android.widget.HorizontalScrollView) sv).fling(boost);
                                    else ((android.widget.ScrollView) sv).fling(boost);
                                }
                            });
                        }
                    }
                    return false;
                }
            });
            return;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) fastScroll(g.getChildAt(i));
        }
    }
    private static View keptBar;
    private static ViewGroup keptParent;
    private static ViewGroup.LayoutParams keptLp;
    private static Activity keptAct;

    /** Forget the saved bar (the channel list changed, e.g. after Update). */
    public static void dropBar() {
        keptBar = null;
    }

    /** Neutralized to avoid SIGABRT crash in ClaudeChannelBar background trimmer on TV. */
    public static void prebuildBar(final Activity a) {
        // No-op: bar will load on-demand safely when user requests it
    }

    private static final java.util.Set<View> SHRUNK = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<View, Boolean>());

    /** Jio channel bar at 60% compact pill scale anchored cleanly to the bottom-left with full-width virtual bounds. */
    static void shrinkBar(final View bar) {
        if (bar == null) return;
        final float sc = 0.60f;
        try {
            int screenW = bar.getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.max(screenW, Math.round(screenW / sc));
            ViewGroup.LayoutParams lp = bar.getLayoutParams();
            if (lp != null && lp.width != targetW) {
                lp.width = targetW;
                bar.setLayoutParams(lp);
            }
            bar.setPivotX(0f);
            bar.setPivotY(bar.getHeight());
            bar.setScaleX(sc);
            bar.setScaleY(sc);
            if (!SHRUNK.contains(bar) || bar.getHeight() == 0) {
                SHRUNK.add(bar);
                bar.post(new Runnable() {
                    @Override public void run() {
                        bar.setPivotX(0f);
                        bar.setPivotY(bar.getHeight());
                        bar.setScaleX(sc);
                        bar.setScaleY(sc);
                    }
                });
            }
        } catch (Throwable ignore) {
        }
    }

    // ---- Jio TV: picture fills the screen, channel bar made of square pills ---------------------------------------------

    private static final android.os.Handler JIO_H = new android.os.Handler(android.os.Looper.getMainLooper());
    private static boolean jioLoop;
    private static long lastLoopSyncMs;
    private static android.view.View qrSkipBanner;
    private static android.widget.TextView qrSkipMsgV;
    private static String lastPaywallSeenCid, paywallDismissedCid, lastPaywallName;
    private static long paywallSeenMs;

    /** Starts (once) a light loop that, while Jio TV is in front, stretches its picture to the whole screen and monitors QR paywalls. */
    static void startJioLoop(final Activity a) {
        syncBackHook(a);
        if (jioLoop) return;
        jioLoop = true;
        final java.lang.ref.WeakReference<Activity> ref = new java.lang.ref.WeakReference<Activity>(a);
        JIO_H.post(new Runnable() {
            int treeTick = 0;
            @Override public void run() {
                final Activity a = ref.get();
                if (actDead(a) || ClaudeMode.cur != 0 || ClaudeHome.showing()) {
                    jioLoop = false;
                    hideQrSkipBanner();
                    syncBackHook(a);
                    return;
                }
                // owner 2026-11-28: the loop used to END when the menu / YT / background showed, and nothing restarted it,
                // so after one trip to the menu the not-subscribed auto-skip and Stretch stopped. Now it only pauses.
                if (ClaudeYt.showing() || ClaudeSet.showing() || !ClaudeLife.visible) {
                    hideQrSkipBanner();
                    syncBackHook(a);
                    JIO_H.postDelayed(this, 2000);
                    return;
                }
                try {
                    syncBackHook(a);
                    long now = android.os.SystemClock.uptimeMillis();
                    boolean zapBusy = (now - lastStepMs) < 1500L;
                    if (!zapBusy && now - lastLoopSyncMs >= 10000L) {
                        lastLoopSyncMs = now;
                        syncJioPlatformAndSubs(a, false);
                    }
                    try { ClaudeJioDbg.status(getU5()); } catch (Throwable ignoreDbg) {}
                    enforceJioLayout(a);
                    boolean guideOpen = isTvGuideOpen(getU5());
                    if (guideOpen) { hideQrSkipBanner(); markGuide(); }
                    if (!onLoginScreen(a)) {
                        if (loginSecApplied) syncLoginSecureFlag(a, false);
                        if (!ClaudeJioPad.isExplicitOpen() && !ClaudeJioPad.isShowing()) {
                            ClaudeJioPad.hide();
                        }
                    }
                    // owner 2026-11-29 (guide scroll lag): no paywall / poster checks or view-tree walks while JioTV's guide,
                    // its category window or its home is up, or while zapping / finger moving
                    boolean guideBusy = zapBusy || guideOpen || jioWindowActive() || homeHoldCid != null || (now - ClaudeLife.lastInput) < 3000L;
                    if (!guideBusy) {
                        checkQrPaywallUi(a);
                        if ((treeTick++ % 3) == 0 || (now - lastStepMs) < 3500L) {
                            View decor = a.getWindow().getDecorView();
                            stretchTree(decor, 0);
                        }
                    }
                } catch (Throwable ignore) {
                }
                JIO_H.postDelayed(this, 2000);
            }
        });
    }

    /** Zoom of the Jio picture: 8% bigger than the screen, so black borders inside the broadcast are cut off. */
    static final float JIO_ZOOM = 1.0f;   // was 1.08: resizing the secure surface crashed the phone's video service

    /** Maps Menu "jio_ratio" (0=Fit, 1=Stretch, 2=Zoom) to media3 AspectRatioFrameLayout RESIZE_MODE_* (0, 3, 4). */
    private static int getTargetJioExoResizeMode(Context c) {
        int pref = 0;
        Context src = c != null ? c : ctx;
        if (src != null) {
            try {
                android.content.SharedPreferences sp = src.getSharedPreferences("stv_ui", Context.MODE_PRIVATE);
                // owner: JioTV must fill the screen (Stretch) by default; move the old "Fit" default to Stretch once
                if (!sp.getBoolean("jio_ratio_stretch_v1", false)) {
                    sp.edit().putInt("jio_ratio", 1).putBoolean("jio_ratio_stretch_v1", true).apply();
                }
                pref = sp.getInt("jio_ratio", 1);
            } catch (Throwable ignore) {}
        }
        pref = Math.max(0, Math.min(2, pref));
        if (pref == 1) return 3; // RESIZE_MODE_FILL (Stretch)
        if (pref == 2) return 4; // RESIZE_MODE_ZOOM (Zoom)
        return 0;                // RESIZE_MODE_FIT  (Fit)
    }

    /** Live-updates JioTV PlayerView / AspectRatioFrameLayout resize mode from Menu (0=Fit, 1=Stretch, 2=Zoom). */
    public static void setJioResizeMode(final Activity a, int mode) {
        final int m = Math.max(0, Math.min(2, mode));
        Context src = a != null ? a : ctx;
        if (src != null) {
            try {
                src.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit()
                        .putInt("jio_ratio", m)
                        .putBoolean("jio_ratio_stretch_v1", true)
                        .apply();
            } catch (Throwable ignore) {}
        }
        if (actDead(a)) return;
        final int exoMode = (m == 1) ? 3 : (m == 2 ? 4 : 0);
        Runnable apply = new Runnable() {
            @Override public void run() {
                if (actDead(a)) return;
                try {
                    applyJioResizeTree(a.getWindow().getDecorView(), 0, exoMode);
                } catch (Throwable ignore) {}
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            apply.run();
        } else {
            a.runOnUiThread(apply);
        }
    }

    /** Applies the persisted user JioTV ratio (Fit / Stretch / Zoom) across PlayerView & AspectRatioFrameLayout. */
    private static void stretchTree(View v, int depth) {
        if (v == null || depth > 14) return;
        applyJioResizeTree(v, depth, getTargetJioExoResizeMode(v.getContext()));
    }

    private static void applyJioResizeTree(View v, int depth, int exoMode) {
        if (v == null || depth > 14) return;
        String n = v.getClass().getName();
        if (n.endsWith(".PlayerView")) {
            try {
                Object prev = v.getTag(0x7f0b0003);
                if (!(prev instanceof Integer) || ((Integer) prev) != exoMode) {
                    v.getClass().getMethod("setResizeMode", int.class).invoke(v, exoMode);
                    v.setTag(0x7f0b0003, Integer.valueOf(exoMode));
                }
            } catch (Throwable ignore) {
            }
        }
        if (n.endsWith(".AspectRatioFrameLayout")) {
            try {
                Object prevAr = v.getTag(0x7f0b0003);
                if (!(prevAr instanceof Integer) || ((Integer) prevAr) != exoMode) {
                    Object mode = v.getClass().getMethod("getResizeMode").invoke(v);
                    if (!(mode instanceof Integer) || ((Integer) mode) != exoMode) {
                        v.getClass().getMethod("setResizeMode", int.class).invoke(v, exoMode);
                    }
                    v.setTag(0x7f0b0003, Integer.valueOf(exoMode));
                }
                // many Jio channels carry black borders inside the picture itself: a slight zoom cuts them off the screen edges
                // (a SurfaceView ignores view scaling, so the frame itself is made bigger than its parent, centred)
                // owner's phone (MediaTek): resizing the frame of Jio's DRM (secure) video every 0.7 s made the display
                // reconfigure nonstop, and after a few minutes the hardware video service (v3avpud) crashed: "This device
                // cannot decode this video" until a restart. The secure video surface is no longer resized (no zoom).
                if (JIO_ZOOM > 1f && v.getParent() instanceof android.widget.FrameLayout) {
                    View par = (View) v.getParent();
                    int pw = par.getWidth(), ph = par.getHeight();
                    if (pw > 0 && ph > 0) {
                        int zw = Math.round(pw * JIO_ZOOM), zh = Math.round(ph * JIO_ZOOM);
                        ViewGroup.LayoutParams lp0 = v.getLayoutParams();
                        if (lp0 instanceof android.widget.FrameLayout.LayoutParams && (lp0.width != zw || lp0.height != zh)) {
                            android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) lp0;
                            lp.width = zw;
                            lp.height = zh;
                            lp.gravity = android.view.Gravity.CENTER;
                            lp.leftMargin = lp.rightMargin = lp.topMargin = lp.bottomMargin = 0;
                            v.setLayoutParams(lp);
                            if (par instanceof ViewGroup) { ((ViewGroup) par).setClipChildren(true); }
                        }
                    }
                }
            } catch (Throwable ignore) {
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) applyJioResizeTree(g.getChildAt(i), depth + 1, exoMode);
        }
    }

    /** Round channel logos of the Jio bar become rounded squares with the logo inside (like the launcher's thumbnails). */
    private static void reskinTree(View v, int depth) {
        if (v == null || depth > 9) return;
        if (v instanceof JioWheelView) return;
        if (v instanceof android.widget.ImageView) {
            final android.widget.ImageView iv = (android.widget.ImageView) v;
            final int w = iv.getWidth(), h = iv.getHeight();
            if (w >= 90 && Math.abs(w - h) <= w * 0.14f && !(iv.getBackground() instanceof ClaudeCornerFrame)) {
                final float r = w * 0.22f;
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                int pad = Math.round(w * 0.095f);
                iv.setPadding(pad, pad, pad, pad);
                iv.setBackground(new ClaudeCornerFrame(0xff141724, r, false));
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View view, android.graphics.Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r); }
                });
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) reskinTree(g.getChildAt(i), depth + 1);
        }
    }

    private static boolean actDead(Activity a) {
        return a == null || a.isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && a.isDestroyed());
    }

    private static JioWheelView jioWheel;
    private static final java.util.concurrent.ExecutorService JIO_WHEEL_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
                @Override public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "stv-jio-wheel");
                    t.setPriority(Thread.MIN_PRIORITY);
                    return t;
                }
            });

    private static final android.util.LruCache<String, android.graphics.Bitmap> LOCAL_LOGO_CACHE =
            new android.util.LruCache<String, android.graphics.Bitmap>(64);
    private static final android.util.LruCache<String, android.graphics.Bitmap> BADGE_CACHE =
            new android.util.LruCache<String, android.graphics.Bitmap>(96);

    interface JioLogoReady {
        boolean want();
        void onBitmap(android.graphics.Bitmap cleanBmp);
        void onDone();
    }

    static boolean isValidJioChannel(String key, Object ch, String rawName) {
        if (key == null || key.trim().isEmpty() || ch == null || rawName == null) return false;
        String s = rawName.trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s) || "unknown".equalsIgnoreCase(s) || "undefined".equalsIgnoreCase(s)) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetterOrDigit(s.charAt(i))) return true;
        }
        return false;
    }

    static String safeJioChannelName(Object ch, Method getter) {
        if (ch == null) return "";
        try {
            Object o = getter != null ? getter.invoke(ch) : ch.getClass().getMethod("getName").invoke(ch);
            if (o == null) return "";
            String s = String.valueOf(o).trim();
            return "null".equalsIgnoreCase(s) ? "" : s;
        } catch (Throwable ignore) {
            return "";
        }
    }

    static String normalizeJioLogoUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return "";
        if (s.startsWith("http://") || s.startsWith("https://")) return s;
        if (s.startsWith("//")) return "https:" + s;
        if (s.startsWith("/")) return "https://jiotv.catchup.cdn.jio.com" + s;
        return "https://jiotv.catchup.cdn.jio.com/dare_images/images/" + s;
    }

    static android.graphics.Bitmap crystalBadgeCached(String label, int px) {
        String key = label + "#" + px;
        android.graphics.Bitmap b = BADGE_CACHE.get(key);
        if (b == null) {
            b = ClaudeMode.brandBadge(label, 0xff141724, Math.max(48, px));
            if (b != null) BADGE_CACHE.put(key, b);
        }
        return b;
    }

    static void resetCrystalBox(View box) {
        if (box != null && box.getBackground() instanceof ClaudeCornerFrame) {
            ((ClaudeCornerFrame) box.getBackground()).setBaseColor(0xff141724);
        }
    }

    static void applyCrystalLogo(android.widget.ImageView iv, android.graphics.Bitmap bm) {
        if (iv == null || bm == null) return;
        if (iv.getParent() instanceof View) resetCrystalBox((View) iv.getParent());
        android.graphics.Bitmap clean = ClaudeMode.cleanLogoCached(bm);
        android.graphics.Bitmap out = clean != null ? clean : bm;
        iv.setImageBitmap(out);
        ClaudeMode.updateLogoBackdrop(iv, out);
    }

    static android.graphics.Bitmap decodeBundledLogoAsset(Activity a, String localFile) {
        if (a == null || localFile == null || localFile.isEmpty()) return null;
        synchronized (LOCAL_LOGO_CACHE) {
            android.graphics.Bitmap cached = LOCAL_LOGO_CACHE.get(localFile);
            if (cached != null) return cached;
        }
        android.graphics.Bitmap bm = null;
        String[] exts = {".png", ".webp"};
        for (String ext : exts) {
            try {
                java.io.InputStream in = a.getAssets().open("logos/" + localFile + ext);
                try {
                    bm = ClaudeMode.cleanLogoCached(android.graphics.BitmapFactory.decodeStream(in));
                } finally {
                    in.close();
                }
                if (bm != null) break;
            } catch (Throwable ignore) {}
        }
        if (bm != null) {
            synchronized (LOCAL_LOGO_CACHE) {
                LOCAL_LOGO_CACHE.put(localFile, bm);
            }
        }
        return bm;
    }

    static android.graphics.Bitmap peekCrystalLogo(String resolved, String jioUrl, Map<String, Object> barCache, int px) {
        if (resolved != null && resolved.startsWith("local:")) {
            synchronized (LOCAL_LOGO_CACHE) {
                return LOCAL_LOGO_CACHE.get(resolved.substring(6));
            }
        }
        String u = (resolved != null && resolved.startsWith("http")) ? resolved
                : (jioUrl != null && jioUrl.startsWith("http") ? jioUrl : null);
        if (u != null) {
            android.graphics.Bitmap b = ClaudeImg.peek(u, Math.max(px, 200));
            if (b != null) return ClaudeMode.cleanLogoCached(b);
            if (barCache != null) {
                Object o = barCache.get(u);
                if (o instanceof android.graphics.Bitmap) {
                    return ClaudeMode.cleanLogoCached((android.graphics.Bitmap) o);
                }
            }
        }
        return null;
    }

    static void loadCrystalLogoAsync(final Activity a, final String resolved, final String jioUrl,
            final int px, final Map<String, Object> barCache,
            final java.util.concurrent.Executor pool, final JioLogoReady cb) {
        if (cb == null) return;
        if (resolved != null && resolved.startsWith("local:")) {
            final String localFile = resolved.substring(6);
            pool.execute(new Runnable() {
                @Override public void run() {
                    boolean handedOff = false;
                    try {
                        if (!cb.want()) return;
                        final android.graphics.Bitmap bm = decodeBundledLogoAsset(a, localFile);
                        if (bm != null) {
                            handedOff = true;
                            JIO_H.post(new Runnable() {
                                @Override public void run() {
                                    try {
                                        if (cb.want()) cb.onBitmap(bm);
                                    } finally {
                                        cb.onDone();
                                    }
                                }
                            });
                        } else if (jioUrl != null && jioUrl.startsWith("http") && cb.want()) {
                            handedOff = true;
                            JIO_H.post(new Runnable() {
                                @Override public void run() {
                                    loadCrystalHttpLogo(jioUrl, "", px, barCache, pool, cb);
                                }
                            });
                        }
                    } finally {
                        if (!handedOff) {
                            JIO_H.post(new Runnable() { @Override public void run() { cb.onDone(); } });
                        }
                    }
                }
            });
            return;
        }
        String primary = (resolved != null && resolved.startsWith("http")) ? resolved : jioUrl;
        String fallback = (jioUrl != null && jioUrl.startsWith("http") && !jioUrl.equals(primary)) ? jioUrl : "";
        if (primary != null && primary.startsWith("http")) {
            loadCrystalHttpLogo(primary, fallback, px, barCache, pool, cb);
        } else {
            cb.onDone();
        }
    }

    private static void loadCrystalHttpLogo(final String url, final String fallbackUrl,
            final int px, final Map<String, Object> barCache,
            final java.util.concurrent.Executor pool, final JioLogoReady cb) {
        ClaudeImg.load(url, Math.max(px, 200), new ClaudeImg.Want() {
            @Override public boolean want() { return cb.want(); }
            @Override public void got(final android.graphics.Bitmap raw) {
                if (!cb.want()) { cb.onDone(); return; }
                if (raw != null) {
                    deliverCleanedLogo(url, raw, barCache, pool, cb);
                } else if (fallbackUrl != null && fallbackUrl.startsWith("http") && !fallbackUrl.equals(url)) {
                    loadCrystalHttpLogo(fallbackUrl, "", px, barCache, pool, cb);
                } else {
                    pool.execute(new Runnable() {
                        @Override public void run() {
                            android.graphics.Bitmap rawFallback = null;
                            try {
                                if (cb.want()) rawFallback = fetch(url);
                            } catch (Throwable ignore) {}
                            if (rawFallback != null && cb.want()) {
                                final android.graphics.Bitmap fin = ClaudeMode.cleanLogoCached(rawFallback);
                                if (fin != null) {
                                    if (barCache != null) barCache.put(url, fin);
                                    JIO_H.post(new Runnable() {
                                        @Override public void run() {
                                            try {
                                                if (cb.want()) cb.onBitmap(fin);
                                            } finally {
                                                cb.onDone();
                                            }
                                        }
                                    });
                                    return;
                                }
                            }
                            JIO_H.post(new Runnable() { @Override public void run() { cb.onDone(); } });
                        }
                    });
                }
            }
        });
    }

    private static void deliverCleanedLogo(final String url, final android.graphics.Bitmap raw,
            final Map<String, Object> barCache, final java.util.concurrent.Executor pool, final JioLogoReady cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                android.graphics.Bitmap tmp = null;
                try {
                    if (cb.want()) tmp = ClaudeMode.cleanLogoCached(raw);
                } catch (Throwable ignore) {}
                final android.graphics.Bitmap fin = tmp != null ? tmp : raw;
                if (fin != null && barCache != null) barCache.put(url, fin);
                JIO_H.post(new Runnable() {
                    @Override public void run() {
                        try {
                            if (fin != null && cb.want()) cb.onBitmap(fin);
                        } finally {
                            cb.onDone();
                        }
                    }
                });
            }
        });
    }

    /** Virtualized <=21-slot 60fps curved parabolic crystal-square carousel for JioTV (replaces 1,000-view GC storm). */
    private static final class JioWheelView extends android.widget.FrameLayout {
        private static final int MAX_SIDE = 10;
        private final Activity act;
        private final float dens;
        private final int circlePx, slotW, slotH;
        private final Map<String, Object> chMap;
        private final java.util.List<String> keys;
        private final java.util.HashMap<Integer, SlotView> activeSlots = new java.util.HashMap<Integer, SlotView>();
        private final java.util.ArrayList<SlotView> recyclePool = new java.util.ArrayList<SlotView>();
        private final java.util.Set<String> inFlight = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
        private float pos, vel;
        private int target;
        private boolean animating, closing;
        private long lastNanos;
        private float downX, dragStartPos;
        private boolean dragging;
        private android.view.VelocityTracker vt;
        @SuppressWarnings("unchecked")
        private Map<String, Object> barMemCache;

        private static volatile boolean sReflectInit;
        private static Method sPickLogo, sChName, sChNum, sChLogoUrl;
        private static java.lang.reflect.Field sBarPosField, sBarRefField, sBarLastActField, sBarCacheField;

        private static void ensureReflection() {
            if (sReflectInit) return;
            synchronized (JioWheelView.class) {
                if (sReflectInit) return;
                try {
                    Class<?> barCls = Class.forName(P + "ClaudeChannelBar");
                    for (Method mm : barCls.getMethods()) {
                        if (mm.getName().equals("pick") && mm.getParameterTypes().length == 1) sPickLogo = mm;
                    }
                    sBarPosField = barCls.getField("pos");
                    sBarRefField = barCls.getField("bar");
                    sBarLastActField = barCls.getField("lastAct");
                    sBarCacheField = barCls.getField("cache");
                } catch (Throwable ignore) {}
                try {
                    Class<?> chCls = Class.forName(P + "models.Channel");
                    sChName = chCls.getMethod("getName");
                    sChNum = chCls.getMethod("getChannelNumber");
                    sChLogoUrl = chCls.getMethod("getLogoUrl");
                } catch (Throwable ignore) {}
                sReflectInit = true;
            }
        }

        private final class SlotView extends android.widget.FrameLayout {
            final android.widget.FrameLayout circleBox;
            final android.widget.ImageView icon;
            String boundUrl;
            String boundKey;
            boolean focusedRing;
            int tintedDom = -1;

            SlotView(Context c) {
                super(c);
                setClipChildren(false);
                setClipToPadding(false);
                setClickable(true);
                circleBox = new android.widget.FrameLayout(c);
                final float rad = circlePx * 0.22f;
                circleBox.setBackground(new ClaudeCornerFrame(0xff141724, rad, false));
                circleBox.setTag(Integer.valueOf(0xff141724));
                if (Build.VERSION.SDK_INT >= 21) {
                    circleBox.setClipToOutline(true);
                    circleBox.setOutlineProvider(new android.view.ViewOutlineProvider() {
                        @Override public void getOutline(View view, android.graphics.Outline outline) {
                            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
                        }
                    });
                }
                icon = new android.widget.ImageView(c);
                icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                int pad = Math.round(circlePx * 0.095f);
                icon.setPadding(pad, pad, pad, pad);
                circleBox.addView(icon, new android.widget.FrameLayout.LayoutParams(-1, -1));
                android.widget.FrameLayout.LayoutParams clp = new android.widget.FrameLayout.LayoutParams(circlePx, circlePx, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                clp.bottomMargin = Math.round(2 * dens);
                addView(circleBox, clp);
            }

            void setFocusRing(boolean foc) {
                if (focusedRing == foc) return;
                focusedRing = foc;
                if (circleBox.getBackground() instanceof ClaudeCornerFrame) {
                    ((ClaudeCornerFrame) circleBox.getBackground()).setFocused(foc);
                }
            }
        }

        @SuppressWarnings("unchecked")
        JioWheelView(Activity a, Object u5, Map<String, Object> chMap, java.util.List<String> keys, int startIdx) {
            super(a);
            this.act = a;
            android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
            this.dens = dm.density;
            this.circlePx = Math.max(Math.round(148 * dens), Math.round(290f * Math.min(dm.widthPixels, dm.heightPixels) / 1080f));   // owner 2026-12-09: Jio TV feel wheel size
            this.slotW = this.circlePx;
            this.slotH = this.circlePx + Math.round(8 * dens);
            this.chMap = chMap;
            this.keys = keys;
            this.target = Math.max(0, Math.min(keys.size() - 1, startIdx));
            this.pos = this.target;
            setTag(0x7f0b0070, Boolean.TRUE);
            setClipChildren(false);
            setClipToPadding(false);
            setClickable(true);
            setBackgroundColor(0x00000000);

            ensureReflection();
            try {
                if (sBarCacheField != null) {
                    Object cm = sBarCacheField.get(null);
                    if (!(cm instanceof Map)) {
                        cm = new java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>();
                        sBarCacheField.set(null, cm);
                    }
                    this.barMemCache = (Map<String, Object>) cm;
                }
            } catch (Throwable ignore) {}
        }

        private int wrapIdx(int i) {
            int n = keys.size();
            return n == 0 ? 0 : ((i % n) + n) % n;
        }

        private static float scaleAt(float a) {
            return a < 1f ? 1.10f + (0.80f - 1.10f) * a : Math.max(0.42f, 0.80f * (float) Math.pow(0.87, a - 1f));
        }

        private float offsetAt(float a) {
            float gap = 10f * dens;
            int k = (int) Math.floor(a);
            float o = 0f;
            for (int j = 1; j <= k + 1; j++) {
                float wPrev = slotW * scaleAt(j - 1) * 0.94f;
                float wCur = slotW * scaleAt(j) * 0.94f;
                float nxt = o + (wPrev + wCur) * 0.5f + gap;
                if (j == k + 1) return o + (nxt - o) * (a - k);
                o = nxt;
            }
            return o;
        }

        private void bindSlot(final SlotView sv, final int slotIndex) {
            int realIdx = keys.size() >= 12 ? wrapIdx(slotIndex) : Math.max(0, Math.min(keys.size() - 1, slotIndex));
            final int selNow = keys.size() >= 12 ? wrapIdx(target) : target;
            final String key = keys.get(realIdx);
            if (!key.equals(sv.boundKey)) {
                sv.boundKey = key;
                sv.tintedDom = -1;
                resetCrystalBox(sv.circleBox);
                Object ch = chMap.get(key);
                String nm = safeJioChannelName(ch, sChName);
                int chNo = -1;
                try {
                    if (ch != null && sChNum != null) {
                        Object o = sChNum.invoke(ch);
                        if (o instanceof Integer) chNo = (Integer) o;
                    }
                } catch (Throwable ignore) {}
                String u1 = "";
                try {
                    if (ch != null && sPickLogo != null) {
                        Object o = sPickLogo.invoke(null, ch);
                        if (o instanceof String) u1 = normalizeJioLogoUrl((String) o);
                    }
                } catch (Throwable ignore) {}
                String u2 = "";
                try {
                    if (u1.isEmpty() && ch != null && sChLogoUrl != null) {
                        Object o = sChLogoUrl.invoke(ch);
                        if (o instanceof String) u2 = normalizeJioLogoUrl((String) o);
                    }
                } catch (Throwable ignore) {}
                final String jioUrl = !u1.isEmpty() ? u1 : u2;
                final String resolved = nm.length() > 0 ? ClaudeMode.resolveChannelLogo(act, nm, jioUrl) : jioUrl;
                final String targetLogo = (resolved != null && !resolved.isEmpty()) ? resolved : jioUrl;
                sv.boundUrl = targetLogo;
                android.graphics.Bitmap ready = peekCrystalLogo(resolved, jioUrl, barMemCache, circlePx);
                if (ready != null) {
                    applySlotBitmap(sv, ready, 0);
                } else {
                    final String badgeLabel = nm.length() > 0 ? nm : ("CH " + Math.max(0, chNo));
                    sv.icon.setImageBitmap(crystalBadgeCached(badgeLabel, circlePx));
                    final String flightKey = key + "|" + targetLogo;
                    if (targetLogo != null && !targetLogo.isEmpty() && inFlight.add(flightKey)) {
                        loadCrystalLogoAsync(act, resolved, jioUrl, circlePx, barMemCache, JIO_WHEEL_POOL, new JioLogoReady() {
                            @Override public boolean want() {
                                return isAttachedToWindow() && (key.equals(sv.boundKey) || activeSlotsContainsUrl(key));
                            }
                            private boolean activeSlotsContainsUrl(String k) {
                                for (SlotView s : activeSlots.values()) {
                                    if (k.equals(s.boundKey)) return true;
                                }
                                return false;
                            }
                            @Override public void onBitmap(android.graphics.Bitmap cleanBmp) {
                                for (SlotView s : activeSlots.values()) {
                                    if (key.equals(s.boundKey)) applySlotBitmap(s, cleanBmp, 0);
                                }
                            }
                            @Override public void onDone() {
                                inFlight.remove(flightKey);
                            }
                        });
                    }
                }
            }
            sv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int curSel = keys.size() >= 12 ? wrapIdx(target) : target;
                    int curReal = keys.size() >= 12 ? wrapIdx(slotIndex) : Math.max(0, Math.min(keys.size() - 1, slotIndex));
                    if (curReal != curSel && keys.size() > 1) {
                        stepBy(slotIndex - target, false);
                    } else {
                        tuneAndClose(key);
                    }
                }
            });
            sv.setFocusRing(realIdx == selNow);
        }

        private void applySlotBitmap(SlotView sv, android.graphics.Bitmap bm, int dom) {
            applyCrystalLogo(sv.icon, bm);
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            layoutSlots();
        }

        void layoutSlots() {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0 || keys.isEmpty()) return;
            int center = Math.round(pos);
            int lo = keys.size() >= 12 ? center - MAX_SIDE : Math.max(0, center - MAX_SIDE);
            int hi = keys.size() >= 12 ? center + MAX_SIDE : Math.min(keys.size() - 1, center + MAX_SIDE);

            java.util.Iterator<Map.Entry<Integer, SlotView>> it = activeSlots.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, SlotView> en = it.next();
                int idx = en.getKey();
                if (idx < lo || idx > hi) {
                    SlotView sv = en.getValue();
                    sv.setVisibility(View.GONE);
                    sv.boundKey = null;
                    sv.boundUrl = null;
                    recyclePool.add(sv);
                    it.remove();
                }
            }
            float cx = w * 0.5f;
            float baseTop = h - slotH - Math.round(6 * dens);
            float tw = circlePx * 1.10f;
            float half = Math.max(tw, w / 2f - tw * 0.30f);
            float first = tw * 0.80f, rest = Math.max(tw * 0.20f, (half - first) / 9f);
            float lean = Math.max(-9f, Math.min(9f, -vel * 4f));
            for (int i = lo; i <= hi; i++) {
                SlotView sv = activeSlots.get(i);
                if (sv == null) {
                    if (!recyclePool.isEmpty()) {
                        sv = recyclePool.remove(recyclePool.size() - 1);
                        sv.setVisibility(View.VISIBLE);
                    } else {
                        sv = new SlotView(act);
                        addView(sv, new android.widget.FrameLayout.LayoutParams(slotW, slotH));
                    }
                    activeSlots.put(i, sv);
                }
                if (sv.getLayerType() != View.LAYER_TYPE_HARDWARE) sv.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                bindSlot(sv, i);
                float d = i - pos;
                float a = Math.abs(d);
                float sign = d < 0 ? -1f : 1f;
                float off = first * Math.min(a, 1f) + rest * Math.max(0f, Math.min(9.4f, a - 1f));
                float sc = a < 1f ? 1.10f + (0.80f - 1.10f) * a : Math.max(0.42f, 0.80f - 0.042f * (a - 1f));
                float tx = cx + sign * off - slotW * 0.5f;
                sv.setX(tx);
                sv.setY(baseTop);
                sv.setPivotX(slotW * 0.5f);
                sv.setPivotY(slotH);
                sv.setCameraDistance(tw * 4.5f);
                sv.setScaleX(sc);
                sv.setScaleY(sc);
                float turn = a < 1f ? 30f * a : Math.min(62f, 30f + 11f * (a - 1f));
                sv.setRotationY(-sign * turn + (a < 0.5f ? 0f : lean));
                float edge = a > 9.5f ? Math.max(0f, (10.4f - a) / 0.9f) : 1f;
                float al = (a < 1f ? 1f - 0.08f * a : Math.max(0.45f, 0.92f - 0.05f * (a - 1f))) * edge;
                sv.setAlpha(Math.max(0f, Math.min(1f, al)));
                sv.setZ((11.5f - a) * dens);
            }
        }

        private final android.view.Choreographer.FrameCallback frameCb = new android.view.Choreographer.FrameCallback() {
            @Override public void doFrame(long nanos) {
                if (!animating || dragging || !isAttachedToWindow()) { animating = false; return; }
                float dt = lastNanos == 0 ? 0.016f : Math.min(0.05f, (nanos - lastNanos) / 1e9f);
                lastNanos = nanos;
                final float k = 640f, c = 2f * (float) Math.sqrt(k) * 0.86f;
                int steps = Math.max(1, (int) Math.ceil(dt / 0.008f));
                float h = dt / steps;
                for (int i = 0; i < steps; i++) {
                    float acc = k * (target - pos) - c * vel;
                    vel += acc * h;
                    pos += vel * h;
                }
                layoutSlots();
                if (Math.abs(target - pos) < 0.0008f && Math.abs(vel) < 0.01f) {
                    pos = target;
                    vel = 0f;
                    animating = false;
                    layoutSlots();
                } else {
                    android.view.Choreographer.getInstance().postFrameCallback(this);
                }
            }
        };

        void stepBy(int delta, boolean held) {
            if (keys.isEmpty() || closing) return;
            target += delta;
            if (keys.size() < 12) target = Math.max(0, Math.min(keys.size() - 1, target));
            if (target - pos > 4f) pos = target - 4f;
            if (pos - target > 4f) pos = target + 4f;
            try { if (sBarPosField != null) sBarPosField.setInt(null, wrapIdx(target)); } catch (Throwable ignore) {}
            if (!animating) {
                animating = true;
                lastNanos = 0L;
                android.view.Choreographer.getInstance().postFrameCallback(frameCb);
            }
        }

        @Override protected void onDetachedFromWindow() {
            animating = false;
            if (vt != null) { vt.recycle(); vt = null; }
            try { android.view.Choreographer.getInstance().removeFrameCallback(frameCb); } catch (Throwable ignore) {}
            super.onDetachedFromWindow();
        }

        void tuneAndClose(String key) {
            if (closing) return;
            tuneChannel(act, key);
            close(null);
        }

        void openOn(Activity a) {
            try {
                hideQrSkipBanner();
                ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
                int wheelH = circlePx + Math.round(28 * dens);
                decor.addView(this, new android.widget.FrameLayout.LayoutParams(-1, wheelH, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
                bringToFront();
                if (sBarRefField != null) sBarRefField.set(null, this);
                if (sBarLastActField != null) sBarLastActField.set(null, a);
                if (sBarPosField != null) sBarPosField.setInt(null, wrapIdx(target));
                float slideH = wheelH;
                setTranslationY(slideH);
                animate().translationY(0f).setDuration(160L)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f)).start();
                post(new Runnable() { @Override public void run() { layoutSlots(); } });
            } catch (Throwable ignore) {}
        }

        void close(final Runnable after) {
            if (closing) return;
            closing = true;
            animating = false;
            barPinned = false;
            if (barWatch != null) BAR_H.removeCallbacks(barWatch);
            float slideH = getHeight() > 0 ? getHeight() : (circlePx + Math.round(24 * dens));
            animate().cancel();
            animate().translationY(slideH).setDuration(140L)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator(1.6f))
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            detachImmediate();
                            if (after != null) after.run();
                        }
                    }).start();
        }

        void detachImmediate() {
            animating = false;
            animate().cancel();
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            try {
                if (sBarRefField != null && sBarRefField.get(null) == this) sBarRefField.set(null, null);
            } catch (Throwable ignore) {}
            if (jioWheel == this) jioWheel = null;
        }

        boolean handleKey(Activity a, KeyEvent e) {
            int k = e.getKeyCode();
            int actEv = e.getAction();
            boolean lr = (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT);
            boolean ok = (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER);
            if (lr) {
                if (actEv == KeyEvent.ACTION_DOWN) {
                    int rep = e.getRepeatCount();
                    int st = rep < 5 ? 1 : rep < 15 ? 2 : 4;
                    stepBy(k == KeyEvent.KEYCODE_DPAD_RIGHT ? st : -st, rep > 0);
                }
                return true;
            }
            if (ok) {
                JIO_H.removeCallbacks(singleOkShow);
                if (actEv == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && !keys.isEmpty()) {
                    tuneAndClose(keys.get(wrapIdx(target)));
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_GUIDE || k == KeyEvent.KEYCODE_INFO) {
                if (actEv == KeyEvent.ACTION_UP) close(null);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true;
            }
            return false;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            int actEv = ev.getActionMasked();
            if (actEv == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                dragStartPos = pos;
                dragging = false;
                animating = false;
                vel = 0f;
                if (vt != null) { vt.recycle(); vt = null; }
                vt = android.view.VelocityTracker.obtain();
                vt.addMovement(ev);
            } else if (actEv == MotionEvent.ACTION_MOVE) {
                if (vt != null) vt.addMovement(ev);
                if (Math.abs(ev.getX() - downX) > 12f * dens) {
                    dragging = true;
                    return true;
                }
            } else if (actEv == MotionEvent.ACTION_UP || actEv == MotionEvent.ACTION_CANCEL) {
                if (vt != null) { vt.recycle(); vt = null; }
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int actEv = ev.getActionMasked();
            if (actEv == MotionEvent.ACTION_DOWN) {
                if (vt == null) {
                    vt = android.view.VelocityTracker.obtain();
                    vt.addMovement(ev);
                }
                return true;
            } else if (actEv == MotionEvent.ACTION_MOVE) {
                if (vt != null) vt.addMovement(ev);
                dragging = true;
                pos = dragStartPos - (ev.getX() - downX) / Math.max(40f, slotW * 0.85f);
                if (keys.size() < 12) pos = Math.max(0f, Math.min(keys.size() - 1, pos));
                target = Math.round(pos);
                layoutSlots();
                return true;
            } else if (actEv == MotionEvent.ACTION_UP || actEv == MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    float pxPerSlot = Math.max(40f, slotW * 0.85f);
                    float flingVel = 0f;
                    if (actEv == MotionEvent.ACTION_UP && vt != null) {
                        vt.addMovement(ev);
                        vt.computeCurrentVelocity(1000);
                        flingVel = -vt.getXVelocity() / pxPerSlot;
                    }
                    if (vt != null) { vt.recycle(); vt = null; }
                    dragging = false;
                    if (!keys.isEmpty() && !closing) {
                        vel = Math.max(-28f, Math.min(28f, flingVel));
                        float fly = Math.max(-10f, Math.min(10f, vel * 0.28f));
                        target = Math.round(pos + fly);
                        if (keys.size() < 12) target = Math.max(0, Math.min(keys.size() - 1, target));
                        try { if (sBarPosField != null) sBarPosField.setInt(null, wrapIdx(target)); } catch (Throwable ignore) {}
                        if (!animating) {
                            animating = true;
                            lastNanos = 0L;
                            android.view.Choreographer.getInstance().postFrameCallback(frameCb);
                        }
                    }
                } else {
                    if (vt != null) { vt.recycle(); vt = null; }
                }
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    /** Closes JioTV carousel cleanly when leaving JioTV for another section. */
    public static void closeChannelBarIfOpen() {
        barPinned = false;
        if (barWatch != null) BAR_H.removeCallbacks(barWatch);
        JIO_H.removeCallbacks(singleOkShow);
        if (jioWheel != null) {
            jioWheel.detachImmediate();
        }
        try {
            Class<?> k = Class.forName(P + "ClaudeChannelBar");
            Object curBar = k.getField("bar").get(null);
            if (curBar instanceof View) {
                View bv = (View) curBar;
                if (bv.getParent() instanceof ViewGroup) {
                    ((ViewGroup) bv.getParent()).removeView(bv);
                }
                bv.clearFocus();
                k.getField("bar").set(null, null);
            }
        } catch (Throwable ignore) {}
    }

    public static void toggleBarFromKey(Activity a) {
        JIO_H.removeCallbacks(singleOkShow);
        ClaudeJioBar.hide();
        ClaudeSwipe.downInBar = false;
        doubleTap(a);
    }

    @SuppressWarnings("unchecked")
    public static void doubleTap(Activity a) {
        if (actDead(a)) return;
        if (!prebuilding && (ClaudeHome.showing() || ClaudeYt.showing() || ClaudeSet.showing() || onLoginScreen(a) || ClaudeJioPad.isShowing())) return;
        if (ClaudeSwipe.downInBar && !prebuilding) return;
        startJioLoop(a);
        try {
            if (jioWheel != null && jioWheel.isAttachedToWindow()) {
                jioWheel.close(null);
                return;
            }
            closeChannelBarIfOpen();
            Object u5 = getU5();
            if (u5 == null) return;
            ensureStepReflect(u5);
            Map<String, Object> chMap = (Map<String, Object>) (mU5i1 != null ? mU5i1.invoke(u5) : u5.getClass().getMethod("i1").invoke(u5));
            if (chMap == null || chMap.isEmpty()) {
                if (loggedOut()) {
                    Toast.makeText(a, "Please log in to Jio TV to view channels", Toast.LENGTH_SHORT).show();
                    showJioLogin(a);
                } else {
                    syncJioPlatformAndSubs(a, false);
                    Toast.makeText(a, "Loading Jio TV channels, please wait...", Toast.LENGTH_SHORT).show();
                }
                return;
            }
            long t0 = android.os.SystemClock.uptimeMillis();
            java.util.List<String> keys = sortedKeys(u5, chMap);
            if (keys.isEmpty()) return;
            String curCid = pendingZapKey != null ? pendingZapKey : curCidSafe();
            if (curCid == null && lastItem != null) curCid = extractItemCid(lastItem);
            int startIdx = curCid != null ? Math.max(0, keys.indexOf(curCid)) : 0;
            jioWheel = new JioWheelView(a, u5, chMap, keys, startIdx);
            jioWheel.openOn(a);
            barPinned = true;
            watchBar(a);
            android.util.Log.d("STVDT", "virtual wheel open " + (android.os.SystemClock.uptimeMillis() - t0) + "ms count=" + keys.size());
        } catch (Throwable e) {
            android.util.Log.d("STVLOGIN", "doubleTap " + e);
        }
    }

    /** True while the user has the Jio channel bar open by double tap; it must stay until the next double tap. */
    static volatile boolean barPinned;
    private static final android.os.Handler BAR_H = new android.os.Handler(android.os.Looper.getMainLooper());
    private static Runnable barWatch;

    private static boolean channelBarMissing = false;

    /** Jio rebuilds its player view now and then (channel change, fullscreen); a pinned bar that lost its window is put back. */
    private static void watchBar(final Activity a) {
        if (barWatch != null) BAR_H.removeCallbacks(barWatch);
        barWatch = new Runnable() {
            @Override public void run() {
                if (!barPinned) return;
                if (actDead(a) || ClaudeMode.cur != 0 || ClaudeHome.showing() || ClaudeYt.showing() || !ClaudeLife.visible) {
                    barPinned = false;
                    return;
                }
                if (jioWheel != null) {
                    if (!jioWheel.isAttachedToWindow() || jioWheel.getVisibility() != View.VISIBLE) {
                        jioWheel.detachImmediate();
                        barPinned = false;
                        return;
                    }
                    BAR_H.postDelayed(this, 1000);
                    return;
                }
                if (channelBarMissing) {
                    barPinned = false;
                    return;
                }
                try {
                    Class<?> k = Class.forName(P + "ClaudeChannelBar");
                    Object bar = k.getField("bar").get(null);
                    if (bar == null) {                 // closed by one of its own buttons (Guide, Lock, Mini): respect that
                        barPinned = false;
                        return;
                    }
                    View bv = (View) bar;
                    if (!bv.isAttachedToWindow() || bv.getVisibility() != View.VISIBLE) {
                        if (bv instanceof JioWheelView) {
                            ((JioWheelView) bv).detachImmediate();
                            barPinned = false;
                            return;
                        }
                        Class<?> ma = Class.forName(P + "MainActivity");
                        if (bv.getParent() instanceof ViewGroup) ((ViewGroup) bv.getParent()).removeView(bv);
                        k.getField("bar").set(null, null);
                        keptBar = null;
                        k.getMethod("toggle", ma).invoke(null, a);       // build it again on the current screen
                        android.util.Log.d("STVDT", "pinned bar restored");
                    }
                } catch (ClassNotFoundException cnf) {
                    channelBarMissing = true;
                    barPinned = false;
                    return;
                } catch (Throwable e) {
                    android.util.Log.d("STVDT", "watchBar " + e);
                }
                BAR_H.postDelayed(this, 1000);
            }
        };
        BAR_H.postDelayed(barWatch, 1000);
    }

    private static java.lang.ref.WeakReference<Activity> loginSecAct = new java.lang.ref.WeakReference<Activity>(null);
    private static boolean loginSecApplied = false;

    static boolean isLoginSecureActive() {
        return loginSecApplied;
    }

    private static void syncLoginSecureFlag(final Activity a, final boolean secure) {
        final Activity target = a != null ? a : loginSecAct.get();
        if (target == null || actDead(target)) {
            if (!secure) {
                loginSecApplied = false;
                loginSecAct = new java.lang.ref.WeakReference<Activity>(null);
            }
            return;
        }
        if (secure) {
            loginSecAct = new java.lang.ref.WeakReference<Activity>(target);
            loginSecApplied = true;
            try {
                if ((target.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0) return;
            } catch (Throwable ignore) {}
        } else {
            if (!loginSecApplied || ClaudeForm.showing() || ClaudeSet.hasParentSecure()) return;
            loginSecApplied = false;
            loginSecAct = new java.lang.ref.WeakReference<Activity>(null);
        }
        Runnable r = new Runnable() {
            @Override public void run() {
                if (actDead(target)) return;
                try {
                    if (secure) {
                        target.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                    } else if (!ClaudeForm.showing() && !ClaudeSet.hasParentSecure()) {
                        target.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                    }
                } catch (Throwable ignore) {}
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) r.run();
        else target.runOnUiThread(r);
    }

    static Object getU5Safe() {
        return getU5();
    }

    static boolean actDeadSafe(Activity a) {
        return actDead(a);
    }

    static String getOrCreateJioDeviceIdSafe(android.content.Context c) {
        return getOrCreateJioDeviceId(c);
    }

    static boolean hasActiveLoginScreen(Activity a) {
        if (actDead(a) || ClaudeMode.cur != 0 || ClaudeForm.showing() || ClaudeSet.showing() || ClaudeHome.showing() || ClaudeYt.showing()) {
            return false;
        }
        if (isNativeLoginOpen()) return true;
        if (!loggedOut()) return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - scanT >= 700) {
            scanRes = isLoginScreen(a);
            scanT = now;
        }
        return scanRes;
    }

    static java.util.List<String> collectComposeSavedMobiles(Activity a) {
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        try {
            android.view.View[] host = new android.view.View[1];
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, host);
            if (np == null) return out;
            java.util.LinkedHashSet<Integer> seen = new java.util.LinkedHashSet<Integer>();
            for (int id : ids(np)) {
                if (!seen.add(id)) continue;
                android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(id);
                if (n == null) continue;
                CharSequence t = n.getText();
                if (t == null) t = n.getContentDescription();
                if (t != null) {
                    String s = t.toString().trim();
                    if (s.length() == 10) {
                        boolean digits = true;
                        for (int i = 0; i < 10; i++) {
                            char c = s.charAt(i);
                            if (c < '0' || c > '9') { digits = false; break; }
                        }
                        if (digits && !out.contains(s)) out.add(s);
                    }
                }
                n.recycle();
            }
        } catch (Throwable ignore) {}
        return out;
    }

    /** Side-effect-free cached check for touch pre-filters: never attaches Views during dispatchTouchEvent(ACTION_DOWN). */
    static boolean isLoginScreenNoSync(Activity a) {
        if (ClaudeMode.cur != 0 || ClaudeForm.showing() || ClaudeSet.showing() || ClaudeHome.showing() || ClaudeYt.showing()) {
            return false;
        }
        if (isNativeLoginOpen()) return true;
        if (!loggedOut()) return false;
        return scanRes;
    }

    /** Cached "is the Jio login / OTP screen showing" (shared with loginTouch). */
    public static boolean onLoginScreen(Activity a) {
        if (ClaudeMode.cur != 0 || ClaudeForm.showing() || ClaudeSet.showing() || ClaudeHome.showing() || ClaudeYt.showing()) {
            if (loginSecApplied && !ClaudeForm.showing() && !ClaudeSet.hasParentSecure()) syncLoginSecureFlag(a, false);
            ClaudeJioPad.hide();
            return false;
        }
        if (isNativeLoginOpen()) {
            if (ClaudeJioPad.shouldUseOverlay(a)) {
                syncLoginSecureFlag(a, false);
                ClaudeJioPad.postSync(a);
            } else {
                syncLoginSecureFlag(a, true);
                ClaudeJioPad.postSync(a);
            }
            return true;
        }
        if (!loggedOut()) {
            scanRes = false;
            syncLoginSecureFlag(a, false);
            if (!ClaudeJioPad.isExplicitOpen() && !ClaudeJioPad.isShowing()) ClaudeJioPad.hide();
            return false;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - scanT >= 700) {
            scanRes = isLoginScreen(a);
            scanT = now;
        }
        syncLoginSecureFlag(a, scanRes && !ClaudeJioPad.shouldUseOverlay(a));
        if (scanRes) ClaudeJioPad.postSync(a);
        else if (!ClaudeJioPad.isExplicitOpen() && !ClaudeJioPad.isShowing()) ClaudeJioPad.hide();
        return scanRes;
    }

    private static long scanT;
    private static boolean scanRes;

    private static volatile boolean guideOpenAtDown = false;

    private static volatile java.lang.reflect.Field pgcLastDblField;
    private static volatile boolean pgcLastDblChecked;
    private static boolean swallowPlayerTouch = false;

    /** Prevents PlayerGestureController's 700 ms double-tap detector from swallowing rapid taps on overlays, login pads, or TV Guide. */
    static void clearPgcDoubleTap() {
        try {
            if (!pgcLastDblChecked) {
                pgcLastDblChecked = true;
                pgcLastDblField = Class.forName("com.jio.jioplay.jiotvplustwo.PlayerGestureController").getField("lastDblTime");
            }
            if (pgcLastDblField != null) pgcLastDblField.setLong(null, 0L);
        } catch (Throwable ignored) {}
    }

    public static boolean loginTouch(Activity a, int action, float x, float y) {
        try {
            // Update last input for EVERY touch across the entire app before any early returns (Home, Settings, YouTube, etc.)
            // owner: scrolling felt choppy on the phone. The idle slow-down (animations 4 fps after 3 s, 1 fps after 10 s) was only
            // reset by the first touch (DOWN), so a long scroll / drag was already counted as "idle" and everything redrew slowly.
            // Every touch event (move, up, cancel too) now keeps the animations at full speed.
            ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
            if (ClaudeForm.showing() || ClaudeSet.showing() || ClaudeHome.showing() || ClaudeYt.showing()) {         // our own screens on top: Jio's hidden login screen must not swallow their taps
                clearPgcDoubleTap();
                if (loginSecApplied && !ClaudeForm.showing()) syncLoginSecureFlag(a, false);
                consuming = false;
                touchMoved = false;
                chSwipeArmed = false;
                playerSurfaceTapArmed = false;
                swallowPlayerTouch = false;
                return false;
            }
            if (ClaudeJioPad.isShowing()) {
                clearPgcDoubleTap();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    consuming = false;
                    touchMoved = false;
                    chSwipeArmed = false;
                    playerSurfaceTapArmed = false;
                    swallowPlayerTouch = false;
                }
                return false;
            }
            // JioBar: a gesture that starts on our bottom control bar belongs to the bar's own buttons (never a tap / swipe / single-tap DPAD DOWN)
            if (action == MotionEvent.ACTION_DOWN) jioBarGesture = ClaudeJioBar.isTouchOnBar(x, y);
            if (jioBarGesture) {
                clearPgcDoubleTap();
                if (action == MotionEvent.ACTION_DOWN) swallowPlayerTouch = false;
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) jioBarGesture = false;
                return false;
            }
            if (action == MotionEvent.ACTION_DOWN) consuming = false;
            boolean keepConsuming = consuming;
            // reflection lookup only once per gesture (DOWN), not on every MOVE: kept TV Guide scrolling smooth
            if (action != MotionEvent.ACTION_MOVE) guideOpenAtDown = isTvGuideOpen(getU5());
            if (!keepConsuming && guideOpenAtDown) {
                clearPgcDoubleTap();
                chSwipeArmed = false;
                swallowPlayerTouch = false;
                if (action == MotionEvent.ACTION_DOWN) {
                    touchStartX = x;
                    touchStartY = y;
                    touchStartTime = android.os.SystemClock.uptimeMillis();
                    touchMoved = false;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (Math.abs(x - touchStartX) > 25f || Math.abs(y - touchStartY) > 25f) {
                        touchMoved = true;
                    }
                }
                boolean nativeComposeGuide = isNativeGuideSOpen(getU5());
                // owner 2026-11-28: a tap on a channel row of JioTV's E2 carousel guide tunes that channel;
                // native R1/G Compose TV Guide (U5.S) handles category & channel taps and scrolling itself.
                if (!nativeComposeGuide && action == MotionEvent.ACTION_UP && !touchMoved
                        && Math.abs(x - touchStartX) < 40f && Math.abs(y - touchStartY) < 40f
                        && android.os.SystemClock.uptimeMillis() - touchStartTime <= 650L
                        && ClaudeMode.cur == 0 && guideRowTap(a, x, y)) {
                    touchMoved = false;
                    return true;
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    touchMoved = false;
                    consuming = false;
                }
                return false;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                syncBackHook(a);
                touchStartX = x;
                touchStartY = y;
                touchStartTime = android.os.SystemClock.uptimeMillis();
                touchMoved = false;
                chSwipeArmed = false;
                playerSurfaceTapArmed = false;
                swallowPlayerTouch = false;
                boolean ls = onLoginScreen(a);
                if (ls || homeHold() || jioWindowActive()) clearPgcDoubleTap();
                // Never swallow native ACTION_DOWN if ClaudeJioPad overlay handles login
                consuming = ls && !ClaudeJioPad.isShowing() && !ClaudeJioPad.shouldUseOverlay(a) && hasPadControlAt(a, x, y);
                if (!ls && a != null && ClaudeMode.cur == 0
                        && !ClaudeHome.showing() && !ClaudeSet.showing() && !ClaudeYt.showing() && !ClaudeForm.showing() && !ClaudeJioPad.isShowing()) {
                    int w = a.getWindow().getDecorView().getWidth();
                    float edge = Math.max(40f, w * 0.018f);
                    Object u5 = getU5();
                    boolean browseOrGuide = isTvGuideOpen(u5) || jioWindowActive() || homeHold()
                            || ClaudeSwipe.isJioBrowseOrGuideOpen(a, x, y);
                    boolean hitUi = isTouchInChannelBar(x, y)
                            || ClaudeJioBar.isTouchOnBar(x, y)
                            || isTouchInView(qrSkipBanner, x, y)
                            || isTouchOnCornerGear(a, x, y);
                    chSwipeArmed = !browseOrGuide && !hitUi && x >= edge && x <= w - edge
                            && (isLivePlayerActive(u5) || hasPaywallOrBannerBlock(u5) || (ClaudeMode.cur == 0 && playerState() == 3));   // owner 2026-11-30: a channel that is really playing always gets the new glass bar
                    // owner 2026-11-30: the outer 8% on each side ALWAYS gives the new glass brightness / volume bar on live player, never inside TV Guide / Jio Home rails
                    if (!chSwipeArmed && !browseOrGuide && !hitUi && ClaudeMode.cur == 0 && x >= edge && (x <= w * 0.08f || x >= w * 0.92f)) chSwipeArmed = true;
                    if (!browseOrGuide && !hitUi) {
                        playerSurfaceTapArmed = canShowJioBar(a) || ClaudeJioBar.isShowing() || isChannelBarOpen() || loggedOut();
                    }
                    swallowPlayerTouch = chSwipeArmed || playerSurfaceTapArmed;
                    if (chSwipeArmed) ClaudeLevel.down(x, y, w); else ClaudeLevel.end();
                }
                android.util.Log.d("STVLOGIN", "DOWN login screen=" + ls + " consuming=" + consuming + " tapArmed=" + playerSurfaceTapArmed + " swallow=" + swallowPlayerTouch);
                return consuming || swallowPlayerTouch;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(x - touchStartX);
                float dy = Math.abs(y - touchStartY);
                if (dx > 25f || dy > 25f) {
                    touchMoved = true;
                }
                // JioTV live player: vertical swipe in the left / right 25% = brightness / volume (ClaudeLevel); elsewhere it changes channel
                if (chSwipeArmed && ClaudeMode.cur == 0 && a != null && ClaudeLevel.move(a, x, y, a.getWindow().getDecorView().getHeight())) return true;
                if (ClaudeLevel.active()) return true;
                // When scrolling/moving on browsing screen, NEVER consume: allow Compose 120Hz smooth scroll!
                if (!consuming && !swallowPlayerTouch) return false;
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                boolean wasConsuming = consuming;
                boolean wasSwallow = swallowPlayerTouch;
                consuming = false;
                swallowPlayerTouch = false;
                long now = android.os.SystemClock.uptimeMillis();
                float dx = Math.abs(x - touchStartX);
                float dy = Math.abs(y - touchStartY);
                long dt = now - touchStartTime;
                boolean isTap = !touchMoved && dx < 40f && dy < 40f && dt <= 650;
                if (onLoginScreen(a) || homeHold() || jioWindowActive()) clearPgcDoubleTap();
                if (ClaudeLevel.end()) { chSwipeArmed = false; playerSurfaceTapArmed = false; return true; }          // a brightness / volume swipe ended: no channel change, no tap

                if (wasConsuming) {
                    if (isTap) {
                        loginSeen = now;
                        int d = digitAt(a, x, y);
                        android.util.Log.d("STVLOGIN", "UP login " + x + "," + y + " digit=" + d);
                        if (d >= 0) {
                            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
                            if (isOtpScreen(np)) {
                                if (otpTyped < 6) otpTyped++;
                            } else {
                                if (typed < 10) typed++;
                            }
                            if (a11yTap(a, x, y)) return true;
                            tkey(a, d + 7);
                            return true;
                        }
                        int side = sideOfZero(a, x, y);
                        android.util.Log.d("STVLOGIN", "side of 0 = " + side);
                        if (side != 0) {
                            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
                            if (isOtpScreen(np)) {
                                otpTyped = side < 0 ? 0 : Math.max(0, otpTyped - 1);
                            } else {
                                typed = side < 0 ? 0 : Math.max(0, typed - 1);
                            }
                            idCache = null;
                            if (side < 0) {
                                walkGen++;
                                if (padH != null) padH.removeCallbacksAndMessages(null);
                                if (a11yTap(a, x, y)) return true;
                                if (padPress(a, "CLEAR")) return true;
                                pad(a, 3, 0);
                            } else {
                                if (a11yTap(a, x, y)) return true;
                                if (!padPress(a, "DEL")) pad(a, 3, 2);
                            }
                            return true;
                        }
                        if (padTap(a, x, y)) return true;
                        if (!a11yTap(a, x, y)) nativeTap(a, x, y);
                    }
                    return true;
                }

                // Normal browsing/player screen: handle swipe up/down/left/right on live player to switch channels!
                boolean wasArmed = chSwipeArmed;
                boolean wasPlayerTapArmed = playerSurfaceTapArmed;
                chSwipeArmed = false;
                playerSurfaceTapArmed = false;
                if (wasArmed && a != null && ClaudeMode.cur == 0 && !isTvGuideOpen(getU5())) {
                    float sdx = x - touchStartX;
                    float sdy = y - touchStartY;
                    android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
                    float minSwipe = Math.max(80f, Math.min(dm.widthPixels, dm.heightPixels) * 0.08f);
                    if (dt < 900L) {
                        if (Math.abs(sdy) > minSwipe && Math.abs(sdy) > Math.abs(sdx) * 1.35f) {
                            return stepChannel(a, sdy < 0 ? 1 : -1);
                        }
                        if (Math.abs(sdx) > minSwipe && Math.abs(sdx) > Math.abs(sdy) * 1.35f) {
                            return stepChannel(a, sdx < 0 ? 1 : -1);
                        }
                    }
                }
                if (isTap && wasPlayerTapArmed && a != null && ClaudeMode.cur == 0
                        && !ClaudeHome.showing() && !ClaudeSet.showing() && !ClaudeYt.showing()
                        && !ClaudeForm.showing() && !ClaudeJioPad.isShowing() && !onLoginScreen(a)) {
                    // Cancel Jio Compose player's tap/seekbar and PGC's native double-tap so only our S.TV+ controls appear.
                    clearPgcDoubleTap();
                    if (isChannelBarOpen() && !isTouchInChannelBar(x, y)) {
                        if (jioWheel != null && jioWheel.isAttachedToWindow()) jioWheel.close(null);
                        else closeChannelBarIfOpen();
                        return true;
                    }
                    if (loggedOut() && ClaudeJioPad.shouldUseOverlay(a)) {
                        lastPlayerTapUpAt = 0L;
                        if (playerTapRun != null) JIO_H.removeCallbacks(playerTapRun);
                        ClaudeJioPad.openExplicit(a);
                        return true;
                    }
                    if (lastPlayerTapUpAt > 0L && (now - lastPlayerTapUpAt) <= 340L) {
                        lastPlayerTapUpAt = 0L;
                        if (playerTapRun != null) JIO_H.removeCallbacks(playerTapRun);
                        ClaudeJioBar.hide();
                        doubleTap(a);
                        return true;
                    }
                    lastPlayerTapUpAt = now;
                    if (playerTapRun != null) JIO_H.removeCallbacks(playerTapRun);
                    final Activity fa = a;
                    final long downAt = touchStartTime;
                    playerTapRun = new Runnable() {
                        @Override public void run() {
                            try {
                                if (actDead(fa) || touchStartTime != downAt || ClaudeMode.cur != 0) return;
                                if (ClaudeForm.showing() || ClaudeSet.showing() || ClaudeHome.showing() || ClaudeYt.showing()
                                        || ClaudeJioPad.isShowing() || onLoginScreen(fa) || isTvGuideOpen(getU5())) return;
                                if (ClaudeJioBar.isShowing()) {
                                    ClaudeJioBar.hide();
                                } else {
                                    ClaudeJioBar.show(fa);
                                }
                            } catch (Throwable ignore) {}
                        }
                    };
                    JIO_H.postDelayed(playerTapRun, 280L);
                    return true;
                }
                return wasSwallow;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                consuming = false;
                touchMoved = false;
                chSwipeArmed = false;
                playerSurfaceTapArmed = false;
                swallowPlayerTouch = false;
                return false;
            }
            return consuming || swallowPlayerTouch;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Preserve natural compact phone (<480dp / <600dp) and 540dp TV densities; only normalize extreme screens. */
    public static Context scale(Context base) {
        try {
            android.util.DisplayMetrics dm = base.getResources().getDisplayMetrics();
            int shortPx = Math.min(dm.widthPixels, dm.heightPixels);
            if (shortPx <= 0 || shortPx >= 1500) return base;
            float natDen = dm.density > 0f ? dm.density : (dm.densityDpi > 0 ? dm.densityDpi / 160f : 1f);
            float natShortDp = shortPx / natDen;
            if (natShortDp >= 360f && natShortDp <= 600f) return base;
            float targetDp = natShortDp < 360f ? 360f : 540f;
            android.content.res.Configuration c = new android.content.res.Configuration(base.getResources().getConfiguration());
            c.densityDpi = Math.max(120, Math.round(shortPx * 160f / targetDp));
            return base.createConfigurationContext(c);
        } catch (Throwable e) {
            return base;
        }
    }

    private static long lastSubReloadMs;
    private static String lastRecoveredPaywallCid;

    /**
     * Ensures JioTV sends "androidtv" platform headers matching its ATV credentials instead of "androidtablet",
     * and recovers cleanly from stale/failed subscription state or transient 401 paywall blocks.
     */
    private static volatile boolean syncingSubs;

    public static boolean syncJioPlatformAndSubs(Activity a, boolean forceRefresh) {
        if (syncingSubs) return false;
        syncingSubs = true;
        try {
            Class<?> r9Class = Class.forName("J1.R9");
            Object u5 = null;
            try { u5 = r9Class.getField("a").get(null); } catch (Throwable t) { u5 = r9Class.getField("f2680a").get(null); }
            if (u5 == null) return false;

            boolean fixedPlatform = false;
            try {
                Class<?> cfgCls = Class.forName("com.jio.jioplay.jiotvplustwo.config.AppBuildConfig");
                Field fph = cfgCls.getDeclaredField("platformHeader");
                fph.setAccessible(true);
                Object curHdr = fph.get(null);
                if (!"androidtv".equals(curHdr)) {
                    fph.set(null, "androidtv");
                    fixedPlatform = true;
                    android.util.Log.i("STVSUB", "Synced AppBuildConfig.platformHeader from " + curHdr + " -> androidtv");
                }
            } catch (Throwable ignore) {}
            try {
                Class<?> gjCls = Class.forName("g2.j");
                for (String fn : new String[]{"a", "b"}) {
                    try {
                        Object flow = gjCls.getField(fn).get(null);
                        if (flow != null) {
                            Object v = flow.getClass().getMethod("getValue").invoke(flow);
                            if (!Boolean.TRUE.equals(v)) {
                                flow.getClass().getMethod("j", Object.class).invoke(flow, Boolean.TRUE);
                                android.util.Log.i("STVSUB", "Forced g2.j." + fn + " -> true");
                            }
                        }
                    } catch (Throwable ignoreField) {}
                }
            } catch (Throwable ignore) {}
            try {
                Object dev = u5.getClass().getField("f").get(u5);
                if (dev != null) {
                    Field fb = dev.getClass().getDeclaredField("b");
                    fb.setAccessible(true);
                    Object cur = fb.get(dev);
                    if (!"androidtv".equals(cur)) {
                        fb.set(dev, "androidtv");
                        fixedPlatform = true;
                        android.util.Log.i("STVSUB", "Synced U5.f.b from " + cur + " -> androidtv");
                    }
                }
            } catch (Throwable ignore) {}
            try {
                Object tm = u5.getClass().getField("h").get(u5);
                if (tm != null) {
                    Field fe = tm.getClass().getDeclaredField("e");
                    fe.setAccessible(true);
                    Object cur = fe.get(tm);
                    if (!"androidtv".equals(cur)) {
                        fe.set(tm, "androidtv");
                        fixedPlatform = true;
                    }
                }
            } catch (Throwable ignore) {}

            boolean isLoggedIn = false;
            try {
                Object i2Flow = u5.getClass().getField("i2").get(u5);
                if (i2Flow != null) {
                    isLoggedIn = Boolean.TRUE.equals(i2Flow.getClass().getMethod("getValue").invoke(i2Flow));
                }
            } catch (Throwable ignore) {}
            if (!isLoggedIn) return fixedPlatform;

            // Keep JioTV+ in modern mode (y2.e.a == false) unless the user switched to Classic TV:
            // forcing y2.e.a=true silently suppresses X3 subscription paywalls & EPG sync, leaving dead channel banners.
            String subStateName = "";
            try {
                Object s3Flow = u5.getClass().getField("S3").get(u5);
                if (s3Flow != null) {
                    Object s3Val = s3Flow.getClass().getMethod("getValue").invoke(s3Flow);
                    if (s3Val != null) subStateName = s3Val.getClass().getSimpleName();
                }
            } catch (Throwable ignore) {}

            boolean subMapEmpty = false;
            try {
                Object r3Flow = u5.getClass().getField("R3").get(u5);
                if (r3Flow != null) {
                    Object map = r3Flow.getClass().getMethod("getValue").invoke(r3Flow);
                    if (map instanceof Map) subMapEmpty = ((Map<?, ?>) map).isEmpty();
                }
            } catch (Throwable ignore) {}

            String[] pwInfo = readPaywallInfo(u5);
            String paywallCid = pwInfo != null ? pwInfo[0] : null;
            String paywallName = pwInfo != null ? pwInfo[1] : null;

            long now = android.os.SystemClock.uptimeMillis();
            if (paywallCid != null && !paywallCid.equals(lastRecoveredPaywallCid)) {
                lastRecoveredPaywallCid = paywallCid;
                lastPaywallSeenCid = paywallCid;
                lastPaywallName = paywallName;
                paywallSeenMs = now;
                paywallDismissedCid = null;
            } else if (paywallCid == null) {
                lastRecoveredPaywallCid = null;
            }

            boolean needReload = forceRefresh || fixedPlatform
                    || ((subMapEmpty || "o7".equals(subStateName) || "r7".equals(subStateName)) && !"q7".equals(subStateName));
            if (needReload && (forceRefresh || (now - lastSubReloadMs >= 15000L && (a == null || online(a))))) {
                lastSubReloadMs = now;
                try {
                    Object c4 = u5.getClass().getField("c4").get(u5);
                    if (c4 instanceof java.util.Collection) ((java.util.Collection<?>) c4).clear();
                } catch (Throwable ignore) {}
                try {
                    Object b4 = u5.getClass().getField("b4").get(u5);
                    if (b4 instanceof java.util.Collection) ((java.util.Collection<?>) b4).clear();
                } catch (Throwable ignore) {}
                u5.getClass().getMethod("K2", boolean.class).invoke(u5, true);
                android.util.Log.i("STVSUB", "Triggered U5.K2(true) reload (state=" + subStateName + " empty=" + subMapEmpty + ")");
                return true;
            }
            if (a != null) checkQrPaywallUi(a);
            return fixedPlatform;
        } catch (Throwable e) {
            android.util.Log.d("STVSUB", "syncJioPlatformAndSubs err: " + e);
            return false;
        } finally {
            syncingSubs = false;
        }
    }

    private static Object getU5() {
        try {
            Class<?> r9Class = Class.forName("J1.R9");
            try { return r9Class.getField("a").get(null); } catch (Throwable t) { return r9Class.getField("f2680a").get(null); }
        } catch (Throwable ignore) {
            return null;
        }
    }

    /** Returns true if JioTV's Compose TV Guide drawer/overlay or PlayerGestureController guide flag is active. */
    public static boolean isTvGuideOpen() {
        return isTvGuideOpen(getU5());
    }

    private static boolean isNativeGuideSOpen(Object u5) {
        try {
            if (u5 != null) {
                Object s = u5.getClass().getField("S").get(u5);
                if (s != null && Boolean.TRUE.equals(s.getClass().getMethod("getValue").invoke(s))) return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static boolean isTvGuideOpen(Object u5) {
        try {
            if (ClaudeJioGuide.isShowing()) return true;
        } catch (Throwable ignore) {}
        try {
            if (Class.forName(P + "PlayerGestureController").getField("isTvGuideOpen").getBoolean(null)) return true;
        } catch (Throwable ignore) {}
        try {
            if (u5 != null) {
                Object e2 = u5.getClass().getField("E2").get(u5);
                if (e2 != null && Boolean.TRUE.equals(e2.getClass().getMethod("getValue").invoke(e2))) return true;
            }
        } catch (Throwable ignore) {}
        return isNativeGuideSOpen(u5);
    }

    private static boolean playerSurfaceTapArmed;
    private static long lastPlayerTapUpAt;
    private static Runnable playerTapRun;

    private static boolean isTouchOnCornerGear(Activity a, float x, float y) {
        if (a == null || a.getWindow() == null) return false;
        return findHitCornerGear(a.getWindow().getDecorView(), x, y);
    }

    private static boolean findHitCornerGear(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        if (v instanceof ClaudeCornerGear) return isTouchInView(v, x, y);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                if (findHitCornerGear(g.getChildAt(i), x, y)) return true;
            }
        }
        return false;
    }

    static boolean isTouchInViewPublic(View v, float x, float y) {
        return isTouchInView(v, x, y);
    }

    static boolean isChannelBarOpen() {
        try {
            return Class.forName(P + "ClaudeChannelBar").getField("bar").get(null) != null;
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static boolean isTouchInChannelBar(float x, float y) {
        try {
            Object barObj = Class.forName(P + "ClaudeChannelBar").getField("bar").get(null);
            return barObj instanceof View && isTouchInView((View) barObj, x, y);
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static boolean isTouchInView(View v, float x, float y) {
        if (v == null || v.getParent() == null || v.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return x >= loc[0] && x <= loc[0] + v.getWidth() && y >= loc[1] && y <= loc[1] + v.getHeight();
    }

    private static String extractItemCid(Object item) {
        if (item == null) return null;
        try {
            Object cid = item.getClass().getMethod("getContentId").invoke(item);
            return cid == null ? null : String.valueOf(cid);
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static String extractItemName(Object item) {
        if (item == null) return "";
        for (String m : new String[] {"getChannelName", "getContentTitle", "getTitle", "getName"}) {
            try {
                Object res = item.getClass().getMethod(m).invoke(item);
                if (res != null && !String.valueOf(res).trim().isEmpty()) return String.valueOf(res).trim();
            } catch (Throwable ignoreMethod) {}
        }
        return "";
    }

    private static String[] readPaywallInfo(Object u5) {
        if (u5 == null) return null;
        try {
            Object x3Flow = u5.getClass().getField("X3").get(u5);
            if (x3Flow == null) return null;
            Object pw = x3Flow.getClass().getMethod("getValue").invoke(x3Flow);
            if (pw == null) return null;
            Object item = pw.getClass().getField("a").get(pw);
            if (item == null) return new String[] {"paywall", "", "sub"};
            String cid = extractItemCid(item);
            String nm = extractItemName(item);
            String kind = "sub";
            try {
                Object r6 = pw.getClass().getField("h").get(pw);
                if (r6 != null && "Paused".equalsIgnoreCase(String.valueOf(r6))) kind = "paused";
            } catch (Throwable ignoreReason) {}
            return new String[] {cid == null ? "paywall" : cid, nm, kind};
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static String[] readPaywallOrBannerInfo(Object u5) {
        String[] pw = readPaywallInfo(u5);
        if (pw != null) return pw;
        if (u5 == null) return null;
        // owner 2026-11-28: a reopened channel outside the plan sits on its poster with p3 = NotSubscribed (v6)
        // while r2() still says "live player active", so check the NotSubscribed state first.
        try {
            Object p3Flow = u5.getClass().getField("p3").get(u5);
            Object p3v = p3Flow != null ? p3Flow.getClass().getMethod("getValue").invoke(p3Flow) : null;
            if (p3v != null && "v6".equals(p3v.getClass().getSimpleName())) {
                Object it = null;
                try { it = p3v.getClass().getField("a").get(p3v); } catch (Throwable ignore) {}
                if (it == null) {
                    try { Object vf = u5.getClass().getField("V").get(u5); it = vf.getClass().getMethod("getValue").invoke(vf); } catch (Throwable ignore) {}
                }
                String cid = extractItemCid(it);
                return new String[] {cid == null ? "sub" : cid, extractItemName(it), "sub"};
            }
        } catch (Throwable ignore) {}
        if (isLivePlayerActive(u5)) return null;
        try {
            Object curItem = null;
            try {
                Object vFlow = u5.getClass().getField("V").get(u5);
                if (vFlow != null) curItem = vFlow.getClass().getMethod("getValue").invoke(vFlow);
            } catch (Throwable ignoreItem) {}
            Object p3Val = null;
            try {
                Object p3Flow = u5.getClass().getField("p3").get(u5);
                if (p3Flow != null) p3Val = p3Flow.getClass().getMethod("getValue").invoke(p3Flow);
            } catch (Throwable ignoreP3) {}
            String p3Cls = p3Val != null ? p3Val.getClass().getSimpleName() : "";
            if ("v6".equals(p3Cls)) {
                Object v6Item = null;
                try { v6Item = p3Val.getClass().getField("a").get(p3Val); } catch (Throwable ignore) {}
                Object item = v6Item != null ? v6Item : curItem;
                String cid = extractItemCid(item);
                String nm = extractItemName(item);
                return new String[] {cid == null ? "sub" : cid, nm, "sub"};
            }
            if ("s6".equals(p3Cls)) {
                String cid = extractItemCid(curItem);
                String nm = extractItemName(curItem);
                return new String[] {cid == null ? "unavail" : cid, nm, "unavail"};
            }
            if (!"w6".equals(p3Cls)) {
                Object t3Flow = u5.getClass().getField("t3").get(u5);
                Object t3Val = t3Flow != null ? t3Flow.getClass().getMethod("getValue").invoke(t3Flow) : null;
                if (t3Val != null && "s6".equals(t3Val.getClass().getSimpleName())) {
                    String cid = extractItemCid(curItem);
                    String nm = extractItemName(curItem);
                    return new String[] {cid == null ? "unavail" : cid, nm, "unavail"};
                }
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private static boolean hasActivePaywall(Object u5) {
        return readPaywallInfo(u5) != null;
    }

    private static boolean hasPaywallOrBannerBlock(Object u5) {
        return readPaywallOrBannerInfo(u5) != null;
    }

    private static void clearPaywallState(Object u5) {
        if (u5 != null) {
            try {
                Object x3Flow = u5.getClass().getField("X3").get(u5);
                if (x3Flow != null) x3Flow.getClass().getMethod("j", Object.class).invoke(x3Flow, (Object) null);
            } catch (Throwable ignore) {}
            try { u5.getClass().getMethod("j3").invoke(u5); } catch (Throwable ignore) {}
        }
        lastRecoveredPaywallCid = null;
        lastPaywallSeenCid = null;
        lastPaywallName = null;
        lastPaywallKind = null;
        paywallDismissedCid = null;
        hideQrSkipBanner();
    }

    private static String lastPaywallKind;

    private static int paywallAutoSkips = 0;
    private static String paywallAutoSkippedCid = null;

    private static String stuckCid;
    private static long stuckSince;

    /** Best state of the tracked ExoPlayers: 3 = READY, else the highest other state (1 idle, 2 buffering), 0 = none. */
    static int playerState() {
        int best = 0;
        synchronized (PLAYERS) {
            for (java.lang.ref.WeakReference<Object> w : PLAYERS) {
                Object p = w.get();
                if (p == null) continue;
                try {
                    int st = (Integer) Class.forName("androidx.media3.common.Player").getMethod("getPlaybackState").invoke(p);
                    if (st == 3) return 3;
                    if (st != 4) best = Math.max(best, st);
                } catch (Throwable ignore) {}
            }
        }
        return best;
    }

    /**
     * owner 2026-11-28: some channels outside the plan (e.g. PowerKids TV) never report NotSubscribed: JioTV just keeps
     * the channel poster up while its player never gets READY. After 10 s on the same channel without a READY player,
     * move on in the direction of the last change.
     */
    private static boolean stuckOnPoster(Activity a) {
        if (onLoginScreen(a) || isNativeLoginOpen() || loggedOut()) {
            stuckCid = null;
            return false;
        }
        String cid = null;
        try { Object u5 = getU5(); cid = (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable ignore) {}
        long now = android.os.SystemClock.uptimeMillis();
        boolean fullPlayer = true;      // U5.H5 is false on JioTV+'s own home / Digital TV screens: never jump away from them
        try { Object u5 = getU5(); Object h5 = u5.getClass().getField("H5").get(u5); fullPlayer = !Boolean.FALSE.equals(h5.getClass().getMethod("getValue").invoke(h5)); } catch (Throwable ignore) {}
        if (cid == null || !fullPlayer || playerState() == 3) { stuckCid = null; return false; }
        if (!cid.equals(stuckCid)) { stuckCid = cid; stuckSince = now; return false; }
        if (now - stuckSince < 10000L || paywallAutoSkips >= 15) return false;
        stuckCid = null;
        paywallAutoSkips++;
        int dir = skipDirection(cid);
        android.util.Log.d("STVJIO", "poster-stuck auto-skip #" + paywallAutoSkips + " from " + cid + " (no READY player 10 s) dir=" + dir);
        stepChannel(a, dir);
        return true;
    }

    private static void checkQrPaywallUi(final Activity a) {
        if (actDead(a)) return;
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            a.runOnUiThread(new Runnable() {
                @Override public void run() { checkQrPaywallUi(a); }
            });
            return;
        }
        if (android.os.SystemClock.uptimeMillis() - lastStepMs < 1500L) return;
        if (homeHold() || onLoginScreen(a) || isNativeLoginOpen() || loggedOut()) { hideQrSkipBanner(); return; }
        if (actDead(a) || ClaudeMode.cur != 0 || ClaudeHome.showing() || ClaudeSet.showing() || ClaudeYt.showing() || isTvGuideOpen(getU5())) {
            hideQrSkipBanner();
            return;
        }
        String[] pw = readPaywallOrBannerInfo(getU5());
        if (pw == null && stuckOnPoster(a)) return;
        if (pw == null) {
            lastPaywallSeenCid = null;
            lastPaywallName = null;
            lastPaywallKind = null;
            paywallDismissedCid = null;
            if (playerState() == 3) paywallAutoSkips = 0;          // a channel plays: next paywall may be skipped again
            hideQrSkipBanner();
            return;
        }
        String cid = pw[0], nm = pw[1], kind = pw.length > 2 ? pw[2] : "sub";
        if (cid.equals(paywallDismissedCid)) return;
        long now = android.os.SystemClock.uptimeMillis();
        // owner: JioTV got stuck on a channel outside the plan (it reopens the last one). Skip it by itself.
        if (("sub".equals(kind) || "paused".equals(kind)) && cid.equals(lastPaywallSeenCid) && now - paywallSeenMs >= 1200L
                && !cid.equals(paywallAutoSkippedCid) && paywallAutoSkips < 15) {
            paywallAutoSkippedCid = cid;
            paywallAutoSkips++;
            BAD_CIDS.add(cid);
            int dir = skipDirection(cid);
            android.util.Log.d("STVJIO", "paywall auto-skip #" + paywallAutoSkips + " from " + nm + " (" + cid + ", " + kind + ") dir=" + dir);
            stepChannel(a, dir);
            return;
        }
        if (!cid.equals(lastPaywallSeenCid) || !kind.equals(lastPaywallKind)) {
            lastPaywallSeenCid = cid;
            lastPaywallName = nm;
            lastPaywallKind = kind;
            paywallSeenMs = now;
            return;
        }
        // Brief settle so valid transitioning streams do not flash the non-blocking status + quick-skip banner
        if (now - paywallSeenMs >= 650L) {
            showQrSkipBanner(a, cid, nm != null && !nm.isEmpty() ? nm : lastPaywallName, kind);
        }
    }

    private static void showQrSkipBanner(final Activity a, final String cid, final String chName, final String kind) {
        if (actDead(a)) return;
        a.runOnUiThread(new Runnable() {
            @Override public void run() {
                if (actDead(a) || ClaudeMode.cur != 0) { hideQrSkipBanner(); return; }
                ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
                float dens = a.getResources().getDisplayMetrics().density;
                final String txt;
                if ("paused".equals(kind)) {
                    txt = (chName != null && !chName.isEmpty())
                            ? "Channel paused \u2022 " + chName
                            : "Channel paused by broadcaster";
                } else if ("unavail".equals(kind)) {
                    txt = (chName != null && !chName.isEmpty())
                            ? "Channel unavailable \u2022 " + chName
                            : "Channel stream unavailable right now";
                } else {
                    txt = (chName != null && !chName.isEmpty())
                            ? "Subscription required \u2022 " + chName
                            : "Subscription QR \u2022 Channel requires upgrade";
                }
                if (qrSkipBanner != null && qrSkipBanner.getParent() == decor && qrSkipMsgV != null) {
                    qrSkipMsgV.setText(txt);
                    qrSkipBanner.setVisibility(View.VISIBLE);
                    return;
                }
                hideQrSkipBanner();
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(shape(0xe60b1324, Math.round(24 * dens), Math.max(2, Math.round(1.5f * dens)), 0xccf59e0b));
                row.setPadding(Math.round(14 * dens), Math.round(8 * dens), Math.round(10 * dens), Math.round(8 * dens));
                row.setElevation(38f);

                TextView msg = tv(a, txt, 13f, 0xfffef3c7);
                msg.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                msg.setSingleLine(true);
                msg.setEllipsize(android.text.TextUtils.TruncateAt.END);
                msg.setMaxWidth(Math.max(Math.round(180 * dens), a.getResources().getDisplayMetrics().widthPixels - Math.round(190 * dens)));
                row.addView(msg);
                qrSkipMsgV = msg;

                TextView nextBtn = tv(a, "Next \u23ED", 13f, 0xffffffff);
                nextBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                nextBtn.setBackground(shape(0xff0284c7, Math.round(16 * dens), Math.max(1, Math.round(dens)), 0x9938bdf8));
                nextBtn.setPadding(Math.round(12 * dens), Math.round(6 * dens), Math.round(12 * dens), Math.round(6 * dens));
                nextBtn.setClickable(true);
                nextBtn.setFocusable(true);
                nextBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { stepChannel(a, 1); }
                });
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
                nlp.leftMargin = Math.round(10 * dens);
                row.addView(nextBtn, nlp);

                TextView closeBtn = tv(a, "\u2715", 13f, 0xffcbd5e1);
                closeBtn.setPadding(Math.round(10 * dens), Math.round(6 * dens), Math.round(8 * dens), Math.round(6 * dens));
                closeBtn.setClickable(true);
                closeBtn.setFocusable(true);
                closeBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        paywallDismissedCid = lastPaywallSeenCid != null ? lastPaywallSeenCid : cid;
                        hideQrSkipBanner();
                    }
                });
                row.addView(closeBtn);

                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                        -2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                int wheelLift = (jioWheel != null && jioWheel.isAttachedToWindow())
                        ? (jioWheel.getHeight() > 0 ? jioWheel.getHeight() : Math.round(168 * dens)) + Math.round(16 * dens)
                        : 0;
                lp.bottomMargin = Math.max(wheelLift, Math.max(Math.round(72 * dens), ClaudeCornerGear.side(a) + Math.round(24 * dens)));
                lp.leftMargin = Math.round(14 * dens);
                lp.rightMargin = Math.round(14 * dens);
                decor.addView(row, lp);
                qrSkipBanner = row;
            }
        });
    }

    private static void hideQrSkipBanner() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            JIO_H.post(new Runnable() {
                @Override public void run() { hideQrSkipBanner(); }
            });
            return;
        }
        final View v = qrSkipBanner;
        qrSkipBanner = null;
        qrSkipMsgV = null;
        if (v != null && v.getParent() instanceof ViewGroup) {
            try { ((ViewGroup) v.getParent()).removeView(v); } catch (Throwable ignore) {}
        }
    }

    private static boolean isLivePlayerActive(Object u5) {
        if (u5 == null || isTvGuideOpen(u5)) return false;
        Object h5Val = null;
        try {
            Object v = u5.getClass().getField("v").get(u5);
            Object h5 = u5.getClass().getField("H5").get(u5);
            if (h5 != null) h5Val = h5.getClass().getMethod("getValue").invoke(h5);
            if (v != null && Boolean.TRUE.equals(v.getClass().getMethod("getValue").invoke(v))
                    && Boolean.TRUE.equals(h5Val)) {
                return true;
            }
        } catch (Throwable ignore) {}
        return !Boolean.FALSE.equals(h5Val) && playerState() == 3;
    }

    private static long lastStepMs;
    private static int lastStepDir = 1;
    private static long lastStepDirMs;
    /** Channels found "NotSubscribed" in this session: stepping jumps over them. */
    static final java.util.Set<String> BAD_CIDS = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private static int chanNo(Map<?, ?> chMap, String cid) {
        try {
            Object c = chMap.get(cid);
            Object n = c == null ? null : c.getClass().getMethod("getChannelNumber").invoke(c);
            return n instanceof Integer ? (Integer) n : -1;
        } catch (Throwable t) { return -1; }
    }

    /** Direction of the last channel change: our own step, else previous (U5.g7) vs current channel number. */
    private static int skipDirection(String cid) {
        if (android.os.SystemClock.uptimeMillis() - lastStepDirMs < 60000L) return lastStepDir;
        try {
            Object u5 = getU5();
            Map<?, ?> chMap = (Map<?, ?>) u5.getClass().getMethod("i1").invoke(u5);
            Object prev = u5.getClass().getField("g7").get(u5);
            int pn = prev == null ? -1 : chanNo(chMap, String.valueOf(prev));
            int cn = chanNo(chMap, cid);
            if (pn > 0 && cn > 0 && pn > cn) return -1;
        } catch (Throwable ignore) {}
        return 1;
    }

    /** Tunes JioTV to the channel with this key (same path as stepChannel). */
    public static boolean tuneChannel(Activity a, String key) {
        if (actDead(a) || key == null) return false;
        JIO_H.removeCallbacks(ZAP_COMMIT);
        pendingZapKey = null;
        pendingZapIdx = -1;
        lastStepTuneAt = android.os.SystemClock.uptimeMillis();
        try {
            Object u5 = getU5();
            if (u5 == null) return false;
            Map<?, ?> chMap = (Map<?, ?>) u5.getClass().getMethod("i1").invoke(u5);
            Object ch = chMap == null ? null : chMap.get(key);
            if (ch == null) { android.util.Log.d("STVGUIDE", "tune: no channel " + key); return false; }
            String cur = null;
            try { cur = (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable ignore) {}
            int cn = chanNo(chMap, cur), nn = chanNo(chMap, key);
            lastStepDir = (cn > 0 && nn > 0 && nn < cn) ? -1 : 1;
            lastStepDirMs = android.os.SystemClock.uptimeMillis();
            clearPaywallState(u5);
            Class<?> chCls = Class.forName(P + "models.Channel");
            Object item = u5.getClass().getMethod("b0", String.class, chCls).invoke(null, key, ch);
            if (item == null) return false;
            for (Method m : u5.getClass().getMethods()) {
                if (m.getName().equals("Y1") && m.getParameterTypes().length == 4) {
                    m.invoke(u5, item, null, 0, 0);
                    lastItem = item;
                    try { a.getSharedPreferences("claude_x", Context.MODE_PRIVATE).edit().putString("last_cid", key).apply(); } catch (Throwable ignoreSaveCid) {}
                    replayTries = 0;
                    replayFor = null;
                    paywallAutoSkips = 0;
                    paywallAutoSkippedCid = null;
                    Object nm = chCls.getMethod("getName").invoke(ch);
                    android.util.Log.d("STVGUIDE", "tune " + key + " " + nm + " (from " + cur + ")");
                    if (nm != null) showPlaybackHint(String.valueOf(nm), false);
                    return true;
                }
            }
        } catch (Throwable e) {
            android.util.Log.d("STVGUIDE", "tune err: " + e);
        }
        return false;
    }

    private static java.util.List<String> cachedSortedKeys;
    private static int cachedSortedSize = -1;
    private static Object cachedSortedL7;
    private static Class<?> clsChannel;
    private static Method mChanNo, mChanName, mU5b0, mU5Y1, mU5i1, mU5p3;
    private static int pendingZapIdx = -1;
    private static String pendingZapKey = null;
    private static long lastStepTuneAt = 0L;
    private static java.lang.ref.WeakReference<Activity> pendingZapAct = new java.lang.ref.WeakReference<Activity>(null);
    private static final Runnable ZAP_COMMIT = new Runnable() {
        @Override public void run() {
            Activity act = pendingZapAct.get();
            String key = pendingZapKey;
            pendingZapKey = null;
            if (!actDead(act) && key != null) {
                lastStepTuneAt = android.os.SystemClock.uptimeMillis();
                commitStepTune(act, key);
            }
        }
    };

    private static void ensureStepReflect(Object u5) {
        if (u5 != null && mU5i1 == null) {
            try { mU5i1 = u5.getClass().getMethod("i1"); } catch (Throwable ignore) {}
            try { mU5p3 = u5.getClass().getMethod("p3"); } catch (Throwable ignore) {}
            try {
                clsChannel = Class.forName(P + "models.Channel");
                mChanNo = clsChannel.getMethod("getChannelNumber");
                mChanName = clsChannel.getMethod("getName");
                mU5b0 = u5.getClass().getMethod("b0", String.class, clsChannel);
                for (Method m : u5.getClass().getMethods()) {
                    if (m.getName().equals("Y1") && m.getParameterTypes().length == 4) { mU5Y1 = m; break; }
                }
            } catch (Throwable ignore) {}
        }
    }

    /** Unified Hindi-first sort rank: L*10 + G. L: 0=Hindi, 1=English, 2..12=Regional/Other. G: 1=Ent, 2=Mov, 3=Music, 4=Sports, 5=News, 6=Related. */
    static int unifiedSortRank(String name, String cat, String lang) {
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);
        String l = lang == null ? "" : lang.toLowerCase(java.util.Locale.US);
        String nm = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String pnm = " " + nm.replaceAll("[^a-z0-9+&]+", " ") + " ";
        String both = (c + " " + nm).trim();
        String pboth = " " + both.replaceAll("[^a-z0-9+&]+", " ") + " ";

        // 1. Category G (1=Ent, 2=Mov, 3=Music, 4=Sports, 5=News, 6=Related)
        int G;
        if (both.contains("news") || both.contains("samachar") || both.contains("khabar") || both.contains("aaj tak") || both.contains("abp")
                || both.contains("republic") || both.contains("ndtv") || both.contains("cnn") || both.contains("bbc")
                || both.contains("wion") || both.contains("cnbc") || both.contains("times now") || both.contains("india tv")
                || both.contains("zeenews") || both.contains("zee news") || both.contains("zee business") || both.contains("dd news")
                || both.contains("news18") || both.contains("news 18") || both.contains("tv9") || both.contains("et now")
                || both.contains("mirror now") || both.contains("total tv") || both.contains("bharat24") || both.contains("good news")
                || both.contains("24 taas") || both.contains("24 ghanta") || both.contains("lokmat") || both.contains("majha")
                || both.contains("ananda") || both.contains("asmita") || both.contains("sanjha") || both.contains("business")) G = 5;
        else if (both.contains("sport") || both.contains("cricket") || pboth.contains(" ten ") || both.contains("sony six")
                || both.contains("star sports") || both.contains("euro") || both.contains("dd sports") || both.contains("sports18")
                || both.contains("sony ten") || both.contains("willow") || both.contains("wwe") || both.contains("fifa") || pboth.contains(" f1 ")) G = 4;
        else if (both.contains("movie") || both.contains("cinema") || both.contains("picture") || both.contains("gold")
                || pboth.contains(" max") || both.contains("action") || both.contains("bollywood") || both.contains("classic")
                || both.contains("flix") || pboth.contains(" pix") || both.contains("b4u movies") || both.contains("b4u kadak")
                || both.contains("utv") || both.contains("star gold") || both.contains("zee cinema") || both.contains("colors cineplex")
                || both.contains("filmy") || both.contains("sony wah") || both.contains("goldmines") || both.contains("&xplor")
                || both.contains("talkies") || pboth.contains(" hbo") || pboth.contains(" mn+") || pboth.contains(" mnx")) G = 2;
        else if (both.contains("music") || both.contains("mtv") || both.contains("vh1") || both.contains("9xm")
                || pboth.contains(" 9x ") || both.contains("zing") || both.contains("zoom") || both.contains("mastiii")
                || both.contains("b4u music") || both.contains("showbox") || both.contains("sangeet") || both.contains("jalwa")
                || both.contains("sony mix") || both.contains("tashan") || both.contains("jhakaas")) G = 3;
        else if (both.contains("kid") || both.contains("cartoon") || both.contains("pogo") || both.contains("nick")
                || both.contains("hungama") || both.contains("disney") || both.contains("sonic") || both.contains("chintu")
                || both.contains("chutti") || both.contains("kushi") || both.contains("mrbean") || both.contains("mr bean")
                || both.contains("gubbare") || both.contains("sony yay") || both.contains("discov") || both.contains("nat geo")
                || both.contains("national geo") || both.contains("animal") || both.contains("history") || both.contains("tlc")
                || both.contains("fox life") || both.contains("devot") || both.contains("bhakti") || both.contains("aastha")
                || both.contains("sanskar") || both.contains("satsang") || both.contains("spiritual") || both.contains("religious")
                || both.contains("culture") || both.contains("lifestyle") || both.contains("vedic") || both.contains("vtu")
                || both.contains("swayam") || both.contains("gyandarshan") || both.contains("divya") || both.contains("q tv")
                || both.contains("qtv") || both.contains("info") || both.contains("documentary") || both.contains("infotainment")) G = 6;
        else if (both.contains("entertain") || both.contains("gec") || both.contains("star plus") || both.contains("starplus")
                || both.contains("colors") || both.contains("sony") || both.contains("zee tv") || both.contains("zeetv")
                || both.contains("&tv") || both.contains("& tv") || pboth.contains(" sab ") || both.contains("bharat")
                || both.contains("rishtey") || both.contains("dd national") || both.contains("dangal") || both.contains("shemaroo")
                || both.contains("comedy") || both.contains("drama") || both.contains("big magic") || both.contains("anmol")
                || both.contains("utsav") || both.contains("ishara") || both.contains("bindass") || pboth.contains(" set ")) G = 1;
        else G = 6;

        // 2. Language L (0=Hindi, 1=English, 2..12=Regional/Other)
        String reg = (l + " " + c + " " + pnm).trim();
        boolean explicitHindi = "hindi".equals(l) || l.contains("hindi");
        int L = -1;
        if (!explicitHindi && (reg.contains("punjab") || reg.contains("bhojpuri") || reg.contains("haryanvi")
                || reg.contains(" ptc") || reg.contains("9x tashan") || reg.contains("tashan") || reg.contains("mh1")
                || reg.contains("dabangg") || reg.contains("anjan") || reg.contains("big ganga"))) L = 2;
        else if (reg.contains("marathi") || reg.contains("24 taas") || reg.contains("lokmat") || reg.contains("majha")
                || reg.contains("pravah") || reg.contains("jhakaas") || reg.contains("sahyadri") || reg.contains("zee talkies")
                || reg.contains("zee yuva")) L = 3;
        else if (reg.contains("gujarati") || reg.contains("asmita") || reg.contains("sandesh") || reg.contains("gstv")
                || reg.contains("dd girnar")) L = 4;
        else if (reg.contains("bengali") || reg.contains("bangla") || reg.contains("24 ghanta") || reg.contains("ananda")
                || reg.contains("jalsha") || reg.contains("aakash aath") || reg.contains("ruposhi")) L = 5;
        else if (reg.contains("odia") || reg.contains("oriya") || reg.contains("sarthak") || reg.contains("tarang")
                || reg.contains(" otv") || reg.contains("kanak") || reg.contains("prameya") || reg.contains("kalinga")) L = 6;
        else if (reg.contains("tamil") || reg.contains("sun tv") || reg.contains("sun music") || reg.contains("sun news")
                || reg.contains("kalaignar") || reg.contains("kalignar") || reg.contains("jaya ") || reg.contains("raj tv")
                || reg.contains("puthiya") || reg.contains("polimer") || reg.contains("thanthi") || reg.contains("star vijay")
                || reg.contains("chutti") || reg.contains("adithya") || reg.contains(" ktv") || reg.contains("podhigai")) L = 7;
        else if (reg.contains("telugu") || reg.contains("gemini") || reg.contains("star maa") || reg.contains(" maa ")
                || reg.contains("etv ") || reg.contains("sakshi") || reg.contains("kushi") || reg.contains("saptagiri")) L = 8;
        else if (reg.contains("kannada") || reg.contains("udaya") || reg.contains("suvarna") || reg.contains("public tv")
                || reg.contains("chintu") || reg.contains("kasthuri") || reg.contains("chandana")) L = 9;
        else if (reg.contains("malayalam") || reg.contains("asianet") || reg.contains("mazhavil") || reg.contains("surya")
                || reg.contains("kairali") || reg.contains("amrita") || reg.contains("manorama") || reg.contains("mathrubhumi")
                || reg.contains("flowers") || reg.contains("keralam") || reg.contains("kochu")) L = 10;
        else if (reg.contains("urdu") || reg.contains("assam") || reg.contains("kashmiri") || reg.contains("sindhi")
                || reg.contains("manipuri") || reg.contains("konkani") || reg.contains("regional")
                || reg.contains("pakistan") || nm.startsWith("pk:") || nm.startsWith("pk |")) L = 11;

        if (L < 0) {
            boolean hindiForce = l.contains("hindi") || c.contains("hindi")
                    || pnm.contains(" hindi") || pnm.contains(" bharat") || pnm.contains(" hindustan") || pnm.contains(" awaaz")
                    || pnm.contains(" news18 india") || pnm.contains(" news18 up") || pnm.contains(" news18 mp") || pnm.contains(" news18 bihar") || pnm.contains(" news18 rajasthan")
                    || pnm.contains(" zee bihar") || pnm.contains(" zee up") || pnm.contains(" zee mp") || pnm.contains(" zee rajasthan")
                    || pnm.contains(" abp ganga") || pnm.contains(" star sports first") || pnm.contains(" star sports 3")
                    || pnm.contains(" sony ten 3") || pnm.contains(" sports ten 3") || pnm.contains(" sports18 khel") || pnm.contains(" dd sports")
                    || pnm.contains(" republic bharat") || pnm.contains(" tv9 bharatvarsh") || pnm.contains(" ndtv india")
                    || pnm.contains(" aaj tak") || pnm.contains(" abp news") || pnm.contains(" india tv") || pnm.contains(" zee news")
                    || pnm.contains(" zee business") || pnm.contains(" good news today") || pnm.contains(" dd news")
                    || pnm.contains(" star plus") || pnm.contains(" starplus") || pnm.contains(" zee tv") || pnm.contains(" zeetv")
                    || pnm.contains(" sony sab") || pnm.contains(" sony pal") || pnm.contains(" &tv") || pnm.contains(" & tv")
                    || pnm.contains(" dangal") || pnm.contains(" dd national") || pnm.contains(" rishtey") || pnm.contains(" star utsav")
                    || pnm.contains(" zee anmol") || pnm.contains(" shemaroo") || pnm.contains(" star gold") || pnm.contains(" sony max")
                    || pnm.contains(" zee cinema") || pnm.contains(" colors cineplex") || pnm.contains(" &pictures") || pnm.contains(" &xplor")
                    || pnm.contains(" sony wah") || pnm.contains(" zee action") || pnm.contains(" zee classic") || pnm.contains(" zee bollywood")
                    || pnm.contains(" utv movies") || pnm.contains(" b4u") || pnm.contains(" goldmines") || pnm.contains(" 9xm")
                    || pnm.contains(" mtv") || pnm.contains(" zoom") || pnm.contains(" mastiii") || pnm.contains(" zing")
                    || pnm.contains(" sony mix") || pnm.contains(" 9x jalwa") || pnm.contains(" showbox");
            if (hindiForce) {
                L = 0;
            } else {
                boolean eng = l.contains("english") || c.contains("english") || nm.startsWith("en:") || nm.startsWith("uk:") || nm.startsWith("us:")
                        || pnm.contains(" hbo") || pnm.contains(" star movies") || pnm.contains(" sony pix") || pnm.contains(" movies now")
                        || pnm.contains(" mn+") || pnm.contains(" mnx") || pnm.contains(" &flix") || pnm.contains(" &prive")
                        || pnm.contains(" romedy") || pnm.contains(" zee cafe") || pnm.contains(" comedy central") || pnm.contains(" colors infinity")
                        || pnm.contains(" axn") || pnm.contains(" star world") || pnm.contains(" cnn") || pnm.contains(" bbc")
                        || pnm.contains(" wion") || pnm.contains(" cnbc tv18") || pnm.contains(" et now") || pnm.contains(" mirror now")
                        || pnm.contains(" times now") || pnm.contains(" ndtv 24x7") || pnm.contains(" india today") || pnm.contains(" republic tv")
                        || pnm.contains(" news9") || pnm.contains(" vh1") || pnm.contains(" willow") || pnm.contains(" euro")
                        || pnm.contains(" star sports select") || pnm.contains(" sony ten 1") || pnm.contains(" sony ten 2") || pnm.contains(" sony ten 5");
                if (eng) L = 1;
                else if (l.isEmpty()) L = (G <= 5) ? 0 : 12;
                else L = 12;
            }
        }
        return L * 10 + G;
    }

    /** Unified Hindi-first category rank (1..7) for compatibility. */
    static int unifiedCategoryRank(String name, String cat, String lang) {
        int sr = unifiedSortRank(name, cat, lang);
        return sr >= 20 ? 7 : (sr % 10);
    }

    static int jioSortRank(Object ch, String chName) {
        String cat = "";
        String lang = "";
        if (ch != null) {
            for (String m : new String[]{"getGenres", "getGenre", "getCategory", "getChannelCategoryName", "getChannelCategory"}) {
                try {
                    Object o = ch.getClass().getMethod(m).invoke(ch);
                    if (o != null) {
                        String s;
                        if (o instanceof java.util.Collection) {
                            StringBuilder sb = new StringBuilder();
                            for (Object it : (java.util.Collection<?>) o) {
                                if (it != null) { if (sb.length() > 0) sb.append(' '); sb.append(it); }
                            }
                            s = sb.toString();
                        } else if (o instanceof Object[]) {
                            s = java.util.Arrays.toString((Object[]) o);
                        } else {
                            s = String.valueOf(o);
                        }
                        s = s.trim().toLowerCase(java.util.Locale.US);
                        if (!s.isEmpty() && !s.equals("null") && !s.equals("[]")) { cat = s; break; }
                    }
                } catch (Throwable ignore) {}
            }
            for (String m : new String[]{"getLanguage", "getChannelLanguage"}) {
                try {
                    Object o = ch.getClass().getMethod(m).invoke(ch);
                    if (o != null) {
                        String s = String.valueOf(o).trim().toLowerCase(java.util.Locale.US);
                        if (!s.isEmpty() && !s.equals("null")) { lang = s; break; }
                    }
                } catch (Throwable ignore) {}
            }
        }
        return unifiedSortRank(chName, cat, lang);
    }

    /** Strict category rank: 1=Entertainment, 2=Movies, 3=Music, 4=Sports, 5=News, 6=Kids/Info/Devotional, 7=Regional. */
    static int jioCategoryRank(Object ch, String chName) {
        int sr = jioSortRank(ch, chName);
        return sr >= 20 ? 7 : (sr % 10);
    }

    static int flagshipPriority(int g, String name) {
        String nm = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (g == 1) {
            if (nm.contains("star plus") || nm.contains("starplus")) return 1;
            if (nm.contains("zee tv") || nm.contains("zeetv")) return 2;
            if (nm.contains("sony sab") || nm.contains("sab tv")) return 3;
            if (nm.contains("sony") && (nm.contains("set") || nm.contains("entertainment") || nm.contains("hd") || nm.equals("sony"))) return 4;
            if (nm.contains("colors") && !nm.contains("cineplex")) return 5;
            if (nm.contains("&tv") || nm.contains("& tv")) return 6;
            if (nm.contains("star bharat")) return 7;
            if (nm.contains("dangal")) return 8;
            if (nm.contains("dd national")) return 9;
            if (nm.contains("sony pal") || nm.contains("rishtey") || nm.contains("star utsav") || nm.contains("anmol") || nm.contains("shemaroo")) return 10;
        } else if (g == 2) {
            if (nm.contains("star gold")) return 1;
            if (nm.contains("sony max")) return 2;
            if (nm.contains("zee cinema")) return 3;
            if (nm.contains("colors cineplex")) return 4;
            if (nm.contains("&pictures") || nm.contains("& pictures")) return 5;
            if (nm.contains("&xplor")) return 6;
            if (nm.contains("sony wah")) return 7;
            if (nm.contains("zee action")) return 8;
            if (nm.contains("zee classic")) return 9;
            if (nm.contains("zee bollywood")) return 10;
            if (nm.contains("utv movies")) return 11;
            if (nm.contains("b4u movies") || nm.contains("b4u kadak") || nm.contains("goldmines")) return 12;
        } else if (g == 3) {
            if (nm.contains("9xm")) return 1;
            if (nm.contains("mtv")) return 2;
            if (nm.contains("zoom")) return 3;
            if (nm.contains("mastiii")) return 4;
            if (nm.contains("zing")) return 5;
            if (nm.contains("b4u music")) return 6;
            if (nm.contains("sony mix")) return 7;
            if (nm.contains("9x jalwa")) return 8;
            if (nm.contains("showbox")) return 9;
        } else if (g == 4) {
            if (nm.contains("star sports 1 hindi")) return 1;
            if (nm.contains("star sports 2 hindi")) return 2;
            if (nm.contains("star sports first")) return 3;
            if (nm.contains("star sports 3")) return 4;
            if (nm.contains("ten 3")) return 5;
            if (nm.contains("sports18 1 hindi")) return 6;
            if (nm.contains("sports18 khel")) return 7;
            if (nm.contains("dd sports")) return 8;
        } else if (g == 5) {
            if (nm.contains("aaj tak")) return 1;
            if (nm.contains("abp news")) return 2;
            if (nm.contains("india tv")) return 3;
            if (nm.contains("zee news") || nm.contains("zeenews")) return 4;
            if (nm.contains("ndtv india")) return 5;
            if (nm.contains("news18 india")) return 6;
            if (nm.contains("republic bharat")) return 7;
            if (nm.contains("tv9 bharatvarsh")) return 8;
            if (nm.contains("news24")) return 9;
            if (nm.contains("zee business")) return 10;
            if (nm.contains("cnbc awaaz")) return 11;
            if (nm.contains("good news today")) return 12;
            if (nm.contains("dd news")) return 13;
        }
        return 50;
    }

    static int flagshipGecPriority(String name) { return flagshipPriority(1, name); }

    static java.util.List<String> sortedKeys(Object u5, final Map<String, Object> chMap) {
        ensureStepReflect(u5);
        Object l7 = null;
        try { l7 = u5.getClass().getField("l7").get(u5); } catch (Throwable ignore) {}
        int sz = chMap.size();
        if (cachedSortedKeys != null && !cachedSortedKeys.isEmpty() && cachedSortedSize == sz && l7 == cachedSortedL7 && mChanName != null) {
            return cachedSortedKeys;
        }
        java.util.List<String> keys = new java.util.ArrayList<String>(sz);
        final java.util.HashMap<String, Integer> ranks = new java.util.HashMap<String, Integer>(sz);
        final java.util.HashMap<String, Integer> prio = new java.util.HashMap<String, Integer>(sz);
        final java.util.HashMap<String, Integer> nums = new java.util.HashMap<String, Integer>(sz);
        final java.util.HashMap<String, String> names = new java.util.HashMap<String, String>(sz);
        for (String k : chMap.keySet()) {
            Object c = chMap.get(k);
            String nm = safeJioChannelName(c, mChanName);
            if (!isValidJioChannel(k, c, nm)) continue;
            keys.add(k);
            int num = Integer.MAX_VALUE;
            try {
                Object n = (c != null && mChanNo != null) ? mChanNo.invoke(c) : null;
                if (n instanceof Integer) num = (Integer) n;
            } catch (Throwable ignore) {}
            nums.put(k, num);
            names.put(k, nm);
            int rk = jioSortRank(c, nm);
            ranks.put(k, rk);
            prio.put(k, flagshipPriority(rk % 10, nm));
        }
        java.util.Collections.sort(keys, new java.util.Comparator<String>() {
            @Override public int compare(String k1, String k2) {
                int r1 = ranks.get(k1), r2 = ranks.get(k2);
                if (r1 != r2) return Integer.compare(r1, r2);
                int g1 = prio.get(k1), g2 = prio.get(k2);
                if (g1 != g2) return Integer.compare(g1, g2);
                int i1 = nums.get(k1), i2 = nums.get(k2);
                if (i1 != i2) return Integer.compare(i1, i2);
                return names.get(k1).compareToIgnoreCase(names.get(k2));
            }
        });
        cachedSortedKeys = keys;
        cachedSortedSize = sz;
        cachedSortedL7 = l7;
        return keys;
    }

    private static boolean commitStepTune(Activity a, String nextKey) {
        try {
            Object u5 = getU5();
            if (u5 == null) return false;
            ensureStepReflect(u5);
            @SuppressWarnings("unchecked")
            Map<String, Object> chMap = (Map<String, Object>) (mU5i1 != null ? mU5i1.invoke(u5) : u5.getClass().getMethod("i1").invoke(u5));
            if (chMap == null) return false;
            Object ch = chMap.get(nextKey);
            if (ch == null || mU5b0 == null || mU5Y1 == null) return false;
            clearPaywallState(u5);
            Object item = mU5b0.invoke(null, nextKey, ch);
            if (item == null) return false;
            mU5Y1.invoke(u5, item, null, 0, 0);
            lastItem = item;
            try { a.getSharedPreferences("claude_x", Context.MODE_PRIVATE).edit().putString("last_cid", nextKey).apply(); } catch (Throwable ignoreSaveCid) {}
            replayTries = 0;
            replayFor = null;
            return true;
        } catch (Throwable e) {
            android.util.Log.d("STVCH", "commitStepTune err: " + e);
            return false;
        }
    }

    /** Switches JioTV live channel up (+1) or down (-1) using cached sorted keys + rapid zap coalescing. */
    public static boolean stepChannel(final Activity a, int dir) {
        if (actDead(a)) return false;
        long nowStep = android.os.SystemClock.uptimeMillis();
        if (nowStep - lastStepMs < 55L) return true;
        lastStepMs = nowStep;
        final int step = dir >= 0 ? 1 : -1;
        try {
            Object u5 = getU5();
            if (u5 == null) return false;
            ensureStepReflect(u5);
            @SuppressWarnings("unchecked")
            final Map<String, Object> chMap = (Map<String, Object>) (mU5i1 != null ? mU5i1.invoke(u5) : u5.getClass().getMethod("i1").invoke(u5));
            if (chMap == null || chMap.isEmpty()) return false;
            java.util.List<String> keys = sortedKeys(u5, chMap);
            if (keys.isEmpty()) return false;
            int idx = -1;
            if (pendingZapKey != null && pendingZapIdx >= 0 && pendingZapIdx < keys.size() && pendingZapKey.equals(keys.get(pendingZapIdx))) {
                idx = pendingZapIdx;
            } else {
                String curCid = null;
                try { curCid = (String) (mU5p3 != null ? mU5p3.invoke(u5) : u5.getClass().getMethod("p3").invoke(u5)); } catch (Throwable ignore) {}
                if (curCid == null && lastItem != null) {
                    try { curCid = (String) lastItem.getClass().getMethod("getContentId").invoke(lastItem); } catch (Throwable ignore) {}
                }
                if (curCid != null) idx = keys.indexOf(curCid);
            }
            int nextIdx = idx < 0 ? (step > 0 ? 0 : keys.size() - 1) : (idx + step + keys.size()) % keys.size();
            for (int g = 0; g < keys.size() && BAD_CIDS.contains(keys.get(nextIdx)); g++) {
                nextIdx = (nextIdx + step + keys.size()) % keys.size();   // jump over channels known to be outside the plan
            }
            guideMarkMs = 0L;   // swipe / auto-skip: not a channel picked from the guide
            lastStepDir = step;
            lastStepDirMs = nowStep;
            String nextKey = keys.get(nextIdx);
            Object ch = chMap.get(nextKey);
            if (ch == null) return false;
            try {
                Object nm = mChanName != null ? mChanName.invoke(ch) : ch.getClass().getMethod("getName").invoke(ch);
                if (nm != null) showPlaybackHint(String.valueOf(nm), false);
            } catch (Throwable ignore) {}
            JIO_H.removeCallbacks(ZAP_COMMIT);
            if (nowStep - lastStepTuneAt >= 380L) {
                pendingZapIdx = nextIdx;
                pendingZapKey = null;
                lastStepTuneAt = nowStep;
                return commitStepTune(a, nextKey);
            }
            pendingZapIdx = nextIdx;
            pendingZapKey = nextKey;
            pendingZapAct = new java.lang.ref.WeakReference<Activity>(a);
            JIO_H.postDelayed(ZAP_COMMIT, 220L);
            return true;
        } catch (Throwable e) {
            android.util.Log.d("STVCH", "stepChannel err: " + e);
        }
        return false;
    }

    private static boolean hasOpenModalDialog() {
        try {
            Object d = Class.forName(P + "ClaudeSettings").getField("dlg").get(null);
            if (d instanceof Dialog && ((Dialog) d).isShowing()) return true;
        } catch (Throwable ignore) {}
        return false;
    }

    /** Last time JioTV's guide / category window was seen open (0 = closed by Back, so the next Back goes home). */
    static long guideSeenMs;
    /** Set when JioTV's panel / guide / category window was shown; a later channel change means "picked from the guide". */
    static long guideMarkMs;
    static String guideMarkCid;

    /** JioTV's own bottom panel was last shown by our tap at this time. */
    static long lastPanelMs;
    /** JioTV's category window (opened from its panel) is believed open while the channel stays this one. */
    static String jioWindowCid;
    static long jioWindowMs;

    static String curCidSafe() {
        try { Object u5 = getU5(); return (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable t) { return null; }
    }

    static boolean jioWindowActive() {
        if (jioWindowCid == null) return false;
        String c = curCidSafe();
        if (c == null || !c.equals(jioWindowCid) || android.os.SystemClock.uptimeMillis() - jioWindowMs > 5L * 60_000L) {
            if (c != null && !c.equals(jioWindowCid)) markGuideFrom(jioWindowCid);   // a channel was picked in the window
            jioWindowCid = null;
            return false;
        }
        return true;
    }

    static void markGuideFrom(String cid) {
        guideMarkCid = cid;
        guideMarkMs = android.os.SystemClock.uptimeMillis();
    }

    static void markGuide() {
        try {
            String cid = (String) getU5().getClass().getMethod("p3").invoke(getU5());
            if (guideMarkMs == 0L || guideMarkCid == null) guideMarkCid = cid;
            guideMarkMs = android.os.SystemClock.uptimeMillis();
        } catch (Throwable ignore) {}
    }

    /** Runs JioTV's own first enabled androidx back callback (the one that minimises the player). Returns its class or null. */
    static String runJioBackCallback(Activity a) {
        try {
            Object disp = a.getClass().getMethod("getOnBackPressedDispatcher").invoke(a);
            java.util.List<Object> cbs = null;
            for (java.lang.reflect.Field g : disp.getClass().getDeclaredFields()) {
                g.setAccessible(true);
                Object v = g.get(disp);
                if (v instanceof java.util.Collection && !((java.util.Collection<?>) v).isEmpty()) { cbs = new java.util.ArrayList<Object>((java.util.Collection<?>) v); break; }
            }
            if (cbs == null) return null;
            for (Object cb : cbs) {
                Class<?> base = cb.getClass().getSuperclass();
                java.lang.reflect.Field en = null;
                for (java.lang.reflect.Field bf : base.getDeclaredFields()) if (bf.getType() == boolean.class) { en = bf; break; }
                if (en == null) continue;
                en.setAccessible(true);
                if (!en.getBoolean(cb)) continue;
                for (java.lang.reflect.Method bm : base.getDeclaredMethods()) {
                    if (java.lang.reflect.Modifier.isAbstract(bm.getModifiers()) && bm.getParameterTypes().length == 0 && bm.getReturnType() == void.class) {
                        bm.setAccessible(true);
                        bm.invoke(cb);
                        return cb.getClass().getName();
                    }
                }
                return null;
            }
        } catch (Throwable t) {
            android.util.Log.d("STVGUIDE", "jio back callback err " + t);
        }
        return null;
    }

    private static boolean jioBarGesture;

    /** Home button of ClaudeJioBar: the plain-player tail of handleJioBack (pause Jio, show our home wheel). */
    static void jioBarHome(Activity a) {
        if (a == null) return;
        clearNumericChannelEntry();
        syncLoginSecureFlag(a, false);
        hideQrSkipBanner();
        pauseTrackedPlayers();
        syncBackHook(a, false);
        ClaudeHome.show(a);
    }

    static boolean handleJioBack(Activity a) {
        if (a == null) return false;
        android.util.Log.d("STVGUIDE", "handleJioBack: jioWindowCid=" + jioWindowCid + " cur=" + curCidSafe() + " guideMarkCid=" + guideMarkCid + " markMs=" + guideMarkMs);
        if (ClaudeForm.showing()) { ClaudeForm.closeCurrent(); return true; }
        if (ClaudeSet.showing()) { ClaudeSet.back(a); return true; }
        if (ClaudeYt.showing() || ClaudeMode.cur != 0 || ClaudeHome.showing()) {
            return ClaudeHome.backPressed(a);
        }
        if (jioWheel != null && jioWheel.isAttachedToWindow()) {
            JIO_H.removeCallbacks(singleOkShow);
            jioWheel.close(null);
            return true;
        }
        if (ClaudeJioBar.isShowing()) {
            ClaudeJioBar.hide();
            return true;
        }
        Object u5 = getU5();
        // owner 2026-11-28: an open guide is closed first (it used to be checked after the channel bar)
        if (isTvGuideOpen(u5)) {
            guideSeenMs = 0L;
            if (ClaudeJioGuide.dismissIfShowing()) {
                android.util.Log.d("STVGUIDE", "back: claude guide closed");
                return true;
            }
            if (isNativeGuideSOpen(u5)) {
                try {
                    u5.getClass().getMethod("c2").invoke(u5);
                    android.util.Log.d("STVGUIDE", "back: native guide closed via c2");
                    return true;
                } catch (Throwable ignore) {}
            }
            try {
                Class.forName(P + "PlayerGestureController").getField("isTvGuideOpen").setBoolean(null, false);
                u5.getClass().getMethod("e2", boolean.class).invoke(u5, false);
            } catch (Throwable ignore) {}
            android.util.Log.d("STVGUIDE", "back: guide closed");
            return true;
        }
        try {
            Object bar = Class.forName(P + "ClaudeChannelBar").getField("bar").get(null);
            if (bar != null) {
                toggleBarFromKey(a);
                return true;
            }
        } catch (Throwable ignore) {}
        if (ClaudeJioPad.handleBack(a)) {
            cancelPromptLogin();
            return true;
        }
        if (isNativeLoginOpen()) {
            cancelPromptLogin();
            closeNativeLogin(a);
            if (!loggedOut() && playerState() == 3) return true;
            hideQrSkipBanner();
            pauseTrackedPlayers();
            syncBackHook(a, false);
            ClaudeHome.show(a);
            return true;
        }
        // owner 2026-11-28: watching a channel picked in JioTV's guide, Back returns to JioTV's own previous screen
        // (its back callback: guide / category window), not straight to our home
        // Only when the current channel was picked from JioTV's panel / guide / category window (a channel change after
        // guideMarkMs that was not our swipe / skip). Back from the plain live player still goes straight home.
        if (jioWindowActive()) {          // JioTV's category window is open: Back closes it (JioTV's own back), not our home
            jioWindowCid = null;
            String r = runJioBackCallback(a);
            android.util.Log.d("STVGUIDE", "back: jio window -> jio back callback " + r);
            if (r != null) return true;
        }
        String curCid = null;
        try { curCid = (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable ignore) {}
        boolean fromGuide = guideMarkMs > 0L && curCid != null && guideMarkCid != null && !curCid.equals(guideMarkCid)
                && android.os.SystemClock.uptimeMillis() - guideMarkMs < 30L * 60_000L;
        guideMarkMs = 0L;
        guideMarkCid = null;
        if (fromGuide) {
            String r = runJioBackCallback(a);
            android.util.Log.d("STVGUIDE", "back: from guide -> jio back callback " + r + " cid=" + curCid);
            if (r != null) return true;
        }
        try {
            Class<?> pgc = Class.forName(P + "PlayerGestureController");
            boolean guideOpen = pgc.getField("isTvGuideOpen").getBoolean(null);
            if (!guideOpen && u5 != null) {
                Object e2 = u5.getClass().getField("E2").get(u5);
                if (e2 != null && Boolean.TRUE.equals(e2.getClass().getMethod("getValue").invoke(e2))) guideOpen = true;
            }
            if (guideOpen) {
                pgc.getField("isTvGuideOpen").setBoolean(null, false);
                if (u5 != null) u5.getClass().getMethod("e2", boolean.class).invoke(u5, false);
                return true;
            }
        } catch (Throwable ignore) {}
        if (hasActivePaywall(u5)) {
            clearPaywallState(u5);
            return true;
        }
        cancelPromptLogin();
        syncLoginSecureFlag(a, false);
        hideQrSkipBanner();
        pauseTrackedPlayers();
        syncBackHook(a, false);
        ClaudeHome.show(a);
        return true;
    }

    /** Opens JioTV's own Compose TV Guide (EPG grid over live video, as in JioTV+ "Digital TV"). */
    public static boolean openJioEpg(Activity a) {
        if (actDead(a)) return false;
        try {
            Object u5 = getU5();
            if (u5 == null) return false;
            if (isTvGuideOpen(u5)) return true;
            a.getClass().getMethod("toggleTvGuideCustom").invoke(a);
            android.util.Log.d("STVGUIDE", "open via=menu-epg ok=" + isTvGuideOpen(getU5())); markGuide();
            return true;
        } catch (Throwable t) {
            android.util.Log.w("STVGUIDE", "native TV guide failed: " + t);
            return false;
        }
    }

    static void openGuideFromBar(Activity a) {
        openGuideFromBar(a, false);
    }

    static void openGuideFromBar(Activity a, boolean focusSearch) {
        if (actDead(a)) return;
        ClaudeJioBar.hide();
        closeChannelBarIfOpen();
        if (ClaudeJioGuide.show(a, focusSearch)) return;
        if (loggedOut()) {
            Toast.makeText(a, "Please log in to Jio TV to view TV Guide", Toast.LENGTH_SHORT).show();
            showJioLogin(a);
            return;
        }
        if (!focusSearch && openJioEpg(a)) return;
        syncJioPlatformAndSubs(a, false);
        Toast.makeText(a, "Loading Jio TV guide, please wait...", Toast.LENGTH_SHORT).show();
    }

    // ---- Login / OTP Remote & Keyboard Numpad + Live Channel Number Tuning ---------------------------------------------
    private static final java.util.HashMap<String, Integer> PAD_ID = new java.util.HashMap<String, Integer>();
    private static long padScanT;
    private static boolean jioPadOpen;
    private static long padInjectUntil;
    public static int jioPadRow = 0;
    public static int jioPadCol = 0;

    private static boolean isOkKey(int k) {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    /** Maps both main-row KEYCODE_0..9 and KEYCODE_NUMPAD_0..9 to 0..9, or -1 otherwise. */
    private static int decodeDigitKey(int k) {
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return k - KeyEvent.KEYCODE_0;
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return k - KeyEvent.KEYCODE_NUMPAD_0;
        return -1;
    }

    private static void scanPad(android.view.accessibility.AccessibilityNodeProvider np) {
        PAD_ID.clear();
        java.util.ArrayList<int[]> clickables = new java.util.ArrayList<int[]>();
        java.util.HashMap<String, int[]> centers = new java.util.HashMap<String, int[]>();
        android.graphics.Rect r = new android.graphics.Rect();
        for (int i : ids(np)) {
            try {
                android.view.accessibility.AccessibilityNodeInfo nd = np.createAccessibilityNodeInfo(i);
                if (nd == null) continue;
                nd.getBoundsInScreen(r);
                boolean clk = nd.isClickable();
                if (!clk) for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction ac : nd.getActionList()) {
                    if (ac.getId() == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) { clk = true; break; }
                }
                if (clk && !r.isEmpty()) clickables.add(new int[] {i, r.left, r.top, r.right, r.bottom});
                String t0 = nd.getText() == null ? "" : nd.getText().toString().trim();
                String d0 = nd.getContentDescription() == null ? "" : nd.getContentDescription().toString().trim().toLowerCase(java.util.Locale.US);
                String lab = null;
                if (t0.length() == 1 && t0.charAt(0) >= '0' && t0.charAt(0) <= '9') lab = t0;
                else if (isButton(t0)) lab = "ACTION";
                else if (d0.contains("backspace") || d0.contains("back space") || d0.contains("erase") || d0.contains("remove last")) lab = "DEL";
                else if (d0.contains("clear") || d0.contains("delete") || d0.contains("trash") || d0.contains("reset")) lab = "CLEAR";
                if (lab != null && !r.isEmpty()) centers.put(lab, new int[] {r.centerX(), r.centerY(), i});
            } catch (Throwable ignore) {}
        }
        for (java.util.Map.Entry<String, int[]> e : centers.entrySet()) {
            int cx = e.getValue()[0], cy = e.getValue()[1], best = e.getValue()[2];
            long ba = Long.MAX_VALUE;
            for (int[] c : clickables) {
                if (cx >= c[1] && cx <= c[3] && cy >= c[2] && cy <= c[4]) {
                    long ar = (long) (c[3] - c[1]) * (c[4] - c[2]);
                    if (ar < ba) { ba = ar; best = c[0]; }
                }
            }
            PAD_ID.put(e.getKey(), best);
        }
        padScanT = android.os.SystemClock.uptimeMillis();
        android.util.Log.d("STVLOGIN", "pad scan: " + PAD_ID);
    }

    /** row 0..2 = 1-9, row 3 = clear / 0 / backspace, row 4 = Get OTP / Submit. */
    static String padLabel(int row, int col) {
        if (row <= 2) return String.valueOf(row * 3 + col + 1);
        if (row == 3) return col == 0 ? "CLEAR" : col == 1 ? "0" : "DEL";
        return "ACTION";
    }

    /** Clicks one key of JioTV's Compose pad by cached accessibility node ID. */
    public static boolean padPress(Activity a, String label) {
        try {
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, new View[1]);
            if (np == null) return false;
            long now = android.os.SystemClock.uptimeMillis();
            if (PAD_ID.isEmpty() || now - padScanT > 60000L || !PAD_ID.containsKey(label)) scanPad(np);
            Integer id = PAD_ID.get(label);
            boolean ok = false;
            if (id != null) {
                np.performAction(id, android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS, null);
                ok = np.performAction(id, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
            }
            if (!ok && now - padScanT > 1000L) {
                scanPad(np);
                id = PAD_ID.get(label);
                if (id != null) {
                    np.performAction(id, android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS, null);
                    ok = np.performAction(id, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
                }
            }
            android.util.Log.d("STVLOGIN", "padPress " + label + " id=" + id + " ok=" + ok);
            return ok;
        } catch (Throwable e) {
            return false;
        }
    }

    static void padReset() { PAD_ID.clear(); }

    public static boolean typeDigit(Activity a, int d) {
        try {
            View[] holder = new View[1];
            provider(a, holder);
            View compose = holder[0] != null ? holder[0] : (a != null && a.getWindow() != null ? a.getWindow().getDecorView() : null);
            if (compose != null && d >= 0 && d <= 9) {
                long now = android.os.SystemClock.uptimeMillis();
                int kc = KeyEvent.KEYCODE_0 + d;
                compose.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, kc, 0));
                compose.dispatchKeyEvent(new KeyEvent(now, now + 50, KeyEvent.ACTION_UP, kc, 0));
                return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    public static boolean typeDel(Activity a) {
        try {
            View[] holder = new View[1];
            provider(a, holder);
            View compose = holder[0] != null ? holder[0] : (a != null && a.getWindow() != null ? a.getWindow().getDecorView() : null);
            if (compose != null) {
                long now = android.os.SystemClock.uptimeMillis();
                compose.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, 0));
                compose.dispatchKeyEvent(new KeyEvent(now, now + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL, 0));
                return true;
            }
        } catch (Throwable ignore) {}
        return false;
    }

    public static boolean loginOk(Activity a, int row, int col) {
        try {
            View[] holder = new View[1];
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, holder);
            View compose = holder[0];
            int rClamp = Math.max(0, Math.min(row, 4));
            int cClamp = (rClamp == 4) ? 1 : Math.max(0, Math.min(col, 2));
            String lab = padLabel(rClamp, cClamp);
            android.graphics.Rect r = new android.graphics.Rect();
            int cx = -1, cy = -1;
            if (np != null) {
                try {
                    android.view.accessibility.AccessibilityNodeInfo focused = np.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT);
                    if (focused == null) focused = np.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
                    if (focused != null) {
                        focused.getBoundsInScreen(r);
                        if (!r.isEmpty()) { cx = r.centerX(); cy = r.centerY(); }
                    }
                } catch (Throwable ignoreFocus) {}
                if (cx < 0) {
                    Integer nodeId = PAD_ID.get(lab);
                    if (nodeId == null) { scanPad(np); nodeId = PAD_ID.get(lab); }
                    if (nodeId != null) {
                        android.view.accessibility.AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(nodeId);
                        if (n != null) {
                            n.getBoundsInScreen(r);
                            if (!r.isEmpty()) { cx = r.centerX(); cy = r.centerY(); }
                        }
                    }
                }
            }
            if (cx >= 0 && cy >= 0) {
                a11yTap(a, cx, cy);
                nativeTap(a, cx, cy);
            }
            if (compose != null) {
                long now = android.os.SystemClock.uptimeMillis();
                if (lab.length() == 1 && lab.charAt(0) >= '0' && lab.charAt(0) <= '9') {
                    int kc = KeyEvent.KEYCODE_0 + (lab.charAt(0) - '0');
                    compose.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, kc, 0));
                    compose.dispatchKeyEvent(new KeyEvent(now, now + 50, KeyEvent.ACTION_UP, kc, 0));
                } else if ("DEL".equals(lab) || "CLEAR".equals(lab)) {
                    compose.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, 0));
                    compose.dispatchKeyEvent(new KeyEvent(now, now + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL, 0));
                } else {
                    compose.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
                    compose.dispatchKeyEvent(new KeyEvent(now, now + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
                }
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Handles D-pad arrows, OK/ENTER, digits 0-9/NUMPAD_0-9, and DEL cleanly while JioTV's login/OTP pad is on screen. */
    public static boolean handleLoginKey(Activity a, KeyEvent e) {
        if (actDead(a) || ClaudeMode.cur != 0 || ClaudeHome.showing() || ClaudeSet.showing() || ClaudeYt.showing() || ClaudeForm.showing()) {
            jioPadOpen = false;
            ClaudeJioPad.hide();
            return false;
        }
        boolean onPad = onLoginScreen(a);
        if (!onPad && !ClaudeJioPad.isExplicitOpen() && !ClaudeJioPad.isShowing()) {
            jioPadOpen = false;
            ClaudeJioPad.hide();
            return false;
        }
        if (ClaudeJioPad.shouldUseOverlay(a)) {
            ClaudeJioPad.sync(a);
            if (ClaudeJioPad.handleKey(a, e)) return true;
            if (!onPad) return false;
        }
        if (!jioPadOpen) {
            jioPadOpen = true;
            jioPadRow = 0;
            jioPadCol = 0;
            padReset();
        }
        int k = e.getKeyCode();
        int act = e.getAction();
        if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE || k == KeyEvent.KEYCODE_HOME
                || k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE) {
            return false;
        }
        if (isOkKey(k)) {
            long nowK = android.os.SystemClock.uptimeMillis();
            if (act == KeyEvent.ACTION_DOWN) {
                if (nowK < padInjectUntil) return false;
                if (e.getRepeatCount() == 0 && !padPress(a, padLabel(jioPadRow, jioPadCol))) {
                    padInjectUntil = nowK + 400L;
                    if (!loginOk(a, jioPadRow, jioPadCol)) {
                        try { Class.forName(P + "ClaudeAcc").getMethod("key", Activity.class, int.class).invoke(null, a, KeyEvent.KEYCODE_DPAD_CENTER); } catch (Throwable ignoreInj) {}
                    }
                }
                return true;
            }
            if (act == KeyEvent.ACTION_UP) {
                if (nowK < padInjectUntil) { padInjectUntil = 0L; return false; }
                return true;
            }
        }
        int digit = decodeDigitKey(k);
        if (digit >= 0) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (!padPress(a, String.valueOf(digit))) typeDigit(a, digit);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (!padPress(a, "DEL")) typeDel(a);
            }
            return true;
        }
        if (act == KeyEvent.ACTION_DOWN) {
            if (k == KeyEvent.KEYCODE_DPAD_UP) jioPadRow = Math.max(0, jioPadRow - 1);
            else if (k == KeyEvent.KEYCODE_DPAD_DOWN) jioPadRow = Math.min(4, jioPadRow + 1);
            else if (k == KeyEvent.KEYCODE_DPAD_LEFT) jioPadCol = Math.max(0, jioPadCol - 1);
            else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) jioPadCol = Math.min(2, jioPadCol + 1);
        }
        return false;   // let Compose move native highlight/focus on D-pad arrows without triggering player bar or menuGesture
    }

    private static final StringBuilder chDigitBuf = new StringBuilder();
    private static android.view.View chNumOsd;
    private static android.widget.TextView chNumLbl;
    private static java.lang.ref.WeakReference<Activity> chNumAct = new java.lang.ref.WeakReference<Activity>(null);
    private static final Runnable ZAP_NUM_COMMIT = new Runnable() {
        @Override public void run() {
            commitNumericTune(chNumAct.get());
        }
    };

    private static String findKeyForChannelNumber(int num) {
        if (num < 0) return null;
        try {
            Object u5 = getU5();
            if (u5 == null) return null;
            ensureStepReflect(u5);
            @SuppressWarnings("unchecked")
            Map<String, Object> chMap = (Map<String, Object>) (mU5i1 != null ? mU5i1.invoke(u5) : u5.getClass().getMethod("i1").invoke(u5));
            if (chMap == null || chMap.isEmpty()) return null;
            for (String key : sortedKeys(u5, chMap)) {
                if (chanNo(chMap, key) == num) return key;
            }
            for (Object ko : chMap.keySet()) {
                String ks = String.valueOf(ko);
                if (chanNo(chMap, ks) == num) return ks;
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private static String channelNameForKey(String key) {
        if (key == null) return "";
        try {
            Object u5 = getU5();
            if (u5 == null) return "";
            Map<?, ?> chMap = (Map<?, ?>) u5.getClass().getMethod("i1").invoke(u5);
            Object ch = chMap == null ? null : chMap.get(key);
            if (ch == null) return "";
            Object nm = mChanName != null ? mChanName.invoke(ch) : ch.getClass().getMethod("getName").invoke(ch);
            return nm == null ? "" : String.valueOf(nm).trim();
        } catch (Throwable ignore) { return ""; }
    }

    private static void showNumericChannelOsd(final Activity a, final String digits) {
        if (actDead(a) || a.getWindow() == null) return;
        final int num;
        try { num = Integer.parseInt(digits); } catch (Throwable e) { return; }
        final String key = findKeyForChannelNumber(num);
        final String nm = key != null ? channelNameForKey(key) : "";
        final String label = nm.isEmpty() ? ("CH  " + digits) : ("CH  " + digits + "  \u2022  " + nm);
        a.runOnUiThread(new Runnable() {
            @Override public void run() {
                if (actDead(a)) return;
                ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
                float dens = a.getResources().getDisplayMetrics().density;
                if (chNumOsd == null || chNumLbl == null || chNumOsd.getParent() != decor) {
                    hideNumericChannelOsdUiOnly();
                    android.widget.TextView tv = new android.widget.TextView(a);
                    tv.setTextColor(0xffffffff);
                    tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20f);
                    tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    tv.setSingleLine(true);
                    tv.setShadowLayer(8f * dens, 0f, 2f * dens, 0xdd000000);
                    int pH = Math.round(18f * dens), pV = Math.round(10f * dens);
                    tv.setPadding(pH, pV, pH, pV);
                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setColor(0xb8081224);
                    bg.setCornerRadius(Math.round(16f * dens));
                    bg.setStroke(Math.max(1, Math.round(1.5f * dens)), 0xff22d3ee);
                    tv.setBackground(bg);
                    tv.setElevation(18f * dens);
                    tv.setTranslationZ(75f);
                    android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP | android.view.Gravity.RIGHT);
                    lp.topMargin = Math.round(24f * dens);
                    lp.rightMargin = Math.round(24f * dens);
                    decor.addView(tv, lp);
                    chNumOsd = tv;
                    chNumLbl = tv;
                }
                chNumLbl.setText(label);
                chNumOsd.setVisibility(View.VISIBLE);
                chNumOsd.bringToFront();
            }
        });
    }

    private static void hideNumericChannelOsdUiOnly() {
        final View v = chNumOsd;
        chNumOsd = null;
        chNumLbl = null;
        if (v != null && v.getParent() instanceof ViewGroup) {
            try { ((ViewGroup) v.getParent()).removeView(v); } catch (Throwable ignore) {}
        }
    }

    static void clearNumericChannelEntry() {
        JIO_H.removeCallbacks(ZAP_NUM_COMMIT);
        chDigitBuf.setLength(0);
        hideNumericChannelOsdUiOnly();
    }

    private static void commitNumericTune(Activity a) {
        JIO_H.removeCallbacks(ZAP_NUM_COMMIT);
        String digits = chDigitBuf.toString();
        chDigitBuf.setLength(0);
        hideNumericChannelOsdUiOnly();
        if (digits.isEmpty() || actDead(a) || ClaudeMode.cur != 0) return;
        int num;
        try { num = Integer.parseInt(digits); } catch (Throwable e) { return; }
        String key = findKeyForChannelNumber(num);
        if (key != null) {
            tuneChannel(a, key);
        } else {
            showPlaybackHint("No JioTV channel #" + num, false);
        }
    }

    private static boolean handleNumericChannelKey(Activity a, int k, int act) {
        int d = decodeDigitKey(k);
        if (d >= 0) {
            if (act == KeyEvent.ACTION_DOWN && e_repeatOkZero()) {
                JIO_H.removeCallbacks(ZAP_NUM_COMMIT);
                if (chDigitBuf.length() < 4) chDigitBuf.append(d);
                else { chDigitBuf.setLength(0); chDigitBuf.append(d); }
                chNumAct = new java.lang.ref.WeakReference<Activity>(a);
                showNumericChannelOsd(a, chDigitBuf.toString());
                JIO_H.postDelayed(ZAP_NUM_COMMIT, 1200L);
            }
            return true;
        }
        if (chDigitBuf.length() > 0) {
            if (isOkKey(k)) {
                if (act == KeyEvent.ACTION_DOWN) commitNumericTune(a);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL) {
                if (act == KeyEvent.ACTION_DOWN) {
                    JIO_H.removeCallbacks(ZAP_NUM_COMMIT);
                    chDigitBuf.deleteCharAt(chDigitBuf.length() - 1);
                    if (chDigitBuf.length() == 0) hideNumericChannelOsdUiOnly();
                    else {
                        showNumericChannelOsd(a, chDigitBuf.toString());
                        JIO_H.postDelayed(ZAP_NUM_COMMIT, 1200L);
                    }
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
                if (act == KeyEvent.ACTION_UP) clearNumericChannelEntry();
                return true;
            }
        }
        return false;
    }

    private static boolean e_repeatOkZero() { return true; }

    private static java.lang.ref.WeakReference<Activity> pendingOkAct = new java.lang.ref.WeakReference<Activity>(null);
    private static final Runnable singleOkShow = new Runnable() {
        @Override public void run() {
            Activity a = pendingOkAct.get();
            if (!actDead(a) && ClaudeMode.cur == 0 && !ClaudeJioBar.isShowing() && canShowJioBar(a)) {
                ClaudeJioBar.show(a);
            }
        }
    };

    private static boolean canShowJioBar(Activity a) {
        Object u5 = getU5();
        if (ClaudeMode.cur != 0 || ClaudeHome.showing() || ClaudeSet.showing() || ClaudeYt.showing() || ClaudeForm.showing()) return false;
        if ((a != null && onLoginScreen(a)) || isTvGuideOpen(u5) || jioWindowActive() || homeHold() || isNativeLoginOpen() || isChannelBarOpen()) return false;
        int st = playerState();
        return isLivePlayerActive(u5) || hasPaywallOrBannerBlock(u5) || st == 3 || st == 2 || !loggedOut();
    }

    public static boolean handleJioRemoteKey(Activity a, KeyEvent e) {
        if (actDead(a) || ClaudeHome.showing() || ClaudeYt.showing() || ClaudeForm.showing()) {
            return false;
        }
        if (ClaudeSet.showing()) {
            return ClaudeSet.handleKey(a, e);
        }
        if (ClaudeMode.cur != 0 || onLoginScreen(a)) {
            return false;
        }
        int k = e.getKeyCode();
        int act = e.getAction();
        if (k == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && k == KeyEvent.KEYCODE_SETTINGS)) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                clearNumericChannelEntry();
                JIO_H.removeCallbacks(singleOkShow);
                ClaudeJioBar.hide();
                ClaudeHome.openMenuHere(a);
            }
            return true;
        }
        if ((k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN)
                && !isTvGuideOpen() && !isNativeLoginOpen()) {
            if (act == KeyEvent.ACTION_DOWN) {
                clearNumericChannelEntry();
                stepChannel(a, k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1);
            }
            return true;
        }
        if (jioWheel != null && jioWheel.isAttachedToWindow()) {
            clearNumericChannelEntry();
            JIO_H.removeCallbacks(singleOkShow);
            if (jioWheel.handleKey(a, e)) return true;
        }
        if (!isTvGuideOpen() && !ClaudeJioBar.isShowing()) {
            if (decodeDigitKey(k) >= 0 && e.getRepeatCount() > 0 && act == KeyEvent.ACTION_DOWN) return true;
            if (handleNumericChannelKey(a, k, act)) return true;
        }
        if (ClaudeJioBar.isShowing()) {
            JIO_H.removeCallbacks(singleOkShow);
            if (ClaudeJioBar.handleKey(a, e)) return true;
        }
        if (!canShowJioBar(a)) return false;
        boolean isOk = isOkKey(k);
        if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_PROG_RED) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                JIO_H.removeCallbacks(singleOkShow);
                ClaudeJioBar.show(a);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                JIO_H.removeCallbacks(singleOkShow);
                ClaudeJioBar.show(a);
                ClaudeJioBar.togglePlayFromKey(a);
            }
            return true;
        }
        if (isOk) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                pendingOkAct = new java.lang.ref.WeakReference<Activity>(a);
            } else if (act == KeyEvent.ACTION_UP) {
                pendingOkAct = new java.lang.ref.WeakReference<Activity>(a);
                JIO_H.removeCallbacks(singleOkShow);
                JIO_H.postDelayed(singleOkShow, 280L);
            }
            return true;
        }
        return false;
    }

    /**
     * JioTV's Compose EPG grid: finds the channel-number cell on the row under the finger (accessibility nodes of the
     * Compose view), tunes that channel and closes the guide. Returns false when the tap was not on a channel row.
     */
    private static boolean guideRowTap(Activity a, float x, float y) {
        try {
            View[] holder = new View[1];
            android.view.accessibility.AccessibilityNodeProvider np = provider(a, holder);
            if (np == null) return false;
            int w = a.getWindow().getDecorView().getWidth();
            android.graphics.Rect r = new android.graphics.Rect();
            int best = -1;
            float bestD = Float.MAX_VALUE;
            idCache = null;
            for (int id : ids(np)) {
                android.view.accessibility.AccessibilityNodeInfo n = null;
                try { n = np.createAccessibilityNodeInfo(id); } catch (Throwable ignore) {}
                if (n == null) continue;
                CharSequence t = n.getText();
                if (t == null) t = n.getContentDescription();
                if (t == null) continue;
                String s = t.toString().trim();
                if (!s.matches("\\d{1,5}")) continue;
                n.getBoundsInScreen(r);
                if (r.left > w * 0.2f || r.height() <= 0) continue;
                if (y < r.top - r.height() * 0.6f || y > r.bottom + r.height() * 0.6f) continue;
                float d = Math.abs(r.centerY() - y);
                if (d < bestD) { bestD = d; best = Integer.parseInt(s); }
            }
            android.util.Log.d("STVGUIDE", "guide row tap " + (int) x + "," + (int) y + " -> channel no " + best);
            if (best < 0) return false;
            Object u5 = getU5();
            Map<?, ?> chMap = (Map<?, ?>) u5.getClass().getMethod("i1").invoke(u5);
            String key = null;
            for (Map.Entry<?, ?> e : chMap.entrySet()) {
                if (chanNo(chMap, String.valueOf(e.getKey())) == best) { key = String.valueOf(e.getKey()); break; }
            }
            if (key == null) { android.util.Log.d("STVGUIDE", "no key for channel no " + best); return false; }
            try {
                Class.forName(P + "PlayerGestureController").getField("isTvGuideOpen").setBoolean(null, false);
                u5.getClass().getMethod("e2", boolean.class).invoke(u5, false);
            } catch (Throwable ignore) {}
            final String fk = key;
            final Activity fa = a;
            // tune after the guide has closed: closing it re-tunes the channel it had focused
            JIO_H.postDelayed(new Runnable() { @Override public void run() { tuneChannel(fa, fk); } }, 450);
            JIO_H.postDelayed(new Runnable() { @Override public void run() {
                try { Object u = getU5(); android.util.Log.d("STVGUIDE", "after guide tune: now " + u.getClass().getMethod("p3").invoke(u) + " wanted " + fk); } catch (Throwable ignore) {}
            } }, 3500);
            return true;
        } catch (Throwable t) {
            android.util.Log.d("STVGUIDE", "guide row tap err " + t);
            return false;
        }
    }

    public static void syncBackHookNow(Activity a) {
        syncBackHook(a);
    }

    private static void syncBackHook(Activity a) {
        boolean want = a != null && ClaudeMode.cur == 0 && !ClaudeHome.showing() && !ClaudeSet.showing()
                && !ClaudeForm.showing() && !ClaudeYt.showing() && !hasOpenModalDialog();
        syncBackHook(a, want);
    }

    private static void syncBackHook(Activity a, boolean want) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Back33.sync(a, want);
        }
    }

    private static final class Back33 {
        private static java.lang.ref.WeakReference<Activity> regAct = new java.lang.ref.WeakReference<Activity>(null);
        private static android.window.OnBackInvokedCallback cb;
        private static boolean registered;

        static void sync(final Activity a, boolean want) {
            try {
                Activity prev = regAct.get();
                if (registered && prev != null && (prev != a || !want)) {
                    try {
                        prev.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(cb);
                    } catch (Throwable ignore) {}
                    registered = false;
                }
                if (want && a != null && !registered && !a.isFinishing() && !a.isDestroyed()) {
                    if (cb == null) {
                        cb = new android.window.OnBackInvokedCallback() {
                            @Override public void onBackInvoked() {
                                Activity cur = regAct.get();
                                if (cur != null) handleJioBack(cur);
                            }
                        };
                    }
                    regAct = new java.lang.ref.WeakReference<Activity>(a);
                    a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                            android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb);
                    registered = true;
                }
            } catch (Throwable ignore) {}
        }
    }

    public static void guard(final Activity a) {
        ClaudeSecurity.guardApp(a);
        ctx = a.getApplicationContext();
        prefetch(a);
        syncJioPlatformAndSubs(a, false);
        syncBackHook(a);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                if (actDead(a)) return;
                syncJioPlatformAndSubs(a, false);
                syncBackHook(a);
            }
        }, 2500L);
        promptLoginIfNeeded(a, 6000, false);      // app start: not logged in -> Jio login first
    }

    public static void showJioLogin(final Activity a) {
        if (actDead(a)) return;
        ClaudeForm.show(a, "Jio TV+ Login", new String[] {"10-digit Jio Mobile Number"}, new boolean[] {false}, null, "Get OTP", new ClaudeForm.Ok() {
            @Override public void ok(final ClaudeForm.Handle h, String[] vals) {
                final String mobile = (vals != null && vals.length > 0 && vals[0] != null) ? vals[0].trim() : "";
                if (mobile.length() != 10 || !mobile.matches("[0-9]{10}")) {
                    h.say("Please enter a valid 10-digit mobile number", true);
                    return;
                }
                h.say("Sending OTP to " + mobile + "...", false);
                try {
                    Class<?> r9Class = Class.forName("J1.R9");
                    Object u5 = null;
                    try { u5 = r9Class.getField("a").get(null); } catch (Throwable t) { u5 = r9Class.getField("f2680a").get(null); }
                    if (u5 != null) {
                        Method x3 = u5.getClass().getMethod("x3", u5.getClass(), String.class);
                        x3.invoke(null, u5, mobile);
                        h.close();
                        showJioOtpVerify(a, mobile);
                    } else {
                        h.say("Jio service initializing, please try again in a moment", true);
                    }
                } catch (Throwable e) {
                    android.util.Log.e("STVLOGIN", "x3 failed: " + e, e);
                    h.say("OTP Request Failed: " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()), true);
                }
            }
        });
    }

    private static String getOrCreateJioDeviceId(Context c) {
        try {
            Context src = c != null ? c : ctx;
            if (src != null) {
                android.content.SharedPreferences sp = src.getSharedPreferences("claude_x", Context.MODE_PRIVATE);
                String existing = sp.getString("jio_device_uuid", null);
                if (existing != null && existing.length() == 36) return existing;
                String created = java.util.UUID.randomUUID().toString();
                sp.edit().putString("jio_device_uuid", created).apply();
                return created;
            }
        } catch (Throwable ignore) {}
        return java.util.UUID.randomUUID().toString();
    }

    public static void showJioOtpVerify(final Activity a, final String mobile) {
        if (actDead(a)) return;
        ClaudeForm.show(a, "Verify OTP", new String[] {"Enter 6-digit OTP sent to " + mobile}, new boolean[] {false}, null, "Verify", new ClaudeForm.Ok() {
            @Override public void ok(final ClaudeForm.Handle h, String[] vals) {
                final String otp = (vals != null && vals.length > 0 && vals[0] != null) ? vals[0].trim() : "";
                if (otp.length() < 4) {
                    h.say("Please enter the complete OTP", true);
                    return;
                }
                h.say("Verifying OTP...", false);
                try {
                    Class<?> r9Class = Class.forName("J1.R9");
                    Object u5 = null;
                    try { u5 = r9Class.getField("a").get(null); } catch (Throwable t) { u5 = r9Class.getField("f2680a").get(null); }
                    if (u5 != null) {
                        Method q4 = u5.getClass().getMethod("q4", u5.getClass(), String.class, String.class, String.class);
                        q4.invoke(null, u5, mobile, otp, getOrCreateJioDeviceId(a));
                        Toast.makeText(a, "Logging in with Jio TV...", Toast.LENGTH_LONG).show();
                        h.close();
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                            @Override public void run() { syncJioPlatformAndSubs(a, true); }
                        }, 1800L);
                    } else {
                        h.say("Jio service not ready", true);
                    }
                } catch (Throwable e) {
                    android.util.Log.e("STVLOGIN", "q4 failed: " + e, e);
                    h.say("Verification Error: " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()), true);
                }
            }
        });
    }

    public static void doLogout(final Activity a) {
        cancelPromptLogin();
        ClaudeJioPad.resetBuffers();
        ClaudeJioBar.hide();
        try {
            a.getSharedPreferences("jiotv_plus_prefs", Context.MODE_PRIVATE).edit().clear().apply();
        } catch (Throwable ignore) {}
        try {
            a.getSharedPreferences("sso_login_data", Context.MODE_PRIVATE).edit().clear().apply();
        } catch (Throwable ignore) {}
        try {
            // Preserve user's saved quick-login chips ("saved_jio_mobiles") while clearing session keys
            a.getSharedPreferences("claude_x", Context.MODE_PRIVATE).edit()
                    .remove("last_cid")
                    .remove("jio_device_uuid")
                    .apply();
        } catch (Throwable ignore) {}
        try {
            Class<?> r9Class = Class.forName("J1.R9");
            Object u5 = null;
            try { u5 = r9Class.getField("a").get(null); } catch (Throwable t) { u5 = r9Class.getField("f2680a").get(null); }
            if (u5 != null) {
                try { u5.getClass().getMethod("j0").invoke(u5); } catch (Throwable ignore) {}
                try {
                    Object c4 = u5.getClass().getField("c4").get(u5);
                    if (c4 instanceof java.util.Collection) ((java.util.Collection<?>) c4).clear();
                } catch (Throwable ignore) {}
                try {
                    Object b4 = u5.getClass().getField("b4").get(u5);
                    if (b4 instanceof java.util.Collection) ((java.util.Collection<?>) b4).clear();
                } catch (Throwable ignore) {}
                try { u5.getClass().getMethod("j3").invoke(u5); } catch (Throwable ignore) {}
                try { u5.getClass().getMethod("i3").invoke(u5); } catch (Throwable ignore) {}
                for (Object[] upd : new Object[][]{
                        {"i2", Boolean.FALSE},
                        {"o1", Boolean.FALSE},
                        {"l2", ""}
                }) {
                    try {
                        Object flow = u5.getClass().getField((String) upd[0]).get(u5);
                        if (flow != null) {
                            try { flow.getClass().getMethod("j", Object.class).invoke(flow, upd[1]); }
                            catch (Throwable t1) {
                                try { flow.getClass().getMethod("setValue", Object.class).invoke(flow, upd[1]); }
                                catch (Throwable t2) { flow.getClass().getMethod("k", Object.class, Object.class).invoke(flow, null, upd[1]); }
                            }
                        }
                    } catch (Throwable ignoreField) {}
                }
            }
        } catch (Throwable ignore) {}
        lastSubReloadMs = 0L;
        lastRecoveredPaywallCid = null;
        try {
            Class<?> k = Class.forName(P + "ClaudeChannelBar");
            Object b = k.getField("bar").get(null);
            if (b != null) {
                k.getMethod("toggle", Class.forName(P + "MainActivity")).invoke(null, a);
            }
        } catch (Throwable ignore) {}
        keptBar = null;
        keptParent = null;
        keptLp = null;
        keptAct = null;
        barPinned = false;
        pauseTrackedPlayers();
        if (a != null && !actDead(a) && !ClaudeHome.showing()) {
            if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
            openKeypadLogin(a);
            JIO_H.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!actDead(a) && ClaudeMode.cur == 0 && !ClaudeHome.showing() && !ClaudeJioPad.isShowing()) {
                        openKeypadLogin(a);
                    }
                }
            }, 350L);
        }
        Toast.makeText(a, "Logged out from Jio TV successfully", Toast.LENGTH_SHORT).show();
    }

}
