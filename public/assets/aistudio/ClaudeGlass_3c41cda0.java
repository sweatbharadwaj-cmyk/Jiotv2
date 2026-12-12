package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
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
import android.view.MotionEvent;
import android.view.View;

/** See-through glass icons: a clear tinted lens with a bevelled glowing rim and a neon glyph that floats inside it. */
final class ClaudeGlass {
    private ClaudeGlass() {}

    private static int a(int c, int alpha) {
        return (alpha << 24) | (c & 0x00ffffff);
    }

    static final class Orb extends View {
        private final int color;
        private Drawable glyph;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final long t0 = SystemClock.uptimeMillis();
        private boolean passive;
        private Bitmap gBmp, gGlow;
        private int gSize;
        private int[] glowOff = new int[2];
        private boolean forceRound;
        private final RectF sqR = new RectF(), sqTopR = new RectF(), sqFr = new RectF(), ovGl = new RectF(), glideRect = new RectF();
        private final Path ovClip = new Path();
        private final android.graphics.Matrix glideMat = new android.graphics.Matrix();
        private PorterDuffColorFilter cfSq, cfOv, cfOvTop;
        private LinearGradient shSqGloss, shOvGloss, shGlide;
        private RadialGradient shLens;
        private SweepGradient shBevel;
        private int lastW = -1, lastH = -1;

        Orb asRoundGlass() {
            forceRound = true;
            return this;
        }

        Orb(Context c, int icon, int color) {
            super(c);
            this.color = color;
            glyph = new ClaudeIcon(icon, 0x00000000, 0xffffffff);
            setClickable(true);
            setFocusable(true);
            setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    v.animate().cancel();
                    v.animate().scaleX(hasFocus ? 1.12f : 1.0f).scaleY(hasFocus ? 1.12f : 1.0f).setDuration(120).start();
                    v.invalidate();
                }
            });
            setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent event) {
                    if (event.getAction() == android.view.KeyEvent.ACTION_UP &&
                            (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                        v.performClick();
                        return true;
                    }
                    return false;
                }
            });
        }

        void setIcon(int icon) {
            glyph = new ClaudeIcon(icon, 0x00000000, 0xffffffff);
            gBmp = null;
            gSize = 0;
            invalidate();
        }

        /** true = transparent square button, false = the round glass orb (Settings > Appearance). */
        static boolean square = true;

        static void loadShape(Context c) {
            try {
                square = c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getBoolean("btn_square", true);
            } catch (Throwable ignore) {
            }
        }

        static void setSquare(Context c, boolean sq) {
            square = sq;
            try {
                c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit().putBoolean("btn_square", sq).apply();
            } catch (Throwable ignore) {
            }
        }

        /** Clear glass square: a thin lit rim, no fill, the glyph glowing in the middle. */
        private void drawSquare(Canvas cv) {
            int w = getWidth(), h = getHeight();
            float d = Math.min(w, h), cx = w / 2f, cy = h / 2f, half = d * 0.40f;
            int light = ClaudeGloss.mix(color, 0xffffffff, 0.6f);
            if (w != lastW || h != lastH || shSqGloss == null) {
                lastW = w; lastH = h;
                sqR.set(cx - half, cy - half, cx + half, cy + half);
                sqTopR.set(sqR.left, sqR.top, sqR.right, sqR.centerY());
                sqFr.set(sqR);
                float ins = -Math.max(2f, half * 0.04f);
                sqFr.inset(ins, ins);
                shSqGloss = new LinearGradient(0, sqR.top, 0, sqR.centerY(), 0x38ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
                if (cfSq == null) cfSq = new PorterDuffColorFilter(a(light, 0xf5), PorterDuff.Mode.SRC_IN);
            }
            float rad = half * 0.10f;
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(a(color, 0x0a));
            cv.drawRoundRect(sqR, rad, rad, p);
            p.setShader(shSqGloss);   // pill-style gloss on the top half
            cv.drawRoundRect(sqTopR, rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(isFocused() ? Math.max(3.5f, half * 0.08f) : Math.max(2f, half * 0.045f));
            p.setColor(isFocused() ? 0xff22d3ee : a(light, 0x99));
            cv.drawRoundRect(sqR, rad, rad, p);
            if (isFocused()) {
                p.setStrokeWidth(Math.max(2f, half * 0.04f));
                p.setColor(0x99facc15);
                cv.drawRoundRect(sqFr, rad * 1.1f, rad * 1.1f, p);
            }
            int gs = Math.round(half * 1.15f);
            makeGlyph(gs);
            float gx = cx - gs / 2f, gy = cy - gs / 2f;
            gp.setColorFilter(null);
            gp.setColor(a(color, 0xff));
            cv.drawBitmap(gGlow, gx + glowOff[0], gy + glowOff[1], gp);
            gp.setColorFilter(cfSq);
            cv.drawBitmap(gBmp, gx, gy, gp);
            gp.setColorFilter(null);
        }

        Orb passive() {
            passive = true;
            setClickable(false);
            setFocusable(false);
            return this;
        }

        private float orbDownX, orbDownY;
        private boolean orbMoved;

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (passive) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    orbDownX = e.getX();
                    orbDownY = e.getY();
                    orbMoved = false;
                    animate().cancel();
                    animate().alpha(0.84f).setDuration(70).start();
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (Math.hypot(e.getX() - orbDownX, e.getY() - orbDownY) > slop) {
                        orbMoved = true;
                    }
                    break;
                }
                case MotionEvent.ACTION_UP: {
                    float slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (!orbMoved && e.getX() >= -slop && e.getY() >= -slop && e.getX() <= getWidth() + slop && e.getY() <= getHeight() + slop) {
                        performClick();
                    }
                    animate().alpha(1f).setDuration(160).start();
                    break;
                }
                case MotionEvent.ACTION_CANCEL:
                    animate().alpha(1f).setDuration(160).start();
                    break;
                default:
                    break;
            }
            return true;
        }

        /** The glyph as a white bitmap plus a blurred copy of it for the glow. */
        private void makeGlyph(int size) {
            if (size <= 0) size = 1;
            if (size == gSize && gBmp != null) return;
            gSize = size;
            gBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(gBmp);
            glyph.setBounds(0, 0, size, size);
            glyph.draw(c);
            Paint bp = new Paint();
            bp.setMaskFilter(new BlurMaskFilter(Math.max(2f, size * 0.07f), BlurMaskFilter.Blur.NORMAL));
            gGlow = gBmp.extractAlpha(bp, glowOff);
        }

        @Override protected void onDraw(Canvas cv) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            if (square && !forceRound) {
                drawSquare(cv);
                return;
            }
            int w = getWidth(), h = getHeight();
            float d = Math.min(w, h), cx = w / 2f, cy = h / 2f, R = d * 0.38f;
            float t = (SystemClock.uptimeMillis() - t0) / 1000f;
            int light = ClaudeGloss.mix(color, 0xffffffff, 0.6f);
            if (w != lastW || h != lastH || shLens == null) {
                lastW = w; lastH = h;
                ovClip.reset();
                ovClip.addCircle(cx, cy, R, Path.Direction.CW);
                shLens = new RadialGradient(cx, cy, R, new int[] {a(color, 0x22), a(color, 0x30), a(color, 0x78)}, new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
                shBevel = new SweepGradient(cx, cy, new int[] {a(light, 0x40), a(color, 0x99), a(light, 0xcc), a(color, 0x60), a(0xffffffff, 0xdd), a(light, 0x40)},
                        new float[] {0f, 0.2f, 0.32f, 0.55f, 0.66f, 1f});
                ovGl.set(cx - R * 0.78f, cy - R * 0.92f, cx + R * 0.55f, cy - R * 0.12f);
                shOvGloss = new LinearGradient(0, ovGl.top, 0, ovGl.bottom, 0x70ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
                shGlide = new LinearGradient(-R * 0.22f, 0, R * 0.22f, 0, new int[] {0x00ffffff, 0x55ffffff, 0x00ffffff}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                if (cfOv == null) cfOv = new PorterDuffColorFilter(a(light, 0xf0), PorterDuff.Mode.SRC_IN);
                if (cfOvTop == null) cfOvTop = new PorterDuffColorFilter(0x66ffffff, PorterDuff.Mode.SRC_IN);
            }

            // neon halo outside the rim (hardware-accelerated soft double-ring glow)
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeWidth(R * 0.22f);
            glow.setColor(a(color, 0x38));
            cv.drawCircle(cx, cy, R, glow);
            glow.setStrokeWidth(R * 0.12f);
            glow.setColor(a(color, 0x70));
            cv.drawCircle(cx, cy, R, glow);

            // clear lens: almost transparent in the middle, colour gathers toward the edge (like real glass)
            p.setStyle(Paint.Style.FILL);
            p.setShader(shLens);
            cv.drawCircle(cx, cy, R, p);

            // bevel: the thick glass edge, lit top-left and bottom, darker on the right
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(R * 0.16f);
            p.setShader(shBevel);
            cv.drawCircle(cx, cy, R * 0.915f, p);
            p.setShader(null);

            // the glyph floating inside: a coloured glow behind, a light face on top
            int gs = Math.round(R * 1.15f);
            makeGlyph(gs);
            float gx = cx - gs / 2f, gy = cy - gs / 2f;
            cv.save();
            cv.clipPath(ovClip);
            gp.setColorFilter(null);
            gp.setColor(a(color, 0xff));
            cv.drawBitmap(gGlow, gx + glowOff[0], gy + glowOff[1], gp);
            cv.drawBitmap(gGlow, gx + glowOff[0], gy + glowOff[1], gp);
            gp.setColorFilter(cfOv);
            cv.drawBitmap(gBmp, gx, gy, gp);
            gp.setColorFilter(cfOvTop);
            cv.save();
            cv.clipRect(gx, gy, gx + gs, gy + gs * 0.45f);
            cv.drawBitmap(gBmp, gx, gy - R * 0.01f, gp);
            cv.restore();

            // soft reflection on the upper half
            cv.save();
            cv.rotate(-20f, cx, cy);
            p.setStyle(Paint.Style.FILL);
            p.setShader(shOvGloss);
            cv.drawOval(ovGl, p);
            p.setShader(null);
            cv.restore();
            // a light that glides across the lens
            float ph = ((t + (color & 0xff) * 0.011f) % 3.6f) / 3.6f;
            float bx = cx - R * 1.5f + ph * R * 3.4f;
            cv.rotate(28f, cx, cy);
            glideMat.setTranslate(bx, 0f);
            shGlide.setLocalMatrix(glideMat);
            p.setShader(shGlide);
            glideRect.set(bx - R * 0.25f, cy - R * 1.4f, bx + R * 0.25f, cy + R * 1.4f);
            cv.drawRect(glideRect, p);
            p.setShader(null);
            cv.restore();

            // crisp outer rim with a small specular spark
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(isFocused() ? Math.max(4f, R * 0.08f) : Math.max(2.5f, R * 0.035f));
            p.setColor(isFocused() ? 0xff22d3ee : a(light, 0xee));
            cv.drawCircle(cx, cy, R, p);
            if (isFocused()) {
                p.setStrokeWidth(Math.max(2f, R * 0.04f));
                p.setColor(0xccfacc15);
                cv.drawCircle(cx, cy, R * 1.07f, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xccffffff);
            cv.drawCircle(cx - R * 0.55f, cy - R * 0.62f, R * 0.045f, p);
            ClaudeLife.next(this, 45);
        }
    }

    /**
     * 3D/8D Translucent Frosted Glass Panel Drawable:
     * - Translucent tinted crystal body (lets background/video subtly show through)
     * - Top-edge luminous specular reflection
     * - Bevelled 360-degree glass rim + subtle depth shadow
     */
    public static final class GlassPanel extends Drawable {
        private final int tint;
        private final int accent;
        private final int alpha; // 0..255
        private final float radius;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), sh = new RectF(), topArc = new RectF(), glint = new RectF();
        private LinearGradient shBody, shArc, shGlint, shRim;
        private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;
        private float cachedRad;

        public GlassPanel(int tint, int accent, int alpha, float radius) {
            this.tint = tint;
            this.accent = accent;
            this.alpha = Math.max(0, Math.min(255, alpha));
            this.radius = radius;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int bw = b.width(), bh = b.height();
            if (bw <= 0 || bh <= 0) return;
            if (bw != lastW || bh != lastH || b.left != lastL || b.top != lastT || shBody == null) {
                lastL = b.left; lastT = b.top; lastW = bw; lastH = bh;
                r.set(b);
                r.inset(2f, 2f);
                cachedRad = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
                sh.set(r.left, r.top + 4f, r.right, r.bottom + 5f);
                int topC = a(ClaudeGloss.mix(tint, 0xff1e293b, 0.35f), alpha);
                int midC = a(ClaudeGloss.mix(tint, 0xff0b1220, 0.62f), Math.min(255, Math.round(alpha * 1.04f)));
                int botC = a(ClaudeGloss.mix(tint, 0xff050811, 0.78f), Math.min(255, Math.round(alpha * 1.08f)));
                shBody = new LinearGradient(r.left, r.top, r.right, r.bottom,
                        new int[] {topC, midC, botC}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                topArc.set(r.left + 2f, r.top + 2f, r.right - 2f, r.top + r.height() * 0.38f);
                shArc = new LinearGradient(0, topArc.top, 0, topArc.bottom,
                        a(0xffffff, Math.max(22, Math.round(alpha * 0.22f))), 0x00ffffff, Shader.TileMode.CLAMP);
                glint.set(r.left + cachedRad * 0.45f, r.top + 2.5f, r.right - cachedRad * 0.45f, r.top + 5.0f);
                shGlint = new LinearGradient(glint.left, 0, glint.right, 0,
                        new int[] {0x00ffffff, 0xd8ffffff, 0x00ffffff}, null, Shader.TileMode.CLAMP);
                shRim = new LinearGradient(r.left, r.top, r.right, r.bottom,
                        new int[] {0xd8ffffff, a(accent, 0xcc), 0x66ffffff},
                        new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            }

            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(a(0x000000, Math.round(alpha * 0.28f)));
            c.drawRoundRect(sh, cachedRad, cachedRad, p);

            p.setShader(shBody);
            c.drawRoundRect(r, cachedRad, cachedRad, p);

            p.setShader(shArc);
            c.drawRoundRect(topArc, cachedRad, cachedRad, p);

            p.setShader(shGlint);
            c.drawRoundRect(glint, 1.5f, 1.5f, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f);
            p.setShader(shRim);
            c.drawRoundRect(r, cachedRad, cachedRad, p);
            p.setShader(null);
        }

        @Override public void getOutline(android.graphics.Outline o) {
            Rect b = getBounds();
            o.setRoundRect(b, Math.min(radius, Math.min(b.width(), b.height()) / 2f));
        }

        @Override public void setAlpha(int al) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A glass pill: light colour fill, a crisp bright edge and a soft shine on top. */
    static final class Pill extends Drawable {
        private final int color;
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), top = new RectF();
        private LinearGradient shBody, shTop;
        private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1, rimCol;
        private float rx;

        Pill(int color, boolean on) {
            this.color = color;
            this.on = on;
            this.rimCol = a(ClaudeGloss.mix(color, 0xffffffff, 0.25f), 0xff);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int bw = b.width(), bh = b.height();
            if (bw <= 0 || bh <= 0) return;
            if (bw != lastW || bh != lastH || b.left != lastL || b.top != lastT || shBody == null) {
                lastL = b.left; lastT = b.top; lastW = bw; lastH = bh;
                r.set(b);
                r.inset(8f, 8f);
                rx = r.height() / 2f;
                shBody = new LinearGradient(0, r.top, 0, r.bottom,
                        new int[] {a(ClaudeGloss.mix(color, 0xffffffff, 0.35f), on ? 0xd0 : 0x88), a(color, on ? 0xb0 : 0x66), a(ClaudeGloss.mix(color, 0xff000000, 0.3f), on ? 0xc0 : 0x80)},
                        new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                top.set(r.left + rx * 0.4f, r.top + 2f, r.right - rx * 0.4f, r.centerY());
                shTop = new LinearGradient(0, top.top, 0, top.bottom, 0x55ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(shBody);
            c.drawRoundRect(r, rx, rx, p);
            p.setShader(shTop);
            c.drawRoundRect(top, rx * 0.8f, rx * 0.8f, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f);
            p.setColor(rimCol);
            c.drawRoundRect(r, rx, rx, p);
        }

        @Override public void setAlpha(int al) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** 3D Convex Optical Glass Lens Pill: convex specular refraction, dark crystal glass base, crisp edge rim. */
    static final class LensPill extends Drawable {
        private static final int[] BODY_COLS = {0x1cffffff, 0x06ffffff, 0x12ffffff};
        private static final int[] TOP_COLS = {0x99ffffff, 0x22ffffff, 0x02ffffff};
        private static final int[] GLINT_COLS = {0x00ffffff, 0xddffffff, 0x00ffffff};
        private static final float[] STOPS3 = {0f, 0.5f, 1f};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(), topArc = new RectF(), glint = new RectF(), botArc = new RectF();
        private LinearGradient shBody, shTop, shGlint, shBot, shRim;
        private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;
        private float rx;

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int bw = b.width(), bh = b.height();
            if (bw <= 0 || bh <= 0) return;
            if (bw != lastW || bh != lastH || b.left != lastL || b.top != lastT || shBody == null) {
                lastL = b.left; lastT = b.top; lastW = bw; lastH = bh;
                r.set(b);
                r.inset(3f, 3f);
                rx = r.height() / 2f;
                shBody = new LinearGradient(0, r.top, r.right, r.bottom, BODY_COLS, STOPS3, Shader.TileMode.CLAMP);
                topArc.set(r.left + rx * 0.35f, r.top + 1.2f, r.right - rx * 0.35f, r.top + r.height() * 0.52f);
                shTop = new LinearGradient(0, topArc.top, 0, topArc.bottom, TOP_COLS, STOPS3, Shader.TileMode.CLAMP);
                glint.set(r.left + rx * 0.75f, r.top + 1.0f, r.right - rx * 0.75f, r.top + 3.0f);
                shGlint = new LinearGradient(glint.left, 0, glint.right, 0, GLINT_COLS, null, Shader.TileMode.CLAMP);
                botArc.set(r.left + rx * 0.5f, r.bottom - r.height() * 0.28f, r.right - rx * 0.5f, r.bottom - 1.2f);
                shBot = new LinearGradient(0, botArc.top, 0, botArc.bottom, 0x00ffffff, 0x28ffffff, Shader.TileMode.CLAMP);
                shRim = new LinearGradient(0, r.top, 0, r.bottom, 0x99ffffff, 0x24ffffff, Shader.TileMode.CLAMP);
            }

            p.setStyle(Paint.Style.FILL);
            p.setShader(shBody);
            c.drawRoundRect(r, rx, rx, p);

            p.setShader(shTop);
            c.drawRoundRect(topArc, rx * 0.7f, rx * 0.7f, p);

            p.setShader(shGlint);
            c.drawRoundRect(glint, 1f, 1f, p);

            p.setShader(shBot);
            c.drawRoundRect(botArc, rx * 0.5f, rx * 0.5f, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.0f);
            p.setShader(shRim);
            c.drawRoundRect(r, rx, rx, p);
            p.setShader(null);
        }

        @Override public void setAlpha(int al) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 3D Futuristic Neon Glass Pipeline (Progress Bar):
     * - Dark crystal glass cylindrical container tube
     * - Multi-color glowing neon liquid stream (#00f0ff -> #a855f7 -> #ff007f)
     * - 3D cylindrical glass specular gleam running across the stream
     * - Radiant photon light beam & aura blooming at the leading tip
     */
    public static final class ClaudeNeonPipeline extends View {
        private static final int[] TROUGH_COLS = {0xaa060a12, 0xee020408, 0xaa0a1220};
        private static final int[] RIM_COLS = {0x5500f0ff, 0x44a855f7, 0x55ff007f};
        private static final int[] STREAM_COLS = {0xff00f0ff, 0xffa855f7, 0xffff007f};
        private static final int[] BEACON_COLS = {0xeeffffff, 0x9900f0ff, 0x44ff007f, 0x00000000};
        private static final float[] STOPS3 = {0f, 0.5f, 1f};
        private static final float[] STREAM_STOPS = {0f, 0.55f, 1f};
        private static final float[] BEACON_STOPS = {0f, 0.35f, 0.70f, 1f};
        private float progress = 0f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF fullR = new RectF(), fillR = new RectF(), glossR = new RectF();
        private final Path clip = new Path();
        private final android.graphics.Matrix beaconMat = new android.graphics.Matrix();
        private LinearGradient shTrough, shRim, shStream, shGloss;
        private RadialGradient shBeacon;
        private int lastW = -1, lastH = -1;

        public ClaudeNeonPipeline(Context c) {
            super(c);
        }

        public void setProgress(float prog) {
            float p0 = Float.isNaN(prog) ? 0f : Math.max(0f, Math.min(1f, prog));
            if (Math.abs(p0 - this.progress) < 0.0005f) return;
            this.progress = p0;
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            if (w != lastW || h != lastH || shTrough == null) {
                lastW = w; lastH = h;
                fullR.set(0, 0, w, h);
                clip.reset();
                clip.addRoundRect(fullR, r, r, Path.Direction.CW);
                shTrough = new LinearGradient(0, 0, 0, h, TROUGH_COLS, STOPS3, Shader.TileMode.CLAMP);
                shRim = new LinearGradient(0, 0, w, 0, RIM_COLS, null, Shader.TileMode.CLAMP);
                shStream = new LinearGradient(0, 0, w, 0, STREAM_COLS, STREAM_STOPS, Shader.TileMode.CLAMP);
                shGloss = new LinearGradient(0, 1.5f, 0, h * 0.45f, 0x88ffffff, 0x05ffffff, Shader.TileMode.CLAMP);
                shBeacon = new RadialGradient(0f, 0f, r * 2.8f, BEACON_COLS, BEACON_STOPS, Shader.TileMode.CLAMP);
            }

            // 1. Pipe Glass Trough (dark translucent crystal base)
            p.setStyle(Paint.Style.FILL);
            p.setShader(shTrough);
            cv.drawRoundRect(fullR, r, r, p);

            // Outer neon cyber rim stroke
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setShader(shRim);
            cv.drawRoundRect(fullR, r, r, p);

            if (progress <= 0.001f) return;

            // 2. Neon Liquid Stream (Cyan -> Purple -> Magenta)
            float fw = Math.min(w, Math.max(r * 2f, w * progress));
            fillR.set(0, 0, fw, h);
            cv.save();
            cv.clipPath(clip);

            p.setStyle(Paint.Style.FILL);
            p.setShader(shStream);
            cv.drawRoundRect(fillR, r, r, p);

            // 3D Glass Cylindrical Sheen along top half of stream
            glossR.set(0, 1.5f, fw, h * 0.45f);
            p.setShader(shGloss);
            cv.drawRoundRect(glossR, r * 0.6f, r * 0.6f, p);

            cv.restore();

            // 3. Radiant Head Light Emitter
            float hx = Math.max(r, Math.min(fw, w - r));
            float hy = h / 2f;

            beaconMat.setTranslate(hx, hy);
            shBeacon.setLocalMatrix(beaconMat);
            glowP.setStyle(Paint.Style.FILL);
            glowP.setShader(shBeacon);
            cv.drawCircle(hx, hy, r * 2.8f, glowP);

            glowP.setShader(null);
            glowP.setColor(0xffffffff);
            cv.drawCircle(hx, hy, r * 0.75f, glowP);
        }
    }
}
