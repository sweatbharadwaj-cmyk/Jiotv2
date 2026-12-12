package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import android.content.SharedPreferences;

public class ClaudePluginManager {
    private static final String TAG = "STV_PLUGIN";
    private static volatile boolean initialized = false;
    public static volatile boolean sSuppressFinish = false;
    private static final Map<String, DexClassLoader> loaders = new HashMap<>();
    private static final Map<String, Resources> resourcesMap = new HashMap<>();
    private static final Map<String, Application> appMap = new HashMap<>();

    public static synchronized void init(Context ctx) {
        if (initialized || ctx == null) return;
        initialized = true;
        TestHiddenApi.test();
        try {
            hookPackageManager(ctx);
        } catch (Throwable t) {
            Log.e(TAG, "hookPackageManager init note", t);
        }
        try {
            hookActivityClient();
        } catch (Throwable t) {
            Log.e(TAG, "hookActivityClient init note", t);
        }
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Method curAtMethod = atClass.getDeclaredMethod("currentActivityThread");
            curAtMethod.setAccessible(true);
            Object activityThread = curAtMethod.invoke(null);
            if (activityThread != null) {
                Field instField = atClass.getDeclaredField("mInstrumentation");
                instField.setAccessible(true);
                android.app.Instrumentation original = (android.app.Instrumentation) instField.get(activityThread);
                if (!(original instanceof ClaudeHookInstrumentation)) {
                    ClaudeHookInstrumentation hooked = new ClaudeHookInstrumentation(original, ctx.getApplicationContext());
                    instField.set(activityThread, hooked);
                    Log.e(TAG, "ClaudeHookInstrumentation successfully installed!");
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to hook Instrumentation", t);
        }
    }

    public static void hookActivityClient() {
        try {
            Class<?> acClass = Class.forName("android.app.ActivityClient");
            Field isField = acClass.getDeclaredField("INTERFACE_SINGLETON");
            isField.setAccessible(true);
            final Object singleton = isField.get(null);
            if (singleton == null) return;

            Method getMethod = singleton.getClass().getMethod("get");
            final Object origIface = getMethod.invoke(singleton);
            if (origIface == null) return;

            Class<?> ifaceClass = Class.forName("android.app.IActivityClientController");
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                ifaceClass.getClassLoader(),
                new Class<?>[]{ifaceClass},
                new java.lang.reflect.InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        String name = method.getName();
                        if ("getTaskForActivity".equals(name)) {
                            if (args != null && args.length >= 2 && Boolean.TRUE.equals(args[1])) {
                                Log.e(TAG, "ActivityClientProxy: getTaskForActivity(onlyRoot=true) returning 1 for isTaskRoot!");
                                return 1;
                            }
                        }
                        if ("finishActivity".equals(name)) {
                            Log.e(TAG, "ActivityClientProxy: finishActivity called, sSuppressFinish=" + sSuppressFinish, new Throwable("finishActivity caller"));
                            if (sSuppressFinish) {
                                Log.e(TAG, "ActivityClientProxy: SUPPRESSED premature finishActivity!");
                                return false;
                            }
                        }
                        try {
                            return method.invoke(origIface, args);
                        } catch (java.lang.reflect.InvocationTargetException ite) {
                            throw ite.getTargetException();
                        }
                    }
                }
            );

            setFieldDeep(singleton, "mInstance", proxy);
            setFieldDeep(singleton, "mKnownInstance", proxy);
            Log.e(TAG, "ActivityClient INTERFACE_SINGLETON hooked successfully!");
        } catch (Throwable t) {
            Log.e(TAG, "Failed to hook ActivityClient", t);
        }
    }

    private static boolean isPluginPackage(String pkg) {
        return "app.morphe.android.protube".equals(pkg) ||
               "com.google.android.youtube".equals(pkg) ||
               "app.morphe.android.apps.youtube.music".equals(pkg) ||
               "app.revanced.android.gms".equals(pkg);
    }

    private static Object[] getModifiedArgs(Object[] args, String newPkg) {
        Object[] copy = args.clone();
        copy[0] = newPkg;
        return copy;
    }

    public static void hookPackageManager(Context ctx) {
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Method getPmMethod = atClass.getDeclaredMethod("getPackageManager");
            getPmMethod.setAccessible(true);
            final Object origPm = getPmMethod.invoke(null);
            if (origPm == null) return;

            final String hostPkg = ctx != null ? ctx.getPackageName() : "com.shwet.media.stvplus";
            Class<?> ipmCls = Class.forName("android.content.pm.IPackageManager");
            Object proxyPm = java.lang.reflect.Proxy.newProxyInstance(
                ipmCls.getClassLoader(),
                new Class<?>[]{ipmCls},
                new java.lang.reflect.InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        String name = method.getName();
                        if ("setComponentEnabledSetting".equals(name) && args != null && args.length > 0) {
                            Object comp = args[0];
                            if (comp instanceof android.content.ComponentName) {
                                String cls = ((android.content.ComponentName) comp).getClassName();
                                if (cls != null && (cls.contains("morphe") || cls.contains("original") || cls.contains("revanced"))) {
                                    Log.e(TAG, "PackageManagerProxy: suppressed setComponentEnabledSetting for " + cls);
                                    return null;
                                }
                            }
                        }
                        if ("getComponentEnabledSetting".equals(name) && args != null && args.length > 0) {
                            Object comp = args[0];
                            if (comp instanceof android.content.ComponentName) {
                                String cls = ((android.content.ComponentName) comp).getClassName();
                                if (cls != null && (cls.contains("morphe") || cls.contains("original") || cls.contains("revanced"))) {
                                    return 1; // COMPONENT_ENABLED_STATE_ENABLED
                                }
                            }
                        }
                        if (("getPackageInfo".equals(name) || "getPackageInfoAsUser".equals(name)) && args != null && args.length > 0) {
                            Object pkgArg = args[0];
                            if (pkgArg instanceof String) {
                                String pkgName = (String) pkgArg;
                                if (isPluginPackage(pkgName)) {
                                    Log.e(TAG, "PackageManagerProxy: getPackageInfo intercepted for " + pkgName);
                                    try {
                                        Object pi = method.invoke(origPm, getModifiedArgs(args, hostPkg));
                                        if (pi != null) {
                                            setFieldDeep(pi, "packageName", pkgName);
                                            Object ai = getFieldDeep(pi, "applicationInfo");
                                            if (ai != null) {
                                                setFieldDeep(ai, "packageName", pkgName);
                                            }
                                            return pi;
                                        }
                                    } catch (Throwable ignored) {}
                                }
                            }
                        }
                        if (("getApplicationInfo".equals(name) || "getApplicationInfoAsUser".equals(name)) && args != null && args.length > 0) {
                            Object pkgArg = args[0];
                            if (pkgArg instanceof String) {
                                String pkgName = (String) pkgArg;
                                if (isPluginPackage(pkgName)) {
                                    Log.e(TAG, "PackageManagerProxy: getApplicationInfo intercepted for " + pkgName);
                                    try {
                                        Object ai = method.invoke(origPm, getModifiedArgs(args, hostPkg));
                                        if (ai != null) {
                                            setFieldDeep(ai, "packageName", pkgName);
                                            return ai;
                                        }
                                    } catch (Throwable ignored) {}
                                }
                            }
                        }
                        if (("resolveContentProvider".equals(name) || "resolveContentProviderExternal".equals(name)) && args != null && args.length > 0) {
                            Object authArg = args[0];
                            if (authArg instanceof String) {
                                String auth = (String) authArg;
                                if (auth.contains("revanced") || auth.contains("microg") || auth.contains("gms") || auth.contains("gsf")) {
                                    Log.e(TAG, "PackageManagerProxy: resolveContentProvider intercepted for " + auth);
                                    android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
                                    pi.authority = auth;
                                    pi.packageName = "app.revanced.android.gms";
                                    pi.name = "org.microg.gms.chimera.ServiceProvider";
                                    if (auth.contains("auth")) pi.name = "org.microg.gms.auth.AccountContentProvider";
                                    if (auth.contains("gservices")) pi.name = "org.microg.gms.gservices.GServicesProvider";
                                    pi.exported = true;
                                    try {
                                        Object ai = null;
                                        try {
                                            ai = origPm.getClass().getMethod("getApplicationInfo", String.class, long.class, int.class)
                                                .invoke(origPm, hostPkg, 0L, 0);
                                        } catch (NoSuchMethodException nsm) {
                                            ai = origPm.getClass().getMethod("getApplicationInfo", String.class, int.class, int.class)
                                                .invoke(origPm, hostPkg, 0, 0);
                                        }
                                        if (ai != null) {
                                            pi.applicationInfo = new android.content.pm.ApplicationInfo((android.content.pm.ApplicationInfo) ai);
                                            pi.applicationInfo.packageName = "app.revanced.android.gms";
                                        }
                                    } catch (Throwable ignored) {}
                                    return pi;
                                }
                            }
                        }
                        try {
                            return method.invoke(origPm, args);
                        } catch (java.lang.reflect.InvocationTargetException ite) {
                            Throwable target = ite.getTargetException();
                            if (target instanceof IllegalArgumentException && target.getMessage() != null && target.getMessage().contains("morphe")) {
                                Log.e(TAG, "PackageManagerProxy: suppressed IllegalArgumentException: " + target.getMessage());
                                return null;
                            }
                            throw target;
                        }
                    }
                }
            );

            Field sPmField = atClass.getDeclaredField("sPackageManager");
            sPmField.setAccessible(true);
            sPmField.set(null, proxyPm);
            Log.e(TAG, "ActivityThread.sPackageManager hooked successfully!");

            if (ctx != null) {
                try {
                    android.content.pm.PackageManager pm = ctx.getPackageManager();
                    setFieldDeep(pm, "mPM", proxyPm);
                    Log.e(TAG, "ApplicationPackageManager.mPM hooked successfully!");
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Log.e(TAG, "hookPackageManager failed", t);
        }
    }

    public static void setFieldDeep(Object obj, String fieldName, Object val) {
        if (obj == null) return;
        Class<?> c = obj.getClass();
        boolean found = false;
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(obj, val);
                Log.e(TAG, "setFieldDeep SUCCESS: " + c.getName() + "." + fieldName + " = " + (val != null ? val.getClass().getSimpleName() : "null"));
                found = true;
            } catch (Throwable t) {
                // Check superclass
            }
            c = c.getSuperclass();
        }
        if (!found) {
            Log.e(TAG, "setFieldDeep NOT FOUND: field " + fieldName + " on " + obj.getClass().getName());
        }
    }

    public static Object getFieldDeep(Object obj, String fieldName) {
        if (obj == null) return null;
        Class<?> c = obj.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object res = f.get(obj);
                return res;
            } catch (Throwable ignored) {}
            c = c.getSuperclass();
        }
        Log.e(TAG, "getFieldDeep FAILED for field " + fieldName + " on " + obj.getClass().getName());
        return null;
    }

    public static File getPluginApk(Context ctx, String pluginName) {
        Context app = ctx.getApplicationContext();
        File baseDir = new File(app.getFilesDir(), "runtime/" + pluginName);
        File targetApk = new File(baseDir, "base.apk");
        File libDir = new File(baseDir, "lib");

        long hostApkTime = 0;
        try {
            hostApkTime = new File(app.getPackageCodePath()).lastModified();
        } catch (Throwable ignored) {}

        if (targetApk.exists() && targetApk.length() > 1000000 && targetApk.lastModified() >= hostApkTime) {
            ensureLibsExtracted(targetApk, libDir);
            return targetApk;
        }

        baseDir.mkdirs();
        File tmpApk = new File(baseDir, "base.apk.tmp");
        try {
            InputStream is = null;
            try {
                is = app.getAssets().open("runtime/" + pluginName + ".apk");
            } catch (Throwable ignored) {}

            if (is == null) {
                File extDir = app.getExternalFilesDir("stv_runtime");
                if (extDir != null) {
                    File extFile = new File(extDir, pluginName + ".apk");
                    if (extFile.exists()) {
                        is = new FileInputStream(extFile);
                        Log.e(TAG, "Copying plugin from external files dir: " + extFile.getAbsolutePath());
                    }
                }
            }

            if (is == null) {
                File direct = new File("/sdcard/Android/data/com.shwet.media.stvplus/files/stv_runtime/" + pluginName + ".apk");
                if (direct.exists()) {
                    is = new FileInputStream(direct);
                    Log.e(TAG, "Copying plugin from direct external path: " + direct.getAbsolutePath());
                }
            }

            if (is != null) {
                if (tmpApk.exists()) tmpApk.delete();
                FileOutputStream fos = new FileOutputStream(tmpApk);
                byte[] buf = new byte[65536];
                int r;
                while ((r = is.read(buf)) != -1) {
                    fos.write(buf, 0, r);
                }
                fos.flush();
                fos.close();
                is.close();

                if (targetApk.exists()) targetApk.delete();
                tmpApk.renameTo(targetApk);

                // Extract ARM64 native libs
                ensureLibsExtracted(targetApk, libDir);

                // Set Read-Only for Android 14+ W^X
                targetApk.setReadable(true, false);
                targetApk.setWritable(false, false);
                targetApk.setReadOnly();
                Log.e(TAG, "Plugin extracted successfully: " + targetApk.getAbsolutePath() + " (" + targetApk.length() + " bytes)");
                return targetApk;
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to extract plugin " + pluginName, t);
        }
        return targetApk;
    }

    public static boolean hasPluginApk(Context ctx, String pluginName) {
        if (ctx == null || pluginName == null) return false;
        try {
            File apk = getPluginApk(ctx, pluginName);
            return apk != null && apk.exists() && apk.length() > 1000000;
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static void ensureLibsExtracted(File apk, File libDir) {
        if (apk == null || !apk.exists()) return;
        if (!libDir.exists()) libDir.mkdirs();
        libDir.setReadable(true, false);
        libDir.setWritable(true, false);
        libDir.setExecutable(true, false);

        String stamp = apk.length() + "_" + apk.lastModified();
        File stampFile = new File(libDir, ".stamp");
        try {
            if (stampFile.exists()) {
                byte[] sb = new byte[64];
                FileInputStream sfin = new FileInputStream(stampFile);
                int n = sfin.read(sb);
                sfin.close();
                if (n > 0 && stamp.equals(new String(sb, 0, n, "UTF-8"))) return;
            }
        } catch (Throwable ignored) {}

        String abiPrefix = "lib/arm64-v8a/";
        try {
            if (android.os.Build.SUPPORTED_ABIS != null) {
                for (String abi : android.os.Build.SUPPORTED_ABIS) {
                    if ("armeabi-v7a".equals(abi) || "arm64-v8a".equals(abi) || "x86_64".equals(abi) || "x86".equals(abi)) {
                        abiPrefix = "lib/" + abi + "/";
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            ZipFile zf = new ZipFile(apk);
            Enumeration<? extends ZipEntry> entries = zf.entries();
            byte[] buf = new byte[65536];
            int count = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if ((name.startsWith(abiPrefix) || name.startsWith("lib/arm64-v8a/")) && name.endsWith(".so")) {
                    String simpleName = new File(name).getName();
                    File outFile = new File(libDir, simpleName);
                    outFile.delete();
                    InputStream is = zf.getInputStream(entry);
                    FileOutputStream fos = new FileOutputStream(outFile);
                    int len;
                    while ((len = is.read(buf)) != -1) {
                        fos.write(buf, 0, len);
                    }
                    fos.flush();
                    fos.close();
                    is.close();
                    outFile.setReadable(true, false);
                    outFile.setExecutable(true, false);
                    if (simpleName.startsWith("libcronet.") && simpleName.endsWith(".so")) {
                        File cronetAlias = new File(libDir, "libcronet.so");
                        try {
                            java.nio.file.Files.copy(outFile.toPath(), cronetAlias.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            cronetAlias.setReadable(true, false);
                            cronetAlias.setExecutable(true, false);
                        } catch (Throwable ignored) {}
                    }
                    count++;
                }
            }
            zf.close();
            try {
                FileOutputStream sfos = new FileOutputStream(stampFile);
                sfos.write(stamp.getBytes("UTF-8"));
                sfos.close();
            } catch (Throwable ignored) {}
            Log.e(TAG, "ensureLibsExtracted extracted " + count + " .so files to " + libDir.getAbsolutePath());
        } catch (Throwable t) {
            Log.e(TAG, "ensureLibsExtracted failed", t);
        }
    }

    private static void extractLibs(File apk, File libDir) {
        ensureLibsExtracted(apk, libDir);
    }

    private static List<File> extractDexFiles(File apk, File dexDir) {
        List<File> list = new ArrayList<>();
        dexDir.mkdirs();
        try {
            ZipFile zf = new ZipFile(apk);
            Enumeration<? extends ZipEntry> entries = zf.entries();
            byte[] buf = new byte[65536];
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.endsWith(".dex") && !name.contains("/")) {
                    File outFile = new File(dexDir, name);
                    if (!outFile.exists() || outFile.length() != entry.getSize()) {
                        outFile.delete();
                        InputStream is = zf.getInputStream(entry);
                        FileOutputStream fos = new FileOutputStream(outFile);
                        int r;
                        while ((r = is.read(buf)) != -1) {
                            fos.write(buf, 0, r);
                        }
                        fos.flush();
                        fos.close();
                        is.close();
                        outFile.setReadable(true, false);
                        outFile.setWritable(false, false);
                        outFile.setReadOnly();
                    }
                    list.add(outFile);
                }
            }
            zf.close();
            dexDir.setReadOnly();
        } catch (Throwable t) {
            Log.e(TAG, "extractDexFiles failed", t);
        }
        return list;
    }

    public static class PluginClassLoader extends DexClassLoader {
        private final ClassLoader hostClassLoader;
        private final File libDir;
        private ClassLoader httpLegacyLoader;

        public PluginClassLoader(String dexPath, String optimizedDirectory, String librarySearchPath, ClassLoader parent, ClassLoader hostClassLoader, File libDir) {
            super(dexPath, optimizedDirectory, librarySearchPath, parent);
            this.hostClassLoader = hostClassLoader;
            this.libDir = libDir;
        }

        @Override
        public String findLibrary(String name) {
            if (libDir != null) {
                String mapped = System.mapLibraryName(name);
                File f = new File(libDir, mapped);
                if (f.exists()) {
                    return f.getAbsolutePath();
                }
                File[] list = libDir.listFiles();
                if (list != null) {
                    for (File lf : list) {
                        String fn = lf.getName();
                        if ((fn.startsWith("lib" + name) || fn.contains(name)) && fn.endsWith(".so")) {
                            return lf.getAbsolutePath();
                        }
                    }
                }
            }
            String hostLib = super.findLibrary(name);
            if (hostLib != null) return hostLib;
            return null;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            // Special handling for legacy Apache HTTP classes on Android 9+
            if (name.startsWith("org.apache.http.")) {
                if (httpLegacyLoader == null) {
                    try {
                        File httpJar = new File("/system/framework/org.apache.http.legacy.jar");
                        if (httpJar.exists()) {
                            httpLegacyLoader = new dalvik.system.PathClassLoader(httpJar.getAbsolutePath(), ClassLoader.getSystemClassLoader());
                        }
                    } catch (Throwable ignored) {}
                }
                if (httpLegacyLoader != null) {
                    try {
                        Class<?> c = httpLegacyLoader.loadClass(name);
                        if (resolve) resolveClass(c);
                        return c;
                    } catch (ClassNotFoundException ignored) {}
                }
            }

            // 1. Android & Java core system classes MUST be loaded by BootClassLoader
            if (name.startsWith("java.") || name.startsWith("android.") || name.startsWith("javax.") ||
                name.startsWith("dalvik.") ||
                name.startsWith("org.xml.") || name.startsWith("org.w3c.") || name.startsWith("org.json.")) {
                return super.loadClass(name, resolve);
            }

            // 2. CHILD-FIRST: Search in the Plugin's own DEX files first!
            // This prevents host classes (e.g. j$.util in host classes2.dex) from shadowing plugin classes
            try {
                Class<?> c = findClass(name);
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            } catch (ClassNotFoundException ignored) {
            }

            // 3. Fallback to host ClassLoader if not defined in plugin
            if (hostClassLoader != null) {
                try {
                    return hostClassLoader.loadClass(name);
                } catch (ClassNotFoundException ignored) {
                }
            }

            // 4. Default to super (BootClassLoader)
            return super.loadClass(name, resolve);
        }

        @Override
        public java.net.URL getResource(String name) {
            java.net.URL res = findResource(name);
            if (res != null) return res;
            if (hostClassLoader != null) {
                res = hostClassLoader.getResource(name);
                if (res != null) return res;
            }
            return super.getResource(name);
        }

        @Override
        public java.io.InputStream getResourceAsStream(String name) {
            java.io.InputStream is = null;
            try {
                java.net.URL url = getResource(name);
                if (url != null) is = url.openStream();
            } catch (Throwable ignored) {}
            return is != null ? is : super.getResourceAsStream(name);
        }
    }

    public static synchronized DexClassLoader getClassLoader(Context ctx, String pluginName) {
        DexClassLoader loader = loaders.get(pluginName);
        if (loader != null) return loader;

        File apk = getPluginApk(ctx, pluginName);
        if (!apk.exists()) {
            Log.e(TAG, "Cannot create ClassLoader: APK not found for " + pluginName);
            return null;
        }

        File libDir = new File(apk.getParentFile(), "lib");
        ensureLibsExtracted(apk, libDir);
        ClassLoader hostCl = ctx.getClassLoader();
        ClassLoader bootCl = hostCl.getParent();
        if (bootCl == null) {
            bootCl = ClassLoader.getSystemClassLoader();
        }

        String dexPath = apk.getAbsolutePath();
        File httpJar = new File("/system/framework/org.apache.http.legacy.jar");
        if (httpJar.exists()) {
            dexPath += File.pathSeparator + httpJar.getAbsolutePath();
        }

        loader = new PluginClassLoader(dexPath, null, libDir.getAbsolutePath(), bootCl, hostCl, libDir);
        loaders.put(pluginName, loader);
        Log.e(TAG, "Created ChildFirst PluginClassLoader for " + pluginName);
        return loader;
    }

    public static class PluginResources extends Resources {
        private final String pluginPkg;
        private final Resources hostRes;

        public PluginResources(AssetManager assets, DisplayMetrics metrics, Configuration config, String pluginPkg, Resources hostRes) {
            super(assets, metrics, config);
            this.pluginPkg = pluginPkg;
            this.hostRes = hostRes;
        }

        @Override
        public int getIdentifier(String name, String defType, String defPackage) {
            int id = 0;
            try {
                id = super.getIdentifier(name, defType, defPackage);
            } catch (Throwable ignored) {}
            if (id == 0 && pluginPkg != null && !pluginPkg.equals(defPackage)) {
                try { id = super.getIdentifier(name, defType, pluginPkg); } catch (Throwable ignored) {}
            }
            if (id == 0 && defPackage != null && !defPackage.equals("com.google.android.youtube")) {
                try { id = super.getIdentifier(name, defType, "com.google.android.youtube"); } catch (Throwable ignored) {}
            }
            if (id == 0 && defPackage != null && !defPackage.equals("com.google.android.apps.youtube.music")) {
                try { id = super.getIdentifier(name, defType, "com.google.android.apps.youtube.music"); } catch (Throwable ignored) {}
            }
            if (id == 0 && hostRes != null) {
                try { id = hostRes.getIdentifier(name, defType, defPackage); } catch (Throwable ignored) {}
            }
            return id;
        }

        @Override
        public CharSequence getText(int id) {
            try {
                return super.getText(id);
            } catch (Throwable e) {
                if (hostRes != null) {
                    try { return hostRes.getText(id); } catch (Throwable ignored) {}
                }
                return "";
            }
        }

        @Override
        public CharSequence getText(int id, CharSequence def) {
            try {
                return super.getText(id, def);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getText(id, def); } catch (Throwable ignored) {}
                }
                return def != null ? def : "";
            }
        }

        @Override
        public String getString(int id) {
            CharSequence cs = getText(id);
            return cs != null ? cs.toString() : "";
        }

        @Override
        public String getString(int id, Object... formatArgs) {
            try {
                return super.getString(id, formatArgs);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getString(id, formatArgs); } catch (Throwable ignored) {}
                }
                String raw = getString(id);
                try {
                    return String.format(raw, formatArgs);
                } catch (Throwable ignored) {
                    return raw;
                }
            }
        }

        @Override
        public CharSequence[] getTextArray(int id) {
            try {
                return super.getTextArray(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getTextArray(id); } catch (Throwable ignored) {}
                }
                return new CharSequence[0];
            }
        }

        @Override
        public String[] getStringArray(int id) {
            try {
                return super.getStringArray(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getStringArray(id); } catch (Throwable ignored) {}
                }
                return new String[0];
            }
        }

        @Override
        public int[] getIntArray(int id) {
            try {
                return super.getIntArray(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getIntArray(id); } catch (Throwable ignored) {}
                }
                return new int[0];
            }
        }

        @Override
        public float getDimension(int id) {
            try {
                return super.getDimension(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDimension(id); } catch (Throwable ignored) {}
                }
                return 0f;
            }
        }

        @Override
        public int getDimensionPixelOffset(int id) {
            try {
                return super.getDimensionPixelOffset(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDimensionPixelOffset(id); } catch (Throwable ignored) {}
                }
                return 0;
            }
        }

        @Override
        public int getDimensionPixelSize(int id) {
            try {
                return super.getDimensionPixelSize(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDimensionPixelSize(id); } catch (Throwable ignored) {}
                }
                return 0;
            }
        }

        @Override
        public int getColor(int id) {
            try {
                return super.getColor(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getColor(id); } catch (Throwable ignored) {}
                }
                return 0;
            }
        }

        @Override
        public int getColor(int id, Theme theme) {
            try {
                return super.getColor(id, theme);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getColor(id, theme); } catch (Throwable ignored) {}
                }
                return 0;
            }
        }

        @Override
        public ColorStateList getColorStateList(int id) {
            try {
                return super.getColorStateList(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getColorStateList(id); } catch (Throwable ignored) {}
                }
                return ColorStateList.valueOf(0);
            }
        }

        @Override
        public ColorStateList getColorStateList(int id, Theme theme) {
            try {
                return super.getColorStateList(id, theme);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getColorStateList(id, theme); } catch (Throwable ignored) {}
                }
                return ColorStateList.valueOf(0);
            }
        }

        @Override
        public boolean getBoolean(int id) {
            try {
                return super.getBoolean(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getBoolean(id); } catch (Throwable ignored) {}
                }
                return false;
            }
        }

        @Override
        public int getInteger(int id) {
            try {
                return super.getInteger(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getInteger(id); } catch (Throwable ignored) {}
                }
                return 0;
            }
        }

        @Override
        public Drawable getDrawable(int id) {
            try {
                return super.getDrawable(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDrawable(id); } catch (Throwable ignored) {}
                }
                return new ColorDrawable(0);
            }
        }

        @Override
        public Drawable getDrawable(int id, Theme theme) {
            try {
                return super.getDrawable(id, theme);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDrawable(id, theme); } catch (Throwable ignored) {}
                }
                return new ColorDrawable(0);
            }
        }

        @Override
        public Drawable getDrawableForDensity(int id, int density) {
            try {
                return super.getDrawableForDensity(id, density);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDrawableForDensity(id, density); } catch (Throwable ignored) {}
                }
                return new ColorDrawable(0);
            }
        }

        @Override
        public Drawable getDrawableForDensity(int id, int density, Theme theme) {
            try {
                return super.getDrawableForDensity(id, density, theme);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getDrawableForDensity(id, density, theme); } catch (Throwable ignored) {}
                }
                return new ColorDrawable(0);
            }
        }

        @Override
        public String getResourceName(int id) {
            try {
                return super.getResourceName(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getResourceName(id); } catch (Throwable ignored) {}
                }
                return "unknown_0x" + Integer.toHexString(id);
            }
        }

        @Override
        public String getResourcePackageName(int id) {
            try {
                return super.getResourcePackageName(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getResourcePackageName(id); } catch (Throwable ignored) {}
                }
                return pluginPkg != null ? pluginPkg : "unknown";
            }
        }

        @Override
        public String getResourceTypeName(int id) {
            try {
                return super.getResourceTypeName(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getResourceTypeName(id); } catch (Throwable ignored) {}
                }
                return "string";
            }
        }

        @Override
        public String getResourceEntryName(int id) {
            try {
                return super.getResourceEntryName(id);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getResourceEntryName(id); } catch (Throwable ignored) {}
                }
                return "res_0x" + Integer.toHexString(id);
            }
        }

        @Override
        public void getValue(int id, TypedValue outValue, boolean resolveRefs) throws NotFoundException {
            try {
                super.getValue(id, outValue, resolveRefs);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try {
                        hostRes.getValue(id, outValue, resolveRefs);
                        return;
                    } catch (Throwable ignored) {}
                }
                outValue.type = TypedValue.TYPE_STRING;
                outValue.string = "";
                outValue.data = 0;
            }
        }

        @Override
        public void getValue(String name, TypedValue outValue, boolean resolveRefs) throws NotFoundException {
            try {
                super.getValue(name, outValue, resolveRefs);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try {
                        hostRes.getValue(name, outValue, resolveRefs);
                        return;
                    } catch (Throwable ignored) {}
                }
                outValue.type = TypedValue.TYPE_STRING;
                outValue.string = "";
                outValue.data = 0;
            }
        }

        @Override
        public void getValueForDensity(int id, int density, TypedValue outValue, boolean resolveRefs) throws NotFoundException {
            try {
                super.getValueForDensity(id, density, outValue, resolveRefs);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try {
                        hostRes.getValueForDensity(id, density, outValue, resolveRefs);
                        return;
                    } catch (Throwable ignored) {}
                }
                outValue.type = TypedValue.TYPE_STRING;
                outValue.string = "";
                outValue.data = 0;
            }
        }

        @Override
        public CharSequence getQuantityText(int id, int quantity) throws NotFoundException {
            try {
                return super.getQuantityText(id, quantity);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getQuantityText(id, quantity); } catch (Throwable ignored) {}
                }
                return "";
            }
        }

        @Override
        public String getQuantityString(int id, int quantity) throws NotFoundException {
            try {
                return super.getQuantityString(id, quantity);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getQuantityString(id, quantity); } catch (Throwable ignored) {}
                }
                return "";
            }
        }

        @Override
        public String getQuantityString(int id, int quantity, Object... formatArgs) throws NotFoundException {
            try {
                return super.getQuantityString(id, quantity, formatArgs);
            } catch (Throwable t) {
                if (hostRes != null) {
                    try { return hostRes.getQuantityString(id, quantity, formatArgs); } catch (Throwable ignored) {}
                }
                return "";
            }
        }
    }

    public static void injectAssetPathToAll(Context ctx, String apkPath) {
        if (apkPath == null) return;
        try {
            Method addAssetPath = AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
            addAssetPath.setAccessible(true);

            // 1. Context assets
            if (ctx != null) {
                try {
                    AssetManager am = ctx.getAssets();
                    if (am != null) {
                        Object c = addAssetPath.invoke(am, apkPath);
                        Log.e(TAG, "injectAssetPath ctx.getAssets() cookie=" + c);
                    }
                } catch (Throwable ignored) {}
                try {
                    if (ctx.getResources() != null && ctx.getResources().getAssets() != null) {
                        Object c = addAssetPath.invoke(ctx.getResources().getAssets(), apkPath);
                        Log.e(TAG, "injectAssetPath ctx.getResources().getAssets() cookie=" + c);
                    }
                } catch (Throwable ignored) {}
                try {
                    Context appCtx = ctx.getApplicationContext();
                    if (appCtx != null && appCtx != ctx) {
                        if (appCtx.getAssets() != null) {
                            addAssetPath.invoke(appCtx.getAssets(), apkPath);
                        }
                        if (appCtx.getResources() != null && appCtx.getResources().getAssets() != null) {
                            addAssetPath.invoke(appCtx.getResources().getAssets(), apkPath);
                        }
                    }
                } catch (Throwable ignored) {}
            }

            // 2. System assets
            try {
                AssetManager sysAm = Resources.getSystem().getAssets();
                if (sysAm != null) {
                    addAssetPath.invoke(sysAm, apkPath);
                }
            } catch (Throwable ignored) {}

            // 3. ResourcesManager inspection
            try {
                Class<?> rmClass = Class.forName("android.app.ResourcesManager");
                Method getInstance = rmClass.getDeclaredMethod("getInstance");
                getInstance.setAccessible(true);
                Object rm = getInstance.invoke(null);
                if (rm != null) {
                    for (Field f : rmClass.getDeclaredFields()) {
                        f.setAccessible(true);
                        Object val = f.get(rm);
                        if (val instanceof Map) {
                            for (Object entryVal : ((Map<?, ?>) val).values()) {
                                Object target = entryVal;
                                if (target instanceof java.lang.ref.WeakReference) {
                                    target = ((java.lang.ref.WeakReference<?>) target).get();
                                }
                                if (target != null) {
                                    injectIntoAssetsHolder(target, addAssetPath, apkPath);
                                }
                            }
                        } else if (val instanceof List) {
                            for (Object item : ((List<?>) val)) {
                                Object target = item;
                                if (target instanceof java.lang.ref.WeakReference) {
                                    target = ((java.lang.ref.WeakReference<?>) target).get();
                                }
                                if (target != null) {
                                    injectIntoAssetsHolder(target, addAssetPath, apkPath);
                                }
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                Log.e(TAG, "ResourcesManager scan error", t);
            }
        } catch (Throwable t) {
            Log.e(TAG, "injectAssetPathToAll failed", t);
        }
    }

    private static void injectIntoAssetsHolder(Object obj, Method addAssetPath, String apkPath) {
        if (obj == null) return;
        if (obj instanceof Resources) {
            try {
                AssetManager am = ((Resources) obj).getAssets();
                if (am != null) {
                    addAssetPath.invoke(am, apkPath);
                }
            } catch (Throwable ignored) {}
        } else if (obj instanceof AssetManager) {
            try {
                addAssetPath.invoke(obj, apkPath);
            } catch (Throwable ignored) {}
        } else {
            try {
                Field f = obj.getClass().getDeclaredField("mAssets");
                f.setAccessible(true);
                AssetManager am = (AssetManager) f.get(obj);
                if (am != null) {
                    Object c = addAssetPath.invoke(am, apkPath);
                    Log.e(TAG, "injectAssetPath on ResourcesImpl.mAssets cookie=" + c);
                }
            } catch (Throwable ignored) {}
        }
    }

    public static class StubContentProvider extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public android.database.Cursor query(android.net.Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
            return new android.database.MatrixCursor(projection != null ? projection : new String[]{"_id"});
        }
        @Override public String getType(android.net.Uri uri) { return null; }
        @Override public android.net.Uri insert(android.net.Uri uri, android.content.ContentValues values) { return null; }
        @Override public int delete(android.net.Uri uri, String selection, String[] selectionArgs) { return 0; }
        @Override public int update(android.net.Uri uri, android.content.ContentValues values, String selection, String[] selectionArgs) { return 0; }
        @Override public android.os.Bundle call(String method, String arg, android.os.Bundle extras) {
            return new android.os.Bundle();
        }
    }

    public static void registerMicroGProviders(Context ctx) {
        if (ctx == null || !hasPluginApk(ctx, "microg_runtime")) return;
        try {
            ClassLoader microgCl = getClassLoader(ctx, "microg_runtime");
            if (microgCl == null) return;

            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Method curAtMethod = atClass.getDeclaredMethod("currentActivityThread");
            curAtMethod.setAccessible(true);
            Object activityThread = curAtMethod.invoke(null);
            if (activityThread == null) return;

            Field providerMapF = atClass.getDeclaredField("mProviderMap");
            providerMapF.setAccessible(true);
            Map providerMap = (Map) providerMapF.get(activityThread);

            Field localByNameF = null;
            try {
                localByNameF = atClass.getDeclaredField("mLocalProvidersByName");
                localByNameF.setAccessible(true);
            } catch (Throwable ignored) {}
            Map localByName = localByNameF != null ? (Map) localByNameF.get(activityThread) : null;

            String[][] providerSpecs = new String[][]{
                {"org.microg.gms.auth.AccountContentProvider", "app.revanced.android.gms.auth.accounts"},
                {"org.microg.gms.gservices.GServicesProvider", "app.revanced.android.gsf.gservices"},
                {"org.microg.gms.settings.GoogleSettingsProvider", "app.revanced.settings"},
                {"org.microg.gms.settings.SettingsProvider", "app.revanced.android.gms.microg.settings"}
            };

            Class<?> keyClass = Class.forName("android.app.ActivityThread$ProviderKey");
            java.lang.reflect.Constructor<?> keyCtor = keyClass.getDeclaredConstructor(String.class, int.class);
            keyCtor.setAccessible(true);

            Class<?> recordClass = Class.forName("android.app.ActivityThread$ProviderClientRecord");
            java.lang.reflect.Constructor<?> recordCtor = null;
            for (java.lang.reflect.Constructor<?> ctor : recordClass.getDeclaredConstructors()) {
                ctor.setAccessible(true);
                recordCtor = ctor;
                break;
            }

            Context appCtx = ctx.getApplicationContext();
            for (String[] spec : providerSpecs) {
                try {
                    String clsName = spec[0];
                    String auth = spec[1];
                    Class<?> pCls = microgCl.loadClass(clsName);
                    android.content.ContentProvider cp = (android.content.ContentProvider) pCls.newInstance();

                    android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
                    pi.authority = auth;
                    pi.name = clsName;
                    pi.packageName = "app.revanced.android.gms";
                    pi.exported = true;
                    if (appCtx != null && appCtx.getApplicationInfo() != null) {
                        pi.applicationInfo = new android.content.pm.ApplicationInfo(appCtx.getApplicationInfo());
                        pi.applicationInfo.packageName = "app.revanced.android.gms";
                    }
                    cp.attachInfo(appCtx, pi);

                    Object key = keyCtor.newInstance(auth, 0);
                    boolean installed = false;
                    for (Method m : atClass.getDeclaredMethods()) {
                        if ("installProvider".equals(m.getName())) {
                            m.setAccessible(true);
                            try {
                                m.invoke(activityThread, appCtx, null, pi, false, true, true);
                                installed = true;
                                Log.e(TAG, "installProvider SUCCESS for " + auth);
                                break;
                            } catch (Throwable ignored) {}
                        }
                    }

                    if (!installed && providerMap != null && recordCtor != null) {
                        Method getIContentProvider = android.content.ContentProvider.class.getDeclaredMethod("getIContentProvider");
                        getIContentProvider.setAccessible(true);
                        Object iContentProvider = getIContentProvider.invoke(cp);

                        Object record = null;
                        Class<?>[] pTypes = recordCtor.getParameterTypes();
                        if (pTypes.length == 4) {
                            record = recordCtor.newInstance(new String[]{auth}, iContentProvider, cp, null);
                        } else if (pTypes.length == 3) {
                            record = recordCtor.newInstance(new String[]{auth}, iContentProvider, cp);
                        }
                        if (record != null) {
                            providerMap.put(key, record);
                            if (localByName != null) localByName.put(auth, record);
                            Log.e(TAG, "Direct mProviderMap injection SUCCESS for " + auth);
                        }
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to register MicroG provider " + spec[1], t);
                }
            }

            String[] stubAuthorities = new String[]{
                "app.revanced.android.gms.chimera",
                "app.revanced.android.gms.fonts"
            };
            for (String auth : stubAuthorities) {
                try {
                    android.content.ContentProvider cp = new StubContentProvider();
                    android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
                    pi.authority = auth;
                    pi.name = StubContentProvider.class.getName();
                    pi.packageName = "app.revanced.android.gms";
                    pi.exported = true;
                    if (appCtx != null && appCtx.getApplicationInfo() != null) {
                        pi.applicationInfo = new android.content.pm.ApplicationInfo(appCtx.getApplicationInfo());
                        pi.applicationInfo.packageName = "app.revanced.android.gms";
                    }
                    cp.attachInfo(appCtx, pi);

                    Object key = keyCtor.newInstance(auth, 0);
                    boolean installed = false;
                    for (Method m : atClass.getDeclaredMethods()) {
                        if ("installProvider".equals(m.getName())) {
                            m.setAccessible(true);
                            try {
                                m.invoke(activityThread, appCtx, null, pi, false, true, true);
                                installed = true;
                                Log.e(TAG, "installProvider SUCCESS for stub " + auth);
                                break;
                            } catch (Throwable ignored) {}
                        }
                    }

                    if (!installed && providerMap != null && recordCtor != null) {
                        Method getIContentProvider = android.content.ContentProvider.class.getDeclaredMethod("getIContentProvider");
                        getIContentProvider.setAccessible(true);
                        Object iContentProvider = getIContentProvider.invoke(cp);

                        Object record = null;
                        Class<?>[] pTypes = recordCtor.getParameterTypes();
                        if (pTypes.length == 4) {
                            record = recordCtor.newInstance(new String[]{auth}, iContentProvider, cp, null);
                        } else if (pTypes.length == 3) {
                            record = recordCtor.newInstance(new String[]{auth}, iContentProvider, cp);
                        }
                        if (record != null) {
                            providerMap.put(key, record);
                            if (localByName != null) localByName.put(auth, record);
                            Log.e(TAG, "Direct mProviderMap injection SUCCESS for stub " + auth);
                        }
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to register stub provider " + auth, t);
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "registerMicroGProviders error", t);
        }
    }

    public static synchronized Resources getResources(Context ctx, String pluginName) {
        Resources res = resourcesMap.get(pluginName);
        if (res != null) return res;

        File apk = getPluginApk(ctx, pluginName);
        if (!apk.exists()) return ctx.getResources();

        try {
            injectAssetPathToAll(ctx, apk.getAbsolutePath());
            AssetManager am = AssetManager.class.newInstance();
            Method addAssetPath = AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
            addAssetPath.setAccessible(true);
            try {
                addAssetPath.invoke(am, "/system/framework/framework-res.apk");
            } catch (Throwable ignored) {}
            Object cookie = addAssetPath.invoke(am, apk.getAbsolutePath());
            Log.e(TAG, "Plugin AssetManager created for " + pluginName + ", cookie=" + cookie);

            String targetPkg = "app.morphe.android.protube";
            if ("music_runtime".equals(pluginName)) {
                targetPkg = "app.morphe.android.apps.youtube.music";
            } else if ("microg_runtime".equals(pluginName)) {
                targetPkg = "app.revanced.android.gms";
            }

            res = new PluginResources(am, ctx.getResources().getDisplayMetrics(), ctx.getResources().getConfiguration(), targetPkg, ctx.getResources());
            setFieldDeep(res, "mClassLoader", ctx.getClassLoader());
            Object resImpl = getFieldDeep(res, "mResourcesImpl");
            if (resImpl != null) {
                setFieldDeep(resImpl, "mClassLoader", ctx.getClassLoader());
            }

            resourcesMap.put(pluginName, res);
            Log.e(TAG, "Created PluginResources for " + pluginName + " (pkg=" + targetPkg + ")");
            return res;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to create Resources for " + pluginName, t);
            return ctx.getResources();
        }
    }

    public static int getPluginThemeId(Resources res, String pluginName, String targetPkg) {
        int themeId = 0;
        try {
            if ("protube_runtime".equals(pluginName)) {
                themeId = res.getIdentifier("Theme.YouTube.Home", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.YouTube", "style", targetPkg);
                if (themeId == 0) themeId = 0x7f150901;
            } else if ("music_runtime".equals(pluginName)) {
                themeId = res.getIdentifier("Theme.YouTubeMusic.Home", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.YouTubeMusic", "style", targetPkg);
                if (themeId == 0) themeId = 0x7f150791;
            } else if ("microg_runtime".equals(pluginName)) {
                themeId = res.getIdentifier("Theme.AppCompat.DayNight.NoActionBar", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.AppCompat.Light.NoActionBar", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.AppCompat.NoActionBar", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.AppCompat", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.App", "style", targetPkg);
                if (themeId == 0) themeId = res.getIdentifier("Theme.Base.DayNight.NoActionBar", "style", targetPkg);
            }
        } catch (Throwable ignored) {}
        return themeId;
    }

    public static synchronized Application getOrCreateApplication(Context ctx, String pluginName) {
        Application app = appMap.get(pluginName);
        if (app != null) return app;

        String appClassName = "com.google.android.apps.youtube.app.YouTubeTikTokRoot_Application";
        String targetPkg = "app.morphe.android.protube";
        if ("music_runtime".equals(pluginName)) {
            appClassName = "com.google.android.apps.youtube.music.application.YouTubeMusicTikTokRoot_Application";
            targetPkg = "app.morphe.android.apps.youtube.music";
        } else if ("microg_runtime".equals(pluginName)) {
            appClassName = "org.microg.gms.ui.updater.UpdaterApplication";
            targetPkg = "app.revanced.android.gms";
        }

        try {
            ClassLoader pluginCl = getClassLoader(ctx, pluginName);
            if (pluginCl == null) return null;

            File apk = getPluginApk(ctx, pluginName);

            // Pre-inject asset path to all AssetManagers and ResourcesManager before application creation
            injectAssetPathToAll(ctx, apk.getAbsolutePath());

            final File pluginBaseDir = new File(ctx.getFilesDir(), "runtime/" + pluginName);
            final File pluginDataDir = new File(pluginBaseDir, "data");
            final File pluginFilesDir = new File(pluginBaseDir, "files");
            final File pluginCacheDir = new File(pluginBaseDir, "cache");
            final File pluginDeDir = new File(pluginBaseDir, "de");
            pluginDataDir.mkdirs();
            pluginFilesDir.mkdirs();
            pluginCacheDir.mkdirs();
            pluginDeDir.mkdirs();

            Class<?> ac = pluginCl.loadClass(appClassName);
            app = (Application) ac.newInstance();
            final Application fApp = app;
            final Resources pRes = getResources(ctx, pluginName);
            final Context hostApp = ctx.getApplicationContext();
            final String hostPkg = hostApp.getPackageName();
            final int themeResId = getPluginThemeId(pRes, pluginName, targetPkg);

            Context hostBase = hostApp;
            while (hostBase instanceof android.content.ContextWrapper) {
                hostBase = ((android.content.ContextWrapper) hostBase).getBaseContext();
            }
            if (hostBase == null) hostBase = hostApp;

            android.content.ContextWrapper appWrapper = new android.content.ContextWrapper(hostBase) {
                private Resources.Theme mTheme;

                @Override
                public Context getApplicationContext() {
                    return fApp;
                }
                @Override
                public String getPackageName() {
                    return hostPkg;
                }
                @Override
                public String getOpPackageName() {
                    return hostPkg;
                }
                @Override
                public Resources getResources() {
                    return pRes;
                }
                @Override
                public AssetManager getAssets() {
                    return pRes.getAssets();
                }
                @Override
                public ClassLoader getClassLoader() {
                    return pluginCl;
                }
                @Override
                public File getDataDir() {
                    return pluginDataDir;
                }
                @Override
                public File getFilesDir() {
                    return pluginFilesDir;
                }
                @Override
                public File getCacheDir() {
                    return pluginCacheDir;
                }
                @Override
                public File getNoBackupFilesDir() {
                    File f = new File(pluginFilesDir, "no_backup");
                    f.mkdirs();
                    return f;
                }
                @Override
                public File getCodeCacheDir() {
                    File f = new File(pluginCacheDir, "code_cache");
                    f.mkdirs();
                    return f;
                }
                @Override
                public File getDir(String name, int mode) {
                    File f = new File(pluginDataDir, "app_" + name);
                    f.mkdirs();
                    return f;
                }
                @Override
                public File getDatabasePath(String name) {
                    File f = new File(pluginDataDir, "databases");
                    f.mkdirs();
                    return new File(f, name);
                }
                @Override
                public SharedPreferences getSharedPreferences(String name, int mode) {
                    return super.getSharedPreferences(pluginName + "_" + name, mode);
                }
                @Override
                public boolean isDeviceProtectedStorage() {
                    return false;
                }
                public boolean isCredentialProtectedStorage() {
                    return true;
                }
                @Override
                public Context createDeviceProtectedStorageContext() {
                    return new android.content.ContextWrapper(this) {
                        @Override
                        public File getDataDir() {
                            return pluginDeDir;
                        }
                        @Override
                        public File getFilesDir() {
                            File f = new File(pluginDeDir, "files");
                            f.mkdirs();
                            return f;
                        }
                        @Override
                        public boolean isDeviceProtectedStorage() {
                            return true;
                        }
                        public boolean isCredentialProtectedStorage() {
                            return false;
                        }
                    };
                }
                public Context createCredentialProtectedStorageContext() {
                    return this;
                }
                @Override
                public Resources.Theme getTheme() {
                    if (mTheme == null) {
                        try {
                            mTheme = pRes.newTheme();
                            if (themeResId != 0) mTheme.applyStyle(themeResId, true);
                        } catch (Throwable ignored) {}
                        if (mTheme == null) mTheme = super.getTheme();
                    }
                    return mTheme;
                }
            };

            try {
                Method attach = Application.class.getDeclaredMethod("attach", Context.class);
                attach.setAccessible(true);
                attach.invoke(app, appWrapper);
            } catch (Throwable t) {
                Log.e(TAG, "Application.attach note: " + t.getMessage());
            }

            try {
                app.onCreate();
                Log.e(TAG, "Application.onCreate SUCCESS for " + pluginName);
            } catch (Throwable t) {
                Log.e(TAG, "Application.onCreate note: " + t.getMessage(), t);
            }
            appMap.put(pluginName, app);
            Log.e(TAG, "getOrCreateApplication initialized for " + pluginName);
        } catch (Throwable t) {
            Log.e(TAG, "getOrCreateApplication failed for " + pluginName, t);
        }
        return app;
    }

    public static void setLoadedApkEnvironment(Context ctx, String pluginName) {
        if (ctx == null) return;
        try {
            File apk = getPluginApk(ctx, pluginName);
            if (apk != null && apk.exists()) {
                injectAssetPathToAll(ctx, apk.getAbsolutePath());
            }

            hookPackageManager(ctx);
            hookActivityClient();
            getResources(ctx, pluginName);
            getClassLoader(ctx, pluginName);
            getOrCreateApplication(ctx, pluginName);
        } catch (Throwable t) {
            Log.e(TAG, "setLoadedApkEnvironment error", t);
        }
    }

    public static void setLoadedApkApplication(Context ctx, Application app) {
        if (ctx == null || app == null) return;
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Method curAtMethod = atClass.getDeclaredMethod("currentActivityThread");
            curAtMethod.setAccessible(true);
            Object activityThread = curAtMethod.invoke(null);
            if (activityThread != null) {
                setFieldDeep(activityThread, "mInitialApplication", app);
                Log.e(TAG, "Successfully injected mInitialApplication into ActivityThread!");
                try {
                    Field allAppF = atClass.getDeclaredField("mAllApplications");
                    allAppF.setAccessible(true);
                    List<Application> allApps = (List<Application>) allAppF.get(activityThread);
                    if (allApps != null && !allApps.contains(app)) {
                        allApps.add(app);
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Log.e(TAG, "setLoadedApkApplication ActivityThread note", t);
        }
        try {
            Context base = ctx;
            while (base instanceof android.content.ContextWrapper) {
                base = ((android.content.ContextWrapper) base).getBaseContext();
            }
            if (base != null) {
                Field piField = base.getClass().getDeclaredField("mPackageInfo");
                piField.setAccessible(true);
                Object loadedApk = piField.get(base);
                if (loadedApk != null) {
                    Field appField = loadedApk.getClass().getDeclaredField("mApplication");
                    appField.setAccessible(true);
                    appField.set(loadedApk, app);
                    Log.e(TAG, "Successfully injected mApplication into LoadedApk!");
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "setLoadedApkApplication note", t);
        }
    }

    public static void injectActivityEnvironment(Activity a, String pluginName) {
        if (a == null) return;
        File apk = getPluginApk(a, pluginName);
        if (!apk.exists()) return;

        TestHiddenApi.test();
        hookActivityClient();
        injectAssetPathToAll(a, apk.getAbsolutePath());

        final Resources pRes = getResources(a, pluginName);
        final ClassLoader pluginCl = getClassLoader(a, pluginName);
        final Context hostApp = a.getApplicationContext();
        final String hostPkg = hostApp.getPackageName();

        String targetPkg = "app.morphe.android.protube";
        if ("music_runtime".equals(pluginName)) {
            targetPkg = "app.morphe.android.apps.youtube.music";
        } else if ("microg_runtime".equals(pluginName)) {
            targetPkg = "app.revanced.android.gms";
        }

        Application app = getOrCreateApplication(a, pluginName);
        if (app != null) {
            setFieldDeep(a, "mApplication", app);
        }

        setFieldDeep(pRes, "mClassLoader", a.getClassLoader());
        Object resImpl = getFieldDeep(pRes, "mResourcesImpl");
        if (resImpl != null) {
            setFieldDeep(resImpl, "mClassLoader", a.getClassLoader());
        }

        setFieldDeep(a, "mResources", pRes);
        setFieldDeep(a, "mClassLoader", pluginCl);

        final Context origBase = a.getBaseContext();
        final int actThemeId = getPluginThemeId(pRes, pluginName, targetPkg);

        final File pluginBaseDir = new File(a.getFilesDir(), "runtime/" + pluginName);
        final File pluginDataDir = new File(pluginBaseDir, "data");
        final File pluginFilesDir = new File(pluginBaseDir, "files");
        final File pluginCacheDir = new File(pluginBaseDir, "cache");
        final File pluginDeDir = new File(pluginBaseDir, "de");
        pluginDataDir.mkdirs();
        pluginFilesDir.mkdirs();
        pluginCacheDir.mkdirs();
        pluginDeDir.mkdirs();

        final Application finalApp = app;
        final android.content.ContextWrapper pluginBase = new android.content.ContextWrapper(origBase) {
            private Resources.Theme mTheme;

            @Override
            public Context getApplicationContext() {
                return finalApp != null ? finalApp : super.getApplicationContext();
            }
            @Override
            public String getPackageName() {
                return hostPkg;
            }
            @Override
            public String getOpPackageName() {
                return hostPkg;
            }
            @Override
            public Resources getResources() {
                return pRes;
            }
            @Override
            public AssetManager getAssets() {
                return pRes.getAssets();
            }
            @Override
            public ClassLoader getClassLoader() {
                return pluginCl;
            }
            @Override
            public File getDataDir() { return pluginDataDir; }
            @Override
            public File getFilesDir() { return pluginFilesDir; }
            @Override
            public File getCacheDir() { return pluginCacheDir; }
            @Override
            public File getCodeCacheDir() { return new File(pluginCacheDir, "code_cache"); }
            @Override
            public File getNoBackupFilesDir() { return new File(pluginFilesDir, "no_backup"); }
            @Override
            public File getDatabasePath(String name) { return new File(new File(pluginDataDir, "databases"), name); }
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences(pluginName + "_" + name, mode);
            }
            @Override
            public boolean isDeviceProtectedStorage() { return false; }
            public boolean isCredentialProtectedStorage() { return true; }
            @Override
            public Resources.Theme getTheme() {
                if (mTheme == null) {
                    try {
                        mTheme = pRes.newTheme();
                        if (actThemeId != 0) mTheme.applyStyle(actThemeId, true);
                    } catch (Throwable ignored) {}
                    if (mTheme == null) mTheme = super.getTheme();
                }
                return mTheme;
            }
        };

        setFieldDeep(a, "mBase", pluginBase);

        try {
            int themeId = actThemeId;
            if (themeId == 0) {
                themeId = hostApp.getResources().getIdentifier("Theme.AppCompat.NoActionBar", "style", hostPkg);
            }
            if (themeId != 0) {
                Resources.Theme t = pRes.newTheme();
                t.applyStyle(themeId, true);
                setFieldDeep(a, "mTheme", t);
                setFieldDeep(a, "mThemeResource", themeId);
                a.setTheme(themeId);
                Log.e(TAG, "Applied theme " + themeId + " for " + pluginName);
            }
            android.view.Window w = a.getWindow();
            if (w != null) {
                try {
                    android.view.LayoutInflater inf = android.view.LayoutInflater.from(a);
                    setFieldDeep(w, "mLayoutInflater", inf);
                    Log.e(TAG, "Updated Window LayoutInflater for " + pluginName);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Log.e(TAG, "Theme application note", t);
        }
    }

    public static void launchProTube(Activity a) {
        if (a == null) return;
        // Never launch Morphe/Astro ProTube: route cleanly to built-in Banana Browser WebView
        try {
            ClaudeMode.homeLeave(a, 7);
        } catch (Throwable t) {
            try { ClaudeYtWeb.show(a); } catch (Throwable ignore) {}
        }
    }

    public static void launchMusic(Activity a) {
        if (a == null) return;
        // Route cleanly to built-in S.Music+ WebView instead of Morphe YT Music
        try {
            ClaudeMode.homeLeave(a, 12);
        } catch (Throwable t) {
            Log.e(TAG, "Music launch failed", t);
        }
    }

    public static void launchMicroG(Activity a) {
        if (a == null) return;
        ClaudeHome.openGoogleAccounts(a);
    }
}
