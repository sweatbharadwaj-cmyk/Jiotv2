package com.jio.jioplay.jiotvplustwo;



import android.app.Activity;

import android.content.Context;

import android.content.SharedPreferences;

import android.graphics.Color;

import android.graphics.Rect;

import android.graphics.Typeface;

import android.graphics.drawable.GradientDrawable;

import android.util.DisplayMetrics;

import android.util.TypedValue;

import android.view.Gravity;

import android.view.MotionEvent;

import android.view.View;

import android.view.ViewConfiguration;

import android.view.ViewGroup;

import android.view.ViewParent;

import android.widget.FrameLayout;

import android.widget.HorizontalScrollView;

import android.widget.LinearLayout;

import android.widget.ScrollView;

import android.widget.SeekBar;

import android.widget.TextView;

import android.widget.Toast;



import java.util.ArrayList;

import java.util.Collections;

import java.util.List;

import java.util.Map;



/**

 * ClaudeSet - Modern 8D Frosted Glass Settings Drawer with 3D Glossy Dome Pills.

 * 

 * Ported from ALEAPP Forensics Suite (dome_buttons.py, ribbon_style.py, crystal.py):

 * - 50 Crystal & Jewel Glass Themes (16 Light Pastel, 22 Deep Jewel, 12 Vivid Gradients)

 * - 3D Glossy Dome Pills (ClaudeDomeDrawable) with specular highlights, white rim, drop shadow

 * - Full Screen Unified Themes (Updates Drawer Glass & App Wallpaper together)

 * - 3-Tier Global Channel Filter (Country -> Language -> Category)

 * - Adult Category Filtering (EXACT 146 Channels from Category 17 'FOR Adults')

 */

final class ClaudeSet {
    static boolean bypass;

    public static boolean redirect(Activity a) {
        if (bypass) {
            bypass = false;
            return false;
        }
        return false;
    }


    private ClaudeSet() {}



    // Subpage Navigation Constants

    private static final int MAIN = 0;

    private static final int PAGE_MODE = 1;

    private static final int PAGE_THEMES = 2;

    private static final int PAGE_FILTER = 3;

    private static final int PAGE_PLAYBACK = 4;

    private static final int PAGE_IPTV_SECTIONS = 5;

    private static final int PAGE_SERVERS = 6;

    private static final int PAGE_PARENT = 7;

    private static final int PAGE_ABOUT = 8;

    private static final int PAGE_RADIO_CATS = 9;

    private static final int PAGE_YT = 10;

    private static final int PAGE_JIO = 11;

    private static final int PAGE_SOTT = 12;

    private static final int PAGE_OFFLINE = 13;



    // Accordion state inside subpages (-1 none)

    private static int expandedSection = -1;

    private static int expandedAbout = -1;

    private static String themeFilter = "All"; // "All", "dark", "vivid", "light"

    static int pillColorIdx = 0; // 0 Theme, 1 Cyan, 2 Pink, 3 Emerald, 4 Amber, 5 Violet, 6 Ruby, 7 Blue

    static final String[] PILL_COLOR_NAMES;

    static final int[][] PILL_GRADIENTS;

    static {
        String[] baseN = {"Theme Dynamic", "Neon Cyan", "Electric Pink", "Emerald Neon", "Amber Gold", "Royal Violet", "Ruby Red", "Sapphire Blue"};
        int[][] baseG = {null, {0xff0284c7, 0xff0ea5e9}, {0xffe11d48, 0xfff43f5e}, {0xff059669, 0xff10b981}, {0xffd97706, 0xfff59e0b},
                {0xff7c3aed, 0xff8b5cf6}, {0xffb91c1c, 0xffef4444}, {0xff1d4ed8, 0xff3b82f6}};
        String[] hues = {"Crimson", "Scarlet", "Coral", "Tangerine", "Mango", "Saffron", "Gold", "Lemon", "Lime", "Chartreuse", "Mint", "Jade",
                "Emerald", "Teal", "Aqua", "Cyan", "Sky", "Azure", "Cobalt", "Royal", "Indigo", "Violet", "Purple", "Orchid", "Magenta",
                "Fuchsia", "Rose", "Blush", "Ruby", "Cherry"};
        String[] styles = {"Glow", "Duo", "Chrome", "Sunset"};
        java.util.List<String> n = new java.util.ArrayList<String>(java.util.Arrays.asList(baseN));
        java.util.List<int[]> g = new java.util.ArrayList<int[]>(java.util.Arrays.asList(baseG));
        for (int st = 0; st < styles.length; st++) {
            for (int i = 0; i < hues.length; i++) {
                float h = i * 12f;
                int c1, c2;
                if (st == 0) {            // glow: deep -> bright of the same colour
                    c1 = android.graphics.Color.HSVToColor(new float[] {h, 0.92f, 0.62f});
                    c2 = android.graphics.Color.HSVToColor(new float[] {(h + 14) % 360, 0.80f, 1f});
                } else if (st == 1) {     // duo: two neighbour colours
                    c1 = android.graphics.Color.HSVToColor(new float[] {h, 0.85f, 0.85f});
                    c2 = android.graphics.Color.HSVToColor(new float[] {(h + 55) % 360, 0.85f, 0.95f});
                } else if (st == 2) {     // chrome: light metallic tint
                    c1 = android.graphics.Color.HSVToColor(new float[] {h, 0.35f, 0.75f});
                    c2 = android.graphics.Color.HSVToColor(new float[] {h, 0.15f, 1f});
                } else {                  // sunset: colour -> its complement
                    c1 = android.graphics.Color.HSVToColor(new float[] {h, 0.9f, 0.85f});
                    c2 = android.graphics.Color.HSVToColor(new float[] {(h + 150) % 360, 0.75f, 0.95f});
                }
                n.add(hues[i] + " " + styles[st]);
                g.add(new int[] {c1, c2});
            }
        }
        PILL_COLOR_NAMES = n.toArray(new String[0]);
        PILL_GRADIENTS = g.toArray(new int[0][]);
    }



    static int getPillColorIdx(Context c) {

        try {

            return c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getInt("pill_color_idx", 0);

        } catch (Throwable ignore) {

            return 0;

        }

    }

    private static int activePillIdx(Context c) {
        if (c != null) {
            try {
                pillColorIdx = getPillColorIdx(c);
            } catch (Throwable ignore) {}
        }
        return pillColorIdx;
    }



    static void setPillColorIdx(Activity a, int idx) {

        pillColorIdx = idx;

        try {

            a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit().putInt("pill_color_idx", idx).apply();

        } catch (Throwable ignore) {}

        updatePanelBackground(a);

        render(a);

    }



    static void toggleAccordion(int sec) {

        expandedSection = (expandedSection == sec) ? -1 : sec;

    }



    static void bringToFront() {

        if (layer != null && layer.getParent() != null) {

            layer.bringToFront();

            if (layer.getContext() instanceof Activity) {

                syncDecorSiblings((Activity) layer.getContext());

                GlassSpec gs = activeGlass(layer.getContext());

                int op = drawerOpacity(layer.getContext());

                float f = op <= 2 ? 0f : Math.max(0f, Math.min(1f, op / 100f));

                applyBackdropBlur(gs, f);

            }

        }

    }



    // ----------------------------------------------------------------------------------------- GlassSpec

    static final class GlassSpec {

        final String name;

        final String kind;        // "glass", "light", "dark", "vivid"

        final int baseTint;       // 24-bit RGB

        final int accent;         // 32-bit ARGB

        final int cardBg;         // 32-bit ARGB

        final int cardStroke;     // 32-bit ARGB

        final int ink;            // 32-bit ARGB

        final int subInk;         // 32-bit ARGB

        final boolean isLight;

        final int[] gradientColors;

        final boolean isCrystal;



        GlassSpec(String name, String kind, int baseTint, int accent, int cardBg, int cardStroke, int ink, int subInk, boolean isLight, int[] gradientColors) {

            this(name, kind, baseTint, accent, cardBg, cardStroke, ink, subInk, isLight, gradientColors, "glass".equalsIgnoreCase(kind));

        }



        GlassSpec(String name, String kind, int baseTint, int accent, int cardBg, int cardStroke, int ink, int subInk, boolean isLight, int[] gradientColors, boolean isCrystal) {

            this.name = name;

            this.kind = kind;

            this.baseTint = baseTint;

            this.accent = accent;

            this.cardBg = cardBg;

            this.cardStroke = cardStroke;

            this.ink = ink;

            this.subInk = subInk;

            this.isLight = isLight;

            this.gradientColors = gradientColors;

            this.isCrystal = isCrystal;

        }

    }



    // ----------------------------------------------------------------------------------------- Crystal Mirror & 50+ Glass Themes

    static final GlassSpec[] GLASS_THEMES;

    private static final GlassSpec[] BASE_THEMES = {

        // Ultra-clear Crystal / Mirror Plate-Glass ("Sheeshe ke Glass") Presets (indices 0..8)
        new GlassSpec("Clear Mirror Glass", "glass", 0xe8f4ff, 0xff7dd3fc, 0x20ffffff, 0x99e0f2fe, 0xffffffff, 0xdde0f2fe, false, new int[]{0xff071326, 0xff0f2747, 0xff183862, 0xff08182e}, true),

        new GlassSpec("Diamond Sheesha Glass", "glass", 0xf8fafc, 0xffe2e8f0, 0x22ffffff, 0xb0ffffff, 0xffffffff, 0xdde2e8f0, false, new int[]{0xff0a1322, 0xff16243a, 0xff1e324e, 0xff08101c}, true),

        new GlassSpec("Crystal Aqua Mirror", "glass", 0xccfbf1, 0xff22d3ee, 0x2222d3ee, 0x9967e8f9, 0xffffffff, 0xddcffafe, false, new int[]{0xff041e2b, 0xff083344, 0xff0e4d60, 0xff041822}, true),

        new GlassSpec("Crystal Rose Mirror", "glass", 0xffe4e6, 0xfff472b6, 0x22f472b6, 0x99f9a8d4, 0xffffffff, 0xddfde8f3, false, new int[]{0xff240a1d, 0xff3d1131, 0xff521842, 0xff190614}, true),

        new GlassSpec("Crystal Emerald Mirror", "glass", 0xd1fae5, 0xff34d399, 0x2234d399, 0x996ee7b7, 0xffffffff, 0xddd1fae5, false, new int[]{0xff052019, 0xff0a382b, 0xff10523f, 0xff041712}, true),

        new GlassSpec("Obsidian Smoked Glass", "glass", 0x111827, 0xff94a3b8, 0x360f172a, 0x88cbd5e1, 0xffffffff, 0xddcbd5e1, false, new int[]{0xff080c14, 0xff111827, 0xff1e293b, 0xff05080e}, true),

        new GlassSpec("Crystal Sapphire Mirror", "glass", 0xdbeafe, 0xff60a5fa, 0x2260a5fa, 0x9993c5fd, 0xffffffff, 0xdddbeafe, false, new int[]{0xff071430, 0xff0f2759, 0xff173b82, 0xff050e24}, true),

        new GlassSpec("Crystal Amethyst Mirror", "glass", 0xf3e8ff, 0xffc084fc, 0x22c084fc, 0x99d8b4fe, 0xffffffff, 0xddf3e8ff, false, new int[]{0xff180a2e, 0xff2b1352, 0xff3d1b73, 0xff100620}, true),

        new GlassSpec("Crystal Amber Mirror", "glass", 0xfef3c7, 0xfffbbf24, 0x22fbbf24, 0x99fde68a, 0xffffffff, 0xddfef3c7, false, new int[]{0xff221606, 0xff38240b, 0xff4f3310, 0xff160e04}, true),

        new GlassSpec("Crystal Ice", "light", 0xeef0ff, 0xff7c83e8, 0x337c83e8, 0x557c83e8, 0xff0f172a, 0xbb334155, true, new int[]{0xfffbfcff, 0xffeef0ff, 0xfff6eeff, 0xffeafbff}),

        new GlassSpec("Pink Pastel", "light", 0xfbe3f1, 0xffe8508a, 0x33e8508a, 0x55e8508a, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff1f7, 0xfffbe3f1, 0xfff3e6ff, 0xffffe9f2}),

        new GlassSpec("Rose Quartz", "light", 0xfbe1e8, 0xffd9466f, 0x33d9466f, 0x55d9466f, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff4f6, 0xfffbe1e8, 0xffffe9ee, 0xfff7dde6}),

        new GlassSpec("Peach Cream", "light", 0xffe6d3, 0xffe8743b, 0x33e8743b, 0x55e8743b, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff6ee, 0xffffe6d3, 0xffffefe2, 0xffffe0cc}),

        new GlassSpec("Mint Fresh", "light", 0xddf7ec, 0xff16a37a, 0x3316a37a, 0x5516a37a, 0xff0f172a, 0xbb334155, true, new int[]{0xfff2fff9, 0xffddf7ec, 0xffecfff6, 0xffd6f5e7}),

        new GlassSpec("Lemon Chiffon", "light", 0xfff6cc, 0xffc99a06, 0x33c99a06, 0x55c99a06, 0xff0f172a, 0xbb334155, true, new int[]{0xfffffdf0, 0xfffff6cc, 0xfffffae0, 0xfffff1b8}),

        new GlassSpec("Lavender Dream", "light", 0xece2ff, 0xff8b5cf6, 0x338b5cf6, 0x558b5cf6, 0xff0f172a, 0xbb334155, true, new int[]{0xfff8f4ff, 0xffece2ff, 0xfff3ecff, 0xffe6daff}),

        new GlassSpec("Lilac Pearl", "light", 0xf1e6fa, 0xffa855f7, 0x33a855f7, 0x55a855f7, 0xff0f172a, 0xbb334155, true, new int[]{0xfffcf8ff, 0xfff1e6fa, 0xfffaf2ff, 0xffeedff8}),

        new GlassSpec("Cotton Candy", "light", 0xf3e8ff, 0xffd946ef, 0x33d946ef, 0x55d946ef, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff0fa, 0xfff3e8ff, 0xffffe6f4, 0xffefe4ff}),

        new GlassSpec("Sakura", "light", 0xffe4ec, 0xffe0457b, 0x33e0457b, 0x55e0457b, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff5f8, 0xffffe4ec, 0xfffff0f5, 0xfffcdde8}),

        new GlassSpec("Apricot", "light", 0xffe9d6, 0xffea580c, 0x33ea580c, 0x55ea580c, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff8f0, 0xffffe9d6, 0xfffff2e6, 0xffffe2c8}),

        new GlassSpec("Pistachio", "light", 0xe8f7d8, 0xff5b9a1e, 0x335b9a1e, 0x555b9a1e, 0xff0f172a, 0xbb334155, true, new int[]{0xfff8fff2, 0xffe8f7d8, 0xfff2ffe8, 0xffe0f2cc}),

        new GlassSpec("Champagne", "light", 0xf8eeda, 0xffb7862d, 0x33b7862d, 0x55b7862d, 0xff0f172a, 0xbb334155, true, new int[]{0xfffffcf5, 0xfff8eeda, 0xfffff7e8, 0xfff2e4c8}),

        new GlassSpec("Opal Holo", "light", 0xe9fbf6, 0xffc04fd6, 0x33c04fd6, 0x55c04fd6, 0xff0f172a, 0xbb334155, true, new int[]{0xfffbf6ff, 0xffe9fbf6, 0xfffff0f8, 0xfffff9e6}),

        new GlassSpec("Coral Light", "light", 0xffe1db, 0xffe5484d, 0x33e5484d, 0x55e5484d, 0xff0f172a, 0xbb334155, true, new int[]{0xfffff5f3, 0xffffe1db, 0xffffede9, 0xffffd9d1}),

        new GlassSpec("Orchid Light", "light", 0xf6e1fa, 0xffc026d3, 0x33c026d3, 0x55c026d3, 0xff0f172a, 0xbb334155, true, new int[]{0xfffef5ff, 0xfff6e1fa, 0xfffceeff, 0xfff1d9f7}),

        new GlassSpec("Black Glass", "dark", 0x0e0e12, 0xffff6b4a, 0x35101726, 0x40ff6b4a, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff1a1a20, 0xff0e0e12, 0xff16141c, 0xff0a0a0d}),

        new GlassSpec("Obsidian Gold", "dark", 0x0f0d08, 0xfff5c542, 0x35101726, 0x40f5c542, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff1c1810, 0xff0f0d08, 0xff1a160c, 0xff0b0906}),

        new GlassSpec("Emerald Crystal", "dark", 0x082119, 0xff34d399, 0x35101726, 0x4034d399, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff0f3326, 0xff082119, 0xff123d2c, 0xff061a12}),

        new GlassSpec("Royal Purple", "dark", 0x24093a, 0xffc084fc, 0x35101726, 0x40c084fc, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a1655, 0xff24093a, 0xff46196a, 0xff1a062b}),

        new GlassSpec("Dark Gold", "dark", 0x241a05, 0xfffacc15, 0x35101726, 0x40facc15, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a2c0c, 0xff241a05, 0xff463410, 0xff1a1203}),

        new GlassSpec("Wine Velvet", "dark", 0x260812, 0xfffb7185, 0x35101726, 0x40fb7185, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3d0f1e, 0xff260812, 0xff4a1426, 0xff1a050c}),

        new GlassSpec("Plum Night", "dark", 0x200924, 0xffe879f9, 0x35101726, 0x40e879f9, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff33123a, 0xff200924, 0xff3e1746, 0xff160618}),

        new GlassSpec("Forest Night", "dark", 0x0a1e10, 0xff86efac, 0x35101726, 0x4086efac, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff14301a, 0xff0a1e10, 0xff1a3a20, 0xff06140a}),

        new GlassSpec("Teal Abyss", "dark", 0x062020, 0xff2dd4bf, 0x35101726, 0x402dd4bf, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff0c3232, 0xff062020, 0xff103c3c, 0xff041616}),

        new GlassSpec("Chocolate", "dark", 0x24140c, 0xfff4a261, 0x35101726, 0x40f4a261, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a2216, 0xff24140c, 0xff46291b, 0xff180c06}),

        new GlassSpec("Graphite Rose", "dark", 0x18141a, 0xfff472b6, 0x35101726, 0x40f472b6, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff2a2428, 0xff18141a, 0xff322a30, 0xff100c10}),

        new GlassSpec("Midnight Magenta", "dark", 0x1c051c, 0xffff4fd8, 0x35101726, 0x40ff4fd8, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff2e0a2e, 0xff1c051c, 0xff3a0e38, 0xff120312}),

        new GlassSpec("Ruby Night", "dark", 0x24050c, 0xffff4d6d, 0x35101726, 0x40ff4d6d, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a0a14, 0xff24050c, 0xff460e1a, 0xff160308}),

        new GlassSpec("Amber Night", "dark", 0x241604, 0xffffb020, 0x35101726, 0x40ffb020, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a2608, 0xff241604, 0xff46300c, 0xff160c02}),

        new GlassSpec("Jade Night", "dark", 0x071c14, 0xff4ade80, 0x35101726, 0x404ade80, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff0e2e22, 0xff071c14, 0xff12382a, 0xff04120c}),

        new GlassSpec("Violet Night", "dark", 0x180a33, 0xffa78bfa, 0x35101726, 0x40a78bfa, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff2a1550, 0xff180a33, 0xff331a60, 0xff100622}),

        new GlassSpec("Copper Night", "dark", 0x241008, 0xfffb923c, 0x35101726, 0x40fb923c, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a1c10, 0xff241008, 0xff462414, 0xff160a04}),

        new GlassSpec("Olive Gold", "dark", 0x1a1c08, 0xffd9f99d, 0x35101726, 0x40d9f99d, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff2c2e10, 0xff1a1c08, 0xff363814, 0xff101204}),

        new GlassSpec("Carbon Red", "dark", 0x140a0c, 0xffef4444, 0x35101726, 0x40ef4444, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff221416, 0xff140a0c, 0xff2a181a, 0xff0c0506}),

        new GlassSpec("Onyx Lime", "dark", 0x0e1408, 0xffa3e635, 0x35101726, 0x40a3e635, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff1a2210, 0xff0e1408, 0xff202a14, 0xff080c04}),

        new GlassSpec("Charcoal Orange", "dark", 0x161210, 0xffff8a3d, 0x35101726, 0x40ff8a3d, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff26201c, 0xff161210, 0xff2e2622, 0xff0e0a08}),

        new GlassSpec("Mulberry", "dark", 0x24081e, 0xfff0abfc, 0x35101726, 0x40f0abfc, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a1030, 0xff24081e, 0xff46143a, 0xff160512}),

        new GlassSpec("Sunset Glow", "vivid", 0xb83a3a, 0xffffd166, 0x35101726, 0x40ffd166, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff7a1e3a, 0xffb83a3a, 0xffd9632a, 0xff5e1430}),

        new GlassSpec("Candy Pop", "vivid", 0xc2387e, 0xffffe0f5, 0x35101726, 0x40ffe0f5, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff8e2a7a, 0xffc2387e, 0xff7a2e9e, 0xff5a1a66}),

        new GlassSpec("Aurora Glass", "vivid", 0x3a2a78, 0xff7cffcb, 0x35101726, 0x407cffcb, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff0e4a3e, 0xff3a2a78, 0xff7a2e8e, 0xff0a3a30}),

        new GlassSpec("Tropical", "vivid", 0x2e8a3a, 0xffffe066, 0x35101726, 0x40ffe066, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff0e5e4e, 0xff2e8a3a, 0xffc26a1a, 0xff0a4a3a}),

        new GlassSpec("Berry Blast", "vivid", 0x9a1a5e, 0xffff9ad5, 0x35101726, 0x40ff9ad5, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff6e0e4a, 0xff9a1a5e, 0xff5e1a8a, 0xff40083a}),

        new GlassSpec("Mango Tango", "vivid", 0xc2620a, 0xffffe58a, 0x35101726, 0x40ffe58a, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff8a3a06, 0xffc2620a, 0xffa8300e, 0xff6a2804}),

        new GlassSpec("Flamingo", "vivid", 0xc24a6e, 0xffffd1e3, 0x35101726, 0x40ffd1e3, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff9a2a5a, 0xffc24a6e, 0xff8e2e7a, 0xff6a1a44}),

        new GlassSpec("Grape Soda", "vivid", 0x6e2aa8, 0xffe9d5ff, 0x35101726, 0x40e9d5ff, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff4a1a8a, 0xff6e2aa8, 0xff8e2e9e, 0xff2e0e5e}),

        new GlassSpec("Lime Splash", "vivid", 0x4a8a12, 0xfff0ff8a, 0x35101726, 0x40f0ff8a, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff2e5e0e, 0xff4a8a12, 0xff0e6e4a, 0xff1e4a08}),

        new GlassSpec("Cherry Cola", "vivid", 0x8a1420, 0xffffb3b3, 0x35101726, 0x40ffb3b3, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff5e0a14, 0xff8a1420, 0xff4a0a1e, 0xff3a050c}),

        new GlassSpec("Galaxy Pink", "vivid", 0x7a1e6e, 0xffff8ae2, 0x35101726, 0x40ff8ae2, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff3a0e4a, 0xff7a1e6e, 0xff4a1a7a, 0xff22062e}),

        new GlassSpec("Peacock", "vivid", 0x1e6e5e, 0xff7af5e0, 0x35101726, 0x407af5e0, 0xffffffff, 0xbb94a3b8, false, new int[]{0xff0e4a4a, 0xff1e6e5e, 0xff5a2a8a, 0xff08302e}),

    };

    static {
        String[] hn = {"Rose", "Coral", "Amber", "Sun", "Citrus", "Lime", "Mint", "Jade", "Lagoon", "Aqua", "Sky", "Azure", "Cobalt",
                "Indigo", "Iris", "Violet", "Orchid", "Fuchsia", "Berry", "Ruby", "Peach", "Honey", "Fern", "Ocean", "Lilac", "Pearl",
                "Opal", "Topaz", "Garnet", "Sapphire"};
        java.util.List<GlassSpec> all = new java.util.ArrayList<GlassSpec>(java.util.Arrays.asList(BASE_THEMES));
        for (int i = 0; i < hn.length; i++) {         // crystal light: pale glass with a soft two-colour gradient
            float h = i * 12f;
            int acc = android.graphics.Color.HSVToColor(new float[] {h, 0.75f, 0.85f});
            int base = android.graphics.Color.HSVToColor(new float[] {h, 0.10f, 1f});
            int g1 = android.graphics.Color.HSVToColor(new float[] {h, 0.06f, 1f}), g2 = android.graphics.Color.HSVToColor(new float[] {(h + 40) % 360, 0.14f, 1f});
            int g3 = android.graphics.Color.HSVToColor(new float[] {(h + 300) % 360, 0.10f, 1f});
            all.add(new GlassSpec("Crystal " + hn[i], "light", base & 0xffffff, acc, 0x33000000 | (acc & 0xffffff), 0x55000000 | (acc & 0xffffff),
                    0xff0f172a, 0xbb334155, true, new int[] {g1, base, g2, g3}));
        }
        for (int i = 0; i < hn.length; i++) {         // neon gradient: deep two-colour gradient with a bright accent
            float h = i * 12f;
            int acc = android.graphics.Color.HSVToColor(new float[] {(h + 30) % 360, 0.55f, 1f});
            int g1 = android.graphics.Color.HSVToColor(new float[] {h, 0.85f, 0.42f}), g2 = android.graphics.Color.HSVToColor(new float[] {(h + 60) % 360, 0.85f, 0.30f});
            int g3 = android.graphics.Color.HSVToColor(new float[] {(h + 120) % 360, 0.80f, 0.36f}), g4 = android.graphics.Color.HSVToColor(new float[] {h, 0.9f, 0.18f});
            all.add(new GlassSpec(hn[i] + " Neon Gradient", "vivid", g1 & 0xffffff, acc, 0x35101726, 0x40000000 | (acc & 0xffffff),
                    0xffffffff, 0xbb94a3b8, false, new int[] {g1, g2, g3, g4}));
        }
        // Keep Clear Mirror Glass at index 0 + all Crystal/Mirror, Jewel, Vivid, and Pastel presets (110+ themes)
        java.util.LinkedHashMap<String, GlassSpec> dedup = new java.util.LinkedHashMap<String, GlassSpec>();
        for (GlassSpec g : all) {
            if (g != null && g.name != null && !dedup.containsKey(g.name)) {
                dedup.put(g.name, g);
            }
        }
        GLASS_THEMES = dedup.values().toArray(new GlassSpec[0]);
    }



    static int kindCount(String kind) {
        int n = 0;
        for (GlassSpec g : GLASS_THEMES) if (g.kind.equalsIgnoreCase(kind)) n++;
        return n;
    }

    static int glassTheme = -1;



    static int glassIdx(Context c) {

        if (glassTheme < 0 && c != null) {

            try {

                glassTheme = c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getInt("glass_theme3", 0); // Default 0: Clear Mirror Glass

            } catch (Throwable ignore) {

                glassTheme = 0;

            }

        }

        if (glassTheme < 0 || glassTheme >= GLASS_THEMES.length) glassTheme = 0;

        return glassTheme;

    }



    static GlassSpec activeGlass(Context c) {

        GlassSpec gs = GLASS_THEMES[glassIdx(c)];
        activeThemeCache = gs;
        return gs;

    }



    static void setGlassTheme(Activity a, int idx) {

        if (idx < 0 || idx >= GLASS_THEMES.length) return;

        glassTheme = idx;
        activeThemeCache = GLASS_THEMES[idx];

        try {

            a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit()
                    .putInt("glass_theme3", idx)
                    .putInt("home_grad2", -1)
                    .apply();

        } catch (Throwable ignore) {}

        updatePanelBackground(a);

        try {
            if (ClaudeHome.showing()) {
                ClaudeHome.show(a);
                keepModalOnTopAndLocked(a);
            } else {
                ClaudeHome.applyBg(a);
            }
        } catch (Throwable ignore) {}

        ClaudeMode.refreshTheme(a);

        try { ClaudeJioPad.refreshTheme(a); } catch (Throwable ignore) {}

        for (int bi = 0; bi < blurredTargets.size(); bi++) {
            try { blurredTargets.get(bi).invalidate(); } catch (Throwable ignore) {}
        }

        render(a);

        if (showing()) {
            keepModalOnTopAndLocked(a);
            bringToFront();
        }

    }



    static int themeIdx(Context c) {

        return glassIdx(c);

    }



    static int accent(int idx) {

        if (idx >= 0 && idx < GLASS_THEMES.length) return GLASS_THEMES[idx].accent;

        return 0xff00d2ff;

    }



    static GradientDrawable bgFor(Context c) {

        GlassSpec gs = activeGlass(c);

        if (gs != null && gs.gradientColors != null && gs.gradientColors.length >= 2) {

            return new GradientDrawable(GradientDrawable.Orientation.TL_BR, gs.gradientColors);

        }

        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff1a1a20, 0xff0e0e12, 0xff16141c});

    }



    interface SliderCb {
        void changed(int v);
    }

    /** One slider row: title, clickable % badge/header (cycles 0->25->50->75->100->0), and SeekBar (Touch + D-Pad). */
    private static void sliderRow(final Activity a, LinearLayout g, String title, final int max, int prog, final SliderCb cb) {
        final GlassSpec gs = activeGlass(a);
        final int pc = getPillColorIdx(a);
        final int acc = themeAccentAt(gs, pc, 0);
        int[] badgeCols = themePillColors(gs, pc, 1, true);
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(0.004f), px(0.004f), px(0.004f), px(0.004f));
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(0xffffffff);
        t.setTypeface(menuFont(false));
        t.setShadowLayer(5f, 0f, 1.5f, 0xeb000000);
        sz(t, T_CHIP);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView val = new TextView(a);
        val.setText(prog + "%");
        val.setTextColor(0xffffffff);
        val.setTypeface(menuFont(true));
        val.setShadowLayer(4f, 0f, 1f, 0xe8000000);
        val.setPadding(px(0.012f), px(0.003f), px(0.012f), px(0.003f));
        setPillBg(val, badgeCols[0], badgeCols[1], true, px(0.014f));
        sz(val, T_VALUE);
        head.addView(val);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = px(0.006f);
        g.addView(head, hp);
        final SeekBar bar = new SeekBar(a);
        bar.setMax(max);
        bar.setProgress(prog);
        bar.setKeyProgressIncrement(5);
        final int thumbSz = Math.max(18, px(0.019f));
        final int trackH = Math.max(4, px(0.005f));
        int padH = thumbSz / 2 + px(0.006f);
        bar.setPadding(padH, px(0.006f), padH, px(0.006f));
        bar.setFocusable(true);
        bar.setFocusableInTouchMode(false);
        bar.setSplitTrack(false);
        bar.setBackground(null);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            bar.setMinHeight(Math.max(px(0.030f), thumbSz + px(0.008f)));
        }

        GradientDrawable groove = new GradientDrawable();
        groove.setColor(gs.isCrystal ? 0x42ffffff : 0x38ffffff);
        groove.setCornerRadius(trackH);
        groove.setStroke(1, (0x44 << 24) | (acc & 0x00ffffff));

        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {acc, ClaudeDomeDrawable.lighter(acc, 1.32f)});
        fill.setCornerRadius(trackH);
        android.graphics.drawable.ClipDrawable fillClip = new android.graphics.drawable.ClipDrawable(
                fill, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);

        android.graphics.drawable.LayerDrawable trackLd = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {groove, fillClip});
        trackLd.setId(0, android.R.id.background);
        trackLd.setId(1, android.R.id.progress);
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            for (int li = 0; li < 2; li++) {
                trackLd.setLayerGravity(li, Gravity.CENTER_VERTICAL);
                trackLd.setLayerHeight(li, trackH);
            }
        }
        bar.setProgressDrawable(trackLd);
        bar.setThumb(makeSliderThumb(acc, thumbSz, false));
        bar.setThumbOffset(thumbSz / 2);
        View.OnClickListener cycleClick = new View.OnClickListener() {
            @Override public void onClick(View v) {
                int cur = bar.getProgress();
                int pct = max > 0 ? Math.round(cur * 100f / max) : cur;
                int nextPct = pct < 25 ? 25 : (pct < 50 ? 50 : (pct < 75 ? 75 : (pct < 100 ? 100 : 0)));
                int nextVal = max == 100 ? nextPct : Math.round(nextPct * max / 100f);
                bar.setProgress(nextVal);
                val.setText(nextVal + "%");
                cb.changed(nextVal);
            }
        };
        head.setClickable(true);
        head.setOnClickListener(cycleClick);
        val.setClickable(true);
        val.setOnClickListener(cycleClick);
        if (ClaudeTv.is(a)) {
            head.setTag("nofocus");
            val.setTag("nofocus");
        }
        bar.setTag(0x7f0b0050, cycleClick);
        bar.setTag(0x7f0b0051, cb);
        bar.setTag(0x7f0b0052, val);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText(p + "%");
                if (user) cb.changed(p);
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}

            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        final int accentCol = acc;
        final GradientDrawable focusFg;
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            int ringCol = ClaudeGloss.mix(acc, 0xffffffff, 0.35f) | 0xff000000;
            focusFg = new GradientDrawable();
            focusFg.setCornerRadius(px(0.014f));
            focusFg.setStroke(Math.max(3, px(0.0026f)), ringCol);
            focusFg.setColor((0x1a << 24) | (ringCol & 0x00ffffff));
            focusFg.setAlpha(0);
            bar.setForeground(focusFg);
        } else {
            focusFg = null;
        }
        bar.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) {
                bar.setThumb(makeSliderThumb(accentCol, thumbSz, has));
                if (focusFg != null) {
                    focusFg.setAlpha(has ? 255 : 0);
                    v.invalidate();
                }
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.bottomMargin = px(0.008f);
        g.addView(bar, bp);
    }

    private static GradientDrawable makeSliderThumb(int accent, int thumbSz, boolean focused) {
        GradientDrawable kn = new GradientDrawable();
        kn.setShape(GradientDrawable.OVAL);
        kn.setSize(thumbSz, thumbSz);
        kn.setColor(focused ? ClaudeDomeDrawable.lighter(accent, 1.15f) : accent);
        kn.setStroke(Math.max(4, px(0.004f)), 0xffffffff);
        return kn;
    }

    /** Brightness of the whole app window (5-100%), remembered. */
    static void setAppBrightness(Activity a, int pct) {
        try {
            android.view.WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            lp.screenBrightness = Math.max(0.05f, Math.min(1f, pct / 100f));
            a.getWindow().setAttributes(lp);
            a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit().putInt("app_bright", pct).apply();
        } catch (Throwable ignore) {
        }
    }

    static void applySavedBrightness(Activity a) {
        try {
            int b = a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getInt("app_bright", -1);
            if (b >= 5) setAppBrightness(a, b);
        } catch (Throwable ignore) {
        }
    }

    static int drawerOpacity(Context c) {

        try {

            return Math.max(0, Math.min(100, c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getInt("drawer_opacity4", 36)));

        } catch (Throwable ignore) {

            return 36;

        }

    }



    static void setDrawerOpacity(Activity a, int op) {
        try {
            a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit().putInt("drawer_opacity4", op).apply();
        } catch (Throwable ignore) {}
        lastOpFrac = op <= 2 ? 0f : Math.max(0f, Math.min(1f, op / 100f));
        updatePanelBackground(a);
    }



    // ----------------------------------------------------------------------------------------- State & UI

    private static ModalLayer layer;

    private static ModalPanelFrame panel;

    private static LinearLayout navBox;

    private static View rightDivider;

    private static ScrollView sv;

    static LinearLayout body;

    private static TextView titleV;

    private static TextView secBadgeV, ramChipV, spdChipV;

    private static void noFocusBox(View v) {
        if (v == null) return;
        v.setFocusable(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) v.setDefaultFocusHighlightEnabled(false);
        if (v instanceof ViewGroup) ((ViewGroup) v).setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    private static TextView backV, closeV;

    private static int shortPx = 1080;

    private static final List<Integer> stack = new ArrayList<Integer>();

    private static String pinBuf = "";
    private static int pinAction = 0; // 0 auto/set/unlock, 1 verify-disable, 2 new-pin(after verify), 3 verify-for-change, 4 verify-for-reset
    private static boolean pinVerifiedForChange = false;
    private static final int RAIL_CONTROLS = 0, RAIL_MODE = 1, RAIL_IPTV = 2, RAIL_FILTERS = 3, RAIL_PLAYBACK = 4, RAIL_PARENTAL = 5, RAIL_THEMES = 6, RAIL_ABOUT = 7;

    // ---- per-section Settings: every section (IPTV, Jio TV, YT TV, S.OTT ...) shows only its own items
    /** Section the drawer was opened from; set by ClaudeCornerGear. "" = work it out from what is on screen. */
    static String section = "";

    /** Rows a section adds at the top of its Settings (e.g. S.OTT's apps, Offline Music's songs). */
    interface Extra {
        String title();

        void build(Activity a, LinearLayout g);
    }

    private static final java.util.Map<String, Extra> EXTRAS = new java.util.HashMap<String, Extra>();

    static void register(String sec, Extra e) {
        EXTRAS.put(sec, e);
    }

    /** IPTV, JIO, YT, OTT, SMUSIC, OFFMUSIC, OFFVIDEO, RADIO, STV, CINEMA or HOME. */
    /** The Jio TV account is signed in while its saved session exists (Logout clears it). */
    static boolean jioLoggedIn(Activity a) {
        try {
            if (a != null) {
                if (!a.getSharedPreferences("sso_login_data", android.content.Context.MODE_PRIVATE).getAll().isEmpty()) return true;
                android.content.SharedPreferences jp = a.getSharedPreferences("jiotv_plus_prefs", android.content.Context.MODE_PRIVATE);
                String at = jp.getString("access_token", null);
                String sso = jp.getString("sso_token", null);
                if ((at != null && !at.trim().isEmpty()) || (sso != null && !sso.trim().isEmpty())) return true;
            }
            // 2026-11-28: the sso file can be empty while JioTV is signed in and playing; ask JioTV itself
            return ClaudeX.getU5Safe() != null && ClaudeX.jioSignedIn();
        } catch (Throwable t) {
            return false;
        }
    }

    static String curSection() {
        if (section != null && !section.isEmpty()) return section;
        int m = ClaudeMode.cur;
        if (m == 11) return "OTT";
        if (m == 12) return "SMUSIC";
        if (m == 5) return "IPTV";
        if (m == 0) return "JIO";
        if (m == 1 || m == 2) return "RADIO";
        if (m == 3 || m == 4) return "STV";
        if (m == 8) return "CINEMA";
        if (m == 9) return "OFFMUSIC";
        if (m == 10) return "OFFVIDEO";
        if (ClaudeYt.showing()) return "YT";
        if (ClaudeHome.showing()) return "HOME";
        return "";
    }

    static boolean showing() {

        return layer != null && layer.getParent() != null;

    }



    private static final int TAG_RADIUS = 0x7f0b0053;
    private static final int TAG_PILL_SPEC = 0x7f0b0054;
    private static float lastOpFrac = 0.36f;
    private static int switchCounter = 0;
    private static GlassSpec activeThemeCache;

    private static final int[][] CLEAR_MIRROR_GEMS = {
        {0xff0284c7, 0xff38bdf8}, // Ice Sapphire
        {0xff0891b2, 0xff22d3ee}, // Aqua Cyan
        {0xff7c3aed, 0xffa855f7}, // Amethyst Violet
        {0xff059669, 0xff34d399}, // Emerald Mint
        {0xff2563eb, 0xff60a5fa}, // Cobalt Blue
        {0xffdb2777, 0xfff472b6}  // Rose Crystal
    };

    private static boolean isClearDiamondTheme(GlassSpec gs) {
        return gs != null && gs.isCrystal && !isDarkCrystal(gs)
                && ("Clear Mirror Glass".equals(gs.name) || "Diamond Sheesha Glass".equals(gs.name));
    }

    private static int ensureSaturated(int argb, float minSat, float minVal, float maxVal, float hueDeltaDeg) {
        int a = (argb >>> 24) & 0xff;
        float[] hsv = new float[3];
        Color.colorToHSV(argb | 0xff000000, hsv);
        hsv[0] = (hsv[0] + hueDeltaDeg + 360f) % 360f;
        if (hsv[1] > 0.06f) hsv[1] = Math.max(minSat, Math.min(0.95f, hsv[1]));
        hsv[2] = Math.max(minVal, Math.min(maxVal, hsv[2]));
        return (a << 24) | (Color.HSVToColor(hsv) & 0x00ffffff);
    }

    private static GlassSpec curTheme() {
        return activeThemeCache != null ? activeThemeCache : GLASS_THEMES[Math.max(0, Math.min(GLASS_THEMES.length - 1, glassTheme >= 0 ? glassTheme : 0))];
    }

    private static boolean isDarkCrystal(GlassSpec gs) {
        if (gs == null || !gs.isCrystal) return false;
        float[] hsv = new float[3];
        Color.colorToHSV(0xff000000 | gs.baseTint, hsv);
        return hsv[2] < 0.35f;
    }

    private static int shiftColor(int argb, float valScale) {
        int a = (argb >>> 24) & 0xff;
        float[] hsv = new float[3];
        Color.colorToHSV(argb | 0xff000000, hsv);
        hsv[2] = Math.max(0.06f, Math.min(1f, hsv[2] * valScale));
        return (a << 24) | (Color.HSVToColor(hsv) & 0x00ffffff);
    }

    private static String shortThemeLabel(GlassSpec spec) {
        if (spec == null || spec.name == null) return "Glass";
        String[] parts = spec.name.trim().split("\\s+");
        if (parts.length >= 2 && "Crystal".equalsIgnoreCase(parts[0]) && !"Ice".equalsIgnoreCase(parts[1])) {
            return parts[1];
        }
        return parts[0];
    }

    private static int themeAccentAt(GlassSpec gs, int pc, int slot) {
        int s = Math.abs(slot);
        if (pc > 0 && pc < PILL_GRADIENTS.length && PILL_GRADIENTS[pc] != null) {
            int[] pg = PILL_GRADIENTS[pc];
            return ClaudeGloss.mix(pg[0] | 0xff000000, pg[1] | 0xff000000, (s % 4) * 0.22f) | 0xff000000;
        }
        if (gs == null) return 0xff38bdf8;
        if ("Clear Mirror Glass".equals(gs.name)) {
            return CLEAR_MIRROR_GEMS[s % CLEAR_MIRROR_GEMS.length][1];
        }
        if ("Diamond Sheesha Glass".equals(gs.name)) {
            return (s % 2 == 0) ? 0xffe0f2fe : 0xffbae6fd;
        }
        int acc = gs.accent | 0xff000000;
        float[] hueOffsets = new float[] {0f, 8f, -8f, 12f, -12f};
        float dh = hueOffsets[s % hueOffsets.length];
        if (gs.isCrystal) {
            return isDarkCrystal(gs)
                    ? ensureSaturated(acc, 0.25f, 0.56f, 0.88f, dh * 0.5f)
                    : ensureSaturated(acc, 0.72f, 0.68f, 0.96f, dh * 0.7f);
        }
        return ensureSaturated(acc, 0.62f, 0.52f, 0.96f, dh);
    }

    private static int themeOrbColor(GlassSpec gs, int pc, int hintColor, int slot) {
        int ta = themeAccentAt(gs, pc, slot);
        if (hintColor == 0) return ta;
        if (pc > 0) return ClaudeGloss.mix(ta, hintColor | 0xff000000, 0.16f) | 0xff000000;
        if ("Clear Mirror Glass".equals(gs != null ? gs.name : "")) {
            return ClaudeGloss.mix(ta, hintColor | 0xff000000, 0.22f) | 0xff000000;
        }
        if ("Diamond Sheesha Glass".equals(gs != null ? gs.name : "")) {
            return ClaudeGloss.mix(0xffbae6fd, hintColor | 0xff000000, 0.14f) | 0xff000000;
        }
        return ClaudeGloss.mix(ta, hintColor | 0xff000000, 0.18f) | 0xff000000;
    }

    private static int[] themePillColors(GlassSpec gs, int pc, int slot, boolean selected) {
        int s = Math.abs(slot);
        float[] valSteps = new float[] {1.00f, 0.92f, 1.06f, 0.88f, 0.96f};
        float[] hueSteps = new float[] {0f, -10f, 9f, -5f, 12f};
        float lumVar = valSteps[s % valSteps.length];
        float dHue = hueSteps[s % hueSteps.length];
        if (pc > 0 && pc < PILL_GRADIENTS.length && PILL_GRADIENTS[pc] != null) {
            boolean crystal = gs != null && gs.isCrystal && !isDarkCrystal(gs);
            int g1 = ensureSaturated(shiftColor(PILL_GRADIENTS[pc][0] | 0xff000000, lumVar), 0.68f, 0.44f, 0.95f, dHue * 0.5f);
            int g2 = ensureSaturated(shiftColor(PILL_GRADIENTS[pc][1] | 0xff000000, lumVar * 0.92f), 0.68f, 0.34f, 0.90f, dHue * 0.5f);
            int a1 = crystal ? (selected ? 0xD6 : 0xB0) : (selected ? 0xEE : 0xC6);
            int a2 = crystal ? (selected ? 0xC4 : 0x9E) : (selected ? 0xDE : 0xB4);
            return new int[] {(a1 << 24) | (g1 & 0x00ffffff), (a2 << 24) | (g2 & 0x00ffffff)};
        }
        if (gs == null) gs = curTheme();
        if (gs.isCrystal) {
            if ("Clear Mirror Glass".equals(gs.name)) {
                int[] gem = CLEAR_MIRROR_GEMS[s % CLEAR_MIRROR_GEMS.length];
                int c1 = ensureSaturated(shiftColor(gem[0], lumVar), 0.72f, selected ? 0.56f : 0.48f, 0.94f, dHue * 0.4f);
                int c2 = ensureSaturated(shiftColor(gem[1], lumVar * 0.95f), 0.72f, selected ? 0.68f : 0.56f, 0.98f, dHue * 0.4f);
                int a1 = selected ? 0xE2 : 0xB2;
                int a2 = selected ? 0xCE : 0x9E;
                return new int[] {(a1 << 24) | (c1 & 0x00ffffff), (a2 << 24) | (c2 & 0x00ffffff)};
            }
            if ("Diamond Sheesha Glass".equals(gs.name)) {
                int c1 = selected ? 0xffe0f2fe : ((s % 2 == 0) ? 0xffe0f2fe : 0xffdbeafe);
                int c2 = selected ? 0xffffffff : ((s % 2 == 0) ? 0xfff8fafc : 0xfff1f5f9);
                int a1 = selected ? 0xA8 : 0x76;
                int a2 = selected ? 0x8C : 0x58;
                return new int[] {(a1 << 24) | (c1 & 0x00ffffff), (a2 << 24) | (c2 & 0x00ffffff)};
            }
            if (isDarkCrystal(gs)) {
                int acc = gs.accent | 0xff000000;
                int s1 = shiftColor(ClaudeGloss.mix(0xff1e293b, acc, selected ? 0.40f : 0.20f), lumVar);
                int s2 = shiftColor(ClaudeGloss.mix(0xff0b111e, acc, selected ? 0.30f : 0.14f), lumVar * 0.92f);
                int a1 = selected ? 0xDC : 0xAE;
                int a2 = selected ? 0xCA : 0x98;
                return new int[] {(a1 << 24) | (s1 & 0x00ffffff), (a2 << 24) | (s2 & 0x00ffffff)};
            }
            // Colored Crystal Mirror themes (Aqua, Rose, Emerald, Sapphire, Amethyst, Amber)
            int acc = ensureSaturated(gs.accent | 0xff000000, 0.72f, 0.56f, 0.95f, dHue * 0.65f);
            int p1 = ensureSaturated(ClaudeDomeDrawable.darker(acc, selected ? 0.88f : 0.72f), 0.74f, 0.46f, 0.92f, 0f);
            int p2 = ensureSaturated(ClaudeDomeDrawable.lighter(acc, selected ? 1.18f : 1.02f), 0.72f, 0.54f, 0.96f, 0f);
            int a1 = selected ? 0xEE : 0xC2;
            int a2 = selected ? 0xDC : 0xAC;
            return new int[] {(a1 << 24) | (p1 & 0x00ffffff), (a2 << 24) | (p2 & 0x00ffffff)};
        }

        // Jewel Dark, Vivid & Light Pastel Crystal themes: tight hue harmony & lush non-muddy depth
        int acc = gs.accent | 0xff000000;
        int[] gc = gs.gradientColors;
        int gA = (gc != null && gc.length > 0) ? (gc[s % gc.length] | 0xff000000) : acc;
        int gB = (gc != null && gc.length > 1) ? (gc[(s + 1) % gc.length] | 0xff000000) : acc;
        if (gs.isLight) {
            int p1 = ensureSaturated(shiftColor(ClaudeGloss.mix(acc, gA, selected ? 0.12f : 0.22f), lumVar), 0.58f, 0.46f, 0.84f, dHue);
            int p2 = ensureSaturated(shiftColor(ClaudeDomeDrawable.darker(acc, selected ? 0.84f : 0.68f), lumVar), 0.62f, 0.36f, 0.74f, dHue);
            int a1 = selected ? 0xEA : 0xC4;
            int a2 = selected ? 0xDA : 0xB2;
            return new int[] {(a1 << 24) | (p1 & 0x00ffffff), (a2 << 24) | (p2 & 0x00ffffff)};
        }
        float[] gHsv = new float[3];
        Color.colorToHSV(gA, gHsv);
        int baseHueColor = (gHsv[1] < 0.24f && gHsv[2] < 0.26f)
                ? ClaudeGloss.mix(gA, acc, selected ? 0.55f : 0.34f)
                : ensureSaturated(ClaudeGloss.mix(acc, gA, selected ? 0.26f : 0.44f), 0.65f, selected ? 0.52f : 0.42f, 0.88f, dHue);
        int secondHueColor = (gHsv[1] < 0.24f && gHsv[2] < 0.26f)
                ? ClaudeGloss.mix(gB, acc, selected ? 0.42f : 0.22f)
                : ensureSaturated(ClaudeGloss.mix(acc, gB, selected ? 0.18f : 0.38f), 0.68f, selected ? 0.44f : 0.34f, 0.82f, dHue * 0.8f);
        int p1 = shiftColor(baseHueColor, lumVar);
        int p2 = shiftColor(secondHueColor, lumVar * 0.94f);
        int a1 = selected ? 0xEE : 0xCA;
        int a2 = selected ? 0xE0 : 0xBA;
        return new int[] {(a1 << 24) | (p1 & 0x00ffffff), (a2 << 24) | (p2 & 0x00ffffff)};
    }

    private static int[] themeGroupColors(GlassSpec gs, int pc, int hintAccent, float f, boolean isBento) {
        if (f <= 0.02f) return null;
        if (gs == null) gs = curTheme();
        boolean hasPc = pc > 0 && pc < PILL_GRADIENTS.length && PILL_GRADIENTS[pc] != null;
        if (!hasPc && isClearDiamondTheme(gs)) {
            float cf = 0.28f + 0.72f * f;
            int a1 = Math.round((isBento ? 0x26 : 0x1A) * cf);
            int a2 = Math.round((isBento ? 0x1A : 0x10) * cf);
            return new int[] {(a1 << 24) | 0xf8fafc, (a2 << 24) | 0xe0f2fe};
        }
        int acc = hasPc
                ? (PILL_GRADIENTS[pc][0] | 0xff000000)
                : ensureSaturated(gs.accent | 0xff000000, 0.68f, 0.52f, 0.96f, 0f);
        if (gs.isCrystal) {
            float cf = 0.30f + 0.70f * f;
            if (isDarkCrystal(gs)) {
                int a1 = Math.round((isBento ? 0x5E : 0x42) * cf);
                int a2 = Math.round((isBento ? 0x48 : 0x2E) * cf);
                int c1 = (a1 << 24) | (ClaudeGloss.mix(0xff0f172a, acc, 0.22f) & 0x00ffffff);
                int c2 = (a2 << 24) | (ClaudeGloss.mix(0xff060a12, acc, 0.14f) & 0x00ffffff);
                return new int[] {c1, c2};
            }
            int a1 = Math.round((isBento ? 0x3A : 0x26) * cf);
            int a2 = Math.round((isBento ? 0x28 : 0x18) * cf);
            int satBody = ensureSaturated(acc, 0.75f, 0.54f, 0.90f, 0f);
            int c1 = (a1 << 24) | (satBody & 0x00ffffff);
            int c2 = (a2 << 24) | (ClaudeGloss.mix(satBody, 0xffffffff, 0.24f) & 0x00ffffff);
            return new int[] {c1, c2};
        }
        int g0 = (gs.gradientColors != null && gs.gradientColors.length > 0) ? (gs.gradientColors[0] | 0xff000000) : acc;
        int g1 = (gs.gradientColors != null && gs.gradientColors.length > 1) ? (gs.gradientColors[1] | 0xff000000) : acc;
        int deep = gs.isLight
                ? ensureSaturated(ClaudeDomeDrawable.darker(acc, 0.58f), 0.54f, 0.28f, 0.52f, 0f)
                : ensureSaturated(ClaudeGloss.mix(g0, acc, 0.28f), 0.45f, 0.22f, 0.52f, 0f);
        int deep2 = gs.isLight
                ? ensureSaturated(ClaudeDomeDrawable.darker(acc, 0.46f), 0.54f, 0.22f, 0.44f, 0f)
                : ensureSaturated(ClaudeGloss.mix(g1, acc, 0.20f), 0.45f, 0.18f, 0.46f, 0f);
        int a1 = Math.round((isBento ? 0x76 : 0x52) * f);
        int a2 = Math.round((isBento ? 0x5E : 0x40) * f);
        return new int[] {(a1 << 24) | (deep & 0x00ffffff), (a2 << 24) | (deep2 & 0x00ffffff)};
    }

    private static void setPillBg(View v, int c1, int c2, boolean selected, float rad) {
        if (v == null) return;
        float cr = rad > 0f ? rad : px(0.026f);
        v.setTag(TAG_RADIUS, Float.valueOf(cr));
        v.setTag(TAG_PILL_SPEC, new int[] {c1, c2, selected ? 1 : 0, Math.round(cr * 100f)});
        v.setBackground(menuPillBg(c1, c2, selected, rad));
    }

    private static int scaleAlpha(int argb, float frac, boolean isCrystal, boolean selected) {
        if (frac <= 0.02f) {
            return selected ? ((0x44 << 24) | (argb & 0x00ffffff)) : 0x00000000;
        }
        int a = (argb >>> 24) & 0xff;
        if (a == 0) a = 0xB0;
        float baseK = isCrystal
                ? (selected ? 0.88f : 0.78f)
                : (selected ? 0.88f : 0.74f);
        float k;
        if (frac <= 0.34f) {
            float t = Math.max(0f, (frac - 0.02f) / 0.32f);
            k = 0.14f + (baseK - 0.14f) * t;
        } else {
            float t = Math.min(1f, (frac - 0.34f) / 0.66f);
            k = baseK + (1f - baseK) * t;
        }
        int floor = selected ? (isCrystal ? 0x42 : 0x58) : (isCrystal ? 0x16 : 0x1E);
        int na = Math.max(floor, Math.min(255, Math.round(a * k)));
        return (na << 24) | (argb & 0x00ffffff);
    }

    private static android.graphics.drawable.Drawable menuPillBg(int c1, int c2, final boolean selected, float rad) {
        final float cr = rad > 0f ? rad : px(0.026f);
        float f = lastOpFrac;
        GlassSpec gs = curTheme();
        boolean crystalClear = gs != null && gs.isCrystal && !isDarkCrystal(gs);
        boolean diamondOnly = isClearDiamondTheme(gs) && pillColorIdx <= 0;
        int acc = (gs != null ? gs.accent : 0xff7dd3fc) | 0xff000000;

        int b1 = selected ? ClaudeDomeDrawable.lighter(c1 | 0xff000000, 1.16f) : c1;
        int b2 = selected ? ClaudeDomeDrawable.lighter(c2 | 0xff000000, 1.12f) : c2;
        if (selected) {
            int minSelA = diamondOnly ? 0xAA : (crystalClear ? 0xD2 : 0xE2);
            b1 = (Math.max(minSelA, (c1 >>> 24) & 0xff) << 24) | (b1 & 0x00ffffff);
            b2 = (Math.max(minSelA - 0x12, (c2 >>> 24) & 0xff) << 24) | (b2 & 0x00ffffff);
        }
        int g1 = scaleAlpha(b1, f, crystalClear, selected);
        int g2 = scaleAlpha(b2, f, crystalClear, selected);
        int midRgb = ClaudeGloss.mix(ClaudeDomeDrawable.lighter(b1 | 0xff000000, 1.22f), b2 | 0xff000000, 0.42f) & 0x00ffffff;
        int gMidA = Math.min(255, Math.round((((g1 >>> 24) & 0xff) + ((g2 >>> 24) & 0xff)) * 0.52f));
        int gMid = (gMidA << 24) | midRgb;

        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {g1, gMid, g2});
        body.setCornerRadius(cr);
        int strokeRgb = diamondOnly ? 0xffffff : (ClaudeGloss.mix(c1 | 0xff000000, 0xffffffff, 0.62f) & 0x00ffffff);
        int rimA = selected ? 0xFE : Math.max(crystalClear ? 0xC8 : 0xAA, Math.round(0xE2 * Math.max(0.55f, f)));
        int rimCol = selected ? 0xfffef08a : ((rimA << 24) | strokeRgb);
        body.setStroke(Math.max(2, px(selected ? 0.0025f : 0.0015f)), rimCol);

        final int botGlowA = (f <= 0.02f) ? 0x24 : (selected ? 0x4C : 0x36);
        final int botGlowCol = (botGlowA << 24) | (diamondOnly ? 0xffffff : (ClaudeGloss.mix(acc, 0xffffffff, 0.55f) & 0x00ffffff));
        final int topEdgeCol = ((selected ? 0xFA : 0xE2) << 24) | 0xffffff;
        final int innerRimTop = (selected ? 0xFA : 0xD8) << 24 | 0xffffff;
        final int innerRimBot = (selected ? 0xBE : 0x7A) << 24 | strokeRgb;

        final android.graphics.drawable.Drawable domeGloss = new android.graphics.drawable.Drawable() {
            private final android.graphics.Paint gp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF rf = new android.graphics.RectF();
            private final android.graphics.RectF rShine = new android.graphics.RectF();
            private final android.graphics.RectF rBot = new android.graphics.RectF();
            private final android.graphics.RectF rRim = new android.graphics.RectF();
            private final float[] stopsShine = new float[] {0f, 0.48f, 1f};
            private final int[] shineCols = new int[] {0x84ffffff, 0x26ffffff, 0x00ffffff};
            private final int[] glintCols = new int[] {0x00ffffff, topEdgeCol, 0x00ffffff};
            private final int[] botCols = new int[] {0x00ffffff, botGlowCol};
            private final int[] rimCols = new int[] {innerRimTop, 0x1cffffff, innerRimBot};
            private android.graphics.LinearGradient shShine, shBot, shGlint, shRim;
            private int lastL = Integer.MIN_VALUE, lastT, lastW = -1, lastH = -1;
            private float r, shineR, botR, glintY, rimW;

            private void ensureCache(android.graphics.Rect b) {
                int w = b.width(), h = b.height();
                if (w == lastW && h == lastH && b.left == lastL && b.top == lastT && shShine != null) return;
                lastL = b.left; lastT = b.top; lastW = w; lastH = h;
                float fw = w, fh = h;
                r = Math.min(cr, Math.min(fw, fh) * 0.5f);
                rf.set(b.left + 1.5f, b.top + 1.5f, b.right - 1.5f, b.bottom - 1.5f);

                float padX = Math.max(4f, Math.min(fw * 0.08f, r * 0.34f));
                float shineBot = Math.min(rf.bottom - 3f, rf.top + Math.max(8f, fh * 0.48f));
                rShine.set(rf.left + padX, rf.top + 1.4f, rf.right - padX, Math.max(rf.top + 3f, shineBot));
                shineR = Math.min(r * 0.92f, Math.min(rShine.width(), rShine.height()) * 0.5f);
                shShine = new android.graphics.LinearGradient(0, rShine.top, 0, rShine.bottom,
                        shineCols, stopsShine, android.graphics.Shader.TileMode.CLAMP);

                float botTop = Math.max(rf.top + 4f, rf.bottom - Math.max(6f, fh * 0.22f));
                rBot.set(rf.left + padX * 1.1f, botTop, rf.right - padX * 1.1f, rf.bottom - 1.2f);
                botR = Math.min(r * 0.85f, Math.min(rBot.width(), rBot.height()) * 0.5f);
                shBot = new android.graphics.LinearGradient(0, rBot.top, 0, rBot.bottom,
                        botCols, null, android.graphics.Shader.TileMode.CLAMP);

                shGlint = new android.graphics.LinearGradient(rf.left + r * 0.4f, 0, rf.right - r * 0.4f, 0,
                        glintCols, null, android.graphics.Shader.TileMode.CLAMP);
                glintY = rf.top + 1.6f;

                rimW = Math.max(1.2f, fh * (selected ? 0.026f : 0.018f));
                rRim.set(rf.left + 1.2f, rf.top + 1.2f, rf.right - 1.2f, rf.bottom - 1.2f);
                shRim = new android.graphics.LinearGradient(0, rRim.top, 0, rRim.bottom,
                        rimCols, stopsShine, android.graphics.Shader.TileMode.CLAMP);
            }

            @Override public void draw(android.graphics.Canvas c) {
                android.graphics.Rect b = getBounds();
                if (b.width() <= 4 || b.height() <= 4) return;
                ensureCache(b);
                gp.setStyle(android.graphics.Paint.Style.FILL);
                gp.setShader(shShine);
                c.drawRoundRect(rShine, shineR, shineR, gp);
                if (rBot.bottom > rBot.top + 1f && rBot.right > rBot.left + 2f) {
                    gp.setShader(shBot);
                    c.drawRoundRect(rBot, botR, botR, gp);
                }
                gp.setStyle(android.graphics.Paint.Style.STROKE);
                gp.setStrokeWidth(rimW);
                gp.setShader(shRim);
                float rr = Math.max(1f, r - 1.2f);
                c.drawRoundRect(rRim, rr, rr, gp);
                if (rf.right - r * 0.4f > rf.left + r * 0.4f + 6f) {
                    gp.setStrokeWidth(Math.max(1.2f, rimW * 0.9f));
                    gp.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    gp.setShader(shGlint);
                    c.drawLine(rf.left + r * 0.4f, glintY, rf.right - r * 0.4f, glintY, gp);
                }
                gp.setShader(null);
                gp.setStyle(android.graphics.Paint.Style.FILL);
            }
            @Override public void setAlpha(int a) {}
            @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {body, domeGloss});
    }

    private static void styleChromeForTheme(Context c) {
        if (c == null) return;
        GlassSpec gs = activeGlass(c);
        int pc = activePillIdx(c);
        int acc = themeAccentAt(gs, pc, 0);
        if (backV != null) {
            int[] bc = themePillColors(gs, pc, 0, false);
            setPillBg(backV, bc[0], bc[1], false, -1f);
            backV.setShadowLayer(5.5f, 0f, 1.5f, 0xeb000000);
        }
        if (closeV != null) {
            int[] cc = themePillColors(gs, pc, 2, true);
            int c1 = ClaudeGloss.mix(cc[0] | 0xff000000, 0xffe11d48, 0.34f);
            int c2 = ClaudeGloss.mix(cc[1] | 0xff000000, 0xff9f1239, 0.34f);
            int a1 = (gs.isCrystal && !isDarkCrystal(gs)) ? 0xB8 : 0xD8;
            int a2 = (gs.isCrystal && !isDarkCrystal(gs)) ? 0xA2 : 0xC6;
            setPillBg(closeV, (a1 << 24) | (c1 & 0x00ffffff), (a2 << 24) | (c2 & 0x00ffffff), false, -1f);
            closeV.setShadowLayer(5.5f, 0f, 1.5f, 0xeb000000);
        }
        int lightTxt = ClaudeGloss.mix(acc, 0xffffffff, 0.72f) | 0xff000000;
        if (ramChipV != null) {
            int[] rc = themePillColors(gs, pc, 1, false);
            setPillBg(ramChipV, rc[0], rc[1], false, px(0.014f));
            ramChipV.setTextColor(lightTxt);
            ramChipV.setShadowLayer(4.5f, 0f, 1f, 0xeb000000);
        }
        if (spdChipV != null) {
            int[] sc = themePillColors(gs, pc, 3, false);
            setPillBg(spdChipV, sc[0], sc[1], false, px(0.014f));
            spdChipV.setTextColor(lightTxt);
            spdChipV.setShadowLayer(4.5f, 0f, 1f, 0xeb000000);
        }
        if (sv != null && android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                GradientDrawable th = new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[] {0xffffffff, ClaudeGloss.mix(acc, 0xffffffff, 0.38f) | 0xff000000});
                th.setCornerRadius(px(0.006f));
                th.setSize(px(0.008f), px(0.06f));
                GradientDrawable tr = new GradientDrawable();
                tr.setColor(0x28ffffff);
                tr.setCornerRadius(px(0.006f));
                tr.setSize(px(0.008f), px(0.06f));
                sv.setVerticalScrollbarThumbDrawable(th);
                sv.setVerticalScrollbarTrackDrawable(tr);
            } catch (Throwable ignore) {}
        }
    }

    private static void updatePanelBackground(Context c) {

        if (panel == null) return;

        int op = drawerOpacity(c);
        GlassSpec gs = activeGlass(c);
        int pc = activePillIdx(c);
        int acc = themeAccentAt(gs, pc, 0);

        int baseTint = (gs.gradientColors != null && gs.gradientColors.length >= 1) ? gs.gradientColors[0] : gs.baseTint;
        float f = Math.max(0, Math.min(100, op)) / 100f;
        boolean zeroGlass = op <= 2 || f <= 0.02f;
        boolean crystalClear = gs.isCrystal && !isDarkCrystal(gs);
        boolean darkCrystal = isDarkCrystal(gs);

        if (layer != null) {
            if (zeroGlass) {
                layer.setBackgroundColor(0x00000000);
            } else if (crystalClear) {
                int scrimA = Math.round((isClearDiamondTheme(gs) && pc <= 0 ? 0x16 : 0x22) * f);
                int scrimRgb = (isClearDiamondTheme(gs) && pc <= 0)
                        ? 0x050912
                        : (ClaudeGloss.mix(0xff040914, acc, 0.22f) & 0x00ffffff);
                layer.setBackgroundColor((scrimA << 24) | scrimRgb);
            } else if (darkCrystal) {
                int scrimA = Math.round(0x46 * f);
                layer.setBackgroundColor((scrimA << 24) | 0x040812);
            } else {
                int scrimA = Math.round(0x56 * f);
                int scrimRgb = ClaudeGloss.mix(0xff040814, gs.isLight ? ClaudeDomeDrawable.darker(acc, 0.38f) : baseTint, 0.32f) & 0x00ffffff;
                layer.setBackgroundColor((scrimA << 24) | scrimRgb);
            }
        }

        if (zeroGlass) {
            int rimRgb = (isClearDiamondTheme(gs) && pc <= 0)
                    ? 0xffffff
                    : (ClaudeGloss.mix(acc, 0xffffffff, 0.55f) & 0x00ffffff);
            panel.setBackground(new CrystalGlassSheetDrawable(
                    null,
                    px(0.028f),
                    0f,
                    acc,
                    (0xE8 << 24) | 0xffffff,
                    (0x76 << 24) | rimRgb,
                    (0xA4 << 24) | rimRgb,
                    Math.max(1.4f, 1.40f * panel.getResources().getDisplayMetrics().density),
                    true,
                    true
            ));
            panel.setElevation(0f);
            if (android.os.Build.VERSION.SDK_INT >= 21) panel.setOutlineProvider(null);
        } else {
            int g0 = (gs.gradientColors != null && gs.gradientColors.length > 0) ? (gs.gradientColors[0] | 0xff000000) : (0xff000000 | baseTint);
            int g1 = (gs.gradientColors != null && gs.gradientColors.length > 1) ? (gs.gradientColors[1] | 0xff000000) : acc;
            int g2 = (gs.gradientColors != null && gs.gradientColors.length > 2) ? (gs.gradientColors[2] | 0xff000000) : g0;
            int[] panelCols;
            boolean diamondClear = crystalClear && pc <= 0 && isClearDiamondTheme(gs);
            if (diamondClear) {
                float cf = 0.30f + 0.70f * f;
                int a0 = Math.round(0x28 * cf);
                int a1 = Math.round(0x16 * cf);
                int a2 = Math.round(0x24 * cf);
                panelCols = new int[] {
                        (a0 << 24) | 0xf8fafc,
                        (a1 << 24) | 0xffffff,
                        (a2 << 24) | 0xe0f2fe
                };
            } else if (crystalClear) {
                float cf = 0.30f + 0.70f * f;
                int a0 = Math.round(0x36 * cf);
                int a1 = Math.round(0x24 * cf);
                int a2 = Math.round(0x30 * cf);
                int satAcc = ensureSaturated(acc, 0.75f, 0.56f, 0.94f, 0f);
                panelCols = new int[] {
                        (a0 << 24) | (satAcc & 0x00ffffff),
                        (a1 << 24) | (ClaudeGloss.mix(satAcc, 0xffffffff, 0.20f) & 0x00ffffff),
                        (a2 << 24) | (ClaudeDomeDrawable.darker(satAcc, 0.80f) & 0x00ffffff)
                };
            } else if (darkCrystal) {
                float cf = 0.28f + 0.72f * f;
                int a0 = Math.round(0x58 * cf);
                int a1 = Math.round(0x46 * cf);
                int a2 = Math.round(0x52 * cf);
                panelCols = new int[] {
                        (a0 << 24) | (ClaudeGloss.mix(0xff111827, acc, 0.16f) & 0x00ffffff),
                        (a1 << 24) | 0x080c14,
                        (a2 << 24) | (ClaudeGloss.mix(0xff0f172a, acc, 0.22f) & 0x00ffffff)
                };
            } else if (gs.isLight) {
                int deep = ensureSaturated(ClaudeDomeDrawable.darker(acc, 0.56f), 0.56f, 0.26f, 0.50f, 0f);
                int a0 = Math.round(0x90 * f);
                int a1 = Math.round(0x9C * f);
                int a2 = Math.round(0x8C * f);
                panelCols = new int[] {
                        (a0 << 24) | (ClaudeGloss.mix(acc, deep, 0.36f) & 0x00ffffff),
                        (a1 << 24) | (deep & 0x00ffffff),
                        (a2 << 24) | (ClaudeGloss.mix(acc, deep, 0.28f) & 0x00ffffff)
                };
            } else {
                int satAcc = ensureSaturated(acc, 0.62f, 0.44f, 0.88f, 0f);
                int a0 = Math.round(0xA6 * f);
                int a1 = Math.round(0xB4 * f);
                int a2 = Math.round(0xA2 * f);
                panelCols = new int[] {
                        (a0 << 24) | (ClaudeGloss.mix(g0, satAcc, 0.32f) & 0x00ffffff),
                        (a1 << 24) | (ClaudeGloss.mix(g1, satAcc, 0.24f) & 0x00ffffff),
                        (a2 << 24) | (ClaudeGloss.mix(g2, satAcc, 0.36f) & 0x00ffffff)
                };
            }
            int rimAlpha = diamondClear
                    ? Math.max(0x88, Math.round(0xCA * Math.max(0.60f, f)))
                    : (crystalClear ? Math.max(0x74, Math.round(0xB4 * Math.max(0.58f, f))) : Math.max(0x52, Math.round(0xA8 * f)));
            int rimRgb = diamondClear
                    ? 0xffffff
                    : (ClaudeGloss.mix(acc, 0xffffffff, crystalClear ? 0.55f : 0.42f) & 0x00ffffff);
            int rimCol = (rimAlpha << 24) | rimRgb;
            int rimTop = (Math.min(0xFA, rimAlpha + 0x4E) << 24) | 0xffffff;
            int rimBot = (Math.min(0xE8, rimAlpha + 0x26) << 24) | (ClaudeGloss.mix(rimRgb, 0xffffff, 0.48f) & 0x00ffffff);
            panel.setBackground(new CrystalGlassSheetDrawable(
                    panelCols,
                    px(0.028f),
                    f,
                    acc,
                    rimTop,
                    rimCol,
                    rimBot,
                    Math.max(1.4f, 1.40f * panel.getResources().getDisplayMetrics().density),
                    true,
                    gs.isCrystal
            ));
            if (gs.isCrystal) {
                panel.setElevation(0f);
                if (android.os.Build.VERSION.SDK_INT >= 21) panel.setOutlineProvider(null);
            } else {
                if (android.os.Build.VERSION.SDK_INT >= 21) panel.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
                panel.setElevation(px(0.012f));
            }
        }

        if (navBox != null) {
            int[] railCols = themeGroupColors(gs, pc, 0, zeroGlass ? 0f : f, false);
            int railRimA = zeroGlass ? 0x56 : (crystalClear ? Math.max(0x52, Math.round(0x88 * Math.max(0.5f, f))) : Math.max(0x38, Math.round(0x78 * f)));
            int railRimRgb = ClaudeGloss.mix(acc, 0xffffffff, crystalClear ? 0.55f : 0.35f) & 0x00ffffff;
            navBox.setBackground(new CrystalGlassSheetDrawable(
                    railCols,
                    px(0.024f),
                    zeroGlass ? 0f : f,
                    acc,
                    (Math.min(0xE8, railRimA + 0x46) << 24) | 0xffffff,
                    (railRimA << 24) | railRimRgb,
                    (Math.max(0x46, railRimA) << 24) | (ClaudeGloss.mix(railRimRgb, 0xffffff, 0.38f) & 0x00ffffff),
                    Math.max(1.2f, px(0.0016f)),
                    false,
                    gs.isCrystal
            ));
        }

        if (panel != null) {
            updateGroupBgs(panel, zeroGlass ? 0f : f);
        }
        styleChromeForTheme(c);
        applyBackdropBlur(gs, zeroGlass ? 0f : f);

        if (rightDivider != null) {
            int ac1 = acc & 0x00ffffff;
            int ac2 = ClaudeGloss.mix(acc, 0xffffffff, 0.42f) & 0x00ffffff;
            GradientDrawable dv = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {0x14000000 | ac1, 0x99000000 | ac1, 0x99000000 | ac2, 0x14000000 | ac2});
            rightDivider.setBackground(dv);
        }

    }



    private static int px(float f) {

        return Math.round(shortPx * f);

    }



    /** Menu text size: 0 small, 1 medium (default), 2 big. */
    static final String[] FONT_NAMES = {"Small", "Medium", "Big"};
    private static final float[] FONT_SCALE = {0.82f, 1f, 1.25f};
    static int fontIdx = 1;

    static void loadFont(Context c) {
        try {
            fontIdx = Math.max(0, Math.min(2, c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).getInt("font_idx", 1)));
        } catch (Throwable ignore) {
        }
    }

    static void setFont(Activity a, int i) {
        fontIdx = i;
        try {
            a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit().putInt("font_idx", i).apply();
        } catch (Throwable ignore) {
        }
    }

    private static int hpx(float f) {
        return Math.round(px(f) * FONT_SCALE[fontIdx]);
    }

    private static void sz(TextView v, float f) {

        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, shortPx * f * FONT_SCALE[fontIdx]);

    }

    /* ---- Unified menu typography (one family: sans-serif / Roboto) ---- */
    static final float T_NAV = 0.0165f;      // left nav item
    static final float T_TITLE = 0.022f;     // right panel title
    static final float T_HEADER = 0.0135f;   // section / group header (caps, spaced)
    static final float T_ROW = 0.0165f;      // row title (same as nav)
    static final float T_VALUE = 0.014f;     // row value / badge / subtitle
    static final float T_CHIP = 0.014f;      // chips, small toggles, stat pills
    static final float T_BUTTON = 0.016f;    // Back / Close / action buttons

    private static Typeface sFontN, sFontB;

    /** Normal = sans-serif-medium, bold = sans-serif bold. */
    static Typeface menuFont(boolean bold) {
        if (bold) {
            if (sFontB == null) sFontB = Typeface.create("sans-serif", Typeface.BOLD);
            return sFontB;
        }
        if (sFontN == null) sFontN = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        return sFontN;
    }

    /** Apply menu font + role size in one call. */
    private static void mf(TextView v, float role, boolean bold) {
        v.setTypeface(menuFont(bold));
        sz(v, role);
        if (role == T_HEADER && android.os.Build.VERSION.SDK_INT >= 21) v.setLetterSpacing(0.06f);
    }



    static void openThemes(final Activity a) {
        if (showing()) close(a);
        section = "HOME";
        show(a);
        if (layer != null) go(a, PAGE_THEMES);
    }

    static void show(final Activity a) {

        if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null || a.getWindow().getDecorView() == null) return;

        ClaudeSecurity.guardApp(a);

        if (layer != null) {

            if (showing()) {
                close(a);
                return;
            }

            close(a);

        }

        lastOpenMs = System.currentTimeMillis();
        menuDownInsideSet = false;
        extraPage = 0;

        DisplayMetrics dm = a.getResources().getDisplayMetrics();

        loadFont(a);
        int initOp = drawerOpacity(a);
        lastOpFrac = initOp <= 2 ? 0f : Math.max(0f, Math.min(1f, initOp / 100f));

        // Floor shortPx cleanly for compact phone heights while preventing 1.44x overscaling in landscape 2400x1080
        boolean land = dm.widthPixels >= dm.heightPixels;
        int minSide = Math.min(dm.widthPixels, dm.heightPixels);
        int desiredShort = Math.round((land ? 410f : 520f) * Math.max(1f, dm.density));
        shortPx = land ? Math.min(Math.round(minSide * 1.15f), Math.max(minSide, desiredShort)) : Math.max(minSide, desiredShort);



        GlassSpec initGs = activeGlass(a);
        layer = new ModalLayer(a);
        noFocusBox(layer);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            float elev = Math.max(100f, 120f * dm.density);
            layer.setElevation(elev);
            layer.setTranslationZ(elev);
        }

        layer.setClickable(true);

        layer.setFocusable(false);

        layer.setBackgroundColor(initOp <= 2 ? 0x00000000
                : (initGs.isCrystal && !isDarkCrystal(initGs)
                    ? ((Math.round(0x24 * (initOp / 100f)) << 24) | 0x040914)
                    : ((Math.round(0x62 * (initOp / 100f)) << 24) | 0x040814)));



        // Floating 3D/8D Translucent Left-Right Glass Window

        panel = new ModalPanelFrame(a);
        panel.setTag("nofocus");
        noFocusBox(panel);

        panel.setClickable(true);

        panel.setClipChildren(false);
        panel.setClipToPadding(false);

        if (drawerOpacity(a) <= 2 || initGs.isCrystal) {
            panel.setElevation(0f);
            if (android.os.Build.VERSION.SDK_INT >= 21) panel.setOutlineProvider(null);
        } else {
            panel.setElevation(28f);
        }

        panel.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent event) {
                if (event.getAction() == android.view.KeyEvent.ACTION_UP && (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_ESCAPE)) {
                    back(a);
                    return true;
                }
                return false;
            }
        });



        LinearLayout splitRoot = new LinearLayout(a);
        noFocusBox(splitRoot);

        splitRoot.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        splitRoot.setClipChildren(false);
        splitRoot.setClipToPadding(false);
        splitRoot.setPadding(px(0.012f), px(0.012f), px(0.012f), px(0.012f));

        // ----- LEFT RAIL (Categorized Glass Navigation + Footer) -----

        LinearLayout leftCol = new LinearLayout(a);
        noFocusBox(leftCol);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setClipChildren(false);
        leftCol.setClipToPadding(false);
        leftCol.setPadding(px(0.010f), px(0.012f), px(0.010f), px(0.010f));



        TextView brand = new TextView(a);
        brand.setText("Menu & Settings");
        brand.setTextColor(0xffffffff);
        brand.setTypeface(menuFont(true));
        brand.setShadowLayer(6f, 0f, 1.5f, 0xdd000000);
        sz(brand, T_BUTTON);
        brand.setPadding(px(0.008f), px(0.002f), px(0.008f), px(0.006f));
        if (land) leftCol.addView(brand);

        navBox = new LinearLayout(a);
        noFocusBox(navBox);
        navBox.setOrientation(land ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        navBox.setClipChildren(false);
        navBox.setClipToPadding(false);
        navBox.setPadding(px(0.008f), px(0.008f), px(0.008f), px(0.008f));

        if (land) {
            ModalScrollView navSv = new ModalScrollView(a);
            noFocusBox(navSv);
            navSv.setClipChildren(true);
            navSv.setClipToPadding(true);
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                navSv.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
                navSv.setClipToOutline(true);
            }
            navSv.setVerticalScrollBarEnabled(false);
            navSv.addView(navBox, new ViewGroup.LayoutParams(-1, -2));
            LinearLayout.LayoutParams nsl = new LinearLayout.LayoutParams(-1, 0, 1f);
            nsl.bottomMargin = px(0.012f);
            leftCol.addView(navSv, nsl);
        } else {
            ModalHorizontalScrollView navHsv = new ModalHorizontalScrollView(a);
            noFocusBox(navHsv);
            navHsv.setClipChildren(false);
            navHsv.setClipToPadding(false);
            navHsv.setHorizontalScrollBarEnabled(false);
            navHsv.addView(navBox, new ViewGroup.LayoutParams(-2, -2));
            leftCol.addView(navHsv, new LinearLayout.LayoutParams(-1, -2));
        }

        int footH = px(0.054f);

        backV = new TextView(a);
        backV.setGravity(Gravity.CENTER);
        backV.setText("\u2039  Back");
        backV.setTextColor(0xffffffff);
        backV.setTypeface(menuFont(true));
        sz(backV, T_BUTTON);
        backV.setMinimumHeight(footH);
        backV.setPadding(px(0.012f), px(0.008f), px(0.012f), px(0.008f));
        backV.setBackground(menuPillBg(0xcc0284c7, 0xcc0369a1, false, -1f));
        backV.setClickable(true);
        backV.setFocusable(true);
        backV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { back(a); }
        });

        closeV = new TextView(a);
        closeV.setGravity(Gravity.CENTER);
        closeV.setText("\u2715  Close");
        closeV.setTextColor(0xffffffff);
        closeV.setTypeface(menuFont(true));
        sz(closeV, T_BUTTON);
        closeV.setMinimumHeight(footH);
        closeV.setPadding(px(0.012f), px(0.008f), px(0.012f), px(0.008f));
        closeV.setBackground(menuPillBg(0xd8e11d48, 0xd89f1239, false, -1f));
        closeV.setClickable(true);
        closeV.setFocusable(true);
        closeV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); }
        });

        LinearLayout foot = new LinearLayout(a);
        noFocusBox(foot);
        foot.setClipChildren(false);
        foot.setClipToPadding(false);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(px(0.008f), px(0.010f), px(0.008f), px(0.006f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1f);
        bp.rightMargin = px(0.008f);
        foot.addView(backV, bp);
        foot.addView(closeV, new LinearLayout.LayoutParams(0, -2, 1f));
        if (land) leftCol.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        // Compact sleek TV Menu proportions (0.56w x 0.78h centered clear of top pills & bottom orbs)
        boolean tv = ClaudeTv.is(a);
        float shortDp = Math.min(dm.widthPixels, dm.heightPixels) / Math.max(1f, dm.density);
        float landWidthFrac = tv ? 0.56f : (shortDp >= 600f ? 0.68f : 0.78f);
        int panelW = land
                ? Math.round(dm.widthPixels * landWidthFrac)
                : Math.round(dm.widthPixels * 0.94f);
        int panelH = tv ? Math.round(dm.heightPixels * 0.78f) : Math.round(dm.heightPixels * 0.90f);

        if (land) {
            int railW = tv ? Math.round(panelW * 0.28f) : Math.max(px(0.255f), Math.round(panelW * 0.33f));
            splitRoot.addView(leftCol, new LinearLayout.LayoutParams(railW, -1));
        } else {
            splitRoot.addView(leftCol, new LinearLayout.LayoutParams(-1, -2));
        }

        // Luminous Vertical / Horizontal Glass Divider
        rightDivider = new View(a);
        LinearLayout.LayoutParams divLp = land
                ? new LinearLayout.LayoutParams(Math.max(2, px(0.002f)), -1)
                : new LinearLayout.LayoutParams(-1, Math.max(2, px(0.002f)));
        if (land) { divLp.leftMargin = px(0.008f); divLp.rightMargin = px(0.010f); }
        else { divLp.topMargin = px(0.004f); divLp.bottomMargin = px(0.006f); }
        splitRoot.addView(rightDivider, divLp);

        // ----- RIGHT DETAIL PANE (Header + Scrollable Content) -----

        LinearLayout rightCol = new LinearLayout(a);
        noFocusBox(rightCol);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setClipChildren(false);
        rightCol.setClipToPadding(false);

        LinearLayout topHdr = new LinearLayout(a);
        noFocusBox(topHdr);
        topHdr.setOrientation(LinearLayout.HORIZONTAL);
        topHdr.setGravity(Gravity.CENTER_VERTICAL);
        topHdr.setPadding(px(0.012f), px(0.006f), px(0.012f), px(0.008f));

        titleV = new TextView(a);
        titleV.setTextColor(0xffffffff);
        titleV.setShadowLayer(6f, 0f, 1.5f, 0xdd000000);
        titleV.setTypeface(menuFont(true));
        sz(titleV, T_TITLE);
        titleV.setSingleLine(true);
        titleV.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topHdr.addView(titleV, new LinearLayout.LayoutParams(0, -2, 1f));

        ramChipV = new TextView(a);
        ramChipV.setTextColor(0xffbae6fd);
        ramChipV.setTypeface(menuFont(true));
        sz(ramChipV, T_CHIP);
        ramChipV.setPadding(px(0.010f), px(0.004f), px(0.010f), px(0.004f));
        ramChipV.setBackground(menuPillBg(0x990f172a, 0x991e293b, false, px(0.014f)));
        LinearLayout.LayoutParams rcp = new LinearLayout.LayoutParams(-2, -2);
        rcp.rightMargin = px(0.006f);
        topHdr.addView(ramChipV, rcp);

        spdChipV = new TextView(a);
        spdChipV.setTextColor(0xffa7f3d0);
        spdChipV.setTypeface(menuFont(true));
        sz(spdChipV, T_CHIP);
        spdChipV.setPadding(px(0.010f), px(0.004f), px(0.010f), px(0.004f));
        spdChipV.setBackground(menuPillBg(0x990f172a, 0x991e293b, false, px(0.014f)));
        topHdr.addView(spdChipV, new LinearLayout.LayoutParams(-2, -2));

        secBadgeV = new TextView(a);
        secBadgeV.setVisibility(View.GONE);
        topHdr.addView(secBadgeV, new LinearLayout.LayoutParams(-2, -2));

        rightCol.addView(topHdr, new LinearLayout.LayoutParams(-1, -2));

        sv = new ModalScrollView(a);
        noFocusBox(sv);
        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override public void onScrollChange(View v, int x, int y, int ox, int oy) {
                ClaudeWeather.noteScroll();
            }
        });
        sv.setVerticalScrollBarEnabled(true);
        sv.setScrollbarFadingEnabled(false);
        sv.setScrollBarStyle(View.SCROLLBARS_INSIDE_INSET);
        try {
            android.graphics.drawable.GradientDrawable th = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0xffffffff, 0xff93c5fd});
            th.setCornerRadius(px(0.006f));
            th.setSize(px(0.008f), px(0.06f));
            android.graphics.drawable.GradientDrawable tr = new android.graphics.drawable.GradientDrawable();
            tr.setColor(0x33ffffff);
            tr.setCornerRadius(px(0.006f));
            tr.setSize(px(0.008f), px(0.06f));
            sv.setVerticalScrollbarThumbDrawable(th);
            sv.setVerticalScrollbarTrackDrawable(tr);
        } catch (Throwable ignore) {}
        sv.setClipChildren(true);
        sv.setClipToPadding(true);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            sv.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
            sv.setClipToOutline(true);
        }
        sv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        body = new LinearLayout(a);
        noFocusBox(body);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        body.setPadding(px(0.012f), px(0.008f), px(0.014f), px(0.022f));
        sv.addView(body, new ViewGroup.LayoutParams(-1, -2));

        rightCol.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1.0f));
        if (!land) rightCol.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        splitRoot.addView(rightCol, land ? new LinearLayout.LayoutParams(0, -1, 1f) : new LinearLayout.LayoutParams(-1, 0, 1f));
        panel.addView(splitRoot, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(panelW, panelH);
        pp.gravity = Gravity.CENTER;
        layer.addView(panel, pp);

        View curFocus = a.getCurrentFocus();
        if (curFocus != null) curFocus.clearFocus();

        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();

        decor.addView(layer, new ViewGroup.LayoutParams(-1, -1));
        blurredTargets.clear();
        syncDecorSiblings(a);

        updatePanelBackground(a);

        stack.clear();
        if (ClaudeYt.showing()) {
            stack.add(PAGE_YT);
        } else if (!ClaudeHome.showing()) {
            int cm = ClaudeMode.cur;
            if (cm == 0) stack.add(PAGE_JIO);
            else if (cm == 5) stack.add(PAGE_IPTV_SECTIONS);
            else if (cm == 3 || cm == 4 || cm == 8 || cm == 11 || cm == 12) stack.add(PAGE_SOTT);
            else if (cm == 1 || cm == 2) stack.add(PAGE_RADIO_CATS);
            else if (cm == 9 || cm == 10) stack.add(PAGE_OFFLINE);
        }
        pinAction = 0;
        pinVerifiedForChange = false;
        pinBuf = "";

        expandedSection = -1;

        render(a);
        lastOpenMs = System.currentTimeMillis();

    }

    private static boolean isDescendantOf(View v, View ancestor) {
        if (v == null || ancestor == null) return false;
        if (v == ancestor) return true;
        ViewParent p = v.getParent();
        while (p != null) {
            if (p == ancestor) return true;
            p = p.getParent();
        }
        return false;
    }

    private static void syncDecorSiblings(Activity a) {
        if (a == null || layer == null || a.getWindow() == null) return;
        View dv = a.getWindow().getDecorView();
        if (!(dv instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) dv;
        for (int bi = 0; bi < decor.getChildCount(); bi++) {
            View bg = decor.getChildAt(bi);
            if (bg != null && bg != layer) {
                if (!blurredTargets.contains(bg)) blurredTargets.add(bg);
                if (bg instanceof ViewGroup) {
                    ViewGroup bvg = (ViewGroup) bg;
                    if (bvg.getTag(0x7f0a0fff) == null) {
                        bvg.setTag(0x7f0a0fff, Integer.valueOf(bvg.getDescendantFocusability()));
                    }
                    bvg.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                }
            }
        }
        if (decor.indexOfChild(layer) != decor.getChildCount() - 1) {
            layer.bringToFront();
        }
        View cf = a.getCurrentFocus();
        if (cf != null && !isDescendantOf(cf, layer)) cf.clearFocus();
    }

    static void keepModalOnTopAndLocked(Activity a) {
        if (!showing()) return;
        syncDecorSiblings(a);
    }

    private static final class ModalLayer extends FrameLayout {
        private final Activity host;
        private final int touchSlop;
        private final Rect panelHit = new Rect();
        private boolean downOutside = false;
        private float downX = 0f, downY = 0f;

        ModalLayer(Activity a) {
            super(a);
            this.host = a;
            this.touchSlop = ViewConfiguration.get(a).getScaledTouchSlop();
            setClickable(true);
            setFocusable(false);
        }

        private boolean isInsidePanel(float x, float y) {
            if (panel == null) return false;
            panel.getHitRect(panelHit);
            return panelHit.contains(Math.round(x), Math.round(y));
        }

        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            super.dispatchTouchEvent(ev);
            return true;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && !isInsidePanel(ev.getX(), ev.getY())) {
                return true;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            float x = ev.getX(), y = ev.getY();
            if (act == MotionEvent.ACTION_DOWN) {
                downOutside = !isInsidePanel(x, y);
                downX = x;
                downY = y;
                return true;
            }
            if (act == MotionEvent.ACTION_MOVE) {
                if (downOutside) {
                    float dx = x - downX, dy = y - downY;
                    if ((dx * dx + dy * dy) > (float) touchSlop * (float) touchSlop || isInsidePanel(x, y)) {
                        downOutside = false;
                    }
                }
                return true;
            }
            if (act == MotionEvent.ACTION_UP) {
                boolean shouldClose = downOutside && !isInsidePanel(x, y);
                if (shouldClose) {
                    float dx = x - downX, dy = y - downY;
                    if ((dx * dx + dy * dy) <= (float) touchSlop * (float) touchSlop) {
                        downOutside = false;
                        performClick();
                        return true;
                    }
                }
                downOutside = false;
                return true;
            }
            if (act == MotionEvent.ACTION_CANCEL) {
                downOutside = false;
                return true;
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            close(host);
            return true;
        }

        @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
            super.dispatchGenericMotionEvent(ev);
            return true;
        }

        @Override public boolean onGenericMotionEvent(MotionEvent ev) {
            return true;
        }

        @Override public boolean dispatchHoverEvent(MotionEvent ev) {
            super.dispatchHoverEvent(ev);
            return true;
        }

        @Override public boolean onHoverEvent(MotionEvent ev) {
            return true;
        }

        @Override public boolean onTrackballEvent(MotionEvent ev) {
            return true;
        }
    }

    private static final class ModalPanelFrame extends FrameLayout {
        ModalPanelFrame(Context c) {
            super(c);
            setClickable(true);
            setFocusable(false);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
            }
            super.dispatchTouchEvent(ev);
            return true;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            return true;
        }

        @Override public boolean dispatchGenericMotionEvent(MotionEvent ev) {
            super.dispatchGenericMotionEvent(ev);
            return true;
        }

        @Override public boolean onGenericMotionEvent(MotionEvent ev) {
            return true;
        }

        @Override public boolean dispatchHoverEvent(MotionEvent ev) {
            super.dispatchHoverEvent(ev);
            return true;
        }

        @Override public boolean onHoverEvent(MotionEvent ev) {
            return true;
        }

        @Override public boolean onTrackballEvent(MotionEvent ev) {
            return true;
        }
    }

    private static final class ModalScrollView extends ScrollView {
        ModalScrollView(Context c) {
            super(c);
            setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
            }
            super.onTouchEvent(ev);
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override public boolean onGenericMotionEvent(MotionEvent ev) {
            super.onGenericMotionEvent(ev);
            return true;
        }
    }

    private static final class ModalHorizontalScrollView extends HorizontalScrollView {
        ModalHorizontalScrollView(Context c) {
            super(c);
            setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
            }
            super.onTouchEvent(ev);
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }

        @Override public boolean onGenericMotionEvent(MotionEvent ev) {
            super.onGenericMotionEvent(ev);
            return true;
        }
    }

    private static void applyBackdropBlur(GlassSpec gs, float f) {
        if (android.os.Build.VERSION.SDK_INT < 31 || blurredTargets.isEmpty()) return;
        android.graphics.RenderEffect fx = null;
        boolean clearMirror = gs != null && gs.isCrystal && !isDarkCrystal(gs);
        boolean darkCrystal = gs != null && isDarkCrystal(gs);
        float rad = 0f;
        if (clearMirror) {
            rad = f > 0.72f ? Math.max(1f, 6f * (f - 0.72f) / 0.28f) : 0f;
        } else if (darkCrystal) {
            rad = f > 0.25f ? Math.max(1f, 8f * f) : 0f;
        } else if (f > 0.14f) {
            rad = Math.max(1f, 18f * f);
        }
        if (rad >= 1f) {
            try {
                fx = android.graphics.RenderEffect.createBlurEffect(rad, rad, android.graphics.Shader.TileMode.CLAMP);
            } catch (Throwable ignoreBlur) {}
        }
        for (int bi = 0; bi < blurredTargets.size(); bi++) {
            View bg = blurredTargets.get(bi);
            try {
                bg.setRenderEffect(fx);
                if (fx == null) {
                    bg.invalidate();
                    bg.postInvalidateOnAnimation();
                }
            } catch (Throwable ignoreOne) {}
        }
        if (fx == null && layer != null && layer.getParent() instanceof View) {
            ((View) layer.getParent()).invalidate();
        }
    }



    static void hide(Activity a) { close(a); }

    private static android.widget.PopupWindow popup;      // the menu's own window over TizenTube
    static long lastCloseMs = 0L;
    static long lastOpenMs = 0L;
    private static boolean menuDownInsideSet = false;

    private static final int EXTRA_PAGE_SIZE = 24;
    private static int extraPage = 0;
    private static boolean extraKeepPage = false;
    private static boolean extraCapActive = false;
    private static LinearLayout extraTargetGroup = null;
    private static int extraCapStart = 0, extraCapEnd = 0, extraCheckIdx = 0, extraTotalChecks = 0;

    static void trimCaches() {
        sFontN = null;
        sFontB = null;
    }

    private static void buildExtraCapped(final Activity a, LinearLayout g, Extra ex, final int pageSize, final String noun) {
        if (ex == null || g == null) return;
        if (pageSize <= 0) {
            ex.build(a, g);
            return;
        }
        if (extraPage < 0) extraPage = 0;
        extraTargetGroup = g;
        extraCapStart = extraPage * pageSize;
        extraCapEnd = extraCapStart + pageSize;
        extraCheckIdx = 0;
        extraTotalChecks = 0;
        extraCapActive = true;
        try {
            ex.build(a, g);
        } finally {
            extraCapActive = false;
            extraTargetGroup = null;
        }
        if (extraPage > 0 && extraTotalChecks > 0 && extraCapStart >= extraTotalChecks) {
            extraPage = 0;
            if (extraTotalChecks > 0) {
                g.removeAllViews();
                groupHeader(a, g, ex.title(), 0xffa855f7);
                extraTargetGroup = g;
                extraCapStart = 0;
                extraCapEnd = pageSize;
                extraCheckIdx = 0;
                extraTotalChecks = 0;
                extraCapActive = true;
                try { ex.build(a, g); } finally { extraCapActive = false; extraTargetGroup = null; }
            }
        }
        if (extraTotalChecks > pageSize) {
            int startDisp = Math.min(extraTotalChecks, extraPage * pageSize + 1);
            int endDisp = Math.min(extraTotalChecks, (extraPage + 1) * pageSize);
            if (extraPage > 0) {
                row(a, g, ClaudeIcon.PREV, 0xff38bdf8, "Previous " + pageSize + " " + noun,
                        "Showing " + startDisp + "\u2013" + endDisp + " of " + extraTotalChecks, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        extraPage = Math.max(0, extraPage - 1);
                        extraKeepPage = true;
                        render(a);
                    }
                });
            }
            if (endDisp < extraTotalChecks) {
                row(a, g, ClaudeIcon.NEXT, 0xffa855f7, "Next " + pageSize + " " + noun,
                        "Showing " + startDisp + "\u2013" + endDisp + " of " + extraTotalChecks, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        extraPage++;
                        extraKeepPage = true;
                        render(a);
                    }
                });
            }
        }
    }

    /** True right after the menu opened: the key-up of the same MENU press must not close it again. */
    static boolean justOpened() {
        return System.currentTimeMillis() - lastOpenMs < 600;
    }

    static boolean justClosed() {
        return System.currentTimeMillis() - lastCloseMs < 700;
    }

    private static final List<View> blurredTargets = new ArrayList<View>();
    private static boolean setSecureFlagApplied;

    static boolean hasParentSecure() {
        return showing() && setSecureFlagApplied;
    }

    private static void syncSecureFlag(Activity a, boolean secure) {
        if (a == null || a.getWindow() == null) return;
        try {
            if (secure) {
                a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                setSecureFlagApplied = true;
            } else if (setSecureFlagApplied) {
                setSecureFlagApplied = false;
                if (!ClaudeForm.showing() && !ClaudeX.isLoginSecureActive()) {
                    a.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                }
            }
        } catch (Throwable ignore) {}
    }

    /** JioTV's own "classic_tv_pref" (server switchLiveTV flag): classic live-TV screen vs the JioTV+ tab layout. */
    static boolean jioClassic(Context c) {
        // JioTV's live flag y2.e.a (set by U5.A3) decides the layout; the "_preferences" file was the wrong source
        try { return Class.forName("y2.e").getField("a").getBoolean(null); } catch (Throwable ignore) {}
        try {
            Object u5 = Class.forName("J1.R9").getField("a").get(null);
            Object pm = u5.getClass().getField("b").get(u5);
            Object fd = pm.getClass().getField("a").get(pm);
            Object sp = fd.getClass().getField("b").get(fd);
            return ((android.content.SharedPreferences) sp).getBoolean("classic_tv_pref", false);
        } catch (Throwable t) { return false; }
    }

    static void openJioGuideList(final Activity a) {
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!ClaudeJioGuide.show(a)) ClaudeX.doubleTap(a);
            }
        }, 250);
    }

    /** Flips JioTV between the classic live screen and the JioTV+ (For You / Digital TV / EPG grid) layout and restarts it. */
    static void toggleJioLayout(final Activity a) {
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                try {
                    if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                    Class<?> ma = Class.forName("com.jio.jioplay.jiotvplustwo.MainActivity");
                    Object act = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeChannelBar$Act").getConstructor(ma, int.class).newInstance(a, 1);
                    ((View.OnClickListener) act).onClick(null);
                    android.util.Log.d("STVJIOUI", "classic_tv_pref toggled");
                } catch (Throwable t) {
                    android.util.Log.w("STVJIOUI", "layout toggle failed: " + t);
                }
            }
        }, 250);
    }

    /** Opens JioTV's real programme guide (ClaudeGuide, channels + now/next EPG); channel bar only if that fails. */
    static void openJioGuide(final Activity a) {
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                // owner 2026-11-28: JioTV's own EPG grid (JioTV+ Digital TV guide) first, our channel list as fallback
                if (ClaudeX.openJioEpg(a)) return;
                if (!ClaudeJioGuide.show(a)) ClaudeX.doubleTap(a);
            }
        }, 250);
    }

    static void close(Activity a) {

        syncSecureFlag(a, false);

        for (int bi3 = 0; bi3 < blurredTargets.size(); bi3++) {
            try { View bgv = blurredTargets.get(bi3); Object old = bgv.getTag(0x7f0a0fff); if (bgv instanceof ViewGroup && old instanceof Integer) { ((ViewGroup) bgv).setDescendantFocusability(((Integer) old).intValue()); bgv.setTag(0x7f0a0fff, null); } } catch (Throwable ignoreFocus) {}
        }

        if (!blurredTargets.isEmpty()) {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                for (int bi = 0; bi < blurredTargets.size(); bi++) {
                    try { blurredTargets.get(bi).setRenderEffect(null); } catch (Throwable ignoreBlur) {}
                }
            }
            blurredTargets.clear();
        }

        if (layer == null) return;

        lastCloseMs = System.currentTimeMillis();
        menuDownInsideSet = false;
        extraPage = 0;

        try { if (navBox != null) navBox.removeAllViews(); } catch (Throwable ignore) {}
        try { if (body != null) body.removeAllViews(); } catch (Throwable ignore) {}

        ViewGroup parent = (ViewGroup) layer.getParent();

        if (parent != null) parent.removeView(layer);
        if (popup != null) { android.widget.PopupWindow p0 = popup; popup = null; try { p0.dismiss(); } catch (Throwable ignore) {} }

        layer = null;

        panel = null;

        navBox = null;

        rightDivider = null;

        body = null;

        sv = null;

        titleV = null;

        secBadgeV = null;
        ramChipV = null;
        spdChipV = null;

        backV = null;
        closeV = null;

        stack.clear();
        pinAction = 0;
        pinVerifiedForChange = false;
        pinBuf = "";

        expandedSection = -1;

        expandedAbout = -1;

        if (ClaudeHome.showing()) {
            ClaudeHome.resumeLoops(a);
            ClaudeHome.focusWheel();
        } else if (ClaudeMode.cur == 8) {
            try { ClaudeCinema.focusInitial(a); } catch (Throwable ignore) {}
        } else if (ClaudeMode.cur == 11) {
            try { ClaudeOtt.focusInitial(a); } catch (Throwable ignore) {}
        } else if (ClaudeMode.cur == 12) {
            try { ClaudeOnlineMusic.focusInitial(a); } catch (Throwable ignore) {}
        } else if (a != null && a.getCurrentFocus() == null && a.getWindow() != null && a.getWindow().getDecorView() != null) {
            a.getWindow().getDecorView().requestFocus();
        }

    }



    private static boolean pendingNavToBody;

    private static void go(Activity a, int page) {

        stack.add(page);

        expandedSection = -1;

        expandedAbout = -1;
        extraPage = 0;
        pendingNavToBody = true;

        render(a);

        if (sv != null) sv.scrollTo(0, 0);

    }

    private static void switchRail(Activity a, int page) {
        stack.clear();
        if (page != MAIN) stack.add(page);
        expandedSection = -1;
        expandedAbout = -1;
        extraPage = 0;
        pendingNavToBody = true;
        render(a);
        if (sv != null) sv.scrollTo(0, 0);
    }



    static void back(Activity a) {

        if (expandedSection != -1) {

            expandedSection = -1;

            render(a);

            return;

        }

        if (!stack.isEmpty()) {

            stack.remove(stack.size() - 1);

            expandedAbout = -1;
            extraPage = 0;
            pendingNavToBody = true;

            render(a);

            if (sv != null) sv.scrollTo(0, 0);

            return;

        }

        close(a);

    }



    private static int curPage() {

        return stack.isEmpty() ? MAIN : stack.get(stack.size() - 1);

    }



    /** Top of every Settings page: live RAM (tap to clear) and internet speed. */
    private static void addLiveInfo(Activity a) {
        LinearLayout row = new LinearLayout(a);
        row.addView(ClaudeStats.ramChip(a, px(0.044f)), new LinearLayout.LayoutParams(0, px(0.044f), 1f));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, px(0.044f), 1f);
        np.leftMargin = px(0.010f);
        row.addView(ClaudeStats.netChip(a, px(0.044f)), np);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = px(0.002f);
        rp.bottomMargin = px(0.010f);
        body.addView(row, rp);
    }

    static void refresh(Activity a) {
        render(a);
    }

    private static void buildLeftRail(final Activity a, int activePage) {
        if (navBox == null) return;
        navBox.removeAllViews();
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        boolean land = dm.widthPixels >= dm.heightPixels;
        GlassSpec gs = activeGlass(a);

        final int[] rPages = {
            MAIN, PAGE_MODE, PAGE_IPTV_SECTIONS, PAGE_FILTER,
            PAGE_YT, PAGE_JIO, PAGE_SOTT, PAGE_RADIO_CATS,
            PAGE_OFFLINE, PAGE_PLAYBACK, PAGE_PARENT, PAGE_THEMES, PAGE_ABOUT
        };
        final String[] rTitles = {
            "Controls", "Modules", "IPTV", "IPTV Categories",
            "YouTube & YTTV", "JioTV", "S.OTT & Music", "Radio",
            "Offline Player+", "Playback & Engine", "Parental PIN", "Themes & Weather", "About"
        };
        final int[] rIcons = {
            ClaudeIcon.HOME, ClaudeIcon.DISH, ClaudeIcon.CHANNELS, ClaudeIcon.GLOBE,
            ClaudeIcon.VIDEO, ClaudeIcon.DISH, ClaudeIcon.POPUP, ClaudeIcon.RADIO,
            ClaudeIcon.MUSIC, ClaudeIcon.GEAR, ClaudeIcon.LOCK, ClaudeIcon.HEART, ClaudeIcon.ABOUT
        };
        int pcRail = activePillIdx(a);
        for (int i = 0; i < rPages.length; i++) {
            final int tp = rPages[i];
            boolean sel = (tp == activePage) || (tp == PAGE_IPTV_SECTIONS && activePage == PAGE_SERVERS);

            LinearLayout item = new LinearLayout(a);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(px(0.011f), px(0.0085f), px(0.010f), px(0.0085f));
            item.setMinimumHeight(px(0.048f));
            int[] rc = themePillColors(gs, pcRail, i, sel);
            setPillBg(item, rc[0], rc[1], sel, -1f);

            int orbAcc = themeOrbColor(gs, pcRail, 0, i);
            View accBar = new View(a);
            GradientDrawable ab = new GradientDrawable();
            ab.setColor(sel ? (ClaudeGloss.mix(orbAcc, 0xffffffff, 0.40f) | 0xff000000) : 0x00000000);
            ab.setCornerRadius(px(0.003f));
            accBar.setBackground(ab);
            LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(px(0.0035f), px(0.026f));
            abp.rightMargin = px(0.007f);
            item.addView(accBar, abp);

            ClaudeOrb ic = new ClaudeOrb(a, rIcons[i], orbAcc, 0xffffffff).passive();
            item.addView(ic, new LinearLayout.LayoutParams(px(0.032f), px(0.032f)));

            TextView tv = new TextView(a);
            tv.setText(rTitles[i]);
            tv.setTextColor(0xffffffff);
            tv.setTypeface(menuFont(sel));
            tv.setShadowLayer(4.8f, 0f, 1.2f, 0xeb000000);
            sz(tv, T_NAV);
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tvp = new LinearLayout.LayoutParams(land ? 0 : -2, -2, land ? 1f : 0f);
            tvp.leftMargin = px(0.008f);
            item.addView(tv, tvp);

            item.setTag(Boolean.valueOf(sel));
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchRail(a, tp); }
            });
            item.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, android.view.KeyEvent event) {
                    if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && body != null) {
                        View rf = firstBodyControl();
                        if (rf != null) { rf.requestFocus(); ensureBodyVisible(rf); return true; }
                    }
                    return false;
                }
            });

            LinearLayout.LayoutParams ilp = land
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(-2, -2);
            if (land) ilp.bottomMargin = px(0.006f);
            else ilp.rightMargin = px(0.007f);
            navBox.addView(item, ilp);
        }
    }

    private static void collectFocusable(View v, List<View> out) {
        if (v == null || v.getVisibility() != View.VISIBLE || "nofocus".equals(v.getTag())) return;
        if (v.isFocusable() && (v.isClickable() || v instanceof SeekBar)) {
            out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectFocusable(g.getChildAt(i), out);
        }
    }

    private static View firstBodyControl() {
        if (body == null) return null;
        View first = null;
        for (int i = 0; i < body.getChildCount() && first == null; i++) {
            View c = body.getChildAt(i);
            if (i == 0 && body.getChildCount() > 1 && !(c.isFocusable() && c.isClickable())) continue;
            first = firstFocusable(c);
        }
        if (first == null) first = firstFocusable(body);
        return first;
    }

    private static View activeRailItem() {
        if (navBox == null) return null;
        for (int i = 0; i < navBox.getChildCount(); i++) {
            View c = navBox.getChildAt(i);
            if (Boolean.TRUE.equals(c.getTag())) return c;
        }
        return firstFocusable(navBox);
    }

    private static View lastFocusable(View v) {
        if (v == null) return null;
        List<View> all = new ArrayList<View>();
        collectFocusable(v, all);
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    private static void ensureBodyVisible(View target) {
        if (sv == null || target == null || body == null) return;
        int[] vp = new int[2], sp = new int[2];
        target.getLocationOnScreen(vp);
        sv.getLocationOnScreen(sp);
        int top = vp[1] - sp[1], bot = top + target.getHeight();
        int pad = Math.max(16, target.getHeight() / 2);
        if (top < 0) sv.smoothScrollBy(0, top - pad);
        else if (bot > sv.getHeight()) sv.smoothScrollBy(0, bot - sv.getHeight() + pad);
    }

    private static boolean stepSeekBar(SeekBar sb, int delta) {
        int cur = sb.getProgress();
        int next = Math.max(0, Math.min(sb.getMax(), cur + delta));
        if (next == cur) return false;
        sb.setProgress(next);
        Object valObj = sb.getTag(0x7f0b0052);
        if (valObj instanceof TextView) ((TextView) valObj).setText(next + "%");
        Object cbObj = sb.getTag(0x7f0b0051);
        if (cbObj instanceof SliderCb) ((SliderCb) cbObj).changed(next);
        return true;
    }

    private static boolean isMenuOk(int code) {
        return code == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || code == android.view.KeyEvent.KEYCODE_ENTER
                || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private static boolean isNavOrModalKey(int code) {
        return code == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                || code == android.view.KeyEvent.KEYCODE_DPAD_UP
                || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                || code == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || code == android.view.KeyEvent.KEYCODE_ENTER
                || code == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                || code == android.view.KeyEvent.KEYCODE_PAGE_UP
                || code == android.view.KeyEvent.KEYCODE_PAGE_DOWN
                || code == android.view.KeyEvent.KEYCODE_MOVE_HOME
                || code == android.view.KeyEvent.KEYCODE_MOVE_END
                || code == android.view.KeyEvent.KEYCODE_TAB
                || code == android.view.KeyEvent.KEYCODE_MENU
                || code == android.view.KeyEvent.KEYCODE_BACK
                || code == android.view.KeyEvent.KEYCODE_ESCAPE
                || code == android.view.KeyEvent.KEYCODE_SPACE;
    }

    static boolean handleKey(Activity a, android.view.KeyEvent e) {
        if (!showing() || panel == null) return false;
        int code = e.getKeyCode();
        int action = e.getAction();
        if (action == android.view.KeyEvent.ACTION_UP) {
            if (code == android.view.KeyEvent.KEYCODE_BACK || code == android.view.KeyEvent.KEYCODE_ESCAPE) {
                back(a);
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_MENU) {
                boolean hadDown = menuDownInsideSet;
                menuDownInsideSet = false;
                if (hadDown && !justOpened()) close(a);
                return true;
            }
            return isNavOrModalKey(code);
        }
        if (action != android.view.KeyEvent.ACTION_DOWN) return isNavOrModalKey(code);
        if (code == android.view.KeyEvent.KEYCODE_MENU) {
            if (e.getRepeatCount() == 0) menuDownInsideSet = true;
            return true;
        }
        if (code == android.view.KeyEvent.KEYCODE_BACK || code == android.view.KeyEvent.KEYCODE_ESCAPE) {
            return true;
        }
        if (curPage() == PAGE_PARENT) {
            int pd = (code >= android.view.KeyEvent.KEYCODE_0 && code <= android.view.KeyEvent.KEYCODE_9)
                    ? (code - android.view.KeyEvent.KEYCODE_0)
                    : (code >= android.view.KeyEvent.KEYCODE_NUMPAD_0 && code <= android.view.KeyEvent.KEYCODE_NUMPAD_9)
                    ? (code - android.view.KeyEvent.KEYCODE_NUMPAD_0) : -1;
            if (pd >= 0) {
                if (e.getRepeatCount() == 0 && pinBuf.length() < 4) {
                    pinBuf += String.valueOf(pd);
                    if (pinBuf.length() == 4) handlePinConfirm(a);
                    else render(a);
                }
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DEL || code == android.view.KeyEvent.KEYCODE_FORWARD_DEL) {
                if (e.getRepeatCount() == 0 && pinBuf.length() > 0) {
                    pinBuf = pinBuf.substring(0, pinBuf.length() - 1);
                    render(a);
                }
                return true;
            }
        }
        View f = panel.findFocus();
        if (f == null) {
            View target = firstBodyControl();
            if (target == null) target = activeRailItem();
            if (target == null) target = backV;
            if (target != null) target.requestFocus();
            return true;
        }
        if (isMenuOk(code)) {
            if (e.getRepeatCount() == 0) {
                if (f instanceof SeekBar) {
                    Object tag = f.getTag(0x7f0b0050);
                    if (tag instanceof View.OnClickListener) {
                        ((View.OnClickListener) tag).onClick(f);
                        return true;
                    }
                }
                if (f.isClickable()) {
                    f.performClick();
                    return true;
                }
            }
            return true;
        }
        if (code == android.view.KeyEvent.KEYCODE_PAGE_UP || code == android.view.KeyEvent.KEYCODE_PAGE_DOWN) {
            if (sv != null) {
                int step = Math.max(px(0.18f), Math.round(sv.getHeight() * 0.72f));
                sv.smoothScrollBy(0, code == android.view.KeyEvent.KEYCODE_PAGE_DOWN ? step : -step);
            }
            return true;
        }
        if (navBox != null && RfFocus.isDescendantOf(f, navBox)) {
            if (navBox.getOrientation() == LinearLayout.HORIZONTAL) {
                if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                    View rf = firstBodyControl();
                    if (rf != null) { rf.requestFocus(); ensureBodyVisible(rf); }
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) return true;
                if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                    View nxt = android.view.FocusFinder.getInstance().findNextFocus(navBox, f, View.FOCUS_LEFT);
                    if (nxt != null && nxt != f && RfFocus.isDescendantOf(nxt, navBox)) nxt.requestFocus();
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (f == lastFocusable(navBox)) {
                        if (backV != null) backV.requestFocus();
                    } else {
                        View nxt = android.view.FocusFinder.getInstance().findNextFocus(navBox, f, View.FOCUS_RIGHT);
                        if (nxt != null && nxt != f && RfFocus.isDescendantOf(nxt, navBox)) nxt.requestFocus();
                    }
                    return true;
                }
                return isNavOrModalKey(code);
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                View rf = firstBodyControl();
                if (rf != null) { rf.requestFocus(); ensureBodyVisible(rf); }
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return true;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                if (f != firstFocusable(navBox)) {
                    View nxt = android.view.FocusFinder.getInstance().findNextFocus(navBox, f, View.FOCUS_UP);
                    if (nxt != null && nxt != f && RfFocus.isDescendantOf(nxt, navBox)) nxt.requestFocus();
                }
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                if (f == lastFocusable(navBox)) {
                    if (backV != null) backV.requestFocus();
                } else {
                    View nxt = android.view.FocusFinder.getInstance().findNextFocus(navBox, f, View.FOCUS_DOWN);
                    if (nxt != null && nxt != f && RfFocus.isDescendantOf(nxt, navBox)) nxt.requestFocus();
                }
                return true;
            }
            return isNavOrModalKey(code);
        }
        if (f == backV || f == closeV) {
            if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                View last = lastFocusable(navBox);
                if (last != null) last.requestFocus();
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) return true;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                if (f == closeV && backV != null) backV.requestFocus();
                return true;
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (f == backV && closeV != null) closeV.requestFocus();
                else {
                    View rf = firstBodyControl();
                    if (rf != null) { rf.requestFocus(); ensureBodyVisible(rf); }
                }
                return true;
            }
            return isNavOrModalKey(code);
        }
        if (body != null && RfFocus.isDescendantOf(f, body)) {
            if (f instanceof SeekBar) {
                SeekBar sb = (SeekBar) f;
                if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                    stepSeekBar(sb, 5);
                    return true;
                }
                if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (sb.getProgress() > 0) {
                        stepSeekBar(sb, -5);
                        return true;
                    }
                    View rail = activeRailItem();
                    if (rail != null) rail.requestFocus();
                    return true;
                }
            }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                View left = android.view.FocusFinder.getInstance().findNextFocus(body, f, View.FOCUS_LEFT);
                if (left != null && left != f && RfFocus.isDescendantOf(left, body)) {
                    left.requestFocus();
                    ensureBodyVisible(left);
                } else {
                    View rail = activeRailItem();
                    if (rail != null) rail.requestFocus();
                }
                return true;
            } else if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                View right = android.view.FocusFinder.getInstance().findNextFocus(body, f, View.FOCUS_RIGHT);
                if (right != null && right != f && RfFocus.isDescendantOf(right, body)) {
                    right.requestFocus();
                    ensureBodyVisible(right);
                }
                return true;
            } else if (code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                boolean down = code == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
                View nxt = android.view.FocusFinder.getInstance().findNextFocus(body, f, down ? View.FOCUS_DOWN : View.FOCUS_UP);
                if (nxt == null || nxt == f) {
                    List<View> all = new ArrayList<View>();
                    collectFocusable(body, all);
                    int idx = all.indexOf(f);
                    if (idx >= 0) {
                        int ni = down ? idx + 1 : idx - 1;
                        if (ni >= 0 && ni < all.size()) nxt = all.get(ni);
                    }
                }
                if (nxt != null && nxt != f) {
                    nxt.requestFocus();
                    ensureBodyVisible(nxt);
                }
                return true;
            }
        }
        return isNavOrModalKey(code);
    }

    private static void render(final Activity a) {
        int savedBodyIdx = -1;
        int savedScrollY = sv != null ? sv.getScrollY() : 0;
        boolean navToBody = pendingNavToBody;
        pendingNavToBody = false;
        if (!navToBody && panel != null && body != null) {
            View curF = panel.findFocus();
            if (curF != null && RfFocus.isDescendantOf(curF, body)) {
                List<View> before = new ArrayList<View>();
                collectFocusable(body, before);
                savedBodyIdx = before.indexOf(curF);
            }
        }
        renderInner(a);
        if (panel != null) {
            remoteFriendly(panel);
            final int restoreIdx = savedBodyIdx;
            final int restoreScroll = savedScrollY;
            panel.post(new Runnable() {
                @Override public void run() {
                    if (panel == null) return;
                    if (restoreIdx >= 0 && body != null) {
                        List<View> after = new ArrayList<View>();
                        collectFocusable(body, after);
                        if (!after.isEmpty()) {
                            if (sv != null) sv.scrollTo(0, restoreScroll);
                            after.get(Math.min(restoreIdx, after.size() - 1)).requestFocus();
                            return;
                        }
                    }
                    View f = panel.findFocus();
                    if (f == null && body != null) {
                        View first = firstBodyControl();
                        if (first == null && navBox != null) first = firstFocusable(navBox);
                        if (first != null) first.requestFocus();
                        else if (backV != null) backV.requestFocus();
                    }
                }
            });
        }
    }

    private static View firstFocusable(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE || "nofocus".equals(v.getTag())) return null;
        if (v.isFocusable() && (v.isClickable() || v instanceof SeekBar)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = firstFocusable(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    /** Remote control: every tappable thing in the drawer gets focus, a bright frame and a small grow when focused. */
    static void remoteFriendly(View v) {
        if (v == null || v == layer || v == panel || "nofocus".equals(v.getTag())) {
            if (v == layer || v == panel) noFocusBox(v);
            if (v instanceof ViewGroup && !"nofocus".equals(v.getTag()) || v == panel || v == layer) {
                if (v instanceof ViewGroup) walkRf((ViewGroup) v);
            }
            return;
        }
        if (v.isClickable() && !(v instanceof ScrollView) && !(v instanceof HorizontalScrollView)) {
            v.setFocusable(true);
            if (android.os.Build.VERSION.SDK_INT >= 23 && !(v instanceof SeekBar) && !(v.getForeground() instanceof RfRingDrawable)) {
                v.setForeground(new RfRingDrawable(resolveRadius(v), Math.max(4, px(0.0038f)), v.hasFocus()));
            }
            final View.OnFocusChangeListener prev = v.getOnFocusChangeListener();
            if (!(prev instanceof RfFocus)) v.setOnFocusChangeListener(new RfFocus(prev));
        }
        if (v instanceof ViewGroup) walkRf((ViewGroup) v);
    }

    private static float resolveRadius(View v) {
        Object rTag = v.getTag(TAG_RADIUS);
        if (rTag instanceof Float) return ((Float) rTag).floatValue();
        if (v.getBackground() instanceof GradientDrawable) {
            try { return ((GradientDrawable) v.getBackground()).getCornerRadius(); } catch (Throwable ignore) {}
        } else if (v.getBackground() instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable ld = (android.graphics.drawable.LayerDrawable) v.getBackground();
            if (ld.getNumberOfLayers() > 0 && ld.getDrawable(0) instanceof GradientDrawable) {
                try { return ((GradientDrawable) ld.getDrawable(0)).getCornerRadius(); } catch (Throwable ignore) {}
            }
        }
        return -1f;
    }

    static final class RfRingDrawable extends android.graphics.drawable.Drawable {
        private final float radPref;
        private final int strokeW;
        private boolean focused;
        private final android.graphics.Paint fp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rf = new android.graphics.RectF();
        private final android.graphics.RectF inner = new android.graphics.RectF();
        private final float[] fillStops = new float[] {0f, 0.52f, 1f};
        private android.graphics.LinearGradient shFill, shStroke;
        private int lastL = Integer.MIN_VALUE, lastT, lastW = -1, lastH = -1, lastAcc = 0;
        private float r, rIn, swIn;

        RfRingDrawable(float radPref, int strokeW, boolean focused) {
            this.radPref = radPref;
            this.strokeW = strokeW;
            this.focused = focused;
        }

        void setFocused(boolean on) {
            if (this.focused != on) {
                this.focused = on;
                invalidateSelf();
            }
        }

        @Override public void draw(android.graphics.Canvas c) {
            if (!focused) return;
            android.graphics.Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 2 || h <= 2) return;
            int curAcc = themeAccentAt(curTheme(), pillColorIdx, 0);
            if (w != lastW || h != lastH || b.left != lastL || b.top != lastT || shFill == null || curAcc != lastAcc) {
                lastL = b.left; lastT = b.top; lastW = w; lastH = h; lastAcc = curAcc;
                float maxR = Math.max(12f, Math.min(w, h) * 0.5f);
                float useRad = (radPref > 0f) ? Math.min(radPref, maxR) : maxR;
                r = Math.min(useRad, Math.min(w, h) * 0.5f);
                rf.set(b.left + strokeW * 0.5f, b.top + strokeW * 0.5f, b.right - strokeW * 0.5f, b.bottom - strokeW * 0.5f);
                swIn = Math.max(1.5f, strokeW * 0.35f);
                inner.set(rf.left + strokeW * 0.45f, rf.top + strokeW * 0.45f, rf.right - strokeW * 0.45f, rf.bottom - strokeW * 0.45f);
                rIn = Math.max(2f, r - strokeW * 0.45f);
                int altAcc = ClaudeGloss.mix(curAcc, 0xffffffff, 0.35f) | 0xff000000;
                int hiAcc = ClaudeDomeDrawable.lighter(curAcc, 1.24f) | 0xff000000;
                int[] fillCols = new int[] {0x44ffffff, (0x26 << 24) | (curAcc & 0x00ffffff), (0x30 << 24) | (altAcc & 0x00ffffff)};
                int[] strokeCols = new int[] {0xffffffff, altAcc, curAcc, hiAcc};
                shFill = new android.graphics.LinearGradient(0, rf.top, 0, rf.bottom, fillCols, fillStops, android.graphics.Shader.TileMode.CLAMP);
                shStroke = new android.graphics.LinearGradient(rf.left, rf.top, rf.right, rf.bottom, strokeCols, null, android.graphics.Shader.TileMode.CLAMP);
            }
            fp.setStyle(android.graphics.Paint.Style.FILL);
            fp.setShader(shFill);
            c.drawRoundRect(rf, r, r, fp);
            fp.setStyle(android.graphics.Paint.Style.STROKE);
            fp.setStrokeWidth(strokeW);
            fp.setShader(shStroke);
            c.drawRoundRect(rf, r, r, fp);
            fp.setShader(null);
            fp.setStrokeWidth(swIn);
            fp.setColor(0xd8ffffff);
            c.drawRoundRect(inner, rIn, rIn, fp);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static void walkRf(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) remoteFriendly(g.getChildAt(i));
    }

    private static final class RfFocus implements View.OnFocusChangeListener {
        private final View.OnFocusChangeListener prev;
        RfFocus(View.OnFocusChangeListener prev) { this.prev = prev; }
        @Override public void onFocusChange(final View v, boolean has) {
            if (prev != null) prev.onFocusChange(v, has);
            v.animate().scaleX(has ? 1.028f : 1f).scaleY(has ? 1.028f : 1f).setDuration(110).start();
            if (android.os.Build.VERSION.SDK_INT >= 23 && v.getForeground() instanceof RfRingDrawable) {
                ((RfRingDrawable) v.getForeground()).setFocused(has);
            }
            if (has && sv != null && isDescendantOf(v, body)) {
                int[] p = new int[2], q = new int[2];
                v.getLocationOnScreen(p);
                sv.getLocationOnScreen(q);
                int top = p[1] - q[1], bot = top + v.getHeight();
                if (top < 0) sv.smoothScrollBy(0, top - v.getHeight() / 2);
                else if (bot > sv.getHeight()) sv.smoothScrollBy(0, bot - sv.getHeight() + v.getHeight() / 2);
            }
        }
        private static boolean isDescendantOf(View child, View parent) {
            if (child == null || parent == null) return false;
            android.view.ViewParent p = child.getParent();
            while (p != null) {
                if (p == parent) return true;
                p = p.getParent();
            }
            return false;
        }
    }

    private static void renderInner(Activity a) {

        rowCounter = 0; subCounter = 0; switchCounter = 0;
        if (extraKeepPage) {
            extraKeepPage = false;
        } else {
            extraPage = 0;
        }
        lastOpFrac = drawerOpacity(a) <= 2 ? 0f : Math.max(0f, Math.min(1f, drawerOpacity(a) / 100f));

        if (body == null) return;

        body.removeAllViews();

        int page = curPage();
        syncSecureFlag(a, page == PAGE_PARENT);
        buildLeftRail(a, page);
        addLiveInfo(a);

        GlassSpec gs = activeGlass(a);

        if (titleV != null) {
            titleV.setTextColor(0xffffffff);
            titleV.setShadowLayer(6f, 0f, 1.5f, 0xeb000000);
        }
        styleChromeForTheme(a);
        if (secBadgeV != null) {
            String sc = curSection();
            secBadgeV.setText(sc.isEmpty() ? "S.TV+" : sc);
        }
        if (ramChipV != null) {
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                if (am != null) am.getMemoryInfo(mi);
                ramChipV.setText("RAM " + (mi.availMem / (1024L * 1024L)) + " MB free");
            } catch (Throwable ignore) { ramChipV.setText("RAM OK"); }
        }
        if (spdChipV != null) {
            try {
                long rxMb = Math.max(0L, android.net.TrafficStats.getTotalRxBytes()) / (1024L * 1024L);
                spdChipV.setText("Net " + rxMb + " MB");
            } catch (Throwable ignore) { spdChipV.setText("Net OK"); }
        }

        if (backV != null) {

            backV.setVisibility(View.VISIBLE);

        }

        try {
        switch (page) {

            case PAGE_MODE: pageMode(a); break;

            case PAGE_THEMES: pageThemes(a); break;

            case PAGE_FILTER: pageFilter(a); break;

            case PAGE_PLAYBACK: pagePlayback(a); break;

            case PAGE_IPTV_SECTIONS: pageIptvSections(a); break;

            case PAGE_SERVERS: pageServers(a); break;

            case PAGE_PARENT: pageParent(a); break;

            case PAGE_ABOUT: pageAbout(a); break;

            case PAGE_RADIO_CATS: pageRadioCats(a); break;

            case PAGE_YT: pageYt(a); break;

            case PAGE_JIO: pageJio(a); break;

            case PAGE_SOTT: pageSott(a); break;

            case PAGE_OFFLINE: pageOffline(a); break;

            default: pageMain(a); break;

        }
        } catch (Throwable t) {
            android.util.Log.w("STVSET", "render failed", t);
            try {
                body.removeAllViews();
                stack.clear();
                expandedSection = -1;
                addLiveInfo(a);
                pageMain(a);
            } catch (Throwable t2) {
                android.util.Log.w("STVSET", "main page failed", t2);
            }
        }

    }

    private static void triggerVoiceSearch(final Activity a, final String sec) {
        ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {
            @Override public void onResult(final String text) {
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        String q = text == null ? "" : text.trim();
                        if (q.isEmpty()) return;
                        close(a);
                        ClaudeYt.forceClose(a);
                        ClaudeHome.hide(a);
                        if (ClaudeMode.cur != 5) ClaudeMode.set(a, 5);
                        if (ClaudeMode.cur == 5) ClaudeMode.iptvSearchRun(a, q);
                    }
                });
            }
            @Override public void onError(String msg) {}
        });
    }

    // =========================================================================================================

    // PAGE: MAIN (Quick Navigation + Separated Frosted App Groups)

    // =========================================================================================================

    private static void updateGroupBgs(ViewGroup vg, float f) {
        for (int i = 0; i < vg.getChildCount(); i++) {
            View c = vg.getChildAt(i);
            Object tag = c.getTag();
            if (tag instanceof Integer) {
                c.setBackground(frostedGroupBg((Integer) tag, f));
            }
            Object bTag = c.getTag(0x7f0b0042);
            if (bTag instanceof Integer) {
                c.setBackground(bentoCardBg((Integer) bTag, f));
            }
            Object pSpec = c.getTag(TAG_PILL_SPEC);
            if (pSpec instanceof int[]) {
                int[] sp = (int[]) pSpec;
                c.setBackground(menuPillBg(sp[0], sp[1], sp[2] != 0, sp[3] / 100f));
            }
            if (c instanceof ViewGroup) updateGroupBgs((ViewGroup) c, f);
        }
    }

    private static android.graphics.drawable.Drawable bentoCardBg(int accent, float f) {
        GlassSpec gs = curTheme();
        int pc = pillColorIdx;
        boolean zeroGlass = f <= 0.02f;
        boolean clearCrystal = gs != null && gs.isCrystal && !isDarkCrystal(gs);
        int effAcc = themeAccentAt(gs, pc, Math.abs(accent) % 6);
        int rimA = zeroGlass ? 0x52 : (clearCrystal ? Math.max(0x52, Math.round(0x8E * Math.max(0.55f, f))) : Math.max(0x3E, Math.round(0x88 * f)));
        int[] cols = zeroGlass ? null : themeGroupColors(gs, pc, accent, f, true);
        int rimRgb = ClaudeGloss.mix(effAcc, 0xffffffff, clearCrystal ? 0.52f : 0.35f) & 0x00ffffff;
        return new CrystalGlassSheetDrawable(
                cols,
                px(0.020f),
                zeroGlass ? 0f : f,
                effAcc,
                (Math.min(0xE8, rimA + 0x48) << 24) | 0xffffff,
                (rimA << 24) | rimRgb,
                (Math.max(0x46, rimA) << 24) | (ClaudeGloss.mix(rimRgb, 0xffffff, 0.34f) & 0x00ffffff),
                Math.max(1.2f, px(0.0016f)),
                false,
                gs != null && gs.isCrystal
        );
    }

    /** Helper for New-Era Bento Hero Dashboard cards (Apple tvOS / PS5 Control Center style). */
    private static LinearLayout makeBentoCard(Activity a, int accent, View.OnClickListener onClick) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(px(0.015f), px(0.013f), px(0.015f), px(0.013f));
        card.setTag(0x7f0b0042, Integer.valueOf(accent));
        card.setTag(TAG_RADIUS, Float.valueOf(px(0.020f)));
        card.setBackground(bentoCardBg(accent, drawerOpacity(a) / 100f));
        if (onClick != null) {
            card.setClickable(true);
            card.setOnClickListener(onClick);
        }
        return card;
    }

    private static LinearLayout makeBentoTile(Activity a, int icon, int accent, String title, String sub, View.OnClickListener onClick) {
        GlassSpec gs = activeGlass(a);
        int pc = activePillIdx(a);
        int tileAcc = themeOrbColor(gs, pc, accent, Math.abs(icon));
        LinearLayout tile = makeBentoCard(a, tileAcc, onClick);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setMinimumHeight(hpx(0.062f));
        ClaudeOrb orb = new ClaudeOrb(a, icon, tileAcc, 0xffffffff).passive();
        tile.addView(orb, new LinearLayout.LayoutParams(px(0.040f), px(0.040f)));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(0xffffffff);
        t.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
        t.setTypeface(menuFont(true));
        sz(t, T_ROW);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = new TextView(a);
            s.setText(sub);
            s.setTextColor(0xffe2e8f0);
            s.setShadowLayer(4f, 0f, 1f, 0xeb000000);
            s.setTypeface(menuFont(false));
            sz(s, T_CHIP);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(s);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = px(0.010f);
        tile.addView(col, cp);
        return tile;
    }

    private static void addBentoPair(Activity a, LinearLayout parent, View left, View right) {
        LinearLayout pair = new LinearLayout(a);
        noFocusBox(pair);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.setClipChildren(false);
        pair.setClipToPadding(false);
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, -2, 1f);
        lpL.rightMargin = px(0.008f);
        pair.addView(left, lpL);
        if (right != null) {
            pair.addView(right, new LinearLayout.LayoutParams(0, -2, 1f));
        } else {
            pair.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.bottomMargin = px(0.009f);
        parent.addView(pair, rp);
    }

    private static void pageMain(final Activity a) {

        titleV.setText("Controls & Quick Hub");

        boolean atHome = ClaudeHome.showing();
        final String sec = curSection();

        // 1. NEW-ERA BENTO HERO DASHBOARD: Top 2-Card Telemetry Row (RAM Progress + AdBlock/Engine)
        long availMb = 0L, totalMb = 2048L;
        try {
            android.app.ActivityManager amSys = (android.app.ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            if (amSys != null) {
                amSys.getMemoryInfo(mi);
                availMb = mi.availMem / (1024L * 1024L);
                totalMb = Math.max(512L, mi.totalMem / (1024L * 1024L));
            }
        } catch (Throwable ignore) {}
        if (availMb <= 0L) {
            try { availMb = Math.round(ClaudeStats.ram(a)[0] / (1024f * 1024f)); } catch (Throwable ignore) {}
        }
        float usedFrac = Math.max(0.12f, Math.min(0.95f, 1f - (availMb / (float) totalMb)));

        GlassSpec gs = activeGlass(a);
        int pc = activePillIdx(a);
        int ramAcc = themeAccentAt(gs, pc, 0);
        int ramAccHi = ClaudeGloss.mix(ramAcc, 0xffffffff, 0.65f) | 0xff000000;

        LinearLayout ramCard = makeBentoCard(a, ramAcc, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { ClaudeLife.trim(true); } catch (Throwable ignore) {}
                try { ClaudeStats.clearRam(a); } catch (Throwable ignore) {}
                Toast.makeText(a, "RAM Boosted & Caches Cleaned", Toast.LENGTH_SHORT).show();
                render(a);
            }
        });
        LinearLayout ramTop = new LinearLayout(a);
        ramTop.setOrientation(LinearLayout.HORIZONTAL);
        ramTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView ramLbl = new TextView(a);
        ramLbl.setText("SYSTEM MEMORY");
        ramLbl.setTextColor(ramAccHi);
        ramLbl.setShadowLayer(4f, 0f, 1f, 0xeb000000);
        ramLbl.setTypeface(menuFont(true));
        sz(ramLbl, T_CHIP);
        ramTop.addView(ramLbl, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView ramBoost = new TextView(a);
        ramBoost.setText("BOOST");
        ramBoost.setTextColor(0xffffffff);
        ramBoost.setShadowLayer(4f, 0f, 1f, 0xeb000000);
        ramBoost.setTypeface(menuFont(true));
        sz(ramBoost, T_CHIP);
        ramBoost.setPadding(px(0.010f), px(0.0025f), px(0.010f), px(0.0025f));
        int[] rbCols = themePillColors(gs, pc, 0, true);
        setPillBg(ramBoost, rbCols[0], rbCols[1], true, px(0.014f));
        ramTop.addView(ramBoost);
        ramCard.addView(ramTop);

        TextView ramBig = new TextView(a);
        ramBig.setText(availMb + " MB Free");
        ramBig.setTextColor(0xffffffff);
        ramBig.setShadowLayer(5f, 0f, 1.2f, 0xeb000000);
        ramBig.setTypeface(menuFont(true));
        sz(ramBig, T_TITLE);
        ramBig.setPadding(0, px(0.004f), 0, px(0.006f));
        ramCard.addView(ramBig);

        LinearLayout ramTrack = new LinearLayout(a);
        ramTrack.setOrientation(LinearLayout.HORIZONTAL);
        ramTrack.setWeightSum(1f);
        GradientDrawable rtBg = new GradientDrawable();
        rtBg.setColor((0x44 << 24) | (ClaudeDomeDrawable.darker(ramAcc, 0.35f) & 0x00ffffff));
        rtBg.setCornerRadius(px(0.006f));
        ramTrack.setBackground(rtBg);
        View ramFill = new View(a);
        GradientDrawable rfBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {ClaudeGloss.mix(ramAcc, 0xffffffff, 0.25f) | 0xff000000, ClaudeDomeDrawable.lighter(ramAcc, 1.18f) | 0xff000000});
        rfBg.setCornerRadius(px(0.006f));
        ramFill.setBackground(rfBg);
        float fillWeight = Math.max(0.05f, Math.min(1f, usedFrac));
        ramTrack.addView(ramFill, new LinearLayout.LayoutParams(0, -1, fillWeight));
        ramCard.addView(ramTrack, new LinearLayout.LayoutParams(-1, px(0.007f)));

        boolean abOn = true;
        try { abOn = a.getSharedPreferences("stv_yt_prefs", Context.MODE_PRIVATE).getBoolean("ad_block", true); } catch (Throwable ignore) {}
        final boolean curAb = abOn;
        int netAcc = themeAccentAt(gs, pc, 2);
        int netAccHi = ClaudeGloss.mix(netAcc, 0xffffffff, 0.65f) | 0xff000000;
        LinearLayout netCard = makeBentoCard(a, netAcc, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !curAb;
                try { a.getSharedPreferences("stv_yt_prefs", Context.MODE_PRIVATE).edit().putBoolean("ad_block", next).apply(); } catch (Throwable ignore) {}
                Toast.makeText(a, next ? "AdBlocker Enabled" : "AdBlocker Paused", Toast.LENGTH_SHORT).show();
                render(a);
            }
        });
        LinearLayout netTop = new LinearLayout(a);
        netTop.setOrientation(LinearLayout.HORIZONTAL);
        netTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView netLbl = new TextView(a);
        netLbl.setText("ADBLOCK & ENGINE");
        netLbl.setTextColor(netAccHi);
        netLbl.setShadowLayer(4f, 0f, 1f, 0xeb000000);
        netLbl.setTypeface(menuFont(true));
        sz(netLbl, T_CHIP);
        netTop.addView(netLbl, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView abPill = new TextView(a);
        abPill.setText(curAb ? "ACTIVE" : "PAUSED");
        abPill.setTextColor(0xffffffff);
        abPill.setShadowLayer(4f, 0f, 1f, 0xeb000000);
        abPill.setTypeface(menuFont(true));
        sz(abPill, T_CHIP);
        abPill.setPadding(px(0.010f), px(0.0025f), px(0.010f), px(0.0025f));
        int[] apCols = themePillColors(gs, pc, curAb ? 2 : 4, curAb);
        setPillBg(abPill, apCols[0], apCols[1], curAb, px(0.014f));
        netTop.addView(abPill);
        netCard.addView(netTop);

        TextView netBig = new TextView(a);
        netBig.setText(curAb ? "Zero-Ad Shield" : "AdShield Paused");
        netBig.setTextColor(0xffffffff);
        netBig.setShadowLayer(5f, 0f, 1.2f, 0xeb000000);
        netBig.setTypeface(menuFont(true));
        sz(netBig, T_ROW);
        netBig.setPadding(0, px(0.006f), 0, px(0.004f));
        netCard.addView(netBig);

        long rxMb = 0L;
        try { rxMb = Math.max(0L, android.net.TrafficStats.getTotalRxBytes()) / (1024L * 1024L); } catch (Throwable ignore) {}
        TextView netSub = new TextView(a);
        netSub.setText("Net " + rxMb + " MB  ·  Section: " + (sec.isEmpty() ? "HOME" : sec));
        netSub.setTextColor(0xffe2e8f0);
        netSub.setShadowLayer(4f, 0f, 1f, 0xeb000000);
        netSub.setTypeface(menuFont(false));
        sz(netSub, T_CHIP);
        netCard.addView(netSub);

        addBentoPair(a, body, ramCard, netCard);

        // 2. Quick Action Bento Tiles (Voice Search & Search side-by-side + Return Home when inside a module)
        if (!atHome) {
            row(a, body, ClaudeIcon.HOME, 0xff00d2ff, "Return to S.TV+ Home", "Exit current player to 3D Carousel", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeYt.forceClose(a);
                    ClaudeHome.show(a);
                    bringToFront();
                    render(a);
                }
            });
        }
        addBentoPair(a, body,
                makeBentoTile(a, ClaudeIcon.MIC, 0xffec4899, "Voice Search", "Speak channel or movie", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); triggerVoiceSearch(a, sec); }
                }),
                makeBentoTile(a, ClaudeIcon.SEARCH, 0xff22c55e, "Quick Search", "Find channels & VOD", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        close(a);
                        ClaudeYt.forceClose(a);
                        ClaudeHome.hide(a);
                        if (ClaudeMode.cur != 5) ClaudeMode.set(a, 5);
                        if (ClaudeMode.cur == 5) ClaudeMode.iptvSearch(a);
                    }
                }));

        if (!"IPTV".equals(sec)) {
            Extra ex = EXTRAS.get(sec);
            if (ex != null) {
                int exAcc = themeAccentAt(gs, pc, 1);
                LinearLayout gEx = frostedGroup(a, exAcc);
                groupHeader(a, gEx, ex.title(), exAcc);
                if ("STV".equals(sec)) {
                    buildExtraCapped(a, gEx, ex, EXTRA_PAGE_SIZE, "Channels");
                } else if ("OFFMUSIC".equals(sec) || "OFFVIDEO".equals(sec)) {
                    buildExtraCapped(a, gEx, ex, 40, "Folders");
                } else {
                    ex.build(a, gEx);
                }
                body.addView(gEx);
            }
        }

        // 3. 2-Column Quick Module Bento Grid
        header(a, "Quick Launch Modules");
        addBentoPair(a, body,
                makeBentoTile(a, ClaudeIcon.CHANNELS, 0xff22d3ee, "IPTV+", "Live TV, Movies & EPG", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeMode.set(a, 5); }
                }),
                makeBentoTile(a, ClaudeIcon.DISH, 0xffe11d48, "JioTV+", jioLoggedIn(a) ? "Signed In" : "Sign In", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeMode.set(a, 0); }
                }));
        addBentoPair(a, body,
                makeBentoTile(a, ClaudeIcon.VIDEO, 0xffef4444, "YT TV", ClaudeTv.is(a) ? "Ad-Free TizenTube" : "Ad-Free 4K Web", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.openHome(a); }
                }),
                makeBentoTile(a, ClaudeIcon.POPUP, 0xfff59e0b, "S.OTT+", "26 Streaming Hubs", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeOtt.showLauncher(a); }
                }));
        addBentoPair(a, body,
                makeBentoTile(a, ClaudeIcon.MUSIC, 0xff10b981, "S.Music+", "12 Music & Audio Hubs", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeOnlineMusic.showLauncher(a); }
                }),
                makeBentoTile(a, ClaudeIcon.CINEMA, 0xfff43f5e, "S.CINEMA+", "HD Movies", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeMode.set(a, 8); }
                }));
        addBentoPair(a, body,
                makeBentoTile(a, ClaudeIcon.RADIO, 0xff10b981, "Radio & Music+", "Live FM & Stations", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeMode.set(a, 1); }
                }),
                makeBentoTile(a, ClaudeIcon.GLOBE, 0xffa855f7, "S.TV+", "Free Dish & Web TV", new View.OnClickListener() {
                    @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeMode.set(a, 4); }
                }));

        // 4. Deep Controls & Display Sliders Group
        int ctrlAcc = themeAccentAt(gs, pc, 2);
        LinearLayout gCtrl = frostedGroup(a, ctrlAcc);
        groupHeader(a, gCtrl, "Quick Controls & Guide", ctrlAcc);
        row(a, gCtrl, ClaudeIcon.CHANNELS, 0xff3ddc84, "JioTV Channel List & TV Guide", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0); openJioGuide(a); }
        });
        row(a, gCtrl, ClaudeIcon.GLOBE, 0xff10b981, "IPTV Categories, EPG & Playlists", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_IPTV_SECTIONS); }
        });
        row(a, gCtrl, ClaudeIcon.GEAR, 0xfff97316, "YouTube & AdBlocker Panel", curAb ? "On" : "Off", true, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_YT); }
        });
        row(a, gCtrl, ClaudeIcon.KEY, 0xfff59e0b, "JioTV Account & Digital TV", jioClassic(a) ? "Classic" : "Digital TV", true, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_JIO); }
        });
        body.addView(gCtrl);

        // 5. Themes & Display Sliders Group (with Quick-Access Crystal & Jewel Theme Swatches + Opacity Slider)
        int bvAcc = themeAccentAt(gs, pc, 3);
        LinearLayout gBv = frostedGroup(a, bvAcc);
        groupHeader(a, gBv, "Themes & Display", bvAcc);
        row(a, gBv, ClaudeIcon.HEART, bvAcc, "Themes & Live Weather Sky", activeGlass(a).name, true, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_THEMES); }
        });

        LinearLayout swRow = new LinearLayout(a);
        noFocusBox(swRow);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setClipChildren(false);
        swRow.setClipToPadding(false);
        swRow.setPadding(px(0.004f), px(0.004f), px(0.004f), px(0.008f));
        int swCount = Math.min(6, GLASS_THEMES.length);
        int curGlassIdx = glassIdx(a);
        for (int ti = 0; ti < swCount; ti++) {
            final int tIdx = ti;
            GlassSpec spec = GLASS_THEMES[ti];
            boolean selT = (ti == curGlassIdx);
            TextView sw = new TextView(a);
            sw.setText(shortThemeLabel(spec));
            sw.setTextColor(0xffffffff);
            sw.setShadowLayer(4f, 0f, 1f, 0xeb000000);
            sw.setTypeface(menuFont(selT));
            sz(sw, T_CHIP);
            sw.setGravity(Gravity.CENTER);
            sw.setSingleLine(true);
            sw.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sw.setPadding(px(0.006f), px(0.007f), px(0.006f), px(0.007f));
            int[] swc = themePillColors(spec, 0, ti, selT);
            setPillBg(sw, swc[0], swc[1], selT, px(0.014f));
            sw.setClickable(true);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setGlassTheme(a, tIdx); }
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (ti < swCount - 1) slp.rightMargin = px(0.005f);
            swRow.addView(sw, slp);
        }
        gBv.addView(swRow, new LinearLayout.LayoutParams(-1, -2));

        int curB = 50;
        try {
            float wb = a.getWindow().getAttributes().screenBrightness;
            curB = wb >= 0 ? Math.round(wb * 100) : Math.round(android.provider.Settings.System.getInt(a.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 2.55f);
        } catch (Throwable ignore) {}
        sliderRow(a, gBv, "Brightness", 100, Math.max(5, curB), new SliderCb() {
            @Override public void changed(int v) { setAppBrightness(a, Math.max(5, v)); }
        });

        final android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        final int vmax = am == null ? 15 : Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
        int vcur = am == null ? 0 : am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
        sliderRow(a, gBv, "Volume", 100, Math.round(vcur * 100f / vmax), new SliderCb() {
            @Override public void changed(int v) {
                if (am != null) am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(v * vmax / 100f), 0);
            }
        });

        sliderRow(a, gBv, "Glass Opacity", 100, drawerOpacity(a), new SliderCb() {
            @Override public void changed(int v) { setDrawerOpacity(a, v); }
        });

        body.addView(gBv);
    }

    private static void addModulePill(final Activity a, LinearLayout parent, final int targetM, String name, int icon, int col, int idx, boolean isSel, View.OnClickListener customClick) {
        LinearLayout pill = new LinearLayout(a);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(px(0.050f));
        pill.setPadding(px(0.014f), px(0.008f), px(0.014f), px(0.008f));

        GlassSpec gs = activeGlass(a);
        int pc = activePillIdx(a);
        int[] cols = themePillColors(gs, pc, idx, isSel);
        setPillBg(pill, cols[0], cols[1], isSel, -1f);

        int orbCol = themeOrbColor(gs, pc, col, idx);
        ClaudeOrb orb = new ClaudeOrb(a, icon, orbCol, 0xffffffff).passive();
        pill.addView(orb, new LinearLayout.LayoutParams(px(0.034f), px(0.034f)));

        TextView t = new TextView(a);
        t.setText(name);
        t.setTextColor(0xffffffff);
        t.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
        t.setTypeface(menuFont(isSel));
        sz(t, T_ROW);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.leftMargin = px(0.012f);
        pill.addView(t, tp);

        if (isSel) {
            TextView mark = new TextView(a);
            mark.setText("ACTIVE");
            mark.setTextColor(0xffffffff);
            mark.setShadowLayer(4f, 0f, 1f, 0xeb000000);
            mark.setTypeface(menuFont(true));
            sz(mark, T_CHIP);
            int[] actCols = themePillColors(gs, pc, idx, true);
            setPillBg(mark, actCols[0], actCols[1], true, px(0.014f));
            mark.setPadding(px(0.012f), px(0.004f), px(0.012f), px(0.004f));
            pill.addView(mark);
        }

        pill.setClickable(true);
        pill.setOnClickListener(customClick != null ? customClick : new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeSet.hide(a);
                if (targetM == -3) {
                    ClaudeYt.forceClose(a);
                    ClaudeHome.show(a);
                } else if (targetM == 7) {
                    ClaudeHome.hide(a);
                    ClaudeMode.set(a, 7);
                } else {
                    ClaudeYt.forceClose(a);
                    ClaudeHome.hide(a);
                    ClaudeMode.set(a, targetM);
                }
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(0.008f);
        parent.addView(pill, lp);
    }

    // =========================================================================================================

    // PAGE: SWITCH MODULE (Separated into titled Frosted App Groups)

    // =========================================================================================================

    private static void pageMode(final Activity a) {

        titleV.setText("Modules & Launchers");

        int m = ClaudeMode.cur;
        boolean inYt = ClaudeYt.showing();
        boolean atHome = ClaudeHome.showing();

        // 1. IPTV & Cinema
        LinearLayout gIptv = frostedGroup(a, 0xff38bdf8);
        groupHeader(a, gIptv, "IPTV & Cinema", 0xff38bdf8);
        addModulePill(a, gIptv, 5, "IPTV+ (Live TV, Movies, Series & EPG)", ClaudeIcon.CHANNELS, 0xff38bdf8, 0, !atHome && !inYt && m == 5, null);
        addModulePill(a, gIptv, 8, "S.CINEMA+ (HD Movies)", ClaudeIcon.CINEMA, 0xffe11d48, 1, !atHome && !inYt && m == 8, null);
        body.addView(gIptv);

        // 2. YTTV
        LinearLayout gYt = frostedGroup(a, 0xffff3d71);
        groupHeader(a, gYt, "YTTV (YouTube & Music)", 0xffff3d71);
        addModulePill(a, gYt, 7, ClaudeTv.is(a) ? "YT TV+ (Native YouTube Home)" : "YouTube (Ad-Free 4K)", ClaudeIcon.VIDEO, 0xffff3d71, 2, inYt, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.openHome(a); }
        });
        addModulePill(a, gYt, 7, ClaudeTv.is(a) ? "YT Music (Native Audio & Playlists)" : "YouTube Music (Ad-Free)", ClaudeIcon.MUSIC, 0xff06b6d4, 3, false, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.openMusic(a); }
        });
        body.addView(gYt);

        // 3. JioTV
        LinearLayout gJio = frostedGroup(a, 0xffff3550);
        groupHeader(a, gJio, "JioTV", 0xffff3550);
        addModulePill(a, gJio, 0, "Jio TV+ (Official Live Lineup)", ClaudeIcon.DISH, 0xffff3550, 4, !atHome && !inYt && m == 0, null);
        addModulePill(a, gJio, 4, "S.TV+ (Free Dish & Web TV)", ClaudeIcon.GLOBE, 0xffa855f7, 5, !atHome && !inYt && (m == 3 || m == 4), null);
        body.addView(gJio);

        // 4. S.OTT+ & S.Music+
        LinearLayout gOtt = frostedGroup(a, 0xfff59e0b);
        groupHeader(a, gOtt, "S.OTT+ Platforms", 0xfff59e0b);
        addModulePill(a, gOtt, 11, "S.OTT+ Hub (26 Video Platforms)", ClaudeIcon.POPUP, 0xfff59e0b, 6, !atHome && !inYt && m == 11, null);
        addModulePill(a, gOtt, 11, "JioHotstar", ClaudeIcon.PLAY, 0xff3b82f6, 7, false, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeOtt.openAppByName(a, "JioHotstar"); }
        });
        addModulePill(a, gOtt, 11, "Netflix", ClaudeIcon.PLAY, 0xffe50914, 8, false, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeOtt.openAppByName(a, "Netflix"); }
        });
        body.addView(gOtt);

        // 5. S.Music+, Radio & Offline
        LinearLayout gMus = frostedGroup(a, 0xff10b981);
        groupHeader(a, gMus, "S.Music+, Radio & Offline", 0xff10b981);
        addModulePill(a, gMus, 12, "S.Music+ Hub (12 Music Platforms)", ClaudeIcon.MUSIC, 0xff10b981, 9, !atHome && !inYt && m == 12, null);
        addModulePill(a, gMus, 12, "Spotify", ClaudeIcon.MUSIC, 0xff1db954, 9, false, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeOnlineMusic.openAppByName(a, "Spotify"); }
        });
        addModulePill(a, gMus, 12, "JioSaavn", ClaudeIcon.MUSIC, 0xff2dd4bf, 9, false, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeYt.forceClose(a); ClaudeHome.hide(a); ClaudeOnlineMusic.openAppByName(a, "JioSaavn"); }
        });
        addModulePill(a, gMus, 1, "Live Radio & Music+", ClaudeIcon.RADIO, 0xff3ddc84, 9, !atHome && !inYt && (m == 1 || m == 2), null);
        addModulePill(a, gMus, 9, "Music Player+ (Offline Audio)", ClaudeIcon.AUDIO, 0xff06b6d4, 10, !atHome && !inYt && m == 9, null);
        addModulePill(a, gMus, 10, "Video Player+ (4K MKV & Local)", ClaudeIcon.VIDEO, 0xff8b5cf6, 11, !atHome && !inYt && m == 10, null);
        body.addView(gMus);

        // 6. Themes & Home
        LinearLayout gTh = frostedGroup(a, 0xffec4899);
        groupHeader(a, gTh, "Themes & Home", 0xffec4899);
        addModulePill(a, gTh, -3, "Home Dashboard (3D Carousel & Widgets)", ClaudeIcon.HOME, 0xff00d2ff, 13, atHome, null);
        addModulePill(a, gTh, -1, "Themes & Live Weather Preview", ClaudeIcon.HEART, 0xffec4899, 14, false, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_THEMES); }
        });
        body.addView(gTh);

    }

    // =========================================================================================================

    // PAGE: YOUTUBE & YTTV

    // =========================================================================================================

    private static void pageYt(final Activity a) {
        titleV.setText("YouTube & YTTV");
        boolean signed = ClaudeYt.isSignedIn();
        String cStats = ClaudeYt.cacheStats();

        LinearLayout gStat = frostedGroup(a, 0xffef4444);
        groupHeader(a, gStat, "Account & Cache", 0xffef4444);
        row(a, gStat, ClaudeIcon.KEY, 0xff10b981, signed ? "Switch Google Account" : "Google Sign-In", signed ? "Signed In" : "Guest", true, new View.OnClickListener() {
            @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.signIn(a); }
        });
        row(a, gStat, ClaudeIcon.UPDATE, 0xfff59e0b, "Clear YT Cache", cStats, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeYt.clearCache(a);
                Toast.makeText(a, "YT feed & thumbnail cache cleared", Toast.LENGTH_SHORT).show();
                render(a);
            }
        });
        row(a, gStat, ClaudeIcon.STOP, 0xffe11d48, "Stop YouTube Playback", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeYt.stopPlayback();
                Toast.makeText(a, "YouTube playback stopped", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(gStat);

        LinearLayout gFeeds = frostedGroup(a, 0xff06b6d4);
        groupHeader(a, gFeeds, "Native Feeds & Playback Controls", 0xff06b6d4);
        Extra ytEx = EXTRAS.get("YT");
        if (ytEx != null) {
            ytEx.build(a, gFeeds);
            dedupGroupRows(gFeeds, "google account", "clear yt cache");
        } else {
            row(a, gFeeds, ClaudeIcon.HOME, 0xffef4444, "YouTube (Banana)", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.openHome(a); }
            });
            row(a, gFeeds, ClaudeIcon.MUSIC, 0xff06b6d4, "YT Music", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.openMusic(a); }
            });
            row(a, gFeeds, ClaudeIcon.ABOUT, 0xff8b5cf6, "You / Signed-In Library", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) { close(a); ClaudeHome.hide(a); ClaudeYt.openYou(a); }
            });
        }
        body.addView(gFeeds);
    }

    private static void dedupGroupRows(LinearLayout g, String... blocked) {
        if (g == null || blocked == null) return;
        for (int i = g.getChildCount() - 1; i >= 1; i--) {
            View child = g.getChildAt(i);
            if (rowMatchesText(child, blocked)) g.removeViewAt(i);
        }
    }

    private static boolean rowMatchesText(View v, String... needles) {
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            if (cs != null) {
                String low = cs.toString().toLowerCase(java.util.Locale.US);
                for (String n : needles) {
                    if (low.contains(n)) return true;
                }
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (rowMatchesText(vg.getChildAt(i), needles)) return true;
            }
        }
        return false;
    }

    // =========================================================================================================

    // PAGE: JIOTV

    // =========================================================================================================

    private static void pageJio(final Activity a) {
        titleV.setText("JioTV Controls & Account");
        boolean loggedIn = jioLoggedIn(a);

        LinearLayout gLive = frostedGroup(a, 0xffe11d48);
        groupHeader(a, gLive, "Live TV & Programme Guide", 0xffe11d48);
        row(a, gLive, ClaudeIcon.DISH, 0xffe11d48, "JioTV+", ClaudeMode.cur == 0 ? "Active" : "Live TV", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 0);
            }
        });
        row(a, gLive, ClaudeIcon.CHANNELS, 0xff3ddc84, "Channel List & TV Guide", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                openJioGuide(a);
            }
        });
        row(a, gLive, ClaudeIcon.NEXT, 0xff38bdf8, "Next Channel (CH+)", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                ClaudeX.stepChannel(a, 1);
            }
        });
        row(a, gLive, ClaudeIcon.PREV, 0xff8b5cf6, "Previous Channel (CH-)", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                ClaudeX.stepChannel(a, -1);
            }
        });
        row(a, gLive, ClaudeIcon.VIDEO, 0xffff3d71, "Audio & Subtitles", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                try {
                    Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeSettings").getMethod("audio", Activity.class).invoke(null, a);
                } catch (Throwable e) {
                    Toast.makeText(a, "Open a JioTV channel first", Toast.LENGTH_SHORT).show();
                }
            }
        });
        body.addView(gLive);

        LinearLayout gPlay = frostedGroup(a, 0xff38bdf8);
        groupHeader(a, gPlay, "Screen Ratio, Quality & Speed", 0xff38bdf8);
        addJioSubLabel(a, gPlay, "Screen Ratio");
        final int curRatio = getJioRatio(a);
        LinearLayout ratioRow = new LinearLayout(a);
        ratioRow.setOrientation(LinearLayout.HORIZONTAL);
        ratioRow.setPadding(px(0.004f), px(0.002f), px(0.004f), px(0.008f));
        final String[] ratios = {"Fit", "Stretch", "Zoom"};
        GlassSpec jGs = activeGlass(a);
        int jPc = activePillIdx(a);
        for (int ri = 0; ri < ratios.length; ri++) {
            final int rIdx = ri;
            final boolean rSel = (ri == curRatio);
            TextView rb = new TextView(a);
            rb.setText(ratios[ri]);
            rb.setTextColor(0xffffffff);
            rb.setGravity(Gravity.CENTER);
            rb.setTypeface(menuFont(true));
            rb.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
            sz(rb, T_BUTTON);
            rb.setPadding(px(0.012f), px(0.009f), px(0.012f), px(0.009f));
            int[] rc = themePillColors(jGs, jPc, ri, rSel);
            setPillBg(rb, rc[0], rc[1], rSel, px(0.018f));
            rb.setClickable(true);
            rb.setFocusable(true);
            rb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    setJioRatio(a, rIdx);
                    Toast.makeText(a, "JioTV Ratio: " + ratios[rIdx], Toast.LENGTH_SHORT).show();
                    if (showing()) render(a);
                }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (ri < ratios.length - 1) rlp.rightMargin = px(0.008f);
            ratioRow.addView(rb, rlp);
        }
        gPlay.addView(ratioRow);
        addJioChipsBlock(a, gPlay, "Quality", "Auto (4K)|1080p|720p|480p", 0, 0xff22d3ee);
        addJioChipsBlock(a, gPlay, "Playback Speed", "0.5x|1x|1.25x|1.5x|2x", 2, 0xffa855f7);
        body.addView(gPlay);

        LinearLayout gJioFilt = frostedGroup(a, 0xff10b981);
        groupHeader(a, gJioFilt, "Language, Category & Channel Bar", 0xff10b981);
        String jLangs = jioSettingsField("LANGS");
        String jCats = jioSettingsField("CATS");
        String jPoss = jioSettingsField("POSS");
        if (!jLangs.isEmpty()) addJioChipsBlock(a, gJioFilt, "Language (Tap Several)", jLangs, 3, 0xff10b981);
        if (!jCats.isEmpty()) addJioChipsBlock(a, gJioFilt, "Category (Tap Several)", jCats, 4, 0xff38bdf8);
        if (!jPoss.isEmpty()) addJioChipsBlock(a, gJioFilt, "Channel Bar Position", jPoss, 5, 0xfff59e0b);
        if (gJioFilt.getChildCount() > 1) body.addView(gJioFilt);

        LinearLayout gAcc = frostedGroup(a, 0xfff59e0b);
        groupHeader(a, gAcc, "Jio Account & Sign-In", 0xfff59e0b);
        row(a, gAcc, ClaudeIcon.LOCK, loggedIn ? 0xff10b981 : 0xfff59e0b,
                "Jio Session Status", loggedIn ? "Signed In" : "Logged Out", false, null);
        row(a, gAcc, ClaudeIcon.KEY, 0xff22d3ee, "JioTV Login / OTP Sign-In", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                ClaudeX.cancelPromptLogin();
                ClaudeJioPad.resetBuffers();
                ClaudeX.showJioTvLogin(a);
            }
        });
        row(a, gAcc, ClaudeIcon.GUIDE, 0xffa855f7, "Switch Jio Account (Web OTP)", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                ClaudeX.showJioLogin(a);
            }
        });
        row(a, gAcc, ClaudeIcon.UPDATE, 0xff10b981, "Re-Sync Jio Channels & Auth", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(a, "Syncing Jio account & lineup...", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override public void run() {
                        final boolean ok = ClaudeX.syncJioPlatformAndSubs(a, true);
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(a, ok ? "Jio lineup synced" : "Jio sign-in required or offline", Toast.LENGTH_SHORT).show();
                                if (showing()) render(a);
                            }
                        });
                    }
                }, "jio-sync").start();
            }
        });
        row(a, gAcc, ClaudeIcon.LOGOUT, 0xffff453a, "JioTV Logout", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 0) ClaudeMode.set(a, 0);
                ClaudeX.doLogout(a);
            }
        });
        body.addView(gAcc, 0);
    }

    private static void addJioSubLabel(Activity a, LinearLayout parent, String text) {
        TextView lbl = new TextView(a);
        lbl.setText(text);
        lbl.setTextColor(0xffbae6fd);
        lbl.setShadowLayer(4f, 0f, 1f, 0xdd000000);
        mf(lbl, T_HEADER, true);
        lbl.setPadding(px(0.006f), px(0.006f), px(0.006f), px(0.004f));
        parent.addView(lbl);
    }

    private static int getJioRatio(Context c) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("stv_ui", Context.MODE_PRIVATE);
            if (!sp.getBoolean("jio_ratio_stretch_v1", false)) return 1;     // ClaudeX migrates the old Fit default to Stretch
            return Math.max(0, Math.min(2, sp.getInt("jio_ratio", 1)));
        } catch (Throwable ignore) {
            return 1;
        }
    }

    private static void setJioRatio(Activity a, int mode) {
        int m = Math.max(0, Math.min(2, mode));
        try {
            a.getSharedPreferences("stv_ui", Context.MODE_PRIVATE).edit()
                    .putInt("jio_ratio", m)
                    .putBoolean("jio_ratio_stretch_v1", true)
                    .apply();
        } catch (Throwable ignore) {}
        try {
            Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeX")
                    .getMethod("setJioResizeMode", Activity.class, int.class)
                    .invoke(null, a, m);
        } catch (Throwable ignore) {}
        try {
            View chips = (View) Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeSettings")
                    .getMethod("chips", Context.class, String.class, int.class)
                    .invoke(null, a, "Fit|Stretch|Zoom", 1);
            if (chips != null) {
                List<View> btns = new ArrayList<View>();
                collectClickableLeaves(chips, btns);
                if (m < btns.size()) btns.get(m).performClick();
            }
        } catch (Throwable ignore) {}
    }

    private static void collectClickableLeaves(View v, List<View> out) {
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) collectClickableLeaves(vg.getChildAt(i), out);
        } else if (v != null && v.isClickable()) {
            out.add(v);
        }
    }

    private static String jioSettingsField(String name) {
        try {
            Object val = Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeSettings").getField(name).get(null);
            return val != null ? val.toString() : "";
        } catch (Throwable ignore) {
            return "";
        }
    }

    private static void addJioChipsBlock(Activity a, LinearLayout parent, String label, String options, int kind, final int accent) {
        try {
            final View chips = (View) Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeSettings")
                    .getMethod("chips", Context.class, String.class, int.class)
                    .invoke(null, a, options, kind);
            if (chips == null) return;
            addJioSubLabel(a, parent, label);
            polishJioChips(chips, chips, accent, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = px(0.006f);
            parent.addView(chips, lp);
        } catch (Throwable ignore) {}
    }

    private static void polishJioChips(final View root, View v, final int accent, boolean wireListeners) {
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) polishJioChips(root, vg.getChildAt(i), accent, wireListeners);
            return;
        }
        if (!(v instanceof TextView) || !v.isClickable()) return;
        final TextView tv = (TextView) v;
        android.graphics.drawable.Drawable bg = tv.getBackground();
        boolean sel = tv.isSelected();
        int c1 = accent, c2 = ClaudeDomeDrawable.lighter(accent, 1.2f);
        if (bg instanceof ClaudeDomeDrawable) {
            try {
                java.lang.reflect.Field fc = ClaudeDomeDrawable.class.getDeclaredField("checked");
                fc.setAccessible(true);
                sel = fc.getBoolean(bg);
                java.lang.reflect.Field f1 = ClaudeDomeDrawable.class.getDeclaredField("c1");
                f1.setAccessible(true);
                int dc1 = f1.getInt(bg);
                if (sel && (dc1 & 0x00ffffff) != 0x6b7280) c1 = dc1 | 0xe6000000;
            } catch (Throwable ignore) {}
        }
        tv.setTextColor(0xffffffff);
        tv.setTypeface(menuFont(sel));
        tv.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
        ViewGroup.LayoutParams tlp = tv.getLayoutParams();
        if (tlp instanceof LinearLayout.LayoutParams && tlp.width == 156) {
            tlp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            tv.setMinWidth(Math.max(156, px(0.082f)));
            tv.setLayoutParams(tlp);
        }
        if (bg instanceof ClaudeDomeDrawable || !(bg instanceof android.graphics.drawable.LayerDrawable)) {
            int[] chipCols = themePillColors(curTheme(), pillColorIdx, sel ? 1 : 0, sel);
            setPillBg(tv, chipCols[0], chipCols[1], sel, px(0.016f));
        }
        if (wireListeners) {
            tv.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View vw, android.view.MotionEvent ev) {
                    if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && ev.getX() >= -20f && ev.getY() >= -20f
                            && ev.getX() <= vw.getWidth() + 20f && ev.getY() <= vw.getHeight() + 20f) {
                        root.postDelayed(new Runnable() {
                            @Override public void run() { polishJioChips(root, root, accent, false); }
                        }, 60);
                    }
                    return false;
                }
            });
            tv.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View vw, int keyCode, android.view.KeyEvent ev) {
                    if (ev.getAction() == android.view.KeyEvent.ACTION_UP
                            && (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER || keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                        root.postDelayed(new Runnable() {
                            @Override public void run() { polishJioChips(root, root, accent, false); }
                        }, 60);
                    }
                    return false;
                }
            });
        }
    }

    // =========================================================================================================

    // PAGE: S.TV / S.OTT & CINEMA

    // =========================================================================================================

    private static void pageSott(final Activity a) {
        titleV.setText("S.OTT+, S.Music+ & S.CINEMA+");

        LinearLayout gHub = frostedGroup(a, 0xfff59e0b);
        groupHeader(a, gHub, "Hubs & Cinema", 0xfff59e0b);
        row(a, gHub, ClaudeIcon.POPUP, 0xfff59e0b, "S.OTT+ Launcher", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeOtt.showLauncher(a);
            }
        });
        row(a, gHub, ClaudeIcon.MUSIC, 0xff10b981, "S.Music+ Launcher", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeOnlineMusic.showLauncher(a);
            }
        });
        row(a, gHub, ClaudeIcon.CINEMA, 0xffe11d48, "S.CINEMA+ (HD Movies)", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 8);
            }
        });
        row(a, gHub, ClaudeIcon.GLOBE, 0xffa855f7, "S.TV+ Free Dish", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 4);
            }
        });
        body.addView(gHub);

        int count = ClaudeOtt.appCount();
        int curOtt = ClaudeOtt.currentAppIndex();

        LinearLayout gOtt = frostedGroup(a, 0xff3b82f6);
        groupHeader(a, gOtt, "S.OTT+ Video Platforms", 0xff3b82f6);
        for (int i = 0; i < count; i++) {
            final int appIdx = i;
            final String appName = ClaudeOtt.appName(i);
            boolean active = ClaudeMode.cur == 11 && i == curOtt;
            check(a, gOtt, appName, active ? "Active" : ClaudeOtt.appTag(i), active, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    close(a);
                    ClaudeYt.forceClose(a);
                    ClaudeHome.hide(a);
                    ClaudeOtt.openApp(a, appIdx);
                }
            });
        }
        body.addView(gOtt);

        int mCount = ClaudeOnlineMusic.appCount();
        int curMus = ClaudeOnlineMusic.currentAppIndex();
        LinearLayout gMus = frostedGroup(a, 0xff10b981);
        groupHeader(a, gMus, "S.Music+ Platforms", 0xff10b981);
        for (int i = 0; i < mCount; i++) {
            final int appIdx = i;
            final String appName = ClaudeOnlineMusic.appName(i);
            boolean active = ClaudeMode.cur == 12 && i == curMus;
            check(a, gMus, appName, active ? "Active" : ClaudeOnlineMusic.appTag(i), active, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    close(a);
                    ClaudeYt.forceClose(a);
                    ClaudeHome.hide(a);
                    ClaudeOnlineMusic.openApp(a, appIdx);
                }
            });
        }
        body.addView(gMus);

        Extra stvEx = EXTRAS.get("STV");
        if (stvEx != null) {
            LinearLayout gStv = frostedGroup(a, 0xffa855f7);
            groupHeader(a, gStv, "S.TV Free Dish Channels", 0xffa855f7);
            buildExtraCapped(a, gStv, stvEx, EXTRA_PAGE_SIZE, "Channels");
            body.addView(gStv);
        }
    }

    // =========================================================================================================

    // PAGE: OFFLINE PLAYER+ (Music Player+ & Video Player+)

    // =========================================================================================================

    private static void pageOffline(final Activity a) {
        titleV.setText("Offline Player+ (Audio & Video)");
        try {
            Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeOfflineMusic");
            Class.forName("com.jio.jioplay.jiotvplustwo.ClaudeOfflineVideo");
        } catch (Throwable ignore) {}

        LinearLayout gMus = frostedGroup(a, 0xff06b6d4);
        groupHeader(a, gMus, "Music Player+ (Device Audio & Folders)", 0xff06b6d4);
        row(a, gMus, ClaudeIcon.MUSIC, 0xff06b6d4, "Music Player+", ClaudeOfflineMusic.playingNow() ? "Playing" : null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 9);
            }
        });
        row(a, gMus, ClaudeIcon.PLAY, 0xff10b981,
                ClaudeOfflineMusic.playingNow() ? "Pause Offline Music" : "Play Offline Music",
                ClaudeOfflineMusic.hasSession() ? ClaudeOfflineMusic.currentTitle() : null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeOfflineMusic.togglePlayPause(a);
                render(a);
            }
        });
        row(a, gMus, ClaudeIcon.PREV, 0xff38bdf8, "Previous Track", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeOfflineMusic.playPrev(a);
                render(a);
            }
        });
        row(a, gMus, ClaudeIcon.NEXT, 0xffa855f7, "Next Track", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeOfflineMusic.playNext(a);
                render(a);
            }
        });
        Extra omEx = EXTRAS.get("OFFMUSIC");
        if (omEx != null) buildExtraCapped(a, gMus, omEx, 40, "Folders");
        body.addView(gMus);

        LinearLayout gVid = frostedGroup(a, 0xff8b5cf6);
        groupHeader(a, gVid, "Video Player+ (4K MKV & Local Folders)", 0xff8b5cf6);
        row(a, gVid, ClaudeIcon.VIDEO, 0xff8b5cf6, "Video Player+", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 10);
            }
        });
        Extra ovEx = EXTRAS.get("OFFVIDEO");
        if (ovEx != null) buildExtraCapped(a, gVid, ovEx, 40, "Folders");
        body.addView(gVid);
    }

    // =========================================================================================================

    // PAGE: THEMES, LIVE SKY & WEATHER

    // =========================================================================================================

    private static void pageThemes(final Activity a) {

        titleV.setText("Themes & Weather");

        final GlassSpec activeGs = activeGlass(a);

        // 1. Live Animated Sun / Moon / Clouds / Rain Sky Preview
        LinearLayout gPreview = frostedGroup(a, activeGs.accent);
        groupHeader(a, gPreview, "Live Animated Sky · " + ClaudeWeather.currentPlace(), activeGs.accent);
        FrameLayout skyWrap = new FrameLayout(a);
        skyWrap.setTag("nofocus");
        skyWrap.setPadding(px(0.004f), px(0.002f), px(0.004f), px(0.006f));
        ClaudeWeather liveWeather = new ClaudeWeather(a, true);
        liveWeather.setTag("nofocus");
        skyWrap.addView(liveWeather, new FrameLayout.LayoutParams(-1, -2));
        gPreview.addView(skyWrap, new LinearLayout.LayoutParams(-1, -2));
        body.addView(gPreview);

        // 2. Weather Visibility & 120 Weather Themes
        LinearLayout gWeather = frostedGroup(a, 0xff38bdf8);
        groupHeader(a, gWeather, "Weather & Sky Overlay Themes", 0xff38bdf8);
        ClaudeWeather.buildSettings(a, gWeather);
        body.addView(gWeather);

        // 3. 24 Live Glass Themes (re-theme Home cards, Wallpaper & Menu immediately)
        header(a, GLASS_THEMES.length + " Live Glass Themes");

        // Filter chips row

        ModalHorizontalScrollView hsv = new ModalHorizontalScrollView(a);

        hsv.setHorizontalScrollBarEnabled(false);

        LinearLayout chipRow = new LinearLayout(a);

        chipRow.setOrientation(LinearLayout.HORIZONTAL);

        chipRow.setPadding(px(0.006f), px(0.004f), px(0.006f), px(0.008f));



        final String[] filterNames = {
            "All (" + GLASS_THEMES.length + ")",
            "Crystal Mirror (" + kindCount("glass") + ")",
            "Jewel Glass (" + kindCount("dark") + ")",
            "Vivid (" + kindCount("vivid") + ")",
            "Pastel Crystal (" + kindCount("light") + ")"
        };

        final String[] filterKeys = {"All", "glass", "dark", "vivid", "light"};

        int curPcThemes = activePillIdx(a);

        for (int fi = 0; fi < filterNames.length; fi++) {

            final String fName = filterNames[fi];

            final String fKey = filterKeys[fi];

            final boolean sel = fKey.equalsIgnoreCase(themeFilter);



            TextView chip = new TextView(a);

            chip.setText(fName);

            chip.setTextColor(0xffffffff);

            chip.setShadowLayer(4.5f, 0f, 1f, 0xeb000000);

            chip.setTypeface(menuFont(sel));

            sz(chip, T_CHIP);

            chip.setPadding(px(0.018f), px(0.009f), px(0.018f), px(0.009f));

            int[] fc = themePillColors(activeGs, curPcThemes, fi, sel);
            setPillBg(chip, fc[0], fc[1], sel, -1f);



            chip.setClickable(true);

            chip.setOnClickListener(new View.OnClickListener() {

                @Override public void onClick(View v) {

                    themeFilter = fKey;

                    render(a);

                }

            });



            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);

            lp.rightMargin = px(0.008f);

            chipRow.addView(chip, lp);

        }

        hsv.addView(chipRow);

        body.addView(hsv);



        // Filter themes list

        List<Integer> matched = new ArrayList<Integer>();

        for (int i = 0; i < GLASS_THEMES.length; i++) {

            if ("All".equalsIgnoreCase(themeFilter) || GLASS_THEMES[i].kind.equalsIgnoreCase(themeFilter)) {

                matched.add(i);

            }

        }



        LinearLayout gGrid = new LinearLayout(a);

        gGrid.setOrientation(LinearLayout.VERTICAL);

        gGrid.setPadding(0, px(0.008f), 0, px(0.012f));



        int curTheme = glassIdx(a);

        for (int i = 0; i < matched.size(); i += 2) {

            LinearLayout rowPair = new LinearLayout(a);

            rowPair.setOrientation(LinearLayout.HORIZONTAL);

            LinearLayout.LayoutParams rpp = new LinearLayout.LayoutParams(-1, -2);

            rpp.bottomMargin = px(0.008f);



            for (int col = 0; col < 2; col++) {

                if (i + col >= matched.size()) {

                    View spacer = new View(a);

                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);

                    rowPair.addView(spacer, sp);

                    continue;

                }

                final int idx = matched.get(i + col);

                final GlassSpec gs = GLASS_THEMES[idx];

                final boolean sel = (idx == curTheme);



                LinearLayout pill = new LinearLayout(a);

                pill.setOrientation(LinearLayout.HORIZONTAL);

                pill.setGravity(Gravity.CENTER_VERTICAL);

                pill.setMinimumHeight(px(0.048f));

                pill.setPadding(px(0.012f), px(0.008f), px(0.012f), px(0.008f));



                // Cohesive preview tint matched to each theme without static rainbow fills
                int[] cardCols = themePillColors(gs, 0, idx, sel);
                setPillBg(pill, cardCols[0], cardCols[1], sel, -1f);



                // Circular Gradient Swatch

                View swatch = new View(a);

                GradientDrawable sbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, gs.gradientColors);

                sbg.setShape(GradientDrawable.OVAL);

                sbg.setStroke(px(0.002f), 0xeeffffff);

                swatch.setBackground(sbg);

                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(px(0.026f), px(0.026f));

                sp.rightMargin = px(0.010f);

                pill.addView(swatch, sp);



                TextView t = new TextView(a);

                t.setText(gs.name);

                t.setTextColor(0xffffffff);

                t.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);

                t.setTypeface(menuFont(sel));

                t.setSingleLine(true);

                t.setEllipsize(android.text.TextUtils.TruncateAt.END);

                sz(t, T_CHIP);

                pill.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));



                if (sel) {

                    TextView mark = new TextView(a);

                    mark.setText("\u2713");

                    mark.setTextColor(0xffffffff);

                    mark.setShadowLayer(4f, 0f, 1f, 0xeb000000);

                    mark.setTypeface(menuFont(true));

                    sz(mark, 0.016f);

                    pill.addView(mark);

                }



                pill.setClickable(true);

                pill.setOnClickListener(new View.OnClickListener() {

                    @Override public void onClick(View v) {

                        setGlassTheme(a, idx);

                    }

                });



                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);

                if (col == 0) cp.rightMargin = px(0.006f);

                else cp.leftMargin = px(0.006f);

                rowPair.addView(pill, cp);

            }

            gGrid.addView(rowPair, rpp);

        }

        body.addView(gGrid);

        // 4. Home Wallpaper Sync / Presets
        int wallAcc = themeAccentAt(activeGs, curPcThemes, 0);
        LinearLayout gWall = frostedGroup(a, wallAcc);
        groupHeader(a, gWall, "Home Wallpaper", wallAcc);
        final int curG = ClaudeHome.homeGrad(a);
        check(a, gWall, "Glass Theme Wallpaper", curG < 0 ? "Active" : "", curG < 0, new View.OnClickListener() {
            @Override public void onClick(View v) { ClaudeHome.setHomeGrad(a, -1); }
        });
        for (int i = 0; i < ClaudeHome.HOME_GRAD_NAMES.length; i++) {
            final int gi = i;
            check(a, gWall, ClaudeHome.HOME_GRAD_NAMES[i], curG == i ? "Active" : "", curG == i, new View.OnClickListener() {
                @Override public void onClick(View v) { ClaudeHome.setHomeGrad(a, gi); }
            });
        }
        body.addView(gWall);

        // 3D Pipeline Pill Color Swatches

        header(a, "3D Pipeline Pill Accent Color");

        ModalHorizontalScrollView hsvPill = new ModalHorizontalScrollView(a);

        hsvPill.setHorizontalScrollBarEnabled(false);

        LinearLayout pillRow = new LinearLayout(a);

        pillRow.setOrientation(LinearLayout.HORIZONTAL);

        pillRow.setPadding(px(0.006f), px(0.004f), px(0.006f), px(0.012f));



        final int curPc = getPillColorIdx(a);

        for (int pci = 0; pci < PILL_COLOR_NAMES.length; pci++) {

            final int pIdx = pci;

            final boolean pSel = (pci == curPc);

            TextView pChip = new TextView(a);

            pChip.setText(PILL_COLOR_NAMES[pci]);

            pChip.setTextColor(0xffffffff);

            pChip.setShadowLayer(4.5f, 0f, 1f, 0xeb000000);

            pChip.setTypeface(menuFont(pSel));

            sz(pChip, T_CHIP);

            pChip.setPadding(px(0.016f), px(0.008f), px(0.016f), px(0.008f));



            int c1 = (PILL_GRADIENTS[pci] != null) ? PILL_GRADIENTS[pci][0] : activeGs.accent;
            int c2 = (PILL_GRADIENTS[pci] != null) ? PILL_GRADIENTS[pci][1] : ((activeGs.gradientColors != null && activeGs.gradientColors.length > 1) ? activeGs.gradientColors[1] : activeGs.cardBg);
            setPillBg(pChip, c1, c2, pSel, -1f);



            pChip.setClickable(true);

            pChip.setOnClickListener(new View.OnClickListener() {

                @Override public void onClick(View v) {

                    setPillColorIdx(a, pIdx);

                    Toast.makeText(a, "Pill Color: " + PILL_COLOR_NAMES[pIdx], Toast.LENGTH_SHORT).show();

                }

            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);

            lp.rightMargin = px(0.008f);

            pillRow.addView(pChip, lp);

        }

        hsvPill.addView(pillRow);

        body.addView(hsvPill);



        header(a, "Button Shape (Settings button)");

        LinearLayout gShape = group(a);

        check(a, gShape, "Square (transparent)", ClaudeGlass.Orb.square ? "Active" : "", ClaudeGlass.Orb.square, new View.OnClickListener() {

            @Override public void onClick(View v) {

                ClaudeGlass.Orb.setSquare(a, true);

                render(a);

                Toast.makeText(a, "Button shape: Square", Toast.LENGTH_SHORT).show();

            }

        });

        check(a, gShape, "Round (glass orb)", !ClaudeGlass.Orb.square ? "Active" : "", !ClaudeGlass.Orb.square, new View.OnClickListener() {

            @Override public void onClick(View v) {

                ClaudeGlass.Orb.setSquare(a, false);

                render(a);

                Toast.makeText(a, "Button shape: Round", Toast.LENGTH_SHORT).show();

            }

        });

        body.addView(gShape);



        header(a, "Text Size (menus)");

        LinearLayout gFont = group(a);

        for (int fi = 0; fi < FONT_NAMES.length; fi++) {

            final int fIdx = fi;

            check(a, gFont, FONT_NAMES[fi], fi == fontIdx ? "Active" : "", fi == fontIdx, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    setFont(a, fIdx);

                    render(a);

                    Toast.makeText(a, "Text size: " + FONT_NAMES[fIdx], Toast.LENGTH_SHORT).show();

                }

            });

        }

        body.addView(gFont);

    }



    // =========================================================================================================

    // PAGE: 3-TIER CHANNEL FILTER (Country -> Language -> Category)

    // =========================================================================================================

    private static long lastFilterWarmAt = 0L;
    private static int lastCatFetchTab = -1;
    private static long lastCatFetchAt = 0L;
    private static String catGroupQuery = "";

    /** Applies the country / language / category / group filter and keeps the Menu drawer on top. */
    private static void safeFilter(final Activity a, final String co, final String lg, final String gn) {
        int activeTab = (ClaudeIptv.tab == ClaudeIptv.MOVIES || ClaudeIptv.tab == ClaudeIptv.SERIES) ? ClaudeIptv.tab : ClaudeIptv.LIVE;
        safeFilterCat(a, activeTab, co, lg, gn, "");
    }

    private static void safeFilterCat(final Activity a, final int targetTab, final String co, final String lg, final String gn, final String cid) {
        try {
            ClaudeMode.openIptvFiltered(a, targetTab, co, lg, gn, cid);
            if (showing()) bringToFront();
        } catch (Throwable t) {
            android.util.Log.w("STVSET", "filter failed", t);
        }
    }

    private static void pageFilter(final Activity a) {

        titleV.setText("IPTV Categories");

        final int activeTab = (ClaudeIptv.tab == ClaudeIptv.MOVIES || ClaudeIptv.tab == ClaudeIptv.SERIES) ? ClaudeIptv.tab : ClaudeIptv.LIVE;

        // Top Catalog Tab Switcher inside Menu (Live / Movies / Series)
        LinearLayout tabRow = new LinearLayout(a);
        noFocusBox(tabRow);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setClipChildren(false);
        tabRow.setClipToPadding(false);
        GlassSpec fGs = activeGlass(a);
        int fPc = activePillIdx(a);
        int[] filterTabs = {ClaudeIptv.LIVE, ClaudeIptv.MOVIES, ClaudeIptv.SERIES};
        for (int ti = 0; ti < filterTabs.length; ti++) {
            final int tt = filterTabs[ti];
            boolean on = (tt == activeTab);
            TextView tp = new TextView(a);
            tp.setText(ClaudeIptv.TABS[tt]);
            tp.setTextColor(0xffffffff);
            tp.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
            tp.setTypeface(menuFont(on));
            sz(tp, T_BUTTON);
            tp.setGravity(Gravity.CENTER);
            tp.setSingleLine(true);
            tp.setPadding(px(0.012f), px(0.008f), px(0.012f), px(0.008f));
            int[] tc = themePillColors(fGs, fPc, ti, on);
            setPillBg(tp, tc[0], tc[1], on, -1f);
            tp.setClickable(true);
            tp.setFocusable(true);
            tp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (tt == ClaudeIptv.tab) return;
                    ClaudeIptv.filterGenre = "";
                    ClaudeIptv.catId = "";
                    safeFilterCat(a, tt, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, "", "");
                    ClaudeIptv.loadCats(tt, new ClaudeIptv.Cb() {
                        @Override public void done(boolean ok, String msg) {
                            if (showing() && curPage() == PAGE_FILTER) render(a);
                        }
                    });
                    render(a);
                }
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (ti < filterTabs.length - 1) tlp.rightMargin = px(0.008f);
            tabRow.addView(tp, tlp);
        }
        LinearLayout.LayoutParams tabWrapLp = new LinearLayout.LayoutParams(-1, -2);
        tabWrapLp.bottomMargin = px(0.010f);
        body.addView(tabRow, tabWrapLp);

        if (!ClaudeIptv.loggedIn()) {
            LinearLayout gNeed = frostedGroup(a, 0xfff59e0b);
            row(a, gNeed, ClaudeIcon.GEAR, 0xfff59e0b, "Connect IPTV Playlist or Server", "Tap to add Xtream or M3U", true, new View.OnClickListener() {
                @Override public void onClick(View v) { go(a, PAGE_SERVERS); }
            });
            body.addView(gNeed);
        }

        // Fetch active-tab playlist categories & master channel list asynchronously if not yet cached
        List<String[]> rawTabCats = ClaudeIptv.TAB_CATS_CACHE.get(activeTab);
        if ((rawTabCats == null || rawTabCats.isEmpty()) && ClaudeIptv.tab == activeTab && ClaudeIptv.cats != null && !ClaudeIptv.cats.isEmpty()) {
            rawTabCats = ClaudeIptv.cats;
        }
        long nowMs = android.os.SystemClock.uptimeMillis();
        if ((rawTabCats == null || rawTabCats.isEmpty()) && ClaudeIptv.loggedIn()
                && (lastCatFetchTab != activeTab || nowMs - lastCatFetchAt > 4000L)) {
            lastCatFetchTab = activeTab;
            lastCatFetchAt = nowMs;
            ClaudeIptv.loadCats(activeTab, new ClaudeIptv.Cb() {
                @Override public void done(boolean ok, String msg) {
                    if (showing() && curPage() == PAGE_FILTER) render(a);
                }
            });
        }

        List<String[]> tabMaster = ClaudeIptv.getLiveChannels(a);
        if ((tabMaster == null || tabMaster.isEmpty()) && ClaudeIptv.loggedIn() && nowMs - lastFilterWarmAt > 2500L) {
            lastFilterWarmAt = nowMs;
            if (body != null) {
                body.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (showing() && curPage() == PAGE_FILTER && !ClaudeIptv.peekMasterList(activeTab).isEmpty()) {
                            render(a);
                        }
                    }
                }, 900L);
            }
        }

        // Active Filter Summary + Direct Action Bar
        String cText = ClaudeIptv.filterCountry.isEmpty() ? "All Countries" : ClaudeIptv.filterCountry;
        String lText = ClaudeIptv.filterLang.isEmpty() ? "All Languages" : ClaudeIptv.filterLang;
        String cidName = (ClaudeIptv.catId != null && ClaudeIptv.catId.length() > 0) ? ClaudeIptv.catName(ClaudeIptv.catId) : "";
        if (cidName.isEmpty() && ClaudeIptv.catId != null && ClaudeIptv.catId.length() > 0 && rawTabCats != null) {
            for (String[] rc : rawTabCats) {
                if (rc != null && rc.length > 1 && ClaudeIptv.catId.equals(rc[0])) { cidName = rc[1]; break; }
            }
        }
        String gText = !ClaudeIptv.filterGenre.isEmpty() ? ClaudeIptv.filterGenre
                : (!cidName.isEmpty() ? cidName : "All Categories");
        boolean hasActiveFilter = !ClaudeIptv.filterCountry.isEmpty() || !ClaudeIptv.filterLang.isEmpty()
                || !ClaudeIptv.filterGenre.isEmpty() || (ClaudeIptv.catId != null && !ClaudeIptv.catId.isEmpty());

        int statAcc = themeAccentAt(fGs, fPc, 0);
        LinearLayout gStat = frostedGroup(a, statAcc);
        TextView sumTv = new TextView(a);
        sumTv.setText(ClaudeIptv.TABS[activeTab] + "  ·  " + cText + "  ·  " + lText + "  ·  " + gText);
        sumTv.setTextColor(0xffffffff);
        sumTv.setShadowLayer(4f, 0f, 1f, 0xeb000000);
        sumTv.setTypeface(menuFont(true));
        sz(sumTv, T_CHIP);
        gStat.addView(sumTv);

        LinearLayout actRow = new LinearLayout(a);
        noFocusBox(actRow);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(-1, -2);
        brp.topMargin = px(0.008f);

        TextView btnView = new TextView(a);
        btnView.setText("\u25B6 View " + ClaudeIptv.TABS[activeTab]);
        btnView.setTextColor(0xffffffff);
        btnView.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
        btnView.setTypeface(menuFont(true));
        sz(btnView, T_BUTTON);
        btnView.setPadding(px(0.018f), px(0.008f), px(0.018f), px(0.008f));
        int[] vCols = themePillColors(fGs, fPc, 0, true);
        setPillBg(btnView, vCols[0], vCols[1], true, -1f);
        btnView.setClickable(true);
        btnView.setFocusable(true);
        btnView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                if (ClaudeMode.cur != 5) {
                    ClaudeMode.openIptvFiltered(a, activeTab, ClaudeIptv.filterCountry, ClaudeIptv.filterLang,
                            ClaudeIptv.filterGenre, ClaudeIptv.catId);
                }
            }
        });
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-2, -2);
        vp.rightMargin = px(0.010f);
        actRow.addView(btnView, vp);

        if (hasActiveFilter) {
            TextView btnReset = new TextView(a);
            btnReset.setText("\u21BA Reset");
            btnReset.setTextColor(0xffffffff);
            btnReset.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
            btnReset.setTypeface(menuFont(true));
            sz(btnReset, T_BUTTON);
            btnReset.setPadding(px(0.016f), px(0.008f), px(0.016f), px(0.008f));
            int[] rstCols = themePillColors(fGs, fPc, 4, false);
            setPillBg(btnReset, rstCols[0], rstCols[1], false, -1f);
            btnReset.setClickable(true);
            btnReset.setFocusable(true);
            btnReset.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeIptv.filterCountry = "";
                    ClaudeIptv.filterLang = "";
                    ClaudeIptv.filterGenre = "";
                    ClaudeIptv.catId = "";
                    safeFilterCat(a, activeTab, "", "", "", "");
                    expandedSection = -1;
                    render(a);
                    Toast.makeText(a, "Filters Reset (Showing All " + ClaudeIptv.TABS[activeTab] + ")", Toast.LENGTH_SHORT).show();
                }
            });
            actRow.addView(btnReset, new LinearLayout.LayoutParams(-2, -2));
        }
        gStat.addView(actRow, brp);
        body.addView(gStat);

        // Precompute live counts for Quality & Core Categories + Playlist Groups in one fast pass
        final String[] qKeys = {
            "", ClaudeIptv.G_UHD, ClaudeIptv.G_2K, ClaudeIptv.G_HD,
            ClaudeIptv.G_SPORT, ClaudeIptv.G_ENT, ClaudeIptv.G_MOV, ClaudeIptv.G_MUSIC,
            ClaudeIptv.G_KIDS, ClaudeIptv.G_NEWS, ClaudeIptv.G_DOC, ClaudeIptv.G_DEVO,
            ClaudeIptv.G_GEN, ClaudeIptv.G_ADULT
        };
        final String[] qLabels = {
            "All Categories", "4K UHD", "2K / FHD", "HD Channels",
            "Sports", "Entertainment", "Movies", "Music",
            "Kids", "News", "Documentary", "Devotional",
            "General", "Adult 18+"
        };
        final int[] qIcons = {
            ClaudeIcon.CHANNELS, ClaudeIcon.VIDEO, ClaudeIcon.VIDEO, ClaudeIcon.VIDEO,
            ClaudeIcon.GLOBE, ClaudeIcon.CHANNELS, ClaudeIcon.CINEMA, ClaudeIcon.MUSIC,
            ClaudeIcon.HEART, ClaudeIcon.GUIDE, ClaudeIcon.ABOUT, ClaudeIcon.DISH,
            ClaudeIcon.CHANNELS, ClaudeIcon.LOCK
        };
        final int[] qCols = {
            0xff38bdf8, 0xff06b6d4, 0xff6366f1, 0xff0ea5e9,
            0xff10b981, 0xffff4d6d, 0xfff43f5e, 0xffec4899,
            0xfff59e0b, 0xff3b82f6, 0xff14b8a6, 0xffa855f7,
            0xff64748b, 0xffef4444
        };
        final int[] qCounts = new int[qKeys.length];
        final java.util.Map<String, Integer> grpCounts = new java.util.HashMap<String, Integer>();
        boolean filterCo = !ClaudeIptv.filterCountry.isEmpty();
        boolean filterLg = !ClaudeIptv.filterLang.isEmpty();
        if (tabMaster != null && !tabMaster.isEmpty()) {
            for (String[] it : tabMaster) {
                if (it == null || it.length < 2) continue;
                String cat = it[0] != null ? it[0] : "";
                String nm = it[1] != null ? it[1] : "";
                String gKey = cat.trim().toLowerCase(java.util.Locale.US);
                if (!gKey.isEmpty()) {
                    Integer prev = grpCounts.get(gKey);
                    grpCounts.put(gKey, prev == null ? 1 : prev + 1);
                }
                if (filterCo && !ClaudeMode.matchesCountry(cat, nm, ClaudeIptv.filterCountry)) continue;
                if (filterLg && !ClaudeMode.matchesLanguage(cat, nm, ClaudeIptv.filterLang)) continue;
                qCounts[0]++;
                for (int qi = 1; qi < qKeys.length; qi++) {
                    if (qi == qKeys.length - 1 && !ClaudeIptv.isAdultAllowed()) continue;
                    if (ClaudeMode.matchesGenre(cat, nm, qKeys[qi])) qCounts[qi]++;
                }
            }
        }

        // Section 1: Quality & Core Categories (4K, 2K / FHD, HD, Sports, Entertainment, Movies, Music, Kids, News, Documentary, Devotional...)
        header(a, "Quality & Categories (" + ClaudeIptv.TABS[activeTab] + ")");
        java.util.List<LinearLayout> catTiles = new ArrayList<LinearLayout>();
        boolean hasMaster = (tabMaster != null && !tabMaster.isEmpty());
        for (int qi = 0; qi < qKeys.length; qi++) {
            final String key = qKeys[qi];
            final String lbl = qLabels[qi];
            final int cnt = qCounts[qi];
            if (qi == qKeys.length - 1 && !ClaudeIptv.isAdultAllowed()) continue;
            // Always show All, 4K, 2K/FHD, HD; hide 0-count genres only once master list is loaded
            if (qi >= 4 && hasMaster && cnt == 0) continue;
            boolean isAll = key.isEmpty();
            boolean sel = isAll ? (ClaudeIptv.filterGenre.isEmpty() && (ClaudeIptv.catId == null || ClaudeIptv.catId.isEmpty()))
                    : key.equalsIgnoreCase(ClaudeIptv.filterGenre);
            String sub = sel ? ("ACTIVE  ·  " + (hasMaster ? (cnt + " streams") : "Active"))
                    : (hasMaster ? (cnt + " streams") : "Tap to filter");
            LinearLayout tile = makeBentoTile(a, qIcons[qi], sel ? themeAccentAt(fGs, fPc, qi) : qCols[qi], lbl, sub, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeIptv.filterGenre = key;
                    ClaudeIptv.catId = "";
                    safeFilterCat(a, activeTab, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, key, "");
                    render(a);
                    Toast.makeText(a, lbl + (hasMaster ? (" (" + cnt + " streams)") : " applied"), Toast.LENGTH_SHORT).show();
                }
            });
            if (sel) {
                int[] sc = themePillColors(fGs, fPc, qi, true);
                setPillBg(tile, sc[0], sc[1], true, px(0.020f));
            }
            catTiles.add(tile);
        }
        for (int ci = 0; ci < catTiles.size(); ci += 2) {
            addBentoPair(a, body, catTiles.get(ci), ci + 1 < catTiles.size() ? catTiles.get(ci + 1) : null);
        }

        // Section 2: Tier 1 Country & Tier 2 Language
        LinearLayout gCoun = group(a);

        row(a, gCoun, ClaudeIcon.GLOBE, 0xff00d2ff, "Country", cText, true, new View.OnClickListener() {

            @Override public void onClick(View v) { toggleAccordion(1); render(a); }

        });

        if (expandedSection == 1) {

            LinearLayout col = new LinearLayout(a);

            col.setOrientation(LinearLayout.VERTICAL);

            col.setPadding(px(0.010f), px(0.005f), px(0.010f), px(0.005f));

            Map<String, Integer> counts = ClaudeIptv.getCountryCounts(a);

            for (final String c : ClaudeIptv.COUNTRIES) {

                boolean isAll = "All Countries".equalsIgnoreCase(c);

                boolean sel = isAll ? ClaudeIptv.filterCountry.isEmpty() : c.equalsIgnoreCase(ClaudeIptv.filterCountry);

                int count = counts.containsKey(c) ? counts.get(c) : 0;

                if (count == 0 && !isAll) continue;

                check(a, col, c, String.valueOf(count), sel, new View.OnClickListener() {

                    @Override public void onClick(View v) {

                        ClaudeIptv.filterCountry = isAll ? "" : c;

                        ClaudeIptv.filterLang = "";

                        ClaudeIptv.catId = "";

                        safeFilterCat(a, activeTab, ClaudeIptv.filterCountry, "", ClaudeIptv.filterGenre, "");

                        expandedSection = 2; // Auto-advance to Language!

                        render(a);

                    }

                });

            }

            gCoun.addView(col);

        }

        body.addView(gCoun);



        // Language

        LinearLayout gLang = group(a);

        row(a, gLang, ClaudeIcon.CHANNELS, 0xffffa726, "Language", lText, true, new View.OnClickListener() {

            @Override public void onClick(View v) { toggleAccordion(2); render(a); }

        });

        if (expandedSection == 2) {

            LinearLayout col = new LinearLayout(a);

            col.setOrientation(LinearLayout.VERTICAL);

            col.setPadding(px(0.010f), px(0.005f), px(0.010f), px(0.005f));

            Map<String, Integer> counts = ClaudeIptv.getLangCounts(a, ClaudeIptv.filterCountry);

            for (final String l : ClaudeIptv.LANGUAGES_ALL) {

                boolean isAll = "All Languages".equalsIgnoreCase(l);

                boolean sel = isAll ? ClaudeIptv.filterLang.isEmpty() : l.equalsIgnoreCase(ClaudeIptv.filterLang);

                int count = counts.containsKey(l) ? counts.get(l) : 0;

                if (count == 0 && !isAll) continue;

                check(a, col, l, String.valueOf(count), sel, new View.OnClickListener() {

                    @Override public void onClick(View v) {

                        ClaudeIptv.filterLang = isAll ? "" : l;

                        ClaudeIptv.catId = "";

                        safeFilterCat(a, activeTab, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, ClaudeIptv.filterGenre, "");

                        render(a);

                    }

                });

            }

            gLang.addView(col);

        }

        body.addView(gLang);

        // Section 3: All Playlist & Server Categories for the active tab (Live / Movies / Series)
        int grpTotal = (rawTabCats == null) ? 0 : rawTabCats.size();
        LinearLayout gGrp = group(a);
        String grpSub = !cidName.isEmpty() ? cidName : (grpTotal > 0 ? grpTotal + " playlist groups" : "Loading groups...");
        row(a, gGrp, ClaudeIcon.CHANNELS, 0xff22c55e, "Playlist & Server Categories", grpSub, true, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleAccordion(4); render(a); }
        });
        if (expandedSection == 4) {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(px(0.010f), px(0.005f), px(0.010f), px(0.005f));
            if (rawTabCats == null || rawTabCats.isEmpty()) {
                row(a, col, ClaudeIcon.GLOBE, 0xff38bdf8, "Refresh Server Categories", "Tap to reload playlist groups", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeIptv.loadCats(activeTab, new ClaudeIptv.Cb() {
                            @Override public void done(boolean ok, String msg) {
                                if (showing() && curPage() == PAGE_FILTER) render(a);
                            }
                        });
                        Toast.makeText(a, "Loading playlist categories...", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                row(a, col, ClaudeIcon.SEARCH, 0xff38bdf8,
                        catGroupQuery.isEmpty() ? "Search Playlist Groups" : "Group Filter: " + catGroupQuery,
                        catGroupQuery.isEmpty() ? (rawTabCats.size() + " groups") : "Tap to change", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showSingleInputDialog(a, "Search Playlist Categories", "Type group name (e.g. 4K, India, Sports, Hindi)", catGroupQuery, new InputCb() {
                            @Override public void ok(String val) {
                                catGroupQuery = val == null ? "" : val.trim();
                                render(a);
                            }
                        });
                    }
                });
                String qLow = catGroupQuery.toLowerCase(java.util.Locale.US);
                int shownGrps = 0;
                for (int gi = 0; gi < rawTabCats.size(); gi++) {
                    final String[] gc = rawTabCats.get(gi);
                    if (gc == null || gc.length < 2) continue;
                    final String cid = gc[0] != null ? gc[0] : "";
                    final String cname = gc[1] != null ? gc[1] : "";
                    if (!qLow.isEmpty() && !cname.toLowerCase(java.util.Locale.US).contains(qLow)) continue;
                    boolean sel = cid.isEmpty()
                            ? ((ClaudeIptv.catId == null || ClaudeIptv.catId.isEmpty()) && ClaudeIptv.filterGenre.isEmpty())
                            : cid.equals(ClaudeIptv.catId);
                    Integer cntObj = grpCounts.get(cname.trim().toLowerCase(java.util.Locale.US));
                    String cntStr = cid.isEmpty() ? (hasMaster ? String.valueOf(tabMaster.size()) : "") : (cntObj != null ? String.valueOf(cntObj) : "");
                    check(a, col, cname, cntStr, sel, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ClaudeIptv.filterCountry = "";
                            ClaudeIptv.filterLang = "";
                            ClaudeIptv.filterGenre = "";
                            ClaudeIptv.catId = cid;
                            safeFilterCat(a, activeTab, "", "", "", cid);
                            render(a);
                            Toast.makeText(a, "Loaded: " + cname, Toast.LENGTH_SHORT).show();
                        }
                    });
                    if (++shownGrps >= 120) break;
                }
            }
            gGrp.addView(col);
        }
        body.addView(gGrp);

        // Category Show / Hide & Lock Manager
        header(a, "Manage Categories (Hide / Lock)");
        LinearLayout gMgr = group(a);
        boolean mgrExp = (expandedSection == 13);
        int hidCnt = ClaudeIptv.HIDDEN_CATS.size();
        int lckCnt = ClaudeIptv.LOCKED_CATS.size();
        row(a, gMgr, ClaudeIcon.LOCK, 0xfff59e0b, "Category Visibility & Lock",
                hidCnt + " hidden · " + lckCnt + " PIN-locked" + (mgrExp ? " \u25B2" : " \u25BC"), true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                expandedSection = (expandedSection == 13) ? -1 : 13;
                render(a);
            }
        });
        if (mgrExp) {
            if (hidCnt > 0) {
                row(a, gMgr, ClaudeIcon.CHANNELS, 0xff10b981, "Show All Hidden Categories", "Restore " + hidCnt + " hidden groups", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeIptv.unhideAllCategories(a);
                        render(a);
                    }
                });
            }
            java.util.List<String> allCats = ClaudeIptv.allKnownCategories();
            int limit = Math.min(allCats.size(), 80);
            for (int ci = 0; ci < limit; ci++) {
                final String cName = allCats.get(ci);
                boolean isHid = ClaudeIptv.isCategoryHidden(cName);
                boolean isLck = ClaudeIptv.LOCKED_CATS.contains(cName.trim().toLowerCase(java.util.Locale.US));
                LinearLayout cmRow = new LinearLayout(a);
                cmRow.setOrientation(LinearLayout.HORIZONTAL);
                cmRow.setGravity(Gravity.CENTER_VERTICAL);
                cmRow.setPadding(px(0.016f), px(0.007f), px(0.014f), px(0.007f));
                int[] cmPal = themePillColors(fGs, fPc, ci, false);
                setPillBg(cmRow, cmPal[0], cmPal[1], false, -1f);

                TextView nm = new TextView(a);
                nm.setText(cName);
                nm.setTextColor(isHid ? 0xb8cbd5e1 : 0xffffffff);
                nm.setShadowLayer(4.5f, 0f, 1f, 0xeb000000);
                mf(nm, T_ROW, false);
                nm.setSingleLine(true);
                nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cmRow.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView hBtn = new TextView(a);
                hBtn.setText(isHid ? "Hidden" : "Visible");
                hBtn.setTextColor(0xffffffff);
                hBtn.setShadowLayer(4f, 0f, 1f, 0xeb000000);
                mf(hBtn, T_CHIP, true);
                hBtn.setPadding(px(0.014f), px(0.006f), px(0.014f), px(0.006f));
                int[] hCols = themePillColors(fGs, fPc, isHid ? 4 : 2, !isHid);
                setPillBg(hBtn, hCols[0], hCols[1], !isHid, -1f);
                hBtn.setClickable(true);
                hBtn.setFocusable(true);
                hBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeIptv.toggleCategoryHidden(a, cName);
                        if (ClaudeMode.cur == 5) {
                            ClaudeMode.openIptvFiltered(a, activeTab, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, ClaudeIptv.filterGenre, ClaudeIptv.catId);
                            if (showing()) bringToFront();
                        }
                        render(a);
                    }
                });
                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
                hlp.leftMargin = px(0.008f);
                cmRow.addView(hBtn, hlp);

                TextView lBtn = new TextView(a);
                lBtn.setText(isLck ? "Locked" : "Unlocked");
                lBtn.setTextColor(0xffffffff);
                lBtn.setShadowLayer(4f, 0f, 1f, 0xeb000000);
                mf(lBtn, T_CHIP, true);
                lBtn.setPadding(px(0.014f), px(0.006f), px(0.014f), px(0.006f));
                int[] lCols = themePillColors(fGs, fPc, isLck ? 5 : 1, isLck);
                setPillBg(lBtn, lCols[0], lCols[1], isLck, -1f);
                lBtn.setClickable(true);
                lBtn.setFocusable(true);
                lBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (ClaudePc.hasPin(a) && !ClaudeIptv.sessionAdultUnlocked && isLck) {
                            Toast.makeText(a, "Verify PIN in Parental PIN tab to unlock", Toast.LENGTH_SHORT).show();
                            go(a, PAGE_PARENT);
                            return;
                        }
                        ClaudeIptv.toggleCategoryLocked(a, cName);
                        if (ClaudeMode.cur == 5) {
                            ClaudeMode.openIptvFiltered(a, activeTab, ClaudeIptv.filterCountry, ClaudeIptv.filterLang, ClaudeIptv.filterGenre, ClaudeIptv.catId);
                            if (showing()) bringToFront();
                        }
                        render(a);
                    }
                });
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
                llp.leftMargin = px(0.008f);
                cmRow.addView(lBtn, llp);

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.bottomMargin = px(0.006f);
                gMgr.addView(cmRow, rlp);
            }
        }
        body.addView(gMgr);

    }

    // =========================================================================================================

    // PAGE: PLAYBACK CONTROLS

    // =========================================================================================================

    private static void pagePlayback(final Activity a) {

        titleV.setText("Playback, Audio & Engine");

        final boolean isIptv = (ClaudeMode.cur == 5 || ClaudeImPlayer.active());

        // 1. Live Audio & Subtitle Track Selection
        java.util.List<String> aTracks = isIptv ? ClaudeImPlayer.getAudioTrackList() : ClaudeVideo.getAudioTrackList();
        int curAud = isIptv ? ClaudeImPlayer.getSelectedAudioTrackIndex() : ClaudeVideo.getSelectedAudioTrackIndex();
        header(a, "Audio Track Selector");
        LinearLayout gAud = group(a);
        if (aTracks.isEmpty()) {
            row(a, gAud, ClaudeIcon.VIDEO, 0xff64748b, "No Active Audio Tracks", null, false, null);
        } else {
            for (int ai = 0; ai < aTracks.size(); ai++) {
                final int aIdx = ai;
                check(a, gAud, aTracks.get(ai), aIdx == curAud ? "Active" : "", aIdx == curAud, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (isIptv) ClaudeImPlayer.selectAudioTrackIndex(aIdx);
                        else ClaudeVideo.selectAudioTrackIndex(aIdx);
                        java.util.List<String> freshAud = isIptv ? ClaudeImPlayer.getAudioTrackList() : ClaudeVideo.getAudioTrackList();
                        String picked = (aIdx >= 0 && aIdx < freshAud.size()) ? freshAud.get(aIdx) : "Track " + (aIdx + 1);
                        render(a);
                        Toast.makeText(a, "Audio: " + picked, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }
        body.addView(gAud);

        java.util.List<String> sTracks = isIptv ? ClaudeImPlayer.getSubtitleTrackList() : ClaudeVideo.getSubtitleTrackList();
        String curSub = isIptv ? ClaudeImPlayer.getSubtitleTrackName() : ClaudeVideo.getSubtitleTrackName();
        header(a, "Subtitle / Closed Captions");
        LinearLayout gSub = group(a);
        check(a, gSub, "Subtitles Off", "", "Off".equalsIgnoreCase(curSub), new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (isIptv) ClaudeImPlayer.selectSubtitleTrackIndex(-1);
                else ClaudeVideo.selectSubtitleTrackIndex(-1);
                render(a);
                Toast.makeText(a, "Subtitles Off", Toast.LENGTH_SHORT).show();
            }
        });
        for (int si = 0; si < sTracks.size(); si++) {
            final int sIdx = si;
            final String sName = sTracks.get(si);
            check(a, gSub, sName, sName.equals(curSub) ? "Active" : "", sName.equals(curSub), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) ClaudeImPlayer.selectSubtitleTrackIndex(sIdx);
                    else ClaudeVideo.selectSubtitleTrackIndex(sIdx);
                    render(a);
                    Toast.makeText(a, "Subtitle: " + sName, Toast.LENGTH_SHORT).show();
                }
            });
        }
        body.addView(gSub);

        // 2. Engine Selector
        header(a, isIptv ? "IPTV Player Engine" : "Inbuilt Video Player Engine");
        LinearLayout gEng = group(a);

        if (isIptv) {
            check(a, gEng, ClaudeImPlayer.ENGINES[0], "Active", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeImPlayer.setEngine(0);
                    render(a);
                    Toast.makeText(a, ClaudeImPlayer.ENGINES[0], Toast.LENGTH_SHORT).show();
                }
            });
            String infoSummary = ClaudeImPlayer.getStreamInfoSummary();
            if (infoSummary != null && !infoSummary.isEmpty()) {
                row(a, gEng, ClaudeIcon.ABOUT, 0xff38bdf8, "Stream Telemetry", infoSummary, false, null);
            }
        } else {
            check(a, gEng, "Auto (Smart Exo / LibVLC)", ClaudeVideo.preferredEngine < 0 ? "Active" : "", ClaudeVideo.preferredEngine < 0, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeVideo.setEngine(-1);
                    render(a);
                    Toast.makeText(a, "Engine: Auto Smart", Toast.LENGTH_SHORT).show();
                }
            });

            for (int i = 0; i < ClaudeVideo.ENGINES.length; i++) {
                final int idx = i;
                boolean sel = (ClaudeVideo.preferredEngine == i) || (ClaudeVideo.preferredEngine < 0 && ClaudeVideo.playerEngine == i);
                check(a, gEng, ClaudeVideo.ENGINES[i], i == ClaudeVideo.playerEngine ? "Running" : "", sel, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeVideo.setEngine(idx);
                        render(a);
                        Toast.makeText(a, "Engine: " + ClaudeVideo.ENGINES[idx], Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }

        row(a, gEng, ClaudeIcon.VIDEO, 0xff22d3ee, "Play in External Player", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) { ClaudeMode.openCurrentExternal(a); }
        });
        body.addView(gEng);

        // 3. Hardware / Software Decoding
        header(a, "Hardware / Software Decoder");
        LinearLayout gDec = group(a);
        final String[] decModes = isIptv
                ? new String[] {"Auto (HW Video + FFmpeg Audio)", "Hardware Only (MediaCodec)", "Software Safe (FFmpeg Video + Audio)"}
                : new String[] {"Auto (HW + SW Audio)", "Hardware Only (MediaCodec)", "Software Safe (SW Video + Audio)"};
        int curDec = isIptv ? ClaudeImPlayer.decoderMode : ClaudeVideo.decoderMode;
        for (int i = 0; i < decModes.length; i++) {
            final int idx = i;
            check(a, gDec, decModes[i], i == curDec ? "Active" : "", i == curDec, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) {
                        ClaudeImPlayer.setDecoderMode(idx);
                    } else {
                        ClaudeVideo.decoderMode = idx;
                        if (ClaudeX.ctx != null) ClaudeX.ctx.getSharedPreferences("stv_video", Context.MODE_PRIVATE).edit().putInt("decoder_mode", idx).apply();
                    }
                    render(a);
                    Toast.makeText(a, "Decoder: " + decModes[idx], Toast.LENGTH_SHORT).show();
                }
            });
        }
        body.addView(gDec);

        // 4. Buffer Size
        header(a, "Buffer Size & Anti-Buffering");
        LinearLayout gBuf = group(a);
        final String[] bufNames = isIptv ? ClaudeImPlayer.BUFFER_NAMES : ClaudeVideo.BUFFER_NAMES;
        int curBuf = isIptv ? ClaudeImPlayer.bufferMode : ClaudeVideo.bufferMode;
        for (int i = 0; i < bufNames.length; i++) {
            final int idx = i;
            check(a, gBuf, bufNames[i], i == curBuf ? "Active" : "", i == curBuf, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) ClaudeImPlayer.setBufferMode(idx);
                    else ClaudeVideo.setBufferMode(idx);
                    render(a);
                    Toast.makeText(a, "Buffer: " + bufNames[idx], Toast.LENGTH_SHORT).show();
                }
            });
        }
        body.addView(gBuf);

        // 5. User-Agent Spoofing
        header(a, "Stream User-Agent");
        LinearLayout gUa = group(a);
        final String[] uaNames = isIptv ? ClaudeImPlayer.UA_NAMES : ClaudeVideo.UA_NAMES;
        int curUaIdx = isIptv ? ClaudeImPlayer.uaPresetIdx : ClaudeVideo.uaPresetIdx;
        String curCustomUa = isIptv ? ClaudeImPlayer.customUa : ClaudeVideo.customUa;
        final String defUa = isIptv ? ClaudeImPlayer.effectiveDefaultUa() : ClaudeVideo.effectiveDefaultUa();
        for (int i = 0; i < uaNames.length; i++) {
            final int idx = i;
            boolean isCustom = (i == uaNames.length - 1);
            String badge = (isCustom && curCustomUa.length() > 0) ? curCustomUa : "";
            check(a, gUa, uaNames[i], badge, curUaIdx == i, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isCustom) {
                        showSingleInputDialog(a, "Custom User-Agent", "Enter HTTP User-Agent string", defUa, new InputCb() {
                            @Override public void ok(String val) {
                                if (isIptv) ClaudeImPlayer.setUaPreset(idx, val);
                                else ClaudeVideo.setUaPreset(idx, val);
                                render(a);
                                Toast.makeText(a, "Custom User-Agent saved", Toast.LENGTH_SHORT).show();
                            }
                        });
                    } else {
                        if (isIptv) ClaudeImPlayer.setUaPreset(idx, null);
                        else ClaudeVideo.setUaPreset(idx, null);
                        render(a);
                        Toast.makeText(a, "User-Agent: " + uaNames[idx], Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
        body.addView(gUa);

        // 6. Ratio, Quality, Speed & Sync
        header(a, "Screen Ratio");
        LinearLayout gRatio = group(a);
        String[] ratioNames = isIptv ? ClaudeImPlayer.RATIO_NAMES : ClaudeVideo.RATIO_NAMES;
        int curRatio = isIptv ? ClaudeImPlayer.ratio : ClaudeVideo.ratio;
        for (int i = 0; i < ratioNames.length; i++) {
            final int idx = i;
            check(a, gRatio, ratioNames[i], "", i == curRatio, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) ClaudeImPlayer.setRatio(idx);
                    else ClaudeVideo.setRatio(idx);
                    ClaudeMode.syncRatioLabels();
                    render(a);
                }
            });
        }
        body.addView(gRatio);

        header(a, "Video Quality");
        LinearLayout gQual = group(a);
        String[] qualNames = isIptv ? ClaudeImPlayer.QUAL : ClaudeVideo.QUAL;
        int curQual = isIptv ? ClaudeImPlayer.quality : ClaudeVideo.quality;
        for (int i = 0; i < qualNames.length; i++) {
            final int idx = i;
            check(a, gQual, qualNames[i], "", i == curQual, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) ClaudeImPlayer.setQuality(idx);
                    else ClaudeVideo.setQuality(idx);
                    render(a);
                }
            });
        }
        body.addView(gQual);

        header(a, "Playback Speed");
        LinearLayout gSpd = group(a);
        String[] speedLabels = {"0.5x", "1x (Normal)", "1.25x", "1.5x", "2x"};
        int curSpd = isIptv ? ClaudeImPlayer.speedIdx : ClaudeVideo.speedIdx;
        for (int i = 0; i < speedLabels.length; i++) {
            final int idx = i;
            check(a, gSpd, speedLabels[i], "", i == curSpd, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) ClaudeImPlayer.setSpeed(idx);
                    else ClaudeVideo.setSpeed(idx);
                    render(a);
                }
            });
        }
        body.addView(gSpd);

        header(a, "Audio-Video Synchronization");
        LinearLayout gSync = group(a);
        final String[] delayNames = isIptv ? ClaudeImPlayer.DELAY_NAMES : ClaudeVideo.DELAY_NAMES;
        int curDelay = isIptv ? ClaudeImPlayer.audioDelayIdx : ClaudeVideo.audioDelayIdx;
        for (int i = 0; i < delayNames.length; i++) {
            final int idx = i;
            check(a, gSync, delayNames[i], "", i == curDelay, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isIptv) ClaudeImPlayer.setAudioDelay(idx);
                    else ClaudeVideo.setAudioDelay(idx);
                    render(a);
                    Toast.makeText(a, "Audio Sync: " + delayNames[idx], Toast.LENGTH_SHORT).show();
                }
            });
        }
        body.addView(gSync);

    }

    // =========================================================================================================

    // PAGE: IPTV SECTIONS, RECENTS, PLAYLISTS & EPG

    // =========================================================================================================

    private static void pageIptvSections(final Activity a) {

        titleV.setText("IPTV, Playlists & EPG");

        header(a, "Catalog & Quick Search");
        LinearLayout gSec = group(a);

        int[] tabIcons = {ClaudeIcon.CHANNELS, ClaudeIcon.VIDEO, ClaudeIcon.SERIES, ClaudeIcon.RADIO, ClaudeIcon.HEART};
        int[] tabCols = {0xffff4d6d, 0xffffa726, 0xffb05cff, 0xff3ddc84, 0xffff4081};

        for (int t = 0; t < ClaudeIptv.TABS.length; t++) {
            final int tt = t;
            boolean on = (t == ClaudeIptv.tab);
            row(a, gSec, tabIcons[t], tabCols[t], ClaudeIptv.TABS[t], on ? "Active" : "", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeYt.forceClose(a);
                    ClaudeHome.hide(a);
                    if (ClaudeMode.cur != 5) ClaudeMode.set(a, 5);
                    if (tt != ClaudeIptv.tab) ClaudeMode.iptvSwitchTab(a, tt);
                    if (showing()) bringToFront();
                    render(a);
                }
            });
        }

        String curCidName = (ClaudeIptv.catId != null && !ClaudeIptv.catId.isEmpty()) ? ClaudeIptv.catName(ClaudeIptv.catId) : "";
        String curCatSub = !ClaudeIptv.filterGenre.isEmpty() ? ClaudeIptv.filterGenre
                : (!curCidName.isEmpty() ? curCidName : "4K, 2K, HD, Genres & Groups");
        row(a, gSec, ClaudeIcon.GLOBE, 0xff10b981, "IPTV Categories", curCatSub, true, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_FILTER); }
        });

        row(a, gSec, ClaudeIcon.SEARCH, 0xffffd23f, "Search Channels & VOD", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                if (ClaudeMode.cur != 5) ClaudeMode.set(a, 5);
                ClaudeMode.iptvSearch(a);
            }
        });

        row(a, gSec, ClaudeIcon.GEAR, 0xff00d2ff, "Playlists & Accounts", ClaudeIptv.ACCTS.size() + " saved", true, new View.OnClickListener() {
            @Override public void onClick(View v) { go(a, PAGE_SERVERS); }
        });

        row(a, gSec, ClaudeIcon.GLOBE, 0xff10b981, "Refresh Playlists & EPG", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(a, "Refreshing playlists & EPG...", Toast.LENGTH_SHORT).show();
                ClaudeIptv.refreshPlaylists(a.getApplicationContext(), new ClaudeIptv.Cb() {
                    @Override public void done(boolean ok, String msg) {
                        Toast.makeText(a, ok ? "Playlists refreshed" : ("Refresh: " + msg), Toast.LENGTH_SHORT).show();
                        if (showing()) render(a);
                    }
                });
            }
        });

        body.addView(gSec);

        // Stream Format & EPG Settings
        header(a, "Stream Format & EPG Guide");
        LinearLayout gEpg = group(a);
        check(a, gEpg, "Live Format: MPEG-TS (.ts)", "", "ts".equals(ClaudeIptv.streamFormat), new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeIptv.setStreamFormat(a, "ts");
                render(a);
                Toast.makeText(a, "Live format set to MPEG-TS (.ts)", Toast.LENGTH_SHORT).show();
            }
        });
        check(a, gEpg, "Live Format: HLS (.m3u8)", "", "m3u8".equals(ClaudeIptv.streamFormat), new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeIptv.setStreamFormat(a, "m3u8");
                render(a);
                Toast.makeText(a, "Live format set to HLS (.m3u8)", Toast.LENGTH_SHORT).show();
            }
        });
        row(a, gEpg, ClaudeIcon.GUIDE, 0xff38bdf8, "Custom XMLTV EPG URL",
                ClaudeIptv.customEpgUrl.length() > 0 ? ClaudeIptv.customEpgUrl : null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                showSingleInputDialog(a, "Custom XMLTV EPG URL", "Leave blank for server default xmltv.php", ClaudeIptv.customEpgUrl, new InputCb() {
                    @Override public void ok(String val) {
                        ClaudeIptv.setEpgConfig(a, val, ClaudeIptv.epgOffsetHours);
                        ClaudeIptv.refreshEpgNow();
                        render(a);
                        Toast.makeText(a, "EPG URL saved & refreshing...", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
        String offStr = (ClaudeIptv.epgOffsetHours > 0 ? "+" : "") + ClaudeIptv.epgOffsetHours + "h";
        row(a, gEpg, ClaudeIcon.GUIDE, 0xffa855f7, "EPG Time Offset (" + offStr + ")", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] offs = {-2, -1, 0, 1, 2, 5};
                int nxt = 0;
                for (int i = 0; i < offs.length; i++) if (offs[i] == ClaudeIptv.epgOffsetHours) { nxt = offs[(i + 1) % offs.length]; break; }
                ClaudeIptv.setEpgConfig(a, ClaudeIptv.customEpgUrl, nxt);
                ClaudeIptv.refreshEpgNow();
                render(a);
                Toast.makeText(a, "EPG offset: " + (nxt > 0 ? "+" : "") + nxt + "h", Toast.LENGTH_SHORT).show();
            }
        });
        row(a, gEpg, ClaudeIcon.GUIDE, 0xff10b981, "Refresh EPG Now", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeIptv.refreshEpgNow();
                Toast.makeText(a, "Refreshing EPG in background...", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(gEpg);

        // Recently Watched Channels
        java.util.List<String[]> recs = ClaudeIptv.getRecents();
        header(a, "Recently Watched (" + recs.size() + ")");
        LinearLayout gRec = group(a);
        if (recs.isEmpty()) {
            row(a, gRec, ClaudeIcon.CHANNELS, 0xff64748b, "No Recent Channels Yet", null, false, null);
        } else {
            int maxR = Math.min(12, recs.size());
            for (int ri = 0; ri < maxR; ri++) {
                final String[] item = recs.get(ri);
                row(a, gRec, ClaudeIcon.CHANNELS, 0xff38bdf8, item[1], null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        close(a);
                        ClaudeYt.forceClose(a);
                        ClaudeHome.hide(a);
                        ClaudeMode.playRecent(a, item);
                    }
                });
            }
            row(a, gRec, ClaudeIcon.LOGOUT, 0xffef4444, "Clear Watch History", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeIptv.clearRecents(a);
                    render(a);
                }
            });
        }
        body.addView(gRec);

    }

    // =========================================================================================================

    // PAGE: RADIO & MUSIC

    // =========================================================================================================

    private static String radioSearchQuery = "";

    private static void filterAndShowRadioMatches(final Activity a, LinearLayout gRad) {
        if (radioSearchQuery == null || radioSearchQuery.isEmpty()) return;
        String ql = radioSearchQuery.toLowerCase(java.util.Locale.US);
        row(a, gRad, ClaudeIcon.UPDATE, 0xffef4444, "Clear Station Filter: \"" + radioSearchQuery + "\"", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                radioSearchQuery = "";
                render(a);
            }
        });
        int shownCount = 0;
        String[][] pools = {ClaudeData.RADIO, ClaudeData.MUSIC};
        for (int pIdx = 0; pIdx < pools.length && shownCount < 30; pIdx++) {
            final int targetMode = pIdx == 1 ? 2 : 1;
            String[] pool = pools[pIdx];
            if (pool == null) continue;
            for (String raw : pool) {
                if (raw == null) continue;
                String[] parts = raw.split("\\|");
                if (parts.length < 3) continue;
                final String stName = parts[1].trim();
                final String stUrl = parts[2].trim();
                String stLang = parts[0].trim();
                String stCat = parts.length > 4 ? parts[4].trim() : "";
                if (!stName.toLowerCase(java.util.Locale.US).contains(ql)
                        && !stLang.toLowerCase(java.util.Locale.US).contains(ql)
                        && !stCat.toLowerCase(java.util.Locale.US).contains(ql)) continue;
                shownCount++;
                row(a, gRad, pIdx == 1 ? ClaudeIcon.MUSIC : ClaudeIcon.RADIO, pIdx == 1 ? 0xff06b6d4 : 0xff3ddc84,
                        stName, pIdx == 1 ? "Music" : stLang, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        close(a);
                        ClaudeYt.forceClose(a);
                        ClaudeHome.hide(a);
                        if (ClaudeMode.cur != targetMode) ClaudeMode.set(a, targetMode);
                        if (!ClaudeMode.playByNameOrUrl(a, stName)) {
                            ClaudeMode.filterRadio(a, "All");
                            if (!ClaudeMode.playByNameOrUrl(a, stName)) ClaudeMode.playByNameOrUrl(a, stUrl);
                        }
                    }
                });
                if (shownCount >= 30) break;
            }
        }
        if (shownCount == 0) {
            row(a, gRad, ClaudeIcon.RADIO, 0xff64748b, "No stations matched \"" + radioSearchQuery + "\"", null, false, null);
        }
    }

    private static void pageRadioCats(final Activity a) {

        titleV.setText("Radio & Music+");
        GlassSpec gs = activeGlass(a);

        LinearLayout gRad = frostedGroup(a, 0xff3ddc84);
        groupHeader(a, gRad, "Live Radio & Music Controls", 0xff3ddc84);
        check(a, gRad, "All Radio Stations", ClaudeMode.cur == 1 ? "Active" : "", ClaudeMode.cur == 1, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 1);
            }
        });
        check(a, gRad, "All Music Stations", ClaudeMode.cur == 2 ? "Active" : "", ClaudeMode.cur == 2, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeYt.forceClose(a);
                ClaudeHome.hide(a);
                ClaudeMode.set(a, 2);
            }
        });
        row(a, gRad, ClaudeIcon.RADIO, 0xff22d3ee, "Play / Pause Station", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeMode.svcToggle(a);
                render(a);
            }
        });
        row(a, gRad, ClaudeIcon.NEXT, 0xff10b981, "Next Station", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeMode.svcStep(a, 1);
                render(a);
            }
        });
        row(a, gRad, ClaudeIcon.PREV, 0xff38bdf8, "Previous Station", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeMode.svcStep(a, -1);
                render(a);
            }
        });
        row(a, gRad, ClaudeIcon.MIC, 0xffec4899, "Voice Search Radio", null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClaudeVoice.startListening(a, new ClaudeVoice.VoiceCallback() {
                    @Override public void onResult(final String text) {
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                String q = text == null ? "" : text.trim();
                                if (q.isEmpty()) return;
                                radioSearchQuery = q;
                                ClaudeYt.forceClose(a);
                                ClaudeHome.hide(a);
                                if (ClaudeMode.cur != 1 && ClaudeMode.cur != 2) ClaudeMode.set(a, 1);
                                boolean played = ClaudeMode.playByNameOrUrl(a, q);
                                if (played) {
                                    close(a);
                                } else {
                                    if (!showing()) {
                                        section = "RADIO";
                                        show(a);
                                        stack.clear();
                                        stack.add(PAGE_RADIO_CATS);
                                    }
                                    bringToFront();
                                    render(a);
                                }
                            }
                        });
                    }
                    @Override public void onError(String msg) {}
                });
            }
        });
        row(a, gRad, ClaudeIcon.SEARCH, 0xff22c55e,
                radioSearchQuery.isEmpty() ? "Search Stations" : "Search: " + radioSearchQuery, null, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                showSingleInputDialog(a, "Search Radio & Music Stations", "Station name, language or mood", radioSearchQuery, new InputCb() {
                    @Override public void ok(String val) {
                        radioSearchQuery = val == null ? "" : val.trim();
                        render(a);
                    }
                });
            }
        });
        filterAndShowRadioMatches(a, gRad);
        ClaudeCosmos.buildSettings(a, gRad);
        body.addView(gRad);

        LinearLayout gRCat = frostedGroup(a, 0xff06b6d4);
        groupHeader(a, gRCat, "Radio Categories", 0xff06b6d4);
        for (final String c : ClaudeMode.RADIO_CATS) {
            boolean sel = c.equalsIgnoreCase(ClaudeMode.curRadioCat);
            check(a, gRCat, c, sel ? "Active" : "", sel, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeMode.curRadioCat = c;
                    ClaudeMode.filterRadio(a, ClaudeMode.curRadioCat);
                    if (ClaudeMode.cur != 1 && ClaudeMode.cur != 2) {
                        close(a);
                        ClaudeHome.hide(a);
                        ClaudeMode.set(a, 1);
                    } else {
                        render(a);
                    }
                }
            });
        }
        body.addView(gRCat);

    }

    // =========================================================================================================

    // PAGE: IPTV SERVERS & M3U PLAYLISTS

    // =========================================================================================================

    private static void pageServers(final Activity a) {

        titleV.setText("IPTV Servers & Playlists");

        header(a, "Add Playlist or Xtream Account");
        LinearLayout gAdd = group(a);
        row(a, gAdd, ClaudeIcon.GUIDE, 0xff00e676, "+ Add Xtream Codes Login", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                close(a);
                ClaudeMode.iptvAdd(a);
            }
        });
        row(a, gAdd, ClaudeIcon.CHANNELS, 0xff38bdf8, "+ Add M3U / M3U8 Playlist URL", null, true, new View.OnClickListener() {
            @Override public void onClick(View v) { showM3uAddDialog(a); }
        });
        body.addView(gAdd);

        header(a, "Saved Accounts (" + ClaudeIptv.ACCTS.size() + ")");
        LinearLayout g = group(a);
        for (int i = 0; i < ClaudeIptv.ACCTS.size(); i++) {
            final int idx = i;
            String[] acct = ClaudeIptv.ACCTS.get(i);
            check(a, g, acct[0], acct[1], i == ClaudeIptv.active, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeIptv.switchTo(a.getApplicationContext(), idx);
                    ClaudeIptv.refreshPlaylists(a.getApplicationContext(), new ClaudeIptv.Cb() {
                        @Override public void done(boolean ok, String msg) {
                            if (ClaudeMode.cur == 5) ClaudeMode.iptvSwitchTab(a, ClaudeIptv.tab);
                            if (showing()) { bringToFront(); render(a); }
                        }
                    });
                    render(a);
                    Toast.makeText(a, "Switched server & reloading...", Toast.LENGTH_SHORT).show();
                }
            });
            if (ClaudeIptv.ACCTS.size() > 1) {
                row(a, g, ClaudeIcon.LOGOUT, 0xffef4444, "Remove \"" + acct[0] + "\"", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudeIptv.remove(a.getApplicationContext(), idx);
                        render(a);
                    }
                });
            }
        }
        if (!ClaudeIptv.ACCTS.isEmpty()) {
            row(a, g, ClaudeIcon.LOGOUT, 0xffff453a, "IPTV Logout (Clear All)", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    close(a);
                    ClaudeIptv.logout(a);
                    Toast.makeText(a, "Logged out from IPTV", Toast.LENGTH_SHORT).show();
                }
            });
        }

        body.addView(g);

    }



    // =========================================================================================================

    // PAGE: PARENTAL LOCK

    // =========================================================================================================

    private static void pageParent(final Activity a) {

        titleV.setText("Parental Lock & PIN");

        final boolean hasPin = ClaudePc.hasPin(a);
        final boolean locked = ClaudePc.on;

        header(a, "Protection & Session Status");
        LinearLayout g = group(a);

        String stSub = !hasPin ? "No PIN set"
                : locked ? (ClaudeIptv.sessionAdultUnlocked ? "Unlocked This Session" : "Adult & Locked Categories Hidden")
                : "Disabled";
        row(a, g, ClaudeIcon.LOCK, locked ? 0xfff59e0b : 0xff10b981,
                "Parental Control: " + (locked ? "ACTIVE" : "OFF"), stSub, false, null);

        if (hasPin && locked && !ClaudeIptv.sessionAdultUnlocked) {
            row(a, g, ClaudeIcon.LOCK, 0xff22d3ee, "Unlock Session with PIN", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) { pinAction = 0; pinBuf = ""; render(a); }
            });
        } else if (ClaudeIptv.sessionAdultUnlocked) {
            row(a, g, ClaudeIcon.LOCK, 0xffef4444, "Re-Lock Adult & Locked Categories", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClaudeIptv.lockSession();
                    Toast.makeText(a, "Adult & locked categories hidden", Toast.LENGTH_SHORT).show();
                    render(a);
                }
            });
        }

        if (hasPin) {
            if (locked) {
                row(a, g, ClaudeIcon.LOCK, 0xffff453a, "Disable Parental Lock", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) { pinAction = 1; pinBuf = ""; render(a); }
                });
            } else {
                row(a, g, ClaudeIcon.LOCK, 0xff10b981, "Re-Enable Parental Lock", null, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ClaudePc.setOn(a.getApplicationContext(), true);
                        ClaudeIptv.lockSession();
                        Toast.makeText(a, "Parental Lock Enabled", Toast.LENGTH_SHORT).show();
                        render(a);
                    }
                });
            }
            row(a, g, ClaudeIcon.GEAR, 0xffa855f7, "Change PIN", null, false, new View.OnClickListener() {
                @Override public void onClick(View v) { pinVerifiedForChange = false; pinAction = 3; pinBuf = ""; render(a); }
            });
            row(a, g, ClaudeIcon.LOGOUT, 0xfff97316, "Reset Parental PIN", null, true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pinVerifiedForChange = false;
                    pinAction = 4;
                    pinBuf = "";
                    Toast.makeText(a, "Enter current PIN to reset", Toast.LENGTH_SHORT).show();
                    render(a);
                }
            });
        }
        body.addView(g);

        // Interactive 3D Glass PIN Pad (D-Pad & Touch friendly)
        String padPrompt = !hasPin ? "Set New 4-Digit PIN"
                : pinAction == 1 ? "Enter PIN to Disable Protection"
                : pinAction == 3 ? "Enter Current 4-Digit PIN to Change"
                : pinAction == 4 ? "Enter Current 4-Digit PIN to Reset"
                : (pinAction == 2 && pinVerifiedForChange) ? "Enter New 4-Digit PIN"
                : "Enter 4-Digit PIN to Unlock Session";
        GlassSpec pGs = activeGlass(a);
        int pPc = activePillIdx(a);
        header(a, padPrompt);
        LinearLayout padWrap = group(a);
        padWrap.setPadding(px(0.016f), px(0.012f), px(0.016f), px(0.012f));
        padWrap.setBackground(frostedGroupBg(themeAccentAt(pGs, pPc, 0), drawerOpacity(a) / 100f));

        StringBuilder dots = new StringBuilder();
        for (int di = 0; di < 4; di++) {
            if (di > 0) dots.append("   ");
            dots.append(di < pinBuf.length() ? "\u25CF" : "\u25CB");
        }
        TextView dotDisp = new TextView(a);
        dotDisp.setText(dots.toString());
        dotDisp.setTextColor(0xffffffff);
        dotDisp.setShadowLayer(5f, 0f, 1.5f, 0xeb000000);
        dotDisp.setGravity(Gravity.CENTER);
        dotDisp.setTypeface(menuFont(true));
        sz(dotDisp, 0.024f);
        dotDisp.setPadding(0, px(0.006f), 0, px(0.012f));
        padWrap.addView(dotDisp);

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"\u232B", "0", "\u2713"}};
        for (int r = 0; r < keys.length; r++) {
            LinearLayout kr = new LinearLayout(a);
            kr.setOrientation(LinearLayout.HORIZONTAL);
            kr.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final String k = keys[r][c];
                boolean isConfirm = "\u2713".equals(k);
                TextView btn = new TextView(a);
                btn.setText(k);
                btn.setTextColor(0xffffffff);
                btn.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
                btn.setGravity(Gravity.CENTER);
                btn.setTypeface(menuFont(true));
                sz(btn, 0.019f);
                int[] kc = themePillColors(pGs, pPc, r * 3 + c, isConfirm);
                setPillBg(btn, kc[0], kc[1], isConfirm, -1f);
                btn.setClickable(true);
                btn.setFocusable(true);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if ("\u232B".equals(k)) {
                            if (pinBuf.length() > 0) pinBuf = pinBuf.substring(0, pinBuf.length() - 1);
                            render(a);
                            return;
                        }
                        if ("\u2713".equals(k)) {
                            handlePinConfirm(a);
                            return;
                        }
                        if (pinBuf.length() < 4) {
                            pinBuf += k;
                            if (pinBuf.length() == 4) handlePinConfirm(a);
                            else render(a);
                        }
                    }
                });
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, px(0.052f), 1f);
                klp.setMargins(px(0.005f), px(0.004f), px(0.005f), px(0.004f));
                kr.addView(btn, klp);
            }
            padWrap.addView(kr);
        }
        body.addView(padWrap);

    }

    private static void handlePinConfirm(final Activity a) {
        if (pinBuf.length() < 4) {
            Toast.makeText(a, "Enter 4 digits", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean hasPin = ClaudePc.hasPin(a);
        if (!hasPin || (pinAction == 2 && pinVerifiedForChange)) {
            ClaudePc.enable(a.getApplicationContext(), pinBuf);
            ClaudeIptv.lockSession();
            pinBuf = "";
            pinAction = 0;
            pinVerifiedForChange = false;
            Toast.makeText(a, "PIN saved & Parental Lock Active", Toast.LENGTH_SHORT).show();
            render(a);
            return;
        }
        if (pinAction == 3) {
            if (ClaudePc.checkPin(a.getApplicationContext(), pinBuf)) {
                pinVerifiedForChange = true;
                pinAction = 2;
                pinBuf = "";
                Toast.makeText(a, "Current PIN verified — enter new 4-digit PIN", Toast.LENGTH_SHORT).show();
            } else {
                pinBuf = "";
                Toast.makeText(a, "Wrong current PIN", Toast.LENGTH_SHORT).show();
            }
            render(a);
            return;
        }
        if (pinAction == 4) {
            if (ClaudePc.checkPin(a.getApplicationContext(), pinBuf)) {
                pinBuf = "";
                pinAction = 0;
                showSingleInputDialog(a, "Reset Parental PIN", "Type RESET to clear the PIN", "", new InputCb() {
                    @Override public void ok(String val) {
                        if ("RESET".equalsIgnoreCase(val.trim())) {
                            ClaudePc.reset(a.getApplicationContext());
                            ClaudeIptv.lockSession();
                            pinBuf = ""; pinAction = 0; pinVerifiedForChange = false;
                            render(a);
                            Toast.makeText(a, "Parental PIN reset", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(a, "Type RESET to confirm", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            } else {
                pinBuf = "";
                Toast.makeText(a, "Wrong current PIN", Toast.LENGTH_SHORT).show();
                render(a);
            }
            return;
        }
        if (pinAction == 1) {
            if (ClaudePc.disable(a.getApplicationContext(), pinBuf)) {
                ClaudeIptv.unlockSessionWithPin();
                pinBuf = "";
                pinAction = 0;
                pinVerifiedForChange = false;
                Toast.makeText(a, "Parental Lock Disabled", Toast.LENGTH_SHORT).show();
            } else {
                pinBuf = "";
                Toast.makeText(a, "Wrong PIN", Toast.LENGTH_SHORT).show();
            }
            render(a);
            return;
        }
        if (ClaudePc.checkPin(a.getApplicationContext(), pinBuf)) {
            ClaudeIptv.unlockSessionWithPin();
            pinBuf = "";
            Toast.makeText(a, "PIN verified — Adult & Locked categories unlocked for session", Toast.LENGTH_SHORT).show();
        } else {
            pinBuf = "";
            Toast.makeText(a, "Incorrect PIN", Toast.LENGTH_SHORT).show();
        }
        render(a);
    }

    interface InputCb { void ok(String val); }

    private static void showSingleInputDialog(final Activity a, String title, String hint, String initVal, final InputCb cb) {
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setHint(hint);
        if (initVal != null) et.setText(initVal);
        et.setTextColor(0xffffffff);
        et.setHintTextColor(0x99cbd5e1);
        et.setSingleLine(true);
        et.setPadding(px(0.018f), px(0.012f), px(0.018f), px(0.012f));
        GradientDrawable eb = new GradientDrawable();
        eb.setColor(0xff0f172a);
        eb.setCornerRadius(px(0.014f));
        eb.setStroke(Math.max(2, px(0.0015f)), 0xff38bdf8);
        et.setBackground(eb);
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(a, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(title)
                .setView(et)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        if (cb != null) cb.ok(et.getText().toString());
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        if (dlg.getWindow() != null && (curPage() == PAGE_PARENT || (title != null && title.toLowerCase(java.util.Locale.US).contains("pin")))) {
            dlg.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        ClaudeHome.attachTvSettingsKey(dlg, a);
        ClaudeDialog.show(dlg);
    }

    private static void showM3uAddDialog(final Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(0.020f), px(0.012f), px(0.020f), px(0.012f));

        final android.widget.EditText etName = new android.widget.EditText(a);
        etName.setHint("Playlist Name (e.g. Sports M3U)");
        etName.setTextColor(0xffffffff);
        etName.setHintTextColor(0x99cbd5e1);
        etName.setSingleLine(true);

        final android.widget.EditText etUrl = new android.widget.EditText(a);
        etUrl.setHint("http://.../playlist.m3u8 or .m3u");
        etUrl.setTextColor(0xffffffff);
        etUrl.setHintTextColor(0x99cbd5e1);
        etUrl.setSingleLine(true);

        box.addView(etName);
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-1, -2);
        up.topMargin = px(0.010f);
        box.addView(etUrl, up);

        android.app.AlertDialog m3uDlg = new android.app.AlertDialog.Builder(a, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Add M3U / M3U8 Playlist")
                .setView(box)
                .setPositiveButton("Add & Load", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String u = etUrl.getText().toString().trim();
                        if (u.length() == 0) {
                            Toast.makeText(a, "Enter M3U URL", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        ClaudeIptv.addM3uPlaylist(a.getApplicationContext(), etName.getText().toString(), u);
                        ClaudeIptv.refreshPlaylists(a.getApplicationContext(), new ClaudeIptv.Cb() {
                            @Override public void done(boolean ok, String msg) {}
                        });
                        render(a);
                        Toast.makeText(a, "Added M3U playlist & loading...", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        ClaudeHome.attachTvSettingsKey(m3uDlg, a);
        ClaudeDialog.show(m3uDlg);
    }



    // =========================================================================================================

    // PAGE: ABOUT S.TV

    // =========================================================================================================

    /** Every section with what it runs on and what it can do (Settings > About S.TV+). */
    private static final String[][] ABOUT = {
        {"S.TV+", "All in One Entertainment",
            "S.TV+ brings live TV, IPTV, YouTube, every OTT app, music, radio and your own videos and songs together.\n"
            + "• One square Settings button in the corner of every section; each section shows only its own options\n"
            + "• 3D glass look with 110+ themes and 110+ pill colours, Small / Medium / Big text\n"
            + "• Live RAM and storage on the Home screen\n• Parental lock for adult channels"},
        {"IPTV+", "Xtream Codes API · 14,890 live channels",
            "Runs on your IPTV provider's Xtream Codes (player_api) account; M3U playlists also work.\n"
            + "• Live TV, Movies, Series, Radio and Favourites\n• Filter by Country → Language → Category (50+ countries)\n"
            + "• ExoPlayer hardware decoding for MPEG-TS and HLS, 4K / FHD / HD\n• Programme guide (EPG) on single tap, audio language switch\n"
            + "• Channels the server does not send are moved to the end of every list\n• Backup sources tried automatically, 31,000+ channel logos"},
        {"Jio TV+", "Jio account (OTP login) · Jio's own player",
            "Plays the Jio TV channel line-up with your Jio number (OTP login in Settings).\n"
            + "• Double tap: channel bar that stays until the next double tap\n• Single tap: Home, TV Guide (EPG), Quality & Audio language, Channels, Settings\n"
            + "• Swipe left/right half of the screen for brightness / volume"},
        {"S.CINEMA+", "HD Movies & Curated Streams",
            "In-app movie player with HD movies and curated channels."},
        {"YT TV+", "YouTube in a full-screen TV player",
            "YouTube and YouTube Music without the clutter.\n• Ads skipped; the video's thumbnail shows while it starts instead of a black screen\n"
            + "• Endless home feed and endless Recommended videos with thumbnails\n• Voice and keyword search on screen; Home and YT Music inside Settings\n"
            + "• Highest quality locked automatically, sponsor segments skipped"},
        {"S.OTT+", "26 OTT streaming apps in desktop-site mode",
            "Bilibili, JioHotstar, Netflix, Prime Video, Sony LIV, ZEE5, Crunchyroll, MX Player, Apple TV+, Sun NXT, aha, hoichoi, ManoramaMAX, "
            + "Chaupal, STAGE, ShemarooMe, Eros Now, Hungama, EPIC ON, WAVES, discovery+, DocuBay, Lionsgate Play, MUBI, Viki, iQIYI.\n"
            + "• Real app logos, each service full screen in desktop mode (log in with your own subscription)\n• App list, Back and Reload inside Settings"},
        {"S.Music+", "12 online music, podcast & audio hubs in desktop-site mode",
            "JioSaavn, Spotify, YouTube Music, Gaana, Apple Music, Amazon Music, Saregama, Hungama Music, SoundCloud, Audiomack, Kuku FM, Pocket FM.\n"
            + "• Dedicated emerald studio player hub without Open App prompts\n• App list, Back and Reload inside Settings"},
        {"Music Player+", "Songs stored on this device",
            "Plays MP3 / AAC / FLAC / WAV from the phone or tablet.\n• Spinning gold-rim disc with the song's own artwork\n"
            + "• Shuffle, repeat, ±10 s, previous / next, speed 0.5×–2×, live equaliser\n• Folders and songs listed inside Settings"},
        {"Video Player+", "Videos stored on this device",
            "MX-Player style player for MP4 / MKV / AVI etc.\n• Folders first; tapping a folder plays its videos as a playlist\n"
            + "• Gestures: brightness, volume, seek, double-tap ±10 s, lock, aspect ratio, speed\n• Hardware (ExoPlayer) decoding"},
        {"Radio & Music+", "Live radio and music stations",
            "All radio stations together and all music stations together.\n• Live equaliser and sound waves round the station logo\n"
            + "• Station list, categories and search inside Settings; station strip at the bottom"},
        {"S.TV+", "Free Dish & web TV",
            "Free Dish (DD) and web TV channels with the bottom channel strip.\n• Double tap: channel strip; single tap: programme card with guide (EPG) and audio language"},
    };

    private static void pageAbout(final Activity a) {

        titleV.setText("About S.TV+");

        // the bilingual how-to guide first (scroll down for each section's details)
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.bottomMargin = px(0.012f);
        body.addView(ClaudeHowTo.build(a, shortPx, FONT_SCALE[fontIdx]), glp);

        header(a, "S.TV+ · All in One Entertainment");

        LinearLayout g = group(a);

        for (int i = 0; i < ABOUT.length; i++) {

            final int ii = i;

            row(a, g, ClaudeIcon.ABOUT, 0xff00d2ff, ABOUT[i][0], ABOUT[i][1], true, new View.OnClickListener() {

                @Override public void onClick(View v) { toggleAbout(ii); render(a); }

            });

            if (expandedAbout == i) detailBox(a, g, ABOUT[i][2]);

        }

        body.addView(g);

    }



    private static void toggleAbout(int idx) {

        expandedAbout = (expandedAbout == idx) ? -1 : idx;

    }



    private static void detailBox(Activity a, LinearLayout parent, String text) {
        // justified to both edges, bold, white on a solid deep gradient: easy to read
        ClaudeJustText d = new ClaudeJustText(a, text, shortPx * 0.015f * FONT_SCALE[fontIdx], 0xffffffff, true);
        d.setPadding(px(0.022f), px(0.014f), px(0.022f), px(0.016f));
        GlassSpec gs = activeGlass(a);
        int acc = themeAccentAt(gs, activePillIdx(a), 0);
        d.setBackground(frostedGroupBg(acc, Math.max(0.55f, drawerOpacity(a) / 100f)));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = px(0.004f);
        dlp.bottomMargin = px(0.010f);
        parent.addView(d, dlp);
    }



    // =========================================================================================================

    // UI BUILDER HELPERS

    // =========================================================================================================

    static LinearLayout group(Activity a) {

        LinearLayout g = new LinearLayout(a);

        g.setOrientation(LinearLayout.VERTICAL);

        g.setClipChildren(false);

        g.setClipToPadding(false);

        g.setPadding(px(0.012f), px(0.010f), px(0.012f), px(0.010f));

        GlassSpec gs = activeGlass(a);
        int acc = themeAccentAt(gs, activePillIdx(a), 0);
        g.setTag(Integer.valueOf(acc));
        g.setBackground(frostedGroupBg(acc, drawerOpacity(a) / 100f));

        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);

        gp.bottomMargin = px(0.010f);

        g.setLayoutParams(gp);

        return g;

    }

    private static android.graphics.drawable.Drawable frostedGroupBg(int accent, float f) {
        GlassSpec gs = curTheme();
        int pc = pillColorIdx;
        boolean zeroGlass = f <= 0.02f;
        boolean clearCrystal = gs != null && gs.isCrystal && !isDarkCrystal(gs);
        int effAcc = themeAccentAt(gs, pc, Math.abs(accent) % 6);
        int rimA = zeroGlass ? 0x4E : (clearCrystal ? Math.max(0x4E, Math.round(0x88 * Math.max(0.55f, f))) : Math.max(0x38, Math.round(0x80 * f)));
        int[] cols = zeroGlass ? null : themeGroupColors(gs, pc, accent, f, false);
        int rimRgb = ClaudeGloss.mix(effAcc, 0xffffffff, clearCrystal ? 0.55f : 0.35f) & 0x00ffffff;
        return new CrystalGlassSheetDrawable(
                cols,
                px(0.020f),
                zeroGlass ? 0f : f,
                effAcc,
                (Math.min(0xE6, rimA + 0x48) << 24) | 0xffffff,
                (rimA << 24) | rimRgb,
                (Math.max(0x42, rimA) << 24) | (ClaudeGloss.mix(rimRgb, 0xffffff, 0.32f) & 0x00ffffff),
                Math.max(1.2f, px(0.0015f)),
                false,
                gs != null && gs.isCrystal
        );
    }

    /** Zero-clipPath GPU-friendly 8D crystal glass sheet drawable with bevel rim, top meniscus, prism glint and bottom caustic (works in transparent & crystal plate-glass modes). */
    static final class CrystalGlassSheetDrawable extends android.graphics.drawable.Drawable {
        private final int[] bodyColors;
        private final float cornerRadius;
        private final float glassFrac;
        private final int accent;
        private final int rimTop, rimMid, rimBot;
        private final float strokeW;
        private final boolean largeSheet;
        private final boolean crystalPlate;

        private final android.graphics.Paint pBody = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pPrism = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pTop = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pBot = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pInnerRim = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pOuterRim = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pTopEdge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        private final android.graphics.RectF rOuter = new android.graphics.RectF();
        private final android.graphics.RectF rInner = new android.graphics.RectF();
        private final android.graphics.RectF rTop = new android.graphics.RectF();
        private final android.graphics.RectF rBot = new android.graphics.RectF();
        private float cr, crInner, crTop, crBot;
        private float edgeX0, edgeX1, edgeY;
        private int lastL = Integer.MIN_VALUE, lastT = Integer.MIN_VALUE, lastW = -1, lastH = -1;

        CrystalGlassSheetDrawable(int[] bodyColors, float cornerRadius, float glassFrac, int accent,
                int rimTop, int rimMid, int rimBot, float strokeW, boolean largeSheet) {
            this(bodyColors, cornerRadius, glassFrac, accent, rimTop, rimMid, rimBot, strokeW, largeSheet, false);
        }

        CrystalGlassSheetDrawable(int[] bodyColors, float cornerRadius, float glassFrac, int accent,
                int rimTop, int rimMid, int rimBot, float strokeW, boolean largeSheet, boolean crystalPlate) {
            this.bodyColors = bodyColors;
            this.cornerRadius = cornerRadius;
            this.glassFrac = glassFrac;
            this.accent = accent;
            this.rimTop = rimTop;
            this.rimMid = rimMid;
            this.rimBot = rimBot;
            this.strokeW = Math.max(1f, strokeW);
            this.largeSheet = largeSheet;
            this.crystalPlate = crystalPlate;
            pInnerRim.setStyle(android.graphics.Paint.Style.STROKE);
            pInnerRim.setStrokeWidth(Math.max(1f, this.strokeW * (crystalPlate ? 0.85f : 0.72f)));
            pOuterRim.setStyle(android.graphics.Paint.Style.STROKE);
            pOuterRim.setStrokeWidth(this.strokeW);
            pTopEdge.setStyle(android.graphics.Paint.Style.STROKE);
            pTopEdge.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            pTopEdge.setStrokeWidth(Math.max(1.2f, this.strokeW * (crystalPlate ? 1.05f : 0.85f)));
        }

        private void rebuildGeometry(android.graphics.Rect b) {
            lastL = b.left; lastT = b.top; lastW = b.width(); lastH = b.height();
            float inset = strokeW * 0.5f + 0.5f;
            rOuter.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            float w = rOuter.width(), h = rOuter.height();
            if (w <= 2f || h <= 2f) return;

            cr = Math.max(4f, Math.min(cornerRadius, Math.min(w, h) * 0.45f));
            float innerOff = Math.max(1.5f, strokeW * 1.05f);
            rInner.set(rOuter.left + innerOff, rOuter.top + innerOff, rOuter.right - innerOff, rOuter.bottom - innerOff);
            crInner = Math.max(2f, cr - innerOff * 0.7f);

            int acRgb = accent & 0x00ffffff;
            int cyanMix = ClaudeGloss.mix(acRgb | 0xff000000, crystalPlate ? 0xffffffff : 0xffbae6fd, crystalPlate ? 0.62f : 0.55f) & 0x00ffffff;
            boolean zeroGlass = (bodyColors == null);

            if (zeroGlass) {
                pBody.setShader(new android.graphics.LinearGradient(
                        rOuter.left, rOuter.top, rOuter.right, rOuter.bottom,
                        new int[] {0x12ffffff, (0x06 << 24) | acRgb, (0x0c << 24) | cyanMix},
                        new float[] {0f, 0.52f, 1f},
                        android.graphics.Shader.TileMode.CLAMP));
            } else {
                pBody.setShader(new android.graphics.LinearGradient(
                        rOuter.left, rOuter.top, rOuter.right, rOuter.bottom,
                        bodyColors, null, android.graphics.Shader.TileMode.CLAMP));
            }

            // Soft diagonal crystal catchlight across upper-left corner (minimal haze on plate glass)
            int pA0 = (zeroGlass || crystalPlate)
                    ? (largeSheet ? 0x20 : 0x2A)
                    : Math.round((largeSheet ? 0x24 : 0x34) * Math.max(0.50f, glassFrac));
            int pA1 = (zeroGlass || crystalPlate)
                    ? (largeSheet ? 0x08 : 0x0E)
                    : Math.round((largeSheet ? 0x0A : 0x14) * Math.max(0.50f, glassFrac));
            pPrism.setShader(new android.graphics.LinearGradient(
                    rOuter.left, rOuter.top, rOuter.left + w * 0.58f, rOuter.top + h * 0.58f,
                    new int[] {(pA0 << 24) | 0xffffff, (pA1 << 24) | cyanMix, 0x00ffffff},
                    new float[] {0f, 0.48f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));

            // Razor-crisp top crystal meniscus band (sleek specular ribbon without milky fog)
            float menH = (zeroGlass || crystalPlate)
                    ? Math.max(14f, Math.min(largeSheet ? cr * 1.25f : Math.min(h * 0.24f, cr * 1.6f), h * 0.28f))
                    : Math.max(18f, Math.min(largeSheet ? cr * 1.75f : Math.min(h * 0.32f, cr * 2.1f), h * 0.40f));
            rTop.set(rOuter.left + 1.5f, rOuter.top + 1.2f, rOuter.right - 1.5f, Math.min(rOuter.bottom - 2f, rOuter.top + menH));
            crTop = Math.max(2f, cr - 1.2f);
            int topA0 = (zeroGlass || crystalPlate) ? (largeSheet ? 0x2E : 0x3E) : (largeSheet ? 0x3E : 0x54);
            int topA1 = (zeroGlass || crystalPlate) ? (largeSheet ? 0x0C : 0x14) : (largeSheet ? 0x14 : 0x20);
            pTop.setShader(new android.graphics.LinearGradient(
                    0, rTop.top, 0, rTop.bottom,
                    new int[] {(topA0 << 24) | 0xffffff, (topA1 << 24) | 0xffffff, 0x00ffffff},
                    new float[] {0f, 0.42f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));

            // Subtle lower caustic glass bounce along the bottom bevel
            float causH = Math.max(10f, Math.min(cr * 1.10f, h * 0.15f));
            rBot.set(rOuter.left + 2f, Math.max(rOuter.top + 2f, rOuter.bottom - causH), rOuter.right - 2f, rOuter.bottom - 1.2f);
            crBot = Math.max(2f, cr - 1.5f);
            int botA = (zeroGlass || crystalPlate) ? (largeSheet ? 0x1E : 0x2C) : (largeSheet ? 0x24 : 0x36);
            pBot.setShader(new android.graphics.LinearGradient(
                    0, rBot.top, 0, rBot.bottom,
                    new int[] {0x00ffffff, (botA << 24) | cyanMix},
                    null, android.graphics.Shader.TileMode.CLAMP));

            // Inner bevel specular edge + luminous outer prism rim
            int inTopA = (zeroGlass || crystalPlate) ? 0xB8 : 0xa6;
            int inBotA = (zeroGlass || crystalPlate) ? 0x62 : 0x5c;
            pInnerRim.setShader(new android.graphics.LinearGradient(
                    0, rInner.top, 0, rInner.bottom,
                    new int[] {(inTopA << 24) | 0xffffff, 0x18ffffff, (inBotA << 24) | cyanMix},
                    new float[] {0f, 0.48f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            pOuterRim.setShader(new android.graphics.LinearGradient(
                    0, rOuter.top, 0, rOuter.bottom,
                    new int[] {rimTop, rimMid, rimBot},
                    new float[] {0f, 0.48f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));

            // Crisp razor center specular glint along top glass edge
            edgeX0 = rOuter.left + cr * 0.85f;
            edgeX1 = rOuter.right - cr * 0.85f;
            edgeY = rOuter.top + 1.1f;
            if (edgeX1 > edgeX0 + 8f) {
                pTopEdge.setShader(new android.graphics.LinearGradient(
                        edgeX0, edgeY, edgeX1, edgeY,
                        new int[] {0x00ffffff, ((zeroGlass || crystalPlate) ? 0xF8 : 0xF2) << 24 | 0xffffff, 0x00ffffff},
                        new float[] {0f, 0.50f, 1f},
                        android.graphics.Shader.TileMode.CLAMP));
            }
        }

        @Override
        public void draw(android.graphics.Canvas cv) {
            android.graphics.Rect b = getBounds();
            if (b.width() <= 4 || b.height() <= 4) return;
            if (b.left != lastL || b.top != lastT || b.width() != lastW || b.height() != lastH) {
                rebuildGeometry(b);
            }
            if (rOuter.width() <= 2f || rOuter.height() <= 2f) return;
            cv.drawRoundRect(rOuter, cr, cr, pBody);
            cv.drawRoundRect(rOuter, cr, cr, pPrism);
            cv.drawRoundRect(rTop, crTop, crTop, pTop);
            cv.drawRoundRect(rBot, crBot, crBot, pBot);
            cv.drawRoundRect(rInner, crInner, crInner, pInnerRim);
            cv.drawRoundRect(rOuter, cr, cr, pOuterRim);
            if (edgeX1 > edgeX0 + 8f) {
                cv.drawLine(edgeX0, edgeY, edgeX1, edgeY, pTopEdge);
            }
        }

        @Override
        public void getOutline(android.graphics.Outline o) {
            android.graphics.Rect b = getBounds();
            if (!b.isEmpty()) {
                o.setRoundRect(b, Math.max(4f, Math.min(cornerRadius, Math.min(b.width(), b.height()) * 0.45f)));
                if (android.os.Build.VERSION.SDK_INT >= 21) {
                    o.setAlpha((crystalPlate || glassFrac <= 0.02f) ? 0f : Math.min(0.40f, glassFrac * 0.40f));
                }
            }
        }

        @Override public void setAlpha(int alpha) { pBody.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { pBody.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Deep frosted group card so app sections stay separated while scaling 0%<->100% with Glass Opacity. */
    private static LinearLayout frostedGroup(Activity a, int accent) {
        LinearLayout g = new LinearLayout(a);
        noFocusBox(g);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setClipChildren(false);
        g.setClipToPadding(false);
        g.setPadding(px(0.012f), px(0.012f), px(0.012f), px(0.008f));
        g.setTag(Integer.valueOf(accent));
        g.setBackground(frostedGroupBg(accent, drawerOpacity(a) / 100f));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.bottomMargin = px(0.012f);
        g.setLayoutParams(gp);
        return g;
    }

    /** Section title label inside body or inside a frosted group container. */
    private static void groupHeader(Activity a, LinearLayout parent, String text, int accent) {
        TextView h = new TextView(a);
        h.setText(text.toUpperCase(java.util.Locale.US));
        h.setTextColor(0xffffffff);
        h.setShadowLayer(6f, 0f, 1.5f, 0xdd000000);
        mf(h, T_HEADER, true);
        h.setPadding(px(0.006f), px(0.004f), px(0.006f), px(0.008f));
        parent.addView(h);
    }

    static void header(Activity a, String text) {

        GlassSpec gs = activeGlass(a);

        TextView h = new TextView(a);

        h.setText(text.toUpperCase(java.util.Locale.US));

        h.setTextColor(0xffffffff);

        h.setShadowLayer(6f, 0f, 1.5f, 0xdd000000);

        mf(h, T_HEADER, true);

        h.setPadding(px(0.008f), px(0.014f), px(0.008f), px(0.006f));

        body.addView(h);

    }



    private static int rowCounter;

    static void row(Activity a, LinearLayout g, int icon, int color, String title, String value, boolean chevron, View.OnClickListener l) {

        GlassSpec gs = activeGlass(a);

        LinearLayout r = new LinearLayout(a);

        r.setOrientation(LinearLayout.HORIZONTAL);

        r.setGravity(Gravity.CENTER_VERTICAL);

        r.setMinimumHeight(hpx(0.058f));

        r.setPadding(px(0.020f), px(0.010f), px(0.020f), px(0.010f));



        int pc = activePillIdx(a);
        int idx = rowCounter++;
        int[] rc = themePillColors(gs, pc, idx, false);
        int pBg1 = rc[0];
        int pBg2 = rc[1];

        setPillBg(r, pBg1, pBg2, false, -1f);

        FrameLayout tab = new FrameLayout(a);
        setPillBg(tab, pBg1, pBg2, false, -1f);
        tab.setElevation((gs != null && gs.isCrystal) ? 0f : px(0.005f));
        int orbColor = themeOrbColor(gs, pc, color, idx);
        ClaudeOrb orb = new ClaudeOrb(a, icon, orbColor, 0xffffffff).passive();
        tab.addView(orb, new FrameLayout.LayoutParams(px(0.044f), px(0.044f), Gravity.CENTER));
        r.setMinimumHeight(hpx(0.058f));



        LinearLayout mid = new LinearLayout(a);

        mid.setOrientation(LinearLayout.VERTICAL);

        mid.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -2, 1.0f);

        mp.leftMargin = 0;

        mp.rightMargin = px(0.008f);



        TextView t = new TextView(a);

        t.setText(title);

        t.setTextColor(0xffffffff);

        t.setShadowLayer(6f, 0f, 1.5f, 0xeb000000);

        mf(t, T_ROW, false);

        t.setSingleLine(true);

        t.setEllipsize(android.text.TextUtils.TruncateAt.END);

        mid.addView(t);

        r.addView(mid, mp);



        if (value != null && !value.isEmpty()) {
            Boolean st = toggleState(value);
            if (st != null) {
                float den = a.getResources().getDisplayMetrics().density;
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(Math.round(44 * den), Math.round(22 * den));
                vp.rightMargin = px(0.006f);
                r.addView(makeToggleSwitch(a, switchCounter++, st.booleanValue()), vp);
            } else {
                TextView s = new TextView(a);
                s.setText(value);
                boolean isAct = "Active".equalsIgnoreCase(value.trim()) || "Running".equalsIgnoreCase(value.trim()) || "Playing".equalsIgnoreCase(value.trim()) || "Signed In".equalsIgnoreCase(value.trim());
                s.setTextColor(0xffffffff);
                s.setTypeface(menuFont(isAct));
                s.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);
                sz(s, isAct ? T_CHIP : T_VALUE);
                s.setSingleLine(true);
                s.setMaxWidth(px(0.18f));
                s.setEllipsize(android.text.TextUtils.TruncateAt.END);
                if (isAct) {
                    int[] acCols = themePillColors(gs, pc, idx, true);
                    setPillBg(s, acCols[0], acCols[1], true, px(0.014f));
                    s.setPadding(px(0.010f), px(0.003f), px(0.010f), px(0.003f));
                }
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-2, -2);
                vp.rightMargin = px(0.006f);
                r.addView(s, vp);
            }
        }



        if (chevron) {

            TextView chev = new TextView(a);

            chev.setText(" \u203A");

            chev.setTextColor(0xffffffff);

            chev.setShadowLayer(4.5f, 0f, 1.2f, 0xeb000000);

            chev.setTypeface(menuFont(true));

            sz(chev, 0.024f);

            r.addView(chev, new LinearLayout.LayoutParams(-2, -2));

        }



        if (l != null) {

            r.setClickable(true);

            r.setOnClickListener(l);

        }

        LinearLayout line = new LinearLayout(a);
        line.setGravity(Gravity.CENTER_VERTICAL);
        
        line.addView(tab, new LinearLayout.LayoutParams(px(0.062f), hpx(0.058f)));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
        rlp.leftMargin = px(0.008f);
        line.addView(r, rlp);
        if (l != null) {
            tab.setClickable(true);
            tab.setOnClickListener(l);
            tab.setTag("nofocus");          // touch only: the remote stops once per row, on the label pill
            line.setClickable(true);
            line.setTag("nofocus");
            line.setOnClickListener(l);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(0.009f);
        g.addView(line, lp);

    }



    private static int subCounter;

    static LinearLayout check(Activity a, LinearLayout g, String title, String badge, boolean sel, View.OnClickListener l) {
        if (extraCapActive && g == extraTargetGroup) {
            int pos = extraCheckIdx++;
            extraTotalChecks++;
            if (pos < extraCapStart || pos >= extraCapEnd) return null;
        }

        GlassSpec gs = activeGlass(a);

        LinearLayout r = new LinearLayout(a);

        r.setOrientation(LinearLayout.HORIZONTAL);

        r.setGravity(Gravity.CENTER_VERTICAL);

        r.setMinimumHeight(hpx(0.058f));

        r.setPadding(px(0.020f), px(0.012f), px(0.020f), px(0.012f));



        int pc = activePillIdx(a);
        int idx = subCounter++;
        int[] cols = themePillColors(gs, pc, idx, sel);
        setPillBg(r, cols[0], cols[1], sel, -1f);



        TextView mark = new TextView(a);

        mark.setText(sel ? "\u25CF" : "\u25CB");

        int dotCol = ClaudeGloss.mix(themeAccentAt(gs, pc, idx), 0xffffffff, 0.42f) | 0xff000000;
        mark.setTextColor(sel ? dotCol : 0xb8ffffff);
        mark.setShadowLayer(4f, 0f, 1f, 0xeb000000);

        sz(mark, 0.020f);

        mark.setGravity(Gravity.CENTER);
        r.addView(mark, new LinearLayout.LayoutParams(px(0.048f), -2));



        TextView t = new TextView(a);

        t.setText(title);

        t.setTextColor(0xffffffff);

        t.setShadowLayer(4.8f, 0f, 1.2f, 0xeb000000);

        mf(t, T_ROW, sel);

        t.setSingleLine(false);
        t.setMaxLines(2);

        t.setEllipsize(android.text.TextUtils.TruncateAt.END);

        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1.0f);

        tp.leftMargin = px(0.012f);

        tp.rightMargin = px(0.008f);

        r.addView(t, tp);



        if (badge != null && !badge.isEmpty()) {
            Boolean st = toggleState(badge);
            if (st != null) {
                float den = a.getResources().getDisplayMetrics().density;
                r.addView(makeToggleSwitch(a, switchCounter++, st.booleanValue()),
                        new LinearLayout.LayoutParams(Math.round(44 * den), Math.round(22 * den)));
            } else {
                TextView b = new TextView(a);
                b.setText(badge);
                b.setTextColor(0xf2ffffff);
                b.setShadowLayer(4f, 0f, 1f, 0xeb000000);
                mf(b, T_VALUE, false);
                r.addView(b, new LinearLayout.LayoutParams(-2, -2));
            }
        }



        if (l != null) {

            r.setClickable(true);

            r.setOnClickListener(l);

        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);

        lp.bottomMargin = px(0.008f);

        g.addView(r, lp);
        return r;

    }

    private static Boolean toggleState(String s) {
        if (s == null) return null;
        String vt = s.trim();
        if ("On".equalsIgnoreCase(vt) || "Enabled".equalsIgnoreCase(vt) || "Visible".equalsIgnoreCase(vt) || "Shown".equalsIgnoreCase(vt)) return Boolean.TRUE;
        if ("Off".equalsIgnoreCase(vt) || "Disabled".equalsIgnoreCase(vt) || "Hidden".equalsIgnoreCase(vt)) return Boolean.FALSE;
        return null;
    }

    private static FrameLayout makeToggleSwitch(Activity a, int idx, boolean isOn) {
        float den = a.getResources().getDisplayMetrics().density;
        int swH = Math.round(22 * den), thSz = Math.round(18 * den);
        GlassSpec gs = activeGlass(a);
        int pc = activePillIdx(a);
        int acc = themeAccentAt(gs, pc, idx);
        int accHi = ClaudeDomeDrawable.lighter(acc, 1.24f) | 0xff000000;
        int accMid = ClaudeGloss.mix(acc, accHi, 0.45f) | 0xff000000;
        int accDeep = ClaudeDomeDrawable.darker(acc, 0.80f) | 0xff000000;
        boolean diamond = isClearDiamondTheme(gs) && pc <= 0;
        FrameLayout swTrack = new FrameLayout(a);
        GradientDrawable trackBg;
        if (isOn) {
            int o1 = 0xec000000 | (accDeep & 0x00ffffff);
            int o2 = 0xf4000000 | (accMid & 0x00ffffff);
            int o3 = 0xec000000 | (accHi & 0x00ffffff);
            trackBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {o3, o2, o1});
            trackBg.setStroke(Math.max(1, Math.round(1.5f * den)), diamond ? 0xeaffffff : (0xe4000000 | (ClaudeGloss.mix(accHi, 0xffffffff, 0.45f) & 0x00ffffff)));
        } else {
            int off1 = ClaudeGloss.mix(accDeep, 0xff1e293b, 0.72f) & 0x00ffffff;
            int off2 = ClaudeGloss.mix(accDeep, 0xff0f172a, 0.84f) & 0x00ffffff;
            trackBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x96000000 | off1, 0x86000000 | off2});
            trackBg.setStroke(Math.max(1, Math.round(1.3f * den)), 0x99ffffff);
        }
        trackBg.setCornerRadius(swH / 2f);
        swTrack.setBackground(trackBg);
        View thumb = new View(a);
        GradientDrawable thumbBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                isOn ? new int[] {0xffffffff, 0xfff0f9ff} : new int[] {0xf4ffffff, 0xffcbd5e1});
        thumbBg.setShape(GradientDrawable.OVAL);
        thumbBg.setStroke(Math.max(1, Math.round(1.5f * den)), isOn ? acc : 0x9994a3b8);
        thumb.setBackground(thumbBg);
        thumb.setElevation(4f * den);
        FrameLayout.LayoutParams thLp = new FrameLayout.LayoutParams(thSz, thSz,
                Gravity.CENTER_VERTICAL | (isOn ? Gravity.END : Gravity.START));
        int pad = Math.round(2 * den);
        thLp.leftMargin = pad;
        thLp.rightMargin = pad;
        swTrack.addView(thumb, thLp);
        return swTrack;
    }

}

