package com.jio.jioplay.jiotvplustwo;

/**
 * owner's phone (MediaTek): when the hardware video decoder driver hangs (kernel thread v3avpud stuck), every hardware
 * decoder fails and Jio TV shows "This device cannot decode this video" until the phone is restarted. At start this
 * checks the hardware H.264 decoder once; only if it cannot start, media3's decoder list (used by Jio's player and ours)
 * is narrowed to Android's software decoders, so video keeps playing without a restart. Healthy hardware: nothing changes.
 */
final class ClaudeHwCheck {
    private static volatile boolean done;
    static volatile boolean softwareOnly;

    static void runAsync() {
        if (done) return;
        done = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (!hwDead()) return;
                    softwareOnly = true;
                    android.util.Log.w("STVHW", "hardware video decoder dead: switching to software decoders");
                    forceSoftware();
                } catch (Throwable e) {
                    android.util.Log.w("STVHW", "check failed " + e);
                }
            }
        }, "stv-hwcheck").start();
    }

    /** True when the first hardware AVC decoder cannot be created / configured / started. Runs with a strict timeout so a hung driver never blocks the check. */
    private static boolean hwDead() {
        String hw = null;
        try {
            android.media.MediaCodecList l = new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS);
            for (android.media.MediaCodecInfo i : l.getCodecInfos()) {
                if (i.isEncoder()) continue;
                boolean sw = android.os.Build.VERSION.SDK_INT >= 29 ? i.isSoftwareOnly()
                        : (i.getName().startsWith("OMX.google.") || i.getName().startsWith("c2.android."));
                if (sw) continue;
                for (String t : i.getSupportedTypes()) {
                    if ("video/avc".equalsIgnoreCase(t)) { hw = i.getName(); break; }
                }
                if (hw != null) break;
            }
        } catch (Throwable e) {
            return false;
        }
        if (hw == null) return false;
        final String hwName = hw;
        final boolean[] success = new boolean[1];
        final boolean[] finished = new boolean[1];
        Thread probe = new Thread(new Runnable() {
            @Override public void run() {
                android.media.MediaCodec c = null;
                try {
                    c = android.media.MediaCodec.createByCodecName(hwName);
                    android.media.MediaFormat f = android.media.MediaFormat.createVideoFormat("video/avc", 1280, 720);
                    c.configure(f, null, null, 0);
                    c.start();
                    synchronized (success) {
                        success[0] = true;
                        finished[0] = true;
                    }
                    android.util.Log.d("STVHW", "hardware decoder ok: " + hwName);
                } catch (Throwable e) {
                    android.util.Log.w("STVHW", "hardware decoder " + hwName + " failed: " + e);
                    synchronized (success) { finished[0] = true; }
                } finally {
                    try { if (c != null) c.release(); } catch (Throwable ignore) {}
                }
            }
        }, "stv-hwprobe");
        probe.start();
        try {
            probe.join(1800); // 1.8s timeout: hung MediaTek driver cannot block us
        } catch (Throwable ignore) {}
        synchronized (success) {
            if (!finished[0] || !success[0]) {
                android.util.Log.w("STVHW", "hardware decoder timed out or failed: falling back to software");
                return true;
            }
        }
        return false;
    }

    /**
     * owner's phone (MediaTek), logged 2026-11-20 22:49: on a channel change the old AVC secure decoder never finished
     * releasing, the new HEVC secure decoder started 0.8 s later, hung inside the TEE, and the video service (v3avpud)
     * died until a restart. Both crashes involved switching to/from secure HEVC. On MediaTek, the secure HEVC decoder is
     * hidden from media3, so Jio's player picks the AVC (H.264) version of the channel instead. Normal HEVC stays.
     */
    static void blockSecureHevcAsync() {
        String hw = (android.os.Build.HARDWARE + " " + (android.os.Build.VERSION.SDK_INT >= 31 ? android.os.Build.SOC_MANUFACTURER : "")).toLowerCase();
        if (!(hw.startsWith("mt") || hw.contains("mediatek"))) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try { blockSecureHevc(); } catch (Throwable e) { android.util.Log.w("STVHW", "hevc block failed " + e); }
            }
        }, "stv-hevcblock").start();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void blockSecureHevc() throws Throwable {
        Class<?> mcu = Class.forName("androidx.media3.exoplayer.mediacodec.MediaCodecUtil");
        java.lang.reflect.Method get = mcu.getMethod("getDecoderInfos", String.class, boolean.class, boolean.class);
        for (String m : new String[]{"video/hevc", "video/dolby-vision"}) {
            try { get.invoke(null, m, true, false); } catch (Throwable ignore) {}
        }
        java.util.Map cache = null;
        for (java.lang.reflect.Field f : mcu.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && java.util.Map.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                cache = (java.util.Map) f.get(null);
                break;
            }
        }
        if (cache == null) { android.util.Log.w("STVHW", "decoder cache not found"); return; }
        Class<?> infoC = Class.forName("androidx.media3.exoplayer.mediacodec.MediaCodecInfo");
        java.lang.reflect.Field secF = infoC.getField("secure");
        java.lang.reflect.Field mimeF = infoC.getField("mimeType");
        int n = 0;
        synchronized (mcu) {
            for (Object k : new java.util.ArrayList(cache.keySet())) {
                java.util.List list = (java.util.List) cache.get(k);
                if (list == null || list.isEmpty()) continue;
                String mime = String.valueOf(mimeF.get(list.get(0)));
                if (!(mime.equals("video/hevc") || mime.equals("video/dolby-vision"))) continue;
                if (!secF.getBoolean(list.get(0))) continue;
                cache.put(k, java.util.Collections.emptyList());
                n++;
            }
        }
        android.util.Log.w("STVHW", "secure HEVC hidden on MediaTek (" + n + " entries): Jio plays AVC");
    }

    private static final String[] MIMES = {"video/avc", "video/hevc", "video/x-vnd.on2.vp9", "video/av01", "video/mp4v-es", "video/x-vnd.on2.vp8"};

    static boolean isMtk() {
        String h = android.os.Build.HARDWARE + " " + android.os.Build.BOARD + " " + android.os.Build.MANUFACTURER;
        if (android.os.Build.VERSION.SDK_INT >= 31) h += " " + android.os.Build.SOC_MANUFACTURER;
        String low = h.toLowerCase();
        return low.contains("mt") || low.contains("mediatek");
    }

    static void switchSoftwareOnCodecError() {
        if (softwareOnly) return;
        softwareOnly = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    forceSoftware();
                } catch (Throwable ignore) {}
            }
        }, "stv-hwcheck-sw").start();
    }

    /** Fill media3's decoder cache, then keep only software decoders in every video entry. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void forceSoftware() throws Throwable {
        Class<?> mcu = Class.forName("androidx.media3.exoplayer.mediacodec.MediaCodecUtil");
        java.lang.reflect.Method get = mcu.getMethod("getDecoderInfos", String.class, boolean.class, boolean.class);
        for (String m : MIMES) {
            try { get.invoke(null, m, false, false); } catch (Throwable ignore) {}
        }
        java.util.Map cache = null;
        for (java.lang.reflect.Field f : mcu.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && java.util.Map.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                cache = (java.util.Map) f.get(null);
                break;
            }
        }
        if (cache == null) {
            android.util.Log.w("STVHW", "decoder cache not found");
            return;
        }
        Class<?> infoC = Class.forName("androidx.media3.exoplayer.mediacodec.MediaCodecInfo");
        java.lang.reflect.Field swF = infoC.getField("softwareOnly");
        java.lang.reflect.Field nameF = infoC.getField("name");
        java.lang.reflect.Field mimeF = infoC.getField("mimeType");
        synchronized (mcu) {
            for (Object k : new java.util.ArrayList(cache.keySet())) {
                java.util.List list = (java.util.List) cache.get(k);
                if (list == null || list.isEmpty()) continue;
                String mime = String.valueOf(mimeF.get(list.get(0)));
                if (!mime.startsWith("video/")) continue;
                java.util.ArrayList keep = new java.util.ArrayList();
                for (Object info : list) if (swF.getBoolean(info)) keep.add(info);
                if (keep.isEmpty()) continue;
                cache.put(k, java.util.Collections.unmodifiableList(keep));
                android.util.Log.w("STVHW", mime + " -> " + nameF.get(keep.get(0)));
            }
        }
    }
}
