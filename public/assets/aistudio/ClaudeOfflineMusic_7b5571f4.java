package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Universal High-Performance Offline Music Player.
 * Features:
 *  1. Auto-detects all device audio (MediaStore + direct /sdcard scan).
 *  2. 4 Tabs: [ All Tracks ], [ Artists ], [ Albums ], [ Folders ].
 *  3. Fallback Indian Classical & Devotional audio library (never empty void).
 *  4. Floating Glassmorphism Now Playing Dock with seekbar, shuffle, repeat.
 */
public final class ClaudeOfflineMusic {
    private ClaudeOfflineMusic() {}

    public static final class Track {
        public final long id;
        public final String title;
        public final String artist;
        public final String album;
        public final long durationMs;
        public final long sizeBytes;
        public final String path;
        public final Uri uri;
        public final String ext;
        public final boolean isLocal;

        public Track(long id, String title, String artist, String album, long durationMs, long sizeBytes, String path, Uri uri, String ext, boolean isLocal) {
            this.id = id;
            this.title = title;
            this.artist = artist != null && !artist.trim().isEmpty() ? artist : "Indian Melodies";
            this.album = album != null && !album.trim().isEmpty() ? album : "Local Music";
            this.durationMs = durationMs;
            this.sizeBytes = sizeBytes;
            this.path = path != null ? path : "";
            this.uri = uri;
            this.ext = ext != null ? ext.toUpperCase(Locale.US) : "AUDIO";
            this.isLocal = isLocal;
        }
    }

    // Tabs - MX Player Style: Folders First!
    public static final int TAB_FOLDERS = 0;
    public static final int TAB_ALL_TRACKS = 1;
    public static final int TAB_ARTISTS = 2;
    public static final int TAB_ALBUMS = 3;

    private static int curTab = TAB_FOLDERS;
    private static String subFilter = ""; // For drilled-down artist, album, or folder

    private static final List<Track> ALL_TRACKS = new ArrayList<Track>();
    private static final List<Track> FILTERED = new ArrayList<Track>();
    private static int curIndex = -1;
    private static MediaPlayer player;
    private static boolean isPlaying;
    private static volatile int trackGen = 0;
    static boolean playingNow() { return isPlaying; }
    static boolean hasSession() { return player != null && curIndex >= 0 && curIndex < FILTERED.size(); }
    static String currentTitle() { return (curIndex >= 0 && curIndex < FILTERED.size()) ? FILTERED.get(curIndex).title : "Music Player+"; }
    private static volatile boolean pausedByFocus;
    private static Context focusCtx;
    private static java.lang.ref.WeakReference<Activity> lastActivity;
    private static boolean isShuffle;
    private static boolean isRepeat;
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static Runnable progressTicker;

    // Active UI References
    private static TextView nowTitleV;
    private static TextView nowArtistV;
    private static TextView nowTimeV;
    private static SeekBar nowSeekV;
    private static TextView playPauseBtn;
    private static LinearLayout listContainer;
    private static TextView countHeaderV;
    private static View miniBar;
    private static List<TextView> tabViews = new ArrayList<TextView>();

    // ---------------------------------------------------------------- full-screen music player
    private static DiscView disc;
    private static Track activeTrack;
    private static GlassBtn shuffleBtn, repeatBtn, speedBtn, playBtn;
    private static EqView eq;
    private static TextView emptyV;
    private static String folderSel = "";          // folder picked in Settings ("" = all songs)
    private static float speed = 1f;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    private static final android.util.LruCache<String, android.graphics.Bitmap> ART = new android.util.LruCache<String, android.graphics.Bitmap>(24);
    private static final java.util.concurrent.ExecutorService ART_POOL = java.util.concurrent.Executors.newSingleThreadExecutor();

    static String folderOf(Track t) {
        File pf = (t.path != null && !t.path.isEmpty()) ? new File(t.path).getParentFile() : null;
        return (pf != null && pf.getName() != null) ? pf.getName() : "Music";
    }

    /** Songs of the chosen folder (or every song) become the play queue. */
    static void useFolder(String folder) {
        folderSel = folder == null ? "" : folder;
        FILTERED.clear();
        for (Track t : ALL_TRACKS) if (folderSel.isEmpty() || folderOf(t).equalsIgnoreCase(folderSel)) FILTERED.add(t);
        curIndex = -1;
    }

    private static void libraryReady(Activity a) {
        if (FILTERED.isEmpty()) useFolder(folderSel);
        if (emptyV != null) {
            emptyV.setText(ALL_TRACKS.isEmpty() ? "No songs found on this device" : "");
            emptyV.setVisibility(ALL_TRACKS.isEmpty() ? View.VISIBLE : View.GONE);
        }
        updateNowPlayingBar();
    }

    private static void applySpeed() {
        try {
            if (player != null && android.os.Build.VERSION.SDK_INT >= 23) {
                boolean was = player.isPlaying();
                player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
                if (!was) player.pause();
            }
        } catch (Throwable ignore) {
        }
        if (speedBtn != null) speedBtn.setLabel((speed == (int) speed ? String.valueOf((int) speed) : String.valueOf(speed)) + "x");
    }

    static void seekBy(int ms) {
        try {
            if (player != null) player.seekTo(Math.max(0, Math.min(player.getDuration() - 500, player.getCurrentPosition() + ms)));
        } catch (Throwable ignore) {
        }
    }

    /** Vinyl record with a gold rim; the song's own artwork sits in the middle and the whole disc turns while it plays (cached shaders). */
    static final class DiscView extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Path clipP = new android.graphics.Path();
        private final android.graphics.RectF artR = new android.graphics.RectF();
        private android.graphics.Shader shShadow, shGold, shSheen, shVinyl, shInnerRim, shSpindle, shGlass;
        private int cw = -1, ch = -1;
        private android.graphics.Bitmap art;
        private float angle;
        private long last;

        DiscView(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        void setArt(android.graphics.Bitmap b) {
            art = b;
            invalidate();
        }

        @Override protected void onSizeChanged(int wi, int hi, int ow, int oh) {
            super.onSizeChanged(wi, hi, ow, oh);
            if (wi <= 0 || hi <= 0) return;
            cw = wi; ch = hi;
            float cx = wi / 2f, cy = hi / 2f, R = Math.min(wi, hi) / 2f * 0.96f;
            float rv = R * 0.90f, ra = rv * 0.52f;
            clipP.reset();
            clipP.addCircle(cx, cy, ra, android.graphics.Path.Direction.CW);
            artR.set(cx - ra, cy - ra, cx + ra, cy + ra);
            shShadow = new android.graphics.RadialGradient(cx, cy + R * 0.06f, R * 1.08f, new int[] {0x99000000, 0x00000000}, new float[] {0.82f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            shGold = new android.graphics.SweepGradient(cx, cy, new int[] {0xfffff3b0, 0xffd4a017, 0xff7a5200, 0xffffd75e, 0xffb8860b, 0xfffff3b0}, null);
            shSheen = new android.graphics.RadialGradient(cx - R * 0.3f, cy - R * 0.35f, R, 0x66ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP);
            shVinyl = new android.graphics.RadialGradient(cx, cy, rv, new int[] {0xff2a2a30, 0xff0b0b0e, 0xff1c1c22}, null, android.graphics.Shader.TileMode.CLAMP);
            shInnerRim = new android.graphics.SweepGradient(cx, cy, new int[] {0xfffff3b0, 0xffb8860b, 0xffffd75e, 0xfffff3b0}, null);
            shSpindle = new android.graphics.RadialGradient(cx - R * 0.01f, cy - R * 0.01f, R * 0.05f, new int[] {0xffffffff, 0xffd4a017, 0xff6b4a00}, null, android.graphics.Shader.TileMode.CLAMP);
            shGlass = new android.graphics.LinearGradient(cx - R, cy - R, cx + R * 0.2f, cy + R * 0.2f, 0x40ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, R = Math.min(w, h) / 2f * 0.96f;
            if (w <= 0 || h <= 0) return;
            if (cw != getWidth() || ch != getHeight() || shGold == null) onSizeChanged(getWidth(), getHeight(), cw, ch);
            long now = android.os.SystemClock.uptimeMillis();
            if (isPlaying && last > 0) angle = (angle + (now - last) * 0.045f * speed) % 360f;
            last = now;
            p.setColor(0xff000000);
            p.setShader(shShadow);
            c.drawCircle(cx, cy + R * 0.06f, R * 1.08f, p);
            p.setShader(shGold);
            c.drawCircle(cx, cy, R, p);
            p.setShader(shSheen);
            c.drawCircle(cx, cy, R, p);
            float rv = R * 0.90f;
            c.save();
            c.rotate(angle, cx, cy);
            p.setShader(shVinyl);
            c.drawCircle(cx, cy, rv, p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, R * 0.004f));
            for (float k = 0.56f; k < 0.98f; k += 0.035f) {
                p.setColor(k % 0.07f < 0.035f ? 0x22ffffff : 0x14ffffff);
                c.drawCircle(cx, cy, rv * k, p);
            }
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xff000000);
            float ra = rv * 0.52f;
            c.save();
            c.clipPath(clipP);
            if (art != null) c.drawBitmap(art, null, artR, p);
            c.restore();
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, R * 0.018f));
            p.setShader(shInnerRim);
            c.drawCircle(cx, cy, ra, p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.FILL);
            c.restore();
            p.setShader(shSpindle);
            c.drawCircle(cx, cy, R * 0.045f, p);
            p.setShader(shGlass);
            c.drawCircle(cx, cy, R * 0.97f, p);
            p.setShader(null);
            if (isPlaying) postInvalidateOnAnimation();
        }
    }

    /** Round 8D crystal glass button: glossy dome meniscus, bottom caustic bounce, lit prism rim (hardware accelerated, cached shaders). */
    static final class GlassBtn extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path clip = new android.graphics.Path();
        private final android.graphics.RectF bodyR = new android.graphics.RectF(), menR = new android.graphics.RectF(), causR = new android.graphics.RectF();
        private final int color;
        private int icon;
        private String label;
        private boolean on = true;
        private android.graphics.drawable.Drawable glyph;
        private android.graphics.LinearGradient bodyOnG, bodyOffG, rimG, menG, causG;
        private int cw = -1, ch = -1;

        GlassBtn(Context c, int icon, String label, int color) {
            super(c);
            this.color = color;
            this.label = label;
            setIcon(icon);
            setFocusable(true);
            setClickable(true);
        }

        @Override protected void onSizeChanged(int wi, int hi, int ow, int oh) {
            super.onSizeChanged(wi, hi, ow, oh);
            if (wi <= 0 || hi <= 0) return;
            cw = wi; ch = hi;
            float cx = wi / 2f, cy = hi / 2f, R = Math.min(wi, hi) / 2f * 0.86f;
            bodyOnG = new android.graphics.LinearGradient(0f, cy - R, 0f, cy + R,
                    new int[] {0x38ffffff, 0x18ffffff, 0x0affffff}, null, android.graphics.Shader.TileMode.CLAMP);
            bodyOffG = new android.graphics.LinearGradient(0f, cy - R, 0f, cy + R,
                    new int[] {0x1effffff, 0x0affffff, 0x04ffffff}, null, android.graphics.Shader.TileMode.CLAMP);
            rimG = new android.graphics.LinearGradient(0f, cy - R, 0f, cy + R, 0xd8ffffff, 0x70ffffff, android.graphics.Shader.TileMode.CLAMP);
            bodyR.set(cx - R, cy - R, cx + R, cy + R);
            clip.reset();
            clip.addCircle(cx, cy, R, android.graphics.Path.Direction.CW);
            float menH = R * 0.34f;
            menR.set(cx - R * 0.78f, cy - R + 1f, cx + R * 0.78f, cy - R + menH);
            menG = new android.graphics.LinearGradient(0f, menR.top, 0f, menR.bottom,
                    new int[] {0xd8ffffff, 0x42ffffff, 0x00ffffff}, new float[] {0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            float causH = R * 0.24f;
            causR.set(cx - R * 0.68f, cy + R - causH, cx + R * 0.68f, cy + R - 1f);
            causG = new android.graphics.LinearGradient(0f, causR.top, 0f, causR.bottom,
                    new int[] {0x00ffffff, 0x70bae6fd}, new float[] {0f, 1f}, android.graphics.Shader.TileMode.CLAMP);
        }

        @Override protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
            animate().scaleX(gainFocus ? 1.10f : 1f).scaleY(gainFocus ? 1.10f : 1f).setDuration(120).start();
            invalidate();
        }

        void setIcon(int ic) {
            icon = ic;
            glyph = ic < 0 ? null : new ClaudeIcon(ic, 0x00000000, 0xffffffff);
            invalidate();
        }

        void setLabel(String s) {
            label = s;
            invalidate();
        }

        void setOn(boolean b) {
            on = b;
            invalidate();
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) animate().scaleX(0.9f).scaleY(0.9f).setDuration(70).start();
            else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP || e.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            return super.onTouchEvent(e);
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, R = Math.min(w, h) / 2f * 0.86f;
            if (w <= 0 || h <= 0) return;
            if (cw != getWidth() || ch != getHeight() || bodyOnG == null) onSizeChanged(getWidth(), getHeight(), cw, ch);
            int col = on ? color : 0xff475569;
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor((on ? 0x44 : 0x1c) << 24 | (col & 0xffffff));
            c.drawCircle(cx, cy + R * 0.08f, R * 1.08f, p);
            p.setColor(0xffffffff);
            p.setShader(on ? bodyOnG : bodyOffG);
            c.drawCircle(cx, cy, R, p);
            c.save();
            c.clipPath(clip);
            p.setShader(menG);
            c.drawOval(menR, p);
            p.setShader(causG);
            c.drawOval(causR, p);
            c.restore();
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(isFocused() ? Math.max(3f, R * 0.11f) : Math.max(2f, R * 0.06f));
            if (isFocused()) {
                p.setColor(0xff22d3ee);
            } else {
                p.setShader(rimG);
            }
            c.drawCircle(cx, cy, R * 0.97f, p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.FILL);
            if (glyph != null) {
                int gs = Math.round(R * 1.18f);
                glyph.setBounds(Math.round(cx - gs / 2f), Math.round(cy - gs / 2f), Math.round(cx + gs / 2f), Math.round(cy + gs / 2f));
                glyph.draw(c);
            } else if (label != null) {
                p.setColor(0xffffffff);
                p.setTextAlign(android.graphics.Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(R * (label.length() > 3 ? 0.62f : 0.82f));
                p.setShadowLayer(R * 0.08f, 0, R * 0.04f, 0xaa000000);
                android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, p);
                p.clearShadowLayer();
            }
        }
    }

    /** Live equaliser bars that dance while a song plays. */
    static final class EqView extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final long t0 = android.os.SystemClock.uptimeMillis();

        EqView(Context c) {
            super(c);
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight();
            int n = 36;
            float bw = w / n;
            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;
            p.setShader(new android.graphics.LinearGradient(0, 0, w, 0, new int[] {0xff22d3ee, 0xffa855f7, 0xffec4899, 0xfffbbf24}, null, android.graphics.Shader.TileMode.CLAMP));
            for (int i = 0; i < n; i++) {
                float v = isPlaying ? (float) (0.25 + 0.75 * Math.abs(Math.sin(t * (2.1 + (i % 5) * 0.37) + i * 0.6) * Math.cos(t * 1.3 + i * 0.21))) : 0.12f;
                float bh = h * v;
                c.drawRoundRect(new android.graphics.RectF(i * bw + bw * 0.18f, h - bh, (i + 1) * bw - bw * 0.18f, h), bw * 0.3f, bw * 0.3f, p);
            }
            if (isPlaying) postInvalidateDelayed(40);
        }
    }

    public static View createMusicView(final Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final int sh = Math.min(dm.widthPixels, dm.heightPixels);
        final boolean land = dm.widthPixels > dm.heightPixels;
        final FrameLayout root = new FrameLayout(a);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF141840, 0xFF22124C, 0xFF0D1838}));
        root.addView(new ClaudeCosmos(a, new ClaudeCosmos.Source() {      // same living space theme as Radio
            @Override public boolean live() {
                return isPlaying;
            }

            @Override public View logo() {
                return disc;
            }
        }), new FrameLayout.LayoutParams(-1, -1));
        listContainer = null;
        countHeaderV = null;

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(sh / 16, Math.max(sh / 9, Math.round(52 * dm.density)), sh / 16, Math.max(sh / 14, Math.round(28 * dm.density)));

        disc = new DiscView(a);
        int dsz = Math.round(sh * (land ? 0.31f : 0.44f));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(dsz, dsz);
        if (land) {
            dp.leftMargin = sh / 10;                // the equaliser ring round the disc stays on screen
            dp.rightMargin = sh / 8;
        }
        else dp.bottomMargin = sh / 24;
        body.addView(disc, dp);

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setClipChildren(false);
        info.setClipToPadding(false);
        int infoW = land ? Math.round(dm.widthPixels - dsz - sh / 8f - sh / 10f - sh * 2 / 16f) : -1;
        nowTitleV = new TextView(a);
        nowTitleV.setText("Pick a song");
        nowTitleV.setTextColor(0xffffffff);
        nowTitleV.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        nowTitleV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sh * 0.058f);
        nowTitleV.setGravity(Gravity.CENTER);
        nowTitleV.setSingleLine(true);
        nowTitleV.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        nowTitleV.setMarqueeRepeatLimit(-1);
        nowTitleV.setSelected(true);
        nowTitleV.setShadowLayer(14f, 0, 3f, 0xffa855f7);
        info.addView(nowTitleV, new LinearLayout.LayoutParams(infoW, -2));
        nowArtistV = new TextView(a);
        nowArtistV.setText("");
        nowArtistV.setTextColor(0xddffd75e);
        nowArtistV.setGravity(Gravity.CENTER);
        nowArtistV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sh * 0.028f);
        nowArtistV.setSingleLine(true);
        nowArtistV.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(infoW, -2);
        arp.topMargin = sh / 90;
        info.addView(nowArtistV, arp);

        emptyV = new TextView(a);
        emptyV.setText("");
        emptyV.setTextColor(0xccffffff);
        emptyV.setGravity(Gravity.CENTER);
        emptyV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sh * 0.026f);
        emptyV.setVisibility(View.GONE);
        LinearLayout.LayoutParams evp = new LinearLayout.LayoutParams(infoW, -2);
        evp.topMargin = sh / 70;
        info.addView(emptyV, evp);

        eq = new EqView(a);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(infoW, sh / 12);
        ep.topMargin = sh / 40;
        info.addView(eq, ep);

        nowSeekV = new SeekBar(a);
        nowSeekV.setMax(1000);
        try {
            nowSeekV.getProgressDrawable().setColorFilter(0xffffc83d, android.graphics.PorterDuff.Mode.SRC_IN);
            nowSeekV.getThumb().setColorFilter(0xffffffff, android.graphics.PorterDuff.Mode.SRC_IN);
        } catch (Throwable ignore) {
        }
        nowSeekV.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int pr, boolean user) {
                if (user && player != null) {
                    try {
                        player.seekTo((int) (player.getDuration() * (pr / 1000f)));
                    } catch (Throwable ignore) {
                    }
                }
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}

            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(infoW, -2);
        sp.topMargin = sh / 50;
        info.addView(nowSeekV, sp);
        nowTimeV = new TextView(a);
        nowTimeV.setText("00:00 / 00:00");
        nowTimeV.setTextColor(0xccffffff);
        nowTimeV.setGravity(Gravity.CENTER);
        nowTimeV.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sh * 0.024f);
        info.addView(nowTimeV);

        // main transport: responsive 1 row on tablets/landscape, 2 touch-friendly rows on portrait phones
        float dens = dm.density;
        int rowW = land ? infoW : dm.widthPixels - sh / 8;
        boolean compactPhone = !land && (rowW / dens) < 480f;
        LinearLayout ctl = new LinearLayout(a);
        ctl.setOrientation(compactPhone ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER);
        ctl.setClipChildren(false);
        ctl.setClipToPadding(false);
        int unit = compactPhone
                ? Math.max(Math.round(44 * dens), Math.min(Math.round(52 * dens), Math.round(rowW / 6.2f)))
                : Math.max(Math.round(52 * dens), Math.min(Math.round(rowW / 10.7f), Math.round(sh * 0.115f)));
        int small = unit, mid = Math.round(unit * 1.32f), big = Math.round(unit * 1.50f);
        shuffleBtn = new GlassBtn(a, -1, "⇄", 0xff0ea5e9);
        GlassBtn back10 = new GlassBtn(a, -1, "-10", 0xff6366f1);
        GlassBtn prev = new GlassBtn(a, ClaudeIcon.PREV, null, 0xff8b5cf6);
        playBtn = new GlassBtn(a, ClaudeIcon.PLAY, null, 0xffec4899);
        GlassBtn next = new GlassBtn(a, ClaudeIcon.NEXT, null, 0xff8b5cf6);
        GlassBtn fwd10 = new GlassBtn(a, -1, "+10", 0xff6366f1);
        repeatBtn = new GlassBtn(a, -1, "↻", 0xff10b981);
        speedBtn = new GlassBtn(a, -1, "1x", 0xfff59e0b);
        if (compactPhone) {
            LinearLayout mainRow = new LinearLayout(a);
            mainRow.setGravity(Gravity.CENTER);
            View[] primary = {prev, playBtn, next};
            int[] pSizes = {mid, big, mid};
            for (int i = 0; i < primary.length; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(pSizes[i], pSizes[i]);
                lp.leftMargin = unit / 6;
                lp.rightMargin = unit / 6;
                mainRow.addView(primary[i], lp);
            }
            LinearLayout utilRow = new LinearLayout(a);
            utilRow.setGravity(Gravity.CENTER);
            View[] secondary = {shuffleBtn, back10, fwd10, repeatBtn, speedBtn};
            for (int i = 0; i < secondary.length; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(small, small);
                lp.leftMargin = unit / 9;
                lp.rightMargin = unit / 9;
                utilRow.addView(secondary[i], lp);
            }
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-2, -2);
            ulp.topMargin = Math.round(12 * dens);
            ctl.addView(mainRow);
            ctl.addView(utilRow, ulp);
        } else {
            View[] row = {shuffleBtn, back10, prev, playBtn, next, fwd10, repeatBtn, speedBtn};
            int[] sizes = {small, small, mid, big, mid, small, small, small};
            for (int i = 0; i < row.length; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizes[i], sizes[i]);
                lp.leftMargin = unit / 9;
                lp.rightMargin = unit / 9;
                ctl.addView(row[i], lp);
            }
        }
        shuffleBtn.setOn(isShuffle);
        repeatBtn.setOn(isRepeat);
        shuffleBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isShuffle = !isShuffle;
                shuffleBtn.setOn(isShuffle);
                Toast.makeText(a, isShuffle ? "Shuffle on" : "Shuffle off", Toast.LENGTH_SHORT).show();
            }
        });
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isRepeat = !isRepeat;
                repeatBtn.setOn(isRepeat);
                Toast.makeText(a, isRepeat ? "Repeat this song: on" : "Repeat: off", Toast.LENGTH_SHORT).show();
            }
        });
        back10.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                seekBy(-10000);
            }
        });
        fwd10.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                seekBy(10000);
            }
        });
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playPrev(a);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playNext(a);
            }
        });
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                togglePlayPause(a);
            }
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.topMargin = sh / 34;
        info.addView(ctl, cp);

        // speed (slow / fast listening) sits at the end of the same row
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int k = 2;
                for (int i = 0; i < SPEEDS.length; i++) if (SPEEDS[i] == speed) k = i;
                speed = SPEEDS[(k + 1) % SPEEDS.length];
                applySpeed();
                Toast.makeText(a, "Speed " + speed + "x", Toast.LENGTH_SHORT).show();
            }
        });
        applySpeed();

        TextView songs = new TextView(a);
        songs.setText("♫  Songs");
        songs.setTextColor(0xffffffff);
        songs.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        songs.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sh * 0.026f);
        songs.setGravity(Gravity.CENTER);
        songs.setPadding(sh / 26, sh / 70, sh / 26, sh / 70);
        GradientDrawable sgb = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x22ffffff, 0x08ffffff});
        sgb.setCornerRadius(sh);
        sgb.setStroke(Math.max(1, Math.round(dm.density)), 0x70FFFFFF);
        songs.setBackground(sgb);
        songs.setClickable(true);
        ClaudeFileOps.focusRing(songs, sh * 0.04f);
        songs.setOnClickListener(ClaudeCornerGear.opens(a, "OFFMUSIC"));      // opens Music Player+ song list / drawer

        body.addView(info, new LinearLayout.LayoutParams(-2, -2));
        root.addView(body, new FrameLayout.LayoutParams(-1, -1));

        // brand chip, top-left: title crystal pill and Songs button
        LinearLayout brand = new LinearLayout(a);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setClipChildren(false);
        brand.setClipToPadding(false);
        TextView bn = new TextView(a);
        bn.setText("Music Player+");
        bn.setTextColor(0xffffffff);
        bn.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        bn.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sh * 0.028f);
        bn.setShadowLayer(8f, 0, 2f, 0x99000000);
        bn.setPadding(sh / 28, sh / 80, sh / 28, sh / 80);
        GradientDrawable bng = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x22ffffff, 0x08ffffff});
        bng.setCornerRadius(sh);
        bng.setStroke(Math.max(1, Math.round(dm.density)), 0x70FFFFFF);
        bn.setBackground(bng);
        brand.addView(bn, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams sgp = new LinearLayout.LayoutParams(-2, -2);
        sgp.leftMargin = sh / 30;
        brand.addView(songs, sgp);
        FrameLayout.LayoutParams brp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        brp.leftMargin = sh / 36;
        brp.topMargin = sh / 34;
        root.addView(brand, brp);

        updateNowPlayingBar();
        scanStorageAsync(a);
        if (playBtn != null) playBtn.post(new Runnable() {
            @Override public void run() { if (playBtn != null) playBtn.requestFocus(); }
        });
        return root;
    }

    /** Album art from the file's own tags, else a coloured cover with a note; tags are read off the UI thread. */
    private static void refreshArt() {
        if (playBtn != null) playBtn.setIcon(isPlaying ? ClaudeIcon.PAUSE : ClaudeIcon.PLAY);
        if (disc != null) disc.invalidate();
        if (eq != null) eq.invalidate();
        if (disc == null) return;
        if (curIndex < 0 || curIndex >= FILTERED.size()) {
            disc.setArt(cover(0));
            return;
        }
        final Track t = FILTERED.get(curIndex);
        final String key = t.path + "|" + t.id;
        android.graphics.Bitmap cached = ART.get(key);
        if (cached != null) {
            disc.setArt(cached);
            return;
        }
        disc.setArt(cover(t.title.hashCode()));
        final DiscView target = disc;
        final Context ctx = disc.getContext().getApplicationContext();
        ART_POOL.execute(new Runnable() {
            @Override public void run() {
                android.graphics.Bitmap b = null;
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    if (t.uri != null) r.setDataSource(ctx, t.uri);
                    else r.setDataSource(t.path);
                    byte[] pic = r.getEmbeddedPicture();
                    if (pic != null) b = android.graphics.BitmapFactory.decodeByteArray(pic, 0, pic.length);
                } catch (Throwable ignore) {
                } finally {
                    try {
                        r.release();
                    } catch (Throwable ignore) {
                    }
                }
                if (b == null) return;
                ART.put(key, b);
                final android.graphics.Bitmap fb = b;
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (target == disc && curIndex >= 0 && curIndex < FILTERED.size() && FILTERED.get(curIndex) == t) target.setArt(fb);
                    }
                });
            }
        });
    }

    private static android.graphics.Bitmap cover(int seed) {
        int sz = 512;
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(bm);
        int[][] pal = {{0xffdb2777, 0xff7c3aed}, {0xff0ea5e9, 0xff1e3a8a}, {0xfff59e0b, 0xffb91c1c}, {0xff10b981, 0xff065f46}, {0xff8b5cf6, 0xff312e81}};
        int[] pp = pal[(seed & 0x7fffffff) % pal.length];
        android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        pt.setShader(new android.graphics.LinearGradient(0, 0, sz, sz, pp[0], pp[1], android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, sz, sz, pt);
        pt.setShader(new android.graphics.RadialGradient(sz * 0.3f, sz * 0.25f, sz * 0.7f, 0x55ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, sz, sz, pt);
        pt.setShader(null);
        pt.setColor(0xeeffffff);
        pt.setTextAlign(android.graphics.Paint.Align.CENTER);
        pt.setTextSize(sz * 0.42f);
        pt.setShadowLayer(sz * 0.03f, 0, sz * 0.01f, 0x66000000);
        c.drawText("♫", sz / 2f, sz * 0.66f, pt);
        return bm;
    }

    static {
        ClaudeSet.register("OFFMUSIC", new ClaudeSet.Extra() {
            @Override public String title() {
                return folderSel.isEmpty() ? "Music Player" : "Music Player · " + folderSel;
            }

            @Override public void build(final Activity a, LinearLayout g) {
                ClaudeSet.check(a, g, "Shuffle", isShuffle ? "On" : "Off", isShuffle, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        isShuffle = !isShuffle;
                        if (shuffleBtn != null) shuffleBtn.setOn(isShuffle);
                        ClaudeSet.refresh(a);
                    }
                });
                ClaudeSet.check(a, g, "Repeat this song", isRepeat ? "On" : "Off", isRepeat, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        isRepeat = !isRepeat;
                        if (repeatBtn != null) repeatBtn.setOn(isRepeat);
                        ClaudeSet.refresh(a);
                    }
                });
                ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xff38bdf8, "Rescan Storage", ALL_TRACKS.size() + " songs found", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Toast.makeText(a, "Scanning device audio storage...", Toast.LENGTH_SHORT).show();
                        scanStorageAsync(a);
                    }
                });
                if (ClaudeFileOps.hiddenCount(a) > 0) {       // everything hidden can always be brought back from here
                    ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xff38bdf8, "Show hidden items", ClaudeFileOps.hiddenCount(a) + " hidden", false, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ClaudeFileOps.unhideAll(a, new Runnable() { @Override public void run() { scanStorageAsync(a); } });
                            ClaudeSet.refresh(a);
                        }
                    });
                }
                // folders
                java.util.TreeMap<String, Integer> folders = new java.util.TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
                for (Track t : ALL_TRACKS) {
                    String f = folderOf(t);
                    Integer n = folders.get(f);
                    folders.put(f, n == null ? 1 : n + 1);
                }
                ClaudeSet.check(a, g, "All Songs", ALL_TRACKS.size() + " songs", folderSel.isEmpty(), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        useFolder("");
                        ClaudeSet.refresh(a);
                    }
                });
                for (final java.util.Map.Entry<String, Integer> f : folders.entrySet()) {
                    View folderRow = ClaudeSet.check(a, g, "📁  " + f.getKey(), f.getValue() + " songs", f.getKey().equalsIgnoreCase(folderSel), new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            useFolder(f.getKey());
                            ClaudeSet.refresh(a);
                        }
                    });
                    // hold OK on a folder: Play, Rename, Move, Copy, Hide, Delete, Properties
                    if (folderRow != null) ClaudeFileOps.holdMenu(folderRow, new Runnable() {
                        @Override public void run() {
                            List<File> dirs = new ArrayList<File>();
                            for (Track trk : ALL_TRACKS) {
                                if (!trk.isLocal || trk.path == null || trk.path.isEmpty() || trk.path.startsWith("http")) continue;
                                if (!folderOf(trk).equalsIgnoreCase(f.getKey())) continue;
                                File p = new File(trk.path).getParentFile();
                                if (p != null && !dirs.contains(p)) dirs.add(p);
                            }
                            if (dirs.isEmpty()) return;
                            ClaudeFileOps.menu(a, f.getKey(), dirs, true, new Runnable() {
                                @Override public void run() {
                                    useFolder(f.getKey());
                                    ClaudeSet.close(a);
                                    if (!FILTERED.isEmpty()) playTrack(a, 0);
                                }
                            }, new Runnable() {
                                @Override public void run() { scanStorageAsync(a); ClaudeSet.refresh(a); }
                            });
                        }
                    });
                }
                // songs of the chosen folder (tap = play)
                for (int i = 0; i < FILTERED.size() && i < 600; i++) {
                    final int ii = i;
                    final Track t = FILTERED.get(i);
                    View songRow = ClaudeSet.check(a, g, "♪  " + t.title, i == curIndex && isPlaying ? "Playing" : t.artist, i == curIndex, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ClaudeSet.close(a);
                            playTrack(a, ii);
                        }
                    });
                    // hold OK on a song: Play, Rename, Move, Copy, Hide, Delete, Properties
                    if (songRow != null && t.isLocal && t.path != null && !t.path.isEmpty() && !t.path.startsWith("http")) {
                        ClaudeFileOps.holdMenu(songRow, new Runnable() {
                            @Override public void run() {
                                List<File> one = new ArrayList<File>();
                                one.add(new File(t.path));
                                ClaudeFileOps.menu(a, t.title, one, false, new Runnable() {
                                    @Override public void run() { ClaudeSet.close(a); playTrack(a, ii); }
                                }, new Runnable() {
                                    @Override public void run() { scanStorageAsync(a); ClaudeSet.refresh(a); }
                                });
                            }
                        });
                    }
                }
            }
        });
    }

    private static void updateTabStyle(TextView tab, boolean selected, int dp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                selected ? new int[] {0x3effffff, 0x16ffffff} : new int[] {0x1effffff, 0x08ffffff});
        g.setCornerRadius(16 * dp);
        g.setStroke(Math.round((selected ? 1.5f : 1f) * dp), selected ? 0xccbae6fd : 0x66ffffff);
        tab.setTextColor(selected ? 0xffffffff : 0xdde2e8f0);
        tab.setBackground(g);
    }

    private static View createNowPlayingBar(final Activity a, final int dp) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x2cffffff, 0x10ffffff});
        bg.setCornerRadius(22 * dp);
        bg.setStroke(Math.max(2, Math.round(1.3f * dp)), 0x80ffffff);
        GradientDrawable topSheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x42ffffff, 0x10ffffff, 0x00ffffff});
        topSheen.setCornerRadius(21 * dp);
        android.graphics.drawable.LayerDrawable barLd = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {bg, topSheen});
        barLd.setLayerInset(1, dp, dp, dp, 38 * dp);
        bar.setBackground(barLd);
        bar.setPadding(20 * dp, 10 * dp, 20 * dp, 10 * dp);
        bar.setElevation(16 * dp);
        bar.setClickable(true);

        // Top Row: Progress Seekbar + Times
        LinearLayout progressRow = new LinearLayout(a);
        progressRow.setOrientation(LinearLayout.HORIZONTAL);
        progressRow.setGravity(Gravity.CENTER_VERTICAL);

        nowSeekV = new SeekBar(a);
        nowSeekV.setMax(1000);
        nowSeekV.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    try {
                        int dur = player.getDuration();
                        int dest = Math.round((progress / 1000f) * dur);
                        player.seekTo(dest);
                        if (nowTimeV != null && dur > 0) {
                            nowTimeV.setText(formatTime(dest) + " / " + formatTime(dur));
                        }
                    } catch (Throwable ignore) {}
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        progressRow.addView(nowSeekV, new LinearLayout.LayoutParams(0, -2, 1f));

        nowTimeV = new TextView(a);
        nowTimeV.setText("00:00 / 00:00");
        nowTimeV.setTextColor(0xff94a3b8);
        nowTimeV.setTextSize(12);
        nowTimeV.setPadding(12 * dp, 0, 4 * dp, 0);
        progressRow.addView(nowTimeV);

        bar.addView(progressRow);

        // Bottom Row: Track Info + Playback Controls
        LinearLayout ctrlRow = new LinearLayout(a);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER_VERTICAL);
        ctrlRow.setPadding(0, 4 * dp, 0, 0);

        // Disc Icon
        TextView discIcon = new TextView(a);
        discIcon.setText("🎵");
        discIcon.setTextSize(22);
        discIcon.setPadding(0, 0, 14 * dp, 0);
        ctrlRow.addView(discIcon);

        // Track Info
        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        nowTitleV = new TextView(a);
        nowTitleV.setText("No song playing");
        nowTitleV.setTextSize(15);
        nowTitleV.setTextColor(0xffffffff);
        nowTitleV.setTypeface(Typeface.DEFAULT_BOLD);
        nowTitleV.setSingleLine(true);
        info.addView(nowTitleV);

        nowArtistV = new TextView(a);
        nowArtistV.setText("Select a song to start playback");
        nowArtistV.setTextSize(12);
        nowArtistV.setTextColor(0xff7dd3fc);
        nowArtistV.setSingleLine(true);
        info.addView(nowArtistV);
        ctrlRow.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        // Shuffle Button
        final TextView shufBtn = new TextView(a);
        shufBtn.setText("🔀");
        shufBtn.setTextSize(18);
        shufBtn.setPadding(12 * dp, 6 * dp, 12 * dp, 6 * dp);
        shufBtn.setAlpha(isShuffle ? 1.0f : 0.45f);
        shufBtn.setFocusable(true);
        shufBtn.setClickable(true);
        ClaudeFileOps.focusRing(shufBtn, 16 * dp);
        shufBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isShuffle = !isShuffle;
                shufBtn.setAlpha(isShuffle ? 1.0f : 0.45f);
                Toast.makeText(a, isShuffle ? "Shuffle ON" : "Shuffle OFF", Toast.LENGTH_SHORT).show();
            }
        });
        ctrlRow.addView(shufBtn);

        // Prev Button
        TextView prevBtn = new TextView(a);
        prevBtn.setText("⏮");
        prevBtn.setTextSize(25);
        prevBtn.setGravity(Gravity.CENTER);
        prevBtn.setPadding(0, 0, 0, 0);
        prevBtn.setFocusable(true);
        prevBtn.setClickable(true);
        ClaudeFileOps.focusRing(prevBtn, 16 * dp);
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playPrev(a);
            }
        });
        ctrlRow.addView(prevBtn, new LinearLayout.LayoutParams(44 * dp, 44 * dp));

        // Play / Pause Button (Glowing Neon Circle)
        playPauseBtn = new TextView(a);
        playPauseBtn.setText("▶");
        playPauseBtn.setTextColor(0xffffffff);
        playPauseBtn.setTextSize(20);
        playPauseBtn.setTypeface(Typeface.DEFAULT_BOLD);
        playPauseBtn.setGravity(Gravity.CENTER);
        GradientDrawable ppG = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x3cffffff, 0x14ffffff});
        ppG.setShape(GradientDrawable.OVAL);
        ppG.setStroke(Math.max(1, Math.round(1.3f * dp)), 0x99ffffff);
        playPauseBtn.setBackground(ppG);
        playPauseBtn.setFocusable(true);
        playPauseBtn.setClickable(true);
        ClaudeFileOps.focusRing(playPauseBtn, 22 * dp);
        int btnSize = 44 * dp;
        playPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                togglePlayPause(a);
            }
        });
        LinearLayout.LayoutParams pplp = new LinearLayout.LayoutParams(btnSize, btnSize);
        pplp.leftMargin = 8 * dp;
        pplp.rightMargin = 8 * dp;
        ctrlRow.addView(playPauseBtn, pplp);

        // Next Button
        TextView nextBtn = new TextView(a);
        nextBtn.setText("⏭");
        nextBtn.setTextSize(25);
        nextBtn.setGravity(Gravity.CENTER);
        nextBtn.setPadding(0, 0, 0, 0);
        nextBtn.setFocusable(true);
        nextBtn.setClickable(true);
        ClaudeFileOps.focusRing(nextBtn, 16 * dp);
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                playNext(a);
            }
        });
        ctrlRow.addView(nextBtn, new LinearLayout.LayoutParams(44 * dp, 44 * dp));

        // Repeat Button
        final TextView repBtn = new TextView(a);
        repBtn.setText("🔁");
        repBtn.setTextSize(18);
        repBtn.setPadding(12 * dp, 6 * dp, 12 * dp, 6 * dp);
        repBtn.setAlpha(isRepeat ? 1.0f : 0.45f);
        repBtn.setFocusable(true);
        repBtn.setClickable(true);
        ClaudeFileOps.focusRing(repBtn, 16 * dp);
        repBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isRepeat = !isRepeat;
                repBtn.setAlpha(isRepeat ? 1.0f : 0.45f);
                Toast.makeText(a, isRepeat ? "Repeat ON" : "Repeat OFF", Toast.LENGTH_SHORT).show();
            }
        });
        ctrlRow.addView(repBtn);

        bar.addView(ctrlRow);
        return bar;
    }

    public static void checkPermissions(Activity a) {
        try {
            List<String> needed = new ArrayList<String>();
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                if (a.checkSelfPermission("android.permission.READ_MEDIA_AUDIO") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    needed.add("android.permission.READ_MEDIA_AUDIO");
                }
            } else {
                if (a.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    needed.add("android.permission.READ_EXTERNAL_STORAGE");
                }
            }
            if (!needed.isEmpty()) {
                a.requestPermissions(needed.toArray(new String[0]), 501);
            }
        } catch (Throwable ignore) {}
    }

    private static void scanStorageAsync(final Activity a) {
        checkPermissions(a);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Track> detected = new ArrayList<Track>();
                Set<String> seenPaths = new HashSet<String>();

                // 1. Query MediaStore Audio
                try {
                    ContentResolver cr = a.getContentResolver();
                    Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    String[] proj = {
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.ALBUM,
                        MediaStore.Audio.Media.DURATION,
                        MediaStore.Audio.Media.SIZE,
                        MediaStore.Audio.Media.DATA
                    };
                    Cursor c = cr.query(uri, proj, null, null, MediaStore.Audio.Media.TITLE + " ASC");
                    if (c != null) {
                        int cId = c.getColumnIndex(MediaStore.Audio.Media._ID);
                        int cTitle = c.getColumnIndex(MediaStore.Audio.Media.TITLE);
                        int cArtist = c.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                        int cAlbum = c.getColumnIndex(MediaStore.Audio.Media.ALBUM);
                        int cDur = c.getColumnIndex(MediaStore.Audio.Media.DURATION);
                        int cSize = c.getColumnIndex(MediaStore.Audio.Media.SIZE);
                        int cData = c.getColumnIndex(MediaStore.Audio.Media.DATA);

                        while (c.moveToNext()) {
                            long id = c.getLong(cId);
                            String title = cTitle >= 0 ? c.getString(cTitle) : "Unknown Title";
                            String artist = cArtist >= 0 ? c.getString(cArtist) : "Unknown Artist";
                            String album = cAlbum >= 0 ? c.getString(cAlbum) : "Storage";
                            long dur = cDur >= 0 ? c.getLong(cDur) : 0;
                            long sz = cSize >= 0 ? c.getLong(cSize) : 0;
                            String path = cData >= 0 ? c.getString(cData) : "";

                            if (id > 0) {
                                String ext = (path != null && path.length() > 0) ? getFileExtension(path) : "AUDIO";
                                Uri trackUri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                                if (path != null && path.length() > 0) seenPaths.add(path);
                                detected.add(new Track(id, title, artist, album, dur, sz, path != null ? path : "", trackUri, ext, true));
                            }
                        }
                        c.close();
                    }
                } catch (Throwable e) {
                    android.util.Log.e("OfflineMusic", "MediaStore scan error: " + e);
                }

                // 2. Direct folder scans for unindexed audio
                String[] scanDirs = {
                    "/sdcard/Music",
                    "/sdcard/Download",
                    "/sdcard/Podcasts",
                    "/sdcard/Ringtones",
                    "/sdcard/SHAREit/audio",
                    "/sdcard/SHAREit",
                    "/sdcard/snaptube",
                    "/sdcard/snaptube/download",
                    "/sdcard/Telegram",
                    "/sdcard/Audio",
                    "/sdcard/Recordings",
                    "/sdcard",
                    "/storage/emulated/0/Download",
                    "/storage/emulated/0/Music"
                };

                for (String dirPath : scanDirs) {
                    try {
                        File dir = new File(dirPath);
                        if (dir.exists()) {
                            scanDirectoryRecursive(dir, detected, seenPaths, 0);
                        }
                    } catch (Throwable ignore) {}
                }

                // 3. Fallback Sample Indian Classical & Devotional Audio Tracks
                // addSampleTracks removed - show real device media only

                // Sort: Local tracks first, then alphabetical by Title
                Collections.sort(detected, new Comparator<Track>() {
                    @Override public int compare(Track o1, Track o2) {
                        if (o1.isLocal && !o2.isLocal) return -1;
                        if (!o1.isLocal && o2.isLocal) return 1;
                        return o1.title.compareToIgnoreCase(o2.title);
                    }
                });

                UI.post(new Runnable() {
                    @Override public void run() {
                        ALL_TRACKS.clear();
                        for (Track t : detected) if (!ClaudeFileOps.isHidden(a, t.path)) ALL_TRACKS.add(t);     // hidden songs / folders stay out
                        int localCount = 0;
                        for (Track t : ALL_TRACKS) if (t.isLocal) localCount++;
                        if (countHeaderV != null) {
                            countHeaderV.setText(localCount + " local tracks • " + ALL_TRACKS.size() + " in library • Studio Hi-Fi Lossless");
                        }
                        if (listContainer != null) renderCurrentTab(a);
                        libraryReady(a);
                    }
                });
            }
        }).start();
    }

    private static void scanDirectoryRecursive(File dir, List<Track> out, Set<String> seen, int depth) {
        if (depth > 5 || dir == null) return;
        File[] files = null;
        try { files = dir.listFiles(); } catch (Throwable ignore) {}
        if (files == null) return;
        for (File f : files) {
            try {
                if (f.isDirectory() && !f.getName().startsWith(".")) {
                    scanDirectoryRecursive(f, out, seen, depth + 1);
                } else if (f.isFile() && f.length() > 10000) {
                    String p = f.getAbsolutePath();
                    // "/sdcard/..." and "/storage/emulated/0/..." are the same file: one path, no duplicate songs
                    if (p.startsWith("/sdcard/")) p = Environment.getExternalStorageDirectory().getAbsolutePath() + p.substring(7);
                    String ext = getFileExtension(p);
                    if (isAudioExtension(ext) && !seen.contains(p)) {
                        seen.add(p);
                        String name = f.getName();
                        int dot = name.lastIndexOf('.');
                        String title = dot > 0 ? name.substring(0, dot) : name;
                        String parent = f.getParentFile() != null ? f.getParentFile().getName() : "Download";
                        out.add(new Track(System.currentTimeMillis() + out.size(), title, "Local Storage", parent, 0, f.length(), p, Uri.fromFile(f), ext, true));
                    }
                }
            } catch (Throwable ignore) {}
        }
    }

    private static void addSampleTracks(List<Track> out, Set<String> seen) {
        // Zero fake mock tracks: only genuine local files played
    }

    private static boolean isAudioExtension(String ext) {
        String e = ext.toLowerCase(Locale.US);
        return e.equals("mp3") || e.equals("m4a") || e.equals("aac") || e.equals("flac") || e.equals("wav") || e.equals("ogg") || e.equals("opus");
    }

    private static String getFileExtension(String path) {
        int dot = path.lastIndexOf('.');
        return dot >= 0 ? path.substring(dot + 1) : "";
    }

    private static void filterSongs(final Activity a, String query) {
        final Track playingBefore = (curIndex >= 0 && curIndex < FILTERED.size()) ? FILTERED.get(curIndex) : null;
        FILTERED.clear();
        String q = query.toLowerCase(Locale.US).trim();
        for (Track t : ALL_TRACKS) {
            boolean matchesQuery = q.isEmpty() || t.title.toLowerCase(Locale.US).contains(q) || t.artist.toLowerCase(Locale.US).contains(q) || t.album.toLowerCase(Locale.US).contains(q);
            boolean matchesSub = true;
            if (!subFilter.isEmpty()) {
                if (curTab == TAB_FOLDERS) {
                    File pf = (t.path != null && !t.path.isEmpty()) ? new File(t.path).getParentFile() : null;
                    String fName = (pf != null && pf.getName() != null) ? pf.getName() : "Music";
                    matchesSub = fName.equalsIgnoreCase(subFilter);
                } else if (curTab == TAB_ARTISTS) {
                    matchesSub = t.artist.equalsIgnoreCase(subFilter);
                } else if (curTab == TAB_ALBUMS) {
                    matchesSub = t.album.equalsIgnoreCase(subFilter);
                }
            }
            if (matchesQuery && matchesSub) {
                FILTERED.add(t);
            }
        }
        // Keep curIndex pointing at the same playing track in the new FILTERED list.
        curIndex = playingBefore != null ? FILTERED.indexOf(playingBefore) : -1;
        renderSongList(a);
    }

    private static void renderCurrentTab(final Activity a) {
        if (listContainer == null) return;
        listContainer.removeAllViews();
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final int dp = Math.max(1, Math.round(dm.density));

        if (curTab == TAB_ALL_TRACKS) {
            filterSongs(a, "");
            return;
        }

        // Back to all categories button if drilled down
        if (!subFilter.isEmpty()) {
            TextView drillBack = new TextView(a);
            drillBack.setText("< Back to all " + (curTab == TAB_FOLDERS ? "Folders" : curTab == TAB_ARTISTS ? "Artists" : "Albums"));
            drillBack.setTextColor(0xff38bdf8);
            drillBack.setTextSize(14);
            drillBack.setTypeface(Typeface.DEFAULT_BOLD);
            drillBack.setPadding(12 * dp, 8 * dp, 12 * dp, 12 * dp);
            drillBack.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    subFilter = "";
                    renderCurrentTab(a);
                }
            });
            listContainer.addView(drillBack);
            filterSongs(a, "");
            return;
        }

        // Grouping (MX Player Folder Architecture)
        Map<String, List<Track>> groups = new TreeMap<String, List<Track>>(String.CASE_INSENSITIVE_ORDER);
        for (Track t : ALL_TRACKS) {
            String key;
            if (curTab == TAB_FOLDERS) {
                File pf = (t.path != null && !t.path.isEmpty()) ? new File(t.path).getParentFile() : null;
                key = (pf != null && pf.getName() != null && !pf.getName().isEmpty()) ? pf.getName() : "Music";
            } else if (curTab == TAB_ARTISTS) {
                key = (t.artist != null && !t.artist.isEmpty()) ? t.artist : "Unknown Artist";
            } else if (curTab == TAB_ALBUMS) {
                key = (t.album != null && !t.album.isEmpty()) ? t.album : "Unknown Album";
            } else {
                key = "All";
            }
            if (!groups.containsKey(key)) groups.put(key, new ArrayList<Track>());
            groups.get(key).add(t);
        }

        for (Map.Entry<String, List<Track>> e : groups.entrySet()) {
            final String groupName = e.getKey();
            final List<Track> tracks = e.getValue();

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable g = new GradientDrawable();
            g.setColor(0x221e293b);
            g.setCornerRadius(14 * dp);
            g.setStroke(dp, (curTab == TAB_FOLDERS) ? 0x4438bdf8 : 0x33475569);
            card.setBackground(g);
            card.setPadding(18 * dp, 14 * dp, 18 * dp, 14 * dp);

            TextView icon = new TextView(a);
            icon.setText(curTab == TAB_FOLDERS ? "📁" : curTab == TAB_ARTISTS ? "👤" : "💿");
            icon.setTextSize(26);
            icon.setPadding(0, 0, 16 * dp, 0);
            card.addView(icon);

            LinearLayout info = new LinearLayout(a);
            info.setOrientation(LinearLayout.VERTICAL);

            TextView titleV = new TextView(a);
            titleV.setText(groupName);
            titleV.setTextColor(0xffffffff);
            titleV.setTextSize(16);
            titleV.setTypeface(Typeface.DEFAULT_BOLD);
            info.addView(titleV);

            long totalBytes = 0;
            for (Track trk : tracks) totalBytes += trk.sizeBytes;
            String sizeStr = totalBytes > 0 ? (" · " + formatSize(totalBytes)) : "";

            TextView subV = new TextView(a);
            subV.setText(tracks.size() + " track" + (tracks.size() > 1 ? "s" : "") + sizeStr);
            subV.setTextColor(0xff7dd3fc);
            subV.setTextSize(13);
            info.addView(subV);

            card.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView arr = new TextView(a);
            arr.setText(">");
            arr.setTextColor(0xff64748b);
            arr.setTextSize(18);
            card.addView(arr);

            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    subFilter = groupName;
                    renderCurrentTab(a);
                }
            });
            // hold OK on a folder (or an artist / album: all its songs): Play, Rename, Move, Copy, Hide, Delete, Properties
            card.setLongClickable(true);
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    List<File> files = new ArrayList<File>();
                    boolean isFolder = curTab == TAB_FOLDERS;
                    for (Track trk : tracks) {
                        if (!trk.isLocal || trk.path == null || trk.path.isEmpty() || trk.path.startsWith("http")) continue;
                        File f = new File(trk.path);
                        if (isFolder) {
                            if (f.getParentFile() != null && !files.contains(f.getParentFile())) files.add(f.getParentFile());
                        } else {
                            files.add(f);
                        }
                    }
                    if (files.isEmpty()) return true;
                    ClaudeFileOps.menu(a, groupName, files, isFolder, new Runnable() {
                        @Override public void run() {
                            subFilter = groupName;
                            if (listContainer != null) renderCurrentTab(a);
                            if (!FILTERED.isEmpty()) playTrack(a, 0);
                        }
                    }, new Runnable() {
                        @Override public void run() { scanStorageAsync(a); }
                    });
                    return true;
                }
            });

            ClaudeFileOps.focusRing(card, 14 * dp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = 10 * dp;
            listContainer.addView(card, lp);
        }
        ClaudeFileOps.focusFirst(listContainer);
    }

    private static void renderSongList(final Activity a) {
        if (listContainer == null) return;
        if (curTab == TAB_ALL_TRACKS || !subFilter.isEmpty()) {
            // Keep top drillBack if drilled down
            int startIdx = subFilter.isEmpty() ? 0 : 1;
            while (listContainer.getChildCount() > startIdx) {
                listContainer.removeViewAt(startIdx);
            }
        }
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final int dp = Math.max(1, Math.round(dm.density));

        if (FILTERED.isEmpty()) {
            TextView empty = new TextView(a);
            empty.setText("No tracks match your search.");
            empty.setTextColor(0xff94a3b8);
            empty.setTextSize(15);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(20 * dp, 40 * dp, 20 * dp, 20 * dp);
            listContainer.addView(empty);
            return;
        }

        for (int i = 0; i < FILTERED.size(); i++) {
            final int index = i;
            final Track t = FILTERED.get(i);
            final boolean isCurrent = (curIndex >= 0 && curIndex < FILTERED.size() && FILTERED.get(curIndex).id == t.id);

            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable rowG = new GradientDrawable();
            rowG.setColor(isCurrent ? 0x440284c7 : 0x1f1e293b);
            rowG.setCornerRadius(14 * dp);
            rowG.setStroke(dp, isCurrent ? 0xff38bdf8 : 0x22475569);
            row.setBackground(rowG);
            row.setPadding(16 * dp, 12 * dp, 16 * dp, 12 * dp);

            // Track index / indicator
            TextView numV = new TextView(a);
            numV.setText(isCurrent ? "▶" : String.valueOf(i + 1));
            numV.setTextColor(isCurrent ? 0xff38bdf8 : 0xff64748b);
            numV.setTextSize(14);
            numV.setTypeface(Typeface.DEFAULT_BOLD);
            numV.setWidth(28 * dp);
            row.addView(numV);

            // Title & Artist
            LinearLayout info = new LinearLayout(a);
            info.setOrientation(LinearLayout.VERTICAL);

            LinearLayout titleRow = new LinearLayout(a);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView titleV = new TextView(a);
            titleV.setText(t.title);
            titleV.setTextColor(isCurrent ? 0xff38bdf8 : 0xffffffff);
            titleV.setTextSize(15);
            titleV.setTypeface(Typeface.DEFAULT_BOLD);
            titleV.setSingleLine(true);
            titleV.setEllipsize(android.text.TextUtils.TruncateAt.END);
            titleRow.addView(titleV, new LinearLayout.LayoutParams(0, -2, 1f));

            if (t.isLocal) {
                TextView locBadge = new TextView(a);
                locBadge.setText(" LOCAL ");
                locBadge.setTextColor(0xff10b981);
                locBadge.setTextSize(10);
                locBadge.setTypeface(Typeface.DEFAULT_BOLD);
                GradientDrawable lbg = new GradientDrawable();
                lbg.setColor(0x2210b981);
                lbg.setCornerRadius(6 * dp);
                lbg.setStroke(dp, 0x6610b981);
                locBadge.setBackground(lbg);
                locBadge.setPadding(6 * dp, 2 * dp, 6 * dp, 2 * dp);
                LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(-2, -2);
                lbp.leftMargin = 8 * dp;
                titleRow.addView(locBadge, lbp);
            }
            info.addView(titleRow);

            TextView artistV = new TextView(a);
            String durStr = t.durationMs > 0 ? (formatTime(t.durationMs) + "  •  ") : "";
            String sizeStr = t.sizeBytes > 0 ? (formatSize(t.sizeBytes) + "  •  ") : "";
            artistV.setText(t.artist + "  •  " + durStr + sizeStr + t.album);
            artistV.setTextColor(0xff94a3b8);
            artistV.setTextSize(12);
            artistV.setSingleLine(true);
            artistV.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(artistV);

            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

            // Format Badge (MP3 / M4A)
            TextView fmt = new TextView(a);
            fmt.setText(t.ext);
            fmt.setTextColor(0xff7dd3fc);
            fmt.setTextSize(11);
            fmt.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable fg = new GradientDrawable();
            fg.setColor(0x220284c7);
            fg.setCornerRadius(6 * dp);
            fmt.setBackground(fg);
            fmt.setPadding(8 * dp, 4 * dp, 8 * dp, 4 * dp);
            row.addView(fmt);

            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    playTrack(a, index);
                }
            });

            // hold OK (or a long tap) on a song: Play, Rename, Move, Copy, Hide, Delete, Properties
            if (t.isLocal && t.path != null && !t.path.isEmpty() && !t.path.startsWith("http")) {
                row.setLongClickable(true);
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        List<File> one = new ArrayList<File>();
                        one.add(new File(t.path));
                        ClaudeFileOps.menu(a, t.title, one, false, new Runnable() {
                            @Override public void run() { playTrack(a, index); }
                        }, new Runnable() {
                            @Override public void run() { scanStorageAsync(a); }
                        });
                        return true;
                    }
                });
            }

            ClaudeFileOps.focusRing(row, 14 * dp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = 8 * dp;
            listContainer.addView(row, lp);
        }
        ClaudeFileOps.focusFirst(listContainer);
    }

    public static void playTrack(final Activity a, int index) {
        if (a != null) lastActivity = new java.lang.ref.WeakReference<Activity>(a);
        playTrackInternal(a, index);
    }

    private static void playTrackInternal(final Context ctx, int index) {
        if (ctx == null || index < 0 || index >= FILTERED.size()) return;
        curIndex = index;
        final Track t = FILTERED.get(index);
        activeTrack = t;
        final Context appCtx = ctx.getApplicationContext();

        stop();

        try {
            focusCtx = appCtx;
            pausedByFocus = false;
            player = new MediaPlayer();
            try { player.setWakeMode(focusCtx, android.os.PowerManager.PARTIAL_WAKE_LOCK); } catch (Throwable ignore) {}
            player.setAudioAttributes(new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build());

            boolean loaded = false;
            if (t.uri != null && "content".equals(t.uri.getScheme())) {
                try {
                    player.setDataSource(ctx, t.uri);
                    loaded = true;
                } catch (Throwable ignoreUri) {}
            }
            if (!loaded && t.path != null && !t.path.isEmpty() && new File(t.path).exists()) {
                try {
                    java.io.FileInputStream fis = new java.io.FileInputStream(t.path);
                    player.setDataSource(fis.getFD());
                    fis.close();
                    loaded = true;
                } catch (Throwable ignorePath) {
                    try {
                        player.setDataSource(t.path);
                        loaded = true;
                    } catch (Throwable ignorePath2) {}
                }
            }
            if (!loaded && t.uri != null) {
                try {
                    player.setDataSource(ctx, t.uri);
                    loaded = true;
                } catch (Throwable ignoreUri2) {}
            }
            if (!loaded) {
                Activity host = lastActivity != null ? lastActivity.get() : null;
                if (host != null) Toast.makeText(host, "Cannot open: " + t.title, Toast.LENGTH_SHORT).show();
                try { player.release(); } catch (Throwable ignore) {}
                player = null;
                isPlaying = false;
                updateNowPlayingBar();
                return;
            }

            try {
                android.media.AudioManager am = (android.media.AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) am.requestAudioFocus(OFFLINE_FOCUS, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN);
            } catch (Throwable ignore) {}

            final int gen = ++trackGen;
            player.prepareAsync();
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    if (mp != player || gen != trackGen) {
                        new Thread(new Runnable() {
                            @Override public void run() { try { mp.release(); } catch (Throwable ignore) {} }
                        }, "omusic-late-drop").start();
                        return;
                    }
                    mp.start();
                    applySpeed();
                    isPlaying = true;
                    updateNowPlayingBar();
                    startPositionTicker();
                    Activity host = lastActivity != null ? lastActivity.get() : null;
                    if (host != null) renderSongList(host);
                    ClaudeAudioService.sync(appCtx);
                }
            });

            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    if (activeTrack != null) {
                        int match = FILTERED.indexOf(activeTrack);
                        if (match >= 0) curIndex = match;
                    }
                    if (isRepeat && activeTrack != null) {
                        if (curIndex >= 0 && curIndex < FILTERED.size() && FILTERED.get(curIndex) == activeTrack) {
                            playTrackInternal(appCtx, curIndex);
                        } else {
                            try { mp.seekTo(0); mp.start(); isPlaying = true; startPositionTicker(); } catch (Throwable ignoreR) {}
                        }
                    } else {
                        svcStep(appCtx, 1);
                    }
                }
            });

            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    try { mp.release(); } catch (Throwable ignore) {}
                    if (mp == player) player = null;
                    isPlaying = false;
                    updateNowPlayingBar();
                    ClaudeAudioService.sync(appCtx);
                    return true;
                }
            });

        } catch (Throwable e) {
            android.util.Log.e("OfflineMusic", "Playback failed: " + e);
            if (player != null) {
                try { player.release(); } catch (Throwable ignore) {}
                player = null;
            }
            isPlaying = false;
            updateNowPlayingBar();
            ClaudeAudioService.sync(appCtx);
            Activity host = lastActivity != null ? lastActivity.get() : null;
            if (host != null) Toast.makeText(host, "Audio playback error: " + t.title, Toast.LENGTH_SHORT).show();
        }
    }

    private static final android.media.AudioManager.OnAudioFocusChangeListener OFFLINE_FOCUS = new android.media.AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int focusChange) {
            if (focusChange == android.media.AudioManager.AUDIOFOCUS_LOSS) {
                pausedByFocus = false;
                if (player != null && isPlaying) {
                    try { player.pause(); } catch (Throwable ignore) {}
                    isPlaying = false;
                    updateNowPlayingBar();
                    if (focusCtx != null) ClaudeAudioService.sync(focusCtx);
                }
            } else if (focusChange == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (player != null && isPlaying) {
                    pausedByFocus = true;
                    try { player.pause(); } catch (Throwable ignore) {}
                    isPlaying = false;
                    updateNowPlayingBar();
                    if (focusCtx != null) ClaudeAudioService.sync(focusCtx);
                }
            } else if (focusChange == android.media.AudioManager.AUDIOFOCUS_GAIN) {
                if (pausedByFocus && player != null && !isPlaying) {
                    pausedByFocus = false;
                    try { player.start(); isPlaying = true; startPositionTicker(); } catch (Throwable ignore) {}
                    updateNowPlayingBar();
                    if (focusCtx != null) ClaudeAudioService.sync(focusCtx);
                }
            }
        }
    };

    public static void togglePlayPause(Activity a) {
        if (a != null) lastActivity = new java.lang.ref.WeakReference<Activity>(a);
        svcToggle(a);
    }

    static void svcToggle(Context c) {
        if (player == null) {
            if (!FILTERED.isEmpty()) playTrackInternal(c != null ? c : focusCtx, 0);
            return;
        }
        try {
            pausedByFocus = false;
            if (player.isPlaying()) {
                player.pause();
                isPlaying = false;
            } else {
                player.start();
                isPlaying = true;
                startPositionTicker();
            }
            updateNowPlayingBar();
            Context appCtx = c != null ? c.getApplicationContext() : focusCtx;
            if (appCtx != null) ClaudeAudioService.sync(appCtx);
        } catch (Throwable ignore) {}
    }

    static void svcStep(Context c, int dir) {
        if (FILTERED.isEmpty()) return;
        int next = curIndex + (dir >= 0 ? 1 : -1);
        if (dir >= 0 && isShuffle) {
            next = (int) (Math.random() * FILTERED.size());
        } else if (next >= FILTERED.size()) {
            next = 0;
        } else if (next < 0) {
            next = FILTERED.size() - 1;
        }
        playTrackInternal(c != null ? c : focusCtx, next);
    }

    public static void playNext(Activity a) {
        if (a != null) lastActivity = new java.lang.ref.WeakReference<Activity>(a);
        svcStep(a, 1);
    }

    public static void playPrev(Activity a) {
        if (a != null) lastActivity = new java.lang.ref.WeakReference<Activity>(a);
        svcStep(a, -1);
    }

    private static void updateNowPlayingBar() {
        refreshArt();
        Track showTrack = (curIndex >= 0 && curIndex < FILTERED.size()) ? FILTERED.get(curIndex) : activeTrack;
        if (showTrack != null) {
            if (nowTitleV != null) nowTitleV.setText(showTrack.title);
            if (nowArtistV != null) nowArtistV.setText(showTrack.artist + "  •  " + showTrack.album);
        }
        if (playPauseBtn != null) {
            playPauseBtn.setText(isPlaying ? "\u275A\u275A" : "\u25B6");
        }
    }

    private static void startPositionTicker() {
        if (progressTicker != null) UI.removeCallbacks(progressTicker);
        progressTicker = new Runnable() {
            @Override public void run() {
                if (player != null) {
                    try {
                        int pos = player.getCurrentPosition();
                        int dur = player.getDuration();
                        if (dur > 0 && nowSeekV != null && !nowSeekV.isPressed()) {
                            nowSeekV.setProgress((int) ((pos / (float) dur) * 1000));
                        }
                        if (nowTimeV != null) {
                            nowTimeV.setText(formatTime(pos) + " / " + formatTime(dur));
                        }
                    } catch (Throwable ignore) {}
                }
                if (ClaudeLife.visible && isPlaying) {
                    UI.postDelayed(this, 1000);
                }
            }
        };
        UI.post(progressTicker);
    }

    public static String formatSize(long b) {
        if (b <= 0) return "";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0));
    }

    public static boolean handleBack(Activity a) {
        return handleBack(a, true);
    }

    public static boolean handleBack(Activity a, boolean allowHome) {
        if (!subFilter.isEmpty()) {
            if (allowHome) {
                subFilter = "";
                renderCurrentTab(a);
            }
            return true;
        }
        return false;
    }

    static boolean handleKey(Activity a, android.view.KeyEvent e) {
        int k = e.getKeyCode();
        boolean media = k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                || k == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || k == android.view.KeyEvent.KEYCODE_CHANNEL_UP
                || k == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN;
        if (!media) return false;
        if (e.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
        if (e.getRepeatCount() == 0) {
            Context c = a != null ? a.getApplicationContext() : focusCtx;
            if (k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY) {
                if (!isPlaying) svcToggle(c);
            } else if (k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (isPlaying) svcToggle(c);
            } else if (k == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                svcToggle(c);
            } else if (k == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || k == android.view.KeyEvent.KEYCODE_CHANNEL_UP) {
                svcStep(c, 1);
            } else if (k == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN) {
                svcStep(c, -1);
            }
        }
        return true;
    }

    private static String formatTime(long ms) {
        long s = ms / 1000;
        long m = s / 60;
        s %= 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    static void trimCaches() {
        try {
            if (!isPlaying) ART.evictAll();
        } catch (Throwable ignore) {}
    }

    public static void stop() {
        ++trackGen;
        pausedByFocus = false;
        try {
            if (progressTicker != null) UI.removeCallbacks(progressTicker);
        } catch (Throwable ignore) {}
        final MediaPlayer old = player;
        player = null;
        if (old != null) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try { if (old.isPlaying()) old.stop(); } catch (Throwable ignore) {}
                    try { old.release(); } catch (Throwable ignore) {}
                }
            }, "omusic-stop").start();
        }
        isPlaying = false;
        try { ART.evictAll(); } catch (Throwable ignore) {}
        try { if (disc != null) disc.setArt(null); } catch (Throwable ignore) {}
        try {
            if (focusCtx != null) {
                android.media.AudioManager am = (android.media.AudioManager) focusCtx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) am.abandonAudioFocus(OFFLINE_FOCUS);
            }
        } catch (Throwable ignore) {}
        if (playPauseBtn != null) playPauseBtn.setText("▶");
    }
}
