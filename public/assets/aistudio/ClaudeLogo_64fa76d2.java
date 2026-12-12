package com.jio.jioplay.jiotvplustwo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/** Brand marks for the Home tiles (IPTV Plus, STV Plus, Radio & Music Plus), drawn on a 100 x 100 grid. */
final class ClaudeLogo extends Drawable {
    static final int IPTV = 0, STV = 1, RADIO = 2, YOUTUBE = 5, OFFLINE_MUSIC = 6, OFFLINE_VIDEO = 7, S_OTT = 8, S_ONLINE_MUSIC = 9, CINEMA = 10, GOOGLE_ACCOUNT = 11;
    private final int type;
    private final int color;
    private final int accent;
    private final int bg;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    ClaudeLogo(int type, int color, int accent) {
        this(type, color, accent, 0);
    }

    /** bg != 0: the mark sits on a round emblem of that colour. */
    ClaudeLogo(int type, int color, int accent, int bg) {
        this.type = type;
        this.color = color;
        this.accent = accent;
        this.bg = bg;
    }

    private void text(Canvas c, String t, float x, float y, float size) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD_ITALIC));
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(t, x, y, p);
    }

    // ------------------------------------------------------------------ neon brand marks (round emblems)
    private void gtext(Canvas c, String t, float x, float y, float size, int top, int bottom, int dark, float depth) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        p.setShader(null);
        p.setColor(dark);
        for (float d = depth; d > 0f; d -= 0.5f) c.drawText(t, x + d * 0.55f, y + d * 0.8f, p);   // extruded side
        p.setShader(new android.graphics.LinearGradient(0, y - size * 0.8f, 0, y, top, bottom, android.graphics.Shader.TileMode.CLAMP));
        c.drawText(t, x, y, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.7f);
        p.setColor(0x88ffffff);
        c.drawText(t, x, y, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void plus(Canvas c, float cx, float cy, float r, int c1, int c2) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.62f);
        p.setShader(new android.graphics.LinearGradient(cx - r, cy - r, cx + r, cy + r, c1, c2, android.graphics.Shader.TileMode.CLAMP));
        c.drawLine(cx - r, cy, cx + r, cy, p);
        c.drawLine(cx, cy - r, cx, cy + r, p);
        p.setShader(null);
        p.setStrokeWidth(0.8f);
        p.setColor(0xccffffff);
        c.drawLine(cx - r, cy, cx + r, cy, p);
        c.drawLine(cx, cy - r, cx, cy + r, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void neon(Canvas c, android.graphics.Rect b) {
        float w = b.width(), cx = b.exactCenterX(), cy = b.exactCenterY();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, 0xff0c1538, 0xff1c0e44, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, w / 2f, p);
        p.setShader(null);
        c.save();
        c.translate(b.left, b.top);
        c.scale(w / 100f, b.height() / 100f);
        // faint tech grid
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.35f);
        p.setColor(0x3340a0ff);
        for (int i = 10; i < 100; i += 16) {
            c.drawLine(i, 8, i, 92, p);
            c.drawLine(8, i, 92, i, p);
        }
        if (type == IPTV) {
            gtext(c, "IPTV", 37f, 60f, 25f, 0xff6df0ff, 0xffb04dff, 0xff1a1f7a, 3.2f);
            plus(c, 80f, 49f, 8.5f, 0xff58f0ff, 0xffd24dff);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffffffff);
            Path tri = new Path();
            tri.moveTo(78.2f, 45.6f);
            tri.lineTo(78.2f, 52.4f);
            tri.lineTo(83.6f, 49f);
            tri.close();
            c.drawPath(tri, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(0xff7df3ff);
            for (int i = 0; i < 3; i++) {
                float r = 5f + i * 4.2f;
                c.drawArc(new RectF(80f - r, 32f - r, 80f + r, 32f + r), 200, 70, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.6f);
            p.setColor(0xffcfe6ff);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("ENTERTAINMENT HUB", 50f, 78f, p);
        } else if (type == STV) {
            // wire globe with a dish
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.9f);
            p.setColor(0xff4fd0ff);
            c.drawCircle(50f, 34f, 21f, p);
            c.drawOval(new RectF(36f, 13f, 64f, 55f), p);
            c.drawOval(new RectF(43f, 13f, 57f, 55f), p);
            c.drawLine(29f, 34f, 71f, 34f, p);
            c.drawArc(new RectF(30f, 22f, 70f, 46f), 0, 180, false, p);
            p.setStrokeWidth(2.4f);
            p.setColor(0xffa9ecff);
            c.drawArc(new RectF(34f, 24f, 58f, 50f), 20, 200, false, p);
            c.drawLine(46f, 38f, 62f, 24f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(63f, 23f, 2.6f, p);
            gtext(c, "S.TV", 50f, 73f, 25f, 0xffffe45a, 0xffff6a1a, 0xff1f4fbf, 2.8f);
            // STV+ badge
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xff101a40);
            c.drawRoundRect(new RectF(30f, 79f, 70f, 91f), 4f, 4f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f);
            p.setColor(0xff66e0ff);
            c.drawRoundRect(new RectF(30f, 79f, 70f, 91f), 4f, 4f, p);
            gtext(c, "STV+", 50f, 89f, 10f, 0xffffe45a, 0xffff8a1a, 0xff0a1240, 0.6f);
        } else if (type == CINEMA) {
            // S.Cinema+ 3D Neon Emblem
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f);
            p.setColor(0xfffb7185);
            c.drawRoundRect(new RectF(16f, 16f, 84f, 50f), 8f, 8f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xfffda4af);
            for (float x = 22f; x < 80f; x += 11f) {
                c.drawRect(x, 19f, x + 5f, 24f, p);
                c.drawRect(x, 42f, x + 5f, 47f, p);
            }
            Path tri = new Path();
            tri.moveTo(46f, 27f);
            tri.lineTo(46f, 39f);
            tri.lineTo(58f, 33f);
            tri.close();
            p.setColor(0xffffffff);
            c.drawPath(tri, p);
            gtext(c, "CINEMA", 50f, 72f, 20f, 0xfffb7185, 0xffe11d48, 0xff4c0519, 2.8f);
            plus(c, 84f, 62f, 6.5f, 0xfff43f5e, 0xffffffff);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.2f);
            p.setColor(0xfffda4af);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("MOVIES • 24x7 BINGE", 50f, 88f, p);
        } else if (type == YOUTUBE) {
            // Round 3D sphere matching Jio TV circular styling
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffdc2626);
            c.drawCircle(50f, 34f, 20f, p);
            p.setColor(0xffffffff);
            Path tri = new Path();
            tri.moveTo(44f, 24f);
            tri.lineTo(44f, 44f);
            tri.lineTo(60f, 34f);
            tri.close();
            c.drawPath(tri, p);
            gtext(c, "YT TV", 50f, 72f, 22f, 0xffff4d4d, 0xffdc2626, 0xff7f1d1d, 2.8f);
            plus(c, 84f, 60f, 6.5f, 0xffff4d4d, 0xffffffff);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.2f);
            p.setColor(0xfffee2e2);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("STREAM & MUSIC", 50f, 88f, p);
        } else if (type == OFFLINE_MUSIC) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f);
            p.setColor(0xff38bdf8);
            c.drawArc(new RectF(24f, 12f, 76f, 64f), 180, 180, false, p);
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(18f, 34f, 30f, 56f), 5f, 5f, p);
            c.drawRoundRect(new RectF(70f, 34f, 82f, 56f), 5f, 5f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(0xff7dd3fc);
            c.drawLine(42f, 34f, 42f, 48f, p);
            c.drawLine(50f, 26f, 50f, 52f, p);
            c.drawLine(58f, 34f, 58f, 48f, p);
            gtext(c, "MUSIC", 50f, 72f, 20f, 0xff38bdf8, 0xff0284c7, 0xff082f49, 2.8f);
            plus(c, 84f, 60f, 6.5f, 0xff38bdf8, 0xffbae6fd);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.2f);
            p.setColor(0xffe0f2fe);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("LOCAL AUDIO", 50f, 88f, p);
        } else if (type == OFFLINE_VIDEO) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f);
            p.setColor(0xffa78bfa);
            c.drawRoundRect(new RectF(16f, 16f, 84f, 54f), 8f, 8f, p);
            c.drawLine(16f, 28f, 84f, 28f, p);
            c.drawLine(34f, 16f, 42f, 28f, p);
            c.drawLine(54f, 16f, 62f, 28f, p);
            Path tri = new Path();
            tri.moveTo(45f, 34f);
            tri.lineTo(45f, 48f);
            tri.lineTo(59f, 41f);
            tri.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffc4b5fd);
            c.drawPath(tri, p);
            gtext(c, "VIDEO", 50f, 72f, 20f, 0xffa78bfa, 0xff7c3aed, 0xff2e1065, 2.8f);
            plus(c, 84f, 60f, 6.5f, 0xffa78bfa, 0xffede9fe);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.2f);
            p.setColor(0xffede9fe);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("LOCAL 4K/MKV", 50f, 88f, p);
        } else if (type == S_OTT) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f);
            p.setColor(0xfffbbf24);
            c.drawRoundRect(new RectF(20f, 16f, 80f, 50f), 8f, 8f, p);
            c.drawLine(20f, 26f, 80f, 26f, p);
            c.drawLine(34f, 16f, 42f, 26f, p);
            c.drawLine(56f, 16f, 64f, 26f, p);
            Path tri = new Path();
            tri.moveTo(46f, 32f);
            tri.lineTo(46f, 44f);
            tri.lineTo(58f, 38f);
            tri.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffef4444);
            c.drawPath(tri, p);
            gtext(c, "OTT+MUSIC", 50f, 72f, 15f, 0xfffbbf24, 0xff10b981, 0xff064e3b, 2.4f);
            plus(c, 84f, 60f, 6.5f, 0xfffbbf24, 0xffffffff);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.0f);
            p.setColor(0xfffef3c7);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("ALL OTT & MUSIC", 50f, 88f, p);
        } else if (type == S_ONLINE_MUSIC) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f);
            p.setColor(0xff34d399);
            for (int i = 0; i < 3; i++) {
                float r = 10f + i * 5.5f;
                c.drawArc(new RectF(50f - r, 32f - r, 50f + r, 32f + r), 140, 80, false, p);
                c.drawArc(new RectF(50f - r, 32f - r, 50f + r, 32f + r), -40, 80, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xffa78bfa);
            c.drawCircle(44f, 38f, 4.5f, p);
            c.drawCircle(56f, 34f, 4.5f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(0xffc4b5fd);
            c.drawLine(48f, 38f, 48f, 20f, p);
            c.drawLine(60f, 34f, 60f, 16f, p);
            c.drawLine(48f, 20f, 60f, 16f, p);
            gtext(c, "S.MUSIC", 50f, 72f, 19f, 0xff34d399, 0xff10b981, 0xff064e3b, 2.8f);
            plus(c, 84f, 60f, 6.5f, 0xff34d399, 0xffffffff);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.2f);
            p.setColor(0xffd1fae5);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("ONLINE STREAMING", 50f, 88f, p);
        } else if (type == GOOGLE_ACCOUNT) {
            // Google Account Emblem in neon
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f);
            p.setColor(0xff4285f4);
            c.drawCircle(50f, 28f, 12f, p);
            c.drawArc(new RectF(24f, 36f, 76f, 72f), 180, 180, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xff34a853);
            c.drawCircle(50f, 28f, 9f, p);
            gtext(c, "ACCOUNTS", 50f, 72f, 16f, 0xff4285f4, 0xffea4335, 0xff1e3a8a, 2.6f);
            plus(c, 84f, 60f, 6.5f, 0xff4285f4, 0xffffffff);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(5.0f);
            p.setColor(0xffe0f2fe);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText("GOOGLE / MICROG", 50f, 88f, p);
        } else {
            // equaliser bars behind the words
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(2.2f);
            float[] hs = {5, 9, 14, 8, 16, 11, 19, 12, 17, 9, 14, 7, 10, 5};
            for (int i = 0; i < hs.length; i++) {
                float x = 14f + i * 5.7f;
                p.setShader(new android.graphics.LinearGradient(0, 38f - hs[i], 0, 38f + hs[i], 0xff57f0ff, 0xffc04dff, android.graphics.Shader.TileMode.CLAMP));
                c.drawLine(x, 38f - hs[i], x, 38f + hs[i], p);
            }
            p.setShader(null);
            gtext(c, "RADIO", 50f, 62f, 21f, 0xff9bff63, 0xff1ad8d0, 0xff0b4a6e, 2.6f);
            gtext(c, "MUSIC", 43f, 84f, 21f, 0xffff62ee, 0xff7a4dff, 0xff2a1470, 2.6f);
            plus(c, 83f, 74f, 6.5f, 0xffff7af0, 0xff8a6bff);
        }
        c.restore();
        // neon rim
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * 0.028f);
        p.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, 0xff4de3ff, 0xffd24dff, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, w / 2f - w * 0.014f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    @Override public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        if (bg != 0) {
            neon(c, b);
            return;
        }
        if (bg != 0) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, ClaudeGloss.mix(bg, 0xffffffff, 0.22f), ClaudeGloss.mix(bg, 0xff000000, 0.38f), android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(b.exactCenterX(), b.exactCenterY(), b.width() / 2f, p);
            p.setShader(null);
        }
        float k = bg != 0 ? 0.74f : 1f;
        c.save();
        c.translate(b.left + b.width() * (1f - k) / 2f, b.top + b.height() * (1f - k) / 2f);
        c.scale(b.width() * k / 100f, b.height() * k / 100f);
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (type == IPTV) {
            // play button in a ring, wordmark underneath
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6f);
            c.drawCircle(50, 36, 24, p);
            Path tri = new Path();
            tri.moveTo(42, 24);
            tri.lineTo(42, 48);
            tri.lineTo(63, 36);
            tri.close();
            p.setStyle(Paint.Style.FILL);
            c.drawPath(tri, p);
            text(c, "IPTV", 43, 88, 27f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == STV) {
            // satellite dish with signal arcs, wordmark underneath
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6f);
            RectF dish = new RectF(22, 14, 62, 54);
            c.drawArc(dish, 20, 200, false, p);
            c.drawLine(42, 34, 66, 14, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(68, 12, 4.5f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4f);
            c.drawArc(new RectF(60, 20, 82, 42), -60, 90, false, p);
            c.drawArc(new RectF(56, 14, 90, 48), -60, 90, false, p);
            text(c, "STV", 42, 88, 29f);
            p.setColor(accent);
            text(c, "+", 87, 78, 24f);
        } else if (type == CINEMA) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            c.drawRoundRect(new RectF(16, 16, 84, 54), 8, 8, p);
            text(c, "CINEMA", 48, 88, 16f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == YOUTUBE) {
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(20, 18, 80, 52), 10, 10, p);
            p.setColor(0xffffffff);
            Path tri = new Path();
            tri.moveTo(43, 25);
            tri.lineTo(43, 45);
            tri.lineTo(61, 35);
            tri.close();
            c.drawPath(tri, p);
            p.setColor(color);
            text(c, "YT TV", 48, 88, 19f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == OFFLINE_MUSIC) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            c.drawArc(new RectF(24, 12, 76, 64), 180, 180, false, p);
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(18, 34, 30, 56), 4, 4, p);
            c.drawRoundRect(new RectF(70, 34, 82, 56), 4, 4, p);
            text(c, "MUSIC", 48, 88, 18f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == OFFLINE_VIDEO) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            c.drawRoundRect(new RectF(16, 16, 84, 54), 8, 8, p);
            text(c, "VIDEO", 48, 88, 18f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == S_OTT) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            c.drawRoundRect(new RectF(18, 16, 82, 52), 8, 8, p);
            text(c, "S.OTT", 48, 88, 18f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == S_ONLINE_MUSIC) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            c.drawCircle(50, 34, 20, p);
            text(c, "S.MUSIC", 48, 88, 16f);
            p.setColor(accent);
            text(c, "+", 88, 78, 24f);
        } else if (type == GOOGLE_ACCOUNT) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            c.drawCircle(50, 30, 13, p);
            c.drawArc(new RectF(24, 40, 76, 74), 180, 180, false, p);
            text(c, "ACCOUNTS", 50, 88, 14f);
            p.setColor(accent);
            text(c, "+", 88, 78, 22f);
        } else {
            // music note inside radio waves
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            for (int i = 0; i < 2; i++) {
                float r = 22 + i * 13;
                c.drawArc(new RectF(50 - r, 50 - r, 50 + r, 50 + r), 145, 70, false, p);
                c.drawArc(new RectF(50 - r, 50 - r, 50 + r, 50 + r), -35, 70, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            c.drawOval(new RectF(36, 56, 54, 70), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5.5f);
            c.drawLine(52, 62, 52, 28, p);
            Path flag = new Path();
            flag.moveTo(52, 28);
            flag.cubicTo(60, 30, 68, 34, 66, 46);
            c.drawPath(flag, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(accent);
            text(c, "+", 82, 86, 26f);
        }
        c.restore();
    }

    @Override public void setAlpha(int a) {
        p.setAlpha(a);
    }

    @Override public void setColorFilter(ColorFilter f) {
        p.setColorFilter(f);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
