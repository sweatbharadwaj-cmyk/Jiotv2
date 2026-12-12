package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * MX-style bottom control bar for the JioTV player (ClaudeMode.cur == 0).
 * Full TV-remote & touch controls: Home, Search, Channels | CH-, Play/Pause, CH+ | Ratio, Audio.
 * Every JioTV reflection call is guarded; nothing here may throw.
 */
final class ClaudeJioBar {
    private static final long AUTO_HIDE_MS = 5000L;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static FrameLayout bar;
    private static LinearLayout dock, epgRow, leftGroup, centerGroup, rightGroup;
    private static ClaudeGlass.ClaudeNeonPipeline epgPipe;
    private static TextView epgProgLbl, epgTimeLbl;
    private static Activity barAct;
    private static LinearLayout playItem, ratioItem, audioItem;
    private static final java.util.List<LinearLayout> ITEMS = new java.util.ArrayList<LinearLayout>();
    private static int focusIdx = 4;
    private static long hideAt;
    private static boolean ticking;
    private static volatile boolean epgReflectInit;
    private static java.lang.reflect.Field fR9a;
    private static java.lang.reflect.Method mP3, mI1, mChCurProg, mChNextProg, mPgTitle, mPgStart, mPgEnd;

    private ClaudeJioBar() {}

    // ------------------------------------------------------------------ public API

    static void show(final Activity a) {
        if (a == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) showNow(a);
        else H.post(new Runnable() { @Override public void run() { showNow(a); } });
    }

    static void hide() {
        if (Looper.myLooper() == Looper.getMainLooper()) hideNow();
        else H.post(new Runnable() { @Override public void run() { hideNow(); } });
    }

    static boolean isShowing() {
        FrameLayout b = bar;
        return b != null && b.getParent() != null && b.getVisibility() == View.VISIBLE;
    }

    /** Screen coordinates (as given to loginTouch). */
    static boolean isTouchOnBar(float x, float y) {
        try {
            if (!isShowing()) return false;
            return isPointInView(leftGroup, x, y)
                    || isPointInView(centerGroup, x, y)
                    || isPointInView(rightGroup, x, y);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isPointInView(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return x >= loc[0] && x <= loc[0] + v.getWidth() && y >= loc[1] && y <= loc[1] + v.getHeight();
    }

    /** D-pad & remote key handling while ClaudeJioBar is visible on TV. */
    static boolean handleKey(Activity a, KeyEvent e) {
        if (!isShowing() || ITEMS.isEmpty()) return false;
        int k = e.getKeyCode();
        int act = e.getAction();
        boolean isOk = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (act == KeyEvent.ACTION_DOWN) {
                int dir = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                int cur = Math.max(0, Math.min(ITEMS.size() - 1, currentFocusIndex()));
                int next = Math.max(0, Math.min(ITEMS.size() - 1, cur + dir));
                focusItem(next);
                extend();
            }
            return true;
        }
        if (isOk) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                int cur = Math.max(0, Math.min(ITEMS.size() - 1, currentFocusIndex()));
                LinearLayout target = ITEMS.get(cur);
                focusItem(cur);
                extend();
                target.performClick();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) hideNow();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK) {
            if (act == KeyEvent.ACTION_UP) hideNow();
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                extend();
                togglePlay(a);
            }
            return true;
        }
        return false;
    }

    static void togglePlayFromKey(Activity a) {
        if (a == null) return;
        togglePlay(a);
    }

    // ------------------------------------------------------------------ show / hide

    private static boolean allowed(Activity a) {
        try {
            if (a == null || a.isFinishing()) return false;
            if (ClaudeMode.cur != 0) return false;
            if (ClaudeHome.showing() || ClaudeSet.showing() || ClaudeYt.showing()) return false;
            if (ClaudeX.isTvGuideOpen() || ClaudeSwipe.isJioBrowseOrGuideOpen(a) || ClaudeX.jioWindowActive() || ClaudeX.isChannelBarOpen() || ClaudeJioGuide.isShowing()) return false;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void showNow(Activity a) {
        try {
            if (!allowed(a)) { hideNow(); return; }
            if (bar != null && barAct != a) hideNow();
            if (bar == null) build(a);
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.BOTTOM;
            if (bar.getParent() == null) decor.addView(bar, lp);
            else bar.setLayoutParams(lp);
            bar.setVisibility(View.VISIBLE);
            bar.bringToFront();
            ClaudeMode.removeFloatingHeader(a);
            setCornerGearVisible(decor, false);
            refresh(a);
            int defIdx = playItem != null ? ITEMS.indexOf(playItem) : 0;
            if (defIdx < 0) defIdx = 0;
            final int fi = defIdx;
            focusItem(fi);
            bar.post(new Runnable() {
                @Override public void run() {
                    if (isShowing() && fi < ITEMS.size()) focusItem(fi);
                }
            });
            hideAt = SystemClock.uptimeMillis() + AUTO_HIDE_MS;
            if (!ticking) { ticking = true; H.postDelayed(TICK, 250L); }
        } catch (Throwable t) {
            android.util.Log.d("STVJIOBAR", "show err " + t);
        }
    }

    private static void hideNow() {
        try {
            H.removeCallbacks(TICK);
            ticking = false;
            FrameLayout b = bar;
            bar = null;
            dock = epgRow = leftGroup = centerGroup = rightGroup = null;
            epgPipe = null;
            epgProgLbl = epgTimeLbl = null;
            barAct = null;
            playItem = ratioItem = audioItem = null;
            ITEMS.clear();
            focusIdx = 4;
            if (b != null) {
                android.view.ViewParent p = b.getParent();
                if (p instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) p;
                    vg.removeView(b);
                }
            }
        } catch (Throwable ignore) {}
    }

    private static void setCornerGearVisible(ViewGroup root, boolean visible) {
        if (root == null) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View c = root.getChildAt(i);
            if (c instanceof ClaudeCornerGear) {
                c.setVisibility(visible ? View.VISIBLE : View.GONE);
            }
        }
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            try {
                if (bar == null) { ticking = false; return; }
                if (!allowed(barAct) || SystemClock.uptimeMillis() >= hideAt) { hideNow(); return; }
                refresh(barAct);
                H.postDelayed(this, 250L);
            } catch (Throwable t) {
                ticking = false;
                hideNow();
            }
        }
    };

    private static void extend() { hideAt = SystemClock.uptimeMillis() + AUTO_HIDE_MS; }

    private static int currentFocusIndex() {
        for (int i = 0; i < ITEMS.size(); i++) {
            LinearLayout item = ITEMS.get(i);
            if (item.hasFocus() || item.isFocused()) {
                focusIdx = i;
                return i;
            }
        }
        return focusIdx;
    }

    private static void focusItem(int idx) {
        if (ITEMS.isEmpty()) return;
        focusIdx = Math.max(0, Math.min(ITEMS.size() - 1, idx));
        for (int i = 0; i < ITEMS.size(); i++) {
            LinearLayout box = ITEMS.get(i);
            boolean sel = (i == focusIdx);
            styleFocus(box, sel);
            if (sel) {
                try { box.requestFocus(); } catch (Throwable ignore) {}
            }
        }
    }

    // ------------------------------------------------------------------ building

    private static void build(final Activity a) {
        ITEMS.clear();
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int dw = dm.widthPixels;
        int edgeMargin = dp(a, 10);
        int bottomMargin = dp(a, 7);
        int groupPadH = dp(a, 2);
        int groupPadV = dp(a, 2);
        int btnGap = dp(a, 7);
        int minGroupGap = dp(a, 24);
        // Equal 1:1 square crystal glass slots (54dp) with guaranteed separation before centered CH-/Pause/CH+.
        int maxSlotForHalf = (dw / 2 - edgeMargin - 3 * groupPadH - 3 * btnGap - minGroupGap) * 2 / 9;
        int minSlot = dp(a, 26);
        int slotSize = Math.max(minSlot, Math.min(dp(a, 54), maxSlotForHalf));
        int orbSz = Math.min(dp(a, 42), Math.max(dp(a, 24), slotSize - dp(a, 14)));

        FrameLayout root = new FrameLayout(a);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setFocusable(false);
        try {
            root.setElevation(0f);
            root.setTranslationZ(60f);
        } catch (Throwable ignore) {}

        float den = dm.density;
        dock = new LinearLayout(a);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setClipChildren(false);
        dock.setClipToPadding(false);
        dock.setFocusable(false);

        epgRow = new LinearLayout(a);
        epgRow.setOrientation(LinearLayout.HORIZONTAL);
        epgRow.setGravity(Gravity.CENTER_VERTICAL);
        epgRow.setClickable(false);
        epgRow.setFocusable(false);
        epgRow.setVisibility(View.GONE);

        epgProgLbl = new TextView(a);
        epgProgLbl.setSingleLine(true);
        epgProgLbl.setEllipsize(TextUtils.TruncateAt.END);
        epgProgLbl.setTextColor(0xffe0f2fe);
        epgProgLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        epgProgLbl.setTypeface(Typeface.DEFAULT_BOLD);
        epgProgLbl.setMaxWidth(Math.max(dp(a, 140), dw / 3));
        epgProgLbl.setShadowLayer(6f * den, 0f, 1.5f * den, 0xdd000000);
        LinearLayout.LayoutParams tplp = new LinearLayout.LayoutParams(-2, -2);
        tplp.rightMargin = dp(a, 10);
        epgRow.addView(epgProgLbl, tplp);

        epgPipe = new ClaudeGlass.ClaudeNeonPipeline(a);
        epgRow.addView(epgPipe, new LinearLayout.LayoutParams(0, dp(a, 10), 1f));

        epgTimeLbl = new TextView(a);
        epgTimeLbl.setSingleLine(true);
        epgTimeLbl.setTextColor(0xffffffff);
        epgTimeLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        epgTimeLbl.setTypeface(Typeface.MONOSPACE);
        epgTimeLbl.setShadowLayer(6f * den, 0f, 1.5f * den, 0xdd000000);
        LinearLayout.LayoutParams tml = new LinearLayout.LayoutParams(-2, -2);
        tml.leftMargin = dp(a, 10);
        epgRow.addView(epgTimeLbl, tml);

        LinearLayout.LayoutParams erl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        erl.leftMargin = edgeMargin;
        erl.rightMargin = edgeMargin;
        erl.bottomMargin = dp(a, 5);
        dock.addView(epgRow, erl);

        FrameLayout btnBar = new FrameLayout(a);
        btnBar.setClipChildren(false);
        btnBar.setClipToPadding(false);
        btnBar.setFocusable(false);

        leftGroup = buildCapsule(a, groupPadH, groupPadV, slotSize);
        centerGroup = buildCapsule(a, groupPadH, groupPadV, slotSize);
        rightGroup = buildCapsule(a, groupPadH, groupPadV, slotSize);

        // Left (0..2): Home, Search, Channels
        item(a, leftGroup, orbSz, slotSize, 0, ClaudeIcon.HOME, "Home", new View.OnClickListener() {
            @Override public void onClick(View v) { onHome(a); }
        });
        item(a, leftGroup, orbSz, slotSize, btnGap, ClaudeIcon.SEARCH, "Search", new View.OnClickListener() {
            @Override public void onClick(View v) { onSearch(a); }
        });
        item(a, leftGroup, orbSz, slotSize, btnGap, ClaudeIcon.CHANNELS, "Channels", new View.OnClickListener() {
            @Override public void onClick(View v) { onChannels(a); }
        });

        // Center (3..5): CH-, Play/Pause, CH+
        item(a, centerGroup, orbSz, slotSize, 0, ClaudeIcon.PREV, "CH-", new View.OnClickListener() {
            @Override public void onClick(View v) { extend(); try { ClaudeX.stepChannel(a, -1); } catch (Throwable ignore) {} }
        });
        playItem = item(a, centerGroup, orbSz, slotSize, btnGap, ClaudeIcon.PAUSE, "Pause", new View.OnClickListener() {
            @Override public void onClick(View v) { extend(); togglePlay(a); }
        });
        item(a, centerGroup, orbSz, slotSize, btnGap, ClaudeIcon.NEXT, "CH+", new View.OnClickListener() {
            @Override public void onClick(View v) { extend(); try { ClaudeX.stepChannel(a, 1); } catch (Throwable ignore) {} }
        });

        // Right (6..7): Ratio, Audio
        ratioItem = item(a, rightGroup, orbSz, slotSize, 0, ClaudeIcon.ASPECT, ratioName(ratio(a)), new View.OnClickListener() {
            @Override public void onClick(View v) { extend(); cycleRatio(a); }
        });
        audioItem = item(a, rightGroup, orbSz, slotSize, btnGap, ClaudeIcon.AUDIO, "Audio", new View.OnClickListener() {
            @Override public void onClick(View v) { extend(); cycleAudio(a); }
        });

        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.gravity = Gravity.BOTTOM | Gravity.LEFT;
        llp.leftMargin = edgeMargin;
        llp.bottomMargin = bottomMargin;
        btnBar.addView(leftGroup, llp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        clp.bottomMargin = bottomMargin;
        btnBar.addView(centerGroup, clp);

        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
        rlp.rightMargin = edgeMargin;
        rlp.bottomMargin = bottomMargin;
        btnBar.addView(rightGroup, rlp);

        dock.addView(btnBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.BOTTOM;
        root.addView(dock, dlp);

        bar = root;
        barAct = a;
    }

    private static LinearLayout buildCapsule(Activity a, int padH, int padV, int slotSize) {
        LinearLayout cap = new LinearLayout(a);
        cap.setOrientation(LinearLayout.HORIZONTAL);
        cap.setGravity(Gravity.CENTER_VERTICAL);
        cap.setClickable(true);
        cap.setFocusable(false);
        cap.setClipChildren(false);
        cap.setClipToPadding(false);
        cap.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        cap.setBackground(null);
        cap.setPadding(padH, padV, padH, padV);
        return cap;
    }

    /** Crystal glass orb matching original .bak_center aesthetic (see-through body, top sheen, crisp bright rim). */
    static Drawable glassOrb(float density, int sizePx) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x3cffffff, 0x0cffffff});
        base.setShape(GradientDrawable.OVAL);
        base.setStroke(Math.max(1, Math.round(1.3f * density)), 0x80ffffff);
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x44ffffff, 0x10ffffff, 0x00ffffff});
        gloss.setShape(GradientDrawable.OVAL);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, gloss});
        int mx = Math.round(sizePx * 0.14f);
        int mt = Math.max(1, Math.round(sizePx * 0.04f));
        ld.setLayerInset(1, mx, mt, mx, Math.round(sizePx * 0.46f));
        return ld;
    }

    private static Drawable focusedGlassOrb(float density, int sizePx) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x5838bdf8, 0x261d4ed8});
        base.setShape(GradientDrawable.OVAL);
        base.setStroke(Math.max(2, Math.round(2.4f * density)), 0xe67dd3fc);
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x55ffffff, 0x14ffffff, 0x00ffffff});
        gloss.setShape(GradientDrawable.OVAL);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, gloss});
        int mx = Math.round(sizePx * 0.14f);
        int mt = Math.max(1, Math.round(sizePx * 0.04f));
        ld.setLayerInset(1, mx, mt, mx, Math.round(sizePx * 0.46f));
        return ld;
    }

    private static LinearLayout item(Activity a, LinearLayout row, final int orbSz, int slotSize, int leftGap, int icon, String labelText, View.OnClickListener l) {
        final int idx = ITEMS.size();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setClickable(true);
        box.setFocusable(true);
        box.setFocusableInTouchMode(false);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        box.setContentDescription(labelText);
        box.setOnClickListener(l);

        float den = a.getResources().getDisplayMetrics().density;
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new ClaudeIcon(icon, 0x00000000));
        int ip = Math.max(dp(a, 8), Math.round(orbSz * 0.24f));
        iv.setPadding(ip, ip, ip, ip);
        Drawable idleBg = glassOrb(den, orbSz);
        Drawable focBg = focusedGlassOrb(den, orbSz);
        iv.setBackground(idleBg);
        iv.setTag(new Drawable[]{idleBg, focBg});
        box.addView(iv, new LinearLayout.LayoutParams(orbSz, orbSz));

        TextView tv = new TextView(a);
        tv.setText(labelText);
        tv.setTextColor(0xd8e2e8f0);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        tv.setIncludeFontPadding(false);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setShadowLayer(4f * den, 0f, 1.5f * den, 0xdd000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(a, 2);
        box.addView(tv, tlp);

        box.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    focusIdx = idx;
                    extend();
                }
                styleFocus((LinearLayout) v, hasFocus);
            }
        });

        ITEMS.add(box);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(slotSize, slotSize);
        plp.leftMargin = leftGap;
        row.addView(box, plp);
        return box;
    }

    private static void styleFocus(LinearLayout box, boolean focused) {
        if (box == null) return;
        box.animate().cancel();
        box.animate().scaleX(focused ? 1.12f : 1f).scaleY(focused ? 1.12f : 1f).setDuration(110).start();
        try { box.setTranslationZ(focused ? 12f : 0f); } catch (Throwable ignore) {}
        if (box.getChildCount() > 0 && box.getChildAt(0) instanceof ImageView) {
            ImageView iv = (ImageView) box.getChildAt(0);
            Object tag = iv.getTag();
            if (tag instanceof Drawable[] && ((Drawable[]) tag).length >= 2) {
                iv.setBackground(((Drawable[]) tag)[focused ? 1 : 0]);
            }
        }
        if (box.getChildCount() > 1 && box.getChildAt(1) instanceof TextView) {
            TextView tv = (TextView) box.getChildAt(1);
            tv.setTextColor(focused ? 0xffffffff : 0xd8e2e8f0);
            tv.setTypeface(Typeface.create("sans-serif-medium", focused ? Typeface.BOLD : Typeface.NORMAL));
        }
    }

    private static void label(LinearLayout box, String text) {
        if (box != null && box.getChildCount() > 1 && box.getChildAt(1) instanceof TextView) {
            TextView tv = (TextView) box.getChildAt(1);
            if (!text.contentEquals(tv.getText())) tv.setText(text);
        }
    }

    private static void icon(LinearLayout box, int icon, String key) {
        if (box == null || box.getChildCount() < 1 || !(box.getChildAt(0) instanceof ImageView)) return;
        ImageView iv = (ImageView) box.getChildAt(0);
        if (key.equals(box.getTag())) return;
        box.setTag(key);
        iv.setImageDrawable(new ClaudeIcon(icon, 0x00000000));
    }

    /** Keeps play/pause, ratio and the audio item in step with the real state. */
    private static void refresh(Activity a) {
        try {
            boolean playing = isPlayWhenReady();
            icon(playItem, playing ? ClaudeIcon.PAUSE : ClaudeIcon.PLAY, playing ? "pause" : "play");
            label(playItem, playing ? "Pause" : "Play");
            label(ratioItem, ratioName(ratio(a)));
            if (audioItem != null) {
                java.util.List<Object[]> tr = audioTracks();
                if (tr.size() > 1) {
                    String n = "Audio";
                    for (Object[] t : tr) if ((Boolean) t[3]) { n = (String) t[2]; break; }
                    label(audioItem, n);
                    audioItem.setAlpha(1f);
                } else if (tr.size() == 1) {
                    label(audioItem, (String) tr.get(0)[2]);
                    audioItem.setAlpha(0.75f);
                } else {
                    label(audioItem, "Audio");
                    audioItem.setAlpha(0.75f);
                }
            }
            refreshEpg();
        } catch (Throwable ignore) {}
    }

    private static String fmtDurationMs(long ms) {
        long s = Math.max(0L, ms / 1000L);
        long h = s / 3600L, m = (s % 3600L) / 60L, x = s % 60L;
        return h > 0
                ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, x)
                : String.format(java.util.Locale.US, "%02d:%02d", m, x);
    }

    /** Real-time JioTV EPG elapsed / remaining progress bar (hidden when channel has no valid programme window). */
    private static void refreshEpg() {
        if (epgRow == null || epgPipe == null || epgTimeLbl == null) return;
        try {
            if (!epgReflectInit) {
                epgReflectInit = true;
                Class<?> r9Class = Class.forName("J1.R9");
                try { fR9a = r9Class.getField("a"); } catch (Throwable t) { fR9a = r9Class.getField("f2680a"); }
            }
            Object u5 = fR9a == null ? null : fR9a.get(null);
            if (u5 == null) { epgRow.setVisibility(View.GONE); return; }
            if (mP3 == null) mP3 = u5.getClass().getMethod("p3");
            if (mI1 == null) mI1 = u5.getClass().getMethod("i1");
            Object cidObj = mP3.invoke(u5);
            Object mapObj = mI1.invoke(u5);
            if (!(cidObj instanceof String) || !(mapObj instanceof java.util.Map)) { epgRow.setVisibility(View.GONE); return; }
            Object ch = ((java.util.Map<?, ?>) mapObj).get(cidObj);
            if (ch == null) { epgRow.setVisibility(View.GONE); return; }
            if (mChCurProg == null) mChCurProg = ch.getClass().getMethod("getCurrentProgram");
            if (mChNextProg == null) { try { mChNextProg = ch.getClass().getMethod("getNextProgram"); } catch (Throwable ignore) {} }
            Object cp = mChCurProg.invoke(ch);
            long nowMs = System.currentTimeMillis();
            long s = 0L, e = 0L;
            String title = "";
            for (int pass = 0; pass < 2; pass++) {
                Object pObj = pass == 0 ? cp : (mChNextProg != null ? mChNextProg.invoke(ch) : null);
                if (pObj == null) continue;
                if (mPgStart == null) {
                    Class<?> pc = pObj.getClass();
                    try { mPgTitle = pc.getMethod("getTitle"); } catch (Throwable ignore) {}
                    try { mPgStart = pc.getMethod("getStartEpoch"); } catch (Throwable ignore) {}
                    try { mPgEnd = pc.getMethod("getEndEpoch"); } catch (Throwable ignore) {}
                }
                Object so = mPgStart != null ? mPgStart.invoke(pObj) : null;
                Object eo = mPgEnd != null ? mPgEnd.invoke(pObj) : null;
                long cs = so instanceof Number ? ((Number) so).longValue() : 0L;
                long ce = eo instanceof Number ? ((Number) eo).longValue() : 0L;
                if (cs > 0L && cs < 100000000000L) cs *= 1000L;
                if (ce > 0L && ce < 100000000000L) ce *= 1000L;
                if (cs > 0L && ce > cs && (ce - cs) <= 18L * 3600000L && nowMs >= cs - 5000L && nowMs <= ce + 2000L) {
                    s = cs;
                    e = ce;
                    Object to = mPgTitle != null ? mPgTitle.invoke(pObj) : null;
                    title = to == null ? "" : String.valueOf(to).trim();
                    break;
                }
            }
            if (s <= 0L || e <= s) {
                epgRow.setVisibility(View.GONE);
                return;
            }
            long totalMs = e - s;
            long elapsedMs = Math.max(0L, Math.min(totalMs, nowMs - s));
            long remMs = Math.max(0L, e - nowMs);
            epgPipe.setProgress(elapsedMs / (float) totalMs);
            epgTimeLbl.setText(fmtDurationMs(elapsedMs) + " / " + fmtDurationMs(totalMs) + "  (-" + fmtDurationMs(remMs) + ")");
            if (epgProgLbl != null) {
                if (title.length() > 0) {
                    epgProgLbl.setText(title);
                    epgProgLbl.setVisibility(View.VISIBLE);
                } else {
                    epgProgLbl.setVisibility(View.GONE);
                }
            }
            epgRow.setVisibility(View.VISIBLE);
        } catch (Throwable ignore) {
            if (epgRow != null) epgRow.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------------ actions

    private static void onHome(Activity a) {
        try { hideNow(); } catch (Throwable ignore) {}
        try { ClaudeX.jioBarHome(a); } catch (Throwable t) { android.util.Log.d("STVJIOBAR", "home err " + t); }
    }

    private static void onChannels(Activity a) {
        try { hideNow(); } catch (Throwable ignore) {}
        try { ClaudeX.toggleBarFromKey(a); } catch (Throwable t) { android.util.Log.d("STVJIOBAR", "channels err " + t); }
    }

    private static void onSearch(Activity a) {
        try { hideNow(); } catch (Throwable ignore) {}
        try { ClaudeX.openGuideFromBar(a, true); } catch (Throwable t) { android.util.Log.d("STVJIOBAR", "search err " + t); }
    }

    private static Object player() {
        try {
            Object ex = Class.forName("J1.X6").getField("a").get(null);
            Object pl = ex == null ? null : ex.getClass().getField("a").get(ex);
            if (pl != null) return pl;
        } catch (Throwable ignore) {}
        try {
            synchronized (ClaudeX.PLAYERS) {
                Object best = null;
                for (java.lang.ref.WeakReference<Object> w : ClaudeX.PLAYERS) {
                    Object p = w.get();
                    if (p == null) continue;
                    int st = (Integer) Class.forName("androidx.media3.common.Player").getMethod("getPlaybackState").invoke(p);
                    if (st == 3) return p;
                    if (best == null && st != 1) best = p;
                }
                return best;
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private static boolean isPlayWhenReady() {
        try {
            Object p = player();
            if (p == null) return true;
            return (Boolean) Class.forName("androidx.media3.common.Player").getMethod("getPlayWhenReady").invoke(p);
        } catch (Throwable t) {
            return true;
        }
    }

    private static void togglePlay(Activity a) {
        try {
            Object p = player();
            if (p == null) return;
            Class<?> pc = Class.forName("androidx.media3.common.Player");
            boolean pwr = (Boolean) pc.getMethod("getPlayWhenReady").invoke(p);
            pc.getMethod("setPlayWhenReady", boolean.class).invoke(p, !pwr);
            refresh(a);
        } catch (Throwable t) {
            android.util.Log.d("STVJIOBAR", "play err " + t);
        }
    }

    private static int ratio(Context c) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE);
            if (!sp.getBoolean("jio_ratio_stretch_v1", false)) return 1;
            return Math.max(0, Math.min(2, sp.getInt("jio_ratio", 1)));
        } catch (Throwable t) {
            return 1;
        }
    }

    private static String ratioName(int m) {
        return m == 0 ? "Fit" : (m == 2 ? "Zoom" : "Stretch");
    }

    /** Stretch (1) -> Fit (0) -> Zoom (2) -> Stretch; same "jio_ratio" pref and live apply as the Settings Stretch row. */
    private static void cycleRatio(Activity a) {
        try {
            int cur = ratio(a);
            int next = cur == 1 ? 0 : (cur == 0 ? 2 : 1);
            ClaudeX.setJioResizeMode(a, next);
            label(ratioItem, ratioName(next));
            android.widget.Toast.makeText(a, "Ratio: " + ratioName(next), android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            android.util.Log.d("STVJIOBAR", "ratio err " + t);
        }
    }

    /** {group, trackIndex, name, selected} of every supported audio track of the Jio player. */
    private static java.util.List<Object[]> audioTracks() {
        java.util.List<Object[]> out = new java.util.ArrayList<Object[]>();
        try {
            Object p = player();
            if (p == null) return out;
            Object tracks = Class.forName("androidx.media3.common.Player").getMethod("getCurrentTracks").invoke(p);
            java.util.List<?> groups = (java.util.List<?>) tracks.getClass().getMethod("getGroups").invoke(tracks);
            int n = 0;
            for (Object g : groups) {
                if ((Integer) g.getClass().getMethod("getType").invoke(g) != 1) continue;     // C.TRACK_TYPE_AUDIO
                int len = g.getClass().getField("length").getInt(g);
                for (int i = 0; i < len; i++) {
                    if (!(Boolean) g.getClass().getMethod("isTrackSupported", int.class).invoke(g, i)) continue;
                    n++;
                    Object f = g.getClass().getMethod("getTrackFormat", int.class).invoke(g, i);
                    String lb = null, lang = null;
                    try { lb = (String) f.getClass().getField("label").get(f); } catch (Throwable ignore) {}
                    try { lang = (String) f.getClass().getField("language").get(f); } catch (Throwable ignore) {}
                    String name = lb != null && lb.length() > 0 ? lb : null;
                    if (name == null && lang != null && lang.length() > 0 && !"und".equals(lang)) {
                        try { name = new java.util.Locale(lang).getDisplayLanguage(); } catch (Throwable ignore) {}
                    }
                    if (name == null || name.length() == 0) name = "Audio " + n;
                    boolean sel = (Boolean) g.getClass().getMethod("isTrackSelected", int.class).invoke(g, i);
                    out.add(new Object[] {g, i, name, sel});
                }
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static void cycleAudio(Activity a) {
        try {
            java.util.List<Object[]> tr = audioTracks();
            if (tr.size() < 2) {
                String only = tr.size() == 1 ? (String) tr.get(0)[2] : "default";
                android.widget.Toast.makeText(a, "Audio: " + only + " (only 1 track)", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            int cur = 0;
            for (int i = 0; i < tr.size(); i++) if ((Boolean) tr.get(i)[3]) { cur = i; break; }
            Object[] nx = tr.get((cur + 1) % tr.size());
            Object p = player();
            if (p == null) return;
            Class<?> pl = Class.forName("androidx.media3.common.Player");
            Object params = pl.getMethod("getTrackSelectionParameters").invoke(p);
            Object b = params.getClass().getMethod("buildUpon").invoke(params);
            Object tg = nx[0].getClass().getMethod("getMediaTrackGroup").invoke(nx[0]);
            Object ov = Class.forName("androidx.media3.common.TrackSelectionOverride")
                    .getConstructor(Class.forName("androidx.media3.common.TrackGroup"), int.class).newInstance(tg, nx[1]);
            b.getClass().getMethod("setOverrideForType", Class.forName("androidx.media3.common.TrackSelectionOverride")).invoke(b, ov);
            pl.getMethod("setTrackSelectionParameters", Class.forName("androidx.media3.common.TrackSelectionParameters"))
                    .invoke(p, b.getClass().getMethod("build").invoke(b));
            label(audioItem, (String) nx[2]);
            android.widget.Toast.makeText(a, "Audio: " + nx[2], android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            android.util.Log.d("STVJIOBAR", "audio err " + t);
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
