package com.jio.jioplay.jiotvplustwo;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Faster IPTV channel changes: once a channel is playing, the playlists of the channels next to it are fetched in the background,
 * so the connection to the provider is already open (kept alive and reused) and its server has the streams ready when you press next / previous.
 */
final class ClaudeWarm {
    private ClaudeWarm() {}

    private static final Map<String, Long> DONE = new HashMap<String, Long>();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "STVWarm");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        }
    });

    /** Warms the channels around position `idx` of `shown` (item[2] is the stream address). */
    static void around(final List<String[]> shown, final int idx) {
        if (shown == null || shown.isEmpty() || idx < 0) return;
        final int n = shown.size();
        final String[] picks = new String[4];
        int[] off = {1, -1, 2, -2};
        for (int k = 0; k < off.length; k++) {
            int i = (((idx + off[k]) % n) + n) % n;
            String[] it = shown.get(i);
            picks[k] = it != null && it.length > 2 ? it[2] : null;
        }
        POOL.execute(new Runnable() {
            @Override public void run() {
                try {
                    Thread.sleep(1500);                    // let the channel that was asked for start first
                } catch (InterruptedException e) {
                    return;
                }
                for (String u : picks) fetch(u);
            }
        });
    }

    private static void fetch(String u) {
        // Never pre-warm single-connection /live/ Xtream URLs: concurrent requests consume max_cons=1 slots.
        if (u == null || !u.startsWith("http") || !u.contains(".m3u8") || u.contains("/live/")) return;
        long now = System.currentTimeMillis();
        synchronized (DONE) {
            Long last = DONE.get(u);
            if (last != null && now - last < 20000) return;
            if (DONE.size() > 200) DONE.clear();
            DONE.put(u, now);
        }
        HttpURLConnection c = null;
        InputStream in = null;
        try {
            c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (c.getResponseCode() != 200) return;
            in = c.getInputStream();
            byte[] b = new byte[8192];
            int total = 0, r;
            while ((r = in.read(b)) > 0 && total < 65536) total += r;        // read it all so the connection goes back to the pool for the player to reuse
        } catch (Throwable ignore) {
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignore) {
            }
            try {
                if (c != null) c.disconnect();
            } catch (Throwable ignore) {
            }
        }
    }
}
