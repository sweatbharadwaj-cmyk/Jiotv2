package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Long-press menu for the offline Music and Video players (like MX Player / a phone's file manager):
 * Play, Rename, Move to, Copy to, Hide / Unhide, Delete, Properties, for a folder or for files.
 * Hold OK on a folder card or a song / video to open it.
 */
final class ClaudeFileOps {
    private ClaudeFileOps() {}

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final String PREFS = "stv_file_ops", HIDDEN = "hidden";

    // ---- hidden items (MX Player style: hidden folders get a .nomedia file too, so other apps skip them as well)

    private static Set<String> hiddenSet(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new HashSet<String>(sp.getStringSet(HIDDEN, new HashSet<String>()));
    }

    private static void saveHidden(Context c, Set<String> s) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(HIDDEN, s).apply();
    }

    private static Set<String> cache;

    /** True when this file, or a folder it is in, was hidden from the players. */
    static boolean isHidden(Context c, String path) {
        if (path == null || path.isEmpty()) return false;
        if (cache == null) cache = hiddenSet(c);
        if (cache.isEmpty()) return false;
        for (String h : cache) {
            if (path.equals(h) || path.startsWith(h + "/")) return true;
        }
        return false;
    }

    // ---- remote focus for the players' folder cards / rows: a visible ring, and the first one takes the focus

    /** The focused card grows a little and gets a bright ring, so the remote always shows where it is. */
    /** A Settings-drawer row (Music Player+'s folders and songs): hold OK or long-tap it = the file menu. */
    static void holdMenu(View row, final Runnable open) {
        if (row == null) return;
        row.setLongClickable(true);
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { open.run(); return true; }
        });
        holdKeys(row);
    }

    static void focusRing(final View v, final float radius) {
        v.setFocusable(true);
        holdKeys(v);
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View x, boolean has) {
                x.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(120).start();
                if (Build.VERSION.SDK_INT >= 23) {
                    android.graphics.drawable.GradientDrawable r = null;
                    if (has) {
                        r = new android.graphics.drawable.GradientDrawable();
                        r.setCornerRadius(radius);
                        r.setStroke(Math.max(3, Math.round(x.getResources().getDisplayMetrics().density * 3)), 0xfffacc15);
                    }
                    x.setForeground(r);
                }
            }
        });
    }

    /** Holding OK on the remote = the long-press menu (the key repeats while held); its release must not also "click". */
    private static void holdKeys(final View v) {
        final boolean[] held = {false};
        v.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View x, int k, android.view.KeyEvent e) {
                boolean ok = k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;
                if (!ok || !x.isLongClickable()) return false;
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    android.util.Log.d("STVFILE", "hold key rep=" + e.getRepeatCount() + " held=" + held[0]);
                    if (e.getRepeatCount() == 0) { held[0] = false; return false; }
                    if (!held[0]) { held[0] = true; boolean r = x.performLongClick(); android.util.Log.d("STVFILE", "performLongClick=" + r); }
                    return true;
                }
                if (e.getAction() == android.view.KeyEvent.ACTION_UP && held[0]) {
                    held[0] = false;
                    return true;
                }
                return false;
            }
        });
    }

    /** After a list is built: if nothing in it has the focus, its first card takes it (the remote starts there). */
    static void focusFirst(final android.view.ViewGroup list) {
        Runnable r = new Runnable() {
            @Override public void run() {
                if (!list.isShown() || list.hasFocus()) return;
                // leave the focus alone when the remote is already on a real control (a tab, the search, the gear)
                View cur = list.getRootView() != null ? list.getRootView().findFocus() : null;
                if (cur != null && cur.isShown()) {
                    android.util.DisplayMetrics dm = list.getResources().getDisplayMetrics();
                    boolean bigContainer = cur instanceof android.view.ViewGroup && cur.getWidth() >= dm.widthPixels * 0.9f && cur.getHeight() >= dm.heightPixels * 0.9f;
                    if (!bigContainer) return;
                }
                for (int i = 0; i < list.getChildCount(); i++) {
                    View c = list.getChildAt(i);
                    if (c.isFocusable() && c.getVisibility() == View.VISIBLE) { c.requestFocus(); return; }
                }
            }
        };
        // the section is still settling (mode switch, Home fading out): check again a little later as well
        list.post(r);
        list.postDelayed(r, 450);
        list.postDelayed(r, 1300);
    }

    // ---- the menu

    static void menu(final Activity a, final String label, final List<File> files, final boolean folder,
                     final Runnable play, final Runnable changed) {
        if (files == null || files.isEmpty()) return;
        // one entry per real file / folder ("/sdcard/x" and "/storage/emulated/0/x" are the same)
        List<File> uniq = new ArrayList<File>();
        Set<String> seenPaths = new HashSet<String>();
        for (File f : files) {
            File c = f;
            try { c = f.getCanonicalFile(); } catch (Throwable ignore) {}
            if (seenPaths.add(c.getAbsolutePath())) uniq.add(c);
        }
        final List<File> files0 = uniq;
        menuOf(a, label, files0, folder, play, changed);
    }

    private static void menuOf(final Activity a, final String label, final List<File> files, final boolean folder,
                               final Runnable play, final Runnable changed) {
        cache = hiddenSet(a);
        boolean allHidden = true;
        for (File f : files) if (!cache.contains(f.getAbsolutePath())) allHidden = false;
        List<Item> items = new ArrayList<Item>();
        if (play != null) items.add(new Item("▶", "Play", 0xff22c55e, 0xff15803d, play));
        if (files.size() == 1) {
            items.add(new Item("✏", "Rename", 0xff3b82f6, 0xff1d4ed8, new Runnable() { @Override public void run() { rename(a, files.get(0), changed); } }));
        }
        items.add(new Item("📂", "Move to…", 0xfff59e0b, 0xffb45309, new Runnable() { @Override public void run() { pickFolder(a, files, true, changed); } }));
        items.add(new Item("📋", "Copy to…", 0xff14b8a6, 0xff0f766e, new Runnable() { @Override public void run() { pickFolder(a, files, false, changed); } }));
        final boolean unhide = allHidden;
        items.add(new Item(unhide ? "👁" : "🙈", unhide ? "Unhide" : "Hide", 0xffa855f7, 0xff7e22ce,
                new Runnable() { @Override public void run() { hide(a, files, folder, !unhide, changed); } }));
        items.add(new Item("🗑", "Delete", 0xffef4444, 0xffb91c1c, new Runnable() { @Override public void run() { confirmDelete(a, label, files, folder, changed); } }));
        items.add(new Item("ℹ", "Properties", 0xff64748b, 0xff334155, new Runnable() { @Override public void run() { properties(a, label, files, folder); } }));
        if (!cache.isEmpty()) {
            items.add(new Item("👁", "Show all hidden (" + cache.size() + ")", 0xffec4899, 0xffbe185d,
                    new Runnable() { @Override public void run() { unhideAll(a, changed); } }));
        }
        glass(a, folder ? "📁" : "🎵", label, null, items);
    }

    // ---- the 3D glass pop-up: a frosted glass panel with a lit top edge, and big glossy 3D pills (the same family as
    //      the Settings pills); it swings in with a small 3D tilt. The TV remote drives it: Up / Down, OK, Back.

    private static final class Item {
        final String icon, label;
        final int c1, c2;
        final Runnable run;

        Item(String icon, String label, int c1, int c2, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.c1 = c1;
            this.c2 = c2;
            this.run = run;
        }
    }

    /** One unit = one pixel of a 1080p screen (the pop-up looks the same on every TV). */
    private static float u(Context c) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        return Math.min(dm.widthPixels, dm.heightPixels) / 1080f;
    }

    private static android.widget.TextView label(Context c, String s, float px, int color, boolean bold) {
        android.widget.TextView t = new android.widget.TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        t.setShadowLayer(6f, 0f, 2f, 0xaa000000);
        return t;
    }

    private static android.app.Dialog glass(final Activity a, String icon, String title, View body, final List<Item> items) {
        final float u = u(a);
        final android.app.Dialog d = new android.app.Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        final android.widget.LinearLayout panel = new android.widget.LinearLayout(a);
        panel.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.setPadding(Math.round(34 * u), Math.round(28 * u), Math.round(34 * u), Math.round(30 * u));
        float rad = 34 * u;
        android.graphics.drawable.GradientDrawable base = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xf2283152, 0xf2141a33, 0xf20a0d1c});
        base.setCornerRadius(rad);
        base.setStroke(Math.max(2, Math.round(2 * u)), 0x70ffffff);
        android.graphics.drawable.GradientDrawable shine = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x4dffffff, 0x0fffffff, 0x00ffffff, 0x00ffffff});
        shine.setCornerRadius(rad);
        android.graphics.drawable.GradientDrawable glow = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[] {0x3322d3ee, 0x0022d3ee, 0x0022d3ee});
        glow.setCornerRadius(rad);
        android.graphics.drawable.LayerDrawable bg = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {base, glow, shine});
        int ins = Math.max(2, Math.round(3 * u));
        bg.setLayerInset(2, ins, ins, ins, ins);
        panel.setBackground(bg);
        panel.setElevation(30 * u);

        // title: a glossy round badge with the icon, then the name
        android.widget.LinearLayout head = new android.widget.LinearLayout(a);
        head.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.TextView badge = label(a, icon, 34 * u, 0xffffffff, false);
        badge.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bb = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] {0xff38bdf8, 0xff6366f1});
        bb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bb.setStroke(Math.max(2, Math.round(2 * u)), 0xaaffffff);
        badge.setBackground(bb);
        badge.setElevation(10 * u);
        int bs = Math.round(66 * u);
        head.addView(badge, new android.widget.LinearLayout.LayoutParams(bs, bs));
        android.widget.TextView tt = label(a, title, 34 * u, 0xffffffff, true);
        tt.setSingleLine(true);
        tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        android.widget.LinearLayout.LayoutParams tlp = new android.widget.LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = Math.round(20 * u);
        head.addView(tt, tlp);
        panel.addView(head);

        // a thin lit line under the title
        View line = new View(a);
        line.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {0x00ffffff, 0x99ffffff, 0x00ffffff}));
        android.widget.LinearLayout.LayoutParams llp = new android.widget.LinearLayout.LayoutParams(-1, Math.max(1, Math.round(2 * u)));
        llp.topMargin = Math.round(18 * u);
        llp.bottomMargin = Math.round(14 * u);
        panel.addView(line, llp);

        if (body != null) {
            android.widget.LinearLayout.LayoutParams blp = new android.widget.LinearLayout.LayoutParams(-1, -2);
            blp.bottomMargin = Math.round(14 * u);
            panel.addView(body, blp);
        }

        // the pills (scroll when there are many, e.g. the folder list of "Move to")
        android.widget.LinearLayout list = new android.widget.LinearLayout(a);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setPadding(Math.round(8 * u), Math.round(4 * u), Math.round(8 * u), Math.round(8 * u));
        View first = null;
        for (final Item it : items) {
            final android.widget.LinearLayout pill = new android.widget.LinearLayout(a);
            pill.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            pill.setGravity(android.view.Gravity.CENTER_VERTICAL);
            pill.setMinimumHeight(Math.round(74 * u));
            pill.setPadding(Math.round(14 * u), Math.round(8 * u), Math.round(24 * u), Math.round(8 * u));
            pill.setBackground(new ClaudeDomeDrawable(it.c1, it.c2, false, 37 * u));
            pill.setElevation(6 * u);
            android.widget.TextView ic = label(a, it.icon, 28 * u, 0xffffffff, false);
            ic.setGravity(android.view.Gravity.CENTER);
            android.graphics.drawable.GradientDrawable ib = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x66ffffff, 0x14ffffff});
            ib.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            ib.setStroke(Math.max(1, Math.round(2 * u)), 0x99ffffff);
            ic.setBackground(ib);
            int is = Math.round(54 * u);
            pill.addView(ic, new android.widget.LinearLayout.LayoutParams(is, is));
            android.widget.TextView lt = label(a, it.label, 28 * u, 0xffffffff, true);
            lt.setSingleLine(true);
            lt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            android.widget.LinearLayout.LayoutParams lp2 = new android.widget.LinearLayout.LayoutParams(0, -2, 1f);
            lp2.leftMargin = Math.round(20 * u);
            pill.addView(lt, lp2);
            pill.setFocusable(true);
            pill.setClickable(true);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (it.run != null) it.run.run();
                }
            });
            pill.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean has) {
                    v.animate().scaleX(has ? 1.045f : 1f).scaleY(has ? 1.045f : 1f).translationZ(has ? 10 * u : 0f).setDuration(120).start();
                    if (Build.VERSION.SDK_INT >= 23) {
                        android.graphics.drawable.GradientDrawable r = null;
                        if (has) {
                            r = new android.graphics.drawable.GradientDrawable();
                            r.setCornerRadius(37 * u);
                            r.setStroke(Math.max(3, Math.round(4 * u)), 0xfffacc15);
                        }
                        v.setForeground(r);
                    }
                }
            });
            android.widget.LinearLayout.LayoutParams plp = new android.widget.LinearLayout.LayoutParams(-1, -2);
            plp.topMargin = Math.round(12 * u);
            list.addView(pill, plp);
            if (first == null) first = pill;
        }
        android.widget.ScrollView sc = new android.widget.ScrollView(a);
        sc.setVerticalScrollBarEnabled(false);
        sc.setClipChildren(false);
        sc.setClipToPadding(false);
        sc.addView(list);
        int maxH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.66f);
        int want = Math.round(items.size() * 86 * u + 16 * u);
        panel.addView(sc, new android.widget.LinearLayout.LayoutParams(-1, Math.min(want, maxH)));

        d.setContentView(panel);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.6f);
        }

        // the remote: OK runs the focused pill (the release of the OK that opened the pop-up is ignored)
        final boolean[] down = {false};
        d.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override public boolean onKey(DialogInterface di, int k, android.view.KeyEvent e) {
                boolean ok = k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;
                if (!ok) return false;
                View f = d.getCurrentFocus();
                if (f instanceof EditText) return false;                 // typing a name: OK belongs to the keyboard
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    if (e.getRepeatCount() == 0) down[0] = true;
                    return true;
                }
                if (e.getAction() == android.view.KeyEvent.ACTION_UP) {
                    if (!down[0]) return true;
                    down[0] = false;
                    if (f != null && f.isClickable()) f.performClick();
                    return true;
                }
                return false;
            }
        });

        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface di) {
                android.util.Log.d("STVFILE", "glass dismissed", new Throwable("who"));
            }
        });
        if (a.isFinishing() || (Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) return d;      // a dialog on a dead window = BadTokenException
        d.show();
        android.util.Log.d("STVFILE", "glass shown: " + title);
        if (w != null) w.setLayout(Math.round(720 * u), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        if (first != null && !(body != null && body.isFocusable())) first.requestFocus();

        // swings in: a short 3D tilt that settles flat
        panel.setCameraDistance(9000 * u);
        panel.setAlpha(0f);
        panel.setScaleX(0.86f);
        panel.setScaleY(0.86f);
        panel.setRotationX(16f);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).rotationX(0f).setDuration(280)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
        return d;
    }

    /** A text field that matches the glass pop-up (Rename, New folder). */
    private static EditText glassField(Activity a, String text, String hint) {
        float u = u(a);
        EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setText(text);
        et.setHint(hint);
        et.setTextColor(0xffffffff);
        et.setHintTextColor(0x88ffffff);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 28 * u);
        et.setPadding(Math.round(22 * u), Math.round(16 * u), Math.round(22 * u), Math.round(16 * u));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x33ffffff, 0x14ffffff});
        g.setCornerRadius(22 * u);
        g.setStroke(Math.max(2, Math.round(2 * u)), 0x99ffffff);
        et.setBackground(g);
        return et;
    }

    /** A message that matches the glass pop-up (Delete, Properties). */
    private static View glassText(Activity a, String msg) {
        float u = u(a);
        android.widget.TextView t = label(a, msg, 26 * u, 0xeeffffff, false);
        t.setLineSpacing(6 * u, 1f);
        t.setPadding(Math.round(8 * u), 0, Math.round(8 * u), 0);
        return t;
    }

    private static Item cancel() {
        return new Item("✕", "Cancel", 0xff64748b, 0xff334155, null);
    }

    // ---- storage access (Android 11: files of other apps need "All files access")

    private static boolean noAccess(Activity a) {
        if (Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()) return false;
        Toast.makeText(a, "Allow \"All files access\" for S.TV+, then try again", Toast.LENGTH_LONG).show();
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + a.getPackageName())));
        } catch (Throwable t) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Throwable t2) {
                Toast.makeText(a, "TV Settings > Apps > S.TV+ > Permissions: allow Files / All files access", Toast.LENGTH_LONG).show();
            }
        }
        return true;
    }

    // ---- actions

    private static void rename(final Activity a, final File f, final Runnable changed) {
        if (noAccess(a)) return;
        final EditText et = glassField(a, f.getName(), "New name");
        int dot = f.isFile() ? f.getName().lastIndexOf('.') : -1;
        et.setSelection(0, dot > 0 ? dot : f.getName().length());
        List<Item> items = new ArrayList<Item>();
        items.add(new Item("✏", "Rename", 0xff3b82f6, 0xff1d4ed8, new Runnable() {
            @Override public void run() {
                final String name = et.getText().toString().trim();
                if (name.isEmpty() || name.contains("/") || name.equals(f.getName())) return;
                work(a, "Renamed", changed, new Job() {
                    @Override public boolean run(List<String> touched) {
                        File dst = new File(f.getParentFile(), name);
                        if (dst.exists()) return false;
                        collect(f, touched);
                        boolean ok = f.renameTo(dst);
                        collect(dst, touched);
                        return ok;
                    }
                });
            }
        }));
        items.add(cancel());
        glass(a, "✏", "Rename", et, items);
    }

    private static void pickFolder(final Activity a, final List<File> files, final boolean move, final Runnable changed) {
        if (noAccess(a)) return;
        final File root = Environment.getExternalStorageDirectory();
        final List<File> dirs = new ArrayList<File>();
        File[] top = root.listFiles();
        if (top != null) {
            java.util.Arrays.sort(top);
            for (File d : top) {
                if (d.isDirectory() && !d.getName().startsWith(".") && !d.getName().equals("Android")) dirs.add(d);
            }
        }
        List<Item> items = new ArrayList<Item>();
        items.add(new Item("➕", "New folder…", 0xff22c55e, 0xff15803d, new Runnable() {
            @Override public void run() { newFolder(a, root, files, move, changed); }
        }));
        int[][] tones = {{0xfff59e0b, 0xffb45309}, {0xff14b8a6, 0xff0f766e}, {0xff3b82f6, 0xff1d4ed8}, {0xffa855f7, 0xff7e22ce}, {0xffec4899, 0xffbe185d}};
        for (int i = 0; i < dirs.size(); i++) {
            final File dir = dirs.get(i);
            int[] tc = tones[i % tones.length];
            items.add(new Item("📁", dir.getName(), tc[0], tc[1], new Runnable() {
                @Override public void run() { transfer(a, files, dir, move, changed); }
            }));
        }
        items.add(cancel());
        glass(a, move ? "📂" : "📋", move ? "Move to" : "Copy to", null, items);
    }

    private static void newFolder(final Activity a, final File root, final List<File> files, final boolean move, final Runnable changed) {
        final EditText et = glassField(a, "", "Folder name");
        List<Item> items = new ArrayList<Item>();
        items.add(new Item(move ? "📂" : "📋", move ? "Move here" : "Copy here", 0xff22c55e, 0xff15803d, new Runnable() {
            @Override public void run() {
                String n = et.getText().toString().trim();
                if (n.isEmpty() || n.contains("/") || n.equals(".") || n.equals("..")) return;
                File dir = new File(root, n);
                dir.mkdirs();
                transfer(a, files, dir, move, changed);
            }
        }));
        items.add(cancel());
        glass(a, "➕", "New folder", et, items);
    }

    private static void transfer(final Activity a, final List<File> files, final File dir, final boolean move, final Runnable changed) {
        work(a, move ? "Moved to " + dir.getName() : "Copied to " + dir.getName(), changed, new Job() {
            @Override public boolean run(List<String> touched) {
                boolean ok = true;
                for (File f : files) {
                    if (f.getParentFile() != null && f.getParentFile().equals(dir)) continue;
                    if (dir.getAbsolutePath().equals(f.getAbsolutePath()) || dir.getAbsolutePath().startsWith(f.getAbsolutePath() + "/")) { ok = false; continue; }   // a folder into itself
                    File dst = free(new File(dir, f.getName()));
                    if (move) collect(f, touched);
                    boolean done = move && f.renameTo(dst);
                    if (!done) {
                        done = copy(f, dst);
                        if (done && move) done = deleteAll(f);
                    }
                    collect(dst, touched);
                    ok &= done;
                }
                return ok;
            }
        });
    }

    private static void hide(final Activity a, final List<File> files, final boolean folder, final boolean on, final Runnable changed) {
        Set<String> s = hiddenSet(a);
        for (File f : files) {
            if (on) s.add(f.getAbsolutePath());
            else s.remove(f.getAbsolutePath());
            if (folder && f.isDirectory()) {
                try {
                    File nm = new File(f, ".nomedia");
                    if (on) nm.createNewFile();
                    else nm.delete();
                } catch (Throwable ignore) {}
            }
        }
        saveHidden(a, s);
        cache = s;
        Toast.makeText(a, on ? "Hidden" : "Visible again", Toast.LENGTH_SHORT).show();
        if (changed != null) changed.run();
    }

    static int hiddenCount(Context c) {
        return hiddenSet(c).size();
    }

    static void unhideAll(final Activity a, final Runnable changed) {
        Set<String> s = hiddenSet(a);
        for (String p : s) new File(p, ".nomedia").delete();
        s.clear();
        saveHidden(a, s);
        cache = s;
        Toast.makeText(a, "All hidden items are visible again", Toast.LENGTH_SHORT).show();
        if (changed != null) changed.run();
    }

    private static void confirmDelete(final Activity a, String label, final List<File> files, final boolean folder, final Runnable changed) {
        if (noAccess(a)) return;
        String what = folder ? "the folder \"" + label + "\" and everything in it" : files.size() == 1 ? "\"" + files.get(0).getName() + "\"" : files.size() + " files";
        List<Item> items = new ArrayList<Item>();
        items.add(cancel());                         // Cancel first: a stray OK never deletes anything
        items.add(new Item("🗑", "Delete", 0xffef4444, 0xffb91c1c, new Runnable() {
            @Override public void run() {
                work(a, "Deleted", changed, new Job() {
                    @Override public boolean run(List<String> touched) {
                        boolean ok = true;
                        for (File f : files) {
                            collect(f, touched);
                            ok &= deleteAll(f);
                        }
                        return ok;
                    }
                });
            }
        }));
        glass(a, "🗑", "Delete", glassText(a, "Delete " + what + "?\nThis cannot be undone."), items);
    }

    private static void properties(Activity a, String label, List<File> files, boolean folder) {
        long[] sz = {0, 0};
        long newest = 0;
        for (File f : files) {
            measure(f, sz);
            newest = Math.max(newest, f.lastModified());
        }
        StringBuilder sb = new StringBuilder();
        if (files.size() == 1) sb.append("Location: ").append(files.get(0).getAbsolutePath()).append("\n\n");
        else sb.append("Items: ").append(files.size()).append("\n\n");
        sb.append("Size: ").append(human(sz[0])).append("\n");
        if (folder || files.size() > 1) sb.append("Files: ").append(sz[1]).append("\n");
        if (newest > 0) sb.append("Modified: ").append(java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(newest)));
        List<Item> items = new ArrayList<Item>();
        items.add(new Item("✓", "OK", 0xff3b82f6, 0xff1d4ed8, null));
        glass(a, "ℹ", label, glassText(a, sb.toString()), items);
    }

    // ---- file helpers (run off the UI thread)

    private interface Job { boolean run(List<String> touched); }

    private static void work(final Activity a, final String okMsg, final Runnable changed, final Job job) {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<String> touched = new ArrayList<String>();
                boolean ok;
                try { ok = job.run(touched); } catch (Throwable t) { ok = false; }
                if (!touched.isEmpty()) {
                    try { MediaScannerConnection.scanFile(a.getApplicationContext(), touched.toArray(new String[0]), null, null); } catch (Throwable ignore) {}
                }
                final boolean fok = ok;
                UI.post(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(a, fok ? okMsg : "Could not finish: storage did not allow it", Toast.LENGTH_SHORT).show();
                        if (changed != null) changed.run();
                    }
                });
            }
        }, "stv-fileops").start();
    }

    private static File free(File f) {
        if (!f.exists()) return f;
        String n = f.getName(), base = n, ext = "";
        int dot = f.isDirectory() ? -1 : n.lastIndexOf('.');
        if (dot > 0) { base = n.substring(0, dot); ext = n.substring(dot); }
        for (int i = 1; i < 1000; i++) {
            File c = new File(f.getParentFile(), base + " (" + i + ")" + ext);
            if (!c.exists()) return c;
        }
        return f;
    }

    private static void collect(File f, List<String> out) {
        if (f.isDirectory()) {
            File[] k = f.listFiles();
            if (k != null) for (File c : k) collect(c, out);
        } else {
            out.add(f.getAbsolutePath());
        }
    }

    private static boolean copy(File src, File dst) {
        if (src.isDirectory()) {
            if (!dst.mkdirs() && !dst.isDirectory()) return false;
            File[] k = src.listFiles();
            boolean ok = true;
            if (k != null) for (File c : k) ok &= copy(c, new File(dst, c.getName()));
            return ok;
        }
        InputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(dst);
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return true;
        } catch (Throwable t) {
            dst.delete();
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignore) {}
            try { if (out != null) out.close(); } catch (Throwable ignore) {}
        }
    }

    private static boolean deleteAll(File f) {
        if (f.isDirectory()) {
            File[] k = f.listFiles();
            if (k != null) for (File c : k) deleteAll(c);
        }
        return f.delete() || !f.exists();
    }

    private static void measure(File f, long[] acc) {
        if (f.isDirectory()) {
            File[] k = f.listFiles();
            if (k != null) for (File c : k) measure(c, acc);
        } else {
            acc[0] += f.length();
            acc[1]++;
        }
    }

    private static String human(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024L * 1024) return String.format(java.util.Locale.US, "%.1f KB", b / 1024f);
        if (b < 1024L * 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB", b / 1048576f);
        return String.format(java.util.Locale.US, "%.2f GB", b / 1073741824f);
    }
}
