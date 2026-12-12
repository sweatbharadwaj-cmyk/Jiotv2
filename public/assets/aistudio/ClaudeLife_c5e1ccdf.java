package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks2;
import android.content.res.Configuration;
import android.os.Bundle;

/**
 * Keeps the whole TV light: when S.TV+ leaves the screen (TV standby, another app) or Android runs short of memory,
 * every picture cache is dropped. On a 2 GB TV the app's caches pushed the rest of the system into swap, so the TV
 * itself lagged after switching on.
 */
final class ClaudeLife implements Application.ActivityLifecycleCallbacks, ComponentCallbacks2 {
    private static boolean on;
    static volatile boolean visible = true;
    private static boolean wasStopped;
    private static boolean restoredInStart;
    private static java.lang.ref.WeakReference<Activity> activeMain;
    private static java.lang.ref.WeakReference<android.content.Intent> lastMainIntent;
    private static boolean procExitReceiverOn;
    private static final String ACTION_PREPARE_PROC_EXIT = "com.shwet.media.stvplus.PREPARE_PROC_EXIT";

    /** Every activity of this app that is on screen (Home or YouTube). */
    private static final java.util.Set<Activity> shown = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<Activity, Boolean>());
    private static final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final java.util.concurrent.atomic.AtomicBoolean trimGcQueued = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static android.content.Context appCtx;

    static void register(Activity a) {
        if (isMain(a)) {
            activeMain = new java.lang.ref.WeakReference<Activity>(a);
            lastMainIntent = new java.lang.ref.WeakReference<android.content.Intent>(a.getIntent());
        }
        if (on) return;
        on = true;
        shown.add(a);
        appCtx = a.getApplicationContext();
        // ClaudeHwCheck.blockSecureHevcAsync() removed: probing/mutating MediaCodecUtil at start caused v3avpud crashes on MediaTek.
        try {
            ClaudeLife l = new ClaudeLife();
            a.getApplication().registerActivityLifecycleCallbacks(l);
            a.getApplication().registerComponentCallbacks(l);
        } catch (Throwable ignore) {
        }
        if (!procExitReceiverOn && appCtx != null) {
            procExitReceiverOn = true;
            try {
                android.content.BroadcastReceiver r = new android.content.BroadcastReceiver() {
                    @Override public void onReceive(android.content.Context c, android.content.Intent i) {
                        visible = false;
                        try { ClaudeMode.tvStop(true); ClaudeMode.pauseAllTv(); ClaudeMode.stopWatchTv(); } catch (Throwable ignore) {}
                        try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
                        try { ClaudeMode.stopAudio(); } catch (Throwable ignore) {}
                        try { ClaudeCinema.stop(); } catch (Throwable ignore) {}
                        try { ClaudeOfflineVideo.stop(); } catch (Throwable ignore) {}
                        try { ClaudeAudioService.stop(appCtx); } catch (Throwable ignore) {}
                    }
                };
                android.content.IntentFilter f = new android.content.IntentFilter(ACTION_PREPARE_PROC_EXIT);
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    appCtx.registerReceiver(r, f, android.content.Context.RECEIVER_NOT_EXPORTED);
                } else {
                    appCtx.registerReceiver(r, f);
                }
            } catch (Throwable ignore) {
                procExitReceiverOn = false;
            }
        }
    }

    static volatile long lastInput = android.os.SystemClock.uptimeMillis();

    /**
     * Next frame of a looping animation. Full speed only for the selected item; everything else a third of that;
     * after 20 s without a remote press about 4 frames a second; nothing while the app is off screen
     * (30 views at 30 fps kept the TV's GPU and a CPU core busy all the time).
     */
    static void next(android.view.View v, int base) {
        if (!visible || v == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        long idle = now - lastInput;
        int iv;
        if (idle > 10000) {
            iv = 1000; // 1 fps when idle (saves CPU / prevents heat)
        } else if (idle > 3000) {
            iv = 250;  // 4 fps
        } else {
            iv = (v.isSelected() || v.isFocused()) ? 50 : 125;
        }
        v.postInvalidateDelayed(iv - (now % iv));
    }

    private static boolean isMain(Activity a) {
        return a != null && a.getClass().getName().endsWith(".MainActivity");
    }

    static void trim(boolean deep) {
        try { ClaudeMode.trimCaches(deep); } catch (Throwable ignore) {}
        try { ClaudeImg.clearMemory(); } catch (Throwable ignore) {}
        try { ClaudeGrid.trimAll(deep); } catch (Throwable ignore) {}
        if (deep) {
            try { ClaudeWeather.clearCaches(); } catch (Throwable ignore) {}
            try { ClaudePills.trimMemory(); } catch (Throwable ignore) {}
            try { ClaudeHome.trimCaches(); } catch (Throwable ignore) {}
            try { ClaudeVideo.trimCaches(); } catch (Throwable ignore) {}
            try { ClaudeCinema.trimCaches(); } catch (Throwable ignore) {}
            try { ClaudeOfflineMusic.trimCaches(); } catch (Throwable ignore) {}
        }
        trimGcQueued.set(false);
    }

    @Override public void onActivityStopped(Activity a) {
        shown.remove(a);
        if (!isMain(a)) return;
        Activity curMain = activeMain == null ? null : activeMain.get();
        if (curMain != null && curMain != a) return;
        visible = false;
        wasStopped = true;
        restoredInStart = false;
        try { ClaudePills.appVisible(false); } catch (Throwable ignore) {}   // Home pill timers (audio poll, scores, weather...) stop while hidden
        try { ClaudeHome.stopLoops(); } catch (Throwable ignore) {}
        try { ClaudeCornerGear.stopLoops(); } catch (Throwable ignore) {}
        boolean pip = false;
        try { pip = a.isInPictureInPictureMode(); } catch (Throwable ignore) {}
        if (!pip) {
            // Keep audio playing on screen lock - do NOT stop radio/music/YouTube/TV audio
            // Just pause UI loops, keep wake lock + audio focus active
            try { ClaudeHome.stopLoops(); } catch (Throwable ignore) {}
            try { ClaudeCornerGear.stopLoops(); } catch (Throwable ignore) {}
            try { ClaudePills.appVisible(false); } catch (Throwable ignore) {}
            // Do NOT call tvStop(true), jioSurfaces(false), stopAudio() - keep audio playing
            if (!a.isChangingConfigurations()) {
                try { if (ClaudeSet.showing()) ClaudeSet.close(a); } catch (Throwable ignore) {}
                if (ClaudeHome.showing()) {
                    try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                }
            }
        }
        ui.removeCallbacks(release);
        ui.post(new Runnable() {
            @Override public void run() {
                if (!visible) trim(true);
            }
        });
        ui.postDelayed(release, 1500);
    }

    /** Background release sweep: free any remaining heavy WebViews/audio if still off-screen. */
    private static final Runnable release = new Runnable() {
        @Override public void run() {
            if (visible) return;
            try { ClaudeYtWeb.bgRelease(); } catch (Throwable ignore) {}
            try { ClaudeYtNative.bgRelease(); } catch (Throwable ignore) {}
            if (!ClaudeMode.isAnyAudioActive()) {
                try { ClaudeMode.stopAudio(); } catch (Throwable ignore) {}
                try { ClaudeOtt.bgRelease(); } catch (Throwable ignore) {}
                try { ClaudeOnlineMusic.bgRelease(); } catch (Throwable ignore) {}
            }
            trim(true);
        }
    };

    @Override public void onActivityStarted(Activity a) {
        shown.add(a);
        if (isMain(a)) {
            activeMain = new java.lang.ref.WeakReference<Activity>(a);
            visible = true;
            try { ClaudePills.appVisible(true); } catch (Throwable ignore) {}
            ui.removeCallbacks(release);
            try { ClaudeYtWeb.bgResume(); } catch (Throwable ignore) {}
            boolean ytOpen = false;
            try { ytOpen = ClaudeYt.showing(); } catch (Throwable ignore) {}
            if (ClaudeHome.ytOpened) {
                ClaudeHome.ytOpened = false;
                if (!ytOpen) {
                    try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                    ClaudeMode.cur = -1;
                    ClaudeHome.show(a);
                    restoredInStart = true;
                    wasStopped = false;
                }
                return;
            }
            if (ytOpen) return;
            if (ClaudeHome.showing()) {
                try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                ClaudeHome.bringVisible(a);
                try { ClaudeMem.sleepJio(a); } catch (Throwable ignore) {}
                wasStopped = false;
                return;
            }
            if (wasStopped) {
                boolean keepJio = ClaudeMode.cur == 0 && (ClaudeX.onLoginScreen(a) || ClaudeX.isNativeLoginOpen() || !ClaudeX.isLoggedOutSafe());
                if (!ClaudeMode.isAnyAudioActive() && !keepJio) {
                    try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                    ClaudeMode.cur = -1;
                    ClaudeHome.show(a);
                    restoredInStart = true;
                    wasStopped = false;
                } else {
                    if (ClaudeMode.cur != 0) {
                        try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                    }
                    if (!ClaudeMem.hasFullscreenOverlay(a)) {
                        try { ClaudeMem.wakeJio(a); } catch (Throwable ignore) {}
                        if (keepJio) {
                            try {
                                ClaudeMode.jioSurfaces(true);
                                ClaudeMode.tvStop(false);
                                ClaudeX.startJioLoop(a);
                            } catch (Throwable ignoreJio) {}
                        }
                    }
                    wasStopped = false;
                }
            }
        }
    }

    /**
     * TABLET: Never kill the process with killProcess(myPid()) when an activity stops.
     * On Android tablets, killing the process while an activity is in Recent Tasks / background
     * causes the Android OS ActivityManager to treat it as an unexpected crash and restart MainActivity,
     * which prevents the user from closing/cleaning the app from Recent Tasks / RAM clean.
     */
    private void scheduleExit() {
        trim(true);
    }

    @Override public void onTrimMemory(int level) {
        if (level >= TRIM_MEMORY_UI_HIDDEN || level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL) trim(level >= TRIM_MEMORY_UI_HIDDEN);
        if (level >= TRIM_MEMORY_UI_HIDDEN && !visible && !ClaudeMode.isAnyAudioActive()) {
            try { ClaudeVideo.stop(); ClaudeVideo.setSurfacesVisible(false); } catch (Throwable ignore) {}
        }
    }

    @Override public void onLowMemory() {
        trim(true);
        if (!visible && !ClaudeMode.isAnyAudioActive()) {
            try { ClaudeVideo.stop(); ClaudeVideo.setSurfacesVisible(false); } catch (Throwable ignore) {}
        }
    }

    @Override public void onConfigurationChanged(Configuration c) {}
    @Override public void onActivityCreated(Activity a, Bundle b) {
        if (isMain(a)) {
            Activity prev = activeMain == null ? null : activeMain.get();
            if (prev != null && prev != a) {
                try { ClaudeHome.onMainDestroyed(prev); } catch (Throwable ignore) {}
            }
            activeMain = new java.lang.ref.WeakReference<Activity>(a);
            lastMainIntent = new java.lang.ref.WeakReference<android.content.Intent>(a.getIntent());
        }
    }
    @Override public void onActivityResumed(Activity a) {
        if (isMain(a)) {
            activeMain = new java.lang.ref.WeakReference<Activity>(a);
            android.content.Intent curIntent = a.getIntent();
            android.content.Intent prevIntent = lastMainIntent == null ? null : lastMainIntent.get();
            if (curIntent != null && curIntent != prevIntent) {
                lastMainIntent = new java.lang.ref.WeakReference<android.content.Intent>(curIntent);
                try { ClaudeHome.onNewMainIntent(a, curIntent); } catch (Throwable ignore) {}
            }
            volWatch(a);
            visible = true;
            boolean stoppedBefore = wasStopped;
            wasStopped = false;
            restoredInStart = false;
            try { ClaudePills.appVisible(true); } catch (Throwable ignore) {}
            boolean ytOpen = false;
            try { ytOpen = ClaudeYt.showing(); } catch (Throwable ignore) {}
            if (ClaudeHome.ytOpened) {
                ClaudeHome.ytOpened = false;
                if (!ytOpen) {
                    try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                    ClaudeMode.cur = -1;
                    ClaudeHome.show(a);
                }
                return;
            }
            // YouTube open (e.g. coming back from Google's passkey / "verify it's you" screen during sign-in): stay in YouTube, never jump to Home
            if (ytOpen) return;
            if (ClaudeHome.showing()) {
                try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                ClaudeHome.bringVisible(a);
                try { ClaudeHome.resumeLoops(a); } catch (Throwable ignore) {}
                try { ClaudeMode.jioSurfaces(false); ClaudeMem.sleepJio(a); } catch (Throwable ignore) {}
                return;
            }
            if (stoppedBefore) {
                boolean keepJio = ClaudeMode.cur == 0 && (ClaudeX.onLoginScreen(a) || ClaudeX.isNativeLoginOpen() || !ClaudeX.isLoggedOutSafe());
                if (!ClaudeMode.isAnyAudioActive() && !keepJio) {
                    try { ClaudeMode.removeFloatingHeader(a); } catch (Throwable ignore) {}
                    ClaudeMode.cur = -1;
                    ClaudeHome.show(a);
                } else if (!ClaudeMem.hasFullscreenOverlay(a)) {
                    try { ClaudeMem.wakeJio(a); } catch (Throwable ignore) {}
                    if (keepJio) {
                        try {
                            ClaudeMode.jioSurfaces(true);
                            ClaudeMode.tvStop(false);
                            ClaudeX.startJioLoop(a);
                        } catch (Throwable ignoreJio) {}
                    }
                }
            } else {
                if (ClaudeMode.cur == 0) {
                    try { ClaudeMem.wakeJio(a); ClaudeMode.tvStop(false); } catch (Throwable ignore) {}
                } else if (((ClaudeMode.cur == 5 && !ClaudeMode.isBrowsingIptv()) || ClaudeMode.cur == 3 || ClaudeMode.cur == 4)
                        && ClaudeMode.isPlaying() && !ClaudeMode.isPaused()) {
                    try { ClaudeVideo.setSurfacesVisible(true); ClaudeVideo.setPlaying(true); } catch (Throwable ignore) {}
                }
            }
        }
    }
    @Override public void onActivityPaused(Activity a) {
        if (!isMain(a)) return;
        Activity curMain = activeMain == null ? null : activeMain.get();
        if (curMain != null && curMain != a) return;
        visible = false;
        boolean pip = false;
        try { pip = a.isInPictureInPictureMode(); } catch (Throwable ignore) {}
        if (!pip) {
            try { ClaudePills.appVisible(false); } catch (Throwable ignore) {}
            if (!ClaudeMode.isAnyAudioActive()) {
                try { ClaudeVideo.setPlaying(false); } catch (Throwable ignore) {}
            }
            // Defer WebView & Jio reflection pauses out of synchronous onPause so KEYCODE_HOME finishes within Android's pause window.
            ui.post(new Runnable() {
                @Override public void run() {
                    if (visible) return;
                    try { ClaudeYtWeb.bgPause(); } catch (Throwable ignore) {}
                    try { ClaudeYtNative.bgPause(); } catch (Throwable ignore) {}
                    try { ClaudeOtt.bgPause(); } catch (Throwable ignore) {}
                    try { ClaudeOnlineMusic.bgPause(); } catch (Throwable ignore) {}
                    try {
                        if (ClaudeMode.cur == 0 && !ClaudeX.onLoginScreen(a) && !ClaudeX.isNativeLoginOpen()) ClaudeMode.pauseAllTv();
                        ClaudeMode.stopWatchTv();
                    } catch (Throwable ignore) {}
                }
            });
        }
    }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {
        shown.remove(a);
        // Stop handlers/video/audio/service/WebView cleanly when active MainActivity is destroyed (never killProcess zombie) and NOT rotating
        if (isMain(a) && !a.isChangingConfigurations()) {
            Activity curMain = activeMain == null ? null : activeMain.get();
            if (curMain != null && curMain != a) return;
            if (curMain == a) activeMain = null;
            visible = false;
            ui.removeCallbacksAndMessages(null);
            try { ClaudeHome.stopLoops(); } catch (Throwable ignore) {}
            try { ClaudeMode.stopWatchTv(); } catch (Throwable ignore) {}
            try { ClaudeCornerGear.stopLoops(); } catch (Throwable ignore) {}
            try { ClaudePills.appVisible(false); } catch (Throwable ignore) {}
            try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
            try { ClaudeMode.stopAudio(); } catch (Throwable ignore) {}
            try { ClaudeCinema.stop(); } catch (Throwable ignore) {}
            try { ClaudeOfflineVideo.stop(); } catch (Throwable ignore) {}
            try { ClaudeAudioService.stop(a); } catch (Throwable ignore) {}
            try { ClaudeYtWeb.bgRelease(); } catch (Throwable ignore) {}
            try { ClaudeOtt.stop(); } catch (Throwable ignore) {}
            try { ClaudeOnlineMusic.stop(); } catch (Throwable ignore) {}
            try { ClaudeHome.onMainDestroyed(a); } catch (Throwable ignore) {}
        }
    }

    // ---- TV: YT TV (Cobalt) remote window hook, copied unchanged from the TV project ----

    static void hookCobaltWindow(Activity a) {
        try {
            if ("dev.cobalt.app.MainActivity".equals(a.getClass().getName())) {
                final android.view.Window w = a.getWindow();
                final android.view.Window.Callback base = w.getCallback();
                if (base != null && !java.lang.reflect.Proxy.isProxyClass(base.getClass())) {
                    final Activity act = a;
                    final long[] st = {0, 0};          // last OK time, presses in a row
                    w.setCallback((android.view.Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                            android.view.Window.Callback.class.getClassLoader(), new Class<?>[] {android.view.Window.Callback.class},
                            new java.lang.reflect.InvocationHandler() {
                                @Override public Object invoke(Object proxy, java.lang.reflect.Method m, Object[] args) throws Throwable {
                                    if ("dispatchKeyEvent".equals(m.getName()) && args != null && args[0] instanceof android.view.KeyEvent) {
                                        android.view.KeyEvent e = (android.view.KeyEvent) args[0];
                                        int k = e.getKeyCode();
                                        boolean ok = k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;
                                        if (ClaudeSet.showing()) {           // the menu is open: keys move through it
                                            if (k == android.view.KeyEvent.KEYCODE_BACK) {
                                                if (e.getAction() == android.view.KeyEvent.ACTION_UP) ClaudeSet.back(act);
                                                return true;
                                            }
                                            // straight to the views: decor.dispatchKeyEvent() calls the window callback (this proxy) again, and with
                                            // Chromium's own callback wrapper in the chain that looped forever (ANR in the ":yt" process)
                                            return w.superDispatchKeyEvent(e);
                                        }
                                        if (k == android.view.KeyEvent.KEYCODE_MENU) {       // the remote's Menu key opens the S.TV menu here too
                                            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                                                ClaudeSet.section = "YT";
                                                ClaudeSet.show(act);
                                            }
                                            return true;
                                        }
                                        if (ok && e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                                            long now = e.getEventTime();
                                            st[1] = now - st[0] < 450 ? st[1] + 1 : 1;
                                            st[0] = now;
                                            if (st[1] >= 4) {
                                                st[1] = 0;
                                                ClaudeSet.section = "YT";
                                                ClaudeSet.show(act);
                                                return true;
                                            }
                                        }
                                    }
                                    try {
                                        return m.invoke(base, args);
                                    } catch (java.lang.reflect.InvocationTargetException ite) {
                                        throw ite.getCause();
                                    }
                                }
                            }));
                }
            }
        } catch (Throwable ignore) {
        }
    }

    // ---- TV: the TCL remote changes the volume in the system before any app sees the key; show the NEW glass volume bar on every change ----
    private static android.content.BroadcastReceiver volRx;
    private static java.lang.ref.WeakReference<Activity> volAct;
    static void volWatch(Activity a) {
        try {
            if (true) return;      // owner 2026-12-01: two volume bars showed (TCL's own cannot be hidden) - keep only one
            volAct = new java.lang.ref.WeakReference<Activity>(a);
            if (volRx != null) return;
            volRx = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c, android.content.Intent in) {
                    try {
                        if (in.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != android.media.AudioManager.STREAM_MUSIC) return;
                        final Activity aa = volAct == null ? null : volAct.get();
                        if (aa == null || !visible || aa.isFinishing()) return;
                        android.media.AudioManager am = (android.media.AudioManager) aa.getSystemService(android.content.Context.AUDIO_SERVICE);
                        final float lv = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / (float) Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
                        aa.runOnUiThread(new Runnable() { @Override public void run() { ClaudeSideBar.show(aa, false, lv); } });
                    } catch (Throwable ignore) {}
                }
            };
            a.getApplicationContext().registerReceiver(volRx, new android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"));
        } catch (Throwable ignore) {}
    }}
