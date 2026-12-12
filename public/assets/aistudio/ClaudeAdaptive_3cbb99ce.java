package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * S.TV: new channels from the GitHub repo amazeyourself/adaptive-streams appear on their own.
 * In a background thread (at most once every 12 h) the repo's git tree is read, the India (streams/in/**) entries and the
 * Hindi / English / Indian channels from the other countries are picked by folder / file-name keywords, and written to a
 * small cache file as "lang|name|url|logo|category|" lines (the ClaudeVideoData format). ClaudeMode merges whatever is
 * not already in its S.TV list. Never blocks the UI; every failure (offline, rate limit, bad JSON) is swallowed.
 */
final class ClaudeAdaptive {
    private ClaudeAdaptive() {}

    interface Done { void added(List<String[]> fresh); }

    private static final String TREE = "https://api.github.com/repos/amazeyourself/adaptive-streams/git/trees/main?recursive=1";
    private static final String RAW = "https://raw.githubusercontent.com/amazeyourself/adaptive-streams/refs/heads/main/";
    private static final String PREFS = "stv_adaptive";
    private static final long EVERY = 12L * 60 * 60 * 1000;
    private static final long RETRY = 60L * 60 * 1000;          // after a failure: try again in an hour, not 12
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final Pattern PATH = Pattern.compile("\"path\"\\s*:\\s*\"(streams/[^\"]+\\.m3u8?)\"", Pattern.CASE_INSENSITIVE);

    private static volatile List<String[]> mem;
    private static volatile boolean running;

    // ---- keywords ------------------------------------------------------------------------------------------------------

    private static final String[][] REGION = {
        {"Bengali", "bangla|ghanta|bengal|kolkata"},
        {"Marathi", "marathi|taas|saam|lokmat"},
        {"Gujarati", "gujarat|kalak|sandesh"},
        {"Tamil", "tamil|polimer|puthuyugam|kalaignar|vendhar|^madhatv|athavan|sivan|sankara|subin|ntctv|ultimatetv|thanthi|suntv|vijay|seithigal"},
        {"Telugu", "telugu|^etv|^tnews|v6news|manatv|krishnavani|vanitha|bigtv|studioone|^pmc|sakshi|^tv5|gemini|telangana|andhra"},
        {"Malayalam", "malayalam|asianet|jaihind|jeevan|mazhavil|manorama|shalom|kairali|mathrubhumi|kerala"},
        {"Kannada", "kannada|suvarna|udaya"},
        {"Punjabi", "punjab|ptc"},
        {"Odia", "odia|odisha|kalinga"},
        {"Bhojpuri", "bhojpuri"},
        {"Urdu", "urdu|salaam"},
        {"Assamese", "assam"},
    };
    private static final Pattern ENGLISH = Pattern.compile(
        "ndtv24|24x7|mirrornow|^republictv$|^timesnow$|goodtimes|wion|cnn|bbc|indiatoday|cnbc|etnow|bloomberg|skynews|aljazeera|france24|euronews|dwnews|newsx",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern HINDI = Pattern.compile(
        "hindi|zee|colors|sony|star|utsav|aajtak|aaj|ndtv|abp|india|bharat|news18|republic|times|rishtey|b4u|9x|dangal|sab|"
        + "discovery|animal|history|cartoon|tlc|pogo|nick|shemaroo|goldmines|manoranjan|bhakti|aastha|sanskar",
        Pattern.CASE_INSENSITIVE);

    private static String category(String k) {
        if (k.matches(".*(business|profit|cnbc|etnow|bloomberg).*")) return "Business";
        if (k.matches("^zee(bihar|rajasthan|delhi|mp|up|punjab|madhya|uttar|odisha|hindustan|bharat|24).*")) return "News";
        if (k.matches(".*(news|ndtvindia|salaam|ghanta|taas|kalak|navbharat|seithigal|24x7|mirror|republic|timesnow|aajtak|abp|zeebharat|cnn|bbc|wion|aljazeera|france24|euronews|^tnews|v6|bigtv).*")) return "News";
        if (k.matches(".*(cinema|cineplex|movie|talkies|action|flix).*")) return "Movies";
        if (k.matches(".*(cartoon|kids|pogo|nick|disney|sonic|junior).*")) return "Kids";
        if (k.matches(".*(discovery|animal|history|natgeo|science|nature).*")) return "Documentary";
        if (k.matches(".*(music|9x|mastii|beats|songs).*")) return "Music";
        if (k.matches(".*(bhakti|sankara|shalom|^madhatv|krishnavani|sivan|aastha|sanskar|divine|god|peace|satsang|temple).*")) return "Religious";
        if (k.matches(".*(sports|cricket|kabaddi).*")) return "Sports";
        if (k.matches(".*(goodtimes|tlc|food|travel|lifestyle).*")) return "Lifestyle";
        return "Entertainment";
    }

    /** File names whose plain split would not match the name already used in the static list. */
    private static final String[][] ALIAS = {
        {"UtsavPlus", "Star Plus"}, {"UtsavBharat", "Star Bharat"}, {"UtsavGold", "Star Gold"},
        {"ColorsCineplexUK", "Colors Cineplex"}, {"ColorsRishteyUK", "Colors Rishtey"},
        {"SriSankara", "Sankara TV"}, {"StudioOnePlus", "Studio One +"}, {"PMC", "PMC Telugu"}, {"ShalomTV", "Shalom"},
        {"ZeeMPChhattisgarh", "Zee Madhya Pradesh Chhattisgarh"}, {"ZeeUPUttarakhand", "Zee Uttar Pradesh Uttarakhand"},
        {"ZeePunjabHaryana", "Zee Punjab Haryana Himachal"}, {"NDTV24x7", "NDTV 24x7"}, {"TNews", "T News"},
        {"NTCTV", "NTC TV"}, {"TLCHD", "TLC HD"}, {"BigTV", "BIG TV"}, {"HistoryTV18HD", "History TV18 HD"},
    };

    static String pretty(String file) {
        for (String[] al : ALIAS) if (al[0].equalsIgnoreCase(file)) return al[1];
        String s = file.replace('_', ' ').replace('-', ' ');
        s = s.replaceAll("([a-z])([A-Z])", "$1 $2");
        s = s.replaceAll("([A-Z])([A-Z][a-z])", "$1 $2");
        s = s.replaceAll("([a-z])([0-9])", "$1 $2");
        s = s.replaceAll("([0-9])([A-Z])", "$1 $2");
        for (int i = 0; i < 3; i++) s = s.replaceAll("(?<=[A-Za-z])(HD|UK|APAC|USA)$", " $1");
        s = s.replaceAll("\\bTVHD\\b", "TV HD");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** Same channel, other spelling / feed: what the S.TV list compares names by. */
    static String key(String name) {
        if (name == null) return "";
        String s = name.toLowerCase(Locale.US).replaceAll("\\(.*?\\)|\\[.*?\\]", " ");
        s = s.replaceAll("\\b(hd|sd|fhd|uk|apac|usa|international|intl)\\b", " ");
        return s.replaceAll("[^a-z0-9]", "");
    }

    /** One tree path -> "lang|name|url|logo|category|" or null when the channel is not Hindi / English / Indian. */
    static String classify(String path) {
        if (path == null || !path.startsWith("streams/")) return null;
        String low = path.toLowerCase(Locale.US);
        if (!(low.endsWith(".m3u8") || low.endsWith(".m3u"))) return null;
        String[] seg = path.split("/");
        if (seg.length < 3) return null;
        String country = seg[1].toLowerCase(Locale.US);
        String file = seg[seg.length - 1];
        int dot = file.lastIndexOf('.');
        if (dot > 0) file = file.substring(0, dot);
        if (file.isEmpty()) return null;
        String fk = file.toLowerCase(Locale.US);
        String hay = (path.substring(8, path.length())).toLowerCase(Locale.US).replaceAll("[^a-z0-9/]", "");
        boolean india = "in".equals(country);
        String lang = null;
        for (String[] r : REGION) {
            if (Pattern.compile(r[1]).matcher(fk).find()) { lang = r[0]; break; }
        }
        if (lang == null && ENGLISH.matcher(fk).find()) lang = "English";
        if (lang == null && (HINDI.matcher(fk).find() || hay.contains("/hindi/") || hay.contains("/india/"))) lang = "Hindi";
        if (lang == null && india) lang = "Other Indian";
        if (lang == null) return null;
        String name = pretty(file);
        if (name.indexOf('|') >= 0) return null;
        return lang + "|" + name + "|" + RAW + path + "||" + category(fk) + "|";
    }

    // ---- cache ---------------------------------------------------------------------------------------------------------

    private static File cacheFile(Context c) { return new File(c.getFilesDir(), "adaptive_streams.txt"); }

    static List<String[]> cached(Context c) {
        List<String[]> m = mem;
        if (m != null) return m;
        List<String[]> out = new ArrayList<String[]>();
        if (c == null) return out;
        BufferedReader r = null;
        try {
            File f = cacheFile(c);
            if (!f.exists()) { mem = out; return out; }
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("[|]", 7);
                if (p.length >= 5 && p[2].startsWith("http")) out.add(p);
            }
        } catch (Throwable ignore) {
        } finally {
            try { if (r != null) r.close(); } catch (Throwable ignore) {}
        }
        mem = out;
        return out;
    }

    /** The cached repo channels that are not in {@code have} yet (by stream URL or by channel name). */
    static List<String[]> fresh(Context c, List<String[]> have) {
        List<String[]> out = new ArrayList<String[]>();
        try {
            HashSet<String> urls = new HashSet<String>(), names = new HashSet<String>();
            if (have != null) {
                for (String[] f : new ArrayList<String[]>(have)) {
                    if (f == null || f.length < 3) continue;
                    urls.add(f[2]);
                    names.add(key(f[1]));
                }
            }
            for (String[] f : cached(c)) {
                String k = key(f[1]);
                if (k.isEmpty() || urls.contains(f[2]) || names.contains(k)) continue;
                urls.add(f[2]);
                names.add(k);
                out.add(f.clone());
            }
        } catch (Throwable ignore) {}
        return out;
    }

    // ---- network -------------------------------------------------------------------------------------------------------

    private static String get(String u) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        try {
            h.setConnectTimeout(8000);
            h.setReadTimeout(15000);
            h.setInstanceFollowRedirects(true);
            h.setRequestProperty("User-Agent", "STVPlus-Android");
            h.setRequestProperty("Accept", "application/vnd.github+json");
            if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
            InputStream in = h.getInputStream();
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream(64 * 1024);
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) {
                    bo.write(b, 0, n);
                    if (bo.size() > MAX_BYTES) throw new java.io.IOException("too big");
                }
                return bo.toString("UTF-8");
            } finally {
                try { in.close(); } catch (Throwable ignore) {}
            }
        } finally {
            try { h.disconnect(); } catch (Throwable ignore) {}
        }
    }

    /** Fetches the repo tree in the background when the cache is older than 12 h; {@code done} runs on the main thread
     *  only when the channel set changed. Safe to call every time S.TV opens. */
    static void refresh(final Context ctx, final Done done) {
        if (ctx == null || running) return;
        final SharedPreferences sp;
        try {
            sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long next = sp.getLong("next", 0L);
            if (System.currentTimeMillis() < next && cacheFile(ctx).exists()) return;
        } catch (Throwable t) {
            return;
        }
        running = true;
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                boolean changed = false;
                try {
                    String json = get(TREE);
                    Matcher m = PATH.matcher(json);
                    List<String> lines = new ArrayList<String>();
                    HashSet<String> seen = new HashSet<String>();
                    while (m.find()) {
                        String line = classify(m.group(1));
                        if (line == null) continue;
                        String k = key(line.split("[|]", 7)[1]);
                        if (!seen.add(k)) continue;              // the same channel from two folders: keep the first
                        lines.add(line);
                    }
                    if (lines.isEmpty() && json.indexOf("\"tree\"") < 0) throw new java.io.IOException("no tree");
                    StringBuilder sb = new StringBuilder();
                    for (String l : lines) sb.append(l).append('\n');
                    String body = sb.toString();
                    String old = sp.getString("sig", "");
                    String sig = Integer.toHexString(body.hashCode()) + ":" + lines.size();
                    File f = cacheFile(ctx);
                    if (!sig.equals(old) || !f.exists()) {
                        File tmp = new File(f.getPath() + ".tmp");
                        Writer w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8");
                        try { w.write(body); } finally { w.close(); }
                        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
                        mem = null;
                        changed = true;
                    }
                    sp.edit().putString("sig", sig).putLong("next", System.currentTimeMillis() + EVERY).apply();
                } catch (Throwable t) {
                    try { sp.edit().putLong("next", System.currentTimeMillis() + RETRY).apply(); } catch (Throwable ignore) {}
                } finally {
                    running = false;
                }
                if (changed && done != null) {
                    try {
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() {
                                try { done.added(cached(ctx)); } catch (Throwable ignore) {}
                            }
                        });
                    } catch (Throwable ignore) {}
                }
            }
        }, "stv-adaptive");
        th.setDaemon(true);
        try { th.setPriority(Thread.MIN_PRIORITY); } catch (Throwable ignore) {}
        try { th.start(); } catch (Throwable t) { running = false; }
    }
}
