package com.jio.jioplay.jiotvplustwo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Crisp vector icons drawn with Canvas on a 24x24 grid (resolution independent). */
public final class ClaudeIcon extends Drawable {
    public static final int GUIDE = 0, HEART = 1, LOCK = 2, POPUP = 3, KEY = 4, UPDATE = 5, RADIO = 6,
            MUSIC = 7, VIDEO = 8, CHANNELS = 9, AUDIO = 10, ABOUT = 11, LOGOUT = 12,
            PREV = 13, NEXT = 14, PLAY = 15, PAUSE = 16, STOP = 17, GEAR = 18, DISH = 19, GLOBE = 20, SEARCH = 21, SERIES = 22, MIC = 23, HOME = 24, CINEMA = 25,
            ASPECT = 26, CAPTIONS = 27;

    private final int type;
    private final int hole;
    private final Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shSt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shFl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hiSt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hiFl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpR = new RectF();
    private final Path tmpP = new Path();
    private final Path tmpQ = new Path();

    public ClaudeIcon(int type, int holeColor) {
        this(type, holeColor, 0xffffffff);
    }

    public ClaudeIcon(int type, int holeColor, int glyph) {
        this.type = type;
        this.hole = holeColor;
        initStroke(st, glyph);
        initFill(fl, glyph);
        Shader relief = makeReliefShader(glyph);
        st.setShader(relief);
        fl.setShader(relief);
        initStroke(shSt, 0x88000000);
        initFill(shFl, 0x88000000);
        initStroke(hiSt, 0x44ffffff);
        initFill(hiFl, 0x44ffffff);
        cut.setStyle(Paint.Style.FILL);
        cut.setColor(holeColor);
    }

    private static void initStroke(Paint p, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private static void initFill(Paint p, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private static int mixArgb(int c1, int c2, float keepC1) {
        float k2 = 1f - keepC1;
        int a = Math.round(((c1 >>> 24) & 0xff) * keepC1 + ((c2 >>> 24) & 0xff) * k2);
        int r = Math.round(((c1 >> 16) & 0xff) * keepC1 + ((c2 >> 16) & 0xff) * k2);
        int g = Math.round(((c1 >> 8) & 0xff) * keepC1 + ((c2 >> 8) & 0xff) * k2);
        int b = Math.round((c1 & 0xff) * keepC1 + (c2 & 0xff) * k2);
        return ((a & 0xff) << 24) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
    }

    private static Shader makeReliefShader(int glyph) {
        int alpha = (glyph >>> 24) & 0xff;
        if (alpha == 0) alpha = 0xff;
        if ((glyph & 0x00ffffff) == 0x00ffffff) {
            return new LinearGradient(0f, 2f, 0f, 22f,
                    new int[] {(alpha << 24) | 0xffffff, (alpha << 24) | 0xf1f5f9, (alpha << 24) | 0xcbd5e1},
                    new float[] {0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
        }
        int hi = (alpha << 24) | (mixArgb(glyph, 0xffffffff, 0.65f) & 0x00ffffff);
        int lo = (alpha << 24) | (mixArgb(glyph, 0xff090d16, 0.62f) & 0x00ffffff);
        return new LinearGradient(0f, 2f, 0f, 22f, new int[] {hi, glyph, lo}, new float[] {0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
    }

    private static Path gear;
    private static final String GEAR_D = "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z";

    /** Minimal SVG path reader (M L H V C S Q Z, absolute and relative) for the 24x24 icon grid. */
    private static Path svg(String d) {
        Path p = new Path();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([MmLlHhVvCcSsZz])|(-?[0-9]*\\.?[0-9]+(?:e-?[0-9]+)?)").matcher(d);
        java.util.ArrayList<String> tok = new java.util.ArrayList<String>();
        while (m.find()) tok.add(m.group());
        int i = 0;
        char cmd = 'M';
        float cx = 0, cy = 0, sx = 0, sy = 0, lx = 0, ly = 0;   // current point, subpath start, last control point
        while (i < tok.size()) {
            String t = tok.get(i);
            if (Character.isLetter(t.charAt(0))) {
                cmd = t.charAt(0);
                i++;
                if (cmd == 'z' || cmd == 'Z') {
                    p.close();
                    cx = sx;
                    cy = sy;
                }
                continue;
            }
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M': {
                    float x = Float.parseFloat(tok.get(i++)), y = Float.parseFloat(tok.get(i++));
                    if (rel) { x += cx; y += cy; }
                    p.moveTo(x, y);
                    cx = sx = x; cy = sy = y; lx = x; ly = y;
                    cmd = rel ? 'l' : 'L';
                    break;
                }
                case 'L': {
                    float x = Float.parseFloat(tok.get(i++)), y = Float.parseFloat(tok.get(i++));
                    if (rel) { x += cx; y += cy; }
                    p.lineTo(x, y);
                    cx = lx = x; cy = ly = y;
                    break;
                }
                case 'H': {
                    float x = Float.parseFloat(tok.get(i++));
                    if (rel) x += cx;
                    p.lineTo(x, cy);
                    cx = lx = x; ly = cy;
                    break;
                }
                case 'V': {
                    float y = Float.parseFloat(tok.get(i++));
                    if (rel) y += cy;
                    p.lineTo(cx, y);
                    cy = ly = y; lx = cx;
                    break;
                }
                case 'C': {
                    float x1 = Float.parseFloat(tok.get(i++)), y1 = Float.parseFloat(tok.get(i++));
                    float x2 = Float.parseFloat(tok.get(i++)), y2 = Float.parseFloat(tok.get(i++));
                    float x = Float.parseFloat(tok.get(i++)), y = Float.parseFloat(tok.get(i++));
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    p.cubicTo(x1, y1, x2, y2, x, y);
                    lx = x2; ly = y2; cx = x; cy = y;
                    break;
                }
                case 'S': {
                    float x2 = Float.parseFloat(tok.get(i++)), y2 = Float.parseFloat(tok.get(i++));
                    float x = Float.parseFloat(tok.get(i++)), y = Float.parseFloat(tok.get(i++));
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1 = 2 * cx - lx, y1 = 2 * cy - ly;
                    p.cubicTo(x1, y1, x2, y2, x, y);
                    lx = x2; ly = y2; cx = x; cy = y;
                    break;
                }
                default:
                    i++;
            }
        }
        return p;
    }

    private RectF r(float l, float t, float rr, float b) {
        tmpR.set(l, t, rr, b);
        return tmpR;
    }

    private static final java.util.HashMap<Integer, Path> MAT = new java.util.HashMap<Integer, Path>();

    private static String material(int t) {
        switch (t) {
            case CHANNELS: return "M21,6h-7.59l3.29,-3.29L16,2l-4,4 -4,-4 -0.71,0.71L10.59,6L3,6c-1.1,0 -2,0.89 -2,2v12c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2L23,8c0,-1.11 -0.9,-2 -2,-2zM21,20L3,20L3,8h18v12zM9,10v8l7,-4z";
            case VIDEO: return "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z";
            case SERIES: return "M4,6H2v14c0,1.1 0.9,2 2,2h14v-2H4V6zM20,2H8c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM12,14.5v-9l6,4.5 -6,4.5z";
            case RADIO: return "M3.24,6.15C2.51,6.43 2,7.17 2,8v12c0,1.1 0.89,2 2,2h16c1.11,0 2,-0.9 2,-2V8c0,-1.11 -0.89,-2 -2,-2H8.3l8.26,-3.34L15.88,1 3.24,6.15zM7,20c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3zM20,12h-2v-2h-2v2H4V8h16v4z";
            case SEARCH: return "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z";
            case MIC: return "M12,14c1.66,0 3,-1.34 3,-3V5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z";
            case HEART: return "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z";
            case HOME: return "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z";
            case CINEMA: return "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z";
            default: return null;
        }
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        if (s <= 0f) return;
        c.save();
        c.translate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
        c.scale(s, s);
        // 1. Recessed studio drop shadow
        c.save();
        c.translate(0.45f, 0.95f);
        drawShape(c, shFl, shSt, null);
        c.restore();
        // 2. Subtle upper specular rim peeking cleanly above bevel
        c.save();
        c.translate(0f, -0.32f);
        drawShape(c, hiFl, hiSt, null);
        c.restore();
        // 3. Brushed metallic / shaded 3D glyph body
        drawShape(c, fl, st, cut);
        c.restore();
    }

    private void drawShape(Canvas c, Paint fp, Paint sp, Paint cp) {
        sp.setStrokeWidth(1.9f);
        String md = material(type);
        if (md != null) {
            Path mp = MAT.get(type);
            if (mp == null) {
                mp = svg(md);
                mp.setFillType(Path.FillType.EVEN_ODD);
                MAT.put(type, mp);
            }
            c.save();
            c.translate(12, 12);
            c.scale(1.06f, 1.06f);
            c.translate(-12, -12);
            c.drawPath(mp, fp);
            c.restore();
            return;
        }
        switch (type) {
            case GUIDE: {
                // Sleek TV screen bezel + stand housing a 3-row EPG programme grid
                sp.setStrokeWidth(1.75f);
                c.drawRoundRect(r(2.6f, 3.6f, 21.4f, 17.2f), 2.6f, 2.6f, sp);
                c.drawLine(12f, 17.2f, 12f, 19.8f, sp);
                c.drawLine(8.2f, 20.0f, 15.8f, 20.0f, sp);
                Path p = tmpP; p.reset();
                p.moveTo(5.3f, 5.7f);
                p.lineTo(5.3f, 8.1f);
                p.lineTo(7.7f, 6.9f);
                p.close();
                c.drawPath(p, fp);
                c.drawRoundRect(r(9.2f, 6.1f, 14.4f, 7.7f), 0.8f, 0.8f, fp);
                c.drawRoundRect(r(15.6f, 6.1f, 18.7f, 7.7f), 0.8f, 0.8f, fp);
                c.drawRoundRect(r(5.3f, 9.6f, 7.5f, 11.2f), 0.7f, 0.7f, fp);
                c.drawRoundRect(r(9.2f, 9.6f, 12.4f, 11.2f), 0.8f, 0.8f, fp);
                c.drawRoundRect(r(13.6f, 9.6f, 18.7f, 11.2f), 0.8f, 0.8f, fp);
                c.drawRoundRect(r(5.3f, 13.1f, 7.5f, 14.7f), 0.7f, 0.7f, fp);
                c.drawRoundRect(r(9.2f, 13.1f, 15.0f, 14.7f), 0.8f, 0.8f, fp);
                c.drawRoundRect(r(16.2f, 13.1f, 18.7f, 14.7f), 0.8f, 0.8f, fp);
                break;
            }
            case HEART: {
                Path p = tmpP; p.reset();
                p.moveTo(12, 21);
                p.cubicTo(12, 21, 3, 14.6f, 3, 8.8f);
                p.cubicTo(3, 6, 5.2f, 4, 7.6f, 4);
                p.cubicTo(9.4f, 4, 11, 5, 12, 6.6f);
                p.cubicTo(13, 5, 14.6f, 4, 16.4f, 4);
                p.cubicTo(18.8f, 4, 21, 6, 21, 8.8f);
                p.cubicTo(21, 14.6f, 12, 21, 12, 21);
                p.close();
                c.drawPath(p, fp);
                break;
            }
            case LOCK: {
                Path p = tmpP; p.reset();
                p.moveTo(8, 11);
                p.lineTo(8, 8);
                p.arcTo(r(8, 3, 16, 13), 180, 180);
                p.lineTo(16, 11);
                c.drawPath(p, sp);
                c.drawRoundRect(r(5, 11, 19, 21), 2.5f, 2.5f, fp);
                if (cp != null) {
                    c.drawCircle(12, 15, 1.7f, cp);
                    c.drawRect(11.35f, 15, 12.65f, 18, cp);
                }
                break;
            }
            case POPUP:
                c.drawRoundRect(r(3, 5, 21, 19), 2.8f, 2.8f, sp);
                c.drawRoundRect(r(12, 11.5f, 19, 16.5f), 1.4f, 1.4f, fp);
                break;
            case KEY:
                c.drawCircle(8, 15.5f, 4.2f, sp);
                c.drawLine(11, 12.5f, 20, 3.5f, sp);
                c.drawLine(17, 6.5f, 19.5f, 9, sp);
                c.drawLine(14.5f, 9, 16.8f, 11.3f, sp);
                break;
            case UPDATE: {
                float cx = 12, cy = 12, rad = 7.6f, start = -55, sweep = 285;
                c.drawArc(r(cx - rad, cy - rad, cx + rad, cy + rad), start, sweep, false, sp);
                double th = Math.toRadians(start + sweep);
                float px = (float) (cx + rad * Math.cos(th)), py = (float) (cy + rad * Math.sin(th));
                float tx = (float) -Math.sin(th), ty = (float) Math.cos(th);
                float nx = (float) Math.cos(th), ny = (float) Math.sin(th);
                Path a = tmpP; a.reset();
                a.moveTo(px + tx * 5.6f, py + ty * 5.6f);
                a.lineTo(px + nx * 4.4f, py + ny * 4.4f);
                a.lineTo(px - nx * 4.4f, py - ny * 4.4f);
                a.close();
                c.drawPath(a, fp);
                break;
            }
            case RADIO:
                c.drawRoundRect(r(3, 8.5f, 21, 20.5f), 2.8f, 2.8f, sp);
                c.drawLine(7, 8.5f, 17, 3.5f, sp);
                c.drawCircle(15.5f, 14.5f, 3, sp);
                c.drawLine(6, 12.5f, 10, 12.5f, sp);
                c.drawLine(6, 16.5f, 10, 16.5f, sp);
                break;
            case MUSIC:
                c.drawCircle(7.5f, 18, 3, fp);
                c.drawCircle(16.5f, 16, 3, fp);
                c.drawLine(10.5f, 18, 10.5f, 6.2f, sp);
                c.drawLine(19.5f, 16, 19.5f, 4.2f, sp);
                sp.setStrokeWidth(3.2f);
                c.drawLine(10.5f, 6.2f, 19.5f, 4.2f, sp);
                break;
            case VIDEO: {
                c.drawRoundRect(r(3, 5, 21, 19), 3f, 3f, sp);
                Path p = tmpP; p.reset();
                p.moveTo(10, 8.8f);
                p.lineTo(10, 15.2f);
                p.lineTo(15.8f, 12);
                p.close();
                c.drawPath(p, fp);
                break;
            }
            case CHANNELS:
                c.drawRoundRect(r(3, 8.5f, 21, 20.5f), 2.8f, 2.8f, sp);
                c.drawLine(12, 8.5f, 8, 3.5f, sp);
                c.drawLine(12, 8.5f, 16, 3.5f, sp);
                c.drawCircle(12, 14.5f, 1.4f, fp);
                break;
            case AUDIO: {
                Path p = tmpP; p.reset();
                p.moveTo(4.2f, 15);
                p.lineTo(4.2f, 12);
                p.arcTo(r(4.2f, 3.5f, 19.8f, 20.5f), 180, 180);
                p.lineTo(19.8f, 15);
                c.drawPath(p, sp);
                c.drawRoundRect(r(2.8f, 13, 7.2f, 20.5f), 2f, 2f, fp);
                c.drawRoundRect(r(16.8f, 13, 21.2f, 20.5f), 2f, 2f, fp);
                break;
            }
            case DISH: {
                Path p = tmpP; p.reset();
                p.moveTo(4.5f, 6.5f);
                p.cubicTo(4.5f, 14f, 10f, 19f, 17.5f, 19f);
                p.cubicTo(17.5f, 11.5f, 12f, 6.5f, 4.5f, 6.5f);
                p.close();
                c.drawPath(p, sp);
                c.drawLine(11f, 12.5f, 18.5f, 5f, sp);
                c.drawCircle(18.8f, 4.7f, 1.4f, fp);
                c.drawLine(8f, 21f, 14f, 21f, sp);
                c.drawLine(11f, 19f, 11f, 21f, sp);
                break;
            }
            case SEARCH:
                sp.setStrokeWidth(2.5f);
                c.drawCircle(10.5f, 10.5f, 6.5f, sp);
                c.drawLine(15.4f, 15.4f, 20.5f, 20.5f, sp);
                break;
            case SERIES: {
                c.drawRoundRect(r(6.5f, 3.5f, 17.5f, 6.2f), 1.4f, 1.4f, sp);
                c.drawRoundRect(r(3.5f, 8.2f, 20.5f, 20.5f), 3f, 3f, sp);
                Path tri = tmpP; tri.reset();
                tri.moveTo(10.2f, 11.6f);
                tri.lineTo(10.2f, 17.2f);
                tri.lineTo(15f, 14.4f);
                tri.close();
                c.drawPath(tri, fp);
                break;
            }
            case GLOBE:
                c.drawCircle(12, 12, 9, sp);
                c.drawLine(3, 12, 21, 12, sp);
                c.drawOval(r(7.5f, 3, 16.5f, 21), sp);
                c.drawArc(r(4.2f, 6f, 19.8f, 18f), 0, 180, false, sp);
                break;
            case ABOUT:
                c.drawCircle(12, 12, 9, sp);
                c.drawCircle(12, 7.9f, 1.25f, fp);
                c.drawLine(12, 11, 12, 17, sp);
                break;
            case LOGOUT: {
                Path p = tmpP; p.reset();
                p.moveTo(10, 4);
                p.lineTo(5.5f, 4);
                p.lineTo(5.5f, 20);
                p.lineTo(10, 20);
                c.drawPath(p, sp);
                c.drawLine(9, 12, 20, 12, sp);
                Path q = tmpQ; q.reset();
                q.moveTo(16, 8);
                q.lineTo(20, 12);
                q.lineTo(16, 16);
                c.drawPath(q, sp);
                break;
            }
            case GEAR: {
                // the Android "Settings" cog (8 rounded teeth, round hole)
                if (gear == null) gear = svg(GEAR_D);
                gear.setFillType(Path.FillType.EVEN_ODD);
                c.save();
                c.translate(12, 12);
                c.scale(1.08f, 1.08f);
                c.translate(-12, -12);
                c.drawPath(gear, fp);
                c.restore();
                break;
            }
            case PLAY: {
                Path p = tmpP; p.reset();
                p.moveTo(8, 4.5f); p.lineTo(8, 19.5f); p.lineTo(20, 12); p.close();
                c.drawPath(p, fp);
                break;
            }
            case PAUSE:
                c.drawRoundRect(r(6, 4.5f, 10.5f, 19.5f), 1.6f, 1.6f, fp);
                c.drawRoundRect(r(13.5f, 4.5f, 18, 19.5f), 1.6f, 1.6f, fp);
                break;
            case STOP:
                c.drawRoundRect(r(6, 6, 18, 18), 2.2f, 2.2f, fp);
                break;
            case NEXT: {
                Path p = tmpP; p.reset();
                p.moveTo(5, 5.5f); p.lineTo(5, 18.5f); p.lineTo(15, 12); p.close();
                c.drawPath(p, fp);
                c.drawRoundRect(r(16.5f, 5, 19.5f, 19), 1.2f, 1.2f, fp);
                break;
            }
            case PREV: {
                Path p = tmpP; p.reset();
                p.moveTo(19, 5.5f); p.lineTo(19, 18.5f); p.lineTo(9, 12); p.close();
                c.drawPath(p, fp);
                c.drawRoundRect(r(4.5f, 5, 7.5f, 19), 1.2f, 1.2f, fp);
                break;
            }
            case HOME: {
                Path p = tmpP; p.reset();
                p.moveTo(12, 3.5f);
                p.lineTo(3, 11.5f);
                p.lineTo(5.5f, 11.5f);
                p.lineTo(5.5f, 20.5f);
                p.lineTo(18.5f, 20.5f);
                p.lineTo(18.5f, 11.5f);
                p.lineTo(21, 11.5f);
                p.close();
                c.drawPath(p, fp);
                if (cp != null) c.drawRoundRect(r(10, 14, 14, 20.5f), 1f, 1f, cp);
                break;
            }
            case CINEMA: {
                c.drawRoundRect(r(3, 6, 21, 19), 2f, 2f, sp);
                Path p = tmpP; p.reset();
                p.moveTo(10, 9.5f); p.lineTo(10, 15.5f); p.lineTo(16, 12.5f); p.close();
                c.drawPath(p, fp);
                break;
            }
            case ASPECT: {
                c.drawRoundRect(r(2.8f, 5f, 21.2f, 19f), 2.5f, 2.5f, sp);
                Path p = tmpP; p.reset();
                p.moveTo(5.6f, 11.2f); p.lineTo(5.6f, 7.8f); p.lineTo(9.2f, 7.8f);
                p.moveTo(18.4f, 12.8f); p.lineTo(18.4f, 16.2f); p.lineTo(14.8f, 16.2f);
                c.drawPath(p, sp);
                break;
            }
            case CAPTIONS: {
                c.drawRoundRect(r(2.8f, 5f, 21.2f, 19f), 2.6f, 2.6f, sp);
                c.drawLine(6.4f, 10.6f, 13.6f, 10.6f, sp);
                c.drawLine(15.4f, 10.6f, 17.6f, 10.6f, sp);
                c.drawLine(6.4f, 14.4f, 10.2f, 14.4f, sp);
                c.drawLine(12.2f, 14.4f, 17.6f, 14.4f, sp);
                break;
            }
            default:
                break;
        }
    }

    @Override public void setAlpha(int a) {
        st.setAlpha(a);
        fl.setAlpha(a);
        shSt.setAlpha((a * 0x88) / 255);
        shFl.setAlpha((a * 0x88) / 255);
        hiSt.setAlpha((a * 0x44) / 255);
        hiFl.setAlpha((a * 0x44) / 255);
    }
    @Override public void setColorFilter(ColorFilter f) {
        st.setColorFilter(f);
        fl.setColorFilter(f);
        hiSt.setColorFilter(f);
        hiFl.setColorFilter(f);
    }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
