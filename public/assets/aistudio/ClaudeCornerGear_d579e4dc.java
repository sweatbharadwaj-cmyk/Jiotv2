package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * The one Settings button every section uses: a polished glass square with softly rounded corners,
 * sitting flush in the bottom-left corner of the screen. Tapping it opens that section's own Settings.
 */
final class ClaudeCornerGear extends View {
    private final int color;
    private final Drawable glyph;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap gBmp, gGlow;
    private int gSize;
    private final int[] glowOff = new int[2];
    private Runnable tickRef;
    private static java.lang.ref.WeakReference<ClaudeCornerGear> decorGearRef;

    static void stopLoops() {
        ClaudeCornerGear g = decorGearRef != null ? decorGearRef.get() : null;
        if (g != null && g.tickRef != null) {
            g.removeCallbacks(g.tickRef);
        }
    }

    /** Moves TV remote focus cleanly onto the visible bottom-right corner gear (returns true if focused). */
    static boolean focusGear(Activity a) {
        if (a == null || a.getWindow() == null) return false;
        ClaudeCornerGear g = decorGearRef != null ? decorGearRef.get() : null;
        if (g == null || !g.isAttachedToWindow() || g.getVisibility() != VISIBLE) {
            g = findVisibleGear(a.getWindow().getDecorView());
        }
        if (g == null || g.getVisibility() != VISIBLE) return false;
        g.setFocusable(true);
        g.setFocusableInTouchMode(false);
        g.bringToFront();
        boolean ok = g.requestFocus();
        g.animate().scaleX(1.20f).scaleY(1.20f).alpha(1f)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
                .setDuration(140).start();
        g.invalidate();
        return ok || g.isFocused();
    }

    private static ClaudeCornerGear findVisibleGear(View v) {
        if (v == null || v.getVisibility() != VISIBLE) return null;
        if (v instanceof ClaudeCornerGear) return (ClaudeCornerGear) v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = vg.getChildCount() - 1; i >= 0; i--) {
                ClaudeCornerGear found = findVisibleGear(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    ClaudeCornerGear(Context c, int color) {
        super(c);
        this.color = color;
        glyph = new ClaudeIcon(ClaudeIcon.GEAR, 0x00000000, 0xffffffff);
        setClickable(true);
        setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);
        setLayerType(LAYER_TYPE_NONE, null);
        setContentDescription("Settings");
        setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    v.animate().scaleX(1.20f).scaleY(1.20f).alpha(1f)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
                            .setDuration(140).start();
                    v.setElevation(35f);
                } else {
                    v.animate().scaleX(1.0f).scaleY(1.0f).alpha(IDLE_ALPHA)
                            .setDuration(140).start();
                    v.setElevation(30f);
                }
                v.invalidate();
            }
        });
        setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent event) {
                boolean trigger = keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                        || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                        || keyCode == android.view.KeyEvent.KEYCODE_MENU;
                if (!trigger) return false;
                if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) return event.getRepeatCount() == 0;
                if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                    v.performClick();
                    return true;
                }
                return false;
            }
        });
    }

    /** Jio TV gear sits this many button-heights above the bottom edge (clear of JioTV's "Live" pill). */
    static final int JIO_LIFT_SIDES = 0;
    /** See-through when idle (icon still visible, programme shows behind it); solid while pressed / focused. */
    static final float IDLE_ALPHA = 0.62f;

    /** Side of the button in px: small, about 4.3% of the screen's short side (was 6.8%). */
    static int side(Context c) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int s = Math.max(44, Math.round(Math.min(dm.widthPixels, dm.heightPixels) * 0.043f));
        float shortDp = Math.min(dm.widthPixels, dm.heightPixels) / dm.density;
        if (shortDp < 600f && !ClaudeTv.is(c)) s = Math.max(s, Math.round(40 * dm.density));     // PHONE: >= 40dp touch target (tablet unchanged)
        return s;
    }

    /** Gap between the button and the screen corner: almost flush (kept small so nothing is pushed up onto the bottom pills). */
    static int inset(Context c) {
        return Math.max(2, side(c) / 60);
    }

    /** Adds the button to {@code parent} (a full-screen FrameLayout) in its bottom-right corner: the same place in every section. */
    static ClaudeCornerGear attach(Context c, ViewGroup parent, int color, View.OnClickListener l) {
        ClaudeCornerGear g = new ClaudeCornerGear(c, color);
        int sd = side(c);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sd, sd, Gravity.BOTTOM | Gravity.RIGHT);
        float dens = c.getResources().getDisplayMetrics().density;
        // Off the right edge so it is not jammed into the corner, but kept LOW (small bottom gap) so it never climbs onto the bottom pills.
        lp.rightMargin = Math.round((Math.min(c.getResources().getDisplayMetrics().widthPixels, c.getResources().getDisplayMetrics().heightPixels) / dens < 600f && !ClaudeTv.is(c) ? 6 : 14) * dens);
        lp.bottomMargin = Math.max(2, sd / 6);
        // owner 2026-11-28: in Jio TV the corner sat exactly on JioTV's own red "Live" pill; lift the Jio (decor) gear above it
        // owner 2026-11-28 (later): NO lift - keep the gear in its corner but see-through in every player, so the programme shows behind it
        g.setAlpha(IDLE_ALPHA);
        g.setOnClickListener(l);
        parent.addView(g, lp);
        g.setElevation(30f);
        // Respect navigation bar & display cutout on compact / edge-to-edge screens (phones/small tablets),
        // without reacting to transient IME changes or running away before par has its layout dimensions.
        float shortDp = Math.min(c.getResources().getDisplayMetrics().widthPixels, c.getResources().getDisplayMetrics().heightPixels) / dens;
        if (shortDp < 720f && Build.VERSION.SDK_INT >= 23) {
            final int baseB = lp.bottomMargin, baseR = lp.rightMargin;
            final ViewGroup par = parent;
            final int maxExtraB = Math.round(4 * dens);   // owner 2026-11-30: phone gear sits right in the corner (was lifted ~48dp by the navigation bar)
            final int maxExtraR = Math.round(4 * dens);
            g.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets ins) {
                    try {
                        if (par.getHeight() <= 0 || par.getWidth() <= 0 || !(v.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
                            v.post(new Runnable() {
                                @Override public void run() { if (v.isAttachedToWindow()) v.requestApplyInsets(); }
                            });
                            return ins;
                        }
                        int ib = 0, ir = 0;
                        if (Build.VERSION.SDK_INT >= 30) {
                            android.graphics.Insets sys = ins.getInsetsIgnoringVisibility(
                                    android.view.WindowInsets.Type.navigationBars() | android.view.WindowInsets.Type.displayCutout());
                            ib = sys.bottom;
                            ir = sys.right;
                        } else {
                            ib = ins.getStableInsetBottom();
                            ir = ins.getStableInsetRight();
                            if (ib == 0 && ir == 0) {
                                int sysB = ins.getSystemWindowInsetBottom();
                                if (sysB <= maxExtraB * 2) ib = sysB;
                                ir = ins.getSystemWindowInsetRight();
                            }
                            if (Build.VERSION.SDK_INT >= 28 && ins.getDisplayCutout() != null) {
                                ir = Math.max(ir, ins.getDisplayCutout().getSafeInsetRight());
                                ib = Math.max(ib, ins.getDisplayCutout().getSafeInsetBottom());
                            }
                        }
                        View rootV = par.getRootView();
                        int[] loc = new int[2];
                        par.getLocationInWindow(loc);
                        int distB = rootV.getHeight() > 0 ? Math.max(0, rootV.getHeight() - (loc[1] + par.getHeight())) : 0;
                        int distR = rootV.getWidth() > 0 ? Math.max(0, rootV.getWidth() - (loc[0] + par.getWidth())) : 0;
                        int extraB = Math.max(0, Math.min(maxExtraB, ib - distB));
                        int extraR = Math.max(0, Math.min(maxExtraR, ir - distR));
                        FrameLayout.LayoutParams cur = (FrameLayout.LayoutParams) v.getLayoutParams();
                        int nb = baseB + extraB, nr = baseR + extraR;
                        if (cur.bottomMargin != nb || cur.rightMargin != nr) {
                            cur.bottomMargin = nb;
                            cur.rightMargin = nr;
                            v.setLayoutParams(cur);
                        }
                    } catch (Throwable ignore) {
                    }
                    return ins;
                }
            });
            g.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                private int lastParW, lastParH;
                @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    int pw = par.getWidth(), ph = par.getHeight();
                    if (pw > 0 && ph > 0 && (pw != lastParW || ph != lastParH)) {
                        lastParW = pw;
                        lastParH = ph;
                        v.requestApplyInsets();
                    }
                }
            });
            g.requestApplyInsets();
        }
        // A gear put on the window DECOR (the Jio TV one) floats above every section. When the user leaves Jio TV without it being
        // removed it sat on top of Home's own "Menu" gear (two gears in the bottom-right corner). Hide it while another section shows.
        if (c instanceof Activity && ((Activity) c).getWindow() != null && parent == ((Activity) c).getWindow().getDecorView()) {
            final ClaudeCornerGear gg = g;
            final Activity hostAct = (Activity) c;
            final Runnable[] tick = new Runnable[1];
            tick[0] = new Runnable() {
                @Override public void run() {
                    if (!gg.isAttachedToWindow() || hostAct.isFinishing() || hostAct.isDestroyed()) return;
                    if (!ClaudeLife.visible) return;
                    boolean other = false;
                    try { other = ClaudeHome.showing() || ClaudeYt.showing() || ClaudeSet.showing() || ClaudeJioPad.isShowing() || ClaudeMode.cur != 0 || ClaudeJioBar.isShowing(); } catch (Throwable ignore) {}
                    int want = other ? View.GONE : View.VISIBLE;
                    if (gg.getVisibility() != want) gg.setVisibility(want);
                    gg.postDelayed(this, 400);
                }
            };
            g.tickRef = tick[0];
            decorGearRef = new java.lang.ref.WeakReference<ClaudeCornerGear>(g);
            g.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { v.removeCallbacks(tick[0]); if (ClaudeLife.visible) v.post(tick[0]); }
                @Override public void onViewDetachedFromWindow(View v) { v.removeCallbacks(tick[0]); }
            });
            g.post(tick[0]);
        }
        // TABLET: a touch screen has no OK key, so the corner button stays: it is the way into the menu
        return g;
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (tickRef != null) {
            removeCallbacks(tickRef);
            if (visibility == View.VISIBLE) {
                if (ClaudeLife.visible) post(tickRef);
                else postDelayed(tickRef, 120);
            }
        }
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && tickRef != null && isAttachedToWindow()) {
            removeCallbacks(tickRef);
            post(tickRef);
        }
    }

    /** Opens the shared Settings drawer for the given section. */
    static View.OnClickListener opens(final Activity a, final String section) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (ClaudeSet.showing()) {
                    ClaudeSet.close(a);
                    return;
                }
                ClaudeSet.section = section;
                ClaudeSet.show(a);
            }
        };
    }

    private float downX, downY;
    private boolean touchSlopExceeded;

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                touchSlopExceeded = false;
                animate().cancel();
                animate().alpha(1f).setDuration(70).start();
                break;
            case MotionEvent.ACTION_MOVE: {
                float slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > slop) {
                    touchSlopExceeded = true;
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                float slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                animate().alpha(IDLE_ALPHA).setDuration(150).start();
                if (!touchSlopExceeded && e.getX() >= -slop && e.getY() >= -slop && e.getX() <= getWidth() + slop && e.getY() <= getHeight() + slop) {
                    performClick();
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                animate().setDuration(150).alpha(IDLE_ALPHA).start();
                break;
            default:
                break;
        }
        return true;
    }

    private static int a(int c, int alpha) {
        return (alpha << 24) | (c & 0x00ffffff);
    }

    private void makeGlyph(int size) {
        if (size == gSize && gBmp != null) return;
        gSize = size;
        gBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(gBmp);
        glyph.setBounds(0, 0, size, size);
        glyph.draw(c);
        Paint bp = new Paint();
        bp.setMaskFilter(new BlurMaskFilter(Math.max(2f, size * 0.08f), BlurMaskFilter.Blur.NORMAL));
        gGlow = gBmp.extractAlpha(bp, glowOff);
    }

    private final android.graphics.Path gearPath = new android.graphics.Path();
    private float gearFor = -1;

    /** owner: no round orb, no frame, no glow — only an Apple-style Settings gear (silver gear, teeth, a centre hole). */
    private void buildGear(float w, float h) {
        if (gearFor == w * 10000 + h) return;
        gearFor = w * 10000 + h;
        gearPath.reset();
        float cx = w / 2f, cy = h / 2f, R = Math.min(w, h) * 0.46f, rIn = R * 0.80f;
        int teeth = 12;
        for (int i = 0; i < teeth; i++) {
            double a0 = Math.PI * 2 * i / teeth, step = Math.PI * 2 / teeth;
            double[] ang = {a0 - step * 0.30, a0 - step * 0.18, a0 + step * 0.18, a0 + step * 0.30};
            float[] rad = {rIn, R, R, rIn};
            for (int k = 0; k < 4; k++) {
                float x = cx + (float) (Math.cos(ang[k]) * rad[k]), y = cy + (float) (Math.sin(ang[k]) * rad[k]);
                if (i == 0 && k == 0) gearPath.moveTo(x, y); else gearPath.lineTo(x, y);
            }
            double nxt = a0 + step * 0.70;
            gearPath.lineTo(cx + (float) (Math.cos(nxt) * rIn), cy + (float) (Math.sin(nxt) * rIn));
        }
        gearPath.close();
        gearPath.addCircle(cx, cy, R * 0.38f, android.graphics.Path.Direction.CCW);    // centre hole
        gearPath.setFillType(android.graphics.Path.FillType.EVEN_ODD);
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        if (w <= 4f || h <= 4f) return;
        float cx = w / 2f, cy = h / 2f;
        float rad = Math.min(w, h) * 0.46f;
        float st = Math.max(1.8f, rad * 0.08f);

        // Crisp cyan-white focus halo when focused on TV
        if (isFocused()) {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(4f, w * 0.09f));
            p.setColor(0x6622d3ee);
            cv.drawCircle(cx, cy, rad + st * 0.7f, p);
            p.setStrokeWidth(Math.max(2.6f, w * 0.055f));
            p.setColor(0xff22d3ee);
            cv.drawCircle(cx, cy, rad + st * 0.35f, p);
            p.setStrokeWidth(Math.max(1.2f, w * 0.025f));
            p.setColor(0xe8ffffff);
            cv.drawCircle(cx, cy, rad - st * 0.1f, p);
        }
        // 8D/3D Crystal Orb: sapphire-tinted optical body + curved top meniscus + bottom caustic + ONE continuous outer rim
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, cy - rad, 0, cy + rad,
                new int[] {0x9c0f2244, 0x8e081226, 0x84050a18},
                new float[] {0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, rad, p);

        cv.save();
        android.graphics.Path cClip = new android.graphics.Path();
        cClip.addCircle(cx, cy, rad, android.graphics.Path.Direction.CW);
        cv.clipPath(cClip);
        float menH = rad * 0.28f;
        p.setShader(new LinearGradient(0, cy - rad, 0, cy - rad + menH,
                new int[] {0xf4ffffff, 0x56ffffff, 0x00ffffff}, new float[] {0f, 0.44f, 1f}, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(cx - rad * 0.80f, cy - rad, cx + rad * 0.80f, cy - rad + menH), p);
        float causH = rad * 0.22f;
        p.setShader(new LinearGradient(0, cy + rad - causH, 0, cy + rad,
                new int[] {0x00ffffff, 0x92bae6fd}, new float[] {0f, 1f}, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(cx - rad * 0.72f, cy + rad - causH, cx + rad * 0.72f, cy + rad), p);
        cv.restore();

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1.5f, st * 0.85f));
        p.setShader(null);
        p.setColor(0xfaffffff);
        cv.drawArc(new RectF(cx - rad + st, cy - rad + st, cx + rad - st, cy + rad - st), -140f, 100f, false, p);

        p.setStrokeWidth(st);
        p.setShader(new LinearGradient(0, cy - rad, 0, cy + rad,
                new int[] {0xd8ffffff, 0x88bae6fd, 0xc8ffffff}, new float[] {0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, rad - st * 0.5f, p);

        // Centered metallic crisp white gear
        cv.save();
        cv.translate(w * 0.16f, h * 0.16f);
        cv.scale(0.68f, 0.68f);
        buildGear(w, h);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, 0, h, isFocused() ? 0xfffff3b0 : 0xffffffff, isFocused() ? 0xfffacc15 : 0xffcbd5e1, Shader.TileMode.CLAMP));
        cv.drawPath(gearPath, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, w * 0.02f));
        p.setColor(0x55000000);
        cv.drawPath(gearPath, p);
        cv.restore();
    }

    @SuppressWarnings("unused") private void drawOld(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float st = Math.max(2f, w * 0.022f);
        RectF r = new RectF(st, st, w - st, h - st);
        float rad = w * 0.5f;      // round, like the Home Menu button
        int light = ClaudeGloss.mix(color, 0xffffffff, 0.55f);

        // body: clear smoked glass with a hint of the accent colour (full paint alpha: shaders are faded by it)
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff000000);
        p.setShader(new LinearGradient(0, r.top, 0, r.bottom, new int[] {a(ClaudeGloss.mix(color, 0xff0b1220, 0.70f), 0x4c), a(0xff05080f, 0x6e)},
                null, Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, rad, rad, p);
        // inner colour bloom from the bottom
        p.setShader(new LinearGradient(0, r.centerY(), 0, r.bottom, a(color, 0x00), a(color, 0x3a), Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, rad, rad, p);
        // glossy cap on the upper half
        RectF cap = new RectF(r.left + st, r.top + st, r.right - st, r.top + r.height() * 0.50f);
        p.setShader(new LinearGradient(0, cap.top, 0, cap.bottom, 0x66ffffff, 0x08ffffff, Shader.TileMode.CLAMP));
        cv.drawRoundRect(cap, rad * 0.8f, rad * 0.8f, p);
        // diagonal glass shine across the face
        cv.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
        cv.clipPath(clip);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, new int[] {0x00ffffff, 0x00ffffff, 0x55ffffff, 0x00ffffff, 0x00ffffff},
                new float[] {0f, 0.38f, 0.46f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(r, p);
        cv.restore();
        p.setShader(null);

        // rim: bright on top, accent at the bottom (or glowing gold if focused)
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(isFocused() ? st * 1.8f : st);
        if (isFocused()) {
            p.setColor(0xfffacc15);
        } else {
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, new int[] {0xe6ffe08a, 0xccffc83d, 0xaaffb300}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));      // thin golden ring
        }
        cv.drawRoundRect(r, rad, rad, p);
        p.setShader(null);

        // the gear, glowing in the accent colour
        int gs = Math.round(w * 0.56f);
        makeGlyph(gs);
        float gx = (w - gs) / 2f, gy = (h - gs) / 2f;
        gp.setColorFilter(null);
        gp.setColor(a(color, 0xff));
        cv.drawBitmap(gGlow, gx + glowOff[0], gy + glowOff[1], gp);
        gp.setColorFilter(new PorterDuffColorFilter(0xfaffffff, PorterDuff.Mode.SRC_IN));
        cv.drawBitmap(gBmp, gx, gy, gp);
        gp.setColorFilter(null);

        // small specular spark, top-left
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xccffffff);
        cv.drawCircle(r.left + rad * 0.85f, r.top + rad * 0.75f, Math.max(1.5f, w * 0.02f), p);
    }
}
