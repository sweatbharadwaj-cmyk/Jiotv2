package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * MX Player Ultimate Replica Engine for Offline Video.
 *
 * Implements 100% authentic MX Player signatures:
 *  1. Left-Side Vertical Swipe: Screen Brightness (0-100%) with Sun HUD.
 *  2. Right-Side Vertical Swipe: Media Volume (0-max) with Speaker HUD.
 *  3. Horizontal Scrub Swipe: Seek Preview with +/- seconds delta & time preview HUD.
 *  4. Left Double-Tap: Rewind 10s with << 10s animated HUD.
 *  5. Right Double-Tap: Forward 10s with 10s >> animated HUD.
 *  6. Center Double-Tap: Play/Pause with Play/Pause animated HUD.
 *  7. Single-Tap: Toggle OSD controls with 4s auto-hide timeout.
 *  8. Screen Lock (🔒/🔓): Floating lock toggle preventing accidental touches.
 *  9. Aspect Ratio Cycle: Fit Screen, Stretch, Crop (Zoom), Original 100%.
 * 10. Playback Speed Selector: 0.5x, 0.75x, 1.0x, 1.25x, 1.5x, 2.0x.
 * 11. Hardware Decoder Badge: [ HW ] MediaCodec hardware acceleration.
 * 12. Next/Prev Video Navigation: Skip between videos in folder.
 * 13. MX Player Folder Cards & Video Cards: Blue folder icons, video count pills,
 *     duration badges, resolution badges, file sizes, and resume progress bars.
 */
public final class ClaudeOfflineVideo {
    private ClaudeOfflineVideo() {}

    public static final class VideoItem {
        public final long id;
        public final String title;
        public final long durationMs;
        public final long sizeBytes;
        public final String path;
        public final Uri uri;
        public final String ext;
        public final String resolution;
        public final String folder;
        public final boolean isLocal;
        public long lastPosMs;

        public VideoItem(long id, String title, long durationMs, long sizeBytes, String path, Uri uri, String ext, String resolution, String folder, boolean isLocal) {
            this.id = id;
            this.title = title != null ? title : "Video";
            this.durationMs = durationMs;
            this.sizeBytes = sizeBytes;
            this.path = path != null ? path : "";
            this.uri = uri;
            this.ext = ext != null ? ext.toUpperCase(Locale.US) : "MP4";
            this.resolution = resolution != null ? resolution : "HD";
            this.folder = folder != null && !folder.trim().isEmpty() ? folder : "Internal Storage";
            this.isLocal = isLocal;
            this.lastPosMs = 0;
        }
    }

    // Tabs
    public static final int TAB_FOLDERS = 0;
    public static final int TAB_ALL_VIDEOS = 1;
    public static final int TAB_MOVIES = 2;
    public static final int TAB_DOWNLOADS = 3;

    private static int curTab = TAB_FOLDERS;
    private static String currentFolderDrill = null; // When inside a folder
    private static String searchQuery = "";

    private static final List<VideoItem> ALL_VIDEOS = new ArrayList<VideoItem>();
    private static final List<VideoItem> CURRENT_PLAYLIST = new ArrayList<VideoItem>();
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(96);
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static volatile int vidGen = 0;
    private static final java.util.concurrent.ExecutorService THUMB_POOL = java.util.concurrent.Executors.newFixedThreadPool(3);

    private static FrameLayout rootLayout;
    private static LinearLayout galleryLayout;
    private static FrameLayout playerContainer;
    private static GridLayout gridContainer;
    private static TextView countHeaderV;
    private static final List<TextView> tabViews = new ArrayList<TextView>();

    // Fullscreen Player OSD State
    private static VideoItem activeVideo;
    private static int activePlaylistIndex = -1;
    private static boolean isPlaying = false;
    private static boolean isFullscreenPlaying = false;
    private static boolean isScreenLocked = false;
    private static float currentPlaybackSpeed = 1.0f;
    private static final float[] SPEED_STEPS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};

    // OSD Views
    private static FrameLayout osdOverlay;
    private static View osdTopBar;
    private static View osdBottomBar;
    private static View osdCenter;
    private static LinearLayout osdSpeedRibbon, osdHwRibbon;
    private static TextView osdHwBtn;
    private static final String[] DECODERS = {"HW+", "HW", "SW"};
    private static TextView osdPlayBtn;
    private static SeekBar osdSeek;
    private static TextView osdTime;
    private static TextView osdSpeedBtn;
    private static TextView osdAspectBtn;
    private static TextView osdLockBtn;
    private static TextView osdFloatingLock;
    private static Runnable osdHideRunnable;
    private static Runnable posTicker;

    // MX Player Signature Gesture HUD Overlay
    private static FrameLayout gestureHudContainer;
    private static TextView gestureHudIcon;
    private static TextView gestureHudText;
    private static ProgressBar gestureHudProgress;
    private static Runnable gestureHudHideRunnable;

    // Double-Tap Feedback HUD
    private static TextView doubleTapFeedback;
    private static Runnable doubleTapHideRunnable;

    public static View createVideoView(final Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final int dp = Math.max(1, Math.round(dm.density));

        rootLayout = new FrameLayout(a);
        rootLayout.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff3a1c10, 0xff1e6b4c, 0xffa94472}));      // cola, soft green in the middle, rose at the side

        // 1. Gallery Layout (MX Player Style Explorer)
        galleryLayout = new LinearLayout(a);
        galleryLayout.setOrientation(LinearLayout.VERTICAL);

        // Top Glass Header Bar
        LinearLayout topBar = new LinearLayout(a);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(24 * dp, 16 * dp, 24 * dp, 10 * dp);

        // one row: title, the folder / video tabs, the count, then only a search icon; every pill has the same height, colour family and text size
        final int PH = 40 * dp;
        TextView headTitle = new TextView(a);
        headTitle.setText("Video Player+");
        headTitle.setTextSize(15);
        headTitle.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        headTitle.setTextColor(0xffffffff);
        headTitle.setShadowLayer(4f, 0, 1f, 0xaa000000);
        headTitle.setGravity(Gravity.CENTER);
        headTitle.setPadding(20 * dp, 0, 20 * dp, 0);
        headTitle.setBackground(chipBg(dp, false));
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(-2, PH);
        tbp.leftMargin = 20 * dp;
        tbp.rightMargin = 10 * dp;
        topBar.addView(headTitle, tbp);

        countHeaderV = new TextView(a);
        countHeaderV.setText("Scanning\u2026");
        countHeaderV.setTextSize(14);
        countHeaderV.setTextColor(0xffffffff);
        countHeaderV.setTypeface(Typeface.DEFAULT_BOLD);
        countHeaderV.setShadowLayer(4f, 0, 1f, 0xaa000000);
        countHeaderV.setGravity(Gravity.CENTER);
        countHeaderV.setPadding(18 * dp, 0, 18 * dp, 0);
        countHeaderV.setBackground(chipBg(dp, false));

        // search: only an icon; it opens into a wide crystal field
        final android.widget.ImageView searchIcon = new android.widget.ImageView(a);
        searchIcon.setImageDrawable(new ClaudeIcon(ClaudeIcon.SEARCH, 0x00000000, 0xffffffff));
        searchIcon.setPadding(10 * dp, 10 * dp, 10 * dp, 10 * dp);
        searchIcon.setBackground(orbBg(dp, false));
        searchIcon.setElevation(4 * dp);
        searchIcon.setClickable(true);
        final EditText searchBox = new EditText(a);
        searchBox.setHint("Search");
        searchBox.setHintTextColor(0xaaffffff);
        searchBox.setTextColor(0xffffffff);
        searchBox.setTextSize(14);
        searchBox.setSingleLine(true);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sbG = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x26ffffff, 0x0affffff});
        sbG.setCornerRadius(20 * dp);
        sbG.setStroke(Math.max(1, dp), 0x80ffffff);
        searchBox.setBackground(sbG);
        searchBox.setElevation(6 * dp);
        android.graphics.drawable.Drawable sIc = new ClaudeIcon(ClaudeIcon.SEARCH, 0xff3b1f8f, 0xffffffff);
        sIc.setBounds(0, 0, 20 * dp, 20 * dp);
        searchBox.setCompoundDrawables(sIc, null, null, null);
        searchBox.setCompoundDrawablePadding(8 * dp);
        searchBox.setPadding(14 * dp, 0, 16 * dp, 0);
        searchBox.setVisibility(View.GONE);
        final LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(Math.round(dm.widthPixels * 0.22f), PH);
        sbp.rightMargin = 20 * dp;
        final LinearLayout.LayoutParams sip = new LinearLayout.LayoutParams(PH, PH);
        sip.leftMargin = 4 * dp;
        searchIcon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                searchIcon.setVisibility(View.GONE);
                searchBox.setVisibility(View.VISIBLE);
                searchBox.setAlpha(0f);
                searchBox.setScaleX(0.6f);
                searchBox.setPivotX(Math.round(dm.widthPixels * 0.22f));
                searchBox.animate().alpha(1f).scaleX(1f).setDuration(220).start();
                searchBox.requestFocus();
                android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(searchBox, 0);
            }
        });
        searchBox.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) {
                if (!has && searchBox.getText().length() == 0) {      // empty and left: fold back into the icon
                    searchBox.setVisibility(View.GONE);
                    searchIcon.setVisibility(View.VISIBLE);
                }
            }
        });

        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString();
                renderCurrentView(a);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        HorizontalScrollView topScroll = new HorizontalScrollView(a);        // on a narrow phone the header row scrolls sideways instead of being cut
        topScroll.setHorizontalScrollBarEnabled(false);
        topScroll.setFillViewport(true);
        topScroll.addView(topBar, new FrameLayout.LayoutParams(-2, -2));
        galleryLayout.addView(topScroll, new LinearLayout.LayoutParams(-1, -2));

        // 2. the tabs sit in the same row, after the title
        tabViews.clear();
        final String[] tabNames = {"Folders", "All Videos", "Movies", "Downloads"};
        for (int i = 0; i < tabNames.length; i++) {
            final int tIdx = i;
            TextView tab = new TextView(a);
            tab.setText(tabNames[i]);
            tab.setTextSize(14);
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(18 * dp, 0, 18 * dp, 0);
            tab.setClickable(true);
            tab.setFocusable(true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, PH);
            tlp.rightMargin = 8 * dp;
            tab.setLayoutParams(tlp);
            updateTabStyle(tab, i == curTab, dp);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    curTab = tIdx;
                    currentFolderDrill = null;
                    for (int j = 0; j < tabViews.size(); j++) {
                        updateTabStyle(tabViews.get(j), j == curTab, dp);
                    }
                    renderCurrentView(a);
                }
            });
            tabViews.add(tab);
            topBar.addView(tab);
        }
        LinearLayout.LayoutParams cnp = new LinearLayout.LayoutParams(-2, PH);
        cnp.rightMargin = 8 * dp;
        topBar.addView(countHeaderV, cnp);
        topBar.addView(searchIcon, sip);                    // the icon sits right beside the video count
        topBar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(searchBox, sbp);                     // and the field opens at the right corner

        // 3. Scrollable Grid Container
        ScrollView contentScroll = new ScrollView(a);
        contentScroll.setFillViewport(true);

        gridContainer = new GridLayout(a);
        gridContainer.setColumnCount(4);
        gridContainer.setPadding(24 * dp, 10 * dp, 24 * dp, 40 * dp);
        contentScroll.addView(gridContainer, new FrameLayout.LayoutParams(-1, -1));
        galleryLayout.addView(contentScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        rootLayout.addView(galleryLayout, new FrameLayout.LayoutParams(-1, -1));

        // 4. Dedicated Fullscreen Hardware Player Container
        playerContainer = new FrameLayout(a);
        playerContainer.setBackgroundColor(0xff000000);
        playerContainer.setVisibility(View.GONE);
        playerContainer.setElevation(60f);      // the video always sits above gallery UI
        rootLayout.addView(playerContainer, new FrameLayout.LayoutParams(-1, -1));

        // Initial scan
        scanVideosAsync(a);

        return rootLayout;
    }

    /** Rounded glass field used for the header blocks. */
    private static GradientDrawable glassField(int dp, int accent) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x30ffffff, 0x12ffffff, (0x26 << 24) | (accent & 0xffffff)});
        g.setCornerRadius(18 * dp);
        g.setStroke(Math.max(1, dp), 0x55ffffff);
        return g;
    }

    private static void updateTabStyle(TextView tab, boolean selected, int dp) {
        tab.setBackground(chipBg(dp, selected));
        tab.setTextColor(selected ? 0xffffffff : 0xdde2e8f0);
        tab.setShadowLayer(4f, 0, 1f, 0xaa000000);
    }

    private static void scanVideosAsync(final Activity a) {
        checkPermissions(a);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<VideoItem> detected = new ArrayList<VideoItem>();
                Set<String> seenPaths = new HashSet<String>();

                // 1. Query MediaStore
                try {
                    ContentResolver cr = a.getContentResolver();
                    Uri uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                    String[] proj = {
                        MediaStore.Video.Media._ID,
                        MediaStore.Video.Media.TITLE,
                        MediaStore.Video.Media.DURATION,
                        MediaStore.Video.Media.SIZE,
                        MediaStore.Video.Media.DATA,
                        MediaStore.Video.Media.RESOLUTION
                    };
                    Cursor c = cr.query(uri, proj, null, null, MediaStore.Video.Media.DATE_MODIFIED + " DESC");
                    if (c != null) {
                        int idCol = c.getColumnIndex(MediaStore.Video.Media._ID);
                        int titleCol = c.getColumnIndex(MediaStore.Video.Media.TITLE);
                        int durCol = c.getColumnIndex(MediaStore.Video.Media.DURATION);
                        int sizeCol = c.getColumnIndex(MediaStore.Video.Media.SIZE);
                        int dataCol = c.getColumnIndex(MediaStore.Video.Media.DATA);
                        int resCol = c.getColumnIndex(MediaStore.Video.Media.RESOLUTION);

                        while (c.moveToNext()) {
                            long id = idCol != -1 ? c.getLong(idCol) : 0;
                            String title = titleCol != -1 ? c.getString(titleCol) : "";
                            long dur = durCol != -1 ? c.getLong(durCol) : 0;
                            long size = sizeCol != -1 ? c.getLong(sizeCol) : 0;
                            String path = dataCol != -1 ? c.getString(dataCol) : "";
                            String res = resCol != -1 ? c.getString(resCol) : "HD";

                            if (path != null && !path.isEmpty()) {
                                File f = new File(path);
                                if (f.exists() && f.length() > 0 && !seenPaths.contains(path)) {
                                    seenPaths.add(path);
                                    String folder = f.getParentFile() != null ? f.getParentFile().getName() : "Internal Storage";
                                    String ext = "";
                                    int dot = path.lastIndexOf('.');
                                    if (dot != -1) ext = path.substring(dot + 1);
                                    if (title == null || title.isEmpty()) title = f.getName();
                                    detected.add(new VideoItem(id, title, dur, size, path, Uri.fromFile(f), ext, res, folder, true));
                                }
                            }
                        }
                        c.close();
                    }
                } catch (Throwable e) {
                    android.util.Log.e("MXVideo", "MediaStore scan error", e);
                }

                // 2. Direct File Scanner across common video storage directories
                try {
                    String[] roots = {
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).getAbsolutePath(),
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath(),
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).getAbsolutePath(),
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/Movies",
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/Download",
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/DCIM/Camera",
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/WhatsApp/Media/WhatsApp Video",
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video",
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/Telegram/Telegram Video",
                        Environment.getExternalStorageDirectory().getAbsolutePath() + "/SHAREit/videos"
                    };

                    for (String r : roots) {
                        File dir = new File(r);
                        if (dir.exists() && dir.isDirectory()) {
                            scanDirectoryRecursive(dir, detected, seenPaths, 0);
                        }
                    }
                } catch (Throwable e) {
                    android.util.Log.e("MXVideo", "File system scan error", e);
                }

                // 3. Fallback High-Quality Demo Media if storage is empty
                if (detected.isEmpty()) {
                    detected.add(new VideoItem(1, "Big Buck Bunny 4K (Demo)", 596000, 158000000, "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4", Uri.parse("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"), "MP4", "4K", "Demo Videos", false));
                    detected.add(new VideoItem(2, "Elephants Dream 1080p (Demo)", 653000, 120000000, "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4", Uri.parse("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"), "MP4", "1080p", "Demo Videos", false));
                    detected.add(new VideoItem(3, "Tears of Steel Sci-Fi (Demo)", 734000, 180000000, "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4", Uri.parse("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"), "MP4", "1080p", "Demo Videos", false));
                    detected.add(new VideoItem(4, "Sintel Cinematic Fantasy (Demo)", 888000, 210000000, "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4", Uri.parse("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"), "MP4", "1080p", "Demo Videos", false));
                }

                UI.post(new Runnable() {
                    @Override public void run() {
                        ALL_VIDEOS.clear();
                        for (VideoItem v : detected) if (!ClaudeFileOps.isHidden(a, v.path)) ALL_VIDEOS.add(v);     // hidden videos / folders stay out
                        if (countHeaderV != null) {
                            countHeaderV.setText(ALL_VIDEOS.size() + " videos");
                        }
                        renderCurrentView(a);
                    }
                });
            }
        }).start();
    }

    private static void scanDirectoryRecursive(File dir, List<VideoItem> list, Set<String> seen, int depth) {
        if (depth > 3 || dir == null || !dir.exists() || !dir.canRead()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                scanDirectoryRecursive(f, list, seen, depth + 1);
            } else if (f.isFile() && f.length() > 500000) { // > 500KB
                String name = f.getName().toLowerCase(Locale.US);
                if (name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".avi") || name.endsWith(".mov") || name.endsWith(".webm") || name.endsWith(".ts")) {
                    String p = f.getAbsolutePath();
                    if (!seen.contains(p)) {
                        seen.add(p);
                        String ext = name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.US);
                        String folder = f.getParentFile() != null ? f.getParentFile().getName() : "Storage";
                        list.add(new VideoItem(System.currentTimeMillis() + list.size(), f.getName(), 0, f.length(), p, Uri.fromFile(f), ext, "HD", folder, true));
                    }
                }
            }
        }
    }

    private static void checkPermissions(Activity a) {
        if (Build.VERSION.SDK_INT >= 33) {
            String p = "android.permission.READ_MEDIA_VIDEO";
            if (a.checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{p}, 101);
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            String p = "android.permission.READ_EXTERNAL_STORAGE";
            if (a.checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{p}, 101);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Gallery & Folder Rendering
    // ---------------------------------------------------------------------------------------------
    private static void renderCurrentView(final Activity a) {
        if (gridContainer == null) return;
        gridContainer.removeAllViews();
        final int dp = Math.max(1, Math.round(a.getResources().getDisplayMetrics().density));
        DisplayMetrics dm = a.getResources().getDisplayMetrics();

        // 1. If currently drilled down into a specific folder:
        if (currentFolderDrill != null) {
            renderFolderContents(a, currentFolderDrill, dp, dm);
            return;
        }

        // 2. Otherwise render according to current Tab:
        if (curTab == TAB_FOLDERS && (searchQuery == null || searchQuery.trim().isEmpty())) {
            renderFolderCards(a, dp, dm);
        } else {
            renderVideoCards(a, getFilteredVideos(), dp, dm);
        }
    }

    private static List<VideoItem> getFilteredVideos() {
        List<VideoItem> res = new ArrayList<VideoItem>();
        String q = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        for (VideoItem v : ALL_VIDEOS) {
            if (curTab == TAB_MOVIES && !v.folder.toLowerCase(Locale.US).contains("movie") && !v.title.toLowerCase(Locale.US).contains("movie")) {
                continue;
            }
            if (curTab == TAB_DOWNLOADS && !v.folder.toLowerCase(Locale.US).contains("download")) {
                continue;
            }
            if (!q.isEmpty()) {
                if (!v.title.toLowerCase(Locale.US).contains(q) && !v.folder.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
            }
            res.add(v);
        }
        return res;
    }

    private static final int[] FOLDER_COLORS = {0xfff59e0b, 0xff38bdf8, 0xffa855f7, 0xff22c55e, 0xffef4444, 0xffec4899};

    /** Rounded glass card: deep tinted gradient, glossy top half, bright rim (cached shaders). */
    static final class GlassCard extends android.graphics.drawable.Drawable {
        private final float r;
        private final int tint;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF bRect = new android.graphics.RectF();
        private final android.graphics.RectF topRect = new android.graphics.RectF();
        private android.graphics.LinearGradient fillG, glossG, rimG;
        private int cw = -1, ch = -1;

        GlassCard(float r, int tint) {
            this.r = r;
            this.tint = tint;
        }

        private void rebuild(android.graphics.Rect b) {
            cw = b.width(); ch = b.height();
            bRect.set(b);
            bRect.inset(2f, 2f);
            float midY = bRect.top + bRect.height() * 0.45f;
            topRect.set(bRect.left + 3f, bRect.top + 3f, bRect.right - 3f, midY);
            fillG = new android.graphics.LinearGradient(0f, bRect.top, 0f, bRect.bottom,
                    new int[] {(0x55 << 24) | (tint & 0xffffff), 0xcc111827, 0xee0b1020}, null, android.graphics.Shader.TileMode.CLAMP);
            glossG = new android.graphics.LinearGradient(0f, bRect.top, 0f, midY,
                    0x40ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP);
            rimG = new android.graphics.LinearGradient(0f, bRect.top, 0f, bRect.bottom,
                    0xccffffff, (0x88 << 24) | (tint & 0xffffff), android.graphics.Shader.TileMode.CLAMP);
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            super.onBoundsChange(b);
            if (b.width() > 0 && b.height() > 0) rebuild(b);
        }

        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (fillG == null || cw != b.width() || ch != b.height()) rebuild(b);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setShader(fillG);
            c.drawRoundRect(bRect, r, r, p);
            p.setShader(glossG);
            c.drawRoundRect(topRect, r, r, p);
            p.setShader(rimG);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(2.5f);
            c.drawRoundRect(bRect, r, r, p);
            p.setShader(null);
        }

        @Override public void setAlpha(int alpha) {}

        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}

        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** 3D glossy folder: back panel with tab, a front flap lit from above, crisp shadow and play badge (hardware accelerated). */
    static final class FolderIcon extends View {
        private final int color;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF tmpR = new android.graphics.RectF();
        private final android.graphics.Path backP = new android.graphics.Path();
        private final android.graphics.Path frontP = new android.graphics.Path();
        private final android.graphics.Path triP = new android.graphics.Path();
        private android.graphics.LinearGradient backG, frontG, shineG;
        private int cw = -1, ch = -1;

        FolderIcon(Context c, int color) {
            super(c);
            this.color = color;
        }

        @Override protected void onSizeChanged(int wi, int hi, int ow, int oh) {
            super.onSizeChanged(wi, hi, ow, oh);
            if (wi <= 0 || hi <= 0) return;
            cw = wi; ch = hi;
            float w = wi, h = hi, r = w * 0.07f;
            int dark = ClaudeGloss.mix(color, 0xff000000, 0.45f), light = ClaudeGloss.mix(color, 0xffffffff, 0.45f);
            backG = new android.graphics.LinearGradient(0f, 0f, 0f, h, dark, ClaudeGloss.mix(dark, 0xff000000, 0.3f), android.graphics.Shader.TileMode.CLAMP);
            frontG = new android.graphics.LinearGradient(0f, h * 0.38f, 0f, h * 0.92f, new int[] {light, color, dark}, null, android.graphics.Shader.TileMode.CLAMP);
            shineG = new android.graphics.LinearGradient(0f, h * 0.38f, 0f, h * 0.60f, 0x77ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP);
            backP.reset();
            tmpR.set(w * 0.02f, h * 0.10f, w * 0.42f, h * 0.30f);
            backP.addRoundRect(tmpR, r, r, android.graphics.Path.Direction.CW);
            tmpR.set(w * 0.02f, h * 0.18f, w * 0.98f, h * 0.92f);
            backP.addRoundRect(tmpR, r, r, android.graphics.Path.Direction.CW);
            frontP.reset();
            frontP.moveTo(w * 0.06f, h * 0.38f);
            frontP.lineTo(w * 0.98f, h * 0.38f);
            frontP.lineTo(w * 0.93f, h * 0.92f);
            frontP.lineTo(w * 0.02f, h * 0.92f);
            frontP.close();
            float cx = w * 0.5f, cy = h * 0.66f, br = h * 0.15f;
            triP.reset();
            triP.moveTo(cx - br * 0.32f, cy - br * 0.45f);
            triP.lineTo(cx - br * 0.32f, cy + br * 0.45f);
            triP.lineTo(cx + br * 0.5f, cy);
            triP.close();
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), r = w * 0.07f;
            if (w <= 0 || h <= 0) return;
            if (cw != getWidth() || ch != getHeight() || backG == null) onSizeChanged(getWidth(), getHeight(), cw, ch);
            int dark = ClaudeGloss.mix(color, 0xff000000, 0.45f);
            p.setShader(null);
            p.setColor(0x55000000);
            tmpR.set(w * 0.06f, h * 0.24f, w * 0.96f, h * 0.97f);
            c.drawRoundRect(tmpR, r, r, p);
            p.setShader(backG);
            c.drawPath(backP, p);
            p.setShader(null);
            p.setColor(0xf2ffffff);
            tmpR.set(w * 0.10f, h * 0.24f, w * 0.90f, h * 0.70f);
            c.drawRoundRect(tmpR, r * 0.6f, r * 0.6f, p);
            p.setShader(frontG);
            c.drawPath(frontP, p);
            p.setShader(shineG);
            c.drawRect(w * 0.06f, h * 0.39f, w * 0.97f, h * 0.60f, p);
            p.setShader(null);
            p.setColor(0xddffffff);
            c.drawCircle(w * 0.5f, h * 0.66f, h * 0.15f, p);
            p.setColor(dark);
            c.drawPath(triP, p);
        }
    }

    private static void renderFolderCards(final Activity a, final int dp, DisplayMetrics dm) {
        // Group videos by folder name
        Map<String, List<VideoItem>> folderMap = new TreeMap<String, List<VideoItem>>(String.CASE_INSENSITIVE_ORDER);
        for (VideoItem v : ALL_VIDEOS) {
            String fName = v.folder;
            if (!folderMap.containsKey(fName)) {
                folderMap.put(fName, new ArrayList<VideoItem>());
            }
            folderMap.get(fName).add(v);
        }

        int cols = Math.max(2, Math.min(4, Math.round(screenW(a, dm) / (200f * dp))));
        if (gridContainer != null) gridContainer.setColumnCount(cols);
        int colWidth = Math.max(120 * dp, (screenW(a, dm) - 48 * dp - cols * 16 * dp) / cols);

        for (final Map.Entry<String, List<VideoItem>> entry : folderMap.entrySet()) {
            final String fName = entry.getKey();
            final List<VideoItem> vList = entry.getValue();

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(16 * dp, 20 * dp, 16 * dp, 16 * dp);

            card.setBackground(new GlassCard(16 * dp, 0xff7c3aed));
            card.setClickable(true);
            card.setFocusable(true);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = colWidth;
            glp.setMargins(8 * dp, 8 * dp, 8 * dp, 8 * dp);
            card.setLayoutParams(glp);

            // Folder Icon (MX Player signature blue folder)
            FolderIcon icon = new FolderIcon(a, FOLDER_COLORS[Math.abs(fName.hashCode()) % FOLDER_COLORS.length]);
            card.addView(icon, new LinearLayout.LayoutParams(Math.round(colWidth * 0.46f), Math.round(colWidth * 0.36f)));

            // Folder Name
            TextView title = new TextView(a);
            title.setText(fName);
            title.setTextColor(0xffffffff);
            title.setTextSize(15);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setGravity(Gravity.CENTER);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding(0, 10 * dp, 0, 4 * dp);
            card.addView(title, new LinearLayout.LayoutParams(-1, -2));

            // Video count pill
            TextView count = new TextView(a);
            count.setText(vList.size() + (vList.size() == 1 ? " video" : " videos"));
            count.setTextColor(0xff38bdf8);
            count.setTextSize(12);
            count.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable cpd = new GradientDrawable();
            cpd.setColor(0x220284c7);
            cpd.setCornerRadius(12 * dp);
            count.setBackground(cpd);
            count.setPadding(10 * dp, 4 * dp, 10 * dp, 4 * dp);
            card.addView(count);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    currentFolderDrill = fName;
                    renderCurrentView(a);
                    playFolder(a, fName, 0);          // a folder tap starts its first video straight away
                }
            });
            // hold OK on a folder: Play, Rename, Move, Copy, Hide (MX Player style), Delete, Properties
            card.setLongClickable(true);
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    List<File> dirs = new ArrayList<File>();
                    for (VideoItem it : vList) {
                        if (!it.isLocal || it.path == null || it.path.startsWith("http")) continue;
                        File p = new File(it.path).getParentFile();
                        if (p != null && !dirs.contains(p)) dirs.add(p);
                    }
                    if (dirs.isEmpty()) return true;
                    ClaudeFileOps.menu(a, fName, dirs, true, new Runnable() {
                        @Override public void run() { playFolder(a, fName, 0); }
                    }, new Runnable() {
                        @Override public void run() { scanVideosAsync(a); }
                    });
                    return true;
                }
            });

            ClaudeFileOps.focusRing(card, 16 * dp);
            gridContainer.addView(card);
        }
        ClaudeFileOps.focusFirst(gridContainer);
    }

    /** Plays the folder's videos as a playlist, starting at {@code start}. */
    static void playFolder(Activity a, String fName, int start) {
        List<VideoItem> inFolder = new ArrayList<VideoItem>();
        for (VideoItem v : ALL_VIDEOS) if (v.folder.equalsIgnoreCase(fName)) inFolder.add(v);
        if (inFolder.isEmpty()) return;
        int i = Math.max(0, Math.min(start, inFolder.size() - 1));
        CURRENT_PLAYLIST.clear();
        CURRENT_PLAYLIST.addAll(inFolder);
        startFullscreenVideo(a, inFolder.get(i), i);
    }

    private static java.util.List<String> folderNames() {
        java.util.TreeSet<String> t = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (VideoItem v : ALL_VIDEOS) t.add(v.folder);
        return new ArrayList<String>(t);
    }

    static {
        ClaudeSet.register("OFFVIDEO", new ClaudeSet.Extra() {
            @Override public String title() {
                return "Video Player";
            }

            @Override public void build(final Activity a, LinearLayout g) {
                final String[] tabs = {"Folders", "All Videos", "Movies", "Downloads"};
                for (int i = 0; i < tabs.length; i++) {
                    final int ti = i;
                    ClaudeSet.check(a, g, tabs[i], "", currentFolderDrill == null && curTab == i, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (isFullscreenPlaying) closeFullscreen(a);
                            curTab = ti;
                            currentFolderDrill = null;
                            renderCurrentView(a);
                            ClaudeSet.bringToFront();          // Settings stays open until the user closes it
                            ClaudeSet.refresh(a);
                        }
                    });
                }
                ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xff38bdf8, "Rescan Storage", ALL_VIDEOS.size() + " videos found", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Toast.makeText(a, "Scanning device storage for videos...", Toast.LENGTH_SHORT).show();
                        scanVideosAsync(a);
                        ClaudeSet.bringToFront();
                    }
                });
                if (ClaudeFileOps.hiddenCount(a) > 0) {       // everything hidden can always be brought back from here
                    ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xff38bdf8, "Show hidden items", ClaudeFileOps.hiddenCount(a) + " hidden", false, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ClaudeFileOps.unhideAll(a, new Runnable() { @Override public void run() { scanVideosAsync(a); } });
                            ClaudeSet.bringToFront();
                        }
                    });
                }
                for (final String f : folderNames()) {
                    ClaudeSet.check(a, g, f, "Play", f.equalsIgnoreCase(currentFolderDrill), new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ClaudeSet.close(a);
                            currentFolderDrill = f;
                            renderCurrentView(a);
                            playFolder(a, f, 0);
                        }
                    });
                }
            }
        });
    }

    private static void renderFolderContents(final Activity a, final String fName, final int dp, DisplayMetrics dm) {
        // Back to Folders header card
        LinearLayout backHeader = new LinearLayout(a);
        backHeader.setOrientation(LinearLayout.HORIZONTAL);
        backHeader.setGravity(Gravity.CENTER_VERTICAL);
        backHeader.setPadding(12 * dp, 8 * dp, 12 * dp, 16 * dp);

        TextView backBtn = new TextView(a);
        // owner 2026-11-30: not a "< All Folders" pill: a round transparent glass orb with a back arrow
        backBtn.setText("");
        backBtn.setContentDescription("All folders");
        backBtn.setTag("orb");
        backBtn.setBackground(orbBg(dp, false));
        backBtn.setGravity(Gravity.CENTER);
        withIcon(backBtn, new ClaudeIcon(ClaudeIcon.PREV, 0xff0b1220, 0xffffffff), dp);
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(52 * dp, 52 * dp));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                currentFolderDrill = null;
                renderCurrentView(a);
            }
        });
        backHeader.addView(backBtn);

        TextView folderTitle = new TextView(a);
        folderTitle.setText("  /  " + fName);
        folderTitle.setTextColor(0xffffffff);
        folderTitle.setTextSize(16);
        folderTitle.setTypeface(Typeface.DEFAULT_BOLD);
        backHeader.addView(folderTitle);

        int cols = Math.max(2, Math.min(4, Math.round(screenW(a, dm) / (200f * dp))));
        if (gridContainer != null) gridContainer.setColumnCount(cols);
        GridLayout.LayoutParams flp = new GridLayout.LayoutParams();
        flp.columnSpec = GridLayout.spec(0, cols);
        flp.width = -1;
        backHeader.setLayoutParams(flp);
        gridContainer.addView(backHeader);

        List<VideoItem> inFolder = new ArrayList<VideoItem>();
        for (VideoItem v : ALL_VIDEOS) {
            if (v.folder.equalsIgnoreCase(fName)) inFolder.add(v);
        }
        renderVideoCards(a, inFolder, dp, dm);
    }

    /** Real window width: on a phone the view can be built before rotation to landscape, so the cached
     *  DisplayMetrics width is the portrait one (cards came out half-width). Prefer the laid-out window. */
    private static int screenW(Activity a, DisplayMetrics dm) {
        int w = 0;
        try { View d = a.getWindow().getDecorView(); w = d.getWidth(); } catch (Throwable ignored) {}
        if (w <= 0) {
            DisplayMetrics f = a.getResources().getDisplayMetrics();
            w = f.widthPixels;
            if (a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                w = Math.max(f.widthPixels, f.heightPixels);
        }
        return w > 0 ? w : dm.widthPixels;
    }

    private static void renderVideoCards(final Activity a, final List<VideoItem> videos, final int dp, DisplayMetrics dm) {
        int cols = Math.max(2, Math.min(4, Math.round(screenW(a, dm) / (200f * dp))));
        if (gridContainer != null) gridContainer.setColumnCount(cols);
        int colWidth = Math.max(120 * dp, (screenW(a, dm) - 48 * dp - cols * 16 * dp) / cols);

        for (int i = 0; i < videos.size(); i++) {
            final int index = i;
            final VideoItem item = videos.get(i);

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(8 * dp, 8 * dp, 8 * dp, 12 * dp);

            card.setBackground(new GlassCard(14 * dp, 0xff0ea5e9));
            card.setClickable(true);
            card.setFocusable(true);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = colWidth;
            glp.setMargins(8 * dp, 8 * dp, 8 * dp, 10 * dp);
            card.setLayoutParams(glp);

            // Thumbnail Frame
            FrameLayout thumbBox = new FrameLayout(a);
            int thumbH = Math.round(colWidth * 0.58f);
            thumbBox.setLayoutParams(new LinearLayout.LayoutParams(-1, thumbH));

            GradientDrawable tbg = new GradientDrawable();
            tbg.setColor(0xff0f172a);
            tbg.setCornerRadius(10 * dp);
            thumbBox.setBackground(tbg);

            final ImageView thumbImg = new ImageView(a);
            thumbImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbBox.addView(thumbImg, new FrameLayout.LayoutParams(-1, -1));

            // Load Thumbnail Async
            loadThumbnailAsync(item, thumbImg);

            // Top-Left: Resolution Badge (1080p / 4K / HD)
            TextView resBadge = new TextView(a);
            resBadge.setText(item.resolution);
            resBadge.setTextColor(0xffffffff);
            resBadge.setTextSize(10);
            resBadge.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable rbd = new GradientDrawable();
            rbd.setColor(0xaa0284c7);
            rbd.setCornerRadius(4 * dp);
            resBadge.setBackground(rbd);
            resBadge.setPadding(6 * dp, 2 * dp, 6 * dp, 2 * dp);
            FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
            rlp.setMargins(6 * dp, 6 * dp, 0, 0);
            thumbBox.addView(resBadge, rlp);

            // Bottom-Right: Duration Badge (e.g. 02:45:10)
            TextView durBadge = new TextView(a);
            durBadge.setText(formatDuration(item.durationMs));
            durBadge.setTextColor(0xffffffff);
            durBadge.setTextSize(11);
            durBadge.setTypeface(Typeface.MONOSPACE);
            GradientDrawable dbd = new GradientDrawable();
            dbd.setColor(0xcc000000);
            dbd.setCornerRadius(4 * dp);
            durBadge.setBackground(dbd);
            durBadge.setPadding(6 * dp, 2 * dp, 6 * dp, 2 * dp);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
            dlp.setMargins(0, 0, 6 * dp, 6 * dp);
            thumbBox.addView(durBadge, dlp);

            card.addView(thumbBox);

            // Video Title
            TextView title = new TextView(a);
            title.setText(item.title);
            title.setTextColor(0xffffffff);
            title.setTextSize(13);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setMaxLines(2);
            title.setPadding(2 * dp, 8 * dp, 2 * dp, 2 * dp);
            card.addView(title);

            // Sub-row: File Size & Extension
            LinearLayout sub = new LinearLayout(a);
            sub.setOrientation(LinearLayout.HORIZONTAL);
            sub.setPadding(2 * dp, 2 * dp, 2 * dp, 0);

            TextView sz = new TextView(a);
            sz.setText(formatSize(item.sizeBytes));
            sz.setTextColor(0xff94a3b8);
            sz.setTextSize(11);
            sub.addView(sz, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView ext = new TextView(a);
            ext.setText(item.ext);
            ext.setTextColor(0xff38bdf8);
            ext.setTextSize(10);
            ext.setTypeface(Typeface.DEFAULT_BOLD);
            sub.addView(ext);
            card.addView(sub);

            // Click -> Start MX Fullscreen Player with current list as playlist!
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    CURRENT_PLAYLIST.clear();
                    CURRENT_PLAYLIST.addAll(videos);
                    startFullscreenVideo(a, item, index);
                }
            });
            // hold OK on a video: Play, Rename, Move, Copy, Hide, Delete, Properties
            if (item.isLocal && item.path != null && !item.path.startsWith("http")) {
                card.setLongClickable(true);
                card.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        List<File> one = new ArrayList<File>();
                        one.add(new File(item.path));
                        ClaudeFileOps.menu(a, item.title, one, false, new Runnable() {
                            @Override public void run() {
                                CURRENT_PLAYLIST.clear();
                                CURRENT_PLAYLIST.addAll(videos);
                                startFullscreenVideo(a, item, index);
                            }
                        }, new Runnable() {
                            @Override public void run() { scanVideosAsync(a); }
                        });
                        return true;
                    }
                });
            }

            ClaudeFileOps.focusRing(card, 16 * dp);
            gridContainer.addView(card);
        }
        ClaudeFileOps.focusFirst(gridContainer);
    }

    private static void loadThumbnailAsync(final VideoItem item, final ImageView iv) {
        if (!item.isLocal || item.path == null || item.path.isEmpty()) return;
        Bitmap cached = THUMB_CACHE.get(item.path);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }

        THUMB_POOL.submit(new Runnable() {
            @Override public void run() {
                try {
                    Bitmap bm = null;
                    if (Build.VERSION.SDK_INT >= 29) {
                        try {
                            File f = new File(item.path);
                            bm = android.media.ThumbnailUtils.createVideoThumbnail(f, new android.util.Size(320, 180), null);
                        } catch (Throwable ignore) {}
                    }
                    if (bm == null) {
                        bm = android.media.ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Images.Thumbnails.MINI_KIND);
                    }
                    if (bm != null) {
                        final Bitmap finalBm = bm;
                        THUMB_CACHE.put(item.path, finalBm);
                        UI.post(new Runnable() {
                            @Override public void run() {
                                iv.setImageBitmap(finalBm);
                            }
                        });
                    }
                } catch (Throwable ignore) {}
            }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Fullscreen MX Player Core & Gesture Engine
    // ---------------------------------------------------------------------------------------------
    public static void startFullscreenVideo(final Activity a, final VideoItem item, final int playlistIdx) {
        if (a == null || a.isFinishing() || a.isDestroyed() || item == null || galleryLayout == null || playerContainer == null) return;
        activeVideo = item;
        activePlaylistIndex = playlistIdx;
        isFullscreenPlaying = true;
        isScreenLocked = false;
        currentPlaybackSpeed = 1.0f;

        try {
            a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Throwable ignore) {}

        galleryLayout.setVisibility(View.GONE);
        playerContainer.removeAllViews();
        playerContainer.setVisibility(View.VISIBLE);

        final int dp = Math.max(1, Math.round(a.getResources().getDisplayMetrics().density));

        // 1. Hardware Video Surface (Screen kept ON continuously)
        ClaudeVideo.stop();
        if (ClaudeVideo.playerEngine < 0) ClaudeVideo.playerEngine = 1;
        ClaudeVideo.Host vh = ClaudeVideo.host(a);
        try { vh.setKeepScreenOn(true); } catch (Throwable ignore) {}
        playerContainer.addView(vh, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        // the real file path opens in every engine (VLC included); the content:// uri only when there is no readable path
        String mediaUrl = (item.path != null && item.path.length() > 0 && new java.io.File(item.path).canRead()) ? item.path
                : (item.uri != null ? item.uri.toString() : item.path);
        final int gen = ++vidGen;
        ClaudeVideo.play(a, mediaUrl, "", new ClaudeVideo.CB() {
            @Override public void ready() {
                if (gen != vidGen || !isFullscreenPlaying) return;
                isPlaying = true;
                if (osdPlayBtn != null) osdPlayBtn.setText(playGlyph(true));
                startPositionTicker();
            }
            @Override public void error(String code) {
                if (gen != vidGen || !isFullscreenPlaying) return;
                isPlaying = false; // stops the position ticker
                if (posTicker != null) UI.removeCallbacks(posTicker);
                if (osdPlayBtn != null) osdPlayBtn.setText(playGlyph(false));
                Toast.makeText(a, "Error playing video: " + item.title, Toast.LENGTH_SHORT).show();
            }
        });

        // 2. Build MX Player OSD Layer & Signature Gesture System
        osdOverlay = buildMxPlayerOsd(a, item, dp);
        playerContainer.addView(osdOverlay, new FrameLayout.LayoutParams(-1, -1));

        resetOsdTimeout();
    }

    private static FrameLayout buildMxPlayerOsd(final Activity a, final VideoItem item, final int dp) {
        final FrameLayout osd = new FrameLayout(a);
        final DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final AudioManager audioManager = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);

        // -----------------------------------------------------------------------------------------
        // MX-style OSD: nothing over the top of the picture. Big glassy prev / play / next in the middle,
        // and one row of tools at the bottom under the seek bar: lock, HW+, fit, speed list, -10 / +10.
        // -----------------------------------------------------------------------------------------
        // floating unlock button (only while the screen is locked)
        osdFloatingLock = osdChip(a, "Unlock", dp);                      // crystal pill with a drawn padlock
        withIcon(osdFloatingLock, new ClaudeIcon(ClaudeIcon.LOCK, 0x00000000, 0xffffffff), dp);
        osdFloatingLock.setBackground(chipBg(dp, true));
        osdFloatingLock.setElevation(8 * dp);
        ClaudeFileOps.focusRing(osdFloatingLock, 30 * dp);
        FrameLayout.LayoutParams flkp = new FrameLayout.LayoutParams(-2, 48 * dp, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        flkp.bottomMargin = 40 * dp;
        osdFloatingLock.setLayoutParams(flkp);
        osdFloatingLock.setVisibility(View.GONE);
        osdFloatingLock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setScreenLock(a, false, dp);
            }
        });
        osd.addView(osdFloatingLock);

        // Top-left Crystal Back Orb (visible alongside bottom OSD bar)
        TextView osdBackBtn = osdOrb(a, "", dp);
        osdBackBtn.setContentDescription("Back");
        withIcon(osdBackBtn, new ClaudeIcon(ClaudeIcon.PREV, 0xff0b1220, 0xffffffff), dp);
        osdBackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeFullscreen(a); }
        });
        FrameLayout.LayoutParams backLp = new FrameLayout.LayoutParams(48 * dp, 48 * dp, Gravity.TOP | Gravity.LEFT);
        backLp.leftMargin = 16 * dp;
        backLp.topMargin = 16 * dp;
        osdTopBar = osdBackBtn;
        osd.addView(osdBackBtn, backLp);

        // centre: previous, play / pause, next as glassy 3D discs
        LinearLayout center = new LinearLayout(a);
        osdCenter = center;
        center.setGravity(Gravity.CENTER);
        // owner 2026-11-30: previous / next live in the bottom row now (with -10 / +10 and the lock last); the centre keeps only play / pause
        final TextView prevOrb = osdOrb(a, "", dp);
        prevOrb.setContentDescription("Previous");
        withIcon(prevOrb, new ClaudeIcon(ClaudeIcon.PREV, 0xff0b1220, 0xffffffff), dp);
        prevOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playAdjacentVideo(a, -1); resetOsdTimeout(); }
        });
        final TextView nextOrb = osdOrb(a, "", dp);
        nextOrb.setContentDescription("Next");
        withIcon(nextOrb, new ClaudeIcon(ClaudeIcon.NEXT, 0xff0b1220, 0xffffffff), dp);
        nextOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playAdjacentVideo(a, 1); resetOsdTimeout(); }
        });
        osdPlayBtn = osdDisc(a, playGlyph(true), 84, 32, dp);
        LinearLayout.LayoutParams plp = (LinearLayout.LayoutParams) osdPlayBtn.getLayoutParams();
        plp.leftMargin = 44 * dp;
        plp.rightMargin = 44 * dp;
        osdPlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                togglePlayPause();
                resetOsdTimeout();
            }
        });
        osdPlayBtn.setBackground(orbBg(dp, false));        // same round transparent glass orb as the other tools
        osdPlayBtn.setTag("orb");
        osdPlayBtn.setElevation(4 * dp);
        // (the big centre overlay is gone: previous / play / next sit in the middle of the bottom row)

        // bottom: seek bar with times, then the tools row
        final LinearLayout bottomBar = new LinearLayout(a);
        osdBottomBar = bottomBar;
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(20 * dp, 40 * dp, 20 * dp, 12 * dp);
        bottomBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[] {0xc0000000, 0x66000000, 0x00000000}));

        LinearLayout seekRow = new LinearLayout(a);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        osdSeek = new SeekBar(a);
        osdSeek.setMax(1000);
        osdSeek.setKeyProgressIncrement(25);
        osdSeek.setFocusable(true);
        try {
            osdSeek.getProgressDrawable().setColorFilter(0xff38bdf8, android.graphics.PorterDuff.Mode.SRC_IN);
            osdSeek.getThumb().setColorFilter(0xffffffff, android.graphics.PorterDuff.Mode.SRC_IN);
        } catch (Throwable ignore) {}
        osdSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    if (!seekBar.isPressed()) {
                        try {
                            long dur = ClaudeVideo.duration();
                            if (dur > 0) ClaudeVideo.seek(Math.round((progress / 1000f) * dur));
                        } catch (Throwable ignore) {}
                    }
                    resetOsdTimeout();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                try {
                    long dur = ClaudeVideo.duration();
                    if (dur > 0) ClaudeVideo.seek(Math.round((seekBar.getProgress() / 1000f) * dur));
                } catch (Throwable ignore) {}
                resetOsdTimeout();
            }
        });
        seekRow.addView(osdSeek, new LinearLayout.LayoutParams(0, -2, 1f));
        osdTime = new TextView(a);
        osdTime.setText("00:00 / 00:00");
        osdTime.setTextColor(0xffffffff);
        osdTime.setTextSize(13);
        osdTime.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        osdTime.setShadowLayer(6f, 0, 1f, 0xcc000000);
        osdTime.setPadding(10 * dp, 0, 4 * dp, 0);
        seekRow.addView(osdTime);
        osdSpeedRibbon = new LinearLayout(a);
        osdSpeedRibbon.setGravity(Gravity.CENTER_VERTICAL);
        osdSpeedRibbon.setPadding(8 * dp, 8 * dp, 8 * dp, 8 * dp);
        GradientDrawable rbg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x2cffffff, 0x10ffffff});
        rbg.setCornerRadius(30 * dp);
        rbg.setStroke(Math.max(1, dp), 0x80ffffff);
        osdSpeedRibbon.setBackground(rbg);
        osdSpeedRibbon.setVisibility(View.GONE);
        fillSpeedRibbon(a, dp);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(-2, -2);
        rbp.gravity = Gravity.CENTER_HORIZONTAL;
        rbp.bottomMargin = 10 * dp;
        bottomBar.addView(osdSpeedRibbon, rbp);
        osdHwRibbon = new LinearLayout(a);
        osdHwRibbon.setGravity(Gravity.CENTER_VERTICAL);
        osdHwRibbon.setPadding(8 * dp, 8 * dp, 8 * dp, 8 * dp);
        osdHwRibbon.setBackground(rbg.getConstantState().newDrawable().mutate());
        osdHwRibbon.setVisibility(View.GONE);
        fillHwRibbon(a, item, dp);
        LinearLayout.LayoutParams hbp = new LinearLayout.LayoutParams(-2, -2);
        hbp.gravity = Gravity.CENTER_HORIZONTAL;
        hbp.bottomMargin = 10 * dp;
        bottomBar.addView(osdHwRibbon, hbp);
        bottomBar.addView(seekRow);

        HorizontalScrollView btnScroll = new HorizontalScrollView(a);
        btnScroll.setHorizontalScrollBarEnabled(false);
        btnScroll.setFillViewport(true);
        LinearLayout btnRow = new LinearLayout(a);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        btnRow.setPadding(0, 6 * dp, 0, 0);
        // three equal-weight sections so play / pause sits exactly in the middle of the screen:
        // [tools .......] [previous | PLAY | next] [....... -10  +10  lock]
        final LinearLayout leftBox = new LinearLayout(a);
        leftBox.setOrientation(LinearLayout.HORIZONTAL);
        leftBox.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        final LinearLayout centerBox = new LinearLayout(a);
        centerBox.setOrientation(LinearLayout.HORIZONTAL);
        centerBox.setGravity(Gravity.CENTER);
        final LinearLayout rightBox = new LinearLayout(a);
        rightBox.setOrientation(LinearLayout.HORIZONTAL);
        rightBox.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        btnRow.addView(leftBox, new LinearLayout.LayoutParams(0, -2, 5f));
        btnRow.addView(centerBox, new LinearLayout.LayoutParams(0, -2, 1f));
        btnRow.addView(rightBox, new LinearLayout.LayoutParams(0, -2, 5f));
        osdLockBtn = osdOrb(a, "", dp); osdLockBtn.setContentDescription("Lock");
        withIcon(osdLockBtn, new ClaudeIcon(ClaudeIcon.LOCK, 0xff0b1220, 0xffffffff), dp);
        osdLockBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setScreenLock(a, true, dp);
            }
        });
        final TextView hwBadge = osdOrb(a, DECODERS[ClaudeVideo.vlcDecoder] + " \u25BE", dp);
        osdHwBtn = hwBadge;
        hwBadge.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleRibbon(osdHwRibbon, hwBadge, dp);
            }
        });
        LinearLayout.LayoutParams hwLp = chipLp(dp);
        hwLp.leftMargin = 0;
        slot(leftBox, hwBadge, 68, 52);
        osdAspectBtn = osdOrb(a, "Fit", dp);
        osdAspectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                cycleAspectRatio(a);
                resetOsdTimeout();
            }
        });
        // Fit sits in the right half (added after +10)
        osdSpeedBtn = osdOrb(a, speedLabel() + " \u25BE", dp);
        osdSpeedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleRibbon(osdSpeedRibbon, osdSpeedBtn, dp);
            }
        });
        slot(leftBox, osdSpeedBtn, 68, 52);

        TextView audBtn = osdOrb(a, "", dp); audBtn.setContentDescription("Audio"); withIcon(audBtn, new ClaudeIcon(ClaudeIcon.AUDIO, 0xff0b1220, 0xffffffff), dp);
        audBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                java.util.List<String> list = ClaudeVideo.getAudioTrackList();
                if (list.isEmpty()) {
                    Toast.makeText(a, "Only default audio track in stream", Toast.LENGTH_SHORT).show();
                } else {
                    int next = (ClaudeVideo.getSelectedAudioTrackIndex() + 1) % list.size();
                    ClaudeVideo.selectAudioTrackIndex(next);
                    Toast.makeText(a, "Audio: " + list.get(next), Toast.LENGTH_SHORT).show();
                }
                resetOsdTimeout();
            }
        });
        slot(leftBox, audBtn, 52);

        TextView subBtn = osdOrb(a, "CC", dp); subBtn.setContentDescription("Subtitles");
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeVideo.cycleSubtitleTrack();
                Toast.makeText(a, "Switched subtitle track", Toast.LENGTH_SHORT).show();
                resetOsdTimeout();
            }
        });
        slot(leftBox, subBtn, 52);

        // equal slots: 5 buttons | PLAY (exact centre) | 5 buttons. previous ends the left half, next starts the right half.
        slot(leftBox, prevOrb, 52);
        slot(centerBox, osdPlayBtn, 64);
        slot(rightBox, nextOrb, 52);
        TextView rewBtn = osdOrb(a, "", dp);
        withIcon(rewBtn, new SeekIcon(false), dp);
        rewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                seekRelative(-10000);
                showDoubleTapFeedback("-10s", Gravity.CENTER_VERTICAL | Gravity.LEFT);
                resetOsdTimeout();
            }
        });
        rewBtn.setLayoutParams(chipLp(dp));
        slot(rightBox, rewBtn, 52);
        TextView fwdBtn = osdOrb(a, "", dp);
        withIcon(fwdBtn, new SeekIcon(true), dp);
        fwdBtn.setLayoutParams(chipLp(dp));
        fwdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                seekRelative(10000);
                showDoubleTapFeedback("+10s", Gravity.CENTER_VERTICAL | Gravity.RIGHT);
                resetOsdTimeout();
            }
        });
        slot(rightBox, fwdBtn, 52);
        slot(rightBox, osdAspectBtn, 72, 52);
        slot(rightBox, osdLockBtn, 52);          // the lock is the very last button
        btnScroll.addView(btnRow, new FrameLayout.LayoutParams(-2, -2));
        bottomBar.addView(btnScroll);
        osd.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // -----------------------------------------------------------------------------------------
        // MX PLAYER GESTURE HUD (Centered Floating Brightness / Volume / Seek Indicator)
        // -----------------------------------------------------------------------------------------
        gestureHudContainer = new FrameLayout(a);
        gestureHudContainer.setVisibility(View.GONE);
        GradientDrawable ghg = new GradientDrawable();
        ghg.setColor(0x8c000000);
        ghg.setCornerRadius(20 * dp);
        ghg.setStroke(dp, 0x55ffffff);
        gestureHudContainer.setBackground(ghg);
        gestureHudContainer.setPadding(24 * dp, 16 * dp, 24 * dp, 16 * dp);

        LinearLayout ghLayout = new LinearLayout(a);
        ghLayout.setOrientation(LinearLayout.VERTICAL);
        ghLayout.setGravity(Gravity.CENTER);

        gestureHudIcon = new TextView(a);
        gestureHudIcon.setText("☀️");
        gestureHudIcon.setTextSize(32);
        gestureHudIcon.setGravity(Gravity.CENTER);
        ghLayout.addView(gestureHudIcon);

        gestureHudText = new TextView(a);
        gestureHudText.setText("50%");
        gestureHudText.setTextColor(0xffffffff);
        gestureHudText.setTextSize(18);
        gestureHudText.setTypeface(Typeface.DEFAULT_BOLD);
        gestureHudText.setGravity(Gravity.CENTER);
        gestureHudText.setPadding(0, 4 * dp, 0, 8 * dp);
        ghLayout.addView(gestureHudText);

        gestureHudProgress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        gestureHudProgress.setMax(100);
        gestureHudProgress.setProgress(50);
        ghLayout.addView(gestureHudProgress, new LinearLayout.LayoutParams(140 * dp, 8 * dp));

        gestureHudContainer.addView(ghLayout);
        FrameLayout.LayoutParams ghlp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        osd.addView(gestureHudContainer, ghlp);

        // -----------------------------------------------------------------------------------------
        // DOUBLE-TAP ANIMATED FEEDBACK RIPPLE (Left / Center / Right)
        // -----------------------------------------------------------------------------------------
        doubleTapFeedback = new TextView(a);
        doubleTapFeedback.setVisibility(View.GONE);
        doubleTapFeedback.setTextColor(0xffffffff);
        doubleTapFeedback.setTextSize(16);
        doubleTapFeedback.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable dtg = new GradientDrawable();
        dtg.setColor(0x8c000000);
        dtg.setCornerRadius(24 * dp);
        dtg.setStroke(dp, 0x55ffffff);
        doubleTapFeedback.setBackground(dtg);
        doubleTapFeedback.setPadding(20 * dp, 10 * dp, 20 * dp, 10 * dp);
        osd.addView(doubleTapFeedback, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // -----------------------------------------------------------------------------------------
        // MX PLAYER SIGNATURE TOUCH GESTURE ENGINE (TouchListener)
        // -----------------------------------------------------------------------------------------
        osd.setOnTouchListener(new View.OnTouchListener() {
            private float startX = 0f;
            private float startY = 0f;
            private boolean isGesturing = false;
            private int gestureMode = 0; // 1: Brightness, 2: Volume, 3: Seek
            private float initialBrightness = 0.5f;
            private int initialVolume = 0;
            private int maxVolume = 15;
            private long initialSeekPos = 0;
            private long scrubTargetMs = 0;

            private long lastTapTime = 0;
            private float lastTapX = 0;

            @Override public boolean onTouch(View v, MotionEvent ev) {
                // If Screen is Locked: ignore all gestures
                if (isScreenLocked) {
                    if (ev.getAction() == MotionEvent.ACTION_UP) showUnlockPill();       // a touch brings the Unlock pill back for a moment
                    return true;
                }

                switch (ev.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = ev.getX();
                        startY = ev.getY();
                        isGesturing = false;
                        gestureMode = 0;
                        scrubTargetMs = -1;      // no stale target: a scrub with unknown duration must not seek

                        // Check Double Tap
                        long now = System.currentTimeMillis();
                        if (now - lastTapTime < 350 && Math.abs(startX - lastTapX) < 120 * dp) {
                            lastTapTime = 0; // Handled
                            if (startX < dm.widthPixels * 0.35f) {
                                seekRelative(-10000);
                                showDoubleTapFeedback("⏪ -10s", Gravity.CENTER_VERTICAL | Gravity.LEFT);
                            } else if (startX > dm.widthPixels * 0.65f) {
                                seekRelative(10000);
                                showDoubleTapFeedback("⏩ +10s", Gravity.CENTER_VERTICAL | Gravity.RIGHT);
                            } else {
                                togglePlayPause();
                                showDoubleTapFeedback(isPlaying ? "▶ Play" : "⏸ Pause", Gravity.CENTER);
                            }
                            return true;
                        }
                        lastTapTime = now;
                        lastTapX = startX;

                        // Query current brightness
                        WindowManager.LayoutParams wlp = a.getWindow().getAttributes();
                        initialBrightness = wlp.screenBrightness;
                        if (initialBrightness < 0) initialBrightness = 0.5f;

                        // Query current volume
                        if (audioManager != null) {
                            initialVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                            maxVolume = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                        }
                        initialSeekPos = ClaudeVideo.position();
                        break;

                    case MotionEvent.ACTION_MOVE:
                        float dx = ev.getX() - startX;
                        float dy = ev.getY() - startY;

                        if (!isGesturing) {
                            if (Math.abs(dx) > 35 * dp && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                                isGesturing = true;
                                gestureMode = 3; // Horizontal Seek
                                hideOsdBars();
                            } else if (Math.abs(dy) > 35 * dp && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                                isGesturing = true;
                                hideOsdBars();
                                if (startX < dm.widthPixels * 0.5f) {
                                    gestureMode = 1; // Left: Screen Brightness
                                } else {
                                    gestureMode = 2; // Right: Media Volume
                                }
                            }
                        }

                        if (isGesturing) {
                            if (gestureMode == 1) {
                                // 1. Brightness: vertical swipe (drag up increases)
                                float delta = -dy / (dm.heightPixels * 0.75f);
                                float newBri = Math.max(0.01f, Math.min(1.0f, initialBrightness + delta));
                                WindowManager.LayoutParams lp = a.getWindow().getAttributes();
                                lp.screenBrightness = newBri;
                                a.getWindow().setAttributes(lp);

                                ClaudeSidePill.show(osd, true, newBri);

                            } else if (gestureMode == 2) {
                                // 2. Volume: vertical swipe (drag up increases)
                                float delta = -dy / (dm.heightPixels * 0.75f);
                                int deltaVol = Math.round(delta * maxVolume);
                                int newVol = Math.max(0, Math.min(maxVolume, initialVolume + deltaVol));
                                if (audioManager != null) {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0);
                                }
                                ClaudeSidePill.show(osd, false, (float) newVol / maxVolume);

                            } else if (gestureMode == 3) {
                                // 3. Seek: horizontal swipe (drag right forwards)
                                long totalDur = ClaudeVideo.duration();
                                if (totalDur > 0) {
                                    long scrubWindow = Math.min(totalDur, 180000L); // 3 min scrub window across screen
                                    long deltaMs = Math.round((dx / dm.widthPixels) * scrubWindow);
                                    scrubTargetMs = Math.max(0, Math.min(totalDur, initialSeekPos + deltaMs));

                                    String sign = deltaMs >= 0 ? "+" : "-";
                                    String deltaStr = sign + formatDuration(Math.abs(deltaMs));
                                    String hudStr = deltaStr + "\n[" + formatDuration(scrubTargetMs) + " / " + formatDuration(totalDur) + "]";
                                    int pct = Math.round(((float) scrubTargetMs / totalDur) * 100f);
                                    showGestureHud(deltaMs >= 0 ? "⏩" : "⏪", hudStr, pct);
                                }
                            }
                            return true;
                        }
                        break;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (isGesturing) {
                            if (gestureMode == 3 && scrubTargetMs >= 0) {
                                ClaudeVideo.seek(scrubTargetMs);
                            }
                            hideGestureHudDelayed();
                            isGesturing = false;
                            gestureMode = 0;
                            resetOsdTimeout();
                            return true;
                        }

                        // Single Tap: Toggle OSD controls
                        toggleOsdVisibility();
                        break;
                }
                return true;
            }
        });

        return osd;
    }

    /** Play / pause as plain glyphs (no emoji box). */
    private static String playGlyph(boolean playing) {
        return playing ? "\u275A\u275A" : "\u25B6\uFE0E";
    }

    /** Borderless icon button with a shadow, for the top fade. */
    private static TextView osdIcon(Activity a, String glyph, int sp, int dp) {
        TextView t = new TextView(a);
        t.setText(glyph);
        t.setTextColor(0xffffffff);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setShadowLayer(8f, 0, 2f, 0xcc000000);
        return t;
    }

    /** Glassy 3D disc for the centre controls: dark translucent body, light rim, top highlight. */
    private static TextView osdDisc(Activity a, String glyph, int sizeDp, int sp, int dp) {
        TextView t = new TextView(a);
        t.setText(glyph);
        t.setTextColor(0xffffffff);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setShadowLayer(6f, 0, 2f, 0x99000000);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x66ffffff, 0x40202a3a, 0x80000000});
        g.setShape(GradientDrawable.OVAL);
        g.setStroke(Math.max(1, Math.round(1.5f * dp)), 0x80ffffff);
        t.setBackground(g);
        t.setElevation(10 * dp);
        t.setLayoutParams(new LinearLayout.LayoutParams(sizeDp * dp, sizeDp * dp));
        t.setClickable(true);
        t.setFocusable(true);
        ClaudeFileOps.focusRing(t, (sizeDp / 2) * dp);
        return t;
    }

    /** One equal-width slot of the bottom row: the button sits centred in it, so every gap is the same and nothing overlaps. */
    private static void slot(LinearLayout box, View v, int sizeDp) {
        slot(box, v, sizeDp, sizeDp);
    }

    private static void slot(LinearLayout box, View v, int wDp, int hDp) {
        int dp = Math.max(1, Math.round(v.getResources().getDisplayMetrics().density));
        FrameLayout f = new FrameLayout(v.getContext());
        v.setLayoutParams(new FrameLayout.LayoutParams(wDp * dp, hDp * dp, Gravity.CENTER));
        f.addView(v);
        box.addView(f, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    private static LinearLayout.LayoutParams chipLp(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(46 * dp, 46 * dp); lp.leftMargin = 8 * dp; return lp;
    }

    private static String speedLabel() {
        return (currentPlaybackSpeed == Math.round(currentPlaybackSpeed) ? String.format(Locale.US, "%.1f", currentPlaybackSpeed)
                : String.format(Locale.US, "%.2f", currentPlaybackSpeed).replaceAll("0$", "")) + "x";
    }

    /** Opens one ribbon (speed or decoder) above the seek bar and closes the other; the button lights while open. */
    private static void toggleRibbon(LinearLayout ribbon, TextView btn, int dp) {
        if (ribbon == null) return;
        boolean open = ribbon.getVisibility() != View.VISIBLE;
        for (LinearLayout o : new LinearLayout[] {osdSpeedRibbon, osdHwRibbon}) {
            if (o != null && o != ribbon) o.setVisibility(View.GONE);
        }
        ribbon.setVisibility(open ? View.VISIBLE : View.GONE);
        if (btn != null) btn.setBackground(bgOf(btn, dp, open));
        if (open) {
            ribbon.setAlpha(0f);
            ribbon.setTranslationY(12 * dp);
            ribbon.animate().alpha(1f).translationY(0f).setDuration(160).start();
        }
        resetOsdTimeout();
    }

    /** Decoder ribbon: the video's own resolution, then HW+ / HW / SW like MX Player; a change replays from the same second. */
    private static void fillHwRibbon(final Activity a, final VideoItem item, final int dp) {
        if (osdHwRibbon == null) return;
        osdHwRibbon.removeAllViews();
        String res = item != null && item.resolution != null ? item.resolution.replace("x", "\u00D7") : "";
        if (res.length() > 0) {
            TextView info = osdChip(a, res, dp);
            info.setBackground(null);
            info.setTextColor(0xffbae6fd);
            osdHwRibbon.addView(info);
        }
        String[] hint = {"Hardware video", "Hardware only", "Software"};
        for (int i = 0; i < DECODERS.length; i++) {
            final int di = i;
            TextView c = osdChip(a, DECODERS[i], dp);
            c.setBackground(chipBg(dp, ClaudeVideo.vlcDecoder == i));
            c.setContentDescription(hint[i]);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    osdHwRibbon.setVisibility(View.GONE);
                    if (ClaudeVideo.vlcDecoder == di) return;
                    ClaudeVideo.vlcDecoder = di;
                    ClaudeVideo.decoderMode = (di == 2) ? 2 : (di == 1 ? 1 : 0);
                    if (di == 2 && ClaudeVideo.preferredEngine == 1) ClaudeVideo.setEngine(2);
                    else if (di != 2 && ClaudeVideo.preferredEngine == 2) ClaudeVideo.setEngine(1);
                    final long at = ClaudeVideo.position();
                    final VideoItem it = activeVideo;
                    if (it == null) return;
                    final int seekGen = vidGen;
                    startFullscreenVideo(a, it, activePlaylistIndex);
                    final int newGen = vidGen;
                    UI.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (at > 0 && newGen == vidGen && isFullscreenPlaying && seekGen != vidGen) ClaudeVideo.seek(at);
                        }
                    }, 900);
                    Toast.makeText(a, DECODERS[di] + " decoder", Toast.LENGTH_SHORT).show();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, 44 * dp);
            lp.leftMargin = 8 * dp;
            osdHwRibbon.addView(c, lp);
        }
    }

    /** Puts a drawn icon at the start of a chip (alone when the chip has no text). */
    private static void withIcon(TextView t, android.graphics.drawable.Drawable d, int dp) {
        int sz = 22 * dp;
        d.setBounds(0, 0, sz, sz);
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(t.getText().length() > 0 ? 8 * dp : 0);
        if (t.getText().length() == 0 && "orb".equals(t.getTag())) t.setPadding((52 * dp - sz) / 2, 0, 0, 0);      // icon-only orb: icon in the middle
    }

    /** Circular arrow with "10" inside: back (counter-clockwise) or forward (clockwise). */
    private static final class SeekIcon extends android.graphics.drawable.Drawable {
        private final boolean fwd;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF ovalR = new android.graphics.RectF();
        private final android.graphics.Path triPath = new android.graphics.Path();

        SeekIcon(boolean fwd) {
            this.fwd = fwd;
        }

        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), cx = b.exactCenterX(), cy = b.exactCenterY(), rr = w * 0.40f;
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(w * 0.09f);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setColor(0xffffffff);
            ovalR.set(cx - rr, cy - rr, cx + rr, cy + rr);
            float start = fwd ? -60f : -120f, sweep = fwd ? 300f : -300f;
            c.drawArc(ovalR, start, sweep, false, p);
            double a = Math.toRadians(start);
            float ex = cx + (float) Math.cos(a) * rr, ey = cy + (float) Math.sin(a) * rr;
            p.setStyle(android.graphics.Paint.Style.FILL);
            triPath.reset();
            float k = w * 0.16f, dir = fwd ? 1f : -1f;
            triPath.moveTo(ex + dir * k, ey);
            triPath.lineTo(ex - dir * k * 0.3f, ey - k);
            triPath.lineTo(ex - dir * k * 0.3f, ey + k);
            triPath.close();
            c.drawPath(triPath, p);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTextSize(w * 0.36f);
            p.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
            c.drawText("10", cx, cy + w * 0.13f, p);
        }

        @Override public void setAlpha(int alpha) {}

        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}

        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** The speed ribbon: every speed as a chip, the current one lit; a tap sets it and folds the ribbon away. */
    private static void fillSpeedRibbon(final Activity a, final int dp) {
        if (osdSpeedRibbon == null) return;
        osdSpeedRibbon.removeAllViews();
        for (int i = 0; i < SPEED_STEPS.length; i++) {
            final float sp = SPEED_STEPS[i];
            String lbl = (sp == Math.round(sp) ? String.format(Locale.US, "%.1f", sp) : String.format(Locale.US, "%.2f", sp).replaceAll("0$", "")) + "x";
            TextView c = osdChip(a, lbl, dp);
            boolean on = Math.abs(sp - currentPlaybackSpeed) < 0.01f;
            c.setBackground(chipBg(dp, on));
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    currentPlaybackSpeed = sp;
                    ClaudeVideo.setSpeed(currentPlaybackSpeed);
                    if (osdSpeedBtn != null) {
                        osdSpeedBtn.setText(speedLabel() + "  \u25BE");
                        osdSpeedBtn.setBackground(bgOf(osdSpeedBtn, dp, false));
                    }
                    fillSpeedRibbon(a, dp);
                    osdSpeedRibbon.setVisibility(View.GONE);
                    resetOsdTimeout();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, 44 * dp);
            if (i > 0) lp.leftMargin = 8 * dp;
            osdSpeedRibbon.addView(c, lp);
        }
    }

    /** Small outlined chip for the bottom tools (lock, HW+, aspect, speed, Audio, Sub, Open With, -10 / +10). */
    private static TextView osdChip(Activity a, String text, int dp) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextColor(0xffffffff);
        t.setTextSize(14);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setShadowLayer(6f, 0, 1f, 0xcc000000);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setMinWidth(72 * dp);
        t.setPadding(16 * dp, 0, 16 * dp, 0);
        t.setBackground(chipBg(dp, false));
        t.setElevation(4 * dp);
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, 44 * dp));
        t.setClickable(true);
        t.setFocusable(true);
        ClaudeFileOps.focusRing(t, 22 * dp);
        return t;
    }

    /** Clear transparent crystal-glass orb for video tools. */
    private static android.graphics.drawable.Drawable orbBg(int dp, boolean on) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                on ? new int[] {0x44ffffff, 0x18ffffff} : new int[] {0x22ffffff, 0x08ffffff});
        base.setShape(GradientDrawable.OVAL);
        base.setStroke(Math.max(1, Math.round(1.4f * dp)), on ? 0xccbae6fd : 0x78ffffff);
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x66ffffff, 0x18ffffff, 0x00ffffff});
        gloss.setShape(GradientDrawable.OVAL);
        GradientDrawable caustic = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00ffffff, 0x38bae6fd});
        caustic.setShape(GradientDrawable.OVAL);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {base, gloss, caustic});
        ld.setLayerInset(1, 7 * dp, 2 * dp, 7 * dp, 26 * dp);
        ld.setLayerInset(2, 9 * dp, 38 * dp, 9 * dp, 2 * dp);
        return ld;
    }

    private static TextView osdOrb(Activity a, String text, int dp) {
        TextView t = osdChip(a, text, dp);
        int s = 52 * dp;
        t.setMinWidth(s);
        t.setMinHeight(s);
        t.setPadding(0, 0, 0, 0);
        t.setTextSize(text.length() > 4 ? 11 : 13);
        t.setBackground(orbBg(dp, false));
        t.setTag("orb");
        t.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        ClaudeFileOps.focusRing(t, 26 * dp);
        return t;
    }

    private static android.graphics.drawable.Drawable bgOf(View b, int dp, boolean on) {
        return "orb".equals(b.getTag()) ? orbBg(dp, on) : chipBg(dp, on);
    }

    /** Clear transparent crystal-glass pill: subtle dome sheen, translucent body, prism rim. */
    private static android.graphics.drawable.Drawable chipBg(int dp, boolean on) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                on ? new int[] {0x42ffffff, 0x18ffffff} : new int[] {0x22ffffff, 0x08ffffff});
        g.setCornerRadius(22 * dp);
        g.setStroke(Math.max(1, Math.round(1.3f * dp)), on ? 0xccbae6fd : 0x78ffffff);
        GradientDrawable men = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x52ffffff, 0x14ffffff, 0x00ffffff});
        men.setCornerRadius(22 * dp);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {g, men});
        ld.setLayerInset(1, 6 * dp, 2 * dp, 6 * dp, 22 * dp);
        return ld;
    }

    private static void showGestureHud(String icon, String text, int progress) {
        if (gestureHudContainer == null) return;
        if (gestureHudHideRunnable != null) UI.removeCallbacks(gestureHudHideRunnable);

        gestureHudIcon.setText(icon);
        gestureHudText.setText(text);
        gestureHudProgress.setProgress(progress);
        gestureHudContainer.setVisibility(View.VISIBLE);
        hideGestureHudDelayed();       // never left on screen, even when the finger-up is lost
    }

    private static void hideGestureHudDelayed() {
        if (gestureHudHideRunnable != null) UI.removeCallbacks(gestureHudHideRunnable);
        gestureHudHideRunnable = new Runnable() {
            @Override public void run() {
                if (gestureHudContainer != null) {
                    gestureHudContainer.setVisibility(View.GONE);
                }
            }
        };
        UI.postDelayed(gestureHudHideRunnable, 1200);
    }

    private static void showDoubleTapFeedback(String msg, int gravity) {
        if (doubleTapFeedback == null) return;
        if (doubleTapHideRunnable != null) UI.removeCallbacks(doubleTapHideRunnable);

        doubleTapFeedback.setText(msg);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) doubleTapFeedback.getLayoutParams();
        lp.gravity = gravity;
        doubleTapFeedback.setLayoutParams(lp);
        doubleTapFeedback.setVisibility(View.VISIBLE);

        doubleTapHideRunnable = new Runnable() {
            @Override public void run() {
                if (doubleTapFeedback != null) doubleTapFeedback.setVisibility(View.GONE);
            }
        };
        UI.postDelayed(doubleTapHideRunnable, 700);
    }

    private static final Runnable hideUnlock = new Runnable() {
        @Override public void run() {
            if (osdFloatingLock != null) osdFloatingLock.animate().alpha(0f).setDuration(300).withEndAction(new Runnable() {
                @Override public void run() {
                    if (osdFloatingLock != null && osdFloatingLock.getAlpha() == 0f) osdFloatingLock.setVisibility(View.GONE);
                }
            }).start();
        }
    };

    /** Shows the Unlock pill with a soft fade; it fades away again after 3 seconds. */
    private static void showUnlockPill() {
        if (osdFloatingLock == null || !isScreenLocked) return;
        UI.removeCallbacks(hideUnlock);
        osdFloatingLock.animate().cancel();
        osdFloatingLock.setVisibility(View.VISIBLE);
        osdFloatingLock.bringToFront();
        osdFloatingLock.animate().alpha(1f).setDuration(200).start();
        UI.postDelayed(hideUnlock, 3000);
    }

    private static void setScreenLock(Activity a, boolean locked, int dp) {
        isScreenLocked = locked;
        if (locked) {
            hideOsdBars();
            if (osdFloatingLock != null) osdFloatingLock.setAlpha(0f);
            showUnlockPill();
        } else {
            UI.removeCallbacks(hideUnlock);
            if (osdFloatingLock != null) {
                osdFloatingLock.animate().cancel();
                osdFloatingLock.setVisibility(View.GONE);
            }
            showOsdBars();
            resetOsdTimeout();
        }
    }

    private static void toggleOsdVisibility() {
        if (isScreenLocked) return;
        if (osdTopBar == null || osdBottomBar == null) return;

        boolean currentlyVisible = osdTopBar.getVisibility() == View.VISIBLE;
        if (currentlyVisible) {
            hideOsdBars();
        } else {
            showOsdBars();
            resetOsdTimeout();
        }
    }

    private static void showOsdBars() {
        if (osdCenter != null) osdCenter.setVisibility(View.VISIBLE);
        if (osdTopBar != null) osdTopBar.setVisibility(View.VISIBLE);
        if (osdBottomBar != null) osdBottomBar.setVisibility(View.VISIBLE);
        if (osdPlayBtn != null) osdPlayBtn.post(new Runnable() {
            @Override public void run() {
                if (osdPlayBtn != null && osdPlayBtn.isAttachedToWindow()) osdPlayBtn.requestFocus();
            }
        });
    }

    private static void hideOsdBars() {
        // any open ribbon folds away and its button goes back to normal, so the next tap opens it again
        if (osdHwRibbon != null) osdHwRibbon.setVisibility(View.GONE);
        if (osdSpeedRibbon != null) osdSpeedRibbon.setVisibility(View.GONE);
        for (TextView b : new TextView[] {osdHwBtn, osdSpeedBtn}) {
            if (b != null) b.setBackground(bgOf(b, Math.max(1, Math.round(b.getResources().getDisplayMetrics().density)), false));
        }
        if (osdCenter != null) osdCenter.setVisibility(View.GONE);
        if (osdTopBar != null) osdTopBar.setVisibility(View.GONE);
        if (osdBottomBar != null) osdBottomBar.setVisibility(View.GONE);
    }

    private static void resetOsdTimeout() {
        if (osdHideRunnable != null) UI.removeCallbacks(osdHideRunnable);
        osdHideRunnable = new Runnable() {
            @Override public void run() {
                if ((osdSpeedRibbon != null && osdSpeedRibbon.getVisibility() == View.VISIBLE)
                        || (osdHwRibbon != null && osdHwRibbon.getVisibility() == View.VISIBLE)) {
                    UI.postDelayed(this, 4000);          // keep the controls while a speed is being picked
                } else if (isFullscreenPlaying && !isScreenLocked) {
                    hideOsdBars();
                }
            }
        };
        UI.postDelayed(osdHideRunnable, 4000);
    }

    private static void togglePlayPause() {
        try {
            long dur = ClaudeVideo.duration(), pos = ClaudeVideo.position();
            if (!isPlaying && dur > 0 && pos >= dur - 450) ClaudeVideo.seek(0);
            isPlaying = !isPlaying;
            ClaudeVideo.setPlaying(isPlaying);
            if (osdPlayBtn != null) {
                osdPlayBtn.setText(playGlyph(isPlaying));
            }
            if (isPlaying) startPositionTicker();
        } catch (Throwable ignore) {}
    }

    private static void seekRelative(long deltaMs) {
        try {
            long p = ClaudeVideo.position();
            long dur = ClaudeVideo.duration();
            long target = Math.max(0, dur > 0 ? Math.min(dur, p + deltaMs) : p + deltaMs);
            ClaudeVideo.seek(target);
        } catch (Throwable ignore) {}
    }

    private static void playAdjacentVideo(Activity a, int offset) {
        if (CURRENT_PLAYLIST.isEmpty()) return;
        int nextIdx = activePlaylistIndex + offset;
        if (nextIdx >= 0 && nextIdx < CURRENT_PLAYLIST.size()) {
            VideoItem nextItem = CURRENT_PLAYLIST.get(nextIdx);
            startFullscreenVideo(a, nextItem, nextIdx);
        } else {
            Toast.makeText(a, offset > 0 ? "End of playlist" : "First video", Toast.LENGTH_SHORT).show();
        }
    }

    private static void cycleAspectRatio(Activity a) {
        ClaudeVideo.cycleRatio();
        int r = ClaudeVideo.ratio;
        String lbl = "Fit";
        if (r == 1) lbl = "Stretch";
        else if (r == 2) lbl = "Zoom 125%";
        else if (r == 3) lbl = "Zoom 150%";
        else if (r == 4) lbl = "Zoom 180%";
        else if (r == 5) lbl = "Zoom 200%";
        if (osdAspectBtn != null) osdAspectBtn.setText(lbl);
        Toast.makeText(a, "Aspect Ratio: " + lbl, Toast.LENGTH_SHORT).show();
    }

    private static void startPositionTicker() {
        if (posTicker != null) UI.removeCallbacks(posTicker);
        posTicker = new Runnable() {
            @Override public void run() {
                if (ClaudeLife.visible && isFullscreenPlaying && isPlaying) {
                    try {
                        long timeMs = ClaudeVideo.position();
                        long durMs = ClaudeVideo.duration();
                        if (durMs > 0 && osdSeek != null && !osdSeek.isPressed()) {
                            osdSeek.setProgress(Math.round(((float) timeMs / durMs) * 1000f));
                        }
                        if (osdTime != null && durMs > 0) {
                            osdTime.setText(formatDuration(timeMs) + " / " + formatDuration(durMs));
                        }
                        if (durMs > 0 && timeMs >= durMs - 300) {
                            // playback ended: reset scrubber indicator cleanly so play restarts from 0
                            isPlaying = false;
                            if (osdSeek != null) osdSeek.setProgress(1000);
                            if (osdPlayBtn != null) osdPlayBtn.setText(playGlyph(false));
                            showOsdBars();
                            return;
                        }
                    } catch (Throwable ignore) {}
                    UI.postDelayed(this, 1000);
                }
            }
        };
        UI.post(posTicker);
    }

    public static boolean handleBack(Activity a, boolean up) {
        if (isFullscreenPlaying) {
            if (isScreenLocked) {
                int dpNow = Math.max(1, Math.round(a.getResources().getDisplayMetrics().density));
                if (up) setScreenLock(a, false, dpNow);
                return true;
            }
            if (up) closeFullscreen(a);
            return true;
        }
        if (currentFolderDrill != null) {
            if (up) {
                currentFolderDrill = null;
                renderCurrentView(a);
            }
            return true;
        }
        return false;
    }

    static boolean handleKey(Activity a, android.view.KeyEvent e) {
        if (!isFullscreenPlaying) return false;
        int k = e.getKeyCode();
        int action = e.getAction();
        boolean lockedMedia = k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (isScreenLocked) {
            if (action == android.view.KeyEvent.ACTION_UP) showUnlockPill();
            if (lockedMedia && action == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY) { if (!isPlaying) togglePlayPause(); }
                else if (k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE) { if (isPlaying) togglePlayPause(); }
                else togglePlayPause();
            }
            return k != android.view.KeyEvent.KEYCODE_BACK;
        }
        boolean handled = k == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || k == android.view.KeyEvent.KEYCODE_ENTER
                || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                || k == android.view.KeyEvent.KEYCODE_SPACE
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                || k == android.view.KeyEvent.KEYCODE_MEDIA_REWIND
                || k == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                || k == android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || k == android.view.KeyEvent.KEYCODE_CHANNEL_UP
                || k == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN
                || k == android.view.KeyEvent.KEYCODE_DPAD_UP
                || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
        if (!handled) return false;
        if (action != android.view.KeyEvent.ACTION_DOWN) return true;
        boolean osdShowing = osdBottomBar != null && osdBottomBar.getVisibility() == View.VISIBLE;
        if (osdShowing && (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                || k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                || k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER
                || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            resetOsdTimeout();
            return false; // let focused OSD button handle D-pad navigation & OK click when visible
        }
        if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_MEDIA_REWIND) {
            seekRelative(-10000);
            showDoubleTapFeedback("⏪ -10s", Gravity.CENTER_VERTICAL | Gravity.LEFT);
            return true;
        }
        if (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || k == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            seekRelative(10000);
            showDoubleTapFeedback("⏩ +10s", Gravity.CENTER_VERTICAL | Gravity.RIGHT);
            return true;
        }
        if (e.getRepeatCount() == 0) {
            if (k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY) {
                if (!isPlaying) togglePlayPause();
                showOsdBars();
                resetOsdTimeout();
                return true;
            }
            if (k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (isPlaying) togglePlayPause();
                showOsdBars();
                resetOsdTimeout();
                return true;
            }
            if (k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == android.view.KeyEvent.KEYCODE_SPACE
                    || k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER
                    || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
                togglePlayPause();
                showOsdBars();
                resetOsdTimeout();
                return true;
            }
            if (k == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || k == android.view.KeyEvent.KEYCODE_CHANNEL_UP) {
                playAdjacentVideo(a, 1);
                return true;
            }
            if (k == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN) {
                playAdjacentVideo(a, -1);
                return true;
            }
            if (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                showOsdBars();
                resetOsdTimeout();
                return true;
            }
        }
        return true;
    }

    public static void closeFullscreen(Activity a) {
        ++vidGen;
        if (osdHideRunnable != null) UI.removeCallbacks(osdHideRunnable);
        if (posTicker != null) UI.removeCallbacks(posTicker);
        try {
            // the screen stays awake for the whole app now (set on the Home screen): nothing to clear
        } catch (Throwable ignore) {}
        try {
            ClaudeVideo.stop();
        } catch (Throwable ignore) {}
        if (playerContainer != null) {
            playerContainer.removeAllViews();
            playerContainer.setVisibility(View.GONE);
        }
        isFullscreenPlaying = false;
        isPlaying = false;
        if (galleryLayout != null) {
            galleryLayout.setVisibility(View.VISIBLE);
            galleryLayout.post(new Runnable() {
                @Override public void run() {
                    if (galleryLayout == null || galleryLayout.getVisibility() != View.VISIBLE) return;
                    View f = ClaudeKeyNav.firstFocusable(galleryLayout);
                    if (f != null) f.requestFocus();
                    else galleryLayout.requestFocus();
                }
            });
        }
    }

    public static void stop() {
        ++vidGen;
        if (osdHideRunnable != null) UI.removeCallbacks(osdHideRunnable);
        if (posTicker != null) UI.removeCallbacks(posTicker);
        try {
            ClaudeVideo.stop();
        } catch (Throwable ignore) {}
        isFullscreenPlaying = false;
        isPlaying = false;
    }

    public static String formatDuration(long ms) {
        if (ms <= 0) return "--:--";
        long s = (ms / 1000) % 60;
        long m = (ms / (1000 * 60)) % 60;
        long h = ms / (1000 * 60 * 60);
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    public static String formatSize(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }
}
