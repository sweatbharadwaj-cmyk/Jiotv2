package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * The S.TV+ Home row as a wheel (like the TV launcher's app row): the tile in the middle is big and straight, the others
 * turn towards it and get smaller and fainter the further they are, and the row has no ends: after the last tile comes
 * the first, before the first the last. Left / Right turn it one tile at a time, and a held key keeps it turning; a
 * spring moves it, so presses in a row flow into one motion. A finger can drag it too.
 */
final class ClaudeWheel extends FrameLayout {
    private static final float CENTER = 1.14f;

    interface Motion { void moving(boolean on); }

    /** Told when the wheel starts and stops turning (Home pauses the pills' animations meanwhile, so the wheel gets every frame). */
    Motion motion;

    interface Select { void selected(int idx); }

    /** Told whenever another tile comes to the middle (the S.OTT page shows the section name and tints its background). */
    Select select;

    /** Tiles further than this many places from the middle are hidden (a long list does not cost frames): 3.6 on Home (7 seen), 2.8 for 5-6. */
    float maxShown = 3.6f;

    /** How far apart the tiles sit (in tile widths: next to the middle, then each further step) and how fast they shrink: Home is close, S.OTT is spread out. */
    float gap1 = 0.92f, gap2 = 0.60f, gap3 = 0.44f, gap4 = 0.30f, gap5 = 0.30f, sideScale = 0.74f, scaleDrop = 0.11f, sideAlpha = 0.14f;

    private int lastSel = -1;

    private final List<View> items = new ArrayList<View>();
    private final float density;
    private final int screenW, screenH;
    private final boolean cachedPhone;
    private int[] prevDrawOrder = new int[0];
    private float pos;                  // where the wheel is, in tiles (not wrapped)
    private int target;                 // where it is going (not wrapped)
    private float vel;
    private float intro = 1f;           // 0..1: the tiles fly in when Home opens
    private boolean running;
    private long lastNanos;
    private float downX, lastX, dragStartPos;
    private boolean dragging;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;

    ClaudeWheel(Context c) {
        super(c);
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        density = dm.density;
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        cachedPhone = Math.min(screenW, screenH) / density < 600f;
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override protected void measureChild(View child, int parentWidthMeasureSpec, int parentHeightMeasureSpec) {
        int unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        super.measureChild(child, unspec, unspec);
    }

    @Override protected void measureChildWithMargins(View child, int parentWidthMeasureSpec, int widthUsed, int parentHeightMeasureSpec, int heightUsed) {
        int unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        super.measureChildWithMargins(child, unspec, 0, unspec, 0);
    }

    void add(View v) {
        items.add(v);
        if (v.getLayerType() != View.LAYER_TYPE_HARDWARE) {
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }
        addView(v, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        apply();
    }

    int count() { return items.size(); }

    View itemAt(int i) { return items.get(i); }

    /** The tile in the middle (0 .. count-1). */
    int selected() {
        int n = items.size();
        return n == 0 ? 0 : ((target % n) + n) % n;
    }

    /** Turn one tile to the right (dir = 1) or to the left (-1). */
    void step(int dir) {
        if (items.isEmpty()) return;
        target += dir;
        fireSelect();
        if (target - pos > 2.6f) pos = target - 2.6f;          // a held key: the wheel keeps up with the presses
        if (pos - target > 2.6f) pos = target + 2.6f;
        kick();
    }

    /** Go to this tile by the shortest way round. */
    void moveTo(int idx, boolean animate) {
        int n = items.size();
        if (n == 0) return;
        int cur = selected();
        int d = ((idx - cur) % n + n) % n;
        if (d > n / 2) d -= n;
        target += d;
        fireSelect();
        if (!animate) {
            pos = target;
            vel = 0;
            apply();
        } else {
            kick();
        }
    }

    private void fireSelect() {
        int s = selected();
        if (s != lastSel) {
            lastSel = s;
            if (select != null) select.selected(s);
        }
    }

    /** The tiles fly in from the left, one after another. */
    void playIntro() {
        if (modalOverlayOpen()) {
            intro = 1f;
            pos = target;
            vel = 0f;
            apply();
            return;
        }
        pos = target - 2.5f;
        vel = 0;
        intro = 0f;
        apply();
        kick();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        apply();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        apply();
        if (Math.abs(target - pos) > 0.001f || intro < 1f) kick();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Math.abs(target - pos) > 0.001f || intro < 1f) kick();
    }

    @Override protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(frame);
        dragging = false;
        if (vt != null) { vt.recycle(); vt = null; }
        for (int i = 0; i < items.size(); i++) {
            View v = items.get(i);
            if (v.getLayerType() != View.LAYER_TYPE_NONE) v.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        if (running) {
            running = false;
            if (motion != null) motion.moving(false);      // do not leave Home's pill animations paused
        }
        super.onDetachedFromWindow();
    }

    // ---- spring ------------------------------------------------------------------------------------------------

    private void kick() {
        if (running) return;
        running = true;
        lastNanos = 0;
        if (motion != null) motion.moving(true);
        post(new Runnable() {
            @Override public void run() {
                Choreographer.getInstance().removeFrameCallback(frame);   // never two frame chains at once
                Choreographer.getInstance().postFrameCallback(frame);
            }
        });
    }

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            if (!running) return;
            ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
            if (dragging) {                                                     // the finger owns the wheel: the spring must not pull against it (jerk)
                lastNanos = nanos;
                Choreographer.getInstance().postFrameCallback(this);
                return;
            }
            float dt = lastNanos == 0 ? 0.016f : Math.min(0.05f, (nanos - lastNanos) / 1e9f);
            lastNanos = nanos;
            final float k = 720f, c = 2f * (float) Math.sqrt(k) * 0.95f;      // the TV launcher's spring (Carousel.glideBy: stiffness 720, damping 0.95): settles with no bounce           // same spring as the IPTV wheel           // fast, with a small settle
            int steps = Math.max(1, (int) Math.ceil(dt / 0.008f));
            float h = dt / steps;
            for (int i = 0; i < steps; i++) {
                float acc = k * (target - pos) - c * vel;
                vel += acc * h;
                pos += vel * h;
            }
            if (intro < 1f) intro = Math.min(1f, intro + dt / 0.9f);
            apply();
            boolean settled = Math.abs(target - pos) < 0.0006f && Math.abs(vel) < 0.01f && intro >= 1f;
            if (settled) {
                pos = target;
                vel = 0;
                running = false;
                apply();
                if (motion != null) motion.moving(false);
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    // ---- the look -------------------------------------------------------------------------------------------------

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Home: use the TV S.TV+ wheel geometry (scaleOf / rotOf / offsetOf below) instead of the fan to the corners. */
    boolean tvLook;
    /** TV pill is 0.34 x 0.45 of the screen height; ours is 0.40 x 0.55, so the TV look shrinks it to match. */
    private static final float TV_K = 0.85f;
    private static float tvScale(float a) { return Math.max(0.48f, 1.0f - 0.12f * a); }
    private static float tvRot(float a) { return a < 1f ? 48f * a : Math.min(68f, 48f + 7f * (a - 1f)); }
    private static float tvShownW(float k) { return tvScale(k) * (float) Math.cos(Math.toRadians(tvRot(k))); }
    private static float tvOffset(float a) {
        float pos = 0f;
        int lo = (int) Math.floor(a);
        for (int k = 1; k <= lo; k++) pos += (tvShownW(k - 1) + tvShownW(k)) / 2f + (k == 1 ? 0.07f : 0.035f);
        float frac = a - lo;
        if (frac <= 0f) return pos;
        int k = lo + 1;
        float next = pos + (tvShownW(k - 1) + tvShownW(k)) / 2f + (k == 1 ? 0.07f : 0.035f);
        return pos + (next - pos) * frac;
    }

    private boolean isPhone() {
        return cachedPhone;
    }

    private void apply() {
        int n = items.size();
        if (n == 0 || getWidth() == 0) return;
        float lean = clamp(-vel * 5f, -9f, 9f);                                 // the row leans into its own motion
        if (depth.length != n) depth = new float[n];
        final float shownMax = tvLook ? maxShown : Math.min(maxShown, Math.max(0.5f, (n - 1) / 2f + 0.4f));
        final boolean tvW = tvLook && ClaudeTv.is(getContext());
        final boolean portraitPhone = tvLook && isPhone() && getWidth() < getHeight();
        final float maxCardH = Math.max(120f, getHeight() * 0.87f);
        for (int i = 0; i < n; i++) {
            View v = items.get(i);
            float u = i - pos;
            u -= n * Math.round(u / n);                                         // shortest way round the wheel
            float a = Math.abs(u), sign = u < 0 ? -1f : 1f;
            depth[i] = a;
            if (a > shownMax) {
                if (v.getVisibility() != View.INVISIBLE) v.setVisibility(View.INVISIBLE);
                continue;
            }
            if (v.getVisibility() != View.VISIBLE) v.setVisibility(View.VISIBLE);
            float tw = v.getWidth() > 0 ? v.getWidth() : 300 * density;
            float fly = (1f - intro) * 1.6f;                                    // intro: still off to the left while flying in
            v.setPivotX(v.getWidth() * 0.5f);
            v.setPivotY(v.getHeight() * 0.5f);
            v.setTranslationY(0f);
            v.setTranslationZ((shownMax + 1f - a) * density);                  // nearer the middle = on top
            if (tvLook) {                                                      // the TV LAUNCHER look (L15.png), full S.OTT center + flanking 1 on tablet with mobile-like outer wing fan
                float th = v.getHeight() > 0 ? v.getHeight() : tw * 1.36f;
                boolean tabletWide = !portraitPhone && !tvW && !isPhone() && n >= 7;
                float KL, cwL, xL, sc, cd;
                float fan = 4f;
                if (tabletWide) {
                    // Restore exact verify_b26 + S.OTT balanced center (~910x1220) and prominent flanking a=±1
                    // (~625x1230 tucked ~100px behind center's left/right edges), with smooth Mobile-like outer wing (a=2..4).
                    float maxTabH = Math.max(120f, getHeight() * 0.82f);
                    float s0 = Math.min(0.97f, maxTabH / th);
                    float kh = s0 / CENTER;
                    float s1 = s0 * 0.74f;
                    KL = s0 / 1.07f;
                    cwL = tw * kh;
                    cd = cwL * 4.5f;
                    if (Math.abs(v.getCameraDistance() - cd) > 1f) v.setCameraDistance(cd);
                    // Reserve safe outer edge padding for rotated a=4
                    float s4Est = Math.max(s0 * 0.38f, s1 - (s0 * 0.115f) * 3f);
                    float outerProjHalf4 = 0.5f * tw * s4Est * 0.52f;
                    float edgePad = Math.max(18f * density, getWidth() * 0.012f);
                    float halfW = Math.max(0f, getWidth() * 0.5f - edgePad - outerProjHalf4);
                    // S.OTT-style tuck (~100px rendered overlap accounting for 30deg perspective shift)
                    float tuck = clamp(112f * (tw / 900f), 78f, 130f);
                    float f1 = (0.5f * s0 + 0.38f * s1) * tw - tuck;
                    float restBudget = Math.max(0f, halfW - f1);
                    float w2 = restBudget * 0.38f, w3 = restBudget * 0.33f, w4 = restBudget * 0.29f;
                    xL = a <= 1f ? f1 * a
                            : a <= 2f ? f1 + w2 * (a - 1f)
                            : a <= 3f ? f1 + w2 + w3 * (a - 2f)
                            : f1 + w2 + w3 + w4 * clamp(a - 3f, 0f, Math.max(1f, fan - 2f));
                    sc = a < 1f ? s0 + (s1 - s0) * a : Math.max(s0 * 0.38f, s1 - (s0 * 0.115f) * (a - 1f));
                    sc *= 1f - Math.min(Math.abs(vel) * 0.02f, 0.07f);
                } else {
                    float heightShare = 0.60f;
                    KL = portraitPhone
                            ? Math.min(Math.min(0.53f * screenH, maxCardH) / th, getWidth() * 0.72f / (tw * 1.80f))
                            : Math.min(Math.min(heightShare * Math.min(screenW, screenH), maxCardH) / th, getWidth() * 0.67f / (tw * 1.85f));
                    cwL = tw * KL;
                    cd = cwL * 4.5f;
                    if (Math.abs(v.getCameraDistance() - cd) > 1f) v.setCameraDistance(cd);
                    float firstL = cwL * (tvW || !isPhone() ? 0.90f : 0.80f), restL = cwL * 0.42f;
                    xL = firstL * Math.min(a, 1f) + restL * clamp(a - 1f, 0f, fan);
                    sc = KL * (a < 1f ? 1.07f - 0.21f * a : Math.max(0.54f, 0.86f - 0.10f * (a - 1f)));
                    sc *= 1f - Math.min(Math.abs(vel) * 0.02f, 0.07f);
                }
                v.setTranslationX(sign * xL);
                v.setScaleX(sc);
                v.setScaleY(sc);
                // match IptvWheel short camera distance (in px) so 3D CoverFlow tilt reads crisply
                float turnL = a < 1f ? 30f * a : Math.min(62f, 30f + 11f * (a - 1f));
                v.setRotationY(-sign * turnL + lean * Math.min(1f, a));
                float alL = a < 1f ? 1f - 0.08f * a : Math.max(0.50f, 0.92f - 0.05f * (a - 1f));
                float edgeL = a > fan + 0.25f ? Math.max(0f, (shownMax - a) / Math.max(0.1f, shownMax - fan - 0.25f)) : 1f;
                float wrap = clamp((n / 2f - a + 0.25f) / 0.65f, 0f, 1f);
                v.setAlpha(clamp(alL * edgeL * wrap * (1f - fly * 0.6f), 0f, 1f));
            } else {
                float totalSpan = gap1 + gap2 + gap3 + Math.max(0f, shownMax - 3f) * gap4;
                float spanScale = Math.min(1f, (getWidth() * 0.56f) / (tw * Math.max(1.2f, totalSpan)));
                float cw = tw * spanScale;
                float offUnits = a <= 1f ? gap1 * a
                        : a <= 2f ? gap1 + gap2 * (a - 1f)
                        : a <= 3f ? gap1 + gap2 + gap3 * (a - 2f)
                        : a <= 4f ? gap1 + gap2 + gap3 + gap4 * (a - 3f)
                        : gap1 + gap2 + gap3 + gap4 + gap5 * (a - 4f);
                float off = cw * offUnits;
                float s = a < 1f
                        ? CENTER + (sideScale - CENTER) * a
                        : Math.max(0.38f, sideScale - scaleDrop * (a - 1f));
                v.setTranslationX(sign * off);
                v.setScaleX(s);
                v.setScaleY(s);
                float cd = tw * 4.5f;
                if (Math.abs(v.getCameraDistance() - cd) > 1f) v.setCameraDistance(cd); // short camera: the turn reads as real 3D
                float turn = a < 1f ? 30f * a : Math.min(62f, 30f + 11f * (a - 1f));
                v.setRotationY(-sign * turn + (a < 0.5f ? 0f : lean));
                float edge = a > shownMax - 0.9f ? Math.max(0f, (shownMax - a) / 0.9f) : 1f;
                float al = (a < 1f ? 1f - sideAlpha * a : Math.max(0.35f, (1f - sideAlpha) - sideAlpha * 0.6f * (a - 1f))) * edge;
                v.setAlpha(clamp(al * (1f - fly * 0.6f), 0f, 1f));
            }
        }
        // draw order: far cards first, the middle one last (on top), so no card ever covers a nearer one
        if (drawOrder.length != n) drawOrder = new int[n];
        for (int i = 0; i < n; i++) drawOrder[i] = i;
        for (int i = 1; i < n; i++) {                                           // insertion sort, n is small
            int x = drawOrder[i];
            int j = i - 1;
            while (j >= 0 && depth[drawOrder[j]] < depth[x]) { drawOrder[j + 1] = drawOrder[j]; j--; }
            drawOrder[j + 1] = x;
        }
        boolean orderChanged = prevDrawOrder.length != n;
        if (!orderChanged) {
            for (int i = 0; i < n; i++) {
                if (prevDrawOrder[i] != drawOrder[i]) { orderChanged = true; break; }
            }
        }
        if (orderChanged) {
            if (prevDrawOrder.length != n) prevDrawOrder = new int[n];
            System.arraycopy(drawOrder, 0, prevDrawOrder, 0, n);
            invalidate();
        }
    }

    private float[] depth = new float[0];
    private int[] drawOrder = new int[0];

    @Override public void onViewAdded(View child) {
        super.onViewAdded(child);
        setChildrenDrawingOrderEnabled(true);
    }

    @Override protected int getChildDrawingOrder(int childCount, int i) {
        return drawOrder.length == childCount && childCount == items.size() ? drawOrder[i] : i;
    }

    /**
     * TABLET: one card made like an IPTV channel pill: a dark rounded square with the logo in it, the name under it.
     * The square lights up with the neon frame while the card is the selected (middle) one.
     */
    private static final java.util.HashMap<String, android.graphics.Bitmap> ROUND_CACHE = new java.util.HashMap<String, android.graphics.Bitmap>();

    /** Drops cached rounded logo bitmaps on Home hide / memory trim so background RAM stays low. */
    static void clearCache() {
        if (!ClaudeHome.showing()) {
            for (android.graphics.Bitmap bm : ROUND_CACHE.values()) {
                if (bm != null && !bm.isRecycled()) {
                    try { bm.recycle(); } catch (Throwable ignore) {}
                }
            }
        }
        ROUND_CACHE.clear();
    }

    /** The logo cut to a rounded square (corner radius = this share of its shorter side), cached by bitmap identity. */
    static android.graphics.Bitmap roundCorners(android.graphics.Bitmap src, float share) {
        if (src == null) return null;
        String key = System.identityHashCode(src) + "_" + Math.round(share * 100f);
        android.graphics.Bitmap cached = ROUND_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        try {
            int w = src.getWidth(), h = src.getHeight();
            android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(out);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
            p.setShader(new android.graphics.BitmapShader(src, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP));
            float r = Math.min(w, h) * share;
            c.drawRoundRect(new android.graphics.RectF(0, 0, w, h), r, r, p);
            if (ROUND_CACHE.size() > 32) ROUND_CACHE.clear();
            ROUND_CACHE.put(key, out);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    static View pill(android.content.Context a, android.graphics.Bitmap logo, String name) {
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int shortSide = Math.min(dm.widthPixels, dm.heightPixels);
        int side = Math.round(shortSide * 0.47f);                 // Enlarged bold card width for easy touch & D-Pad focus
        int tall = Math.round(shortSide * 0.63f);                 // ~0.75 aspect ratio matching TV launcher geometry
        final float rad = side * 0.18f;
        android.widget.LinearLayout b = new android.widget.LinearLayout(a);
        b.setOrientation(android.widget.LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setClipChildren(false);
        FrameLayout sq = new FrameLayout(a);
        final float tvK = side / 390f;
        sq.setBackground(new ClaudeCornerFrame(0xff161c2e, rad, true).scaled(tvK));
        sq.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); o.setAlpha(0f); }
        });
        sq.setClipToOutline(true);
        sq.setDuplicateParentStateEnabled(true);
        // Tight icon depth shadow (`0x42000000 -> 0x16000000 -> 0x00000000`) strictly behind centered logo
        View iconShadow = new View(a);
        android.graphics.drawable.GradientDrawable cushion = new android.graphics.drawable.GradientDrawable();
        cushion.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        cushion.setColors(new int[] {0x42000000, 0x16000000, 0x00000000});
        cushion.setGradientRadius(side * 0.27f);
        iconShadow.setBackground(cushion);
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(Math.round(side * 0.56f), Math.round(side * 0.56f), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        cLp.topMargin = Math.round(side * 0.20f);
        sq.addView(iconShadow, cLp);
        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int pad = Math.round(side * 0.12f);
        iv.setPadding(pad, pad, pad, Math.round(side * 0.25f));
        if (logo != null) iv.setImageBitmap(roundCorners(logo, 0.22f));
        sq.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        android.graphics.drawable.StateListDrawable fg = new android.graphics.drawable.StateListDrawable();
        fg.addState(new int[] {android.R.attr.state_selected}, new ClaudePills.NeonFrame(rad, 1.8f * tvK));
        fg.addState(new int[] {android.R.attr.state_focused}, new ClaudePills.NeonFrame(rad, 1.8f * tvK));
        fg.addState(new int[] {}, new android.graphics.drawable.ColorDrawable(0));
        sq.setForeground(fg);
        b.addView(sq, new android.widget.LinearLayout.LayoutParams(side, tall));
        android.widget.TextView t = new android.widget.TextView(a);
        t.setText(name);
        t.setTextColor(0xffffffff);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        float labelPx = side * 0.092f;
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, labelPx);
        if (name != null && !name.isEmpty()) {
            float maxTextW = side * 0.86f;
            float measured = t.getPaint().measureText(name) * 1.02f;
            if (measured > maxTextW && measured > 0f) {
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(side * 0.055f, labelPx * (maxTextW / measured)));
            }
        }
        t.setShadowLayer(10f, 0f, 2f, 0xdd000000);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(Math.round(side * 0.94f));
        t.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nl.bottomMargin = Math.round(side * 0.055f);
        sq.addView(t, nl);
        // Zero milky white gloss overlay over app logos: keep icons 100% crisp inside crystal glass
        b.setClipToPadding(false);
        sq.setClipChildren(false);
        sq.setClipToPadding(false);
        b.setContentDescription(name);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    // ---- a finger can drag the wheel -------------------------------------------------------------------------------

    private static boolean modalOverlayOpen() {
        try {
            return ClaudeSet.showing() || ClaudeJioGuide.isShowing();
        } catch (Throwable ignore) {
            return false;
        }
    }

    void cancelTouch() {
        if (dragging) {
            dragging = false;
            target = Math.round(pos);
            vel = 0f;
            fireSelect();
            kick();
        }
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        if (vt != null) { vt.recycle(); vt = null; }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (modalOverlayOpen()) {
            cancelTouch();
            return true;
        }
        ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (vt != null) { vt.recycle(); vt = null; }
            vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
            activePointerId = e.getPointerId(0);
            downX = lastX = e.getX();
            dragStartPos = pos;
            dragging = false;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (vt == null) vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
            int pIdx = activePointerId == MotionEvent.INVALID_POINTER_ID ? 0 : e.findPointerIndex(activePointerId);
            if (pIdx < 0) pIdx = 0;
            float cx = e.getX(pIdx);
            if (!dragging && Math.abs(cx - downX) > slop) {
                dragging = true;
                downX = lastX = cx;                                           // start from here: no jump by the touch slop
                dragStartPos = pos;
                vel = 0;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);   // nothing above may steal the swipe
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            if (!dragging && vt != null) { vt.recycle(); vt = null; }
        }
        return false;
    }

    private android.view.VelocityTracker vt;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (modalOverlayOpen()) {
            cancelTouch();
            return true;
        }
        ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
        // TABLET: a short finger move turns the wheel a whole card (was 0.8 card width per card: felt slow)
        // same feel as the IPTV wheel: about a third of a card of finger travel passes one card
        float per = Math.max(70f * density, (items.isEmpty() || items.get(0).getWidth() == 0 ? 300f * density : items.get(0).getWidth()) * 0.35f);
        if (vt == null) vt = android.view.VelocityTracker.obtain();
        vt.addMovement(e);
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                // the finger landed on empty space between cards: the wheel itself gets the touch, so start here
                vt.clear();
                vt.addMovement(e);
                activePointerId = e.getPointerId(0);
                downX = lastX = e.getX();
                dragStartPos = pos;
                dragging = false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = e.getActionIndex();
                activePointerId = e.getPointerId(idx);
                downX = lastX = e.getX(idx);
                dragStartPos = pos;
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int idx = e.getActionIndex();
                if (e.getPointerId(idx) == activePointerId) {
                    int next = idx == 0 ? 1 : 0;
                    if (next < e.getPointerCount()) {
                        activePointerId = e.getPointerId(next);
                        downX = lastX = e.getX(next);
                        dragStartPos = pos;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int pIdx = activePointerId == MotionEvent.INVALID_POINTER_ID ? 0 : e.findPointerIndex(activePointerId);
                if (pIdx < 0) pIdx = 0;
                float cx = e.getX(pIdx);
                if (!dragging && Math.abs(cx - downX) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    dragging = true;
                    downX = lastX = cx;
                    dragStartPos = pos;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    pos = dragStartPos - (cx - downX) / per;
                    target = Math.round(pos);
                    vel = 0;
                    apply();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    // fling: a quick flick carries on over several cards, like a phone list
                    float fly = 0;
                    float fv = 0;
                    if (vt != null) { vt.computeCurrentVelocity(1000, 12000f); fv = -vt.getXVelocity() / per; fly = fv * 0.30f; }     // same fling as the IPTV wheel
                    target = Math.round(pos + fly);              // the wheel goes round and round: no end to stop at
                    vel = clamp(fv, -40f, 40f);                  // carry the finger's speed on: the spring does not start from a stop (jerk)
                    fireSelect();
                    dragging = false;
                    kick();
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                if (vt != null) { vt.recycle(); vt = null; }
                return true;
            default:
                return true;
        }
    }
}
