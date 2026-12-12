package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Responsive aurora-glass JioTV+ Login, Connection Selection & OTP Numpad overlay.
 *
 * Engineered for reliable single-press touch, smooth hover/focus feedback, zero Compose
 * bleed-through via an opaque theme-synced Aurora Bokeh backdrop, zero idle relayout churn,
 * and unclipped rendering across Phones (portrait/landscape), Tablets, and compact TVs.
 */
final class ClaudeJioPad {
    private ClaudeJioPad() {}

    private static final int MODE_PHONE = 0;
    private static final int MODE_FTTX = 1;
    private static final int MODE_OTP = 2;

    private static final int TAG_CLOSE_ORB = 103;
    private static final String[] T9_SUB = {"", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ", "", "+", ""};

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final String PREF_SAVED_MOBILES = "saved_jio_mobiles";

    private static android.app.Dialog padDialog;
    private static FrameLayout root;
    private static boolean explicitOpen;
    private static boolean otpSubmittedInSession;
    private static AuroraBackdropDrawable backdropDrawable;
    private static WeakReference<Activity> actRef = new WeakReference<Activity>(null);
    private static final List<View> blockedSiblings = new ArrayList<View>();
    private static boolean pendingPostSync;
    private static boolean pendingDecorAttach;
    private static int builtW, builtH;
    private static int builtMode = -1;
    private static int builtFttxHash;
    private static int builtThemeIdx = -1;

    private static int mode = MODE_PHONE;
    private static final StringBuilder phoneBuf = new StringBuilder();
    private static final StringBuilder otpBuf = new StringBuilder();
    private static String activeIdentifier = "";
    private static String statusText = "";
    private static boolean statusError = false;
    private static boolean u5Loading = false;
    private static long localBusyUntil = 0L;
    private static long resendUntilMs = 0L;
    private static long lastResendShownSec = -1L;
    private static String lastSeenOtpErr = null;
    private static Object lastU5StateObj = null;
    private static final List<Object> fttxItems = new ArrayList<Object>();
    private static boolean lastInputWasTyping = false;

    // Live UI references updated with equality guards (zero relayout churn on TICK)
    private static TextView titleV, subV, stepPillV, statusV, primaryBtnV, secondaryBtnV, tertiaryBtnV;
    private static View closeOrbV;
    private static ClaudeDomeDrawable primaryBg, secondaryBg;
    private static final View[] digitKeyViews = new View[12]; // 0..8 -> '1'..'9', 9 -> Clear, 10 -> '0', 11 -> Del
    private static final TextView[] digitSlotViews = new TextView[10];
    private static final GradientDrawable[] digitSlotBgs = new GradientDrawable[10];
    private static final int[] digitSlotStates = new int[10];
    private static final String[] digitSlotChars = new String[10];
    private static final TextView[] otpSlotViews = new TextView[6];
    private static final GradientDrawable[] otpSlotBgs = new GradientDrawable[6];
    private static final int[] otpSlotStates = new int[6];
    private static final String[] otpSlotChars = new String[6];
    private static final List<View> chipViews = new ArrayList<View>();
    private static View phoneBoxV, otpRowV;
    private static TextView phonePrefixV;
    private static String lastPhoneDesc = "";
    private static String lastStatusRendered = "";
    private static int lastStatusColor = 0;
    private static int lastPrimaryState = -1;
    private static String lastPrimaryText = "";
    private static String lastTitleText = "";
    private static String lastSubText = "";
    private static String lastStepText = "";
    private static float uiDensity = 2f;
    private static boolean tickerRunning = false;

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            if (root == null || !root.isAttachedToWindow()) {
                tickerRunning = false;
                return;
            }
            Activity a = actRef.get();
            if (!wantShow(a)) {
                hide();
                return;
            }
            syncStateFromU5(a, false);
            updateResendLabel();
            H.postDelayed(this, 250L);
        }
    };

    static boolean isShowing() {
        return (padDialog != null && padDialog.isShowing()) || (root != null && root.getParent() != null);
    }

    static boolean isExplicitOpen() {
        return explicitOpen;
    }

    static void openExplicit(final Activity a) {
        if (a == null || ClaudeX.actDeadSafe(a)) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() {
                @Override public void run() { openExplicit(a); }
            });
            return;
        }
        resetBuffers();
        explicitOpen = true;
        otpSubmittedInSession = false;
        ClaudeX.dismissNativeLoginSheetOnly();
        try { ClaudeJioBar.hide(); } catch (Throwable ignore) {}
        sync(a);
    }

    static boolean shouldUseOverlay(Activity a) {
        if (a == null) return false;
        if (!ClaudeTv.is(a)) return true;
        return shortDp(a) < 500f;
    }

    private static float shortDp(Activity a) {
        try {
            DisplayMetrics dm = a.getResources().getDisplayMetrics();
            int shortPx = Math.min(dm.widthPixels, dm.heightPixels);
            float den = dm.density > 0f ? dm.density : 1f;
            return shortPx / den;
        } catch (Throwable t) {
            return 540f;
        }
    }

    private static boolean isLoginActiveInternal(Activity a) {
        if (ClaudeX.isNativeLoginOpen()) return true;
        if (!ClaudeX.isLoggedOutSafe()) return false;
        return ClaudeX.hasActiveLoginScreen(a);
    }

    private static boolean wantShow(Activity a) {
        if (a == null || ClaudeX.actDeadSafe(a)) return false;
        if (ClaudeMode.cur != 0) return false;
        if (ClaudeHome.showing() || ClaudeSet.showing() || ClaudeYt.showing() || ClaudeForm.showing()) return false;
        if (!ClaudeLife.visible) return false;
        if (!shouldUseOverlay(a)) return false;
        return explicitOpen || isLoginActiveInternal(a);
    }

    /** Side-effect-safe queued sync for touch/gesture callbacks so DecorView never mutates mid-ACTION_DOWN. */
    static void postSync(final Activity a) {
        if (a == null || pendingPostSync) return;
        pendingPostSync = true;
        H.post(new Runnable() {
            @Override public void run() {
                pendingPostSync = false;
                sync(a);
            }
        });
    }

    static void sync(final Activity a) {
        if (a == null) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            postSync(a);
            return;
        }
        if (!wantShow(a)) {
            hide();
            return;
        }
        actRef = new WeakReference<Activity>(a);
        syncStateFromU5(a, true);
    }

    static void refreshTheme(final Activity a) {
        if (!isShowing() || a == null || ClaudeX.actDeadSafe(a)) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() {
                @Override public void run() { refreshTheme(a); }
            });
            return;
        }
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        if (decor != null && decor.getWidth() > 0 && decor.getHeight() > 0) {
            builtThemeIdx = -1;
            buildAndAttach(a, decor, decor.getWidth(), decor.getHeight(), builtFttxHash);
        }
    }

    static void hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            H.post(new Runnable() {
                @Override public void run() { hide(); }
            });
            return;
        }
        tickerRunning = false;
        pendingPostSync = false;
        pendingDecorAttach = false;
        explicitOpen = false;
        otpSubmittedInSession = false;
        H.removeCallbacks(TICK);
        restoreSiblingFocus();
        if (backdropDrawable != null) {
            backdropDrawable.release();
            backdropDrawable = null;
        }
        try {
            if (padDialog != null && padDialog.isShowing()) padDialog.dismiss();
        } catch (Throwable ignore) {}
        padDialog = null;
        if (root != null) {
            ViewParent p = root.getParent();
            if (p instanceof ViewGroup) ((ViewGroup) p).removeView(root);
            root = null;
        }
        clearViewRefs();
        builtW = 0;
        builtH = 0;
        builtMode = -1;
        builtFttxHash = 0;
        builtThemeIdx = -1;
        localBusyUntil = 0L;
    }

    private static void restoreSiblingFocus() {
        for (int i = 0; i < blockedSiblings.size(); i++) {
            try {
                View bgv = blockedSiblings.get(i);
                Object old = bgv.getTag(0x7f0a0fff);
                if (bgv instanceof ViewGroup && old instanceof Integer) {
                    ((ViewGroup) bgv).setDescendantFocusability(((Integer) old).intValue());
                    bgv.setTag(0x7f0a0fff, null);
                }
            } catch (Throwable ignore) {}
        }
        blockedSiblings.clear();
    }

    private static void clearViewRefs() {
        titleV = null;
        subV = null;
        stepPillV = null;
        statusV = null;
        primaryBtnV = null;
        secondaryBtnV = null;
        tertiaryBtnV = null;
        closeOrbV = null;
        primaryBg = null;
        secondaryBg = null;
        phoneBoxV = null;
        otpRowV = null;
        phonePrefixV = null;
        for (int i = 0; i < digitKeyViews.length; i++) digitKeyViews[i] = null;
        for (int i = 0; i < digitSlotViews.length; i++) {
            digitSlotViews[i] = null;
            digitSlotBgs[i] = null;
            digitSlotStates[i] = -1;
            digitSlotChars[i] = null;
        }
        for (int i = 0; i < otpSlotViews.length; i++) {
            otpSlotViews[i] = null;
            otpSlotBgs[i] = null;
            otpSlotStates[i] = -1;
            otpSlotChars[i] = null;
        }
        chipViews.clear();
        lastPhoneDesc = "";
        lastStatusRendered = "";
        lastStatusColor = 0;
        lastPrimaryState = -1;
        lastPrimaryText = "";
        lastTitleText = "";
        lastSubText = "";
        lastStepText = "";
    }

    static void resetBuffers() {
        phoneBuf.setLength(0);
        otpBuf.setLength(0);
        activeIdentifier = "";
        statusText = "";
        statusError = false;
        u5Loading = false;
        localBusyUntil = 0L;
        lastSeenOtpErr = null;
        lastU5StateObj = null;
        fttxItems.clear();
        mode = MODE_PHONE;
    }

    // ---------------------------------------------------------------- U5 state reflection
    private static void syncStateFromU5(Activity a, boolean allowInitialBuild) {
        if (ClaudeX.actDeadSafe(a)) return;
        Object u5 = ClaudeX.getU5Safe();
        int nextMode = mode;
        boolean nextLoading = false;
        String nextStatus = statusText;
        boolean nextErr = statusError;
        boolean stateChanged = false;
        List<Object> nextFttx = null;

        if (u5 != null) {
            try {
                Object f2 = u5.getClass().getField("f2").get(u5);
                Object st = f2 != null ? f2.getClass().getMethod("getValue").invoke(f2) : null;
                if (st != null) {
                    String cn = st.getClass().getSimpleName();
                    if (st != lastU5StateObj) {
                        localBusyUntil = 0L;
                        lastU5StateObj = st;
                        stateChanged = true;
                    }
                    if ("n6".equals(cn)) {
                        try { u5.getClass().getMethod("i3").invoke(u5); } catch (Throwable ignore) {}
                        if (explicitOpen && !otpSubmittedInSession) {
                            nextMode = MODE_PHONE;
                            nextLoading = false;
                            nextStatus = "";
                            nextErr = false;
                        } else {
                            explicitOpen = false;
                            otpSubmittedInSession = false;
                            resetBuffers();
                            ClaudeX.closeNativeLogin(a);
                            ClaudeX.syncJioPlatformAndSubs(a, true);
                            try { Toast.makeText(a, "Signed in to JioTV+", Toast.LENGTH_SHORT).show(); } catch (Throwable ignore) {}
                            hide();
                            return;
                        }
                    } else if ("k6".equals(cn)) {
                        nextMode = MODE_FTTX;
                        Object rawList = getFieldVal(st, "b");
                        nextFttx = new ArrayList<Object>();
                        if (rawList instanceof List) {
                            for (Object it : (List<?>) rawList) {
                                if (it != null) nextFttx.add(it);
                            }
                        }
                        Object ld = getFieldVal(st, "c");
                        nextLoading = Boolean.TRUE.equals(ld);
                        if (nextLoading) {
                            nextStatus = "Sending OTP to selected connection...";
                            nextErr = false;
                        } else if (stateChanged) {
                            nextStatus = "";
                            nextErr = false;
                        }
                    } else if ("m6".equals(cn) || "p6".equals(cn)) {
                        boolean prevWasOtp = (mode == MODE_OTP);
                        nextMode = MODE_OTP;
                        Object idObj = getFieldVal(st, "b");
                        if (idObj instanceof String) activeIdentifier = (String) idObj;
                        if ("p6".equals(cn)) {
                            nextLoading = true;
                            nextStatus = "Verifying OTP...";
                            nextErr = false;
                        } else {
                            nextLoading = false;
                            Object errObj = getFieldVal(st, "c");
                            String errMsg = errObj instanceof String ? ((String) errObj).trim() : "";
                            if (!prevWasOtp) {
                                otpBuf.setLength(0);
                                lastSeenOtpErr = null;
                                if (resendUntilMs <= SystemClock.uptimeMillis()) {
                                    resendUntilMs = SystemClock.uptimeMillis() + 30000L;
                                }
                            }
                            if (!errMsg.isEmpty()) {
                                nextStatus = errMsg;
                                nextErr = true;
                                if (!errMsg.equals(lastSeenOtpErr)) {
                                    lastSeenOtpErr = errMsg;
                                    otpBuf.setLength(0);
                                }
                            } else if (stateChanged) {
                                nextStatus = "";
                                nextErr = false;
                                lastSeenOtpErr = null;
                            }
                        }
                    } else if ("o6".equals(cn)) {
                        nextMode = MODE_PHONE;
                        nextLoading = true;
                        nextStatus = "Sending OTP...";
                        nextErr = false;
                    } else if ("j6".equals(cn)) {
                        nextMode = MODE_PHONE;
                        nextLoading = false;
                        Object errObj = getFieldVal(st, "a");
                        String msg = errObj instanceof String ? ((String) errObj).trim() : "Login request failed";
                        nextStatus = msg.isEmpty() ? "Login request failed" : msg;
                        nextErr = true;
                    } else {
                        nextMode = MODE_PHONE;
                        nextLoading = false;
                        if (stateChanged) {
                            nextStatus = "";
                            nextErr = false;
                        }
                    }
                }
            } catch (Throwable ignore) {}
        }

        long nowMs = SystemClock.uptimeMillis();
        if (!nextLoading && localBusyUntil > 0L) {
            if (nowMs < localBusyUntil) {
                nextLoading = true;
            } else {
                // Local pending window expired without U5 state transition -> unlock cleanly
                localBusyUntil = 0L;
                if (nextStatus != null && (nextStatus.startsWith("Sending OTP") || nextStatus.startsWith("Verifying OTP"))) {
                    nextStatus = "";
                    nextErr = false;
                }
            }
        }

        int fttxHash = 0;
        if (nextFttx != null) {
            fttxItems.clear();
            fttxItems.addAll(nextFttx);
            fttxHash = fttxItems.size() * 31 + fttxItems.hashCode();
        } else if (nextMode != MODE_FTTX) {
            fttxItems.clear();
        }

        boolean modeChanged = (nextMode != mode);
        mode = nextMode;
        u5Loading = nextLoading;
        statusText = nextStatus;
        statusError = nextErr;

        final ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        int curW = decor.getWidth();
        int curH = decor.getHeight();
        if (curW <= 0 || curH <= 0) {
            if (!pendingDecorAttach && (allowInitialBuild || root != null)) {
                pendingDecorAttach = true;
                decor.post(new Runnable() {
                    @Override public void run() {
                        pendingDecorAttach = false;
                        Activity cur = actRef.get();
                        if (wantShow(cur)) sync(cur);
                    }
                });
            }
            return;
        }

        if (ClaudeX.isNativeLoginOpen() && shouldUseOverlay(a)) {
            explicitOpen = true;
            ClaudeX.dismissNativeLoginSheetOnly();
        }
        int curTheme = ClaudeSet.glassIdx(a);
        boolean needBuild = root == null || padDialog == null || !padDialog.isShowing()
                || root.getParent() == null
                || curW != builtW || curH != builtH
                || mode != builtMode
                || curTheme != builtThemeIdx
                || (mode == MODE_FTTX && fttxHash != builtFttxHash);

        if (needBuild && (allowInitialBuild || root != null)) {
            buildAndAttach(a, decor, curW, curH, fttxHash);
        } else if (root != null) {
            if (modeChanged || stateChanged) {
                updateUiTexts(a);
            } else {
                updateDynamicStatus();
            }
        }
    }

    private static Object getFieldVal(Object target, String name) {
        if (target == null) return null;
        try {
            Field f = target.getClass().getField(name);
            return f.get(target);
        } catch (Throwable t) {
            try {
                Field f = target.getClass().getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (Throwable ignore) {
                return null;
            }
        }
    }

    // ---------------------------------------------------------------- Opaque Aurora-Glass Backdrop
    private static final class AuroraBackdropDrawable extends Drawable {
        private static final float[][] BOKEH = {
                {0.10f, 0.16f, 0.065f, 0.20f, 0},
                {0.28f, 0.09f, 0.040f, 0.24f, 1},
                {0.82f, 0.14f, 0.070f, 0.19f, 2},
                {0.91f, 0.36f, 0.050f, 0.22f, 0},
                {0.14f, 0.78f, 0.058f, 0.21f, 3},
                {0.44f, 0.88f, 0.044f, 0.20f, 1},
                {0.76f, 0.84f, 0.068f, 0.23f, 2},
                {0.58f, 0.18f, 0.032f, 0.25f, 3},
                {0.22f, 0.46f, 0.038f, 0.18f, 1},
                {0.88f, 0.66f, 0.042f, 0.20f, 0}
        };

        private final int g0, g1, g2, g3, accent;
        private final boolean isLight;
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Rect dstRect = new Rect();
        private Bitmap cached;
        private int cachedW = -1, cachedH = -1;

        AuroraBackdropDrawable(ClaudeSet.GlassSpec gs) {
            int[] gc = (gs != null) ? gs.gradientColors : null;
            int base = (gs != null) ? gs.baseTint : 0xff0d182e;
            this.g0 = (gc != null && gc.length > 0) ? gc[0] : base;
            this.g1 = (gc != null && gc.length > 1) ? gc[1] : 0xff1d2b64;
            this.g2 = (gc != null && gc.length > 2) ? gc[2] : 0xff3b1d6a;
            this.g3 = (gc != null && gc.length > 3) ? gc[3] : base;
            this.accent = (gs != null ? gs.accent : 0xff22d3ee) | 0xff000000;
            this.isLight = gs != null && gs.isLight;
        }

        private int normalizeBaseStop(int raw, int anchor) {
            int col = ClaudeGloss.mix(raw | 0xff000000, anchor, isLight ? 0.72f : 0.36f);
            float[] hsv = new float[3];
            Color.colorToHSV(col, hsv);
            hsv[1] = clamp(hsv[1] * 1.24f, 0.48f, 0.88f);
            hsv[2] = clamp(hsv[2], 0.18f, isLight ? 0.38f : 0.44f);
            return Color.HSVToColor(0xff, hsv);
        }

        private int shiftHue(int col, float deg) {
            float[] hsv = new float[3];
            Color.colorToHSV(col | 0xff000000, hsv);
            hsv[0] = (hsv[0] + deg + 360f) % 360f;
            hsv[1] = Math.max(0.55f, hsv[1]);
            hsv[2] = Math.max(0.65f, hsv[2]);
            return Color.HSVToColor(0xff, hsv);
        }

        private void rebuild(int viewW, int viewH) {
            float maxView = Math.max(viewW, viewH);
            float scale = maxView > 960f ? (960f / maxView) : 1f;
            int bw = Math.max(120, Math.round(viewW * scale));
            int bh = Math.max(80, Math.round(viewH * scale));
            if (cached != null && cachedW == bw && cachedH == bh && !cached.isRecycled()) return;
            release();
            try {
                cached = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565);
                cachedW = bw;
                cachedH = bh;
            } catch (Throwable t) {
                return;
            }
            Canvas cv = new Canvas(cached);
            cv.drawColor(0xff050914);

            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            int s0 = normalizeBaseStop(g0, 0xff0b1328);
            int s1 = normalizeBaseStop(g1, 0xff16123b);
            int s2 = normalizeBaseStop(g2, 0xff0b253c);
            int s3 = normalizeBaseStop(g3, 0xff070e1f);
            p.setShader(new LinearGradient(0f, 0f, bw, bh,
                    new int[]{s0, s1, s2, s3}, new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(0f, 0f, bw, bh, p);

            float maxB = Math.max(bw, bh);
            int accMix = ClaudeGloss.mix(accent, 0xff38bdf8, 0.35f) & 0x00ffffff;
            int richMid = ClaudeGloss.mix(accent, g1 | 0xff000000, 0.45f) & 0x00ffffff;
            int counterCol = shiftHue(accent, 48f) & 0x00ffffff;

            // Bloom 1: Top-left aurora veil
            float r1 = maxB * 0.56f;
            p.setShader(new RadialGradient(bw * 0.18f, bh * 0.20f, r1,
                    new int[]{0x8a000000 | (accent & 0x00ffffff), 0x30000000 | accMix, 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(bw * 0.18f, bh * 0.20f, r1, p);

            // Bloom 2: Center luminous refraction halo behind login shell
            float r2 = maxB * 0.60f;
            p.setShader(new RadialGradient(bw * 0.50f, bh * 0.48f, r2,
                    new int[]{0x74000000 | richMid, 0x2a000000 | (accent & 0x00ffffff), 0x00000000},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(bw * 0.50f, bh * 0.48f, r2, p);

            // Bloom 3: Bottom-right warm/magenta counter-glow
            float r3 = maxB * 0.52f;
            p.setShader(new RadialGradient(bw * 0.84f, bh * 0.80f, r3,
                    new int[]{0x78000000 | counterCol, 0x22000000 | counterCol, 0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(bw * 0.84f, bh * 0.80f, r3, p);

            // Subtle diagonal crystal reflection beam
            p.setShader(new LinearGradient(0f, 0f, bw * 0.72f, bh,
                    new int[]{0x18ffffff, 0x00ffffff, 0x12bae6fd}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(0f, 0f, bw, bh, p);

            // Soft bokeh orbs
            int[] orbPal = {
                    ClaudeGloss.mix(accent, 0xffffffff, 0.35f) & 0x00ffffff,
                    0x7dd3fc,
                    0xc084fc,
                    0xfde68a
            };
            for (int i = 0; i < BOKEH.length; i++) {
                float cx = bw * BOKEH[i][0];
                float cy = bh * BOKEH[i][1];
                float rr = Math.max(8f, maxB * BOKEH[i][2]);
                int a = Math.round(255f * BOKEH[i][3]);
                int rgb = orbPal[((int) BOKEH[i][4]) % orbPal.length];
                p.setShader(new RadialGradient(cx, cy, rr,
                        new int[]{(a << 24) | rgb, (Math.round(a * 0.48f) << 24) | rgb, 0x00000000},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                cv.drawCircle(cx, cy, rr, p);
            }
            // Two crisp optical bokeh rim circles
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f, maxB * 0.002f));
            p.setColor(0x26ffffff);
            cv.drawCircle(bw * 0.10f, bh * 0.16f, maxB * 0.064f, p);
            cv.drawCircle(bw * 0.76f, bh * 0.84f, maxB * 0.067f, p);

            // Edge vignette framing floating center shell
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(bw * 0.50f, bh * 0.50f, maxB * 0.82f,
                    new int[]{0x00040712, 0x22040712, 0xa2030610},
                    new float[]{0.38f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(0f, 0f, bw, bh, p);
        }

        void release() {
            if (cached != null) {
                try {
                    if (!cached.isRecycled()) cached.recycle();
                } catch (Throwable ignore) {}
                cached = null;
            }
            cachedW = -1;
            cachedH = -1;
        }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            if (b.width() <= 4 || b.height() <= 4) return;
            rebuild(b.width(), b.height());
            if (cached != null && !cached.isRecycled()) {
                dstRect.set(b);
                cv.drawBitmap(cached, null, dstRect, bmpPaint);
            } else {
                cv.drawColor(0xff081024);
            }
        }

        @Override public void setAlpha(int alpha) { bmpPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bmpPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ---------------------------------------------------------------- UI construction
    private static void buildAndAttach(final Activity a, final ViewGroup decor, int w, int h, int fttxHash) {
        View prevFocus = root != null ? root.findFocus() : null;
        int prevFocusTag = prevFocus != null && prevFocus.getTag() instanceof Integer ? (Integer) prevFocus.getTag() : -1;

        restoreSiblingFocus();
        if (backdropDrawable != null) {
            backdropDrawable.release();
            backdropDrawable = null;
        }
        if (root != null) {
            ViewParent p = root.getParent();
            if (p instanceof ViewGroup) ((ViewGroup) p).removeView(root);
            root = null;
        }
        clearViewRefs();

        builtW = w;
        builtH = h;
        builtMode = mode;
        builtFttxHash = fttxHash;
        builtThemeIdx = ClaudeSet.glassIdx(a);

        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        final float dens = dm.density > 0f ? dm.density : 1f;
        uiDensity = dens;

        int[] ins = safeInsets(a, decor);
        int outerH = Math.max(Math.round(8f * dens), Math.round(Math.min(w, h) * 0.020f));
        int outerV = Math.max(Math.round(6f * dens), Math.round(Math.min(w, h) * 0.018f));
        int availW = Math.max(240, w - ins[0] - ins[2] - 2 * outerH);
        int availH = Math.max(200, h - ins[1] - ins[3] - 2 * outerV);
        int shortPx = Math.min(availW, availH);
        float shortDp = shortPx / dens;
        boolean landscape = availW >= availH * 1.18f;

        int panelW, panelH;
        if (landscape) {
            if (shortDp < 560f) {
                // Phone landscape (e.g., 2400x1080)
                panelW = Math.min(availW, Math.round(clamp(availW * 0.88f, 540f * dens, 820f * dens)));
                panelH = Math.min(availH, Math.round(availH * 0.92f));
            } else {
                // Tablet landscape (e.g., 2800x2000) — balanced proportions like Settings
                panelW = Math.min(availW, Math.round(clamp(availW * 0.72f, 640f * dens, 960f * dens)));
                panelH = Math.min(availH, Math.round(clamp(availH * 0.68f, 420f * dens, 620f * dens)));
            }
        } else {
            if (shortDp < 560f) {
                // Phone portrait (e.g., 1080x2400)
                panelW = Math.min(availW, Math.round(clamp(availW * 0.95f, 300f * dens, 520f * dens)));
                panelH = Math.min(availH, Math.round(clamp(panelW * 1.56f, availH * 0.68f, availH * 0.88f)));
            } else {
                // Tablet portrait (e.g., 2000x2800)
                panelW = Math.min(availW, Math.round(clamp(availW * 0.80f, 480f * dens, 740f * dens)));
                panelH = Math.min(availH, Math.round(clamp(panelW * 1.32f, 620f * dens, availH * 0.80f)));
            }
        }

        ClaudeSet.GlassSpec gs = ClaudeSet.activeGlass(a);
        int accent = gs != null ? gs.accent : 0xff22d3ee;

        final FrameLayout overlay = new FrameLayout(a);
        backdropDrawable = new AuroraBackdropDrawable(gs);
        overlay.setBackground(backdropDrawable);
        overlay.setClickable(true);
        overlay.setFocusable(false);
        overlay.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 21) {
            overlay.setElevation(92f);
            overlay.setTranslationZ(92f);
        }

        int padH = Math.round(clamp(panelW * 0.020f, 10f * dens, 24f * dens));
        int padV = Math.round(clamp(panelH * 0.024f, 8f * dens, 22f * dens));
        float cornerR = clamp(shortPx * 0.032f, 18f * dens, 32f * dens);

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(landscape && mode != MODE_FTTX ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        panel.setPadding(padH, padV, padH, padV);
        panel.setBackground(makeOuterGlassBg(gs, accent, cornerR, dens));
        panel.setClickable(true);
        panel.setFocusable(false);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= 21) panel.setElevation(24f * dens);

        int innerH = Math.max(120, panelH - 2 * padV);
        int innerW = Math.max(200, panelW - 2 * padH);
        float innerCorner = clamp(cornerR * 0.72f, 14f * dens, 24f * dens);

        if (mode == MODE_FTTX) {
            LinearLayout fttxCard = makeInnerGlassCard(a, accent, innerCorner, dens, 0, 0);
            panel.addView(fttxCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            buildFttxUi(a, fttxCard, innerW - 2 * Math.round(clamp(innerW * 0.022f, 10f * dens, 18f * dens)),
                    innerH - 2 * Math.round(clamp(innerH * 0.024f, 8f * dens, 16f * dens)),
                    dens, accent, shortPx);
        } else if (landscape) {
            int divThick = Math.max(2, Math.round(1.5f * dens));
            int gapCols = Math.round(clamp(innerW * 0.016f, 6f * dens, 18f * dens));
            int leftW = Math.round((innerW - 2 * gapCols - divThick) * 0.48f);
            int rightW = Math.max(100, innerW - 2 * gapCols - divThick - leftW);

            int subPadH = Math.round(clamp(leftW * 0.036f, 8f * dens, 18f * dens));
            int subPadV = Math.round(clamp(innerH * 0.026f, 6f * dens, 16f * dens));
            LinearLayout leftCard = makeInnerGlassCard(a, accent, innerCorner, dens, subPadH, subPadV);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(leftW, ViewGroup.LayoutParams.MATCH_PARENT);
            llp.rightMargin = gapCols;
            panel.addView(leftCard, llp);

            View div = makeLuminousDivider(a, accent, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(divThick, Math.round(innerH * 0.86f));
            dlp.gravity = Gravity.CENTER_VERTICAL;
            dlp.rightMargin = gapCols;
            panel.addView(div, dlp);

            int rPadH = Math.round(clamp(rightW * 0.032f, 8f * dens, 16f * dens));
            LinearLayout rightCard = makeInnerGlassCard(a, accent, innerCorner, dens, rPadH, subPadV);
            panel.addView(rightCard, new LinearLayout.LayoutParams(rightW, ViewGroup.LayoutParams.MATCH_PARENT));

            buildInfoAndActionsPane(a, leftCard, Math.max(100, leftW - 2 * subPadH),
                    Math.max(100, innerH - 2 * subPadV), dens, accent, shortPx, true);
            buildNumpadGrid(a, rightCard, Math.max(100, rightW - 2 * rPadH),
                    Math.max(100, innerH - 2 * subPadV), dens, accent);
            wireFocusGraph();
        } else {
            int divThick = Math.max(2, Math.round(1.5f * dens));
            int paneGap = Math.round(clamp(innerH * 0.012f, 5f * dens, 12f * dens));
            int minKeysH = Math.round(4 * 40f * dens + 3 * 5f * dens + 2 * 8f * dens);
            float infoFrac = shortDp < 560f ? 0.48f : 0.45f;
            int infoH = Math.max(120, Math.min(innerH - minKeysH - 2 * paneGap - divThick, Math.round(innerH * infoFrac)));
            int padPaneH = Math.max(120, innerH - infoH - 2 * paneGap - divThick);

            int subPadH = Math.round(clamp(innerW * 0.034f, 8f * dens, 18f * dens));
            int subPadV = Math.round(clamp(infoH * 0.028f, 6f * dens, 14f * dens));

            LinearLayout topCard = makeInnerGlassCard(a, accent, innerCorner, dens, subPadH, subPadV);
            ScrollView topScroll = new ScrollView(a);
            topScroll.setFillViewport(true);
            topScroll.setVerticalScrollBarEnabled(false);
            topScroll.setClipChildren(false);
            topScroll.setClipToPadding(false);
            LinearLayout topInner = new LinearLayout(a);
            topInner.setOrientation(LinearLayout.VERTICAL);
            topInner.setClipChildren(false);
            topInner.setClipToPadding(false);
            topScroll.addView(topInner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            topCard.addView(topScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, infoH);
            tlp.bottomMargin = paneGap;
            panel.addView(topCard, tlp);

            View div = makeLuminousDivider(a, accent, false);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Math.round(innerW * 0.88f), divThick);
            dlp.gravity = Gravity.CENTER_HORIZONTAL;
            dlp.bottomMargin = paneGap;
            panel.addView(div, dlp);

            int bPadV = Math.round(clamp(padPaneH * 0.026f, 6f * dens, 14f * dens));
            LinearLayout botCard = makeInnerGlassCard(a, accent, innerCorner, dens, subPadH, bPadV);
            panel.addView(botCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, padPaneH));

            buildInfoAndActionsPane(a, topInner, Math.max(100, innerW - 2 * subPadH),
                    Math.max(100, infoH - 2 * subPadV), dens, accent, shortPx, false);
            buildNumpadGrid(a, botCard, Math.max(100, innerW - 2 * subPadH),
                    Math.max(100, padPaneH - 2 * bPadV), dens, accent);
            wireFocusGraph();
        }

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(panelW, panelH, Gravity.CENTER);
        plp.leftMargin = ins[0] + outerH;
        plp.topMargin = ins[1] + outerV;
        plp.rightMargin = ins[2] + outerH;
        plp.bottomMargin = ins[3] + outerV;
        overlay.addView(panel, plp);

        overlay.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                final int nw = r - l, nh = b - t;
                if (nw > 0 && nh > 0 && (nw != builtW || nh != builtH)) {
                    H.post(new Runnable() {
                        @Override public void run() {
                            Activity cur = actRef.get();
                            if (!wantShow(cur)) return;
                            ViewGroup curDecor = (ViewGroup) cur.getWindow().getDecorView();
                            int dw = curDecor != null ? curDecor.getWidth() : nw;
                            int dh = curDecor != null ? curDecor.getHeight() : nh;
                            if (dw > 0 && dh > 0 && (dw != builtW || dh != builtH)) {
                                buildAndAttach(cur, curDecor, dw, dh, builtFttxHash);
                            }
                        }
                    });
                }
            }
        });

        root = overlay;
        if (padDialog != null) {
            try {
                if (padDialog.getOwnerActivity() != a) {
                    if (padDialog.isShowing()) padDialog.dismiss();
                    padDialog = null;
                }
            } catch (Throwable ignore) { padDialog = null; }
        }
        if (padDialog == null) {
            padDialog = new android.app.Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
            padDialog.setOwnerActivity(a);
            padDialog.setCancelable(false);
            padDialog.setCanceledOnTouchOutside(false);
            padDialog.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() {
                @Override public boolean onKey(android.content.DialogInterface dialog, int keyCode, KeyEvent event) {
                    return handleKey(a, event);
                }
            });
            android.view.Window dw = padDialog.getWindow();
            if (dw != null) {
                dw.requestFeature(android.view.Window.FEATURE_NO_TITLE);
                dw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
                dw.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                        | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                dw.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
                try { dw.setWindowAnimations(0); } catch (Throwable ignore) {}
            }
        }
        padDialog.setContentView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        try {
            if (!padDialog.isShowing()) padDialog.show();
            android.view.Window dw = padDialog.getWindow();
            if (dw != null) dw.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        } catch (Throwable ignore) {}

        // Block sibling Views (native Jio Compose controls) from accidentally receiving D-pad focus
        blockedSiblings.clear();
        for (int bi = 0; bi < decor.getChildCount(); bi++) {
            View bg = decor.getChildAt(bi);
            if (bg != null && bg != overlay && bg instanceof ViewGroup) {
                ViewGroup bvg = (ViewGroup) bg;
                blockedSiblings.add(bg);
                if (bvg.getTag(0x7f0a0fff) == null) {
                    bvg.setTag(0x7f0a0fff, Integer.valueOf(bvg.getDescendantFocusability()));
                }
                bvg.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            }
        }

        updateUiTexts(a);
        restoreOrInitFocus(prevFocusTag);

        if (!tickerRunning) {
            tickerRunning = true;
            H.removeCallbacks(TICK);
            H.postDelayed(TICK, 250L);
        }
    }

    private static Drawable makeOuterGlassBg(ClaudeSet.GlassSpec gs, int accent, float cornerR, float dens) {
        int[] gc = (gs != null) ? gs.gradientColors : null;
        int baseTint = (gs != null) ? gs.baseTint : 0xff0d182e;
        int g0 = (gc != null && gc.length > 0) ? gc[0] : baseTint;
        int g1 = (gc != null && gc.length > 1) ? gc[1] : accent;
        int g2 = (gc != null && gc.length > 2) ? gc[2] : g0;
        int c0 = (0xD6 << 24) | (ClaudeGloss.mix(g0 | 0xff000000, 0xff0d1636, 0.45f) & 0x00ffffff);
        int c1 = (0xE0 << 24) | (ClaudeGloss.mix(g1 | 0xff000000, 0xff1e1042, 0.45f) & 0x00ffffff);
        int c2 = (0xD8 << 24) | (ClaudeGloss.mix(g2 | 0xff000000, 0xff0a283d, 0.45f) & 0x00ffffff);
        int rimRgb = ClaudeGloss.mix(accent, 0xff22d3ee, 0.50f) & 0x00ffffff;
        int rimTop = (0xE8 << 24) | (ClaudeGloss.mix(rimRgb, 0xffffffff, 0.60f) & 0x00ffffff);
        int rimMid = (0x9C << 24) | rimRgb;
        int rimBot = (0xCC << 24) | (ClaudeGloss.mix(rimRgb, 0xffbae6fd, 0.35f) & 0x00ffffff);
        return new ClaudeSet.CrystalGlassSheetDrawable(
                new int[]{c0, c1, c2}, cornerR, 0.88f, accent,
                rimTop, rimMid, rimBot, Math.max(1.4f, 1.35f * dens), true);
    }

    private static LinearLayout makeInnerGlassCard(Activity a, int accent, float cornerR, float dens, int padH, int padV) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        if (padH > 0 || padV > 0) card.setPadding(padH, padV, padH, padV);
        int top = (0x56 << 24) | (ClaudeGloss.mix(0xff0d1932, accent, 0.22f) & 0x00ffffff);
        int bot = (0x42 << 24) | (ClaudeGloss.mix(0xff081124, accent, 0.16f) & 0x00ffffff);
        int rimRgb = ClaudeGloss.mix(accent, 0xff7dd3fc, 0.48f) & 0x00ffffff;
        card.setBackground(new ClaudeSet.CrystalGlassSheetDrawable(
                new int[]{top, bot}, cornerR, 0.72f, accent,
                (0xB8 << 24) | 0xffffff, (0x74 << 24) | rimRgb, (0x88 << 24) | rimRgb,
                Math.max(1.2f, 1.25f * dens), false));
        return card;
    }

    private static View makeLuminousDivider(Activity a, int accent, boolean vertical) {
        View v = new View(a);
        int ac = accent & 0x00ffffff;
        GradientDrawable dv = new GradientDrawable(
                vertical ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x11000000 | ac, 0xa8000000 | ac, 0xa8a855f7, 0x11a855f7});
        v.setBackground(dv);
        return v;
    }

    private static void buildHeaderRow(final Activity a, LinearLayout parent, int contentW, float dens, int accent,
                                       int hdrH, float titlePx, float chipPx, int gapBottom, int iconId) {
        LinearLayout hdr = new LinearLayout(a);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setClipChildren(false);
        hdr.setClipToPadding(false);

        int orbSz = Math.round(clamp(hdrH * 0.92f, 28f * dens, 42f * dens));
        ClaudeOrb orb = new ClaudeOrb(a, iconId, accent | 0xff000000, 0xffffffff).passive();
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(orbSz, orbSz);
        olp.rightMargin = Math.round(8f * dens);
        hdr.addView(orb, olp);

        titleV = new TextView(a);
        titleV.setTextColor(Color.WHITE);
        titleV.setTypeface(Typeface.DEFAULT_BOLD);
        titleV.setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx);
        titleV.setSingleLine(true);
        titleV.setEllipsize(TextUtils.TruncateAt.END);
        titleV.setIncludeFontPadding(false);
        titleV.setShadowLayer(6f, 0f, 1.5f, 0xdd000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = Math.round(6f * dens);
        hdr.addView(titleV, tlp);

        // Step badge pill
        stepPillV = new TextView(a);
        stepPillV.setTextColor(0xffe0f2fe);
        stepPillV.setTypeface(Typeface.DEFAULT_BOLD);
        stepPillV.setTextSize(TypedValue.COMPLEX_UNIT_PX, clamp(chipPx * 0.78f, 9.5f * dens, 12.5f * dens));
        stepPillV.setSingleLine(true);
        stepPillV.setIncludeFontPadding(false);
        if (Build.VERSION.SDK_INT >= 21) stepPillV.setLetterSpacing(0.06f);
        int spPadH = Math.round(9f * dens);
        int spPadV = Math.round(4f * dens);
        stepPillV.setPadding(spPadH, spPadV, spPadH, spPadV);
        GradientDrawable spBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x700f172a, 0x581e293b});
        spBg.setCornerRadius(999f);
        spBg.setStroke(Math.max(1, Math.round(1.1f * dens)), (0x88 << 24) | (ClaudeGloss.mix(accent, 0xff7dd3fc, 0.5f) & 0x00ffffff));
        stepPillV.setBackground(spBg);
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        splp.rightMargin = Math.round(8f * dens);
        hdr.addView(stepPillV, splp);

        // Top-right glass X Close Orb (present across PHONE, OTP & FTTX modes)
        int closeSz = Math.round(clamp(hdrH * 0.94f, 34f * dens, 44f * dens));
        ClaudeDomeDrawable closeBg = new ClaudeDomeDrawable(0xcc4c0519, 0xcc881337, false, closeSz / 2f);
        TextView closeOrb = new TextView(a);
        closeOrb.setText("\u2715");
        closeOrb.setContentDescription("Close Login");
        closeOrb.setTextColor(Color.WHITE);
        closeOrb.setTypeface(Typeface.DEFAULT_BOLD);
        closeOrb.setGravity(Gravity.CENTER);
        closeOrb.setIncludeFontPadding(false);
        closeOrb.setTextSize(TypedValue.COMPLEX_UNIT_PX, clamp(closeSz * 0.44f, 13f * dens, 20f * dens));
        closeOrb.setShadowLayer(4f, 0f, 1.5f, 0xcc000000);
        closeOrb.setBackground(closeBg);
        wireInteractiveView(closeOrb, closeBg, closeSz / 2f, TAG_CLOSE_ORB);
        closeOrb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeAndDismiss(a); }
        });
        closeOrbV = closeOrb;
        hdr.addView(closeOrb, new LinearLayout.LayoutParams(closeSz, closeSz));

        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hdrH);
        hlp.bottomMargin = gapBottom;
        parent.addView(hdr, hlp);
    }

    private static void buildInfoAndActionsPane(
            final Activity a, LinearLayout pane, int paneW, int paneH, float dens, int accent,
            int shortPx, boolean landscape) {

        List<String> saved = mode == MODE_PHONE ? collectSavedMobiles(a) : new ArrayList<String>();
        boolean hasChips = !saved.isEmpty();

        float titlePx = clamp(Math.min(paneH * 0.068f, shortPx * 0.040f), 14.5f * dens, 25f * dens);
        float subPx = clamp(titlePx * 0.56f, 10.5f * dens, 14.5f * dens);
        float statusPx = clamp(subPx * 0.95f, 10f * dens, 14f * dens);
        float btnTextPx = clamp(subPx * 1.08f, 11.5f * dens, 16.5f * dens);

        int gap = Math.round(clamp(paneH * 0.018f, 4f * dens, 10f * dens));
        int hdrH = Math.round(clamp(paneH * 0.125f, 34f * dens, 46f * dens));
        int dispH = Math.round(clamp(paneH * (landscape ? 0.175f : 0.19f), 40f * dens, 64f * dens));
        int chipH = Math.round(clamp(paneH * 0.120f, 38f * dens, 46f * dens));
        int btnH = Math.round(clamp(paneH * (landscape ? 0.140f : 0.145f), 38f * dens, 52f * dens));
        int subH = Math.round(subPx * 2.5f);
        int statusH = Math.round(statusPx * 2.5f);

        // Adaptive vertical budget guard: never overflow vertically on compact phones or split-screen
        int estTotal = hdrH + gap + subH + gap + dispH + gap + statusH + gap + (hasChips ? chipH + gap : 0) + btnH;
        boolean tightSub = false;
        if (estTotal > paneH) {
            float k = Math.max(0.70f, (float) paneH / estTotal);
            hdrH = Math.max(Math.round(30f * dens), Math.round(hdrH * k));
            dispH = Math.max(Math.round(36f * dens), Math.round(dispH * k));
            chipH = Math.max(Math.round(34f * dens), Math.round(chipH * k));
            btnH = Math.max(Math.round(34f * dens), Math.round(btnH * k));
            gap = Math.max(Math.round(3f * dens), Math.round(gap * k));
            titlePx *= Math.max(0.84f, k);
            subPx *= Math.max(0.84f, k);
            btnTextPx *= Math.max(0.84f, k);
            if (k < 0.88f) {
                tightSub = true;
                subH = Math.round(subPx * 1.35f);
            }
        }

        int iconId = (mode == MODE_OTP) ? ClaudeIcon.LOCK : ClaudeIcon.KEY;
        buildHeaderRow(a, pane, paneW, dens, accent, hdrH, titlePx, subPx, Math.max(2, Math.round(gap * 0.6f)), iconId);

        subV = new TextView(a);
        subV.setTextColor(0xdde2e8f0);
        subV.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx);
        subV.setMaxLines(tightSub ? 1 : 2);
        subV.setEllipsize(TextUtils.TruncateAt.END);
        subV.setIncludeFontPadding(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = gap;
        pane.addView(subV, slp);

        // Crystal Input Card: +91 10-slot display in PHONE mode; 6 floating crystal tiles in OTP mode
        FrameLayout dispCard = new FrameLayout(a);
        if (mode == MODE_PHONE) {
            float dispRad = clamp(dispH * 0.28f, 11f * dens, 18f * dens);
            int rimRgb = ClaudeGloss.mix(accent, 0xff22d3ee, 0.50f) & 0x00ffffff;
            dispCard.setBackground(new ClaudeSet.CrystalGlassSheetDrawable(
                    new int[]{0x70060d1f, 0x580d182f}, dispRad, 0.80f, accent,
                    (0xCC << 24) | 0xffffff, (0x88 << 24) | rimRgb, (0xAA << 24) | rimRgb,
                    Math.max(1.2f, 1.25f * dens), false));
            int dPad = Math.round(clamp(paneW * 0.024f, 6f * dens, 12f * dens));
            dispCard.setPadding(dPad, Math.round(4f * dens), dPad, Math.round(4f * dens));
        }
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dispH);
        dlp.bottomMargin = gap;
        pane.addView(dispCard, dlp);

        // Phone 10-slot crystal display (5 + separator + 5)
        LinearLayout pRow = new LinearLayout(a);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setGravity(Gravity.CENTER_VERTICAL);
        phoneBoxV = pRow;

        int prePadH = Math.round(clamp(paneW * 0.022f, 6f * dens, 10f * dens));
        int prePadV = Math.round(clamp(dispH * 0.14f, 4f * dens, 8f * dens));
        phonePrefixV = new TextView(a);
        phonePrefixV.setText("+91");
        phonePrefixV.setTextColor(0xff7dd3fc);
        phonePrefixV.setTypeface(Typeface.DEFAULT_BOLD);
        phonePrefixV.setGravity(Gravity.CENTER);
        phonePrefixV.setTextSize(TypedValue.COMPLEX_UNIT_PX, clamp(dispH * 0.34f, 12f * dens, 18f * dens));
        phonePrefixV.setPadding(prePadH, prePadV, prePadH, prePadV);
        phonePrefixV.setIncludeFontPadding(false);
        GradientDrawable preBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x600284c7, 0x440369a1});
        preBg.setCornerRadius(clamp(dispH * 0.18f, 6f * dens, 10f * dens));
        preBg.setStroke(Math.max(1, Math.round(1.1f * dens)), 0x8838bdf8);
        phonePrefixV.setBackground(preBg);
        LinearLayout.LayoutParams ppreLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ppreLp.rightMargin = Math.round(clamp(paneW * 0.018f, 5f * dens, 9f * dens));
        pRow.addView(phonePrefixV, ppreLp);

        int midGap = Math.max(Math.round(5f * dens), Math.round(paneW * 0.022f));
        int slotGap = Math.max(2, Math.round(2.5f * dens));
        int slotH = Math.round(dispH * 0.72f);
        float cellTextPx = clamp(Math.min(slotH * 0.56f, (paneW - 95f * dens) / 14f), 13f * dens, 22f * dens);
        float cellRad = clamp(slotH * 0.20f, 5f * dens, 9f * dens);

        for (int i = 0; i < 10; i++) {
            TextView cell = new TextView(a);
            cell.setGravity(Gravity.CENTER);
            cell.setTextColor(Color.WHITE);
            cell.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            cell.setTextSize(TypedValue.COMPLEX_UNIT_PX, cellTextPx);
            cell.setIncludeFontPadding(false);
            cell.setPadding(0, 0, 0, 0);
            cell.setSingleLine(true);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setCornerRadius(cellRad);
            cell.setBackground(cbg);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, slotH, 1f);
            if (i == 4) clp.rightMargin = midGap;
            else if (i < 9) clp.rightMargin = slotGap;
            pRow.addView(cell, clp);
            digitSlotViews[i] = cell;
            digitSlotBgs[i] = cbg;
            digitSlotStates[i] = -1;
            digitSlotChars[i] = null;
        }
        dispCard.addView(pRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 6-tile standalone OTP crystal boxes
        LinearLayout oRow = new LinearLayout(a);
        oRow.setOrientation(LinearLayout.HORIZONTAL);
        oRow.setGravity(Gravity.CENTER);
        otpRowV = oRow;
        int otpGap = Math.max(Math.round(4f * dens), Math.round(paneW * 0.018f));
        int otpH = Math.round(dispH * 0.90f);
        float otpTextPx = clamp(otpH * 0.50f, 16f * dens, 26f * dens);
        float otpRad = clamp(otpH * 0.24f, 8f * dens, 14f * dens);
        for (int i = 0; i < 6; i++) {
            TextView slot = new TextView(a);
            slot.setGravity(Gravity.CENTER);
            slot.setTextColor(Color.WHITE);
            slot.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            slot.setTextSize(TypedValue.COMPLEX_UNIT_PX, otpTextPx);
            slot.setIncludeFontPadding(false);
            slot.setShadowLayer(4f, 0f, 1f, 0xaa000000);
            GradientDrawable sbg = new GradientDrawable();
            sbg.setCornerRadius(otpRad);
            slot.setBackground(sbg);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, otpH, 1f);
            if (i < 5) olp.rightMargin = otpGap;
            oRow.addView(slot, olp);
            otpSlotViews[i] = slot;
            otpSlotBgs[i] = sbg;
            otpSlotStates[i] = -1;
            otpSlotChars[i] = null;
        }
        dispCard.addView(oRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Fixed-lines status readout (never shifts chips or CTA row up/down during typing/errors)
        statusV = new TextView(a);
        statusV.setTextSize(TypedValue.COMPLEX_UNIT_PX, statusPx);
        statusV.setLines(2);
        statusV.setMaxLines(2);
        statusV.setEllipsize(TextUtils.TruncateAt.END);
        statusV.setIncludeFontPadding(false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.bottomMargin = gap;
        pane.addView(statusV, stlp);

        // Polished saved mobile chips with ClaudeOrb(KEY) + masked number + chevron
        chipViews.clear();
        if (hasChips) {
            LinearLayout chipRow = new LinearLayout(a);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            chipRow.setGravity(Gravity.CENTER_VERTICAL);
            chipRow.setClipChildren(false);
            chipRow.setClipToPadding(false);
            int maxChips = Math.min(2, saved.size());
            float chipRad = chipH / 2f;
            int chipOrbSz = Math.round(clamp(chipH * 0.68f, 20f * dens, 28f * dens));
            for (int i = 0; i < maxChips; i++) {
                final String num = saved.get(i);
                String label = "Use " + num.substring(0, 2) + "\u2022\u2022\u2022\u2022\u2022" + num.substring(7);
                LinearLayout chip = new LinearLayout(a);
                chip.setOrientation(LinearLayout.HORIZONTAL);
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setPadding(Math.round(8f * dens), 0, Math.round(12f * dens), 0);
                ClaudeDomeDrawable chipBg = new ClaudeDomeDrawable(0xcc0369a1, 0xcc0284c7, false, chipRad);
                chip.setBackground(chipBg);
                chip.setMinimumHeight(chipH);
                chip.setContentDescription(label);

                ClaudeOrb cOrb = new ClaudeOrb(a, ClaudeIcon.KEY, 0xff0ea5e9, 0xffffffff).passive();
                LinearLayout.LayoutParams colp = new LinearLayout.LayoutParams(chipOrbSz, chipOrbSz);
                colp.rightMargin = Math.round(7f * dens);
                chip.addView(cOrb, colp);

                TextView cTxt = new TextView(a);
                cTxt.setText(label);
                cTxt.setTextColor(Color.WHITE);
                cTxt.setTypeface(Typeface.DEFAULT_BOLD);
                cTxt.setSingleLine(true);
                cTxt.setEllipsize(TextUtils.TruncateAt.END);
                cTxt.setIncludeFontPadding(false);
                cTxt.setTextSize(TypedValue.COMPLEX_UNIT_PX, clamp(statusPx * 0.96f, 10.5f * dens, 14f * dens));
                cTxt.setShadowLayer(4f, 0f, 1f, 0xaa000000);
                chip.addView(cTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView chev = new TextView(a);
                chev.setText("\u203A");
                chev.setTextColor(0xe0e0f2fe);
                chev.setTypeface(Typeface.DEFAULT_BOLD);
                chev.setIncludeFontPadding(false);
                chev.setTextSize(TypedValue.COMPLEX_UNIT_PX, clamp(statusPx * 1.25f, 13f * dens, 17f * dens));
                chip.addView(chev, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                wireInteractiveView(chip, chipBg, chipRad, 200 + i);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        u5Loading = false;
                        localBusyUntil = 0L;
                        phoneBuf.setLength(0);
                        phoneBuf.append(num);
                        statusText = "";
                        statusError = false;
                        updateDynamicStatus();
                        if (primaryBtnV != null && !v.isInTouchMode()) primaryBtnV.requestFocus();
                    }
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, chipH, 1f);
                if (i < maxChips - 1) clp.rightMargin = Math.round(8f * dens);
                chipRow.addView(chip, clp);
                chipViews.add(chip);
            }
            LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            crlp.bottomMargin = gap;
            pane.addView(chipRow, crlp);
        }

        // Flexible spacer anchors CTA buttons neatly at the bottom
        View flex = new View(a);
        pane.addView(flex, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Primary & Secondary CTA Row
        LinearLayout actRow = new LinearLayout(a);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setClipChildren(false);
        actRow.setClipToPadding(false);

        int btnGap = Math.max(Math.round(6f * dens), Math.round(paneW * 0.025f));
        float btnRad = btnH / 2f;
        primaryBg = new ClaudeDomeDrawable(0x9c1e293b, 0x9c334155, false, btnRad);
        primaryBtnV = makeDomeButton(a, mode == MODE_OTP ? "Submit OTP" : "Get OTP", primaryBg, btnH, btnTextPx, dens, 100);
        primaryBtnV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mode == MODE_OTP) submitOtp(a);
                else submitPhone(a);
            }
        });

        if (mode == MODE_OTP) {
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, btnH, 1.28f);
            p1.rightMargin = btnGap;
            actRow.addView(primaryBtnV, p1);

            secondaryBg = new ClaudeDomeDrawable(0xff0284c7, 0xff2563eb, false, btnRad);
            secondaryBtnV = makeDomeButton(a, "Resend", secondaryBg, btnH, btnTextPx * 0.90f, dens, 101);
            secondaryBtnV.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { resendOtp(a); }
            });
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, btnH, 1.0f);
            p2.rightMargin = btnGap;
            actRow.addView(secondaryBtnV, p2);

            ClaudeDomeDrawable chBg = new ClaudeDomeDrawable(0xcc334155, 0xcc475569, false, btnRad);
            tertiaryBtnV = makeDomeButton(a, "Change", chBg, btnH, btnTextPx * 0.90f, dens, 102);
            tertiaryBtnV.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { backToPhone(a); }
            });
            actRow.addView(tertiaryBtnV, new LinearLayout.LayoutParams(0, btnH, 0.92f));
        } else {
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, btnH, 1.48f);
            p1.rightMargin = btnGap;
            actRow.addView(primaryBtnV, p1);

            secondaryBg = new ClaudeDomeDrawable(0xcc881337, 0xccbe123c, false, btnRad);
            secondaryBtnV = makeDomeButton(a, "Close", secondaryBg, btnH, btnTextPx * 0.94f, dens, 101);
            secondaryBtnV.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeAndDismiss(a); }
            });
            actRow.addView(secondaryBtnV, new LinearLayout.LayoutParams(0, btnH, 0.86f));
        }
        pane.addView(actRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void buildNumpadGrid(final Activity a, LinearLayout pane, int paneW, int paneH, float dens, int accent) {
        pane.setClipChildren(false);
        pane.setClipToPadding(false);

        int gridH = paneH;
        // Subtle tracked micro-header when keypad vertical room exceeds 220dp
        if (paneH >= Math.round(220f * dens)) {
            TextView kh = new TextView(a);
            kh.setText("KEYPAD");
            kh.setTextColor(0xbbe0f2fe);
            kh.setTypeface(Typeface.DEFAULT_BOLD);
            kh.setTextSize(TypedValue.COMPLEX_UNIT_PX, clamp(10.5f * dens, 9.5f * dens, 12.5f * dens));
            kh.setIncludeFontPadding(false);
            if (Build.VERSION.SDK_INT >= 21) kh.setLetterSpacing(0.10f);
            LinearLayout.LayoutParams khlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            khlp.bottomMargin = Math.round(5f * dens);
            pane.addView(kh, khlp);
            gridH = Math.max(100, paneH - Math.round(19f * dens));
        }

        int rowGap = Math.max(Math.round(5f * dens), Math.round(gridH * 0.020f));
        int colGap = Math.max(Math.round(5f * dens), Math.round(paneW * 0.020f));
        int rowHApprox = Math.max(36, (gridH - 3 * rowGap) / 4);
        int colWApprox = Math.max(48, (paneW - 2 * colGap) / 3);
        float keyTextPx = clamp(Math.min(rowHApprox * 0.42f, colWApprox * 0.34f), 15f * dens, 30f * dens);
        float t9TextPx = clamp(keyTextPx * 0.38f, 8.5f * dens, 11.5f * dens);
        float subKeyTextPx = clamp(keyTextPx * 0.62f, 11.5f * dens, 21f * dens);
        float cornerR = clamp(Math.min(rowHApprox, colWApprox) * 0.24f, 12f * dens, 24f * dens);
        boolean showT9 = rowHApprox >= Math.round(42f * dens);

        int sapC1 = (0xdc << 24) | (ClaudeGloss.mix(0xff14203b, accent, 0.16f) & 0x00ffffff);
        int sapC2 = (0xdc << 24) | (ClaudeGloss.mix(0xff1e3364, accent, 0.24f) & 0x00ffffff);

        String[] labels = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "Clear", "0", "\u232B"};
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (r < 3) rlp.bottomMargin = rowGap;
            pane.addView(row, rlp);

            for (int c = 0; c < 3; c++) {
                final int idx = r * 3 + c;
                boolean isClear = (idx == 9);
                boolean isDel = (idx == 11);
                int c1 = isClear ? 0xd89f1239 : isDel ? 0xd85b21b6 : sapC1;
                int c2 = isClear ? 0xd8e11d48 : isDel ? 0xd87c3aed : sapC2;
                ClaudeDomeDrawable bg = new ClaudeDomeDrawable(c1, c2, false, cornerR);

                View keyView;
                String sub = T9_SUB[idx];
                if (showT9 && !sub.isEmpty()) {
                    LinearLayout cell = new LinearLayout(a);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setBackground(bg);

                    TextView topL = new TextView(a);
                    topL.setText(labels[idx]);
                    topL.setTextColor(Color.WHITE);
                    topL.setTypeface(Typeface.DEFAULT_BOLD);
                    topL.setGravity(Gravity.CENTER);
                    topL.setIncludeFontPadding(false);
                    topL.setTextSize(TypedValue.COMPLEX_UNIT_PX, keyTextPx * 0.92f);
                    topL.setShadowLayer(4f, 0f, 1.5f, 0xaa000000);
                    cell.addView(topL, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    TextView subL = new TextView(a);
                    subL.setText(sub);
                    subL.setTextColor(0x99bae6fd);
                    subL.setTypeface(Typeface.DEFAULT_BOLD);
                    subL.setGravity(Gravity.CENTER);
                    subL.setIncludeFontPadding(false);
                    if (Build.VERSION.SDK_INT >= 21) subL.setLetterSpacing(0.10f);
                    subL.setTextSize(TypedValue.COMPLEX_UNIT_PX, t9TextPx);
                    LinearLayout.LayoutParams sllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    sllp.topMargin = Math.max(1, Math.round(1f * dens));
                    cell.addView(subL, sllp);

                    cell.setContentDescription(labels[idx]);
                    wireInteractiveView(cell, bg, cornerR, idx);
                    keyView = cell;
                } else {
                    TextView keyV = makeDomeButton(a, labels[idx], bg, ViewGroup.LayoutParams.MATCH_PARENT,
                            (isClear ? subKeyTextPx : keyTextPx), dens, idx);
                    wireInteractiveView(keyV, bg, cornerR, idx);
                    keyView = keyV;
                }

                keyView.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (idx <= 8) appendDigit(a, idx + 1);
                        else if (idx == 10) appendDigit(a, 0);
                        else if (idx == 9) clearBuf();
                        else backspace();
                    }
                });
                digitKeyViews[idx] = keyView;
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < 2) klp.rightMargin = colGap;
                row.addView(keyView, klp);
            }
        }
    }

    private static void buildFttxUi(
            final Activity a, LinearLayout panel, int innerW, int innerH, float dens, int accent, int shortPx) {

        float titlePx = clamp(Math.min(innerH * 0.068f, shortPx * 0.042f), 15f * dens, 26f * dens);
        float subPx = clamp(titlePx * 0.56f, 10.5f * dens, 15f * dens);
        float btnTextPx = clamp(subPx * 1.06f, 11.5f * dens, 16.5f * dens);
        int hdrH = Math.round(clamp(innerH * 0.11f, 34f * dens, 46f * dens));
        int btnH = Math.round(clamp(innerH * 0.115f, 38f * dens, 50f * dens));
        int gap = Math.round(clamp(innerH * 0.020f, 5f * dens, 10f * dens));

        buildHeaderRow(a, panel, innerW, dens, accent, hdrH, titlePx, subPx, Math.round(gap * 0.6f), ClaudeIcon.DISH);

        subV = new TextView(a);
        subV.setText("Multiple JioFiber / JioAirFiber connections found. Tap or press OK to send OTP:");
        subV.setTextColor(0xdde2e8f0);
        subV.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx);
        subV.setMaxLines(2);
        subV.setEllipsize(TextUtils.TruncateAt.END);
        subV.setIncludeFontPadding(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = gap;
        panel.addView(subV, slp);

        statusV = new TextView(a);
        statusV.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx * 0.95f);
        statusV.setMaxLines(2);
        statusV.setIncludeFontPadding(false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.bottomMargin = gap;
        panel.addView(statusV, stlp);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(true);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        int cardPadH = Math.round(14f * dens);
        int cardPadV = Math.round(10f * dens);
        int cardGap = Math.round(8f * dens);
        int cOrbSz = Math.round(clamp(32f * dens, 26f * dens, 38f * dens));
        final List<View> fttxCards = new ArrayList<View>();

        for (int i = 0; i < fttxItems.size(); i++) {
            final Object item = fttxItems.get(i);
            String type = invokeStr(item, "getConnectionType");
            String name = invokeStr(item, "getFirstName");
            String fln = invokeStr(item, "getFlnNumber");
            String idVal = invokeStr(item, "getIdentifierValue");
            if (type.isEmpty()) type = "JioFiber";
            String headline = name.isEmpty() ? type : (type + "  \u2022  " + name);
            String detail = !fln.isEmpty() ? fln : idVal;

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(cardPadH, cardPadV, cardPadH, cardPadV);
            ClaudeDomeDrawable cbg = new ClaudeDomeDrawable(0xd014203b, 0xd01e3364, false, 16f * dens);
            card.setBackground(cbg);
            wireInteractiveView(card, cbg, 16f * dens, 300 + i);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectFttx(a, item); }
            });

            ClaudeOrb cOrb = new ClaudeOrb(a, ClaudeIcon.DISH, accent | 0xff000000, 0xffffffff).passive();
            LinearLayout.LayoutParams col = new LinearLayout.LayoutParams(cOrbSz, cOrbSz);
            col.rightMargin = Math.round(10f * dens);
            card.addView(cOrb, col);

            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = new TextView(a);
            t1.setText(headline);
            t1.setTextColor(Color.WHITE);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx * 1.12f);
            t1.setSingleLine(true);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(t1);

            if (!detail.isEmpty()) {
                TextView t2 = new TextView(a);
                t2.setText(detail);
                t2.setTextColor(0xff93c5fd);
                t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx * 0.94f);
                t2.setSingleLine(true);
                t2.setEllipsize(TextUtils.TruncateAt.END);
                mid.addView(t2);
            }
            card.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(a);
            badge.setText("Send OTP \u203A");
            badge.setTextColor(0xff6ee7b7);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx * 0.90f);
            badge.setSingleLine(true);
            card.addView(badge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = cardGap;
            list.addView(card, clp);
            fttxCards.add(card);
        }
        sv.addView(list);
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        svlp.bottomMargin = gap;
        panel.addView(sv, svlp);

        ClaudeDomeDrawable backBg = new ClaudeDomeDrawable(0xcc334155, 0xcc475569, false, btnH / 2f);
        primaryBg = backBg;
        primaryBtnV = makeDomeButton(a, "\u2039  Back to Mobile Number", backBg, btnH, btnTextPx, dens, 100);
        primaryBtnV.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { backToPhone(a); }
        });
        panel.addView(primaryBtnV, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, btnH));

        int closeId = closeOrbV != null ? closeOrbV.getId() : View.NO_ID;
        for (int i = 0; i < fttxCards.size(); i++) {
            View cur = fttxCards.get(i);
            int upId = (i == 0) ? (closeId != View.NO_ID ? closeId : primaryBtnV.getId()) : fttxCards.get(i - 1).getId();
            int dnId = (i == fttxCards.size() - 1) ? primaryBtnV.getId() : fttxCards.get(i + 1).getId();
            cur.setNextFocusUpId(upId);
            cur.setNextFocusDownId(dnId);
            cur.setNextFocusLeftId(cur.getId());
            cur.setNextFocusRightId(cur.getId());
        }
        if (!fttxCards.isEmpty()) {
            primaryBtnV.setNextFocusUpId(fttxCards.get(fttxCards.size() - 1).getId());
            primaryBtnV.setNextFocusDownId(fttxCards.get(0).getId());
            if (closeOrbV != null) {
                closeOrbV.setNextFocusDownId(fttxCards.get(0).getId());
                closeOrbV.setNextFocusUpId(primaryBtnV.getId());
            }
        } else {
            primaryBtnV.setNextFocusUpId(closeId != View.NO_ID ? closeId : primaryBtnV.getId());
            primaryBtnV.setNextFocusDownId(closeId != View.NO_ID ? closeId : primaryBtnV.getId());
            if (closeOrbV != null) {
                closeOrbV.setNextFocusDownId(primaryBtnV.getId());
                closeOrbV.setNextFocusUpId(primaryBtnV.getId());
            }
        }
        primaryBtnV.setNextFocusLeftId(primaryBtnV.getId());
        primaryBtnV.setNextFocusRightId(primaryBtnV.getId());
    }

    private static TextView makeDomeButton(
            Activity a, String label, ClaudeDomeDrawable bg, int h, float textPx, float dens, int tagId) {
        TextView b = new TextView(a);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setIncludeFontPadding(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx);
        b.setShadowLayer(4f, 0f, 1.5f, 0xaa000000);
        int ph = Math.max(4, Math.round(8f * dens));
        b.setPadding(ph, 0, ph, 0);
        b.setBackground(bg);
        if (h > 0) b.setMinimumHeight(h);
        wireInteractiveView(b, bg, h > 0 ? h / 2f : 20f * dens, tagId);
        return b;
    }

    private static void wireInteractiveView(final View v, final ClaudeDomeDrawable bg, final float cornerRad, int tagId) {
        v.setId(View.generateViewId());
        v.setTag(Integer.valueOf(tagId));
        v.setClickable(true);
        v.setFocusable(true);
        v.setFocusableInTouchMode(false);
        final ClaudeSet.RfRingDrawable ring = Build.VERSION.SDK_INT >= 23
                ? new ClaudeSet.RfRingDrawable(cornerRad, Math.max(3, Math.round(3f * uiDensity)), false)
                : null;
        if (Build.VERSION.SDK_INT >= 23) v.setForeground(ring);

        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View view, boolean hasFocus) {
                if (bg != null) bg.setFocused(hasFocus);
                if (ring != null) ring.setFocused(hasFocus);
                view.animate().cancel();
                view.animate().scaleX(hasFocus ? 1.035f : 1.0f).scaleY(hasFocus ? 1.035f : 1.0f).setDuration(100).start();
                if (Build.VERSION.SDK_INT >= 21) view.setElevation(hasFocus ? 16f : 6f);
            }
        });
        // Never shrink View scale on ACTION_DOWN — hitbox stays fixed under fingertips on mobile & tablet
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    if (bg != null) bg.setPressed(true);
                    if (Build.VERSION.SDK_INT >= 21) view.setElevation(2f);
                } else if (act == MotionEvent.ACTION_MOVE) {
                    if (bg != null) {
                        float slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
                        boolean inside = ev.getX() >= -slop && ev.getY() >= -slop
                                && ev.getX() <= view.getWidth() + slop && ev.getY() <= view.getHeight() + slop;
                        bg.setPressed(inside);
                    }
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (bg != null) bg.setPressed(false);
                    if (Build.VERSION.SDK_INT >= 21) view.setElevation(view.hasFocus() ? 16f : 6f);
                }
                return false;
            }
        });
        v.setOnHoverListener(new View.OnHoverListener() {
            @Override public boolean onHover(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_HOVER_ENTER) {
                    if (bg != null) bg.setHovered(true);
                    if (Build.VERSION.SDK_INT >= 21) view.setElevation(12f);
                } else if (act == MotionEvent.ACTION_HOVER_EXIT) {
                    if (bg != null) bg.setHovered(false);
                    if (Build.VERSION.SDK_INT >= 21) view.setElevation(view.hasFocus() ? 16f : 6f);
                }
                return false;
            }
        });
        v.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View view, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    if (bg != null) bg.setPressed(event.getAction() == KeyEvent.ACTION_DOWN);
                    if (event.getAction() == KeyEvent.ACTION_UP && event.getRepeatCount() == 0) {
                        view.performClick();
                    }
                    return true;
                }
                return false;
            }
        });
    }

    private static void wireFocusGraph() {
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 3; c++) {
                View k = digitKeyViews[r * 3 + c];
                if (k == null) continue;
                int up = (r > 0 && digitKeyViews[(r - 1) * 3 + c] != null) ? digitKeyViews[(r - 1) * 3 + c].getId()
                        : (closeOrbV != null ? closeOrbV.getId() : k.getId());
                int dn = (r < 3 && digitKeyViews[(r + 1) * 3 + c] != null) ? digitKeyViews[(r + 1) * 3 + c].getId()
                        : (primaryBtnV != null ? primaryBtnV.getId() : k.getId());
                int rt = (c < 2 && digitKeyViews[r * 3 + c + 1] != null) ? digitKeyViews[r * 3 + c + 1].getId() : k.getId();
                int lf;
                if (c > 0 && digitKeyViews[r * 3 + c - 1] != null) {
                    lf = digitKeyViews[r * 3 + c - 1].getId();
                } else if (r == 0 && closeOrbV != null) {
                    lf = closeOrbV.getId();
                } else if (r == 1 && !chipViews.isEmpty()) {
                    lf = chipViews.get(chipViews.size() - 1).getId();
                } else if (r >= 2 && primaryBtnV != null) {
                    lf = primaryBtnV.getId();
                } else {
                    lf = k.getId();
                }
                k.setNextFocusUpId(up);
                k.setNextFocusDownId(dn);
                k.setNextFocusLeftId(lf);
                k.setNextFocusRightId(rt);
            }
        }
        int firstKeyId = digitKeyViews[0] != null ? digitKeyViews[0].getId() : View.NO_ID;
        int row3LeftId = digitKeyViews[9] != null ? digitKeyViews[9].getId() : firstKeyId;
        int firstChipId = !chipViews.isEmpty() ? chipViews.get(0).getId() : View.NO_ID;
        int topTargetId = firstChipId != View.NO_ID ? firstChipId : (closeOrbV != null ? closeOrbV.getId() : row3LeftId);

        if (closeOrbV != null) {
            closeOrbV.setNextFocusDownId(firstChipId != View.NO_ID ? firstChipId : (primaryBtnV != null ? primaryBtnV.getId() : closeOrbV.getId()));
            closeOrbV.setNextFocusUpId(closeOrbV.getId());
            closeOrbV.setNextFocusLeftId(closeOrbV.getId());
            closeOrbV.setNextFocusRightId(firstKeyId != View.NO_ID ? firstKeyId : closeOrbV.getId());
        }
        for (int i = 0; i < chipViews.size(); i++) {
            View ch = chipViews.get(i);
            ch.setNextFocusUpId(closeOrbV != null ? closeOrbV.getId() : ch.getId());
            ch.setNextFocusDownId(primaryBtnV != null ? primaryBtnV.getId() : (row3LeftId != View.NO_ID ? row3LeftId : ch.getId()));
            ch.setNextFocusLeftId(i > 0 ? chipViews.get(i - 1).getId() : ch.getId());
            ch.setNextFocusRightId(i + 1 < chipViews.size() ? chipViews.get(i + 1).getId()
                    : (firstKeyId != View.NO_ID ? firstKeyId : ch.getId()));
        }
        if (primaryBtnV != null) {
            primaryBtnV.setNextFocusUpId(topTargetId != View.NO_ID ? topTargetId : primaryBtnV.getId());
            primaryBtnV.setNextFocusDownId(row3LeftId != View.NO_ID ? row3LeftId : primaryBtnV.getId());
            primaryBtnV.setNextFocusLeftId(primaryBtnV.getId());
            primaryBtnV.setNextFocusRightId(secondaryBtnV != null ? secondaryBtnV.getId() : (firstKeyId != View.NO_ID ? firstKeyId : primaryBtnV.getId()));
        }
        if (secondaryBtnV != null) {
            secondaryBtnV.setNextFocusUpId(topTargetId != View.NO_ID ? topTargetId : secondaryBtnV.getId());
            secondaryBtnV.setNextFocusDownId(row3LeftId != View.NO_ID ? row3LeftId : secondaryBtnV.getId());
            secondaryBtnV.setNextFocusLeftId(primaryBtnV != null ? primaryBtnV.getId() : secondaryBtnV.getId());
            secondaryBtnV.setNextFocusRightId(tertiaryBtnV != null ? tertiaryBtnV.getId() : (firstKeyId != View.NO_ID ? firstKeyId : secondaryBtnV.getId()));
        }
        if (tertiaryBtnV != null) {
            tertiaryBtnV.setNextFocusUpId(topTargetId != View.NO_ID ? topTargetId : tertiaryBtnV.getId());
            tertiaryBtnV.setNextFocusDownId(row3LeftId != View.NO_ID ? row3LeftId : tertiaryBtnV.getId());
            tertiaryBtnV.setNextFocusLeftId(secondaryBtnV != null ? secondaryBtnV.getId() : tertiaryBtnV.getId());
            tertiaryBtnV.setNextFocusRightId(firstKeyId != View.NO_ID ? firstKeyId : tertiaryBtnV.getId());
        }
    }

    private static void restoreOrInitFocus(int prevTag) {
        if (root == null) return;
        if (prevTag >= 0) {
            View match = findByTag(root, Integer.valueOf(prevTag));
            if (match != null && match.isFocusable() && match.requestFocus()) return;
        }
        if (mode == MODE_FTTX) {
            View card = findByTag(root, Integer.valueOf(300));
            if (card != null && card.requestFocus()) return;
        }
        if (digitKeyViews[0] != null && digitKeyViews[0].requestFocus()) return;
        if (primaryBtnV != null) primaryBtnV.requestFocus();
    }

    private static View findByTag(View v, Object tag) {
        if (v == null) return null;
        if (tag.equals(v.getTag())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findByTag(g.getChildAt(i), tag);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void updateUiTexts(Activity a) {
        if (titleV == null || subV == null) {
            updateDynamicStatus();
            return;
        }
        String tStr = "JioTV+ Sign In";
        String sStr = "Enter your 10-digit Jio mobile or JioFiber number";
        String pStr = "STEP 1/2";
        if (mode == MODE_OTP) {
            tStr = "Verify OTP";
            String masked = maskPhone(phoneBuf.length() > 0 ? phoneBuf.toString() : activeIdentifier);
            sStr = masked.isEmpty() ? "Enter the 6-digit OTP sent to your registered mobile"
                    : "Enter the 6-digit OTP sent to " + masked;
            pStr = "STEP 2/2";
        } else if (mode == MODE_FTTX) {
            tStr = "Select Connection";
            sStr = "Multiple JioFiber / JioAirFiber connections found. Tap or press OK to send OTP:";
            pStr = "CONNECTIONS";
        }
        if (!tStr.equals(lastTitleText)) { lastTitleText = tStr; titleV.setText(tStr); }
        if (!sStr.equals(lastSubText)) { lastSubText = sStr; subV.setText(sStr); }
        if (stepPillV != null && !pStr.equals(lastStepText)) { lastStepText = pStr; stepPillV.setText(pStr); }
        if (phoneBoxV != null) {
            int want = mode == MODE_PHONE ? View.VISIBLE : View.GONE;
            if (phoneBoxV.getVisibility() != want) phoneBoxV.setVisibility(want);
        }
        if (otpRowV != null) {
            int want = mode == MODE_OTP ? View.VISIBLE : View.GONE;
            if (otpRowV.getVisibility() != want) otpRowV.setVisibility(want);
        }
        updateDynamicStatus();
        updateResendLabel();
    }

    private static void updateDynamicStatus() {
        int stroke1 = Math.max(1, Math.round(1.1f * uiDensity));
        int stroke2 = Math.max(2, Math.round(1.8f * uiDensity));

        if (mode == MODE_PHONE) {
            int len = phoneBuf.length();
            boolean full = len == 10;
            StringBuilder fmt = new StringBuilder();
            for (int i = 0; i < 10; i++) {
                if (i == 5) fmt.append(' ');
                String ch = i < len ? String.valueOf(phoneBuf.charAt(i)) : (i == len ? "_" : "\u2022");
                fmt.append(i < len ? phoneBuf.charAt(i) : '_');
                TextView cell = digitSlotViews[i];
                GradientDrawable bg = digitSlotBgs[i];
                if (cell != null && bg != null) {
                    int state = (i < len) ? (full ? 3 : 2) : (i == len ? 1 : 0);
                    if (!ch.equals(digitSlotChars[i])) {
                        digitSlotChars[i] = ch;
                        cell.setText(ch);
                    }
                    if (digitSlotStates[i] != state) {
                        digitSlotStates[i] = state;
                        if (state == 3) {
                            cell.setTextColor(0xffa7f3d0);
                            bg.setColor(0x40059669);
                            bg.setStroke(stroke1, 0xcc34d399);
                        } else if (state == 2) {
                            cell.setTextColor(Color.WHITE);
                            bg.setColor(0x520ea5e9);
                            bg.setStroke(stroke1, 0xaa7dd3fc);
                        } else if (state == 1) {
                            cell.setTextColor(0xff67e8f9);
                            bg.setColor(0x360891b2);
                            bg.setStroke(stroke2, 0xff22d3ee);
                        } else {
                            cell.setTextColor(0x58cbd5e1);
                            bg.setColor(0x280f172a);
                            bg.setStroke(stroke1, 0x3cffffff);
                        }
                    }
                }
            }
            String desc = "+91 " + fmt.toString();
            if (phoneBoxV != null && !desc.equals(lastPhoneDesc)) {
                lastPhoneDesc = desc;
                phoneBoxV.setContentDescription(desc);
            }
        }
        if (mode == MODE_OTP) {
            int len = otpBuf.length();
            boolean full = len == 6;
            for (int i = 0; i < 6; i++) {
                TextView slot = otpSlotViews[i];
                GradientDrawable bg = otpSlotBgs[i];
                if (slot == null || bg == null) continue;
                String ch = i < len ? String.valueOf(otpBuf.charAt(i)) : "\u2022";
                int state = (i < len) ? (full ? 3 : 2) : (i == len ? 1 : 0);
                if (!ch.equals(otpSlotChars[i])) {
                    otpSlotChars[i] = ch;
                    slot.setText(ch);
                }
                if (otpSlotStates[i] != state) {
                    otpSlotStates[i] = state;
                    if (state == 3) {
                        slot.setTextColor(0xffa7f3d0);
                        bg.setColor(0x55065f46);
                        bg.setStroke(stroke2, 0xff34d399);
                    } else if (state == 2) {
                        slot.setTextColor(Color.WHITE);
                        bg.setColor(0x641e3a8a);
                        bg.setStroke(stroke1, 0xcc7dd3fc);
                    } else if (state == 1) {
                        slot.setTextColor(0xff67e8f9);
                        bg.setColor(0x54083344);
                        bg.setStroke(stroke2, 0xff22d3ee);
                    } else {
                        slot.setTextColor(0x66e2e8f0);
                        bg.setColor(0x40091124);
                        bg.setStroke(stroke1, 0x52ffffff);
                    }
                }
            }
        }
        if (statusV != null) {
            String nextSt = "";
            int nextCol = 0xbbcbd5e1;
            if (statusText != null && !statusText.isEmpty()) {
                nextSt = statusText;
                nextCol = statusError ? 0xfffbbf24 : 0xff67e8f9;
            } else if (mode == MODE_PHONE) {
                nextSt = phoneBuf.length() == 10 ? "Ready \u2014 tap Get OTP or press Enter" : (10 - phoneBuf.length()) + " digits remaining";
                nextCol = phoneBuf.length() == 10 ? 0xff6ee7b7 : 0xbbcbd5e1;
            } else if (mode == MODE_OTP) {
                nextSt = otpBuf.length() == 6 ? "Ready \u2014 tap Submit OTP or press Enter" : (6 - otpBuf.length()) + " OTP digits remaining";
                nextCol = otpBuf.length() == 6 ? 0xff6ee7b7 : 0xbbcbd5e1;
            }
            if (!nextSt.equals(lastStatusRendered)) {
                lastStatusRendered = nextSt;
                statusV.setText(nextSt);
            }
            if (nextCol != lastStatusColor) {
                lastStatusColor = nextCol;
                statusV.setTextColor(nextCol);
            }
            int wantVis = nextSt.isEmpty() ? View.INVISIBLE : View.VISIBLE;
            if (statusV.getVisibility() != wantVis) statusV.setVisibility(wantVis);
        }

        boolean ready = !u5Loading && ((mode == MODE_PHONE && phoneBuf.length() == 10) || (mode == MODE_OTP && otpBuf.length() == 6));
        int nextPState = (mode == MODE_FTTX) ? 3 : (u5Loading ? 2 : (ready ? 1 : 0));
        if (primaryBg != null && nextPState != lastPrimaryState) {
            lastPrimaryState = nextPState;
            if (nextPState == 3) {
                primaryBg.setAurora(false, 0f);
                primaryBg.setColors(0xcc334155, 0xcc475569);
            } else if (nextPState == 2) {
                primaryBg.setAurora(false, 0f);
                primaryBg.setColors(0xff0e7490, 0xff0891b2);
            } else if (nextPState == 1) {
                primaryBg.setColors(0xff059669, 0xff10b981);
                primaryBg.setAurora(true, 0.25f);
            } else {
                primaryBg.setAurora(false, 0f);
                primaryBg.setColors(0xa81e293b, 0xa8334155);
            }
        }
        if (primaryBtnV != null && mode != MODE_FTTX) {
            String nextBtnTxt = u5Loading
                    ? (mode == MODE_OTP ? "Verifying..." : "Sending...")
                    : (mode == MODE_OTP ? "Submit OTP" : "Get OTP");
            if (!nextBtnTxt.equals(lastPrimaryText)) {
                lastPrimaryText = nextBtnTxt;
                primaryBtnV.setText(nextBtnTxt);
            }
        }
    }

    private static void updateResendLabel() {
        if (mode != MODE_OTP || secondaryBtnV == null) return;
        long now = SystemClock.uptimeMillis();
        long remSec = resendUntilMs > now ? ((resendUntilMs - now + 999L) / 1000L) : 0L;
        if (remSec == lastResendShownSec) return;
        lastResendShownSec = remSec;
        if (remSec > 0L) {
            secondaryBtnV.setText("Resend (" + remSec + "s)");
            if (secondaryBg != null) secondaryBg.setColors(0x881e293b, 0x88334155);
        } else {
            secondaryBtnV.setText("Resend OTP");
            if (secondaryBg != null) secondaryBg.setColors(0xff0284c7, 0xff2563eb);
        }
    }

    // ---------------------------------------------------------------- digit & auth actions
    private static void appendDigit(Activity a, int d) {
        if (d < 0 || d > 9 || mode == MODE_FTTX) return;
        if (u5Loading && SystemClock.uptimeMillis() >= localBusyUntil) {
            u5Loading = false;
            localBusyUntil = 0L;
        }
        if (u5Loading) return;
        if (mode == MODE_PHONE) {
            if (phoneBuf.length() < 10) {
                phoneBuf.append((char) ('0' + d));
                if (statusError) { statusText = ""; statusError = false; }
                updateDynamicStatus();
                if (phoneBuf.length() == 10 && lastInputWasTyping && primaryBtnV != null) {
                    primaryBtnV.requestFocus();
                }
            }
        } else if (mode == MODE_OTP) {
            if (otpBuf.length() < 6) {
                otpBuf.append((char) ('0' + d));
                if (statusError) { statusText = ""; statusError = false; }
                updateDynamicStatus();
                if (otpBuf.length() == 6 && lastInputWasTyping && primaryBtnV != null) {
                    primaryBtnV.requestFocus();
                }
            }
        }
    }

    private static void backspace() {
        if (mode == MODE_FTTX) return;
        if (u5Loading && SystemClock.uptimeMillis() >= localBusyUntil) {
            u5Loading = false;
            localBusyUntil = 0L;
        }
        if (u5Loading) return;
        StringBuilder b = (mode == MODE_OTP) ? otpBuf : phoneBuf;
        if (b.length() > 0) {
            b.deleteCharAt(b.length() - 1);
            if (statusError) { statusText = ""; statusError = false; }
            updateDynamicStatus();
        }
    }

    private static void clearBuf() {
        if (mode == MODE_FTTX) return;
        // Clear always cancels stale local lockouts so users are never stuck
        u5Loading = false;
        localBusyUntil = 0L;
        StringBuilder b = (mode == MODE_OTP) ? otpBuf : phoneBuf;
        b.setLength(0);
        statusText = "";
        statusError = false;
        updateDynamicStatus();
    }

    private static void submitPhone(final Activity a) {
        if (u5Loading && SystemClock.uptimeMillis() < localBusyUntil) return;
        u5Loading = false;
        final String mobile = phoneBuf.toString();
        if (mobile.length() != 10) {
            statusText = "Please enter a complete 10-digit mobile number";
            statusError = true;
            updateDynamicStatus();
            return;
        }
        rememberMobile(a, mobile);
        Object u5 = ClaudeX.getU5Safe();
        if (u5 == null) {
            statusText = "Jio service initializing, retrying...";
            statusError = false;
            updateDynamicStatus();
            H.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!isShowing() || ClaudeX.actDeadSafe(a)) return;
                    Object retryU5 = ClaudeX.getU5Safe();
                    if (retryU5 != null) {
                        invokeSendOtp(a, retryU5, mobile);
                    } else {
                        statusText = "Service unavailable \u2014 opening web OTP fallback";
                        statusError = true;
                        updateDynamicStatus();
                        hide();
                        ClaudeX.showJioLogin(a);
                    }
                }
            }, 450L);
            return;
        }
        invokeSendOtp(a, u5, mobile);
    }

    private static void invokeSendOtp(Activity a, Object u5, String mobile) {
        try {
            localBusyUntil = SystemClock.uptimeMillis() + 2500L;
            u5Loading = true;
            statusText = "Sending OTP to +91 " + mobile + "...";
            statusError = false;
            updateDynamicStatus();
            Method x3 = u5.getClass().getMethod("x3", u5.getClass(), String.class);
            x3.invoke(null, u5, mobile);
        } catch (Throwable e) {
            localBusyUntil = 0L;
            u5Loading = false;
            statusText = "OTP request failed: " + errMessage(e);
            statusError = true;
            updateDynamicStatus();
        }
    }

    private static void selectFttx(Activity a, Object item) {
        if (item == null || (u5Loading && SystemClock.uptimeMillis() < localBusyUntil)) return;
        u5Loading = false;
        Object u5 = ClaudeX.getU5Safe();
        if (u5 == null) return;
        try {
            localBusyUntil = SystemClock.uptimeMillis() + 2500L;
            u5Loading = true;
            statusText = "Sending OTP to selected connection...";
            statusError = false;
            updateDynamicStatus();
            Method y3 = u5.getClass().getMethod("y3", u5.getClass(), item.getClass());
            y3.invoke(null, u5, item);
        } catch (Throwable e) {
            localBusyUntil = 0L;
            u5Loading = false;
            statusText = "Failed to select connection: " + errMessage(e);
            statusError = true;
            updateDynamicStatus();
        }
    }

    private static void submitOtp(Activity a) {
        if (u5Loading && SystemClock.uptimeMillis() < localBusyUntil) return;
        u5Loading = false;
        String otp = otpBuf.toString();
        if (otp.length() != 6) {
            statusText = "Please enter all 6 OTP digits";
            statusError = true;
            updateDynamicStatus();
            return;
        }
        Object u5 = ClaudeX.getU5Safe();
        if (u5 == null) return;
        String id = !activeIdentifier.isEmpty() ? activeIdentifier : phoneBuf.toString();
        try {
            otpSubmittedInSession = true;
            localBusyUntil = SystemClock.uptimeMillis() + 3000L;
            u5Loading = true;
            statusText = "Verifying OTP...";
            statusError = false;
            updateDynamicStatus();
            Method q4 = u5.getClass().getMethod("q4", u5.getClass(), String.class, String.class, String.class);
            q4.invoke(null, u5, id, otp, ClaudeX.getOrCreateJioDeviceIdSafe(a));
        } catch (Throwable e) {
            localBusyUntil = 0L;
            u5Loading = false;
            statusText = "OTP verification error: " + errMessage(e);
            statusError = true;
            updateDynamicStatus();
        }
    }

    private static void resendOtp(Activity a) {
        if (u5Loading && SystemClock.uptimeMillis() < localBusyUntil) return;
        u5Loading = false;
        if (resendUntilMs > SystemClock.uptimeMillis()) return;
        Object u5 = ClaudeX.getU5Safe();
        if (u5 == null) return;
        otpBuf.setLength(0);
        lastSeenOtpErr = null;
        resendUntilMs = SystemClock.uptimeMillis() + 30000L;
        lastResendShownSec = -1L;
        updateResendLabel();
        try {
            Object p2 = u5.getClass().getField("p2").get(u5);
            Object selFttx = p2 != null ? p2.getClass().getMethod("getValue").invoke(p2) : null;
            if (selFttx != null) {
                selectFttx(a, selFttx);
                return;
            }
        } catch (Throwable ignore) {}
        String mobile = phoneBuf.length() == 10 ? phoneBuf.toString() : readU5Phone(u5);
        if (mobile != null && mobile.matches("[0-9]{10}")) {
            invokeSendOtp(a, u5, mobile);
        } else {
            backToPhone(a);
        }
    }

    private static void backToPhone(Activity a) {
        Object u5 = ClaudeX.getU5Safe();
        if (u5 != null) {
            try { u5.getClass().getMethod("i3").invoke(u5); } catch (Throwable ignore) {}
        }
        otpBuf.setLength(0);
        statusText = "";
        statusError = false;
        u5Loading = false;
        localBusyUntil = 0L;
        lastSeenOtpErr = null;
        mode = MODE_PHONE;
        sync(a);
    }

    private static void closeAndDismiss(Activity a) {
        ClaudeX.cancelPromptLogin();
        explicitOpen = false;
        otpSubmittedInSession = false;
        resetBuffers();
        ClaudeX.closeNativeLogin(a);
        hide();
        if (a != null && ClaudeMode.cur == 0 && !ClaudeHome.showing()) {
            ClaudeHome.show(a);
        }
    }

    // ---------------------------------------------------------------- key & back handling
    static boolean handleBack(Activity a) {
        if (!isShowing()) return false;
        if (mode == MODE_OTP || mode == MODE_FTTX) {
            backToPhone(a);
        } else {
            closeAndDismiss(a);
        }
        return true;
    }

    static boolean handleKey(Activity a, KeyEvent e) {
        if (!isShowing() || e == null) return false;
        int k = e.getKeyCode();
        int act = e.getAction();
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN
                || k == KeyEvent.KEYCODE_VOLUME_MUTE || k == KeyEvent.KEYCODE_HOME) {
            return false;
        }
        if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
            if (act == KeyEvent.ACTION_DOWN) return true;
            if (act == KeyEvent.ACTION_UP) return handleBack(a);
            return true;
        }
        int digit = decodeDigit(k);
        if (digit >= 0) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                lastInputWasTyping = true;
                appendDigit(a, digit);
                int idx = (digit == 0) ? 10 : (digit - 1);
                pulseKey(digitKeyViews[idx]);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                lastInputWasTyping = true;
                backspace();
                pulseKey(digitKeyViews[11]);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_CLEAR) {
            if (act == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                lastInputWasTyping = true;
                clearBuf();
                pulseKey(digitKeyViews[9]);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            lastInputWasTyping = false;
            if (act == KeyEvent.ACTION_DOWN) {
                int dir = k == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                        : k == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                        : k == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : View.FOCUS_RIGHT;
                moveFocusInside(dir);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (act == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) {
                    View f = root.findFocus();
                    if (f != null && f != root && f.isClickable()
                            && !(lastInputWasTyping && (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER)
                                && ((mode == MODE_PHONE && phoneBuf.length() == 10) || (mode == MODE_OTP && otpBuf.length() == 6)))) {
                        f.setPressed(true);
                    }
                }
                return true;
            }
            if (act == KeyEvent.ACTION_UP) {
                boolean submitShortcut = lastInputWasTyping
                        && (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER)
                        && ((mode == MODE_PHONE && phoneBuf.length() == 10) || (mode == MODE_OTP && otpBuf.length() == 6));
                if (submitShortcut && primaryBtnV != null) {
                    primaryBtnV.performClick();
                    return true;
                }
                View f = root.findFocus();
                if (f != null && f != root && f.isClickable()) {
                    f.setPressed(false);
                    f.performClick();
                } else if (primaryBtnV != null) {
                    primaryBtnV.performClick();
                }
                return true;
            }
            return true;
        }
        return false;
    }

    private static void focusFromTouchOrKey(View v) {
        if (v == null || !v.isFocusable()) return;
        if (v.isInTouchMode()) {
            v.setFocusableInTouchMode(true);
            v.requestFocus();
            v.setFocusableInTouchMode(false);
        } else {
            v.requestFocus();
        }
    }

    private static void moveFocusInside(int dir) {
        if (root == null) return;
        View cur = root.findFocus();
        if (cur == null || cur == root || !(cur.getTag() instanceof Integer)) {
            View init = mode == MODE_FTTX ? findByTag(root, Integer.valueOf(300)) : digitKeyViews[0];
            if (init == null) init = primaryBtnV;
            if (init != null) focusFromTouchOrKey(init);
            return;
        }
        View next = cur.focusSearch(dir);
        if (next != null && next != root && (next.getTag() instanceof Integer) && isDescendant(next, root)) {
            focusFromTouchOrKey(next);
        }
    }

    private static boolean isDescendant(View child, ViewGroup ancestor) {
        for (ViewParent p = child.getParent(); p != null; p = p.getParent()) {
            if (p == ancestor) return true;
        }
        return false;
    }

    private static void pulseKey(final View v) {
        if (v == null) return;
        Drawable d = v.getBackground();
        if (d instanceof ClaudeDomeDrawable) {
            final ClaudeDomeDrawable dd = (ClaudeDomeDrawable) d;
            dd.setPressed(true);
            H.postDelayed(new Runnable() {
                @Override public void run() { dd.setPressed(false); }
            }, 110L);
        }
    }

    private static int decodeDigit(int k) {
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return k - KeyEvent.KEYCODE_0;
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return k - KeyEvent.KEYCODE_NUMPAD_0;
        return -1;
    }

    // ---------------------------------------------------------------- saved numbers & helpers
    private static void rememberMobile(Context c, String mobile) {
        if (c == null || mobile == null || !mobile.matches("[0-9]{10}")) return;
        try {
            SharedPreferences sp = c.getSharedPreferences("claude_x", Context.MODE_PRIVATE);
            String raw = sp.getString(PREF_SAVED_MOBILES, "");
            ArrayList<String> list = new ArrayList<String>();
            list.add(mobile);
            if (!raw.isEmpty()) {
                for (String part : raw.split(",")) {
                    String s = part.trim();
                    if (s.matches("[0-9]{10}") && !list.contains(s)) list.add(s);
                    if (list.size() >= 3) break;
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(list.get(i));
            }
            sp.edit().putString(PREF_SAVED_MOBILES, sb.toString()).apply();
        } catch (Throwable ignore) {}
    }

    private static List<String> collectSavedMobiles(Activity a) {
        ArrayList<String> out = new ArrayList<String>();
        if (a == null) return out;
        try {
            Object u5 = ClaudeX.getU5Safe();
            String u5Ph = readU5Phone(u5);
            if (u5Ph != null && u5Ph.matches("[0-9]{10}") && !out.contains(u5Ph)) out.add(u5Ph);
        } catch (Throwable ignore) {}
        try {
            String prefPh = a.getSharedPreferences("jiotv_plus_prefs", Context.MODE_PRIVATE).getString("phone_number", null);
            if (prefPh != null) {
                prefPh = prefPh.trim();
                if (prefPh.matches("[0-9]{10}") && !out.contains(prefPh)) out.add(prefPh);
            }
        } catch (Throwable ignore) {}
        try {
            String raw = a.getSharedPreferences("claude_x", Context.MODE_PRIVATE).getString(PREF_SAVED_MOBILES, "");
            if (!raw.isEmpty()) {
                for (String p : raw.split(",")) {
                    String s = p.trim();
                    if (s.matches("[0-9]{10}") && !out.contains(s)) out.add(s);
                }
            }
        } catch (Throwable ignore) {}
        try {
            List<String> comp = ClaudeX.collectComposeSavedMobiles(a);
            for (String s : comp) {
                if (s != null && s.matches("[0-9]{10}") && !out.contains(s)) out.add(s);
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static String readU5Phone(Object u5) {
        if (u5 == null) return null;
        try {
            Object g2 = u5.getClass().getField("g2").get(u5);
            Object v = g2 != null ? g2.getClass().getMethod("getValue").invoke(g2) : null;
            return v instanceof String ? ((String) v).trim() : null;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static String invokeStr(Object obj, String method) {
        if (obj == null) return "";
        try {
            Object r = obj.getClass().getMethod(method).invoke(obj);
            return r == null ? "" : String.valueOf(r).trim();
        } catch (Throwable ignore) {
            return "";
        }
    }

    private static String maskPhone(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() == 10 && t.matches("[0-9]{10}")) {
            return "+91 " + t.substring(0, 2) + "\u2022\u2022\u2022\u2022" + t.substring(6);
        }
        return t;
    }

    private static String errMessage(Throwable e) {
        Throwable c = e.getCause() != null ? e.getCause() : e;
        String m = c.getMessage();
        return (m != null && !m.trim().isEmpty()) ? m.trim() : c.getClass().getSimpleName();
    }

    private static int[] safeInsets(Activity a, View decor) {
        int[] out = new int[4];
        try {
            if (Build.VERSION.SDK_INT >= 23 && decor != null) {
                WindowInsets wi = decor.getRootWindowInsets();
                if (wi != null) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets gi = wi.getInsetsIgnoringVisibility(
                                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                        out[0] = gi.left;
                        out[1] = gi.top;
                        out[2] = gi.right;
                        out[3] = gi.bottom;
                    } else {
                        out[0] = wi.getSystemWindowInsetLeft();
                        out[1] = wi.getSystemWindowInsetTop();
                        out[2] = wi.getSystemWindowInsetRight();
                        out[3] = wi.getSystemWindowInsetBottom();
                        if (Build.VERSION.SDK_INT >= 28) {
                            DisplayCutout dc = wi.getDisplayCutout();
                            if (dc != null) {
                                out[0] = Math.max(out[0], dc.getSafeInsetLeft());
                                out[1] = Math.max(out[1], dc.getSafeInsetTop());
                                out[2] = Math.max(out[2], dc.getSafeInsetRight());
                                out[3] = Math.max(out[3], dc.getSafeInsetBottom());
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
        return out;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
