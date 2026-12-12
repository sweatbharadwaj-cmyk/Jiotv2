package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * YouTube integration for S.TV+ Tablet matching Banana Browser's MediaRemoteLayout & Ad-Blocker.
 *
 * Reverse-Engineered from Banana Browser (org.triple.banana):
 * - Clean Feed: Only regular YouTube videos (No Shorts shelves, no Shorts pivot tab, no community posts).
 * - 100% Ad-Free: Network level domain blocker + JSON parser proxy + DOM banner cleaner.
 * - Distraction-Free Playback: On /watch, video is locked full screen with zero comments/clutter underneath.
 * - Banana Browser MediaRemote View:
 *     * Top bar: Back (exits to feed), Title, Speed picker, Fit/Fill aspect ratio, Lock.
 *     * Center: Rewind 10s, Play/Pause circle, Forward 10s.
 *     * Bottom: Mute toggle, Progress SeekBar, Duration text.
 *     * Vertical HUDs: Left 50% = Brightness HUD; Right 50% = Volume HUD; Horizontal = Scrub HUD.
 *     * Double tap +/-10s, single tap toggle, 5-second auto-hide timeout.
 */
public final class ClaudeYtWeb {
    private ClaudeYtWeb() {}

    private static FrameLayout layer;
    private static WebView web;
    private static View customView;
    private static WebChromeClient.CustomViewCallback customCb;
    private static LinearLayout navOverlay;
    private static LinearLayout[] navTabs = new LinearLayout[4];
    private static android.widget.ImageView[] navIcons = new android.widget.ImageView[4];
    private static TextView[] navLabels = new TextView[4];
    private static int activeNavTab = 0; // 0=Home, 1=Search, 2=Music, 3=You
    private static int navFocusTab = -1; // >=0 when D-pad Menu focus is active on Home | Search | Music | You overlay
    private static final Runnable HIDE_NAV_OVERLAY = new Runnable() {
        @Override public void run() { hideNavOverlay(); }
    };
    private static final Runnable CLEAR_POSTER_TIMEOUT = new Runnable() {
        @Override public void run() {
            if (adNow) {
                UI_HANDLER.postDelayed(this, 1200);
                return;
            }
            // owner 2026-11-30: keep the thumbnail up until the first video frame is really playing (never a black screen while loading)
            if (!videoPlayingNow && posterStartMs > 0 && System.currentTimeMillis() - posterStartMs < 45000L) {
                UI_HANDLER.postDelayed(this, 500);
                return;
            }
            if (poster != null && poster.getVisibility() == View.VISIBLE) {
                poster.setVisibility(View.GONE);
                poster.setImageDrawable(null);
                setPosterCssFlag(false);
            }
        }
    };
    private static volatile String lastUrl = "https://m.youtube.com/";
    private static volatile boolean videoPlayingNow = false;
    private static volatile boolean videoBufferingNow = false;
    private static volatile long posterStartMs = 0L;
    private static final java.util.concurrent.atomic.AtomicBoolean swAdBlockInstalled = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static WebView popupWeb;
    private static int renderCrashCount = 0;
    private static long lastRenderCrashMs = 0;
    private static View loadingVeil;
    private static volatile boolean inAuthFlow = false;
    private static volatile long lastAuthFlowMs = 0L;
    private static long lastNavRevealMs = 0L;
    private static final java.util.concurrent.atomic.AtomicBoolean prewarmed = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final Runnable DISMISS_VEIL_TIMEOUT = new Runnable() {
        @Override public void run() { dismissLoadingVeil(); }
    };

    private static void dismissLoadingVeil() {
        UI_HANDLER.removeCallbacks(DISMISS_VEIL_TIMEOUT);
        final View veil = loadingVeil;
        if (veil == null) return;
        loadingVeil = null;
        veil.animate().cancel();
        if (!veil.isAttachedToWindow() || veil.getVisibility() != View.VISIBLE) {
            try {
                veil.setVisibility(View.GONE);
                if (veil.getParent() instanceof ViewGroup) ((ViewGroup) veil.getParent()).removeView(veil);
            } catch (Throwable ignore) {}
            return;
        }
        veil.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
            @Override public void run() {
                try {
                    veil.setVisibility(View.GONE);
                    if (veil.getParent() instanceof ViewGroup) ((ViewGroup) veil.getParent()).removeView(veil);
                } catch (Throwable ignore) {}
            }
        }).start();
    }

    // Banana MediaRemote overlay views
    private static FrameLayout mediaRemoteView;
    private static LinearLayout topBar;
    private static LinearLayout centerControls;
    private static LinearLayout bottomBar;
    private static TextView topBackBtn;
    private static TextView topGearBtn;
    private static View ytGear;
    private static View ytHomeBtn;
    private static TextView titleText;
    private static TextView speedBtn;
    private static TextView shufBtnRef;
    private static TextView fitBtn;
    private static TextView qualityBtn;
    private static TextView lockBtn;
    private static TextView playBtn;
    private static TextView muteBtn;
    private static SeekBar timeSeekBar;
    private static TextView timeText;

    private static TextView seekHud;

    private static final Handler UI_HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable autoHideRunnable;

    private static boolean isLocked = false;
    private static boolean isControlsVisible = true;
    private static boolean isTrackingSeekBar = false;
    private static double currentVideoDuration = 0;
    private static double currentVideoTime = 0;
    private static boolean currentVideoPaused = false;
    private static boolean currentVideoMuted = false;
    private static volatile boolean looping = false;
    private static volatile boolean userMuted = false;
    private static volatile boolean shuffle = false;
    private static volatile boolean adNow = false;
    private static View[] lockHide = new View[0];
    private static View[] lockSiblings = new View[0];
    private static View seekRowRef;
    private static android.graphics.drawable.Drawable bottomBg;
    private static android.widget.ImageView poster;
    private static android.widget.ProgressBar loadSpin;
    private static String posterId = null;
    private static String curVid = null;
    private static final java.util.ArrayList<String> HIST = new java.util.ArrayList<>();
    /** Recently played ids (incl. via next/shuffle/autoplay) so "next" does not loop over the same few related videos. */
    private static final java.util.LinkedHashSet<String> PLAYED = new java.util.LinkedHashSet<>();
    private static boolean posterReady = false;
    private static boolean showRelated = false;
    private static int qualityAt = -1;
    private static final String[] Q_IDS = {"hd2160", "hd1440", "hd1080", "hd720", "large", "medium"};
    private static final String[] Q_NAMES = {"4K", "2K", "1080p", "720p", "480p", "360p"};

    /** Tiny corner label. Only SPEED (e.g. 1.25x) and HD show text; all other clicks stay silent. */
    private static void flash(String msg) {
        if (seekHud == null || msg == null) return;
        String m = msg.trim();
        boolean allowed = m.equalsIgnoreCase("HD") || m.equals("Locked") || m.equals("Unlocked")
                || m.matches("^[0-9]+(\\.[0-9]+)?x$")
                || m.matches("^(?:Quality\\s+)?(?:Auto|4K|2K|[0-9]{3,4}p)$")
                || m.matches("^(?:Fit|Fill|Stretch|Zoom|Zoom\\+)$");
        if (!allowed) return;
        seekHud.setText(m);
        seekHud.animate().cancel();
        if (seekHud.getVisibility() != View.VISIBLE) {
            seekHud.setAlpha(0f);
            seekHud.setScaleX(0.93f);
            seekHud.setScaleY(0.93f);
            seekHud.setVisibility(View.VISIBLE);
        }
        seekHud.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
        UI_HANDLER.removeCallbacks(HIDE_FLASH);
        UI_HANDLER.postDelayed(HIDE_FLASH, 1100);
    }
    private static final Runnable HIDE_FLASH = new Runnable() {
        @Override public void run() { if (seekHud != null) seekHud.animate().alpha(0f).setDuration(250).withEndAction(new Runnable() { @Override public void run() { if (seekHud != null) { seekHud.setVisibility(View.GONE); seekHud.setAlpha(1f); seekHud.setScaleX(1f); seekHud.setScaleY(1f); } } }).start(); }
    };
    private static int fitMode = 2; // 0=Fit(contain) 1=Fill(cover) 2=Stretch(fill, DEFAULT) 3=Zoom(cover+1.25x) 4=Zoom+(cover+1.5x)
    private static final int FIT_COUNT = 5;
    private static boolean captionsOn = false; // captions off by default; CC button toggles. Stops YouTube's auto-captions.
    private static TextView ccBtn;
    private static String captionLang = ""; // chosen caption languageCode ("" = first available)
    // Caption track list incl. auto-generated (ASR) tracks; plain getOption('captions','tracklist') omits ASR, so videos with only auto-captions returned [] and CC did nothing.
    private static final String JS_CC_TRACKS = "(function(){var p=document.getElementById('movie_player');if(!p||!p.getOption)return '';try{p.loadModule('captions');}catch(e){}var tl=[];try{tl=p.getOption('captions','tracklist',{includeAsr:true})||[];}catch(e){}if(!tl.length){try{tl=p.getOption('captions','tracklist')||[];}catch(e){}}var o=[];for(var i=0;i<tl.length;i++){var t=tl[i];o.push({c:t.languageCode||'',v:t.vssId||'',n:(t.displayName||t.languageName||t.languageCode||'?')+((t.kind=='asr'&&!/auto/i.test(t.displayName||''))?' (auto)':'')});}return JSON.stringify(o);})()";
    private static android.widget.HorizontalScrollView relatedScroll;
    private static LinearLayout relatedRow;
    private static String relatedJson = "";
    private static final java.util.Map<String, android.graphics.Bitmap> THUMBS = new java.util.HashMap<String, android.graphics.Bitmap>();
    private static final java.util.concurrent.ExecutorService THUMB_POOL = java.util.concurrent.Executors.newFixedThreadPool(3);
    private static float currentPlaybackSpeed = 1.0f;

    private static volatile String cachedUa = "Mozilla/5.0 (Linux; Android " + android.os.Build.VERSION.RELEASE + "; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Mobile Safari/537.36";
    private static volatile String cachedChromeVer = "142.0.0.0";
    private static volatile int cachedChromeMajor = 142;

    private static void initDynamicUa(Context c) {
        if (c == null) return;
        try {
            String def = android.webkit.WebSettings.getDefaultUserAgent(c.getApplicationContext());
            if (def != null && !def.isEmpty()) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/(\\d+(?:\\.\\d+)*)").matcher(def);
                if (m.find()) {
                    String ver = m.group(1);
                    if (ver != null && !ver.isEmpty()) {
                        cachedChromeVer = ver;
                        String[] parts = ver.split("\\.");
                        try { cachedChromeMajor = Integer.parseInt(parts[0]); } catch (Throwable ignore) {}
                    }
                }
                String clean = def.replace("; wv", "").replaceAll("Version/\\S+\\s*", "").replaceAll("\\s{2,}", " ").trim();
                if (!clean.isEmpty()) {
                    cachedUa = clean;
                }
            }
        } catch (Throwable ignore) {}
    }

    private static String resolveUa(Context c) {
        initDynamicUa(c);
        return cachedUa;
    }



    static boolean showing() {
        return layer != null && layer.getParent() != null;
    }

    /** True while the YouTube video is actually playing (used by the music widget to stop it). */
    static boolean isPlaying() {
        return web != null && !currentVideoPaused;
    }

    private static boolean isAuthUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        try {
            String host = android.net.Uri.parse(url).getHost();
            if (host == null) return false;
            String h = host.toLowerCase(java.util.Locale.ROOT);
            return h.equals("accounts.google.com")
                    || h.startsWith("accounts.google.")
                    || h.equals("accounts.youtube.com")
                    || h.equals("myaccount.google.com")
                    || h.equals("apis.google.com")
                    || h.equals("gds.google.com")
                    || h.equals("ogs.google.com")
                    || h.equals("consent.google.com")
                    || h.equals("consent.youtube.com")
                    || h.equals("ssl.gstatic.com")
                    || h.equals("www.gstatic.com")
                    || h.equals("waa-pa.clients6.google.com");
        } catch (Throwable ignore) {}
        return false;
    }

    /** Only YouTube/Google hosts may load in this WebView: the Banana JS bridge must never be reachable from a foreign page. */
    private static boolean isAllowedYtHost(String url) {
        if (url == null) return false;
        try {
            String host = android.net.Uri.parse(url).getHost();
            if (host == null) return false;
            String h = host.toLowerCase(java.util.Locale.ROOT);
            return h.equals("youtu.be") || h.equals("youtube.com") || h.endsWith(".youtube.com")
                    || h.equals("youtube-nocookie.com") || h.endsWith(".youtube-nocookie.com")
                    || h.equals("google.com") || h.matches(".*\\.google\\.[a-z.]+")
                    || h.equals("g.co") || h.endsWith(".g.co")
                    || h.equals("gstatic.com") || h.endsWith(".gstatic.com") || h.equals("googleusercontent.com") || h.endsWith(".googleusercontent.com") || h.equals("googleapis.com") || h.endsWith(".googleapis.com")
                    || h.equals("ytimg.com") || h.endsWith(".ytimg.com") || h.equals("googlevideo.com") || h.endsWith(".googlevideo.com") || h.equals("ggpht.com") || h.endsWith(".ggpht.com");
        } catch (Throwable ignore) {}
        return false;
    }

    /** Thumbnail prefetch may only touch real image CDNs (blocks SSRF to LAN hosts / arbitrary URLs). */
    private static boolean isAllowedThumbHost(String url) {
        if (url == null) return false;
        try {
            String host = android.net.Uri.parse(url).getHost();
            if (host == null) return false;
            String h = host.toLowerCase(java.util.Locale.ROOT);
            return h.endsWith(".ytimg.com") || h.endsWith(".ggpht.com") || h.endsWith(".googleusercontent.com")
                    || h.endsWith(".youtube.com") || h.endsWith(".googleapis.com");
        } catch (Throwable ignore) {}
        return false;
    }

    private static boolean isAuthFlowPath(String url) {
        if (url == null) return false;
        String ul = url.toLowerCase(java.util.Locale.ROOT);
        return isAuthUrl(url)
                || ul.contains("/signin")
                || ul.contains("/servicelogin")
                || ul.contains("/accountchooser")
                || ul.contains("/checkcookie")
                || ul.contains("/setsid")
                || ul.contains("/logout")
                || ul.contains("/account");
    }

    private static boolean isWebAuthnBound(Context c) {
        // Sideloaded APK without GMS FIDO2/CredentialManager RP assetlink binding hangs on "Verify it's you"
        try {
            if (c == null) return false;
            android.content.pm.ApplicationInfo ai = c.getPackageManager().getApplicationInfo(c.getPackageName(), android.content.pm.PackageManager.GET_META_DATA);
            if (ai != null && ai.metaData != null && ai.metaData.getBoolean("stv_gms_webauthn_bound", false)) return true;
        } catch (Throwable ignore) {}
        return false;
    }

    private static void registerDocStartAuthJs(WebView w, Context c) {
        if (w == null || c == null) return;
        String[] authOrigins = new String[]{"https://accounts.google.com", "https://accounts.youtube.com", "https://myaccount.google.com"};
        String[] ytOrigins = new String[]{"https://m.youtube.com", "https://www.youtube.com", "https://music.youtube.com"};
        boolean docStartOk = false;
        try {
            Class<?> cls = Class.forName("androidx.webkit.WebViewCompat");
            cls.getMethod("addDocumentStartJavaScript", WebView.class, String.class, java.util.Set.class)
                    .invoke(null, w, buildAuthEnvJs(c), new java.util.HashSet<String>(java.util.Arrays.asList(authOrigins)));
            cls.getMethod("addDocumentStartJavaScript", WebView.class, String.class, java.util.Set.class)
                    .invoke(null, w, buildYtEnvJs() + "\n" + BANANA_CORE_JS, new java.util.HashSet<String>(java.util.Arrays.asList(ytOrigins)));
            docStartOk = true;
        } catch (Throwable ignore) {}
        if (!isWebAuthnBound(c)) {
            try {
                Class<?> wsc = Class.forName("androidx.webkit.WebSettingsCompat");
                wsc.getMethod("setWebAuthenticationSupport", WebSettings.class, int.class).invoke(null, w.getSettings(), 0);
            } catch (Throwable ignore) {}
        }
        // Note: onPageStarted/onPageCommitVisible/onPageFinished also inject buildAuthEnvJs when androidx.webkit is absent.
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        } catch (Throwable ignore) {}
    }

    private static String buildYtEnvJs() {
        int maj = cachedChromeMajor;
        String ver = cachedChromeVer;
        return "(function(){"
                + "if(window.__stvYtEnv)return;window.__stvYtEnv=true;"
                + "try{Object.defineProperty(navigator,'webdriver',{configurable:true,get:function(){return false;}});}catch(e){}"
                + "try{var ud=navigator.userAgentData;if(ud){"
                + "var cleanB=(ud.brands||[]).map(function(b){return(b&&b.brand==='Android WebView')?{brand:'Google Chrome',version:'" + maj + "'}:b;});"
                + "if(!cleanB.length)cleanB=[{brand:'Chromium',version:'" + maj + "'},{brand:'Google Chrome',version:'" + maj + "'},{brand:'Not-A.Brand',version:'99'}];"
                + "var patch={brands:cleanB,mobile:true,platform:'Android',getHighEntropyValues:function(h){"
                + "if(ud.getHighEntropyValues)return ud.getHighEntropyValues(h).then(function(r){r.brands=cleanB;r.fullVersionList=cleanB.map(function(x){return{brand:x.brand,version:'" + ver + "'};});r.uaFullVersion='" + ver + "';return r;});"
                + "return Promise.resolve({brands:cleanB,mobile:true,platform:'Android',uaFullVersion:'" + ver + "'});},toJSON:function(){return{brands:cleanB,mobile:true,platform:'Android'};}};"
                + "Object.defineProperty(Navigator.prototype,'userAgentData',{configurable:true,get:function(){return patch;}});"
                + "Object.defineProperty(navigator,'userAgentData',{configurable:true,get:function(){return patch;}});"
                + "}}catch(e){}"
                + "try{if(!window.chrome)window.chrome={runtime:{},app:{isInstalled:false}};}catch(e){}"
                + "})();";
    }

    private static String buildAuthEnvJs(Context c) {
        boolean allowPasskey = isWebAuthnBound(c);
        int maj = cachedChromeMajor;
        String ver = cachedChromeVer;
        return "(function(){"
                + "if(window.__stvAuthEnv)return;window.__stvAuthEnv=true;"
                + "try{Object.defineProperty(navigator,'webdriver',{configurable:true,get:function(){return false;}});}catch(e){}"
                + "try{var ud=navigator.userAgentData;if(ud){"
                + "var cleanB=(ud.brands||[]).map(function(b){return(b&&b.brand==='Android WebView')?{brand:'Google Chrome',version:'" + maj + "'}:b;});"
                + "if(!cleanB.length)cleanB=[{brand:'Chromium',version:'" + maj + "'},{brand:'Google Chrome',version:'" + maj + "'},{brand:'Not-A.Brand',version:'99'}];"
                + "var patch={brands:cleanB,mobile:true,platform:'Android',getHighEntropyValues:function(h){"
                + "if(ud.getHighEntropyValues)return ud.getHighEntropyValues(h).then(function(r){r.brands=cleanB;r.fullVersionList=cleanB.map(function(x){return{brand:x.brand,version:'" + ver + "'};});r.uaFullVersion='" + ver + "';return r;});"
                + "return Promise.resolve({brands:cleanB,mobile:true,platform:'Android',uaFullVersion:'" + ver + "'});},toJSON:function(){return{brands:cleanB,mobile:true,platform:'Android'};}};"
                + "Object.defineProperty(Navigator.prototype,'userAgentData',{configurable:true,get:function(){return patch;}});"
                + "Object.defineProperty(navigator,'userAgentData',{configurable:true,get:function(){return patch;}});"
                + "}}catch(e){}"
                + "try{if(!window.chrome)window.chrome={runtime:{},app:{isInstalled:false}};}catch(e){}"
                + (!allowPasskey
                // Google only offers the passkey / "use your device" route when PublicKeyCredential exists:
                // remove it so "Verify it's you" goes straight to the password box inside this WebView
                ? "try{delete window.PublicKeyCredential;Object.defineProperty(window,'PublicKeyCredential',{configurable:true,get:function(){return undefined;}});}catch(e){}"
                + "try{if(window.PublicKeyCredential){"
                  + "window.PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable=function(){return Promise.resolve(false);};"
                  + "if(window.PublicKeyCredential.isConditionalMediationAvailable)window.PublicKeyCredential.isConditionalMediationAvailable=function(){return Promise.resolve(false);};"
                  + "}if(navigator.credentials){"
                  + "var _og=navigator.credentials.get?navigator.credentials.get.bind(navigator.credentials):null;"
                  + "var _oc=navigator.credentials.create?navigator.credentials.create.bind(navigator.credentials):null;"
                  + "navigator.credentials.get=function(o){if(o&&o.publicKey){return Promise.reject(new DOMException('Passkey fallback','NotAllowedError'));}return _og?_og(o):Promise.reject(new DOMException('NotSupportedError','NotSupportedError'));};"
                  + "navigator.credentials.create=function(o){if(o&&o.publicKey){return Promise.reject(new DOMException('Passkey fallback','NotAllowedError'));}return _oc?_oc(o):Promise.reject(new DOMException('NotSupportedError','NotSupportedError'));};"
                  + "}}catch(e){}"
                : "")
                + "})();";
    }

    /** Chrome-on-Windows UA: last-resort fallback when Google blocks the embedded mobile browser. */
    private static String desktopUa() {
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + cachedChromeVer + " Safari/537.36";
    }

    private static volatile boolean authDesktopTried = false;

    /**
     * Google sometimes shows "This browser or app may not be secure" inside a WebView even with a clean
     * mobile UA. Detect that page once and retry it with a desktop Chrome UA; after a successful sign-in
     * the caller restores the mobile UA, so YouTube itself stays in its mobile layout.
     */
    private static void maybeRetryAuthBlocked(final WebView v, final Context c) {
        if (v == null || c == null || authDesktopTried) return;
        try {
            v.evaluateJavascript("(function(){try{var t=((document.body&&document.body.innerText)||'').toLowerCase();"
                    + "return (t.indexOf('may not be secure')>-1||t.indexOf('app is not secure')>-1||t.indexOf('browser or app may not be secure')>-1||t.indexOf('couldn\\'t sign you in')>-1)?'1':'0';}catch(e){return '0';}})()",
                    new android.webkit.ValueCallback<String>() {
                        @Override public void onReceiveValue(String r) {
                            if (r == null || !r.contains("1") || authDesktopTried) return;
                            authDesktopTried = true;
                            try {
                                v.getSettings().setUserAgentString(desktopUa());
                                v.reload();
                            } catch (Throwable ignore) {}
                        }
                    });
        } catch (Throwable ignore) {}
    }

    private static void restoreMobileUa(WebView v, Context c) {
        if (v == null || c == null) return;
        try { v.getSettings().setUserAgentString(resolveUa(c)); } catch (Throwable ignore) {}
    }

    private static String extractIntentFallbackUrl(String intentUrl) {
        if (intentUrl == null) return null;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("S\\.browser_fallback_url=([^;]+)").matcher(intentUrl);
            if (m.find()) {
                String decoded = java.net.URLDecoder.decode(m.group(1), "UTF-8");
                if (decoded != null && (decoded.startsWith("http://") || decoded.startsWith("https://"))
                        && !decoded.toLowerCase(java.util.Locale.ROOT).contains("play.google.com/store/apps")) {
                    return decoded;
                }
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private static boolean isHostOrSub(String hostLower, String domain) {
        return hostLower != null && (hostLower.equals(domain) || hostLower.endsWith("." + domain));
    }

    private static final java.util.Map<String, String> BLOCK_CORS_HEADERS;
    static {
        java.util.Map<String, String> h = new java.util.HashMap<String, String>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.put("Access-Control-Allow-Headers", "*");
        BLOCK_CORS_HEADERS = java.util.Collections.unmodifiableMap(h);
    }

    private static WebResourceResponse adBlockResponse(String raw) {
        String u = raw == null ? "" : raw.toLowerCase(java.util.Locale.ROOT);
        int qm = u.indexOf('?');
        String path = qm >= 0 ? u.substring(0, qm) : u;
        try {
            if (path.endsWith(".js") || path.endsWith(".mjs")) {
                return new WebResourceResponse("application/javascript", "utf-8", 200, "OK", BLOCK_CORS_HEADERS,
                        new java.io.ByteArrayInputStream("/* stv */".getBytes("UTF-8")));
            }
            if (u.contains("/youtubei/v1/") || u.contains("format=json")
                    || path.contains("/ad_break") || path.contains("/get_midroll")) {
                return new WebResourceResponse("application/json", "utf-8", 200, "OK", BLOCK_CORS_HEADERS,
                        new java.io.ByteArrayInputStream("{}".getBytes("UTF-8")));
            }
            return new WebResourceResponse("text/plain", "utf-8", 204, "No Content", BLOCK_CORS_HEADERS,
                    new java.io.ByteArrayInputStream(new byte[0]));
        } catch (Throwable t) {
            return new WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
        }
    }

    private static final class SwHelper {
        static void install() {
            android.webkit.ServiceWorkerController swc = android.webkit.ServiceWorkerController.getInstance();
            swc.setServiceWorkerClient(new android.webkit.ServiceWorkerClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest r) {
                    if (r != null && r.getUrl() != null) {
                        android.net.Uri uri = r.getUrl();
                        String raw = uri.toString();
                        if (!isAuthUrl(raw) && isAd(raw)) {
                            return adBlockResponse(raw);
                        }
                        try {
                            WebResourceResponse hub = ClaudeWebHub.interceptSwUri(uri);
                            if (hub != null) return hub;
                        } catch (Throwable ignore) {}
                    }
                    return null;
                }
            });
        }
    }

    public static void ensureServiceWorkerFilter() {
        if (android.os.Build.VERSION.SDK_INT < 24) return;
        if (!swAdBlockInstalled.compareAndSet(false, true)) return;
        try {
            SwHelper.install();
        } catch (Throwable t) {
            swAdBlockInstalled.set(false);
            android.util.Log.w("ClaudeYtWeb", "ServiceWorker filter unavailable: " + t);
        }
    }

    /** Network Ad-Blocking: Host- & path-anchored filter matching Banana Browser while never breaking Google login or media streams. */
    private static boolean isAd(String url) {
        if (url == null || url.isEmpty()) return false;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        if (!(u.startsWith("http://") || u.startsWith("https://"))) return false;
        if (isAuthUrl(url)) return false;
        String hl = "", pl = "", ql = "";
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            String host = uri.getHost();
            String path = uri.getPath();
            String query = uri.getQuery();
            hl = host == null ? "" : host.toLowerCase(java.util.Locale.ROOT);
            pl = path == null ? "" : path.toLowerCase(java.util.Locale.ROOT);
            ql = query == null ? "" : query.toLowerCase(java.util.Locale.ROOT);
        } catch (Throwable ignore) {}
        if (hl.isEmpty()) return false;
        if (isHostOrSub(hl, "googlevideo.com")
                || isHostOrSub(hl, "ytimg.com")
                || isHostOrSub(hl, "googleusercontent.com")
                || isHostOrSub(hl, "gstatic.com")) {
            return false;
        }
        if (isHostOrSub(hl, "doubleclick.net")
                || isHostOrSub(hl, "googlesyndication.com")
                || isHostOrSub(hl, "googleadservices.com")
                || isHostOrSub(hl, "2mdn.net")
                || isHostOrSub(hl, "googletagservices.com")
                || isHostOrSub(hl, "moatads.com")
                || isHostOrSub(hl, "imasdk.googleapis.com")
                || isHostOrSub(hl, "ads.youtube.com")
                || isHostOrSub(hl, "fcmatch.youtube.com")
                || isHostOrSub(hl, "amazon-adsystem.com")
                || hl.startsWith("googleads.") || hl.contains(".googleads.")
                || hl.startsWith("adservice.google.")
                || hl.startsWith("adsystem.") || hl.contains(".adsystem.")) {
            return true;
        }
        if (pl.startsWith("/pagead/") || pl.equals("/pagead")
                || pl.startsWith("/api/stats/ads")
                || pl.startsWith("/api/stats/atr")
                || pl.startsWith("/ptracking")
                || pl.startsWith("/get_midroll")
                || pl.startsWith("/youtubei/v1/ad_")
                || pl.startsWith("/youtubei/v1/log_event")
                || pl.contains("/youtubevideoanalytic.js")
                || pl.contains("/ga_dpc_youtube")) {
            return true;
        }
        if (isHostOrSub(hl, "youtube.com") || isHostOrSub(hl, "youtube-nocookie.com")) {
            return pl.contains("/get_midroll")
                    || pl.contains("/ad_break")
                    || pl.startsWith("/ad_status")
                    || ("&" + ql).contains("&adformat=");
        }
        return false;
    }

    /** Document-start core ad-scrubbing & background-play hooks (runs before inline YouTube boot scripts). */
    private static final String BANANA_CORE_JS =
        "(function(){"
        + "var __h=(location.hostname||'').toLowerCase(),__p=(location.pathname||'').toLowerCase();"
        + "if(__h.indexOf('accounts.google.')>-1||__h==='accounts.youtube.com'||__h==='myaccount.google.com'||__h==='apis.google.com'||__h==='gds.google.com'||__h==='ogs.google.com'||__h==='consent.google.com'||__h==='waa-pa.clients6.google.com'||__p.indexOf('/servicelogin')>-1||__p.indexOf('/accountchooser')>-1||__p.indexOf('/checkcookie')>-1||__p.indexOf('/setsid')>-1||__p.indexOf('/signin')>-1)return;"
        + "if(window.__stvBananaCore)return;"
        + "window.__stvBananaCore=true;"

        // 1. Background Play, CloseWatcher & prevent beforeunload dialogs (from Banana Browser YOUTUBE_EXTENSION_SCRIPT)
        + "if(document._addEventListener===undefined){"
        + "  document._addEventListener=document.addEventListener;"
        + "  document.addEventListener=function(e,n,t){"
        + "    if(e!=='visibilitychange'&&e!=='webkitvisibilitychange'){ return document._addEventListener.apply(this,arguments); }"
        + "  };"
        + "}"
        + "if(window._addEventListener===undefined){"
        + "  window._addEventListener=window.addEventListener;"
        + "  window.addEventListener=function(e,n,t){"
        + "    if(e==='beforeunload'||e==='visibilitychange'||e==='webkitvisibilitychange'){ return; }"
        + "    return window._addEventListener.apply(this,arguments);"
        + "  };"
        + "}"
        + "try{"
        + "  window.onbeforeunload=null;"
        + "  Object.defineProperty(window,'onbeforeunload',{configurable:true,get:function(){return null;},set:function(){}});"
        + "  Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return 'visible';}});"
        + "  Object.defineProperty(document,'hidden',{configurable:true,get:function(){return false;}});"
        + "}catch(x){}"
        + "try{"
        + "  if(typeof window.CloseWatcher==='function'&&!window.CloseWatcher.__stvWrap){"
        + "    var _OrigCW=window.CloseWatcher;"
        + "    window.CloseWatcher=function(){this.oncancel=null;this.onclose=null;var self=this;this._t=setTimeout(function(){try{if(self.onclose)self.onclose(new Event('close'));}catch(e){}},50);};"
        + "    window.CloseWatcher.prototype.requestClose=function(){try{clearTimeout(this._t);}catch(e){}};"
        + "    window.CloseWatcher.prototype.close=function(){try{clearTimeout(this._t);}catch(e){}};"
        + "    window.CloseWatcher.prototype.destroy=function(){try{clearTimeout(this._t);}catch(e){}};"
        + "    window.CloseWatcher.__stvWrap=1;"
        + "  }"
        + "}catch(x){}"

        // 2. fetch / Response / JSON.parse / XHR / ytplayer proxy: strip ad slots & breaks BEFORE playback starts
        + "var AD_KEYS=['adSlotRenderer','promotedSparklesWebRenderer','promotedVideoRenderer','displayAdRenderer','compactPromotedVideoRenderer','inFeedAdLayoutRenderer','statementBannerRenderer','brandVideoSingletonRenderer','brandVideoShelfRenderer','mealbarPromoRenderer','primetimePromoRenderer','bannerPromoRenderer','promotedSparklesTextSearchRenderer','feedNudgeRenderer','tvAdTileRenderer','adImpressionLoggingData','adLayoutMetadata','adClickCommand'];"
        + "function isAdItem(it,d){if(!it||typeof it!=='object'||(d||0)>7)return false;for(var i=0;i<AD_KEYS.length;i++){if(it[AD_KEYS[i]])return true;}if(it.style==='BADGE_STYLE_TYPE_AD'||it.isAd===true)return true;var c=it.richItemRenderer&&it.richItemRenderer.content;if(c&&isAdItem(c,(d||0)+1))return true;var s=it.richSectionRenderer&&it.richSectionRenderer.content;if(s&&(s.statementBannerRenderer||s.brandVideoShelfRenderer||s.mealbarPromoRenderer||s.adSlotRenderer))return true;return false;}"
        + "function stripFeed(o,d){if(!o||typeof o!=='object'||d>14)return;if(Array.isArray(o)){for(var i=o.length-1;i>=0;i--){if(isAdItem(o[i],0))o.splice(i,1);else stripFeed(o[i],d+1);}return;}for(var k in o){if(o.hasOwnProperty(k)&&o[k]&&typeof o[k]==='object')stripFeed(o[k],d+1);}}"
        + "function _scrubAdObj(o){"
        + "  if(!o||typeof o!=='object')return;"
        + "  if(Array.isArray(o)){for(var i=0;i<o.length;i++)_scrubAdObj(o[i]);return;}"
        + "  if(o.adPlacements)o.adPlacements=[];"
        + "  if(o.playerAds)o.playerAds=[];"
        + "  if(o.adSlots)o.adSlots=[];"
        + "  if(o.adBreaks)o.adBreaks=[];"
        + "  if(o.adBreakHeartbeatParams)delete o.adBreakHeartbeatParams;"
        + "  if(o.adBreakParams)delete o.adBreakParams;"
        + "  if(o.playerConfig&&o.playerConfig.ssapConfig)delete o.playerConfig.ssapConfig;"
        + "  if(o.overlay&&o.overlay.bottomSheetOverlayRenderer)delete o.overlay.bottomSheetOverlayRenderer;"
        + "  if(o.playerResponse)_scrubAdObj(o.playerResponse);"
        + "  if(o.watchNextResponse)_scrubAdObj(o.watchNextResponse);"
        + "  if(o.response)_scrubAdObj(o.response);"
        + "}"
        + "function cleanAds(data){"
        + "  try{if(Array.isArray(data)){for(var ai=0;ai<data.length;ai++)cleanAds(data[ai]);return data;}if(data&&typeof data==='object'&&(data.contents||data.onResponseReceivedActions||data.onResponseReceivedCommands||data.continuationContents))stripFeed(data,0);}catch(x){}"
        + "  try{"
        + "    if(data&&typeof data==='object'){"
        + "      _scrubAdObj(data);"
        + "      if(Array.isArray(data.entries)){"
        + "        data.entries=data.entries.filter(function(e){return !(e&&e.command&&e.command.reelWatchEndpoint&&e.command.reelWatchEndpoint.adClientParams&&e.command.reelWatchEndpoint.adClientParams.isAd);});"
        + "      }"
        + "    }"
        + "  }catch(x){}"
        + "  return data;"
        + "}"
        + "var _origP=JSON.parse;"
        + "function _hasAdMarker(t){return t&&(t.indexOf('adPlacements')>-1||t.indexOf('adSlots')>-1||t.indexOf('adBreaks')>-1||t.indexOf('\"playerAds\"')>-1||t.indexOf('adBreakHeartbeatParams')>-1||t.indexOf('adBreakParams')>-1||t.indexOf('adSlotRenderer')>-1||t.indexOf('ssapConfig')>-1||t.indexOf('bottomSheetOverlayRenderer')>-1);}"
        + "function _stripXssi(t){if(typeof t==='string'&&t.slice(0,4)===\")]}'\"){var nl=t.indexOf('\\n');if(nl>-1)return {p:t.slice(0,nl+1),b:t.slice(nl+1)};}return {p:'',b:t};}"
        + "function cleanPayloadText(txt){"
        + "  if(typeof txt!=='string'||!_hasAdMarker(txt))return txt;"
        + "  var sp=_stripXssi(txt),prefix=sp.p,body=sp.b;"
        + "  if(body.indexOf('\\n')>-1){"
        + "    var sep=body.indexOf('\\r\\n')>-1?'\\r\\n':'\\n';"
        + "    var lines=body.split(sep),changed=false;"
        + "    for(var i=0;i<lines.length;i++){"
        + "      var ln=lines[i]?lines[i].trim():'',ch0=ln?ln.charAt(0):'';"
        + "      if(ln&&(ch0==='{'||ch0==='[')&&_hasAdMarker(ln)){"
        + "        try{lines[i]=JSON.stringify(cleanAds(_origP(ln)));changed=true;}catch(e){}"
        + "      }"
        + "    }"
        + "    if(changed)return prefix+lines.join(sep);"
        + "  }"
        + "  try{return prefix+JSON.stringify(cleanAds(_origP(body)));}catch(e){}"
        + "  return txt;"
        + "}"
        + "try{ JSON.parse=function(s){ var r=_origP.apply(this,arguments); if(typeof s==='string'&&_hasAdMarker(s)) return cleanAds(r); return r; }; }catch(x){}"
        + "try{"
        + "  var _origJ=Response.prototype.json;"
        + "  Response.prototype.json=function(){ return _origJ.apply(this,arguments).then(cleanAds); };"
        + "  var _origT=Response.prototype.text;"
        + "  Response.prototype.text=function(){ return _origT.apply(this,arguments).then(cleanPayloadText); };"
        + "}catch(x){}"
        + "function _isYtApiUrl(u){return u&&(u.indexOf('/youtubei/v1/player')>-1||u.indexOf('/youtubei/v1/get_watch')>-1||u.indexOf('/youtubei/v1/next')>-1||u.indexOf('/youtubei/v1/browse')>-1||u.indexOf('/youtubei/v1/reel')>-1||u.indexOf('/youtubei/v1/search')>-1);}"
        + "function _isAdNetUrl(u){return u&&(u.indexOf('/pagead/')>-1||u.indexOf('/api/stats/ads')>-1||u.indexOf('/ptracking')>-1||u.indexOf('get_midroll')>-1||u.indexOf('ad_break')>-1||u.indexOf('/youtubei/v1/ad_')>-1);}"
        + "function _patchRes(res){"
        + "  if(!res||res.__stvPatched)return res;"
        + "  res.__stvPatched=1;"
        + "  var origText=res.text?res.text.bind(res):null;"
        + "  var origJson=res.json?res.json.bind(res):null;"
        + "  var origClone=res.clone?res.clone.bind(res):null;"
        + "  if(origClone){res.clone=function(){return _patchRes(origClone());};}"
        + "  if(origText){"
        + "    res.text=function(){return origText().then(cleanPayloadText);};"
        + "    res.json=function(){return origText().then(function(ct){var cl=cleanPayloadText(ct);return cleanAds(_origP(_stripXssi(cl).b));});};"
        + "  }else if(origJson){"
        + "    res.json=function(){return origJson().then(cleanAds);};"
        + "  }"
        + "  return res;"
        + "}"
        + "try{"
        + "  if(window.fetch){"
        + "    var _origFetch=window.fetch;"
        + "    var _cwCache=window.__stvCleanWatchCache||(window.__stvCleanWatchCache=new Map());"
        + "    function _findJsonObjRange(str,keyPat){"
        + "      var m=str.match(keyPat);if(!m)return null;"
        + "      var brace=str.indexOf('{',m.index);if(brace<0)return null;"
        + "      var dep=0,inStr=false,esc=false;"
        + "      for(var i=brace;i<str.length;i++){"
        + "        var ch=str[i];"
        + "        if(inStr){if(esc)esc=false;else if(ch==='\\\\')esc=true;else if(ch==='\"')inStr=false;}"
        + "        else{if(ch==='\"')inStr=true;else if(ch==='{')dep++;else if(ch==='}'){dep--;if(dep===0)return [brace,i+1];}}"
        + "      }"
        + "      return null;"
        + "    }"
        + "    function _getCleanWatch(vid){"
        + "      if(!vid)return Promise.resolve(null);"
        + "      if(_cwCache.has(vid))return Promise.resolve(_cwCache.get(vid));"
        + "      return _origFetch.call(window,'https://'+location.host+'/watch?v='+encodeURIComponent(vid),{credentials:'include'}).then(function(r){"
        + "        if(!r||!r.ok)return null;return r.text();"
        + "      }).then(function(html){"
        + "        if(!html)return null;"
        + "        var m=html.match(/>var\\s+ytInitialPlayerResponse\\s*=\\s*(\\{.+?\\});<\\/script>/);"
        + "        if(!m||!m[1])return null;"
        + "        var pr=_origP(m[1]);"
        + "        if(!pr||!pr.streamingData)return null;"
        + "        var val={sd:JSON.stringify(pr.streamingData),pc:pr.playerConfig?JSON.stringify(cleanAds(pr.playerConfig)):null};"
        + "        if(_cwCache.size>=30)_cwCache.delete(_cwCache.keys().next().value);"
        + "        _cwCache.set(vid,val);return val;"
        + "      }).catch(function(){return null;});"
        + "    }"
        + "    function _spliceCleanStream(res){"
        + "      if(!res||!res.ok||!res.body||typeof ReadableStream!=='function'||typeof TextDecoder!=='function'||typeof TextEncoder!=='function')return _patchRes(res);"
        + "      var reader=res.body.getReader(),dec=new TextDecoder('utf-8'),enc=new TextEncoder(),buf='';"
        + "      var st=new ReadableStream({"
        + "        start:function(ctrl){"
        + "          function step(){"
        + "            reader.read().then(function(it){"
        + "              if(it.done){"
        + "                var doneP=Promise.resolve(buf);"
        + "                if(buf.indexOf('adSlots')>-1){"
        + "                  var vm=buf.match(/\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{5,20})\"/)||(location.search.match(/[?&]v=([A-Za-z0-9_-]{5,20})/));"
        + "                  var vid=vm?vm[1]:'';"
        + "                  if(vid){"
        + "                    doneP=_getCleanWatch(vid).then(function(cw){"
        + "                      var s=buf;"
        + "                      if(cw&&cw.sd){var sr=_findJsonObjRange(s,/\"streamingData\"\\s*:\\s*\\{/);if(sr)s=s.slice(0,sr[0])+cw.sd+s.slice(sr[1]);}"
        + "                      if(cw&&cw.pc){var pr2=_findJsonObjRange(s,/\"playerConfig\"\\s*:\\s*\\{/);if(pr2)s=s.slice(0,pr2[0])+cw.pc+s.slice(pr2[1]);}"
        + "                      return cleanPayloadText(s);"
        + "                    });"
        + "                  }else{doneP=Promise.resolve(cleanPayloadText(buf));}"
        + "                }else{doneP=Promise.resolve(cleanPayloadText(buf));}"
        + "                return doneP.then(function(outTxt){ctrl.enqueue(enc.encode(outTxt));ctrl.close();});"
        + "              }"
        + "              buf+=dec.decode(it.value,{stream:true});"
        + "              step();"
        + "            }).catch(function(e){try{ctrl.error(e);}catch(ig){}});"
        + "          }"
        + "          step();"
        + "        },"
        + "        cancel:function(r){try{reader.cancel(r);}catch(e){}}"
        + "      });"
        + "      return _patchRes(new Response(st,{status:res.status,statusText:res.statusText,headers:res.headers}));"
        + "    }"
        + "    window.fetch=function(inp,init){"
        + "      var u=typeof inp==='string'?inp:(inp&&inp.url?inp.url:'');"
        + "      if(_isAdNetUrl(u)){return Promise.resolve(new Response('{}',{status:200,headers:{'Content-Type':'application/json'}}));}"
        + "      return _origFetch.apply(this,arguments).then(function(res){"
        + "        if(!res||!u)return res;"
        + "        if(u.indexOf('/youtubei/v1/get_watch')>-1){try{return _spliceCleanStream(res);}catch(e){}}"
        + "        return _isYtApiUrl(u)?_patchRes(res):res;"
        + "      });"
        + "    };"
        + "  }"
        + "}catch(x){}"
        + "try{"
        + "  var _xOpen=XMLHttpRequest.prototype.open;"
        + "  XMLHttpRequest.prototype.open=function(m,u){ this.__stvUrl=String(u||''); this.__stvCleanDone=false; return _xOpen.apply(this,arguments); };"
        + "  var _xSend=XMLHttpRequest.prototype.send;"
        + "  XMLHttpRequest.prototype.send=function(){"
        + "    var u=this.__stvUrl||'';"
        + "    if(_isAdNetUrl(u)){"
        + "      var self=this;"
        + "      setTimeout(function(){"
        + "        try{"
        + "          Object.defineProperty(self,'readyState',{configurable:true,get:function(){return 4;}});"
        + "          Object.defineProperty(self,'status',{configurable:true,get:function(){return 200;}});"
        + "          Object.defineProperty(self,'responseText',{configurable:true,get:function(){return '{}';}});"
        + "          Object.defineProperty(self,'response',{configurable:true,get:function(){return self.responseType==='json'?{}:'{}';}});"
        + "        }catch(e){}"
        + "        try{self.dispatchEvent(new Event('readystatechange'));}catch(e){}"
        + "        if(self.onreadystatechange)try{self.onreadystatechange();}catch(e){}"
        + "        try{self.dispatchEvent(new Event('load'));}catch(e){}"
        + "        if(self.onload)try{self.onload();}catch(e){}"
        + "        try{self.dispatchEvent(new Event('loadend'));}catch(e){}"
        + "        if(self.onloadend)try{self.onloadend();}catch(e){}"
        + "      },0);"
        + "      return;"
        + "    }"
        + "    if(!this.__stvHooked&&_isYtApiUrl(u)){"
        + "      this.__stvHooked=true;"
        + "      var xhr=this,rtDesc=Object.getOwnPropertyDescriptor(XMLHttpRequest.prototype,'responseText'),rsDesc=Object.getOwnPropertyDescriptor(XMLHttpRequest.prototype,'response');"
        + "      var wrapVal=function(raw,isStr){"
        + "        if(xhr.readyState!==4)return raw;"
        + "        try{"
        + "          if(!isStr&&(raw instanceof ArrayBuffer||raw instanceof Blob))return raw;"
        + "          if(isStr){if(xhr.__stvCachedTxt!==undefined)return xhr.__stvCachedTxt;var c=typeof raw==='string'?cleanPayloadText(raw):raw;xhr.__stvCachedTxt=c;return c;}"
        + "          if(xhr.__stvCachedRs!==undefined)return xhr.__stvCachedRs;"
        + "          var c2=(typeof raw==='string')?cleanPayloadText(raw):(raw&&typeof raw==='object'?cleanAds(raw):raw);"
        + "          xhr.__stvCachedRs=c2;return c2;"
        + "        }catch(e){}return raw;"
        + "      };"
        + "      if(rtDesc&&rtDesc.get){Object.defineProperty(xhr,'responseText',{configurable:true,get:function(){return wrapVal(rtDesc.get.call(xhr),true);}});}"
        + "      if(rsDesc&&rsDesc.get){Object.defineProperty(xhr,'response',{configurable:true,get:function(){return wrapVal(rsDesc.get.call(xhr),false);}});}"
        + "    }"
        + "    return _xSend.apply(this,arguments);"
        + "  };"
        + "}catch(x){}"
        + "try{"
        + "  var _ipr=window.ytInitialPlayerResponse;"
        + "  Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,get:function(){return _ipr;},set:function(v){_ipr=cleanAds(v);}});"
        + "  if(_ipr)_ipr=cleanAds(_ipr);"
        + "  var _ida=window.ytInitialData;"
        + "  Object.defineProperty(window,'ytInitialData',{configurable:true,get:function(){return _ida;},set:function(v){_ida=cleanAds(v);}});"
        + "  if(_ida)_ida=cleanAds(_ida);"
        + "  if(window.ytplayer&&window.ytplayer.config&&window.ytplayer.config.args){"
        + "    var yta=window.ytplayer.config.args;"
        + "    if(yta.player_response){"
        + "      if(typeof yta.player_response==='string')yta.player_response=cleanPayloadText(yta.player_response);"
        + "      else yta.player_response=cleanAds(yta.player_response);"
        + "    }"
        + "    if(yta.raw_player_response){"
        + "      if(typeof yta.raw_player_response==='string')yta.raw_player_response=cleanPayloadText(yta.raw_player_response);"
        + "      else yta.raw_player_response=cleanAds(yta.raw_player_response);"
        + "    }"
        + "  }"
        + "}catch(x){}"
        + "})();";

    /** Banana Browser AdBlock & Feed Cleanser & Fullscreen Video Engine */
    // NOTE: stvJsPart("") keeps this a RUNTIME concatenation. Without it javac folds the
    // whole engine+CSS into one constant and fails with "constant string too long" (>64KB).
    private static String stvJsPart(String s) { return s; }
    private static final String BANANA_ENGINE_JS =
        stvJsPart("") + BANANA_CORE_JS + "\n"
        + "(function(){"
        + "var __h=(location.hostname||'').toLowerCase(),__p=(location.pathname||'').toLowerCase();"
        + "if(__h.indexOf('accounts.google.')>-1||__h==='accounts.youtube.com'||__h==='myaccount.google.com'||__h==='apis.google.com'||__h==='gds.google.com'||__h==='ogs.google.com'||__h==='consent.google.com'||__h==='waa-pa.clients6.google.com'||__p.indexOf('/servicelogin')>-1||__p.indexOf('/accountchooser')>-1||__p.indexOf('/checkcookie')>-1||__p.indexOf('/setsid')>-1||__p.indexOf('/signin')>-1)return;"
        + "if(window.__stvBananaActive)return;"
        + "window.__stvBananaActive=true;"

        // 1b. Scroll detector for floating overlay (throttled >=350ms for 60fps touch fling)
        + "try{"
        + "  var _lastScT=0;"
        + "  var _onSc=function(){var now=Date.now();if(now-_lastScT>=350){_lastScT=now;try{if(window.BananaBridge&&window.BananaBridge.onPageScroll)window.BananaBridge.onPageScroll();}catch(e){}}};"
        + "  window.addEventListener('scroll',_onSc,{passive:true,capture:true});"
        + "  window.addEventListener('touchmove',_onSc,{passive:true,capture:true});"
        + "  window.addEventListener('wheel',_onSc,{passive:true,capture:true});"
        + "}catch(x){}"

        // 1c. Anti-mistap guard: a finger that is dragging the feed must never open a video.
        //     Feeds outrun the finger? No: only real taps (finger stays put <500ms) pass through.
        + "try{"
        + "  if(!window.__stvTapGuard){window.__stvTapGuard=1;"
        + "    var _tgX=0,_tgY=0,_tgMoved=0,_tgDown=0,_tgBlock=0;"
        + "    var _tgT=function(e){if(!e.touches||e.touches.length!==1)return;var t=e.touches[0];"
        + "      _tgX=t.clientX;_tgY=t.clientY;_tgMoved=0;_tgDown=Date.now();_tgBlock=0;};"
        + "    var _tgM=function(e){if(!e.touches||!e.touches.length)return;var t=e.touches[0];"
        + "      var dx=Math.abs(t.clientX-_tgX),dy=Math.abs(t.clientY-_tgY);"
        + "      if(dx>7||dy>7){_tgMoved=1;_tgBlock=1;}};"
        + "    var _tgE=function(){if(_tgMoved)_tgBlock=1;"
        + "      setTimeout(function(){_tgBlock=0;_tgMoved=0;},560);};"
        + "    var _tgC=function(e){if(!_tgBlock&&!(_tgDown&&Date.now()-_tgDown>560))return;"
        + "      var p=e.target;while(p&&p!==document&&p.nodeType===1){"
        + "        if(p.tagName==='A'||p.hasAttribute&&p.hasAttribute('href')){"
        + "          e.preventDefault();e.stopPropagation();"
        + "          if(e.stopImmediatePropagation)e.stopImmediatePropagation();return;}"
        + "        p=p.parentNode;}"
        + "      e.preventDefault();e.stopPropagation();"
        + "      if(e.stopImmediatePropagation)e.stopImmediatePropagation();};"
        + "    document.addEventListener('touchstart',_tgT,{passive:true,capture:true});"
        + "    document.addEventListener('touchmove',_tgM,{passive:true,capture:true});"
        + "    document.addEventListener('touchend',_tgE,{passive:true,capture:true});"
        + "    document.addEventListener('touchcancel',_tgE,{passive:true,capture:true});"
        + "    document.addEventListener('click',_tgC,true);"
        + "  }"
        + "}catch(x){}"

        // 1d. Owner 2026-12-11: native WebView scrolling is butter-smooth; an extra scrollTop boost fought it and caused visible
        //     jitter/tearing. Fling speed is handled by the WebView itself, so this block only keeps overscroll contained.
        + "try{"
        + "  document.documentElement.style.setProperty('overscroll-behavior','none');"
        + "}catch(x){}"

        // 1e. Owner 2026-12-11: thar-tharahat fix. Every periodic DOM job (logo fixer, ad sweep, meta
        //     cleaner, watch sync) is document-wide and used to run *during* the fling, stealing frames
        //     from the compositor. Now they all skip while a finger/scroll is live and run once when the
        //     surface goes idle (~140 ms after the last move), so scrolling stays 60/120 fps.
        + "try{"
        + "  window.__stvScrolling=false;"
        + "  window.__stvScrollIdle=function(){clearTimeout(window.__stvScrollTimer);window.__stvScrollTimer=setTimeout(function(){window.__stvScrolling=false;if(window.__stvOnScrollIdle){try{window.__stvOnScrollIdle();}catch(e){}}},140);};"
        + "  var _stvScrStart=function(){window.__stvScrolling=true;window.__stvScrollIdle();};"
        + "  document.addEventListener('touchstart',_stvScrStart,{passive:true,capture:true});"
        + "  document.addEventListener('touchmove',_stvScrStart,{passive:true,capture:true});"
        + "  window.addEventListener('scroll',_stvScrStart,{passive:true,capture:true});"
        + "  window.addEventListener('wheel',_stvScrStart,{passive:true,capture:true});"
        + "}catch(x){}"

        // 1f. Owner 2026-12-11: "halka touch me video khul jaata hai". During/just after a fling the
        //     WebView fires a synthetic click on whatever card is under the finger, so the feed jumps into
        //     a video while the owner only meant to stop the scroll. Track finger travel + last scroll and
        //     swallow that one click, only when it lands on a feed/watch link. Real taps still work.
        + "try{"
        + "  window.__stvTouchMoved=false;window.__stvLastScrollAt=0;window.__stvLastSwipeAt=0;var __stvTx=0,__stvTy=0;"
        + "  var _stvTouchStart=function(e){window.__stvTouchMoved=false;try{var t=e.touches&&e.touches[0];if(t){__stvTx=t.clientX;__stvTy=t.clientY;}}catch(x){}};"
        + "  var _stvTouchMove=function(e){try{var t=e.touches&&e.touches[0];if(t&&(Math.abs(t.clientX-__stvTx)>10||Math.abs(t.clientY-__stvTy)>10)){window.__stvTouchMoved=true;window.__stvLastSwipeAt=Date.now();}}catch(x){}};"
        + "  document.addEventListener('touchstart',_stvTouchStart,{passive:true,capture:true});"
        + "  document.addEventListener('touchmove',_stvTouchMove,{passive:true,capture:true});"
        + "  window.addEventListener('scroll',function(){window.__stvLastScrollAt=Date.now();},{passive:true,capture:true});"
        + "  document.addEventListener('click',function(e){try{"
        + "    var now=Date.now();"
        + "    var recent=((now-(window.__stvLastScrollAt||0))<600)||((now-(window.__stvLastSwipeAt||0))<600);"
        + "    var moved=window.__stvTouchMoved;"
        + "    if(!recent&&!moved)return;"
        + "    var t=e.target;"
        + "    if(!t||!t.closest)return;"
        + "    var card=t.closest('a[href*=\"/watch\"],a[href*=\"/shorts\"],ytm-video-with-context-renderer,ytm-rich-item-renderer,ytm-compact-video-renderer,ytm-media-item,ytm-grid-video-renderer');"
        + "    if(card){e.preventDefault();e.stopPropagation();if(e.stopImmediatePropagation)e.stopImmediatePropagation();}"
        + "  }catch(x){}},true);"
        + "}catch(x){}"

        // 3. Hide all Shorts, Community posts, Sponsored banners, Watch Page Clutter (only on m.youtube.com, never on music.youtube.com)
        + "window.__stvAddCss=function(){try{"
        + "  var __hn=(location.hostname||'').toLowerCase(),__hp=(location.pathname||'').toLowerCase();"
        + "  if(__hn.indexOf('accounts.google.')>-1||__hn==='accounts.youtube.com'||__hn==='myaccount.google.com'||__hn==='apis.google.com'||__hn==='gds.google.com'||__hn==='ogs.google.com'||__hn==='consent.google.com'||__hp.indexOf('/servicelogin')>-1||__hp.indexOf('/accountchooser')>-1||__hp.indexOf('/signin')>-1)return;"
        + "  if(document.body && !window.__stvDpadActive){document.body.classList.add('stv-touch');}"
        + "  if(location.hostname.indexOf('music.youtube.com')>-1){"
        + "    var old=document.getElementById('__stv_clean_css');if(old)old.remove();"
        + "    if(!document.getElementById('__stv_music_css')){"
        + "      var ms=document.createElement('style');ms.id='__stv_music_css';"
        + "      var mns=document.querySelector('style[nonce],script[nonce]');if(mns&&mns.nonce)ms.nonce=mns.nonce;"
        + "      ms.textContent='"
        + "        ytmusic-mealbar-promo-renderer,ytmusic-statement-banner-renderer,"
        + "        ytmusic-nav-bar [aria-label*=\"Open App\" i],ytmusic-nav-bar [aria-label*=\"Get App\" i],"
        + "        ytmusic-pivot-bar-renderer [aria-label*=\"Open App\" i],ytmusic-pivot-bar-renderer [aria-label*=\"Get App\" i],"
        + "        ytmusic-mealbar-promo-renderer [aria-label*=\"Open App\" i],ytmusic-mealbar-promo-renderer [aria-label*=\"Get App\" i],"
        + "        ytmusic-upsell-dialog-renderer,.ytmusic-upsell-dialog-renderer,ytmusic-open-app-button,ytm-open-app-button,"
        + "        ytmusic-nav-bar a[href*=\"intent://\"],ytmusic-nav-bar a[href*=\"play.google.com\"],ytmusic-nav-bar button[aria-label*=\"Open\" i],ytmusic-nav-bar [aria-label*=\"YouTube Music\" i],"
        + "        ytmusic-popup-container:has(a[href*=\"intent://\"],a[href*=\"play.google.com\"],[aria-label*=\"Open App\" i],[aria-label*=\"Get App\" i]),"
        + "        tp-yt-paper-dialog:has(a[href*=\"intent://\"],a[href*=\"play.google.com\"],[aria-label*=\"Open App\" i],[aria-label*=\"Get App\" i]),"
        + "        ytmusic-ads-engagement-panel-content-renderer,[is-ads],.ytp-ad-module,.video-ads,"
        + "        .ytp-ad-player-overlay,.ytp-ad-overlay-container,"
        + "        body:not(.stv-dpad) #stv-ring,body:not(.stv-dpad) #stv-gring{display:none!important;}"
        + "        ytmusic-guide-entry-renderer:has(a[href*=\"intent://\"],a[href*=\"play.google.com\"],[aria-label*=\"Open App\" i],[aria-label*=\"Get App\" i]){display:none!important;}"
        + "        html,body{overscroll-behavior-y:none!important;overscroll-behavior-x:none!important;scrollbar-width:none!important;-webkit-tap-highlight-color:transparent!important;-webkit-touch-callout:none!important;}"
        + "        body,ytmusic-app,ytmusic-browse-response{padding-bottom:84px!important;}"
        + "        ytmusic-nav-bar{backdrop-filter:blur(16px)!important;-webkit-backdrop-filter:blur(16px)!important;background:rgba(15,15,15,0.42)!important;}"
        + "        ytmusic-responsive-list-item-renderer yt-img-shadow,ytmusic-two-row-item-renderer .image-wrapper{border-radius:14px!important;overflow:hidden!important;}"
        + "        ytmusic-responsive-list-item-renderer:active,ytmusic-two-row-item-renderer:active{transform:scale(0.985)!important;transition:transform 0.1s ease-out!important;}"
        + "        ::-webkit-scrollbar{display:none!important;width:0!important;height:0!important;}"
        + "        *:not(input):not(textarea):not([contenteditable]){-webkit-user-select:none!important;user-select:none!important;}"
        + "      ';"
        + "      (document.head||document.documentElement).appendChild(ms);"
        + "    }"
        + "    return;"
        + "  }"
        + "  var s=document.getElementById('__stv_clean_css');"
        + "  var _ns=document.querySelector('style[nonce],script[nonce]');"
        + "  if(s&&!s.nonce&&_ns&&_ns.nonce){s.remove();s=null;}"
        + "  if(!s){"
        + "    s=document.createElement('style');"
        + "    s.id='__stv_clean_css';"
        + "    var ns=document.querySelector('style[nonce],script[nonce]');if(ns&&ns.nonce)s.nonce=ns.nonce;"
        + "    s.textContent='"
        + "      ytm-reel-shelf-renderer,"
        + "      ytm-shorts-lockup-view-model,"
        + "      ytm-shorts-lockup-view-model-v2,"
        + "      [is-shorts],"
        + "      ytm-pivot-bar-renderer,"
        + "      ytm-pivot-bar-item-renderer:nth-child(2),"
        + "      ytm-topbar-menu-button-renderer,"
        + "      ytm-app-upsell-renderer,"
        + "      ytm-backstage-post-thread-renderer,"
        + "      ytm-post-renderer,"
        + "      ytm-community-post-renderer,"
        + "      ytd-display-ad-renderer,"
        + "      ytm-promoted-sparkles-web-renderer,"
        + "      ytm-companion-slot,"
        + "      ytm-ad-slot-renderer,"
        + "      ytm-in-feed-ad-layout-renderer,"
        + "      ad-slot-renderer,"
        + "      ytm-promoted-video-renderer,"
        + "      ytm-statement-banner-renderer,"
        + "      .ytp-ad-module,"
        + "      .video-ads,"
        + "      ytm-brand-video-singleton-renderer,"
        + "      ytm-mealbar-promo-renderer,"
        + "      ytm-banner-promo-renderer,"
        + "      ytm-feed-nudge-renderer,"
        + "      ytm-open-app-button,"
        + "      .open-app-button,"
        + "      .app-upsell,"
        + "      a[href*=\"intent://\"],"
        + "      a[href*=\"play.google.com/store/apps\"],"
        + "      ytm-mobile-topbar-renderer [aria-label*=\"Open App\" i],"
        + "      ytm-mobile-topbar-renderer [aria-label*=\"Get App\" i],"
        + "      ytm-mobile-topbar-renderer [aria-label*=\"Open in YouTube\" i],"
        + "      ytm-mobile-topbar-renderer [aria-label*=\"Get YouTube\" i],"
        + "      ytm-pivot-bar-renderer [aria-label*=\"Open App\" i],"
        + "      ytm-pivot-bar-renderer [aria-label*=\"Get App\" i],"
        + "      ytm-app-upsell-renderer [aria-label*=\"Open\" i],"
        + "      ytm-mealbar-promo-renderer [aria-label*=\"Open\" i],"
        + "      ytm-mealbar-promo-renderer [aria-label*=\"Get\" i],"
        + "      ytm-banner-promo-renderer [aria-label*=\"Open\" i],"
        + "      ytm-banner-promo-renderer [aria-label*=\"Get\" i],"
        + "      ytm-bottom-sheet-renderer [aria-label*=\"Open App\" i],"
        + "      ytm-bottom-sheet-renderer [aria-label*=\"Get App\" i],"
        + "      ytm-bottom-sheet-renderer [aria-label*=\"Open in YouTube\" i],"
        + "      ytm-rich-section-renderer:empty,"
        + "      ytm-item-section-renderer:empty,"
        + "      grid-shelf-renderer:empty,"
        + "      .ytm-badge-ad{display:none!important;visibility:hidden!important;height:0!important;margin:0!important;padding:0!important;pointer-events:none!important;}"
        + "      ytm-rich-section-renderer:has(ytm-reel-shelf-renderer,ytm-shorts-lockup-view-model,ytm-shorts-lockup-view-model-v2,[is-shorts]):not(:has(a[href*=\"/watch?v=\"])),"
        + "      grid-shelf-renderer:has(ytm-reel-shelf-renderer,ytm-shorts-lockup-view-model,ytm-shorts-lockup-view-model-v2,[is-shorts]):not(:has(a[href*=\"/watch?v=\"])),"
        + "      ytm-rich-item-renderer:has(> ytm-shorts-lockup-view-model,> ytm-shorts-lockup-view-model-v2,a[href*=\"/shorts/\"]),"
        + "      ytm-rich-item-renderer:has(ytm-ad-slot-renderer,ytm-in-feed-ad-layout-renderer,ad-slot-renderer,ytm-promoted-sparkles-web-renderer,[is-ads],.ytm-badge-ad),"
        + "      ytm-bottom-sheet-renderer:has(a[href*=\"intent://\"],a[href*=\"play.google.com/store/apps\"],[aria-label*=\"Open App\" i],[aria-label*=\"Get App\" i]){display:none!important;visibility:hidden!important;height:0!important;margin:0!important;padding:0!important;pointer-events:none!important;}"
        + "      ytm-pivot-bar-renderer,body.watch-active ytm-pivot-bar-renderer{display:none!important;visibility:hidden!important;height:0!important;max-height:0!important;overflow:hidden!important;opacity:0!important;pointer-events:none!important;}"
        + "      html,body{overscroll-behavior-y:none!important;overscroll-behavior-x:none!important;scrollbar-width:none!important;scroll-behavior:auto!important;-webkit-overflow-scrolling:auto!important;-webkit-tap-highlight-color:transparent!important;-webkit-touch-callout:none!important;}"
        + "      ::-webkit-scrollbar{display:none!important;width:0!important;height:0!important;}"
        + "      html:not(.stv-watch),body:not(.watch-active),body:not(.watch-active) ytm-app,body:not(.watch-active) ytm-browse,body:not(.watch-active) ytm-search,body:not(.watch-active) #app,body:not(.watch-active) ytm-feed-filter-chip-bar-renderer,body:not(.watch-active) .page-container,body:not(.watch-active) ytm-section-list-renderer,body:not(.watch-active) ytm-rich-grid-renderer{background:transparent!important;background-color:transparent!important;}"
        + "      html.stv-watch,html.stv-watch body,html.stv-watch ytm-app,html.stv-watch ytm-watch,html.stv-watch #app,html.stv-watch .page-container{background:#000!important;background-color:#000!important;}"
        + "      *:not(input):not(textarea):not([contenteditable]){-webkit-user-select:none!important;user-select:none!important;}"
        + "      body{padding-bottom:84px!important;}"
        + "      ytm-app{padding-bottom:84px!important;margin-bottom:0!important;}"
        + "      ytm-mobile-topbar-renderer{backdrop-filter:none!important;-webkit-backdrop-filter:none!important;background:rgba(10,10,10,0.88)!important;}"
        + "      ytm-home-logo svg:not(.stv-yt-mark),ytm-topbar-logo-renderer svg:not(.stv-yt-mark),ytm-home-logo yt-icon,ytm-topbar-logo-renderer yt-icon,ytm-home-logo c3-icon,ytm-topbar-logo-renderer c3-icon,ytm-home-logo img:not(.stv-yt-img),ytm-topbar-logo-renderer img:not(.stv-yt-img),#home-icon svg:not(.stv-yt-mark),#home-icon yt-icon,#home-icon c3-icon{display:none!important;}"
        + "      ytm-home-logo,ytm-topbar-logo-renderer,#home-icon,ytm-home-logo a,ytm-topbar-logo-renderer a{display:inline-flex!important;align-items:center!important;gap:6px!important;width:auto!important;min-width:0!important;max-width:none!important;overflow:visible!important;}"
        + "      ytm-feed-filter-chip-bar-renderer,.chip-bar-container{background:rgba(10,10,10,0.78)!important;backdrop-filter:none!important;-webkit-backdrop-filter:none!important;}"
        + "      ytm-thumbnail-cover,ytm-compact-video-renderer ytm-thumbnail,ytm-video-with-context-renderer .media-item-thumbnail-container,.ytm-thumbnail-container img{border-radius:14px!important;overflow:hidden!important;}"
+ "      html{width:100%!important;max-width:100vw!important;margin:0!important;padding:0!important;overflow-x:hidden!important;overflow-y:auto!important;}"
+ "      body{width:100%!important;max-width:100vw!important;margin:0!important;padding-left:0!important;padding-right:0!important;box-sizing:border-box!important;height:auto!important;min-height:100%!important;overflow:visible!important;}"
+ "      html body ytm-app,html body ytm-app#app,html body .page-container,html body ytm-browse,html body ytm-tab-renderer,html body ytm-single-column-browse-results-renderer,html body ytm-section-list-renderer{width:100%!important;max-width:100%!important;margin-left:0!important;margin-right:0!important;padding-left:0!important;padding-right:0!important;box-sizing:border-box!important;}"
+ "      html body ytm-rich-grid-renderer{display:block!important;width:100%!important;max-width:100%!important;margin:0!important;padding:0 12px!important;box-sizing:border-box!important;height:auto!important;max-height:none!important;overflow:visible!important;}"
+ "      html body ytm-rich-grid-renderer .rich-grid-renderer-contents,html body ytm-rich-grid-renderer #contents,html body ytm-search ytm-item-section-renderer>#contents,html body ytm-grid-renderer>#items,html body ytm-item-section-renderer:has(>ytm-video-with-context-renderer,>ytm-compact-video-renderer){display:grid!important;grid-template-columns:repeat(4,minmax(0,1fr))!important;column-gap:12px!important;row-gap:16px!important;width:100%!important;max-width:100%!important;margin:0!important;padding:0 12px!important;box-sizing:border-box!important;justify-items:stretch!important;align-items:start!important;}"
+ "      html body ytm-rich-grid-renderer .rich-grid-renderer-contents,html body ytm-rich-grid-renderer #contents{padding:0!important;}"
+ "      html body ytm-rich-item-renderer,html body ytm-video-with-context-renderer,html body ytm-compact-video-renderer{display:block!important;width:100%!important;min-width:0!important;max-width:100%!important;height:auto!important;margin:0!important;padding:0!important;box-sizing:border-box!important;justify-self:stretch!important;}"
+ "      html body ytm-rich-item-renderer yt-lockup-view-model,html body ytm-rich-item-renderer .ytLockupViewModelWrapper,html body ytm-rich-item-renderer .ytLockupViewModelHost,html body ytm-video-with-context-renderer ytm-media-item,html body ytm-compact-video-renderer ytm-media-item{display:block!important;width:100%!important;min-width:0!important;max-width:100%!important;height:auto!important;min-height:0!important;max-height:none!important;margin:0!important;padding:0!important;}"
+ "      html body a.ytLockupViewModelContentImage,html body .ytLockupViewModelContentImage,html body ytm-video-with-context-renderer .media-item-thumbnail-container,html body ytm-compact-video-renderer .media-item-thumbnail-container,html body ytm-video-with-context-renderer .video-thumbnail-container-large,html body ytm-compact-video-renderer .video-thumbnail-container-large{display:block!important;position:relative!important;width:100%!important;min-width:0!important;max-width:100%!important;height:auto!important;max-height:none!important;aspect-ratio:16/9!important;overflow:hidden!important;border-radius:14px!important;margin:0!important;padding:0!important;background:transparent!important;}"
+ "      html body a.ytLockupViewModelContentImage yt-collection-thumbnail-view-model,html body a.ytLockupViewModelContentImage yt-thumbnail-view-model,html body a.ytLockupViewModelContentImage .ytCollectionThumbnailViewModelHost,html body a.ytLockupViewModelContentImage .ytThumbnailViewModelHost{position:absolute!important;inset:0!important;display:block!important;width:100%!important;min-width:0!important;max-width:100%!important;min-height:0!important;height:100%!important;max-height:100%!important;overflow:hidden!important;border-radius:14px!important;transform:none!important;padding:0!important;border:0!important;box-sizing:border-box!important;}"
+ "      html body a.ytLockupViewModelContentImage .ytThumbnailViewModelImage,html body a.ytLockupViewModelContentImage .ytThumbnailViewModelImageHost{position:absolute!important;inset:0!important;display:block!important;width:100%!important;min-width:0!important;max-width:100%!important;min-height:0!important;height:100%!important;max-height:100%!important;overflow:hidden!important;transform:none!important;translate:none!important;margin:0!important;padding:0!important;border:0!important;}"
+ "      html body a.ytLockupViewModelContentImage .ytThumbnailViewModelImage img,html body a.ytLockupViewModelContentImage yt-thumbnail-view-model img,html body a.ytLockupViewModelContentImage yt-collection-thumbnail-view-model img,html body ytm-video-with-context-renderer .media-item-thumbnail-container img,html body ytm-compact-video-renderer .media-item-thumbnail-container img,html body ytm-video-with-context-renderer .video-thumbnail-container-large img{position:absolute!important;inset:0!important;display:block!important;width:100%!important;min-width:0!important;max-width:100%!important;min-height:0!important;height:100%!important;max-height:100%!important;object-fit:cover!important;object-position:50% 50%!important;transform:none!important;margin:0!important;padding:0!important;border:0!important;border-radius:0!important;}"
+ "      html body a.ytLockupViewModelContentImage img,html body a.ytLockupViewModelContentImage yt-image,html body a.ytLockupViewModelContentImage yt-img-shadow{opacity:1!important;visibility:visible!important;content-visibility:visible!important;display:block!important;}"
+ "      .ytCollectionsStackCollectionStack1,.ytCollectionsStackCollectionStack2{display:none!important;}"
+ "      ytm-rich-item-renderer ytm-menu-renderer,ytm-video-with-context-renderer ytm-menu-renderer,ytm-compact-video-renderer ytm-menu-renderer,ytm-rich-item-renderer .ytLockupMetadataViewModelMenuButton,ytm-video-with-context-renderer .ytLockupMetadataViewModelMenuButton,ytm-compact-video-renderer .ytLockupMetadataViewModelMenuButton,ytm-rich-item-renderer button[aria-label*=\"Action menu\" i],ytm-video-with-context-renderer button[aria-label*=\"Action menu\" i],ytm-compact-video-renderer button[aria-label*=\"Action menu\" i]{display:none!important;visibility:hidden!important;width:0!important;height:0!important;overflow:hidden!important;}"
+ "      ytm-rich-item-renderer .ytContentMetadataViewModelMetadataText:not(:last-of-type),ytm-video-with-context-renderer .ytContentMetadataViewModelMetadataText:not(:last-of-type),ytm-compact-video-renderer .ytContentMetadataViewModelMetadataText:not(:last-of-type),ytm-rich-item-renderer .ytContentMetadataViewModelDelimiter,ytm-video-with-context-renderer .ytContentMetadataViewModelDelimiter,ytm-compact-video-renderer .ytContentMetadataViewModelDelimiter{display:none!important;visibility:hidden!important;}"
+ "      ytm-rich-item-renderer .ytContentMetadataViewModelMetadataRow,ytm-video-with-context-renderer .ytContentMetadataViewModelMetadataRow,ytm-compact-video-renderer .ytContentMetadataViewModelMetadataRow{display:block!important;padding:2px 2px 0 2px!important;}"
+ "      ytm-rich-item-renderer .ytContentMetadataViewModelMetadataText:last-of-type,ytm-video-with-context-renderer .ytContentMetadataViewModelMetadataText:last-of-type,ytm-compact-video-renderer .ytContentMetadataViewModelMetadataText:last-of-type{color:#AAAAAA!important;font-size:10px!important;line-height:1.2!important;white-space:nowrap!important;}"
+ "      ytm-rich-item-renderer:has(yt-collection-thumbnail-view-model) .ytContentMetadataViewModelMetadataRow{display:none!important;}"
+ "      ytm-empty-state-renderer,ytm-empty-state-renderer h1,ytm-empty-state-renderer h2,ytm-empty-state-renderer h3,ytm-empty-state-renderer .message,ytm-empty-state-renderer .description,ytm-empty-state-renderer yt-formatted-string{display:block!important;visibility:visible!important;height:auto!important;max-height:none!important;opacity:1!important;white-space:normal!important;overflow:visible!important;}"
+ "      ytm-rich-item-renderer yt-avatar-view-model,ytm-rich-item-renderer ytm-channel-avatar-renderer,ytm-rich-item-renderer .ytAvatarViewModelHost,ytm-rich-item-renderer .ytLockupMetadataViewModelAvatar,ytm-video-with-context-renderer .details .channel-thumbnail,ytm-video-with-context-renderer ytm-channel-thumbnail-with-link-renderer{display:none!important;}"
+ "      ytm-rich-item-renderer h3,ytm-video-with-context-renderer h3,ytm-compact-video-renderer h3,ytm-rich-item-renderer ytm-video-title,ytm-video-with-context-renderer ytm-video-title,ytm-compact-video-renderer ytm-video-title,ytm-rich-item-renderer .video-title,ytm-video-with-context-renderer .video-title,ytm-compact-video-renderer .video-title,ytm-rich-item-renderer .description,ytm-video-with-context-renderer .description,ytm-compact-video-renderer .description{display:none!important;visibility:hidden!important;height:0!important;margin:0!important;padding:0!important;overflow:hidden!important;}"
+ "      ytm-rich-item-renderer ytm-video-view-count-renderer,ytm-video-with-context-renderer ytm-video-view-count-renderer,ytm-compact-video-renderer ytm-video-view-count-renderer,ytm-video-meta-block .view-count,ytm-video-meta-block .view-count-text,ytm-video-meta-block .metadata-line>:not(:has(ytm-publish-time-renderer)),ytm-rich-item-renderer ytm-channel-name,ytm-video-with-context-renderer ytm-channel-name,ytm-compact-video-renderer ytm-channel-name,ytm-video-meta-block .channel-name,ytm-video-meta-block .channel-title{display:none!important;visibility:hidden!important;height:0!important;margin:0!important;padding:0!important;overflow:hidden!important;}"
+ "      ytm-rich-item-renderer ytm-publish-time-renderer,ytm-video-with-context-renderer ytm-publish-time-renderer,ytm-compact-video-renderer ytm-publish-time-renderer{color:#AAAAAA!important;font-size:10px!important;line-height:1.2!important;white-space:nowrap!important;display:block!important;visibility:visible!important;}"
+ "      html{width:100%!important;height:100%!important;overflow-x:hidden!important;overflow-y:auto!important;}"
+ "      body{width:100%!important;height:auto!important;min-height:100%!important;overflow:visible!important;}"
+ "      ytm-browse,ytm-app{width:100%!important;height:auto!important;min-height:100%!important;overflow:visible!important;}"
        + "      .ytp-ad-player-overlay,.ytp-ad-module,.video-ads,.ytp-ad-overlay-container{display:none!important;}"
        + "      body.watch-active{padding:0!important;margin:0!important;overflow:hidden!important;background:#000!important;background-color:#000!important;}"
        + "      body.watch-active ytm-app,body.watch-active #app,body.watch-active ytm-watch,body.watch-active .page-container{padding:0!important;margin:0!important;overflow:visible!important;transform:none!important;contain:none!important;filter:none!important;clip-path:none!important;-webkit-clip-path:none!important;}"
        + "      body.watch-active .player-size{position:static!important;width:100vw!important;height:100vh!important;padding:0!important;margin:0!important;transform:none!important;overflow:visible!important;}"
        + "      body.watch-active ytm-mobile-topbar-renderer,"
        + "      body.watch-active ytm-pivot-bar-renderer,"
        + "      body.watch-active ytm-browse,"
        + "      body.watch-active ytm-search,"
        + "      body.watch-active .watch-player-placeholder,"
        + "      body.watch-active #placeholder-player,"
        + "      body.watch-active ytm-player-placeholder,"
        + "      body.watch-active #player-cinematics-container:not(:has(video,#movie_player)),"
        + "      body.watch-active ytm-cinematic-container-renderer:not(:has(video,#movie_player)),"
        + "      body.watch-active #cinematics:not(:has(video,#movie_player)),"
        + "      body.watch-active #watch-below-the-player,"
        + "      body.watch-active ytm-single-column-watch-next-results-renderer,"
        + "      body.watch-active .watch-below-the-player,"
        + "      body.watch-active ytm-item-section-renderer,"
        + "      body.watch-active ytm-comments-entry-point-header-renderer,"
        + "      body.watch-active ytm-engagement-panel,"
        + "      body.watch-active .related-items,"
        + "      body.watch-active .ytp-chrome-top,"
        + "      body.watch-active .ytp-chrome-bottom,"
        + "      body.watch-active .ytp-gradient-top,"
        + "      body.watch-active .ytp-gradient-bottom,"
        + "      body.watch-active .ytp-progress-bar-container,"
        + "      body.watch-active .ytp-spinner,"
        + "      body.watch-active .ytp-bezel,"
        + "      body.watch-active .ytp-bezel-text-wrapper,"
        + "      body.watch-active .ytp-ce-element,"
        + "      body.watch-active .ytp-endscreen-content,"
        + "      body.watch-active .ytp-autonav-endscreen-upnext-container,"
        + "      body.watch-active .ytp-upnext,"
        + "      body.watch-active .ytp-suggestion-set,"
        + "      body.watch-active .ytm-autonav-endscreen-upnext-container,"
        + "      body.watch-active .ytp-pause-overlay,"
        + "      body.watch-active .ytp-watermark,"
        + "      body.watch-active .iv-branding,"
        + "      body.watch-active .branding-img,"
        + "      body.watch-active .branding-img-container,"
        + "      body.watch-active .annotation,"
        + "      body.watch-active .ytp-impression-link,"
        + "      body.watch-active .ytp-paid-content-overlay,"
        + "      body.watch-active .ytp-mobile-controls,"
        + "      body.watch-active .ytp-cued-thumbnail-overlay,"
        + "      body.watch-active ytm-autonav-bar,"
        + "      body.watch-active .ytm-autonav-bar,"
        + "      body.watch-active .ytm-paid-content-overlay,"
        + "      body.watch-active .ytm-video-quality-overlay-renderer,"
        + "      body.watch-active #player-control-overlay,"
        + "      body.watch-active #player-control-container,"
        + "      body.watch-active [id*=\"player-control\"],"
        + "      body.watch-active ytm-player-controls-background,"
        + "      body.watch-active .player-controls-wrapper,"
        + "      body.watch-active ytm-custom-control,"
        + "      body.watch-active .ytm-custom-control,"
        + "      body.watch-active ytm-player-controls,"
        + "      body.watch-active ytm-player-controls-overlay,"
        + "      body.watch-active ytm-player-controls-renderer,"
        + "      body.watch-active ytm-player-overlay-renderer,"
        + "      body.watch-active .ytp-large-play-button,"
        + "      body.watch-active .ytp-thumbnail-overlay,"
        + "      body:not(.watch-active) ytm-inline-player-renderer ytm-player-controls,"
        + "      body:not(.watch-active) ytm-inline-player-renderer .ytp-chrome-bottom,"
        + "      body:not(.watch-active) ytm-inline-player-renderer .ytp-chrome-top,"
        + "      body.watch-active .player-controls-top,"
        + "      body.watch-active .player-controls-middle,"
        + "      body.watch-active .player-controls-bottom,"
        + "      body.watch-active .player-controls-content,"
        + "      body.watch-active .player-controls-background,"
        + "      body.watch-active .player-controls-background-container,"
        + "      body.watch-active .player-controls-pb,"
        + "      body.watch-active ytm-progress-bar,"
        + "      body.watch-active .ytm-progress-bar,"
        + "      body.watch-active .progress-bar-line,"
        + "      body.watch-active .progress-bar-background,"
        + "      body.watch-active .progress-bar-playhead,"
        + "      body.watch-active .time-display,"
        + "      body.watch-active .fullscreen-icon,"
        + "      body.watch-active .html5-video-player>*:not(.html5-video-container):not(.ytp-caption-window-container):not(.caption-window),"
        + "      video::-webkit-media-controls,"
        + "      video::-webkit-media-controls-enclosure,"
        + "      body.watch-active #stv-ring,"
        + "      body.watch-active #stv-gring,"
        + "      body.stv-touch #stv-ring,"
        + "      body.stv-touch #stv-gring,"
        + "      body:not(.stv-dpad) #stv-ring,"
        + "      body:not(.stv-dpad) #stv-gring,"
        + "      #stv-gring,"
        + "      body.watch-active #__stv_nav_box{display:none!important;visibility:hidden!important;opacity:0!important;width:0!important;height:0!important;pointer-events:none!important;}"
        + "      body.watch-active .page-container:not(:has(#movie_player,video)),body.watch-active ytm-watch:not(:has(#movie_player,video)){display:none!important;visibility:hidden!important;pointer-events:none!important;}"
        + "      tp-yt-paper-spinner,tp-yt-paper-spinner-lite,.c3-material-spinner,ytm-pull-to-refresh-spinner,ytm-fab-renderer,.ytm-fab{opacity:0!important;pointer-events:none!important;}"
        + "      ytm-continuation-item-renderer{display:block!important;min-height:48px!important;height:48px!important;opacity:0.01!important;pointer-events:none!important;}"
        + "      ytm-continuation-item-renderer .spinner,ytm-continuation-item-renderer tp-yt-paper-spinner-lite{display:block!important;min-height:24px!important;opacity:0.01!important;pointer-events:none!important;}"
        + "      body.watch-active #player-container-id,"
        + "      body.watch-active .player-container,"
        + "      body.watch-active #player,"
        + "      body.watch-active ytm-player,"
        + "      body.watch-active #movie_player,"
        + "      body.watch-active .html5-video-player{position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;min-width:100vw!important;min-height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;transform:none!important;contain:none!important;overflow:hidden!important;z-index:2147483640!important;background:#000!important;background-color:#000!important;}"
        + "      body.watch-active .html5-video-container{position:relative!important;top:0!important;left:0!important;width:100%!important;height:100%!important;margin:0!important;padding:0!important;transform:none!important;overflow:hidden!important;background:#000!important;background-color:#000!important;}"
        + "      body.watch-active #movie_player video,body.watch-active .html5-video-player video,body.watch-active video.html5-main-video,body.watch-active video{position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;min-width:100vw!important;min-height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;object-fit:var(--stv-fit,cover)!important;transform:scale(var(--stvz,1))!important;transform-origin:center center!important;background:#000!important;background-color:#000!important;}"
        + "      body.watch-active.stv-video-ready #movie_player,body.watch-active.stv-video-ready .html5-video-container{background:#000!important;background-color:#000!important;}"
        + "      body.watch-active:not(.stv-video-ready) video{opacity:0!important;visibility:hidden!important;}"
        + "      body.watch-active .ytp-caption-window-container,body.watch-active .caption-window{z-index:2147483643!important;pointer-events:none!important;}"
        + "    ';"
        + "    (document.head||document.documentElement).appendChild(s);"
        + "  }"
        + "}catch(e){}};window.__stvAddCss();"
+ "(function(){if(window.__stvFeedMetaCleaner)return;window.__stvFeedMetaCleaner=true;var queued=false;var clean=function(muts){if(window.__stvScrolling){window.__stvMetaDirty=1;return;}if(muts){var hasAdd=false;for(var k=0;k<muts.length;k++){if(muts[k].addedNodes&&muts[k].addedNodes.length){hasAdd=true;break;}}if(!hasAdd)return;}if(queued)return;queued=true;requestAnimationFrame(function(){queued=false;var cards=document.querySelectorAll('ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer');var age=/^(?:\\d+(?:\\.\\d+)?\\s*(?:seconds?|minutes?|hours?|days?|weeks?|months?|years?)\\s+ago|(?:streamed|premiered)\\s+\\d+(?:\\.\\d+)?\\s*(?:seconds?|minutes?|hours?|days?|weeks?|months?|years?)\\s+ago|today|yesterday)$/i;for(var i=0;i<cards.length;i++){var card=cards[i];var rows=card.querySelectorAll('.ytContentMetadataViewModelMetadataRow');var menus=card.querySelectorAll('ytm-menu-renderer,.ytLockupMetadataViewModelMenuButton');var imgs=card.querySelectorAll('img');var sig=rows.length+':'+menus.length+':'+imgs.length+':'+card.querySelectorAll('.ytContentMetadataViewModelMetadataText,h3').length;if(card.__stvMetaSig===sig)continue;for(var r=0;r<rows.length;r++){var texts=rows[r].querySelectorAll('.ytContentMetadataViewModelMetadataText');var keep=null;for(var t=0;t<texts.length;t++){if(age.test((texts[t].textContent||'').replace(/\\s+/g,' ').trim()))keep=texts[t];}for(var t=0;t<texts.length;t++)texts[t].style.setProperty('display',texts[t]===keep?'block':'none','important');var divs=rows[r].querySelectorAll('.ytContentMetadataViewModelDelimiter');for(var d=0;d<divs.length;d++)divs[d].style.setProperty('display','none','important');rows[r].style.setProperty('display',keep?'block':'none','important');}for(var j=0;j<menus.length;j++)menus[j].style.setProperty('display','none','important');for(var m=0;m<imgs.length;m++)if(!imgs[m].closest('.ytThumbnailViewModelImage,.media-item-thumbnail-container,.video-thumbnail-container-large'))imgs[m].style.setProperty('display','none','important');if(rows.length>0||imgs.length>0)card.__stvMetaSig=sig;}});};window.__stvOnScrollIdle=function(){try{if(window.__stvMetaDirty){window.__stvMetaDirty=0;clean();}}catch(e){}};clean();new MutationObserver(clean).observe(document.documentElement,{childList:true,subtree:true});})();"

        // 3b. Capture tapped video thumbnail immediately before navigation so zero #000 black frame ever flashes
        + "try{"
        + "  if(!window.__stvTapHook){window.__stvTapHook=1;"
        + "    document.addEventListener('click',function(ev){"
        + "      var el=ev.target&&ev.target.closest?ev.target.closest('a[href*=\"/watch?v=\"]'):null;"
        + "      if(!el)return;"
        + "      var h=el.getAttribute('href')||'';"
        + "      var m=h.match(/[?&]v=([A-Za-z0-9_-]{5,20})/);"
        + "      if(!m||!window.BananaBridge||!window.BananaBridge.onVideoTap)return;"
        + "      var card=el.closest('ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer')||el;"
        + "      var img=card.querySelector('img');"
        + "      var src=img?(img.currentSrc||img.src||img.getAttribute('data-thumb')||''):'';"
        + "      window.__stvUserPaused=false;"
        + "      window.BananaBridge.onVideoTap(m[1], src);"
        + "    },true);"
        + "  }"
        + "}catch(e){}"

        // 3c. Ad overlay CSS/skip helper consolidated into 4b; avoid double loops competing over video element
        + "setInterval(function(){if(window.__stvScrolling)return;try{var ov=document.querySelectorAll('.ytp-ad-overlay-container,.ytp-ad-image-overlay,.ytp-ad-text-overlay,.ytp-ad-player-overlay,.ytp-ad-module,.video-ads,ytm-promoted-sparkles-web-renderer,ytm-companion-slot,ytm-ad-slot-renderer,ad-slot-renderer');for(var i=0;i<ov.length;i++){ov[i].style.setProperty('display','none','important');}}catch(e){}},500);"
        // owner 2026-11-30: Trusted-Types safe single-instance [\u25B6] Premium topbar logo (zero innerHTML; zero duplicate marks; handles SPA nav & search bar)
        + "window.__stvFixYtLogo=function(){if(window.__stvScrolling)return;try{if(location.hostname.indexOf('music.youtube.com')>-1)return;var L=document.querySelector('ytm-home-logo,ytm-topbar-logo-renderer')||document.querySelector('#home-icon');if(!L)return;var host=L.querySelector('a,button')||L;if(host.__stvLogoFixed&&host.querySelector('.stv-yt-mark')&&host.querySelector('.stv-prem'))return;host.style.setProperty('display','inline-flex','important');host.style.setProperty('align-items','center','important');host.style.setProperty('gap','6px','important');host.style.setProperty('width','auto','important');host.style.setProperty('min-width','0','important');host.style.setProperty('max-width','none','important');host.style.setProperty('overflow','visible','important');if(L!==host){L.style.setProperty('display','inline-flex','important');L.style.setProperty('align-items','center','important');L.style.setProperty('width','auto','important');L.style.setProperty('min-width','0','important');L.style.setProperty('max-width','none','important');L.style.setProperty('overflow','visible','important');}var hides=L.querySelectorAll('svg:not(.stv-yt-mark),img:not(.stv-yt-img),yt-icon,c3-icon');for(var j=0;j<hides.length;j++){hides[j].style.setProperty('display','none','important');}if(L!==host){var lch=L.children;for(var lc=0;lc<lch.length;lc++){var lel=lch[lc];if(lel!==host&&!lel.contains(host)&&(!lel.classList||(!lel.classList.contains('stv-yt-mark')&&!lel.classList.contains('stv-prem')))){lel.style.setProperty('display','none','important');}}}var hch=host.children;for(var c=0;c<hch.length;c++){var el=hch[c];if(!el.classList||(!el.classList.contains('stv-yt-mark')&&!el.classList.contains('stv-prem'))){el.style.setProperty('display','none','important');}}var tn=host.firstChild;while(tn){if(tn.nodeType===3&&tn.textContent&&tn.textContent.trim()){tn.textContent='';}tn=tn.nextSibling;}var allMarks=document.querySelectorAll('.stv-yt-mark');for(var mp0=0;mp0<allMarks.length;mp0++){if(allMarks[mp0].parentNode!==host||mp0>0)allMarks[mp0].remove();}var allPrems=document.querySelectorAll('.stv-prem');for(var pp0=0;pp0<allPrems.length;pp0++){if(allPrems[pp0].parentNode!==host||pp0>0)allPrems[pp0].remove();}if(!host.querySelector('.stv-yt-mark')){var ns='http://www.w3.org/2000/svg';var m=document.createElementNS(ns,'svg');m.setAttribute('class','stv-yt-mark');m.setAttribute('viewBox','0 0 28 20');m.setAttribute('width','28');m.setAttribute('height','20');m.style.cssText='width:28px!important;height:20px!important;min-width:28px!important;flex:none!important;display:inline-block!important;vertical-align:middle!important;';var rc=document.createElementNS(ns,'rect');rc.setAttribute('width','28');rc.setAttribute('height','20');rc.setAttribute('rx','5');rc.setAttribute('fill','#FF0033');var pg=document.createElementNS(ns,'polygon');pg.setAttribute('points','11,5.5 20,10 11,14.5');pg.setAttribute('fill','#FFFFFF');m.appendChild(rc);m.appendChild(pg);host.insertBefore(m,host.firstChild);}if(!host.querySelector('.stv-prem')){var sp=document.createElement('span');sp.className='stv-prem';sp.textContent='Premium';sp.style.cssText='color:#FFFFFF!important;font:700 18px/1 Roboto,Arial,sans-serif!important;letter-spacing:-0.3px;margin-left:2px;display:inline-block!important;vertical-align:middle!important;pointer-events:none;white-space:nowrap!important;flex:none!important;';host.appendChild(sp);}var pn=L.parentNode;while(pn&&pn.tagName&&pn.tagName.toLowerCase().indexOf('header')<0&&pn!==document.body){if(pn.style){pn.style.setProperty('width','auto','important');pn.style.setProperty('min-width','0','important');pn.style.setProperty('max-width','none','important');pn.style.setProperty('overflow','visible','important');}pn=pn.parentNode;}host.__stvLogoFixed=true;}catch(e){}};window.__stvFixYtLogo();setInterval(window.__stvFixYtLogo,1200);"

        // 4. Instant Watch state sync (SPA + poll), painted-frame gate, upsell hide, safe ad-skip & live title sync
        + "var _getMainVideo=function(){return document.querySelector('#movie_player video.html5-main-video, #movie_player video, .html5-video-player video, video.html5-main-video, video');};"
        + "var _getMedia=function(){return _getMainVideo()||document.querySelector('audio');};"
        + "window.__stvMainVideo=_getMainVideo;"
        + "var _armRvfc=function(v){"
        + "  if(!v||v.__stvRvfcArm||typeof v.requestVideoFrameCallback!=='function')return;"
        + "  v.__stvRvfcArm=true;"
        + "  try{v.requestVideoFrameCallback(function(){v.__stvRvfcArm=false;var ad=!!document.querySelector('.ad-showing,.ad-interrupting');if(!ad&&!v.seeking&&v.videoWidth>0&&v.readyState>=2){v.__stvPainted=true;}else{_armRvfc(v);}});}catch(e){v.__stvRvfcArm=false;}"
        + "};"
        + "var _hookVideoPaint=function(v){"
        + "  if(!v)return;"
        + "  if(!v.__stvPaintHooked){"
        + "    v.__stvPaintHooked=true;v.__stvPainted=false;v.__stvWaiting=false;"
        + "    var _resetPaint=function(){v.__stvPainted=false;v.__stvRvfcArm=false;v.__stvWaiting=true;if(document.body)document.body.classList.remove('stv-video-ready');_armRvfc(v);};"
        + "    v.addEventListener('loadstart',_resetPaint,true);"
        + "    v.addEventListener('emptied',_resetPaint,true);"
        + "    v.addEventListener('seeking',function(){v.__stvWaiting=true;_armRvfc(v);},true);"
        + "    v.addEventListener('waiting',function(){v.__stvWaiting=true;},true);"
        + "    v.addEventListener('stalled',function(){v.__stvWaiting=true;},true);"
        + "    v.addEventListener('seeked',function(){v.__stvWaiting=false;_armRvfc(v);},true);"
        + "    v.addEventListener('canplay',function(){v.__stvWaiting=false;_armRvfc(v);},true);"
        + "    v.addEventListener('canplaythrough',function(){v.__stvWaiting=false;if(v.videoWidth>0)v.__stvPainted=true;},true);"
        + "    v.addEventListener('timeupdate',function(){if(!v.seeking&&v.readyState>=2){v.__stvWaiting=false;if(v.videoWidth>0)v.__stvPainted=true;}},true);"
        + "    v.addEventListener('playing',function(){v.__stvWaiting=false;if(v.videoWidth>0)v.__stvPainted=true;_armRvfc(v);try{if(window.BananaBridge&&window.BananaBridge.onVideoPlaying&&!document.querySelector('.ad-showing,.ad-interrupting')&&!v.paused&&v.__stvPainted){window.BananaBridge.onVideoPlaying();}}catch(e){}},true);"
        + "    v.addEventListener('ended',function(){v.__stvWaiting=false;},true);"
        + "  }"
        + "  _armRvfc(v);"
        + "};"
        + "var _handleAdSafe=function(v,mp){"
        + "  if(!mp||!(mp.classList.contains('ad-showing')||mp.classList.contains('ad-interrupting')))return false;"
        + "  window.__stvAdEndAt=Date.now();"
        + "  var skip=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-bar button');"
        + "  if(skip&&!skip.disabled){try{skip.click();}catch(e){}}"
        + "  try{if(mp.skipAd)mp.skipAd();}catch(e){}"
        + "  if(v){"
        + "    if(!v.__stvAdSaved){v.__stvAdSaved=true;v.__stvPreAdMuted=!!v.muted;v.__stvPreAdRate=(v.playbackRate>0&&v.playbackRate<4)?v.playbackRate:1;}"
        + "    v.__stvPainted=false;"
        + "    v.muted=true;try{v.playbackRate=4;}catch(e){}"
        + "    var mpAd=-1;try{if(mp.getAdState)mpAd=mp.getAdState();}catch(e){}"
        + "    var adKey=(v.currentSrc||'')+'|'+Math.round((v.duration||0)*10);"
        + "    if(mpAd===1 && v.__stvLastAdKey!==adKey && v.readyState>=2 && isFinite(v.duration) && v.duration>1 && v.duration<=300 && v.seekable && v.seekable.length>0 && v.buffered && v.buffered.length>0){"
        + "      try{"
        + "        var maxSeek=v.seekable.end(v.seekable.length-1), maxBuf=v.buffered.end(v.buffered.length-1);"
        + "        var tgt=Math.min(v.duration-0.25, maxSeek-0.1);"
        + "        if(maxBuf>=tgt-0.5 && tgt>v.currentTime+0.5){v.__stvLastAdKey=adKey;v.currentTime=tgt;}"
        + "      }catch(e){}"
        + "    }"
        + "    if(v.paused){try{var pp0=v.play();if(pp0&&pp0.catch)pp0.catch(function(){});}catch(e){}}"
        + "  }"
        + "  return true;"
        + "};"
        + "window.__stvSyncWatch=function(){"
        + "  try{"
        + "    var isMusic=location.hostname.indexOf('music.youtube.com')>-1;"
        + "    if(!isMusic && location.pathname.indexOf('/shorts/')===0){var _sm=location.pathname.match(/^\\/shorts\\/([A-Za-z0-9_-]{5,20})/);if(_sm){var _su='/watch?v='+_sm[1];history.replaceState(history.state,'',_su);location.replace('https://m.youtube.com'+_su);return;}}"
        + "    var isWatch=!isMusic && location.pathname.indexOf('/watch')>-1;"
        + "    if(!document.getElementById('__stv_clean_css') && !document.getElementById('__stv_music_css')) window.__stvAddCss();"
        + "    var sid=(location.search.match(/[?&]v=([^&]+)/)||[])[1]||'';"
        + "    var vPlay=_getMainVideo();"
        + "    var v=_getMedia();"
        + "    var mp=document.getElementById('movie_player');"
        + "    var B=window.BananaBridge;"
        + "    if(vPlay)_hookVideoPaint(vPlay);"
        + "    var adBlk=!!(mp&&(mp.classList.contains('ad-showing')||mp.classList.contains('ad-interrupting')))||!!document.querySelector('.ad-showing,.ad-interrupting');"
        + "    if(sid!==window.__stvVid){"
        + "      window.__stvVid=sid;"
        + "      window.__stvWatchId=sid;"
        + "      window.__stvWatchStartMs=Date.now();"
        + "      window.__stvWatchDiagSent=0;"
        + "      window.__stvStallRecoverId=null;"
        + "      window.__stvShufId=null;"
        + "      window.__stvLastLoadSent=null;"
        + "      if(vPlay){vPlay.__stvPainted=false;vPlay.__stvRvfcArm=false;vPlay.__stvAdSaved=false;vPlay.__stvLastAdKey=null;}"
        + "      if(document.body){document.body.classList.remove('stv-video-ready');document.body.classList.remove('stv-playing');}"
        + "      if(B&&B.onVideoId&&sid)B.onVideoId(sid);"
        + "    }"
        + "    if(adBlk&&vPlay){vPlay.__stvPainted=false;}"
        + "    if(vPlay && !adBlk && !vPlay.seeking && vPlay.videoWidth>0 && vPlay.readyState>=2 && (vPlay.currentTime>0.05 || !vPlay.paused)){vPlay.__stvPainted=true;vPlay.__stvWaiting=false;}"
        + "    if(document.body){"
        + "      if(isWatch){"
        + "        if(!document.documentElement.classList.contains('stv-watch'))document.documentElement.classList.add('stv-watch');"
        + "        if(!document.body.classList.contains('watch-active'))document.body.classList.add('watch-active');"
        + "      }else{"
        + "        if(document.documentElement.classList.contains('stv-watch'))document.documentElement.classList.remove('stv-watch');"
        + "        if(document.body.classList.contains('watch-active'))document.body.classList.remove('watch-active');"
        + "        if(!isMusic){var pbs=document.querySelectorAll('ytm-pivot-bar-renderer');for(var pi=0;pi<pbs.length;pi++){pbs[pi].style.setProperty('display','none','important');pbs[pi].style.setProperty('height','0','important');}}"
        + "      }"
        + "      var paintedOk=!!(isWatch && vPlay && vPlay.videoWidth>0 && !adBlk && vPlay.__stvPainted);"
        + "      if(paintedOk){document.body.classList.add('stv-video-ready');}else{document.body.classList.remove('stv-video-ready');}"
        + "      if(paintedOk && !vPlay.paused){"
        + "        document.body.classList.add('stv-playing');"
        + "        try{if(B&&B.onVideoPlaying)B.onVideoPlaying();}catch(e){}"
        + "      }else{document.body.classList.remove('stv-playing');}"
        + "    }"
        + "    var isAdNow=adBlk;"
        + "    if(isAdNow){_handleAdSafe(v,mp);}else if(v && v.__stvAdSaved){"
        + "      window.__stvAdEndAt=Date.now();"
        + "      var targetMuted=(B&&isWatch&&B.userMuted)?!!B.userMuted():!!v.__stvPreAdMuted;"
        + "      var targetRate=(B&&isWatch&&B.rate&&B.rate()>0)?B.rate():(v.__stvPreAdRate>0&&v.__stvPreAdRate<4?v.__stvPreAdRate:1);"
        + "      v.muted=targetMuted;try{v.playbackRate=targetRate;}catch(e){}"
        + "      v.__stvAdSaved=false;v.__stvLastAdKey=null;"
        + "    }"
        + "    var mps=(mp&&mp.getPlayerState)?mp.getPlayerState():-9;"
        + "    var isLoading=!!(isWatch && (isAdNow || (!window.__stvUserPaused && (!vPlay || vPlay.readyState<2 || vPlay.seeking || mps===3))));"
        + "    if(B&&B.onVideoLoading&&window.__stvLastLoadSent!==isLoading){window.__stvLastLoadSent=isLoading;B.onVideoLoading(isLoading);}"
        + "    var vdTitle='';"
        + "    try{var vd=mp&&mp.getVideoData?mp.getVideoData():null;if(vd&&vd.title&&(!sid||!vd.video_id||vd.video_id===sid)){vdTitle=(''+vd.title).trim();}}catch(e){}"
        + "    if(!vdTitle){try{var domT=document.querySelector('ytm-slim-video-information-renderer h2,h2.slim-video-information-title');if(domT&&domT.textContent)vdTitle=domT.textContent.replace(/\\s+/g,' ').trim();}catch(e){}}"
        + "    var docT=(document.title?document.title.replace(/\\s*-\\s*YouTube(\\s*Music)?\\s*$/i,'').trim():'');"
        + "    if(vdTitle && docT!==vdTitle && isWatch){try{document.title=vdTitle+' - YouTube';}catch(e){}}"
        + "    var title=vdTitle||docT||'YouTube Video';"
        + "    if(B&&B.adShowing)B.adShowing(isAdNow);"
        + "    return {isMusic:isMusic,isWatch:isWatch,sid:sid,v:v,vPlay:vPlay,mp:mp,B:B,isAdNow:isAdNow,mps:mps,title:title};"
        + "  }catch(e){return null;}"
        + "};"
        + "if(!window.__stvSpaHook){"
        + "  window.__stvSpaHook=1;"
        + "  try{"
        + "    var _op=history.pushState,_or=history.replaceState;"
        + "    history.pushState=function(){var r=_op.apply(this,arguments);setTimeout(window.__stvSyncWatch,0);return r;};"
        + "    history.replaceState=function(){var r=_or.apply(this,arguments);setTimeout(window.__stvSyncWatch,0);return r;};"
        + "  }catch(e){}"
        + "  window.addEventListener('popstate',function(){setTimeout(window.__stvSyncWatch,0);if(window.__stvFixYtLogo)setTimeout(window.__stvFixYtLogo,0);},true);"
        + "  window.addEventListener('yt-navigate-start',function(){window.__stvUserPaused=false;setTimeout(window.__stvSyncWatch,0);},true);"
        + "  window.addEventListener('yt-navigate-finish',function(){setTimeout(window.__stvSyncWatch,0);if(window.__stvFixYtLogo)setTimeout(window.__stvFixYtLogo,0);},true);"
        + "  window.addEventListener('yt-page-data-updated',function(){setTimeout(window.__stvSyncWatch,0);if(window.__stvFixYtLogo)setTimeout(window.__stvFixYtLogo,0);},true);"
        + "}"
        + "setInterval(function(){"
        + "  try{"
        + "    if(window.__stvScrolling)return;var st=window.__stvSyncWatch();"
        + "    if(!st)return;"
        + "    var isMusic=st.isMusic,isWatch=st.isWatch,sid=st.sid,v=st.v,vPlay=st.vPlay,mp=st.mp,B=st.B,isAdNow=st.isAdNow,mps=st.mps,title=st.title;"
        + "    if(!window.__stvUpsellT || Date.now()-window.__stvUpsellT>900){"
        + "      window.__stvUpsellT=Date.now();"
        + "      var ups=document.querySelectorAll('ytm-app-upsell-renderer,ytm-mealbar-promo-renderer,ytm-banner-promo-renderer,ytm-open-app-button,ytmusic-mealbar-promo-renderer,ytmusic-statement-banner-renderer,ytmusic-upsell-dialog-renderer,ytmusic-open-app-button,ytmusic-guide-entry-renderer,a[href*=\"intent://\"],a[href*=\"play.google.com/store/apps\"],ytm-mobile-topbar-renderer button,ytm-mobile-topbar-renderer a,ytmusic-nav-bar button,ytmusic-nav-bar a,ytm-bottom-sheet-renderer button,ytm-bottom-sheet-renderer a,ytmusic-popup-container button,ytmusic-popup-container a,tp-yt-paper-dialog button,tp-yt-paper-dialog a,yt-button-view-model');"
        + "      for(var ui=0;ui<ups.length;ui++){"
        + "        var el=ups[ui],tg=el.tagName;"
        + "        var hr=(el.getAttribute('href')||'');"
        + "        if(hr.indexOf('accounts.google.')>-1||hr.indexOf('/signin')>-1||hr.indexOf('ServiceLogin')>-1)continue;"
        + "        var isDirectApp=(tg==='YTM-APP-UPSELL-RENDERER'||tg==='YTM-MEALBAR-PROMO-RENDERER'||tg==='YTM-BANNER-PROMO-RENDERER'||tg==='YTM-OPEN-APP-BUTTON'||hr.indexOf('intent://')>-1||hr.indexOf('play.google.com/store/apps')>-1);"
        + "        if(!isDirectApp && el.closest && el.closest('ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer,ytmusic-responsive-list-item-renderer'))continue;"
        + "        var tx=((el.textContent||'')+' '+(el.getAttribute('aria-label')||'')).replace(/\\s+/g,' ').trim().toLowerCase();"
        + "        if(isDirectApp||/^(open app|open in youtube|open in youtube music|open in app|get app|get youtube|get youtube music|use app|download app|try youtube app|try youtube music)$/.test(tx)){"
        + "          el.style.setProperty('display','none','important');"
        + "          var box=el.closest('ytm-app-upsell-renderer,ytm-mealbar-promo-renderer,ytm-banner-promo-renderer,ytm-bottom-sheet-renderer,ytm-button-renderer,yt-button-view-model,ytmusic-guide-entry-renderer');"
        + "          if(box)box.style.setProperty('display','none','important');"
        + "        }"
        + "      }"
        + "    }"
        + "    if(!window.__stvPageReadySent && document.querySelector('ytm-rich-item-renderer,ytm-video-with-context-renderer,ytmusic-responsive-list-item-renderer,video,input[type=\"email\"],input[type=\"password\"]')){"
        + "      window.__stvPageReadySent=1;if(B&&B.onPageReady)B.onPageReady();"
        + "    }"
        + "    if(vPlay && isWatch){ var _f=(B&&B.fit())||'cover'; vPlay.style.setProperty('object-fit', _f, 'important'); document.documentElement.style.setProperty('--stv-fit', _f); if(B&&B.fitScale)document.documentElement.style.setProperty('--stvz', B.fitScale()); }"
        + "    if(v && B && isWatch){"
        + "      var r=B.rate(); if(!isAdNow && r>0 && Math.abs(v.playbackRate-r)>0.01) v.playbackRate=r;"
        + "      var lp=B.loop(); if(v.loop!==lp) v.loop=lp;"
        + "      if(lp && !isAdNow && isFinite(v.duration) && v.duration>3 && (v.ended || v.currentTime>v.duration-1.2)){ (function(){var P=document.getElementById('movie_player');if(P&&P.seekTo){P.seekTo(0,true);}else{v.currentTime=0;}})(); v.play(); }"
        + "      var um=B.userMuted(); if(v.muted!==um && !isAdNow) v.muted=um;"
        + "      try{var CP=mp;if(CP&&CP.setOption){var want=B.captions();var tl=[];try{tl=CP.getOption('captions','tracklist',{includeAsr:true})||[];}catch(e){}if(!tl.length){try{tl=CP.getOption('captions','tracklist')||[];}catch(e){}}var cur=null;try{cur=CP.getOption('captions','track');}catch(e){}var on=!!(cur&&cur.languageCode);if(want){if(tl.length){var lg=B.captionLang?B.captionLang():'';var pick=tl[0];for(var ci=0;ci<tl.length;ci++){if(lg&&tl[ci].languageCode==lg){pick=tl[ci];break;}}if(!on||(lg&&pick.languageCode==lg&&cur.languageCode!=lg))CP.setOption('captions','track',pick);}else{try{CP.loadModule('captions');}catch(e){}}}else{if(on)CP.setOption('captions','track',{});}}}catch(e){}"
        + "      var adCool=!window.__stvAdEndAt || (Date.now()-window.__stvAdEndAt>3500);"
        + "      var watchWarm=!window.__stvWatchStartMs || (Date.now()-window.__stvWatchStartMs>2500);"
        + "      var vdId=(mp&&mp.getVideoData&&mp.getVideoData())?(mp.getVideoData().video_id||''):'';"
        + "      var idMatch=!vdId||!sid||vdId===sid;"
        + "      var realEnd=!!(v.ended || mps===0 || (isFinite(v.duration) && v.duration>3 && v.currentTime>=v.duration-0.35 && !v.seeking && v.readyState>=2));"
        + "      if(!lp && !isAdNow && adCool && watchWarm && idMatch && sid && vPlay && vPlay.__stvPainted && isFinite(v.duration) && v.duration>3 && realEnd && window.__stvShufId!==sid){window.__stvShufId=sid;v.pause();B.shuffleNext();}"
        + "      if(!v.__stvEnd){v.__stvEnd=1;v.addEventListener('timeupdate',function(){var Q=window.BananaBridge;if(Q&&Q.loop()&&!document.querySelector('.ad-showing,.ad-interrupting')&&isFinite(v.duration)&&v.duration>3&&v.currentTime>v.duration-1.2){(function(){var P=document.getElementById('movie_player');if(P&&P.seekTo){P.seekTo(0,true);}else{v.currentTime=0;}})();v.play();}});v.addEventListener('ended',function(){var Q=window.BananaBridge;if(Q&&Q.loop()&&!document.querySelector('.ad-showing,.ad-interrupting')){(function(){var P=document.getElementById('movie_player');if(P&&P.seekTo){P.seekTo(0,true);}else{v.currentTime=0;}})();v.play();}});}"
        + "      if(window.__stvAutoQId!==sid){window.__stvAutoQId=sid;"
        + "        if(!window.__stvManQ && mp && mp.getAvailableQualityLevels){"
        + "          var _lv=mp.getAvailableQualityLevels()||[];"
        + "          if(_lv.length){var _ord=['hd2160','hd1440','hd1080','hd720','large','medium','small'],_pick=null;"
        + "            for(var _qi=0;_qi<_ord.length;_qi++){if(_lv.indexOf(_ord[_qi])>=0){_pick=_ord[_qi];break;}}"
        + "            if(_pick){try{mp.setPlaybackQuality(_pick);}catch(e){}}"
        + "          }"
        + "        }"
        + "      }"
        + "    }"
        + "    var curId=sid;"
        + "    if(isWatch && B && curId && window.__stvRelReq!==curId && window.ytcfg && ytcfg.get){"
        + "      window.__stvRelReq=curId;"
        + "      var txt=function(x){if(!x)return '';if(typeof x==='string')return x;if(x.simpleText)return x.simpleText;if(x.content)return x.content;if(x.runs)return x.runs.map(function(q){return q.text;}).join('');return '';};"
        + "      var ctx=ytcfg.get('INNERTUBE_CONTEXT'),out=[],seen={},toks=[],used={};seen[curId]=1;"
        + "      var walk=function(o,d){if(!o||typeof o!=='object'||d>45||out.length>=60)return;"
        + "        if(o.continuationItemRenderer){try{var tk=JSON.stringify(o.continuationItemRenderer).match(/\"token\":\"([^\"]+)\"/);if(tk&&!used[tk[1]]){used[tk[1]]=1;toks.push(tk[1]);}}catch(e){}}"
        + "        var id=null,t='';"
        + "        if(typeof o.videoId==='string'&&(o.title||o.headline)&&(o.thumbnail||o.lengthText)){id=o.videoId;t=txt(o.title||o.headline);}"
        + "        else if(o.contentType==='LOCKUP_CONTENT_TYPE_VIDEO'&&o.contentId){id=o.contentId;try{t=txt(o.metadata.lockupMetadataViewModel.title);}catch(e){}}"
        + "        if(id&&t&&!seen[id]){seen[id]=1;out.push([id,t.slice(0,90)]);}"
        + "        for(var k in o){if(o.hasOwnProperty(k))walk(o[k],d+1);}};"
        + "      var page=function(body,n){"
        + "        fetch('/youtubei/v1/next?prettyPrint=false',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})"
        + "        .then(function(q){return q.json();}).then(function(j){"
        + "          walk(j,0);"
        + "          if(location.search.indexOf(curId)<0)return;"
        + "          if(out.length>0){window.__stvRelOk=curId;B.onRelated(JSON.stringify(out));}"
        + "          if(n<8&&out.length<60&&toks.length){page({context:ctx,continuation:toks.shift()},n+1);}"
        + "        }).catch(function(e){B.log('api err '+e);});"
        + "      };"
        + "      page({context:ctx,videoId:curId},0);"
        + "    }"
        + "    if(isWatch && B && curId && window.__stvRelOk!==curId && (!window.__stvRelT || Date.now()-window.__stvRelT>3000)){"
        + "      window.__stvRelT=Date.now();"
        + "      try{"
        + "        var out=[],seen={},cur=curId;"
        + "        var as=document.querySelectorAll('a[href*=\"/watch?v=\"]');"
        + "        for(var i=0;i<as.length&&out.length<16;i++){"
        + "          var a=as[i],h=a.getAttribute('href'),id=(h.match(/[?&]v=([^&]+)/)||[])[1];"
        + "          if(!id||id===cur||seen[id])continue;"
        + "          var box=a.closest('ytm-video-with-context-renderer,ytm-compact-video-renderer,ytm-rich-item-renderer')||a;"
        + "          var tt='',cs=box.querySelectorAll('h3,h4,[class*=headline],[class*=title],[aria-label]');"
        + "          for(var j=0;j<cs.length;j++){var x=(cs[j].textContent||cs[j].getAttribute('aria-label')||'').replace(/\\s+/g,' ').trim();if(x.length>tt.length)tt=x;}"
        + "          if(tt.length<4)tt=(a.getAttribute('aria-label')||a.textContent||'').replace(/\\s+/g,' ').trim();"
        + "          if(!tt)continue; seen[id]=1; out.push([id,tt.slice(0,90)]);"
        + "        }"
        + "        if(B&&B.onRelated)B.onRelated(JSON.stringify(out));"
        + "      }catch(e){}"
        + "    }"
        + "    if(isWatch){var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}"
        + "    if(isWatch && !isAdNow && !window.__stvUserPaused && (!window.__stvPlayT || Date.now()-window.__stvPlayT>600)){"
        + "      if((v && v.paused && v.readyState>=2 && mps!==3) || mps===5 || mps===2){"
        + "        window.__stvPlayT=Date.now();"
        + "        try{if(mp&&mp.playVideo&&(mps===-1||mps===2||mps===5))mp.playVideo();}catch(e){}"
        + "        try{if(v&&v.paused&&(v.currentSrc||v.src)&&v.readyState>=2){var pp=v.play();if(pp&&pp.catch)pp.catch(function(){});}}catch(e){}"
        + "      }"
        + "    }"
        + "    if(isWatch && v && !isAdNow && !window.__stvUserPaused && v.currentTime<=0.05 && v.readyState===0 && window.__stvWatchStartMs){"
        + "      var _stuckMs=Date.now()-window.__stvWatchStartMs;"
        + "      if(_stuckMs>4500 && !window.__stvWatchDiagSent){"
        + "        window.__stvWatchDiagSent=1;"
        + "        var _buf=0;try{for(var bi=0;bi<v.buffered.length;bi++)_buf+=(v.buffered.end(bi)-v.buffered.start(bi));}catch(e){}"
        + "        console.warn('YT_DIAG id='+(sid||'')+' rs='+v.readyState+' ns='+v.networkState+' paused='+v.paused+' dur='+v.duration+' cur='+v.currentTime+' err='+(v.error?v.error.code:0)+' buf='+_buf.toFixed(2)+' mp='+mps+' ad='+isAdNow+' src='+(v.currentSrc?'1':'0'));"
        + "      }"
        + "      if(_stuckMs>12000 && sid && window.__stvStallRecoverId!==sid){"
        + "        window.__stvStallRecoverId=sid;"
        + "        console.warn('YT_RECOVER id='+sid+' rs='+v.readyState+' ns='+v.networkState);"
        + "        try{if(mp&&mp.loadVideoById){mp.loadVideoById(sid);}else if(mp&&mp.playVideo){mp.playVideo();}else if(v&&(v.currentSrc||v.src)){v.play();}}catch(e){}"
        + "      }"
        + "    }"
        + "    var vPaused = v ? !!v.paused : true;"
        + "    var vMuted = v ? !!v.muted : false;"
        + "    if(B && B.onWatchState && (isWatch || window.__stvLastW!==false || (isMusic && (window.__stvLastMP!==vPaused || window.__stvLastMM!==vMuted)))){"
        + "      window.__stvLastMP=vPaused; window.__stvLastMM=vMuted;"
        + "      B.onWatchState("
        + "        isWatch,"
        + "        title,"
        + "        (!isAdNow && v && isFinite(v.currentTime)) ? v.currentTime : 0,"
        + "        (!isAdNow && v && isFinite(v.duration)) ? v.duration : 0,"
        + "        vPaused,"
        + "        vMuted"
        + "      );"
        + "    }"
        + "    if(isWatch && vPlay){"
        + "      if(vPlay.hasAttribute('controls'))vPlay.removeAttribute('controls');"
        + "      if(vPlay.style.top && vPlay.style.top!=='0px')vPlay.style.setProperty('top','0px','important');"
        + "      if(vPlay.style.left && vPlay.style.left!=='0px')vPlay.style.setProperty('left','0px','important');"
        + "      if(vPlay.style.width && vPlay.style.width!=='100vw')vPlay.style.setProperty('width','100vw','important');"
        + "      if(vPlay.style.height && vPlay.style.height!=='100vh')vPlay.style.setProperty('height','100vh','important');"
        + "      if(vPlay.style.maxWidth && vPlay.style.maxWidth!=='100vw')vPlay.style.setProperty('max-width','100vw','important');"
        + "      if(vPlay.style.maxHeight && vPlay.style.maxHeight!=='100vh')vPlay.style.setProperty('max-height','100vh','important');"
        + "    }"
        + "    window.__stvLastW=isWatch;"
        + "  }catch(e){}"
        + "}, 400);"
        // also catch a short ad by watching the player class the moment it changes
        + "setInterval(function(){var mp=document.getElementById('movie_player');if(mp&&!mp.__stvObs){mp.__stvObs=1;"
        + "try{new MutationObserver(function(){_handleAdSafe(_getMedia(),mp);}).observe(mp,{attributes:true,attributeFilter:['class']});}catch(e){}}},1000);"

        + "})();";

    public static void prewarm(Context c) {
        if (c == null) return;
        final Context app = c.getApplicationContext();
        if (!prewarmed.compareAndSet(false, true)) return;
        UI_HANDLER.post(new Runnable() {
            @Override public void run() {
                try {
                    CookieManager cm = CookieManager.getInstance();
                    cm.setAcceptCookie(true);
                    android.webkit.WebSettings.getDefaultUserAgent(app);
                    ensureServiceWorkerFilter();
                } catch (Throwable ignore) {}
            }
        });
        new Thread(new Runnable() {
            @Override public void run() {
                for (String host : new String[]{"m.youtube.com", "music.youtube.com", "i.ytimg.com", "accounts.google.com"}) {
                    try { java.net.InetAddress.getByName(host); } catch (Throwable ignore) {}
                }
            }
        }, "yt-prewarm").start();
    }

    public static void show(final Activity a) {
        openHome(a);
    }

    public static void openHome(final Activity a) {
        showUrl(a, "https://m.youtube.com/", 0);
    }

    public static void openMusic(final Activity a) {
        showUrl(a, "https://music.youtube.com/", 2);
    }

    public static void openYou(final Activity a) {
        if (isSignedIn()) {
            showUrl(a, "https://m.youtube.com/feed/library", 3);
        } else {
            showYou(a);
        }
    }

    private static final String YT_SIGNIN_CONTINUE = "https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26hl%3Den%26next%3Dhttps%253A%252F%252Fm.youtube.com%252Ffeed%252Flibrary";
    private static final String YT_LOGIN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&hl=en&continue=" + YT_SIGNIN_CONTINUE;
    private static final String YT_ACCT_CHOOSER_URL = "https://accounts.google.com/AccountChooser?service=youtube&continue=" + YT_SIGNIN_CONTINUE;

    public static void showYou(final Activity a) {
        authDesktopTried = false;
        showUrl(a, isSignedIn() ? YT_ACCT_CHOOSER_URL : YT_LOGIN_URL, 3);
    }

    /** Clears Google/YouTube auth session cookies and destroys stale embedded WebView so fresh sign-in starts clean. */
    static void clearAuthCookies(final Context c, final Runnable onDone) {
        destroyEmbedded();
        try {
            final CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            for (String dom : new String[]{"https://accounts.google.com", "https://accounts.youtube.com", "https://myaccount.google.com", "https://m.youtube.com", "https://www.youtube.com"}) {
                String ck = cm.getCookie(dom);
                if (ck != null && !ck.isEmpty()) {
                    for (String part : ck.split(";")) {
                        int eq = part.indexOf('=');
                        if (eq > 0) {
                            String name = part.substring(0, eq).trim();
                            if (!name.isEmpty()) {
                                cm.setCookie(dom, name + "=; Max-Age=0; path=/");
                                cm.setCookie(dom, name + "=; Max-Age=0; domain=.google.com; path=/");
                                cm.setCookie(dom, name + "=; Max-Age=0; domain=.youtube.com; path=/");
                            }
                        }
                    }
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                cm.removeSessionCookies(new android.webkit.ValueCallback<Boolean>() {
                    @Override public void onReceiveValue(Boolean value) {
                        try { cm.flush(); } catch (Throwable ignore) {}
                        if (onDone != null) onDone.run();
                    }
                });
                return;
            }
            cm.flush();
        } catch (Throwable ignore) {}
        if (onDone != null) onDone.run();
    }

    public static void freshSignIn(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        authDesktopTried = false;
        clearAuthCookies(a, new Runnable() {
            @Override public void run() {
                if (!a.isFinishing() && !a.isDestroyed()) showUrl(a, YT_LOGIN_URL, 3);
            }
        });
    }

    public static void clearCache(Context c) {
        synchronized (THUMBS) { THUMBS.clear(); }
        UI_HANDLER.post(new Runnable() {
            @Override public void run() {
                try { if (web != null) web.clearCache(true); } catch (Throwable ignore) {}
                try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
            }
        });
    }

    public static String cacheStats() {
        return "Banana WebView active \u2022 " + (isSignedIn() ? "Signed in" : "Guest");
    }

    private static boolean hasValidCookieVal(String cookies, String key) {
        if (cookies == null || cookies.isEmpty()) return false;
        String prefix = key + "=";
        for (String part : cookies.split(";")) {
            String trimmed = part.trim();
            if (trimmed.startsWith(prefix)) {
                String val = trimmed.substring(prefix.length()).trim();
                if (val.length() >= 8) return true;
            }
        }
        return false;
    }

    public static boolean isSignedIn() {
        try {
            CookieManager cm = CookieManager.getInstance();
            for (String dom : new String[]{"https://m.youtube.com", "https://www.youtube.com", "https://music.youtube.com"}) {
                String ck = cm.getCookie(dom);
                boolean hasSapisid = hasValidCookieVal(ck, "SAPISID")
                        || hasValidCookieVal(ck, "__Secure-3PAPISID")
                        || hasValidCookieVal(ck, "__Secure-1PAPISID");
                boolean hasSid = hasValidCookieVal(ck, "SID")
                        || hasValidCookieVal(ck, "__Secure-3PSID")
                        || hasValidCookieVal(ck, "__Secure-1PSID");
                if (hasSapisid && hasSid) {
                    return true;
                }
            }
        } catch (Throwable ignore) {}
        return false;
    }

    private static void closePopupWeb() {
        if (popupWeb != null) {
            try {
                popupWeb.loadUrl("about:blank");
                popupWeb.stopLoading();
                if (popupWeb.getParent() instanceof ViewGroup) ((ViewGroup) popupWeb.getParent()).removeView(popupWeb);
                popupWeb.destroy();
            } catch (Throwable ignore) {}
            popupWeb = null;
        }
        try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
    }

    private static void syncAuthAndReloadMain(String landedUrl) {
        try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
        if (web == null) return;
        String cur = "";
        try { cur = String.valueOf(web.getUrl()); } catch (Throwable ignore) {}
        if (landedUrl != null && (landedUrl.contains("m.youtube.com") || landedUrl.contains("www.youtube.com") || landedUrl.contains("music.youtube.com"))
                && !isAuthFlowPath(landedUrl)) {
            String target = landedUrl.replaceFirst("(?i)^https?://www\\.youtube\\.com", "https://m.youtube.com");
            lastUrl = target;
            updateNavHighlight(target);
            web.loadUrl(target);
        } else if (cur.isEmpty() || cur.contains("accounts.google.") || cur.contains("/signin") || cur.contains("/AccountChooser")) {
            lastUrl = "https://m.youtube.com/feed/library";
            updateNavHighlight(lastUrl);
            web.loadUrl(lastUrl);
        } else {
            web.reload();
        }
    }

    private static void configureCommonSettings(WebView w) {
        WebSettings st = w.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setLoadWithOverviewMode(true);
        st.setUseWideViewPort(true);
        st.setJavaScriptCanOpenWindowsAutomatically(true);
        st.setSupportMultipleWindows(true);
        st.setUserAgentString(resolveUa(w.getContext()));
        st.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);   // YouTube is HTTPS-only: never downgrade
        st.setSupportZoom(false);
        st.setBuiltInZoomControls(false);
        st.setDisplayZoomControls(false);
        st.setAllowFileAccess(false);
        st.setAllowContentAccess(false);
        st.setAllowFileAccessFromFileURLs(false);
        st.setAllowUniversalAccessFromFileURLs(false);
        st.setGeolocationEnabled(false);
        st.setSaveFormData(false);
        st.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try { st.setSafeBrowsingEnabled(true); } catch (Throwable ignore) {}
        }
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            st.setOffscreenPreRaster(true);
        }
        w.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try { w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false); } catch (Throwable ignore) {}
        }
        w.setFilterTouchesWhenObscured(true);
        if (android.os.Build.VERSION.SDK_INT >= 19) {
            try { WebView.setWebContentsDebuggingEnabled(false); } catch (Throwable ignore) {}   // release: never expose the JS bridge over adb
        }
        w.setLongClickable(false);
        w.setHapticFeedbackEnabled(false);
        w.setBackgroundColor(0x00000000);      // transparent page over layer's blurred Feed gradient; Watch containers force #000!important in CSS
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        w.setVerticalScrollBarEnabled(false);
        w.setHorizontalScrollBarEnabled(false);
        w.setVerticalFadingEdgeEnabled(false);
        w.setNestedScrollingEnabled(false);
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(w, true);
        } catch (Throwable ignore) {}
    }

    private static void attachMainWebView(final Activity a, final String targetUrl) {
        if (a == null || a.isFinishing() || a.isDestroyed() || layer == null) return;
        final String startTarget = (targetUrl != null && targetUrl.startsWith("http")) ? targetUrl : "https://m.youtube.com/";
        lastUrl = startTarget;
        final WebView w = new WebView(a);
        web = w;
        configureCommonSettings(w);
        ensureServiceWorkerFilter();
        registerDocStartAuthJs(w, a);

        // Java bridge to receive video state from webpage
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onWatchState(final boolean isWatch, final String title, final double cur, final double dur, final boolean paused, final boolean muted) {
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isWatch || customView != null) {
                            showMediaRemote(a);
                        } else {
                            hideMediaRemote();
                        }
                        if (adNow || !isWatch || Double.isNaN(dur) || Double.isInfinite(dur) || dur <= 0) {
                            currentVideoTime = 0;
                            currentVideoDuration = 0;
                        } else {
                            currentVideoTime = Double.isNaN(cur) || Double.isInfinite(cur) || cur < 0 ? 0 : Math.min(cur, dur);
                            currentVideoDuration = dur;
                        }
                        currentVideoPaused = paused;
                        currentVideoMuted = muted;
                        if (currentVideoTime > 0.08 && !adNow) {
                            videoPlayingNow = true;
                            videoBufferingNow = false;
                        }
                        if (loadSpin != null) {
                            boolean loading = isWatch && (adNow || videoBufferingNow || (!paused && currentVideoTime <= 0.05 && !videoPlayingNow));
                            if (loading && loadSpin.getVisibility() != View.VISIBLE) { loadSpin.setVisibility(View.VISIBLE); loadSpin.bringToFront(); }
                            else if (!loading && loadSpin.getVisibility() == View.VISIBLE) loadSpin.setVisibility(View.GONE);
                        }
                        if (poster != null && poster.getVisibility() == View.VISIBLE && isWatch && !adNow && !paused && currentVideoTime > 0.05) {
                            UI_HANDLER.removeCallbacks(CLEAR_POSTER_TIMEOUT);
                            poster.setVisibility(View.GONE);
                            poster.setImageDrawable(null);
                            setPosterCssFlag(false);
                        }
                        updatePlaybackUI(adNow ? null : title);
                    }
                });
            }
            @JavascriptInterface
            public void onVideoLoading(final boolean loading) {
                videoBufferingNow = loading;
                if (a.isFinishing() || a.isDestroyed()) return;
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (loadSpin == null) return;
                        boolean show = mediaRemoteView != null && (loading || adNow);
                        if (show && loadSpin.getVisibility() != View.VISIBLE) {
                            loadSpin.setVisibility(View.VISIBLE);
                            loadSpin.bringToFront();
                        } else if (!show && loadSpin.getVisibility() == View.VISIBLE) {
                            loadSpin.setVisibility(View.GONE);
                        }
                    }
                });
            }
            @JavascriptInterface
            public void onPageReady() {
                a.runOnUiThread(new Runnable() {
                    @Override public void run() { dismissLoadingVeil(); }
                });
            }
            @JavascriptInterface
            public void onVideoPlaying() {
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        videoPlayingNow = true;
                        videoBufferingNow = false;
                        if (loadSpin != null && !adNow && loadSpin.getVisibility() == View.VISIBLE) {
                            loadSpin.setVisibility(View.GONE);
                        }
                        if (poster != null && poster.getVisibility() == View.VISIBLE && !adNow && !currentVideoPaused && currentVideoTime > 0.05) {
                            UI_HANDLER.removeCallbacks(CLEAR_POSTER_TIMEOUT);
                            poster.setVisibility(View.GONE);
                            poster.setImageDrawable(null);
                            setPosterCssFlag(false);
                        }
                    }
                });
            }
            @JavascriptInterface
            public void onPageScroll() {
                if (a.isFinishing() || a.isDestroyed()) return;
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastNavRevealMs < 350L) return;
                if (navOverlay != null && navOverlay.getVisibility() == View.VISIBLE) {
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (!a.isFinishing() && !a.isDestroyed() && navOverlay != null && navOverlay.getVisibility() == View.VISIBLE) {
                                lastNavRevealMs = android.os.SystemClock.uptimeMillis();
                                scheduleHideNavOverlay();
                            }
                        }
                    });
                    return;
                }
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!a.isFinishing() && !a.isDestroyed() && layer != null && (navOverlay == null || navOverlay.getVisibility() != View.VISIBLE)) {
                            revealNavOverlay();
                        }
                    }
                });
            }
            @JavascriptInterface public void log(String m) { android.util.Log.i("ClaudeYtWeb", "js: " + m); }
            @JavascriptInterface public float rate() { return currentPlaybackSpeed; }
            @JavascriptInterface public boolean loop() { return looping; }
            @JavascriptInterface public boolean shuffle() { return shuffle; }
            @JavascriptInterface public void shuffleNext() {
                if (a.isFinishing() || a.isDestroyed()) return;
                a.runOnUiThread(new Runnable() { @Override public void run() { if (showing()) { if (shuffle) playRandom(); else playNext(); } } });
            }
            @JavascriptInterface public void onVideoTap(final String id, final String thumbUrl) {
                if (a.isFinishing() || a.isDestroyed() || id == null || !id.matches("[A-Za-z0-9_-]{5,20}")) return;
                if (thumbUrl != null && thumbUrl.startsWith("http") && isAllowedThumbHost(thumbUrl)) {
                    THUMB_POOL.execute(new Runnable() {
                        @Override public void run() {
                            java.net.HttpURLConnection c = null;
                            try {
                                c = (java.net.HttpURLConnection) new java.net.URL(thumbUrl).openConnection();
                                c.setConnectTimeout(1500);
                                c.setReadTimeout(2000);
                                if (c.getResponseCode() == 200) {
                                    android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(c.getInputStream());
                                    if (bm != null) { synchronized (THUMBS) { if (THUMBS.size() > 60) THUMBS.clear(); THUMBS.put(id, bm); } applyBackdrop(bm); return; }
                                }
                            } catch (Throwable ignore) {
                            } finally {
                                if (c != null) try { c.disconnect(); } catch (Throwable ignore) {}
                            }
                            prefetchBackdrop(id);
                        }
                    });
                } else {
                    prefetchBackdrop(id);
                }
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!showing()) return;
                        curVid = id;
                        videoPlayingNow = false;
                        videoBufferingNow = true;
                        showPoster(a, id);
                    }
                });
            }
            @JavascriptInterface public void requireSignIn() {
                // Guest browsing and playback are allowed without forced ServiceLogin redirect;
                // explicit sign-in remains available via the You tab (idx == 2) and Settings.
            }
            @JavascriptInterface public void onVideoId(final String id) {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (id != null && !id.isEmpty()) prefetchBackdrop(id);
                a.runOnUiThread(new Runnable() { @Override public void run() { if (!showing()) return; if (id != null && !id.isEmpty() && !id.equals(curVid)) { fitMode = 2; applyFitMode(); } curVid = id; if (id == null || id.isEmpty()) return; videoPlayingNow = false; videoBufferingNow = true; if (id.equals(posterId)) posterReady = true; else if (currentVideoTime < 0.5) { showPoster(a, id); posterReady = true; } } });
            }
            @JavascriptInterface public void adShowing(final boolean on) {
                adNow = on;
                if (!a.isFinishing() && !a.isDestroyed()) {
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (loadSpin != null) {
                                boolean show = mediaRemoteView != null && (adNow || videoBufferingNow);
                                if (show && loadSpin.getVisibility() != View.VISIBLE) {
                                    loadSpin.setVisibility(View.VISIBLE);
                                    loadSpin.bringToFront();
                                } else if (!show && loadSpin.getVisibility() == View.VISIBLE) {
                                    loadSpin.setVisibility(View.GONE);
                                }
                            }
                            if (showing() && adNow && curVid != null) showPoster(a, curVid);
                        }
                    });
                }
            }
            @JavascriptInterface public boolean userMuted() { return userMuted; }
            @JavascriptInterface public String fit() { return fitMode == 0 ? "contain" : fitMode == 2 ? "fill" : "cover"; }
            @JavascriptInterface public String fitScale() { return fitMode == 3 ? "1.25" : fitMode == 4 ? "1.5" : "1"; }
            @JavascriptInterface public boolean captions() { return captionsOn; }
            @JavascriptInterface public String captionLang() { return captionLang == null ? "" : captionLang; }
            @JavascriptInterface
            public void onRelated(final String json) {
                if (a.isFinishing() || a.isDestroyed()) return;
                a.runOnUiThread(new Runnable() {
                    @Override public void run() { if (showing()) updateRelated(a, json); }
                });
            }
        }, "BananaBridge");

        if (android.os.Build.VERSION.SDK_INT >= 23) {
            w.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                @Override public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                    if (Math.abs(scrollY - oldScrollY) > 4 || Math.abs(scrollX - oldScrollX) > 4) {
                        long now = android.os.SystemClock.uptimeMillis();
                        if (navOverlay == null || navOverlay.getVisibility() != View.VISIBLE) {
                            if (now - lastNavRevealMs >= 350L) revealNavOverlay();
                        } else if (now - lastNavRevealMs >= 350L) {
                            lastNavRevealMs = now;
                            scheduleHideNavOverlay();
                        }
                    }
                }
            });
        }

        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (r != null && r.getUrl() != null) {
                    String raw = r.getUrl().toString();
                    if (isAuthUrl(raw)) return super.shouldInterceptRequest(v, r);
                    if (isAd(raw)) return adBlockResponse(raw);
                }
                return super.shouldInterceptRequest(v, r);
            }
            @Override public void onPageCommitVisible(WebView v, String url) {
                super.onPageCommitVisible(v, url);
                if (a.isFinishing() || a.isDestroyed()) return;
                if (isAuthUrl(url)) {
                    v.evaluateJavascript(buildAuthEnvJs(a), null);
                    dismissLoadingVeil();
                }
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (url != null && url.startsWith("http") && !url.contains("about:blank")) lastUrl = url;
                if (isAuthFlowPath(url)) {
                    inAuthFlow = true;
                    lastAuthFlowMs = android.os.SystemClock.uptimeMillis();
                    v.evaluateJavascript(buildAuthEnvJs(a), null);
                    if (url != null && (url.contains("SetSID") || url.contains("CheckCookie") || url.contains("accounts.youtube.com"))) {
                        try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
                    }
                } else {
                    v.evaluateJavascript(BANANA_ENGINE_JS + "try{window.__stvDpadActive=false;if(document.body){document.body.classList.add('stv-touch');document.body.classList.remove('stv-dpad');}var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}catch(e){}", null);
                }
                if (loadSpin != null && mediaRemoteView == null) loadSpin.setVisibility(View.GONE);
                updateNavHighlight(url);
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (a.isFinishing() || a.isDestroyed()) return;
                dismissLoadingVeil();
                if (url != null && url.startsWith("http") && !url.contains("about:blank")) lastUrl = url;
                try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
                if (isAuthFlowPath(url)) {
                    inAuthFlow = true;
                    v.evaluateJavascript(buildAuthEnvJs(a), null);
                    maybeRetryAuthBlocked(v, a);
                } else {
                    if (inAuthFlow && url != null && url.contains("youtube.com")) {
                        inAuthFlow = false;
                        authDesktopTried = false;
                        restoreMobileUa(v, a);
                        if (isSignedIn() && !url.contains("/watch") && !url.contains("/feed/library") && !url.contains("/feed/you") && !url.contains("music.youtube.com")) {
                            lastUrl = "https://m.youtube.com/feed/library";
                            activeNavTab = 3;
                            updateNavHighlight(lastUrl);
                            v.loadUrl(lastUrl);
                            return;
                        }
                    }
                    v.evaluateJavascript(BANANA_ENGINE_JS + "try{if(window.__stvAddCss)window.__stvAddCss();if(document.body&&!window.__stvDpadActive)document.body.classList.add('stv-touch');var r1=document.getElementById('stv-ring');if(r1&&!window.__stvDpadActive)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2&&!window.__stvDpadActive)r2.style.display='none';}catch(e){}", null);
                    // Thumbnails are now sized purely by CSS (instant, no cut-then-fix delay).
                    // The old inline-style MutationObserver loop forced a fixed height until it
                    // measured the card (thumbnails stayed cut for ~1-2 min) and re-scanned every
                    // DOM node on each mutation, which made scrolling stutter. Removed on purpose.
                    v.evaluateJavascript("try{if(window.__stvAddCss)window.__stvAddCss();}catch(e){}", null);
                }
                updateNavHighlight(url);
                if (mediaRemoteView == null && customView == null) revealNavOverlay();
            }
            @Override public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                if (handler != null) {
                    try { handler.cancel(); } catch (Throwable ignore) {}
                }
            }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
                super.doUpdateVisitedHistory(v, url, isReload);
                if (url != null && url.startsWith("http") && !url.contains("about:blank")) lastUrl = url;
                updateNavHighlight(url);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl() == null ? "" : r.getUrl().toString();
                String ul = u.toLowerCase(java.util.Locale.ROOT);
                if (ul.startsWith("intent://")) {
                    String fb = extractIntentFallbackUrl(u);
                    if (fb != null) v.loadUrl(fb);
                    return true;
                }
                if (ul.startsWith("market://") || ul.startsWith("vnd.youtube:") || ul.contains("play.google.com/store/apps")) {
                    return true;
                }
                if (!(u.startsWith("http://") || u.startsWith("https://"))) return true;
                if (isAuthFlowPath(u)) return false;
                // Force strictly mobile m.youtube.com (never desktop www.youtube.com) unless it's auth/signin/account flow
                if ((ul.startsWith("https://www.youtube.com/") || ul.startsWith("http://www.youtube.com/"))
                        && !ul.contains("/signin") && !ul.contains("/logout") && !ul.contains("/account") && !ul.contains("/embed")) {
                    String mobile = u.replaceFirst("(?i)^https?://www\\.youtube\\.com", "https://m.youtube.com")
                            .replaceAll("([?&])app=desktop(&|$)", "$1");
                    v.loadUrl(mobile);
                    return true;
                }
                if (ul.contains("youtube.com/shorts/")) {
                    java.util.regex.Matcher sm = java.util.regex.Pattern.compile("/shorts/([A-Za-z0-9_-]{5,20})").matcher(u);
                    if (sm.find()) {
                        v.loadUrl("https://m.youtube.com/watch?v=" + sm.group(1));
                        return true;
                    }
                }
                if (!isAllowedYtHost(u)) return true;   // foreign site: block, keep the JS bridge private
                return false;
            }
            @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                android.util.Log.w("ClaudeYtWeb", "WebView renderer gone (didCrash=" + (detail != null && detail.didCrash()) + "), recreating WebView");
                final String resumeUrl = (lastUrl != null && lastUrl.startsWith("http")) ? lastUrl : "https://m.youtube.com/";
                UI_HANDLER.post(new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing() || a.isDestroyed() || layer == null) return;
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - lastRenderCrashMs < 8000L) renderCrashCount++; else renderCrashCount = 1;
                        lastRenderCrashMs = now;
                        closePopupWeb();
                        if (view != null) {
                            try {
                                view.stopLoading();
                                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                                view.destroy();
                            } catch (Throwable ignore) {}
                        }
                        if (web == view) web = null;
                        boolean authRecent = inAuthFlow || (now - lastAuthFlowMs) < 90000L;
                        if (authRecent) android.util.Log.w("ClaudeYtWeb", "renderer gone during sign-in (count=" + renderCrashCount + ", url=" + resumeUrl + ") - staying in YT, not going home");
                        if (renderCrashCount > 3 && !authRecent) {
                            android.util.Log.e("ClaudeYtWeb", "Too many WebView renderer crashes, closing YT");
                            close(a);
                            return;
                        }
                        UI_HANDLER.removeCallbacks(CLEAR_POSTER_TIMEOUT);
                        if (poster != null) {
                            poster.setVisibility(View.GONE);
                            poster.setImageDrawable(null);
                        }
                        if (customView != null) {
                            try { if (layer != null) layer.removeView(customView); } catch (Throwable ignore) {}
                            customView = null;
                            customCb = null;
                        }
                        hideMediaRemote();
                        dismissLoadingVeil();
                        attachMainWebView(a, resumeUrl);
                    }
                });
                return true;
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            private android.graphics.Bitmap emptyPoster;
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
                if (cm != null && cm.message() != null) {
                    String msg = cm.message();
                    if (msg.contains("YT_DIAG") || cm.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                        android.util.Log.w("ClaudeYtWeb", "[" + cm.messageLevel() + "] " + msg + " (" + cm.sourceId() + ":" + cm.lineNumber() + ")");
                    }
                }
                return super.onConsoleMessage(cm);
            }
            @Override public android.graphics.Bitmap getDefaultVideoPoster() {
                if (emptyPoster == null) {
                    emptyPoster = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                }
                return emptyPoster;
            }
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (layer == null || view == null) {
                    if (cb != null) try { cb.onCustomViewHidden(); } catch (Throwable ignore) {}
                    return;
                }
                if (customView != null) {
                    if (customView == view) return;
                    hideCustomView();
                }
                customView = view;
                customCb = cb;
                dismissLoadingVeil();
                if (poster != null) {
                    UI_HANDLER.removeCallbacks(CLEAR_POSTER_TIMEOUT);
                    poster.setVisibility(View.GONE);
                    poster.setImageDrawable(null);
                }
                if (view.getParent() instanceof ViewGroup && view.getParent() != layer) {
                    try { ((ViewGroup) view.getParent()).removeView(view); } catch (Throwable ignore) {}
                }
                if (web != null) web.evaluateJavascript("try{if(window.__stvClearFocus)window.__stvClearFocus();var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}catch(e){}", null);
                view.setVisibility(View.VISIBLE);
                if (view.getParent() != layer) {
                    int mIdx = mediaRemoteView != null ? layer.indexOfChild(mediaRemoteView) : -1;
                    if (mIdx >= 0) {
                        layer.addView(view, mIdx, new FrameLayout.LayoutParams(-1, -1));
                    } else {
                        layer.addView(view, new FrameLayout.LayoutParams(-1, -1));
                    }
                }
                hideNavOverlayImmediate();
                if (mediaRemoteView == null) {
                    attachBananaMediaRemote(a);
                } else {
                    mediaRemoteView.setVisibility(View.VISIBLE);
                    mediaRemoteView.bringToFront();
                }
            }
            @Override public void onHideCustomView() {
                hideCustomView();
            }
            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                try { result.confirm(); } catch (Throwable ignore) {}
                return true;
            }
            @Override public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                String m = message == null ? "" : message.toLowerCase(java.util.Locale.ROOT);
                if (m.contains("leave") || m.contains("changes") || m.contains("saved") || m.contains("navigation")
                        || m.contains("unsaved") || m.contains("confirm") || m.contains("navigate") || m.contains("reload")
                        || m.contains("stay") || m.contains("exit") || m.isEmpty()) {
                    try { result.confirm(); } catch (Throwable ignore) {}
                    return true;
                }
                return super.onJsConfirm(view, url, message, result);
            }
            @Override public void onPermissionRequest(final android.webkit.PermissionRequest request) {
                if (request == null || a.isFinishing() || a.isDestroyed()) return;
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        try {
                            android.net.Uri org = request.getOrigin();
                            boolean https = org != null && "https".equalsIgnoreCase(org.getScheme());
                            if (!https) { request.deny(); return; }
                            java.util.ArrayList<String> grant = new java.util.ArrayList<String>();
                            for (String res : request.getResources()) {
                                if (android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)
                                        || android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) {
                                    grant.add(res);
                                }
                            }
                            if (!grant.isEmpty()) request.grant(grant.toArray(new String[0]));
                            else request.deny();
                        } catch (Throwable t) {
                            try { request.deny(); } catch (Throwable ignore) {}
                        }
                    }
                });
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                if (a.isFinishing() || a.isDestroyed() || layer == null || resultMsg == null || !(resultMsg.obj instanceof WebView.WebViewTransport)) return false;
                closePopupWeb();
                final WebView pw = new WebView(a);
                popupWeb = pw;
                configureCommonSettings(pw);
                registerDocStartAuthJs(pw, a);
                pw.getSettings().setSupportMultipleWindows(false);
                pw.setWebViewClient(new WebViewClient() {
                    @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                        if (r != null && r.getUrl() != null) {
                            String raw = r.getUrl().toString();
                            if (isAuthUrl(raw)) return super.shouldInterceptRequest(v, r);
                            if (isAd(raw)) return adBlockResponse(raw);
                        }
                        return super.shouldInterceptRequest(v, r);
                    }
                    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        String u = r.getUrl() == null ? "" : r.getUrl().toString();
                        String ul = u.toLowerCase(java.util.Locale.ROOT);
                        if (ul.startsWith("intent://")) {
                            String fb = extractIntentFallbackUrl(u);
                            if (fb != null) v.loadUrl(fb);
                            return true;
                        }
                        if (ul.startsWith("market://") || ul.startsWith("vnd.youtube:") || ul.contains("play.google.com/store/apps")) {
                            return true;
                        }
                        if (!(u.startsWith("http://") || u.startsWith("https://"))) return true;
                        return false;
                    }
                    @Override public void onPageCommitVisible(WebView v, String url) {
                        super.onPageCommitVisible(v, url);
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (isAuthUrl(url)) v.evaluateJavascript(buildAuthEnvJs(a), null);
                    }
                    @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (isAuthFlowPath(url)) {
                            v.evaluateJavascript(buildAuthEnvJs(a), null);
                            if (url != null && (url.contains("SetSID") || url.contains("CheckCookie") || url.contains("accounts.youtube.com"))) {
                                try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
                            }
                        }
                    }
                    @Override public void onPageFinished(WebView v, String url) {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (isAuthFlowPath(url)) v.evaluateJavascript(buildAuthEnvJs(a), null);
                        try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
                        if (url != null && (url.contains("m.youtube.com") || url.contains("www.youtube.com") || url.contains("music.youtube.com")) && !isAuthFlowPath(url)) {
                            final String landed = url;
                            UI_HANDLER.post(new Runnable() {
                                @Override public void run() {
                                    closePopupWeb();
                                    if (!a.isFinishing() && !a.isDestroyed()) syncAuthAndReloadMain(landed);
                                }
                            });
                        }
                    }
                    @Override public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                        if (handler != null) {
                            try { handler.cancel(); } catch (Throwable ignore) {}
                        }
                    }
                    @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                        UI_HANDLER.post(new Runnable() { @Override public void run() { closePopupWeb(); } });
                        return true;
                    }
                });
                pw.setWebChromeClient(new WebChromeClient() {
                    @Override public void onCloseWindow(WebView window) {
                        UI_HANDLER.post(new Runnable() {
                            @Override public void run() {
                                closePopupWeb();
                                if (!a.isFinishing() && !a.isDestroyed()) syncAuthAndReloadMain(null);
                            }
                        });
                    }
                    @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                        try { result.confirm(); } catch (Throwable ignore) {}
                        return true;
                    }
                    @Override public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                        try { result.confirm(); } catch (Throwable ignore) {}
                        return true;
                    }
                });
                layer.addView(pw, new FrameLayout.LayoutParams(-1, -1));
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(pw);
                resultMsg.sendToTarget();
                return true;
            }
            @Override public void onCloseWindow(WebView window) {
                if (window == popupWeb) {
                    UI_HANDLER.post(new Runnable() {
                        @Override public void run() {
                            closePopupWeb();
                            if (!a.isFinishing() && !a.isDestroyed()) syncAuthAndReloadMain(null);
                        }
                    });
                }
            }
        });

        w.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (ev != null && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    try {
                        w.evaluateJavascript("try{window.__stvDpadActive=false;if(document.body){document.body.classList.add('stv-touch');document.body.classList.remove('stv-dpad');}if(window.__stvClearFocus)window.__stvClearFocus();else{window.__stvTouchActive=true;var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}}catch(e){}", null);
                    } catch (Throwable ignore) {}
                }
                return false;
            }
        });

        layer.addView(w, 0, new FrameLayout.LayoutParams(-1, -1));
        updateNavHighlight(startTarget);
        w.loadUrl(startTarget);
        w.requestFocus();
    }

    private static void showUrl(final Activity a, final String startUrl, final int initialTab) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        releaseBgMusic();       // the YouTube screen takes over: the widget's hidden music player must not play twice
        try { ClaudeMode.stopAllBackgroundMedia(-1); } catch (Throwable ignore) {}
        UI_HANDLER.removeCallbacks(MUSIC_POLL);
        UI_HANDLER.postDelayed(MUSIC_POLL, 4000);
        String resolvedUrl = startUrl;
        int resolvedTab = initialTab;
        if (showing()) {
            if (web != null && resolvedUrl != null) {
                activeNavTab = resolvedTab;
                lastUrl = resolvedUrl;
                updateNavHighlight(resolvedUrl);
                web.loadUrl(resolvedUrl);
            }
            return;
        }
        final String launchUrl = resolvedUrl;
        final int launchTab = resolvedTab;
        try {
            // Ensure zero JioTV/Home bleed-through even when show/showYou is invoked directly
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
                }
                ClaudeMode.stopAudio();
                ClaudeVideo.stop();
            } catch (Throwable ignore) {}

            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            try { // dark theme matching 0xff0f0f0f backdrop: f6=400 inside the PREF cookie, other prefs kept
                String all = cm.getCookie("https://m.youtube.com");
                String pref = "";
                if (all != null) for (String part : all.split(";\\s*")) if (part.startsWith("PREF=")) pref = part.substring(5);
                if (pref.matches(".*(^|&)f6=[^&]*.*")) pref = pref.replaceAll("(^|&)f6=[^&]*", "$1f6=400");
                else pref = pref.isEmpty() ? "f6=400" : pref + "&f6=400";
                cm.setCookie("https://m.youtube.com", "PREF=" + pref + "; domain=.youtube.com; path=/; max-age=63072000");
                cm.flush();
            } catch (Throwable ignore) {}

            renderCrashCount = 0;
            inAuthFlow = false;
            layer = new FrameLayout(a);
            layer.setBackground(multiBackdrop(null));
            layer.setClickable(true);
            poster = new android.widget.ImageView(a);
            poster.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            poster.setBackgroundColor(Color.TRANSPARENT);
            poster.setVisibility(View.GONE);
            layer.addView(poster, new FrameLayout.LayoutParams(-1, -1));

            // Exact FULLY TRANSPARENT 3-button scroll overlay (YouTubeProProject: Home | Music | You)
            buildNavOverlay(a);
            activeNavTab = launchTab;

            // Sleek crystal-velvet loading veil (zero black flash before WebView paints; dismissed on first content paint or 1.8s max)
            FrameLayout veil = new FrameLayout(a);
            veil.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xff0b1230, 0xff24104a, 0xff090d20}));
            android.widget.ProgressBar spin = new android.widget.ProgressBar(a);
            spin.setIndeterminate(true);
            try { spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xff38bdf8)); } catch (Throwable ignore) {}
            float vdp = a.getResources().getDisplayMetrics().density;
            int ssz = Math.round(32 * vdp);
            veil.addView(spin, new FrameLayout.LayoutParams(ssz, ssz, Gravity.CENTER));
            loadingVeil = veil;
            layer.addView(veil, new FrameLayout.LayoutParams(-1, -1));

            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            decor.addView(layer, new FrameLayout.LayoutParams(-1, -1));
            layer.bringToFront();
            attachMainWebView(a, launchUrl);
            // owner 2026-11-30: a video that is still loading shows a small spinner, never a plain black screen (no banner / thumbnail)
            loadSpin = new android.widget.ProgressBar(a);
            loadSpin.setIndeterminate(true);
            try { loadSpin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xff38bdf8)); } catch (Throwable ignore) {}
            loadSpin.setVisibility(View.GONE);
            int lsz = Math.round(56 * a.getResources().getDisplayMetrics().density);
            layer.addView(loadSpin, new FrameLayout.LayoutParams(lsz, lsz, Gravity.CENTER));
            if (loadingVeil != null) loadingVeil.bringToFront();
            if (navOverlay != null) navOverlay.bringToFront();
            try {
                float yden = a.getResources().getDisplayMetrics().density;
                int hSz = ClaudeCornerGear.side(a);
                ytGear = null;

                // NOTE: the extra floating back/home orb in the bottom-left corner was removed
                // on user request. YT TV now shows ONLY the 4 tabs (Home, Search, Music, You).
            } catch (Throwable ignore) {}
            UI_HANDLER.removeCallbacks(DISMISS_VEIL_TIMEOUT);
            UI_HANDLER.postDelayed(DISMISS_VEIL_TIMEOUT, 4200L);
            revealNavOverlay();
        } catch (Throwable t) {
            android.util.Log.e("ClaudeYtWeb", "show", t);
            close(a);
        }
    }

    /**
     * Builds the FULLY TRANSPARENT 3-button floating scroll overlay (Home | Music | You)
     * matching YouTubeProProject's ic_tab_home, ic_tab_music, ic_tab_you & btn_glass_3d aesthetic.
     */
    private static void buildNavOverlay(final Activity a) {
        float den = a.getResources().getDisplayMetrics().density;
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(Color.TRANSPARENT); // fully transparent container
        bar.setClipChildren(false);
        bar.setClipToPadding(false);

        final String[] labels = {"Home", "Search", "Music", isSignedIn() ? "You" : "Sign In"};
        // Exact vector paths from YouTubeProProject ic_tab_home.xml, Material Search, ic_tab_music.xml, ic_tab_you.xml
        final String[] paths = {
            "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z",
            "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z",
            "M12,3v10.55c-0.59,-0.34 -1.27,-0.55 -2,-0.55 -2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4V7h4V3h-6z",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,6c1.93,0 3.5,1.57 3.5,3.5S13.93,13 12,13s-3.5,-1.57 -3.5,-3.5S10.07,6 12,6zM12,20c-2.03,0 -4.43,-0.82 -6.14,-2.88C7.55,15.8 9.68,15 12,15s4.45,0.8 6.14,2.12C16.43,19.18 14.03,20 12,20z"
        };

        final int orbSz = Math.round(54 * den);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout orb = new LinearLayout(a);
            orb.setOrientation(LinearLayout.VERTICAL);
            orb.setGravity(Gravity.CENTER);
            orb.setClickable(true);
            orb.setFocusable(true);
            orb.setBackground(makeGlassTabDrawable(den, orbSz, false, false));
            orb.setPadding(0, 0, 0, 0);
            orb.setElevation(4f * den);
            orb.setAlpha(0.92f);
            orb.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent ev) {
                    if (ev == null) return false;
                    int act = ev.getActionMasked();
                    if (act == MotionEvent.ACTION_DOWN) {
                        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start();
                    } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        float sc = v.isFocused() ? 1.09f : 1f;
                        v.animate().scaleX(sc).scaleY(sc).setDuration(140).start();
                    }
                    return false;
                }
            });

            android.widget.ImageView icon = new android.widget.ImageView(a);
            android.graphics.Path p = ClaudePathParser.parse(paths[i]);
            android.graphics.drawable.shapes.PathShape ps = new android.graphics.drawable.shapes.PathShape(p, 24f, 24f);
            android.graphics.drawable.ShapeDrawable sd = new android.graphics.drawable.ShapeDrawable(ps);
            sd.getPaint().setColor(Color.WHITE);
            sd.setIntrinsicWidth(Math.round(20 * den));
            sd.setIntrinsicHeight(Math.round(20 * den));
            icon.setImageDrawable(sd);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Math.round(20 * den), Math.round(20 * den));
            ilp.gravity = Gravity.CENTER_HORIZONTAL;
            ilp.bottomMargin = Math.round(2 * den);
            orb.addView(icon, ilp);

            TextView tv = new TextView(a);
            tv.setText(labels[i]);
            tv.setTextColor(Color.WHITE);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 10f * den);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setShadowLayer(4f * den, 0f, 1f * den, 0xcc000000);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
            tlp.gravity = Gravity.CENTER_HORIZONTAL;
            orb.addView(tv, tlp);

            orb.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    float d = v.getResources().getDisplayMetrics().density;
                    int px = v.getWidth() > 0 ? v.getWidth() : orbSz;
                    v.setBackground(makeGlassTabDrawable(d, px, idx == activeNavTab, hasFocus));
                    v.setPadding(0, 0, 0, 0);
                    v.animate().scaleX(hasFocus ? 1.09f : 1f).scaleY(hasFocus ? 1.09f : 1f).setDuration(120).start();
                    if (hasFocus) {
                        UI_HANDLER.removeCallbacks(HIDE_NAV_OVERLAY);
                    } else {
                        scheduleHideNavOverlay();
                    }
                }
            });

            orb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (web == null) return;
                    if (customView != null) hideCustomView();
                    if (mediaRemoteView != null) hideMediaRemote();
                    if (loadSpin != null) loadSpin.setVisibility(View.GONE);
                    try { web.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null); } catch (Throwable ignore) {}
                    if (idx == 0) {
                        activeNavTab = 0;
                        lastUrl = "https://m.youtube.com/";
                        updateNavHighlight(lastUrl);
                        web.loadUrl(lastUrl);
                    } else if (idx == 1) {
                        activeNavTab = 1;
                        updateNavHighlight(null);
                        promptSearchDialog(a);
                    } else if (idx == 2) {
                        activeNavTab = 2;
                        lastUrl = "https://music.youtube.com/";
                        updateNavHighlight(lastUrl);
                        web.loadUrl(lastUrl);
                    } else {
                        android.util.Log.i("ClaudeYtWeb", "navTab3 click signedIn=" + isSignedIn());
                        if (!isSignedIn()) {
                            activeNavTab = 3;
                            lastUrl = YT_LOGIN_URL;
                            updateNavHighlight(YT_LOGIN_URL);
                            web.loadUrl(YT_LOGIN_URL);
                        } else {
                            String curUrl = "";
                            try { curUrl = String.valueOf(web.getUrl()); } catch (Throwable ignore) {}
                            if (activeNavTab == 3 && (curUrl.contains("/feed/library") || curUrl.contains("/feed/you") || curUrl.contains("/channel/"))) {
                                lastUrl = YT_ACCT_CHOOSER_URL;
                                updateNavHighlight(YT_ACCT_CHOOSER_URL);
                                web.loadUrl(YT_ACCT_CHOOSER_URL);
                            } else {
                                activeNavTab = 3;
                                lastUrl = "https://m.youtube.com/feed/library";
                                updateNavHighlight(lastUrl);
                                web.loadUrl(lastUrl);
                            }
                        }
                    }
                    navFocusTab = -1;
                    if (web != null) web.requestFocus();
                    updateNavHighlight(null);
                    scheduleHideNavOverlay();
                }
            });
            if (idx == 3) {
                orb.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        if (web == null) return true;
                        if (customView != null) hideCustomView();
                        if (mediaRemoteView != null) hideMediaRemote();
                        activeNavTab = 3;
                        lastUrl = YT_ACCT_CHOOSER_URL;
                        updateNavHighlight(YT_ACCT_CHOOSER_URL);
                        web.loadUrl(YT_ACCT_CHOOSER_URL);
                        scheduleHideNavOverlay();
                        return true;
                    }
                });
            }

            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(orbSz, orbSz);
            if (i > 0) plp.leftMargin = Math.round(14 * den);
            bar.addView(orb, plp);
            navTabs[i] = orb;
            navIcons[i] = icon;
            navLabels[i] = tv;
        }

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        blp.bottomMargin = Math.round(16 * den);
        navOverlay = bar;
        navOverlay.setAlpha(0f);
        navOverlay.setVisibility(View.GONE);
        layer.addView(bar, blp);
    }

    private static void promptSearchDialog(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed() || web == null) return;
        final float den = a.getResources().getDisplayMetrics().density;
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setHint("Search YouTube or YouTube Music");
        et.setSingleLine(true);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0x99ffffff);
        int pad = Math.round(14 * den);
        et.setPadding(pad, Math.round(10 * den), pad, Math.round(10 * den));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Math.round(6 * den), pad, Math.round(6 * den));
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(a)
                .setTitle("Search")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Search", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        if (web == null) return;
                        String q = et.getText() == null ? "" : et.getText().toString().trim();
                        if (q.isEmpty()) return;
                        boolean onMusic = false;
                        try { String cu = String.valueOf(web.getUrl()); onMusic = cu.contains("music.youtube.com"); } catch (Throwable ignore) {}
                        String url = (onMusic ? "https://music.youtube.com/search?q=" : "https://m.youtube.com/results?search_query=") + android.net.Uri.encode(q);
                        activeNavTab = onMusic ? 2 : 1;
                        lastUrl = url;
                        updateNavHighlight(url);
                        web.loadUrl(url);
                    }
                })
                .create();
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                    android.widget.Button pos = dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
                    if (pos != null) pos.performClick();
                    return true;
                }
                return false;
            }
        });
        ClaudeHome.attachTvSettingsKey(dlg, a);
        ClaudeDialog.show(dlg);
        et.post(new Runnable() {
            @Override public void run() {
                try {
                    et.requestFocus();
                    android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable ignore) {}
            }
        });
    }

    private static android.graphics.drawable.Drawable crystalGlassOrb(float den, int orbPx, int topColor, int botColor, int strokeColor, float strokeDp) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{topColor, blendArgb(topColor, botColor, 0.52f), botColor});
        base.setShape(GradientDrawable.OVAL);
        base.setStroke(Math.max(1, Math.round(strokeDp * den)), strokeColor);
        GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x58ffffff, 0x1cffffff, 0x00ffffff});
        sheen.setShape(GradientDrawable.OVAL);
        GradientDrawable caustic = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x32ffffff, 0x10ffffff, 0x00ffffff});
        caustic.setShape(GradientDrawable.OVAL);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{base, sheen, caustic});
        int dPx = orbPx > 0 ? orbPx : Math.round(64 * den);
        int ins = Math.max(1, Math.round(1.6f * den));
        int side1 = Math.max(ins * 2, Math.round(dPx * 0.08f));
        int bot1 = Math.max(ins * 4, Math.round(dPx * 0.42f));
        int side2 = Math.max(ins * 3, Math.round(dPx * 0.14f));
        int top2 = Math.max(ins * 5, Math.round(dPx * 0.50f));
        ld.setLayerInset(1, side1, ins, side1, bot1);
        ld.setLayerInset(2, side2, top2, side2, ins);
        return ld;
    }

    private static int blendArgb(int c1, int c2, float t) {
        int a = Math.round(((c1 >>> 24) & 0xff) * (1f - t) + ((c2 >>> 24) & 0xff) * t);
        int r = Math.round(((c1 >> 16) & 0xff) * (1f - t) + ((c2 >> 16) & 0xff) * t);
        int g = Math.round(((c1 >> 8) & 0xff) * (1f - t) + ((c2 >> 8) & 0xff) * t);
        int b = Math.round((c1 & 0xff) * (1f - t) + (c2 & 0xff) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Round crystal-transparent glass orb buttons (zero blue tint, crisp top sheen, neutral caustic & clear prism rim). */
    private static android.graphics.drawable.Drawable makeGlassTabDrawable(float den, int orbPx, boolean selected, boolean focused) {
        if (focused) {
            return crystalGlassOrb(den, orbPx, 0x42ffffff, 0x1effffff, 0xf8ffffff, 2.2f);
        }
        if (selected) {
            return crystalGlassOrb(den, orbPx, 0x3cffffff, 0x18ffffff, 0xe8ff4d6d, 1.9f);
        }
        return crystalGlassOrb(den, orbPx, 0x24ffffff, 0x0effffff, 0x88ffffff, 1.4f);
    }

    private static void updateNavHighlight(String url) {
        if (navLabels[3] != null) navLabels[3].setText(isSignedIn() ? "You" : "Sign In");
        if (url != null) {
            String u = url.toLowerCase(java.util.Locale.ROOT);
            if (u.contains("music.youtube.com")) activeNavTab = 2;
            else if (u.contains("/results") || u.contains("/search")) activeNavTab = 1;
            else if (u.contains("/feed/library") || u.contains("/feed/you") || isAuthFlowPath(u)) activeNavTab = 3;
            else if (u.contains("m.youtube.com")) activeNavTab = 0;
        }
        for (int i = 0; i < 4; i++) {
            if (navTabs[i] == null) continue;
            boolean sel = (i == activeNavTab);
            boolean foc = (i == navFocusTab) || navTabs[i].isFocused();
            float den = navTabs[i].getResources().getDisplayMetrics().density;
            int px = navTabs[i].getWidth() > 0 ? navTabs[i].getWidth() : Math.round(64 * den);
            navTabs[i].setBackground(makeGlassTabDrawable(den, px, sel, foc));
            navTabs[i].setPadding(0, 0, 0, 0);
            if (navLabels[i] != null) navLabels[i].setTextColor(sel || foc ? 0xffffffff : 0xe0ffffff);
        }
    }

    private static void revealNavOverlay() {
        if (navOverlay == null || mediaRemoteView != null || customView != null) return;
        if (navLabels[3] != null) navLabels[3].setText(isSignedIn() ? "You" : "Sign In");
        long now = android.os.SystemClock.uptimeMillis();
        if (navOverlay.getVisibility() == View.VISIBLE && (now - lastNavRevealMs) < 350L) {
            scheduleHideNavOverlay();
            return;
        }
        lastNavRevealMs = now;
        UI_HANDLER.removeCallbacks(HIDE_NAV_OVERLAY);
        if (navOverlay.getVisibility() != View.VISIBLE) {
            float den = navOverlay.getResources().getDisplayMetrics().density;
            navOverlay.setVisibility(View.VISIBLE);
            navOverlay.setAlpha(0f);
            navOverlay.setTranslationY(14f * den);
            navOverlay.animate().cancel();
            navOverlay.animate().alpha(1f).translationY(0f).setDuration(180).start();
        } else if (navOverlay.getAlpha() < 0.99f || Math.abs(navOverlay.getTranslationY()) > 0.5f) {
            navOverlay.animate().cancel();
            navOverlay.animate().alpha(1f).translationY(0f).setDuration(180).start();
        }
        scheduleHideNavOverlay();
    }

    private static void scheduleHideNavOverlay() {
        UI_HANDLER.removeCallbacks(HIDE_NAV_OVERLAY);
        if (navFocusTab >= 0) return;
        for (LinearLayout t : navTabs) if (t != null && t.isFocused()) return;
        UI_HANDLER.postDelayed(HIDE_NAV_OVERLAY, 7000);
    }

    private static void hideNavOverlay() {
        if (navOverlay == null || navOverlay.getVisibility() != View.VISIBLE) return;
        if (navFocusTab >= 0) return;
        for (LinearLayout t : navTabs) if (t != null && t.isFocused()) return;
        float den = navOverlay.getResources().getDisplayMetrics().density;
        navOverlay.animate().cancel();
        navOverlay.animate().alpha(0f).translationY(14f * den).setDuration(220).withEndAction(new Runnable() {
            @Override public void run() {
                if (navOverlay != null) navOverlay.setVisibility(View.GONE);
            }
        }).start();
    }

    private static void hideNavOverlayImmediate() {
        navFocusTab = -1;
        UI_HANDLER.removeCallbacks(HIDE_NAV_OVERLAY);
        if (navOverlay != null) {
            navOverlay.animate().cancel();
            navOverlay.setVisibility(View.GONE);
        }
    }

    private static void showMediaRemote(final Activity a) {
        if (layer == null) return;
        if (mediaRemoteView != null) {
            if (mediaRemoteView.getVisibility() != View.VISIBLE) mediaRemoteView.setVisibility(View.VISIBLE);
            mediaRemoteView.bringToFront();
            return;
        }
        hideNavOverlayImmediate();
        if (ytGear != null) ytGear.setVisibility(View.GONE);
        if (ytHomeBtn != null) ytHomeBtn.setVisibility(View.GONE);
        if (web != null) {
            String curCssFit = fitMode == 0 ? "contain" : fitMode == 2 ? "fill" : "cover";
            try { web.evaluateJavascript("try{document.documentElement.style.setProperty('--stv-fit','" + curCssFit + "');var vv=window.__stvMainVideo?window.__stvMainVideo():document.querySelector('video');if(vv)vv.style.setProperty('object-fit','" + curCssFit + "','important');if(window.__stvClearFocus)window.__stvClearFocus();var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}catch(e){}", null); } catch (Throwable ignore) {}
        }
        attachBananaMediaRemote(a);
    }

    private static void hideMediaRemote() {
        adNow = false;
        if (loadSpin != null) loadSpin.setVisibility(View.GONE);
        if (mediaRemoteView != null && layer != null) {
            try { layer.removeView(mediaRemoteView); } catch (Throwable ignore) {}
            mediaRemoteView = null;
        }
        if (customView == null) {
            if (ytGear != null) { ytGear.setVisibility(View.VISIBLE); ytGear.bringToFront(); }
            if (ytHomeBtn != null) { ytHomeBtn.setVisibility(View.VISIBLE); ytHomeBtn.bringToFront(); }
        }
        updateNavHighlight(null);
        revealNavOverlay();
    }

    private static void returnToFeed() {
        ClaudeYt.portraitRequested = false;
        if (customView != null) {
            hideCustomView();
            return;
        }
        if (web != null) {
            web.evaluateJavascript("var v=document.querySelector('video');if(v){v.pause();}", null);
            if (web.canGoBack()) web.goBack();
            else web.loadUrl("https://m.youtube.com/");
        }
        hideMediaRemote();
    }

    private static boolean isPointInside(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + v.getWidth() && rawY >= loc[1] && rawY <= loc[1] + v.getHeight();
    }

    /** Custom Gesture-Aware Layout matching Banana's MediaRemoteLayout touch dispatcher */
    private static class GestureFrameLayout extends FrameLayout {
        private final Activity activity;
        private final GestureDetector gestureDetector;
        private float downX, downY, lastY;
        private boolean isDragging = false;
        private int dragType = 0; // 1=brightness, 2=volume, 3=seek

        public GestureFrameLayout(Activity a) {
            super(a);
            this.activity = a;
            this.gestureDetector = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onSingleTapConfirmed(MotionEvent e) {
                    toggleControlsVisibility();
                    return true;
                }
                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    int w = getWidth();
                    if (w > 0) {
                        if (e.getX() < w * 0.45f) {
                            seekDelta(-10);
                        } else if (e.getX() > w * 0.55f) {
                            seekDelta(10);
                        }
                    }
                    return true;
                }
            });
        }

        private boolean downInControls = false;
        private boolean downConsumedReveal = false;

        private void endDrag() {
            isDragging = false;
            dragType = 0;
            UI_HANDLER.postDelayed(new Runnable() {
                @Override public void run() {
                    if (seekHud != null) seekHud.setVisibility(View.GONE);
                }
            }, 800);
        }

        /** Every touch passes here first, so swipes work over the video whether the controls are shown or not. */
        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (isLocked) {
                if (act == MotionEvent.ACTION_DOWN && isPointInside(lockBtn, ev.getRawX(), ev.getRawY())) {
                    return super.dispatchTouchEvent(ev);
                }
                if (lockBtn != null && lockBtn.isPressed()) return super.dispatchTouchEvent(ev);
                if (act == MotionEvent.ACTION_UP) toggleControlsVisibility();
                return true;
            }
            int w = getWidth(), h = getHeight();
            if (act == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                lastY = downY;
                isDragging = false;
                dragType = 0;
                downConsumedReveal = false;
                float rx = ev.getRawX(), ry = ev.getRawY();
                if (!isControlsVisible && topBar != null && bottomBar != null) {
                    int[] tl = new int[2];
                    topBar.getLocationOnScreen(tl);
                    float den = getResources().getDisplayMetrics().density;
                    boolean nearTop = ry < tl[1] + Math.max(topBar.getHeight(), Math.round(72 * den));
                    boolean nearBottom = ry > getHeight() - Math.max(bottomBar.getHeight(), Math.round(120 * den));
                    if (nearTop || nearBottom) {
                        toggleControlsVisibility();
                        downConsumedReveal = true;
                        downInControls = false;
                        cancelAutoHide();
                        return true;
                    }
                }
                downInControls = isPointInside(topBar, rx, ry) || isPointInside(centerControls, rx, ry)
                        || isPointInside(bottomBar, rx, ry) || isPointInside(relatedScroll, rx, ry);
                cancelAutoHide();
            }
            if (downConsumedReveal) {
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    downConsumedReveal = false;
                    resetAutoHide();
                }
                return true;
            }
            if (downInControls && act == MotionEvent.ACTION_MOVE && isPointInside(relatedScroll, ev.getRawX(), ev.getRawY())) {
                float vdy = ev.getY() - downY, vdx = ev.getX() - downX;
                if (Math.abs(vdy) > 30 && Math.abs(vdy) > Math.abs(vdx)) {
                    // vertical swipe that started on the cards: it is a volume/brightness swipe, not a card tap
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
            gestureDetector.onTouchEvent(ev);
            if (w <= 0 || h <= 0) return true;
            final AudioManager am = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
            final int maxVol = am != null ? am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 15;
            switch (act) {
                case MotionEvent.ACTION_MOVE: {
                    float ddx = ev.getX() - downX, ddy = ev.getY() - downY;
                    if (!isDragging && (Math.abs(ddx) > 30 || Math.abs(ddy) > 30)) {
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
                        try { ClaudeSidePill.show((ViewGroup) activity.getWindow().getDecorView(), true, newB); } catch (Throwable ignore) {}
                    } else if (dragType == 2 && am != null) {
                        float step = (lastY - ev.getY()) / (float) h;
                        int delta = (int) (step * maxVol * 1.5f);
                        if (delta != 0) {
                            int newV = Math.max(0, Math.min(maxVol, am.getStreamVolume(AudioManager.STREAM_MUSIC) + delta));
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, newV, 0);
                            lastY = ev.getY();
                            try { ClaudeSidePill.show((ViewGroup) activity.getWindow().getDecorView(), false, newV / (float) maxVol); } catch (Throwable ignore) {}
                        }
                    } else if (dragType == 3) {
                        // Horizontal swipe = next / previous video. Owner 2026-12-10: no label at all
                        // (the old on-screen "Next/Previous" text over the video is gone).
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (isDragging) {
                        if (dragType == 3 && act == MotionEvent.ACTION_UP) {
                            float fdx = ev.getX() - downX;
                            if (fdx < -w * 0.12f) playNext();
                            else if (fdx > w * 0.12f) playPrevious();
                        }
                        endDrag();
                    }
                    resetAutoHide();
                    return true;
            }
            return true;
        }
    }

    /** Attaches Banana Browser's MediaRemoteLayout over the video */
    private static void attachBananaMediaRemote(final Activity a) {
        if (layer == null) return;
        if (mediaRemoteView != null) {
            try { layer.removeView(mediaRemoteView); } catch (Throwable ignore) {}
        }

        final float den = a.getResources().getDisplayMetrics().density;
        mediaRemoteView = new GestureFrameLayout(a);
        mediaRemoteView.setClipChildren(false);
        mediaRemoteView.setClipToPadding(false);
        mediaRemoteView.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));

        // Controls container
        FrameLayout controls = new FrameLayout(a);
        controls.setClipChildren(false);
        controls.setClipToPadding(false);
        controls.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));

        // 1. Top Bar: [Title] (no top buttons; matches Backup)
        topBar = new LinearLayout(a);
        topBar.setClipChildren(false);
        topBar.setClipToPadding(false);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Math.round(20 * den), Math.round(14 * den), Math.round(20 * den), Math.round(12 * den));
        GradientDrawable topG = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x7e050814, 0x00000000});
        topBar.setBackground(topG);

        topBackBtn = null;
        topGearBtn = null;

        titleText = new TextView(a);
        titleText.setTextColor(Color.WHITE);
        titleText.setTextSize(15);
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        titleText.setSingleLine(true);
        titleText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleText.setShadowLayer(6f, 0f, 1.5f, 0xcc000000);
        titleText.setText(lastMediaTitle != null && !lastMediaTitle.isEmpty() ? lastMediaTitle : "YouTube Video");
        titleText.setPadding(0, 0, Math.round(12 * den), 0);
        titleText.setVisibility(View.VISIBLE);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1.0f);
        topBar.addView(titleText, titleLp);

        speedBtn = makeIconButton(a, currentPlaybackSpeed + "x", 15);
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                cycleSpeed(a);
            }
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, -2);
        sLp.setMargins(16, 0, 0, 0);
        topBar.addView(speedBtn, sLp);

        // Banana's control row: Loop, Shuffle, Up next, Speed, HD, CC, PIP, Rotate, Fit, Lock
        final TextView loopBtn = makeIconButton(a, "\u27F2", 15);
        loopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                looping = !looping;
                if (looping) { shuffle = false; if (shufBtnRef != null) shufBtnRef.setSelected(false); }
                loopBtn.setSelected(looping);
                flash(looping ? "Repeat ON" : "Repeat OFF");
                if (web != null) web.evaluateJavascript("var v=document.querySelector('video');if(v)v.loop=" + looping + ";", null);
                resetAutoHide();
            }
        });
        loopBtn.setSelected(looping);
        LinearLayout.LayoutParams lpLoop = new LinearLayout.LayoutParams(-2, -2);
        lpLoop.setMargins(16, 0, 0, 0);
        topBar.addView(loopBtn, lpLoop);

        final TextView shufBtn = makeIconButton(a, "\u292E", 15);
        shufBtnRef = shufBtn;
        shufBtn.setSelected(shuffle);
        shufBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                shuffle = !shuffle;
                if (shuffle) { looping = false; loopBtn.setSelected(false); }
                shufBtn.setSelected(shuffle);
                flash(shuffle ? "Shuffle ON" : "Shuffle OFF");
                resetAutoHide();
            }
        });
        LinearLayout.LayoutParams lpShuf = new LinearLayout.LayoutParams(-2, -2);
        lpShuf.setMargins(16, 0, 0, 0);
        topBar.addView(shufBtn, lpShuf);

        final TextView relBtn = makeIconButton(a, "\u2630", 15);
        relBtn.setSelected(showRelated);
        relBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showRelated = !showRelated;
                relBtn.setSelected(showRelated);
                if (relatedScroll != null) {
                    relatedScroll.setVisibility(showRelated && relatedRow != null && relatedRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
                }
                flash(showRelated ? (relatedRow != null && relatedRow.getChildCount() > 0 ? "Recommended videos" : "Loading recommended\u2026") : "Recommended hidden");
                resetAutoHide();
            }
        });

        // owner 2026-12-11: the thumbnail/up-next button moves out of the top bar into the bottom wing (6 per side)

        // owner 2026-12-11: the quality badge must show the chosen resolution (like the speed gauge shows 2.0x), never a bare "HD".
        // 4K/2K are text now (they used to fall through to the ratio icon branch), and a long press lists every level.
        final TextView hdBtn = makeIconButton(a, qualityAt < 0 ? "Auto" : Q_NAMES[qualityAt], 15);
        qualityBtn = hdBtn;
        hdBtn.setContentDescription("Video quality");
        hdBtn.setSelected(qualityAt >= 0 && qualityAt <= 3);
        hdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int next = qualityAt + 1;
                if (next >= Q_IDS.length) next = -1;
                setQuality(next);
                resetAutoHide();
            }
        });
        hdBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showQualityMenu(a);
                resetAutoHide();
                return true;
            }
        });
        LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(-2, -2);
        hdLp.setMargins(16, 0, 0, 0);
        topBar.addView(hdBtn, hdLp);

        ccBtn = makeIconButton(a, "CC", 15);
        ccBtn.setSelected(captionsOn);
        ccBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (captionsOn) setCaptions(null);      // ON -> OFF
                else fetchCaptionTracks(a, 0, false);   // OFF -> pick track (dialog if several)
                resetAutoHide();
            }
        });
        ccBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                fetchCaptionTracks(a, 0, true);           // always show the language picker
                resetAutoHide();
                return true;
            }
        });
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(-2, -2);
        ccLp.setMargins(16, 0, 0, 0);
        topBar.addView(ccBtn, ccLp);

        TextView pipBtn = makeIconButton(a, "PIP", 15);
        boolean canPip = android.os.Build.VERSION.SDK_INT >= 26
                && a.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
        if (!canPip) pipBtn.setVisibility(View.GONE);
        pipBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        a.enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder()
                                .setAspectRatio(new android.util.Rational(16, 9)).build());
                        resetAutoHide();
                    }
                } catch (Throwable t) { flash("Picture in picture is not available"); }
            }
        });
        LinearLayout.LayoutParams pipLp = new LinearLayout.LayoutParams(-2, -2);
        pipLp.setMargins(16, 0, 0, 0);
        topBar.addView(pipBtn, pipLp);

        TextView rotBtn = makeIconButton(a, "\u27F3", 15);
        rotBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int o = a.getResources().getConfiguration().orientation;
                int next = o == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
                ClaudeYt.portraitRequested = (next == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                a.setRequestedOrientation(next);
                resetAutoHide();
            }
        });
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-2, -2);
        fLp.setMargins(16, 0, 0, 0);
        topBar.addView(rotBtn, fLp);

        lockBtn = makeIconButton(a, "\uD83D\uDD13", 18);
        lockBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleLock();
            }
        });
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-2, -2);
        lLp.setMargins(16, 0, 0, 0);
        topBar.addView(lockBtn, lLp);

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        controls.addView(topBar, topLp);

        // 2. Center Controls: [Back -10s] [Previous] [PLAY / PAUSE (big, dead-center)] [Next] [Forward +10s]
        centerControls = new LinearLayout(a);
        centerControls.setOrientation(LinearLayout.HORIZONTAL);
        centerControls.setGravity(Gravity.CENTER);
        centerControls.setClipChildren(false);
        centerControls.setClipToPadding(false);

        final android.util.DisplayMetrics cdm = a.getResources().getDisplayMetrics();
        float widthDp = cdm.widthPixels / den;
        boolean compact = widthDp < 900f;
        boolean narrow = widthDp < 620f;
        int sideOrbSz = Math.round((narrow ? 32 : 36) * den);
        int playOrbSz = Math.round((narrow ? 46 : 52) * den);
        int cGap = Math.round((narrow ? 3 : compact ? 5 : 7) * den);

        final TextView back10Btn = makeCircleButton(a, "\u23EA", 18, sideOrbSz);
        back10Btn.setContentDescription("Rewind 10s");
        back10Btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                seekDelta(-10); flash("-10s"); resetAutoHide();
            }
        });
        centerControls.addView(back10Btn, new LinearLayout.LayoutParams(sideOrbSz, sideOrbSz));

        View sp0 = new View(a);
        centerControls.addView(sp0, new LinearLayout.LayoutParams(cGap, 1));

        final TextView rewBtn = makeCircleButton(a, "\u23EE", 20, sideOrbSz);
        rewBtn.setContentDescription("Previous");
        rewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                flash("\u23EE  Previous"); playPrevious(); resetAutoHide();
            }
        });
        rewBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                seekDelta(-10); flash("-10s"); return true;
            }
        });
        centerControls.addView(rewBtn, new LinearLayout.LayoutParams(sideOrbSz, sideOrbSz));

        View sp1 = new View(a);
        centerControls.addView(sp1, new LinearLayout.LayoutParams(cGap, 1));

        playBtn = makeCircleButton(a, "\u275A\u275A", 28, playOrbSz);
        playBtn.setContentDescription("Play or pause");
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                togglePlayPause();
            }
        });
        playBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                cycleFit();
                resetAutoHide();
                return true;
            }
        });
        centerControls.addView(playBtn, new LinearLayout.LayoutParams(playOrbSz, playOrbSz));

        View sp2 = new View(a);
        centerControls.addView(sp2, new LinearLayout.LayoutParams(cGap, 1));

        final TextView fwdBtn = makeCircleButton(a, "\u23ED", 20, sideOrbSz);
        fwdBtn.setContentDescription("Next");
        fwdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                flash("Next  \u23ED"); if (shuffle) playRandom(); else playNext(); resetAutoHide();
            }
        });
        fwdBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                seekDelta(10); flash("+10s"); return true;
            }
        });
        centerControls.addView(fwdBtn, new LinearLayout.LayoutParams(sideOrbSz, sideOrbSz));

        View sp3 = new View(a);
        centerControls.addView(sp3, new LinearLayout.LayoutParams(cGap, 1));

        final TextView fwd10Btn = makeCircleButton(a, "\u23E9", 18, sideOrbSz);
        fwd10Btn.setContentDescription("Forward 10s");
        fwd10Btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                seekDelta(10); flash("+10s"); resetAutoHide();
            }
        });
        centerControls.addView(fwd10Btn, new LinearLayout.LayoutParams(sideOrbSz, sideOrbSz));

        // 3. Bottom: [ seek bar ... time ] / Non-overlapping 3-zone RelativeLayout
        bottomBar = new LinearLayout(a);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setClipChildren(false);
        bottomBar.setClipToPadding(false);
        bottomBar.setPadding(Math.round(12 * den), Math.round(4 * den), Math.round(12 * den), Math.round(6 * den));
        GradientDrawable botG = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0x48000000, 0x00000000});
        bottomBar.setBackground(botG);
        bottomBg = botG;
        LinearLayout seekRow = new LinearLayout(a);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.RelativeLayout btnRow = new android.widget.RelativeLayout(a);
        btnRow.setClipChildren(false);
        btnRow.setClipToPadding(false);

        muteBtn = makeIconButton(a, "\uD83D\uDD0A", 18);
        muteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleMute();
            }
        });

        fitBtn = makeIconButton(a, "\u26F6", 15);
        fitBtn.setContentDescription("Video fit / stretch");
        fitBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                cycleFit();
                resetAutoHide();
            }
        });

        final TextView zoomOutBtn = makeIconButton(a, "Z-", 15);
        zoomOutBtn.setContentDescription("Zoom out");
        zoomOutBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                fitMode = fitMode == 4 ? 3 : fitMode == 3 ? 1 : 0;
                applyFitMode();
                resetAutoHide();
            }
        });

        final TextView zoomInBtn = makeIconButton(a, "Z+", 15);
        zoomInBtn.setContentDescription("Zoom in");
        zoomInBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                fitMode = fitMode < 1 ? 1 : fitMode < 3 ? 3 : 4;
                applyFitMode();
                resetAutoHide();
            }
        });

        LinearLayout leftGroup = new LinearLayout(a);
        leftGroup.setOrientation(LinearLayout.HORIZONTAL);
        leftGroup.setGravity(Gravity.CENTER_VERTICAL);
        leftGroup.setClipChildren(false);
        leftGroup.setClipToPadding(false);
        LinearLayout rightGroup = new LinearLayout(a);
        rightGroup.setOrientation(LinearLayout.HORIZONTAL);
        rightGroup.setGravity(Gravity.CENTER_VERTICAL);
        rightGroup.setClipChildren(false);
        rightGroup.setClipToPadding(false);
        int gap = Math.round((narrow ? 3 : compact ? 5 : 7) * den);
        int orbW = Math.round((narrow ? 34 : 38) * den);

        View[] leftViews = {muteBtn, loopBtn, shufBtn, speedBtn, hdBtn, relBtn};
        for (int i = 0; i < leftViews.length; i++) {
            View mv = leftViews[i];
            if (mv.getParent() instanceof ViewGroup) ((ViewGroup) mv.getParent()).removeView(mv);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(orbW, orbW);
            ml.leftMargin = i == 0 ? 0 : gap;
            leftGroup.addView(mv, ml);
        }
        View[] rightViews = {ccBtn, pipBtn, rotBtn, zoomOutBtn, fitBtn, zoomInBtn, lockBtn};
        for (int i = 0; i < rightViews.length; i++) {
            View mv = rightViews[i];
            if (mv.getParent() instanceof ViewGroup) ((ViewGroup) mv.getParent()).removeView(mv);
            LinearLayout.LayoutParams mr = new LinearLayout.LayoutParams(orbW, orbW);
            mr.leftMargin = i == 0 ? 0 : gap;
            rightGroup.addView(mv, mr);
        }
        lockHide = new View[]{topBar, seekRow, leftGroup, centerControls, back10Btn, rewBtn, fwdBtn, fwd10Btn, ccBtn, pipBtn, rotBtn, zoomOutBtn, fitBtn, zoomInBtn, relatedScroll};

        int centerId = View.generateViewId();
        int leftScrollId = View.generateViewId();
        int rightScrollId = View.generateViewId();
        centerControls.setId(centerId);
        android.widget.RelativeLayout.LayoutParams ctrLp = new android.widget.RelativeLayout.LayoutParams(-2, -2);
        ctrLp.addRule(android.widget.RelativeLayout.CENTER_IN_PARENT);
        btnRow.addView(centerControls, ctrLp);

        final android.widget.HorizontalScrollView leftScroll = new android.widget.HorizontalScrollView(a);
        leftScroll.setId(leftScrollId);
        leftScroll.setHorizontalScrollBarEnabled(false);
        leftScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        leftScroll.setClipChildren(false);
        leftScroll.setClipToPadding(false);
        leftScroll.addView(leftGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL));
        android.widget.RelativeLayout.LayoutParams lsLp = new android.widget.RelativeLayout.LayoutParams(-2, -2);
        lsLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_LEFT);
        lsLp.addRule(android.widget.RelativeLayout.LEFT_OF, centerId);
        lsLp.addRule(android.widget.RelativeLayout.CENTER_VERTICAL);
        lsLp.rightMargin = Math.round(6 * den);
        btnRow.addView(leftScroll, lsLp);

        final android.widget.HorizontalScrollView rightScroll = new android.widget.HorizontalScrollView(a);
        rightScroll.setId(rightScrollId);
        rightScroll.setHorizontalScrollBarEnabled(false);
        rightScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rightScroll.setClipChildren(false);
        rightScroll.setClipToPadding(false);
        rightScroll.addView(rightGroup, new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        android.widget.RelativeLayout.LayoutParams rsLp = new android.widget.RelativeLayout.LayoutParams(-2, -2);
        rsLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT);
        rsLp.addRule(android.widget.RelativeLayout.RIGHT_OF, centerId);
        rsLp.addRule(android.widget.RelativeLayout.CENTER_VERTICAL);
        rsLp.leftMargin = Math.round(6 * den);
        btnRow.addView(rightScroll, rsLp);

        bottomBar.addView(seekRow, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-1, -2);
        brLp.topMargin = Math.round(2 * den);
        bottomBar.addView(btnRow, brLp);

        timeSeekBar = new SeekBar(a);
        timeSeekBar.setMax(1000);
        timeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && currentVideoDuration > 0) {
                    double target = (progress / 1000.0) * currentVideoDuration;
                    timeText.setText(formatTime(target) + " / " + formatTime(currentVideoDuration));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                isTrackingSeekBar = true;
                cancelAutoHide();
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                isTrackingSeekBar = false;
                if (currentVideoDuration > 0) {
                    double target = (seekBar.getProgress() / 1000.0) * currentVideoDuration;
                    currentVideoTime = target;
                    seekTo(target);
                }
                resetAutoHide();
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(0, Math.round(18 * den), 1.0f);
        seekLp.setMargins(0, 0, 0, 0);
        try {
            // owner 2026-11-30: neon progress: glowing cyan -> purple -> pink -> yellow beam on a dark glass groove, glowing white knob
            float sd = a.getResources().getDisplayMetrics().density;
            GradientDrawable groove = new GradientDrawable();
            groove.setColor(0x33ffffff);
            groove.setCornerRadius(10 * sd);
            groove.setSize(-1, Math.round(1.5f * sd));
            GradientDrawable beam = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[] {0xffff3b3b, 0xffff8a00, 0xffffe600, 0xff2bff5a, 0xff00f0ff, 0xff3d7bff, 0xffb14dff, 0xffff4de1});      // full spectrum neon
            beam.setCornerRadius(10 * sd);
            beam.setSize(-1, Math.round(1.5f * sd));
            GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[] {0x66ff3b3b, 0x66ffe600, 0x662bff5a, 0x6600f0ff, 0x66b14dff, 0x66ff4de1});
            glow.setCornerRadius(10 * sd);
            glow.setSize(-1, Math.round(3 * sd));
            android.graphics.drawable.LayerDrawable prog = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                    groove,
                    new android.graphics.drawable.ClipDrawable(glow, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL),
                    new android.graphics.drawable.ClipDrawable(beam, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL)});
            prog.setId(0, android.R.id.background);
            prog.setId(1, android.R.id.secondaryProgress);
            prog.setId(2, android.R.id.progress);
            timeSeekBar.setProgressDrawable(prog);
            GradientDrawable knob = new GradientDrawable();
            knob.setShape(GradientDrawable.OVAL);
            knob.setColor(0xffffffff);
            knob.setStroke(Math.round(1.5f * sd), 0xccffffff);      // bright glowing head where the bar is moving
            knob.setSize(Math.round(8 * sd), Math.round(8 * sd));
            timeSeekBar.setPadding(Math.round(4 * sd), 0, Math.round(4 * sd), 0);
            timeSeekBar.setThumb(knob);
        } catch (Throwable ignore) {}
        seekRow.addView(timeSeekBar, seekLp);

        timeText = new TextView(a);
        timeText.setTextColor(Color.WHITE);
        timeText.setTextSize(14);
        timeText.setTypeface(Typeface.MONOSPACE);
        timeText.setText("00:00 / 00:00");
        timeText.setTextSize(13);
        timeText.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        timeText.setSingleLine(true);
        timeText.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams ttLp = new LinearLayout.LayoutParams(-2, -2);
        ttLp.leftMargin = Math.round(10 * a.getResources().getDisplayMetrics().density);
        ttLp.rightMargin = Math.round(8 * a.getResources().getDisplayMetrics().density);      // ends inside the lock button's right edge, not beyond it
        seekRow.addView(timeText, ttLp);

        // Up next row (like YouTube on TV): recommended videos as glass cards above the progress bar
        LinearLayout bottomCol = new LinearLayout(a);
        bottomCol.setOrientation(LinearLayout.VERTICAL);
        bottomCol.setClipChildren(false);
        bottomCol.setClipToPadding(false);
        relatedScroll = new android.widget.HorizontalScrollView(a);
        relatedScroll.setHorizontalScrollBarEnabled(false);
        relatedScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        relatedScroll.setClipChildren(false);
        relatedScroll.setClipToPadding(false);
        relatedRow = new LinearLayout(a);
        relatedRow.setOrientation(LinearLayout.HORIZONTAL);
        relatedRow.setClipChildren(false);
        relatedRow.setClipToPadding(false);
        relatedRow.setPadding(Math.round(16 * den), Math.round(4 * den), Math.round(16 * den), Math.round(6 * den));
        relatedScroll.addView(relatedRow);
        relatedScroll.setVisibility(View.GONE);
        bottomCol.addView(relatedScroll, new LinearLayout.LayoutParams(-1, -2));
        bottomCol.addView(bottomBar, new LinearLayout.LayoutParams(-1, -2));
        relatedJson = "";
        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        controls.addView(bottomCol, botLp);

        mediaRemoteView.addView(controls);

        seekHud = new TextView(a);
        seekHud.setTextColor(0xf2ffffff);
        seekHud.setTextSize(11);
        seekHud.setLetterSpacing(0.04f);
        seekHud.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        seekHud.setGravity(Gravity.CENTER);
        GradientDrawable hudBg = new GradientDrawable();
        hudBg.setColor(0x59000000);
        hudBg.setCornerRadius(10f * den);
        hudBg.setStroke(Math.round(1f * den), 0x33ffffff);
        seekHud.setBackground(hudBg);
        seekHud.setShadowLayer(3f * den, 0f, 1f * den, 0x88000000);
        seekHud.setPadding(Math.round(9 * den), Math.round(4 * den), Math.round(9 * den), Math.round(4 * den));
        FrameLayout.LayoutParams skLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        skLp.topMargin = Math.round(14 * den);
        skLp.rightMargin = Math.round(14 * den);
        mediaRemoteView.addView(seekHud, skLp);
        seekHud.setVisibility(View.GONE);

        layer.addView(mediaRemoteView);
        isControlsVisible = true;
        resetAutoHide();
    }

    /** Applies a quality step: -1 = Auto, 0..5 = 4K, 2K, 1080p, 720p, 480p, 360p. */
    private static void setQuality(int idx) {
        qualityAt = idx;
        String label = idx < 0 ? "Auto" : Q_NAMES[idx];
        if (qualityBtn != null) {
            qualityBtn.setText(label);
            qualityBtn.setSelected(idx >= 0 && idx <= 3);
        }
        if (web != null) {
            if (idx < 0) {
                web.evaluateJavascript("(function(){window.__stvManQ=0;var p=document.getElementById('movie_player');try{p.setPlaybackQualityRange('auto','auto');}catch(e){}try{p.setPlaybackQuality('auto');}catch(e){}})()", null);
            } else {
                web.evaluateJavascript("(function(){window.__stvManQ=1;var p=document.getElementById('movie_player');try{p.setPlaybackQualityRange('" + Q_IDS[idx] + "','" + Q_IDS[idx] + "');}catch(e){}try{p.setPlaybackQuality('" + Q_IDS[idx] + "');}catch(e){}})()", null);
            }
        }
        flash("Quality " + label);
    }

    /** Long press on the quality pill: every level in one clean list. */
    private static void showQualityMenu(final Activity a) {
        final String[] labels = new String[Q_NAMES.length + 1];
        labels[0] = "Auto";
        System.arraycopy(Q_NAMES, 0, labels, 1, Q_NAMES.length);
        try {
            new android.app.AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Video quality")
                    .setSingleChoiceItems(labels, qualityAt + 1, new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int which) {
                            setQuality(which == 0 ? -1 : which - 1);
                            try { d.dismiss(); } catch (Throwable ignore) {}
                            resetAutoHide();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Throwable ignore) {}
    }

    /** Sizes the six wing buttons so all of them fit on one line inside an equal half of the row. */
    private static void sizeWingButtons(ViewGroup group, int size, int gap) {
        if (group == null) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == null || child.getVisibility() == View.GONE) continue;
            ViewGroup.LayoutParams raw = child.getLayoutParams();
            if (!(raw instanceof LinearLayout.LayoutParams)) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) raw;
            lp.width = size;
            lp.height = size;
            lp.setMargins(i == 0 ? 0 : gap, 0, 0, 0);
            child.setLayoutParams(lp);
        }
    }

    private static void toggleControlsVisibility() {
        // owner 2026-12-11: while locked the ONLY visible control is the unlock button.
        // A tap on the video must never hide the bottom bar (that used to make unlock disappear).
        if (isLocked) {
            if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);
            if (lockBtn != null) lockBtn.setVisibility(View.VISIBLE);
            if (relatedScroll != null) relatedScroll.setVisibility(View.GONE);
            isControlsVisible = true;
            return;
        }
        isControlsVisible = !isControlsVisible;
        int vis = isControlsVisible ? View.VISIBLE : View.GONE;
        if (topBar != null) topBar.setVisibility(vis);
        if (centerControls != null) centerControls.setVisibility(vis);
        if (bottomBar != null) bottomBar.setVisibility(vis);
        if (relatedScroll != null) relatedScroll.setVisibility(showRelated && isControlsVisible && relatedRow != null && relatedRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        if (isControlsVisible) {
            final View focusTarget = isLocked ? lockBtn : playBtn;
            if (focusTarget != null) {
                focusTarget.post(new Runnable() {
                    @Override public void run() {
                        if (mediaRemoteView != null && isControlsVisible && focusTarget.isAttachedToWindow()) {
                            focusTarget.requestFocus();
                        }
                    }
                });
            }
            resetAutoHide();
        } else if (mediaRemoteView != null) {
            mediaRemoteView.setFocusable(true);
            mediaRemoteView.requestFocus();
        }
    }

    /** Fills the "up next" row from the page's recommended videos (id, title); thumbnails come from i.ytimg.com. */
    private static void updateRelated(final Activity a, String json) {
        if (relatedRow == null || json == null || json.equals(relatedJson)) return;
        relatedJson = json;
        relatedRow.removeAllViews();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(json);
            float dp = a.getResources().getDisplayMetrics().density;
            int cw = Math.round(220 * dp), ch = Math.round(124 * dp);
            for (int i = 0; i < arr.length(); i++) {
                final String id = arr.getJSONArray(i).getString(0);
                String title = arr.getJSONArray(i).getString(1);
                LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(new ClaudeGlass.GlassPanel(0xff141c2c, 0xff38bdf8, 212, 14 * dp));
                card.setPadding(Math.round(6 * dp), Math.round(6 * dp), Math.round(6 * dp), Math.round(8 * dp));
                final android.widget.ImageView img = new android.widget.ImageView(a);
                img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setBackgroundColor(0x33000000);
                img.setClipToOutline(true);
                GradientDrawable clip = new GradientDrawable();
                clip.setCornerRadius(10 * dp);
                clip.setColor(0x33000000);
                img.setBackground(clip);
                card.addView(img, new LinearLayout.LayoutParams(cw, ch));
                TextView t = new TextView(a);
                t.setText(title);
                t.setTextColor(Color.WHITE);
                t.setTextSize(12);
                t.setMaxLines(2);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setPadding(Math.round(4 * dp), Math.round(6 * dp), Math.round(4 * dp), 0);
                card.addView(t, new LinearLayout.LayoutParams(cw, -2));
                final float cardDp = dp;
                card.setClickable(true);
                card.setFocusable(true);
                card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override public void onFocusChange(View v, boolean hasFocus) {
                        v.setBackground(hasFocus
                                ? new ClaudeGlass.GlassPanel(0xff0ea5e9, 0xff38bdf8, 236, 14 * cardDp)
                                : new ClaudeGlass.GlassPanel(0xff141c2c, 0xff38bdf8, 212, 14 * cardDp));
                        v.animate().scaleX(hasFocus ? 1.04f : 1f).scaleY(hasFocus ? 1.04f : 1f).setDuration(120).start();
                    }
                });
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openVideo(id);
                        relatedJson = "";
                        resetAutoHide();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Math.round(14 * dp);
                relatedRow.addView(card, lp);
                loadThumb(a, id, img);
            }
        } catch (Throwable ignore) {}
        if (relatedScroll != null) relatedScroll.setVisibility(showRelated && isControlsVisible && !isLocked && relatedRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private static void loadThumb(final Activity a, final String id, final android.widget.ImageView img) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{5,20}")) return;
        android.graphics.Bitmap b;
        synchronized (THUMBS) { b = THUMBS.get(id); }
        if (b != null) { img.setImageBitmap(b); return; }
        THUMB_POOL.execute(new Runnable() {
            @Override public void run() {
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://i.ytimg.com/vi/" + id + "/mqdefault.jpg").openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(8000);
                    final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(c.getInputStream());
                    c.disconnect();
                    if (bm == null) return;
                    synchronized (THUMBS) { if (THUMBS.size() > 60) THUMBS.clear(); THUMBS.put(id, bm); }
                    a.runOnUiThread(new Runnable() { @Override public void run() { img.setImageBitmap(bm); } });
                } catch (Throwable ignore) {}
            }
        });
    }

    /** Frosted glass: a soft white gradient with a light rim. */
    private static GradientDrawable glass(int top, int bottom, float radius, int rim) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(radius);
        g.setStroke(2, rim);
        return g;
    }

    private static void resetAutoHide() {
        cancelAutoHide();
        autoHideRunnable = new Runnable() {
            @Override public void run() {
                if (isControlsVisible && !isTrackingSeekBar) {
                    toggleControlsVisibility();
                }
            }
        };
        UI_HANDLER.postDelayed(autoHideRunnable, 5000);
    }

    private static void cancelAutoHide() {
        if (autoHideRunnable != null) {
            UI_HANDLER.removeCallbacks(autoHideRunnable);
            autoHideRunnable = null;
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
        if (web != null) {
            web.evaluateJavascript(
                "(function(){"
                + "var v=document.querySelector('video');"
                + "if(v){"
                + "  if(v.paused){ window.__stvUserPaused=false; v.play(); return 'PLAYING'; }"
                + "  else { window.__stvUserPaused=true; v.pause(); return 'PAUSED'; }"
                + "}"
                + "return 'NO_VIDEO';"
                + "})()",
                null
            );
        }
        currentVideoPaused = !currentVideoPaused;
        if (playBtn != null) {
            playBtn.setText(currentVideoPaused ? "\u25B6" : "\u275A\u275A");
        }
        resetAutoHide();
    }

    private static void toggleMute() {
        userMuted = !userMuted;
        currentVideoMuted = userMuted;
        flash(userMuted ? "Muted" : "Sound on");
        if (muteBtn != null) {
            muteBtn.setText(currentVideoMuted ? "\uD83D\uDD07" : "\uD83D\uDD0A");
        }
        if (web != null) {
            web.evaluateJavascript("var v=document.querySelector('video');if(v){v.muted=" + currentVideoMuted + ";}", null);
        }
        resetAutoHide();
    }

    private static void seekDelta(double delta) {
        execSeek(
                "var v0=window.__stvMainVideo?window.__stvMainVideo():document.querySelector('video');"
                        + "var mp0=document.getElementById('movie_player');"
                        + "var cur=(v0&&isFinite(v0.currentTime))?v0.currentTime:(mp0&&mp0.getCurrentTime?mp0.getCurrentTime():0);"
                        + "var dur=(v0&&isFinite(v0.duration)&&v0.duration>0)?v0.duration:(mp0&&mp0.getDuration?mp0.getDuration():999999);"
                        + "var t=Math.max(0,Math.min(dur||999999,cur+(" + delta + ")));");
        resetAutoHide();
    }

    /** Next video = the first recommended one (YouTube's own "up next"). */
    private static void playNext() {
        try {
            org.json.JSONArray arr = new org.json.JSONArray(relatedJson.isEmpty() ? "[]" : relatedJson);
            if (arr.length() > 0 && web != null) {
                String pick = null, first = null;
                for (int i = 0; i < arr.length(); i++) {
                    String vid = arr.getJSONArray(i).getString(0);
                    if (vid == null || vid.isEmpty()) continue;
                    if (first == null) first = vid;
                    if (vid.equals(curVid) || PLAYED.contains(vid)) continue; // skip already-watched so it does not loop
                    pick = vid; break;
                }
                if (pick == null) pick = first; // all seen: fall back to the top related
                if (pick != null) { openVideo(pick); relatedJson = ""; return; }
            }
        } catch (Throwable ignore) {}
        // related list may still be loading: let YouTube's own player fetch the next one instantly
        if (web != null) {
            web.evaluateJavascript("(function(){try{var p=document.getElementById('movie_player');if(p&&p.nextVideo){p.nextVideo();return;}}catch(e){}try{var b=document.querySelector('.ytp-next-button');if(b)b.click();}catch(e){}})()", null);
            resetAutoHide();
            return;
        }
        flash("No next video yet");
    }

    private static final int[] PALETTE = {0xff46112d, 0xff112854, 0xff0d403c, 0xff361459, 0xff4a210d, 0xff103652, 0xff47103e, 0xff132357, 0xff0f3d28, 0xff2b1047};

    /** Multi-stop luminous jewel backdrop + soft ambient radial blooms tinted by thumbnail colours (clamped dark so thumbnails stay crisp). */
    private static android.graphics.drawable.Drawable multiBackdrop(android.graphics.Bitmap bm) {
        int[] cols = new int[PALETTE.length];
        android.graphics.Bitmap s = null;
        try { if (bm != null) s = android.graphics.Bitmap.createScaledBitmap(bm, 4, 3, true); } catch (Throwable ignore) {}
        for (int i = 0; i < cols.length; i++) {
            int base = PALETTE[i];
            if (s != null) {
                int px = s.getPixel(i % 4, (i / 4) % 3);
                int r = Math.min(135, (int) (Color.red(px) * 0.52f + Color.red(base) * 0.48f));
                int g = Math.min(135, (int) (Color.green(px) * 0.52f + Color.green(base) * 0.48f));
                int b = Math.min(135, (int) (Color.blue(px) * 0.52f + Color.blue(base) * 0.48f));
                base = Color.rgb(r, g, b);
            }
            cols[i] = base;
        }
        GradientDrawable baseGd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cols);
        GradientDrawable glowTopLeft = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x447c3aed, 0x00000000});
        glowTopLeft.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowTopLeft.setGradientCenter(0.22f, 0.24f);
        glowTopLeft.setGradientRadius(880f);
        GradientDrawable glowBotRight = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x3606b6d4, 0x00000000});
        glowBotRight.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowBotRight.setGradientCenter(0.80f, 0.78f);
        glowBotRight.setGradientRadius(920f);
        return new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{baseGd, glowTopLeft, glowBotRight});
    }

    private static void prefetchBackdrop(final String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{5,20}")) return;
        android.graphics.Bitmap cached;
        synchronized (THUMBS) { cached = THUMBS.get(id); }
        if (cached != null) { applyBackdrop(cached); return; }
        THUMB_POOL.execute(new Runnable() {
            @Override public void run() {
                for (String q : new String[]{"mqdefault", "hqdefault"}) {
                    java.net.HttpURLConnection c = null;
                    try {
                        c = (java.net.HttpURLConnection) new java.net.URL("https://i.ytimg.com/vi/" + id + "/" + q + ".jpg").openConnection();
                        c.setConnectTimeout(1800);
                        c.setReadTimeout(2500);
                        if (c.getResponseCode() != 200) continue;
                        android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(c.getInputStream());
                        if (bm != null) {
                            synchronized (THUMBS) { if (THUMBS.size() > 60) THUMBS.clear(); THUMBS.put(id, bm); }
                            applyBackdrop(bm);
                            return;
                        }
                    } catch (Throwable ignore) {
                    } finally {
                        if (c != null) try { c.disconnect(); } catch (Throwable ignore) {}
                    }
                }
            }
        });
    }

    /** owner 2026-11-30: the blurred gradient behind YouTube follows the video you pick (colours taken from its thumbnail). */
    private static void applyBackdrop(final android.graphics.Bitmap bm) {
        if (bm == null) return;
        UI_HANDLER.post(new Runnable() {
            @Override public void run() {
                try {
                    if (layer == null) return;
                    layer.setBackground(multiBackdrop(bm));
                } catch (Throwable ignore) {}
            }
        });
    }

    private static android.graphics.Bitmap adCard;

    /** A dark-blue gradient card with "Skipping ad" shown instead of a black screen while an ad plays. */
    private static android.graphics.Bitmap adPlaceholder() {
        if (adCard != null) return adCard;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(640, 360, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(0, 0, 640, 360, 0xff1e1b4b, 0xff0b3b5c, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 640, 360, p);
        p.setShader(null);
        p.setColor(0x33ffffff);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(6f);
        cv.drawCircle(320, 150, 46f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xffffffff);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        p.setTextSize(34f);
        cv.drawText("Skipping ad\u2026", 320, 270, p);
        adCard = b;
        return b;
    }

    private static void setPosterCssFlag(boolean visible) {
        if (web == null) return;
        try {
            web.evaluateJavascript(visible
                    ? "try{if(document.body)document.body.classList.add('stv-poster-ready');}catch(e){}"
                    : "try{if(document.body)document.body.classList.remove('stv-poster-ready');}catch(e){}", null);
        } catch (Throwable ignore) {}
    }

    /** Shows the next video's thumbnail briefly (hqdefault first, async maxres upgrade) without ever flashing black. */
    private static void showPoster(Activity a, final String id) {
        if (true) return;   // owner 2026-11-30: NO thumbnail / banner over the video, ever
        if (poster == null || id == null || !id.matches("[A-Za-z0-9_-]{5,20}")) return;
        currentVideoTime = 0;
        videoPlayingNow = false;
        posterId = id;
        posterReady = false;
        posterStartMs = System.currentTimeMillis();
        UI_HANDLER.removeCallbacks(CLEAR_POSTER_TIMEOUT);
        android.graphics.Bitmap b;
        synchronized (THUMBS) { b = THUMBS.get(id); }
        if (b != null) {
            applyBackdrop(b);
            poster.setImageBitmap(b);
            poster.setVisibility(View.VISIBLE);
            posterReady = true;
            setPosterCssFlag(true);
            if (mediaRemoteView != null) mediaRemoteView.bringToFront();
        } else {
            poster.setVisibility(View.GONE); // never cover WebView with an empty black ImageView
            poster.setImageDrawable(null);
            setPosterCssFlag(false);
        }
        final android.widget.ImageView pv = poster;
        new Thread(new Runnable() {
            @Override public void run() {
                for (String q : new String[]{"mqdefault", "hqdefault", "maxresdefault"}) {
                    java.net.HttpURLConnection c = null;
                    try {
                        c = (java.net.HttpURLConnection) new java.net.URL("https://i.ytimg.com/vi/" + id + "/" + q + ".jpg").openConnection();
                        c.setConnectTimeout(2500);
                        c.setReadTimeout(3500);
                        if (c.getResponseCode() != 200) continue;
                        final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(c.getInputStream());
                        if (bm != null) {
                            synchronized (THUMBS) { if (THUMBS.size() > 60) THUMBS.clear(); THUMBS.put(id, bm); }
                            UI_HANDLER.post(new Runnable() {
                                @Override public void run() {
                                    if (pv != null && showing() && (!videoPlayingNow || adNow) && id.equals(posterId) && (currentVideoTime <= 0.05 || adNow)) {
                                        pv.setImageBitmap(bm);
                                        pv.setVisibility(View.VISIBLE);
                                        posterReady = true;
                                        setPosterCssFlag(true);
                                        if (mediaRemoteView != null) mediaRemoteView.bringToFront();
                                        if (navOverlay != null && navOverlay.getVisibility() == View.VISIBLE) navOverlay.bringToFront();
                                    }
                                }
                            });
                            // Do not break on hqdefault: allow maxresdefault to silently upgrade if available
                        }
                    } catch (Throwable ignore) {
                    } finally {
                        if (c != null) try { c.disconnect(); } catch (Throwable ignore) {}
                    }
                }
            }
        }, "yt-poster").start();
        UI_HANDLER.postDelayed(CLEAR_POSTER_TIMEOUT, 2200);
    }

    private static void playRandom() {        try {
            org.json.JSONArray arr = new org.json.JSONArray(relatedJson.isEmpty() ? "[]" : relatedJson);
            if (arr.length() > 0 && web != null) {
                java.util.ArrayList<String> fresh = new java.util.ArrayList<>();
                java.util.ArrayList<String> all = new java.util.ArrayList<>();
                int cap = Math.min(arr.length(), 40);
                for (int i = 0; i < cap; i++) {
                    String vid = arr.getJSONArray(i).getString(0);
                    if (vid == null || vid.isEmpty()) continue;
                    all.add(vid);
                    if (!vid.equals(curVid) && !PLAYED.contains(vid)) fresh.add(vid); // prefer not-yet-watched
                }
                java.util.List<String> pool = !fresh.isEmpty() ? fresh : all;
                if (!pool.isEmpty()) {
                    openVideo(pool.get(new java.util.Random().nextInt(pool.size())));
                    relatedJson = "";
                    flash("Shuffle");
                    return;
                }
            }
        } catch (Throwable ignore) {}
    }

    /** Switches video inside the running YouTube player (no page reload = starts at once); falls back to loading the page. */
    private static void openVideo(final String id) { openVideo(id, true); }

    private static void openVideo(final String id, boolean remember) {
        if (web == null || id == null || !id.matches("[A-Za-z0-9_-]{5,20}")) return;     // ids come from page script: never splice anything else into JS / URLs
        if (remember && curVid != null && !curVid.equals(id)) { HIST.add(curVid); if (HIST.size() > 50) HIST.remove(0); }
        curVid = id;
        fitMode = 2;                     // owner rule: every new video starts in Stretch (ratio cycle still works on the current video)
        applyFitMode();
        lastUrl = "https://m.youtube.com/watch?v=" + id;
        lastMediaTitle = null;
        if (titleText != null) titleText.setText("");
        videoPlayingNow = false;
        videoBufferingNow = true;
        currentVideoTime = 0;
        currentVideoDuration = 0;
        if (loadSpin != null) { loadSpin.setVisibility(View.VISIBLE); loadSpin.bringToFront(); }
        updatePlaybackUI(null);
        PLAYED.add(id);
        while (PLAYED.size() > 40) { java.util.Iterator<String> it = PLAYED.iterator(); it.next(); it.remove(); }
        prefetchBackdrop(id);
        showPoster(null, id);
        relatedJson = "";
        web.evaluateJavascript("(function(){try{document.title='';var p=document.getElementById('movie_player');"
                + "if(p&&p.loadVideoById&&location.pathname.indexOf('/watch')>-1){window.__stvUserPaused=false;window.__stvWatchStartMs=Date.now();window.__stvWatchDiagSent=0;window.__stvStallRecoverId=null;window.__stvPlayT=0;var v=window.__stvMainVideo?window.__stvMainVideo():document.querySelector('video');if(v){v.__stvPainted=false;v.__stvRvfcArm=false;v.__stvWaiting=false;}if(document.body){document.body.classList.remove('stv-video-ready');document.body.classList.remove('stv-playing');}history.replaceState(history.state,'','/watch?v=" + id + "');p.loadVideoById('" + id + "');try{p.playVideo();}catch(e){}setTimeout(function(){try{p.playVideo();var vv=window.__stvMainVideo?window.__stvMainVideo():document.querySelector('video');if(vv&&vv.paused)vv.play();}catch(e){}},120);setTimeout(function(){try{var vv=window.__stvMainVideo?window.__stvMainVideo():document.querySelector('video');if(vv&&vv.paused){p.playVideo();vv.play();}}catch(e){}},700);"
                + "if(window.__stvSyncWatch)window.__stvSyncWatch();return 'ok';}}catch(e){}return 'no';})()",
                new android.webkit.ValueCallback<String>() {
                    @Override public void onReceiveValue(String r) {
                        if (r == null || !r.contains("ok")) { if (web != null) web.loadUrl("https://m.youtube.com/watch?v=" + id); }
                    }
                });
    }
    private static void playPrevious() {
        if (!HIST.isEmpty()) { openVideo(HIST.remove(HIST.size() - 1), false); return; }
        if (web != null) {
            web.evaluateJavascript("(function(){try{var p=document.getElementById('movie_player');if(p&&p.previousVideo){p.previousVideo();return;}}catch(e){}try{var b=document.querySelector('.ytp-prev-button');if(b)b.click();}catch(e){}})()", null);
            resetAutoHide();
            return;
        }
        flash("No previous video");
    }

    private static void execSeek(String targetPrepJs) {
        if (web == null) return;
        web.evaluateJavascript(
                "(function(){try{"
                        + targetPrepJs
                        + "var mp=document.getElementById('movie_player');"
                        + "if(mp&&mp.seekTo){mp.seekTo(t,true);}"
                        + "var v=window.__stvMainVideo?window.__stvMainVideo():document.querySelector('video');"
                        + "if(v&&(!mp||!mp.seekTo||Math.abs((v.currentTime||0)-t)>1.5)){v.currentTime=t;}"
                        + "if(v&&v.paused&&!window.__stvUserPaused){try{var pp=v.play();if(pp&&pp.catch)pp.catch(function(){});}catch(e){}}"
                        + "}catch(e){}})()",
                null);
    }

    private static void seekTo(double target) {
        execSeek("var t=" + target + ";");
    }

    private static void cycleSpeed(final Activity a) {
        float[] speeds = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        int next = 2;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - currentPlaybackSpeed) < 0.05f) {
                next = (i + 1) % speeds.length;
                break;
            }
        }
        setSpeed(speeds[next]);
        resetAutoHide();
    }

    static void setSpeed(float speed) {
        currentPlaybackSpeed = speed;
        if (speedBtn != null) speedBtn.setText(currentPlaybackSpeed + "x");
        flash(currentPlaybackSpeed + "\u00D7");
        if (web != null) {
            web.evaluateJavascript("var v=document.querySelector('video');if(v){v.playbackRate=" + currentPlaybackSpeed + ";}", null);
        }
    }

    /** Reads the player's caption tracks (incl. auto-generated); retries while the captions module loads. */
    private static void fetchCaptionTracks(final Activity a, final int attempt, final boolean forcePicker) {
        if (web == null) return;
        if (attempt == 0) flash("Loading captions\u2026");
        web.evaluateJavascript(JS_CC_TRACKS, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String res) {
                org.json.JSONArray arr = null;
                try {
                    Object o = new org.json.JSONTokener(res == null ? "null" : res).nextValue();
                    if (o instanceof String && ((String) o).length() > 0) arr = new org.json.JSONArray((String) o);
                } catch (Throwable ignored) {}
                if (arr == null || arr.length() == 0) {
                    if (attempt < 5) {
                        UI_HANDLER.postDelayed(new Runnable() { @Override public void run() { fetchCaptionTracks(a, attempt + 1, forcePicker); } }, 600);
                    } else {
                        flash("No captions for this video");
                    }
                    return;
                }
                final int n = arr.length();
                final String[] codes = new String[n];
                final String[] names = new String[n + 1];
                for (int i = 0; i < n; i++) {
                    org.json.JSONObject t = arr.optJSONObject(i);
                    codes[i] = t == null ? "" : t.optString("c", "");
                    names[i] = t == null ? "?" : t.optString("n", codes[i]);
                }
                names[n] = "Off";
                if (n == 1 && !forcePicker) { setCaptions(codes[0]); return; }
                try {
                    int checked = n;
                    if (captionsOn) for (int i = 0; i < n; i++) if (codes[i].equals(captionLang)) { checked = i; break; }
                    android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(a)
                            .setTitle("Captions")
                            .setSingleChoiceItems(names, checked, new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(android.content.DialogInterface d, int which) {
                                    setCaptions(which < n ? codes[which] : null);
                                    d.dismiss();
                                }
                            })
                            .create();
                    ClaudeHome.attachTvSettingsKey(dlg, a);
                    ClaudeDialog.show(dlg);
                } catch (Throwable t) { setCaptions(codes[0]); }
            }
        });
    }

    /** lang == null turns captions off; otherwise selects that languageCode track and turns captions on. */
    private static void setCaptions(String lang) {
        captionsOn = lang != null;
        if (lang != null) captionLang = lang;
        if (ccBtn != null) ccBtn.setSelected(captionsOn);
        flash(captionsOn ? "Captions ON" : "Captions OFF");
        if (web == null) return;
        String l = lang == null ? "" : lang.replace("\\", "").replace("'", "");
        web.evaluateJavascript("(function(){try{var p=document.getElementById('movie_player');if(!p||!p.setOption)return;"
                + (lang == null
                    ? "p.setOption('captions','track',{});try{p.unloadModule('captions');}catch(e){}"
                    : "try{p.loadModule('captions');}catch(e){}var tl=[];try{tl=p.getOption('captions','tracklist',{includeAsr:true})||[];}catch(e){}if(!tl.length){try{tl=p.getOption('captions','tracklist')||[];}catch(e){}}var k=tl[0];for(var i=0;i<tl.length;i++){if(tl[i].languageCode=='" + l + "'){k=tl[i];break;}}if(k)p.setOption('captions','track',k);")
                + "}catch(e){}})()", null);
    }

    private static void cycleFit() {
        fitMode = (fitMode + 1) % FIT_COUNT;
        applyFitMode();
        resetAutoHide();
    }

    static void setStretch(boolean stretch) {
        fitMode = stretch ? 2 : 0;      // TRUE must be real Stretch (CSS fill), not Fill/cover
        applyFitMode();
    }

    private static void applyFitMode() {
        String modeName = fitMode == 0 ? "Fit" : fitMode == 1 ? "Fill" : fitMode == 2 ? "Stretch" : fitMode == 3 ? "Zoom" : "Zoom+";
        String cssFit = fitMode == 0 ? "contain" : fitMode == 2 ? "fill" : "cover";
        String scale = fitMode == 3 ? "1.25" : fitMode == 4 ? "1.5" : "1";
        if (fitBtn != null) { fitBtn.setText("\u26F6"); }   // owner 2026-12-10: ratio button shows only the crystal frame icon, no "Stretch/Fit/Zoom" text
        if (web != null) {
            web.evaluateJavascript("window.__stvFit='" + cssFit + "';document.documentElement.style.setProperty('--stv-fit','" + cssFit + "');document.documentElement.style.setProperty('--stvz','" + scale + "');var v=document.querySelector('video');if(v){v.style.setProperty('object-fit','" + cssFit + "','important');}", null);
        }
    }

    // ---- owner 2026-11-29: the home music widget also plays / pauses / steps YT Music after the YouTube screen is left ----
    private static String musicId, musicTitle, lastMediaTitle;
    private static android.webkit.WebView bgMusic;
    private static volatile boolean bgMusicPlaying;

    /** While the YouTube screen shows YT Music: every 2.5 s remember the current track (id + title) for the home widget. */
    private static final Runnable MUSIC_POLL = new Runnable() {
        @Override public void run() {
            try {
                if (!showing() || web == null) return;
                String cu = String.valueOf(web.getUrl());
                if (cu.contains("music.youtube.com") && !currentVideoPaused) {
                    web.evaluateJavascript("(function(){try{var id='';var a=document.querySelector('ytmusic-player-bar a[href*=\"watch?v=\"]');"
                            + "if(a){var m=a.href.match(/v=([A-Za-z0-9_-]{5,20})/);if(m)id=m[1];}"
                            + "if(!id){var p=document.getElementById('movie_player');if(p&&p.getVideoData)id=p.getVideoData().video_id||'';}"
                            + "if(!id){var q=location.search.match(/v=([A-Za-z0-9_-]{5,20})/);if(q)id=q[1];}"
                            + "var t=document.querySelector('ytmusic-player-bar .title');return id+'|'+(t?t.textContent:'');}catch(e){return '|';}})()",
                            new android.webkit.ValueCallback<String>() {
                                @Override public void onReceiveValue(String r) {
                                    if (r == null) return;
                                    r = r.replace("\"", "");
                                    int i = r.indexOf('|');
                                    if (i < 5) return;
                                    String id = r.substring(0, i);
                                    if (!id.matches("[A-Za-z0-9_-]{5,20}")) return;
                                    musicId = id;
                                    String t = r.substring(i + 1).trim();
                                    if (t.length() > 0) musicTitle = t;
                                }
                            });
                }
            } catch (Throwable ignore) {}
            UI_HANDLER.postDelayed(this, 2500);
        }
    };

    public static boolean hasMusicResume() { return bgMusic != null || musicId != null; }
    public static boolean bgMusicPlaying() { return bgMusic != null && bgMusicPlaying; }
    public static String bgMusicTitle() { return musicTitle != null && !musicTitle.isEmpty() ? musicTitle : "YouTube Music"; }

    private static final String YT_MUSIC_ADBLOCK_JS = BANANA_CORE_JS + "\n"
            + "(function(){try{"
            + "if(!document.getElementById('__stv_bgm_css')){"
            + "  var st=document.createElement('style');st.id='__stv_bgm_css';"
            + "  st.textContent='ytmusic-mealbar-promo-renderer,ytmusic-statement-banner-renderer,[is-ads],.ytp-ad-module,.video-ads,.ytp-ad-player-overlay,.ytp-ad-overlay-container{display:none!important;}';"
            + "  (document.head||document.documentElement).appendChild(st);"
            + "}"
            + "if(!window.__stvBgmLoop){window.__stvBgmLoop=1;setInterval(function(){try{"
            + "  var mp=document.getElementById('movie_player');var v=document.querySelector('video,audio');"
            + "  var ad=!!(mp&&(mp.classList.contains('ad-showing')||mp.classList.contains('ad-interrupting')))||!!document.querySelector('.ad-showing,.ad-interrupting');"
            + "  if(ad){var sk=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');if(sk&&!sk.disabled)try{sk.click();}catch(e){}try{if(mp&&mp.skipAd)mp.skipAd();}catch(e){}if(v){if(!v.__bgmAd){v.__bgmAd=true;v.__bgmMuted=!!v.muted;}v.muted=true;try{v.playbackRate=4;}catch(e){}if(v.paused)try{v.play();}catch(e){}}}"
            + "  else if(v&&v.__bgmAd){v.muted=!!v.__bgmMuted;try{v.playbackRate=1;}catch(e){}v.__bgmAd=false;}"
            + "}catch(e){}},350);}"
            + "}catch(e){}})();";

    private static void startBgMusic(final Activity a) {
        if (a == null || musicId == null || a.isFinishing() || a.isDestroyed()) return;
        releaseBgMusic();
        try {
            ensureServiceWorkerFilter();
            final android.webkit.WebView w = new android.webkit.WebView(a);
            android.webkit.WebSettings s = w.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            try { String ua = resolveUa(a); if (ua != null && !ua.isEmpty()) s.setUserAgentString(ua); } catch (Throwable ignore) {}
            CookieManager.getInstance().setAcceptCookie(true);
            w.setWebViewClient(new android.webkit.WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(android.webkit.WebView v, WebResourceRequest r) {
                    if (r != null && r.getUrl() != null) {
                        String raw = r.getUrl().toString();
                        if (!isAuthUrl(raw) && isAd(raw)) return adBlockResponse(raw);
                    }
                    return super.shouldInterceptRequest(v, r);
                }
                @Override public void onPageStarted(android.webkit.WebView v, String url, android.graphics.Bitmap f) {
                    v.evaluateJavascript(BANANA_CORE_JS, null);
                }
                @Override public void onPageFinished(android.webkit.WebView v, String url) {
                    v.evaluateJavascript(YT_MUSIC_ADBLOCK_JS, null);
                    final String js = YT_MUSIC_ADBLOCK_JS + "try{var v=document.querySelector('video,audio');if(v&&!document.querySelector('.ad-showing,.ad-interrupting')){v.muted=false;var p=v.play();if(p&&p.catch)p.catch(function(){});}}catch(e){}";
                    for (int d : new int[]{800, 2000, 4000}) v.postDelayed(new Runnable() { @Override public void run() { try { if (bgMusic != null) bgMusic.evaluateJavascript(js, null); } catch (Throwable ignore) {} } }, d);
                    bgMusicPlaying = true;
                }
            });
            ((ViewGroup) a.getWindow().getDecorView()).addView(w, new FrameLayout.LayoutParams(2, 2, Gravity.BOTTOM | Gravity.LEFT));
            bgMusic = w;
            bgMusicPlaying = true;
            w.loadUrl("https://music.youtube.com/watch?v=" + musicId);
        } catch (Throwable t) {
            android.util.Log.w("ClaudeYtWeb", "bg music start failed: " + t);
        }
    }

    public static void releaseBgMusic() {
        final android.webkit.WebView w = bgMusic;
        bgMusic = null;
        bgMusicPlaying = false;
        if (w == null) return;
        try {
            w.evaluateJavascript("try{var v=document.querySelector('video');if(v)v.pause();}catch(e){}", null);
            w.loadUrl("about:blank");
            if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
            w.destroy();
        } catch (Throwable ignore) {}
    }

    private static void bgMusicTitleRefresh() {
        final android.webkit.WebView w = bgMusic;
        if (w == null) return;
        w.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    if (bgMusic != w) return;
                    w.evaluateJavascript("document.title", new android.webkit.ValueCallback<String>() {
                        @Override public void onReceiveValue(String r) {
                            if (r == null) return;
                            r = r.replace("\"", "").replace(" - YouTube Music", "").trim();
                            if (r.length() > 0 && !r.equals("null") && !r.equals("YouTube Music")) musicTitle = r;
                        }
                    });
                } catch (Throwable ignore) {}
            }
        }, 2500);
    }

    public static void bgMusicToggle(Activity a) {
        if (bgMusic == null) { startBgMusic(a); bgMusicTitleRefresh(); return; }
        bgMusic.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return 'none';if(v.paused){v.play();return 'play';}v.pause();return 'pause';})()",
                new android.webkit.ValueCallback<String>() {
                    @Override public void onReceiveValue(String r) { bgMusicPlaying = r != null && r.contains("play"); }
                });
    }

    public static void bgMusicStep(Activity a, int dir) {
        if (bgMusic == null) { startBgMusic(a); bgMusicTitleRefresh(); return; }
        bgMusic.evaluateJavascript("try{var b=document.querySelector('" + (dir > 0 ? ".next-button" : ".previous-button") + "');if(b)b.click();var v=document.querySelector('video');if(v&&v.paused)v.play();}catch(e){}", null);
        bgMusicPlaying = true;
        bgMusicTitleRefresh();
    }

    private static void updatePlaybackUI(String title) {
        if (title != null && !title.isEmpty()) lastMediaTitle = title;
        if (titleText != null && title != null && !title.isEmpty() && !android.text.TextUtils.equals(titleText.getText(), title)) {
            titleText.setText(title);
        }
        String pSym = currentVideoPaused ? "\u25B6" : "\u275A\u275A";
        if (playBtn != null && !android.text.TextUtils.equals(playBtn.getText(), pSym)) {
            playBtn.setText(pSym);
        }
        String mSym = currentVideoMuted ? "\uD83D\uDD07" : "\uD83D\uDD0A";
        if (muteBtn != null && !android.text.TextUtils.equals(muteBtn.getText(), mSym)) {
            muteBtn.setText(mSym);
        }
        if (timeText != null && !isTrackingSeekBar) {
            if (currentVideoDuration > 0 && !Double.isNaN(currentVideoDuration) && !Double.isInfinite(currentVideoDuration)) {
                timeText.setText(formatTime(currentVideoTime) + " / " + formatTime(currentVideoDuration));
                if (timeSeekBar != null) {
                    int progress = Math.max(0, Math.min(1000, (int) ((currentVideoTime / currentVideoDuration) * 1000)));
                    timeSeekBar.setProgress(progress);
                }
            } else {
                timeText.setText("00:00 / 00:00");
                if (timeSeekBar != null) timeSeekBar.setProgress(0);
            }
        }
    }

    private static String formatTime(double seconds) {
        if (seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) seconds = 0;
        int total = (int) seconds;
        int h = total / 3600;
        int m = (total % 3600) / 60;
        int s = total % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                     : String.format(java.util.Locale.US, "%02d:%02d", m, s);
    }

    /**
     * Banana-style player button: a plain white line icon, no box. The icon is chosen from the button's text
     * (the text itself is not drawn), so the existing setText() calls switch play/pause, mute, lock and so on.
     */
    static final class IconText extends TextView {      // shared with the IPTV player (same Banana look)
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final android.graphics.Path triPath = new android.graphics.Path();
        private final RectF tmpRect = new RectF();
        private final RectF tmpRect2 = new RectF();
        private android.graphics.LinearGradient bgGrad, sheenGrad, botGrad, rimGrad;
        private final android.graphics.Path orbClip = new android.graphics.Path();
        private float bgGradCy = -1f, bgGradRad = -1f;
        private float prefGlyphRatio = 0.26f;
        private float idleAlpha = 1f;
        private boolean cachedSel, cachedFoc, cachedPlay;
        IconText(Context c) {
            super(c);
            setTextColor(0x00000000);
            setTextSize(1);
            int s = Math.round(46 * c.getResources().getDisplayMetrics().density);
            setMinWidth(s);
            setMinHeight(s);
            setGravity(Gravity.CENTER);
            setClickable(true);
            setFocusable(true);
            setBackground(null);
        }
        void configure(int targetPx, float glyphRatio) {
            if (targetPx > 0) {
                setMinWidth(targetPx);
                setMinHeight(targetPx);
                setMinimumWidth(targetPx);
                setMinimumHeight(targetPx);
            }
            if (glyphRatio > 0f) {
                prefGlyphRatio = glyphRatio;
            }
            invalidate();
        }
        void setIdleAlpha(float alpha) {
            idleAlpha = Math.max(0.1f, Math.min(1f, alpha));
            if (!isFocused() && !isPressed()) {
                setAlpha(idleAlpha);
            }
        }
        @Override protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
            invalidate();
            float sc = gainFocus ? 1.09f : 1f;
            float al = gainFocus ? 1f : idleAlpha;
            animate().scaleX(sc).scaleY(sc).alpha(al).setDuration(110).start();
        }
        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (ev != null) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    animate().scaleX(0.92f).scaleY(0.92f).alpha(1f).setDuration(80).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    float sc = isFocused() ? 1.09f : 1f;
                    float al = isFocused() ? 1f : idleAlpha;
                    animate().scaleX(sc).scaleY(sc).alpha(al).setDuration(140).start();
                }
            }
            return super.onTouchEvent(ev);
        }
        private final Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override protected void onDraw(Canvas cv) {
            String t = String.valueOf(getText());
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            float den = getResources().getDisplayMetrics().density;
            float rad = Math.min(w, h) / 2f - 2f * den;
            boolean isSel = isSelected(), isFoc = isFocused(), isHero = "\u25B6".equals(t) || "\u275A\u275A".equals(t);
            if (rad > 4f) {
                if (bgGrad == null || bgGradCy != cy || bgGradRad != rad || cachedSel != isSel || cachedFoc != isFoc || cachedPlay != isHero) {
                    bgGradCy = cy;
                    bgGradRad = rad;
                    cachedSel = isSel;
                    cachedFoc = isFoc;
                    cachedPlay = isHero;
                    orbClip.reset();
                    orbClip.addCircle(cx, cy, rad, android.graphics.Path.Direction.CW);
                    int cTop = isFoc ? 0x18ffffff : isSel ? 0x12ffffff : 0x0affffff;
                    int cMid = isFoc ? 0x0effffff : isSel ? 0x08ffffff : 0x04ffffff;
                    int cBot = 0x00ffffff;
                    bgGrad = new android.graphics.LinearGradient(cx - rad * 0.45f, cy - rad, cx + rad * 0.45f, cy + rad,
                            new int[]{cTop, cMid, cBot}, new float[]{0f, 0.52f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                    sheenGrad = new android.graphics.LinearGradient(0, cy - rad, 0, cy - rad * 0.02f,
                            new int[]{0x22ffffff, 0x06ffffff, 0x00ffffff}, new float[]{0f, 0.46f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                    botGrad = new android.graphics.LinearGradient(0, cy + rad * 0.22f, 0, cy + rad,
                            0x00ffffff, 0x0cffffff, android.graphics.Shader.TileMode.CLAMP);
                    int rTop = isFoc ? 0xf6ffffff : isSel ? 0xeeffc107 : isHero ? 0xd8ffffff : 0x98ffffff;
                    int rMid = isFoc ? 0xc8ffffff : isSel ? 0xddffc107 : isHero ? 0x88ffffff : 0x48ffffff;
                    int rBot = isFoc ? 0xe8ffffff : isSel ? 0xddffc107 : isHero ? 0xb0ffffff : 0x70ffffff;
                    rimGrad = new android.graphics.LinearGradient(0, cy - rad, 0, cy + rad,
                            new int[]{rTop, rMid, rBot}, new float[]{0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                }
                if (isFoc) {
                    bgP.setShader(null);
                    bgP.setStyle(Paint.Style.STROKE);
                    bgP.setStrokeWidth(Math.max(2f, 2.4f * den));
                    bgP.setColor(0x50ffffff);
                    cv.drawCircle(cx, cy, rad + 1.2f * den, bgP);
                }
                bgP.setStyle(Paint.Style.FILL);
                bgP.setShader(bgGrad);
                cv.drawCircle(cx, cy, rad, bgP);
                cv.save();
                cv.clipPath(orbClip);
                bgP.setShader(sheenGrad);
                tmpRect.set(cx - rad * 0.92f, cy - rad * 1.02f, cx + rad * 0.92f, cy - rad * 0.02f);
                cv.drawOval(tmpRect, bgP);
                bgP.setShader(botGrad);
                tmpRect.set(cx - rad * 0.8f, cy + rad * 0.28f, cx + rad * 0.8f, cy + rad * 1.05f);
                cv.drawOval(tmpRect, bgP);
                cv.restore();
                bgP.setStyle(Paint.Style.STROKE);
                bgP.setStrokeWidth(Math.max(1.2f, (isFoc ? 2.2f : 1.2f) * den));
                bgP.setShader(rimGrad);
                cv.drawCircle(cx, cy, rad, bgP);
                bgP.setShader(null);
                bgP.setStyle(Paint.Style.FILL);
            }
            float r = Math.min(w, h) * prefGlyphRatio;
            p.setColor(Color.WHITE);
            p.setStrokeWidth(Math.max(3f, r * 0.17f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setShadowLayer(5f, 0f, 1f, isSel ? 0xb8000000 : 0x88000000);
            path.reset();
            if (t.startsWith("\u2190")) {                                   // back arrow
                stroke();
                cv.drawLine(cx + r, cy, cx - r, cy, p);
                cv.drawLine(cx - r, cy, cx - r * 0.35f, cy - r * 0.65f, p);
                cv.drawLine(cx - r, cy, cx - r * 0.35f, cy + r * 0.65f, p);
            } else if (t.startsWith("\u27F2")) {                            // loop: two arrows round a box
                stroke();
                tmpRect.set(cx - r, cy - r * 0.6f, cx + r, cy + r * 0.6f);
                cv.drawLine(tmpRect.left, cy + r * 0.1f, tmpRect.left, tmpRect.top, p); cv.drawLine(tmpRect.left, tmpRect.top, tmpRect.right - r * 0.2f, tmpRect.top, p);
                cv.drawLine(tmpRect.right, cy - r * 0.1f, tmpRect.right, tmpRect.bottom, p); cv.drawLine(tmpRect.right, tmpRect.bottom, tmpRect.left + r * 0.2f, tmpRect.bottom, p);
                fill();
                tri(cv, tmpRect.right, tmpRect.top, -1, r * 0.35f, true);
                tri(cv, tmpRect.left, tmpRect.bottom, 1, r * 0.35f, true);
            } else if (t.startsWith("\u292E")) {                            // shuffle: two crossing arrows
                stroke();
                cv.drawLine(cx - r, cy - r * 0.6f, cx + r * 0.7f, cy + r * 0.6f, p);
                cv.drawLine(cx - r, cy + r * 0.6f, cx + r * 0.7f, cy - r * 0.6f, p);
                fill();
                tri(cv, cx + r * 0.75f, cy - r * 0.6f, 1, r * 0.35f, true);
                tri(cv, cx + r * 0.75f, cy + r * 0.6f, 1, r * 0.35f, true);
            } else if (t.startsWith("\u2630")) {                            // recommended: stack of video cards
                stroke();
                tmpRect.set(cx - r, cy - r * 0.75f, cx + r * 0.35f, cy + r * 0.25f);
                cv.drawRoundRect(tmpRect, r * 0.12f, r * 0.12f, p);
                cv.drawLine(cx - r * 0.6f, cy + r * 0.62f, cx + r * 0.75f, cy + r * 0.62f, p);
                cv.drawLine(cx + r * 0.75f, cy - r * 0.35f, cx + r * 0.75f, cy + r * 0.62f, p);
                fill();
                path.moveTo(cx - r * 0.5f, cy - r * 0.5f); path.lineTo(cx - r * 0.05f, cy - r * 0.25f); path.lineTo(cx - r * 0.5f, cy); path.close();
                cv.drawPath(path, p);
            } else if (t.contains("x")) {                              // playback rate: gauge + the actual value tucked at the bottom
                stroke();
                float gy = cy - r * 0.34f, gr = r * 0.74f;
                tmpRect.set(cx - gr, gy - gr, cx + gr, gy + gr);
                cv.drawArc(tmpRect, 150f, 240f, false, p);
                for (int i = 0; i <= 4; i++) {
                    double ang = Math.toRadians(150 + i * 60);
                    cv.drawLine((float) (cx + Math.cos(ang) * gr * 0.70f), (float) (gy + Math.sin(ang) * gr * 0.70f),
                            (float) (cx + Math.cos(ang) * gr * 0.92f), (float) (gy + Math.sin(ang) * gr * 0.92f), p);
                }
                cv.drawLine(cx, gy, cx + gr * 0.55f, gy - gr * 0.5f, p);
                fill();
                cv.drawCircle(cx, gy, gr * 0.16f, p);
                p.clearShadowLayer();
                p.setColor(0xffffffff);
                p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
                float ts = Math.max(7.5f * den, r * 0.66f);
                p.setTextSize(ts);
                float safeW = Math.max(rad * 1.5f, r * 1.5f);
                while (p.measureText(t) > safeW && ts > 6f * den) { ts -= 0.5f; p.setTextSize(ts); }
                cv.drawText(t, cx, Math.min(cy + rad * 0.78f, cy + r * 1.45f), p);
            } else if (t.equals("HD") || t.equals("Auto") || t.equals("4K") || t.equals("2K") || t.matches("^[0-9]{3,4}p$")) {   // quality badge: shows the chosen resolution
                fill();
                tmpRect.set(cx - r * 1.25f, cy - r * 0.75f, cx + r * 1.25f, cy + r * 0.75f);
                cv.drawRoundRect(tmpRect, r * 0.22f, r * 0.22f, p);
                p.setColor(0xff000000); p.clearShadowLayer();
                p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
                float ts = r * 0.86f;
                p.setTextSize(ts);
                while (p.measureText(t) > r * 2.24f && ts > 5.5f * den) { ts -= 0.5f * den; p.setTextSize(ts); }
                Paint.FontMetrics fm = p.getFontMetrics();
                cv.drawText(t, cx, cy - (fm.ascent + fm.descent) * 0.5f, p);
            } else if (t.equals("CC")) {                               // captions: outlined speech box with "CC"
                stroke();
                float oldSw = p.getStrokeWidth();
                p.setStrokeWidth(Math.max(2f, r * 0.14f));
                tmpRect.set(cx - r * 1.05f, cy - r * 0.76f, cx + r * 1.05f, cy + r * 0.76f);
                cv.drawRoundRect(tmpRect, r * 0.24f, r * 0.24f, p);
                p.setStrokeWidth(oldSw);
                fill();
                p.setTextSize(r * 0.90f); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
                Paint.FontMetrics fm = p.getFontMetrics();
                cv.drawText("CC", cx, cy - (fm.ascent + fm.descent) * 0.5f, p);
            } else if (t.equals("PIP")) {                              // picture in picture
                stroke();
                tmpRect.set(cx - r * 1.1f, cy - r * 0.8f, cx + r * 1.1f, cy + r * 0.8f);
                cv.drawRoundRect(tmpRect, r * 0.15f, r * 0.15f, p);
                fill();
                tmpRect2.set(cx + r * 0.05f, cy + r * 0.05f, cx + r * 0.8f, cy + r * 0.55f);
                cv.drawRect(tmpRect2, p);
            } else if (t.startsWith("\u27F3")) {                            // rotate: tilted phone + arcs
                stroke();
                cv.save(); cv.rotate(-45, cx, cy);
                tmpRect.set(cx - r * 0.45f, cy - r * 0.85f, cx + r * 0.45f, cy + r * 0.85f);
                cv.drawRoundRect(tmpRect, r * 0.15f, r * 0.15f, p);
                cv.restore();
                tmpRect2.set(cx - r * 1.15f, cy - r * 1.15f, cx + r * 1.15f, cy + r * 1.15f);
                cv.drawArc(tmpRect2, 200, 50, false, p);
                cv.drawArc(tmpRect2, 20, 50, false, p);
            } else if (t.equals("\uD83D\uDD13") || t.equals("\uD83D\uDD12")) {             // lock / unlock
                stroke();
                boolean locked = t.equals("\uD83D\uDD12");
                float shLift = locked ? 0f : r * 0.12f;
                float shW = r * 0.38f;
                tmpRect.set(cx - shW, cy - r * 0.86f - shLift, cx + shW, cy - r * 0.06f - shLift);
                cv.drawArc(tmpRect, 180, 180, false, p);
                cv.drawLine(tmpRect.right, cy - r * 0.46f - shLift, tmpRect.right, cy - r * 0.08f, p);
                if (locked) cv.drawLine(tmpRect.left, cy - r * 0.46f, tmpRect.left, cy - r * 0.08f, p);
                tmpRect2.set(cx - r * 0.68f, cy - r * 0.08f, cx + r * 0.68f, cy + r * 0.86f);
                cv.drawRoundRect(tmpRect2, r * 0.16f, r * 0.16f, p);
                fill();
                cv.drawCircle(cx, cy + r * 0.39f, r * 0.13f, p);
            } else if (t.equals("\uD83D\uDD0A") || t.equals("\uD83D\uDD07")) {             // speaker
                fill();
                path.moveTo(cx - r, cy - r * 0.35f); path.lineTo(cx - r * 0.55f, cy - r * 0.35f); path.lineTo(cx - r * 0.05f, cy - r * 0.85f);
                path.lineTo(cx - r * 0.05f, cy + r * 0.85f); path.lineTo(cx - r * 0.55f, cy + r * 0.35f); path.lineTo(cx - r, cy + r * 0.35f); path.close();
                cv.drawPath(path, p);
                stroke();
                if (t.equals("\uD83D\uDD07")) {
                    cv.drawLine(cx + r * 0.3f, cy - r * 0.4f, cx + r * 1.0f, cy + r * 0.4f, p);
                    cv.drawLine(cx + r * 1.0f, cy - r * 0.4f, cx + r * 0.3f, cy + r * 0.4f, p);
                } else {
                    tmpRect.set(cx - r * 0.25f, cy - r * 0.5f, cx + r * 0.55f, cy + r * 0.5f);
                    cv.drawArc(tmpRect, -55, 110, false, p);
                    tmpRect2.set(cx - r * 0.45f, cy - r * 0.95f, cx + r * 1.0f, cy + r * 0.95f);
                    cv.drawArc(tmpRect2, -55, 110, false, p);
                }
            } else if (t.equals("\u23EE") || t.equals("\u23ED")) {              // prev / next
                fill();
                if (t.equals("\u23EE")) {
                    cv.drawRect(cx - r * 0.80f, cy - r * 0.74f, cx - r * 0.52f, cy + r * 0.74f, p);
                    path.reset();
                    path.moveTo(cx - r * 0.44f, cy); path.lineTo(cx + r * 0.74f, cy - r * 0.74f); path.lineTo(cx + r * 0.74f, cy + r * 0.74f); path.close();
                    cv.drawPath(path, p);
                } else {
                    path.reset();
                    path.moveTo(cx - r * 0.74f, cy - r * 0.74f); path.lineTo(cx + r * 0.44f, cy); path.lineTo(cx - r * 0.74f, cy + r * 0.74f); path.close();
                    cv.drawPath(path, p);
                    cv.drawRect(cx + r * 0.52f, cy - r * 0.74f, cx + r * 0.80f, cy + r * 0.74f, p);
                }
            } else if (t.equals("\u23EA") || t.equals("\u23E9")) {              // double triangles
                fill();
                int d = t.equals("\u23E9") ? 1 : -1;
                for (int k = 0; k < 2; k++) {
                    float x0 = cx + d * (k == 0 ? -r * 0.85f : 0);
                    path.reset();
                    path.moveTo(x0, cy - r * 0.7f); path.lineTo(x0 + d * r * 0.85f, cy); path.lineTo(x0, cy + r * 0.7f); path.close();
                    cv.drawPath(path, p);
                }
            } else if (t.equals("\u25B6")) {
                fill();
                path.moveTo(cx - r * 0.52f, cy - r * 0.88f); path.lineTo(cx + r * 0.88f, cy); path.lineTo(cx - r * 0.52f, cy + r * 0.88f); path.close();
                cv.drawPath(path, p);
            } else if (t.equals("\u275A\u275A")) {
                fill();
                float barR = r * 0.14f;
                tmpRect.set(cx - r * 0.68f, cy - r * 0.82f, cx - r * 0.18f, cy + r * 0.82f);
                cv.drawRoundRect(tmpRect, barR, barR, p);
                tmpRect2.set(cx + r * 0.18f, cy - r * 0.82f, cx + r * 0.68f, cy + r * 0.82f);
                cv.drawRoundRect(tmpRect2, barR, barR, p);
            } else if (t.equals("Z+") || t.equals("Z-")) {              // zoom in / zoom out
                stroke();
                float zr = r * 0.72f, zcx = cx - r * 0.12f, zcy = cy - r * 0.12f;
                cv.drawCircle(zcx, zcy, zr, p);
                cv.drawLine(zcx + zr * 0.72f, zcy + zr * 0.72f, cx + r * 0.96f, cy + r * 0.96f, p);
                float pr = zr * 0.48f;
                cv.drawLine(zcx - pr, zcy, zcx + pr, zcy, p);
                if (t.equals("Z+")) cv.drawLine(zcx, zcy - pr, zcx, zcy + pr, p);
            } else if (t.equals("\u26F6")) {                            // aspect ratio: premium four-corner bracket icon
                stroke();
                float q = r * 0.88f, arm = r * 0.42f;
                cv.drawLine(cx - q, cy - q + arm, cx - q, cy - q, p); cv.drawLine(cx - q, cy - q, cx - q + arm, cy - q, p);
                cv.drawLine(cx + q - arm, cy - q, cx + q, cy - q, p); cv.drawLine(cx + q, cy - q, cx + q, cy - q + arm, p);
                cv.drawLine(cx - q, cy + q - arm, cx - q, cy + q, p); cv.drawLine(cx - q, cy + q, cx - q + arm, cy + q, p);
                cv.drawLine(cx + q - arm, cy + q, cx + q, cy + q, p); cv.drawLine(cx + q, cy + q, cx + q, cy + q - arm, p);
            } else {                                                   // video fit: frame with corner marks
                stroke();
                float frW = r * 0.95f, frH = r * 0.64f, frCy = t.isEmpty() ? cy : cy - r * 0.34f;
                tmpRect.set(cx - frW, frCy - frH, cx + frW, frCy + frH);
                cv.drawRoundRect(tmpRect, r * 0.14f, r * 0.14f, p);
                float a = r * 0.32f, x1 = cx - frW * 0.56f, y1 = frCy - frH * 0.52f, x2 = cx + frW * 0.56f, y2 = frCy + frH * 0.52f;
                cv.drawLine(x1, y1, x1 + a, y1, p); cv.drawLine(x1, y1, x1, y1 + a, p);
                cv.drawLine(x2, y2, x2 - a, y2, p); cv.drawLine(x2, y2, x2, y2 - a, p);
                if (!t.isEmpty()) {
                    // current ratio mode label neatly tucked inside the circular orb rim
                    fill(); p.clearShadowLayer();
                    float ts = Math.max(7.5f * den, r * 0.52f);
                    p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(ts);
                    float safeW = Math.max(r * 1.4f, rad * 1.44f);
                    while (p.measureText(t) > safeW && ts > 6f * den) {
                        ts -= 0.5f * den;
                        p.setTextSize(ts);
                    }
                    p.setShadowLayer(4f, 0f, 1f, 0xcc000000);
                    cv.drawText(t, cx, Math.min(cy + rad * 0.68f, cy + r * 0.98f), p);
                }
            }
        }
        private void stroke() { p.setStyle(Paint.Style.STROKE); }
        private void fill() { p.setStyle(Paint.Style.FILL); }
        private void tri(Canvas cv, float x, float y, int dir, float s, boolean horiz) {
            triPath.reset();
            triPath.moveTo(x - dir * s * 0.2f, y - s); triPath.lineTo(x + dir * s, y); triPath.lineTo(x - dir * s * 0.2f, y + s); triPath.close();
            cv.drawPath(triPath, p);
        }
    }

    private static TextView makeIconButton(Context c, String text, int size) {
        IconText tv = new IconText(c);
        tv.configure(0, Math.max(0.22f, Math.min(0.32f, 0.26f * (size / 15f))));
        tv.setText(text);
        return tv;
    }

    private static TextView makeCircleButton(Context c, String text, int size, int diameter) {
        IconText tv = new IconText(c);
        tv.configure(diameter, Math.max(0.24f, Math.min(0.33f, 0.26f * (size / 22f))));
        tv.setText(text);
        return tv;
    }

    private static void hideCustomView() {
        ClaudeYt.portraitRequested = false;
        final View oldView = customView;
        final WebChromeClient.CustomViewCallback oldCb = customCb;
        customView = null;
        customCb = null;
        try {
            if (oldView != null && oldView.getParent() instanceof ViewGroup) {
                ((ViewGroup) oldView.getParent()).removeView(oldView);
            }
            if (oldCb != null) {
                oldCb.onCustomViewHidden();
            }
        } catch (Throwable ignore) {}
        String curU = null;
        try { if (web != null) curU = web.getUrl(); } catch (Throwable ignore) {}
        if ((curU != null && curU.contains("/watch")) || (lastUrl != null && lastUrl.contains("/watch"))) {
            if (mediaRemoteView != null) mediaRemoteView.bringToFront();
        } else {
            hideMediaRemote();
        }
        if (web != null) {
            web.setVisibility(View.VISIBLE);
            web.evaluateJavascript("try{var v=document.querySelector('video');if(v)v.pause();}catch(e){}", null);
        }
    }

    /** Handles D-Pad / TV Remote navigation inside Banana Browser & its 3-button scroll overlay. */
    static boolean handleRemoteKey(Activity a, android.view.KeyEvent e) {
        if (!showing()) return false;
        int code = e.getKeyCode();
        int action = e.getAction();
        if (mediaRemoteView != null) {
            boolean mrKey = code == android.view.KeyEvent.KEYCODE_MENU
                    || code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER
                    || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                    || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                    || code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE || code == android.view.KeyEvent.KEYCODE_SPACE
                    || code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_MEDIA_REWIND
                    || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || code == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    || code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || code == android.view.KeyEvent.KEYCODE_CHANNEL_UP
                    || code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN
                    || code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
            if (!mrKey) return false;
            boolean isDpadOrOk = code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                    || code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER
                    || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (isLocked && isDpadOrOk) {
                if (!isControlsVisible) {
                    if (action == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) toggleControlsVisibility();
                    return true;
                }
                if (lockBtn != null && !lockBtn.isFocused()) {
                    if (action == android.view.KeyEvent.ACTION_DOWN) lockBtn.requestFocus();
                    resetAutoHide();
                    return true;
                }
                resetAutoHide();
                return false;
            }
            if (!isLocked && isControlsVisible && isDpadOrOk) {
                resetAutoHide();
                View curFocus = mediaRemoteView.findFocus();
                if (curFocus != null && curFocus != mediaRemoteView) {
                    return false; // allow TV D-Pad navigation and OK clicks across HUD buttons, SeekBar, and Up Next
                }
                if (action == android.view.KeyEvent.ACTION_DOWN && playBtn != null) playBtn.requestFocus();
                return true;
            }
            if (action != android.view.KeyEvent.ACTION_DOWN) return true;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_MEDIA_REWIND) {
                seekDelta(-10);
                flash("-10s");
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || code == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                seekDelta(10);
                flash("+10s");
                return true;
            }
            if (e.getRepeatCount() == 0) {
                if (code == android.view.KeyEvent.KEYCODE_MENU) {
                    ClaudeHome.openMenuHere(a);
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER
                        || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                        || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == android.view.KeyEvent.KEYCODE_SPACE) {
                    togglePlayPause();
                    if (!isControlsVisible) toggleControlsVisibility();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY) {
                    if (web != null) web.evaluateJavascript("try{window.__stvUserPaused=false;var v=document.querySelector('video');if(v&&v.paused)v.play();}catch(e){}", null);
                    if (playBtn != null) playBtn.setText("\u275A\u275A");
                    if (!isControlsVisible) toggleControlsVisibility();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE) {
                    if (web != null) web.evaluateJavascript("try{window.__stvUserPaused=true;var v=document.querySelector('video');if(v&&!v.paused)v.pause();}catch(e){}", null);
                    if (playBtn != null) playBtn.setText("\u25B6");
                    if (!isControlsVisible) toggleControlsVisibility();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || code == android.view.KeyEvent.KEYCODE_CHANNEL_UP) {
                    flash("Next  \u23ED");
                    if (shuffle) playRandom(); else playNext();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN) {
                    flash("\u23EE  Previous");
                    playPrevious();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                    toggleControlsVisibility();
                    return true;
                }
            }
            return true;
        }
        // Feed / Music / You WebView mode: allow media keys even when the 3-button overlay is focused
        boolean mediaKey = code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                || code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                || code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (mediaKey && web != null) {
            return ClaudeWebNav.key(web, e);
        }
        // Feed / Music / You WebView mode: D-Pad navigates the 3-button scroll overlay cleanly
        int curTab = navFocusTab;
        if (curTab < 0) {
            for (int i = 0; i < 4; i++) {
                if (navTabs[i] != null && navTabs[i].isFocused()) { curTab = i; break; }
            }
        }
        boolean onOverlay = curTab >= 0;
            if (onOverlay) {
                if (action != android.view.KeyEvent.ACTION_DOWN) return true;
                if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT && curTab > 0) {
                    navFocusTab = curTab - 1;
                    navTabs[navFocusTab].requestFocus();
                    updateNavHighlight(null);
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && curTab < 3) {
                    navFocusTab = curTab + 1;
                    navTabs[navFocusTab].requestFocus();
                    updateNavHighlight(null);
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_MENU) {
                    navFocusTab = -1;
                    if (web != null) web.requestFocus();
                    updateNavHighlight(null);
                    scheduleHideNavOverlay();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER
                        || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    navFocusTab = -1;
                    navTabs[curTab].performClick();
                    return true;
                }
                return true;
            }
        boolean navNextPrev = code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                || code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS;
        if (navNextPrev) {
            if (action == android.view.KeyEvent.ACTION_DOWN && web != null) {
                if (code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT) {
                    web.evaluateJavascript("(function(){var b=document.querySelector('ytmusic-player-bar .next-button,tp-yt-paper-icon-button.next-button,[aria-label*=\"Next\"]');if(b){b.click();return;}})()", null);
                } else {
                    web.evaluateJavascript("(function(){var b=document.querySelector('ytmusic-player-bar .previous-button,tp-yt-paper-icon-button.previous-button,[aria-label*=\"Previous\"]');if(b){b.click();return;}})()", null);
                }
            }
            return true;
        }
        if (action == android.view.KeyEvent.ACTION_DOWN) {
            if (code == android.view.KeyEvent.KEYCODE_MENU) {
                navFocusTab = activeNavTab;
                revealNavOverlay();
                updateNavHighlight(null);
                final LinearLayout targetTab = navTabs[activeNavTab];
                if (targetTab != null) targetTab.requestFocus();
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN || code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                revealNavOverlay();
            }
        }
        if (web != null && !onOverlay && ClaudeWebNav.key(web, e)) return true;
        return false;
    }

    // -------------------------------------------------------------------------
    // Embedded `You` Tab Support (hosted inside ClaudeYtNative)
    // -------------------------------------------------------------------------
    private static WebView embeddedWeb;
    private static FrameLayout embeddedHost;
    private static WebView embeddedPopup;
    private static TextView embeddedStatusTv;
    private static TextView embeddedAcctBtn;

    static void attachEmbedded(final Activity a, final FrameLayout host, boolean forceAccountChooser) {
        if (a == null || a.isFinishing() || a.isDestroyed() || host == null) return;
        embeddedHost = host;

        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            String all = cm.getCookie("https://m.youtube.com");
            String pref = "";
            if (all != null) for (String part : all.split(";\\s*")) if (part.startsWith("PREF=")) pref = part.substring(5);
            if (pref.matches(".*(^|&)f6=[^&]*.*")) pref = pref.replaceAll("(^|&)f6=[^&]*", "$1f6=400");
            else pref = pref.isEmpty() ? "f6=400" : pref + "&f6=400";
            cm.setCookie("https://m.youtube.com", "PREF=" + pref + "; domain=.youtube.com; path=/; max-age=63072000");
            cm.flush();
        } catch (Throwable ignore) {}

        final String acctUrl = YT_ACCT_CHOOSER_URL;
        final String libUrl = "https://m.youtube.com/feed/library";
        final String targetUrl = forceAccountChooser ? acctUrl : (!isSignedIn() ? YT_LOGIN_URL : libUrl);

        if (embeddedWeb != null && embeddedWeb.getParent() == host) {
            try { embeddedWeb.onResume(); } catch (Throwable ignore) {}
            updateEmbeddedHeader();
            if (forceAccountChooser) {
                embeddedWeb.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null);
                embeddedWeb.loadUrl(acctUrl);
            }
            return;
        }

        destroyEmbedded();
        embeddedHost = host;
        host.removeAllViews();

        float dp = a.getResources().getDisplayMetrics().density;
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // Compact frosted toolbar for You session (3D dark jewel glass, zero white haze)
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Math.round(14 * dp), Math.round(7 * dp), Math.round(14 * dp), Math.round(7 * dp));
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xf0131b2c, 0xf20a0f1c}));

        TextView backB = makeBarPill(a, "\u2190 Back", 0x26ffffff, 0x10ffffff, 0x78ffffff, dp);
        backB.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goBackEmbedded(); }
        });
        bar.addView(backB);

        embeddedStatusTv = new TextView(a);
        embeddedStatusTv.setTextColor(0xffe2e8f0);
        embeddedStatusTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        embeddedStatusTv.setTypeface(Typeface.DEFAULT_BOLD);
        embeddedStatusTv.setSingleLine(true);
        embeddedStatusTv.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        bar.addView(embeddedStatusTv, new LinearLayout.LayoutParams(0, -2, 1f));

        embeddedAcctBtn = makeBarPill(a, isSignedIn() ? "Switch Account" : "Sign In", 0x34ffffff, 0x18ffffff, 0x99ffffff, dp);
        embeddedAcctBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (embeddedWeb != null) {
                    embeddedWeb.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null);
                    embeddedWeb.loadUrl(acctUrl);
                }
            }
        });
        bar.addView(embeddedAcctBtn);

        TextView reloadB = makeBarPill(a, "Reload", 0x26ffffff, 0x10ffffff, 0x78ffffff, dp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.leftMargin = Math.round(8 * dp);
        reloadB.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (embeddedWeb != null) {
                    embeddedWeb.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null);
                    embeddedWeb.reload();
                }
            }
        });
        bar.addView(reloadB, rlp);

        wrap.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        final WebView w = new WebView(a);
        embeddedWeb = w;
        configureCommonSettings(w);
        ensureServiceWorkerFilter();
        registerDocStartAuthJs(w, a);
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (r != null && r.getUrl() != null) {
                    String raw = r.getUrl().toString();
                    if (isAuthUrl(raw)) return super.shouldInterceptRequest(v, r);
                    if (isAd(raw)) return adBlockResponse(raw);
                }
                return super.shouldInterceptRequest(v, r);
            }
            @Override public void onPageCommitVisible(WebView v, String url) {
                super.onPageCommitVisible(v, url);
                if (a.isFinishing() || a.isDestroyed()) return;
                if (isAuthUrl(url)) v.evaluateJavascript(buildAuthEnvJs(a), null);
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                if (url != null && url.startsWith("http") && !url.contains("about:blank")) lastUrl = url;
                if (isAuthFlowPath(url)) {
                    v.evaluateJavascript(buildAuthEnvJs(a), null);
                } else {
                    v.evaluateJavascript(BANANA_ENGINE_JS + "try{window.onbeforeunload=null;window.__stvDpadActive=false;if(document.body){document.body.classList.add('stv-touch');document.body.classList.remove('stv-dpad');}var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}catch(e){}", null);
                }
                updateEmbeddedHeader();
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (url != null && url.startsWith("http") && !url.contains("about:blank")) lastUrl = url;
                if (isAuthFlowPath(url)) {
                    v.evaluateJavascript(buildAuthEnvJs(a), null);
                    maybeRetryAuthBlocked(v, a);
                } else {
                    restoreMobileUa(v, a);
                    v.evaluateJavascript(BANANA_ENGINE_JS + "try{window.onbeforeunload=null;if(window.__stvAddCss)window.__stvAddCss();if(document.body&&!window.__stvDpadActive)document.body.classList.add('stv-touch');var r1=document.getElementById('stv-ring');if(r1&&!window.__stvDpadActive)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2&&!window.__stvDpadActive)r2.style.display='none';}catch(e){}", null);
                }
                updateEmbeddedHeader();
                try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
            }
            @Override public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                if (handler != null) try { handler.cancel(); } catch (Throwable ignore) {}
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl() == null ? "" : r.getUrl().toString();
                String ul = u.toLowerCase(java.util.Locale.ROOT);
                if (ul.startsWith("intent://") || ul.startsWith("market://") || ul.startsWith("vnd.youtube:")
                        || ul.contains("play.google.com/store/apps") || ul.contains("/redirect?")) {
                    return true;
                }
                if (!(u.startsWith("http://") || u.startsWith("https://"))) return true;
                if ((ul.startsWith("https://www.youtube.com/") || ul.startsWith("http://www.youtube.com/"))
                        && !ul.contains("/signin") && !ul.contains("/logout") && !ul.contains("/account") && !ul.contains("/embed")) {
                    String mobile = u.replaceFirst("(?i)^https?://www\\.youtube\\.com", "https://m.youtube.com")
                            .replaceAll("([?&])app=desktop(&|$)", "$1");
                    v.loadUrl(mobile);
                    return true;
                }
                if (ul.contains("youtube.com/shorts/")) {
                    java.util.regex.Matcher sm = java.util.regex.Pattern.compile("/shorts/([A-Za-z0-9_-]{5,20})").matcher(u);
                    if (sm.find()) {
                        v.loadUrl("https://m.youtube.com/watch?v=" + sm.group(1));
                        return true;
                    }
                }
                if (!isAllowedYtHost(u)) return true;   // foreign site: block, keep the JS bridge private
                return false;
            }
            @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                UI_HANDLER.post(new Runnable() {
                    @Override public void run() {
                        if (embeddedHost != null && !a.isFinishing() && !a.isDestroyed()) {
                            destroyEmbedded();
                            attachEmbedded(a, embeddedHost, false);
                        }
                    }
                });
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            private android.graphics.Bitmap emptyPoster;
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
                if (cm != null && cm.message() != null) {
                    String msg = cm.message();
                    if (msg.contains("YT_DIAG") || cm.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                        android.util.Log.w("ClaudeYtWeb", "[" + cm.messageLevel() + "] " + msg + " (" + cm.sourceId() + ":" + cm.lineNumber() + ")");
                    }
                }
                return super.onConsoleMessage(cm);
            }
            @Override public android.graphics.Bitmap getDefaultVideoPoster() {
                if (emptyPoster == null) emptyPoster = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                return emptyPoster;
            }
            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                try { result.confirm(); } catch (Throwable ignore) {}
                return true;
            }
            @Override public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                try { result.confirm(); } catch (Throwable ignore) {}
                return true;
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                if (embeddedHost == null || resultMsg == null || !(resultMsg.obj instanceof WebView.WebViewTransport)) return false;
                closeEmbeddedPopup();
                final WebView pw = new WebView(a);
                embeddedPopup = pw;
                configureCommonSettings(pw);
                registerDocStartAuthJs(pw, a);
                pw.getSettings().setSupportMultipleWindows(false);
                pw.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        String u = r.getUrl() == null ? "" : r.getUrl().toString();
                        return !(u.startsWith("http://") || u.startsWith("https://"));
                    }
                    @Override public void onPageCommitVisible(WebView v, String url) {
                        super.onPageCommitVisible(v, url);
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (isAuthUrl(url)) v.evaluateJavascript(buildAuthEnvJs(a), null);
                    }
                    @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (isAuthUrl(url)) v.evaluateJavascript(buildAuthEnvJs(a), null);
                    }
                    @Override public void onPageFinished(WebView v, String url) {
                        if (isAuthFlowPath(url)) {
                            v.evaluateJavascript(buildAuthEnvJs(a), null);
                            maybeRetryAuthBlocked(v, a);
                        } else {
                            restoreMobileUa(v, a);
                        }
                        try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
                        updateEmbeddedHeader();
                    }
                    @Override public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                        if (handler != null) try { handler.cancel(); } catch (Throwable ignore) {}
                    }
                });
                pw.setWebChromeClient(new WebChromeClient() {
                    @Override public void onCloseWindow(WebView window) { closeEmbeddedPopup(); }
                    @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                        try { result.confirm(); } catch (Throwable ignore) {}
                        return true;
                    }
                    @Override public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                        try { result.confirm(); } catch (Throwable ignore) {}
                        return true;
                    }
                });
                embeddedHost.addView(pw, new FrameLayout.LayoutParams(-1, -1));
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(pw);
                resultMsg.sendToTarget();
                return true;
            }
            @Override public void onCloseWindow(WebView window) {
                if (window == embeddedPopup) closeEmbeddedPopup();
            }
        });
        w.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (ev != null && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    try {
                        w.evaluateJavascript("try{window.__stvDpadActive=false;if(document.body){document.body.classList.add('stv-touch');document.body.classList.remove('stv-dpad');}if(window.__stvClearFocus)window.__stvClearFocus();var r1=document.getElementById('stv-ring');if(r1)r1.style.display='none';var r2=document.getElementById('stv-gring');if(r2)r2.style.display='none';}catch(e){}", null);
                    } catch (Throwable ignore) {}
                }
                return false;
            }
        });

        wrap.addView(w, new LinearLayout.LayoutParams(-1, 0, 1f));
        host.addView(wrap, new FrameLayout.LayoutParams(-1, -1));
        updateEmbeddedHeader();
        w.loadUrl(targetUrl);
    }

    private static TextView makeBarPill(Context c, String txt, int topColor, int botColor, int strokeColor, float dp) {
        TextView tv = new TextView(c);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setShadowLayer(4f * dp, 0f, 1f * dp, 0xaa000000);
        tv.setPadding(Math.round(15 * dp), Math.round(7 * dp), Math.round(15 * dp), Math.round(7 * dp));
        int tA = Math.min(0xd8, (topColor >>> 24));
        int bA = Math.min(0xc4, (botColor >>> 24));
        int c1 = (tA << 24) | (topColor & 0x00ffffff);
        int c2 = (bA << 24) | (botColor & 0x00ffffff);
        int cMid = blendArgb(c1, c2, 0.52f);
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{c1, cMid, c2});
        base.setCornerRadius(16 * dp);
        base.setStroke(Math.max(1, Math.round(1.4f * dp)), strokeColor);
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x48ffffff, 0x18ffffff, 0x00ffffff});
        gloss.setCornerRadius(Math.max(2f, 15f * dp));
        GradientDrawable caustic = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0x28ffffff, 0x0cffffff, 0x00ffffff});
        caustic.setCornerRadius(Math.max(2f, 15f * dp));
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, gloss, caustic});
        int inset = Math.max(1, Math.round(1.2f * dp));
        ld.setLayerInset(1, inset, inset, inset, Math.round(14f * dp));
        ld.setLayerInset(2, inset * 2, Math.round(16f * dp), inset * 2, inset);
        tv.setBackground(ld);
        tv.setElevation(4f * dp);
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (ev == null) return false;
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                }
                return false;
            }
        });
        return tv;
    }

    private static void updateEmbeddedHeader() {
        boolean signed = isSignedIn();
        if (embeddedStatusTv != null) {
            embeddedStatusTv.setText(signed ? "You \u2022 Signed-in Session" : "Sign in with Google");
        }
        if (embeddedAcctBtn != null) {
            embeddedAcctBtn.setText(signed ? "Switch Account" : "Sign In");
        }
    }

    private static void closeEmbeddedPopup() {
        if (embeddedPopup != null) {
            try {
                embeddedPopup.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null);
                embeddedPopup.stopLoading();
                if (embeddedPopup.getParent() instanceof ViewGroup) ((ViewGroup) embeddedPopup.getParent()).removeView(embeddedPopup);
                embeddedPopup.destroy();
            } catch (Throwable ignore) {}
            embeddedPopup = null;
        }
        try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
    }

    static void pauseEmbedded() {
        if (embeddedWeb != null) {
            try {
                embeddedWeb.evaluateJavascript("try{window.onbeforeunload=null;var v=document.querySelector('video');if(v)v.pause();}catch(e){}", null);
                embeddedWeb.onPause();
            } catch (Throwable ignore) {}
        }
    }

    static boolean goBackEmbedded() {
        if (embeddedPopup != null) {
            if (embeddedPopup.canGoBack()) embeddedPopup.goBack();
            else closeEmbeddedPopup();
            return true;
        }
        if (embeddedWeb != null && embeddedWeb.canGoBack()) {
            try { embeddedWeb.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null); } catch (Throwable ignore) {}
            embeddedWeb.goBack();
            return true;
        }
        return false;
    }

    static boolean handleEmbeddedKey(Activity a, android.view.KeyEvent e) {
        if (embeddedWeb == null) return false;
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
            try { embeddedWeb.evaluateJavascript("try{window.__stvDpadActive=true;if(document.body){document.body.classList.add('stv-dpad');document.body.classList.remove('stv-touch');}}catch(e){}", null); } catch (Throwable ignore) {}
        }
        return ClaudeWebNav.key(embeddedWeb, e);
    }

    static void destroyEmbedded() {
        closeEmbeddedPopup();
        if (embeddedWeb != null) {
            try {
                embeddedWeb.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null);
                embeddedWeb.stopLoading();
                if (embeddedWeb.getParent() instanceof ViewGroup) ((ViewGroup) embeddedWeb.getParent()).removeView(embeddedWeb);
                embeddedWeb.destroy();
            } catch (Throwable ignore) {}
            embeddedWeb = null;
        }
        if (embeddedHost != null) {
            try { embeddedHost.removeAllViews(); } catch (Throwable ignore) {}
            embeddedHost = null;
        }
        embeddedStatusTv = null;
        embeddedAcctBtn = null;
    }

    public static void trimCaches() {
        synchronized (THUMBS) { THUMBS.clear(); }
    }

    static void back(Activity a) {
        if (!showing()) return;
        if (navFocusTab >= 0) {
            navFocusTab = -1;
            if (web != null) web.requestFocus();
            updateNavHighlight(null);
            scheduleHideNavOverlay();
            return;
        }
        if (popupWeb != null) {
            if (popupWeb.canGoBack()) popupWeb.goBack();
            else closePopupWeb();
            return;
        }
        if (customView != null) {
            hideCustomView();
            return;
        }
        if (mediaRemoteView != null) {
            returnToFeed();
            return;
        }
        try {
            String u = web == null ? "" : String.valueOf(web.getUrl());
            boolean home = u.matches("https?://m\\.youtube\\.com/?(\\?.*)?(#.*)?");
            if (web != null && !home && web.canGoBack()) { web.goBack(); return; }
        } catch (Throwable ignore) {}
        close(a);
    }

    /** Hard stop: pause YouTube and keep it paused (sets __stvUserPaused so the auto-resume loop does not restart it).
     *  Called from the music widget / global stop so stopping music also stops YouTube audio. */
    public static void stopPlayback() {
        try { if (bgMusic != null && bgMusicPlaying) { bgMusic.evaluateJavascript("try{var v=document.querySelector('video');if(v)v.pause();}catch(e){}", null); bgMusicPlaying = false; } } catch (Throwable ignore) {}
        try {
            if (embeddedWeb != null) {
                embeddedWeb.evaluateJavascript("try{window.__stvUserPaused=true;var v=document.querySelector('video');if(v)v.pause();}catch(e){}", null);
            }
            if (web == null) return;
            web.evaluateJavascript("try{window.__stvUserPaused=true;if(window.__stvBgPrev!==undefined)window.__stvBgPrev=true;var v=document.querySelector('video');if(v){v.pause();}var p=document.getElementById('movie_player');if(p&&p.pauseVideo)p.pauseVideo();}catch(e){}", null);
        } catch (Throwable ignore) {}
        if (playBtn != null) try { playBtn.setText("\u25B6"); } catch (Throwable ignore) {}
    }

    /** App left the screen: keep YouTube playing in background (screen lock / home). Keep wake lock + audio focus so audio continues. */
    public static void bgPause() {
        try { if (bgMusic != null) { bgMusic.onPause(); /* keep playing: do not call v.pause() */ } } catch (Throwable ignore) {}
        try { if (embeddedWeb != null) { embeddedWeb.onPause(); /* keep playing: do not call v.pause() */ } } catch (Throwable ignore) {}
        try { if (web != null) { web.onPause(); /* keep playing: do not call v.pause() */ } } catch (Throwable ignore) {}
    }

    public static void bgResume() {
        try { if (embeddedWeb != null) embeddedWeb.onResume(); } catch (Throwable ignore) {}
        try { if (web != null) { web.onResume(); web.evaluateJavascript("try{var pp=window.__stvBgPrev===true;window.__stvBgPrev=undefined;window.__stvUserPaused=pp;var v=document.querySelector('video');if(!pp&&v&&v.paused)v.play();}catch(e){}", null); } } catch (Throwable ignore) {}
    }

    /** Away for long: give the ~300-600 MB of the YouTube WebView back to Android. */
    public static void bgRelease() {
        releaseBgMusic();
        destroyEmbedded();
        if (web == null) return;
        if (inAuthFlow || (lastAuthFlowMs > 0L && (android.os.SystemClock.uptimeMillis() - lastAuthFlowMs) < 300000L)) {
            try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
            android.util.Log.i("ClaudeYtWeb", "bgRelease skipped during active sign-in / 2FA flow");
            return;
        }
        android.util.Log.i("STVPerf", "release YouTube WebView (app in background)");
        close(null);
    }

    public static void close(Activity a) {
        try {
            try { CookieManager.getInstance().flush(); } catch (Throwable ignore) {}
            releaseBgMusic();
            destroyEmbedded();
            closePopupWeb();
            hideCustomView();
            hideMediaRemote();
            cancelAutoHide();
            UI_HANDLER.removeCallbacks(MUSIC_POLL);
            UI_HANDLER.removeCallbacks(HIDE_FLASH);
            UI_HANDLER.removeCallbacks(HIDE_NAV_OVERLAY);
            UI_HANDLER.removeCallbacks(CLEAR_POSTER_TIMEOUT);
            UI_HANDLER.removeCallbacks(DISMISS_VEIL_TIMEOUT);
            loadingVeil = null;
            adNow = false;
            if (layer != null && layer.getParent() instanceof ViewGroup) {
                ((ViewGroup) layer.getParent()).removeView(layer);
            }
            try {      // remember the YT Music track so the home music widget can resume it
                String cu = web != null ? String.valueOf(web.getUrl()) : "";
                if (cu.contains("music.youtube.com")) {
                    String vid = null;
                    try { vid = android.net.Uri.parse(cu).getQueryParameter("v"); } catch (Throwable ignore) {}
                    if (vid == null || !vid.matches("[A-Za-z0-9_-]{5,20}")) vid = curVid;
                    if (vid != null && vid.matches("[A-Za-z0-9_-]{5,20}")) {
                        musicId = vid;
                        String tt = null;
                        try { tt = web.getTitle(); } catch (Throwable ignore) {}
                        if (tt != null) tt = tt.replace(" - YouTube Music", "").trim();
                        if (musicTitle == null || musicTitle.isEmpty()) musicTitle = (tt != null && tt.length() > 0 && !tt.equals("YouTube Music")) ? tt : lastMediaTitle;
                        android.util.Log.i("ClaudeYtWeb", "music resume saved " + musicId + " / " + musicTitle);
                    } else {
                        android.util.Log.i("ClaudeYtWeb", "music resume: no video id in " + cu);
                    }
                }
            } catch (Throwable ignore) {}
            if (web != null) {
                web.clearFocus();
                web.setFocusable(false);
                web.stopLoading();
                web.evaluateJavascript("try{window.onbeforeunload=null;document.querySelectorAll('video,audio').forEach(function(e){e.pause();e.src='';});}catch(e){}", null);
                web.onPause();
                web.loadUrl("about:blank");
                if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
                web.destroy();
            }
        } catch (Throwable ignore) {}
        web = null;
        layer = null;
        // drop every view of the closed session so the Activity is not kept alive by these statics,
        // and so a lock left on does not block touches in the next session
        ClaudeYt.portraitRequested = false;
        isLocked = false;
        isControlsVisible = true;
        isTrackingSeekBar = false;
        inAuthFlow = false;
        navFocusTab = -1;
        navOverlay = null;
        for (int i = 0; i < 4; i++) { navTabs[i] = null; navIcons[i] = null; navLabels[i] = null; }
        poster = null; mediaRemoteView = null; topBar = null; centerControls = null; bottomBar = null;
        topBackBtn = null; topGearBtn = null; ytGear = null; ytHomeBtn = null;
        titleText = null; speedBtn = null; shufBtnRef = null; fitBtn = null; lockBtn = null; playBtn = null; muteBtn = null;
        timeSeekBar = null; timeText = null; seekHud = null; ccBtn = null;
        relatedScroll = null; relatedRow = null; lockHide = new View[0];
        if (a != null) {
            try { ClaudeMode.cur = -1; ClaudeHome.show(a); } catch (Throwable ignore) {}
        }
    }
}
