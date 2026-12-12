package com.jio.jioplay.jiotvplustwo;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.util.regex.Pattern;

/** Parental control: a PIN switches adult categories and titles off everywhere (IPTV, search, favourites). */
final class ClaudePc {
    private ClaudePc() {}

    private static final Pattern ADULT = Pattern.compile("(?i)(\\bxxx\\b|porn|\\bsex|erotic|adult|18 ?\\+|\\bnsfw\\b|playboy|hustler|brazzers|redlight|red light|\\bhot (movies|series|videos|shows)|\\bnaughty|\\bnude|\\bstrip|babes|\\blust|camgirl|fetish|\\bmilf\\b|uncensored|\\bhentai)");

    static boolean on;
    private static String hash = "";

    static void load(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences("stv_pc", Context.MODE_PRIVATE);
            on = sp.getBoolean("on", false);
            hash = sp.getString("h", "");
            if (on && !sp.getBoolean("fix129", false)) {      // undo the accidental lock set during testing (owner never chose a PIN)
                on = false;
                sp.edit().putBoolean("on", false).putBoolean("fix129", true).apply();
            }
        } catch (Throwable ignore) {
        }
    }

    private static String h(String pin) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(("stvpc:" + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable e) {
            return pin;
        }
    }

    /** Turns the lock on with a new PIN. */
    static void enable(Context c, String pin) {
        on = true;
        hash = h(pin);
        c.getSharedPreferences("stv_pc", Context.MODE_PRIVATE).edit().putBoolean("on", true).putString("h", hash).apply();
    }

    /** Turns the lock off when the PIN is right. */
    static boolean disable(Context c, String pin) {
        if (!h(pin).equals(hash)) return false;
        on = false;
        c.getSharedPreferences("stv_pc", Context.MODE_PRIVATE).edit().putBoolean("on", false).apply();
        return true;
    }

    /** Forgot the PIN: switches the lock off without it (the owner confirms by typing RESET). */
    static void reset(Context c) {
        on = false;
        hash = "";
        c.getSharedPreferences("stv_pc", Context.MODE_PRIVATE).edit().putBoolean("on", false).putString("h", "").apply();
    }

    /** true when this name must be hidden right now. */
    static boolean blocked(String name) {
        return on && name != null && ADULT.matcher(name).find();
    }

    static boolean hasPin(Context c) {
        return hash != null && !hash.isEmpty();
    }

    static boolean checkPin(Context c, String pin) {
        return hash != null && h(pin).equals(hash);
    }

    static void setOn(Context c, boolean enable) {
        on = enable;
        c.getSharedPreferences("stv_pc", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply();
    }
}
