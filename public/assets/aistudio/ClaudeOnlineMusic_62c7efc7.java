package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.view.View;

/** 12: S.Music+ — dedicated Online Music, Podcasts & Audio hub (standalone crystal pill & Settings drawer). */
final class ClaudeOnlineMusic {
    private ClaudeOnlineMusic() {}

    private static final ClaudeWebHub HUB = new ClaudeWebHub("S.Music+", "All your Online Music, Podcasts & Audio apps · tap one to listen", "SMUSIC", 0xff10b981,
            new int[] {0xff041712, 0xff08261e, 0xff030a08})
            .add("JioSaavn", "mus_saavn.png", "https://www.jiosaavn.com", 0xff2dd4bf, "Bollywood & Regional", "Online Music")
            .add("Spotify", "mus_spotify.png", "https://open.spotify.com", 0xff1db954, "Global & Podcasts", "Online Music")
            .add("YouTube Music", "mus_ytmusic.png", "https://music.youtube.com", 0xffef4444, "Music & Remixes", "Online Music")
            .add("Gaana", "mus_gaana.png", "https://gaana.com", 0xffe11d48, "Trending & Hindi", "Online Music")
            .add("Apple Music", "mus_applemusic.png", "https://music.apple.com", 0xfffa243c, "Lossless & Spatial", "Online Music")
            .add("Amazon Music", "mus_amazonmusic.png", "https://music.amazon.in", 0xff00a8e1, "Prime Music", "Online Music")
            .add("Saregama", "mus_saregama.png", "https://www.saregama.com", 0xfff59e0b, "Evergreen Classics", "Online Music")
            .add("Hungama Music", "mus_hungamamusic.png", "https://www.hungama.com/music", 0xfff97316, "Hits & Ghazals", "Online Music")
            .add("SoundCloud", "mus_soundcloud.png", "https://soundcloud.com", 0xffff5500, "Indie & Remixes", "Online Music")
            .add("Audiomack", "mus_audiomack.png", "https://audiomack.com", 0xfffbbf24, "Free Streaming", "Online Music")
            .add("Kuku FM", "mus_kukufm.png", "https://kukufm.com", 0xfffde047, "Audiobooks & Stories", "Online Music")
            .add("Pocket FM", "mus_pocketfm.png", "https://pocketfm.com", 0xfff472b6, "Audio Series", "Online Music");

    static View createMusicHubView(Activity a) {
        return HUB.createView(a);
    }

    static boolean handleKey(android.view.KeyEvent e) {
        return HUB.handleKey(e);
    }

    static boolean handleBack(Activity a, boolean up) {
        return HUB.handleBack(a, up);
    }

    static void stop() {
        HUB.stop();
    }

    static void focusInitial(final Activity a) {
        HUB.focusInitial(a);
    }

    static void bgPause() {
        HUB.bgPause();
    }

    static void bgRelease() {
        HUB.bgRelease();
    }

    static int appCount() {
        return HUB.apps.size();
    }

    static String appName(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).name : "";
    }

    static String appCategory(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).category : "";
    }

    static String appTag(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).tag : "";
    }

    static String appIcon(int index) {
        return index >= 0 && index < HUB.apps.size() ? HUB.apps.get(index).icon : "";
    }

    static int currentAppIndex() {
        return HUB.currentIndex();
    }

    static int selectedAppIndex() {
        return HUB.selectedLauncherIndex();
    }

    static String selectedAppName() {
        int idx = selectedAppIndex();
        return appName(idx);
    }

    static void setOnAppSelectListener(Runnable listener) {
        HUB.setOnAppSelectListener(listener);
    }

    static boolean openApp(Activity a, int index) {
        if (a == null || index < 0 || index >= HUB.apps.size()) return false;
        if (ClaudeMode.cur != 12 || !HUB.isViewReady()) {
            ClaudeMode.set(a, 12);
        }
        if (!HUB.isViewReady()) return false;
        HUB.open(index);
        return true;
    }

    static boolean openAppByName(Activity a, String name) {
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

    static void showLauncher(Activity a) {
        if (a == null) return;
        if (ClaudeMode.cur != 12 || !HUB.isViewReady()) {
            ClaudeMode.set(a, 12);
        } else {
            HUB.showLauncher();
        }
    }
}
