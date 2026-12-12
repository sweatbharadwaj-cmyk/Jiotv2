package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Fully justified text (like Ctrl+J in Word) that works the same for Hindi and English: every line except the last one of a
 * paragraph is stretched to both edges by spreading the spare room between its words. Words are measured with the exact
 * font that draws them (a real bold, never a fake one), so nothing spills over the edge or gets cut.
 */
final class ClaudeJustText extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private String text = "";
    private float spacing = 1.18f;
    private List<String[]> lines = new ArrayList<String[]>();
    private List<Boolean> lastOfPara = new ArrayList<Boolean>();
    private int laidOutWidth = -1;

    ClaudeJustText(Context c, String text, float sizePx, int color, boolean bold) {
        super(c);
        this.text = text == null ? "" : text;
        p.setTextSize(sizePx);
        p.setColor(color);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        p.setFakeBoldText(false);
        p.setShadowLayer(3f, 0, 1f, 0xcc000000);
    }

    void setLineSpacing(float mult) {
        spacing = mult;
        laidOutWidth = -1;
        requestLayout();
    }

    private float lineHeight() {
        Paint.FontMetrics fm = p.getFontMetrics();
        return (fm.descent - fm.ascent) * spacing;
    }

    /** Splits every paragraph into lines that fit `w`; a word wider than the whole line is broken by characters. */
    private void layout(int w) {
        lines = new ArrayList<String[]>();
        lastOfPara = new ArrayList<Boolean>();
        if (w <= 0) return;
        float space = p.measureText(" ");
        for (String para : text.split("\n", -1)) {
            List<String> words = new ArrayList<String>();
            for (String wd : para.trim().split("\\s+")) {
                if (wd.length() == 0) continue;
                if (p.measureText(wd) <= w) {
                    words.add(wd);
                } else {                                 // a very long word: cut it into pieces that fit
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < wd.length(); i++) {
                        if (b.length() > 0 && p.measureText(b.toString() + wd.charAt(i)) > w) {
                            words.add(b.toString());
                            b.setLength(0);
                        }
                        b.append(wd.charAt(i));
                    }
                    if (b.length() > 0) words.add(b.toString());
                }
            }
            if (words.isEmpty()) {
                lines.add(new String[0]);
                lastOfPara.add(true);
                continue;
            }
            List<String> cur = new ArrayList<String>();
            float curW = 0;
            for (String wd : words) {
                float ww = p.measureText(wd);
                float need = cur.isEmpty() ? ww : curW + space + ww;
                if (!cur.isEmpty() && need > w) {
                    lines.add(cur.toArray(new String[0]));
                    lastOfPara.add(false);
                    cur = new ArrayList<String>();
                    curW = 0;
                    need = ww;
                }
                cur.add(wd);
                curW = need;
            }
            lines.add(cur.toArray(new String[0]));
            lastOfPara.add(true);
        }
        laidOutWidth = w;
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int inner = w - getPaddingLeft() - getPaddingRight();
        if (inner != laidOutWidth) layout(inner);
        int h = Math.round(lines.size() * lineHeight()) + getPaddingTop() + getPaddingBottom() + 2;
        setMeasuredDimension(w, h);
    }

    @Override protected void onDraw(Canvas c) {
        int inner = getWidth() - getPaddingLeft() - getPaddingRight();
        if (inner != laidOutWidth) layout(inner);
        Paint.FontMetrics fm = p.getFontMetrics();
        float lh = lineHeight(), y = getPaddingTop() - fm.ascent, space = p.measureText(" ");
        float x0 = getPaddingLeft();
        for (int i = 0; i < lines.size(); i++) {
            String[] ws = lines.get(i);
            if (ws.length > 0) {
                float sum = 0;
                for (String wd : ws) sum += p.measureText(wd);
                boolean stretch = !lastOfPara.get(i) && ws.length > 1;
                float gap = stretch ? (inner - sum) / (ws.length - 1) : space;
                float x = x0;
                for (String wd : ws) {
                    c.drawText(wd, x, y, p);
                    x += p.measureText(wd) + gap;
                }
            }
            y += lh;
        }
    }
}
