package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class ClaudeHookInstrumentation extends Instrumentation {
    private static final String TAG = "STV_HOOK";
    private final Instrumentation mBase;
    private final Context mContext;

    public ClaudeHookInstrumentation(Instrumentation base, Context context) {
        this.mBase = base;
        this.mContext = context;
        copyFields(base, this);
    }

    private static void copyFields(Instrumentation src, Instrumentation dst) {
        Class<?> c = Instrumentation.class;
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    f.set(dst, f.get(src));
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
    }

    private void redirectIntentIfNeeded(Intent intent) {
        if (intent == null) return;
        String cls = intent.getComponent() != null ? intent.getComponent().getClassName() : null;
        String pkg = intent.getPackage();
        if (pkg == null && intent.getComponent() != null) {
            pkg = intent.getComponent().getPackageName();
        }
        String act = intent.getAction();

        Log.e(TAG, "execStartActivity intent: act=" + act + ", pkg=" + pkg + ", cls=" + cls);

        String targetAct = cls;
        String targetPlugin = null;

        // Only redirect explicit MicroG intents when microg_runtime is bundled; NEVER hijack YouTube / YouTube Music / Morphe
        if ("app.revanced.android.gms".equals(pkg) || (cls != null && cls.startsWith("org.microg.gms"))) {
            if (ClaudePluginManager.hasPluginApk(mContext, "microg_runtime")) {
                targetPlugin = "microg_runtime";
                if (targetAct == null) targetAct = "org.microg.gms.ui.MainSettingsActivity";
            }
        }

        if (targetPlugin != null) {
            intent.setClassName(mContext.getPackageName(), "com.jio.jioads.interstitial.InterstitialActivity");
            intent.putExtra("_TARGET_ACT_", targetAct);
            intent.putExtra("_PLUGIN_NAME_", targetPlugin);
            Log.e(TAG, "Redirected startActivity to plugin: " + targetPlugin + ", target=" + targetAct);
        }
    }

    public ActivityResult execStartActivity(
            Context who, IBinder contextThread, IBinder token, Activity target,
            Intent intent, int requestCode, Bundle options) {
        redirectIntentIfNeeded(intent);
        try {
            Method m = Instrumentation.class.getDeclaredMethod("execStartActivity",
                Context.class, IBinder.class, IBinder.class, Activity.class, Intent.class, int.class, Bundle.class);
            m.setAccessible(true);
            return (ActivityResult) m.invoke(mBase, who, contextThread, token, target, intent, requestCode, options);
        } catch (Throwable t) {
            Log.e(TAG, "execStartActivity reflection error", t);
            return null;
        }
    }

    public ActivityResult execStartActivity(
            Context who, IBinder contextThread, IBinder token, String target,
            Intent intent, int requestCode, Bundle options) {
        redirectIntentIfNeeded(intent);
        try {
            Method m = Instrumentation.class.getDeclaredMethod("execStartActivity",
                Context.class, IBinder.class, IBinder.class, String.class, Intent.class, int.class, Bundle.class);
            m.setAccessible(true);
            return (ActivityResult) m.invoke(mBase, who, contextThread, token, target, intent, requestCode, options);
        } catch (Throwable t) {
            Log.e(TAG, "execStartActivity reflection error", t);
            return null;
        }
    }

    @Override
    public Activity newActivity(ClassLoader cl, String className, Intent intent)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        if (intent != null && intent.hasExtra("_TARGET_ACT_")) {
            String target = intent.getStringExtra("_TARGET_ACT_");
            String plugin = intent.getStringExtra("_PLUGIN_NAME_");
            Log.e(TAG, "newActivity intercepting: target=" + target + ", plugin=" + plugin);
            try {
                TestHiddenApi.test();
                ClaudePluginManager.init(mContext);
                ClassLoader pluginCl = ClaudePluginManager.getClassLoader(mContext, plugin);
                Resources pluginRes = ClaudePluginManager.getResources(mContext, plugin);
                Application pluginApp = ClaudePluginManager.getOrCreateApplication(mContext, plugin);
                if (pluginCl != null) {
                    Class<?> actCls = pluginCl.loadClass(target);
                    Activity act = (Activity) actCls.newInstance();
                    if (pluginRes != null) {
                        ClaudePluginManager.setFieldDeep(act, "mResources", pluginRes);
                    }
                    if (pluginApp != null) {
                        ClaudePluginManager.setFieldDeep(act, "mApplication", pluginApp);
                    }
                    Log.e(TAG, "SUCCESSFULLY INSTANTIATED: " + actCls.getName());
                    return act;
                }
            } catch (Throwable t) {
                Log.e(TAG, "Failed to instantiate plugin activity: " + target, t);
            }
        }
        return mBase.newActivity(cl, className, intent);
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle) {
        Intent intent = activity.getIntent();
        boolean isPlugin = intent != null && intent.hasExtra("_TARGET_ACT_");
        if (isPlugin) {
            if ("com.jio.jioads.interstitial.InterstitialActivity".equals(activity.getClass().getName())) {
                // Plugin class failed to instantiate: never let InterstitialActivity crash on Theme.AppCompat / morphe_ic_link
                try { mBase.callActivityOnCreate(activity, icicle); } catch (Throwable ignore) {}
                try { ClaudePluginManager.setFieldDeep(activity, "mCalled", Boolean.TRUE); } catch (Throwable ignore) {}
                activity.finish();
                return;
            }
            String plugin = intent.getStringExtra("_PLUGIN_NAME_");
            Log.e(TAG, "callActivityOnCreate intercepting: " + activity.getClass().getName());
            if (intent.getAction() == null) {
                intent.setAction(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
            }
            try {
                ClaudePluginManager.injectActivityEnvironment(activity, plugin);
            } catch (Throwable t) {
                Log.e(TAG, "Failed to inject plugin activity environment", t);
            }
            ClaudePluginManager.sSuppressFinish = false;
        }
        try {
            Log.e(TAG, "callActivityOnCreate starting mBase for: " + activity.getClass().getName());
            mBase.callActivityOnCreate(activity, icicle);
            Log.e(TAG, "callActivityOnCreate completed for: " + activity.getClass().getName());
        } catch (Throwable t) {
            Log.e(TAG, "callActivityOnCreate error", t);
            throw t;
        }
    }
}
