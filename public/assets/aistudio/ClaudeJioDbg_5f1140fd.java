package com.jio.jioplay.jiotvplustwo;

/** Debug: logs changes of JioTV's U5 state flows (tag STVDBG). */
public final class ClaudeJioDbg {
    private static final java.util.HashMap<String, String> LAST = new java.util.HashMap<String, String>();

    private static String lastSt;

    /** One line: current cid, p3/t3/X3 classes, r2(), v, H5, tracked player states. */
    static String status(Object u5) {
        StringBuilder sb = new StringBuilder();
        try { sb.append("cid=").append(u5.getClass().getMethod("p3").invoke(u5)); } catch (Throwable t) { sb.append("cid=?"); }
        for (String f : new String[] {"p3", "t3", "X3", "v", "H5"}) {
            try {
                Object o = u5.getClass().getField(f).get(u5);
                Object v = o == null ? null : o.getClass().getMethod("getValue").invoke(o);
                sb.append(' ').append(f).append('=').append(v == null ? "null" : (v instanceof Boolean ? v.toString() : v.getClass().getSimpleName()));
            } catch (Throwable t) { sb.append(' ').append(f).append("=?"); }
        }
        try { sb.append(" r2=").append(u5.getClass().getMethod("r2").invoke(u5)); } catch (Throwable t) {}
        try { sb.append(" classic=").append(Class.forName("y2.e").getField("a").get(null)); } catch (Throwable t) { sb.append(" classic=?"); }
        sb.append(" guide=").append(ClaudeX.isTvGuideOpen());
        sb.append(" pl=");
        synchronized (ClaudeX.PLAYERS) {
            for (java.lang.ref.WeakReference<Object> w : ClaudeX.PLAYERS) {
                Object p = w.get();
                if (p == null) continue;
                try {
                    Class<?> pc = Class.forName("androidx.media3.common.Player");
                    sb.append(Integer.toHexString(System.identityHashCode(p))).append(':')
                      .append(pc.getMethod("getPlaybackState").invoke(p)).append('/')
                      .append(pc.getMethod("isPlaying").invoke(p)).append('/')
                      .append(pc.getMethod("getPlayWhenReady").invoke(p)).append(',');
                } catch (Throwable t) { sb.append("err,"); }
            }
        }
        String s = sb.toString();
        if (!s.equals(lastSt)) { lastSt = s; android.util.Log.d("STVDBG", "ST " + s); }
        return s;
    }

    static void dump(Object u5) {
        if (u5 == null) return;
        status(u5);
        for (java.lang.reflect.Field f : u5.getClass().getFields()) {
            try {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                Object o = f.get(u5);
                String s;
                if (o == null) s = "null";
                else {
                    Object v = o;
                    try { v = o.getClass().getMethod("getValue").invoke(o); } catch (Throwable t) {
                        Class<?> c = o.getClass();
                        if (!(o instanceof Boolean || o instanceof Number || o instanceof String)) continue;
                    }
                    if (v == null) s = "null";
                    else if (v instanceof java.util.Collection) s = v.getClass().getSimpleName() + "#" + ((java.util.Collection<?>) v).size();
                    else if (v instanceof java.util.Map) s = "Map#" + ((java.util.Map<?, ?>) v).size();
                    else {
                        String t = String.valueOf(v);
                        if (t.length() > 140) t = t.substring(0, 140);
                        s = v.getClass().getSimpleName() + ":" + t;
                    }
                }
                String prev = LAST.put(f.getName(), s);
                if (prev == null || !prev.equals(s)) android.util.Log.d("STVDBG", f.getName() + " = " + s);
            } catch (Throwable ignore) {}
        }
    }
}