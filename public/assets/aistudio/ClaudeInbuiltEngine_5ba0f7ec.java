package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.util.Log;

public class ClaudeInbuiltEngine {
    private static final String TAG = "STV_INBUILT";

    public static synchronized void init(final Context ctx) {
        if (ctx == null) return;
        ClaudePluginManager.init(ctx);
        Log.e(TAG, "ClaudeInbuiltEngine initialized successfully");
    }

    public static void launchAstro(final Activity a) {
        if (a == null) return;
        init(a);
        ClaudePluginManager.launchProTube(a);
    }

    public static void launchMusic(final Activity a) {
        if (a == null) return;
        init(a);
        ClaudePluginManager.launchMusic(a);
    }

    public static void launchMicroG(final Activity a) {
        if (a == null) return;
        init(a);
        ClaudePluginManager.launchMicroG(a);
    }
}
