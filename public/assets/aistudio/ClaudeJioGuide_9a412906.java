package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/** Frosted crystal-glass JioTV channel guide with category tabs, Now/Next EPG, and D-pad instant tune. */
public final class ClaudeJioGuide {
    private static final java.util.concurrent.ExecutorService POOL = java.util.concurrent.Executors.newFixedThreadPool(3);
    private static final android.util.LruCache<String, android.graphics.Bitmap> LOGOS = new android.util.LruCache<String, android.graphics.Bitmap>(96);
    private static final java.util.Set<String> IN_FLIGHT = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    private static final String[] CATS = {"All", "\u2605 Favourites", "Entertainment", "Movies", "Music", "Sports", "News", "Kids", "Regional", "HD"};

    private static java.util.LinkedHashSet<String> loadJioFavs(Activity a) {
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>();
        try {
            String raw = a.getSharedPreferences("stv_jio_favs", android.content.Context.MODE_PRIVATE).getString("ids", "");
            for (String x : raw.split("\n")) if (x.length() > 0) s.add(x);
        } catch (Throwable ignore) {}
        return s;
    }

    private static void saveJioFavs(Activity a, java.util.Set<String> s) {
        try {
            StringBuilder sb = new StringBuilder();
            for (String x : s) sb.append(x).append('\n');
            a.getSharedPreferences("stv_jio_favs", android.content.Context.MODE_PRIVATE).edit().putString("ids", sb.toString()).apply();
        } catch (Throwable ignore) {}
    }

    private static java.lang.reflect.Method mChanNo, mName, mCurProg, mNextProg, mLogoUrl;
    private static java.lang.reflect.Method mProgTitle, mProgStart, mProgEnd, mPickLogo;
    private static java.util.Map<String, Object> barCache;
    private static boolean methodsInit;

    @SuppressWarnings("unchecked")
    private static void ensureMethods(Object sampleCh) {
        if (methodsInit || sampleCh == null) return;
        methodsInit = true;
        Class<?> cc = sampleCh.getClass();
        try { mChanNo = cc.getMethod("getChannelNumber"); } catch (Throwable ignore) {}
        try { mName = cc.getMethod("getName"); } catch (Throwable ignore) {}
        try { mCurProg = cc.getMethod("getCurrentProgram"); } catch (Throwable ignore) {}
        try { mNextProg = cc.getMethod("getNextProgram"); } catch (Throwable ignore) {}
        try { mLogoUrl = cc.getMethod("getLogoUrl"); } catch (Throwable ignore) {}
        try {
            Class<?> barCls = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar");
            Class<?> chArg = Class.forName("com.jio.jioplay.jiotvplustwo.models.Channel");
            mPickLogo = barCls.getMethod("pick", chArg);
            Object cm = barCls.getField("cache").get(null);
            if (cm instanceof java.util.Map) barCache = (java.util.Map<String, Object>) cm;
        } catch (Throwable ignore) {}
    }

    private static void ensureProgMethods(Object prog) {
        if (prog == null || mProgTitle != null) return;
        Class<?> pc = prog.getClass();
        try { mProgTitle = pc.getMethod("getTitle"); } catch (Throwable ignore) {}
        try { mProgStart = pc.getMethod("getStartEpoch"); } catch (Throwable ignore) {}
        try { mProgEnd = pc.getMethod("getEndEpoch"); } catch (Throwable ignore) {}
    }

    private static Object invoke(java.lang.reflect.Method m, Object o) {
        if (m == null || o == null) return null;
        try { return m.invoke(o); } catch (Throwable t) { return null; }
    }

    private static String safeName(Object ch) {
        Object o = invoke(mName, ch);
        if (o == null) return "";
        String s = String.valueOf(o).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static final class RowMeta {
        String chanName, title, nowLine, nextLine;
        String resolvedLogo, jioLogoUrl;
        boolean bad;
    }

    private static String hm(java.text.SimpleDateFormat fmt, Object epoch) {
        if (!(epoch instanceof Long)) return "";
        return fmt.format(new java.util.Date((Long) epoch));
    }

    private static android.graphics.drawable.Drawable tabBg(float dp, boolean selected, boolean focused) {
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                selected ? new int[]{0x7822d3ee, 0x480284c7} : (focused ? new int[]{0x48ffffff, 0x241e293b} : new int[]{0x4214284b, 0x2a091124}));
        gd.setCornerRadius(1000f);
        gd.setStroke(Math.max(1, Math.round((focused ? 2.2f : 1.2f) * dp)),
                focused ? 0xfffacc15 : (selected ? 0xff38bdf8 : 0x80bae6fd));
        GradientDrawable men = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x78ffffff, 0x1affffff, 0x00ffffff});
        men.setCornerRadius(1000f);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{gd, men});
        int m = Math.max(2, Math.round(3f * dp));
        ld.setLayerInset(1, m, Math.max(1, Math.round(1.5f * dp)), m, Math.round(14f * dp));
        return ld;
    }

    private static java.lang.ref.WeakReference<Dialog> activeDlg;

    static boolean isShowing() {
        Dialog d = activeDlg == null ? null : activeDlg.get();
        return d != null && d.isShowing();
    }

    static boolean dismissIfShowing() {
        Dialog d = activeDlg == null ? null : activeDlg.get();
        if (d != null && d.isShowing()) {
            try { d.dismiss(); } catch (Throwable ignore) {}
            return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public static boolean show(final Activity a) {
        return show(a, false);
    }

    public static boolean show(final Activity a, final boolean focusSearch) {
        try {
            ClaudeJioBar.hide();
            dismissIfShowing();
            Class<?> r9Class = Class.forName("J1.R9");
            Object u5 = null;
            try { u5 = r9Class.getField("a").get(null); } catch (Throwable t) { u5 = r9Class.getField("f2680a").get(null); }
            if (u5 == null) return false;
            final java.util.Map<String, Object> map = (java.util.Map<String, Object>) u5.getClass().getMethod("i1").invoke(u5);
            if (map == null || map.isEmpty()) return false;
            Object firstCh = null;
            for (Object v : map.values()) { if (v != null) { firstCh = v; break; } }
            ensureMethods(firstCh);

            final java.util.List<String> sorted = ClaudeX.sortedKeys(u5, map);
            if (sorted == null || sorted.isEmpty()) return false;
            final java.util.List<String> allKeys = new java.util.ArrayList<String>(sorted.size());
            final java.util.HashMap<String, Integer> chanNos = new java.util.HashMap<String, Integer>(sorted.size());
            final java.util.HashMap<String, Integer> chanRanks = new java.util.HashMap<String, Integer>(sorted.size());
            for (String k : sorted) {
                Object ch = map.get(k);
                String nm = safeName(ch);
                if (!ClaudeX.isValidJioChannel(k, ch, nm)) continue;
                allKeys.add(k);
                Object nx = invoke(mChanNo, ch);
                chanNos.put(k, nx instanceof Integer ? (Integer) nx : Integer.MAX_VALUE);
                chanRanks.put(k, ClaudeX.jioSortRank(ch, nm));
            }
            if (allKeys.isEmpty()) return false;
            final java.util.List<String> shownKeys = new java.util.ArrayList<String>(allKeys);

            String cur = null;
            try { cur = (String) u5.getClass().getMethod("p3").invoke(u5); } catch (Throwable ignore) {}
            final String curCid = cur;
            final android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
            final float dp = dm.density;
            final Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
            d.setCancelable(true);

            LinearLayout root = new LinearLayout(a);
            root.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xe8081224);
            bg.setCornerRadius(18 * dp);
            bg.setStroke(Math.max(1, Math.round(1.5f * dp)), 0x5522d3ee);
            root.setBackground(bg);
            root.setPadding((int) (18 * dp), (int) (14 * dp), (int) (18 * dp), (int) (14 * dp));

            LinearLayout head = new LinearLayout(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(0, 0, 0, (int) (8 * dp));
            final TextView title = new TextView(a);
            final boolean isTv = ClaudeTv.is(a);
            title.setText("TV Guide \u2022 " + shownKeys.size() + " channels" + (isTv ? "  (\u25C4/\u25BA page \u2022 OK tune \u2022 Back close)" : ""));
            title.setTextColor(Color.WHITE);
            title.setTextSize(17);
            title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
            final TextView close = new TextView(a);
            close.setText("\u2715");
            close.setTextColor(0xffffffff);
            close.setTextSize(18);
            close.setGravity(Gravity.CENTER);
            int closeSz = Math.round(44 * dp);
            GradientDrawable closeBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x70ef4444, 0x48991b1b});
            closeBg.setShape(GradientDrawable.OVAL);
            closeBg.setStroke(Math.max(1, Math.round(1.5f * dp)), 0xc8ffffff);
            GradientDrawable closeMen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xa8ffffff, 0x20ffffff, 0x00ffffff});
            closeMen.setShape(GradientDrawable.OVAL);
            android.graphics.drawable.LayerDrawable closeLd = new android.graphics.drawable.LayerDrawable(
                    new android.graphics.drawable.Drawable[]{closeBg, closeMen});
            int cm = Math.round(closeSz * 0.22f);
            closeLd.setLayerInset(1, cm, Math.max(1, Math.round(2f * dp)), cm, Math.round(closeSz * 0.58f));
            close.setBackground(closeLd);
            close.setContentDescription("Close TV Guide");
            close.setFocusable(true);
            close.setClickable(true);
            close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
            head.addView(close, new LinearLayout.LayoutParams(closeSz, closeSz));
            root.addView(head);

            final java.util.LinkedHashSet<String> favIds = loadJioFavs(a);
            final String[] searchQuery = new String[]{""};
            final android.widget.EditText searchBox = new android.widget.EditText(a);
            searchBox.setHint("Search channels...");
            searchBox.setHintTextColor(0x88cbd5e1);
            searchBox.setTextColor(Color.WHITE);
            searchBox.setTextSize(14f);
            searchBox.setSingleLine(true);
            GradientDrawable sbBg = new GradientDrawable();
            sbBg.setColor(0x280f172a);
            sbBg.setCornerRadius(14 * dp);
            sbBg.setStroke(Math.max(1, Math.round(1.2f * dp)), 0x6638bdf8);
            searchBox.setBackground(sbBg);
            searchBox.setPadding((int) (14 * dp), (int) (8 * dp), (int) (14 * dp), (int) (8 * dp));
            LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, -2);
            sblp.bottomMargin = (int) (8 * dp);
            root.addView(searchBox, sblp);

            final int[] activeCat = new int[]{0};
            final TextView[] tabViews = new TextView[CATS.length];
            final HorizontalScrollView tabScroll = new HorizontalScrollView(a);
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabScroll.setSmoothScrollingEnabled(true);
            LinearLayout tabRow = new LinearLayout(a);
            tabRow.setOrientation(LinearLayout.HORIZONTAL);
            tabRow.setPadding(0, 0, 0, (int) (10 * dp));
            tabScroll.addView(tabRow);
            root.addView(tabScroll, new LinearLayout.LayoutParams(-1, -2));

            final ListView lv = new ListView(a);
            lv.setDivider(null);
            lv.setFocusable(true);
            lv.setFocusableInTouchMode(true);
            lv.setItemsCanFocus(false);
            lv.setDrawSelectorOnTop(true);
            lv.setFastScrollEnabled(false);
            lv.setSmoothScrollbarEnabled(true);
            lv.setNestedScrollingEnabled(true);
            lv.setScrollbarFadingEnabled(false);
            lv.setVerticalScrollBarEnabled(true);

            GradientDrawable selBg = new GradientDrawable();
            selBg.setColor(0x3822d3ee);
            selBg.setCornerRadius(12 * dp);
            selBg.setStroke(Math.max(2, Math.round(2.5f * dp)), 0xff22d3ee);
            android.graphics.drawable.StateListDrawable selector = new android.graphics.drawable.StateListDrawable();
            selector.addState(new int[]{android.R.attr.state_selected}, selBg);
            selector.addState(new int[]{android.R.attr.state_focused}, selBg);
            selector.addState(new int[]{android.R.attr.state_pressed}, selBg);
            selector.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
            lv.setSelector(selector);

            final int boxPx = Math.round(58 * dp);
            final float crystalRad = boxPx * 0.22f;
            final int logoPad = Math.round(boxPx * 0.095f);
            final java.util.HashMap<String, RowMeta> metaCache = new java.util.HashMap<String, RowMeta>(allKeys.size());
            final java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("h:mm a", java.util.Locale.US);
            final BaseAdapter adapter = new BaseAdapter() {
                @Override public int getCount() { return shownKeys.size(); }
                @Override public Object getItem(int i) { return shownKeys.get(i); }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(int i, View cv, ViewGroup parent) {
                    LinearLayout row = (LinearLayout) cv;
                    if (row == null) {
                        row = new LinearLayout(a);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding((int) (10 * dp), (int) (7 * dp), (int) (10 * dp), (int) (7 * dp));
                        FrameLayout box = new FrameLayout(a);
                        box.setBackground(new ClaudeCornerFrame(0xff141724, crystalRad, false));
                        box.setTag(Integer.valueOf(0xff141724));
                        box.setClickable(false);
                        box.setFocusable(false);
                        if (android.os.Build.VERSION.SDK_INT >= 21) {
                            box.setClipToOutline(true);
                            box.setOutlineProvider(new android.view.ViewOutlineProvider() {
                                @Override public void getOutline(View v, android.graphics.Outline o) {
                                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), crystalRad);
                                }
                            });
                        }
                        ImageView iv = new ImageView(a);
                        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        iv.setPadding(logoPad, logoPad, logoPad, logoPad);
                        iv.setClickable(false);
                        iv.setFocusable(false);
                        box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                        row.addView(box, new LinearLayout.LayoutParams(boxPx, boxPx));
                        LinearLayout col = new LinearLayout(a);
                        col.setOrientation(LinearLayout.VERTICAL);
                        col.setPadding((int) (14 * dp), 0, 0, 0);
                        for (int t = 0; t < 3; t++) {
                            TextView tv = new TextView(a);
                            tv.setSingleLine(true);
                            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                            tv.setTextSize(t == 0 ? 17 : 13.5f);
                            tv.setTextColor(t == 0 ? Color.WHITE : t == 1 ? 0xff7dd3fc : 0xff94a3b8);
                            col.addView(tv);
                        }
                        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                    }
                    final String key = shownKeys.get(i);
                    RowMeta rm = metaCache.get(key);
                    if (rm == null) {
                        rm = new RowMeta();
                        Object ch = map.get(key);
                        Object cp = invoke(mCurProg, ch), np = invoke(mNextProg, ch);
                        ensureProgMethods(cp != null ? cp : np);
                        Integer noObj = chanNos.get(key);
                        int no = noObj == null ? Integer.MAX_VALUE : noObj;
                        String chNm = safeName(ch);
                        rm.chanName = chNm.isEmpty() ? (no == Integer.MAX_VALUE ? key : "Channel " + no) : chNm;
                        rm.bad = ClaudeX.BAD_CIDS.contains(key);
                        rm.title = (no == Integer.MAX_VALUE ? "" : no + "   ") + rm.chanName
                                + (key.equals(curCid) ? "   \u25B6 playing" : "") + (rm.bad ? "   (not in your plan)" : "");
                        Object nowT = invoke(mProgTitle, cp);
                        rm.nowLine = "Now: " + (nowT == null ? "-" : nowT + "  (" + hm(fmt, invoke(mProgStart, cp)) + " - " + hm(fmt, invoke(mProgEnd, cp)) + ")");
                        Object nextT = invoke(mProgTitle, np);
                        String next = nextT != null ? nextT + "  (" + hm(fmt, invoke(mProgStart, np)) + ")"
                                : (invoke(mProgEnd, cp) != null ? "next show at " + hm(fmt, invoke(mProgEnd, cp)) : "-");
                        rm.nextLine = "Next: " + next;
                        Object lgPick = invoke(mPickLogo, ch);
                        Object lgField = invoke(mLogoUrl, ch);
                        String u1 = ClaudeX.normalizeJioLogoUrl(lgPick == null ? null : String.valueOf(lgPick));
                        String u2 = u1.isEmpty() ? ClaudeX.normalizeJioLogoUrl(lgField == null ? null : String.valueOf(lgField)) : "";
                        rm.jioLogoUrl = !u1.isEmpty() ? u1 : u2;
                        rm.resolvedLogo = chNm.isEmpty() ? rm.jioLogoUrl : ClaudeMode.resolveChannelLogo(a, chNm, rm.jioLogoUrl);
                        metaCache.put(key, rm);
                    }
                    LinearLayout col = (LinearLayout) row.getChildAt(1);
                    ((TextView) col.getChildAt(0)).setText(rm.title);
                    ((TextView) col.getChildAt(1)).setText(rm.nowLine);
                    ((TextView) col.getChildAt(2)).setText(rm.nextLine);
                    row.setAlpha(rm.bad ? 0.5f : 1f);
                    row.setBackgroundColor(key.equals(curCid) ? 0x2a22d3ee : 0);
                    final FrameLayout box = (FrameLayout) row.getChildAt(0);
                    final ImageView iv = (ImageView) box.getChildAt(0);
                    ClaudeX.resetCrystalBox(box);
                    iv.setTag(key);
                    final String resolved = rm.resolvedLogo;
                    final String jioUrl = rm.jioLogoUrl;
                    final String cacheKey = (resolved != null && !resolved.isEmpty()) ? resolved : jioUrl;
                    android.graphics.Bitmap bm = (cacheKey == null || cacheKey.isEmpty()) ? null : LOGOS.get(cacheKey);
                    if (bm == null) {
                        bm = ClaudeX.peekCrystalLogo(resolved, jioUrl, barCache, boxPx);
                        if (bm != null && cacheKey != null && !cacheKey.isEmpty()) LOGOS.put(cacheKey, bm);
                    }
                    if (bm != null) {
                        ClaudeX.applyCrystalLogo(iv, bm);
                    } else {
                        iv.setImageBitmap(ClaudeX.crystalBadgeCached(rm.chanName, boxPx));
                        if (cacheKey != null && !cacheKey.isEmpty()) {
                            final String flightKey = key + "|" + cacheKey;
                            if (IN_FLIGHT.add(flightKey)) {
                                ClaudeX.loadCrystalLogoAsync(a, resolved, jioUrl, boxPx, barCache, POOL, new ClaudeX.JioLogoReady() {
                                    @Override public boolean want() {
                                        return d.isShowing() && key.equals(iv.getTag());
                                    }
                                    @Override public void onBitmap(android.graphics.Bitmap cleanBmp) {
                                        LOGOS.put(cacheKey, cleanBmp);
                                        if (d.isShowing() && key.equals(iv.getTag())) {
                                            ClaudeX.applyCrystalLogo(iv, cleanBmp);
                                        }
                                    }
                                    @Override public void onDone() {
                                        IN_FLIGHT.remove(flightKey);
                                    }
                                });
                            }
                        }
                    }
                    return row;
                }
            };
            lv.setAdapter(adapter);

            final Runnable applyFilter = new Runnable() {
                @Override public void run() {
                    shownKeys.clear();
                    int cat = activeCat[0];
                    String ql = searchQuery[0] == null ? "" : searchQuery[0].toLowerCase(java.util.Locale.US).trim();
                    for (String k : allKeys) {
                        if (cat == 1 && !favIds.contains(k)) continue;
                        if (cat == 9) {
                            String chNm = safeName(map.get(k));
                            if (!chNm.toUpperCase(java.util.Locale.US).contains("HD")) continue;
                        } else if (cat >= 2) {
                            Integer sr = chanRanks.get(k);
                            int r = sr == null ? 126 : sr;
                            int origCat = cat - 1;
                            if (!(origCat == 7 ? r >= 20 : (r % 10 == origCat))) continue;
                        }
                        if (!ql.isEmpty()) {
                            String chNm = safeName(map.get(k));
                            if (!chNm.toLowerCase(java.util.Locale.US).contains(ql)) continue;
                        }
                        shownKeys.add(k);
                    }
                    adapter.notifyDataSetChanged();
                    title.setText("TV Guide \u2022 " + CATS[cat] + " (" + shownKeys.size() + ")" + (isTv ? "  (\u25C4/\u25BA page \u2022 OK tune)" : ""));
                    for (int j = 0; j < tabViews.length; j++) {
                        if (tabViews[j] != null) {
                            tabViews[j].setBackground(tabBg(dp, activeCat[0] == j, tabViews[j].isFocused()));
                        }
                    }
                    int sel = curCid == null ? 0 : Math.max(0, shownKeys.indexOf(curCid));
                    if (!shownKeys.isEmpty()) lv.setSelectionFromTop(sel, sel == 0 ? 0 : Math.round(dm.heightPixels * 0.25f));
                }
            };
            searchBox.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(android.text.Editable s) {
                    searchQuery[0] = s == null ? "" : s.toString();
                    applyFilter.run();
                }
            });
            lv.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
                @Override public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    if (position < 0 || position >= shownKeys.size()) return true;
                    String k = shownKeys.get(position);
                    boolean added;
                    if (favIds.contains(k)) { favIds.remove(k); added = false; }
                    else { favIds.add(k); added = true; }
                    saveJioFavs(a, favIds);
                    android.widget.Toast.makeText(a, added ? "\u2605 Added to JioTV Favourites" : "Removed from Favourites", android.widget.Toast.LENGTH_SHORT).show();
                    if (activeCat[0] == 1) applyFilter.run();
                    return true;
                }
            });

            for (int i = 0; i < CATS.length; i++) {
                final int idx = i;
                final TextView tb = new TextView(a);
                tb.setText(CATS[i]);
                tb.setTextSize(13.5f);
                tb.setTextColor(Color.WHITE);
                tb.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                tb.setPadding((int) (14 * dp), (int) (6 * dp), (int) (14 * dp), (int) (6 * dp));
                tb.setBackground(tabBg(dp, idx == 0, false));
                tb.setFocusable(true);
                tb.setClickable(true);
                tb.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override public void onFocusChange(View v, boolean hasFocus) {
                        tb.setBackground(tabBg(dp, activeCat[0] == idx, hasFocus));
                        if (hasFocus) {
                            tabScroll.smoothScrollTo(Math.max(0, tb.getLeft() - Math.round(48 * dp)), 0);
                        }
                    }
                });
                tb.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        activeCat[0] = idx;
                        applyFilter.run();
                    }
                });
                tb.setOnKeyListener(new View.OnKeyListener() {
                    @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                            searchBox.requestFocus();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            lv.requestFocus();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                            activeCat[0] = idx;
                            applyFilter.run();
                            return true;
                        }
                        return false;
                    }
                });
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
                tlp.rightMargin = (int) (8 * dp);
                tabRow.addView(tb, tlp);
                tabViews[i] = tb;
            }

            lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
                @Override public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    if (position < 0 || position >= shownKeys.size()) return;
                    final String key = shownKeys.get(position);
                    d.dismiss();
                    android.util.Log.d("STVGUIDE", "guide pick " + key);
                    ClaudeX.tuneChannel(a, key);
                }
            });

            lv.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                    int pos = lv.getSelectedItemPosition();
                    if (pos < 0) pos = Math.max(0, lv.getFirstVisiblePosition());
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP && pos == 0) {
                        TextView targetTab = tabViews[activeCat[0]];
                        if (targetTab != null) { targetTab.requestFocus(); return true; }
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        int to = Math.max(0, pos - 8);
                        lv.setSelection(to);
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        int to = Math.min(shownKeys.size() - 1, pos + 8);
                        lv.setSelection(to);
                        return true;
                    }
                    return false;
                }
            });

            d.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() {
                @Override public boolean onKey(android.content.DialogInterface dialog, int keyCode, KeyEvent event) {
                    if (ClaudeHome.isTvSettingsKey(event)) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) return true;
                        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                            d.dismiss();
                            ClaudeHome.openTvSettings(a);
                        }
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_BACK) {
                        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) d.dismiss();
                        return true;
                    }
                    return false;
                }
            });

            root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));
            int sel = curCid == null ? 0 : Math.max(0, shownKeys.indexOf(curCid));
            d.setContentView(root);
            android.view.Window w = d.getWindow();
            w.setLayout((int) (dm.widthPixels * 0.72f), (int) (dm.heightPixels * 0.88f));
            w.setGravity(Gravity.CENTER);
            activeDlg = new java.lang.ref.WeakReference<Dialog>(d);
            d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                @Override public void onDismiss(android.content.DialogInterface dialog) {
                    if (activeDlg != null && activeDlg.get() == d) activeDlg = null;
                }
            });
            d.show();
            lv.setSelectionFromTop(sel, Math.round(dm.heightPixels * 0.30f));
            if (focusSearch) searchBox.requestFocus();
            else lv.requestFocus();
            android.util.Log.d("STVGUIDE", "ClaudeJioGuide shown " + shownKeys.size());
            return true;
        } catch (Throwable t) {
            android.util.Log.w("STVGUIDE", "ClaudeJioGuide failed: " + t);
            return false;
        }
    }
}
