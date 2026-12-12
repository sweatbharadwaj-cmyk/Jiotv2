package com.jio.jioplay.jiotvplustwo;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentCallbacks2;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;

/**
 * The ClaudePills carousel home, laid out like a modern TV launcher:
 * top right a row of 3D glass pills (RAM that cleans on click, storage, weather that opens full screen, festivals);
 * in the middle the app cards with a neon FOCUS frame, edge arrows and position dots; bottom left a music widget that
 * shows and controls whatever app is playing; bottom right round 3D icon buttons (Inputs, Wi-Fi, Bluetooth, Sound,
 * Settings). ClaudePills owns the remote navigation between its own views (see {@link #dispatch}).
 */
final class ClaudePills {
    static final int PINK = 0xFFFF4FA3;

    private final Activity act;
    private final FrameLayout root;
    private final float d;
    private final int sw, sh;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable backToGrid = () -> { };

    private View tintBg;
    private int tint = 0xFF861452;
    private WaveField waves;
    private ValueAnimator tintAnim;

    private MeterGauge ram;
    private TextView ramFree, storFree, storUsed, cpuLine, cpuApp;
    private MeterGauge cpuRing;

    /** Turn the pill animations off while the wheel is moving (they cost frames), and on again when it rests. */
    void animate(boolean on) {
        live = on;
        if (sky != null) sky.setPaused(!on);
        if (on) for (View v : animated) v.invalidate();
    }
    private long[] lastCpu;

    /** CPU load in percent: the kernel's counters when the app may read them, else the load average per core. */
/** The vivid colour of a logo picture: its pixels averaged by how colourful they are, so greys and the white shine do not wash it out. */
    static int vivid(Bitmap bm, int fallback) {
        if (bm == null || bm.isRecycled()) return fallback;
        int w = bm.getWidth(), h = bm.getHeight(), step = Math.max(1, Math.min(w, h) / 40);
        double r = 0, g = 0, b = 0, wt = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int p = bm.getPixel(x, y);
                if (Color.alpha(p) < 200) continue;
                Color.colorToHSV(p, hsv);
                if (hsv[2] < 0.25f) continue;
                double k = hsv[1] * hsv[1] * (0.4 + hsv[2]);
                r += Color.red(p) * k; g += Color.green(p) * k; b += Color.blue(p) * k; wt += k;
            }
        }
        return wt < 0.5 ? fallback : Color.rgb((int) (r / wt), (int) (g / wt), (int) (b / wt));
    }

    private long lastProcCpu = -1, lastProcWall;

    /** CPU share of this app alone (the system-wide counters are closed to apps): its own CPU time over the wall time, per core. */
    private static int coreCount;

    private static int cores() {
        if (coreCount == 0) {
            int n = 0;
            try {
                String[] names = new File("/sys/devices/system/cpu").list();
                if (names != null) for (String s : names) if (s.matches("cpu\\d+")) n++;
            } catch (Throwable ignored) {
            }
            coreCount = Math.max(Math.max(1, n), Runtime.getRuntime().availableProcessors());
        }
        return coreCount;
    }

    private int appCpuPct() {
        // this app's own CPU time from /proc/self/stat (utime + stime, 100 ticks a second) over the wall time, per core
        try (BufferedReader r = new BufferedReader(new java.io.FileReader("/proc/self/stat"))) {
            String line = r.readLine();
            String[] f = line.substring(line.lastIndexOf(')') + 2).split(" ");
            long cpuMs = (Long.parseLong(f[11]) + Long.parseLong(f[12])) * 10L, wall = SystemClock.elapsedRealtime();
            int pct = -1;
            if (lastProcCpu >= 0 && wall > lastProcWall) pct = (int) Math.min(100, Math.round(100.0 * (cpuMs - lastProcCpu) / (wall - lastProcWall) / cores()));
            lastProcCpu = cpuMs;
            lastProcWall = wall;
            return pct;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private int cpuNow() {
        try (BufferedReader r = new BufferedReader(new java.io.FileReader("/proc/stat"))) {
            String[] p = r.readLine().trim().split("\\s+");
            long idle = Long.parseLong(p[4]) + Long.parseLong(p[5]), total = 0;
            for (int i = 1; i <= 8 && i < p.length; i++) total += Long.parseLong(p[i]);
            long[] prev = lastCpu;
            lastCpu = new long[] {idle, total};
            if (prev != null && total > prev[1]) return (int) Math.max(0, Math.min(100, 100 * (1 - (idle - prev[0]) / (double) (total - prev[1]))));
        } catch (Throwable ignored) {
        }
        try (BufferedReader r = new BufferedReader(new java.io.FileReader("/proc/loadavg"))) {
            double la = Double.parseDouble(r.readLine().split(" ")[0]);
            return (int) Math.max(0, Math.min(100, la * 100 / cores()));
        } catch (Throwable ignored) {
            return -1;
        }
    }
    private MeterGauge storBar;
    private TextView wCity, wToday, wDesc, wYestLbl, wYestT, wTomLbl, wTomT;
    private int wTodayAvailW, wDaysAvailW;
    private boolean wCompact;
    private String weatherLocKey = "";
    private final Runnable weatherLocCb = this::onWeatherLocationUpdate;
    private SkyArt sky;
    private final TextView[] festName = new TextView[3], festWhen = new TextView[3], festDay = new TextView[3];
    private final List<String[]> festAll = new ArrayList<>();
    private JSONObject weather;
    private Dots dots;
    private TextView songTitle, songSub, playBtn;
    private Disc disc;
    private Wave wave;
    private MediaController controller;
    private boolean sessionAccess = true;

    private final List<View> top = new ArrayList<>(), bottom = new ArrayList<>();
    private int lastTop = 0, lastBottom = 1;
    private FrameLayout overlay;
    private long lastKeyTime;
    private int lastKeyCode;
    /** False while another app is in front: every animated view stops redrawing, so app launches and Home stay quick. */
    static volatile boolean live = true;
    /** Frame time of the background waves: they redraw the whole screen, so they run slowly (TV CPU). */
    static final long WAVE_MS = 400;
    /** Frame time of the live sky (moon / sun / clouds). */
    static final long SKY_MS = 66;
    /** How far the sky surface reaches above the weather pill (room for the top of the moon / sun and its glow). */
    static final int SKY_TOP_DP = 6;
    private final List<View> animated = new ArrayList<>();
    private final List<Orb> orbs = new ArrayList<>();
    private View musicGlow;

    /** The live pills, for {@link #appVisible}. */
    private static ClaudePills current;
    /** False while S.TV+ is not in front: the pill timers park instead of re-posting. */
    static volatile boolean visible = true;
    private volatile boolean parkAudio, parkRotate, parkRefresh, parkScores, parkWeather, parkFest, parkClock;
    private static long lastTrimBgAt;
    private final Runnable pollAudioR = this::pollAudio;
    private final Runnable weatherR = this::fetchWeather;
    private final Runnable festR = this::fetchFestivals;

    /** Called from the app lifecycle: false parks every pill timer, true restarts the parked ones. */
    static void appVisible(boolean on) {
        visible = on;
        ClaudePills p = current;
        if (p == null || p.dead) return;
        if (on && !ClaudeHome.showing()) p.resumeTimers();
        else p.setLive(on);
    }

    /** Frees per-instance pill caches on minor trims; static celestial/sport bitmaps stay warm until destroy() or TRIM_MEMORY_COMPLETE. */
    static void trimMemory() {
        trimMemory(0);
    }

    static void trimMemory(int level) {
        try {
            boolean complete = level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE;
            if (complete) {
                SkyArt.releaseStatic();
                SportsArt.releaseCache();
            }
            ClaudePills p = current;
            if (p != null) {
                if (p.tintBg != null && p.tintBg.getBackground() instanceof NightGlow) {
                    ((NightGlow) p.tintBg.getBackground()).release();
                }
                if (p.sky != null) {
                    p.sky.release();
                }
                if (complete && p.face != null) {
                    p.face.release();
                }
            }
        } catch (Throwable ignore) {}
    }

    /** Re-posts every timer that parked while the app was in the background (removeCallbacks first: no doubles). */
    private void resumeTimers() {
        if (parkClock) { parkClock = false; ui.removeCallbacks(clockTick); tickClock(); }
        if (parkAudio) { parkAudio = false; ui.removeCallbacks(pollAudioR); ui.postDelayed(pollAudioR, 500); }
        if (parkRotate) { parkRotate = false; ui.removeCallbacks(scRotate); ui.postDelayed(scRotate, 6000); }
        if (parkRefresh) { parkRefresh = false; ui.removeCallbacks(refreshTick); ui.postDelayed(refreshTick, 500); }
        if (parkScores) { parkScores = false; ui.removeCallbacks(scFetch); ui.postDelayed(scFetch, 1000); }
        if (parkWeather) { parkWeather = false; ui.removeCallbacks(weatherR); ui.postDelayed(weatherR, 2000); }
        if (parkFest) { parkFest = false; ui.removeCallbacks(festR); ui.postDelayed(festR, 3000); }
    }

    void setLive(boolean on) {
        live = on;
        if (on && !dead) resumeTimers();
        if (on) {
            long now = SystemClock.uptimeMillis();
            if (now - lastTrimBgAt > 60_000L) {
                lastTrimBgAt = now;
                ui.postDelayed(this::trimBackground, 1500);
            }
            // back on Home the apps always have the focus. Checked again after the window has its focus back: at onResume
            // the focus is often not restored yet, and a pill kept it, so OK cleaned RAM instead of opening the app.
            Runnable toApps = () -> {
                View f = act.getCurrentFocus();
                if (overlay == null && !ClaudeSet.showing() && (f == null || top.contains(f) || bottom.contains(f))) leave();
            };
            toApps.run();
            ui.postDelayed(toApps, 250);
            ui.postDelayed(toApps, 800);
            for (View v : animated) v.invalidate();
        }
    }

    /** TABLET: a rich, saturated version of a colour (pale logo colours made the cards look washed out). */
    static int richer(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(1f, hsv[1] * 1.35f + 0.25f);
        hsv[2] = Math.max(0.78f, Math.min(1f, hsv[2] * 1.1f));
        return Color.HSVToColor(0xFF, hsv);
    }

    /**
     * Bright vivid jewel AppWash matching Launcher v40:
     * baseS >= 0.70f, baseV 0.58f..0.88f, zero midnight mud, vivid wide 0.72f*w central glow.
     */
    static android.graphics.drawable.Drawable premiumBg(int accent, int w, int h) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        float baseS = Math.max(0.70f, Math.min(0.92f, hsv[1] > 0.1f ? hsv[1] : 0.78f));
        float baseV = Math.max(0.58f, Math.min(0.88f, hsv[2] * 1.12f));
        int richMid = Color.HSVToColor(0xFF, new float[] {hsv[0], baseS, baseV});
        int edgeCol = Color.HSVToColor(0xFF, new float[] {hsv[0], Math.max(0.62f, baseS * 0.92f), Math.max(0.46f, baseV * 0.84f)});
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {
                edgeCol,
                richMid,
                edgeCol
        });
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[] {
                (0xFF << 24) | (richMid & 0xFFFFFF),
                (0xE0 << 24) | (edgeCol & 0xFFFFFF),
                0x000A1024
        });
        glow.setGradientCenter(0.5f, 0.44f);
        glow.setGradientRadius(Math.max(w * 0.72f, Math.max(w, h) * 0.64f));
        GradientDrawable vig = new GradientDrawable();
        vig.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        vig.setColors(new int[] {0x00060914, 0x16060914, 0x58060914});
        vig.setGradientCenter(0.5f, 0.48f);
        vig.setGradientRadius(Math.max(w, h) * 0.86f);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {base, glow, vig});
    }

    /** Crystal-clear glass plate: near-zero interior tint, crisp edge bevel rim, zero white fog. */
    static android.graphics.drawable.Drawable glassPlate(float rad, float d) {
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x0CFFFFFF, 0x04FFFFFF, 0x06000000});
        fill.setCornerRadius(rad);
        GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(rad);
        rim.setStroke(Math.max(2, Math.round(1.4f * d)), 0x77FFFFFF);
        GradientDrawable shadeBottom = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x00000000, 0x28000000});
        shadeBottom.setCornerRadius(rad);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {fill, shadeBottom, rim});
    }

    /** TABLET: colourful glass card: deep diagonal colour, a bright glass sheen on the top-left, a glowing coloured rim. */
    static android.graphics.drawable.Drawable glassCard(int base, float rad, float dn) {
        int c = richer(base);
        Float hue = null;
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[0] = (hsv[0] + 28f) % 360f;                                          // a second, neighbouring hue for depth
        int c2 = Color.HSVToColor(0xFF, hsv);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {lighten(c, 0.22f), c, mix(c2, 0xFF000000, 0.35f)});
        body.setCornerRadius(rad);
        GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0x88FFFFFF, 0x22FFFFFF, 0x00FFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(rad);
        GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(rad);
        rim.setStroke(Math.max(2, Math.round(2.2f * dn / 1.6f)), lighten(c, 0.45f) & 0xCCFFFFFF);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {body, sheen, rim});
        l.setLayerInset(1, 0, 0, 0, 0);
        return l;
    }

    ClaudePills(Activity a, FrameLayout root) {
        this.act = a;
        this.root = root;
        current = this;
        float mult = a.getResources().getConfiguration().smallestScreenWidthDp >= 600 ? 1.3f : 1.0f;
        this.d = a.getResources().getDisplayMetrics().density * mult;      // TABLET: bigger pills and music buttons; phone: native density
        // owner (Infinix X6815, 1080x2460 with a camera cut-out): the real Home area is smaller than the display (cut-out and
        // navigation bar take ~250 px of the width), but every pill is placed from the display size, so the top pills sat to one
        // side and the Menu button ran off the right edge. ClaudeHome measures the real area after layout and rebuilds once.
        boolean fit = fitW > 0 && fitH > 0;
        int dw = a.getResources().getDisplayMetrics().widthPixels, dh = a.getResources().getDisplayMetrics().heightPixels;
        this.sw = fit ? Math.max(fitW, fitH) : Math.max(dw, dh);      // the app is landscape: also when it is built just before the screen turns
        this.sh = fit ? Math.min(fitW, fitH) : Math.min(dw, dh);
    }

    /** Real size of the Home area in pixels (0 until measured). */
    static int fitW, fitH;

    /** Vertical centre of the app row, as a share of the screen height (Carousel places the row there). */
    static final float ROW_Y = 0.535f;
    /** Card size in dp (AppAdapter uses it for the single row). */
    static final int CARD_W_DP = 180, CARD_H_DP = 240;

    /** S.TV+ Home: only the six top pills (watch, weather, festivals, RAM, speed, storage), with the remote moving between them. */
    void installTop(Runnable backToGrid) {
        live = true;                                   // an earlier Home that closed had switched the animations off for good
        dead = false;
        this.backToGrid = backToGrid;
        buildTopPanel();
        refreshSystem();
        ui.postDelayed(new Runnable() { @Override public void run() { if (!dead) refreshSystem(); } }, 2500);      // the CPU needs two readings
        fetchWeather();
        fetchScores();
        fetchFestivals();
        armed(false);
    }

    private boolean dead;
    private int musicX = 0;

    /** The music widget, bottom-left (title, waveform, previous / play / next that work for any music app). */
    void installMusic() {
        musicX = dp(16);
        buildMusic();
        buildMenuOrb();
        startMedia();
        pollAudio();
        armed(false);
    }

    /** The Menu button in the bottom-right corner: the launcher's dark frosted glass orb only (no text label). */
    private void buildMenuOrb() {
        int s = Math.round(dp(38) * Math.max(0.8f, phoneK()));
        final Orb o = new Orb(act, d, Orb.SETTINGS);
        o.setElevation(8 * d);
        root.addView(o, at(sw - s - dp(10), sh - s - dp(12), s, s));
        focusable(o, 1.2f, () -> ClaudeCornerGear.opens(act, "HOME").onClick(o));
        bottom.add(o);
        orbs.add(o);
        animated.add(o);
    }

    /** 1 on a tablet; below 1 on a phone (short side under 600dp), so the bottom widgets fit under the cards. */
    private float phoneK() {
        float shDp = sh / act.getResources().getDisplayMetrics().density;
        return shDp >= 600f ? 1f : Math.max(0.55f, shDp / 580f);
    }

    boolean hasBottom() { return !bottom.isEmpty(); }

    boolean onLastBottom() {
        View f = act.getCurrentFocus();
        return !bottom.isEmpty() && f == bottom.get(bottom.size() - 1);
    }

    /** Home goes away: stop every timer and animation of the pills. */
    void destroy() {
        dead = true;
        live = false;
        ClaudeWeather.removeListener(weatherLocCb);
        ui.removeCallbacksAndMessages(null);
        closeOverlay();
        trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
        animated.clear();
        orbs.clear();
        top.clear();
        bottom.clear();
        tintBg = null;
        if (current == this) current = null;
    }

    /** True when the remote focus is on one of the pills (or a full-screen page of them is open). */
    boolean hasFocus() {
        View f = act.getCurrentFocus();
        return overlay != null || top.contains(f) || bottom.contains(f);
    }

    void install(TextView heroName, Runnable backToGrid) {
        this.backToGrid = backToGrid;
        tintBg = new View(act);
        root.addView(tintBg, 0, new FrameLayout.LayoutParams(-1, -1));
        paintTint(tint);
        // (background waves removed: they redrew the whole screen and overloaded the TV)


        if (heroName.getParent() instanceof View) ((View) heroName.getParent()).setVisibility(View.INVISIBLE);   // the cards carry the names
        buildTopPanel();
        buildFocusDecor();
        buildMusic();
        buildCornerButtons();
        refreshSystem();
        fetchWeather();
        fetchFestivals();
        startMedia();
        pollAudio();
        armed(false);
    }

    // ------------------------------------------------------------------------------------------ remote navigation

    /** Up from the app row: the top pills. */
    void focusTop() {
        if (top.isEmpty()) {
            leave();
            return;
        }
        armed(true);
        top.get(Math.min(lastTop, top.size() - 1)).requestFocus();
    }

    /**
     * ClaudePills's views take focus only while the remote is on them: otherwise Android would hand the first focus of the
     * window (or a lost focus) to the RAM pill instead of the apps.
     */
    private void armed(boolean on) {
        for (View v : top) v.setFocusable(on);
        for (View v : bottom) v.setFocusable(on);
    }

    private void leave() {
        backToGrid.run();
        armed(false);
    }

    /** Down from the app row: the bottom row (music buttons and the corner icons). */
    void focusBottom() {
        armed(true);
        if (!bottom.isEmpty()) bottom.get(Math.min(lastBottom, bottom.size() - 1)).requestFocus();
    }

    /**
     * Keys while the focus is on one of ClaudePills's views, or while the full-screen weather / festival page is open.
     * Left/Right walk the row, Up/Down go back to the apps. OK falls through so the focused view clicks.
     */
    boolean dispatch(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean up = e.getAction() == KeyEvent.ACTION_UP;
        if (overlay != null) {
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE
                    || code == KeyEvent.KEYCODE_HOME) return false;
            if (up && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER)) closeOverlay();
            return true;
        }
        View f = act.getCurrentFocus();
        int ti = top.indexOf(f), bi = bottom.indexOf(f);
        if (ti < 0 && bi < 0) return false;
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (down && e.getRepeatCount() == 0 && f != null && f.isClickable()) f.performClick();
            return true;
        }
        if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT
                && code != KeyEvent.KEYCODE_DPAD_UP && code != KeyEvent.KEYCODE_DPAD_DOWN) return false;
        if (!down) return true;
        if (e.getEventTime() == lastKeyTime && code == lastKeyCode) return true;   // the same press delivered twice
        lastKeyTime = e.getEventTime();
        lastKeyCode = code;
        List<View> row = ti >= 0 ? top : bottom;
        int i = ti >= 0 ? ti : bi;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT && i > 0) row.get(i - 1).requestFocus();
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT && i < row.size() - 1) row.get(i + 1).requestFocus();
        else if (code == KeyEvent.KEYCODE_DPAD_UP && bi >= 0) { leave(); return true; }
        else if (code == KeyEvent.KEYCODE_DPAD_DOWN && ti >= 0) { leave(); return true; }
        if (ti >= 0) lastTop = top.indexOf(act.getCurrentFocus()) >= 0 ? top.indexOf(act.getCurrentFocus()) : lastTop;
        if (bi >= 0) lastBottom = bottom.indexOf(act.getCurrentFocus()) >= 0 ? bottom.indexOf(act.getCurrentFocus()) : lastBottom;
        return true;
    }

    private void applyFocusRing(View x, boolean has) {
        if (android.os.Build.VERSION.SDK_INT < 23 || x instanceof Orb) return;
        final int TAG_ORIG_FG = 0x7f0b0010;
        if (has) {
            Drawable orig = x.getForeground();
            if (x.getTag(TAG_ORIG_FG) == null && orig != null && !(orig instanceof LayerDrawable && ((LayerDrawable) orig).getNumberOfLayers() > 1 && "pill_ring".equals(x.getTag(0x7f0b0011)))) {
                x.setTag(TAG_ORIG_FG, orig);
            }
            Drawable base = (Drawable) x.getTag(TAG_ORIG_FG);
            GradientDrawable ring = new GradientDrawable();
            ring.setCornerRadius(18 * d);
            ring.setStroke(Math.max(3, Math.round(3f * d)), 0xFF22D3EE);
            ring.setColor(0x1E22D3EE);
            x.setTag(0x7f0b0011, "pill_ring");
            x.setForeground(base != null ? new LayerDrawable(new Drawable[] {base, ring}) : ring);
        } else {
            x.setTag(0x7f0b0011, null);
            x.setForeground((Drawable) x.getTag(TAG_ORIG_FG));
        }
    }

    private void focusable(View v, float grow, Runnable click) {
        final float safeGrow = (v instanceof Orb) ? grow : Math.min(grow, 1.04f);
        v.setFocusable(false);
        v.setClickable(true);
        v.setOnClickListener(x -> click.run());
        v.setOnFocusChangeListener((x, has) -> {
            x.animate().scaleX(has ? safeGrow : 1f).scaleY(has ? safeGrow : 1f).translationZ(has ? 10 * d : 0f)
                    .setInterpolator(new OvershootInterpolator(1.6f)).setDuration(140).start();
            if (x instanceof Orb) ((Orb) x).focus = has;
            else applyFocusRing(x, has);
            x.invalidate();
        });
    }

    // ------------------------------------------------------------------------------------------ background

    /** Deep blue-violet night, warmed a little by the selected app's colour. */
    void setTint(int color) {
        if (tintBg == null) return;
        final int from = tint, to = 0xFF000000 | color;
        if (from == to) return;
        if (tintAnim != null) tintAnim.cancel();
        tintAnim = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
        tintAnim.setDuration(380);
        tintAnim.addUpdateListener(a -> paintTint((Integer) a.getAnimatedValue()));
        tintAnim.start();
    }

    private void paintTint(int c) {
        tint = c;
        tintBg.setBackground(new NightGlow(c, new int[] {0xFF040A26, 0xFF14125A, 0xFF2B1470, 0x663B82F6, 0x558B5CF6}));
    }

    /** Background: vertical night gradient plus a blue glow left and a violet glow right, like light behind glass. */
    private static final class NightGlow extends Drawable {
        private final int c;
        private final int[] pal;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        NightGlow(int c, int[] pal) { this.c = c; this.pal = pal; }

        private Bitmap cache;

        void release() {
            if (cache != null) {
                try { if (!cache.isRecycled()) cache.recycle(); } catch (Throwable ignore) {}
                cache = null;
            }
        }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (cache == null || cache.isRecycled() || cache.getWidth() != b.width() || cache.getHeight() != b.height()) {
                release();
                // painted once into a picture: the gradients and bokeh cost many full-screen passes, now one copy per frame
                try {
                    cache = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.RGB_565);
                    paint(new Canvas(cache), new Rect(0, 0, b.width(), b.height()));
                } catch (Throwable ignore) {
                    release();
                    paint(cv, b);
                    return;
                }
            }
            cv.drawBitmap(cache, b.left, b.top, null);
        }

        private void paint(Canvas cv, Rect b) {
            // diagonal plum -> wine -> ember, lightly tinted by the selected app, with a rose and an amber glow
            p.setDither(true);
            // 1. the base: a diagonal three-colour gradient of the part of the day / the weather
            int[] rich = {0xFF04060E, 0xFF14125A, 0xFF3A1470, 0xFF0B8A5E, 0xFFA67C10, 0xFF1B1030, 0xFF050508};      // black, navy, violet, emerald, gold, plum, black
            for (int i = 0; i < rich.length; i++) rich[i] = mix(rich[i], c, 0.05f);
            p.setShader(new LinearGradient(0, b.height() * 0.2f, b.width(), b.height() * 0.8f, rich,
                    new float[] {0f, 0.16f, 0.34f, 0.52f, 0.70f, 0.86f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            // 2. a soft halo of the selected app's own colour behind the middle of the wheel
            p.setShader(new RadialGradient(b.width() * 0.5f, b.height() * 0.52f, b.width() * 0.42f,
                    new int[] {(0x70 << 24) | (mix(c, 0xFFFFFFFF, 0.15f) & 0xFFFFFF), (0x28 << 24) | (c & 0xFFFFFF), 0x00000000},
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            // 3. two coloured lights in the lower corners and one at the top
            p.setShader(new RadialGradient(0f, b.height(), b.width() * 0.38f, 0x66FF2D95, 0x00FF2D95, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(new RadialGradient(b.width(), b.height(), b.width() * 0.38f, 0x5522D3EE, 0x0022D3EE, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(new RadialGradient(b.width() * 0.10f, b.height() * 0.78f, b.width() * 0.42f, 0xAA00E676, 0x0000E676, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);                                                  // green glow, lower left
            p.setShader(new RadialGradient(b.width() * 0.92f, b.height() * 0.22f, b.width() * 0.36f, 0xAAFFC21A, 0x00FFC21A, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);                                                  // golden glow, upper right
            p.setShader(new RadialGradient(b.width() * 0.62f, b.height() * 0.95f, b.width() * 0.30f, 0x77FFEB3B, 0x00FFEB3B, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);                                                  // yellow glow, bottom
            // 4. a dark edge all round, so the pills stand out of the middle
            p.setShader(new RadialGradient(b.width() * 0.5f, b.height() * 0.5f, b.width() * 0.75f,
                    new int[] {0x00000000, 0x00000000, 0x88000000}, new float[] {0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(new RadialGradient(b.width() * 0.20f, b.height() * 0.70f, b.width() * 0.45f, pal[3], pal[3] & 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(new RadialGradient(b.width() * 0.85f, b.height() * 0.30f, b.width() * 0.40f, pal[4], pal[4] & 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            p.setShader(new LinearGradient(0, b.height() * 0.6f, 0, b.height(), 0x00000000, 0x553A0620, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            // soft bokeh lights floating in the background, like an out-of-focus city at dusk
            float[][] bk = {{0.08f, 0.55f, 0.06f, 0x33}, {0.18f, 0.88f, 0.04f, 0x28}, {0.33f, 0.30f, 0.03f, 0x22}, {0.47f, 0.92f, 0.05f, 0x2A},
                    {0.62f, 0.26f, 0.035f, 0x24}, {0.74f, 0.80f, 0.07f, 0x2E}, {0.88f, 0.60f, 0.045f, 0x26}, {0.96f, 0.95f, 0.05f, 0x30},
                    {0.27f, 0.68f, 0.025f, 0x2A}, {0.55f, 0.55f, 0.02f, 0x20}};
            int[] tone = {0xFFFFE082, 0xFFB9F6CA, 0xFFFFF59D, 0xFFFFD54F};      // gold, mint green, yellow, amber bokeh
            for (int i = 0; i < bk.length; i++) {
                float bx = b.width() * bk[i][0], by = b.height() * bk[i][1], br = b.width() * bk[i][2];
                int t = tone[i % tone.length], a = (int) bk[i][3];
                p.setShader(new RadialGradient(bx, by, br, new int[] {Color.argb(a, Color.red(t), Color.green(t), Color.blue(t)),
                        Color.argb(a / 2, Color.red(t), Color.green(t), Color.blue(t)), 0x00FFFFFF}, new float[] {0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
                cv.drawCircle(bx, by, br, p);
            }
            p.setShader(null);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ------------------------------------------------------------------------------------------ helpers

    private TextView tv(String text, float sp, int color, boolean bold) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setShadowLayer(6f, 0f, 2f, 0x99000000);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** Clean 3D capsule: jewel gradient, subtle 42% crystal top gloss & dark bottom depth, colored rim without white haze. */
    static Drawable glossy(final float rad, int top, int bottom, int rim) {
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
        body.setCornerRadius(rad);
        int safeRim = ((rim >>> 24) > 0x80 && (rim & 0x00FFFFFF) == 0x00FFFFFF) ? ((0x55 << 24) | (top & 0x00FFFFFF)) : rim;
        body.setStroke(Math.max(1, Math.round(1.4f)), safeRim);
        Drawable sheen = new Drawable() {
            private final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path clip = new Path();
            private final RectF rf = new RectF();
            private final int[] topCols = new int[] {0x2EFFFFFF, 0x0EFFFFFF, 0x00FFFFFF};
            private final float[] topStops = new float[] {0f, 0.50f, 1f};
            private LinearGradient shTop, shBot;
            private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                int bw = b.width(), bh = b.height();
                if (bw <= 2 || bh <= 2) return;
                if (bw != lastW || bh != lastH || b.left != lastL || b.top != lastT || shTop == null) {
                    lastL = b.left; lastT = b.top; lastW = bw; lastH = bh;
                    float w = bw, h = bh;
                    rf.set(b.left + 1f, b.top + 1f, b.right - 1f, b.bottom - 1f);
                    float rr = Math.min(rad, Math.min(w, h) * 0.5f);
                    clip.reset();
                    clip.addRoundRect(rf, rr, rr, Path.Direction.CW);
                    shTop = new LinearGradient(0, rf.top, 0, rf.top + h * 0.42f, topCols, topStops, Shader.TileMode.CLAMP);
                    shBot = new LinearGradient(0, rf.bottom - h * 0.34f, 0, rf.bottom, 0x00000000, 0x26000000, Shader.TileMode.CLAMP);
                }
                c.save();
                c.clipPath(clip);
                gp.setStyle(Paint.Style.FILL);
                gp.setShader(shTop);
                c.drawRect(rf.left, rf.top, rf.right, rf.top + lastH * 0.42f, gp);
                gp.setShader(shBot);
                c.drawRect(rf.left, rf.bottom - lastH * 0.34f, rf.right, rf.bottom, gp);
                gp.setShader(null);
                c.restore();
            }
            @Override public void setAlpha(int a) {}
            @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
        return new LayerDrawable(new Drawable[] {body, sheen});
    }

    private FrameLayout weatherPill;

    /**
     * The weather pill's sky follows the sun and the moon: deep frosted #B80B1328 backdrop so sun/moon/stars & text pop sharply.
     */
    /** Crystal-transparent Weather sky glass (zero opaque dark box, zero white haze). */
    private void skyColours(boolean day) {
        if (weatherPill == null) return;
        int c0 = day ? 0x380369A1 : 0x300F172A;
        int c1 = day ? 0x2C0284C7 : 0x281E1B4B;
        int c2 = day ? 0x240EA5E9 : 0x22312E81;
        int rim = day ? 0x8838BDF8 : 0x88A5B4FC;
        weatherPill.setTag(0x7f0b0010, null);
        weatherPill.setForeground(null);
        weatherPill.setBackground(gradPillFlat(new int[] {c0, c1, c2}, rim));
        if (weatherPill.isFocused()) applyFocusRing(weatherPill, true);
    }

    /** A dark glossy-free pill: jewel colours and colored rim, zero white wash. */
    private android.graphics.drawable.Drawable gradPillFlat(int[] colors) { return gradPillFlat(colors, 0x5538BDF8); }

    private android.graphics.drawable.Drawable gradPillFlat(int[] colors, int rim) {
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        body.setCornerRadius(18 * d);
        body.setStroke(Math.max(1, Math.round(1.5f * d)), rim);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {body, new GlassTop(18 * d, d)});
    }

    /** 8D/3D Crystal Glass edge polish: curved top meniscus + bottom caustic + razor top bevel + ONE single continuous outer rim. */
    static final class GlassTop extends android.graphics.drawable.Drawable {
        private final float r, d;
        private final android.graphics.Paint body = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint men = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint caus = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint topArc = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint bmPaint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.RectF box = new android.graphics.RectF();
        private final android.graphics.RectF menOval = new android.graphics.RectF();
        private final android.graphics.RectF causOval = new android.graphics.RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        private Bitmap cachedBmp;
        private int ll = Integer.MIN_VALUE, lt = Integer.MIN_VALUE, lw = -1, lh = -1;
        private float rr;
        GlassTop(float radius, float density) {
            r = radius; d = density;
        }
        private void drawVector(android.graphics.Canvas c, int left, int top, int w, int h) {
            if (w != lw || h != lh || left != ll || top != lt) {
                ll = left; lt = top; lw = w; lh = h;
                float in = 1.0f * d;
                box.set(left + in, top + in, left + w - in, top + h - in);
                rr = Math.min(r, Math.min(w, h) / 2f);
                clip.reset();
                clip.addRoundRect(box, rr, rr, android.graphics.Path.Direction.CW);
                body.setShader(new android.graphics.LinearGradient(0, box.top, 0, box.bottom,
                        new int[] {0x12FFFFFF, 0x03FFFFFF, 0x0AFFFFFF}, new float[] {0f, 0.50f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                float menH = Math.max(4f * d, h * 0.11f);
                menOval.set(box.left - w * 0.06f, box.top - menH * 0.22f, box.right + w * 0.06f, box.top + menH);
                men.setShader(new android.graphics.LinearGradient(0, box.top, 0, box.top + menH,
                        new int[] {0xECFFFFFF, 0x48FFFFFF, 0x00FFFFFF}, new float[] {0f, 0.42f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                float causH = Math.max(3.5f * d, h * 0.085f);
                causOval.set(box.left + w * 0.06f, box.bottom - causH, box.right - w * 0.06f, box.bottom + causH * 0.30f);
                caus.setShader(new android.graphics.LinearGradient(0, box.bottom - causH, 0, box.bottom,
                        new int[] {0x00FFFFFF, 0x82FFFFFF}, new float[] {0f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                topArc.setStyle(android.graphics.Paint.Style.STROKE);
                topArc.setStrokeWidth(Math.max(1.5f, 1.8f * d));
                topArc.setShader(new android.graphics.LinearGradient(box.left, box.top, box.right, box.top + h * 0.42f,
                        new int[] {0xFAFFFFFF, 0x55FFFFFF, 0x00FFFFFF}, new float[] {0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                edge.setStyle(android.graphics.Paint.Style.STROKE);
                edge.setStrokeWidth(Math.max(1.5f, 1.8f * d));
                edge.setShader(new android.graphics.LinearGradient(0, box.top, 0, box.bottom,
                        new int[] {0xB8FFFFFF, 0x55E0F2FE, 0x99FFFFFF}, new float[] {0f, 0.50f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            }
            c.save();
            c.clipPath(clip);
            c.drawRoundRect(box, rr, rr, body);
            c.drawOval(menOval, men);
            c.drawOval(causOval, caus);
            c.restore();
            c.drawRoundRect(box, rr, rr, topArc);
            c.drawRoundRect(box, rr, rr, edge);
        }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (w <= 2800 && h <= 2000) {
                if (cachedBmp == null || cachedBmp.isRecycled() || w != lw || h != lh) {
                    if (cachedBmp != null) {
                        try { if (!cachedBmp.isRecycled()) cachedBmp.recycle(); } catch (Throwable ignore) {}
                        cachedBmp = null;
                    }
                    try {
                        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        drawVector(new Canvas(bmp), 0, 0, w, h);
                        cachedBmp = bmp;
                    } catch (Throwable ignore) {
                        cachedBmp = null;
                    }
                }
                if (cachedBmp != null && !cachedBmp.isRecycled()) {
                    c.drawBitmap(cachedBmp, b.left, b.top, bmPaint);
                    return;
                }
            } else if (cachedBmp != null) {
                try { if (!cachedBmp.isRecycled()) cachedBmp.recycle(); } catch (Throwable ignore) {}
                cachedBmp = null;
            }
            drawVector(c, b.left, b.top, w, h);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** A pill with a clear three-colour diagonal gradient and clean frosted depth. */
    private android.graphics.drawable.Drawable gradPill(int[] colors) {
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        body.setCornerRadius(18 * d);
        GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(18 * d);
        rim.setStroke(Math.max(1, Math.round(1.2f * d)), 0x5538BDF8);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {body, rim, new GlassTop(18 * d, d)});
    }

    /**
     * 3D glass slab for the top pills: a lit glass body, a bright gloss on the top half, a light rim on top and a dark
     * edge at the bottom (its thickness). Focused: violet glass with a bright rim.
     */
    private Drawable glass3d(float rad, int top, int bottom) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, slab(rad, lighten(top, 0.25f), top, bottom, 0xFF22D3EE, 2.8f));
        s.addState(new int[] {}, slab(rad, top & 0xE6FFFFFF, mix(top, bottom, 0.5f) & 0xD9FFFFFF, bottom & 0xE6FFFFFF, 0x6638BDF8, 1.3f));
        return s;
    }

    /** Same slab, but opaque, for a second face laid over a pill (the festival side). Follows the pill's focus. */
    private Drawable glass3dSolid(float rad, int top, int bottom) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, slab(rad, lighten(top, 0.25f), top, bottom, 0xFF22D3EE, 2.8f));
        s.addState(new int[] {}, slab(rad, top, mix(top, bottom, 0.5f), bottom, 0x7738BDF8, 1.3f));
        return s;
    }

    private Drawable glassBox(float rad, int a, int b, int c, int rim, float rimDp) {
        return new LayerDrawable(new Drawable[] {slab(rad, a, b, c, rim, rimDp), new GlassTop(rad, d)});
    }

    private Drawable slab(float rad, int a, int b, int c, int rim, float rimDp) {
        GradientDrawable edge = new GradientDrawable();                           // the slab's thickness, seen below it
        edge.setCornerRadius(rad);
        edge.setColor(0xAA05061A);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {a, b, c});
        body.setCornerRadius(rad);
        body.setStroke(Math.round(rimDp * d), rim);
        GradientDrawable rimLight = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0x00FFFFFF, 0x55FFFFFF, 0x00FFFFFF});
        rimLight.setCornerRadius(rad);
        GradientDrawable reflect = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x26000000});
        reflect.setCornerRadius(rad);
        LayerDrawable l = new LayerDrawable(new Drawable[] {edge, body, rimLight, reflect});
        int ed = Math.round(4 * d);
        l.setLayerInset(0, 0, ed, 0, 0);
        l.setLayerInset(1, 0, 0, 0, ed);
        l.setLayerInset(2, Math.round(16 * d), Math.round(1.5f * d), Math.round(16 * d), Math.round(86 * d));      // crisp top highlight hairline
        l.setLayerInset(3, Math.round(6 * d), Math.round(70 * d), Math.round(6 * d), ed + Math.round(1 * d));        // lower 3D depth
        return l;
    }

    /** Round glossy media button; brighter and ringed when focused. */
    static Drawable roundButton(float d) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, oval(0xFF9C8CFF, 0xFF3A2FA8, 0xFF22D3EE, d));
        s.addState(new int[] {}, oval(0xFF4A5390, 0xFF1B2050, 0x6638BDF8, d));
        return s;
    }

    private static Drawable oval(int top, int bottom, int rim, float d) {
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
        body.setShape(GradientDrawable.OVAL);
        body.setStroke(Math.round(1.6f * d), rim);
        GradientDrawable cap = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x2EFFFFFF, 0x0EFFFFFF, 0x00FFFFFF});
        cap.setShape(GradientDrawable.OVAL);
        GradientDrawable bot = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x26000000});
        bot.setShape(GradientDrawable.OVAL);
        LayerDrawable l = new LayerDrawable(new Drawable[] {body, bot, cap});
        l.setLayerInset(2, Math.round(4 * d), Math.round(2 * d), Math.round(4 * d), Math.round(14 * d));
        return l;
    }

    /** Glossy 3D capsule for pills; violet and ringed when focused. */
    static Drawable pillButton(float d) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, glossy(30 * d, 0xFF9C8CFF, 0xFF3A2FA8, 0xFF22D3EE));
        s.addState(new int[] {}, glossy(30 * d, 0xCC3C4682, 0xCC171B42, 0x6638BDF8));
        return s;
    }

    static GradientDrawable glass(float rad, float d) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0x33B9C8FF, 0x14596BC4});
        g.setCornerRadius(rad);
        g.setStroke(Math.max(1, Math.round(1.2f * d)), 0x55C8D4FF);
        return g;
    }

    private FrameLayout.LayoutParams at(int x, int y, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = x;
        lp.topMargin = y;
        return lp;
    }

    private int dp(float v) { return Math.round(v * d); }



    private FrameLayout pill(int x, int y, int w, int h, int cTop, int cBottom) {
        FrameLayout f = new FrameLayout(act);
        f.setBackground(glass3d(18 * d, cTop, cBottom));
        f.setElevation(10 * d);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            f.setOutlineSpotShadowColor(cBottom | 0xFF000000);
            f.setOutlineAmbientShadowColor(cBottom | 0xFF000000);
        }
        f.setClipChildren(false);
        f.setClipToPadding(false);
        f.setForeground(new LayerDrawable(new Drawable[] {new Flash(f, top.size(), 18 * d), new Corners(18 * d, d)}));
        animated.add(f);
        root.addView(f, at(x, y, w, h));
        top.add(f);
        return f;
    }

    // ------------------------------------------------------------------------------------------ clock and speed pills

    private TextView clkGreet, clkTime, clkDate, spDown, spUp;
    private ClockFace face;
    private Gauge speed;
    private long lastRx = -1, lastTx = -1, lastT;

    /** Clock pill: same 24K Gold Analog Watch on both Mobile & Tablet, neutral transparent glass, and bold larger date. */
    private void buildClock(int x, int y, int w, int h) {
        boolean compact = h <= dp(92);
        clkCompact = compact;
        ClaudeSet.GlassSpec gs = ClaudeSet.activeGlass(act);
        int accent = gs != null ? gs.accent : 0xFF38BDF8;
        FrameLayout cp = pill(x, y, w, h, 0xFF38BDF8, 0xFF1E3A8A);
        cp.setBackground(gradPillFlat(new int[] {0x2C0A1930, 0x1E0E3650, 0x260A2848}, (0x88 << 24) | (accent & 0x00FFFFFF)));
        face = new ClockFace(act, d);
        int dialSz = Math.max(dp(48), Math.min(w - dp(6), h - dp(compact ? 17 : 19)));
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(dialSz, dialSz, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        fl.topMargin = dp(1);
        face.setElevation(6 * d);
        final boolean phoneClk = false;
        clkPhone = phoneClk;
        cp.addView(face, fl);
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(4), 0, dp(4), dp(2));
        clkGreet = tv("", 8.5f, 0xFFBAE6FD, true);
        clkGreet.setVisibility(View.GONE);
        clkTime = tv("", 22, Color.WHITE, true);
        clkTime.setVisibility(View.GONE);
        clkAvail = Math.round((w - dp(8)) * 0.88f);
        clkDate = pxTv("--:--", compact ? 10.8f : 11.0f, 0xFFF8FAFC, true);
        clkDate.setSingleLine(true);
        clkDate.setGravity(Gravity.CENTER);
        clkDate.setShadowLayer(5f, 0f, 1.5f, 0xE6000000);
        clkDate.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(clkDate);
        cp.addView(c, new FrameLayout.LayoutParams(-1, -1));
        focusable(cp, 1.07f, () -> open(Settings.ACTION_DATE_SETTINGS));
        tickClock();
    }

    /** Phone watch: a glossy 3D glass dial with a slowly turning rainbow rim, and the time / day / date in glowing gradient text under it. */
    private static final class RailClock extends View {
        private String g = "", tm = "", dy = "", dt = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private static final int[] RAINBOW = {0xFFFF3B3B, 0xFFFF8A00, 0xFFFFE600, 0xFF2BFF5A, 0xFF00F0FF, 0xFF3D7BFF, 0xFFB14DFF, 0xFFFF4DE1, 0xFFFF3B3B};
        RailClock(Context c) { super(c); setLayerType(LAYER_TYPE_SOFTWARE, null); }
        void set(String g, String tm, String dy, String dt) { this.g = g; this.tm = tm; this.dy = dy; this.dt = dt; invalidate(); }

        private void fit(String s, float maxW, float maxSp) {
            float sz = maxSp;
            p.setTextSize(sz);
            while (p.measureText(s) > maxW && sz > 6f) { sz -= 0.5f; p.setTextSize(sz); }
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            java.util.Calendar cal = java.util.Calendar.getInstance();
            float sec = cal.get(java.util.Calendar.SECOND) + cal.get(java.util.Calendar.MILLISECOND) / 1000f;
            float cx = w / 2f;
            p.setStyle(Paint.Style.FILL); p.setShader(null); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
            fit(tm, w * 0.90f, h * 0.40f);
            float sz = p.getTextSize();
            float ty = h * 0.07f + sz * 0.80f;
            // 3D: the time is built from stacked layers (extrusion), darkest at the back, then a rainbow-lit face
            int layers = Math.max(3, Math.round(sz * 0.09f));
            for (int i = layers; i >= 1; i--) {
                float k = i / (float) layers;
                p.setColor(((int) (0xFF * (0.25f + 0.25f * (1f - k)))) << 16 | 0x30 | 0xFF000000 | ((int) (0x20 * (1f - k)) << 8));
                cv.drawText(tm, cx + i * 0.8f, ty + i * 1.0f, p);
            }
            p.setShader(new LinearGradient(cx - w * 0.45f, 0, cx + w * 0.45f, 0, new int[] {0xFF00F0FF, 0xFF3D7BFF, 0xFFB14DFF, 0xFFFF4DE1, 0xFFFF8A00}, null, Shader.TileMode.CLAMP));
            p.setShadowLayer(sz * 0.18f, 0, 0, 0xCC00F0FF);
            cv.drawText(tm, cx, ty, p);
            p.clearShadowLayer(); p.setShader(null);
            // top highlight on the face
            p.setColor(0x33FFFFFF);
            android.graphics.Rect clip = new android.graphics.Rect();
            cv.save(); cv.clipRect(0, ty - sz * 0.80f, w, ty - sz * 0.42f);
            p.setShader(null); p.setColor(0x40FFFFFF); cv.drawText(tm, cx, ty, p); cv.restore();
            // seconds: a thin rainbow bar that fills once a minute, with a glowing head
            float by = ty + h * 0.075f, bw = w * 0.78f, bh = Math.max(3f, h * 0.028f), bx = cx - bw / 2f;
            p.setColor(0x33FFFFFF);
            cv.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), bh, bh, p);
            float fw = Math.max(bh, bw * (sec / 60f));
            p.setShader(new LinearGradient(bx, 0, bx + bw, 0, new int[] {0xFFFF3B3B, 0xFFFFE600, 0xFF2BFF5A, 0xFF00F0FF, 0xFFB14DFF, 0xFFFF4DE1}, null, Shader.TileMode.CLAMP));
            p.setShadowLayer(bh * 2f, 0, 0, 0xAAFFFFFF);
            cv.drawRoundRect(new RectF(bx, by, bx + fw, by + bh), bh, bh, p);
            p.clearShadowLayer(); p.setShader(null);
            p.setColor(0xFFFFFFFF); p.setShadowLayer(bh * 2.2f, 0, 0, 0xFFFFFFFF);
            cv.drawCircle(bx + fw, by + bh / 2f, bh * 0.95f, p);
            p.clearShadowLayer();
            // day + date
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            fit(dy, w * 0.90f, h * 0.13f);
            p.setColor(0xFFFFE600); p.setShadowLayer(sz * 0.10f, 0, 0, 0xCCFF8A00);
            float dyy = by + bh + p.getTextSize() * 1.35f;
            cv.drawText(dy, cx, dyy, p);
            fit(dt, w * 0.90f, h * 0.13f);
            p.setShader(new LinearGradient(cx - w * 0.40f, 0, cx + w * 0.40f, 0, new int[] {0xFF00F0FF, 0xFF3D7BFF, 0xFFB14DFF, 0xFFFF4DE1}, null, Shader.TileMode.CLAMP)); p.setShadowLayer(sz * 0.14f, 0, 0, 0xCCB14DFF);
            cv.drawText(dt, cx, dyy + p.getTextSize() * 1.25f, p);
            p.clearShadowLayer();
        }
    }

    private RailClock rail;
    private int clkAvail;
    private boolean clkPhone, clkCompact;
    private String lastClkGreet, lastClkTime, lastClkDate, lastSpDown, lastSpUp;
    private final Paint fitClkPaint = new Paint();

    /** Shrink the text (never below minSp) until it fits the clock pill's text column; maxSp is the original size. */
    private void fitClk(TextView t, float maxSp, float minSp) {
        if (clkAvail <= 0 || t == null) return;
        fitClkPaint.set(t.getPaint());
        fitClkPaint.setLetterSpacing(t.getLetterSpacing());
        String s = t.getText().toString();
        float sp = maxSp, sc = act.getResources().getDisplayMetrics().scaledDensity;
        for (; sp > minSp; sp -= 0.25f) {
            fitClkPaint.setTextSize(sp * sc);
            if (fitClkPaint.measureText(s) <= clkAvail) break;
        }
        if (sp < minSp) sp = minSp;
        float targetPx = sp * sc;
        if (Math.abs(targetPx - t.getTextSize()) > 0.25f) t.setTextSize(sp);
    }

    private void fitPxToWidth(TextView t, int availPx, float maxDp, float minDp, float safety) {
        if (availPx <= 0 || t == null) return;
        fitClkPaint.set(t.getPaint());
        fitClkPaint.setLetterSpacing(t.getLetterSpacing());
        String s = t.getText().toString();
        float dpSz = maxDp;
        for (; dpSz > minDp; dpSz -= 0.25f) {
            fitClkPaint.setTextSize(dpSz * d);
            if (fitClkPaint.measureText(s) * safety <= availPx) break;
        }
        if (dpSz < minDp) dpSz = minDp;
        float targetPx = dpSz * d;
        if (Math.abs(targetPx - t.getTextSize()) > 0.25f) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetPx);
    }

    private void fitClkPx(TextView t, float maxDp, float minDp) {
        fitPxToWidth(t, clkAvail, maxDp, minDp, 1.07f);
    }

    private void tickClock() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        int hr = now.getHour();
        boolean menuUp = ClaudeSet.showing();
        String greetStr = hr < 5 ? "GOOD NIGHT" : hr < 12 ? "GOOD MORNING" : hr < 17 ? "GOOD AFTERNOON" : hr < 21 ? "GOOD EVENING" : "GOOD NIGHT";
        if (clkPhone) {
            if (!greetStr.equals(lastClkGreet)) {
                lastClkGreet = greetStr;
                clkGreet.setText(greetStr);
                fitClk(clkGreet, 8.5f, 5);
            }
            String tStr = String.format(Locale.US, "%02d:%02d:%02d", hr, now.getMinute(), now.getSecond());
            String dStr = now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()) + "\n" + now.getDayOfMonth() + " "
                    + now.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + now.getYear();
            if (!tStr.equals(lastClkTime)) {
                lastClkTime = tStr;
                clkTime.setText(tStr);
                fitClk(clkTime, 24, 9);
            }
            if (!dStr.equals(lastClkDate)) {
                lastClkDate = dStr;
                clkDate.setText(dStr);
                fitClk(clkDate, 9.5f, 6);
            }
            if (rail != null && !menuUp) rail.set(greetStr.toUpperCase(Locale.ROOT),
                    String.format(Locale.US, now.getSecond() % 2 == 0 ? "%02d:%02d" : "%02d %02d", hr, now.getMinute()),
                    now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                    now.getDayOfMonth() + " " + now.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH).toUpperCase(Locale.ROOT) + " " + now.getYear());
        } else if (clkDate != null) {
            boolean wideClk = clkAvail >= dp(145);
            String tm = String.format(Locale.US, "%02d:%02d", hr, now.getMinute());
            String dt = now.getDayOfMonth() + " " + now.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault());
            String prefix = wideClk
                    ? (tm + " · " + now.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + ", ")
                    : (tm + " · ");
            String raw = prefix + dt;
            if (!raw.equals(lastClkDate)) {
                lastClkDate = raw;
                android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(raw);
                int pLen = prefix.length();
                sb.setSpan(new android.text.style.ForegroundColorSpan(0xFFE0F2FE), 0, pLen, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new android.text.style.ForegroundColorSpan(0xFFFDE68A), pLen, raw.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new android.text.style.RelativeSizeSpan(1.12f), pLen, raw.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), pLen, raw.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                clkDate.setText(sb);
                fitClkPx(clkDate, clkCompact ? 10.8f : (wideClk ? 11.4f : 11.0f), 7.5f);
            }
        }
        if (!menuUp) {
            if (face != null) face.invalidate();
            if (live && speed != null) sampleSpeed();
        }
        ui.removeCallbacks(clockTick);
        if (dead) return;
        if (!visible) { parkClock = true; return; }
        ui.postDelayed(clockTick, 1000 - (System.currentTimeMillis() % 1000));
    }

    private final Runnable clockTick = this::tickClock;


    private void sampleSpeed() {
        long rx = android.net.TrafficStats.getTotalRxBytes(), tx = android.net.TrafficStats.getTotalTxBytes(), t = SystemClock.elapsedRealtime();
        if (lastRx >= 0 && t > lastT && rx >= lastRx && tx >= lastTx) {
            float sec = (t - lastT) / 1000f;
            float down = (rx - lastRx) * 8f / 1e6f / sec, up = (tx - lastTx) * 8f / 1e6f / sec;
            speed.set(down);
            String ds = "\u2193 " + rate(down);
            String us = "\u2191 " + rate(up);
            if (!ds.equals(lastSpDown)) { lastSpDown = ds; spDown.setText(ds); }
            if (!us.equals(lastSpUp)) { lastSpUp = us; spUp.setText(us); }
        }
        lastRx = rx;
        lastTx = tx;
        lastT = t;
    }

    private static String rate(float mbps) {
        return mbps >= 1f ? String.format(Locale.US, "%.1f Mb/s", mbps) : String.format(Locale.US, "%d Kb/s", Math.round(mbps * 1000));
    }

    // ------------------------------------------------------------------------------------------ top right panel

    private void buildTopPanel() {
        // five pills across the top: festivals, sports/news studio, clock, weather, and system meters
        boolean phoneTop = sh / act.getResources().getDisplayMetrics().density < 600f && !ClaudeTv.is(act);
        int y = phoneTop ? dp(8) : dp(6);
        int h = phoneTop ? dp(88) : dp(100);             // tablet/TV: full 100dp top pills (y+h < topM); phone: compact 88dp
        int gap = dp(4);
        int x = phoneTop ? dp(8) : dp(6);
        float[] fr = phoneTop
                ? new float[] {0.182f, 0.220f, 0.150f, 0.173f, 0.275f}
                : new float[] {0.182f, 0.216f, 0.152f, 0.170f, 0.280f};

        boolean showAll = true, showFest = true, showSports = true, showWc = true, showStats = true;
        try {
            android.content.SharedPreferences wsp = act.getSharedPreferences("stv_widgets", Context.MODE_PRIVATE);
            showAll = wsp.getBoolean("show_all", true);
            showFest = showAll && wsp.getBoolean("show_festival_v2", true);
            showSports = showAll && wsp.getBoolean("show_sports", true);
            showWc = showAll && wsp.getBoolean("show_wc", true);
            showStats = showAll && wsp.getBoolean("show_stats", true);
        } catch (Throwable ignore) {}
        allowFest = showFest;

        boolean[] show = {showFest, showSports, showWc, showWc, showStats};
        int visN = 0;
        float visFr = 0f;
        int lastVis = -1;
        for (int i = 0; i < 5; i++) {
            if (show[i]) { visN++; visFr += fr[i]; lastVis = i; }
        }
        int usable = sw - 2 * x - Math.max(0, visN - 1) * gap;
        int[] ws = new int[5];
        int used = 0;
        for (int i = 0; i < 5; i++) {
            if (!show[i]) { ws[i] = dp(80); continue; }
            if (i == lastVis) {
                ws[i] = Math.max(dp(80), usable - used);
            } else {
                ws[i] = Math.max(dp(80), Math.round(usable * (fr[i] / Math.max(0.01f, visFr))));
                used += ws[i];
            }
        }

        buildFestivals(x, y, ws[0], h);
        applyTopVisibility(showFest);
        if (showFest) x += ws[0] + gap;
        buildScore(x, y, ws[1], h);
        applyTopVisibility(showSports);
        if (showSports) x += ws[1] + gap;
        buildClock(x, y, ws[2], h);
        applyTopVisibility(showWc);
        if (showWc) x += ws[2] + gap;
        buildWeather(x, y, ws[3], h);
        applyTopVisibility(showWc);
        if (showWc) x += ws[3] + gap;
        buildSystem(x, y, ws[4], h);
        applyTopVisibility(showStats);
    }

    private boolean allowFest = true;

    private void applyTopVisibility(boolean show) {
        if (show || top.isEmpty()) return;
        View v = top.remove(top.size() - 1);
        v.setFocusable(false);
        v.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------------------------------ sports scorecard (all sports, India cricket first)

    /** Neon gradient text (same look as the watch time): the shader is set once the text has its width. */
    private void neonText(final TextView tv, final int[] cols, final int glow) {
        tv.setShadowLayer(dp(5), 0, 0, glow);
        tv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            private int lw = -1;
            @Override public void onLayoutChange(View v, int l, int tp, int r, int b, int ol, int ot, int or, int ob) {
                int w = r - l; if (w <= 0 || w == lw) return; lw = w;
                tv.getPaint().setShader(new LinearGradient(0, 0, w, 0, cols, null, Shader.TileMode.CLAMP));
                tv.invalidate();
            }
        });
    }

    private TextView scTag, scBadge, scIndiaBadge, scLeague, scIndex, scNextBtn, scNameA, scScoreA, scNameB, scScoreB, scNote, scNews;
    private LinearLayout scRows, scBody;
    private FrameLayout scPill;
    private LiveDot scDot;
    private SportsArt scArt;
    private volatile java.util.List<String[]> scCricket = new java.util.ArrayList<>(), scFoot = new java.util.ArrayList<>(),
            scTennis = new java.util.ArrayList<>(), scWorld = new java.util.ArrayList<>(),
            scIndiaPro = new java.util.ArrayList<>(), scNewsList = new java.util.ArrayList<>();
    private final java.util.List<String[]> scMatches = new java.util.ArrayList<>();
    private int scIdx;
    private boolean scBusy;
    private long scBigAt;
    private static final ExecutorService SCORE_POOL = Executors.newFixedThreadPool(4, new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "ClaudePills-feed");
            t.setDaemon(true);
            return t;
        }
    });
    private static final java.util.Map<String, String> HI = new java.util.HashMap<>();
    static {
        String[] p = {"India", "भारत", "Pakistan", "पाकिस्तान", "Australia", "ऑस्ट्रेलिया", "England", "इंग्लैंड", "South Africa", "दक्षिण अफ्रीका",
                "New Zealand", "न्यूज़ीलैंड", "Sri Lanka", "श्रीलंका", "West Indies", "वेस्टइंडीज़", "Bangladesh", "बांग्लादेश", "Afghanistan", "अफ़गानिस्तान",
                "Zimbabwe", "ज़िम्बाब्वे", "Ireland", "आयरलैंड", "Scotland", "स्कॉटलैंड", "Netherlands", "नीदरलैंड", "Nepal", "नेपाल", "United Arab Emirates", "यूएई",
                "UAE", "यूएई", "Oman", "ओमान", "Namibia", "नामीबिया", "United States of America", "अमेरिका", "USA", "अमेरिका", "Canada", "कनाडा",
                "Kenya", "केन्या", "Uganda", "युगांडा", "Rwanda", "रवांडा", "Papua New Guinea", "पीएनजी", "Hong Kong", "हॉन्गकॉन्ग", "Singapore", "सिंगापुर", "Malaysia", "मलेशिया"};
        for (int i = 0; i < p.length; i += 2) HI.put(p[i], p[i + 1]);
    }

    private long scRetryMs = 4000L;

    private TextView pxTv(String text, float dpSz, int color, boolean bold) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpSz * d);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setShadowLayer(4f, 0f, 1.5f, 0xDD000000);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    private static GradientDrawable chipBg(int fill, int stroke, float rad) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(rad);
        g.setStroke(Math.max(1, Math.round(rad * 0.14f)), stroke);
        return g;
    }

    /** Transparent Frosted Glass Broadcast Card: sports & Hindi news ticker; click opens full-screen Studio Hub. */
    private void buildScore(int x, int y, int w, int h) {
        boolean compact = h <= dp(92);
        FrameLayout sp = pill(x, y, w, h, 0xFF38BDF8, 0xFF0F172A);
        scPill = sp;
        sp.setBackground(gradPillFlat(new int[] {0x28101C36, 0x16091224, 0x240E1F3A}, 0x7793C5FD));
        sp.setForeground(new Corners(18 * d, d));

        int artSz = dp(compact ? 40 : 46);
        scArt = new SportsArt(act);
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(artSz, artSz, Gravity.CENTER_VERTICAL | Gravity.END);
        al.rightMargin = dp(6);
        al.topMargin = dp(2);
        sp.addView(scArt, al);

        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(8), dp(compact ? 6 : 7), dp(compact ? 46 : 52), dp(compact ? 4 : 5));

        LinearLayout tagRow = new LinearLayout(act);
        tagRow.setOrientation(LinearLayout.HORIZONTAL);
        tagRow.setGravity(Gravity.CENTER_VERTICAL);
        scDot = new LiveDot(act);
        animated.add(scDot);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.rightMargin = dp(3);
        tagRow.addView(scDot, dlp);

        scBadge = pxTv("LIVE", compact ? 6.6f : 7.2f, Color.WHITE, true);
        scBadge.setPadding(dp(4), dp(1f), dp(4), dp(1f));
        scBadge.setBackground(chipBg(0xB8DC2626, 0x66FCA5A5, 5 * d));
        tagRow.addView(scBadge);

        scIndiaBadge = pxTv("", 6f, Color.WHITE, false);
        scIndiaBadge.setVisibility(View.GONE);
        scTag = pxTv("", 6f, Color.WHITE, false);
        scTag.setVisibility(View.GONE);

        scLeague = pxTv("खेल व समाचार", compact ? 7.4f : 8.0f, 0xFFF1F5F9, true);
        scLeague.setSingleLine(true);
        scLeague.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, -2, 1f);
        llp.leftMargin = dp(4);
        tagRow.addView(scLeague, llp);

        scIndex = pxTv("", compact ? 6.3f : 6.8f, 0xFFCBD5E1, false);
        scIndex.setPadding(0, 0, dp(2), 0);
        tagRow.addView(scIndex);

        scNextBtn = pxTv("›", compact ? 10f : 11f, Color.WHITE, true);
        scNextBtn.setGravity(Gravity.CENTER);
        scNextBtn.setPadding(dp(4), 0, dp(4), dp(1));
        scNextBtn.setBackground(chipBg(0x36FFFFFF, 0x44FFFFFF, 6 * d));
        scNextBtn.setFocusable(false);
        scNextBtn.setClickable(true);
        scNextBtn.setOnClickListener(v -> {
            if (!scMatches.isEmpty()) { scIdx++; bindMatch(true); }
            else { scRetryMs = 4000L; fetchScores(); }
        });
        tagRow.addView(scNextBtn, new LinearLayout.LayoutParams(dp(17), dp(15)));
        c.addView(tagRow);

        scBody = new LinearLayout(act);
        scBody.setOrientation(LinearLayout.VERTICAL);
        scBody.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, 0, 1f);
        blp.topMargin = dp(2);
        blp.bottomMargin = dp(2);

        scNameA = pxTv("", compact ? 9.6f : 10.6f, Color.WHITE, true);
        scNameA.setIncludeFontPadding(true);
        scScoreA = pxTv("", compact ? 9.8f : 10.8f, 0xFFFDE047, true);
        scScoreA.setIncludeFontPadding(true);
        scNameB = pxTv("", compact ? 9.6f : 10.6f, Color.WHITE, true);
        scNameB.setIncludeFontPadding(true);
        scScoreB = pxTv("", compact ? 9.8f : 10.8f, 0xFF7DD3FC, true);
        scScoreB.setIncludeFontPadding(true);
        scRows = new LinearLayout(act);
        scRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = dp(1.5f);
        scRows.addView(scoreRow(scNameA, scScoreA), rl);
        scRows.addView(scoreRow(scNameB, scScoreB), rl);
        scBody.addView(scRows);

        scNews = pxTv("", compact ? 9.4f : 10.6f, Color.WHITE, true);
        scNews.setSingleLine(false);
        scNews.setMaxLines(3);
        scNews.setIncludeFontPadding(true);                                     // preserves Hindi Devanagari matras cleanly
        scNews.setLineSpacing(0f, 1.06f);
        scNews.setEllipsize(TextUtils.TruncateAt.END);
        scBody.addView(scNews);
        c.addView(scBody, blp);

        scNote = pxTv("", compact ? 7.2f : 7.8f, 0xFFE2E8F0, true);
        scNote.setIncludeFontPadding(true);
        scNote.setPadding(dp(4), dp(1f), dp(4), dp(1f));
        scNote.setBackground(chipBg(0x28000000, 0x22FFFFFF, 5 * d));
        c.addView(scNote, new LinearLayout.LayoutParams(-1, -2));

        sp.addView(c, new FrameLayout.LayoutParams(-1, -1));
        focusable(sp, 1.07f, this::openSportsOrNews);
        loadCachedScores();
        bindMatch(false);
        ui.postDelayed(scRotate, 5500L);
    }

    /** Crisp drop-shadowed text helper retained for callers. */
    private static TextView ink(TextView t) {
        t.setShadowLayer(4f, 0f, 1.5f, 0xDD000000);
        return t;
    }

    private LinearLayout scoreRow(TextView name, TextView score) {
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(score, new LinearLayout.LayoutParams(-2, -2));
        return r;
    }

    private static void setTextIfChanged(TextView tv, String val) {
        if (tv == null) return;
        String safe = val == null ? "" : val;
        if (!safe.contentEquals(tv.getText())) tv.setText(safe);
    }

    private static void setVisIfChanged(View v, int vis) {
        if (v != null && v.getVisibility() != vis) v.setVisibility(vis);
    }

    private final Runnable scRotate = new Runnable() {
        @Override public void run() {
            if (!visible) { parkRotate = true; return; }
            boolean isNews = false;
            if (live && scMatches.size() > 1) {
                scIdx++;
                bindMatch(true);
                String[] cur = scMatches.get(scIdx % scMatches.size());
                isNews = cur.length > 9 && "3".equals(cur[9]);
            }
            ui.postDelayed(this, isNews ? 7000L : 5500L);
        }
    };
    private final Runnable scFetch = this::fetchScores;

    /** A small red light that pulses: the "live" light. */
    private final class LiveDot extends View {
        private final Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RadialGradient glowSh;
        private int lastW = -1, lastH = -1;
        LiveDot(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.5f, cy = h * 0.5f, r = Math.min(w, h) * 0.5f;
            float k = 0.55f + 0.45f * (float) Math.sin(SystemClock.uptimeMillis() / 260.0);
            final int hue = 0xFF1744;
            if (glowSh == null || w != lastW || h != lastH) {
                lastW = w; lastH = h;
                glowSh = new RadialGradient(cx, cy, r, new int[] {0xAAFF1744, 0x00FF1744}, null, Shader.TileMode.CLAMP);
            }
            dp.setStyle(Paint.Style.FILL);
            dp.setShader(glowSh);
            dp.setAlpha(Math.round(255 * k));
            c.drawCircle(cx, cy, r, dp);
            dp.setAlpha(255);
            dp.setShader(null);
            dp.setColor(0xFF000000 | hue);
            c.drawCircle(cx, cy, r * 0.48f, dp);
            dp.setColor(0x99FFFFFF);
            c.drawCircle(cx - r * 0.14f, cy - r * 0.16f, r * 0.14f, dp);
            if (live && ClaudeLife.visible && !ClaudeSet.showing() && isAttachedToWindow() && getVisibility() == VISIBLE) {
                long idle = SystemClock.uptimeMillis() - ClaudeLife.lastInput;
                postInvalidateDelayed(idle > 10000 ? 1000 : 400);
            }
        }
    }

    private static String prettyLeagueTitle(String badge, int kind, boolean india) {
        String b = badge == null ? "" : badge.trim();
        String up = b.toUpperCase(Locale.ROOT);
        if (kind == 3) {
            if ("BREAKING".equals(up)) return "ताज़ा ख़बर";
            if ("देश".equals(b)) return "\uD83C\uDDEE\uD83C\uDDF3 भारत न्यूज़";
            if ("विश्व".equals(b)) return "विश्व न्यूज़";
            if ("खेल".equals(b)) return "खेल समाचार";
            return "ताज़ा समाचार";
        }
        if (kind == 1) {
            if ("EPL".equals(up)) return "Premier League";
            if ("UCL".equals(up)) return "Champions League";
            if ("LIGA".equals(up)) return "La Liga";
            if ("ISL".equals(up)) return "\uD83C\uDDEE\uD83C\uDDF3 Indian Super League";
            if ("WC".equals(up)) return "FIFA World Cup";
            if ("BUN".equals(up)) return "Bundesliga";
            if ("SER".equals(up)) return "Serie A";
            return "World Football";
        }
        if (kind == 2) return "WTA".equals(up) ? "WTA Tennis" : "ATP Tennis";
        if (kind == 4) return "NBA Basketball";
        if (kind == 5) return "Formula 1 GP";
        if (kind == 6) return "\uD83C\uDDEE\uD83C\uDDF3 India Badminton";
        if (kind == 7) return india ? "\uD83C\uDDEE\uD83C\uDDF3 India Hockey" : "NHL Ice Hockey";
        if (kind == 8) return "UFC / MMA";
        if (kind == 9) return "\uD83C\uDDEE\uD83C\uDDF3 Pro Kabaddi";
        if ("IPL".equals(up)) return "\uD83C\uDDEE\uD83C\uDDF3 IPL T20";
        if ("WPL".equals(up)) return "\uD83C\uDDEE\uD83C\uDDF3 WPL T20";
        if ("BBL".equals(up)) return "Big Bash T20";
        if ("PSL".equals(up)) return "PSL T20";
        if ("SA20".equals(up)) return "SA20 League";
        if (india) return "\uD83C\uDDEE\uD83C\uDDF3 India Cricket";
        if (up.length() <= 3 || "CRIC".equals(up) || "UG".equals(up)) return "World Cricket";
        return b;
    }

    private void showScore() { bindMatch(false); }

    private void bindMatch(boolean animateFade) {
        if (scBadge == null) return;
        if (scMatches.isEmpty()) {
            scArt.setKind(0);
            setVisIfChanged(scDot, View.VISIBLE);
            setVisIfChanged(scBadge, View.VISIBLE);
            setTextIfChanged(scBadge, "LIVE");
            scBadge.setBackground(chipBg(0xB8DC2626, 0x66FCA5A5, 5 * d));
            setTextIfChanged(scLeague, "विश्व खेल व समाचार");
            scLeague.setTextColor(0xFFF1F5F9);
            setTextIfChanged(scIndex, "");
            setVisIfChanged(scRows, View.VISIBLE);
            setVisIfChanged(scNews, View.GONE);
            setTextIfChanged(scNameA, "विश्व खेल व ताज़ा समाचार");
            setTextIfChanged(scScoreA, "LIVE");
            setTextIfChanged(scNameB, "अपडेट हो रहा है…");
            setTextIfChanged(scScoreB, "");
            setTextIfChanged(scNote, "टैप करें · स्टूडियो हब खोलें");
            return;
        }
        scIdx = ((scIdx % scMatches.size()) + scMatches.size()) % scMatches.size();
        String[] m = scMatches.get(scIdx);
        int kind = 0;
        try { kind = Integer.parseInt(m[9]); } catch (Throwable ignore) {}
        scArt.setKind(kind);

        String st = m[8];
        boolean isLive = "in".equals(st), isNews = kind == 3 || "news".equals(st), isPost = "post".equals(st);
        setVisIfChanged(scDot, isLive ? View.VISIBLE : View.GONE);

        String badgeTxt = isNews ? ("BREAKING".equals(m[10]) ? "BREAKING" : "NEWS") : isLive ? "LIVE" : isPost ? "FINAL" : "UP NEXT";
        int badgeFill = isNews ? ("BREAKING".equals(m[10]) ? 0xBAE11D48 : 0x771E3A8A)
                : isLive ? 0xB8DC2626 : isPost ? 0x77059669 : 0x66334155;
        int badgeRim = isNews ? ("BREAKING".equals(m[10]) ? 0x77FDA4AF : 0x5593C5FD)
                : isLive ? 0x77FCA5A5 : isPost ? 0x556EE7B7 : 0x4494A3B8;
        if (!badgeTxt.contentEquals(scBadge.getText()) || !st.equals(scBadge.getTag())) {
            scBadge.setTag(st);
            scBadge.setText(badgeTxt);
            scBadge.setBackground(chipBg(badgeFill, badgeRim, 5 * d));
        }

        boolean isIndia = "1".equals(m[7]);
        String lgRaw = m.length > 10 && !m[10].isEmpty() ? m[10] : m[0];
        String lg = prettyLeagueTitle(lgRaw, kind, isIndia);
        setTextIfChanged(scLeague, lg);
        scLeague.setTextColor(isIndia ? 0xFFFDE68A : isNews ? 0xFFFECDD3 : 0xFFE2E8F0);
        setTextIfChanged(scIndex, (scIdx + 1) + "/" + scMatches.size());

        if (kind == 3) {
            setVisIfChanged(scRows, View.GONE);
            setVisIfChanged(scNews, View.VISIBLE);
            setTextIfChanged(scNews, m[1]);
            setTextIfChanged(scNote, m[5]);
        } else {
            setVisIfChanged(scRows, View.VISIBLE);
            setVisIfChanged(scNews, View.GONE);
            int bat = "0".equals(m[6]) ? 0 : "1".equals(m[6]) ? 1 : -1;
            setTextIfChanged(scNameA, (bat == 0 ? "▸ " : "") + m[1]);
            setTextIfChanged(scScoreA, m[2]);
            setTextIfChanged(scNameB, (bat == 1 ? "▸ " : "") + m[3]);
            setTextIfChanged(scScoreB, m[4]);
            setTextIfChanged(scNote, m[5].isEmpty() ? lg : m[5]);
            scNameA.setAlpha(bat == 1 ? 0.88f : 1f);
            scScoreA.setAlpha(bat == 1 ? 0.88f : 1f);
            scNameB.setAlpha(bat == 0 ? 0.88f : 1f);
            scScoreB.setAlpha(bat == 0 ? 0.88f : 1f);
        }

        if (animateFade && scBody != null) {
            scBody.animate().cancel();
            scBody.setAlpha(0.65f);
            scBody.animate().alpha(1f).setDuration(220).start();
        }
    }

    private void loadCachedScores() {
        try {
            String raw = act.getSharedPreferences("stv_pills_scores", Context.MODE_PRIVATE).getString("rows", "");
            if (raw == null || raw.isEmpty()) return;
            JSONArray arr = new JSONArray(raw);
            List<String[]> restored = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONArray r = arr.getJSONArray(i);
                if (r.length() >= 10) {
                    String[] row = new String[12];
                    for (int k = 0; k < 12; k++) row[k] = k < r.length() ? r.optString(k, "") : "";
                    if (row[10].isEmpty()) row[10] = row[9].equals("3") ? "खेल" : row[0];
                    restored.add(row);
                }
            }
            if (!restored.isEmpty()) {
                scMatches.clear();
                scMatches.addAll(restored);
            }
        } catch (Throwable ignored) {}
    }

    private void saveCachedScores(List<String[]> out) {
        try {
            JSONArray arr = new JSONArray();
            int cap = Math.min(28, out.size());
            for (int i = 0; i < cap; i++) {
                JSONArray r = new JSONArray();
                String[] src = out.get(i);
                for (int k = 0; k < 12; k++) r.put(k < src.length && src[k] != null ? src[k] : "");
                arr.put(r);
            }
            act.getSharedPreferences("stv_pills_scores", Context.MODE_PRIVATE).edit().putString("rows", arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private void fetchScores() {
        ui.removeCallbacks(scFetch);
        if (!visible) { parkScores = true; return; }
        if (scBusy) return;
        scBusy = true;
        new Thread(() -> {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                Future<String> fCrPanel = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/cricket/scorepanel"));
                Future<String> fCrHead = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/v2/scoreboard/header?sport=cricket&lang=en&region=in"));
                Future<String> fSocPanel = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/soccer/scorepanel"));
                Future<String> fEpl = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard"));
                Future<String> fUcl = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/soccer/uefa.champions/scoreboard"));
                Future<String> fLiga = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/soccer/esp.1/scoreboard"));
                Future<String> fIsl = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/soccer/ind.1/scoreboard"));
                Future<String> fWc = SCORE_POOL.submit(() -> scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/soccer/fifa.world/scoreboard"));
                Future<String> fAtp = SCORE_POOL.submit(() -> scoreGet("https://site.api.espn.com/apis/site/v2/sports/tennis/atp/scoreboard"));
                Future<String> fWta = SCORE_POOL.submit(() -> scoreGet("https://site.api.espn.com/apis/site/v2/sports/tennis/wta/scoreboard"));
                Future<String> fF1 = SCORE_POOL.submit(() -> scoreGet("https://site.api.espn.com/apis/site/v2/sports/racing/f1/scoreboard"));
                Future<String> fNba = SCORE_POOL.submit(() -> scoreGet("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard"));
                Future<String> fNhl = SCORE_POOL.submit(() -> scoreGet("https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/scoreboard"));
                Future<String> fUfc = SCORE_POOL.submit(() -> scoreGet("https://site.api.espn.com/apis/site/v2/sports/mma/ufc/scoreboard"));
                Future<String> fIndPro = SCORE_POOL.submit(() -> scoreGet("https://news.google.com/rss/search?q=India+Badminton+OR+Hockey+OR+Kabaddi+score+result&hl=en-IN&gl=IN&ceid=IN:en"));
                Future<String> fNewsTop = SCORE_POOL.submit(() -> scoreGet("https://news.google.com/rss?hl=hi&gl=IN&ceid=IN:hi"));
                Future<String> fNewsNat = SCORE_POOL.submit(() -> scoreGet("https://news.google.com/rss/headlines/section/topic/NATION?hl=hi&gl=IN&ceid=IN:hi"));
                Future<String> fNewsWld = SCORE_POOL.submit(() -> scoreGet("https://news.google.com/rss/headlines/section/topic/WORLD?hl=hi&gl=IN&ceid=IN:hi"));
                Future<String> fNewsSpt = SCORE_POOL.submit(() -> scoreGet("https://news.google.com/rss/headlines/section/topic/SPORTS?hl=hi&gl=IN&ceid=IN:hi"));

                List<String[]> cr = new ArrayList<>();
                String cj = safeGet(fCrPanel);
                if (cj != null) cr.addAll(parseCricket(cj));
                if (cr.isEmpty()) {
                    String hj = safeGet(fCrHead);
                    if (hj != null) cr.addAll(parseCricketHeader(hj));
                }
                scCricket = cr;

                List<String[]> foot = new ArrayList<>();
                addDedup(foot, parseFootball(safeGet(fSocPanel), "", false));
                addDedup(foot, parseScoreboardTeam(safeGet(fEpl), "EPL", "फुटबॉल", "1", false, "#38BDF8"));
                addDedup(foot, parseScoreboardTeam(safeGet(fUcl), "UCL", "फुटबॉल", "1", false, "#3B82F6"));
                addDedup(foot, parseScoreboardTeam(safeGet(fLiga), "LIGA", "फुटबॉल", "1", false, "#F59E0B"));
                addDedup(foot, parseScoreboardTeam(safeGet(fIsl), "ISL", "फुटबॉल", "1", true, "#10B981"));
                addDedup(foot, parseScoreboardTeam(safeGet(fWc), "WC", "फुटबॉल", "1", false, "#FBBF24"));
                scFoot = foot;

                List<String[]> ten = new ArrayList<>();
                addDedup(ten, parseTennis(safeGet(fAtp), "ATP"));
                addDedup(ten, parseTennis(safeGet(fWta), "WTA"));
                scTennis = ten;

                List<String[]> world = new ArrayList<>();
                addDedup(world, parseF1(safeGet(fF1)));
                addDedup(world, parseScoreboardTeam(safeGet(fNba), "NBA", "बास्केटबॉल", "4", false, "#FB923C"));
                addDedup(world, parseScoreboardTeam(safeGet(fUfc), "UFC", "MMA", "8", false, "#EF4444"));
                addDedup(world, parseScoreboardTeam(safeGet(fNhl), "NHL", "हॉकी", "7", false, "#60A5FA"));
                scWorld = world;

                scIndiaPro = parseIndiaProNews(safeGet(fIndPro));

                List<String[]> news = new ArrayList<>();
                List<String[]> nTop = parseNews(safeGet(fNewsTop), "BREAKING", "ताज़ा ख़बर", "#E11D48", 6);
                List<String[]> nNat = parseNews(safeGet(fNewsNat), "देश", "देश समाचार", "#F97316", 5);
                List<String[]> nWld = parseNews(safeGet(fNewsWld), "विश्व", "विश्व समाचार", "#0EA5E9", 5);
                List<String[]> nSpt = parseNews(safeGet(fNewsSpt), "खेल", "खेल समाचार", "#10B981", 4);
                int maxN = Math.max(Math.max(nTop.size(), nNat.size()), Math.max(nWld.size(), nSpt.size()));
                for (int i = 0; i < maxN; i++) {
                    if (i < nTop.size()) news.add(nTop.get(i));
                    if (i < nNat.size()) news.add(nNat.get(i));
                    if (i < nWld.size()) news.add(nWld.get(i));
                    if (i < nSpt.size()) news.add(nSpt.get(i));
                }
                scNewsList = news;

                ui.post(this::combineScores);
            } catch (Throwable ignored) {
            }
            scBusy = false;
            final boolean hasLive = hasAnyLive();
            final boolean ok = !scCricket.isEmpty() || !scFoot.isEmpty() || !scWorld.isEmpty() || !scNewsList.isEmpty();
            ui.post(() -> {
                if (dead) return;
                if (!visible) { parkScores = true; return; }
                if (ok) scRetryMs = hasLive ? 60_000L : 180_000L;
                else scRetryMs = scRetryMs >= 25_000L ? 45_000L : (scRetryMs < 4000L ? 4000L : scRetryMs * 2L);
                ui.removeCallbacks(scFetch);
                ui.postDelayed(scFetch, scRetryMs);
            });
        }, "scores").start();
    }

    private static String safeGet(Future<String> f) {
        try { return f.get(); } catch (Throwable ignore) { return null; }
    }

    private boolean hasAnyLive() {
        for (String[] r : scCricket) if ("in".equals(r[8])) return true;
        for (String[] r : scFoot) if ("in".equals(r[8])) return true;
        for (String[] r : scTennis) if ("in".equals(r[8])) return true;
        for (String[] r : scWorld) if ("in".equals(r[8])) return true;
        return false;
    }

    private static void addDedup(List<String[]> dst, List<String[]> src) {
        if (src == null) return;
        for (String[] r : src) {
            boolean dup = false;
            for (String[] e : dst) {
                if (e[1].equals(r[1]) && e[3].equals(r[3]) && e[9].equals(r[9])) { dup = true; break; }
            }
            if (!dup) dst.add(r);
        }
    }

    private static boolean isIndiaCricket(String disp, String league) {
        if (disp != null) {
            String dl = disp.trim();
            if (dl.equalsIgnoreCase("India") || dl.startsWith("India ") || dl.equalsIgnoreCase("IND")
                    || dl.contains("Mumbai Indians") || dl.contains("Chennai Super") || dl.contains("Royal Challengers")
                    || dl.contains("Kolkata Knight") || dl.contains("Delhi Capitals") || dl.contains("Sunrisers")
                    || dl.contains("Rajasthan Royals") || dl.contains("Punjab Kings") || dl.contains("Gujarat Titans") || dl.contains("Lucknow Super")) {
                return true;
            }
        }
        String l = league == null ? "" : league.toUpperCase(Locale.ROOT).trim();
        return l.equals("IPL") || l.equals("WPL") || l.contains("RANJI") || l.equals("IND") || l.startsWith("IND ");
    }

    private List<String[]> parseCricketHeader(String json) {
        List<String[]> out = new ArrayList<>();
        if (json == null) return out;
        try {
            JSONArray sports = new JSONObject(json).optJSONArray("sports");
            if (sports == null) return out;
            for (int s = 0; s < sports.length(); s++) {
                JSONArray leagues = sports.getJSONObject(s).optJSONArray("leagues");
                if (leagues == null) continue;
                for (int l = 0; l < leagues.length(); l++) {
                    JSONObject lgObj = leagues.getJSONObject(l);
                    String lg = lgObj.optString("abbreviation", lgObj.optString("shortName", ""));
                    if (lg.length() > 9) lg = "";
                    JSONArray evs = lgObj.optJSONArray("events");
                    if (evs == null) continue;
                    for (int e = 0; e < evs.length(); e++) {
                        try {
                            JSONObject ev = evs.getJSONObject(e);
                            JSONArray cs = ev.optJSONArray("competitors");
                            if (cs == null || cs.length() < 2) continue;
                            String state = ev.optString("status", "pre");
                            if (ev.has("fullStatus")) state = ev.getJSONObject("fullStatus").getJSONObject("type").optString("state", state);
                            String summary = ev.optString("summary", "");
                            if (ev.has("fullStatus")) summary = ev.getJSONObject("fullStatus").optString("summary", summary);
                            String[] name = new String[2], score = new String[2];
                            int bat = -1;
                            boolean india = isIndiaCricket("", lg);
                            for (int i = 0; i < 2; i++) {
                                JSONObject cp = cs.getJSONObject(i);
                                String disp = cp.optString("displayName", cp.optString("name", ""));
                                if (isIndiaCricket(disp, lg)) india = true;
                                name[i] = teamHi(disp, cp.optString("shortDisplayName", cp.optString("abbreviation", disp)));
                                String sc = cp.optString("score", "").trim();
                                score[i] = sc.isEmpty() ? "–" : sc;
                                if (cp.optBoolean("possession", false) || cp.optBoolean("winner", false)) bat = i;
                            }
                            String tag = ("in".equals(state) ? (india ? "भारत · लाइव" : "लाइव") : "post".equals(state) ? "समाप्त" : "जल्द") + " · क्रिकेट";
                            String nt = hiNote(summary);
                            String badge = lg.isEmpty() ? (india ? "IND" : "CRIC") : lg;
                            out.add(new String[] {tag, name[0], score[0], name[1], score[1], nt, String.valueOf(bat), india ? "1" : "0", state, "0", badge, "#F59E0B"});
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String scoreGet(String u) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/131 Safari/537.36");
            if (c.getResponseCode() != 200) return null;
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0 && bo.size() < 1_200_000) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /**
     * Balanced 20-26 item Broadcast Rundown:
     * Slot 0 & every ~3rd slot anchored by India/Cricket; round-robin across ALL active global sports;
     * every 3rd-4th slot = Hindi Breaking / Nation / World / Sports News. Never starves world sports!
     */
    private void combineScores() {
        List<String[]> indiaAnchor = new ArrayList<>(), crOther = new ArrayList<>();
        List<String[]> indLive = new ArrayList<>(), indOther = new ArrayList<>();
        List<String[]> crLive = new ArrayList<>(), crRest = new ArrayList<>();
        for (String[] r : scCricket) {
            if ("1".equals(r[7])) ("in".equals(r[8]) ? indLive : indOther).add(r);
            else ("in".equals(r[8]) ? crLive : crRest).add(r);
        }
        indiaAnchor.addAll(indLive);
        indiaAnchor.addAll(indOther);
        crOther.addAll(crLive);
        crOther.addAll(crRest);

        // Interleave India Pro/Olympic sports (Badminton, Hockey, Kabaddi) & ISL into world pool with India priority
        List<String[]> globalPool = new ArrayList<>();
        int maxG = Math.max(Math.max(scFoot.size(), scTennis.size()), Math.max(Math.max(scWorld.size(), scIndiaPro.size()), crOther.size()));
        for (int i = 0; i < maxG; i++) {
            if (i < scIndiaPro.size()) globalPool.add(scIndiaPro.get(i));
            if (i < scFoot.size()) globalPool.add(scFoot.get(i));
            if (i < scWorld.size()) globalPool.add(scWorld.get(i));
            if (i < scTennis.size()) globalPool.add(scTennis.get(i));
            if (i < crOther.size()) globalPool.add(crOther.get(i));
        }

        List<String[]> out = new ArrayList<>();
        int ia = 0, gp = 0, nw = 0;
        if (ia < indiaAnchor.size()) out.add(indiaAnchor.get(ia++));
        else if (gp < globalPool.size()) out.add(globalPool.get(gp++));

        while (out.size() < 26 && (ia < indiaAnchor.size() || gp < globalPool.size() || nw < scNewsList.size())) {
            int pos = out.size();
            if (pos % 3 == 0 && ia < indiaAnchor.size()) {
                out.add(indiaAnchor.get(ia++));
            } else if ((pos % 4 == 2 || (ia >= indiaAnchor.size() && gp >= globalPool.size())) && nw < scNewsList.size()) {
                out.add(scNewsList.get(nw++));
            } else if (gp < globalPool.size()) {
                out.add(globalPool.get(gp++));
            } else if (ia < indiaAnchor.size()) {
                out.add(indiaAnchor.get(ia++));
            } else if (nw < scNewsList.size()) {
                out.add(scNewsList.get(nw++));
            } else {
                break;
            }
        }
        if (!out.isEmpty()) {
            scMatches.clear();
            scMatches.addAll(out);
            saveCachedScores(out);
        }
        bindMatch(false);
    }

    private java.util.List<String[]> parseCricket(String json) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        if (json == null) return out;
        try {
            JSONArray groups = new JSONObject(json).getJSONArray("scores");
            for (int g = 0; g < groups.length(); g++) {
                JSONObject grp = groups.getJSONObject(g);
                String league = "";
                try { league = grp.getJSONArray("leagues").getJSONObject(0).optString("abbreviation", ""); } catch (Throwable ignored) {}
                JSONArray evs = grp.getJSONArray("events");
                for (int e = 0; e < evs.length(); e++) {
                    try { String[] row = cricketEntry(evs.getJSONObject(e), league); if (row != null) out.add(row); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** {tag, nameA, scoreA, nameB, scoreB, note, batting (0/1/-1), india (1/0), state, kind, badge, accent}. */
    private String[] cricketEntry(JSONObject ev, String league) throws Exception {
        JSONObject comp = ev.getJSONArray("competitions").getJSONObject(0);
        JSONArray cs = comp.getJSONArray("competitors");
        if (cs.length() < 2) return null;
        String evId = ev.optString("id", "");
        String state = ev.getJSONObject("status").getJSONObject("type").optString("state", "pre");
        String summary = ev.getJSONObject("status").optString("summary", "");
        String[] name = new String[2], score = new String[2];
        int bat = -1;
        boolean india = isIndiaCricket("", league);
        for (int i = 0; i < 2; i++) {
            JSONObject cp = cs.getJSONObject(i);
            JSONObject tm = cp.getJSONObject("team");
            String disp = tm.optString("displayName", "");
            if (isIndiaCricket(disp, league)) india = true;
            name[i] = teamHi(disp, tm.optString("shortDisplayName", disp));
            String sc = cp.optString("score", "").trim();
            int cut = sc.indexOf(" (");
            String base = cut > 0 ? sc.substring(0, cut) : sc;
            JSONArray ls = cp.optJSONArray("linescores");
            if (ls != null && "in".equals(state)) {
                for (int k = 0; k < ls.length(); k++) {
                    JSONObject l = ls.getJSONObject(k);
                    if (l.optBoolean("isBatting") && l.optInt("isCurrent") == 1) {
                        bat = i;
                        double ov = l.optDouble("overs", 0);
                        if (ov > 0) base = base + " (" + (ov == Math.floor(ov) ? String.valueOf((int) ov) : String.valueOf(ov)) + ")";
                    }
                }
            }
            score[i] = base.isEmpty() ? "–" : base;
        }
        String nt = hiNote(summary);
        if (india && "in".equals(state) && !evId.isEmpty()) {
            String ballInfo = fetchLiveCricketDetail(evId);
            if (!ballInfo.isEmpty()) nt = ballInfo;
        }
        String lg = league.length() > 9 ? "" : league;
        String tag = ("in".equals(state) ? (india ? "भारत · लाइव" : "लाइव") : "post".equals(state) ? "समाप्त" : "जल्द") + " · क्रिकेट";
        String badge = lg.isEmpty() ? (india ? "IND" : "CRIC") : lg;
        return new String[] {tag, name[0], score[0], name[1], score[1], nt, String.valueOf(bat), india ? "1" : "0", state, "0", badge, "#F59E0B"};
    }

    private static String fetchLiveCricketDetail(String eventId) {
        try {
            String raw = scoreGet("https://site.web.api.espn.com/apis/site/v2/sports/cricket/summary?event=" + eventId);
            if (raw == null) return "";
            JSONObject root = new JSONObject(raw);
            JSONObject sit = root.optJSONObject("situation");
            StringBuilder sb = new StringBuilder();
            if (sit != null) {
                String rr = sit.optString("requiredRunRate", "");
                String crr = sit.optString("currentRunRate", "");
                JSONArray bats = sit.optJSONArray("batters");
                if (bats != null && bats.length() > 0) {
                    JSONObject b0 = bats.getJSONObject(0);
                    String bn = b0.optJSONObject("athlete") != null ? b0.optJSONObject("athlete").optString("shortName", "") : "";
                    String bs = b0.optString("runs", "") + "(" + b0.optString("balls", "") + ")";
                    if (!bn.isEmpty()) sb.append(bn).append(" ").append(bs);
                }
                if (!rr.isEmpty()) sb.append(sb.length() > 0 ? " · RRR " : "RRR ").append(rr);
                else if (!crr.isEmpty()) sb.append(sb.length() > 0 ? " · CRR " : "CRR ").append(crr);
            }
            if (sb.length() == 0) {
                JSONObject hdr = root.optJSONObject("header");
                if (hdr != null) {
                    JSONArray comps = hdr.optJSONArray("competitions");
                    if (comps != null && comps.length() > 0) {
                        sb.append(comps.getJSONObject(0).optJSONObject("status").optString("summary", ""));
                    }
                }
            }
            return hiNote(sb.toString().trim());
        } catch (Throwable ignore) {
            return "";
        }
    }

    private List<String[]> parseFootball(String json, String badgeOverride, boolean indiaLeague) {
        List<String[]> live = new ArrayList<>(), post = new ArrayList<>(), pre = new ArrayList<>();
        if (json == null) return live;
        try {
            JSONArray groups = new JSONObject(json).getJSONArray("scores");
            for (int g = 0; g < groups.length(); g++) {
                JSONObject grp = groups.getJSONObject(g);
                String league = "";
                try { league = grp.getJSONArray("leagues").getJSONObject(0).optString("name", ""); } catch (Throwable ignored) {}
                if (league.contains("Women") || league.contains("Femenil") || league.contains("U19") || league.contains("U-19")) continue;
                String abbr = badgeOverride.isEmpty() ? shortFootBadge(league) : badgeOverride;
                JSONArray evs = grp.getJSONArray("events");
                for (int e = 0; e < evs.length(); e++) {
                    try {
                        JSONObject ev = evs.getJSONObject(e);
                        String state = ev.getJSONObject("status").getJSONObject("type").optString("state", "pre");
                        String detail = ev.getJSONObject("status").getJSONObject("type").optString("shortDetail", "");
                        JSONArray cs = ev.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors");
                        if (cs.length() < 2) continue;
                        JSONObject a = cs.getJSONObject(0), b = cs.getJSONObject(1);
                        String d1 = "HT".equals(detail) ? "हाफ टाइम" : detail;
                        String lg = league.length() > 24 ? league.substring(0, 24) : league;
                        String[] row = {("in".equals(state) ? "लाइव · " + d1 : "post".equals(state) ? "समाप्त" : "जल्द") + " · फुटबॉल",
                                a.getJSONObject("team").optString("shortDisplayName", ""), a.optString("score", "pre".equals(state) ? "vs" : "0"),
                                b.getJSONObject("team").optString("shortDisplayName", ""), b.optString("score", "pre".equals(state) ? "" : "0"),
                                ("pre".equals(state) ? detail + " · " : "") + lg,
                                a.optBoolean("winner") ? "0" : b.optBoolean("winner") ? "1" : "-1",
                                indiaLeague ? "1" : "0", state, "1", abbr, "#38BDF8"};
                        ("in".equals(state) ? live : "post".equals(state) ? post : pre).add(row);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        live.addAll(post);
        live.addAll(pre.subList(0, Math.min(3, pre.size())));
        return live;
    }

    private static String shortFootBadge(String league) {
        if (league == null) return "SOC";
        String l = league.toLowerCase(Locale.ROOT);
        if (l.contains("premier league") && l.contains("english")) return "EPL";
        if (l.contains("champions")) return "UCL";
        if (l.contains("laliga") || l.contains("la liga")) return "LIGA";
        if (l.contains("indian super")) return "ISL";
        if (l.contains("world cup")) return "WC";
        if (l.contains("bundesliga")) return "BUN";
        if (l.contains("serie a")) return "SER";
        return "SOC";
    }

    private List<String[]> parseScoreboardTeam(String json, String badge, String sportHi, String kind, boolean india, String accent) {
        List<String[]> live = new ArrayList<>(), post = new ArrayList<>(), pre = new ArrayList<>();
        if (json == null) return live;
        try {
            JSONArray evs = new JSONObject(json).optJSONArray("events");
            if (evs == null) return live;
            for (int e = 0; e < evs.length(); e++) {
                try {
                    JSONObject ev = evs.getJSONObject(e);
                    JSONObject comp = ev.getJSONArray("competitions").getJSONObject(0);
                    String state = comp.getJSONObject("status").getJSONObject("type").optString("state", "pre");
                    String detail = comp.getJSONObject("status").getJSONObject("type").optString("shortDetail", "");
                    JSONArray cs = comp.optJSONArray("competitors");
                    if (cs == null || cs.length() < 2) continue;
                    String[] nm = new String[2], sc = new String[2];
                    int win = -1;
                    for (int i = 0; i < 2; i++) {
                        JSONObject cp = cs.getJSONObject(i);
                        JSONObject tm = cp.optJSONObject("team");
                        JSONObject ath = cp.optJSONObject("athlete");
                        nm[i] = tm != null ? tm.optString("shortDisplayName", tm.optString("abbreviation", ""))
                                : ath != null ? ath.optString("shortName", ath.optString("displayName", "")) : "";
                        sc[i] = cp.optString("score", "pre".equals(state) ? (i == 0 ? "vs" : "") : "0");
                        if (cp.optBoolean("winner", false)) win = i;
                    }
                    if (nm[0].isEmpty() || nm[1].isEmpty()) continue;
                    String tag = ("in".equals(state) ? "लाइव" : "post".equals(state) ? "समाप्त" : "जल्द") + " · " + sportHi;
                    String[] row = {tag, nm[0], sc[0], nm[1], sc[1], detail, String.valueOf(win), india ? "1" : "0", state, kind, badge, accent};
                    ("in".equals(state) ? live : "post".equals(state) ? post : pre).add(row);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        live.addAll(post.subList(0, Math.min(4, post.size())));
        live.addAll(pre.subList(0, Math.min(3, pre.size())));
        return live;
    }

    private List<String[]> parseF1(String json) {
        List<String[]> out = new ArrayList<>();
        if (json == null) return out;
        try {
            JSONArray evs = new JSONObject(json).optJSONArray("events");
            if (evs == null) return out;
            for (int e = 0; e < evs.length() && out.size() < 3; e++) {
                JSONObject ev = evs.getJSONObject(e);
                String name = ev.optString("shortName", ev.optString("name", "Formula 1"));
                JSONArray comps = ev.optJSONArray("competitions");
                if (comps == null || comps.length() == 0) continue;
                JSONObject comp = comps.getJSONObject(comps.length() - 1);
                String state = comp.getJSONObject("status").getJSONObject("type").optString("state", "pre");
                String detail = comp.getJSONObject("status").getJSONObject("type").optString("shortDetail", name);
                JSONArray cs = comp.optJSONArray("competitors");
                if (cs != null && cs.length() >= 2) {
                    String p1 = cs.getJSONObject(0).getJSONObject("athlete").optString("shortName", "P1");
                    String p2 = cs.getJSONObject(1).getJSONObject("athlete").optString("shortName", "P2");
                    out.add(new String[] {("in".equals(state) ? "लाइव" : "post".equals(state) ? "समाप्त" : "जल्द") + " · F1",
                            "P1 " + p1, "1st", "P2 " + p2, "2nd", name + " · " + detail, "0", "0", state, "5", "F1", "#EF4444"});
                } else {
                    out.add(new String[] {"F1 रेस", name, "GP", detail, "", "Formula 1 World Championship", "-1", "0", state, "5", "F1", "#EF4444"});
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private List<String[]> parseTennis(String json, String tourBadge) {
        List<String[]> live = new ArrayList<>(), post = new ArrayList<>(), pre = new ArrayList<>();
        if (json == null) return live;
        try {
            JSONArray evs = new JSONObject(json).getJSONArray("events");
            for (int e = 0; e < evs.length(); e++) {
                JSONObject ev = evs.getJSONObject(e);
                String tour = ev.optString("name", "");
                JSONArray gr = ev.optJSONArray("groupings");
                if (gr == null) continue;
                for (int g = 0; g < gr.length(); g++) {
                    JSONArray ms = gr.getJSONObject(g).optJSONArray("competitions");
                    if (ms == null) continue;
                    for (int m = 0; m < ms.length(); m++) {
                        try {
                            JSONObject cm = ms.getJSONObject(m);
                            String state = cm.getJSONObject("status").getJSONObject("type").optString("state", "pre");
                            JSONArray cs = cm.getJSONArray("competitors");
                            if (cs.length() < 2) continue;
                            String[] nm = new String[2], sc = new String[2];
                            boolean ind = false;
                            for (int i = 0; i < 2; i++) {
                                JSONObject cp = cs.getJSONObject(i);
                                JSONObject at = cp.getJSONObject("athlete");
                                nm[i] = at.optString("shortName", at.optString("displayName", ""));
                                String flag = at.optJSONObject("flag") != null ? at.optJSONObject("flag").optString("alt", "") : "";
                                if (flag.contains("India") || nm[i].contains("Nagal") || nm[i].contains("Bopanna") || nm[i].contains("Bhambri")) ind = true;
                                StringBuilder sb = new StringBuilder();
                                JSONArray ls = cp.optJSONArray("linescores");
                                if (ls != null) for (int k = 0; k < ls.length(); k++) sb.append(sb.length() > 0 ? " " : "").append((int) ls.getJSONObject(k).optDouble("value", 0));
                                sc[i] = sb.length() == 0 ? ("pre".equals(state) && i == 0 ? "vs" : "–") : sb.toString();
                            }
                            String round = cm.optJSONObject("round") != null ? cm.getJSONObject("round").optString("displayName", "") : "";
                            boolean w0 = cs.getJSONObject(0).optBoolean("winner"), w1 = cs.getJSONObject(1).optBoolean("winner");
                            String[] row = {("in".equals(state) ? "लाइव" : "post".equals(state) ? "समाप्त" : "जल्द") + " · टेनिस",
                                    nm[0], sc[0], nm[1], sc[1], (round.isEmpty() ? tour : round + " · " + tour),
                                    w0 ? "0" : w1 ? "1" : "-1", ind ? "1" : "0", state, "2", tourBadge, "#A3E635"};
                            ("in".equals(state) ? live : "post".equals(state) ? post : pre).add(row);
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
        live.addAll(post.subList(0, Math.min(4, post.size())));
        live.addAll(pre.subList(0, Math.min(2, pre.size())));
        return live;
    }

    private List<String[]> parseIndiaProNews(String xml) {
        List<String[]> out = new ArrayList<>();
        if (xml == null) return out;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<item>(.*?)</item>", java.util.regex.Pattern.DOTALL).matcher(xml);
            while (m.find() && out.size() < 6) {
                String block = m.group(1);
                String t = extractTag(block, "title");
                if (t.isEmpty()) continue;
                int dash = t.lastIndexOf(" - ");
                String head = dash > 0 ? t.substring(0, dash) : t, src = dash > 0 ? t.substring(dash + 3) : "India Sports";
                String low = head.toLowerCase(Locale.ROOT);
                String kind = low.contains("kabaddi") || low.contains("pkl") ? "9"
                        : low.contains("hockey") || low.contains("fih") ? "7" : "6";
                String badge = "9".equals(kind) ? "PKL" : "7".equals(kind) ? "FIH" : "BWF";
                String tag = "9".equals(kind) ? "भारत · कबड्डी" : "7".equals(kind) ? "भारत · हॉकी" : "भारत · बैडमिंटन";
                String state = low.contains("live") ? "in" : "post";
                String age = relAge(extractTag(block, "pubDate"));
                if (head.length() > 70) head = head.substring(0, 67) + "…";
                out.add(new String[] {tag, head, "", "", "", src + (age.isEmpty() ? "" : " · " + age), "-1", "1", state, kind, badge, "#F97316"});
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /** Hindi news items (Breaking, Nation, World, Sports) with source + relative age metadata. */
    private java.util.List<String[]> parseNews(String xml, String badge, String tag, String accent, int cap) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        if (xml == null) return out;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<item>(.*?)</item>", java.util.regex.Pattern.DOTALL).matcher(xml);
            while (m.find() && out.size() < cap) {
                String block = m.group(1);
                String t = extractTag(block, "title");
                if (t.isEmpty()) continue;
                int dash = t.lastIndexOf(" - ");
                String head = dash > 0 ? t.substring(0, dash) : t, src = dash > 0 ? t.substring(dash + 3) : "";
                if (head.length() > 130) head = head.substring(0, 127) + "…";
                String age = relAge(extractTag(block, "pubDate"));
                String meta = src.isEmpty() ? age : (age.isEmpty() ? src : src + " · " + age);
                out.add(new String[] {tag, head, "", "", "", meta, "-1", "देश".equals(badge) ? "1" : "0", "news", "3", badge, accent});
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String extractTag(String block, String tag) {
        int a = block.indexOf("<" + tag + ">"), b = block.indexOf("</" + tag + ">");
        if (a < 0 || b <= a) return "";
        return block.substring(a + tag.length() + 2, b).replace("<![CDATA[", "").replace("]]>", "")
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").trim();
    }

    private static String relAge(String pubDate) {
        if (pubDate == null || pubDate.isEmpty()) return "";
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("GMT"));
            Date dt = fmt.parse(pubDate);
            if (dt == null) return "";
            long mins = Math.max(0L, (System.currentTimeMillis() - dt.getTime()) / 60_000L);
            if (mins < 2) return "अभी";
            if (mins < 60) return mins + "m ago";
            long hrs = mins / 60L;
            if (hrs < 24) return hrs + "h ago";
            return (hrs / 24L) + "d ago";
        } catch (Throwable ignore) {
            return "";
        }
    }

    /** Full-Screen Live TV Sports & Breaking News Studio Hub with category filter tabs. */
    private void openSportsOrNews() {
        FrameLayout p = page("Live Sports & Breaking News Studio");
        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);

        final String[] tabs = {"ALL", "INDIA & CRICKET", "FOOTBALL", "WORLD SPORTS", "BREAKING NEWS"};
        final TextView[] tabViews = new TextView[tabs.length];
        LinearLayout tabBar = new LinearLayout(act);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setPadding(0, 0, 0, dp(10));

        ScrollView scroller = new ScrollView(act);
        final LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(list, new FrameLayout.LayoutParams(-1, -2));

        final Runnable[] renderTab = new Runnable[1];
        final int[] activeTab = {0};
        renderTab[0] = () -> {
            for (int i = 0; i < tabs.length; i++) {
                boolean sel = i == activeTab[0];
                tabViews[i].setBackground(new LayerDrawable(new Drawable[] {
                        chipBg(sel ? 0xD80EA5E9 : 0x441E293B, sel ? 0xFFBAE6FD : 0x6694A3B8, 14 * d),
                        new GlassTop(14 * d, d)}));
                tabViews[i].setTextColor(sel ? Color.WHITE : 0xFFCBD5E1);
            }
            list.removeAllViews();
            int f = activeTab[0];
            List<String[]> src = new ArrayList<>(scMatches);
            if (f == 1) {
                src.clear();
                for (String[] r : scCricket) src.add(r);
                for (String[] r : scIndiaPro) src.add(r);
            } else if (f == 2) {
                src = scFoot;
            } else if (f == 3) {
                src = new ArrayList<>();
                src.addAll(scWorld);
                src.addAll(scTennis);
            } else if (f == 4) {
                src = scNewsList;
            }
            if (src.isEmpty()) {
                TextView empty = tv("Fetching live feeds…", 14, 0xFFCBD5E1, false);
                empty.setPadding(dp(8), dp(20), dp(8), dp(20));
                list.addView(empty);
                fetchScores();
                return;
            }
            for (String[] m : src) {
                LinearLayout card = new LinearLayout(act);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(glassBox(14 * d, 0xCC0F172A, 0xCC1E293B, 0xDD0B1328, 0x7738BDF8, 1.1f));
                card.setPadding(dp(12), dp(8), dp(14), dp(10));

                int k = 0;
                try { k = Integer.parseInt(m[9]); } catch (Throwable ignore) {}
                SportsArt ico = new SportsArt(act);
                ico.setKind(k);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(42), dp(42));
                ilp.rightMargin = dp(12);
                card.addView(ico, ilp);

                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                String stStr = "in".equals(m[8]) ? "● LIVE" : "post".equals(m[8]) ? "FINAL" : "news".equals(m[8]) ? ("BREAKING".equals(m.length > 10 ? m[10] : "") ? "BREAKING" : "NEWS") : "UPCOMING";
                String chip = prettyLeagueTitle(m.length > 10 ? m[10] : "", k, "1".equals(m[7])) + " · " + stStr;
                TextView hdr = tv(chip, 10f, "in".equals(m[8]) ? 0xFFFCA5A5 : 0xFF7DD3FC, true);
                hdr.setIncludeFontPadding(true);
                col.addView(hdr);

                if (k == 3 || m[3].isEmpty()) {
                    TextView hl = tv(m[1], 13.5f, Color.WHITE, true);
                    hl.setSingleLine(false);
                    hl.setMaxLines(3);
                    hl.setIncludeFontPadding(true);
                    hl.setPadding(0, dp(2), 0, dp(2));
                    col.addView(hl);
                } else {
                    TextView l1 = tv(m[1] + "   " + m[2], 13f, Color.WHITE, true);
                    TextView l2 = tv(m[3] + "   " + m[4], 13f, 0xFFE2E8F0, true);
                    l1.setIncludeFontPadding(true);
                    l2.setIncludeFontPadding(true);
                    col.addView(l1);
                    col.addView(l2);
                }
                if (!m[5].isEmpty()) {
                    TextView sub = tv(m[5], 10.5f, 0xFF93C5FD, false);
                    sub.setIncludeFontPadding(true);
                    col.addView(sub);
                }
                card.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
                clp.bottomMargin = dp(6);
                list.addView(card, clp);
            }
        };

        for (int i = 0; i < tabs.length; i++) {
            final int ti = i;
            TextView tb = tv(tabs[i], 11f, Color.WHITE, true);
            tb.setPadding(dp(12), dp(6), dp(12), dp(6));
            tb.setClickable(true);
            tb.setFocusable(true);
            tb.setOnClickListener(v -> { activeTab[0] = ti; renderTab[0].run(); });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
            tlp.rightMargin = dp(8);
            tabBar.addView(tb, tlp);
            tabViews[i] = tb;
        }
        wrap.addView(tabBar);
        wrap.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1f));
        p.addView(wrap, at(dp(32), dp(68), sw - dp(80) - dp(64), sh - dp(60) - dp(86)));
        renderTab[0].run();
    }

    private static String teamHi(String disp, String fallback) {
        String base = disp, suffix = "";
        if (base.endsWith(" Women")) { base = base.substring(0, base.length() - 6); suffix = " (म)"; }
        else if (base.endsWith(" A")) { base = base.substring(0, base.length() - 2); suffix = " A"; }
        String hi = HI.get(base);
        return hi != null ? hi + suffix : fallback;
    }

    /** ESPN's English match note, in Hindi where it is a known kind of note. */
    private static String hiNote(String s) {
        if (s == null || s.isEmpty()) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?) won by (\\d+) (wkts?|wickets?|runs?)").matcher(s);
        if (m.find()) return teamHi(m.group(1).trim(), m.group(1).trim()) + " " + m.group(2) + (m.group(3).startsWith("r") ? " रन" : " विकेट") + " से जीता";
        m = java.util.regex.Pattern.compile("^(.*?) (trail|lead) by (\\d+) runs").matcher(s);
        if (m.find()) return teamHi(m.group(1).trim(), m.group(1).trim()) + " " + m.group(3) + (m.group(2).equals("trail") ? " रन पीछे" : " रन आगे");
        m = java.util.regex.Pattern.compile("^(.*?) won toss(.*)$").matcher(s);
        if (m.find()) return "टॉस " + teamHi(m.group(1).trim(), m.group(1).trim()) + " ने जीता" + (m.group(2).contains("batted") ? ", पहले बल्लेबाज़ी" : m.group(2).contains("bowled") ? ", पहले गेंदबाज़ी" : "");
        m = java.util.regex.Pattern.compile("Starts at (\\S+)").matcher(s);
        if (m.find()) return "शुरू " + m.group(1) + " (स्थानीय)";
        if (s.startsWith("Match tied")) return "मैच टाई";
        if (s.startsWith("No result")) return "कोई नतीजा नहीं";
        if (s.startsWith("Match drawn") || s.startsWith("Drawn")) return "मैच ड्रॉ";
        if (s.startsWith("Abandoned")) return "मैच रद्द";
        return s.replace("Stumps", "स्टम्प्स").replace("Lunch", "लंच").replace("Tea", "चाय").replace("Day ", "दिन ");
    }

    /** Cached 2x-supersampled 3D Studio Sports & Broadcast Globe icons (`kind = 0..9`). */
    static final class SportsArt extends View {
        private static final SparseArray<Bitmap> CACHE = new SparseArray<>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF();
        private int kind;

        SportsArt(Context c) { super(c); }

        void setKind(int k) { if (k != kind) { kind = k; invalidate(); } }

        static void releaseCache() {
            for (int i = 0; i < CACHE.size(); i++) {
                Bitmap bm = CACHE.valueAt(i);
                if (bm != null) { try { if (!bm.isRecycled()) bm.recycle(); } catch (Throwable ignore) {} }
            }
            CACHE.clear();
        }

        private static Bitmap getIconBmp(int kind, int sz) {
            int key = ((kind & 0xFF) << 16) | (sz & 0xFFFF);
            Bitmap bm = CACHE.get(key);
            if (bm != null && !bm.isRecycled()) return bm;
            if (CACHE.size() > 36) releaseCache();
            int bsz = Math.max(32, sz * 2);
            try {
                bm = Bitmap.createBitmap(bsz, bsz, Bitmap.Config.ARGB_8888);
                Canvas cc = new Canvas(bm);
                cc.save();
                cc.translate(bsz * 0.05f, bsz * 0.05f);
                cc.scale(0.90f, 0.90f);
                drawStudioIcon(cc, bsz, bsz, kind);
                cc.restore();
                CACHE.put(key, bm);
                return bm;
            } catch (Throwable ignore) {
                if (bm != null) { try { if (!bm.isRecycled()) bm.recycle(); } catch (Throwable ig) {} }
                return null;
            }
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int sz = Math.min(w, h);
            Bitmap bm = getIconBmp(kind, sz);
            if (bm == null || bm.isRecycled()) return;
            float ox = (w - sz) * 0.5f, oy = (h - sz) * 0.5f;
            dst.set(ox, oy, ox + sz, oy + sz);
            c.drawBitmap(bm, null, dst, p);
        }

        private static void drawStudioIcon(Canvas c, float w, float h, int kind) {
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            switch (kind) {
                case 1: football(c, w, h, q); break;
                case 2: tennis(c, w, h, q); break;
                case 3: globeNews(c, w, h, q); break;
                case 4: basketball(c, w, h, q); break;
                case 5: racingFlag(c, w, h, q); break;
                case 6: shuttlecock(c, w, h, q); break;
                case 7: hockey(c, w, h, q); break;
                case 8: octagonUfc(c, w, h, q); break;
                case 9: kabaddiShield(c, w, h, q); break;
                default: cricket(c, w, h, q); break;
            }
        }

        private static void studioShadow(Canvas c, float cx, float cy, float rx, float ry, Paint q) {
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(cx, cy, rx, 0x77000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), q);
            q.setShader(null);
        }

        /** 0: Natural satin English willow bat + 3D crimson seasoned leather cricket ball with stitched white seam. */
        private static void cricket(Canvas c, float w, float h, Paint q) {
            studioShadow(c, w * 0.52f, h * 0.90f, w * 0.42f, h * 0.08f, q);
            c.save();
            c.rotate(-34f, w * 0.46f, h * 0.50f);
            // Natural English willow blade
            RectF blade = new RectF(w * 0.34f, h * 0.28f, w * 0.58f, h * 0.88f);
            q.setStyle(Paint.Style.FILL);
            q.setShader(new LinearGradient(blade.left, 0, blade.right, 0,
                    new int[] {0xFFB8864B, 0xFFF3D7AB, 0xFFE3BA82, 0xFF8B5A2B}, new float[] {0f, 0.38f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(blade, w * 0.055f, w * 0.055f, q);
            q.setShader(null);
            // Sweet-spot bevel ridge
            q.setColor(0x66FFFDF5);
            q.setStrokeWidth(w * 0.022f);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(w * 0.46f, h * 0.34f, w * 0.46f, h * 0.82f, q);
            q.setStrokeWidth(w * 0.014f);
            q.setColor(0xAA4A2C11);
            c.drawRoundRect(blade, w * 0.055f, w * 0.055f, q);
            // Cane handle + dark textured rubber grip
            q.setStyle(Paint.Style.FILL);
            q.setShader(new LinearGradient(w * 0.42f, 0, w * 0.50f, 0, new int[] {0xFF1F2937, 0xFF4B5563, 0xFF111827}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(w * 0.425f, h * 0.03f, w * 0.495f, h * 0.30f), w * 0.03f, w * 0.03f, q);
            q.setShader(null);
            c.restore();

            // Seasoned crimson leather cricket ball
            float bx = w * 0.67f, by = h * 0.66f, br = w * 0.24f;
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(bx - br * 0.35f, by - br * 0.38f, br * 1.55f,
                    new int[] {0xFFFF9B8E, 0xFFDC2626, 0xFF881313, 0xFF450707}, new float[] {0f, 0.30f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, q);
            q.setShader(null);
            // Specular gloss
            q.setShader(new RadialGradient(bx - br * 0.36f, by - br * 0.40f, br * 0.42f, 0xAAFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(bx - br * 0.36f, by - br * 0.40f, br * 0.42f, q);
            q.setShader(null);
            // Double-row stitched white linen seam
            c.save();
            Path bClip = new Path();
            bClip.addCircle(bx, by, br, Path.Direction.CW);
            c.clipPath(bClip);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(br * 0.10f);
            q.setColor(0xFFFDFBF7);
            q.setPathEffect(new android.graphics.DashPathEffect(new float[] {br * 0.20f, br * 0.12f}, 0));
            c.drawArc(new RectF(bx - br * 0.56f, by - br * 1.05f, bx + br * 0.56f, by + br * 1.05f), 255, 130, false, q);
            c.drawArc(new RectF(bx - br * 0.42f, by - br * 1.05f, bx + br * 0.70f, by + br * 1.05f), 255, 130, false, q);
            q.setPathEffect(null);
            c.restore();
        }

        private static Path pentagon(float cx, float cy, float r, float startDeg) {
            Path pa = new Path();
            for (int i = 0; i < 5; i++) {
                double a = Math.toRadians(startDeg + 72 * i);
                float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                if (i == 0) pa.moveTo(x, y); else pa.lineTo(x, y);
            }
            pa.close();
            return pa;
        }

        /** 1: Photorealistic 3D ivory/black Telstar football. */
        private static void football(Canvas c, float w, float h, Paint q) {
            float cx = w * 0.50f, cy = h * 0.48f, r = Math.min(w, h) * 0.42f;
            studioShadow(c, cx, h * 0.90f, r * 0.85f, r * 0.14f, q);
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.36f, r * 1.55f,
                    new int[] {0xFFFFFFFF, 0xFFE2E8F0, 0xFF94A3B8, 0xFF475569}, new float[] {0f, 0.45f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, q);
            q.setShader(null);
            c.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            c.clipPath(clip);
            q.setColor(0xFF18181B);
            c.drawPath(pentagon(cx, cy, r * 0.29f, -90), q);
            q.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 5; i++) {
                double a = Math.toRadians(-90 + 72 * i);
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeWidth(r * 0.055f);
                q.setColor(0xFF334155);
                c.drawLine(cx + (float) Math.cos(a) * r * 0.28f, cy + (float) Math.sin(a) * r * 0.28f,
                        cx + (float) Math.cos(a) * r * 0.64f, cy + (float) Math.sin(a) * r * 0.64f, q);
                q.setStyle(Paint.Style.FILL);
                q.setColor(0xFF18181B);
                c.drawPath(pentagon(cx + (float) Math.cos(a) * r * 0.86f, cy + (float) Math.sin(a) * r * 0.86f, r * 0.21f, (float) Math.toDegrees(a) + 180), q);
            }
            q.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.38f, r * 0.55f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx - r * 0.35f, cy - r * 0.38f, r * 0.55f, q);
            q.setShader(null);
            c.restore();
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(r * 0.04f);
            q.setColor(0x660F172A);
            c.drawCircle(cx, cy, r, q);
        }

        /** 2: Photorealistic 3D optic-yellow fuzzy felt tennis ball with beveled white hourglass seam. */
        private static void tennis(Canvas c, float w, float h, Paint q) {
            float cx = w * 0.50f, cy = h * 0.48f, r = Math.min(w, h) * 0.41f;
            studioShadow(c, cx, h * 0.90f, r * 0.82f, r * 0.14f, q);
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(cx - r * 0.32f, cy - r * 0.36f, r * 1.55f,
                    new int[] {0xFFF7FF8A, 0xFFD9EE2B, 0xFF9AB810, 0xFF556B06}, new float[] {0f, 0.40f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, q);
            q.setShader(null);
            c.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            c.clipPath(clip);
            // Felt stipple texture
            java.util.Random rn = new java.util.Random(42);
            for (int i = 0; i < 160; i++) {
                double a1 = rn.nextDouble() * Math.PI * 2, rr = Math.sqrt(rn.nextDouble()) * 0.94;
                q.setColor(rn.nextBoolean() ? 0x22FFFFFF : 0x224B5305);
                c.drawCircle(cx + (float) (Math.cos(a1) * rr * r), cy + (float) (Math.sin(a1) * rr * r), r * 0.022f, q);
            }
            // Beveled white rubber hourglass seam
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeCap(Paint.Cap.ROUND);
            q.setStrokeWidth(r * 0.15f);
            q.setColor(0x663F4E06);
            c.drawArc(new RectF(cx - r * 1.48f, cy - r * 0.86f, cx + r * 0.18f, cy + r * 0.86f), -54, 108, false, q);
            c.drawArc(new RectF(cx - r * 0.18f, cy - r * 0.86f, cx + r * 1.48f, cy + r * 0.86f), 126, 108, false, q);
            q.setStrokeWidth(r * 0.10f);
            q.setColor(0xFFFDFEF8);
            c.drawArc(new RectF(cx - r * 1.48f, cy - r * 0.86f, cx + r * 0.18f, cy + r * 0.86f), -54, 108, false, q);
            c.drawArc(new RectF(cx - r * 0.18f, cy - r * 0.86f, cx + r * 1.48f, cy + r * 0.86f), 126, 108, false, q);
            c.restore();
        }

        /** 3: Broadcast Studio Sapphire & Gold Earth Globe with continents and tilted golden orbital broadcast ring. */
        private static void globeNews(Canvas c, float w, float h, Paint q) {
            float cx = w * 0.50f, cy = h * 0.49f, r = Math.min(w, h) * 0.36f;
            studioShadow(c, cx, h * 0.90f, r * 0.90f, r * 0.14f, q);
            // Back half of golden orbital broadcast ring
            c.save();
            c.rotate(-24f, cx, cy);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(r * 0.11f);
            q.setShader(new LinearGradient(cx - r * 1.35f, cy, cx + r * 1.35f, cy, new int[] {0xFF92400E, 0xFFFDE68A, 0xFFD97706}, null, Shader.TileMode.CLAMP));
            RectF orbit = new RectF(cx - r * 1.32f, cy - r * 0.40f, cx + r * 1.32f, cy + r * 0.40f);
            c.drawArc(orbit, 180, 180, false, q);
            q.setShader(null);
            c.restore();

            // Sapphire ocean sphere
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(cx - r * 0.32f, cy - r * 0.34f, r * 1.55f,
                    new int[] {0xFF60A5FA, 0xFF2563EB, 0xFF1E3A8A, 0xFF091638}, new float[] {0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, q);
            q.setShader(null);

            // Sculpted emerald-gold continents + subtle grid lines
            c.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            c.clipPath(clip);
            q.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, 0xFF34D399, 0xFFFBBF24, Shader.TileMode.CLAMP));
            Path land1 = new Path();
            land1.moveTo(cx - r * 0.52f, cy - r * 0.56f);
            land1.cubicTo(cx - r * 0.10f, cy - r * 0.68f, cx + r * 0.18f, cy - r * 0.32f, cx - r * 0.05f, cy - r * 0.06f);
            land1.cubicTo(cx - r * 0.32f, cy + r * 0.12f, cx - r * 0.66f, cy - r * 0.22f, cx - r * 0.52f, cy - r * 0.56f);
            c.drawPath(land1, q);
            Path land2 = new Path();
            land2.moveTo(cx + r * 0.16f, cy - r * 0.22f);
            land2.cubicTo(cx + r * 0.58f, cy - r * 0.36f, cx + r * 0.78f, cy + r * 0.12f, cx + r * 0.42f, cy + r * 0.52f);
            land2.cubicTo(cx + r * 0.10f, cy + r * 0.44f, cx + r * 0.04f, cy + r * 0.04f, cx + r * 0.16f, cy - r * 0.22f);
            c.drawPath(land2, q);
            q.setShader(null);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(r * 0.03f);
            q.setColor(0x33BAE6FD);
            c.drawLine(cx - r, cy, cx + r, cy, q);
            c.drawOval(new RectF(cx - r * 0.46f, cy - r, cx + r * 0.46f, cy + r), q);
            // Specular gloss
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.36f, r * 0.55f, 0x88FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx - r * 0.34f, cy - r * 0.36f, r * 0.55f, q);
            q.setShader(null);
            c.restore();

            // Front half of golden orbital broadcast ring
            c.save();
            c.rotate(-24f, cx, cy);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeCap(Paint.Cap.ROUND);
            q.setStrokeWidth(r * 0.12f);
            q.setShader(new LinearGradient(cx - r * 1.35f, cy, cx + r * 1.35f, cy, new int[] {0xFFF59E0B, 0xFFFFFBEB, 0xFFD97706}, null, Shader.TileMode.CLAMP));
            c.drawArc(orbit, 0, 180, false, q);
            q.setShader(null);
            c.restore();
        }

        /** 4: 3D pebbled orange leather basketball with deep recessed channels. */
        private static void basketball(Canvas c, float w, float h, Paint q) {
            float cx = w * 0.50f, cy = h * 0.48f, r = Math.min(w, h) * 0.41f;
            studioShadow(c, cx, h * 0.90f, r * 0.85f, r * 0.14f, q);
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(cx - r * 0.32f, cy - r * 0.35f, r * 1.55f,
                    new int[] {0xFFFFCC80, 0xFFEA580C, 0xFFC2410C, 0xFF5A1D06}, new float[] {0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, q);
            q.setShader(null);
            c.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            c.clipPath(clip);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(r * 0.085f);
            q.setColor(0xDD271206);
            c.drawLine(cx - r, cy, cx + r, cy, q);
            c.drawLine(cx, cy - r, cx, cy + r, q);
            c.drawArc(new RectF(cx - r * 1.38f, cy - r * 0.85f, cx + r * 0.12f, cy + r * 0.85f), -56, 112, false, q);
            c.drawArc(new RectF(cx - r * 0.12f, cy - r * 0.85f, cx + r * 1.38f, cy + r * 0.85f), 124, 112, false, q);
            c.restore();
        }

        /** 5: 3D waving checkered Grand Prix racing flag on brushed chrome pole. */
        private static void racingFlag(Canvas c, float w, float h, Paint q) {
            studioShadow(c, w * 0.48f, h * 0.90f, w * 0.36f, h * 0.07f, q);
            // Brushed chrome pole
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeCap(Paint.Cap.ROUND);
            q.setStrokeWidth(w * 0.06f);
            q.setShader(new LinearGradient(w * 0.16f, 0, w * 0.24f, 0, new int[] {0xFF64748B, 0xFFF8FAFC, 0xFF475569}, null, Shader.TileMode.CLAMP));
            c.drawLine(w * 0.20f, h * 0.14f, w * 0.20f, h * 0.88f, q);
            q.setShader(null);
            q.setStyle(Paint.Style.FILL);
            q.setColor(0xFFFDE047);
            c.drawCircle(w * 0.20f, h * 0.12f, w * 0.048f, q);

            int cols = 5, rows = 4;
            float x0 = w * 0.23f, fw = w * 0.68f, fh = h * 0.44f;
            Path cell = new Path();
            for (int r = 0; r < rows; r++) {
                for (int k = 0; k < cols; k++) {
                    float u0 = k / (float) cols, u1 = (k + 1) / (float) cols;
                    float yWave0 = (float) Math.sin(u0 * Math.PI * 2.1) * h * 0.06f;
                    float yWave1 = (float) Math.sin(u1 * Math.PI * 2.1) * h * 0.06f;
                    float v0 = r / (float) rows, v1 = (r + 1) / (float) rows;
                    float px0 = x0 + u0 * fw, px1 = x0 + u1 * fw;
                    float py00 = h * 0.16f + v0 * fh + yWave0, py01 = h * 0.16f + v0 * fh + yWave1;
                    float py10 = h * 0.16f + v1 * fh + yWave0, py11 = h * 0.16f + v1 * fh + yWave1;
                    cell.reset();
                    cell.moveTo(px0, py00); cell.lineTo(px1, py01); cell.lineTo(px1, py11); cell.lineTo(px0, py10); cell.close();
                    boolean dark = (r + k) % 2 == 0;
                    int shade = (k % 2 == 1) ? (dark ? 0xFF0F172A : 0xFFE2E8F0) : (dark ? 0xFF27272A : 0xFFFFFFFF);
                    q.setColor(shade);
                    c.drawPath(cell, q);
                }
            }
        }

        /** 6: 3D goose-feather Badminton shuttlecock with ivory cork dome and teal collar. */
        private static void shuttlecock(Canvas c, float w, float h, Paint q) {
            studioShadow(c, w * 0.50f, h * 0.90f, w * 0.34f, h * 0.07f, q);
            c.save();
            c.rotate(-22f, w * 0.50f, h * 0.50f);
            // Layered translucent feathers
            for (int i = -2; i <= 2; i++) {
                Path f = new Path();
                float tipX = w * (0.50f + i * 0.13f), baseX = w * (0.50f + i * 0.055f);
                f.moveTo(baseX - w * 0.045f, h * 0.58f);
                f.lineTo(tipX - w * 0.06f, h * 0.14f);
                f.quadTo(tipX, h * 0.08f, tipX + w * 0.06f, h * 0.14f);
                f.lineTo(baseX + w * 0.045f, h * 0.58f);
                f.close();
                q.setStyle(Paint.Style.FILL);
                q.setShader(new LinearGradient(0, h * 0.10f, 0, h * 0.58f, 0xEEFFFFFF, 0xCCCBD5E1, Shader.TileMode.CLAMP));
                c.drawPath(f, q);
                q.setShader(null);
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeWidth(w * 0.014f);
                q.setColor(0x8864748B);
                c.drawPath(f, q);
            }
            // Teal collar band
            q.setStyle(Paint.Style.FILL);
            q.setColor(0xFF14B8A6);
            c.drawRoundRect(new RectF(w * 0.35f, h * 0.55f, w * 0.65f, h * 0.64f), w * 0.025f, w * 0.025f, q);
            // Ivory cork dome
            q.setShader(new RadialGradient(w * 0.44f, h * 0.70f, w * 0.22f,
                    new int[] {0xFFFFFFFF, 0xFFE2E8F0, 0xFF94A3B8}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawArc(new RectF(w * 0.36f, h * 0.58f, w * 0.64f, h * 0.86f), 0, 180, true, q);
            q.setShader(null);
            c.restore();
        }

        /** 7: Crossed curved ash Hockey stick & 3D beveled puck / turf ball. */
        private static void hockey(Canvas c, float w, float h, Paint q) {
            studioShadow(c, w * 0.50f, h * 0.90f, w * 0.40f, h * 0.08f, q);
            Path stick = new Path();
            stick.moveTo(w * 0.24f, h * 0.12f);
            stick.lineTo(w * 0.56f, h * 0.70f);
            stick.quadTo(w * 0.62f, h * 0.82f, w * 0.80f, h * 0.76f);
            stick.lineTo(w * 0.86f, h * 0.70f);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeCap(Paint.Cap.ROUND);
            q.setStrokeJoin(Paint.Join.ROUND);
            q.setStrokeWidth(w * 0.095f);
            q.setShader(new LinearGradient(w * 0.24f, h * 0.12f, w * 0.84f, h * 0.80f,
                    new int[] {0xFF1E293B, 0xFFD97706, 0xFFFDE68A}, null, Shader.TileMode.CLAMP));
            c.drawPath(stick, q);
            q.setShader(null);
            // 3D beveled turf ball
            float bx = w * 0.70f, by = h * 0.42f, br = w * 0.15f;
            q.setStyle(Paint.Style.FILL);
            q.setShader(new RadialGradient(bx - br * 0.3f, by - br * 0.35f, br * 1.5f,
                    new int[] {0xFFFFFFFF, 0xFFE2E8F0, 0xFF64748B}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, q);
            q.setShader(null);
        }

        /** 8: Brushed titanium 8-sided UFC/MMA Octagon badge with crimson & gold bevel shield. */
        private static void octagonUfc(Canvas c, float w, float h, Paint q) {
            float cx = w * 0.50f, cy = h * 0.49f, r = Math.min(w, h) * 0.42f;
            studioShadow(c, cx, h * 0.90f, r * 0.82f, r * 0.12f, q);
            Path oct = new Path();
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(22.5 + 45 * i);
                float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                if (i == 0) oct.moveTo(x, y); else oct.lineTo(x, y);
            }
            oct.close();
            q.setStyle(Paint.Style.FILL);
            q.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                    new int[] {0xFFE2E8F0, 0xFF475569, 0xFF0F172A}, null, Shader.TileMode.CLAMP));
            c.drawPath(oct, q);
            q.setShader(new RadialGradient(cx - r * 0.25f, cy - r * 0.25f, r * 0.95f,
                    new int[] {0xFFEF4444, 0xFF991B1B, 0xFF450A0A}, new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.64f, q);
            q.setShader(null);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(r * 0.08f);
            q.setColor(0xFFFBBF24);
            c.drawCircle(cx, cy, r * 0.64f, q);
        }

        /** 9: Blazing gold & saffron 3D heritage Kabaddi crest shield. */
        private static void kabaddiShield(Canvas c, float w, float h, Paint q) {
            float cx = w * 0.50f;
            studioShadow(c, cx, h * 0.90f, w * 0.34f, h * 0.08f, q);
            Path sh = new Path();
            sh.moveTo(w * 0.18f, h * 0.16f);
            sh.lineTo(w * 0.82f, h * 0.16f);
            sh.lineTo(w * 0.82f, h * 0.52f);
            sh.cubicTo(w * 0.82f, h * 0.72f, cx, h * 0.86f, cx, h * 0.88f);
            sh.cubicTo(cx, h * 0.86f, w * 0.18f, h * 0.72f, w * 0.18f, h * 0.52f);
            sh.close();
            q.setStyle(Paint.Style.FILL);
            q.setShader(new LinearGradient(w * 0.18f, h * 0.16f, w * 0.82f, h * 0.88f,
                    new int[] {0xFFFDE047, 0xFFEA580C, 0xFF7C2D12}, null, Shader.TileMode.CLAMP));
            c.drawPath(sh, q);
            q.setShader(null);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(w * 0.045f);
            q.setColor(0xFFFEF08A);
            c.drawPath(sh, q);
            // Inner blazing emblem
            q.setStyle(Paint.Style.FILL);
            q.setColor(0xFFFFFFFF);
            c.drawCircle(cx, h * 0.46f, w * 0.14f, q);
            q.setColor(0xFFD97706);
            c.drawCircle(cx, h * 0.46f, w * 0.08f, q);
        }
    }

    /** 3D shaded terracotta/brass diya with glowing mustard oil pool, cotton wick & swaying multi-layered flame. */
    static final class DiyaArt extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path flameOut = new Path(), flameIn = new Path(), bowl = new Path();
        private final long t0 = SystemClock.uptimeMillis();
        DiyaArt(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float t = (SystemClock.uptimeMillis() - t0) / 1000f;
            float sway = (float) Math.sin(t * 4.2f) * w * 0.04f;
            float flick = 1f + 0.06f * (float) Math.sin(t * 7.5f);
            c.save();
            c.translate(w * 0.06f, h * 0.06f);
            c.scale(0.88f, 0.88f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(w * 0.5f + sway * 0.5f, h * 0.34f, w * 0.56f * flick,
                    new int[] {0xAAFFD54F, 0x44FF8F00, 0x00FF6D00}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(w * 0.5f + sway * 0.5f, h * 0.34f, w * 0.56f * flick, p);
            p.setShader(null);
            // Charred cotton wick
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(1.5f, w * 0.045f));
            p.setColor(0xFF29180B);
            c.drawLine(w * 0.5f, h * 0.64f, w * 0.5f + sway * 0.25f, h * 0.52f, p);
            // Outer amber flame
            p.setStyle(Paint.Style.FILL);
            flameOut.reset();
            flameOut.moveTo(w * 0.5f + sway, h * 0.05f);
            flameOut.cubicTo(w * 0.80f + sway * 0.4f, h * 0.30f, w * 0.68f, h * 0.58f, w * 0.5f, h * 0.58f);
            flameOut.cubicTo(w * 0.32f, h * 0.58f, w * 0.20f + sway * 0.4f, h * 0.30f, w * 0.5f + sway, h * 0.05f);
            p.setShader(new LinearGradient(0, h * 0.05f, 0, h * 0.58f, 0xFFFFF59D, 0xFFFF6D00, Shader.TileMode.CLAMP));
            c.drawPath(flameOut, p);
            // Inner white-gold core
            flameIn.reset();
            flameIn.moveTo(w * 0.5f + sway * 0.6f, h * 0.24f);
            flameIn.cubicTo(w * 0.62f + sway * 0.2f, h * 0.40f, w * 0.58f, h * 0.55f, w * 0.5f, h * 0.55f);
            flameIn.cubicTo(w * 0.42f, h * 0.55f, w * 0.38f + sway * 0.2f, h * 0.40f, w * 0.5f + sway * 0.6f, h * 0.24f);
            p.setShader(null);
            p.setColor(0xFFFFFEF0);
            c.drawPath(flameIn, p);
            // Shaded clay/brass bowl + golden oil pool
            bowl.reset();
            bowl.moveTo(w * 0.06f, h * 0.65f);
            bowl.quadTo(w * 0.5f, h * 1.06f, w * 0.94f, h * 0.65f);
            bowl.close();
            p.setShader(new LinearGradient(w * 0.06f, h * 0.65f, w * 0.94f, h * 0.92f,
                    new int[] {0xFFF59E0B, 0xFFB45309, 0xFF451A03}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(bowl, p);
            p.setShader(new RadialGradient(w * 0.5f, h * 0.65f, w * 0.38f, 0xCCFDE047, 0x66B45309, Shader.TileMode.CLAMP));
            c.drawOval(new RectF(w * 0.14f, h * 0.61f, w * 0.86f, h * 0.70f), p);
            p.setShader(null);
            c.restore();
            if (live && ClaudeLife.visible && !ClaudeSet.showing() && isAttachedToWindow() && getVisibility() == VISIBLE) {
                postInvalidateDelayed(48L);
            }
        }
    }

    // ------------------------------------------------------------------------------------------ weather + festivals in one pill

    private FrameLayout festLayer;

    /** A sheet of glass behind a row of pills: the pills look raised off it. Added under everything else. */
    private void glassStage(int x, int y, int w, int h, float radDp) {
        View stage = new View(act);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x38FFFFFF, 0x10FFFFFF, 0x1CFFFFFF});
        g.setCornerRadius(radDp * d);
        g.setStroke(Math.max(1, Math.round(1.2f * d)), 0x55FFFFFF);
        stage.setBackground(g);
        root.addView(stage, 1, at(x, y, w, h));
    }

    /**
     * ONE glass pill for the four system meters, each a speedometer with a look of its own: RAM (teal), CPU (copper),
     * storage (violet) and internet speed (chrome). All real numbers. Click: close every app.
     */
    private int meterPx = 0;

    private void buildSystem(int x, int y, int w, int h) {
        boolean compact = h <= dp(92);
        int maxDial = Math.min(dp(60), Math.max(dp(40), h - dp(38)));
        meterPx = Math.min(maxDial, Math.max(dp(38), Math.round((w - dp(6)) / 4f - dp(2.5f))));   // tight zero-waste dials with full legibility
        float titleSp = compact ? 8.8f : 9.6f;
        float detSp = compact ? 8.8f : 9.4f;
        FrameLayout sp = pill(x, y, w, h, 0xFF4FC3F7, 0xFF1A237E);
        sp.setBackground(gradPillFlat(new int[] {0x26122646, 0x14081224, 0x22103050}, 0x8838BDF8));
        sp.setForeground(new Corners(18 * d, d));
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(3), dp(2), dp(3), dp(2));
        String[] pct = {"0", "20", "40", "60", "80", "100"};
        ram = new MeterGauge(act, d,
                new int[] {0xFFE0F7FA, 0xFF4DB6AC, 0xFFE0F2F1, 0xFF00796B, 0xFFE0F7FA}, new int[] {0xFF0B3B3A, 0xFF062524, 0xFF021412},
                new int[] {0xFF1DE9B6, 0xFFFFEB3B, 0xFFFF9800, 0xFFFF1744}, 0xFFFFFFFF, pct);
        ramFree = pxTv("-- free", detSp, 0xFFE1F5FE, false);
        row.addView(meterColumn(ram, "RAM", ramFree, titleSp, compact), new LinearLayout.LayoutParams(0, -1, 1f));
        cpuRing = new MeterGauge(act, d,
                new int[] {0xFFFFE0B2, 0xFFBF6B2E, 0xFFFFCC80, 0xFF8D4A1B, 0xFFFFE0B2}, new int[] {0xFF3A1A12, 0xFF1F0E0A, 0xFF0A0504},
                new int[] {0xFFFFD54F, 0xFFFF9800, 0xFFFF5722, 0xFFD50000}, 0xFFFFEB3B, pct);
        cpuLine = pxTv("-- busy", detSp, 0xFFE1F5FE, false);
        cpuApp = pxTv("", 8f, 0xFFE1F5FE, false);                                // (not shown: the refresh code still sets it)
        row.addView(meterColumn(cpuRing, "CPU", cpuLine, titleSp, compact), new LinearLayout.LayoutParams(0, -1, 1f));
        storBar = new MeterGauge(act, d,
                new int[] {0xFFEDE7F6, 0xFF9575CD, 0xFFD1C4E9, 0xFF512DA8, 0xFFEDE7F6}, new int[] {0xFF1A1040, 0xFF0E0828, 0xFF050213},
                new int[] {0xFF69F0AE, 0xFF40C4FF, 0xFF7C4DFF, 0xFFE040FB}, 0xFFFF80AB, pct);
        storFree = pxTv("-- free", detSp, 0xFFE1F5FE, false);
        storUsed = pxTv("", 8f, 0xFFE1F5FE, false);                              // (not shown)
        row.addView(meterColumn(storBar, "STORAGE", storFree, titleSp, compact), new LinearLayout.LayoutParams(0, -1, 1f));
        speed = new Gauge(act, d);                                              // the chrome car speedometer, on a log scale
        spDown = pxTv("↓ --", detSp, 0xFFE1F5FE, false);
        spUp = pxTv("↑ --", 8f, 0xFFE1F5FE, false);                              // (not shown)
        row.addView(meterColumn(speed, "SPEED", spDown, titleSp, compact), new LinearLayout.LayoutParams(0, -1, 1f));
        sp.addView(row, new FrameLayout.LayoutParams(-1, -1));
        focusable(sp, 1.07f, this::cleanRam);
    }

    /** One meter and its name and number under it, centred. */
    private LinearLayout meterColumn(View gauge, String name, TextView detail, float titleSp, boolean compact) {
        LinearLayout c = sysColumn();
        int sz = meterPx > 0 ? meterPx : dp(compact ? 48 : 62);
        c.addView(gauge, new LinearLayout.LayoutParams(sz, sz));
        TextView title = pxTv(name, titleSp, Color.WHITE, true);
        if (!compact) title.setPadding(0, dp(1), 0, 0);
        c.addView(title);
        c.addView(detail);
        return c;
    }

    private LinearLayout sysColumn() {
        LinearLayout c = new LinearLayout(act) {
            @Override public void addView(View child) { centre(child); super.addView(child); }
            @Override public void addView(View child, ViewGroup.LayoutParams lp) { centre(child); super.addView(child, lp); }
            private void centre(View v) { if (v instanceof TextView) ((TextView) v).setGravity(Gravity.CENTER_HORIZONTAL); }       // names and numbers sit centred under their ring
        };
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        return c;
    }

    private TextView wPxTv(String text, float dpSz, int color, boolean fontPad) {
        TextView t = pxTv(text, dpSz, color, true);
        t.setIncludeFontPadding(fontPad);
        t.setShadowLayer(2.2f * d, 0f, 0.9f * d, 0xF0000000);
        return t;
    }

    private void setWeatherCity() {
        if (wCity == null) return;
        String place = ClaudeWeather.currentPlace();
        String clean = (place == null || place.trim().isEmpty()) ? "WEATHER" : place.trim().toUpperCase(Locale.US);
        setTextIfChanged(wCity, clean);
        fitPxToWidth(wCity, wTodayAvailW, wCompact ? 9.8f : 10.6f, 7.2f, 1.04f);
    }

    private float measureWeatherTv(TextView t, float px) {
        fitClkPaint.set(t.getPaint());
        fitClkPaint.setLetterSpacing(t.getLetterSpacing());
        fitClkPaint.setTextSize(px);
        CharSequence cs = t.getText();
        return cs == null ? 0f : fitClkPaint.measureText(cs, 0, cs.length());
    }

    private void fitWeatherDays() {
        if (wYestLbl == null || wYestT == null || wTomLbl == null || wTomT == null || wDaysAvailW <= 0) return;
        boolean narrow = wDaysAvailW < dp(118);
        float baseL = narrow ? 7.4f : (wCompact ? 7.6f : 8.0f);
        float baseV = narrow ? 7.8f : (wCompact ? 8.0f : 8.4f);
        float step = 0f;
        for (; baseL - step >= 6.2f; step += 0.25f) {
            float dlPx = (baseL - step) * d;
            float dvPx = (baseV - step) * d;
            float total = measureWeatherTv(wYestLbl, dlPx) + measureWeatherTv(wYestT, dvPx)
                    + measureWeatherTv(wTomLbl, dlPx) + measureWeatherTv(wTomT, dvPx);
            if (total * 1.03f <= wDaysAvailW) break;
        }
        float lPx = Math.max(6.0f, baseL - step) * d;
        float vPx = Math.max(6.4f, baseV - step) * d;
        if (Math.abs(lPx - wYestLbl.getTextSize()) > 0.25f) wYestLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, lPx);
        if (Math.abs(lPx - wTomLbl.getTextSize()) > 0.25f) wTomLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, lPx);
        if (Math.abs(vPx - wYestT.getTextSize()) > 0.25f) wYestT.setTextSize(TypedValue.COMPLEX_UNIT_PX, vPx);
        if (Math.abs(vPx - wTomT.getTextSize()) > 0.25f) wTomT.setTextSize(TypedValue.COMPLEX_UNIT_PX, vPx);
    }

    private void buildWeather(int x, int y, int w, int h) {
        // weather: yesterday / today / tomorrow + luminous live sky; click opens full forecast
        boolean compact = h <= dp(92);
        wCompact = compact;
        FrameLayout wp = pill(x, y, w, h, 0xFFFFAB5E, 0xFFC0392B);
        wp.setClipToOutline(true);
        wp.setTag(0x7f0a0ffe, Boolean.TRUE);
        weatherPill = wp;
        int hr0 = java.time.LocalDateTime.now().getHour();
        skyColours(hr0 >= 6 && hr0 < 18);
        sky = new SkyArt(act, d);
        sky.set(2, hr0 >= 6 && hr0 < 18);
        sky.setTag(0x7f0a0ffe, Boolean.TRUE);
        animated.add(sky);
        FrameLayout.LayoutParams skyLp = new FrameLayout.LayoutParams(-1, -1);
        wp.addView(sky, skyLp);
        int rightReserve = Math.round(Math.min(w * 0.32f, h * 0.68f));
        int todayW = Math.max(dp(78), w - rightReserve - dp(1));
        wTodayAvailW = Math.max(dp(64), todayW - dp(8));
        LinearLayout today = new LinearLayout(act);
        today.setOrientation(LinearLayout.VERTICAL);
        today.setGravity(Gravity.CENTER_VERTICAL);
        today.setPadding(dp(7), dp(compact ? 3 : 4), dp(1), dp(compact ? 19 : 21));
        wCity = wPxTv("", compact ? 9.8f : 10.6f, 0xFFE0F2FE, true);
        setWeatherCity();
        today.addView(wCity);
        wToday = wPxTv("--°", compact ? 21f : 24f, Color.WHITE, false);
        today.addView(wToday);
        wDesc = wPxTv("", compact ? 9.6f : 10.2f, 0xFFF8FAFC, true);
        today.addView(wDesc);
        wp.addView(today, new FrameLayout.LayoutParams(todayW, -1));

        LinearLayout days = new LinearLayout(act);
        days.setOrientation(LinearLayout.HORIZONTAL);
        days.setGravity(Gravity.CENTER);
        int marginH = dp(3), padH = dp(2);
        wDaysAvailW = Math.max(dp(80), w - 2 * (marginH + padH));
        days.setPadding(padH, dp(1), padH, dp(1));
        wYestLbl = wPxTv("Yest ", compact ? 7.6f : 8.0f, 0xFFE2E8F0, true);
        days.addView(wYestLbl);
        wYestT = wPxTv("--°", compact ? 8.0f : 8.4f, Color.WHITE, true);
        days.addView(wYestT);
        wTomLbl = wPxTv(" · Tom ", compact ? 7.6f : 8.0f, 0xFFFDE68A, true);
        days.addView(wTomLbl);
        wTomT = wPxTv("--°", compact ? 8.0f : 8.4f, Color.WHITE, true);
        days.addView(wTomT);
        fitWeatherDays();
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        dlp.leftMargin = marginH;
        dlp.rightMargin = marginH;
        dlp.bottomMargin = dp(compact ? 3 : 4);
        wp.addView(days, dlp);
        focusable(wp, 1.07f, this::openWeather);
    }

    /** Festivals: crystal-transparent ruby-gold frosted glass harmonizing with the top bar. */
    private void buildFestivals(int x, int y, int w, int h) {
        boolean compact = h <= dp(92);
        festLayer = pill(x, y, w, h, 0xFFE8590C, 0xFF5F2EA8);
        festLayer.setBackground(gradPillFlat(new int[] {0x344A0B20, 0x24741826, 0x2E8A4209}, 0x77FBBF24));
        festLayer.setForeground(new Corners(18 * d, d));
        festLayer.addView(new Glitter(act, d), new FrameLayout.LayoutParams(-1, -1));
        int diyaSz = dp(compact ? 19 : 23);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(diyaSz, diyaSz, Gravity.TOP | Gravity.END);       // a diya (lamp) with its flame
        dl.topMargin = dp(compact ? 2 : 3);
        dl.rightMargin = dp(6);
        festLayer.addView(new DiyaArt(act), dl);
        LinearLayout fc = new LinearLayout(act);
        fc.setOrientation(LinearLayout.VERTICAL);
        fc.setPadding(dp(compact ? 6 : 7), dp(compact ? 3 : 4), dp(compact ? 6 : 7), dp(compact ? 3 : 4));
        TextView head = pxTv("त्योहार", compact ? 9.5f : 10.2f, 0xFFFDE68A, true);
        head.setIncludeFontPadding(true);
        head.setLetterSpacing(0.1f);
        head.setPadding(dp(3), 0, dp(compact ? 24 : 28), dp(1));
        fc.addView(head);
        int[][] rowCols = {{0x489D174D, 0x36500724}, {0x480369A1, 0x36082F49}, {0x48047857, 0x36052E16}};
        int[] rowRims = {0x55FB7185, 0x5538BDF8, 0x5534D399};
        int[][] badge = {{0xFFFF9F1C, 0xFFEA580C}, {0xFF22D3EE, 0xFF0284C7}, {0xFFA855F7, 0xFF6D28D9}};
        int[] badgeRims = {0x88FDBA74, 0x887DD3FC, 0x88D8B4FE};
        for (int i = 0; i < 3; i++) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable rowBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, rowCols[i % rowCols.length]);
            rowBg.setCornerRadius(7 * d);
            rowBg.setStroke(Math.max(1, Math.round(1f * d)), rowRims[i % rowRims.length]);
            row.setBackground(rowBg);
            row.setPadding(dp(3), dp(1), dp(compact ? 5 : 6), dp(1));
            festDay[i] = pxTv("--", compact ? 8.2f : 8.8f, Color.WHITE, true);
            festDay[i].setGravity(Gravity.CENTER);
            festDay[i].setBackground(glossy(5 * d, badge[i][0], badge[i][1], badgeRims[i % badgeRims.length]));
            festDay[i].setElevation(3 * d);
            row.addView(festDay[i], new LinearLayout.LayoutParams(dp(compact ? 17 : 18), dp(compact ? 16 : 17)));
            festName[i] = pxTv("", compact ? 8.8f : 9.4f, Color.WHITE, true);
            festName[i].setIncludeFontPadding(true);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = dp(compact ? 5 : 6);
            nl.rightMargin = dp(3);
            row.addView(festName[i], nl);
            festWhen[i] = pxTv("", compact ? 8.0f : 8.6f, 0xFFFDE68A, true);
            row.addView(festWhen[i]);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, 0, 1f);
            rlp.topMargin = dp(compact ? 1.5f : 2f);
            fc.addView(row, rlp);
        }
        festLayer.addView(fc, new FrameLayout.LayoutParams(-1, -1));
        focusable(festLayer, 1.07f, this::openFestivals);
    }

    /** Static glitter: a few four-point stars and dots, drawn once. */
    static final class Glitter extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path star = new Path();
        private final float d;
        Glitter(Context c, float d) { super(c); this.d = d; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < 16; i++) {
                float x = r.nextFloat() * w, y = r.nextFloat() * h, s = (1.5f + r.nextFloat() * 3.5f) * d;
                int a = 60 + r.nextInt(120);
                p.setColor(Color.argb(a, 255, i % 3 == 0 ? 236 : 255, i % 3 == 0 ? 160 : 255));
                if (i % 2 == 0) {
                    c.drawCircle(x, y, s * 0.35f, p);
                } else {
                    star.reset();
                    star.moveTo(x, y - s); star.quadTo(x, y, x + s, y); star.quadTo(x, y, x, y + s); star.quadTo(x, y, x - s, y); star.quadTo(x, y, x, y - s);
                    c.drawPath(star, p);
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------ focus chip, pedestal, arrows, dots



    // ------------------------------------------------------------------------------------------ Continue Watching / Close All


    // ------------------------------------------------------------------------------------------ focus chip, pedestal, arrows, dots

    private void buildFocusDecor() {
        int cy = Math.round(sh * ROW_Y);
        int half = Math.round(CARD_H_DP * 1.14f / 2f * d);
        // soft light under the middle card (no chip, no slabs)
        View pool = new View(act);
        GradientDrawable pg = new GradientDrawable();
        pg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        pg.setColors(new int[] {0x66FF5C8A, 0x22FF5C8A, 0x00000000});
        pg.setGradientRadius(dp(160));
        pool.setBackground(pg);
        root.addView(pool, 1, at((sw - dp(340)) / 2, cy + half - dp(36), dp(340), dp(72)));
        // edge arrows
        for (int side = 0; side < 2; side++) {
            TextView ar = tv(side == 0 ? "‹" : "›", 30, Color.WHITE, true);
            ar.setGravity(Gravity.CENTER);
            ar.setPadding(0, 0, 0, dp(4));
            ar.setBackground(oval(0xAAFF6F91, 0xAA8E1E62, 0xCCFFFFFF, d));
            ar.setElevation(40 * d);
            int s = dp(44);
            root.addView(ar, at(side == 0 ? dp(14) : sw - s - dp(14), cy - s / 2, s, s));
        }
        dots = new Dots(act, d);
        root.addView(dots, at(0, cy + half + dp(30), sw, dp(14)));
    }

    /** The selected app's place in the row: the dots under the cards follow it. */
    void setPosition(int pos, int count) {
        if (dots != null) dots.set(pos, count);
    }

    // ------------------------------------------------------------------------------------------ music widget

    private void buildMusic() {
        FrameLayout m = new FrameLayout(act);
        m.setClipChildren(false);
        // a 3D glass pill of its own colour (emerald), like the pills at the top, with the cover lifted out of it
        m.setBackground(null);                                                // no box behind the widget (user's choice)
        musicGlow = m;
        int mw = dp(284), mh = dp(88);           // TABLET: a little narrower, so the glass plate ends before the wheel's centre name
        root.addView(m, at(musicX, sh - mh - dp(22), mw, mh));
        // TABLET: the whole widget a bit bigger, growing up and to the right from its bottom-left corner
        m.setPivotX(0);
        m.setPivotY(mh);
        float k = phoneK();                                                   // PHONE: smaller so it stays under the app cards
        m.setScaleX(1.1f * k);      // TABLET: big enough for fingers, but ends before the wheel's centre name
        m.setScaleY(1.1f * k);
        m.setTranslationY(dp(20));  // lower, right down at the bottom edge (bottom sits ~dp(2) above it)
        disc = new Disc(act, d);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(dp(70), dp(70), Gravity.CENTER_VERTICAL);
        dl.leftMargin = dp(6);
        dl.bottomMargin = dp(4);
        m.addView(disc, dl);
        disc.setElevation(10 * d);
        animated.add(disc);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(86), dp(8), dp(8), 0);
        songTitle = tv("Music", 13, Color.WHITE, true);
        col.addView(songTitle);
        songSub = tv("Nothing playing", 8.5f, 0xFFD1FAE5, false);
        songSub.setPadding(0, dp(3), 0, 0);
        col.addView(songSub);
        wave = new Wave(act, d);
        animated.add(wave);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, dp(10));
        wl.topMargin = dp(5);
        col.addView(wave, wl);
        LinearLayout ctl = new LinearLayout(act);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setClipChildren(false);
        TextView prev = button("⏮", KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0xFFFF9EB5, 0xFFC2185B);
        playBtn = button("▶", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0xFFFFE082, 0xFFF57C00);
        TextView next = button("⏭", KeyEvent.KEYCODE_MEDIA_NEXT, 0xFFD7A6FF, 0xFF7B1FA2);
        ctl.addView(prev);
        ctl.addView(playBtn);
        ctl.addView(next);
        bottom.add(prev);
        bottom.add(playBtn);
        bottom.add(next);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = dp(5);
        col.addView(ctl, cl);
        col.setClipChildren(false);
        m.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    private TextView button(String glyph, final int key, int top, int bottom) {
        TextView b = tv(glyph, 13, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[] {android.R.attr.state_focused}, oval(lighten(top, 0.3f), top, 0xFFFFFFFF, d));
        st.addState(new int[] {}, oval(top, bottom, 0x99FFFFFF, d));
        b.setBackground(st);
        b.setElevation(6 * d);
        int s = dp(30);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.rightMargin = dp(10);
        b.setLayoutParams(lp);
        focusable(b, 1.25f, () -> mediaKey(key));
        return b;
    }

    private void mediaKey(int key) {
        // Control an external app (Spotify, etc.) through its own session.
        try {
            if (controller != null && !act.getPackageName().equals(controller.getPackageName())) {
                MediaController.TransportControls t = controller.getTransportControls();
                if (key == KeyEvent.KEYCODE_MEDIA_NEXT) { t.skipToNext(); return; }
                if (key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) { t.skipToPrevious(); return; }
                PlaybackState s = controller.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) t.pause(); else t.play();
                return;
            }
        } catch (Throwable ignored) {
        }
        // Our own radio / music: drive ClaudeMode directly so play-after-pause, next and previous all work.
        try {
            if (key == KeyEvent.KEYCODE_MEDIA_NEXT) { ClaudeMode.svcStep(act, 1); ui.postDelayed(this::showMedia, 400); return; }
            if (key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) { ClaudeMode.svcStep(act, -1); ui.postDelayed(this::showMedia, 400); return; }
            ClaudeMode.svcToggle(act); ui.postDelayed(this::showMedia, 400); return;
        } catch (Throwable ignored) {
        }
        AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);    // last resort: send the key
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        ui.postDelayed(this::showMedia, 600);
    }

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { showMedia(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { showMedia(); }
    };

    private void startMedia() {
        try {
            MediaSessionManager msm = (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(act, "com.jio.jioplay.jiotvplustwo.NoMediaListener");
            MediaSessionManager.OnActiveSessionsChangedListener l = this::pick;
            msm.addOnActiveSessionsChangedListener(l, cn, ui);
            pick(msm.getActiveSessions(cn));
        } catch (SecurityException e) {
            sessionAccess = false;
            showMedia();
        } catch (Throwable ignored) {
        }
    }

    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) for (MediaController c : list) {
            PlaybackState s = c.getPlaybackState();
            if (best == null || (s != null && s.getState() == PlaybackState.STATE_PLAYING)) best = c;
        }
        if (controller != null) try { controller.unregisterCallback(cb); } catch (Throwable ignored) {}
        controller = best;
        if (controller != null) controller.registerCallback(cb, ui);
        showMedia();
    }

    /** Without session access the widget still knows whether something is playing: AudioManager says so. */
    private void pollAudio() {
        if (live) {
            if (controller == null) showMedia();
            status();
        }
        ui.removeCallbacks(pollAudioR);
        if (!visible) { parkAudio = true; return; }
        long idle = SystemClock.uptimeMillis() - ClaudeLife.lastInput;
        ui.postDelayed(pollAudioR, idle > 10000 ? 6000 : 3000);
    }

    private void showMedia() {
        if (dead || songTitle == null || songSub == null || playBtn == null || disc == null || wave == null) return;
        if (controller == null) {
            boolean active = false;
            try { active = ((AudioManager) act.getSystemService(Context.AUDIO_SERVICE)).isMusicActive(); } catch (Throwable ignored) {}
            songTitle.setText(active ? "Playing in background" : "Music");
            songSub.setText(active ? "♪ Control it from here"
                    : sessionAccess ? "Nothing playing · press ▶ to resume" : "Allow notification access for titles");
            playBtn.setText(active ? "⏸" : "▶");
            disc.set(null, active);
            wave.playing = active;
            return;
        }
        MediaMetadata m = controller.getMetadata();
        PlaybackState s = controller.getPlaybackState();
        boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
        String title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        String app = appName(controller.getPackageName());
        songTitle.setText(title == null ? app : title);
        songSub.setText((artist == null ? app : artist) + (playing ? "  ·  Background Playing" : "  ·  Paused"));
        playBtn.setText(playing ? "⏸" : "▶");
        Bitmap art = m == null ? null : m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        disc.set(art, playing);
        wave.playing = playing;
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = act.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Throwable t) {
            return pkg;
        }
    }

    // ------------------------------------------------------------------------------------------ corner buttons

    private void buildCornerButtons() {
        final int[] kinds = {Orb.INPUT, Orb.WIFI, Orb.BLUETOOTH, Orb.SOUND, Orb.SETTINGS};          // Live TV is a card in the app row
        int s = dp(50), gap = dp(14);
        int x = sw - dp(22) - kinds.length * s - (kinds.length - 1) * gap;
        int y = sh - s - dp(6);
        for (int k : kinds) {
            Orb o = new Orb(act, d, k);
            o.setElevation(10 * d);
            root.addView(o, at(x, y, s, s));
            focusable(o, 1.2f, () -> corner(k));
            bottom.add(o);
            orbs.add(o);
            animated.add(o);
            x += s + gap;
        }
    }

    private void corner(int kind) {
        switch (kind) {
            case Orb.INPUT: clickHidden(0, Settings.ACTION_SETTINGS); break;
            case Orb.WIFI: clickHidden(0, Settings.ACTION_WIFI_SETTINGS); break;
            case Orb.LIVETV: openLiveTv(); break;
            case Orb.BLUETOOTH: openBluetooth(); break;
            case Orb.SOUND: toggleMute(); break;
            default: clickHidden(0, Settings.ACTION_SETTINGS);
        }
    }

    /** The TV's own live channels (TCL Live TV, internet channels, no subscription). */
    private void openLiveTv() {
        try {
            act.startActivity(new Intent(Intent.ACTION_MAIN).setClassName("com.tcl.tv", "com.tcl.tv.TVActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            try { act.startActivity(new Intent("android.intent.action.VIEW", android.net.Uri.parse("content://android.media.tv/channel")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) {}
        }
    }

    /** This TV's own Bluetooth page ("Remotes & accessories"), then the stock one. */
    private void openBluetooth() {
        try {
            act.startActivity(new Intent("com.android.tv.settings.ACCESSORIES_CONNECTED_DEVICES").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Throwable ignored) {
        }
        try {
            act.startActivity(new Intent().setClassName("com.android.tv.settings", "com.tcl.android.tv.settings.accessories.AccessoriesActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Throwable ignored) {
        }
        open(Settings.ACTION_BLUETOOTH_SETTINGS);
    }

    /** Mute / unmute the TV, showing the system volume bar. */
    private void toggleMute() {
        try {
            AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
        } catch (Throwable ignored) {
        }
        ui.postDelayed(this::status, 250);
    }

    /** Corner icons: white when on, red when off (Wi-Fi off or not connected, Bluetooth off, sound muted). */
    private void status() {
        boolean wifi = true, bt = true, muted = false;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            wifi = ni != null && ni.isConnected();
        } catch (Throwable ignored) {
        }
        try {
            bt = Settings.Global.getInt(act.getContentResolver(), Settings.Global.BLUETOOTH_ON, 1) != 0;   // no permission needed
        } catch (Throwable ignored) {
        }
        try {
            AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
            muted = am.isStreamMute(AudioManager.STREAM_MUSIC) || am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
        } catch (Throwable ignored) {
        }
        for (Orb o : orbs) {
            boolean off = o.kind == Orb.WIFI ? !wifi : o.kind == Orb.BLUETOOTH ? !bt : o.kind == Orb.SOUND && muted;
            if (o.off != off) { o.off = off; o.invalidate(); }
        }
    }

    private void clickHidden(int id, String fallback) {
        View v = act.findViewById(id);
        if (v == null || !v.performClick()) open(fallback);
    }

    private void open(String action) {
        try {
            act.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            try { act.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) {}
        }
    }

    // ------------------------------------------------------------------------------------------ RAM / storage

    private volatile boolean sysBusy;

    private void refreshSystem() {
        ui.removeCallbacks(refreshTick);
        if (!dead && !visible) {
            parkRefresh = true;
            return;
        }
        if (dead) return;
        if (!sysBusy) {
            sysBusy = true;
            new Thread(() -> {
                try {
                    final ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
                    final ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                    if (am != null) am.getMemoryInfo(mi);
                    int cpuVal = cpuNow();
                    final boolean sysWide = cpuVal >= 0;
                    if (!sysWide) cpuVal = appCpuPct();
                    final int cpuFinal = cpuVal;
                    int appMbVal = 0;
                    try {
                        if (am != null) {
                            appMbVal = am.getProcessMemoryInfo(new int[] {android.os.Process.myPid()})[0].getTotalPss() / 1024;
                        }
                    } catch (Throwable ignored) {
                    }
                    final int appMbFinal = appMbVal;
                    StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
                    final long total = fs.getTotalBytes(), free = fs.getAvailableBytes();
                    if (!dead) {
                        ui.post(() -> {
                            if (dead) return;
                            try {
                                if (mi.totalMem > 0) {
                                    if (ram != null) ram.set(1f - mi.availMem / (float) mi.totalMem);
                                    if (ramFree != null) ramFree.setText(String.format(Locale.US, "%.1f GB free", mi.availMem / 1e9));
                                }
                                if (cpuRing != null) cpuRing.set(Math.max(0, cpuFinal) / 100f);
                                if (cpuLine != null) cpuLine.setText(cpuFinal >= 0 ? cpuFinal + (sysWide ? "% busy" : "% by app") : "measuring...");
                                if (cpuApp != null) cpuApp.setText("App " + appMbFinal + " MB");
                                if (total > 0) {
                                    float used = (total - free) / (float) total;
                                    if (storFree != null) storFree.setText(String.format(Locale.US, "%.1f GB free", free / 1e9));
                                    if (storUsed != null) storUsed.setText(String.format(Locale.US, "%.1f/%.0f GB used · %d%%", (total - free) / 1e9, total / 1e9, Math.round(used * 100)));
                                    if (storBar != null) storBar.set(used);
                                }
                            } catch (Throwable ignored) {
                            }
                        });
                    }
                } catch (Throwable ignored) {
                } finally {
                    sysBusy = false;
                }
            }, "ClaudePills-sys").start();
        }
        if (!dead) {
            long idle = SystemClock.uptimeMillis() - ClaudeLife.lastInput;
            ui.postDelayed(refreshTick, idle > 10000 ? 30_000 : 15_000);
        }
    }

    private final Runnable refreshTick = this::refreshSystem;

    /**
     * Back on Home: apps left in the background are stopped, so they stop eating RAM. Nothing is stopped while music
     * or radio is playing, and Android never stops an app that plays through a foreground service anyway.
     */
    private void trimBackground() {
        if (!live) return;
        new Thread(() -> {
            try {
                AudioManager au = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
                if (au.isMusicActive()) return;
                java.util.Set<String> keepVpn = ClaudeStats.protectedNetPackages(act);
                ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
                for (android.content.pm.ApplicationInfo ai : act.getPackageManager().getInstalledApplications(0)) {
                    if ((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                            || ai.packageName.equals(act.getPackageName())
                            || keepVpn.contains(ai.packageName)) continue;
                    try { am.killBackgroundProcesses(ai.packageName); } catch (Throwable ignored) {}
                }
                ui.post(this::refreshSystem);
            } catch (Throwable ignored) {
            }
        }, "ClaudePills-trim").start();
    }

    /** RAM clean: stops the background processes of every app, then shows how much memory came back. */
    private void cleanRam() {
        final ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        if (ram != null) ram.sweep();
        if (ramFree != null) ramFree.setText("Cleaning…");
        new Thread(() -> { try {
            ActivityManager.MemoryInfo a = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(a);
            long before = a.availMem;
            PackageManager pm = act.getPackageManager();
            java.util.Set<String> keepVpn = ClaudeStats.protectedNetPackages(act);
            List<String> pkgs = new ArrayList<>();
            for (String cat : new String[] {Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER}) {
                for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                    String p = r.activityInfo.packageName;
                    if (!p.equals(act.getPackageName()) && !keepVpn.contains(p) && !pkgs.contains(p)) pkgs.add(p);
                }
            }
            int stopped = 0;
            for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai.packageName.equals(act.getPackageName()) || keepVpn.contains(ai.packageName) || pkgs.contains(ai.packageName)) continue;
                if ((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) pkgs.add(ai.packageName);
            }
            for (String p : pkgs) try { am.killBackgroundProcesses(p); stopped++; } catch (Throwable ignored) {}
            Runtime.getRuntime().gc();
            SystemClock.sleep(900);
            am.getMemoryInfo(a);
            final long freed = Math.max(0, a.availMem - before);
            final int n = stopped;
            ui.post(() -> {
                if (dead) return;
                refreshSystem();
                Toast.makeText(act, String.format(Locale.US, "RAM cleaned · %d MB freed · %d apps stopped", freed / 1_000_000, n), Toast.LENGTH_LONG).show();
            });
        } catch (Throwable t) { ui.post(() -> { if (!dead) refreshSystem(); }); } }, "ClaudePills-ram").start();
    }

    /** Storage: clears this launcher's own cache, then opens Android's storage page (with its "free up space"). */
    private void openStorage() {
        long freed = wipe(act.getCacheDir());
        if (freed > 0) Toast.makeText(act, String.format(Locale.US, "Cache cleaned · %d MB", freed / 1_000_000), Toast.LENGTH_SHORT).show();
        refreshSystem();
        try {
            act.startActivity(new Intent("android.os.storage.action.MANAGE_STORAGE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
        }
    }

    private static long wipe(File f) {
        long n = 0;
        File[] list = f == null ? null : f.listFiles();
        if (list != null) for (File c : list) {
            if (c.isDirectory()) n += wipe(c);
            n += c.length();
            //noinspection ResultOfMethodCallIgnored
            c.delete();
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------ weather + festivals

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    private void onWeatherLocationUpdate() {
        if (dead) return;
        setWeatherCity();
        if (ClaudeWeather.hasLocation()) {
            String lk = ClaudeWeather.latStr() + "," + ClaudeWeather.lonStr();
            if (!lk.equals(weatherLocKey) || weather == null) {
                fetchWeather();
            }
        }
    }

    private void fetchWeather() {
        if (dead) return;
        ClaudeWeather.ensureLoaded(act, weatherLocCb);
        if (!ClaudeWeather.hasLocation()) {
            ui.removeCallbacks(weatherR);
            if (!visible) parkWeather = true; else ui.postDelayed(weatherR, 8_000L);
            return;
        }
        final String lat = ClaudeWeather.latStr();
        final String lon = ClaudeWeather.lonStr();
        weatherLocKey = lat + "," + lon;
        new Thread(() -> {
            try {
                JSONObject w = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max,uv_index_max"
                        + "&timezone=auto&past_days=1&forecast_days=7"));
                JSONObject cur = w.getJSONObject("current");
                final int code = cur.getInt("weather_code");
                final boolean day = cur.optInt("is_day", 1) == 1;
                final String now = Math.round(cur.getDouble("temperature_2m")) + "°C";
                JSONObject dl = w.getJSONObject("daily");
                JSONArray wc = dl.getJSONArray("weather_code"), mx = dl.getJSONArray("temperature_2m_max"), mn = dl.getJSONArray("temperature_2m_min");
                final String y = emoji(wc.optInt(0), true) + Math.round(mx.getDouble(0)) + "°/" + Math.round(mn.getDouble(0)) + "°";
                final String t = emoji(wc.optInt(2), true) + Math.round(mx.getDouble(2)) + "°/" + Math.round(mn.getDouble(2)) + "°";
                ui.post(() -> {
                    if (dead) return;
                    weather = w;
                    setWeatherCity();
                    if (wToday != null) setTextIfChanged(wToday, now);
                    if (wDesc != null) {
                        setTextIfChanged(wDesc, describe(code));
                        fitPxToWidth(wDesc, wTodayAvailW, wCompact ? 9.6f : 10.2f, 7.2f, 1.04f);
                    }
                    if (wYestT != null) setTextIfChanged(wYestT, y);
                    if (wTomT != null) setTextIfChanged(wTomT, t);
                    fitWeatherDays();
                    if (sky != null) sky.set(code, day);
                    skyColours(day);
                });
            } catch (Throwable ignored) {
            }
            ui.post(() -> {
                ui.removeCallbacks(weatherR);
                if (dead) return;
                long nextDelay = weather == null ? 8_000L : 30 * 60_000L;
                if (!visible) parkWeather = true; else ui.postDelayed(weatherR, nextDelay);
            });
        }, "ClaudePills-weather").start();
    }

    private void fetchFestivals() {
        new Thread(() -> {
            try {
                String ics = get("https://calendar.google.com/calendar/ical/en.indian%23holiday%40group.v.calendar.google.com/public/basic.ics");
                LocalDate today = LocalDate.now();
                List<Object[]> evs = new ArrayList<>();
                for (String ev : ics.split("BEGIN:VEVENT")) {
                    int a = ev.indexOf("DTSTART"), s = ev.indexOf("SUMMARY:");
                    if (a < 0 || s < 0) continue;
                    int aEnd = ev.indexOf('\n', a);
                    String ds = aEnd > a ? ev.substring(a, aEnd) : ev.substring(a);
                    String digits = ds.substring(ds.lastIndexOf(':') + 1).trim();
                    if (digits.length() < 8) continue;
                    LocalDate day = LocalDate.of(Integer.parseInt(digits.substring(0, 4)), Integer.parseInt(digits.substring(4, 6)), Integer.parseInt(digits.substring(6, 8)));
                    if (day.isBefore(today)) continue;
                    int sEnd = ev.indexOf('\n', s);
                    String name = (sEnd > s ? ev.substring(s + 8, sEnd) : ev.substring(s + 8)).trim();
                    int slash = name.indexOf('/');
                    if (slash > 0) name = name.substring(0, slash).trim();
                    evs.add(new Object[] {day, name});
                }
                evs.sort((p, q) -> ((LocalDate) p[0]).compareTo((LocalDate) q[0]));
                final List<String[]> rows = new ArrayList<>();
                for (int i = 0; i < 12 && i < evs.size(); i++) {
                    LocalDate dd = (LocalDate) evs.get(i)[0];
                    long days = ChronoUnit.DAYS.between(today, dd);
                    String when = days == 0 ? "Today" : days == 1 ? "Tmrw" : days + "d";
                    rows.add(new String[] {String.valueOf(dd.getDayOfMonth()), sign((String) evs.get(i)[1]) + " " + evs.get(i)[1], when,
                            dd.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()).toUpperCase(Locale.getDefault()),
                            dd.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault())});
                }
                ui.post(() -> {
                    if (dead) return;
                    festAll.clear();
                    festAll.addAll(rows);
                    for (int i = 0; i < 3; i++) if (i < rows.size()) {
                        if (festDay[i] != null) festDay[i].setText(rows.get(i)[0]);
                        if (festName[i] != null) festName[i].setText(rows.get(i)[1]);
                        if (festWhen[i] != null) festWhen[i].setText(rows.get(i)[2]);
                    }
                });
            } catch (Throwable ignored) {
            }
            ui.post(() -> {
                ui.removeCallbacks(festR);
                if (dead) return;
                long nextDelay = festAll.isEmpty() ? 10_000L : 6 * 3600_000L;
                if (!visible) parkFest = true; else ui.postDelayed(festR, nextDelay);
            });
        }, "ClaudePills-festival").start();
    }

    /** A sign for a festival, by its name. */
    static String sign(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        String[][] m = {{"diwali", "🪔"}, {"deepavali", "🪔"}, {"naraka", "🪔"}, {"govardhan", "⛰️"}, {"bhai", "🤝"}, {"chhath", "🌅"},
                {"holi", "🎨"}, {"christmas", "🎄"}, {"eid", "🌙"}, {"ramzan", "🌙"}, {"muharram", "🌙"}, {"navratri", "🔱"},
                {"durga", "🔱"}, {"dussehra", "🏹"}, {"vijaya", "🏹"}, {"ganesh", "🐘"}, {"raksha", "🎀"}, {"janmashtami", "🦚"},
                {"new year", "🎆"}, {"guru", "🙏"}, {"independence", "🇮🇳"}, {"republic", "🇮🇳"}, {"gandhi", "🇮🇳"}, {"lohri", "🔥"},
                {"pongal", "🌾"}, {"sankranti", "🪁"}, {"shivaratri", "🔱"}, {"ram navami", "🏹"}, {"mahavir", "🙏"}, {"buddha", "☸️"},
                {"good friday", "✝️"}, {"easter", "🐣"}, {"onam", "🌼"}, {"baisakhi", "🌾"}, {"vaisakhi", "🌾"}, {"karva", "🌕"}};
        for (String[] e : m) if (s.contains(e[0])) return e[1];
        return "✨";
    }

    static String emoji(int c, boolean day) {
        if (c == 0) return day ? "☀️" : "🌙";
        if (c <= 2) return day ? "⛅" : "☁️";
        if (c == 3) return "☁️";
        if (c == 45 || c == 48) return "🌫️";
        if (c >= 51 && c <= 67) return "🌧️";
        if (c >= 71 && c <= 77) return "❄️";
        if (c >= 80 && c <= 82) return "🌧️";
        return "⛈️";
    }

    static String describe(int c) {
        if (c == 0) return "Clear sky";
        if (c == 1) return "Mostly clear";
        if (c == 2) return "Partly cloudy";
        if (c == 3) return "Overcast";
        if (c == 45 || c == 48) return "Fog";
        if (c >= 51 && c <= 57) return "Drizzle";
        if (c >= 61 && c <= 67) return "Rain";
        if (c >= 71 && c <= 77) return "Snow";
        if (c >= 80 && c <= 82) return "Showers";
        return "Thunderstorm";
    }

    // ------------------------------------------------------------------------------------------ full-screen pages

    private FrameLayout page(String title) {
        closeOverlay();
        if (sky != null) sky.setVisibility(View.INVISIBLE);
        overlay = new FrameLayout(act);
        overlay.setBackgroundColor(0xEC2A0622);
        overlay.setElevation(80 * d);
        overlay.setClickable(true);
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeOverlay(); }
        });
        overlay.setAlpha(0f);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.animate().alpha(1f).setDuration(220).start();
        FrameLayout panel = new FrameLayout(act);
        panel.setBackground(glassBox(28 * d, 0xF08E2A7E, 0xF0561052, 0xF8300A30, 0xAAFFFFFF, 1.6f));
        panel.setElevation(20 * d);
        panel.setClickable(true);
        overlay.addView(panel, at(dp(40), dp(30), sw - dp(80), sh - dp(60)));
        panel.setScaleX(0.92f);
        panel.setScaleY(0.92f);
        panel.animate().scaleX(1f).scaleY(1f).setInterpolator(new DecelerateInterpolator(2f)).setDuration(260).start();
        TextView t = tv(title, 22, Color.WHITE, true);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2);
        tl.leftMargin = dp(32);
        tl.topMargin = dp(22);
        panel.addView(t, tl);
        TextView closeBtn = tv("\u2715  Close", 13, Color.WHITE, true);
        closeBtn.setPadding(dp(16), dp(7), dp(16), dp(7));
        closeBtn.setBackground(glassBox(999f, 0xD8EF4444, 0xC8B91C1C, 0xC87F1D1D, 0xDDFFFFFF, 1.4f));
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setContentDescription("Close");
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeOverlay(); }
        });
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        hl.rightMargin = dp(28);
        hl.topMargin = dp(20);
        panel.addView(closeBtn, hl);
        return panel;
    }

    void closeOverlay() {
        if (overlay == null) return;
        final View o = overlay;
        overlay = null;
        o.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            root.removeView(o);
            if (sky != null) sky.setVisibility(View.VISIBLE);
        }).start();
    }

    boolean overlayOpen() { return overlay != null; }

    /** Full-screen weather: now, the next 12 hours and 7 days. */
    private void openWeather() {
        FrameLayout p = page("Weather · " + ClaudeWeather.currentPlace());
        if (weather == null) {
            TextView w = tv("Loading weather…", 16, Color.WHITE, false);
            p.addView(w, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            fetchWeather();
            return;
        }
        try {
            JSONObject cur = weather.getJSONObject("current");
            int code = cur.getInt("weather_code");
            boolean day = cur.optInt("is_day", 1) == 1;
            boolean compactH = sh < dp(460);
            int contentW = sw - dp(80) - dp(64);
            android.widget.ScrollView sv = new android.widget.ScrollView(act);
            sv.setVerticalScrollBarEnabled(false);
            sv.setClipChildren(false);
            sv.setClipToPadding(false);

            LinearLayout body = new LinearLayout(act);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(0, 0, 0, dp(16));
            body.setClipChildren(false);
            body.setClipToPadding(false);

            LinearLayout heroRow = new LinearLayout(act);
            heroRow.setOrientation(LinearLayout.HORIZONTAL);
            heroRow.setGravity(Gravity.CENTER_VERTICAL);

            SkyArt big = new SkyArt(act, d);
            big.set(code, day);
            big.setTag(0x7f0a0ffe, Boolean.TRUE);
            LinearLayout.LayoutParams bigLp = new LinearLayout.LayoutParams(compactH ? dp(140) : dp(190), compactH ? dp(125) : dp(170));
            bigLp.rightMargin = dp(16);
            heroRow.addView(big, bigLp);

            LinearLayout now = new LinearLayout(act);
            now.setOrientation(LinearLayout.VERTICAL);
            now.addView(tv(Math.round(cur.getDouble("temperature_2m")) + "°C", compactH ? 48 : 64, Color.WHITE, true));
            now.addView(tv(describe(code), compactH ? 16 : 18, 0xFFFFE15A, true));
            JSONObject dl = weather.getJSONObject("daily");
            String rise = dl.getJSONArray("sunrise").optString(1, ""), set = dl.getJSONArray("sunset").optString(1, "");
            now.addView(tv(String.format(Locale.US, "Feels like %d°   ·   Humidity %d%%   ·   Wind %d km/h",
                    Math.round(cur.optDouble("apparent_temperature")), cur.optInt("relative_humidity_2m"),
                    Math.round(cur.optDouble("wind_speed_10m"))), 13, 0xFFD8E0FF, false));
            now.addView(tv(String.format(Locale.US, "Sunrise %s   ·   Sunset %s   ·   UV %d   ·   Rain %d%%",
                    hm(rise), hm(set), Math.round(dl.getJSONArray("uv_index_max").optDouble(1)),
                    dl.getJSONArray("precipitation_probability_max").optInt(1)), 13, 0xFFD8E0FF, false));
            for (int i = 2; i < now.getChildCount(); i++) now.getChildAt(i).setPadding(0, dp(compactH ? 5 : 8), 0, 0);
            if (!ClaudeWeather.hasLocationPermission(act)) {
                TextView gpsBtn = tv("📍 Enable GPS for Exact Local City Weather", 12.5f, Color.WHITE, true);
                gpsBtn.setPadding(dp(14), dp(7), dp(14), dp(7));
                gpsBtn.setBackground(glassBox(14 * d, 0xAA0284C7, 0xAA1D4ED8, 0xAA1E3A8A, 0xAA7DD3FC, 1.2f));
                gpsBtn.setClickable(true);
                gpsBtn.setFocusable(true);
                gpsBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        closeOverlay();
                        try {
                            act.requestPermissions(new String[] {
                                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                                    android.Manifest.permission.ACCESS_FINE_LOCATION
                            }, 901);
                        } catch (Throwable ignore) {}
                    }
                });
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
                glp.topMargin = dp(8);
                now.addView(gpsBtn, glp);
            }
            heroRow.addView(now, new LinearLayout.LayoutParams(0, -2, 1f));
            body.addView(heroRow, new LinearLayout.LayoutParams(-1, -2));

            // next 12 hours
            JSONObject h = weather.getJSONObject("hourly");
            JSONArray ht = h.getJSONArray("time"), htemp = h.getJSONArray("temperature_2m"), hc = h.getJSONArray("weather_code"),
                    hp = h.getJSONArray("precipitation_probability");
            String nowIso = cur.optString("time", "");
            int start = 0;
            for (int i = 0; i < ht.length(); i++) if (ht.getString(i).compareTo(nowIso) >= 0) { start = i; break; }
            LinearLayout hours = new LinearLayout(act);
            hours.setOrientation(LinearLayout.HORIZONTAL);
            int cw = contentW / 12;
            for (int i = start; i < start + 12 && i < ht.length(); i++) {
                LinearLayout c = new LinearLayout(act);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setBackground(glassBox(14 * d, 0x40FFFFFF, 0x20FFFFFF, 0x30000000, 0x77C8D4FF, 1.1f));
                c.setPadding(0, dp(8), 0, dp(10));
                c.addView(center(tv(i == start ? "Now" : hm(ht.getString(i)), 11, 0xFFD8E0FF, false)));
                c.addView(center(tv(emoji(hc.optInt(i), true), 20, Color.WHITE, false)));
                c.addView(center(tv(Math.round(htemp.optDouble(i)) + "°", 14, Color.WHITE, true)));
                c.addView(center(tv("💧" + hp.optInt(i) + "%", 9.5f, 0xFF9CC8FF, false)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cw - dp(8), -2);
                lp.rightMargin = dp(8);
                hours.addView(c, lp);
            }
            LinearLayout.LayoutParams hrsLp = new LinearLayout.LayoutParams(-1, -2);
            hrsLp.topMargin = dp(compactH ? 12 : 16);
            body.addView(hours, hrsLp);

            // 7 days (index 0 is yesterday)
            JSONArray dt = dl.getJSONArray("time"), dc = dl.getJSONArray("weather_code"),
                    dmx = dl.getJSONArray("temperature_2m_max"), dmn = dl.getJSONArray("temperature_2m_min"),
                    dpp = dl.getJSONArray("precipitation_probability_max");
            LinearLayout days = new LinearLayout(act);
            days.setOrientation(LinearLayout.HORIZONTAL);
            int n = Math.min(7, dt.length() - 1), dw = contentW / n;
            for (int i = 1; i <= n; i++) {
                LinearLayout c = new LinearLayout(act);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setBackground(glassBox(16 * d, i == 1 ? 0xD0FF8A4A : 0x40FFFFFF, i == 1 ? 0xB0C2185B : 0x20FFFFFF, 0x403A0620, 0x99FFFFFF, 1.3f));
                c.setPadding(0, dp(10), 0, dp(14));
                LocalDate dd = LocalDate.parse(dt.getString(i));
                c.addView(center(tv(i == 1 ? "Today" : dd.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()), 13, Color.WHITE, true)));
                c.addView(center(tv(dd.getDayOfMonth() + " " + dd.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()), 10, 0xCCD8E0FF, false)));
                c.addView(center(tv(emoji(dc.optInt(i), true), 28, Color.WHITE, false)));
                c.addView(center(tv(Math.round(dmx.optDouble(i)) + "° / " + Math.round(dmn.optDouble(i)) + "°", 14, Color.WHITE, true)));
                c.addView(center(tv(describe(dc.optInt(i)), 10, 0xFFFFE08A, false)));
                c.addView(center(tv("💧 " + dpp.optInt(i) + "%", 10, 0xFF9CC8FF, false)));
                for (int k = 1; k < c.getChildCount(); k++) c.getChildAt(k).setPadding(0, dp(5), 0, 0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dw - dp(10), -2);
                lp.rightMargin = dp(10);
                days.addView(c, lp);
            }
            LinearLayout.LayoutParams daysLp = new LinearLayout.LayoutParams(-1, -2);
            daysLp.topMargin = dp(12);
            body.addView(days, daysLp);

            sv.addView(body, new FrameLayout.LayoutParams(-1, -2));
            p.addView(sv, at(dp(32), dp(64), contentW, sh - dp(60) - dp(76)));
            final SkyArt heroArt = big;
            final Runnable resumeHero = new Runnable() {
                @Override public void run() { heroArt.setPaused(false); }
            };
            sv.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
                @Override public void onScrollChanged() {
                    heroArt.setPaused(true);
                    ui.removeCallbacks(resumeHero);
                    ui.postDelayed(resumeHero, 140L);
                }
            });
        } catch (Throwable t) {
            p.addView(tv("Weather not available", 16, Color.WHITE, false), new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
    }

    /** Full-screen list of the coming festivals. */
    private void openFestivals() {
        FrameLayout p = page("Festivals & holidays");
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        int[][] badge = {{0xFFFFB648, 0xFFE0571B}, {0xFFFF6FB5, 0xFFB0247A}, {0xFFFF6FD8, 0xFF9C1F8E}, {0xFF5CFFB0, 0xFF0E8F5A}};
        int i = 0;
        for (String[] r : festAll) {
            if (i >= 10) break;
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(glassBox(14 * d, 0x38FFFFFF, 0x18FFFFFF, 0x30000000, 0x66C8D4FF, 1.1f));
            row.setPadding(dp(10), dp(4), dp(16), dp(8));
            LinearLayout b = new LinearLayout(act);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setBackground(glossy(9 * d, badge[i % 4][0], badge[i % 4][1], 0xCCFFFFFF));
            b.setElevation(4 * d);
            b.addView(center(tv(r[0], 15, Color.WHITE, true)));
            b.addView(center(tv(r[3], 8.5f, Color.WHITE, true)));
            row.addView(b, new LinearLayout.LayoutParams(dp(40), dp(36)));
            TextView name = tv(r[1], 15, Color.WHITE, true);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = dp(14);
            row.addView(name, nl);
            row.addView(tv(r[4] + "   ·   ", 12, 0xCCD8E0FF, false));
            row.addView(tv(r[2], 13, 0xFF7CF5C4, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
            lp.bottomMargin = dp(6);
            list.addView(row, lp);
            i++;
        }
        if (i == 0) list.addView(tv("Loading festivals…", 15, Color.WHITE, false));
        p.addView(list, at(dp(32), dp(68), sw - dp(80) - dp(64), -2));
    }

    private TextView center(TextView t) {
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private static String hm(String iso) {
        int t = iso.indexOf('T');
        return t >= 0 && iso.length() >= t + 6 ? iso.substring(t + 1, t + 6) : iso;
    }

    // ------------------------------------------------------------------------------------------ colours

    static int mix(int a, int b, float t) {
        return Color.argb(255,
                Math.round(Color.red(a) * (1 - t) + Color.red(b) * t),
                Math.round(Color.green(a) * (1 - t) + Color.green(b) * t),
                Math.round(Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }

    static int lighten(int c, float t) {
        return mix(c, 0xFFFFFFFF, t);
    }

    // ------------------------------------------------------------------------------------------ small views

    /**
     * Round glossy 3D icon button: a gradient orb of its own colour, a specular cap, a white rim and the real Material
     * icon in white. Off (Wi-Fi not connected, Bluetooth off) gets a white slash; Mute shows the muted speaker.
     */
    static final class Orb extends View {
        private ClaudeCornerFrame frame;
        /** The real colours of the icons on the black pill: input, Wi-Fi, Bluetooth, sound, settings, live TV, continue, close, all apps. */
        private static final int[] ICOCOL = {0xFF64FFDA, 0xFF40C4FF, 0xFF5C9DFF, 0xFFFFD740, 0xFFECEFF1, 0xFFFF8A65, 0xFF69F0AE, 0xFFFF6E6E, 0xFFFFFFFF};
        static final int INPUT = 0, WIFI = 1, BLUETOOTH = 2, SOUND = 3, SETTINGS = 4, LIVETV = 5, CONTINUE = 6, CLOSE_ALL = 7, ALL_APPS = 8;
        private static final String APPS_PATH = "M4,8h4V4H4V8zM10,20h4v-4h-4V20zM4,20h4v-4H4V20zM4,14h4v-4H4V14zM10,14h4v-4h-4V14zM16,4v4h4V4H16zM10,8h4V4h-4V8zM16,14h4v-4h-4V14zM16,20h4v-4h-4V20z";
        private static final String PLAY_PATH = "M8,5v14l11,-7z";
        private static final String X_PATH = "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z";
        private static final String[] ICON = {
                "M21,3.01H3c-1.1,0 -2,0.9 -2,2V9h2V4.99h18v14.03H3V15H1v4.01c0,1.1 0.9,1.98 2,1.98h18c1.1,0 2,-0.88 2,-1.98v-14c0,-1.11 -0.9,-2 -2,-2zM11,16l4,-4 -4,-4v3H1v2h10v3z",
                "M1,9l2,2c4.97,-4.97 13.03,-4.97 18,0l2,-2C16.93,2.93 7.08,2.93 1,9zM9,17l3,3 3,-3c-1.65,-1.66 -4.34,-1.66 -6,0zM5,13l2,2c2.76,-2.76 7.24,-2.76 10,0l2,-2C15.14,9.14 8.87,9.14 5,13z",
                "M17.71,7.71L12,2h-1v7.59L6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 11,14.41V22h1l5.71,-5.71 -4.3,-4.29 4.3,-4.29zM13,5.83l1.88,1.88L13,9.59V5.83zM14.88,16.29L13,18.17v-3.76l1.88,1.88z",
                "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z",
                "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z"};
        private static final String TV_PATH = "M21,3H3C1.9,3 1,3.9 1,5v12c0,1.1 0.9,2 2,2h5v2h8v-2h5c1.1,0 1.99,-0.9 1.99,-2L23,5c0,-1.1 -0.9,-2 -2,-2zM21,17H3V5h18v12zM10,8.5v5l4.5,-2.5z";
        private static final String TVICON = "M21,3H3C1.9,3 1,3.9 1,5v12c0,1.1 0.9,2 2,2h5v2h8v-2h5c1.1,0 1.99,-0.9 1.99,-2L23,5c0,-1.1 -0.9,-2 -2,-2zM21,17H3V5h18v12z";
        private static final String MUTED = "M16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v2.21l2.45,2.45c0.03,-0.2 0.05,-0.41 0.05,-0.63zM19,12c0,0.94 -0.2,1.82 -0.54,2.64l1.51,1.51C20.63,14.91 21,13.5 21,12c0,-4.28 -2.99,-7.86 -7,-8.77v2.06c2.89,0.86 5,3.54 5,6.71zM4.27,3L3,4.27 7.73,9H3v6h4l5,5v-6.73l4.25,4.25c-0.67,0.52 -1.42,0.93 -2.25,1.18v2.06c1.38,-0.31 2.63,-0.95 3.69,-1.81L19.73,21 21,19.73l-9,-9L4.27,3zM12,4L9.91,6.09 12,8.18V4z";
        /** Each button its own gradient: amber-rose, mint-teal, violet-magenta, coral-red, gold-orange. */
        private static final int[][] COL = {{0xFFFF8FCB, 0xFFC2185B}, {0xFFFF8FCB, 0xFFC2185B}, {0xFFFF8FCB, 0xFFC2185B},
                {0xFFFF8FCB, 0xFFC2185B}, {0xFFFF8FCB, 0xFFC2185B}, {0xFFFFA14A, 0xFFB3261E},
                {0xFF6EE7F9, 0xFF1D4ED8}, {0xFFFF7A9A, 0xFF9F1239}, {0xFFC4A1FF, 0xFF5B21B6}};          // continue (sky blue), close all (rose), all apps (violet)
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        final int kind;
        boolean focus, off;
        private final Path icon, muted;
        private final Matrix m = new Matrix();
        private final Path drawn = new Path();

        Orb(Context c, float d, int kind) {
            super(c);
            this.d = d;
            this.kind = kind;
            icon = ClaudePathParser.parse(kind == LIVETV ? TV_PATH : kind == CONTINUE ? PLAY_PATH : kind == CLOSE_ALL ? X_PATH : kind == ALL_APPS ? APPS_PATH : ICON[kind]);
            muted = ClaudePathParser.parse(MUTED);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
            });
            String[] names = {"Inputs", "Wi-Fi", "Bluetooth", "Mute", "Settings", "Live TV", "Continue watching", "Close all apps", "All apps"};
            setContentDescription(names[kind]);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cx = w / 2, cy = getHeight() / 2, r = Math.min(w, getHeight()) / 2 - d;
            // the same dark pill as the wheel cards: slate body, sheen, white rim and white corner brackets
            if (frame == null || frame.getBounds().width() != getWidth()) {
                frame = new ClaudeCornerFrame(0xff141724, getWidth() * 0.5f, false).thin();
                frame.setBounds(0, 0, getWidth(), getHeight());
            }
            frame.draw(c);
            {   // a faint golden glow all the way round the pill, with a hair-thin golden ring
                RectF ar = new RectF(2.5f, 2.5f, getWidth() - 2.5f, getHeight() - 2.5f);
                p.setStyle(Paint.Style.STROKE);
                p.setShader(null);
                p.setStrokeWidth(5f);
                p.setColor(0x26FFC83D);
                c.drawOval(ar, p);
                p.setStrokeWidth(2.6f);
                p.setColor(0x40FFD35A);
                c.drawOval(ar, p);
                p.setStrokeWidth(1.2f);
                p.setColor(0xCCFFD76A);
                c.drawOval(ar, p);
                p.setStyle(Paint.Style.FILL);
            }
            if (focus) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * d);
                p.setColor(0xFFFFD35A);
                c.drawRoundRect(1.5f * d, 1.5f * d, getWidth() - 1.5f * d, getHeight() - 1.5f * d, getWidth() * 0.5f, getWidth() * 0.5f, p);
            }
            // full glass shine over the pill: a bright reflection on the upper half, a diagonal streak and a fine inner edge
            {
                float W = getWidth(), H = getHeight(), rr = W * 0.24f;
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0, 0, 0, H * 0.55f, 0x80FFFFFF, 0x0CFFFFFF, Shader.TileMode.CLAMP));
                c.drawOval(new RectF(W * 0.14f, 2.5f * d, W * 0.86f, H * 0.55f), p);
                                p.setShader(null);
                                p.setStyle(Paint.Style.FILL);
            }
            // the real icon, 24-unit Material path scaled into the orb
            float s = r * 1.3f;
            m.reset();
            m.setScale(s / 24f, s / 24f);
            m.postTranslate(cx - s / 2, cy - s / 2);
            drawn.reset();
            (kind == SOUND && off ? muted : icon).transform(m, drawn);
            p.setStyle(Paint.Style.FILL);
            int ink = ICOCOL[kind];
            if (kind == ALL_APPS) { p.setColor(0xFFFFFFFF); p.setShader(new LinearGradient(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2, new int[] {0xFF4285F4, 0xFFEA4335, 0xFFFBBC05, 0xFF34A853}, null, Shader.TileMode.CLAMP)); }
            else p.setColor(off ? 0xFF7A8294 : ink);
            p.setShadowLayer(4 * d, 0, 0, 0xAA000000);
            c.drawPath(drawn, p);
            p.setShader(null);
            if (off && kind != SOUND) {                                         // off: a white slash across
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(2.6f * d);
                c.drawLine(cx - s * 0.42f, cy - s * 0.42f, cx + s * 0.42f, cy + s * 0.42f, p);
            }
            p.clearShadowLayer();
            
            p.setStyle(Paint.Style.FILL);
        }

        private final Path glintClip = new Path();
    }

    /** A 3D analog clock: cached fluted #0B1328 sapphire dial & gold bezel, faceted Sword hands and crimson sweep second. */
    static final class ClockFace extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path handPath = new Path();
        private final float d;
        private Bitmap dialBmp;
        private Shader glassSh;
        private int lastW = -1, lastH = -1;

        ClockFace(Context c, float d) { super(c); this.d = d; }

        void release() {
            if (dialBmp != null) {
                try { if (!dialBmp.isRecycled()) dialBmp.recycle(); } catch (Throwable ignore) {}
                dialBmp = null;
            }
            glassSh = null;
            lastW = -1; lastH = -1;
        }

        private void ensureDial(int iw, int ih) {
            if (dialBmp != null && !dialBmp.isRecycled() && iw == lastW && ih == lastH) return;
            release();
            lastW = iw; lastH = ih;
            float w = iw, h = ih, cx = w * 0.5f, cy = h * 0.5f, r = Math.min(w, h) * 0.5f - 1.1f * d;
            if (r <= 2f) return;
            try {
                dialBmp = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888);
            } catch (Throwable ignore) {
                dialBmp = null;
                return;
            }
            Canvas dc = new Canvas(dialBmp);
            Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
            // Outer dark rim & fluted radiant gold bezel
            dp.setStyle(Paint.Style.FILL);
            dp.setShader(new SweepGradient(cx, cy, new int[] {0xFFFFF4C4, 0xFFB8841E, 0xFFFFE08A, 0xFF8C5D0C, 0xFFFFF4C4}, null));
            dc.drawCircle(cx, cy, r, dp);
            dp.setShader(null);
            dp.setStyle(Paint.Style.STROKE);
            dp.setStrokeWidth(Math.max(1f, 0.7f * d));
            dp.setColor(0x99FFF8DC);
            dc.drawCircle(cx, cy, r - 0.5f * d, dp);
            // Inner gold chamfer
            float dr = r * 0.875f;
            dp.setColor(0x88422B05);
            dp.setStrokeWidth(Math.max(1f, 1.1f * d));
            dc.drawCircle(cx, cy, dr + 0.5f * d, dp);
            // Deep #0B1328 sapphire dial with radial depth (original Watch palette preserved)
            dp.setStyle(Paint.Style.FILL);
            dp.setShader(new RadialGradient(cx - dr * 0.22f, cy - dr * 0.25f, dr * 1.38f,
                    new int[] {0xFF1A2A4F, 0xFF0E1730, 0xFF060A17}, new float[] {0f, 0.60f, 1f}, Shader.TileMode.CLAMP));
            dc.drawCircle(cx, cy, dr, dp);
            dp.setShader(null);
            // Fine outer minute ring + tick marks (golden hour pips + crisp minute ticks)
            dp.setStyle(Paint.Style.STROKE);
            dp.setStrokeWidth(Math.max(0.6f, 0.45f * d));
            dp.setColor(0x3894A3B8);
            dc.drawCircle(cx, cy, dr * 0.90f, dp);
            dp.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 60; i++) {
                double a = Math.PI / 30.0 * i;
                boolean hr = i % 5 == 0;
                dp.setStrokeWidth((hr ? 1.35f : 0.7f) * d);
                dp.setColor(hr ? 0xFFFDE68A : 0x88CBD5E1);
                float r1 = dr * (hr ? 0.87f : 0.91f), r2 = dr * 0.97f;
                dc.drawLine(cx + (float) Math.sin(a) * r1, cy - (float) Math.cos(a) * r1,
                        cx + (float) Math.sin(a) * r2, cy - (float) Math.cos(a) * r2, dp);
            }
            // Bright luminous 1-12 numerals with subtle engraved shadow
            dp.setStyle(Paint.Style.FILL);
            dp.setTextAlign(Paint.Align.CENTER);
            dp.setFakeBoldText(true);
            for (int i = 1; i <= 12; i++) {
                double a = Math.PI / 6.0 * i;
                boolean big = i % 3 == 0;
                dp.setTextSize(Math.min((big ? 9.6f : 7.6f) * d, dr * (big ? 0.31f : 0.25f)));
                float tx = cx + (float) Math.sin(a) * dr * 0.72f;
                float ty = cy - (float) Math.cos(a) * dr * 0.72f + dp.getTextSize() * 0.36f;
                dp.setColor(0x99020617);
                dc.drawText(String.valueOf(i), tx + 0.5f * d, ty + 0.7f * d, dp);
                dp.setColor(big ? 0xFFFDE68A : 0xFFF8FAFC);
                dc.drawText(String.valueOf(i), tx, ty, dp);
            }
            glassSh = new LinearGradient(0, cy - r, 0, cy, 0x3CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas c) {
            int iw = getWidth(), ih = getHeight();
            if (iw <= 0 || ih <= 0) return;
            ensureDial(iw, ih);
            if (dialBmp == null || dialBmp.isRecycled()) return;
            c.drawBitmap(dialBmp, 0f, 0f, bmpP);
            float cx = iw * 0.5f, cy = ih * 0.5f, r = Math.min(iw, ih) * 0.5f - 1.1f * d;
            java.time.LocalTime t = java.time.LocalTime.now();
            float sec = t.getSecond(), min = t.getMinute() + sec / 60f, hr = t.getHour() % 12 + min / 60f;
            drawSwordHand(c, cx, cy, hr / 12f, r * 0.44f, 2.1f * d, 0xFFFFFFFF, 0xFFCBD5E1);
            drawSwordHand(c, cx, cy, min / 60f, r * 0.65f, 1.55f * d, 0xFFE0F2FE, 0xFF7DD3FC);
            // Slim crimson-tipped sweep seconds hand with counterweight tail
            double sa = (sec / 60f) * Math.PI * 2.0;
            float sdx = (float) Math.sin(sa), sdy = -(float) Math.cos(sa);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.1f * d);
            p.setColor(0x55000000);
            c.drawLine(cx - sdx * r * 0.19f + 0.6f * d, cy - sdy * r * 0.19f + 0.9f * d,
                    cx + sdx * r * 0.72f + 0.6f * d, cy + sdy * r * 0.72f + 0.9f * d, p);
            p.setColor(0xFFFF4D6D);
            c.drawLine(cx - sdx * r * 0.19f, cy - sdy * r * 0.19f, cx + sdx * r * 0.72f, cy + sdy * r * 0.72f, p);
            // Gold center jewel hub
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFD873);
            c.drawCircle(cx, cy, 2.7f * d, p);
            p.setColor(0xFFFFF8DC);
            c.drawCircle(cx - 0.5f * d, cy - 0.5f * d, 1.15f * d, p);
            if (glassSh != null) {
                p.setShader(glassSh);
                c.drawOval(cx - r * 0.75f, cy - r * 0.94f, cx + r * 0.75f, cy - r * 0.06f, p);
                p.setShader(null);
            }
        }

        private void drawSwordHand(Canvas c, float cx, float cy, float turn, float len, float halfW, int litCol, int darkCol) {
            double a = turn * Math.PI * 2.0;
            float dx = (float) Math.sin(a), dy = -(float) Math.cos(a);
            float px = dy, py = -dx;
            float bx = cx - dx * len * 0.14f, by = cy - dy * len * 0.14f;
            float mx = cx + dx * len * 0.66f, my = cy + dy * len * 0.66f;
            float tx = cx + dx * len, ty = cy + dy * len;
            float sx = 0.8f * d, sy = 1.1f * d;

            p.setStyle(Paint.Style.FILL);
            handPath.reset();
            handPath.moveTo(bx + sx, by + sy);
            handPath.lineTo(mx + px * halfW + sx, my + py * halfW + sy);
            handPath.lineTo(tx + sx, ty + sy);
            handPath.lineTo(mx - px * halfW + sx, my - py * halfW + sy);
            handPath.close();
            p.setColor(0x58000000);
            c.drawPath(handPath, p);

            handPath.reset();
            handPath.moveTo(bx, by);
            handPath.lineTo(mx + px * halfW, my + py * halfW);
            handPath.lineTo(tx, ty);
            handPath.close();
            p.setColor(litCol);
            c.drawPath(handPath, p);

            handPath.reset();
            handPath.moveTo(bx, by);
            handPath.lineTo(tx, ty);
            handPath.lineTo(mx - px * halfW, my - py * halfW);
            handPath.close();
            p.setColor(darkCol);
            c.drawPath(handPath, p);
        }
    }

    /** Shared studio chronograph scale and 3D tapered metallic needle renderer for Speed & System gauges (zero per-frame allocs). */
    private static void drawChronoGauge(Canvas c, Paint p, Path path, RectF arcRect,
            float cx, float cy, float r, float d,
            Shader bezelSh, Shader dialSh, Shader zoneSh, Shader hubSh, Shader glassSh,
            String[] lab, float needleFrac, int needleCol, int capCol, String readout) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(bezelSh);
        c.drawCircle(cx, cy, r, p);
        float dr = r * 0.88f;
        p.setShader(dialSh);
        c.drawCircle(cx, cy, dr, p);
        p.setShader(null);
        // Subtle machined chapter ring
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f, 0.7f * d));
        p.setColor(0x44FFFFFF);
        c.drawCircle(cx, cy, dr * 0.94f, p);
        // 270-degree coloured zone arc
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(4f * d);
        p.setShader(zoneSh);
        c.save();
        c.rotate(135f, cx, cy);
        c.drawArc(arcRect, 0f, 270f, false, p);
        c.restore();
        p.setShader(null);
        // Scale ticks + labels
        for (int i = 0; i <= 10; i++) {
            double a = Math.toRadians(135 + 27 * i);
            boolean big = i % 2 == 0;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((big ? 1.5f : 0.85f) * d);
            p.setColor(big ? 0xF5FFFFFF : 0xB8E2E8F0);
            float r1 = dr * (big ? 0.65f : 0.71f), r2 = dr * 0.78f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            c.drawLine(cx + ca * r1, cy + sa * r1, cx + ca * r2, cy + sa * r2, p);
            if (big && i > 0 && i < 10 && i / 2 < lab.length) {
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(Math.max(4.4f * d, dr * 0.21f));
                c.drawText(lab[i / 2], cx + ca * dr * 0.47f, cy + sa * dr * 0.47f + 1.8f * d, p);
            }
        }
        // Tapered 3D chronograph needle with cast shadow + counterweight tail
        double na = Math.toRadians(135.0 + 270.0 * needleFrac);
        float cos = (float) Math.cos(na), sin = (float) Math.sin(na);
        float px = -sin, py = cos;
        float tipX = cx + cos * dr * 0.86f, tipY = cy + sin * dr * 0.86f;
        float tailX = cx - cos * dr * 0.22f, tailY = cy - sin * dr * 0.22f;
        float baseHalf = Math.max(1.35f * d, dr * 0.068f), tipHalf = Math.max(0.45f * d, dr * 0.016f), tailHalf = Math.max(0.95f * d, dr * 0.044f);
        float sx = 0.85f * d, sy = 1.25f * d;

        p.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(tailX + px * tailHalf + sx, tailY + py * tailHalf + sy);
        path.lineTo(tipX + px * tipHalf + sx, tipY + py * tipHalf + sy);
        path.lineTo(tipX - px * tipHalf + sx, tipY - py * tipHalf + sy);
        path.lineTo(tailX - px * tailHalf + sx, tailY - py * tailHalf + sy);
        path.close();
        p.setColor(0x70000000);
        c.drawPath(path, p);

        path.reset();
        path.moveTo(tailX + px * tailHalf, tailY + py * tailHalf);
        path.lineTo(tipX + px * tipHalf, tipY + py * tipHalf);
        path.lineTo(tipX - px * tipHalf, tipY - py * tipHalf);
        path.lineTo(tailX - px * tailHalf, tailY - py * tailHalf);
        path.close();
        p.setColor(needleCol);
        c.drawPath(path, p);

        // Bright machined bevel highlight along one side of the needle
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.6f, 0.55f * d));
        p.setColor(0x66FFFFFF);
        c.drawLine(cx + px * baseHalf * 0.45f, cy + py * baseHalf * 0.45f, tipX, tipY, p);

        // Center hub + jewel cap
        p.setStyle(Paint.Style.FILL);
        p.setShader(hubSh);
        c.drawCircle(cx, cy, 3.8f * d, p);
        p.setShader(null);
        p.setColor(capCol);
        c.drawCircle(cx, cy, 1.55f * d, p);

        // Numeric readout
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        p.setTextSize(Math.max(6.8f * d, dr * 0.31f));
        c.drawText(readout, cx, cy + dr * 0.65f, p);
        p.setFakeBoldText(false);

        // Glass dome sheen
        p.setShader(glassSh);
        c.drawOval(cx - dr * 0.75f, cy - dr * 0.95f, cx + dr * 0.75f, cy - dr * 0.1f, p);
        p.setShader(null);
    }

    /** Speed gauge: a glossy dial with a 270-degree arc filled by the download speed (log scale up to 100 Mb/s). */
    static final class Gauge extends View {
        private static final String[] LAB = {"0", "1", "5", "10", "50", "100"};
        private static final int[] BEZEL = {0xFFFFFFFF, 0xFF9E9E9E, 0xFFF5F5F5, 0xFF757575, 0xFFFFFFFF};
        private static final int[] DIAL = {0xFF3A2A20, 0xFF1A120D, 0xFF0A0605};
        private static final float[] DIAL_STOPS = {0f, 0.6f, 1f};
        private static final int[] ZONE = {0xFF76FF03, 0xFFFFEB3B, 0xFFFF9800, 0xFFFF1744, 0xFF76FF03};
        private static final float[] ZONE_STOPS = {0f, 0.15f, 0.3f, 0.45f, 1f};

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF arcRect = new RectF();
        private final float d;
        private float mbps, shownF;
        private int lastW = -1, lastH = -1;
        private Shader bezelSh, dialSh, zoneSh, hubSh, glassSh;

        Gauge(Context c, float d) { super(c); this.d = d; }

        void set(float v) { mbps = v; invalidate(); }

        private void ensureShaders(int w, int h) {
            if (w == lastW && h == lastH && bezelSh != null) return;
            lastW = w; lastH = h;
            float cx = w * 0.5f, cy = h * 0.5f, r = Math.min(w, h) * 0.5f - 2f * d, dr = r * 0.88f;
            bezelSh = new SweepGradient(cx, cy, BEZEL, null);
            dialSh = new RadialGradient(cx, cy - dr * 0.3f, dr * 1.3f, DIAL, DIAL_STOPS, Shader.TileMode.CLAMP);
            zoneSh = new SweepGradient(cx, cy, ZONE, ZONE_STOPS);
            hubSh = new RadialGradient(cx - d, cy - d, 5f * d, 0xFFFFFFFF, 0xFF616161, Shader.TileMode.CLAMP);
            glassSh = new LinearGradient(0, cy - r, 0, cy, 0x44FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            arcRect.set(cx - dr * 0.82f, cy - dr * 0.82f, cx + dr * 0.82f, cy + dr * 0.82f);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            ensureShaders(w, h);
            float cx = w * 0.5f, cy = h * 0.5f, r = Math.min(w, h) * 0.5f - 2f * d;
            float f = (float) Math.min(1.0, Math.log10(1 + mbps) / Math.log10(101));
            shownF += (f - shownF) * 0.25f;
            String readout = mbps >= 10 ? String.valueOf(Math.round(mbps)) : String.format(Locale.US, "%.1f", mbps);
            drawChronoGauge(c, p, path, arcRect, cx, cy, r, d,
                    bezelSh, dialSh, zoneSh, hubSh, glassSh, LAB, shownF, 0xFFFF1744, 0xFFFFD180, readout);
            if (Math.abs(f - shownF) > 0.003f && isAttachedToWindow()) postInvalidateOnAnimation();
        }
    }

    /**
     * A speedometer for a share (0..1): the same car-dial look as the internet-speed Gauge, but each one has its own bezel,
     * dial, colour zone, needle and scale, so RAM, CPU and storage are told apart at a glance.
     */
    static final class MeterGauge extends View {
        private static final float[] DIAL_STOPS = {0f, 0.6f, 1f};
        private static final float[] ZONE_STOPS = {0f, 0.25f, 0.5f, 0.75f, 1f};

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF arcRect = new RectF();
        private final float d;
        private final int[] bezel, dial, zoneCols;
        private final int needle;
        private final String[] lab;
        private float target, shown;
        private int lastW = -1, lastH = -1;
        private Shader bezelSh, dialSh, zoneSh, hubSh, glassSh;

        MeterGauge(Context c, float d, int[] bezel, int[] dial, int[] zone, int needle, String[] lab) {
            super(c);
            this.d = d;
            this.bezel = bezel;
            this.dial = dial;
            this.zoneCols = new int[] {zone[0], zone[1], zone[2], zone[3], zone[3]};
            this.needle = needle;
            this.lab = lab;
        }

        void set(float f) { target = Math.max(0f, Math.min(1f, f)); invalidate(); }

        /** The needle swings from zero to the real value (after "close all apps"). */
        void sweep() { shown = 0f; invalidate(); }

        private void ensureShaders(int w, int h) {
            if (w == lastW && h == lastH && bezelSh != null) return;
            lastW = w; lastH = h;
            float cx = w * 0.5f, cy = h * 0.5f, r = Math.min(w, h) * 0.5f - 1.5f * d, dr = r * 0.88f;
            bezelSh = new SweepGradient(cx, cy, bezel, null);
            dialSh = new RadialGradient(cx, cy - dr * 0.3f, dr * 1.3f, dial, DIAL_STOPS, Shader.TileMode.CLAMP);
            zoneSh = new SweepGradient(cx, cy, zoneCols, ZONE_STOPS);
            hubSh = new RadialGradient(cx - d, cy - d, 5f * d, 0xFFFFFFFF, 0xFF616161, Shader.TileMode.CLAMP);
            glassSh = new LinearGradient(0, cy - r, 0, cy, 0x44FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            arcRect.set(cx - dr * 0.82f, cy - dr * 0.82f, cx + dr * 0.82f, cy + dr * 0.82f);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            ensureShaders(w, h);
            float cx = w * 0.5f, cy = h * 0.5f, r = Math.min(w, h) * 0.5f - 1.5f * d;
            shown += (target - shown) * 0.25f;
            drawChronoGauge(c, p, path, arcRect, cx, cy, r, d,
                    bezelSh, dialSh, zoneSh, hubSh, glassSh, lab, shown, needle, 0xFFFFFFFF, Math.round(target * 100) + "%");
            if (Math.abs(target - shown) > 0.003f && isAttachedToWindow()) postInvalidateOnAnimation();
        }
    }
    /** RAM ring: a glassy orb with a glowing arc for the share in use and the percentage in the middle. */
    static final class RamRing extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private float used, shown;
        private long sweepT;

        private static final String CHIP = "M15,9H9v6h6V9zm-2,4h-2v-2h2v2zm8,-2V9h-2V7c0,-1.1 -0.9,-2 -2,-2h-2V3h-2v2h-2V3H9v2H7c-1.1,0 -2,0.9 -2,2v2H3v2h2v2H3v2h2v2c0,1.1 0.9,2 2,2h2v2h2v-2h2v2h2v-2h2c1.1,0 2,-0.9 2,-2v-2h2v-2h-2v-2h2zm-4,6H7V7h10v10z";
        private android.graphics.Path chip;

        private int[] body = {0xFFFFB3F0, 0xFFC03AAE, 0xFF4A0F52}, arc = {0xFFFFF59D, 0xFFFFD54F, 0xFFFF8F00};

        RamRing(Context c, float d) { super(c); this.d = d; }

        void setPalette(int[] body, int[] arc) { this.body = body; this.arc = arc; }

        void set(float u) { used = u; invalidate(); }

        /** The arc runs round once and down to the new value: the clean animation. */
        void sweep() { sweepT = SystemClock.uptimeMillis(); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, r = Math.min(w, h) / 2 - 4 * d;
            float k = sweepT == 0 ? 1f : Math.min(1f, (SystemClock.uptimeMillis() - sweepT) / 1400f);
            shown = k < 1f ? (float) Math.abs(Math.sin(k * Math.PI)) : used;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, cy - r * 0.5f, r * 1.5f, body,
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, p);
            p.setShader(new LinearGradient(0, cy - r, 0, cy, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawOval(cx - r * 0.7f, cy - r * 0.92f, cx + r * 0.7f, cy - r * 0.1f, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6 * d);
            p.setColor(0x33FFFFFF);
            RectF o = new RectF(cx - r + 4 * d, cy - r + 4 * d, cx + r - 4 * d, cy + r - 4 * d);
            c.drawArc(o, 0, 360, false, p);
            p.setShader(new SweepGradient(cx, cy, new int[] {arc[0], arc[1], arc[2], arc[0]}, null));
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(o, -90, 360 * shown, false, p);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(15 * d);
            p.setFakeBoldText(true);
            p.setShadowLayer(3 * d, 0, d, 0x99000000);
            if (chip == null) chip = ClaudePathParser.parse(CHIP);
            float cs = r * 0.62f;                                               // memory-chip icon above the number
            android.graphics.Matrix cm = new android.graphics.Matrix();
            cm.setScale(cs / 24f, cs / 24f);
            cm.postTranslate(cx - cs / 2, cy - r * 0.78f);
            android.graphics.Path cp = new android.graphics.Path();
            chip.transform(cm, cp);
            p.setColor(0xEEFFFFFF);
            c.drawPath(cp, p);
            p.setTextSize(13 * d);
            c.drawText(Math.round(shown * 100) + "%", cx, cy + 14 * d, p);
            p.clearShadowLayer();
            p.setFakeBoldText(false);
            if (k < 1f && isAttachedToWindow()) postInvalidateOnAnimation();
        }
    }

    /** Rounded 3D progress bar: a sunk track and a glowing cyan-to-violet fill with a gloss line. */
    static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private float v;

        Bar(Context c, float d) { super(c); this.d = d; }

        void set(float f) { v = f; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            p.setColor(0x55003300);                                            // dark track
            c.drawRoundRect(0, 0, w, h, r, r, p);
            p.setColor(0xFFFFFFFF);                                            // opaque again: the track's alpha made the gold pale
            p.setShader(new LinearGradient(0, 0, Math.max(h, w * v), 0, new int[] {0xFFFFD740, 0xFFFFB300, v > 0.85f ? 0xFFFF5C5C : 0xFFE69500}, null, Shader.TileMode.CLAMP));   // deep gold over the filled part
            c.drawRoundRect(0, 0, Math.max(h, w * v), h, r, r, p);
            p.setShader(new LinearGradient(0, 0, 0, h, 0x88FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(r * 0.5f, h * 0.12f, Math.max(h, w * v) - r * 0.5f, h * 0.5f, r, r, p);
            p.setShader(null);
        }
    }

    /**
     * The live sky behind the weather pill: a 3D sun whose rays turn all the time (a moon at night) at the right, and
     * see-through 3D clouds that drift across the whole pill and come round again; rain when it rains.
     */
    /**
     * Live weather sky art: background-generated 768x384 Moon & Sun sphere wraps rendered via GPU Canvas.drawVertices,
     * pre-cached cumulus stamps (no saveLayer/DST_IN), twinkling stars and beveled raindrops at smooth 30fps.
     */
    static final class SkyArt extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint moonP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path coronaPath = new Path(), rainPath = new Path();
        private final Matrix sphereMtx = new Matrix();
        private final RectF cloudDstF = new RectF(), rainOval = new RectF();
        private final float d;
        private int code = 2;
        private boolean day = true, paused = false;
        private final long t0 = SystemClock.uptimeMillis();

        private volatile Bitmap cloudLit, cloudGrey;
        private volatile boolean cloudLitLoading, cloudGreyLoading;
        private float cloudRefS = -1f;
        private Shader moonGlowSh, moonShade1Sh, moonShade2Sh, moonHiSh, moonOuterSh, moonFallSh;
        private Shader sunHaloSh, sunCoronaSh, sunShadeSh, sunFallSh;
        private BitmapShader moonBmpSh, sunBmpSh;
        private Bitmap boundMoonWrap, boundSunWrap;
        private final float[] sphereVerts = new float[VERTS_LEN];
        private float lastSphereCx = -1f, lastSphereCy = -1f, lastSphereR = -1f;
        private float lastOuterMx = -1f, lastOuterMy = -1f, lastOuterR = -1f;
        private float lastSunMx = -1f, lastSunMy = -1f, lastSunR = -1f;

        private static final int TW = 768, TH = 384, MW = 24, MH = 24;
        private static final int V_COUNT = (MW + 1) * (MH + 1), VERTS_LEN = V_COUNT * 2;
        private static final float[] UNIT_XY = new float[VERTS_LEN];
        private static final float[] SPHERE_TEX = new float[VERTS_LEN];
        private static final short[] SPHERE_IDX = new short[MW * MH * 6];
        private static final int STAR_N = 32, RAIN_N = 34;
        private static final float[] STAR_X = new float[STAR_N], STAR_Y = new float[STAR_N], STAR_SZ = new float[STAR_N],
                STAR_SPD = new float[STAR_N], STAR_PHS = new float[STAR_N];
        private static final float[] RAIN_X = new float[RAIN_N], RAIN_SPD = new float[RAIN_N], RAIN_LEN = new float[RAIN_N],
                RAIN_PH = new float[RAIN_N], RAIN_SW = new float[RAIN_N];
        private static final int[] RAIN_AL = new int[RAIN_N];

        private static final Object TEX_LOCK = new Object();
        private static final java.util.concurrent.ExecutorService TEX_POOL = java.util.concurrent.Executors.newSingleThreadExecutor(
                new java.util.concurrent.ThreadFactory() {
                    @Override public Thread newThread(Runnable r) {
                        Thread th = new Thread(r, "SkyTexGen");
                        th.setDaemon(true);
                        return th;
                    }
                });
        private static volatile Bitmap moonWrap, sunWrap;
        private static boolean texLoading = false;

        static {
            int vk = 0;
            for (int iy = 0; iy <= MH; iy++) {
                double phi = (0.5 - iy / (double) MH) * Math.PI;
                float cosPhi = (float) Math.cos(phi);
                float sy = -(float) Math.sin(phi);
                float v = (iy / (float) MH) * TH;
                for (int ix = 0; ix <= MW; ix++) {
                    double theta = (ix / (double) MW - 0.5) * Math.PI;
                    float sx = cosPhi * (float) Math.sin(theta);
                    UNIT_XY[vk] = sx;
                    UNIT_XY[vk + 1] = sy;
                    SPHERE_TEX[vk] = (ix / (float) MW) * (TW * 0.5f);
                    SPHERE_TEX[vk + 1] = v;
                    vk += 2;
                }
            }
            int ik = 0;
            for (int iy = 0; iy < MH; iy++) {
                for (int ix = 0; ix < MW; ix++) {
                    short v00 = (short) (iy * (MW + 1) + ix);
                    short v10 = (short) (v00 + 1);
                    short v01 = (short) (v00 + MW + 1);
                    short v11 = (short) (v01 + 1);
                    SPHERE_IDX[ik++] = v00; SPHERE_IDX[ik++] = v01; SPHERE_IDX[ik++] = v10;
                    SPHERE_IDX[ik++] = v10; SPHERE_IDX[ik++] = v01; SPHERE_IDX[ik++] = v11;
                }
            }
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < STAR_N; i++) {
                STAR_X[i] = r.nextFloat();
                STAR_Y[i] = r.nextFloat();
                STAR_SZ[i] = 0.7f + r.nextFloat() * 1.25f;
                STAR_SPD[i] = 0.9f + r.nextFloat() * 1.9f;
                STAR_PHS[i] = r.nextFloat() * 6.28f + i * 0.7f;
            }
            java.util.Random rr = new java.util.Random(3);
            for (int i = 0; i < RAIN_N; i++) {
                RAIN_X[i] = 0.44f + 0.56f * rr.nextFloat();
                RAIN_SPD[i] = 95f + 75f * rr.nextFloat();
                RAIN_LEN[i] = 7.5f + 6.5f * rr.nextFloat();
                RAIN_PH[i] = rr.nextFloat();
                RAIN_AL[i] = (int) (115 + 110 * rr.nextFloat());
                RAIN_SW[i] = 1.0f + 0.7f * rr.nextFloat();
            }
        }

        private static void recycleBmp(Bitmap b) {
            if (b != null) {
                try { if (!b.isRecycled()) b.recycle(); } catch (Throwable ignore) {}
            }
        }

        static void releaseStatic() {
            synchronized (TEX_LOCK) {
                recycleBmp(moonWrap); moonWrap = null;
                recycleBmp(sunWrap); sunWrap = null;
                texLoading = false;
            }
        }

        void release() {
            recycleBmp(cloudLit); cloudLit = null;
            recycleBmp(cloudGrey); cloudGrey = null;
            cloudLitLoading = false;
            cloudGreyLoading = false;
            cloudRefS = -1f;
            lastSphereCx = -1f;
            lastOuterMx = -1f;
            lastSunMx = -1f;
            moonGlowSh = null; moonShade1Sh = null; moonShade2Sh = null; moonHiSh = null; moonOuterSh = null; moonFallSh = null;
            sunHaloSh = null; sunCoronaSh = null; sunShadeSh = null; sunFallSh = null;
            moonBmpSh = null; sunBmpSh = null;
            boundMoonWrap = null; boundSunWrap = null;
        }

        void setPaused(boolean p) {
            if (paused == p) return;
            paused = p;
            if (!p && live && isAttachedToWindow()) postInvalidateOnAnimation();
        }

        SkyArt(Context c, float d) {
            super(c);
            this.d = d;
            ensureTexturesAsync(this);
        }

        /** Live animated sky: smooth 30fps GPU sphere Moon/Sun, twinkling stars, drifting cumulus stamps and beveled raindrops. */
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            drawSky(c, (SystemClock.uptimeMillis() - t0) / 1000f);
            if (live && !paused && isAttachedToWindow() && getVisibility() == VISIBLE && ClaudeLife.visible && !ClaudeSet.showing()) {
                postInvalidateOnAnimation();
            }
        }

        void set(int code, boolean day) { this.code = code; this.day = day; invalidate(); }

        // ---- seamless 768x384 Moon & Sun wrap generation on background thread -------------------------------

        private static void ensureTexturesAsync(final SkyArt wake) {
            Bitmap mw = moonWrap, sw = sunWrap;
            if (mw != null && !mw.isRecycled() && sw != null && !sw.isRecycled()) return;
            synchronized (TEX_LOCK) {
                if (texLoading) return;
                if (moonWrap != null && !moonWrap.isRecycled() && sunWrap != null && !sunWrap.isRecycled()) return;
                texLoading = true;
            }
            final java.lang.ref.WeakReference<SkyArt> ref = new java.lang.ref.WeakReference<SkyArt>(wake);
            TEX_POOL.execute(new Runnable() {
                @Override public void run() {
                    Bitmap newMoon = null, newSun = null;
                    try {
                        newMoon = buildMoonWrapBitmap();
                        newSun = buildSunWrapBitmap();
                        synchronized (TEX_LOCK) {
                            moonWrap = newMoon;
                            sunWrap = newSun;
                            texLoading = false;
                        }
                        final SkyArt target = ref.get();
                        if (target != null) target.postInvalidate();
                    } catch (Throwable ignore) {
                        recycleBmp(newMoon);
                        recycleBmp(newSun);
                        synchronized (TEX_LOCK) { texLoading = false; }
                    }
                }
            });
        }

        private static Bitmap buildMoonWrapBitmap() {
            float[][] mare = {{-17, 33, 17, 0.42f}, {17, 27, 10, 0.40f}, {30, 8, 12, 0.40f}, {58, 17, 7, 0.45f}, {50, -6, 10, 0.36f},
                    {35, -15, 6, 0.34f}, {-15, -20, 10, 0.32f}, {-55, 15, 24, 0.40f}, {0, 57, 9, 0.30f}, {-38, -24, 5, 0.34f},
                    {-30, 52, 12, 0.24f}, {10, 52, 8, 0.22f}, {148, 26, 11, 0.30f}, {-142, -32, 18, 0.28f}};
            int[] px = new int[TW * TH];
            for (int y = 0; y < TH; y++) {
                float lat = 90f - 180f * (y + 0.5f) / TH;
                float latNorm = (y + 0.5f) / TH;
                float cosLat = (float) Math.cos(Math.toRadians(lat));
                int rowOff = y * TW;
                for (int x = 0; x < TW; x++) {
                    float lon = 360f * (x + 0.5f) / TW - 180f;
                    double lonRad = Math.toRadians(lon);
                    float cx = (float) Math.cos(lonRad), sx = (float) Math.sin(lonRad);
                    float v = 0.81f
                            + 0.06f * noise(cx * 3.8f + 5f, sx * 3.8f + latNorm * 8.5f)
                            + 0.04f * noise(cx * 11f + 2f, sx * 11f + latNorm * 24f)
                            + 0.03f * noise(cx * 27f + 7f, sx * 27f + latNorm * 58f);
                    for (float[] m : mare) {
                        float da = lat - m[1];
                        if (Math.abs(da) >= m[2] * 1.6f) continue;
                        float dl = angDiff(lon, m[0]) * cosLat;
                        float dist = (float) Math.sqrt(dl * dl + da * da) / m[2];
                        if (dist < 1.6f) {
                            v -= 1.22f * m[3] * smooth(1.6f - dist) * (0.82f + 0.35f * noise(cx * 7.5f + m[0], sx * 7.5f + latNorm * 16f));
                        }
                    }
                    float tda = lat + 43f;
                    if (Math.abs(tda) < 42f) {
                        float tdl = angDiff(lon, -11f) * cosLat;
                        float td = (float) Math.sqrt(tdl * tdl + tda * tda);
                        if (td < 3.2f) v += 0.17f;
                        else if (td < 42f) {
                            double ang = Math.atan2(tda, tdl);
                            v += 0.08f * Math.max(0f, (float) Math.cos(ang * 9.0)) * (1f - td / 42f);
                        }
                    }
                    float cda = lat - 10f;
                    if (Math.abs(cda) < 22f) {
                        float cdl = angDiff(lon, -20f) * cosLat;
                        float cd = (float) Math.sqrt(cdl * cdl + cda * cda);
                        if (cd < 2.2f) v += 0.12f;
                        else if (cd < 22f) {
                            double ang = Math.atan2(cda, cdl);
                            v += 0.05f * Math.max(0f, (float) Math.cos(ang * 7.0)) * (1f - cd / 22f);
                        }
                    }
                    float u = Math.max(0.18f, Math.min(1f, Math.round(v * 255) / 255f));
                    int r, gr, b;
                    if (u < 0.52f) {
                        float k = Math.max(0f, (u - 0.18f) / 0.34f);
                        r = Math.round(62 + k * (162 - 62));
                        gr = Math.round(61 + k * (160 - 61));
                        b = Math.round(60 + k * (156 - 60));
                    } else {
                        float k = (u - 0.52f) / 0.48f;
                        r = Math.round(162 + k * (246 - 162));
                        gr = Math.round(160 + k * (244 - 160));
                        b = Math.round(156 + k * (238 - 156));
                    }
                    px[rowOff + x] = (0xff << 24) | (r << 16) | (gr << 8) | b;
                }
            }
            Bitmap bw = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
            bw.setPixels(px, 0, TW, 0, 0, TW, TH);
            Canvas mc = new Canvas(bw);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            RectF crOval = new RectF();
            java.util.Random rn = new java.util.Random(11);
            for (int i = 0; i < 820; i++) {
                float gx = rn.nextFloat() * TW, gy = rn.nextFloat() * TH;
                float gr = TH * (0.0035f + 0.0095f * rn.nextFloat());
                boolean dark = rn.nextInt(3) != 0;
                q.setColor(dark ? ((30 + rn.nextInt(52)) << 24) | 0x2b2926 : ((38 + rn.nextInt(48)) << 24) | 0xf7f6f0);
                mc.drawCircle(gx, gy, gr, q);
                if (gx < gr * 1.5f) mc.drawCircle(gx + TW, gy, gr, q);
                else if (gx > TW - gr * 1.5f) mc.drawCircle(gx - TW, gy, gr, q);
            }
            for (int i = 0; i < 92; i++) {
                float lon = rn.nextFloat() * 360f - 180f;
                float lat = rn.nextFloat() * 140f - 70f;
                float kx = ((lon + 180f) / 360f) * TW;
                float ky = ((90f - lat) / 180f) * TH;
                float kr = TH * (0.013f + 0.032f * rn.nextFloat());
                float rx = kr / Math.max(0.35f, (float) Math.cos(Math.toRadians(lat)));
                for (int rep = -1; rep <= 1; rep++) {
                    float cx = kx + rep * TW;
                    if (cx + rx < 0 || cx - rx > TW) continue;
                    q.setStyle(Paint.Style.FILL);
                    q.setColor(0x6443403b);
                    crOval.set(cx - rx, ky - kr, cx + rx, ky + kr);
                    mc.drawOval(crOval, q);
                    q.setColor(0x4c211f1c);
                    crOval.set(cx - rx * 0.72f, ky - kr * 0.72f, cx + rx * 0.88f, ky + kr * 0.88f);
                    mc.drawOval(crOval, q);
                    q.setStyle(Paint.Style.STROKE);
                    q.setStrokeWidth(Math.max(0.8f, kr * 0.22f));
                    q.setColor(0x88f5f4ee);
                    crOval.set(cx - rx, ky - kr, cx + rx, ky + kr);
                    mc.drawArc(crOval, 195, 125, false, q);
                }
            }
            float tx = (169f / 360f) * TW, ty = (133f / 180f) * TH;
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(Math.max(0.9f, TH * 0.007f));
            q.setColor(0x3af8f7f0);
            for (int i = 0; i < 12; i++) {
                double a1 = i * Math.PI / 6.0 + 0.2;
                mc.drawLine(tx, ty, tx + (float) Math.cos(a1) * TH * 0.24f, ty + (float) Math.sin(a1) * TH * 0.18f, q);
            }
            q.setStyle(Paint.Style.FILL);
            q.setColor(0xd0f8f7f0);
            mc.drawCircle(tx, ty, TH * 0.015f, q);
            return bw;
        }

        private static Bitmap buildSunWrapBitmap() {
            int[] px = new int[TW * TH];
            for (int y = 0; y < TH; y++) {
                float latNorm = (y + 0.5f) / TH;
                int rowOff = y * TW;
                for (int x = 0; x < TW; x++) {
                    float lon = 360f * (x + 0.5f) / TW - 180f;
                    double lonRad = Math.toRadians(lon);
                    float cx = (float) Math.cos(lonRad), sx = (float) Math.sin(lonRad);
                    // Organic glowing solar photosphere convection cells & bright magnetic filaments (zero dark eyeball spots)
                    float wave = 0.08f * noise(cx * 7f + 2.1f, sx * 7f + latNorm * 14f)
                            + 0.08f * noise(cx * 22f + 1.3f, sx * 22f + latNorm * 46f)
                            + 0.06f * noise(cx * 52f + 4.1f, sx * 52f + latNorm * 110f);
                    float v = 0.84f + wave;
                    float u = Math.max(0.45f, Math.min(1f, v));
                    int r, gr, b;
                    if (u < 0.55f) {
                        float k = (u - 0.10f) / 0.45f;
                        r = Math.round(165 + k * (242 - 165));
                        gr = Math.round(48 + k * (126 - 48));
                        b = Math.round(8 + k * (18 - 8));
                    } else {
                        float k = (u - 0.55f) / 0.45f;
                        r = Math.round(242 + k * (255 - 242));
                        gr = Math.round(126 + k * (242 - 126));
                        b = Math.round(18 + k * (152 - 18));
                    }
                    px[rowOff + x] = (0xff << 24) | (r << 16) | (gr << 8) | b;
                }
            }
            Bitmap bw = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
            bw.setPixels(px, 0, TW, 0, 0, TW, TH);
            return bw;
        }

        // ---- night stars, GPU spheres, pre-cached cumulus stamps, rain -------------------------------------

        private void stars(Canvas c, float w, float h, float t) {
            p.setStyle(Paint.Style.FILL);
            float yMax = Math.max(1f, h - 22 * d);
            for (int i = 0; i < STAR_N; i++) {
                float x = STAR_X[i] * w, y = STAR_Y[i] * yMax, sz = STAR_SZ[i] * d;
                float pulse = 0.5f + 0.5f * (float) Math.sin(t * STAR_SPD[i] + STAR_PHS[i]);
                float tw = 0.25f + 0.75f * pulse * pulse;
                if (x < w * 0.48f && y < h * 0.62f) continue;                    // keep left temp/city text spotless
                int baseR = (i % 5 == 0) ? 186 : 255;
                int baseG = (i % 5 == 0) ? 230 : (i % 3 == 0 ? 247 : 255);
                int baseB = (i % 3 == 0) ? 214 : 255;
                if (pulse > 0.65f) {
                    p.setColor(Color.argb((int) (65 * tw), baseR, baseG, baseB));
                    c.drawCircle(x, y, sz * 2.3f, p);
                }
                p.setColor(Color.argb((int) (245 * tw), baseR, baseG, baseB));
                c.drawCircle(x, y, sz * (0.85f + 0.35f * pulse), p);
                if (i % 5 == 0 || pulse > 0.80f) {
                    float arm = sz * (2.5f + 1.3f * pulse);
                    p.setStrokeWidth(0.7f * d);
                    p.setColor(Color.argb((int) (185 * tw), baseR, baseG, baseB));
                    c.drawLine(x - arm, y, x + arm, y, p);
                    c.drawLine(x, y - arm, x, y + arm, p);
                }
            }
        }

        private static float angDiff(float a, float b) {
            float d = a - b;
            while (d > 180) d -= 360;
            while (d < -180) d += 360;
            return d;
        }

        private static float smooth(float x) { x = Math.min(1f, Math.max(0f, x)); return x * x * (3 - 2 * x); }

        private static float noise(float x, float y) {
            int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
            float xf = x - xi, yf = y - yi, u = xf * xf * (3 - 2 * xf), v = yf * yf * (3 - 2 * yf);
            float a = hash(xi, yi), b = hash(xi + 1, yi), c = hash(xi, yi + 1), dd = hash(xi + 1, yi + 1);
            return (a + (b - a) * u) + ((c + (dd - c) * u) - (a + (b - a) * u)) * v;
        }

        private static float hash(int x, int y) {
            int h = x * 374761393 + y * 668265263;
            h = (h ^ (h >>> 13)) * 1274126177;
            return ((h ^ (h >>> 16)) & 0xFFFF) / 32767.5f - 1f;
        }

        private void ensureSphereVerts(float cx, float cy, float rad) {
            if (Math.abs(cx - lastSphereCx) <= 0.2f && Math.abs(cy - lastSphereCy) <= 0.2f && Math.abs(rad - lastSphereR) <= 0.2f) {
                return;
            }
            lastSphereCx = cx; lastSphereCy = cy; lastSphereR = rad;
            for (int k = 0; k < VERTS_LEN; k += 2) {
                sphereVerts[k] = cx + UNIT_XY[k] * rad;
                sphereVerts[k + 1] = cy + UNIT_XY[k + 1] * rad;
            }
        }

        /** Shared GPU sphere renderer: rotating seamless BitmapShader on Canvas.drawVertices, with radial fallback until ready. */
        private void drawSphereDisc(Canvas c, float cx, float cy, float rad, float phase,
                Bitmap wrap, boolean isMoon, Shader fallbackSh) {
            ensureSphereVerts(cx, cy, rad);
            BitmapShader sh = null;
            if (wrap != null && !wrap.isRecycled()) {
                if (isMoon) {
                    if (moonBmpSh == null || boundMoonWrap != wrap) {
                        boundMoonWrap = wrap;
                        moonBmpSh = new BitmapShader(wrap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
                    }
                    sh = moonBmpSh;
                } else {
                    if (sunBmpSh == null || boundSunWrap != wrap) {
                        boundSunWrap = wrap;
                        sunBmpSh = new BitmapShader(wrap, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
                    }
                    sh = sunBmpSh;
                }
            } else {
                if (isMoon) { moonBmpSh = null; boundMoonWrap = null; }
                else { sunBmpSh = null; boundSunWrap = null; }
            }
            if (sh != null && (wrap == null || !wrap.isRecycled())) {
                float u0 = phase * TW;
                sphereMtx.setTranslate(-u0, 0f);
                sh.setLocalMatrix(sphereMtx);
                moonP.setShader(sh);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, VERTS_LEN, sphereVerts, 0, SPHERE_TEX, 0,
                        null, 0, SPHERE_IDX, 0, SPHERE_IDX.length, moonP);
                moonP.setShader(null);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setShader(fallbackSh);
                c.drawCircle(cx, cy, rad, p);
                p.setShader(null);
            }
        }

        /** Glowing Sun with organic rotating tapered plasma corona flares (zero thin lines) and rotating granulation sphere. */
        private void menuSun(Canvas c, float cx, float cy, float s, float t) {
            if (Math.abs(cx - lastSunMx) > 0.2f || Math.abs(cy - lastSunMy) > 0.2f || Math.abs(s - lastSunR) > 0.2f || sunHaloSh == null) {
                lastSunMx = cx; lastSunMy = cy; lastSunR = s;
                sunHaloSh = new RadialGradient(cx, cy, s * 2.25f,
                        new int[] {0x78FFE27A, 0x34FFB347, 0x00FF9800}, new float[] {0f, 0.50f, 1f}, Shader.TileMode.CLAMP);
                sunCoronaSh = new RadialGradient(cx, cy, s * 1.65f,
                        new int[] {0xCCFFF2B2, 0x77FFB74D, 0x00FF8F00}, new float[] {0.42f, 0.72f, 1f}, Shader.TileMode.CLAMP);
                sunShadeSh = new RadialGradient(cx - s * 0.24f, cy - s * 0.26f, s * 1.18f,
                        new int[] {0x22FFFFFF, 0x00000000, 0x389A3412}, new float[] {0f, 0.62f, 1f}, Shader.TileMode.CLAMP);
                sunFallSh = new RadialGradient(cx - s * 0.28f, cy - s * 0.30f, s * 1.30f,
                        new int[] {0xFFFFFEF5, 0xFFFFE88A, 0xFFFFC038, 0xFFF08A1C, 0xFFC2410C},
                        new float[] {0f, 0.25f, 0.55f, 0.85f, 1f}, Shader.TileMode.CLAMP);
            }
            float breathe = 1f + 0.05f * (float) Math.sin(t * 1.4f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(sunHaloSh);
            c.save();
            c.scale(breathe, breathe, cx, cy);
            c.drawCircle(cx, cy, s * 2.25f, p);
            c.restore();

            // Smooth rotating tapered plasma corona petals (no stick lines)
            p.setShader(sunCoronaSh);
            float baseAng = t * 0.22f;
            float baseR = s * 0.94f;
            for (int i = 0; i < 10; i++) {
                double a = baseAng + i * (Math.PI * 2.0 / 10.0);
                float tipLen = s * ((i % 2 == 0 ? 1.56f : 1.36f) + 0.11f * (float) Math.sin(t * 1.9f + i * 1.3f));
                double spread = (i % 2 == 0) ? 0.22 : 0.17;
                float x1 = cx + (float) Math.cos(a - spread) * baseR, y1 = cy + (float) Math.sin(a - spread) * baseR;
                float x2 = cx + (float) Math.cos(a + spread) * baseR, y2 = cy + (float) Math.sin(a + spread) * baseR;
                float tx = cx + (float) Math.cos(a) * tipLen, ty = cy + (float) Math.sin(a) * tipLen;
                float ctrlR = s * 1.18f;
                float c1x = cx + (float) Math.cos(a - spread * 0.38) * ctrlR, c1y = cy + (float) Math.sin(a - spread * 0.38) * ctrlR;
                float c2x = cx + (float) Math.cos(a + spread * 0.38) * ctrlR, c2y = cy + (float) Math.sin(a + spread * 0.38) * ctrlR;
                coronaPath.reset();
                coronaPath.moveTo(x1, y1);
                coronaPath.quadTo(c1x, c1y, tx, ty);
                coronaPath.quadTo(c2x, c2y, x2, y2);
                coronaPath.close();
                c.drawPath(coronaPath, p);
            }
            p.setShader(null);

            ensureTexturesAsync(this);
            float phase = 0.20f - ((t * 0.045f) % 1f);
            if (phase < 0f) phase += 1f;
            drawSphereDisc(c, cx, cy, s, phase, sunWrap, false, sunFallSh);

            p.setStyle(Paint.Style.FILL);
            p.setShader(sunShadeSh);
            c.drawCircle(cx, cy, s, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 0.9f * d));
            p.setColor(0x66FFF3C4);
            c.drawCircle(cx, cy, s, p);
            p.setStyle(Paint.Style.FILL);
        }

        /** Realistic silver-ash-ivory rotating 3D Moon with cool silvery-blue corona and light edge vignette. */
        private void menuMoon(Canvas c, float cx, float cy, float rad, float t) {
            if (Math.abs(cx - lastOuterMx) > 0.2f || Math.abs(cy - lastOuterMy) > 0.2f || Math.abs(rad - lastOuterR) > 0.2f || moonGlowSh == null) {
                lastOuterMx = cx; lastOuterMy = cy; lastOuterR = rad;
                moonOuterSh = new RadialGradient(cx, cy, rad * 1.52f,
                        new int[] {0x42CFE0FF, 0x1A9DB4E6, 0x009DB4E6}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
                moonGlowSh = new RadialGradient(cx, cy, rad * 1.28f,
                        new int[] {0x55CFE0FF, 0x229DB4E6, 0x009DB4E6}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
                moonShade1Sh = new RadialGradient(cx - rad * 0.34f, cy - rad * 0.36f, rad * 1.54f,
                        new int[] {0x22FFFFFF, 0x00000000, 0x1E0A1020, 0x44040812}, new float[] {0f, 0.52f, 0.80f, 1f}, Shader.TileMode.CLAMP);
                moonShade2Sh = new RadialGradient(cx + rad * 0.82f, cy + rad * 0.82f, rad * 1.45f,
                        0x2C040812, 0x00040812, Shader.TileMode.CLAMP);
                moonHiSh = new RadialGradient(cx - rad * 0.34f, cy - rad * 0.34f, rad * 0.58f,
                        new int[] {0x28FFFFFF, 0x10CFE0FF, 0x00FFFFFF}, new float[] {0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
                moonFallSh = new RadialGradient(cx - rad * 0.26f, cy - rad * 0.28f, rad * 1.25f,
                        new int[] {0xFFF6F5F0, 0xFFD9D6CD, 0xFFA29E96, 0xFF605D57}, new float[] {0f, 0.48f, 0.80f, 1f}, Shader.TileMode.CLAMP);
            }
            float breathe = 1f + 0.04f * (float) Math.sin(t * 1.1f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(moonOuterSh);
            c.save();
            c.scale(breathe, breathe, cx, cy);
            c.drawCircle(cx, cy, rad * 1.52f, p);
            p.setShader(moonGlowSh);
            c.drawCircle(cx, cy, rad * 1.28f, p);
            c.restore();
            p.setShader(null);

            ensureTexturesAsync(this);
            // West-to-east rotation starting on Near Side maria (phase = 0.25)
            float phase = 0.25f - ((t * 0.06f) % 1f);
            if (phase < 0f) phase += 1f;
            drawSphereDisc(c, cx, cy, rad, phase, moonWrap, true, moonFallSh);

            p.setStyle(Paint.Style.FILL);
            p.setShader(moonShade1Sh);
            c.drawCircle(cx, cy, rad, p);
            p.setShader(moonShade2Sh);
            c.drawCircle(cx, cy, rad, p);
            p.setShader(moonHiSh);
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 0.9f * d));
            p.setColor(0x55CFE0FF);
            c.drawCircle(cx, cy, rad, p);
            p.setStyle(Paint.Style.FILL);
        }

        private Bitmap getCloudBmp(final boolean grey) {
            final float refS = Math.max(20f, 26f * d);
            if (Math.abs(refS - cloudRefS) > 0.5f) {
                cloudRefS = refS;
                recycleBmp(cloudLit); cloudLit = null;
                recycleBmp(cloudGrey); cloudGrey = null;
                cloudLitLoading = false;
                cloudGreyLoading = false;
            }
            Bitmap bm = grey ? cloudGrey : cloudLit;
            if (bm != null && !bm.isRecycled()) return bm;
            boolean already = grey ? cloudGreyLoading : cloudLitLoading;
            if (!already) {
                if (grey) cloudGreyLoading = true; else cloudLitLoading = true;
                final java.lang.ref.WeakReference<SkyArt> ref = new java.lang.ref.WeakReference<SkyArt>(this);
                TEX_POOL.execute(new Runnable() {
                    @Override public void run() {
                        Bitmap built = null;
                        try {
                            int bw = Math.max(24, Math.round(refS * 2.9f)), bh = Math.max(16, Math.round(refS * 1.9f));
                            built = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                            Canvas cc = new Canvas(built);
                            ClaudeWeather.drawCloudRaw(cc, bw * 0.5f, bh * 0.55f, refS, grey ? 0xFF8C97AE : 0xFFFFFFFF);
                        } catch (Throwable ignore) {
                            recycleBmp(built);
                            built = null;
                        }
                        final Bitmap ready = built;
                        final SkyArt target = ref.get();
                        if (target == null) {
                            recycleBmp(ready);
                            return;
                        }
                        target.post(new Runnable() {
                            @Override public void run() {
                                if (grey) cloudGreyLoading = false; else cloudLitLoading = false;
                                if (ready != null && !ready.isRecycled()) {
                                    if (Math.abs(refS - cloudRefS) > 0.5f) {
                                        recycleBmp(ready);
                                        return;
                                    }
                                    if (grey) { recycleBmp(cloudGrey); cloudGrey = ready; }
                                    else { recycleBmp(cloudLit); cloudLit = ready; }
                                    if (target.isAttachedToWindow()) target.invalidate();
                                }
                            }
                        });
                    }
                });
            }
            return null;
        }

        /** Soft 3D cumulus stamp with distance-based alpha fade so zero saveLayer/DST_IN offscreen passes are needed. */
        private void cloud(Canvas c, float x, float y, float s, float w, float h, int alpha, boolean grey) {
            float leftFade = smooth((x - w * 0.28f) / Math.max(1f, w * 0.24f));
            float rightFade = smooth((w + s * 0.45f - x) / Math.max(1f, s * 1.15f));
            float botFade = smooth(((h - 14f * d) - y) / Math.max(1f, 20f * d));
            int a = Math.round(alpha * leftFade * rightFade * botFade);
            if (a <= 2) return;
            Bitmap bm = getCloudBmp(grey);
            if (bm == null || bm.isRecycled()) {
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor((Math.min(255, Math.round(a * 0.85f)) << 24) | (grey ? 0x8C97AE : 0xFFFFFF));
                c.drawCircle(x - s * 0.48f, y + s * 0.12f, s * 0.42f, p);
                c.drawCircle(x, y - s * 0.08f, s * 0.56f, p);
                c.drawCircle(x + s * 0.52f, y + s * 0.14f, s * 0.40f, p);
                return;
            }
            float k = s / cloudRefS;
            float dw = bm.getWidth() * k, dh = bm.getHeight() * k;
            float left = x - dw * 0.5f, top = y - dh * 0.55f;
            cloudDstF.set(left, top, left + dw, top + dh);
            moonP.setAlpha(Math.min(255, a));
            c.drawBitmap(bm, null, cloudDstF, moonP);
            moonP.setAlpha(255);
        }

        private void drawSky(Canvas c, float t) {
            float w = getWidth(), h = getHeight();
            boolean rain = (code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95;
            boolean grey = rain || code == 3 || code == 45 || code == 48;
            // Right hero zone sized cleanly without touching left temp/city text
            float rightW = Math.min(w * 0.45f, h * 0.94f);
            float mx = w - rightW * 0.48f - 4 * d;
            float my = h * 0.48f;
            float mr = Math.max(25f * d, Math.min(44f * d, Math.min(h * 0.43f, rightW * 0.46f)));
            float sr = Math.max(18f * d, Math.min(32f * d, Math.min(h * 0.31f, rightW * 0.34f)));

            if (day) {
                menuSun(c, mx, my, sr, t);
            } else {
                stars(c, w, h, t);
                if (!grey && !rain) {
                    float[][] clN = {{0.22f, 0.20f, 11f, 52}, {0.68f, 0.16f, 7f, 44}};
                    for (int i = 0; i < 2; i++) {
                        float s = h * clN[i][1], span = w * 0.78f + s * 2.2f;
                        float x = w * 0.26f + ((clN[i][0] * span + t * clN[i][2] * d) % span) - s * 0.8f;
                        float y = h * (0.48f + 0.15f * i) + (float) Math.sin(t * 0.5 + i) * 2 * d;
                        cloud(c, x, y, s, w, h, (int) clN[i][3], true);
                    }
                    menuMoon(c, mx, my, mr, t);
                    return;
                }
                menuMoon(c, mx, my, mr, t);
            }

            float[][] cl = {{0.18f, 0.24f, 13f, 115}, {0.58f, 0.19f, 9f, 95}, {0.78f, 0.28f, 16f, 125}, {0.06f, 0.17f, 7f, 82}};
            boolean heavy = rain || code >= 3;
            int n = heavy ? 4 : (code >= 1 ? 3 : 2);
            for (int i = 0; i < n; i++) {
                float s = h * cl[i][1], span = w * 0.78f + s * 2.2f;
                float x = w * 0.26f + ((cl[i][0] * span + t * cl[i][2] * d) % span) - s * 0.8f;
                float y = (heavy ? h * (0.28f + 0.08f * i) : h * (0.38f + 0.14f * i)) + (float) Math.sin(t * 0.5 + i) * 2 * d;
                int al = heavy ? 175 : (code == 0 ? 78 : (int) cl[i][3]);
                cloud(c, x, y, heavy ? s * 1.15f : s, w, h, al, grey || !day);
            }
            if (rain) {
                float top = h * 0.34f, bottom = h - 22 * d, fall = Math.max(1f, bottom - top);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < RAIN_N; i++) {
                    float x0 = w * RAIN_X[i], speed = RAIN_SPD[i] * d, len = RAIN_LEN[i] * d;
                    float y = top + ((t * speed + RAIN_PH[i] * fall) % fall);
                    float x = x0 - (y - top) * 0.18f;
                    int al = RAIN_AL[i];
                    float radW = RAIN_SW[i] * d * 0.9f;
                    float tx = x + len * 0.18f, ty = y - len;
                    rainPath.reset();
                    rainPath.moveTo(tx, ty);
                    rainPath.quadTo(x - radW * 1.15f, y - len * 0.25f, x, y + radW * 0.6f);
                    rainPath.quadTo(x + radW * 1.15f, y - len * 0.25f, tx, ty);
                    rainPath.close();
                    p.setColor(Color.argb(al, 186, 230, 253));
                    c.drawPath(rainPath, p);
                    p.setColor(Color.argb(Math.min(255, al + 45), 240, 249, 255));
                    c.drawCircle(x - radW * 0.22f, y - radW * 0.35f, radW * 0.38f, p);
                    if (y > bottom - 3.5f * d) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Math.max(0.7f, 0.7f * d));
                        p.setColor(Color.argb(al / 2, 220, 238, 255));
                        rainOval.set(x - 2.6f * d, bottom - 1.5f * d, x + 2.6f * d, bottom + 0.6f * d);
                        c.drawOval(rainOval, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
            }
        }
    }
    /** Glass finish for the top pills: subtle bevel depth, soft jewel rim and restrained corner accents (no milky white haze). */
    static final class Corners extends Drawable {
        private final float rx, d;
        private final Paint cp = new Paint(Paint.ANTI_ALIAS_FLAG), gp = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path body = new Path();
        private static final int[] RIM_COLS = {0xB8FFFFFF, 0x55E0F2FE, 0x99FFFFFF};
        private static final float[] RIM_STOPS = {0f, 0.50f, 1f};
        private LinearGradient shBot, shRim;
        private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;
        private float rr;
        Corners(float rx, float d) {
            this.rx = rx; this.d = d;
            cp.setStyle(Paint.Style.STROKE); cp.setStrokeCap(Paint.Cap.ROUND); cp.setStrokeWidth(1.2f); cp.setColor(0x5567E8F9);
            gp.setStyle(Paint.Style.STROKE); gp.setStrokeCap(Paint.Cap.ROUND); gp.setStrokeWidth(2.2f); gp.setColor(0x1E38BDF8);
        }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int bw = b.width(), bh = b.height();
            if (bw <= 0 || bh <= 0) return;
            if (bw != lastW || bh != lastH || b.left != lastL || b.top != lastT || shBot == null) {
                lastL = b.left; lastT = b.top; lastW = bw; lastH = bh;
                float in = 1.5f * d;
                rr = rx - in;
                r.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
                body.reset();
                body.addRoundRect(r, rr, rr, Path.Direction.CW);
                shBot = new LinearGradient(0, r.bottom - r.height() * 0.30f, 0, r.bottom, 0x00000000, 0x22000000, Shader.TileMode.CLAMP);
                shRim = new LinearGradient(0, r.top, 0, r.bottom, RIM_COLS, RIM_STOPS, Shader.TileMode.CLAMP);
            }
            c.save();
            c.clipPath(body);
            fp.setStyle(Paint.Style.FILL);
            fp.setShader(shBot);   // clean bottom glass depth (zero white top fog)
            c.drawRect(r.left, r.bottom - r.height() * 0.30f, r.right, r.bottom, fp);
            fp.setShader(null);
            c.restore();
            fp.setStyle(Paint.Style.STROKE);
            fp.setStrokeWidth(Math.max(1.5f, 1.8f * d));
            fp.setShader(shRim);
            c.drawRoundRect(r, rr, rr, fp);
            fp.setShader(null);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Subtle still depth sheen across a pill (no milky white band). */
    static final class Flash extends Drawable {
        private final View host;
        private final int index;
        private final float rad;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private Shader sheen;
        private Rect last;

        Flash(View host, int index, float rad) { this.host = host; this.index = index; this.rad = rad; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (sheen == null || !b.equals(last)) {
                last = new Rect(b);
                rf.set(b);
                float w = b.width(), h = b.height();
                sheen = new LinearGradient(b.left, b.top, b.left + w * 0.6f, b.top + h, new int[] {0x0038BDF8, 0x0E38BDF8, 0x0038BDF8},
                        new float[] {0.35f, 0.5f, 0.65f}, Shader.TileMode.CLAMP);
            }
            p.setShader(sheen);
            c.drawRoundRect(rf, rad, rad, p);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Behind the apps and the pills: rings of light pulse out from the middle card like waves through space, and two
     * slow ribbons of light flow across the screen. Soft and transparent, it stops while an app is in front.
     */
    static final class WaveField extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path ribbon = new Path();
        private final float d, cyShare;
        private final long t0 = SystemClock.uptimeMillis();

        WaveField(Context c, float d, float cyShare) { super(c); this.d = d; this.cyShare = cyShare; }

        int color = 0xFFFF5C8A;                                            // follows the selected app (setTint)

        @Override protected void onDraw(Canvas c) {
            // the S.TV radio look: pulse rings, a circular equaliser round the middle card and sound waves across the screen
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h * cyShare, t = (SystemClock.uptimeMillis() - t0) / 1000f;
            float base = ClaudePills.CARD_H_DP * 1.14f / 2f * d * 1.02f;
            int c2 = mix(color, 0xFFFFFFFF, 0.35f);
            float energy = 0.75f;
            p.setStyle(Paint.Style.STROKE);
            p.setShader(null);
            for (int k = 0; k < 4; k++) {                                  // pulse rings going out
                float ph = ((t * 0.08f) + k / 4f) % 1f;
                p.setStrokeWidth(Math.max(1.5f * d, 4 * d * (1 - ph)));
                p.setColor(((int) (130 * (1 - ph) * energy + 15) << 24) | (c2 & 0xFFFFFF));
                c.drawCircle(cx, cy, base * (1.15f + ph * 1.5f), p);
            }
            p.setStrokeCap(Paint.Cap.ROUND);
            int bars = 48;                                                 // circular equaliser
            float r0 = base * 1.04f;
            for (int i = 0; i < bars; i++) {
                double ang = i * Math.PI * 2 / bars;
                float v = (float) (0.2 + 0.8 * Math.abs(Math.sin(t * 0.6 + i * 0.47) * Math.cos(t * 0.35 + i * 0.13)));
                float len = base * (0.05f + 0.22f * v * energy);
                p.setStrokeWidth(3 * d);
                p.setColor(i % 2 == 0 ? (0xCC << 24) | (color & 0xFFFFFF) : (0xAA << 24) | (c2 & 0xFFFFFF));
                c.drawLine(cx + (float) Math.cos(ang) * r0, cy + (float) Math.sin(ang) * r0,
                        cx + (float) Math.cos(ang) * (r0 + len), cy + (float) Math.sin(ang) * (r0 + len), p);
            }
            for (int k = 0; k < 3; k++) {                                  // sound waves sweeping across
                ribbon.reset();
                float yb = h * (0.80f + k * 0.045f), amp = h * 0.03f * energy * (1 - k * 0.25f) + h * 0.004f;
                ribbon.moveTo(0, yb);
                for (float x = 0; x <= w; x += 20 * d) ribbon.lineTo(x, yb + (float) (Math.sin(x / (w / (5 + k)) * Math.PI * 2 - t * (0.4 + k * 0.15)) * amp));
                p.setStrokeWidth(2 * d);
                p.setColor(((90 - k * 22) << 24) | ((k % 2 == 0 ? color : c2) & 0xFFFFFF));
                c.drawPath(ribbon, p);
            }
            if (live && isAttachedToWindow()) postInvalidateDelayed(WAVE_MS);
        }
    }
    /** Position dots under the row (up to 13 shown, the selected one long and bright). */
    static final class Dots extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private int pos, count;

        Dots(Context c, float d) { super(c); this.d = d; }

        void set(int pos, int count) { this.pos = pos; this.count = count; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            int n = Math.min(count, 13);
            if (n <= 0) return;
            int sel = count <= 13 ? pos : Math.round(pos * (n - 1f) / Math.max(1, count - 1));
            float gap = 14 * d, r = 3.2f * d, total = (n - 1) * gap + 14 * d;
            float x = (getWidth() - total) / 2f, y = getHeight() / 2f;
            for (int i = 0; i < n; i++) {
                if (i == sel) {
                    p.setShader(new LinearGradient(x - r, 0, x + 14 * d, 0, 0xFFFFE15A, 0xFFFF4F8B, Shader.TileMode.CLAMP));
                    c.drawRoundRect(x - r, y - r, x + 14 * d - r, y + r, r, r, p);
                    p.setShader(null);
                    x += 14 * d;
                } else {
                    p.setColor(0x77FFFFFF);
                    c.drawCircle(x, y, r, p);
                    x += gap;
                }
            }
        }
    }

    /**
     * Music cover: a glossy 3D rounded tile with the album art (or a rose-to-amber gradient and a note), lifted on a soft
     * glow; while music plays a coloured halo turns around it.
     */
    static final class Disc extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private Bitmap art;
        private boolean spin;
        private float angle;

        Disc(Context c, float d) { super(c); this.d = d; }

        void set(Bitmap b, boolean playing) {
            boolean was = spin;
            art = b;
            spin = playing;
            if (playing != was || b != null) invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
            float half = Math.min(w, h) / 2 - 8 * d, rad = 16 * d;
            RectF box = new RectF(cx - half, cy - half, cx + half, cy + half);
            // turning halo
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5 * d);
            c.save();
            c.rotate(angle, cx, cy);
            p.setShader(new SweepGradient(cx, cy, new int[] {0x00FF3D7F, 0xFFFF3D7F, 0xFFFFB13D, 0x00FFB13D, 0x00FF3D7F}, null));
            p.setAlpha(spin ? 255 : 0);
            if (spin) c.drawRoundRect(new RectF(box.left - 4 * d, box.top - 4 * d, box.right + 4 * d, box.bottom + 4 * d), rad + 4 * d, rad + 4 * d, p);
            c.restore();
            p.setAlpha(255);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            // the tile
            if (art != null && !art.isRecycled()) {
                BitmapShader bs = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                float s = box.width() / Math.min(art.getWidth(), art.getHeight());
                m.setScale(s, s);
                m.postTranslate(cx - art.getWidth() * s / 2, cy - art.getHeight() * s / 2);
                bs.setLocalMatrix(m);
                p.setShader(bs);
            } else {
                p.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom, new int[] {0xFFFFE082, 0xFFFFA000, 0xFFE65100}, null, Shader.TileMode.CLAMP));
            }
            c.drawRoundRect(box, rad, rad, p);
            p.setShader(null);
            if (art == null || art.isRecycled()) {
                p.setColor(Color.WHITE);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(box.height() * 0.55f);
                p.setShadowLayer(4 * d, 0, 2 * d, 0x66000000);
                c.drawText("♪", cx, cy + box.height() * 0.2f, p);
                p.clearShadowLayer();
            }
            p.setShader(new LinearGradient(0, box.top, 0, cy, 0x16FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));    // subtle bevel
            c.drawRoundRect(new RectF(box.left + 3 * d, box.top + 2 * d, box.right - 3 * d, cy), rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * d);
            p.setColor(0x4438BDF8);
            c.drawRoundRect(box, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
            if (spin) {
                angle = (angle + 0.85f) % 360;
                if (isAttachedToWindow() && live && ClaudeLife.visible && !ClaudeSet.showing()) postInvalidateOnAnimation();
            }
        }
    }
    /** Waveform bars that dance while music plays and rest when it is paused. */
    static final class Wave extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        boolean playing;
        private final long t0 = SystemClock.uptimeMillis();

        Wave(Context c, float d) { super(c); this.d = d; }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), t = (SystemClock.uptimeMillis() - t0) / 1000f;
            int n = Math.max(8, (int) (w / (5 * d)));
            float bw = w / n;
            for (int i = 0; i < n; i++) {
                double k = playing ? Math.abs(Math.sin(t * 5 + i * 0.7) * Math.cos(t * 2.3 + i * 0.31)) : 0.12 + 0.08 * Math.sin(i * 0.9);
                float bh = (float) (h * (0.15 + 0.85 * k));
                p.setColor(i < n * 0.35f ? 0xFFFFE082 : 0x88FFFFFF);
                c.drawRoundRect(i * bw + bw * 0.25f, (h - bh) / 2, i * bw + bw * 0.75f, (h + bh) / 2, bw * 0.25f, bw * 0.25f, p);
            }
            if (isAttachedToWindow() && live) postInvalidateDelayed(playing ? 100 : 1000);
        }
    }

    /** Neon frame for the focused card: a thick violet / blue / orange rim with a wide soft glow around it. */
    static final class NeonFrame extends Drawable {
        private static final int[] COLS = {0xFF22D3EE, 0xFFFACC15, 0xFFFF4FA3, 0xFFA855F7, 0xFF22D3EE};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rr = new RectF();
        private final float rad, d;
        private SweepGradient sweep;
        private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;

        private int level = 255;

        NeonFrame(float rad, float d) { this.rad = rad; this.d = d; }

        /** 0..255: the ring fades in and out smoothly as the card nears the middle (no pop). */
        void setGlow(int v) { v = Math.max(0, Math.min(255, v)); if (v != level) { level = v; invalidateSelf(); } }

        @Override public void draw(Canvas c) {
            if (level <= 0) return;
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (w != lastW || h != lastH || b.left != lastL || b.top != lastT || sweep == null) {
                lastL = b.left; lastT = b.top; lastW = w; lastH = h;
                rr.set(b.left + 2.5f * d, b.top + 2.5f * d, b.right - 2.5f * d, b.bottom - 2.5f * d);
                sweep = new SweepGradient(b.exactCenterX(), b.exactCenterY(), COLS, null);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setShader(sweep);
            for (int i = 3; i >= 1; i--) {                         // slim neon glow: thin, precise strokes (owner: wheel frame was too thick)
                p.setAlpha(level * 20 * (4 - i) / 255);
                p.setStrokeWidth((0.7f + i * 0.75f) * d);
                c.drawRoundRect(rr, rad, rad, p);
            }
            p.setAlpha(level);
            p.setStrokeWidth(1.2f * d);
            c.drawRoundRect(rr, rad, rad, p);
            p.setShader(null);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}