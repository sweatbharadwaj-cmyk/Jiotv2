package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The "How to use S.TV+" guide at the top of Settings > About: every section, what it needs (free or your own
 * subscription) and how to use it, in English and Hindi, on raised glass cards whose pink keeps shifting colour.
 */
final class ClaudeHowTo {
    private ClaudeHowTo() {}

    /** {title, FREE / SUBSCRIPTION, English, Hindi} */
    private static final String[][] ITEMS = {
        {"IPTV+", "SUBSCRIPTION",
            "IPTV needs a subscription. Buy one from any IPTV provider, or from the app builder (Shwett Kumar). Open IPTV, enter the server, username and password once and tap Connect. Your login is saved and stays until you log out yourself (Settings > Login / Logout).",
            "IPTV के लिए subscription लेना होगा। किसी भी IPTV provider से या application builder (Shwett Kumar) से purchase कर सकते हैं। IPTV खोलकर एक बार server, username और password डालें और Connect दबाएँ। आपका login save रहेगा, जब तक आप खुद logout न करें (Settings > Login / Logout)।"},
        {"Jio TV+", "SUBSCRIPTION",
            "Log in with the same Jio number / account that is on your JioFiber connection (OTP login).",
            "JioTV में उसी Jio number / account से login करें जो आपके JioFiber में है (OTP से login)।"},
        {"Airtel TV+", "SUBSCRIPTION",
            "Log in with your Airtel Fiber (Xstream) account.",
            "Airtel TV में अपने Airtel Fiber (Xstream) account से login करें।"},
        {"S.OTT+", "SUBSCRIPTION",
            "All OTT video streaming apps in one place: Netflix, Prime Video, JioHotstar, Sony LIV, ZEE5, Bilibili and more. Use your own subscription for each app; log in once inside that app.",
            "सभी OTT video streaming apps एक जगह: Netflix, Prime Video, JioHotstar, Sony LIV, ZEE5, Bilibili वगैरह। हर app में अपना खुद का subscription use करें; उस app में एक बार login करें।"},
        {"S.Music+", "SUBSCRIPTION",
            "All Online Music, Podcasts and Audio hubs in one place: JioSaavn, Spotify, YouTube Music, Gaana, Apple Music, Amazon Music, Kuku FM and Pocket FM. Use your own account inside each service.",
            "सभी Online Music, Podcasts और Audio apps एक जगह: JioSaavn, Spotify, YouTube Music, Gaana, Apple Music, Amazon Music, Kuku FM और Pocket FM। हर app में अपना account use करें।"},
        {"YT TV+", "FREE",
            "YouTube is free. In Settings tap Switch to YT Music to go straight from YouTube to YouTube Music. Tap the small dot at the bottom right while a video plays to see recommended videos. Search and voice search are at the bottom left.",
            "YouTube free है। Settings में Switch to YT Music दबाएँ, तो YouTube से सीधा YouTube Music में चले जाएँगे। Video चलते समय नीचे दाईं ओर के छोटे dot पर click करें, recommended videos आ जाएँगे। Search और voice search नीचे बाईं ओर हैं।"},
        {"Music Player+", "FREE",
            "Offline and free: plays the songs stored on your phone or tablet. Shuffle, repeat, -10 / +10 seconds, speed, and the song list inside Settings.",
            "Offline और free: आपके phone या tablet में रखे songs चलाता है। Shuffle, repeat, -10 / +10 second, speed, और songs की list Settings में।"},
        {"Video Player+", "FREE",
            "Offline and free: plays the videos on your device. Folders first; swipe for brightness / volume / seek, double tap for -10 / +10 s, Lock button for the screen.",
            "Offline और free: आपके device के videos चलाता है। पहले folders; swipe से brightness / volume / seek, double tap से -10 / +10 second, screen के लिए Lock button।"},
        {"Radio & Music+", "FREE",
            "Fully free live radio and music stations. Tap a station in the bottom strip to play it. Swipe left or right on the screen for the next / previous station; swipe up or down on the left half for brightness and on the right half for volume. In Settings: All Radio Stations, All Music Stations, Voice Search, Search Stations, Radio Theme and Speed.",
            "पूरी तरह free live radio और music stations। नीचे की strip में station पर tap करें, वो चलने लगेगा। Screen पर left या right swipe करें तो अगला / पिछला station; बाएँ हिस्से पर ऊपर-नीचे swipe से brightness और दाएँ हिस्से पर volume। Settings में: All Radio Stations, All Music Stations, Voice Search, Search Stations, Radio Theme और Speed।"},
        {"S.TV+", "FREE",
            "Free TV channels from public (GitHub) links. Double tap: channel strip; single tap: programme card with the guide and audio language.",
            "Public (GitHub) links से free TV channels। Double tap: channel strip; single tap: programme card, guide और audio language के साथ।"},
        {"Menu (Settings)", "HOW TO",
            "The square button in the bottom-left corner of every section opens this menu. It has Home, Switch Mode, Themes & Glass, Brightness & Volume, Playback speed, Login / Logout, Panel Transparency and About. The menu stays open until you press Close. Each section shows its own options here.",
            "हर section के नीचे-बाएँ कोने का square button यह menu खोलता है। इसमें Home, Switch Mode, Themes & Glass, Brightness & Volume, Playback speed, Login / Logout, Panel Transparency और About हैं। Menu तब तक खुला रहता है जब तक आप Close न दबाएँ। हर section अपने options यहीं दिखाता है।"},
    };

    /** Raised glass whose pink keeps sliding through rose, magenta and violet. */
    private static final class ShiftingPink extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float r, phase;
        private final long t0 = SystemClock.uptimeMillis();
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                invalidateSelf();
            }
        };

        ShiftingPink(float r, float phase) {
            this.r = r;
            this.phase = phase;
        }

        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float t = (SystemClock.uptimeMillis() - t0) / 1000f + phase;
            float h1 = 325f + 25f * (float) Math.sin(t * 0.7f), h2 = 275f + 30f * (float) Math.sin(t * 0.5f + 1.3f);
            int c1 = Color.HSVToColor(new float[] {(h1 + 360f) % 360f, 0.85f, 0.62f}), c2 = Color.HSVToColor(new float[] {(h2 + 360f) % 360f, 0.85f, 0.30f});
            RectF box = new RectF(b.left, b.top, b.right, b.bottom - h * 0.04f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(0x66000000);                                                     // depth under the card
            c.drawRoundRect(new RectF(b.left + 2, b.top + h * 0.05f, b.right, b.bottom), r, r, p);
            p.setColor(0xff000000);                                                     // fully solid: the text must read clearly
            p.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, new int[] {c1, c2, 0xff120a24}, new float[] {0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, r, r, p);
            p.setShader(new LinearGradient(0, box.top, 0, box.top + Math.min(h * 0.45f, r * 3f), 0x40ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(box.left + 3, box.top + 3, box.right - 3, box.top + Math.min(h * 0.45f, r * 3f)), r * 0.85f, r * 0.85f, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(0xccffffff);
            c.drawRoundRect(box, r, r, p);
            if (isVisible() && ClaudeLife.visible) {
                unscheduleSelf(tick);
                scheduleSelf(tick, SystemClock.uptimeMillis() + (ClaudeWeather.scrolling() ? 300 : 80));
            }
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (!visible) unscheduleSelf(tick);
            else if (restart) invalidateSelf();
            return changed;
        }

        @Override public void setAlpha(int a) {}

        @Override public void setColorFilter(ColorFilter cf) {}

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Both edges of every line straight (Android 8+). */
    private static void justify(TextView t) {
        if (android.os.Build.VERSION.SDK_INT >= 26) t.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD);
    }

    /** The whole guide, one card per section, to put at the top of About. */
    static LinearLayout build(Activity a, int shortPx, float fontScale) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(shortPx * 0.018f), gap = Math.round(shortPx * 0.010f);
        float rad = shortPx * 0.022f;

        TextView head = new TextView(a);
        head.setText("How to use S.TV+  ·  S.TV+ कैसे चलाएँ");
        head.setTextColor(0xffffffff);
        head.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        head.setTextSize(TypedValue.COMPLEX_UNIT_PX, shortPx * 0.024f * fontScale);
        head.setShadowLayer(4f, 0, 2f, 0xaa000000);
        head.setGravity(Gravity.CENTER);
        head.setPadding(pad, pad, pad, pad);
        head.setBackground(new ShiftingPink(rad, 0f));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.bottomMargin = gap;
        col.addView(head, hp);

        for (int i = 0; i < ITEMS.length; i++) {
            String[] it = ITEMS[i];
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, Math.round(pad * 1.3f));
            card.setBackground(new ShiftingPink(rad, i * 0.9f));

            LinearLayout top = new LinearLayout(a);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView t = new TextView(a);
            t.setText(it[0]);
            t.setTextColor(0xffffffff);
            t.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, shortPx * 0.021f * fontScale);
            t.setShadowLayer(3f, 0, 1f, 0xaa000000);
            top.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView tag = new TextView(a);
            boolean free = "FREE".equals(it[1]), how = "HOW TO".equals(it[1]);
            tag.setText(free ? "FREE" : how ? "GUIDE" : "SUBSCRIPTION");
            tag.setTextColor(0xffffffff);
            tag.setTypeface(Typeface.DEFAULT_BOLD);
            tag.setTextSize(TypedValue.COMPLEX_UNIT_PX, shortPx * 0.013f * fontScale);
            tag.setPadding(pad / 2, pad / 5, pad / 2, pad / 5);
            GradientDrawable tg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    free ? new int[] {0xff34d399, 0xff047857} : how ? new int[] {0xff60a5fa, 0xff1d4ed8} : new int[] {0xfffbbf24, 0xffb45309});
            tg.setCornerRadius(shortPx * 0.02f);
            tg.setStroke(2, 0xccffffff);
            tag.setBackground(tg);
            top.addView(tag);
            card.addView(top);

            ClaudeJustText en = new ClaudeJustText(a, it[2], shortPx * 0.016f * fontScale, 0xffffffff, true);      // justified to both edges
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
            ep.topMargin = gap;
            card.addView(en, ep);

            ClaudeJustText hi = new ClaudeJustText(a, it[3], shortPx * 0.016f * fontScale, 0xffffe9a8, true);
            hi.setLineSpacing(1.22f);                                              // a little more room for the Hindi matras
            LinearLayout.LayoutParams hip = new LinearLayout.LayoutParams(-1, -2);
            hip.topMargin = gap / 2;
            card.addView(hi, hip);

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.bottomMargin = gap;
            col.addView(card, cp);
        }
        return col;
    }
}
