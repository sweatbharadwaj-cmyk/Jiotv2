package com.jio.jioplay.jiotvplustwo;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Live 3D weather where the device is (GPS / network fix, else an IP estimate), from Open-Meteo (no key):
 * a big 3D sun by day, a moon and stars at night, real clouds drifting past, glossy blue rain while it rains.
 * Two looks: the full-width Home bar and the Settings panel; both show today, tomorrow and the day after.
 */
final class ClaudeWeather extends View {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final long REFRESH = 15 * 60 * 1000L;

    // last reading, shared by every widget
    private static volatile float temp = Float.NaN, feels = Float.NaN, wind = Float.NaN;
    private static volatile int code = -1, humidity = -1;
    private static volatile boolean day = true;
    private static volatile String place = "";
    private static volatile double locLat = Double.NaN, locLon = Double.NaN;
    private static volatile boolean locFromFix;
    private static volatile long locResolvedAt;
    private static volatile boolean locCacheLoaded;
    private static final String LOC_PREF = "stv_loc";
    private static final long LOC_TTL = 3L * 60L * 60L * 1000L;
    private static volatile float[] dMax = new float[0], dMin = new float[0];
    private static volatile int[] dRain = new int[0], dCode = new int[0];
    private static volatile String rainNext = "";
    private static volatile String festival = "";
    private static volatile long festivalAt;

    /** "Thu, 29 Oct" */
    static String dateLine() {
        return new java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.ENGLISH).format(new java.util.Date());
    }

    private static volatile String[] festDate = new String[0], festName = new String[0];
    private static final java.util.List<Runnable> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<Runnable>();

    static float currentTemp() { return temp; }
    static float currentFeels() { return feels; }
    static float currentWind() { return wind; }
    static int currentHumidity() { return humidity; }
    static int currentCode() { return code; }
    static boolean isDayNow() { return day; }
    static boolean hasLocation() { return !Double.isNaN(locLat) && !Double.isNaN(locLon); }
    static String latStr() { return Double.isNaN(locLat) ? "" : String.format(java.util.Locale.US, "%.4f", locLat); }
    static String lonStr() { return Double.isNaN(locLon) ? "" : String.format(java.util.Locale.US, "%.4f", locLon); }
    static String currentPlace() { return place == null || place.isEmpty() ? "Local" : place; }
    static String currentSky() { return sky(code, day); }
    static String currentRainNext() { return rainNext; }
    static float[] dailyMax() { return dMax; }
    static float[] dailyMin() { return dMin; }
    static int[] dailyRain() { return dRain; }
    static int[] dailyCode() { return dCode; }
    static String currentFestival() { return festivalNow(); }

    /** Returns upcoming festivals in next 60 days: {dayNum, monthShort, dayOfWeek, name, whenText}. */
    static java.util.List<String[]> upcomingFestivals() {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
            java.text.SimpleDateFormat mFmt = new java.text.SimpleDateFormat("MMM", java.util.Locale.ENGLISH);
            java.text.SimpleDateFormat wFmt = new java.text.SimpleDateFormat("EEEE", java.util.Locale.ENGLISH);
            java.util.Date todayD = f.parse(f.format(new java.util.Date()));
            long today = todayD.getTime();
            java.util.List<long[]> hit = new java.util.ArrayList<long[]>();
            String[] fd = festDate, fn = festName;
            for (int i = 0; i < fd.length && i < fn.length; i++) {
                try {
                    long t = f.parse(fd[i]).getTime();
                    long days = (t - today) / 86400000L;
                    if (days >= 0 && days <= 90) hit.add(new long[] {days, i, t});
                } catch (Throwable ignore) {}
            }
            java.util.Collections.sort(hit, new java.util.Comparator<long[]>() {
                @Override public int compare(long[] x, long[] y) { return Long.compare(x[0], y[0]); }
            });
            for (int k = 0; k < hit.size() && out.size() < 12; k++) {
                long[] h = hit.get(k);
                long days = h[0];
                int idx = (int) h[1];
                java.util.Date dd = new java.util.Date(h[2]);
                String dayNum = fd[idx].length() >= 8 ? String.valueOf(Integer.parseInt(fd[idx].substring(6, 8))) : "--";
                String when = days == 0 ? "Today" : days == 1 ? "Tomorrow" : days + "d";
                String nm = fn[idx];
                int slash = nm.indexOf('/');
                if (slash > 0) nm = nm.substring(0, slash).trim();
                out.add(new String[] {dayNum, mFmt.format(dd).toUpperCase(java.util.Locale.ENGLISH), wFmt.format(dd), nm, when});
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static void fireListeners() {
        H.post(new Runnable() {
            @Override public void run() {
                for (Runnable r : LISTENERS) {
                    try { r.run(); } catch (Throwable ignore) {}
                }
            }
        });
    }

    static void ensureLoaded(final Activity a, final Runnable onUpdate) {
        if (onUpdate != null && !LISTENERS.contains(onUpdate)) LISTENERS.add(onUpdate);
        if (a != null) loadCachedLocation(a.getApplicationContext());
        if (a != null && (code < 0 || !hasLocation() || SystemClock.elapsedRealtime() - fetchedAt > REFRESH)) {
            refreshStatic(a);
        }
        loadFestival();
    }

    static void removeListener(Runnable onUpdate) {
        if (onUpdate != null) LISTENERS.remove(onUpdate);
    }

    static View createMiniSkyView(Context c) {
        return new MiniSkyView(c);
    }

    private static final class MiniSkyView extends View {
        private final Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long born = SystemClock.uptimeMillis();
        private final float[] dp = new float[18];
        private float shW = -1f, shH = -1f;
        private boolean shDay = false;
        private Shader glowSh, discSh;

        MiniSkyView(Context c) {
            super(c);
            setTag(0x7f0a0ffe, Boolean.TRUE);
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < dp.length; i++) dp[i] = r.nextFloat();
        }

        private void ensureShaders(float w, float h, float cx, float cy, float s, boolean curDay) {
            if (glowSh != null && discSh != null && shW == w && shH == h && shDay == curDay) return;
            shW = w; shH = h; shDay = curDay;
            if (curDay) {
                glowSh = new RadialGradient(cx, cy, s * 1.6f, new int[] {0x88ffd86b, 0x33ffb347, 0x00ff9800}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
                discSh = new RadialGradient(cx - s * 0.28f, cy - s * 0.30f, s * 1.25f,
                        new int[] {0xfffffef5, 0xffffe88a, 0xffffc038, 0xffe67e22}, new float[] {0f, 0.3f, 0.65f, 1f}, Shader.TileMode.CLAMP);
            } else {
                glowSh = new RadialGradient(cx, cy, s * 1.45f, 0x55cfe0ff, 0x00cfe0ff, Shader.TileMode.CLAMP);
                discSh = new RadialGradient(cx - s * 0.3f, cy - s * 0.3f, s * 1.2f,
                        new int[] {0xfff8fafc, 0xffe2e8f0, 0xff94a3b8}, new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float t = (SystemClock.uptimeMillis() - born) / 1000f;
            float cx = w * 0.5f, cy = h * 0.5f, s = Math.min(w, h) * 0.34f;
            ensureShaders(w, h, cx, cy, s, day);
            if (day) {
                mp.setShader(glowSh);
                c.drawCircle(cx, cy, s * 1.6f, mp);
                mp.setShader(discSh);
                c.drawCircle(cx, cy, s, mp);
                mp.setShader(null);
            } else {
                for (int i = 0; i < 8; i++) {
                    float tw = 0.45f + 0.55f * (float) Math.abs(Math.sin(t * 1.5 + i));
                    mp.setColor(((int) (210 * tw) << 24) | 0xffffff);
                    c.drawCircle(w * (0.12f + 0.76f * dp[i]), h * (0.12f + 0.72f * dp[(i + 7) % dp.length]), Math.max(1f, s * 0.08f), mp);
                }
                mp.setShader(glowSh);
                c.drawCircle(cx, cy, s * 1.45f, mp);
                mp.setShader(discSh);
                c.drawCircle(cx, cy, s * 0.92f, mp);
                mp.setShader(null);
            }
            if (code >= 1) {
                float drift = (float) Math.sin(t * 0.7) * s * 0.14f;
                float cy2 = cy + s * 0.42f, cs = s * 0.48f;
                mp.setColor(0xdde2e8f0);
                c.drawCircle(cx - cs * 0.55f + drift, cy2 + cs * 0.15f, cs * 0.52f, mp);
                c.drawCircle(cx + drift, cy2 - cs * 0.08f, cs * 0.66f, mp);
                c.drawCircle(cx + cs * 0.62f + drift, cy2 + cs * 0.18f, cs * 0.48f, mp);
            }
            if (isAttachedToWindow() && getVisibility() == VISIBLE && ClaudeLife.visible && !ClaudeSet.showing()) {
                postInvalidateOnAnimation();
            }
        }
    }

    /** The Indian holiday calendar (Google's public one) is kept whole; what is shown is worked out from today's date, so it changes every day by itself. */
    private static void loadFestival() {
        if (SystemClock.elapsedRealtime() - festivalAt < 6 * 3600 * 1000L && festivalAt != 0) return;
        festivalAt = SystemClock.elapsedRealtime();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String ics = get("https://calendar.google.com/calendar/ical/en.indian%23holiday%40group.v.calendar.google.com/public/basic.ics");
                    java.util.ArrayList<String> ds = new java.util.ArrayList<String>(), ns = new java.util.ArrayList<String>();
                    String date = null;
                    for (String line : ics.split("\r?\n")) {
                        if (line.startsWith("DTSTART")) {
                            String dpart = line.substring(line.lastIndexOf(':') + 1).trim();
                            if (dpart.length() >= 8) date = dpart.substring(0, 8);
                        } else if (line.startsWith("SUMMARY:") && date != null) {
                            ds.add(date);
                            ns.add(line.substring(8).trim().replace("\\,", ","));
                            date = null;
                        }
                    }
                    festDate = ds.toArray(new String[0]);
                    festName = ns.toArray(new String[0]);
                    fireListeners();
                } catch (Throwable e) {
                    festivalAt = 0;
                }
            }
        }, "STVFest").start();
    }

    /** Next upcoming festival within 30 days (cycling upcoming hits; falls back to next upcoming holiday if beyond 30d). */
    private static String festivalNow() {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
            long today = f.parse(f.format(new java.util.Date())).getTime();
            java.util.ArrayList<long[]> hit = new java.util.ArrayList<long[]>();
            long[] soonest = null;
            for (int i = 0; i < festDate.length && i < festName.length; i++) {
                long days = (f.parse(festDate[i]).getTime() - today) / 86400000L;
                if (days < 0) continue;
                if (soonest == null || days < soonest[0]) soonest = new long[] {days, i};
                if (days <= 30) hit.add(new long[] {days, i});
            }
            if (hit.isEmpty() && soonest != null) hit.add(soonest);
            if (hit.isEmpty()) return "";
            java.util.Collections.sort(hit, new java.util.Comparator<long[]>() {
                @Override public int compare(long[] x, long[] y) {
                    return Long.compare(x[0], y[0]);
                }
            });
            long[] h = hit.get((int) ((SystemClock.uptimeMillis() / 3500) % hit.size()));
            String nm = festName[(int) h[1]];
            int slash = nm.indexOf('/');
            if (slash > 0) nm = nm.substring(0, slash).trim();
            return h[0] == 0 ? "Today: " + nm : h[0] == 1 ? "Tomorrow: " + nm : nm + " in " + h[0] + "d";
        } catch (Throwable e) {
            return "";
        }
    }

    // optional city rotation disabled (-1 = live device location only)
    private static final String[] CITY = {"Local", "Delhi", "Mumbai", "Kolkata", "Chennai", "Bengaluru", "Hyderabad", "Ahmedabad", "Pune", "Jaipur", "Lucknow", "Varanasi", "Patna"};
    private static final double[][] CITY_AT = {{28.61, 77.21}, {28.61, 77.21}, {19.08, 72.88}, {22.57, 88.36}, {13.08, 80.27}, {12.97, 77.59}, {17.39, 78.49}, {23.02, 72.57}, {18.52, 73.86}, {26.91, 75.79}, {26.85, 80.95}, {25.32, 82.97}, {25.59, 85.14}};
    private static volatile float[] cityTemp = new float[0], cityFeels = new float[0], cityWind = new float[0];
    private static volatile int[] cityCode = new int[0], cityHum = new int[0];
    private static volatile boolean[] cityDay = new boolean[0];
    private static volatile long cityAt;

    private static void loadCities() {
        if (SystemClock.elapsedRealtime() - cityAt < REFRESH && cityAt != 0) return;
        cityAt = SystemClock.elapsedRealtime();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    StringBuilder la = new StringBuilder(), lo = new StringBuilder();
                    for (int i = 0; i < CITY.length; i++) {
                        if (i > 0) {
                            la.append(',');
                            lo.append(',');
                        }
                        la.append(CITY_AT[i][0]);
                        lo.append(CITY_AT[i][1]);
                    }
                    JSONArray r = new JSONArray(get("https://api.open-meteo.com/v1/forecast?latitude=" + la + "&longitude=" + lo + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m&timezone=auto"));
                    float[] t = new float[r.length()];
                    float[] fe = new float[t.length], wi = new float[t.length];
                    int[] co = new int[t.length], hu = new int[t.length];
                    boolean[] dy = new boolean[t.length];
                    for (int i = 0; i < t.length; i++) {
                        JSONObject cu = r.getJSONObject(i).getJSONObject("current");
                        t[i] = (float) cu.getDouble("temperature_2m");
                        fe[i] = (float) cu.optDouble("apparent_temperature", t[i]);
                        wi[i] = (float) cu.optDouble("wind_speed_10m", Double.NaN);
                        co[i] = cu.optInt("weather_code", 0);
                        hu[i] = cu.optInt("relative_humidity_2m", -1);
                        dy[i] = cu.optInt("is_day", 1) == 1;
                    }
                    cityFeels = fe;
                    cityWind = wi;
                    cityCode = co;
                    cityHum = hu;
                    cityDay = dy;
                    cityTemp = t;
                } catch (Throwable e) {
                    cityAt = 0;
                }
            }
        }).start();
    }

    /** -1 = this place (15 s); otherwise the index of the city on show (2 s each). */
    private static int shownCity() {
        int n = Math.min(CITY.length, cityTemp.length);
        if (true) return -1;
        long cyc = 15000L + 2000L * n, t = SystemClock.uptimeMillis() % cyc;
        return t < 15000L ? -1 : (int) ((t - 15000L) / 2000L);
    }

    private static String shownPlace() {
        int c = shownCity();
        return c >= 0 ? CITY[c] : currentPlace();
    }

    private static String tempText() {
        int c = shownCity();
        float v = c >= 0 ? cityTemp[c] : temp;
        return Float.isNaN(v) ? "--\u00B0" : Math.round(v) + "\u00B0";
    }

    private static volatile long fetchedAt;
    private static volatile boolean fetching;
    private static boolean askedPermission;
    private static volatile int cachedTheme = Integer.MIN_VALUE;
    private static volatile int cachedEnabled = -1;

    private static final Typeface TF_BLACK = Typeface.create("sans-serif-black", Typeface.BOLD);
    private static final Typeface TF_MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_MED_BOLD = Typeface.create("sans-serif-medium", Typeface.BOLD);
    private static final String[] DAY_LAB = {"Today", "Tomorrow", "Day after"};
    private static final int[] FEST_COLS = {0xffef4444, 0xff22d3ee, 0xffa3e635, 0xfff472b6, 0xffffffff};
    private static final int[] SHINE_COLS = {0x00ffffff, 0x55ffffff, 0x00ffffff};
    private static final float DROP_REF_S = 24f;
    private static final int DROP_W = 56, DROP_H = 80;
    private static final float DROP_CX = 28f, DROP_CY = 48f;
    private static final int[] DROP_COLS = {0xffe0f2fe, 0xff38bdf8, 0xff1d4ed8};
    private static final float[] DROP_STOPS = {0f, 0.5f, 1f};

    private static final ExecutorService TEX_POOL = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread th = new Thread(r, "WeatherTexGen");
            th.setDaemon(true);
            return th;
        }
    });
    private static final Set<String> WARMING = Collections.synchronizedSet(new HashSet<String>());

    private static final class RaisedCache {
        float l, t, r, bm, rad, strokeW;
        int col;
        final RectF shadowR = new RectF(), domeR = new RectF();
        final Path clip = new Path();
        LinearGradient bodySh, domeSh, shineSh, rimSh;
    }

    private static final class FitEntry {
        String text;
        float w, h, startSize, fittedSize;
        int maxLines;
        Typeface tf;
        String[] lines;
    }

    private final boolean panel;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long t0 = SystemClock.uptimeMillis();
    private final float[] drops = new float[60];
    private long itemsAt;
    private Object[][] itemCache;
    private final java.util.Date scratchDate = new java.util.Date();
    private final java.text.SimpleDateFormat itemsDateFmt = new java.text.SimpleDateFormat("EEE, d MMM yyyy · h:mm a", java.util.Locale.ENGLISH);
    private final java.text.SimpleDateFormat calDayFmt = new java.text.SimpleDateFormat("d", java.util.Locale.US);
    private String calDayStr = "";
    private long calDayAt;
    private final int[] cachedDayMax = new int[3], cachedDayMin = new int[3], cachedDayRain = new int[3];
    private final String[] cachedDayRangeStr = new String[3], cachedDayRainStr = new String[3];
    private final boolean[] cachedDayInit = new boolean[3];

    private final int[] gradCols = new int[3];
    private final RectF bgHiRect = new RectF(), rimRect = new RectF();
    private LinearGradient bgBaseSh, bgTopSh, rimSh;
    private RadialGradient bgGlowSh;
    private boolean bgBuilt, rimBuilt;
    private float bgL, bgT, bgR, bgBm, bgIconX, bgIconR;
    private boolean bgDay, bgPanel;
    private int bgCode, bgTheme, bgAccent, bgBaseTint;
    private float rimL, rimT, rimR, rimBm, rimSw;
    private int rimAccent;
    private int frameTheme = -1, frameAccent = 0xff38bdf8, frameBaseTint = 0x0b1328;

    private final RectF allRect = new RectF(), shadowRect = new RectF(), skyAreaRect = new RectF(), cellRect = new RectF(), textRect = new RectF();
    private final RectF icoRect1 = new RectF(), icoRect2 = new RectF(), dropDst = new RectF();
    private final Path homeClipPath = new Path(), panelClipPath = new Path(), boltPath = new Path(), icoPath = new Path(), dropPath = new Path();
    private float homeClipW = -1f, homeClipH = -1f, homeClipR = -1f;
    private float panelClipW = -1f, panelClipH = -1f, panelClipR = -1f;
    private final Matrix shineMtx = new Matrix(), dropMtx = new Matrix();
    private RadialGradient dropNormSh;
    private final RaisedCache[] raisedCache = new RaisedCache[8];
    private int raisedCursor;
    private final FitEntry[] fitCache = new FitEntry[24];
    private int fitCursor;

    private float sunCx = Float.NaN, sunCy = Float.NaN, sunS = -1f;
    private RadialGradient sunCoronaSh, sunHaloSh, sunBallSh, sunSpecSh;
    private static final int MOON_N = 20;
    private float[] moonVerts;
    private final Path moonDisc = new Path();
    private float moonCx = Float.NaN, moonCy = Float.NaN, moonR = -1f, moonS = -1f;
    private RadialGradient moonGlowSh, moonLitSh, moonLimbSh, moonFallSh;
    private Bitmap moonWinFor;
    private Canvas moonWinCanvas;

    ClaudeWeather(Activity a) {
        this(a, false);
    }

    /** panel = the big see-through Settings version with today / tomorrow / rain timing. */
    ClaudeWeather(Activity a, boolean panel) {
        this(a, panel ? 1 : 0);
    }

    /** look: 1 = Settings panel, anything else = the full-width Home bar. */
    ClaudeWeather(Activity a, int look) {
        super(a);
        this.panel = look == 1;
        setTag(0x7f0a0ffe, Boolean.TRUE);
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < drops.length; i++) drops[i] = r.nextFloat();
        refresh(a);
        loadFestival();
        loadCities();
    }

    // ------------------------------------------------------------------ data
    private static boolean wet(int c) {
        return (c >= 51 && c <= 67) || (c >= 80 && c <= 82) || c >= 95;
    }

    private static String sky(int c, boolean d) {
        if (c < 0) return "Finding weather…";
        if (c == 0) return d ? "Clear sky" : "Clear night";
        if (c <= 2) return "Partly cloudy";
        if (c == 3) return "Cloudy";
        if (c == 45 || c == 48) return "Fog";
        if (c >= 51 && c <= 57) return "Drizzle";
        if (c >= 61 && c <= 67) return "Raining";
        if (c >= 71 && c <= 77) return "Snow";
        if (c >= 80 && c <= 82) return "Rain showers";
        if (c >= 95) return "Thunderstorm";
        return "Weather";
    }

    private void refresh(final Activity a) {
        refreshStatic(a);
    }

    private static void loadCachedLocation(Context app) {
        if (locCacheLoaded || app == null) return;
        locCacheLoaded = true;
        try {
            android.content.SharedPreferences sp = app.getSharedPreferences(LOC_PREF, Context.MODE_PRIVATE);
            String la = sp.getString("lat", "");
            String lo = sp.getString("lon", "");
            String nm = sp.getString("place", "");
            long ts = sp.getLong("ts", 0L);
            if (!la.isEmpty() && !lo.isEmpty()) {
                double pLat = Double.parseDouble(la);
                double pLon = Double.parseDouble(lo);
                if (!Double.isNaN(pLat) && !Double.isNaN(pLon)) {
                    locLat = pLat;
                    locLon = pLon;
                    if (nm != null && !nm.isEmpty()) place = nm;
                    locResolvedAt = ts;
                }
            }
        } catch (Throwable ignore) {}
    }

    private static void saveCachedLocation(Context app, double lat, double lon, String name) {
        if (app == null || Double.isNaN(lat) || Double.isNaN(lon)) return;
        try {
            long now = System.currentTimeMillis();
            locLat = lat;
            locLon = lon;
            if (name != null && !name.trim().isEmpty()) place = name.trim();
            locResolvedAt = now;
            app.getSharedPreferences(LOC_PREF, Context.MODE_PRIVATE).edit()
                    .putString("lat", String.format(java.util.Locale.US, "%.4f", lat))
                    .putString("lon", String.format(java.util.Locale.US, "%.4f", lon))
                    .putString("place", place == null ? "" : place)
                    .putLong("ts", now)
                    .apply();
        } catch (Throwable ignore) {}
    }

    private static String cleanPlaceName(String s) {
        if (s == null) return "";
        s = s.trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static String reverseGeocode(Context app, double lat, double lon) {
        try {
            java.util.List<android.location.Address> ad =
                    new android.location.Geocoder(app, java.util.Locale.ENGLISH).getFromLocation(lat, lon, 1);
            if (ad != null && !ad.isEmpty()) {
                android.location.Address x = ad.get(0);
                String n = cleanPlaceName(x.getLocality());
                if (n.isEmpty()) n = cleanPlaceName(x.getSubAdminArea());
                if (n.isEmpty()) n = cleanPlaceName(x.getAdminArea());
                if (!n.isEmpty()) return n;
            }
        } catch (Throwable ignore) {}
        return "";
    }

    private static boolean resolveViaIp(Context app) {
        // 1. Primary HTTPS IP geolocation: ipwho.is
        try {
            JSONObject j = new JSONObject(get("https://ipwho.is/"));
            if (j.optBoolean("success", true) && j.has("latitude") && j.has("longitude")) {
                double la = j.optDouble("latitude", Double.NaN);
                double lo = j.optDouble("longitude", Double.NaN);
                String nm = cleanPlaceName(j.optString("city", ""));
                if (nm.isEmpty()) nm = cleanPlaceName(j.optString("region", ""));
                if (!Double.isNaN(la) && !Double.isNaN(lo)) {
                    saveCachedLocation(app, la, lo, nm);
                    return true;
                }
            }
        } catch (Throwable ignore) {}
        // 2. Fallback HTTPS IP geolocation: ipapi.co
        try {
            JSONObject j = new JSONObject(get("https://ipapi.co/json/"));
            if (j.has("latitude") && j.has("longitude")) {
                double la = j.optDouble("latitude", Double.NaN);
                double lo = j.optDouble("longitude", Double.NaN);
                String nm = cleanPlaceName(j.optString("city", ""));
                if (nm.isEmpty()) nm = cleanPlaceName(j.optString("region", ""));
                if (!Double.isNaN(la) && !Double.isNaN(lo)) {
                    saveCachedLocation(app, la, lo, nm);
                    return true;
                }
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static void refreshStatic(final Activity a) {
        if (a == null) return;
        final Context app = a.getApplicationContext();
        if (app == null) return;
        loadCachedLocation(app);
        if (fetching || (SystemClock.elapsedRealtime() - fetchedAt < REFRESH && code >= 0 && hasLocation() && (locFromFix || lastFix(app) == null))) return;
        fetching = true;
        try {
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final Location fix = lastFix(app);
                        String prevPlace = place;
                        double prevLat = locLat, prevLon = locLon;
                        if (fix != null) {
                            double la = fix.getLatitude();
                            double lo = fix.getLongitude();
                            String nm = reverseGeocode(app, la, lo);
                            if (nm.isEmpty()) {
                                String ipName = fetchIpCityName();
                                if (!ipName.isEmpty()) nm = ipName;
                            }
                            locFromFix = true;
                            saveCachedLocation(app, la, lo, nm);
                        } else if (!hasLocation() || System.currentTimeMillis() - locResolvedAt > LOC_TTL || place == null || place.isEmpty()) {
                            locFromFix = false;
                            resolveViaIp(app);
                        }
                        if (!hasLocation()) {
                            return;
                        }
                        if ((prevPlace == null || !prevPlace.equals(place)) || prevLat != locLat || prevLon != locLon) {
                            fireListeners();
                        }
                        double lat = locLat, lon = locLon;
                        String name = place;
                        JSONObject w = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                                + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m"
                                + "&hourly=precipitation_probability&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                                + "&forecast_days=3&timezone=auto"));
                        JSONObject c = w.getJSONObject("current");
                        temp = (float) c.getDouble("temperature_2m");
                        feels = (float) c.optDouble("apparent_temperature", temp);
                        humidity = c.optInt("relative_humidity_2m", -1);
                        wind = (float) c.optDouble("wind_speed_10m", Double.NaN);
                        code = c.optInt("weather_code", 0);
                        day = c.optInt("is_day", 1) == 1;
                        JSONObject dl = w.getJSONObject("daily");
                        JSONArray mx = dl.getJSONArray("temperature_2m_max"), mn = dl.getJSONArray("temperature_2m_min");
                        JSONArray pr = dl.getJSONArray("precipitation_probability_max"), dc = dl.getJSONArray("weather_code");
                        int n = mx.length();
                        float[] a1 = new float[n], a2 = new float[n];
                        int[] a3 = new int[n], a4 = new int[n];
                        for (int i = 0; i < n; i++) {
                            a1[i] = (float) mx.optDouble(i);
                            a2[i] = (float) mn.optDouble(i);
                            a3[i] = pr.optInt(i, 0);
                            a4[i] = dc.optInt(i, 0);
                        }
                        dMax = a1;
                        dMin = a2;
                        dRain = a3;
                        dCode = a4;
                        // when is rain next due (first hour from now with >= 50% chance)
                        JSONObject hr = w.getJSONObject("hourly");
                        JSONArray ht = hr.getJSONArray("time"), hp = hr.getJSONArray("precipitation_probability");
                        String now = c.optString("time", "");
                        String next = "";
                        for (int i = 0; i < ht.length(); i++) {
                            String ts = ht.getString(i);
                            if (ts.compareTo(now) < 0) continue;
                            if (hp.optInt(i, 0) >= 50) {
                                int hh = Integer.parseInt(ts.substring(11, 13));
                                boolean today = ts.substring(0, 10).equals(now.length() >= 10 ? now.substring(0, 10) : "");
                                next = (today ? "today " : "tomorrow ") + (hh % 12 == 0 ? 12 : hh % 12) + (hh < 12 ? " AM" : " PM") + "  (" + hp.optInt(i) + "%)";
                                break;
                            }
                        }
                        rainNext = next;
                        if (name != null && name.length() > 0) place = name;
                        fetchedAt = SystemClock.elapsedRealtime();
                        fireListeners();
                    } catch (Throwable e) {
                        android.util.Log.w("STVWX", "weather: " + e);
                    } finally {
                        fetching = false;
                    }
                }
            }, "STVWX-net").start();
        } catch (Throwable t) {
            fetching = false;
        }
    }

    static boolean hasLocationPermission(Context app) {
        if (app == null) return false;
        try {
            return app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable e) {
            return false;
        }
    }

    private static String fetchIpCityName() {
        try {
            JSONObject j = new JSONObject(get("https://ipwho.is/"));
            if (j.optBoolean("success", true)) {
                String nm = cleanPlaceName(j.optString("city", ""));
                if (nm.isEmpty()) nm = cleanPlaceName(j.optString("region", ""));
                if (!nm.isEmpty()) return nm;
            }
        } catch (Throwable ignore) {}
        return "";
    }

    /** Last GPS / network fix when location permission is already granted (never prompts). */
    private static Location lastFix(Context app) {
        if (app == null) return null;
        try {
            boolean fine = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            boolean coarse = app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            if (!fine && !coarse) {
                return null;
            }
            LocationManager lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String pr : new String[] {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                try {
                    Location l = lm.getLastKnownLocation(pr);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Throwable ignore) {
                }
            }
            return best;
        } catch (Throwable e) {
            return null;
        }
    }

    private static String get(String url) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "S.TV+");
        java.io.InputStream in = null;
        try {
            in = c.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignore) {}
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ settings: on / off and themes
    private static final String PREF = "stv_weather";
    static final int THEMES = 120;

    static boolean enabled(Context c) {
        if (cachedEnabled >= 0) return cachedEnabled == 1;
        if (c == null) return true;
        try {
            boolean on = c.getSharedPreferences(PREF, 0).getBoolean("on", true);
            cachedEnabled = on ? 1 : 0;
            return on;
        } catch (Throwable e) {
            return true;
        }
    }

    static void setEnabled(Context c, boolean on) {
        cachedEnabled = on ? 1 : 0;
        if (c == null) return;
        try {
            c.getSharedPreferences(PREF, 0).edit().putBoolean("on", on).apply();
        } catch (Throwable ignore) {
        }
    }

    /** -1 = Auto (follows the sky), else one of the 120 themes. */
    static int theme(Context c) {
        if (cachedTheme != Integer.MIN_VALUE) return cachedTheme;
        if (c == null) return -1;
        try {
            int t = c.getSharedPreferences(PREF, 0).getInt("theme", -1);
            cachedTheme = t;
            return t;
        } catch (Throwable e) {
            return -1;
        }
    }

    static void setTheme(Context c, int t) {
        cachedTheme = t;
        if (c == null) return;
        try {
            c.getSharedPreferences(PREF, 0).edit().putInt("theme", t).apply();
        } catch (Throwable ignore) {
        }
    }

    /** Theme i: a near-black base, a deep jewel colour and a bright accent, so a yellow sun / white moon / blue rain always stand out. */
    static int[] themeColors(int i) {
        float h = (i * 137.508f) % 360f;
        int dark = android.graphics.Color.HSVToColor(new float[] {h, 0.85f, 0.10f});
        int mid = android.graphics.Color.HSVToColor(new float[] {(h + 25f) % 360f, 0.85f, 0.42f});
        int hi = android.graphics.Color.HSVToColor(new float[] {(h + 55f) % 360f, 0.75f, 0.78f});
        return new int[] {dark, mid, hi};
    }

    private static boolean pickerOpen;

    /** Weather settings: show / hide, and one "Weather Theme" row that opens the swatches only when tapped and closes after a choice. */
    static void buildSettings(final Activity a, android.widget.LinearLayout g) {
        final boolean on = enabled(a);
        ClaudeSet.check(a, g, "Show Weather", on ? "On" : "Off", on, new View.OnClickListener() {
            @Override public void onClick(View v) {
                setEnabled(a, !on);
                ClaudeHome.show(a);
                ClaudeSet.bringToFront();
                ClaudeSet.refresh(a);
            }
        });
        final int cur = theme(a);
        ClaudeSet.check(a, g, "Weather Theme", cur < 0 ? "Auto" : "Theme " + (cur + 1), pickerOpen, new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickerOpen = !pickerOpen;
                ClaudeSet.refresh(a);
            }
        });
        if (!pickerOpen) return;
        ClaudeSet.check(a, g, "Auto", cur < 0 ? "On" : "", cur < 0, new View.OnClickListener() {
            @Override public void onClick(View v) {
                setTheme(a, -1);
                pickerOpen = false;
                ClaudeHome.applyBg(a);
                ClaudeSet.refresh(a);
            }
        });
        float d = a.getResources().getDisplayMetrics().density;
        int cols = 6, m = Math.round(3 * d);
        int cell = Math.max(Math.round(20 * d), (ClaudeCosmos.listWidth(a) - Math.round(12 * d)) / cols - 2 * m);
        android.widget.GridLayout grid = new android.widget.GridLayout(a);
        grid.setColumnCount(cols);
        grid.setPadding(Math.round(6 * d), Math.round(6 * d), Math.round(6 * d), Math.round(10 * d));
        for (int i = 0; i < THEMES; i++) {
            final int ti = i;
            View sw = new View(a);
            int[] tc = themeColors(i);
            android.graphics.drawable.GradientDrawable swg = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {tc[0], tc.length > 1 ? tc[1] : tc[0]});
            swg.setCornerRadius(10 * d);
            swg.setStroke(Math.max(1, Math.round((i == cur ? 2.2f : 1.2f) * d)), i == cur ? 0xff22d3ee : 0x5538bdf8);
            sw.setBackground(swg);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    setTheme(a, ti);
                    pickerOpen = false;
                    ClaudeHome.applyBg(a);
                    ClaudeSet.refresh(a);
                }
            });
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            lp.setMargins(m, m, m, m);
            grid.addView(sw, lp);
        }
        g.addView(grid);
    }

    // ------------------------------------------------------------------ drawing
    /** Deep frosted #B80B1328 backdrop blended with chosen weather theme or active Glass theme + day/night sky. */
    private int[] fillGradCols(int t, int baseTint, int accent) {
        if (t >= 0) {
            int[] tc = themeColors(t);
            gradCols[0] = (0xD4 << 24) | (ClaudeGloss.mix(0xff0b1328, tc[0], 0.45f) & 0xffffff);
            gradCols[1] = (0xDC << 24) | (ClaudeGloss.mix(0xff0b1328, tc.length > 1 ? tc[1] : tc[0], 0.65f) & 0xffffff);
            gradCols[2] = (0xD8 << 24) | (ClaudeGloss.mix(0xff0b1328, tc.length > 2 ? tc[2] : tc[0], 0.45f) & 0xffffff);
            return gradCols;
        }
        int skyAccent = day ? (wet(code) ? 0xff1e3a5f : 0xff0369a1) : 0xff1e1b4b;
        gradCols[0] = (0xD8 << 24) | (ClaudeGloss.mix(0xff0b1328, baseTint, 0.35f) & 0xffffff);
        gradCols[1] = (0xE0 << 24) | (ClaudeGloss.mix(0xff0b1328, skyAccent, 0.50f) & 0xffffff);
        gradCols[2] = (0xDC << 24) | (ClaudeGloss.mix(0xff0b1328, accent, 0.42f) & 0xffffff);
        return gradCols;
    }

    private static volatile long lastScroll;

    /** Called by the Settings list while it moves: weather animation backs off so the scroll stays smooth. */
    static void noteScroll() {
        lastScroll = SystemClock.uptimeMillis();
    }

    static boolean scrolling() {
        return SystemClock.uptimeMillis() - lastScroll < 140;
    }

    private long frameDelay() {
        boolean anim = !scrolling() && (panel || !ClaudeSet.showing());
        if (!anim) return 140L;
        long idle = SystemClock.uptimeMillis() - ClaudeLife.lastInput;
        return idle > 10000L ? 48L : 0L;
    }

    /** Menu panel: height follows the width (sky band + three rows of near-square boxes). */
    @Override protected void onMeasure(int wSpec, int hSpec) {
        if (panel) {
            int w = MeasureSpec.getSize(wSpec);
            setMeasuredDimension(w, Math.round(w * 0.96f));
            return;
        }
        super.onMeasure(wSpec, hSpec);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        Context ctx = getContext();
        frameTheme = theme(ctx);
        ClaudeSet.GlassSpec gs = ClaudeSet.activeGlass(ctx);
        frameAccent = gs != null ? gs.accent : 0xff38bdf8;
        frameBaseTint = gs != null ? gs.baseTint : 0x0b1328;
        raisedCursor = 0;
        fitCursor = 0;
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;
        if (panel) drawPanel(c, w, h, t);
        else drawHome(c, w, h, t);
        if (ctx instanceof Activity && SystemClock.elapsedRealtime() - fetchedAt > REFRESH && !fetching) refresh((Activity) ctx);
        if (festivalAt == 0L) loadFestival();
        if (isAttachedToWindow() && getVisibility() == VISIBLE && ClaudeLife.visible) {
            long delay = frameDelay();
            if (delay <= 0L) postInvalidateOnAnimation();
            else postInvalidateDelayed(delay);
        }
    }

    /** Deep #B80B1328 frosted background with a saturated sky pool behind the sun / moon. */
    private void background(Canvas c, RectF box, float r, float iconX, float iconR) {
        if (!bgBuilt || bgL != box.left || bgT != box.top || bgR != box.right || bgBm != box.bottom
                || bgIconX != iconX || bgIconR != iconR || bgDay != day || bgCode != code
                || bgPanel != panel || bgTheme != frameTheme || bgAccent != frameAccent || bgBaseTint != frameBaseTint) {
            bgBuilt = true;
            bgL = box.left; bgT = box.top; bgR = box.right; bgBm = box.bottom;
            bgIconX = iconX; bgIconR = iconR;
            bgDay = day; bgCode = code; bgPanel = panel;
            bgTheme = frameTheme; bgAccent = frameAccent; bgBaseTint = frameBaseTint;
            bgBaseSh = new LinearGradient(box.left, 0, box.right, box.bottom, fillGradCols(frameTheme, frameBaseTint, frameAccent), null, Shader.TileMode.CLAMP);
            bgGlowSh = new RadialGradient(iconX, box.centerY(), Math.max(1f, iconR), day ? 0x66062040 : 0x88040814, 0x00000000, Shader.TileMode.CLAMP);
            float topH = box.top + box.height() * 0.40f;
            bgTopSh = new LinearGradient(0, box.top, 0, topH, 0x16ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
            bgHiRect.set(box.left + 2, box.top + 2, box.right - 2, topH);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xB80B1328);
        c.drawRoundRect(box, r, r, p);
        p.setShader(bgBaseSh);
        c.drawRoundRect(box, r, r, p);
        p.setShader(bgGlowSh);
        c.drawRoundRect(box, r, r, p);
        p.setShader(bgTopSh);
        c.drawRoundRect(bgHiRect, r, r, p);
        p.setShader(null);
    }

    private void rim(Canvas c, RectF box, float r, float sw) {
        int ac = frameAccent & 0x00ffffff;
        if (!rimBuilt || rimL != box.left || rimT != box.top || rimR != box.right || rimBm != box.bottom
                || rimSw != sw || rimAccent != ac) {
            rimBuilt = true;
            rimL = box.left; rimT = box.top; rimR = box.right; rimBm = box.bottom;
            rimSw = sw; rimAccent = ac;
            rimSh = new LinearGradient(0, box.top, 0, box.bottom, (0x66 << 24) | ac, (0x22 << 24) | ac, Shader.TileMode.CLAMP);
            rimRect.set(box.left + sw / 2, box.top + sw / 2, box.right - sw / 2, box.bottom - sw / 2);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setShader(rimSh);
        c.drawRoundRect(rimRect, r, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    /** The big sky icon: sun by day, the moon (today's phase) at night; clouds keep sailing past behind and in front of it. */
    private void sky(Canvas c, RectF area, float t) {
        float cx = area.centerX(), cy = area.centerY(), S = Math.min(area.width(), area.height());
        boolean rain = wet(code);
        c.save();
        int col = rain ? 0xff9aa3b5 : (day ? 0xfff4f6fa : 0xffcfd6e2);
        int al = code >= 3 ? 240 : code >= 1 ? 215 : 150;
        // sun / moon stay where they are; clouds just drift in from one side and leave at the other
        float bx = cx, by = cy;
        float ph0 = (t * 0.03f) % 1f;
        cloud(c, area.left - S * 0.5f + ph0 * (area.width() + S), cy - S * 0.22f, S * 0.22f, col, (int) (al * 0.8f * Math.sin(Math.PI * ph0)));     // behind the body
        if (day) {
            if (code < 45 || code < 0) sun(c, bx, by, code >= 3 ? S * 0.32f : S * 0.36f);
        } else {
            moon(c, bx, by, code >= 3 ? S * 0.46f : S * 0.49f, t);       // big, and still inside the box
        }
        // and two pass in front of it, at different heights and speeds
        for (int k = 0; k < 2; k++) {
            float ph = ((t * (0.028f + 0.012f * k)) + 0.45f + k * 0.5f) % 1f;
            float sz = S * (k == 0 ? 0.26f : 0.19f) * (code >= 3 ? 1.25f : 1f);
            cloud(c, area.left - sz * 1.6f + ph * (area.width() + sz * 3.2f), cy + S * (k == 0 ? 0.16f : 0.30f), sz, col, (int) (al * Math.sin(Math.PI * ph)));
        }
        c.restore();
    }

    /**
     * Live weather over the whole bar: stars at night, layered clouds drifting right across it all the time (behind the
     * text and boxes), rain falling out of them while it rains, and lightning bolts with a flash in a thunderstorm.
     */
    private void atmosphere(Canvas c, RectF area, float t) {
        boolean rain = wet(code), storm = code >= 95;
        float H = area.height(), W = area.width();
        c.save();
        c.clipRect(area);
        if (!day) {
            for (int i = 0; i < 40; i++) {
                float sx = area.left + drops[i] * W;
                float sy = area.top + drops[(i * 7) % drops.length] * H * 0.9f;
                if (panel && sx > area.right - W * 0.36f && sy < area.top + H * 0.35f) continue; // keep top-right temp zone clean (no stray dot under temp)
                float tw = 0.5f + 0.5f * (float) Math.sin(t * (1.5f + drops[i]) + i);
                p.setColor(((int) (50 + 180 * tw) << 24) | 0xffffff);
                c.drawCircle(sx, sy, Math.max(1.5f, H * 0.008f), p);
            }
        }
        int n = code >= 3 ? 7 : code >= 1 ? 5 : 3;          // more cloud the cloudier it is
        int col = rain ? 0xff9aa3b5 : (day ? 0xfff1f4f9 : 0xffcbd5e1);
        for (int k = 0; k < n; k++) {
            float speed = 0.012f + 0.006f * (k % 3);
            float ph = ((t * speed) + k * 0.61f) % 1f;
            float sz = H * (0.16f + 0.05f * (k % 3));
            float px = area.left - sz * 1.4f + ph * (W + sz * 2.8f);
            float py = area.top + H * (0.18f + 0.62f * drops[(k * 11) % drops.length]);
            int al = code >= 3 ? 230 : 170;
            cloud(c, px, py, sz, col, al);
            if (rain) {                           // rain out of this cloud
                for (int d = 0; d < 6; d++) {
                    float fx = px + (drops[(k * 6 + d) % drops.length] - 0.5f) * sz * 1.6f;
                    float fy = py + sz * 0.4f + ((drops[(k * 3 + d * 5) % drops.length] + t * 1.1f) % 1f) * (area.bottom - py);
                    drop(c, fx, fy, H * 0.018f);
                }
            }
        }
        if (storm) {                              // lightning: a bolt and a sheet flash every few seconds
            float cyc = t % 4.2f;
            if (cyc < 0.35f) {
                int which = (int) (t / 4.2f);
                float bx = area.left + W * (0.2f + 0.6f * drops[(which * 13) % drops.length]);
                p.setColor(((int) (120 * (1 - cyc / 0.35f)) << 24) | 0xffffff);
                c.drawRect(area, p);
                boltPath.reset();
                float y = area.top + H * 0.12f, x = bx;
                boltPath.moveTo(x, y);
                for (int s = 0; s < 5; s++) {
                    x += (s % 2 == 0 ? 1 : -1) * H * 0.08f;
                    y += H * 0.16f;
                    boltPath.lineTo(x, y);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f, H * 0.025f));
                p.setColor(0xfffff7b0);
                p.setShadowLayer(H * 0.06f, 0, 0, 0xfffde047);
                c.drawPath(boltPath, p);
                p.setShadowLayer(0, 0, 0, 0);
                p.setStyle(Paint.Style.FILL);
            }
        }
        c.restore();
    }

    /** Moon age in days (0 = new, ~14.8 = full) from the mean synodic month. */
    private static double moonAge() {
        double days = (System.currentTimeMillis() - 947182440000L) / 86400000.0;       // new moon 6 Jan 2000 18:14 UTC
        double a = days % 29.530588853;
        return a < 0 ? a + 29.530588853 : a;
    }

    private static Bitmap getDropBmp() {
        Bitmap bm = BMP.get("drop");
        if (bm != null && !bm.isRecycled()) return bm;
        try {
            if (BMP.size() > 40) BMP.clear();
            bm = Bitmap.createBitmap(DROP_W, DROP_H, Bitmap.Config.ARGB_8888);
            Canvas dc = new Canvas(bm);
            Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
            Path path = new Path();
            float cx = DROP_CX, cy = DROP_CY, s = DROP_REF_S;
            path.moveTo(cx, cy - s * 1.8f);
            path.cubicTo(cx + s * 0.2f, cy - s * 0.8f, cx + s, cy - s * 0.1f, cx + s, cy + s * 0.4f);
            path.cubicTo(cx + s, cy + s * 1.1f, cx - s, cy + s * 1.1f, cx - s, cy + s * 0.4f);
            path.cubicTo(cx - s, cy - s * 0.1f, cx - s * 0.2f, cy - s * 0.8f, cx, cy - s * 1.8f);
            dp.setStyle(Paint.Style.FILL);
            dp.setColor(0xff000000);
            dp.setShader(new RadialGradient(cx - s * 0.35f, cy, s * 1.6f, DROP_COLS, DROP_STOPS, Shader.TileMode.CLAMP));
            dc.drawPath(path, dp);
            dp.setShader(null);
            dp.setColor(0xccffffff);
            dc.drawCircle(cx - s * 0.35f, cy + s * 0.15f, s * 0.22f, dp);
            BMP.put("drop", bm);
            return bm;
        } catch (Throwable ignore) {
            if (bm != null) { try { if (!bm.isRecycled()) bm.recycle(); } catch (Throwable ig) {} }
            return null;
        }
    }

    /** Glossy 3D blue rain drop (cached normalized bitmap with scratch Path + normalized shader fallback). */
    private void drop(Canvas c, float x, float y, float s) {
        if (s <= 0f) return;
        Bitmap bm = getDropBmp();
        if (bm != null && !bm.isRecycled()) {
            float k = s / DROP_REF_S;
            dropDst.set(x - DROP_CX * k, y - DROP_CY * k, x + (DROP_W - DROP_CX) * k, y + (DROP_H - DROP_CY) * k);
            c.drawBitmap(bm, null, dropDst, bmpPaint);
            return;
        }
        if (dropNormSh == null) {
            dropNormSh = new RadialGradient(-0.35f, 0f, 1.6f, DROP_COLS, DROP_STOPS, Shader.TileMode.CLAMP);
        }
        dropPath.reset();
        dropPath.moveTo(x, y - s * 1.8f);
        dropPath.cubicTo(x + s * 0.2f, y - s * 0.8f, x + s, y - s * 0.1f, x + s, y + s * 0.4f);
        dropPath.cubicTo(x + s, y + s * 1.1f, x - s, y + s * 1.1f, x - s, y + s * 0.4f);
        dropPath.cubicTo(x - s, y - s * 0.1f, x - s * 0.2f, y - s * 0.8f, x, y - s * 1.8f);
        dropMtx.setScale(s, s);
        dropMtx.postTranslate(x, y);
        dropNormSh.setLocalMatrix(dropMtx);
        p.setColor(0xff000000);
        p.setShader(dropNormSh);
        c.drawPath(dropPath, p);
        p.setShader(null);
        p.setColor(0xccffffff);
        c.drawCircle(x - s * 0.35f, y + s * 0.15f, s * 0.22f, p);
    }

    /** The three merged items (title, detail, icon, colour): place + day / date, sky + feels / wind, festival + rain. */
    private Object[][] items() {
        long nowMs = SystemClock.elapsedRealtime();
        if (itemCache != null && nowMs - itemsAt < 1000L) return itemCache;

        scratchDate.setTime(System.currentTimeMillis());
        String date = itemsDateFmt.format(scratchDate);
        String rn = rainNext;
        String rain = (rn != null && rn.length() > 0) ? "Rain " + rn.replaceAll("\\s*\\(.*\\)", "") : "No rain soon";
        int ci = shownCity();                       // the sky box follows the city on show
        boolean other = ci >= 0 && ci < cityCode.length;
        float fF = other ? cityFeels[ci] : feels, fW = other ? cityWind[ci] : wind;
        int fH = other ? cityHum[ci] : humidity, fC = other ? cityCode[ci] : code;
        boolean fD = other ? cityDay[ci] : day;
        String feel = (Float.isNaN(fF) ? "" : "Feels " + Math.round(fF) + "\u00B0") + (fH >= 0 ? " \u00B7 " + fH + "%" : "")
                + (Float.isNaN(fW) ? "" : " \u00B7 Wind " + Math.round(fW) + " km/h");
        String festival = festivalNow();
        itemCache = new Object[][] {
                {shownPlace(), date, ICO_PIN, 0xff2563eb},
                {sky(fC, fD), feel.length() > 0 ? feel : "\u2026", ICO_SKY, 0xff0d9488},
                {festival.length() > 0 ? festival : "Festivals loading\u2026", rain, ICO_FEST, 0xffdb2777}};
        itemsAt = nowMs;
        return itemCache;
    }

    /** One item as a raised rounded-square box, same shape as the day boxes: big icon on top, label, then the value (never cut). */
    private void infoBox(Canvas c, RectF box, Object[] it) {
        float bh = box.height(), u = Math.min(bh, box.width() * 1.15f);
        int jewel = ClaudeGloss.mix(0xff0b1328, (Integer) it[3], 0.62f);
        raised(c, box, Math.min(box.width(), bh) * 0.16f, jewel);
        float ir = Math.min(box.width(), bh) * 0.14f;
        icon(c, (Integer) it[2], box.centerX(), box.top + bh * 0.19f, ir);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xffffffff);
        p.setShadowLayer(4f, 0, 1f, 0xdd000000);
        p.setTypeface(TF_BLACK);
        textRect.set(box.left + u * 0.04f, box.top + bh * 0.36f, box.right - u * 0.04f, box.top + bh * 0.58f);
        fitText(c, (String) it[0], textRect, u * 0.16f, 2);
        p.setTypeface(TF_MED);
        p.setColor(0xfff1f5f9);
        textRect.set(box.left + u * 0.04f, box.top + bh * 0.58f, box.right - u * 0.04f, box.bottom - bh * 0.03f);
        fitText(c, (String) it[1], textRect, u * 0.15f, 3);   // the time and date sit lower, three lines allowed
        p.setShadowLayer(0, 0, 0, 0);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** Draws text centred in r on up to maxLines lines (split at spaces), shrinking the size until every word fits. */
    private void fitText(Canvas c, String s, RectF r, float size, int maxLines) {
        if (s == null || s.isEmpty() || r == null || r.width() <= 0f || r.height() <= 0f) return;
        float rw = r.width(), rh = r.height();
        Typeface tf = p.getTypeface();
        int idx = fitCursor;
        if (idx < fitCache.length) fitCursor = idx + 1;
        FitEntry e = (idx < fitCache.length) ? fitCache[idx] : null;
        if (e == null || !s.equals(e.text) || e.w != rw || e.h != rh || e.startSize != size || e.maxLines != maxLines || e.tf != tf) {
            float sz = size, usedSz = sz;
            java.util.List<String> lines = null;
            for (int guard = 0; guard < 30; guard++) {
                usedSz = sz;
                p.setTextSize(sz);
                lines = wrap(s, rw, maxLines);
                float lh = sz * 1.12f;
                if (lines != null && lines.size() * lh <= rh + sz * 0.2f) break;
                sz *= 0.92f;
                lines = null;
            }
            String[] arr = (lines == null) ? new String[] {s} : lines.toArray(new String[lines.size()]);
            if (idx < fitCache.length) {
                if (e == null) { e = new FitEntry(); fitCache[idx] = e; }
                e.text = s;
                e.w = rw;
                e.h = rh;
                e.startSize = size;
                e.maxLines = maxLines;
                e.tf = tf;
                e.fittedSize = usedSz;
                e.lines = arr;
            }
            p.setTextSize(usedSz);
            float lh = usedSz * 1.12f, y = r.centerY() - (arr.length - 1) * lh / 2f + usedSz * 0.36f;
            for (int i = 0; i < arr.length; i++) {
                c.drawText(arr[i], r.centerX(), y, p);
                y += lh;
            }
            return;
        }
        float usedSz = e.fittedSize;
        String[] arr = e.lines;
        p.setTextSize(usedSz);
        float lh = usedSz * 1.12f, y = r.centerY() - (arr.length - 1) * lh / 2f + usedSz * 0.36f;
        for (int i = 0; i < arr.length; i++) {
            c.drawText(arr[i], r.centerX(), y, p);
            y += lh;
        }
    }

    /** Greedy word wrap; null when it needs more than maxLines lines or one word is wider than w. */
    private java.util.List<String> wrap(String s, float w, int maxLines) {
        if (s == null) return null;
        java.util.List<String> out = new java.util.ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (String word : s.split(" ")) {
            if (p.measureText(word) > w) return null;
            String t = cur.length() == 0 ? word : cur + " " + word;
            if (p.measureText(t) <= w) {
                cur.setLength(0);
                cur.append(t);
            } else {
                out.add(cur.toString());
                cur.setLength(0);
                cur.append(word);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out.size() <= maxLines ? out : null;
    }

    /** Home: full-width bar. Live sky + temperature, then the six item boxes and the three day boxes in one row, all the same shape. */
    private void drawHome(Canvas c, float w, float h, float t) {
        float r = h * 0.20f;
        allRect.set(0, 0, w, h);
        boolean narrow = w < h * 5.6f;          // a phone held upright: fewer, bigger boxes instead of thin slivers
        float iw = narrow ? h * 1.05f : h * 1.30f;
        background(c, allRect, r, iw / 2f, iw * 0.8f);
        if (homeClipW != w || homeClipH != h || homeClipR != r) {
            homeClipW = w; homeClipH = h; homeClipR = r;
            homeClipPath.reset();
            homeClipPath.addRoundRect(allRect, r, r, Path.Direction.CW);
        }
        c.save();
        c.clipPath(homeClipPath);
        atmosphere(c, allRect, t);
        skyAreaRect.set(0, 0, iw, h);
        sky(c, skyAreaRect, t);
        c.restore();
        p.setColor(0xffffffff);
        p.setShadowLayer(6f, 0, 2f, 0xaa000000);
        p.setTypeface(TF_BLACK);
        p.setTextSize(h * 0.34f);
        String tt = tempText();
        float tx = iw + h * 0.02f;
        c.drawText(tt, tx, h * 0.62f, p);
        p.setShadowLayer(0, 0, 0, 0);
        float x0 = tx + p.measureText(tt) + h * 0.10f, x1 = w - h * 0.06f;
        Object[][] its = items();
        int availDays = Math.min(Math.min(dMax.length, dMin.length), Math.min(dRain.length, dCode.length));
        int nDays = narrow ? 0 : Math.min(3, availDays);
        float units = its.length * 2f + nDays, cw = (x1 - x0) / units, gap = cw * 0.05f, x = x0;     // merged boxes are twice as wide
        for (int k = 0; k < its.length + nDays; k++) {
            float bw = k < its.length ? cw * 2f : cw;
            cellRect.set(x + gap, h * 0.04f, x + bw - gap, h * 0.96f);
            if (k < its.length) infoBox(c, cellRect, its[k]);
            else dayBox(c, cellRect, k - its.length, t);
            x += bw;
        }
        rim(c, allRect, r, Math.max(1.5f, h * 0.012f));
    }

    /** One forecast day: a raised glass box with a live icon (cloud drifting, drops falling from it), day, high / low, rain. */
    private void dayBox(Canvas c, RectF box, int i, float t) {
        if (i < 0 || i >= dCode.length || i >= dMax.length || i >= dMin.length || i >= dRain.length) return;
        float bh = box.height();
        int dc = dCode[i];
        int baseCol = wet(dc) ? 0xff4338ca : dc >= 3 ? 0xff6d28d9 : 0xff0369a1;
        raised(c, box, bh * 0.16f, ClaudeGloss.mix(0xff0b1328, baseCol, 0.65f));
        float ix = box.centerX(), iy = box.top + bh * 0.27f, ir = bh * 0.17f;
        float drift = (float) Math.sin(t * 0.8f + i) * ir * 0.25f;
        c.save();
        c.clipRect(box.left, box.top, box.right, box.top + bh * 0.52f);
        if (wet(dc)) {
            for (int k = 0; k < 5; k++) {           // drops falling out of the cloud
                float ph = ((t * 0.9f) + k * 0.2f + i * 0.13f) % 1f;
                drop(c, ix + drift + (k - 2) * ir * 0.38f, iy + ir * 0.35f + ph * bh * 0.20f, ir * 0.14f);
            }
            cloud(c, ix + drift, iy, ir * 1.1f, 0xffb8c0cf, 255);
        } else if (dc >= 3) {
            cloud(c, ix + drift, iy, ir * 1.1f, 0xffe5e9f0, 255);
        } else {
            sun(c, ix - (dc >= 1 ? ir * 0.3f : 0), iy, ir * 0.85f);
            if (dc >= 1) cloud(c, ix + ir * 0.3f + drift, iy + ir * 0.3f, ir * 0.7f, 0xffe5e9f0, 255);
        }
        c.restore();
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xffffffff);
        p.setShadowLayer(4f, 0, 1f, 0xaa000000);
        float u = Math.min(bh, box.width() * 1.15f), lx = box.left + u * 0.05f, rx = box.right - u * 0.05f;
        int mx = Math.round(dMax[i]), mn = Math.round(dMin[i]), rn = dRain[i];
        String rangeStr, rainStr;
        if (i < 3) {
            if (!cachedDayInit[i] || cachedDayMax[i] != mx || cachedDayMin[i] != mn) {
                cachedDayMax[i] = mx;
                cachedDayMin[i] = mn;
                cachedDayRangeStr[i] = mx + "\u00B0/" + mn + "\u00B0";
            }
            if (!cachedDayInit[i] || cachedDayRain[i] != rn) {
                cachedDayRain[i] = rn;
                cachedDayRainStr[i] = "Rain " + rn + "%";
            }
            cachedDayInit[i] = true;
            rangeStr = cachedDayRangeStr[i];
            rainStr = cachedDayRainStr[i];
        } else {
            rangeStr = mx + "\u00B0/" + mn + "\u00B0";
            rainStr = "Rain " + rn + "%";
        }
        p.setTypeface(TF_MED_BOLD);
        textRect.set(lx, box.top + bh * 0.54f, rx, box.top + bh * 0.70f);
        fitText(c, DAY_LAB[i % DAY_LAB.length], textRect, u * 0.13f, 1);
        p.setTypeface(TF_BLACK);
        textRect.set(lx, box.top + bh * 0.70f, rx, box.top + bh * 0.85f);
        fitText(c, rangeStr, textRect, u * 0.14f, 1);
        p.setTypeface(TF_MED);
        p.setColor(rn >= 50 ? 0xffbae6fd : 0xddffffff);
        textRect.set(lx, box.top + bh * 0.85f, rx, box.bottom - bh * 0.02f);
        fitText(c, rainStr, textRect, u * 0.12f, 1);
        p.setShadowLayer(0, 0, 0, 0);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** Settings: big live sky with the temperature, then the six items and three days as raised boxes, three to a row. */
    private void drawPanel(Canvas c, float w, float h, float t) {
        float r = w * 0.05f, depth = h * 0.02f;
        allRect.set(0, 0, w, h - depth);
        shadowRect.set(depth * 0.5f, depth, w, h);
        p.setColor(0x99000000);
        c.drawRoundRect(shadowRect, r, r, p);
        float hh = w * 0.30f;                       // sky band: moon / sun, temperature at the right
        background(c, allRect, r, hh * 0.75f, hh * 1.1f);
        if (panelClipW != w || panelClipH != h || panelClipR != r) {
            panelClipW = w; panelClipH = h; panelClipR = r;
            panelClipPath.reset();
            panelClipPath.addRoundRect(allRect, r, r, Path.Direction.CW);
        }
        c.save();
        c.clipPath(panelClipPath);
        atmosphere(c, allRect, t);
        skyAreaRect.set(0, 0, Math.min(hh * 1.3f, w * 0.44f), hh);
        sky(c, skyAreaRect, t);
        c.restore();
        p.setColor(0xffffffff);
        p.setShadowLayer(6f, 0, 2f, 0xaa000000);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTypeface(TF_BLACK);
        p.setTextSize(hh * 0.50f);
        c.drawText(tempText(), w - w * 0.035f, hh * 0.52f, p);       // top-right corner, clear of the sun
        p.setTextAlign(Paint.Align.LEFT);
        p.setShadowLayer(0, 0, 0, 0);

        // the six items and the three days as the same raised boxes, three to a row
        float pad = w * 0.03f, top = hh, bottom = allRect.bottom - w * 0.02f;
        Object[][] its = items();
        int availDays = Math.min(Math.min(dMax.length, dMin.length), Math.min(dRain.length, dCode.length));
        int nDays = Math.min(3, availDays), n = its.length + nDays, rowsN = (n + 2) / 3;
        float cw = (w - pad * 2) / 3f, rh = Math.min((bottom - top) / rowsN, cw * 1.12f), g = cw * 0.04f;
        for (int k = 0; k < n; k++) {
            int col = k % 3, row = k / 3;
            cellRect.set(pad + col * cw + g, top + row * rh + g, pad + (col + 1) * cw - g, top + (row + 1) * rh - g);
            if (k < its.length) infoBox(c, cellRect, its[k]);
            else dayBox(c, cellRect, k - its.length, t);
        }
        rim(c, allRect, r, Math.max(1.5f, hh * 0.01f));
    }

    private static final int ICO_PIN = 0, ICO_CAL = 1, ICO_SKY = 2, ICO_FEST = 3, ICO_RAIN = 4, ICO_WIND = 5;

    /** Raised glass: cached base/dome/rim shaders + rounded clip Path per box, with cheap matrix-shifted shine. */
    private void raised(Canvas c, RectF b, float rad, int col) {
        int slot = raisedCursor;
        RaisedCache rc = null;
        if (slot < raisedCache.length) {
            raisedCursor = slot + 1;
            rc = raisedCache[slot];
            if (rc == null) { rc = new RaisedCache(); raisedCache[slot] = rc; }
        } else {
            rc = new RaisedCache();
        }
        if (rc.bodySh == null || rc.l != b.left || rc.t != b.top || rc.r != b.right || rc.bm != b.bottom || rc.rad != rad) {
            rc.l = b.left; rc.t = b.top; rc.r = b.right; rc.bm = b.bottom; rc.rad = rad;
            float bh = b.height();
            rc.shadowR.set(b.left + 2, b.top + bh * 0.08f, b.right + 2, b.bottom + bh * 0.08f);
            float in = bh * 0.07f;
            rc.domeR.set(b.left + in, b.top + in * 0.6f, b.right - in, b.centerY());
            rc.clip.reset();
            rc.clip.addRoundRect(b, rad, rad, Path.Direction.CW);
            rc.domeSh = new LinearGradient(0, b.top, 0, b.centerY(), 0x88ffffff, 0x10ffffff, Shader.TileMode.CLAMP);
            float shSpan = Math.max(1f, bh);
            rc.shineSh = new LinearGradient(-shSpan, 0, shSpan, 0, SHINE_COLS, null, Shader.TileMode.CLAMP);
            rc.rimSh = new LinearGradient(0, b.top, 0, b.bottom, 0xeeffffff, 0x33ffffff, Shader.TileMode.CLAMP);
            rc.strokeW = Math.max(1.2f, bh * 0.035f);
            rc.col = col ^ 1; // force bodySh rebuild for new bounds
        }
        if (rc.bodySh == null || rc.col != col) {
            rc.col = col;
            rc.bodySh = new LinearGradient(0, b.top, 0, b.bottom, ClaudeGloss.mix(col, 0xffffffff, 0.15f), ClaudeGloss.mix(col, 0xff000000, 0.40f), Shader.TileMode.CLAMP);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0x66000000);
        c.drawRoundRect(rc.shadowR, rad, rad, p);
        p.setColor(0xff000000);
        p.setShader(rc.bodySh);
        c.drawRoundRect(b, rad, rad, p);
        p.setShader(rc.domeSh);
        c.drawRoundRect(rc.domeR, rad * 0.8f, rad * 0.8f, p);
        // moving shine (matrix-shifted cached shader)
        float ph = ((SystemClock.uptimeMillis() - t0) / 2600f + (b.left + b.top) / 900f) % 1f;
        float sx = b.left - b.width() * 0.4f + ph * b.width() * 1.8f;
        c.save();
        c.clipPath(rc.clip);
        shineMtx.setTranslate(sx, 0f);
        rc.shineSh.setLocalMatrix(shineMtx);
        p.setShader(rc.shineSh);
        c.drawRect(b, p);
        c.restore();
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rc.strokeW);
        p.setShader(rc.rimSh);
        c.drawRoundRect(b, rad, rad, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    /** Big drawn icons for the item tabs. */
    private void icon(Canvas c, int kind, float cx, float cy, float s) {
        p.setStyle(Paint.Style.FILL);
        p.setShadowLayer(4f, 0, 2f, 0x88000000);
        switch (kind) {
            case ICO_PIN: {
                icoPath.reset();
                icoPath.moveTo(cx, cy + s);
                icoPath.cubicTo(cx - s * 0.2f, cy + s * 0.5f, cx - s * 0.75f, cy + s * 0.05f, cx - s * 0.75f, cy - s * 0.3f);
                icoPath.cubicTo(cx - s * 0.75f, cy - s * 0.8f, cx - s * 0.4f, cy - s, cx, cy - s);
                icoPath.cubicTo(cx + s * 0.4f, cy - s, cx + s * 0.75f, cy - s * 0.8f, cx + s * 0.75f, cy - s * 0.3f);
                icoPath.cubicTo(cx + s * 0.75f, cy + s * 0.05f, cx + s * 0.2f, cy + s * 0.5f, cx, cy + s);
                p.setColor(0xffff4d6d);
                c.drawPath(icoPath, p);
                p.setShadowLayer(0, 0, 0, 0);
                p.setColor(0xffffffff);
                c.drawCircle(cx, cy - s * 0.3f, s * 0.28f, p);
                break;
            }
            case ICO_CAL: {
                icoRect1.set(cx - s * 0.85f, cy - s * 0.7f, cx + s * 0.85f, cy + s * 0.85f);
                p.setColor(0xffffffff);
                c.drawRoundRect(icoRect1, s * 0.2f, s * 0.2f, p);
                p.setShadowLayer(0, 0, 0, 0);
                p.setColor(0xffef4444);
                icoRect2.set(icoRect1.left, icoRect1.top, icoRect1.right, icoRect1.top + s * 0.45f);
                c.drawRoundRect(icoRect2, s * 0.2f, s * 0.2f, p);
                c.drawRect(icoRect1.left, icoRect1.top + s * 0.25f, icoRect1.right, icoRect1.top + s * 0.45f, p);
                p.setColor(0xff1e293b);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(TF_BLACK);
                p.setTextSize(s * 0.9f);
                long nowMs = SystemClock.elapsedRealtime();
                if (calDayStr.isEmpty() || nowMs - calDayAt >= 60_000L) {
                    calDayAt = nowMs;
                    scratchDate.setTime(System.currentTimeMillis());
                    calDayStr = calDayFmt.format(scratchDate);
                }
                c.drawText(calDayStr, cx, icoRect1.bottom - s * 0.18f, p);
                p.setTextAlign(Paint.Align.LEFT);
                break;
            }
            case ICO_SKY:
                p.setShadowLayer(0, 0, 0, 0);
                if (code < 3) {
                    if (day) sun(c, cx - s * 0.2f, cy - s * 0.15f, s * 0.6f);
                    else moon(c, cx - s * 0.2f, cy - s * 0.15f, s * 0.6f, (SystemClock.uptimeMillis() - t0) / 1000f);
                }
                if (code >= 1) cloud(c, cx + s * 0.15f, cy + s * 0.2f, s * 0.6f, 0xffe5e9f0, 255);
                break;
            case ICO_FEST: {
                p.setShadowLayer(0, 0, 0, 0);
                icoPath.reset();
                icoPath.moveTo(cx - s * 0.7f, cy + s * 0.85f);
                icoPath.lineTo(cx + s * 0.1f, cy - s * 0.6f);
                icoPath.lineTo(cx + s * 0.45f, cy + s * 0.35f);
                icoPath.close();
                p.setColor(0xfffbbf24);
                c.drawPath(icoPath, p);
                for (int i = 0; i < 7; i++) {
                    p.setColor(FEST_COLS[i % FEST_COLS.length]);
                    double a = -Math.PI / 2 + (i - 3) * 0.35;
                    c.drawCircle(cx + s * 0.25f + (float) Math.cos(a) * s * 0.75f, cy - s * 0.45f + (float) Math.sin(a) * s * 0.4f, s * 0.11f, p);
                }
                break;
            }
            case ICO_RAIN:
                p.setShadowLayer(0, 0, 0, 0);
                cloud(c, cx, cy - s * 0.25f, s * 0.62f, 0xffcbd5e1, 255);
                for (int k = -1; k <= 1; k++) drop(c, cx + k * s * 0.42f, cy + s * 0.55f, s * 0.13f);
                break;
            default: {
                p.setShadowLayer(0, 0, 0, 0);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(s * 0.16f);
                p.setColor(0xffffffff);
                for (int k = 0; k < 3; k++) {
                    float yy = cy - s * 0.45f + k * s * 0.45f, len = s * (k == 1 ? 1.5f : 1.1f);
                    icoPath.reset();
                    icoPath.moveTo(cx - s * 0.85f, yy);
                    icoPath.lineTo(cx - s * 0.85f + len, yy);
                    icoRect1.set(cx - s * 0.85f + len - s * 0.25f, yy - s * 0.5f, cx - s * 0.85f + len + s * 0.25f, yy);
                    icoPath.arcTo(icoRect1, 90, -270);
                    c.drawPath(icoPath, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
        }
        p.setShadowLayer(0, 0, 0, 0);
    }

    private void pill(Canvas c, RectF b, int c1, int c2, String text) {
        p.setColor(0xff000000);
        p.setShader(new LinearGradient(b.left, 0, b.right, 0, c1, c2, Shader.TileMode.CLAMP));
        c.drawRoundRect(b, b.height() / 2f, b.height() / 2f, p);
        p.setShader(new LinearGradient(0, b.top, 0, b.centerY(), 0x66ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(b.left + 2, b.top + 2, b.right - 2, b.centerY()), b.height() / 2f, b.height() / 2f, p);
        p.setShader(null);
        p.setColor(0xffffffff);
        p.setShadowLayer(4f, 0, 1f, 0x99000000);
        c.drawText(ellipsize(text, b.width() - b.height()), b.left + b.height() * 0.45f, b.centerY() + p.getTextSize() * 0.36f, p);
        p.setShadowLayer(0, 0, 0, 0);
    }

    private String ellipsize(String s, float max) {
        if (s == null || max <= 0) return "";
        if (p.measureText(s) <= max) return s;
        while (s.length() > 1 && p.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** 3D sun: smoothly rotating golden rays, a breathing corona, a soft halo, a limb-darkened ball and a specular highlight. */
    private void sun(Canvas c, float cx, float cy, float s) {
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;
        float breathe = 1f + 0.04f * (float) Math.sin(t * 1.3f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1.5f, s * 0.14f));
        for (int i = 0; i < 12; i++) {
            double ang = (t * 0.24) + i * (Math.PI / 6.0);
            float pulse = 1.45f + 0.28f * (float) Math.sin(t * 2.2f + i * 0.9f);
            p.setColor(i % 2 == 0 ? 0x55ffd86b : 0x38ffb347);
            c.drawLine(cx + (float) Math.cos(ang) * s * 0.98f, cy + (float) Math.sin(ang) * s * 0.98f,
                    cx + (float) Math.cos(ang) * s * pulse, cy + (float) Math.sin(ang) * s * pulse, p);
        }
        if (sunCoronaSh == null || cx != sunCx || cy != sunCy || s != sunS) {
            sunCx = cx;
            sunCy = cy;
            sunS = s;
            sunCoronaSh = new RadialGradient(cx, cy, s * 2.6f, new int[] {0x66ffd86b, 0x26ffb347, 0x00ff9800}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            sunHaloSh = new RadialGradient(cx, cy, s * 1.35f, 0xaafff3c4, 0x00fff3c4, Shader.TileMode.CLAMP);
            sunBallSh = new RadialGradient(cx - s * 0.28f, cy - s * 0.30f, s * 1.30f,
                    new int[] {0xfffffef5, 0xffffe88a, 0xffffc038, 0xfff08a1c, 0xffc2410c}, new float[] {0f, 0.25f, 0.55f, 0.85f, 1f}, Shader.TileMode.CLAMP);
            sunSpecSh = new RadialGradient(cx - s * 0.36f, cy - s * 0.40f, s * 0.45f, 0xddffffff, 0x00ffffff, Shader.TileMode.CLAMP);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff000000);
        c.save();
        c.translate(cx, cy);
        c.scale(breathe, breathe);
        c.translate(-cx, -cy);
        p.setShader(sunCoronaSh);
        c.drawCircle(cx, cy, s * 2.6f, p);                    // corona
        c.restore();
        p.setShader(sunHaloSh);
        c.drawCircle(cx, cy, s * 1.35f, p);                    // halo
        p.setShader(sunBallSh);
        c.drawCircle(cx, cy, s, p);                            // limb-darkened ball
        p.setShader(sunSpecSh);
        c.drawCircle(cx - s * 0.36f, cy - s * 0.40f, s * 0.45f, p);
        p.setShader(null);
    }

    static void clearCaches() {
        // BMP is a plain HashMap used while drawing on the UI thread; clearRam() calls this from a worker thread
        H.post(new Runnable() { @Override public void run() { BMP.clear(); } });
    }

    private static final java.util.HashMap<String, android.graphics.Bitmap> BMP = new java.util.HashMap<String, android.graphics.Bitmap>();

    private static void warmMoonTexAsync(final int d, final int W, final int Hw, final ClaudeWeather wake) {
        final String key = "mtex" + d;
        if (!WARMING.add(key)) return;
        final WeakReference<ClaudeWeather> ref = new WeakReference<ClaudeWeather>(wake);
        try {
            TEX_POOL.execute(new Runnable() {
                @Override public void run() {
                    Bitmap built = null;
                    try {
                        built = Bitmap.createBitmap(Math.max(2, W * 2), Math.max(1, Hw), Bitmap.Config.ARGB_8888);
                        drawMoonTex(new Canvas(built), W, Hw);
                    } catch (Throwable ignore) {
                        if (built != null) { try { if (!built.isRecycled()) built.recycle(); } catch (Throwable ig) {} built = null; }
                    }
                    final Bitmap ready = built;
                    H.post(new Runnable() {
                        @Override public void run() {
                            WARMING.remove(key);
                            if (ready != null && !ready.isRecycled()) {
                                if (BMP.size() > 40) BMP.clear();
                                BMP.put(key, ready);
                                ClaudeWeather v = ref.get();
                                if (v != null && v.isAttachedToWindow()) v.invalidate();
                            }
                        }
                    });
                }
            });
        } catch (Throwable t) {
            WARMING.remove(key);
        }
    }

    private static void warmCloudAsync(final String key, final int sk, final int base, final ClaudeWeather wake) {
        if (!WARMING.add(key)) return;
        final WeakReference<ClaudeWeather> ref = new WeakReference<ClaudeWeather>(wake);
        try {
            TEX_POOL.execute(new Runnable() {
                @Override public void run() {
                    Bitmap built = null;
                    try {
                        float w = sk * 2.9f, h = sk * 1.9f;
                        built = Bitmap.createBitmap(Math.max(1, Math.round(w)), Math.max(1, Math.round(h)), Bitmap.Config.ARGB_8888);
                        drawCloudRaw(new Canvas(built), w / 2f, h * 0.55f, sk, base);
                    } catch (Throwable ignore) {
                        if (built != null) { try { if (!built.isRecycled()) built.recycle(); } catch (Throwable ig) {} built = null; }
                    }
                    final Bitmap ready = built;
                    H.post(new Runnable() {
                        @Override public void run() {
                            WARMING.remove(key);
                            if (ready != null && !ready.isRecycled()) {
                                if (BMP.size() > 40) BMP.clear();
                                BMP.put(key, ready);
                                ClaudeWeather v = ref.get();
                                if (v != null && v.isAttachedToWindow()) v.invalidate();
                            }
                        }
                    });
                }
            });
        } catch (Throwable t) {
            WARMING.remove(key);
        }
    }

    /** Full moon, realistic. The detailed disc is painted once into a bitmap on a background thread; shaders and mesh vertices are cached per size. */
    private void moon(Canvas c, float cx, float cy, float s, float t) {
        int d = Math.max(16, Math.round(s * 2f));
        float R = d / 2f - 1f;
        if (moonVerts == null || cx != moonCx || cy != moonCy || R != moonR || s != moonS) {
            moonCx = cx;
            moonCy = cy;
            moonR = R;
            moonS = s;
            if (moonVerts == null) moonVerts = new float[(MOON_N + 1) * (MOON_N + 1) * 2];
            for (int i = 0; i <= MOON_N; i++) {
                double lat = -Math.PI / 2 + Math.PI * i / MOON_N;
                for (int j = 0; j <= MOON_N; j++) {
                    double lon = -Math.PI / 2 + Math.PI * j / MOON_N;
                    int k = (i * (MOON_N + 1) + j) * 2;
                    moonVerts[k] = cx + (float) (R * Math.cos(lat) * Math.sin(lon));
                    moonVerts[k + 1] = cy + (float) (R * Math.sin(lat));
                }
            }
            moonDisc.reset();
            moonDisc.addCircle(cx, cy, R, Path.Direction.CW);
            moonGlowSh = new RadialGradient(cx, cy, s * 2.1f, new int[] {0x70dbe4f6, 0x26b8c4e6, 0x00b8c4e6}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            moonLitSh = new RadialGradient(cx - R * 0.35f, cy - R * 0.4f, R * 1.55f, new int[] {0x2affffff, 0x00000000, 0x58000000}, new float[] {0f, 0.58f, 1f}, Shader.TileMode.CLAMP);
            moonLimbSh = new RadialGradient(cx, cy, R, new int[] {0x00dce8ff, 0x00dce8ff, 0x3ce8f2ff}, new float[] {0f, 0.84f, 1f}, Shader.TileMode.CLAMP);
            moonFallSh = new RadialGradient(cx - R * 0.26f, cy - R * 0.28f, R * 1.25f, new int[] {0xFFF6F5F0, 0xFFD9D6CD, 0xFFA29E96, 0xFF605D57}, new float[] {0f, 0.48f, 0.80f, 1f}, Shader.TileMode.CLAMP);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff000000);
        p.setShader(moonGlowSh);
        c.drawCircle(cx, cy, s * 2.1f, p);
        p.setShader(null);
        int W = Math.round(d * 3.14f), H = d;                  // texture = the whole surface unrolled (360 degrees by 180)
        Bitmap tex = BMP.get("mtex" + d);
        Bitmap win = null;
        if (tex != null && !tex.isRecycled()) {
            win = BMP.get("mwin" + d);
            if (win == null || win.isRecycled()) {
                try {
                    if (BMP.size() > 40) { BMP.clear(); BMP.put("mtex" + d, tex); }
                    win = Bitmap.createBitmap(Math.max(1, W / 2), Math.max(1, H), Bitmap.Config.ARGB_8888);
                    BMP.put("mwin" + d, win);
                } catch (Throwable ignore) {
                    win = null;
                }
            }
        } else {
            warmMoonTexAsync(d, W, H, this);
        }
        c.save();
        c.clipPath(moonDisc);
        if (tex != null && !tex.isRecycled() && win != null && !win.isRecycled()) {
            if (moonWinFor != win || moonWinCanvas == null) {
                moonWinFor = win;
                moonWinCanvas = new Canvas(win);
            }
            float rot = (t * 14f) % 360f;                            // the moon turns like a globe: all its faces come round, in one place
            float u0 = rot / 360f * W;
            moonWinCanvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            moonWinCanvas.drawBitmap(tex, -u0, 0, null);
            c.drawBitmapMesh(win, MOON_N, MOON_N, moonVerts, 0, null, 0, bmpPaint);
        } else {
            p.setShader(moonFallSh);
            c.drawCircle(cx, cy, R, p);
        }
        // fixed light and shade on the sphere: sunlit top-left, lighter shadow rim, and crisp silver limb highlight
        p.setShader(moonLitSh);
        c.drawCircle(cx, cy, R, p);
        p.setShader(moonLimbSh);
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);
        c.restore();
    }

    /** The unrolled moon surface (W wide = 360 degrees, H high): bright highlands, dark seas, grain and craters; drawn twice side by side. */
    private static void drawMoonTex(Canvas c, int W, int H) {
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setStyle(Paint.Style.FILL);
        q.setColor(0xffd9d6ce);
        c.drawRect(0, 0, W * 2, H, q);
        java.util.Random rn = new java.util.Random(11);
        float[][] seas = {{0.18f, 0.30f, 0.20f}, {0.26f, 0.42f, 0.16f}, {0.10f, 0.22f, 0.12f}, {0.50f, 0.34f, 0.17f}, {0.58f, 0.52f, 0.14f},
                {0.38f, 0.60f, 0.12f}, {0.74f, 0.40f, 0.18f}, {0.84f, 0.58f, 0.12f}, {0.95f, 0.30f, 0.14f}, {0.66f, 0.22f, 0.10f}};
        q.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, H * 0.04f), android.graphics.BlurMaskFilter.Blur.NORMAL));
        q.setColor(0xd2403d38);
        for (int rep = 0; rep < 2; rep++) {
            for (float[] m : seas) c.drawCircle(rep * W + m[0] * W, m[1] * H, m[2] * H, q);
        }
        q.setMaskFilter(null);
        for (int i = 0; i < 700; i++) {
            float x = rn.nextFloat() * W, y = rn.nextFloat() * H;
            boolean dark = rn.nextInt(3) != 0;
            q.setColor(dark ? ((30 + rn.nextInt(60)) << 24) | 0x2b2824 : ((40 + rn.nextInt(50)) << 24) | 0xfffdf4);
            float r = H * (0.006f + 0.016f * rn.nextFloat());
            c.drawCircle(x, y, r, q);
            c.drawCircle(x + W, y, r, q);
        }
        for (int i = 0; i < 70; i++) {
            float kx = rn.nextFloat() * W, ky = H * (0.1f + 0.8f * rn.nextFloat()), kr = H * (0.02f + 0.055f * rn.nextFloat());
            for (int rep = 0; rep < 2; rep++) {
                float x = kx + rep * W;
                q.setStyle(Paint.Style.FILL);
                q.setColor(0x704a463f);
                c.drawCircle(x, ky, kr, q);
                q.setColor(0x55201e1a);
                c.drawCircle(x + kr * 0.18f, ky + kr * 0.18f, kr * 0.78f, q);
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeWidth(Math.max(1f, kr * 0.2f));
                q.setColor(0x90fffdf2);
                c.drawArc(new RectF(x - kr, ky - kr, x + kr, ky + kr), 195, 120, false, q);
            }
        }
        q.setStyle(Paint.Style.FILL);
    }

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    private static void drawMoonDisc(Canvas c, float cx, float cy, float s) {
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setStyle(Paint.Style.FILL);
        q.setColor(0xff000000);
        q.setShader(new RadialGradient(cx, cy, s * 1.1f,
                new int[] {0xfff3f1ea, 0xffdcd9d0, 0xffb0ada6, 0xff6c6a65}, new float[] {0f, 0.45f, 0.82f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, s, q);                            // bright highlands with limb darkening
        c.save();
        Path disc = new Path();
        disc.addCircle(cx, cy, s, Path.Direction.CW);
        c.clipPath(disc);
        q.setShader(null);
        // maria: the big dark seas, built from overlapping blobs so the edges are ragged like the real ones
        float[][] seas = {
                {-0.30f, -0.34f, 0.26f}, {-0.42f, -0.22f, 0.22f}, {-0.18f, -0.40f, 0.16f},        // Imbrium
                {-0.62f, -0.02f, 0.26f}, {-0.50f, 0.14f, 0.20f}, {-0.68f, -0.18f, 0.14f},         // Procellarum
                {0.02f, -0.36f, 0.17f}, {0.16f, -0.26f, 0.15f},                                    // Serenitatis
                {0.24f, -0.04f, 0.20f}, {0.12f, 0.04f, 0.14f},                                     // Tranquillitatis
                {0.64f, -0.16f, 0.11f}, {0.50f, 0.18f, 0.12f},                                     // Crisium, Fecunditatis
                {-0.16f, 0.36f, 0.17f}, {-0.30f, 0.30f, 0.12f}, {-0.02f, 0.46f, 0.10f}};          // Nubium, Humorum
        q.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, s * 0.05f), android.graphics.BlurMaskFilter.Blur.NORMAL));
        q.setColor(0xd2403d38);
        for (float[] m : seas) c.drawCircle(cx + m[0] * s, cy + m[1] * s, m[2] * s, q);
        q.setMaskFilter(null);
        // fine grain: hundreds of small dark specks and bright spots
        java.util.Random rn = new java.util.Random(11);
        for (int i = 0; i < 420; i++) {
            double a1 = rn.nextDouble() * Math.PI * 2, rr = Math.sqrt(rn.nextDouble()) * 0.97;
            float x = cx + (float) (Math.cos(a1) * rr) * s, y = cy + (float) (Math.sin(a1) * rr) * s;
            boolean dark = rn.nextInt(3) != 0;
            q.setColor(dark ? ((30 + rn.nextInt(60)) << 24) | 0x2b2824 : ((40 + rn.nextInt(50)) << 24) | 0xfffdf4);
            c.drawCircle(x, y, s * (0.008f + 0.022f * rn.nextFloat()), q);
        }
        // craters: dark shadowed floor, a bright rim on the lit side
        for (int i = 0; i < 26; i++) {
            double a1 = rn.nextDouble() * Math.PI * 2, rr = Math.sqrt(rn.nextDouble()) * 0.9;
            float kx = cx + (float) (Math.cos(a1) * rr) * s, ky = cy + (float) (Math.sin(a1) * rr) * s, kr = s * (0.025f + 0.07f * rn.nextFloat());
            q.setStyle(Paint.Style.FILL);
            q.setColor(0x704a463f);
            c.drawCircle(kx, ky, kr, q);
            q.setColor(0x55201e1a);
            c.drawCircle(kx + kr * 0.18f, ky + kr * 0.18f, kr * 0.78f, q);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(Math.max(1f, kr * 0.2f));
            q.setColor(0x90fffdf2);
            c.drawArc(new RectF(kx - kr, ky - kr, kx + kr, ky + kr), 195, 120, false, q);
        }
        q.setStyle(Paint.Style.FILL);
        // Tycho and its bright rays across the south
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(Math.max(1f, s * 0.012f));
        q.setColor(0x38ffffff);
        for (int i = 0; i < 14; i++) {
            double a1 = i * Math.PI / 7 + 0.2;
            c.drawLine(cx + s * 0.10f, cy + s * 0.62f, cx + s * 0.10f + (float) Math.cos(a1) * s * 0.75f, cy + s * 0.62f + (float) Math.sin(a1) * s * 0.75f, q);
        }
        q.setStyle(Paint.Style.FILL);
        q.setColor(0xccfffef0);
        c.drawCircle(cx + s * 0.10f, cy + s * 0.62f, s * 0.035f, q);
        q.setShader(null);
        c.restore();
    }

    /** Realistic cumulus, painted once per size / colour on a background thread and drawn with the given alpha (fast puff fallback until ready). */
    private void cloud(Canvas c, float cx, float cy, float s, int col, int alpha) {
        if (alpha <= 0 || s <= 0f) return;
        int base = col & 0xffffff;
        // coarse size steps: the bitmap is scaled to fit anyway. 4px steps missed the cache on almost every animated
        // frame and repainted 150 blurred puffs on the UI thread (2s freezes on Home)
        int sk = Math.max(32, Math.round(s / 48f) * 48);
        String key = "cloud" + sk + "_" + base;
        Bitmap bm = BMP.get(key);
        if (bm == null || bm.isRecycled()) {
            warmCloudAsync(key, sk, base, this);
            int al = Math.min(255, alpha);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor((Math.round(al * 0.85f) << 24) | base);
            c.drawCircle(cx - s * 0.48f, cy + s * 0.12f, s * 0.42f, p);
            c.drawCircle(cx, cy - s * 0.08f, s * 0.56f, p);
            c.drawCircle(cx + s * 0.52f, cy + s * 0.14f, s * 0.40f, p);
            return;
        }
        float w = sk * 2.9f, h = sk * 1.9f;
        float k = s / sk;
        bmpPaint.setAlpha(Math.min(255, alpha));
        c.save();
        c.translate(cx, cy);
        c.scale(k, k);
        c.drawBitmap(bm, -w / 2f, -h * 0.55f, bmpPaint);
        c.restore();
        bmpPaint.setAlpha(255);
    }

    /** Cumulus from ~60 soft puffs: flat grey-blue base, a billowing top, every puff shaded from the sun side; bright crowns on top. */
    static void drawCloudRaw(Canvas c, float cx, float cy, float s, int base) {
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setStyle(Paint.Style.FILL);
        java.util.Random rn = new java.util.Random(21);
        int n = 70;
        float[][] pf = new float[n][3];
        for (int i = 0; i < n; i++) {
            float u = rn.nextFloat() * 2f - 1f;                              // across the cloud
            float envelope = (0.70f + 0.16f * (float) Math.sin(u * 7.3f + 1.1f) + 0.08f * (float) Math.sin(u * 17f)) * (float) Math.pow(1f - u * u, 0.6f);     // lumpy top, like real cumulus
            float v = (float) Math.pow(rn.nextFloat(), 0.8f);                // 0 base .. 1 top
            float rad = (0.08f + 0.17f * rn.nextFloat() * rn.nextFloat() + 0.05f * rn.nextFloat()) * (0.55f + 0.6f * (1f - Math.abs(u)));
            pf[i][0] = u * 1.05f;
            pf[i][1] = 0.16f - v * envelope;                                  // y (up is negative)
            pf[i][2] = rad;
        }
        // lower puffs first, so higher ones overlap them
        java.util.Arrays.sort(pf, new java.util.Comparator<float[]>() {
            @Override public int compare(float[] a, float[] b) {
                return Float.compare(b[1], a[1]);
            }
        });
        int shade = ClaudeGloss.mix(0xff000000 | base, 0xff7d8aa6, 0.75f);
        pt.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, s * 0.045f), android.graphics.BlurMaskFilter.Blur.NORMAL));
        for (float[] f : pf) {
            float px = cx + f[0] * s, py = cy + f[1] * s, pr = f[2] * s;
            float depth = Math.max(0f, Math.min(1f, (f[1] + 0.62f) / 0.80f));       // 0 high .. 1 low in the cloud
            int mid = ClaudeGloss.mix(0xffffffff, shade, 0.25f + 0.65f * depth);
            int edge = ClaudeGloss.mix(mid, shade, 0.55f);
            pt.setColor(0xff000000);
            pt.setShader(new RadialGradient(px - pr * 0.38f, py - pr * 0.5f, pr * 1.45f, new int[] {0xffffffff, mid, edge}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(px, py, pr, pt);
        }
        // sunlit crowns
        pt.setShader(null);
        pt.setColor(0x80ffffff);
        for (int i = n - 1; i > n - 30; i--) c.drawCircle(cx + pf[i][0] * s - pf[i][2] * s * 0.25f, cy + pf[i][1] * s - pf[i][2] * s * 0.32f, pf[i][2] * s * 0.42f, pt);
        // soft flat underside
        pt.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, s * 0.10f), android.graphics.BlurMaskFilter.Blur.NORMAL));
        pt.setColor(0x445f6e8c);
        c.drawOval(new RectF(cx - s * 0.95f, cy + s * 0.12f, cx + s * 0.95f, cy + s * 0.40f), pt);
        pt.setMaskFilter(null);
    }
}
