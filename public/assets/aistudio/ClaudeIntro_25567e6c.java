package com.jio.jioplay.jiotvplustwo;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The moving wall behind Home, like Jio TV's own opening: big channel logos and the posters of what is popular right
 * now (shows airing today, top movies, top songs - fetched from the internet and refreshed every start) drifting past.
 * No labels or pills: the logo or the poster is the tile; a caption sits on a poster only.
 * Item = {title, subtitle, imageUrl, kind}  kind "c" = channel logo, "p" = poster.
 */
final class ClaudeIntro extends FrameLayout {
    private static final int[] PALW = {0xffe53935, 0xfff4511e, 0xffff9800, 0xffd81b60, 0xff8e24aa, 0xff00897b, 0xff43a047, 0xfffb8c00, 0xffc2185b, 0xff6a1b9a};
    private final Activity act;
    private final Handler H = new Handler(Looper.getMainLooper());
    private final List<ObjectAnimator> anims = new ArrayList<ObjectAnimator>();
    private List<String[]> channels = new ArrayList<String[]>();
    private List<String[]> feed = new ArrayList<String[]>();
    private boolean jio;
    private boolean dead;
    private int polls;

    ClaudeIntro(Activity a) {
        super(a);
        act = a;
        setClipChildren(true);
        setAlpha(0.97f);
        channels = fallback();
        feed = ClaudeFeed.cached(a.getApplicationContext());
        rebuild(false);
        if (ClaudeFeed.stale(a.getApplicationContext()) || feed.isEmpty()) {
            ClaudeFeed.refresh(a.getApplicationContext(), new ClaudeFeed.Done() {
                @Override public void got(List<String[]> items) {
                    if (dead) return;
                    feed = items;
                    rebuild(true);
                }
            });
        }
        poll();
    }

    void pause() {
        for (ObjectAnimator o : anims) o.pause();
    }

    void resume() {
        for (ObjectAnimator o : anims) o.resume();
    }

    void stop() {
        dead = true;
        for (ObjectAnimator o : anims) o.cancel();
        anims.clear();
        H.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------------ data
    private static List<String[]> fallback() {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : ClaudeVideoData.DDP) {
            String[] f = line.split("[|]", 7);
            if (f.length > 3 && f[3].startsWith("http") && (f[0].equals("Hindi") || f[0].equals("English"))) out.add(new String[] {f[1], "", f[3], "c"});
        }
        for (String line : ClaudeVideoData.GIT) {
            String[] f = line.split("[|]", 7);
            if (f.length > 3 && f[3].startsWith("http") && f[0].equals("Hindi")) out.add(new String[] {f[1], "", f[3], "c"});
            if (out.size() > 90) break;
        }
        Collections.shuffle(out, new java.util.Random(System.currentTimeMillis() / 60000));
        return out.size() > 40 ? new ArrayList<String[]>(out.subList(0, 40)) : out;
    }

    /** Jio's own channels with the programme running now; empty until the app has loaded them. */
    private static List<String[]> fromJio() {
        List<String[]> out = new ArrayList<String[]>();
        try {
            Class<?> r9 = Class.forName("J1.R9");
            Object u5 = null;
            try { u5 = r9.getField("a").get(null); } catch (Throwable t) { u5 = r9.getField("f2680a").get(null); }
            if (u5 == null) return out;
            Object map = u5.getClass().getMethod("i1").invoke(u5);
            if (!(map instanceof Map)) return out;
            for (Object ch : ((Map<?, ?>) map).values()) {
                try {
                    Class<?> k = ch.getClass();
                    String name = (String) k.getMethod("getName").invoke(ch);
                    String logo = (String) k.getMethod("getThumbnail").invoke(ch);
                    if (logo == null || logo.length() == 0) logo = (String) k.getMethod("getStill").invoke(ch);
                    Object cp = k.getMethod("getCurrentProgram").invoke(ch);
                    String prog = "";
                    if (cp != null) {
                        Method gt = cp.getClass().getMethod("getTitle");
                        Object t = gt.invoke(cp);
                        if (t != null) prog = t.toString();
                    }
                    if (name == null || logo == null || !logo.startsWith("http")) continue;
                    out.add(new String[] {name, prog, logo, "c"});
                } catch (Throwable ignore) {
                }
            }
        } catch (Throwable ignore) {
        }
        Collections.shuffle(out, new java.util.Random(System.currentTimeMillis() / 30000));
        return out.size() > 48 ? new ArrayList<String[]>(out.subList(0, 48)) : out;
    }

    private void poll() {
        if (dead || jio || polls++ > 40) return;
        H.postDelayed(new Runnable() {
            @Override public void run() {
                if (dead) return;
                List<String[]> j = fromJio();
                if (j.size() >= 8) {
                    jio = true;
                    channels = j;
                    rebuild(true);
                } else {
                    poll();
                }
            }
        }, 1500);
    }

    // ------------------------------------------------------------------ layout
    private static List<String[]> kind(List<String[]> src, String k, int max) {
        List<String[]> out = new ArrayList<String[]>();
        for (String[] f : src) if (f.length > 3 && f[3].equals(k)) out.add(new String[] {f[0], f[1], f[2], k});
        return out.size() > max ? new ArrayList<String[]>(out.subList(0, max)) : out;
    }

    /** Radio stations and their logos, for the music row. */
    private static List<String[]> radios() {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : ClaudeData.RADIO) {
            String[] f = line.split("[|]", 7);
            if (f.length > 3 && f[3].startsWith("http")) out.add(new String[] {f[1], "Live radio", f[3], "r"});
        }
        Collections.shuffle(out, new java.util.Random(System.currentTimeMillis() / 60000));
        return out.size() > 30 ? new ArrayList<String[]>(out.subList(0, 30)) : out;
    }

    /** Rows: channels, movies, series, radio + songs; repeated to fill the screen; every other row runs the other way. */
    private void rebuild(boolean fade) {
        for (ObjectAnimator o : anims) o.cancel();
        anims.clear();
        removeAllViews();
        List<List<String[]>> kinds = new ArrayList<List<String[]>>();
        kinds.add(channels);
        List<String[]> mv = kind(feed, "m", 40), se = kind(feed, "s", 40), so = kind(feed, "t", 30);
        if (mv.isEmpty()) mv = channels;
        if (se.isEmpty()) se = channels;
        List<String[]> mu = radios();
        mu.addAll(so);
        Collections.shuffle(mu, new java.util.Random(System.currentTimeMillis() / 90000));
        kinds.add(mv);
        kinds.add(se);
        kinds.add(mu.isEmpty() ? channels : mu);
        if (channels.isEmpty()) return;
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        int W = dm.widthPixels, H2 = dm.heightPixels, sp = Math.min(W, H2);
        int tw = Math.round(sp * 0.21f), th = Math.round(sp * 0.29f), gap = Math.round(sp * 0.03f);
        int rows = (int) Math.ceil(H2 / (float) (th + gap)) + 2;
        float topPad = -(th + gap) / 2f;
        int count = 16;
        int seq = count * (tw + gap);
        for (int r = 0; r < rows; r++) {
            List<String[]> src = kinds.get(r % kinds.size());
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int rep = 0; rep < 2; rep++) {
                for (int i = 0; i < count; i++) {
                    String[] it = src.get((i + (r / kinds.size()) * 5 + r * 3) % src.size());
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tw, th);
                    lp.rightMargin = gap;
                    row.addView(tile(it, tw, th), lp);
                }
            }
            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(2 * seq, th);
            fp.topMargin = Math.round(topPad + r * (th + gap));
            addView(row, fp);
            float off = -((r * 263) % Math.max(1, seq / 3));
            ObjectAnimator an;
            if (r % 2 == 0) {                      // left to right is shown as the row sliding left; odd rows slide right
                row.setTranslationX(off);
                an = ObjectAnimator.ofFloat(row, View.TRANSLATION_X, off, off - seq);
            } else {
                row.setTranslationX(off - seq);
                an = ObjectAnimator.ofFloat(row, View.TRANSLATION_X, off - seq, off);
            }
            an.setDuration(Math.round(seq / (sp * 0.00005f)));
            an.setInterpolator(new LinearInterpolator());
            an.setRepeatCount(ObjectAnimator.INFINITE);
            an.start();
            anims.add(an);
        }
        if (fade) {
            setAlpha(0f);
            animate().alpha(0.97f).setDuration(700).start();
        }
    }

    /** Every tile is the same size with the same rounded corners: a poster fills it, a channel logo sits on a light card. */
    private View tile(final String[] it, int w, int h) {
        boolean poster = it[3].equals("m") || it[3].equals("s") || it[3].equals("t");
        FrameLayout box = new FrameLayout(act);
        final float rad = Math.min(w, h) * 0.16f;
        GradientDrawable bg = new GradientDrawable();
        final int pal = PALW[(it[0].hashCode() & 0x7fffffff) % PALW.length];
        if (poster) bg.setColor(0xff2a2438);
        else bg.setColors(new int[] {ClaudeGloss.mix(pal, 0xffffffff, 0.18f), ClaudeGloss.mix(pal, 0xff000000, 0.35f)});
        bg.setCornerRadius(rad);
        box.setBackground(bg);
        box.setClipToOutline(true);
        box.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); }
        });
        final ImageView iv = new ImageView(act);
        iv.setScaleType(poster ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
        if (!poster) {
            int pd = Math.round(w * 0.1f);
            iv.setPadding(pd, pd, pd, pd);
        }
        box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        final String url = it[2];
        iv.setTag(url);
        ClaudeImg.load(url, Math.round(Math.max(w, h) * 0.7f), new ClaudeImg.Got() {
            @Override public void got(Bitmap b) {
                if (b == null || !url.equals(iv.getTag())) return;
                iv.setImageBitmap(poster ? b : ClaudeImg.dropWhite(b));      // channel logos sit straight on a colour, never on white
            }
        });
        return box;
    }
}
