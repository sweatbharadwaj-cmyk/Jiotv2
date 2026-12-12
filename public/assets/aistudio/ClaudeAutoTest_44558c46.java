package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

/**
 * Bench harness: `adb shell am broadcast -a com.shwet.stv.AUTOTEST --ei count 100 --ei step 100 --ei dwell 10000 --ei engine 1`
 * plays every step-th channel of the open IPTV list for `dwell` ms and logs STVAUTO / STVTUNE / STVBUF lines for logcat.
 */
final class ClaudeAutoTest {
    private ClaudeAutoTest() {}

    private static boolean registered;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static volatile boolean running;
    private static volatile java.lang.ref.WeakReference<Activity> currentRef;      // weak: a static Activity would leak it after rotation / finish

    static void register(final Activity a) {
        currentRef = new java.lang.ref.WeakReference<Activity>(a);
        if (registered) return;
        registered = true;
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                java.lang.ref.WeakReference<Activity> ref = currentRef;
                final Activity act = ref == null ? null : ref.get();
                if (act == null || act.isFinishing()) return;
                android.util.Log.d("STVAUTO", "onReceive intent=" + i + " extras=" + i.getExtras() + " act=" + act);
                if (i.getBooleanExtra("stop", false)) {
                    running = false;
                    ClaudeVideo.setTestEngine(-1);
                    return;
                }
                if (i.hasExtra("mode")) {
                    final int m = i.getIntExtra("mode", 5);
                    final String findQ = i.getStringExtra("find");
                    final String ytUrl = i.getStringExtra("url");
                    H.post(new Runnable() {
                        @Override public void run() {
                            if (m == 7) {           // YT TV is opened via built-in ClaudeYtWeb
                                ClaudeMode.set(act, 7);
                            } else ClaudeMode.set(act, m);
                            if (findQ != null && findQ.length() > 0) {
                                final int[] tries = {0};
                                final Runnable finder = new Runnable() {
                                    @Override public void run() {
                                        boolean ok = ClaudeMode.playByNameOrUrl(act, findQ);
                                        if (!ok && tries[0]++ < 25) {
                                            H.postDelayed(this, 300);
                                        }
                                    }
                                };
                                H.postDelayed(finder, 400);
                            }
                        }
                    });
                    return;
                }
                if (i.hasExtra("find")) {
                    final String q = i.getStringExtra("find");
                    H.post(new Runnable() {
                        @Override public void run() {
                            final int[] tries = {0};
                            final Runnable finder = new Runnable() {
                                @Override public void run() {
                                    boolean ok = ClaudeMode.playByNameOrUrl(act, q);
                                    if (!ok && tries[0]++ < 25) {
                                        H.postDelayed(this, 300);
                                    }
                                }
                            };
                            H.post(finder);
                        }
                    });
                    return;
                }
                run(act, i.getIntExtra("start", 0), i.getIntExtra("count", 50), Math.max(1, i.getIntExtra("step", 1)),
                        i.getIntExtra("dwell", 10000), i.getIntExtra("engine", -1));
            }
        };
        IntentFilter f = new IntentFilter("com.shwet.stv.AUTOTEST");
        try {
            // Only holders of DUMP (adb shell) may send it: other installed apps can no longer drive playback / launch screens.
            if (Build.VERSION.SDK_INT >= 33) a.getApplicationContext().registerReceiver(r, f, "android.permission.DUMP", null, 2 /* Context.RECEIVER_EXPORTED */);
            else a.getApplicationContext().registerReceiver(r, f, "android.permission.DUMP", null);
            android.util.Log.d("STVAUTO", "ClaudeAutoTest receiver registered");
        } catch (Throwable ignore) {
        }
    }

    private static void run(final Activity a, final int start, final int count, final int step, final int dwell, final int engine) {
        if (running) return;
        running = true;
        ClaudeVideo.setTestEngine(engine);
        android.util.Log.d("STVAUTO", "BEGIN start=" + start + " count=" + count + " step=" + step + " dwell=" + dwell + " testEngine=" + engine + " playerEngine=" + ClaudeVideo.playerEngine);
        final int[] k = {0};
        H.post(new Runnable() {
            @Override public void run() {
                if (!running || k[0] >= count) {
                    running = false;
                    ClaudeVideo.setTestEngine(-1);
                    android.util.Log.d("STVAUTO", "END");
                    return;
                }
                int idx = start + k[0] * step;
                k[0]++;
                int n = ClaudeMode.autoStep(a, idx);
                if (n <= 0 || idx >= n) {
                    running = false;
                    ClaudeVideo.setTestEngine(-1);
                    android.util.Log.d("STVAUTO", "END list=" + n);
                    return;
                }
                H.postDelayed(this, dwell);
            }
        });
    }
}
