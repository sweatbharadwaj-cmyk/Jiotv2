package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.OverScroller;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 100% Native Android YouTube & YouTube Music engine for S.TV+ Tablet:
 * - Virtualized 3-column grid with recycled ViewHolders and OverScroller kinetic fling
 * - LRU + disk Bitmap thumbnail cache with async background pre-warming
 * - InnerTube ANDROID_VR feed & pagination + VISIONOS -> ANDROID_VR -> IOS stream extraction
 * - Native ExoPlayer playback (via Media3 reflection) with fast ~600ms startup buffer, zero ads,
 *   zero black WebView frame, TextureView aspect modes, and Banana-style swipe HUDs
 * - Real ExoPlayer Music mode with synced SeekBar & real Play/Pause progress (zero fake progress)
 * - Persistent transparent frosted bottom bar: Home | Music | You (embedded signed-in WebView)
 */
public final class ClaudeYtNative {
    private ClaudeYtNative() {}

    private static final String TAG = "ClaudeYtNative";
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private static final String VR_UA = "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12; Quest 3)";
    private static final String ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";
    private static final String VISION_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";
    private static final String IOS_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";
    private static final String STREAM_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static GradientDrawable makeJewelGlassDrawable(float radiusPx, int topColor, int botColor, int strokeColor, float strokePx) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topColor, botColor});
        d.setCornerRadius(radiusPx);
        if (strokePx > 0f) {
            d.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        }
        return d;
    }

    private static void applyYoutubeAuthHeaders(Map<String, String> hdrs, String origin) {
        try {
            if (!ClaudeYtWeb.isSignedIn()) return;
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            String ck = cm.getCookie(origin);
            if (ck == null || ck.isEmpty()) ck = cm.getCookie("https://www.youtube.com");
            if (ck == null || ck.isEmpty()) return;
            hdrs.put("Cookie", ck);

            String sapisid = null;
            for (String key : new String[]{"SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID"}) {
                Matcher m = Pattern.compile("(?:^|;\\s*)" + Pattern.quote(key) + "=([^;]+)").matcher(ck);
                if (m.find()) {
                    sapisid = m.group(1);
                    break;
                }
            }
            if (sapisid != null && !sapisid.isEmpty()) {
                long ts = System.currentTimeMillis() / 1000L;
                String input = ts + " " + sapisid + " " + origin;
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
                byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
                StringBuilder hex = new StringBuilder();
                for (byte b : digest) {
                    hex.append(String.format(Locale.US, "%02x", b & 0xff));
                }
                String hash = ts + "_" + hex;
                hdrs.put("Authorization", "SAPISIDHASH " + hash + " SAPISID1PHASH " + hash + " SAPISID3PHASH " + hash);
                hdrs.put("X-Origin", origin);
            }
        } catch (Throwable ignore) {}
    }

    private static final String DEFAULT_VISITOR_DATA =
            "Cgt0eWRrbHFzN0gxNCi2nZbYBjIKCgJJThIEGgAgM2KrAgqoAkN0c0JDQVVTalFFQkRCNlBERXRIa3RwMm1WMHdwZVczS2xvX1Y1T0xXNzFOTXF3SWRZUlJwanJpSWpZYmNoQlgzZlpXX0VTSFAwdzdKa0k3T1djd0pKMzNQR3pIbWJLZUUyd0lpTnB6N0VTaXA4U2tjb1lOckd1X3JhVEdkQ0dncGlNLXhVQWYwVnVwNm5LVnR0SjNYQ3dFbWd1a1FWNHJXU1M5Ry01S2NqUVdGZksxNlhNdGNVanlsSjY0MlJvckxZU0ZhRDBvQlRKRkFSeFk5V3I3OF9zTzExYTdvQjl1VGNNUzh4U0otNFhVZ25KSU9GeTI1dEZrcHNRSnNmRlJuSno1akkzVTFpdFUtYTZfZlJkOHN3N21wM0d0THNUYUxvRks1bU1B";

    private static final String[] HOME_CATS = {"All", "Trending", "Music", "Hindi", "Cricket", "Movies", "Gaming", "News", "Live"};
    private static final String[] MUSIC_CATS = {"Top Charts", "New Releases", "Bollywood", "Punjabi", "Pop", "Rock", "Chill", "Workout"};

    private static volatile String cachedVisitorData = DEFAULT_VISITOR_DATA;
    private static volatile int cachedSts = 20073;
    private static volatile long visitorFetchedMs = 0L;

    private static final ExecutorService NET_POOL = Executors.newFixedThreadPool(4, namedFactory("yt-net"));
    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(4, namedFactory("yt-img"));
    private static final ExecutorService PREWARM_POOL = Executors.newSingleThreadExecutor(namedFactory("yt-warm"));

    private static ThreadFactory namedFactory(final String prefix) {
        return new ThreadFactory() {
            private final AtomicInteger seq = new AtomicInteger(1);
            @Override public Thread newThread(Runnable r) {
                Thread t = new Thread(r, prefix + "-" + seq.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        };
    }

    // -------------------------------------------------------------------------
    // Models & Caches
    // -------------------------------------------------------------------------
    static final class VideoItem {
        final String videoId;
        final String title;
        final String thumbnailUrl;
        final String channelTitle;
        final String viewsText;
        final String durationText;
        final boolean isLive;

        VideoItem(String videoId, String title, String thumbnailUrl, String channelTitle,
                  String viewsText, String durationText, boolean isLive) {
            this.videoId = videoId;
            this.title = title == null ? "" : title;
            this.thumbnailUrl = (thumbnailUrl == null || thumbnailUrl.isEmpty())
                    ? "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg" : thumbnailUrl;
            this.channelTitle = channelTitle == null ? "" : channelTitle;
            this.viewsText = viewsText == null ? "" : viewsText;
            this.durationText = durationText == null ? "" : durationText;
            this.isLive = isLive;
        }
    }

    static final class QualityOption {
        final String label;
        final String url;
        final int height;
        final int bitrate;

        QualityOption(String label, String url, int height, int bitrate) {
            this.label = label;
            this.url = url;
            this.height = height;
            this.bitrate = bitrate;
        }
    }

    static final class StreamInfo {
        final String videoId;
        final String title;
        final String author;
        final String hlsUrl;
        final String combinedUrl;
        final String videoUrl;
        final String audioUrl;
        final long durationSec;
        final boolean isLive;
        final List<QualityOption> qualities;
        final String clientUsed;

        StreamInfo(String videoId, String title, String author, String hlsUrl, String combinedUrl,
                   String videoUrl, String audioUrl, long durationSec, boolean isLive,
                   List<QualityOption> qualities, String clientUsed) {
            this.videoId = videoId;
            this.title = title;
            this.author = author;
            this.hlsUrl = hlsUrl;
            this.combinedUrl = combinedUrl;
            this.videoUrl = videoUrl;
            this.audioUrl = audioUrl;
            this.durationSec = durationSec;
            this.isLive = isLive;
            this.qualities = qualities;
            this.clientUsed = clientUsed;
        }
    }

    private static final class FeedResult {
        final List<VideoItem> items;
        final String continuation;
        FeedResult(List<VideoItem> items, String continuation) {
            this.items = items;
            this.continuation = continuation;
        }
    }

    private static final class FeedCacheEntry {
        final List<VideoItem> items = new ArrayList<VideoItem>();
        String continuation = null;
        long updatedAtMs = 0L;
        boolean hasMore = false;
    }

    private static final ConcurrentHashMap<String, FeedCacheEntry> FEED_CACHE = new ConcurrentHashMap<String, FeedCacheEntry>();
    private static final AtomicBoolean prewarmStarted = new AtomicBoolean(false);
    private static volatile Context appCtx;

    // -------------------------------------------------------------------------
    // LRU + Disk Bitmap Cache
    // -------------------------------------------------------------------------
    private static final class ThumbCache {
        private static final int MAX_KB = (int) Math.min(24 * 1024L, Math.max(8 * 1024L, (Runtime.getRuntime().maxMemory() / 1024L) / 8L));
        private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(MAX_KB) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return value == null ? 1 : Math.max(1, value.getByteCount() / 1024);
            }
        };
        private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new HashSet<String>());
        private static File diskDir;

        private static File dir(Context c) {
            if (diskDir == null && c != null) {
                diskDir = new File(c.getApplicationContext().getCacheDir(), "yt_thumbs");
                if (!diskDir.exists()) diskDir.mkdirs();
            }
            return diskDir;
        }

        static Bitmap getMem(String id) {
            return id == null ? null : MEM.get(id);
        }

        static void clearMem() {
            MEM.evictAll();
        }

        static void clearAll(Context c) {
            MEM.evictAll();
            File d = dir(c);
            if (d != null && d.exists()) {
                File[] fs = d.listFiles();
                if (fs != null) for (File f : fs) { try { f.delete(); } catch (Throwable ignore) {} }
            }
        }

        static int memCount() {
            return MEM.snapshot().size();
        }

        static void prefetch(final Context c, final String id, final String url) {
            if (c == null || id == null || id.isEmpty() || MEM.get(id) != null) return;
            if (!IN_FLIGHT.add(id)) return;
            IMG_POOL.execute(new Runnable() {
                @Override public void run() {
                    try {
                        fetchSync(c, id, url);
                    } finally {
                        IN_FLIGHT.remove(id);
                    }
                }
            });
        }

        static void load(final Context c, final String id, final String url, final ImageView iv, final String tag) {
            if (iv == null || id == null || id.isEmpty()) return;
            iv.setTag(tag);
            Bitmap cached = MEM.get(id);
            if (cached != null && !cached.isRecycled()) {
                iv.setImageBitmap(cached);
                iv.setAlpha(1f);
                return;
            }
            iv.setImageDrawable(null);
            IMG_POOL.execute(new Runnable() {
                @Override public void run() {
                    final Bitmap bm = fetchSync(c, id, url);
                    if (bm == null) return;
                    UI.post(new Runnable() {
                        @Override public void run() {
                            if (tag.equals(iv.getTag())) {
                                iv.setImageBitmap(bm);
                                iv.setAlpha(0f);
                                iv.animate().alpha(1f).setDuration(140).start();
                            }
                        }
                    });
                }
            });
        }

        static Bitmap fetchSync(Context c, String id, String url) {
            Bitmap bm = MEM.get(id);
            if (bm != null && !bm.isRecycled()) return bm;
            File d = dir(c);
            File f = d != null ? new File(d, id.replaceAll("[^A-Za-z0-9_-]", "_") + ".jpg") : null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            if (f != null && f.exists() && f.length() > 500) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    bm = BitmapFactory.decodeStream(fis, null, opts);
                    if (bm != null) {
                        MEM.put(id, bm);
                        return bm;
                    }
                } catch (Throwable ignore) {}
            }
            String[] urls = {
                url,
                "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg",
                "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg"
            };
            for (String u : urls) {
                if (u == null || !u.startsWith("http")) continue;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", STREAM_UA);
                    if (conn.getResponseCode() != 200) continue;
                    byte[] data = readAllBytes(conn.getInputStream());
                    if (data.length < 400) continue;
                    bm = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    if (bm != null) {
                        MEM.put(id, bm);
                        if (f != null) {
                            try (FileOutputStream fos = new FileOutputStream(f)) {
                                fos.write(data);
                            } catch (Throwable ignore) {}
                            trimDiskAsync(d);
                        }
                        return bm;
                    }
                } catch (Throwable ignore) {
                } finally {
                    if (conn != null) try { conn.disconnect(); } catch (Throwable ignore) {}
                }
            }
            return null;
        }

        private static long lastTrimMs = 0L;
        private static void trimDiskAsync(final File d) {
            long now = SystemClock.uptimeMillis();
            if (d == null || now - lastTrimMs < 30000L) return;
            lastTrimMs = now;
            PREWARM_POOL.execute(new Runnable() {
                @Override public void run() {
                    try {
                        File[] files = d.listFiles();
                        if (files == null || files.length <= 240) return;
                        Arrays.sort(files, new Comparator<File>() {
                            @Override public int compare(File a, File b) {
                                return Long.compare(a.lastModified(), b.lastModified());
                            }
                        });
                        int drop = files.length - 180;
                        for (int i = 0; i < drop; i++) {
                            try { files[i].delete(); } catch (Throwable ignore) {}
                        }
                    } catch (Throwable ignore) {}
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // InnerTube Repository & Pre-warm
    // -------------------------------------------------------------------------
    public static void prewarm(final Context c) {
        if (c == null) return;
        appCtx = c.getApplicationContext();
        if (!prewarmStarted.compareAndSet(false, true)) return;
        PREWARM_POOL.execute(new Runnable() {
            @Override public void run() {
                try {
                    loadDiskFeedCache(appCtx);
                    ensureVisitorData(false);
                    FeedResult homeRes = fetchFeedSync(false, "All", null);
                    if (homeRes != null && !homeRes.items.isEmpty()) {
                        FeedCacheEntry entry = getOrCreateCache("home:All");
                        synchronized (entry) {
                            entry.items.clear();
                            entry.items.addAll(homeRes.items);
                            entry.continuation = homeRes.continuation;
                            entry.hasMore = homeRes.continuation != null && !homeRes.continuation.isEmpty();
                            entry.updatedAtMs = SystemClock.uptimeMillis();
                        }
                        saveDiskFeedCache(appCtx, homeRes);
                        int pre = Math.min(9, homeRes.items.size());
                        for (int i = 0; i < pre; i++) {
                            VideoItem it = homeRes.items.get(i);
                            ThumbCache.prefetch(appCtx, it.videoId, it.thumbnailUrl);
                        }
                    }
                    FeedResult musicRes = fetchFeedSync(true, "Top Charts", null);
                    if (musicRes != null && !musicRes.items.isEmpty()) {
                        FeedCacheEntry entry = getOrCreateCache("music:Top Charts");
                        synchronized (entry) {
                            entry.items.clear();
                            entry.items.addAll(musicRes.items);
                            entry.continuation = musicRes.continuation;
                            entry.hasMore = musicRes.continuation != null && !musicRes.continuation.isEmpty();
                            entry.updatedAtMs = SystemClock.uptimeMillis();
                        }
                    }
                    android.util.Log.i(TAG, "Pre-warmed InnerTube Home=" + (homeRes != null ? homeRes.items.size() : 0)
                            + " Music=" + (musicRes != null ? musicRes.items.size() : 0));
                } catch (Throwable t) {
                    android.util.Log.w(TAG, "prewarm err: " + t.getMessage());
                }
            }
        });
    }

    private static FeedCacheEntry getOrCreateCache(String key) {
        FeedCacheEntry e = FEED_CACHE.get(key);
        if (e == null) {
            e = new FeedCacheEntry();
            FeedCacheEntry prev = FEED_CACHE.putIfAbsent(key, e);
            if (prev != null) e = prev;
        }
        return e;
    }

    private static void loadDiskFeedCache(Context c) {
        if (c == null) return;
        File f = new File(c.getCacheDir(), "yt_feed_all.json");
        if (!f.exists() || f.length() < 10) return;
        try (FileInputStream fis = new FileInputStream(f)) {
            String raw = new String(readAllBytes(fis), StandardCharsets.UTF_8);
            JSONObject obj = new JSONObject(raw);
            JSONArray arr = obj.optJSONArray("items");
            if (arr == null || arr.length() == 0) return;
            FeedCacheEntry entry = getOrCreateCache("home:All");
            synchronized (entry) {
                if (!entry.items.isEmpty()) return;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String id = o.optString("id");
                    if (id.isEmpty()) continue;
                    entry.items.add(new VideoItem(
                            id,
                            o.optString("t"),
                            o.optString("th"),
                            o.optString("ch"),
                            o.optString("vw"),
                            o.optString("dur"),
                            o.optBoolean("live", false)
                    ));
                }
                entry.continuation = obj.optString("cont", "");
                if (entry.continuation.isEmpty()) entry.continuation = null;
                entry.hasMore = entry.continuation != null;
                entry.updatedAtMs = 0L;
            }
        } catch (Throwable ignore) {}
    }

    private static void saveDiskFeedCache(Context c, FeedResult res) {
        if (c == null || res == null || res.items.isEmpty()) return;
        try {
            JSONObject obj = new JSONObject();
            JSONArray arr = new JSONArray();
            int cap = Math.min(72, res.items.size());
            for (int i = 0; i < cap; i++) {
                VideoItem it = res.items.get(i);
                JSONObject o = new JSONObject();
                o.put("id", it.videoId);
                o.put("t", it.title);
                o.put("th", it.thumbnailUrl);
                o.put("ch", it.channelTitle);
                o.put("vw", it.viewsText);
                o.put("dur", it.durationText);
                o.put("live", it.isLive);
                arr.put(o);
            }
            obj.put("items", arr);
            if (res.continuation != null) obj.put("cont", res.continuation);
            File f = new File(c.getCacheDir(), "yt_feed_all.json");
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(obj.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignore) {}
    }

    public static void clearCache(Context c) {
        FEED_CACHE.clear();
        ThumbCache.clearAll(c);
        if (c != null) {
            try { new File(c.getCacheDir(), "yt_feed_all.json").delete(); } catch (Throwable ignore) {}
        }
        prewarmStarted.set(false);
        if (c != null) prewarm(c);
    }

    public static String cacheStats() {
        int feedCount = 0;
        for (FeedCacheEntry e : FEED_CACHE.values()) feedCount += e.items.size();
        return feedCount + " cached videos \u2022 " + ThumbCache.memCount() + " thumbs in RAM";
    }

    private static String queryForCategory(boolean music, String cat) {
        String c = cat == null ? "" : cat.toLowerCase(Locale.US);
        if (music) {
            if (c.contains("chart")) return "YouTube Music Top Charts 2026";
            if (c.contains("new")) return "Latest Music Video Releases 2026";
            if (c.contains("bollywood")) return "Top Bollywood Hindi Song Hits";
            if (c.contains("punjabi")) return "Latest Punjabi Hit Songs";
            if (c.contains("pop")) return "Billboard Top Hot 100 Hits";
            if (c.contains("rock")) return "Greatest Rock Music Hits";
            if (c.contains("chill")) return "Lofi Hip Hop Chill Music";
            if (c.contains("workout")) return "Workout Motivation High Energy Music";
            return "Top Global Music Songs 2026";
        }
        if ("trending".equals(c)) return "Trending videos today";
        if ("music".equals(c)) return "Top music songs";
        if ("hindi".equals(c)) return "Latest Hindi songs movies comedy";
        if ("cricket".equals(c)) return "Cricket match highlights";
        if ("movies".equals(c)) return "Official movie trailers full movie";
        if ("gaming".equals(c)) return "Trending gaming";
        if ("news".equals(c)) return "Latest breaking news today";
        if ("live".equals(c)) return "Live TV news music stream";
        return "Popular trending videos";
    }

    private static FeedResult fetchFeedSync(boolean music, String category, String continuation) {
        String cat = category == null ? "" : category;
        if (continuation != null && !continuation.isEmpty()) {
            if (continuation.startsWith("VR_SEED:")) {
                return searchInnerTubeSync(continuation.substring(8), null, false);
            }
            if (continuation.startsWith("WR_CONT:")) {
                String tk = continuation.substring(8);
                FeedResult mr = searchMusicSync(queryForCategory(true, cat), tk.isEmpty() ? null : tk);
                return (mr != null && !mr.items.isEmpty()) ? mr
                        : searchInnerTubeSync(queryForCategory(true, cat), tk.isEmpty() ? null : tk, false);
            }
            if (music) {
                FeedResult mr = searchMusicSync(queryForCategory(true, cat), continuation);
                if (mr != null && !mr.items.isEmpty()) return mr;
            }
            return searchInnerTubeSync(queryForCategory(music, cat), continuation, !music && "live".equalsIgnoreCase(cat));
        }

        if (music) {
            List<VideoItem> merged = new ArrayList<VideoItem>();
            Set<String> seen = new HashSet<String>();
            String nextCont = null;
            if (cat.toLowerCase(Locale.US).contains("chart")) {
                FeedResult home = browseMusicHomeSync();
                if (home != null && !home.items.isEmpty()) {
                    for (VideoItem it : home.items) {
                        if (seen.add(it.videoId)) merged.add(it);
                    }
                    nextCont = home.continuation;
                }
            }
            if (merged.size() < 38) {
                FeedResult ms = searchMusicSync(queryForCategory(true, cat), null);
                if (ms != null && !ms.items.isEmpty()) {
                    for (VideoItem it : ms.items) {
                        if (seen.add(it.videoId)) merged.add(it);
                    }
                    if (ms.continuation != null && !ms.continuation.isEmpty()) {
                        nextCont = "WR_CONT:" + ms.continuation;
                    }
                }
            }
            if (merged.size() < 36 && nextCont != null && nextCont.startsWith("WR_CONT:")) {
                FeedResult ms2 = searchMusicSync(queryForCategory(true, cat), nextCont.substring(8));
                if (ms2 != null && !ms2.items.isEmpty()) {
                    for (VideoItem it : ms2.items) {
                        if (seen.add(it.videoId)) merged.add(it);
                    }
                    nextCont = (ms2.continuation != null && !ms2.continuation.isEmpty()) ? ("WR_CONT:" + ms2.continuation) : null;
                }
            }
            if (!merged.isEmpty()) return new FeedResult(merged, nextCont);
            return searchInnerTubeSync(queryForCategory(true, cat), null, false);
        }

        if ("all".equalsIgnoreCase(cat)) {
            FeedResult home = browseHomeAndroidVrSync("FEwhat_to_watch");
            if (home != null && home.items.size() >= 24) {
                String cont = (home.continuation != null && !home.continuation.isEmpty())
                        ? home.continuation : "VR_SEED:Popular trending videos 2026";
                return new FeedResult(home.items, cont);
            }
        }

        boolean live = "live".equalsIgnoreCase(cat);
        String q = queryForCategory(false, cat);
        FeedResult first = searchInnerTubeSync(q, null, live);
        if (first != null && first.items.size() < 36 && first.continuation != null && !first.continuation.isEmpty()) {
            FeedResult second = searchInnerTubeSync(q, first.continuation, live);
            if (second != null && !second.items.isEmpty()) {
                List<VideoItem> merged = new ArrayList<VideoItem>(first.items.size() + second.items.size());
                Set<String> seen = new HashSet<String>();
                for (VideoItem it : first.items) if (seen.add(it.videoId)) merged.add(it);
                for (VideoItem it : second.items) if (seen.add(it.videoId)) merged.add(it);
                return new FeedResult(merged, second.continuation);
            }
        }
        return first;
    }

    private static JSONObject buildAndroidVrContext() throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", "ANDROID_VR");
        client.put("clientVersion", "1.61.48");
        client.put("osName", "Android");
        client.put("osVersion", "12");
        client.put("hl", "en");
        client.put("gl", "IN");
        if (cachedVisitorData != null && !cachedVisitorData.isEmpty()) {
            client.put("visitorData", cachedVisitorData);
        }
        JSONObject ctx = new JSONObject();
        ctx.put("client", client);
        return ctx;
    }

    private static FeedResult browseHomeAndroidVrSync(String browseId) {
        List<VideoItem> out = new ArrayList<VideoItem>();
        String nextCont = null;
        try {
            JSONObject payload = new JSONObject();
            payload.put("context", buildAndroidVrContext());
            payload.put("browseId", browseId);

            Map<String, String> hdrs = new HashMap<String, String>();
            hdrs.put("User-Agent", VR_UA);
            hdrs.put("Content-Type", "application/json");
            if (cachedVisitorData != null && !cachedVisitorData.isEmpty()) {
                hdrs.put("X-Goog-Visitor-Id", cachedVisitorData);
            }

            String resp = httpPostJson("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false", payload.toString(), hdrs, 14000, 18000);
            if (resp != null && !resp.isEmpty()) {
                Set<String> seen = new HashSet<String>();
                String[] contHolder = new String[1];
                walkSearchJson(new JSONObject(resp), 0, out, seen, contHolder);
                // Home browse returns ~70-84 items in one shot; chain seamless search continuation after end
                nextCont = "VR_SEED:Popular trending videos 2026";
            }
        } catch (Throwable t) {
            android.util.Log.e(TAG, "browseHome err: " + t.getMessage());
        }
        return new FeedResult(out, nextCont);
    }

    private static FeedResult postWebRemixSync(String endpoint, JSONObject extraBody) {
        List<VideoItem> out = new ArrayList<VideoItem>();
        String nextCont = null;
        try {
            JSONObject client = new JSONObject();
            client.put("clientName", "WEB_REMIX");
            client.put("clientVersion", "1.20250101.01.00");
            client.put("hl", "en");
            client.put("gl", "IN");
            JSONObject ctx = new JSONObject();
            ctx.put("client", client);

            JSONObject payload = new JSONObject();
            payload.put("context", ctx);
            if (extraBody != null) {
                Iterator<String> it = extraBody.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    payload.put(k, extraBody.get(k));
                }
            }

            for (int attempt = 0; attempt < 2; attempt++) {
                Map<String, String> hdrs = new HashMap<String, String>();
                hdrs.put("User-Agent", STREAM_UA);
                hdrs.put("Content-Type", "application/json");
                hdrs.put("Origin", "https://music.youtube.com");
                hdrs.put("Referer", "https://music.youtube.com/");
                if (attempt == 0 && ClaudeYtWeb.isSignedIn()) {
                    applyYoutubeAuthHeaders(hdrs, "https://music.youtube.com");
                }
                String resp = httpPostJson("https://music.youtube.com/youtubei/v1/" + endpoint + "?prettyPrint=false",
                        payload.toString(), hdrs, 14000, 18000);
                if (resp != null && !resp.isEmpty()) {
                    Set<String> seen = new HashSet<String>();
                    String[] contHolder = new String[1];
                    walkSearchJson(new JSONObject(resp), 0, out, seen, contHolder);
                    nextCont = contHolder[0];
                    if (!out.isEmpty()) break;
                }
                if (!ClaudeYtWeb.isSignedIn()) break;
            }
        } catch (Throwable t) {
            android.util.Log.e(TAG, "webRemix err: " + t.getMessage());
        }
        return new FeedResult(out, nextCont);
    }

    private static FeedResult browseMusicHomeSync() {
        try {
            JSONObject extra = new JSONObject();
            extra.put("browseId", "FEmusic_home");
            FeedResult first = postWebRemixSync("browse", extra);
            if (first.items.size() < 40 && first.continuation != null && !first.continuation.isEmpty()) {
                JSONObject extra2 = new JSONObject();
                extra2.put("continuation", first.continuation);
                FeedResult p2 = postWebRemixSync("browse", extra2);
                if (!p2.items.isEmpty()) {
                    List<VideoItem> merged = new ArrayList<VideoItem>(first.items.size() + p2.items.size());
                    Set<String> seen = new HashSet<String>();
                    for (VideoItem it : first.items) if (seen.add(it.videoId)) merged.add(it);
                    for (VideoItem it : p2.items) if (seen.add(it.videoId)) merged.add(it);
                    return new FeedResult(merged, p2.continuation);
                }
            }
            return first;
        } catch (Throwable ignore) {}
        return new FeedResult(Collections.<VideoItem>emptyList(), null);
    }

    private static FeedResult searchMusicSync(String query, String continuation) {
        try {
            JSONObject extra = new JSONObject();
            if (continuation != null && !continuation.isEmpty()) {
                extra.put("continuation", continuation);
            } else {
                extra.put("query", query);
                extra.put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV"); // Songs filter
            }
            return postWebRemixSync("search", extra);
        } catch (Throwable ignore) {}
        return new FeedResult(Collections.<VideoItem>emptyList(), null);
    }

    private static FeedResult searchInnerTubeSync(String query, String continuation, boolean preferLive) {
        List<VideoItem> out = new ArrayList<VideoItem>();
        String nextCont = null;
        try {
            JSONObject payload = new JSONObject();
            payload.put("context", buildAndroidVrContext());
            if (continuation != null && !continuation.isEmpty()) {
                payload.put("continuation", continuation);
            } else {
                payload.put("query", query);
                if (preferLive) {
                    payload.put("params", "EgJAAQ%3D%3D");
                }
            }

            Map<String, String> hdrs = new HashMap<String, String>();
            hdrs.put("User-Agent", VR_UA);
            hdrs.put("Content-Type", "application/json");
            if (cachedVisitorData != null && !cachedVisitorData.isEmpty()) {
                hdrs.put("X-Goog-Visitor-Id", cachedVisitorData);
            }

            String resp = httpPostJson("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", payload.toString(), hdrs, 14000, 18000);
            if ((resp == null || resp.isEmpty()) && preferLive && continuation == null) {
                payload.remove("params");
                resp = httpPostJson("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", payload.toString(), hdrs, 14000, 18000);
            }
            if (resp == null || resp.isEmpty()) return new FeedResult(out, null);

            JSONObject root = new JSONObject(resp);
            Set<String> seen = new HashSet<String>();
            String[] contHolder = new String[1];
            walkSearchJson(root, 0, out, seen, contHolder);
            nextCont = contHolder[0];
        } catch (Throwable t) {
            android.util.Log.e(TAG, "search err: " + t.getMessage());
        }
        return new FeedResult(out, nextCont);
    }

    private static void walkSearchJson(Object node, int depth, List<VideoItem> out, Set<String> seen, String[] contHolder) {
        if (node == null || depth > 26) return;
        if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                walkSearchJson(arr.opt(i), depth + 1, out, seen, contHolder);
            }
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject obj = (JSONObject) node;

        if (obj.has("reelShelfRenderer") || obj.has("shortsLockupViewModel") || obj.has("reelItemRenderer")) {
            return;
        }

        if (contHolder[0] == null) {
            if (obj.has("nextContinuationData")) {
                JSONObject ncd = obj.optJSONObject("nextContinuationData");
                if (ncd != null) {
                    String tk = safeOpt(ncd, "continuation");
                    if (!tk.isEmpty()) contHolder[0] = tk;
                }
            } else if (obj.has("continuationItemRenderer")) {
                JSONObject cir = obj.optJSONObject("continuationItemRenderer");
                String tk = extractContinuationToken(cir);
                if (tk != null && !tk.isEmpty()) contHolder[0] = tk;
            }
        }

        JSONObject mri = obj.optJSONObject("musicResponsiveListItemRenderer");
        if (mri != null) {
            VideoItem item = parseMusicListRenderer(mri);
            if (item != null && seen.add(item.videoId)) out.add(item);
            return;
        }

        JSONObject mtr = obj.optJSONObject("musicTwoRowItemRenderer");
        if (mtr != null) {
            VideoItem item = parseMusicTwoRowRenderer(mtr);
            if (item != null && seen.add(item.videoId)) out.add(item);
            return;
        }

        JSONObject vr = obj.optJSONObject("videoRenderer");
        if (vr == null) vr = obj.optJSONObject("compactVideoRenderer");
        if (vr == null) vr = obj.optJSONObject("gridVideoRenderer");
        if (vr == null) vr = obj.optJSONObject("playlistVideoRenderer");
        if (vr != null) {
            VideoItem item = parseRenderer(vr);
            if (item != null && seen.add(item.videoId)) out.add(item);
            return;
        }

        if (obj.has("videoId") && obj.has("title") && (obj.has("thumbnail") || obj.has("lengthText") || obj.has("shortBylineText"))) {
            VideoItem item = parseRenderer(obj);
            if (item != null && seen.add(item.videoId)) out.add(item);
            return;
        }

        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            if ("trackingParams".equals(k) || "responseContext".equals(k)) continue;
            Object child = obj.opt(k);
            if (child instanceof JSONObject || child instanceof JSONArray) {
                walkSearchJson(child, depth + 1, out, seen, contHolder);
            }
        }
    }

    private static String extractContinuationToken(JSONObject cir) {
        if (cir == null) return null;
        JSONObject ep = cir.optJSONObject("continuationEndpoint");
        if (ep != null) {
            JSONObject cc = ep.optJSONObject("continuationCommand");
            if (cc != null) return cc.optString("token", null);
        }
        JSONObject btn = cir.optJSONObject("button");
        if (btn != null) {
            JSONObject br = btn.optJSONObject("buttonRenderer");
            if (br != null && br.optJSONObject("command") != null) {
                JSONObject cc = br.optJSONObject("command").optJSONObject("continuationCommand");
                if (cc != null) return cc.optString("token", null);
            }
        }
        return null;
    }

    private static String extractMusicThumbnail(JSONObject thumbHolder, String videoId) {
        String best = "";
        if (thumbHolder != null) {
            JSONObject mtr = thumbHolder.optJSONObject("musicThumbnailRenderer");
            JSONObject th = mtr != null ? mtr.optJSONObject("thumbnail") : thumbHolder.optJSONObject("thumbnail");
            JSONArray thumbs = th != null ? th.optJSONArray("thumbnails") : null;
            if (thumbs != null) {
                for (int i = thumbs.length() - 1; i >= 0; i--) {
                    JSONObject t = thumbs.optJSONObject(i);
                    if (t == null) continue;
                    String u = safeOpt(t, "url");
                    if (!u.isEmpty()) {
                        if (u.startsWith("//")) u = "https:" + u;
                        best = u.replaceAll("=w\\d+-h\\d+", "=w544-h544");
                        break;
                    }
                }
            }
        }
        return best.isEmpty() ? ("https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg") : best;
    }

    private static VideoItem parseMusicListRenderer(JSONObject r) {
        if (r == null) return null;
        String id = "";
        JSONObject overlay = r.optJSONObject("overlay");
        if (overlay != null) {
            JSONObject mitor = overlay.optJSONObject("musicItemThumbnailOverlayRenderer");
            JSONObject content = mitor != null ? mitor.optJSONObject("content") : null;
            JSONObject mpbr = content != null ? content.optJSONObject("musicPlayButtonRenderer") : null;
            JSONObject pne = mpbr != null ? mpbr.optJSONObject("playNavigationEndpoint") : null;
            JSONObject we = pne != null ? pne.optJSONObject("watchEndpoint") : null;
            if (we != null) id = safeOpt(we, "videoId");
        }
        if (id.isEmpty()) {
            JSONObject pid = r.optJSONObject("playlistItemData");
            if (pid != null) id = safeOpt(pid, "videoId");
        }
        JSONArray flex = r.optJSONArray("flexColumns");
        if (id.isEmpty() && flex != null && flex.length() > 0) {
            JSONObject fc0 = flex.optJSONObject(0);
            JSONObject mrfc = fc0 != null ? fc0.optJSONObject("musicResponsiveListItemFlexColumnRenderer") : null;
            JSONObject tx = mrfc != null ? mrfc.optJSONObject("text") : null;
            JSONArray runs = tx != null ? tx.optJSONArray("runs") : null;
            if (runs != null && runs.length() > 0) {
                JSONObject r0 = runs.optJSONObject(0);
                JSONObject ne = r0 != null ? r0.optJSONObject("navigationEndpoint") : null;
                JSONObject we = ne != null ? ne.optJSONObject("watchEndpoint") : null;
                if (we != null) id = safeOpt(we, "videoId");
            }
        }
        if (id.isEmpty() || !id.matches("[A-Za-z0-9_-]{6,20}")) return null;

        String title = "";
        String sub = "";
        String dur = "";
        if (flex != null) {
            if (flex.length() > 0) {
                JSONObject mrfc = flex.optJSONObject(0) != null ? flex.optJSONObject(0).optJSONObject("musicResponsiveListItemFlexColumnRenderer") : null;
                if (mrfc != null) title = extractText(mrfc.optJSONObject("text"));
            }
            if (flex.length() > 1) {
                JSONObject mrfc = flex.optJSONObject(1) != null ? flex.optJSONObject(1).optJSONObject("musicResponsiveListItemFlexColumnRenderer") : null;
                if (mrfc != null) sub = extractText(mrfc.optJSONObject("text"));
            }
        }
        JSONArray fixed = r.optJSONArray("fixedColumns");
        if (fixed != null && fixed.length() > 0) {
            JSONObject fc = fixed.optJSONObject(0);
            JSONObject mrfc = fc != null ? fc.optJSONObject("musicResponsiveListItemFixedColumnRenderer") : null;
            if (mrfc != null) dur = extractText(mrfc.optJSONObject("text"));
        }
        if (dur.isEmpty() && !sub.isEmpty()) {
            Matcher dm = Pattern.compile("(?:^|\\u2022\\s*)(\\d{1,2}:\\d{2}(?::\\d{2})?)\\s*$").matcher(sub);
            if (dm.find()) {
                dur = dm.group(1);
            }
        }
        if (title.isEmpty()) return null;
        if (sub.isEmpty()) sub = "YouTube Music";
        String thumb = extractMusicThumbnail(r.optJSONObject("thumbnail"), id);
        return new VideoItem(id, title, thumb, sub, "", dur, false);
    }

    private static VideoItem parseMusicTwoRowRenderer(JSONObject r) {
        if (r == null) return null;
        String id = "";
        JSONObject nav = r.optJSONObject("navigationEndpoint");
        if (nav != null && nav.optJSONObject("watchEndpoint") != null) {
            id = safeOpt(nav.optJSONObject("watchEndpoint"), "videoId");
        }
        if (id.isEmpty()) {
            JSONObject overlay = r.optJSONObject("thumbnailOverlay");
            JSONObject mitor = overlay != null ? overlay.optJSONObject("musicItemThumbnailOverlayRenderer") : null;
            JSONObject content = mitor != null ? mitor.optJSONObject("content") : null;
            JSONObject mpbr = content != null ? content.optJSONObject("musicPlayButtonRenderer") : null;
            JSONObject pne = mpbr != null ? mpbr.optJSONObject("playNavigationEndpoint") : null;
            JSONObject we = pne != null ? pne.optJSONObject("watchEndpoint") : null;
            if (we != null) id = safeOpt(we, "videoId");
        }
        if (id.isEmpty() || !id.matches("[A-Za-z0-9_-]{6,20}")) return null;

        String title = extractText(r.optJSONObject("title"));
        if (title.isEmpty()) return null;
        String sub = extractText(r.optJSONObject("subtitle"));
        if (sub.isEmpty()) sub = "YouTube Music";
        String thumb = extractMusicThumbnail(r.optJSONObject("thumbnailRenderer"), id);
        return new VideoItem(id, title, thumb, sub, "", "", false);
    }

    private static VideoItem parseRenderer(JSONObject r) {
        if (r == null) return null;
        String id = r.optString("videoId", "");
        if (id.isEmpty() || !id.matches("[A-Za-z0-9_-]{6,20}")) return null;

        JSONObject nav = r.optJSONObject("navigationEndpoint");
        if (nav != null && nav.has("reelWatchEndpoint")) return null;

        String title = extractText(r.optJSONObject("title"));
        if (title.isEmpty()) title = extractText(r.optJSONObject("headline"));
        if (title.isEmpty()) return null;

        String ch = extractText(r.optJSONObject("shortBylineText"));
        if (ch.isEmpty()) ch = extractText(r.optJSONObject("ownerText"));
        if (ch.isEmpty()) ch = extractText(r.optJSONObject("longBylineText"));
        if (ch.isEmpty()) ch = "YouTube";

        String views = extractText(r.optJSONObject("shortViewCountText"));
        if (views.isEmpty()) views = extractText(r.optJSONObject("viewCountText"));

        String dur = extractText(r.optJSONObject("lengthText"));
        boolean isLive = false;
        if (dur.isEmpty()) {
            JSONArray badges = r.optJSONArray("badges");
            if (badges != null) {
                for (int i = 0; i < badges.length(); i++) {
                    JSONObject b = badges.optJSONObject(i);
                    String bs = b == null ? "" : b.toString();
                    if (bs.contains("LIVE") || bs.contains("BADGE_STYLE_TYPE_LIVE_NOW")) {
                        isLive = true;
                        dur = "LIVE";
                        break;
                    }
                }
            }
        }
        // Skip likely Shorts when #shorts and missing/short duration? Keep #shorts out of normal feed cleanly
        String tl = title.toLowerCase(Locale.US);
        if (tl.contains("#shorts") && dur.isEmpty()) return null;

        String thumbUrl = "";
        JSONArray thumbs = r.optJSONObject("thumbnail") != null ? r.optJSONObject("thumbnail").optJSONArray("thumbnails") : null;
        if (thumbs != null && thumbs.length() > 0) {
            // Pick crisp ~360-720px thumbnail if available
            for (int i = thumbs.length() - 1; i >= 0; i--) {
                JSONObject th = thumbs.optJSONObject(i);
                if (th == null) continue;
                String u = th.optString("url", "");
                int w = th.optInt("width", 0);
                if (!u.isEmpty()) {
                    if (u.startsWith("//")) u = "https:" + u;
                    thumbUrl = u;
                    if (w >= 320 && w <= 720) break;
                }
            }
        }
        return new VideoItem(id, title, thumbUrl, ch, views, dur, isLive);
    }

    private static void ensureVisitorData(boolean forceRefresh) {
        long now = SystemClock.uptimeMillis();
        if (!forceRefresh && visitorFetchedMs > 0 && (now - visitorFetchedMs) < 900_000L) return;
        try {
            Map<String, String> hdrs = new HashMap<String, String>();
            hdrs.put("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
            hdrs.put("Accept-Language", "en-US,en;q=0.9");
            String html = httpGet("https://www.youtube.com/watch?v=dQw4w9WgXcQ", hdrs, 6000, 8000);
            if (html != null && html.length() > 1000) {
                Matcher vm = Pattern.compile("\"visitorData\"\\s*:\\s*\"([^\"]+)\"").matcher(html);
                if (vm.find()) {
                    String found = vm.group(1);
                    if (found != null && found.length() > 40) cachedVisitorData = found;
                }
                Matcher sm = Pattern.compile("\"signatureTimestamp\"\\s*:\\s*(\\d+)").matcher(html);
                if (sm.find()) {
                    try { cachedSts = Integer.parseInt(sm.group(1)); } catch (Throwable ignore) {}
                }
                visitorFetchedMs = now;
            }
        } catch (Throwable ignore) {}
    }

    private static StreamInfo resolveStreamInfo(String videoId) {
        return resolveStreamInfo(videoId, null);
    }

    private static StreamInfo resolveStreamInfo(String videoId, Set<String> skipClients) {
        if (videoId == null || videoId.isEmpty()) return null;
        try {
            ensureVisitorData(false);
            String visitor = cachedVisitorData;
            int sts = cachedSts;

            JSONObject root = null;
            String clientUsed = "";
            String status = "NONE";

            // 1. ANDROID 20.10.38 (fast, returns HTTP 206 muxed formats + adaptive MP4/AAC for music & video)
            if (skipClients == null || !skipClients.contains("ANDROID")) {
                root = queryPlayerAndroid(videoId, visitor);
                clientUsed = "ANDROID";
                status = playabilityStatus(root);
            }

            // 2. Fallback: IOS 20.10.4
            if ((!"OK".equals(status) || !hasPlayableUrl(root)) && (skipClients == null || !skipClients.contains("IOS"))) {
                root = queryPlayerIos(videoId, cachedVisitorData);
                clientUsed = "IOS";
                status = playabilityStatus(root);
            }

            // 3. Fallback: ANDROID_VR
            if ((!"OK".equals(status) || !hasPlayableUrl(root)) && (skipClients == null || !skipClients.contains("ANDROID_VR"))) {
                root = queryPlayerAndroidVr(videoId);
                clientUsed = "ANDROID_VR";
                status = playabilityStatus(root);
            }

            // 4. Fallback: VISIONOS (with fresh visitorData retry)
            if ((!"OK".equals(status) || !hasPlayableUrl(root)) && (skipClients == null || !skipClients.contains("VISIONOS"))) {
                root = queryPlayerVisionOs(videoId, visitor, sts);
                clientUsed = "VISIONOS";
                status = playabilityStatus(root);
                if (!"OK".equals(status) || !hasPlayableUrl(root)) {
                    String oldVis = visitor;
                    ensureVisitorData(true);
                    if (!cachedVisitorData.equals(oldVis)) {
                        root = queryPlayerVisionOs(videoId, cachedVisitorData, cachedSts);
                        status = playabilityStatus(root);
                    }
                }
            }

            if (!"OK".equals(status) || root == null) {
                android.util.Log.w(TAG, "Stream resolution failed for " + videoId + " status=" + status);
                return null;
            }

            JSONObject details = root.optJSONObject("videoDetails");
            String title = details != null ? details.optString("title", "YouTube Video") : "YouTube Video";
            String author = details != null ? details.optString("author", "YouTube") : "YouTube";
            long durationSec = 0;
            try { durationSec = Long.parseLong(details != null ? details.optString("lengthSeconds", "0") : "0"); } catch (Throwable ignore) {}
            boolean isLive = details != null && details.optBoolean("isLiveContent", false);

            JSONObject sd = root.optJSONObject("streamingData");
            if (sd == null) return null;

            String hlsUrl = safeOpt(sd, "hlsManifestUrl");
            if (hlsUrl.isEmpty()) hlsUrl = null;

            String combinedUrl = null;
            int maxComb = -1;
            JSONArray formats = sd.optJSONArray("formats");
            if (formats != null) {
                for (int i = 0; i < formats.length(); i++) {
                    JSONObject f = formats.optJSONObject(i);
                    if (f == null) continue;
                    String u = safeOpt(f, "url");
                    int br = f.optInt("bitrate", 0);
                    if (!u.isEmpty() && br >= maxComb) {
                        maxComb = br;
                        combinedUrl = u;
                    }
                }
            }

            String bestVideo = null;
            int bestVideoScore = Integer.MIN_VALUE;
            String bestAudio = null;
            int bestAudioBr = -1;
            List<QualityOption> quals = new ArrayList<QualityOption>();
            Set<Integer> seenHeights = new HashSet<Integer>();

            JSONArray adaptive = sd.optJSONArray("adaptiveFormats");
            if (adaptive != null) {
                for (int i = 0; i < adaptive.length(); i++) {
                    JSONObject f = adaptive.optJSONObject(i);
                    if (f == null) continue;
                    String u = safeOpt(f, "url");
                    if (u.isEmpty()) continue;
                    String mime = safeOpt(f, "mimeType").toLowerCase(Locale.US);
                    int br = f.optInt("bitrate", 0);
                    int h = f.optInt("height", 0);
                    String qLabel = safeOpt(f, "qualityLabel");
                    if (qLabel.isEmpty() && h > 0) qLabel = h + "p";

                    if (mime.startsWith("video/")) {
                        boolean isMp4 = mime.contains("video/mp4");
                        boolean isAvc = mime.contains("avc1");
                        boolean isAv1 = mime.contains("av01");
                        // Prefer H.264 MP4 up to 1080p for instant hardware decode; avoid SW AV1 lag by default
                        int score = br;
                        if (isMp4) score += 50_000_000;
                        if (isAvc) score += 30_000_000;
                        if (isAv1) score -= 45_000_000;
                        if (h > 0 && h <= 1080) score += 10_000_000;
                        if (score > bestVideoScore) {
                            bestVideoScore = score;
                            bestVideo = u;
                        }
                        if (h > 0 && !qLabel.isEmpty() && (isAvc || isMp4 || !seenHeights.contains(h))) {
                            seenHeights.add(h);
                            quals.add(new QualityOption(qLabel, u, h, br));
                        }
                    } else if (mime.startsWith("audio/")) {
                        int bonus = mime.startsWith("audio/mp4") ? 1_000_000 : 0;
                        if (br + bonus > bestAudioBr) {
                            bestAudioBr = br + bonus;
                            bestAudio = u;
                        }
                    }
                }
            }

            Collections.sort(quals, new Comparator<QualityOption>() {
                @Override public int compare(QualityOption a, QualityOption b) {
                    return Integer.compare(b.height, a.height);
                }
            });

            return new StreamInfo(videoId, title, author, hlsUrl, combinedUrl, bestVideo, bestAudio, durationSec, isLive, quals, clientUsed);
        } catch (Throwable t) {
            android.util.Log.e(TAG, "resolveStreamInfo error: " + t.getMessage());
            return null;
        }
    }

    private static String playabilityStatus(JSONObject root) {
        if (root == null) return "NULL";
        JSONObject ps = root.optJSONObject("playabilityStatus");
        return ps == null ? "NONE" : ps.optString("status", "NONE");
    }

    private static boolean hasPlayableUrl(JSONObject root) {
        if (root == null) return false;
        JSONObject sd = root.optJSONObject("streamingData");
        if (sd == null) return false;
        if (!sd.optString("hlsManifestUrl", "").isEmpty()) return true;
        JSONArray fmts = sd.optJSONArray("formats");
        if (fmts != null) {
            for (int i = 0; i < fmts.length(); i++) {
                JSONObject f = fmts.optJSONObject(i);
                if (f != null && !f.optString("url", "").isEmpty()) return true;
            }
        }
        JSONArray ad = sd.optJSONArray("adaptiveFormats");
        if (ad != null) {
            for (int i = 0; i < ad.length(); i++) {
                JSONObject f = ad.optJSONObject(i);
                if (f != null && !f.optString("url", "").isEmpty()) return true;
            }
        }
        return false;
    }

    private static JSONObject queryPlayerVisionOs(String videoId, String visitorData, int sts) throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", "VISIONOS");
        client.put("clientVersion", "1.02");
        client.put("deviceMake", "Apple");
        client.put("deviceModel", "RealityDevice17,1");
        client.put("userAgent", VISION_UA);
        client.put("osName", "visionOS");
        client.put("osVersion", "26.5.23O471");
        client.put("visitorData", visitorData);
        client.put("hl", "en");
        client.put("gl", "US");

        JSONObject cpc = new JSONObject();
        cpc.put("html5Preference", "HTML5_PREF_WANTS");
        cpc.put("signatureTimestamp", sts);
        JSONObject pbCtx = new JSONObject();
        pbCtx.put("contentPlaybackContext", cpc);

        JSONObject ctx = new JSONObject();
        ctx.put("client", client);

        JSONObject payload = new JSONObject();
        payload.put("context", ctx);
        payload.put("videoId", videoId);
        payload.put("playbackContext", pbCtx);
        payload.put("contentCheckOk", true);
        payload.put("racyCheckOk", true);

        Map<String, String> hdrs = new HashMap<String, String>();
        hdrs.put("User-Agent", VISION_UA);
        hdrs.put("Content-Type", "application/json");
        hdrs.put("X-YouTube-Client-Name", "101");
        hdrs.put("X-YouTube-Client-Version", "1.02");
        hdrs.put("Origin", "https://www.youtube.com");
        hdrs.put("X-Goog-Visitor-Id", visitorData);

        String resp = httpPostJson("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", payload.toString(), hdrs, 8000, 12000);
        return (resp != null && !resp.isEmpty()) ? new JSONObject(resp) : null;
    }

    private static JSONObject queryPlayerAndroidVr(String videoId) throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", "ANDROID_VR");
        client.put("clientVersion", "1.61.48");
        client.put("osName", "Android");
        client.put("osVersion", "12");

        JSONObject ctx = new JSONObject();
        ctx.put("client", client);

        JSONObject payload = new JSONObject();
        payload.put("context", ctx);
        payload.put("videoId", videoId);
        payload.put("contentCheckOk", true);
        payload.put("racyCheckOk", true);

        Map<String, String> hdrs = new HashMap<String, String>();
        hdrs.put("User-Agent", VR_UA);
        hdrs.put("Content-Type", "application/json");

        String resp = httpPostJson("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", payload.toString(), hdrs, 8000, 12000);
        return (resp != null && !resp.isEmpty()) ? new JSONObject(resp) : null;
    }

    private static JSONObject queryPlayerAndroid(String videoId, String visitorData) throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", "ANDROID");
        client.put("clientVersion", "20.10.38");
        client.put("osName", "Android");
        client.put("osVersion", "14");
        client.put("androidSdkVersion", 34);
        client.put("hl", "en");
        client.put("gl", "IN");
        if (visitorData != null && !visitorData.isEmpty()) client.put("visitorData", visitorData);

        JSONObject ctx = new JSONObject();
        ctx.put("client", client);

        JSONObject payload = new JSONObject();
        payload.put("context", ctx);
        payload.put("videoId", videoId);
        payload.put("contentCheckOk", true);
        payload.put("racyCheckOk", true);

        Map<String, String> hdrs = new HashMap<String, String>();
        hdrs.put("User-Agent", ANDROID_UA);
        hdrs.put("Content-Type", "application/json");
        hdrs.put("X-YouTube-Client-Name", "3");
        hdrs.put("X-YouTube-Client-Version", "20.10.38");
        if (visitorData != null && !visitorData.isEmpty()) hdrs.put("X-Goog-Visitor-Id", visitorData);

        String resp = httpPostJson("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", payload.toString(), hdrs, 8000, 12000);
        return (resp != null && !resp.isEmpty()) ? new JSONObject(resp) : null;
    }

    private static JSONObject queryPlayerIos(String videoId, String visitorData) throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", "IOS");
        client.put("clientVersion", "20.10.4");
        client.put("deviceMake", "Apple");
        client.put("deviceModel", "iPhone16,2");
        client.put("osName", "iPhone");
        client.put("osVersion", "18.3.2.22D82");
        client.put("hl", "en");
        client.put("gl", "IN");
        if (visitorData != null && !visitorData.isEmpty()) client.put("visitorData", visitorData);

        JSONObject ctx = new JSONObject();
        ctx.put("client", client);

        JSONObject payload = new JSONObject();
        payload.put("context", ctx);
        payload.put("videoId", videoId);
        payload.put("contentCheckOk", true);
        payload.put("racyCheckOk", true);

        Map<String, String> hdrs = new HashMap<String, String>();
        hdrs.put("User-Agent", IOS_UA);
        hdrs.put("Content-Type", "application/json");
        hdrs.put("X-YouTube-Client-Name", "5");
        hdrs.put("X-YouTube-Client-Version", "20.10.4");
        if (visitorData != null && !visitorData.isEmpty()) hdrs.put("X-Goog-Visitor-Id", visitorData);

        String resp = httpPostJson("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", payload.toString(), hdrs, 8000, 12000);
        return (resp != null && !resp.isEmpty()) ? new JSONObject(resp) : null;
    }

    private static List<VideoItem> fetchRelatedSync(String videoId) {
        List<VideoItem> out = new ArrayList<VideoItem>();
        try {
            JSONObject client = new JSONObject();
            client.put("clientName", "ANDROID_VR");
            client.put("clientVersion", "1.61.48");
            client.put("osName", "Android");
            client.put("osVersion", "12");
            JSONObject ctx = new JSONObject();
            ctx.put("client", client);
            JSONObject payload = new JSONObject();
            payload.put("context", ctx);
            payload.put("videoId", videoId);

            Map<String, String> hdrs = new HashMap<String, String>();
            hdrs.put("User-Agent", VR_UA);
            hdrs.put("Content-Type", "application/json");

            String resp = httpPostJson("https://www.youtube.com/youtubei/v1/next?prettyPrint=false", payload.toString(), hdrs, 8000, 12000);
            if (resp != null && !resp.isEmpty()) {
                Set<String> seen = new HashSet<String>();
                seen.add(videoId);
                walkSearchJson(new JSONObject(resp), 0, out, seen, new String[1]);
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static String safeOpt(JSONObject o, String key) {
        if (o == null || o.isNull(key)) return "";
        String v = o.optString(key, "");
        return "null".equals(v) ? "" : v;
    }

    private static String extractText(JSONObject o) {
        if (o == null) return "";
        String s = o.optString("simpleText", "");
        if (!s.isEmpty()) return s;
        String c = o.optString("content", "");
        if (!c.isEmpty()) return c;
        JSONArray runs = o.optJSONArray("runs");
        if (runs != null && runs.length() > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < runs.length(); i++) {
                JSONObject ro = runs.optJSONObject(i);
                if (ro != null) sb.append(ro.optString("text", ""));
            }
            return sb.toString();
        }
        return "";
    }

    private static String httpGet(String urlStr, Map<String, String> headers, int connMs, int readMs) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(connMs);
            conn.setReadTimeout(readMs);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            if (conn.getResponseCode() >= 400) return null;
            return new String(readAllBytes(conn.getInputStream()), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignore) {}
        }
    }

    private static String httpPostJson(String urlStr, String body, Map<String, String> headers, int connMs, int readMs) {
        HttpURLConnection conn = null;
        try {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(connMs);
            conn.setReadTimeout(readMs);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            if (code >= 400) return null;
            return new String(readAllBytes(conn.getInputStream()), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignore) {}
        }
    }

    private static byte[] readAllBytes(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    // -------------------------------------------------------------------------
    // Virtualized 3-Column GridView with ViewHolder Recycling & OverScroller
    // -------------------------------------------------------------------------
    interface OnVideoClick {
        void onClick(VideoItem item, int position);
    }

    private static final class VideoHolder {
        final LinearLayout root;
        final FrameLayout thumbBox;
        final ImageView imgThumb;
        final TextView txtDuration;
        final TextView txtPlayingBadge;
        final TextView txtTitle;
        final TextView txtMeta;
        String boundVideoId;
        int position = -1;

        VideoHolder(Context c, final float dp) {
            root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setClickable(true);
            root.setFocusable(true);

            root.setBackground(makeJewelGlassDrawable(14f * dp, 0xd8141c2c, 0xee090d16, 0x551e293b, 1f * dp));
            root.setClipToOutline(true);
            root.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 14f * dp);
                }
            });

            thumbBox = new FrameLayout(c);
            thumbBox.setBackgroundColor(0xff141926);

            imgThumb = new ImageView(c);
            imgThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbBox.addView(imgThumb, new FrameLayout.LayoutParams(-1, -1));

            txtDuration = new TextView(c);
            txtDuration.setTextColor(Color.WHITE);
            txtDuration.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            txtDuration.setTypeface(Typeface.DEFAULT_BOLD);
            txtDuration.setPadding(Math.round(7 * dp), Math.round(2 * dp), Math.round(7 * dp), Math.round(2 * dp));
            GradientDrawable durBg = new GradientDrawable();
            durBg.setColor(0xd8000000);
            durBg.setCornerRadius(6f * dp);
            txtDuration.setBackground(durBg);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
            dlp.rightMargin = Math.round(8 * dp);
            dlp.bottomMargin = Math.round(8 * dp);
            thumbBox.addView(txtDuration, dlp);

            txtPlayingBadge = new TextView(c);
            txtPlayingBadge.setTextColor(Color.WHITE);
            txtPlayingBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            txtPlayingBadge.setTypeface(Typeface.DEFAULT_BOLD);
            txtPlayingBadge.setPadding(Math.round(8 * dp), Math.round(3 * dp), Math.round(8 * dp), Math.round(3 * dp));
            GradientDrawable pbBg = new GradientDrawable();
            pbBg.setColor(0xeeef4444);
            pbBg.setCornerRadius(8f * dp);
            txtPlayingBadge.setBackground(pbBg);
            txtPlayingBadge.setVisibility(View.GONE);
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
            plp.leftMargin = Math.round(8 * dp);
            plp.topMargin = Math.round(8 * dp);
            thumbBox.addView(txtPlayingBadge, plp);

            root.addView(thumbBox, new LinearLayout.LayoutParams(-1, Math.round(160 * dp)));

            LinearLayout info = new LinearLayout(c);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(Math.round(11 * dp), Math.round(9 * dp), Math.round(11 * dp), Math.round(10 * dp));

            txtTitle = new TextView(c);
            txtTitle.setTextColor(0xfff8fafc);
            txtTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
            txtTitle.setMaxLines(2);
            txtTitle.setEllipsize(TextUtils.TruncateAt.END);
            txtTitle.setLineSpacing(2f * dp, 1f);
            info.addView(txtTitle, new LinearLayout.LayoutParams(-1, -2));

            txtMeta = new TextView(c);
            txtMeta.setTextColor(0xff94a3b8);
            txtMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            txtMeta.setSingleLine(true);
            txtMeta.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
            mlp.topMargin = Math.round(4 * dp);
            info.addView(txtMeta, mlp);

            root.addView(info, new LinearLayout.LayoutParams(-1, -1));

            root.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    v.animate().scaleX(hasFocus ? 1.03f : 1f).scaleY(hasFocus ? 1.03f : 1f).setDuration(110).start();
                    if (Build.VERSION.SDK_INT >= 23) {
                        if (hasFocus) {
                            GradientDrawable fg = new GradientDrawable();
                            fg.setCornerRadius(14f * dp);
                            fg.setStroke(Math.max(2, Math.round(2.5f * dp)), 0xff38bdf8);
                            v.setForeground(fg);
                        } else {
                            v.setForeground(null);
                        }
                    }
                }
            });
        }
    }

    private static final class NativeVideoGrid extends ViewGroup {
        private final List<VideoItem> items = new ArrayList<VideoItem>();
        private final SparseArray<VideoHolder> attached = new SparseArray<VideoHolder>();
        private final ArrayDeque<VideoHolder> pool = new ArrayDeque<VideoHolder>();
        private final OverScroller scroller;
        private VelocityTracker vt;
        private final int touchSlop;
        private final int minFlingVel;
        private final int maxFlingVel;
        private final float dp;

        private int spanCount = 4;
        private int colWidth = 240;
        private int thumbHeight = 135;
        private int infoHeight = 60;
        private int cardHeight = 195;
        private int gapX, gapY, padH, padTop, padBottom;
        private int scrollY = 0;
        private int contentHeight = 0;
        private boolean isDragging = false;
        private boolean abortTapOnUp = false;
        private float downX, downY, lastY;
        private int focusedPos = -1;

        private boolean hasMore = false;
        private boolean loadingMore = false;
        private OnVideoClick onVideoClick;
        private Runnable onLoadMore;
        private Runnable onScrollActivity;
        private String activePlayingId;
        private boolean activePlayingNow;

        NativeVideoGrid(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            scroller = new OverScroller(c);
            ViewConfiguration vc = ViewConfiguration.get(c);
            touchSlop = vc.getScaledTouchSlop();
            minFlingVel = vc.getScaledMinimumFlingVelocity();
            maxFlingVel = vc.getScaledMaximumFlingVelocity();
            gapX = Math.round(10 * dp);
            gapY = Math.round(10 * dp);
            padH = Math.round(12 * dp);
            padTop = Math.round(8 * dp);
            padBottom = Math.round(60 * dp);
            infoHeight = Math.round(60 * dp);
            setClipToPadding(false);
            setMotionEventSplittingEnabled(false);
        }

        void setCallbacks(OnVideoClick clickCb, Runnable loadMoreCb, Runnable scrollCb) {
            this.onVideoClick = clickCb;
            this.onLoadMore = loadMoreCb;
            this.onScrollActivity = scrollCb;
        }

        void setBottomInset(int px) {
            if (padBottom != px) {
                padBottom = px;
                recomputeMetrics();
                scrollY = clampScroll(scrollY);
                layoutVisibleChildren();
            }
        }

        void setItems(List<VideoItem> list, boolean hasMore, boolean scrollToTop) {
            items.clear();
            if (list != null) items.addAll(list);
            this.hasMore = hasMore;
            this.loadingMore = false;
            if (scrollToTop) {
                scroller.abortAnimation();
                scrollY = 0;
                focusedPos = -1;
            }
            recycleAll();
            recomputeMetrics();
            scrollY = clampScroll(scrollY);
            layoutVisibleChildren();
            invalidate();
        }

        void appendItems(List<VideoItem> more, boolean hasMore) {
            if (more != null && !more.isEmpty()) {
                Set<String> existing = new HashSet<String>(items.size() + more.size());
                for (VideoItem it : items) existing.add(it.videoId);
                for (VideoItem it : more) {
                    if (existing.add(it.videoId)) items.add(it);
                }
            }
            this.hasMore = hasMore;
            this.loadingMore = false;
            recomputeMetrics();
            layoutVisibleChildren();
        }

        void setLoadingMore(boolean loading) {
            this.loadingMore = loading;
        }

        void setActivePlaying(String videoId, boolean isPlaying) {
            this.activePlayingId = videoId;
            this.activePlayingNow = isPlaying;
            for (int i = 0; i < attached.size(); i++) {
                VideoHolder h = attached.valueAt(i);
                updatePlayingBadge(h);
            }
        }

        private void updatePlayingBadge(VideoHolder h) {
            if (h == null || h.boundVideoId == null) return;
            if (h.boundVideoId.equals(activePlayingId)) {
                h.txtPlayingBadge.setText(activePlayingNow ? "\u25B6 PLAYING" : "\u275A\u275A PAUSED");
                h.txtPlayingBadge.setVisibility(View.VISIBLE);
            } else {
                h.txtPlayingBadge.setVisibility(View.GONE);
            }
        }

        void scrollToTop() {
            scroller.abortAnimation();
            scrollY = 0;
            layoutVisibleChildren();
        }

        int getItemCount() {
            return items.size();
        }

        boolean handleDpadKey(KeyEvent e) {
            if (e.getAction() != KeyEvent.ACTION_DOWN || items.isEmpty()) return false;
            int k = e.getKeyCode();
            if (k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN
                    && k != KeyEvent.KEYCODE_DPAD_LEFT && k != KeyEvent.KEYCODE_DPAD_RIGHT
                    && k != KeyEvent.KEYCODE_DPAD_CENTER && k != KeyEvent.KEYCODE_ENTER
                    && k != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return false;
            }
            if (focusedPos < 0 || focusedPos >= items.size()) {
                focusedPos = Math.max(0, Math.min(items.size() - 1, Math.max(0, (scrollY - padTop) / Math.max(1, cardHeight + gapY)) * spanCount));
                ensureFocusVisible(focusedPos);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (onVideoClick != null && focusedPos >= 0 && focusedPos < items.size()) {
                    onVideoClick.onClick(items.get(focusedPos), focusedPos);
                }
                return true;
            }
            int next = focusedPos;
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (focusedPos % spanCount == 0) return false;
                next = focusedPos - 1;
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (focusedPos % spanCount == spanCount - 1 || focusedPos + 1 >= items.size()) return false;
                next = focusedPos + 1;
            } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
                if (focusedPos - spanCount < 0) {
                    focusedPos = -1;
                    return false;
                }
                next = focusedPos - spanCount;
            } else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (focusedPos + spanCount >= items.size()) {
                    focusedPos = -1;
                    return false;
                }
                next = focusedPos + spanCount;
            }
            if (next != focusedPos) {
                focusedPos = next;
                ensureFocusVisible(focusedPos);
                return true;
            }
            return false;
        }

        private void ensureFocusVisible(int pos) {
            int row = pos / Math.max(1, spanCount);
            int step = cardHeight + gapY;
            int top = padTop + row * step;
            int bot = top + cardHeight;
            int vh = getHeight();
            if (vh > 0) {
                int target = scrollY;
                if (top - padTop < scrollY) target = Math.max(0, top - padTop);
                else if (bot + padBottom > scrollY + vh) target = Math.min(maxScrollY(), bot + padBottom - vh);
                if (target != scrollY) {
                    scroller.startScroll(0, scrollY, 0, target - scrollY, 220);
                    postInvalidateOnAnimation();
                }
            }
            layoutVisibleChildren();
            VideoHolder h = attached.get(pos);
            if (h != null) h.root.requestFocus();
            checkPagination();
        }

        private void recomputeMetrics() {
            int w = getWidth();
            if (w <= 0) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                w = dm.widthPixels;
            }
            int h = getHeight();
            if (h <= 0) h = getResources().getDisplayMetrics().heightPixels;
            float wDp = w / dp;
            spanCount = (w >= h || wDp >= 500f) ? 8 : 6;
            int availW = Math.max(200, w - padH * 2 - gapX * (spanCount - 1));
            colWidth = Math.min(availW / spanCount, (int)Math.round(120 * dp));
            thumbHeight = Math.round(colWidth * 9f / 16f);
            cardHeight = thumbHeight + infoHeight;
            int rows = (items.size() + spanCount - 1) / spanCount;
            if (rows == 0) {
                contentHeight = 0;
            } else {
                contentHeight = padTop + rows * cardHeight + Math.max(0, rows - 1) * gapY + padBottom;
            }
        }

        private int maxScrollY() {
            return Math.max(0, contentHeight - getHeight());
        }

        private int clampScroll(int y) {
            return Math.max(0, Math.min(maxScrollY(), y));
        }

        private void recycleAll() {
            for (int i = 0; i < attached.size(); i++) {
                VideoHolder h = attached.valueAt(i);
                removeViewInLayout(h.root);
                h.boundVideoId = null;
                h.imgThumb.setTag(null);
                h.imgThumb.setImageDrawable(null);
                pool.push(h);
            }
            attached.clear();
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw) {
                recycleAll();
                recomputeMetrics();
                scrollY = clampScroll(scrollY);
                layoutVisibleChildren();
            } else if (h != oldh) {
                scrollY = clampScroll(scrollY);
                layoutVisibleChildren();
            }
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            setMeasuredDimension(w, h);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            recomputeMetrics();
            layoutVisibleChildren();
        }

        private void layoutVisibleChildren() {
            int vw = getWidth(), vh = getHeight();
            if (vw <= 0 || vh <= 0 || items.isEmpty()) {
                if (attached.size() > 0) recycleAll();
                return;
            }
            int step = Math.max(1, cardHeight + gapY);
            int rowCount = (items.size() + spanCount - 1) / spanCount;
            int firstRow = Math.max(0, (scrollY - padTop) / step - 1);
            int lastRow = Math.min(rowCount - 1, (scrollY + vh - padTop) / step + 1);
            int firstPos = firstRow * spanCount;
            int lastPos = Math.min(items.size() - 1, (lastRow + 1) * spanCount - 1);

            for (int i = attached.size() - 1; i >= 0; i--) {
                int pos = attached.keyAt(i);
                if (pos < firstPos || pos > lastPos) {
                    VideoHolder h = attached.valueAt(i);
                    attached.removeAt(i);
                    removeViewInLayout(h.root);
                    h.boundVideoId = null;
                    h.imgThumb.setTag(null);
                    h.imgThumb.setImageDrawable(null);
                    pool.push(h);
                }
            }

            for (int pos = firstPos; pos <= lastPos; pos++) {
                int row = pos / spanCount;
                int col = pos % spanCount;
                int left = padH + col * (colWidth + gapX);
                int top = padTop + row * step - scrollY;
                VideoHolder h = attached.get(pos);
                if (h == null) {
                    h = pool.isEmpty() ? new VideoHolder(getContext(), dp) : pool.pop();
                    bindHolder(h, pos, items.get(pos));
                    attached.put(pos, h);
                    LayoutParams lp = h.root.getLayoutParams();
                    if (lp == null) lp = new LayoutParams(colWidth, cardHeight);
                    addViewInLayout(h.root, -1, lp, true);
                    LinearLayout.LayoutParams tlp = (LinearLayout.LayoutParams) h.thumbBox.getLayoutParams();
                    if (tlp.height != thumbHeight) {
                        tlp.height = thumbHeight;
                        h.thumbBox.setLayoutParams(tlp);
                    }
                    h.root.measure(MeasureSpec.makeMeasureSpec(colWidth, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(cardHeight, MeasureSpec.EXACTLY));
                    h.root.layout(left, top, left + colWidth, top + cardHeight);
                } else {
                    if (h.root.getWidth() != colWidth || h.root.getHeight() != cardHeight) {
                        LinearLayout.LayoutParams tlp = (LinearLayout.LayoutParams) h.thumbBox.getLayoutParams();
                        if (tlp.height != thumbHeight) {
                            tlp.height = thumbHeight;
                            h.thumbBox.setLayoutParams(tlp);
                        }
                        h.root.measure(MeasureSpec.makeMeasureSpec(colWidth, MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(cardHeight, MeasureSpec.EXACTLY));
                        h.root.layout(left, top, left + colWidth, top + cardHeight);
                    } else if (h.root.getTop() != top || h.root.getLeft() != left) {
                        h.root.offsetLeftAndRight(left - h.root.getLeft());
                        h.root.offsetTopAndBottom(top - h.root.getTop());
                    }
                }
            }
            invalidate();
        }

        private void bindHolder(final VideoHolder h, final int pos, final VideoItem item) {
            h.position = pos;
            h.boundVideoId = item.videoId;
            h.txtTitle.setText(item.title);
            String meta = item.channelTitle;
            if (!item.viewsText.isEmpty()) meta = meta.isEmpty() ? item.viewsText : (meta + "  \u2022  " + item.viewsText);
            h.txtMeta.setText(meta);

            if (!item.durationText.isEmpty()) {
                h.txtDuration.setText(item.durationText);
                GradientDrawable bg = (GradientDrawable) h.txtDuration.getBackground();
                bg.setColor(item.isLive ? 0xeeef4444 : 0xd8000000);
                h.txtDuration.setVisibility(View.VISIBLE);
            } else {
                h.txtDuration.setVisibility(View.GONE);
            }
            updatePlayingBadge(h);
            ThumbCache.load(getContext(), item.videoId, item.thumbnailUrl, h.imgThumb, pos + ":" + item.videoId);

            h.root.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    focusedPos = pos;
                    if (onVideoClick != null) onVideoClick.onClick(item, pos);
                }
            });
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_MOVE && isDragging) return true;
            switch (act) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    lastY = downY;
                    isDragging = false;
                    abortTapOnUp = !scroller.isFinished();
                    if (abortTapOnUp) scroller.abortAnimation();
                    if (vt == null) vt = VelocityTracker.obtain();
                    else vt.clear();
                    vt.addMovement(ev);
                    if (abortTapOnUp) return true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dy = ev.getY() - downY;
                    float dx = ev.getX() - downX;
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                        isDragging = true;
                        lastY = ev.getY();
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    isDragging = false;
                    abortTapOnUp = false;
                    break;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (vt == null) vt = VelocityTracker.obtain();
            vt.addMovement(ev);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    lastY = downY;
                    if (!scroller.isFinished()) scroller.abortAnimation();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float y = ev.getY();
                    int dy = Math.round(lastY - y);
                    lastY = y;
                    if (!isDragging && Math.abs(y - downY) > touchSlop) isDragging = true;
                    if (isDragging && dy != 0) {
                        int next = clampScroll(scrollY + dy);
                        if (next != scrollY) {
                            scrollY = next;
                            layoutVisibleChildren();
                            if (onScrollActivity != null) onScrollActivity.run();
                            checkPagination();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (isDragging && vt != null) {
                        vt.computeCurrentVelocity(1000, maxFlingVel);
                        int yVel = (int) vt.getYVelocity();
                        if (Math.abs(yVel) > minFlingVel) {
                            scroller.fling(0, scrollY, 0, -yVel, 0, 0, 0, maxScrollY(), 0, Math.round(48 * dp));
                            postInvalidateOnAnimation();
                        }
                    }
                    isDragging = false;
                    if (vt != null) { vt.recycle(); vt = null; }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    isDragging = false;
                    if (vt != null) { vt.recycle(); vt = null; }
                    return true;
            }
            return super.onTouchEvent(ev);
        }

        @Override public boolean onGenericMotionEvent(MotionEvent event) {
            if ((event.getSource() & InputDevice_SOURCE_CLASS_POINTER) != 0
                    && event.getAction() == MotionEvent.ACTION_SCROLL) {
                float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                if (vScroll != 0f) {
                    int delta = Math.round(-vScroll * 120 * dp);
                    scroller.startScroll(0, scrollY, 0, clampScroll(scrollY + delta) - scrollY, 160);
                    postInvalidateOnAnimation();
                    return true;
                }
            }
            return super.onGenericMotionEvent(event);
        }

        private static final int InputDevice_SOURCE_CLASS_POINTER = android.view.InputDevice.SOURCE_CLASS_POINTER;

        @Override public void computeScroll() {
            if (scroller.computeScrollOffset()) {
                int next = clampScroll(scroller.getCurrY());
                if (next != scrollY) {
                    scrollY = next;
                    layoutVisibleChildren();
                    if (onScrollActivity != null) onScrollActivity.run();
                    checkPagination();
                }
                if (!scroller.isFinished()) {
                    postInvalidateOnAnimation();
                }
            }
        }

        private void checkPagination() {
            if (hasMore && !loadingMore && onLoadMore != null && getHeight() > 0) {
                int trigger = Math.max(0, contentHeight - getHeight() - (cardHeight + gapY) * 2);
                if (scrollY >= trigger) {
                    loadingMore = true;
                    onLoadMore.run();
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Aspect-Aware Video Frame + TextureView
    // -------------------------------------------------------------------------
    private static final class VideoFrame extends FrameLayout {
        final TextureView tv;
        private float videoAspect = 16f / 9f;
        private int fitMode = 0; // 0=Fit, 1=Fill, 2=Stretch, 3=Zoom(1.25x), 4=Zoom+(1.5x)

        VideoFrame(Context c) {
            super(c);
            setBackgroundColor(Color.BLACK);
            tv = new TextureView(c);
            addView(tv, new LayoutParams(-1, -1, Gravity.CENTER));
        }

        void setVideoAspect(float aspect) {
            if (aspect > 0.1f && Math.abs(aspect - videoAspect) > 0.01f) {
                videoAspect = aspect;
                applyTransform();
            }
        }

        void setFitMode(int mode) {
            this.fitMode = mode;
            applyTransform();
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            applyTransform();
        }

        void applyTransform() {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            Matrix m = new Matrix();
            float viewAspect = (float) w / (float) h;
            float sx = 1f, sy = 1f;
            if (fitMode == 2) {
                // Stretch: full frame
                sx = 1f; sy = 1f;
            } else if (fitMode == 0) {
                // Fit (contain)
                if (videoAspect > viewAspect) {
                    sy = viewAspect / videoAspect;
                } else {
                    sx = videoAspect / viewAspect;
                }
            } else {
                // Fill / Zoom / Zoom+
                if (videoAspect > viewAspect) {
                    sx = videoAspect / viewAspect;
                } else {
                    sy = viewAspect / videoAspect;
                }
                float zoom = fitMode == 3 ? 1.25f : fitMode == 4 ? 1.5f : 1f;
                sx *= zoom;
                sy *= zoom;
            }
            m.setScale(sx, sy, w * 0.5f, h * 0.5f);
            tv.setTransform(m);
        }
    }

    // -------------------------------------------------------------------------
    // UI State & Shared ExoPlayer Engine
    // -------------------------------------------------------------------------
    private static FrameLayout layer;
    private static LinearLayout headerBar;
    private static EditText searchInput;
    private static TextView searchClearBtn;
    private static HorizontalScrollView chipScroll;
    private static LinearLayout chipRow;
    private static FrameLayout contentDeck;
    private static FrameLayout feedContainer;
    private static NativeVideoGrid videoGrid;
    private static ProgressBar feedProgress;
    private static LinearLayout emptyState;
    private static TextView emptyLabel;
    private static FrameLayout youContainer;

    // Bottom bar & Music mini-player
    private static LinearLayout navOverlay;
    private static final LinearLayout[] navTabs = new LinearLayout[3];
    private static final ImageView[] navIcons = new ImageView[3];
    private static final TextView[] navLabels = new TextView[3];
    private static LinearLayout musicBar;
    private static ImageView musicArt;
    private static TextView musicTitle;
    private static TextView musicSub;
    private static TextView musicPlayBtn;
    private static SeekBar musicSeek;
    private static TextView musicTime;

    // Fullscreen Video Player Overlay
    private static FrameLayout playerOverlay;
    private static VideoFrame videoFrame;
    private static ImageView posterView;
    private static LinearLayout playerLoadingPill;
    private static TextView playerLoadingText;
    private static FrameLayout mediaRemoteView;
    private static LinearLayout topBar;
    private static LinearLayout centerControls;
    private static LinearLayout bottomBar;
    private static TextView titleText;
    private static TextView speedBtn;
    private static TextView fitBtn;
    private static TextView lockBtn;
    private static TextView playBtn;
    private static TextView muteBtn;
    private static TextView loopBtn;
    private static TextView shufBtn;
    private static TextView hdBtn;
    private static SeekBar timeSeekBar;
    private static TextView timeText;
    private static HorizontalScrollView relatedScroll;
    private static LinearLayout relatedRow;
    private static TextView seekHud;
    private static View[] lockHide = new View[0];

    private static int activeTab = 0; // 0=Home, 1=Music, 2=You
    private static String currentHomeCat = "All";
    private static String currentMusicCat = "Top Charts";
    private static String activeSearchQuery = "";
    private static final List<VideoItem> currentFeedItems = new ArrayList<VideoItem>();
    private static String currentContinuation = null;
    private static final AtomicInteger feedSeq = new AtomicInteger(0);
    private static final AtomicInteger playSeq = new AtomicInteger(0);

    // ExoPlayer reflection instance (shared cleanly between Video & Music audio)
    private static Object exoPlayer;
    private static Class<?> clsPlayer;
    private static Class<?> clsExoPlayer;
    private static volatile boolean exoIsPlaying = false;
    private static volatile int exoState = 1; // 1=IDLE, 2=BUFFERING, 3=READY, 4=ENDED
    private static volatile long exoDurationMs = 0L;
    private static volatile long exoPositionMs = 0L;
    private static volatile boolean videoFirstFrameRendered = false;

    private static volatile boolean isVideoPlayerOpen = false;
    private static volatile boolean isMusicSessionActive = false;
    private static volatile boolean userPaused = false;
    private static volatile boolean userMuted = false;
    private static volatile boolean looping = false;
    private static volatile boolean shuffle = false;
    private static volatile float playbackSpeed = 1.0f;
    private static volatile int fitMode = 0; // 0=Fit, 1=Fill, 2=Stretch, 3=Zoom, 4=Zoom+
    private static boolean isLocked = false;
    private static boolean isControlsVisible = true;
    private static boolean isTrackingVideoSeek = false;
    private static boolean isTrackingMusicSeek = false;
    private static boolean showRelated = false;

    private static StreamInfo currentStream;
    private static VideoItem currentVideoItem;
    private static final List<VideoItem> relatedList = new ArrayList<VideoItem>();
    private static final List<VideoItem> videoHistory = new ArrayList<VideoItem>();
    private static final LinkedHashSet<String> playedIds = new LinkedHashSet<String>();
    private static final List<VideoItem> musicPlaylist = new ArrayList<VideoItem>();
    private static int musicIndex = -1;
    private static VideoItem currentMusicItem;

    private static final Runnable SEARCH_DEBOUNCE = new Runnable() {
        @Override public void run() {
            Activity a = getHostActivity();
            if (a != null && searchInput != null && activeTab != 2) {
                String q = searchInput.getText().toString().trim();
                if (q.length() >= 2 && !q.equals(activeSearchQuery)) {
                    executeSearch(a, q);
                } else if (q.isEmpty() && !activeSearchQuery.isEmpty()) {
                    activeSearchQuery = "";
                    loadActiveFeed(a, false);
                }
            }
        }
    };

    private static final Runnable AUTO_HIDE_CONTROLS = new Runnable() {
        @Override public void run() {
            if (isVideoPlayerOpen && isControlsVisible && !isTrackingVideoSeek && exoIsPlaying) {
                setControlsVisible(false);
            }
        }
    };

    private static final Runnable PROGRESS_TICKER = new Runnable() {
        @Override public void run() {
            if (!showing()) return;
            syncExoPosition();
            if (isVideoPlayerOpen) {
                updateVideoTimeUi();
            }
            if (isMusicSessionActive) {
                updateMusicBarProgress();
            }
            if (isVideoPlayerOpen || isMusicSessionActive) {
                UI.postDelayed(this, 300);
            }
        }
    };

    private static final Runnable HIDE_FLASH = new Runnable() {
        @Override public void run() {
            if (seekHud != null) {
                seekHud.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    @Override public void run() {
                        if (seekHud != null) {
                            seekHud.setVisibility(View.GONE);
                            seekHud.setAlpha(1f);
                        }
                    }
                }).start();
            }
        }
    };

    private static Activity getHostActivity() {
        if (layer != null && layer.getContext() instanceof Activity) return (Activity) layer.getContext();
        return ClaudeHome.getActivity();
    }

    public static boolean showing() {
        return layer != null && layer.getParent() != null;
    }

    public static void show(final Activity a) {
        show(a, 0);
    }

    public static void openHome(final Activity a) {
        show(a, 0, false);
    }

    public static void openMusic(final Activity a) {
        show(a, 1, false);
    }

    public static void openYou(final Activity a) {
        show(a, 2, false);
    }

    public static void showSignIn(final Activity a) {
        show(a, 2, true);
    }

    public static void show(final Activity a, final int initialTab) {
        show(a, initialTab, false);
    }

    public static void forceClose(Activity a) {
        if (showing()) close(null);
    }

    private static void show(final Activity a, final int initialTab, final boolean forceAccountChooser) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        appCtx = a.getApplicationContext();
        prewarm(appCtx);

        if (showing()) {
            try {
                ClaudeHome.hide(a);
                ClaudeMode.cur = 7;
            } catch (Throwable ignore) {}
            switchTab(a, initialTab, forceAccountChooser);
            return;
        }

        try {
            try {
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 7) {
                    ClaudeMode.homeEnter(a);
                    ClaudeMode.removeFloatingHeader(a);
                    ClaudeMode.cur = 7;
                } else {
                    ClaudeMode.pauseAllTv();
                    ClaudeMode.jioSurfaces(false);
                    ClaudeMem.sleepJio(a);
                    ClaudeMode.stopAudio();
                    ClaudeVideo.stop();
                }
            } catch (Throwable ignore) {}

            buildRootUi(a);

            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            decor.addView(layer, new FrameLayout.LayoutParams(-1, -1));
            layer.bringToFront();

            switchTab(a, initialTab, forceAccountChooser);
        } catch (Throwable t) {
            android.util.Log.e(TAG, "show error", t);
            close(a);
        }
    }

    private static void buildRootUi(final Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        float dp = dm.density;

        layer = new FrameLayout(a);
        layer.setBackgroundColor(0xff0b0f19);
        layer.setClickable(true);

        LinearLayout mainCol = new LinearLayout(a);
        mainCol.setOrientation(LinearLayout.VERTICAL);

        // 1. Top Header Bar (Home Orb + Authentic YouTube Logo + Instant Search)
        headerBar = new LinearLayout(a);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setPadding(Math.round(14 * dp), Math.round(10 * dp), Math.round(14 * dp), Math.round(8 * dp));
        headerBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xf0111827, 0xe00b0f19}));

        int orbSz = Math.round(38 * dp);
        ClaudeOrb homeOrb = new ClaudeOrb(a, ClaudeIcon.HOME, 0xffef4444, 0xffffffff);
        homeOrb.setContentDescription("Return Home");
        homeOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
            }
        });
        homeOrb.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                ClaudeSet.section = "YT";
                ClaudeSet.show(a);
                return true;
            }
        });
        headerBar.addView(homeOrb, new LinearLayout.LayoutParams(orbSz, orbSz));

        LinearLayout brandBox = new LinearLayout(a);
        brandBox.setOrientation(LinearLayout.HORIZONTAL);
        brandBox.setGravity(Gravity.CENTER_VERTICAL);
        brandBox.setClickable(true);
        brandBox.setFocusable(false);
        brandBox.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                ClaudeSet.section = "YT";
                ClaudeSet.show(a);
                return true;
            }
        });

        final float brandDp = dp;
        View ytBadge = new View(a) {
            private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint triPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF boxRect = new RectF();
            private final Path triPath = new Path();
            @Override protected void onDraw(Canvas canvas) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                bgPaint.setColor(0xffff0033);
                boxRect.set(0f, 0f, w, h);
                float r = 5.5f * brandDp;
                canvas.drawRoundRect(boxRect, r, r, bgPaint);
                triPaint.setColor(Color.WHITE);
                float cx = w * 0.52f, cy = h * 0.5f;
                float rx = w * 0.16f, ry = h * 0.24f;
                triPath.reset();
                triPath.moveTo(cx - rx, cy - ry);
                triPath.lineTo(cx + rx * 1.15f, cy);
                triPath.lineTo(cx - rx, cy + ry);
                triPath.close();
                canvas.drawPath(triPath, triPaint);
            }
        };
        LinearLayout.LayoutParams ytp = new LinearLayout.LayoutParams(Math.round(28 * dp), Math.round(20 * dp));
        ytp.rightMargin = Math.round(7 * dp);
        brandBox.addView(ytBadge, ytp);

        TextView brandTv = new TextView(a);
        brandTv.setText("YouTube");
        brandTv.setTextColor(Color.WHITE);
        brandTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        brandTv.setTypeface(Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 21) brandTv.setLetterSpacing(-0.02f);
        brandBox.addView(brandTv, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
        bLp.leftMargin = Math.round(12 * dp);
        bLp.rightMargin = Math.round(14 * dp);
        headerBar.addView(brandBox, bLp);

        // Search Bar Pill (3D obsidian glass, sapphire accent rim, zero white haze)
        LinearLayout searchPill = new LinearLayout(a);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setBackground(makeJewelGlassDrawable(20f * dp, 0xe0161e2e, 0xf00b111e, 0x6638bdf8, 1.1f * dp));
        searchPill.setElevation(4f * dp);
        searchPill.setPadding(Math.round(14 * dp), 0, Math.round(6 * dp), 0);

        searchInput = new EditText(a);
        searchInput.setBackground(null);
        searchInput.setHint("Search YouTube...");
        searchInput.setHintTextColor(0xff94a3b8);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        searchInput.setPadding(0, Math.round(8 * dp), Math.round(6 * dp), Math.round(8 * dp));
        searchPill.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1f));

        searchClearBtn = new TextView(a);
        searchClearBtn.setText("\u2715");
        searchClearBtn.setTextColor(0xffe2e8f0);
        searchClearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        searchClearBtn.setGravity(Gravity.CENTER);
        searchClearBtn.setBackground(makeJewelGlassDrawable(14f * dp, 0xcc1e293b, 0xdd0f172a, 0x55475569, 1f * dp));
        searchClearBtn.setPadding(Math.round(9 * dp), Math.round(4 * dp), Math.round(9 * dp), Math.round(4 * dp));
        searchClearBtn.setVisibility(View.GONE);
        searchClearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                UI.removeCallbacks(SEARCH_DEBOUNCE);
                searchInput.setText("");
                activeSearchQuery = "";
                hideKeyboard(a, searchInput);
                loadActiveFeed(a, false);
            }
        });
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(-2, -2);
        scLp.rightMargin = Math.round(6 * dp);
        searchPill.addView(searchClearBtn, scLp);

        TextView goSearchBtn = new TextView(a);
        goSearchBtn.setText("\uD83D\uDD0D");
        goSearchBtn.setTextColor(Color.WHITE);
        goSearchBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        goSearchBtn.setGravity(Gravity.CENTER);
        goSearchBtn.setBackground(makeJewelGlassDrawable(15f * dp, 0xff0284c7, 0xff1d4ed8, 0x8838bdf8, 1f * dp));
        goSearchBtn.setPadding(Math.round(12 * dp), Math.round(5 * dp), Math.round(12 * dp), Math.round(5 * dp));
        goSearchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String q = searchInput.getText().toString().trim();
                hideKeyboard(a, searchInput);
                if (!q.isEmpty()) {
                    if (activeTab == 2) switchTabWithQuery(a, 0, q);
                    else executeSearch(a, q);
                }
            }
        });
        searchPill.addView(goSearchBtn);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                boolean hasTxt = s != null && s.length() > 0;
                if (searchClearBtn != null) searchClearBtn.setVisibility(hasTxt ? View.VISIBLE : View.GONE);
                UI.removeCallbacks(SEARCH_DEBOUNCE);
                UI.postDelayed(SEARCH_DEBOUNCE, 480L);
            }
        });
        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    UI.removeCallbacks(SEARCH_DEBOUNCE);
                    String q = searchInput.getText().toString().trim();
                    hideKeyboard(a, searchInput);
                    if (!q.isEmpty()) {
                        if (activeTab == 2) switchTabWithQuery(a, 0, q);
                        else executeSearch(a, q);
                    }
                    return true;
                }
                return false;
            }
        });

        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, Math.round(40 * dp), 1f);
        headerBar.addView(searchPill, sLp);

        mainCol.addView(headerBar, new LinearLayout.LayoutParams(-1, -2));

        // 2. Horizontal Category Chips
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        chipScroll.setBackgroundColor(0xff0b0f19);
        chipScroll.setPadding(Math.round(14 * dp), Math.round(6 * dp), Math.round(14 * dp), Math.round(8 * dp));
        chipRow = new LinearLayout(a);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chipRow);
        mainCol.addView(chipScroll, new LinearLayout.LayoutParams(-1, -2));

        // 3. Content Deck (Native Feed Grid + Embedded You WebView)
        contentDeck = new FrameLayout(a);

        feedContainer = new FrameLayout(a);
        videoGrid = new NativeVideoGrid(a);
        videoGrid.setCallbacks(
                new OnVideoClick() {
                    @Override public void onClick(VideoItem item, int pos) {
                        onFeedCardClicked(a, item, pos);
                    }
                },
                new Runnable() {
                    @Override public void run() {
                        loadNextPage(a);
                    }
                },
                null
        );
        feedContainer.addView(videoGrid, new FrameLayout.LayoutParams(-1, -1));

        feedProgress = new ProgressBar(a);
        feedProgress.setIndeterminateTintList(ColorStateList.valueOf(0xffef4444));
        feedProgress.setVisibility(View.GONE);
        feedContainer.addView(feedProgress, new FrameLayout.LayoutParams(Math.round(44 * dp), Math.round(44 * dp), Gravity.CENTER));

        emptyState = new LinearLayout(a);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setVisibility(View.GONE);
        emptyLabel = new TextView(a);
        emptyLabel.setText("No videos found");
        emptyLabel.setTextColor(0xffcbd5e1);
        emptyLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        emptyState.addView(emptyLabel);
        TextView retryBtn = new TextView(a);
        retryBtn.setText("Retry");
        retryBtn.setTextColor(Color.WHITE);
        retryBtn.setTypeface(Typeface.DEFAULT_BOLD);
        retryBtn.setPadding(Math.round(22 * dp), Math.round(10 * dp), Math.round(22 * dp), Math.round(10 * dp));
        retryBtn.setBackground(new ClaudeDomeDrawable(0xffef4444, 0xffb91c1c, true, -1f));
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(-2, -2);
        rbp.topMargin = Math.round(12 * dp);
        retryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                loadActiveFeed(a, true);
            }
        });
        emptyState.addView(retryBtn, rbp);
        feedContainer.addView(emptyState, new FrameLayout.LayoutParams(-1, -1));

        contentDeck.addView(feedContainer, new FrameLayout.LayoutParams(-1, -1));

        youContainer = new FrameLayout(a);
        youContainer.setBackgroundColor(0xff0f0f0f);
        youContainer.setVisibility(View.GONE);
        contentDeck.addView(youContainer, new FrameLayout.LayoutParams(-1, -1));

        mainCol.addView(contentDeck, new LinearLayout.LayoutParams(-1, 0, 1f));
        layer.addView(mainCol, new FrameLayout.LayoutParams(-1, -1));

        // 4. Docked Music Mini-Player (above bottom bar when Music playback is active)
        buildMusicMiniBar(a, dp);

        // 5. Transparent Frosted Bottom Bar (Home | Music | You)
        buildBottomNavBar(a, dp);

        // 6. Fullscreen Native ExoPlayer + Banana HUD Overlay (initially GONE)
        buildPlayerOverlay(a, dp);
    }

    private static void buildMusicMiniBar(final Activity a, float dp) {
        musicBar = new LinearLayout(a);
        musicBar.setOrientation(LinearLayout.VERTICAL);
        musicBar.setVisibility(View.GONE);
        musicBar.setClickable(true);
        musicBar.setBackground(makeJewelGlassDrawable(16f * dp, 0xec131b2c, 0xf6090e1a, 0x6638bdf8, 1.1f * dp));
        musicBar.setElevation(10 * dp);
        musicBar.setPadding(Math.round(14 * dp), Math.round(8 * dp), Math.round(14 * dp), Math.round(8 * dp));

        LinearLayout topRow = new LinearLayout(a);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        musicArt = new ImageView(a);
        musicArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicArt.setBackgroundColor(0xff1e293b);
        musicArt.setClipToOutline(true);
        final float artRad = 8f * dp;
        musicArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), artRad);
            }
        });
        int artSz = Math.round(40 * dp);
        topRow.addView(musicArt, new LinearLayout.LayoutParams(artSz, artSz));

        LinearLayout textCol = new LinearLayout(a);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPadding(Math.round(10 * dp), 0, Math.round(8 * dp), 0);

        musicTitle = new TextView(a);
        musicTitle.setTextColor(Color.WHITE);
        musicTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        musicTitle.setTypeface(Typeface.DEFAULT_BOLD);
        musicTitle.setSingleLine(true);
        musicTitle.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(musicTitle);

        musicSub = new TextView(a);
        musicSub.setTextColor(0xff94a3b8);
        musicSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        musicSub.setSingleLine(true);
        musicSub.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(musicSub);

        topRow.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView prevM = makeMiniBtn(a, "\u23EE", dp);
        prevM.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stepMusicTrack(a, -1); }
        });
        topRow.addView(prevM);

        musicPlayBtn = makeMiniBtn(a, "\u275A\u275A", dp);
        musicPlayBtn.setBackground(makeJewelGlassDrawable(18f * dp, 0xff0284c7, 0xff1d4ed8, 0x9938bdf8, 1.1f * dp));
        musicPlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });
        topRow.addView(musicPlayBtn);

        TextView nextM = makeMiniBtn(a, "\u23ED", dp);
        nextM.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stepMusicTrack(a, 1); }
        });
        topRow.addView(nextM);

        TextView vidM = makeMiniBtn(a, "\u26F6", dp);
        vidM.setContentDescription("Watch Video");
        vidM.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (currentMusicItem != null) {
                    isMusicSessionActive = false;
                    musicBar.setVisibility(View.GONE);
                    updateBottomInset();
                    playVideoInFullscreen(a, currentMusicItem, false);
                }
            }
        });
        topRow.addView(vidM);

        TextView closeM = makeMiniBtn(a, "\u2715", dp);
        closeM.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopMusicBar(); }
        });
        topRow.addView(closeM);

        musicBar.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout seekRow = new LinearLayout(a);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(-1, -2);
        srp.topMargin = Math.round(4 * dp);

        musicSeek = new SeekBar(a);
        musicSeek.setMax(1000);
        try {
            musicSeek.setProgressTintList(ColorStateList.valueOf(0xff38bdf8));
            musicSeek.setThumbTintList(ColorStateList.valueOf(0xffffffff));
        } catch (Throwable ignore) {}
        musicSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && exoDurationMs > 0 && musicTime != null) {
                    long target = (p * exoDurationMs) / 1000L;
                    musicTime.setText(formatMs(target) + " / " + formatMs(exoDurationMs));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {
                isTrackingMusicSeek = true;
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                isTrackingMusicSeek = false;
                if (exoDurationMs > 0) {
                    exoSeekTo((sb.getProgress() * exoDurationMs) / 1000L);
                }
            }
        });
        seekRow.addView(musicSeek, new LinearLayout.LayoutParams(0, -2, 1f));

        musicTime = new TextView(a);
        musicTime.setText("00:00 / 00:00");
        musicTime.setTextColor(0xffe2e8f0);
        musicTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        musicTime.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams mtp = new LinearLayout.LayoutParams(-2, -2);
        mtp.leftMargin = Math.round(8 * dp);
        seekRow.addView(musicTime, mtp);

        musicBar.addView(seekRow, srp);

        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        int sideM = Math.round(28 * dp);
        mlp.leftMargin = sideM;
        mlp.rightMargin = sideM;
        mlp.bottomMargin = Math.round(70 * dp);
        layer.addView(musicBar, mlp);
    }

    private static TextView makeMiniBtn(Context c, String label, final float dp) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(makeJewelGlassDrawable(18f * dp, 0xd81e293b, 0xeb0f172a, 0x55334155, 1f * dp));
        tv.setElevation(3f * dp);
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                boolean isPrimary = (v == musicPlayBtn);
                v.setBackground(makeJewelGlassDrawable(18f * dp,
                        hasFocus ? 0xff0ea5e9 : (isPrimary ? 0xff0284c7 : 0xd81e293b),
                        hasFocus ? 0xff1d4ed8 : (isPrimary ? 0xff1d4ed8 : 0xeb0f172a),
                        hasFocus ? 0xff38bdf8 : (isPrimary ? 0x9938bdf8 : 0x55334155),
                        hasFocus ? 1.8f * dp : 1f * dp));
                v.animate().scaleX(hasFocus ? 1.08f : 1f).scaleY(hasFocus ? 1.08f : 1f).setDuration(90).start();
            }
        });
        int s = Math.round(36 * dp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.leftMargin = Math.round(6 * dp);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static void buildBottomNavBar(final Activity a, float dp) {
        navOverlay = new LinearLayout(a);
        navOverlay.setOrientation(LinearLayout.HORIZONTAL);
        navOverlay.setGravity(Gravity.CENTER);
        navOverlay.setBackgroundColor(Color.TRANSPARENT);
        navOverlay.setClipChildren(false);
        navOverlay.setClipToPadding(false);

        final String[] labels = {"Home", "Music", "You"};
        final String[] paths = {
            "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z",
            "M12,3v10.55c-0.59,-0.34 -1.27,-0.55 -2,-0.55 -2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4V7h4V3h-6z",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,6c1.93,0 3.5,1.57 3.5,3.5S13.93,13 12,13s-3.5,-1.57 -3.5,-3.5S10.07,6 12,6zM12,20c-2.03,0 -4.43,-0.82 -6.14,-2.88C7.55,15.8 9.68,15 12,15s4.45,0.8 6.14,2.12C16.43,19.18 14.03,20 12,20z"
        };

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout pill = new LinearLayout(a);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER);
            pill.setClickable(true);
            pill.setFocusable(true);
            pill.setPadding(Math.round(18 * dp), Math.round(9 * dp), Math.round(20 * dp), Math.round(9 * dp));
            pill.setBackground(makeGlassTabDrawable(dp, idx == activeTab, false));
            pill.setElevation(8 * dp);

            ImageView icon = new ImageView(a);
            Path p = ClaudePathParser.parse(paths[i]);
            ShapeDrawable sd = new ShapeDrawable(new PathShape(p, 24f, 24f));
            sd.getPaint().setColor(Color.WHITE);
            sd.setIntrinsicWidth(Math.round(19 * dp));
            sd.setIntrinsicHeight(Math.round(19 * dp));
            icon.setImageDrawable(sd);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Math.round(19 * dp), Math.round(19 * dp));
            ilp.rightMargin = Math.round(7 * dp);
            pill.addView(icon, ilp);

            TextView tv = new TextView(a);
            tv.setText(labels[i]);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * dp);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setShadowLayer(4f * dp, 0f, 1f * dp, 0xcc000000);
            pill.addView(tv);

            pill.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    float d = v.getResources().getDisplayMetrics().density;
                    v.setBackground(makeGlassTabDrawable(d, idx == activeTab, hasFocus));
                    v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(110).start();
                }
            });

            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    switchTab(a, idx, false);
                }
            });
            if (idx == 2) {
                pill.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        switchTab(a, 2, true);
                        return true;
                    }
                });
            }

            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) plp.leftMargin = Math.round(12 * dp);
            navOverlay.addView(pill, plp);
            navTabs[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = tv;
        }

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        blp.bottomMargin = Math.round(16 * dp);
        layer.addView(navOverlay, blp);
    }

    private static GradientDrawable makeGlassTabDrawable(float den, boolean selected, boolean focused) {
        if (focused) {
            return makeJewelGlassDrawable(20f * den, 0xeb0ea5e9, 0xeb1d4ed8, 0xff38bdf8, 1.8f * den);
        }
        if (selected) {
            return makeJewelGlassDrawable(20f * den, 0xebe11d48, 0xeb9f1239, 0x99fb7185, 1.2f * den);
        }
        return makeJewelGlassDrawable(20f * den, 0xc8121928, 0xe0080c14, 0x661e293b, 1f * den);
    }

    private static void updateNavTabs() {
        for (int i = 0; i < 3; i++) {
            if (navTabs[i] == null) continue;
            boolean sel = (i == activeTab);
            boolean foc = navTabs[i].isFocused();
            float dp = navTabs[i].getResources().getDisplayMetrics().density;
            navTabs[i].setBackground(makeGlassTabDrawable(dp, sel, foc));
            if (navLabels[i] != null) navLabels[i].setTextColor(sel || foc ? 0xffffffff : 0xd0ffffff);
        }
    }

    private static void updateBottomInset() {
        if (videoGrid == null) return;
        float dp = videoGrid.getResources().getDisplayMetrics().density;
        int inset = isMusicSessionActive ? Math.round(168 * dp) : Math.round(78 * dp);
        videoGrid.setBottomInset(inset);
    }

    private static void switchTabWithQuery(Activity a, int tab, String query) {
        activeTab = Math.max(0, Math.min(1, tab));
        updateNavTabs();
        ClaudeYtWeb.pauseEmbedded();
        if (youContainer != null) youContainer.setVisibility(View.GONE);
        if (chipScroll != null) chipScroll.setVisibility(View.VISIBLE);
        if (feedContainer != null) feedContainer.setVisibility(View.VISIBLE);
        if (musicBar != null) musicBar.setVisibility(isMusicSessionActive ? View.VISIBLE : View.GONE);
        updateBottomInset();
        executeSearch(a, query);
    }

    private static void switchTab(Activity a, int tab, boolean forceAccountChooser) {
        activeTab = Math.max(0, Math.min(2, tab));
        updateNavTabs();
        if (isVideoPlayerOpen) closeVideoOverlay(a, false);

        if (activeTab == 2) {
            if (chipScroll != null) chipScroll.setVisibility(View.GONE);
            if (feedContainer != null) feedContainer.setVisibility(View.GONE);
            if (youContainer != null) youContainer.setVisibility(View.VISIBLE);
            if (musicBar != null) musicBar.setVisibility(View.GONE);
            if (searchInput != null) searchInput.setHint("Search in You library...");
            ClaudeYtWeb.attachEmbedded(a, youContainer, forceAccountChooser);
            return;
        }

        ClaudeYtWeb.pauseEmbedded();
        if (youContainer != null) youContainer.setVisibility(View.GONE);
        if (chipScroll != null) chipScroll.setVisibility(View.VISIBLE);
        if (feedContainer != null) feedContainer.setVisibility(View.VISIBLE);
        if (musicBar != null) musicBar.setVisibility(isMusicSessionActive ? View.VISIBLE : View.GONE);
        updateBottomInset();

        if (searchInput != null) {
            searchInput.setHint(activeTab == 1 ? "Search YouTube Music..." : "Search YouTube...");
        }
        activeSearchQuery = "";
        if (searchInput != null && searchInput.getText().length() > 0) {
            UI.removeCallbacks(SEARCH_DEBOUNCE);
            searchInput.setText("");
        }

        populateChips(a);
        loadActiveFeed(a, false);
    }

    private static void populateChips(final Activity a) {
        if (chipRow == null) return;
        chipRow.removeAllViews();
        float dp = a.getResources().getDisplayMetrics().density;
        final String[] cats = activeTab == 1 ? MUSIC_CATS : HOME_CATS;
        final String sel = activeTab == 1 ? currentMusicCat : currentHomeCat;

        for (final String cat : cats) {
            final boolean isSel = cat.equalsIgnoreCase(sel) && activeSearchQuery.isEmpty();
            final float fdp = dp;
            TextView chip = new TextView(a);
            chip.setText(cat);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(isSel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            chip.setTextColor(isSel ? Color.WHITE : 0xffe2e8f0);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Math.round(16 * dp), Math.round(6 * dp), Math.round(16 * dp), Math.round(6 * dp));
            chip.setBackground(isSel
                    ? makeJewelGlassDrawable(16f * dp, 0xee0284c7, 0xee1d4ed8, 0xaa38bdf8, 1.2f * dp)
                    : makeJewelGlassDrawable(16f * dp, 0xc4162033, 0xdc0b111e, 0x66233146, 1f * dp));
            chip.setElevation(isSel ? 4f * dp : 2f * dp);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    v.setBackground(hasFocus
                            ? makeJewelGlassDrawable(16f * fdp, 0xff0ea5e9, 0xff1d4ed8, 0xff38bdf8, 1.8f * fdp)
                            : isSel
                            ? makeJewelGlassDrawable(16f * fdp, 0xee0284c7, 0xee1d4ed8, 0xaa38bdf8, 1.2f * fdp)
                            : makeJewelGlassDrawable(16f * fdp, 0xc4162033, 0xdc0b111e, 0x66233146, 1f * fdp));
                }
            });
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeSearchQuery = "";
                    if (searchInput != null && searchInput.getText().length() > 0) {
                        UI.removeCallbacks(SEARCH_DEBOUNCE);
                        searchInput.setText("");
                    }
                    if (activeTab == 1) currentMusicCat = cat;
                    else currentHomeCat = cat;
                    populateChips(a);
                    loadActiveFeed(a, false);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Math.round(32 * dp));
            lp.rightMargin = Math.round(8 * dp);
            chipRow.addView(chip, lp);
        }
    }

    private static void loadActiveFeed(final Activity a, boolean forceRefresh) {
        final boolean isMusic = (activeTab == 1);
        final String cat = isMusic ? currentMusicCat : currentHomeCat;
        final String cacheKey = (isMusic ? "music:" : "home:") + cat;
        final int seq = feedSeq.incrementAndGet();

        if (!forceRefresh) {
            FeedCacheEntry cached = FEED_CACHE.get(cacheKey);
            if (cached != null) {
                List<VideoItem> copy;
                String cont;
                boolean hasMore;
                long age;
                synchronized (cached) {
                    copy = new ArrayList<VideoItem>(cached.items);
                    cont = cached.continuation;
                    hasMore = cached.hasMore;
                    age = cached.updatedAtMs == 0 ? Long.MAX_VALUE : (SystemClock.uptimeMillis() - cached.updatedAtMs);
                }
                if (!copy.isEmpty()) {
                    applyFeedList(copy, cont, hasMore, true);
                    if (age < 300_000L) return;
                    // Refresh silently in background if loaded from disk cache
                    NET_POOL.execute(new Runnable() {
                        @Override public void run() {
                            final FeedResult res = fetchFeedSync(isMusic, cat, null);
                            if (res == null || res.items.isEmpty()) return;
                            updateCache(cacheKey, res);
                            UI.post(new Runnable() {
                                @Override public void run() {
                                    if (seq == feedSeq.get() && activeSearchQuery.isEmpty() && showing()) {
                                        applyFeedList(res.items, res.continuation, res.continuation != null, false);
                                    }
                                }
                            });
                        }
                    });
                    return;
                }
            }
        }

        if (emptyState != null) emptyState.setVisibility(View.GONE);
        if (feedProgress != null) feedProgress.setVisibility(View.VISIBLE);

        NET_POOL.execute(new Runnable() {
            @Override public void run() {
                final FeedResult res = fetchFeedSync(isMusic, cat, null);
                if (res != null && !res.items.isEmpty()) updateCache(cacheKey, res);
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (seq != feedSeq.get() || !showing()) return;
                        if (feedProgress != null) feedProgress.setVisibility(View.GONE);
                        if (res != null && !res.items.isEmpty()) {
                            applyFeedList(res.items, res.continuation, res.continuation != null, true);
                        } else if (currentFeedItems.isEmpty() && emptyState != null) {
                            emptyLabel.setText("Unable to load " + cat + " feed");
                            emptyState.setVisibility(View.VISIBLE);
                        }
                    }
                });
            }
        });
    }

    private static FeedResult searchFeedSync(boolean isMusic, String query, String continuation) {
        if (isMusic) {
            if (continuation != null && continuation.startsWith("VR_CONT:")) {
                return searchInnerTubeSync(query, continuation.substring(8), false);
            }
            String tk = (continuation != null && continuation.startsWith("WR_CONT:")) ? continuation.substring(8) : continuation;
            FeedResult first = searchMusicSync(query, tk);
            if (first != null && !first.items.isEmpty()) {
                if (tk == null && first.items.size() < 36 && first.continuation != null && !first.continuation.isEmpty()) {
                    FeedResult second = searchMusicSync(query, first.continuation);
                    if (second != null && !second.items.isEmpty()) {
                        List<VideoItem> merged = new ArrayList<VideoItem>(first.items.size() + second.items.size());
                        Set<String> seen = new HashSet<String>();
                        for (VideoItem it : first.items) if (seen.add(it.videoId)) merged.add(it);
                        for (VideoItem it : second.items) if (seen.add(it.videoId)) merged.add(it);
                        String nc = (second.continuation != null && !second.continuation.isEmpty()) ? ("WR_CONT:" + second.continuation) : null;
                        return new FeedResult(merged, nc);
                    }
                }
                String nc = (first.continuation != null && !first.continuation.isEmpty()) ? ("WR_CONT:" + first.continuation) : null;
                return new FeedResult(first.items, nc);
            }
            FeedResult vr = searchInnerTubeSync(query + " music", tk, false);
            String vrc = (vr != null && vr.continuation != null && !vr.continuation.isEmpty()) ? ("VR_CONT:" + vr.continuation) : null;
            return new FeedResult(vr != null ? vr.items : Collections.<VideoItem>emptyList(), vrc);
        }
        FeedResult first = searchInnerTubeSync(query, continuation, false);
        if (continuation == null && first != null && first.items.size() < 36 && first.continuation != null && !first.continuation.isEmpty()) {
            FeedResult second = searchInnerTubeSync(query, first.continuation, false);
            if (second != null && !second.items.isEmpty()) {
                List<VideoItem> merged = new ArrayList<VideoItem>(first.items.size() + second.items.size());
                Set<String> seen = new HashSet<String>();
                for (VideoItem it : first.items) if (seen.add(it.videoId)) merged.add(it);
                for (VideoItem it : second.items) if (seen.add(it.videoId)) merged.add(it);
                return new FeedResult(merged, second.continuation);
            }
        }
        return first;
    }

    private static void executeSearch(final Activity a, final String query) {
        activeSearchQuery = query;
        populateChips(a);
        final boolean isMusic = (activeTab == 1);
        final int seq = feedSeq.incrementAndGet();

        if (emptyState != null) emptyState.setVisibility(View.GONE);
        if (feedProgress != null) feedProgress.setVisibility(View.VISIBLE);

        NET_POOL.execute(new Runnable() {
            @Override public void run() {
                final FeedResult res = searchFeedSync(isMusic, query, null);
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (seq != feedSeq.get() || !showing()) return;
                        if (feedProgress != null) feedProgress.setVisibility(View.GONE);
                        if (res != null && !res.items.isEmpty()) {
                            applyFeedList(res.items, res.continuation, res.continuation != null, true);
                        } else {
                            applyFeedList(Collections.<VideoItem>emptyList(), null, false, true);
                            if (emptyState != null) {
                                emptyLabel.setText("No results for \"" + query + "\"");
                                emptyState.setVisibility(View.VISIBLE);
                            }
                        }
                    }
                });
            }
        });
    }

    private static void loadNextPage(final Activity a) {
        final String token = currentContinuation;
        if (token == null || token.isEmpty()) {
            if (videoGrid != null) videoGrid.setLoadingMore(false);
            return;
        }
        final int seq = feedSeq.get();
        final boolean isMusic = (activeTab == 1);
        final String cat = isMusic ? currentMusicCat : currentHomeCat;
        final String q = activeSearchQuery;

        NET_POOL.execute(new Runnable() {
            @Override public void run() {
                final FeedResult res = q.isEmpty()
                        ? fetchFeedSync(isMusic, cat, token)
                        : searchFeedSync(isMusic, q, token);
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (seq != feedSeq.get() || !showing()) return;
                        if (res != null && !res.items.isEmpty()) {
                            Set<String> existing = new HashSet<String>(currentFeedItems.size() + 8);
                            for (VideoItem old : currentFeedItems) existing.add(old.videoId);
                            List<VideoItem> fresh = new ArrayList<VideoItem>(res.items.size());
                            for (VideoItem it : res.items) if (existing.add(it.videoId)) fresh.add(it);
                            currentFeedItems.addAll(fresh);
                            currentContinuation = res.continuation;
                            if (videoGrid != null) {
                                videoGrid.appendItems(fresh, res.continuation != null && !res.continuation.isEmpty());
                            }
                        } else {
                            currentContinuation = null;
                            if (videoGrid != null) videoGrid.setLoadingMore(false);
                        }
                    }
                });
            }
        });
    }

    private static void updateCache(String key, FeedResult res) {
        FeedCacheEntry entry = getOrCreateCache(key);
        synchronized (entry) {
            entry.items.clear();
            entry.items.addAll(res.items);
            entry.continuation = res.continuation;
            entry.hasMore = res.continuation != null && !res.continuation.isEmpty();
            entry.updatedAtMs = SystemClock.uptimeMillis();
        }
    }

    private static void applyFeedList(List<VideoItem> list, String continuation, boolean hasMore, boolean scrollToTop) {
        currentFeedItems.clear();
        currentFeedItems.addAll(list);
        currentContinuation = continuation;
        if (emptyState != null) emptyState.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        if (videoGrid != null) {
            videoGrid.setItems(list, hasMore, scrollToTop);
        }
    }

    // -------------------------------------------------------------------------
    // Card Tap Handling: Home (Video ExoPlayer) vs Music (Audio ExoPlayer)
    // -------------------------------------------------------------------------
    private static void onFeedCardClicked(Activity a, VideoItem item, int pos) {
        if (item == null) return;
        hideKeyboard(a, searchInput);
        if (activeTab == 1) {
            musicPlaylist.clear();
            musicPlaylist.addAll(currentFeedItems);
            musicIndex = pos;
            playMusicTrack(a, item);
        } else {
            stopMusicBar();
            playVideoInFullscreen(a, item, true);
        }
    }

    // -------------------------------------------------------------------------
    // Music Playback (Real ExoPlayer Audio + Synced Progress Bar)
    // -------------------------------------------------------------------------
    private static void playMusicTrack(final Activity a, final VideoItem item) {
        if (a == null || item == null) return;
        final int seq = playSeq.incrementAndGet();
        isMusicSessionActive = true;
        currentMusicItem = item;
        currentVideoItem = item;
        userPaused = false;
        exoDurationMs = 0L;
        exoPositionMs = 0L;
        exoIsPlaying = false;

        if (musicBar != null) {
            musicBar.setVisibility(View.VISIBLE);
            musicTitle.setText(item.title);
            musicSub.setText(item.channelTitle + " \u2022 Loading audio...");
            musicPlayBtn.setText("\u275A\u275A");
            musicSeek.setProgress(0);
            musicTime.setText("00:00 / 00:00");
            ThumbCache.load(a, item.videoId, item.thumbnailUrl, musicArt, "mini:" + item.videoId);
        }
        updateBottomInset();
        if (videoGrid != null) videoGrid.setActivePlaying(item.videoId, true);

        NET_POOL.execute(new Runnable() {
            @Override public void run() {
                final StreamInfo info = resolveStreamInfo(item.videoId);
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (seq != playSeq.get() || !showing() || !isMusicSessionActive) return;
                        if (info == null) {
                            if (musicSub != null) musicSub.setText("Audio stream unavailable");
                            Toast.makeText(a, "Unable to play audio stream", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        currentStream = info;
                        if (musicTitle != null) musicTitle.setText(info.title);
                        if (musicSub != null) musicSub.setText(info.author);
                        if (info.durationSec > 0) exoDurationMs = info.durationSec * 1000L;
                        startExoPlayback(a, info, true, seq);
                    }
                });
            }
        });
    }

    private static void stepMusicTrack(Activity a, int dir) {
        if (musicPlaylist.isEmpty()) return;
        int n = musicPlaylist.size();
        musicIndex = ((musicIndex + dir) % n + n) % n;
        playMusicTrack(a, musicPlaylist.get(musicIndex));
    }

    private static void stopMusicBar() {
        isMusicSessionActive = false;
        currentMusicItem = null;
        if (!isVideoPlayerOpen) {
            playSeq.incrementAndGet();
            releaseExo();
        }
        if (musicBar != null) musicBar.setVisibility(View.GONE);
        if (videoGrid != null) videoGrid.setActivePlaying(null, false);
        updateBottomInset();
    }

    private static void updateMusicBarProgress() {
        if (musicBar == null || musicBar.getVisibility() != View.VISIBLE) return;
        if (musicPlayBtn != null) {
            musicPlayBtn.setText(exoIsPlaying ? "\u275A\u275A" : "\u25B6");
        }
        if (videoGrid != null && currentMusicItem != null) {
            videoGrid.setActivePlaying(currentMusicItem.videoId, exoIsPlaying);
        }
        if (!isTrackingMusicSeek && musicSeek != null && musicTime != null) {
            long dur = exoDurationMs;
            long pos = exoPositionMs;
            if (dur > 0) {
                int p = (int) Math.max(0L, Math.min(1000L, (pos * 1000L) / dur));
                musicSeek.setProgress(p);
                musicTime.setText(formatMs(pos) + " / " + formatMs(dur));
            } else {
                musicSeek.setProgress(0);
                musicTime.setText("00:00 / 00:00");
            }
        }
    }

    // -------------------------------------------------------------------------
    // Fullscreen Native Video Player + Banana HUD Overlay
    // -------------------------------------------------------------------------
    private static void playVideoInFullscreen(final Activity a, final VideoItem item, boolean pushHistory) {
        if (a == null || item == null) return;
        if (pushHistory && isVideoPlayerOpen && currentVideoItem != null && !currentVideoItem.videoId.equals(item.videoId)) {
            videoHistory.add(currentVideoItem);
            if (videoHistory.size() > 40) videoHistory.remove(0);
        }
        playedIds.add(item.videoId);
        while (playedIds.size() > 50) {
            Iterator<String> it = playedIds.iterator();
            it.next();
            it.remove();
        }

        final int seq = playSeq.incrementAndGet();
        isVideoPlayerOpen = true;
        isMusicSessionActive = false;
        currentVideoItem = item;
        currentStream = null;
        userPaused = false;
        videoFirstFrameRendered = false;
        exoDurationMs = 0L;
        exoPositionMs = 0L;
        exoIsPlaying = false;

        if (navOverlay != null) navOverlay.setVisibility(View.GONE);
        if (musicBar != null) musicBar.setVisibility(View.GONE);
        if (playerOverlay != null) {
            playerOverlay.setVisibility(View.VISIBLE);
            playerOverlay.bringToFront();
        }
        if (titleText != null) titleText.setText(item.title);
        if (playBtn != null) playBtn.setText("\u275A\u275A");
        if (timeSeekBar != null) timeSeekBar.setProgress(0);
        if (timeText != null) timeText.setText("00:00 / 00:00");

        // Show cached thumbnail immediately so there is ZERO black transition frame
        if (posterView != null) {
            Bitmap cached = ThumbCache.getMem(item.videoId);
            if (cached != null && !cached.isRecycled()) {
                posterView.setImageBitmap(cached);
                posterView.setAlpha(1f);
                posterView.setVisibility(View.VISIBLE);
            } else {
                posterView.setImageDrawable(null);
                posterView.setVisibility(View.VISIBLE);
                ThumbCache.load(a, item.videoId, "https://i.ytimg.com/vi/" + item.videoId + "/hqdefault.jpg", posterView, "poster:" + item.videoId);
            }
        }
        if (playerLoadingPill != null) {
            playerLoadingText.setText("Starting HD stream...");
            playerLoadingPill.setVisibility(View.VISIBLE);
        }

        setControlsVisible(true);
        resetAutoHide();

        // Fetch stream + related videos in parallel
        NET_POOL.execute(new Runnable() {
            @Override public void run() {
                final StreamInfo info = resolveStreamInfo(item.videoId);
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (seq != playSeq.get() || !showing() || !isVideoPlayerOpen) return;
                        if (info == null) {
                            if (playerLoadingPill != null) playerLoadingPill.setVisibility(View.GONE);
                            Toast.makeText(a, "Unable to resolve video stream", Toast.LENGTH_SHORT).show();
                            closeVideoOverlay(a, false);
                            return;
                        }
                        currentStream = info;
                        if (titleText != null) titleText.setText(info.title);
                        if (info.durationSec > 0) exoDurationMs = info.durationSec * 1000L;
                        startExoPlayback(a, info, false, seq);
                    }
                });
            }
        });

        NET_POOL.execute(new Runnable() {
            @Override public void run() {
                final List<VideoItem> rel = fetchRelatedSync(item.videoId);
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (seq == playSeq.get() && showing() && isVideoPlayerOpen) {
                            updateRelatedRow(a, rel);
                        }
                    }
                });
            }
        });
    }

    private static void closeVideoOverlay(Activity a, boolean keepPosition) {
        isVideoPlayerOpen = false;
        UI.removeCallbacks(AUTO_HIDE_CONTROLS);
        if (!isMusicSessionActive) {
            playSeq.incrementAndGet();
            releaseExo();
        }
        if (playerOverlay != null) playerOverlay.setVisibility(View.GONE);
        if (posterView != null) {
            posterView.setVisibility(View.GONE);
            posterView.setImageDrawable(null);
        }
        if (playerLoadingPill != null) playerLoadingPill.setVisibility(View.GONE);
        if (navOverlay != null) navOverlay.setVisibility(View.VISIBLE);
        isLocked = false;
        if (lockBtn != null) lockBtn.setText("\uD83D\uDD13");
        for (View hv : lockHide) if (hv != null) hv.setVisibility(View.VISIBLE);
        ClaudeYt.portraitRequested = false;
        try {
            if (a != null && a.getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }
        } catch (Throwable ignore) {}
    }

    // -------------------------------------------------------------------------
    // Media3 ExoPlayer via Reflection
    // -------------------------------------------------------------------------
    private static void ensureMedia3Classes() throws Exception {
        if (clsPlayer == null) clsPlayer = Class.forName("androidx.media3.common.Player");
        if (clsExoPlayer == null) clsExoPlayer = Class.forName("androidx.media3.exoplayer.ExoPlayer");
    }

    private static void startExoPlayback(final Activity a, final StreamInfo info, final boolean audioOnly, final int seq) {
        try {
            ensureMedia3Classes();
            final Context app = a.getApplicationContext();

            releaseExo();

            Class<?> rfCls = Class.forName("androidx.media3.exoplayer.DefaultRenderersFactory");
            Object rf = rfCls.getConstructor(Context.class).newInstance(app);
            try { rfCls.getMethod("setEnableDecoderFallback", boolean.class).invoke(rf, true); } catch (Throwable ignore) {}
            try { rfCls.getMethod("setExtensionRendererMode", int.class).invoke(rf, 1); } catch (Throwable ignore) {}

            // Fast ~600ms initial buffer
            Class<?> lcCls = Class.forName("androidx.media3.exoplayer.DefaultLoadControl$Builder");
            Object lcBld = lcCls.getConstructor().newInstance();
            lcCls.getMethod("setBufferDurationsMs", int.class, int.class, int.class, int.class)
                    .invoke(lcBld, 15000, 45000, 600, 1200);
            try { lcCls.getMethod("setPrioritizeTimeOverSizeThresholds", boolean.class).invoke(lcBld, true); } catch (Throwable ignore) {}
            Object loadControl = lcCls.getMethod("build").invoke(lcBld);

            Class<?> aaCls = Class.forName("androidx.media3.common.AudioAttributes$Builder");
            Object aaBld = aaCls.getConstructor().newInstance();
            aaCls.getMethod("setUsage", int.class).invoke(aaBld, 1); // C.USAGE_MEDIA
            aaCls.getMethod("setContentType", int.class).invoke(aaBld, audioOnly ? 2 : 3); // MUSIC=2, MOVIE=3
            Object aa = aaCls.getMethod("build").invoke(aaBld);

            Class<?> bCls = Class.forName("androidx.media3.exoplayer.ExoPlayer$Builder");
            Object builder = bCls.getConstructor(Context.class).newInstance(app);
            try { bCls.getMethod("setRenderersFactory", Class.forName("androidx.media3.exoplayer.RenderersFactory")).invoke(builder, rf); } catch (Throwable ignore) {}
            try { bCls.getMethod("setLoadControl", Class.forName("androidx.media3.exoplayer.LoadControl")).invoke(builder, loadControl); } catch (Throwable ignore) {}
            try { bCls.getMethod("setAudioAttributes", Class.forName("androidx.media3.common.AudioAttributes"), boolean.class).invoke(builder, aa, true); } catch (Throwable ignore) {}
            try { bCls.getMethod("setHandleAudioBecomingNoisy", boolean.class).invoke(builder, true); } catch (Throwable ignore) {}

            final Object player = bCls.getMethod("build").invoke(builder);
            exoPlayer = player;

            final Set<String> failedClients = Collections.synchronizedSet(new HashSet<String>());
            if (info.clientUsed != null && !info.clientUsed.isEmpty()) {
                failedClients.add(info.clientUsed);
            }
            final StreamInfo[] activeInfoRef = new StreamInfo[]{info};
            final boolean[] startedPlayback = new boolean[]{false};

            Class<?> listenerCls = Class.forName("androidx.media3.common.Player$Listener");
            Object listenerProxy = Proxy.newProxyInstance(listenerCls.getClassLoader(), new Class<?>[]{listenerCls}, new InvocationHandler() {
                private int fallbackStage = 0;
                private void attemptRecovery(final String reason) {
                    if (seq != playSeq.get() || exoPlayer != player) return;
                    if (fallbackStage == 0) {
                        fallbackStage = 1;
                        UI.post(new Runnable() {
                            @Override public void run() {
                                if (seq != playSeq.get() || exoPlayer != player) return;
                                try {
                                    Object fallbackSrc = buildFallbackMediaSource(app, activeInfoRef[0], audioOnly);
                                    if (fallbackSrc != null) {
                                        android.util.Log.i(TAG, "Trying same-client fallback stream (" + reason + ")");
                                        clsExoPlayer.getMethod("setMediaSource", Class.forName("androidx.media3.exoplayer.source.MediaSource"))
                                                .invoke(player, fallbackSrc);
                                        clsPlayer.getMethod("prepare").invoke(player);
                                        clsPlayer.getMethod("setPlayWhenReady", boolean.class).invoke(player, !userPaused);
                                        return;
                                    }
                                } catch (Throwable ignore) {}
                                attemptRecovery("no_local_fallback");
                            }
                        });
                        return;
                    }
                    if (fallbackStage < 4) {
                        fallbackStage++;
                        NET_POOL.execute(new Runnable() {
                            @Override public void run() {
                                final StreamInfo nextInfo = resolveStreamInfo(activeInfoRef[0].videoId, failedClients);
                                UI.post(new Runnable() {
                                    @Override public void run() {
                                        if (seq != playSeq.get() || exoPlayer != player) return;
                                        if (nextInfo != null) {
                                            if (nextInfo.clientUsed != null) failedClients.add(nextInfo.clientUsed);
                                            activeInfoRef[0] = nextInfo;
                                            currentStream = nextInfo;
                                            try {
                                                Object src = buildPrimaryMediaSource(app, nextInfo, audioOnly, null);
                                                if (src != null) {
                                                    android.util.Log.i(TAG, "Switched client to " + nextInfo.clientUsed + " (" + reason + ")");
                                                    clsExoPlayer.getMethod("setMediaSource", Class.forName("androidx.media3.exoplayer.source.MediaSource"))
                                                            .invoke(player, src);
                                                    clsPlayer.getMethod("prepare").invoke(player);
                                                    clsPlayer.getMethod("setPlayWhenReady", boolean.class).invoke(player, !userPaused);
                                                    return;
                                                }
                                            } catch (Throwable ignore) {}
                                            attemptRecovery("client_swap_failed");
                                            return;
                                        }
                                        if (isVideoPlayerOpen) {
                                            if (playerLoadingPill != null) playerLoadingPill.setVisibility(View.GONE);
                                            Toast.makeText(a, "Unable to play this stream", Toast.LENGTH_SHORT).show();
                                        } else if (isMusicSessionActive && musicSub != null) {
                                            musicSub.setText("Track unavailable — tap next");
                                        }
                                    }
                                });
                            }
                        });
                    }
                }
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    if (method.getDeclaringClass() == Object.class) {
                        String on = method.getName();
                        if ("equals".equals(on)) return proxy == args[0];
                        if ("hashCode".equals(on)) return System.identityHashCode(proxy);
                        return "YtNativeExoListener";
                    }
                    final String name = method.getName();
                    if (exoPlayer != player || seq != playSeq.get()) {
                        return defaultReturn(method);
                    }
                    if ("onRenderedFirstFrame".equals(name)) {
                        startedPlayback[0] = true;
                        videoFirstFrameRendered = true;
                        UI.post(new Runnable() {
                            @Override public void run() {
                                if (seq != playSeq.get()) return;
                                hidePosterAndSpinner();
                            }
                        });
                    } else if ("onPlaybackStateChanged".equals(name) && args != null && args.length > 0) {
                        final int st = (Integer) args[0];
                        exoState = st;
                        if (st == 3) startedPlayback[0] = true;
                        UI.post(new Runnable() {
                            @Override public void run() {
                                if (seq != playSeq.get()) return;
                                if (st == 3) { // READY
                                    syncExoPosition();
                                    if (playerLoadingPill != null) playerLoadingPill.setVisibility(View.GONE);
                                    if (audioOnly || videoFirstFrameRendered) hidePosterAndSpinner();
                                } else if (st == 2) { // BUFFERING
                                    if (playerLoadingPill != null && isVideoPlayerOpen && !videoFirstFrameRendered) {
                                        playerLoadingPill.setVisibility(View.VISIBLE);
                                    }
                                } else if (st == 4) { // ENDED
                                    exoIsPlaying = false;
                                    if (isVideoPlayerOpen) {
                                        if (looping) {
                                            exoSeekTo(0L);
                                            setExoPlayWhenReady(true);
                                        } else if (shuffle) {
                                            playRandomRelated(a);
                                        } else {
                                            playNextVideo(a);
                                        }
                                    } else if (isMusicSessionActive) {
                                        stepMusicTrack(a, 1);
                                    }
                                }
                            }
                        });
                    } else if ("onIsPlayingChanged".equals(name) && args != null && args.length > 0) {
                        final boolean playing = Boolean.TRUE.equals(args[0]);
                        exoIsPlaying = playing;
                        if (playing) startedPlayback[0] = true;
                        UI.post(new Runnable() {
                            @Override public void run() {
                                if (seq != playSeq.get()) return;
                                if (playing && videoFrame != null && isVideoPlayerOpen) videoFrame.setKeepScreenOn(true);
                                else if (videoFrame != null) videoFrame.setKeepScreenOn(false);
                                if (playBtn != null) playBtn.setText(playing ? "\u275A\u275A" : "\u25B6");
                                if (musicPlayBtn != null) musicPlayBtn.setText(playing ? "\u275A\u275A" : "\u25B6");
                                if (playing && isVideoPlayerOpen && !videoFirstFrameRendered) {
                                    // Safety: if audio-only or surface rendered without first-frame callback
                                    UI.postDelayed(new Runnable() {
                                        @Override public void run() {
                                            if (seq == playSeq.get() && exoIsPlaying) hidePosterAndSpinner();
                                        }
                                    }, 350);
                                }
                            }
                        });
                    } else if ("onVideoSizeChanged".equals(name) && args != null && args.length > 0) {
                        try {
                            Object vs = args[0];
                            final int w = vs.getClass().getField("width").getInt(vs);
                            final int h = vs.getClass().getField("height").getInt(vs);
                            final float pr = vs.getClass().getField("pixelWidthHeightRatio").getFloat(vs);
                            if (w > 0 && h > 0) {
                                UI.post(new Runnable() {
                                    @Override public void run() {
                                        if (videoFrame != null && seq == playSeq.get()) {
                                            videoFrame.setVideoAspect((w * pr) / (float) h);
                                        }
                                    }
                                });
                            }
                        } catch (Throwable ignore) {}
                    } else if ("onPlayerError".equals(name)) {
                        android.util.Log.w(TAG, "Exo error: " + (args != null && args.length > 0 ? args[0] : ""));
                        attemptRecovery("player_error");
                    }
                    return defaultReturn(method);
                }
            });

            // Watchdog: if initial buffering stalls > 5.5s without becoming READY, try next fallback client cleanly
            UI.postDelayed(new Runnable() {
                @Override public void run() {
                    if (seq != playSeq.get() || exoPlayer != player || startedPlayback[0] || userPaused) return;
                    if (exoState != 3) {
                        android.util.Log.w(TAG, "Initial buffer stall watchdog fired for " + info.videoId);
                        try {
                            Object curInfo = activeInfoRef[0];
                            if (curInfo != null) {
                                NET_POOL.execute(new Runnable() {
                                    @Override public void run() {
                                        final StreamInfo nextInfo = resolveStreamInfo(activeInfoRef[0].videoId, failedClients);
                                        UI.post(new Runnable() {
                                            @Override public void run() {
                                                if (seq != playSeq.get() || exoPlayer != player || startedPlayback[0]) return;
                                                if (nextInfo != null) {
                                                    if (nextInfo.clientUsed != null) failedClients.add(nextInfo.clientUsed);
                                                    activeInfoRef[0] = nextInfo;
                                                    currentStream = nextInfo;
                                                    try {
                                                        Object src = buildPrimaryMediaSource(app, nextInfo, audioOnly, null);
                                                        if (src != null) {
                                                            clsExoPlayer.getMethod("setMediaSource", Class.forName("androidx.media3.exoplayer.source.MediaSource"))
                                                                    .invoke(player, src);
                                                            clsPlayer.getMethod("prepare").invoke(player);
                                                            clsPlayer.getMethod("setPlayWhenReady", boolean.class).invoke(player, !userPaused);
                                                        }
                                                    } catch (Throwable ignore) {}
                                                }
                                            }
                                        });
                                    }
                                });
                            }
                        } catch (Throwable ignore) {}
                    }
                }
            }, 5500L);

            clsPlayer.getMethod("addListener", listenerCls).invoke(player, listenerProxy);

            if (!audioOnly && videoFrame != null) {
                clsPlayer.getMethod("setVideoTextureView", TextureView.class).invoke(player, videoFrame.tv);
            }

            Object mediaSource = buildPrimaryMediaSource(app, info, audioOnly, null);
            if (mediaSource == null) {
                Toast.makeText(a, "No compatible media stream found", Toast.LENGTH_SHORT).show();
                return;
            }

            clsExoPlayer.getMethod("setMediaSource", Class.forName("androidx.media3.exoplayer.source.MediaSource"))
                    .invoke(player, mediaSource);
            clsPlayer.getMethod("setVolume", float.class).invoke(player, userMuted ? 0f : 1f);
            try { clsPlayer.getMethod("setPlaybackSpeed", float.class).invoke(player, audioOnly ? 1.0f : playbackSpeed); } catch (Throwable ignore) {}
            clsPlayer.getMethod("setPlayWhenReady", boolean.class).invoke(player, true);
            clsPlayer.getMethod("prepare").invoke(player);

            UI.removeCallbacks(PROGRESS_TICKER);
            UI.post(PROGRESS_TICKER);
        } catch (Throwable t) {
            android.util.Log.e(TAG, "startExoPlayback failed", t);
            Toast.makeText(a, "Player error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static void hidePosterAndSpinner() {
        if (playerLoadingPill != null) playerLoadingPill.setVisibility(View.GONE);
        if (posterView != null && posterView.getVisibility() == View.VISIBLE) {
            posterView.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
                @Override public void run() {
                    if (posterView != null) {
                        posterView.setVisibility(View.GONE);
                        posterView.setAlpha(1f);
                        posterView.setImageDrawable(null);
                    }
                }
            }).start();
        }
    }

    private static String uaForClient(String clientUsed) {
        if ("ANDROID".equals(clientUsed)) return ANDROID_UA;
        if ("IOS".equals(clientUsed)) return IOS_UA;
        if ("ANDROID_VR".equals(clientUsed)) return VR_UA;
        if ("VISIONOS".equals(clientUsed)) return VISION_UA;
        return STREAM_UA;
    }

    private static Object createHttpDataSourceFactory(String ua) throws Exception {
        Class<?> fCls = Class.forName("androidx.media3.datasource.DefaultHttpDataSource$Factory");
        Object fac = fCls.getConstructor().newInstance();
        fCls.getMethod("setUserAgent", String.class).invoke(fac, ua);
        fCls.getMethod("setAllowCrossProtocolRedirects", boolean.class).invoke(fac, true);
        fCls.getMethod("setConnectTimeoutMs", int.class).invoke(fac, 8000);
        fCls.getMethod("setReadTimeoutMs", int.class).invoke(fac, 15000);
        Map<String, String> hdrs = new HashMap<String, String>();
        hdrs.put("User-Agent", ua);
        if (VISION_UA.equals(ua) || STREAM_UA.equals(ua)) {
            hdrs.put("Origin", "https://www.youtube.com");
            hdrs.put("Referer", "https://www.youtube.com/");
        }
        fCls.getMethod("setDefaultRequestProperties", Map.class).invoke(fac, hdrs);
        return fac;
    }

    private static Object createMediaItem(String url) throws Exception {
        Class<?> miCls = Class.forName("androidx.media3.common.MediaItem$Builder");
        Object b = miCls.getConstructor().newInstance();
        miCls.getMethod("setUri", Uri.class).invoke(b, Uri.parse(url));
        return miCls.getMethod("build").invoke(b);
    }

    private static Object buildPrimaryMediaSource(Context app, StreamInfo info, boolean audioOnly, String forcedVideoUrl) throws Exception {
        String ua = uaForClient(info.clientUsed);
        Object dsf = createHttpDataSourceFactory(ua);
        Class<?> dsfIface = Class.forName("androidx.media3.datasource.DataSource$Factory");
        Class<?> miCls = Class.forName("androidx.media3.common.MediaItem");

        if (audioOnly) {
            String aud = info.audioUrl != null ? info.audioUrl : (info.combinedUrl != null ? info.combinedUrl : info.hlsUrl);
            if (aud == null) return null;
            if (aud.equals(info.hlsUrl)) return buildHlsSource(dsf, dsfIface, miCls, aud);
            return buildProgSource(dsf, dsfIface, miCls, aud);
        }

        if (info.isLive && info.hlsUrl != null) {
            return buildHlsSource(dsf, dsfIface, miCls, info.hlsUrl);
        }

        String vUrl = forcedVideoUrl != null ? forcedVideoUrl : info.videoUrl;
        if (vUrl != null && info.audioUrl != null) {
            Object vSrc = buildProgSource(dsf, dsfIface, miCls, vUrl);
            Object aSrc = buildProgSource(dsf, dsfIface, miCls, info.audioUrl);
            Object merged = buildMergingSource(vSrc, aSrc);
            if (merged != null) return merged;
        }
        if (info.combinedUrl != null) {
            return buildProgSource(dsf, dsfIface, miCls, info.combinedUrl);
        }
        if (info.hlsUrl != null) {
            return buildHlsSource(dsf, dsfIface, miCls, info.hlsUrl);
        }
        String direct = vUrl != null ? vUrl : info.audioUrl;
        if (direct == null) return null;
        return buildProgSource(dsf, dsfIface, miCls, direct);
    }

    private static Object buildFallbackMediaSource(Context app, StreamInfo info, boolean audioOnly) throws Exception {
        Object dsf = createHttpDataSourceFactory(uaForClient(info.clientUsed));
        Class<?> dsfIface = Class.forName("androidx.media3.datasource.DataSource$Factory");
        Class<?> miCls = Class.forName("androidx.media3.common.MediaItem");
        if (info.combinedUrl != null) {
            return buildProgSource(dsf, dsfIface, miCls, info.combinedUrl);
        }
        if (info.hlsUrl != null) {
            return buildHlsSource(dsf, dsfIface, miCls, info.hlsUrl);
        }
        return null;
    }

    private static Object buildHlsSource(Object dsf, Class<?> dsfIface, Class<?> miCls, String url) throws Exception {
        Class<?> hlsCls = Class.forName("androidx.media3.exoplayer.hls.HlsMediaSource$Factory");
        Object fac = hlsCls.getConstructor(dsfIface).newInstance(dsf);
        try { hlsCls.getMethod("setAllowChunklessPreparation", boolean.class).invoke(fac, true); } catch (Throwable ignore) {}
        return hlsCls.getMethod("createMediaSource", miCls).invoke(fac, createMediaItem(url));
    }

    private static Object buildProgSource(Object dsf, Class<?> dsfIface, Class<?> miCls, String url) throws Exception {
        Class<?> pCls = Class.forName("androidx.media3.exoplayer.source.ProgressiveMediaSource$Factory");
        Object fac = pCls.getConstructor(dsfIface).newInstance(dsf);
        return pCls.getMethod("createMediaSource", miCls).invoke(fac, createMediaItem(url));
    }

    private static Object buildMergingSource(Object vSrc, Object aSrc) {
        try {
            Class<?> msCls = Class.forName("androidx.media3.exoplayer.source.MediaSource");
            Class<?> mmsCls = Class.forName("androidx.media3.exoplayer.source.MergingMediaSource");
            Object arr = java.lang.reflect.Array.newInstance(msCls, 2);
            java.lang.reflect.Array.set(arr, 0, vSrc);
            java.lang.reflect.Array.set(arr, 1, aSrc);
            for (Constructor<?> ctor : mmsCls.getConstructors()) {
                Class<?>[] pt = ctor.getParameterTypes();
                if (pt.length == 1 && pt[0].isArray()) {
                    return ctor.newInstance(arr);
                }
                if (pt.length == 2 && pt[0] == boolean.class && pt[1].isArray()) {
                    return ctor.newInstance(Boolean.TRUE, arr);
                }
            }
        } catch (Throwable t) {
            android.util.Log.w(TAG, "MergingMediaSource fallback: " + t.getMessage());
        }
        return null;
    }

    private static Object defaultReturn(Method m) {
        Class<?> r = m.getReturnType();
        if (r == boolean.class) return Boolean.FALSE;
        if (r == int.class) return 0;
        if (r == long.class) return 0L;
        if (r == float.class) return 0f;
        return null;
    }

    private static void syncExoPosition() {
        Object p = exoPlayer;
        if (p == null || clsPlayer == null) return;
        try {
            long pos = (Long) clsPlayer.getMethod("getCurrentPosition").invoke(p);
            long dur = (Long) clsPlayer.getMethod("getDuration").invoke(p);
            boolean playing = Boolean.TRUE.equals(clsPlayer.getMethod("isPlaying").invoke(p));
            if (pos >= 0) exoPositionMs = pos;
            if (dur > 0 && dur < 86_400_000L * 7L) exoDurationMs = dur;
            exoIsPlaying = playing;
        } catch (Throwable ignore) {}
    }

    private static void setExoPlayWhenReady(boolean play) {
        userPaused = !play;
        Object p = exoPlayer;
        if (p == null || clsPlayer == null) return;
        try {
            clsPlayer.getMethod("setPlayWhenReady", boolean.class).invoke(p, play);
            exoIsPlaying = play;
        } catch (Throwable ignore) {}
    }

    private static void exoSeekTo(long ms) {
        Object p = exoPlayer;
        if (p == null || clsPlayer == null) return;
        try {
            long clamped = exoDurationMs > 0 ? Math.max(0L, Math.min(exoDurationMs, ms)) : Math.max(0L, ms);
            clsPlayer.getMethod("seekTo", long.class).invoke(p, clamped);
            exoPositionMs = clamped;
        } catch (Throwable ignore) {}
    }

    private static void releaseExo() {
        final Object p = exoPlayer;
        exoPlayer = null;
        exoIsPlaying = false;
        exoState = 1;
        exoDurationMs = 0L;
        exoPositionMs = 0L;
        if (p == null) return;
        Runnable doRelease = new Runnable() {
            @Override public void run() {
                try {
                    if (clsPlayer != null) {
                        if (videoFrame != null) {
                            try { clsPlayer.getMethod("clearVideoTextureView", TextureView.class).invoke(p, videoFrame.tv); } catch (Throwable ignore) {}
                        }
                        try { clsPlayer.getMethod("stop").invoke(p); } catch (Throwable ignore) {}
                        try { clsPlayer.getMethod("clearMediaItems").invoke(p); } catch (Throwable ignore) {}
                        clsPlayer.getMethod("release").invoke(p);
                    }
                } catch (Throwable ignore) {}
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) doRelease.run();
        else UI.post(doRelease);
    }

    // -------------------------------------------------------------------------
    // Fullscreen Banana-Style HUD & Gestures
    // -------------------------------------------------------------------------
    private static void buildPlayerOverlay(final Activity a, float dp) {
        playerOverlay = new FrameLayout(a);
        playerOverlay.setBackgroundColor(Color.BLACK);
        playerOverlay.setVisibility(View.GONE);
        playerOverlay.setClickable(true);

        videoFrame = new VideoFrame(a);
        videoFrame.setFitMode(fitMode);
        playerOverlay.addView(videoFrame, new FrameLayout.LayoutParams(-1, -1));

        posterView = new ImageView(a);
        posterView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        posterView.setBackgroundColor(Color.BLACK);
        posterView.setVisibility(View.GONE);
        playerOverlay.addView(posterView, new FrameLayout.LayoutParams(-1, -1));

        playerLoadingPill = new LinearLayout(a);
        playerLoadingPill.setOrientation(LinearLayout.HORIZONTAL);
        playerLoadingPill.setGravity(Gravity.CENTER_VERTICAL);
        playerLoadingPill.setBackground(makeJewelGlassDrawable(22f * dp, 0xe40f172a, 0xf2070b14, 0x6638bdf8, 1.1f * dp));
        playerLoadingPill.setElevation(8f * dp);
        playerLoadingPill.setPadding(Math.round(16 * dp), Math.round(9 * dp), Math.round(18 * dp), Math.round(9 * dp));
        ProgressBar pb = new ProgressBar(a);
        pb.setIndeterminateTintList(ColorStateList.valueOf(0xff38bdf8));
        int pbs = Math.round(20 * dp);
        playerLoadingPill.addView(pb, new LinearLayout.LayoutParams(pbs, pbs));
        playerLoadingText = new TextView(a);
        playerLoadingText.setText("Starting HD stream...");
        playerLoadingText.setTextColor(Color.WHITE);
        playerLoadingText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        playerLoadingText.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams ltp = new LinearLayout.LayoutParams(-2, -2);
        ltp.leftMargin = Math.round(10 * dp);
        playerLoadingPill.addView(playerLoadingText, ltp);
        playerLoadingPill.setVisibility(View.GONE);
        playerOverlay.addView(playerLoadingPill, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        attachBananaControls(a, dp);
        layer.addView(playerOverlay, new FrameLayout.LayoutParams(-1, -1));
    }

    private static void attachBananaControls(final Activity a, final float dp) {
        mediaRemoteView = new GestureFrameLayout(a);
        mediaRemoteView.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));

        FrameLayout controls = new FrameLayout(a);

        // Top Bar
        topBar = new LinearLayout(a);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Math.round(24 * dp), Math.round(16 * dp), Math.round(24 * dp), Math.round(12 * dp));
        topBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x99000000, 0x00000000}));

        TextView backBtn = makeHudIconBtn(a, "\u2190");
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeVideoOverlay(a, false); }
        });
        topBar.addView(backBtn);

        titleText = new TextView(a);
        titleText.setTextColor(Color.WHITE);
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        titleText.setSingleLine(true);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        titleText.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), 0);
        topBar.addView(titleText, new LinearLayout.LayoutParams(0, -2, 1f));

        controls.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Center controls (Prev, Play/Pause, Next)
        centerControls = new LinearLayout(a);
        centerControls.setOrientation(LinearLayout.HORIZONTAL);
        centerControls.setGravity(Gravity.CENTER);

        TextView rewBtn = makeHudIconBtn(a, "\u23EA");
        rewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPreviousVideo(a); resetAutoHide(); }
        });
        centerControls.addView(rewBtn);

        View sp1 = new View(a);
        centerControls.addView(sp1, new LinearLayout.LayoutParams(Math.round(24 * dp), 1));

        playBtn = makeHudIconBtn(a, "\u275A\u275A");
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); resetAutoHide(); }
        });
        centerControls.addView(playBtn);

        View sp2 = new View(a);
        centerControls.addView(sp2, new LinearLayout.LayoutParams(Math.round(24 * dp), 1));

        TextView fwdBtn = makeHudIconBtn(a, "\u23E9");
        fwdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (shuffle) playRandomRelated(a); else playNextVideo(a);
                resetAutoHide();
            }
        });
        centerControls.addView(fwdBtn);

        // Bottom Bar + Up Next Row
        LinearLayout bottomCol = new LinearLayout(a);
        bottomCol.setOrientation(LinearLayout.VERTICAL);

        relatedScroll = new HorizontalScrollView(a);
        relatedScroll.setHorizontalScrollBarEnabled(false);
        relatedScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        relatedRow = new LinearLayout(a);
        relatedRow.setOrientation(LinearLayout.HORIZONTAL);
        relatedRow.setPadding(Math.round(24 * dp), Math.round(6 * dp), Math.round(24 * dp), Math.round(6 * dp));
        relatedScroll.addView(relatedRow);
        relatedScroll.setVisibility(View.GONE);
        bottomCol.addView(relatedScroll, new LinearLayout.LayoutParams(-1, -2));

        bottomBar = new LinearLayout(a);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(Math.round(24 * dp), Math.round(12 * dp), Math.round(24 * dp), Math.round(16 * dp));
        bottomBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xb0000000, 0x00000000}));

        LinearLayout seekRow = new LinearLayout(a);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);

        timeSeekBar = new SeekBar(a);
        timeSeekBar.setMax(1000);
        try {
            timeSeekBar.setProgressTintList(ColorStateList.valueOf(0xffffc107));
            timeSeekBar.setThumbTintList(ColorStateList.valueOf(0xffffc107));
        } catch (Throwable ignore) {}
        timeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && exoDurationMs > 0 && timeText != null) {
                    long target = (progress * exoDurationMs) / 1000L;
                    timeText.setText(formatMs(target) + " / " + formatMs(exoDurationMs));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                isTrackingVideoSeek = true;
                UI.removeCallbacks(AUTO_HIDE_CONTROLS);
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                isTrackingVideoSeek = false;
                if (exoDurationMs > 0) {
                    exoSeekTo((seekBar.getProgress() * exoDurationMs) / 1000L);
                }
                resetAutoHide();
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(0, -2, 1f);
        seekLp.rightMargin = Math.round(12 * dp);
        seekRow.addView(timeSeekBar, seekLp);

        timeText = new TextView(a);
        timeText.setTextColor(Color.WHITE);
        timeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        timeText.setTypeface(Typeface.MONOSPACE);
        timeText.setText("00:00 / 00:00");
        seekRow.addView(timeText);

        bottomBar.addView(seekRow, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout btnRow = new FrameLayout(a);
        LinearLayout leftGroup = new LinearLayout(a);
        leftGroup.setOrientation(LinearLayout.HORIZONTAL);
        leftGroup.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout rightGroup = new LinearLayout(a);
        rightGroup.setOrientation(LinearLayout.HORIZONTAL);
        rightGroup.setGravity(Gravity.CENTER_VERTICAL);

        muteBtn = makeHudIconBtn(a, userMuted ? "\uD83D\uDD07" : "\uD83D\uDD0A");
        muteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); resetAutoHide(); }
        });
        leftGroup.addView(muteBtn);

        loopBtn = makeHudIconBtn(a, "\u27F2");
        loopBtn.setSelected(looping);
        refreshHudBtnBg(loopBtn);
        loopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                looping = !looping;
                if (looping) { shuffle = false; if (shufBtn != null) { shufBtn.setSelected(false); refreshHudBtnBg(shufBtn); } }
                loopBtn.setSelected(looping);
                refreshHudBtnBg(loopBtn);
                flash(looping ? "Repeat ON" : "Repeat OFF");
                resetAutoHide();
            }
        });
        leftGroup.addView(loopBtn);

        shufBtn = makeHudIconBtn(a, "\u292E");
        shufBtn.setSelected(shuffle);
        refreshHudBtnBg(shufBtn);
        shufBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                shuffle = !shuffle;
                if (shuffle) { looping = false; if (loopBtn != null) { loopBtn.setSelected(false); refreshHudBtnBg(loopBtn); } }
                shufBtn.setSelected(shuffle);
                refreshHudBtnBg(shufBtn);
                flash(shuffle ? "Shuffle ON" : "Shuffle OFF");
                resetAutoHide();
            }
        });
        leftGroup.addView(shufBtn);

        final TextView relBtn = makeHudIconBtn(a, "\u2630");
        relBtn.setSelected(showRelated);
        refreshHudBtnBg(relBtn);
        relBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showRelated = !showRelated;
                relBtn.setSelected(showRelated);
                refreshHudBtnBg(relBtn);
                if (relatedScroll != null) {
                    relatedScroll.setVisibility(showRelated && relatedRow != null && relatedRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
                }
                flash(showRelated ? "Up Next" : "Up Next Hidden");
                resetAutoHide();
            }
        });
        leftGroup.addView(relBtn);

        speedBtn = makeHudIconBtn(a, playbackSpeed + "x");
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleSpeed(); resetAutoHide(); }
        });
        leftGroup.addView(speedBtn);

        hdBtn = makeHudIconBtn(a, "HD");
        hdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showQualityPicker(a); resetAutoHide(); }
        });
        leftGroup.addView(hdBtn);

        TextView pipBtn = makeHudIconBtn(a, "PIP");
        pipBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (Build.VERSION.SDK_INT >= 26) {
                        a.enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder()
                                .setAspectRatio(new android.util.Rational(16, 9)).build());
                    }
                } catch (Throwable t) {
                    flash("PiP unavailable");
                }
            }
        });
        rightGroup.addView(pipBtn);

        TextView rotBtn = makeHudIconBtn(a, "\u27F3");
        rotBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int o = a.getResources().getConfiguration().orientation;
                int next = o == Configuration.ORIENTATION_LANDSCAPE
                        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
                ClaudeYt.portraitRequested = (next == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                a.setRequestedOrientation(next);
                resetAutoHide();
            }
        });
        rightGroup.addView(rotBtn);

        fitBtn = makeHudIconBtn(a, fitLabel());
        fitBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleFit(); resetAutoHide(); }
        });
        rightGroup.addView(fitBtn);

        lockBtn = makeHudIconBtn(a, "\uD83D\uDD13");
        lockBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleLock(); }
        });
        rightGroup.addView(lockBtn);

        lockHide = new View[]{seekRow, leftGroup, centerControls, pipBtn, rotBtn, fitBtn, relatedScroll};

        btnRow.addView(leftGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL));
        btnRow.addView(centerControls, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        btnRow.addView(rightGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-1, -2);
        brLp.topMargin = Math.round(6 * dp);
        bottomBar.addView(btnRow, brLp);
        bottomCol.addView(bottomBar, new LinearLayout.LayoutParams(-1, -2));

        controls.addView(bottomCol, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        mediaRemoteView.addView(controls, new FrameLayout.LayoutParams(-1, -1));

        seekHud = new TextView(a);
        seekHud.setTextColor(Color.WHITE);
        seekHud.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        seekHud.setTypeface(Typeface.DEFAULT_BOLD);
        seekHud.setGravity(Gravity.CENTER);
        seekHud.setShadowLayer(12f, 0f, 2f, 0xdd000000);
        seekHud.setBackground(makeJewelGlassDrawable(18f * dp, 0xe40f172a, 0xf2070b14, 0x6638bdf8, 1.1f * dp));
        seekHud.setElevation(8f * dp);
        seekHud.setPadding(Math.round(22 * dp), Math.round(10 * dp), Math.round(22 * dp), Math.round(10 * dp));
        seekHud.setVisibility(View.GONE);
        mediaRemoteView.addView(seekHud, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        playerOverlay.addView(mediaRemoteView, new FrameLayout.LayoutParams(-1, -1));
    }

    private static final class GestureFrameLayout extends FrameLayout {
        private final Activity activity;
        private final GestureDetector gd;
        private float downX, downY, lastY;
        private boolean isDragging = false;
        private boolean downInControls = false;
        private int dragType = 0; // 1=brightness, 2=volume, 3=horizontal scrub
        private long scrubStartMs = 0L;
        private long scrubTargetMs = 0L;

        GestureFrameLayout(final Activity a) {
            super(a);
            this.activity = a;
            this.gd = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    setControlsVisible(!isControlsVisible);
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (isLocked) return true;
                    int w = getWidth();
                    if (w > 0) {
                        if (e.getX() < w * 0.45f) {
                            seekDelta(-10_000L);
                            flash("\u23EA -10s");
                        } else if (e.getX() > w * 0.55f) {
                            seekDelta(10_000L);
                            flash("+10s \u23E9");
                        } else {
                            togglePlayPause();
                        }
                    }
                    return true;
                }
            });
        }

        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (isLocked) {
                if (act == MotionEvent.ACTION_DOWN && isPointInside(lockBtn, ev.getRawX(), ev.getRawY())) {
                    return super.dispatchTouchEvent(ev);
                }
                if (lockBtn != null && lockBtn.isPressed()) return super.dispatchTouchEvent(ev);
                if (act == MotionEvent.ACTION_UP) setControlsVisible(!isControlsVisible);
                return true;
            }
            int w = getWidth(), h = getHeight();
            if (act == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                lastY = downY;
                isDragging = false;
                dragType = 0;
                scrubStartMs = exoPositionMs;
                scrubTargetMs = scrubStartMs;
                float rx = ev.getRawX(), ry = ev.getRawY();
                downInControls = isControlsVisible && (isPointInside(topBar, rx, ry)
                        || isPointInside(centerControls, rx, ry)
                        || isPointInside(bottomBar, rx, ry)
                        || isPointInside(relatedScroll, rx, ry));
                UI.removeCallbacks(AUTO_HIDE_CONTROLS);
            }
            if (downInControls && act == MotionEvent.ACTION_MOVE && isPointInside(relatedScroll, ev.getRawX(), ev.getRawY())) {
                if (Math.abs(ev.getY() - downY) > 30 && Math.abs(ev.getY() - downY) > Math.abs(ev.getX() - downX)) {
                    MotionEvent c = MotionEvent.obtain(ev);
                    c.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c);
                    c.recycle();
                    downInControls = false;
                }
            }
            if (downInControls) {
                boolean r = super.dispatchTouchEvent(ev);
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) resetAutoHide();
                return r;
            }
            gd.onTouchEvent(ev);
            if (w <= 0 || h <= 0) return true;
            AudioManager am = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
            int maxVol = am != null ? am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 15;

            switch (act) {
                case MotionEvent.ACTION_MOVE: {
                    float ddx = ev.getX() - downX;
                    float ddy = ev.getY() - downY;
                    if (!isDragging && (Math.abs(ddx) > 28 || Math.abs(ddy) > 28)) {
                        isDragging = true;
                        dragType = Math.abs(ddy) > Math.abs(ddx) ? (downX < w * 0.5f ? 1 : 2) : 3;
                        lastY = ev.getY();
                    }
                    if (!isDragging) return true;
                    if (dragType == 1) {
                        float step = (lastY - ev.getY()) / (float) h;
                        Window win = activity.getWindow();
                        WindowManager.LayoutParams lp = win.getAttributes();
                        float curB = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                        float newB = Math.max(0.01f, Math.min(1.0f, curB + step * 1.5f));
                        lp.screenBrightness = newB;
                        win.setAttributes(lp);
                        lastY = ev.getY();
                        try {
                            ViewGroup hudHost = playerOverlay != null ? playerOverlay : (ViewGroup) activity.getWindow().getDecorView();
                            ClaudeSidePill.show(hudHost, true, newB);
                        } catch (Throwable ignore) {}
                    } else if (dragType == 2 && am != null) {
                        float step = (lastY - ev.getY()) / (float) h;
                        int delta = (int) (step * maxVol * 1.5f);
                        if (delta != 0) {
                            int newV = Math.max(0, Math.min(maxVol, am.getStreamVolume(AudioManager.STREAM_MUSIC) + delta));
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, newV, 0);
                            lastY = ev.getY();
                            try {
                                ViewGroup hudHost = playerOverlay != null ? playerOverlay : (ViewGroup) activity.getWindow().getDecorView();
                                ClaudeSidePill.show(hudHost, false, newV / (float) maxVol);
                            } catch (Throwable ignore) {}
                        }
                    } else if (dragType == 3 && seekHud != null) {
                        long dur = exoDurationMs > 0 ? exoDurationMs : 120_000L;
                        long deltaMs = (long) ((ddx / (float) w) * Math.min(dur, 180_000L));
                        scrubTargetMs = Math.max(0L, Math.min(dur, scrubStartMs + deltaMs));
                        long secDiff = (scrubTargetMs - scrubStartMs) / 1000L;
                        String sign = secDiff >= 0 ? "+" : "-";
                        seekHud.setText(sign + formatSec(Math.abs(secDiff)) + "  (" + formatMs(scrubTargetMs) + " / " + formatMs(dur) + ")");
                        seekHud.setVisibility(View.VISIBLE);
                        seekHud.setAlpha(1f);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (isDragging) {
                        if (dragType == 3 && act == MotionEvent.ACTION_UP && exoDurationMs > 0) {
                            exoSeekTo(scrubTargetMs);
                            updateVideoTimeUi();
                        }
                        isDragging = false;
                        dragType = 0;
                        UI.removeCallbacks(HIDE_FLASH);
                        UI.postDelayed(HIDE_FLASH, 600);
                    }
                    resetAutoHide();
                    return true;
            }
            return true;
        }
    }

    private static boolean isPointInside(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + v.getWidth() && rawY >= loc[1] && rawY <= loc[1] + v.getHeight();
    }

    private static void setControlsVisible(boolean visible) {
        // owner 2026-12-11: when locked only the unlock button may stay on screen; taps must never
        // hide the bottom bar (that used to make the unlock button disappear).
        if (isLocked) {
            isControlsVisible = true;
            if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);
            if (lockBtn != null) lockBtn.setVisibility(View.VISIBLE);
            if (relatedScroll != null) relatedScroll.setVisibility(View.GONE);
            return;
        }
        boolean wasVisible = isControlsVisible;
        isControlsVisible = visible;
        int vis = visible ? View.VISIBLE : View.GONE;
        if (topBar != null) topBar.setVisibility(vis);
        if (centerControls != null) centerControls.setVisibility(vis);
        if (bottomBar != null) bottomBar.setVisibility(vis);
        if (relatedScroll != null) {
            relatedScroll.setVisibility(showRelated && visible && relatedRow != null && relatedRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        }
        if (visible) {
            if (!wasVisible) {
                final View focusTarget = isLocked ? lockBtn : playBtn;
                if (focusTarget != null) {
                    focusTarget.post(new Runnable() {
                        @Override public void run() {
                            if (isVideoPlayerOpen && isControlsVisible && focusTarget.isAttachedToWindow()) {
                                focusTarget.requestFocus();
                            }
                        }
                    });
                }
            }
            resetAutoHide();
        } else if (mediaRemoteView != null) {
            mediaRemoteView.setFocusable(true);
            mediaRemoteView.requestFocus();
        }
    }

    private static void resetAutoHide() {
        UI.removeCallbacks(AUTO_HIDE_CONTROLS);
        if (isVideoPlayerOpen && isControlsVisible && !isTrackingVideoSeek) {
            UI.postDelayed(AUTO_HIDE_CONTROLS, 5000);
        }
    }

    private static void toggleLock() {
        isLocked = !isLocked;
        if (lockBtn != null) lockBtn.setText(isLocked ? "\uD83D\uDD12" : "\uD83D\uDD13");
        int vis = isLocked ? View.INVISIBLE : View.VISIBLE;
        for (View hv : lockHide) if (hv != null && hv != relatedScroll) hv.setVisibility(vis);
        if (relatedScroll != null && isLocked) relatedScroll.setVisibility(View.GONE);
        if (topBar != null) topBar.setVisibility(isLocked ? View.GONE : View.VISIBLE);
        if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);
        isControlsVisible = true;
        resetAutoHide();
    }

    private static void togglePlayPause() {
        boolean nextPlay = !exoIsPlaying;
        setExoPlayWhenReady(nextPlay);
        if (playBtn != null) playBtn.setText(nextPlay ? "\u275A\u275A" : "\u25B6");
        if (musicPlayBtn != null) musicPlayBtn.setText(nextPlay ? "\u275A\u275A" : "\u25B6");
        if (isVideoPlayerOpen) flash(nextPlay ? "\u25B6 Play" : "\u275A\u275A Pause");
    }

    private static void toggleMute() {
        userMuted = !userMuted;
        if (muteBtn != null) muteBtn.setText(userMuted ? "\uD83D\uDD07" : "\uD83D\uDD0A");
        flash(userMuted ? "Muted" : "Sound on");
        if (exoPlayer != null && clsPlayer != null) {
            try { clsPlayer.getMethod("setVolume", float.class).invoke(exoPlayer, userMuted ? 0f : 1f); } catch (Throwable ignore) {}
        }
    }

    private static void seekDelta(long deltaMs) {
        syncExoPosition();
        exoSeekTo(exoPositionMs + deltaMs);
        updateVideoTimeUi();
        resetAutoHide();
    }

    private static void cycleSpeed() {
        float[] speeds = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        int next = 2;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - playbackSpeed) < 0.05f) {
                next = (i + 1) % speeds.length;
                break;
            }
        }
        setSpeed(speeds[next]);
    }

    public static void setSpeed(float speed) {
        playbackSpeed = speed;
        if (speedBtn != null) speedBtn.setText(playbackSpeed + "x");
        if (isVideoPlayerOpen) flash(playbackSpeed + "\u00D7");
        if (exoPlayer != null && clsPlayer != null && !isMusicSessionActive) {
            try { clsPlayer.getMethod("setPlaybackSpeed", float.class).invoke(exoPlayer, playbackSpeed); } catch (Throwable ignore) {}
        }
    }

    public static void setStretch(boolean stretch) {
        fitMode = stretch ? 2 : 0;
        applyFitMode();
    }

    private static void cycleFit() {
        fitMode = (fitMode + 1) % 5;
        applyFitMode();
    }

    private static String fitLabel() {
        return fitMode == 0 ? "Fit" : fitMode == 1 ? "Fill" : fitMode == 2 ? "Stretch" : fitMode == 3 ? "Zoom" : "Zoom+";
    }

    private static void applyFitMode() {
        String lbl = fitLabel();
        if (fitBtn != null) fitBtn.setText(lbl);
        if (videoFrame != null) videoFrame.setFitMode(fitMode);
        if (isVideoPlayerOpen) flash(lbl);
    }

    private static void showQualityPicker(final Activity a) {
        if (currentStream == null || currentStream.qualities == null || currentStream.qualities.isEmpty()) {
            flash("Auto HD");
            return;
        }
        final List<QualityOption> qs = currentStream.qualities;
        String[] labels = new String[qs.size()];
        for (int i = 0; i < qs.size(); i++) labels[i] = qs.get(i).label;
        try {
            AlertDialog dlg = new AlertDialog.Builder(a)
                    .setTitle("Video Quality")
                    .setItems(labels, new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int which) {
                            QualityOption pick = qs.get(which);
                            switchVideoQuality(a, pick);
                        }
                    })
                    .create();
            ClaudeHome.attachTvSettingsKey(dlg, a);
            dlg.show();
        } catch (Throwable ignore) {}
    }

    private static void switchVideoQuality(Activity a, QualityOption pick) {
        if (exoPlayer == null || currentStream == null || pick == null) return;
        try {
            syncExoPosition();
            long resumePos = exoPositionMs;
            Object src = buildPrimaryMediaSource(a.getApplicationContext(), currentStream, false, pick.url);
            if (src != null) {
                clsExoPlayer.getMethod("setMediaSource", Class.forName("androidx.media3.exoplayer.source.MediaSource"))
                        .invoke(exoPlayer, src);
                clsPlayer.getMethod("prepare").invoke(exoPlayer);
                if (resumePos > 0) clsPlayer.getMethod("seekTo", long.class).invoke(exoPlayer, resumePos);
                clsPlayer.getMethod("setPlayWhenReady", boolean.class).invoke(exoPlayer, !userPaused);
                flash("Quality " + pick.label);
            }
        } catch (Throwable t) {
            flash("Quality switch failed");
        }
    }

    private static void updateVideoTimeUi() {
        if (timeText == null || isTrackingVideoSeek) return;
        if (exoDurationMs > 0) {
            timeText.setText(formatMs(exoPositionMs) + " / " + formatMs(exoDurationMs));
            if (timeSeekBar != null) {
                int p = (int) Math.max(0L, Math.min(1000L, (exoPositionMs * 1000L) / exoDurationMs));
                timeSeekBar.setProgress(p);
            }
        } else {
            timeText.setText(currentStream != null && currentStream.isLive ? "LIVE" : "00:00 / 00:00");
            if (timeSeekBar != null) timeSeekBar.setProgress(0);
        }
    }

    private static void updateRelatedRow(final Activity a, List<VideoItem> list) {
        relatedList.clear();
        if (list != null) relatedList.addAll(list);
        if (relatedRow == null) return;
        relatedRow.removeAllViews();
        float dp = a.getResources().getDisplayMetrics().density;
        int cw = Math.round(190 * dp), ch = Math.round(106 * dp);
        int cap = Math.min(20, relatedList.size());
        for (int i = 0; i < cap; i++) {
            final VideoItem it = relatedList.get(i);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(makeJewelGlassDrawable(12f * dp, 0xd4141c2c, 0xeb0a0e18, 0x551e293b, 1f * dp));
            card.setPadding(Math.round(5 * dp), Math.round(5 * dp), Math.round(5 * dp), Math.round(7 * dp));

            ImageView img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(0x44000000);
            card.addView(img, new LinearLayout.LayoutParams(cw, ch));
            ThumbCache.load(a, it.videoId, it.thumbnailUrl, img, "rel:" + it.videoId);

            TextView tv = new TextView(a);
            tv.setText(it.title);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tv.setMaxLines(2);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp), 0);
            card.addView(tv, new LinearLayout.LayoutParams(cw, -2));

            final float cardDp = dp;
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    v.setBackground(hasFocus
                            ? makeJewelGlassDrawable(12f * cardDp, 0xe60ea5e9, 0xe61d4ed8, 0xff38bdf8, 1.8f * cardDp)
                            : makeJewelGlassDrawable(12f * cardDp, 0xd4141c2c, 0xeb0a0e18, 0x551e293b, 1f * cardDp));
                }
            });
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playVideoInFullscreen(a, it, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Math.round(12 * dp);
            relatedRow.addView(card, lp);
        }
        if (relatedScroll != null) {
            relatedScroll.setVisibility(showRelated && isControlsVisible && !isLocked && relatedRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private static void playNextVideo(Activity a) {
        VideoItem pick = null;
        for (VideoItem it : relatedList) {
            if (!playedIds.contains(it.videoId)) {
                pick = it;
                break;
            }
        }
        if (pick == null && !relatedList.isEmpty()) pick = relatedList.get(0);
        if (pick == null && !currentFeedItems.isEmpty()) {
            for (VideoItem it : currentFeedItems) {
                if (!playedIds.contains(it.videoId)) {
                    pick = it;
                    break;
                }
            }
        }
        if (pick != null) playVideoInFullscreen(a, pick, true);
        else flash("No next video");
    }

    private static void playRandomRelated(Activity a) {
        List<VideoItem> pool = new ArrayList<VideoItem>();
        for (VideoItem it : relatedList) {
            if (!playedIds.contains(it.videoId)) pool.add(it);
        }
        if (pool.isEmpty()) pool.addAll(relatedList);
        if (!pool.isEmpty()) {
            playVideoInFullscreen(a, pool.get(new Random().nextInt(pool.size())), true);
        } else {
            playNextVideo(a);
        }
    }

    private static void playPreviousVideo(Activity a) {
        if (!videoHistory.isEmpty()) {
            playVideoInFullscreen(a, videoHistory.remove(videoHistory.size() - 1), false);
        } else {
            flash("No previous video");
        }
    }

    private static void flash(String msg) {
        if (seekHud == null) return;
        seekHud.setText(msg);
        if (seekHud.getVisibility() != View.VISIBLE) {
            seekHud.setAlpha(0f);
            seekHud.setVisibility(View.VISIBLE);
        }
        seekHud.animate().cancel();
        seekHud.animate().alpha(1f).setDuration(140).start();
        UI.removeCallbacks(HIDE_FLASH);
        UI.postDelayed(HIDE_FLASH, 1100);
    }

    private static void refreshHudBtnBg(View v) {
        if (v == null) return;
        float dp = v.getResources().getDisplayMetrics().density;
        boolean hasFocus = v.isFocused();
        boolean sel = v.isSelected();
        v.setBackground(hasFocus
                ? makeJewelGlassDrawable(16f * dp, 0xff0ea5e9, 0xff1d4ed8, 0xff38bdf8, 1.8f * dp)
                : sel
                ? makeJewelGlassDrawable(16f * dp, 0xeb0284c7, 0xeb1d4ed8, 0xaa38bdf8, 1.2f * dp)
                : makeJewelGlassDrawable(16f * dp, 0xc0162033, 0xd80b111e, 0x55334155, 1f * dp));
    }

    private static TextView makeHudIconBtn(Context c, String text) {
        final float dp = c.getResources().getDisplayMetrics().density;
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, text.length() <= 2 ? 17f : 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Math.round(12 * dp), Math.round(6 * dp), Math.round(12 * dp), Math.round(6 * dp));
        tv.setBackground(makeJewelGlassDrawable(16f * dp, 0xc0162033, 0xd80b111e, 0x55334155, 1f * dp));
        tv.setElevation(4f * dp);
        tv.setShadowLayer(4f * dp, 0f, 1f * dp, 0xbb000000);
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                refreshHudBtnBg(v);
                v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(90).start();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Math.round(6 * dp);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static String formatMs(long ms) {
        if (ms < 0) ms = 0;
        return formatSec(ms / 1000L);
    }

    private static String formatSec(long total) {
        if (total < 0) total = 0;
        long h = total / 3600L;
        long m = (total % 3600L) / 60L;
        long s = total % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static void hideKeyboard(Activity a, View v) {
        try {
            InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignore) {}
    }

    // -------------------------------------------------------------------------
    // Remote Keys, Back & Lifecycle
    // -------------------------------------------------------------------------
    public static boolean handleRemoteKey(Activity a, KeyEvent e) {
        if (!showing()) return false;
        int code = e.getKeyCode();
        int action = e.getAction();
        if (isVideoPlayerOpen) {
            boolean playerKey = code == KeyEvent.KEYCODE_MENU
                    || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
                    || code == KeyEvent.KEYCODE_MEDIA_PAUSE || code == KeyEvent.KEYCODE_SPACE
                    || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND
                    || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    || code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_CHANNEL_UP
                    || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == KeyEvent.KEYCODE_CHANNEL_DOWN
                    || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
            if (!playerKey) return false;
            boolean isDpadOrOk = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                    || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (isLocked && isDpadOrOk) {
                if (!isControlsVisible) {
                    if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) setControlsVisible(true);
                    return true;
                }
                if (lockBtn != null && !lockBtn.isFocused()) {
                    if (action == KeyEvent.ACTION_DOWN) lockBtn.requestFocus();
                    resetAutoHide();
                    return true;
                }
                resetAutoHide();
                return false;
            }
            if (!isLocked && isControlsVisible && isDpadOrOk) {
                resetAutoHide();
                View curFocus = playerOverlay != null ? playerOverlay.findFocus() : null;
                if (curFocus != null && curFocus != playerOverlay && curFocus != mediaRemoteView) {
                    return false; // allow TV D-Pad navigation and OK clicks across HUD buttons, SeekBar, and Up Next
                }
                if (action == KeyEvent.ACTION_DOWN && playBtn != null) playBtn.requestFocus();
                return true;
            }
            if (action != KeyEvent.ACTION_DOWN) return true;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND) {
                seekDelta(-10_000L);
                flash("\u23EA -10s");
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                seekDelta(10_000L);
                flash("+10s \u23E9");
                return true;
            }
            if (e.getRepeatCount() == 0) {
                if (code == KeyEvent.KEYCODE_MENU) {
                    ClaudeHome.openMenuHere(a);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                        || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                        || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_SPACE) {
                    togglePlayPause();
                    if (!isControlsVisible) setControlsVisible(true);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_MEDIA_PLAY) {
                    if (!exoIsPlaying) togglePlayPause();
                    if (!isControlsVisible) setControlsVisible(true);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                    if (exoIsPlaying) togglePlayPause();
                    if (!isControlsVisible) setControlsVisible(true);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_CHANNEL_UP) {
                    if (shuffle) playRandomRelated(a); else playNextVideo(a);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                    playPreviousVideo(a);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    setControlsVisible(!isControlsVisible);
                    return true;
                }
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
                || code == KeyEvent.KEYCODE_MEDIA_PAUSE || code == KeyEvent.KEYCODE_MEDIA_NEXT
                || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (code == KeyEvent.KEYCODE_MEDIA_PLAY) { if (!exoIsPlaying) togglePlayPause(); }
                else if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) { if (exoIsPlaying) togglePlayPause(); }
                else if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) togglePlayPause();
                else if (code == KeyEvent.KEYCODE_MEDIA_NEXT) { if (shuffle) playRandomRelated(a); else playNextVideo(a); }
                else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) playPreviousVideo(a);
            }
            return true;
        }
        if (action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_MENU) {
            ClaudeSet.section = "YT";
            ClaudeSet.show(a);
            return true;
        }
        int focusedNav = -1;
        for (int i = 0; i < 3; i++) {
            if (navTabs[i] != null && navTabs[i].isFocused()) { focusedNav = i; break; }
        }
        if (focusedNav >= 0 && action == KeyEvent.ACTION_DOWN) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT && focusedNav > 0) {
                navTabs[focusedNav - 1].requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT && focusedNav < 2) {
                navTabs[focusedNav + 1].requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                if (activeTab == 2 && youContainer != null) {
                    youContainer.requestFocus();
                    return true;
                }
                if (videoGrid != null) return videoGrid.handleDpadKey(e);
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                navTabs[focusedNav].performClick();
                return true;
            }
        }
        if (searchInput != null && searchInput.isFocused()) return false;
        if (activeTab == 2) {
            if (ClaudeYtWeb.handleEmbeddedKey(a, e)) return true;
            if (action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_DOWN && navTabs[2] != null) {
                navTabs[2].requestFocus();
                return true;
            }
            return false;
        }
        if (videoGrid != null && videoGrid.handleDpadKey(e)) return true;
        if (action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_DOWN && navTabs[activeTab] != null) {
            navTabs[activeTab].requestFocus();
            return true;
        }
        return false;
    }

    public static void back(Activity a) {
        if (!showing()) return;
        if (isVideoPlayerOpen) {
            closeVideoOverlay(a, false);
            return;
        }
        if (activeTab == 2 && ClaudeYtWeb.goBackEmbedded()) {
            return;
        }
        if (!activeSearchQuery.isEmpty() && searchInput != null) {
            UI.removeCallbacks(SEARCH_DEBOUNCE);
            searchInput.setText("");
            activeSearchQuery = "";
            loadActiveFeed(a, false);
            return;
        }
        close(a);
    }

    public static void stopPlayback() {
        playSeq.incrementAndGet();
        setExoPlayWhenReady(false);
        releaseExo();
        if (isMusicSessionActive) {
            isMusicSessionActive = false;
            if (musicBar != null) musicBar.setVisibility(View.GONE);
            if (videoGrid != null) videoGrid.setActivePlaying(null, false);
        }
    }

    public static void bgPause() {
        // Keep playing in background (screen lock / home): do not pause ExoPlayer
    }

    /** True while ExoPlayer is actively playing audio/video. */
    public static boolean isExoPlaying() {
        return exoIsPlaying;
    }

    public static void bgResume() {
        // Keep paused until user resumes or taps play
    }

    public static void bgRelease() {
        if (showing()) close(null);
        else releaseExo();
    }

    public static void trimCaches() {
        ThumbCache.clearMem();
    }

    public static void close(Activity a) {
        try {
            playSeq.incrementAndGet();
            feedSeq.incrementAndGet();
            UI.removeCallbacks(SEARCH_DEBOUNCE);
            UI.removeCallbacks(AUTO_HIDE_CONTROLS);
            UI.removeCallbacks(PROGRESS_TICKER);
            UI.removeCallbacks(HIDE_FLASH);
            releaseExo();
            ClaudeYtWeb.destroyEmbedded();
            if (layer != null && layer.getParent() instanceof ViewGroup) {
                ((ViewGroup) layer.getParent()).removeView(layer);
            }
        } catch (Throwable ignore) {}

        layer = null;
        headerBar = null;
        searchInput = null;
        searchClearBtn = null;
        chipScroll = null;
        chipRow = null;
        contentDeck = null;
        feedContainer = null;
        videoGrid = null;
        feedProgress = null;
        emptyState = null;
        emptyLabel = null;
        youContainer = null;
        navOverlay = null;
        for (int i = 0; i < 3; i++) { navTabs[i] = null; navIcons[i] = null; navLabels[i] = null; }
        musicBar = null;
        musicArt = null;
        musicTitle = null;
        musicSub = null;
        musicPlayBtn = null;
        musicSeek = null;
        musicTime = null;
        playerOverlay = null;
        videoFrame = null;
        posterView = null;
        playerLoadingPill = null;
        playerLoadingText = null;
        mediaRemoteView = null;
        topBar = null;
        centerControls = null;
        bottomBar = null;
        titleText = null;
        speedBtn = null;
        fitBtn = null;
        lockBtn = null;
        playBtn = null;
        muteBtn = null;
        loopBtn = null;
        shufBtn = null;
        hdBtn = null;
        timeSeekBar = null;
        timeText = null;
        relatedScroll = null;
        relatedRow = null;
        seekHud = null;
        lockHide = new View[0];

        isVideoPlayerOpen = false;
        isMusicSessionActive = false;
        isLocked = false;
        isControlsVisible = true;
        isTrackingVideoSeek = false;
        isTrackingMusicSeek = false;
        currentStream = null;
        currentVideoItem = null;
        currentMusicItem = null;

        if (a != null) {
            try { ClaudeMode.cur = -1; ClaudeHome.show(a); } catch (Throwable ignore) {}
        }
    }
}
