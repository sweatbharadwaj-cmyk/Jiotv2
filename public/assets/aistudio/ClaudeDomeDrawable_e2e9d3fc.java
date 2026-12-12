package com.jio.jioplay.jiotvplustwo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/**
 * 3D Glossy Pipeline Glass Dome Pill Drawable.
 * 
 * Combines:
 * 1. Home Screen Pipeline 3D Glass Bar (horizontal brand gradient, darker underside 3D depth, bevelled 3D rim)
 * 2. ALEAPP Forensics Suite Dome Buttons (drop shadow, radial specular highlight, upper gloss capsule, corner glint, glowing halo ring)
 * 3. Smooth living Aurora Jewel color shifting when aurora mode is enabled.
 */
public final class ClaudeDomeDrawable extends Drawable {
    private static final int[][] AURORA_PAL = {
        {0xd40284c7, 0xd42563eb}, // Sapphire Blue
        {0xd40891b2, 0xd406b6d4}, // Cyan Aqua
        {0xd4059669, 0xd414b8a6}, // Sea Emerald Teal
        {0xd40284c7, 0xd44f46e5}, // Ocean Indigo
        {0xd44f46e5, 0xd47c3aed}, // Cobalt Violet
        {0xd47c3aed, 0xd4c026d3}, // Royal Amethyst
        {0xd4c026d3, 0xd4db2777}, // Orchid Magenta
        {0xd4e11d48, 0xd4f43f5e}, // Rose Coral
        {0xd4db2777, 0xd48b5cf6}, // Berry Plum
        {0xd42563eb, 0xd406b6d4}  // Electric Azure
    };

    private int c1, c2;
    private boolean checked;
    private boolean pressed;
    private boolean focused;
    private boolean hovered;
    private boolean aurora;
    private float phaseOffset;
    private float radius = -1f; // < 0 : full pill (h / 2)
    private final Runnable auroraTick = new Runnable() {
        @Override public void run() {
            invalidateSelf();
        }
    };

    private final Paint pShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBody = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDepth = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRim = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ClaudeDomeDrawable(int color, boolean checked) {
        this(color, lighter(color, 1.25f), checked, -1f);
    }

    public ClaudeDomeDrawable(int color, boolean checked, float radius) {
        this(color, lighter(color, 1.25f), checked, radius);
    }

    public ClaudeDomeDrawable(int c1, int c2, boolean checked, float radius) {
        this.c1 = c1;
        this.c2 = c2;
        this.checked = checked;
        this.radius = radius;

        pRim.setStyle(Paint.Style.STROKE);
        pGlow.setStyle(Paint.Style.STROKE);
        pArc.setStyle(Paint.Style.STROKE);
        pArc.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setChecked(boolean c) {
        if (this.checked == c) return;
        this.checked = c;
        invalidateSelf();
    }

    public void setPressed(boolean p) {
        if (this.pressed == p) return;
        this.pressed = p;
        invalidateSelf();
    }

    public void setFocused(boolean f) {
        if (this.focused == f) return;
        this.focused = f;
        invalidateSelf();
    }

    public void setHovered(boolean h) {
        if (this.hovered == h) return;
        this.hovered = h;
        invalidateSelf();
    }

    public void setColor(int color) {
        int next2 = lighter(color, 1.25f);
        if (this.c1 == color && this.c2 == next2) return;
        this.c1 = color;
        this.c2 = next2;
        invalidateSelf();
    }

    public void setColors(int c1, int c2) {
        if (this.c1 == c1 && this.c2 == c2) return;
        this.c1 = c1;
        this.c2 = c2;
        invalidateSelf();
    }

    public ClaudeDomeDrawable withAurora(float phaseOffset) {
        this.aurora = true;
        this.phaseOffset = phaseOffset;
        return this;
    }

    public ClaudeDomeDrawable setAurora(boolean on, float phaseOffset) {
        this.aurora = on;
        this.phaseOffset = phaseOffset;
        if (!on) unscheduleSelf(auroraTick);
        invalidateSelf();
        return this;
    }

    public static int lighter(int c, float factor) {
        int a = (c >>> 24) & 255;
        int r = Math.min(255, (int) (((c >> 16) & 255) * factor));
        int g = Math.min(255, (int) (((c >> 8) & 255) * factor));
        int b = Math.min(255, (int) ((c & 255) * factor));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int darker(int c, float factor) {
        int a = (c >>> 24) & 255;
        int r = (int) (((c >> 16) & 255) * factor);
        int g = (int) (((c >> 8) & 255) * factor);
        int b = (int) ((c & 255) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int c, int alpha) {
        return (alpha << 24) | (c & 0x00ffffff);
    }

    @Override
    public void draw(Canvas cv) {
        Rect b = getBounds();
        if (b.width() <= 4 || b.height() <= 4) return;

        RectF face = new RectF(b);
        face.inset(3.5f, 3.0f);

        if (pressed) {
            face.offset(0f, 1.8f);
        } else if (checked) {
            face.offset(0f, -2.5f); // Lifted off surface when selected
        }

        float w = face.width();
        float h = face.height();
        float rad = (radius < 0) ? (h / 2f) : Math.min(radius, h / 2f);
        if (w <= 0 || h <= 0) return;

        // 1. Soft Drop Shadow underneath (Sit above surface)
        Path shPath = new Path();
        if (checked && !pressed) {
            float[][] shadows = {{5.5f, 70, 2.0f}, {3.8f, 100, 1.2f}, {2.2f, 130, 0.5f}};
            for (float[] s : shadows) {
                float dy = s[0], grow = s[2];
                int a = (int) s[1];
                pShadow.setColor(withAlpha(0x000000, a));
                shPath.reset();
                RectF sr = new RectF(face.left - grow, face.top + dy - grow * 0.3f, face.right + grow, face.bottom + dy + grow);
                shPath.addRoundRect(sr, rad + grow, rad + grow, Path.Direction.CW);
                cv.drawPath(shPath, pShadow);
            }
        } else {
            float[][] shadows = {{4.0f, 70, 1.4f}, {2.4f, 105, 0.5f}};
            for (float[] s : shadows) {
                float dy = s[0], grow = s[2];
                int a = (int) (pressed ? s[1] / 2 : s[1]);
                pShadow.setColor(withAlpha(0x000000, a));
                shPath.reset();
                RectF sr = new RectF(face.left - grow, face.top + dy - grow * 0.3f, face.right + grow, face.bottom + dy + grow);
                shPath.addRoundRect(sr, rad + grow, rad + grow, Path.Direction.CW);
                cv.drawPath(shPath, pShadow);
            }
        }

        int dc1 = c1, dc2 = c2;
        if (aurora) {
            long now = SystemClock.uptimeMillis();
            int n = AURORA_PAL.length;
            float u = ((now % 18000L) / 18000f) * n + phaseOffset;
            float wrap = u - (float) Math.floor(u / n) * n;
            int i0 = ((int) wrap) % n;
            int i1 = (i0 + 1) % n;
            float frac = wrap - (float) Math.floor(wrap);
            int ac1 = ClaudeGloss.mix(AURORA_PAL[i0][0], AURORA_PAL[i1][0], frac);
            int ac2 = ClaudeGloss.mix(AURORA_PAL[i0][1], AURORA_PAL[i1][1], frac);
            int a1 = (c1 >>> 24) & 255;
            int a2 = (c2 >>> 24) & 255;
            dc1 = withAlpha(ClaudeGloss.mix(c1 | 0xff000000, ac1 | 0xff000000, 0.56f), Math.max(a1, 172));
            dc2 = withAlpha(ClaudeGloss.mix(c2 | 0xff000000, ac2 | 0xff000000, 0.56f), Math.max(a2, 164));
        }

        if (hovered && !pressed) {
            dc1 = lighter(dc1, 1.12f);
            dc2 = lighter(dc2, 1.12f);
        } else if (pressed) {
            dc1 = withAlpha(ClaudeGloss.mix(dc1 | 0xff000000, 0xffffffff, 0.16f), Math.min(255, ((dc1 >>> 24) & 255) + 20));
            dc2 = withAlpha(ClaudeGloss.mix(dc2 | 0xff000000, 0xff000000, 0.12f), Math.min(255, ((dc2 >>> 24) & 255) + 20));
        }

        // 2. Active Glowing Halo Ring (when checked, focused, or hovered)
        if (checked || focused || hovered) {
            int glowColor = focused ? 0xff22d3ee : (hovered ? 0xff7dd3fc : lighter(dc1, 1.45f));
            float[][] rings = focused
                    ? new float[][]{{7.5f, 125}, {4.0f, 235}}
                    : (hovered && !checked ? new float[][]{{5.5f, 70}, {2.8f, 145}} : new float[][]{{6.5f, 95}, {3.6f, 185}});
            for (float[] r : rings) {
                pGlow.setStrokeWidth(r[0]);
                pGlow.setColor(withAlpha(glowColor, (int) r[1]));
                RectF gr = new RectF(face.left - 1.5f, face.top - 1.5f, face.right + 1.5f, face.bottom + 1.5f);
                cv.drawRoundRect(gr, rad + 1.5f, rad + 1.5f, pGlow);
            }
        }

        Path facePath = new Path();
        facePath.addRoundRect(face, rad, rad, Path.Direction.CW);

        // 3. Body: Horizontal Brand Gradient (matching NeonPill in ClaudeHome)
        pBody.setStyle(Paint.Style.FILL);
        pBody.setShader(new LinearGradient(face.left, face.top, face.right, face.bottom, dc1, dc2, Shader.TileMode.CLAMP));
        cv.drawPath(facePath, pBody);

        // 4. 8D/3D Underside Convex Depth + Curved Crystal Top Meniscus + Bottom Caustic + Single Outer Rim
        cv.save();
        cv.clipPath(facePath);
        pDepth.setStyle(Paint.Style.FILL);
        pDepth.setShader(new LinearGradient(0, face.top + h * 0.42f, 0, face.bottom,
                0x00000000, pressed ? 0x62000000 : 0x44000000, Shader.TileMode.CLAMP));
        cv.drawRect(face.left, face.top + h * 0.42f, face.right, face.bottom, pDepth);
        pDepth.setShader(null);
        float menH = Math.max(4f, h * 0.14f);
        pGloss.setShader(new LinearGradient(0, face.top, 0, face.top + menH,
                new int[]{pressed ? 0xf8ffffff : 0xecffffff, 0x48ffffff, 0x00ffffff}, new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(face.left - w * 0.06f, face.top - menH * 0.2f, face.right + w * 0.06f, face.top + menH), pGloss);
        float causH = Math.max(3.5f, h * 0.09f);
        pGlint.setShader(new LinearGradient(0, face.bottom - causH, 0, face.bottom,
                new int[]{0x00ffffff, 0x82ffffff}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(face.left + w * 0.06f, face.bottom - causH, face.right - w * 0.06f, face.bottom + causH * 0.30f), pGlint);
        pGloss.setShader(null);
        pGlint.setShader(null);
        cv.restore();

        pArc.setStrokeWidth(2.0f);
        pArc.setShader(new LinearGradient(face.left, face.top, face.right, face.top + h * 0.42f,
                new int[]{0xfaffffff, 0x55ffffff, 0x00ffffff}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        cv.drawPath(facePath, pArc);
        pArc.setShader(null);

        pRim.setStrokeWidth((checked || pressed) ? 2.5f : 1.8f);
        pRim.setShader(new LinearGradient(0, face.top, 0, face.bottom,
                new int[]{withAlpha(0xffffff, (checked || pressed) ? 242 : 188), 0x5ce0f2fe, 0x99ffffff},
                new float[]{0f, 0.50f, 1f},
                Shader.TileMode.CLAMP));
        cv.drawPath(facePath, pRim);

        if (aurora && isVisible() && ClaudeLife.visible) {
            Callback cb = getCallback();
            boolean ok = !(cb instanceof View) || (((View) cb).isAttachedToWindow() && ((View) cb).getWindowVisibility() == View.VISIBLE);
            if (ok) {
                long now = SystemClock.uptimeMillis();
                long iv = (now - ClaudeLife.lastInput > 20000L) ? 450L : 110L;
                unscheduleSelf(auroraTick);
                scheduleSelf(auroraTick, now + iv - (now % iv));
            }
        }
    }

    @Override
    public void getOutline(android.graphics.Outline o) {
        Rect b = getBounds();
        float h = b.height();
        float rad = (radius < 0) ? (h / 2f) : Math.min(radius, h / 2f);
        o.setRoundRect(b, rad);
    }

    @Override public void setAlpha(int a) { pBody.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { pBody.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
