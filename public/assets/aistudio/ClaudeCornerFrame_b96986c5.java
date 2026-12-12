package com.jio.jioplay.jiotvplustwo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

/**
 * High-visibility Glass Tile Frame with Attractive Radiant White Corners:
 * - Frosted deep-slate / translucent crystal background (never solid pitch black)
 * - 3D Convex top specular sheen
 * - 360-degree crisp white perimeter rim
 * - 4 distinct, radiant pure-white corner brackets (top-left, top-right, bottom-left, bottom-right)
 * Guarantees 100% visibility for black, dark, and transparent channel logos.
 */
public final class ClaudeCornerFrame extends Drawable {
    private int baseColor;
    private final float radius;
    private final boolean showWhiteCorners;
    private boolean focused;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean isThin = false;

    public ClaudeCornerFrame(int baseColor, float radius, boolean showWhiteCorners) {
        this.baseColor = baseColor;
        this.radius = radius;
        this.showWhiteCorners = showWhiteCorners;

        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(2.2f);
        rimPaint.setColor(0x00000000);
    }

    /** A hair-thin version for small widgets: a fine rim. */
    public ClaudeCornerFrame thin() {
        isThin = true;
        rimPaint.setStrokeWidth(1.0f);
        cacheW = -1;
        return this;
    }

    private float inset = 2.5f;
    private float neonScale = 1.0f;
    /** Home wheel only: see-through polished glass like the TV launcher's cards (the card behind shows through). */
    private boolean glass;
    private final Path[] neonPaths = {new Path(), new Path(), new Path(), new Path()};
    private static final int[] NEON_CORE = {0xD822D3EE, 0xD8FACC15, 0xD8FF4FA3, 0xD8A855F7};
    private static final int[] NEON_GLOW = {0x4822D3EE, 0x48FACC15, 0x48FF4FA3, 0x48A855F7};
    private static final int[] GLASS_FILL_COLS = {0x12ffffff, 0x03ffffff, 0x0affffff};
    private static final float[] FILL_STOPS = {0f, 0.50f, 1f};
    private static final int[] MEN_COLS = {0xecffffff, 0x48ffffff, 0x00ffffff};
    private static final float[] MEN_STOPS = {0f, 0.42f, 1f};
    private static final int[] CAUS_COLS = {0x00ffffff, 0x82ffffff};
    private static final float[] CAUS_STOPS = {0f, 1f};
    private static final int[] BEVEL_COLS = {0xfaffffff, 0x55ffffff, 0x00ffffff};
    private static final float[] BEVEL_STOPS = {0f, 0.45f, 1f};
    private static final int[] RIM_COLS = {0xb8ffffff, 0x55e0f2fe, 0x99ffffff};

    private final RectF rf = new RectF();
    private final RectF menOval = new RectF();
    private final RectF causOval = new RectF();
    private final Path clipPath = new Path();
    private final Paint menPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint causPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bevelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int cacheL = Integer.MIN_VALUE, cacheT = Integer.MIN_VALUE, cacheW = -1, cacheH = -1, cacheBase;
    private boolean cacheGlass, cacheFocused, cacheThin, cacheCorners;
    private float cacheInset = -1f, cachedRx;

    /** Home wheel (tablet/phone): strokes scaled by k, so a big card has the same rim as the TV launcher's 390px card. */
    public ClaudeCornerFrame scaled(float k) {
        rimPaint.setStrokeWidth(rimPaint.getStrokeWidth() * k);
        inset = 2.5f * k;
        neonScale = Math.max(1.0f, k);
        glass = true;
        cacheW = -1;
        return this;
    }

    public void setBaseColor(int color) {
        if (this.baseColor != color) {
            this.baseColor = color;
            cacheW = -1;
            invalidateSelf();
        }
    }

    public void setFocused(boolean f) {
        if (this.focused != f) {
            this.focused = f;
            cacheW = -1;
        }
        rimPaint.setColor(f ? 0xff22d3ee : 0x88ffffff);
        rimPaint.setStrokeWidth(f ? 4.0f : 2.5f);
        invalidateSelf();
    }

    private void ensureCache(Rect b) {
        int bw = b.width(), bh = b.height();
        if (cacheW == bw && cacheH == bh && cacheL == b.left && cacheT == b.top
                && cacheBase == baseColor && cacheGlass == glass && cacheFocused == focused
                && cacheThin == isThin && cacheCorners == showWhiteCorners && cacheInset == inset) {
            return;
        }
        cacheL = b.left; cacheT = b.top; cacheW = bw; cacheH = bh;
        cacheBase = baseColor; cacheGlass = glass; cacheFocused = focused;
        cacheThin = isThin; cacheCorners = showWhiteCorners; cacheInset = inset;

        rf.set(b);
        rf.inset(inset, inset);
        float w = rf.width(), h = rf.height();
        float rx = radius <= 0 ? Math.min(w, h) * 0.22f : radius;
        cachedRx = rx;

        fillPaint.setStyle(Paint.Style.FILL);
        if (glass) {
            fillPaint.setShader(new LinearGradient(rf.left, rf.top, rf.left, rf.bottom,
                    GLASS_FILL_COLS, FILL_STOPS, Shader.TileMode.CLAMP));
        } else {
            int ba = (baseColor >>> 24) & 255;
            int br = (baseColor >> 16) & 255, bg = (baseColor >> 8) & 255, bb = baseColor & 255;
            int lum = (br * 299 + bg * 587 + bb * 114) / 1000;
            if (ba >= 160 && lum >= 160) {
                fillPaint.setShader(new LinearGradient(rf.left, rf.top, rf.left, rf.bottom,
                        new int[] {0xecf8fafc, 0xdce2e8f0, 0xe4cbd5e1}, FILL_STOPS, Shader.TileMode.CLAMP));
            } else {
                int tint = (0x1c << 24) | (baseColor & 0x00ffffff);
                int cTop = ClaudeGloss.mix(0x22ffffff, tint, 0.35f);
                int cMid = ClaudeGloss.mix(0x06ffffff, tint, 0.25f);
                int cBot = ClaudeGloss.mix(0x14ffffff, tint, 0.35f);
                fillPaint.setShader(new LinearGradient(rf.left, rf.top, rf.left, rf.bottom,
                        new int[] {cTop, cMid, cBot}, FILL_STOPS, Shader.TileMode.CLAMP));
            }
        }

        clipPath.reset();
        clipPath.addRoundRect(rf, rx, rx, Path.Direction.CW);

        float menH = Math.max(5f, h * 0.11f);
        menPaint.setStyle(Paint.Style.FILL);
        menPaint.setShader(new LinearGradient(0, rf.top, 0, rf.top + menH,
                MEN_COLS, MEN_STOPS, Shader.TileMode.CLAMP));
        menOval.set(rf.left - w * 0.08f, rf.top - menH * 0.25f, rf.right + w * 0.08f, rf.top + menH);

        float causH = Math.max(4f, h * 0.085f);
        causPaint.setStyle(Paint.Style.FILL);
        causPaint.setShader(new LinearGradient(0, rf.bottom - causH, 0, rf.bottom,
                CAUS_COLS, CAUS_STOPS, Shader.TileMode.CLAMP));
        causOval.set(rf.left + w * 0.06f, rf.bottom - causH, rf.right - w * 0.06f, rf.bottom + causH * 0.30f);

        bevelPaint.setStyle(Paint.Style.STROKE);
        bevelPaint.setStrokeWidth(Math.max(1.5f, inset * 0.80f));
        bevelPaint.setShader(new LinearGradient(rf.left, rf.top, rf.right, rf.top + h * 0.42f,
                BEVEL_COLS, BEVEL_STOPS, Shader.TileMode.CLAMP));

        outerRimPaint.setStyle(Paint.Style.STROKE);
        outerRimPaint.setStrokeWidth(focused ? Math.max(2.6f, inset * 1.1f) : Math.max(1.6f, inset * 0.78f));
        if (focused) {
            outerRimPaint.setShader(null);
            outerRimPaint.setColor(0xff22d3ee);
        } else {
            outerRimPaint.setShader(new LinearGradient(0, rf.top, 0, rf.bottom,
                    RIM_COLS, FILL_STOPS, Shader.TileMode.CLAMP));
        }

        if (glass && showWhiteCorners && !isThin) {
            float arm = Math.min(w, h) * 0.22f;
            for (int i = 0; i < 4; i++) {
                Path np = neonPaths[i];
                np.reset();
                switch (i) {
                    case 0:
                        np.moveTo(rf.left, rf.top + arm);
                        np.lineTo(rf.left, rf.top + rx);
                        np.quadTo(rf.left, rf.top, rf.left + rx, rf.top);
                        np.lineTo(rf.left + arm, rf.top);
                        break;
                    case 1:
                        np.moveTo(rf.right - arm, rf.top);
                        np.lineTo(rf.right - rx, rf.top);
                        np.quadTo(rf.right, rf.top, rf.right, rf.top + rx);
                        np.lineTo(rf.right, rf.top + arm);
                        break;
                    case 2:
                        np.moveTo(rf.right, rf.bottom - arm);
                        np.lineTo(rf.right, rf.bottom - rx);
                        np.quadTo(rf.right, rf.bottom, rf.right - rx, rf.bottom);
                        np.lineTo(rf.right - arm, rf.bottom);
                        break;
                    default:
                        np.moveTo(rf.left + arm, rf.bottom);
                        np.lineTo(rf.left + rx, rf.bottom);
                        np.quadTo(rf.left, rf.bottom, rf.left, rf.bottom - rx);
                        np.lineTo(rf.left, rf.bottom - arm);
                        break;
                }
            }
        }
    }

    @Override
    public void getOutline(Outline o) {
        Rect b = getBounds();
        float rx = radius <= 0 ? Math.min(b.width(), b.height()) * 0.22f : radius;
        o.setRoundRect(b, rx);
    }

    private static final LruCache<String, Bitmap> FRAME_CACHE = new LruCache<String, Bitmap>(16 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 1 : Math.max(1, value.getAllocationByteCount() / 1024);
        }
    };
    private final Paint bmPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    public static void clearCache() {
        try { FRAME_CACHE.evictAll(); } catch (Throwable ignore) {}
    }

    private void drawTo(Canvas cv, Rect b) {
        int prevAlpha = fillPaint.getAlpha();
        ensureCache(b);

        // 1. Crystal-transparent optical body
        fillPaint.setAlpha(255);
        cv.drawRoundRect(rf, cachedRx, cachedRx, fillPaint);

        // 2. 8D/3D Curved Crystal Top Meniscus + Bottom Caustic Crescent
        cv.save();
        cv.clipPath(clipPath);
        cv.drawOval(menOval, menPaint);
        cv.drawOval(causOval, causPaint);
        cv.restore();

        // 3. Razor 2.0dp Top Specular Bevel Arc + ONE SINGLE smooth continuous outer rim
        cv.drawRoundRect(rf, cachedRx, cachedRx, bevelPaint);
        cv.drawRoundRect(rf, cachedRx, cachedRx, outerRimPaint);

        if (glass && showWhiteCorners && !isThin) {
            drawSubtleNeonCorners(cv);
        }
        fillPaint.setAlpha(prevAlpha);
    }

    @Override
    public void draw(Canvas cv) {
        Rect b = getBounds();
        int bw = b.width(), bh = b.height();
        if (bw <= 0 || bh <= 0) return;
        if (bw <= 1200 && bh <= 1200) {
            String key = bw + "x" + bh + ":" + baseColor + ":" + (glass ? 1 : 0) + (focused ? 1 : 0)
                    + (isThin ? 1 : 0) + (showWhiteCorners ? 1 : 0) + ":" + Math.round(inset * 10f) + ":" + Math.round(radius * 10f);
            Bitmap bmp = FRAME_CACHE.get(key);
            if (bmp == null || bmp.isRecycled()) {
                try {
                    bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    drawTo(new Canvas(bmp), new Rect(0, 0, bw, bh));
                    FRAME_CACHE.put(key, bmp);
                } catch (Throwable ignore) {
                    bmp = null;
                }
            }
            if (bmp != null && !bmp.isRecycled()) {
                bmPaint.setAlpha(fillPaint.getAlpha());
                cv.drawBitmap(bmp, b.left, b.top, bmPaint);
                return;
            }
        }
        drawTo(cv, b);
    }

    private void drawSubtleNeonCorners(Canvas cv) {
        float sc = Math.max(1.0f, inset / 2.5f);
        sheenPaint.setStyle(Paint.Style.STROKE);
        sheenPaint.setStrokeCap(Paint.Cap.ROUND);
        sheenPaint.setStrokeJoin(Paint.Join.ROUND);
        sheenPaint.setShader(null);
        for (int i = 0; i < 4; i++) {
            Path np = neonPaths[i];
            sheenPaint.setStrokeWidth(4.6f * sc);
            sheenPaint.setColor(NEON_GLOW[i]);
            cv.drawPath(np, sheenPaint);
            sheenPaint.setStrokeWidth(2.0f * sc);
            sheenPaint.setColor(NEON_CORE[i]);
            cv.drawPath(np, sheenPaint);
            sheenPaint.setStrokeWidth(0.85f * sc);
            sheenPaint.setColor(0x90ffffff);
            cv.drawPath(np, sheenPaint);
        }
    }

    @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { fillPaint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
