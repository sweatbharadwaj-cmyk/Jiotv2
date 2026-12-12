package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * iMPlayer-derived IPTV & Media Player Engine.
 *
 * Architecture:
 *  - Single reused AndroidX Media3 ExoPlayer instance (no per-zap teardown overhead)
 *  - Hybrid HW-Video + Native FFmpeg Audio (FfmpegAudioRenderer / ExperimentalFfmpegVideoRenderer + libffmpegJNI.so)
 *  - Persistent HTTP/1.1 keep-alive connections via DefaultHttpDataSource.Factory (no Connection: close)
 *  - Fast MPEG-TS PAT/PMT sync + low-latency startup DefaultLoadControl with anti-stall rebuffer headroom
 *  - Guaranteed audible output: AudioAttributes USAGE_MEDIA + platform AudioFocus + stereo PCM downmix + volume 1.0f
 */
final class ClaudeImPlayer {

    private ClaudeImPlayer() {}

    interface CB {
        void ready();
        void error(String code);
    }

    static final String[] ENGINES = {
        "iMPlayer Media3 + FFmpeg (Instant Zero-Buffer)"
    };

    static final String[] RATIO_NAMES = {
        "Fit", "Fill (Full)", "Stretch (Raw)", "Zoom (125%)", "Zoom (150%)", "16:9", "4:3"
    };

    static final String[] QUAL = {
        "Best (Adaptive)", "1080p (FHD)", "720p (HD)", "4K (2160p)", "480p (SD)"
    };
    static final int[] QH = {Integer.MAX_VALUE, 1080, 720, 2160, 480};

    static final float[] SPEEDS = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f};

    static final String[] BUFFER_NAMES = {
        "Low Latency (Instant)", "Small", "Default (Zero Buffer)", "Big", "Extra Big"
    };

    static final String[] UA_NAMES = {
        "iMPlayer (Default)",
        "IPTV Smarters",
        "TiviMate",
        "VLC Media Player",
        "ExoPlayer AndroidTV",
        "Custom User-Agent"
    };
    private static final String[] UA_VALS = {
        "iMPlayer",
        "IPTVSmartersPro/3.1.5 (Android; Mobile)",
        "TiviMate/4.7.0 (Linux; Android)",
        "VLC/3.0.21 LibVLC/3.0.21",
        "AndroidXMedia3/1.9.4 (Linux;Android 14)",
        ""
    };
    private static final String[] FALLBACK_UAS = {
        "IPTVSmartersPro/3.1.5 (Android; Mobile)",
        "VLC/3.0.21 LibVLC/3.0.21",
        "Lavf/60.16.100",
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    };

    static final String[] DELAY_NAMES = {
        "0ms (Sync)", "+50ms", "+100ms", "+200ms", "-50ms", "-100ms"
    };
    static final int[] DELAY_VALS = {0, 50, 100, 200, -50, -100};

    // Audio MIME types routed to FfmpegAudioRenderer -> PCM stereo whenever libffmpegJNI.so is loaded
    private static final Set<String> FFMPEG_AUDIO_MIMES = new HashSet<String>();
    static {
        FFMPEG_AUDIO_MIMES.add("audio/ac3");
        FFMPEG_AUDIO_MIMES.add("audio/eac3");
        FFMPEG_AUDIO_MIMES.add("audio/eac3-joc");
        FFMPEG_AUDIO_MIMES.add("audio/ac4");
        FFMPEG_AUDIO_MIMES.add("audio/vnd.dts");
        FFMPEG_AUDIO_MIMES.add("audio/vnd.dts.hd");
        FFMPEG_AUDIO_MIMES.add("audio/vnd.dts.uhd");
        FFMPEG_AUDIO_MIMES.add("audio/true-hd");
        FFMPEG_AUDIO_MIMES.add("audio/mpeg-L2");
        FFMPEG_AUDIO_MIMES.add("audio/mpeg-L1");
        FFMPEG_AUDIO_MIMES.add("audio/mp2");
        FFMPEG_AUDIO_MIMES.add("audio/opus");
        FFMPEG_AUDIO_MIMES.add("audio/vorbis");
        FFMPEG_AUDIO_MIMES.add("audio/flac");
        FFMPEG_AUDIO_MIMES.add("audio/alac");
    }

    // Persisted playback preferences (shared keys with stv_video)
    static int ratio = 2;           // 2 = Stretch (Raw, full display) is the DEFAULT for IPTV (index 1 is Fill/cover)
    static int speedIdx = 1;        // 1.0x
    static int quality = 0;         // Best (Adaptive)
    static int preferredEngine = 0;
    static int playerEngine = 0;
    static int decoderMode = 0;     // 0 Auto (HW Video + FFmpeg Audio), 1 HW Only, 2 SW Safe (FFmpeg)
    static int bufferMode = 2;      // 2 Default (Zero Buffer)
    static int uaPresetIdx = 0;     // 0 iMPlayer
    static int audioDelayIdx = 0;
    static String customUa = "";

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final ConcurrentHashMap<String, Class<?>> CLASS_CACHE =
            new ConcurrentHashMap<String, Class<?>>();

    private static Context appCtx;
    private static Host host;
    private static Object player;
    private static Object trackSelector;
    private static Object httpFactory;
    private static Object extractorsFactory;
    private static Object mediaSourceFactory;
    private static Object bandwidthMeter;
    private static Object listenerProxy;
    private static Object frameListenerProxy;

    private static int builtDecoderMode = -1;
    private static int builtBufferMode = -1;
    private static boolean ffmpegChecked = false;
    private static boolean ffmpegAvailable = false;

    private static CB activeCb;
    private static int playSeq = 0;
    private static int userAudioTrackIdx = -1;
    private static boolean everReady = false;
    private static boolean stopped = true;
    private static boolean swFallbackTried = false;
    private static boolean bufEscalated = false;
    private static boolean mimeFallbackRetried = false;
    private static boolean forcedMimeUsed = false;
    private static int uaFallbackIdx = 0;
    private static int stallRecoveries = 0;
    private static int behindWindowRecoveries = 0;
    private static String lastUrl = "";
    private static String lastHdr = "";

    // Live stream telemetry (resolution, measured FPS, bitrate, codecs)
    private static volatile int curWidth = 0;
    private static volatile int curHeight = 0;
    private static volatile float curFps = 0f;
    private static volatile long fpsCountStartNs = 0L;
    private static volatile int fpsFrameCount = 0;

    private static Runnable startupTimeoutTask;
    private static Runnable stallTimeoutTask;

    /** Video display host wrapping a SurfaceView + optional SubtitleView overlay with aspect/zoom scaling. */
    static final class Host extends FrameLayout {
        private float ar = 16f / 9f;
        final SurfaceView sv;
        private View subView;

        Host(Context c) {
            super(c);
            setBackgroundColor(0xff000000);
            sv = new SurfaceView(c);
            sv.setClickable(false);
            sv.setFocusable(false);
            sv.setZOrderMediaOverlay(false);
            sv.getHolder().addCallback(new android.view.SurfaceHolder.Callback() {
                @Override public void surfaceCreated(android.view.SurfaceHolder holder) {
                    if (player != null && !stopped) attachSurface(sv);
                }
                @Override public void surfaceChanged(android.view.SurfaceHolder holder, int format, int width, int height) {}
                @Override public void surfaceDestroyed(android.view.SurfaceHolder holder) {}
            });
            addView(sv, new FrameLayout.LayoutParams(-1, -1));
            try {
                Class<?> svc = cls("androidx.media3.ui.SubtitleView");
                if (svc != null) {
                    subView = (View) svc.getConstructor(Context.class).newInstance(c);
                    subView.setClickable(false);
                    subView.setFocusable(false);
                    subView.setVisibility(View.GONE);
                    addView(subView, new FrameLayout.LayoutParams(-1, -1));
                }
            } catch (Throwable ignore) {
                subView = null;
            }
        }

        void setAspect(float a) {
            if (a > 0.1f && Math.abs(a - ar) > 0.002f) {
                ar = a;
                requestLayout();
            }
        }

        void updateCues(List<?> cues) {
            if (subView == null) return;
            try {
                boolean hasCues = cues != null && !cues.isEmpty();
                subView.setVisibility(hasCues ? View.VISIBLE : View.GONE);
                subView.getClass().getMethod("setCues", List.class).invoke(subView, cues);
            } catch (Throwable ignore) {}
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = MeasureSpec.getSize(hSpec);
            if (w <= 0 || h <= 0) {
                super.onMeasure(wSpec, hSpec);
                return;
            }
            int vw = w, vh = h;
            float targetAr = (ar > 0.1f && !Float.isNaN(ar)) ? ar : (16f / 9f);
            if (ratio == 1) {
                // 1 = Fill (Full Display): proportional cover (zero black bars, zero aspect distortion)
                float viewAr = (float) w / (float) h;
                if (targetAr >= viewAr) {
                    vh = h;
                    vw = Math.round(h * targetAr);
                } else {
                    vw = w;
                    vh = Math.round(w / targetAr);
                }
            } else if (ratio == 2) {
                // 2 = Stretch (Raw)
                vw = w;
                vh = h;
            } else if (ratio == 3 || ratio == 4) {
                // Zoom 125% / 150% while preserving aspect ratio without distortion
                float zoom = (ratio == 3) ? 1.25f : 1.50f;
                int fitH = Math.round(w / targetAr);
                int fitW = w;
                if (fitH > h) {
                    fitH = h;
                    fitW = Math.round(h * targetAr);
                }
                vw = Math.round(fitW * zoom);
                vh = Math.round(fitH * zoom);
            } else {
                if (ratio == 5) targetAr = 16f / 9f;
                else if (ratio == 6) targetAr = 4f / 3f;
                // 0 = Fit, 5 = 16:9, 6 = 4:3
                vh = Math.round(w / targetAr);
                if (vh > h) {
                    vh = h;
                    vw = Math.round(h * targetAr);
                } else {
                    vw = w;
                }
            }
            vw = Math.max(2, (vw + 1) & ~1);
            vh = Math.max(2, (vh + 1) & ~1);
            setMeasuredDimension(w, h);
            sv.measure(MeasureSpec.makeMeasureSpec(vw, MeasureSpec.EXACTLY),
                       MeasureSpec.makeMeasureSpec(vh, MeasureSpec.EXACTLY));
            if (subView != null) {
                subView.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t;
            int vw = sv.getMeasuredWidth(), vh = sv.getMeasuredHeight();
            int x = (w - vw) / 2, y = (h - vh) / 2;
            sv.layout(x, y, x + vw, y + vh);
            if (subView != null) subView.layout(0, 0, w, h);
        }
    }

    private static Class<?> cls(String name) throws ClassNotFoundException {
        Class<?> hit = CLASS_CACHE.get(name);
        if (hit != null) return hit;
        Class<?> loaded = Class.forName(name);
        CLASS_CACHE.put(name, loaded);
        return loaded;
    }

    private static Class<?> optCls(String name) {
        try { return cls(name); } catch (Throwable t) { return null; }
    }

    private static Object field(Class<?> clz, String name, Object target) throws Exception {
        Field f = clz.getField(name);
        return f.get(target);
    }

    private static int fieldInt(Class<?> clz, String name, int def) {
        try { return clz.getField(name).getInt(null); } catch (Throwable t) { return def; }
    }

    static void load(Context c) {
        if (c == null) return;
        appCtx = c.getApplicationContext();
        try {
            SharedPreferences sp = appCtx.getSharedPreferences("stv_video", Context.MODE_PRIVATE);
            ratio = 2;      // A12: every app start goes back to Stretch (the saved choice is deliberately ignored)
            quality = clamp(sp.getInt("quality", 0), 0, QUAL.length - 1);
            speedIdx = clamp(sp.getInt("speed", 1), 0, SPEEDS.length - 1);
            decoderMode = clamp(sp.getInt("decoder_mode", 0), 0, 2);
            bufferMode = clamp(sp.getInt("buffer_mode", 2), 0, BUFFER_NAMES.length - 1);
            uaPresetIdx = clamp(sp.getInt("ua_preset", 0), 0, UA_NAMES.length - 1);
            audioDelayIdx = clamp(sp.getInt("audio_delay", 0), 0, DELAY_NAMES.length - 1);
            customUa = sp.getString("custom_ua", "");
            if (customUa == null) customUa = "";
        } catch (Throwable ignore) {}
        probeFfmpeg();
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static void savePref(String key, int val) {
        if (appCtx == null) return;
        try {
            appCtx.getSharedPreferences("stv_video", Context.MODE_PRIVATE).edit().putInt(key, val).apply();
        } catch (Throwable ignore) {}
    }

    private static void savePrefStr(String key, String val) {
        if (appCtx == null) return;
        try {
            appCtx.getSharedPreferences("stv_video", Context.MODE_PRIVATE).edit().putString(key, val).apply();
        } catch (Throwable ignore) {}
    }

    private static boolean probeFfmpeg() {
        if (ffmpegChecked) return ffmpegAvailable;
        ffmpegChecked = true;
        try {
            Class<?> fl = optCls("androidx.media3.decoder.ffmpeg.FfmpegLibrary");
            if (fl != null) {
                Object res = fl.getMethod("isAvailable").invoke(null);
                ffmpegAvailable = (res instanceof Boolean) && ((Boolean) res).booleanValue();
            }
        } catch (Throwable t) {
            ffmpegAvailable = false;
        }
        return ffmpegAvailable;
    }

    static String effectiveDefaultUa() {
        if (appCtx != null) {
            try {
                SharedPreferences sp = appCtx.getSharedPreferences("stv_video", Context.MODE_PRIVATE);
                uaPresetIdx = clamp(sp.getInt("ua_preset", uaPresetIdx), 0, UA_NAMES.length - 1);
                String cu = sp.getString("custom_ua", customUa);
                if (cu != null) customUa = cu;
            } catch (Throwable ignore) {}
        }
        if (uaPresetIdx == UA_NAMES.length - 1) {
            String cu = customUa != null ? customUa.trim() : "";
            return cu.length() > 0 ? cu : UA_VALS[0];
        }
        String v = UA_VALS[clamp(uaPresetIdx, 0, UA_VALS.length - 1)];
        return (v != null && v.length() > 0) ? v : "iMPlayer";
    }

    static Host host(Context c) {
        if (c != null && appCtx == null) load(c);
        if (host == null && c != null) {
            host = new Host(c.getApplicationContext());
        }
        if (host != null && player != null) {
            attachSurface(host.sv);
        }
        return host;
    }

    static void detachHost() {
        if (host != null && host.getParent() instanceof ViewGroup) {
            try { ((ViewGroup) host.getParent()).removeView(host); } catch (Throwable ignore) {}
        }
    }

    static void setSurfacesVisible(boolean vis) {
        if (host != null) {
            try {
                host.sv.setVisibility(vis ? View.VISIBLE : View.INVISIBLE);
                if (host.subView != null) host.subView.setVisibility(vis ? View.VISIBLE : View.INVISIBLE);
            } catch (Throwable ignore) {}
        }
    }

    static boolean active() {
        return !stopped && player != null;
    }

    static boolean isOwn(Object p) {
        return p != null && p == player;
    }

    private static final ConcurrentHashMap<String, String> NEST = new ConcurrentHashMap<String, String>();

    private static String httpText(String u) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
        c.setConnectTimeout(1800);
        c.setReadTimeout(2000);
        c.setRequestProperty("User-Agent", effectiveDefaultUa());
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
            String line = ls[i].trim();
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue;
            long b = 0;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[^-]BANDWIDTH=(\\d+)").matcher(line);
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
            android.util.Log.d("ClaudeImPlayer", "flatten failed " + t);
        }
        return cur;
    }

    static void play(final Context ctx, String url, final String hdr, final CB cb) {
        if (ctx != null && appCtx == null) load(ctx);
        final String origUrl = url;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() {
                @Override public void run() { play(ctx, origUrl, hdr, cb); }
            });
            return;
        }
        if (ctx == null || url == null || url.trim().isEmpty()) {
            if (cb != null) cb.error("EMPTY_URL");
            return;
        }

        // Some GitHub playlists (adaptive-streams) are a master listing another master: unwrap to the inner master first
        String trimmedUrl = url.trim();
        if (trimmedUrl.contains("raw.githubusercontent.com") && trimmedUrl.contains(".m3u8")) {
            final String known = NEST.get(trimmedUrl);
            if (known == null) {
                final int flatSeq = ++playSeq;
                cancelWatchdogs();
                stopped = false;
                activeCb = cb;
                final String targetOrig = trimmedUrl;
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String resolved = flattenMaster(targetOrig);
                        final String useUrl = (resolved != null && !resolved.isEmpty()) ? resolved : targetOrig;
                        NEST.put(targetOrig, useUrl);
                        H.post(new Runnable() {
                            @Override public void run() {
                                if (!stopped && flatSeq == playSeq && activeCb == cb) {
                                    playResolved(ctx, useUrl, hdr, cb);
                                }
                            }
                        });
                    }
                }, "ImFlat").start();
                return;
            }
            trimmedUrl = known;
        }
        playResolved(ctx, trimmedUrl, hdr, cb);
    }

    private static void playResolved(final Context ctx, final String trimmedUrl, final String hdr, final CB cb) {

        final int seq = ++playSeq;
        cancelWatchdogs();
        stopped = false;
        everReady = false;
        swFallbackTried = false;
        bufEscalated = false;
        mimeFallbackRetried = false;
        forcedMimeUsed = false;
        uaFallbackIdx = 0;
        stallRecoveries = 0;
        behindWindowRecoveries = 0;
        userAudioTrackIdx = -1;
        curWidth = 0;
        curHeight = 0;
        curFps = 0f;
        fpsFrameCount = 0;
        fpsCountStartNs = 0L;
        if (trimmedUrl != null && !trimmedUrl.equals(lastUrl)) ratio = 2;   // A12: every new channel/zap starts in Stretch; cycle still works on the current channel
        lastUrl = trimmedUrl;
        lastHdr = hdr == null ? "" : hdr;
        activeCb = cb;
        if (host != null) host.updateCues(Collections.emptyList());

        try {
            android.util.Log.d("ClaudeImPlayer", "play url=" + lastUrl + " dec=" + decoderMode + " buf=" + bufferMode + " ffmpeg=" + ffmpegAvailable);
            ensurePlayer(ctx.getApplicationContext(), decoderMode, bufferMode);
            if (host == null) host = new Host(appCtx);
            host.setVisibility(View.VISIBLE);
            setSurfacesVisible(true);
            attachSurface(host.sv);
            prepareAndStart(seq, lastUrl, lastHdr, true);
        } catch (Throwable t) {
            android.util.Log.e("ClaudeImPlayer", "play init err", t);
            if (seq == playSeq && cb != null) cb.error("INIT_" + t.getClass().getSimpleName());
        }
    }

    private static String decodeHeaderPct(String s) {
        if (s == null || s.indexOf('%') < 0) return s == null ? "" : s;
        try {
            return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (Throwable t) {
            return s;
        }
    }

    private static String[] splitHeaderEntries(String raw) {
        String norm = raw.replace("\\n", "\n");
        // Recover multi-headers flattened to single space by legacy TSV cache
        norm = norm.replaceAll("\\s+(?=(?:User-Agent|Referer|Referrer|Origin|Cookie|Authorization)\\s*[=:])", "\n");
        return norm.split("[\\r\\n]+");
    }

    private static void prepareAndStart(final int seq, String url, String hdr, boolean allowMimeHint) throws Exception {
        if (player == null || seq != playSeq) return;

        // Extract inline pipe headers (url|User-Agent=...&Referer=...) before URI build
        String pipeTail = null;
        if (url != null) {
            int pipe = url.indexOf('|');
            if (pipe > 0) {
                pipeTail = url.substring(pipe + 1);
                url = url.substring(0, pipe).trim();
            }
        }

        // Parse per-stream HTTP headers (User-Agent, Referer, Origin, Cookie, ~-delimited)
        String ua = effectiveDefaultUa();
        if (ua == null || ua.isEmpty()) ua = "iMPlayer";
        Map<String, String> reqHeaders = new HashMap<String, String>();
        if (hdr != null && hdr.length() > 0) {
            int tilde = hdr.indexOf('~');
            boolean looksTil = tilde >= 0 && hdr.indexOf('\n') < 0
                    && !hdr.matches("(?i)^\\s*(?:User-Agent|Referer|Referrer|Origin|Cookie|Authorization)\\s*[=:].*");
            if (looksTil) {
                String[] parts = hdr.split("~", -1);
                if (parts.length > 0 && parts[0].trim().length() > 0) ua = parts[0].trim();
                if (parts.length > 1 && parts[1].trim().length() > 0) reqHeaders.put("Referer", parts[1].trim());
            } else {
                for (String line : splitHeaderEntries(hdr)) {
                    int sep = line.indexOf('=');
                    if (sep <= 0) sep = line.indexOf(':');
                    if (sep <= 0) continue;
                    String k = line.substring(0, sep).trim();
                    String v = line.substring(sep + 1).trim();
                    if (k.isEmpty() || v.isEmpty()) continue;
                    if ("user-agent".equalsIgnoreCase(k)) ua = v;
                    else reqHeaders.put(k, v);
                }
            }
        }
        if (pipeTail != null && pipeTail.length() > 0) {
            for (String kv : pipeTail.split("[&;]")) {
                int eq = kv.indexOf('=');
                if (eq <= 0) continue;
                String k = kv.substring(0, eq).trim();
                String v = decodeHeaderPct(kv.substring(eq + 1).trim());
                if (k.isEmpty() || v.isEmpty()) continue;
                if ("user-agent".equalsIgnoreCase(k)) ua = v;
                else if ("referrer".equalsIgnoreCase(k)) reqHeaders.put("Referer", v);
                else reqHeaders.put(k, v);
            }
        }
        if (uaFallbackIdx > 0) {
            String altUa = FALLBACK_UAS[(uaFallbackIdx - 1) % FALLBACK_UAS.length];
            if (altUa.equals(ua) && uaFallbackIdx < FALLBACK_UAS.length) {
                uaFallbackIdx++;
                altUa = FALLBACK_UAS[(uaFallbackIdx - 1) % FALLBACK_UAS.length];
            }
            ua = altUa;
        }
        reqHeaders.put("User-Agent", ua);
        if (!reqHeaders.containsKey("Accept")) reqHeaders.put("Accept", "*/*");

        // Fast PAT/PMT probe & live target offset (iMPlayer parity)
        boolean isLive = isLikelyLiveUrl(url);
        String lowUrl = url != null ? url.toLowerCase(Locale.US) : "";
        boolean isAdaptiveLive = isLive && (lowUrl.contains(".m3u8") || lowUrl.contains(".mpd")
                || lowUrl.contains("output=hls") || lowUrl.contains("output=m3u8"));
        // Single-connection raw /live/*.ts servers drop stalled keep-alive sockets on rapid zap
        reqHeaders.put("Connection", (!isAdaptiveLive && isLive) ? "close" : "keep-alive");

        if (httpFactory != null) {
            httpFactory.getClass().getMethod("setUserAgent", String.class).invoke(httpFactory, ua);
            httpFactory.getClass().getMethod("setDefaultRequestProperties", Map.class).invoke(httpFactory, reqHeaders);
        }
        if (mediaSourceFactory != null) {
            long liveOffset = (bufferMode == 0) ? 2500L : 5000L;
            try {
                mediaSourceFactory.getClass().getMethod("setLiveTargetOffsetMs", long.class)
                        .invoke(mediaSourceFactory, liveOffset);
            } catch (Throwable ignore) {}
        }

        Object item = buildMediaItem(url, isAdaptiveLive, allowMimeHint);
        if (item == null) throw new IllegalStateException("MediaItem null");

        Object source = mediaSourceFactory.getClass()
                .getMethod("createMediaSource", cls("androidx.media3.common.MediaItem"))
                .invoke(mediaSourceFactory, item);

        // Apply quality cap & stereo PCM constraints before preparing
        applyTrackParams(QH[clamp(quality, 0, QH.length - 1)]);

        // Never allow silent/zero volume across channel zaps
        invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
        applySpeed(SPEEDS[clamp(speedIdx, 0, SPEEDS.length - 1)]);

        // Directly replace MediaSource on reused ExoPlayer without redundant blocking stop() teardown
        player.getClass().getMethod("setMediaSource", cls("androidx.media3.exoplayer.source.MediaSource"))
                .invoke(player, source);
        invokeVoid(player, "prepare", new Class<?>[0], new Object[0]);
        invokeVoid(player, "setPlayWhenReady", new Class<?>[]{boolean.class}, new Object[]{Boolean.TRUE});

        scheduleStartupTimeout(seq, 15000L);
    }

    private static boolean isLikelyLiveUrl(String url) {
        if (url == null) return true;
        String u = url.toLowerCase(Locale.US);
        int q = u.indexOf('?');
        String path = q > 0 ? u.substring(0, q) : u;
        if (u.contains("/movie/") || u.contains("/series/") || path.endsWith(".mp4")
                || path.endsWith(".mkv") || path.endsWith(".avi") || path.endsWith(".mov") || path.endsWith(".m4v")) {
            return false;
        }
        return true;
    }

    private static Object buildMediaItem(String url, boolean isLive, boolean allowMimeHint) {
        forcedMimeUsed = false;
        try {
            Class<?> mic = cls("androidx.media3.common.MediaItem$Builder");
            Object bld = mic.getConstructor().newInstance();
            mic.getMethod("setUri", Uri.class).invoke(bld, Uri.parse(url));

            if (allowMimeHint) {
                String low = url.toLowerCase(Locale.US);
                int q = low.indexOf('?');
                String path = q > 0 ? low.substring(0, q) : low;
                if (path.endsWith(".m3u8") || path.endsWith(".m3u")
                        || low.contains("output=hls") || low.contains("output=m3u8") || low.contains("type=m3u8")) {
                    mic.getMethod("setMimeType", String.class).invoke(bld, "application/x-mpegURL");
                    forcedMimeUsed = true;
                } else if (path.endsWith(".mpd")) {
                    mic.getMethod("setMimeType", String.class).invoke(bld, "application/dash+xml");
                    forcedMimeUsed = true;
                } else if (path.endsWith(".ism") || path.endsWith(".isml")) {
                    mic.getMethod("setMimeType", String.class).invoke(bld, "application/vnd.ms-sstr+xml");
                    forcedMimeUsed = true;
                }
                // Never force video/mp2t on .ts links: DefaultExtractorsFactory auto-sniffs TS / HLS / FLV / MP4 cleanly
            }

            if (isLive) {
                try {
                    Class<?> lcb = cls("androidx.media3.common.MediaItem$LiveConfiguration$Builder");
                    Object lc = lcb.getConstructor().newInstance();
                    long target = (bufferMode == 0) ? 2500L : 5000L;
                    long minOff = (bufferMode == 0) ? 1200L : 2500L;
                    lcb.getMethod("setTargetOffsetMs", long.class).invoke(lc, target);
                    lcb.getMethod("setMinOffsetMs", long.class).invoke(lc, minOff);
                    lcb.getMethod("setMaxOffsetMs", long.class).invoke(lc, 20000L);
                    lcb.getMethod("setMinPlaybackSpeed", float.class).invoke(lc, 1.0f);
                    lcb.getMethod("setMaxPlaybackSpeed", float.class).invoke(lc, 1.0f);
                    Object builtLc = lcb.getMethod("build").invoke(lc);
                    mic.getMethod("setLiveConfiguration", cls("androidx.media3.common.MediaItem$LiveConfiguration"))
                            .invoke(bld, builtLc);
                } catch (Throwable ignore) {}
            }
            return mic.getMethod("build").invoke(bld);
        } catch (Throwable t) {
            try {
                return cls("androidx.media3.common.MediaItem").getMethod("fromUri", Uri.class).invoke(null, Uri.parse(url));
            } catch (Throwable ignore) {
                return null;
            }
        }
    }

    private static void ensurePlayer(Context ctx, int decMode, int bufMode) throws Exception {
        if (player != null && builtDecoderMode == decMode && builtBufferMode == bufMode) {
            return;
        }
        releasePlayerOnly();
        probeFfmpeg();

        // 1. RenderersFactory: HW Video + Native FFmpeg Audio (or full SW in decMode == 2)
        Class<?> drfCls = cls("androidx.media3.exoplayer.DefaultRenderersFactory");
        Object rf = drfCls.getConstructor(Context.class).newInstance(ctx);
        int extMode = (decMode == 1) ? 0 : (decMode == 2 ? 2 : 1); // 0=OFF, 1=ON, 2=PREFER
        drfCls.getMethod("setExtensionRendererMode", int.class).invoke(rf, extMode);
        drfCls.getMethod("setEnableDecoderFallback", boolean.class).invoke(rf, true);
        try {
            drfCls.getMethod("setAllowedVideoJoiningTimeMs", long.class).invoke(rf, 5000L);
        } catch (Throwable ignore) {}
        if (decMode == 0 && ffmpegAvailable) {
            Object selectorProxy = buildSmartAudioCodecSelector();
            if (selectorProxy != null) {
                drfCls.getMethod("setMediaCodecSelector", cls("androidx.media3.exoplayer.mediacodec.MediaCodecSelector"))
                        .invoke(rf, selectorProxy);
            }
        }

        // 2. DefaultHttpDataSource.Factory (12s connect / 20s read, cross-protocol redirects)
        Class<?> dhfCls = cls("androidx.media3.datasource.DefaultHttpDataSource$Factory");
        httpFactory = dhfCls.getConstructor().newInstance();
        dhfCls.getMethod("setConnectTimeoutMs", int.class).invoke(httpFactory, 12000);
        dhfCls.getMethod("setReadTimeoutMs", int.class).invoke(httpFactory, 20000);
        dhfCls.getMethod("setAllowCrossProtocolRedirects", boolean.class).invoke(httpFactory, true);
        try { dhfCls.getMethod("setKeepPostFor302Redirects", boolean.class).invoke(httpFactory, true); } catch (Throwable ignore) {}
        dhfCls.getMethod("setUserAgent", String.class).invoke(httpFactory, effectiveDefaultUa());

        // 3. DefaultExtractorsFactory (CBR seek + full Media3 TS search depth + tolerant TS flags)
        Class<?> defCls = cls("androidx.media3.extractor.DefaultExtractorsFactory");
        extractorsFactory = defCls.getConstructor().newInstance();
        defCls.getMethod("setConstantBitrateSeekingEnabled", boolean.class).invoke(extractorsFactory, true);
        try {
            defCls.getMethod("setTsExtractorTimestampSearchBytes", int.class).invoke(extractorsFactory, 6000 * 188);
            defCls.getMethod("setTsExtractorFlags", int.class).invoke(extractorsFactory, 1 | 8 | 16 | 64);
        } catch (Throwable ignore) {}

        // 4. DefaultMediaSourceFactory with fast retry policy
        Class<?> dmsfCls = cls("androidx.media3.exoplayer.source.DefaultMediaSourceFactory");
        mediaSourceFactory = dmsfCls.getConstructor(
                cls("androidx.media3.datasource.DataSource$Factory"),
                cls("androidx.media3.extractor.ExtractorsFactory"))
                .newInstance(httpFactory, extractorsFactory);
        try {
            Class<?> lehpCls = cls("androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy");
            Object policy = lehpCls.getConstructor(int.class).newInstance(3);
            dmsfCls.getMethod("setLoadErrorHandlingPolicy", cls("androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy"))
                    .invoke(mediaSourceFactory, policy);
        } catch (Throwable ignore) {}

        // 5. DefaultLoadControl (iMPlayer low-latency first frame + healthy rebuffer cushion)
        Class<?> dlcBldCls = cls("androidx.media3.exoplayer.DefaultLoadControl$Builder");
        Object lcBld = dlcBldCls.getConstructor().newInstance();
        int[] bufParams = bufferDurationsFor(bufMode); // {minMs, maxMs, playMs, rebufMs}
        dlcBldCls.getMethod("setBufferDurationsMs", int.class, int.class, int.class, int.class)
                .invoke(lcBld, bufParams[0], bufParams[1], bufParams[2], bufParams[3]);
        dlcBldCls.getMethod("setPrioritizeTimeOverSizeThresholds", boolean.class).invoke(lcBld, true);
        try {
            dlcBldCls.getMethod("setBackBuffer", int.class, boolean.class).invoke(lcBld, 5000, false);
        } catch (Throwable ignore) {}
        Object loadControl = dlcBldCls.getMethod("build").invoke(lcBld);

        // 6. DefaultTrackSelector (downmix 5.1/7.1 to stereo PCM so speakers never drop voice/volume)
        Class<?> dtsCls = cls("androidx.media3.exoplayer.trackselection.DefaultTrackSelector");
        trackSelector = dtsCls.getConstructor(Context.class).newInstance(ctx);

        // 7. AudioAttributes (USAGE_MEDIA + CONTENT_TYPE_MOVIE) + handleAudioFocus=true
        Class<?> aaBldCls = cls("androidx.media3.common.AudioAttributes$Builder");
        Object aaBld = aaBldCls.getConstructor().newInstance();
        Class<?> cCls = cls("androidx.media3.common.C");
        int usageMedia = fieldInt(cCls, "USAGE_MEDIA", 1);
        int ctMovie = fieldInt(cCls, "CONTENT_TYPE_MOVIE", 3);
        aaBldCls.getMethod("setUsage", int.class).invoke(aaBld, usageMedia);
        aaBldCls.getMethod("setContentType", int.class).invoke(aaBld, ctMovie);
        Object audioAttrs = aaBldCls.getMethod("build").invoke(aaBld);

        // 8. ExoPlayer.Builder
        Class<?> epBldCls = cls("androidx.media3.exoplayer.ExoPlayer$Builder");
        Object epBld = epBldCls.getConstructor(Context.class, cls("androidx.media3.exoplayer.RenderersFactory"))
                .newInstance(ctx, rf);
        epBldCls.getMethod("setMediaSourceFactory", cls("androidx.media3.exoplayer.source.MediaSource$Factory"))
                .invoke(epBld, mediaSourceFactory);
        epBldCls.getMethod("setTrackSelector", cls("androidx.media3.exoplayer.trackselection.TrackSelector"))
                .invoke(epBld, trackSelector);
        epBldCls.getMethod("setLoadControl", cls("androidx.media3.exoplayer.LoadControl"))
                .invoke(epBld, loadControl);
        epBldCls.getMethod("setLooper", Looper.class).invoke(epBld, Looper.getMainLooper());
        epBldCls.getMethod("setAudioAttributes", cls("androidx.media3.common.AudioAttributes"), boolean.class)
                .invoke(epBld, audioAttrs, Boolean.TRUE);
        epBldCls.getMethod("setHandleAudioBecomingNoisy", boolean.class).invoke(epBld, Boolean.TRUE);
        epBldCls.getMethod("setWakeMode", int.class).invoke(epBld, fieldInt(cCls, "WAKE_MODE_NETWORK", 2));
        try {
            epBldCls.getMethod("setUseLazyPreparation", boolean.class).invoke(epBld, Boolean.FALSE);
        } catch (Throwable ignore) {}

        player = epBldCls.getMethod("build").invoke(epBld);
        builtDecoderMode = decMode;
        builtBufferMode = bufMode;

        // Grab BandwidthMeter if exposed via ExoPlayer$Builder or track bitrate telemetry cleanly
        try {
            Class<?> dbmCls = optCls("androidx.media3.exoplayer.upstream.DefaultBandwidthMeter");
            if (dbmCls != null) {
                bandwidthMeter = dbmCls.getMethod("getSingletonInstance", Context.class).invoke(null, ctx);
            }
        } catch (Throwable ignore) {
            bandwidthMeter = null;
        }

        // Register Player.Listener & VideoFrameMetadataListener (for live FPS telemetry)
        attachPlayerListeners();
        invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
        applyTrackParams(QH[clamp(quality, 0, QH.length - 1)]);
    }

    /**
     * Custom MediaCodecSelector that bypasses Android MediaCodec passthrough/buggy decoders
     * for broadcast audio codecs (AC3, EAC3, DTS, MP2, Opus, FLAC, TrueHD) so FfmpegAudioRenderer
     * decodes them deterministically to PCM stereo.
     */
    private static Object buildSmartAudioCodecSelector() {
        try {
            final Class<?> mcsCls = cls("androidx.media3.exoplayer.mediacodec.MediaCodecSelector");
            final Object defaultSel = field(mcsCls, "DEFAULT", null);
            final Method getInfos = mcsCls.getMethod("getDecoderInfos", String.class, boolean.class, boolean.class);
            return Proxy.newProxyInstance(mcsCls.getClassLoader(), new Class<?>[]{mcsCls}, new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                    String m = method.getName();
                    if ("getDecoderInfos".equals(m) && args != null && args.length >= 1 && args[0] instanceof String) {
                        String mime = ((String) args[0]).toLowerCase(Locale.US);
                        if (FFMPEG_AUDIO_MIMES.contains(mime)) {
                            return Collections.emptyList();
                        }
                    }
                    if ("toString".equals(m)) return "ImPlayerSmartCodecSelector";
                    if ("hashCode".equals(m)) return System.identityHashCode(proxy);
                    if ("equals".equals(m)) return args != null && args.length == 1 && args[0] == proxy;
                    return getInfos.invoke(defaultSel, args);
                }
            });
        } catch (Throwable t) {
            return null;
        }
    }

    private static int[] bufferDurationsFor(int mode) {
        switch (mode) {
            case 0:  return new int[]{6000,  20000,  600, 1500}; // Low Latency
            case 1:  return new int[]{10000, 30000,  900, 2200}; // Small
            case 3:  return new int[]{20000, 60000, 1500, 3200}; // Big
            case 4:  return new int[]{30000, 90000, 2000, 4000}; // Extra Big
            case 2:
            default: return new int[]{12000, 35000, 1200, 3000}; // Default: fast zap + solid anti-stutter cushion
        }
    }

    private static void attachPlayerListeners() {
        if (player == null) return;
        try {
            Class<?> plCls = cls("androidx.media3.common.Player$Listener");
            listenerProxy = Proxy.newProxyInstance(plCls.getClassLoader(), new Class<?>[]{plCls}, new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    String name = method.getName();
                    if ("equals".equals(name)) return args != null && args.length == 1 && args[0] == proxy;
                    if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                    if ("toString".equals(name)) return "ImPlayerListener";
                    if (stopped || player == null) return defaultReturn(method.getReturnType());

                    try {
                        if ("onPlaybackStateChanged".equals(name) && args != null && args.length >= 1) {
                            int state = ((Integer) args[0]).intValue();
                            onStateChanged(state);
                        } else if ("onRenderedFirstFrame".equals(name)) {
                            android.util.Log.d("ClaudeImPlayer", "onRenderedFirstFrame " + curWidth + "x" + curHeight);
                            onStateChanged(3);
                        } else if ("onVideoSizeChanged".equals(name) && args != null && args.length >= 1 && args[0] != null) {
                            onVideoSize(args[0]);
                        } else if ("onTracksChanged".equals(name)) {
                            onTracksChanged();
                        } else if ("onPlayerError".equals(name) && args != null && args.length >= 1 && args[0] != null) {
                            onPlayerError(args[0]);
                        } else if ("onCues".equals(name) && args != null && args.length >= 1 && args[0] != null) {
                            onCuesChanged(args[0]);
                        }
                    } catch (Throwable ignore) {}
                    return defaultReturn(method.getReturnType());
                }
            });
            player.getClass().getMethod("addListener", plCls).invoke(player, listenerProxy);
        } catch (Throwable ignore) {}

        try {
            Class<?> vfmCls = cls("androidx.media3.exoplayer.video.VideoFrameMetadataListener");
            frameListenerProxy = Proxy.newProxyInstance(vfmCls.getClassLoader(), new Class<?>[]{vfmCls}, new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("onVideoFrameAboutToBeRendered".equals(method.getName())) {
                        long now = System.nanoTime();
                        if (fpsCountStartNs == 0L) {
                            fpsCountStartNs = now;
                            fpsFrameCount = 1;
                        } else {
                            fpsFrameCount++;
                            long elapsed = now - fpsCountStartNs;
                            if (elapsed >= 1_000_000_000L) {
                                curFps = (fpsFrameCount * 1_000_000_000f) / elapsed;
                                fpsFrameCount = 0;
                                fpsCountStartNs = now;
                            }
                        }
                    }
                    return defaultReturn(method.getReturnType());
                }
            });
            player.getClass().getMethod("setVideoFrameMetadataListener", vfmCls).invoke(player, frameListenerProxy);
        } catch (Throwable ignore) {}
    }

    private static Object defaultReturn(Class<?> rt) {
        if (rt == null || rt == void.class) return null;
        if (rt == boolean.class) return Boolean.FALSE;
        if (rt == int.class) return Integer.valueOf(0);
        if (rt == long.class) return Long.valueOf(0L);
        if (rt == float.class) return Float.valueOf(0f);
        if (rt == double.class) return Double.valueOf(0.0);
        return null;
    }

    private static void onStateChanged(int state) {
        if (stopped || player == null) return;
        // Player.STATE_IDLE=1, STATE_BUFFERING=2, STATE_READY=3, STATE_ENDED=4
        if (state == 3) {
            cancelWatchdogs();
            stallRecoveries = 0;
            // Enforce full audible output and live surface visibility on every READY transition
            if (host != null) {
                if (host.getVisibility() != View.VISIBLE) host.setVisibility(View.VISIBLE);
                if (host.sv.getVisibility() != View.VISIBLE) host.sv.setVisibility(View.VISIBLE);
            }
            invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
            ensureAudioTrackSelected();
            if (!everReady) {
                everReady = true;
                final CB cb = activeCb;
                if (cb != null) cb.ready();
            }
        } else if (state == 2) {
            if (everReady) {
                scheduleStallRecovery(playSeq, 9000L);
            }
        } else if (state == 4) {
            cancelWatchdogs();
            if (isLikelyLiveUrl(lastUrl) && !stopped && stallRecoveries < 2) {
                stallRecoveries++;
                recoverLiveEdge();
            }
        }
    }

    private static void onVideoSize(Object vs) {
        try {
            Class<?> vsCls = vs.getClass();
            int w = vsCls.getField("width").getInt(vs);
            int h = vsCls.getField("height").getInt(vs);
            float pwhr = 1.0f;
            try { pwhr = vsCls.getField("pixelWidthHeightRatio").getFloat(vs); } catch (Throwable ignore) {}
            if (w > 0 && h > 0) {
                curWidth = w;
                curHeight = h;
                if (host != null) {
                    host.setAspect((w * (pwhr > 0f ? pwhr : 1f)) / (float) h);
                }
            }
        } catch (Throwable ignore) {}
    }

    private static void onTracksChanged() {
        if (stopped || player == null) return;
        invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
        ensureAudioTrackSelected();
    }

    private static void onCuesChanged(Object cuesOrGroup) {
        if (host == null) return;
        try {
            if (cuesOrGroup instanceof List) {
                host.updateCues((List<?>) cuesOrGroup);
            } else {
                Object list = cuesOrGroup.getClass().getField("cues").get(cuesOrGroup);
                if (list instanceof List) host.updateCues((List<?>) list);
            }
        } catch (Throwable ignore) {}
    }

    private static void onPlayerError(Object err) {
        if (stopped || player == null) return;
        cancelWatchdogs();
        int code = 0;
        try { code = err.getClass().getField("errorCode").getInt(err); } catch (Throwable ignore) {}

        // 1002 = ERROR_CODE_BEHIND_LIVE_WINDOW: jump seamlessly back to live edge
        if (code == 1002 && behindWindowRecoveries < 3) {
            behindWindowRecoveries++;
            recoverLiveEdge();
            return;
        }

        // Parser/container mismatch on hinted MIME (e.g. .ts redirecting to HLS .m3u8): retry once with mimeType = null
        if (forcedMimeUsed && !mimeFallbackRetried && code >= 2000 && code < 4000 && lastUrl.length() > 0) {
            mimeFallbackRetried = true;
            try {
                final int seq = playSeq;
                if (mediaSourceFactory != null) {
                    try {
                        mediaSourceFactory.getClass().getMethod("setLiveTargetOffsetMs", long.class)
                                .invoke(mediaSourceFactory, 1800L);
                    } catch (Throwable ignore) {}
                }
                prepareAndStart(seq, lastUrl, lastHdr, false);
                return;
            } catch (Throwable ignore) {}
        }

        // HTTP block / auth / edge-CDN restriction (2000-2999 or 3002 HTML block page): rotate User-Agent
        if (((code >= 2000 && code < 3000) || code == 3002) && uaFallbackIdx < FALLBACK_UAS.length && lastUrl.length() > 0) {
            uaFallbackIdx++;
            try {
                final int seq = playSeq;
                prepareAndStart(seq, lastUrl, lastHdr, false);
                return;
            } catch (Throwable ignore) {}
        }

        // Decoder failure or runtime codec fallback (1001-1004, 4000-4999): switch cleanly to software FFmpeg renderer once
        if (!swFallbackTried && ((code >= 4000 && code < 5000) || code == 1001 || code == 1004) && decoderMode != 2 && lastUrl.length() > 0) {
            swFallbackTried = true;
            try {
                final int seq = playSeq;
                ensurePlayer(appCtx, 2, bufferMode);
                if (host != null) attachSurface(host.sv);
                prepareAndStart(seq, lastUrl, lastHdr, false);
                return;
            } catch (Throwable ignore) {}
        }

        String name = "ERR_" + code;
        try {
            Object n = err.getClass().getMethod("getErrorCodeName").invoke(err);
            if (n != null) name = String.valueOf(n);
        } catch (Throwable ignore) {}

        final CB cb = activeCb;
        if (cb != null) cb.error(name);
    }

    private static void recoverLiveEdge() {
        if (stopped || player == null) return;
        try {
            invokeVoid(player, "seekToDefaultPosition", new Class<?>[0], new Object[0]);
            invokeVoid(player, "prepare", new Class<?>[0], new Object[0]);
            invokeVoid(player, "play", new Class<?>[0], new Object[0]);
            invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
        } catch (Throwable ignore) {}
    }

    private static void scheduleStartupTimeout(final int seq, long ms) {
        cancelStartupTimeout();
        startupTimeoutTask = new Runnable() {
            @Override public void run() {
                if (stopped || seq != playSeq || everReady) return;
                final CB cb = activeCb;
                if (cb != null) cb.error("STARTUP_TIMEOUT");
            }
        };
        H.postDelayed(startupTimeoutTask, ms);
    }

    private static void scheduleStallRecovery(final int seq, long ms) {
        cancelStallTimeout();
        stallTimeoutTask = new Runnable() {
            @Override public void run() {
                if (stopped || seq != playSeq || player == null) return;
                if (getPlaybackState() == 2) {
                    if (stallRecoveries < 2) {
                        stallRecoveries++;
                        recoverLiveEdge();
                        scheduleStallRecovery(seq, 10000L);
                    } else if (!bufEscalated && bufferMode < 4 && lastUrl.length() > 0) {
                        // Some flaky IPTV CDNs need a bigger cushion than the instant-zap default.
                        // Escalate one step instead of showing a dead "BUFFER_STALL" screen.
                        bufEscalated = true;
                        try {
                            bufferMode = Math.min(4, bufferMode + 2);
                            ensurePlayer(appCtx, decoderMode, bufferMode);
                            if (host != null) attachSurface(host.sv);
                            prepareAndStart(seq, lastUrl, lastHdr, false);
                            scheduleStallRecovery(seq, 12000L);
                            return;
                        } catch (Throwable ignore) {}
                        final CB cb = activeCb;
                        if (cb != null) cb.error("BUFFER_STALL");
                    } else {
                        final CB cb = activeCb;
                        if (cb != null) cb.error("BUFFER_STALL");
                    }
                }
            }
        };
        H.postDelayed(stallTimeoutTask, ms);
    }

    private static void cancelStartupTimeout() {
        if (startupTimeoutTask != null) {
            H.removeCallbacks(startupTimeoutTask);
            startupTimeoutTask = null;
        }
    }

    private static void cancelStallTimeout() {
        if (stallTimeoutTask != null) {
            H.removeCallbacks(stallTimeoutTask);
            stallTimeoutTask = null;
        }
    }

    private static void cancelWatchdogs() {
        cancelStartupTimeout();
        cancelStallTimeout();
    }

    private static int getPlaybackState() {
        if (player == null) return 1;
        try {
            Object st = player.getClass().getMethod("getPlaybackState").invoke(player);
            return (st instanceof Integer) ? ((Integer) st).intValue() : 1;
        } catch (Throwable t) {
            return 1;
        }
    }

    private static void attachSurface(SurfaceView sv) {
        if (player == null || sv == null) return;
        try {
            player.getClass().getMethod("setVideoSurfaceView", SurfaceView.class).invoke(player, sv);
            sv.getHolder().setSizeFromLayout();
        } catch (Throwable ignore) {}
    }

    private static void releasePlayerOnly() {
        cancelWatchdogs();
        if (player != null) {
            try {
                if (listenerProxy != null) {
                    player.getClass().getMethod("removeListener", cls("androidx.media3.common.Player$Listener"))
                            .invoke(player, listenerProxy);
                }
            } catch (Throwable ignore) {}
            try {
                if (frameListenerProxy != null) {
                    invokeVoid(player, "clearVideoFrameMetadataListener",
                            new Class<?>[]{cls("androidx.media3.exoplayer.video.VideoFrameMetadataListener")},
                            new Object[]{frameListenerProxy});
                }
            } catch (Throwable ignore) {}
            try {
                if (host != null) {
                    invokeVoid(player, "clearVideoSurfaceView", new Class<?>[]{SurfaceView.class}, new Object[]{host.sv});
                }
            } catch (Throwable ignore) {}
            try { invokeVoid(player, "stop", new Class<?>[0], new Object[0]); } catch (Throwable ignore) {}
            try { invokeVoid(player, "release", new Class<?>[0], new Object[0]); } catch (Throwable ignore) {}
        }
        player = null;
        trackSelector = null;
        httpFactory = null;
        extractorsFactory = null;
        mediaSourceFactory = null;
        listenerProxy = null;
        frameListenerProxy = null;
        builtDecoderMode = -1;
        builtBufferMode = -1;
    }

    static void softStop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() { @Override public void run() { softStop(); } });
            return;
        }
        ++playSeq;
        stopped = true;
        everReady = false;
        activeCb = null;
        cancelWatchdogs();
        if (player != null) {
            try { invokeVoid(player, "setPlayWhenReady", new Class<?>[]{boolean.class}, new Object[]{Boolean.FALSE}); } catch (Throwable ignore) {}
            try { invokeVoid(player, "stop", new Class<?>[0], new Object[0]); } catch (Throwable ignore) {}
        }
        if (host != null) host.updateCues(Collections.emptyList());
    }

    static void stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() { @Override public void run() { stop(); } });
            return;
        }
        ++playSeq;
        stopped = true;
        everReady = false;
        activeCb = null;
        cancelWatchdogs();
        if (player != null) {
            try { invokeVoid(player, "setPlayWhenReady", new Class<?>[]{boolean.class}, new Object[]{Boolean.FALSE}); } catch (Throwable ignore) {}
            try { invokeVoid(player, "stop", new Class<?>[0], new Object[0]); } catch (Throwable ignore) {}
        }
        if (host != null) host.updateCues(Collections.emptyList());
    }

    static void trimCaches() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() { @Override public void run() { trimCaches(); } });
            return;
        }
        if (stopped) {
            releasePlayerOnly();
        }
    }

    static void setPlaying(boolean play) {
        if (player == null) return;
        try {
            invokeVoid(player, "setPlayWhenReady", new Class<?>[]{boolean.class}, new Object[]{Boolean.valueOf(play)});
            if (play) {
                invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
                invokeVoid(player, "play", new Class<?>[0], new Object[0]);
            } else {
                invokeVoid(player, "pause", new Class<?>[0], new Object[0]);
            }
        } catch (Throwable ignore) {}
    }

    static long duration() {
        if (player == null) return 0L;
        try {
            Object d = player.getClass().getMethod("getDuration").invoke(player);
            long v = (d instanceof Long) ? ((Long) d).longValue() : 0L;
            return v > 0L ? v : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    static long position() {
        if (player == null) return 0L;
        try {
            Object p = player.getClass().getMethod("getCurrentPosition").invoke(player);
            long v = (p instanceof Long) ? ((Long) p).longValue() : 0L;
            return v > 0L ? v : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    static void seek(long ms) {
        if (player == null) return;
        try {
            player.getClass().getMethod("seekTo", long.class).invoke(player, Math.max(0L, ms));
        } catch (Throwable ignore) {}
    }

    // =========================================================================
    // Playback Controls: Aspect Ratio, Quality, Speed, Buffer, Decoder, UA
    // =========================================================================

    static void setEngine(int e) {
        preferredEngine = 0;
        playerEngine = 0;
    }

    static void setDecoderMode(int mode) {
        int nm = clamp(mode, 0, 2);
        decoderMode = nm;
        savePref("decoder_mode", nm);
        if (!stopped && lastUrl.length() > 0 && appCtx != null) {
            play(appCtx, lastUrl, lastHdr, activeCb);
        } else {
            releasePlayerOnly();
        }
    }

    static void setBufferMode(int mode) {
        int nm = clamp(mode, 0, BUFFER_NAMES.length - 1);
        bufferMode = nm;
        savePref("buffer_mode", nm);
        if (!stopped && lastUrl.length() > 0 && appCtx != null) {
            play(appCtx, lastUrl, lastHdr, activeCb);
        } else {
            releasePlayerOnly();
        }
    }

    static void setUaPreset(int idx, String custom) {
        uaPresetIdx = clamp(idx, 0, UA_NAMES.length - 1);
        savePref("ua_preset", uaPresetIdx);
        if (custom != null) {
            customUa = custom.trim();
            savePrefStr("custom_ua", customUa);
        }
    }

    static void setAudioDelay(int idx) {
        audioDelayIdx = clamp(idx, 0, DELAY_NAMES.length - 1);
        savePref("audio_delay", audioDelayIdx);
    }

    static void cycleRatio() {
        setRatio((ratio + 1) % RATIO_NAMES.length);
    }

    static void setRatio(int r) {
        ratio = clamp(r, 0, RATIO_NAMES.length - 1);
        savePref("ratio", ratio);
        if (host != null) host.requestLayout();
    }

    static void cycleQuality() {
        setQuality((quality + 1) % QUAL.length);
    }

    static void setQuality(int q) {
        quality = clamp(q, 0, QUAL.length - 1);
        savePref("quality", quality);
        applyTrackParams(QH[quality]);
    }

    static void setSpeed(int idx) {
        speedIdx = clamp(idx, 0, SPEEDS.length - 1);
        savePref("speed", speedIdx);
        applySpeed(SPEEDS[speedIdx]);
    }

    private static void applySpeed(float sp) {
        if (player == null) return;
        try {
            Class<?> ppCls = cls("androidx.media3.common.PlaybackParameters");
            Object pp = ppCls.getConstructor(float.class).newInstance(sp);
            player.getClass().getMethod("setPlaybackParameters", ppCls).invoke(player, pp);
        } catch (Throwable ignore) {}
    }

    private static void applyTrackParams(int maxH) {
        if (player == null) return;
        try {
            Object curParams = player.getClass().getMethod("getTrackSelectionParameters").invoke(player);
            Object bld = curParams.getClass().getMethod("buildUpon").invoke(curParams);
            Class<?> bCls = bld.getClass();

            // Always constrain PCM output to stereo (2ch) unless offload is explicitly supported,
            // preventing silent center/rear drop on stereo TVs & tablets.
            try { bCls.getMethod("setMaxAudioChannelCount", int.class).invoke(bld, 2); } catch (Throwable ignore) {}
            try { bCls.getMethod("setPreferredAudioLanguages", String[].class).invoke(bld, new Object[]{new String[]{"hin", "hi", "eng", "en"}}); } catch (Throwable ignore) {}
            try { bCls.getMethod("setAllowAudioMixedMimeTypeAdaptiveness", boolean.class).invoke(bld, true); } catch (Throwable ignore) {}

            // Prefer standard stereo / uncompressed PCM where possible and disable offload
            Object audioOffloadPref = null;
            Class<?> aopCls = optCls("androidx.media3.common.TrackSelectionParameters$AudioOffloadPreferences");
            try {
                Class<?> aopBldCls = optCls("androidx.media3.common.TrackSelectionParameters$AudioOffloadPreferences$Builder");
                if (aopCls != null && aopBldCls != null) {
                    Object aopBld = aopBldCls.getConstructor().newInstance();
                    aopBldCls.getMethod("setAudioOffloadMode", int.class).invoke(aopBld, 0);
                    audioOffloadPref = aopBldCls.getMethod("build").invoke(aopBld);
                    bCls.getMethod("setAudioOffloadPreferences", aopCls).invoke(bld, audioOffloadPref);
                }
            } catch (Throwable ignore) {}

            if (maxH > 0 && maxH < Integer.MAX_VALUE) {
                int maxW = Math.round(maxH * 16f / 9f) + 64;
                bCls.getMethod("setMaxVideoSize", int.class, int.class).invoke(bld, maxW, maxH);
            } else {
                try { bCls.getMethod("clearVideoSizeConstraints").invoke(bld); } catch (Throwable ignore) {
                    bCls.getMethod("setMaxVideoSize", int.class, int.class).invoke(bld, Integer.MAX_VALUE, Integer.MAX_VALUE);
                }
            }

            // Force DefaultTrackSelector to allow audio/video constraints exceed when single-stream doesn't match
            if (trackSelector != null && trackSelector.getClass().getName().endsWith("DefaultTrackSelector")) {
                try {
                    Object dtsBld = trackSelector.getClass().getMethod("buildUponParameters").invoke(trackSelector);
                    Class<?> dbCls = dtsBld.getClass();
                    dbCls.getMethod("setMaxAudioChannelCount", int.class).invoke(dtsBld, 2);
                    try { dbCls.getMethod("setPreferredAudioLanguages", String[].class).invoke(dtsBld, new Object[]{new String[]{"hin", "hi", "eng", "en"}}); } catch (Throwable ignore) {}
                    try { dbCls.getMethod("setAllowAudioMixedMimeTypeAdaptiveness", boolean.class).invoke(dtsBld, true); } catch (Throwable ignore) {}
                    try { dbCls.getMethod("setAllowVideoMixedMimeTypeAdaptiveness", boolean.class).invoke(dtsBld, true); } catch (Throwable ignore) {}
                    if (aopCls != null && audioOffloadPref != null) {
                        try { dbCls.getMethod("setAudioOffloadPreferences", aopCls).invoke(dtsBld, audioOffloadPref); } catch (Throwable ignore) {}
                    }
                    dbCls.getMethod("setExceedAudioConstraintsIfNecessary", boolean.class).invoke(dtsBld, true);
                    dbCls.getMethod("setExceedVideoConstraintsIfNecessary", boolean.class).invoke(dtsBld, true);
                    dbCls.getMethod("setExceedRendererCapabilitiesIfNecessary", boolean.class).invoke(dtsBld, true);
                    if (maxH > 0 && maxH < Integer.MAX_VALUE) {
                        int maxW = Math.round(maxH * 16f / 9f) + 64;
                        dbCls.getMethod("setMaxVideoSize", int.class, int.class).invoke(dtsBld, maxW, maxH);
                    } else {
                        try { dbCls.getMethod("clearVideoSizeConstraints").invoke(dtsBld); } catch (Throwable ignore) {}
                    }
                    Object builtDts = dbCls.getMethod("build").invoke(dtsBld);
                    trackSelector.getClass().getMethod("setParameters", cls("androidx.media3.common.TrackSelectionParameters"))
                            .invoke(trackSelector, builtDts);
                    return;
                } catch (Throwable ignore) {}
            }

            Object built = bCls.getMethod("build").invoke(bld);
            player.getClass().getMethod("setTrackSelectionParameters", cls("androidx.media3.common.TrackSelectionParameters"))
                    .invoke(player, built);
        } catch (Throwable ignore) {}
    }

    // =========================================================================
    // Audio & Subtitle Track Discovery + Selection (Zero-Silence Guarantee)
    // =========================================================================

    private static final class TrackEntry {
        final Object groupObj;
        final int trackIdx;
        final String label;
        final boolean selected;
        final boolean supported;

        TrackEntry(Object g, int idx, String lbl, boolean sel, boolean sup) {
            this.groupObj = g;
            this.trackIdx = idx;
            this.label = lbl;
            this.selected = sel;
            this.supported = sup;
        }
    }

    private static List<TrackEntry> collectTracks(int wantTrackType) {
        List<TrackEntry> out = new ArrayList<TrackEntry>();
        if (player == null) return out;
        try {
            Object tracks = player.getClass().getMethod("getCurrentTracks").invoke(player);
            if (tracks == null) return out;
            Object groupsObj = tracks.getClass().getMethod("getGroups").invoke(tracks);
            if (!(groupsObj instanceof List)) return out;
            List<?> groups = (List<?>) groupsObj;

            int num = 1;
            for (Object g : groups) {
                if (g == null) continue;
                Class<?> gc = g.getClass();
                int gType = ((Integer) gc.getMethod("getType").invoke(g)).intValue();
                if (gType != wantTrackType) continue;
                int len = gc.getField("length").getInt(g);
                Method getFmt = gc.getMethod("getTrackFormat", int.class);
                Method isSel = gc.getMethod("isTrackSelected", int.class);
                Method isSup = gc.getMethod("isTrackSupported", int.class);

                for (int i = 0; i < len; i++) {
                    Object fmt = getFmt.invoke(g, i);
                    boolean sel = ((Boolean) isSel.invoke(g, i)).booleanValue();
                    boolean sup = ((Boolean) isSup.invoke(g, i)).booleanValue();
                    String lbl = formatTrackLabel(fmt, wantTrackType, num++);
                    out.add(new TrackEntry(g, i, lbl, sel, sup));
                }
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static String formatTrackLabel(Object fmt, int trackType, int num) {
        if (fmt == null) return (trackType == 1 ? "Audio " : "Subtitle ") + num;
        try {
            Class<?> fc = fmt.getClass();
            String lang = (String) fc.getField("language").get(fmt);
            String label = (String) fc.getField("label").get(fmt);
            String mime = (String) fc.getField("sampleMimeType").get(fmt);
            int ch = 0;
            try { ch = fc.getField("channelCount").getInt(fmt); } catch (Throwable ignore) {}

            StringBuilder sb = new StringBuilder();
            if (label != null && label.trim().length() > 0) {
                sb.append(label.trim());
            } else if (lang != null && lang.trim().length() > 0 && !"und".equalsIgnoreCase(lang.trim())) {
                sb.append(new Locale(lang.trim()).getDisplayLanguage(Locale.ENGLISH));
            } else {
                sb.append(trackType == 1 ? "Audio " : "Subtitle ").append(num);
            }

            if (trackType == 1) {
                String codec = shortCodec(mime);
                if (codec.length() > 0 || ch > 0) {
                    sb.append(" (");
                    if (codec.length() > 0) sb.append(codec);
                    if (ch > 0) {
                        if (codec.length() > 0) sb.append(' ');
                        sb.append(ch == 1 ? "Mono" : ch == 2 ? "Stereo" : ch == 6 ? "5.1" : (ch + "ch"));
                    }
                    sb.append(')');
                }
            }
            return sb.toString();
        } catch (Throwable t) {
            return (trackType == 1 ? "Audio " : "Subtitle ") + num;
        }
    }

    private static void ensureAudioTrackSelected() {
        List<TrackEntry> audio = collectTracks(1); // C.TRACK_TYPE_AUDIO = 1
        if (audio.isEmpty()) return;

        // If user explicitly chose a supported track index, ensure it stays active
        if (userAudioTrackIdx >= 0 && userAudioTrackIdx < audio.size()) {
            TrackEntry picked = audio.get(userAudioTrackIdx);
            if (!picked.selected && picked.supported) {
                applyTrackOverride(1, picked);
            }
            return;
        }

        // Check whether ExoPlayer already selected a supported track
        for (TrackEntry e : audio) {
            if (e.selected && e.supported) return;
        }

        // Otherwise force-select the first supported audio track so volume never stays silent
        for (TrackEntry e : audio) {
            if (e.supported) {
                applyTrackOverride(1, e);
                return;
            }
        }
        // Last resort: force track 0
        applyTrackOverride(1, audio.get(0));
    }

    private static void applyTrackOverride(int trackType, TrackEntry entry) {
        if (player == null || entry == null) return;
        try {
            Object mediaTrackGroup = entry.groupObj.getClass().getMethod("getMediaTrackGroup").invoke(entry.groupObj);
            Class<?> tsoCls = cls("androidx.media3.common.TrackSelectionOverride");
            Constructor<?> ctor = tsoCls.getConstructor(cls("androidx.media3.common.TrackGroup"), int.class);
            Object override = ctor.newInstance(mediaTrackGroup, entry.trackIdx);

            Object curParams = player.getClass().getMethod("getTrackSelectionParameters").invoke(player);
            Object bld = curParams.getClass().getMethod("buildUpon").invoke(curParams);
            bld.getClass().getMethod("setTrackTypeDisabled", int.class, boolean.class).invoke(bld, trackType, Boolean.FALSE);
            bld.getClass().getMethod("setOverrideForType", tsoCls).invoke(bld, override);
            Object built = bld.getClass().getMethod("build").invoke(bld);
            player.getClass().getMethod("setTrackSelectionParameters", cls("androidx.media3.common.TrackSelectionParameters"))
                    .invoke(player, built);
            if (trackType == 1) {
                invokeVoid(player, "setVolume", new Class<?>[]{float.class}, new Object[]{1.0f});
            }
        } catch (Throwable ignore) {}
    }

    static List<String> getAudioTrackList() {
        List<TrackEntry> tracks = collectTracks(1);
        List<String> out = new ArrayList<String>(tracks.size());
        for (TrackEntry e : tracks) out.add(e.label);
        return out;
    }

    static int getSelectedAudioTrackIndex() {
        List<TrackEntry> tracks = collectTracks(1);
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).selected) return i;
        }
        return tracks.isEmpty() ? -1 : 0;
    }

    static void selectAudioTrackIndex(int idx) {
        List<TrackEntry> tracks = collectTracks(1);
        if (idx < 0 || idx >= tracks.size()) return;
        userAudioTrackIdx = idx;
        applyTrackOverride(1, tracks.get(idx));
    }

    static String getAudioTrackName() {
        List<TrackEntry> tracks = collectTracks(1);
        if (tracks.isEmpty()) return "Default";
        for (TrackEntry e : tracks) {
            if (e.selected) return e.label;
        }
        return tracks.get(0).label;
    }

    static String cycleAudioTrack() {
        List<TrackEntry> tracks = collectTracks(1);
        if (tracks.size() < 2) return getAudioTrackName();
        int cur = Math.max(0, getSelectedAudioTrackIndex());
        int next = (cur + 1) % tracks.size();
        selectAudioTrackIndex(next);
        return tracks.get(next).label;
    }

    static List<String> getSubtitleTrackList() {
        List<TrackEntry> tracks = collectTracks(3); // C.TRACK_TYPE_TEXT = 3
        List<String> out = new ArrayList<String>(tracks.size());
        for (TrackEntry e : tracks) out.add(e.label);
        return out;
    }

    static String getSubtitleTrackName() {
        List<TrackEntry> tracks = collectTracks(3);
        for (TrackEntry e : tracks) {
            if (e.selected) return e.label;
        }
        return "Off";
    }

    static String cycleSubtitleTrack() {
        List<TrackEntry> tracks = collectTracks(3);
        if (tracks.isEmpty()) return "Off";
        int sel = -1;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).selected) { sel = i; break; }
        }
        int next = sel + 1;
        if (next >= tracks.size()) {
            selectSubtitleTrackIndex(-1);
            return "Off";
        }
        selectSubtitleTrackIndex(next);
        return tracks.get(next).label;
    }

    static void selectSubtitleTrackIndex(int idx) {
        if (player == null) return;
        if (idx < 0) {
            try {
                Object curParams = player.getClass().getMethod("getTrackSelectionParameters").invoke(player);
                Object bld = curParams.getClass().getMethod("buildUpon").invoke(curParams);
                bld.getClass().getMethod("clearOverridesOfType", int.class).invoke(bld, 3);
                bld.getClass().getMethod("setTrackTypeDisabled", int.class, boolean.class).invoke(bld, 3, Boolean.TRUE);
                Object built = bld.getClass().getMethod("build").invoke(bld);
                player.getClass().getMethod("setTrackSelectionParameters", cls("androidx.media3.common.TrackSelectionParameters"))
                        .invoke(player, built);
                if (host != null) host.updateCues(Collections.emptyList());
            } catch (Throwable ignore) {}
            return;
        }
        List<TrackEntry> tracks = collectTracks(3);
        if (idx < tracks.size()) applyTrackOverride(3, tracks.get(idx));
    }

    // =========================================================================
    // Stream Telemetry (Resolution, FPS, Bitrate, Video/Audio Codec)
    // =========================================================================

    static String getStreamInfoSummary() {
        if (player == null) return "";
        try {
            Object vFmt = player.getClass().getMethod("getVideoFormat").invoke(player);
            Object aFmt = player.getClass().getMethod("getAudioFormat").invoke(player);
            StringBuilder sb = new StringBuilder();

            int w = curWidth, h = curHeight;
            String vCodec = "", aCodec = "";
            int br = 0;
            float fmtFps = 0f;

            if (vFmt != null) {
                Class<?> fc = vFmt.getClass();
                if (w <= 0) w = fc.getField("width").getInt(vFmt);
                if (h <= 0) h = fc.getField("height").getInt(vFmt);
                vCodec = shortCodec((String) fc.getField("sampleMimeType").get(vFmt));
                try { br = Math.max(0, fc.getField("bitrate").getInt(vFmt)); } catch (Throwable ignore) {}
                try { fmtFps = fc.getField("frameRate").getFloat(vFmt); } catch (Throwable ignore) {}
            }
            if (aFmt != null) {
                Class<?> fc = aFmt.getClass();
                aCodec = shortCodec((String) fc.getField("sampleMimeType").get(aFmt));
                try {
                    int abr = fc.getField("bitrate").getInt(aFmt);
                    if (abr > 0) br += abr;
                } catch (Throwable ignore) {}
            }

            if (w > 0 && h > 0) {
                sb.append(w).append('x').append(h);
                if (h >= 2160) sb.append(" 4K");
                else if (h >= 1440) sb.append(" 2K");
                else if (h >= 1080) sb.append(" FHD");
                else if (h >= 720) sb.append(" HD");
            }
            float fps = curFps > 1f ? curFps : (fmtFps > 1f ? fmtFps : 0f);
            if (fps > 1f) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(Math.round(fps)).append("fps");
            }
            long estBr = br;
            if (estBr <= 0 && bandwidthMeter != null) {
                try {
                    Object est = bandwidthMeter.getClass().getMethod("getBitrateEstimate").invoke(bandwidthMeter);
                    if (est instanceof Long && ((Long) est).longValue() > 0L) {
                        estBr = ((Long) est).longValue();
                    }
                } catch (Throwable ignore) {}
            }
            if (estBr > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(String.format(Locale.US, "%.1f Mbps", estBr / 1_000_000f));
            }
            if (vCodec.length() > 0 || aCodec.length() > 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(vCodec.length() > 0 ? vCodec : "Video");
                if (aCodec.length() > 0) {
                    sb.append('/').append(aCodec);
                    if (decoderMode != 1 && ffmpegAvailable && isFfmpegAudioCodec(aFmt)) {
                        sb.append("-FF");
                    }
                }
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean isFfmpegAudioCodec(Object aFmt) {
        if (aFmt == null) return false;
        try {
            String mime = (String) aFmt.getClass().getField("sampleMimeType").get(aFmt);
            return mime != null && FFMPEG_AUDIO_MIMES.contains(mime.toLowerCase(Locale.US));
        } catch (Throwable t) {
            return false;
        }
    }

    private static String shortCodec(String mime) {
        if (mime == null || mime.isEmpty()) return "";
        String m = mime.toLowerCase(Locale.US);
        if (m.contains("hevc") || m.contains("h265")) return "HEVC";
        if (m.contains("avc") || m.contains("h264")) return "H264";
        if (m.contains("av01") || m.contains("av1")) return "AV1";
        if (m.contains("vp9")) return "VP9";
        if (m.contains("eac3")) return "EAC3";
        if (m.contains("ac3")) return "AC3";
        if (m.contains("ac4")) return "AC4";
        if (m.contains("dts")) return "DTS";
        if (m.contains("true-hd")) return "TrueHD";
        if (m.contains("mp4a") || m.contains("aac")) return "AAC";
        if (m.contains("mpeg-l2") || m.contains("mp2")) return "MP2";
        if (m.contains("mpeg")) return "MP3";
        if (m.contains("opus")) return "Opus";
        if (m.contains("flac")) return "FLAC";
        if (m.contains("vorbis")) return "Vorbis";
        if (m.contains("raw")) return "PCM";
        int sl = m.lastIndexOf('/');
        return sl >= 0 ? m.substring(sl + 1).toUpperCase(Locale.US) : m.toUpperCase(Locale.US);
    }

    static void openExternalPlayer(Activity a, String url, String title, String hdr) {
        if (a == null || url == null || url.trim().isEmpty()) return;
        try {
            String cleanUrl = url.trim();
            int pipe = cleanUrl.indexOf('|');
            String inlineHdr = null;
            if (pipe > 0) {
                inlineHdr = cleanUrl.substring(pipe + 1);
                cleanUrl = cleanUrl.substring(0, pipe).trim();
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.parse(cleanUrl), "video/*");
            if (title != null && title.trim().length() > 0) {
                intent.putExtra("title", title.trim());
            }
            String ua = effectiveDefaultUa();
            String combinedHdr = (hdr != null && hdr.length() > 0) ? hdr : "";
            if (inlineHdr != null && inlineHdr.length() > 0) {
                combinedHdr = combinedHdr.isEmpty() ? inlineHdr.replace('&', '\n') : (combinedHdr + "\n" + inlineHdr.replace('&', '\n'));
            }
            if (combinedHdr.length() > 0) {
                ArrayList<String> headerList = new ArrayList<String>();
                for (String line : splitHeaderEntries(combinedHdr)) {
                    int eq = line.indexOf('=');
                    if (eq <= 0) eq = line.indexOf(':');
                    if (eq > 0) {
                        String k = line.substring(0, eq).trim();
                        String v = decodeHeaderPct(line.substring(eq + 1).trim());
                        if ("user-agent".equalsIgnoreCase(k) && v.length() > 0) ua = v;
                        headerList.add(k);
                        headerList.add(v);
                    }
                }
                if (!headerList.isEmpty()) {
                    intent.putExtra("headers", headerList.toArray(new String[0]));
                }
            }
            intent.putExtra("user-agent", ua);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(Intent.createChooser(intent, "Open stream with"));
        } catch (Throwable ignore) {}
    }

    private static void invokeVoid(Object target, String name, Class<?>[] types, Object[] args) {
        if (target == null) return;
        try {
            target.getClass().getMethod(name, types).invoke(target, args);
        } catch (Throwable ignore) {}
    }
}
