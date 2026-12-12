package com.jio.jioplay.jiotvplustwo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Glossy "3D" button background: vertical gradient, top highlight and a soft rim. Oval or pill/rounded. */
public final class ClaudeGloss extends Drawable {
    private final int color;
    private final boolean oval;
    private final float radius;   // < 0 : full pill
    private boolean soft;         // soft = no big white highlight (text stays readable)
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ClaudeGloss(int color, boolean oval, float radius) {
        this.color = color;
        this.oval = oval;
        this.radius = radius;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(2.5f);
        rim.setColor(0x66ffffff);
    }

    public ClaudeGloss soft() {
        soft = true;
        return this;
    }

    public static int mix(int c, int to, float t) {
        int a = (c >>> 24) & 255;
        int r = (int) (((c >> 16) & 255) * (1 - t) + ((to >> 16) & 255) * t);
        int g = (int) (((c >> 8) & 255) * (1 - t) + ((to >> 8) & 255) * t);
        int b = (int) ((c & 255) * (1 - t) + (to & 255) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override public void draw(Canvas cv) {
        Rect b = getBounds();
        RectF r = new RectF(b);
        r.inset(1.5f, 1.5f);
        float w = r.width(), h = r.height();
        float rx = oval ? 0 : (radius < 0 ? h / 2f : radius);
        int top = mix(color, 0xffffffff, soft ? 0.14f : 0.30f), bot = mix(color, 0xff000000, 0.28f);
        base.setShader(new LinearGradient(0, r.top, 0, r.bottom, new int[] {top, color, bot}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        shape(cv, r, rx, base);
        // lower inner shadow band
        RectF sr = new RectF(r.left, r.top + h * 0.62f, r.right, r.bottom);
        shade.setShader(new LinearGradient(0, sr.top, 0, sr.bottom, 0x00000000, 0x33000000, Shader.TileMode.CLAMP));
        cv.save();
        android.graphics.Path clip = new android.graphics.Path();
        if (oval) clip.addOval(r, android.graphics.Path.Direction.CW); else clip.addRoundRect(r, rx, rx, android.graphics.Path.Direction.CW);
        cv.clipPath(clip);
        cv.drawRect(sr, shade);
        cv.restore();
        // top gloss
        RectF hr = new RectF(r.left + w * 0.09f, r.top + h * 0.045f, r.right - w * 0.09f, r.top + h * 0.50f);
        hi.setShader(new LinearGradient(0, hr.top, 0, hr.bottom, soft ? 0x30ffffff : 0xaaffffff, 0x00ffffff, Shader.TileMode.CLAMP));
        if (oval) cv.drawOval(hr, hi); else cv.drawRoundRect(hr, rx * 0.85f, rx * 0.85f, hi);
        shape(cv, r, rx, rim);
    }

    private void shape(Canvas cv, RectF r, float rx, Paint p) {
        if (oval) cv.drawOval(r, p); else cv.drawRoundRect(r, rx, rx, p);
    }

    @Override public void getOutline(android.graphics.Outline o) {
        Rect b = getBounds();
        if (oval) o.setOval(b.left, b.top, b.right, b.bottom);
        else o.setRoundRect(b, radius < 0 ? b.height() / 2f : radius);
    }

    @Override public void setAlpha(int a) { base.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { base.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
