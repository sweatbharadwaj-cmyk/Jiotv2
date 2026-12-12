package com.jio.jioplay.jiotvplustwo;

import android.os.Build;
import android.util.Log;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

public class TestHiddenApi {
    private static final String TAG = "STV_TEST";

    public static void test() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                boolean ok = HiddenApiBypass.addHiddenApiExemptions("L");
                Log.e(TAG, "SUCCESS: Hidden API exemptions applied via HiddenApiBypass! Result=" + ok);
            } catch (Throwable t) {
                Log.e(TAG, "FAILED to apply hidden API exemptions via HiddenApiBypass", t);
            }
        }
    }
}
