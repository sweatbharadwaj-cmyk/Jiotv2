package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** A glossy 3D sphere with an extruded glyph. Tilts toward the finger, parallax on the glyph, soft ground shadow. */
final class ClaudeOrb extends View {
    private final int base;
    private final int glyphColor;
    private final int type;
    private final int steps = 9;
    private final android.graphics.drawable.Drawable top;
    private final android.graphics.drawable.Drawable[] depth = new android.graphics.drawable.Drawable[steps];
    private final float aspect;           // glyph width / height
    private final boolean fullFace;       // the logo fills the whole sphere
    private boolean anim, passive;
    private int ring1, ring2;
    private final long t0 = android.os.SystemClock.uptimeMillis();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float tx, ty;                 // tilt, -1..1
    private float lift;                   // 0..1 while pressed / focused

    ClaudeOrb(Context c, int icon, int baseColor, int glyph) {
        super(c);
        this.type = icon;
        this.base = baseColor;
        this.glyphColor = glyph;
        this.aspect = 1f;
        this.fullFace = false;
        top = new ClaudeIcon(icon, baseColor, glyph);
        for (int i = 0; i < steps; i++) depth[i] = new ClaudeIcon(icon, baseColor, ClaudeGloss.mix(baseColor, 0xff000000, 0.55f));
        init(c);
    }

    /** A sphere carrying a brand logo: `face` is the lit logo, `shadow` makes the dark copies that give it depth. */
    ClaudeOrb(Context c, int baseColor, android.graphics.drawable.Drawable face, float aspect, Maker shadow) {
        super(c);
        this.type = -1;
        this.base = baseColor;
        this.glyphColor = 0xffffffff;
        this.aspect = aspect;
        this.fullFace = false;
        top = face;
        for (int i = 0; i < steps; i++) depth[i] = shadow.make(ClaudeGloss.mix(baseColor, 0xff000000, 0.6f));
        init(c);
    }

    /** A sphere whose whole face is the (round) logo, finished with glass highlights. */
    ClaudeOrb(Context c, android.graphics.drawable.Drawable face) {
        super(c);
        this.type = -1;
        this.base = 0xff202030;
        this.glyphColor = 0xffffffff;
        this.aspect = 1f;
        this.fullFace = true;
        top = face;
        init(c);
        setElevation(22f);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                float d = Math.min(v.getWidth(), v.getHeight());
                float R = d * 0.42f, cx = v.getWidth() / 2f, cy = v.getHeight() / 2f - d * 0.04f;
                o.setOval(Math.round(cx - R), Math.round(cy - R), Math.round(cx + R), Math.round(cy + R));
                o.setAlpha(1f);
            }
        });
    }

    interface Maker {
        android.graphics.drawable.Drawable make(int darkColor);
    }

    private void init(Context c) {
        setClickable(true);
        setFocusable(true);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        setCameraDistance(14000f * c.getResources().getDisplayMetrics().density);
    }

    /** Keep redrawing (for logos with moving light). */
    ClaudeOrb animated() {
        anim = true;
        return this;
    }

    /** A neon ring that runs round the rim. */
    ClaudeOrb ring(int a, int b) {
        ring1 = a;
        ring2 = b;
        anim = true;
        return this;
    }

    /** Decoration only: no touch, no focus (icons inside list rows). */
    ClaudeOrb passive() {
        passive = true;
        setClickable(false);
        setFocusable(false);
        return this;
    }

    void tilt(float x, float y) {
        tx = Math.max(-1f, Math.min(1f, x));
        ty = Math.max(-1f, Math.min(1f, y));
        setRotationY(tx * 16f);
        setRotationX(-ty * 16f);
        invalidate();
    }

    void settle() {
        tx = ty = 0;
        animate().rotationX(0f).rotationY(0f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
        invalidate();
    }

    private float downX, downY;
    private boolean dragged;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (passive) return false;
        // a finger that slides (to scroll the page) is not a tap: let the scroll view take over
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragged = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !dragged) {
            float sl = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (Math.abs(e.getX() - downX) > sl || Math.abs(e.getY() - downY) > sl) {
                dragged = true;
                settle();
            }
        }
        if (dragged) return false;
        float R = Math.min(getWidth(), getHeight()) / 2f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                animate().cancel();
                tilt((e.getX() - getWidth() / 2f) / R, (e.getY() - getHeight() / 2f) / R);
                setScaleX(0.95f);
                setScaleY(0.95f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                settle();
                break;
            default:
                break;
        }
        return true;
    }

    @Override protected void onFocusChanged(boolean gain, int dir, android.graphics.Rect prev) {
        super.onFocusChanged(gain, dir, prev);
        animate().scaleX(gain ? 1.1f : 1f).scaleY(gain ? 1.1f : 1f).setDuration(150).start();
        lift = gain ? 1f : 0f;
        invalidate();
    }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        float d = Math.min(w, h);
        float cx = w / 2f, cy = h / 2f - d * 0.04f;
        float R = d * 0.42f;
        if (R <= 0f) return;                             // 0-size: RadialGradient radius must be > 0

        // ground shadow
        p.setShader(new RadialGradient(cx - tx * R * 0.1f, cy + R * 1.08f, R * 0.95f, 0x88000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.save();
        cv.scale(1f, 0.2f, cx, cy + R * 1.08f);
        cv.drawCircle(cx - tx * R * 0.1f, cy + R * 1.08f, R * 0.95f, p);
        cv.restore();

        Path clip = new Path();
        clip.addCircle(cx, cy, R, Path.Direction.CW);
        if (fullFace) {
            cv.save();
            cv.clipPath(clip);
            top.setBounds(Math.round(cx - R), Math.round(cy - R), Math.round(cx + R), Math.round(cy + R));
            top.draw(cv);
            p.setShader(new RadialGradient(cx - R * 0.38f + tx * R * 0.25f, cy - R * 0.45f + ty * R * 0.25f, R * 1.7f,
                    new int[] {0x66ffffff, 0x00ffffff, 0x77000000}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, R, p);
            p.setShader(null);
            cv.restore();
        } else {
        // body
        float lx = cx - R * 0.38f + tx * R * 0.25f, ly = cy - R * 0.45f + ty * R * 0.25f;
        p.setShader(new RadialGradient(lx, ly, R * 1.65f,
                new int[] {ClaudeGloss.mix(base, 0xffffffff, 0.62f), ClaudeGloss.mix(base, 0xffffffff, 0.12f), base, ClaudeGloss.mix(base, 0xff000000, 0.62f)},
                new float[] {0f, 0.28f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, R, p);

        // bounce light from below
        p.setShader(new RadialGradient(cx + R * 0.15f - tx * R * 0.2f, cy + R * 0.95f, R * 0.95f, ClaudeGloss.mix(base, 0xffffffff, 0.55f) & 0x00ffffff | 0x77000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.save();
        cv.clipPath(clip);
        cv.drawCircle(cx + R * 0.15f - tx * R * 0.2f, cy + R * 0.95f, R * 0.95f, p);
        cv.restore();

        // extruded glyph: darker copies stacked toward bottom-right, then the lit face on top (parallax with tilt)
        float g = aspect > 1.2f ? R * 1.62f : R * 1.18f;
        float gh = g / aspect;
        float ox = cx - g / 2f + tx * R * 0.1f, oy = cy - gh / 2f + ty * R * 0.1f;
        float dx = R * 0.0095f - tx * R * 0.004f, dy = R * 0.0125f - ty * R * 0.004f;
        for (int i = steps - 1; i >= 0; i--) {
            depth[i].setBounds(Math.round(ox + dx * (i + 1)), Math.round(oy + dy * (i + 1)), Math.round(ox + dx * (i + 1) + g), Math.round(oy + dy * (i + 1) + gh));
            depth[i].draw(cv);
        }
        // soft drop shadow under the extrusion
        top.setBounds(Math.round(ox), Math.round(oy), Math.round(ox + g), Math.round(oy + gh));
        top.draw(cv);

        }

        // glass reflection (top-left crescent)
        cv.save();
        cv.clipPath(clip);
        RectF gl = new RectF(cx - R * 0.78f + tx * R * 0.12f, cy - R * 1.02f + ty * R * 0.1f, cx + R * 0.45f + tx * R * 0.12f, cy - R * 0.05f + ty * R * 0.1f);
        p.setShader(new LinearGradient(0, gl.top, 0, gl.bottom, 0xb8ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
        cv.rotate(-18f, cx, cy);
        cv.drawOval(gl, p);
        cv.restore();

        if (anim && ring1 == 0 && type >= 0) {          // moving flash of light across the glass
            float ph = ((android.os.SystemClock.uptimeMillis() + (base & 0xff) * 11L) % 7500L) / 7500f;
            float bx = cx - R * 1.6f + ph * R * 3.6f;
            cv.save();
            cv.clipPath(clip);
            cv.rotate(24f, cx, cy);
            p.setShader(new LinearGradient(bx - R * 0.35f, 0, bx + R * 0.35f, 0, new int[] {0x00ffffff, 0x22ffffff, 0x4dffffff, 0x22ffffff, 0x00ffffff}, new float[] {0f, 0.25f, 0.5f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(bx - R * 0.4f, cy - R * 1.4f, bx + R * 0.4f, cy + R * 1.4f, p);
            p.setShader(null);
            cv.restore();
        }
        if (ring1 != 0) {
            float tt = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;
            cv.save();
            cv.rotate(tt * 40f, cx, cy);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(3f, R * 0.07f));
            p.setShader(new android.graphics.SweepGradient(cx, cy, new int[] {ring1 & 0x00ffffff, ring1, ring2, ring2 & 0x00ffffff, ring1 & 0x00ffffff}, new float[] {0f, 0.25f, 0.5f, 0.75f, 1f}));
            cv.drawCircle(cx, cy, R - R * 0.035f, p);
            p.setShader(null);
            cv.restore();
            p.setStyle(Paint.Style.FILL);
        }
        // rim: bright top-left edge, dark bottom-right edge
        p.setShader(new LinearGradient(cx - R, cy - R, cx + R, cy + R, new int[] {0xaaffffff, 0x00ffffff, 0x66000000}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, R * 0.035f));
        cv.drawCircle(cx, cy, R - p.getStrokeWidth() / 2f, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        if (anim) ClaudeLife.next(this, 40);
    }
}
