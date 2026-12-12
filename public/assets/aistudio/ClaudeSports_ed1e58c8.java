package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Live sports for the Home ticker (free ESPN feeds, no key): India's cricket first and in full (score, who is batting,
 * the bowler, the last ball, the last wicket), then other cricket, football (scores and goals) and the other world sports,
 * with today / tomorrow / date for the matches still to come. Everything is in English.
 */
final class ClaudeSports {
    private ClaudeSports() {}

    static final int CRICKET = 0, FOOTBALL = 1, TENNIS = 2, BASKETBALL = 3, HOCKEY = 4, GOLF = 5, OTHER = 6, AFOOT = 7, BASEBALL = 8, VOLLEY = 9;

    /** One ticker line: the sport (shown as its logo), live or not, and a short line of text. */
    static final class Item {
        final String tag, text;
        final int color, sport;

        Item(String tag, int color, String text) {
            this(CRICKET, tag, color, text);
        }

        Item(int sport, String tag, int color, String text) {
            this.sport = sport;
            this.tag = tag;
            this.color = color;
            this.text = text;
        }
    }

    /** "108/7 (28.4/50 ov, target 299)" -> "108/7 (28.4/50)". */
    private static String shortScore(String sc) {
        if (sc == null) return "";
        return sc.replaceAll(",?\\s*target\\s*\\d+", "").replace(" ov", "").replace("()", "").trim();
    }

    private static String abbr(JSONObject c) {
        String a = c.optString("abbreviation", "");
        if (a.length() == 0 && c.optJSONObject("team") != null) a = c.optJSONObject("team").optString("abbreviation", "");
        return a.length() > 0 ? a : c.optString("displayName", "");
    }

    private static String last(JSONObject who) {
        if (who == null || who.optJSONObject("athlete") == null) return "";
        JSONObject a = who.optJSONObject("athlete");
        String l = a.optString("lastName", "");
        return l.length() > 0 ? l : a.optString("displayName", "");
    }

    private static final int LIVE = 0xffe11d48, RESULT = 0xff0f766e, SOON = 0xff7c3aed, INDIA = 0xfff97316;
    private static volatile List<Item> items = new ArrayList<Item>();
    private static volatile long fetchedAt;
    private static volatile boolean fetching, indiaLive;

    private static final java.util.List<Runnable> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<Runnable>();
    private static volatile android.content.Context appCtx;

    private static void saveCache(List<Item> list) {
        if (appCtx == null || list == null || list.isEmpty()) return;
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (int i = 0; i < Math.min(20, list.size()); i++) {
                Item it = list.get(i);
                org.json.JSONArray row = new org.json.JSONArray();
                row.put(it.sport);
                row.put(it.tag == null ? "" : it.tag);
                row.put(it.color);
                row.put(it.text == null ? "" : it.text);
                arr.put(row);
            }
            appCtx.getSharedPreferences("stv_sports", 0).edit().putString("cache", arr.toString()).apply();
        } catch (Throwable ignore) {}
    }

    private static void loadCache() {
        if (appCtx == null || !items.isEmpty()) return;
        try {
            String raw = appCtx.getSharedPreferences("stv_sports", 0).getString("cache", "");
            if (raw == null || raw.isEmpty()) return;
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            List<Item> restored = new ArrayList<Item>();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONArray row = arr.getJSONArray(i);
                restored.add(new Item(row.getInt(0), row.getString(1), row.getInt(2), row.getString(3)));
            }
            if (!restored.isEmpty()) items = restored;
        } catch (Throwable ignore) {}
    }

    static List<Item> items() {
        loadCache();
        long wait = indiaLive ? 20000L : 60000L;                 // India playing: refresh every 20 seconds
        if (!fetching && SystemClock.elapsedRealtime() - fetchedAt > wait) refresh();
        return items;
    }

    static void ensureLoaded(Runnable onReady) {
        if (onReady != null && !LISTENERS.contains(onReady)) LISTENERS.add(onReady);
        items();
    }

    static void removeListener(Runnable onReady) {
        if (onReady != null) LISTENERS.remove(onReady);
    }

    static boolean isIndiaLive() { return indiaLive; }

    private static String get(String u) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Safari/537.36");
        java.io.InputStream in = null;
        try {
            in = c.getInputStream();
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignore) {}
            c.disconnect();
        }
    }

    private static void refresh() {
        fetching = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    List<Item> india = new ArrayList<Item>(), cricket = new ArrayList<Item>(), football = new ArrayList<Item>(), world = new ArrayList<Item>();
                    boolean live = false;
                    try {
                        live = cricket(india, cricket);
                    } catch (Throwable e) {
                        android.util.Log.w("STVSPORT", "cricket: " + e);
                    }
                    try {
                        football(football);
                    } catch (Throwable e) {
                        android.util.Log.w("STVSPORT", "football: " + e);
                    }
                    try {
                        world(world);
                    } catch (Throwable e) {
                        android.util.Log.w("STVSPORT", "world: " + e);
                    }
                    // India first, and India's live lines come back after every few other lines
                    List<Item> out = new ArrayList<Item>(india);
                    List<Item> rest = new ArrayList<Item>();
                    rest.addAll(cricket);
                    rest.addAll(football);
                    rest.addAll(world);
                    List<Item> indiaLiveLines = new ArrayList<Item>();
                    for (Item it : india) if (it.color == LIVE) indiaLiveLines.add(it);
                    for (int i = 0; i < rest.size(); i++) {
                        out.add(rest.get(i));
                        if (!indiaLiveLines.isEmpty() && i % 4 == 3) out.addAll(indiaLiveLines);
                    }
                    if (!out.isEmpty()) {
                        items = out;
                        saveCache(out);
                        fetchedAt = SystemClock.elapsedRealtime();
                    } else {
                        fetchedAt = SystemClock.elapsedRealtime() - 45000L;      // offline / empty: retry in 15s
                    }
                    indiaLive = live;
                    if (!LISTENERS.isEmpty()) {
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() {
                                for (Runnable r : LISTENERS) { try { r.run(); } catch (Throwable ignore) {} }
                            }
                        });
                    }
                } catch (Throwable e) {
                    android.util.Log.w("STVSPORT", "sports: " + e);
                    fetchedAt = SystemClock.elapsedRealtime() - 45000L;          // try again in 15 s
                } finally {
                    fetching = false;
                }
            }
        }, "STVSports").start();
    }

    // ------------------------------------------------------------------ cricket
    private static boolean isIndia(String team) {
        return team != null && team.startsWith("India");
    }

    /**
     * Which channel shows the match in India: the feed's own broadcast entry when it has one; otherwise only for competitions whose
     * Indian rights are clear (ICC events and the IPL: JioStar = Star Sports / JioHotstar). Unknown: empty, never a guess.
     */
    private static String channel(JSONObject e, JSONObject lg) {
        try {
            JSONArray bc = e.optJSONArray("broadcasts");
            if (bc != null) {
                for (int i = 0; i < bc.length(); i++) {
                    JSONObject b = bc.optJSONObject(i);
                    if (b == null) continue;
                    String n = b.optString("name", b.optString("shortName", ""));
                    if (n.length() == 0 && b.optJSONObject("media") != null) n = b.optJSONObject("media").optString("shortName", "");
                    if (n.length() == 0 && b.optJSONArray("names") != null && b.optJSONArray("names").length() > 0) n = b.optJSONArray("names").optString(0);
                    if (n.length() > 0) return n;
                }
            }
            String b1 = e.optString("broadcast", "");
            if (b1.length() > 0) return b1;
            String lname = (lg == null ? "" : lg.optString("name", "") + " " + lg.optString("abbreviation", "")) + " " + e.optString("title", "") + " " + e.optString("name", "");
            String ln = lname.toLowerCase(java.util.Locale.ROOT);
            if (ln.contains("indian premier league") || ln.contains("ipl")) return "Star Sports / JioHotstar";
            if (ln.contains("icc") || ln.contains("world cup") || ln.contains("champions trophy") || ln.contains("world test championship")) return "Star Sports / JioHotstar";
            // India's away series (rights held by the host board's Indian partner), checked for the current tours:
            // New Zealand (NZC) and South Africa (CSA) -> Sony Sports / SonyLIV. India's home series (BCCI) -> Star Sports / JioHotstar.
            String teams = e.optString("name", "") + " " + e.optString("shortName", "");
            if (teams.contains("India")) {
                if (teams.matches("(?s).*New Zealand v India.*|.*South Africa v India.*")) return "Sony Sports / SonyLIV";
                if (teams.matches("(?s).*India v .*")) return "Star Sports / JioHotstar";
            }
        } catch (Throwable ignore) {
        }
        return "";
    }

    private static String onCh(JSONObject e, JSONObject lg) {
        String c = channel(e, lg);
        return c.length() == 0 ? "" : "  ·  Live on " + c;
    }

    private static boolean cricket(List<Item> india, List<Item> other) throws Exception {
        JSONObject d = new JSONObject(get("https://site.web.api.espn.com/apis/v2/scoreboard/header?sport=cricket&lang=en&region=in"));
        JSONArray lgs = d.getJSONArray("sports").getJSONObject(0).getJSONArray("leagues");
        boolean anyLive = false;
        int otherLive = 0, otherDone = 0, otherSoon = 0;
        for (int l = 0; l < lgs.length(); l++) {
            JSONObject lg = lgs.getJSONObject(l);
            JSONArray ev = lg.optJSONArray("events");
            if (ev == null) continue;
            for (int i = 0; i < ev.length(); i++) {
                JSONObject e = ev.getJSONObject(i);
                JSONArray cs = e.optJSONArray("competitors");
                if (cs == null || cs.length() < 2) continue;
                JSONObject a = cs.getJSONObject(0), b = cs.getJSONObject(1);
                String an = a.optString("displayName"), bn = b.optString("displayName");
                boolean ind = isIndia(an) || isIndia(bn);
                JSONObject fsType = e.optJSONObject("fullStatus") == null ? null : e.getJSONObject("fullStatus").optJSONObject("type");
                String state = fsType == null ? "" : fsType.optString("state");
                String title = e.optString("title", "");
                String sa = shortScore(a.optString("score", "")), sb = shortScore(b.optString("score", ""));
                String aa = abbr(a), ba = abbr(b);
                String match = aa + " v " + ba + (title.length() > 0 ? " · " + title : "");
                if ("in".equals(state)) {
                    String summary = e.optString("summary", "Live");
                    String line = aa + " " + (sa.length() > 0 ? sa : "-") + "  v  " + ba + " " + (sb.length() > 0 ? sb : "-")
                            + ("Live".equals(summary) ? "" : "  ·  " + summary) + onCh(e, lg);
                    if (ind) {
                        anyLive = true;
                        india.add(new Item("LIVE", LIVE, line));
                        try {
                            detail(lg.optString("id"), e.optString("id"), india);
                        } catch (Throwable ignore) {
                        }
                    } else if (otherLive++ < 6) other.add(new Item("LIVE", LIVE, line));
                } else if ("post".equals(state)) {
                    String won = a.optBoolean("winner") ? aa + " won" : b.optBoolean("winner") ? ba + " won" : "Result";
                    String line = aa + " " + sa + "  v  " + ba + " " + sb + "  ·  " + won;
                    if (ind) india.add(new Item("RESULT", RESULT, line));
                    else if (otherDone++ < 4) other.add(new Item("RESULT", RESULT, line));
                } else {
                    String when = when(e.optString("date"));
                    String w2 = cap(when) + " " + time(e.optString("date"));
                    if (ind) india.add(new Item(when, INDIA, match + "  ·  " + w2 + onCh(e, lg)));
                    else if (otherSoon++ < 3) other.add(new Item(when, SOON, match + "  ·  " + w2));
                }
            }
        }
        return anyLive;
    }

    /** Ball by ball for a live India match: batters at the crease, bowler, what needs to happen, last ball and last wicket. */
    private static void detail(String league, String event, List<Item> india) throws Exception {
        if (league.length() == 0 || event.length() == 0) return;
        JSONObject d = new JSONObject(get("https://site.web.api.espn.com/apis/site/v2/sports/cricket/" + league + "/summary?event=" + event));
        JSONObject comp = d.getJSONObject("header").getJSONArray("competitions").getJSONObject(0);
        JSONObject st = comp.optJSONObject("status");
        String need = st == null ? "" : st.optString("summary", "");
        JSONObject cm = comp.optJSONObject("commentaries");
        if (cm == null) {
            if (need.length() > 0) india.add(new Item("INDIA LIVE", LIVE, need));
            return;
        }
        JSONObject last = null, wicket = null;
        long ls = -1, ws = -1;
        JSONArray names = cm.names();
        for (int i = 0; names != null && i < names.length(); i++) {
            JSONObject it = cm.getJSONObject(names.getString(i));
            long sq = it.optLong("sequence", 0);
            if (sq > ls) {
                ls = sq;
                last = it;
            }
            JSONObject dis = it.optJSONObject("dismissal");
            if (dis != null && dis.optBoolean("dismissal") && sq > ws) {
                ws = sq;
                wicket = it;
            }
        }
        if (last != null) {
            String bat = batter(last.optJSONObject("batsman")), other = batter(last.optJSONObject("otherBatsman"));
            if (bat.length() > 0) india.add(new Item("LIVE", LIVE, "Batting: " + bat + "*" + (other.length() > 0 ? ",  " + other : "")));
            JSONObject bw = last.optJSONObject("bowler");
            if (bw != null) india.add(new Item("LIVE", LIVE, "Bowling: " + last(bw) + "  " + bw.optInt("wickets") + "-" + bw.optInt("conceded") + " (" + bw.optString("overs") + ")"));
            JSONObject inn = last.optJSONObject("innings");
            StringBuilder sb = new StringBuilder(need);
            if (inn != null && inn.optDouble("runRate", 0) > 0) sb.append(sb.length() > 0 ? "  ·  " : "").append("RR ").append(inn.optDouble("runRate"));
            if (inn != null && inn.optDouble("requiredRunRate", 0) > 0) sb.append("  ·  RRR ").append(inn.optDouble("requiredRunRate"));
            if (sb.length() > 0) india.add(new Item("LIVE", LIVE, sb.toString()));
            String lb = last.optString("shortText", "");
            if (lb.length() > 0) india.add(new Item("LIVE", LIVE, "Last ball: " + lb));
        } else if (need.length() > 0) {
            india.add(new Item("LIVE", LIVE, need));
        }
        if (wicket != null) {
            JSONObject dis = wicket.optJSONObject("dismissal");
            JSONObject who = dis == null ? null : dis.optJSONObject("batsman");
            String out = last(who);
            String txt = dis == null ? "" : dis.optString("text", "");
            if (txt.length() == 0) txt = wicket.optString("shortText", "");
            india.add(new Item("WICKET", LIVE, "WICKET: " + (out.length() > 0 ? out + " out" : "") + (txt.length() > 0 ? "  ·  " + txt : "")));
        }
    }

    private static String batter(JSONObject b) {
        if (b == null || b.optJSONObject("athlete") == null) return "";
        return last(b) + " " + b.optInt("totalRuns") + "(" + b.optInt("faced") + ")";
    }

    // ------------------------------------------------------------------ football
    private static void football(List<Item> out) throws Exception {
        JSONObject d = new JSONObject(get("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard"));
        JSONArray ev = d.getJSONArray("events");
        int live = 0, done = 0, soon = 0;
        for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.getJSONObject(i);
            JSONObject type = e.getJSONObject("status").getJSONObject("type");
            String state = type.optString("state");
            JSONObject c = e.getJSONArray("competitions").getJSONObject(0);
            JSONArray cs = c.getJSONArray("competitors");
            if (cs.length() < 2) continue;
            JSONObject home = cs.getJSONObject(0), away = cs.getJSONObject(1);
            for (int k = 0; k < cs.length(); k++) if ("home".equals(cs.getJSONObject(k).optString("homeAway"))) home = cs.getJSONObject(k);
            for (int k = 0; k < cs.length(); k++) if ("away".equals(cs.getJSONObject(k).optString("homeAway"))) away = cs.getJSONObject(k);
            String hn = abbr(home), an = abbr(away);
            String league = league(e);
            if ("in".equals(state) && live < 8) {
                live++;
                String goal = lastGoal(c);
                out.add(new Item(FOOTBALL, "LIVE", LIVE, hn + " " + home.optString("score") + " - " + away.optString("score") + " " + an + "  ·  "
                        + type.optString("shortDetail") + (goal.length() > 0 ? "  ·  Goal: " + goal : "")));
            } else if ("post".equals(state) && done < 5) {
                done++;
                out.add(new Item(FOOTBALL, "FT", RESULT, hn + " " + home.optString("score") + " - " + away.optString("score") + " " + an + "  ·  Full time"));
            } else if ("pre".equals(state) && soon < 4) {
                soon++;
                out.add(new Item(FOOTBALL, "SOON", SOON, hn + " v " + an + "  ·  " + cap(when(e.optString("date"))) + " " + time(e.optString("date"))));
            }
        }
    }

    private static String league(JSONObject e) {
        String s = e.optJSONObject("season") == null ? "" : e.optJSONObject("season").optString("slug", "");
        s = s.replaceFirst("^[0-9-]+", "").replace('-', ' ').trim();
        if (s.length() == 0) return "";
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) if (w.length() > 0) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return b.toString().trim();
    }

    private static String lastGoal(JSONObject c) {
        JSONArray det = c.optJSONArray("details");
        if (det == null) return "";
        for (int i = det.length() - 1; i >= 0; i--) {
            JSONObject g = det.optJSONObject(i);
            if (g == null || !g.optBoolean("scoringPlay")) continue;
            JSONArray who = g.optJSONArray("athletesInvolved");
            String name = who != null && who.length() > 0 ? who.optJSONObject(0).optString("shortName", who.optJSONObject(0).optString("displayName")) : "";
            String clk = g.optJSONObject("clock") == null ? "" : g.optJSONObject("clock").optString("displayValue");
            return (name + " " + clk).trim();
        }
        return "";
    }

    // ------------------------------------------------------------------ other world sports
    private static void world(List<Item> out) throws Exception {
        JSONObject d = new JSONObject(get("https://site.web.api.espn.com/apis/v2/scoreboard/header?lang=en&region=in"));
        JSONArray sps = d.getJSONArray("sports");
        for (int s = 0; s < sps.length(); s++) {
            JSONObject sp = sps.getJSONObject(s);
            String slug = sp.optString("slug");
            if ("soccer".equals(slug) || "cricket".equals(slug)) continue;      // already shown above
            String sport = sp.optString("name");
            int kind = "tennis".equals(slug) ? TENNIS : "basketball".equals(slug) ? BASKETBALL : "hockey".equals(slug) ? HOCKEY : "golf".equals(slug) ? GOLF
                    : "football".equals(slug) ? AFOOT : "baseball".equals(slug) ? BASEBALL : "volleyball".equals(slug) ? VOLLEY : OTHER;
            JSONArray lgs = sp.getJSONArray("leagues");
            int n = 0;
            for (int l = 0; l < lgs.length() && n < 3; l++) {
                JSONObject lg = lgs.getJSONObject(l);
                JSONArray ev = lg.optJSONArray("events");
                if (ev == null) continue;
                for (int i = 0; i < ev.length() && n < 3; i++) {
                    JSONObject e = ev.getJSONObject(i);
                    JSONObject type = e.optJSONObject("fullStatus") == null ? null : e.getJSONObject("fullStatus").optJSONObject("type");
                    if (type == null) continue;
                    String state = type.optString("state");
                    JSONArray cs = e.optJSONArray("competitors");
                    if (cs == null || cs.length() == 0) continue;
                    StringBuilder who = new StringBuilder();
                    for (int k = 0; k < Math.min(cs.length(), 3); k++) {
                        JSONObject c = cs.getJSONObject(k);
                        if (k > 0) who.append(cs.length() > 2 ? ", " : "  v  ");
                        String nm = kind == TENNIS || kind == GOLF ? c.optString("displayName") : abbr(c);
                        who.append(nm).append(c.optString("score", "").length() > 0 ? " " + c.optString("score") : "");
                    }
                    String lab = lg.optString("abbreviation", sport);
                    if ("in".equals(state)) out.add(new Item(kind, "LIVE", LIVE, lab + "  ·  " + who + "  ·  " + type.optString("shortDetail")));
                    else if ("post".equals(state)) out.add(new Item(kind, "FT", RESULT, lab + "  ·  " + who + "  ·  Final"));
                    else out.add(new Item(kind, "SOON", SOON, lab + "  ·  " + who + "  ·  " + cap(when(e.optString("date"))) + " " + time(e.optString("date"))));
                    n++;
                }
            }
        }
    }

    // ------------------------------------------------------------------ dates
    private static java.util.Date parse(String iso) {
        if (iso == null || iso.length() < 16) return null;
        String[] fm = {"yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm'Z'"};
        for (String f : fm) {
            try {
                java.text.SimpleDateFormat p = new java.text.SimpleDateFormat(f, java.util.Locale.US);
                p.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                return p.parse(iso);
            } catch (Throwable ignore) {
            }
        }
        return null;
    }

    /** TODAY, TOMORROW or the date, e.g. SAT 31 OCT. */
    private static String when(String iso) {
        java.util.Date d = parse(iso);
        if (d == null) return "SOON";
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
        String t = day.format(new java.util.Date()), x = day.format(d), tm = day.format(new java.util.Date(System.currentTimeMillis() + 86400000L));
        if (x.equals(t)) return "TODAY";
        if (x.equals(tm)) return "TOMORROW";
        return new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH).format(d).toUpperCase(java.util.Locale.ENGLISH);
    }

    /** TODAY -> Today */
    private static String cap(String s) {
        if (s == null || s.length() < 2) return s == null ? "" : s;
        return s.charAt(0) + s.substring(1).toLowerCase(java.util.Locale.ENGLISH);
    }

    private static String time(String iso) {
        java.util.Date d = parse(iso);
        return d == null ? "" : new java.text.SimpleDateFormat("h:mm a", java.util.Locale.ENGLISH).format(d);
    }

    // ------------------------------------------------------------------ the Home pill
    /** Glossy pill like a TV score strip: the sport's 3D logo on the left, the line next to it; a soft flash brings each new line. */
    static final class Ticker extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int idx;
        private long shownAt = SystemClock.uptimeMillis();
        private static final long HOLD = 4200, FLASH = 800;

        Ticker(Context c) {
            super(c);
            if (appCtx == null && c != null) appCtx = c.getApplicationContext();
            setClickable(false);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            setBackground(new ClaudeDomeDrawable(0xd60d1424, 0xcc162036, false, h * 0.24f));      // crisp dark frosted obsidian glass
            buildCache(w, h);
        }

        // ---- per-size draw cache so onDraw allocates nothing per frame
        private RectF cBox, cGloss;
        private LinearGradient cBg, cGlossG, cFlash;
        private final android.graphics.Matrix cFlashM = new android.graphics.Matrix();
        private final android.graphics.Path cClip = new android.graphics.Path();
        private float cw = -1, ch = -1;
        private final Typeface cFace = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        private final java.util.HashMap<String, Object[]> fitCache = new java.util.HashMap<String, Object[]>();
        private Item cLoading;
        private final Paint.FontMetrics cFm = new Paint.FontMetrics();
        // ball cache (rebuilt only when sport/size/position changes)
        private int bSport = -1, bD = -1;
        private float bCx, bCy, bR;
        private android.graphics.Bitmap bSk, bWn;
        private Canvas bWc;
        private float[] bV;
        private final android.graphics.Path bClip = new android.graphics.Path();
        private final RectF bOval = new RectF();
        private android.graphics.RadialGradient bShade, bGloss;

        private void buildCache(float w, float h) {
            if (w <= 0 || h <= 0 || (w == cw && h == ch)) return;
            cw = w;
            ch = h;
            float r = h * 0.22f;
            cBox = new RectF(1, 1, w - 1, h - 1);
            cGloss = new RectF(3, 3, w - 3, h * 0.5f);
            cBg = new LinearGradient(0, 0, w, 0, new int[] {0xd60d1424, 0xcc162036, 0xcc1e293b, 0xd60d1424}, new float[] {0f, 0.35f, 0.70f, 1f}, Shader.TileMode.CLAMP);
            cGlossG = new LinearGradient(0, 0, 0, h, 0x44ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
            cFlash = new LinearGradient(-h, 0, h, 0, new int[] {0x00ffffff, 0x50ffffff, 0x00ffffff}, null, Shader.TileMode.CLAMP);
            cClip.reset();
            cClip.addRoundRect(cBox, r, r, android.graphics.Path.Direction.CW);
            fitCache.clear();
        }

        /** fit() with its result (lines and text size) remembered per text for the current size. */
        private String[] fitCached(String text, float room, float h) {
            Object[] e = fitCache.get(text);
            if (e != null) {
                p.setTextSize((Float) e[1]);
                return (String[]) e[0];
            }
            String[] ln = fit(text.toUpperCase(java.util.Locale.ENGLISH), room, h);
            if (fitCache.size() > 64) fitCache.clear();
            fitCache.put(text, new Object[] {ln, p.getTextSize()});
            return ln;
        }

        /** Small 3D ball for each sport. */
        private void logo(Canvas cv, int sport, float cx, float cy, float R, boolean live, long t) {
            int base = sport == CRICKET ? 0xffc8102e : sport == FOOTBALL ? 0xfff4f4f4 : sport == TENNIS ? 0xffd4e83a
                    : sport == BASKETBALL ? 0xfff07c1e : sport == HOCKEY ? 0xff202020 : sport == GOLF ? 0xfffafafa : sport == BASEBALL ? 0xfffafafa : sport == VOLLEY ? 0xfff5d742 : 0xffd9a521;
            if (sport == CRICKET) {                                                   // the real thing: wickets, bat and ball on the pitch
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xff2e9d4a);                                                   // the pitch
                cv.drawRoundRect(new RectF(cx - R * 1.0f, cy + R * 0.66f, cx + R * 1.0f, cy + R * 1.0f), R * 0.2f, R * 0.2f, p);
                // bat leaning on the wickets, light wood with a dark outline so it never melts into the background
                cv.save();
                cv.rotate(-24f, cx - R * 0.55f, cy + R * 0.78f);
                RectF blade = new RectF(cx - R * 0.80f, cy - R * 0.50f, cx - R * 0.38f, cy + R * 0.55f);
                p.setShader(new LinearGradient(blade.left, 0, blade.right, 0, new int[] {0xfffff0c8, 0xffe2b25a, 0xffc08a34}, null, Shader.TileMode.CLAMP));
                cv.drawRoundRect(blade, R * 0.12f, R * 0.12f, p);
                p.setShader(null);
                p.setColor(0xff4a2f0e);
                cv.drawRoundRect(new RectF(cx - R * 0.65f, cy - R * 0.95f, cx - R * 0.53f, cy - R * 0.45f), R * 0.06f, R * 0.06f, p);          // handle
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, R * 0.07f));
                cv.drawRoundRect(blade, R * 0.12f, R * 0.12f, p);
                p.setStyle(Paint.Style.FILL);
                cv.restore();
                // three stumps and two bails, cream with a dark edge
                for (int k = -1; k <= 1; k++) {
                    RectF st = new RectF(cx + k * R * 0.30f - R * 0.075f, cy - R * 0.72f, cx + k * R * 0.30f + R * 0.075f, cy + R * 0.80f);
                    p.setColor(0xfffff2d6);
                    cv.drawRoundRect(st, R * 0.05f, R * 0.05f, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1.5f, R * 0.06f));
                    p.setColor(0xff5a3a12);
                    cv.drawRoundRect(st, R * 0.05f, R * 0.05f, p);
                    p.setStyle(Paint.Style.FILL);
                }
                p.setColor(0xffe11d2a);
                cv.drawRoundRect(new RectF(cx - R * 0.36f, cy - R * 0.80f, cx - R * 0.04f, cy - R * 0.68f), R * 0.04f, R * 0.04f, p);        // bails
                cv.drawRoundRect(new RectF(cx + R * 0.04f, cy - R * 0.80f, cx + R * 0.36f, cy - R * 0.68f), R * 0.04f, R * 0.04f, p);
                // the ball
                float bx = cx + R * 0.66f, by = cy + R * 0.56f, br = R * 0.30f;
                p.setColor(0x55000000);
                cv.drawCircle(bx + br * 0.1f, by + br * 0.14f, br, p);
                p.setShader(new android.graphics.RadialGradient(bx - br * 0.35f, by - br * 0.4f, br * 1.5f, new int[] {0xffff6b6b, 0xffd1121f, 0xff6b0610}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                cv.drawCircle(bx, by, br, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(br * 0.16f);
                p.setColor(0xffffffff);
                cv.drawArc(new RectF(bx - br * 1.4f, by - br * 0.85f, bx + br * 0.35f, by + br * 0.85f), -42, 84, false, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            if (sport == AFOOT) {                                                     // American football / rugby ball with laces
                p.setStyle(Paint.Style.FILL);
                p.setShader(new android.graphics.RadialGradient(cx - R * 0.3f, cy - R * 0.3f, R * 1.4f, new int[] {0xffd98a4a, 0xff8b4513, 0xff4a230a}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                cv.drawOval(new RectF(cx - R * 1.0f, cy - R * 0.62f, cx + R * 1.0f, cy + R * 0.62f), p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(R * 0.10f);
                p.setColor(0xffffffff);
                cv.drawLine(cx - R * 0.35f, cy, cx + R * 0.35f, cy, p);
                for (int k = -1; k <= 1; k++) cv.drawLine(cx + k * R * 0.22f, cy - R * 0.16f, cx + k * R * 0.22f, cy + R * 0.16f, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            if (sport == OTHER) {                                                     // any other sport: a gold trophy
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(cx - R * 0.6f, 0, cx + R * 0.6f, 0, new int[] {0xfffff0a8, 0xffe9b63a, 0xff9a6a10}, null, Shader.TileMode.CLAMP));
                android.graphics.Path cup = new android.graphics.Path();
                cup.moveTo(cx - R * 0.58f, cy - R * 0.72f);
                cup.lineTo(cx + R * 0.58f, cy - R * 0.72f);
                cup.quadTo(cx + R * 0.58f, cy + R * 0.20f, cx, cy + R * 0.30f);
                cup.quadTo(cx - R * 0.58f, cy + R * 0.20f, cx - R * 0.58f, cy - R * 0.72f);
                cv.drawPath(cup, p);
                cv.drawRect(cx - R * 0.10f, cy + R * 0.28f, cx + R * 0.10f, cy + R * 0.62f, p);
                cv.drawRoundRect(new RectF(cx - R * 0.46f, cy + R * 0.60f, cx + R * 0.46f, cy + R * 0.84f), R * 0.06f, R * 0.06f, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.10f);
                p.setColor(0xffc79317);
                cv.drawArc(new RectF(cx - R * 0.95f, cy - R * 0.62f, cx - R * 0.35f, cy - R * 0.02f), 100, 180, false, p);
                cv.drawArc(new RectF(cx + R * 0.35f, cy - R * 0.62f, cx + R * 0.95f, cy - R * 0.02f), -80, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                return;
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x66000000);
            cv.drawCircle(cx + R * 0.08f, cy + R * 0.12f, R, p);                   // shadow
            p.setShader(new android.graphics.RadialGradient(cx - R * 0.35f, cy - R * 0.4f, R * 1.5f,
                    new int[] {ClaudeGloss.mix(base, 0xffffffff, 0.55f), base, ClaudeGloss.mix(base, 0xff000000, 0.55f)}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, R, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            if (sport == CRICKET) {                                                   // the seam with stitches
                p.setColor(0xfffff1e6);
                p.setStrokeWidth(R * 0.10f);
                cv.drawArc(new RectF(cx - R * 1.6f, cy - R * 0.95f, cx + R * 0.35f, cy + R * 0.95f), -40, 80, false, p);
                p.setStrokeWidth(R * 0.06f);
                for (int k = -2; k <= 2; k++) {
                    double ang = Math.toRadians(k * 15);
                    float sx = cx - R * 0.625f + (float) Math.cos(ang) * R * 0.975f, sy = cy + (float) Math.sin(ang) * R * 0.95f;
                    cv.drawLine(sx - R * 0.12f, sy, sx + R * 0.12f, sy, p);
                }
            } else if (sport == FOOTBALL) {                                           // black panels
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xff111111);
                android.graphics.Path pg = new android.graphics.Path();
                for (int k = 0; k < 5; k++) {
                    double ang = Math.toRadians(-90 + k * 72);
                    float x = cx + (float) Math.cos(ang) * R * 0.32f, y = cy + (float) Math.sin(ang) * R * 0.32f;
                    if (k == 0) pg.moveTo(x, y);
                    else pg.lineTo(x, y);
                }
                pg.close();
                cv.drawPath(pg, p);
                for (int k = 0; k < 5; k++) {
                    double ang = Math.toRadians(-90 + k * 72);
                    cv.drawCircle(cx + (float) Math.cos(ang) * R * 0.86f, cy + (float) Math.sin(ang) * R * 0.86f, R * 0.2f, p);
                }
                p.setStyle(Paint.Style.STROKE);
            } else if (sport == TENNIS) {                                             // the white curve
                p.setColor(0xffffffff);
                p.setStrokeWidth(R * 0.12f);
                cv.drawArc(new RectF(cx - R * 1.7f, cy - R, cx - R * 0.1f, cy + R), -50, 100, false, p);
                cv.drawArc(new RectF(cx + R * 0.1f, cy - R, cx + R * 1.7f, cy + R), 130, 100, false, p);
            } else if (sport == BASKETBALL) {                                         // black lines
                p.setColor(0xff1a1a1a);
                p.setStrokeWidth(R * 0.08f);
                cv.drawLine(cx - R, cy, cx + R, cy, p);
                cv.drawLine(cx, cy - R, cx, cy + R, p);
                cv.drawArc(new RectF(cx - R * 1.6f, cy - R, cx - R * 0.2f, cy + R), -60, 120, false, p);
                cv.drawArc(new RectF(cx + R * 0.2f, cy - R, cx + R * 1.6f, cy + R), 120, 120, false, p);
            } else if (sport == GOLF) {                                               // dimples
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x33000000);
                for (int k = 0; k < 7; k++) cv.drawCircle(cx + (k % 3 - 1) * R * 0.42f, cy + (k / 3 - 1) * R * 0.42f, R * 0.09f, p);
                p.setStyle(Paint.Style.STROKE);
            } else if (sport == BASEBALL) {
                p.setColor(0xffd1121f);
                p.setStrokeWidth(R * 0.09f);
                cv.drawArc(new RectF(cx - R * 1.7f, cy - R, cx - R * 0.15f, cy + R), -48, 96, false, p);
                cv.drawArc(new RectF(cx + R * 0.15f, cy - R, cx + R * 1.7f, cy + R), 132, 96, false, p);
            } else if (sport == VOLLEY) {
                p.setColor(0xffffffff);
                p.setStrokeWidth(R * 0.10f);
                cv.drawArc(new RectF(cx - R * 1.4f, cy - R, cx + R * 0.2f, cy + R), -70, 140, false, p);
                cv.drawArc(new RectF(cx - R * 0.2f, cy - R * 1.2f, cx + R * 1.4f, cy + R * 0.8f), 110, 140, false, p);
                cv.drawLine(cx - R * 0.8f, cy + R * 0.55f, cx + R * 0.8f, cy + R * 0.55f, p);
            } else if (sport == HOCKEY) {
                p.setColor(0xff9ca3af);
                p.setStrokeWidth(R * 0.08f);
                cv.drawCircle(cx, cy, R * 0.6f, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(cx - R * 0.4f, cy - R * 0.45f, R * 0.6f, 0x99ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
            cv.drawCircle(cx - R * 0.4f, cy - R * 0.45f, R * 0.6f, p);               // gloss
            p.setShader(null);
        }

        /** The biggest text that fits the room: one line if it can be large enough, otherwise two lines split in the middle. */
        private String[] fit(String text, float room, float h) {
            p.setTextSize(100f);
            float one = 100f * room / Math.max(1f, p.measureText(text));
            if (one >= h * 0.27f) {
                p.setTextSize(Math.min(one, h * 0.46f));
                return new String[] {text};
            }
            String[] words = text.split(" ");
            String best1 = text, best2 = "";
            float bestW = Float.MAX_VALUE;
            for (int k = 1; k < words.length; k++) {
                StringBuilder l1 = new StringBuilder(), l2 = new StringBuilder();
                for (int q = 0; q < words.length; q++) (q < k ? l1 : l2).append(q == 0 || q == k ? "" : " ").append(words[q]);
                float w = Math.max(p.measureText(l1.toString()), p.measureText(l2.toString()));
                if (w < bestW) {
                    bestW = w;
                    best1 = l1.toString();
                    best2 = l2.toString();
                }
            }
            if (best2.length() == 0) {
                p.setTextSize(Math.max(h * 0.18f, one));
                return new String[] {text};
            }
            p.setTextSize(Math.min(h * 0.40f, 100f * room / Math.max(1f, bestW)));
            return new String[] {best1, best2};
        }


        // ------------------------------------------------------------ 3D spinning ball, like the moon on the weather bar
        private final java.util.HashMap<String, android.graphics.Bitmap> tex = new java.util.HashMap<String, android.graphics.Bitmap>();
        private final java.util.HashMap<String, android.graphics.Bitmap> win = new java.util.HashMap<String, android.graphics.Bitmap>();
        private final Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        private static void sine(Canvas c, Paint q, int W, int H, float amp, float phase, float cy) {
            android.graphics.Path pa = new android.graphics.Path();
            for (int x = 0; x <= W; x += 3) {
                float y = cy + amp * (float) Math.sin(2 * Math.PI * x / W + phase);
                if (x == 0) pa.moveTo(x, y);
                else pa.lineTo(x, y);
            }
            c.drawPath(pa, q);
        }

        /** One 360-degree strip (W wide) of the ball's skin, drawn twice side by side so a half turn never wraps. */
        private static android.graphics.Bitmap skin(int sport, int W, int H) {
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(W * 2, H, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int rep = 0; rep < 2; rep++) {
                c.save();
                c.translate(rep * W, 0);
                q.setStyle(Paint.Style.FILL);
                q.setShader(null);
                int base = sport == CRICKET ? 0xffc4121f : sport == FOOTBALL ? 0xfff7f7f7 : sport == TENNIS ? 0xffd2e63a : sport == BASKETBALL ? 0xffe8731a
                        : sport == HOCKEY ? 0xff2b2b2b : sport == GOLF ? 0xfffafafa : sport == BASEBALL ? 0xfff6f6f6 : sport == VOLLEY ? 0xfff2cf3a
                        : sport == AFOOT ? 0xff8b4513 : 0xffe0a820;
                q.setColor(base);
                c.drawRect(0, 0, W, H, q);
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeCap(Paint.Cap.ROUND);
                if (sport == CRICKET) {                                               // the raised seam with its stitches
                    q.setColor(0xfff3e6d0);
                    q.setStrokeWidth(H * 0.035f);
                    sine(c, q, W, H, H * 0.24f, 0f, H * 0.5f - H * 0.035f);
                    sine(c, q, W, H, H * 0.24f, 0f, H * 0.5f + H * 0.035f);
                    q.setStrokeWidth(H * 0.022f);
                    q.setColor(0xfff3e6d0);
                    for (int x = 0; x < W; x += Math.max(4, W / 40)) {
                        float y = H * 0.5f + H * 0.24f * (float) Math.sin(2 * Math.PI * x / W);
                        c.drawLine(x, y - H * 0.07f, x, y + H * 0.07f, q);
                    }
                } else if (sport == FOOTBALL) {                                       // black panels on white
                    q.setStyle(Paint.Style.FILL);
                    q.setColor(0xff161616);
                    for (int k = 0; k < 4; k++) {
                        c.drawCircle(k * W / 4f, H * 0.5f, H * 0.12f, q);
                        c.drawCircle(k * W / 4f + W / 8f, H * 0.2f, H * 0.10f, q);
                        c.drawCircle(k * W / 4f + W / 8f, H * 0.8f, H * 0.10f, q);
                    }
                    q.setStyle(Paint.Style.STROKE);
                    q.setStrokeWidth(H * 0.012f);
                    q.setColor(0xffb0b0b0);
                    for (int k = 0; k < 4; k++) {
                        c.drawLine(k * W / 4f, H * 0.5f, k * W / 4f + W / 8f, H * 0.2f, q);
                        c.drawLine(k * W / 4f, H * 0.5f, k * W / 4f + W / 8f, H * 0.8f, q);
                    }
                } else if (sport == TENNIS) {                                         // the two white curves of a tennis ball
                    q.setColor(0xffffffff);
                    q.setStrokeWidth(H * 0.075f);
                    sine(c, q, W, H, H * 0.30f, 0f, H * 0.5f);
                    sine(c, q, W, H, H * 0.30f, (float) Math.PI, H * 0.5f);
                } else if (sport == BASKETBALL) {
                    q.setColor(0xff1a1a1a);
                    q.setStrokeWidth(H * 0.045f);
                    c.drawLine(0, H * 0.5f, W, H * 0.5f, q);
                    c.drawLine(0, 0, 0, H, q);
                    c.drawLine(W / 2f, 0, W / 2f, H, q);
                    sine(c, q, W, H, H * 0.36f, 0f, H * 0.5f);
                    sine(c, q, W, H, H * 0.36f, (float) Math.PI, H * 0.5f);
                } else if (sport == BASEBALL) {                                       // red stitched seam
                    q.setColor(0xffd1121f);
                    q.setStrokeWidth(H * 0.03f);
                    sine(c, q, W, H, H * 0.30f, 0f, H * 0.5f - H * 0.04f);
                    sine(c, q, W, H, H * 0.30f, 0f, H * 0.5f + H * 0.04f);
                    for (int x = 0; x < W; x += Math.max(4, W / 36)) {
                        float y = H * 0.5f + H * 0.30f * (float) Math.sin(2 * Math.PI * x / W);
                        c.drawLine(x, y - H * 0.07f, x, y + H * 0.07f, q);
                    }
                } else if (sport == VOLLEY) {                                         // white bands
                    q.setColor(0xffffffff);
                    q.setStrokeWidth(H * 0.08f);
                    for (int k = 0; k < 3; k++) sine(c, q, W, H, H * 0.30f, k * 2.094f, H * 0.5f);
                } else if (sport == GOLF) {                                           // dimples
                    q.setStyle(Paint.Style.FILL);
                    q.setColor(0x30000000);
                    for (int row = 1; row < 8; row++) {
                        int n = Math.max(6, (int) (16 * Math.sin(Math.PI * row / 8)));
                        for (int k = 0; k < n; k++) c.drawCircle((k + (row % 2) * 0.5f) * W / n, H * row / 8f, H * 0.03f, q);
                    }
                } else if (sport == HOCKEY) {                                         // a puck: dark with a lighter band
                    q.setStyle(Paint.Style.FILL);
                    q.setColor(0xff8c8c8c);
                    c.drawRect(0, H * 0.46f, W, H * 0.54f, q);
                } else if (sport == AFOOT) {                                          // laces
                    q.setColor(0xffffffff);
                    q.setStrokeWidth(H * 0.06f);
                    c.drawLine(W * 0.97f, H * 0.5f, W * 1.0f, H * 0.5f, q);
                    c.drawLine(0, H * 0.5f, W * 0.04f, H * 0.5f, q);
                    for (int k = -2; k <= 2; k++) c.drawLine(W * 0.0f + k * W * 0.012f, H * 0.38f, W * 0.0f + k * W * 0.012f, H * 0.62f, q);
                    q.setStrokeWidth(H * 0.05f);
                    c.drawLine(W * 0.45f, 0, W * 0.45f, H, q);
                    c.drawLine(W * 0.55f, 0, W * 0.55f, H, q);
                } else {                                                              // any other sport: a golden globe
                    q.setColor(0xffa8700f);
                    q.setStrokeWidth(H * 0.025f);
                    for (int k = 0; k < 8; k++) c.drawLine(k * W / 8f, 0, k * W / 8f, H, q);
                    for (int k = 1; k < 6; k++) c.drawLine(0, k * H / 6f, W, k * H / 6f, q);
                }
                c.restore();
            }
            return bm;
        }

        /** A sphere that really turns on its axis: the skin rolls round it, lit from the top left, with a darker rim (no corners, no flat picture). */
        private void ball3d(Canvas cv, int sport, float cx, float cy, float R, long now) {
            int d = Math.max(24, Math.round(R * 2f));
            int W = Math.round(d * 3.14f);
            float squash = sport == AFOOT ? 0.64f : 1f;                              // the oval ball
            final int N = 18;
            if (sport != bSport || d != bD) {
                String key = sport + "_" + d;
                android.graphics.Bitmap sk = tex.get(key);
                if (sk == null) {
                    sk = skin(sport, W, d);
                    tex.put(key, sk);
                    win.put(key, android.graphics.Bitmap.createBitmap(W / 2, d, android.graphics.Bitmap.Config.ARGB_8888));
                }
                bSk = sk;
                bWn = win.get(key);
                bWc = new Canvas(bWn);
                bSport = sport;
                bD = d;
                bCx = Float.NaN;                                                     // force the geometry below
            }
            if (cx != bCx || cy != bCy || R != bR) {
                bCx = cx;
                bCy = cy;
                bR = R;
                if (bV == null) bV = new float[(N + 1) * (N + 1) * 2];
                for (int i = 0; i <= N; i++) {
                    double lat = -Math.PI / 2 + Math.PI * i / N;
                    for (int j = 0; j <= N; j++) {
                        double lon = -Math.PI / 2 + Math.PI * j / N;
                        int k = (i * (N + 1) + j) * 2;
                        bV[k] = cx + (float) (R * Math.cos(lat) * Math.sin(lon));
                        bV[k + 1] = cy + (float) (R * squash * Math.sin(lat));
                    }
                }
                bOval.set(cx - R, cy - R * squash, cx + R, cy + R * squash);
                bClip.reset();
                bClip.addOval(bOval, android.graphics.Path.Direction.CW);
                bShade = new android.graphics.RadialGradient(cx - R * 0.38f, cy - R * 0.42f, R * 1.55f, new int[] {0x55ffffff, 0x00000000, 0x99000000}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                bGloss = new android.graphics.RadialGradient(cx - R * 0.42f, cy - R * 0.48f * squash, R * 0.34f, 0xaaffffff, 0x00ffffff, Shader.TileMode.CLAMP);
            }
            android.graphics.Bitmap sk = bSk, wn = bWn;
            float spin = (now % 2600L) / 2600f;                                     // one full turn every 2.6 seconds
            float u0 = spin * W;
            Canvas wc = bWc;
            wc.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            wc.drawBitmap(sk, -u0, 0, null);
            float[] v = bV;
            cv.save();
            cv.rotate(sport == AFOOT ? -28f : -14f, cx, cy);                         // a little tilt of the axis, like a ball in flight
            cv.save();
            cv.clipPath(bClip);
            cv.drawBitmapMesh(wn, N, N, v, 0, null, 0, bp);
            p.setStyle(Paint.Style.FILL);
            p.setShader(bShade);
            cv.drawOval(bOval, p);       // light from the top left, dark rim
            p.setShader(bGloss);
            cv.drawCircle(cx - R * 0.42f, cy - R * 0.48f * squash, R * 0.34f, p);              // glossy highlight
            p.setShader(null);
            cv.restore();
            cv.restore();
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis(), el = now - shownAt;
            float r = h * 0.22f;
            buildCache(w, h);
            RectF box = cBox;

            List<Item> list = items();
            if (list.isEmpty() && cLoading == null) cLoading = new Item(CRICKET, "SPORTS", SOON, "Cricket · Badminton · Football — Tap for Sports");
            Item it = list.isEmpty() ? cLoading : list.get(idx % list.size());
            p.setStyle(Paint.Style.FILL);
            p.setShader(cBg);
            cv.drawRoundRect(box, r, r, p);
            p.setShader(cGlossG);
            cv.drawRoundRect(cGloss, r * 0.9f, r * 0.9f, p);                  // glossy top
            p.setShader(null);
            // the flash that runs over every pill on Home
            float ph = (now % 7000L) / 7000f, fx = -w * 0.4f + ph * w * 1.8f;
            cv.save();
            cv.clipPath(cClip);
            cFlashM.setTranslate(fx, 0);
            cFlash.setLocalMatrix(cFlashM);
            p.setShader(cFlash);
            cv.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // and a brighter flash as each new line arrives
            if (el < FLASH) {
                float a = 1f - el / (float) FLASH;
                p.setColor(((int) (110 * a * a)) << 24 | 0xffffff);
                cv.drawRect(0, 0, w, h, p);
            }
            cv.restore();

            float R = h * 0.40f, lx = h * 0.10f + R;
            ball3d(cv, it.sport, lx, h / 2f, R, now);                                   // a real 3D ball turning on its own axis

            // status dot on the logo: green = live, red = finished, yellow = still to come
            float dx = lx + R * 0.80f, dy = h / 2f - R * 0.80f, dr = h * 0.10f;
            int dot = it.color == LIVE ? 0xff22ff55 : it.color == RESULT ? 0xffff2a2a : 0xffffd23a;
            float pulse = it.color == LIVE ? 0.5f + 0.5f * (float) Math.sin(now / 170.0) : 1f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffffffff);
            cv.drawCircle(dx, dy, dr * 1.28f, p);
            p.setColor(((int) (150 + 105 * pulse) << 24) | (dot & 0xffffff));
            cv.drawCircle(dx, dy, dr, p);

            // the line, in capitals, neon, as big as the whole pill allows
            p.setTypeface(cFace);
            float x0 = lx + R + h * 0.16f, room = w - x0 - h * 0.16f;
            String[] ln = fitCached(it.text, room, h);
            Paint.FontMetrics fm = cFm;
            p.getFontMetrics(fm);
            float lh = fm.descent - fm.ascent;
            float y = h / 2f - (ln.length * lh) / 2f - fm.ascent;
            for (String l : ln) {
                float tw = p.measureText(l), x = x0 + (room - tw) / 2f;               // centred: the whole pill is used
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor(0xff000000);
                p.setShadowLayer(Math.max(2f, h * 0.07f), 0f, h * 0.035f, 0xdd000000);   // deep shadow so white reads on every colour of the gradient
                cv.drawText(l, x, y, p);
                p.setShadowLayer(0, 0, 0, 0);
                p.setColor(0xffffffff);
                cv.drawText(l, x, y, p);                                                // plain white text
                y += lh;
            }
            p.setShadowLayer(0, 0, 0, 0);

            if (el > HOLD && !list.isEmpty()) {
                idx = (idx + 1) % list.size();
                shownAt = now;
            }
            if (isAttachedToWindow()) ClaudeLife.next(this, 40);
        }
    }
}
