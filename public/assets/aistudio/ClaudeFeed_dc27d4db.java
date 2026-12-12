package com.jio.jioplay.jiotvplustwo;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What is popular right now, for the moving wall on Home: shows airing today (TVMaze: India, US, UK), top movies and
 * top songs (iTunes charts, India and world). Fetched from the internet, cached on the device, refreshed on every start.
 * Item = {title, subtitle, imageUrl}.
 */
final class ClaudeFeed {
    private ClaudeFeed() {}

    interface Done {
        void got(List<String[]> items);
    }

    private static final long FRESH_MS = 20 * 60 * 1000L;
    private static boolean busy;

    private static File file(Context c) {
        return new File(c.getFilesDir(), "wall_feed2.txt");
    }

    /** What was fetched last time (may be empty on the very first start). */
    static List<String[]> cached(Context c) {
        List<String[]> out = new ArrayList<String[]>();
        try {
            File f = file(c);
            if (!f.exists()) return out;
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String ln;
            while ((ln = r.readLine()) != null) {
                String[] p = ln.split("\t", -1);
                if (p.length >= 4 && p[2].startsWith("http")) out.add(new String[] {p[0], p[1], p[2], p[3]});
            }
            r.close();
        } catch (Throwable ignore) {
        }
        return out;
    }

    static boolean stale(Context c) {
        File f = file(c);
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > FRESH_MS;
    }

    /** Fetch in the background; `done` runs on the main thread with the new list. */
    static void refresh(final Context app, final Done done) {
        synchronized (ClaudeFeed.class) {
            if (busy) return;
            busy = true;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<String[]> all = new ArrayList<String[]>();
                    Set<String> seen = new HashSet<String>();
                    shows(all, seen, "IN", 10);
                    shows(all, seen, "US", 12);
                    shows(all, seen, "GB", 8);
                    itunes(all, seen, "https://itunes.apple.com/in/rss/topmovies/limit=16/json", true);
                    itunes(all, seen, "https://itunes.apple.com/us/rss/topmovies/limit=10/json", true);
                    itunes(all, seen, "https://itunes.apple.com/in/rss/topsongs/limit=16/json", false);
                    itunes(all, seen, "https://itunes.apple.com/us/rss/topsongs/limit=10/json", false);
                    if (all.size() < 8) return;
                    Collections.shuffle(all, new java.util.Random(System.currentTimeMillis() / 600000L));
                    StringBuilder sb = new StringBuilder();
                    for (String[] a : all) sb.append(a[0].replace('\t', ' ')).append('\t').append(a[1].replace('\t', ' ')).append('\t').append(a[2]).append('\t').append(a[3]).append('\n');
                    FileOutputStream o = new FileOutputStream(file(app));
                    try { o.write(sb.toString().getBytes("UTF-8")); } finally { o.close(); }
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                        @Override public void run() { done.got(all); }
                    });
                } catch (Throwable ignore) {
                } finally {
                    synchronized (ClaudeFeed.class) {
                        busy = false;
                    }
                }
            }
        }).start();
    }

    private static String get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36");
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            char[] b = new char[8192];
            int n;
            while ((n = r.read(b)) > 0 && sb.length() < 4000000) sb.append(b, 0, n);
            return sb.toString();
        } finally {
            if (r != null) try { r.close(); } catch (Throwable ignore) {}
            c.disconnect();
        }
    }

    /** Shows airing today in a country, most popular first. */
    private static void shows(List<String[]> out, Set<String> seen, String country, int max) {
        try {
            String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            JSONArray a = new JSONArray(get("https://api.tvmaze.com/schedule?country=" + country + "&date=" + day));
            List<JSONObject> list = new ArrayList<JSONObject>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject s = a.getJSONObject(i).optJSONObject("show");
                if (s != null && s.optJSONObject("image") != null) list.add(s);
            }
            Collections.sort(list, new java.util.Comparator<JSONObject>() {
                @Override public int compare(JSONObject x, JSONObject y) {
                    return y.optInt("weight") - x.optInt("weight");
                }
            });
            int n = 0;
            for (JSONObject s : list) {
                String name = s.optString("name");
                if (name.length() == 0 || !seen.add("s:" + name)) continue;
                JSONObject net = s.optJSONObject("network");
                if (net == null) net = s.optJSONObject("webChannel");
                String sub = "On now" + (net != null ? "  ·  " + net.optString("name") : "");
                String img = s.getJSONObject("image").optString("original", s.getJSONObject("image").optString("medium"));
                if (img.startsWith("http://")) img = "https://" + img.substring(7);
                out.add(new String[] {name, sub, img, "s"});
                if (++n >= max) break;
            }
        } catch (Throwable ignore) {
        }
    }

    private static void itunes(List<String[]> out, Set<String> seen, String url, boolean movie) {
        try {
            JSONArray e = new JSONObject(get(url)).getJSONObject("feed").getJSONArray("entry");
            for (int i = 0; i < e.length(); i++) {
                JSONObject x = e.getJSONObject(i);
                String name = x.getJSONObject("im:name").getString("label");
                if (!seen.add((movie ? "m:" : "t:") + name)) continue;
                String artist = x.has("im:artist") ? x.getJSONObject("im:artist").optString("label") : "";
                JSONArray im = x.getJSONArray("im:image");
                String img = im.getJSONObject(im.length() - 1).getString("label");
                img = img.replaceAll("/\\d+x\\d+bb\\.(png|jpg)$", movie ? "/320x480bb.jpg" : "/400x400bb.jpg");
                out.add(new String[] {name, (movie ? "Top movie" : "Top song") + (artist.length() > 0 ? "  ·  " + artist : ""), img, movie ? "m" : "t"});
            }
        } catch (Throwable ignore) {
        }
    }
}
