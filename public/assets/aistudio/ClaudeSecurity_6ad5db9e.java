package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import java.io.BufferedReader;
import java.io.FileReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Runtime integrity, anti-debug, anti-hooking, and tapjacking guard.
 */
final class ClaudeSecurity {
    private ClaudeSecurity() {}

    private static volatile boolean secThreadStarted = false;

    // SHA-256 of stv_release.jks (stvplus alias) XOR'd with 0x5A
    private static final byte[] EXP_XOR = new byte[]{
        (byte) 0x56, (byte) 0x80, (byte) 0xdf, (byte) 0x0e,
        (byte) 0x19, (byte) 0x91, (byte) 0x33, (byte) 0x8c,
        (byte) 0x9e, (byte) 0x9e, (byte) 0x46, (byte) 0x4b,
        (byte) 0xf8, (byte) 0x05, (byte) 0x85, (byte) 0xc0,
        (byte) 0x20, (byte) 0xc1, (byte) 0x1d, (byte) 0xe4,
        (byte) 0x59, (byte) 0xd5, (byte) 0x36, (byte) 0xd9,
        (byte) 0xc8, (byte) 0x36, (byte) 0x3b, (byte) 0x57,
        (byte) 0x0f, (byte) 0x16, (byte) 0xc0, (byte) 0x31
    };

    /** SHA-256 of Play Console's "App signing key certificate", each byte XOR 0x5A. FILL BEFORE PLAY UPLOAD. */
    private static final byte[][] PLAY_XOR = new byte[][]{};

    private static boolean matches(byte[] actual, byte[] xored) {
        if (xored == null || actual == null || xored.length != actual.length) return false;
        int diff = 0;
        for (int i = 0; i < xored.length; i++) diff |= (actual[i] ^ (byte) (xored[i] ^ 0x5A));
        return diff == 0;
    }

    public static void guardApp(final Activity a) {
        if (a == null) return;
        try {
            a.getWindow().getDecorView().setFilterTouchesWhenObscured(true);
        } catch (Throwable ignore) {}

        if (isDebugged(a) || !validSignature(a)) {
            kill(a);
            return;
        }

        if (!secThreadStarted) {
            secThreadStarted = true;
            // One light daemon thread for the whole process (never one per Activity). It holds the Activity only weakly, checks
            // every 30 s while the app is on screen, needs TWO hits in a row before it acts (no single false positive can kill the
            // app), and ends for good when the Activity is gone (no endless loop on a dead screen).
            final java.lang.ref.WeakReference<Activity> ref = new java.lang.ref.WeakReference<Activity>(a);
            new Thread(new Runnable() {
                @Override public void run() {
                    int hits = 0;
                    while (true) {
                        try { Thread.sleep(30000); } catch (InterruptedException e) { return; }
                        final Activity cur = ref.get();
                        if (cur == null || cur.isFinishing() || cur.isDestroyed()) { secThreadStarted = false; return; }
                        if (!ClaudeLife.visible) continue;                      // in the background: nothing to inspect
                        if (hasMaliciousInspector()) hits++; else hits = 0;
                        if (hits >= 2) {
                            cur.runOnUiThread(new Runnable() {
                                @Override public void run() { kill(cur); }
                            });
                            return;
                        }
                    }
                }
            }, "stv-sec") {{ setDaemon(true); setPriority(Thread.MIN_PRIORITY); }}.start();
        }
    }

    static boolean isDebugged(Activity a) {
        try {
            if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return true;
            if ((a.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) return true;
            BufferedReader r = new BufferedReader(new FileReader("/proc/self/status"));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("TracerPid:")) {
                    r.close();
                    return Integer.parseInt(line.substring(10).trim()) > 0;
                }
            }
            r.close();
        } catch (Throwable ignore) {}
        return false;
    }

    static boolean hasMaliciousInspector() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/self/maps"));
            String line;
            int n = 0;
            while ((line = r.readLine()) != null && n++ < 6000) {
                String l = line.toLowerCase(java.util.Locale.ROOT);
                // exact hooking-library names only: loose words like "pine"/"epic"/"whale" matched normal system
                // libraries and would have killed the app on ordinary users' phones
                if (l.contains("frida") || l.contains("gum-js") || l.contains("xposedbridge") || l.contains("libxposed")
                        || l.contains("lsposed") || l.contains("liblspd") || l.contains("edxposed") || l.contains("libsubstrate")
                        || l.contains("libsandhook") || l.contains("libpine.so") || l.contains("libwhale.so")
                        || l.contains("libepic.so")) {
                    r.close();
                    return true;
                }
            }
            r.close();
        } catch (Throwable ignore) {}

        for (int port : new int[]{27042, 27043}) {
            Socket s = null;
            try {
                s = new Socket();
                s.connect(new InetSocketAddress("127.0.0.1", port), 100);
                return true;
            } catch (Throwable ignore) {
            } finally {
                if (s != null) try { s.close(); } catch (Throwable ignore) {}
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    static boolean validSignature(Activity a) {
        try {
            byte[] cert = null;
            PackageManager pm = a.getPackageManager();
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(a.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo != null && pi.signingInfo.getApkContentsSigners() != null && pi.signingInfo.getApkContentsSigners().length > 0) {
                    cert = pi.signingInfo.getApkContentsSigners()[0].toByteArray();
                }
            } else {
                PackageInfo pi = pm.getPackageInfo(a.getPackageName(), PackageManager.GET_SIGNATURES);
                if (pi.signatures != null && pi.signatures.length > 0) {
                    cert = pi.signatures[0].toByteArray();
                }
            }
            if (cert == null) return true;
            byte[] actual = MessageDigest.getInstance("SHA-256").digest(cert);
            if (matches(actual, EXP_XOR)) return true;
            // Play App Signing: Google re-signs the app with ITS key, so the Play-installed app carries the
            // "App signing key certificate" from Play Console -> App integrity. Its SHA-256 must be listed here
            // or every Play install would kill itself.
            for (byte[] x : PLAY_XOR) if (matches(actual, x)) return true;
            return false;
        } catch (Throwable e) {
            return true;
        }
    }

    private static void kill(Activity a) {
        try { a.finishAffinity(); } catch (Throwable ignore) {}
        Process.killProcess(Process.myPid());
    }
}
