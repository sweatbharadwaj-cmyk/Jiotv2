package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.view.View;

/** 11: S.OTT+ — every OTT video streaming service in one place (real app logos, desktop-site player, apps inside Settings). */
final class ClaudeOtt {
    private ClaudeOtt() {}

    private static final ClaudeWebHub HUB = new ClaudeWebHub("S.OTT+", "All your OTT video apps · tap one to watch", "OTT", 0xfff59e0b,
            new int[] {0xff0b1022, 0xff120a24, 0xff05070f})
            // --- OTT Platforms (China Bilibili at the very top as requested) ---
            .add("Bilibili", "ott_bilibili.png", "https://www.bilibili.tv/en/", 0xff00a1d6, "Anime, Dramas & Shows · English UI", "OTT Platforms")
            .add("JioHotstar", "ott_hotstar.png", "https://www.hotstar.com/in/home", 0xff3b82f6, "JioCinema + Hotstar · Cricket, Movies", "OTT Platforms")
            .add("Netflix", "ott_netflix.png", "https://www.netflix.com/browse", 0xffe50914, "Originals & Movies", "OTT Platforms")
            .add("Prime Video", "ott_prime.png", "https://www.primevideo.com", 0xff00a8e1, "Blockbusters & Originals", "OTT Platforms")
            .add("Sony LIV", "ott_sonyliv.png", "https://www.sonyliv.com", 0xfff59e0b, "Live Sports & Shows", "OTT Platforms")
            .add("ZEE5", "ott_zee5.png", "https://www.zee5.com", 0xff8b5cf6, "Regional & Originals", "OTT Platforms")
            .add("Crunchyroll", "ott_crunchyroll.png", "https://www.crunchyroll.com", 0xfff47521, "Anime", "OTT Platforms")
            .add("MX Player", "ott_mxplayer.png", "https://www.mxplayer.in", 0xff2563eb, "Free Web Series", "OTT Platforms")
            .add("Apple TV+", "ott_appletv.png", "https://tv.apple.com", 0xff94a3b8, "Apple Originals", "OTT Platforms")
            .add("Sun NXT", "ott_sunnxt.png", "https://www.sunnxt.com", 0xffdc2626, "South Indian Hits", "OTT Platforms")
            .add("aha", "ott_aha.png", "https://www.aha.video", 0xffff6700, "Telugu & Tamil", "OTT Platforms")
            .add("hoichoi", "ott_hoichoi.png", "https://hoichoi.tv/", 0xffef4444, "Bengali", "OTT Platforms")
            .add("ManoramaMAX", "ott_manorama.png", "https://www.manoramamax.com", 0xff6366f1, "Malayalam", "OTT Platforms")
            .add("Chaupal", "ott_chaupal.png", "https://www.chaupal.com", 0xffe11d48, "Punjabi, Haryanvi, Bhojpuri", "OTT Platforms")
            .add("STAGE", "ott_stage.png", "https://www.stage.in", 0xffdc2626, "Haryanvi & Rajasthani", "OTT Platforms")
            .add("ShemarooMe", "ott_shemaroo.png", "https://www.shemaroome.com", 0xffdb2777, "Bollywood Classics", "OTT Platforms")
            .add("Eros Now", "ott_erosnow.png", "https://erosnow.com", 0xff0ea5e9, "Hindi Movies", "OTT Platforms")
            .add("Hungama", "ott_hungama.png", "https://www.hungama.com", 0xfff97316, "Movies & Shows", "OTT Platforms")
            .add("EPIC ON", "ott_epicon.png", "https://www.epicon.in", 0xff7c3aed, "History & Culture", "OTT Platforms")
            .add("WAVES", "ott_waves.png", "https://www.wavespb.com", 0xff6366f1, "Prasar Bharati · DD channels", "OTT Platforms")
            .add("discovery+", "ott_discovery.png", "https://www.discoveryplus.in", 0xff0284c7, "Real Life & Nature", "OTT Platforms")
            .add("DocuBay", "ott_docubay.png", "https://www.docubay.com", 0xffdc2626, "Documentaries", "OTT Platforms")
            .add("Lionsgate Play", "ott_lionsgate.png", "https://www.lionsgateplay.com", 0xfffbbf24, "Hollywood", "OTT Platforms")
            .add("MUBI", "ott_mubi.png", "https://mubi.com", 0xff3b82f6, "World Cinema", "OTT Platforms")
            .add("Viki", "ott_viki.png", "https://www.viki.com", 0xff0ea5e9, "K-Drama & Asian", "OTT Platforms")
            .add("iQIYI", "ott_iqiyi.png", "https://www.iq.com", 0xff22c55e, "C-Drama & Anime", "OTT Platforms");

    public static View createOttView(Activity a) {
        return HUB.createView(a);
    }

    public static boolean handleKey(android.view.KeyEvent e) {
        return HUB.handleKey(e);
    }

    public static boolean handleBack(Activity a, boolean up) {
        return HUB.handleBack(a, up);
    }

    public static void stop() {
        HUB.stop();
    }

    public static void focusInitial(final Activity a) {
        HUB.focusInitial(a);
    }

    public static void bgPause() {
        HUB.bgPause();
    }

    public static void bgRelease() {
        HUB.bgRelease();
    }

    public static int appCount() {
        return HUB.apps.size();
    }

    public static String appName(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).name : "";
    }

    public static String appCategory(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).category : "";
    }

    public static String appTag(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).tag : "";
    }

    public static String appIcon(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).icon : "";
    }

    public static int currentAppIndex() {
        return HUB.currentIndex();
    }

    public static int selectedAppIndex() {
        return HUB.selectedLauncherIndex();
    }

    public static String selectedAppName() {
        int idx = selectedAppIndex();
        return appName(idx);
    }

    public static void setOnAppSelectListener(Runnable listener) {
        HUB.setOnAppSelectListener(listener);
    }

    public static boolean openApp(Activity a, int index) {
        if (a == null || index < 0 || index >= HUB.apps.size()) return false;
        if (ClaudeMode.cur != 11 || !HUB.isViewReady()) {
            ClaudeMode.set(a, 11);
        }
        if (!HUB.isViewReady()) return false;
        HUB.open(index);
        return true;
    }

    public static boolean openAppByName(Activity a, String name) {
        if (a == null || name == null) return false;
        String q = name.trim();
        if (q.isEmpty()) return false;
        for (int i = 0; i < HUB.apps.size(); i++) {
            if (HUB.apps.get(i).name.equalsIgnoreCase(q)) return openApp(a, i);
        }
        String ql = q.toLowerCase(java.util.Locale.US);
        for (int i = 0; i < HUB.apps.size(); i++) {
            if (HUB.apps.get(i).name.toLowerCase(java.util.Locale.US).contains(ql)) return openApp(a, i);
        }
        return false;
    }

    public static void showLauncher(Activity a) {
        if (a == null) return;
        if (ClaudeMode.cur != 11 || !HUB.isViewReady()) {
            ClaudeMode.set(a, 11);
        } else {
            HUB.showLauncher();
        }
    }
}
