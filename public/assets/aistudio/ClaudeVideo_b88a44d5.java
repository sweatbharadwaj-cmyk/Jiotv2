package com.jio.jioplay.jiotvplustwo;







import android.content.Context;



import android.media.MediaPlayer;



import android.net.Uri;



import android.os.Handler;



import android.os.Looper;



import android.view.SurfaceView;



import android.view.View;



import android.view.ViewGroup;



import android.widget.FrameLayout;







import java.lang.reflect.InvocationHandler;



import java.lang.reflect.Method;



import java.lang.reflect.Proxy;



import java.util.HashMap;



import java.util.Map;



import java.util.concurrent.ExecutorService;



import java.util.concurrent.Executors;







/**



 * Unified High-Performance Playback Engine Architecture.



 * Features 5 distinct native & embedded engines:



 *  0: Inbuilt VLC Media Player (Hardware 4K / TS Engine, native LibVLC)



 *  1: AndroidX Media3 ExoPlayer (Hardware A/V, MediaCodec accelerated)



 *  2: AndroidX Media3 ExoPlayer (Universal Software / FFmpeg Fallback)



 *  3: Direct MPEG-TS Streamer (Low-Latency raw TS Engine)



 *  4: Native Android MediaPlayer (Hardware Stagefright / Codec2)



 *



 * Full aspect ratio control (Auto, Fit, Fill, Stretch, 16:9, 4:3, 21:9, Zoom),



 * Audio-delay synchronization (-100ms to +200ms), and automated seamless fallback.



 */



final class ClaudeVideo {



    private ClaudeVideo() {}







    interface CB {



        void ready();



        void error(String code);



    }







    /** Letterboxes or scales the video surface to the stream's chosen aspect ratio. */



    private static final ExecutorService BG_POOL = Executors.newSingleThreadExecutor();







    static final class Host extends FrameLayout {



        private float ar = 16f / 9f;



        final SurfaceView sv;







        Host(Context c) {



            super(c);



            setBackgroundColor(0xff000000);



            sv = new SurfaceView(c);



            sv.setClickable(false);



            sv.setFocusable(false);



            sv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {



                @Override public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {



                    int sw = right - left;



                    int sh = bottom - top;



                    if (sw > 0 && sh > 0) {



                        updateVlcWindowSize(sw, sh);



                    }



                }



            });



            addView(sv, new FrameLayout.LayoutParams(-1, -1));



        }







        void setAspect(float a) {



            if (a > 0.1f && Math.abs(a - ar) > 0.001f) {



                ar = a;



                requestLayout();



            }



        }







        @Override protected void onMeasure(int wSpec, int hSpec) {



            int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);



            int vw = w, vh = h;



            if (ClaudeVideo.ratio == 1) {



                // 1 = Stretch (Full Display: edge-to-edge, zero black borders)



                vw = w; vh = h;



            } else if (ClaudeVideo.ratio == 2) {



                // 2 = Zoom (125%)



                vw = Math.round(w * 1.25f); vh = Math.round(h * 1.25f);



            } else if (ClaudeVideo.ratio == 3) {



                // 3 = Zoom (150%)



                vw = Math.round(w * 1.50f); vh = Math.round(h * 1.50f);



            } else if (ClaudeVideo.ratio == 4) {



                // 4 = Zoom (180%)



                vw = Math.round(w * 1.80f); vh = Math.round(h * 1.80f);



            } else if (ClaudeVideo.ratio == 5) {



                // 5 = Zoom (200%)



                vw = Math.round(w * 2.00f); vh = Math.round(h * 2.00f);



            } else {



                // 0 = Real Picture (Original aspect ratio)



                vh = Math.round(w / ar);



                if (vh > h) { vh = h; vw = Math.round(h * ar); }



                else { vw = w; }



            }



            vw = (vw + 1) & ~1;



            vh = (vh + 1) & ~1;



            setMeasuredDimension(w, h);



            sv.measure(MeasureSpec.makeMeasureSpec(vw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(vh, MeasureSpec.EXACTLY));



        }







        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {



            int w = r - l, h = b - t;



            int vw = sv.getMeasuredWidth(), vh = sv.getMeasuredHeight();



            int x = (w - vw) / 2, y = (h - vh) / 2;



            sv.layout(x, y, x + vw, y + vh);



            updateVlcWindowSize(vw, vh);



        }



    }







    static void updateVlcWindowSize(int w, int h) {



        if (vlcPlayer != null && w > 0 && h > 0) {



            try {



                Object vout = vlcPlayer.getClass().getMethod("getVLCVout").invoke(vlcPlayer);



                if (vout != null) {



                    vout.getClass().getMethod("setWindowSize", int.class, int.class).invoke(vout, w, h);



                }



            } catch (Throwable ignore) {}



        }



    }







    // User options (Settings > Video & HUD controls)



    static int ratio = 1;        // Default 1 = Stretch (Full Display, zero black letterboxing)



    static int speedIdx = 1;     // 0.5x 1x 1.25x 1.5x 2x



    static int quality = 0;      // 0 Auto, 1 1080p, 2 720p, 3 4K, 4 480p



    /** VLC decoder, picked in Video Player+: 0 HW+ (hardware video, default), 1 HW (hardware only), 2 SW (software). */
    static int vlcDecoder = 0;
    static int playerEngine = 1; // 1 AndroidX Media3 ExoPlayer (Hardware A/V, MediaCodec accelerated)



    static int audioDelayIdx = 0;// 0ms, +50ms, +100ms, +200ms, -50ms, -100ms



    static int decoderMode = 0;  // 0 Auto Hardware, 1 Hardware Only, 2 Software Safe







    static final float[] SPEEDS = {0.5f, 1f, 1.25f, 1.5f, 2f};



    static final String[] RATIO_NAMES = {



        "Real Picture", "Stretch (Full Display)", "Zoom (125%)",



        "Zoom (150%)", "Zoom (180%)", "Zoom (200%)"



    };



    static final String[] QUAL = {"Best (Adaptive)", "1080p (FHD)", "720p (HD)", "4K (2160p)", "480p (SD)"};



    static final String[] ENGINES = {



        "Inbuilt VLC Media Player (Hardware 4K / TS Engine)",



        "ExoPlayer Hardware A/V (Adaptive Ultra HD)",



        "ExoPlayer Universal Codecs (Software Fallback)",



        "Direct MPEG-TS Streamer (Low Latency)",



        "Native Android MediaPlayer"



    };



    static final String[] DELAY_NAMES = {"0ms (Sync)", "+50ms", "+100ms", "+200ms", "-50ms", "-100ms"};



    static final int[] DELAY_VALS = {0, 50, 100, 200, -50, -100};



    static final int[] QH = {Integer.MAX_VALUE, 1080, 720, 2160, 480};







    // VLC Inbuilt Engine Instances



    private static Object vlcInstance = null;



    private static Object vlcPlayer = null;



    private static Object vlcMedia = null;



    private static boolean vlcPlaying = false;



    private static boolean vlcHasVideo = false;

    private static int vlcReconnectTries = 0;
    private static Runnable vlcReconnectTask = null;

    /** Delayed audio pick that is skipped when playback stopped or the player changed meanwhile. */
    private static void postAudioPick(long delay) {
        final Object ep = player, vp = vlcPlayer;
        H.postDelayed(new Runnable() { @Override public void run() {
            if (stopped || player != ep || vlcPlayer != vp) return;
            autoSelectBestAudioTrack();
        } }, delay);
    }



    private static Runnable vlcTimeoutRunnable = null;



    private static Runnable exoTimeoutRunnable = null;







    // Native MediaPlayer Instance



    private static MediaPlayer sysPlayer = null;



    private static boolean sysPlaying = false;







    // Media3 ExoPlayer Instance



    private static Object player;

    private static java.lang.ref.WeakReference<SurfaceView> lastSurfaceView;
    private static java.lang.ref.WeakReference<SurfaceView> lastFixedSv;
    private static int lastFixedW = -1, lastFixedH = -1;
    private static final java.util.concurrent.ConcurrentHashMap<String, Class<?>> CLASS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<String, Class<?>>();



    private static Host host;



    private static final Handler H = new Handler(Looper.getMainLooper());



    private static CB activeCb;







    private static Object activeHttpFactory = null;



    private static long bufStart;



    private static int bufCount;



    private static boolean everReady;
    private static Runnable rebufferTimeoutRunnable;







    /** True for the app's own ExoPlayer (IPTV / S.TV / Video Player): the Jio TV watchdog must never pause or stop it. */

    static boolean isOwn(Object p) {

        return p != null && p == player;

    }



    static Object buildMediaItem(String url) {



        try {



            Class<?> mic = c("androidx.media3.common.MediaItem$Builder");



            Object bld = mic.getConstructor().newInstance();



            mic.getMethod("setUri", Uri.class).invoke(bld, toUri(url));



            if (url != null && (url.contains(".m3u8") || url.contains(".m3u"))) {   // a raw .ts under /live/ must NOT be forced to HLS



                mic.getMethod("setMimeType", String.class).invoke(bld, "application/x-mpegURL");



            } else if (url != null && url.contains(".mpd")) {



                mic.getMethod("setMimeType", String.class).invoke(bld, "application/dash+xml");




            } else if (url != null && (url.endsWith(".ts") || url.contains(".ts?"))) {

                mic.getMethod("setMimeType", String.class).invoke(bld, "video/mp2t");

            }



            try {
                Class<?> lcb = c("androidx.media3.common.MediaItem$LiveConfiguration$Builder");
                Object lcObj = lcb.getConstructor().newInstance();
                // 2s behind live left no room for a slow segment: stay ~8s behind (up to 20s) so playback doesn't stall
                lcb.getMethod("setTargetOffsetMs", long.class).invoke(lcObj, 8000L);
                lcb.getMethod("setMinOffsetMs", long.class).invoke(lcObj, 4000L);
                lcb.getMethod("setMaxOffsetMs", long.class).invoke(lcObj, 20000L);
                lcb.getMethod("setMinPlaybackSpeed", float.class).invoke(lcObj, 0.97f);
                lcb.getMethod("setMaxPlaybackSpeed", float.class).invoke(lcObj, 1.03f);
                Object lcBuilt = lcb.getMethod("build").invoke(lcObj);
                mic.getMethod("setLiveConfiguration", c("androidx.media3.common.MediaItem$LiveConfiguration")).invoke(bld, lcBuilt);
            } catch (Throwable ignoreLc) {}
            return mic.getMethod("build").invoke(bld);



        } catch (Throwable e) {



            try {



                return c("androidx.media3.common.MediaItem").getMethod("fromUri", Uri.class).invoke(null, toUri(url));



            } catch (Throwable ignore) {



                return null;



            }



        }



    }







    // Fallback and tracking



    private static int fallbackCount = 0;



    private static String lastUrl = "";



    private static String lastHdr = "";







    static void setEngine(int e) {

        preferredEngine = e;
        playerEngine = (e < 0) ? 1 : e;
        save("preferred_engine", e);
        save("player_engine", playerEngine);

    }







    static void cycleEngine() {

        playerEngine = (playerEngine + 1) % ENGINES.length;
        preferredEngine = playerEngine;
        save("preferred_engine", preferredEngine);
        save("player_engine", playerEngine);

    }







    static void cycleRatio() {



        ratio = (ratio + 1) % RATIO_NAMES.length;



        save("ratio", ratio);



        applyRatio();



    }







    static void setRatio(int r) {



        ratio = r;



        save("ratio", r);



        applyRatio();



    }







    static void cycleQuality() {



        quality = (quality + 1) % QUAL.length;



        save("quality", quality);



        applyQuality(bg ? 480 : quality == 0 ? 2160 : QH[quality]);



    }







    static void setQuality(int q) {



        quality = q;



        save("quality", q);



        applyQuality(QH[q]);



    }







    static void cycleAudioDelay() {



        audioDelayIdx = (audioDelayIdx + 1) % DELAY_NAMES.length;



        save("audio_delay", audioDelayIdx);



        applyAudioDelay();



    }







    static void setAudioDelay(int idx) {



        audioDelayIdx = idx;



        save("audio_delay", audioDelayIdx);



        applyAudioDelay();



    }







    static void setSpeed(int i) {



        speedIdx = i;



        save("speed", i);



        applySpeed();



    }







    static void load(Context c) {



        try {



            android.content.SharedPreferences sp = c.getSharedPreferences("stv_video", Context.MODE_PRIVATE);



            ratio = sp.getInt("ratio", 1);



            if (ratio < 0 || ratio >= RATIO_NAMES.length) ratio = 1;



            speedIdx = 1; // live TV always starts at normal 1.0x speed



            quality = sp.getInt("quality", 0);



            preferredEngine = sp.getInt("preferred_engine", -1);
            playerEngine = sp.getInt("player_engine", 1);



            audioDelayIdx = sp.getInt("audio_delay", 0);



            decoderMode = sp.getInt("decoder_mode", 0);



        } catch (Throwable ignore) {



        }



    }







    private static void save(String k, int v) {



        try {



            if (ClaudeX.ctx != null) ClaudeX.ctx.getSharedPreferences("stv_video", Context.MODE_PRIVATE).edit().putInt(k, v).apply();



        } catch (Throwable ignore) {



        }



    }







    static void applyRatio() {



        try {



            if (host != null) {



                host.post(new Runnable() {



                    @Override public void run() {



                        if (host != null) {



                            host.requestLayout();



                            if (host.sv != null) host.sv.requestLayout();



                        }



                    }



                });



            }



            if (player != null) {



                Class<?> pl = c("androidx.media3.common.Player");



                int scalingMode = (ratio >= 1) ? 2 : 1; // 2: CROP/FILL, 1: FIT



                try {



                    pl.getMethod("setVideoScalingMode", int.class).invoke(player, scalingMode);



                } catch (Throwable ignore) {}



            }



            if (vlcPlayer != null) {



                try {



                    Class<?> mpClass = vlcPlayer.getClass();



                    int hw = host != null && host.getWidth() > 0 ? host.getWidth() : 2800;



                    int hh = host != null && host.getHeight() > 0 ? host.getHeight() : 2000;



                    // ALWAYS keep setScale(0f) so LibVLC fits the SurfaceView measured by Host layout



                    mpClass.getMethod("setScale", float.class).invoke(vlcPlayer, 0f);



                    if (ratio == 0) {



                        mpClass.getMethod("setAspectRatio", String.class).invoke(vlcPlayer, (String) null);



                    } else {



                        mpClass.getMethod("setAspectRatio", String.class).invoke(vlcPlayer, hw + ":" + hh);



                    }



                } catch (Throwable ignore) {}



            }



        } catch (Throwable ignore) {}



    }







    static void applyAudioDelay() {



        if (vlcPlayer != null) {



            try {



                long delayUs = (long) DELAY_VALS[audioDelayIdx] * 1000L;



                vlcPlayer.getClass().getMethod("setAudioDelay", long.class).invoke(vlcPlayer, delayUs);



            } catch (Throwable ignore) {}



        }



    }







    static void applySpeed() {



        try {



            if (player != null) c("androidx.media3.common.Player").getMethod("setPlaybackSpeed", float.class).invoke(player, SPEEDS[speedIdx]);



            if (vlcPlayer != null) vlcPlayer.getClass().getMethod("setRate", float.class).invoke(vlcPlayer, SPEEDS[speedIdx]);



            if (sysPlayer != null && android.os.Build.VERSION.SDK_INT >= 23) {



                try {



                    sysPlayer.setPlaybackParams(sysPlayer.getPlaybackParams().setSpeed(SPEEDS[speedIdx]));



                } catch (Throwable ignore) {}



            }



        } catch (Throwable ignore) {



        }



    }







    // ---- audio language for ExoPlayer (VLC is handled below): Discovery in English -> Hindi etc.

    /** {group, trackIndex, label} for every playable audio track of an ExoPlayer, in order. */

    static java.util.List<Object[]> exoAudioTracks(Object p) {

        java.util.List<Object[]> out = new java.util.ArrayList<Object[]>();

        if (p == null) return out;

        try {

            Object tracks = c("androidx.media3.common.Player").getMethod("getCurrentTracks").invoke(p);

            java.util.List<?> groups = (java.util.List<?>) tracks.getClass().getMethod("getGroups").invoke(tracks);

            for (Object g : groups) {

                int type = (Integer) g.getClass().getMethod("getType").invoke(g);

                if (type != 1) continue;                       // C.TRACK_TYPE_AUDIO

                int len = g.getClass().getField("length").getInt(g);

                for (int i = 0; i < len; i++) {

                    boolean ok = (Boolean) g.getClass().getMethod("isTrackSupported", int.class).invoke(g, i);

                    if (!ok) continue;

                    Object f = g.getClass().getMethod("getTrackFormat", int.class).invoke(g, i);

                    String lang = (String) f.getClass().getField("language").get(f);

                    String label = (String) f.getClass().getField("label").get(f);

                    int ch = f.getClass().getField("channelCount").getInt(f);

                    String name = label != null && label.length() > 0 ? label : langName(lang);

                    if (ch > 2) name += " " + (ch == 6 ? "5.1" : ch + "ch");

                    boolean sel = (Boolean) g.getClass().getMethod("isTrackSelected", int.class).invoke(g, i);

                    out.add(new Object[] {g, i, name, sel});

                }

            }

        } catch (Throwable ignore) {

        }

        return out;

    }



    static String langName(String l) {

        if (l == null || l.length() == 0 || "und".equals(l)) return "Default";

        try {

            String n = new java.util.Locale(l).getDisplayLanguage(java.util.Locale.ENGLISH);

            return n == null || n.length() == 0 ? l : n;

        } catch (Throwable e) {

            return l;

        }

    }



    /** Switches an ExoPlayer to its next audio track; returns the new track's name or null. */

    static String exoNextAudio(Object p) {

        java.util.List<Object[]> l = exoAudioTracks(p);

        if (l.size() <= 1) return l.isEmpty() ? null : (String) l.get(0)[2];

        int cur = 0;

        for (int i = 0; i < l.size(); i++) if ((Boolean) l.get(i)[3]) cur = i;

        Object[] nx = l.get((cur + 1) % l.size());

        try {

            Class<?> pl = c("androidx.media3.common.Player");

            Object params = pl.getMethod("getTrackSelectionParameters").invoke(p);

            Object b = params.getClass().getMethod("buildUpon").invoke(params);

            Object tg = nx[0].getClass().getMethod("getMediaTrackGroup").invoke(nx[0]);

            Object ov = c("androidx.media3.common.TrackSelectionOverride").getConstructor(c("androidx.media3.common.TrackGroup"), int.class).newInstance(tg, nx[1]);

            b.getClass().getMethod("setOverrideForType", c("androidx.media3.common.TrackSelectionOverride")).invoke(b, ov);

            pl.getMethod("setTrackSelectionParameters", c("androidx.media3.common.TrackSelectionParameters")).invoke(p, b.getClass().getMethod("build").invoke(b));

            return (String) nx[2];

        } catch (Throwable e) {

            android.util.Log.w("STV_AUDIO", "exoNextAudio " + e);

            return null;

        }

    }



    static String getAudioTrackName() {

        if (player != null && vlcPlayer == null) {

            for (Object[] t : exoAudioTracks(player)) if ((Boolean) t[3]) return (String) t[2];

            return "Default";

        }

        if (vlcPlayer != null) {



            try {



                Class<?> mpClass = vlcPlayer.getClass();



                int cur = (Integer) mpClass.getMethod("getAudioTrack").invoke(vlcPlayer);



                if (cur <= 0) return "Muted";



                Object tracksObj = mpClass.getMethod("getAudioTracks").invoke(vlcPlayer);



                if (tracksObj != null && tracksObj.getClass().isArray()) {



                    Object[] arr = (Object[]) tracksObj;



                    for (Object td : arr) {



                        if (td == null) continue;



                        int id = td.getClass().getField("id").getInt(td);



                        if (id == cur) {

                            String name = (String) td.getClass().getField("name").get(td);

                            if (name != null) {

                                if (name.contains("[") && name.contains("]")) {

                                    int s = name.indexOf('['), e = name.indexOf(']');

                                    if (e > s) return name.substring(s + 1, e);

                                }

                                if (!name.toLowerCase().startsWith("track ") && name.trim().length() > 0) return name;

                            }

                            if (vlcMedia != null) {
                                try {
                                    int tc = (Integer) vlcMedia.getClass().getMethod("getTrackCount").invoke(vlcMedia);
                                    for (int ti = 0; ti < tc; ti++) {
                                        Object tr = vlcMedia.getClass().getMethod("getTrack", int.class).invoke(vlcMedia, ti);
                                        if (tr != null && tr.getClass().getField("type").getInt(tr) == 1 && tr.getClass().getField("id").getInt(tr) == id) {
                                            Object lObj = tr.getClass().getField("language").get(tr);
                                            if (lObj != null) {
                                                String l = lObj.toString().trim();
                                                if (l.equalsIgnoreCase("hin") || l.equalsIgnoreCase("hi")) return "Hindi";
                                                if (l.equalsIgnoreCase("eng") || l.equalsIgnoreCase("en")) return "English";
                                                if (l.equalsIgnoreCase("tam")) return "Tamil";
                                                if (l.equalsIgnoreCase("tel")) return "Telugu";
                                                if (l.equalsIgnoreCase("ben")) return "Bengali";
                                                if (l.equalsIgnoreCase("mar")) return "Marathi";
                                                if (l.length() > 0) return l;
                                            }
                                        }
                                    }
                                } catch (Throwable ignoreTr) {}
                            }

                            if (name != null && name.trim().length() > 0) return name;

                        }






                    }



                }



                return "Track " + cur;



            } catch (Throwable ignore) {}



        }



        return "Stereo";



    }







    static void cycleAudioTrack() {

        if (player != null && vlcPlayer == null) {

            exoNextAudio(player);

            return;

        }

        if (vlcPlayer != null) {



            try {



                Class<?> mpClass = vlcPlayer.getClass();



                Object tracksObj = mpClass.getMethod("getAudioTracks").invoke(vlcPlayer);



                if (tracksObj == null || !tracksObj.getClass().isArray()) return;



                Object[] arr = (Object[]) tracksObj;



                java.util.List<Integer> list = new java.util.ArrayList<Integer>();



                for (Object td : arr) {



                    if (td == null) continue;



                    int id = td.getClass().getField("id").getInt(td);



                    if (id > 0) list.add(id);



                }



                if (list.size() <= 1) return;



                int cur = (Integer) mpClass.getMethod("getAudioTrack").invoke(vlcPlayer);



                int idx = list.indexOf(cur);



                int next = list.get((idx + 1) % list.size());



                mpClass.getMethod("setAudioTrack", int.class).invoke(vlcPlayer, next);



                android.util.Log.i("STV_AUDIO", "Cycled audio track to " + next);



            } catch (Throwable e) {



                android.util.Log.w("STV_AUDIO", "cycleAudioTrack: " + e.getMessage());



            }



        }



    }







    static void autoSelectBestAudioTrack() {

        if (vlcPlayer == null) return;

        try {

            Class<?> mpClass = vlcPlayer.getClass();

            try {
                // Ensure digital passthrough is OFF so LibVLC decodes AC3 to PCM and downmixes cleanly to Stereo
                mpClass.getMethod("setAudioDigitalOutputEnabled", boolean.class).invoke(vlcPlayer, false);
            } catch (Throwable ignorePassthrough) {}

            Object tracksObj = mpClass.getMethod("getAudioTracks").invoke(vlcPlayer);
            if (tracksObj == null || !tracksObj.getClass().isArray()) return;
            Object[] tracks = (Object[]) tracksObj;
            if (tracks.length == 0) return;

            java.util.Set<Integer> dummyTrackIds = new java.util.HashSet<Integer>();
            java.util.Map<Integer, Integer> trackChannels = new java.util.HashMap<Integer, Integer>();
            java.util.Map<Integer, String> trackCodecs = new java.util.HashMap<Integer, String>();
            java.util.Map<Integer, String> trackLangs = new java.util.HashMap<Integer, String>();
            java.util.Map<Integer, String> trackDescs = new java.util.HashMap<Integer, String>();

            if (vlcMedia != null) {
                try {
                    int tc = (Integer) vlcMedia.getClass().getMethod("getTrackCount").invoke(vlcMedia);
                    for (int i = 0; i < tc; i++) {
                        Object t = vlcMedia.getClass().getMethod("getTrack", int.class).invoke(vlcMedia, i);
                        if (t != null) {
                            int type = t.getClass().getField("type").getInt(t);
                            if (type == 1) { // Audio
                                int tid = t.getClass().getField("id").getInt(t);
                                int ch = 2;
                                int rate = 48000;
                                try { ch = t.getClass().getField("channels").getInt(t); } catch (Throwable ignoreF) {}
                                try { rate = t.getClass().getField("rate").getInt(t); } catch (Throwable ignoreF) {}
                                String codec = "";
                                try {
                                    Object codObj = t.getClass().getField("codec").get(t);
                                    if (codObj != null) codec = codObj.toString();
                                } catch (Throwable ignoreC) {}

                                try {
                                    Object langObj = t.getClass().getField("language").get(t);
                                    if (langObj != null) trackLangs.put(tid, langObj.toString().trim());
                                } catch (Throwable ignoreL) {}

                                try {
                                    Object descObj = t.getClass().getField("description").get(t);
                                    if (descObj != null) trackDescs.put(tid, descObj.toString().trim());
                                } catch (Throwable ignoreD) {}

                                if (ch <= 0 || rate <= 0) {
                                    dummyTrackIds.add(tid);
                                    android.util.Log.w("STV_AUDIO", "Detected dummy audio track id=" + tid + " (ch=" + ch + ", rate=" + rate + ")");
                                } else {
                                    trackChannels.put(tid, ch);
                                    trackCodecs.put(tid, codec);
                                }
                            }
                        }
                    }
                } catch (Throwable ignoreM) {}
            }

            int curTrack = (Integer) mpClass.getMethod("getAudioTrack").invoke(vlcPlayer);
            int bestId = -1;
            int bestScore = -1;

            for (Object td : tracks) {
                if (td == null) continue;
                int id = td.getClass().getField("id").getInt(td);
                String name = (String) td.getClass().getField("name").get(td);
                if (id <= 0) continue; // Skip disable
                if (dummyTrackIds.contains(id)) continue; // Skip dummy 0-ch track

                int score = 10;
                String lang = trackLangs.get(id);
                String desc = trackDescs.get(id);
                String combo = ((name != null ? name : "") + " " + (lang != null ? lang : "") + " " + (desc != null ? desc : "")).toLowerCase();

                if (combo.contains("hin") || combo.contains("hi") || combo.contains("hindi")) {
                    score = 120; // Highest priority for Hindi
                } else if (combo.contains("eng") || combo.contains("en") || combo.contains("english")) {
                    score = 90; // Secondary priority for English
                } else if (combo.contains("tam") || combo.contains("tel") || combo.contains("ben") || combo.contains("mar") || combo.contains("pun") || combo.contains("guj")) {
                    score = 70;
                }

                // Tablet speakers are stereo: 2-channel track has dialogue mixed in Left/Right.
                // Multi-channel 5.1 AC3 has dialogue isolated in Center channel which may get lost.
                Integer ch = trackChannels.get(id);
                if (ch != null) {
                    if (ch == 2) {
                        score += 30; // Strong bonus for stereo mix on tablet
                    } else if (ch > 2) {
                        score += 5; // Multi-channel 5.1 track
                    }
                }
                String codec = trackCodecs.get(id);
                if (codec != null) {
                    String cl = codec.toLowerCase();
                    if (cl.contains("mp2") || cl.contains("mpga") || cl.contains("aac") || cl.contains("mp4a")) {
                        score += 10;
                    }
                }

                if (score > bestScore) {
                    bestScore = score;
                    bestId = id;
                }
            }

            if (bestId > 0 && (curTrack <= 0 || dummyTrackIds.contains(curTrack) || bestScore >= 70 || (curTrack != bestId && bestScore > 50))) {
                if (curTrack != bestId) {
                    android.util.Log.i("STV_AUDIO", "Auto-switching audio track: " + bestId + " (was " + curTrack + ", score=" + bestScore + ")");
                    mpClass.getMethod("setAudioTrack", int.class).invoke(vlcPlayer, bestId);
                }
                try {
                    mpClass.getMethod("setVolume", int.class).invoke(vlcPlayer, 100);
                } catch (Throwable ignoreVol) {}
            }
        } catch (Throwable e) {
            android.util.Log.w("STV_AUDIO", "autoSelectBestAudioTrack: " + e.getMessage());
        }
    }







    /** Caps the video height ABR may choose. */



    static void applyQuality(int maxH) {



        try {



            if (player == null) return;



            Class<?> pl = c("androidx.media3.common.Player");



            Object params = pl.getMethod("getTrackSelectionParameters").invoke(player);



            Object bld = params.getClass().getMethod("buildUpon").invoke(params);



            int mw = maxH >= 2160 ? Integer.MAX_VALUE : maxH * 16 / 9 + 8;



            int mh = maxH >= 2160 ? Integer.MAX_VALUE : maxH;



            bld.getClass().getMethod("setMaxVideoSize", int.class, int.class).invoke(bld, mw, mh);



            try {



                bld.getClass().getMethod("setExceedRendererCapabilitiesIfNecessary", boolean.class).invoke(bld, false);



            } catch (Throwable ignoreExceed) {}



            try {



                bld.getClass().getMethod("setExceedAudioConstraintsIfNecessary", boolean.class).invoke(bld, true);



            } catch (Throwable ignoreExceedA) {}



            try {



                bld.getClass().getMethod("setMaxAudioChannelCount", int.class).invoke(bld, 2);



            } catch (Throwable ignoreCh) {}



            try {



                bld.getClass().getMethod("setPreferredAudioLanguages", String[].class).invoke(bld, (Object) new String[] {"hin", "hi", "eng", "en"});



            } catch (Throwable ignoreLang) {}



            try {



                bld.getClass().getMethod("setPreferredAudioMimeTypes", String[].class).invoke(bld, (Object) new String[] {



                    "audio/ac3", "audio/eac3", "audio/ac4", "audio/mp4a-latm", "audio/mpeg", "audio/opus", "audio/aac", "audio/flac"



                });



            } catch (Throwable ignoreMime) {}



            Object np = bld.getClass().getMethod("build").invoke(bld);



            pl.getMethod("setTrackSelectionParameters", c("androidx.media3.common.TrackSelectionParameters")).invoke(player, np);



        } catch (Throwable e) {



            android.util.Log.d("STVVID", "quality " + e);



        }



    }







    static Host getHost() { return host; }



    static Host host(Context c) {
        lastFixedSv = null;
        lastFixedW = -1;
        lastFixedH = -1;
        host = new Host(c);
        return host;
    }

    static void detachHost() {
        host = null;
        lastFixedSv = null;
        lastFixedW = -1;
        lastFixedH = -1;
        try {
            if (player != null) c("androidx.media3.common.Player").getMethod("clearVideoSurface").invoke(player);
        } catch (Throwable ignore) {}
    }

    private static Class<?> c(String n) throws ClassNotFoundException {
        Class<?> cls = CLASS_CACHE.get(n);
        if (cls == null) {
            cls = Class.forName(n);
            CLASS_CACHE.putIfAbsent(n, cls);
        }
        return cls;
    }

    // Engine 0: Inbuilt VLC Media Player
    private static boolean playWithVlc(final Context app, final String url, String hdr, final CB cb) {
        if (host == null || host.sv == null) return false;
        try {
            Class<?> lvClass = c("org.videolan.libvlc.LibVLC");
            Class<?> mpClass = c("org.videolan.libvlc.MediaPlayer");
            Class<?> mediaClass = c("org.videolan.libvlc.Media");
            Class<?> ilibClass = c("org.videolan.libvlc.interfaces.ILibVLC");
            Class<?> imediaClass = c("org.videolan.libvlc.interfaces.IMedia");







            String ua = "IPTVSmartersPro/3.1.5 (Android; Mobile)";



            String ref = "";



            if (hdr != null && hdr.length() > 0) {



                String[] p = hdr.split("~", -1);



                if (p.length > 0 && p[0].length() > 0) ua = p[0];



                if (p.length > 1) ref = p[1];



            }







            if (vlcInstance == null) {



                java.util.ArrayList<String> opts = new java.util.ArrayList<String>();



                opts.add("--no-sub-autodetect-file");



                opts.add("--swscale-mode=0");



                opts.add("--network-caching=450");



                opts.add("--live-caching=450");



                opts.add("--file-caching=450");



                opts.add("--ipv4-timeout=3000");



                opts.add("--http-reconnect");



                opts.add("--http-continuous");



                opts.add("--deinterlace=0");



                opts.add("--audio-time-stretch");



                opts.add("--aout=android_audiotrack");



                opts.add("--stereo-mode=1");



                opts.add("--audio-resampler=soxr");



                opts.add("--audio-language=hin,hi,hindi,eng,en,english,any");



                opts.add("--audio-desync=0");

                // VLC smoothness (ported from TV build): by default VLC dropped "late" frames and showed only
                // 12.5-15 fps of a 25 fps channel; with these options those channels show full frame rate.
                opts.add("--no-drop-late-frames");
                opts.add("--no-skip-frames");
                opts.add("--clock-jitter=0");
                opts.add("--clock-synchro=0");



                opts.add("--no-mediacodec-dr");



                opts.add("--no-omxil-dr");



                // deinterlace disabled for fast 60fps start



                opts.add("--http-user-agent=" + ua);



                vlcInstance = lvClass.getConstructor(Context.class, java.util.List.class).newInstance(app.getApplicationContext(), opts);



            }







            // High-Speed Millisecond Channel Switching: Reuse active VLC MediaPlayer without detaching SurfaceView



            if (vlcPlayer != null && vlcInstance != null) {



                try {



                    vlcHasVideo = false;



                    vlcPlaying = false;



                    final Object oldMedia = vlcMedia;



                    if (oldMedia != null) {



                        new Thread(new Runnable() {



                            @Override public void run() {



                                try { oldMedia.getClass().getMethod("release").invoke(oldMedia); } catch (Throwable ignoreRel) {}



                            }



                        }, "stv-rel-media").start();



                        vlcMedia = null;



                    }



                    vlcMedia = mediaClass.getConstructor(ilibClass, Uri.class).newInstance(vlcInstance, toUri(url));



                    Method addOpt = mediaClass.getMethod("addOption", String.class);



                    addOpt.invoke(vlcMedia, ":http-user-agent=" + ua);



                    if (ref.length() > 0) addOpt.invoke(vlcMedia, ":http-referrer=" + ref);



                    addOpt.invoke(vlcMedia, ":network-caching=450");



                    addOpt.invoke(vlcMedia, ":live-caching=450");



                    addOpt.invoke(vlcMedia, ":file-caching=450");



                    addOpt.invoke(vlcMedia, ":ipv4-timeout=3000");



                    addOpt.invoke(vlcMedia, ":http-reconnect=true");



                    addOpt.invoke(vlcMedia, ":sout-mux-caching=800");



                    addOpt.invoke(vlcMedia, ":codec=all");



                    addOpt.invoke(vlcMedia, ":audio-time-stretch");



                    addOpt.invoke(vlcMedia, ":stereo-mode=1");



                    addOpt.invoke(vlcMedia, ":audio-language=hin,hi,hindi,eng,en,english,any");



                    addOpt.invoke(vlcMedia, ":audio-resampler=soxr");



                    addOpt.invoke(vlcMedia, ":no-mediacodec-dr");



                    addOpt.invoke(vlcMedia, ":no-omxil-dr");



                    // deinterlace=0



                    try { mediaClass.getMethod("setHWDecoderEnabled", boolean.class, boolean.class).invoke(vlcMedia, vlcDecoder != 2, vlcDecoder == 1); } catch (Throwable ignoreHw) {}



                    mpClass.getMethod("setMedia", imediaClass).invoke(vlcPlayer, vlcMedia);



                    if (vlcTimeoutRunnable != null) H.removeCallbacks(vlcTimeoutRunnable);



                    vlcTimeoutRunnable = new Runnable() {



                        @Override public void run() {



                            if (!vlcHasVideo && vlcPlaying) {



                                android.util.Log.w("STV_VLC", "VLC playback timeout (10s); falling back");



                                stopVlc();



                                handleFallback(app, "VLC_TIMEOUT");



                            }



                        }



                    };



                    H.postDelayed(vlcTimeoutRunnable, 4500);



                    mpClass.getMethod("play").invoke(vlcPlayer);



                    vlcPlaying = true;



                    applyRatio();



                    applyAudioDelay();



                    applySpeed();



                    applyVolume();



                    postAudioPick(350);



                    postAudioPick(900);



                    postAudioPick(2000);



                    return true;



                } catch (Throwable reuseErr) {



                    android.util.Log.e("STV_VLC", "VLC player reuse failed, falling back to full setup: " + reuseErr);



                    stopVlc();



                }



            }







            stopVlc();







            vlcPlayer = mpClass.getConstructor(ilibClass).newInstance(vlcInstance);

            setSurfacesVisible(true);

            Object vout = mpClass.getMethod("getVLCVout").invoke(vlcPlayer);



            if (host.sv.getHolder() != null && host.sv.getHolder().getSurface() != null && host.sv.getHolder().getSurface().isValid()) {



                try {



                    vout.getClass().getMethod("setVideoSurface", android.view.Surface.class, android.view.SurfaceHolder.class).invoke(vout, host.sv.getHolder().getSurface(), host.sv.getHolder());



                } catch (Throwable ignoreVs) {



                    vout.getClass().getMethod("setVideoView", SurfaceView.class).invoke(vout, host.sv);



                }



            } else {



                vout.getClass().getMethod("setVideoView", SurfaceView.class).invoke(vout, host.sv);



            }



            try {
                Class<?> lClass = c("org.videolan.libvlc.interfaces.IVLCVout$OnNewVideoLayoutListener");



                Object lProxy = Proxy.newProxyInstance(lClass.getClassLoader(), new Class<?>[] { lClass }, new InvocationHandler() {



                    @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        // Object methods: the player removes listeners by equals(); returning null there made release() crash
                        if (method.getDeclaringClass() == Object.class) {
                            String on = method.getName();
                            if (on.equals("equals")) return proxy == args[0];
                            if (on.equals("hashCode")) return System.identityHashCode(proxy);
                            if (on.equals("toString")) return "STVProxy@" + Integer.toHexString(System.identityHashCode(proxy));
                        }



                        if ("onNewVideoLayout".equals(method.getName()) && args != null && args.length >= 7) {



                            final int vw = (Integer) args[1];



                            final int vh = (Integer) args[2];



                            final int visW = (Integer) args[3];



                            final int visH = (Integer) args[4];



                            final int sarNum = (Integer) args[5];



                            final int sarDen = (Integer) args[6];



                            H.post(new Runnable() {



                                @Override public void run() {



                                    if (host != null) {



                                        int w = visW > 0 ? visW : vw;



                                        int h = visH > 0 ? visH : vh;



                                        if (w > 0 && h > 0) {



                                            float a = (float) w / (float) h;



                                            if (sarNum > 0 && sarDen > 0) a = a * sarNum / sarDen;



                                            host.setAspect(a);



                                        }



                                        if (host.sv != null && host.sv.getWidth() > 0 && host.sv.getHeight() > 0) {



                                            updateVlcWindowSize(host.sv.getWidth(), host.sv.getHeight());



                                        }



                                    }



                                }



                            });



                        }



                        return null;



                    }



                });



                vout.getClass().getMethod("attachViews", lClass).invoke(vout, lProxy);



            } catch (Throwable fallbackAttach) {



                vout.getClass().getMethod("attachViews").invoke(vout);



            }



            // after ExoPlayer the surface keeps Exo's fixed buffer size: VLC then drew a zoomed, cut-off picture
            if (host.sv != null) {
                try { host.sv.getHolder().setSizeFromLayout(); } catch (Throwable ignore) {}
                lastFixedSv = null;
                lastFixedW = -1;
                lastFixedH = -1;
                host.sv.setScaleX(1f);
                host.sv.setScaleY(1f);
                final SurfaceView vsv = host.sv;
                for (long d : new long[] {250L, 900L}) {
                    H.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (vlcPlayer != null && vsv.getWidth() > 0 && vsv.getHeight() > 0) updateVlcWindowSize(vsv.getWidth(), vsv.getHeight());
                        }
                    }, d);
                }
            }
            if (host.sv != null && host.sv.getWidth() > 0 && host.sv.getHeight() > 0) {



                updateVlcWindowSize(host.sv.getWidth(), host.sv.getHeight());



            }







            vlcMedia = mediaClass.getConstructor(ilibClass, Uri.class).newInstance(vlcInstance, toUri(url));



            Method addOpt = mediaClass.getMethod("addOption", String.class);



            addOpt.invoke(vlcMedia, ":http-user-agent=" + ua);



            if (ref.length() > 0) {



                addOpt.invoke(vlcMedia, ":http-referrer=" + ref);



            }



            addOpt.invoke(vlcMedia, ":network-caching=450");



            addOpt.invoke(vlcMedia, ":live-caching=450");



            addOpt.invoke(vlcMedia, ":file-caching=450");



            addOpt.invoke(vlcMedia, ":ipv4-timeout=3000");



            addOpt.invoke(vlcMedia, ":http-reconnect=true");



            addOpt.invoke(vlcMedia, ":sout-mux-caching=800");



            addOpt.invoke(vlcMedia, ":stereo-mode=1");



            addOpt.invoke(vlcMedia, ":audio-language=hin,hi,hindi,eng,en,english,any");



            addOpt.invoke(vlcMedia, ":audio-resampler=soxr");



            addOpt.invoke(vlcMedia, ":codec=all");



            addOpt.invoke(vlcMedia, ":audio-time-stretch");



            addOpt.invoke(vlcMedia, ":no-mediacodec-dr");



            addOpt.invoke(vlcMedia, ":no-omxil-dr");



            // deinterlace=0







            try { mediaClass.getMethod("setHWDecoderEnabled", boolean.class, boolean.class).invoke(vlcMedia, vlcDecoder != 2, vlcDecoder == 1); } catch (Throwable ignoreHw) {}



            mpClass.getMethod("setMedia", imediaClass).invoke(vlcPlayer, vlcMedia);







            vlcHasVideo = false;



            if (vlcTimeoutRunnable != null) H.removeCallbacks(vlcTimeoutRunnable);



            vlcTimeoutRunnable = new Runnable() {



                @Override public void run() {



                    if (!vlcHasVideo && vlcPlaying) {



                        android.util.Log.w("STV_VLC", "VLC playback timeout (10s); falling back");



                        stopVlc();



                        handleFallback(app, "VLC_TIMEOUT");



                    }



                }



            };



            H.postDelayed(vlcTimeoutRunnable, 4500);







            // Listen for LibVLC events



            try {
                Class<?> elClass = c("org.videolan.libvlc.MediaPlayer$EventListener");



                final Object ownerVlc = vlcPlayer;      // events from a released/replaced player are ignored
                Object proxy = Proxy.newProxyInstance(elClass.getClassLoader(), new Class<?>[] { elClass }, new InvocationHandler() {



                    @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        // Object methods: the player removes listeners by equals(); returning null there made release() crash
                        if (method.getDeclaringClass() == Object.class) {
                            String on = method.getName();
                            if (on.equals("equals")) return proxy == args[0];
                            if (on.equals("hashCode")) return System.identityHashCode(proxy);
                            if (on.equals("toString")) return "STVProxy@" + Integer.toHexString(System.identityHashCode(proxy));
                        }



                        if ("onEvent".equals(method.getName()) && args != null && args.length > 0 && vlcPlayer == ownerVlc) {



                            try {



                                Object ev = args[0];



                                int type = ev.getClass().getField("type").getInt(ev);



                                // 260 = Playing, 274 = Vout (display attached)



                                if (!vlcHasVideo && (type == 260 || type == 274 || type == 273)) {



                                    vlcHasVideo = true;



                                    if (vlcTimeoutRunnable != null) { H.removeCallbacks(vlcTimeoutRunnable); vlcTimeoutRunnable = null; }



                                    autoSelectBestAudioTrack();



                                    H.post(new Runnable() {



                                        @Override public void run() {



                                            fallbackCount = 0;



                                            if (activeCb != null) activeCb.ready(); else if (cb != null) cb.ready();



                                        }



                                    });



                                } else if (type == 265 || type == 266) {



                                    if (vlcTimeoutRunnable != null) { H.removeCallbacks(vlcTimeoutRunnable); vlcTimeoutRunnable = null; }



                                    // If video was playing and ended abruptly (network glitch/chunk reset), attempt quiet reconnect first

                                    if (vlcHasVideo && vlcReconnectTries < 3) {

                                        vlcReconnectTries++;

                                        android.util.Log.i("STV_VLC", "Live stream hiccup (event " + type + "). Auto-reconnecting (" + vlcReconnectTries + "/3)");

                                        if (vlcReconnectTask != null) H.removeCallbacks(vlcReconnectTask);
                                        vlcReconnectTask = new Runnable() {

                                            @Override public void run() {

                                                vlcReconnectTask = null;
                                                if (vlcPlayer != null && vlcPlayer == ownerVlc && vlcPlaying) {

                                                    try {

                                                        mpClass.getMethod("play").invoke(vlcPlayer);

                                                    } catch (Throwable e) {

                                                        stopVlc();

                                                        handleFallback(app, "VLC_ERR_" + type);

                                                    }

                                                }

                                            }

                                        };
                                        H.postDelayed(vlcReconnectTask, 400);

                                    } else {

                                        H.post(new Runnable() {

                                            @Override public void run() {

                                                stopVlc();

                                                handleFallback(app, "VLC_ERR_" + type);

                                            }

                                        });

                                    }



                                }



                            } catch (Throwable ignore) {}



                        }



                        return null;



                    }



                });



                mpClass.getMethod("setEventListener", elClass).invoke(vlcPlayer, proxy);



            } catch (Throwable ignoreEl) {}







            mpClass.getMethod("play").invoke(vlcPlayer);



            vlcPlaying = true;



            applyRatio();



            applyAudioDelay();



            applySpeed();



            applyVolume();



            postAudioPick(350);



            postAudioPick(900);



            postAudioPick(1800);



            return true;



        } catch (Throwable e) {



            android.util.Log.e("STV_VLC", "VLC init error: " + e.getMessage());



            stopVlc();



            return false;



        }



    }







    private static void stopVlc() {



        vlcPlaying = false;



        if (vlcTimeoutRunnable != null) {



            H.removeCallbacks(vlcTimeoutRunnable);



            vlcTimeoutRunnable = null;



        }



        if (vlcReconnectTask != null) { H.removeCallbacks(vlcReconnectTask); vlcReconnectTask = null; }

        if (vlcPlayer != null) {
            final Class<?> mpClass = vlcPlayer.getClass();
            try {
                try {     // detach our listener so late events from the old player cannot touch the next one
                    Class<?> elC = c("org.videolan.libvlc.MediaPlayer$EventListener");
                    mpClass.getMethod("setEventListener", elC).invoke(vlcPlayer, new Object[] { null });
                } catch (Throwable ignore) {}
                try { mpClass.getMethod("stop").invoke(vlcPlayer); } catch (Throwable ignore) {}
                Object vout = mpClass.getMethod("getVLCVout").invoke(vlcPlayer);
                if (vout != null) {
                    try { vout.getClass().getMethod("detachViews").invoke(vout); } catch (Throwable ignore) {}
                }
            } catch (Throwable ignore) {}
            // always hand the old player off, even if getVLCVout threw (it used to leak)
            final Object oldP = vlcPlayer;
            vlcPlayer = null;
            try {
                BG_POOL.execute(new Runnable() {
                    @Override public void run() {
                        try { oldP.getClass().getMethod("release").invoke(oldP); } catch (Throwable ignore) {}
                    }
                });
            } catch (Throwable ignore) {}
        }



        if (vlcMedia != null) {



            final Object oldM = vlcMedia;



            vlcMedia = null;



            BG_POOL.execute(new Runnable() {



                @Override public void run() {



                    try { oldM.getClass().getMethod("release").invoke(oldM); } catch (Throwable ignore) {}



                }



            });



        }



    }







    // Engine 4: Native Android MediaPlayer



    private static boolean playWithMediaPlayer(final Context app, final String url, String hdr, final CB cb) {



        if (host == null || host.sv == null) return false;



        try {



            stopMediaPlayer();



            sysPlayer = new MediaPlayer();



            if (hdr != null && hdr.length() > 0) {



                Map<String, String> headers = new HashMap<String, String>();



                String[] p = hdr.split("~", -1);



                if (p.length > 0 && p[0].length() > 0) headers.put("User-Agent", p[0]);



                if (p.length > 1 && p[1].length() > 0) headers.put("Referer", p[1]);



                sysPlayer.setDataSource(app, toUri(url), headers);



            } else {



                sysPlayer.setDataSource(url);



            }



            sysPlayer.setDisplay(host.sv.getHolder());
            setSurfacesVisible(true);



            if (android.os.Build.VERSION.SDK_INT >= 21) {
                sysPlayer.setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build());
            } else {
                sysPlayer.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC);
            }
            sysPlayer.setVolume(muted ? 0f : 1.0f, muted ? 0f : 1.0f);



            sysPlayer.setScreenOnWhilePlaying(true);



            sysPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {



                @Override public void onPrepared(MediaPlayer mp) {



                    try {

                        if (host != null && host.sv != null) {
                            try { host.sv.getHolder().setSizeFromLayout(); } catch (Throwable ignoreLayout) {}
                            host.sv.setScaleX(1f);
                            host.sv.setScaleY(1f);
                        }
                        applyRatio();
                        if (android.os.Build.VERSION.SDK_INT >= 23 && speedIdx >= 0 && speedIdx < SPEEDS.length) {
                            try { mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(SPEEDS[speedIdx])); } catch (Throwable ignoreSp) {}
                        }
                        mp.setVolume(muted ? 0f : 1.0f, muted ? 0f : 1.0f);
                        mp.start();
                        attachAudioEnhancer(mp);



                        sysPlaying = true;



                        fallbackCount = 0;



                        if (activeCb != null) activeCb.ready(); else if (cb != null) cb.ready();



                    } catch (Throwable e) {



                        handleFallback(app, "MP_START");



                    }



                }



            });



            sysPlayer.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {



                @Override public void onVideoSizeChanged(MediaPlayer mp, int width, int height) {



                    if (width > 0 && height > 0 && host != null) {



                        host.setAspect((float) width / (float) height);



                    }



                }



            });



            sysPlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {



                @Override public boolean onError(MediaPlayer mp, int what, int extra) {



                    handleFallback(app, "MP_ERR_" + what);



                    return true;



                }



            });



            sysPlayer.prepareAsync();



            return true;



        } catch (Throwable e) {



            stopMediaPlayer();



            return false;



        }



    }







    private static void stopMediaPlayer() {
        sysPlaying = false;
        final MediaPlayer old = sysPlayer;
        sysPlayer = null;
        if (old != null) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try { old.reset(); } catch (Throwable ignore) {}
                    try { old.release(); } catch (Throwable ignore) {}
                }
            }, "stv-mp-drop").start();
        }
    }







    // Seamless Fallback Handler to prevent failure loops



    /** Set by stop(): late errors / timeouts of a player already stopped must not start the stream a second time (two voices). */

    private static volatile boolean stopped;



    private static void handleFallback(final Context app, final String code) {

        if (stopped) { android.util.Log.w("STVVID", "handleFallback skipped: stopped (" + code + ")"); return; }



        if (code != null && (code.contains("BAD_HTTP_STATUS") || code.contains("FILE_NOT_FOUND") || code.contains("ENDED"))) {



            fallbackCount = 0;      // the server answered "no": another engine cannot change that, report it at once



            if (activeCb != null) activeCb.error(code);



            return;



        }



        if (fallbackCount < 2) {
            boolean isNet = lastUrl != null && (lastUrl.startsWith("http://") || lastUrl.startsWith("https://"));
            // JioTV-style fast in-place live edge recovery on first transient network glitch
            if (fallbackCount == 0 && isNet && playerEngine == 1 && player != null) {
                fallbackCount = 1;
                final Object rp = player;
                final int rSeq = tuneSeq;
                android.util.Log.w("STVVID", "In-place live edge recovery (" + code + ")");
                H.post(new Runnable() {
                    @Override public void run() {
                        if (stopped || rSeq != tuneSeq || player != rp) return;
                        try {
                            Class<?> pl = c("androidx.media3.common.Player");
                            // Never seek a continuous raw .ts live stream (seekToDefaultPosition forces OMX_VDEC flush -> black screen).
                            if (lastUrl != null && !lastUrl.endsWith(".ts")) {
                                try { pl.getMethod("seekToDefaultPosition").invoke(rp); } catch (Throwable ignoreSeek) {}
                            }
                            setSurfacesVisible(true);
                            pl.getMethod("prepare").invoke(rp);
                            pl.getMethod("setPlayWhenReady", boolean.class).invoke(rp, true);
                        } catch (Throwable t) {
                            handleFallback(app, code);
                        }
                    }
                });
                return;
            }
            fallbackCount++;
            // Fall back cleanly across engines instead of retrying the identical failing engine
            final int nextEngine = (playerEngine == 1)
                    ? ((isNet || !vlcOk(app)) ? 4 : 0)
                    : 1;
            android.util.Log.w("STVVID", "Engine " + playerEngine + " failed (" + code + "). Re-preparing engine " + nextEngine + " (isNet=" + isNet + ")");
            final int fbCount = fallbackCount;
            final CB cbKeep = activeCb;
            // Attempt alternate format if available (.ts <-> .m3u8)
            String tryUrl = lastUrl;
            if (isNet && lastUrl.contains("/live/")) {
                if (lastUrl.endsWith(".ts")) tryUrl = lastUrl.substring(0, lastUrl.length() - 3) + ".m3u8";
                else if (lastUrl.endsWith(".m3u8")) tryUrl = lastUrl.substring(0, lastUrl.length() - 5) + ".ts";
            }
            final String nextUrl = tryUrl;
            final int errSeq = tuneSeq;
            H.post(new Runnable() {
                @Override public void run() {
                    if (stopped || errSeq != tuneSeq) return;
                    playerEngine = nextEngine;
                    // Keep surfaces visible during transient fallback/recovery so playback never flashes black mid-stream.
                    stop(false);
                    inFallback = true;
                    fallbackCount = fbCount;
                    play(app, nextUrl, lastHdr, cbKeep);
                }
            });
        } else {
            fallbackCount = 0;
            playerEngine = (preferredEngine >= 0) ? ((preferredEngine == 0 && !vlcOk(app)) ? 1 : preferredEngine) : 1;
            if (activeCb != null) activeCb.error(code);
        }



    }







    static Uri toUri(String url) {



        if (url == null || url.length() == 0) return Uri.EMPTY;



        if (url.startsWith("/")) return Uri.fromFile(new java.io.File(url));

        if (url.startsWith("file:")) {

            // already an encoded file:// uri: decode it once, or "My Video" turns into "My%2520Video" and nothing opens

            String p = Uri.parse(url).getPath();

            return Uri.fromFile(new java.io.File(p != null ? p : url.substring(5)));

        }



        return Uri.parse(url);



    }







    private static boolean inFallback = false;
    /** Channels whose video Exo cannot decode on this device (MPEG-2): played with LibVLC. */
    private static final java.util.Set<String> VLC_URLS = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** True when the stream has a video track but none of its formats is playable by Exo here. */
    private static boolean exoVideoUnsupported(Object tracks) {
        try {
            java.util.List<?> groups = (java.util.List<?>) tracks.getClass().getMethod("getGroups").invoke(tracks);
            boolean anyVideo = false;
            for (Object g : groups) {
                if ((Integer) g.getClass().getMethod("getType").invoke(g) != 2) continue;   // C.TRACK_TYPE_VIDEO
                anyVideo = true;
                int len = g.getClass().getField("length").getInt(g);
                for (int i = 0; i < len; i++) {
                    if ((Boolean) g.getClass().getMethod("isTrackSupported", int.class).invoke(g, i)) return false;
                }
            }
            return anyVideo;
        } catch (Throwable t) {
            return false;
        }
    }

    /** True when the stream has audio tracks (AC-3/E-AC-3/MP2/LATM) but none is decodable by Exo here. */
    private static boolean exoAudioUnsupported(Object tracks) {
        try {
            java.util.List<?> groups = (java.util.List<?>) tracks.getClass().getMethod("getGroups").invoke(tracks);
            boolean anyAudio = false;
            for (Object g : groups) {
                if ((Integer) g.getClass().getMethod("getType").invoke(g) != 1) continue;   // C.TRACK_TYPE_AUDIO
                anyAudio = true;
                int len = g.getClass().getField("length").getInt(g);
                for (int i = 0; i < len; i++) {
                    if ((Boolean) g.getClass().getMethod("isTrackSupported", int.class).invoke(g, i)) return false;
                }
            }
            return anyAudio;
        } catch (Throwable t) {
            return false;
        }
    }

    /** True only when libvlc.so ships with the installed APK; without it LibVLC kills the whole app. */
    static boolean vlcOk(Context c) {
        try {
            String dir = c.getApplicationInfo().nativeLibraryDir;
            return dir != null && new java.io.File(dir, "libvlc.so").exists();
        } catch (Throwable t) {
            return false;
        }
    }
    private static int tuneSeq = 0;
    private static String lastLiveHost = null;







    // Some GitHub playlists (adaptive-streams) are a master that lists another master (Colors Rishtey): ExoPlayer rejects that as
    // "manifest malformed". Find the inner master first and play that one.
    private static final java.util.HashMap<String, String> NEST = new java.util.HashMap<String, String>();

    private static String httpText(String u) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
        c.setConnectTimeout(1800);
        c.setReadTimeout(2000);
        java.io.InputStream in = c.getInputStream();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int r, tot = 0;
        while ((r = in.read(b)) > 0 && tot < 200000) { bo.write(b, 0, r); tot += r; }
        in.close();
        c.disconnect();
        return bo.toString("UTF-8");
    }

    private static String variantOf(String master, String txt) throws Exception {
        String best = null;
        long bw = -1;
        String[] ls = txt.split("\n");
        for (int i = 0; i < ls.length - 1; i++) {
            if (!ls[i].startsWith("#EXT-X-STREAM-INF")) continue;
            long b = 0;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[^-]BANDWIDTH=(\\d+)").matcher(ls[i]);
            if (m.find()) b = Long.parseLong(m.group(1));
            String u = ls[i + 1].trim();
            if (u.length() == 0) continue;
            if (b > bw) { bw = b; best = u; }
        }
        return best == null ? null : new java.net.URL(new java.net.URL(master), best).toString();
    }

    private static String flattenMaster(String u) {
        String cur = u;
        try {
            for (int d = 0; d < 3; d++) {
                String v = variantOf(cur, httpText(cur));
                if (v == null) return cur;
                String child = httpText(v);
                if (child.contains("#EXT-X-STREAM-INF")) cur = v; else return cur;
            }
        } catch (Throwable t) {
            android.util.Log.d("STVVID", "flatten failed " + t);
        }
        return cur;
    }

    static void play(final Context app, String url, final String hdr, final CB cb) {
        if (url != null && url.contains("raw.githubusercontent.com") && url.contains(".m3u8")) {
            final String known = NEST.get(url);
            if (known == null) {
                final String orig = url;
                final int flatSeq = ++tuneSeq;
                activeCb = cb;
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String r = flattenMaster(orig);
                        NEST.put(orig, r);
                        H.post(new Runnable() { @Override public void run() { if (!stopped && flatSeq == tuneSeq && activeCb == cb) play(app, orig, hdr, cb); } });
                    }
                }, "STVFlat").start();
                return;
            }
            url = known;
        }
        android.util.Log.d("STVVID", "play " + url);

        stopped = false;



        audioInfo = "";



        activeCb = cb;



        final boolean fb = inFallback;

        inFallback = false;

        // Cancel any lingering watchdogs from previous channel immediately
        if (rebufferTimeoutRunnable != null) {
            H.removeCallbacks(rebufferTimeoutRunnable);
            rebufferTimeoutRunnable = null;
        }
        if (exoTimeoutRunnable != null) {
            H.removeCallbacks(exoTimeoutRunnable);
            exoTimeoutRunnable = null;
        }

        // Live Xtream TS streams: toxicplay1.com directly streams raw MPEG-TS with HTTP 200, whereas .m3u8 chunks fail with 401 Unauthorized
        String playUrl = url;
        if (playUrl != null && playUrl.contains("/live/") && playUrl.contains("toxicplay1.com") && playUrl.endsWith(".m3u8")) {
            playUrl = playUrl.substring(0, playUrl.length() - 5) + ".ts";
        }
        url = playUrl;
if (!fb) {
            fallbackCount = 0;
            if (preferredEngine >= 0) {
                playerEngine = (preferredEngine == 0 && !vlcOk(app)) ? 1 : preferredEngine;
            } else {
                playerEngine = (url != null && (url.startsWith("http://") || url.startsWith("https://"))) ? 1 : (vlcOk(app) ? 0 : 1);
            }
            if (url != null && VLC_URLS.contains(url) && vlcOk(app)) playerEngine = 0;     // known MPEG-2 channel: straight to VLC
        }



        everReady = false;

        vlcReconnectTries = 0;



        bufStart = 0;



        bufCount = 0;



        // Inbuilt VLC Media Player (Engine 0) is primary; fallback to ExoPlayer if needed



        lastUrl = playUrl;
        url = playUrl;



        lastHdr = hdr;







        // Ultra-Fast Zero-Lag Path: Reuse active ExoPlayer instance for sub-second channel tuning



        if (player != null && host != null && (playerEngine == 1 || playerEngine == 2)) {



            try {



                Class<?> pl = c("androidx.media3.common.Player");

                try { pl.getMethod("setVolume", float.class).invoke(player, 0f); } catch (Throwable ignoreVol) {}

                try { pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, false); } catch (Throwable ignorePwr) {}

                String ua = effectiveDefaultUa();



                String ref = "";



                if (hdr != null && hdr.length() > 0) {



                    String[] p = hdr.split("~", -1);



                    if (p.length > 0 && p[0].length() > 0) ua = p[0];



                    if (p.length > 1) ref = p[1];



                }



                if (activeHttpFactory != null) {



                    try {



                        Class<?> fc = activeHttpFactory.getClass();



                        fc.getMethod("setUserAgent", String.class).invoke(activeHttpFactory, ua);



                        Map<String, String> mHdrs = new HashMap<String, String>();



                        mHdrs.put("Accept", "*/*");



                        mHdrs.put("User-Agent", ua);



                        mHdrs.put("Connection", (lastUrl != null && lastUrl.contains("/live/") && !lastUrl.contains(".m3u8") && !lastUrl.contains(".m3u")) ? "close" : "keep-alive");   // one-stream raw TS account: close old socket; keep-alive for HLS



                        if (ref.length() > 0) mHdrs.put("Referer", ref);



                        fc.getMethod("setDefaultRequestProperties", Map.class).invoke(activeHttpFactory, mHdrs);



                    } catch (Throwable ignoreFac) {}



                }



                if (host != null && host.sv != null) {
                    try {
                        if (lastSurfaceView == null || lastSurfaceView.get() != host.sv) {
                            pl.getMethod("setVideoSurfaceView", SurfaceView.class).invoke(player, host.sv);
                            host.sv.getHolder().setSizeFromLayout();
                            lastFixedSv = null;
                            lastFixedW = -1;
                            lastFixedH = -1;
                            lastSurfaceView = new java.lang.ref.WeakReference<SurfaceView>(host.sv);
                        }
                        setSurfacesVisible(true);
                    } catch (Throwable ignoreSv) {}
                }
                if (rebufferTimeoutRunnable != null) {
                    H.removeCallbacks(rebufferTimeoutRunnable);
                    rebufferTimeoutRunnable = null;
                }
                final Object item = buildMediaItem(url);
                final int seq = ++tuneSeq;
                final Object fp = player;
                final Class<?> fpl = pl;
                Runnable tune = new Runnable() {
                    @Override public void run() {
                        if (seq != tuneSeq || player != fp || stopped) return;          // another channel was chosen meanwhile
                        try {
                            try { fpl.getMethod("setVolume", float.class).invoke(fp, muted ? 0f : 1f); } catch (Throwable ignoreVol) {}
                            fpl.getMethod("setMediaItem", c("androidx.media3.common.MediaItem")).invoke(fp, item);
                            fpl.getMethod("prepare").invoke(fp);
                            fpl.getMethod("setPlayWhenReady", boolean.class).invoke(fp, true);
                        } catch (Throwable t) {
                            android.util.Log.w("STVVID", "tune failed: " + t);
                        }
                    }
                };
                // The IPTV account allows ONE stream at a time (max_connections 1): opening the new channel while the old
                // socket is still closing made the server send nothing, and the app then hopped from channel to channel.
                // Give the old connection a moment to close first (only for that server's live streams).
                boolean single = url != null && url.contains("/live/") && !url.contains(".m3u8") && !url.contains(".m3u") && lastLiveHost != null && url.contains(lastLiveHost);
                if (single) H.postDelayed(tune, 40);
                else tune.run();
                if (url != null && url.contains("/live/")) {
                    try { lastLiveHost = new java.net.URL(url).getHost(); } catch (Throwable ignoreHost) {}
                }



                applySpeed();



                applyVolume();



                applyQuality(bg ? 480 : quality == 0 ? 2160 : QH[quality]);



                if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }



                exoTimeoutRunnable = new Runnable() {
                    @Override public void run() {
                        if (!everReady && player != null) {
                            android.util.Log.w("STVVID", "ExoPlayer reuse timeout (15s) without ready; resetting fresh player");
                            // no stop() here: it set stopped=true and handleFallback() then returned at once -> black screen (handleFallback stops the player itself)
                            handleFallback(app, "EXO_TIMEOUT");
                        }
                    }
                };
                H.postDelayed(exoTimeoutRunnable, 15000);      // 6 s was shorter than a slow channel's start (5 s buffer): it jumped to a "backup source"



                return;



            } catch (Throwable reuseErr) {



                android.util.Log.e("STVVID", "Player reuse error, resetting: " + reuseErr);



                stop();



            }



        }







        // Prefer ExoPlayer Hardware (Engine 1) for IPTV to ensure instant tuning & zero hang







        // Route to Engine 0: Inbuilt VLC Media Player (never when its library is missing: that exits the app)

        if (playerEngine == 0 && !vlcOk(app)) playerEngine = 1;

        if (playerEngine == 0) {



            // Stop ExoPlayer and MediaPlayer without killing reusable VLC instance



            if (player != null) {



                final Object p = player;



                player = null;



                try {



                    Class<?> pl = c("androidx.media3.common.Player");

                    try { pl.getMethod("setPlayWhenReady", boolean.class).invoke(p, false); } catch (Throwable ignore) {}

                    try { pl.getMethod("clearVideoSurface").invoke(p); } catch (Throwable ignore) {}

                    releaseExo(p);



                } catch (Throwable ignore) {}



            }



            stopMediaPlayer();



            if (playWithVlc(app, url, hdr, cb)) {



                return;



            }



            playerEngine = 1;



        } else {



            stopVlc();



        }







        // Route to Engine 4: Native Android MediaPlayer



        if (playerEngine == 4) {
            stop(false);
            stopped = false;
            activeCb = cb;
            setSurfacesVisible(true);
            if (playWithMediaPlayer(app, url, hdr, cb)) {
                return;
            }
            playerEngine = 1;
        } else {
            stopMediaPlayer();
        }
        stop(false);
        stopped = false;
        activeCb = cb;
        setSurfacesVisible(true);



        try {



            String ua = effectiveDefaultUa();



            String ref = "";



            if (hdr != null && hdr.length() > 0) {



                String[] p = hdr.split("~", -1);



                if (p.length > 0 && p[0].length() > 0) ua = p[0];



                if (p.length > 1) ref = p[1];



            }



            Object fac = c("androidx.media3.datasource.DefaultHttpDataSource$Factory").getConstructor().newInstance();



            activeHttpFactory = fac;



            Class<?> fc = fac.getClass();



            fc.getMethod("setUserAgent", String.class).invoke(fac, ua);



            fc.getMethod("setAllowCrossProtocolRedirects", boolean.class).invoke(fac, true);



            // Dead/hanging streams must fail fast so the fallback chain starts (old build used 3s/5s)



            fc.getMethod("setConnectTimeoutMs", int.class).invoke(fac, 5000);
            fc.getMethod("setReadTimeoutMs", int.class).invoke(fac, 8000);



            Map<String, String> mHdrs = new HashMap<String, String>();



            mHdrs.put("Accept", "*/*");



            mHdrs.put("User-Agent", ua);



            mHdrs.put("Connection", (lastUrl != null && lastUrl.contains("/live/") && !lastUrl.contains(".m3u8") && !lastUrl.contains(".m3u")) ? "close" : "keep-alive");   // one-stream raw TS account: close old socket; keep-alive for HLS



            if (ref.length() > 0) {



                mHdrs.put("Referer", ref);



            }



            fc.getMethod("setDefaultRequestProperties", Map.class).invoke(fac, mHdrs);



            Class<?> dsf = c("androidx.media3.datasource.DataSource$Factory");

            Object upstream = fac;

            if (url != null && !url.startsWith("http://") && !url.startsWith("https://")) {

                // phone / tablet files (content://, file://, /storage/...): the HTTP-only factory cannot open them

                try {

                    upstream = c("androidx.media3.datasource.DefaultDataSource$Factory").getConstructor(Context.class, dsf).newInstance(app, fac);

                } catch (Throwable noDefault) {

                    upstream = fac;

                }

            }

            Object msf;

            try {

                msf = c("androidx.media3.exoplayer.source.DefaultMediaSourceFactory").getConstructor(Context.class, dsf).newInstance(app, upstream);

            } catch (Throwable fallbackMsf) {

                msf = c("androidx.media3.exoplayer.source.DefaultMediaSourceFactory").getConstructor(dsf).newInstance(upstream);

            }



            // Default Exo retries a failing live load 6-7 times with growing back-off, so a dead channel hangs for minutes



            // before onPlayerError fires. Two tries is enough; the fallback chain takes over after that.



            try {



                Class<?> lehp = c("androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy");



                Object pol = c("androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy").getConstructor(int.class).newInstance(3);



                msf.getClass().getMethod("setLoadErrorHandlingPolicy", lehp).invoke(msf, pol);



            } catch (Throwable ignorePol) {}



            try {



                Class<?> defExt = c("androidx.media3.extractor.DefaultExtractorsFactory");



                Object extFac = defExt.getConstructor().newInstance();



                // Direct TS Streamer: Single PMT, fast 50-packet PCR search, disable live seeking overhead



                try { defExt.getMethod("setTsExtractorMode", int.class).invoke(extFac, 1); } catch (Throwable ignore) {}



                try { defExt.getMethod("setTsExtractorTimestampSearchBytes", int.class).invoke(extFac, 12288); } catch (Throwable ignore) {}
                try { defExt.getMethod("setConstantBitrateSeekingEnabled", boolean.class).invoke(extFac, false); } catch (Throwable ignore) {}
                int tsFlags = 1 | 8 | 16 | 64;   // 1=ALLOW_NON_IDR, 8=DETECT_ACCESS_UNITS, 16=IGNORE_SPLICE, 64=ENABLE_HDMV_DTS
                defExt.getMethod("setTsExtractorFlags", int.class).invoke(extFac, tsFlags);



                msf.getClass().getMethod("setExtractorsFactory", c("androidx.media3.extractor.ExtractorsFactory")).invoke(msf, extFac);



            } catch (Throwable ignoreExt) {}







            Class<?> bc = c("androidx.media3.exoplayer.ExoPlayer$Builder");
            Object b = bc.getConstructor(Context.class, c("androidx.media3.exoplayer.source.MediaSource$Factory")).newInstance(app, msf);

            // Configure DefaultTrackSelector: disable raw AC3/EAC3 passthrough offload, prefer decodable stereo PCM/AAC/MP3
            try {
                Class<?> dtsCls = c("androidx.media3.exoplayer.trackselection.DefaultTrackSelector");
                Object ts = dtsCls.getConstructor(Context.class).newInstance(app);
                Object pb = dtsCls.getMethod("buildUponParameters").invoke(ts);
                Class<?> pbc = pb.getClass();
                try { pbc.getMethod("setAllowAudioMixedMimeTypeAdaptiveness", boolean.class).invoke(pb, true); } catch (Throwable ignore) {}
                try { pbc.getMethod("setAllowVideoMixedMimeTypeAdaptiveness", boolean.class).invoke(pb, true); } catch (Throwable ignore) {}
                try { pbc.getMethod("setPreferredAudioLanguages", String[].class).invoke(pb, new Object[]{new String[]{"hin", "hi", "eng", "en"}}); } catch (Throwable ignore) {}
                try {
                    Class<?> aopB = c("androidx.media3.common.TrackSelectionParameters$AudioOffloadPreferences$Builder");
                    Object ab = aopB.getConstructor().newInstance();
                    aopB.getMethod("setAudioOffloadMode", int.class).invoke(ab, 0); // AUDIO_OFFLOAD_MODE_DISABLED
                    Object aop = aopB.getMethod("build").invoke(ab);
                    pbc.getMethod("setAudioOffloadPreferences", c("androidx.media3.common.TrackSelectionParameters$AudioOffloadPreferences")).invoke(pb, aop);
                } catch (Throwable ignoreOffload) {}
                Object params = pbc.getMethod("build").invoke(pb);
                dtsCls.getMethod("setParameters", c("androidx.media3.common.TrackSelectionParameters")).invoke(ts, params);
                bc.getMethod("setTrackSelector", c("androidx.media3.exoplayer.trackselection.TrackSelector")).invoke(b, ts);
            } catch (Throwable ignoreTs) {}

            // Configure Movie AudioAttributes for hardware DSP routing
            try {
                Class<?> aabClass = c("androidx.media3.common.AudioAttributes$Builder");
                Object aab = aabClass.getConstructor().newInstance();
                aabClass.getMethod("setUsage", int.class).invoke(aab, 1); // C.USAGE_MEDIA
                aabClass.getMethod("setContentType", int.class).invoke(aab, 3); // C.AUDIO_CONTENT_TYPE_MOVIE
                Object aa = aabClass.getMethod("build").invoke(aab);
                bc.getMethod("setAudioAttributes", c("androidx.media3.common.AudioAttributes"), boolean.class).invoke(b, aa, true);
            } catch (Throwable ignoreAa) {}







            // Configure renderers: Engine 2 enables software audio/video decoder fallback



            try {



                Class<?> rfClass = c("androidx.media3.exoplayer.DefaultRenderersFactory");



                Object rf = rfClass.getConstructor(Context.class).newInstance(app);



                boolean enableFallback = true; // Always enable software fallback for AC3/EAC3/LATM audio



                rfClass.getMethod("setEnableDecoderFallback", boolean.class).invoke(rf, enableFallback);



                rfClass.getMethod("setExtensionRendererMode", int.class).invoke(rf, 1);
                try {
                    Class<?> ffmpegLib = c("androidx.media3.decoder.ffmpeg.FfmpegLibrary");
                    boolean avail = (Boolean) ffmpegLib.getMethod("isAvailable").invoke(null);
                    android.util.Log.i("STVVID", "FfmpegLibrary.isAvailable() = " + avail);
                } catch (Throwable t) {
                    android.util.Log.w("STVVID", "FfmpegLibrary check: " + t);
                }



                // MPEG-1 Layer II audio (many DVB-sourced channels) has no codec of its own on this tablet: borrow the MP3 decoder,



                // as the earlier working build did, otherwise those channels play picture-only



                try {



                    Class<?> mcsClass = c("androidx.media3.exoplayer.mediacodec.MediaCodecSelector");



                    final Object mcsDefault = mcsClass.getField("DEFAULT").get(null);



                    Object mcs = Proxy.newProxyInstance(ClaudeVideo.class.getClassLoader(), new Class<?>[] { mcsClass }, new InvocationHandler() {



                        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        // Object methods: the player removes listeners by equals(); returning null there made release() crash
                        if (method.getDeclaringClass() == Object.class) {
                            String on = method.getName();
                            if (on.equals("equals")) return proxy == args[0];
                            if (on.equals("hashCode")) return System.identityHashCode(proxy);
                            if (on.equals("toString")) return "STVProxy@" + Integer.toHexString(System.identityHashCode(proxy));
                        }



                            if ("getDecoderInfos".equals(method.getName()) && args != null && args.length >= 3) {



                                String mime = (String) args[0];



                                java.util.List<?> list = (java.util.List<?>) method.invoke(mcsDefault, args);



                                if ((list == null || list.isEmpty()) && mime != null



                                        && (mime.equalsIgnoreCase("audio/mpeg-L2") || mime.equalsIgnoreCase("audio/mpeg-L1") || mime.equalsIgnoreCase("audio/x-mpeg"))) {



                                    Object[] a2 = args.clone();



                                    a2[0] = "audio/mpeg";



                                    java.util.List<?> mp3 = (java.util.List<?>) method.invoke(mcsDefault, a2);



                                    if (mp3 != null && !mp3.isEmpty()) return mp3;
                                }
                                if ((list == null || list.isEmpty()) && mime != null) {
                                    if (mime.equalsIgnoreCase("audio/eac3-joc")) {
                                        Object[] a2 = args.clone();
                                        a2[0] = "audio/eac3";
                                        java.util.List<?> eac3 = (java.util.List<?>) method.invoke(mcsDefault, a2);
                                        if (eac3 != null && !eac3.isEmpty()) return eac3;
                                    }
                                    if (mime.equalsIgnoreCase("audio/vnd.dlna.adts") || mime.equalsIgnoreCase("audio/x-aac")) {
                                        Object[] a2 = args.clone();
                                        a2[0] = "audio/mp4a-latm";
                                        java.util.List<?> aac = (java.util.List<?>) method.invoke(mcsDefault, a2);
                                        if (aac != null && !aac.isEmpty()) return aac;
                                    }



                                }



                                return list;



                            }



                            return method.invoke(mcsDefault, args);



                        }



                    });



                    rfClass.getMethod("setMediaCodecSelector", mcsClass).invoke(rf, mcs);



                } catch (Throwable ignoreMcs) {}



                bc.getMethod("setRenderersFactory", c("androidx.media3.exoplayer.RenderersFactory")).invoke(b, wrapRenderers(rf));



            } catch (Throwable ignoreRf) {}







            // Proven TiviMate LoadControl: 50s buffer headroom, 1s instant start, prioritizeTimeOverSizeThresholds = true
            try {
                Class<?> lc = c("androidx.media3.exoplayer.DefaultLoadControl$Builder");
                Object lb = lc.getConstructor().newInstance();
                // was 2s/8s with a 2MB cap (≈3s of HD) -> constant rebuffering on IPTV. Time-based 15-30s buffer, quick start.
                boolean lowRam = false;
                try {
                    if (app != null) {
                        android.app.ActivityManager am = (android.app.ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
                        if (am != null) {
                            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                            am.getMemoryInfo(mi);
                            lowRam = am.isLowRamDevice() || (mi.totalMem > 0 && mi.totalMem <= 2600L * 1024L * 1024L);
                        }
                    }
                } catch (Throwable ignoreMem) {}
                int minBuf = 6000, maxBuf = 25000, bufForPlayback = 500, bufForPlaybackAfterRebuffer = 1800;
                if (bufferMode == 0) { minBuf = 3000; maxBuf = 10000; bufForPlayback = 300; bufForPlaybackAfterRebuffer = 1000; }
                else if (bufferMode == 2) { minBuf = 8000; maxBuf = 28000; bufForPlayback = 2200; bufForPlaybackAfterRebuffer = 4500; }
                else if (bufferMode == 3) { minBuf = 12000; maxBuf = 42000; bufForPlayback = 3500; bufForPlaybackAfterRebuffer = 6000; }
                lc.getMethod("setBufferDurationsMs", int.class, int.class, int.class, int.class).invoke(lb, minBuf, maxBuf, bufForPlayback, bufForPlaybackAfterRebuffer);
                try {
                    lc.getMethod("setBackBuffer", int.class, boolean.class).invoke(lb, 0, false);
                } catch (Throwable ignoreBack) {}
                // Bound native/codec buffer to 16MB on 2GB TVs (prevents 430MB native bloat, zRAM swap, and 1.4s blocking GCs).
                try {
                    int targetBytes = lowRam ? (16 * 1024 * 1024) : (20 * 1024 * 1024);
                    lc.getMethod("setTargetBufferBytes", int.class).invoke(lb, targetBytes);
                } catch (Throwable ignoreB) {}
                try {
                    lc.getMethod("setPrioritizeTimeOverSizeThresholds", boolean.class).invoke(lb, true);
                } catch (Throwable ignoreP) {}
                Object ctl = lc.getMethod("build").invoke(lb);
                bc.getMethod("setLoadControl", c("androidx.media3.exoplayer.LoadControl")).invoke(b, ctl);
            } catch (Throwable ignore) {}







            try { bc.getMethod("setDetachSurfaceTimeoutMs", long.class).invoke(b, 250L); } catch (Throwable ignoreDt) {}
            try { bc.getMethod("setReleaseTimeoutMs", long.class).invoke(b, 350L); } catch (Throwable ignoreRt) {}

            final Object p = bc.getMethod("build").invoke(b);



            player = p;



            final Class<?> pl = c("androidx.media3.common.Player");



            final Class<?> li = c("androidx.media3.common.Player$Listener");



            Object proxy = Proxy.newProxyInstance(li.getClassLoader(), new Class<?>[] {li}, new InvocationHandler() {



                @Override public Object invoke(Object o, final Method m, final Object[] args) {
                    if (m.getName().equals("onPlaybackStateChanged") || m.getName().equals("onPlayerError"))
                        android.util.Log.d("STVVID", "exo " + m.getName() + " " + (args != null && args.length > 0 ? args[0] : ""));
                    // Object methods: ExoPlayer removes listeners with equals(); a null here crashed release() and leaked every player
                    if (m.getDeclaringClass() == Object.class) {
                        String on = m.getName();
                        if (on.equals("equals")) return o == args[0];
                        if (on.equals("hashCode")) return System.identityHashCode(o);
                        if (on.equals("toString")) return "STVListener@" + Integer.toHexString(System.identityHashCode(o));
                    }



                    try {



                        final String n = m.getName();



                        if (player != p) return null;



                        if (n.equals("onPlaybackStateChanged")) {



                            int stt = (Integer) args[0];



                            long nowMs = android.os.SystemClock.uptimeMillis();



                            if (stt == 2 && everReady) {
                                bufStart = nowMs;
                                bufCount++;
                                if (rebufferTimeoutRunnable != null) H.removeCallbacks(rebufferTimeoutRunnable);
                                rebufferTimeoutRunnable = new Runnable() {
                                    @Override public void run() {
                                        if (stopped || player != p) return;
                                        if (fallbackCount == 0 && lastUrl != null && (lastUrl.startsWith("http://") || lastUrl.startsWith("https://"))) {
                                            fallbackCount = 1;
                                            android.util.Log.w("STVVID", "Stream stalled in buffering for 20000ms -> gentle in-place recovery");
                                            try {
                                                Class<?> pl = c("androidx.media3.common.Player");
                                                if (!lastUrl.endsWith(".ts")) {
                                                    try { pl.getMethod("seekToDefaultPosition").invoke(p); } catch (Throwable ignoreSeek) {}
                                                }
                                                setSurfacesVisible(true);
                                                pl.getMethod("prepare").invoke(p);
                                                pl.getMethod("setPlayWhenReady", boolean.class).invoke(p, true);
                                                if (rebufferTimeoutRunnable != null) H.postDelayed(rebufferTimeoutRunnable, 20000);
                                                return;
                                            } catch (Throwable ignoreRec) {}
                                        }
                                        android.util.Log.w("STVVID", "Stream stalled in buffering for 20000ms -> triggering error/fallback");
                                        try {
                                            if (activeCb != null) activeCb.error("Stream stalled");
                                        } catch (Throwable ignore) {}
                                    }
                                };
                                H.postDelayed(rebufferTimeoutRunnable, 20000);
                            } else if (stt == 3) {
                                if (rebufferTimeoutRunnable != null) {
                                    H.removeCallbacks(rebufferTimeoutRunnable);
                                    rebufferTimeoutRunnable = null;
                                }
                                if (bufStart > 0) android.util.Log.d("STVBUF", "rebuffer " + (nowMs - bufStart) + " ms (#" + bufCount + ")");
                                bufStart = 0;
                                everReady = true;
                            }



                        }



                        if (n.equals("onRenderedFirstFrame")) {



                            if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }



                            everReady = true;



                            fallbackCount = 0;



                            H.post(new Runnable() {



                                @Override public void run() {



                                    if (!stopped && player == p && activeCb != null) activeCb.ready();



                                }



                            });



                        }



                        if ((n.equals("onPlaybackStateChanged") && ((Integer) args[0]) == 3) || (n.equals("onIsPlayingChanged") && Boolean.TRUE.equals(args[0]))) {
                            if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }
                            try { pl.getMethod("setVolume", float.class).invoke(p, muted ? 0f : 1.0f); } catch (Throwable ignoreVol) {}
                            H.post(new Runnable() {
                                @Override public void run() {
                                    if (stopped || player != p) return;
                                    fallbackCount = 0;
                                    if (activeCb != null) activeCb.ready();
                                }
                            });
                            attachAudioEnhancer(p);



                        } else if (n.equals("onPlaybackStateChanged") && ((Integer) args[0]) == 4) {



                            if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }



                            H.post(new Runnable() {



                                @Override public void run() {



                                    if (!stopped && player == p && activeCb != null) activeCb.error("ENDED");



                                }



                            });



                        } else if (n.equals("onPlayerError")) {
                            android.util.Log.w("STVVID", "exo error: " + args[0]);



                            if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }



                            String code = "ERROR";



                            try {



                                code = String.valueOf(args[0].getClass().getMethod("getErrorCodeName").invoke(args[0]));



                            } catch (Throwable ignore) {}



                            final String cd = code;
                            final int errSeq = tuneSeq;



                            H.post(new Runnable() {



                                @Override public void run() {



                                    if (errSeq != tuneSeq || player != p) {     // a late error from a replaced player/channel
                                        android.util.Log.w("STVVID", "exo error ignored: seq " + errSeq + "/" + tuneSeq + " samePlayer=" + (player == p) + " stopped=" + stopped);
                                        return;
                                    }
                                    android.util.Log.w("STVVID", "exo error code=" + cd + " fallbackCount=" + fallbackCount);
                                    handleFallback(app, cd);



                                }



                            });



                        } else if (n.equals("onTracksChanged") && args != null && args.length > 0) {
                            if (exoVideoUnsupported(args[0]) && lastUrl != null) {
                                final String vu = lastUrl;
                                final boolean useVlc = vlcOk(app);
                                if (useVlc) VLC_URLS.add(vu);
                                android.util.Log.w("STVVID", "video track not decodable by Exo -> " + (useVlc ? "LibVLC" : "MediaPlayer") + ": " + vu);
                                H.post(new Runnable() {
                                    @Override public void run() {
                                        if (player != p || !vu.equals(lastUrl)) return;
                                        playerEngine = useVlc ? 0 : 4;
                                        inFallback = true;
                                        play(app, vu, lastHdr, activeCb);
                                    }
                                });
                            } else if (exoAudioUnsupported(args[0]) && lastUrl != null && !inFallback && playerEngine != 4) {
                                final String vu = lastUrl;
                                android.util.Log.w("STVVID", "audio track unsupported by Exo -> Native MediaPlayer: " + vu);
                                H.post(new Runnable() {
                                    @Override public void run() {
                                        if (player != p || !vu.equals(lastUrl)) return;
                                        playerEngine = 4;
                                        inFallback = true;
                                        play(app, vu, lastHdr, activeCb);
                                    }
                                });
                            }
                        } else if (n.equals("onAudioSinkError") && lastUrl != null && !inFallback && playerEngine != 4) {
                            final String vu = lastUrl;
                            android.util.Log.w("STVVID", "Exo onAudioSinkError -> fallback to Native MediaPlayer: " + vu);
                            H.post(new Runnable() {
                                @Override public void run() {
                                    if (player != p || !vu.equals(lastUrl)) return;
                                    playerEngine = 4;
                                    inFallback = true;
                                    play(app, vu, lastHdr, activeCb);
                                }
                            });
                        } else if (n.equals("onVideoSizeChanged")) {



                            Object vs = args[0];



                            int w = vs.getClass().getField("width").getInt(vs), h = vs.getClass().getField("height").getInt(vs);



                            float pr = vs.getClass().getField("pixelWidthHeightRatio").getFloat(vs);



                            if (w > 0 && h > 0) {



                                final float ar = w * pr / h;



                                final int fw = w, fh = h;
                                H.post(new Runnable() {
                                    @Override public void run() {
                                        if (host != null) {
                                            try {
                                                SurfaceView curSv = host.sv;
                                                if (curSv != null) {
                                                    SurfaceView prevSv = lastFixedSv != null ? lastFixedSv.get() : null;
                                                    if (curSv != prevSv || Math.abs(fw - lastFixedW) > 1 || Math.abs(fh - lastFixedH) > 1) {
                                                        curSv.getHolder().setFixedSize(fw, fh);
                                                        lastFixedSv = new java.lang.ref.WeakReference<SurfaceView>(curSv);
                                                        lastFixedW = fw;
                                                        lastFixedH = fh;
                                                    }
                                                }
                                            } catch (Throwable ignore) {}
                                            host.setAspect(ar);
                                        }
                                    }
                                });



                            }



                        }



                    } catch (Throwable ignore) {}



                    Class<?> r = m.getReturnType();



                    if (r == boolean.class) return Boolean.FALSE;



                    if (r == int.class) return 0;



                    return null;



                }



            });



            pl.getMethod("addListener", li).invoke(p, proxy);



            if (host != null) {
                pl.getMethod("setVideoSurfaceView", SurfaceView.class).invoke(p, host.sv);
                if (host.sv != null) lastSurfaceView = new java.lang.ref.WeakReference<SurfaceView>(host.sv);
                if (android.os.Build.VERSION.SDK_INT >= 30 && host.sv != null) {
                    try {
                        android.view.Surface s = host.sv.getHolder().getSurface();
                        if (s != null && s.isValid()) {
                            s.setFrameRate(25.0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                        }
                    } catch (Throwable ignored) {}
                }
            }



            Object item = buildMediaItem(url);



            pl.getMethod("setMediaItem", c("androidx.media3.common.MediaItem")).invoke(p, item);



            try {



                Class<?> aac = c("androidx.media3.common.AudioAttributes$Builder");



                Object aab = aac.getConstructor().newInstance();



                aac.getMethod("setUsage", int.class).invoke(aab, 1);



                aac.getMethod("setContentType", int.class).invoke(aab, 3);



                Object aa = aac.getMethod("build").invoke(aab);



                pl.getMethod("setAudioAttributes", c("androidx.media3.common.AudioAttributes"), boolean.class).invoke(p, aa, true);



            } catch (Throwable ignoreAudio) {}



            pl.getMethod("setPlayWhenReady", boolean.class).invoke(p, true);



            pl.getMethod("prepare").invoke(p);



            applyRatio();



            applySpeed();



            applyVolume();



            applyQuality(bg ? 480 : quality == 0 ? 2160 : QH[quality]);



            if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }



            exoTimeoutRunnable = new Runnable() {



                @Override public void run() {



                    if (!everReady && player != null) {



                        android.util.Log.w("STVVID", "ExoPlayer setup timeout (15s) without ready; handling fallback");



                        // no stop() here: it set stopped=true and handleFallback() then returned at once -> black screen (handleFallback stops the player itself)



                        handleFallback(app, "EXO_TIMEOUT");



                    }



                }



            };



            H.postDelayed(exoTimeoutRunnable, 15000);      // 6 s was shorter than a slow channel's start (5 s buffer): it jumped to a "backup source"



        } catch (Throwable e) {



            android.util.Log.d("STVVID", "ExoPlayer play failed " + e);



            handleFallback(app, "SETUP");



        }



    }







    private static android.media.audiofx.LoudnessEnhancer enhancer;







    private static int lastEnhancerSid = -1;

    private static void attachAudioEnhancer(Object p) {
        try {
            if (p != null) {
                java.lang.reflect.Method m = p.getClass().getMethod("getAudioSessionId");
                int sid = (Integer) m.invoke(p);
                if (sid > 0 && enhancer != null && sid == lastEnhancerSid) {
                    return;
                }
                if (enhancer != null) {
                    try { enhancer.release(); } catch (Throwable ignore) {}
                    enhancer = null;
                    lastEnhancerSid = -1;
                }
                if (sid > 0) {
                    android.media.audiofx.LoudnessEnhancer le = new android.media.audiofx.LoudnessEnhancer(sid);
                    le.setTargetGain(300);
                    le.setEnabled(true);
                    enhancer = le;
                    lastEnhancerSid = sid;
                }
            }
        } catch (Throwable ignore) {}
    }







    static String audioInfo = "";



    static boolean muted, bg;







    static void mute(boolean m) {



        muted = m;



        applyVolume();



    }







    private static void applyVolume() {



        try {



            if (player != null) c("androidx.media3.common.Player").getMethod("setVolume", float.class).invoke(player, muted ? 0f : 1f);



            if (vlcPlayer != null) vlcPlayer.getClass().getMethod("setVolume", int.class).invoke(vlcPlayer, muted ? 0 : 100);



            if (sysPlayer != null) sysPlayer.setVolume(muted ? 0f : 1f, muted ? 0f : 1f);



        } catch (Throwable ignore) {}



    }







    static long duration() {



        try {



            if (player != null) return (Long) c("androidx.media3.common.Player").getMethod("getDuration").invoke(player);



            if (vlcPlayer != null) return (Long) vlcPlayer.getClass().getMethod("getLength").invoke(vlcPlayer);



            if (sysPlayer != null) return sysPlayer.getDuration();



        } catch (Throwable e) {}



        return 0;



    }







    static long position() {



        try {



            if (player != null) return (Long) c("androidx.media3.common.Player").getMethod("getCurrentPosition").invoke(player);



            if (vlcPlayer != null) return (Long) vlcPlayer.getClass().getMethod("getTime").invoke(vlcPlayer);



            if (sysPlayer != null) return sysPlayer.getCurrentPosition();



        } catch (Throwable e) {}



        return 0;



    }







    static void seek(long ms) {



        try {



            if (player != null) c("androidx.media3.common.Player").getMethod("seekTo", long.class).invoke(player, ms);



            if (vlcPlayer != null) vlcPlayer.getClass().getMethod("setTime", long.class).invoke(vlcPlayer, ms);



            if (sysPlayer != null && android.os.Build.VERSION.SDK_INT >= 26) sysPlayer.seekTo(ms, MediaPlayer.SEEK_CLOSEST);



            else if (sysPlayer != null) sysPlayer.seekTo((int) ms);



        } catch (Throwable ignore) {}



    }







    static void attach() {



        try {



            if (player != null && host != null) {



                c("androidx.media3.common.Player").getMethod("setVideoSurfaceView", SurfaceView.class).invoke(player, host.sv);



            }



        } catch (Throwable ignore) {}



    }







    static boolean active() {



        return player != null || vlcPlaying || sysPlaying;



    }







    static void setSpeed(float speed) {



        try {



            if (player != null) {



                c("androidx.media3.common.Player").getMethod("setPlaybackSpeed", float.class).invoke(player, speed);



            }



            if (vlcPlayer != null) {



                vlcPlayer.getClass().getMethod("setRate", float.class).invoke(vlcPlayer, speed);



            }



            if (sysPlayer != null && android.os.Build.VERSION.SDK_INT >= 23) {



                android.media.PlaybackParams params = sysPlayer.getPlaybackParams();



                if (params != null) {



                    params.setSpeed(speed);



                    sysPlayer.setPlaybackParams(params);



                }



            }



        } catch (Throwable ignore) {}



    }







    static void setPlaying(boolean on) {



        if (!on) {
            // paused (user / Home / screen-off): start/stall watchdogs and the VLC auto-reconnect must not fire a
            // fallback or play() later, which would restart the stream (audio) while it is meant to be paused
            if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }
            if (rebufferTimeoutRunnable != null) { H.removeCallbacks(rebufferTimeoutRunnable); rebufferTimeoutRunnable = null; }
            if (vlcTimeoutRunnable != null) { H.removeCallbacks(vlcTimeoutRunnable); vlcTimeoutRunnable = null; }
            if (vlcReconnectTask != null) { H.removeCallbacks(vlcReconnectTask); vlcReconnectTask = null; }
        }
        try {



            if (player != null) c("androidx.media3.common.Player").getMethod("setPlayWhenReady", boolean.class).invoke(player, on);



            if (vlcPlayer != null) {



                if (on) vlcPlayer.getClass().getMethod("play").invoke(vlcPlayer);



                else vlcPlayer.getClass().getMethod("pause").invoke(vlcPlayer);



            }



            if (sysPlayer != null) {



                if (on) sysPlayer.start();



                else sysPlayer.pause();



            }



        } catch (Throwable ignore) {}



    }







    /** Releases an ExoPlayer asynchronously on its application looper so channel/engine zapping never stalls the caller frame. */
    private static void releaseExo(final Object p) {
        if (p == null) return;
        Runnable r = new Runnable() {
            @Override public void run() {
                if (p == player) return;
                try {
                    Class<?> pl = c("androidx.media3.common.Player");
                    try { pl.getMethod("stop").invoke(p); } catch (Throwable ignore) {}
                    try { pl.getMethod("clearMediaItems").invoke(p); } catch (Throwable ignore) {}
                    if (player == null && sysPlayer == null && vlcPlayer == null && p != player) {
                        setSurfacesVisible(false);
                    }
                    pl.getMethod("release").invoke(p);
                } catch (Throwable e) {
                    android.util.Log.w("STVVID", "Exo release failed", e instanceof java.lang.reflect.InvocationTargetException ? e.getCause() : e);
                }
            }
        };
        android.os.Looper lp = null;
        try {
            lp = (android.os.Looper) c("androidx.media3.common.Player").getMethod("getApplicationLooper").invoke(p);
        } catch (Throwable ignore) {
        }
        if (lp == null) lp = android.os.Looper.getMainLooper();
        new Handler(lp).postDelayed(r, 60);
    }

    /**
     * Ported from TV: ExoPlayer could send AC-3 / E-AC-3 to the audio HAL as passthrough; that output dies (AudioTrack write -6)
     * right after the picture starts and the player resets (freeze). The audio sink is wrapped so it accepts PCM only; compressed
     * audio then goes through the device's own decoder. (The TV's FFmpeg audio renderer is NOT added here.)
     */
    static boolean pcmOnly = true;

    private static Object wrapRenderers(final Object rf) {
        try {
            final Class<?> rfi = c("androidx.media3.exoplayer.RenderersFactory");
            final Class<?> sinkI = c("androidx.media3.exoplayer.audio.AudioSink");
            final Class<?> audioR = c("androidx.media3.exoplayer.audio.MediaCodecAudioRenderer");
            return Proxy.newProxyInstance(rfi.getClassLoader(), new Class<?>[] {rfi}, new InvocationHandler() {
                @Override public Object invoke(Object o, Method m, Object[] args) throws Throwable {
                    if (m.getDeclaringClass() == Object.class) {
                        String n = m.getName();
                        if (n.equals("equals")) return o == args[0];
                        if (n.equals("hashCode")) return System.identityHashCode(o);
                        return "STVPcmRenderers";
                    }
                    Object out;
                    try { out = m.invoke(rf, args); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
                    if (!"createRenderers".equals(m.getName()) || !(out instanceof Object[])) return out;
                    for (Object r : (Object[]) out) {
                        if (!pcmOnly || r == null || !audioR.isInstance(r)) continue;
                        for (Class<?> k = r.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
                            for (java.lang.reflect.Field f : k.getDeclaredFields()) {
                                if (f.getType() != sinkI) continue;
                                f.setAccessible(true);
                                final Object real = f.get(r);
                                if (real == null) continue;
                                f.set(r, Proxy.newProxyInstance(sinkI.getClassLoader(), new Class<?>[] {sinkI}, new InvocationHandler() {
                                    @Override public Object invoke(Object so, Method sm, Object[] sa) throws Throwable {
                                        String sn = sm.getName();
                                        if (sm.getDeclaringClass() == Object.class) {
                                            if (sn.equals("equals")) return so == sa[0];
                                            if (sn.equals("hashCode")) return System.identityHashCode(so);
                                            return "STVPcmSink";
                                        }
                                        if ((sn.equals("supportsFormat") || sn.equals("getFormatSupport")) && sa != null && sa.length == 1 && !isRawAudio(sa[0]))
                                            return sn.equals("supportsFormat") ? (Object) Boolean.FALSE : (Object) Integer.valueOf(0);   // SINK_FORMAT_UNSUPPORTED
                                        try { return sm.invoke(real, sa); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
                                    }
                                }));
                                android.util.Log.d("STVVID", "audio sink: PCM only (no AC-3 passthrough)");
                            }
                        }
                    }
                    return out;
                }
            });
        } catch (Throwable t) {
            android.util.Log.w("STVVID", "wrapRenderers " + t);
            return rf;
        }
    }

    private static boolean isRawAudio(Object format) {
        try {
            Object mime = format.getClass().getField("sampleMimeType").get(format);
            return "audio/raw".equals(mime);
        } catch (Throwable t) {
            return true;   // unknown: leave the sink's own answer
        }
    }

    static void setSurfacesVisible(boolean show) {
        try {
            if (host != null) {
                int vis = show ? View.VISIBLE : View.INVISIBLE;
                if (host.getVisibility() != vis) host.setVisibility(vis);
                if (host.sv != null && host.sv.getVisibility() != vis) host.sv.setVisibility(vis);
            }
        } catch (Throwable ignore) {}
    }

    static void trimCaches() {
        if (player == null && vlcPlayer == null && sysPlayer == null) {
            stopped = true;
            if (enhancer != null) {
                try { enhancer.release(); } catch (Throwable ignore) {}
                enhancer = null;
            }
        }
    }

    static void softStop() {
        ++tuneSeq;
        activeCb = null;
        lastSurfaceView = null;
        lastFixedSv = null;
        lastFixedW = -1;
        lastFixedH = -1;
        if (player == null) {
            stop();
            return;
        }
        stopped = true;
        everReady = false;
        if (exoTimeoutRunnable != null) { H.removeCallbacks(exoTimeoutRunnable); exoTimeoutRunnable = null; }
        if (rebufferTimeoutRunnable != null) { H.removeCallbacks(rebufferTimeoutRunnable); rebufferTimeoutRunnable = null; }
        stopVlc();
        stopMediaPlayer();
        setSurfacesVisible(false);
        try {
            Class<?> pl = c("androidx.media3.common.Player");
            try { pl.getMethod("setVolume", float.class).invoke(player, 0f); } catch (Throwable ignore) {}
            try { pl.getMethod("setPlayWhenReady", boolean.class).invoke(player, false); } catch (Throwable ignore) {}
        } catch (Throwable t) {
            android.util.Log.w("STVVID", "softStop failed, falling back to stop", t);
            stop();
        }
    }

    static void stop() {
        stop(true);
    }

    private static void stop(boolean hideSurfaces) {
        ++tuneSeq;
        stopped = true;
        activeCb = null;
        lastSurfaceView = null;
        lastFixedSv = null;
        lastFixedW = -1;
        lastFixedH = -1;
        if (player != null) android.util.Log.d("STVVID", "stop", new Throwable("who"));

        if (exoTimeoutRunnable != null) {
            H.removeCallbacks(exoTimeoutRunnable);
            exoTimeoutRunnable = null;
        }
        if (rebufferTimeoutRunnable != null) {
            H.removeCallbacks(rebufferTimeoutRunnable);
            rebufferTimeoutRunnable = null;
        }



        stopVlc();



        stopMediaPlayer();



        if (enhancer != null) {



            try { enhancer.release(); } catch (Throwable ignore) {}



            enhancer = null;



        }
        lastEnhancerSid = -1;



        final Object p = player;



        player = null;



        if (p != null) {
            try {
                Class<?> pl = c("androidx.media3.common.Player");
                try { pl.getMethod("setVolume", float.class).invoke(p, 0f); } catch (Throwable ignore) {}
                try { pl.getMethod("setPlayWhenReady", boolean.class).invoke(p, false); } catch (Throwable ignore) {}
                if (hideSurfaces) setSurfacesVisible(false);
                releaseExo(p);
            } catch (Throwable t) {
                android.util.Log.e("STVVID", "Error releasing player", t);
            }
        }
    }





    // ===================================================================================================
    // Compat layer (2026-11-28): the IPTV player above is the pre-Antigravity engine (owner: it zapped fast
    // and never hung). The settings / track / external-player API below is what the newer menus and the
    // offline player call. Engine, buffer and user-agent choices are stored but the proven engine logic decides.
    // ===================================================================================================
    static int preferredEngine = -1;
    static int bufferMode = 1;
    static int uaPresetIdx = 2;
    static String customUa = "";
    static final String[] BUFFER_NAMES = {
        "Fast Zap (Ultra · 180ms)",
        "Balanced (Default · 220ms)",
        "Smooth Anti-Buffer (900ms)",
        "Heavy / Unstable Net (1.6s)"
    };
    static final String[] UA_NAMES = {
        "IPTV Smarters Pro", "TiviMate Player", "VLC Media Player", "ExoPlayer Media3", "Chrome Desktop", "Custom User-Agent"
    };
    private static final String[] COMPAT_UA_VALS = {
        "IPTVSmartersPro/3.1.5 (Android; Mobile)",
        "TiviMate/4.7.0 (Linux; Android TV)",
        "VLC/3.0.21 LibVLC/3.0.21",
        "AndroidXMedia3/1.3.1 (Linux; Android)",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
        ""
    };

    static void setTestEngine(int e) {}
    static boolean recentlyFellBack() { return false; }

    static String effectiveDefaultUa() {
        if (uaPresetIdx == COMPAT_UA_VALS.length - 1 && customUa != null && customUa.trim().length() > 0) return customUa.trim();
        if (uaPresetIdx >= 0 && uaPresetIdx < COMPAT_UA_VALS.length - 1) return COMPAT_UA_VALS[uaPresetIdx];
        return COMPAT_UA_VALS[2];
    }

    static void setBufferMode(int m) {
        bufferMode = Math.max(0, Math.min(BUFFER_NAMES.length - 1, m));
        save("buffer_mode", bufferMode);
    }

    static void setUaPreset(int idx, String custom) {
        uaPresetIdx = Math.max(0, Math.min(UA_NAMES.length - 1, idx));
        if (custom != null) customUa = custom.trim();
        try {
            if (ClaudeX.ctx != null) {
                ClaudeX.ctx.getSharedPreferences("stv_video", Context.MODE_PRIVATE).edit()
                        .putInt("ua_preset", uaPresetIdx).putString("custom_ua", customUa).apply();
            }
        } catch (Throwable ignore) {}
    }

    /** {group, trackIndex, label, selected} of every supported track of one type (3 = text). */
    private static java.util.List<Object[]> compatTracks(Object p, int type) {
        java.util.List<Object[]> out = new java.util.ArrayList<Object[]>();
        if (p == null) return out;
        try {
            Object tracks = c("androidx.media3.common.Player").getMethod("getCurrentTracks").invoke(p);
            java.util.List<?> groups = (java.util.List<?>) tracks.getClass().getMethod("getGroups").invoke(tracks);
            for (Object g : groups) {
                if ((Integer) g.getClass().getMethod("getType").invoke(g) != type) continue;
                int len = g.getClass().getField("length").getInt(g);
                for (int i = 0; i < len; i++) {
                    if (!(Boolean) g.getClass().getMethod("isTrackSupported", int.class).invoke(g, i)) continue;
                    Object f = g.getClass().getMethod("getTrackFormat", int.class).invoke(g, i);
                    String label = null, lang = null;
                    try { label = (String) f.getClass().getField("label").get(f); } catch (Throwable ignore) {}
                    try { lang = (String) f.getClass().getField("language").get(f); } catch (Throwable ignore) {}
                    String name = label != null && label.length() > 0 ? label : langName(lang);
                    boolean sel = (Boolean) g.getClass().getMethod("isTrackSelected", int.class).invoke(g, i);
                    out.add(new Object[] {g, i, name, sel});
                }
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static boolean compatOverride(Object p, Object[] trk, int type, boolean disable) {
        if (p == null) return false;
        try {
            Class<?> pl = c("androidx.media3.common.Player");
            Object params = pl.getMethod("getTrackSelectionParameters").invoke(p);
            Object b = params.getClass().getMethod("buildUpon").invoke(params);
            try { b.getClass().getMethod("setTrackTypeDisabled", int.class, boolean.class).invoke(b, type, disable); } catch (Throwable ignore) {}
            if (!disable && trk != null) {
                Object tg = trk[0].getClass().getMethod("getMediaTrackGroup").invoke(trk[0]);
                Object ov = c("androidx.media3.common.TrackSelectionOverride").getConstructor(c("androidx.media3.common.TrackGroup"), int.class).newInstance(tg, trk[1]);
                b.getClass().getMethod("setOverrideForType", c("androidx.media3.common.TrackSelectionOverride")).invoke(b, ov);
            }
            pl.getMethod("setTrackSelectionParameters", c("androidx.media3.common.TrackSelectionParameters")).invoke(p, b.getClass().getMethod("build").invoke(b));
            return true;
        } catch (Throwable t) {
            android.util.Log.w("STVVID", "track override " + t);
            return false;
        }
    }

    private static java.util.List<int[]> vlcTrackIds(String getter) {
        java.util.List<int[]> ids = new java.util.ArrayList<int[]>();
        if (vlcPlayer == null) return ids;
        try {
            Object arr = vlcPlayer.getClass().getMethod(getter).invoke(vlcPlayer);
            if (arr != null && arr.getClass().isArray()) {
                for (Object td : (Object[]) arr) {
                    if (td == null) continue;
                    int id = td.getClass().getField("id").getInt(td);
                    if (id > 0) ids.add(new int[] {id});
                }
            }
        } catch (Throwable ignore) {}
        return ids;
    }

    private static java.util.List<String> vlcTrackNames(String getter, String prefix) {
        java.util.List<String> names = new java.util.ArrayList<String>();
        if (vlcPlayer == null) return names;
        try {
            Object arr = vlcPlayer.getClass().getMethod(getter).invoke(vlcPlayer);
            if (arr != null && arr.getClass().isArray()) {
                for (Object td : (Object[]) arr) {
                    if (td == null) continue;
                    int id = td.getClass().getField("id").getInt(td);
                    if (id <= 0) continue;
                    String n = (String) td.getClass().getField("name").get(td);
                    names.add(n != null && n.trim().length() > 0 ? n.trim() : (prefix + id));
                }
            }
        } catch (Throwable ignore) {}
        return names;
    }

    static java.util.List<String> getAudioTrackList() {
        if (vlcPlayer != null) return vlcTrackNames("getAudioTracks", "Track ");
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (Object[] t : exoAudioTracks(player)) names.add((String) t[2]);
        return names;
    }

    static int getSelectedAudioTrackIndex() {
        if (vlcPlayer != null) {
            try {
                int cur = (Integer) vlcPlayer.getClass().getMethod("getAudioTrack").invoke(vlcPlayer);
                java.util.List<int[]> ids = vlcTrackIds("getAudioTracks");
                for (int i = 0; i < ids.size(); i++) if (ids.get(i)[0] == cur) return i;
            } catch (Throwable ignore) {}
            return -1;
        }
        java.util.List<Object[]> l = exoAudioTracks(player);
        for (int i = 0; i < l.size(); i++) if (Boolean.TRUE.equals(l.get(i)[3])) return i;
        return l.isEmpty() ? -1 : 0;
    }

    static boolean selectAudioTrackIndex(int index) {
        if (vlcPlayer != null) {
            java.util.List<int[]> ids = vlcTrackIds("getAudioTracks");
            if (index < 0 || index >= ids.size()) return false;
            try { vlcPlayer.getClass().getMethod("setAudioTrack", int.class).invoke(vlcPlayer, ids.get(index)[0]); return true; } catch (Throwable ignore) {}
            return false;
        }
        java.util.List<Object[]> l = exoAudioTracks(player);
        if (index < 0 || index >= l.size()) return false;
        return compatOverride(player, l.get(index), 1, false);
    }

    static java.util.List<String> getSubtitleTrackList() {
        if (vlcPlayer != null) return vlcTrackNames("getSpuTracks", "Subtitle ");
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (Object[] t : compatTracks(player, 3)) names.add((String) t[2]);
        return names;
    }

    static String getSubtitleTrackName() {
        if (vlcPlayer != null) {
            try {
                int cur = (Integer) vlcPlayer.getClass().getMethod("getSpuTrack").invoke(vlcPlayer);
                if (cur <= 0) return "Off";
                java.util.List<int[]> ids = vlcTrackIds("getSpuTracks");
                java.util.List<String> names = vlcTrackNames("getSpuTracks", "Subtitle ");
                for (int i = 0; i < ids.size() && i < names.size(); i++) if (ids.get(i)[0] == cur) return names.get(i);
                return "Sub " + cur;
            } catch (Throwable ignore) {}
            return "Off";
        }
        for (Object[] t : compatTracks(player, 3)) if (Boolean.TRUE.equals(t[3])) return (String) t[2];
        return "Off";
    }

    static boolean selectSubtitleTrackIndex(int index) {
        if (vlcPlayer != null) {
            try {
                if (index < 0) { vlcPlayer.getClass().getMethod("setSpuTrack", int.class).invoke(vlcPlayer, -1); return true; }
                java.util.List<int[]> ids = vlcTrackIds("getSpuTracks");
                if (index < ids.size()) { vlcPlayer.getClass().getMethod("setSpuTrack", int.class).invoke(vlcPlayer, ids.get(index)[0]); return true; }
            } catch (Throwable ignore) {}
            return false;
        }
        if (index < 0) return compatOverride(player, null, 3, true);
        java.util.List<Object[]> l = compatTracks(player, 3);
        return index < l.size() && compatOverride(player, l.get(index), 3, false);
    }

    static String cycleSubtitleTrack() {
        java.util.List<String> list = getSubtitleTrackList();
        if (list.isEmpty()) return "None";
        String curName = getSubtitleTrackName();
        if ("Off".equals(curName)) { selectSubtitleTrackIndex(0); return list.get(0); }
        int curIdx = list.indexOf(curName);
        if (curIdx < 0 || curIdx + 1 >= list.size()) { selectSubtitleTrackIndex(-1); return "Off"; }
        selectSubtitleTrackIndex(curIdx + 1);
        return list.get(curIdx + 1);
    }

    public static void openExternalPlayer(android.app.Activity a, String url, String title, String headers) {
        if (a == null || url == null || url.length() == 0) return;
        try {
            String cleanUrl = url;
            String hdrStr = headers;
            int pipe = url.indexOf('|');
            if (pipe > 0) {
                cleanUrl = url.substring(0, pipe);
                String pipeHdr = url.substring(pipe + 1);
                hdrStr = (hdrStr == null || hdrStr.isEmpty()) ? pipeHdr : (hdrStr + "\n" + pipeHdr);
            }
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
            i.setDataAndType(toUri(cleanUrl), "video/*");
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (title != null && title.length() > 0) i.putExtra("title", title);
            if (hdrStr != null && hdrStr.length() > 0) {
                java.util.ArrayList<String> flat = new java.util.ArrayList<String>();
                for (String part : hdrStr.split("[\\n&]")) {
                    int eq = part.indexOf('=');
                    int col = part.indexOf(':');
                    int cut = eq > 0 ? eq : col;
                    if (cut > 0) { flat.add(part.substring(0, cut).trim()); flat.add(part.substring(cut + 1).trim()); }
                }
                if (!flat.isEmpty()) i.putExtra("headers", flat.toArray(new String[0]));
            }
            android.content.Intent chooser = android.content.Intent.createChooser(i, title != null && !title.isEmpty() ? title : "Open with External Player");
            chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(chooser);
        } catch (Throwable t) {
            android.util.Log.w("STVVID", "openExternalPlayer failed: " + t);
        }
    }
}
