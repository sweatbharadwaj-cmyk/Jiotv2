package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Ultra-fast virtual grid with true view recycling (scrap pool) for 60/120 FPS buttery smooth scrolling:
 * - Scrap Pool View Recycling: Keeps active memory to ~40 views total, eliminating GC pauses completely.
 * - Exact-bounds Layout: Direct positioning without child measurement passes during scroll.
 * - Silky-Smooth OverScroller: Tuned friction (0.0028f) for long, elegant travel.
 * - Instant tap dispatching to child cards.
 */
final class ClaudeGrid extends ViewGroup {
    interface Binder {
        View make(int pos);
        void bind(View v, int pos);
    }

    interface Scrolled {
        void at(int firstPos, int lastPos, int total);
    }

    private Binder binder;
    private Scrolled scrolled;
    private int cols = 3, itemW, itemH, rowH, count, hdrH, padSide, colW;
    private View header, overlay;
    private final HashMap<Integer, View> live = new HashMap<Integer, View>();
    private final ArrayList<View> scrap = new ArrayList<View>();
    private final OverScroller scroller;
    private VelocityTracker vt;
    private final int slop, minFling, maxFling;
    private float downX, downY, lastY;
    private long downTime;
    private long lastScrollTime;
    private boolean dragging, wasFlinging;
    private int lastP0 = -1, lastP1 = -1;
    private static final java.util.Set<ClaudeGrid> INSTANCES = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<ClaudeGrid, Boolean>());

    ClaudeGrid(Context c) {
        super(c);
        INSTANCES.add(this);
        scroller = new OverScroller(c);
        scroller.setFriction(0.0028f); // Silky-smooth glide for 10,000+ items
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity();
        maxFling = vc.getScaledMaximumFlingVelocity();
        setWillNotDraw(false);
        setClipChildren(true);
    }

    void onScrolled(Scrolled s) {
        scrolled = s;
    }

    void setHeader(View h, int heightPx) {
        if (header != null) removeView(header);
        header = h;
        hdrH = heightPx;
        if (h != null) addView(h, 0);
        requestLayout();
    }

    void setOverlay(View v) {
        if (overlay != null) removeView(overlay);
        overlay = v;
        if (v != null) addView(v);
        requestLayout();
    }

    /** New list: cols columns, each cell itemW x itemH inside a row of rowH. */
    void setItems(int n, int columns, int w, int h, int rh, int sidePad, Binder b) {
        barFocus = false;
        for (View v : live.values()) removeView(v);
        live.clear();
        scrap.clear();
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View child = getChildAt(i);
            if (child != header && child != overlay) removeViewAt(i);
        }
        lastP0 = -1;
        lastP1 = -1;
        cursor = -1;
        count = n;
        cols = Math.max(1, columns);
        itemW = w;
        itemH = h;
        rowH = rh;
        padSide = sidePad;
        binder = b;
        scroller.forceFinished(true);
        scrollTo(0, 0);
        requestLayout();
        post(new Runnable() {
            @Override public void run() { refresh(); }
        });
    }

    private int contentH() {
        int rows = (count + cols - 1) / cols;
        return hdrH + rows * rowH + rowH / 2;
    }

    private int maxScroll() {
        return Math.max(0, contentH() - getHeight());
    }

    @Override protected void onMeasure(int wm, int hm) {
        int w = MeasureSpec.getSize(wm), h = MeasureSpec.getSize(hm);
        setMeasuredDimension(w, h);
        colW = Math.max(1, (w - 2 * padSide) / cols);
        if (header != null) header.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hdrH, MeasureSpec.EXACTLY));
        if (overlay != null) overlay.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (header != null) header.layout(0, 0, r - l, hdrH);
        if (overlay != null) overlay.layout(0, getScrollY(), r - l, getScrollY() + (b - t));
        if (changed) {
            for (View v : live.values()) removeView(v);
            live.clear();
            scrap.clear();
        }
        refresh();
    }

    private void refresh() {
        if (binder == null || getWidth() == 0 || count == 0) {
            if (header != null) header.layout(0, 0, getWidth(), hdrH);
            return;
        }
        int sy = getScrollY(), h = getHeight();
        int first = Math.max(0, (sy - hdrH) / rowH - 1);
        int last = Math.min((count + cols - 1) / cols - 1, (sy + h - hdrH) / rowH + 1);
        int p0 = first * cols, p1 = Math.min(count - 1, last * cols + cols - 1);

        // Recycle offscreen views into scrap pool
        Iterator<Map.Entry<Integer, View>> it = live.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, View> e = it.next();
            if (e.getKey() < p0 || e.getKey() > p1) {
                View v = e.getValue();
                removeViewInLayout(v);
                it.remove();
                if (scrap.size() < 72) scrap.add(v);
            }
        }

        // Bind on-screen positions
        for (int p = p0; p <= p1; p++) {
            View v = live.get(p);
            boolean isNew = false;
            if (v == null) {
                while (!scrap.isEmpty()) {
                    View cand = scrap.remove(scrap.size() - 1);
                    ViewGroup.LayoutParams lp = cand.getLayoutParams();
                    if (lp != null && lp.height == itemH && lp.width == itemW) {
                        v = cand;
                        break;
                    }
                }
                if (v != null) {
                    binder.bind(v, p);
                } else {
                    v = binder.make(p);
                    if (v == null) continue;
                    binder.bind(v, p);
                }
                if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
                ViewGroup.LayoutParams vlp = v.getLayoutParams();
                if (vlp == null) vlp = new ViewGroup.LayoutParams(itemW, itemH);
                else { vlp.width = itemW; vlp.height = itemH; }
                addViewInLayout(v, -1, vlp, true);
                live.put(p, v);
                isNew = true;
            }
            if (isNew) {                                   // recycled tiles must not keep the cursor's enlargement
                boolean cur = p == cursor;
                if (cur) { v.setPivotX(itemW / 2f); v.setPivotY(boxH > 0 ? boxH / 2f : itemH / 2f); }
                v.setScaleX(cur ? 1.08f : 1f);
                v.setScaleY(cur ? 1.08f : 1f);
                v.setElevation(cur ? 12f : 0f);
            }
            int row = p / cols, col = p % cols;
            int x = padSide + col * colW + (colW - itemW) / 2;
            int y = hdrH + row * rowH;
            if (isNew || v.getLeft() != x || v.getTop() != y || v.getWidth() != itemW || v.getHeight() != itemH) {
                v.measure(MeasureSpec.makeMeasureSpec(itemW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(itemH, MeasureSpec.EXACTLY));
                v.layout(x, y, x + itemW, y + itemH);
            }
        }

        if (header != null && (header.getTop() != 0 || header.getWidth() != getWidth())) {
            header.layout(0, 0, getWidth(), hdrH);
        }
        if (overlay != null && (overlay.getTop() != sy || overlay.getHeight() != h || overlay.getWidth() != getWidth())) {
            overlay.layout(0, sy, getWidth(), sy + h);
        }
        if (scrolled != null && (p0 != lastP0 || p1 != lastP1)) {
            lastP0 = p0;
            lastP1 = p1;
            scrolled.at(p0, p1, count);
        }
    }

    private boolean snapRows, needSnap;

    /** IPTV: after every scroll the list settles on a whole row, so 3 full rows are always on screen (nothing cut). */
    void setSnap(boolean on) { snapRows = on; }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(0, scroller.getCurrY());
            applyCursorScale();
            lastScrollTime = android.os.SystemClock.uptimeMillis();
            refresh();
            postInvalidateOnAnimation();
        } else if (snapRows && needSnap && !dragging && rowH > 0) {
            needSnap = false;
            int sy = getScrollY();
            int tgt = Math.max(0, Math.min(maxScroll(), Math.round(sy / (float) rowH) * rowH));
            if (tgt != sy) {
                scroller.startScroll(0, sy, 0, tgt - sy, 180);
                postInvalidateOnAnimation();
            }
        }
    }

    public boolean isScrolling() {
        return dragging || wasFlinging || !scroller.isFinished() || (android.os.SystemClock.uptimeMillis() - lastScrollTime < 300);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = lastY = e.getY();
                downTime = e.getEventTime();
                dragging = false;
                wasFlinging = !scroller.isFinished();
                if (wasFlinging) {
                    scroller.abortAnimation();
                }
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dy = Math.abs(e.getY() - downY);
                float dx = Math.abs(e.getX() - downX);
                // A grid card is tappable, but any deliberate movement in either
                // direction belongs to browsing.  Previously horizontal drags stayed
                // with the card and Android delivered an accidental click on release.
                if (!dragging && Math.max(dy, dx) > slop) {
                    dragging = true;
                    lastY = e.getY();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (vt != null) vt.addMovement(e);
                return dragging;
            }
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = lastY = e.getY();
                downTime = e.getEventTime();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging && Math.max(Math.abs(e.getY() - downY), Math.abs(e.getX() - downX)) > slop) {
                    dragging = true;
                    lastY = e.getY();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    int oldSy = getScrollY();
                    int maxS = maxScroll();
                    int delta = Math.round(lastY - e.getY());
                    int ny = Math.max(0, Math.min(maxS, oldSy + delta));
                    if (ny != oldSy) {
                        scrollTo(0, ny);
                        lastScrollTime = android.os.SystemClock.uptimeMillis();
                        refresh();
                        lastY = (ny == 0 || ny == maxS) ? e.getY() : lastY - (ny - oldSy);
                    } else if (delta != 0) {
                        lastY = e.getY();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float totalDy = Math.abs(e.getY() - downY);
                float totalDx = Math.abs(e.getX() - downX);
                long dt = e.getEventTime() - downTime;
                long timeSinceScroll = android.os.SystemClock.uptimeMillis() - lastScrollTime;
                // Do not turn the end of a scroll/fling into an item click.
                if (!dragging && !wasFlinging && totalDy <= slop && totalDx <= slop && dt < 350 && timeSinceScroll > 250) {
                    float clickX = e.getX();
                    float clickY = e.getY() + getScrollY();
                    for (int i = 0; i < getChildCount(); i++) {
                        View ch = getChildAt(i);
                        if (ch.getVisibility() == View.VISIBLE &&
                                clickX >= ch.getLeft() && clickX <= ch.getRight() &&
                                clickY >= ch.getTop() && clickY <= ch.getBottom()) {
                            ch.performClick();
                            break;
                        }
                    }
                } else {
                    vt.computeCurrentVelocity(1000, maxFling);
                    float v = -vt.getYVelocity() * 2.2f;
                    if (Math.abs(v) > minFling) {
                        scroller.fling(0, getScrollY(), 0, Math.round(v), 0, 0, 0, maxScroll());
                        postInvalidateOnAnimation();
                    }
                }
                if (vt != null) { vt.recycle(); vt = null; }
                dragging = false;
                wasFlinging = false;
                if (snapRows) { needSnap = true; postInvalidateOnAnimation(); }
                return true;
            }
            default:
                return true;
        }
    }

    // ---- TV remote cursor: a visible, enlarged tile that the D-pad moves (touch keeps working as before)
    private int cursor = -1;
    private int boxW = 0, boxH = 0;     // size of the logo/poster box inside a cell: only the box is framed, not the plain name below

    void setCursorBox(int logoHeightPx) { boxW = 0; boxH = logoHeightPx; }
    void setCursorBox(int logoWidthPx, int logoHeightPx) { boxW = logoWidthPx; boxH = logoHeightPx; }
    private final android.graphics.Paint curPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF curRect = new android.graphics.RectF();

    int getCursor() { return cursor; }
    int columns() { return cols; }
    int count() { return count; }

    /** Releases recycled scrap views (and hidden live card views on deep trim) to reduce background RAM. */
    static void trimAll(boolean deep) {
        for (ClaudeGrid g : new java.util.ArrayList<ClaudeGrid>(INSTANCES)) {
            if (g == null) continue;
            g.scrap.clear();
            if (deep && !g.isShown()) {
                for (View v : g.live.values()) g.removeView(v);
                g.live.clear();
                g.lastP0 = -1;
                g.lastP1 = -1;
            }
        }
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == View.VISIBLE && live.isEmpty() && count > 0 && binder != null) {
            post(new Runnable() { @Override public void run() { refresh(); } });
        }
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == View.VISIBLE && isShown() && live.isEmpty() && count > 0 && binder != null) {
            post(new Runnable() { @Override public void run() { refresh(); } });
        }
    }

    /** Moves the remote cursor to p, scrolls so its row is fully on screen, and enlarges that tile. */
    void setCursor(int p) { setCursor(p, false); }

    /** fast = remote key held down: jump straight there (no animation) so holding a key scrolls quickly. */
    void setCursor(int p, boolean fast) {
        if (count == 0) { cursor = -1; return; }
        int np = Math.max(0, Math.min(count - 1, p));
        View old = live.get(cursor);
        if (old != null) { old.animate().cancel(); old.setScaleX(1f); old.setScaleY(1f); old.setElevation(0f); }
        cursor = np;
        int rh = Math.max(1, rowH);
        int row = np / cols, top = hdrH + row * rh, bottom = top + itemH, sy = getScrollY(), h = getHeight();
        int margin = rh / 3, target = sy;
        if (top - margin < sy) target = Math.max(0, top - margin - (row == 0 ? hdrH : 0));
        else if (bottom + margin > sy + h) target = Math.min(maxScroll(), bottom + margin - h);
        if (target != sy && fast) {
            scroller.forceFinished(true);
            scrollTo(0, target);
            lastScrollTime = android.os.SystemClock.uptimeMillis();
            refresh();
        } else if (target != sy) {
            scroller.forceFinished(true);
            scroller.startScroll(0, sy, 0, target - sy, 90);
            postInvalidateOnAnimation();
        } else {
            refresh();
        }
        applyCursorScale(fast);
        invalidate();
    }

    /** Presses the tile under the cursor (same as tapping it). */
    boolean clickCursor() {
        if (cursor < 0 || cursor >= count) return false;
        View v = live.get(cursor);
        if (v == null) {
            setCursor(cursor, true);
            v = live.get(cursor);
        }
        if (v == null) return false;
        v.performClick();
        return true;
    }

    private void applyCursorScale() { applyCursorScale(false); }

    private void applyCursorScale(boolean fast) {
        View v = live.get(cursor);
        if (v != null && v.getScaleX() < 1.04f) {
            v.setElevation(4f);
            v.setPivotX(v.getWidth() / 2f);
            v.setPivotY(boxH > 0 ? boxH / 2f : v.getHeight() / 2f);   // grow around the logo, not the whole card
            if (fast) {
                v.animate().cancel();
                v.setScaleX(1.035f);
                v.setScaleY(1.035f);
            } else {
                v.animate().scaleX(1.035f).scaleY(1.035f).setDuration(90).start();
            }
        }
    }

    private android.graphics.LinearGradient cachedGlowShader, cachedRingShader;
    private float cachedShL = Float.NaN, cachedShT, cachedShR, cachedShB;

    @Override protected void dispatchDraw(android.graphics.Canvas c) {
        super.dispatchDraw(c);
        drawScrollbar(c);
        View v = live.get(cursor);
        if (v == null) return;
        float sx = v.getScaleX();
        float bw = boxW > 0 ? Math.min(boxW, v.getWidth()) : v.getWidth();
        float logoH = boxH > 0 ? Math.min(boxH, v.getHeight()) : v.getHeight();
        float px = v.getLeft() + v.getPivotX(), py = v.getTop() + v.getPivotY();
        // frame only the centered logo/poster box (scaled around its pivot), not the plain text name under it
        float l = px - (bw / 2f) * sx, t = py - (v.getPivotY()) * sx;
        float r = px + (bw / 2f) * sx, b = py + (logoH - v.getPivotY()) * sx;
        // owner 2026-12-09: a weak ring that sits on the pill's own edge, not a bright frame floating above it
        float sw = Math.max(3f, bw * 0.013f), rad = bw * 0.20f;
        curRect.set(l + sw * 0.8f, t + sw * 0.8f, r - sw * 0.8f, b - sw * 0.8f);
        if (cachedGlowShader == null || l != cachedShL || t != cachedShT || r != cachedShR || b != cachedShB) {
            cachedShL = l; cachedShT = t; cachedShR = r; cachedShB = b;
            cachedGlowShader = new android.graphics.LinearGradient(l, t, r, b,
                    new int[]{0x22ff2e93, 0x22a855f7, 0x2200f5d4, 0x22facc15}, null, android.graphics.Shader.TileMode.CLAMP);
            cachedRingShader = new android.graphics.LinearGradient(l, t, r, b,
                    new int[]{0x88ff2e93, 0x88a855f7, 0x8800f5d4, 0x88facc15}, null, android.graphics.Shader.TileMode.CLAMP);
        }
        curPaint.setStyle(android.graphics.Paint.Style.STROKE);
        curPaint.setStrokeWidth(sw * 2.2f);
        curPaint.setShader(cachedGlowShader);
        c.drawRoundRect(curRect, rad, rad, curPaint);
        curPaint.setStrokeWidth(sw);
        curPaint.setShader(cachedRingShader);
        c.drawRoundRect(curRect, rad, rad, curPaint);
        curPaint.setShader(null);
        curPaint.setStrokeWidth(Math.max(1f, sw * 0.5f));
        curPaint.setColor(0x66ffffff);                     // crisp white specular inner hairline bevel
        c.drawRoundRect(curRect, rad, rad, curPaint);
    }

    // ---- "pipeline": a scrollbar on the right edge; grab it and drag to fly through 15k channels
    private boolean barDrag = false;
    private final android.graphics.RectF barRect = new android.graphics.RectF();

    // the remote can stand on the pipeline too: RIGHT from the last column, then UP / DOWN fly through the list
    private boolean barFocus = false;

    boolean barFocused() { return barFocus; }

    void setBarFocus(boolean on) {
        barFocus = on;
        invalidate();
    }

    /** UP / DOWN on the pipeline: one press = 1% of the list, held = faster (3%, then 6%); the cursor goes along. */
    void barStep(int dir, int rep) {
        if (count == 0) return;
        int rows = (count + cols - 1) / cols;
        float pct = rep < 3 ? 0.01f : rep < 15 ? 0.03f : 0.06f;
        int dRows = Math.max(1, Math.round(rows * pct));
        int c0 = cursor < 0 ? firstVisible() : cursor;
        setCursor(Math.max(0, Math.min(count - 1, c0 + dir * dRows * cols)), true);
    }

    private static final int[] BAR_THUMB_COLS = {0xffff2e93, 0xffa855f7, 0xff00f5d4, 0xfffacc15};
    private android.graphics.LinearGradient barThumbShader;
    private final android.graphics.Matrix barThumbMat = new android.graphics.Matrix();
    private float cachedBarThumbH = -1f;

    private float barW() { return Math.max(11f, getWidth() * 0.0085f) * (barFocus ? 1.6f : 1f); }
    private float barZone() { return Math.min(72f, Math.max(40f, barW() * 3.0f + 16f)); }   // crisp right-edge scrubber zone clear of cards & corner gear

    private void drawScrollbar(android.graphics.Canvas c) {
        int max = maxScroll();
        if (max <= 0 || getHeight() == 0) return;
        float sy = getScrollY(), h = getHeight(), top = sy + hdrH, track = h - hdrH - 16f;
        float thumb = Math.max(h * 0.07f, track * h / (float) contentH());
        float y = top + (track - thumb) * (sy / (float) max);
        float w = barW(), x = getWidth() - w - 10f;
        curPaint.setStyle(android.graphics.Paint.Style.FILL);
        barRect.set(x - (barDrag ? w * 0.4f : 0f), y, x + w + (barDrag ? w * 0.4f : 0f), y + thumb);
        if (barThumbShader == null || Math.abs(thumb - cachedBarThumbH) > 0.5f) {
            cachedBarThumbH = thumb;
            barThumbShader = new android.graphics.LinearGradient(0, 0, 0, Math.max(1f, thumb),
                    BAR_THUMB_COLS, null, android.graphics.Shader.TileMode.CLAMP);
        }
        barThumbMat.setTranslate(0f, y);
        barThumbShader.setLocalMatrix(barThumbMat);
        curPaint.setShader(barThumbShader);
        c.drawRoundRect(barRect, w, w, curPaint);                              // crystal translucent pipeline thumb
        curPaint.setShader(null);
        if (barFocus) {
            curPaint.setStyle(android.graphics.Paint.Style.STROKE);
            curPaint.setStrokeWidth(3f);
            curPaint.setColor(0xe6ffffff);
            barRect.inset(-4f, -4f);
            c.drawRoundRect(barRect, w + 4f, w + 4f, curPaint);
            curPaint.setStyle(android.graphics.Paint.Style.FILL);
        }
        int n = count();
        if (n > 0) {
            int at = cursor >= 0 ? cursor : Math.round((sy / (float) max) * (n - 1));
            String lab = (at + 1) + " / " + n;
            float ts = Math.max(15f, getWidth() * 0.0088f);
            curPaint.setTextSize(ts);
            curPaint.setFakeBoldText(true);
            float lw = curPaint.measureText(lab), ty = Math.max(top + ts + 6f, Math.min(top + track - 4f, y + thumb / 2f + ts / 3f));
            barRect.set(x - lw - 22f, ty - ts - 2f, x - 8f, ty + ts * 0.34f);
            float pRad = barRect.height() / 2f;
            curPaint.setStyle(android.graphics.Paint.Style.FILL);
            curPaint.setColor(0x280c1c36);                                     // crystal-transparent frosted glass pill
            c.drawRoundRect(barRect, pRad, pRad, curPaint);
            curPaint.setStyle(android.graphics.Paint.Style.STROKE);
            curPaint.setStrokeWidth(1.5f);
            curPaint.setColor(0x78ffffff);
            c.drawRoundRect(barRect, pRad, pRad, curPaint);
            curPaint.setStyle(android.graphics.Paint.Style.FILL);
            curPaint.setColor(0xf2f8fafc);
            c.drawText(lab, x - lw - 15f, ty, curPaint);
            curPaint.setFakeBoldText(false);
        }
    }
    private void barScrollTo(float touchY) {
        int max = maxScroll();
        if (max <= 0) return;
        float frac = (touchY - hdrH) / Math.max(1f, getHeight() - hdrH);
        frac = Math.max(0f, Math.min(1f, frac));
        scroller.forceFinished(true);
        scrollTo(0, Math.round(frac * max));
        lastScrollTime = android.os.SystemClock.uptimeMillis();
        refresh();
        invalidate();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        ClaudeLife.lastInput = android.os.SystemClock.uptimeMillis();
        int a = e.getActionMasked();
        float gearGuard = Math.max(64f, Math.min(getWidth(), getHeight()) * 0.085f);
        if (a == MotionEvent.ACTION_DOWN && maxScroll() > 0
                && e.getX() >= getWidth() - barZone()
                && e.getY() > hdrH && e.getY() < getHeight() - gearGuard) {
            barDrag = true;
        }
        if (barDrag) {
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) barScrollTo(e.getY());
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { barDrag = false; invalidate(); }
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    int firstVisible() {
        return Math.max(0, Math.min(count - 1, Math.max(0, getScrollY() - hdrH) / Math.max(1, rowH) * cols));
    }

    void kick() {
        refresh();
    }
}
