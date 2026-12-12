package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Live device boxes: RAM, storage and internet speed on Home (rounded glass cards), and an internet-speed
 * chip in the Settings drawer header.
 */
final class ClaudeStats {
    private ClaudeStats() {}

    private static final Handler H = new Handler(Looper.getMainLooper());
    static final int RAM = 0, DISK = 1, NET = 2;
    public static View ramCardRef, diskCardRef, netCardRef;

    // ------------------------------------------------------------------ readings
    /** {free, total} bytes. */
    static long[] ram(Context c) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return new long[] {mi.availMem, mi.totalMem};
        } catch (Throwable e) {
            return new long[] {0, 1};
        }
    }

    static long[] disk() {
        try {
            android.os.StatFs st = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            return new long[] {st.getAvailableBytes(), st.getTotalBytes()};
        } catch (Throwable e) {
            return new long[] {0, 1};
        }
    }

    private static long lastBytes = -1, lastAt;
    private static double bps;

    /** Current download + upload speed in bytes per second (sampled at most once a second). */
    static double speed() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastBytes >= 0 && now - lastAt < 900) return bps;
        long b = android.net.TrafficStats.getTotalRxBytes() + android.net.TrafficStats.getTotalTxBytes();
        if (b < 0) return 0;
        if (lastBytes >= 0 && now > lastAt) {
            double inst = (b - lastBytes) * 1000.0 / (now - lastAt);
            bps = inst >= bps ? inst : bps * 0.55 + inst * 0.45;          // rises at once, falls smoothly
        }
        lastBytes = b;
        lastAt = now;
        return bps;
    }

    static String gb(long v) {
        return String.format(java.util.Locale.US, v >= 10L * 1024 * 1024 * 1024 ? "%.0f GB" : "%.1f GB", v / (1024.0 * 1024 * 1024));
    }

    static String rate(double v) {
        if (v >= 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB/s", v / (1024 * 1024));
        if (v >= 1024) return String.format(java.util.Locale.US, "%.0f KB/s", v / 1024);
        return String.format(java.util.Locale.US, "%.0f B/s", v);
    }

    // ------------------------------------------------------------------ icon
    /** Small drawn icon: memory chip, storage drive or speed gauge. */
    static final class Icon extends View {
        private final int kind, color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float needle = 0.3f;

        Icon(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            this.color = color;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;
            p.setStrokeCap(Paint.Cap.ROUND);
            if (kind == RAM) {
                RectF b = new RectF(cx - s * 0.30f, cy - s * 0.30f, cx + s * 0.30f, cy + s * 0.30f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(s * 0.07f);
                p.setColor(color);
                for (int i = 0; i < 3; i++) {
                    float o = -s * 0.16f + i * s * 0.16f;
                    c.drawLine(cx + o, b.top - s * 0.14f, cx + o, b.top, p);
                    c.drawLine(cx + o, b.bottom, cx + o, b.bottom + s * 0.14f, p);
                    c.drawLine(b.left - s * 0.14f, cy + o, b.left, cy + o, p);
                    c.drawLine(b.right, cy + o, b.right + s * 0.14f, cy + o, p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0, b.top, 0, b.bottom, Color.WHITE, color, Shader.TileMode.CLAMP));
                c.drawRoundRect(b, s * 0.08f, s * 0.08f, p);
                p.setShader(null);
                p.setColor(0x99000000);
                c.drawRoundRect(new RectF(cx - s * 0.12f, cy - s * 0.12f, cx + s * 0.12f, cy + s * 0.12f), s * 0.04f, s * 0.04f, p);
            } else if (kind == DISK) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 2; i >= 0; i--) {
                    float y = cy - s * 0.22f + i * s * 0.17f;
                    RectF e = new RectF(cx - s * 0.34f, y, cx + s * 0.34f, y + s * 0.22f);
                    p.setShader(new LinearGradient(0, e.top, 0, e.bottom, Color.WHITE, color, Shader.TileMode.CLAMP));
                    c.drawRoundRect(e, s * 0.10f, s * 0.10f, p);
                    p.setShader(null);
                    p.setColor(0xaa000000);
                    c.drawCircle(e.right - s * 0.10f, e.centerY(), s * 0.035f, p);
                }
            } else {
                
        RectF arc = new RectF(cx - s * 0.46f, cy - s * 0.34f, cx + s * 0.46f, cy + s * 0.58f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(s * 0.16f);
                p.setColor(0x66000000);
                c.drawArc(arc, 180, 180, false, p);
                p.setColor(0xffffffff);
                c.drawArc(arc, 180, 180 * Math.max(0.06f, needle), false, p);
                double ang = Math.PI + Math.PI * Math.max(0.04f, needle);
                float ncx = arc.centerX(), ncy = arc.centerY();
                
        p.setStrokeWidth(s * 0.10f);
                p.setColor(0xff1b1b1b);
                c.drawLine(ncx, ncy, ncx + (float) Math.cos(ang) * s * 0.40f, ncy + (float) Math.sin(ang) * s * 0.40f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(ncx, ncy, s * 0.11f, p);
                p.setColor(0xffffffff);
                c.drawCircle(ncx, ncy, s * 0.05f, p);
            }
        }
    }

    // ------------------------------------------------------------------ card
    /** Glossy 3D pill like the Home labels (IPTV+, YT TV+ ...): the accent colour, a light dome on top, a bright rim. */
    private static android.graphics.drawable.Drawable glass(int accent, float r, int stroke) {
        int c1, c2;
        float ph;
        if (accent == 0xff2563eb) { c1 = 0xd60284c7; c2 = 0xd638bdf8; ph = 0.0f; }        // RAM: Luminous Sapphire Cyan
        else if (accent == 0xff7c3aed) { c1 = 0xd67c3aed; c2 = 0xd6a855f7; ph = 2.4f; }   // Storage: Royal Amethyst
        else { c1 = 0xd6059669; c2 = 0xd614b8a6; ph = 4.2f; }                             // Internet: Emerald Teal
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                new ClaudeDomeDrawable(c1, c2, false, -1f).withAurora(ph), new Shine(r)});
    }

    /** A soft light band that keeps sweeping across a pill. */
    static final class Shine extends android.graphics.drawable.Drawable {
        private final float r;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF clipRect = new RectF();
        private final android.graphics.Matrix shaderM = new android.graphics.Matrix();
        private LinearGradient shineShader;
        private int cachedW = -1, cachedH = -1;
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                invalidateSelf();
            }
        };

        Shine(float r) {
            this.r = r;
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            super.onBoundsChange(b);
            clipRect.set(b);
            clipPath.reset();
            clipPath.addRoundRect(clipRect, r, r, Path.Direction.CW);
            int w = b.width(), h = b.height();
            if (w > 0 && h > 0 && (w != cachedW || h != cachedH)) {
                cachedW = w;
                cachedH = h;
                shineShader = new LinearGradient(-h, 0f, h, 0f,
                        new int[] {0x00ffffff, 0x60ffffff, 0x00ffffff}, null, Shader.TileMode.CLAMP);
                p.setShader(shineShader);
            }
        }

        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (shineShader == null || cachedW != b.width() || cachedH != b.height()) {
                onBoundsChange(b);
            }
            float ph = (android.os.SystemClock.uptimeMillis() % 3000) / 3000f;
            float x = b.left - w * 0.4f + ph * w * 1.8f;
            shaderM.setTranslate(x, 0f);
            if (shineShader != null) shineShader.setLocalMatrix(shaderM);
            c.save();
            c.clipPath(clipPath);
            c.drawRect(b, p);
            c.restore();
            // same shared beat as every other animation: 8 fps, 2 fps when the remote is idle, none off screen
            if (!ClaudeLife.visible || !isVisible()) return;
            long now = android.os.SystemClock.uptimeMillis();
            int iv = (now - ClaudeLife.lastInput > 20000) ? 500 : 125;
            scheduleSelf(tick, now + iv - (now % iv));
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (!visible) unscheduleSelf(tick);
            else if (changed || restart) {
                unscheduleSelf(tick);
                scheduleSelf(tick, android.os.SystemClock.uptimeMillis() + 125);
            }
            return changed;
        }

        @Override public void setAlpha(int a) {}

        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}

        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** Bar showing how full something is. */
    static final class Bar extends View {
        float used;
        final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackR = new RectF();
        private final RectF fillR = new RectF();
        private LinearGradient fillShader;
        private float cachedW = -1f;
        private int cachedCol;

        Bar(Context c, int color) {
            super(c);
            this.color = color;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0f || h <= 0f) return;
            p.setShader(null);
            p.setColor(0x33ffffff);
            trackR.set(0f, 0f, w, h);
            c.drawRoundRect(trackR, h / 2f, h / 2f, p);
            int col = used > 0.85f && color != 0xff0d9488 ? 0xffef4444 : color;
            if (fillShader == null || cachedW != w || cachedCol != col) {
                cachedW = w;
                cachedCol = col;
                fillShader = new LinearGradient(0f, 0f, w, 0f, 0xffffffff, ClaudeGloss.mix(col, 0xffffffff, 0.55f), Shader.TileMode.CLAMP);
            }
            p.setColor(0xff000000);
            p.setShader(fillShader);     // light fill reads on the coloured pill
            fillR.set(0f, 0f, Math.max(h, w * used), h);
            c.drawRoundRect(fillR, h / 2f, h / 2f, p);
            p.setShader(null);
        }
    }

    /** One rounded glass card: icon, label, live value and a usage bar (none for speed). */
    private static LinearLayout card(Activity a, int h, int kind, final TextView[] valueOut, final TextView[] labelOut, final Bar[] barOut, final Icon[] iconOut) {
        int accent = kind == RAM ? 0xff2563eb : kind == DISK ? 0xff7c3aed : 0xff0d9488;
        LinearLayout box = new LinearLayout(a);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Math.round(h * 0.10f), Math.round(h * 0.08f), Math.round(h * 0.10f), Math.round(h * 0.08f));
        final android.graphics.drawable.Drawable normalBg = glass(accent, h * 0.22f, Math.max(1, h / 70));
        box.setBackground(normalBg);
        box.setFocusable(true);
        box.setClickable(true);

        float rad = h * 0.22f;
        final GradientDrawable focusedBorder = new GradientDrawable();
        focusedBorder.setCornerRadius(rad);
        focusedBorder.setColor(0x28ffffff);
        focusedBorder.setStroke(Math.max(3, (int)(3 * a.getResources().getDisplayMetrics().density)), 0xfffacc15);

        box.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    v.setBackground(focusedBorder);
                    v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(160).start();
                    v.setElevation(25f);
                } else {
                    v.setBackground(normalBg);
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(160).start();
                    v.setElevation(4f);
                }
            }
        });

        Icon ic = new Icon(a, kind, accent);
        iconOut[0] = ic;
        box.addView(ic, new LinearLayout.LayoutParams(Math.round(h * 0.52f), Math.round(h * 0.52f)));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView lab = new TextView(a);
        labelOut[0] = lab;
        lab.setText(kind == RAM ? "RAM" : kind == DISK ? "STORAGE" : "INTERNET");
        lab.setTextColor(0xbbffffff);
        lab.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, h * 0.16f);
        lab.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        lab.setLetterSpacing(0.06f);
        lab.setSingleLine(true);
        col.addView(lab);
        TextView val = new TextView(a);
        val.setTextColor(0xffffffff);
        val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, h * 0.24f);
        val.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        val.setShadowLayer(4f, 0, 1f, 0xaa000000);
        val.setSingleLine(true);
        valueOut[0] = val;
        col.addView(val);
        Bar bar = new Bar(a, accent);          // every card has the same bar: usage, or how fast the line is
        barOut[0] = bar;
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Math.max(4, Math.round(h * 0.06f)));
        bp.topMargin = Math.round(h * 0.04f);
        col.addView(bar, bp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = Math.round(h * 0.10f);
        box.addView(col, cp);
        return box;
    }

    /** Active VPN, BIND_VPN_SERVICE, and DNS helper packages that RAM cleanup must never kill. */
    static java.util.Set<String> protectedNetPackages(Context c) {
        java.util.HashSet<String> keep = new java.util.HashSet<String>();
        keep.add("com.celzero.bravedns");
        keep.add("app.intra");
        keep.add("com.cloudflare.onedotonedotonedotone");
        keep.add("com.adguard.android");
        keep.add("com.wireguard.android");
        keep.add("de.blinkt.openvpn");
        keep.add("org.torproject.android");
        keep.add("com.tailscale.ipn");
        if (c == null) return keep;
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            int flags = android.os.Build.VERSION.SDK_INT >= 24 ? android.content.pm.PackageManager.MATCH_ALL : 0;
            java.util.List<android.content.pm.ResolveInfo> vpnServices =
                    pm.queryIntentServices(new android.content.Intent("android.net.VpnService"), flags);
            if (vpnServices != null) {
                for (android.content.pm.ResolveInfo ri : vpnServices) {
                    if (ri.serviceInfo != null && ri.serviceInfo.packageName != null) {
                        keep.add(ri.serviceInfo.packageName);
                    }
                }
            }
        } catch (Throwable ignore) {}
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                java.util.List<android.app.ActivityManager.RunningServiceInfo> rs = am.getRunningServices(100);
                if (rs != null) {
                    for (android.app.ActivityManager.RunningServiceInfo si : rs) {
                        if (si.service != null && si.service.getPackageName() != null && (si.foreground || si.clientCount > 0)) {
                            String cls = si.service.getClassName();
                            if (cls != null && (cls.contains("Vpn") || cls.contains("Dns"))) {
                                keep.add(si.service.getPackageName());
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
        return keep;
    }

    /** Tap on RAM: closes background apps the system lets us close, then says how much memory came free. */
    static void clearRam(final Activity a) {
        final long before = ram(a)[0];
        final java.util.Set<String> keepVpn = protectedNetPackages(a);
        android.widget.Toast.makeText(a, "Clearing RAM\u2026", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                long cacheFreed = 0;
                try {
                    // 1. background apps (Android 14+ only lets an app close its own; older Android closes others too)
                    android.app.ActivityManager am = (android.app.ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
                    String me = a.getPackageName();
                    for (int pass = 0; pass < 2; pass++) {
                        for (android.content.pm.ApplicationInfo ai : a.getPackageManager().getInstalledApplications(0)) {
                            if (me.equals(ai.packageName) || keepVpn.contains(ai.packageName)
                                    || (ai.flags & android.content.pm.ApplicationInfo.FLAG_PERSISTENT) != 0) continue;
                            try {
                                am.killBackgroundProcesses(ai.packageName);
                            } catch (Throwable ignore) {
                            }
                        }
                    }
                } catch (Throwable ignore) {
                }
                // 2. this app's own caches on disk
                cacheFreed += wipe(a.getCacheDir());
                try {
                    cacheFreed += wipe(a.getExternalCacheDir());
                } catch (Throwable ignore) {
                }
                final long cf = cacheFreed;
                // 2b. every picture cache and drawn bitmap, the web pages' memory, and a second sweep of other apps
                ClaudeImg.clearMemory();
                ClaudeWeather.clearCaches();
                try {
                    android.app.ActivityManager am2 = (android.app.ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
                    java.util.List<android.app.ActivityManager.RunningAppProcessInfo> rp = am2.getRunningAppProcesses();
                    if (rp != null) for (android.app.ActivityManager.RunningAppProcessInfo r : rp) {
                        if (r.pkgList == null || r.processName.equals(a.getPackageName())) continue;
                        for (String pk : r.pkgList) {
                            if (!pk.equals(a.getPackageName()) && !keepVpn.contains(pk)) am2.killBackgroundProcesses(pk);
                        }
                    }
                } catch (Throwable ignore) {
                }
                // 3. this app's memory: ask every part of it to drop what it can, then collect
                H.post(new Runnable() {
                    @Override public void run() {
                        try {
                            a.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
                            a.getApplication().onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
                            // (no WebStorage.deleteAllData(): it wipes the sites' saved sign-ins in localStorage / IndexedDB, and frees disk, not RAM)
                            android.webkit.WebView.clearClientCertPreferences(null);
                            ClaudeYt.trimMemory();
                        } catch (Throwable ignore) {
                        }
                    }
                });
                Runtime.getRuntime().gc();
                System.runFinalization();
                Runtime.getRuntime().gc();
                H.postDelayed(new Runnable() {
                    @Override public void run() {
                        long freed = Math.max(0, ram(a)[0] - before);
                        String msg = "RAM: " + (freed / (1024 * 1024)) + " MB freed \u00B7 " + gb(ram(a)[0]) + " free"
                                + (cf > 0 ? " \u00B7 " + (cf / (1024 * 1024)) + " MB cache cleared" : "");
                        if (android.os.Build.VERSION.SDK_INT >= 34 && freed < 50L * 1024 * 1024)
                            msg += "\nAndroid 14+ does not let apps close other apps; use Recents \u2192 Clear all for the rest.";
                        android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_LONG).show();
                    }
                }, 2000);
            }
        }).start();
    }

    /** Deletes the files under dir (not dir itself); returns the bytes removed. */
    private static long wipe(java.io.File dir) {
        if (dir == null || !dir.exists()) return 0;
        long n = 0;
        java.io.File[] fs = dir.listFiles();
        if (fs == null) return 0;
        for (java.io.File f : fs) {
            if (f.isDirectory()) n += wipe(f);
            long len = f.length();
            if (f.delete()) n += len;
        }
        return n;
    }

    /** Home row: RAM, storage and internet speed as three equal cards of height h, updated every second. */
    static View homeRow(final Activity a, int sh, int h) {
        final LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final TextView[] rv = new TextView[1], dv = new TextView[1], nv = new TextView[1];
        final TextView[] rl = new TextView[1], dl = new TextView[1], nl = new TextView[1];
        final Bar[] rb = new Bar[1], db = new Bar[1], nb = new Bar[1];
        final Icon[] ri = new Icon[1], di = new Icon[1], ni = new Icon[1];
        int gap = sh / 130, cw = Math.round(h * 2.9f);      // tighter cards: less empty room inside and between them
        View ramCard = card(a, h, RAM, rv, rl, rb, ri);
        ramCard.setContentDescription("RAM Cleaner");
        ramCard.setOnClickListener(new View.OnClickListener() {      // tap RAM to clear it
            @Override public void onClick(View v) {
                clearRam(a);
            }
        });
        ramCard.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_UP && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    clearRam(a);
                    return true;
                }
                return false;
            }
        });
        ramCardRef = ramCard;
        row.addView(ramCard, new LinearLayout.LayoutParams(cw, h));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cw, h);
        lp.leftMargin = gap;
        View diskCard = card(a, h, DISK, dv, dl, db, di);
        diskCard.setContentDescription("Storage Information");
        diskCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long[] d = disk();
                android.widget.Toast.makeText(a, "Storage: " + gb(d[0]) + " free of " + gb(d[1]), android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        diskCard.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_UP && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    v.performClick();
                    return true;
                }
                return false;
            }
        });
        diskCardRef = diskCard;
        row.addView(diskCard, lp);

        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(cw, h);
        lp2.leftMargin = gap;
        View netCard = card(a, h, NET, nv, nl, nb, ni);
        netCard.setContentDescription("Internet Speed");
        netCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                double s = speed();
                android.widget.Toast.makeText(a, "Current Speed: " + rate(s), android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        netCard.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_UP && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                    v.performClick();
                    return true;
                }
                return false;
            }
        });
        netCardRef = netCard;
        row.addView(netCard, lp2);
        H.post(new Runnable() {
            final long born = android.os.SystemClock.uptimeMillis();
            @Override public void run() {
                if (row.getTag() != null && !row.isAttachedToWindow()) return;      // Home was closed
                if (row.isAttachedToWindow()) row.setTag(1);
                else if (android.os.SystemClock.uptimeMillis() - born > 5000) return;   // never attached
                if (!ClaudeLife.visible || !row.isShown()) {
                    H.postDelayed(this, 10000);
                    return;
                }
                long[] r = ram(a), d = disk();
                rl[0].setText("RAM  ·  " + gb(r[1]));
                rv[0].setText(gb(r[0]) + " free");
                rb[0].used = r[1] > 0 ? 1f - (float) r[0] / r[1] : 0;
                rb[0].invalidate();
                dl[0].setText("STORAGE  ·  " + gb(d[1]));
                dv[0].setText(gb(d[0]) + " free");
                db[0].used = d[1] > 0 ? 1f - (float) d[0] / d[1] : 0;
                db[0].invalidate();
                double s = speed();
                nv[0].setText(rate(s));
                ni[0].needle = (float) Math.min(1.0, Math.log10(1 + s / 1024.0) / 4.0);     // 10 MB/s ~ full
                ni[0].invalidate();
                nb[0].used = ni[0].needle;
                nb[0].invalidate();
                H.postDelayed(this, 1000);
            }
        });
        return row;
    }

    // ------------------------------------------------------------------ speed chip in the Settings header
    /** Internet-speed chip (gauge icon + live speed) for the Settings drawer header, next to its title. */
    static View netChip(Activity a, int h) {
        return chip(a, h, NET);
    }

    static View ramChip(Activity a, int h) {
        return chip(a, h, RAM);
    }

    /** Squared glass field with a live reading: internet speed (NET) or free RAM (RAM), refreshed every second. */
    private static View chip(final Activity a, int h, final int kind) {
        final int accent = kind == RAM ? 0xff2563eb : 0xff0d9488;
        final LinearLayout box = new LinearLayout(a);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(h / 5, h / 10, h / 3, h / 10);
        box.setBackground(glass(accent, h * 0.5f, Math.max(1, h / 30)));          // round pill
        final Icon ic = new Icon(a, kind, accent);
        
        box.addView(ic, new LinearLayout.LayoutParams(Math.round(h * 0.92f), Math.round(h * 0.92f)));
        final TextView t = new TextView(a);
        t.setTextColor(0xffffffff);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, h * 0.32f);
        t.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        t.setShadowLayer(4f, 0, 1f, 0xcc000000);
        t.setSingleLine(true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.leftMargin = h / 8;
        box.addView(t, tp);
        if (kind == RAM) {
            box.setClickable(true);
            box.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    clearRam(a);
                }
            });
        }
        H.post(new Runnable() {
            final long born = android.os.SystemClock.uptimeMillis();
            @Override public void run() {
                if (box.getTag() != null && !box.isAttachedToWindow()) return;      // drawer closed
                if (box.isAttachedToWindow()) box.setTag(1);
                else if (android.os.SystemClock.uptimeMillis() - born > 5000) return;   // never attached
                if (!ClaudeLife.visible || !box.isShown()) {
                    H.postDelayed(this, 10000);
                    return;
                }
                if (kind == RAM) {
                    long[] r = ram(a);
                    String txt = gb(r[0]).replace(" GB", "") + " / " + gb(r[1]);
                    if (!txt.equals(String.valueOf(t.getText()))) t.setText(txt);
                } else {
                    double s = speed();
                    String txt = rate(s);
                    if (!txt.equals(String.valueOf(t.getText()))) t.setText(txt);
                    float nextNeedle = (float) Math.min(1.0, Math.log10(1 + s / 1024.0) / 4.0);
                    if (Math.abs(ic.needle - nextNeedle) > 0.01f) {
                        ic.needle = nextNeedle;
                        ic.invalidate();
                    }
                }
                H.postDelayed(this, 1000);
            }
        });
        return box;
    }

    /** Compact 3D/8D translucent glass System pill (RAM + ROM + Net speed) for Home top bar; tap to boost RAM. */
    static View compactPill(final Activity a, int h) {
        final float den = a.getResources().getDisplayMetrics().density;
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumWidth(Math.round(138 * den));
        box.setPadding(Math.round(11 * den), Math.round(4 * den), Math.round(13 * den), Math.round(4 * den));
        final float rad = Math.min(h * 0.34f, 18f * den);
        final ClaudeDomeDrawable normalBg = new ClaudeDomeDrawable(0xd60d1424, 0xcc162036, false, rad);
        final ClaudeDomeDrawable focusBg = new ClaudeDomeDrawable(0xe61e293b, 0xe0334155, true, rad);
        box.setBackground(normalBg);
        box.setElevation(8f * den);
        box.setFocusable(true);
        box.setClickable(true);
        box.setContentDescription("RAM, Storage and Speed Boost");

        final Icon ic = new Icon(a, RAM, 0xff38bdf8);
        int isz = Math.round(h * 0.44f);
        box.addView(ic, new LinearLayout.LayoutParams(isz, isz));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        final TextView top = new TextView(a);
        top.setTextColor(0xffffffff);
        top.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(10f * den, h * 0.165f));
        top.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        top.setSingleLine(true);
        top.setIncludeFontPadding(false);
        top.setShadowLayer(4f, 0f, 1f, 0xaa000000);
        col.addView(top);

        final TextView mid = new TextView(a);
        mid.setTextColor(0xffc4b5fd);
        mid.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(9f * den, h * 0.145f));
        mid.setSingleLine(true);
        mid.setIncludeFontPadding(false);
        col.addView(mid);

        final TextView sub = new TextView(a);
        sub.setTextColor(0xdd6ee7b7);
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(9f * den, h * 0.145f));
        sub.setSingleLine(true);
        sub.setIncludeFontPadding(false);
        col.addView(sub);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.leftMargin = Math.round(8 * den);
        box.addView(col, clp);

        box.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                v.setBackground(hasFocus ? focusBg : normalBg);
                v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(140).start();
            }
        });
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { clearRam(a); }
        });

        H.post(new Runnable() {
            final long born = android.os.SystemClock.uptimeMillis();
            @Override public void run() {
                if (box.getTag() != null && !box.isAttachedToWindow()) return;
                if (box.isAttachedToWindow()) box.setTag(1);
                else if (android.os.SystemClock.uptimeMillis() - born > 5000) return;
                if (!ClaudeLife.visible || !box.isShown()) {
                    H.postDelayed(this, 8000);
                    return;
                }
                long[] r = ram(a);
                long[] d = disk();
                top.setText("RAM " + gb(r[0]) + " free");
                mid.setText("ROM " + gb(d[0]) + " free");
                sub.setText("↓ " + rate(speed()) + " · Boost");
                H.postDelayed(this, 2000);
            }
        });
        return box;
    }
}
