package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.util.Random;

/**
 * Radio & Music background: an endless flight through space. Stars stream out of the centre, a nebula glows behind,
 * and an equaliser ring circles the station logo. Completely crash-proof and smooth on TV hardware.
 */
final class ClaudeCosmos extends View {

    // ------------------------------------------------------------------ 120 themes
    private static final String[] FIRST = {"Nebula", "Aurora", "Quasar", "Pulsar", "Supernova", "Andromeda", "Orion", "Cosmic Dust",
            "Event Horizon", "Milky Way", "Stardust", "Solar Flare", "Galaxy", "Comet Tail", "Dark Matter", "Wormhole", "Lunar", "Celestial",
            "Starlight", "Zodiac"};
    private static final String[] SECOND = {"Dream", "Drift", "Bloom", "Storm", "Glow", "Voyage"};
    static final int COUNT = FIRST.length * SECOND.length;       // 120

    static String name(int i) {
        i = ((i % COUNT) + COUNT) % COUNT;
        return FIRST[i % FIRST.length] + " " + SECOND[i / FIRST.length];
    }

    /** {deep background, nebula colour, accent, second accent} for theme i: golden-angle hues so neighbours never look alike. */
    static int[] palette(int i) {
        i = ((i % COUNT) + COUNT) % COUNT;
        float h = (i * 137.508f) % 360f;
        int style = i / FIRST.length;
        float sat = 0.62f + 0.06f * (style % 4), val = 0.95f;
        int deep = Color.HSVToColor(new float[] {(h + 200f) % 360f, 0.80f, 0.07f + 0.02f * (style % 3)});
        int neb = Color.HSVToColor(new float[] {h, sat, 0.42f});
        int acc = Color.HSVToColor(new float[] {(h + 25f) % 360f, sat, val});
        int acc2 = Color.HSVToColor(new float[] {(h + 150f + style * 12f) % 360f, 0.55f, val});
        return new int[] {0xff000000 | deep, 0xff000000 | neb, 0xff000000 | acc, 0xff000000 | acc2};
    }

    private static final String PREF = "stv_radio_cosmos";

    /** -1 = automatic (a new theme on every beat), else the chosen theme. */
    static int chosen(Context c) {
        try {
            return c.getSharedPreferences(PREF, 0).getInt("theme", -1);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** The chosen theme, cached so onDraw never reads the preferences (MIN_VALUE = not loaded yet). */
    private static volatile int chosenCache = Integer.MIN_VALUE;
    private int[] palA, palB;
    private int palAT = -1, palBT = -1;
    private final int[] locLo = new int[2], locMe = new int[2];

    static void choose(Context c, int t) {
        chosenCache = t;
        try {
            c.getSharedPreferences(PREF, 0).edit().putInt("theme", t).apply();
        } catch (Throwable ignore) {
        }
        if (live != null) live.applyChoice();
    }

    private static ClaudeCosmos live;

    // ------------------------------------------------------------------ view
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private final long t0 = SystemClock.uptimeMillis();
    private final float[] sx = new float[50], sy = new float[50], sz = new float[50];
    private final Path[] wavePaths = new Path[] { new Path(), new Path() };
    private int theme, prevTheme;
    private long themeAt;
    private long nextBeat;
    private float kick;              // 1 on a beat, fades out
    private int lastDeep = 0, lastNeb = 0;
    private Shader bgShader = null;

    /** What drives the scene: is music playing, and which view the equaliser ring circles (null = no ring). */
    interface Source {
        boolean live();
        View logo();
    }

    static final Source RADIO = new Source() {
        @Override public boolean live() {
            return ClaudeMode.radioLive();
        }

        @Override public View logo() {
            return ClaudeMode.radioLogo();
        }
    };

    private final Source src;

    ClaudeCosmos(Context c) {
        this(c, RADIO);
    }

    ClaudeCosmos(Context c, Source src) {
        super(c);
        this.src = src;
        try {
            setLayerType(View.LAYER_TYPE_NONE, null);
        } catch (Throwable ignore) {}
        for (int i = 0; i < sx.length; i++) seed(i, true);
        int ch = chosen(c);
        theme = prevTheme = ch >= 0 ? ch : rnd.nextInt(COUNT);
        themeAt = SystemClock.uptimeMillis() - 2000;
    }

    private void applyChoice() {
        int ch = chosen(getContext());
        if (ch >= 0) jump(ch);
    }

    private void jump(int t) {
        prevTheme = theme;
        theme = ((t % COUNT) + COUNT) % COUNT;
        themeAt = SystemClock.uptimeMillis();
        bgShader = null;
    }

    private void seed(int i, boolean anywhere) {
        sx[i] = rnd.nextFloat() * 2f - 1f;
        sy[i] = rnd.nextFloat() * 2f - 1f;
        sz[i] = anywhere ? 0.05f + rnd.nextFloat() : 1f;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        live = this;
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (live == this) live = null;
    }

    @Override protected void onDraw(Canvas c) {
        try {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis();
            float t = (now - t0) / 1000f;
            boolean on = src.live();
            if (chosenCache == Integer.MIN_VALUE) chosenCache = chosen(getContext());
            boolean auto = chosenCache < 0;

            // ---- beat: a musical tempo (~110 bpm with a little swing) while a station plays
            boolean beat = false;
            if (on) {
                if (now >= nextBeat) {
                    beat = true;
                    nextBeat = now + 450 + rnd.nextInt(250);
                }
            } else if (now >= nextBeat) {
                if (auto) jump(theme + 1);   // slow drift while nothing plays
                nextBeat = now + 6000;
            }
            if (beat) {
                kick = 1f;
                if (auto) jump(theme + 1);
            }
            kick *= on ? 0.90f : 0.95f;

            // ---- colours: cross-fade from the last theme over 0.35 s
            float f = Math.min(1f, (now - themeAt) / 350f);
            if (palAT != prevTheme || palA == null) { palA = palette(prevTheme); palAT = prevTheme; }
            if (palBT != theme || palB == null) { palB = palette(theme); palBT = theme; }
            int[] a = palA, b = palB;
            int deep = ClaudeGloss.mix(a[0], b[0], f), neb = ClaudeGloss.mix(a[1], b[1], f);
            int acc = ClaudeGloss.mix(a[2], b[2], f), acc2 = ClaudeGloss.mix(a[3], b[3], f);

            // ---- deep space background
            if (bgShader == null || deep != lastDeep || neb != lastNeb) {
                bgShader = new LinearGradient(0, 0, w, h, new int[] {deep, ClaudeGloss.mix(deep, neb, 0.35f), deep}, null, Shader.TileMode.CLAMP);
                lastDeep = deep;
                lastNeb = neb;
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xff000000);
            p.setShader(bgShader);
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            View logo = src.logo();
            float cx = w / 2f, cy = h * 0.42f, base = Math.min(w, h) * 0.17f;
            if (logo != null && logo.getWidth() > 0 && logo.isShown()) {
                int[] lo = locLo, me = locMe;
                logo.getLocationInWindow(lo);
                getLocationInWindow(me);
                cx = lo[0] - me[0] + logo.getWidth() / 2f;
                cy = lo[1] - me[1] + logo.getHeight() / 2f;
                base = logo.getWidth() * 0.5f;
            }

            // ---- gentle nebula glow
            float glowR = Math.min(w, h) * (0.60f + 0.08f * kick);
            p.setColor((0x25 << 24) | (neb & 0xffffff));
            c.drawCircle(cx, cy, glowR, p);

            // ---- endless star flight out of the centre (50 stars)
            float speed = (on ? 0.010f : 0.003f) * (1f + 2.5f * kick);
            float fov = Math.max(w, h) * 0.5f;
            for (int i = 0; i < sx.length; i++) {
                float z0 = sz[i];
                sz[i] -= speed;
                if (sz[i] <= 0.02f) {
                    seed(i, false);
                    continue;
                }
                float x = cx + sx[i] / sz[i] * fov, y = cy + sy[i] / sz[i] * fov;
                if (x < -20 || x > w + 20 || y < -20 || y > h + 20) {
                    seed(i, false);
                    continue;
                }
                float px = cx + sx[i] / z0 * fov, py = cy + sy[i] / z0 * fov;
                float br = Math.min(1f, 0.25f + (1f - sz[i]) * 1.3f);
                int col = i % 7 == 0 ? acc : (i % 11 == 0 ? acc2 : 0xffffffff);
                p.setColor(((int) (255 * br) << 24) | (col & 0xffffff));
                p.setStrokeWidth(Math.max(2f, 5f * (1f - sz[i])));
                p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(px, py, x, y, p);
            }

            // ---- pulse rings and equaliser ring around the logo
            float energy = on ? 0.55f + 0.45f * kick : 0.25f;
            p.setStyle(Paint.Style.STROKE);
            int bars = logo != null ? 36 : 0;
            for (int k = 0; k < (logo != null ? 2 : 0); k++) {
                float ph = ((t * (on ? 0.55f : 0.2f)) + k / 2f) % 1f;
                p.setStrokeWidth(Math.max(2f, base * 0.025f * (1 - ph)));
                p.setColor(((int) (150 * (1 - ph) * energy + 20) << 24) | (acc2 & 0xffffff));
                c.drawCircle(cx, cy, base * (1.25f + ph * 1.4f), p);
            }
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < bars; i++) {
                double ang = i * Math.PI * 2 / bars - Math.PI / 2;
                float v = (float) (0.2 + 0.8 * Math.abs(Math.sin(t * 3.1 + i * 0.47) * Math.cos(t * 1.7 + i * 0.13)));
                float len = base * (0.08f + 0.42f * v * energy);
                float r0 = base * 1.10f;
                float x0 = cx + (float) Math.cos(ang) * r0, y0 = cy + (float) Math.sin(ang) * r0;
                float x1 = cx + (float) Math.cos(ang) * (r0 + len), y1 = cy + (float) Math.sin(ang) * (r0 + len);
                p.setStrokeWidth(Math.max(3f, base * 0.045f));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(i % 2 == 0 ? (0xee << 24) | (acc & 0xffffff) : (0xcc << 24) | (acc2 & 0xffffff));
                c.drawLine(x0, y0, x1, y1, p);
            }

            // ---- sound waves along the bottom
            p.setStyle(Paint.Style.STROKE);
            for (int k = 0; k < 2; k++) {
                Path path = wavePaths[k];
                path.reset();
                float yb = h * (0.84f + k * 0.05f), amp = h * 0.03f * energy * (1 - k * 0.25f) + h * 0.004f;
                path.moveTo(0, yb);
                for (float x = 0; x <= w + 32; x += 32) path.lineTo(x, yb + (float) (Math.sin(x / (w / (5 + k)) * Math.PI * 2 - t * (2.4 + k)) * amp));
                p.setStrokeWidth(Math.max(2f, h * 0.004f));
                p.setColor(((110 - k * 25) << 24) | ((k % 2 == 0 ? acc : acc2) & 0xffffff));
                c.drawPath(path, p);
            }
            p.setStyle(Paint.Style.FILL);
        } catch (Throwable ignore) {
        }
        postInvalidateDelayed(src.live() ? 50 : 80);
    }

    static int listWidth(Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        return Math.min(dm.widthPixels, Math.round(480 * dm.density));
    }

    static void buildSettings(final Activity a, LinearLayout g) {
        try {
            final int cur = chosen(a);
            ClaudeSet.check(a, g, "Cosmic Theme: Auto", cur < 0 ? "Active" : "", cur < 0, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    choose(a, -1);
                    ClaudeSet.refresh(a);
                }
            });
            for (int i = 0; i < 6; i++) {
                final int idx = i;
                ClaudeSet.check(a, g, "Theme: " + name(i), cur == i ? "Active" : "", cur == i, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        choose(a, idx);
                        ClaudeSet.refresh(a);
                    }
                });
            }
        } catch (Throwable ignore) {}
    }
}
