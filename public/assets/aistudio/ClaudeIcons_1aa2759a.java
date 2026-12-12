package com.jio.jioplay.jiotvplustwo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.HashMap;

/**
 * Home tile logos, drawn in code (so they are sharp at any size, never pixelated): a modern glass square with a deep two-colour
 * body, a glossy top, a bright rim and a white symbol with a soft shadow. Every logo has its own colour.
 */
final class ClaudeIcons {
    private static final HashMap<String, Bitmap> CACHE = new HashMap<String, Bitmap>();

    private ClaudeIcons() { }

    /** A finished logo for one of the Home tile picture names, or null when that name is not drawn here. */
    static synchronized Bitmap forAsset(String asset, int size) {
        int[] col = colours(asset);
        if (col == null) return null;
        String key = asset + "@" + size;
        Bitmap b = CACHE.get(key);
        if (b == null) {
            try {
                b = draw(asset, size, col[0], col[1]);
                CACHE.put(key, b);
            } catch (Throwable t) {
                return null;
            }
        }
        return b;
    }

    private static int[] colours(String asset) {
        if ("logo_radio_exact.png".equals(asset)) return new int[] {0xFFFFB300, 0xFFD81B60};          // Radio & Music: amber into raspberry
        if ("logo_stv_exact.png".equals(asset)) return new int[] {0xFF448AFF, 0xFF1A237E};            // S.TV: bright blue into deep indigo
        if ("logo_iptv_exact.png".equals(asset)) return new int[] {0xFF18FFFF, 0xFF6200EA};           // IPTV: cyan into violet
        if ("logo_yttv_exact.png".equals(asset)) return new int[] {0xFFFF5252, 0xFF8E0000};           // YT TV: red into oxblood
        if ("logo_sott_exact.png".equals(asset)) return new int[] {0xFFFFE57F, 0xFFE65100};           // S.OTT: gold into burnt orange
        if ("logo_smusic_exact.png".equals(asset)) return new int[] {0xFF10B981, 0xFF064E3B};         // S.Music: emerald into deep jade
        if ("logo_music_player_exact.png".equals(asset)) return new int[] {0xFF64FFDA, 0xFF00695C};   // Music Player: mint into deep teal
        if ("logo_video_player_exact.png".equals(asset)) return new int[] {0xFFEA80FC, 0xFF4A148C};   // Video Player: orchid into purple
        return null;
    }

    private static Bitmap draw(String asset, int S, int c1, int c2) {
        Bitmap bmp = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        float rad = S * 0.22f;
        RectF all = new RectF(S * 0.02f, S * 0.02f, S * 0.98f, S * 0.98f);
        Path clip = new Path();
        clip.addRoundRect(all, rad, rad, Path.Direction.CW);

        // body: a deep two-colour glass
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, S, S, new int[] {c1, mix(c1, c2, 0.55f), c2}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(all, rad, rad, p);
        c.save();
        c.clipPath(clip);
        // light inside the glass: a soft bloom at the top left, a dark floor at the bottom
        p.setShader(new RadialGradient(S * 0.28f, S * 0.22f, S * 0.75f, new int[] {0x66FFFFFF, 0x1AFFFFFF, 0x00FFFFFF}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(all, p);
        p.setShader(new LinearGradient(0, S * 0.55f, 0, S, 0x00000000, 0x66000000, Shader.TileMode.CLAMP));
        c.drawRect(all, p);
        // the glossy cap: a bright reflection over the top half
        RectF cap = new RectF(S * 0.07f, S * 0.05f, S * 0.93f, S * 0.50f);
        p.setShader(new LinearGradient(0, cap.top, 0, cap.bottom, 0x88FFFFFF, 0x0CFFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(cap, rad * 0.8f, rad * 0.8f, p);
        // light bouncing up from the bottom edge
        RectF floor = new RectF(S * 0.12f, S * 0.80f, S * 0.88f, S * 0.97f);
        p.setShader(new LinearGradient(0, floor.top, 0, floor.bottom, 0x00FFFFFF, 0x44FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(floor, rad * 0.5f, rad * 0.5f, p);
        c.restore();
        p.setShader(null);

        // the symbol, white with a soft shadow
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(S * 0.028f, 0, S * 0.014f, 0x77000000);
        if ("logo_radio_exact.png".equals(asset)) radio(c, p, S);
        else if ("logo_stv_exact.png".equals(asset)) text(c, p, S, "S", "TV");
        else if ("logo_iptv_exact.png".equals(asset)) globe(c, p, S);
        else if ("logo_yttv_exact.png".equals(asset)) tv(c, p, S);
        else if ("logo_sott_exact.png".equals(asset)) clapper(c, p, S);
        else if ("logo_smusic_exact.png".equals(asset)) note(c, p, S);
        else if ("logo_music_player_exact.png".equals(asset)) note(c, p, S);
        else video(c, p, S);
        p.clearShadowLayer();

        // bright rim, with a thin dark line outside it
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(S * 0.012f);
        p.setShader(new LinearGradient(0, 0, 0, S, 0xCCFFFFFF, 0x33FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(all.left + S * 0.006f, all.top + S * 0.006f, all.right - S * 0.006f, all.bottom - S * 0.006f), rad, rad, p);
        p.setShader(null);
        return bmp;
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    // ---- the symbols ------------------------------------------------------------------------------------------------

    /** A retro radio: a body with a speaker, a dial and two knobs, and an aerial. */
    private static void radio(Canvas c, Paint p, int S) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(S * 0.026f);
        c.drawLine(S * 0.34f, S * 0.36f, S * 0.66f, S * 0.22f, p);                          // the aerial
        p.setStyle(Paint.Style.FILL);
        RectF body = new RectF(S * 0.18f, S * 0.36f, S * 0.82f, S * 0.76f);
        c.drawRoundRect(body, S * 0.07f, S * 0.07f, p);
        p.clearShadowLayer();
        p.setColor(0x55000000);                                                              // the speaker and dial are cut into the body
        c.drawRoundRect(new RectF(S * 0.24f, S * 0.43f, S * 0.56f, S * 0.69f), S * 0.04f, S * 0.04f, p);
        for (int i = 0; i < 4; i++) c.drawLine(S * (0.28f + i * 0.07f), S * 0.47f, S * (0.28f + i * 0.07f), S * 0.65f, p);
        p.setColor(0x66000000);
        c.drawCircle(S * 0.67f, S * 0.50f, S * 0.058f, p);
        c.drawCircle(S * 0.67f, S * 0.65f, S * 0.058f, p);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(S * 0.028f, 0, S * 0.014f, 0x77000000);
    }

    /** A big bold letter with a small tag under it. */
    private static void text(Canvas c, Paint p, int S, String big, String small) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        p.setTextSize(S * 0.60f);
        c.drawText(big, S * 0.5f, S * 0.62f, p);
        p.setTextSize(S * 0.15f);
        p.setLetterSpacing(0.18f);
        c.drawText(small + "+", S * 0.5f, S * 0.80f, p);
        p.setLetterSpacing(0f);
        p.setTypeface(Typeface.DEFAULT);
    }

    /** A globe with a play triangle: internet TV. */
    private static void globe(Canvas c, Paint p, int S) {
        float cx = S * 0.5f, cy = S * 0.5f, r = S * 0.27f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(S * 0.026f);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawCircle(cx, cy, r, p);
        c.drawOval(new RectF(cx - r * 0.45f, cy - r, cx + r * 0.45f, cy + r), p);
        c.drawLine(cx - r, cy, cx + r, cy, p);
        c.drawLine(cx, cy - r, cx, cy + r, p);
        c.drawArc(new RectF(cx - r, cy - r * 0.55f, cx + r, cy + r * 0.55f), 0, 180, false, p);
        p.setStyle(Paint.Style.FILL);
        p.clearShadowLayer();
        p.setColor(0xCC000000 | 0x4A148C);                                                   // a dark disc behind the triangle
        c.drawCircle(cx + r * 0.62f, cy + r * 0.62f, r * 0.50f, p);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(S * 0.02f, 0, S * 0.01f, 0x66000000);
        Path t = new Path();
        t.moveTo(cx + r * 0.46f, cy + r * 0.38f);
        t.lineTo(cx + r * 0.46f, cy + r * 0.86f);
        t.lineTo(cx + r * 0.90f, cy + r * 0.62f);
        t.close();
        c.drawPath(t, p);
    }

    /** A television with a play triangle and two aerials. */
    private static void tv(Canvas c, Paint p, int S) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(S * 0.026f);
        c.drawLine(S * 0.5f, S * 0.30f, S * 0.36f, S * 0.18f, p);
        c.drawLine(S * 0.5f, S * 0.30f, S * 0.64f, S * 0.18f, p);
        p.setStyle(Paint.Style.FILL);
        RectF scr = new RectF(S * 0.17f, S * 0.30f, S * 0.83f, S * 0.74f);
        c.drawRoundRect(scr, S * 0.08f, S * 0.08f, p);
        p.clearShadowLayer();
        p.setColor(0x66000000);
        c.drawRoundRect(new RectF(S * 0.22f, S * 0.35f, S * 0.78f, S * 0.69f), S * 0.05f, S * 0.05f, p);
        p.setColor(0xFFFFFFFF);
        Path t = new Path();
        t.moveTo(S * 0.45f, S * 0.43f);
        t.lineTo(S * 0.45f, S * 0.61f);
        t.lineTo(S * 0.61f, S * 0.52f);
        t.close();
        c.drawPath(t, p);
        p.setShadowLayer(S * 0.028f, 0, S * 0.014f, 0x77000000);
    }

    /** A film clapperboard with a star. */
    private static void clapper(Canvas c, Paint p, int S) {
        p.setStyle(Paint.Style.FILL);
        RectF base = new RectF(S * 0.2f, S * 0.42f, S * 0.8f, S * 0.76f);
        c.drawRoundRect(base, S * 0.05f, S * 0.05f, p);
        c.save();
        c.rotate(-12f, S * 0.2f, S * 0.40f);
        c.drawRoundRect(new RectF(S * 0.2f, S * 0.26f, S * 0.8f, S * 0.39f), S * 0.04f, S * 0.04f, p);       // the clapper arm
        c.restore();
        p.clearShadowLayer();
        p.setColor(0x66000000);
        c.save();
        c.rotate(-12f, S * 0.2f, S * 0.40f);
        for (int i = 0; i < 4; i++) c.drawRect(S * (0.28f + i * 0.14f), S * 0.26f, S * (0.34f + i * 0.14f), S * 0.39f, p);     // the stripes
        c.restore();
        // a star on the board
        p.setColor(0x77000000);
        Path st = new Path();
        float cx = S * 0.5f, cy = S * 0.60f, R = S * 0.10f, r = R * 0.45f;
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? R : r;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) st.moveTo(x, y); else st.lineTo(x, y);
        }
        st.close();
        c.drawPath(st, p);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(S * 0.028f, 0, S * 0.014f, 0x77000000);
    }

    /** A music note. */
    private static void note(Canvas c, Paint p, int S) {
        p.setStyle(Paint.Style.FILL);
        c.drawOval(new RectF(S * 0.24f, S * 0.56f, S * 0.44f, S * 0.72f), p);
        c.drawOval(new RectF(S * 0.54f, S * 0.48f, S * 0.74f, S * 0.64f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(S * 0.04f);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(S * 0.42f, S * 0.64f, S * 0.42f, S * 0.28f, p);
        c.drawLine(S * 0.72f, S * 0.56f, S * 0.72f, S * 0.22f, p);
        p.setStyle(Paint.Style.FILL);
        Path beam = new Path();
        beam.moveTo(S * 0.40f, S * 0.28f);
        beam.lineTo(S * 0.74f, S * 0.20f);
        beam.lineTo(S * 0.74f, S * 0.33f);
        beam.lineTo(S * 0.40f, S * 0.41f);
        beam.close();
        c.drawPath(beam, p);
    }

    /** A camera lens ring with a play triangle. */
    private static void video(Canvas c, Paint p, int S) {
        float cx = S * 0.5f, cy = S * 0.5f, r = S * 0.28f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(S * 0.045f);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        Path t = new Path();
        t.moveTo(cx - r * 0.30f, cy - r * 0.50f);
        t.lineTo(cx - r * 0.30f, cy + r * 0.50f);
        t.lineTo(cx + r * 0.52f, cy);
        t.close();
        c.drawPath(t, p);
    }
}
