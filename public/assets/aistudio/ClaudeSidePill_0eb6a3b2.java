package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Single slim, polished vertical bar for player swipe gestures:
 * brightness on the LEFT edge, volume on the RIGHT edge.
 * No outer capsule: minimalist Sun/Speaker icon at top, single glowing glass bar in the middle, tabular % below.
 */
final class ClaudeSidePill extends View {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Path speakerPath = new Path();
    private final RectF barRect = new RectF();
    private final RectF rimRect = new RectF();
    private final RectF fillRect = new RectF();
    private final RectF haloRect = new RectF();
    private final RectF arcRect = new RectF();
    private boolean bright;
    private float level;

    private final Runnable hide = new Runnable() {
        @Override public void run() {
            animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                @Override public void run() {
                    setVisibility(View.GONE);
                }
            }).start();
        }
    };

    private ClaudeSidePill(Context c) {
        super(c);
        setAlpha(0f);
        setClickable(false);
        setFocusable(false);
    }

    /** Show (or update) the pill in host: bright = brightness (left edge), else volume (right edge); level 0..1. */
    static void show(ViewGroup host, boolean bright, float level) {
        if (host == null) return;
        ViewGroup target = host;
        try {
            View root = host.getRootView();
            if (root instanceof FrameLayout) target = (ViewGroup) root;
        } catch (Throwable ignore) {}

        // Ensure only ONE active swipe pill is ever visible (hide/cancel the opposite side immediately)
        String otherTag = bright ? "stv_pill_v" : "stv_pill_b";
        View other = target.findViewWithTag(otherTag);
        if (other instanceof ClaudeSidePill) {
            ClaudeSidePill op = (ClaudeSidePill) other;
            H.removeCallbacks(op.hide);
            op.animate().cancel();
            op.setVisibility(View.GONE);
        }

        String tag = bright ? "stv_pill_b" : "stv_pill_v";
        ClaudeSidePill pill = (ClaudeSidePill) target.findViewWithTag(tag);
        DisplayMetrics dm = target.getResources().getDisplayMetrics();
        float d = dm.density;
        float minPx = Math.min(dm.widthPixels, dm.heightPixels);
        boolean tablet = (minPx / d) >= 600f;
        int w = Math.round((tablet ? 48 : 44) * d);
        int h = Math.round(minPx * 0.34f);
        h = Math.max(Math.round(150 * d), Math.min(h, Math.round(270 * d)));
        int margin = Math.round((tablet ? 22 : 16) * d);

        if (pill == null) {
            pill = new ClaudeSidePill(target.getContext());
            pill.setTag(tag);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    w, h, Gravity.CENTER_VERTICAL | (bright ? Gravity.LEFT : Gravity.RIGHT));
            lp.leftMargin = bright ? margin : 0;
            lp.rightMargin = bright ? 0 : margin;
            pill.setElevation(48f * d);
            target.addView(pill, lp);
        } else {
            ViewGroup.LayoutParams curLp = pill.getLayoutParams();
            if (curLp instanceof FrameLayout.LayoutParams && (curLp.width != w || curLp.height != h)) {
                curLp.width = w;
                curLp.height = h;
                ((FrameLayout.LayoutParams) curLp).leftMargin = bright ? margin : 0;
                ((FrameLayout.LayoutParams) curLp).rightMargin = bright ? 0 : margin;
                pill.setLayoutParams(curLp);
            }
        }

        pill.bright = bright;
        pill.level = Math.max(0f, Math.min(1f, level));
        pill.setVisibility(View.VISIBLE);
        pill.bringToFront();
        pill.animate().cancel();
        pill.setAlpha(1f);
        pill.invalidate();
        H.removeCallbacks(pill.hide);
        H.postDelayed(pill.hide, 1050);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float d = getResources().getDisplayMetrics().density;
        float minPx = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        boolean tablet = (minPx / d) >= 600f;
        float cx = w / 2f;

        int topCol = bright ? 0xfffef08a : 0xff67e8f9;
        int midCol = bright ? 0xfffbbf24 : 0xff38bdf8;
        int botCol = bright ? 0xfff59e0b : 0xff2563eb;

        // 1. Crisp minimalist Sun / Speaker icon at the TOP (above the slim bar)
        float iconCy = 13f * d;
        float iconR = (tablet ? 9.0f : 8.0f) * d;
        p.setShader(null);
        p.setColor(0xf6ffffff);
        p.setShadowLayer(4f * d, 0f, 1f * d, 0xcc000000);
        if (bright) {
            drawSun(c, cx, iconCy, iconR);
        } else {
            drawSpeaker(c, cx, iconCy, iconR, level <= 0.001f);
        }
        p.clearShadowLayer();

        // 2. Single slim, polished vertical bar (15dp phone / 18dp tablet)
        float barW = (tablet ? 18f : 15f) * d;
        float bl = cx - barW / 2f;
        float br = cx + barW / 2f;
        float bt = 27f * d;
        float bb = h - 25f * d;
        float rad = barW / 2f;

        barRect.set(bl, bt, br, bb);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x550a0f1a);
        c.drawRoundRect(barRect, rad, rad, p);

        float fillH = (bb - bt) * level;
        if (fillH > 1.5f) {
            float fy = bb - fillH;
            p.setShader(new LinearGradient(0f, bt, 0f, bb,
                    new int[]{topCol, midCol, botCol},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));

            p.setAlpha(68);
            float haloPad = 3.5f * d;
            haloRect.set(bl - haloPad, Math.max(bt - haloPad * 0.4f, fy - haloPad * 0.4f),
                    br + haloPad, bb + haloPad * 0.4f);
            c.drawRoundRect(haloRect, rad + haloPad, rad + haloPad, p);

            p.setAlpha(255);
            c.save();
            clip.reset();
            clip.addRoundRect(barRect, rad, rad, Path.Direction.CW);
            c.clipPath(clip);
            fillRect.set(bl, fy, br, bb);
            c.drawRoundRect(fillRect, rad, rad, p);

            p.setShader(new LinearGradient(bl, 0f, bl + barW * 0.55f, 0f,
                    0x55ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
            c.drawRoundRect(fillRect, rad, rad, p);
            p.setShader(null);
            c.restore();
        }

        float strokeW = 1.0f * d;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(strokeW);
        p.setColor(0x66ffffff);
        rimRect.set(bl + strokeW * 0.5f, bt + strokeW * 0.5f, br - strokeW * 0.5f, bb - strokeW * 0.5f);
        c.drawRoundRect(rimRect, rad - strokeW * 0.5f, rad - strokeW * 0.5f, p);

        // 3. Clean tabular percentage readout below the slim bar
        int pct = Math.round(level * 100f);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xf6ffffff);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        p.setFontFeatureSettings("tnum");
        p.setTextSize((tablet ? 12.5f : 11.5f) * d);
        p.setShadowLayer(4f * d, 0f, 1f * d, 0xcc000000);
        Paint.FontMetrics fm = p.getFontMetrics();
        float botCy = h - 12f * d;
        c.drawText(pct + "%", cx, botCy - (fm.ascent + fm.descent) * 0.5f, p);
        p.clearShadowLayer();
    }

    private void drawSun(Canvas c, float cx, float cy, float r) {
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r * 0.46f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.6f, r * 0.19f));
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
            c.drawLine(cx + cos * r * 0.75f, cy + sin * r * 0.75f,
                    cx + cos * r * 1.12f, cy + sin * r * 1.12f, p);
        }
    }

    private void drawSpeaker(Canvas c, float cx, float cy, float r, boolean muted) {
        p.setStyle(Paint.Style.FILL);
        speakerPath.reset();
        float xOff = -r * 0.14f;
        speakerPath.moveTo(cx + xOff - r * 0.74f, cy - r * 0.32f);
        speakerPath.lineTo(cx + xOff - r * 0.32f, cy - r * 0.32f);
        speakerPath.lineTo(cx + xOff + r * 0.18f, cy - r * 0.76f);
        speakerPath.lineTo(cx + xOff + r * 0.18f, cy + r * 0.76f);
        speakerPath.lineTo(cx + xOff - r * 0.32f, cy + r * 0.32f);
        speakerPath.lineTo(cx + xOff - r * 0.74f, cy + r * 0.32f);
        speakerPath.close();
        c.drawPath(speakerPath, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.6f, r * 0.18f));
        p.setStrokeCap(Paint.Cap.ROUND);
        if (muted) {
            float x0 = cx + r * 0.26f, x1 = cx + r * 0.84f;
            float y0 = cy - r * 0.30f, y1 = cy + r * 0.30f;
            c.drawLine(x0, y0, x1, y1, p);
            c.drawLine(x1, y0, x0, y1, p);
        } else {
            arcRect.set(cx + xOff - r * 0.10f, cy - r * 0.42f, cx + xOff + r * 0.62f, cy + r * 0.42f);
            c.drawArc(arcRect, -50f, 100f, false, p);
            arcRect.set(cx + xOff - r * 0.32f, cy - r * 0.80f, cx + xOff + r * 1.00f, cy + r * 0.80f);
            c.drawArc(arcRect, -50f, 100f, false, p);
        }
    }
}
