package com.jio.jioplay.jiotvplustwo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * A round brand tile: coloured sphere, the real logo on it, and neon light that never stops moving: the three
 * parts of the logo flash one after another in their unique brand neon color, a brand gleam band sweeps across,
 * and a coloured dual-ring runs round the rim.
 */
final class ClaudeBrand extends Drawable {
    private final Bitmap bmp;
    private final Drawable vec;
    private final int c1, c2, r1, r2;
    private final int flashColor;
    private final float flashSpeed;
    private final float flashPhase;
    private final float frac;
    private final long t0 = SystemClock.uptimeMillis();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);

    ClaudeBrand(Bitmap logo, Drawable vector, int sphereTop, int sphereBottom, int ring1, int ring2, float logoFrac) {
        this(logo, vector, sphereTop, sphereBottom, ring1, ring2, ring1, 2.3f, 0f, logoFrac);
    }

    ClaudeBrand(Bitmap logo, Drawable vector, int sphereTop, int sphereBottom, int ring1, int ring2, int flashColor, float flashSpeed, float flashPhase, float logoFrac) {
        this.bmp = logo;
        this.vec = vector;
        this.c1 = sphereTop;
        this.c2 = sphereBottom;
        this.r1 = ring1;
        this.r2 = ring2;
        this.flashColor = flashColor;
        this.flashSpeed = flashSpeed;
        this.flashPhase = flashPhase;
        this.frac = logoFrac;
        p.setFilterBitmap(true);
        tint.setFilterBitmap(true);
    }

    private void logo(Canvas c, RectF dst, int tintColor) {
        if (bmp != null) {
            Paint q = tintColor == 0 ? p : tint;
            if (tintColor != 0) q.setColorFilter(new PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_ATOP));
            c.drawBitmap(bmp, null, dst, q);
            if (tintColor != 0) q.setColorFilter(null);
        } else if (vec != null) {
            vec.setBounds(Math.round(dst.left), Math.round(dst.top), Math.round(dst.right), Math.round(dst.bottom));
            if (tintColor != 0) vec.setColorFilter(new PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_ATOP));
            vec.draw(c);
            if (tintColor != 0) vec.setColorFilter(null);
        }
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float cx = b.exactCenterX(), cy = b.exactCenterY(), R = b.width() / 2f;
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;

        // The exact orb is rendered centered at (cx, cy)
        // With frac = 1.0f, size = 2 * R. Because the bitmap already has 25px transparent margins,
        // it NEVER overflows the tile bounds or gets clipped!
        float size = 2f * R * frac;
        RectF dst = new RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);

        c.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, R, Path.Direction.CW);
        c.clipPath(clip);

        // 1. Draw the exact 3D orb
        logo(c, dst, 0);

        // 2. A slow, soft glow in the brand colour over the whole logo (no hard-edged coloured blocks, so the logo stays clear)
        float ga = (float) (Math.sin(t * flashSpeed * 0.28f + flashPhase) * 0.5 + 0.5);
        ga = ga * ga;
        if (ga > 0.04f) logo(c, dst, ((int) (ga * 110) << 24) | (flashColor & 0x00ffffff));

        // 3. Sweeping specular light band across the tile in brand-tinted gleam
        float ph = ((t * (flashSpeed * 0.20f) + flashPhase) % 3.0f) / 3.0f;
        float bx = cx - R * 1.6f + ph * R * 3.6f;
        int gleamColor = ClaudeGloss.mix(flashColor, 0xffffffff, 0.65f);
        p.setShader(new LinearGradient(bx - R * 0.35f, cy - R * 0.5f, bx + R * 0.35f, cy + R * 0.5f,
                new int[] {0x00ffffff & gleamColor, (0x78 << 24) | (0x00ffffff & gleamColor), 0x00ffffff & gleamColor},
                new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(cx - R, cy - R, cx + R, cy + R, p);
        p.setShader(null);
        c.restore();

        // 4. Subtle outer rotating neon perimeter runner around the rim
        c.save();
        c.rotate((t * flashSpeed * 18f) + flashPhase * 30f, cx, cy);
        p.setStyle(Paint.Style.STROKE);
        p.setShader(new SweepGradient(cx, cy, new int[] {0x00ffffff & r1, r1, r2, 0x00ffffff & r2, 0x00ffffff & r1}, new float[] {0f, 0.25f, 0.5f, 0.75f, 1f}));
        p.setStrokeWidth(R * 0.06f);
        c.drawCircle(cx, cy, R - R * 0.02f, p);
        p.setShader(null);
        c.restore();
        p.setStyle(Paint.Style.FILL);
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
