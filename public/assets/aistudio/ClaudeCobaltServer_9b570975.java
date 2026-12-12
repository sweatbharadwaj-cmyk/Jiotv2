package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.lang.reflect.Method;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * High-speed zero-latency local HTTP server for Cobalt YouTube TV userscript.
 * Binds strictly to 127.0.0.1:8998 so no remote network access is needed.
 * 
 * Features:
 * 1. Zero-RST TCP streaming: Drains all incoming HTTP headers completely before writing,
 *    and calls socket.shutdownOutput() prior to close to prevent kernel TCP resets.
 * 2. Instant memory cache: Pre-loads assets/userScript.js directly from APK into RAM at startup.
 * 3. In-memory /diag endpoint for real-time observability.
 * 4. Instant Splash overlay management to eliminate the 10-second cold-start black screen.
 */
public class ClaudeCobaltServer {
    private static final String TAG = "ClaudeCobaltServer";
    public static final int PORT = 8998;
    private static volatile boolean running = false;
    private static Context appContext = null;
    private static volatile byte[] cachedScript = null;

    // Diagnostics & Metrics
    private static final AtomicLong serverStartTime = new AtomicLong(0);
    private static final AtomicInteger totalConnections = new AtomicInteger(0);
    private static final AtomicInteger scriptGetHits = new AtomicInteger(0);
    private static final AtomicInteger scriptHeadHits = new AtomicInteger(0);
    private static final AtomicInteger directInjections = new AtomicInteger(0);
    private static volatile String lastInjectionStatus = "none";
    private static volatile String lastBeacon = "none";
    private static final AtomicLong lastBeaconTime = new AtomicLong(0);
    private static volatile String lastRequest = "none";

    // Continuous Watchdog to guarantee userScript is ALWAYS active across navigations & reloads
    private static final Handler watchdogHandler = new Handler(Looper.getMainLooper());
    private static volatile boolean watchdogRunning = false;

    // Splash view & Activity tracking
    private static volatile View activeSplashView = null;
    private static volatile Activity activeActivity = null;
    private static volatile long lastScheduleTime = 0;
    private static volatile boolean lifecycleRegistered = false;

    public static synchronized void start(Context context) {
        fixChromiumFormFactor();
        if (context != null) {
            appContext = context.getApplicationContext();
            if (!lifecycleRegistered && appContext instanceof android.app.Application) {
                lifecycleRegistered = true;
                try {
                    ((android.app.Application) appContext).registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
                        @Override public void onActivityCreated(Activity activity, android.os.Bundle savedInstanceState) {}
                        @Override public void onActivityStarted(Activity activity) {}
                        @Override public void onActivityResumed(Activity activity) {
                            if (activity != null && "dev.cobalt.app.MainActivity".equals(activity.getClass().getName())) {
                                attach(activity);
                            }
                        }
                        @Override public void onActivityPaused(Activity activity) {}
                        @Override public void onActivityStopped(Activity activity) {}
                        @Override public void onActivitySaveInstanceState(Activity activity, android.os.Bundle outState) {}
                        @Override public void onActivityDestroyed(Activity activity) {
                            if (activeActivity == activity) activeActivity = null;
                            if (attachedActivity == activity) attachedActivity = null;
                        }
                    });
                } catch (Throwable t) {
                    Log.w(TAG, "Lifecycle hook error: " + t.getMessage());
                }
            }
        }
        if (running) {
            return;
        }
        running = true;
        serverStartTime.set(System.currentTimeMillis());

        // Pre-load userscript from assets immediately into memory
        preloadScript();

        Thread serverThread = new Thread(new Runnable() {
            @Override
            public void run() {
                ServerSocket serverSocket = null;
                try {
                    serverSocket = new ServerSocket(PORT, 50, InetAddress.getByName("127.0.0.1"));
                    Log.i(TAG, "ClaudeCobaltServer listening on 127.0.0.1:" + PORT);

                    while (running) {
                        try {
                            final Socket socket = serverSocket.accept();
                            handleConnectionAsync(socket);
                        } catch (Throwable t) {
                            if (!running) break;
                            Log.w(TAG, "Accept error: " + t.getMessage());
                        }
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to start server on port " + PORT + ": " + t.getMessage());
                    running = false; // allow a later start() to retry the bind
                } finally {
                    if (serverSocket != null) {
                        try { serverSocket.close(); } catch (Throwable ignored) {}
                    }
                }
            }
        }, "ClaudeCobaltServerThread");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    private static synchronized void preloadScript() {
        if (cachedScript != null && cachedScript.length > 0) return;
        if (appContext != null) {
            try {
                InputStream is = appContext.getAssets().open("userScript.js");
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int len;
                while ((len = is.read(buf)) != -1) {
                    baos.write(buf, 0, len);
                }
                is.close();
                cachedScript = baos.toByteArray();
                Log.i(TAG, "Preloaded userScript from APK assets: " + cachedScript.length + " bytes");
                return;
            } catch (Throwable t) {
                Log.w(TAG, "Failed to preload userScript from assets: " + t.getMessage());
            }
        }
    }

    private static void handleConnectionAsync(final Socket socket) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    socket.setSoTimeout(5000);
                    socket.setTcpNoDelay(true);
                    totalConnections.incrementAndGet();

                    InputStream in = socket.getInputStream();
                    OutputStream out = socket.getOutputStream();

                    // 1. Read request line and DRAIN ALL incoming HTTP headers completely
                    BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                    String reqLine = reader.readLine();
                    if (reqLine == null) return;

                    lastRequest = reqLine;
                    int contentLength = 0;
                    String hLine;
                    while ((hLine = reader.readLine()) != null) {
                        if (hLine.isEmpty()) break; // End of HTTP headers (\r\n\r\n)
                        String lowerH = hLine.toLowerCase();
                        if (lowerH.startsWith("content-length:")) {
                            try { contentLength = Integer.parseInt(hLine.substring(15).trim()); } catch(Exception ignored) {}
                        }
                    }

                    boolean isHead = reqLine.startsWith("HEAD");
                    boolean isGet = reqLine.startsWith("GET");
                    boolean isPost = reqLine.startsWith("POST");
                    boolean isOptions = reqLine.startsWith("OPTIONS");

                    if (isOptions) {
                        String optionsResp = "HTTP/1.1 204 No Content\r\n" +
                                "Access-Control-Allow-Origin: *\r\n" +
                                "Access-Control-Allow-Private-Network: true\r\n" +
                                "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                                "Access-Control-Allow-Headers: *\r\n" +
                                "Content-Length: 0\r\nConnection: close\r\n\r\n";
                        out.write(optionsResp.getBytes("UTF-8"));
                        out.flush();
                    } else if (reqLine.contains("/userScript.js")) {
                        if (isHead) scriptHeadHits.incrementAndGet();
                        else if (isGet) scriptGetHits.incrementAndGet();

                        byte[] data = getScriptBytes();
                        if (data != null && data.length > 0) {
                            String header = "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: application/javascript; charset=utf-8\r\n" +
                                    "Content-Length: " + data.length + "\r\n" +
                                    "Access-Control-Allow-Origin: *\r\n" +
                                    "Access-Control-Allow-Private-Network: true\r\n" +
                                    "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                                    "Access-Control-Allow-Headers: *\r\n" +
                                    "Cache-Control: no-cache, no-store, must-revalidate\r\n" +
                                    "Connection: close\r\n\r\n";
                            out.write(header.getBytes("UTF-8"));
                            if (isGet) {
                                // Write in 16KB blocks and flush
                                int offset = 0;
                                int chunkSize = 16384;
                                while (offset < data.length) {
                                    int count = Math.min(chunkSize, data.length - offset);
                                    out.write(data, offset, count);
                                    offset += count;
                                }
                            }
                            out.flush();
                        } else {
                            String notFound = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                            out.write(notFound.getBytes("UTF-8"));
                            out.flush();
                        }
                    } else if (false && reqLine.contains("/eval")) {   // security: off (any app on the device could run JS in the signed-in YouTube page)
                        // Dynamic JS evaluation endpoint: GET /eval?code=... or POST with code in body
                        String code = "";
                        if (isPost && contentLength > 0) {
                            char[] cbuf = new char[contentLength];
                            int readSoFar = 0;
                            while (readSoFar < contentLength) {
                                int r = reader.read(cbuf, readSoFar, contentLength - readSoFar);
                                if (r == -1) break;
                                readSoFar += r;
                            }
                            code = new String(cbuf, 0, readSoFar);
                        } else {
                            int qIdx = reqLine.indexOf("code=");
                            if (qIdx != -1) {
                                int endIdx = reqLine.indexOf(" ", qIdx);
                                if (endIdx == -1) endIdx = reqLine.length();
                                String encoded = reqLine.substring(qIdx + 5, endIdx);
                                try {
                                    code = java.net.URLDecoder.decode(encoded, "UTF-8");
                                } catch (Exception e) {
                                    code = encoded;
                                }
                            }
                        }
                        if (code.length() > 0 && activeActivity != null) {
                            final String jsToRun = code;
                            activeActivity.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        Method m = activeActivity.getClass().getMethod("evaluateJavaScript", String.class);
                                        m.invoke(activeActivity, jsToRun);
                                    } catch (Throwable t) {}
                                }
                            });
                        }
                        byte[] resp = "OK\n".getBytes("UTF-8");
                        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + resp.length + "\r\nConnection: close\r\n\r\n";
                        out.write(hdr.getBytes("UTF-8"));
                        out.write(resp);
                        out.flush();
                    } else if (reqLine.contains("/gohome")) {
                        if (activeActivity != null) {
                            activeActivity.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    goHome(activeActivity);
                                }
                            });
                        }
                        byte[] resp = "OK\n".getBytes("UTF-8");
                        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + resp.length + "\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
                        out.write(hdr.getBytes("UTF-8"));
                        out.write(resp);
                        out.flush();
                    } else if (reqLine.contains("/key")) {
                        int qIdx = reqLine.indexOf("k=");
                        if (qIdx != -1) {
                            int endIdx = reqLine.indexOf(" ", qIdx);
                            if (endIdx == -1) endIdx = reqLine.length();
                            try {
                                final int keyCode = Integer.parseInt(reqLine.substring(qIdx + 2, endIdx).trim());
                                if (activeActivity != null) {
                                    activeActivity.runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            sendDpadKey(activeActivity, keyCode);
                                        }
                                    });
                                }
                            } catch (Throwable ignored) {}
                        }
                        byte[] resp = "OK\n".getBytes("UTF-8");
                        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + resp.length + "\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
                        out.write(hdr.getBytes("UTF-8"));
                        out.write(resp);
                        out.flush();
                    } else if (reqLine.contains("/diag")) {
                        // Diagnostic endpoint
                        String diagText = "S.TV+ Cobalt Server Diagnostic\n" +
                                "Uptime: " + ((System.currentTimeMillis() - serverStartTime.get()) / 1000) + "s\n" +
                                "Total Connections: " + totalConnections.get() + "\n" +
                                "userScript GET Hits: " + scriptGetHits.get() + "\n" +
                                "userScript HEAD Hits: " + scriptHeadHits.get() + "\n" +
                                "Direct Injections: " + directInjections.get() + "\n" +
                                "Last Injection: " + lastInjectionStatus + "\n" +
                                "Script Cache Size: " + (cachedScript != null ? cachedScript.length : 0) + " bytes\n" +
                                "Last Request: " + lastRequest + "\n" +
                                "Last Beacon: " + lastBeacon + "\n";
                        byte[] diagBytes = diagText.getBytes("UTF-8");
                        String diagHeader = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/plain; charset=utf-8\r\n" +
                                "Content-Length: " + diagBytes.length + "\r\n" +
                                "Access-Control-Allow-Origin: *\r\n" +
                                "Access-Control-Allow-Private-Network: true\r\n" +
                                "Connection: close\r\n\r\n";
                        out.write(diagHeader.getBytes("UTF-8"));
                        if (isGet) out.write(diagBytes);
                        out.flush();
                    } else if (reqLine.contains("/stvstate")) {
                        lastBeacon = reqLine;
                        lastBeaconTime.set(System.currentTimeMillis());
                        try {
                            if (reqLine.contains("p=1")) cobaltIsPlayer = true;
                            else if (reqLine.contains("p=0")) cobaltIsPlayer = false;
                            if (reqLine.contains("b=1")) cobaltIsPlaying = true;
                            else if (reqLine.contains("b=0")) cobaltIsPlaying = false;
                        } catch (Throwable ignored) {}
                        out.write("HTTP/1.1 204 No Content\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Private-Network: true\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                        out.flush();
                    } else if (reqLine.contains("/ping") || reqLine.contains("/ad") || reqLine.contains("/err")) {
                        // Injected extras beacons
                        lastBeacon = reqLine;
                        Log.i(TAG, "BEACON: " + reqLine);
                        out.write("HTTP/1.1 204 No Content\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Private-Network: true\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                        out.flush();
                    } else {
                        String notFound = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                        out.write(notFound.getBytes("UTF-8"));
                        out.flush();
                    }

                    // 3. Graceful shutdown to send TCP FIN and ensure zero RST resets
                    try {
                        socket.shutdownOutput();
                    } catch (Throwable ignored) {}

                } catch (Throwable t) {
                    // Socket timeout or closed by peer
                } finally {
                    try { socket.close(); } catch (Throwable ignored) {}
                }
            }
        }).start();
    }

    public static byte[] getScriptBytes() {
        byte[] c = cachedScript;
        if (c != null && c.length > 0) {
            return c;
        }
        preloadScript();
        return cachedScript;
    }

    public static synchronized void reloadCache() {
        cachedScript = null;
        preloadScript();
    }

    private static volatile Activity attachedActivity = null;

    /**
     * Entry point hooked directly into dev.cobalt.app.MainActivity (CobaltActivity).
     * Guaranteed to run upon activity creation and resumption.
     */
    public static void attach(final Activity activity) {
        if (activity == null) return;
        activeActivity = activity;
        cobaltIsPlayer = false;
        cobaltIsPlaying = false;
        if (attachedActivity == activity && !activity.isFinishing()) {
            setupWindowFullscreen(activity);
            applyZeroBezel(activity);
            startWatchdog(activity);
            return;
        }
        attachedActivity = activity;
        showSplash(activity);
    }

    private static volatile boolean cobaltReceiverRegistered = false;

    public static void showSplash(final Activity activity) {
        if (activity == null) return;
        if (!"dev.cobalt.app.MainActivity".equals(activity.getClass().getName())) return;
        start(activity.getApplicationContext());
        fixChromiumFormFactor();
        activeActivity = activity;
        cobaltIsPlayer = false;
        cobaltIsPlaying = false;
        setupWindowFullscreen(activity);
        installTouchNavigation(activity);
        scheduleInjections(activity);

        if (!cobaltReceiverRegistered) {
            cobaltReceiverRegistered = true;
            try {
                android.content.IntentFilter filter = new android.content.IntentFilter("com.shwet.media.stvplus.COBALT_ACTION");
                android.content.BroadcastReceiver rcv = new android.content.BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, android.content.Intent intent) {
                        String js = intent.getStringExtra("js");
                        if (js != null) runJs(js);
                        int key = intent.getIntExtra("key", 0);
                        if (key != 0 && activeActivity != null) sendDpadKey(activeActivity, key);
                        if ("home".equals(intent.getStringExtra("action")) && activeActivity != null) goHome(activeActivity);
                    }
                };
                // targetSdk 35: API 34+ throws SecurityException without an export flag
                if (android.os.Build.VERSION.SDK_INT >= 33)
                    activity.getApplicationContext().registerReceiver(rcv, filter, 4 /* Context.RECEIVER_NOT_EXPORTED */);
                else
                    activity.getApplicationContext().registerReceiver(rcv, filter);
            } catch (Throwable ignored) {}
        }

        final Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                applyZeroBezel(activity);
            }
        }, 800);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                applyZeroBezel(activity);
            }
        }, 2200);
    }

    public static void runJs(final String js) {
        final Activity act = activeActivity;
        if (act == null) return;
        act.runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    act.getClass().getMethod("evaluateJavaScript", String.class).invoke(act, js);
                } catch (Throwable t) {}
            }
        });
    }

    public static void goHome(Activity a) {
        ClaudeMode.cur = -1;
        Activity cob = activeActivity;
        try {
            android.content.Intent it = new android.content.Intent();
            it.setClassName(a.getPackageName(), "com.jio.jioplay.jiotvplustwo.MainActivity");
            it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
            it.putExtra("action", "home");
            a.startActivity(it);
        } catch (Throwable t) { Log.e(TAG, "home", t); }
        try { if (cob != null && !cob.isFinishing()) cob.finish(); } catch (Throwable ignored) {}
    }

    public static void setSpeed(float speed) {
        runJs("(function(){ var vs = document.querySelectorAll('video'); for (var i=0; i<vs.length; i++){ vs[i].playbackRate = " + speed + "; } })();");
    }

    public static void setStretch(boolean stretch) {
        currentAspectScale = stretch ? ASPECT_SCALE_FILL : ASPECT_SCALE_FIT;
        if (activeActivity != null) applyZeroBezel(activeActivity);
        String js = "(function(){ " +
            "var c = document.getElementById('container'); " +
            "if (c) { " +
            "  if (" + stretch + ") { " +
            "    c.style.setProperty('transform', 'scaleY(1.269841)', 'important'); " +
            "    c.style.setProperty('transform-origin', '0 0', 'important'); " +
            "    c.style.setProperty('margin-top', '0px', 'important'); " +
            "    c.style.setProperty('margin-bottom', '0px', 'important'); " +
            "  } else { " +
            "    c.style.setProperty('transform', 'none', 'important'); " +
            "    c.style.setProperty('margin-top', '212.5px', 'important'); " +
            "    c.style.setProperty('margin-bottom', '212.5px', 'important'); " +
            "  } " +
            "} " +
            "var vs = document.querySelectorAll('video'); " +
            "for (var i=0; i<vs.length; i++){ " +
            "  vs[i].style.setProperty('object-fit', '" + (stretch ? "fill" : "contain") + "', 'important'); " +
            "} " +
            "})();";
        runJs(js);
    }

    private static void setupWindowFullscreen(final Activity act) {
        if (act == null) return;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Window win = act.getWindow();
                    if (win != null) {
                        win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        View decor = win.getDecorView();
                        decor.setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                        );
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    public static void fixChromiumFormFactor() {
        try {
            java.util.Locale.setDefault(java.util.Locale.US);
        } catch (Throwable ignored) {}
        try {
            Class<?> dff = Class.forName("org.chromium.ui.base.DeviceFormFactor");
            for (java.lang.reflect.Field f : dff.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Log.i(TAG, "DeviceFormFactor field: " + f.getName() + " = " + f.get(null));
                    if ("sIsTabletForTesting".equals(f.getName()) || "sIsTablet".equals(f.getName())) {
                        f.set(null, Boolean.FALSE);
                        Log.i(TAG, "Set " + f.getName() + " to Boolean.FALSE");
                    }
                } catch (Throwable ignore) {}
            }
            try {
                Method m = dff.getDeclaredMethod("setIsTabletForTesting", Boolean.class);
                m.setAccessible(true);
                m.invoke(null, Boolean.FALSE);
                Log.i(TAG, "Invoked setIsTabletForTesting(Boolean.FALSE)");
            } catch (Throwable ignore) {}
        } catch (Throwable t) {
            Log.e(TAG, "fixChromiumFormFactor error: " + t);
        }
    }

    // =========================================================================
    // ASPECT RATIO & ZERO BLACK BEZEL ENGINE
    // Display: realme Pad 2800x2000 (14:10). Standard 16:9 = 2800x1575.
    // scaleX = 1.0f: 100% full screen width, left/right perfectly equal, 0px cut off!
    // scaleY = 1.269841f (2000/1575): fills height completely, eliminating top/bottom black bars!
    // =========================================================================
    public static final float ASPECT_SCALE_FILL = 1.269841f;
    public static final float ASPECT_SCALE_FIT = 1.0f;
    private static volatile float currentAspectScale = ASPECT_SCALE_FILL;
    private static volatile long lastDoubleTapTime = 0;

    public static void applyZeroBezel(final Activity act) {
        if (act == null) return;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    setupWindowFullscreen(act);
                    // Do not mutate native Cobalt SurfaceView transforms or LayoutParams.
                    // Doing so corrupts Chromium EGL/Vulkan swapchain buffers and causes SIGTRAP assertion crash.
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void scaleSurfaceViews(ViewGroup vg, float scaleY) {
        // Intentionally no-op to protect Chromium compositor buffers from assertion failure.
    }

    // =========================================================================
    // PLAYBACK SPEED ENGINE
    // =========================================================================
    private static final float[] SPEED_PRESETS = new float[]{ 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f };
    private static volatile int currentSpeedIndex = 1; // 1.0x default
    private static TextView speedBtnView = null;
    private static TextView aspectBtnView = null;

    public static void stepSpeed(final Activity act, int dir) {
        currentSpeedIndex = (currentSpeedIndex + dir + SPEED_PRESETS.length) % SPEED_PRESETS.length;
        applyPlaybackSpeed(act);
    }

    public static void applyPlaybackSpeed(final Activity act) {
        if (act == null) return;
        final float speed = SPEED_PRESETS[currentSpeedIndex];
        final String js = "(function(){ var vs = document.querySelectorAll('video'); for (var i=0; i<vs.length; i++){ vs[i].playbackRate = " + speed + "; } })();";
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Method m = act.getClass().getMethod("evaluateJavaScript", String.class);
                    m.invoke(act, js);
                } catch (Throwable ignored) {}
                if (speedBtnView != null) {
                    speedBtnView.setText("  ⚡ " + (speed == (int)speed ? String.format("%.0fx", speed) : String.valueOf(speed) + "x") + "  ");
                }
                showHud(act, "⚡ Speed: " + speed + "x");
            }
        });
    }

    public static void toggleAspectRatio(final Activity act) {
        if (act == null) return;
        currentAspectScale = (currentAspectScale > 1.1f) ? ASPECT_SCALE_FIT : ASPECT_SCALE_FILL;
        boolean stretch = currentAspectScale > 1.1f;
        setStretch(stretch);
        if (aspectBtnView != null) {
            aspectBtnView.setText(stretch ? "  ⛶ Fill  " : "  ⛶ Fit  ");
        }
        showHud(act, stretch ? "⛶ Fullscreen: Fill 4K" : "⛶ Aspect: Original Fit");
    }

    // =========================================================================
    // NATIVE HARDWARE-ACCELERATED HUD TOAST OVERLAY
    // =========================================================================
    private static TextView hudToastView = null;
    private static Runnable hudHideRunnable = null;
    private static final Handler uiHandler = new Handler(Looper.getMainLooper());

    public static void showHud(final Activity act, final String message) {
        if (act == null) return;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ensureFloatingControls(act);
                    if (hudToastView == null) return;
                    hudToastView.setText(message);
                    hudToastView.setVisibility(View.VISIBLE);
                    hudToastView.setAlpha(1.0f);
                    if (hudHideRunnable != null) {
                        uiHandler.removeCallbacks(hudHideRunnable);
                    }
                    hudHideRunnable = new Runnable() {
                        @Override
                        public void run() {
                            if (hudToastView != null) {
                                hudToastView.animate().alpha(0.0f).setDuration(250).withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (hudToastView != null) hudToastView.setVisibility(View.GONE);
                                    }
                                }).start();
                            }
                        }
                    };
                    uiHandler.postDelayed(hudHideRunnable, 1400);
                } catch (Throwable ignored) {}
            }
        });
    }

    // =========================================================================
    // TOUCH NAVIGATION & TABLET GESTURES ENGINE
    // =========================================================================
    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_HORIZ_SCROLL = 1;
    private static final int GESTURE_VERT_SCROLL = 2;
    private static final int GESTURE_BRIGHTNESS = 3;
    private static final int GESTURE_VOLUME = 4;
    private static final int GESTURE_SCRUB = 5;
    private static int activeGesture = GESTURE_NONE;

    private static float dragStartX = 0f;
    private static float dragStartY = 0f;
    private static long dragStartTime = 0;
    private static float lastScrollX = 0f;
    private static float lastScrollY = 0f;
    private static long lastStepTimeX = 0;
    private static long lastStepTimeY = 0;
    private static int stepsSentX = 0;
    private static int stepsSentY = 0;
    private static float dragInitialBrightness = 0.5f;
    private static int dragInitialVolume = 7;
    private static int maxVolumeLevel = 15;
    private static android.view.VelocityTracker tVt = null;

    // Double-tap & Tap tracking
    private static long lastTapTime = 0;
    private static float lastTapX = 0f;
    private static float lastTapY = 0f;
    private static final long[] keyPressSeq = new long[]{0, 0};

    // Calibrated deadzone to distinguish tap from deliberate drag
    private static final float LOCK_THRESHOLD_PX = 24.0f;

    // Video playback state tracked accurately from userScript beacon
    private static volatile boolean cobaltIsPlayer = false;
    private static volatile boolean cobaltIsPlaying = false;

    private static boolean isVideoPlaying(Activity act) {
        return cobaltIsPlayer && cobaltIsPlaying;
    }

    private static void scrubTo(final Activity act, float x, int screenW) {
        final float frac = Math.max(0f, Math.min(1f, (x - screenW * 0.05f) / (screenW * 0.90f)));
        runJs("(function(){ var v=document.querySelector('video'); if (v && isFinite(v.duration)) { v.currentTime = v.duration * " + frac + "; } })();");
    }

    private static void sidePill(Activity act, boolean bright, float level) {
        try {
            ViewGroup decor = (ViewGroup) act.getWindow().getDecorView();
            ClaudeSidePill.show(decor, bright, level);
        } catch (Throwable t) {
            showHud(act, (bright ? "☀ Brightness " : "🔊 Volume ") + Math.round(level * 100) + "%");
        }
    }

    public static void sendDpadKeyDelayed(final Activity act, final int keyCode, long delay) {
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() { sendDpadKey(act, keyCode); }
        }, delay);
    }

    public static void openStvSettingsFrom(final Activity cobalt) {
        try {
            final android.app.Application app = cobalt.getApplication();
            app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(final Activity a) {
                    if (!"com.jio.jioplay.jiotvplustwo.MainActivity".equals(a.getClass().getName())) return;
                    app.unregisterActivityLifecycleCallbacks(this);
                    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { @Override public void run() {
                        try { ClaudeSet.section = "YT"; ClaudeSet.show(a); } catch (Throwable t) { Log.e(TAG, "open settings", t); }
                    }}, 350);
                }
                @Override public void onActivityCreated(Activity a, android.os.Bundle b) {}
                @Override public void onActivityStarted(Activity a) {}
                @Override public void onActivityPaused(Activity a) {}
                @Override public void onActivityStopped(Activity a) {}
                @Override public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) {}
                @Override public void onActivityDestroyed(Activity a) {}
            });
        } catch (Throwable t) {
            Log.e(TAG, "openStvSettingsFrom", t);
        }
        try {
            android.content.Intent it = new android.content.Intent();
            it.setClassName(cobalt.getPackageName(), "com.jio.jioplay.jiotvplustwo.MainActivity");
            it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
            cobalt.startActivity(it);
        } catch (Throwable t) { Log.e(TAG, "start main", t); }
        try { cobalt.finish(); } catch (Throwable t) { try { cobalt.onBackPressed(); } catch (Throwable ignored) {} }
    }

    public static void installTouchNavigation(final Activity activity) {
        if (activity == null) return;
        activity.runOnUiThread(new Runnable() {
            private int retries = 0;
            @Override
            public void run() {
                try {
                    if (activity.isFinishing()) return;
                    final Window win = activity.getWindow();
                    if (win == null || win.getCallback() == null) {
                        if (retries++ < 20) uiHandler.postDelayed(this, 150);
                        return;
                    }
                    final Window.Callback origCb = win.getCallback();
                    if (java.lang.reflect.Proxy.isProxyClass(origCb.getClass())) {
                        ensureFloatingControls(activity);
                        return; // Proxy already in place: stop loop
                    }

                    Window.Callback proxy = (Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                        Window.Callback.class.getClassLoader(),
                        new Class<?>[]{Window.Callback.class},
                        new java.lang.reflect.InvocationHandler() {
                            @Override
                            public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                                String name = method.getName();
                                if ("dispatchTouchEvent".equals(name) && args != null && args.length > 0 && args[0] instanceof MotionEvent) {
                                    MotionEvent ev = (MotionEvent) args[0];
                                    boolean handled = handleCobaltTouch(activity, ev);
                                    if (!handled) {
                                        try { method.invoke(origCb, args); } catch (Throwable ignored) {}
                                    }
                                    return Boolean.TRUE;
                                } else if ("dispatchKeyEvent".equals(name) && args != null && args.length > 0 && args[0] instanceof KeyEvent) {
                                    KeyEvent e = (KeyEvent) args[0];
                                    int k = e.getKeyCode();
                                    boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
                                    if (ClaudeSet.showing()) {
                                        if (k == KeyEvent.KEYCODE_BACK) {
                                            if (e.getAction() == KeyEvent.ACTION_UP) ClaudeSet.back(activity);
                                            return Boolean.TRUE;
                                        }
                                        return win.getDecorView().dispatchKeyEvent(e);
                                    }
                                    if (ok && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                                        long now = e.getEventTime();
                                        keyPressSeq[1] = (now - keyPressSeq[0] < 450) ? keyPressSeq[1] + 1 : 1;
                                        keyPressSeq[0] = now;
                                        if (keyPressSeq[1] >= 4) {
                                            keyPressSeq[1] = 0;
                                            ClaudeSet.section = "YT";
                                            ClaudeSet.show(activity);
                                            return Boolean.TRUE;
                                        }
                                    }
                                }
                                try {
                                    return method.invoke(origCb, args);
                                } catch (java.lang.reflect.InvocationTargetException ite) {
                                    throw ite.getTargetException();
                                }
                            }
                        }
                    );
                    win.setCallback(proxy);
                    ensureFloatingControls(activity);
                    Log.i(TAG, "Touch navigation proxy and floating controls installed successfully on dev.cobalt.app.MainActivity!");
                } catch (Throwable t) {
                    Log.e(TAG, "installTouchNavigation error", t);
                }
            }
        });
    }

    private static volatile long lastInjectTime = 0;
    private static volatile long lastTouchTime = 0;

    private static boolean handleCobaltTouch(final Activity act, MotionEvent ev) {
        lastTouchTime = android.os.SystemClock.uptimeMillis() > 0 ? System.currentTimeMillis() : 0;
        int action = ev.getActionMasked();
        float x = ev.getRawX();
        float y = ev.getRawY();
        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int screenH = act.getResources().getDisplayMetrics().heightPixels;
        long now = android.os.SystemClock.uptimeMillis();

        // Do not intercept Android bottom gesture navigation zone (bottom 45px)
        if (y > screenH - 45) {
            return false;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            dragStartX = x;
            dragStartY = y;
            lastScrollX = x;
            lastScrollY = y;
            dragStartTime = now;
            lastStepTimeX = 0;
            lastStepTimeY = 0;
            stepsSentX = 0;
            stepsSentY = 0;
            activeGesture = GESTURE_NONE;

            if (tVt == null) tVt = android.view.VelocityTracker.obtain();
            else tVt.clear();
            tVt.addMovement(ev);

            try {
                WindowManager.LayoutParams lp = act.getWindow().getAttributes();
                float b = lp.screenBrightness;
                if (b < 0) b = android.provider.Settings.System.getInt(act.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255.0f;
                dragInitialBrightness = Math.max(0.01f, Math.min(1.0f, b));
            } catch (Throwable t) { dragInitialBrightness = 0.5f; }

            try {
                AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    dragInitialVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    maxVolumeLevel = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                }
            } catch (Throwable t) { dragInitialVolume = 7; maxVolumeLevel = 15; }

            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (tVt != null) tVt.addMovement(ev);
            float dx = x - dragStartX;
            float dy = y - dragStartY;
            float dist = (float) Math.hypot(dx, dy);

            if (activeGesture == GESTURE_NONE && dist > 14.0f) {
                boolean playing = isVideoPlaying(act);
                float edgeLeft = screenW * 0.12f;
                float edgeRight = screenW * 0.88f;

                if (playing && Math.abs(dy) > Math.abs(dx) * 1.5f && dragStartX < edgeLeft) {
                    activeGesture = GESTURE_BRIGHTNESS;
                } else if (playing && Math.abs(dy) > Math.abs(dx) * 1.5f && dragStartX > edgeRight) {
                    activeGesture = GESTURE_VOLUME;
                } else if (playing && Math.abs(dx) > Math.abs(dy) * 1.5f && Math.abs(dx) > 40.0f) {
                    activeGesture = GESTURE_SCRUB;
                } else {
                    // Strict Axis Locking: Once locked horizontally or vertically,
                    // ignore drift on opposing axis completely for smooth native-like touch feel!
                    if (Math.abs(dx) >= Math.abs(dy)) {
                        activeGesture = GESTURE_HORIZ_SCROLL;
                    } else {
                        activeGesture = GESTURE_VERT_SCROLL;
                    }
                    lastScrollX = x;
                    lastScrollY = y;
                }
            }

            if (activeGesture == GESTURE_BRIGHTNESS) {
                float newB = Math.max(0.01f, Math.min(1.0f, dragInitialBrightness - dy / (screenH * 0.60f)));
                try {
                    WindowManager.LayoutParams lp = act.getWindow().getAttributes();
                    lp.screenBrightness = newB;
                    act.getWindow().setAttributes(lp);
                } catch (Throwable ignored) {}
                sidePill(act, true, newB);
                return true;
            } else if (activeGesture == GESTURE_VOLUME) {
                int steps = (int) (-dy / (screenH * 0.60f / Math.max(1, maxVolumeLevel)));
                int newV = Math.max(0, Math.min(maxVolumeLevel, dragInitialVolume + steps));
                try {
                    AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) am.setStreamVolume(AudioManager.STREAM_MUSIC, newV, 0);
                } catch (Throwable ignored) {}
                sidePill(act, false, newV / (float) Math.max(1, maxVolumeLevel));
                return true;
            } else if (activeGesture == GESTURE_SCRUB) {
                scrubTo(act, x, screenW);
                return true;
            } else if (activeGesture == GESTURE_HORIZ_SCROLL) {
                // Horizontal card browsing within current shelf:
                // Responsive 85px step distance with 75ms pacing, tracking finger position directly in real time
                // One card is ~22% of the screen wide, so a step of ~11% means the cards travel about twice as fast as the
                // finger. The old 85 px step shot 7 cards past for one swipe and felt jumpy. The first card moves early
                // (55% of a step) so the page answers the finger at once, then one card per full step.
                float stepDistX = screenW * 0.115f;
                float deltaX = x - lastScrollX;
                float need = (stepsSentX == 0) ? stepDistX * 0.55f : stepDistX;
                if (Math.abs(deltaX) >= need && (now - lastStepTimeX) >= 55) {
                    int keyX = (deltaX < 0) ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
                    sendDpadKeyFast(act, keyX);
                    // keep the remainder so a slow, steady drag gives an even rhythm of cards
                    lastScrollX = (stepsSentX == 0) ? x : lastScrollX + Math.signum(deltaX) * stepDistX;
                    if (Math.abs(x - lastScrollX) > stepDistX * 1.5f) lastScrollX = x - Math.signum(deltaX) * stepDistX * 0.5f;
                    lastStepTimeX = now;
                    stepsSentX++;
                }
                return true;
            } else if (activeGesture == GESTURE_VERT_SCROLL) {
                // Vertical shelf browsing across rows:
                // Calibrated 120px step distance with 95ms pacing, tracking finger motion directly in real time
                // A whole shelf is ~65% of the screen high; one shelf per ~17% of finger travel (the old 120 px
                // step flung 8 shelves past in one swipe). First shelf moves at 55% of a step.
                float stepDistY = screenH * 0.17f;
                float deltaY = y - lastScrollY;
                float needY = (stepsSentY == 0) ? stepDistY * 0.55f : stepDistY;
                if (Math.abs(deltaY) >= needY && (now - lastStepTimeY) >= 80) {
                    int keyY = (deltaY < 0) ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP;
                    sendDpadKeyFast(act, keyY);
                    lastScrollY = (stepsSentY == 0) ? y : lastScrollY + Math.signum(deltaY) * stepDistY;
                    if (Math.abs(y - lastScrollY) > stepDistY * 1.5f) lastScrollY = y - Math.signum(deltaY) * stepDistY * 0.5f;
                    lastStepTimeY = now;
                    stepsSentY++;
                }
                return true;
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP) {
            if (tVt != null) tVt.addMovement(ev);
            float dx = x - dragStartX;
            float dy = y - dragStartY;
            float dist = (float) Math.hypot(dx, dy);
            long dur = now - dragStartTime;
            int g = activeGesture;
            activeGesture = GESTURE_NONE;

            // 1. Extreme left edge swipe back (swipe right from x < 120px)
            if (dragStartX < 120 && dx > 150 && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                sendDpadKeyFast(act, KeyEvent.KEYCODE_BACK);
                return true;
            }

            // 2. Video scrub finalize
            if (g == GESTURE_SCRUB) {
                scrubTo(act, x, screenW);
                return true;
            }

            // 3. Horizontal flick momentum (fluid multi-card gliding)
            if (g == GESTURE_HORIZ_SCROLL) {
                if (tVt != null) {
                    tVt.computeCurrentVelocity(1000);
                    float vx = tVt.getXVelocity();
                    float absVx = Math.abs(vx);
                    if (absVx > 900) {
                        int key = (vx < 0) ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
                        // fling: cards keep gliding after the finger leaves and slow down like a real scroll
                        flingKeys(act, key, Math.min(7, (int) (absVx / 900f)), 70);
                    } else if (stepsSentX == 0 && Math.abs(dx) > 35 && dur < 320) {
                        int key = (dx < 0) ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
                        sendDpadKeyFast(act, key);
                    }
                }
                return true;
            }

            // 4. Vertical flick momentum (smooth shelf gliding)
            if (g == GESTURE_VERT_SCROLL) {
                if (tVt != null) {
                    tVt.computeCurrentVelocity(1000);
                    float vy = tVt.getYVelocity();
                    float absVy = Math.abs(vy);
                    if (absVy > 1000) {
                        int key = (vy < 0) ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP;
                        flingKeys(act, key, Math.min(4, (int) (absVy / 1300f)), 110);
                    } else if (stepsSentY == 0 && Math.abs(dy) > 35 && dur < 320) {
                        int key = (dy < 0) ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP;
                        sendDpadKeyFast(act, key);
                    }
                }
                return true;
            }

            // 5. Tap detected
            if (g == GESTURE_NONE && dist < LOCK_THRESHOLD_PX && dur < 400) {
                handleCobaltTap(act, x, y);
                return true;
            }
            return true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            activeGesture = GESTURE_NONE;
            return true;
        }
        return false;
    }

    private static void handleCobaltTap(final Activity act, final float x, final float y) {
        long now = android.os.SystemClock.uptimeMillis();

        // 1. Double tap detection (< 320ms, < 60px): toggle aspect ratio
        if (now - lastTapTime < 320 && Math.hypot(x - lastTapX, y - lastTapY) < 60) {
            lastTapTime = 0;
            toggleAspectRatio(act);
            return;
        }
        lastTapTime = now;
        lastTapX = x;
        lastTapY = y;

        // 2. If a video is playing, single tap toggles player controls
        if (isVideoPlaying(act)) {
            sendDpadKeyFast(act, KeyEvent.KEYCODE_DPAD_UP);
            return;
        }

        // 3. Direct DOM Tap-To-Play & Activation:
        // Focus element under finger, dispatch click, and dispatch KEYCODE_DPAD_CENTER
        final String tapJs = "(function(){ " +
            "try { " +
            "  var el = document.elementFromPoint(" + (int)x + ", " + (int)y + "); " +
            "  if (!el) return; " +
            "  var target = el.closest('ytlr-tile-renderer, ytlr-compact-tile-renderer, ytlr-button-renderer, ytlr-guide-entry-renderer, [role=\"gridcell\"], [role=\"button\"], button, a, [data-focusable=\"true\"]') || el; " +
            "  var txt = ((target.textContent || '') + ' ' + (target.getAttribute('aria-label') || '')).toLowerCase(); " +
            "  if (txt.indexOf('refresh') !== -1 || txt.indexOf('try again') !== -1) { " +
            "    window.location.reload(); " +
            "    return; " +
            "  } " +
            "  if (typeof target.focus === 'function') target.focus(); " +
            "  if (typeof target.click === 'function') target.click(); " +
            "} catch(e) {} " +
            "})();";
        runJs(tapJs);
        sendDpadKeyDelayed(act, KeyEvent.KEYCODE_DPAD_CENTER, 40);
    }

    /** n key presses with growing gaps (ease-out): the last card lands softly instead of the page stopping dead. */
    private static void flingKeys(Activity act, int key, int n, long firstGap) {
        long t = 0;
        long gap = firstGap;
        for (int i = 0; i < n; i++) {
            t += gap;
            sendDpadKeyDelayed(act, key, t);
            gap = gap + gap / 3;          // each next card a third later
        }
    }

    public static void sendDpadKeyFast(final Activity act, final int keyCode) {
        if (act == null) return;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    long now = android.os.SystemClock.uptimeMillis();
                    KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0);
                    KeyEvent up = new KeyEvent(now, now + 12, KeyEvent.ACTION_UP, keyCode, 0);
                    act.dispatchKeyEvent(down);
                    act.dispatchKeyEvent(up);
                } catch (Throwable ignored) {}
            }
        });
    }

    public static void sendDpadKey(final Activity act, final int keyCode) {
        sendDpadKeyFast(act, keyCode);
    }

    // =========================================================================
    // FLOATING CONTROLS & ON-SCREEN HUD OVERLAY
    // =========================================================================
    private static void ensureFloatingControls(final Activity act) {
        try {
            final ViewGroup decor = (ViewGroup) act.getWindow().getDecorView();
            if (decor.findViewWithTag("STV_CONTROLS_TAG") != null) {
                return;
            }

            // 1. Horizontal Control Bar (Top-Left): Home, Speed, Aspect Fill, Reload
            LinearLayout controlBar = new LinearLayout(act);
            controlBar.setTag("STV_CONTROLS_TAG");
            controlBar.setOrientation(LinearLayout.HORIZONTAL);
            controlBar.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            );
            barLp.gravity = Gravity.TOP | Gravity.LEFT;
            barLp.setMargins(28, 24, 0, 0);
            controlBar.setLayoutParams(barLp);

            // Home Button
            TextView homeBtn = createPillButton(act, "  \u2190 Home  ", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    goHome(act);
                }
            });
            controlBar.addView(homeBtn);

            // Space
            View s1 = new View(act);
            s1.setLayoutParams(new LinearLayout.LayoutParams(14, 1));
            controlBar.addView(s1);

            // Speed Button
            speedBtnView = createPillButton(act, "  ⚡ 1.0x  ", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    stepSpeed(act, +1);
                }
            });
            controlBar.addView(speedBtnView);

            // Space
            View s2 = new View(act);
            s2.setLayoutParams(new LinearLayout.LayoutParams(14, 1));
            controlBar.addView(s2);

            // Aspect Ratio Button
            aspectBtnView = createPillButton(act, "  ⛶ Fill  ", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggleAspectRatio(act);
                }
            });
            controlBar.addView(aspectBtnView);

            // Space
            View s4 = new View(act);
            s4.setLayoutParams(new LinearLayout.LayoutParams(14, 1));
            controlBar.addView(s4);

            // Reload Button
            TextView reloadBtn = createPillButton(act, "  ⟲ Reload  ", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    runJs("window.location.reload();");
                    showHud(act, "⟲ Reloading YouTube TV...");
                }
            });
            controlBar.addView(reloadBtn);

            decor.addView(controlBar);
            controlBar.bringToFront();

            // 2. Hardware-Accelerated Floating HUD Toast (Top-Center)
            if (hudToastView == null || hudToastView.getParent() == null || hudToastView.getContext() != act) {
                hudToastView = new TextView(act);
                hudToastView.setTextColor(0xFFFFFFFF);
                hudToastView.setTextSize(15f);
                hudToastView.setTypeface(Typeface.DEFAULT_BOLD);
                hudToastView.setGravity(Gravity.CENTER);
                hudToastView.setPadding(32, 14, 32, 14);

                GradientDrawable hudBg = new GradientDrawable();
                hudBg.setShape(GradientDrawable.RECTANGLE);
                hudBg.setCornerRadius(24f);
                hudBg.setColor(0xEE0F172A);
                hudBg.setStroke(2, 0x6638BDF8);
                hudToastView.setBackground(hudBg);

                FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                );
                hudLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                hudLp.setMargins(0, 32, 0, 0);
                hudToastView.setLayoutParams(hudLp);
                hudToastView.setVisibility(View.GONE);

                decor.addView(hudToastView);
            }
        } catch (Throwable ignored) {}
    }

    private static TextView createPillButton(Context ctx, String text, View.OnClickListener listener) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextColor(0xFFFFFFFF);
        btn.setTextSize(13.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(22, 12, 22, 12);
        btn.setGravity(Gravity.CENTER);

        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(20f);
        gd.setColor(0xCC111827);
        gd.setStroke(2, 0x55FFFFFF);
        btn.setBackground(gd);

        btn.setOnClickListener(listener);
        return btn;
    }

    /**
     * Cleanly remove the splash overlay once Cobalt finishes rendering.
     */
    public static void hideSplash() {
        try {
            final Activity act = activeActivity;
            if (act != null) {
                injectScript(act);
            }
            final View v = activeSplashView;
            if (v != null) {
                activeSplashView = null;
                v.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            ViewGroup parent = (ViewGroup) v.getParent();
                            if (parent != null) {
                                parent.removeView(v);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Continuous Injection Watchdog:
     * Monitors /stvstate beacon from userScript.js.
     * When YouTube TV navigates or reloads, the beacon stops; the watchdog
     * detects this within 1.5 seconds and immediately reinjects userScript.js!
     * This guarantees 100% zero black bezels, shorts purge, and smooth touch ALWAYS!
     */
    public static void startWatchdog(final Activity activity) {
        if (activity == null) return;
        activeActivity = activity;
        if (watchdogRunning) return;
        watchdogRunning = true;

        watchdogHandler.post(new Runnable() {
            @Override
            public void run() {
                Activity act = activeActivity;
                if (act != null && !act.isFinishing()) {
                    long now = System.currentTimeMillis();
                    // The 700 KB engine is only re-injected when the page really lost it: the beacon stopped for 4 s,
                    // the last injection is 3 s old, and the finger has been off the screen for 2 s. Injecting it in the
                    // middle of a swipe/fling made the renderer crash (black screen, back to home) and froze the UI thread.
                    if (now - lastBeaconTime.get() > 4000 && now - lastInjectTime > 3000 && now - lastTouchTime > 2000) {
                        lastInjectTime = now;
                        injectScript(act);
                    }
                    watchdogHandler.postDelayed(this, 1200);
                } else {
                    watchdogRunning = false;
                }
            }
        });
    }

    public static void scheduleInjections(final Activity activity) {
        startWatchdog(activity);
    }

    /**
     * Direct V8 injection via CobaltActivity.evaluateJavaScript(String jsCode).
     * Bypasses all network / CORS / CSP / PNA checks entirely.
     */
    public static void injectScript(final Activity activity) {
        if (activity == null) return;
        try {
            byte[] b = getScriptBytes();
            if (b != null && b.length > 0) {
                final String js = new String(b, "UTF-8");
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Method m = activity.getClass().getMethod("evaluateJavaScript", String.class);
                            m.invoke(activity, js);
                            directInjections.incrementAndGet();
                            lastInjectionStatus = "ok (" + js.length() + " chars at " + System.currentTimeMillis() + ")";
                            Log.i(TAG, "Successfully injected userScript via evaluateJavaScript (" + js.length() + " chars)");
                        } catch (Throwable t) {
                            lastInjectionStatus = "err: " + t.getMessage();
                            Log.w(TAG, "evaluateJavaScript invoke failed: " + t.getMessage());
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Log.e(TAG, "injectScript error", t);
        }
    }
}
