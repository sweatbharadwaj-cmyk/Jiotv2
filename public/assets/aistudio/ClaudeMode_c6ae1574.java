package com.jio.jioplay.jiotvplustwo;







import android.app.Activity;



import android.content.Context;



import android.graphics.Canvas;



import android.graphics.Bitmap;



import android.graphics.LinearGradient;



import android.graphics.Shader;



import android.graphics.Color;



import android.graphics.Paint;



import android.graphics.RectF;



import android.graphics.Typeface;



import android.graphics.drawable.GradientDrawable;



import android.media.AudioAttributes;



import android.media.AudioManager;



import android.media.MediaPlayer;



import android.os.Handler;



import android.os.Looper;



import android.util.DisplayMetrics;



import android.view.Gravity;



import android.view.MotionEvent;



import android.view.KeyEvent;



import android.view.View;



import android.view.ViewGroup;



import android.widget.FrameLayout;



import android.widget.HorizontalScrollView;



import android.widget.ImageView;



import android.widget.LinearLayout;



import android.widget.ScrollView;



import android.widget.TextView;



import android.widget.Toast;







import java.util.ArrayList;



import java.util.LinkedHashMap;



import java.util.List;



import java.util.Map;



import java.util.TreeMap;







/** TV / Radio / Music modes: a full-screen player layer with scrolling round station bubbles. */



public final class ClaudeMode {



    private ClaudeMode() {}







    private static final int[] PAL = {0xffff453a, 0xffff9f0a, 0xff30d158, 0xffff375f, 0xffbf5af2, 0xff34c759, 0xffff6b35, 0xffe0359f};







    public static int cur = -1;                  // 0 TV, 1 radio, 2 music, 3 DD Plus, 4 Git TV



    private static ClaudeVideo.Host videoHost;
    private static ClaudeImPlayer.Host iptvHost;



    private static ImageView wall;
    private static View playCurtain;



    private static long vidToken;

    private static TextView tuneHudV;
    private static View tuneBars;
    private static String pendingUrl = "";
    private static String pendingName = "";



    private static final List<View> overlay = new ArrayList<View>();



    private static boolean overlayOn = true;



    private static final Handler OH = new Handler(Looper.getMainLooper());



    private static Runnable overlayHide;



    private static FrameLayout layer;



    private static boolean tvWasPlaying;







    private static MediaPlayer mp;



    private static boolean playing, paused, ready;



    private static List<String[]> all = new ArrayList<String[]>();



    private static List<String[]> shown = new ArrayList<String[]>();



    private static int idx = -1;



    private static String lang = "Hindi";



    private static String cat = "";              // "" = every category



    private static String nowUrl = "";



    private static TextView nameV, subV, statV;



    private static ImageView playBtn, bigIcon;



    private static LinearLayout bubbles, chips;



    private static HorizontalScrollView bubScroll;



    static Context app;



    // written from the 4 logo threads, read on the UI thread, holds a Bitmap per channel: synchronized and capped (was a plain unbounded HashMap)
    private static final java.util.Map<String, Object[]> theme = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, Object[]>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> e) { return size() > 160; }
    });



    private static int rc;



    private static ImageView wm;



    private static android.os.PowerManager.WakeLock wake;



    private static android.net.wifi.WifiManager.WifiLock wifi;







    // ------------------------------------------------------------------ helpers



    private static float u(Context c) {



        DisplayMetrics m = c.getResources().getDisplayMetrics();



        float w = Math.max(m.widthPixels, m.heightPixels), h = Math.min(m.widthPixels, m.heightPixels);



        // TABLET: the sizes were made for a 1080-pixel-high TV; scale down on compact 720p phones/displays and up on 2K tablets.
        return Math.max(0.65f, h / 1080f);



    }







    private static int s(Context c, float v) {



        return Math.round(v * u(c));



    }







    private static GradientDrawable oval(int color, int stroke, int strokeColor) {



        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {ClaudeX.light(color), color});



        g.setShape(GradientDrawable.OVAL);



        if (stroke > 0) g.setStroke(stroke, strokeColor);



        return g;



    }







    private static TextView text(Context c, String t, float sp, int col, boolean bold) {



        TextView v = new TextView(c);



        v.setText(t);



        v.setTextSize(sp);



        v.setTextColor(col);



        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);



        return v;



    }







    public static int modeColor(int m) {



        return m == 0 ? 0xffff3d71 : m == 1 ? 0xffffa000 : m == 2 ? 0xffe040fb : m == 3 ? 0xffff7a00 : m == 4 ? 0xff00c853 : m == 7 ? 0xffff3d71 : m == 8 ? 0xffe11d48 : m == 9 ? 0xff06b6d4 : m == 10 ? 0xff8b5cf6 : m == 11 ? 0xfff59e0b : m == 12 ? 0xff10b981 : 0xffff9500;



    }







    public static String modeName(int m) {



        return m == 0 ? "TV" : m == 1 ? "Radio & Music" : m == 2 ? "Radio & Music" : m == 3 ? "STV" : m == 4 ? "STV" : m == 7 ? "YT TV" : m == 8 ? "S.Cinema+" : m == 9 ? "Music Player+" : m == 10 ? "Video Player+" : m == 11 ? "S.OTT+" : m == 12 ? "S.Music+" : "IPTV";



    }







    // ----------------------------------------------------------------- TV control



    /** Jio TV's own ExoPlayer (for the single-tap panel). */

    static Object jioPlayer() {

        return exo();

    }



    private static Object exo() {



        try {



            Object f6 = Class.forName("J1.X6").getField("a").get(null);



            if (f6 == null) return null;



            try {



                return f6.getClass().getField("a").get(f6);



            } catch (Throwable e) {



                java.lang.reflect.Field f = f6.getClass().getDeclaredField("a");



                f.setAccessible(true);



                return f.get(f6);



            }



        } catch (Throwable e) {



            return null;



        }



    }







    private static boolean tvPlaying() {



        try {



            Object ex = exo();



            if (ex == null) return false;



            return (Boolean) Class.forName("androidx.media3.common.Player").getMethod("getPlayWhenReady").invoke(ex);



        } catch (Throwable e) {



            return false;



        }



    }







    // weak: a player Jio has released can be garbage-collected (strong lists kept ~10 dead ExoPlayers alive)
    private static final java.util.Set<Object> pausedByUs = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<Object, Boolean>());



    private static boolean watching;
    private static Handler watchH;
    private static Runnable watchRun;

    public static void stopWatchTv() {
        watching = false;
        if (watchH != null && watchRun != null) watchH.removeCallbacks(watchRun);
        watchH = null;
        watchRun = null;
    }







    private static java.util.List<Object> allPlayers() {



        java.util.List<Object> out = new java.util.ArrayList<Object>();



        synchronized (ClaudeX.PLAYERS) {



            for (java.lang.ref.WeakReference<Object> w : ClaudeX.PLAYERS) {



                Object o = w.get();



                if (o != null) out.add(o);



            }



        }



        Object e = exo();



        if (e != null && !out.contains(e)) out.add(e);



        return out;



    }







    private static boolean pwr(Object ex) {



        try {



            return (Boolean) Class.forName("androidx.media3.common.Player").getMethod("getPlayWhenReady").invoke(ex);



        } catch (Throwable e) {



            return false;



        }



    }







    private static void setPwr(Object ex, boolean on) {



        try {



            Class.forName("androidx.media3.common.Player").getMethod("setPlayWhenReady", boolean.class).invoke(ex, on);



        } catch (Throwable ignore) {



        }



    }







    /** Pause every TV player (there can be more than one) and remember which ones were playing. */



    private static void stopPlayer(Object ex) {

        try {

            Class.forName("androidx.media3.common.Player").getMethod("stop").invoke(ex);

            stoppedByUs.add(ex);

        } catch (Throwable ignore) {

        }

    }



    private static void prepareIfStopped(Object ex) {

        if (!stoppedByUs.remove(ex)) return;

        try {

            Class.forName("androidx.media3.common.Player").getMethod("prepare").invoke(ex);

        } catch (Throwable ignore) {

        }

    }



    private static void restoreVolume(Object ex) {
        if (ex == null) return;
        try {
            Class.forName("androidx.media3.common.Player").getMethod("setVolume", float.class).invoke(ex, 1f);
        } catch (Throwable ignore) {}
    }

    private static final java.util.Set<Object> stoppedByUs = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<Object, Boolean>());

    /** Silences every Jio player that is new or has started playing again. Returns true if any player was touched. */
    private static boolean silenceNewPlayers() {
        boolean touched = false;
        for (Object ex : allPlayers()) {
            if (ClaudeVideo.isOwn(ex) || ClaudeImPlayer.isOwn(ex)) continue;
            if (stoppedByUs.contains(ex) && !pwr(ex)) continue;     // already quiet: nothing to do (was re-stopped every 800ms)
            pausedByUs.add(ex);
            setPwr(ex, false);
            stopPlayer(ex);
            try {
                Class.forName("androidx.media3.common.Player").getMethod("setVolume", float.class).invoke(ex, 0f);
            } catch (Throwable ignore) {}
            touched = true;
        }
        return touched;
    }



    public static void pauseAllTv() {
        try {
            Class<?> n1c = Class.forName("com.jio.jioplay.jiotvplustwo.composables.N1");
            java.lang.reflect.Field f = n1c.getField("f20686a");
            Object jioP = f.get(null);
            if (jioP != null && !ClaudeVideo.isOwn(jioP) && !ClaudeImPlayer.isOwn(jioP)) {
                try { Class.forName("androidx.media3.common.Player").getMethod("stop").invoke(jioP); } catch (Throwable ignore) {}
                try { Class.forName("androidx.media3.common.Player").getMethod("clearMediaItems").invoke(jioP); } catch (Throwable ignore) {}
                try { f.set(null, null); } catch (Throwable ignore) {}
                android.util.Log.i("STVMODE", "Neutralized Jio N1.f20686a player");
            }
        } catch (Throwable ignoreN1) {}

        silenceNewPlayers();       // only Jio's players are kept quiet, never our own video player

    }







    public static void watchTv() {
        if (watching || !ClaudeLife.visible) return;
        watching = true;
        final Handler h = new Handler(Looper.getMainLooper());
        watchH = h;
        watchRun = new Runnable() {
            int tick = 0;
            @Override public void run() {
                if (!watching || !ClaudeLife.visible) {
                    stopWatchTv();
                    return;
                }
                Activity ha = ClaudeHome.getActivity();
                if (ha != null && (ha.isFinishing() || ha.isDestroyed())) {
                    stopWatchTv();
                    return;
                }
                if (cur == 0 && !ClaudeHome.showing() && !ClaudeYt.showing() && !ClaudeSet.showing()) {
                    stopWatchTv();
                    return;
                }
                boolean changed = silenceNewPlayers();
                // walking the whole view tree every 800ms made every section lag: only when a player changed, or every ~4s
                if (changed || (tick++ % 5) == 0) jioSurfaces(false);
                if (!watching || !ClaudeLife.visible) {
                    stopWatchTv();
                    return;
                }
                h.postDelayed(this, 800);
            }
        };
        h.postDelayed(watchRun, 400);
    }







    /** Jio's own video surface keeps showing its last channel behind IPTV / radio / S.TV: hide it while another section is active, show it again for Jio TV. */



    public static void jioSurfaces(boolean show) {
        try {
            if (layer == null && show == false && app == null) return;
            android.app.Activity act = null;
            if (layer != null && layer.getContext() instanceof android.app.Activity) {
                act = (android.app.Activity) layer.getContext();
            }
            if (act == null) {
                act = ClaudeHome.getActivity();
            }
            if (act == null) return;
            walkSurfaces(act.getWindow().getDecorView(), show);
        } catch (Throwable ignore) {
        }
    }







    private static void walkSurfaces(View v, boolean show) {

        // Jio TV's whole Compose screen kept measuring/drawing under IPTV, Home, YT... (120% CPU on this TV):
        // take it out of layout/draw while another section is on top, bring it back for Jio TV
        String cn = v.getClass().getName();
        if (cn.equals("androidx.compose.ui.platform.ComposeView") || cn.equals("androidx.compose.ui.platform.AndroidComposeView")) {
            int want = show ? View.VISIBLE : View.GONE;
            if (v.getVisibility() != want) v.setVisibility(want);
        }



        if (v instanceof ClaudePills.SkyArt) return;               // the weather sky of the Home pills is not a Jio video surface

        if (v instanceof android.view.SurfaceView) {



            if ((videoHost != null && v == videoHost.sv) || (iptvHost != null && v == iptvHost.sv)) return;

            if (v.getParent() instanceof ClaudeVideo.Host || v.getParent() instanceof ClaudeImPlayer.Host) return;     // our own players (Video Player, music video) stay visible



            v.setVisibility(show ? View.VISIBLE : View.INVISIBLE);



            return;



        }



        if (v instanceof ViewGroup) {



            ViewGroup g = (ViewGroup) v;



            for (int i = 0; i < g.getChildCount(); i++) walkSurfaces(g.getChildAt(i), show);



        }



    }







    public static void tvStop(boolean stop) {



        try {



            if (stop) {



                pauseAllTv();



                watchTv();



            } else {



                jioSurfaces(true);



                android.util.Log.d("STVMODE", "resume: paused-by-us=" + pausedByUs.size() + " all=" + allPlayers().size());



                for (Object ex : new java.util.ArrayList<Object>(pausedByUs)) {

                    prepareIfStopped(ex);

                    restoreVolume(ex);

                    setPwr(ex, true);

                }



                Object e0 = exo();              // always wake the main TV player too (it may never have been in the list)



                if (e0 != null) {

                    prepareIfStopped(e0);

                    restoreVolume(e0);

                    setPwr(e0, true);

                }



                pausedByUs.clear();



                for (int k = 1; k <= 3; k++) {      // still paused / idle a moment later: start the last channel again



                    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {



                        @Override public void run() {



                            try {



                                if (cur != 0 || ClaudeHome.showing()) return;



                                Object e2 = exo();



                                if (e2 != null) restoreVolume(e2);

                                if (e2 != null && !pwr(e2)) setPwr(e2, true);



                                if (e2 != null) {



                                    int st = (Integer) Class.forName("androidx.media3.common.Player").getMethod("getPlaybackState").invoke(e2);



                                    if (st == 1) ClaudeX.resumeTv();



                                }



                            } catch (Throwable ignore) {



                            }



                        }



                    }, k * 1500L);



                }



                // safety net: if the player is still idle a few seconds later, restart it directly



                VH.postDelayed(new Runnable() {



                    @Override public void run() {



                        try {



                            Object e2 = exo();



                            if (e2 == null || cur != 0 || ClaudeHome.showing() || !ClaudeLife.visible) return;



                            Class<?> pl = Class.forName("androidx.media3.common.Player");



                            int st = (Integer) pl.getMethod("getPlaybackState").invoke(e2);



                            if (st == 1 && !ClaudeX.resumeTv()) {



                                pl.getMethod("prepare").invoke(e2);



                                pl.getMethod("setPlayWhenReady", boolean.class).invoke(e2, true);



                            }



                        } catch (Throwable ignore) {



                        }



                    }



                }, 5000);



            }



        } catch (Throwable ignore) {



        }



    }







    private static void tvSet(boolean on) {



        try {



            Object ex = exo();



            if (ex == null) return;



            Class.forName("androidx.media3.common.Player").getMethod("setPlayWhenReady", boolean.class).invoke(ex, on);



        } catch (Throwable ignore) {



        }



    }







    // ------------------------------------------------------------------- pills



    private static View pill(final Activity a, int mode, int active, String label, int icon) {



        LinearLayout p = new LinearLayout(a);



        p.setGravity(Gravity.CENTER);



        int c = modeColor(mode);



        boolean on = mode == active;



        p.setBackground(new ClaudeGloss(on ? c : 0x66ffffff, false, -1));



        p.setScaleX(on ? 1.07f : 1f);



        p.setScaleY(on ? 1.07f : 1f);



        p.setElevation(on ? 14f : 6f);



        p.setPadding(s(a, 30), 0, s(a, 36), 0);



        ImageView ic = new ImageView(a);



        ic.setImageDrawable(new ClaudeIcon(icon, c));



        ic.setLayoutParams(new LinearLayout.LayoutParams(s(a, 54), s(a, 54)));



        p.addView(ic);



        TextView t = text(a, label, 17, Color.WHITE, true);



        t.setShadowLayer(4f, 0f, 1f, 0xaa000000);



        t.setPadding(s(a, 12), 0, 0, 0);



        p.addView(t);



        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, s(a, 108));



        lp.leftMargin = s(a, 8);



        lp.rightMargin = s(a, 8);



        lp.gravity = Gravity.CENTER_VERTICAL;



        p.setLayoutParams(lp);



        final int m = mode;



        p.setOnClickListener(new View.OnClickListener() {



            @Override public void onClick(View v) { set(a, m); }



        });



        return p;



    }







    /** The mode buttons live inside Settings now; nothing is drawn next to the gear any more. */



    public static View pills(Activity a, int active) {



        View v = new View(a);



        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0));



        return v;



    }







    public static String jioCurCat = "All";

    private static final String[][] JIO_CATEGORIES = {

        {"All", null},

        {"Entertainment", "entertain"},

        {"Movies", "movie"},

        {"Sports", "sport"},

        {"News", "news"},

        {"Music", "music"},

        {"Devotional", "devot"},

        {"Kids", "kid"},

        {"Infotainment", "info"},

        {"Bhojpuri", "bhojpuri"},

        {"Punjabi", "punjabi"}

    };



    /** Category Filter Pills for Jio TV Channel Bar */

    /** The Jio channel bar no longer carries its own Settings pill (the corner button is the only one). */

    public static View pillsTv(final Activity a) {

        View v = new View(a);

        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0));

        return v;

    }



    private static void updateJioPillStyle(TextView pill, boolean selected, int dp) {

        GradientDrawable g = new GradientDrawable();

        g.setCornerRadius(18 * dp);

        if (selected) {

            g.setColors(new int[] {0xff0284c7, 0xff0369a1});

            g.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);

            g.setStroke(Math.round(1.5f * dp), 0xff38bdf8);

            pill.setTextColor(0xffffffff);

        } else {

            g.setColor(0x16ffffff);

            g.setStroke(dp, 0x48ffffff);

            pill.setTextColor(0xe6ffffff);

        }

        pill.setBackground(g);

    }







    // ------------------------------------------------------------------- modes



    public static void removeLayer(Activity a) {

        boolean keepBgOfflineMusic = (cur == 9 && ClaudeOfflineMusic.playingNow());

        try {

            ClaudeAirtel.stop();

        } catch (Throwable ignore) {}

        if (!keepBgOfflineMusic) {
            try {



                ClaudeOfflineMusic.stop();



            } catch (Throwable ignore) {}
        }



        try {



            ClaudeOfflineVideo.stop();



        } catch (Throwable ignore) {}



        IH.removeCallbacksAndMessages("zap");
        IH.removeCallbacksAndMessages("tabsdef");
        IH.removeCallbacksAndMessages("tabsre");
        IH.removeCallbacksAndMessages("mxlock");
        OH.removeCallbacksAndMessages(null);
        try {
            ClaudeOtt.stop();
        } catch (Throwable ignore) {}

        try {
            ClaudeCinema.stop();
        } catch (Throwable ignore) {}

        try {
            ClaudeOnlineMusic.stop();
        } catch (Throwable ignore) {}

        try {
            if (layer != null) {
                layer.clearFocus();
                layer.animate().cancel();
                if (layer.getParent() instanceof ViewGroup) {
                    ((ViewGroup) layer.getParent()).removeView(layer);
                }
            }
        } catch (Throwable ignore) {
        }



        layer = null;



        nameV = subV = statV = null;



        playBtn = null;



        bigIcon = null;



        bubbles = null;

        iptvWheel = null;

        chips = null;



        bubScroll = null;



        gridScroll = null;



        gridMsg = null;



        gridPos = null;



        iptvCard = iptvBottom = iptvCtr = null;



        iptvBrowse = true;



        stripDirty = true;



        videoHost = null;
        iptvHost = null;

        wall = null;
        playCurtain = null;



        infoBox = null;



        tapPanel = null;



        ratioPill = qualPill = speedPill = audioPill = null;



        progBar = null;



        timeLbl = null;
        tabEdit = null;
        mxRatioBox = null;
        mxRowRef = null;
        mxItemsRef.clear();
        mxPlayItem = null;
        mxFavItem = null;
        mxLockOverlay = null;
        orbReset();
        bgSilencedInMode = false;
        IH.removeCallbacksAndMessages("zap");
        topScrollRef = null;         // static refs to this layer's views would keep the old Activity alive after it is recreated
        if (keepBgOfflineMusic) {
            cur = -1;
            try { ClaudeAudioService.sync(a); } catch (Throwable ignore) {}
        }
        stripPipe = null;
        topCover = null;
        iptvHeaderTitle = null;
        iptvChipsBox = null;
        pipeView = null;
        nextPillBox = null;
        tuneHudV = null;
        pendingUrl = "";
        pendingName = "";
        try { if (recog != null) recog.destroy(); } catch (Throwable ignore) {}
        recog = null;
        PH.removeCallbacks(PROG);



        overlay.clear();



        ClaudeVideo.detachHost();
        ClaudeImPlayer.detachHost();
        rescueVideoMode = false;
        restoreVideoPreferredEngine();



    }







    

    private static View jioFloatingHeader;

    /** Jio TV: Settings lives cleanly inside ClaudeJioBar (no floating corner gear). */
    public static void ensureFloatingHeader(final Activity a) {
        removeFloatingHeader(a);
    }



    public static void removeFloatingHeader(Activity a) {

        if (jioFloatingHeader != null) {

            try {

                if (jioFloatingHeader.getParent() instanceof ViewGroup) {

                    ((ViewGroup) jioFloatingHeader.getParent()).removeView(jioFloatingHeader);

                }

            } catch (Throwable ignore) {}

            jioFloatingHeader = null;

        }

    }



    private static volatile long wdBeat = 0L;
    private static boolean wdOn = false;

    /** Diagnostic: logs the main-thread stack (tag STVWD) whenever the UI thread is stuck for over 2s. */
    /** The app left the screen (TV standby, another app) or Android asks for memory: drop every picture cache. */
    static void trimCaches() {
        trimCaches(false);
    }

    static void trimCaches(boolean deep) {
        try { LOCAL.evictAll(); } catch (Throwable ignore) {}
        try { BADGE_CACHE.evictAll(); } catch (Throwable ignore) {}
        try { POSTER_CACHE.evictAll(); } catch (Throwable ignore) {}
        try { WORDMARK_CACHE.evictAll(); } catch (Throwable ignore) {}
        try { PLATE_CACHE.evictAll(); } catch (Throwable ignore) {}
        try { CLEAN_LOGO_CACHE.evictAll(); } catch (Throwable ignore) {}
        try { CIRCLE_BG_MAP.clear(); } catch (Throwable ignore) {}
        try { theme.clear(); } catch (Throwable ignore) {}
        if (deep || CLEAN_CACHE.size() > 2048) { try { CLEAN_CACHE.clear(); } catch (Throwable ignore) {} }
        if (deep || LOGO_CACHE.size() > 2048) { try { LOGO_CACHE.clear(); } catch (Throwable ignore) {} }
        if (deep || LOGO_FAIL.size() > 512) { try { LOGO_FAIL.clear(); } catch (Throwable ignore) {} }
        if (deep || STV_EPG.size() > 512) { try { STV_EPG.clear(); } catch (Throwable ignore) {} }
        if (deep || STV_EPG_MISS.size() > 512) { try { STV_EPG_MISS.clear(); } catch (Throwable ignore) {} }
        if (deep) {
            try { STV_EPG_SID_MAP.clear(); stvEpgIxReady = false; stvEpgIxStarted.set(false); } catch (Throwable ignore) {}
            altExternal = null;
            altIx = null;
            altIxSrc = null;
            altIxBusy = false;
            moviePlaceholder = null;
            seriesPlaceholder = null;
        }
    }

    static void startWatchdog() {
        if (true) return;                   // diagnostic only: off in the release (its thread woke every 0.5 s)
        if (wdOn) return;
        wdOn = true;
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        wdBeat = System.currentTimeMillis();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                long lastLog = 0L;
                while (true) {
                    try { Thread.sleep(500); } catch (Throwable ignore) {}
                    h.post(new Runnable() { @Override public void run() { wdBeat = System.currentTimeMillis(); } });
                    long now = System.currentTimeMillis();
                    if (now - wdBeat > 2000 && now - lastLog > 2000) {
                        lastLog = now;
                        StringBuilder sb = new StringBuilder("main blocked " + (now - wdBeat) + "ms\n");
                        for (StackTraceElement el : android.os.Looper.getMainLooper().getThread().getStackTrace()) sb.append("  at ").append(el).append('\n');
                        android.util.Log.e("STVWD", sb.toString());
                    }
                }
            }
        }, "stv-watchdog");
        t.setDaemon(true);
        t.start();
    }

    public static void set(final Activity a, int m) {
        if (m < 0 || m > 12) m = 6;   // unknown/out-of-range mode: land on Home instead of a blank screen (mode 13/14 used to crash ClaudeRemote.refresh)
        startWatchdog();
        try { android.util.Log.e("STVPERF", "set mode=" + m + " t=" + System.currentTimeMillis()); } catch (Throwable ignore) {}
        ClaudeImg.clearMemory();           // only one thing runs at a time: everything the last section held in memory is let go
        ClaudeWeather.clearCaches();



        if (ClaudeYt.showing()) ClaudeYt.forceClose(a);          // only the chosen section runs



        app = a.getApplicationContext();

        try { ClaudeAutoTest.register(a); } catch (Throwable ignore) {}

        if (m == 6) {
            removeFloatingHeader(a);
            removeLayer(a);
            stopAudio();
            cur = -1;
            ClaudeHome.show(a);
            return;
        }

        if (m == 5) {



            ClaudeIptv.load(app);



            if (!ClaudeIptv.loggedIn()) {



                showIptvLogin(a);



                return;



            }



            if (ClaudeIptv.tab == ClaudeIptv.RADIO || ClaudeIptv.tab == ClaudeIptv.FAV) {



                ClaudeIptv.tab = ClaudeIptv.LIVE;



            }



        }



        ClaudeHome.hideSoon(a);



        if (m != 0) askNotif(a);







        // Jio TV mode (m == 0): instant switch, unpause and resume TV with zero delay



        if (m == 0) {



            removeLayer(a);



            stopAudio();



            cur = 0;



            hideBar(a);



            ClaudeHome.hide(a);



            ClaudeYt.forceClose(a);



            tvStop(false);

            ClaudeMem.wakeJio(a);

            jioSurfaces(true);

            ClaudeX.resumeTv();
            ClaudeX.syncBackHookNow(a);
            ClaudeX.startJioLoop(a);
            ClaudeX.syncJioPlatformAndSubs(a, false);



            ClaudeX.prebuildBar(a);
            ClaudeX.promptLoginIfNeeded(a, 1200, true);      // Jio opened and not logged in -> Jio login screen



            ensureFloatingHeader(a);



            try {



                AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);



                if (am != null) am.abandonAudioFocus(null);



            } catch (Throwable ignore) {



            }



            return;



        }







        IH.removeCallbacksAndMessages("tabsdef");
        IH.removeCallbacksAndMessages("tabsre");

        if (m == 7) {
            if (cur == 0) {
                try { ClaudeJioBar.hide(); } catch (Throwable ignore) {}
                try { ClaudeX.closeChannelBarIfOpen(); } catch (Throwable ignore) {}
                try { View cf = a.getCurrentFocus(); if (cf != null) cf.clearFocus(); } catch (Throwable ignore) {}
            }
            removeLayer(a);
            removeFloatingHeader(a);
            stopAudio();
            if (cur == 0) {
                tvWasPlaying = tvPlaying();
                tvStop(true);
            }
            clearTuneSelection();

            ClaudeVideo.stop();
            try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
            cur = 7;
            hideBar(a);
            ClaudeHome.hide(a);
            ClaudeYt.show(a);
            return;
        }

        removeFloatingHeader(a);

        if (m == cur && layer != null) return;

        if (cur == 0 && m != 0) {
            try { ClaudeJioBar.hide(); } catch (Throwable ignore) {}
            try { ClaudeX.closeChannelBarIfOpen(); } catch (Throwable ignore) {}
            try { View cf = a.getCurrentFocus(); if (cf != null) cf.clearFocus(); } catch (Throwable ignore) {}
            tvWasPlaying = tvPlaying();
            tvStop(true);
        }

        removeLayer(a);

        stopAudio();
        if (m != 5 && m != 3 && m != 4) {
            vidToken++;
            bgSilencedInMode = false;
            try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
            try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        } else if (m == 5) {
            try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
        } else {
            try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        }

        cur = m;

        hideBar(a);

        build(a, m);



    }







    /** Home is about to appear: leave whatever mode is running and keep Jio TV silent. */



    public static void homeEnter(Activity a) {
        app = a.getApplicationContext();
        try { ClaudeJioBar.hide(); } catch (Throwable ignore) {}
        try { ClaudeX.closeChannelBarIfOpen(); } catch (Throwable ignore) {}
        if (ClaudeYt.showing()) ClaudeYt.forceClose(a);
        IH.removeCallbacksAndMessages(null);
        OH.removeCallbacksAndMessages(null);
        VH.removeCallbacksAndMessages(null);
        iptvAutoStarted = true;
        clearTuneSelection();
        if (cur != -1) {
            removeLayer(a);
            stopAudio();
            cur = -1;
            // RAM: a mode was left for Home: its player is stopped below; drop heavy logo / poster / EPG / alt caches once views are gone
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() { if (cur == -1) ClaudeLife.trim(true); }
            }, 1500);
        } else {
            tvWasPlaying = false;
        }
        tvStop(true);
        clearTuneSelection();

        ClaudeVideo.stop();
        rescueVideoMode = false;
        restoreVideoPreferredEngine();
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        try { ClaudeCinema.stop(); } catch (Throwable ignore) {}
        pauseAllTv();
        jioSurfaces(false);
        ClaudeMem.sleepJio(a);
        watchTv();
    }







    /** A Home tile was tapped. */



    public static void homeLeave(Activity a, int mode) {
        clearTuneSelection();
        try { stopAudio(); } catch (Throwable ignore) {}
        try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        if (mode != 1 && mode != 2 && mode != 9 && mode != 12) {
            try { ClaudeAudioService.stop(a); } catch (Throwable ignore) {}
        }
        set(a, mode);
        if (mode == 0) {
            ClaudeX.prebuildBar(a);
            jioSurfaces(true);
            ClaudeMem.wakeJio(a);
        }



    }







    public static void askNotif(Activity a) {

        try {

            java.util.List<String> list = new java.util.ArrayList<String>();

            if (android.os.Build.VERSION.SDK_INT >= 33) {

                if (a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {

                    list.add("android.permission.POST_NOTIFICATIONS");

                }

                if (a.checkSelfPermission("android.permission.READ_MEDIA_AUDIO") != android.content.pm.PackageManager.PERMISSION_GRANTED) {

                    list.add("android.permission.READ_MEDIA_AUDIO");

                }

                if (a.checkSelfPermission("android.permission.READ_MEDIA_VIDEO") != android.content.pm.PackageManager.PERMISSION_GRANTED) {

                    list.add("android.permission.READ_MEDIA_VIDEO");

                }

            } else {

                if (a.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") != android.content.pm.PackageManager.PERMISSION_GRANTED) {

                    list.add("android.permission.READ_EXTERNAL_STORAGE");

                }

            }

            if (!list.isEmpty()) {

                a.requestPermissions(list.toArray(new String[0]), 4711);

            }

        } catch (Throwable ignore) {

        }

    }







    // state for the foreground service / notification



    static boolean isPlaying() { return playing; }



    static boolean isPaused() { return paused; }



    static boolean isReady() { return ready; }



    static boolean isAnyAudioActive() {

        if ((cur == 1 || cur == 2 || (cur == 5 && ClaudeIptv.tab == ClaudeIptv.RADIO)) && playing && !paused) return true;

        if (cur == 5 && ClaudeYtWeb.isPlaying()) return true;

        if (cur == 5 && ClaudeYtNative.isExoPlaying()) return true;

        return ClaudeOfflineMusic.playingNow();

    }



    static void startAudioFromHome(Activity a, int dir) {
        if (a == null) return;
        app = a.getApplicationContext();
        stopAllBackgroundMedia(1);
        cur = 1;
        loadList(1);
        shown = new ArrayList<String[]>(all);
        if (shown.isEmpty()) return;
        int startIdx = 0;
        try {
            startIdx = app.getSharedPreferences("stv_mode", Context.MODE_PRIVATE).getInt("last_radio_idx", 0);
        } catch (Throwable ignore) {}
        int n = shown.size();
        int target = ((startIdx + dir) % n + n) % n;
        try {
            app.getSharedPreferences("stv_mode", Context.MODE_PRIVATE).edit().putInt("last_radio_idx", target).apply();
        } catch (Throwable ignore) {}
        playShown(a, target, dir, 0);
        ClaudeAudioService.sync(app);
    }

    static boolean holdsModeAudioFocus() {

        return app != null && playing && (cur == 1 || cur == 2 || cur == 3 || cur == 4 || cur == 5);

    }

    static boolean hasAnyAudioSession() {

        if ((cur == 1 || cur == 2 || (cur == 5 && ClaudeIptv.tab == ClaudeIptv.RADIO)) && playing) return true;

        return ClaudeOfflineMusic.hasSession();

    }



    static String audioTitle() {

        if (cur == 9 || (ClaudeOfflineMusic.hasSession() && !playing)) return ClaudeOfflineMusic.currentTitle();

        return title();

    }



    static String audioKind() {

        if (cur == 9 || (ClaudeOfflineMusic.hasSession() && !playing)) return "Music Player+";

        if (cur == 5 && ClaudeIptv.tab == ClaudeIptv.RADIO) return "IPTV Radio";

        return kind();

    }



    static boolean audioPaused() {

        if (cur == 9 || (ClaudeOfflineMusic.hasSession() && !playing)) return !ClaudeOfflineMusic.playingNow();

        return isPaused();

    }



    static boolean audioReady() {

        if (cur == 9 || (ClaudeOfflineMusic.hasSession() && !playing)) return ClaudeOfflineMusic.hasSession();

        return isReady();

    }



    static String title() {



        return (idx >= 0 && idx < shown.size()) ? shown.get(idx)[1] : "S.TV+";



    }



    static String kind() { return cur == 2 ? "Music" : cur == 1 ? "Radio" : modeName(cur); }



    static void svcStep(Context c, int dir) {

        app = c.getApplicationContext();

        if (cur == 9 || (ClaudeOfflineMusic.hasSession() && !playing)) {

            ClaudeOfflineMusic.svcStep(c, dir);

            return;

        }

        step(c, dir);

    }



    static void svcToggle(Context c) {

        app = c.getApplicationContext();

        if (cur == 9 || (ClaudeOfflineMusic.hasSession() && !playing)) {

            ClaudeOfflineMusic.svcToggle(c);

            return;

        }

        toggle(c);

    }



    static void svcStop() {

        stopAudio();

        ClaudeOfflineMusic.stop();

        refresh();

    }







    /** YouTube is opening: every other section goes to sleep (IPTV / S.TV / radio stopped, Jio TV paused). */



    static void sleepAll(Activity a) {



        app = a.getApplicationContext();



        if (cur != 0) {



            removeLayer(a);



            stopAudio();



            cur = 0;



        }



        tvStop(true);



        hideBar(a);



    }







    private static void hideBar(Activity a) {



        ClaudeX.barPinned = false;





        try {



            Class<?> k = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar");



            Object bar = k.getField("bar").get(null);



            if (bar != null) k.getMethod("toggle", Class.forName("com.jio.jioplay.jiotvplustwo.MainActivity")).invoke(null, a);



        } catch (Throwable ignore) {



        }



    }







    public static String normalizeRadioUrl(String u) {
        if (u == null) return null;
        u = u.trim();
        if (u.isEmpty()) return null;
        u = u.replace("&amp;", "&");
        int ext = u.indexOf("#EXTINF");
        if (ext > 0) u = u.substring(0, ext).trim();
        if (u.endsWith("%20")) u = u.substring(0, u.length() - 3).trim();
        u = u.replace("??", "?");
        if (u.startsWith("https://")) {
            int p80 = u.indexOf(":80/", 8);
            if (p80 > 8) u = u.substring(0, p80) + u.substring(p80 + 3);
        }
        String low = u.toLowerCase(java.util.Locale.US);
        // Filter out non-stream JSON API endpoints, broken placeholders, and double-URL proxies
        if (low.contains("onlineradiobox.com/json/") || low.contains("rbx2.hnux.com/http://")
                || low.equals("http://directchannel1.hindihits.top/")) {
            int nested = u.indexOf("http://", 8);
            if (low.contains("rbx2.hnux.com/http://") && nested > 0) return u.substring(nested);
            return null;
        }
        // Normalize zeno.fm / surfernetwork URLs (with or without expired tokens) to canonical stream.zeno.fm/<id>
        if (low.contains(".zeno.fm/") || low.contains(".zenolive.com/") || low.contains(".surfernetwork.com/")) {
            if (low.contains("?zt=") || low.contains("?rj-tok=") || low.contains("?zs=") || low.contains(".surfernetwork.com/")) {
                int q = u.indexOf('?');
                String base = q > 0 ? u.substring(0, q) : u;
                int sl = base.lastIndexOf('/');
                if (sl > 8) {
                    String id = base.substring(sl + 1);
                    if (!id.isEmpty()) return "https://stream.zeno.fm/" + id;
                }
            }
        }
        if (u.contains("%20")) u = u.replace("%20", "");
        return u;
    }

    private static void loadList(int m) {



        if (m == 5) {



            all = new ArrayList<String[]>(ClaudeIptv.items);



            return;



        }



        String[] src = m == 1 ? ClaudeData.RADIO : m == 2 ? ClaudeData.MUSIC : m == 3 ? ClaudeVideoData.DDP : ClaudeVideoData.GIT;



        all = new ArrayList<String[]>();



        java.util.HashSet<String> seenU = new java.util.HashSet<String>(), seenN = new java.util.HashSet<String>();



        String[][] srcs = m == 4 ? new String[][] {ClaudeVideoData.DDP, ClaudeVideoData.GIT} : new String[][] {src};



        for (String[] one : srcs) {



            for (String line : one) {



                String[] f = line.split("[|]", 7);



                if (f.length < 3) continue;



                if (m == 1 || m == 2) {

                    String nu = normalizeRadioUrl(f[2]);

                    if (nu == null) continue;

                    f[2] = nu;

                }



                String nk = f[1].toLowerCase().replaceAll("[^a-z0-9]", "");



                if ((m == 4 || m == 8) && (!seenU.add(f[2]) || !seenN.add(nk))) continue;



                all.add(f);



            }



        }



        if (m >= 3 && app != null) {



            java.util.HashSet<String> have = new java.util.HashSet<String>();



            for (String[] f : all) have.add(f[2]);



            int[] from = m == 4 ? new int[] {3, 4} : new int[] {m};



            for (int fm : from) for (String[] f : ClaudeRemote.cached(app, fm)) if (have.add(f[2])) mergeOne(f);

            if (m == 4) {      // S.TV: channels that appeared in the adaptive-streams repo since this build (cached, never blocks)
                try {
                    for (String[] f : ClaudeAdaptive.fresh(app, all)) mergeOne(f);
                } catch (Throwable ignore) {}
            }



        }



    }







    private static void mergeOne(String[] f) {



        int at = -1;



        for (int i = 0; i < all.size(); i++) if (all.get(i)[0].equals(f[0])) at = i;



        if (at < 0) all.add(f);



        else all.add(at + 1, f);



    }







    private static List<String> languages() {



        LinkedHashMap<String, Integer> g = new LinkedHashMap<String, Integer>();



        g.put("Hindi", 0);



        g.put("English", 0);



        TreeMap<String, Integer> o = new TreeMap<String, Integer>();



        for (String[] f : all) {



            if (g.containsKey(f[0])) g.put(f[0], g.get(f[0]) + 1);



            else o.put(f[0], (o.containsKey(f[0]) ? o.get(f[0]) : 0) + 1);



        }



        List<String> out = new ArrayList<String>();



        for (Map.Entry<String, Integer> e : g.entrySet()) if (e.getValue() > 0) out.add(e.getKey());



        out.addAll(o.keySet());

        if ((cur == 3 || cur == 4) && !out.isEmpty()) out.add(FAV_LANG);          // S.TV: the channels saved with the Fav button



        return out;



    }







    private static int count(String l) {



        if ((cur == 3 || cur == 4) && FAV_LANG.equals(l)) return stvFavCount();

        int n = 0;



        for (String[] f : all) if (f[0].equals(l)) n++;



        return n;



    }

    private static void attachLayer(Activity a, View v) {
        if (a == null || v == null) return;
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        v.animate().cancel();
        v.setAlpha(1f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        decor.addView(v, new FrameLayout.LayoutParams(-1, -1));
        v.bringToFront();
        v.requestFocus();
    }

    private static int ottAccentFor(String appName) {
        if (appName == null) return 0xff38bdf8;
        String n = appName.toLowerCase(java.util.Locale.US);
        if (n.contains("bilibili")) return 0xff00a1d6;
        if (n.contains("hotstar")) return 0xff3b82f6;
        if (n.contains("netflix")) return 0xffe50914;
        if (n.contains("prime")) return 0xff00a8e1;
        if (n.contains("sony") || n.contains("saregama") || n.contains("audiomack")) return 0xfff59e0b;
        if (n.contains("zee") || n.contains("epic") || n.contains("waves") || n.contains("manorama")) return 0xff8b5cf6;
        if (n.contains("spotify") || n.contains("iqiyi")) return 0xff1db954;
        if (n.contains("saavn")) return 0xff14b8a6;
        if (n.contains("youtube") || n.contains("gaana") || n.contains("chaupal") || n.contains("stage") || n.contains("docubay") || n.contains("hoichoi")) return 0xffe11d48;
        if (n.contains("crunchyroll") || n.contains("hungama") || n.contains("aha") || n.contains("soundcloud")) return 0xfff97316;
        if (n.contains("pocket") || n.contains("shemaroo")) return 0xffec4899;
        return 0xff38bdf8;
    }

    private static android.graphics.drawable.Drawable ottGlassPillBg(float sh, int accent) {
        int rgb = accent & 0x00ffffff;
        int topCol = (0x62 << 24) | ClaudeGloss.mix(rgb, 0xffffffff, 0.28f) & 0x00ffffff;
        int midCol = (0x3c << 24) | rgb;
        int botCol = (0x4e << 24) | ClaudeGloss.mix(rgb, 0xff061020, 0.30f) & 0x00ffffff;
        GradientDrawable pillBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {topCol, midCol, botCol});
        pillBg.setCornerRadius(1000f);
        int rim = (0xc4 << 24) | (ClaudeGloss.mix(rgb, 0xffffffff, 0.62f) & 0x00ffffff);
        pillBg.setStroke(Math.max(2, Math.round(sh * 0.0026f)), rim);
        return crystalPolish(pillBg, false);
    }

    private static CharSequence formatOttTitle(String appName, boolean isMusic) {
        if (appName == null || appName.length() == 0) return isMusic ? "S.Music+" : "S.OTT+";
        int accent = ottAccentFor(appName);
        int dotCol = ClaudeGloss.mix(accent, 0xffffffff, 0.25f) | 0xff000000;
        String prefix = isMusic ? "S.Music" : "S.OTT";
        String sep = "  \u25CF  ";
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append(prefix);
        sb.setSpan(new android.text.style.ForegroundColorSpan(0xbde2e8f0), 0, prefix.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.76f), 0, prefix.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int dotStart = sb.length();
        sb.append(sep);
        sb.setSpan(new android.text.style.ForegroundColorSpan(dotCol), dotStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.68f), dotStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int nameStart = sb.length();
        sb.append(appName);
        sb.setSpan(new android.text.style.ForegroundColorSpan(0xffffffff), nameStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private static void enhanceOttHubUi(Activity a, View ottView, final boolean isMusic) {
        if (!(ottView instanceof ViewGroup)) return;
        final TextView[] hdrRef = new TextView[1];
        final ClaudeWheel[] wheelRef = new ClaudeWheel[1];
        final View[] webFrameRef = new View[1];
        final View[] launcherRef = new View[1];
        java.util.ArrayDeque<View> q = new java.util.ArrayDeque<View>();
        q.add(ottView);
        while (!q.isEmpty()) {
            View v = q.poll();
            if (v instanceof ClaudeWheel) {
                wheelRef[0] = (ClaudeWheel) v;
                if (v.getParent() instanceof View) launcherRef[0] = (View) v.getParent();
            } else if (v instanceof android.webkit.WebView) {
                if (v.getParent() instanceof View) webFrameRef[0] = (View) v.getParent();
            } else if (v instanceof TextView && hdrRef[0] == null) {
                CharSequence cs = ((TextView) v).getText();
                if (cs != null && (cs.toString().startsWith("S.OTT") || cs.toString().startsWith("S.Music"))) hdrRef[0] = (TextView) v;
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) q.add(g.getChildAt(i));
            }
        }
        final TextView hdr = hdrRef[0];
        final ClaudeWheel wheel = wheelRef[0];
        if (hdr != null) {
            DisplayMetrics dm = a.getResources().getDisplayMetrics();
            float sh = Math.min(dm.widthPixels, dm.heightPixels);
            hdr.setBackground(null);
            hdr.setPadding(0, 0, 0, 0);
            hdr.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            hdr.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(20f, sh * 0.036f));
            hdr.setLetterSpacing(0.02f);
            hdr.setSingleLine(true);
            hdr.setEllipsize(android.text.TextUtils.TruncateAt.END);
            hdr.setMaxWidth(Math.max(240, dm.widthPixels - Math.round(sh * 0.14f)));
            hdr.setShadowLayer(12f, 0f, 3f, 0xd8000000);
            hdr.setElevation(0f);
        }
        if (hdr != null && wheel != null) {
            final int[] lastIdx = {-1};
            final Runnable syncTitle = new Runnable() {
                @Override public void run() {
                    int idxNow = wheel.selected();
                    if (idxNow == lastIdx[0]) return;
                    lastIdx[0] = idxNow;
                    String appNm = isMusic ? ClaudeOnlineMusic.appName(idxNow) : ClaudeOtt.appName(idxNow);
                    hdr.setBackground(null);
                    hdr.setText(formatOttTitle(appNm, isMusic));
                }
            };
            final ClaudeWheel.Select prevSel = wheel.select;
            wheel.select = new ClaudeWheel.Select() {
                @Override public void selected(int idx) {
                    if (prevSel != null) prevSel.selected(idx);
                    lastIdx[0] = idx;
                    String appNm = isMusic ? ClaudeOnlineMusic.appName(idx) : ClaudeOtt.appName(idx);
                    hdr.setBackground(null);
                    hdr.setText(formatOttTitle(appNm, isMusic));
                }
            };
            wheel.post(syncTitle);
        }
        if (webFrameRef[0] != null) {
            webFrameRef[0].setBackgroundColor(0xff0b1224);
            if (launcherRef[0] != null) {
                final View wf = webFrameRef[0], ln = launcherRef[0];
                wf.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                        if (wf.getVisibility() != View.VISIBLE && ln.getVisibility() != View.VISIBLE) {
                            ln.setVisibility(View.VISIBLE);
                            ln.setAlpha(1f);
                        }
                    }
                });
            }
        }
    }

    private static void build(final Activity a, final int m) {



        if (m == 6) {
            cur = -1;
            ClaudeHome.show(a);
            return;
        }

        // Mode 8 (S.Cinema+): routed to ClaudeCinema; legacy video modes fall through to loadList and hardware ExoPlayer



        if (m == 9) {

            final FrameLayout root = new FrameLayout(a);

            root.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[] {0xff0a1024, 0xff140c2a, 0xff060914}));

            View musicView = ClaudeOfflineMusic.createMusicView(a);

            root.addView(musicView, new FrameLayout.LayoutParams(-1, -1));
            ClaudeKeyNav.attach(root);          // remote: arrows / OK on songs, folders and buttons

            root.setFocusableInTouchMode(true);

            root.setOnKeyListener(new View.OnKeyListener() {

                @Override public boolean onKey(View v, int keyCode, KeyEvent event) {

                    if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {

                        if (ClaudeOfflineMusic.handleBack(a, true)) return true;

                        ClaudeHome.show(a);

                        return true;

                    }

                    return false;

                }

            });

            layer = root;
            attachLayer(a, layer);
            return;

        }



        if (m == 10) {

            final FrameLayout root = new FrameLayout(a);

            root.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[] {0xff0a1124, 0xff140d2a, 0xff060914}));

            View videoView = ClaudeOfflineVideo.createVideoView(a);

            root.addView(videoView, new FrameLayout.LayoutParams(-1, -1));
            ClaudeKeyNav.attach(root);          // remote: arrows / OK on folders, videos and buttons

            root.setFocusableInTouchMode(true);

            root.setOnKeyListener(new View.OnKeyListener() {

                @Override public boolean onKey(View v, int keyCode, KeyEvent event) {

                    if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {

                        if (ClaudeOfflineVideo.handleBack(a, true)) return true;

                        ClaudeOfflineVideo.stop();

                        ClaudeHome.show(a);

                        return true;

                    }

                    return false;

                }

            });

            layer = root;
            attachLayer(a, layer);
            return;

        }



        if (m == 8) {
            final FrameLayout root = new FrameLayout(a);
            root.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[] {0xff0a1124, 0xff140d2a, 0xff060914}));
            View cinemaView = ClaudeCinema.createView(a);
            root.addView(cinemaView, new FrameLayout.LayoutParams(-1, -1));
            root.setFocusableInTouchMode(true);
            root.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                        if (ClaudeCinema.handleBack(a, true)) return true;
                        ClaudeHome.show(a);
                        return true;
                    }
                    return false;
                }
            });
            layer = root;
            attachLayer(a, layer);
            ClaudeCinema.focusInitial(a);
            root.post(new Runnable() {
                @Override public void run() {
                    if (cur == 8 && layer == root && !ClaudeHome.showing() && !ClaudeSet.showing()) {
                        ClaudeCinema.focusInitial(a);
                    }
                }
            });
            return;
        }

        if (m == 11) {
            final FrameLayout root = new FrameLayout(a);
            GradientDrawable ottRootBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[] {0xff0d152a, 0xff16102e, 0xff090e1c});
            root.setBackground(ottRootBg);

            ImageView ottGlassBg = new ImageView(a);
            ottGlassBg.setScaleType(ImageView.ScaleType.FIT_XY);
            try { ottGlassBg.setImageDrawable(ClaudeSet.bgFor(a)); } catch (Throwable ignore) {}
            ottGlassBg.setAlpha(0.65f);
            root.addView(ottGlassBg, new FrameLayout.LayoutParams(-1, -1));

            View ottView = ClaudeOtt.createOttView(a);
            root.addView(ottView, new FrameLayout.LayoutParams(-1, -1));
            enhanceOttHubUi(a, ottView, false);

            root.setFocusableInTouchMode(true);
            root.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (keyCode == KeyEvent.KEYCODE_BACK) {
                        if (event.getAction() == KeyEvent.ACTION_UP) {
                            if (ClaudeOtt.handleBack(a, true)) return true;
                            ClaudeHome.show(a);
                            return true;
                        }
                        return true;
                    }
                    if (ClaudeOtt.handleKey(event)) return true;
                    return false;
                }
            });

            layer = root;
            attachLayer(a, layer);
            ClaudeOtt.focusInitial(a);
            root.post(new Runnable() {
                @Override public void run() {
                    if (cur == 11 && layer == root && !ClaudeHome.showing() && !ClaudeSet.showing()) {
                        ClaudeOtt.focusInitial(a);
                    }
                }
            });
            return;
        }



        if (m == 12) {

            final FrameLayout root = new FrameLayout(a);

            root.setBackgroundColor(0xff041712);

            ImageView musicGlassBg = new ImageView(a);
            musicGlassBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            try { musicGlassBg.setImageDrawable(ClaudeSet.bgFor(a)); } catch (Throwable ignore) {}
            musicGlassBg.setAlpha(0.65f);
            root.addView(musicGlassBg, new FrameLayout.LayoutParams(-1, -1));

            View musicHubView = ClaudeOnlineMusic.createMusicHubView(a);

            root.addView(musicHubView, new FrameLayout.LayoutParams(-1, -1));
            enhanceOttHubUi(a, musicHubView, true);

            root.setFocusableInTouchMode(true);

            root.setOnKeyListener(new View.OnKeyListener() {

                @Override public boolean onKey(View v, int keyCode, KeyEvent event) {

                    if (keyCode == KeyEvent.KEYCODE_BACK) {

                        if (event.getAction() == KeyEvent.ACTION_UP) {

                            if (ClaudeOnlineMusic.handleBack(a, true)) return true;

                            ClaudeHome.show(a);

                            return true;

                        }

                        return true;

                    }

                    if (ClaudeOnlineMusic.handleKey(event)) return true;

                    return false;

                }

            });

            layer = root;
            attachLayer(a, layer);
            ClaudeOnlineMusic.focusInitial(a);
            root.post(new Runnable() {
                @Override public void run() {
                    if (cur == 12 && layer == root && !ClaudeHome.showing() && !ClaudeSet.showing()) {
                        ClaudeOnlineMusic.focusInitial(a);
                    }
                }
            });
            return;

        }







        loadList(m);



        List<String> langs = languages();



        lang = langs.isEmpty() ? "" : langs.get(0);



        cat = "";



        idx = -1;



        nowUrl = "";



        playing = paused = ready = false;







        final boolean vid = m >= 3;



        DisplayMetrics dmx = a.getResources().getDisplayMetrics();



        final int wheelH = (!vid && (m == 1 || m == 2)) ? s(a, 290) : (!vid && (m == 4 || m == 3)) ? s(a, 460) : (!vid ? s(a, 240) : 0);



        final int topClear = (!vid && m != 1 && m != 2 && m != 3 && m != 4 && m != 5) ? s(a, 140) : s(a, 16);



        final int availCardH = Math.max(s(a, 260), dmx.heightPixels - wheelH - topClear);



        final float sc = vid



                ? Math.max(0.5f, Math.min(1f, (Math.min(dmx.widthPixels, dmx.heightPixels) - 640f) / 900f))



                : Math.max(0.42f, Math.min(1f, Math.min((Math.min(dmx.widthPixels, dmx.heightPixels) - 640f) / 900f, availCardH / (float) s(a, 780))));



        if (vid) {
            if (m == 5 || m == 3 || m == 4) ClaudeImPlayer.load(a.getApplicationContext());
            else ClaudeVideo.load(a.getApplicationContext());
        }



        overlay.clear();



        overlayOn = true;



        final FrameLayout root = new FrameLayout(a);



        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,



                m == 1 ? new int[] {0xffff9a3c, 0xffef5a4f, 0xffd6336c} : new int[] {0xff8e4cf0, 0xffc13db8, 0xffe0359f});



        root.setBackground(vid ? new android.graphics.drawable.ColorDrawable(0xff000000) : bg);



        root.setClickable(true);



        root.setFocusable(true);



        root.setFocusableInTouchMode(true);



        root.setOnKeyListener(new View.OnKeyListener() {



            @Override public boolean onKey(View v, int k, KeyEvent e) {



                if (e.getAction() == KeyEvent.ACTION_DOWN) {



                    if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {



                        step(a, 1);



                        return true;



                    }



                    if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_DPAD_LEFT) {



                        step(a, -1);



                        return true;



                    }



                    if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {



                        toggle(a);



                        return true;



                    }



                }



                if (k == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {



                    if (ClaudeSet.showing()) {



                        ClaudeSet.back(a);



                        return true;



                    }



                    if (iptvBackToGrid(a, true)) {



                        return true;



                    }



                    ClaudeHome.show(a);



                    return true;



                }



                return k == KeyEvent.KEYCODE_BACK;



            }



        });







        // One compact glass toolbar



        LinearLayout top = new LinearLayout(a);



        top.setGravity(Gravity.CENTER_VERTICAL);



        top.setClipToOutline(true);







                {

            GradientDrawable toolbarGlass = new GradientDrawable(GradientDrawable.Orientation.TL_BR,

                    new int[] {0xb51b2030, 0x9b111522, 0xb51b2030});

            toolbarGlass.setCornerRadius(s(a, 34));

            toolbarGlass.setStroke(Math.max(1, s(a, 2)), 0x55ffffff);

            top.setBackground(toolbarGlass);

            final int gcol0 = m == 1 ? 0xff3ddc84 : m == 2 ? 0xffff4081 : m == 5 ? 0xffffa726 : 0xff3d8bff;



            boolean portraitPhone = dmx.widthPixels < dmx.heightPixels && (dmx.widthPixels / dmx.density) < 600f;



            slotW = Math.round((dmx.widthPixels - s(a, 56)) / (portraitPhone ? 4.3f : 8f));



            final int OW = portraitPhone ? s(a, 132) : s(a, 180), OH = portraitPhone ? s(a, 148) : s(a, 190);







            View homeOrb = new ClaudeGlass.Orb(a, ClaudeIcon.HOME, 0xff2563eb);



            homeOrb.setLayoutParams(new LinearLayout.LayoutParams(OW, OH));



            View.OnClickListener homeClick = new View.OnClickListener() {



                @Override public void onClick(View v) {



                    stopAudio();



                    clearTuneSelection();

        ClaudeVideo.stop();
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}



                    ClaudeHome.show(a);



                }



            };



            homeOrb.setOnClickListener(homeClick);



            LinearLayout homeCol = new LinearLayout(a);



            homeCol.setOrientation(LinearLayout.VERTICAL);



            homeCol.setGravity(Gravity.CENTER_HORIZONTAL);



            homeCol.setClipChildren(false);



            homeCol.addView(homeOrb);



            TextView homeLab = text(a, "Home", 12, Color.WHITE, true);



            homeLab.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 34));

            homeLab.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));



            homeLab.setSingleLine(true);



            homeLab.setGravity(Gravity.CENTER);



            homeLab.setBackground(new ClaudeGlass.LensPill());



            homeLab.setShadowLayer(6f, 0f, 1f, 0xcc000000);



            homeLab.setPadding(s(a, 14), s(a, 3), s(a, 14), s(a, 3));



            homeLab.setOnClickListener(homeClick);



            homeCol.setOnClickListener(homeClick);



            homeCol.addView(homeLab);



            LinearLayout.LayoutParams hcp = new LinearLayout.LayoutParams(-2, -2);



            hcp.rightMargin = s(a, 6);



            top.addView(homeCol, hcp);







            final View gear = new ClaudeGlass.Orb(a, ClaudeIcon.GEAR, gcol0);



            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(OW, OH);



            gp.rightMargin = s(a, 12);



            gear.setLayoutParams(gp);



            View.OnClickListener gearClick = new View.OnClickListener() {



                @Override public void onClick(View v) {



                    gear.animate().rotation(gear.getRotation() + 180f).setDuration(380).start();



                    ClaudeSet.show(a);



                }



            };



            gear.setOnClickListener(gearClick);



            LinearLayout gcol = new LinearLayout(a);



            gcol.setOrientation(LinearLayout.VERTICAL);



            gcol.setGravity(Gravity.CENTER_HORIZONTAL);



            gcol.setClipChildren(false);



            gear.setLayoutParams(new LinearLayout.LayoutParams(OW, OH));



            gcol.addView(gear);



            TextView glab = text(a, "Settings", 12, Color.WHITE, true);



            glab.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 34));

            glab.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));



            glab.setSingleLine(true);



            glab.setGravity(Gravity.CENTER);



            glab.setBackground(new ClaudeGlass.Pill(gcol0, false));



            glab.setShadowLayer(6f, 0f, 1f, 0xcc000000);



            glab.setPadding(s(a, 14), s(a, 3), s(a, 14), s(a, 3));



            glab.setOnClickListener(gearClick);



            gcol.setOnClickListener(gearClick);



            gcol.addView(glab);



            LinearLayout.LayoutParams gcp = new LinearLayout.LayoutParams(-2, -2);



            gcp.rightMargin = s(a, 6);



            top.addView(gcol, gcp);



            if (m == 1 || m == 2) rmTabs(a, top, m);

            if (m == 5 || m == 1 || m == 2 || m == 3 || m == 4) {     // IPTV, Radio, Music, S.TV: nothing up here; only the corner Settings button

                top.removeAllViews();

                top.setBackground(null);

            }
            // A16: no top ribbon any more; IPTV uses the bottom orb bar (see orbBuild)
            if (m != 5) top.setPadding(s(a, 10), s(a, 6), s(a, 10), s(a, 6));



        }



        android.widget.HorizontalScrollView topScroll = new android.widget.HorizontalScrollView(a);



        topScroll.setHorizontalScrollBarEnabled(false);



        topScroll.setClipChildren(false);



        topScroll.addView(top);



        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.LEFT);



        tp.leftMargin = s(a, 18);



        tp.topMargin = s(a, 10);



        topScrollRef = topScroll;
        if (m == 5) tabsPaint();

        if (m == 5 || m == 1 || m == 2 || m == 3 || m == 4) {

            root.addView(topScroll, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));      // A16: empty 0x0 holder only, no ribbon views

            if (m == 5) orbBuild(a, root);       // A16: bottom orb bar (Live / Movies / Series / Radio / Fav + Search)

        } else {

            root.addView(topScroll, tp);

            overlay.add(topScroll);

        }



        iptvChipsBox = null;







        // centre player card



        LinearLayout card = new LinearLayout(a);



        card.setOrientation(LinearLayout.VERTICAL);



        card.setGravity(Gravity.CENTER_HORIZONTAL);



        if (!vid) {



            bigIcon = new ImageView(a);



            bigIcon.setImageDrawable(new ClaudeIcon(m == 1 ? ClaudeIcon.RADIO : ClaudeIcon.MUSIC, modeColor(m)));



            int pad = s(a, 80);



            bigIcon.setPadding(pad, pad, pad, pad);



            bigIcon.setBackground(new ClaudeGloss(modeColor(m), true, 0));



            bigIcon.setElevation(24f);



            bigIcon.setClipToOutline(true);



            bigIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);



            card.addView(bigIcon, new LinearLayout.LayoutParams(Math.round(s(a, 360) * sc), Math.round(s(a, 360) * sc)));



        }



        nameV = text(a, vid ? "Pick a channel" : "Pick a station", 28, Color.WHITE, true);



        nameV.setSingleLine(true);



        nameV.setEllipsize(android.text.TextUtils.TruncateAt.END);



        nameV.setGravity(Gravity.CENTER);



        nameV.setMaxWidth(cardW(a));



        if (!vid && sc < 1f) nameV.setTextSize(Math.max(18f, 28f * Math.max(0.72f, sc)));



        nameV.setPadding(0, Math.round(s(a, 24) * sc), 0, 0);



        card.addView(nameV, new LinearLayout.LayoutParams(-1, -2));



        subV = text(a, m == 1 ? "Live radio" : m == 2 ? "Live music" : "Live TV", 16, 0xfffff0e8, false);



        if (!vid && sc < 1f) subV.setTextSize(Math.max(13f, 16f * Math.max(0.80f, sc)));



        subV.setPadding(0, Math.round(s(a, 6) * sc), 0, 0);



        subV.setGravity(Gravity.CENTER);



        card.addView(subV, new LinearLayout.LayoutParams(-1, -2));



        statV = text(a, "", 15, 0xffffffff, true);



        if (!vid && sc < 1f) statV.setTextSize(Math.max(12f, 15f * Math.max(0.80f, sc)));



        statV.setPadding(0, Math.round(s(a, 6) * sc), 0, Math.round(s(a, 18) * sc));



        statV.setGravity(Gravity.CENTER);



        card.addView(statV, new LinearLayout.LayoutParams(-1, -2));



        if (vid) {



            nameV.setShadowLayer(8f, 0f, 2f, 0xff000000);



            subV.setShadowLayer(6f, 0f, 2f, 0xff000000);



            statV.setShadowLayer(6f, 0f, 2f, 0xff000000);



            nameV.setTextSize(22);



            statV.setPadding(0, s(a, 4), 0, s(a, 40));



            card.setBackground(null);



        }



        LinearLayout ctr = new LinearLayout(a);



        ctr.setGravity(Gravity.CENTER);



        ctr.addView(ctl(a, ClaudeIcon.PREV, 0xff6d6d78, Math.round(150 * sc), new View.OnClickListener() {



            @Override public void onClick(View v) { step(a, -1); }



        }));



        playBtn = ctl(a, ClaudeIcon.PLAY, modeColor(m), Math.round(200 * sc), new View.OnClickListener() {



            @Override public void onClick(View v) { toggle(a); }



        });



        ctr.addView(playBtn);



        ctr.addView(ctl(a, ClaudeIcon.NEXT, 0xff6d6d78, Math.round(150 * sc), new View.OnClickListener() {



            @Override public void onClick(View v) { step(a, 1); }



        }));



        if (vid) {



            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(cardW(a), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);



            cp.topMargin = s(a, m == 5 ? 240 : 40);



            root.addView(card, cp);



            overlay.add(card);



            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);



            int Wm = a.getResources().getDisplayMetrics().widthPixels, Hm = a.getResources().getDisplayMetrics().heightPixels;



            rp.bottomMargin = s(a, 520);



            rp.rightMargin = s(a, 40);



            // play / pause / next now live in the single-tap panel (buildInfo)



        } else {



            card.addView(ctr);



            FrameLayout cardHost = new FrameLayout(a);
            cardHost.setClipChildren(true);
            cardHost.setClipToPadding(true);



            FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(-1, -1);



            hostLp.topMargin = topClear;



            hostLp.bottomMargin = (m == 1 || m == 2) ? (wheelH + s(a, 8)) : wheelH;



            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(cardW(a), -2, Gravity.CENTER);



            cardHost.addView(card, cp);



            root.addView(cardHost, hostLp);



        }







        // bottom: language chips + round station bubbles



        LinearLayout bottom = new LinearLayout(a);



        bottom.setOrientation(LinearLayout.VERTICAL);



        bottom.setClipChildren(false);



        bottom.setClipToPadding(false);



        HorizontalScrollView catScroll = null;

        // Radio category chips removed - no category pills shown on screen
        // Radio categories available in Settings only

        bubScroll = new HorizontalScrollView(a);
        bubScroll = new HorizontalScrollView(a);



        bubScroll.setHorizontalScrollBarEnabled(false);



        bubScroll.setClipChildren(false);



        bubScroll.setClipToPadding(false);



        bubbles = new LinearLayout(a);



        bubbles.setGravity(Gravity.CENTER_VERTICAL);



        bubbles.setPadding(s(a, 16), s(a, 18), s(a, 16), s(a, 32));



        bubbles.setClipChildren(false);



        bubbles.setClipToPadding(false);



        bubScroll.addView(bubbles);



        bubScroll.setOnTouchListener(new View.OnTouchListener() {

            @Override public boolean onTouch(View v, MotionEvent ev) {

                OH.removeCallbacksAndMessages(null);

                int act = ev.getActionMasked();

                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {

                    if (!stripPinned) hideLater();

                }

                return false;

            }

        });

        if (android.os.Build.VERSION.SDK_INT >= 23) {

            bubScroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {

                @Override public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {

                    if (stripPipe != null) stripPipe.invalidate();
                    stripFx();
                    OH.removeCallbacksAndMessages(null);

                    if (!stripPinned) hideLater();

                }

            });

        }



        bottom.addView(bubScroll);
        iptvWheel = null;
        if (m == 5 || m == 1 || m == 2 || m == 3 || m == 4) {           // IPTV, Radio, Music, S.TV: the strip is a wheel like the launcher's row; the plain scroller stays empty and hidden
            iptvWheel = new IptvWheel(a);
            bubScroll.setVisibility(View.GONE);
            // Radio, IPTV, and S.TV all use same large wheel size (JioTV style)
            bottom.setClipChildren(true);
            bottom.setClipToPadding(true);
            iptvWheel.setClipChildren(true);
            iptvWheel.setClipToPadding(true);
            int edgePad = s(a, 24);
            int wheelBoxH = (m == 5 || m == 3 || m == 4)
                    ? Math.max(s(a, 380), Math.round(wheelTilePx(a) * 1.15f + 28 * a.getResources().getDisplayMetrics().density))
                    : s(a, 380);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, wheelBoxH);
            wlp.leftMargin = edgePad;
            wlp.rightMargin = edgePad;
            bottom.addView(iptvWheel, wlp);
        }
        // the "pipeline": where you are in the whole channel list; drag it to jump anywhere at once
        stripPipe = new StripPipe(a);
        LinearLayout.LayoutParams spp = new LinearLayout.LayoutParams(-1, s(a, 28));
        int pipePad = s(a, 24);
        spp.leftMargin = pipePad;
        spp.rightMargin = pipePad;
        spp.bottomMargin = s(a, 6);
        try { bottom.addView(stripPipe, spp); } catch (Throwable t) { stripPipe = null; }



        if (vid) bottom.setBackgroundColor(0x00000000);



        overlay.add(bottom);



        if (!vid) {



            root.setOnClickListener(new View.OnClickListener() {



                @Override public void onClick(View v) { tapToggle(); }



            });



        }



        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));







        wm = new ImageView(a);



        wm.setScaleType(ImageView.ScaleType.CENTER_CROP);



        wm.setAlpha(0f);



        try {







        } catch (Throwable ignore) {



        }



        root.addView(wm, 0, new FrameLayout.LayoutParams(-1, -1));



        if (vid) {



            final View vh;
            if (m == 5 || m == 3 || m == 4) {
                ClaudeImPlayer.Host ih = ClaudeImPlayer.host(a);
                iptvHost = ih;
                videoHost = null;
                vh = ih;
            } else {
                ClaudeVideo.Host ch = ClaudeVideo.host(a);
                videoHost = ch;
                iptvHost = null;
                vh = ch;
            }



            vh.setClickable(true);



            final android.view.GestureDetector gd = new android.view.GestureDetector(a, new android.view.GestureDetector.SimpleOnGestureListener() {



                @Override public boolean onDown(MotionEvent e) {



                    return true;



                }



                @Override public boolean onSingleTapConfirmed(MotionEvent e) {



                    android.util.Log.d("STVTAP", "onSingleTapConfirmed! cur=" + cur + " playing=" + playing + " idx=" + idx + " shown=" + shown.size() + " iptvBrowse=" + iptvBrowse);



                    if (cur >= 3 && playing) {



                        showInfo();



                    }



                    return true;



                }



                @Override public boolean onDoubleTap(MotionEvent e) {



                    android.util.Log.d("STVTAP", "onDoubleTap! overlayOn was " + overlayOn + " cur=" + cur);
                    hideStaleLoading();



                    if (cur == 0) {

                        ClaudeX.doubleTap(a);

                        return true;

                    }



                    if (iptvWheel != null) { StringBuilder sb = new StringBuilder(); for (Object p = iptvWheel; p instanceof View; p = ((View) p).getParent()) { View pv = (View) p; sb.append(pv.getClass().getSimpleName()).append(" v=").append(pv.getVisibility()).append(" a=").append(pv.getAlpha()).append(" h=").append(pv.getHeight()).append(" y=").append(pv.getY()).append(" | "); } android.util.Log.d("STVTAP", "wheel chain browse=" + iptvBrowse + " : " + sb); }
                    // the flag can be stale (overlay hidden by a timer / player): decide by what is really on screen
                    // the first tap of the pair already showed the wheel (tap = OK): toggle from the state BEFORE that first tap
                    if (cur == 5 && iptvWheel != null && !iptvBrowse) { iptvStripShow(!wheelUpAtDown); return true; }
                    // S.TV has the same channel wheel: bring the strip above player & tapPanel so it is visible everywhere
                    if ((cur == 3 || cur == 4) && iptvWheel != null) { iptvStripShow(!wheelUpAtDown); return true; }

                    showOverlay(!overlayOn);



                    stripPinned = overlayOn && cur == 5;     // IPTV: the channel strip stays until the next double tap



                    if (overlayOn) {

                        if (cur == 5 && stripPinned) {

                            OH.removeCallbacksAndMessages(null);

                        } else {

                            hideLater();

                        }

                    }



                    return true;



                }



                @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {



                    if (e1 == null || e2 == null) return false;



                    float dx = e2.getX() - e1.getX();



                    float dy = e2.getY() - e1.getY();



                    if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 80 && Math.abs(velocityX) > 150) {



                        if (dx < 0) {



                            step(a, 1);



                        } else {



                            step(a, -1);



                        }



                        return true;



                    }



                    return false;



                }



            });



            vh.setOnTouchListener(new View.OnTouchListener() {



                @Override public boolean onTouch(View v, MotionEvent event) {



                    if (event.getAction() == MotionEvent.ACTION_DOWN) {
                        if (event.getEventTime() - lastVhDown > 450) wheelUpAtDown = overlayOn && reallyVisible(iptvWheel);
                        lastVhDown = event.getEventTime();
                    }
                    if (cur >= 3 && levelSwipe(a, event, v)) {          // A15: vertical swipe, left half = brightness, right half = volume
                        if (lvJustEngaged) {
                            lvJustEngaged = false;
                            MotionEvent cn = MotionEvent.obtain(event);
                            cn.setAction(MotionEvent.ACTION_CANCEL);
                            gd.onTouchEvent(cn);
                            cn.recycle();
                        }
                        return true;
                    }
                    boolean handled = gd.onTouchEvent(event);



                    if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_DOWN) {



                        android.util.Log.d("STVTAP", "vh.onTouch action=" + event.getAction() + " handled=" + handled);



                    }



                    return handled;



                }



            });



            root.addView(vh, -1, new FrameLayout.LayoutParams(-1, -1));

            // The player view is added after the channel strip, so from the start it sat on top of the strip and took its taps
            // (the pills only became touchable after a double tap had lifted them). Lift the strip above it right away, and the
            // corner Settings button above the strip / panel, so every one of them is hit in the right order.
            try { if (iptvWheel != null && iptvWheel.getParent() instanceof View) ((View) iptvWheel.getParent()).setTranslationZ(55f); } catch (Throwable ignoreZ) {}



        }



        wall = new ImageView(a);          // theme gradient behind everything while nothing is playing



        wall.setScaleType(ImageView.ScaleType.FIT_XY);



        wall.setImageDrawable(ClaudeSet.bgFor(a));

        if (m == 1 || m == 2) wall.setImageDrawable(null);      // Radio / Music: the moving cosmos below is the wallpaper



        root.addView(wall, 0, new FrameLayout.LayoutParams(-1, -1));

        if (vid) {
            playCurtain = new View(a);
            playCurtain.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[] {0xee0a1124, 0xf2140d2a, 0xee060914}));
            playCurtain.setVisibility(View.GONE);
            playCurtain.setTranslationZ(52f);
            root.addView(playCurtain, new FrameLayout.LayoutParams(-1, -1));
        } else {
            playCurtain = null;
        }

        tuneHudV = new TextView(a);
        tuneHudV.setText("");
        tuneHudV.setTextColor(0xdcf8fafc);
        tuneHudV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 18));
        tuneHudV.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tuneHudV.setLetterSpacing(0.05f);
        tuneHudV.setSingleLine(true);
        tuneHudV.setGravity(Gravity.CENTER);
        tuneHudV.setPadding(s(a, 12), s(a, 4), s(a, 12), s(a, 4));
        tuneHudV.setBackground(null);
        tuneHudV.setShadowLayer(s(a, 6), 0f, s(a, 1), 0xcc000000);
        tuneHudV.setVisibility(View.GONE);
        tuneHudV.setTranslationZ(60f);
        FrameLayout.LayoutParams thp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        thp.topMargin = s(a, 54);
        root.addView(tuneHudV, thp);
        tuneBars = new BarsView(a);
        tuneBars.setVisibility(View.GONE);
        tuneBars.setTranslationZ(60f);
        FrameLayout.LayoutParams bpp = new FrameLayout.LayoutParams(s(a, 148), s(a, 148), Gravity.CENTER);
        bpp.topMargin = -s(a, 34);
        root.addView(tuneBars, bpp);



        if (m == 1 || m == 2) root.addView(new ClaudeCosmos(a), 1, new FrameLayout.LayoutParams(-1, -1));      // endless space flight, new theme on every beat



        if (vid) buildInfo(a, root, m);



        layer = root;



        if (m == 5) gridInit(a, root, card, bottom, ctr);



        showLang(a, lang);



        if (m == 5) {



            ClaudeIptv.prefetchEpg();



            ClaudeAutoTest.register(a);



            ClaudeIptv.warmAllTabsAsync(a.getApplicationContext());

            iptvAutoStarted = true;   // opening IPTV opens grid-first with LIVE pill focused (matches TV parity)

            iptvOpenTab(a, ClaudeIptv.tab);

        } else if (m == 3 || m == 4) {
            iptvBrowse = false;
            if (!shown.isEmpty()) {
                playShown(a, 0, m == 4 ? 1 : 0, 0);
            }
        }



        if (vid) {



            final int mm = m;



            int[] rm = m == 4 ? new int[] {3, 4} : (m == 5 || m >= 8) ? new int[0] : new int[] {m};



            for (int rmode : rm) {



                ClaudeRemote.refresh(a.getApplicationContext(), rmode, new ArrayList<String[]>(all), new ClaudeRemote.Done() {



                    @Override public void added(List<String[]> fresh) {



                        if (cur != mm || layer == null) return;



                        for (String[] f : fresh) mergeOne(f);



                        showLang(a, lang);



                        highlight(false);



                    }



                });



            }

            if (m == 4) {
                try {
                    ClaudeAdaptive.refresh(a.getApplicationContext(), new ClaudeAdaptive.Done() {
                        @Override public void added(List<String[]> unused) {
                            try {
                                if (cur != mm || layer == null) return;
                                List<String[]> fresh = ClaudeAdaptive.fresh(app != null ? app : a.getApplicationContext(), all);
                                if (fresh.isEmpty()) return;
                                for (String[] f : fresh) mergeOne(f);
                                showLang(a, lang);
                                highlight(false);
                            } catch (Throwable ignore) {}
                        }
                    });
                } catch (Throwable ignore) {}
            }



        }



        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();



        layer = root;
        attachLayer(a, root);
        refresh();



    }







    private static int cardW(Context c) {



        DisplayMetrics m = c.getResources().getDisplayMetrics();



        return Math.min(s(c, 1500), m.widthPixels - 40);



    }







    /** Next / previous channel (used by the vertical swipe in portrait). */



    public static void stepPublic(Activity a, int dir) {



        if (cur >= 1 && (layer != null || cur <= 2)) step(a, dir);



    }







    // ------------------------------------------------------------------------------ IPTV



    private static LinearLayout iptvChipsBox;



    private static int iptvLimit = 60;



    private static boolean moreBusy;



    private static String iptvEpg = "";







    // ------------------------------------------------------------ IPTV poster / logo grid



    private static ClaudeGrid gridScroll;



    private static android.widget.HorizontalScrollView topScrollRef;

    private static TextView gridMsg, gridPos;



    private static int stripFrom, stripTo;



    private static View iptvCard, iptvBottom, iptvCtr;



    private static View topCover;



    private static TextView iptvHeaderTitle;



    private static final int HDR = 40;



    private static int slotW = 176;







    static void updateIptvHeader() {



        if (iptvHeaderTitle != null) {



            String tabName = (ClaudeIptv.tab >= 0 && ClaudeIptv.tab < ClaudeIptv.TABS.length) ? ClaudeIptv.TABS[ClaudeIptv.tab] : "Live";



            String v = ClaudeIptv.view.length() == 0 ? "All Channels" : ClaudeIptv.view;



            iptvHeaderTitle.setText(tabName + "  \u2022  " + v);



        }



    }







    /** Header icon sizes for sections built outside this class (YT TV). */



    static void setTabSize(Activity a) {



        DisplayMetrics dmx = a.getResources().getDisplayMetrics();



        boolean portraitPhone = dmx.widthPixels < dmx.heightPixels && (dmx.widthPixels / dmx.density) < 600f;



        slotW = Math.round((dmx.widthPixels - s(a, 56)) / (portraitPhone ? 4.3f : 8f));



    }







    static View headTab(Activity a, int icon, int color, String label, View.OnClickListener l) {



        return roundTab(a, icon, color, label, false, l, null, true);



    }



    public static boolean isGridShowing() { return cur == 5 && iptvBrowse; }



    private static boolean iptvBrowse = true, stripDirty = true;
    static boolean isBrowsingIptv() { return cur == 5 && iptvBrowse; }

    private static long gridScrollAt;
    private static int gridLastY;

    /**
     * The list is really moving (its scroll position changed in the last quarter second). The grid's own isScrolling() also
     * stays true after a tap that merely stopped a fling (its "was flinging" flag is only cleared by a touch the grid itself
     * receives, never by one a card takes), and then every tap on a card, channel pill or Next / Previous was dropped.
     */
    private static boolean gridBusy() {
        return gridScroll != null && android.os.SystemClock.uptimeMillis() - gridScrollAt < 250;
    }
    static volatile java.util.List<String[]> sortedMarker;      // set by ClaudeIptv when a list is already in its final order







    private static void gridInit(Activity a, FrameLayout root, View card, View bottom, View ctr) {



        iptvCard = card;



        iptvBottom = bottom;



        iptvCtr = ctr;



        gridScroll = new ClaudeGrid(a);
        gridScrollAt = 0;
        gridLastY = 0;
        gridScroll.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            @Override public void onScrollChanged() {
                ClaudeGrid g = gridScroll;
                if (g != null && g.getScrollY() != gridLastY) {
                    gridLastY = g.getScrollY();
                    gridScrollAt = android.os.SystemClock.uptimeMillis();
                }
            }
        });



        gridScroll.setBackgroundColor(0x00000000);



        gridPos = text(a, "", 14, 0xf2f8fafc, true);
        gridPos.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 16));
        gridPos.setShadowLayer(4f, 0f, 1.5f, 0xbb000000);
        GradientDrawable gpBg = new GradientDrawable();
        gpBg.setColor(0x220c1c36);
        gpBg.setCornerRadius(1000f);
        gpBg.setStroke(Math.max(1, s(a, 1)), 0x66ffffff);
        gridPos.setBackground(gpBg);
        gridPos.setPadding(s(a, 12), s(a, 4), s(a, 12), s(a, 4));
        gridPos.setAlpha(0f);

        // Position micro-HUD cleanly below orbBar at TOP_END clear of all cards & top orbs
        int topOff = (cur == 5) ? Math.round(92 * a.getResources().getDisplayMetrics().density) : s(a, HDR);      // clear top orb bar cleanly in IPTV (orbBar bottom is ~90dp)
        FrameLayout.LayoutParams gpp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        if (cur == 5) {
            gpp.topMargin = topOff + s(a, 6);
            gpp.rightMargin = s(a, 28);
        } else {
            gpp.topMargin = s(a, 18);
            gpp.rightMargin = s(a, 28);
        }
        root.addView(gridPos, gpp);

        gridScroll.onScrolled(new ClaudeGrid.Scrolled() {
            @Override public void at(int p0, int p1, int total) {
                if (gridPos == null || !iptvBrowse || total < 40) return;
                gridPos.setText("\u2726 " + Math.min(total, p1 + 1) + "  \u00b7  " + Math.max(0, total - 1 - p1) + " left");
                boolean wasHidden = gridPos.getAlpha() <= 0.01f;
                gridPos.animate().cancel();
                gridPos.setAlpha(1f);
                if (wasHidden) gridPos.bringToFront();
                gridPos.animate().setStartDelay(1400).alpha(0f).setDuration(500).start();
            }
        });



        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);



        lp.topMargin = topOff;



        root.addView(gridScroll, Math.min(2, root.getChildCount()), lp);



        if (gridPos != null) gridPos.bringToFront();

        if (topScrollRef != null) topScrollRef.bringToFront();
        orbFront();



        topCover = new View(a);          // hides whatever Jio's own player left behind the tab row (e.g. DD News)



        topCover.setBackgroundColor(0x00000000);



        root.addView(topCover, 0, new FrameLayout.LayoutParams(-1, topOff, Gravity.TOP));



        iptvBrowse = true;



        stripDirty = true;



        applyBrowse();



    }







    private static void applyBrowse() {



        if (gridScroll == null) return;



        if (iptvBrowse) stripPinned = false;
        // owner 2026-11-30 (TV): whenever the channel list is shown, the focus is on the LIVE pill (middle one); LEFT / RIGHT move along the pills, DOWN goes to the cards
        IH.removeCallbacksAndMessages("tabsdef");
        if (iptvBrowse && !tabsFocused && !orbSearchOpen && !ClaudeSet.showing() && gridScroll != null && gridScroll.getCursor() < 0 && gridScroll.count() > 0) {
            gridScroll.setCursor(idx >= 0 && idx < gridScroll.count() ? idx : 0);
        }



        gridScroll.setVisibility(iptvBrowse ? View.VISIBLE : View.GONE);



        if (gridPos != null && !iptvBrowse) gridPos.setAlpha(0f);



        boolean imActive = useIm() && !ClaudeVideo.active() && !rescueVideoMode;
        if (videoHost != null) videoHost.setVisibility((!iptvBrowse && !imActive) ? View.VISIBLE : View.INVISIBLE);
        if (iptvHost != null) iptvHost.setVisibility((!iptvBrowse && imActive) ? View.VISIBLE : View.INVISIBLE);



        if (wall != null) wall.setVisibility(iptvBrowse ? View.VISIBLE : wall.getVisibility());



        if (topCover != null) {
            if (iptvBrowse) {
                topCover.setVisibility(View.VISIBLE);
            } else {
                topCover.setVisibility(View.GONE);
            }
        }
        // pre-Antigravity: never remove/re-add the video SurfaceView here; that destroyed its Surface (black screen)
        if (!iptvBrowse && wall != null && playing && ready) wall.setVisibility(View.GONE);

        if (topScrollRef != null && cur == 5) {      // the IPTV ribbon belongs to the list only: a channel playing full screen has no ribbon on it
            topScrollRef.setVisibility(iptvBrowse ? View.VISIBLE : View.GONE);
            if (iptvBrowse) topScrollRef.setAlpha(1f);
        }
        orbShow(cur == 5 && iptvBrowse);      // A16: the orb bar belongs to the grid only; a channel playing full screen has none



        int v = iptvBrowse ? View.GONE : View.VISIBLE;



        if (iptvCard != null) iptvCard.setVisibility(v);



        if (iptvBottom != null) iptvBottom.setVisibility(v);



        if (iptvCtr != null) iptvCtr.setVisibility(v);



    }







    /** Show the grid (stops what is playing) or the player with the round strip. */



    private static void gridShow(Activity a, boolean on) {
        IH.removeCallbacksAndMessages("zap");
        if (on && playing) {
            if (useIm() || cur == 5 || cur == 3 || cur == 4) {
                playing = paused = ready = false;
                nowUrl = "";
                vidToken++;
                clearTuneSelection();
                try { ClaudeImPlayer.softStop(); } catch (Throwable ignore) { ClaudeImPlayer.stop(); }
                try { ClaudeVideo.stop(); ClaudeVideo.setSurfacesVisible(false); } catch (Throwable ignoreV) {}
                rescueVideoMode = false;
                restoreVideoPreferredEngine();
            } else {
                stopAudio();
            }
            refresh();
        }



        iptvBrowse = on;
        if (playCurtain != null) {
            playCurtain.animate().cancel();
            playCurtain.setVisibility(View.GONE);
        }



        if (on) showOverlay(true);



        if (!on) {



            iptvStrip(a);



            overlayOn = true;



        }



        applyBrowse();



    }







    /** Back while watching goes to the grid first, then Home. */



    /** Back on the IPTV channel list (grid visible): straight to Home, nothing left playing or about to play (no black player in between). */
    static boolean iptvGridBackHome(Activity a) {
        if (cur != 5 || layer == null || ClaudeSet.showing()) return false;
        if (ClaudeIptv.inSeries) {
            ClaudeIptv.inSeries = false;
            iptvOpenTab(a, ClaudeIptv.tab);
            return true;
        }
        View curHost = iptvHost != null ? (View) iptvHost : (View) videoHost;
        boolean gridUp = iptvBrowse || (gridScroll != null && gridScroll.isShown() && (curHost == null || curHost.getVisibility() != View.VISIBLE));
        if (!gridUp) return false;
        iptvAutoStarted = true;
        vidToken++;
        bgSilencedInMode = false;
        IH.removeCallbacksAndMessages("tabsdef");
        IH.removeCallbacksAndMessages("zap");
        stopAudio();
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        ClaudeHome.show(a);
        return true;
    }

    static boolean iptvBackToGrid(Activity a, boolean up) {



        if (cur != 5 || layer == null || iptvBrowse || gridScroll == null) return false;



        if (up) {
            iptvAutoStarted = true;
            vidToken++;
            final int was = idx;
            gridShow(a, true);
            // back on the list with the cursor on the channel you were watching: pick another with the arrows + OK
            if (was >= 0) gridScroll.post(new Runnable() {
                @Override public void run() { if (gridScroll != null && iptvBrowse) gridScroll.setCursor(was, true); }
            });
        }



        return true;



    }







    static void iptvSwitchTab(final Activity a, final int targetTab) {



        if (targetTab < 0 || targetTab >= ClaudeIptv.TABS.length) return;



        if (playing && ClaudeIptv.tab == ClaudeIptv.RADIO && targetTab != ClaudeIptv.RADIO) {



            stopAudio();



            refresh();



        }



        ClaudeIptv.perf("tab step 0 start");
        iptvBrowse = true;



        showOverlay(true);
        ClaudeIptv.perf("tab step 1 showOverlay");


        applyBrowse();
        ClaudeIptv.perf("tab step 2 applyBrowse");


        ClaudeIptv.filterCountry = "";
        ClaudeIptv.filterLang = "";
        ClaudeIptv.filterGenre = "";
        ClaudeIptv.catId = "";

        ClaudeIptv.tab = targetTab;



        ClaudeIptv.save(a.getApplicationContext());
        ClaudeIptv.perf("tab step 3 save");


        updateIptvHeader();
        ClaudeIptv.perf("tab step 4 header");


        iptvOpenTab(a, targetTab);
        ClaudeIptv.perf("tab step 5 openTab done");



    }







    static void iptvPickCat(final Activity a, String id) {



        applyFilter(a, "", "", id);



    }







    static void iptvPickLanguage(final Activity a, final String language) {



        applyFilter(a, language, "All", "");



    }







    public static void applyFilter(final Activity a, final String language, final String genre, final String catId) {



        applyFilter(a, ClaudeIptv.filterCountry, language, genre, catId);



    }







    static void iptvReload(Activity a) {



        if (cur == 5 && layer != null) iptvOpenTab(a, ClaudeIptv.tab);



    }







    static int stripCenter = -1;
    static View stripPipe;

    /** IPTV only: the channel strip as a wheel, copied from the launcher's home row. The channel in the middle is big and
     *  straight, 5 each side get smaller, fainter and turn towards it. Left/Right turn it (nothing plays), OK plays the middle one.
     *  No ends (after the last channel comes the first); only ~13 tiles exist at a time, so 14,890 channels cost nothing. */
    static IptvWheel iptvWheel;
    private static long lastWheelOk;
    private static boolean iptvAutoStarted;

    /** IPTV's "home" channel: a main Hindi entertainment channel well inside the Hindi block of the list, so the
     *  channels left and right of it are Hindi too (the list's far end is foreign channels). */
    static int hindiHome() {
        int n = shown == null ? 0 : shown.size();
        if (n == 0) return 0;
        String[] pref = {"star plus", "starplus", "sony entertainment", "sony tv", "colors tv", "colors hd", "zee tv", "&tv", "sony sab", "star bharat"};
        for (int pass = 0; pass < 2; pass++) {
            for (String p : pref) {
                for (int i = pass == 0 ? 10 : 0; i < n; i++) {
                    String nm = shown.get(i)[1];
                    if (nm != null && nm.toLowerCase(java.util.Locale.US).contains(p)) return i;
                }
            }
        }
        return Math.min(n - 1, 15);
    }
    private static boolean wheelWasUp;

    private static int wheelTilePx(Activity a) {
        if (cur == 5 || cur == 4 || cur == 3) {
            android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
            return Math.max(Math.round(148 * dm.density), Math.round(290f * Math.min(dm.widthPixels, dm.heightPixels) / 1080f));
        }
        return (cur == 1 || cur == 2) ? s(a, 320) : s(a, 172);
    }

    private static float wheelStepPx(Activity a) {
        if (cur == 5 || cur == 4 || cur == 3) {
            return Math.max(s(a, 360), wheelTilePx(a) * 1.12f);
        }
        return (cur == 1 || cur == 2) ? s(a, 360) : s(a, 300);
    }

    private static boolean tuneHudIsLoading;

    private static String tuneHudLabel() {
        if (cur == 5) {
            if (ClaudeIptv.tab == ClaudeIptv.MOVIES) return "Loading movie…";
            if (ClaudeIptv.tab == ClaudeIptv.SERIES) return "Loading series…";
            if (ClaudeIptv.tab == ClaudeIptv.RADIO) return "Tuning radio…";
            return "Tuning channel…";
        }
        if (cur == 1 || cur == 2) return "Tuning radio…";
        return "Tuning channel…";
    }

    private static void showTuneSelection(final String name, final String url) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            OH.post(new Runnable() {
                @Override public void run() { showTuneSelection(name, url); }
            });
            return;
        }
        pendingUrl = url == null ? "" : url;
        pendingName = name == null ? "" : cleanDisplayTitle(name);
        tuneHudIsLoading = false;
        if (playCurtain != null) { playCurtain.animate().cancel(); playCurtain.setVisibility(View.GONE); }
        if (tuneHudV != null) tuneHudV.setVisibility(View.GONE);
        if (tuneBars != null) tuneBars.setVisibility(View.GONE);
        if (iptvWheel != null) iptvWheel.refreshRings();
    }

    private static void fadePlayCurtainOut() {
        final View pc = playCurtain;
        if (pc == null || pc.getVisibility() != View.VISIBLE) return;
        pc.animate().cancel();
        pc.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
            @Override public void run() {
                if (pc == playCurtain && pendingUrl.length() == 0 && pendingName.length() == 0) {
                    pc.setVisibility(View.GONE);
                    pc.setAlpha(1f);
                }
            }
        }).start();
    }

    private static void clearTuneSelection() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            OH.post(new Runnable() {
                @Override public void run() { clearTuneSelection(); }
            });
            return;
        }
        pendingUrl = "";
        pendingName = "";
        tuneHudIsLoading = false;
        if (tuneHudV != null) tuneHudV.setVisibility(View.GONE);
        if (tuneBars != null) tuneBars.setVisibility(View.GONE);
        fadePlayCurtainOut();
        if (iptvWheel != null) iptvWheel.refreshRings();
    }

    // ---- A15: brightness (left half) and volume (right half) by a vertical swipe; horizontal swipes still change channel ----
    private static float lvX, lvY, lvBase;
    private static int lvMode;                   // 0 undecided, 1 brightness, 2 volume, -1 not a level swipe
    private static boolean lvJustEngaged;
    private static android.widget.TextView lvHud;
    private static final Runnable LV_HIDE = new Runnable() {
        @Override public void run() { if (lvHud != null) lvHud.setVisibility(View.GONE); }
    };

    private static float lvBright(Activity a) {
        try {
            float b = a.getWindow().getAttributes().screenBrightness;
            if (b >= 0f) return b;
            return android.provider.Settings.System.getInt(a.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (Throwable t) { return 0.5f; }
    }

    private static float lvVol(Activity a) {
        try {
            AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
            return am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        } catch (Throwable t) { return 0.5f; }
    }

    private static void lvShow(Activity a, boolean bright, float level) {
        if (true) { ClaudeSideBar.show(a, bright, level); return; }      // owner: modern side bars (brightness left, volume right)
        try {
            if (lvHud == null || lvHud.getParent() == null) {
                lvHud = new android.widget.TextView(a);
                lvHud.setTextColor(0xffffffff);
                lvHud.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                lvHud.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 26));
                lvHud.setGravity(Gravity.CENTER);
                lvHud.setPadding(s(a, 22), s(a, 14), s(a, 22), s(a, 14));
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(0xaa101828);
                g.setCornerRadius(s(a, 26));
                lvHud.setBackground(g);
                lvHud.setTranslationZ(80f);
                android.view.ViewGroup host = (tuneHudV != null && tuneHudV.getParent() instanceof FrameLayout) ? (android.view.ViewGroup) tuneHudV.getParent() : (android.view.ViewGroup) a.findViewById(android.R.id.content);
                host.addView(lvHud, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP));
                ((FrameLayout.LayoutParams) lvHud.getLayoutParams()).topMargin = s(a, 80);
            }
            int pct = Math.round(level * 100f);
            int n = Math.round(level * 12f);
            StringBuilder sb = new StringBuilder(bright ? "Brightness  " : "Volume  ");
            for (int i = 0; i < 12; i++) sb.append(i < n ? '|' : '.');
            sb.append("  ").append(pct).append('%');
            lvHud.setText(sb);
            lvHud.setVisibility(View.VISIBLE);
            OH.removeCallbacks(LV_HIDE);
            OH.postDelayed(LV_HIDE, 900);
        } catch (Throwable ignore) {}
    }

    static boolean levelSwipe(Activity a, MotionEvent e, View v) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lvX = e.getX(); lvY = e.getY(); lvMode = 0;
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (lvMode < 0) return false;
                float dx = e.getX() - lvX, dy = e.getY() - lvY;
                if (lvMode == 0) {
                    if (Math.abs(dy) > s(a, 18) && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                        boolean left = lvX < v.getWidth() / 2f;
                        lvMode = left ? 1 : 2;
                        lvBase = left ? lvBright(a) : lvVol(a);
                        lvY = e.getY();
                        lvJustEngaged = true;
                    } else {
                        if (Math.abs(dx) > s(a, 30)) lvMode = -1;
                        return false;
                    }
                }
                float level = Math.max(0f, Math.min(1f, lvBase - (e.getY() - lvY) / (v.getHeight() * 0.55f)));
                if (lvMode == 1) {
                    android.view.WindowManager.LayoutParams lp = a.getWindow().getAttributes();
                    lp.screenBrightness = Math.max(0.02f, level);
                    a.getWindow().setAttributes(lp);
                } else {
                    try {
                        AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
                    } catch (Throwable ignore) {}
                }
                lvShow(a, lvMode == 1, level);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean was = lvMode > 0;
                lvMode = 0;
                return was;
            }
            default:
                return lvMode > 0;
        }
    }

    /** Sleek 3D crystal mirror orb playback loader above the translucent status pill (zero per-frame allocations). */
    static final class BarsView extends View {
        private final android.graphics.Paint bp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final OrbitArt art = new OrbitArt();
        private final android.graphics.Path playPath = new android.graphics.Path();
        private float lastR = -1f, lastCx = -1f, lastCy = -1f;
        BarsView(Context c) {
            super(c);
            bp.setStyle(android.graphics.Paint.Style.FILL);
        }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float t = android.os.SystemClock.uptimeMillis() / 1000f;
            float r = Math.min(w, h) * 0.25f;
            float cx = w / 2f, cy = h / 2f;
            drawOrbitLoader(cv, bp, art, cx, cy, r, t);
            if (r != lastR || cx != lastCx || cy != lastCy) {
                lastR = r; lastCx = cx; lastCy = cy;
                float g = r * 0.36f;
                playPath.reset();
                playPath.moveTo(cx - g * 0.50f, cy - g * 0.82f);
                playPath.lineTo(cx + g * 0.96f, cy);
                playPath.lineTo(cx - g * 0.50f, cy + g * 0.82f);
                playPath.close();
            }
            bp.setShader(null);
            bp.setStyle(android.graphics.Paint.Style.FILL);
            bp.setColor(0xf2f8fafc);
            cv.drawPath(playPath, bp);
            boolean active = tuneHudIsLoading || (playing && !ready) || (pendingUrl != null && pendingUrl.length() > 0);
            if (active && getVisibility() == View.VISIBLE && isAttachedToWindow() && ClaudeLife.visible) postInvalidateOnAnimation();
        }
    }

    static final class IptvWheel extends android.widget.FrameLayout {
        private static final float CENTER = 1.10f, MAXSHOWN = 10.4f;     // 10 channels each side: corner to corner

        private static float scaleAt(float a) {
            return a < 1f ? CENTER + (0.80f - CENTER) * a : 0.80f * (float) Math.pow(0.87, a - 1f);
        }

        private static float turnAt(float a) {
            return a < 1f ? 14f * a : Math.min(22f, 14f + 3f * (a - 1f));        // a light turn: the pills stay readable
        }

        private static float widthAt(float a, float tw) {
            return tw * scaleAt(a) * (float) Math.cos(Math.toRadians(turnAt(a)));
        }

        /** Where a pill sits: each one right next to the one before it, plus a small gap. */
        private static float offsetAt(float a, float tw, float gap) {
            int k = (int) Math.floor(a);
            float o = 0f, prev = 0f;
            for (int j = 1; j <= k + 1; j++) {
                float nxt = o + (widthAt(j - 1, tw) + widthAt(j, tw)) / 2f + gap;
                if (j == k + 1) return o + (nxt - o) * (a - k);
                o = nxt;
            }
            return o;
        }
        private final Activity act;
        private final float dens;
        private final java.util.HashMap<Integer, View> tiles = new java.util.HashMap<Integer, View>();
        private final java.util.HashMap<View, Integer> ringState = new java.util.HashMap<View, Integer>();
        private final java.util.ArrayList<View> recyclePool = new java.util.ArrayList<View>();
        private float pos, vel;
        private int target;
        private boolean running, dragging;
        private long lastNanos;
        private float downX, dragStartPos;
        private List<String[]> listRef;
        private int listSize = -1;

        IptvWheel(Activity a) {
            super(a);
            act = a;
            dens = a.getResources().getDisplayMetrics().density;
            setClipChildren(false);
            setClipToPadding(false);
        }

        private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

        private int n() { return shown == null ? 0 : shown.size(); }

        private boolean wrap() { return n() >= 12; }

        private static int mod(int k, int n) { return ((k % n) + n) % n; }

        int selected() {
            int n = n();
            return n == 0 ? 0 : (wrap() ? mod(target, n) : Math.max(0, Math.min(n - 1, target)));
        }

        boolean sameList() { return listRef == shown && listSize == n(); }

        /** The list changed: build the wheel again around the playing channel. */
        void reload() {
            for (View v : tiles.values()) {
                v.setVisibility(View.GONE);
                v.setTag(null);
                if (recyclePool.size() < 32) {
                    recyclePool.add(v);
                } else {
                    removeView(v);
                }
            }
            tiles.clear();
            ringState.clear();
            listRef = shown;
            listSize = n();
            int n = n();
            if (n == 0) return;
            int c = idx >= 0 && idx < n ? idx : (cur == 5 ? hindiHome() : 0);
            target = c;
            pos = c;
            vel = 0;
            ensure();
            apply();
            if (stripPipe != null) stripPipe.invalidate();
        }

        void setCenter(int i, boolean animate) {
            int n = n();
            if (n == 0) return;
            i = Math.max(0, Math.min(n - 1, i));
            if (wrap()) {
                int d = mod(i - mod(target, n), n);
                if (d > n / 2) d -= n;
                target += d;
            } else {
                target = i;
            }
            if (stripPipe != null) stripPipe.invalidate();
            if (!animate || Math.abs(target - pos) > 40f) {
                pos = target;
                vel = 0;
                ensure();
                apply();
            } else {
                kick();
            }
        }

        void step(int d) {
            int n = n();
            if (n == 0) return;
            target += d;
            if (!wrap()) target = Math.max(0, Math.min(n - 1, target));
            if (target - pos > 4f) pos = target - 4f;            // a held key: the wheel keeps up with the presses
            if (pos - target > 4f) pos = target + 4f;
            if (stripPipe != null) stripPipe.invalidate();
            kick();
        }

        void playCenter() {
            int n = n();
            if (n == 0) return;
            int c = selected();
            if (playing && c == idx) {
                if (cur == 1 || cur == 2) toggle(act);
                return;
            }
            playShown(act, c, 0, 0);
        }

        void refreshRings() {
            ringState.clear();
            apply();
        }

        // ---- tiles ----------------------------------------------------------------------------------------------------

        private void ensure() {
            int n = n();
            if (n == 0) return;
            int c = Math.round(pos);
            java.util.Iterator<java.util.Map.Entry<Integer, View>> it = tiles.entrySet().iterator();
            while (it.hasNext()) {
                java.util.Map.Entry<Integer, View> e = it.next();
                if (Math.abs(e.getKey() - c) > 14) {
                    View rv = e.getValue();
                    rv.setVisibility(View.GONE);
                    rv.setTag(null);
                    ringState.remove(rv);
                    if (recyclePool.size() < 32) {
                        recyclePool.add(rv);
                    } else {
                        removeView(rv);
                    }
                    it.remove();
                }
            }
            for (int k = c - 11; k <= c + 11; k++) {
                if (tiles.containsKey(k)) continue;
                if (!wrap() && (k < 0 || k >= n)) continue;
                int itemIdx = mod(k, n);
                View v = recyclePool.isEmpty() ? null : recyclePool.remove(recyclePool.size() - 1);
                if (v == null) {
                    v = bubble(act, itemIdx);
                    v.setFocusable(false);
                    v.setFocusableInTouchMode(false);
                    v.setVisibility(View.INVISIBLE);
                    android.widget.FrameLayout.LayoutParams tlp = new android.widget.FrameLayout.LayoutParams(
                            -2, -2, (cur == 5 || cur == 4 || cur == 3) ? (Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) : Gravity.CENTER);
                    if (cur == 5 || cur == 4 || cur == 3) tlp.bottomMargin = s(act, 2);
                    addView(v, tlp);
                } else {
                    bindBubble(act, v, itemIdx);
                    v.setVisibility(View.INVISIBLE);
                }
                tiles.put(k, v);
            }
        }

        private void ring(View v, boolean centre) {
            View c = v.findViewWithTag("c");
            if (!(c instanceof ImageView)) return;
            boolean pend = pendingUrl != null && !pendingUrl.isEmpty() && pendingUrl.equals(v.getTag()) && !ready;
            boolean on = playing && nowUrl != null && nowUrl.equals(v.getTag());
            int want = pend ? 3 : centre ? 2 : on ? 1 : 0;
            Integer had = ringState.get(v);
            if (had != null && had == want) return;
            ringState.put(v, want);
            GradientDrawable r = null;
            if (want > 0) {
                r = new GradientDrawable();
                r.setShape(GradientDrawable.RECTANGLE);
                r.setColor(0x00000000);
                float baseW = c.getWidth() > 0 ? c.getWidth() : wheelTilePx(act);
                r.setCornerRadius(Math.max(12f, baseW * 0.22f));
                int strokeCol = want == 3 ? 0xff22d3ee : want == 2 ? 0xfffacc15 : 0xccffffff;
                int strokePx = Math.max(2, Math.round(2f * dens));
                r.setStroke(strokePx, strokeCol);
            }
            ((ImageView) c).setForeground(r);
        }

        private void apply() {
            if (getWidth() == 0) return;
            float lean = clamp(-vel * 4f, -9f, 9f);
            for (java.util.Map.Entry<Integer, View> e : tiles.entrySet()) {
                View v = e.getValue();
                float u = e.getKey() - pos, a = Math.abs(u), sign = u < 0 ? -1f : 1f;
                if (a > MAXSHOWN) {
                    if (v.getVisibility() != View.INVISIBLE) v.setVisibility(View.INVISIBLE);
                    continue;
                }
                if (v.getVisibility() != View.VISIBLE) v.setVisibility(View.VISIBLE);
                if (v.getLayerType() != View.LAYER_TYPE_HARDWARE) v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                float tw = wheelStepPx(act);                     // fixed step matching active wheel mode (compact for Radio, wide for IPTV)
                // spread over the whole width: the 10th channel each side sits at the screen's corner
                float half = Math.max(tw, getWidth() / 2f - tw * ((cur == 1 || cur == 2) ? 0.45f : 0.30f));
                float first = tw * 0.80f, rest = Math.max(tw * 0.20f, (half - first) / 9f);
                float off = first * Math.min(a, 1f) + rest * clamp(a - 1f, 0f, 9.4f);
                float sc = a < 1f ? CENTER + (0.80f - CENTER) * a : Math.max(0.42f, 0.80f - 0.042f * (a - 1f));
                v.setPivotX(v.getWidth() / 2f);
                v.setPivotY((cur == 5 || cur == 4 || cur == 3) ? v.getHeight() : v.getHeight() / 2f);
                v.setCameraDistance(tw * 4.5f);                  // short camera: the turn reads as real 3D, like the launcher
                v.setTranslationX(sign * off);
                v.setScaleX(sc);
                v.setScaleY(sc);
                float turn = a < 1f ? 30f * a : Math.min(62f, 30f + 11f * (a - 1f));       // far ones turn more: narrower, less overlap
                v.setRotationY(-sign * turn + (a < 0.5f ? 0f : lean));
                float edge = a > MAXSHOWN - 0.9f ? Math.max(0f, (MAXSHOWN - a) / 0.9f) : 1f;
                float al = (a < 1f ? 1f - 0.08f * a : Math.max(0.45f, 0.92f - 0.05f * (a - 1f))) * edge;
                v.setAlpha(clamp(al, 0f, 1f));
                v.setTranslationZ((MAXSHOWN + 1f - a) * dens);       // the nearer the middle, the more on top (they overlap like a fan)
                ring(v, a < 0.35f);
            }
        }

        // ---- spring ---------------------------------------------------------------------------------------------------

        private void kick() {
            if (running) return;
            running = true;
            lastNanos = 0;
            post(new Runnable() {
                @Override public void run() { android.view.Choreographer.getInstance().postFrameCallback(frame); }
            });
        }

        private final android.view.Choreographer.FrameCallback frame = new android.view.Choreographer.FrameCallback() {
            @Override public void doFrame(long nanos) {
                if (!running || dragging || !isAttachedToWindow()) {
                    running = false;
                    return;
                }
                float dt = lastNanos == 0 ? 0.016f : Math.min(0.05f, (nanos - lastNanos) / 1e9f);
                lastNanos = nanos;
                final float k = 640f, c = 2f * (float) Math.sqrt(k) * 0.86f;          // fast, with a small settle
                int steps = Math.max(1, (int) Math.ceil(dt / 0.008f));
                float h = dt / steps;
                for (int i = 0; i < steps; i++) {
                    float acc = k * (target - pos) - c * vel;
                    vel += acc * h;
                    pos += vel * h;
                }
                ensure();
                apply();
                if (Math.abs(target - pos) < 0.0008f && Math.abs(vel) < 0.01f) {
                    pos = target;
                    vel = 0;
                    running = false;
                    ensure();
                    apply();
                } else {
                    android.view.Choreographer.getInstance().postFrameCallback(this);
                }
            }
        };

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            ensure();
            apply();
        }

        @Override protected void onDetachedFromWindow() {
            running = false;
            super.onDetachedFromWindow();
        }

        // ---- a finger can drag it ----------------------------------------------------------------------------------------

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    OH.removeCallbacksAndMessages(null);
                    running = false;
                    vel = 0f;
                    downX = e.getX();
                    dragStartPos = pos;
                    dragging = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && Math.abs(e.getX() - downX) > slop) { dragging = true; return true; }
                    break;
                default:
                    break;
            }
            return false;
        }

        private android.view.VelocityTracker vt;

        @Override public boolean onTouchEvent(MotionEvent e) {
            float per = s(act, 95);              // TABLET: a short finger move passes a channel (was 200: slow)
            if (vt == null) vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    OH.removeCallbacksAndMessages(null);
                    running = false;
                    vel = 0f;
                    downX = e.getX();
                    dragStartPos = pos;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    // a touch that began on a gap (no child took the DOWN) comes straight here and never passes
                    // onInterceptTouchEvent again: start the drag here too, or the wheel would not move at all
                    if (!dragging && Math.abs(e.getX() - downX) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        dragging = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging) {
                        pos = dragStartPos - (e.getX() - downX) / per;
                        target = Math.round(pos);
                        vel = 0;
                        ensure();
                        apply();
                        if (stripPipe != null) stripPipe.invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        // fling: a quick flick runs on through many channels, like a phone list
                        float vTiles = 0f;
                        if (e.getActionMasked() == MotionEvent.ACTION_UP && vt != null) {
                            vt.computeCurrentVelocity(1000);
                            vTiles = clamp(-vt.getXVelocity() / per, -28f, 28f);
                        }
                        vel = vTiles;
                        float fly = vTiles * 0.30f;
                        target = Math.round(pos + fly);
                        int n = n();
                        if (!wrap() && n > 0) target = Math.max(0, Math.min(n - 1, target));
                        dragging = false;
                        kick();
                    }
                    if (vt != null) { vt.recycle(); vt = null; }
                    if (!stripPinned) hideLater();
                    return true;
                default:
                    return true;
            }
        }
    }

    /** OK / Left / Right / Up / Down / Info / Guide on the IPTV / S.TV player while the wheel exists. */
    private static boolean wheelKey(Activity a, KeyEvent e, int k) {
        boolean lr = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean wheelUp = overlayOn && reallyVisible(iptvWheel);
        if ((cur == 1 || cur == 2) && k == KeyEvent.KEYCODE_DPAD_UP) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) toggle(a);
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (wheelUp) iptvStripShow(false);
                if (tapPanel != null) {
                    showInfo(false);
                    keepPanel();
                    if (mxPlayItem != null) mxPlayItem.requestFocus();
                } else {
                    ClaudeSet.section = (cur == 5) ? "IPTV" : "STV";
                    ClaudeSet.show(a);
                }
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                iptvStripShow(!wheelUp);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_GUIDE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                iptvStripShow(!wheelUp);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_INFO || k == KeyEvent.KEYCODE_PROG_RED) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (wheelUp) iptvStripShow(false);
                if (tapPanel != null) {
                    showInfo(false);
                    keepPanel();
                    if (mxPlayItem != null) mxPlayItem.requestFocus();
                }
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (k == KeyEvent.KEYCODE_MEDIA_PLAY) setPlayState(a, true);
                else if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) setPlayState(a, false);
                else toggle(a);
                if (tapPanel != null) {
                    showInfo(false);
                    keepPanel();
                    if (mxPlayItem != null) mxPlayItem.requestFocus();
                }
            }
            return true;
        }
        if (lr) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (cur == 4) {
                    // S.TV: show wheel smoothly without pinning and auto-tune hovered channel after rapid-zap settle
                    if (!wheelUp) {
                        hideStaleLoading();
                        showOverlay(true);
                        stripPinned = false;
                    }
                    if (!stripPinned) hideLater();
                    int rep = e.getRepeatCount();
                    int st = rep < 6 ? 1 : rep < 20 ? 2 : rep < 50 ? 4 : 9;
                    final int wDir = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                    iptvWheel.step(wDir * st);
                    final Activity fa = a;
                    IH.removeCallbacksAndMessages("wheelzap");
                    IH.postAtTime(new Runnable() {
                        @Override public void run() {
                            if (cur == 4 && iptvWheel != null && shown != null && !shown.isEmpty()) {
                                int sel = iptvWheel.selected();
                                if (!playing || sel != idx) playShown(fa, sel, wDir, 0);
                                if (!stripPinned) hideLater();
                            }
                        }
                    }, "wheelzap", android.os.SystemClock.uptimeMillis() + 240L);
                    return true;
                }
                if (!wheelUp) iptvStripShow(true);
                else if (!stripPinned) hideLater();
                int rep = e.getRepeatCount();
                int st = rep < 6 ? 1 : rep < 20 ? 2 : rep < 50 ? 4 : 9;
                iptvWheel.step(k == KeyEvent.KEYCODE_DPAD_RIGHT ? st : -st);
            }
            return true;
        }
        if (ok) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                IH.removeCallbacksAndMessages("okbar");
                IH.removeCallbacksAndMessages("wheelzap");
                lastWheelOk = 0;
                if (wheelUp) {
                    if (iptvWheel.selected() != idx) {
                        iptvWheel.playCenter();
                        if (!stripPinned) hideLater();
                    } else {
                        iptvStripShow(false);
                        if (tapPanel != null) {
                            showInfo(false);
                            keepPanel();
                            if (mxPlayItem != null) mxPlayItem.requestFocus();
                        }
                    }
                } else {
                    if (tapPanel != null) {
                        showInfo(false);
                        keepPanel();
                        if (mxPlayItem != null) mxPlayItem.requestFocus();
                    } else {
                        toggle(a);
                    }
                }
            }
            return true;
        }
        return false;
    }

    /** Shows or hides the wheel; shown, it stays until the next double OK and sits on the playing channel. */
    /** on screen for real: shown, and not faded out (the overlay fades to alpha 0 without always clearing overlayOn) */
    static boolean wheelUpAtDown;
    static long lastVhDown;

    static boolean reallyVisible(View v) {
        if (v == null || !v.isShown() || v.getWidth() == 0) return false;
        float al = 1f;
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) al *= ((View) p).getAlpha();
        return al > 0.3f;
    }

    /** A16b: the loading indicator + pill must never sit over a channel that is already playing. */
    private static void hideStaleLoading() {
        try {
            if (cur >= 3 && playing && ready && (pendingUrl.length() > 0 || tuneHudIsLoading
                    || (tuneBars != null && tuneBars.getVisibility() == View.VISIBLE)
                    || (tuneHudV != null && tuneHudV.getVisibility() == View.VISIBLE
                        && ("Loading".contentEquals(tuneHudV.getText())
                            || String.valueOf(tuneHudV.getText()).startsWith("Tuning ")
                            || String.valueOf(tuneHudV.getText()).startsWith("Loading "))))) {
                clearTuneSelection();
            }
        } catch (Throwable ignore) {}
    }

    private static void iptvStripShow(boolean on) {
        hideStaleLoading();
        if (on) hideInfo();
        showOverlay(on);
        stripPinned = on && overlayOn;
        if (overlayOn) {
            OH.removeCallbacksAndMessages(null);
            if (iptvWheel != null) {
                // Keep the channel wheel above vh, playCurtain (52f), and tapPanel (40f).
                try { for (View ov : overlay) ov.bringToFront(); } catch (Throwable ignoreFront) {}
                try { View sp = (View) iptvWheel.getParent(); sp.bringToFront(); sp.setTranslationZ(55f); } catch (Throwable ignoreFront) {}
                // the video SurfaceView (in the content view) clears its area when it draws after our layer: draw our layer last
                try {
                    View top = iptvWheel;
                    while (top.getParent() instanceof View && ((View) top.getParent()).getParent() instanceof View) top = (View) top.getParent();
                    if (top.getParent() instanceof ViewGroup) { ViewGroup dec = (ViewGroup) top.getParent(); if (dec.indexOfChild(top) != dec.getChildCount() - 1) top.bringToFront(); }
                    android.util.Log.d("STVTAP", "wheel root " + top.getClass().getSimpleName() + " idx=" + ((ViewGroup) top.getParent()).indexOfChild(top) + "/" + ((ViewGroup) top.getParent()).getChildCount());
                } catch (Throwable ignoreFront) {}
                if (!iptvWheel.sameList()) iptvWheel.reload();
                else iptvWheel.setCenter(idx >= 0 ? idx : (cur == 5 ? hindiHome() : iptvWheel.selected()), false);
            }
        }
    }

    /** Thin bar under the channel strip: the bright part is where the strip is in the whole list. Drag or tap to jump. */
    static final class StripPipe extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final Activity act;
        StripPipe(Activity a) { super(a); act = a; setClickable(true); }

        private float pos() {
            int n = shown == null ? 0 : shown.size();
            if (n <= 1) return 0f;
            if (iptvWheel != null) return Math.max(0f, Math.min(1f, iptvWheel.selected() / (float) (n - 1)));
            float frac = 0f;
            if (bubScroll != null && bubbles != null) {
                int range = Math.max(1, bubbles.getWidth() - bubScroll.getWidth());
                frac = Math.max(0f, Math.min(1f, bubScroll.getScrollX() / (float) range));
            }
            float at = stripFrom + frac * Math.max(0, stripTo - stripFrom - 1);
            return Math.max(0f, Math.min(1f, at / (n - 1)));
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            // owner 2026-11-30: a playing movie / episode already has its own playback progress bar: no second "list position" bar
            if (cur == 5 && (ClaudeIptv.tab == 1 || ClaudeIptv.tab == 2) && !iptvBrowse) return;
            float w = getWidth(), h = getHeight(), th = Math.max(4f, h * 0.16f), y = h * 0.74f;
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0x24ffffff);
            cv.drawRoundRect(0, y - th / 2f, w, y + th / 2f, th, th, p);
            int n = shown == null ? 0 : shown.size();
            float tw = Math.max(h * 1.4f, w * Math.min(1f, 40f / Math.max(1, n)));
            float x = pos() * (w - tw);
            p.setShader(new android.graphics.LinearGradient(x, 0, x + tw, 0,
                    new int[]{0xffff2e93, 0xffa855f7, 0xff00f5d4, 0xfffacc15}, null, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(x, y - th * 0.85f, x + tw, y + th * 0.85f, th, th, p);
            p.setShader(null);
            if (n > 0) {
                float ts = Math.max(11f, h * 0.36f);
                p.setTextSize(ts);
                p.setFakeBoldText(true);
                String lab = (Math.round(pos() * (n - 1)) + 1) + " / " + n;
                float lw = p.measureText(lab);
                float padX = ts * 0.55f, padY = ts * 0.18f;
                float pillH = ts + 2f * padY;
                float lx = Math.max(padX + 2f, Math.min(w - lw - padX - 2f, x + tw / 2f - lw / 2f));
                float by = Math.max(pillH + 2f, y - th - 2f);
                android.graphics.RectF pillR = new android.graphics.RectF(lx - padX, by - pillH, lx + lw + padX, by);
                float rad = pillR.height() / 2f;
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(0x260c1c36);
                cv.drawRoundRect(pillR, rad, rad, p);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(1.2f);
                p.setColor(0x66ffffff);
                cv.drawRoundRect(pillR, rad, rad, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(0xf2f8fafc);
                cv.drawText(lab, lx, by - padY - ts * 0.08f, p);
                p.setFakeBoldText(false);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int n = shown == null ? 0 : shown.size();
            if (n <= 1) return true;
            OH.removeCallbacksAndMessages(null);
            float frac = Math.max(0f, Math.min(1f, ev.getX() / Math.max(1f, getWidth())));
            int target = Math.round(frac * (n - 1));
            int act2 = ev.getActionMasked();
            if (iptvWheel != null) {
                if (act2 == MotionEvent.ACTION_MOVE || act2 == MotionEvent.ACTION_DOWN || act2 == MotionEvent.ACTION_UP) {
                    iptvWheel.setCenter(target, false);
                    invalidate();
                }
                if ((act2 == MotionEvent.ACTION_UP || act2 == MotionEvent.ACTION_CANCEL) && !stripPinned) hideLater();
                return true;
            }
            if (act2 == MotionEvent.ACTION_MOVE || act2 == MotionEvent.ACTION_DOWN || act2 == MotionEvent.ACTION_UP) {
                if (target < stripFrom || target >= stripTo || act2 == MotionEvent.ACTION_UP) {
                    stripCenter = target;
                    stripDirty = true;
                    iptvStrip(act);
                    if (bubScroll != null && bubbles != null) {
                        final int off = target - stripFrom;
                        bubScroll.post(new Runnable() {
                            @Override public void run() {
                                if (bubbles != null && off >= 0 && off < bubbles.getChildCount()) {
                                    View b = bubbles.getChildAt(off);
                                    bubScroll.scrollTo(Math.max(0, b.getLeft() - bubScroll.getWidth() / 2 + b.getWidth() / 2), 0);
                                }
                            }
                        });
                    }
                }
                invalidate();
            }
            if ((act2 == MotionEvent.ACTION_UP || act2 == MotionEvent.ACTION_CANCEL) && !stripPinned) hideLater();
            return true;
        }
    }

    /** The strip turns like the launcher's wheel: the tiles lean towards the middle and fade the further they are. */
    private static void stripFx() {
        if (bubScroll == null || bubbles == null || cur != 5) return;
        float mid = bubScroll.getScrollX() + bubScroll.getWidth() / 2f;
        for (int i = 0; i < bubbles.getChildCount(); i++) {
            View c = bubbles.getChildAt(i);
            float w = Math.max(1, c.getWidth());
            float u = ((c.getLeft() + w / 2f) - mid) / w;           // tiles away from the middle
            float a = Math.abs(u);
            float s = u < 0 ? -1f : 1f;
            c.setCameraDistance(c.getResources().getDisplayMetrics().density * 4200f);
            c.setRotationY(-s * Math.min(30f, 9f * a));
            c.setAlpha(Math.max(0.35f, 1f - 0.11f * Math.max(0f, a - 1.2f)));
            c.setTranslationY(Math.min(18f, 4f * a) * c.getResources().getDisplayMetrics().density);
        }
    }

    private static void iptvStrip(Activity a) {

        if (iptvWheel != null) {
            if (stripDirty || !iptvWheel.sameList()) iptvWheel.reload();
            stripDirty = false;
            return;
        }

        if (bubbles == null) return;



        int sc0 = stripCenter >= 0 ? stripCenter : idx;
        if (!stripDirty && (sc0 < 0 || (sc0 >= stripFrom && sc0 < stripTo))) return;



        stripDirty = false;



        bubbles.removeAllViews();



        int from = Math.max(0, (sc0 < 0 ? 0 : sc0) - 12), to = Math.min(shown.size(), from + 40);      // built on the UI thread: keep it small



        stripFrom = from;



        stripTo = to;



        for (int i = from; i < to; i++) bubbles.addView(bubble(a, i));



        if (bubScroll != null) bubScroll.scrollTo(0, 0);
        if (stripPipe != null) stripPipe.invalidate();



        highlight(false);



    }







    private static void gridFill(final Activity a) {



        if (gridScroll == null) return;

        // IPTV opened with nothing playing: start on a Hindi entertainment channel, not on the first one of 14,890
        if (cur == 5 && !iptvAutoStarted && !playing && iptvBrowse && layer != null && !ClaudeHome.showing() && ClaudeIptv.tab == ClaudeIptv.LIVE && shown.size() > 20) {
            iptvAutoStarted = true;
            final int home = hindiHome();
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override public void run() { if (cur == 5 && !playing && iptvBrowse && layer != null && !ClaudeHome.showing()) playShown(a, home, 0, 0); }
            });
        }



        DisplayMetrics dm = a.getResources().getDisplayMetrics();



        int W = dm.widthPixels, sp = Math.min(W, dm.heightPixels);



        final int t = ClaudeIptv.tab;
        final boolean poster = !ClaudeIptv.inSeries && (t == ClaudeIptv.MOVIES || t == ClaudeIptv.SERIES);
        final boolean tvWide = W >= sp * 1.3f;
        final boolean phoneWide = tvWide && !ClaudeTv.is(a);       // owner 2026-12-09: a phone turned sideways is not a TV: bigger pills
        int cols = !tvWide ? (poster ? 2 : 3) : phoneWide ? 5 : (poster ? 5 : 6); // owner 2026-12-09 (phone): 5 posters and 5 Live pills per row = 10 on screen; TV: 5 posters, 6x5 untouched for Live

        int pad = Math.round(sp * (poster && tvWide ? 0.036f : (phoneWide ? 0.014f : 0.03f)));

        // IPTV: Live uses 5 rows x 6 cols = 30; Movies/Series use 2 tall portrait rows x 5 cols = 10
        final int ribH = (cur == 5) ? Math.round((phoneWide ? 74 : 86) * dm.density) : 0;
        final int msgH = Math.round(sp * (poster && tvWide ? 0.072f : (phoneWide ? 0.046f : 0.056f)));
        final boolean fit30 = (cur == 5 && tvWide);
        int gap = fit30 ? Math.round(sp * (poster ? (phoneWide ? 0.012f : 0.018f) : (phoneWide ? 0.014f : 0.011f))) : Math.round(sp * 0.02f);
        final int rowsOnScreen = phoneWide ? 2 : (poster ? 2 : 5);
        final int cell, ih, itemH, rowH;
        final int nameH = (cur == 5) ? Math.round((poster ? (phoneWide ? 27 : 38) : (phoneWide ? 0 : 28)) * dm.density) : 0;
        final int gapN = (cur == 5) ? Math.round((poster ? (phoneWide ? 2 : 4) : (phoneWide ? 0 : 2)) * dm.density) : 0;
        final int colW0 = Math.max(1, (W - 2 * pad) / cols);
        if (fit30) {
            // owner 2026-12-09 (phone): the grid starts below the top orb bar, so that height must come off the rows; else the last row is cut
            int topPad = Math.round(92 * dm.density);
            int avail = dm.heightPixels - msgH - gap - ((poster && phoneWide) ? topPad : ribH);
            rowH = Math.max(82, avail / rowsOnScreen);
            itemH = rowH - gap;
            int boxMaxH = Math.max(48, itemH - nameH - gapN);
            if (poster) {
                ih = boxMaxH;
                cell = Math.min(colW0 - gap - s(a, 10), Math.round(ih * (phoneWide ? 0.92f : 0.69f)));   // owner 2026-12-09: bigger movie/series poster
            } else {
                                // owner 2026-12-09 (phone): the pill stays a square, only bigger; a small gap stays at its sides
                cell = Math.min(colW0 - gap, Math.round(boxMaxH * 0.82f));   // owner 2026-12-09: a little smaller than the full cell, so a gap stays around the pill

                ih = cell;
            }
        } else {
            cell = Math.min(Math.round(sp * 0.25f), colW0 - 12);
            ih = poster ? Math.round(cell * 1.5f) : cell;
            itemH = (poster ? ih : cell) + nameH + gapN;
            rowH = itemH + gap;
        }
        final int cellW = (cur == 5) ? ((phoneWide && !poster) ? colW0 : Math.max(cell, colW0 - s(a, 6))) : cell;



        gridMsg = text(a, (ClaudeIptv.view.length() == 0 ? ClaudeIptv.TABS[t] : ClaudeIptv.view) + "   ·   " + ClaudeIptv.items.size(), 20, 0xffe2e4f0, true);



        gridMsg.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sp * 0.032f);



        gridMsg.setPadding(pad + gap, (cur == 5 && poster && tvWide) ? Math.round(sp * 0.003f) : 0, 0, 0);



        gridMsg.setGravity((cur == 5 && poster && tvWide) ? (Gravity.TOP | Gravity.LEFT) : Gravity.CENTER_VERTICAL);



        if (cur == 5 && ClaudeIptv.inSeries) {          // inside a series the "Back" chip row is never on screen: the header line is the Back button
            gridMsg.setText("◀  Back   ·   " + (ClaudeIptv.view.length() == 0 ? ClaudeIptv.TABS[t] : ClaudeIptv.view) + "   ·   " + ClaudeIptv.items.size());
            gridMsg.setClickable(true);
            gridMsg.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { iptvOpenTab(a, ClaudeIptv.tab); }
            });
        } else {
            gridMsg.setClickable(false);
        }
        gridScroll.setHeader(gridMsg, (cur == 5) ? msgH : Math.round(sp * 0.085f));
        gridScroll.setSnap(fit30);



        gridScroll.setOverlay(null);



        int n = shown.size();



        gridScroll.setCursorBox(cell, ih);

        gridScroll.setItems(n, cols, cellW, itemH, rowH, pad, new ClaudeGrid.Binder() {



            @Override public View make(int pos) {



                return makeGridCell(a, cell, ih, poster);



            }



            @Override public void bind(View v, int pos) {



                bindGridCell(a, v, pos, cell, ih, poster);



            }



        });

        if (cur == 5 && n > 0) {
            gridScroll.setCursor(idx >= 0 && idx < n ? idx : 0, true);
        }



        if (n == 0) {



            String emptyMsg = (t == ClaudeIptv.FAV)



                ? "No favourites yet.\nTouch and hold (long press) any channel, movie, or series to add it here!"



                : "Nothing here yet.\nPress Menu or pick a tab to choose a category.";



            TextView none = text(a, emptyMsg, 16, 0xff9a9cab, false);



            none.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sp * 0.03f);



            none.setGravity(Gravity.CENTER);



            gridScroll.setOverlay(none);



        }



    }







    private static java.util.Map<String, String> logoByName;







    /** "IN: SONY MAX HD" -> "SONY MAX HD" (country / quality prefixes are noise). */



    public static int channelPriorityRank(String name, String cat) {
        if (name == null || name.length() == 0) return 9999;
        String n = name.trim().toLowerCase(java.util.Locale.US);
        String c = (cat != null) ? cat.trim().toLowerCase(java.util.Locale.US) : "";

        // VOD loops, 24/7 streams, web series, actor channels pushed to bottom (Rank 2000)
        if (n.contains("24x7") || n.contains("24/7") || n.contains("loop") || n.contains("hit movies") ||
            n.contains("collection") || n.contains("special") || n.contains("prime") || n.contains("netflix") ||
            n.contains("hotstar") || n.contains("zee5") || n.contains("altbalaji") || n.contains("ullu") ||
            c.contains("24/7") || c.contains("24x7") || c.contains("loop") || c.contains("actor") || c.contains("special")) {
            return 2000;
        }
        if (n.contains("salman") || n.contains("shahrukh") || n.contains("shah rukh") || n.contains("amitabh") ||
            n.contains("aamir") || n.contains("ajay") || n.contains("akshay") || n.contains("akshey") ||
            n.contains("hrithik") || n.contains("hrthik") || n.contains("ranbir") || n.contains("ranveer") ||
            n.contains("dharmendra") || n.contains("sunny deol") || n.contains("mithun") || n.contains("govinda") ||
            n.contains("rajesh khanna") || n.contains("dev anand") || n.contains("dilip kumar") || n.contains("sanjay dutt") ||
            n.contains("bobby deol") || n.contains("abhay") || n.contains("abhishek") || n.contains("anil kapoor") ||
            n.contains("amrish puri") || n.contains("anupam kher") || n.contains("vidyut jammwal") || n.contains("ayushman")) {
            return 2000;
        }

        // Foreign / overseas mirrors of Indian channels pushed down
        if (n.contains("carib") || n.contains("flow") || n.contains("ca (") || n.contains("uk:") || n.contains("uk ") ||
            c.contains("israel") || c.contains("canada") || c.contains("africa")) {
            return 500;
        }
        // Sun network and foreign channels never sit among the Hindi ones
        if (n.startsWith("sun ") || n.contains(" sun ") || n.startsWith("sun") || n.contains("sun tv") || n.contains("sun music") || n.contains("sun news") || n.contains("gemini") || n.contains("udaya") || n.contains("surya") || n.contains("korea") || n.contains("ktv")) return 600;
        boolean isIndian = n.startsWith("in:") || n.startsWith("in |") || n.startsWith("ind:") || n.startsWith("india:") ||
                           c.contains("india") || c.contains("hindi");

        if (isIndian) {
            boolean isMovieKw = n.contains("cinema") || n.contains("movie") || n.contains("gold") || n.contains("max") ||
                                n.contains("cineplex") || n.contains("&pictures") || n.contains("& pictures") ||
                                n.contains("&xplor") || n.contains("bolly") || n.contains("film");
            boolean isMusicKw = n.contains("music") || n.contains("9xm") || n.contains("mtv") || n.contains("zoom") ||
                                n.contains("mastiii") || n.contains("zing") || n.contains("jalwa") || n.contains("sound") ||
                                n.contains("beats");
            boolean isSportsKw = n.contains("sport") || n.contains("cricket") || n.contains("wwe") || n.contains("football") ||
                                 n.contains("fifa") || n.contains("tennis") || n.contains("badminton");
            boolean isNewsKw = n.contains("news") || n.contains("samachar") || n.contains("khabar") || n.contains("aaj tak") ||
                               n.contains("abp") || n.contains("ndtv") || n.contains("times now") || n.contains("republic") ||
                               n.contains("dd news") || n.contains("dd national");

            // 1. HINDI ENTERTAINMENT (Top 1: Rank 10, with ZEE TV at Top Priority: Rank 5)
            String dk = dedupKey(n);
            if ((n.contains("zee tv") || n.contains("zeetv") || dk.equals("zee tv")) && !(isMovieKw || isMusicKw || isSportsKw || isNewsKw)) {
                return 5;
            }
            boolean isHindiEnt = (n.contains("star plus") || n.contains("star bharat") || n.contains("sony") ||
                                  n.contains("colors") || n.contains("color") ||
                                  n.contains("zee anmol") || n.contains("&tv") || n.contains("& tv") ||
                                  n.contains("dangal") || n.contains("shemaroo umang") || n.contains("big magic") ||
                                  n.contains("ishara") || n.contains("bindass") || n.contains("sony pal") ||
                                  n.contains("star utsav") || dk.equals("sony tv") || dk.equals("colors")) &&
                                 !(isMovieKw || isMusicKw || isSportsKw || isNewsKw);

            if (isHindiEnt || (c.contains("entertain") && !(isMovieKw || isMusicKw || isSportsKw || isNewsKw))) {
                return 10;
            }

            // 2. HINDI MOVIES & HINDI MUSIC (Top 2: Rank 20)
            boolean isHindiMovie = n.contains("sony max") || n.contains("star gold") || n.contains("zee cinema") ||
                                   n.contains("zee action") || n.contains("zee classic") || n.contains("zee bollywood") ||
                                   n.contains("colors cineplex") || n.contains("&pictures") || n.contains("& pictures") ||
                                   n.contains("&xplor") || n.contains("b4u movie") || n.contains("star utsav movie") ||
                                   n.contains("sony wah") || n.contains("cinema tv") || n.contains("dhinchaak") ||
                                   n.contains("goldmines") || n.contains("enterr10") || n.contains("maha movie") ||
                                   n.contains("manoranjan") || n.contains("b4u kadak") || isMovieKw;
            boolean isHindiMusic = n.contains("9xm") || n.contains("mtv india") || n.contains("mtv beats") ||
                                   n.contains("zoom") || n.contains("mastiii") || n.contains("b4u music") ||
                                   n.contains("sony mix") || n.contains("zing") || n.contains("music india") ||
                                   n.contains("9x jalwa") || n.contains("showbox") || n.contains("balle balle") ||
                                   n.contains("pitaara") || isMusicKw;

            // order: Entertainment 10, Movies 20, Music 25, Sports 30, News 40
            if ((isHindiMovie || c.contains("movie") || c.contains("cinema")) && !isSportsKw && !isHindiMusic) {
                return 20;
            }
            if ((isHindiMusic || c.contains("music")) && !isSportsKw) {
                return 25;
            }

            // 3. HINDI SPORTS (Top 3: Rank 30)
            if (isSportsKw || c.contains("sport")) {
                return 30;
            }

            // 4. HINDI NEWS & INFOTAINMENT (Rank 40)
            boolean isHindiNews = n.contains("aaj tak") || n.contains("abp news") || n.contains("india tv") ||
                                  n.contains("ndtv india") || n.contains("zee news") || n.contains("news18 india") ||
                                  n.contains("republic bharat") || n.contains("times now navbharat") ||
                                  n.contains("good news today") || n.contains("bharat24") || n.contains("sansad tv") ||
                                  n.contains("discovery") || n.contains("animal planet") || n.contains("nat geo") ||
                                  n.contains("history tv18") || n.contains("tlc") || n.contains("dd news") ||
                                  n.contains("dd national") || isNewsKw;
            if (isHindiNews || c.contains("news")) {
                return 40;
            }

            // Other Indian channels (SD / Regional / General)
            return 60;
        }

        return 100;
    }

    public static String dedupKey(String rawName) {
        if (rawName == null || rawName.length() == 0) return "";
        String t = rawName.toLowerCase(java.util.Locale.US).trim();
        t = t.replaceAll("^[a-z]{2,4}\\s*[:|]\\s*", "");
        t = t.replaceAll("(?i)\\((4k|fhd|hd|sd)\\)|\\.(4k|fhd|hd|sd)|(4k|fhd|hd|sd)\\.|\\b(4k|fhd|hd|sd|hevc|raw|airtel|tata|jio|uhd)\\b", "");
        t = t.replaceAll("[\\.:\\-_|]+", " ");
        t = t.replaceAll("\\s+", " ").trim();

        if (t.startsWith("& tv") || t.equals("&tv")) t = "&tv";
        else if (t.startsWith("& picture") || t.startsWith("&picture")) t = "&pictures";
        else if (t.startsWith("& xplor") || t.startsWith("&xplor")) t = "&xplor";
        else if (t.equals("color")) t = "colors";
        else if (t.equals("zeetv")) t = "zee tv";
        else if (t.equals("sony")) t = "sony tv";
        else if (t.equals("sab")) t = "sony sab";

        return t;
    }

    public static boolean isForeignMirror(String rawName, String cat) {
        if (rawName == null) return false;
        String t = rawName.toLowerCase(java.util.Locale.US);
        boolean hasForeignTag = t.contains("carib") || t.contains("flow") || t.contains("ca (") || t.contains("uk:") || t.contains("us:") || t.contains("uk ");
        boolean isIndianBrand = t.contains("sony") || t.contains("star") || t.contains("colors") || t.contains("zee") || t.contains("aaj tak") || t.contains("ndtv") || t.contains("abp") || t.contains("india tv") || t.contains("&tv") || t.contains("&pictures") || t.contains("cineplex") || t.contains("sab");
        if (hasForeignTag && isIndianBrand) return true;
        if (cat != null) {
            String c = cat.toLowerCase(java.util.Locale.US);
            if (c.contains("israel") || c.contains("canada") || c.contains("africa")) return true;
        }
        return false;
    }

    public static int streamQualityScore(String name, String cat, String url) {
        if (name == null) name = "";
        if (url == null) url = "";
        if (ClaudeIptv.isDead(new String[] {cat, name, url}) || url.contains("/232.ts")) {
            return -100000;
        }
        int score = 100;
        String nl = name.toLowerCase(java.util.Locale.US);
        if (nl.contains("dangal") && !nl.contains("2")) score += 400;
        if (nl.contains("4k") || nl.contains("uhd")) score += 400;
        else if (nl.contains("fhd") || nl.contains("1080")) score += 300;
        else if (nl.contains("hd") || nl.contains("720")) score += 200;
        else if (nl.contains("sd")) score += 50;

        String sid = streamId(url);
        try {
            long idNum = Long.parseLong(sid.replaceAll("[^0-9]", ""));
            if (idNum >= 98800 && idNum <= 98950) score += 250;
            else if (idNum >= 9300 && idNum <= 9500) score += 200;
            else if (idNum < 500) score -= 50;
        } catch (Throwable ignore) {}

        return score;
    }

    public static java.util.List<String[]> deduplicateChannels(java.util.List<String[]> in) {
        if (in == null || in.isEmpty()) return in;
        return in; // Preserve all 14k+ channels intact!
    }

    static String cleanName(String n) {



        return cleanDisplayTitle(n);



    }







    private static final java.util.Map<String, String> CLEAN_CACHE = new java.util.concurrent.ConcurrentHashMap<String, String>(4096);
    private static final java.util.regex.Pattern P_CLEAN_SEP = java.util.regex.Pattern.compile("(?i)^\\s*\\d+\\s*[:|\\-\\.]\\s*");
    private static final java.util.regex.Pattern P_CLEAN_DIGITS = java.util.regex.Pattern.compile("^(?:(\\d{3,})\\s+(.+)|(\\d{1,2})\\s*([A-Za-z].*))$");
    private static final java.util.regex.Pattern P_CLEAN_CAT1 = java.util.regex.Pattern.compile("(?i)^\\s*(?:news|cinema|movies|series|sports|kids|music|docs?|radio)\\s+[a-z]{2,3}\\s*[:|\\-]\\s*");
    private static final java.util.regex.Pattern P_CLEAN_CAT2 = java.util.regex.Pattern.compile("(?i)^\\s*(?:news|cinema|movies|series|sports|kids|music|docs?|radio)\\s*[:|\\-]\\s*");
    private static final java.util.regex.Pattern P_CLEAN_PROV = java.util.regex.Pattern.compile("(?i)^\\s*(?:carib\\s+flow|asian|airtel|tata\\s*sky|dish\\s*tv|jio\\s*tv)\\s*[:|\\-]?\\s*");
    private static final java.util.regex.Pattern P_CLEAN_TAG24 = java.util.regex.Pattern.compile("(?i)^\\s*(?:uk|us|usa|ca|au|nz|in|ind|pk|pak|bd|lk|ae|sa|qa|eg|iq|dz|tr|fr|de|es|it|pt|ru|nl|pl|se|no|dk|eu|af|as|en|hi|pa|ta|te|ml|kn|mr|bn|gu|ar|ur|vip|raw|4k|8k|uhd|fhd|hd|sd|hevc|ppv|vod|ch|tv)\\s*[:|\\|\\-]\\s*");
    private static final java.util.regex.Pattern P_CLEAN_CC = java.util.regex.Pattern.compile("^(?i)([a-z]{2,3})\\s+(.+)$");
    private static final java.util.regex.Pattern P_CLEAN_PYR = java.util.regex.Pattern.compile("\\(\\s*\\d{4}[^)]*\\)");
    private static final java.util.regex.Pattern P_CLEAN_BYR = java.util.regex.Pattern.compile("\\[\\s*\\d{4}[^\\]]*\\]");
    private static final java.util.regex.Pattern P_CLEAN_BRACKS = java.util.regex.Pattern.compile("[\\[\\]\\(\\)]");
    private static final java.util.regex.Pattern P_CLEAN_DECO = java.util.regex.Pattern.compile("[✦★ᴴᴰ▼•·\\-_|]");
    private static final java.util.regex.Pattern P_CLEAN_QUAL = java.util.regex.Pattern.compile("(?i)\\b(1080p|720p|4k|fhd|uhd|hd|sd|hevc|h265|50fps|60fps|raw|vip)\\b");
    private static final java.util.regex.Pattern P_CLEAN_TRAIL = java.util.regex.Pattern.compile("(?i)\\s+[cdefgh]\\s*$");
    private static final java.util.regex.Pattern P_CLEAN_WS = java.util.regex.Pattern.compile("\\s+");
    private static final java.util.regex.Pattern P_NON_ALNUM = java.util.regex.Pattern.compile("[^a-z0-9]");
    private static final java.util.regex.Pattern P_ALT_SUFFIX = java.util.regex.Pattern.compile("(hd|fhd|uhd|sd|4k)$");







    /** "News Ar: Al Arabiya  ✦" -> "Al Arabiya" (strips category prefixes, country tags, unicode decorations, quality tags). */



    static String cleanDisplayTitle(String n) {



        if (n == null) return "";



        String cached = CLEAN_CACHE.get(n);



        if (cached != null) return cached;



        String s = n.trim();







        // Strip leading channel digits/indices (e.g. "003 - NTV", "3 NTV", "3NTV" -> "NTV")



        // while preserving legitimate brands starting with numbers (e.g. 9XM, 9X Jalwa, 24 News)



        String sSep = P_CLEAN_SEP.matcher(s).replaceFirst("");



        if (!sSep.equals(s)) {



            s = sSep.trim();



        } else {



            java.util.regex.Matcher mDigits = P_CLEAN_DIGITS.matcher(s);



            if (mDigits.matches()) {



                String d3 = mDigits.group(1);



                String rest3 = mDigits.group(2);



                if (d3 != null && rest3 != null) {



                    s = rest3.trim();



                } else {



                    String d12 = mDigits.group(3);



                    String rest12 = mDigits.group(4);



                    if (d12 != null && rest12 != null) {



                        String rLow = rest12.toLowerCase(java.util.Locale.US);



                        if (!("9".equals(d12) && rLow.startsWith("x")) &&



                            !("24".equals(d12) && (rLow.startsWith("news") || rLow.startsWith("ghanta") || rLow.startsWith("taas")))) {



                            s = rest12.trim();



                        }



                    }



                }



            }



        }



        s = P_CLEAN_CAT1.matcher(s).replaceFirst("");



        s = P_CLEAN_CAT2.matcher(s).replaceFirst("");



        s = P_CLEAN_PROV.matcher(s).replaceFirst("");



        s = P_CLEAN_TAG24.matcher(s).replaceFirst("");



        java.util.regex.Matcher m = P_CLEAN_CC.matcher(s);



        if (m.matches()) {



            String c = m.group(1).toLowerCase();



            if (("in".equals(c) || "ind".equals(c) || "tr".equals(c) || "ca".equals(c) || "us".equals(c) || 



                 "usa".equals(c) || "uk".equals(c) || "pk".equals(c) || "ae".equals(c) || "sa".equals(c) || 



                 "dz".equals(c) || "eg".equals(c) || "iq".equals(c) || "ru".equals(c) || "fr".equals(c) || 



                 "de".equals(c) || "es".equals(c) || "it".equals(c) || "au".equals(c)) && 



                !"al".equals(c) && !"dd".equals(c) && !"tv".equals(c)) {



                s = m.group(2);



            }



        }



        s = P_CLEAN_PROV.matcher(s).replaceFirst("");



        s = P_CLEAN_PYR.matcher(s).replaceAll(" ");



        s = P_CLEAN_BYR.matcher(s).replaceAll(" ");



        s = P_CLEAN_BRACKS.matcher(s).replaceAll(" ");



        s = P_CLEAN_DECO.matcher(s).replaceAll(" ");



        boolean was4k = n.toLowerCase(java.util.Locale.US).contains("4k") || n.toLowerCase(java.util.Locale.US).contains("uhd") || n.toLowerCase(java.util.Locale.US).contains("2160");

        s = P_CLEAN_QUAL.matcher(s).replaceAll(" ");



        s = P_CLEAN_TRAIL.matcher(s).replaceFirst("");



        s = P_CLEAN_WS.matcher(s).replaceAll(" ").trim();



        String res = s.length() == 0 ? n.trim() : s;

        if (was4k && !res.toUpperCase(java.util.Locale.US).contains("4K") && !res.toUpperCase(java.util.Locale.US).contains("UHD")) {
            res = res + " 4K";
        }



        if (CLEAN_CACHE.size() < 8192) CLEAN_CACHE.put(n, res);



        return res;



    }







    private static final java.util.Map<String, String> LOGO_CACHE = new java.util.concurrent.ConcurrentHashMap<String, String>(4096);



    private static final java.util.Set<String> LOGO_FAIL = java.util.Collections.synchronizedSet(new java.util.HashSet<String>(4096));







    public static Bitmap cleanLogo(Bitmap raw) {



        if (raw == null || raw.getWidth() < 4 || raw.getHeight() < 4) return raw;



        try {



            int w = raw.getWidth(), h = raw.getHeight();



            int[] px = new int[w * h];



            raw.getPixels(px, 0, w, 0, 0, w, h);







            int cTL = px[0];



            int cTR = px[w - 1];



            int cBL = px[(h - 1) * w];



            int cBR = px[(h - 1) * w + (w - 1)];







            int aTL = (cTL >>> 24) & 255;



            int aTR = (cTR >>> 24) & 255;



            int aBL = (cBL >>> 24) & 255;



            int aBR = (cBR >>> 24) & 255;







            boolean isWhite = (aTL > 180 && aTR > 180 && aBL > 180 && aBR > 180 &&



                    isNearWhite(cTL) && isNearWhite(cTR) && isNearWhite(cBL) && isNearWhite(cBR));



            boolean isBlack = (aTL > 180 && aTR > 180 && aBL > 180 && aBR > 180 &&



                    isNearBlack(cTL) && isNearBlack(cTR) && isNearBlack(cBL) && isNearBlack(cBR));







            boolean modified = false;



            if (isWhite || isBlack) {



                boolean[] visited = new boolean[w * h];



                int[] q = new int[w * h];



                int head = 0, tail = 0;







                for (int x = 0; x < w; x++) {



                    int idxT = x, idxB = (h - 1) * w + x;



                    if (!visited[idxT] && (isWhite ? isNearWhite(px[idxT]) : isNearBlack(px[idxT]))) {



                        visited[idxT] = true; q[tail++] = idxT;



                    }



                    if (!visited[idxB] && (isWhite ? isNearWhite(px[idxB]) : isNearBlack(px[idxB]))) {



                        visited[idxB] = true; q[tail++] = idxB;



                    }



                }



                for (int y = 0; y < h; y++) {



                    int idxL = y * w, idxR = y * w + (w - 1);



                    if (!visited[idxL] && (isWhite ? isNearWhite(px[idxL]) : isNearBlack(px[idxL]))) {



                        visited[idxL] = true; q[tail++] = idxL;



                    }



                    if (!visited[idxR] && (isWhite ? isNearWhite(px[idxR]) : isNearBlack(px[idxR]))) {



                        visited[idxR] = true; q[tail++] = idxR;



                    }



                }







                while (head < tail) {



                    int curr = q[head++];



                    px[curr] = 0;



                    modified = true;



                    int cx = curr % w, cy = curr / w;







                    if (cx > 0) {



                        int nb = curr - 1;



                        if (!visited[nb] && (isWhite ? isNearWhite(px[nb]) : isNearBlack(px[nb]))) {



                            visited[nb] = true; q[tail++] = nb;



                        }



                    }



                    if (cx < w - 1) {



                        int nb = curr + 1;



                        if (!visited[nb] && (isWhite ? isNearWhite(px[nb]) : isNearBlack(px[nb]))) {



                            visited[nb] = true; q[tail++] = nb;



                        }



                    }



                    if (cy > 0) {



                        int nb = curr - w;



                        if (!visited[nb] && (isWhite ? isNearWhite(px[nb]) : isNearBlack(px[nb]))) {



                            visited[nb] = true; q[tail++] = nb;



                        }



                    }



                    if (cy < h - 1) {



                        int nb = curr + w;



                        if (!visited[nb] && (isWhite ? isNearWhite(px[nb]) : isNearBlack(px[nb]))) {



                            visited[nb] = true; q[tail++] = nb;



                        }



                    }



                }



            }







            int minX = w, maxX = -1, minY = h, maxY = -1;



            for (int y = 0; y < h; y++) {



                int rowOff = y * w;



                for (int x = 0; x < w; x++) {



                    int a = (px[rowOff + x] >>> 24) & 255;



                    if (a > 25) {



                        if (x < minX) minX = x;



                        if (x > maxX) maxX = x;



                        if (y < minY) minY = y;



                        if (y > maxY) maxY = y;



                    }



                }



            }







            if (minX <= maxX && minY <= maxY) {



                int bw = maxX - minX + 1;



                int bh = maxY - minY + 1;



                int margin = Math.max(4, Math.round(Math.max(bw, bh) * 0.08f));



                if (bw < w * 0.95f || bh < h * 0.95f || modified || minX < margin || (w - 1 - maxX) < margin || minY < margin || (h - 1 - maxY) < margin) {



                    Bitmap out = Bitmap.createBitmap(bw + margin * 2, bh + margin * 2, Bitmap.Config.ARGB_8888);



                    out.setPixels(px, minY * w + minX, w, margin, margin, bw, bh);



                    return out;



                }



            } else if (modified) {



                Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);



                out.setPixels(px, 0, w, 0, 0, w, h);



                return out;



            }



        } catch (Throwable ignore) {}



        return raw;



    }







    private static boolean isNearWhite(int c) {



        int a = (c >>> 24) & 255;



        if (a < 180) return false;



        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;



        return r > 220 && g > 220 && b > 220;



    }







    private static boolean isNearBlack(int c) {



        int a = (c >>> 24) & 255;



        if (a < 180) return false;



        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;



        return r < 28 && g < 28 && b < 28;



    }







    private static final String[] CORE_BRANDS = {



        "stargoldselect", "stargoldthrills", "stargoldromance", "stargold2", "stargold", "starplus", "starbharat", "starutsavmovies", "starutsav", "starpravah", "starjalsha", "starvijay", "starsports1hindi", "starsports1", "starsports2", "starsports",



        "zeecinema", "zeetalkies", "zeeanmol", "zeeaction", "zeeclassic", "zeebangla", "zeemarathi", "zeenews", "zee24taas", "zeebusiness", "zeetv",



        "sonymax", "sonytv", "sonysab", "sonypal", "sonypix", "sonybcc", "sonywah",



        "colorscineplex", "colorsrishtey", "colorsmarathi", "colorsbangla", "colorsgujarati", "colorstv",



        "andpictures", "andtv", "ddnews", "ddnational", "ddsports", "ddindia", "ddbharati",



        "aajtak", "abpnews", "indiatv", "ndtvindia", "ndtv", "timesnow", "republicbharat", "republicworld",



        "news18", "tv9bharatvarsh", "goldminesmovies", "goldmines", "b4umovies", "b4umusic", "dangal"



    };







    private static final java.util.Set<String> LOGO_NOISE = new java.util.HashSet<String>(java.util.Arrays.asList(

        "marathi", "tamil", "hindi", "punjabi", "telugu", "bengali", "bangla", "gujarati", "gujrati", "gujarat", "kannada", "malayalam", "urdu",

        "asian", "carib", "flow", "airtel", "tatasky", "dishtv", "jiotv", "eng", "englis", "english", "hin", "kids1", "kids2", "multi", "audio", "dual",

        "bd", "pk", "pak", "usa", "uk", "europe", "lk", "hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "h265", "h264", "vip", "backup", "bk", "premium", "canada", "ca", "au", "in", "ind", "india", "us", "live", "channel", "east", "west", "asia", "intl", "international", "raw", "opt1", "opt2", "m", "r", "b", "u", "e", "w"));



    static java.util.List<String> getCandidateKeys(String name) {



        java.util.List<String> list = new java.util.ArrayList<String>();



        if (name == null || name.length() < 2) return list;



        String raw = rawKey(name);



        String ck = cleanKey(name);



        if (ck.length() >= 2) list.add(ck);



        if (raw.length() >= 2 && !list.contains(raw)) list.add(raw);







        String low = name.toLowerCase().replace("&", "and").replace("+", "plus").replaceAll("[^a-z0-9]", "");



        for (String b : CORE_BRANDS) {



            if (low.contains(b) && !list.contains(b)) {



                list.add(b);



            }



        }



        if (low.contains("picture")) {



            if (!list.contains("andpictures")) list.add("andpictures");



            if (!list.contains("pictures")) list.add("pictures");



        }



        if (low.contains("talkies") && low.contains("zee") && !list.contains("zeetalkies")) {



            list.add("zeetalkies");



        }



        if (low.contains("cinema") && low.contains("zee") && !list.contains("zeecinema")) {



            list.add("zeecinema");



        }



        if (low.contains("goldmine") && !list.contains("goldmines")) {



            list.add("goldmines");



        }







        String[] prefixes = {"caribflow", "carib", "flow", "asian", "airtel", "tatasky", "tata", "sky", "dishtv", "dish", "uk", "us", "in", "ind"};



        String pCur = low;
        for (int pass = 0; pass < 3; pass++) {
            boolean hit = false;
            for (String p : prefixes) {
                if (pCur.startsWith(p) && pCur.length() > p.length() + 2) {
                    pCur = pCur.substring(p.length());
                    if (!list.contains(pCur)) list.add(pCur);
                    hit = true;
                    break;
                }
            }
            if (!hit) break;
        }







        {   // language / country / quality words glued into the key ("marathizeemarathihd", "bdsomoytv") stop the logo match: also try the name without them

            StringBuilder kept = new StringBuilder();

            String lastTok = "";

            for (String tk : cleanDisplayTitle(name).split("[^A-Za-z0-9&+]+")) {

                String tl = tk.toLowerCase(java.util.Locale.US);

                if (tl.length() == 0 || LOGO_NOISE.contains(tl)) continue;

                kept.append(tl.replace("&", "and").replace("+", "plus"));

                lastTok = tl;

            }

            String kj = kept.toString();

            if (kj.length() >= 2 && !list.contains(kj)) list.add(kj);

            if (kj.length() >= 2 && !lastTok.equals("tv") && !list.contains(kj + "tv")) list.add(kj + "tv");

            if (lastTok.equals("tv") && kj.length() > 4 && !list.contains(kj.substring(0, kj.length() - 2))) list.add(kj.substring(0, kj.length() - 2));

        }



        for (int k = 0; k < list.size(); k++) {



            String item = list.get(k);



            if (item.length() > 4) {



                char last = item.charAt(item.length() - 1);



                if (last == 'd' || last == 'e' || last == 'f' || last == 'c' || last == 'g' || last == 'h'
                        || (item.length() > 5 && (last == '1' || last == '2' || last == '3'))) {



                    String sub = item.substring(0, item.length() - 1);



                    if (!list.contains(sub)) list.add(sub);



                }



            }



            for (String q : new String[] {"fhd", "uhd", "hd", "sd", "4k"}) {



                if (item.endsWith(q) && item.length() > q.length() + 2) {



                    String sub = item.substring(0, item.length() - q.length());



                    if (!list.contains(sub)) list.add(sub);



                }



            }



        }



        return list;



    }







    static String cleanKey(String n) {



        String t = cleanDisplayTitle(n).toLowerCase().replace("&", "and").replace("+", "plus");



        return P_NON_ALNUM.matcher(t).replaceAll("");



    }







    static String rawKey(String n) {



        if (n == null) return "";



        return P_NON_ALNUM.matcher(n.toLowerCase()).replaceAll("");



    }







    static String nameKey(String n) {



        return cleanKey(n);



    }







    private static java.util.HashMap<String, String> assetLocal;



    private static java.util.HashMap<String, String> assetLogos;



    private static volatile boolean logosInitStarted = false;







    /** Asynchronous background preloading of asset databases, 0ms main thread blocking. */



    static void initLogosAsync(final Activity a) {



        if (logosInitStarted) return;



        logosInitStarted = true;



        LOGOS.execute(new Runnable() {



            @Override public void run() {



                try {



                    if (assetLocal == null) {



                        java.util.HashMap<String, String> mLoc = new java.util.HashMap<String, String>(4096);



                        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(a.getAssets().open("stv_logos_local.tsv"), "UTF-8"), 65536);



                        String line;
                        try {



                        while ((line = r.readLine()) != null) {



                            int t = line.indexOf('\t');



                            if (t > 0) mLoc.put(line.substring(0, t), line.substring(t + 1));



                        }



                        } finally { try { r.close(); } catch (Throwable ignore) {} }



                        assetLocal = mLoc;



                    }



                    if (assetLogos == null) {



                        java.util.HashMap<String, String> mLogos = new java.util.HashMap<String, String>(32768);



                        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(a.getAssets().open("stv_logos.tsv"), "UTF-8"), 65536);



                        String line;
                        try {



                        while ((line = r.readLine()) != null) {



                            int t = line.indexOf('\t');



                            if (t > 0) mLogos.put(line.substring(0, t), line.substring(t + 1));



                        }



                        } finally { try { r.close(); } catch (Throwable ignore) {} }



                        assetLogos = mLogos;



                    }



                    if (logoByName == null) {



                        java.util.HashMap<String, String> mNames = new java.util.HashMap<String, String>(4096);



                        for (String[] src : new String[][] {ClaudeVideoData.DDP, ClaudeVideoData.GIT}) {



                            for (String l : src) {



                                String[] f = l.split("[|]", 7);



                                if (f.length > 3 && f[3].startsWith("http")) {



                                    String k = cleanKey(f[1]);



                                    String rk = rawKey(f[1]);



                                    if (k.length() >= 2 && !mNames.containsKey(k)) mNames.put(k, f[3]);



                                    if (rk.length() >= 2 && !mNames.containsKey(rk)) mNames.put(rk, f[3]);



                                }



                            }



                        }



                        logoByName = mNames;



                    }



                } catch (Throwable ignore) { logosInitStarted = false; }



            }



        });



    }







    private static void ensureLogosLoaded(Activity a) {



        if (assetLocal != null && assetLogos != null) return;



        initLogosAsync(a);



        if (assetLocal == null) {



            try {



                java.util.HashMap<String, String> mLoc = new java.util.HashMap<String, String>(4096);



                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(a.getAssets().open("stv_logos_local.tsv"), "UTF-8"), 65536);



                String line;



                while ((line = r.readLine()) != null) {



                    int t = line.indexOf('\t');



                    if (t > 0) mLoc.put(line.substring(0, t), line.substring(t + 1));



                }



                r.close();



                assetLocal = mLoc;



            } catch (Throwable ignore) {}



        }



    }







    /** Ultra-fast O(1) logo lookup for channels without server icon, zero UI lag during scroll. */



    private static String fallbackLogo(Activity a, String name) {



        if (name == null || name.length() < 2) return null;



        String cached = LOGO_CACHE.get(name);



        if (cached != null) return cached.startsWith("local:") ? null : cached;



        if (LOGO_FAIL.contains(name)) return null;







        ensureLogosLoaded(a);



        java.util.List<String> keys = getCandidateKeys(name);







        if (assetLogos != null) {



            for (String key : keys) {



                String u = assetLogos.get(key);



                if (u == null) {



                    for (String suf : new String[] {"news", "tv", "television", "channel", "hd", "sd"}) {



                        if (key.endsWith(suf) && key.length() > suf.length() + 2) {



                            u = assetLogos.get(key.substring(0, key.length() - suf.length()));



                            if (u != null) break;



                        }



                    }



                }



                if (u != null) {



                    LOGO_CACHE.put(name, u);



                    return u;



                }



            }



        }







        if (logoByName != null) {



            for (String key : keys) {



                String u = logoByName.get(key);



                if (u != null) {



                    LOGO_CACHE.put(name, u);



                    return u;



                }



            }



        }







        return null;



    }







    private static final android.util.LruCache<String, android.graphics.Bitmap> LOCAL = new android.util.LruCache<String, android.graphics.Bitmap>(96);



    private static final java.util.Map<String, String> LOCAL_NAME_TO_FILE = new java.util.concurrent.ConcurrentHashMap<String, String>(4096);



    private static final String LOCAL_MISS = "__MISS__";







    /** Decode local asset logo preferring lossless padded .png overrides over legacy .webp. */
    private static android.graphics.Bitmap decodeLocalLogoAsset(Activity a, String file) {
        if (a == null || file == null || file.length() == 0) return null;
        try {
            java.io.InputStream in = a.getAssets().open("logos/" + file + ".png");
            try { return cleanLogo(android.graphics.BitmapFactory.decodeStream(in)); } finally { in.close(); }
        } catch (Throwable ignorePng) {}
        try {
            java.io.InputStream in = a.getAssets().open("logos/" + file + ".webp");
            try { return cleanLogo(android.graphics.BitmapFactory.decodeStream(in)); } finally { in.close(); }
        } catch (Throwable ignoreWebp) {}
        return null;
    }

    /** Logos shipped inside the app (assets/logos): instant, offline, exact matching with ZERO wrong local cross-mapping. */



    private static android.graphics.Bitmap localLogo(Activity a, String name) {



        if (name == null || name.length() < 2) return null;



        String cachedFile = LOCAL_NAME_TO_FILE.get(name);



        if (LOCAL_MISS.equals(cachedFile)) return null;



        if (cachedFile != null) {



            android.graphics.Bitmap bm;



            synchronized (LOCAL) {



                bm = LOCAL.get(cachedFile);



            }



            if (bm != null) return bm;



            bm = decodeLocalLogoAsset(a, cachedFile);



            return null;



        }



        ensureLogosLoaded(a);



        if (assetLocal == null) return null;



        java.util.List<String> cands = getCandidateKeys(name);



        String file = null;



        for (String ck : cands) {



            file = assetLocal.get(ck);



            if (file != null) break;



            for (String suf : new String[] {"news", "tv", "television", "channel", "hd", "sd"}) {



                if (ck.endsWith(suf) && ck.length() > suf.length() + 2) {



                    file = assetLocal.get(ck.substring(0, ck.length() - suf.length()));



                    if (file != null) break;



                }



            }



            if (file != null) break;



        }



        if (file == null) {



            LOCAL_NAME_TO_FILE.put(name, LOCAL_MISS);



            return null;



        }



        LOCAL_NAME_TO_FILE.put(name, file);



        android.graphics.Bitmap bm;



        synchronized (LOCAL) {



            bm = LOCAL.get(file);



        }



        if (bm == null) {



            bm = decodeLocalLogoAsset(a, file);
            if (bm != null) {
                synchronized (LOCAL) {
                    LOCAL.put(file, bm);
                }
            }



        }



        return bm;



    }







    /** Resolves either "local:c765" or "https://..." with 100% exact authentic matching. */



    static String resolveChannelLogo(Activity a, String name, String ownUrl) {



        if (name == null || name.length() < 2) return ownUrl;



        String cached = LOGO_CACHE.get(name);



        if (cached != null) return cached;



        ensureLogosLoaded(a);



        final String ck = cleanKey(name);



        java.util.List<String> keys = getCandidateKeys(name);







        // 1. Check local assets first for 0ms ultra-fast authentic logos!



        for (String key : keys) {



            if (assetLocal != null) {



                String f = assetLocal.get(key);



                if (f == null) {



                    for (String suf : new String[] {"news", "tv", "television", "channel", "hd", "sd"}) {



                        if (key.endsWith(suf) && key.length() > suf.length() + 2) {



                            f = assetLocal.get(key.substring(0, key.length() - suf.length()));



                            if (f != null) break;



                        }



                    }



                }



                if (f != null) {



                    String id = "local:" + f;



                    LOGO_CACHE.put(name, id);



                    return id;



                }



            }



        }



        // 2. Check curated CDN logos (prefer Xtream ownUrl ahead of flaky imgur when ownUrl is available!)
        String imgurCand = null;
        for (String key : keys) {
            if (assetLogos != null) {
                String u = assetLogos.get(key);
                if (u == null) {
                    for (String suf : new String[] {"news", "tv", "television", "channel", "hd", "sd"}) {
                        if (key.endsWith(suf) && key.length() > suf.length() + 2) {
                            u = assetLogos.get(key.substring(0, key.length() - suf.length()));
                            if (u != null) break;
                        }
                    }
                }
                if (u != null) {
                    if (u.toLowerCase(java.util.Locale.US).contains("imgur.com")) {
                        if (imgurCand == null) imgurCand = u;
                    } else {
                        LOGO_CACHE.put(name, u);
                        return u;
                    }
                }
            }
            if (logoByName != null) {
                String u = logoByName.get(key);
                if (u != null) {
                    if (u.toLowerCase(java.util.Locale.US).contains("imgur.com")) {
                        if (imgurCand == null) imgurCand = u;
                    } else {
                        LOGO_CACHE.put(name, u);
                        return u;
                    }
                }
            }
        }

        // 3. Xtream/M3U own stream_icon (same icon source iMPlayer renders!) before imgur fallback
        if (ownUrl != null && ownUrl.startsWith("http") && !sharedLogo(ownUrl)) {
            LOGO_CACHE.put(name, ownUrl);
            return ownUrl;
        }
        if (imgurCand != null) {
            LOGO_CACHE.put(name, imgurCand);
            return imgurCand;
        }
        return ownUrl;



    }







    private static void loadAssetLogos(Activity a) {



        ensureLogosLoaded(a);



    }







    static final class GridHolder {



        LinearLayout root;



        FrameLayout box;



        ImageView iv;



        TextView ov;



                TextView nameText;

        TextView pillText;

        int cell;



        int ih;



        boolean poster;



        float rad;



    }







    private static View makeGridCell(final Activity a, final int cell, final int ih, final boolean poster) {



        LinearLayout c = new LinearLayout(a);



        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);



        FrameLayout box = new FrameLayout(a);



        final ImageView iv = new ImageView(a);



        final float rad = poster ? cell * 0.085f : cell * 0.22f;

        if (poster) {
            GradientDrawable pBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff242530, 0xff111218});
            pBg.setCornerRadius(rad);
            box.setBackground(pBg);
        }



        box.setClipToOutline(true);



        box.setOutlineProvider(new android.view.ViewOutlineProvider() {



            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); }



        });



        if (poster) box.setElevation(8f);



                iv.setScaleType(poster ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);

        final android.util.DisplayMetrics gdm = a.getResources().getDisplayMetrics();
        final boolean phoneGrid = gdm.widthPixels >= Math.min(gdm.widthPixels, gdm.heightPixels) * 1.3f && !ClaudeTv.is(a);

        if (!poster) {

            int pd = Math.round(Math.min(cell, ih) * 0.075f);   // owner 2026-12-09 (phone): the logo fills the bigger pill

            iv.setPadding(pd, pd, pd, (phoneGrid && cur == 5) ? Math.round(pd * 2.4f) : pd);   // room for the name inside the pill



        }



        box.addView(iv, new FrameLayout.LayoutParams(-1, -1));



        TextView ov = null;

        if (poster && cur != 5) {

            ov = text(a, "", 12, 0xffffffff, true);

            ov.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(20f, cell * 0.085f));

            ov.setMaxLines(2);

            ov.setEllipsize(android.text.TextUtils.TruncateAt.END);

            int pd = Math.round(cell * 0.06f);

            ov.setPadding(pd, Math.round(cell * 0.2f), pd, pd);

            ov.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0xdd000000}));

            box.addView(ov, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        }

        TextView pillName = null;

        if (cur == 5 && !poster && phoneGrid) {

            // owner 2026-12-09 (phone): the channel name sits inside the pill, so no text can touch the next pill
            pillName = text(a, "", 11, 0xffffffff, true);
            pillName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(18f, Math.min(cell, ih) * 0.075f));
            pillName.setSingleLine(true);
            pillName.setEllipsize(android.text.TextUtils.TruncateAt.END);
            pillName.setGravity(Gravity.CENTER);
            int pd = Math.round(cell * 0.04f);
            pillName.setPadding(pd, Math.round(cell * 0.03f), pd, Math.round(cell * 0.04f));
            pillName.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0xcc000000}));
            box.addView(pillName, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        }

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(cell, ih);
        blp.gravity = Gravity.CENTER_HORIZONTAL;
        c.addView(box, blp);

        TextView n = null;
        if (cur == 5 && (!phoneGrid || poster)) {   // movies/series keep their name under the poster on the phone too
            n = text(a, "", 10, 0xf8ffffff, true);
            n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, poster ? 11.5f : (cell > s(a, 240) ? 13f : 9.8f));
            n.setSingleLine(false);
            n.setMaxLines(2);
            n.setLineSpacing(0f, poster ? 0.96f : 0.92f);
            n.setIncludeFontPadding(false);   // owner 2026-12-09: two title lines fit in the name area, so no line is cut
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            n.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            n.setBackground(null);
            n.setPadding(poster ? s(a, 6) : 0, 0, poster ? s(a, 6) : 0, 0);
            n.setShadowLayer(4f, 0f, 1.5f, 0xff000000);
            n.setVisibility(View.VISIBLE);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
            nlp.topMargin = Math.max(1, s(a, poster ? 4 : 2));
            c.addView(n, nlp);
        }

        GridHolder h = new GridHolder();



        h.root = c;



        h.box = box;



        h.iv = iv;



        h.ov = ov;



        h.nameText = n;

        h.pillText = pillName;



        h.cell = cell;



        h.ih = ih;



        h.poster = poster;



        h.rad = rad;



        c.setTag(h);



        return c;



    }







    private static final java.util.Map<Integer, GradientDrawable> CIRCLE_BG_MAP = new java.util.concurrent.ConcurrentHashMap<Integer, GradientDrawable>();







    private static GradientDrawable getCircleBg(int pal, float rad) {



        GradientDrawable g = CIRCLE_BG_MAP.get(pal);



        if (g == null) {



            if (pal == 0xff141724 || cur == 5) {



                g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff181b28, 0xff0f111a, 0xff08090f});



                g.setCornerRadius(rad);



                g.setStroke(2, 0x2affffff);



            } else {



                g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {ClaudeGloss.mix(pal, 0xffffffff, 0.20f), pal, ClaudeGloss.mix(pal, 0xff000000, 0.30f)});



                g.setCornerRadius(rad);



                g.setStroke(2, 0x44ffffff);



            }



            CIRCLE_BG_MAP.put(pal, g);



        }



        return g;



    }







    private static android.graphics.drawable.Drawable getPillBg(int cell) {



        return new ClaudeGlass.LensPill();



    }







    private static void bindGridCell(final Activity a, View v, final int i, final int cell, final int ih, final boolean poster) {



        if (i < 0 || i >= shown.size()) return;



        final GridHolder h = (GridHolder) v.getTag();



        if (h == null) return;



        final String[] f = shown.get(i);



        final int pal = poster ? 0xff161720 : (cur == 5 ? 0xff141724 : PAL[(f[1].hashCode() & 0x7fffffff) % PAL.length]);



        



        if (poster) {
            if (!(h.box.getBackground() instanceof GradientDrawable)) {
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff242530, 0xff111218});
                bg.setCornerRadius(h.rad);
                h.box.setBackground(bg);
            }
        } else {
            if (h.box.getBackground() instanceof ClaudeCornerFrame) {
                ((ClaudeCornerFrame) h.box.getBackground()).setBaseColor(pal);
            } else {
                h.box.setBackground(new ClaudeCornerFrame(pal, h.rad, false));
            }
        }



        h.box.setTag(Integer.valueOf(pal));
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            if (pendingUrl != null && !pendingUrl.isEmpty() && pendingUrl.equals(f[2]) && !ready) {
                GradientDrawable tapRing = new GradientDrawable();
                tapRing.setColor(0x00000000);
                tapRing.setCornerRadius(h.rad);
                tapRing.setStroke(Math.max(2, s(a, 2.5f)), 0xff22d3ee);
                h.box.setForeground(tapRing);
            } else if (h.box.getForeground() != null) {
                h.box.setForeground(null);
            }
        }







        // owner 2026-12-09: a movie/series name keeps its leading number ("80 for Brady"); only channel names lose their index
        String title = poster ? (f[1] == null ? "" : f[1].trim()) : cleanDisplayTitle(f[1]);



        if (poster) {

            if (h.ov != null) {

                h.ov.setText(title);

                h.ov.setVisibility(View.VISIBLE);

            }

            if (h.nameText != null) h.nameText.setText(title);

        } else {



            if (h.nameText != null) {
                h.nameText.setText(title);
            }

            if (h.pillText != null) {
                h.pillText.setText(title);
            }



        }







        if (!poster) {



            String own = f.length > 3 ? f[3] : "";



            String logoId = resolveChannelLogo(a, f[1], own);



            bindGridLogoAsync(a, h.iv, h.ov, f[1], logoId, own, pal, cell);



        } else {
            String own = f.length > 3 ? f[3] : "";
            final boolean isSeries = (ClaudeIptv.tab == ClaudeIptv.SERIES);
            // Set tag before cache peek so recycled views cancel any stale in-flight poster load from a prior row.
            h.iv.setTag(title);
            android.graphics.Bitmap cached = (own != null && own.length() > 0) ? ClaudeImg.peek(own, Math.max(cell, 240)) : null;
            if (cached != null) {
                applyGridLogo(h.iv, h.ov, cached, cell, true);
            } else {
                h.iv.setImageBitmap(cinemaBadge(f[1], cell, ih, isSeries));
                if (h.iv.getScaleType() != ImageView.ScaleType.CENTER_CROP) h.iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                loadPosterWithTmdb(h.iv, h.ov, f[1], own, cell, ih, isSeries);
            }
        }







        View.OnClickListener clicker = new View.OnClickListener() {



            @Override public void onClick(final View v) {



                if (gridBusy()) return;



                v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(80).withEndAction(new Runnable() {
                    @Override public void run() { v.animate().scaleX(1f).scaleY(1f).setDuration(120).start(); }
                }).start();
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    GradientDrawable tapRing = new GradientDrawable();
                    tapRing.setColor(0x00000000);
                    tapRing.setCornerRadius(h.rad);
                    tapRing.setStroke(Math.max(2, s(a, 2.5f)), 0xff22d3ee);
                    h.box.setForeground(tapRing);
                }
                showTuneSelection(f[1], f[2]);
                playShown(a, i, 0, 0);



            }



        };



        h.root.setOnClickListener(clicker);



        h.box.setClickable(false);



        if (h.iv != null) h.iv.setClickable(false);



        if (h.ov != null) h.ov.setClickable(false);



        if (h.nameText != null) h.nameText.setClickable(false);







        View.OnLongClickListener longClicker = new View.OnLongClickListener() {



            @Override public boolean onLongClick(final View v) {



                if (gridBusy()) return false;



                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);



                final boolean on = ClaudeIptv.toggleFav(a, f);



                favouriteFeedback(a, v, on);



                Toast.makeText(a, (on ? "♥ Added to Favourites: " : "Removed from Favourites: ") + cleanDisplayTitle(f[1]), Toast.LENGTH_SHORT).show();



                if (ClaudeIptv.tab == ClaudeIptv.FAV) {



                    v.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setDuration(220).withEndAction(new Runnable() {



                        @Override public void run() {



                            iptvOpenTab(a, ClaudeIptv.FAV);



                        }



                    }).start();



                }



                return true;



            }



        };



        h.root.setOnLongClickListener(longClicker);



        h.box.setLongClickable(false);



        if (h.iv != null) h.iv.setLongClickable(false);



        if (h.ov != null) h.ov.setLongClickable(false);



        if (h.nameText != null) h.nameText.setLongClickable(false);



    }







    /** Clear visual confirmation for the long-press favourite action. */



    private static void favouriteFeedback(final Activity a, final View targetView, final boolean added) {



        if (layer == null) return;



        final TextView mark = new TextView(a);



        mark.setText(added ? "♥" : "♡");



        mark.setTextColor(added ? 0xffff1744 : 0xffff4d6d);



        mark.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 96));



        mark.setGravity(Gravity.CENTER);



        mark.setShadowLayer(24f, 0f, 4f, added ? 0xccff1744 : 0x88ff2448);



        mark.setAlpha(0f);







        int[] loc = new int[2];



        int cardW = s(a, 130), cardH = s(a, 130);



        int posX = layer.getWidth() / 2 - cardW / 2;



        int posY = layer.getHeight() / 2 - cardH / 2;



        if (targetView != null) {



            targetView.getLocationOnScreen(loc);



            int[] lloc = new int[2];



            layer.getLocationOnScreen(lloc);



            posX = (loc[0] - lloc[0]) + (targetView.getWidth() / 2) - (cardW / 2);



            posY = (loc[1] - lloc[1]) + (targetView.getHeight() / 2) - (cardH / 2);



        }







        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(cardW, cardH);



        lp.leftMargin = Math.max(0, posX);



        lp.topMargin = Math.max(0, posY);



        layer.addView(mark, lp);



        mark.setScaleX(0.2f);



        mark.setScaleY(0.2f);



        mark.animate()



            .alpha(1f)



            .scaleX(1.35f)



            .scaleY(1.35f)



            .translationYBy(s(a, -36))



            .setDuration(240)



            .withEndAction(new Runnable() {



                @Override public void run() {



                    mark.animate()



                        .setStartDelay(200)



                        .alpha(0f)



                        .scaleX(1.6f)



                        .scaleY(1.6f)



                        .translationYBy(s(a, -48))



                        .setDuration(280)



                        .withEndAction(new Runnable() {



                            @Override public void run() {



                                if (mark.getParent() instanceof ViewGroup) {



                                    ((ViewGroup) mark.getParent()).removeView(mark);



                                }



                            }



                        }).start();



                }



            }).start();



    }







    private static final android.util.LruCache<Bitmap, Object[]> PLATE_CACHE = new android.util.LruCache<Bitmap, Object[]>(128);



    private static final android.util.LruCache<String, Bitmap> BADGE_CACHE = new android.util.LruCache<String, Bitmap>(160);



    private static final android.util.LruCache<String, Bitmap> POSTER_CACHE = new android.util.LruCache<String, Bitmap>(120);







    /** Clean, high-contrast broadcaster emblem placeholder (never draws fake text/words). */



    /** Vibrant AI broadcast badges for TV channels without remote logos - zero black thumbnails. */



    static Bitmap brandBadge(String name, int pal, int cell) {



        String safeName = (name == null || name.trim().length() == 0) ? "TV" : cleanDisplayTitle(name);



        String cacheKey = safeName + "_" + cell;



        Bitmap cached = BADGE_CACHE.get(cacheKey);



        if (cached != null) return cached;







        int sz = Math.max(180, cell > 0 ? cell : 256);



        Bitmap bm = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);



        Canvas c = new Canvas(bm);



        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);







        String low = safeName.toLowerCase(java.util.Locale.US);







        int c1, c2, accent;



        String badgeTag = "HD";



        if (low.contains("star")) {



            c1 = 0xff2e1a00; c2 = 0xff5c3500; accent = 0xffffb300; badgeTag = "STAR";



        } else if (low.contains("sony")) {



            c1 = 0xff2b0008; c2 = 0xff610018; accent = 0xffff1744; badgeTag = "SONY";



        } else if (low.contains("color") || low.contains("colour")) {



            c1 = 0xff1c052e; c2 = 0xff4f0d6b; accent = 0xffd500f9; badgeTag = "COLORS";



        } else if (low.contains("zee") || low.contains("&pic") || low.contains("&tv")) {



            c1 = 0xff02132e; c2 = 0xff063273; accent = 0xff00b0ff; badgeTag = "ZEE";



        } else if (low.contains("news") || low.contains("aaj tak") || low.contains("abp") || low.contains("ndtv") || low.contains("india today")) {



            c1 = 0xff3b0000; c2 = 0xff750808; accent = 0xffff3d00; badgeTag = "NEWS";



        } else if (low.contains("sport") || low.contains("ten") || low.contains("cricket")) {



            c1 = 0xff002b11; c2 = 0xff045424; accent = 0xff00e676; badgeTag = "SPORTS";



        } else if (low.contains("cinema") || low.contains("movie") || low.contains("film")) {



            c1 = 0xff291800; c2 = 0xff5e3400; accent = 0xffffab00; badgeTag = "CINEMA";



        } else if (low.contains("dd ")) {



            c1 = 0xff002447; c2 = 0xff084882; accent = 0xffff9933; badgeTag = "DD";



        } else {



            int[][] themes = {



                {0xff1a0933, 0xff3b166e, 0xff7c4dff},



                {0xff001f3f, 0xff003f7f, 0xff00e5ff},



                {0xff330d00, 0xff6e1d00, 0xffff6e40},



                {0xff042612, 0xff094f26, 0xff1de9b6},



                {0xff33001f, 0xff690040, 0xffff4081},



                {0xff0e1e24, 0xff1e3a45, 0xff64ffda},



                {0xff241c00, 0xff473700, 0xffffd700},



                {0xff1e1e24, 0xff33333d, 0xffb0bec5}



            };



            int th = Math.abs(safeName.hashCode()) % themes.length;



            c1 = themes[th][0]; c2 = themes[th][1]; accent = themes[th][2];



            badgeTag = "LIVE";



        }







        // Generated channel logo: colour tile with a lit rim, the channel wordmark in the middle, a small tag underneath

        RectF tile = new RectF(sz * 0.06f, sz * 0.14f, sz * 0.94f, sz * 0.86f);

        float rr = sz * 0.16f;

        p.setStyle(Paint.Style.FILL);

        p.setShader(new LinearGradient(0, tile.top, 0, tile.bottom, c2, c1, Shader.TileMode.CLAMP));

        c.drawRoundRect(tile, rr, rr, p);

        p.setShader(null);

        p.setStyle(Paint.Style.STROKE);

        p.setStrokeWidth(Math.max(2f, sz * 0.018f));

        p.setColor(accent);

        c.drawRoundRect(tile, rr, rr, p);

        p.setStyle(Paint.Style.FILL);



        String word = safeName.replaceAll("(?i)\\b(hd|fhd|uhd|4k|sd)\\b", " ").replaceAll("\\s+", " ").trim().toUpperCase(java.util.Locale.US);

        if (word.length() == 0) word = "TV";

        String l1 = word, l2 = "";

        if (word.length() > 8) {

            int cut = word.lastIndexOf(' ', Math.min(word.length() - 1, 10));

            if (cut > 2) {

                l1 = word.substring(0, cut);

                l2 = word.substring(cut + 1);

                if (l2.length() > 12) l2 = l2.substring(0, 12);

            } else if (word.length() > 12) {

                l1 = word.substring(0, 12);

            }

        }

        p.setColor(0xffffffff);

        p.setTextAlign(Paint.Align.CENTER);

        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        p.setShadowLayer(sz * 0.02f, 0, sz * 0.012f, 0xaa000000);

        float maxW = tile.width() * 0.84f;

        float txt = sz * (l2.length() > 0 ? 0.17f : 0.21f);

        p.setTextSize(txt);

        float w1 = Math.max(p.measureText(l1), l2.length() > 0 ? p.measureText(l2) : 0f);

        if (w1 > maxW) txt = txt * maxW / w1;

        p.setTextSize(txt);

        float cy = tile.centerY() - (l2.length() > 0 ? txt * 0.15f : sz * 0.03f);

        Paint.FontMetrics fm = p.getFontMetrics();

        float base = cy - (fm.ascent + fm.descent) / 2f;

        if (l2.length() > 0) {

            c.drawText(l1, sz / 2f, base - txt * 0.55f, p);

            c.drawText(l2, sz / 2f, base + txt * 0.55f, p);

        } else {

            c.drawText(l1, sz / 2f, base, p);

        }

        p.clearShadowLayer();

        p.setColor(accent);

        p.setTextSize(sz * 0.085f);

        c.drawText(badgeTag, sz / 2f, tile.bottom - sz * 0.055f, p);



        BADGE_CACHE.put(cacheKey, bm);



        return bm;



    }







    private static volatile Bitmap moviePlaceholder, seriesPlaceholder;

    /** Shared static placeholder for unseen movie/series cards while scrolling (avoids 240x360 Bitmap/Canvas churn per card). */
    private static Bitmap posterPlaceholder(boolean isSeries) {
        Bitmap cached = isSeries ? seriesPlaceholder : moviePlaceholder;
        if (cached != null && !cached.isRecycled()) return cached;
        int w = 240, h = 360;
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int topCol = isSeries ? 0xff1e1035 : 0xff111827;
        int botCol = isSeries ? 0xff090412 : 0xff030712;
        p.setShader(new LinearGradient(0, 0, 0, h, topCol, botCol, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(isSeries ? 0xffa855f7 : 0xffeab308);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3f);
        c.drawRoundRect(new RectF(w / 2f - 30, 110, w / 2f + 30, 150), 8f, 8f, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(w / 2f - 12, 130, 5f, p);
        c.drawCircle(w / 2f + 12, 130, 5f, p);
        RectF badgeRf = new RectF(w * 0.2f, h - 50, w * 0.8f, h - 22);
        p.setColor(isSeries ? 0xff7c3aed : 0xffb45309);
        c.drawRoundRect(badgeRf, 10f, 10f, p);
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));
        p.setTextSize(16f);
        c.drawText(isSeries ? "★ SERIES ★" : "★ MOVIE ★", w / 2f, h - 30, p);
        if (isSeries) seriesPlaceholder = bm; else moviePlaceholder = bm;
        return bm;
    }

    /** Cinema art poster card for movies and series, ensuring no blank black boxes exist while scrolling. */
    static Bitmap cinemaBadge(String name, int cell, int ih, boolean isSeries) {
        return posterPlaceholder(isSeries);
    }







    private static void loadPosterWithTmdb(final ImageView iv, final TextView ov, final String title, final String serverUrl, final int cell, final int ih, final boolean isSeries) {



        iv.setTag(title);



        ClaudeImg.loadWithTmdbFallback(title, serverUrl, isSeries, Math.max(cell, 240), new ClaudeImg.Want() {



            @Override public boolean want() { return title.equals(iv.getTag()); }



            @Override public void got(final android.graphics.Bitmap b) {



                if (!title.equals(iv.getTag())) return;



                if (b != null) {



                    applyGridLogo(iv, ov, b, cell, true);



                }



            }



        });



    }







    /** {bitmap, kind, colour}: kind 0 = light plate (dark logo), 1 = dark plate (white logo), 2 = plate in the logo's own background colour. */



    private static Object[] plateFor(android.graphics.Bitmap b) {



        if (b == null) return new Object[] {null, 0, 0};



        Object[] cached = PLATE_CACHE.get(b);



        if (cached != null) return cached;



        try {



            int w = b.getWidth(), h = b.getHeight();



            int x0 = w, y0 = h, x1 = -1, y1 = -1;                  // trim transparent margins first



            for (int y = 0; y < h; y += 2) {



                for (int x = 0; x < w; x += 2) {



                    if (((b.getPixel(x, y) >>> 24) & 255) > 60) {



                        if (x < x0) x0 = x;



                        if (x > x1) x1 = x;



                        if (y < y0) y0 = y;



                        if (y > y1) y1 = y;



                    }



                }



            }



            if (x1 > x0 + 8 && y1 > y0 + 8 && ((x1 - x0 + 2) < w * 0.96f || (y1 - y0 + 2) < h * 0.96f)) {



                int margin = Math.max(4, Math.round(Math.min(w, h) * 0.05f));



                int nx0 = Math.max(0, x0 - margin);



                int ny0 = Math.max(0, y0 - margin);



                int nw = Math.min(w - nx0, (x1 - x0 + 2) + margin * 2);



                int nh = Math.min(h - ny0, (y1 - y0 + 2) + margin * 2);



                if (nw > 10 && nh > 10) {



                    b = android.graphics.Bitmap.createBitmap(b, nx0, ny0, nw, nh);



                    w = b.getWidth();



                    h = b.getHeight();



                }



            }



            int[] ex = {b.getPixel(1, 1), b.getPixel(w - 2, 1), b.getPixel(1, h - 2), b.getPixel(w - 2, h - 2), b.getPixel(w / 2, 1), b.getPixel(w / 2, h - 2)};



            int al = 0, r = 0, g = 0, bl = 0;



            for (int c : ex) {



                al += (c >>> 24) & 255;



                r += (c >> 16) & 255;



                g += (c >> 8) & 255;



                bl += c & 255;



            }



            al /= 6;



            r /= 6;



            g /= 6;



            bl /= 6;



            int edge = 0xff000000 | (r << 16) | (g << 8) | bl;



            int op = 0, tot = 0;



            for (int y = 0; y < h; y += 4) {



                for (int x = 0; x < w; x += 4) {



                    tot++;



                    if (((b.getPixel(x, y) >>> 24) & 255) > 200) op++;



                }



            }



            float ar = (float) w / h;



            boolean artSquare = tot > 0 && op > tot * 0.82f && ar > 0.88f && ar < 1.14f && lum(edge) < 215;



            if (artSquare && al <= 200) edge = 0xff000000 | (b.getPixel(2, h / 2) & 0xffffff);



            if (al > 200 || artSquare) {
                // Border-connected BFS flood-fill removal for uniform white mats (lum > 205) or solid flat square boxes (RGB delta <= 32)
                int dmax = 0;
                for (int c : ex) {
                    dmax = Math.max(dmax, Math.abs(((c >> 16) & 255) - r));
                    dmax = Math.max(dmax, Math.abs(((c >> 8) & 255) - g));
                    dmax = Math.max(dmax, Math.abs((c & 255) - bl));
                }
                if (dmax <= 34 || lum(edge) > 205) {
                    android.graphics.Bitmap stripped = stripFlatBg(b);
                    if (stripped != null) {
                        Object[] res = new Object[] {stripped, 0, 0};
                        PLATE_CACHE.put(b, res);
                        return res;
                    }
                }
            }



            int n = 0, light = 0, dark = 0;



            for (int y = 0; y < h; y += 3) {



                for (int x = 0; x < w; x += 3) {



                    int c = b.getPixel(x, y);



                    if (((c >>> 24) & 255) > 120) {



                        n++;



                        if (lum(c) > 165) light++;



                        else if (lum(c) < 70) dark++;



                    }



                }



            }



            Object[] res;



            if (n > 0 && light > n * 0.10f) res = new Object[] {b, 1, dark < n * 0.03f ? 0xff2b2e35 : 0xff4a4e58};



            else res = new Object[] {b, 0, 0};



            PLATE_CACHE.put(b, res);



            return res;



        } catch (Throwable e) {



            Object[] def = new Object[] {b, 0, 0};



            PLATE_CACHE.put(b, def);



            return def;



        }



    }

    /** Fast border-connected BFS flood-fill removing uniform white/solid square mats behind channel logos. */
    static android.graphics.Bitmap stripFlatBg(android.graphics.Bitmap src) {
        if (src == null || src.isRecycled()) return src;
        int w = src.getWidth(), h = src.getHeight();
        if (w < 8 || h < 8 || w > 512 || h > 512) return src;
        try {
            int[] cs = {src.getPixel(1, 1), src.getPixel(w - 2, 1), src.getPixel(1, h - 2), src.getPixel(w - 2, h - 2)};
            int rSum = 0, gSum = 0, bSum = 0;
            for (int c : cs) {
                if (((c >>> 24) & 255) < 180) return src;
                rSum += (c >> 16) & 255; gSum += (c >> 8) & 255; bSum += c & 255;
            }
            int er = rSum >> 2, eg = gSum >> 2, eb = bSum >> 2;
            int maxC = 0;
            for (int c : cs) {
                maxC = Math.max(maxC, Math.abs(((c >> 16) & 255) - er));
                maxC = Math.max(maxC, Math.abs(((c >> 8) & 255) - eg));
                maxC = Math.max(maxC, Math.abs((c & 255) - eb));
            }
            int edgeLum = (er * 299 + eg * 587 + eb * 114) / 1000;
            if (maxC > 36 && edgeLum <= 205) return src;

            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);
            boolean[] bg = new boolean[w * h];
            int[] q = new int[w * h];
            int head = 0, tail = 0;
            final int tol = 32;

            for (int x = 0; x < w; x++) {
                int iTop = x, iBot = (h - 1) * w + x;
                int cT = px[iTop], cB = px[iBot];
                if (!bg[iTop] && ((cT >>> 24) & 255) >= 180
                        && Math.abs(((cT >> 16) & 255) - er) <= tol && Math.abs(((cT >> 8) & 255) - eg) <= tol && Math.abs((cT & 255) - eb) <= tol) {
                    bg[iTop] = true; q[tail++] = iTop;
                }
                if (!bg[iBot] && ((cB >>> 24) & 255) >= 180
                        && Math.abs(((cB >> 16) & 255) - er) <= tol && Math.abs(((cB >> 8) & 255) - eg) <= tol && Math.abs((cB & 255) - eb) <= tol) {
                    bg[iBot] = true; q[tail++] = iBot;
                }
            }
            for (int y = 1; y < h - 1; y++) {
                int iL = y * w, iR = y * w + (w - 1);
                int cL = px[iL], cR = px[iR];
                if (!bg[iL] && ((cL >>> 24) & 255) >= 180
                        && Math.abs(((cL >> 16) & 255) - er) <= tol && Math.abs(((cL >> 8) & 255) - eg) <= tol && Math.abs((cL & 255) - eb) <= tol) {
                    bg[iL] = true; q[tail++] = iL;
                }
                if (!bg[iR] && ((cR >>> 24) & 255) >= 180
                        && Math.abs(((cR >> 16) & 255) - er) <= tol && Math.abs(((cR >> 8) & 255) - eg) <= tol && Math.abs((cR & 255) - eb) <= tol) {
                    bg[iR] = true; q[tail++] = iR;
                }
            }
            while (head < tail) {
                int cur = q[head++];
                int cx = cur % w, cy = cur / w;
                px[cur] = 0x00000000;
                int[] nb = {cx > 0 ? cur - 1 : -1, cx + 1 < w ? cur + 1 : -1, cy > 0 ? cur - w : -1, cy + 1 < h ? cur + w : -1};
                for (int ni : nb) {
                    if (ni < 0 || bg[ni]) continue;
                    int c = px[ni];
                    int a = (c >>> 24) & 255;
                    if (a < 180 || (Math.abs(((c >> 16) & 255) - er) <= tol && Math.abs(((c >> 8) & 255) - eg) <= tol && Math.abs((c & 255) - eb) <= tol)) {
                        bg[ni] = true;
                        q[tail++] = ni;
                    }
                }
            }
            if (tail == 0 || tail > (w * h * 96) / 100) return src;
            int minX = w, minY = h, maxX = -1, maxY = -1;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int idx = row + x;
                    if (bg[idx]) continue;
                    int c = px[idx];
                    if (((c >>> 24) & 255) > 16) {
                        if ((x > 0 && bg[idx - 1]) || (x + 1 < w && bg[idx + 1]) || (y > 0 && bg[idx - w]) || (y + 1 < h && bg[idx + w])) {
                            if (Math.abs(((c >> 16) & 255) - er) <= tol + 16 && Math.abs(((c >> 8) & 255) - eg) <= tol + 16 && Math.abs((c & 255) - eb) <= tol + 16) {
                                px[idx] = (0x55 << 24) | (c & 0x00ffffff);
                            }
                        }
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
            if (maxX - minX + 1 < 8 || maxY - minY + 1 < 8) return src;
            android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888);
            return android.graphics.Bitmap.createBitmap(out, minX, minY, maxX - minX + 1, maxY - minY + 1);
        } catch (Throwable ignore) {
            return src;
        }
    }







    private static boolean coldOrDark(int c) {



        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;



        return lum(c) < 80 || (b > r + 15 && b >= g - 10);



    }







    /** Name pill uses sleek 3D Convex Optical Glass Lens (never orange / clash). */



    private static void iptvPill(View circle, android.graphics.Bitmap logo, int pal) {



        try {



            if (!(circle.getParent() instanceof ViewGroup)) return;



            ViewGroup p = (ViewGroup) circle.getParent();



            if (p.getChildCount() < 2 || !(p.getChildAt(1) instanceof TextView)) return;



            TextView t = (TextView) p.getChildAt(1);



            t.setBackground(new ClaudeGlass.LensPill());



            t.setTextColor(0xf2ffffff);



            t.setShadowLayer(4f, 0f, 2f, 0xdd000000);



        } catch (Throwable ignore) {



        }



    }







    private static final android.util.LruCache<android.graphics.Bitmap, android.graphics.Bitmap> CLEAN_LOGO_CACHE =
            new android.util.LruCache<android.graphics.Bitmap, android.graphics.Bitmap>(128);

    static android.graphics.Bitmap cleanLogoCached(android.graphics.Bitmap b) {
        if (b == null) return null;
        android.graphics.Bitmap c = CLEAN_LOGO_CACHE.get(b);
        if (c != null) return c;
        c = cleanLogo(b);
        if (c != null) {
            CLEAN_LOGO_CACHE.put(b, c);
            CLEAN_LOGO_CACHE.put(c, c);
        }
        return c;
    }

    /** Apply frosted light backdrop to dark-foreground transparent logos so they never vanish on dark cards. */
    static void updateLogoBackdrop(final ImageView iv, final android.graphics.Bitmap b) {
        if (iv == null || b == null || !(iv.getParent() instanceof View)) return;
        final View box = (View) iv.getParent();
        if (!(box.getBackground() instanceof ClaudeCornerFrame)) return;
        int bw = b.getWidth(), bh = b.getHeight();
        if (bw <= 4 || bh <= 4) return;
        try {
            int[] pts = {
                b.getPixel(1, 1), b.getPixel(bw - 2, 1), b.getPixel(1, bh - 2), b.getPixel(bw - 2, bh - 2),
                b.getPixel(bw / 2, 1), b.getPixel(bw / 2, bh - 2), b.getPixel(1, bh / 2), b.getPixel(bw - 2, bh / 2)
            };
            int aSum = 0;
            for (int c : pts) aSum += (c >>> 24) & 255;
            int aAvg = aSum / pts.length;
            if (aAvg < 140) {
                long lumSum = 0; int fgCnt = 0, darkCnt = 0, lightCnt = 0;
                int stepX = Math.max(1, bw / 10), stepY = Math.max(1, bh / 10);
                for (int yy = stepY; yy < bh - 1; yy += stepY) {
                    for (int xx = stepX; xx < bw - 1; xx += stepX) {
                        int px = b.getPixel(xx, yy);
                        if (((px >>> 24) & 255) > 120) {
                            long l = (((px >> 16) & 255) * 299L + ((px >> 8) & 255) * 587L + (px & 255) * 114L) / 1000L;
                            lumSum += l;
                            fgCnt++;
                            if (l < 115) darkCnt++;
                            else if (l > 185) lightCnt++;
                        }
                    }
                }
                if (fgCnt > 0 && ((lumSum / fgCnt) < 125 || (darkCnt >= fgCnt * 0.42f && lightCnt < fgCnt * 0.16f))) {
                    ((ClaudeCornerFrame) box.getBackground()).setBaseColor(0xdfe2e8f0);
                }
            }
        } catch (Throwable ignore) {}
    }

    private static void applyGridLogo(final ImageView iv, final TextView ov, android.graphics.Bitmap b, final int cell, final boolean poster) {
        if (iv == null) return;
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            final android.graphics.Bitmap fb = (!poster && b != null) ? cleanLogoCached(b) : b;
            iv.post(new Runnable() {
                @Override public void run() { applyGridLogo(iv, ov, fb, cell, poster); }
            });
            return;
        }
        if (b != null) {
            if (!poster) {
                android.graphics.Bitmap cached = CLEAN_LOGO_CACHE.get(b);
                if (cached == null) {
                    final android.graphics.Bitmap raw = b;
                    final Object tag = iv.getTag();
                    iv.setImageBitmap(raw);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    updateLogoBackdrop(iv, raw);
                    LOGOS.execute(new Runnable() {
                        @Override public void run() {
                            final android.graphics.Bitmap cl = cleanLogoCached(raw);
                            iv.post(new Runnable() {
                                @Override public void run() {
                                    if (tag == null || tag.equals(iv.getTag())) {
                                        iv.setImageBitmap(cl);
                                        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                                        updateLogoBackdrop(iv, cl);
                                    }
                                }
                            });
                        }
                    });
                    if (ov != null) ov.setVisibility(View.GONE);
                    return;
                }
                b = cached;
            }
            iv.setImageBitmap(b);
            iv.setScaleType(poster ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
            if (!poster) updateLogoBackdrop(iv, b);
        }



        if (ov != null) ov.setVisibility(View.GONE);



    }







    private static void bindGridLogoAsync(final Activity a, final ImageView iv, final TextView ov, final String name, final String logoId, final String ownUrl, final int pal, final int cell) {



        if (iv == null) return;



        final String tag = name;



        iv.setTag(tag);



        if (logoId == null || logoId.length() == 0) {



            iv.setImageBitmap(brandBadge(name, pal, cell));



            if (ov != null) ov.setVisibility(View.GONE);



            return;



        }



        if (logoId.startsWith("local:")) {



            final String localFile = logoId.substring(6);



            android.graphics.Bitmap cached;



            synchronized (LOCAL) {



                cached = LOCAL.get(localFile);



            }



            if (cached != null) {



                applyGridLogo(iv, ov, cached, cell, false);



                return;



            }



            iv.setImageBitmap(brandBadge(name, pal, cell));



            LOGOS.execute(new Runnable() {



                @Override public void run() {



                    try {



                        final android.graphics.Bitmap bm = decodeLocalLogoAsset(a, localFile);

                        if (bm != null) {

                            synchronized (LOCAL) {

                                LOCAL.put(localFile, bm);



                            }



                            a.runOnUiThread(new Runnable() {



                                @Override public void run() {



                                    if (tag.equals(iv.getTag())) {



                                        applyGridLogo(iv, ov, bm, cell, false);



                                    }



                                }



                            });



                        }



                    } catch (Throwable ignore) {}



                }



            });



            return;



        }



        if (logoId.startsWith("http")) {



            android.graphics.Bitmap cached = ClaudeImg.peek(logoId, Math.max(cell, 200));



            if (cached != null) {



                applyGridLogo(iv, ov, cached, cell, false);



                return;



            }



            iv.setImageBitmap(brandBadge(name, pal, cell));



            ClaudeImg.load(logoId, Math.max(cell, 200), new ClaudeImg.Want() {
                @Override public boolean want() { return tag.equals(iv.getTag()); }
                @Override public void got(final android.graphics.Bitmap b) {
                    if (!tag.equals(iv.getTag())) return;
                    if (b != null) {
                        applyGridLogo(iv, ov, b, cell, false);
                    } else if (ownUrl != null && ownUrl.startsWith("http") && !ownUrl.equals(logoId)) {
                        // Fallback seamlessly to server stream_icon when curated CDN fails
                        ClaudeImg.load(ownUrl, Math.max(cell, 200), new ClaudeImg.Want() {
                            @Override public boolean want() { return tag.equals(iv.getTag()); }
                            @Override public void got(final android.graphics.Bitmap b2) {
                                if (b2 != null && tag.equals(iv.getTag())) {
                                    applyGridLogo(iv, ov, b2, cell, false);
                                }
                            }
                        });
                    }
                }
            });



            return;



        }



        iv.setImageBitmap(brandBadge(name, pal, cell));



        if (ov != null) ov.setVisibility(View.GONE);



    }







    private static void loadCellImage(final ImageView iv, final TextView ov, final String url, final String fb, final int cell, final boolean poster, final boolean canRetry) {



        if (url == null || url.length() == 0) return;



        iv.setTag(url);



        ClaudeImg.load(url, Math.max(cell, 200), new ClaudeImg.Want() {



            @Override public boolean want() { return url.equals(iv.getTag()); }







            @Override public void got(android.graphics.Bitmap b) {



                if (!url.equals(iv.getTag())) return;



                if (b == null) {



                    if (canRetry && url.startsWith("http://")) {



                        loadCellImage(iv, ov, "https://" + url.substring(7), fb, cell, poster, false);



                        return;



                    }



                    if (canRetry && fb != null && !fb.equals(url)) loadCellImage(iv, ov, fb, fb, cell, poster, false);



                    return;



                }



                applyGridLogo(iv, ov, b, cell, poster);



            }



        });



    }







    private static void rmTabs(final Activity a, LinearLayout top, int m) {



        String[] names = {"Radio", "Music"};



        int[] icons = {ClaudeIcon.RADIO, ClaudeIcon.MUSIC};



        for (int k = 0; k < 2; k++) {



            final int target = k + 1;



            android.graphics.Bitmap lg = assetBmp(a, k == 0 ? "logo_radio_t.png" : "logo_music_t.png");



            ClaudeOrb ready = lg == null ? null : new ClaudeOrb(a, new ClaudeBrand(lg, null, k == 0 ? 0xff9b3fe0 : 0xffffc940, k == 0 ? 0xff3b0a6e : 0xffff8f00, k == 0 ? 0xff7bff6a : 0xffff4dec, k == 0 ? 0xff4de3ff : 0xffd24dff, 1.0f)).animated();



            top.addView(roundTab(a, icons[k], modeColor(target), names[k], target == m, new View.OnClickListener() {



                @Override public void onClick(View v) { if (cur != target) set(a, target); }



            }, ready));



        }



    }







    /** Sorts channels by priority, then quality, then name. Ranks are computed once per channel (not once per comparison). */
    /**
     * Group of a channel in the list / bottom strip:
     * 0 Hindi HD (entertainment, movies, music, sports)  1 Hindi HD news  2 Hindi SD (same order)  3 Hindi SD news
     * 4 English (incl. English sports of other countries)  5 other Indian  6 Pakistani  7 rest  8 loops / mirrors / 24x7
     */
    /** adult channels go to the very end of the wheel */
    static boolean isAdultCh(String n, String c) {
        String t = " " + n + " " + c + " ";
        return t.contains("adult") || t.contains("xxx") || t.contains("18+") || t.contains("porn") || t.contains("erotic") || t.contains("playboy")
                || t.contains("penthouse") || t.contains("brazzers") || t.contains("hustler") || t.contains(" sex") || t.contains("sexy") || t.contains("nude")
                || t.contains("naked") || t.contains("milf") || t.contains("nsfw") || t.contains("hot tv") || t.contains("dorcel") || t.contains("redlight")
                || t.contains("fuck") || t.contains("blowjob") || t.contains("hardcore") || t.contains("fetish") || t.contains("escort") || t.contains("camgirl") || t.contains("webcam girl") || t.contains("for adults") || t.contains("adults only") || t.contains("private tv") || t.contains("sextv") || t.contains("sex tv");
    }

    /** the famous world sports channels (not Indian) */
    static boolean famousWorldSports(String n) {
        // only the real main channels: no event feeds (ESPN+ 273, Apple F1 002, PPV, main event), no BeIN Alkass / Baraeam / Drama / Movies
        String t = n.replace("1080", "").replace("2160", "");
        if (t.contains("espn+") || t.contains("event") || t.contains("ppv") || t.contains("alkass") || t.contains("baraeam") || t.contains("form") || t.contains("apple")
                || java.util.regex.Pattern.compile("\\d{3,}").matcher(t).find()) return false;
        return t.contains("espn") || t.contains("sky sport") || t.contains("tnt sport") || t.contains("bt sport") || t.contains("eurosport") || t.contains("fox sport")
                || t.contains("bein sport") || t.contains("willow") || t.contains("supersport") || t.contains("nbc sport") || t.contains("cbs sport");
    }

    /** information / documentary channels (Discovery, NatGeo ...) */
    static boolean isInfoCh(String n) {
        return n.contains("discovery") || n.contains("nat geo") || n.contains("national geographic") || n.contains("natgeo") || n.contains("animal planet") || n.contains("history")
                || n.contains("tlc") || n.contains("science") || n.contains("travelxp") || n.contains("bbc earth") || n.contains("dd kisan");
    }

    /** devotional channels */
    static boolean isDevotionalCh(String n, String c) {
        String t = n + " " + c;
        return t.contains("bhakti") || t.contains("devotional") || t.contains("aastha") || t.contains("sanskar") || t.contains("darshan") || t.contains("gurbani") || t.contains("religious")
                || t.contains("satsang") || t.contains("ishwar") || t.contains("sadhna") || t.contains("shubh tv") || t.contains("peace tv") || t.contains("kirtan") || t.contains("bhajan");
    }

    /** Bhojpuri / Punjabi / Haryanvi */
    static boolean isBhojPunHar(String n, String c) {
        String t = n + " " + c;
        return t.contains("bhojpuri") || t.contains("punjabi") || t.contains("haryanvi") || t.contains("haryana") || t.contains("ptc ") || t.contains("9x tashan") || t.contains("chardikla") || t.contains("mh one");
    }

    /**
     * THE ORDER OF THE WHEEL (owner's rules): adult channels LAST; the TOP is Hindi 4K, Indian sports 4K, famous world sports 4K, then Indian sports (HD, SD) and the famous world sports;
     * then ALL Hindi by category (entertainment, movies, music, news; HD before SD in each); only after the Hindi come the Hindi channels from abroad, English, the rest, Pakistani, loops and the other Indian languages.
     */
    /**
     * THE ORDER OF THE WHEEL (owner's final rules):
     * TOP: Hindi 4K, Indian sports 4K, famous world sports 4K  ->  information (Discovery / NatGeo ...)  ->  devotional  ->  Bhojpuri / Punjabi / Haryanvi
     * -> ALL Hindi by category, HD before SD (entertainment, movies, music, Indian sports, famous world sports, news)  ->  the other Indian channels
     * -> only then the rest (Hindi from abroad, English, ...); sports that are neither Indian nor famous (event feeds ...) at the very END; adult last (and blocked).
     */
    /**
     * ORDER BY THE SAME CATEGORIES AS THE MENU FILTER (language, then genre, then 4K / HD / SD), so no channel lands in the wrong place:
     * language: Hindi (all of it first), English, Punjabi / Bhojpuri / Haryanvi, other Indian languages, Urdu / Pakistan, the rest;
     * genre inside each language: entertainment, movies, music, kids, devotional, documentary, general, sports, news.
     * Loops / 24x7 near the end, adult last (blocked anyway).
     */
    static int channelGroup(String name, String cat, int rank, int quality) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);
        if (isAdultCh(n, c)) return 9999999;
        String[] k = null;
        try { k = ClaudeIptv.classify(cat, name); } catch (Throwable ignore) {}
        String lang = k != null && k.length > 1 ? k[1] : "";
        String genre = k != null && k.length > 2 ? k[2] : "";
        if (genre == null || genre.length() == 0 || ClaudeIptv.G_4K.equals(genre)) { try { genre = ClaudeIptv.genreOf(name); } catch (Throwable ignore) { genre = ""; } }
        String t = n + " " + c;
        boolean regionalName = t.contains("tamil") || t.contains("telugu") || t.contains("malayalam") || t.contains("kannada") || t.contains("marathi") || t.contains("bengali") || t.contains("bangla") || t.contains("gujarati") || t.contains("odia") || t.contains("oriya") || t.contains("assamese") || n.startsWith("bd:") || n.startsWith("tm:");
        boolean bph = t.contains("bhojpuri") || t.contains("punjabi") || t.contains("haryanvi") || t.contains("haryana");
        int L;
        if (bph || "Punjabi".equals(lang) || "Bhojpuri".equals(lang)) L = 2;
        else if (regionalName || "Tamil".equals(lang) || "Telugu".equals(lang) || "Malayalam".equals(lang) || "Kannada".equals(lang) || "Marathi".equals(lang) || "Gujarati".equals(lang) || "Bengali".equals(lang) || "Odia".equals(lang) || "Assamese".equals(lang)) L = 3;
        else if ("Hindi".equals(lang) || (lang.length() == 0 && (rank <= 40 || t.contains("hindi")))) L = 0;
        else if ("English".equals(lang) || t.contains("english") || n.startsWith("uk:") || n.startsWith("us:") || n.startsWith("en:")) L = 1;
        else if ("Urdu".equals(lang) || t.contains("pakistan") || n.startsWith("pk:") || n.startsWith("pk |")) L = 4;
        else if (rank == 60) L = 3;
        else L = 5;
        // a Hindi channel stays with the Hindi even when it comes from a foreign group (Carib / UK / USA / Canada mirrors of Star Plus, Aaj Tak ...)
        if (L != 0 && !bph && !regionalName) {
            String hn = " " + n.replaceAll("[^a-z0-9+&]+", " ") + " ";
            boolean hindiBrand = hn.contains(" star plus") || hn.contains(" starplus") || hn.contains(" star bharat") || hn.contains(" star gold") || hn.contains(" star utsav") || (hn.contains(" colors") && !hn.contains("infinity"))
                    || hn.contains(" zee tv") || hn.contains(" zeetv") || hn.contains(" zee cinema") || hn.contains(" zee anmol") || hn.contains(" zee news") || hn.contains(" sony sab") || hn.contains(" sab tv") && !hn.startsWith(" pk ")
                    || hn.contains(" sony max") || hn.contains(" sony tv") || hn.contains(" sony pal") || hn.contains(" aaj tak") || hn.contains(" abp news") || hn.contains(" ndtv india") || hn.contains(" india tv") || hn.contains(" &tv") || hn.contains(" & tv") || hn.contains(" dangal") || hn.contains(" b4u");
            if (hindiBrand && L != 4) L = 0;
        }
        int G;
        if (ClaudeIptv.G_ENT.equals(genre)) G = 0;
        else if (ClaudeIptv.G_MOV.equals(genre)) G = 1;
        else if (ClaudeIptv.G_MUSIC.equals(genre)) G = 2;
        else if (ClaudeIptv.G_SPORT.equals(genre)) G = 3;
        else if (ClaudeIptv.G_NEWS.equals(genre)) G = 4;
        else if (ClaudeIptv.G_KIDS.equals(genre)) G = 5;
        else if (ClaudeIptv.G_DOC.equals(genre)) G = 6;
        else if (ClaudeIptv.G_DEVO.equals(genre)) G = 9;
        else G = 7;                                                   // general
        // the channel's NAME wins over a loose group ("INDIA | SD", "ACTIVE", "TV"): every channel goes to its real category
        String pn = " " + n.replaceAll("[^a-z0-9+&]+", " ") + " ";
        if (isInfoCh(n)) G = 6;
        else if (pn.contains(" news") || pn.contains(" aaj tak") || pn.contains(" abp ") || pn.contains(" ndtv") || pn.contains(" samachar") || pn.contains(" khabar") || pn.contains(" times now") || pn.contains(" republic") || pn.contains(" india tv") || pn.contains(" zee hindustan") || pn.contains(" tv9") || pn.contains(" news18") || pn.contains(" cnbc") || pn.contains(" cnn") || pn.contains(" bbc news") || pn.contains(" al jazeera")) G = 4;
        else if (pn.contains(" sport") || pn.contains(" cricket") || pn.contains(" wwe") || pn.contains(" football") || pn.contains(" espn") || pn.contains(" ten 1") || pn.contains(" ten 2") || pn.contains(" ten 3") || pn.contains(" ten 5")) G = 3;
        else if (pn.contains(" kids") || pn.contains(" cartoon") || pn.contains(" pogo") || pn.contains(" nick") || pn.contains(" hungama") || pn.contains(" chutti") || pn.contains(" toon") || pn.contains(" sonic ") || pn.contains(" yay") || pn.contains(" disney junior") || pn.contains(" disney channel") || pn.contains(" baby")) G = 5;
        else if (pn.contains(" music") || pn.contains(" 9xm") || pn.contains(" mtv") || pn.contains(" zoom ") || pn.contains(" mastiii") || pn.contains(" zing") || pn.contains(" songs") || pn.contains(" 9x jalwa") || pn.contains(" sony mix") || pn.contains(" b4u music")) G = 2;
        else if (pn.contains(" movie") || pn.contains(" cinema") || pn.contains(" gold") || pn.contains(" max ") || pn.contains(" max 2") || pn.contains(" classic") || pn.contains(" bollywood") || pn.contains(" action") || pn.contains(" pictures") || pn.contains(" xplor") || pn.contains(" film") || pn.contains(" cineplex") || pn.contains(" flix") || pn.contains(" masala") || pn.contains(" manoranjan") || pn.contains(" goldmines") || pn.contains(" pix") || pn.contains(" hbo") || pn.contains(" mn+") || pn.contains(" movies now")) G = 1;
        if (isDevotionalCh(n, c) || pn.contains(" bhajan") || pn.contains(" salaam ") || pn.contains(" madani") || pn.contains(" qtv ") || pn.contains(" paigam") || pn.contains(" god tv") || pn.contains(" jinvani") || pn.contains(" arihant") || pn.contains(" paras ")) G = 9;
        boolean dd = pn.startsWith(" dd ") || pn.contains(" in dd ") || pn.contains(" dd ") || pn.contains("doordarshan");
        if (dd && G != 3 && G != 4) G = 9;                            // Doordarshan (DD National, DD Bharati, DD UP / Bihar / MP / Kashmir, DD Kisan, DD Urdu ...): their own category
        boolean famous = pn.contains(" star plus") || pn.contains(" starplus") || pn.contains(" colors ") || pn.contains(" colors") && !pn.contains("colors infinity") || pn.contains(" sony ") || pn.contains(" sony tv") || pn.contains(" sab ") || pn.contains(" zee tv") || pn.contains(" zeetv") || pn.contains(" &tv") || pn.contains(" & tv") || pn.contains(" star bharat") || pn.contains(" dangal")
                || pn.contains(" sony max") || pn.contains(" star gold") || pn.contains(" zee cinema") || pn.contains(" &pictures") || pn.contains(" colors cineplex") || pn.contains(" 9xm") || pn.contains(" mtv") || pn.contains(" zoom ")
                || pn.contains(" hbo") || pn.contains(" star movies") || pn.contains(" sony pix") || pn.contains(" axn") || pn.contains(" comedy central") || pn.contains(" star world") || pn.contains(" bbc ") || pn.contains(" cnn") || pn.contains(" aaj tak") || pn.contains(" ndtv") || pn.contains(" abp ");
        boolean k4 = n.contains("4k") || n.contains("uhd") || n.contains("2160");
        boolean hd = n.contains(" hd") || n.endsWith("hd") || n.contains("hd ") || n.contains("fhd") || n.contains("1080");
        // most-watched in India first (BARC-style rating order), then the other famous ones, then the rest; each 4K, HD, SD
        String[] TOP = {" star plus", " starplus", " sony sab", " sab ", " colors ", " zee tv", " zeetv", " star bharat", " sony tv", " sony entertainment", " dangal", " &tv", " & tv", " zee anmol", " colors rishtey", " star utsav", " sony pal", " shemaroo umang",
                " star gold", " sony max", " zee cinema", " colors cineplex", " &pictures", " & pictures", " zee action", " sony wah", " star movies", " sony pix", " hbo", " mn+", " movies now",
                " 9xm", " mtv", " zoom ", " b4u music", " sony mix", " zing", " aaj tak", " abp news", " india tv", " zee news", " ndtv", " republic", " news18", " times now", " cnn", " bbc ",
                " star sports", " sony sports", " sony ten", " dd sports", " pogo", " nick", " cartoon network", " hungama", " discovery", " nat geo", " national geographic", " animal planet", " history"};
        int fi = 99;
        for (int i = 0; i < TOP.length; i++) if (pn.contains(TOP[i])) { fi = i; break; }
        if (fi == 99 && famous) fi = 80;
        int Q = fi * 3 + (k4 ? 0 : hd ? 1 : 2);
        int base = L * 10000 + G * 1000 + Q;
        if (rank >= 2000) base += 60000;                              // loops / 24x7 / actors' VOD: after all languages
        if (G == 3 && L >= 1 && !famousWorldSports(n) && rank != 30) base += 70000;   // sports feeds that are neither Indian nor famous
        if (G == 9) base = 900000 + L * 1000 + Q;           // devotional and Doordarshan / DD regional: at the END
        return base;
    }

    static int channelGroupV3(String name, String cat, int rank, int quality) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);
        if (isAdultCh(n, c)) return 99;
        if (rank >= 2000) return 80;                                  // loops, 24x7, actors' VOD
        boolean hd = n.contains(" hd") || n.endsWith("hd") || n.contains("hd ") || n.contains("fhd") || n.contains("1080") || n.contains("4k") || n.contains("uhd");
        boolean k4 = n.contains("4k") || n.contains("uhd") || n.contains("2160") || c.contains("4k") || c.contains("uhd");
        boolean sp = n.contains("sport") || n.contains("cricket") || n.contains("wwe") || n.contains("football") || n.contains("fifa") || n.contains("tennis") || n.contains("badminton") || c.contains("sport");
        boolean hindiIndia = rank <= 40;                              // 10 entertainment, 20 movies, 25 music, 30 sports, 40 news
        boolean world = famousWorldSports(n);
        boolean pkc = n.startsWith("pk:") || n.startsWith("pk |") || n.contains("pakistan") || c.contains("pakistan") || n.contains("ptv ") || n.startsWith("ptv") || n.contains("geo ") || n.contains("ary ") || n.contains("hum tv");

        // 1. the very top
        if (k4 && hindiIndia && !sp) return rank <= 15 ? -12 : -11;   // Hindi 4K
        if (k4 && hindiIndia && sp) return -10;                       // Indian sports 4K
        if (k4 && world && !pkc) return -9;                           // famous world sports 4K
        // 2. Bhojpuri / Punjabi / Haryanvi are kept together, right behind the Hindi (see 3)
        boolean bpg = isBhojPunHar(n, c);
        boolean regional = n.contains("tamil") || n.contains("telugu") || n.contains("malayalam") || n.contains("kannada") || n.contains("marathi") || n.contains("bengali") || n.contains("bangla") || n.contains("gujarati")
                || n.contains("odia") || n.contains("oriya") || n.contains("assamese") || n.contains("kashmiri") || c.contains("tamil") || c.contains("telugu") || c.contains("malayalam") || c.contains("kannada")
                || c.contains("marathi") || c.contains("bengali") || c.contains("gujarati") || c.contains("odia") || c.contains("assamese");
        boolean kids = n.contains("kids") || n.contains("cartoon") || n.contains("pogo") || n.contains("nick") || n.contains("hungama") || n.contains("chutti") || n.contains("toon") || n.contains("sonic") || n.contains("yay") || n.contains("disney channel") || n.contains("disney junior") || c.contains("kids");
        boolean info = isInfoCh(n), dev = isDevotionalCh(n, c);
        // 3. ALL Hindi in ONE block: entertainment, movies, music, kids, devotional, information, Indian sports, news; HD before SD in each
        boolean hindiBlock = !bpg && (hindiIndia || (rank == 60 && !regional && (kids || info || dev)));
        if (hindiBlock) {
            int band;
            if (rank <= 10) band = 0;                                 // entertainment
            else if (rank <= 20) band = 2;                            // movies
            else if (rank <= 25) band = 4;                            // music
            else if (rank <= 30) band = 6;                            // Indian sports
            else if (rank <= 40 && !kids && !info && !dev) band = 8;  // news
            else if (kids) band = 10;                                 // kids
            else if (dev) band = 12;                                  // devotional
            else band = 14;                                           // information
            return band + (hd ? 0 : 1);
        }
        // 4. then Bhojpuri / Punjabi / Haryanvi, then the other Indian channels
        if (bpg) return 20;
        if (rank == 60) return 22;
        if (rank == 600) {
            if (n.startsWith("sun") || n.contains(" sun ") || n.contains("sun tv") || n.contains("sun music") || n.contains("sun news") || n.contains("gemini") || n.contains("udaya") || n.contains("surya")) return 22;
            return 70;
        }
        // 5. only AFTER all the Hindi / Indian: the famous world sports (other countries)
        if (world && !pkc && rank < 600) return 28 + (hd ? 0 : 1);
        // 5. only now the rest
        if (rank >= 500) {
            boolean hb = n.contains("hindi") || c.contains("hindi") || n.contains("bollywood") || n.contains("bharat") || n.contains("desi") || n.contains("sony") || n.contains("star plus") || n.contains("colors") || n.contains("zee") || n.contains("aaj tak") || n.contains("ndtv") || n.contains("abp") || n.contains("india tv") || n.contains("&tv") || n.contains("& tv") || n.contains("&pictures") || n.contains("& pictures") || n.contains("cineplex") || n.contains("b4u") || n.contains("9xm") || n.contains("dangal") || n.contains("zing") || n.contains("mtv india");
            if (hb) {
                if (sp) return 34;
                if (n.contains("news") || n.contains("samachar") || n.contains("khabar") || n.contains("aaj tak") || n.contains("abp") || n.contains("ndtv") || n.contains("republic") || n.contains("india tv")) return 36;
                if (n.contains("movie") || n.contains("cinema") || n.contains("gold") || n.contains("max") || n.contains("pictures") || n.contains("xplor") || n.contains("bolly") || n.contains("film") || n.contains("cineplex")) return 32;
                if (n.contains("music") || n.contains("9xm") || n.contains("mtv") || n.contains("zing") || n.contains("zoom") || n.contains("mastiii")) return 33;
                return 31;
            }
        }
        if (pkc) return 60;
        boolean english = n.contains("english") || c.contains("english") || n.startsWith("en:") || n.startsWith("uk:") || n.startsWith("us:")
                || n.contains("star movies") || n.contains("sony pix") || n.contains("movies now") || n.contains("mn+") || n.contains("hbo")
                || n.contains("romedy") || n.contains("zee cafe") || n.contains("comedy central") || n.contains("colors infinity")
                || n.contains("axn") || n.contains("star world") || n.contains("bbc") || n.contains("cnn") || n.contains("cnbc");
        if (english && !sp) return hd ? 40 : 41;
        if (sp) return 75;                                            // sports that are neither Indian nor famous (event feeds ...): the very end
        return 70;
    }

    static int channelGroupV1(String name, String cat, int rank, int quality) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);
        if (isAdultCh(n, c)) return 99;
        if (rank >= 2000) return 80;                                  // loops, 24x7, actors' VOD
        boolean hd = n.contains(" hd") || n.endsWith("hd") || n.contains("hd ") || n.contains("fhd") || n.contains("1080") || n.contains("4k") || n.contains("uhd");
        boolean k4 = n.contains("4k") || n.contains("uhd") || n.contains("2160") || c.contains("4k") || c.contains("uhd");
        boolean sp = n.contains("sport") || n.contains("cricket") || n.contains("wwe") || n.contains("football") || n.contains("fifa") || n.contains("tennis") || n.contains("badminton") || c.contains("sport");
        boolean hindiIndia = rank <= 40;                              // 10 entertainment, 20 movies, 25 music, 30 sports, 40 news (Hindi / Indian national)
        boolean world = famousWorldSports(n);
        boolean pkc = n.startsWith("pk:") || n.startsWith("pk |") || n.contains("pakistan") || c.contains("pakistan") || n.contains("ptv ") || n.startsWith("ptv") || n.contains("geo ") || n.contains("ary ") || n.contains("hum tv");

        // 1. TOP
        if (k4 && hindiIndia && !sp) return rank <= 15 ? -12 : -11;   // Hindi 4K
        if (k4 && hindiIndia && sp) return -10;                       // Indian sports 4K
        if (k4 && world && !pkc) return -9;                           // famous world sports 4K
        if (rank == 30) return hd ? -8 : -7;                          // Indian sports (HD, then SD)
        if (world && !pkc && rank >= 100 && rank < 600) return -6;    // famous world sports
        // (other 4K channels are NOT forced to the top any more: they fall into their normal place below)

        // 2. ALL Hindi, by category, HD before SD
        if (hindiIndia) {
            int band = rank <= 10 ? 0 : rank <= 20 ? 2 : rank <= 25 ? 4 : rank <= 30 ? 6 : 8;      // entertainment, movies, music, (sports), news
            return band + (hd ? 0 : 1);
        }

        // 3. only after the Hindi: Sun / foreign, Hindi channels from abroad, English, the rest, Pakistani, other Indian languages last
        if (rank == 600) {
            if (n.startsWith("sun") || n.contains(" sun ") || n.contains("sun tv") || n.contains("sun music") || n.contains("sun news") || n.contains("gemini") || n.contains("udaya") || n.contains("surya")) return 95;
            return 70;
        }
        if (rank >= 500) {
            boolean hb = n.contains("hindi") || c.contains("hindi") || n.contains("bollywood") || n.contains("bharat") || n.contains("desi") || n.contains("sony") || n.contains("star plus") || n.contains("colors") || n.contains("zee") || n.contains("aaj tak") || n.contains("ndtv") || n.contains("abp") || n.contains("india tv") || n.contains("&tv") || n.contains("& tv") || n.contains("&pictures") || n.contains("& pictures") || n.contains("cineplex") || n.contains("b4u") || n.contains("9xm") || n.contains("dangal") || n.contains("zing") || n.contains("mtv india");
            if (hb) {
                if (sp) return 34;
                if (n.contains("news") || n.contains("samachar") || n.contains("khabar") || n.contains("aaj tak") || n.contains("abp") || n.contains("ndtv") || n.contains("republic") || n.contains("india tv")) return 36;
                if (n.contains("movie") || n.contains("cinema") || n.contains("gold") || n.contains("max") || n.contains("pictures") || n.contains("xplor") || n.contains("bolly") || n.contains("film") || n.contains("cineplex")) return 32;
                if (n.contains("music") || n.contains("9xm") || n.contains("mtv") || n.contains("zing") || n.contains("zoom") || n.contains("mastiii")) return 33;
                return 31;
            }
        }
        if (pkc) return 60;
        boolean english = n.contains("english") || c.contains("english") || n.startsWith("en:") || n.startsWith("uk:") || n.startsWith("us:")
                || n.contains("sky sports") || n.contains("espn") || n.contains("bein") || n.contains("tnt sports") || n.contains("willow")
                || n.contains("fox sports") || n.contains("star sports") || n.contains("sony ten") || n.contains("supersport")
                || n.contains("hbo") || n.contains("star movies") || n.contains("sony pix") || n.contains("movies now") || n.contains("mn+")
                || n.contains("romedy") || n.contains("zee cafe") || n.contains("comedy central") || n.contains("colors infinity")
                || n.contains("axn") || n.contains("star world") || n.contains("bbc") || n.contains("cnn") || n.contains("cnbc")
                || n.contains("discovery") || n.contains("nat geo") || n.contains("animal planet") || n.contains("history");
        if (english) return hd ? 40 : 41;                             // famous English / Discovery / NatGeo: HD then SD
        if (rank == 60) return 95;                                    // other Indian languages: the end of the circle
        return 70;
    }

    static int channelGroupOld(String name, String cat, int rank, int quality) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);

        // 4K channels ALWAYS FIRST! Check before foreign/rank>=500 checks so UK/US 4K are never pushed down
        boolean k4 = n.contains("4k") || n.contains("uhd") || n.contains("2160") || c.contains("4k") || c.contains("uhd");
        if (k4) {
            boolean isHindi = n.startsWith("in:") || n.startsWith("in |") || n.startsWith("ind:") || n.startsWith("india:") || c.contains("india") || c.contains("hindi");
            boolean sp4 = n.contains("sport") || n.contains("cricket") || n.contains("wwe") || n.contains("football") || n.contains("fifa") || n.contains("tennis") || n.contains("badminton") || c.contains("sport");
            boolean isReg = n.startsWith("bd:") || n.startsWith("tamil:") || n.startsWith("tm:") || n.startsWith("my:") || n.startsWith("telugu:") || n.startsWith("kannada:") || n.startsWith("marathi:") || n.startsWith("pb:") || c.contains("tamil") || c.contains("telugu") || c.contains("malayalam") || c.contains("kannada") || c.contains("marathi") || c.contains("bengali") || c.contains("punjabi");

            if (isHindi && !sp4 && !isReg) {
                if (rank <= 15) return -12; // 4K Hindi Entertainment (&TV, Colors, Sony, Zee TV, Star Plus)
                return -11;                 // 4K Hindi Movies & other Hindi 4K
            }
            if (sp4 && isHindi) return -10; // 4K Indian Sports
            if (sp4) return -9;             // 4K English / World Sports (Sky Sports 4K, TNT 4K, Real 4K, etc.)
            if (isReg) return -8;           // 4K Regional Indian (Tamil 4K, Malayalam 4K, Telugu 4K)
            return -7;                      // 4K English / World General
        }

        // ORDER OF THE WHEEL (a circle, so India must be at BOTH ends): 4K, Hindi India (0..30), Hindi channels from abroad (31..37: entertainment, movies, music, sports, news),
        // English / world (40), Pakistani (60), the rest (70), loops (80), and the other Indian languages LAST (95): scrolling left from channel 1 still shows India.
        if (rank >= 2000) return 80;           // loops, 24x7, actors' VOD
        if (rank == 600) {                      // Sun network / south Indian, or other foreign (korea ...)
            if (n.startsWith("sun") || n.contains(" sun ") || n.contains("sun tv") || n.contains("sun music") || n.contains("sun news") || n.contains("gemini") || n.contains("udaya") || n.contains("surya")) return 95;
            return 70;
        }
        if (rank >= 500) {                      // overseas mirrors / foreign groups: the Hindi ones stay near India, in this order
            boolean hb = n.contains("hindi") || c.contains("hindi") || n.contains("bollywood") || n.contains("bharat") || n.contains("desi") || n.contains("sony") || n.contains("star plus") || n.contains("colors") || n.contains("zee") || n.contains("aaj tak") || n.contains("ndtv") || n.contains("abp") || n.contains("india tv") || n.contains("&tv") || n.contains("& tv") || n.contains("&pictures") || n.contains("& pictures") || n.contains("cineplex") || n.contains("b4u") || n.contains("9xm") || n.contains("dangal") || n.contains("zing") || n.contains("mtv india");
            if (hb) {
                if (n.contains("sport") || n.contains("cricket") || n.contains("wwe") || n.contains("football")) return 34;
                if (n.contains("news") || n.contains("samachar") || n.contains("khabar") || n.contains("aaj tak") || n.contains("abp") || n.contains("ndtv") || n.contains("republic") || n.contains("india tv")) return 36;
                if (n.contains("movie") || n.contains("cinema") || n.contains("gold") || n.contains("max") || n.contains("pictures") || n.contains("xplor") || n.contains("bolly") || n.contains("film") || n.contains("cineplex")) return 32;
                if (n.contains("music") || n.contains("9xm") || n.contains("mtv") || n.contains("zing") || n.contains("zoom") || n.contains("mastiii")) return 33;
                return 31;
            }
        }
        boolean pk = n.startsWith("pk:") || n.startsWith("pk |") || n.contains("pakistan") || c.contains("pakistan") || n.contains("ptv ") || n.startsWith("ptv") || n.contains("geo ") || n.contains("ary ") || n.contains("hum tv");
        if (pk) return 60;
        boolean hd = n.contains(" hd") || n.endsWith("hd") || n.contains("hd ") || n.contains("fhd") || n.contains("1080");
        if (rank <= 40) return (hd ? 0 : 20) + (rank == 40 ? 10 : 0);
        boolean english = n.contains("english") || c.contains("english") || n.startsWith("en:") || n.startsWith("uk:") || n.startsWith("us:")
                || n.contains("sky sports") || n.contains("espn") || n.contains("bein") || n.contains("tnt sports") || n.contains("willow")
                || n.contains("fox sports") || n.contains("star sports") || n.contains("sony ten") || n.contains("supersport")
                || n.contains("hbo") || n.contains("star movies") || n.contains("sony pix") || n.contains("movies now") || n.contains("mn+")
                || n.contains("romedy") || n.contains("zee cafe") || n.contains("comedy central") || n.contains("colors infinity")
                || n.contains("axn") || n.contains("star world") || n.contains("bbc") || n.contains("cnn") || n.contains("cnbc")
                || n.contains("discovery") || n.contains("nat geo") || n.contains("animal planet") || n.contains("history");
        if (english) return hd ? 40 : 41;      // famous English / Discovery / NatGeo ...: HD first, then SD
        if (rank == 60) return 95;             // other Indian languages: the END of the circle
        return 70;
    }

    static void sortChannels(List<String[]> list) {
        final java.util.IdentityHashMap<String[], int[]> key = new java.util.IdentityHashMap<String[], int[]>(list.size() * 2);
        for (String[] it : list) {
            if (it == null || it.length < 3) continue;
            int rk = channelPriorityRank(it[1], it[0]), q = streamQualityScore(it[1], it[0], it[2]);
            key.put(it, new int[] {channelGroup(it[1], it[0], rk, q), rk, q});
        }
        java.util.Collections.sort(list, new java.util.Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                int[] ka = key.get(a), kb = key.get(b);
                if (ka == null || kb == null) return ka == kb ? 0 : (ka == null ? 1 : -1);
                if (ka[0] != kb[0]) return ka[0] < kb[0] ? -1 : 1;
                if (ka[1] != kb[1]) return ka[1] < kb[1] ? -1 : 1;
                if (ka[2] != kb[2]) return ka[2] > kb[2] ? -1 : 1;
                return (a[1] != null && b[1] != null) ? a[1].compareToIgnoreCase(b[1]) : 0;
            }
        });
        // check file: the final order with group keys (read with adb, so every channel can be checked on the PC)
        if (list.size() > 1000) {
            try {
                java.io.File f = new java.io.File(ClaudeX.ctx.getExternalFilesDir(null), "iptv_order.tsv");
                java.io.PrintWriter w = new java.io.PrintWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8"));
                int i = 0;
                for (String[] it : list) { int[] kk = key.get(it); w.println((++i) + "\t" + (kk == null ? "" : kk[0]) + "\t" + (it.length > 1 ? it[1] : "") + "\t" + it[0]); }
                w.close();
            } catch (Throwable ignoreDump) {}
        }
    }

    /** Ranking/sorting thousands of channels used to freeze the UI thread for 10s+; it now happens on a worker thread. */
    // the last list that was ranked, and its ranked copy: re-opening IPTV reuses it instead of ranking 15k channels again
    private static volatile List<String[]> presortSrc = null;
    private static volatile List<String[]> presortOut = null;

    /** Ranks a channel list ahead of time (called off the UI thread once the disk cache loads), so IPTV opens instantly. */
    static synchronized void presort(List<String[]> list) {
        if (list == null || list.isEmpty()) return;
        if (presortSrc == list && presortOut != null) return;
        List<String[]> copy = new ArrayList<String[]>(list);
        sortChannels(copy);
        List<String[]> out = ClaudeIptv.deadLast(copy);
        presortOut = out;
        presortSrc = list;
        ClaudeIptv.perf("presort done " + out.size());
    }

    private static volatile int iptvRenderSeq = 0;
    private static void iptvRender(final Activity a, final boolean fromStart) {
        final int renderSeq = ++iptvRenderSeq;
        final List<String[]> live = ClaudeIptv.items;
        final int tabAt = ClaudeIptv.tab;
        final boolean rank = tabAt == ClaudeIptv.LIVE || tabAt == ClaudeIptv.FAV;
        if (rank && live == presortSrc && presortOut != null) {
            iptvRenderSorted(a, fromStart, new ArrayList<String[]>(presortOut), live.size());
            return;
        }
        final List<String[]> src = new ArrayList<String[]>(live);
        // Movies / Series lists (tens of thousands) are cleaned (dead / blocked items) on a worker thread: on the UI thread this took ~5 s
        if ((!rank && src.size() < 1500) || src.size() < 150) {
            if (rank) sortChannels(src);
            iptvRenderSorted(a, fromStart, ClaudeIptv.deadLast(src), src.size());
            return;
        }
        if (tabAt == ClaudeIptv.LIVE) {
            // the saved Live list is already in priority order: show it now, rank fully in the background for next time
            iptvRenderSorted(a, fromStart, src, src.size());
            new Thread(new Runnable() {
                @Override public void run() {
                    try { presort(live); } catch (Throwable ignore) {}
                }
            }, "stv-iptv-presort").start();
            return;
        }
        if (gridScroll != null && !rank) gridScroll.setOverlay(new LoadingRing(a));      // the list is being prepared: show the loader, never a blank screen
        new Thread(new Runnable() {
            @Override public void run() {
                final List<String[]> out;
                try {
                    if (rank) sortChannels(src);
                    out = ClaudeIptv.deadLast(src);
                    if (tabAt == ClaudeIptv.LIVE) { presortOut = out; presortSrc = live; }
                } catch (Throwable t) {
                    return;
                }
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (ClaudeIptv.tab == tabAt && cur == 5 && renderSeq == iptvRenderSeq) {
                            if (gridScroll != null && !rank) gridScroll.setOverlay(null);
                            iptvRenderSorted(a, fromStart, out, src.size());
                        }
                    }
                });
            }
        }, "stv-iptv-sort").start();
    }

    private static void iptvRenderSorted(final Activity a, boolean fromStart, List<String[]> sorted, int total) {

        ClaudeIptv.perf("iptvRender start " + sorted.size());

        shown = sorted;



        updateSharedLogos();



        idx = -1;



        for (int i = 0; i < shown.size(); i++) { String[] si = shown.get(i); if (si != null && si.length > 2 && si[2] != null && si[2].equals(nowUrl)) idx = i; }



        stripDirty = true;



        gridFill(a);



        if (fromStart && gridScroll != null) gridScroll.scrollTo(0, 0);



        if (gridScroll != null) gridScroll.kick();



        if (!iptvBrowse) iptvStrip(a);

        ClaudeIptv.perf("iptvRender end");

    }







    /**
     * Sleek modern glassmorphic loader: ambient ice-cyan halo, dual counter-rotating ultra-thin translucent glass arcs,
     * and a frosted translucent badge core. Used for both list loading and channel/movie playback tuning.
     */
    /** Cached shaders and bounds for drawOrbitLoader so animation frames allocate zero objects. */
    private static final class OrbitArt {
        float cx = -1f, cy = -1f, r = -1f;
        float coreR, outerR, innerR;
        android.graphics.Shader haloShader, coreShader, outerSweep, innerSweep;
        final RectF outerRect = new RectF();
        final RectF innerRect = new RectF();

        void ensure(float cx, float cy, float r) {
            if (this.cx == cx && this.cy == cy && this.r == r) return;
            this.cx = cx; this.cy = cy; this.r = r;
            this.coreR = r * 0.90f;
            this.outerR = r * 1.38f;
            this.innerR = r * 1.12f;
            haloShader = new android.graphics.RadialGradient(cx, cy, r * 1.92f,
                    new int[]{0x2a38bdf8, 0x168b5cf6, 0x0038bdf8}, new float[]{0f, 0.50f, 1f},
                    android.graphics.Shader.TileMode.CLAMP);
            coreShader = new android.graphics.LinearGradient(cx - coreR * 0.5f, cy - coreR, cx + coreR * 0.5f, cy + coreR,
                    new int[]{0x521e293b, 0x380f172a, 0x44162038}, new float[]{0f, 0.55f, 1f},
                    android.graphics.Shader.TileMode.CLAMP);
            outerSweep = new android.graphics.SweepGradient(cx, cy,
                    new int[]{0x0038bdf8, 0x0038bdf8, 0x8838bdf8, 0xffa78bfa, 0xfff8fafc},
                    new float[]{0f, 0.24f, 0.56f, 0.84f, 1f});
            innerSweep = new android.graphics.SweepGradient(cx, cy,
                    new int[]{0x007dd3fc, 0x007dd3fc, 0x887dd3fc, 0xecfde68a},
                    new float[]{0f, 0.48f, 0.78f, 1f});
            outerRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR);
            innerRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR);
        }
    }

    private static final OrbitArt SHARED_ORBIT_ART = new OrbitArt();

    static void drawOrbitLoader(Canvas cv, Paint pn, float cx, float cy, float r, float t) {
        drawOrbitLoader(cv, pn, SHARED_ORBIT_ART, cx, cy, r, t);
    }

    static void drawOrbitLoader(Canvas cv, Paint pn, OrbitArt art, float cx, float cy, float r, float t) {
        art.ensure(cx, cy, r);
        // Subtle ambient cyan-violet prism aura
        pn.setStyle(Paint.Style.FILL);
        pn.setShader(art.haloShader);
        cv.drawCircle(cx, cy, r * 1.92f, pn);
        pn.setShader(null);

        // Crystal-clear dark orb core with crisp outer catchlight rim (no milky white fill)
        float pulse = 1f + 0.022f * (float) Math.sin(t * 3.0f);
        float coreR = art.coreR * pulse;
        pn.setShader(art.coreShader);
        cv.drawCircle(cx, cy, coreR, pn);
        pn.setShader(null);
        pn.setStyle(Paint.Style.STROKE);
        pn.setStrokeWidth(Math.max(1.25f, r * 0.036f));
        pn.setColor(0x64e2e8f0);
        cv.drawCircle(cx, cy, coreR, pn);

        // Outer rotating prism comet arc (ice-cyan -> orchid-violet -> white)
        cv.save();
        cv.rotate((t * 190f) % 360f, cx, cy);
        pn.setStrokeCap(Paint.Cap.ROUND);
        pn.setStrokeWidth(Math.max(2.6f, r * 0.108f));
        pn.setShader(art.outerSweep);
        cv.drawArc(art.outerRect, 95f, 260f, false, pn);
        pn.setShader(null);
        pn.setStyle(Paint.Style.FILL);
        pn.setColor(0x4838bdf8);
        cv.drawCircle(cx + art.outerR, cy, Math.max(3.6f, r * 0.115f), pn);
        pn.setColor(0xf8f8fafc);
        cv.drawCircle(cx + art.outerR, cy, Math.max(2.1f, r * 0.062f), pn);
        cv.restore();

        // Inner counter-rotating sky-cyan -> champagne-gold hairline arc
        cv.save();
        cv.rotate((-t * 240f) % 360f, cx, cy);
        pn.setStyle(Paint.Style.STROKE);
        pn.setStrokeCap(Paint.Cap.ROUND);
        pn.setStrokeWidth(Math.max(1.8f, r * 0.058f));
        pn.setShader(art.innerSweep);
        cv.drawArc(art.innerRect, 195f, 155f, false, pn);
        cv.restore();
        pn.setShader(null);
    }

    /** Crisp 3D crystal mirror orb spinner shown while a catalog is fetched + floating translucent label beneath. */
    private static final class LoadingRing extends View {
        private final Paint pn = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final OrbitArt art = new OrbitArt();
        private final Typeface tf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final RectF rc1 = new RectF();
        private final RectF rc2 = new RectF();
        private final android.graphics.Path path = new android.graphics.Path();
        private float lastCx = -1f, lastCy = -1f, lastR = -1f;
        private final long t0 = android.os.SystemClock.uptimeMillis();

        LoadingRing(Context c) {
            super(c);
        }

        private final int kind = ClaudeIptv.tab;      // 0 Live, 1 Movies, 2 Series, 3 Radio, 4 Favourites

        private void ensureGlyph(float cx, float cy, float r) {
            if (lastCx == cx && lastCy == cy && lastR == r) return;
            lastCx = cx; lastCy = cy; lastR = r;
            float g = r * 0.44f;
            path.reset();
            if (kind == 1) {
                rc1.set(cx - g, cy - g * 0.1f, cx + g, cy + g * 0.9f);
                rc2.set(cx - g, cy - g * 0.75f, cx + g, cy - g * 0.2f);
            } else if (kind == 2) {
                rc1.set(cx - g * 0.8f, cy - g * 0.95f, cx + g * 1.0f, cy + g * 0.35f);
                rc2.set(cx - g * 1.0f, cy - g * 0.6f, cx + g * 0.8f, cy + g * 0.7f);
                path.moveTo(cx - g * 0.25f, cy - g * 0.25f);
                path.lineTo(cx + g * 0.35f, cy + g * 0.05f);
                path.lineTo(cx - g * 0.25f, cy + g * 0.35f);
                path.close();
            } else if (kind == 3) {
                rc1.set(cx - g * 0.6f, cy + g * 0.2f - g * 0.6f, cx + g * 0.6f, cy + g * 0.2f + g * 0.6f);
                rc2.set(cx - g * 1.2f, cy + g * 0.2f - g * 1.2f, cx + g * 1.2f, cy + g * 0.2f + g * 1.2f);
            } else if (kind == 4) {
                path.moveTo(cx, cy + g * 0.85f);
                path.cubicTo(cx - g * 1.5f, cy - g * 0.1f, cx - g * 0.6f, cy - g * 1.0f, cx, cy - g * 0.3f);
                path.cubicTo(cx + g * 0.6f, cy - g * 1.0f, cx + g * 1.5f, cy - g * 0.1f, cx, cy + g * 0.85f);
            } else {
                rc1.set(cx - g, cy - g * 0.55f, cx + g, cy + g * 0.8f);
                path.moveTo(cx - g * 0.25f, cy - g * 0.2f);
                path.lineTo(cx + g * 0.4f, cy + g * 0.12f);
                path.lineTo(cx - g * 0.25f, cy + g * 0.45f);
                path.close();
            }
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = Math.min(w, h) * 0.145f, cx = w / 2f, cy = h / 2f - r * 0.35f;
            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;
            drawOrbitLoader(cv, pn, art, cx, cy, r, t);
            ensureGlyph(cx, cy, r);
            float g = r * 0.44f;
            pn.setShader(null);
            pn.setStyle(Paint.Style.STROKE);
            pn.setStrokeCap(Paint.Cap.ROUND);
            pn.setStrokeJoin(Paint.Join.ROUND);
            pn.setStrokeWidth(Math.max(2f, r * 0.08f));
            pn.setColor(0xeef8fafc);
            if (kind == 1) {                       // clapperboard
                cv.drawRoundRect(rc1, g * 0.15f, g * 0.15f, pn);
                cv.drawRoundRect(rc2, g * 0.12f, g * 0.12f, pn);
                for (int i = 0; i < 3; i++) cv.drawLine(cx - g * 0.6f + i * g * 0.6f, cy - g * 0.2f, cx - g * 0.35f + i * g * 0.6f, cy - g * 0.75f, pn);
            } else if (kind == 2) {                // stacked screens with play
                cv.drawRoundRect(rc1, g * 0.15f, g * 0.15f, pn);
                cv.drawRoundRect(rc2, g * 0.15f, g * 0.15f, pn);
                pn.setStyle(Paint.Style.FILL);
                cv.drawPath(path, pn);
            } else if (kind == 3) {                // radio waves
                cv.drawCircle(cx, cy + g * 0.2f, g * 0.2f, pn);
                cv.drawArc(rc1, 215, 110, false, pn);
                cv.drawArc(rc2, 215, 110, false, pn);
            } else if (kind == 4) {                // heart
                cv.drawPath(path, pn);
            } else {                               // live TV: screen, antenna and play
                cv.drawRoundRect(rc1, g * 0.2f, g * 0.2f, pn);
                cv.drawLine(cx, cy - g * 0.55f, cx - g * 0.5f, cy - g * 1.05f, pn);
                cv.drawLine(cx, cy - g * 0.55f, cx + g * 0.5f, cy - g * 1.05f, pn);
                pn.setStyle(Paint.Style.FILL);
                cv.drawPath(path, pn);
            }
            // Clean floating glowing text directly beneath the crystal orb spinner (zero surrounding box)
            String word = kind == 1 ? "Loading movies" : kind == 2 ? "Loading series" : kind == 3 ? "Loading radio" : kind == 4 ? "Loading favourites" : "Loading channels";
            pn.setShader(null);
            pn.setStyle(Paint.Style.FILL);
            pn.setTypeface(tf);
            pn.setTextSize(r * 0.36f);
            pn.setColor(0xf0f8fafc);
            pn.setTextAlign(Paint.Align.CENTER);
            pn.setShadowLayer(r * 0.14f, 0f, r * 0.04f, 0xdd000000);
            cv.drawText(word, cx, cy + r * 2.28f, pn);
            pn.clearShadowLayer();
            pn.setTextAlign(Paint.Align.LEFT);
            if (getVisibility() == View.VISIBLE && isAttachedToWindow() && ClaudeLife.visible) postInvalidateOnAnimation();
        }
    }

    private static void showLoading(Activity a) {

        ClaudeIptv.perf("showLoading");



        if (gridScroll == null) return;



        LinearLayout box = new LinearLayout(a);



        box.setOrientation(LinearLayout.VERTICAL);



        box.setGravity(Gravity.CENTER);



        box.addView(new LoadingRing(a), new LinearLayout.LayoutParams(s(a, 420), s(a, 420)));      // the word is drawn above the icon by the ring itself



        gridScroll.setOverlay(box);



    }







    private static void iptvStatus(String t) {



        if (t != null && t.startsWith("Loading") && cur == 5 && layer != null && gridScroll != null && ClaudeIptv.items.isEmpty()) showLoading((Activity) layer.getContext());



        if (statV != null) statV.setText(t);



        if (gridMsg != null && cur == 5) gridMsg.setText(t);



    }







    private static int chipPalIdx = 0;
    private static final int[][] CHIP_PALS = {
        {0xb00284c7, 0xb02563eb},
        {0xb07c3aed, 0xb0a855f7},
        {0xb0059669, 0xb00d9488},
        {0xb0db2777, 0xb0e11d48},
        {0xb0c026d3, 0xb0ec4899},
        {0xb00891b2, 0xb006b6d4}
    };

    private static TextView pillText(Activity a, String t, int color, boolean on) {



        TextView v = text(a, t, 15, Color.WHITE, true);



        v.setGravity(Gravity.CENTER);



        v.setSingleLine(true);



        int idx = chipPalIdx++;
        int c1 = on ? (0xec000000 | (color & 0x00ffffff)) : CHIP_PALS[idx % CHIP_PALS.length][0];
        int c2 = on ? (0xec000000 | (ClaudeDomeDrawable.lighter(color, 1.25f) & 0x00ffffff)) : CHIP_PALS[idx % CHIP_PALS.length][1];
        v.setBackground(new ClaudeDomeDrawable(c1, c2, on, -1f).withAurora(idx * 0.7f));
        v.setShadowLayer(4f, 0f, 1.5f, 0xdd000000);
        v.setMinimumHeight(s(a, 54));



        v.setPadding(s(a, 34), s(a, 14), s(a, 34), s(a, 14));



        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);



        lp.leftMargin = s(a, 10);



        lp.rightMargin = s(a, 10);



        lp.gravity = Gravity.CENTER_VERTICAL;



        v.setLayoutParams(lp);



        return v;



    }







    /** A round glass button with an icon and a small label under it. */



    private static android.graphics.Bitmap assetBmp(Activity a, String n) {



        try {



            java.io.InputStream in = a.getAssets().open(n);



            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(in);



            in.close();



            return b;



        } catch (Throwable e) {



            return null;



        }



    }







    private static View roundTab(Activity a, int icon, int color, String label, boolean on, View.OnClickListener l) {



        return roundTab(a, icon, color, label, on, l, null);



    }







    private static View roundTab(Activity a, int icon, int color, String label, boolean on, View.OnClickListener l, ClaudeOrb ready) {



        return roundTab(a, icon, color, label, on, l, ready, false);



    }







    private static View roundTab(Activity a, int icon, int color, String label, boolean on, View.OnClickListener l, ClaudeOrb ready, boolean compact) {



        LinearLayout t = new LinearLayout(a);



        t.setOrientation(LinearLayout.VERTICAL);



        t.setGravity(Gravity.CENTER_HORIZONTAL);



        t.setClipChildren(false);



        View o;



        if (ready != null) {



            o = ready;



            o.setAlpha(on ? 1f : 0.7f);



            if (on) {



                ((ClaudeOrb) ready).ring(0xffffffff, 0xffffe45a);



                o.setScaleX(1.12f);



                o.setScaleY(1.12f);



            }



        } else {



            o = new ClaudeGlass.Orb(a, icon, color);



            if (on) {



                o.setScaleX(1.1f);



                o.setScaleY(1.1f);



            }



        }



        o.setOnClickListener(l);



        boolean vodTabOrb = compact && ("Movies".equals(label) || "Series".equals(label));
        int orbDim = vodTabOrb ? s(a, 108) : (compact ? s(a, 76) : s(a, 200));
        int orbH = vodTabOrb ? s(a, 108) : (compact ? s(a, 76) : s(a, 216));
        t.addView(o, new LinearLayout.LayoutParams(orbDim, orbH));



        TextView lb = text(a, label, 12, Color.WHITE, true);



        lb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, vodTabOrb ? s(a, 30) : (compact ? s(a, 27) : s(a, 34)));

        lb.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));



        lb.setSingleLine(true);



        lb.setGravity(Gravity.CENTER);



        // The toolbar supplies the glass surface; captions deliberately have no separate pill.



        lb.setBackground(compact ? new android.graphics.drawable.ColorDrawable(0x00000000) : new ClaudeGlass.Pill(color, on));



        lb.setAlpha(compact && !on ? 0.66f : 1f);



        lb.setShadowLayer(6f, 0f, 1f, 0xcc000000);



        lb.setPadding(s(a, compact ? 2 : 14), s(a, 2), s(a, compact ? 2 : 14), s(a, 3));



        lb.setOnClickListener(l);



        t.setOnClickListener(l);



        t.addView(lb, new LinearLayout.LayoutParams(compact ? slotW - s(a, 20) : -2, -2));



        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(compact ? slotW : -2, -2);



        lp.leftMargin = compact ? 0 : s(a, 22);



        lp.rightMargin = compact ? 0 : s(a, 22);



        t.setLayoutParams(lp);



        return t;



    }







    private static final int[] TAB_COL = {0xffff4d6d, 0xffffa726, 0xffb05cff, 0xff3ddc84, 0xffff4081};







    private static void updateIptvTabHighlights(final LinearLayout top) {



        if (top == null) return;



        int activeTab = ClaudeIptv.tab;



        for (int t = 0; t < ClaudeIptv.TABS.length; t++) {



            int childIdx = 2 + t;



            if (childIdx < top.getChildCount()) {



                View tabView = top.getChildAt(childIdx);



                if (tabView instanceof ViewGroup) {



                    ViewGroup vg = (ViewGroup) tabView;



                    boolean on = (t == activeTab);



                    if (vg.getChildCount() >= 2) {



                        View o = vg.getChildAt(0);



                        if (o != null) {



                            o.setScaleX(on ? 1.1f : 1.0f);



                            o.setScaleY(on ? 1.1f : 1.0f);



                        }



                        View lb = vg.getChildAt(1);



                        if (lb instanceof TextView) {



                            // Keep state visible through icon scale/opacity rather than five heavy pills.



                            lb.setBackground(new android.graphics.drawable.ColorDrawable(0x00000000));



                            lb.setAlpha(on ? 1f : 0.66f);



                        }



                    }



                }



            }



        }



    }







    /** The three round tabs at the top of IPTV: TV (Live), Movies, Web Series. Same switch as the menu's section list. */
    // ---- IPTV top ribbon: [Settings] [TV] [Movies] [Series] [Search bar]; icons only, each a glossy colour pill ----------
    private static final int[] RIB_COL = {0xff00d4ff, 0xffff3d71, 0xffffa726, 0xffb26bff, 0xff3ddc84};
    private static boolean tabsFocused;
    private static int tabsAt;          // 0 Live, 1 Movies, 2 Series, 3 Radio, 4 Fav, 5 Menu, 6 Search
    private static android.widget.EditText tabEdit;

    private static LinearLayout tabsRow() {
        try { return topScrollRef == null ? null : (LinearLayout) topScrollRef.getChildAt(0); } catch (Throwable t) { return null; }
    }

    private static int tabsKeepAt = 0;
    private static long tabsKeepTill = 0;

    static void tabsFocus(Activity a, boolean on) {
        android.util.Log.d("STVTAB", "tabsFocus " + on + " browse=" + iptvBrowse);
        tabsFocused = on;
        if (on) {
            orbShow(true);
            orbFront();
            int curTabAt = (ClaudeIptv.tab >= 0 && ClaudeIptv.tab <= 4) ? ClaudeIptv.tab : 0;
            tabsAt = android.os.SystemClock.uptimeMillis() < tabsKeepTill ? tabsKeepAt : curTabAt;
        } else {
            for (int o = 0; o < orbTabs.length; o++) if (orbTabs[o] != null && orbTabs[o].hasFocus()) orbTabs[o].clearFocus();
            if (orbSearch != null && orbSearch.hasFocus()) orbSearch.clearFocus();
        }
        tabsPaint();
    }

    private static void tabsMove(Activity a, int d) {
        final int[] vis = {5, 0, 1, 2, 3, 4, 6};          // left-to-right: Menu, Live, Movies, Series, Radio, Fav, Search
        int vp = 1;
        for (int i = 0; i < vis.length; i++) if (vis[i] == tabsAt) vp = i;
        tabsAt = vis[Math.max(0, Math.min(vis.length - 1, vp + d))];
        tabsPaint();
    }

    private static void tabsOpen(final Activity a) {
        int at = tabsAt;
        if (at == 6) { searchFocus(a); return; }
        if (at == 5) { ClaudeHome.openMenuHere(a); return; }
        IH.removeCallbacksAndMessages("tabsdef");
        IH.removeCallbacksAndMessages("tabsre");
        int tt = Math.max(0, Math.min(4, at));
        if (tt == ClaudeIptv.tab && !ClaudeIptv.inSeries && gridScroll != null && gridScroll.count() > 0) {
            tabsFocus(a, false);
            gridScroll.setCursor(0);
            return;
        }
        tabsKeepAt = at;
        tabsKeepTill = android.os.SystemClock.uptimeMillis() + 1200;
        openIptvTab(a, tt);
        tabsFocus(a, true);
    }

    private static void openIptvTab(Activity a, int tt) {
        tabsFocused = false;
        iptvBrowse = true;
        showOverlay(true);
        applyBrowse();
        // Radio pill switches to Radio mode (cur=1) with its own player & compact wheel
        if (tt == ClaudeIptv.RADIO) {
            set(a, 1);
            return;
        }
        ClaudeIptv.tab = tt;
        try { ClaudeIptv.save(a.getApplicationContext()); } catch (Throwable ignore) {}
        tabsPaint();
        iptvOpenTab(a, tt);
    }

    private static final int[][] RIB_PILL_COLS = {
        {0xd80284c7, 0xd838bdf8}, // Settings: Sapphire Cyan
        {0xd8e11d48, 0xd8f43f5e}, // Live TV: Rose Coral
        {0xd8c026d3, 0xd8ec4899}, // Movies: Orchid Magenta
        {0xd87c3aed, 0xd8a855f7}, // Web Series: Royal Amethyst
        {0xd8059669, 0xd814b8a6}  // Search: Emerald Teal
    };

    /** Vibrant 3D frosted jewel glass styling with 100% pill corners across Settings, Live TV, Movies, Series, and Search */
    private static void tabFrame(View cap, int i, boolean focus) {
        boolean on = i >= 1 && i <= 3 && i - 1 == ClaudeIptv.tab;
        int idx = Math.max(0, Math.min(RIB_PILL_COLS.length - 1, i));
        int base1 = RIB_PILL_COLS[idx][0], base2 = RIB_PILL_COLS[idx][1];
        int c1, c2;
        if (on || i == 4) {
            c1 = 0xe8000000 | (base1 & 0x00ffffff);
            c2 = 0xe8000000 | (base2 & 0x00ffffff);
        } else {
            c1 = 0xae000000 | (ClaudeGloss.mix(base1, 0xff16213e, 0.28f) & 0x00ffffff);
            c2 = 0xa2000000 | (ClaudeGloss.mix(base2, 0xff0f172a, 0.36f) & 0x00ffffff);
        }
        if (cap != null) {          // A13: transparent ribbon, no box / corners: the active tab is shown by its label colour only
            cap.setBackground(null);
            if (cap instanceof LinearLayout) for (int k = 0; k < ((LinearLayout) cap).getChildCount(); k++) {
                View ch = ((LinearLayout) cap).getChildAt(k);
                if (ch instanceof TextView) ((TextView) ch).setTextColor(on ? 0xff7ee8ff : 0xffffffff);
            }
            return;
        }
        android.graphics.drawable.Drawable curBg = cap.getBackground();
        if (curBg instanceof ClaudeDomeDrawable) {
            ClaudeDomeDrawable d = (ClaudeDomeDrawable) curBg;
            d.setColors(c1, c2);
            d.setChecked(on);
            d.setFocused(focus);
        } else {
            ClaudeDomeDrawable d = new ClaudeDomeDrawable(c1, c2, on, -1f).withAurora(idx * 1.15f);
            d.setFocused(focus);
            cap.setBackground(d);
        }
    }
    private static int mixC(int c, int to, float t) {
        int r = (int) (((c >> 16) & 255) * (1 - t) + ((to >> 16) & 255) * t), g = (int) (((c >> 8) & 255) * (1 - t) + ((to >> 8) & 255) * t), b = (int) ((c & 255) * (1 - t) + (to & 255) * t);
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    private static android.graphics.drawable.Drawable glossCircle(int col, boolean on) {
        android.graphics.drawable.GradientDrawable body = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {col, mixC(col, 0xff000000, 0.55f)});
        body.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        body.setStroke(on ? 6 : 4, on ? 0xffffe08a : 0xccffc83d);
        if (!on) body.setAlpha(225);
        return body;
    }

    /** Clean rimmed pill without white haze wash */
    private static android.graphics.drawable.Drawable glossBar(int col, boolean on) {
        android.graphics.drawable.GradientDrawable body = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {mixC(col, 0xff000000, 0.30f), mixC(col, 0xff000000, 0.65f)});
        body.setCornerRadius(1000f);
        body.setStroke(on ? 6 : 4, on ? 0xffffe08a : 0xccffc83d);
        return body;
    }

    // ---- A16: bottom orb navigation, the YouTube section's look: [Movies] [Live] [Series] [Radio] [Fav] + Search ----------
    private static LinearLayout orbBar;
        private static final LinearLayout[] orbTabs = new LinearLayout[6];



    private static final TextView[] orbLabels = new TextView[6];   // owner 2026-12-09: 6th orb = Menu
    private static LinearLayout orbSearch;
    private static View orbScrim;
    private static FrameLayout orbRoot;
    private static boolean orbSearchOpen, orbKbSeen;
    private static android.animation.ValueAnimator orbAnim;
    private static android.view.ViewTreeObserver.OnGlobalLayoutListener orbKbListener;
    private static int orbPrevSoft = -1;

    static void orbReset() {
        try { if (orbAnim != null) orbAnim.cancel(); } catch (Throwable ignore) {}
        try {
            if (orbRoot != null && orbKbListener != null) orbRoot.getViewTreeObserver().removeOnGlobalLayoutListener(orbKbListener);
        } catch (Throwable ignore) {}
        orbAnim = null;
        orbKbListener = null;
        orbBar = null;
        orbSearch = null;
        orbScrim = null;
        orbRoot = null;
        orbSearchOpen = false;
        orbKbSeen = false;
        orbPrevSoft = -1;
        for (int i = 0; i < orbTabs.length; i++) { orbTabs[i] = null; orbLabels[i] = null; }
    }

    /** 8D/3D curved crystal glass orb/pill (tight top meniscus + bottom caustic + SINGLE continuous outer rim). */
    private static android.graphics.drawable.Drawable orbGlass(float den, boolean sel, boolean foc, boolean pill) {
        int top, mid, bot, stroke;
        float sw;
        if (foc) { top = 0xE0FFB300; mid = 0xD0FF8C00; bot = 0xC0FF6D00; stroke = 0xFFFFFFFF; sw = 3.0f; }
        else if (sel) { top = 0x3cef4444; mid = 0x24b91c1c; bot = 0x18991b1b; stroke = 0xd8ffffff; sw = 2.0f; }
        else { top = 0x30ffffff; mid = 0x0effffff; bot = 0x1cffffff; stroke = 0xe6ffffff; sw = 2.2f; }   // owner 2026-12-09: more glass polish, like the pill bar
        android.graphics.drawable.GradientDrawable base = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, mid, bot});
        android.graphics.drawable.GradientDrawable meniscus = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xecffffff, 0x48ffffff, 0x00ffffff});
        android.graphics.drawable.GradientDrawable caustic = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00ffffff, 0x82ffffff});
        if (pill) {
            base.setCornerRadius(1000f * den);
            meniscus.setCornerRadius(1000f * den);
            caustic.setCornerRadius(1000f * den);
        } else {
            base.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            base.setCornerRadius(16f * den);
            meniscus.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            meniscus.setCornerRadius(16f * den);
            caustic.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            caustic.setCornerRadius(16f * den);
        }
        base.setStroke(Math.max(1, Math.round(sw * den)), stroke);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {base, meniscus, caustic});
        int mx = Math.round((pill ? 16f : 12f) * den);
        int mt = Math.max(2, Math.round(2f * den));
        ld.setLayerInset(1, mx, mt, mx, Math.round(54f * den));
        ld.setLayerInset(2, mx + Math.round(4f * den), Math.round(56f * den), mx + Math.round(4f * den), mt);
        return ld;
    }

    private static android.widget.ImageView orbIcon(Activity a, int type, int dp) {
        return orbIcon(a, type, dp, 0xffffffff);
    }

    private static android.widget.ImageView orbIcon(Activity a, int type, int dp, int glyphCol) {
        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setImageDrawable(new ClaudeIcon(type, 0x00000000, glyphCol));
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        return iv;
    }

    private static void orbBuild(final Activity a, FrameLayout root) {
        orbReset();
        final float den = a.getResources().getDisplayMetrics().density;
        orbRoot = root;

        orbScrim = new View(a);              // tap outside the open search pill: folds it back
        orbScrim.setClickable(true);
        orbScrim.setVisibility(View.GONE);
        orbScrim.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { searchCollapse(a); } });
        root.addView(orbScrim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setBackgroundColor(Color.TRANSPARENT);
        col.setClipChildren(false);
        col.setClipToPadding(false);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setClipChildren(false);
        row.setClipToPadding(false);

                final int[] icons = {ClaudeIcon.CHANNELS, ClaudeIcon.VIDEO, ClaudeIcon.SERIES, ClaudeIcon.RADIO, ClaudeIcon.HEART, ClaudeIcon.GEAR};

        final String[] labels = {"Live", "Movies", "Series", "Radio", "Fav", "Menu"};
        float wDp = a.getResources().getDisplayMetrics().widthPixels / den;
        final int orbSz = Math.round((wDp < 840f ? 64 : 72) * den);
        final int orbGap = Math.round((wDp < 840f ? 10 : 14) * den);
        for (int i = 0; i < 6; i++) {
            final int idx = i;
            LinearLayout orb = new LinearLayout(a);
            orb.setOrientation(LinearLayout.VERTICAL);
            orb.setGravity(Gravity.CENTER);
            orb.setClickable(true);
            orb.setFocusable(false);
            orb.setBackground(orbGlass(den, false, false, false));
            orb.setPadding(0, 0, 0, 0);
            orb.setElevation(8 * den);
            android.widget.ImageView icon = orbIcon(a, icons[i], 24, i == ClaudeIptv.FAV ? 0xffff2448 : 0xffffffff);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Math.round(24 * den), Math.round(24 * den));
            ilp.gravity = Gravity.CENTER_HORIZONTAL;
            ilp.bottomMargin = Math.round(4 * den);
            orb.addView(icon, ilp);
            TextView tv = new TextView(a);
            tv.setText(labels[i]);
            tv.setTextColor(Color.WHITE);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 13f * den);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setShadowLayer(4f * den, 0f, 1f * den, 0xcc000000);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
            tlp.gravity = Gravity.CENTER_HORIZONTAL;
            orb.addView(tv, tlp);
            orb.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    float d = v.getResources().getDisplayMetrics().density;
                    v.setBackground(orbGlass(d, idx == ClaudeIptv.tab, hasFocus, false));
                    v.setPadding(0, 0, 0, 0);
                    v.animate().scaleX(hasFocus ? 1.09f : 1f).scaleY(hasFocus ? 1.09f : 1f).setDuration(120).start();
                }
            });
            orb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(final View v) {
                    if (orbSearchOpen) searchCollapse(a);
                    v.animate().cancel();
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(70).withEndAction(new Runnable() {
                        @Override public void run() { v.animate().scaleX(1f).scaleY(1f).setDuration(110).start(); }
                    }).start();
                    if (idx == 5) { ClaudeHome.openMenuHere(a); return; }        // owner 2026-12-09: the Menu orb opens the app menu in one touch
                    ClaudeIptv.filterCountry = "";
                    ClaudeIptv.filterLang = "";
                    ClaudeIptv.filterGenre = "";
                    ClaudeIptv.catId = "";
                    openIptvTab(a, idx);                                         // Live / Movies / Series / Radio / Fav
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(orbSz, orbSz);
            if (i > 0) plp.leftMargin = orbGap;
            row.addView(orb, plp);
            orbTabs[i] = orb;
            orbLabels[i] = tv;
        }
        // Left-to-right: Movies | LIVE | Series | Radio | Fav | Search
        try {
            View[] kids = new View[6];
            for (int ki = 0; ki < 6; ki++) kids[ki] = row.getChildAt(ki);
            row.removeAllViews();
            int[] vis = {5, 0, 1, 2, 3, 4};   // owner 2026-12-09: Menu, Live, Movies, Series, Radio, Fav
            for (int vi = 0; vi < 6; vi++) {
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(orbSz, orbSz);
                if (vi > 0) vp.leftMargin = orbGap;
                row.addView(kids[vis[vi]], vp);
            }
        } catch (Throwable ignoreOrder) {}
        HorizontalScrollView rowScroll = new HorizontalScrollView(a);
        rowScroll.setHorizontalScrollBarEnabled(false);
        rowScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rowScroll.setClipChildren(false);
        rowScroll.setClipToPadding(false);
        rowScroll.addView(row, new FrameLayout.LayoutParams(-2, -2));
        col.addView(rowScroll, new LinearLayout.LayoutParams(-2, -2));

        // the Search orb under the orbs: a round magnifier that grows into a pill
        final int sH = orbSz;          // the Search orb is the 5th orb of the SAME row
        LinearLayout pill = new LinearLayout(a);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setClickable(true);
        pill.setFocusable(false);
        pill.setContentDescription("Search");
        pill.setElevation(8 * den);
        pill.setBackground(orbGlass(den, false, false, true));
        pill.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus && !orbSearchOpen && cur == 5 && iptvBrowse) {
                    tabsFocused = true;
                    tabsAt = 6;
                }
                tabsPaint();
            }
        });
        android.widget.ImageView mag = orbIcon(a, ClaudeIcon.SEARCH, 26);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(Math.round(26 * den), Math.round(26 * den));
        mlp.leftMargin = (sH - Math.round(22 * den)) / 2;           // centred in the round orb, stays put while the pill grows
        pill.addView(mag, mlp);
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setBackground(null);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0x99e2e8f0);
        et.setHint("Search channels, movies, series...");
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 16f * den);
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setFocusable(true);
        et.setFocusableInTouchMode(true);
        et.setPadding(0, 0, 0, 0);
        et.setVisibility(View.GONE);
        et.setAlpha(0f);
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) { if (ev != null && ev.getAction() != KeyEvent.ACTION_UP) return true; searchGo(a); return true; }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -2, 1f);
        elp.leftMargin = Math.round(10 * den);
        elp.rightMargin = Math.round(20 * den);
        pill.addView(et, elp);
        pill.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { searchExpand(a); } });
        tabEdit = et;
        orbSearch = pill;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(sH, sH);
        slp.leftMargin = orbGap;
        row.addView(pill, slp);

        int barPad = Math.round(12 * den);
        col.setPadding(barPad, barPad, barPad, barPad);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        blp.topMargin = Math.round(2 * den);
        orbBar = col;
        col.setVisibility(iptvBrowse ? View.VISIBLE : View.GONE);
        root.addView(col, blp);
        tabsPaint();
        if (iptvBrowse && !ClaudeSet.showing() && !orbSearchOpen) tabsFocus(a, true);
    }

    private static void orbFront() {
        if (orbScrim != null) orbScrim.bringToFront();
        if (orbBar != null) orbBar.bringToFront();
    }

    /** Orbs follow the grid: visible with the IPTV grid, gone while a channel plays full screen. */
    private static void orbShow(boolean on) {
        if (orbBar == null) return;
        if (!on && orbSearchOpen) {
            try { searchCollapse((Activity) orbBar.getContext()); } catch (Throwable ignore) {}
        }
        orbBar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) tabsPaint();
    }

    private static void orbKbFit() {
        try {
            if (orbRoot == null || orbBar == null || !orbSearchOpen) return;
            android.graphics.Rect r = new android.graphics.Rect();
            orbRoot.getWindowVisibleDisplayFrame(r);
            int[] loc = new int[2];
            orbRoot.getLocationOnScreen(loc);
            int screenH = orbRoot.getResources().getDisplayMetrics().heightPixels;
            boolean kb = screenH - r.bottom > screenH / 6;
            int ov = Math.max(0, loc[1] + orbRoot.getHeight() - r.bottom);      // 0 when adjustResize already shrank the root
            if (ov < screenH / 6) ov = 0;
            try {          // Android 15 edge-to-edge: the visible frame no longer shrinks for the keyboard, ask the window insets
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    android.view.WindowInsets wi = orbRoot.getRootWindowInsets();
                    int imeB = wi == null ? 0 : wi.getInsets(android.view.WindowInsets.Type.ime()).bottom;
                    if (imeB > screenH / 10) {
                        kb = true;
                        ov = Math.max(0, loc[1] + orbRoot.getHeight() - (screenH - imeB));
                    }
                }
            } catch (Throwable ignoreIme) {}
            if (orbBar.getTranslationY() != 0f) orbBar.setTranslationY(0f);
            if (kb) orbKbSeen = true;
            else if (orbKbSeen && tabEdit != null && tabEdit.getText().length() == 0) searchCollapse((Activity) orbBar.getContext());      // keyboard dismissed with nothing typed
        } catch (Throwable ignore) {}
    }

    private static void orbWidth(final int to, final Runnable end) {
        if (orbSearch == null) return;
        try { if (orbAnim != null) orbAnim.cancel(); } catch (Throwable ignore) {}
        final ViewGroup.LayoutParams lp = orbSearch.getLayoutParams();
        orbAnim = android.animation.ValueAnimator.ofInt(lp.width, to);
        orbAnim.setDuration(250);
        orbAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        orbAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator va) {
                if (orbSearch == null) return;
                lp.width = (Integer) va.getAnimatedValue();
                orbSearch.setLayoutParams(lp);
            }
        });
        orbAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) { if (end != null) end.run(); }
        });
        orbAnim.start();
    }

    private static void searchExpand(final Activity a) {
        if (orbSearch == null || tabEdit == null || orbSearchOpen) return;
        orbSearchOpen = true;
        orbKbSeen = false;
        tabsFocused = false;
        if (orbScrim != null) { orbScrim.setVisibility(View.VISIBLE); orbFront(); }
        try {
            orbPrevSoft = a.getWindow().getAttributes().softInputMode;
            a.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } catch (Throwable ignore) {}
        try {
            if (orbKbListener == null && orbRoot != null) {
                orbKbListener = new android.view.ViewTreeObserver.OnGlobalLayoutListener() { @Override public void onGlobalLayout() { orbKbFit(); } };
                orbRoot.getViewTreeObserver().addOnGlobalLayoutListener(orbKbListener);
            }
        } catch (Throwable ignore) {}
        float den = a.getResources().getDisplayMetrics().density;
        int rw = orbRoot != null && orbRoot.getWidth() > 0 ? orbRoot.getWidth() : a.getResources().getDisplayMetrics().widthPixels;
        int fixedW = Math.round((6 * 64 + 7 * 14 + 48) * den);      // 6 orbs + Search orb + gaps
        int target;
        if (rw - fixedW < Math.round(220 * den)) {
            for (int i = 0; i < orbTabs.length; i++) if (orbTabs[i] != null) orbTabs[i].setVisibility(View.GONE);
            target = Math.max(Math.round(200 * den), Math.min(rw - Math.round(48 * den), Math.round(480 * den)));
        } else {
            target = Math.max(Math.round(220 * den), Math.min(rw - fixedW, Math.round(520 * den)));
        }
        tabEdit.setVisibility(View.VISIBLE);
        tabEdit.animate().alpha(1f).setStartDelay(80).setDuration(170).start();
        tabsPaint();
        orbWidth(target, null);
        for (int dly : new int[] {250, 500, 900, 1500}) tabEdit.postDelayed(new Runnable() { @Override public void run() { orbKbFit(); } }, dly);      // the keyboard may not trigger a layout pass
        tabEdit.requestFocus();
        tabEdit.post(new Runnable() { @Override public void run() {
            try {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null && tabEdit != null) imm.showSoftInput(tabEdit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            } catch (Throwable ignore) {}
        }});
    }

    static void searchCollapse(Activity a) {
        if (!orbSearchOpen || orbSearch == null) return;
        orbSearchOpen = false;
        orbKbSeen = false;
        try {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && tabEdit != null) imm.hideSoftInputFromWindow(tabEdit.getWindowToken(), 0);
        } catch (Throwable ignore) {}
        try { if (orbRoot != null && orbKbListener != null) orbRoot.getViewTreeObserver().removeOnGlobalLayoutListener(orbKbListener); } catch (Throwable ignore) {}
        orbKbListener = null;
        try { if (orbPrevSoft != -1) a.getWindow().setSoftInputMode(orbPrevSoft); } catch (Throwable ignore) {}
        orbPrevSoft = -1;
        if (orbBar != null) orbBar.animate().translationY(0f).setDuration(150).start();
        if (orbScrim != null) orbScrim.setVisibility(View.GONE);
        if (tabEdit != null) {
            tabEdit.clearFocus();
            tabEdit.animate().cancel();
            tabEdit.animate().alpha(0f).setStartDelay(0).setDuration(100).start();
        }
        tabsFocused = false;
        for (int i = 0; i < orbTabs.length; i++) if (orbTabs[i] != null) orbTabs[i].setVisibility(View.VISIBLE);
        orbWidth(Math.round(((a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density) < 840f ? 58 : 64)
                * a.getResources().getDisplayMetrics().density), new Runnable() {
            @Override public void run() { if (!orbSearchOpen && tabEdit != null) tabEdit.setVisibility(View.GONE); }
        });
        tabsPaint();
    }

    private static void tabsPaint() {
        if (orbTabs[0] == null) return;
        float den = orbTabs[0].getResources().getDisplayMetrics().density;
        for (int o = 0; o < orbTabs.length; o++) {
            LinearLayout v = orbTabs[o];
            if (v == null) continue;
            int at = o;                    // tabsAt: 0 Live, 1 Movies, 2 Series, 3 Radio, 4 Fav, 5 Search
            boolean sel = o == ClaudeIptv.tab;
            boolean f = tabsFocused && tabsAt == at;
            v.setBackground(orbGlass(den, sel, f, false));
            v.setPadding(0, 0, 0, 0);
            float sc = f ? 1.07f : 1f;
            v.setScaleX(sc);
            v.setScaleY(sc);
            if (o == ClaudeIptv.FAV && v.getChildCount() > 0 && v.getChildAt(0) instanceof android.widget.ImageView) {
                ((android.widget.ImageView) v.getChildAt(0)).setImageDrawable(
                        new ClaudeIcon(ClaudeIcon.HEART, 0x00000000, (sel || f) ? 0xffff1744 : 0xffff2448));
            }
            if (orbLabels[o] != null) orbLabels[o].setTextColor(sel || f ? 0xffffffff : 0xe0ffffff);
        }
        if (orbSearch != null) {
            boolean sf = orbSearchOpen || (tabsFocused && tabsAt == 6);
            orbSearch.setBackground(orbGlass(den, false, sf, true));
            float ssc = (tabsFocused && tabsAt == 6 && !orbSearchOpen) ? 1.07f : 1f;
            orbSearch.setScaleX(ssc);
            orbSearch.setScaleY(ssc);
        }
    }


    private static void tabsStyle() { tabsPaint(); }

    private static int iptvTopH(android.content.Context c) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        return Math.max(Math.round(52f * dm.density), Math.round(Math.min(dm.widthPixels, dm.heightPixels) * 0.084f));
    }

    private static void searchFocus(final Activity a) {
        searchExpand(a);          // A16: the search orb grows into the field
    }

    private static void searchLeave(Activity a) {
        if (tabEdit == null) return;
        try {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(tabEdit.getWindowToken(), 0);
        } catch (Throwable ignore) {}
        tabEdit.clearFocus();
        tabsFocused = true;
        tabsAt = 0;      // back to LIVE
        tabsPaint();
    }

    private static long lastSearchGoAt;

    private static void searchGo(Activity a) {
        if (tabEdit == null) return;
        String q = tabEdit.getText() == null ? "" : tabEdit.getText().toString().trim();
        if (q.length() < 2) { iptvStatus("Type at least 2 letters"); return; }
        lastSearchGoAt = android.os.SystemClock.uptimeMillis();      // the keyboard also sends an Enter key right after its search action: it must not click the grid tile under the cursor
        searchLeave(a);
        searchCollapse(a);
        tabsFocused = false;
        tabsPaint();
        iptvBrowse = true;
        showOverlay(true);
        applyBrowse();
        IH.removeCallbacksAndMessages("tabsdef");
        iptvSearchRun(a, q);
    }

    private static void iptvTabs(final Activity a, final LinearLayout top) {



        if (top.getChildCount() > 2) {



            updateIptvTabHighlights(top);



            return;



        }



        int[] icons = {ClaudeIcon.CHANNELS, ClaudeIcon.VIDEO, ClaudeIcon.SERIES, ClaudeIcon.RADIO, ClaudeIcon.HEART};



        for (int t = 0; t < ClaudeIptv.TABS.length; t++) {



            final int tt = t;



            top.addView(roundTab(a, icons[t], TAB_COL[t], ClaudeIptv.TABS[t], t == ClaudeIptv.tab, new View.OnClickListener() {



                @Override public void onClick(View v) {



                    if (playing && ClaudeIptv.tab == ClaudeIptv.RADIO && tt != ClaudeIptv.RADIO) {



                        stopAudio();



                        refresh();



                    }



                    iptvBrowse = true;



                    showOverlay(true);



                    applyBrowse();



                    ClaudeIptv.tab = tt;



                    ClaudeIptv.save(a.getApplicationContext());



                    updateIptvTabHighlights(top);



                    iptvOpenTab(a, tt);



                }



            }, null, true));



        }



        top.addView(roundTab(a, ClaudeIcon.SEARCH, 0xffffd23f, "Search", false, new View.OnClickListener() {



            @Override public void onClick(View v) { iptvSearch(a); }



        }, null, true));



    }







    static void iptvSearchRun(final Activity a, final String q) {



        iptvStatus("Searching \u201c" + q + "\u201d\u2026");



        ClaudeIptv.search(q, new ClaudeIptv.Cb() {



            @Override public void done(boolean ok, String msg) {
                if (cur != 5) return;



                iptvStatus(msg);



                showLang(a, "");



            }



        });



    }







    private static android.speech.SpeechRecognizer recog;







    /** Speak a name; the result runs the same search as the typed one. */



    private static void iptvVoice(final Activity a) {



        ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {



            @Override public void onResult(final String q) {



                iptvSearchRun(a, q);



            }



            @Override public void onError(String msg) {



                iptvStatus("Did not catch that, tap Voice and try again");



            }



        });



    }







    private static View iptvChipRow(final Activity a) {



        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);



        hs.setHorizontalScrollBarEnabled(false);



        iptvChipsBox = new LinearLayout(a);



        iptvChipsBox.setGravity(Gravity.CENTER_VERTICAL);



        iptvChipsBox.setPadding(s(a, 24), 0, s(a, 24), 0);



        hs.addView(iptvChipsBox);



        iptvChips(a);



        return hs;



    }







    /** Rebuilds the category chips (or the Back chip while a series is open). */



    private static void iptvChips(final Activity a) {



        if (iptvChipsBox == null) return;



        iptvChipsSeq++;       // cancels batches of an earlier call that are still being added
        iptvChipsBox.removeAllViews();



        final int t = ClaudeIptv.tab;



        if (ClaudeIptv.inSeries) {



            TextView back = pillText(a, "◀  Back", modeColor(5), true);



            back.setOnClickListener(new View.OnClickListener() {



                @Override public void onClick(View v) { iptvOpenTab(a, t); }



            });



            iptvChipsBox.addView(back);



            return;



        }



        // Movies / Series have thousands of categories: building every chip in one go froze the UI for ~5 s (looked like a crash).
        // Build the first batch now and the rest in small batches on later frames.
        final List<String[]> catSnap = new ArrayList<String[]>(ClaudeIptv.cats);
        final int chipSeq = ++iptvChipsSeq;
        iptvChipBatch(a, t, catSnap, 0, chipSeq);
    }

    private static volatile int iptvChipsSeq = 0;

    private static void iptvChipBatch(final Activity a, final int t, final List<String[]> cats, final int from, final int seq) {
        if (iptvChipsBox == null || seq != iptvChipsSeq || a == null || a.isFinishing()) return;
        int to = Math.min(cats.size(), from + 24);
        for (int ci = from; ci < to; ci++) {
            final String[] c = cats.get(ci);



            TextView chip = pillText(a, c[1], modeColor(5), c[0].equals(ClaudeIptv.catId));



            chip.setOnClickListener(new View.OnClickListener() {



                @Override public void onClick(View v) {



                    iptvStatus("Loading…");



                    ClaudeIptv.loadItems(t, c[0], new ClaudeIptv.Cb() {



                        @Override public void done(boolean ok, String msg) {
                            if (ClaudeIptv.tab != t || cur != 5) return;



                            iptvStatus(ok ? msg : "Could not load");



                            iptvChips(a);



                            showLang(a, "");



                        }



                    });



                }



            });



            iptvChipsBox.addView(chip);



        }
        if (to < cats.size()) {
            final int next = to;
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() { iptvChipBatch(a, t, cats, next, seq); }
            }, 30);
        }
    }







    private static void iptvOpenTab(final Activity a, final int t) {



        ClaudeIptv.tab = t;



        if (t == ClaudeIptv.FAV) {



            ClaudeIptv.cats = new ArrayList<String[]>();



            List<String[]> favItems = new ArrayList<String[]>();



            for (String f : ClaudeIptv.FAVS) {



                String[] p = f.split("\t", 4);



                if (p.length >= 3 && !ClaudePc.blocked(p[0])) {



                    favItems.add(new String[] {"Favourites", p[0], p[1], p[2], "Fav", "", p.length > 3 ? p[3] : ""});



                }



            }



            filterSeq++; ClaudeIptv.items = favItems;



            ClaudeIptv.catId = "";



            ClaudeIptv.inSeries = false;



            ClaudeIptv.view = "Favourites";



            iptvStatus("Favourites  ·  " + favItems.size() + " items");



            iptvChips(a);



            showLang(a, "");



            return;



        }







        // Preserve the last category the person explicitly picked for each tab.



        // Earlier code always used the blank cache key here and reset the UI to All.



        String rememberedCat = (ClaudeIptv.catId != null && ClaudeIptv.catId.length() > 0) ? ClaudeIptv.catId : ClaudeIptv.rememberedCategory(t);



        List<String[]> cachedItems = ClaudeIptv.TAB_ITEMS_CACHE.get(t + "_" + rememberedCat);



        if ((cachedItems == null || cachedItems.isEmpty()) && rememberedCat.length() > 0) {



            // The category was not cached yet; it will be loaded below instead of showing a wrong All list.



            cachedItems = null;



        } else if (cachedItems == null) {



            cachedItems = ClaudeIptv.TAB_ITEMS_CACHE.get(t + "_");



        }



        List<String[]> cachedCats = ClaudeIptv.TAB_CATS_CACHE.get(t);



        if (t == ClaudeIptv.RADIO) {



            if (cachedItems == null || cachedItems.isEmpty()) {



                List<String[]> radioItems = new ArrayList<String[]>();



                for (String line : ClaudeData.RADIO) {



                    String[] f = line.split("[|]", 7);



                    if (f.length >= 3) {
                        String nu = normalizeRadioUrl(f[2]);
                        if (nu != null) {
                            radioItems.add(new String[] {"Radio", f[1], nu, f.length > 3 ? f[3] : "", "Radio", "", ""});
                        }
                    }



                }



                cachedItems = radioItems;



                ClaudeIptv.TAB_ITEMS_CACHE.put("3_", radioItems);



                List<String[]> radioCats = new ArrayList<String[]>();



                radioCats.add(new String[] {"", "All Radio"});



                cachedCats = radioCats;



                ClaudeIptv.TAB_CATS_CACHE.put(3, radioCats);



            }



            ClaudeIptv.cats = cachedCats != null ? cachedCats : new ArrayList<String[]>();



            filterSeq++; ClaudeIptv.items = cachedItems;



            ClaudeIptv.catId = "";



            ClaudeIptv.inSeries = false;



            ClaudeIptv.view = "Radio";



            iptvStatus("Radio  ·  " + cachedItems.size() + " stations");



            iptvChips(a);



            showLang(a, "");



            return;



        }







        if (cachedItems != null && !cachedItems.isEmpty()) {



            ClaudeIptv.cats = cachedCats != null ? cachedCats : new ArrayList<String[]>();



            filterSeq++; ClaudeIptv.items = cachedItems;



            ClaudeIptv.catId = rememberedCat;



            ClaudeIptv.inSeries = false;



            String restoredName = rememberedCat.length() == 0 ? "All" : ClaudeIptv.catName(rememberedCat);



            ClaudeIptv.view = restoredName.length() == 0 ? "All" : restoredName;



            if ((ClaudeIptv.filterCountry != null && ClaudeIptv.filterCountry.length() > 0)
                    || (ClaudeIptv.filterLang != null && ClaudeIptv.filterLang.length() > 0)
                    || (ClaudeIptv.filterGenre != null && ClaudeIptv.filterGenre.length() > 0)) {
                applyFilter(a, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, ClaudeIptv.filterGenre, "");
                return;
            }



            iptvStatus(ClaudeIptv.TABS[t] + "  ·  " + cachedItems.size() + " items");
            ClaudeIptv.perf("open tab: status");


            iptvChips(a);
            ClaudeIptv.perf("open tab: chips");


            showLang(a, "");
            ClaudeIptv.perf("open tab: showLang");



            return;



        }







        filterSeq++; ClaudeIptv.items = new ArrayList<String[]>();



        ClaudeIptv.cats = new ArrayList<String[]>();



        ClaudeIptv.catId = rememberedCat;



        ClaudeIptv.inSeries = false;



        ClaudeIptv.view = ClaudeIptv.TABS[t];



        iptvStatus("Loading " + ClaudeIptv.TABS[t] + "…");



        iptvChips(a);



        showLang(a, "");



        if (gridScroll != null) gridScroll.setOverlay(new LoadingRing(a));







        final int targetTab = t;



        ClaudeIptv.loadCats(targetTab, new ClaudeIptv.Cb() {



            @Override public void done(boolean ok, String msg) {



                if (ClaudeIptv.tab != targetTab) return;



                if (!ok) {



                    iptvStatus(msg);



                    if (gridScroll != null) gridScroll.setOverlay(null);



                    return;



                }



                if (ClaudeIptv.cats.isEmpty()) {



                    filterSeq++; ClaudeIptv.items = new ArrayList<String[]>();



                    iptvStatus("Nothing in " + ClaudeIptv.TABS[targetTab]);



                    if (gridScroll != null) gridScroll.setOverlay(null);



                    iptvChips(a);



                    showLang(a, "");



                    return;



                }



                String first = (ClaudeIptv.catId != null && ClaudeIptv.catId.length() > 0) ? ClaudeIptv.catId : ClaudeIptv.rememberedCategory(targetTab);



                if (first.length() == 0) first = ClaudeIptv.cats.get(0)[0];



                final String requestedCategory = first;



                ClaudeIptv.loadItems(targetTab, requestedCategory, new ClaudeIptv.Cb() {



                    @Override public void done(boolean ok2, String msg2) {



                        if (ClaudeIptv.tab != targetTab) return;



                        if (gridScroll != null) gridScroll.setOverlay(null);



                        if ((ClaudeIptv.filterCountry != null && ClaudeIptv.filterCountry.length() > 0)
                                || (ClaudeIptv.filterLang != null && ClaudeIptv.filterLang.length() > 0)
                                || (ClaudeIptv.filterGenre != null && ClaudeIptv.filterGenre.length() > 0)) {
                            applyFilter(a, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, ClaudeIptv.filterGenre, "");
                            return;
                        }



                        iptvStatus(ok2 ? ClaudeIptv.TABS[targetTab] + "  ·  " + msg2 : msg2);



                        iptvChips(a);



                        showLang(a, "");



                    }



                });



            }



        });



    }







    static void iptvSearch(final Activity a) {



        ClaudeForm.show(a, "Search", new String[] {"Channels, movies, series"}, null, null, "Search", new ClaudeForm.Ok() {



            @Override public void ok(ClaudeForm.Handle h, String[] v) {



                if (v[0].length() < 2) {



                    h.say("Type at least 2 letters", true);



                    return;



                }



                h.close();



                iptvStatus("Searching…");



                ClaudeIptv.search(v[0], new ClaudeIptv.Cb() {



                    @Override public void done(boolean ok, String msg) {
                        if (cur != 5) return;



                        iptvStatus(msg);



                        showLang(a, "");



                    }



                });



            }



        });



    }







    /** Login form for the user's own Xtream IPTV account. */



    static void showIptvLogin(final Activity a) {



        ClaudeIptv.load(a.getApplicationContext());



        ClaudeForm.show(a, "Add IPTV server", new String[] {"Name  (optional)", "Server  http://host:port", "Username", "Password"},



                new boolean[] {false, false, false, true}, null, "Connect", new ClaudeForm.Ok() {



            @Override public void ok(final ClaudeForm.Handle h, String[] v) {



                if (v[1].length() < 4 || v[2].length() == 0) {



                    h.say("Enter the server and the username", true);



                    return;



                }



                h.say("Connecting…", false);



                ClaudeIptv.login(a.getApplicationContext(), v[0], v[1], v[2], v[3], new ClaudeIptv.Cb() {



                    @Override public void done(boolean ok, String msg) {
                        if (a.isFinishing()) return;



                        if (ok) {



                            h.close();



                            Toast.makeText(a, "Connected  ·  " + msg, Toast.LENGTH_LONG).show();



                            cur = -1;           // force a fresh build with the new server



                            set(a, 5);



                        } else {



                            h.say(msg, true);



                        }



                    }



                });



            }



        });



    }







    /** Used by Settings: switch to a saved server, remove one, or add a new one. */



    public static void iptvSwitch(Activity a, int i) {



        ClaudeIptv.switchTo(a.getApplicationContext(), i);



        cur = -1;



        set(a, 5);



    }







    public static void iptvRemove(Activity a, int i) {



        boolean wasActive = i == ClaudeIptv.active;



        ClaudeIptv.remove(a.getApplicationContext(), i);



        Toast.makeText(a, "Server removed", Toast.LENGTH_SHORT).show();



        if (ClaudeIptv.ACCTS.isEmpty()) {



            cur = -1;



            set(a, 0);



        } else if (wasActive) {



            cur = -1;



            set(a, 5);



        }



    }







    public static void iptvAdd(Activity a) {



        showIptvLogin(a);



    }







    private static long lastTap;



    private static final Handler IH = new Handler(Looper.getMainLooper());



    private static LinearLayout infoBox;



    private static TextView infoName, infoNow, infoNext;

    private static TextView infoTimeRange, infoNextPill, liveBadge;

    private static ClaudeGlass.ClaudeNeonPipeline pipeView;

    private static long liveEpgStartSec, liveEpgStopSec, liveEpgReFetchAt;

    private static final java.util.Map<String, java.util.List<Object>> JIO_EPG_CH_MAP = new java.util.concurrent.ConcurrentHashMap<String, java.util.List<Object>>();
    private static volatile boolean jioEpgReflectDone;
    private static volatile int jioEpgMapSrcSize;
    private static java.lang.reflect.Field fJioR9;
    private static java.lang.reflect.Method mJioI1, mJioName, mJioCurP, mJioNextP, mJioPgTitle, mJioPgStart, mJioPgEnd;

    private static LinearLayout nextPillBox;







    private static FrameLayout tapPanel;



    private static TextView ratioPill, qualPill, speedPill, audioPill, timeLbl;



    private static View progBar;



    private static final android.os.Handler PH = new android.os.Handler(android.os.Looper.getMainLooper());







    /** Transparent seek bar for movies / episodes: tap or drag to jump. */



    private static final class Prog extends View {



        private final Paint pn = new Paint(Paint.ANTI_ALIAS_FLAG);



        float frac;







        Prog(Context c) {



            super(c);



        }







        @Override protected void onDraw(Canvas cv) {



            float w = getWidth(), h = getHeight(), y = h / 2f, th = Math.max(6f, h * 0.2f);



            pn.setStrokeCap(Paint.Cap.ROUND);



            pn.setStrokeWidth(th);



            pn.setStyle(Paint.Style.STROKE);



            pn.setColor(0x55ffffff);



            cv.drawLine(th, y, w - th, y, pn);



            float x = th + (w - 2 * th) * frac;
            // owner 2026-11-30: neon colourful progress: soft glow under a cyan -> purple -> pink -> yellow beam, glowing knob
            int[] neon = {0xff22d3ee, 0xff60a5fa, 0xffa855f7, 0xffec4899, 0xfffacc15};
            if (x > th + 1f) {
                pn.setShader(new android.graphics.LinearGradient(th, 0, Math.max(th + 2f, x), 0, neon, null, android.graphics.Shader.TileMode.CLAMP));
                pn.setAlpha(70);
                pn.setStrokeWidth(th * 2.6f);
                cv.drawLine(th, y, x, y, pn);                       // glow
                pn.setAlpha(255);
                pn.setStrokeWidth(th);
                cv.drawLine(th, y, x, y, pn);                       // beam
                pn.setShader(null);
            }
            pn.setStyle(Paint.Style.FILL);
            pn.setColor(0x66facc15);
            cv.drawCircle(x, y, th * 2.3f, pn);                     // knob glow
            pn.setColor(0xffffffff);
            cv.drawCircle(x, y, th * 1.5f, pn);



        }







        @Override public boolean onTouchEvent(MotionEvent e) {



            long d = useIm() ? ClaudeImPlayer.duration() : ClaudeVideo.duration();

            if (d <= 0) return true;



            float w = getWidth(), th = Math.max(6f, getHeight() * 0.2f);



            float f = Math.max(0f, Math.min(1f, (e.getX() - th) / Math.max(1f, w - 2 * th)));



            frac = f;



            invalidate();



            if (e.getActionMasked() == MotionEvent.ACTION_UP) {



                if (useIm()) ClaudeImPlayer.seek((long) (f * d));
                else ClaudeVideo.seek((long) (f * d));



                keepPanel();



            }



            getParent().requestDisallowInterceptTouchEvent(true);



            return true;



        }



    }







    private static boolean useIm() {
        return (cur == 5 || cur == 3 || cur == 4) && !ClaudeVideo.active() && !rescueVideoMode;
    }

    private static String epgBaseKey(String n) {
        if (n == null) return "";
        String s = n.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ");
        s = P_CLEAN_PROV.matcher(s).replaceAll("");
        String k = altKey(s);
        k = k.replaceAll("(unitedkingdom|unitedstates|international|middleeast|australia|canada|singapore|bangladesh|pakistan|malaysia|europe|intl|asia|india|hindi|english|urdu|tamil|telugu|punjabi|bengali|bangla|marathi|gujarati|malayalam|kannada|plus1|east|west|uk|usa|us|uae)+$", "");
        k = P_ALT_SUFFIX.matcher(k).replaceAll("");
        return k;
    }

    private static void addJioChKey(String key, Object ch) {
        if (key == null || key.length() < 3 || ch == null) return;
        java.util.List<Object> lst = JIO_EPG_CH_MAP.get(key);
        if (lst == null) {
            lst = new java.util.concurrent.CopyOnWriteArrayList<Object>();
            java.util.List<Object> prev = JIO_EPG_CH_MAP.putIfAbsent(key, lst);
            if (prev != null) lst = prev;
        }
        if (!lst.contains(ch) && lst.size() < 8) lst.add(ch);
    }

    /** Formats EPG line "NOW|title|hh:mm - hh:mm|startSec|stopSec\nNEXT|..." from JioTV's in-RAM channel directory as fallback when IPTV server EPG is missing or multi-day filler. */
    private static String lookupJioEpgByName(String channelName) {
        if (channelName == null || channelName.trim().length() == 0) return "";
        try {
            if (!jioEpgReflectDone) {
                jioEpgReflectDone = true;
                Class<?> r9Class = Class.forName("J1.R9");
                try { fJioR9 = r9Class.getField("a"); } catch (Throwable t) { fJioR9 = r9Class.getField("f2680a"); }
            }
            Object u5 = fJioR9 == null ? null : fJioR9.get(null);
            if (u5 == null) return "";
            if (mJioI1 == null) mJioI1 = u5.getClass().getMethod("i1");
            Object mapObj = mJioI1.invoke(u5);
            if (!(mapObj instanceof java.util.Map)) return "";
            java.util.Map<?, ?> jioMap = (java.util.Map<?, ?>) mapObj;
            if (jioMap.isEmpty()) return "";
            if (JIO_EPG_CH_MAP.size() == 0 || jioMap.size() > jioEpgMapSrcSize) {
                for (Object ch : jioMap.values()) {
                    if (ch == null) continue;
                    if (mJioName == null) {
                        Class<?> cc = ch.getClass();
                        try { mJioName = cc.getMethod("getName"); } catch (Throwable ignore) {}
                        try { mJioCurP = cc.getMethod("getCurrentProgram"); } catch (Throwable ignore) {}
                        try { mJioNextP = cc.getMethod("getNextProgram"); } catch (Throwable ignore) {}
                    }
                    Object nm = mJioName != null ? mJioName.invoke(ch) : null;
                    if (nm == null) continue;
                    String nStr = String.valueOf(nm);
                    addJioChKey(altKey(nStr), ch);
                    addJioChKey(altKey(cleanDisplayTitle(nStr)), ch);
                    addJioChKey(epgBaseKey(nStr), ch);
                }
                jioEpgMapSrcSize = jioMap.size();
            }
            if (mJioCurP == null) return "";
            java.util.LinkedHashSet<Object> cands = new java.util.LinkedHashSet<Object>();
            String k = altKey(channelName);
            if (k.length() >= 3 && JIO_EPG_CH_MAP.get(k) != null) cands.addAll(JIO_EPG_CH_MAP.get(k));
            String kClean = altKey(cleanDisplayTitle(channelName));
            if (kClean.length() >= 3 && JIO_EPG_CH_MAP.get(kClean) != null) cands.addAll(JIO_EPG_CH_MAP.get(kClean));
            String kBase = epgBaseKey(channelName);
            if (kBase.length() >= 3 && JIO_EPG_CH_MAP.get(kBase) != null) cands.addAll(JIO_EPG_CH_MAP.get(kBase));
            if (cands.isEmpty()) return "";
            long nowSec = System.currentTimeMillis() / 1000L;
            java.text.SimpleDateFormat tf = new java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US);
            for (Object ch : cands) {
                StringBuilder sb = new StringBuilder();
                for (int pass = 0; pass < 2; pass++) {
                    Object pObj = pass == 0 ? mJioCurP.invoke(ch) : (mJioNextP != null ? mJioNextP.invoke(ch) : null);
                    if (pObj == null) continue;
                    if (mJioPgStart == null) {
                        Class<?> pc = pObj.getClass();
                        try { mJioPgTitle = pc.getMethod("getTitle"); } catch (Throwable ignore) {}
                        try { mJioPgStart = pc.getMethod("getStartEpoch"); } catch (Throwable ignore) {}
                        try { mJioPgEnd = pc.getMethod("getEndEpoch"); } catch (Throwable ignore) {}
                    }
                    Object so = mJioPgStart != null ? mJioPgStart.invoke(pObj) : null;
                    Object eo = mJioPgEnd != null ? mJioPgEnd.invoke(pObj) : null;
                    long s0 = so instanceof Number ? ((Number) so).longValue() : 0L;
                    long e0 = eo instanceof Number ? ((Number) eo).longValue() : 0L;
                    if (s0 > 100000000000L) s0 /= 1000L;
                    if (e0 > 100000000000L) e0 /= 1000L;
                    if (s0 <= 0L || e0 <= s0 || (e0 - s0) > 18L * 3600L) continue;
                    if (sb.length() == 0 && (nowSec < s0 - 5L || nowSec > e0 + 2L)) continue;
                    Object to = mJioPgTitle != null ? mJioPgTitle.invoke(pObj) : null;
                    String ti = to == null ? "" : String.valueOf(to).replace('|', ' ').replace('\n', ' ').trim();
                    String when = tf.format(new java.util.Date(s0 * 1000L)) + " - " + tf.format(new java.util.Date(e0 * 1000L));
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(sb.length() == 0 ? "NOW" : "NEXT").append('|').append(ti).append('|').append(when).append('|').append(s0).append('|').append(e0);
                }
                if (sb.length() > 0 && hasValidEpgBounds(sb.toString())) return sb.toString();
            }
            return "";
        } catch (Throwable ignore) {
            return "";
        }
    }

    private static boolean hasValidEpgBounds(String epgText) {
        if (epgText == null || epgText.length() == 0) return false;
        long nowSec = System.currentTimeMillis() / 1000L;
        for (String ln : epgText.split("\n")) {
            String[] p = ln.split("\\|", -1);
            if (p.length > 4 && "NOW".equals(p[0])) {
                try {
                    long s0 = Long.parseLong(p[3]), e0 = Long.parseLong(p[4]);
                    if (s0 > 0L && e0 > s0 && (e0 - s0) <= 18L * 3600L && nowSec >= s0 - 5L && nowSec <= e0 + 2L) {
                        return true;
                    }
                } catch (Throwable ignore) {}
            }
        }
        return false;
    }

    private static void parseLiveEpgBounds(String epgText) {
        long s0 = 0L, e0 = 0L;
        if (epgText != null && epgText.length() > 0) {
            long nowSec = System.currentTimeMillis() / 1000L;
            for (String ln : epgText.split("\n")) {
                String[] p = ln.split("\\|", -1);
                if (p.length > 4 && "NOW".equals(p[0])) {
                    try {
                        long cs = Long.parseLong(p[3]), ce = Long.parseLong(p[4]);
                        if (cs > 0L && ce > cs && (ce - cs) <= 18L * 3600L && nowSec >= cs - 5L && nowSec <= ce + 2L) {
                            s0 = cs;
                            e0 = ce;
                            break;
                        }
                    } catch (Throwable ignore) {}
                }
            }
        }
        liveEpgStartSec = s0;
        liveEpgStopSec = e0;
    }

    /** Real-time Live TV EPG elapsed / remaining progress bar (hidden cleanly when channel has no real guide, never faked). */
    private static boolean updateLivePipe() {
        boolean isLiveUi = cur >= 3 && !(cur == 5 && (ClaudeIptv.tab == 1 || ClaudeIptv.tab == 2));
        long nowSec = System.currentTimeMillis() / 1000L;
        long totalSec = liveEpgStopSec - liveEpgStartSec;
        boolean valid = isLiveUi && liveEpgStartSec > 0L && totalSec > 0L && totalSec <= 18L * 3600L
                && nowSec >= liveEpgStartSec - 5L && nowSec <= liveEpgStopSec + 5L;
        if (pipeView != null) {
            if (valid) {
                long elapsedSec = Math.max(0L, Math.min(totalSec, nowSec - liveEpgStartSec));
                long remSec = Math.max(0L, liveEpgStopSec - nowSec);
                pipeView.setProgress(elapsedSec / (float) totalSec);
                pipeView.setVisibility(View.VISIBLE);
                if (timeLbl != null) {
                    timeLbl.setText(hms(elapsedSec * 1000L) + " / " + hms(totalSec * 1000L) + "  (-" + hms(remSec * 1000L) + ")");
                    timeLbl.setVisibility(View.VISIBLE);
                }
            } else {
                pipeView.setVisibility(View.GONE);
                if (timeLbl != null) timeLbl.setVisibility(View.GONE);
            }
        } else if (timeLbl != null && !valid) {
            timeLbl.setVisibility(View.GONE);
        }
        if (progBar != null && progBar.getParent() instanceof LinearLayout) {
            View sp = ((LinearLayout) progBar.getParent()).findViewWithTag("hud_spacer");
            if (sp != null) sp.setVisibility(valid ? View.GONE : View.VISIBLE);
        }
        return valid;
    }

    private static void maybeRefreshEndedLiveEpg() {
        if (liveEpgStopSec <= 0L) return;
        long nowSec = System.currentTimeMillis() / 1000L;
        if (nowSec < liveEpgStopSec) return;
        long up = android.os.SystemClock.uptimeMillis();
        if (up - liveEpgReFetchAt < 25000L) return;
        liveEpgReFetchAt = up;
        String[] curF = curItem();
        if (curF == null || curF.length < 2) return;
        if (cur == 5 && curF.length > 6 && "Live".equals(curF[4])) {
            final String chNm = curF[1];
            final long tokNow = vidToken;
            if (curF[6] != null && curF[6].length() > 0) {
                ClaudeIptv.epg(curF[6], new ClaudeIptv.Cb() {
                    @Override public void done(boolean ok, String msg) {
                        if (tokNow != vidToken) return;
                        String fin = (ok && hasValidEpgBounds(msg)) ? msg : lookupJioEpgByName(chNm);
                        iptvEpg = fin != null ? fin : "";
                        parseLiveEpgBounds(iptvEpg);
                        if (panelUp()) showInfo(true);
                        else updateLivePipe();
                    }
                });
            } else {
                iptvEpg = lookupJioEpgByName(chNm);
                parseLiveEpgBounds(iptvEpg);
                if (panelUp()) showInfo(true);
            }
        } else if (cur == 3 || cur == 4 || cur == 8) {
            STV_EPG.remove(curF[1]);
            STV_EPG_MISS.remove(curF[1]);
            stvEpg(curF[1]);
        }
    }

    private static final Runnable PROG = new Runnable() {



        @Override public void run() {



            if (progBar == null || tapPanel == null || tapPanel.getVisibility() != View.VISIBLE) return;



            long d = useIm() ? ClaudeImPlayer.duration() : ClaudeVideo.duration();
            long p = useIm() ? ClaudeImPlayer.position() : ClaudeVideo.position();



            boolean vod = d > 0 && d < 24L * 3600000L && cur == 5 && !(ClaudeIptv.tab == ClaudeIptv.LIVE || ClaudeIptv.tab == ClaudeIptv.RADIO);



            progBar.setVisibility(vod ? View.VISIBLE : View.GONE);



            if (vod) {



                if (pipeView != null) pipeView.setVisibility(View.GONE);

                ((Prog) progBar).frac = Math.max(0f, Math.min(1f, p / (float) d));



                progBar.invalidate();



                if (timeLbl != null) {

                    timeLbl.setText(hms(p) + " / " + hms(d));

                    timeLbl.setVisibility(View.VISIBLE);

                }

                if (progBar.getParent() instanceof LinearLayout) {
                    View sp = ((LinearLayout) progBar.getParent()).findViewWithTag("hud_spacer");
                    if (sp != null) sp.setVisibility(View.GONE);
                }



            } else {



                maybeRefreshEndedLiveEpg();

                if (!updateLivePipe()) {
                    long upNow = android.os.SystemClock.uptimeMillis();
                    if (upNow - liveEpgReFetchAt >= 1500L) {
                        liveEpgReFetchAt = upNow;
                        String[] curF = curItem();
                        if (curF != null && curF.length > 1) {
                            String jf = lookupJioEpgByName(curF[1]);
                            if (hasValidEpgBounds(jf)) {
                                if (cur == 5) iptvEpg = jf;
                                else STV_EPG.put(curF[1], jf);
                                parseLiveEpgBounds(jf);
                                if (cur != 5 && panelUp()) showInfo(true);
                                else updateLivePipe();
                            }
                        }
                    }
                }



            }



            PH.postDelayed(this, 500);



        }



    };







    private static String hms(long ms) {



        long s = ms / 1000, h = s / 3600, m = (s % 3600) / 60, x = s % 60;



        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, x) : String.format(java.util.Locale.US, "%02d:%02d", m, x);



    }











    private static int mixRgb(int fg, int bg, float keep, int alpha) {
        int r = Math.round(((fg >> 16) & 0xff) * keep + ((bg >> 16) & 0xff) * (1f - keep));
        int g = Math.round(((fg >> 8) & 0xff) * keep + ((bg >> 8) & 0xff) * (1f - keep));
        int b = Math.round((fg & 0xff) * keep + (bg & 0xff) * (1f - keep));
        return (alpha << 24) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
    }

    private static android.graphics.drawable.Drawable crystalPolish(android.graphics.drawable.Drawable base, boolean circle) {
        return base;
    }

    private static android.graphics.drawable.Drawable jewelGlassBg(Activity a, int[] pal, boolean circle, boolean primary) {
        int c1 = primary ? 0x2cffffff : 0x1cffffff;
        int c2 = primary ? 0x0cffffff : 0x08ffffff;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {c1, c2});
        if (circle) d.setShape(GradientDrawable.OVAL);
        else d.setCornerRadius(1000f);
        d.setStroke(Math.max(1, s(a, primary ? 1.8f : 1.3f)), primary ? 0x88ffffff : 0x55ffffff);
        return crystalPolish(d, circle);
    }

    private static int glassBtnIdx = 0;

    private static ImageView glassBtn(Activity a, int icon, int size, View.OnClickListener l) {
        ImageView v = new ImageView(a);
        v.setImageDrawable(new ClaudeIcon(icon, 0x00000000));
        boolean primary = size >= 78;
        int pd = Math.round(s(a, size) * (primary ? 0.27f : 0.28f));
        v.setPadding(pd, pd, pd, pd);
        int idx = glassBtnIdx++;
        int[] pal = primary
                ? new int[] {0xee7c3aed, 0xeeec4899}
                : CHIP_PALS[idx % CHIP_PALS.length];
        v.setBackground(jewelGlassBg(a, pal, true, primary));
        v.setElevation(s(a, primary ? 10f : 7f));
        v.setClickable(true);
        ClaudeFileOps.focusRing(v, s(a, size) * 0.5f);
        v.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s(a, size), s(a, size));
        int gap = s(a, size <= 90 ? 14 : 28);
        lp.leftMargin = gap;
        lp.rightMargin = gap;
        v.setLayoutParams(lp);
        return v;
    }

    private static int glassPillIdx = 0;

    private static TextView glassPill(Activity a, String t, View.OnClickListener l) {
        TextView v = text(a, t, 16, Color.WHITE, true);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 14));
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        int idx = glassPillIdx++;
        float gd = a.getResources().getDisplayMetrics().density;      // owner 2026-11-30: transparent crystal glass, not a coloured jewel
        GradientDrawable pillBase = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x3cffffff, 0x0cffffff});
        pillBase.setCornerRadius(1000f);
        pillBase.setStroke(Math.max(1, Math.round(1.3f * gd)), 0x80ffffff);
        GradientDrawable pillGloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x44ffffff, 0x10ffffff, 0x00ffffff});
        pillGloss.setCornerRadius(1000f);
        android.graphics.drawable.LayerDrawable pillLd = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {pillBase, pillGloss});
        pillLd.setLayerInset(1, Math.round(6 * gd), Math.round(2 * gd), Math.round(6 * gd), Math.round(16 * gd));
        v.setBackground(pillLd);
        v.setElevation(s(a, 5f));
        v.setMinimumHeight(s(a, 32));
        v.setPadding(s(a, 14), s(a, 5), s(a, 14), s(a, 5));
        v.setShadowLayer(4f, 0f, 1.5f, 0xdd000000);
        v.setClickable(true);
        ClaudeFileOps.focusRing(v, 1000f);
        v.setOnClickListener(l);
        return v;
    }







    private static void buildInfo(final Activity a, FrameLayout root, int m) {



        tapPanel = new FrameLayout(a);



        tapPanel.setVisibility(View.GONE);



        installPanelTouch(a);



        LinearLayout row = new LinearLayout(a);



        row.setGravity(Gravity.CENTER);



        row.addView(glassBtn(a, ClaudeIcon.PREV, 64, new View.OnClickListener() {



            @Override public void onClick(View v) {



                step(a, -1);



                keepPanel();



            }



        }));



        ImageView pp = glassBtn(a, ClaudeIcon.PAUSE, 84, new View.OnClickListener() {



            @Override public void onClick(View v) {



                toggle(a);



                keepPanel();



            }



        });



        playBtn = pp;



        row.addView(pp);



        row.addView(glassBtn(a, ClaudeIcon.NEXT, 64, new View.OnClickListener() {



            @Override public void onClick(View v) {



                step(a, 1);



                keepPanel();



            }



        }));



        // Banana-browser layout: prev / play / next sit at the start of the single bottom control line (added below)



        LinearLayout opt = new LinearLayout(a);



        opt.setGravity(Gravity.CENTER_VERTICAL);



        final TextView homePill = glassPill(a, "⌂ Home", new View.OnClickListener() {



            @Override public void onClick(View v) {



                stopAudio();



                clearTuneSelection();

                if (m == 5) {
                    try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
                } else {
                    ClaudeVideo.stop();
                }



                ClaudeHome.show(a);



            }



        });

        ratioPill = glassPill(a, "Ratio · " + (useIm()
                ? ClaudeImPlayer.RATIO_NAMES[Math.min(ClaudeImPlayer.RATIO_NAMES.length - 1, ClaudeImPlayer.ratio)]
                : ClaudeVideo.RATIO_NAMES[Math.min(ClaudeVideo.RATIO_NAMES.length - 1, ClaudeVideo.ratio)]), new View.OnClickListener() {



            @Override public void onClick(View v) {



                if (useIm()) {
                    ClaudeImPlayer.setRatio((ClaudeImPlayer.ratio + 1) % ClaudeImPlayer.RATIO_NAMES.length);
                } else {
                    ClaudeVideo.setRatio((ClaudeVideo.ratio + 1) % ClaudeVideo.RATIO_NAMES.length);
                }
                syncRatioLabels();



                keepPanel();



            }



        });



        qualPill = glassPill(a, "Quality · " + (useIm() ? ClaudeImPlayer.QUAL[ClaudeImPlayer.quality] : ClaudeVideo.QUAL[ClaudeVideo.quality]), new View.OnClickListener() {



            @Override public void onClick(View v) {



                if (useIm()) {
                    ClaudeImPlayer.setQuality((ClaudeImPlayer.quality + 1) % ClaudeImPlayer.QUAL.length);
                    qualPill.setText("Quality · " + ClaudeImPlayer.QUAL[ClaudeImPlayer.quality]);
                } else {
                    ClaudeVideo.setQuality((ClaudeVideo.quality + 1) % ClaudeVideo.QUAL.length);
                    qualPill.setText("Quality · " + ClaudeVideo.QUAL[ClaudeVideo.quality]);
                }



                keepPanel();



            }



        });



        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.leftMargin = s(a, 8);



        audioPill = glassPill(a, "Audio · " + (useIm() ? ClaudeImPlayer.getAudioTrackName() : ClaudeVideo.getAudioTrackName()), new View.OnClickListener() {



            @Override public void onClick(View v) {



                if (useIm()) ClaudeImPlayer.cycleAudioTrack();
                else ClaudeVideo.cycleAudioTrack();



                audioPill.setText("Audio · " + (useIm() ? ClaudeImPlayer.getAudioTrackName() : ClaudeVideo.getAudioTrackName()));

                audioPill.postDelayed(new Runnable() {      // the new language is applied a moment later

                    @Override public void run() {

                        if (audioPill != null) audioPill.setText("Audio · " + (useIm() ? ClaudeImPlayer.getAudioTrackName() : ClaudeVideo.getAudioTrackName()));

                    }

                }, 600);



                keepPanel();



            }



        });



        opt.addView(homePill);
        opt.addView(ratioPill, gp);
        opt.addView(qualPill, gp);
        opt.addView(audioPill, gp);

        final android.util.DisplayMetrics hudDm = a.getResources().getDisplayMetrics();
        float hudShortDp = Math.min(hudDm.widthPixels, hudDm.heightPixels) / hudDm.density;

        // ===== IPTV / S.TV compact transparent crystal bottom bar =====
        final float bd = hudDm.density;
        final int hudPadH = Math.round(10f * bd);
        final int gearClearRight = 0;
        int btnGap = Math.round(8f * bd);
        int slotSide = Math.round(54f * bd);
        int halfW = hudDm.widthPixels / 2;
        int safeGap = Math.round(10f * bd);
        int maxSlotLeft = (int) Math.floor((halfW - hudPadH - safeGap - 4f * btnGap) / 5.5f);
        int maxSlotRight = (int) Math.floor((halfW - hudPadH - gearClearRight - safeGap - 3f * btnGap) / 4.5f);
        int maxSlot = Math.min(maxSlotLeft, maxSlotRight);
        if (maxSlot < slotSide) {
            btnGap = Math.max(Math.round(3f * bd), Math.round(btnGap * (maxSlot / (float) Math.max(1, slotSide))));
            maxSlotLeft = (int) Math.floor((halfW - hudPadH - safeGap - 4f * btnGap) / 5.5f);
            maxSlotRight = (int) Math.floor((halfW - hudPadH - gearClearRight - safeGap - 3f * btnGap) / 4.5f);
            float minSlotDp = hudDm.widthPixels < 1200 ? 26f : 38f;
            slotSide = Math.max(Math.round(minSlotDp * bd), Math.min(slotSide, Math.min(maxSlotLeft, maxSlotRight)));
        }
        final int orbSide = Math.min(Math.round(38f * bd), Math.max(Math.round(24f * bd), slotSide - Math.round(16f * bd)));

        LinearLayout hudDock = new LinearLayout(a);
        hudDock.setOrientation(LinearLayout.VERTICAL);
        hudDock.setClipChildren(false);
        hudDock.setClipToPadding(false);
        hudDock.setPadding(hudPadH, Math.round(2f * bd), hudPadH, Math.round(2f * bd));
        // owner 2026-11-30: no dark blurred shade behind the bottom buttons

        LinearLayout seekRow = new LinearLayout(a);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);

        if (pipeView != null && pipeView.getParent() instanceof ViewGroup) ((ViewGroup) pipeView.getParent()).removeView(pipeView);
        pipeView = new ClaudeGlass.ClaudeNeonPipeline(a);
        LinearLayout.LayoutParams lpp = new LinearLayout.LayoutParams(0, s(a, 12), 1f);
        lpp.setMargins(Math.round(10f * bd), 0, Math.round(10f * bd), 0);
        seekRow.addView(pipeView, lpp);

        progBar = new Prog(a);
        progBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(0, s(a, 24), 1f);
        pbp.setMargins(Math.round(10f * bd), 0, Math.round(10f * bd), 0);
        seekRow.addView(progBar, pbp);

        timeLbl = text(a, "", 14, Color.WHITE, false);
        timeLbl.setTextSize(14);
        timeLbl.setTypeface(Typeface.MONOSPACE);
        timeLbl.setShadowLayer(6f * bd, 0f, 1.5f * bd, 0xdd000000);
        timeLbl.setSingleLine(true);
        timeLbl.setVisibility(View.GONE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.leftMargin = Math.round(6f * bd);
        tlp.rightMargin = Math.round(10f * bd);
        seekRow.addView(timeLbl, tlp);

        View hudSpacer = new View(a);          // kept for code that looks it up by tag
        hudSpacer.setTag("hud_spacer");
        seekRow.addView(hudSpacer, new LinearLayout.LayoutParams(0, 1, 0f));
        hudDock.addView(seekRow, new LinearLayout.LayoutParams(-1, -2));

        // 10 uniform 1:1 square HUD slots: [Home, Fav, Ratio, Channels] (Left) | [Prev, Play/Pause, Next] (Dead Center) | [Audio, Quality, Lock] (Right)
        FrameLayout btnBar = new FrameLayout(a);
        btnBar.setClipChildren(false);
        btnBar.setClipToPadding(false);
        mxRowRef = btnBar;
        mxItemsRef.clear();

        LinearLayout leftRow = new LinearLayout(a);
        leftRow.setOrientation(LinearLayout.HORIZONTAL);
        leftRow.setGravity(Gravity.CENTER_VERTICAL);
        leftRow.setClipChildren(false);
        leftRow.setClipToPadding(false);

        LinearLayout centerRow = new LinearLayout(a);
        centerRow.setOrientation(LinearLayout.HORIZONTAL);
        centerRow.setGravity(Gravity.CENTER_VERTICAL);
        centerRow.setClipChildren(false);
        centerRow.setClipToPadding(false);

        LinearLayout rightRow = new LinearLayout(a);
        rightRow.setOrientation(LinearLayout.HORIZONTAL);
        rightRow.setGravity(Gravity.CENTER_VERTICAL);
        rightRow.setClipChildren(false);
        rightRow.setClipToPadding(false);

        // Left group: Home, Fav, Channels, Subtitles
        mxItemsRef.add(mxItem(a, leftRow, ClaudeIcon.HOME, "Home", new View.OnClickListener() {
            @Override public void onClick(View v) { homePill.performClick(); }
        }, slotSide, orbSide, 0));
        // Fav: tap = add / remove the playing channel (saved, shows in the Favourites list); long press = open the Favourites list
        mxFavItem = mxItem(a, leftRow, ClaudeIcon.HEART, "Fav", new View.OnClickListener() {
            @Override public void onClick(View v) { toggleFavNow(a); }
        }, slotSide, orbSide, btnGap);
        mxFavItem.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { openFavourites(a); return true; }
        });
        mxItemsRef.add(mxFavItem);
        syncFav();
        mxItemsRef.add(mxItem(a, leftRow, ClaudeIcon.CHANNELS, "Channels", new View.OnClickListener() {
            @Override public void onClick(View v) {
                hideInfo();
                if (iptvWheel != null) iptvStripShow(true);
                else if (cur == 5) gridShow(a, true);
                else showOverlay(true);
            }
        }, slotSide, orbSide, btnGap));
        mxItemsRef.add(mxItem(a, leftRow, ClaudeIcon.GUIDE, "EPG", new View.OnClickListener() {
            @Override public void onClick(View v) {
                showChannelEpgDialog(a);
                keepPanel();
            }
        }, slotSide, orbSide, btnGap));

        // Center group: Previous, Play/Pause, Next — strictly centered at Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        mxItemsRef.add(mxItem(a, centerRow, ClaudeIcon.PREV, "Previous", new View.OnClickListener() {
            @Override public void onClick(View v) { step(a, -1); showInfo(true); keepPanel(); }
        }, slotSide, orbSide, 0));
        mxPlayItem = mxItem(a, centerRow, paused ? ClaudeIcon.PLAY : ClaudeIcon.PAUSE, paused ? "Play" : "Pause", new View.OnClickListener() {
            @Override public void onClick(View v) { toggle(a); keepPanel(); }
        }, slotSide, orbSide, btnGap);
        mxItemsRef.add(mxPlayItem);
        mxItemsRef.add(mxItem(a, centerRow, ClaudeIcon.NEXT, "Next", new View.OnClickListener() {
            @Override public void onClick(View v) { step(a, 1); showInfo(true); keepPanel(); }
        }, slotSide, orbSide, btnGap));

        // Right group: Audio, Quality, Lock — with rightMargin clearing corner gear without shifting centerRow
        final LinearLayout[] mxAudio = new LinearLayout[1];
        mxAudio[0] = mxItem(a, rightRow, ClaudeIcon.AUDIO, "Audio", new View.OnClickListener() {
            @Override public void onClick(View v) {
                showAudioPicker(a, mxAudio[0]);      // owner 2026-11-30: a list of EVERY audio language of this channel / movie / episode
                keepPanel();
            }
        }, slotSide, orbSide, 0);
        mxItemsRef.add(mxAudio[0]);
        final LinearLayout[] mxRatio = new LinearLayout[1];
        mxRatioBox = null;
        mxRatio[0] = mxItem(a, rightRow, ClaudeIcon.ASPECT, ratioShort(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (useIm()) ClaudeImPlayer.setRatio((ClaudeImPlayer.ratio + 1) % ClaudeImPlayer.RATIO_NAMES.length);
                else ClaudeVideo.setRatio((ClaudeVideo.ratio + 1) % ClaudeVideo.RATIO_NAMES.length);
                syncRatioLabels();
                flashHud("Ratio  " + ratioShort());
                keepPanel();
            }
        }, slotSide, orbSide, btnGap);
        mxRatioBox = mxRatio[0];
        mxItemsRef.add(mxRatio[0]);
        final LinearLayout[] mxQual = new LinearLayout[1];
        mxQual[0] = mxItem(a, rightRow, ClaudeIcon.VIDEO, shortQual(useIm() ? ClaudeImPlayer.QUAL[ClaudeImPlayer.quality] : ClaudeVideo.QUAL[ClaudeVideo.quality]), new View.OnClickListener() {
            @Override public void onClick(View v) {
                String qName;
                if (useIm()) {
                    ClaudeImPlayer.setQuality((ClaudeImPlayer.quality + 1) % ClaudeImPlayer.QUAL.length);
                    qName = ClaudeImPlayer.QUAL[ClaudeImPlayer.quality];
                } else {
                    ClaudeVideo.setQuality((ClaudeVideo.quality + 1) % ClaudeVideo.QUAL.length);
                    qName = ClaudeVideo.QUAL[ClaudeVideo.quality];
                }
                mxLabel(mxQual[0], shortQual(qName));
                flashHud("Quality  " + qName);
                keepPanel();
            }
        }, slotSide, orbSide, btnGap);
        mxItemsRef.add(mxQual[0]);
        mxItemsRef.add(mxItem(a, rightRow, ClaudeIcon.LOCK, "Lock", new View.OnClickListener() {
            @Override public void onClick(View v) { mxLockScreen(a); }
        }, slotSide, orbSide, btnGap));

        btnBar.addView(leftRow, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT));
        btnBar.addView(centerRow, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        FrameLayout.LayoutParams rrp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
        rrp.rightMargin = gearClearRight;
        btnBar.addView(rightRow, rrp);

        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-1, -2);
        brLp.topMargin = Math.round(1f * bd);
        hudDock.addView(btnBar, brLp);

        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        tapPanel.addView(hudDock, dp);



        root.addView(tapPanel, new FrameLayout.LayoutParams(-1, -1));



        buildInfoCard(a, root, m);



    }







    // ============================================================ single-tap panel: touch, Fav, favourites list

    /**
     * Touch handling of the whole single-tap panel (buttons inside it keep their own clicks):
     *   single tap on the empty part = close it, double tap = swap to the channel pills, swipe = previous / next channel.
     * The panel is lifted above the channel strip (z 40 over 30): before, a strip left up by a double tap sat on top of the
     * bottom bar and took every tap meant for its buttons. It is not "clickable" itself, so a touch it does not want
     * (the corner Settings button) falls through to the view underneath.
     */
    private static void installPanelTouch(final Activity a) {
        tapPanel.setClickable(false);
        tapPanel.setTranslationZ(40f);
        final android.view.GestureDetector pgd = new android.view.GestureDetector(a, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                hideInfo();
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                hideStaleLoading();
                hideInfo();
                if (iptvWheel != null) iptvStripShow(true);
                else showOverlay(true);
                return true;
            }

            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX(), dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 80 && Math.abs(vx) > 150) {
                    step(a, dx < 0 ? 1 : -1);
                    showInfo(true);
                    return true;
                }
                return false;
            }
        });
        tapPanel.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    keepPanel();
                }
                return pgd.onTouchEvent(ev);
            }
        });
    }

    private static boolean viewHit(View v, MotionEvent e) {
        if (v == null || !v.isShown()) return false;
        int[] l = new int[2];
        v.getLocationOnScreen(l);
        float x = e.getRawX(), y = e.getRawY();
        return x >= l[0] && x <= l[0] + v.getWidth() && y >= l[1] && y <= l[1] + v.getHeight();
    }

    private static LinearLayout mxFavItem;
    static final String FAV_LANG = "Favourites";         // S.TV: the saved channels, shown as one more language chip
    private static final java.util.LinkedHashSet<String> STV_FAVS = new java.util.LinkedHashSet<String>();
    private static boolean stvFavLoaded;

    private static void stvFavLoad(Context c) {
        if (stvFavLoaded || c == null) return;
        stvFavLoaded = true;
        try {
            String s = c.getSharedPreferences("stv_mode", Context.MODE_PRIVATE).getString("stv_favs", "");
            for (String u : s.split("\n")) if (u.length() > 0) STV_FAVS.add(u);
        } catch (Throwable ignore) {}
    }

    private static boolean stvFavHas(String url) {
        if (url == null) return false;
        stvFavLoad(app);
        return STV_FAVS.contains(url);
    }

    /** S.TV favourite on / off for one stream URL; kept in the app's own preferences, so it survives restarts. */
    private static boolean stvFavToggle(Context c, String url) {
        stvFavLoad(c);
        boolean on;
        if (STV_FAVS.contains(url)) { STV_FAVS.remove(url); on = false; }
        else { STV_FAVS.add(url); on = true; }
        StringBuilder sb = new StringBuilder();
        for (String u : STV_FAVS) sb.append(u).append('\n');
        try { c.getSharedPreferences("stv_mode", Context.MODE_PRIVATE).edit().putString("stv_favs", sb.toString()).commit(); } catch (Throwable ignore) {}
        return on;
    }

    private static int stvFavCount() {
        stvFavLoad(app);
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        for (String[] f : all) if (f != null && f.length > 2 && f[2] != null && STV_FAVS.contains(f[2])) seen.add(f[2]);
        return seen.size();
    }

    private static boolean favView() { return (cur == 3 || cur == 4) && FAV_LANG.equalsIgnoreCase(lang); }

    private static String[] curItem() {
        return (shown != null && idx >= 0 && idx < shown.size()) ? shown.get(idx) : null;
    }

    private static boolean isFavItem(String[] f) {
        if (f == null || f.length < 3 || f[2] == null) return false;
        return cur == 5 ? ClaudeIptv.isFav(f[2]) : stvFavHas(f[2]);
    }

    /** Heart + label of the Fav button follow the playing channel. */
    private static void syncFav() {
        if (mxFavItem == null || mxFavItem.getChildCount() < 2 || !(mxFavItem.getChildAt(0) instanceof ImageView)) return;
        boolean on = isFavItem(curItem());
        ((ImageView) mxFavItem.getChildAt(0)).setImageDrawable(new ClaudeIcon(ClaudeIcon.HEART, 0x00000000, on ? 0xffff1744 : 0xffff2448));
        mxLabel(mxFavItem, on ? "Saved" : "Fav");
    }

    private static void toggleFavNow(Activity a) {
        String[] f = curItem();
        if (f == null || f.length < 3 || f[2] == null) { flashHud("Play a channel first"); keepPanel(); return; }
        boolean on;
        try {
            on = cur == 5 ? ClaudeIptv.toggleFav(a.getApplicationContext(), f) : stvFavToggle(a.getApplicationContext(), f[2]);
        } catch (Throwable t) {
            flashHud("Could not save");
            keepPanel();
            return;
        }
        syncFav();
        flashHud(on ? "Added to Favourites" : "Removed from Favourites");
        Toast.makeText(a, (on ? "♥ Added to Favourites: " : "Removed from Favourites: ") + (cur == 5 ? cleanDisplayTitle(f[1]) : f[1]), Toast.LENGTH_SHORT).show();
        keepPanel();
    }

    /** Long press on Fav: the Favourites list (IPTV: its Favourites tab; S.TV: the Favourites language, as pills). */
    private static void openFavourites(Activity a) {
        if (cur == 5) {
            iptvSwitchTab(a, ClaudeIptv.FAV);
            return;
        }
        if (stvFavCount() == 0) {
            Toast.makeText(a, "No favourites yet. Tap Fav on a channel to add it.", Toast.LENGTH_SHORT).show();
            keepPanel();
            return;
        }
        pickLang(a, FAV_LANG);
        if (iptvWheel != null) iptvStripShow(true);
    }

    private static void keepPanel() {



        IH.removeCallbacksAndMessages("info");



        IH.postAtTime(new Runnable() {



            @Override public void run() { hideInfo(); }



        }, "info", android.os.SystemClock.uptimeMillis() + 5000);



    }







    private static void hideInfo() {



        IH.removeCallbacksAndMessages("info");



        if (infoBox != null) infoBox.setVisibility(View.GONE);



        if (tapPanel != null) {



            final FrameLayout tp = tapPanel;



            tp.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {



                @Override public void run() { tp.setVisibility(View.GONE); }



            }).start();



        }



    }







    private static void buildInfoCard(Activity a, FrameLayout root, int m) {



        infoBox = new LinearLayout(a);

        infoBox.setOrientation(LinearLayout.VERTICAL);

        // text only, no buttons: not clickable, so a tap / double tap / swipe on it reaches the panel's own touch handling
        infoBox.setClickable(false);
        infoBox.setFocusable(false);

        infoBox.setGravity(Gravity.LEFT);



        // Fully transparent overlay: no dark box rectangle, no outer border

        infoBox.setBackground(null);

        infoBox.setPadding(s(a, 10), s(a, 10), s(a, 10), s(a, 10));



        // Row 1: Channel Name + Sleek Glowing LIVE Pipe

        LinearLayout topRow = new LinearLayout(a);

        topRow.setOrientation(LinearLayout.HORIZONTAL);

        topRow.setGravity(Gravity.CENTER_VERTICAL);



        infoName = text(a, "", 20, Color.WHITE, true);

        infoName.setShadowLayer(12f, 0f, 2f, 0xee000000);

        infoName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 28));

        infoName.setSingleLine(true);

        infoName.setEllipsize(android.text.TextUtils.TruncateAt.END);

        infoName.setMaxWidth(s(a, 540));

        infoName.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));



        liveBadge = text(a, "●\u00A0LIVE", 11, 0xffff0055, true);

        liveBadge.setSingleLine(true);

        liveBadge.setEllipsize(null);

        liveBadge.setMinimumWidth(s(a, 88));

        liveBadge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 20));

        liveBadge.setShadowLayer(10f, 0f, 0f, 0xffff0055);

        GradientDrawable livePipeBg = new GradientDrawable();

        livePipeBg.setColor(0x38ff0055);

        livePipeBg.setCornerRadius(1000f);

        livePipeBg.setStroke(s(a, 1.5f), 0xffff0055);

        liveBadge.setBackground(livePipeBg);

        liveBadge.setPadding(s(a, 12), s(a, 4), s(a, 12), s(a, 4));



        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(-2, -2);

        lbLp.leftMargin = s(a, 12);

        liveBadge.setLayoutParams(lbLp);



        liveBadge.setText("");
        liveBadge.setVisibility(View.GONE);
        topRow.addView(infoName);

        infoBox.addView(topRow);



        // Row 2: Current Program Title ("NOW") - crisp proportional overlay

        infoNow = text(a, "", 16, 0xffffffff, false);

        infoNow.setShadowLayer(10f, 0f, 2f, 0xff000000);

        infoNow.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 22));

        LinearLayout.LayoutParams nowLp = new LinearLayout.LayoutParams(-2, -2);

        nowLp.topMargin = s(a, 6);

        infoNow.setLayoutParams(nowLp);

        infoBox.addView(infoNow);



        // Row 3: Current Time Range

        infoTimeRange = text(a, "", 14, 0xff50fa7b, false);

        infoTimeRange.setShadowLayer(8f, 0f, 2f, 0xee000000);

        infoTimeRange.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 18));

        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(-2, -2);

        timeLp.topMargin = s(a, 4);

        infoTimeRange.setLayoutParams(timeLp);

        infoBox.addView(infoTimeRange);



        // Row 4: 3D Neon Glassy Pipeline (Progress Bar) - Much longer with glowing light beam!

        // the progress pipeline now sits in the single bottom control line (buildInfo), not here
        View pipeGap = new View(a);
        infoBox.addView(pipeGap, new LinearLayout.LayoutParams(1, s(a, 12)));



        // Row 5: Next Program Transparent Frosted Glass Pill

        nextPillBox = new LinearLayout(a);

        nextPillBox.setOrientation(LinearLayout.HORIZONTAL);

        nextPillBox.setGravity(Gravity.CENTER_VERTICAL);

        GradientDrawable nextPillBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x1cffffff, 0x0affffff});

        nextPillBg.setCornerRadius(1000f);

        nextPillBg.setStroke(s(a, 1.3f), 0x55ffffff); // pure crystal glass border

        nextPillBox.setBackground(crystalPolish(nextPillBg, false));

        nextPillBox.setPadding(s(a, 20), s(a, 8), s(a, 24), s(a, 8));



        TextView nextTag = text(a, "NEXT", 10, 0xffffd27a, true);

        nextTag.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 18));

        GradientDrawable nextTagBg = new GradientDrawable();

        nextTagBg.setColor(0x44ffd27a);

        nextTagBg.setCornerRadius(1000f);

        nextTag.setBackground(nextTagBg);

        nextTag.setPadding(s(a, 10), s(a, 3), s(a, 10), s(a, 3));



        infoNextPill = text(a, "", 14, 0xffffffff, false);

        infoNextPill.setShadowLayer(10f, 0f, 2f, 0xee000000);

        infoNextPill.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, s(a, 20));

        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(-2, -2);

        inpLp.leftMargin = s(a, 12);

        infoNextPill.setLayoutParams(inpLp);



        nextPillBox.addView(nextTag);

        nextPillBox.addView(infoNextPill);

        infoBox.addView(nextPillBox);



        infoNext = infoNextPill;



        infoBox.setVisibility(View.GONE);

        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);

        ip.bottomMargin = Math.max(s(a, 74), Math.round(76f * a.getResources().getDisplayMetrics().density));      // just above the lowered control bar

        ip.leftMargin = s(a, 36);

        // owner: IPTV shows only the Banana control bar - no channel name / "No Guide Available" text over the picture
        if (m != 5) root.addView(infoBox, ip);

    }







    /** Single tap on the picture: channel name + what is on now / next, for about 5 seconds. */



    private static final java.util.Map<String, String> STV_EPG = new java.util.concurrent.ConcurrentHashMap<String, String>();

    private static final java.util.Set<String> STV_EPG_MISS = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private static final java.util.Set<String> STV_EPG_BUSY = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.List<String>> STV_EPG_SID_MAP = new java.util.concurrent.ConcurrentHashMap<String, java.util.List<String>>();
    private static volatile boolean stvEpgIxReady = false;
    private static final java.util.concurrent.atomic.AtomicBoolean stvEpgIxStarted = new java.util.concurrent.atomic.AtomicBoolean(false);

    private static void addEpgSidKey(String key, String sid) {
        if (key == null || key.length() < 3 || sid == null || sid.length() == 0) return;
        java.util.List<String> lst = STV_EPG_SID_MAP.get(key);
        if (lst == null) {
            lst = new java.util.concurrent.CopyOnWriteArrayList<String>();
            java.util.List<String> prev = STV_EPG_SID_MAP.putIfAbsent(key, lst);
            if (prev != null) lst = prev;
        }
        if (!lst.contains(sid) && lst.size() < 8) lst.add(sid);
    }

    private static java.util.List<String> gatherEpgSids(String primarySid, String name) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<String>();
        if (primarySid != null && primarySid.length() > 0) out.add(primarySid);
        if (name != null) {
            String k = altKey(name);
            if (k.length() >= 3 && STV_EPG_SID_MAP.get(k) != null) out.addAll(STV_EPG_SID_MAP.get(k));
            String kClean = altKey(cleanDisplayTitle(name));
            if (kClean.length() >= 3 && STV_EPG_SID_MAP.get(kClean) != null) out.addAll(STV_EPG_SID_MAP.get(kClean));
            String kb = epgBaseKey(name);
            if (kb.length() >= 3 && STV_EPG_SID_MAP.get(kb) != null) out.addAll(STV_EPG_SID_MAP.get(kb));
        }
        return new java.util.ArrayList<String>(out);
    }

    private static void probeEpgCandidates(final String chName, final java.util.List<String> sids, final int pos, final long tokNow, final boolean isIptv) {
        if (tokNow != vidToken || pos >= sids.size()) {
            if (!isIptv) STV_EPG_BUSY.remove(chName);
            String jf = lookupJioEpgByName(chName);
            if (hasValidEpgBounds(jf)) {
                if (isIptv) iptvEpg = jf; else STV_EPG.put(chName, jf);
                parseLiveEpgBounds(jf);
                if (panelUp() || (!isIptv && infoBox != null && infoBox.getVisibility() == View.VISIBLE)) showInfo(true);
                else updateLivePipe();
            } else if (!isIptv) {
                STV_EPG_MISS.add(chName);
            }
            return;
        }
        ClaudeIptv.epg(sids.get(pos), new ClaudeIptv.Cb() {
            @Override public void done(boolean ok, String msg) {
                if (tokNow != vidToken) {
                    if (!isIptv) STV_EPG_BUSY.remove(chName);
                    return;
                }
                if (ok && hasValidEpgBounds(msg)) {
                    if (!isIptv) STV_EPG_BUSY.remove(chName);
                    if (isIptv) iptvEpg = msg; else STV_EPG.put(chName, msg);
                    parseLiveEpgBounds(msg);
                    if (panelUp() || (!isIptv && infoBox != null && infoBox.getVisibility() == View.VISIBLE)) showInfo(true);
                    else updateLivePipe();
                    return;
                }
                probeEpgCandidates(chName, sids, pos + 1, tokNow, isIptv);
            }
        });
    }

    private static void ensureStvEpgIndex(final String retryName) {
        final Context ctx = app;
        if (ctx == null || stvEpgIxReady) return;
        if (!stvEpgIxStarted.compareAndSet(false, true)) return;
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LOWEST); } catch (Throwable ignorePrio) {}
                boolean built = false;
                try {
                    java.util.List<String[]> list = ClaudeIptv.getMasterList(ctx, ClaudeIptv.LIVE);
                    if (list != null && !list.isEmpty()) {
                        for (String[] it : list) {
                            if (it == null || it.length < 7 || it[1] == null || it[6] == null || it[6].length() == 0) continue;
                            addEpgSidKey(altKey(it[1]), it[6]);
                            addEpgSidKey(altKey(cleanDisplayTitle(it[1])), it[6]);
                            addEpgSidKey(epgBaseKey(it[1]), it[6]);
                        }
                        built = true;
                        stvEpgIxReady = true;
                    }
                } catch (Throwable ignore) {}
                if (!built) {
                    stvEpgIxStarted.set(false);
                } else {
                    VH.post(new Runnable() {
                        @Override public void run() {
                            if (retryName != null && idx >= 0 && idx < shown.size() && retryName.equals(shown.get(idx)[1])) {
                                if (cur == 5 && !hasValidEpgBounds(iptvEpg)) {
                                    java.util.List<String> sids = gatherEpgSids(shown.get(idx).length > 6 ? shown.get(idx)[6] : "", retryName);
                                    if (!sids.isEmpty()) probeEpgCandidates(retryName, sids, 0, vidToken, true);
                                } else if (cur == 3 || cur == 4 || cur == 8) {
                                    stvEpg(retryName);
                                    if (panelUp() || (infoBox != null && infoBox.getVisibility() == View.VISIBLE)) showInfo(true);
                                }
                            }
                        }
                    });
                }
            }
        }, "stv-epg-ix");
        th.setPriority(Thread.MIN_PRIORITY);
        th.setDaemon(true);
        th.start();
    }

    /** Guide text (NOW|title|time ... NEXT|...) for an S.TV channel, taken from the IPTV server's EPG or JioTV's in-RAM directory. */

    private static String stvEpg(final String name) {

        if (name == null) return "";

        String c = STV_EPG.get(name);

        if (c != null) {
            if (hasValidEpgBounds(c)) return c;
            STV_EPG.remove(name);
        }

        if (STV_EPG_MISS.contains(name)) {
            String jf = lookupJioEpgByName(name);
            if (jf.length() > 0) return jf;
            return "";
        }

        if (STV_EPG_BUSY.contains(name) || app == null) {
            return lookupJioEpgByName(name);
        }

        if (!stvEpgIxReady) {
            ensureStvEpgIndex(name);
            return lookupJioEpgByName(name);
        }

        java.util.List<String> sids = gatherEpgSids(null, name);

        if (sids.isEmpty()) {

            STV_EPG_MISS.add(name);

            return lookupJioEpgByName(name);

        }

        STV_EPG_BUSY.add(name);

        probeEpgCandidates(name, sids, 0, vidToken, false);

        return lookupJioEpgByName(name);

    }



    private static void showInfo() { showInfo(false); }

    /** The single-tap programme panel is on screen (not fading out). */
    private static boolean panelUp() {
        return tapPanel != null && tapPanel.getVisibility() == View.VISIBLE && tapPanel.getAlpha() > 0.05f;
    }

    /** force = redraw the texts of a panel that is already open (channel changed from inside it), never hide it. */
    private static void showInfo(boolean force) {



        android.util.Log.d("STVTAP", "showInfo ENTER: infoBox=" + (infoBox != null) + " cur=" + cur + " playing=" + playing + " idx=" + idx + " size=" + shown.size() + " iptvBrowse=" + iptvBrowse);



        if (infoBox == null || cur < 3 || !playing || idx < 0 || idx >= shown.size() || (cur == 5 && iptvBrowse)) {



            android.util.Log.d("STVTAP", "showInfo EARLY RETURN");



            return;



        }



        String[] f = shown.get(idx);



        infoName.setText(cleanDisplayTitle(f[1]));



        String nowTitle = "", nowTime = "", nextTitle = "";

        long nowStart = 0, nowStop = 0;



        String epgText = cur == 5 ? ((iptvEpg != null && hasValidEpgBounds(iptvEpg)) ? iptvEpg : lookupJioEpgByName(f[1])) : stvEpg(f[1]);       // S.TV borrows IPTV EPG or JioTV in-RAM directory

        if (epgText.length() > 0) {

            for (String ln : epgText.split("\n")) {

                String[] p = ln.split("\\|", -1);

                if (p.length < 2) continue;

                if (p[0].equals("NOW")) {

                    nowTitle = p[1];

                    if (p.length > 2) nowTime = p[2];

                    if (p.length > 4) {

                        try {

                            nowStart = Long.parseLong(p[3]);

                            nowStop = Long.parseLong(p[4]);

                        } catch (Throwable ignore) {}

                    }

                } else if (p[0].equals("NEXT")) {

                    String timeStr = (p.length > 2 && p[2].length() > 0) ? p[2] + "  ·  " : "";

                    nextTitle = timeStr + p[1];

                }

            }

        }



        final boolean noGuide = nowTitle.length() == 0 && (cur == 4 || cur == 5);
        infoNow.setText(nowTitle);
        infoNow.setVisibility(nowTitle.length() > 0 ? View.VISIBLE : View.GONE);



        if (infoTimeRange != null) {

            if (nowTime.length() > 0) {

                infoTimeRange.setText(nowTime);

                infoTimeRange.setVisibility(View.VISIBLE);

            } else {

                infoTimeRange.setVisibility(View.GONE);

            }

        }



        // Real EPG progress for the 3D neon pipeline + elapsed/remaining timestamp (never fake 50% when no guide exists)

        parseLiveEpgBounds(epgText);

        updateLivePipe();



        if (nextPillBox != null) {

            if (nextTitle.length() > 0) {

                if (infoNextPill != null) infoNextPill.setText(nextTitle);

                nextPillBox.setVisibility(View.VISIBLE);

            } else {

                nextPillBox.setVisibility(View.GONE);

            }

        }



        if (force && panelUp()) {          // already open: keep panel tidy; EPG is shown only when user presses EPG
            if (infoBox != null) { infoBox.setVisibility(View.GONE); }
            syncFav();
            keepPanel();
            return;
        }

        if (!force && tapPanel != null && tapPanel.getVisibility() == View.VISIBLE && tapPanel.getAlpha() > 0.9f) {      // second single tap hides it



            hideInfo();



            return;



        }



        // single tap = programme panel, double tap = channel pills: one at a time. A pinned strip used to stay up UNDER the panel and
        // covered its buttons (nothing in the bottom bar could be tapped), so the panel always takes the strip's place.
        stripPinned = false;
        showOverlay(false);



        if (tapPanel != null) {



            if (audioPill != null) audioPill.setText("Audio · " + (useIm() ? ClaudeImPlayer.getAudioTrackName() : ClaudeVideo.getAudioTrackName()));

            if (ratioPill != null) ratioPill.setText("Ratio · " + (useIm()
                    ? ClaudeImPlayer.RATIO_NAMES[Math.min(ClaudeImPlayer.RATIO_NAMES.length - 1, ClaudeImPlayer.ratio)]
                    : ClaudeVideo.RATIO_NAMES[Math.min(ClaudeVideo.RATIO_NAMES.length - 1, ClaudeVideo.ratio)]));



            tapPanel.bringToFront();



            tapPanel.animate().cancel();



            tapPanel.setAlpha(0f);



            tapPanel.setVisibility(View.VISIBLE);



            tapPanel.animate().alpha(1f).setDuration(180).start();



        }



        syncFav();

        infoBox.bringToFront();



        infoBox.setAlpha(1f);



        infoBox.setVisibility(View.GONE);



        PH.removeCallbacks(PROG);



        PH.post(PROG);



        keepPanel();



    }

    /** Real EPG dialog/sheet opened only when the user presses the EPG button. */
    private static void showChannelEpgDialog(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (shown == null || idx < 0 || idx >= shown.size()) {
            flashHud("No channel selected");
            return;
        }
        String[] f = shown.get(idx);
        String chName = (f != null && f.length > 1) ? cleanDisplayTitle(f[1]) : "Channel";
        String rawName = (f != null && f.length > 1) ? f[1] : "";
        String epgText = "";
        if (cur == 5) {
            if (iptvEpg != null && hasValidEpgBounds(iptvEpg)) epgText = iptvEpg;
            else epgText = lookupJioEpgByName(rawName);
        } else {
            epgText = stvEpg(rawName);
        }

        String nowTitle = "", nowTime = "";
        final java.util.List<String[]> nextRows = new java.util.ArrayList<String[]>();
        // owner 2026-12-11: 3-day guide - merge every XMLTV id that belongs to this channel
        final java.util.List<Object[]> xmlProgs;
        {
            java.util.List<String> sids = gatherEpgSids((f != null && f.length > 6) ? f[6] : "", rawName);
            java.util.LinkedHashSet<String> xmlIds = new java.util.LinkedHashSet<String>();
            for (int i = 0; i < sids.size(); i++) {
                String eid = ClaudeIptv.EPGID.get(sids.get(i));
                if (eid != null && eid.length() > 0) xmlIds.add(eid);
            }
            String nm = cleanDisplayTitle(rawName);
            if (nm.length() > 0) xmlIds.add(nm);
            if (rawName.length() > 0) xmlIds.add(rawName);
            xmlProgs = ClaudeIptv.xmlProgrammes(new java.util.ArrayList<String>(xmlIds));
        }
        if (epgText != null && epgText.length() > 0) {
            for (String ln : epgText.split("\n")) {
                String[] p = ln.split("\\|", -1);
                if (p.length < 2) continue;
                if ("NOW".equals(p[0]) && nowTitle.isEmpty()) {
                    nowTitle = p[1].trim();
                    if (p.length > 2) nowTime = p[2].trim();
                } else if ("NEXT".equals(p[0])) {
                    String nt = p[1].trim();
                    String ntm = p.length > 2 ? p[2].trim() : "";
                    if (!nt.isEmpty()) nextRows.add(new String[] {nt, ntm});
                }
            }
        }

        final android.app.Dialog dlg = new android.app.Dialog(a);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            try { dlg.getWindow().setDimAmount(0.22f); } catch (Throwable ignore) {}
        }
        final float d = a.getResources().getDisplayMetrics().density;
        final LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {0x960b1220, 0x7a162238, 0x880a101d});
        bg.setCornerRadius(22f * d);
        bg.setStroke(Math.max(2, Math.round(1.5f * d)), 0x70ffffff);
        card.setBackground(bg);
        int pad = Math.round(20f * d);
        card.setPadding(pad, pad, pad, pad);

        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleV = text(a, chName + "  \u2022  EPG", 18, 0xffffffff, true);
        titleV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(19f * d));
        titleV.setShadowLayer(6f * d, 0f, 1.5f * d, 0xcc000000);
        titleV.setSingleLine(true);
        titleV.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hdr.addView(titleV, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView closeV = text(a, "\u2715", 16, 0xe6f8fafc, true);
        closeV.setPadding(Math.round(12f * d), Math.round(4f * d), Math.round(4f * d), Math.round(4f * d));
        closeV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        hdr.addView(closeV);
        card.addView(hdr);

        View div = new View(a);
        div.setBackgroundColor(0x38ffffff);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, Math.round(d)));
        dlp.topMargin = Math.round(10f * d);
        dlp.bottomMargin = Math.round(12f * d);
        card.addView(div, dlp);

        final LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body);

        final String fNowTitle = nowTitle, fNowTime = nowTime;
        final Runnable renderEpgBody = new Runnable() {
            @Override public void run() {
                body.removeAllViews();
                if (xmlProgs != null && !xmlProgs.isEmpty()) {
                    long nowSec = System.currentTimeMillis() / 1000L;
                    java.util.Calendar cal = java.util.Calendar.getInstance();
                    int todayY = cal.get(java.util.Calendar.YEAR), todayD = cal.get(java.util.Calendar.DAY_OF_YEAR);
                    java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
                    java.text.SimpleDateFormat dayFmt = new java.text.SimpleDateFormat("EEE, dd MMM", java.util.Locale.getDefault());
                    android.widget.ScrollView sv = new android.widget.ScrollView(a);
                    sv.setVerticalScrollBarEnabled(false);
                    LinearLayout list = new LinearLayout(a);
                    list.setOrientation(LinearLayout.VERTICAL);
                    sv.addView(list, new android.widget.FrameLayout.LayoutParams(-1, -2));
                    String lastDay = "";
                    int rows = 0;
                    for (int i = 0; i < xmlProgs.size() && rows < 320; i++) {
                        Object[] pr = xmlProgs.get(i);
                        if (pr == null || pr.length < 3) continue;
                        long s0 = pr[0] instanceof Long ? (Long) pr[0] : 0L;
                        long e0 = pr[1] instanceof Long ? (Long) pr[1] : 0L;
                        String ttl = pr[2] == null ? "" : pr[2].toString().trim();
                        if (ttl.length() == 0 || e0 <= nowSec - 600) continue;
                        cal.setTimeInMillis(s0 * 1000L);
                        int dy = cal.get(java.util.Calendar.DAY_OF_YEAR), yy = cal.get(java.util.Calendar.YEAR);
                        String dayKey = yy + "-" + dy;
                        if (!dayKey.equals(lastDay)) {
                            lastDay = dayKey;
                            String lbl = (yy == todayY && dy == todayD) ? "TODAY"
                                    : (yy == todayY && dy == todayD + 1) ? "TOMORROW"
                                    : dayFmt.format(cal.getTime()).toUpperCase(java.util.Locale.getDefault());
                            TextView dh = text(a, lbl + "  \u2022  3-DAY GUIDE", 11, 0xff7dd3fc, true);
                            dh.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(11.5f * d));
                            LinearLayout.LayoutParams dhl = new LinearLayout.LayoutParams(-1, -2);
                            dhl.topMargin = rows == 0 ? Math.round(2f * d) : Math.round(14f * d);
                            dhl.bottomMargin = Math.round(4f * d);
                            list.addView(dh, dhl);
                        }
                        boolean liveNow = s0 <= nowSec && e0 > nowSec;
                        LinearLayout row = new LinearLayout(a);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        TextView tvT = text(a, hm.format(cal.getTime()) + " \u2013 " + hm.format(new java.util.Date(e0 * 1000L)), 12,
                                liveNow ? 0xff22d3ee : 0x99cbd5e1, liveNow);
                        tvT.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(12.5f * d));
                        tvT.setTypeface(Typeface.MONOSPACE);
                        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Math.round(118f * d), -2);
                        row.addView(tvT, tl);
                        TextView tvN = text(a, ttl, 14, liveNow ? 0xffffffff : 0xe6e2e8f0, liveNow);
                        tvN.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(14.5f * d));
                        tvN.setSingleLine(true);
                        tvN.setEllipsize(android.text.TextUtils.TruncateAt.END);
                        row.addView(tvN, new LinearLayout.LayoutParams(0, -2, 1f));
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                        rlp.topMargin = Math.round(2.5f * d);
                        rlp.bottomMargin = Math.round(2.5f * d);
                        row.setPadding(Math.round(8f * d), Math.round(4f * d), Math.round(8f * d), Math.round(4f * d));
                        if (liveNow) row.setBackgroundColor(0x2a22d3ee);
                        list.addView(row, rlp);
                        rows++;
                    }
                    body.addView(sv, new LinearLayout.LayoutParams(-1, Math.round(330f * d)));
                    return;
                }
                String nt = fNowTitle, ntm = fNowTime;
                java.util.List<String[]> nx = new java.util.ArrayList<String[]>(nextRows);
                if (nt.isEmpty() && nx.isEmpty() && cur == 5 && iptvEpg != null && iptvEpg.length() > 0) {
                    for (String ln : iptvEpg.split("\n")) {
                        String[] p = ln.split("\\|", -1);
                        if (p.length < 2) continue;
                        if ("NOW".equals(p[0]) && nt.isEmpty()) {
                            nt = p[1].trim();
                            if (p.length > 2) ntm = p[2].trim();
                        } else if ("NEXT".equals(p[0]) || "LATER".equals(p[0])) {
                            String t1 = p[1].trim();
                            String t2 = p.length > 2 ? p[2].trim() : "";
                            if (!t1.isEmpty()) nx.add(new String[] {t1, t2});
                        }
                    }
                }
                if (nt.isEmpty() && nx.isEmpty()) {
                    TextView emptyV = text(a, "No EPG data available for this channel", 14, 0xcce2e8f0, false);
                    emptyV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(15f * d));
                    body.addView(emptyV);
                } else {
                    if (!nt.isEmpty()) {
                        TextView nowTag = text(a, "NOW PLAYING" + (ntm.isEmpty() ? "" : "  \u2022  " + ntm), 12, 0xff38bdf8, true);
                        nowTag.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(12.5f * d));
                        body.addView(nowTag);
                        TextView nowV = text(a, nt, 16, 0xffffffff, true);
                        nowV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(16.5f * d));
                        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
                        nlp.topMargin = Math.round(4f * d);
                        nlp.bottomMargin = Math.round(8f * d);
                        body.addView(nowV, nlp);
                        long totalSec = liveEpgStopSec - liveEpgStartSec;
                        long nowSec = System.currentTimeMillis() / 1000L;
                        if (liveEpgStartSec > 0L && totalSec > 0L && nowSec >= liveEpgStartSec - 5L && nowSec <= liveEpgStopSec + 5L) {
                            ClaudeGlass.ClaudeNeonPipeline bar = new ClaudeGlass.ClaudeNeonPipeline(a);
                            bar.setProgress(Math.max(0f, Math.min(1f, (nowSec - liveEpgStartSec) / (float) totalSec)));
                            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Math.round(10f * d));
                            blp.bottomMargin = Math.round(12f * d);
                            body.addView(bar, blp);
                        }
                    }
                    for (int i = 0; i < Math.min(nx.size(), 4); i++) {
                        String[] nr = nx.get(i);
                        TextView nxTag = text(a, (i == 0 ? "UP NEXT" : "LATER") + (nr[1].isEmpty() ? "" : "  \u2022  " + nr[1]), 12, 0xfffbbf24, true);
                        nxTag.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(12.5f * d));
                        body.addView(nxTag);
                        TextView nxV = text(a, nr[0], 15, 0xe6f1f5f9, false);
                        nxV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.round(15f * d));
                        LinearLayout.LayoutParams xlp = new LinearLayout.LayoutParams(-1, -2);
                        xlp.topMargin = Math.round(3f * d);
                        xlp.bottomMargin = Math.round(8f * d);
                        body.addView(nxV, xlp);
                    }
                }
            }
        };
        renderEpgBody.run();

        if (nowTitle.isEmpty() && nextRows.isEmpty() && cur == 5 && f != null && f.length > 6 && "Live".equals(f[4])) {
            java.util.List<String> sids = gatherEpgSids(f[6], rawName);
            if (!sids.isEmpty()) {
                probeEpgCandidates(rawName, sids, 0, vidToken, true);
                VH.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (dlg.isShowing() && iptvEpg != null && iptvEpg.length() > 0) renderEpgBody.run();
                    }
                }, 1400L);
            }
        }

        int maxW = Math.min(Math.round(460f * d), Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.86f));
        dlg.setContentView(card, new ViewGroup.LayoutParams(maxW, -2));
        dlg.setCanceledOnTouchOutside(true);
        dlg.show();
    }







    /** Two quick taps show / hide the buttons and the channel strip. */



    private static void tapToggle() {



        long t = android.os.SystemClock.uptimeMillis();



        if (t - lastTap < 400) {



            lastTap = 0;



            IH.removeCallbacksAndMessages("tap");



            showOverlay(!overlayOn);



            stripPinned = overlayOn && cur == 5;



            if (overlayOn) {

                if (cur == 5 && stripPinned) {

                    OH.removeCallbacksAndMessages(null);

                } else {

                    hideLater();

                }

            }



        } else {



            lastTap = t;



            IH.removeCallbacksAndMessages("tap");



            IH.postAtTime(new Runnable() {



                @Override public void run() { if (cur >= 3 && playing) showInfo(); }



            }, "tap", android.os.SystemClock.uptimeMillis() + 410);



        }



    }







    /** After a station starts, tuck the controls away; a double tap brings them back. */



    private static boolean stripPinned;



    private static void hideLater() {



        OH.removeCallbacksAndMessages(null);



        if (stripPinned && iptvWheel != null) return;



        OH.postDelayed(new Runnable() {



            @Override public void run() {



                if (layer != null && playing && !(cur == 5 && iptvBrowse) && !(cur == 5 && stripPinned)) showOverlay(false);



            }



        }, 5000);



    }







    private static void showOverlay(boolean on) {
        hideStaleLoading();



        if (cur == 5 && iptvBrowse) on = true;          // the IPTV browse grid always keeps its tabs



        overlayOn = on;



        if (on && !(cur == 5 && iptvBrowse)) hideInfo();



        for (View v : overlay) {



            v.animate().cancel();



            if (on) {



                v.setVisibility(View.VISIBLE);



                v.animate().alpha(1f).setDuration(180).start();



            } else {



                final View vv = v;



                v.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {



                    @Override public void run() { if (!overlayOn) vv.setVisibility(View.GONE); }



                }).start();



            }



        }



        OH.removeCallbacksAndMessages(null);



    }







    private static ImageView ctl(Activity a, int icon, int color, int size, View.OnClickListener l) {



        ImageView v = new ImageView(a);



        v.setImageDrawable(new ClaudeIcon(icon, color));



        int pad = s(a, size) / 4;



        v.setPadding(pad, pad, pad, pad);



        v.setBackground(new ClaudeGloss(color, true, 0));



        v.setElevation(14f);



        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s(a, size), s(a, size));



        lp.leftMargin = s(a, 22);



        lp.rightMargin = s(a, 22);



        v.setLayoutParams(lp);



        v.setOnClickListener(l);



        return v;



    }







    public static String curRadioCat = "All";



    public static final String[] RADIO_CATS = {"All", "Retro Classics", "90s Hits", "Ghazals", "Bhakti", "Bhojpuri", "Hindi Hits", "Punjabi", "English"};







    public static void filterRadio(final Activity a, String catName) {



        curRadioCat = catName;



        shown = new ArrayList<String[]>();



        String lowCat = catName.toLowerCase();



        for (String[] f : all) {



            if (f.length < 2) continue;



            if ("All".equalsIgnoreCase(catName)) {



                shown.add(f);



                continue;



            }



            String n = f[1].toLowerCase();



            String l = f[0].toLowerCase();



            boolean match = false;



            if (lowCat.contains("retro") || lowCat.contains("classic")) {



                match = n.contains("retro") || n.contains("classic") || n.contains("old") || n.contains("purane") || n.contains("evergreen") || n.contains("gold") || n.contains("mukesh") || n.contains("rafi") || n.contains("kishore") || n.contains("lata") || n.contains("saregama");



            } else if (lowCat.contains("90s")) {



                match = n.contains("90s") || n.contains("2000s") || n.contains("dil se") || n.contains("romantic") || n.contains("hits");



            } else if (lowCat.contains("ghazal")) {



                match = n.contains("ghazal") || n.contains("mehdi") || n.contains("jagjit") || n.contains("ghulam") || n.contains("sufi");



            } else if (lowCat.contains("bhakti")) {



                match = n.contains("bhakti") || n.contains("aastha") || n.contains("bhajan") || n.contains("sadhna") || n.contains("katha") || n.contains("peace") || n.contains("shiva") || n.contains("krishna");



            } else if (lowCat.contains("bhojpuri")) {



                match = l.contains("bhojpuri") || n.contains("bhojpuri");



            } else if (lowCat.contains("hindi")) {



                match = l.contains("hindi") || n.contains("mirchi") || n.contains("hungama") || n.contains("bombay") || n.contains("beats") || n.contains("vividh");



            } else if (lowCat.contains("punjabi")) {



                match = l.contains("punjabi") || n.contains("punjabi");



            } else if (lowCat.contains("english")) {



                match = l.contains("english") || n.contains("bbc") || n.contains("capital") || n.contains("london") || n.contains("jazz") || n.contains("rock");



            }



            if (match) shown.add(f);



        }



        if (shown.isEmpty()) {



            for (String[] f : all) shown.add(f);



        }



        updateSharedLogos();



        idx = -1;



        for (int i = 0; i < shown.size(); i++) { String[] si = shown.get(i); if (si != null && si.length > 2 && si[2] != null && si[2].equals(nowUrl)) idx = i; }



        if (bubbles != null) {



            bubbles.removeAllViews();



            int maxBub = Math.min(shown.size(), 60);
            if (iptvWheel != null) {
                int prevSel = (cur == 4 && overlayOn && iptvWheel.n() > 0) ? iptvWheel.selected() : -1;
                iptvWheel.reload();
                if (prevSel >= 0 && !shown.isEmpty()) iptvWheel.setCenter(Math.min(shown.size() - 1, prevSel), false);
            } else for (int i = 0; i < maxBub; i++) bubbles.addView(bubble(a, i));



            if (bubScroll != null) bubScroll.scrollTo(0, 0);
        if (stripPipe != null) stripPipe.invalidate();



        }



    }







    private static void showLang(final Activity a, String l) {



        if (cur == 5) {



            iptvLimit = 60;



            iptvRender(a, true);



            gridShow(a, true);



            return;



        }



        if (cur == 1 || cur == 2) {



            filterRadio(a, curRadioCat);



            return;



        }



        lang = l == null ? "" : l;
        stvFavLoad(a.getApplicationContext());
        final java.util.HashSet<String> favSeen = new java.util.HashSet<String>();

        String wheelKeepUrl = null;
        String wheelKeepName = null;
        if (cur == 4 && overlayOn && iptvWheel != null && shown != null && !shown.isEmpty()) {
            int oldSel = iptvWheel.selected();
            if (oldSel >= 0 && oldSel < shown.size()) {
                String[] oldItem = shown.get(oldSel);
                if (oldItem != null) {
                    if (oldItem.length > 2) wheelKeepUrl = oldItem[2];
                    if (oldItem.length > 1) wheelKeepName = oldItem[1];
                }
            }
        }

        shown = new ArrayList<String[]>();



        for (String[] f : all) {



            if (favView()) {          // S.TV "Favourites": every saved channel, whichever language it is in, each once
                if (f.length < 3 || f[2] == null || !STV_FAVS.contains(f[2]) || !favSeen.add(f[2])) continue;
            } else
            if (lang.length() > 0 && !"All".equalsIgnoreCase(lang) && !lang.equalsIgnoreCase(f[0])) continue;



            if (cat.length() > 0 && !"All".equalsIgnoreCase(cat) && !(f.length > 4 && (cat.equalsIgnoreCase(f[4]) || f[4].toLowerCase(java.util.Locale.US).contains(cat.toLowerCase(java.util.Locale.US))))) continue;



            shown.add(f);



        }

        if (cur == 3 || cur == 4) {
            java.util.Collections.sort(shown, new java.util.Comparator<String[]>() {
                @Override public int compare(String[] a1, String[] a2) {
                    String n1 = a1.length > 1 && a1[1] != null ? a1[1] : "";
                    String n2 = a2.length > 1 && a2[1] != null ? a2[1] : "";
                    int r1 = ClaudeX.unifiedSortRank(n1, a1.length > 4 ? a1[4] : "", a1.length > 0 ? a1[0] : "");
                    int r2 = ClaudeX.unifiedSortRank(n2, a2.length > 4 ? a2[4] : "", a2.length > 0 ? a2[0] : "");
                    if (r1 != r2) return r1 - r2;
                    int g1 = ClaudeX.flagshipPriority(r1 % 10, n1), g2 = ClaudeX.flagshipPriority(r2 % 10, n2);
                    if (g1 != g2) return g1 - g2;
                    return n1.compareToIgnoreCase(n2);
                }
            });
        }

        updateSharedLogos();



        idx = -1;



        for (int i = 0; i < shown.size(); i++) { String[] si = shown.get(i); if (si != null && si.length > 2 && si[2] != null && si[2].equals(nowUrl)) idx = i; }



        if (bubbles != null) {



            bubbles.removeAllViews();



            int maxBub = Math.min(shown.size(), 60);
            if (iptvWheel != null) {
                iptvWheel.reload();
                if (!shown.isEmpty() && (wheelKeepUrl != null || wheelKeepName != null)) {
                    int wheelMatch = -1;
                    if (wheelKeepUrl != null) {
                        for (int i = 0; i < shown.size(); i++) {
                            String[] si = shown.get(i);
                            if (si != null && si.length > 2 && wheelKeepUrl.equals(si[2])) { wheelMatch = i; break; }
                        }
                    }
                    if (wheelMatch < 0 && wheelKeepName != null) {
                        for (int i = 0; i < shown.size(); i++) {
                            String[] si = shown.get(i);
                            if (si != null && si.length > 1 && wheelKeepName.equals(si[1])) { wheelMatch = i; break; }
                        }
                    }
                    if (wheelMatch >= 0) iptvWheel.setCenter(wheelMatch, false);
                }
            } else for (int i = 0; i < maxBub; i++) bubbles.addView(bubble(a, i));



            if (bubScroll != null) bubScroll.scrollTo(0, 0);
        if (stripPipe != null) stripPipe.invalidate();



        }



    }







    private static final java.util.concurrent.ExecutorService LOGOS = new java.util.concurrent.ThreadPoolExecutor(
            8, 8, 30L, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override public boolean offer(Runnable e) { return super.offerFirst(e); }
            });

    private static void prefetchWheelLogos(final Activity a, final int center) {
        if (a == null || shown == null || shown.isEmpty()) return;
        final int n = shown.size();
        final int modeSnap = cur;
        for (int off = -12; off <= 12; off++) {
            final int i = ((center + off) % n + n) % n;
            final String[] f = shown.get(i);
            if (f == null || f.length < 3 || theme.containsKey(f[2])) continue;
            String logo0 = f.length > 3 ? f[3] : "";
            if ((logo0 == null || !logo0.startsWith("http") || sharedLogo(logo0))
                    && (modeSnap == 0 || modeSnap == 1 || modeSnap == 3 || modeSnap == 4 || modeSnap == 8
                    || (modeSnap == 5 && ClaudeIptv.tab != ClaudeIptv.MOVIES && ClaudeIptv.tab != ClaudeIptv.SERIES))) {
                String fl = fallbackLogo(a, f[1]);
                if (fl != null) logo0 = fl;
            }
            final String logo = logo0;
            final boolean wantLocal = (modeSnap == 0 || modeSnap == 1 || modeSnap == 3 || modeSnap == 4 || modeSnap == 8
                    || (modeSnap == 5 && ClaudeIptv.tab != ClaudeIptv.MOVIES && ClaudeIptv.tab != ClaudeIptv.SERIES));
            if (!wantLocal && (logo == null || !logo.startsWith("http") || sharedLogo(logo))) continue;
            LOGOS.execute(new Runnable() {
                @Override public void run() {
                    if (theme.containsKey(f[2])) return;
                    android.graphics.Bitmap raw = wantLocal ? localLogo(a, f[1]) : null;
                    if (raw == null && logo != null && logo.startsWith("http") && !sharedLogo(logo)) {
                        raw = ClaudeX.fetch(logo);
                    }
                    if (raw == null) return;
                    int fill0 = fillOf(raw);
                    android.graphics.Bitmap bm = cleanLogo(raw);
                    int dom = ClaudeX.dominant(bm);
                    Object[] pl = plateFor(raw);
                    int pk = (Integer) pl[1];
                    boolean flat = pk == 2 || pk == 3;
                    boolean darkPlate = pk == 1;
                    int fill = flat ? (Integer) pl[2] : darkPlate ? (Integer) pl[2] : lum(fill0) > 205 ? 0xffeeeef3 : fill0;
                    int[] two = ClaudeX.colors(bm);
                    theme.put(f[2], new Object[] {bm, dom == 0 ? 0xff141724 : dom, fill, two == null ? 0 : two[1]});
                }
            });
        }
    }







    /** A music note / radio mark drawn on a transparent bitmap, for stations without a real logo. */



    private static final android.util.LruCache<String, android.graphics.Bitmap> MUSIC_BMP_CACHE = new android.util.LruCache<String, android.graphics.Bitmap>(128);

    private static android.graphics.Bitmap peekMusicBmp(String name) {
        return MUSIC_BMP_CACHE.get(name == null ? "" : name);
    }

    /** Logo for a radio / music station with no picture: a coloured tile with its initials and a small radio or note mark. */
    private static android.graphics.Bitmap musicBmp(String name) {
        String key = name == null ? "" : name;
        android.graphics.Bitmap cached = MUSIC_BMP_CACHE.get(key);
        if (cached != null) return cached;
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(bm);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int h = (name == null ? 0 : name.hashCode()) & 0x7fffffff;
        float hue = h % 360;
        int c1 = Color.HSVToColor(new float[] {hue, 0.75f, 0.95f}), c2 = Color.HSVToColor(new float[] {(hue + 40) % 360, 0.85f, 0.55f});
        p.setShader(new android.graphics.LinearGradient(0, 0, 256, 256, c1, c2, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRoundRect(new android.graphics.RectF(10, 10, 246, 246), 44, 44, p);
        p.setShader(null);
        String t = "";
        for (String w : (name == null ? "" : name.replaceAll("[^\\p{L}\\p{N} ]", " ")).trim().split("\\s+")) {
            if (w.length() > 0 && t.length() < 2) t += Character.toUpperCase(w.charAt(0));
        }
        if (t.length() == 0) t = "FM";
        p.setColor(Color.WHITE);
        p.setTextAlign(android.graphics.Paint.Align.CENTER);
        p.setTypeface(android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD));
        p.setTextSize(t.length() > 1 ? 104 : 120);
        p.setShadowLayer(8f, 0f, 4f, 0x88000000);
        cv.drawText(t, 128, 142, p);
        p.setShadowLayer(0, 0, 0, 0);
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        p.setStrokeWidth(9f);
        p.setColor(0xccffffff);
        if ((h & 1) == 0) {
            for (int i = 1; i <= 2; i++) {
                float r = 14 + i * 14;
                cv.drawArc(new android.graphics.RectF(128 - r, 205 - r, 128 + r, 205 + r), 215, 110, false, p);
            }
            p.setStyle(android.graphics.Paint.Style.FILL);
            cv.drawCircle(128, 205, 7, p);
        } else {
            p.setStyle(android.graphics.Paint.Style.FILL);
            cv.drawCircle(116, 214, 12, p);
            cv.drawRect(125, 176, 133, 214, p);
            cv.drawRect(125, 176, 156, 186, p);
        }
        MUSIC_BMP_CACHE.put(key, bm);
        return bm;
    }







    private static final java.util.Set<String> SHARED_URLS = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());







    private static void updateSharedLogos() {



        SHARED_URLS.clear();



        if (cur != 1 && cur != 2 && cur != 5) return;



        java.util.Map<String, Integer> counts = new java.util.HashMap<String, Integer>();



        for (String[] f : shown) {



            if (f.length > 3 && f[3] != null && f[3].startsWith("http")) {



                Integer cnt = counts.get(f[3]);



                counts.put(f[3], cnt == null ? 1 : cnt + 1);



            }



        }



        for (java.util.Map.Entry<String, Integer> e : counts.entrySet()) {



            if (e.getValue() > 2) SHARED_URLS.add(e.getKey());



        }



    }







    private static boolean sharedLogo(String url) {



        if (url == null || (cur != 1 && cur != 2 && cur != 5)) return false;



        return SHARED_URLS.contains(url);



    }







    private static final android.util.LruCache<String, android.graphics.Bitmap> WORDMARK_CACHE = new android.util.LruCache<String, android.graphics.Bitmap>(128);

    private static android.graphics.Bitmap peekWordmarkBmp(String name) {
        if (name == null || name.length() == 0) name = "TV";
        return WORDMARK_CACHE.get(name);
    }







    /** A logo-like badge made from the channel name (up to 3 lines, auto-sized), for channels no logo can be found for. */



    static android.graphics.Bitmap wordmarkBmp(String name) {



        if (name == null || name.length() == 0) name = "TV";



        android.graphics.Bitmap cached = WORDMARK_CACHE.get(name);



        if (cached != null) return cached;



        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888);



        try {



            String clean = cleanName(name).replaceAll("(?i)\\b(hd|fhd|uhd|4k|sd)\\b", " ").replaceAll("[()\\[\\]]", " ").trim().toUpperCase();



            String[] ws = clean.split("\\s+");



            java.util.ArrayList<String> lines = new java.util.ArrayList<String>();



            String curL = "";



            for (String w : ws) {



                if (w.length() == 0) continue;



                if (curL.length() > 0 && curL.length() + 1 + w.length() > 9 && lines.size() < 2) {



                    lines.add(curL);



                    curL = w;



                } else {



                    curL = curL.length() == 0 ? w : curL + " " + w;



                }



            }



            if (curL.length() > 0) lines.add(curL);



            if (lines.isEmpty()) lines.add("TV");



            while (lines.size() > 3) lines.remove(lines.size() - 1);



            android.graphics.Canvas cv = new android.graphics.Canvas(bm);



            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);



            p.setColor(Color.WHITE);



            p.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));



            p.setTextAlign(android.graphics.Paint.Align.CENTER);



            p.setShadowLayer(5f, 0f, 3f, 0x99000000);



            float size = 70f;



            for (String l : lines) {



                p.setTextSize(size);



                float wd = p.measureText(l);



                if (wd > 190f) size = size * 190f / wd;



            }



            if (lines.size() == 3) size = Math.min(size, 46f);



            p.setTextSize(size);



            float lh = size * 1.12f;



            float y0 = 128f - lh * (lines.size() - 1) / 2f + size * 0.35f;



            for (int i = 0; i < lines.size(); i++) cv.drawText(lines.get(i), 128f, y0 + i * lh, p);



        } catch (Throwable ignore) {



        }



        WORDMARK_CACHE.put(name, bm);



        return bm;



    }







    private static final android.util.LruCache<String, android.graphics.Bitmap> INITIALS_BMP_CACHE = new android.util.LruCache<String, android.graphics.Bitmap>(128);

    private static android.graphics.Bitmap peekInitialsBmp(String name) {
        return INITIALS_BMP_CACHE.get(name == null ? "" : name);
    }

    private static android.graphics.Bitmap initialsBmp(String name) {

        String key = name == null ? "" : name;

        android.graphics.Bitmap cached = INITIALS_BMP_CACHE.get(key);

        if (cached != null) return cached;

        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888);



        android.graphics.Canvas cv = new android.graphics.Canvas(bm);



        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);



        p.setColor(Color.WHITE);



        p.setTypeface(Typeface.DEFAULT_BOLD);



        p.setTextSize(120f);



        p.setTextAlign(android.graphics.Paint.Align.CENTER);



        p.setShadowLayer(6f, 0f, 3f, 0x99000000);



        cv.drawText(initials(name), 128, 128 + 42, p);



        INITIALS_BMP_CACHE.put(key, bm);

        return bm;



    }







    private static int fillOf(android.graphics.Bitmap bm) {



        try {



            Object r = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar").getMethod("edge", android.graphics.Bitmap.class).invoke(null, bm);



            int c = (Integer) r;



            return c == 0 ? 0xffeeeef3 : (0xff000000 | c);



        } catch (Throwable e) {



            return 0xffeeeef3;



        }



    }







    private static boolean hasOpaqueWhiteBorder(android.graphics.Bitmap bm) {



        try {



            int w = bm.getWidth(), h = bm.getHeight();



            if (w < 8 || h < 8) return false;



            int total = 0, whiteBorder = 0;



            for (int x = 0; x < w; x += Math.max(1, w / 20)) {



                int c1 = bm.getPixel(x, 0), c2 = bm.getPixel(x, h - 1);



                total += 2;



                if (((c1 >>> 24) > 200) && (((c1 >> 16) & 255) > 215) && (((c1 >> 8) & 255) > 215) && ((c1 & 255) > 215)) whiteBorder++;



                if (((c2 >>> 24) > 200) && (((c2 >> 16) & 255) > 215) && (((c2 >> 8) & 255) > 215) && ((c2 & 255) > 215)) whiteBorder++;



            }



            for (int y = 0; y < h; y += Math.max(1, h / 20)) {



                int c1 = bm.getPixel(0, y), c2 = bm.getPixel(w - 1, y);



                total += 2;



                if (((c1 >>> 24) > 200) && (((c1 >> 16) & 255) > 215) && (((c1 >> 8) & 255) > 215) && ((c1 & 255) > 215)) whiteBorder++;



                if (((c2 >>> 24) > 200) && (((c2 >> 16) & 255) > 215) && (((c2 >> 8) & 255) > 215) && ((c2 & 255) > 215)) whiteBorder++;



            }



            return total > 0 && ((whiteBorder * 100) / total) >= 65;



        } catch (Throwable e) {



            return false;



        }



    }







    /** Makes the white (or near-white) background of a logo transparent, starting from the borders, so the logo sits straight on a coloured circle. */



    private static android.graphics.Bitmap whiteToAlpha(android.graphics.Bitmap src) {



        if (!hasOpaqueWhiteBorder(src)) return src;



        try {



            int w = src.getWidth(), h = src.getHeight();



            if (w < 8 || h < 8) return src;



            android.graphics.Bitmap bm = src.copy(android.graphics.Bitmap.Config.ARGB_8888, true);



            int[] px = new int[w * h];



            bm.getPixels(px, 0, w, 0, 0, w, h);



            boolean[] seen = new boolean[w * h];



            java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<Integer>();



            for (int x = 0; x < w; x++) {



                q.add(x);



                q.add((h - 1) * w + x);



            }



            for (int y = 0; y < h; y++) {



                q.add(y * w);



                q.add(y * w + w - 1);



            }



            while (!q.isEmpty()) {



                int k = q.poll();



                if (seen[k]) continue;



                int c = px[k];



                int al = (c >>> 24) & 255;



                boolean light = al < 40 || (((c >> 16) & 255) > 228 && ((c >> 8) & 255) > 228 && (c & 255) > 228);



                if (!light) continue;



                seen[k] = true;



                px[k] = 0;



                int x = k % w, y = k / w;



                if (x > 0 && !seen[k - 1]) q.add(k - 1);



                if (x < w - 1 && !seen[k + 1]) q.add(k + 1);



                if (y > 0 && !seen[k - w]) q.add(k - w);



                if (y < h - 1 && !seen[k + w]) q.add(k + w);



            }



            bm.setPixels(px, 0, w, 0, 0, w, h);



            return bm;



        } catch (Throwable e) {



            return src;



        }



    }







    private static final class BubbleState {
        ImageView ci;
        GradientDrawable bubFocus;
        GradientDrawable tapGlow;
        int csz;
        int initPad;
        volatile long seq;
        volatile String url = "";
        int idx;
        String[] item;
    }

    private static final java.util.WeakHashMap<View, BubbleState> BUBBLE_STATES = new java.util.WeakHashMap<View, BubbleState>();

    private static View bubble(final Activity a, final int i) {

        LinearLayout b = new LinearLayout(a);

        b.setOrientation(LinearLayout.VERTICAL);

        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setClipChildren(false);
        b.setClipToPadding(false);

        final int pal = 0xff141724;          // every section: the same dark frame as an IPTV channel

        final int csz = wheelTilePx(a);

        final int mg = (cur == 5) ? s(a, 9) : s(a, 8);

        final ImageView ci = new ImageView(a);

        ci.setScaleType(ImageView.ScaleType.FIT_CENTER);

        int initPad = Math.round(csz * 0.085f);

        ci.setPadding(initPad, initPad, initPad, initPad);

        ci.setBackground(new ClaudeCornerFrame(pal, csz * 0.22f, false));

        ci.setClipToOutline(true);

        ci.setElevation(14f);

        ci.setTag("c");

        // Pill container with rounded corners matching the image (no square corners showing)
        android.widget.FrameLayout pillContainer = new android.widget.FrameLayout(a);
        pillContainer.setClipChildren(false);
        pillContainer.setClipToPadding(false);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            pillContainer.setClipToOutline(true);
            pillContainer.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), csz * 0.22f);
                }
            });
        }
        pillContainer.setBackground(new ClaudeCornerFrame(pal, csz * 0.22f, false));
        pillContainer.addView(ci, new android.widget.FrameLayout.LayoutParams(csz, csz));

        // Shine overlay for polish
        android.view.View shine = new android.view.View(a);
        shine.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x33ffffff, 0x00ffffff, 0x33ffffff}));
        shine.setClickable(false);
        shine.setFocusable(false);
        shine.setLayoutParams(new android.widget.FrameLayout.LayoutParams(csz, csz));
        pillContainer.addView(shine);

        b.addView(pillContainer, new LinearLayout.LayoutParams(csz, csz));

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);

        bp.leftMargin = mg;

        bp.rightMargin = mg;

        b.setLayoutParams(bp);

        b.setFocusable(true);
        b.setClickable(true);
        final float dens = a.getResources().getDisplayMetrics().density;
        final GradientDrawable bubFocus = new GradientDrawable();
        bubFocus.setCornerRadius(csz * 0.22f);
        bubFocus.setColor(0x28ffffff);
        bubFocus.setStroke(Math.max(3, Math.round(3 * dens)), 0xfffacc15);

        final BubbleState st = new BubbleState();
        st.ci = ci;
        st.bubFocus = bubFocus;
        st.csz = csz;
        st.initPad = initPad;
        BUBBLE_STATES.put(b, st);

        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(150).start();
                    ci.setBackground(bubFocus);
                    ci.setElevation(28f);
                    if (bubScroll != null) {
                        int[] bPos = new int[2];
                        v.getLocationInWindow(bPos);
                        int[] sPos = new int[2];
                        bubScroll.getLocationInWindow(sPos);
                        int relX = bPos[0] - sPos[0];
                        if (relX < 100 || relX + v.getWidth() > bubScroll.getWidth() - 100) {
                            bubScroll.smoothScrollBy(relX - (bubScroll.getWidth() - v.getWidth()) / 2, 0);
                        }
                    }
                } else {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150).start();
                    if (ci.getBackground() instanceof ClaudeCornerFrame) {
                        ((ClaudeCornerFrame) ci.getBackground()).setBaseColor(pal);
                    } else {
                        ci.setBackground(new ClaudeCornerFrame(pal, csz * 0.22f, false));
                    }
                    ci.setElevation(14f);
                }
            }
        });

        b.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_UP && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    playShown(a, st.idx, 0, 0);
                    return true;
                }
                return false;
            }
        });

        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(final View v) {
                final String[] cf = st.item;
                final int ciIdx = st.idx;
                if (cf == null) return;
                v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(80).withEndAction(new Runnable() {
                    @Override public void run() { v.animate().scaleX(1f).scaleY(1f).setDuration(120).start(); }
                }).start();
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    if (st.tapGlow == null) {
                        st.tapGlow = new GradientDrawable();
                        st.tapGlow.setShape(GradientDrawable.RECTANGLE);
                        st.tapGlow.setColor(0x00000000);
                        st.tapGlow.setCornerRadius(csz * 0.22f);
                        st.tapGlow.setStroke(Math.max(2, Math.round(2f * dens)), 0xff22d3ee);
                    }
                    ci.setForeground(st.tapGlow);
                }
                showTuneSelection(cf[1], cf[2]);
                playShown(a, ciIdx, 0, 0);
            }
        });

        if (cur == 5 || cur == 3 || cur == 4) {          // long press on a pill = Fav (IPTV: the IPTV list, S.TV: its own saved list)
            b.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    final String[] cf = st.item;
                    if (cf == null) return false;
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    boolean on = cur == 5 ? ClaudeIptv.toggleFav(a, cf) : stvFavToggle(a.getApplicationContext(), cf[2]);
                    syncFav();
                    Toast.makeText(a, cf[1] + (on ? " added to Favourites" : " removed from Favourites"), Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
        }

        bindBubble(a, b, i);
        return b;
    }

    private static void bindBubble(final Activity a, final View view, final int i) {
        if (view == null || shown == null || i < 0 || i >= shown.size()) return;
        final BubbleState st = BUBBLE_STATES.get(view);
        if (st == null) return;

        final String[] f = shown.get(i);
        final int pal = 0xff141724;
        final int csz = st.csz;
        final ImageView ci = st.ci;
        final long reqId = ++st.seq;
        st.url = f[2];
        st.idx = i;
        st.item = f;
        view.setTag(f[2]);

        view.animate().cancel();
        view.setScaleX(1f);
        view.setScaleY(1f);
        if (android.os.Build.VERSION.SDK_INT >= 23) ci.setForeground(null);

        Object[] cachedTheme = theme.get(f[2]);
        if (cachedTheme != null && cachedTheme.length > 2 && cachedTheme[0] instanceof android.graphics.Bitmap) {
            final android.graphics.Bitmap cbm = (android.graphics.Bitmap) cachedTheme[0];
            final int cfill = (Integer) cachedTheme[2];
            ci.setImageBitmap(cbm);
            boolean isMovieOrSeries = cur == 5 && (ClaudeIptv.tab == ClaudeIptv.MOVIES || ClaudeIptv.tab == ClaudeIptv.SERIES);
            if (isMovieOrSeries) {
                ci.setPadding(0, 0, 0, 0);
                ci.setScaleType(ImageView.ScaleType.CENTER_CROP);
            } else {
                ci.setPadding(st.initPad, st.initPad, st.initPad, st.initPad);
                ci.setScaleType(ImageView.ScaleType.FIT_CENTER);
            }
            if (ci.getBackground() instanceof ClaudeCornerFrame) {
                ((ClaudeCornerFrame) ci.getBackground()).setBaseColor(cfill);
            } else {
                ci.setBackground(new ClaudeCornerFrame(cfill, csz * 0.22f, false));
            }
            if (cur == 5 || cur == 4 || cur == 3 || cur == 8) iptvPill(ci, cbm, pal);
            else ClaudeX.tint(ci, cbm, cfill);
            return;
        }

        ci.setPadding(st.initPad, st.initPad, st.initPad, st.initPad);
        ci.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (ci.getBackground() instanceof ClaudeCornerFrame) {
            ((ClaudeCornerFrame) ci.getBackground()).setBaseColor(pal);
        } else {
            ci.setBackground(new ClaudeCornerFrame(pal, csz * 0.22f, false));
        }

        final android.graphics.Bitmap ph = (cur == 1 || cur == 2)
                ? musicBmp(f[1])
                : cur == 5 ? peekWordmarkBmp(f[1]) : peekInitialsBmp(f[1]);
        ci.setImageBitmap(ph);
        ClaudeX.tint(ci, null, pal);

        String logo0 = f.length > 3 ? f[3] : "";
        if ((logo0 == null || !logo0.startsWith("http") || sharedLogo(logo0)) && (cur == 0 || cur == 1 || cur == 3 || cur == 4 || cur == 8 || (cur == 5 && ClaudeIptv.tab != ClaudeIptv.MOVIES && ClaudeIptv.tab != ClaudeIptv.SERIES))) {
            String fl = fallbackLogo(a, f[1]);
            if (fl != null) logo0 = fl;
        }
        final String logo = logo0;
        final boolean wantLocal = (cur == 0 || cur == 1 || cur == 3 || cur == 4 || cur == 8 || (cur == 5 && ClaudeIptv.tab != ClaudeIptv.MOVIES && ClaudeIptv.tab != ClaudeIptv.SERIES));
        final boolean needPh = (ph == null);
        final boolean needLogo = wantLocal || (logo != null && logo.startsWith("http") && !sharedLogo(logo));

        if (needPh || needLogo) {
            final int modeSnap = cur;
            LOGOS.execute(new Runnable() {
                @Override public void run() {
                    if (st.seq != reqId || !f[2].equals(st.url)) return;
                    if (needPh && !needLogo) {
                        final android.graphics.Bitmap phBm = (modeSnap == 1 || modeSnap == 2)
                                ? musicBmp(f[1])
                                : modeSnap == 5 ? wordmarkBmp(f[1]) : initialsBmp(f[1]);
                        if (st.seq != reqId || !f[2].equals(st.url)) return;
                        ci.post(new Runnable() {
                            @Override public void run() {
                                if (st.seq != reqId || !f[2].equals(view.getTag())) return;
                                ci.setImageBitmap(phBm);
                            }
                        });
                        return;
                    }
                    android.graphics.Bitmap raw = wantLocal ? localLogo(a, f[1]) : null;
                    if (st.seq != reqId || !f[2].equals(st.url)) return;
                    if (raw == null && needPh) {
                        final android.graphics.Bitmap phBm = (modeSnap == 1 || modeSnap == 2)
                                ? musicBmp(f[1])
                                : modeSnap == 5 ? wordmarkBmp(f[1]) : initialsBmp(f[1]);
                        if (st.seq != reqId || !f[2].equals(st.url)) return;
                        ci.post(new Runnable() {
                            @Override public void run() {
                                if (st.seq != reqId || !f[2].equals(view.getTag())) return;
                                if (ci.getDrawable() == null) ci.setImageBitmap(phBm);
                            }
                        });
                    }
                    if (raw == null && logo != null && logo.startsWith("http") && !sharedLogo(logo)) {
                        raw = ClaudeX.fetch(logo);
                    }
                    if (st.seq != reqId || !f[2].equals(st.url) || raw == null) return;

                    int fill0 = fillOf(raw);
                    final android.graphics.Bitmap bm = cleanLogo(raw);      // preserve real broadcaster logos intact
                    if (st.seq != reqId || !f[2].equals(st.url)) return;
                    int dom = ClaudeX.dominant(bm);
                    Object[] pl = plateFor(raw);
                    final int pk = (Integer) pl[1];
                    final boolean flat = pk == 2 || pk == 3;
                    final boolean darkPlate = pk == 1;                   // logo with its own coloured square: circle gets exactly that colour
                    final int fill = flat ? (Integer) pl[2] : darkPlate ? (Integer) pl[2] : lum(fill0) > 205 ? 0xffeeeef3 : fill0;
                    int[] two = ClaudeX.colors(bm);
                    theme.put(f[2], new Object[] {bm, dom == 0 ? pal : dom, fill, two == null ? 0 : two[1]});
                    if (st.seq != reqId || !f[2].equals(st.url)) return;

                    ci.post(new Runnable() {
                        @Override public void run() {
                            if (st.seq != reqId || !f[2].equals(view.getTag())) return;
                            ci.setImageBitmap(bm);
                            boolean isMovieOrSeries = cur == 5 && (ClaudeIptv.tab == ClaudeIptv.MOVIES || ClaudeIptv.tab == ClaudeIptv.SERIES);
                            if (isMovieOrSeries) {
                                ci.setPadding(0, 0, 0, 0);
                                ci.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            } else {
                                int pad = Math.round(csz * 0.085f);
                                ci.setPadding(pad, pad, pad, pad);
                                ci.setScaleType(ImageView.ScaleType.FIT_CENTER);
                            }
                            if (ci.getBackground() instanceof ClaudeCornerFrame) {
                                ((ClaudeCornerFrame) ci.getBackground()).setBaseColor(fill);
                            } else {
                                ci.setBackground(new ClaudeCornerFrame(fill, csz * 0.22f, false));
                            }
                            if (cur == 5 || cur == 4 || cur == 3 || cur == 8) iptvPill(ci, bm, pal);
                            else ClaudeX.tint(ci, bm, fill);
                            view.invalidate();
                            if (playing && f[2].equals(nowUrl)) refresh();
                        }
                    });
                }
            });
        }
    }







    // language filter API used by the Settings panel



    public static List<String> langNames() { return languages(); }



    public static int langCount(String l) { return count(l); }



    public static String curLang() { return lang; }



    public static void pickLang(Activity a, String l) {



        cat = "";



        if (layer != null) showLang(a, l);



    }







    /** Categories (News, Sports, Movies ...) of the current language, with counts, in a fixed friendly order. */



    public static List<String> catNames() {



        List<String> out = new ArrayList<String>();



        if (all.isEmpty() || all.get(0).length < 5) return out;



        java.util.Map<String, Integer> n = new java.util.LinkedHashMap<String, Integer>();



        for (String[] f : all) {



            if (!f[0].equals(lang) || f.length < 5) continue;



            n.put(f[4], n.containsKey(f[4]) ? n.get(f[4]) + 1 : 1);



        }



        String[] order = {"Live FM Radio", "Bhakti & Devotional", "Ghazals & Sufi", "Retro Classics (60s-70s)", "90s Bollywood Hits", "2000s-2010s Hits", "New Releases & Top Charts", "Gym & Workout Energy", "Remix, Party & EDM", "News", "Music", "Entertainment", "Movies", "Sports", "Kids", "Religious", "Business", "Documentary", "Lifestyle", "Culture", "Other"};



        for (String o : order) if (n.containsKey(o)) out.add(o);



        for (String k : n.keySet()) if (!out.contains(k)) out.add(k);



        return out;



    }







    public static int catCount(String c) {



        int n = 0;



        for (String[] f : all) if (f[0].equals(lang) && (c.length() == 0 || (f.length > 4 && f[4].equals(c)))) n++;



        return n;



    }







    public static String curCat() { return cat; }







    public static void pickCat(Activity a, String c) {



        cat = c == null ? "" : c;



        if (layer != null) showLang(a, lang);



    }







    private static String initials(String n) {



        StringBuilder sb = new StringBuilder();



        for (String w : n.replaceAll("[^\\p{L}\\p{N} ]", " ").trim().split("\\s+")) {



            if (w.isEmpty()) continue;



            sb.append(Character.toUpperCase(w.charAt(0)));



            if (sb.length() >= 2) break;



        }



        return sb.length() == 0 ? "♪" : sb.toString();



    }







    // ----------------------------------------------------------------- playback



    private static final java.util.concurrent.ExecutorService LOCK_EXEC = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Wake/Wi-Fi locks are binder calls that blocked the UI thread for 2s on this TV: run them in order on one worker thread. */
    private static void locks(final Context c, final boolean on) {
        try {
            LOCK_EXEC.execute(new Runnable() {
                @Override public void run() { locksNow(c, on); }
            });
        } catch (Throwable t) {
            locksNow(c, on);
        }
    }

    private static synchronized void locksNow(Context c, boolean on) {



        try {



            if (on) {



                if (wake == null) {



                    android.os.PowerManager pm = (android.os.PowerManager) c.getApplicationContext().getSystemService(Context.POWER_SERVICE);



                    wake = pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "stv:radio");



                    wake.setReferenceCounted(false);



                }



                if (!wake.isHeld()) wake.acquire();



                if (wifi == null) {



                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);



                    wifi = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "stv:radio");



                    wifi.setReferenceCounted(false);



                }



                if (!wifi.isHeld()) wifi.acquire();



            } else {



                if (wake != null && wake.isHeld() && !isAnyAudioActive()) wake.release();



                if (wifi != null && wifi.isHeld() && !isAnyAudioActive()) wifi.release();



            }



        } catch (Throwable ignore) {



        }



    }







    private static final Handler VH = new Handler(Looper.getMainLooper());
    private static final AudioManager.OnAudioFocusChangeListener STV_AF_NOOP = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int focusChange) {}
    };

    public static void stopAllBackgroundMedia(int keepMode) {
        VH.removeCallbacksAndMessages(null);
        try { ClaudeYtWeb.releaseBgMusic(); } catch (Throwable ignore) {}
        try { ClaudeOtt.stop(); } catch (Throwable ignore) {}
        try { ClaudeOnlineMusic.stop(); } catch (Throwable ignore) {}
        try { ClaudeOfflineMusic.stop(); } catch (Throwable ignore) {}
        try { ClaudeOfflineVideo.stop(); } catch (Throwable ignore) {}
        try { ClaudeCinema.stop(); } catch (Throwable ignore) {}
        try { ClaudeAudioService.stop(); } catch (Throwable ignore) {}
        try { ClaudeYtWeb.stopPlayback(); } catch (Throwable ignore) {}
        try { ClaudeYtNative.stopPlayback(); } catch (Throwable ignore) {}
        try { pauseAllTv(); } catch (Throwable ignore) {}
        if (keepMode != 4 && keepMode != 3) {
            try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
        }
        if (keepMode != 5) {
            try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        }
    }

    /** MediaPlayer.stop()/release() on a network stream can block for seconds: never on the UI thread. */
    private static void dropMpAsync(final MediaPlayer o) {
        if (o == null) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try { o.reset(); o.release(); } catch (Throwable ignore) {}
            }
        }).start();
    }

    public static void stopAudio() {



        playing = paused = ready = false;



        nowUrl = "";



        vidToken++;

        VH.removeCallbacksAndMessages(null);



        clearTuneSelection();

        ClaudeVideo.stop();
        rescueVideoMode = false;
        restoreVideoPreferredEngine();
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        try { ClaudeOtt.stop(); } catch (Throwable ignore) {}
        try { ClaudeOnlineMusic.stop(); } catch (Throwable ignore) {}
        try { ClaudeOfflineMusic.stop(); } catch (Throwable ignore) {}
        try { ClaudeOfflineVideo.stop(); } catch (Throwable ignore) {}
        try { ClaudeCinema.stop(); } catch (Throwable ignore) {}
        try { ClaudeAudioService.stop(); } catch (Throwable ignore) {}
        try { ClaudeYtWeb.releaseBgMusic(); } catch (Throwable ignore) {}
        try { ClaudeYtWeb.stopPlayback(); } catch (Throwable ignore) {}
        try { ClaudeYtNative.stopPlayback(); } catch (Throwable ignore) {}
        try { pauseAllTv(); } catch (Throwable ignore) {}



        final MediaPlayer oldMp = mp;



        mp = null;



        if (oldMp != null) {



            new Thread(new Runnable() {



                @Override public void run() {



                    try {



                        oldMp.reset();



                        oldMp.release();



                    } catch (Throwable ignore) {}



                }



            }).start();



        }



        locks(null, false);
        try {
            if (app != null) {
                AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    am.abandonAudioFocus(AUDIO_FOCUS_LISTENER);
                    am.abandonAudioFocus(STV_AF_NOOP);
                }
            }
        } catch (Throwable ignore) {}

        if (app != null) ClaudeAudioService.sync(app);



    }







    private static boolean swallowSearchBackUp;
    private static boolean swallowTabsBackUp;
    private static boolean swallowWheelBackUp;

    public static boolean onRemoteKey(Activity a, KeyEvent e) {
        if (cur == 0) return !ClaudeX.onLoginScreen(a) && ClaudeX.handleJioRemoteKey(a, e);
        if (layer == null) return false;
        if (cur == 9) return e.getKeyCode() != KeyEvent.KEYCODE_BACK && ClaudeOfflineMusic.handleKey(a, e);
        if (cur == 10) return e.getKeyCode() != KeyEvent.KEYCODE_BACK && ClaudeOfflineVideo.handleKey(a, e);
        if (cur == 7) return false;
        if (cur == 8) return ClaudeCinema.handleKey(a, e);
        if (cur == 11) return e.getKeyCode() != KeyEvent.KEYCODE_BACK && ClaudeOtt.handleKey(e);
        if (cur == 12) return e.getKeyCode() != KeyEvent.KEYCODE_BACK && ClaudeOnlineMusic.handleKey(e);

        int k = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN) android.util.Log.d("STVKEY", "k=" + k + " cur=" + cur + " overlayOn=" + overlayOn + " panelUp=" + panelUp() + " browse=" + iptvBrowse + " set=" + ClaudeSet.showing());

        // TV remote (owner 2026-11-30): the glass control bar works with the D-pad
        if (mxLockOverlay != null) {                          // screen lock: every key is swallowed; hold OK for 1 s (or press Back) to unlock
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) IH.postAtTime(new Runnable() { @Override public void run() { mxUnlock(a); } }, "mxlock", android.os.SystemClock.uptimeMillis() + 1000);
                else if (e.getAction() == KeyEvent.ACTION_UP) IH.removeCallbacksAndMessages("mxlock");
            } else if (k == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) mxUnlock(a);
            return true;
        }

        // Open ClaudeSet on MENU/SETTINGS ACTION_UP (swallowing ACTION_DOWN) so slow TV layout never causes ACTION_UP to trip !justOpened() and auto-close.
        if ((k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_SETTINGS) && !ClaudeSet.showing() && !ClaudeForm.showing()) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
                if (panelUp()) hideInfo();
                if (cur == 5 && tabsFocused) {
                    tabsFocused = false;
                    tabsPaint();
                }
                OH.removeCallbacksAndMessages(null);
                ClaudeSet.section = (cur == 5) ? "IPTV" : (cur == 3 || cur == 4) ? "STV" : (cur == 1 || cur == 2) ? "RADIO" : cur == 0 ? "JIO" : "";
                ClaudeSet.show(a);
            }
            return true;
        }

        if ((cur == 5 || cur == 3 || cur == 4) && !(cur == 5 && iptvBrowse) && panelUp() && !ClaudeSet.showing()) {
            if (mxBarKey(a, e, k)) return true;
        }
        if ((cur == 5 || cur == 3 || cur == 4) && !(cur == 5 && iptvBrowse) && !ClaudeSet.showing() && !panelUp()) {
            if (k == KeyEvent.KEYCODE_BACK) {
                if (ClaudeForm.showing() || ClaudeSet.showing()) return false;
                if (((cur == 4 || cur == 3) && overlayOn)
                        || (cur == 5 && !iptvBrowse && overlayOn && reallyVisible(iptvWheel) && stripPinned)) {
                    if (e.getAction() == KeyEvent.ACTION_DOWN) swallowWheelBackUp = true;
                    else if (e.getAction() == KeyEvent.ACTION_UP) { swallowWheelBackUp = false; iptvStripShow(false); }
                    return true;
                }
                if (swallowWheelBackUp) {
                    if (e.getAction() == KeyEvent.ACTION_UP) swallowWheelBackUp = false;
                    return true;
                }
            }
            if (iptvWheel != null && (cur == 5 || cur == 4 || cur == 1 || cur == 2) && wheelKey(a, e, k)) return true;
        }

        if (cur == 5 && (orbSearchOpen || (swallowSearchBackUp && e.getAction() == KeyEvent.ACTION_UP)) && k == KeyEvent.KEYCODE_BACK) {      // A16: Back folds the search pill back into the Search orb
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                swallowSearchBackUp = true;
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                swallowSearchBackUp = false;
                searchCollapse(a);
                tabsKeepAt = 6;
                tabsKeepTill = android.os.SystemClock.uptimeMillis() + 2000;
                tabsFocused = true;
                tabsAt = 6;
                tabsPaint();
            }
            return true;
        }

        if (cur == 5 && android.os.SystemClock.uptimeMillis() - lastSearchGoAt < 1200 && (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_DPAD_CENTER)) return true;
        if (cur == 5 && orbSearchOpen && tabEdit != null && tabEdit.hasFocus()) {      // typing in the search field: its keys never reach the grid (Enter used to play the tile under the cursor)
            if (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_DPAD_CENTER) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) searchGo(a);
                return true;
            }
            return false;
        }

        if (cur == 5 && tabsFocused && iptvBrowse && !ClaudeSet.showing()) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (k == KeyEvent.KEYCODE_DPAD_UP) {
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (gridScroll != null && gridScroll.count() > 0) {
                        tabsFocus(a, false);
                        gridScroll.setCursor(0);
                    }
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { tabsMove(a, -1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { tabsMove(a, 1); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) { tabsOpen(a); return true; }
                if (k == KeyEvent.KEYCODE_BACK) return true;
                return true;
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                if (k == KeyEvent.KEYCODE_BACK) {
                    if (swallowTabsBackUp) { swallowTabsBackUp = false; return true; }
                    if (!ClaudeForm.showing() && iptvGridBackHome(a)) return true;
                    return true;
                }
                return true;
            }
        }

        if (cur == 5 && iptvBrowse && !tabsFocused && !orbSearchOpen && !ClaudeSet.showing()
                && (gridScroll == null || gridScroll.count() == 0)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_BACK)) {
                if (k == KeyEvent.KEYCODE_BACK) swallowTabsBackUp = true;
                else tabsFocus(a, true);
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP && k == KeyEvent.KEYCODE_BACK && swallowTabsBackUp) {
                swallowTabsBackUp = false;
                tabsFocus(a, true);
                return true;
            }
        }

        // Browsing the channel grid: the arrows move a visible, enlarged cursor; OK plays it (was: arrows zapped channels blindly)
        if (iptvBrowse && gridScroll != null && gridScroll.isShown() && gridScroll.count() > 0 && !ClaudeSet.showing()) {
            if (cur == 5 && k == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    swallowTabsBackUp = true;
                    return true;
                }
                if (e.getAction() == KeyEvent.ACTION_UP && swallowTabsBackUp) {
                    swallowTabsBackUp = false;
                    if (ClaudeIptv.inSeries) {
                        ClaudeIptv.inSeries = false;
                        iptvOpenTab(a, ClaudeIptv.tab);
                    } else {
                        tabsFocus(a, true);
                    }
                    return true;
                }
            }
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                int c0 = gridScroll.getCursor(), cols = gridScroll.columns();
                if (c0 < 0 && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    gridScroll.setCursor(idx >= 0 && idx < gridScroll.count() ? idx : gridScroll.firstVisible());
                    return true;
                }
                boolean held = e.getRepeatCount() > 0;           // key held down: jump without animation (fast scrolling)
                if (gridScroll.barFocused()) {                     // on the side pipeline: UP / DOWN fly, LEFT / OK go back to the tiles
                    if (k == KeyEvent.KEYCODE_DPAD_UP) { gridScroll.barStep(-1, e.getRepeatCount()); return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_DOWN) { gridScroll.barStep(1, e.getRepeatCount()); return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                        gridScroll.setBarFocus(false);
                        return true;
                    }
                    if (k == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT && !held && (c0 % cols == cols - 1 || c0 == gridScroll.count() - 1)) {
                    gridScroll.setBarFocus(true);
                    return true;
                }
                // LEFT on the first column opens the menu; UP on top row or DOWN on bottom row in IPTV focuses the bottom orb bar
                if (k == KeyEvent.KEYCODE_DPAD_LEFT && c0 % cols == 0 && !held) { ClaudeSet.show(a); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_UP && c0 < cols && !held) {
                    if (useIm() || cur == 5 || cur == 3 || cur == 4) { tabsFocus(a, true); return true; }
                    ClaudeSet.show(a);
                    return true;
                }
                if (cur == 5 && k == KeyEvent.KEYCODE_DPAD_DOWN && !held && c0 / cols >= (gridScroll.count() - 1) / cols) {
                    return true;
                }
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { gridScroll.setCursor(c0 + 1, held); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { gridScroll.setCursor(c0 - 1, held); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) { gridScroll.setCursor(c0 + cols, held); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_UP) { gridScroll.setCursor(c0 - cols, held); return true; }
                if ((k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) && c0 >= 0) {
                    if (!gridScroll.clickCursor()) playShown(a, c0, 0, 0);
                    return true;
                }
                if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN
                        || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                    return true;
                }
                if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                    if (e.getRepeatCount() == 0) {
                        if (k == KeyEvent.KEYCODE_MEDIA_PLAY) setPlayState(a, true);
                        else if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) setPlayState(a, false);
                        else toggle(a);
                    }
                    return true;
                }
            }
        }



        // TV (owner 2026-11-30): in the IPTV channel list the remote can jump Live / Movies / Series with the colour keys or 1 / 2 / 3, from anywhere in the list
        if (cur == 5 && iptvBrowse && !ClaudeSet.showing() && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            int tabTo = (k == KeyEvent.KEYCODE_PROG_RED || k == KeyEvent.KEYCODE_1) ? 0 : (k == KeyEvent.KEYCODE_PROG_GREEN || k == KeyEvent.KEYCODE_2) ? 1 : (k == KeyEvent.KEYCODE_PROG_YELLOW || k == KeyEvent.KEYCODE_3) ? 2 : -1;
            if (tabTo >= 0) { openIptvTab(a, tabTo); return true; }
            if (k == KeyEvent.KEYCODE_PROG_BLUE || k == KeyEvent.KEYCODE_0) { tabsFocus(a, true); return true; }
        }


        boolean navKey = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN
                || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (navKey && e.getAction() == KeyEvent.ACTION_UP) return true;

        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                step(a, 1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_DPAD_LEFT) {
                step(a, -1);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (e.getRepeatCount() == 0) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PLAY) setPlayState(a, true);
                    else if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) setPlayState(a, false);
                    else toggle(a);
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if ((cur == 5 || cur == 3 || cur == 4) && tapPanel != null) { showInfo(false); keepPanel(); if (mxPlayItem != null) mxPlayItem.requestFocus(); mxHint(a); }      // TV: OK opens the glass bar
                else toggle(a);
                return true;
            }
        }



        if (k == KeyEvent.KEYCODE_BACK) {
            if (ClaudeForm.showing() || ClaudeSet.showing()) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) return true;
            if (e.getAction() == KeyEvent.ACTION_UP) {
                // one step back at a time, consistent with system Back
                android.util.Log.d("STVKEYS", "back cur=" + cur + " overlayOn=" + overlayOn + " panelUp=" + panelUp());
                if (!ClaudeForm.showing() && iptvGridBackHome(a)) return true;      // IPTV list: Back = Home at once
                if (!ClaudeHome.backPressed(a)) ClaudeHome.show(a);
                return true;
            }
        }



        return false;



    }







    private static long lastStepZapMs;
    private static boolean bgSilencedInMode;

    private static void step(final Context a, final int dir) {
        if (shown == null || shown.isEmpty()) return;
        int n = shown.size();
        int i = idx < 0 ? (dir > 0 ? 0 : n - 1) : (((idx + dir) % n) + n) % n;
        if ((cur == 5 && !iptvBrowse) || cur == 4 || cur == 3) {
            final int zapCur = cur;
            long now = android.os.SystemClock.uptimeMillis();
            boolean rapid = now - lastStepZapMs <= 320L;
            lastStepZapMs = now;
            IH.removeCallbacksAndMessages("zap");
            if (!rapid) {
                playShown(a, i, dir, 0);
                return;
            }
            IH.removeCallbacksAndMessages("zap");
        idx = i;
            String[] f = shown.get(i);
            if (f != null && f.length > 2) showTuneSelection(f[1], f[2]);
            highlight(true);
            IH.postAtTime(new Runnable() {
                @Override public void run() {
                    if (cur == zapCur && !(cur == 5 && iptvBrowse) && shown != null && !shown.isEmpty()) {
                        playShown(a, idx, dir, 0);
                    }
                }
            }, "zap", now + 180L);
            return;
        }
        playShown(a, i, dir, 0);
    }







    /** Bench hook: plays shown[i] exactly as a grid tap would; returns the list size. */

    static int autoStep(Activity a, int i) {

        if (cur != 5 || shown == null || shown.isEmpty() || i < 0 || i >= shown.size()) return shown == null ? 0 : shown.size();

        android.util.Log.d("STVAUTO", "PLAY i=" + i + " name=" + shown.get(i)[1] + " url=" + shown.get(i)[2]);

        playShown(a, i, 0, 0);

        return shown.size();

    }



    static boolean playByNameOrUrl(Activity a, String q) {

        if (shown == null || shown.isEmpty() || q == null) return false;

        String ql = q.toLowerCase();

        for (int i = 0; i < shown.size(); i++) {

            String[] it = shown.get(i);

            if (it == null) continue;

            if ((it[1] != null && it[1].toLowerCase().contains(ql)) || (it[2] != null && it[2].toLowerCase().contains(ql))) {

                android.util.Log.d("STVFIND", "playByNameOrUrl match: idx=" + i + " name=" + it[1] + " url=" + it[2]);

                playShown(a, i, 0, 0);

                return true;

            }

        }

        return false;

    }



    private static android.graphics.Bitmap radioWallBmp;

    private static int radioWallMode = -1;



    /** Night-sky wallpaper for Radio / Music: deep gradient, soft light orbs and faint sound waves. */

    static android.graphics.Bitmap radioWall(Activity a, int m) {

        if (radioWallBmp != null && radioWallMode == m) return radioWallBmp;

        DisplayMetrics dm = a.getResources().getDisplayMetrics();

        int w = Math.max(640, dm.widthPixels / 2), h = Math.max(360, dm.heightPixels / 2);

        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);

        android.graphics.Canvas c = new android.graphics.Canvas(bm);

        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        int top = m == 2 ? 0xff1a0b2e : 0xff071a2b, mid = m == 2 ? 0xff3b0f4f : 0xff0b3550, bot = m == 2 ? 0xff12051c : 0xff04101c;

        int acc = m == 2 ? 0xffe040fb : 0xff22d3ee, acc2 = m == 2 ? 0xffff4081 : 0xffffb020;

        p.setShader(new android.graphics.LinearGradient(0, 0, w * 0.35f, h, new int[] {top, mid, bot}, null, android.graphics.Shader.TileMode.CLAMP));

        c.drawRect(0, 0, w, h, p);

        java.util.Random r = new java.util.Random(m * 7919L + 13);

        for (int i = 0; i < 26; i++) {           // bokeh lights

            float x = r.nextFloat() * w, y = r.nextFloat() * h, rad = h * (0.03f + r.nextFloat() * 0.16f);

            int col = (i % 3 == 0) ? acc2 : acc;

            int al = 18 + r.nextInt(38);

            p.setShader(new android.graphics.RadialGradient(x, y, rad, (al << 24) | (col & 0xffffff), 0x00000000, android.graphics.Shader.TileMode.CLAMP));

            c.drawCircle(x, y, rad, p);

        }

        p.setShader(null);

        p.setStyle(android.graphics.Paint.Style.STROKE);

        for (int k = 0; k < 5; k++) {             // sound waves across the lower third

            android.graphics.Path path = new android.graphics.Path();

            float base = h * (0.62f + k * 0.05f), amp = h * (0.05f - k * 0.007f), len = w / (2.2f + k * 0.4f);

            path.moveTo(0, base);

            for (float x = 0; x <= w; x += 6) path.lineTo(x, base + (float) Math.sin(x / len * Math.PI * 2 + k) * amp);

            p.setStrokeWidth(Math.max(1.5f, h * 0.004f));

            p.setColor(((40 - k * 6) << 24) | ((k % 2 == 0 ? acc : acc2) & 0xffffff));

            c.drawPath(path, p);

        }

        p.setStyle(android.graphics.Paint.Style.FILL);

        p.setShader(new android.graphics.LinearGradient(0, 0, 0, h, 0x00000000, 0x88000000, android.graphics.Shader.TileMode.CLAMP));

        c.drawRect(0, 0, w, h, p);              // darker bottom so the station pills stay readable

        radioWallBmp = bm;

        radioWallMode = m;

        return bm;

    }



    private static String radioQuery = "";



    static boolean radioLive() {

        return playing && (cur == 1 || cur == 2);

    }



    static View radioLogo() {

        return (cur == 1 || cur == 2) ? bigIcon : null;

    }



    /** Live radio visual: a circular equaliser round the station logo, pulse rings and sweeping sound waves; it dances while a station plays. */

    static final class RadioWaves extends View {

        private final int color;

        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        private final long t0 = android.os.SystemClock.uptimeMillis();



        RadioWaves(Context c, int color) {

            super(c);

            this.color = color;

        }



        @Override protected void onDraw(android.graphics.Canvas c) {

            float w = getWidth(), h = getHeight();

            float cx = w / 2f, cy = h * 0.42f, base = Math.min(w, h) * 0.17f;

            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;

            boolean live = playing && (cur == 1 || cur == 2);

            float energy = live ? 1f : 0.25f;

            int c2 = ClaudeGloss.mix(color, 0xffffffff, 0.35f);

            // pulse rings going out from the logo

            p.setStyle(android.graphics.Paint.Style.STROKE);

            for (int k = 0; k < 4; k++) {

                float ph = ((t * (live ? 0.55f : 0.2f)) + k / 4f) % 1f;

                p.setStrokeWidth(Math.max(2f, base * 0.025f * (1 - ph)));

                p.setColor(((int) (150 * (1 - ph) * energy + 20) << 24) | (c2 & 0xffffff));

                c.drawCircle(cx, cy, base * (1.25f + ph * 1.6f), p);

            }

            // circular equaliser

            p.setStyle(android.graphics.Paint.Style.FILL);

            int bars = 72;

            for (int i = 0; i < bars; i++) {

                double ang = i * Math.PI * 2 / bars;

                float v = (float) (0.2 + 0.8 * Math.abs(Math.sin(t * 3.1 + i * 0.47) * Math.cos(t * 1.7 + i * 0.13)));

                float len = base * (0.08f + 0.42f * v * energy);

                float r0 = base * 1.12f;

                float x0 = cx + (float) Math.cos(ang) * r0, y0 = cy + (float) Math.sin(ang) * r0;

                float x1 = cx + (float) Math.cos(ang) * (r0 + len), y1 = cy + (float) Math.sin(ang) * (r0 + len);

                p.setStrokeWidth(Math.max(3f, base * 0.045f));

                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);

                p.setColor(i % 2 == 0 ? (0xdd << 24) | (color & 0xffffff) : (0xbb << 24) | (c2 & 0xffffff));

                c.drawLine(x0, y0, x1, y1, p);

            }

            // sweeping sound waves across the whole screen

            p.setStyle(android.graphics.Paint.Style.STROKE);

            for (int k = 0; k < 3; k++) {

                android.graphics.Path path = new android.graphics.Path();

                float yb = h * (0.80f + k * 0.045f), amp = h * 0.03f * energy * (1 - k * 0.25f) + h * 0.004f;

                path.moveTo(0, yb);

                for (float x = 0; x <= w; x += 8) path.lineTo(x, yb + (float) (Math.sin(x / (w / (5 + k)) * Math.PI * 2 - t * (2.4 + k)) * amp));

                p.setStrokeWidth(Math.max(2f, h * 0.004f));

                p.setColor(((90 - k * 22) << 24) | ((k % 2 == 0 ? color : c2) & 0xffffff));

                c.drawPath(path, p);

            }

            postInvalidateDelayed(live ? 33 : 80);

        }

    }



    // ---- Radio & Music: station switching and the full station list live in the corner Settings

    static {

        ClaudeSet.register("RADIO", new ClaudeSet.Extra() {

            @Override public String title() {

                return cur == 2 ? "Music Stations" : "Radio Stations";

            }



            @Override public void build(final Activity a, LinearLayout g) {

                ClaudeCosmos.buildSettings(a, g);          // Radio Theme: auto on every beat, or pick one of 120

                ClaudeSet.check(a, g, "All Radio Stations", cur == 1 ? "Active" : "", cur == 1, new View.OnClickListener() {

                    @Override public void onClick(View v) {

                        if (cur != 1) set(a, 1);

                        ClaudeSet.bringToFront();

                        ClaudeSet.refresh(a);

                    }

                });

                ClaudeSet.check(a, g, "All Music Stations", cur == 2 ? "Active" : "", cur == 2, new View.OnClickListener() {

                    @Override public void onClick(View v) {

                        if (cur != 2) set(a, 2);

                        ClaudeSet.bringToFront();

                        ClaudeSet.refresh(a);

                    }

                });

                ClaudeSet.row(a, g, ClaudeIcon.MIC, 0xffec4899, "Voice Search", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {
                            @Override public void onResult(final String text) {
                                a.runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        radioQuery = text == null ? "" : text.trim();
                                        ClaudeSet.refresh(a);
                                    }
                                });
                            }

                            @Override public void onError(String msg) {}
                        });
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.SEARCH, 0xff22c55e, radioQuery.length() == 0 ? "Search Stations" : "Search: " + radioQuery,

                        null, false, new View.OnClickListener() {

                    @Override public void onClick(View v) {

                        final android.widget.EditText in = new android.widget.EditText(a);

                        in.setSingleLine(true);

                        in.setText(radioQuery);

                        in.setHint("Station name");

                        ClaudeDialog.show(new android.app.AlertDialog.Builder(a)

                                .setTitle("Search stations")

                                .setView(in)

                                .setPositiveButton("Search", new android.content.DialogInterface.OnClickListener() {

                                    @Override public void onClick(android.content.DialogInterface d, int w) {

                                        radioQuery = in.getText().toString().trim();

                                        ClaudeSet.refresh(a);

                                    }

                                })

                                .setNeutralButton("Show all", new android.content.DialogInterface.OnClickListener() {

                                    @Override public void onClick(android.content.DialogInterface d, int w) {

                                        radioQuery = "";

                                        ClaudeSet.refresh(a);

                                    }

                                })

                                .create());

                    }

                });

                String q = radioQuery.toLowerCase(java.util.Locale.US);

                for (int i = 0; i < shown.size(); i++) {

                    final int ii = i;

                    String[] f = shown.get(i);

                    if (q.length() > 0 && (f.length < 2 || f[1] == null || !f[1].toLowerCase(java.util.Locale.US).contains(q))) continue;

                    ClaudeSet.check(a, g, f.length > 1 ? f[1] : "Station " + (i + 1), i == idx && playing ? "Playing" : "", i == idx && playing, new View.OnClickListener() {

                        @Override public void onClick(View v) {

                            playShown(a, ii, 0, 0);

                            ClaudeSet.refresh(a);

                        }

                    });

                }

            }

        });

    }



    private static String stvQuery = "";

    static {
        ClaudeSet.register("IPTV", new ClaudeSet.Extra() {
            @Override public String title() {
                return "IPTV Search";
            }

            @Override public void build(final Activity a, LinearLayout g) {
                ClaudeSet.row(a, g, ClaudeIcon.MIC, 0xffec4899, "Voice Search", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeSet.close(a);
                        ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {
                            @Override public void onResult(final String text) {
                                a.runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        if (text != null && text.trim().length() > 0) iptvSearchRun(a, text.trim());
                                    }
                                });
                            }

                            @Override public void onError(String msg) {}
                        });
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.SEARCH, 0xff22c55e, "Search", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeSet.close(a);
                        iptvSearch(a);
                    }
                });
            }
        });
    }

    private static ClaudeSet.Extra makeChannelExtra(final String extraTitle, final String searchDialogTitle) {
        return new ClaudeSet.Extra() {
            @Override public String title() {
                return extraTitle;
            }

            @Override public void build(final Activity a, LinearLayout g) {
                ClaudeSet.row(a, g, ClaudeIcon.MIC, 0xffec4899, "Voice Search", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {
                            @Override public void onResult(final String text) {
                                a.runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        stvQuery = text == null ? "" : text.trim();
                                        ClaudeSet.refresh(a);
                                    }
                                });
                            }

                            @Override public void onError(String msg) {}
                        });
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.SEARCH, 0xff22c55e, stvQuery.length() == 0 ? "Search Channels" : "Search: " + stvQuery,
                        null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final android.widget.EditText in = new android.widget.EditText(a);
                        in.setSingleLine(true);
                        in.setText(stvQuery);
                        in.setHint("Channel name");
                        ClaudeDialog.show(new android.app.AlertDialog.Builder(a)
                                .setTitle(searchDialogTitle)
                                .setView(in)
                                .setPositiveButton("Search", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d, int w) {
                                        stvQuery = in.getText().toString().trim();
                                        ClaudeSet.refresh(a);
                                    }
                                })
                                .setNeutralButton("Show all", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d, int w) {
                                        stvQuery = "";
                                        ClaudeSet.refresh(a);
                                    }
                                })
                                .create());
                    }
                });
                String q = stvQuery.toLowerCase(java.util.Locale.US);
                int total = shown.size();
                if (q.length() == 0) {
                    // Cap unfiltered channel rows around current channel to prevent 260+ TextView measure ANRs on 2GB TVs.
                    int maxShow = 32;
                    int start = total <= maxShow ? 0 : Math.max(0, Math.min(total - maxShow, Math.max(0, idx) - maxShow / 2));
                    int end = Math.min(total, start + maxShow);
                    for (int i = start; i < end; i++) {
                        final int ii = i;
                        String[] f = shown.get(i);
                        boolean isCur = (ii == idx && playing);
                        ClaudeSet.check(a, g, f.length > 1 ? f[1] : "Channel " + (i + 1), isCur ? "Playing" : "", isCur, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                playShown(a, ii, 0, 0);
                                ClaudeSet.refresh(a);
                            }
                        });
                    }
                } else {
                    int matched = 0;
                    for (int i = 0; i < total && matched < 48; i++) {
                        final int ii = i;
                        String[] f = shown.get(i);
                        if (f.length < 2 || f[1] == null || !f[1].toLowerCase(java.util.Locale.US).contains(q)) continue;
                        matched++;
                        boolean isCur = (ii == idx && playing);
                        ClaudeSet.check(a, g, f[1], isCur ? "Playing" : "", isCur, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                playShown(a, ii, 0, 0);
                                ClaudeSet.refresh(a);
                            }
                        });
                    }
                }
            }
        };
    }

    static {
        ClaudeSet.register("STV", makeChannelExtra("S.TV Channels", "Search channels"));
    }

    private static final java.util.Set<String> STV_BAD_URLS = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    public static void playRecent(Activity a, String[] item) {
        if (a == null || item == null || item.length < 3) return;
        if (cur != 5) set(a, 5);
        iptvBrowse = false;
        showOverlay(false);
        if (shown == null) shown = new ArrayList<String[]>();
        int hit = -1;
        for (int i = 0; i < shown.size(); i++) {
            String[] r = shown.get(i);
            if (r != null && r.length > 2 && item[2].equals(r[2])) { hit = i; break; }
        }
        if (hit < 0) {
            shown.add(0, item);
            hit = 0;
        }
        playShown(a, hit, 0, 0);
        showInfo(true);
    }

    private static void playShown(Context a, int i, int dir, int skipped) {



        if (cur == 5 && iptvBrowse && gridBusy()) return;          // only a grid still moving under the finger; the player's pills / Next / Previous are never blocked by it



        if (shown == null || shown.isEmpty()) return;



        int n = shown.size();



        i = ((i % n) + n) % n;

        if (cur == 4 && dir != 0 && !STV_BAD_URLS.isEmpty()) {
            int stepDir = dir > 0 ? 1 : -1;
            int hops = 0;
            while (hops < Math.min(n - 1, 8)) {
                String[] cand = shown.get(i);
                if (cand == null || cand.length <= 2 || cand[2] == null || !STV_BAD_URLS.contains(cand[2])) break;
                i = ((i + stepDir) % n + n) % n;
                hops++;
            }
        }



        String[] pi = shown.get(i);
        if (cur == 5 && pi != null && pi.length > 6 && pi[2] != null && pi[2].startsWith("series:") && layer != null) {



            final Activity act = (Activity) layer.getContext();



            final String[] it = pi;



            iptvStatus("Loading episodes…");
            final long epTok = vidToken;
            final int epCur = cur;



            ClaudeIptv.loadEpisodes(it[6], it[1], new ClaudeIptv.Cb() {



                @Override public void done(boolean ok, String msg) {
                    if (vidToken != epTok || cur != epCur) return;



                    iptvStatus(ok ? it[1] + "  ·  " + msg : msg);



                    iptvChips(act);



                    showLang(act, "");



                }



            });



            return;



        }



        IH.removeCallbacksAndMessages("zap");
        idx = i;



        String[] f = shown.get(i);



        rc = 0;



        if (cur == 1 && app != null) {
            try { app.getSharedPreferences("stv_mode", Context.MODE_PRIVATE).edit().putInt("last_radio_idx", i).apply(); } catch (Throwable ignore) {}
        }

        boolean isRadio = (cur == 5 && ClaudeIptv.tab == ClaudeIptv.RADIO) || (f.length > 4 && "Radio".equals(f[4]));



        if (cur == 5 && layer != null && iptvBrowse && !isRadio) gridShow((Activity) layer.getContext(), false);

        if (!bgSilencedInMode) pauseAllTv();

        showTuneSelection(f[1], f[2]);

        play(a, f[1], f[2], 0, dir, skipped);



        highlight(true);



    }







    private static final java.util.concurrent.ConcurrentHashMap<String, String> ZAP = new java.util.concurrent.ConcurrentHashMap<String, String>();

    private static final java.util.Set<String> ZAP_BUSY = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());



    private static String tsOf(String u) {

        return (u != null && u.contains("/live/") && u.endsWith(".m3u8")) ? u.substring(0, u.length() - 5) + ".ts" : u;

    }



    /** Follows the server's redirects once in the background so a later tune goes straight to the edge host. */

    private static void warm(final String src, final String hdr) {

        if (src == null || !src.startsWith("http") || ZAP.containsKey(src) || !ZAP_BUSY.add(src)) return;

        final String ua = (hdr != null && hdr.length() > 0 && hdr.split("~", -1)[0].length() > 0) ? hdr.split("~", -1)[0] : "IPTVSmartersPro/3.1.5 (Android; Mobile)";

        new Thread(new Runnable() {

            @Override public void run() {

                try {

                    String u = src;

                    for (int hop = 0; hop < 4; hop++) {

                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();

                        c.setInstanceFollowRedirects(false);

                        c.setConnectTimeout(1600);

                        c.setReadTimeout(1600);

                        c.setRequestProperty("User-Agent", ua);

                        int code = c.getResponseCode();

                        String loc = c.getHeaderField("Location");

                        c.disconnect();

                        if (code >= 300 && code < 400 && loc != null) { u = new java.net.URL(new java.net.URL(u), loc).toString(); continue; }

                        if (code == 200 && !u.equals(src)) ZAP.put(src, u);

                        break;

                    }

                } catch (Throwable ignore) {

                } finally {

                    ZAP_BUSY.remove(src);

                }

            }

        }, "stv-warm").start();

    }



    private static void warmAround(int center) {
        // Disabled: concurrent stream prefetching triggers Xtream 401
        return;
    }

    private static volatile boolean rescueVideoMode;
    private static int savedPrefEngineBeforeRescue = Integer.MIN_VALUE;

    private static void restoreVideoPreferredEngine() {
        if (savedPrefEngineBeforeRescue != Integer.MIN_VALUE) {
            ClaudeVideo.preferredEngine = savedPrefEngineBeforeRescue;
            savedPrefEngineBeforeRescue = Integer.MIN_VALUE;
        }
    }

    private static void extractCompatHeaders(String spec, String[] outUaRef) {
        if (spec == null || spec.length() == 0) return;
        String[] lines = spec.split("[\\r\\n&|]+");
        boolean bareLine = !spec.contains("=");
        for (int i = 0; i < lines.length; i++) {
            String tok = lines[i].trim();
            if (tok.length() == 0) continue;
            int eq = tok.indexOf('=');
            if (eq > 0) {
                String k = tok.substring(0, eq).trim().toLowerCase(java.util.Locale.US);
                String v = tok.substring(eq + 1).trim();
                if (v.indexOf('%') >= 0) {
                    try { v = java.net.URLDecoder.decode(v.replace("+", "%2B"), "UTF-8"); } catch (Throwable ignore) {}
                }
                if ("user-agent".equals(k) || "ua".equals(k)) outUaRef[0] = v;
                else if ("referer".equals(k) || "referrer".equals(k)) outUaRef[1] = v;
            } else if (tok.contains("~")) {
                String[] hp = tok.split("~", -1);
                if (hp[0].trim().length() > 0) outUaRef[0] = hp[0].trim();
                if (hp.length > 1 && hp[1].trim().length() > 0) outUaRef[1] = hp[1].trim();
            } else if (bareLine && i == 0) {
                outUaRef[0] = tok;
            }
        }
    }

    /** Converts inline '|...' options and newline-delimited headers into [cleanUrl, "ua~ref"] for ClaudeVideo. */
    private static String[] videoCompatPair(String url, String hdr) {
        String cleanUrl = url == null ? "" : url.trim();
        String inlineSpec = "";
        int pipe = cleanUrl.indexOf('|');
        if (pipe > 0) {
            inlineSpec = cleanUrl.substring(pipe + 1);
            cleanUrl = cleanUrl.substring(0, pipe).trim();
        }
        String[] uaRef = new String[] {"", ""};
        extractCompatHeaders(hdr, uaRef);
        extractCompatHeaders(inlineSpec, uaRef);
        String outHdr = uaRef[1].length() > 0 ? (uaRef[0] + "~" + uaRef[1]) : uaRef[0];
        return new String[] {cleanUrl, outHdr};
    }

    private static String lastPlayVideoUrl = "";
    private static int lastPlayVideoTries = -1;
    private static int lastPlayVideoCur = -1;
    private static long lastPlayVideoAt = 0L;

    private static void playVideo(final Context a, final String name, final String url, final int tries, final int dir, final int skipped) {
        long nowPv = android.os.SystemClock.uptimeMillis();
        if (playing && !ready && cur == lastPlayVideoCur && tries == lastPlayVideoTries
                && url != null && url.equals(lastPlayVideoUrl) && (nowPv - lastPlayVideoAt) < 900L) {
            android.util.Log.d("STVTUNE", "dedup playVideo cur=" + cur + " tries=" + tries + " url=" + url);
            return;
        }
        lastPlayVideoCur = cur;
        lastPlayVideoTries = tries;
        lastPlayVideoUrl = url == null ? "" : url;
        lastPlayVideoAt = nowPv;
        if (!bgSilencedInMode || (cur != 5 && cur != 4 && cur != 3)) {
            stopAllBackgroundMedia(cur);
            if (cur == 5 || cur == 4 || cur == 3) bgSilencedInMode = true;
        }



        if (!altCall && tries == 0) {

            altCount = 0;

            altTried.clear();

        }



        altCall = false;



        nowUrl = url;



        playing = true;



        paused = false;



        ready = false;



        showTuneSelection(name, url);
        if (wall != null && !iptvBrowse && cur >= 3) wall.setVisibility(View.GONE);
        refresh();



        if (cur != 5) {
            try {
                AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) am.requestAudioFocus(STV_AF_NOOP, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            } catch (Throwable ignore) {
            }
        }



        locks(a, true);



        String hdr = (idx >= 0 && idx < shown.size() && shown.get(idx).length > 5) ? shown.get(idx)[5] : "";



        if (altHdrOverride != null) {

            hdr = altHdrOverride;

            altHdrOverride = null;

        }
        final String playHdr = hdr;



        final long tok = ++vidToken;



        iptvEpg = "";
        liveEpgStartSec = 0L;
        liveEpgStopSec = 0L;
        liveEpgReFetchAt = 0L;



        final long t0 = android.os.SystemClock.uptimeMillis();

        if (!(cur == 5 || cur == 3 || cur == 4) || tries < 3) {
            rescueVideoMode = false;
            restoreVideoPreferredEngine();
        }
        if (cur == 5 || cur == 3 || cur == 4) {
            if (tries == 0) syncRatioLabels();
            if (tries < 3) {
                try { ClaudeVideo.stop(); ClaudeVideo.setSurfacesVisible(false); } catch (Throwable ignoreV) {}
                if (videoHost != null) videoHost.setVisibility(View.GONE);
                if (iptvHost == null) iptvHost = ClaudeImPlayer.host(a);
                if (iptvHost != null) {
                    if (iptvHost.getParent() == null && layer != null) {
                        layer.addView(iptvHost, Math.min(1, layer.getChildCount()), new FrameLayout.LayoutParams(-1, -1));
                    }
                    iptvHost.setBackgroundColor(0x00000000);
                    iptvHost.setVisibility(View.VISIBLE);
                    iptvHost.sv.setVisibility(View.VISIBLE);
                }
                ClaudeImPlayer.setSurfacesVisible(true);
            }
        } else {
            if (cur >= 3 && tries == 0 && ClaudeVideo.preferredEngine < 0) ClaudeVideo.playerEngine = 1;     // pre-Antigravity: S.TV / DD default to hardware ExoPlayer unless user chose an engine
        }
        final String src0 = (url != null && (url.contains("/9371.") || url.contains("/220.") || url.contains("/161.")))
                ? url.replaceAll("/(9371|220|161)\\.", "/98850.")
                : url;

        final String hit = ZAP.get(src0);

        final String src = hit != null ? hit : src0;

        // Rate limiting prevention: do not flood concurrent connections to IPTV server







        final Runnable onReady = new Runnable() {
            @Override public void run() {



                if (tok != vidToken) return;



                if (ready) return;



                ready = true;
                if (cur == 4 && url != null) STV_BAD_URLS.remove(url);



                final int idxNow = idx;



                if (cur == 5 && idxNow >= 0 && idxNow < shown.size() && shown.get(idxNow) != null && shown.get(idxNow).length > 4 && "Live".equals(shown.get(idxNow)[4])) {

                    final String chNm = shown.get(idxNow)[1];

                    String preJio = lookupJioEpgByName(chNm);
                    if (preJio.length() > 0) {
                        iptvEpg = preJio;
                        parseLiveEpgBounds(iptvEpg);
                    }

                    String sidEpg = shown.get(idxNow).length > 6 ? shown.get(idxNow)[6] : "";
                    if (!stvEpgIxReady) ensureStvEpgIndex(chNm);
                    java.util.List<String> sids = gatherEpgSids(sidEpg, chNm);
                    if (!sids.isEmpty()) {
                        probeEpgCandidates(chNm, sids, 0, tok, true);
                    } else if (panelUp()) {
                        showInfo(true);
                    }

                } else if ((cur == 3 || cur == 4 || cur == 8) && idxNow >= 0 && idxNow < shown.size() && shown.get(idxNow) != null) {

                    String preStv = stvEpg(shown.get(idxNow)[1]);
                    if (preStv.length() > 0) {
                        parseLiveEpgBounds(preStv);
                        if (panelUp()) showInfo(true);
                    }

                }



                ready = true;
                if (cur == 4 && url != null) STV_BAD_URLS.remove(url);



                if (wall != null) wall.setVisibility(View.GONE);
                if ((cur == 5 || cur == 3 || cur == 4) && !rescueVideoMode) {
                    if (videoHost != null) videoHost.setVisibility(View.GONE);
                    if (iptvHost != null) {
                        iptvHost.setVisibility(View.VISIBLE);
                        iptvHost.sv.setVisibility(View.VISIBLE);
                    }
                    ClaudeImPlayer.setSurfacesVisible(true);
                }

                clearTuneSelection();

                android.util.Log.d("STVTUNE", "ready in " + (android.os.SystemClock.uptimeMillis() - t0) + " ms: " + src);



                VH.postDelayed(new Runnable() {     // a stream that dies within 20 s must not reset the reconnect limit (endless reconnect loop)

                    @Override public void run() { if (tok == vidToken && playing) rc = 0; }

                }, 20000);



                refresh();



                hideLater();



            }
        };
        final String[] errHolder = new String[1];
        final boolean[] vlcRescueStarted = new boolean[1];
        final Runnable onError = new Runnable() {
            @Override public void run() {
                if (tok != vidToken) return;
                android.util.Log.d("STVTUNE", "ERR " + errHolder[0] + " tries=" + tries + " after " + (android.os.SystemClock.uptimeMillis() - t0) + " ms");



                if (ready && rc < 8) {          // dropped while playing: reconnect quietly



                    rc++;



                    VH.postDelayed(new Runnable() {



                        @Override public void run() { if (tok == vidToken && playing && url.equals(nowUrl)) playVideo(a, name, url, 0, dir, skipped); }



                    }, 1500);



                    return;



                }



                // Smart multi-format + LibVLC rescue for IPTV streams so tricky streams matching iMPlayer still play cleanly
                if (hit != null) { ZAP.remove(src0); if (tries == 0) { playVideo(a, name, url, 1, dir, skipped); return; } }
                if (cur == 5 && tries < 3) {
                    if (tries == 0 && src.contains("/live/")) {
                        String altFmt = src.endsWith(".ts") ? (src.substring(0, src.length() - 3) + ".m3u8")
                                : src.endsWith(".m3u8") ? (src.substring(0, src.length() - 5) + ".ts")
                                : null;
                        if (altFmt != null) {
                            final String targetFmt = altFmt;
                            android.util.Log.i("STVTUNE", "Retry #1 fmt fallback: " + targetFmt);
                            try { ClaudeImPlayer.softStop(); } catch (Throwable ignore) {}
                            VH.postDelayed(new Runnable() {
                                @Override public void run() { if (tok == vidToken && playing) playVideo(a, name, targetFmt, 1, dir, skipped); }
                            }, 220);
                            return;
                        }
                    }
                    if (tries <= 1 && src.contains("/live/")) {
                        int dot = src.lastIndexOf('.');
                        int sl = src.lastIndexOf('/');
                        String rawLive = (dot > sl) ? src.substring(0, dot) : (src.endsWith(".m3u8") ? src.substring(0, src.length() - 5) + ".ts" : src + ".m3u8");
                        if (!rawLive.equals(src)) {
                            final String nextSrc = rawLive;
                            android.util.Log.i("STVTUNE", "Retry #2 extensionless/alt fallback: " + nextSrc);
                            try { ClaudeImPlayer.softStop(); } catch (Throwable ignore) {}
                            VH.postDelayed(new Runnable() {
                                @Override public void run() { if (tok == vidToken && playing) playVideo(a, name, nextSrc, 2, dir, skipped); }
                            }, 220);
                            return;
                        }
                    }
                    // Final rescue: real LibVLC engine (0, fallback 4 MediaPlayer if LibVLC unavailable) via ClaudeVideo
                    if (!vlcRescueStarted[0]) {
                        vlcRescueStarted[0] = true;
                        android.util.Log.i("STVTUNE", "Retry #3 LibVLC rescue: " + src0);
                        try { ClaudeImPlayer.stop(); ClaudeImPlayer.setSurfacesVisible(false); } catch (Throwable ignoreI) {}
                        try {
                            if (iptvHost != null && iptvHost.getParent() instanceof ViewGroup) {
                                ViewGroup p = (ViewGroup) iptvHost.getParent();
                                ClaudeVideo.Host ch = ClaudeVideo.host(a);
                                if (ch.getParent() != p) {
                                    ClaudeVideo.detachHost();
                                    p.addView(ch, p.indexOfChild(iptvHost), iptvHost.getLayoutParams());
                                }
                                ch.setClickable(false);
                                ch.setFocusable(false);
                                ch.setVisibility(View.VISIBLE);
                                ClaudeVideo.setSurfacesVisible(true);
                                videoHost = ch;
                                iptvHost.setBackgroundColor(0x00000000);
                                iptvHost.sv.setVisibility(View.GONE);
                                iptvHost.setVisibility(View.GONE);
                            }
                            if (savedPrefEngineBeforeRescue == Integer.MIN_VALUE) {
                                savedPrefEngineBeforeRescue = ClaudeVideo.preferredEngine;
                            }
                            ClaudeVideo.preferredEngine = ClaudeVideo.vlcOk(a) ? 0 : 4;
                            ClaudeVideo.playerEngine = ClaudeVideo.preferredEngine;
                            rescueVideoMode = true;
                            String[] vc = videoCompatPair(src0, playHdr);
                            ClaudeVideo.play(a.getApplicationContext(), vc[0], vc[1], new ClaudeVideo.CB() {
                                @Override public void ready() {
                                    if (tok != vidToken) { restoreVideoPreferredEngine(); return; }
                                    restoreVideoPreferredEngine();
                                    syncRatioLabels();
                                    onReady.run();
                                }
                                @Override public void error(String code) {
                                    if (tok != vidToken) return;
                                    restoreVideoPreferredEngine();
                                    errHolder[0] = "VLC_" + code;
                                    if (ready && rc < 8 && playing && url.equals(nowUrl)) {
                                        VH.postDelayed(new Runnable() {
                                            @Override public void run() { if (tok == vidToken && playing && url.equals(nowUrl)) playVideo(a, name, url, 0, dir, skipped); }
                                        }, 1500);
                                        return;
                                    }
                                    fail(a, name, url, 3, dir, skipped);
                                }
                            });
                            VH.postDelayed(new Runnable() {
                                @Override public void run() {
                                    if (tok == vidToken && playing && !ready) {
                                        restoreVideoPreferredEngine();
                                        try { ClaudeVideo.stop(); ClaudeVideo.setSurfacesVisible(false); } catch (Throwable ignoreS) {}
                                        fail(a, name, url, 3, dir, skipped);
                                    }
                                }
                            }, 12000);
                            return;
                        } catch (Throwable vlcErr) {
                            rescueVideoMode = false;
                            restoreVideoPreferredEngine();
                            android.util.Log.w("STVTUNE", "LibVLC rescue init failed", vlcErr);
                        }
                    }
                }
                fail(a, name, url, tries, dir, skipped);
            }
        };

        if (cur == 5 || cur == 3 || cur == 4) {
            if (tries == 0) {
                try { ClaudeImPlayer.softStop(); } catch (Throwable ignore) {}
            }
            ClaudeImPlayer.play(a.getApplicationContext(), src, playHdr, new ClaudeImPlayer.CB() {
                @Override public void ready() { onReady.run(); }
                @Override public void error(String code) { errHolder[0] = code; onError.run(); }
            });
        } else {
            String[] vc = videoCompatPair(src, playHdr);
            ClaudeVideo.play(a.getApplicationContext(), vc[0], vc[1], new ClaudeVideo.CB() {
                @Override public void ready() { onReady.run(); }
                @Override public void error(String code) { errHolder[0] = code; onError.run(); }
            });
        }

        VH.postDelayed(new Runnable() {
            @Override public void run() {
                if (tok == vidToken && playing && !ready) {
                    if (vlcRescueStarted[0]) return;
                    if (cur == 5 && tries < 3) {
                        if (hit != null) ZAP.remove(src0);
                        errHolder[0] = "TIMEOUT";
                        try { ClaudeImPlayer.softStop(); } catch (Throwable ignore) { try { ClaudeImPlayer.stop(); } catch (Throwable ignore2) {} }
                        onError.run();
                        return;
                    }
                    fail(a, name, url, tries, dir, skipped);
                }
            }
        }, (cur == 5 && (tries > 0 || src.contains("/live/"))) ? 12000 : (cur == 3 || cur == 4) ? 10000 : 12000);
                       // IPTV /live/ first try: 7s (a working channel starts in 1-3s w/ fast buffer), then 10s retry; other sources: 15s



    }







    private static void play(final Context a, final String name, final String url, final int tries, final int dir, final int skipped) {
        if (cur == 5 || cur == 3 || cur == 4) {
            if (cur == 5) ClaudeWarm.around(shown, idx);      // IPTV: get the next / previous channels' playlists ready in background
            if (a instanceof Activity) prefetchWheelLogos((Activity) a, idx);
        }



        if (cur >= 3) {



            playVideo(a, name, url, tries, dir, skipped);



            return;



        }



        try {



            if (mp != null) {



                dropMpAsync(mp);



            }



        } catch (Throwable ignore) {



        }



        mp = null;



        clearTuneSelection();

        ClaudeVideo.stop();
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}



        nowUrl = url;



        playing = true;



        paused = false;



        ready = false;



        showTuneSelection(name, url);
        if (wall != null && !iptvBrowse && cur >= 3) wall.setVisibility(View.GONE);
        refresh();



        pausedByFocus = false;
        try {
            AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.requestAudioFocus(STV_AF_NOOP, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);   // pre-Antigravity: a pausing listener here lost focus to our own ExoPlayer and froze IPTV
        } catch (Throwable ignore) {}



        locks(a, true);



        final long tok = ++vidToken;



        ClaudeVideo.play(a.getApplicationContext(), url, "", new ClaudeVideo.CB() {



            @Override public void ready() {



                if (tok != vidToken) return;



                ready = true;
                if (cur == 4 && url != null) STV_BAD_URLS.remove(url);

                clearTuneSelection();

                refresh();



                hideLater();

                VH.postDelayed(new Runnable() {
                    @Override public void run() { if (tok == vidToken && playing) rc = 0; }
                }, 20000);



            }



            @Override public void error(String code) {



                if (tok != vidToken) return;

                if (ready && rc < 8 && playing && url.equals(nowUrl)) {
                    rc++;
                    long backoff = 1500L << Math.min(rc - 1, 2);
                    VH.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (tok == vidToken && playing && url.equals(nowUrl)) play(a, name, url, 0, dir, skipped);
                        }
                    }, backoff);
                    return;
                }

                if (cur == 4 || cur == 3) fail(a, name, url, tries, dir, skipped);
                else playMediaPlayerFallback(a, name, url, tries, dir, skipped);



            }



        });



        VH.postDelayed(new Runnable() {



            @Override public void run() {



                if (tok == vidToken && playing && !ready) {



                    if (cur == 4 || cur == 3) fail(a, name, url, tries, dir, skipped);
                else playMediaPlayerFallback(a, name, url, tries, dir, skipped);



                }



            }



        }, 16500);

    }

    private static volatile boolean pausedByFocus;

    private static final AudioManager.OnAudioFocusChangeListener AUDIO_FOCUS_LISTENER = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int focusChange) {
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                pausedByFocus = false;
                if (playing && !paused && app != null) toggle(app);
            } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (playing && !paused && app != null) {
                    pausedByFocus = true;
                    toggle(app);
                }
            } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                if (pausedByFocus && paused && app != null) {
                    pausedByFocus = false;
                    toggle(app);
                }
            }
        }
    };

    public static void openCurrentExternal(Activity a) {
        if (a == null || idx < 0 || idx >= shown.size()) {
            if (a != null) Toast.makeText(a, "No active stream to open", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] it = shown.get(idx);
        String url = it.length > 2 ? it[2] : "";
        String name = it.length > 1 ? cleanDisplayTitle(it[1]) : "Stream";
        String hdr = it.length > 5 ? it[5] : "";
        if (url == null || url.isEmpty()) return;
        try {
            clearTuneSelection();
            if (useIm() || cur == 5 || cur == 3 || cur == 4) {
                ClaudeImPlayer.stop();
                ClaudeImPlayer.openExternalPlayer(a, url, name, hdr);
            } else {
                ClaudeVideo.stop();
                java.lang.reflect.Method m = ClaudeVideo.class.getMethod("openExternalPlayer", Activity.class, String.class, String.class, String.class);
                m.invoke(null, a, url, name, hdr);
            }
        } catch (Throwable t) {
            try {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                i.setDataAndType(android.net.Uri.parse(url), "video/*");
                a.startActivity(android.content.Intent.createChooser(i, "Open with"));
            } catch (Throwable ignore) {}
        }
    }







    private static void playMediaPlayerFallback(final Context a, final String name, final String url, final int tries, final int dir, final int skipped) {



        if (!playing || !url.equals(nowUrl)) return;

        // only one voice: the first engine may already be playing the stream (no "ready" yet), so silence it first

        ++vidToken;

        ready = false;

        try { ClaudeVideo.stop(); ClaudeImPlayer.stop(); } catch (Throwable ignore) {}



        try {



            if (mp != null) {



                dropMpAsync(mp);



            }



        } catch (Throwable ignore) {}



        mp = null;



        try {



            final MediaPlayer p = new MediaPlayer();



            mp = p;



            try {



                p.setWakeMode(a.getApplicationContext(), android.os.PowerManager.PARTIAL_WAKE_LOCK);



            } catch (Throwable ignore) {}



            p.setAudioAttributes(new AudioAttributes.Builder()



                    .setUsage(AudioAttributes.USAGE_MEDIA)



                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());



            try {



                java.util.Map<String, String> rhd = new java.util.HashMap<String, String>();



                rhd.put("User-Agent", "VLC/3.0.18 LibVLC/3.0.18");



                p.setDataSource(a.getApplicationContext(), android.net.Uri.parse(url), rhd);



            } catch (Throwable ignoreHeaders) {



                p.setDataSource(url);



            }



            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {



                @Override public void onPrepared(MediaPlayer m) {



                    if (mp == m) {



                        m.start();



                        ready = true;
                if (cur == 4 && url != null) STV_BAD_URLS.remove(url);



                        refresh();



                        hideLater();



                    }



                }



            });



            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {



                @Override public boolean onError(MediaPlayer m, int w, int e) {



                    if (mp != m) return true;

                    final long mpTok = vidToken;
                    if ((tries < 2 || (ready && rc < 6)) && playing && url.equals(nowUrl)) {
                        rc++;
                        long backoff = 1500L << Math.min(tries, 2);
                        VH.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (mpTok == vidToken && playing && mp == m && url.equals(nowUrl)) play(a, name, url, tries + 1, dir, skipped);
                            }
                        }, backoff);
                        return true;
                    }

                    fail(a, name, url, tries, dir, skipped);



                    return true;



                }



            });

            final long mpWatchTok = vidToken;
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) {
                    if (mp != p || !playing || mpWatchTok != vidToken) return;
                    long backoff = 1500L * (1L << Math.min(tries, 3));
                    VH.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (mpWatchTok == vidToken && playing && mp == p) play(a, name, url, tries + 1, dir, skipped);
                        }
                    }, backoff);
                }
            });

            p.prepareAsync();



            VH.postDelayed(new Runnable() {



                @Override public void run() {



                    if (mpWatchTok == vidToken && playing && mp == p && !ready) fail(a, name, url, tries, dir, skipped);



                }



            }, 10000);



        } catch (Throwable e) {



            fail(a, name, url, tries, dir, skipped);



        }



    }







    private static int altCount = 0;

    private static boolean altCall = false;

    private static final java.util.Set<String> altTried = new java.util.HashSet<String>();



    private static String altKey(String n) {

        return P_ALT_SUFFIX.matcher(cleanKey(n)).replaceAll("");

    }



    private static String streamId(String u) {

        int sl = u.lastIndexOf('/');

        String t = sl >= 0 ? u.substring(sl + 1) : u;

        int q = t.indexOf('?');

        if (q >= 0) t = t.substring(0, q);

        int d = t.lastIndexOf('.');

        return d > 0 ? t.substring(0, d) : t;

    }



    private static volatile java.util.Map<String, java.util.List<String[]>> altExternal;

    private static volatile boolean altExtBusy;

    private static String altHdrOverride;



    /** Free public streams shipped in assets/alt_sources.tsv: {key, url, "user-agent~referer"}. Loaded off-UI-thread to prevent ANR. */

    private static java.util.Map<String, java.util.List<String[]>> altExternal(final Context a) {

        java.util.Map<String, java.util.List<String[]>> ready = altExternal;

        if (ready != null) return ready;

        if (!altExtBusy && a != null) {

            altExtBusy = true;

            final Context appCtx = a.getApplicationContext();

            new Thread(new Runnable() {

                @Override public void run() {

                    java.util.Map<String, java.util.List<String[]>> m = new java.util.HashMap<String, java.util.List<String[]>>(4096);

                    try {

                        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(appCtx.getAssets().open("alt_sources.tsv"), "UTF-8"), 65536);

                        String line;

                        while ((line = r.readLine()) != null) {

                            String[] f = line.split("\t", -1);

                            if (f.length < 2) continue;

                            java.util.List<String[]> l = m.get(f[0]);

                            if (l == null) {

                                l = new java.util.ArrayList<String[]>(2);

                                m.put(f[0], l);

                            }

                            l.add(new String[] {f[1], f.length > 2 ? f[2] : ""});

                        }

                        r.close();

                    } catch (Throwable ignore) {

                    } finally {

                        altExternal = m;

                        altExtBusy = false;

                    }

                }

            }, "stv-alt-ext").start();

        }

        return java.util.Collections.emptyMap();

    }



    /** {url, hdr} of the same channel under another stream id, else from the free public list; not tried yet. */

    private static volatile java.util.Map<String, java.util.List<String[]>> altIx;
    private static volatile Object altIxSrc;
    private static volatile boolean altIxBusy;

    /** Ready index, or null while it is being built (then only the free public list is tried). */
    static java.util.Map<String, java.util.List<String[]>> altIndex(Context c) {
        final Context app = c.getApplicationContext();
        final java.util.List<String[]> master = ClaudeIptv.getMasterList(app, ClaudeIptv.LIVE);
        if (master == null) return null;
        if (altIx != null && altIxSrc == master) return altIx;
        if (!altIxBusy) {
            altIxBusy = true;
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        java.util.Map<String, java.util.List<String[]>> m = new java.util.HashMap<String, java.util.List<String[]>>(master.size() * 2);
                        for (String[] it : new java.util.ArrayList<String[]>(master)) {
                            if (it == null || it.length < 3 || it[1] == null || it[2] == null) continue;
                            String key = altKey(it[1]);
                            if (key.length() < 3) continue;
                            java.util.List<String[]> l = m.get(key);
                            if (l == null) { l = new java.util.ArrayList<String[]>(2); m.put(key, l); }
                            l.add(it);
                        }
                        altIx = m;
                        altIxSrc = master;
                    } catch (Throwable ignore) {
                    } finally {
                        altIxBusy = false;
                    }
                }
            }, "stv-alt-index").start();
        }
        return null;
    }

    private static String[] altFor(Context a, String name, String url) {

        String k = altKey(name);

        if (k.length() < 3) return null;

        String me = streamId(url);

        // name -> channels index, built once on a background thread (scanning 15k names here froze the app 20-30s)
        java.util.Map<String, java.util.List<String[]>> ix = altIndex(a);
        java.util.List<String[]> same = ix == null ? null : ix.get(k);
        if (same != null) for (String[] it : same) {

            String id = streamId(it[2]);

            if (id.equals(me) || altTried.contains(id)) continue;

            return new String[] {it[2], it.length > 5 && it[5] != null ? it[5] : ""};

        }

        java.util.Map<String, java.util.List<String[]>> ext = altExternal(a);

        for (String ck : getCandidateKeys(name)) {

            java.util.List<String[]> l = ext.get(ck);

            if (l == null) continue;

            for (String[] e : l) if (!altTried.contains(e[0])) return e;

        }

        return null;

    }



    private static final java.util.HashMap<String, Integer> failCounts = new java.util.HashMap<String, Integer>();



    private static void fail(Context a, String name, String url, int tries, int dir, int skipped) {



        if ((cur == 5 || cur == 4 || cur == 3 || cur == 8) && altCount < 3) {

            altTried.add(streamId(url));

            altTried.add(url);

            String[] alt = altFor(a, name, url);

            if (alt != null) {

                altCount++;

                altCall = true;

                altHdrOverride = alt[1];

                playVideo(a, name, alt[0], 0, dir, skipped);

                return;

            }

        }

        altCount = 0;

        altTried.clear();



        if (cur == 5 && idx >= 0 && idx < shown.size() && shown.get(idx) != null && shown.get(idx).length > 2) {

            String dk = shown.get(idx)[2];

            Integer fc = failCounts.get(dk);

            fc = fc == null ? 1 : fc + 1;

            failCounts.put(dk, fc);

            if (fc >= 2) {

                ClaudeIptv.markDead(a, dk);   // one failure can be a hiccup; only the second marks it dead

                shown = ClaudeIptv.deadLast(shown);
                for (int fi = 0; fi < shown.size(); fi++) {
                    String[] fit = shown.get(fi);
                    if (fit != null && fit.length > 2 && dk != null && dk.equals(fit[2])) { idx = fi; break; }
                }

            }

        }



        if (cur == 4 && idx >= 0 && idx < shown.size() && shown.get(idx) != null && shown.get(idx).length > 2 && shown.get(idx)[2] != null) {
            STV_BAD_URLS.add(shown.get(idx)[2]);
        }

        // If user was zapping channels (swipe next/prev), seamlessly skip dead channel to next working one

        int maxSkip = (cur == 4 || cur == 3) ? 12 : 5;
        if (dir != 0 && skipped < maxSkip && !shown.isEmpty()) {

            int next = (idx + (dir > 0 ? 1 : -1) + shown.size()) % shown.size();

            playShown(a, next, dir, skipped + 1);

            return;

        }



        if (cur == 5) {
            clearTuneSelection();

            try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
            try { ClaudeVideo.stop(); ClaudeVideo.setSurfacesVisible(false); } catch (Throwable ignore) {}
            rescueVideoMode = false;
            restoreVideoPreferredEngine();
            if (wall != null) wall.setVisibility(View.VISIBLE);
            if (dir == 0) {
                iptvBrowse = true;
                if (layer != null && layer.getContext() instanceof Activity) {
                    Activity act = (Activity) layer.getContext();
                    if (!act.isFinishing() && !act.isDestroyed()) gridShow(act, true);
                }
            }
        }

        stopAudio();

        clearTuneSelection();

        showSingleToast(app != null ? app : a, cleanDisplayTitle(name) + (cur == 5 ? ": stream currently offline on server" : cur >= 3 ? " is offline right now" : " is not available right now"));



        refresh();



    }

    private static Toast activeModeToast;

    private static void showSingleToast(Context c, String msg) {
        try {
            if (activeModeToast != null) activeModeToast.cancel();
            activeModeToast = Toast.makeText(c, msg, Toast.LENGTH_SHORT);
            activeModeToast.show();
        } catch (Throwable ignore) {}
    }







    /** Banana-style play/pause button of the IPTV bar (kept in step with every pause/resume). */
    private static TextView bananaPlay;

    /** Banana-style short message in the middle of the picture (speed / quality / ratio changed). */
    private static void flashHud(final String msg) {
        if (tuneHudV != null) tuneHudV.setVisibility(View.GONE);
        if (tuneBars != null) tuneBars.setVisibility(View.GONE);
        if (playCurtain != null) playCurtain.setVisibility(View.GONE);
    }

    private static void syncBananaPlay() {
        if (bananaPlay != null) {
            bananaPlay.setText(paused ? "▶" : "❚❚");
            bananaPlay.invalidate();
        }
        if (mxPlayItem != null && mxPlayItem.getChildCount() > 1) {
            ((ImageView) mxPlayItem.getChildAt(0)).setImageDrawable(new ClaudeIcon(paused ? ClaudeIcon.PLAY : ClaudeIcon.PAUSE, 0x00000000));
            mxLabel(mxPlayItem, paused ? "Play" : "Pause");
        }
    }

    private static LinearLayout mxPlayItem;

    /** One MX-Player style control: icon on a soft glass circle, its current value written under it. */
    private static View mxLockOverlay;
    private static ViewGroup mxRowRef;
    private static final List<View> mxItemsRef = new ArrayList<View>();
    private static boolean mxHinted;
    private static boolean listHinted;
    static void listHint(Activity a) {
        if (true) return;      // owner: no help popup
        listHinted = true;
        try { Toast.makeText(a, "LEFT / RIGHT = Live / Movies / Series, OK = open,  DOWN = channel cards,  UP from the cards = back here", Toast.LENGTH_LONG).show(); } catch (Throwable ignore) {}
    }
    private static void mxHint(Activity a) {
        if (true) return;      // owner: no help popup
        mxHinted = true;
        try { Toast.makeText(a, "UP = Live / Movies / Series   |   2x OK = channel wheel   |   LEFT / RIGHT = buttons", Toast.LENGTH_LONG).show(); } catch (Throwable ignore) {}
    }

    private static void mxUnlock(Activity a) {
        try {
            if (mxLockOverlay != null && mxLockOverlay.getParent() instanceof ViewGroup) ((ViewGroup) mxLockOverlay.getParent()).removeView(mxLockOverlay);
            mxLockOverlay = null;
            if (tapPanel != null) tapPanel.setVisibility(View.VISIBLE);
            Toast.makeText(a, "Unlocked", Toast.LENGTH_SHORT).show();
            keepPanel();
        } catch (Throwable ignore) {}
    }

    /** D-pad on the glass bar: LEFT / RIGHT move along the orbs, OK presses, UP / DOWN / Back close the bar. */
    private static boolean mxBarKey(Activity a, KeyEvent e, int k) {
        if (mxRowRef == null) return false;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean lr = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean close = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_BACK;
        boolean media = k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (!ok && !lr && !close && !media) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (media) {
            if (e.getRepeatCount() == 0) {
                if (k == KeyEvent.KEYCODE_MEDIA_PLAY) setPlayState(a, true);
                else if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) setPlayState(a, false);
                else toggle(a);
                keepPanel();
            }
            return true;
        }
        int n = mxItemsRef.size(), at = -1;
        for (int i = 0; i < n; i++) {
            View it = mxItemsRef.get(i);
            if (it != null && (it.hasFocus() || it.isFocused())) { at = i; break; }
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP) {
            hideInfo();
            if (useIm() || cur == 5 || cur == 3 || cur == 4) {
                iptvBackToGrid(a, true);
                final Activity fa = a;
                IH.removeCallbacksAndMessages("tabsre");
                IH.postAtTime(new Runnable() { @Override public void run() { if (cur == 5 && iptvBrowse && !ClaudeSet.showing()) tabsFocus(fa, true); } }, "tabsdef", android.os.SystemClock.uptimeMillis() + 100);
            } else if (cur == 4 && iptvWheel != null) {
                iptvStripShow(true);
            }
            return true;
        }      // UP = the Live / Movies / Series list
        if (close) { hideInfo(); return true; }
        if (n == 0) return false;
        if (at < 0) { View p = mxPlayItem != null ? mxPlayItem : mxItemsRef.get(0); if (p != null) p.requestFocus(); keepPanel(); return true; }
        if (lr) {
            int to = Math.max(0, Math.min(n - 1, at + (k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)));
            View target = mxItemsRef.get(to);
            if (target != null) target.requestFocus();
            keepPanel();
            return true;
        }
        View curItem = mxItemsRef.get(at);
        if (curItem != null) curItem.performClick();
        keepPanel();
        return true;
    }

    /** Screen lock: touches are swallowed (no accidental taps); press and hold anywhere for 1 second to unlock. */
    private static void mxLockScreen(final Activity a) {
        try {
            if (tapPanel == null || !(tapPanel.getParent() instanceof ViewGroup)) return;
            final ViewGroup host = (ViewGroup) tapPanel.getParent();
            hideInfo();
            tapPanel.setVisibility(View.GONE);
            if (mxLockOverlay != null && mxLockOverlay.getParent() instanceof ViewGroup) ((ViewGroup) mxLockOverlay.getParent()).removeView(mxLockOverlay);
            final FrameLayout ov = new FrameLayout(a);
            ov.setClickable(true);
            ov.setTranslationZ(60f);
            final android.os.Handler lh = new android.os.Handler(android.os.Looper.getMainLooper());
            final Runnable unlock = new Runnable() {
                @Override public void run() {
                    try { if (ov.getParent() instanceof ViewGroup) ((ViewGroup) ov.getParent()).removeView(ov); } catch (Throwable ignore) {}
                    mxLockOverlay = null;
                    tapPanel.setVisibility(View.VISIBLE);
                    Toast.makeText(a, "Unlocked", Toast.LENGTH_SHORT).show();
                }
            };
            final android.widget.TextView badge = new android.widget.TextView(a);
            badge.setText("\uD83D\uDD12  Screen Locked \u2022 Hold 1s to Unlock");
            badge.setTextColor(0xffffffff);
            badge.setTextSize(13f);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            float lden = a.getResources().getDisplayMetrics().density;
            badge.setPadding(Math.round(16 * lden), Math.round(9 * lden), Math.round(16 * lden), Math.round(9 * lden));
            android.graphics.drawable.GradientDrawable lbg = new android.graphics.drawable.GradientDrawable();
            lbg.setColor(0x9a0b1324);
            lbg.setCornerRadius(1000f);
            lbg.setStroke(Math.max(1, Math.round(1.3f * lden)), 0x9938bdf8);
            badge.setBackground(lbg);
            badge.setAlpha(0.95f);
            badge.animate().alpha(0.38f).setStartDelay(1800).setDuration(400).start();
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            blp.bottomMargin = Math.round(28 * lden);
            ov.addView(badge, blp);
            ov.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent e) {
                    int ac = e.getActionMasked();
                    if (ac == MotionEvent.ACTION_DOWN) {
                        badge.animate().cancel();
                        badge.setAlpha(1f);
                        lh.postDelayed(unlock, 1000);
                    } else if (ac == MotionEvent.ACTION_UP || ac == MotionEvent.ACTION_CANCEL) {
                        lh.removeCallbacks(unlock);
                        badge.animate().alpha(0.38f).setStartDelay(1200).setDuration(400).start();
                    }
                    return true;
                }
            });
            host.addView(ov, new FrameLayout.LayoutParams(-1, -1));
            mxLockOverlay = ov;
            Toast.makeText(a, "Locked: hold OK for 1 second (or press Back) to unlock", Toast.LENGTH_LONG).show();
        } catch (Throwable ignore) {}
    }

    private static android.graphics.drawable.Drawable crystalGlassOrb(final float den, final int sz) {
        return new android.graphics.drawable.Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.Path clip = new android.graphics.Path();
            private final RectF oval = new RectF();
            private Shader bgG, sheenG, botG, rimG;
            private float lastR = -1f;
            @Override public void draw(Canvas cv) {
                android.graphics.Rect b = getBounds();
                float cx = b.exactCenterX(), cy = b.exactCenterY();
                float rad = Math.min(b.width(), b.height()) / 2f - 1.5f * den;
                if (rad <= 2f) return;
                if (rad != lastR) {
                    lastR = rad;
                    clip.reset();
                    clip.addCircle(cx, cy, rad, android.graphics.Path.Direction.CW);
                    bgG = new LinearGradient(cx - rad * 0.45f, cy - rad, cx + rad * 0.45f, cy + rad,
                            new int[] {0x2cffffff, 0x16ffffff, 0x0cffffff}, new float[] {0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
                    sheenG = new LinearGradient(0f, cy - rad, 0f, cy - rad * 0.02f,
                            new int[] {0x52ffffff, 0x18ffffff, 0x00ffffff}, new float[] {0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
                    botG = new LinearGradient(0f, cy + rad * 0.22f, 0f, cy + rad,
                            0x00ffffff, 0x26ffffff, Shader.TileMode.CLAMP);
                    rimG = new LinearGradient(0f, cy - rad, 0f, cy + rad,
                            new int[] {0xaaffffff, 0x58ffffff, 0x82ffffff}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                }
                p.setStyle(Paint.Style.FILL);
                p.setShader(bgG);
                cv.drawCircle(cx, cy, rad, p);
                cv.save();
                cv.clipPath(clip);
                p.setShader(sheenG);
                oval.set(cx - rad * 0.92f, cy - rad * 1.02f, cx + rad * 0.92f, cy - rad * 0.02f);
                cv.drawOval(oval, p);
                p.setShader(botG);
                oval.set(cx - rad * 0.8f, cy + rad * 0.28f, cx + rad * 0.8f, cy + rad * 1.05f);
                cv.drawOval(oval, p);
                cv.restore();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, 1.45f * den));
                p.setShader(rimG);
                cv.drawCircle(cx, cy, rad, p);
                p.setShader(null);
            }
            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(android.graphics.ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    private static LinearLayout mxItem(Activity a, LinearLayout row, int icon, String label, View.OnClickListener l, int slotSide, int orbSide, int leftGap) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setClickable(true);
        box.setFocusable(true);
        box.setOnClickListener(l);
        box.setOnFocusChangeListener(new View.OnFocusChangeListener() {      // TV remote: the focused orb grows and gets a bright ring
            @Override public void onFocusChange(View v, boolean has) {
                View o = ((ViewGroup) v).getChildAt(0);
                v.animate().scaleX(has ? 1.18f : 1f).scaleY(has ? 1.18f : 1f).setDuration(120).start();
                if (o != null) {
                    android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
                    ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    ring.setStroke(Math.max(2, Math.round(2.5f * v.getResources().getDisplayMetrics().density)), has ? 0xFFFFD54F : 0x00000000);
                    ring.setColor(0x00000000);
                    Object tag = o.getTag();
                    android.graphics.drawable.Drawable base = tag instanceof android.graphics.drawable.Drawable ? (android.graphics.drawable.Drawable) tag : o.getBackground();
                    if (!(tag instanceof android.graphics.drawable.Drawable)) o.setTag(base);
                    o.setBackground(has ? new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {base, ring}) : base);
                }
            }
        });
        final android.util.DisplayMetrics mdm = a.getResources().getDisplayMetrics();
        final float den = mdm.density;
        int pad = Math.max(1, Math.round(1f * den));
        box.setPadding(pad, pad, pad, pad);
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new ClaudeIcon(icon, 0x00000000, icon == ClaudeIcon.HEART ? 0xffff2448 : 0xffffffff));
        int ip = Math.max(Math.round(4f * den), Math.round(orbSide * 0.22f));
        iv.setPadding(ip, ip, ip, ip);
        iv.setBackground(crystalGlassOrb(den, orbSide));      // cut-glass / crystal-glass orb matching YT Banana Player
        box.addView(iv, new LinearLayout.LayoutParams(orbSide, orbSide));
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextColor(0xffffffff);
        tv.setIncludeFontPadding(false);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(8f * den, Math.min(10f * den, slotSide * 0.185f)));
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setMaxWidth(slotSide);
        tv.setGravity(Gravity.CENTER);
        tv.setShadowLayer(6f, 0f, 1.5f, 0xff000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = Math.max(1, Math.round(1.5f * den));
        box.addView(tv, tlp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(slotSide, slotSide);
        if (leftGap > 0) blp.leftMargin = leftGap;
        row.addView(box, blp);      // uniform 1:1 square slot & identical gap
        return box;
    }

    /** Lists every audio track of what is playing (Hindi, English, ...) and switches to the one tapped. Works for Live, S.TV, Movies and Series. */
    private static void showAudioPicker(final Activity a, final LinearLayout item) {
        try {
            final java.util.List<String> names = useIm() ? ClaudeImPlayer.getAudioTrackList() : ClaudeVideo.getAudioTrackList();
            if (names == null || names.size() < 2) {
                Toast.makeText(a, names == null || names.isEmpty() ? "No audio tracks yet, try again in a moment" : "Only one audio language in this stream: " + names.get(0), Toast.LENGTH_SHORT).show();
                return;
            }
            final String[] items = names.toArray(new String[0]);
            int curTrack = Math.max(0, useIm() ? ClaudeImPlayer.getSelectedAudioTrackIndex() : ClaudeVideo.getSelectedAudioTrackIndex());
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK);
            b.setTitle("Audio language");
            b.setSingleChoiceItems(items, curTrack, new android.content.DialogInterface.OnClickListener() {
                @Override public void onClick(android.content.DialogInterface d, int which) {
                    if (useIm()) ClaudeImPlayer.selectAudioTrackIndex(which);
                    else ClaudeVideo.selectAudioTrackIndex(which);
                    mxLabel(item, items[which]);
                    flashHud("Audio  " + items[which]);
                    d.dismiss();
                }
            });
            android.app.AlertDialog dlg = b.create();
            ClaudeHome.attachTvSettingsKey(dlg, a);
            ClaudeDialog.show(dlg);
        } catch (Throwable t) {
            Toast.makeText(a, "Audio list not available", Toast.LENGTH_SHORT).show();
        }
    }

    private static void mxLabel(LinearLayout box, String text) {
        if (box != null && box.getChildCount() > 1 && box.getChildAt(1) instanceof TextView) ((TextView) box.getChildAt(1)).setText(text);
    }

    private static LinearLayout mxRatioBox;

    /** A16b: the Ratio item and pill always show the real active ratio (e.g. "Stretch" after the forced Stretch default). */
    static void syncRatioLabels() {
        try {
            if (mxRatioBox != null) mxLabel(mxRatioBox, ratioShort());
            if (ratioPill != null) {
                String[] names = useIm() ? ClaudeImPlayer.RATIO_NAMES : ClaudeVideo.RATIO_NAMES;
                int rIdx = useIm() ? ClaudeImPlayer.ratio : ClaudeVideo.ratio;
                ratioPill.setText("Ratio · " + names[Math.min(names.length - 1, rIdx)]);
            }
        } catch (Throwable ignore) {}
    }

    private static String ratioShort() {
        String[] names = useIm() ? ClaudeImPlayer.RATIO_NAMES : ClaudeVideo.RATIO_NAMES;
        int rIdx = useIm() ? ClaudeImPlayer.ratio : ClaudeVideo.ratio;
        String r = names[Math.min(names.length - 1, rIdx)];
        // 2026-11-28: the four zoom levels all showed "Zoom" (label looked stuck); "Real Picture" is the Fit mode
        if (r.startsWith("Real")) return "Fit";
        if (r.startsWith("Zoom")) return r.replace("(", "").replace(")", "");
        int sp = r.indexOf(' ');
        return sp > 0 ? r.substring(0, sp) : r;
    }

    private static void setPlayState(Context a, boolean wantPlay) {
        if (wantPlay) {
            if (!playing || paused) toggle(a);
        } else {
            if (playing && !paused) toggle(a);
        }
    }

    private static void toggle(Context a) {
        try { toggleInner(a); } finally { syncBananaPlay(); }
    }

    private static void toggleInner(Context a) {



        if (!playing) {



            if (idx >= 0 && idx < shown.size()) playShown(a, idx, 0, 0);



            else if (!shown.isEmpty()) playShown(a, 0, 1, 0);



            return;



        }



        paused = !paused;



        if (useIm()) {
            ClaudeImPlayer.setPlaying(!paused);
        } else if (cur >= 3 || ClaudeVideo.active()) {
            ClaudeVideo.setPlaying(!paused);
        } else if (paused) {

            if (mp != null) try { mp.pause(); } catch (Throwable ignore) {}

        } else {

            // Resuming a live radio/music stream: mp.start() does not restart a dropped live stream,
            // so replay the current station instead (fixes "play does nothing after pause").
            if (idx >= 0 && idx < shown.size()) { playShown(a, idx, 0, 0); return; }
            else if (mp != null) try { mp.start(); } catch (Throwable ignore) {}

        }



        refresh();



        if (cur >= 3 && !panelUp()) showOverlay(true);          // Pause / Play inside the single-tap panel must not close it



    }







    private static void highlight(boolean scroll) {

        if (iptvWheel != null) {
            iptvWheel.refreshRings();
            if (scroll && idx >= 0 && iptvWheel.sameList()) iptvWheel.setCenter(idx, true);
            return;
        }

        if (bubbles == null) return;



        for (int i = 0; i < bubbles.getChildCount(); i++) {



            View b = bubbles.getChildAt(i);



            boolean on = playing && nowUrl != null && nowUrl.equals(b.getTag());



            View c = b.findViewWithTag("c");



            if (c != null) {



                c.setScaleX(on ? 1.14f : 1f);



                c.setScaleY(on ? 1.14f : 1f);



                c.setAlpha(on || !playing || cur >= 3 ? 1f : 0.8f);



                if (c instanceof ImageView) {



                    GradientDrawable ring = null;



                    if (on) {



                        ring = new GradientDrawable();



                        ring.setShape(GradientDrawable.RECTANGLE);



                        ring.setCornerRadius(Math.max(14f, c.getWidth() * 0.20f));



                        ring.setStroke(7, 0xffffffff);



                    }



                    ((ImageView) c).setForeground(ring);



                }



            }



            if (on && scroll && bubScroll != null) {



                final View bb = b;



                bubScroll.post(new Runnable() {



                    @Override public void run() {



                        final HorizontalScrollView bs = bubScroll;
                        if (bs == null) return;
                        bs.smoothScrollTo(Math.max(0, bb.getLeft() - bs.getWidth() / 2 + bb.getWidth() / 2), 0);



                    }



                });



            }



        }



    }







    private static int vivid(int c, float minS, float v) {



        float[] hsv = new float[3];



        Color.colorToHSV(c, hsv);



        hsv[1] = Math.max(hsv[1], minS);



        hsv[2] = v;



        return Color.HSVToColor(hsv);



    }







    private static int lum(int c) {



        return (int) (0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255));



    }







    private static void applyTheme() {



        if (layer == null || bigIcon == null) return;



        Context a = layer.getContext();



        if (playing && idx >= 0 && idx < shown.size()) {



            String[] f = shown.get(idx);



            Object[] t = theme.get(f[2]);



            int pal = PAL[(f[1].hashCode() & 0x7fffffff) % PAL.length];



            int fillC = t == null ? pal : (Integer) t[2];



            int base = (t != null && fillC != 0xffeeeef3 && lum(fillC) < 215) ? fillC : (t == null ? pal : (Integer) t[1]);   // white / light logo background: use the logo's own main colour instead



            if (lum(base) > 215) base = pal;



            // clean flat background in the logo's own colour (no blur, no watermark)



            layer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,



                    new int[] {base, ClaudeGloss.mix(base, 0xff000000, 0.07f)}));



            if (wm != null) {                       // the selected channel's own logo, big and sharp behind everything



                android.graphics.Bitmap wb = t == null ? null : (android.graphics.Bitmap) t[0];



                wm.setImageBitmap(wb);



                wm.setScaleType(ImageView.ScaleType.FIT_CENTER);



                wm.setPadding(s(a, 60), s(a, 220), s(a, 60), s(a, 330));



                wm.setAlpha(wb == null || wb.getWidth() < 420 ? 0f : 0.4f);      // a small logo would only look blurry when enlarged



            }



            boolean light = lum(base) > 165;



            int tx = light ? 0xff1c1c24 : 0xffffffff, tx2 = light ? 0xff4a4a56 : 0xffeeeeee;



            if (nameV != null) nameV.setTextColor(tx);



            if (subV != null) subV.setTextColor(tx2);



            if (statV != null) statV.setTextColor(tx);



            android.graphics.Bitmap bm = t == null ? initialsBmp(f[1]) : (android.graphics.Bitmap) t[0];



            int fill = t == null ? pal : (Integer) t[2];



            bigIcon.setImageDrawable(null);



            bigIcon.setImageBitmap(bm);



            int pd = s(a, t == null ? 70 : 8);



            bigIcon.setPadding(pd, pd, pd, pd);



            bigIcon.setBackground(new ClaudeGloss(fill, true, 0));



        } else {



            int m = cur;



            if (nameV != null) nameV.setTextColor(0xffffffff);



            if (subV != null) subV.setTextColor(0xfffff0e8);



            if (statV != null) statV.setTextColor(0xffffffff);



            layer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,



                    m == 1 ? new int[] {0xffff9a3c, 0xffef5a4f, 0xffd6336c} : new int[] {0xff8e4cf0, 0xffc13db8, 0xffe0359f}));



            if (wm != null) wm.setImageBitmap(null);



            bigIcon.setImageBitmap(null);



            bigIcon.setImageDrawable(new ClaudeIcon(m == 1 ? ClaudeIcon.RADIO : ClaudeIcon.MUSIC, modeColor(m)));



            int pd = s(a, 80);



            bigIcon.setPadding(pd, pd, pd, pd);



            bigIcon.setBackground(new ClaudeGloss(modeColor(m), true, 0));



        }



    }







    /** The chosen theme also paints the section backgrounds. */



    public static void applyBg(Activity a) {



        ClaudeHome.applyBg(a);



        if (wall != null) wall.setImageDrawable(ClaudeSet.bgFor(a));



    }







    private static void refresh() {



        applyTheme();



        if (wall != null) wall.setVisibility((cur >= 3 && playing) ? View.GONE : View.VISIBLE);



if (nameV != null) {



            if (playing && idx >= 0 && idx < shown.size()) nameV.setText(cur == 5 ? cleanDisplayTitle(shown.get(idx)[1]) : shown.get(idx)[1]);



            else nameV.setText(cur >= 3 ? "Pick a channel" : "Pick a station");



        }



        if (subV != null && playing && idx >= 0 && idx < shown.size()) subV.setText(shown.get(idx)[0] + (cur == 1 ? "  ·  Live radio" : cur == 2 ? "  ·  Live music" : cur == 5 ? "  ·  " + shown.get(idx)[4] : "  ·  Live TV"));



        if (statV != null) statV.setText(!playing ? "" : !ready ? "" : paused ? "Paused" : "Now playing");



        if (cur >= 3) {            // video sections show no text over the picture; a single tap shows the programme card instead



            if (nameV != null) nameV.setText("");



            if (subV != null) subV.setText("");



            if (statV != null && !statV.isClickable()) statV.setText("");



        }



        if (playBtn != null) playBtn.setImageDrawable(new ClaudeIcon(playing && !paused ? ClaudeIcon.PAUSE : ClaudeIcon.PLAY, modeColor(cur == 0 ? 1 : cur)));



        highlight(false);



        if (app != null) ClaudeAudioService.sync(app);



    }







    /** Opens IPTV (or updates the active IPTV browse view) on targetTab with the selected category/filter applied. */
    public static void openIptvFiltered(final Activity a, final int targetTab, final String country, final String language, final String genre, final String catId) {
        if (a == null) return;
        final String coun = (country == null || "All Countries".equalsIgnoreCase(country) || "All".equalsIgnoreCase(country)) ? "" : country.trim();
        final String lang = (language == null || "All Languages".equalsIgnoreCase(language) || "All".equalsIgnoreCase(language)) ? "" : language.trim();
        final String gen = (genre == null || "All Categories".equalsIgnoreCase(genre) || "All".equalsIgnoreCase(genre)) ? "" : genre.trim();
        final String cid = (catId == null) ? "" : catId.trim();
        final int tab = (targetTab == ClaudeIptv.MOVIES || targetTab == ClaudeIptv.SERIES || targetTab == ClaudeIptv.RADIO || targetTab == ClaudeIptv.FAV)
                ? targetTab : ClaudeIptv.LIVE;

        ClaudeIptv.filterCountry = coun;
        ClaudeIptv.filterLang = lang;
        ClaudeIptv.filterGenre = gen;
        ClaudeIptv.catId = cid;
        ClaudeIptv.tab = tab;
        List<String[]> tc = ClaudeIptv.TAB_CATS_CACHE.get(tab);
        if (tc != null && !tc.isEmpty()) ClaudeIptv.cats = tc;
        ClaudeIptv.save(a.getApplicationContext());

        ClaudeYt.forceClose(a);
        ClaudeHome.hide(a);
        if (cur != 5) {
            set(a, 5);
            return;
        }
        iptvBrowse = true;
        showOverlay(true);
        applyBrowse();
        tabsPaint();
        updateIptvHeader();
        applyFilter(a, coun, lang, gen, cid);
    }

    private static volatile int filterSeq = 0; private static final java.util.concurrent.ExecutorService FILTER_EXEC = java.util.concurrent.Executors.newSingleThreadExecutor();
    public static void applyFilter(final Activity a, final String country, final String language, final String genre, final String catId) {



        final String coun = (country == null || "All Countries".equalsIgnoreCase(country) || "All".equalsIgnoreCase(country)) ? "" : country.trim();



        final String lang = (language == null || "All Languages".equalsIgnoreCase(language) || "All".equalsIgnoreCase(language)) ? "" : language.trim();



        final String gen = (genre == null || "All Categories".equalsIgnoreCase(genre) || "All".equalsIgnoreCase(genre)) ? "" : genre.trim();



        final String cid = (catId == null) ? "" : catId.trim();







        ClaudeIptv.filterCountry = coun;



        ClaudeIptv.filterLang = lang;



        ClaudeIptv.filterGenre = gen;



        ClaudeIptv.catId = cid;







        if (cur == 4 || cur == 3 || cur == 8) {



            // S.TV Mode: filter all channels
            String wheelKeepUrl = null;
            String wheelKeepName = null;
            if (cur == 4 && overlayOn && iptvWheel != null && shown != null && !shown.isEmpty()) {
                int oldSel = iptvWheel.selected();
                if (oldSel >= 0 && oldSel < shown.size()) {
                    String[] oldItem = shown.get(oldSel);
                    if (oldItem != null) {
                        if (oldItem.length > 2) wheelKeepUrl = oldItem[2];
                        if (oldItem.length > 1) wheelKeepName = oldItem[1];
                    }
                }
            }



            shown = new ArrayList<String[]>();



            for (String[] f : all) {



                if (f == null || f.length < 2) continue;



                String cName = f.length > 4 ? f[4] : (f.length > 0 ? f[0] : "");



                String sName = f[1];



                if (matchesFilter(cName, sName, coun, lang, gen)) {



                    shown.add(f);



                }



            }



            updateSharedLogos();



            idx = -1;



            for (int i = 0; i < shown.size(); i++) { String[] si = shown.get(i); if (si != null && si.length > 2 && si[2] != null && si[2].equals(nowUrl)) idx = i; }



            if (bubbles != null) {



                bubbles.removeAllViews();



                int maxBub = Math.min(shown.size(), 60);
            if (iptvWheel != null) {
                iptvWheel.reload();
                if (!shown.isEmpty() && (wheelKeepUrl != null || wheelKeepName != null)) {
                    int wheelMatch = -1;
                    if (wheelKeepUrl != null) {
                        for (int i = 0; i < shown.size(); i++) {
                            String[] si = shown.get(i);
                            if (si != null && si.length > 2 && wheelKeepUrl.equals(si[2])) { wheelMatch = i; break; }
                        }
                    }
                    if (wheelMatch < 0 && wheelKeepName != null) {
                        for (int i = 0; i < shown.size(); i++) {
                            String[] si = shown.get(i);
                            if (si != null && si.length > 1 && wheelKeepName.equals(si[1])) { wheelMatch = i; break; }
                        }
                    }
                    if (wheelMatch >= 0) iptvWheel.setCenter(wheelMatch, false);
                }
            } else for (int i = 0; i < maxBub; i++) bubbles.addView(bubble(a, i));



                if (bubScroll != null) bubScroll.scrollTo(0, 0);
        if (stripPipe != null) stripPipe.invalidate();



            }



            return;



        }







        // IPTV Mode (cur == 5)



        if (ClaudeIptv.tab == ClaudeIptv.FAV || ClaudeIptv.tab == ClaudeIptv.RADIO) {



            ClaudeIptv.tab = ClaudeIptv.LIVE;



        }



        final int targetTab = ClaudeIptv.tab;







        StringBuilder sb = new StringBuilder();



        if (coun.length() > 0) sb.append(coun);



        if (lang.length() > 0) {



            if (sb.length() > 0) sb.append(" • ");



            sb.append(lang);



        }



        if (gen.length() > 0) {



            if (sb.length() > 0) sb.append(" • ");



            sb.append(gen);



        }



        if (cid.length() > 0 && gen.length() == 0) {



            if (sb.length() > 0) sb.append(" • ");



            sb.append(ClaudeIptv.catName(cid));



        }



        if (sb.length() == 0) sb.append("All ").append(ClaudeIptv.TABS[targetTab]);



        ClaudeIptv.view = sb.toString();







        final Runnable doFilter = new Runnable() {



            @Override public void run() {



                if (cid.length() > 0 && gen.length() == 0 && coun.length() == 0 && lang.length() == 0) {



                    ClaudeIptv.loadItems(targetTab, cid, new ClaudeIptv.Cb() {



                        @Override public void done(boolean ok, String msg) {
                            if (cur != 5 || ClaudeIptv.tab != targetTab) return;



                            iptvStatus(ok ? ClaudeIptv.view + " • " + ClaudeIptv.items.size() + " items" : "Could not load");



                            tabsPaint();
                            iptvChips(a);
                            updateIptvHeader();



                            showLang(a, "");



                        }



                    });



                    return;



                }







                List<String[]> base = ClaudeIptv.getMasterList(a, targetTab);



                if (base == null || base.isEmpty()) {



                    base = ClaudeIptv.items;



                }



                // Snapshot on caller thread so loader mutations can't cause CME
                final List<String[]> snap = (base == null) ? new java.util.ArrayList<String[]>() : new java.util.ArrayList<String[]>(base);
                final int mySeq = ++filterSeq;
                FILTER_EXEC.execute(new Runnable() { @Override public void run() {
                List<String[]> filtered0 = null;
                try {
                List<String[]> filtered = new java.util.ArrayList<String[]>();
                for (String[] it : snap) {



                    if (it == null || it.length < 2) continue;



                    String cName = it[0] != null ? it[0] : "";



                    String sName = it[1] != null ? it[1] : "";



                    if (matchesFilter(cName, sName, coun, lang, gen)) {



                        filtered.add(it);



                    }



                }



                if (targetTab == ClaudeIptv.LIVE) {
                    sortChannels(filtered);
                }







                filtered0 = ClaudeIptv.deadLast(filtered);
                } catch (Throwable t) { filtered0 = new java.util.ArrayList<String[]>(); }
                final List<String[]> result = filtered0;
                a.runOnUiThread(new Runnable() { @Override public void run() {
                if (mySeq != filterSeq) return;
                if (cur != 5 || ClaudeIptv.tab != targetTab) return;
                List<String[]> filtered = result;
                ClaudeIptv.items = filtered;



                ClaudeIptv.inSeries = false;



                iptvStatus(ClaudeIptv.view + " • " + filtered.size() + " items");



                tabsPaint();
                iptvChips(a);
                updateIptvHeader();



                showLang(a, "");
                } });
                } });



            }



        };







        List<String[]> cached = ClaudeIptv.getMasterList(a, targetTab);



        if (cached != null && !cached.isEmpty()) {



            doFilter.run();



        } else {



            iptvStatus("Loading streams…");



            ClaudeIptv.loadItems(targetTab, "", new ClaudeIptv.Cb() {



                @Override public void done(boolean ok, String msg) {
                    if (cur != 5 || ClaudeIptv.tab != targetTab) return;



                    doFilter.run();



                }



            });



        }



    }















    public static boolean matchesCountry(String catName, String streamName, String country) {



        if (country == null || country.length() == 0 || "All".equalsIgnoreCase(country) || "All Countries".equalsIgnoreCase(country)) {



            return true;



        }



        String[] kx = ClaudeIptv.classify(catName, streamName);



        if (kx != null) return kx[0].equalsIgnoreCase(country.trim());



        String c = fastClean(catName);



        String s = fastClean(streamName);



        String co = country.toLowerCase(java.util.Locale.US).trim();







        if ("india".equals(co)) {



            return c.contains(" in ") || c.contains(" india ") || c.contains(" indian ") || c.contains(" hindi ") ||



                   c.contains(" punjabi ") || c.contains(" tamil ") || c.contains(" telugu ") || c.contains(" malayalam ") ||



                   c.contains(" bengali ") || c.contains(" marathi ") || c.contains(" gujarati ") || c.contains(" kannada ") ||



                   c.contains(" bhojpuri ") || c.contains(" odia ") || c.contains(" asian ") ||



                   s.contains(" in ") || s.contains(" india ") || s.contains(" indian ") || s.contains(" hindi ") ||



                   s.contains(" punjabi ") || s.contains(" tamil ") || s.contains(" telugu ") || s.contains(" malayalam ") ||



                   s.contains(" bengali ") || s.contains(" marathi ") || s.contains(" gujarati ") || s.contains(" kannada ") ||



                   s.contains(" bhojpuri ") || s.contains(" odia ") ||



                   s.contains(" star plus ") || s.contains(" zee ") || s.contains(" sony ") || s.contains(" colors ") ||



                   s.contains(" aaj tak ") || s.contains(" abp ") || s.contains(" ndtv ") || s.contains(" dd ") || s.contains(" ptc ") ||



                   s.contains(" pogo ") || s.contains(" hungama ") || s.contains(" nick ");



        }



        if ("united states".equals(co) || "usa".equals(co) || "us".equals(co)) {



            return c.contains(" us ") || c.contains(" usa ") || c.contains(" united states ") || c.contains(" american ") ||



                   s.contains(" us ") || s.contains(" usa ") ||



                   s.contains(" cnn ") || s.contains(" hbo ") || s.contains(" fox ") || s.contains(" nbc ") || s.contains(" cbs ") || s.contains(" abc ");



        }



        if ("united kingdom".equals(co) || "uk".equals(co)) {



            return c.contains(" uk ") || c.contains(" united kingdom ") || c.contains(" british ") ||



                   s.contains(" uk ") ||



                   s.contains(" bbc ") || s.contains(" itv ") || s.contains(" sky ");



        }



        if ("canada".equals(co) || "ca".equals(co)) {



            return c.contains(" ca ") || c.contains(" can ") || c.contains(" canada ") || c.contains(" canadian ") ||



                   s.contains(" ca ") || s.contains(" can ") || s.contains(" tsn ") || s.contains(" cbc ");



        }



        if ("australia".equals(co) || "au".equals(co)) {



            return c.contains(" au ") || c.contains(" aus ") || c.contains(" australia ") || c.contains(" nz ") || c.contains(" new zealand ") ||



                   s.contains(" au ") || s.contains(" aus ") || s.contains(" foxtel ") || s.contains(" optus ");



        }



        if ("pakistan".equals(co) || "pk".equals(co)) {



            return c.contains(" pk ") || c.contains(" pak ") || c.contains(" pakistan ") ||



                   s.contains(" pk ") || s.contains(" pak ") || s.contains(" ary ") || s.contains(" geo ") || s.contains(" hum ");



        }



        if ("uae & arab world".equals(co) || "arabic".equals(co) || "ar".equals(co) || "uae".equals(co)) {



            return c.contains(" ar ") || c.contains(" arab ") || c.contains(" arabic ") || c.contains(" uae ") || c.contains(" saudi ") ||



                   s.contains(" ar ") || s.contains(" arab ") || s.contains(" arabic ") || s.contains(" uae ") ||



                   s.contains(" mbc ") || s.contains(" al jazeera ") || s.contains(" bein ") || s.contains(" osn ") || s.contains(" rotana ");



        }



        if ("bangladesh".equals(co) || "bd".equals(co)) {



            return c.contains(" bd ") || c.contains(" bangladesh ") || c.contains(" bangla ") ||



                   s.contains(" bd ") || s.contains(" somoy ") || s.contains(" ntv bd ") || s.contains(" jamuna ");



        }



        if ("afghanistan".equals(co) || "af".equals(co)) {



            return c.contains(" af ") || c.contains(" afg ") || c.contains(" afghan ") || c.contains(" afghanistan ") ||



                   s.contains(" af ") || s.contains(" tolo ") || s.contains(" ariana ");



        }



        if ("germany".equals(co) || "de".equals(co)) {



            return c.contains(" de ") || c.contains(" germany ") || c.contains(" deutsch ") || c.contains(" german ") || c.contains(" at ") || c.contains(" austria ") ||



                   s.contains(" de ") || s.contains(" zdf ") || s.contains(" ard ") || s.contains(" rtl ");



        }



        if ("france".equals(co) || "fr".equals(co)) {



            return c.contains(" fr ") || c.contains(" france ") || c.contains(" french ") ||



                   s.contains(" fr ") || s.contains(" canal ") || s.contains(" tf1 ");



        }



        if ("italy".equals(co) || "it".equals(co)) {



            return c.contains(" it ") || c.contains(" italy ") || c.contains(" italia ") || c.contains(" italian ") ||



                   s.contains(" it ") || s.contains(" rai ");



        }



        if ("spain".equals(co) || "es".equals(co)) {



            return c.contains(" es ") || c.contains(" spain ") || c.contains(" spanish ") || c.contains(" latino ") ||



                   s.contains(" es ") || s.contains(" movistar ") || s.contains(" tve ");



        }



        if ("portugal".equals(co) || "pt".equals(co)) {



            return c.contains(" pt ") || c.contains(" portugal ") || c.contains(" portuguese ") ||



                   s.contains(" pt ") || s.contains(" rtp ") || s.contains(" sic ") || s.contains(" tvi ");



        }



        if ("netherlands".equals(co) || "nl".equals(co)) {



            return c.contains(" nl ") || c.contains(" netherlands ") || c.contains(" dutch ") || c.contains(" be ") || c.contains(" belgium ") ||



                   s.contains(" nl ") || s.contains(" nos ") || s.contains(" ziggo ");



        }



        if ("turkey".equals(co) || "tr".equals(co)) {



            return c.contains(" tr ") || c.contains(" turkey ") || c.contains(" turkish ") ||



                   s.contains(" tr ") || s.contains(" trt ") || s.contains(" atv ");



        }



        if ("russia".equals(co) || "ru".equals(co)) {



            return c.contains(" ru ") || c.contains(" russia ") || c.contains(" russian ") ||



                   s.contains(" ru ") || s.contains(" match ") || s.contains(" pervy ");



        }



        if ("ukraine".equals(co) || "ua".equals(co)) {



            return c.contains(" ua ") || c.contains(" ukraine ") || c.contains(" ukrainian ") || s.contains(" ua ");



        }



        if ("poland".equals(co) || "pl".equals(co)) {



            return c.contains(" pl ") || c.contains(" poland ") || c.contains(" polish ") || c.contains(" polska ") ||



                   s.contains(" pl ") || s.contains(" tvp ") || s.contains(" polsat ");



        }



        if ("romania".equals(co) || "ro".equals(co)) {



            return c.contains(" ro ") || c.contains(" romania ") || c.contains(" romanian ") || s.contains(" ro ");



        }



        if ("greece".equals(co) || "gr".equals(co)) {



            return c.contains(" gr ") || c.contains(" greece ") || c.contains(" greek ") || s.contains(" gr ");



        }



        if ("sweden".equals(co) || "se".equals(co)) {



            return c.contains(" se ") || c.contains(" sweden ") || c.contains(" swedish ") || s.contains(" se ");



        }



        if ("norway".equals(co) || "no".equals(co)) {



            return c.contains(" no ") || c.contains(" norway ") || c.contains(" norwegian ") || s.contains(" no ");



        }



        if ("denmark".equals(co) || "dk".equals(co)) {



            return c.contains(" dk ") || c.contains(" denmark ") || c.contains(" danish ") || s.contains(" dk ");



        }



        if ("finland".equals(co) || "fi".equals(co)) {



            return c.contains(" fi ") || c.contains(" finland ") || c.contains(" finnish ") || s.contains(" fi ");



        }



        if ("iran".equals(co) || "ir".equals(co)) {



            return c.contains(" ir ") || c.contains(" iran ") || c.contains(" persian ") || c.contains(" farsi ") || s.contains(" ir ");



        }



        if ("israel".equals(co) || "il".equals(co)) {



            return c.contains(" il ") || c.contains(" israel ") || c.contains(" hebrew ") || s.contains(" il ");



        }



        if ("china".equals(co) || "cn".equals(co)) {



            return c.contains(" cn ") || c.contains(" china ") || c.contains(" chinese ") || s.contains(" cn ") || s.contains(" cctv ");



        }



        if ("japan".equals(co) || "jp".equals(co)) {



            return c.contains(" jp ") || c.contains(" japan ") || c.contains(" japanese ") || s.contains(" jp ") || s.contains(" nhk ");



        }



        if ("korea".equals(co) || "kr".equals(co)) {



            return c.contains(" kr ") || c.contains(" korea ") || c.contains(" korean ") || s.contains(" kr ") || s.contains(" kbs ");



        }



        if ("indonesia".equals(co) || "id".equals(co)) {



            return c.contains(" id ") || c.contains(" indonesia ") || c.contains(" indonesian ") || s.contains(" id ");



        }



        if ("malaysia".equals(co) || "my".equals(co)) {



            return c.contains(" my ") || c.contains(" malaysia ") || c.contains(" malay ") || s.contains(" my ") || s.contains(" astro ");



        }



        if ("thailand".equals(co) || "th".equals(co)) {



            return c.contains(" th ") || c.contains(" thailand ") || c.contains(" thai ") || s.contains(" th ");



        }



        if ("vietnam".equals(co) || "vn".equals(co)) {



            return c.contains(" vn ") || c.contains(" vietnam ") || c.contains(" vietnamese ") || s.contains(" vn ");



        }



        if ("philippines".equals(co) || "ph".equals(co)) {



            return c.contains(" ph ") || c.contains(" philippines ") || c.contains(" filipino ") || c.contains(" tagalog ") || s.contains(" ph ");



        }



        if ("brazil".equals(co) || "br".equals(co)) {



            return c.contains(" br ") || c.contains(" brazil ") || c.contains(" brasil ") || s.contains(" br ") || s.contains(" globo ");



        }



        if ("mexico".equals(co) || "mx".equals(co)) {



            return c.contains(" mx ") || c.contains(" mexico ") || c.contains(" mexican ") || s.contains(" mx ");



        }



        if ("argentina".equals(co)) {



            return c.contains(" argentina ") || s.contains(" argentina ");



        }



        if ("colombia".equals(co)) {



            return c.contains(" colombia ") || s.contains(" colombia ");



        }



        if ("chile".equals(co) || "cl".equals(co)) {



            return c.contains(" cl ") || c.contains(" chile ") || s.contains(" cl ");



        }



        if ("south africa".equals(co) || "za".equals(co)) {



            return c.contains(" za ") || c.contains(" south africa ") || s.contains(" za ") || s.contains(" supersport ");



        }



        if ("egypt".equals(co) || "eg".equals(co)) {



            return c.contains(" eg ") || c.contains(" egypt ") || c.contains(" egyptian ") || s.contains(" eg ");



        }



        if ("nepal & sri lanka".equals(co) || "nepal".equals(co) || "sri lanka".equals(co) || "np".equals(co) || "lk".equals(co)) {



            return c.contains(" np ") || c.contains(" nepal ") || c.contains(" lk ") || c.contains(" sri lanka ") || c.contains(" sinhala ") ||



                   s.contains(" np ") || s.contains(" lk ");



        }



        if ("adult / 18+".equals(co) || "adult".equals(co) || "18+".equals(co) || "xxx".equals(co)) {



            String text = c + s;



            return text.contains(" adult ") || text.contains(" 18 ") || text.contains(" xxx ") ||



                   text.contains(" porn ") || text.contains(" sex ") || text.contains(" erotic ") ||



                   text.contains(" nsfw ") || text.contains(" playboy ") || text.contains(" hustler ") ||



                   text.contains(" brazzers ") || text.contains(" redlight ") || text.contains(" for adult ") ||



                   text.contains(" uncensored ") || text.contains(" hot ");



        }







        return c.contains(" " + co + " ") || s.contains(" " + co + " ");



    }







    static boolean matchesLanguage(String catName, String streamName, String lang) {



        String[] kx = ClaudeIptv.classify(catName, streamName);



        if (kx != null) return kx[1].equalsIgnoreCase(lang.trim());



        String c = fastClean(catName);



        String s = fastClean(streamName);



        String l = lang.toLowerCase(java.util.Locale.US).trim();







        if ("punjabi".equals(l)) {



            return c.contains(" punjabi ") || c.contains(" punjab ") || c.contains(" pb ") ||



                   s.contains(" punjabi ") || s.contains(" punjab ") || s.contains(" ptc ") ||



                   s.contains(" fateh ") || s.contains(" chardi ") || s.contains(" mh1 ") || s.contains(" zee punjabi ");



        }



        if ("hindi".equals(l)) {



            return c.contains(" hindi ") || c.contains(" india ") || c.contains(" in ") || c.contains(" national ") ||



                   s.contains(" hindi ") || s.contains(" aaj tak ") || s.contains(" star ") || s.contains(" sony ") ||



                   s.contains(" zee ") || s.contains(" colors ") || s.contains(" abp ") || s.contains(" ndtv ") ||



                   s.contains(" dangal ") || s.contains(" sab ");



        }



        if ("english".equals(l)) {



            return c.contains(" english ") || c.contains(" us ") || c.contains(" usa ") || c.contains(" uk ") ||



                   s.contains(" english ") || s.contains(" cnn ") || s.contains(" bbc ") || s.contains(" fox ");



        }



        if ("tamil".equals(l)) return c.contains(" tamil ") || s.contains(" tamil ") || s.contains(" sun tv ") || s.contains(" vijay ");



        if ("telugu".equals(l)) return c.contains(" telugu ") || s.contains(" telugu ") || s.contains(" maa tv ") || s.contains(" etv ");



        if ("malayalam".equals(l)) return c.contains(" malayalam ") || s.contains(" malayalam ") || s.contains(" asianet ");



        if ("bengali".equals(l)) return c.contains(" bengali ") || c.contains(" bangla ") || s.contains(" bengali ") || s.contains(" bangla ");



        if ("marathi".equals(l)) return c.contains(" marathi ") || s.contains(" marathi ") || s.contains(" zee 24 taas ");



        if ("gujarati".equals(l)) return c.contains(" gujarati ") || s.contains(" gujarati ");



        if ("urdu".equals(l)) return c.contains(" urdu ") || s.contains(" urdu ") || s.contains(" ary ") || s.contains(" geo ");



        if ("kannada".equals(l)) return c.contains(" kannada ") || s.contains(" kannada ");



        if ("bhojpuri".equals(l)) return c.contains(" bhojpuri ") || s.contains(" bhojpuri ");



        if ("odia".equals(l)) return c.contains(" odia ") || c.contains(" oriya ") || s.contains(" odia ") || s.contains(" oriya ");







        return c.contains(" " + l + " ") || s.contains(" " + l + " ");



    }







    private static String shortQual(String q) {
        if (q == null || q.isEmpty()) return "Auto";
        String low = q.toLowerCase(java.util.Locale.US);
        if (low.contains("4k") || low.contains("2160")) return "4K";
        if (low.contains("1080") || low.contains("fhd")) return "1080p";
        if (low.contains("720")) return "720p";
        if (low.contains("480")) return "480p";
        if (low.startsWith("auto")) return "Auto";
        int sp = q.indexOf(' ');
        return sp > 0 ? q.substring(0, sp) : q;
    }

    private static boolean genreBucketMatches(String bucket, String queryLower) {
        if (bucket == null || bucket.isEmpty()) return false;
        String b = bucket.toLowerCase(java.util.Locale.US);
        if (b.equals(queryLower)) return true;
        if (queryLower.contains("entertain") && b.contains("entertain")) return true;
        if (queryLower.contains("mov") && b.contains("mov")) return true;
        if (queryLower.contains("news") && b.contains("news")) return true;
        if (queryLower.contains("sport") && b.contains("sport")) return true;
        if (queryLower.contains("music") && b.contains("music")) return true;
        if (queryLower.contains("devot") && b.contains("devot")) return true;
        if (queryLower.contains("kid") && b.contains("kid")) return true;
        if (queryLower.contains("doc") && b.contains("doc")) return true;
        if (queryLower.contains("gener") && b.contains("gener")) return true;
        if (queryLower.contains("adult") && b.contains("adult")) return true;
        if ((queryLower.contains("4k") || queryLower.contains("uhd")) && (b.contains("4k") || b.contains("uhd"))) return true;
        return false;
    }

    static boolean matchesGenre(String catName, String streamName, String genre) {
        if (genre == null) return true;
        String g = genre.toLowerCase(java.util.Locale.US).trim();
        if (g.isEmpty() || "all".equals(g) || "all categories".equals(g)) return true;

        String text = fastClean(catName) + fastClean(streamName);

        // Resolution / quality filters must inspect stream & group names directly even inside classified groups.
        if ("4k".equals(g) || "4k uhd".equals(g)) {
            return text.contains(" 4k ") || text.contains(" uhd ") || text.contains(" 2160 ") || text.contains(" 2160p ");
        }
        if ("2k".equals(g) || g.contains("2k") || "fhd".equals(g) || "1080p".equals(g)) {
            return text.contains(" 2k ") || text.contains(" fhd ") || text.contains(" full hd ")
                    || text.contains(" 1080 ") || text.contains(" 1080p ") || text.contains(" 1440 ");
        }
        if ("hd".equals(g) || "hd channels".equals(g)) {
            return text.contains(" hd ") || text.contains(" 720 ") || text.contains(" 720p ")
                    || text.contains(" fhd ") || text.contains(" 1080 ") || text.contains(" 1080p ");
        }
        if (g.contains("4k") || g.contains("uhd")) {
            return text.contains(" 4k ") || text.contains(" uhd ") || text.contains(" 2160 ")
                    || text.contains(" fhd ") || text.contains(" hd ");
        }

        String[] kx = ClaudeIptv.classify(catName, streamName);
        if (kx != null) return genreBucketMatches(kx[2], g);







        if (g.contains("adult") || g.contains("18") || g.contains("xxx") || g.contains("porn")) {



            return text.contains(" adult ") || text.contains(" 18 ") || text.contains(" xxx ") ||



                   text.contains(" porn ") || text.contains(" sex ") || text.contains(" erotic ") ||



                   text.contains(" nsfw ") || text.contains(" playboy ") || text.contains(" hustler ") ||



                   text.contains(" brazzers ") || text.contains(" redlight ") || text.contains(" for adult ") ||



                   text.contains(" uncensored ") || text.contains(" hot ");



        }



        if (g.contains("news")) {



            return text.contains(" news ") || text.contains(" samachar ") || text.contains(" khabar ") ||



                   text.contains(" aaj tak ") || text.contains(" abp ") || text.contains(" ndtv ") ||



                   text.contains(" india tv ") || text.contains(" republic ") || text.contains(" cnbc ") ||



                   text.contains(" times now ") || text.contains(" bbc ") || text.contains(" cnn ") ||



                   text.contains(" ptc news ") || text.contains(" news18 ") || text.contains(" tv9 ") ||



                   text.contains(" tez ") || text.contains(" sudarshan ");



        }



        if (g.contains("sport") || g.contains("cricket")) {



            return text.contains(" sport ") || text.contains(" sports ") || text.contains(" cricket ") ||



                   text.contains(" football ") || text.contains(" fifa ") || text.contains(" tennis ") ||



                   text.contains(" star sports ") || text.contains(" sony ten ") || text.contains(" sony six ") ||



                   text.contains(" ten 1 ") || text.contains(" ten 2 ") || text.contains(" ten 3 ") ||



                   text.contains(" sports18 ") || text.contains(" sports 18 ") || text.contains(" dd sports ") ||



                   text.contains(" willow ") || text.contains(" espn ") || text.contains(" sky sports ") ||



                   text.contains(" ptv sports ") || text.contains(" astro cricket ");



        }



        if (g.contains("movie") || g.contains("cinema")) {



            return text.contains(" movie ") || text.contains(" movies ") || text.contains(" cinema ") ||



                   text.contains(" film ") || text.contains(" films ") || text.contains(" star gold ") ||



                   text.contains(" zee cinema ") || text.contains(" sony max ") || text.contains(" colors cineplex ") ||



                   text.contains(" b4u movies ") || text.contains(" goldmines ") || text.contains(" zee bollywood ") ||



                   text.contains(" zee classic ") || text.contains(" zee action ") || text.contains(" star utsav movies ") || text.contains(" pitaara ") || text.contains(" manoranjan ");



        }



        if (g.contains("entertainment")) {



            return text.contains(" entertainment ") || text.contains(" plus ") || text.contains(" colors ") ||



                   text.contains(" zee tv ") || text.contains(" star plus ") || text.contains(" star bharat ") ||



                   text.contains(" sony tv ") || text.contains(" sab ") || text.contains(" sony pal ") ||



                   text.contains(" zee anmol ") || text.contains(" dangal ") || text.contains(" shemaroo ") ||



                   text.contains(" big magic ") || text.contains(" bindass ") || text.contains(" ptc punjabi ");



        }



        if (g.contains("music")) {



            return text.contains(" music ") || text.contains(" 9xm ") || text.contains(" jalwa ") ||



                   text.contains(" jhakaas ") || text.contains(" tashan ") || text.contains(" mtv ") ||



                   text.contains(" zoom ") || text.contains(" b4u music ") || text.contains(" mastiii ") ||



                   text.contains(" mh1 ") || text.contains(" balle balle ");



        }



        if (g.contains("devotion") || g.contains("religio")) {



            return text.contains(" devotion ") || text.contains(" devotional ") || text.contains(" bhajan ") ||



                   text.contains(" aastha ") || text.contains(" sanskar ") || text.contains(" sadhna ") ||



                   text.contains(" shradha ") || text.contains(" gurbani ") || text.contains(" fateh ") ||



                   text.contains(" chardi ") || text.contains(" amrit ") || text.contains(" peace ") ||



                   text.contains(" darshan ") || text.contains(" divya ") || text.contains(" arihant ");



        }



        if (g.contains("kid") || g.contains("cartoon") || g.contains("animat")) {



            return text.contains(" kid ") || text.contains(" kids ") || text.contains(" cartoon ") ||



                   text.contains(" cartoons ") || text.contains(" animation ") || text.contains(" pogo ") ||



                   text.contains(" nick ") || text.contains(" nickelodeon ") || text.contains(" disney ") ||



                   text.contains(" hungama ") || text.contains(" sonic ") || text.contains(" gubbare ") ||



                   text.contains(" chutti ") || text.contains(" kushi ") || text.contains(" kochu ") ||



                   text.contains(" baby ") || text.contains(" toon ") || text.contains(" anime ");



        }



        if (g.contains("docu") || g.contains("science") || g.contains("nature")) {



            return text.contains(" docu ") || text.contains(" documentary ") || text.contains(" discovery ") ||



                   text.contains(" nat geo ") || text.contains(" national geographic ") || text.contains(" animal planet ") ||



                   text.contains(" history ") || text.contains(" tlc ") || text.contains(" epic ") || text.contains(" science ");



        }



        if (g.contains("educat") || g.contains("learn") || g.contains("knowledge")) {



            return text.contains(" educat ") || text.contains(" education ") || text.contains(" gyan ") ||



                   text.contains(" swayyam ") || text.contains(" vidya ") || text.contains(" edusat ");



        }



        if (g.contains("comedy")) {



            return text.contains(" comedy ") || text.contains(" laughter ") || text.contains(" hasya ");



        }



        if (g.contains("life") || g.contains("travel") || g.contains("fashion")) {



            return text.contains(" lifestyle ") || text.contains(" travel ") || text.contains(" fashion ") ||



                   text.contains(" fyi ") || text.contains(" fox life ");



        }



        if (g.contains("business") || g.contains("finance")) {



            return text.contains(" business ") || text.contains(" cnbc ") || text.contains(" et now ") ||



                   text.contains(" zee business ");



        }



        if (g.contains("cook") || g.contains("food")) {



            return text.contains(" cook ") || text.contains(" food ") || text.contains(" khana ") ||



                   text.contains(" chef ") || text.contains(" rasoi ");



        }



        if (g.contains("4k") || g.contains("uhd")) {



            return text.contains(" 4k ") || text.contains(" uhd ");



        }



        if (g.contains("region") || g.contains("state")) {



            return text.contains(" dd ") || text.contains(" regional ") || text.contains(" state ");



        }



        if (g.contains("classic") || g.contains("retro")) {



            return text.contains(" classic ") || text.contains(" retro ") || text.contains(" 90s ");



        }



        if (g.contains("action") || g.contains("thrill")) {



            return text.contains(" action ") || text.contains(" thriller ");



        }



        if (g.contains("crime") || g.contains("law")) {



            return text.contains(" crime ") || text.contains(" mystery ") || text.contains(" investigation ");



        }



        return false;



    }







    public static String fastClean(String s) {



        if (s == null || s.isEmpty()) return " ";



        int len = s.length();



        char[] out = new char[len + 2];



        out[0] = ' ';



        int pos = 1;



        boolean lastWasSpace = true;



        for (int i = 0; i < len; i++) {



            char ch = s.charAt(i);



            if (ch >= 'A' && ch <= 'Z') ch = (char)(ch + 32);



            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {



                out[pos++] = ch;



                lastWasSpace = false;



            } else if (!lastWasSpace) {



                out[pos++] = ' ';



                lastWasSpace = true;



            }



        }



        if (!lastWasSpace) out[pos++] = ' ';



        return new String(out, 0, pos);



    }







    public static boolean matchesFilter(String catName, String streamName, String country, String lang, String genre) {



        if (country != null && country.length() > 0 && !"All".equalsIgnoreCase(country) && !"All Countries".equalsIgnoreCase(country)) {



            if (!matchesCountry(catName, streamName, country)) return false;



        }



        if (lang != null && lang.length() > 0 && !"All".equalsIgnoreCase(lang) && !"All Languages".equalsIgnoreCase(lang)) {



            if (!matchesLanguage(catName, streamName, lang)) return false;



        }



        if (genre != null && genre.length() > 0 && !"All".equalsIgnoreCase(genre) && !"All Categories".equalsIgnoreCase(genre)) {



            if (!matchesGenre(catName, streamName, genre)) return false;



        }



        return true;



    }







    public static boolean matchesFilter(String catName, String streamName, String lang, String genre) {



        return matchesFilter(catName, streamName, "", lang, genre);



    }







    public static void refreshTheme(final Activity a) {



        if (a == null) return;



        a.runOnUiThread(new Runnable() {



            @Override public void run() {



                if (wall != null) {



                    wall.setImageDrawable(ClaudeSet.bgFor(a));



                    wall.invalidate();



                }



                if (bigIcon != null && (cur == 1 || cur == 2)) {



                    int ac = ClaudeSet.accent(ClaudeSet.themeIdx(a));



                    bigIcon.setBackground(new ClaudeGloss(ac, true, 0));



                    bigIcon.invalidate();



                }



                if (bubbles != null) {



                    for (int i = 0; i < bubbles.getChildCount(); i++) {



                        bubbles.getChildAt(i).invalidate();



                    }



                }



            }



        });



    }







}





