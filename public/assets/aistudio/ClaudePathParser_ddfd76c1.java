package com.jio.jioplay.jiotvplustwo;

import android.graphics.Path;

/** Minimal SVG path-data parser for the Material icons used by the pills (M L H V C S Z, absolute and relative). */
final class ClaudePathParser {
    private ClaudePathParser() {}

    static Path parse(String d) {
        Path p = new Path();
        int i = 0, n = d.length();
        float cx = 0, cy = 0, sx = 0, sy = 0, lx = 0, ly = 0;
        char cmd = 'M';
        float[] a = new float[8];
        while (i < n) {
            char ch = d.charAt(i);
            if (Character.isLetter(ch)) { cmd = ch; i++; if (cmd == 'z' || cmd == 'Z') { p.close(); cx = sx; cy = sy; } continue; }
            if (ch == ' ' || ch == ',' || Character.isWhitespace(ch)) { i++; continue; }
            int need;
            switch (Character.toUpperCase(cmd)) {
                case 'M': case 'L': need = 2; break;
                case 'H': case 'V': need = 1; break;
                case 'S': need = 4; break;
                case 'C': need = 6; break;
                default: need = 0;
            }
            if (need == 0) { i++; continue; }
            for (int k = 0; k < need; k++) {
                while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',' || Character.isWhitespace(d.charAt(i)))) i++;
                int st = i;
                if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
                boolean dot = false;
                while (i < n) {
                    char c = d.charAt(i);
                    if (c >= '0' && c <= '9') i++;
                    else if (c == '.' && !dot) { dot = true; i++; }
                    else break;
                }
                String num = d.substring(st, i);
                if (num.length() == 0 || "-".equals(num) || "+".equals(num) || ".".equals(num)) return p;   // malformed / truncated data: keep what was parsed
                a[k] = Float.parseFloat(num);
            }
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M': { float x = rel ? cx + a[0] : a[0], y = rel ? cy + a[1] : a[1]; p.moveTo(x, y); cx = sx = x; cy = sy = y; cmd = rel ? 'l' : 'L'; break; }
                case 'L': { float x = rel ? cx + a[0] : a[0], y = rel ? cy + a[1] : a[1]; p.lineTo(x, y); cx = x; cy = y; break; }
                case 'H': { float x = rel ? cx + a[0] : a[0]; p.lineTo(x, cy); cx = x; break; }
                case 'V': { float y = rel ? cy + a[0] : a[0]; p.lineTo(cx, y); cy = y; break; }
                case 'C': {
                    float x1 = rel ? cx + a[0] : a[0], y1 = rel ? cy + a[1] : a[1], x2 = rel ? cx + a[2] : a[2], y2 = rel ? cy + a[3] : a[3];
                    float x = rel ? cx + a[4] : a[4], y = rel ? cy + a[5] : a[5];
                    p.cubicTo(x1, y1, x2, y2, x, y); lx = x2; ly = y2; cx = x; cy = y; break;
                }
                case 'S': {
                    boolean prevC = true;
                    float x1 = 2 * cx - lx, y1 = 2 * cy - ly;
                    float x2 = rel ? cx + a[0] : a[0], y2 = rel ? cy + a[1] : a[1], x = rel ? cx + a[2] : a[2], y = rel ? cy + a[3] : a[3];
                    p.cubicTo(x1, y1, x2, y2, x, y); lx = x2; ly = y2; cx = x; cy = y; break;
                }
                default: break;
            }
        }
        return p;
    }
}
