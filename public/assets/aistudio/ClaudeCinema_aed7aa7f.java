package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * S.CINEMA+ HD - Native Hardware Accelerated Movies & Series Engine.
 * Features real working portals & streams:
 * - 🏰 Castle TV: Top Bollywood, Hindi Blockbusters & 2026/2025 Releases
 * - 🍿 MovieBox: Hollywood 4K, English FHD, Action & Global Blockbusters
 * - ⚡ PikaShow: South Indian Hindi Dubbed Hits, Regional Hits & Comedy
 * - 🔴 Netflix Hub: Netflix Originals & Movies
 * - 100% Real hardware-accelerated streaming via LibVLC / ExoPlayer (Zero webviews, zero fake streams).
 */
public final class ClaudeCinema {
    private ClaudeCinema() {}

    public static final class MovieItem {
        public final String category;
        public final String title;
        public final String streamUrl;
        public final String posterUrl;
        public final String year;
        public final String tag;

        public MovieItem(String category, String title, String streamUrl, String posterUrl, String year, String tag) {
            this.category = category != null ? category : "";
            this.title = title != null ? title : "";
            this.streamUrl = streamUrl != null ? streamUrl : "";
            this.posterUrl = posterUrl != null ? posterUrl : "";
            this.year = year != null ? year : "";
            this.tag = tag != null ? tag : "";
        }
    }

    private static final List<MovieItem> ALL_ITEMS = new ArrayList<MovieItem>();
    private static boolean catalogLoaded = false;
    private static final Handler UI_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService THREAD_POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> POSTER_CACHE = new LruCache<String, Bitmap>(180);

    // Main UI references
    private static FrameLayout rootLayout;
    private static FrameLayout catalogContainer;
    private static FrameLayout playerContainer;
    private static GridLayout movieGrid;
    private static ProgressBar loadingSpinner;
    private static TextView countBanner;
    private static EditText searchInput;
    private static LinearLayout catRowRef;

    // Player references
    private static MovieItem currentPlayingItem = null;
    private static boolean isPlaying = false;
    private static boolean isLocked = false;
    private static FrameLayout osdOverlay;
    private static TextView osdPlayBtn;
    private static TextView osdTimeText;
    private static TextView osdUnlockPill;
    private static LinearLayout osdTopBarRef, osdBottomBarRef;
    private static SeekBar osdSeekBar;
    private static boolean isTrackingSeek = false;
    private static int activeTab = 0;
    private static String activeQuery = "";

    public static boolean isPlayingFullscreen() {
        return playerContainer != null && playerContainer.getVisibility() == View.VISIBLE && !isLocked;
    }

    private static void syncCatPills(int dp) {
        if (catRowRef == null) return;
        for (int j = 0; j < catRowRef.getChildCount() && j < TAB_COLORS.length; j++) {
            View c = catRowRef.getChildAt(j);
            if (c instanceof TextView) {
                stylePill((TextView) c, j == activeTab, TAB_COLORS[j][0], TAB_COLORS[j][1], dp);
            }
        }
    }

    private static final String[] TAB_NAMES = {
        "🔥 All Movies",
        "🏰 Castle TV (Hindi)",
        "🍿 MovieBox (Hollywood)",
        "⚡ PikaShow (South Dubbed)",
        "🔴 Netflix Hub"
    };

    private static final int[][] TAB_COLORS = {
        {0xffe11d48, 0xff9f1239},
        {0xffe11d48, 0xffbe123c},
        {0xff0284c7, 0xff0369a1},
        {0xff8b5cf6, 0xff6d28d9},
        {0xffdc2626, 0xff991b1b}
    };

    static {
        ClaudeSet.register("CINEMA", new ClaudeSet.Extra() {
            @Override public String title() {
                return "S.CINEMA+ Controls";
            }

            @Override public void build(final Activity a, LinearLayout g) {
                for (int i = 0; i < TAB_NAMES.length; i++) {
                    final int tIdx = i;
                    String tName = TAB_NAMES[i];
                    ClaudeSet.check(a, g, tName, i == activeTab ? "Active" : "", i == activeTab, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            activeTab = tIdx;
                            ClaudeSet.close(a);
                            if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
                                closePlayer(a);
                            }
                            int dpSync = Math.max(1, Math.round(a.getResources().getDisplayMetrics().density));
                            syncCatPills(dpSync);
                            renderFilteredGrid(a);
                            ClaudeMode.set(a, 8);
                        }
                    });
                }
                if (activeQuery != null && !activeQuery.isEmpty()) {
                    ClaudeSet.row(a, g, ClaudeIcon.SEARCH, 0xff0284c7, "Clear Movie Search", null, false, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            activeQuery = "";
                            if (searchInput != null) searchInput.setText("");
                            renderFilteredGrid(a);
                            ClaudeSet.close(a);
                        }
                    });
                }
                ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xff10b981, "Reload Movie Catalog", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        catalogLoaded = false;
                        loadCatalogAsync(a);
                        ClaudeSet.close(a);
                    }
                });
                if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
                    ClaudeSet.row(a, g, ClaudeIcon.PREV, 0xffe11d48, "Stop Movie & Return to Catalog", null, false, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            closePlayer(a);
                            ClaudeSet.close(a);
                        }
                    });
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // CREATE MAIN VIEW
    // -------------------------------------------------------------------------
    public static View createView(final Activity a) {
        final DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final int dp = Math.max(1, Math.round(dm.density));

        rootLayout = new FrameLayout(a);
        rootLayout.setClipChildren(false);
        rootLayout.setClipToPadding(false);
        rootLayout.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF141840, 0xFF22124C, 0xFF0D1838}));

        // Layer 1: Catalog Browser
        catalogContainer = new FrameLayout(a);
        catalogContainer.setClipChildren(false);
        catalogContainer.setClipToPadding(false);
        buildCatalogUi(a, catalogContainer, dp, dm);
        rootLayout.addView(catalogContainer, new FrameLayout.LayoutParams(-1, -1));

        // Layer 2: Fullscreen Video Player (initially GONE)
        playerContainer = new FrameLayout(a);
        playerContainer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF141840, 0xFF22124C, 0xFF0D1838}));
        playerContainer.setVisibility(View.GONE);
        rootLayout.addView(playerContainer, new FrameLayout.LayoutParams(-1, -1));

        // Load Catalog
        loadCatalogAsync(a);

        return rootLayout;
    }

    private static void buildCatalogUi(final Activity a, FrameLayout parent, final int dp, final DisplayMetrics dm) {
        final boolean portraitPhone = dm.widthPixels < dm.heightPixels && (dm.widthPixels / dm.density) < 600f;
        final float d = dm.density;
        LinearLayout mainCol = new LinearLayout(a);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setClipChildren(false);
        mainCol.setClipToPadding(false);
        mainCol.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        // 1. TOP HEADER (Transparent Crystal 3D Glass Header)
        LinearLayout headerWrap = new LinearLayout(a);
        headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setClipChildren(false);
        headerWrap.setClipToPadding(false);
        headerWrap.setPadding(Math.round((portraitPhone ? 12 : 16) * d), Math.round(10 * d), Math.round((portraitPhone ? 12 : 16) * d), Math.round(8 * d));
        GradientDrawable hbg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x22081022, 0x10040814});
        hbg.setCornerRadius(18 * d);
        hbg.setStroke(Math.max(1, Math.round(d)), 0x66FFFFFF);
        headerWrap.setBackground(hbg);

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        // Back Orb (Returns to Home)
        int orbSz = Math.round(40 * d);
        ClaudeOrb backOrb = new ClaudeOrb(a, ClaudeIcon.PREV, 0xffe11d48, 0xffffffff);
        backOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                stop();
                ClaudeHome.show(a);
            }
        });
        header.addView(backOrb, new LinearLayout.LayoutParams(orbSz, orbSz));

        // Title Branding Box
        LinearLayout titleBox = new LinearLayout(a);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(Math.round(12 * d), 0, Math.round(8 * d), 0);

        TextView titleText = new TextView(a);
        titleText.setText("S.CINEMA+ HD");
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, portraitPhone ? 15 : 17);
        titleText.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));
        titleText.setTextColor(0xffffffff);
        titleText.setSingleLine(true);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(titleText);

        countBanner = new TextView(a);
        countBanner.setText("CASTLE TV • MOVIEBOX • PIKASHOW • NETFLIX • REAL HARDWARE STREAMS");
        countBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        countBanner.setTypeface(Typeface.DEFAULT_BOLD);
        countBanner.setTextColor(0xfffb7185);
        countBanner.setSingleLine(true);
        countBanner.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(countBanner);

        header.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1f));

        // Search Input Box
        searchInput = new EditText(a);
        searchInput.setHint("Search Movies & Series...");
        searchInput.setHintTextColor(0xff94a3b8);
        searchInput.setTextColor(0xffffffff);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        searchInput.setPadding(Math.round(12 * d), Math.round(8 * d), Math.round(12 * d), Math.round(8 * d));
        searchInput.setSingleLine(true);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setCornerRadius(18 * d);
        sbg.setColor(0xbb1e293b);
        sbg.setStroke(Math.max(1, Math.round(1 * d)), 0x8838bdf8);
        searchInput.setBackground(sbg);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                activeQuery = s.toString().trim();
                renderFilteredGrid(a);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        if (!portraitPhone) {
            int searchWidth = Math.min(Math.round(320 * d), dm.widthPixels / 3);
            header.addView(searchInput, new LinearLayout.LayoutParams(searchWidth, Math.round(38 * d)));
            View spacer = new View(a);
            header.addView(spacer, new LinearLayout.LayoutParams(Math.round(10 * d), 1));
        }

        // Reload Orb
        ClaudeOrb reloadOrb = new ClaudeOrb(a, ClaudeIcon.UPDATE, 0xff059669, 0xffffffff);
        reloadOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                catalogLoaded = false;
                loadCatalogAsync(a);
            }
        });
        header.addView(reloadOrb, new LinearLayout.LayoutParams(orbSz, orbSz));

        headerWrap.addView(header);
        if (portraitPhone) {
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, Math.round(40 * d));
            slp.topMargin = Math.round(8 * d);
            headerWrap.addView(searchInput, slp);
        }
        mainCol.addView(headerWrap);

        // 2. CATEGORY PILLS BAR
        HorizontalScrollView catScroll = new HorizontalScrollView(a);
        catScroll.setHorizontalScrollBarEnabled(false);
        catScroll.setClipChildren(false);
        catScroll.setClipToPadding(false);
        catScroll.setPadding(16 * dp, 8 * dp, 16 * dp, 10 * dp);

        final LinearLayout catRow = new LinearLayout(a);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setClipChildren(false);
        catRow.setClipToPadding(false);
        catRowRef = catRow;

        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int tabIdx = i;
            final TextView pill = new TextView(a);
            pill.setText(TAB_NAMES[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(16 * dp, 8 * dp, 16 * dp, 8 * dp);
            pill.setFocusable(true);
            pill.setClickable(true);

            stylePill(pill, i == activeTab, TAB_COLORS[i][0], TAB_COLORS[i][1], dp);
            ClaudeFileOps.focusRing(pill, 20 * dp);

            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeTab = tabIdx;
                    for (int j = 0; j < catRow.getChildCount(); j++) {
                        View c = catRow.getChildAt(j);
                        if (c instanceof TextView) {
                            stylePill((TextView) c, j == activeTab, TAB_COLORS[j][0], TAB_COLORS[j][1], dp);
                        }
                    }
                    renderFilteredGrid(a);
                }
            });

            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            plp.rightMargin = 8 * dp;
            catRow.addView(pill, plp);
        }

        catScroll.addView(catRow);
        mainCol.addView(catScroll);

        // 3. PROGRESS BAR / SPINNER
        loadingSpinner = new ProgressBar(a);
        loadingSpinner.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams lsp = new FrameLayout.LayoutParams(48 * dp, 48 * dp, Gravity.CENTER);
        parent.addView(loadingSpinner, lsp);

        // 4. SCROLLABLE MOVIE GRID
        ScrollView gridScroll = new ScrollView(a);
        gridScroll.setFillViewport(true);
        gridScroll.setVerticalScrollBarEnabled(true);
        gridScroll.setClipChildren(true);
        gridScroll.setClipToPadding(true);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            gridScroll.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
            gridScroll.setClipToOutline(true);
        }

        movieGrid = new GridLayout(a);
        int cols = Math.max(portraitPhone ? 2 : 3, Math.min(6, Math.round((dm.widthPixels - 32 * d) / (140 * d))));
        movieGrid.setColumnCount(cols);
        movieGrid.setClipChildren(false);
        movieGrid.setClipToPadding(false);
        movieGrid.setPadding(16 * dp, 12 * dp, 16 * dp, 72 * dp);

        gridScroll.addView(movieGrid, new FrameLayout.LayoutParams(-1, -2));
        mainCol.addView(gridScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        parent.addView(mainCol, new FrameLayout.LayoutParams(-1, -1));
    }

    private static void stylePill(TextView pill, boolean selected, int c1, int c2, int dp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(20 * dp);
        if (selected) {
            gd.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            gd.setColors(new int[] {c1, c2});
            gd.setStroke(2 * dp, 0xffffffff);
            pill.setTextColor(0xffffffff);
        } else {
            gd.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            gd.setColors(new int[] {0x4414284b, 0x2a081124});
            gd.setStroke(Math.max(1, dp), 0x88bae6fd);
            pill.setTextColor(0xf2ffffff);
        }
        GradientDrawable men = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {selected ? 0x72ffffff : 0x56ffffff, 0x12ffffff, 0x00ffffff});
        men.setCornerRadius(20 * dp);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {gd, men});
        ld.setLayerInset(1, 5 * dp, 1 * dp, 5 * dp, 14 * dp);
        pill.setBackground(ld);
    }

    // -------------------------------------------------------------------------
    // CATALOG ASYNC LOADER
    // -------------------------------------------------------------------------
    private static void loadCatalogAsync(final Activity a) {
        if (catalogLoaded && !ALL_ITEMS.isEmpty()) {
            if (loadingSpinner != null) loadingSpinner.setVisibility(View.GONE);
            renderFilteredGrid(a);
            return;
        }

        if (loadingSpinner != null) loadingSpinner.setVisibility(View.VISIBLE);

        THREAD_POOL.execute(new Runnable() {
            @Override public void run() {
                final List<MovieItem> loaded = new ArrayList<MovieItem>();
                try {
                    InputStream is = a.getAssets().open("cinema_catalog.tsv");
                    BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                    String line;
                    while ((line = br.readLine()) != null) {
                        String[] parts = line.split("\t");
                        if (parts.length >= 3) {
                            String cat = parts[0].trim();
                            String title = parts[1].trim();
                            String url = parts[2].trim();
                            String poster = parts.length > 3 ? parts[3].trim() : "";
                            String year = parts.length > 4 ? parts[4].trim() : "";
                            String tag = parts.length > 5 ? parts[5].trim() : "";
                            loaded.add(new MovieItem(cat, title, url, poster, year, tag));
                        }
                    }
                    br.close();
                } catch (Throwable t) {
                    android.util.Log.w("ClaudeCinema", "Catalog asset missing/unreadable", t);
                }

                UI_HANDLER.post(new Runnable() {
                    @Override public void run() {
                        ALL_ITEMS.clear();
                        ALL_ITEMS.addAll(loaded);
                        catalogLoaded = true;
                        if (loadingSpinner != null) loadingSpinner.setVisibility(View.GONE);
                        if (countBanner != null) {
                            countBanner.setText(ALL_ITEMS.isEmpty()
                                    ? "S.CINEMA+ HD • 0 TITLES LOADED (CATALOG ASSET MISSING)"
                                    : "READY: " + ALL_ITEMS.size() + " HD MOVIES & STREAMS AVAILABLE • TAP ANY TO PLAY DIRECTLY");
                        }
                        renderFilteredGrid(a);
                    }
                });
            }
        });
    }

    // -------------------------------------------------------------------------
    // RENDER FILTERED GRID
    // -------------------------------------------------------------------------
    private static void renderFilteredGrid(final Activity a) {
        if (movieGrid == null || a == null || a.isFinishing()) return;

        movieGrid.removeAllViews();
        final DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final float d = dm.density;
        final int dp = Math.max(1, Math.round(d));
        final boolean portraitPhone = dm.widthPixels < dm.heightPixels && (dm.widthPixels / d) < 600f;

        int cols = Math.max(portraitPhone ? 2 : 3, Math.min(6, Math.round((dm.widthPixels - 32 * d) / (140 * d))));
        movieGrid.setColumnCount(cols);

        int cardWidth = Math.round((dm.widthPixels - 32 * d - (cols - 1) * 8 * d) / cols);
        int cardHeight = Math.round(cardWidth * 1.65f);

        String q = activeQuery.toLowerCase(Locale.US);

        int addedCount = 0;
        for (int i = 0; i < ALL_ITEMS.size(); i++) {
            final MovieItem item = ALL_ITEMS.get(i);

            // Tab filter
            if (activeTab == 1 && !item.category.contains("Castle")) continue;
            if (activeTab == 2 && !item.category.contains("MovieBox")) continue;
            if (activeTab == 3 && !item.category.contains("PikaShow")) continue;
            if (activeTab == 4 && !item.category.contains("Netflix")) continue;

            // Search filter
            if (q.length() > 0 && !item.title.toLowerCase(Locale.US).contains(q) && !item.category.toLowerCase(Locale.US).contains(q)) {
                continue;
            }

            View card = createMovieCard(a, item, cardWidth, cardHeight, dp);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = cardWidth;
            glp.height = cardHeight;
            glp.setMargins(3 * dp, 4 * dp, 3 * dp, 4 * dp);
            card.setLayoutParams(glp);

            movieGrid.addView(card);
            addedCount++;
            if (addedCount >= 180) break; // Display top 180 matching movies for silky smooth 60fps scrolling
        }

        if (countBanner != null) {
            String tabLabel = activeTab < TAB_NAMES.length ? TAB_NAMES[activeTab] : "Cinema";
            countBanner.setText(tabLabel + " • " + addedCount + " Movies Shown • 100% Zero Ads Hardware Player");
        }
        if (addedCount > 0 && movieGrid != null && !ClaudeSet.showing()
                && (playerContainer == null || playerContainer.getVisibility() != View.VISIBLE)) {
            View cf = a.getCurrentFocus();
            boolean keepCurrent = cf != null && cf != rootLayout && cf != catalogContainer;
            if (!keepCurrent) {
                final View firstCard = movieGrid.getChildAt(0);
                if (firstCard != null) {
                    firstCard.post(new Runnable() {
                        @Override public void run() {
                            if (rootLayout != null && !ClaudeSet.showing()
                                    && (playerContainer == null || playerContainer.getVisibility() != View.VISIBLE)) {
                                firstCard.requestFocus();
                            }
                        }
                    });
                }
            }
        }
    }

    private static View createMovieCard(final Activity a, final MovieItem item, int w, int h, final int dp) {
        final FrameLayout card = new FrameLayout(a);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8f * dp);
                }
            });
        }
        GradientDrawable cbg = new GradientDrawable();
        cbg.setCornerRadius(8 * dp);
        cbg.setColor(0xff111827);
        cbg.setStroke(1 * dp, 0x44374151);
        card.setBackground(cbg);
        card.setElevation(6 * dp);

        // Poster Image View
        final ImageView poster = new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(poster, new FrameLayout.LayoutParams(-1, -1));

        // Asynchronously load poster bitmap
        bindPoster(a, item, poster, dp);

        // Top-Right Badge (Year or LIVE badge)
        if (item.year.length() > 0 || item.category.contains("Live")) {
            TextView badge = new TextView(a);
            String bText = item.category.contains("Live") ? "🔴 LIVE" : item.year;
            badge.setText(bText);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setTextColor(0xffffffff);
            badge.setPadding(6 * dp, 2 * dp, 6 * dp, 2 * dp);

            GradientDrawable bbg = new GradientDrawable();
            bbg.setCornerRadius(6 * dp);
            bbg.setColor(item.category.contains("Live") ? 0xdde11d48 : 0xcc000000);
            badge.setBackground(bbg);

            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            blp.setMargins(0, 6 * dp, 6 * dp, 0);
            card.addView(badge, blp);
        }

        // Bottom Frosted Title Strip
        LinearLayout titleStrip = new LinearLayout(a);
        titleStrip.setOrientation(LinearLayout.VERTICAL);
        titleStrip.setPadding(8 * dp, 6 * dp, 8 * dp, 8 * dp);
        titleStrip.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] {0xf5090d16, 0xcc090d16, 0x00000000}));

        TextView titleText = new TextView(a);
        titleText.setText(item.title);
        titleText.setTextColor(0xffffffff);
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        titleText.setMaxLines(2);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        titleStrip.addView(titleText);

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        card.addView(titleStrip, tlp);

        // Shine overlay for polish (like Live TV wheel pills)
        android.view.View shine = new android.view.View(a);
        shine.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x33ffffff, 0x00ffffff, 0x33ffffff}));
        shine.setClickable(false);
        shine.setFocusable(false);
        shine.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        card.addView(shine);

        // On Click -> Play Movie directly!
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playMovie(a, item);
            }
        });
        ClaudeFileOps.focusRing(card, 8 * dp);

        card.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start();
                }
                return false;
            }
        });

        return card;
    }

    private static void bindPoster(final Context ctx, final MovieItem item, final ImageView iv, final int dp) {
        if (item.posterUrl == null || item.posterUrl.length() == 0) {
            iv.setImageBitmap(generateFallbackPoster(item.title, item.category, dp));
            return;
        }

        final String url = item.posterUrl;
        iv.setTag(url);

        Bitmap cached = POSTER_CACHE.get(url);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }

        // Placeholder while downloading
        iv.setImageBitmap(generateFallbackPoster(item.title, item.category, dp));

        THREAD_POOL.execute(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(4000);
                    conn.setReadTimeout(5000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    conn.connect();
                    if (conn.getResponseCode() == 200) {
                        InputStream in = conn.getInputStream();
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inSampleSize = 2; // Downsample 2x to save RAM
                        final Bitmap bm = BitmapFactory.decodeStream(in, null, opts);
                        in.close();
                        if (bm != null) {
                            POSTER_CACHE.put(url, bm);
                            UI_HANDLER.post(new Runnable() {
                                @Override public void run() {
                                    if (url.equals(iv.getTag())) {
                                        iv.setImageBitmap(bm);
                                    }
                                }
                            });
                        }
                    }
                } catch (Throwable ignore) {} finally {
                    try { if (conn != null) conn.disconnect(); } catch (Throwable ignore) {}
                }
            }
        });
    }

    private static Bitmap generateFallbackPoster(String title, String category, int dp) {
        String key = "__fallback__" + category + "_" + dp;
        Bitmap cached = POSTER_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        int w = 180 * dp;
        int h = 260 * dp;
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);

        int c1 = 0xff1e293b;
        int c2 = 0xff0f172a;
        if (category.contains("Castle")) { c1 = 0xff881337; c2 = 0xff4c0519; }
        else if (category.contains("MovieBox")) { c1 = 0xff0369a1; c2 = 0xff082f49; }
        else if (category.contains("PikaShow")) { c1 = 0xff5b21b6; c2 = 0xff2e1065; }
        else if (category.contains("Netflix")) { c1 = 0xff991b1b; c2 = 0xff450a0a; }

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(0, 0, 0, h, c1, c2, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Film icon in center
        p.setColor(0x44ffffff);
        c.drawCircle(w / 2f, h * 0.42f, 32 * dp, p);
        p.setColor(0xffffffff);
        android.graphics.Path tri = new android.graphics.Path();
        tri.moveTo(w / 2f - 10 * dp, h * 0.42f - 16 * dp);
        tri.lineTo(w / 2f + 16 * dp, h * 0.42f);
        tri.lineTo(w / 2f - 10 * dp, h * 0.42f + 16 * dp);
        tri.close();
        c.drawPath(tri, p);

        // Category Tag
        p.setTextSize(13 * dp);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xfffda4af);
        c.drawText(category.toUpperCase(Locale.US), w / 2f, h * 0.72f, p);
        POSTER_CACHE.put("__fallback__" + category + "_" + dp, bm);
        return bm;
    }

    // -------------------------------------------------------------------------
    // HARDWARE VIDEO PLAYER (LibVLC / ExoPlayer)
    // -------------------------------------------------------------------------
    public static void playMovie(final Activity a, final MovieItem item) {
        if (a == null || item == null || item.streamUrl.length() == 0) return;

        // Stop active audio/modes BEFORE toggling containers because ClaudeMode.stopAudio()
        // invokes ClaudeCinema.stop(), which hides playerContainer and restores catalogContainer.
        ClaudeMode.stopAudio();
        try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
        ClaudeImPlayer.load(a.getApplicationContext());
        ClaudeImPlayer.stop();
        ClaudeImPlayer.detachHost();

        currentPlayingItem = item;
        catalogContainer.setVisibility(View.GONE);
        playerContainer.removeAllViews();
        playerContainer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF141840, 0xFF22124C, 0xFF0D1838}));
        playerContainer.setVisibility(View.VISIBLE);

        final int dp = Math.max(1, Math.round(a.getResources().getDisplayMetrics().density));

        // 1. Hardware Video Surface (iMPlayer)
        isLocked = false;
        ClaudeImPlayer.Host vh = ClaudeImPlayer.host(a);
        vh.setVisibility(View.VISIBLE);
        ClaudeImPlayer.setSurfacesVisible(true);
        try { vh.setKeepScreenOn(true); } catch (Throwable ignore) {}
        vh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (!isLocked) toggleOsd(); else wakeUnlockPill(); }
        });
        playerContainer.setClickable(true);
        playerContainer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (!isLocked) toggleOsd(); else wakeUnlockPill(); }
        });
        playerContainer.addView(vh, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        // 2. Play Stream
        final int gen = ++playGen;
        isPlaying = true;
        ClaudeImPlayer.play(a.getApplicationContext(), item.streamUrl, "", new ClaudeImPlayer.CB() {
            @Override public void ready() {
                if (gen != playGen) return;
                isPlaying = true;
                if (playerContainer != null) playerContainer.setBackgroundColor(0xff000000);
                if (osdPlayBtn != null) osdPlayBtn.setText("❚❚");
                startPositionTicker();
            }
            @Override public void error(String code) {
                if (gen != playGen) return;
                isPlaying = false;
                UI_HANDLER.removeCallbacks(POSITION_TICKER);
                if (osdPlayBtn != null) osdPlayBtn.setText("▶");
                try { Toast.makeText(a.getApplicationContext(), "Buffering or stream connection issue: " + item.title, Toast.LENGTH_SHORT).show(); } catch (Throwable ignore) {}
            }
        });

        // 3. OSD Overlay Layer
        osdOverlay = buildPlayerOsd(a, item, dp);
        playerContainer.addView(osdOverlay, new FrameLayout.LayoutParams(-1, -1));

        resetOsdTimeout();
        if (osdPlayBtn != null) osdPlayBtn.post(new Runnable() {
            @Override public void run() { if (osdPlayBtn != null) osdPlayBtn.requestFocus(); }
        });
    }

    private static FrameLayout buildPlayerOsd(final Activity a, final MovieItem item, final int dp) {
        final FrameLayout osd = new FrameLayout(a);

        // Click on screen toggles OSD visibility
        osd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleOsd();
            }
        });
        osd.setFocusable(true);
        osd.setOnKeyListener(OSD_KEYS);
        if (playerContainer != null) {
            playerContainer.setFocusable(true);
            playerContainer.setOnKeyListener(OSD_KEYS);
        }

        // Top Bar: Back, Title, Category Badge (crystal glass header)
        LinearLayout topBar = new LinearLayout(a);
        osdTopBarRef = topBar;
        topBar.setClickable(true);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(20 * dp, 14 * dp, 20 * dp, 14 * dp);
        topBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xd8050b18, 0x7a050b18, 0x00000000}));

        ClaudeOrb closeOrb = new ClaudeOrb(a, ClaudeIcon.PREV, 0xffe11d48, 0xffffffff);
        closeOrb.setFocusable(true);
        closeOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closePlayer(a);
            }
        });
        topBar.addView(closeOrb, new LinearLayout.LayoutParams(40 * dp, 40 * dp));

        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(16 * dp, 0, 0, 0);

        TextView tvTitle = new TextView(a);
        tvTitle.setText(item.title);
        tvTitle.setTextColor(0xffffffff);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvTitle.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(a);
        tvSub.setText(item.category + " • " + (item.year.length() > 0 ? item.year : "HD") + " • Real Live Hardware Stream");
        tvSub.setTextColor(0xfffb7185);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvSub.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(tvSub);

        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));
        osd.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Center Glassy Play/Pause Button
        osdPlayBtn = new TextView(a);
        osdPlayBtn.setText("❚❚");
        osdPlayBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        osdPlayBtn.setTextColor(0xffffffff);
        osdPlayBtn.setGravity(Gravity.CENTER);
        osdPlayBtn.setTypeface(Typeface.DEFAULT_BOLD);
        osdPlayBtn.setClickable(true);
        osdPlayBtn.setFocusable(true);

        GradientDrawable pbg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xd8be123c, 0xc8881337, 0xd80f172a});
        pbg.setShape(GradientDrawable.OVAL);
        pbg.setStroke(2 * dp, 0xd8ffffff);
        GradientDrawable pMen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xb8ffffff, 0x2affffff, 0x00ffffff});
        pMen.setShape(GradientDrawable.OVAL);
        GradientDrawable pCaus = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x00ffffff, 0x66fda4af});
        pCaus.setShape(GradientDrawable.OVAL);
        android.graphics.drawable.LayerDrawable pLd = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {pbg, pMen, pCaus});
        pLd.setLayerInset(1, 10 * dp, 2 * dp, 10 * dp, 42 * dp);
        pLd.setLayerInset(2, 14 * dp, 54 * dp, 14 * dp, 2 * dp);
        osdPlayBtn.setBackground(pLd);
        ClaudeFileOps.focusRing(osdPlayBtn, 36 * dp);

        osdPlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long dur = ClaudeImPlayer.duration();
                long pos = ClaudeImPlayer.position();
                if (!isPlaying && dur > 0 && pos >= dur - 450) ClaudeImPlayer.seek(0);
                isPlaying = !isPlaying;
                ClaudeImPlayer.setPlaying(isPlaying);
                osdPlayBtn.setText(isPlaying ? "❚❚" : "▶");
                if (isPlaying) startPositionTicker();
                resetOsdTimeout();
            }
        });

        FrameLayout.LayoutParams cplp = new FrameLayout.LayoutParams(72 * dp, 72 * dp, Gravity.CENTER);
        osd.addView(osdPlayBtn, cplp);

        // Unlock pill shown while screen lock is active
        osdUnlockPill = createSkipBtn(a, "\uD83D\uDD12  Screen Locked \u2022 Tap to Unlock", dp);
        osdUnlockPill.setVisibility(View.GONE);
        osdUnlockPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isLocked = false;
                if (osdUnlockPill != null) osdUnlockPill.setVisibility(View.GONE);
                if (osdTopBarRef != null) osdTopBarRef.setVisibility(View.VISIBLE);
                if (osdPlayBtn != null) osdPlayBtn.setVisibility(View.VISIBLE);
                if (osdBottomBarRef != null) osdBottomBarRef.setVisibility(View.VISIBLE);
                resetOsdTimeout();
            }
        });
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        ulp.bottomMargin = 28 * dp;
        osd.addView(osdUnlockPill, ulp);

        // Bottom Controls Bar (SeekBar, Time, Skip / Ratio / Audio / CC / Speed / Lock)
        LinearLayout bottomBar = new LinearLayout(a);
        osdBottomBarRef = bottomBar;
        bottomBar.setClickable(true);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(24 * dp, 14 * dp, 24 * dp, 18 * dp);
        bottomBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] {0xe2050b18, 0x8a050b18, 0x00000000}));

        // Time Indicator Text
        osdTimeText = new TextView(a);
        osdTimeText.setText("00:00 / 00:00");
        osdTimeText.setTextColor(0xffe2e8f0);
        osdTimeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        osdTimeText.setTypeface(Typeface.DEFAULT_BOLD);
        bottomBar.addView(osdTimeText);

        // Seek Bar
        osdSeekBar = new SeekBar(a);
        osdSeekBar.setMax(1000);
        osdSeekBar.setProgress(0);
        osdSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    long dur = ClaudeImPlayer.duration();
                    if (dur > 0) {
                        long target = (long) ((progress / 1000.0) * dur);
                        osdTimeText.setText(formatTime(target) + " / " + formatTime(dur));
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                isTrackingSeek = true;
                UI_HANDLER.removeCallbacks(HIDE_OSD_RUNNABLE);
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                isTrackingSeek = false;
                long dur = ClaudeImPlayer.duration();
                if (dur > 0) {
                    long target = (long) ((seekBar.getProgress() / 1000.0) * dur);
                    ClaudeImPlayer.seek(target);
                }
                resetOsdTimeout();
            }
        });
        bottomBar.addView(osdSeekBar, new LinearLayout.LayoutParams(-1, -2));

        // Action Controls Row inside HorizontalScrollView (never clips on narrow screens)
        HorizontalScrollView skipScroll = new HorizontalScrollView(a);
        skipScroll.setHorizontalScrollBarEnabled(false);
        skipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        skipScroll.setFillViewport(true);
        LinearLayout skipRow = new LinearLayout(a);
        skipRow.setOrientation(LinearLayout.HORIZONTAL);
        skipRow.setGravity(Gravity.CENTER);
        skipRow.setPadding(0, 6 * dp, 0, 0);

        TextView btnRev = createSkipBtn(a, "\u23EA -10s", dp);
        btnRev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long pos = ClaudeImPlayer.position();
                ClaudeImPlayer.seek(Math.max(0, pos - 10000));
                resetOsdTimeout();
            }
        });
        skipRow.addView(btnRev);

        TextView btnFwd = createSkipBtn(a, "\u23E9 +10s", dp);
        btnFwd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long pos = ClaudeImPlayer.position();
                long dur = ClaudeImPlayer.duration();
                ClaudeImPlayer.seek(dur > 0 ? Math.min(dur, pos + 10000) : pos + 10000);
                resetOsdTimeout();
            }
        });
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(-2, -2);
        gLp.leftMargin = 10 * dp;
        skipRow.addView(btnFwd, gLp);

        final TextView btnRatio = createSkipBtn(a, "Ratio \u00b7 " + ClaudeImPlayer.RATIO_NAMES[Math.min(ClaudeImPlayer.RATIO_NAMES.length - 1, ClaudeImPlayer.ratio)], dp);
        btnRatio.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeImPlayer.setRatio((ClaudeImPlayer.ratio + 1) % ClaudeImPlayer.RATIO_NAMES.length);
                btnRatio.setText("Ratio \u00b7 " + ClaudeImPlayer.RATIO_NAMES[Math.min(ClaudeImPlayer.RATIO_NAMES.length - 1, ClaudeImPlayer.ratio)]);
                resetOsdTimeout();
            }
        });
        skipRow.addView(btnRatio, gLp);

        final TextView btnAudio = createSkipBtn(a, "Audio", dp);
        btnAudio.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                java.util.List<String> list = ClaudeImPlayer.getAudioTrackList();
                if (list.isEmpty()) {
                    Toast.makeText(a, "Only default audio track", Toast.LENGTH_SHORT).show();
                } else {
                    int nx = (ClaudeImPlayer.getSelectedAudioTrackIndex() + 1) % list.size();
                    ClaudeImPlayer.selectAudioTrackIndex(nx);
                    btnAudio.setText("Audio \u00b7 " + list.get(nx));
                    Toast.makeText(a, "Audio: " + list.get(nx), Toast.LENGTH_SHORT).show();
                }
                resetOsdTimeout();
            }
        });
        skipRow.addView(btnAudio, gLp);

        final TextView btnSub = createSkipBtn(a, "CC", dp);
        btnSub.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String sub = ClaudeImPlayer.cycleSubtitleTrack();
                btnSub.setText("Off".equals(sub) || "None".equals(sub) ? "CC" : "CC \u00b7 " + sub);
                Toast.makeText(a, "Subtitles: " + sub, Toast.LENGTH_SHORT).show();
                resetOsdTimeout();
            }
        });
        skipRow.addView(btnSub, gLp);

        final TextView btnSpeed = createSkipBtn(a, ClaudeImPlayer.SPEEDS[ClaudeImPlayer.speedIdx] + "x", dp);
        btnSpeed.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeImPlayer.setSpeed((ClaudeImPlayer.speedIdx + 1) % ClaudeImPlayer.SPEEDS.length);
                btnSpeed.setText(ClaudeImPlayer.SPEEDS[ClaudeImPlayer.speedIdx] + "x");
                resetOsdTimeout();
            }
        });
        skipRow.addView(btnSpeed, gLp);

        final TextView btnLock = createSkipBtn(a, "\uD83D\uDD12 Lock", dp);
        btnLock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isLocked = true;
                UI_HANDLER.removeCallbacks(HIDE_OSD_RUNNABLE);
                if (osdTopBarRef != null) osdTopBarRef.setVisibility(View.GONE);
                if (osdPlayBtn != null) osdPlayBtn.setVisibility(View.GONE);
                if (osdBottomBarRef != null) osdBottomBarRef.setVisibility(View.GONE);
                if (osdOverlay != null) osdOverlay.setVisibility(View.VISIBLE);
                if (osdUnlockPill != null) { osdUnlockPill.setVisibility(View.VISIBLE); wakeUnlockPill(); }
            }
        });
        skipRow.addView(btnLock, gLp);

        skipScroll.addView(skipRow, new FrameLayout.LayoutParams(-2, -2));
        bottomBar.addView(skipScroll, new LinearLayout.LayoutParams(-1, -2));
        osd.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        return osd;
    }

    private static TextView createSkipBtn(Activity a, String label, int dp) {
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTextColor(0xffffffff);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(16 * dp, 6 * dp, 16 * dp, 6 * dp);
        tv.setBackground(new ClaudeGlass.LensPill());
        tv.setClickable(true);
        tv.setFocusable(true);
        ClaudeFileOps.focusRing(tv, 14 * dp);
        return tv;
    }

    public static void focusInitial(final Activity a) {
        Runnable r = new Runnable() {
            @Override public void run() {
                if (rootLayout == null) return;
                if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
                    if (osdPlayBtn != null && osdOverlay != null && osdOverlay.getVisibility() == View.VISIBLE) {
                        osdPlayBtn.requestFocus();
                    } else {
                        playerContainer.setFocusable(true);
                        playerContainer.requestFocus();
                    }
                    return;
                }
                if (searchInput != null) searchInput.clearFocus();
                if (catalogContainer != null) {
                    catalogContainer.setVisibility(View.VISIBLE);
                }
                if (movieGrid != null && movieGrid.getChildCount() > 0) {
                    View firstCard = movieGrid.getChildAt(0);
                    if (firstCard != null && firstCard.isFocusable()) {
                        firstCard.requestFocus();
                        return;
                    }
                }
                if (catRowRef != null && catRowRef.getChildCount() > 0) {
                    int idx = Math.max(0, Math.min(activeTab, catRowRef.getChildCount() - 1));
                    View tab = catRowRef.getChildAt(idx);
                    if (tab != null) {
                        tab.requestFocus();
                        return;
                    }
                }
                if (catalogContainer != null) {
                    catalogContainer.setFocusable(true);
                    catalogContainer.requestFocus();
                }
            }
        };
        r.run();
        if (rootLayout != null) rootLayout.post(r);
    }

    public static boolean handleKey(Activity a, KeyEvent event) {
        int kc = event.getKeyCode();
        if (kc == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (searchInput != null) {
                    searchInput.clearFocus();
                    try {
                        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
                    } catch (Throwable ignore) {}
                }
                if (rootLayout != null) rootLayout.clearFocus();
                ClaudeSet.section = "CINEMA";
                ClaudeSet.show(a);
            }
            return true;
        }
        if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
            if (kc == KeyEvent.KEYCODE_BACK) return false;
            return OSD_KEYS.onKey(playerContainer, kc, event);
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && (kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN
                || kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            View cf = a != null ? a.getCurrentFocus() : null;
            if (cf == null || cf == rootLayout || cf == catalogContainer) {
                focusInitial(a);
                return true;
            }
        }
        return false;
    }

    private static volatile int playGen = 0;

    private static void setCinemaPlayState(boolean wantPlay) {
        if (wantPlay != isPlaying && osdPlayBtn != null) osdPlayBtn.performClick();
    }

    private static final View.OnKeyListener OSD_KEYS = new View.OnKeyListener() {
        @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent event) {
            boolean handledKey = keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_SPACE
                    || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                    || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                    || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_REWIND
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
            if (!handledKey) return false;
            boolean osdShowing = osdOverlay != null && osdOverlay.getVisibility() == View.VISIBLE;
            boolean isOsdDpad = keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                    || keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (osdShowing && isOsdDpad) {
                resetOsdTimeout();
                if (osdOverlay.findFocus() == null && osdPlayBtn != null) {
                    if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) osdPlayBtn.requestFocus();
                    return true;
                }
                return false; // let focused OSD controls (close, play/pause, seekbar, -10s/+10s) handle D-pad & OK
            }
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
            switch (keyCode) {
                case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
                case android.view.KeyEvent.KEYCODE_ENTER:
                case android.view.KeyEvent.KEYCODE_NUMPAD_ENTER:
                case android.view.KeyEvent.KEYCODE_SPACE:
                case android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (osdPlayBtn != null) osdPlayBtn.performClick();
                    resetOsdTimeout();
                    return true;
                case android.view.KeyEvent.KEYCODE_MEDIA_PLAY:
                    setCinemaPlayState(true);
                    resetOsdTimeout();
                    return true;
                case android.view.KeyEvent.KEYCODE_MEDIA_PAUSE:
                    setCinemaPlayState(false);
                    resetOsdTimeout();
                    return true;
                case android.view.KeyEvent.KEYCODE_MEDIA_REWIND:
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT: {
                    long pos = ClaudeImPlayer.position();
                    ClaudeImPlayer.seek(Math.max(0, pos - 10000));
                    resetOsdTimeout();
                    return true;
                }
                case android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT: {
                    long pos = ClaudeImPlayer.position();
                    long dur = ClaudeImPlayer.duration();
                    ClaudeImPlayer.seek(dur > 0 ? Math.min(dur, pos + 10000) : pos + 10000);
                    resetOsdTimeout();
                    return true;
                }
                case android.view.KeyEvent.KEYCODE_DPAD_UP:
                case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                    toggleOsd();
                    return true;
                default:
                    resetOsdTimeout();
                    return false;
            }
        }
    };

    private static final Runnable HIDE_OSD_RUNNABLE = new Runnable() {
        @Override public void run() {
            if (osdOverlay != null && isPlaying && !isTrackingSeek) {
                osdOverlay.setVisibility(View.GONE);
                if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
                    playerContainer.setFocusable(true);
                    playerContainer.requestFocus();
                }
            }
        }
    };

    private static void resetOsdTimeout() {
        boolean wasHidden = osdOverlay != null && osdOverlay.getVisibility() != View.VISIBLE;
        if (osdOverlay != null) osdOverlay.setVisibility(View.VISIBLE);
        if (wasHidden && osdPlayBtn != null) {
            osdPlayBtn.post(new Runnable() {
                @Override public void run() {
                    if (osdOverlay != null && osdOverlay.getVisibility() == View.VISIBLE && osdPlayBtn != null) {
                        osdPlayBtn.requestFocus();
                    }
                }
            });
        }
        UI_HANDLER.removeCallbacks(HIDE_OSD_RUNNABLE);
        UI_HANDLER.postDelayed(HIDE_OSD_RUNNABLE, 4000);
    }

    private static void wakeUnlockPill() {
        if (osdUnlockPill == null) return;
        osdUnlockPill.animate().cancel();
        osdUnlockPill.setAlpha(1f);
        osdUnlockPill.animate().alpha(0.35f).setStartDelay(1800).setDuration(400).start();
    }

    private static void toggleOsd() {
        if (osdOverlay == null) return;
        if (isLocked) { wakeUnlockPill(); return; }
        if (osdOverlay.getVisibility() == View.VISIBLE) {
            osdOverlay.setVisibility(View.GONE);
            UI_HANDLER.removeCallbacks(HIDE_OSD_RUNNABLE);
            if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
                playerContainer.setFocusable(true);
                playerContainer.requestFocus();
            }
        } else {
            resetOsdTimeout();
        }
    }

    private static final Runnable POSITION_TICKER = new Runnable() {
        @Override public void run() {
            if (ClaudeLife.visible && isPlaying && playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
                long pos = ClaudeImPlayer.position();
                long dur = ClaudeImPlayer.duration();
                if (dur > 0 && !isTrackingSeek) {
                    int p = (int) (pos * 1000 / dur);
                    if (osdSeekBar != null) osdSeekBar.setProgress(p);
                    if (osdTimeText != null) {
                        osdTimeText.setText(formatTime(pos) + " / " + formatTime(dur));
                    }
                    if (pos >= dur - 350) {
                        isPlaying = false;
                        if (osdPlayBtn != null) osdPlayBtn.setText("\u25B6");
                        if (osdSeekBar != null) osdSeekBar.setProgress(1000);
                        resetOsdTimeout();
                        return;
                    }
                }
                UI_HANDLER.postDelayed(POSITION_TICKER, 500);
            }
        }
    };

    private static void startPositionTicker() {
        UI_HANDLER.removeCallbacks(POSITION_TICKER);
        UI_HANDLER.post(POSITION_TICKER);
    }

    private static String formatTime(long ms) {
        long s = ms / 1000;
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        } else {
            return String.format(Locale.US, "%02d:%02d", m, sec);
        }
    }

    public static void closePlayer(final Activity a) {
        ++playGen;
        UI_HANDLER.removeCallbacks(POSITION_TICKER);
        UI_HANDLER.removeCallbacks(HIDE_OSD_RUNNABLE);
        ClaudeImPlayer.stop();
        ClaudeImPlayer.detachHost();
        isPlaying = false;
        isLocked = false;
        currentPlayingItem = null;
        osdUnlockPill = null; osdTopBarRef = null; osdBottomBarRef = null;

        if (playerContainer != null) {
            playerContainer.clearFocus();
            playerContainer.removeAllViews();
            playerContainer.setVisibility(View.GONE);
        }
        if (searchInput != null) searchInput.clearFocus();
        if (movieGrid != null) movieGrid.clearFocus();
        if (catRowRef != null) catRowRef.clearFocus();
        if (catalogContainer != null) {
            catalogContainer.clearFocus();
            catalogContainer.setVisibility(View.VISIBLE);
        }
        if (rootLayout != null) rootLayout.clearFocus();
        focusInitial(a);
    }

    // -------------------------------------------------------------------------
    // BACK HANDLING & LIFECYCLE
    // -------------------------------------------------------------------------
    public static boolean handleBack(Activity a, boolean up) {
        if (playerContainer != null && playerContainer.getVisibility() == View.VISIBLE) {
            if (up) closePlayer(a);
            return true;
        }
        if (up) {
            stop();
            ClaudeHome.show(a);
        }
        return true;
    }

    static void trimCaches() {
        try { POSTER_CACHE.evictAll(); } catch (Throwable ignore) {}
    }

    public static void stop() {
        ++playGen;
        UI_HANDLER.removeCallbacks(POSITION_TICKER);
        UI_HANDLER.removeCallbacks(HIDE_OSD_RUNNABLE);
        try {
            ClaudeImPlayer.stop();
            ClaudeImPlayer.detachHost();
        } catch (Throwable ignore) {}
        isPlaying = false;
        isLocked = false;
        currentPlayingItem = null;
        osdUnlockPill = null; osdTopBarRef = null; osdBottomBarRef = null;
        try { POSTER_CACHE.evictAll(); } catch (Throwable ignore) {}
        if (playerContainer != null) {
            playerContainer.clearFocus();
            playerContainer.removeAllViews();
            playerContainer.setVisibility(View.GONE);
        }
        if (searchInput != null) searchInput.clearFocus();
        if (movieGrid != null) movieGrid.clearFocus();
        if (catRowRef != null) catRowRef.clearFocus();
        if (catalogContainer != null) {
            catalogContainer.clearFocus();
            catalogContainer.setVisibility(View.VISIBLE);
        }
        if (rootLayout != null) rootLayout.clearFocus();
    }
}
