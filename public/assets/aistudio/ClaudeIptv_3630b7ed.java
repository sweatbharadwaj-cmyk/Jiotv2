package com.jio.jioplay.jiotvplustwo;







import android.content.Context;
import android.content.Intent;



import android.content.SharedPreferences;



import android.os.Handler;



import android.os.Looper;







import org.json.JSONArray;



import org.json.JSONObject;







import java.io.ByteArrayOutputStream;



import java.io.InputStream;



import java.net.HttpURLConnection;



import java.net.URL;



import java.net.URLEncoder;



import java.util.ArrayList;



import java.util.List;



import java.util.concurrent.ExecutorService;



import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;







/** Xtream-Codes style IPTV client: Live TV, Movies and Series from the user's own IPTV account. */



final class ClaudeIptv {



    private ClaudeIptv() {}







    interface Cb {



        void done(boolean ok, String msg);



    }







    static final int LIVE = 0, MOVIES = 1, SERIES = 2, RADIO = 3, FAV = 4;



    static final String[] TABS = {"Live", "Movies", "Series", "Radio", "Favourites"};



    private static final java.util.regex.Pattern RADIO_RX = java.util.regex.Pattern.compile("(?i).*(radio|\\bfm\\b|audio|akashvani|all india|\\bair\\b|mirchi|big fm|red fm|radio city|\\brj\\b|podcast|vividh).*");







    static String server = "", user = "", pass = "";



    static int tab = LIVE;



    /** categories of the current tab: {id, name} */



    static List<String[]> cats = new ArrayList<String[]>();



    static String catId = "";



    /** Last explicit category per tab.  It prevents a tab refresh from silently returning to All. */



    private static final java.util.Map<Integer, String> LAST_CATEGORY = new java.util.concurrent.ConcurrentHashMap<Integer, String>();



    /** items of the current view, same shape as the other modes: {category, name, url, logo, type, header, extra} */



    static List<String[]> items = new ArrayList<String[]>();



    static String view = "";          // title of the current list (category / series / search)



    static String filterCountry = ""; // active hierarchical country filter (e.g. "India", "United States", "United Kingdom")



    static String filterLang = "";    // active hierarchical language filter (e.g. "Hindi", "Punjabi")



    static String filterGenre = "";   // active program/genre filter (e.g. "News", "Movies", "Sports")



    static boolean inSeries;          // episode list of a series is showing



    static String info = "";







    /** saved accounts: {name, server, user, pass}; "active" is the one in use */



    static final List<String[]> ACCTS = new ArrayList<String[]>();



    static int active = -1;







    private static ThreadFactory daemonFactory(final String prefix, final int prio) {
        return new ThreadFactory() {
            private final java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger(1);
            @Override public Thread newThread(Runnable r) {
                Thread t = new Thread(r, prefix + "-" + seq.getAndIncrement());
                t.setDaemon(true);
                t.setPriority(prio);
                return t;
            }
        };
    }

    // Separate catalog/EPG/background pools so XMLTV EPG or stale cache refreshes never block channel/category loading
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, daemonFactory("iptv-cat", Thread.NORM_PRIORITY));
    private static final ExecutorService EPG_POOL = Executors.newFixedThreadPool(2, daemonFactory("iptv-epg", Thread.NORM_PRIORITY - 1));
    private static final ExecutorService BG_POOL = Executors.newFixedThreadPool(2, daemonFactory("iptv-bg", Thread.MIN_PRIORITY + 1));



    private static final Handler H = new Handler(Looper.getMainLooper());



    static final List<String> FAVS = new ArrayList<String>();



    private static final List<String[]> allLive = new ArrayList<String[]>();

    static final List<String> RECENTS = new ArrayList<String>();
    static final java.util.Set<String> HIDDEN_CATS = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    static final java.util.Set<String> LOCKED_CATS = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    static final java.util.Set<String> KNOWN_CATS = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    static boolean sessionAdultUnlocked = false;
    static String streamFormat = "ts";
    static String customEpgUrl = "";
    static int epgOffsetHours = 0;

    private static final java.util.regex.Pattern ADULT_EX_RX = java.util.regex.Pattern.compile("(?i)(?:^|[^a-z])(18\\+|xxx|adult|porn|erotic|nsfw|sex|playboy|penthouse|brazzers|redlight|vivid|bangbros|xhamster|pornhub|dorcel|hustler)(?:$|[^a-z])");

    private static String normCat(String cat) {
        return cat == null ? "" : cat.trim().toLowerCase(java.util.Locale.US);
    }

    static boolean isAdultContent(String name, String cat) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);
        if (ClaudeMode.isAdultCh(n, c)) return true;
        return ADULT_EX_RX.matcher(n).find() || ADULT_EX_RX.matcher(c).find();
    }

    static boolean isAdultAllowed() {
        return !ClaudePc.on || sessionAdultUnlocked;
    }

    static boolean isCategoryHidden(String cat) {
        String k = normCat(cat);
        return k.length() > 0 && HIDDEN_CATS.contains(k);
    }

    static boolean isCategoryLocked(String cat) {
        String k = normCat(cat);
        if (k.length() > 0 && LOCKED_CATS.contains(k)) return true;
        return !isAdultAllowed() && isAdultContent("", cat);
    }

    static boolean isItemBlocked(String name, String cat) {
        if (ClaudePc.blocked(name)) return true;
        if (!isAdultAllowed() && isAdultContent(name, cat)) return true;
        if (isCategoryHidden(cat)) return true;
        if (!sessionAdultUnlocked && isCategoryLocked(cat)) return true;
        return false;
    }

    static void unlockSessionWithPin() {
        sessionAdultUnlocked = true;
        clearPlaylistMemCaches();
    }

    static void lockSession() {
        sessionAdultUnlocked = false;
        clearPlaylistMemCaches();
    }

    private static void clearPlaylistMemCaches() {
        TAB_CATS_CACHE.clear();
        TAB_ITEMS_CACHE.clear();
        clearFilterCountsCache();
    }

    static void toggleCategoryHidden(Context c, String cat) {
        String k = normCat(cat);
        if (k.length() == 0) return;
        if (!HIDDEN_CATS.add(k)) HIDDEN_CATS.remove(k);
        clearPlaylistMemCaches();
        if (c != null) save(c);
    }

    static void toggleCategoryLocked(Context c, String cat) {
        String k = normCat(cat);
        if (k.length() == 0) return;
        if (!LOCKED_CATS.add(k)) LOCKED_CATS.remove(k);
        clearPlaylistMemCaches();
        if (c != null) save(c);
    }

    static void unhideAllCategories(Context c) {
        HIDDEN_CATS.clear();
        clearPlaylistMemCaches();
        if (c != null) save(c);
    }

    static List<String> allKnownCategories() {
        java.util.TreeSet<String> sorted = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (String s : KNOWN_CATS) if (s != null && s.trim().length() > 0) sorted.add(s.trim());
        if (cats != null) {
            for (String[] c : cats) {
                if (c != null && c.length > 1 && c[1] != null && c[1].trim().length() > 0 && c[0] != null && c[0].length() > 0) {
                    sorted.add(c[1].trim());
                }
            }
        }
        return new ArrayList<String>(sorted);
    }

    private static String findCatalogCatByUrl(String url, String fallbackName) {
        if (url != null && url.length() > 0) {
            for (List<String[]> list : TAB_ITEMS_CACHE.values()) {
                if (list == null) continue;
                for (String[] it : list) {
                    if (it != null && it.length > 2 && url.equals(it[2])) {
                        if (it[0] != null && !"Recent".equals(it[0]) && !"Favourites".equals(it[0])) return it[0];
                    }
                }
            }
            if (allLive != null) {
                for (String[] it : allLive) {
                    if (it != null && it.length > 2 && url.equals(it[2])) {
                        if (it[0] != null && !"Recent".equals(it[0]) && !"Favourites".equals(it[0])) return it[0];
                    }
                }
            }
            if (items != null) {
                for (String[] it : items) {
                    if (it != null && it.length > 2 && url.equals(it[2])) {
                        if (it[0] != null && !"Recent".equals(it[0]) && !"Favourites".equals(it[0])) return it[0];
                    }
                }
            }
        }
        return "";
    }

    static void addRecent(Context c, String name, String url, String logo, String id) {
        addRecent(c, name, url, logo, id, "");
    }

    static void addRecent(Context c, String name, String url, String logo, String id, String cat) {
        if (url == null || url.length() == 0) return;
        String cleanUrl = url.replace('\t', ' ').replace('\n', ' ');
        String cleanName = (name == null || name.length() == 0) ? "Channel" : name.replace('\t', ' ').replace('\n', ' ');
        String cleanLogo = logo == null ? "" : logo.replace('\t', ' ').replace('\n', ' ');
        String cleanId = id == null ? "" : id.replace('\t', ' ').replace('\n', ' ');
        String cleanCat = (cat == null || "Recent".equals(cat) || "Favourites".equals(cat)) ? "" : cat.replace('\t', ' ').replace('\n', ' ');
        synchronized (RECENTS) {
            for (int i = RECENTS.size() - 1; i >= 0; i--) {
                String[] p = RECENTS.get(i).split("\t", -1);
                if (p.length >= 2 && cleanUrl.equals(p[1])) {
                    if (cleanCat.isEmpty() && p.length > 4 && p[4] != null && p[4].length() > 0) cleanCat = p[4];
                    RECENTS.remove(i);
                }
            }
            RECENTS.add(0, cleanName + "\t" + cleanUrl + "\t" + cleanLogo + "\t" + cleanId + "\t" + cleanCat);
            while (RECENTS.size() > 60) RECENTS.remove(RECENTS.size() - 1);
        }
        if (c != null) {
            try {
                c.getSharedPreferences("stv_iptv", Context.MODE_PRIVATE).edit().putString("recents", join(RECENTS)).apply();
            } catch (Throwable ignore) {}
        }
    }

    static void notePlayedUrl(Context c, String url) {
        if (url == null || (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("rtmp://"))) return;
        String name = null, logo = "", id = "", cat = "";
        for (List<String[]> list : TAB_ITEMS_CACHE.values()) {
            if (list == null) continue;
            for (String[] it : list) {
                if (it != null && it.length > 2 && url.equals(it[2])) {
                    name = it[1];
                    logo = it.length > 3 ? it[3] : "";
                    id = it.length > 6 ? it[6] : "";
                    if (it[0] != null && !"Recent".equals(it[0]) && !"Favourites".equals(it[0])) cat = it[0];
                    break;
                }
            }
            if (name != null) break;
        }
        if (name == null && allLive != null) {
            for (String[] it : allLive) {
                if (it != null && it.length > 2 && url.equals(it[2])) {
                    name = it[1];
                    logo = it.length > 3 ? it[3] : "";
                    id = it.length > 6 ? it[6] : "";
                    if (it[0] != null && !"Recent".equals(it[0]) && !"Favourites".equals(it[0])) cat = it[0];
                    break;
                }
            }
        }
        if (name == null && items != null) {
            for (String[] it : items) {
                if (it != null && it.length > 2 && url.equals(it[2])) {
                    name = it[1];
                    logo = it.length > 3 ? it[3] : "";
                    id = it.length > 6 ? it[6] : "";
                    if (it[0] != null && !"Recent".equals(it[0]) && !"Favourites".equals(it[0])) cat = it[0];
                    break;
                }
            }
        }
        if (name != null && name.length() > 0) addRecent(c, name, url, logo, id, cat);
    }

    static List<String[]> getRecents() {
        List<String[]> res = new ArrayList<String[]>();
        synchronized (RECENTS) {
            for (String r : RECENTS) {
                String[] p = r.split("\t", -1);
                String origCat = (p.length > 4 && p[4] != null && p[4].length() > 0) ? p[4] : (p.length >= 2 ? findCatalogCatByUrl(p[1], p[0]) : "");
                if (p.length >= 2 && !isItemBlocked(p[0], origCat)) {
                    res.add(new String[] {"Recent", p[0], p[1], p.length > 2 ? p[2] : "", "Live", "", p.length > 3 ? p[3] : ""});
                }
            }
        }
        return res;
    }

    static void clearRecents(Context c) {
        synchronized (RECENTS) { RECENTS.clear(); }
        if (c != null) save(c);
    }

    static void addM3uPlaylist(Context c, String label, String m3uUrl) {
        if (m3uUrl == null || m3uUrl.trim().length() == 0) return;
        String cleanUrl = m3uUrl.trim();
        String nm = (label != null && label.trim().length() > 0) ? label.trim() : hostOf(cleanUrl);
        if (nm.length() == 0) nm = "M3U Playlist";
        for (int i = 0; i < ACCTS.size(); i++) {
            if (cleanUrl.equals(ACCTS.get(i)[1])) {
                switchTo(c, i);
                return;
            }
        }
        ACCTS.add(new String[] {nm + " (M3U)", cleanUrl, "", ""});
        switchTo(c, ACCTS.size() - 1);
    }

    static void setStreamFormat(Context c, String fmt) {
        String nf = "m3u8".equalsIgnoreCase(fmt) ? "m3u8" : "ts";
        if (!nf.equals(streamFormat)) {
            streamFormat = nf;
            clearPlaylistMemCaches();
            if (c != null) save(c);
        }
    }

    static void setEpgConfig(Context c, String url, int offsetHours) {
        customEpgUrl = url == null ? "" : url.trim();
        epgOffsetHours = Math.max(-12, Math.min(12, offsetHours));
        xmlState = 0;
        if (c != null) save(c);
    }

    static void refreshEpgNow() {
        xmlState = 0;
        prefetchEpg();
    }

    static void refreshPlaylists(Context c, Cb cb) {
        if (c != null) wipeAccountCaches(c);
        clearPlaylistMemCaches();
        xmlState = 0;
        prefetchEpg();
        loadCats(tab, cb);
        loadItems(tab, catId, cb);
    }







    static boolean isM3uMode() {



        return (server != null && (server.endsWith(".m3u") || server.endsWith(".m3u8") || server.contains(".m3u8") || server.contains(".m3u"))) || (server != null && server.length() > 0 && (user == null || user.length() == 0));



    }







    static boolean loggedIn() {



        return (server != null && server.length() > 0 && user != null && user.length() > 0) || isM3uMode();



    }







    static void load(Context c) {



        try {



            SharedPreferences sp = c.getSharedPreferences("stv_iptv", Context.MODE_PRIVATE);



            ACCTS.clear();



            String raw = sp.getString("accts", "");



            if (raw.length() > 0) {



                JSONArray a = new JSONArray(raw);



                for (int i = 0; i < a.length(); i++) {



                    JSONObject o = a.getJSONObject(i);



                    ACCTS.add(new String[] {o.optString("n"), o.optString("s"), o.optString("u"), o.optString("p")});



                }



            }



            String s0 = sp.getString("server", "");



            if (ACCTS.isEmpty() && s0.length() > 0) ACCTS.add(new String[] {hostOf(s0), s0, sp.getString("user", ""), sp.getString("pass", "")});   // older single-server save



            // No built-in login any more: the app starts with whatever the user saved (IPTV menu > IPTV Login), and a logout stays logged out.
            active = sp.getInt("active", 0);
            if (active < 0 || active >= ACCTS.size()) active = ACCTS.isEmpty() ? -1 : 0;



            apply();

            // A9: a save(c) was here, run while FAVS / RECENTS were still empty: it wrote empty favourites over the saved ones before they were read below (every restart lost the Fav channels)



            tab = LIVE; // Always default to LIVE channels



            FAVS.clear();
            if (sp.getInt("iptv_order_v", 0) < 4) {
                try { java.io.File t0 = new java.io.File(c.getFilesDir(), "iptv_tab_0.tsv"); if (t0.exists()) t0.delete(); } catch (Throwable ignore) {}
                sp.edit().putInt("iptv_order_v", 4).apply();
            }
            try { java.io.File t0 = new java.io.File(c.getFilesDir(), "iptv_tab_0.tsv"); if (t0.exists() && t0.length() < 2000000L) t0.delete(); } catch (Throwable ignore) {}



            String f = sp.getString("favs", "");



            for (String x : f.split("\n")) if (x.length() > 0) FAVS.add(x);

            synchronized (RECENTS) {
                RECENTS.clear();
                for (String x : sp.getString("recents", "").split("\n")) if (x.length() > 0) RECENTS.add(x);
            }
            HIDDEN_CATS.clear();
            for (String x : sp.getString("hidden_cats", "").split("\n")) if (x.trim().length() > 0) HIDDEN_CATS.add(x.trim().toLowerCase(java.util.Locale.US));
            LOCKED_CATS.clear();
            for (String x : sp.getString("locked_cats", "").split("\n")) if (x.trim().length() > 0) LOCKED_CATS.add(x.trim().toLowerCase(java.util.Locale.US));
            streamFormat = "m3u8".equals(sp.getString("stream_fmt", "ts")) ? "m3u8" : "ts";
            customEpgUrl = sp.getString("custom_epg_url", "");
            epgOffsetHours = sp.getInt("epg_offset", 0);

            boolean hasStv = false;
            for (String fav : FAVS) {
                if (fav.contains("Aaj Tak") || fav.contains("India TV") || fav.contains("ABP News") || fav.contains("S.TV")) {
                    hasStv = true;
                    break;
                }
            }
            if (!hasStv) {
                FAVS.add("Aaj Tak\thttps://feeds.intoday.in/aajtak/api/aajtakhd/master.m3u8\thttps://xstreamcp-assets-msp.streamready.in/assets/LIVETV/LIVECHANNEL/LIVETV_LIVETVCHANNEL_AAJ_TAK/images/LOGO_HD/image.png\tstv_1");
                FAVS.add("India TV\thttps://pl-indiatvnews.akamaized.net/out/v1/db79179b608641ceaa5a4d0dd0dca8da/index.m3u8\thttps://xstreamcp-assets-msp.streamready.in/assets/LIVETV/LIVECHANNEL/LIVETV_LIVETVCHANNEL_INDIA_TV/images/LOGO_HD/image.png\tstv_2");
                FAVS.add("ABP News\thttps://d1rc86nwwc9fag.cloudfront.net/vglive-sk-472500/abpnews/master.m3u8\thttps://dtil.tmsimg.com/assets/s158138_ld_h15_aa.png?lock=720x540\tstv_3");
                FAVS.add("NDTV India\thttps://d1rc86nwwc9fag.cloudfront.net/v1/vglive-sk-830439/0194a704d3821ebd47043cd206ba50/0194a714d63f1ea506ec5e557ad08/ndtvindia_720p.m3u8\thttps://yt3.googleusercontent.com/95hhgeU4bzgeSppmif-8A8jveJThMdHMwpx04an-TGYounr7CaViWIOqL4zbT4F0a_Si2bqH=s900-c-k-c0x00ffffff-no-rj\tstv_4");
                save(c);
            }



            POOL.execute(new Runnable() {



                @Override public void run() {

                    // (the Live list is normally already loaded by ClaudeHome.preloadIptv a few seconds after start-up)



                    for (int t = LIVE; t <= LIVE; t++) {      // only Live at startup; other tabs load on demand (RAM)



                        if (!TAB_ITEMS_CACHE.containsKey(t + "_")) {



                            List<String[]> disk = loadTabDisk(c, t);



                            if (disk != null && !disk.isEmpty()) {



                                TAB_ITEMS_CACHE.put(t + "_", disk);



                            }



                        }



                    }

                    // rank the Live list now, in the background, so the IPTV grid opens without waiting
                    try {
                        List<String[]> liveAll = TAB_ITEMS_CACHE.get(LIVE + "_");
                        if (liveAll != null && !liveAll.isEmpty()) ClaudeMode.presort(liveAll);
                    } catch (Throwable ignorePresort) {}



                    try {



                        getCountryCounts(c);



                        getGenreCounts(c, "", "");



                    } catch (Throwable ignoreCounts) {}



                }



            });



            // the built-in radio list is parsed in the background (it froze the UI ~2s every time IPTV opened)
            if (TAB_ITEMS_CACHE.get(RADIO + "_") == null || TAB_ITEMS_CACHE.get(RADIO + "_").isEmpty()) POOL.execute(new Runnable() { @Override public void run() {



                List<String[]> radioItems = new ArrayList<String[]>();



                for (String line : ClaudeData.RADIO) {



                    String[] rf = line.split("[|]", 7);



                    if (rf.length >= 3) {

                        String radioUrl = ClaudeMode.normalizeRadioUrl(rf[2]);
                        if (radioUrl == null) continue;

                        radioItems.add(new String[] {"Radio", rf[1], radioUrl, rf.length > 3 ? rf[3] : "", "Radio", "", ""});



                    }



                }



                TAB_ITEMS_CACHE.put(RADIO + "_", radioItems);



                List<String[]> radioCats = new ArrayList<String[]>();



                radioCats.add(new String[] {"", "All Radio"});



                TAB_CATS_CACHE.put(RADIO, radioCats);



            } });



        } catch (Throwable ignore) {



        }



    }







    private static void apply() {



        if (active >= 0 && active < ACCTS.size()) {



            String[] a = ACCTS.get(active);



            server = a[1];



            user = a[2];



            pass = a[3];



        } else {



            server = user = pass = "";



        }



    }







    static String hostOf(String s) {



        return s.replaceFirst("^https?://", "").replaceAll("[:/].*$", "");



    }







    static void save(Context c) {



        try {



            JSONArray a = new JSONArray();



            for (String[] x : ACCTS) a.put(new JSONObject().put("n", x[0]).put("s", x[1]).put("u", x[2]).put("p", x[3]));



            c.getSharedPreferences("stv_iptv", Context.MODE_PRIVATE).edit().putString("accts", a.toString()).putInt("active", active)
                    .remove("server").remove("user").remove("pass").putInt("tab", tab).putString("favs", join(FAVS))
                    .putString("recents", join(RECENTS))
                    .putString("hidden_cats", join(new ArrayList<String>(HIDDEN_CATS)))
                    .putString("locked_cats", join(new ArrayList<String>(LOCKED_CATS)))
                    .putString("stream_fmt", streamFormat)
                    .putString("custom_epg_url", customEpgUrl)
                    .putInt("epg_offset", epgOffsetHours)
                    .apply();



        } catch (Throwable ignore) {



        }



    }







    /** Switch to another saved server. */



    static void switchTo(Context c, int i) {



        if (i < 0 || i >= ACCTS.size()) return;



        final String prevS = server, prevU = user;
        active = i;



        apply();
        if (!String.valueOf(prevS).equals(server) || !String.valueOf(prevU).equals(user)) { wipeAccountCaches(c); clearFilterCountsCache(); }      // another account: the old lists (and their login in the urls) must not show



        cats = new ArrayList<String[]>();      // new lists: clear() emptied the shared cache lists in place



        items = new ArrayList<String[]>();



        save(c);



    }







    /** Remove a saved server; the next one (if any) becomes active. */



    static void remove(Context c, int i) {



        if (i < 0 || i >= ACCTS.size()) return;



        final String prevS = server, prevU = user;
        ACCTS.remove(i);



        if (active >= ACCTS.size()) active = ACCTS.size() - 1;



        apply();
        if (!String.valueOf(prevS).equals(server) || !String.valueOf(prevU).equals(user)) { wipeAccountCaches(c); clearFilterCountsCache(); }



        cats = new ArrayList<String[]>();



        items = new ArrayList<String[]>();



        save(c);



    }







    public static final java.util.Map<Integer, List<String[]>> TAB_CATS_CACHE = new java.util.concurrent.ConcurrentHashMap<Integer, List<String[]>>();



    public static final java.util.Map<String, List<String[]>> TAB_ITEMS_CACHE = new java.util.concurrent.ConcurrentHashMap<String, List<String[]>>();







    public static void clearTabCache() {



        TAB_CATS_CACHE.clear();



        TAB_ITEMS_CACHE.clear();



    }







    // drop every list saved for the previous account (memory, tab files and the api cache)
    static void wipeAccountCaches(Context c) {
        try { clearTabCache(); } catch (Throwable ignore) {}
        if (c == null) return;
        try {
            java.io.File[] fs = c.getFilesDir().listFiles();
            if (fs != null) for (java.io.File x : fs) {
                String n = x.getName();
                if (n.startsWith("iptv_tab_") && (n.endsWith(".tsv") || n.endsWith(".tmp"))) x.delete();
            }
        } catch (Throwable ignore) {}
        try {
            java.io.File d = new java.io.File(c.getFilesDir(), "apicache");
            java.io.File[] fs = d.listFiles();
            if (fs != null) for (java.io.File x : fs) x.delete();
            d.delete();
        } catch (Throwable ignore) {}
    }
    // write to a .tmp file, close it, then rename it over the target
    private static boolean atomicWrite(java.io.File f, byte[] data) {
        java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
        java.io.FileOutputStream o = null;
        try {
            o = new java.io.FileOutputStream(tmp);
            o.write(data);
            o.close(); o = null;
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) { tmp.delete(); return false; } }
            return true;
        } catch (Throwable t) {
            try { if (o != null) o.close(); } catch (Throwable ignore) {}
            tmp.delete();
            return false;
        }
    }
    // only cache bodies that look like real JSON lists/objects (not an auth failure or an empty list)
    private static boolean isGoodApiBody(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.length() <= 20) return false;
        char ch = t.charAt(0);
        if (ch != '[' && ch != '{') return false;
        if (t.equals("[]")) return false;
        String z = t.replace(" ", "");
        if (z.startsWith("{\"user_info\":{\"auth\":0")) return false;
        return true;
    }
    private static final String ORDER_VER = "v9-all-2026-12-03a";

    private static boolean orderVerOk(Context c) {
        try {
            java.io.File vf = new java.io.File(c.getFilesDir(), "iptv_tab_0.ver");
            if (!vf.exists()) return false;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(vf));
            String s = r.readLine(); r.close();
            return ORDER_VER.equals(s == null ? "" : s.trim());
        } catch (Throwable t) { return false; }
    }

    private static void writeOrderVer(Context c) {
        try { java.io.FileWriter w = new java.io.FileWriter(new java.io.File(c.getFilesDir(), "iptv_tab_0.ver")); w.write(ORDER_VER); w.close(); } catch (Throwable ignore) {}
    }
    private static String acctCacheSuffix() {
        String k = (server == null ? "" : server) + "|" + (user == null ? "" : user);
        return k.equals("|") ? "" : "_" + Integer.toHexString(k.hashCode());
    }

    private static java.io.File tabCacheFile(Context c, int t) {
        return new java.io.File(c.getFilesDir(), "iptv_tab_" + t + acctCacheSuffix() + ".tsv");
    }

    static void saveTabDisk(Context c, int t, List<String[]> list) {
        if (c == null || list == null || list.isEmpty()) return;
        try {
            java.io.File f = tabCacheFile(c, t);
            java.io.File tmpF = new java.io.File(c.getFilesDir(), f.getName() + ".tmp");
            java.io.BufferedWriter w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(tmpF), "UTF-8"), 65536);
            try {

            for (String[] it : list) {



                if (it == null || it.length < 3) continue;



                for (int k = 0; k < it.length; k++) {

                    if (k > 0) w.write('\t');

                    String cell = it[k] != null ? it[k].replace('\t', ' ').replace('\r', ' ') : "";
                    w.write(k == 5 ? cell.replace("\n", "\\n") : cell.replace('\n', ' '));

                }



                w.write('\n');



            }
            } finally { w.close(); }
            if (!tmpF.renameTo(f)) { f.delete(); if (!tmpF.renameTo(f)) { tmpF.delete(); return; } }
            if (t == LIVE) writeOrderVer(c);      // written after the content



        } catch (Throwable ignore) {}



    }







    static List<String[]> loadAssetCats(Context c) {



        if (c == null) return null;



        try {



            java.io.InputStream in = c.getAssets().open("iptv_categories.tsv");



            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"), 16384);



            List<String[]> out = new ArrayList<String[]>();



            out.add(new String[] {"", "All"});



            String line;



            while ((line = r.readLine()) != null) {



                String[] p = line.split("\t", -1);



                if (p.length >= 2) out.add(new String[] {p[0].trim(), p[1].trim()});



            }



            r.close();



            return out.isEmpty() ? null : out;



        } catch (Throwable ignore) {



            return null;



        }



    }







    // ---- channels the server does not send: kept at the very end of every list

    private static final java.util.Set<String> DEAD = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    /** the streams confirmed dead (assets/dead_streams.txt): these are REMOVED from the lists; the ones learned at run time only go to the end (a server outage must not hide good channels) */
    private static final java.util.Set<String> CONFIRMED_DEAD = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    private static volatile boolean deadLoaded;



    static String idOf(String url) {
        if (url == null) return "";
        int q = url.indexOf('?');
        String clean = q >= 0 ? url.substring(0, q) : url;
        int sl = clean.lastIndexOf('/');
        String t = sl >= 0 ? clean.substring(sl + 1) : clean;
        int d = t.lastIndexOf('.');
        String stem = d > 0 ? t.substring(0, d) : t;
        boolean digits = stem.length() > 0;      // no regex here: this runs twice for every one of the 66,000 movies
        for (int i = 0; i < stem.length(); i++) { char ch = stem.charAt(i); if (ch < '0' || ch > '9') { digits = false; break; } }
        if (digits) return stem;
        return clean;
    }



    static synchronized void loadDead(Context c) {

        if (deadLoaded || c == null) return;

        deadLoaded = true;

        // Preload confirmed dead streams so non-working channels go to the very bottom

        try {

            java.io.InputStream is = c.getAssets().open("dead_streams.txt");

            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));

            String line;

            while ((line = br.readLine()) != null) {

                line = line.trim();

                if (line.length() > 0) { DEAD.add(line); CONFIRMED_DEAD.add(line); }

            }

            br.close();

        } catch (Throwable ignoreAssetDead) {}

        // Learned entries are "id|epochMs" and expire: one outage (server busy, connection limit) must not bury a good channel forever.

        // Old entries without a timestamp are dropped too, they may be false positives from earlier builds.

        try {

            SharedPreferences sp = c.getSharedPreferences("stv_iptv", Context.MODE_PRIVATE);

            long now = System.currentTimeMillis();

            StringBuilder keep = new StringBuilder();

            boolean changed = false;

            for (String x : sp.getString("dead_ids", "").split("\n")) {

                if (x.length() == 0) continue;

                int bar = x.indexOf('|');

                long ts = 0;

                if (bar > 0) try { ts = Long.parseLong(x.substring(bar + 1)); } catch (Throwable ignoreTs) {}

                if (bar > 0 && ts > 0 && now - ts < DEAD_TTL_MS) {

                    DEAD.add(x.substring(0, bar));

                    keep.append(x).append('\n');

                } else {

                    changed = true;

                }

            }

            if (changed) sp.edit().putString("dead_ids", keep.toString()).apply();

        } catch (Throwable ignore) {

        }

    }



    private static final long DEAD_TTL_MS = 12L * 60 * 60 * 1000;



    static boolean isDead(String[] it) {

        return it != null && it.length > 2 && DEAD.contains(idOf(it[2]));

    }



    /** Same order, but channels known to be dead go behind all the others. */

    static List<String[]> deadLast(List<String[]> in) {
        if (in == null) return null;

        List<String[]> live = new ArrayList<String[]>(in.size());

        List<String[]> dead = new ArrayList<String[]>();

        for (String[] it : in) {
            if (it != null && it.length > 2 && CONFIRMED_DEAD.contains(idOf(it[2]))) continue;      // confirmed dead: not shown at all
            if (it != null && it.length > 2 && isItemBlocked(it[1], it[0])) continue;
            (isDead(it) ? dead : live).add(it);
        }

        live.addAll(dead);

        return live.size() == in.size() ? in : live;

    }



    /** A channel that failed with no backup: remember it and push it to the end right away. */

    static void markDead(Context c, String url) {

        String id = idOf(url);

        if (id.length() == 0 || c == null || !DEAD.add(id)) return;

        try {

            SharedPreferences sp = c.getSharedPreferences("stv_iptv", Context.MODE_PRIVATE);

            sp.edit().putString("dead_ids", sp.getString("dead_ids", "") + id + "|" + System.currentTimeMillis() + "\n").apply();

        } catch (Throwable ignore) {

        }

        for (String k : new java.util.ArrayList<String>(TAB_ITEMS_CACHE.keySet())) {

            List<String[]> l = TAB_ITEMS_CACHE.get(k);

            if (l != null && !l.isEmpty()) TAB_ITEMS_CACHE.put(k, deadLast(l));

        }

    }



    private static final Object[] DISK_LOCKS = new Object[] { new Object(), new Object(), new Object(), new Object(), new Object() };

    /** One shared parse of the saved tab list per tab (off the UI thread). */
    static List<String[]> loadTabDisk(Context c, int t) {
        List<String[]> fast = TAB_ITEMS_CACHE.get(t + "_");
        if (fast != null && !fast.isEmpty()) return fast;
        Object lock = (t >= 0 && t < DISK_LOCKS.length) ? DISK_LOCKS[t] : DISK_LOCKS[0];
        synchronized (lock) {
            List<String[]> have = TAB_ITEMS_CACHE.get(t + "_");
            if (have != null && !have.isEmpty()) return have;
            List<String[]> out = loadTabDiskRaw(c, t);
            if (out != null && !out.isEmpty()) TAB_ITEMS_CACHE.put(t + "_", out);
            return out;
        }
    }

    private static List<String[]> loadTabDiskRaw(Context c, int t) {
        if (c == null) return null;
        try {
            java.io.File f = tabCacheFile(c, t);
            java.io.InputStream in = null;
            if (f.exists() && f.length() > 10) {
                in = new java.io.FileInputStream(f);
            } else if (ACCTS.isEmpty()) {
                try {
                    in = c.getAssets().open("iptv_tab_" + t + ".tsv");
                } catch (Throwable ignore) {}
            }
            if (in == null) return null;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"), 65536);
            List<String[]> out = new ArrayList<String[]>();
            try {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] p = line.split("\t", -1);
                    if (p.length >= 3) {
                        if (p.length > 5 && p[5].indexOf("\\n") >= 0) p[5] = p[5].replace("\\n", "\n");
                        out.add(p);
                        if (p.length >= 8 && p[6].length() > 0 && p[7].length() > 0) EPGID.put(p[6], p[7]);
                    }
                }
            } finally {
                try { r.close(); } catch (Throwable ignore) {}
            }



            r.close();



            loadDead(c);

            if (t == LIVE) {

                out = ClaudeMode.deduplicateChannels(out);
                if (orderVerOk(c)) {      // saved in the current order: read as it is (no filtering, no ordering: that took ~40 s on the TV)
                    List<String[]> res = deadLast(out);
                    ClaudeMode.sortedMarker = res;
                    perf("loadTabDisk ready, no re-order " + res.size());
                    return res;
                }

                try {          // the saved list: same owner rule (only Hindi / English / Pakistani / Indian), then the new order
                    List<String[]> kept = new ArrayList<String[]>(out.size());
                    for (String[] it : out) if (it != null && it.length > 1 && keepForOwner(it[1], it[0])) kept.add(it);
                    if (!kept.isEmpty()) out = kept;
                } catch (Throwable ignoreKeep) {}
                try { ClaudeMode.sortChannels(out); } catch (Throwable ignoreSort) {}      // an older saved list: ordered once now, then saved in the new order
                try { saveTabDisk(c, LIVE, out); } catch (Throwable ignoreSave) {}

            }

            if (t == LIVE && !out.isEmpty()) { List<String[]> res0 = deadLast(out); ClaudeMode.sortedMarker = res0; return res0; }
            return out.isEmpty() ? null : out;



        } catch (Throwable ignore) {



            return null;



        }



    }







    static void warmAllTabsAsync(final Context c) {



        if (!loggedIn()) return;



        POOL.execute(new Runnable() {



            @Override public void run() {



                try {



                    // Pre-load only Live (Movies / Series / Radio lists load when their tab is opened: saves a lot of RAM)



                    for (int t = LIVE; t <= LIVE; t++) {



                        if (!TAB_ITEMS_CACHE.containsKey(t + "_")) {



                            List<String[]> disk = loadTabDisk(c, t);



                            if (disk != null && !disk.isEmpty()) {



                                TAB_ITEMS_CACHE.put(t + "_", disk);



                            }



                        }



                    }

                    // rank the Live list now, in the background, so the IPTV grid opens without waiting
                    try {
                        List<String[]> liveAll = TAB_ITEMS_CACHE.get(LIVE + "_");
                        if (liveAll != null && !liveAll.isEmpty()) ClaudeMode.presort(liveAll);
                    } catch (Throwable ignorePresort) {}



                } catch (Throwable ignore) {}



            }



        });



    }







    static void logout(final Context c) {
        // Real in-app logout: wipe accounts, caches, and active streams cleanly without AlarmManager/killProcess auto-restarts.
        try { ClaudeImPlayer.stop(); } catch (Throwable ignore) {}
        try { ClaudeMode.stopAudio(); } catch (Throwable ignore) {}
        try { ClaudeAudioService.stop(c); } catch (Throwable ignore) {}
        wipeAccountCaches(c);
        try { ACCTS.clear(); } catch (Throwable ignored) {}
        active = -1;
        try { cats.clear(); items.clear(); allLive.clear(); } catch (Throwable ignored) {}
        try { apply(); } catch (Throwable ignored) {}
        try { save(c); } catch (Throwable ignored) {}
        if (c instanceof android.app.Activity) {
            final android.app.Activity act = (android.app.Activity) c;
            if (!act.isFinishing() && !act.isDestroyed()) {
                act.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        try { ClaudeMode.cur = -1; ClaudeHome.show(act); } catch (Throwable ignore) {}
                    }
                });
            }
        }
    }







    private static String join(List<String> l) {



        StringBuilder sb = new StringBuilder();



        for (String s : l) sb.append(s).append('\n');



        return sb.toString();



    }







    // ------------------------------------------------------------------------------- http



    private static javax.net.ssl.SSLSocketFactory lenient;







    private static void trustPanel(HttpURLConnection c) {
        trustPanel(c, null);
    }

    private static void trustPanel(HttpURLConnection c, final String sniHost) {

        if (!(c instanceof javax.net.ssl.HttpsURLConnection)) return;

        try {

            if (lenient == null) {

                javax.net.ssl.TrustManager[] all = {new javax.net.ssl.X509TrustManager() {

                    public void checkClientTrusted(java.security.cert.X509Certificate[] x, String a) {}

                    public void checkServerTrusted(java.security.cert.X509Certificate[] x, String a) {}

                    public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; }

                }};

                javax.net.ssl.SSLContext sc = javax.net.ssl.SSLContext.getInstance("TLS");

                sc.init(null, all, new java.security.SecureRandom());

                lenient = sc.getSocketFactory();

            }

            javax.net.ssl.HttpsURLConnection h = (javax.net.ssl.HttpsURLConnection) c;

            if (sniHost != null && sniHost.length() > 0 && !sniHost.matches("[0-9.]+")) {
                final javax.net.ssl.SSLSocketFactory base = lenient;
                h.setSSLSocketFactory(new javax.net.ssl.SSLSocketFactory() {
                    private java.net.Socket applySni(java.net.Socket s) {
                        if (s instanceof javax.net.ssl.SSLSocket) {
                            try {
                                s.getClass().getMethod("setHostname", String.class).invoke(s, sniHost);
                            } catch (Throwable ignoreSetHost) {}
                            if (android.os.Build.VERSION.SDK_INT >= 24) {
                                try {
                                    javax.net.ssl.SSLParameters sp = ((javax.net.ssl.SSLSocket) s).getSSLParameters();
                                    sp.setServerNames(java.util.Collections.<javax.net.ssl.SNIServerName>singletonList(new javax.net.ssl.SNIHostName(sniHost)));
                                    ((javax.net.ssl.SSLSocket) s).setSSLParameters(sp);
                                } catch (Throwable ignoreSni) {}
                            }
                        }
                        return s;
                    }
                    @Override public String[] getDefaultCipherSuites() { return base.getDefaultCipherSuites(); }
                    @Override public String[] getSupportedCipherSuites() { return base.getSupportedCipherSuites(); }
                    @Override public java.net.Socket createSocket(java.net.Socket s, String host, int port, boolean autoClose) throws java.io.IOException {
                        return applySni(base.createSocket(s, sniHost, port, autoClose));
                    }
                    @Override public java.net.Socket createSocket(String host, int port) throws java.io.IOException { return applySni(base.createSocket(host, port)); }
                    @Override public java.net.Socket createSocket(String host, int port, java.net.InetAddress lh, int lp) throws java.io.IOException { return applySni(base.createSocket(host, port, lh, lp)); }
                    @Override public java.net.Socket createSocket(java.net.InetAddress host, int port) throws java.io.IOException { return applySni(base.createSocket(host, port)); }
                    @Override public java.net.Socket createSocket(java.net.InetAddress addr, int port, java.net.InetAddress la, int lp) throws java.io.IOException { return applySni(base.createSocket(addr, port, la, lp)); }
                });
            } else {
                h.setSSLSocketFactory(lenient);
            }

            h.setHostnameVerifier(new javax.net.ssl.HostnameVerifier() {

                public boolean verify(String host, javax.net.ssl.SSLSession s) { return true; }

            });

        } catch (Throwable ignore) {

        }

    }







    /** Opens the answer; when the server refuses, the error says exactly what it answered (code and its own words), not just "FileNotFound". */
    // ---- the IPTV server host can resolve to a different machine on different DNS (this TV uses dns.google). When the server answers 5xx, the app asks AdGuard / Cloudflare DNS itself and tries that address, without touching the TV's settings.
    private static final java.util.Map<String, String> ALT_IP = new java.util.concurrent.ConcurrentHashMap<String, String>();

    private static String dnsA(String host, String dnsServer) {
        java.net.DatagramSocket sk = null;
        try {
            ByteArrayOutputStream q = new ByteArrayOutputStream();
            q.write(0x4a); q.write(0x31); q.write(1); q.write(0); q.write(0); q.write(1); q.write(0); q.write(0); q.write(0); q.write(0); q.write(0); q.write(0);
            for (String part : host.split("\\.")) { q.write(part.length()); q.write(part.getBytes("UTF-8")); }
            q.write(0); q.write(0); q.write(1); q.write(0); q.write(1);
            byte[] qb = q.toByteArray();
            sk = new java.net.DatagramSocket();
            sk.setSoTimeout(3500);
            sk.send(new java.net.DatagramPacket(qb, qb.length, java.net.InetAddress.getByName(dnsServer), 53));
            byte[] rb = new byte[512];
            java.net.DatagramPacket rp = new java.net.DatagramPacket(rb, rb.length);
            sk.receive(rp);
            int p = 12;
            while (p < rp.getLength() && rb[p] != 0) p += (rb[p] & 0xff) + 1;
            p += 5;
            int an = ((rb[6] & 0xff) << 8) | (rb[7] & 0xff);
            for (int i = 0; i < an && p + 12 <= rp.getLength(); i++) {
                if ((rb[p] & 0xc0) == 0xc0) p += 2; else { while (p < rp.getLength() && rb[p] != 0) p += (rb[p] & 0xff) + 1; p++; }
                int type = ((rb[p] & 0xff) << 8) | (rb[p + 1] & 0xff);
                int rd = ((rb[p + 8] & 0xff) << 8) | (rb[p + 9] & 0xff);
                p += 10;
                if (type == 1 && rd == 4) return (rb[p] & 0xff) + "." + (rb[p + 1] & 0xff) + "." + (rb[p + 2] & 0xff) + "." + (rb[p + 3] & 0xff);
                p += rd;
            }
        } catch (Throwable ignored) {
        } finally {
            if (sk != null) sk.close();
        }
        return null;
    }

    /** A connection to this url, straight to the address that worked before when there is one. */
    private static HttpURLConnection mk(String u) throws Exception {
        URL url = new URL(u);
        String ip = ALT_IP.get(url.getHost());
        HttpURLConnection c;
        if (ip == null) {
            c = (HttpURLConnection) url.openConnection();
        } else {
            c = (HttpURLConnection) new URL(url.getProtocol(), ip, url.getPort(), url.getFile()).openConnection();
            c.setRequestProperty("Host", url.getHost() + (url.getPort() > 0 ? ":" + url.getPort() : ""));
            if ("https".equalsIgnoreCase(url.getProtocol())) trustPanel(c, url.getHost());
        }
        c.setRequestProperty("Connection", "keep-alive");
        c.setInstanceFollowRedirects(true);
        return c;
    }

    private static InputStream openAltTarget(URL url, String host, String targetHost, String method, String ua) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url.getProtocol(), targetHost, url.getPort(), url.getFile()).openConnection();
        if ("https".equalsIgnoreCase(url.getProtocol())) trustPanel(c, host);
        if (!targetHost.equalsIgnoreCase(host)) {
            c.setRequestProperty("Host", host + (url.getPort() > 0 ? ":" + url.getPort() : ""));
        }
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Accept-Encoding", "gzip");
        c.setRequestProperty("Connection", "keep-alive");
        if (method != null && method.length() > 0) {
            try { c.setRequestMethod(method); } catch (Throwable ignored) {}
        }
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(5000);
        c.setReadTimeout(15000);
        int code;
        try {
            code = c.getResponseCode();
        } catch (Throwable t) {
            try { c.disconnect(); } catch (Throwable ignore) {}
            return null;
        }
        if (code >= 200 && code < 400) {
            if (!targetHost.equalsIgnoreCase(host) && !host.matches("[0-9.]+")) {
                ALT_IP.put(host, targetHost);
            }
            final HttpURLConnection connRef = c;
            return new java.io.FilterInputStream(decompressIfNeeded(c.getInputStream())) {
                @Override public void close() throws java.io.IOException {
                    try { super.close(); } finally { try { connRef.disconnect(); } catch (Throwable ignore) {} }
                }
            };
        }
        try { c.disconnect(); } catch (Throwable ignore) {}
        return null;
    }

    private static InputStream altOpen(HttpURLConnection failed) {
        try {
            URL url = failed.getURL();
            String hostHdr = failed.getRequestProperty("Host");
            String host = hostHdr != null && hostHdr.length() > 0 ? hostHdr.replaceAll(":\\d+$", "") : url.getHost();
            ALT_IP.remove(host);
            String origMethod = "GET";
            try { origMethod = failed.getRequestMethod(); } catch (Throwable ignore) {}
            String origUa = failed.getRequestProperty("User-Agent");
            String defUa = ClaudeImPlayer.effectiveDefaultUa();
            String[] uas = new String[] {
                (origUa != null && origUa.length() > 0) ? origUa : defUa,
                "IPTVSmartersPro/3.1.5 (Android; Mobile)",
                "VLC/3.0.21 LibVLC/3.0.21"
            };

            java.util.ArrayList<String> targets = new java.util.ArrayList<String>();
            if (!host.matches("[0-9.]+")) {
                try {
                    java.net.InetAddress[] all = java.net.InetAddress.getAllByName(host);
                    for (java.net.InetAddress a : all) {
                        String ip = a.getHostAddress();
                        if (ip != null && !targets.contains(ip)) targets.add(ip);
                    }
                } catch (Throwable ignored) {}
                String[] dns = {"94.140.14.14", "1.1.1.1", "9.9.9.9", "8.8.8.8", "208.67.222.222"};
                for (String d : dns) {
                    String ip = dnsA(host, d);
                    if (ip != null && !targets.contains(ip)) targets.add(ip);
                }
            }
            if (!targets.contains(host)) targets.add(host);

            // Round 1: try every distinct resolved IP/host
            for (String target : targets) {
                InputStream in = openAltTarget(url, host, target, origMethod, uas[0]);
                if (in != null) return in;
            }

            // Round 2 & 3: transient HTTP 503 / 5xx backoff retries + GET fallback for player_api.php & UA rotation
            boolean isApi = url.getFile() != null && url.getFile().contains("player_api.php");
            long[] delays = {250L, 600L};
            for (int r = 0; r < delays.length; r++) {
                try { Thread.sleep(delays[r]); } catch (InterruptedException ie) { break; }
                String tryMethod = (isApi && "POST".equalsIgnoreCase(origMethod)) ? "GET" : origMethod;
                String tryUa = uas[(r + 1) % uas.length];
                String target = targets.get(r % targets.size());
                InputStream in = openAltTarget(url, host, target, tryMethod, tryUa);
                if (in != null) return in;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static InputStream openChecked(HttpURLConnection c) throws Exception {
        return openChecked(c, 0);
    }

    private static InputStream openChecked(HttpURLConnection c, int depth) throws Exception {
        int code;
        try {
            code = c.getResponseCode();
        } catch (java.io.IOException io) {
            try { c.disconnect(); } catch (Throwable ignore) {}
            InputStream alt = altOpen(c);
            if (alt != null) return alt;
            throw io;
        }
        if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && depth < 5) {
            String loc = c.getHeaderField("Location");
            if (loc != null && loc.length() > 0) {
                URL nextUrl = new URL(c.getURL(), loc);
                String ua = c.getRequestProperty("User-Agent");
                String ref = c.getRequestProperty("Referer");
                String orig = c.getRequestProperty("Origin");
                String auth = c.getRequestProperty("Authorization");
                StringBuilder ck = new StringBuilder();
                String reqCk = c.getRequestProperty("Cookie");
                if (reqCk != null && reqCk.length() > 0) ck.append(reqCk);
                try {
                    java.util.Map<String, java.util.List<String>> hmap = c.getHeaderFields();
                    if (hmap != null) {
                        for (java.util.Map.Entry<String, java.util.List<String>> he : hmap.entrySet()) {
                            if (he.getKey() != null && "set-cookie".equalsIgnoreCase(he.getKey()) && he.getValue() != null) {
                                for (String sc : he.getValue()) {
                                    if (sc == null) continue;
                                    int semi = sc.indexOf(';');
                                    String nv = (semi > 0 ? sc.substring(0, semi) : sc).trim();
                                    if (nv.indexOf('=') > 0) {
                                        if (ck.length() > 0) ck.append("; ");
                                        ck.append(nv);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignoreCk) {}
                String mth = "GET";
                try { mth = c.getRequestMethod(); } catch (Throwable ignore) {}
                c.disconnect();
                final HttpURLConnection next = mk(nextUrl.toString());
                trustPanel(next, nextUrl.getHost());
                next.setConnectTimeout(12000);
                next.setReadTimeout(60000);
                next.setRequestProperty("User-Agent", ua != null && ua.length() > 0 ? ua : ClaudeImPlayer.effectiveDefaultUa());
                if (ref != null && ref.length() > 0) next.setRequestProperty("Referer", ref);
                if (orig != null && orig.length() > 0) next.setRequestProperty("Origin", orig);
                if (auth != null && auth.length() > 0) next.setRequestProperty("Authorization", auth);
                if (ck.length() > 0) next.setRequestProperty("Cookie", ck.toString());
                next.setRequestProperty("Accept-Encoding", "gzip");
                next.setRequestProperty("Connection", "keep-alive");
                if ((code == 307 || code == 308) && "POST".equalsIgnoreCase(mth)) {
                    try { next.setRequestMethod("POST"); } catch (Throwable ignore) {}
                }
                InputStream inner = openChecked(next, depth + 1);
                return new java.io.FilterInputStream(inner) {
                    @Override public void close() throws java.io.IOException {
                        try { super.close(); } finally { try { next.disconnect(); } catch (Throwable ignore) {} }
                    }
                };
            }
        }
        if (code >= 500 || code == 429 || (code == 405 && "POST".equalsIgnoreCase(c.getRequestMethod()))) {
            try { c.disconnect(); } catch (Throwable ignore) {}
            InputStream alt = altOpen(c);
            if (alt != null) return alt;
        }
        if (code >= 400) {
            String body = "";
            try {
                InputStream es = c.getErrorStream();
                if (es != null) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] b = new byte[2048];
                    int n, tot = 0;
                    while ((n = es.read(b)) > 0 && tot < 600) { bo.write(b, 0, n); tot += n; }
                    es.close();
                    body = bo.toString("UTF-8").replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
                }
            } catch (Throwable ignored) {
            }
            c.disconnect();
            throw new java.io.IOException("Server answered HTTP " + code + (c.getResponseMessage() != null ? " " + c.getResponseMessage() : "") + (body.length() > 0 ? ": " + (body.length() > 160 ? body.substring(0, 160) : body) : ""));
        }
        return decompressIfNeeded(c.getInputStream());
    }

    private static InputStream decompressIfNeeded(InputStream in) throws java.io.IOException {
        if (in == null) return null;
        java.io.PushbackInputStream pb = new java.io.PushbackInputStream(in, 2);
        byte[] sig = new byte[2];
        int n = pb.read(sig);
        if (n > 0) pb.unread(sig, 0, n);
        if (n >= 2 && sig[0] == (byte) 0x1f && sig[1] == (byte) 0x8b) {
            return new java.util.zip.GZIPInputStream(pb, 65536);
        }
        return pb;
    }

    private static String http(String u) throws Exception {



        HttpURLConnection c = mk(u);



        trustPanel(c);



        c.setConnectTimeout(12000);



        c.setReadTimeout(40000);



        c.setRequestProperty("User-Agent", ClaudeImPlayer.effectiveDefaultUa());



        c.setRequestProperty("Accept-Encoding", "gzip");
        c.setRequestProperty("Connection", "keep-alive");

        if (u.contains("player_api.php")) {
            try { c.setRequestMethod("POST"); } catch (Throwable ignored) {}
        }



        InputStream in = openChecked(c);



        ByteArrayOutputStream bo = new ByteArrayOutputStream();



        byte[] b = new byte[32768];



        int n;



        try {
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        } finally {      // a read error must not leave the one allowed server connection open
            try { in.close(); } catch (Throwable ignore) {}
            c.disconnect();
        }



        return bo.toString("UTF-8");



    }







    private static java.io.InputStream apiStream(String action, String extra) throws Exception {



        String u = server + "/player_api.php?username=" + URLEncoder.encode(user, "UTF-8") + "&password=" + URLEncoder.encode(pass, "UTF-8") + "&action=" + action;



        if (extra != null) u += extra;



        HttpURLConnection c = mk(u);



        trustPanel(c);



        c.setConnectTimeout(12000);



        c.setReadTimeout(60000);



        c.setRequestProperty("User-Agent", ClaudeImPlayer.effectiveDefaultUa());



        c.setRequestProperty("Accept-Encoding", "gzip");
        c.setRequestProperty("Connection", "keep-alive");

        try { c.setRequestMethod("POST"); } catch (Throwable ignored) {}



        final HttpURLConnection connRef = c;
        InputStream in = openChecked(c);
        return new java.io.BufferedInputStream(new java.io.FilterInputStream(in) {
            @Override public void close() throws java.io.IOException {
                try { super.close(); } finally { try { connRef.disconnect(); } catch (Throwable ignore) {} }
            }
        }, 65536);



    }







    private static String api(String action, String extra) throws Exception {



        String u = server + "/player_api.php?username=" + URLEncoder.encode(user, "UTF-8") + "&password=" + URLEncoder.encode(pass, "UTF-8");



        if (action != null) u += "&action=" + action;



        if (extra != null) u += extra;



        final String url = u;



        boolean cacheable = action != null && (action.equals("get_live_categories") || action.equals("get_vod_categories") || action.equals("get_series_categories")



                || action.equals("get_live_streams") || action.equals("get_vod_streams") || action.equals("get_series"));



        if (!cacheable || ClaudeX.ctx == null) return http(url);



        java.io.File dir = new java.io.File(ClaudeX.ctx.getFilesDir(), "apicache");



        dir.mkdirs();



        final java.io.File f = new java.io.File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length());



        if (f.exists() && f.length() > 20) {            // show the last list at once; refresh it quietly for next time



            String old = null;



            try {



                java.io.FileInputStream in = new java.io.FileInputStream(f);



                ByteArrayOutputStream bo = new ByteArrayOutputStream();



                byte[] bb = new byte[65536];



                int n;



                while ((n = in.read(bb)) > 0) bo.write(bb, 0, n);



                in.close();



                old = bo.toString("UTF-8");



            } catch (Throwable ignore) {



            }



            if (old != null) {



                if (System.currentTimeMillis() - f.lastModified() > 5 * 60 * 1000L) {



                    BG_POOL.execute(new Runnable() {



                        @Override public void run() {



                            try {



                                String fresh = http(url);



                                if (isGoodApiBody(fresh)) {
                                    atomicWrite(f, fresh.getBytes("UTF-8"));



                                }



                            } catch (Throwable ignore) {



                            }



                        }



                    });



                }



                return old;



            }



        }



        String fresh = http(url);



        try {



            if (isGoodApiBody(fresh)) {
                atomicWrite(f, fresh.getBytes("UTF-8"));



            }



        } catch (Throwable ignore) {



        }



        return fresh;



    }







    private static void post(final Cb cb, final boolean ok, final String msg) {



        H.post(new Runnable() {



            @Override public void run() { perf("cb.done ok=" + ok + " " + msg); cb.done(ok, msg); }



        });



    }







    static String clean(String s) {



        if (s == null) return "";



        s = s.trim();



        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);



        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;



        return s;



    }







    // ----------------------------------------------------------------------------- login



    static void login(final Context c, final String name, final String srv, final String usr, final String pwd, final Cb cb) {



        final String typed = srv == null ? "" : srv.trim();
        final String prevServer = server == null ? "" : server, prevUser = user == null ? "" : user;



        server = clean(srv);



        user = usr == null ? "" : usr.trim();



        pass = pwd == null ? "" : pwd.trim();



        POOL.execute(new Runnable() {



            @Override public void run() {



                try {



                    String t;



                    try {



                        t = api(null, null);



                    } catch (Throwable first) {



                        if (typed.startsWith("http://") || typed.startsWith("https://")) throw first;



                        server = server.replaceFirst("^http://", "https://");       // no scheme typed: try https as well



                        t = api(null, null);



                    }



                    JSONObject o = new JSONObject(t);



                    JSONObject ui = o.optJSONObject("user_info");



                    if (ui == null || ui.optInt("auth", 0) != 1) {



                        apply();



                        post(cb, false, "Wrong server, username or password");



                        return;



                    }



                    String st = ui.optString("status", "Active");



                    long exp = ui.optLong("exp_date", 0);



                    info = "Status " + st + (exp > 0 ? "  ·  expires " + new java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.US).format(new java.util.Date(exp * 1000)) : "");



                    String nm = name == null || name.trim().length() == 0 ? hostOf(server) : name.trim();



                    int at = -1;



                    for (int k = 0; k < ACCTS.size(); k++) if (ACCTS.get(k)[1].equals(server) && ACCTS.get(k)[2].equals(user)) at = k;



                    String[] rec = {nm, server, user, pass};



                    if (at >= 0) ACCTS.set(at, rec);



                    else {



                        ACCTS.add(rec);



                        at = ACCTS.size() - 1;



                    }



                    active = at;
                    if (!prevServer.equals(server) || !prevUser.equals(user)) { wipeAccountCaches(c); clearFilterCountsCache(); }      // another account: the old lists must not show



                    save(c);



                    post(cb, true, info);



                } catch (Throwable e) {



                    apply();



                    String why = e.getMessage() == null ? "" : e.getMessage();



                    if (why.length() > 140) why = why.substring(0, 140);



                    post(cb, false, "Cannot connect  [" + e.getClass().getSimpleName() + "]  " + why);



                }



            }



        });



    }







    // ------------------------------------------------------------------------ categories



    /** Fetches the Live categories from the server and updates the cache without redrawing anything. */
    private static void refreshCatsQuietly(int t) {
        try {
            if (t != LIVE || isM3uMode()) return;
            List<String[]> out = new ArrayList<String[]>();
            JSONArray a = new JSONArray(api("get_live_categories", null));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String nm = o.optString("category_name");
                if (nm != null && nm.trim().length() > 0) KNOWN_CATS.add(nm.trim());
                if (ClaudePc.blocked(nm) || isCategoryHidden(nm)) continue;
                if (!isAdultAllowed() && isAdultContent("", nm)) continue;
                if (!sessionAdultUnlocked && LOCKED_CATS.contains(normCat(nm))) continue;
                if (RADIO_RX.matcher(nm).matches()) continue;
                out.add(new String[] {o.optString("category_id"), nm});
            }
            if (out.isEmpty()) return;
            java.util.Collections.sort(out, BYLIVE);
            out.add(0, new String[] {"", "All"});
            TAB_CATS_CACHE.put(LIVE, out);
            if (tab == LIVE) cats = out;
        } catch (Throwable ignore) {}
    }

    private static boolean quietCats = false;
    private static final Cb NOOP = new Cb() { @Override public void done(boolean ok, String msg) {} };

    static void loadCats(final int t, final Cb cb) {
        // Movies / Series: open at once on "All" (the list itself comes from the saved copy); categories arrive quietly.
        // (it used to wait ~10-30s on the server's category list before loading a single poster)
        if ((t == MOVIES || t == SERIES) && !quietCats) {
            List<String[]> have = TAB_CATS_CACHE.get(t);
            if (have == null || have.isEmpty()) {
                tab = t;
                List<String[]> only = new ArrayList<String[]>();
                only.add(new String[] {"", "All"});
                cats = only;
                post(cb, true, "");
                quietCats = true;
                try { loadCats(t, NOOP); } finally { quietCats = false; }
                return;
            }
        }
        loadCatsInner(t, cb);
    }

    private static void loadCatsInner(final int t, final Cb cb) {



        tab = t;



        List<String[]> cached = TAB_CATS_CACHE.get(t);



        if (cached != null && !cached.isEmpty()) {



            cats = cached;



            post(cb, true, "");



            return;



        }



        if (t == LIVE) {



            List<String[]> assetCats = loadAssetCats(ClaudeMode.app);



            if (assetCats != null && !assetCats.isEmpty()) {



                cats = assetCats;



                TAB_CATS_CACHE.put(LIVE, assetCats);

                // answer at once from the built-in categories; the server list below only refreshes the cache
                // (the grid used to wait up to ~14s for this network call before showing any channel)
                post(cb, true, "");

                final int tt = t;
                BG_POOL.execute(new Runnable() {
                    @Override public void run() {
                        refreshCatsQuietly(tt);
                    }
                });
                return;

            }



        }



        POOL.execute(new Runnable() {



            @Override public void run() {



                try {



                    List<String[]> out = new ArrayList<String[]>();



                    if (t == FAV) {



                        cats = out;



                        post(cb, true, "");



                        return;



                    }



                    if (isM3uMode()) {
                        List<String[]> m3uList = parseM3uStream(server, null);
                        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<String>();
                        List<String[]> m3uCats = new ArrayList<String[]>();
                        m3uCats.add(new String[] {"", "All (" + m3uList.size() + ")"});
                        for (String[] it : m3uList) {
                            String cn = it != null && it.length > 0 && it[0] != null ? it[0] : "Live";
                            if (seen.add(cn)) m3uCats.add(new String[] {cn, cn});
                        }
                        cats = m3uCats;
                        post(cb, true, m3uCats.size() + " categories");
                        return;
                    }

                    String act = t == LIVE || t == RADIO ? "get_live_categories" : t == MOVIES ? "get_vod_categories" : "get_series_categories";



                    List<String[]> everything = new ArrayList<String[]>();



                    JSONArray a = new JSONArray(api(act, null));



                    for (int i = 0; i < a.length(); i++) {



                        JSONObject o = a.getJSONObject(i);



                        String nm = o.optString("category_name");

                        if (nm != null && nm.trim().length() > 0) KNOWN_CATS.add(nm.trim());

                        if (ClaudePc.blocked(nm) || isCategoryHidden(nm)) continue;
                        if (!isAdultAllowed() && isAdultContent("", nm)) continue;
                        if (!sessionAdultUnlocked && LOCKED_CATS.contains(normCat(nm))) continue;



                        boolean isRadio = RADIO_RX.matcher(nm).matches();



                        if (t == RADIO) {



                            everything.add(new String[] {o.optString("category_id"), nm});



                            if (!isRadio) continue;



                        }



                        if (t == LIVE && isRadio) continue;          // radio lives in its own tab



                        out.add(new String[] {o.optString("category_id"), nm});



                    }



                    java.util.Collections.sort(out, t == LIVE ? BYLIVE : BYRANK);      // Live: News, Sports, Entertainment, Music ...; Movies / Series: Hindi first, then the rest



                    if (t == LIVE || t == MOVIES || t == SERIES) out.add(0, new String[] {"", "All"});



                    if (t == RADIO && out.isEmpty()) out.add(0, new String[] {"", "All Radio"});



                    cats = out;



                    TAB_CATS_CACHE.put(t, out);



                    post(cb, true, "");



                } catch (Throwable e) {



                    post(cb, false, "Could not load categories");



                }



            }



        });



    }







    private static final java.util.regex.Pattern R_HINDI = java.util.regex.Pattern.compile("(?i)(hindi|bollywood)");



    private static final java.util.regex.Pattern R_INDIA = java.util.regex.Pattern.compile("(?i)(india|\\bdesi\\b|^in\\b|\\bin ?[|:\\-])");



    private static final java.util.regex.Pattern R_INLANG = java.util.regex.Pattern.compile("(?i)(punjabi|tamil|telugu|malayalam|kannada|marathi|bengali|bangla|gujarati|bhojpuri|urdu|odia|assam|nepali)");



    private static final java.util.regex.Pattern R_ENG = java.util.regex.Pattern.compile("(?i)(english|hollywood|\\buk\\b|\\busa\\b|\\bus\\b)");







    static int rank(String n) {
        String x = n == null ? "" : n.toLowerCase();
        if (x.contains("4k") || x.contains("uhd") || x.contains("2160")) return -1;
        if (R_HINDI.matcher(n).find()) return 0;
        if (R_INDIA.matcher(n).find()) return 1;
        if (x.contains("sport") || x.contains("cricket")) return 2;
        if (R_INLANG.matcher(n).find()) return 3;
        if (R_ENG.matcher(n).find()) return 4;
        return 5;
    }

    /** Strict category order: 1 Entertainment -> 2 Movies -> 3 Music -> 4 Sports -> 5 News -> 6 Kids/Info/Devotional -> 7 Regional. */
    private static int livePrio(String n) {
        String x = n == null ? "" : n.toLowerCase(java.util.Locale.US);
        if (x.contains("entertain") || x.contains("general") || x.contains("gec") || x.contains("drama") || x.contains("comedy")) return 1;
        if (x.contains("movie") || x.contains("cinema") || x.contains("film")) return 2;
        if (x.contains("music") || x.contains("song") || x.contains("mtv") || x.contains("9x")) return 3;
        if (x.contains("sport") || x.contains("cricket") || x.contains("football")) return 4;
        if (x.contains("news") || x.contains("samachar") || x.contains("business")) return 5;
        if (x.contains("kid") || x.contains("cartoon") || x.contains("info") || x.contains("discov") || x.contains("docu")
                || x.contains("devot") || x.contains("relig") || x.contains("bhakti") || x.contains("spirit") || x.contains("life")) return 6;
        if (x.contains("hindi")) return 7;
        if (x.contains("punjabi") || x.contains("tamil") || x.contains("telugu") || x.contains("malayalam")
                || x.contains("kannada") || x.contains("marathi") || x.contains("bhojpuri") || x.contains("bengali") || x.contains("gujarati")
                || x.contains("odia") || x.contains("assam") || x.contains("urdu") || x.contains("regional")) return 8;
        if (x.contains("english") || x.contains("uk") || x.contains("usa")) return 9;
        return 10;
    }







    /** Live: the owner's order, Hindi / India ahead inside every group. */



    static final java.util.Comparator<String[]> BYLIVE = new java.util.Comparator<String[]>() {



        @Override public int compare(String[] x, String[] y) {



            int d = livePrio(x[1]) - livePrio(y[1]);



            return d != 0 ? d : rank(x[1]) - rank(y[1]);



        }



    };







    static final java.util.Comparator<String[]> BYRANK = new java.util.Comparator<String[]>() {



        @Override public int compare(String[] x, String[] y) {



            return rank(x[1]) - rank(y[1]);



        }



    };







    private static String ext(JSONObject o, String dflt) {



        String e = o.optString("container_extension", "");



        return e.length() == 0 || e.equals("null") ? dflt : e;



    }







    static String catName(String id) {



        for (String[] c : cats) if (c[0].equals(id)) return c[1];



        return "";



    }







    static String rememberedCategory(int t) {



        String id = LAST_CATEGORY.get(t);



        return id == null ? "" : id;



    }







    // -------------------------------------------------------------------------- items







    private static long perfT0 = 0L;

    /** Timing log (tag STVPERF): milliseconds since the last loadItems call. */
    static void perf(String what) {
        try {
            if (what.startsWith("loadItems t=")) perfT0 = System.currentTimeMillis();
            android.util.Log.e("STVPERF", (System.currentTimeMillis() - perfT0) + "ms " + what + " [" + Thread.currentThread().getName() + "]");
        } catch (Throwable ignore) {}
    }

    private static volatile int itemsReqSeq = 0;

    static void loadItems(final int t, final String cid, final Cb cb) {
        final int reqSeq = ++itemsReqSeq;

        tab = t;



        catId = cid;



        LAST_CATEGORY.put(t, cid == null ? "" : cid);



        inSeries = false;



        final String cacheKey = t + "_" + (cid == null ? "" : cid);



        final List<String[]> cached = TAB_ITEMS_CACHE.get(cacheKey);

        perf("loadItems t=" + t + " cid=" + cid + " memCache=" + (cached == null ? "miss" : cached.size()));



        if (cached != null && !cached.isEmpty()) {



            items = cached;



            view = t == FAV ? "Favourites" : cid == null || cid.length() == 0 ? "All" : catName(cid);



            post(cb, true, cached.size() + " items");



            return;



        }



        POOL.execute(new Runnable() {



            @Override public void run() {



                try {

                    // tapped before the startup preload finished: use the saved copy instead of waiting for the server
                    if (t != FAV && (cid == null || cid.length() == 0)) {
                        List<String[]> disk = TAB_ITEMS_CACHE.get(cacheKey);
                        if (disk == null || disk.isEmpty()) disk = loadTabDisk(ClaudeX.ctx, t);
                        if (disk != null && disk.size() == 12000 && (t == MOVIES || t == SERIES)) disk = null;      // the old capped copy: load the full catalogue once, it is then saved and opens at once
                        if (disk != null && !disk.isEmpty()) {
                            TAB_ITEMS_CACHE.put(cacheKey, disk);
                            if (reqSeq != itemsReqSeq) return;
                            items = disk;
                            view = "All";
                            perf("loadItems from disk " + disk.size());
                            post(cb, true, disk.size() + " items");
                            return;
                        }
                    }



                    List<String[]> out = new ArrayList<String[]>();



                    if (t == FAV) {



                        for (String f : FAVS) {



                            String[] p = f.split("\t", -1);
                            String origCat = (p.length > 4 && p[4] != null && p[4].length() > 0) ? p[4] : (p.length >= 2 ? findCatalogCatByUrl(p[1], p[0]) : "");

                            if (p.length >= 3 && !isItemBlocked(p[0], origCat)) out.add(new String[] {"Favourites", p[0], p[1], p[2], "Fav", "", p.length > 3 ? p[3] : ""});



                        }



                    } else if (isM3uMode()) {



                        out = parseM3uStream(server, cid);



                    } else {



                        String act = t == LIVE || t == RADIO ? "get_live_streams" : t == MOVIES ? "get_vod_streams" : "get_series";



                        String extra = cid == null || cid.length() == 0 ? "" : "&category_id=" + URLEncoder.encode(cid, "UTF-8");



                        final InputStream jin = apiStream(act, extra);
                        android.util.JsonReader jr = null;
                        try {
                        jr = new android.util.JsonReader(new java.io.InputStreamReader(jin, "UTF-8"));



                        int max = t == RADIO ? 6000 : 1000000;      // owner (13 Nov): no limit for Live, Movies and Series (1 lakh+ movies, 25,000 series)      // Live: no limit, every channel of the server (dead ones are removed below)      // a smaller list in memory: the 15,000-channel list ran this 2 GB TV out of memory



                        jr.beginArray();



                        while (jr.hasNext()) {



                            String name = "", catId = "", id = "", icon = "", ex = "", epgId = "";



                            jr.beginObject();



                            while (jr.hasNext()) {



                                String k = jr.nextName();



                                if (jr.peek() == android.util.JsonToken.NULL) {



                                    jr.nextNull();



                                    continue;



                                }



                                if (jr.peek() == android.util.JsonToken.BEGIN_ARRAY || jr.peek() == android.util.JsonToken.BEGIN_OBJECT || jr.peek() == android.util.JsonToken.BOOLEAN) {



                                    jr.skipValue();



                                    continue;



                                }



                                if (k.equals("name")) name = jr.nextString();



                                else if (k.equals("category_id")) catId = jr.nextString();



                                else if (k.equals("stream_id") || k.equals("series_id")) id = jr.nextString();



                                else if (k.equals("stream_icon") || k.equals("cover") || k.equals("movie_image") || k.equals("cover_big") || k.equals("poster")) {



                                    String v = jr.nextString();



                                    if (v != null && !v.equals("null") && v.length() > 0) {



                                        if (v.startsWith("//")) v = "https:" + v;



                                        if (icon.length() == 0 || k.equals("cover") || k.equals("movie_image") || k.equals("cover_big")) icon = v;



                                    }



                                } else if (k.equals("container_extension")) ex = jr.nextString();



                                else if (k.equals("epg_channel_id")) epgId = jr.nextString();



                                else jr.skipValue();



                            }



                            jr.endObject();



                            if (name == null || name.trim().length() == 0) name = epgId != null && epgId.trim().length() > 0 ? epgId.trim() : ("Channel " + id);
                            if (ClaudePc.blocked(name)) continue;



                            String cn = catName(catId);
                            if (cn != null && cn.trim().length() > 0) KNOWN_CATS.add(cn.trim());

                            if (isItemBlocked(name, cn)) continue;
                            if (t == LIVE && !keepForOwner(name, cn)) continue;      // only Hindi / English / Pakistani / Indian (and what goes with them)

                            if (out.size() >= max) {          // the list is capped (2 GB TV), but 4K / UHD channels are always kept (up to 1500 more), so they are never cut off
                                if (t != LIVE || out.size() >= max + 2500) break;
                                String nlo = name.toLowerCase(java.util.Locale.US), clo = cn == null ? "" : cn.toLowerCase(java.util.Locale.US);
                                boolean is4k = nlo.contains("4k") || nlo.contains("uhd") || nlo.contains("2160") || clo.contains("4k") || clo.contains("uhd");
                                // beyond the cap keep 4K, and everything Indian (rank < 100) or an overseas mirror of an Indian channel (rank 500, the Hindi ones from abroad), so they are never cut off
                                int rkp = ClaudeMode.channelPriorityRank(name, cn);
                                if (!is4k && !(rkp < 100 || rkp == 500)) continue;
                            }



                            if (t == LIVE || t == RADIO) {



                                EPGID.put(id, epgId);

                                String liveExt = "m3u8".equals(streamFormat) ? "m3u8" : "ts";

                                out.add(new String[] {cn, name, server + "/live/" + user + "/" + pass + "/" + id + "." + liveExt, icon, t == RADIO ? "Radio" : "Live", "", id, epgId});



                            } else if (t == MOVIES) {



                                out.add(new String[] {cn, name, server + "/movie/" + user + "/" + pass + "/" + id + "." + (ex.length() == 0 || ex.equals("null") ? "mp4" : ex), icon, "Movie", "", id});



                            } else {



                                out.add(new String[] {cn, name, "series:" + id, icon, "Series", "", id});



                            }



                        }



                        } finally {
                            try { if (jr != null) jr.close(); } catch (Throwable ignore) {}
                            try { if (jin != null) jin.close(); } catch (Throwable ignore) {}
                        }
                    }



                    if ((t == LIVE || t == MOVIES || t == SERIES) && (cid == null || cid.length() == 0)) {          // "All": Hindi first, then India, other Indian languages, English, the rest



                        final java.util.Map<String, Integer> rk = new java.util.HashMap<String, Integer>();



                        for (String[] it : out) if (!rk.containsKey(it[0])) rk.put(it[0], t == LIVE ? livePrio(it[0]) * 10 + rank(it[0]) : rank(it[0]));



                        java.util.Collections.sort(out, new java.util.Comparator<String[]>() {



                            @Override public int compare(String[] x, String[] y) {



                                Integer rx = rk.get(x[0]);



                                Integer ry = rk.get(y[0]);



                                int vx = rx == null ? 9999 : rx.intValue();



                                int vy = ry == null ? 9999 : ry.intValue();



                                if (vx != vy) return vx - vy;



                                return (x[1] != null && y[1] != null) ? x[1].compareToIgnoreCase(y[1]) : 0;



                            }



                        });



                    }



                    if (t == LIVE) {

                        out = ClaudeMode.deduplicateChannels(out);

                        perf("loadItems parsed " + out.size());

                        // rank once per channel (was recomputed on every comparison: ~200k calls for 15k channels)
                        // one ordering everywhere (4K first, then HD, then SD): the same ranking the list uses when it is shown
                        ClaudeMode.sortChannels(out);

                        perf("loadItems sorted");



                    }



                    TAB_ITEMS_CACHE.put(cacheKey, out);



                    if (cid == null || cid.length() == 0) {



                        saveTabDisk(ClaudeX.ctx, t, out);



                    }



                    if (reqSeq != itemsReqSeq) return;

                    items = out;



                    view = t == FAV ? "Favourites" : cid == null || cid.length() == 0 ? "All" : catName(cid);



                    post(cb, true, out.size() + " items");



                } catch (Throwable e) {



                    post(cb, false, "Could not load the list");



                }



            }



        });



    }







    /** Episodes of one series, as playable items. */



    static void loadEpisodes(final String seriesId, final String title, final Cb cb) {



        POOL.execute(new Runnable() {



            @Override public void run() {



                try {



                    JSONObject o = new JSONObject(api("get_series_info", "&series_id=" + URLEncoder.encode(seriesId, "UTF-8")));



                    List<String[]> out = new ArrayList<String[]>();



                    JSONObject eps = o.optJSONObject("episodes");



                    String cover = o.optJSONObject("info") == null ? "" : o.optJSONObject("info").optString("cover");



                    if (eps != null) {



                        List<String> seasons = new ArrayList<String>();



                        java.util.Iterator<String> it = eps.keys();



                        while (it.hasNext()) seasons.add(it.next());



                        java.util.Collections.sort(seasons, new java.util.Comparator<String>() {



                            @Override public int compare(String x, String y) {



                                try {



                                    return Integer.parseInt(x) - Integer.parseInt(y);



                                } catch (Throwable e) {



                                    return x.compareTo(y);



                                }



                            }



                        });



                        for (String s : seasons) {



                            JSONArray a = eps.getJSONArray(s);



                            for (int i = 0; i < a.length(); i++) {



                                JSONObject e = a.getJSONObject(i);



                                String id = e.optString("id");



                                JSONObject inf = e.optJSONObject("info");



                                String img = inf == null ? "" : inf.optString("movie_image");



                                if (img.length() == 0) img = cover;



                                String nm = "S" + s + " E" + e.optString("episode_num") + "  " + e.optString("title");



                                out.add(new String[] {title + "  ·  Season " + s, nm, server + "/series/" + user + "/" + pass + "/" + id + "." + ext(e, "mp4"), img, "Episode", "", id});



                            }



                        }



                    }



                    items = out;



                    inSeries = true;



                    view = title;



                    post(cb, true, out.size() + " episodes");



                } catch (Throwable e) {



                    post(cb, false, "Could not load the episodes");



                }



            }



        });



    }







    /** Instant in-memory search across active items and all pre-cached tabs (0.1 microsecond). */



    static void search(final String q, final Cb cb) {



        if (q == null || q.trim().length() == 0) {



            post(cb, false, "Empty search");



            return;



        }



        final String ql = q.toLowerCase().trim();



        POOL.execute(new Runnable() {



            @Override public void run() {



                try {



                    List<String[]> out = new ArrayList<String[]>();



                    java.util.Set<String> seen = new java.util.HashSet<String>();







                    // 1. Ensure disk-cached tabs (Live, Movies, Series, Radio) are loaded so search covers the full catalog
                    if (ClaudeX.ctx != null) {
                        for (int tabId : new int[] { LIVE, MOVIES, SERIES, RADIO }) {
                            if (TAB_ITEMS_CACHE.get(tabId + "_") == null) {
                                loadTabDisk(ClaudeX.ctx, tabId);
                            }
                        }
                    }

                    // 2. First priority: items in current active tab

                    if (items != null) {



                        for (String[] it : items) {



                            if (it != null && it.length > 1 && it[1] != null && it[1].toLowerCase().contains(ql)) {



                                String dk = (it.length > 4 ? it[4] : "") + "|" + it[1] + "|" + (it.length > 6 && it[6].length() > 0 ? it[6] : (it.length > 2 ? it[2] : ""));
                                if (!isItemBlocked(it[1], it[0]) && seen.add(dk)) {

                                    out.add(it);

                                }



                            }



                        }



                    }







                    // 2. Search all cached tabs (Live, Movies, Series, Radio)



                    for (List<String[]> list : TAB_ITEMS_CACHE.values()) {



                        if (list == null) continue;



                        for (String[] it : list) {



                            if (it != null && it.length > 1 && it[1] != null && it[1].toLowerCase().contains(ql)) {



                                String dk = (it.length > 4 ? it[4] : "") + "|" + it[1] + "|" + (it.length > 6 && it[6].length() > 0 ? it[6] : (it.length > 2 ? it[2] : ""));
                                if (!isItemBlocked(it[1], it[0]) && seen.add(dk)) {

                                    out.add(it);

                                }



                            }



                        }



                    }







                    items = out;



                    inSeries = false;



                    view = "Search: " + q;



                    post(cb, true, out.size() + " results");



                } catch (Throwable e) {



                    post(cb, false, "Search failed");



                }



            }



        });



    }







    /** "Now / Next" programme of a live channel (Xtream short EPG; titles come base64 encoded). */



    static final java.util.Map<String, String> EPGID = new java.util.concurrent.ConcurrentHashMap<String, String>();      // written by both pool threads



    private static final java.util.Map<String, java.util.ArrayList<Object[]>> XML = new java.util.HashMap<String, java.util.ArrayList<Object[]>>();



    private static volatile int xmlState;      // 0 not loaded, 1 loading, 2 ready, 3 failed



    private static String xmlFor = "";







    /** All XMLTV programmes kept for any of these channel ids, sorted, for the multi-day EPG screen. */
    static java.util.List<Object[]> xmlProgrammes(java.util.List<String> ids) {
        java.util.ArrayList<Object[]> out = new java.util.ArrayList<Object[]>();
        if (ids == null || ids.isEmpty()) return out;
        synchronized (XML) {
            for (int i = 0; i < ids.size(); i++) {
                java.util.ArrayList<Object[]> l = XML.get(ids.get(i));
                if (l != null) out.addAll(l);
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<Object[]>() {
            @Override public int compare(Object[] a, Object[] b) {
                long x = a != null && a.length > 0 && a[0] instanceof Long ? (Long) a[0] : 0L;
                long y = b != null && b.length > 0 && b[0] instanceof Long ? (Long) b[0] : 0L;
                return x < y ? -1 : x > y ? 1 : 0;
            }
        });
        return out;
    }

    /** Programme guide for the whole server (XMLTV), read once in the background; short EPG is tried first. */



    static void prefetchEpg() {

        final boolean hasCustom = customEpgUrl != null && customEpgUrl.length() > 0;
        if (!hasCustom && (isM3uMode() || server == null || server.length() == 0)) return;

        final String key = (hasCustom ? customEpgUrl : (server + "|" + user)) + "|" + epgOffsetHours;

        if (xmlState == 1 || (xmlState == 2 && key.equals(xmlFor))) return;

        xmlState = 1;

        xmlFor = key;

        EPG_POOL.execute(new Runnable() {

            @Override public void run() {

                HttpURLConnection c = null;
                InputStream in = null;
                try {
                    String reqUrl = hasCustom ? customEpgUrl
                            : (server + "/xmltv.php?username=" + URLEncoder.encode(user, "UTF-8") + "&password=" + URLEncoder.encode(pass, "UTF-8"));
                    c = mk(reqUrl);
                    trustPanel(c);
                    c.setConnectTimeout(12000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", ClaudeImPlayer.effectiveDefaultUa());
                    c.setRequestProperty("Accept-Encoding", "gzip");
                    in = openChecked(c);
                    org.xmlpull.v1.XmlPullParser xp = android.util.Xml.newPullParser();
                    xp.setInput(in, "UTF-8");
                    java.text.SimpleDateFormat dfTz = new java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US);
                    java.text.SimpleDateFormat dfNoSp = new java.text.SimpleDateFormat("yyyyMMddHHmmssZ", java.util.Locale.US);
                    java.text.SimpleDateFormat dfPlain = new java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US);
                    dfPlain.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    long now = System.currentTimeMillis() / 1000L;
                    long offSec = epgOffsetHours * 3600L;
                    java.util.Map<String, java.util.ArrayList<Object[]>> tmp = new java.util.HashMap<String, java.util.ArrayList<Object[]>>();
                    String ch = null, title = null;
                    long s0 = 0, e0 = 0;
                    boolean inTitle = false;
                    for (int ev = xp.getEventType(); ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT; ev = xp.next()) {
                        if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                            String tn = xp.getName();
                            if (tn.equals("programme")) {
                                ch = xp.getAttributeValue(null, "channel");
                                title = null;
                                try {
                                    String stStr = xp.getAttributeValue(null, "start");
                                    String spStr = xp.getAttributeValue(null, "stop");
                                    s0 = parseXmltvDate(stStr, dfTz, dfNoSp, dfPlain) + offSec;
                                    e0 = parseXmltvDate(spStr, dfTz, dfNoSp, dfPlain) + offSec;
                                } catch (Throwable bad) {
                                    ch = null;
                                }
                            } else if (tn.equals("title") && ch != null && title == null) {



                                inTitle = true;



                            }



                        } else if (ev == org.xmlpull.v1.XmlPullParser.TEXT && inTitle) {



                            title = xp.getText();



                        } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG) {



                            String tn = xp.getName();



                            if (tn.equals("title")) inTitle = false;



                            if (tn.equals("programme") && ch != null && title != null && e0 > now - 6 * 3600 && s0 < now + 72 * 3600) {   // owner 2026-12-11: keep 3 days of guide



                                java.util.ArrayList<Object[]> l = tmp.get(ch);



                                if (l == null) {



                                    l = new java.util.ArrayList<Object[]>();



                                    tmp.put(ch, l);



                                }



                                l.add(new Object[] {Long.valueOf(s0), Long.valueOf(e0), title});



                            }



                            if (tn.equals("programme")) ch = null;
                        }
                    }
                    synchronized (XML) {
                        XML.clear();
                        XML.putAll(tmp);
                    }



                    xmlState = 2;



                } catch (Throwable e) {
                    xmlState = 3;
                    android.util.Log.d("STVEPG", "xmltv failed " + e);
                } finally {
                    try { if (in != null) in.close(); } catch (Throwable ignore) {}
                    try { if (c != null) c.disconnect(); } catch (Throwable ignore) {}
                }
            }
        });
    }

    private static long parseXmltvDate(String s, java.text.SimpleDateFormat dfTz, java.text.SimpleDateFormat dfNoSp, java.text.SimpleDateFormat dfPlain) throws Exception {
        if (s == null) throw new IllegalArgumentException("null date");
        String t = s.trim();
        try { return dfTz.parse(t).getTime() / 1000L; } catch (Throwable ignore) {}
        try { return dfNoSp.parse(t).getTime() / 1000L; } catch (Throwable ignore) {}
        String core = t.length() >= 14 ? t.substring(0, 14) : t;
        return dfPlain.parse(core).getTime() / 1000L;
    }







    private static String fmtEpg(java.util.List<long[]> unused) {



        return "";



    }







    private static long shortEpgTs(JSONObject e, String tsKey, String strKey, long offSec) {
        long v = e.optLong(tsKey, 0L);
        if (v > 100000000000L) v /= 1000L;
        if (v <= 0L) {
            String sv = e.optString(strKey, "");
            if (sv != null && sv.length() >= 19) {
                try {
                    java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US);
                    df.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    v = df.parse(sv.substring(0, 19)).getTime() / 1000L;
                } catch (Throwable ignore) {}
            }
        }
        return v > 0L ? v + offSec : 0L;
    }

    static void epg(final String streamId, final Cb cb) {



        EPG_POOL.execute(new Runnable() {



            @Override public void run() {



                try {



                    java.text.SimpleDateFormat tf = new java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US);



                    long now = System.currentTimeMillis() / 1000L;



                    StringBuilder sb = new StringBuilder();



                    try {



                        String raw = api("get_short_epg", "&stream_id=" + URLEncoder.encode(streamId, "UTF-8") + "&limit=6");



                        JSONObject o = new JSONObject(raw);



                        JSONArray a = o.optJSONArray("epg_listings");



                        if (a != null && a.length() > 0) {



                            int cur = -1;
                            boolean matchedNow = false;
                            long bestDur = Long.MAX_VALUE;
                            long offSec = epgOffsetHours * 3600L;


                            for (int i = 0; i < a.length(); i++) {



                                JSONObject e = a.getJSONObject(i);



                                long s0 = shortEpgTs(e, "start_timestamp", "start", offSec);
                                long e0 = shortEpgTs(e, "stop_timestamp", "end", offSec);
                                long dur = e0 - s0;
                                // Skip dummy multi-day EPG blocks (>18h) and pick tightest active window for accurate progress
                                if (s0 > 0L && dur > 0L && dur <= 18L * 3600L && s0 <= now && now < e0 && dur < bestDur) {
                                    bestDur = dur;
                                    cur = i;
                                    matchedNow = true;
                                }



                            }



                            if (matchedNow) {
                                for (int i = cur; i < a.length() && i < cur + 2; i++) {



                                    JSONObject e = a.getJSONObject(i);



                                    String ti = e.optString("title");



                                    try {
                                        if (ti != null && ti.length() >= 4 && ti.length() % 4 == 0 && ti.matches("^[A-Za-z0-9+/=\\r\\n]+$")) {
                                            String dec = new String(android.util.Base64.decode(ti, android.util.Base64.DEFAULT), "UTF-8");
                                            if (dec.indexOf('\uFFFD') < 0 && !dec.matches(".*[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F].*")) ti = dec;
                                        }
                                    } catch (Throwable ignore) {
                                    }



                                    long s0 = shortEpgTs(e, "start_timestamp", "start", offSec);
                                    long e0 = shortEpgTs(e, "stop_timestamp", "end", offSec);
                                    if (s0 <= 0L || e0 <= s0 || (e0 - s0) > 18L * 3600L) continue;



                                    String when = tf.format(new java.util.Date(s0 * 1000L)) + " - " + tf.format(new java.util.Date(e0 * 1000L));
                                    boolean isNow = (i == cur);



                                    if (sb.length() > 0) sb.append("\n");



                                    sb.append(isNow ? "NOW" : "NEXT").append("|").append(ti.replace('|', ' ').replace('\n', ' ')).append("|").append(when).append("|").append(s0).append("|").append(e0);



                                }
                            }



                        }



                    } catch (Throwable ignore) {



                    }



                    if (sb.length() == 0) {                       // the server has no short EPG: use its full XMLTV guide



                        String eid = EPGID.get(streamId);



                        java.util.ArrayList<Object[]> l;



                        synchronized (XML) {



                            l = eid == null || eid.length() == 0 ? null : XML.get(eid);



                        }



                        if (l != null) {



                            java.util.ArrayList<Object[]> sorted = new java.util.ArrayList<Object[]>(l);



                            java.util.Collections.sort(sorted, new java.util.Comparator<Object[]>() {



                                @Override public int compare(Object[] x, Object[] y) {



                                    return ((Long) x[0]).compareTo((Long) y[0]);



                                }



                            });



                            int cur = -1;



                            for (int i = 0; i < sorted.size(); i++) if ((Long) sorted.get(i)[0] <= now && now < (Long) sorted.get(i)[1]) cur = i;



                            if (cur >= 0) {



                                for (int i = cur; i < sorted.size() && i < cur + 2; i++) {



                                    Object[] p = sorted.get(i);



                                    if (sb.length() > 0) sb.append("\n");



                                    sb.append(i == cur ? "NOW" : "NEXT").append("|").append(String.valueOf(p[2]).replace('|', ' ').replace('\n', ' ')).append("|")



                                            .append(tf.format(new java.util.Date((Long) p[0] * 1000L))).append(" - ").append(tf.format(new java.util.Date((Long) p[1] * 1000L))).append("|").append((Long) p[0]).append("|").append((Long) p[1]);



                                }



                            }



                        }



                    }



                    if (sb.length() == 0) {



                        post(cb, false, "");



                        return;



                    }



                    post(cb, true, sb.toString());



                } catch (Throwable e) {



                    post(cb, false, "");



                }



            }



        });



    }







    // ---------------------------------------------------------------------- favourites



    static boolean isFav(String url) {



        for (String f : FAVS) { String[] p = f.split("\t", -1); if (p.length > 1 && p[1].equals(url)) return true; }



        return false;



    }







    static boolean toggleFav(Context c, String[] it) {



        if (it == null || it.length < 3) return false;



        String name = it[1] != null ? it[1].replace('\t', ' ') : "";



        String url = it[2] != null ? it[2] : "";



        String logo = it.length > 3 && it[3] != null ? it[3] : "";



        String id = it.length > 6 && it[6] != null ? it[6] : "";



        String origCat = (it[0] != null && !"Fav".equals(it[0]) && !"Favourites".equals(it[0]) && !"Recent".equals(it[0])) ? it[0].replace('\t', ' ').replace('\n', ' ') : "";
        if (origCat.isEmpty()) origCat = findCatalogCatByUrl(url, name);

        for (int i = 0; i < FAVS.size(); i++) {



            String[] parts = FAVS.get(i).split("\t", -1);



            if (parts.length >= 2 && parts[1].equals(url)) {



                FAVS.remove(i);



                save(c);



                return false;



            }



        }



        FAVS.add(name + "\t" + url + "\t" + logo + "\t" + id + "\t" + origCat);



        save(c);



        return true;



    }







    // ---------------------------------------------------------------------- Hierarchical 3-tier Catalog & Counts



    public static final String[] COUNTRIES = {

        "All Countries", "India", "Pakistan", "United Kingdom", "United States", "Canada", "Australia", "New Zealand",

        "Arab World", "UAE", "Saudi Arabia", "Qatar", "Kuwait", "Oman", "Iraq", "Syria", "Lebanon", "Iran", "Israel",

        "Egypt", "Morocco", "Algeria", "Caribbean",

        "Germany", "France", "Italy", "Portugal", "Netherlands", "Austria", "Denmark", "Norway", "Sweden", "Finland",

        "Poland", "Czech Republic", "Romania", "Bulgaria", "Greece", "Albania", "Ex-Yugoslavia", "Turkey", "Russia",

        "Brazil", "Mexico", "Nepal", "Sri Lanka", "Afghanistan", "Indonesia", "Philippines",

        "International", "Adult / 18+"

    };



    public static final String[] LANGUAGES_ALL = {

        "All Languages", "Hindi", "Punjabi", "English", "Tamil", "Telugu", "Malayalam", "Kannada", "Bengali", "Marathi",

        "Gujarati", "Bhojpuri", "Odia", "Assamese", "Urdu", "Arabic", "Persian", "Hebrew", "Turkish", "Russian",

        "German", "French", "Italian", "Spanish", "Portuguese", "Dutch", "Danish", "Norwegian", "Swedish", "Finnish",

        "Polish", "Czech", "Romanian", "Bulgarian", "Greek", "Albanian", "Balkan", "Nepali", "Sinhala", "Pashto / Dari",

        "Indonesian", "Filipino", "Other"

    };



    public static final String G_ENT = "Entertainment & Serials", G_MOV = "Movies & Cinema", G_NEWS = "News & Current Affairs",

        G_SPORT = "Sports & Live Events", G_MUSIC = "Music & Beats", G_DEVO = "Devotional & Religious",

        G_KIDS = "Kids & Animation", G_DOC = "Documentary & Nature", G_4K = "4K UHD & HD",
        G_UHD = "4K", G_2K = "2K / FHD", G_HD = "HD",
        G_GEN = "General & Infotainment",

        G_ADULT = "Adult & 18+";



    public static final String[] GENRES_ALL = {

        "All Categories", G_UHD, G_2K, G_HD, G_SPORT, G_ENT, G_MOV, G_MUSIC, G_KIDS, G_NEWS, G_DOC, G_DEVO, G_4K, G_GEN, G_ADULT

    };



    // ---- taxonomy: every channel group is named "REGION | SUB", so country / language / genre come from the group, not from guessing on channel names

    private static final java.util.Map<String, String[]> PLACE = new java.util.HashMap<String, String[]>();

    private static final java.util.Map<String, String> INLANG = new java.util.HashMap<String, String>();

    private static final java.util.Map<String, String[]> CAT_CLASS = new java.util.concurrent.ConcurrentHashMap<String, String[]>();

    private static final String[] NONE = new String[0];



    private static void place(String key, String country, String lang) {

        PLACE.put(key, new String[] {country, lang});

    }



    static {

        place("DENMARK", "Denmark", "Danish"); place("NORWAY", "Norway", "Norwegian"); place("FINLAND", "Finland", "Finnish");

        place("SWEDEN", "Sweden", "Swedish"); place("GERMANY", "Germany", "German"); place("FRANCE", "France", "French");

        place("ITALY", "Italy", "Italian"); place("PORTUGAL", "Portugal", "Portuguese"); place("NETHERLANDS", "Netherlands", "Dutch");

        place("AUSTRIA", "Austria", "German"); place("CZECH", "Czech Republic", "Czech"); place("POLAND", "Poland", "Polish");

        place("ROMANIA", "Romania", "Romanian"); place("BULGARIA", "Bulgaria", "Bulgarian"); place("GREEK", "Greece", "Greek");

        place("ALBANIA", "Albania", "Albanian"); place("EX-YU", "Ex-Yugoslavia", "Balkan"); place("TURKEY", "Turkey", "Turkish");

        place("RUSSIA", "Russia", "Russian");

        place("UAE", "UAE", "Arabic"); place("SAUDI ARABIA", "Saudi Arabia", "Arabic"); place("QATAR", "Qatar", "Arabic");

        place("KUWAIT", "Kuwait", "Arabic"); place("OMAN", "Oman", "Arabic"); place("IRAQ", "Iraq", "Arabic");

        place("SYRIA", "Syria", "Arabic"); place("LEBANON", "Lebanon", "Arabic"); place("IRAN", "Iran", "Persian");

        place("ISRAEL", "Israel", "Hebrew");

        place("SRI LANKA", "Sri Lanka", "Sinhala"); place("NEPAL", "Nepal", "Nepali"); place("INDONESIA", "Indonesia", "Indonesian");

        place("PHILIPPINES", "Philippines", "Filipino"); place("AFGHANISTAN", "Afghanistan", "Pashto / Dari");

        place("NEW ZEALAND", "New Zealand", "English"); place("AUSTRALIA", "Australia", "English");

        place("MOROCCO", "Morocco", "Arabic"); place("ALGERIA", "Algeria", "Arabic"); place("EGYPT", "Egypt", "Arabic");

        place("CARIBBEAN", "Caribbean", "English"); place("BRASIL", "Brazil", "Portuguese");

        String[] il = {"HINDI", "PUNJABI", "TAMIL", "TELUGU", "MALAYALAM", "KANNADA", "MARATHI", "GUJARATI", "BENGALI", "ODIA", "ASSAMESE", "BHOJPURI"};

        for (String l : il) INLANG.put(l, l.charAt(0) + l.substring(1).toLowerCase(java.util.Locale.US));

    }



    private static String genreOfSuffix(String s) {

        if (s.contains("NEWS")) return G_NEWS;

        if (s.contains("MOVIES") || s.contains("MOVIE")) return G_MOV;

        if (s.contains("SINGERS") || s.contains("MUSIC") || s.contains("SONGS")) return G_MUSIC;

        if (s.contains("KIDS")) return G_KIDS;

        if (s.contains("DOCUMENTARY")) return G_DOC;

        if (s.contains("SPORT") || s.contains("LIVE EVENT") || s.contains("LIVE ONLY") || s.contains("LEAGUE")) return G_SPORT;

        if (s.contains("ENTERTAINMENT") || s.contains("DRAMA") || s.contains("WEB SERIES") || s.contains("ASIAN") || s.contains("GENERAL")) return G_ENT;

        if (s.equals("ACTIVE") || s.equals("SD")) return G_ENT;

        return "";                                      // "TV", "24/7", or a country name: decide per channel

    }



    private static String sportsCountry(String p, String s) {

        if (p.equals("NFL") || p.equals("MLB") || p.equals("NBA")) return "United States";

        if (p.equals("EPL")) return "United Kingdom";

        if (s.contains("UK") || s.contains("SKY")) return "United Kingdom";

        if (s.contains("INDIA") || s.contains("CRICKET")) return "India";

        if (s.contains("AUSTRALIA") || s.contains("STAN")) return "Australia";

        if (s.contains("ARABIC") || s.contains("BEIN")) return "Arab World";

        if (s.contains("TSN") || s.contains("SN+") || s.contains("CBC") || s.contains("TC +")) return "Canada";

        if (s.contains("MX")) return "Mexico";

        if (s.contains("ESPN") || s.contains("MLS") || s.contains("MILB") || s.contains("WNBA") || s.contains("UFC") || s.contains("PEACOCK")

                || s.contains("PARAMOUNT") || s.equals("MAX") || s.contains("FLSP") || s.contains("FANATIZ") || s.contains("TRILLER")

                || s.contains("VICTORY") || s.contains("TDMAX") || s.contains("PDC") || s.contains("TTV") || s.contains("K+")) return "United States";

        return "International";

    }



    /** {country, language, genre} of a group; genre may be "" when it has to be read from the channel name. */

    private static String[] classCat(String cat) {

        String u = cat.toUpperCase(java.util.Locale.US).trim();

        if (u.startsWith("FOR ADULT")) return new String[] {"Adult / 18+", "Other", G_ADULT};

        int bar = u.indexOf('|');

        String p = bar < 0 ? u : u.substring(0, bar).trim();

        String s = bar < 0 ? "" : u.substring(bar + 1).trim();

        if (u.startsWith("BIGG BOSS")) return new String[] {"India", "Hindi", G_ENT};

        if (u.startsWith("ENGLISH MOVIES")) return new String[] {"International", "English", G_MOV};

        if (p.equals("REAL 4K")) return new String[] {"International", "English", G_4K};

        if (p.equals("PPV")) return new String[] {"International", "English", G_SPORT};

        if (p.equals("OTHER")) return new String[] {"International", "English", ""};

        if (p.equals("ENGLISH")) return new String[] {"International", "English", genreOfSuffix(s)};

        if (p.equals("RELIGIOUS")) return new String[] {"International", s.equals("ISLAMIC") ? "Arabic" : "English", G_DEVO};

        if (INLANG.containsKey(p)) return new String[] {"India", INLANG.get(p), genreOfSuffix(s)};

        if (p.equals("INDIA")) return new String[] {"India", s.contains("ENGLISH") ? "English" : "Hindi", genreOfSuffix(s)};

        if (p.equals("PAKISTAN") || p.equals("PAKISTANI")) return new String[] {"Pakistan", "Urdu", genreOfSuffix(s)};

        if (p.equals("UK")) return new String[] {"United Kingdom", "English", genreOfSuffix(s)};

        if (p.equals("USA")) return new String[] {"United States", "English", genreOfSuffix(s)};

        if (p.equals("CANADA")) return new String[] {"Canada", "English", genreOfSuffix(s)};

        if (p.equals("SPORTS") || p.equals("EPL") || p.equals("NFL") || p.equals("MLB") || p.equals("NBA")) {

            String co = sportsCountry(p, s);

            return new String[] {co, co.equals("Arab World") ? "Arabic" : co.equals("Mexico") ? "Spanish" : co.equals("India") ? "Hindi" : "English", G_SPORT};

        }

        if (p.equals("EUROPE") || p.equals("ASIA") || p.equals("AFRICA") || p.equals("SOUTH AMERICA") || p.equals("MIDDLE EAST")) {

            String[] pl = PLACE.get(s);

            if (pl != null) return new String[] {pl[0], pl[1], ""};

            if (p.equals("MIDDLE EAST")) return new String[] {"Arab World", "Arabic", genreOfSuffix(s)};

        }

        return null;

    }



    private static String padWords(String n) {

        StringBuilder sb = new StringBuilder(" ");

        boolean sp = true;

        for (int i = 0; i < n.length(); i++) {

            char ch = Character.toLowerCase(n.charAt(i));

            if (Character.isLetterOrDigit(ch)) {

                sb.append(ch);

                sp = false;

            } else if (!sp) {

                sb.append(' ');

                sp = true;

            }

        }

        if (!sp) sb.append(' ');

        return sb.toString();

    }



    private static final java.util.Map<String, String> PADW = new java.util.concurrent.ConcurrentHashMap<String, String>(512);
    private static final java.util.Map<String, String> GENRE_CACHE = new java.util.concurrent.ConcurrentHashMap<String, String>(16384);

    private static boolean has(String t, String... w) {
        for (String x : w) {
            String p = PADW.get(x);
            if (p == null) { p = " " + x + " "; PADW.put(x, p); }
            if (t.contains(p)) return true;
        }
        return false;
    }



    static String genreOf(String name) { return genreOfName(name); }

    private static String genreOfName(String name) {
        if (name == null) return genreOfNameRaw(null);
        String g = GENRE_CACHE.get(name);
        if (g == null) { g = genreOfNameRaw(name); GENRE_CACHE.put(name, g); }
        return g;
    }

    private static String genreOfNameRaw(String name) {

        String t = padWords(name == null ? "" : name);

        if (has(t, "news", "samachar", "khabar", "aaj tak", "ndtv", "abp", "cnn", "cnbc", "al jazeera", "bloomberg", "tv9", "republic", "nachrichten", "haber", "noticias", "actualites")) return G_NEWS;

        if (has(t, "sport", "sports", "cricket", "football", "espn", "soccer", "tennis", "golf", "nba", "nfl", "ufc", "wwe", "f1", "bein", "futbol", "deportes", "eurosport")) return G_SPORT;

        if (has(t, "kids", "kid", "cartoon", "cartoons", "nick", "nickelodeon", "pogo", "disney", "junior", "baby", "toons", "anime", "animation")) return G_KIDS;

        if (has(t, "movie", "movies", "cinema", "film", "films", "cine", "kino", "hbo", "action", "thriller", "horror")) return G_MOV;

        if (has(t, "music", "mtv", "songs", "hits", "fm", "vevo", "9xm", "melody", "muzik", "musik")) return G_MUSIC;

        if (has(t, "documentary", "discovery", "nat geo", "geographic", "history", "animal planet", "science", "nature", "docu")) return G_DOC;

        if (has(t, "bhakti", "devotional", "gurbani", "aastha", "sanskar", "quran", "islam", "church", "christian", "darshan", "sadhna", "bible")) return G_DEVO;

        if (has(t, "4k", "uhd")) return G_4K;

        if (has(t, "zee", "star plus", "colors", "sony", "sab", "dangal", "life ok", "sun tv", "vijay", "serial", "drama", "entertainment")) return G_ENT;

        return G_GEN;

    }



    /** {country, language, genre} for a channel, or null when the group name is not one of the known "REGION | SUB" groups. */

    static String[] classify(String cat, String name) {

        if (cat == null) return null;

        String[] b = CAT_CLASS.get(cat);

        if (b == null) {

            b = classCat(cat);

            if (b == null) b = NONE;

            CAT_CLASS.put(cat, b);

        }

        if (b.length == 0) return null;

        return new String[] {b[0], b[1], b[2].length() == 0 ? genreOfName(name) : b[2]};

    }



    private static final java.util.Set<String> KEEP_LANG = new java.util.HashSet<String>(java.util.Arrays.asList(
            "Hindi", "Urdu", "English", "Punjabi", "Tamil", "Telugu", "Malayalam", "Kannada", "Marathi", "Gujarati", "Bengali", "Odia", "Assamese", "Bhojpuri"));
    private static final java.util.Set<String> KEEP_COUNTRY = new java.util.HashSet<String>(java.util.Arrays.asList(
            "India", "Pakistan", "United Kingdom", "United States", "Canada", "Australia", "New Zealand", "Ireland", "Caribbean"));
    private static final java.util.regex.Pattern FOREIGN_TAG = java.util.regex.Pattern.compile(
            "^\\s*(fr|de|es|it|pt|br|tr|ru|pl|nl|be|ch|at|se|no|dk|fi|gr|ro|bg|hu|cz|sk|rs|hr|si|al|ua|by|kz|kg|uz|az|ge|am|il|ir|iq|sa|ae|eg|ma|dz|tn|lb|sy|jo|kw|qa|bh|om|ye|cn|jp|kr|th|vn|id|ph|mx|co|ve|cl|pe|ec|uy|py|bo|cu|ar|latino|latin|arabic|turkish|german|french|spanish|italian|russian|polish|dutch|portuguese|chinese|korean|japanese|thai|persian|farsi|kurdish|afghan|ex-yu|balkan|scandinavia|nordic)\\s*[:|\\-\\]\\[/]");
    private static final java.util.regex.Pattern FOREIGN_WORD = java.util.regex.Pattern.compile(
            "\\b(arabic|turkish|german|french|spanish|italian|russian|polish|dutch|portuguese|chinese|korean|japanese|thai|persian|farsi|kurdish|afghan|latino|brasil|vietnam|indonesia|malaysia|philippines|balkan|scandinavia|nordic|middle east|africa|europe)\\b");

    /**
     * The owner's rule: keep ONLY Hindi, English, Pakistani (Urdu) and all Indian channels, and what goes with them; the channels that are surely in another language / country are dropped.
     * Careful on purpose: when the language cannot be told (unknown group, plain latin name) the channel is KEPT, so nothing useful is lost.
     */
    static boolean keepForOwner(String name, String cat) {
        if (true) return true;      // owner (13 Nov): ALL channels, every language and country; only adult / porn is blocked (isAdultCh). The old filter below is no longer used.
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String c = cat == null ? "" : cat.toLowerCase(java.util.Locale.US);
        if (ClaudeMode.famousWorldSports(n)) return true;           // the famous world sports (ESPN, Sky, BeIN, ...) always stay
        // owner: ALL sports and ALL news stay (any country), and the streaming-service channels (Netflix, Prime, Hotstar ...) stay; Pakistani / Urdu channels stay (see the lists below)
        try {
            String g0 = genreOfName(name);
            if (G_SPORT.equals(g0) || G_NEWS.equals(g0)) return true;
            String[] k0 = classify(cat, name);
            if (k0 != null && k0.length > 2 && (G_SPORT.equals(k0[2]) || G_NEWS.equals(k0[2]))) return true;
        } catch (Throwable ignoreGenre) {}
        boolean foreignTagged = FOREIGN_TAG.matcher(n).find() || FOREIGN_TAG.matcher(c).find() || FOREIGN_WORD.matcher(c).find();
        if (!foreignTagged && (n.contains("netflix") || n.contains("prime video") || n.contains("amazon") || n.contains("hotstar") || n.contains("disney") || n.contains("hbo") || n.contains("apple tv") || n.contains("zee5") || n.contains("sonyliv") || n.contains("jiocinema") || n.contains("voot") || n.contains("mx player") || n.contains("alt balaji") || n.contains("altbalaji") || n.contains("hulu") || n.contains("paramount") || n.contains("peacock") || n.contains("discovery+") || n.contains("lionsgate")
                || c.contains("netflix") || c.contains("prime") || c.contains("hotstar") || c.contains("disney") || c.contains("hbo") || c.contains("apple") || c.contains("zee5") || c.contains("sonyliv") || c.contains("hulu") || c.contains("paramount") || c.contains("peacock")
                || n.contains("urdu") || n.startsWith("pk:") || n.startsWith("pk |") || c.contains("pakistan") || c.contains("urdu"))) return true;
        try {
            String[] k = classify(cat, name);
            if (k != null && k.length >= 2) return KEEP_LANG.contains(k[1]) || KEEP_COUNTRY.contains(k[0]);
        } catch (Throwable ignore) {}
        // unknown group: judge from the name / group words
        if (n.startsWith("in:") || n.startsWith("in |") || n.startsWith("ind:") || n.startsWith("pk:") || n.startsWith("pk |") || n.startsWith("uk:") || n.startsWith("us:") || n.startsWith("en:")
                || n.contains("hindi") || n.contains("urdu") || n.contains("english") || n.contains("bollywood") || n.contains("pakistan") || n.contains("india")
                || c.contains("hindi") || c.contains("urdu") || c.contains("english") || c.contains("india") || c.contains("pakistan") || c.contains("bollywood")) return true;
        for (int i = 0; i < n.length(); ) {
            int cp = n.codePointAt(i);
            i += Character.charCount(cp);
            if (cp < 0x0370) continue;                               // latin: kept (devanagari / other Indian scripts / arabic-urdu are not in the foreign list below, so they are kept too)
            Character.UnicodeScript us = Character.UnicodeScript.of(cp);
            if (us == Character.UnicodeScript.HAN || us == Character.UnicodeScript.HIRAGANA || us == Character.UnicodeScript.KATAKANA || us == Character.UnicodeScript.HANGUL
                    || us == Character.UnicodeScript.CYRILLIC || us == Character.UnicodeScript.THAI || us == Character.UnicodeScript.HEBREW || us == Character.UnicodeScript.GREEK
                    || us == Character.UnicodeScript.ARMENIAN || us == Character.UnicodeScript.GEORGIAN || us == Character.UnicodeScript.ETHIOPIC || us == Character.UnicodeScript.KHMER
                    || us == Character.UnicodeScript.LAO || us == Character.UnicodeScript.MYANMAR || us == Character.UnicodeScript.TIBETAN) return false;
        }
        if (FOREIGN_TAG.matcher(n).find() || FOREIGN_TAG.matcher(c).find() || FOREIGN_WORD.matcher(c).find()) return false;
        return true;
    }

    public static List<String[]> peekMasterList(int t) {
        List<String[]> list = TAB_ITEMS_CACHE.get(t + "_");
        if ((list == null || list.isEmpty()) && tab == t && items != null && !items.isEmpty()) {
            list = items;
        }
        return list != null ? list : java.util.Collections.<String[]>emptyList();
    }

    public static List<String[]> getMasterList(Context c, int t) {
        List<String[]> list = TAB_ITEMS_CACHE.get(t + "_");
        if (list == null || list.isEmpty()) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                warmAllTabsAsync(c);
                return (tab == t && items != null && !items.isEmpty()) ? items : java.util.Collections.<String[]>emptyList();
            }
            list = loadTabDisk(c, t);
            if (list != null && !list.isEmpty()) {
                TAB_ITEMS_CACHE.put(t + "_", list);
            }
        }
        if ((list == null || list.isEmpty()) && tab == t) {
            list = items;
        }
        return list != null ? list : java.util.Collections.<String[]>emptyList();
    }







    private static int cachedCountsTab = -1;

    public static List<String[]> getLiveChannels(Context c) {

        int wantTab = (tab == MOVIES || tab == SERIES) ? tab : LIVE;
        if (cachedCountsTab != wantTab) {
            cachedCountsTab = wantTab;
            clearFilterCountsCache();
        }
        return getMasterList(c, wantTab);

    }







    private static java.util.Map<String, Integer> cachedCountryCounts = null;



    private static final java.util.Map<String, java.util.Map<String, Integer>> cachedLangCounts = new java.util.HashMap<String, java.util.Map<String, Integer>>();



    private static final java.util.Map<String, java.util.Map<String, Integer>> cachedGenreCounts = new java.util.HashMap<String, java.util.Map<String, Integer>>();







    public static synchronized void clearFilterCountsCache() {



        cachedCountryCounts = null;



        cachedLangCounts.clear();



        cachedGenreCounts.clear();



    }







    public static synchronized java.util.Map<String, Integer> getCountryCounts(Context c) {



        if (cachedCountryCounts != null) return cachedCountryCounts;



        List<String[]> list = getLiveChannels(c);



        java.util.Map<String, Integer> counts = new java.util.HashMap<String, Integer>();



        for (String country : COUNTRIES) {



            counts.put(country, 0);



        }



        if (list == null || list.isEmpty()) {
            return counts;
        }







        counts.put("All Countries", list.size());



        for (String[] it : list) {



            if (it == null || it.length < 2) continue;



            String cat = it[0];



            String name = it[1];



            for (int i = 1; i < COUNTRIES.length; i++) {



                String co = COUNTRIES[i];



                if (ClaudeMode.matchesCountry(cat, name, co)) {



                    counts.put(co, counts.get(co) + 1);



                }



            }



        }



        cachedCountryCounts = counts;



        return counts;



    }







    public static synchronized java.util.Map<String, Integer> getLangCounts(Context c, String country) {



        String key = country == null ? "" : country.trim();



        if (cachedLangCounts.containsKey(key)) return cachedLangCounts.get(key);



        List<String[]> list = getLiveChannels(c);



        java.util.Map<String, Integer> counts = new java.util.HashMap<String, Integer>();



        for (String lang : LANGUAGES_ALL) {



            counts.put(lang, 0);



        }



        if (list == null || list.isEmpty()) {
            return counts;
        }







        boolean filterCo = key.length() > 0 && !"All Countries".equalsIgnoreCase(key) && !"All".equalsIgnoreCase(key);



        int total = 0;



        for (String[] it : list) {



            if (it == null || it.length < 2) continue;



            String cat = it[0];



            String name = it[1];



            if (filterCo && !ClaudeMode.matchesCountry(cat, name, key)) continue;



            total++;



            for (int i = 1; i < LANGUAGES_ALL.length; i++) {



                String lg = LANGUAGES_ALL[i];



                if (ClaudeMode.matchesLanguage(cat, name, lg)) {



                    counts.put(lg, counts.get(lg) + 1);



                }



            }



        }



        counts.put("All Languages", total);



        cachedLangCounts.put(key, counts);



        return counts;



    }







    public static synchronized java.util.Map<String, Integer> getGenreCounts(Context c, String country, String lang) {



        String kCo = country == null ? "" : country.trim();



        String kLg = lang == null ? "" : lang.trim();



        String key = kCo + "|" + kLg;



        if (cachedGenreCounts.containsKey(key)) return cachedGenreCounts.get(key);



        List<String[]> list = getLiveChannels(c);



        java.util.Map<String, Integer> counts = new java.util.HashMap<String, Integer>();



        for (String genre : GENRES_ALL) {



            counts.put(genre, 0);



        }



        if (list == null || list.isEmpty()) {
            return counts;
        }







        boolean filterCo = kCo.length() > 0 && !"All Countries".equalsIgnoreCase(kCo) && !"All".equalsIgnoreCase(kCo);



        boolean filterLg = kLg.length() > 0 && !"All Languages".equalsIgnoreCase(kLg) && !"All".equalsIgnoreCase(kLg);



        int total = 0;



        for (String[] it : list) {



            if (it == null || it.length < 2) continue;



            String cat = it[0];



            String name = it[1];



            if (filterCo && !ClaudeMode.matchesCountry(cat, name, kCo)) continue;



            if (filterLg && !ClaudeMode.matchesLanguage(cat, name, kLg)) continue;



            total++;



            for (int i = 1; i < GENRES_ALL.length; i++) {



                String gn = GENRES_ALL[i];



                if (ClaudeMode.matchesGenre(cat, name, gn)) {



                    counts.put(gn, counts.get(gn) + 1);



                }



            }



        }



        counts.put("All Categories", total);



        cachedGenreCounts.put(key, counts);



        return counts;



    }







    public static int countByCountry(Context c, String country) {



        if (country == null || country.length() == 0 || "All Countries".equalsIgnoreCase(country) || "All".equalsIgnoreCase(country)) {



            java.util.Map<String, Integer> map = getCountryCounts(c);



            return map.containsKey("All Countries") ? map.get("All Countries") : 0;



        }



        java.util.Map<String, Integer> map = getCountryCounts(c);



        return map.containsKey(country) ? map.get(country) : 0;



    }







    public static int countByLang(Context c, String lang) {



        java.util.Map<String, Integer> map = getLangCounts(c, filterCountry);



        if (lang == null || lang.length() == 0 || "All Languages".equalsIgnoreCase(lang) || "All".equalsIgnoreCase(lang)) {



            return map.containsKey("All Languages") ? map.get("All Languages") : 0;



        }



        return map.containsKey(lang) ? map.get(lang) : 0;



    }







    public static int countByGenre(Context c, String genre) {



        java.util.Map<String, Integer> map = getGenreCounts(c, filterCountry, filterLang);



        if (genre == null || genre.length() == 0 || "All Categories".equalsIgnoreCase(genre) || "All".equalsIgnoreCase(genre)) {



            return map.containsKey("All Categories") ? map.get("All Categories") : 0;



        }



        return map.containsKey(genre) ? map.get(genre) : 0;



    }







    static List<String[]> parseM3uStream(String urlStr, String targetCid) {



        List<String[]> res = new ArrayList<String[]>();



        if (urlStr == null || urlStr.length() == 0) return res;



        java.io.InputStream in = null;
        java.net.HttpURLConnection conn = null;
        try {
            if (urlStr.startsWith("http://") || urlStr.startsWith("https://")) {
                conn = mk(urlStr);
                trustPanel(conn);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", ClaudeImPlayer.effectiveDefaultUa());
                conn.setRequestProperty("Accept-Encoding", "gzip");
                conn.setRequestProperty("Connection", "keep-alive");
                in = openChecked(conn);
            } else {
                in = new java.io.FileInputStream(urlStr);
            }



            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"), 65536);



            String line;



            String curCat = "General", curName = "", curLogo = "", curTvgId = "", curUa = "", curRef = "", curOrig = "", curCookie = "";

            java.util.Set<String> foundCats = new java.util.LinkedHashSet<String>();

            while ((line = br.readLine()) != null) {

                if (line.length() > 0 && line.charAt(0) == '\ufeff') line = line.substring(1);
                line = line.trim();
                if (line.length() == 0) continue;

                if (line.startsWith("#EXTINF:")) {

                    curCat = "General"; curName = ""; curLogo = ""; curTvgId = ""; curUa = ""; curRef = ""; curOrig = ""; curCookie = "";
                    String curTvgName = "";

                    String v = m3uAttr(line, "tvg-id");
                    if (v.length() > 0) curTvgId = v;

                    v = m3uAttr(line, "tvg-name");
                    if (v.length() > 0) curTvgName = v;

                    v = m3uAttr(line, "tvg-logo");
                    if (v.length() > 0) curLogo = v;

                    v = m3uAttr(line, "group-title");
                    if (v.length() > 0) curCat = v;

                    v = m3uAttr(line, "http-user-agent");
                    if (v.isEmpty()) v = m3uAttr(line, "user-agent");
                    if (v.length() > 0) curUa = v;

                    v = m3uAttr(line, "http-referrer");
                    if (v.isEmpty()) v = m3uAttr(line, "http-referer");
                    if (v.length() > 0) curRef = v;

                    v = m3uAttr(line, "http-origin");
                    if (v.length() > 0) curOrig = v;

                    v = m3uAttr(line, "http-cookie");
                    if (v.length() > 0) curCookie = v;

                    int qLast = Math.max(line.lastIndexOf('\"'), line.lastIndexOf('\''));
                    int comma = line.indexOf(",", Math.max(0, qLast));
                    if (comma == -1) comma = line.lastIndexOf(",");
                    if (comma != -1 && comma + 1 < line.length()) {
                        curName = line.substring(comma + 1).trim();
                    }
                    if (curName.isEmpty() && !curTvgName.isEmpty()) curName = curTvgName;
                    if (curName.isEmpty() && !curTvgId.isEmpty()) curName = curTvgId;

                    KNOWN_CATS.add(curCat);
                    if (!isCategoryHidden(curCat) && (isAdultAllowed() || !isAdultContent("", curCat)) && (sessionAdultUnlocked || !LOCKED_CATS.contains(normCat(curCat)))) {
                        foundCats.add(curCat);
                    }

                } else if (line.startsWith("#EXTGRP:")) {
                    String g = line.substring(8).trim();
                    if (g.length() > 0 && "General".equals(curCat)) {
                        curCat = g;
                        KNOWN_CATS.add(curCat);
                        if (!isCategoryHidden(curCat) && (isAdultAllowed() || !isAdultContent("", curCat)) && (sessionAdultUnlocked || !LOCKED_CATS.contains(normCat(curCat)))) {
                            foundCats.add(curCat);
                        }
                    }
                } else if (line.startsWith("#EXTVLCOPT:")) {
                    String opt = line.substring(11).trim();
                    int eq = opt.indexOf('=');
                    if (eq > 0) {
                        String k = opt.substring(0, eq).trim().toLowerCase(java.util.Locale.US);
                        String val = opt.substring(eq + 1).trim();
                        if (val.length() > 0) {
                            if ("http-user-agent".equals(k)) curUa = val;
                            else if ("http-referrer".equals(k) || "http-referer".equals(k)) curRef = val;
                            else if ("http-origin".equals(k)) curOrig = val;
                            else if ("http-cookie".equals(k)) curCookie = val;
                        }
                    }
                } else if (line.startsWith("#EXTHTTP:")) {
                    String rawJson = line.substring(9).trim();
                    if (rawJson.startsWith("{")) {
                        try {
                            JSONObject hj = new JSONObject(rawJson);
                            java.util.Iterator<String> keys = hj.keys();
                            while (keys.hasNext()) {
                                String k = keys.next();
                                String val = hj.optString(k, "").trim();
                                if (val.isEmpty()) continue;
                                if ("user-agent".equalsIgnoreCase(k)) curUa = val;
                                else if ("referer".equalsIgnoreCase(k) || "referrer".equalsIgnoreCase(k)) curRef = val;
                                else if ("origin".equalsIgnoreCase(k)) curOrig = val;
                                else if ("cookie".equalsIgnoreCase(k)) curCookie = val;
                            }
                        } catch (Throwable ignoreJson) {}
                    }
                } else if (!line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://") || line.startsWith("rtmp://") || line.startsWith("rtmps://") || line.startsWith("rtsp://") || line.startsWith("mms://"))) {

                    String cleanUrl = line;
                    int pipe = line.indexOf('|');
                    if (pipe > 0) {
                        String tail = line.substring(pipe + 1);
                        cleanUrl = line.substring(0, pipe).trim();
                        for (String kv : tail.split("[&;]")) {
                            int eq = kv.indexOf('=');
                            if (eq > 0) {
                                String k = kv.substring(0, eq).trim().toLowerCase(java.util.Locale.US);
                                String val = decodeM3uPct(kv.substring(eq + 1).trim());
                                if (val.length() > 0) {
                                    if (k.equals("user-agent")) curUa = val;
                                    else if (k.equals("referer") || k.equals("referrer")) curRef = val;
                                    else if (k.equals("origin")) curOrig = val;
                                    else if (k.equals("cookie")) curCookie = val;
                                }
                            }
                        }
                    }

                    if (curName.isEmpty()) curName = "Channel " + (res.size() + 1);

                    if (!isItemBlocked(curName, curCat) && (targetCid == null || targetCid.isEmpty() || targetCid.equalsIgnoreCase(curCat))) {
                        StringBuilder hdrSb = new StringBuilder();
                        if (curUa.length() > 0) hdrSb.append("User-Agent=").append(curUa);
                        if (curRef.length() > 0) {
                            if (hdrSb.length() > 0) hdrSb.append('\n');
                            hdrSb.append("Referer=").append(curRef);
                        }
                        if (curOrig.length() > 0) {
                            if (hdrSb.length() > 0) hdrSb.append('\n');
                            hdrSb.append("Origin=").append(curOrig);
                        }
                        if (curCookie.length() > 0) {
                            if (hdrSb.length() > 0) hdrSb.append('\n');
                            hdrSb.append("Cookie=").append(curCookie);
                        }
                        String sid = curTvgId.length() > 0 ? curTvgId : String.valueOf(res.size());
                        if (curTvgId.length() > 0) EPGID.put(sid, curTvgId);
                        boolean isRadio = RADIO_RX.matcher(curCat).matches();
                        if (isRadio) {
                            String normRadio = ClaudeMode.normalizeRadioUrl(cleanUrl);
                            if (normRadio == null) { curUa = ""; curRef = ""; curOrig = ""; curCookie = ""; continue; }
                            cleanUrl = normRadio;
                        }
                        res.add(new String[] {curCat, curName, cleanUrl, curLogo, isRadio ? "Radio" : "Live", hdrSb.toString(), sid, curTvgId});
                    }
                    curUa = ""; curRef = ""; curOrig = ""; curCookie = "";

                }

            }

                if (cats.isEmpty()) {
                    cats.add(new String[] {"", "All (" + res.size() + ")"});
                    for (String c : foundCats) {
                        cats.add(new String[] {c, c});
                    }
                }
        } catch (Throwable e) {
            e.printStackTrace();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignore) {}
            try { if (conn != null) conn.disconnect(); } catch (Throwable ignore) {}
        }



        return res;
    }

    private static String m3uAttr(String line, String key) {
        if (line == null || key == null) return "";
        String[] quotes = {"=\"", "='"};
        for (int i = 0; i < quotes.length; i++) {
            String tok = key + quotes[i];
            int idx = line.indexOf(tok);
            if (idx < 0) idx = line.toLowerCase(java.util.Locale.US).indexOf(tok);
            if (idx >= 0) {
                char q = quotes[i].charAt(1);
                int start = idx + tok.length();
                int end = line.indexOf(q, start);
                if (end > start) return line.substring(start, end).trim();
            }
        }
        return "";
    }

    private static String decodeM3uPct(String s) {
        if (s == null || s.indexOf('%') < 0) return s == null ? "" : s;
        try {
            return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (Throwable t) {
            return s;
        }
    }







}



