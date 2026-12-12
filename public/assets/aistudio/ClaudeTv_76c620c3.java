package com.jio.jioplay.jiotvplustwo;

/** True on an Android TV box / TV: it must look and behave like the tablet (never the phone layouts). */
final class ClaudeTv {
    private ClaudeTv() {}
    private static Boolean tv;
    static boolean is(android.content.Context c) {
        if (tv == null) {
            try { android.app.UiModeManager u = (android.app.UiModeManager) c.getSystemService(android.content.Context.UI_MODE_SERVICE); tv = u != null && u.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION; } catch (Throwable e) { tv = false; }
        }
        return tv;
    }
}
