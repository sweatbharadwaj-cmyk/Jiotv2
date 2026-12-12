package com.jio.jioplay.jiotvplustwo;



import android.app.Activity;
import android.content.Context;
import android.view.ViewGroup;

import android.graphics.Bitmap;

import android.graphics.BitmapFactory;

import android.graphics.Canvas;

import android.graphics.LinearGradient;

import android.graphics.Paint;

import android.graphics.RadialGradient;

import android.graphics.RectF;

import android.graphics.Shader;

import android.graphics.Typeface;

import android.graphics.drawable.GradientDrawable;

import android.util.DisplayMetrics;

import android.util.TypedValue;

import android.view.Gravity;

import android.view.KeyEvent;

import android.view.MotionEvent;

import android.view.View;
import android.net.Uri;

import android.os.Looper;
import android.os.Message;
import android.net.http.SslError;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.text.TextUtils;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;

import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebHistoryItem;
import android.webkit.WebResourceError;

import android.webkit.WebResourceRequest;

import android.webkit.WebResourceResponse;

import android.webkit.WebSettings;

import android.webkit.WebView;

import android.webkit.WebViewClient;

import android.widget.FrameLayout;

import android.widget.GridLayout;

import android.widget.ImageView;

import android.widget.LinearLayout;

import android.widget.ScrollView;

import android.widget.TextView;



import java.io.ByteArrayInputStream;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import java.util.List;

import java.util.Locale;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;



/**

 * Shared screen for S.OTT+ and S.Music+: bold poster cards with the real app logos over a moving aurora; a tap opens the
 * service full screen with per-site browser settings. Nothing is drawn over the picture: the app list, Back / Reload and

 * Home live in the corner Settings button.

 */

final class ClaudeWebHub {



    static final class App {

        final String name, icon, url, tag, category;

        final int accent;



        App(String name, String icon, String url, int accent, String tag, String category) {

            this.name = name;

            this.icon = icon;

            this.url = url;

            this.accent = accent;

            this.tag = tag;

            this.category = category == null ? "" : category;

        }



        App(String name, String icon, String url, int accent, String tag) {

            this(name, icon, url, accent, tag, "");

        }

    }



    final String title, subtitle, section;

    final int accent;

    final int[] bg;

    final List<App> apps = new ArrayList<App>();



    private FrameLayout root;

    private FrameLayout launcher;          // the app list: one row of cards turning like a wheel (no scrolling up or down)
    private ClaudeWheel hubWheel;
    private TextView hubCat;
    private View hubTintA, hubTintB;
    private boolean hubTintFront;
    private int[] hubColors;

    private FrameLayout webFrame;

    private WebView webView;
    private String defaultUserAgent;

    private FrameLayout fullscreenContainer;

    private FrameLayout loadingOverlay;
    private ImageView loadingLogo;
    private TextView loadingTitle;
    private TextView loadingSub;
    private View loadingProgFill;
    private LinearLayout loadingErrorRow;
    private Runnable loadingTimeoutRun;
    private int loadingTintColor = 0xff38bdf8;

    private View customFullscreenView;

    private WebChromeClient.CustomViewCallback customViewCallback;

    private volatile boolean isBiliFullscreen = false;

    private FrameLayout popupContainer;
    private FrameLayout popupContent;
    private WebView popupWebView;
    private TextView popupTitle;
    private View popupProgress;

    private int cur = -1;
    private int lastOpenedIdx = 0;
    private volatile int openSeq = 0;
    private volatile boolean firstPaintCommitted = false;
    private volatile int lastLoadProg = 0;
    private volatile boolean pageHasVideo = false;
    private volatile boolean userInteracted = false;
    private volatile boolean pendingClearHistory = false;
    private volatile boolean landingSettled = false;
    private volatile String currentPageUrl = "";
    private volatile double mediaCurSec = 0, mediaDurSec = 0;
    private volatile boolean mediaPaused = true;
    private Runnable onAppSelectListener;

    int currentIndex() {
        return cur;
    }

    int selectedLauncherIndex() {
        if (cur >= 0) return cur;
        return hubWheel != null ? hubWheel.selected() : lastOpenedIdx;
    }

    void setOnAppSelectListener(Runnable r) {
        onAppSelectListener = r;
    }

    boolean isViewReady() {
        return root != null && webView != null && root.isAttachedToWindow();
    }



    ClaudeWebHub(String title, String subtitle, String section, int accent, int[] bg) {

        this.title = title;

        this.subtitle = subtitle;

        this.section = section;

        this.accent = accent;

        this.bg = bg;

        final ClaudeWebHub me = this;

        ClaudeSet.register(section, new ClaudeSet.Extra() {

            @Override public String title() {

                return me.title + " Apps";

            }



            @Override public void build(Activity a, LinearLayout g) {

                me.buildSettings(a, g);

            }

        });

    }



    ClaudeWebHub add(String name, String icon, String url, int accent, String tag, String category) {

        apps.add(new App(name, icon, url, accent, tag, category));

        return this;

    }



    ClaudeWebHub add(String name, String icon, String url, int accent, String tag) {

        return add(name, icon, url, accent, tag, "");

    }



    // ------------------------------------------------------------------ ratio / speed / quality of the video playing in the page
    private static final String[] SPEED_STEPS = {"0.5", "0.75", "1", "1.25", "1.5", "2"};
    private static final String[] RATIOS = {"Stretch", "Fit", "Fill (crop)", "Zoom 150%"};
    private static final String[] QUALITY_STEPS = {"Auto", "1080P", "720P", "480P", "360P"};
    private static final String[] UA_MODES = {"Auto", "Desktop (PC)", "TV / Tablet"};
    private int speedAt = 2, ratioAt = 1, qualityAt = 0, uaMode = 0;
    private volatile boolean hubWheelMoving = false;
    private int hubPendingTintIdx = -1;
    private final Runnable hubTintRun = new Runnable() {
        @Override public void run() {
            if (hubPendingTintIdx >= 0 && cur < 0) {
                int s = hubPendingTintIdx;
                hubPendingTintIdx = -1;
                applyHubTint(s, false);
            }
        }
    };
    private String lastBackUrl = "";
    private long lastBackMs = 0L;

    private static Activity activityOf(android.content.Context c) {
        for (int i = 0; i < 8 && c != null; i++) {
            if (c instanceof Activity) return (Activity) c;
            if (c instanceof android.content.ContextWrapper) c = ((android.content.ContextWrapper) c).getBaseContext();
            else break;
        }
        return null;
    }

    private Activity hubActivity() {
        Activity a = root != null ? activityOf(root.getContext()) : null;
        if (a == null && webView != null) a = activityOf(webView.getContext());
        return a;
    }

    private static int safeTopInset(Activity a) {
        if (a == null) return 0;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23 && a.getWindow() != null) {
                android.view.WindowInsets ins = a.getWindow().getDecorView().getRootWindowInsets();
                if (ins != null) {
                    int top = ins.getSystemWindowInsetTop();
                    if (android.os.Build.VERSION.SDK_INT >= 28 && ins.getDisplayCutout() != null) {
                        top = Math.max(top, ins.getDisplayCutout().getSafeInsetTop());
                    }
                    return Math.max(0, top);
                }
            }
        } catch (Throwable ignore) {}
        return 0;
    }

    private static String fmtSec(double sec) {
        if (Double.isNaN(sec) || Double.isInfinite(sec) || sec < 0) sec = 0;
        int tot = (int) Math.round(sec);
        int m = tot / 60, s = tot % 60;
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    /** Applies speed and ratio to every video in the page, and keeps re-applying (these sites replace the element). */
    private void applyPlayback() {
        if (webView == null) return;
        String fit = ratioAt == 0 ? "fill" : ratioAt == 1 ? "contain" : "cover";
        String scale = ratioAt == 3 ? "scale(1.5)" : "none";
        webView.evaluateJavascript("(function(){window.__stvSpeed=" + SPEED_STEPS[speedAt] + ";window.__stvFit='" + fit + "';window.__stvScale='" + scale + "';window.__stvRatioAt=" + ratioAt + ";"
                + "function ap(){var fs=!!(document.fullscreenElement||document.webkitFullscreenElement);var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){var v=vs[i];"
                + "try{if(!document.querySelector('.ad-showing,.ad-interrupting')&&v.playbackRate!==window.__stvSpeed)v.playbackRate=window.__stvSpeed;}catch(e){}"
                + "var isBiliFs=!!(v.closest&&v.closest('.stv-bili-fullscreen'));"
                + "if(fs||window.__stvRatioAt!==1||isBiliFs){if(!fs&&!isBiliFs&&(v.paused||v.readyState<1))continue;var r=fs||isBiliFs?null:v.getBoundingClientRect();if(fs||isBiliFs||(!v.muted&&r&&r.width>=200&&r.height>=120)){"
                + "v.style.setProperty('object-fit',window.__stvFit,'important');v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('transform-origin','center center','important');v.style.setProperty('transform',window.__stvScale,'important');}}"
                + "else{v.style.removeProperty('object-fit');v.style.removeProperty('transform');}}}"
                + "ap();if(!window.__stvApT)window.__stvApT=setInterval(ap,1200);})();", null);
    }

    void setSpeedAt(int i) {
        speedAt = i;
        applyPlayback();
    }

    void setRatioAt(int i) {
        ratioAt = i;
        applyPlayback();
    }

    void setQualityAt(int i) {
        qualityAt = i;
        applyQuality();
    }

    private void applyQuality() {
        if (webView == null) return;
        final String q = QUALITY_STEPS[qualityAt];
        if ("Auto".equalsIgnoreCase(q)) return;
        String js = "(function(q){"
                + "  window.__stvQuality=q;"
                + "  if(window.player&&typeof window.player.switchQuality==='function'){"
                + "    var qMap={'1080P':80,'720P':64,'480P':32,'360P':16};"
                + "    if(qMap[q])try{window.player.switchQuality(qMap[q]);}catch(e){}"
                + "  }"
                + "  var qClean=q.replace('P','');"
                + "  var items=document.querySelectorAll('.bstar-player-quality-item,.bpx-player-ctrl-quality-menu-item,[class*=\"quality-item\"],[data-quality]');"
                + "  for(var i=0;i<items.length;i++){"
                + "    if(items[i].querySelector('.vip-tag,[class*=\"vip\"],[class*=\"premium\"]'))continue;"
                + "    if(items[i].innerText&&items[i].innerText.indexOf(qClean)!==-1){"
                + "      items[i].click();break;"
                + "    }"
                + "  }"
                + "})('" + q + "');";
        webView.evaluateJavascript(js, null);
    }

    void toggleFullscreen() {
        if (customFullscreenView != null) {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
        } else if (webView != null) {
            webView.evaluateJavascript("(function(){"
                    + "if(window.__stvToggleBiliFs){window.__stvToggleBiliFs();return;}"
                    + "var v=document.querySelector('video');"
                    + "var b=v?(v.closest('.bstar-player,.ugc__player,.shaka-video-container,.video-js,.jwplayer,[data-testid*=\"player\" i],[class*=\"player-container\" i],[class*=\"video-player\" i],[id*=\"player-container\" i]')||v.parentElement||v):document.documentElement;"
                    + "if(document.fullscreenElement||document.webkitFullscreenElement){"
                    + "  if(document.exitFullscreen)document.exitFullscreen();"
                    + "  else if(document.webkitExitFullscreen)document.webkitExitFullscreen();"
                    + "}else{"
                    + "  if(b.requestFullscreen)b.requestFullscreen().catch(function(){if(v&&v.requestFullscreen)v.requestFullscreen();});"
                    + "  else if(b.webkitRequestFullscreen)b.webkitRequestFullscreen();"
                    + "  else if(v&&v.webkitEnterFullscreen)v.webkitEnterFullscreen();"
                    + "}"
                    + "})();", null);
        }
    }

    // ------------------------------------------------------------------ Settings rows for this section

    void buildSettings(final Activity a, LinearLayout g) {

        ClaudeSet.row(a, g, ClaudeIcon.HOME, 0xff38bdf8, "Home", "Back to S.TV+ Home", false, new View.OnClickListener() {

            @Override public void onClick(View v) {

                ClaudeSet.close(a);

                ClaudeHome.show(a);

                stop();

            }

        });

        if (cur >= 0 && webView != null) {

            ClaudeSet.row(a, g, ClaudeIcon.CHANNELS, 0xffffa726, "All " + title + " Apps", null, false, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    ClaudeSet.close(a);

                    showLauncher();

                }

            });

            ClaudeSet.row(a, g, ClaudeIcon.PREV, 0xff38bdf8, "Back", null, false, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    ClaudeSet.close(a);

                    if (customFullscreenView != null || isBiliFullscreen || (webView != null && webView.canGoBack())) handleBack(a, true);
                    else showLauncher();

                }

            });

            ClaudeSet.row(a, g, ClaudeIcon.UPDATE, 0xff3ddc84, "Reload", null, false, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    ClaudeSet.close(a);

                    if (webView != null) webView.reload();

                }

            });

            ClaudeSet.row(a, g, ClaudeIcon.VIDEO, 0xffa78bfa, "Fullscreen", null, false, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    ClaudeSet.close(a);

                    toggleFullscreen();

                }

            });

            ClaudeSet.row(a, g, ClaudeIcon.GEAR, 0xff22d3ee, "Browser Mode: " + UA_MODES[uaMode], "Tap to toggle Desktop / TV-Tablet UA", false, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    uaMode = (uaMode + 1) % UA_MODES.length;
                    if (cur >= 0 && cur < apps.size()) {
                        try { a.getSharedPreferences("stv_hub_prefs", Context.MODE_PRIVATE).edit().putInt("ua_" + apps.get(cur).name, uaMode).apply(); } catch (Throwable ignore) {}
                    }

                    ClaudeSet.close(a);

                    if (webView != null) {

                        String target = currentPageUrl != null && currentPageUrl.startsWith("http") ? currentPageUrl : apps.get(cur).url;

                        loadUrl(webView, target);

                    }

                }

            });

        }

        if (cur >= 0) {                  // while something plays: the same ratio and speed choices as the single tap
            for (int si = 0; si < SPEED_STEPS.length; si++) {
                final int sIdx = si;
                ClaudeSet.check(a, g, "Speed  " + SPEED_STEPS[si] + "x", "", si == speedAt, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setSpeedAt(sIdx);
                        ClaudeSet.refresh(a);
                    }
                });
            }
            for (int ri = 0; ri < RATIOS.length; ri++) {
                final int rIdx = ri;
                ClaudeSet.check(a, g, "Ratio  " + RATIOS[ri], "", ri == ratioAt, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setRatioAt(rIdx);
                        ClaudeSet.refresh(a);
                    }
                });
            }
            for (int qi = 0; qi < QUALITY_STEPS.length; qi++) {
                final int qIdx = qi;
                ClaudeSet.check(a, g, "Quality  " + QUALITY_STEPS[qi], "", qi == qualityAt, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setQualityAt(qIdx);
                        ClaudeSet.refresh(a);
                    }
                });
            }
        }
        for (int i = 0; i < apps.size(); i++) {

            final int ii = i;

            App p = apps.get(i);

            ClaudeSet.check(a, g, p.name, i == cur ? "Active" : p.tag, i == cur, new View.OnClickListener() {

                @Override public void onClick(View v) {

                    ClaudeSet.close(a);

                    open(ii);

                }

            });

        }

    }



    // ------------------------------------------------------------------ screen

    View createView(final Activity a) {

        DisplayMetrics dm = a.getResources().getDisplayMetrics();

        final int sh = Math.min(dm.widthPixels, dm.heightPixels);

        cur = -1;

        if (customViewCallback != null) { try { customViewCallback.onCustomViewHidden(); } catch (Throwable ignore) {} customViewCallback = null; }
        customFullscreenView = null;
        ClaudeHand.fullscreen = null;      // static ref to the previous activity's video view

        root = new FrameLayout(a);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, bg));

        View stillBg = new View(a);
        root.addView(stillBg, 0, new FrameLayout.LayoutParams(-1, -1));

                webFrame = new FrameLayout(a);

        webFrame.setVisibility(View.GONE);

        if (webView != null) {
            try {
                if (webView.getParent() instanceof ViewGroup) ((ViewGroup) webView.getParent()).removeView(webView);
                webView.stopLoading();
                webView.destroy();
            } catch (Throwable ignore) {}
            webView = null;
        }

        webView = newHubWebView(a);

        setupWebView(webView);

        webFrame.addView(webView, new FrameLayout.LayoutParams(-1, -1));

        final float[] fsDown = new float[3];
        fullscreenContainer = new FrameLayout(a) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if (!ClaudeHand.isInjectingTouch() && cur >= 0 && customFullscreenView != null) {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) ClaudeHand.hide();
                }
                return super.dispatchTouchEvent(e);
            }
        };

        fullscreenContainer.setVisibility(View.GONE);

        fullscreenContainer.setBackgroundColor(0xff101838);

        webFrame.addView(fullscreenContainer, new FrameLayout.LayoutParams(-1, -1));

        loadingOverlay = new FrameLayout(a);
        loadingOverlay.setBackgroundColor(0xEE1A1052);
        loadingOverlay.setClickable(true);
        loadingOverlay.setVisibility(View.GONE);

        LinearLayout lCol = new LinearLayout(a);
        lCol.setOrientation(LinearLayout.VERTICAL);
        lCol.setGravity(Gravity.CENTER);

        loadingLogo = new ImageView(a);
        loadingLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int lpd = Math.round(sh * 0.02f);
        loadingLogo.setPadding(lpd, lpd, lpd, lpd);
        loadingLogo.setBackground(new ClaudeCornerFrame(0xff141724, sh * 0.04f, false));
        lCol.addView(loadingLogo, new LinearLayout.LayoutParams(sh / 6, sh / 6));

        loadingTitle = new TextView(a);
        loadingTitle.setTextColor(0xffffffff);
        loadingTitle.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        loadingTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.034f);
        loadingTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ltp = new LinearLayout.LayoutParams(-2, -2);
        ltp.topMargin = sh / 40;
        lCol.addView(loadingTitle, ltp);

        loadingSub = new TextView(a);
        loadingSub.setText("Loading...");
        loadingSub.setTextColor(0xbb38bdf8);
        loadingSub.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        loadingSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.020f);
        loadingSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lsp = new LinearLayout.LayoutParams(-2, -2);
        lsp.topMargin = sh / 70;
        lCol.addView(loadingSub, lsp);

        FrameLayout progTrack = new FrameLayout(a);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(0x33FFFFFF);
        trackBg.setCornerRadius(Math.max(4, sh / 160));
        progTrack.setBackground(trackBg);
        loadingProgFill = new View(a);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(0xff38bdf8);
        fillBg.setCornerRadius(Math.max(4, sh / 160));
        loadingProgFill.setBackground(fillBg);
        loadingProgFill.setPivotX(0f);
        loadingProgFill.setScaleX(0.08f);
        progTrack.addView(loadingProgFill, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams ptp = new LinearLayout.LayoutParams(Math.round(sh * 0.34f), Math.max(6, Math.round(sh * 0.008f)));
        ptp.topMargin = sh / 36;
        lCol.addView(progTrack, ptp);

        loadingErrorRow = new LinearLayout(a);
        loadingErrorRow.setOrientation(LinearLayout.HORIZONTAL);
        loadingErrorRow.setGravity(Gravity.CENTER);
        loadingErrorRow.setClipChildren(false);
        loadingErrorRow.setClipToPadding(false);
        int erPad = Math.round(sh * 0.015f);
        loadingErrorRow.setPadding(erPad, erPad, erPad, erPad);
        loadingErrorRow.setVisibility(View.GONE);
        int epH = Math.round(sh * 0.028f), epV = Math.round(sh * 0.012f);
        TextView retryBtn = new TextView(a);
        retryBtn.setText("Retry");
        retryBtn.setTextColor(0xffffffff);
        retryBtn.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        retryBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.021f);
        retryBtn.setPadding(epH, epV, epH, epV);
        retryBtn.setBackground(crystalPillBg(a, sh * 0.02f));
        retryBtn.setClickable(true);
        retryBtn.setFocusable(true);
        ClaudeFileOps.focusRing(retryBtn, sh * 0.02f);
        retryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (cur >= 0) open(cur);
            }
        });
        TextView appsBtn = new TextView(a);
        appsBtn.setText("All Apps");
        appsBtn.setTextColor(0xffe2e8f0);
        appsBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        appsBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.021f);
        appsBtn.setPadding(epH, epV, epH, epV);
        appsBtn.setBackground(crystalPillBg(a, sh * 0.02f));
        appsBtn.setClickable(true);
        appsBtn.setFocusable(true);
        ClaudeFileOps.focusRing(appsBtn, sh * 0.02f);
        appsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLauncher(); }
        });
        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(-2, -2);
        abp.leftMargin = Math.round(sh * 0.02f);
        loadingErrorRow.addView(retryBtn);
        loadingErrorRow.addView(appsBtn, abp);
        LinearLayout.LayoutParams erp = new LinearLayout.LayoutParams(-2, -2);
        erp.topMargin = sh / 32;
        lCol.addView(loadingErrorRow, erp);

        loadingOverlay.addView(lCol, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        webFrame.addView(loadingOverlay, new FrameLayout.LayoutParams(-1, -1));

        // In-app popup container for OAuth, Google Sign-In, Bilibili login dialogs
        popupContainer = new FrameLayout(a);
        popupContainer.setBackgroundColor(0xcc05070f);
        popupContainer.setVisibility(View.GONE);
        popupContainer.setClickable(true);

        LinearLayout popupCard = new LinearLayout(a);
        popupCard.setOrientation(LinearLayout.VERTICAL);
        popupCard.setBackground(new ClaudeCornerFrame(0xff111827, sh * 0.025f, true));
        popupCard.setElevation(sh * 0.04f);

        // Header bar with Title and Close button
        LinearLayout pHead = new LinearLayout(a);
        pHead.setOrientation(LinearLayout.HORIZONTAL);
        pHead.setGravity(Gravity.CENTER_VERTICAL);
        int hPad = Math.round(sh * 0.02f);
        pHead.setPadding(hPad, hPad / 2, hPad, hPad / 2);
        pHead.setBackgroundColor(0xff182032);

        TextView pLock = new TextView(a);
        pLock.setText("\uD83D\uDD12  ");
        pLock.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.026f);
        pHead.addView(pLock);

        popupTitle = new TextView(a);
        popupTitle.setText("Secure Sign In");
        popupTitle.setTextColor(0xffffffff);
        popupTitle.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        popupTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.026f);
        popupTitle.setSingleLine(true);
        popupTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(0, -2, 1f);
        pHead.addView(popupTitle, ptlp);

        TextView pClose = new TextView(a);
        pClose.setText(" \u2715 Close ");
        pClose.setTextColor(0xff38bdf8);
        pClose.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        pClose.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.024f);
        pClose.setPadding(hPad, hPad / 3, hPad, hPad / 3);
        pClose.setBackground(new ClaudeGlass.LensPill());
        pClose.setClickable(true);
        ClaudeFileOps.focusRing(pClose, sh * 0.02f);
        pClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closePopupWindow();
            }
        });
        pHead.addView(pClose);
        popupCard.addView(pHead, new LinearLayout.LayoutParams(-1, -2));

        popupProgress = new View(a);
        popupProgress.setBackgroundColor(0xff38bdf8);
        popupProgress.setVisibility(View.GONE);
        popupCard.addView(popupProgress, new LinearLayout.LayoutParams(-1, Math.max(3, sh / 200)));

        popupContent = new FrameLayout(a);
        popupContent.setBackgroundColor(0xffffffff);
        popupCard.addView(popupContent, new LinearLayout.LayoutParams(-1, -1));

        int pW = dm.widthPixels > dm.heightPixels ? Math.round(dm.widthPixels * 0.65f) : Math.round(dm.widthPixels * 0.92f);
        int pH = dm.widthPixels > dm.heightPixels ? Math.round(dm.heightPixels * 0.88f) : Math.round(dm.heightPixels * 0.82f);
        popupContainer.addView(popupCard, new FrameLayout.LayoutParams(pW, pH, Gravity.CENTER));

        webFrame.addView(popupContainer, new FrameLayout.LayoutParams(-1, -1));

        root.addView(webFrame, new FrameLayout.LayoutParams(-1, -1));



launcher = new FrameLayout(a);
        launcher.setClipChildren(false);
        hubColors = new int[apps.size()];
        for (int i = 0; i < apps.size(); i++) hubColors[i] = 0;

        // two cross-fading layers: the whole page takes the colour of the app in the middle
        hubTintA = new View(a);
        hubTintB = new View(a);
        hubTintA.setAlpha(0f);
        hubTintB.setAlpha(0f);
        launcher.addView(hubTintA, new FrameLayout.LayoutParams(-1, -1));
        launcher.addView(hubTintB, new FrameLayout.LayoutParams(-1, -1));
        hubTintFront = false;

        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(0xffffffff);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.036f);
        t.setShadowLayer(sh * 0.014f, 0, sh * 0.004f, 0xcc000000);
        t.setPadding(0, 0, 0, 0);
        t.setBackground(null);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        tlp.leftMargin = sh / 18;
        tlp.topMargin = sh / 28;
        launcher.addView(t, tlp);

        hubCat = new TextView(a);
        hubCat.setTextColor(0xffffffff);
        hubCat.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        hubCat.setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.03f);
        hubCat.setLetterSpacing(0.06f);
        hubCat.setPadding(sh / 25, sh / 70, sh / 25, sh / 70);
        hubCat.setBackground(crystalPillBg(a, sh * 0.04f));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        clp.rightMargin = sh / 18;
        clp.topMargin = sh / 22;
        hubCat.setVisibility(View.GONE);                       // no section label (OTT PLATFORMS / ONLINE MUSIC) on the page
        launcher.addView(hubCat, clp);

        hubWheel = new ClaudeWheel(a);
        hubWheel.maxShown = 3.6f;                               // seven cards visible across 1080p: rock-solid 60 fps
        hubWheel.gap1 = 0.95f;
        hubWheel.gap2 = 0.62f;
        hubWheel.gap3 = 0.45f;
        hubWheel.gap4 = 0.36f;
        hubWheel.gap5 = 0.30f;
        hubWheel.sideScale = 0.72f;
        hubWheel.scaleDrop = 0.10f;                             // the far cards get smaller: depth
        hubWheel.sideAlpha = 0.10f;
        for (int i = 0; i < apps.size(); i++) hubWheel.add(card(a, i));
        FrameLayout.LayoutParams hwl = new FrameLayout.LayoutParams(-1, -1);
        hwl.topMargin = Math.round(Math.min(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels) * 0.105f);     // TABLET: balanced vertical framing for enlarged cards
        launcher.addView(hubWheel, hwl);
        hubWheel.select = new ClaudeWheel.Select() {
            @Override public void selected(int idx) { hubSelected(idx); }
        };

        root.addView(launcher, new FrameLayout.LayoutParams(-1, -1));
        hubWheel.motion = new ClaudeWheel.Motion() {
            @Override public void moving(boolean on) {
                hubWheelMoving = on;
                if (!on && hubPendingTintIdx >= 0 && cur < 0 && hubWheel != null) {
                    hubWheel.removeCallbacks(hubTintRun);
                    hubTintRun.run();
                }
            }
        };
        hubWheel.post(new Runnable() {
            @Override public void run() {
                hubSelected(0);
                hubWheel.playIntro();
            }
        });

        return root;

    }



    private static final android.util.LruCache<String, Bitmap> ICON_CACHE = new android.util.LruCache<String, Bitmap>(12 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 1 : Math.max(1, value.getAllocationByteCount() / 1024);
        }
    };
    private static final ConcurrentHashMap<String, Integer> VIVID_CACHE = new ConcurrentHashMap<String, Integer>();
    private static final ExecutorService ICON_EXEC = Executors.newFixedThreadPool(2, new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "hub-icon-decode");
            t.setDaemon(true);
            return t;
        }
    });

    private static Bitmap asset(android.content.Context c, String name) {

        if (c == null || name == null) return null;

        try {

            java.io.InputStream in = c.getAssets().open(name);

            Bitmap b = BitmapFactory.decodeStream(in);

            in.close();

            return b;

        } catch (Throwable e) {

            return null;

        }

    }



    private static Bitmap roundBitmap(Bitmap b, float frac) {

        if (b == null) return null;

        try {

            int w = b.getWidth(), h = b.getHeight();

            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);

            Canvas c = new Canvas(out);

            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

            p.setShader(new android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));

            float rx = Math.min(w, h) * frac;

            c.drawRoundRect(new RectF(0, 0, w, h), rx, rx, p);

            return out;

        } catch (Throwable e) {

            return b;

        }

    }



    /** Bold poster card: brand-colour gradient, the real app icon large with a glow, name and tagline on a dark strip. */

    /** The colour of the rim of a logo picture (round or square), so a card in that colour hides where the picture ends. */
    private static int edgeColor(Bitmap bm, int fallback) {
        int w = bm.getWidth(), h = bm.getHeight();
        float cx = w / 2f, cy = h / 2f, maxR = Math.min(w, h) / 2f;
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int k = 0; k < 24; k++) {
            double ang = k * Math.PI * 2 / 24;
            int found = -1;
            for (float rr = maxR - 1; rr > maxR * 0.35f; rr -= 2) {
                int x = (int) (cx + Math.cos(ang) * rr), y = (int) (cy + Math.sin(ang) * rr);
                if (x < 0 || y < 0 || x >= w || y >= h) continue;
                if (android.graphics.Color.alpha(bm.getPixel(x, y)) >= 235) { found = (int) (rr * 0.92f); break; }
            }
            if (found < 0) continue;
            int p = bm.getPixel((int) (cx + Math.cos(ang) * found), (int) (cy + Math.sin(ang) * found));
            r += android.graphics.Color.red(p); g += android.graphics.Color.green(p); b += android.graphics.Color.blue(p);
            n++;
        }
        return n < 6 ? fallback : android.graphics.Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
    }

    private static ImageView findPillImage(View v) {
        if (v instanceof ImageView) return (ImageView) v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int k = 0; k < vg.getChildCount(); k++) {
                ImageView iv = findPillImage(vg.getChildAt(k));
                if (iv != null) return iv;
            }
        }
        return null;
    }

    /** One app as a big rounded-square card of the wheel: the colour of its own logo, the logo, the name, a glass shine. */
    private View card(final Activity a, final int i) {
        // TABLET: the card is an IPTV-style pill (dark square, logo, name under it)
        final App p0 = apps.get(i);
        final Bitmap cached = p0.icon != null ? ICON_CACHE.get(p0.icon) : null;
        final Integer cachedColor = p0.icon != null ? VIVID_CACHE.get(p0.icon) : null;
        hubColors[i] = cachedColor != null ? cachedColor.intValue() : p0.accent;
        final View pill = ClaudeWheel.pill(a, null, p0.name);
        final ImageView iv = findPillImage(pill);
        if (iv != null && cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
        }
        pill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { open(i); }
        });
        if ((cached == null || cached.isRecycled()) && p0.icon != null) {
            final android.content.Context appCtx = a.getApplicationContext();
            final int side0 = Math.round(Math.min(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels) * 0.25f);
            ICON_EXEC.execute(new Runnable() {
                @Override public void run() {
                    final Bitmap raw = asset(appCtx, p0.icon);
                    final int viv = raw == null ? p0.accent : ClaudePills.vivid(raw, p0.accent);
                    final Bitmap show = raw != null ? roundBitmap(raw, 0.22f) : initialBitmap(p0, side0);
                    if (raw != null && show != raw && !raw.isRecycled()) {
                        try { raw.recycle(); } catch (Throwable ignore) {}
                    }
                    if (show != null && !show.isRecycled()) ICON_CACHE.put(p0.icon, show);
                    VIVID_CACHE.put(p0.icon, Integer.valueOf(viv));
                    pill.post(new Runnable() {
                        @Override public void run() {
                            if (hubColors != null && i < hubColors.length) {
                                hubColors[i] = viv;
                            }
                            if (iv != null && show != null && !show.isRecycled()) {
                                iv.setImageBitmap(show);
                            }
                            if (hubWheel != null && cur < 0 && hubWheel.selected() == i) {
                                hubSelected(i, true);
                            }
                        }
                    });
                }
            });
        }
        return pill;
    }

    private View cardOld(final Activity a, final int i) {
        final App p = apps.get(i);
        final float dn = a.getResources().getDisplayMetrics().density * 1.75f;      // TABLET: bigger S.OTT cards
        final int w = Math.round(160 * dn), h = Math.round(210 * dn);
        final float rad = 26 * dn;

        FrameLayout card = new FrameLayout(a);
        card.setOutlineProvider(null);                  // no drop shadow under the cards (it made the wheel heavy)
        card.setMinimumWidth(w);
        card.setMinimumHeight(h);
        Bitmap bm = asset(a, p.icon);
        int base = bm == null ? p.accent : ClaudePills.vivid(bm, p.accent);
        hubColors[i] = base;
        card.setBackground(ClaudePills.glassCard(base, rad, dn));                 // TABLET: colourful glass
        ImageView logo = new ImageView(a);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Math.round(14 * dn);
        logo.setPadding(pad, pad, pad, pad);
        if (bm != null) {
            logo.setImageBitmap(bm);
        } else {
            logo.setImageBitmap(initialBitmap(p, Math.round(w * 0.6f)));
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, Math.round(h * 0.72f), Gravity.TOP);
        lp.topMargin = Math.round(h * 0.05f);
        card.addView(logo, lp);

        TextView name = new TextView(a);
        name.setText(p.name);
        name.setTextColor(0xffffffff);
        name.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        name.setTextSize(TypedValue.COMPLEX_UNIT_PX, (p.name.length() > 11 ? 17 : 21) * dn);
        name.setShadowLayer(8f, 0f, 2f, 0xcc000000);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(Math.round(10 * dn), 0, Math.round(10 * dn), 0);
        card.addView(name, new FrameLayout.LayoutParams(w, Math.round(h * 0.2f), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x00000000, 0x55000000});
        shade.setCornerRadius(rad);
        GradientDrawable rim = new GradientDrawable();
        rim.setCornerRadius(rad);
        rim.setStroke(Math.max(1, Math.round(1.5f * dn)), 0x66FFFFFF);
        android.graphics.drawable.LayerDrawable plain = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {shade, rim});
        android.graphics.drawable.LayerDrawable lit = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
                shade.getConstantState().newDrawable(), new ClaudePills.NeonFrame(rad, dn)});
        android.graphics.drawable.StateListDrawable fg = new android.graphics.drawable.StateListDrawable();
        fg.addState(new int[] {android.R.attr.state_selected}, lit);
        fg.addState(new int[] {}, plain);
        card.setForeground(fg);

        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { open(i); }
        });
        return card;
    }

    private Bitmap initialBitmap(App p, int s) {
        Bitmap fb = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas fc = new Canvas(fb);
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        fp.setColor(p.accent);
        fc.drawCircle(s / 2f, s / 2f, s * 0.44f, fp);
        fp.setColor(0xffffffff);
        fp.setTextSize(s * 0.4f);
        fp.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        fp.setTextAlign(Paint.Align.CENTER);
        String init = p.name != null && p.name.length() > 0 ? p.name.substring(0, 1).toUpperCase(Locale.US) : "C";
        Paint.FontMetrics fm = fp.getFontMetrics();
        fc.drawText(init, s / 2f, s / 2f - (fm.ascent + fm.descent) / 2f, fp);
        return fb;
    }

    /** Another app came to the middle: mark it, show its section and fade the page to its colour. */
    private void hubSelected(int idx) {
        hubSelected(idx, false);
    }

    private void applyHubTint(int idx, boolean instant) {
        if (hubTintA == null || hubTintB == null || idx < 0 || idx >= apps.size()) return;
        App p = apps.get(idx);
        int c = (hubColors != null && idx < hubColors.length && hubColors[idx] != 0) ? hubColors[idx] : p.accent;
        final View in = hubTintFront ? hubTintB : hubTintA, out = hubTintFront ? hubTintA : hubTintB;
        hubTintFront = !hubTintFront;
        android.util.DisplayMetrics pdm = in.getResources().getDisplayMetrics();
        in.setBackground(ClaudePills.premiumBg(c, pdm.widthPixels, pdm.heightPixels));
        in.animate().cancel();
        out.animate().cancel();
        if (instant) {
            in.setAlpha(1f);
            out.setAlpha(0f);
        } else {
            in.setAlpha(0f);
            in.animate().alpha(1f).setDuration(320).start();
            out.animate().alpha(0f).setDuration(320).start();
        }
    }

    private void hubSelected(int idx, boolean instant) {
        if (hubWheel == null || idx < 0 || idx >= apps.size()) return;
        for (int i = 0; i < hubWheel.count(); i++) hubWheel.itemAt(i).setSelected(i == idx);
        App p = apps.get(idx);
        if (hubCat != null) {
            hubCat.setText(p.category == null ? "" : p.category.toUpperCase(Locale.US));
            hubCat.setTextColor(0xffffffff);
        }
        if (instant || !hubWheelMoving) {
            hubPendingTintIdx = -1;
            hubWheel.removeCallbacks(hubTintRun);
            applyHubTint(idx, instant);
        } else {
            hubPendingTintIdx = idx;
            hubWheel.removeCallbacks(hubTintRun);
            hubWheel.postDelayed(hubTintRun, 90L);
        }
        if (onAppSelectListener != null) {
            try { onAppSelectListener.run(); } catch (Throwable ignore) {}
        }
    }
    /** Play Store TV packages of the hub apps: when one is installed it opens as the real app, not as a web page. */
    private static final String[][] NATIVE = {
            {"Netflix", "com.netflix.ninja"}, {"Prime Video", "com.amazon.amazonvideo.livingroom"}, {"Sony LIV", "com.sonyliv"},
            {"ZEE5", "com.graymatrix.did"}, {"Crunchyroll", "com.crunchyroll.crunchyroid"}, {"MX Player", "com.mxtech.videoplayer.ad"},
            {"Apple TV+", "com.apple.atve.androidtv.appletv"}, {"Sun NXT", "com.suntv.sunnxt"}, {"hoichoi", "com.viewlift.hoichoi"},
            {"JioHotstar", "in.startv.hotstar.dplus.tv"}, {"JioHotstar", "in.startv.hotstar"}, {"Spotify", "com.spotify.tv.android"},
            {"YouTube Music", "com.google.android.youtube.tvmusic"}, {"SoundCloud", "com.soundcloud.android"}};

    private boolean launchNative(App p) {
        try {
            android.content.Context c = webView.getContext();
            android.content.pm.PackageManager pm = c.getPackageManager();
            for (String[] n : NATIVE) {
                if (!n[0].equalsIgnoreCase(p.name)) continue;
                android.content.Intent it = pm.getLeanbackLaunchIntentForPackage(n[1]);
                if (it == null) it = pm.getLaunchIntentForPackage(n[1]);
                if (it == null) continue;
                try { ClaudeMode.stopAllBackgroundMedia(-1); } catch (Throwable ignore) {}
                try { stop(); } catch (Throwable ignore) {}
                it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(it);
                Activity act = activityOf(c);
                if (act != null) try { act.overridePendingTransition(0, 0); } catch (Throwable ignore) {}
                return true;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    private void showLoadingOverlay(final App p, final int seq) {
        if (loadingOverlay == null) return;
        Activity a = hubActivity();
        if (loadingTimeoutRun != null) {
            loadingOverlay.removeCallbacks(loadingTimeoutRun);
        }
        loadingTintColor = p != null ? p.accent : accent;
        int darkAccent = (0x2E << 24) | (loadingTintColor & 0x00FFFFFF);
        loadingOverlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] { darkAccent, 0xF21A1052, 0xF5102860 }));
        if (loadingLogo != null && p != null && a != null) {
            Bitmap bm = p.icon != null ? ICON_CACHE.get(p.icon) : null;
            if (bm == null || bm.isRecycled()) bm = asset(a, p.icon);
            if (bm == null) bm = initialBitmap(p, 160);
            loadingLogo.setImageBitmap(bm);
        }
        if (loadingTitle != null && p != null) loadingTitle.setText(p.name);
        if (loadingSub != null) {
            loadingSub.setText(p != null && p.tag != null && !p.tag.isEmpty() ? p.tag : "Loading...");
            loadingSub.setTextColor(0xbb93c5fd);
        }
        if (loadingErrorRow != null) loadingErrorRow.setVisibility(View.GONE);
        if (loadingProgFill != null) {
            loadingProgFill.animate().cancel();
            loadingProgFill.setScaleX(0.08f);
        }
        if (loadingLogo != null) {
            loadingLogo.animate().cancel();
            loadingLogo.setScaleX(0.95f);
            loadingLogo.setScaleY(0.95f);
            loadingLogo.animate().scaleX(1.03f).scaleY(1.03f).setDuration(700).start();
        }
        loadingOverlay.animate().cancel();
        loadingOverlay.setAlpha(1f);
        loadingOverlay.setVisibility(View.VISIBLE);
        loadingOverlay.bringToFront();
        loadingTimeoutRun = new Runnable() {
            @Override public void run() {
                if (seq == openSeq) dismissLoadingOverlay(seq);
            }
        };
        loadingOverlay.postDelayed(loadingTimeoutRun, 5800L);
    }

    private void scheduleRenderCheck(final WebView view, final int seq) {
        if (view == null || seq != openSeq || loadingOverlay == null || loadingOverlay.getVisibility() != View.VISIBLE) return;
        try {
            String js = "(function(){try{"
                    + "var r=document.getElementById('root')||document.getElementById('app')||document.getElementById('__next')||document.body;"
                    + "var h=r?r.offsetHeight:0;"
                    + "var txt=r?(r.innerText||'').trim():'';"
                    + "var items=document.querySelectorAll('img,video,svg,button,a,h1,h2').length;"
                    + "if(document.readyState!=='loading'&&h>120&&(txt.length>=20||items>=4)){"
                    + "  if(window.StvBiliBridge&&window.StvBiliBridge.onContentRendered){"
                    + "    requestAnimationFrame(function(){try{window.StvBiliBridge.onContentRendered(" + seq + ");}catch(e){}});"
                    + "  }"
                    + "}"
                    + "}catch(e){}})();";
            view.evaluateJavascript(js, null);
        } catch (Throwable ignore) {}
    }

    private void updateLoadingProgress(int progress) {
        if (loadingProgFill == null || loadingOverlay == null || loadingOverlay.getVisibility() != View.VISIBLE) return;
        float frac = Math.max(0.08f, Math.min(1f, progress / 100f));
        loadingProgFill.setScaleX(frac);
    }

    private void dismissLoadingOverlay(final int seq) {
        if (seq != openSeq || loadingOverlay == null || loadingOverlay.getVisibility() != View.VISIBLE) return;
        if (loadingErrorRow != null && loadingErrorRow.getVisibility() == View.VISIBLE) return;
        if (loadingTimeoutRun != null) loadingOverlay.removeCallbacks(loadingTimeoutRun);
        if (loadingLogo != null) {
            loadingLogo.animate().cancel();
            loadingLogo.setScaleX(1f);
            loadingLogo.setScaleY(1f);
        }
        if (loadingProgFill != null) loadingProgFill.setScaleX(1f);
        loadingOverlay.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
            @Override public void run() {
                if (loadingOverlay != null && seq == openSeq
                        && (loadingErrorRow == null || loadingErrorRow.getVisibility() != View.VISIBLE)) {
                    loadingOverlay.setVisibility(View.GONE);
                    loadingOverlay.setAlpha(1f);
                }
            }
        }).start();
    }

    private void showLoadingError(String reason) {
        if (loadingOverlay == null || cur < 0) return;
        if (loadingTimeoutRun != null) loadingOverlay.removeCallbacks(loadingTimeoutRun);
        loadingOverlay.animate().cancel();
        loadingOverlay.setAlpha(1f);
        loadingOverlay.setVisibility(View.VISIBLE);
        loadingOverlay.bringToFront();
        if (loadingSub != null) {
            loadingSub.setText(reason != null && !reason.isEmpty() ? reason : "Could not connect. Tap Retry or return to Apps.");
            loadingSub.setTextColor(0xfffca5a5);
        }
        if (loadingProgFill != null) loadingProgFill.setScaleX(1f);
        if (loadingErrorRow != null) {
            loadingErrorRow.setVisibility(View.VISIBLE);
            if (loadingErrorRow.getChildCount() > 0) loadingErrorRow.getChildAt(0).requestFocus();
        }
    }

    void open(int i) {

        if (i < 0 || i >= apps.size() || webView == null) return;

        closePopupWindow(true);
        lastOpenedIdx = i;
        uaMode = 0;
        lastBackUrl = "";
        lastBackMs = 0L;
        final int mySeq = ++openSeq;
        firstPaintCommitted = false;
        lastLoadProg = 0;
        pageHasVideo = false;
        userInteracted = false;
        landingSettled = false;
        pendingClearHistory = true;
        mediaCurSec = 0;
        mediaDurSec = 0;
        mediaPaused = true;

        try {
            webView.setFocusable(true);
            webView.setFocusableInTouchMode(true);
            webView.requestFocus();
            webView.evaluateJavascript("(function(){try{window.onbeforeunload=null;document.querySelectorAll('video,audio').forEach(function(e){e.pause();e.src='';e.load();});}catch(x){}})();", null);
            webView.stopLoading();
            webView.onResume();
            webView.resumeTimers();
        } catch (Throwable ignore) {}

        final App p = apps.get(i);
        if (launchNative(p)) return;                       // the real TV app, when it is installed
        cur = i;
        ratioAt = 1;
        try {
            Activity act = hubActivity();
            if (act != null) uaMode = act.getSharedPreferences("stv_hub_prefs", Context.MODE_PRIVATE).getInt("ua_" + p.name, 0);
        } catch (Throwable ignore) { uaMode = 0; }

        // Show dark translucent frosted backdrop + progress bar BEFORE hiding launcher so zero black void flashes
        showLoadingOverlay(p, mySeq);

        if (webFrame != null) {
            webFrame.setAlpha(1f);
            webFrame.setVisibility(View.VISIBLE);
        }
        if (launcher != null) launcher.setVisibility(View.GONE);

        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setCookie("https://www.bilibili.tv", "bstar-web-lang=en; path=/; domain=.bilibili.tv");
            cm.setCookie("https://www.bilibili.com", "bstar-web-lang=en; path=/; domain=.bilibili.com");
            cm.setCookie("https://www.bilibili.tv", "lang=en_US; path=/; domain=.bilibili.tv");
            cm.setCookie("https://www.bilibili.tv", "CURRENT_LANG=eng; path=/; domain=.bilibili.tv");
            cm.setCookie("https://www.bilibili.tv", "CURRENT_FNVAL=4048; path=/; domain=.bilibili.tv");
        } catch (Throwable ignore) {}

        String targetUrl = p.url;
        if (targetUrl != null && (targetUrl.equals("https://www.bilibili.tv/en") || targetUrl.equals("http://www.bilibili.tv/en"))) {
            targetUrl = "https://www.bilibili.tv/en/";
        }
        currentPageUrl = targetUrl == null ? "" : targetUrl;
        loadUrl(webView, targetUrl);

    }



    void showLauncher() {
        ClaudeHand.hide();
        closePopupWindow(true);
        openSeq++;
        isBiliFullscreen = false;
        if (customFullscreenView != null && webView != null && webView.getWebChromeClient() != null) {
            try {
                webView.getWebChromeClient().onHideCustomView();
            } catch (Throwable ignore) {}
        }
        if (fullscreenContainer != null) {
            fullscreenContainer.removeAllViews();
            fullscreenContainer.setVisibility(View.GONE);
        }
        customFullscreenView = null;
        if (loadingOverlay != null) {
            if (loadingTimeoutRun != null) loadingOverlay.removeCallbacks(loadingTimeoutRun);
            loadingOverlay.animate().cancel();
            loadingOverlay.setVisibility(View.GONE);
        }
        int snapIdx = lastOpenedIdx >= 0 && lastOpenedIdx < apps.size() ? lastOpenedIdx : (hubWheel != null ? hubWheel.selected() : 0);
        cur = -1;
        currentPageUrl = "";
        firstPaintCommitted = false;
        pageHasVideo = false;
        userInteracted = false;
        landingSettled = false;
        pendingClearHistory = true;
        mediaCurSec = 0;
        mediaDurSec = 0;
        mediaPaused = true;

        // Bring richly-lit launcher visible on TOP BEFORE pausing/hiding WebView -> zero black Back flash
        hubSelected(snapIdx, true);
        if (launcher != null) {
            launcher.animate().cancel();
            launcher.setAlpha(1f);
            launcher.setVisibility(View.VISIBLE);
            launcher.bringToFront();
        }
        if (root != null && root.getChildCount() > 0) root.getChildAt(0).postInvalidate();     // wake the aurora again

        if (webFrame != null) webFrame.setVisibility(View.GONE);

        if (webView != null) {

            try {
                webView.clearFocus();
                webView.setFocusable(false);
                webView.evaluateJavascript("(function(){try{window.onbeforeunload=null;document.querySelectorAll('video,audio').forEach(function(e){e.pause();e.src='';e.load();});}catch(x){}})();", null);
                webView.stopLoading();
                webView.onPause();
                // no pauseTimers(): it freezes JavaScript in EVERY WebView of the app (YouTube stuck on grey placeholders)
                webView.loadUrl("about:blank");
                webView.clearHistory();
                webView.clearCache(false);
                webView.freeMemory();
            } catch (Throwable ignore) {}

        }
        if (launcher != null) launcher.requestFocus();
        if (hubWheel != null) hubWheel.requestFocus();

    }



    private static String chromeMajor = "142";
    private static String chromeVer = "142.0.0.0";

    private static void initChromeVersion(String ua) {
        if (ua == null) return;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/([0-9]+)(?:\\.[0-9]+)*").matcher(ua);
            if (m.find()) {
                int maj = Integer.parseInt(m.group(1));
                if (maj >= 120 && maj <= 300) {
                    chromeMajor = String.valueOf(maj);
                    chromeVer = chromeMajor + ".0.0.0";
                }
            }
        } catch (Throwable ignore) {}
    }

    private static String winDesktopUa() {
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + chromeVer + " Safari/537.36";
    }

    private static String linuxDesktopUa() {
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + chromeVer + " Safari/537.36";
    }

    private static String tabletUa() {
        return "Mozilla/5.0 (Linux; Android 13; Pixel Tablet) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + chromeVer + " Safari/537.36";
    }

    static Map<String, String> getPcHeaders() {
        return getPcHeaders("\"Windows\"");
    }

    static Map<String, String> getPcHeaders(String platform) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Sec-CH-UA", "\"Google Chrome\";v=\"" + chromeMajor + "\", \"Chromium\";v=\"" + chromeMajor + "\", \"Not_A Brand\";v=\"24\"");
        h.put("Sec-CH-UA-Mobile", "?0");
        h.put("Sec-CH-UA-Platform", platform);
        h.put("Upgrade-Insecure-Requests", "1");
        h.put("Accept-Language", "en-US,en;q=0.9,hi;q=0.8");
        return h;
    }

    static boolean isAuthUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String u = url.toLowerCase(Locale.US);
        // Video playback, episodes, anime titles, UGC, search, channel browsing are NEVER auth popups!
        if (u.contains("/play") || u.contains("/video/") || u.contains("/anime/") || u.contains("/bangumi/")
                || u.contains("/ep") || u.contains("bvid=") || u.contains("aid=")) {
            return false;
        }
        // Genuine OAuth / Authentication providers
        return u.contains("accounts.google") || u.contains("google.com/signin")
                || u.contains("facebook.com") || u.contains("appleid.apple")
                || u.contains("twitter.com") || u.contains("x.com")
                || u.contains("passport.bilibili") || u.contains("account.bilibili")
                || u.contains("accounts.spotify")
                || u.contains("/oauth") || u.contains("/signin") || u.contains("/signup")
                || u.contains("/login") || u.contains("/auth") || u.contains("/callback");
    }

    private static boolean isBilibiliUrl(String url) {
        if (url == null) return false;
        String host = Uri.parse(url).getHost();
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        return isHostOrSubdomain(h, "bilibili.tv") || isHostOrSubdomain(h, "bilibili.com")
                || isHostOrSubdomain(h, "bstarstatic.com") || isHostOrSubdomain(h, "hdslb.com");
    }

    private static boolean isHostOrSubdomain(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private static boolean isStaticMedia(String u) {
        if (u == null) return false;
        return u.contains(".jpg") || u.contains(".jpeg") || u.contains(".png") || u.contains(".webp")
                || u.contains(".svg") || u.contains(".gif") || u.contains("bstarstatic.com")
                || u.contains("hdslb.com") || u.startsWith("data:");
    }

    private static final String BILI_BYPASS_JS = "(function(){\n"
            + "if(window.__stvBiliBypass)return;window.__stvBiliBypass=1;\n"
            // Short (landscape phone) screens: the login box was only ~77px tall, so just "Facebook" showed and
            // Google / Twitter / Email / QR were hidden below. Lay the buttons out in 2 columns and let the box grow.
            + "try{var _ls=document.createElement('style');_ls.id='stv_login_fit';"
            + "_ls.textContent='@media (max-height:620px){.login-main{grid-template-columns:1fr 1fr!important;grid-template-rows:none!important;grid-auto-rows:44px!important;column-gap:10px!important;row-gap:8px!important;width:auto!important;max-width:100%!important}"
            + ".login-main .bstar-tooltip,.login-main .bstar-login-button{width:100%!important;min-width:0!important}.login-main .bstar-login-button{height:44px!important}"
            + ".dialog__body{max-height:none!important;height:auto!important;overflow:visible!important}.dialog__container--login{max-height:96vh!important;overflow-y:auto!important}}';"
            + "(document.head||document.documentElement).appendChild(_ls);}catch(e){}\n"
            + "try{\n"
            // login / account / nav requests stay on platform=web, so the web login box shows every option (Google, Facebook, email)
            + "  var _auth=/passport|login|signin|oauth|\\/user|member|account|myinfo|\\/nav|captcha|qrcode|third_party|thirdparty|sns|google/i;\n"
            + "  var _o=XMLHttpRequest.prototype.open;\n"
            + "  XMLHttpRequest.prototype.open=function(m,u){\n"
            + "    if(typeof u==='string'&&u.indexOf('bilibili')!==-1&&u.indexOf('platform=web')!==-1&&!_auth.test(u)){\n"
            + "      u=u.replace('platform=web','platform=android');\n"
            + "    }\n"
            + "    return _o.apply(this,arguments);\n"
            + "  };\n"
            + "  var _f=window.fetch;\n"
            + "  window.fetch=function(input,init){\n"
            + "    if(typeof input==='string'&&input.indexOf('bilibili')!==-1&&input.indexOf('platform=web')!==-1&&!_auth.test(input)){\n"
            + "      input=input.replace('platform=web','platform=android');\n"
            + "    }else if(input&&input.url&&input.url.indexOf('bilibili')!==-1&&input.url.indexOf('platform=web')!==-1&&!_auth.test(input.url)){\n"
            + "      input=new Request(input.url.replace('platform=web','platform=android'),input);\n"
            + "    }\n"
            + "    return _f.apply(this,arguments);\n"
            + "  };\n"
            + "}catch(e){}\n"
            + "try{\n"
            + "  function sanitizeLinks(){\n"
            + "    var links=document.querySelectorAll('a[target=\"_blank\"]');\n"
            + "    for(var i=0;i<links.length;i++){\n"
            + "      links[i].removeAttribute('target');\n"
            + "      links[i].target='_self';\n"
            + "    }\n"
            + "  }\n"
            + "  sanitizeLinks();\n"
            + "  var _slT=null;new MutationObserver(function(){if(_slT)return;_slT=setTimeout(function(){_slT=null;sanitizeLinks();},250);}).observe(document.body||document.documentElement,{childList:true,subtree:true});\n"
            + "  document.addEventListener('click',function(e){\n"
            + "    var a=e.target.closest('a');\n"
            + "    if(a&&a.href){a.target='_self';}\n"
            + "  },true);\n"
            + "}catch(e){}\n"
            + "try{\n"
            + "  if(!window.__stvAutoPlayed){\n"
            + "    var _apv=document.querySelector('video');\n"
            + "    if(_apv){\n"
            + "      window.__stvAutoPlayed=true;\n"
            + "      _apv.play().catch(function(){});\n"
            + "    }else{\n"
            + "      var _apt=setInterval(function(){\n"
            + "        var v2=document.querySelector('video');\n"
            + "        if(v2){clearInterval(_apt);window.__stvAutoPlayed=true;v2.play().catch(function(){});}\n"
            + "      },800);\n"
            + "      setTimeout(function(){clearInterval(_apt);},8000);\n"
            + "    }\n"
            + "  }\n"
            + "}catch(e){}\n"
            + "try{\n"
            + "  function autoCheckAgreement(){\n"
            + "    var cbs=document.querySelectorAll('.bstar-checkbox:not(.is-checked), [class*=\"checkbox\"]:not(.is-checked), input[type=\"checkbox\"]:not(:checked)');\n"
            + "    for(var i=0;i<cbs.length;i++){\n"
            + "      var c=cbs[i];\n"
            + "      var txt=((c.closest('label,div,span')?c.closest('label,div,span').innerText:'')||'').toLowerCase();\n"
            + "      if(txt.indexOf('13')!==-1||txt.indexOf('terms')!==-1||txt.indexOf('agree')!==-1||txt.indexOf('bound')!==-1){\n"
            + "        if(c.tagName==='INPUT'){\n"
            + "          c.checked=true;\n"
            + "          c.dispatchEvent(new Event('change',{bubbles:true}));\n"
            + "        }else{\n"
            + "          c.click();\n"
            + "          var inp=c.querySelector('input');\n"
            + "          if(inp){inp.checked=true;inp.dispatchEvent(new Event('change',{bubbles:true}));}\n"
            + "        }\n"
            + "      }\n"
            + "    }\n"
            + "  }\n"
            + "  var _acN=0,_acT=setInterval(function(){autoCheckAgreement();if(++_acN>=20)clearInterval(_acT);},500);\n"
            + "  document.addEventListener('click',function(e){ setTimeout(autoCheckAgreement,150); },true);\n"
            + "}catch(e){}\n"
            + "try{\n"
            + "  var st=document.getElementById('stv_bili_fs_style');\n"
            + "  if(!st){\n"
            + "    st=document.createElement('style');\n"
            + "    st.id='stv_bili_fs_style';\n"
            + "    st.textContent='.stv-bili-fullscreen{position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;z-index:2147483647!important;background:#000!important;margin:0!important;padding:0!important;max-width:none!important;max-height:none!important;}.stv-bili-fullscreen video{width:100%!important;height:100%!important;object-fit:contain!important;}';\n"
            + "    (document.head||document.documentElement).appendChild(st);\n"
            + "  }\n"
            + "  function toggleFs(box,v){\n"
            + "    var isHtmlFs=!!(document.fullscreenElement||document.webkitFullscreenElement);\n"
            + "    var isCssFs=box&&box.classList.contains('stv-bili-fullscreen');\n"
            + "    if(isHtmlFs||isCssFs){\n"
            + "      if(document.exitFullscreen)document.exitFullscreen().catch(function(){});\n"
            + "      else if(document.webkitExitFullscreen)document.webkitExitFullscreen();\n"
            + "      if(box)box.classList.remove('stv-bili-fullscreen');\n"
            + "      document.body.style.overflow='';\n"
            + "      try{window.StvBiliBridge.onFullscreen(false);}catch(e){}\n"
            + "    }else{\n"
            + "      var target=box||v;\n"
            + "      if(box){box.classList.add('stv-bili-fullscreen');document.body.style.overflow='hidden';}\n"
            + "      if(target&&target.requestFullscreen){\n"
            + "        target.requestFullscreen().catch(function(){\n"
            + "          if(v&&v.webkitEnterFullscreen)v.webkitEnterFullscreen();\n"
            + "        });\n"
            + "      }else if(target&&target.webkitRequestFullscreen){\n"
            + "        target.webkitRequestFullscreen();\n"
            + "      }else if(v&&v.webkitEnterFullscreen){\n"
            + "        v.webkitEnterFullscreen();\n"
            + "      }\n"
            + "      try{window.StvBiliBridge.onFullscreen(true);}catch(e){}\n"
            + "    }\n"
            + "  }\n"
            + "  window.__stvToggleBiliFs=function(){\n"
            + "    var v=document.querySelector('video');\n"
            + "    var box=v?(v.closest('.bstar-player')||v.closest('.ugc__player')||v.parentElement):null;\n"
            + "    toggleFs(box,v);\n"
            + "  };\n"
            + "  var lastTap=0;\n"
            + "  document.addEventListener('touchend',function(e){\n"
            + "    var v=document.querySelector('video');\n"
            + "    if(!v)return;\n"
            + "    var playerBox=v.closest('.bstar-player')||v.closest('.ugc__player')||v.parentElement;\n"
            + "    if(!playerBox)return;\n"
            + "    var target=e.target;\n"
            + "    if(playerBox.contains(target)&&!target.closest('.player-mobile-control-btn,.bstar-player__control-bar,button,a,input')){\n"
            + "      var now=Date.now();\n"
            + "      if(now-lastTap<320){\n"
            + "        lastTap=0;e.preventDefault();e.stopPropagation();toggleFs(playerBox,v);\n"
            + "      }else{lastTap=now;}\n"
            + "    }\n"
            + "  },{capture:true,passive:false});\n"
            + "  document.addEventListener('click',function(e){\n"
            + "    var btn=e.target.closest('.player-mobile-btn-fullscreen,.player-mobile-icon-fullscreen,button[class*=\"fullscreen\" i],[role=\"button\"][class*=\"fullscreen\" i]');\n"
            + "    if(btn){\n"
            + "      var v=document.querySelector('video');\n"
            + "      var box=v?(v.closest('.bstar-player')||v.closest('.ugc__player')||v.parentElement):null;\n"
            + "      if(box){\n"
            + "        setTimeout(function(){\n"
            + "          var isHtmlFs=!!(document.fullscreenElement||document.webkitFullscreenElement);\n"
            + "          if(!isHtmlFs){\n"
            + "            box.classList.toggle('stv-bili-fullscreen');\n"
            + "            var active=box.classList.contains('stv-bili-fullscreen');\n"
            + "            document.body.style.overflow=active?'hidden':'';\n"
            + "            try{window.StvBiliBridge.onFullscreen(active);}catch(e){}\n"
            + "          }\n"
            + "        },100);\n"
            + "      }\n"
            + "    }\n"
            + "  },true);\n"
            + "}catch(e){}\n"
            + "})();";

    /** Login / account / nav requests must use the normal web flow (so the "Log in" button and session render); only video playback needs the android-platform proxy. */
    private static boolean isBiliAuthOrNav(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        return u.contains("passport") || u.contains("/login") || u.contains("/signin") || u.contains("oauth")
                || u.contains("/user") || u.contains("/member") || u.contains("/account") || u.contains("myinfo")
                || u.contains("/nav") || u.contains("captcha") || u.contains("qrcode") || u.contains("accounts.google")
                || u.contains("third_party") || u.contains("thirdparty") || u.contains("sns") || u.contains("google");
    }

    private static WebResourceResponse handleBilibiliRequest(WebResourceRequest request) {
        if (request == null || request.getUrl() == null) return null;
        String method = request.getMethod();
        if (method != null && !"GET".equalsIgnoreCase(method)) return null; // shouldInterceptRequest cannot forward POST bodies
        String urlStr = request.getUrl().toString();
        if (isBiliAuthOrNav(urlStr)) return null;
        if (urlStr.contains("platform=web") && (urlStr.contains("bilibili") || urlStr.contains("bstar"))) {
            String newUrl = urlStr.replace("platform=web", "platform=android");
            java.net.HttpURLConnection conn = null;
            try {
                conn = (java.net.HttpURLConnection) new java.net.URL(newUrl).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestMethod("GET");
                String cookie = CookieManager.getInstance().getCookie(urlStr);
                if (cookie == null || cookie.isEmpty()) cookie = CookieManager.getInstance().getCookie(newUrl);
                if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                if (request.getRequestHeaders() != null) {
                    for (Map.Entry<String, String> e : request.getRequestHeaders().entrySet()) {
                        String k = e.getKey();
                        if (k.equalsIgnoreCase("Cookie") || k.equalsIgnoreCase("Accept-Encoding") || k.equalsIgnoreCase("User-Agent")) continue;
                        conn.setRequestProperty(k, e.getValue());
                    }
                }
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; RMP2501) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
                if (!conn.getRequestProperties().containsKey("Referer")) {
                    conn.setRequestProperty("Referer", "https://www.bilibili.tv/");
                }
                int respCode = conn.getResponseCode();
                if (respCode >= 200 && respCode < 400) {
                    try {
                        java.util.List<String> sc = conn.getHeaderFields() != null ? conn.getHeaderFields().get("Set-Cookie") : null;
                        if (sc != null) for (String c : sc) { try { CookieManager.getInstance().setCookie(newUrl, c); } catch (Throwable ignore) {} }
                    } catch (Throwable ignore) {}
                    Map<String, String> respHeaders = new HashMap<String, String>();
                    respHeaders.put("Access-Control-Allow-Origin", "https://www.bilibili.tv");
                    respHeaders.put("Access-Control-Allow-Credentials", "true");
                    String ct = conn.getContentType();
                    if (ct == null || ct.isEmpty()) ct = "application/json";
                    final java.net.HttpURLConnection connRef = conn;
                    java.io.InputStream wrapped = new java.io.FilterInputStream(conn.getInputStream()) {
                        @Override public void close() throws java.io.IOException {
                            try { super.close(); } finally { try { connRef.disconnect(); } catch (Throwable ignore) {} }
                        }
                    };
                    return new WebResourceResponse(ct.split(";")[0].trim(), "utf-8", 200, "OK", respHeaders, wrapped);
                }
                conn.disconnect();
            } catch (Throwable t) {
                try { if (conn != null) conn.disconnect(); } catch (Throwable ignore) {}
                android.util.Log.e("BILI_INTERCEPT", "Failed to proxy bilibili req: " + t.getMessage());
            }
        }
        return null;
    }

    private static WebResourceResponse handleBilibiliRequest(String url) {
        if (url == null) return null;
        if (isBiliAuthOrNav(url)) return null;
        if (url.contains("platform=web") && (url.contains("bilibili") || url.contains("bstar"))) {
            String newUrl = url.replace("platform=web", "platform=android");
            try {
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(newUrl).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestMethod("GET");
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie == null || cookie.isEmpty()) cookie = CookieManager.getInstance().getCookie(newUrl);
                if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; RMP2501) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
                conn.setRequestProperty("Referer", "https://www.bilibili.tv/");
                int respCode = conn.getResponseCode();
                if (respCode >= 200 && respCode < 400) {
                    Map<String, String> respHeaders = new HashMap<String, String>();
                    respHeaders.put("Access-Control-Allow-Origin", "https://www.bilibili.tv");
                    respHeaders.put("Access-Control-Allow-Credentials", "true");
                    String ct = conn.getContentType();
                    if (ct == null || ct.isEmpty()) ct = "application/json";
                    final java.net.HttpURLConnection connRef = conn;
                    java.io.InputStream wrapped = new java.io.FilterInputStream(conn.getInputStream()) {
                        @Override public void close() throws java.io.IOException {
                            try { super.close(); } finally { try { connRef.disconnect(); } catch (Throwable ignore) {} }
                        }
                    };
                    return new WebResourceResponse(ct.split(";")[0].trim(), "utf-8", 200, "OK", respHeaders, wrapped);
                }
            } catch (Throwable t) {
                android.util.Log.e("BILI_INTERCEPT", "Failed to proxy bilibili req: " + t.getMessage());
            }
        }
        return null;
    }

    private static boolean needsWinDesktopUa(String uLower) {
        if (uLower == null || isAuthUrl(uLower) || isSpotifyUrl(uLower)) return false;
        return uLower.contains("bilibili.tv") || uLower.contains("bilibili.com")
                || uLower.contains("jiosaavn.com") || uLower.contains("gaana.com")
                || uLower.contains("soundcloud.com") || uLower.contains("audiomack.com")
                || uLower.contains("kukufm.com") || uLower.contains("pocketfm.com")
                || uLower.contains("saregama.com") || uLower.contains("hungama.com")
                || uLower.contains("music.amazon.") || uLower.contains("music.apple.com")
                || uLower.contains("music.youtube.com") || uLower.contains("hotstar.com")
                || uLower.contains("sonyliv.com") || uLower.contains("zee5.com")
                || uLower.contains("mxplayer.in") || uLower.contains("viki.com")
                || uLower.contains("iq.com") || uLower.contains("hoichoi.tv")
                || uLower.contains("aha.video") || uLower.contains("sunnxt.com")
                || uLower.contains("manoramamax.com") || uLower.contains("chaupal.com")
                || uLower.contains("stage.in") || uLower.contains("shemaroome.com")
                || uLower.contains("erosnow.com") || uLower.contains("epicon.in")
                || uLower.contains("wavespb.com") || uLower.contains("discoveryplus.in")
                || uLower.contains("docubay.com") || uLower.contains("lionsgateplay.com")
                || uLower.contains("mubi.com") || uLower.contains("crunchyroll.com")
                || uLower.contains("tv.apple.com");
    }

    private static boolean isSpotifyUrl(String uLower) {
        return uLower != null && (uLower.contains("open.spotify.com")
                || uLower.contains("play.spotify.com")
                || uLower.contains("accounts.spotify.com"));
    }

    private void applyUaForUrl(WebView view, String url) {
        if (view == null || url == null) return;
        WebSettings settings = view.getSettings();
        String uLower = url.toLowerCase(Locale.US);
        String want;
        if (uaMode == 1) {
            want = winDesktopUa();
        } else if (uaMode == 2) {
            want = tabletUa();
        } else {
            want = needsWinDesktopUa(uLower) ? winDesktopUa()
                    : isSpotifyUrl(uLower) ? linuxDesktopUa()
                    : tabletUa();
        }
        if (!want.equals(settings.getUserAgentString())) {
            settings.setUserAgentString(want);
        }
    }

    private static String extractIntentFallbackUrl(String intentUrl) {
        if (intentUrl == null) return null;
        try {
            String[] parts = intentUrl.split(";");
            for (String part : parts) {
                if (part.startsWith("S.browser_fallback_url=")) {
                    String decoded = Uri.decode(part.substring("S.browser_fallback_url=".length()));
                    String low = decoded.toLowerCase(Locale.US);
                    if ((low.startsWith("https://") || low.startsWith("http://"))) {
                        String h = Uri.parse(decoded).getHost();
                        String hl = h == null ? "" : h.toLowerCase(Locale.US);
                        if (!hl.equals("play.google.com") && !hl.endsWith(".play.google.com") && !hl.equals("apps.apple.com") && !hl.endsWith("onelink.me")) {
                            return decoded;
                        }
                    }
                }
            }
        } catch (Throwable ignore) {}
        return null;
    }

    private boolean handleNavigationUrl(WebView view, String url) {
        if (url == null) return true;
        try {
            Uri u = Uri.parse(url);
            String s = u.getScheme();
            if (s == null) return true;
            s = s.toLowerCase(Locale.US);
            if ("intent".equals(s)) {
                String fallback = extractIntentFallbackUrl(url);
                if (fallback != null && !fallback.equals(view.getUrl())) loadUrl(view, fallback);
                return true;
            }
            if (!s.equals("http") && !s.equals("https")) return true;          // block market://, spotify://, gaana://, apk/app scheme redirects
            String host = u.getHost();
            if (host != null) {
                String hl = host.toLowerCase(Locale.US);
                if (hl.equals("play.google.com") || hl.endsWith(".play.google.com")
                        || hl.equals("apps.apple.com") || hl.endsWith("onelink.me")
                        || isHostOrSubdomain(hl, "app.link") || isHostOrSubdomain(hl, "bnc.lt")
                        || isHostOrSubdomain(hl, "smart.link") || isHostOrSubdomain(hl, "sng.link")
                        || isHostOrSubdomain(hl, "spotify.link") || isHostOrSubdomain(hl, "adj.st")
                        || isAdHost(hl)) {
                    String fb = extractIntentFallbackUrl(url);
                    if (fb != null && !fb.equals(view.getUrl())) loadUrl(view, fb);
                    return true;
                }
            }
            currentPageUrl = url;
            applyUaForUrl(view, url);
        } catch (Throwable ignore) {}
        return false;
    }

    private void loadUrl(WebView view, String url) {
        if (view == null || url == null) return;
        try {
            view.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null);
        } catch (Throwable ignore) {}
        applyUaForUrl(view, url);
        String uLower = url.toLowerCase(Locale.US);
        if (uaMode == 1 || (uaMode == 0 && needsWinDesktopUa(uLower))) {
            view.loadUrl(url, getPcHeaders("\"Windows\""));
        } else if (uaMode == 0 && isSpotifyUrl(uLower)) {
            view.loadUrl(url, getPcHeaders("\"Linux\""));
        } else {
            // Android Tablet UA without Mobile/Windows mismatch so Widevine DRM + touch carousels + web players work natively
            view.loadUrl(url);
        }
    }

    private static android.graphics.drawable.Drawable crystalPillBg(android.content.Context c, float radiusPx) {
        float d = c != null ? c.getResources().getDisplayMetrics().density : 2f;
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0x4c1e3a8a, 0x340e7490, 0x420f172a});
        base.setCornerRadius(radiusPx);
        base.setStroke(Math.max(1, Math.round(1.3f * d)), 0x99bae6fd);
        GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0x42ffffff, 0x10ffffff, 0x00ffffff});
        sheen.setCornerRadius(Math.max(2f, radiusPx - d));
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] {base, sheen});
        int ins = Math.max(1, Math.round(1f * d));
        ld.setLayerInset(1, ins, ins, ins, Math.round(radiusPx * 0.72f));
        return ld;
    }

    private void setupWebView(final WebView wv) {
        final float[] down = new float[3];
        wv.setBackgroundColor(0xFF0A1124);
        wv.setVerticalScrollBarEnabled(false);
        wv.setHorizontalScrollBarEnabled(false);
        wv.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        wv.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        wv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (ClaudeHand.isInjectingTouch()) return false;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    userInteracted = true;
                    ClaudeHand.hide();
                }
                return false;
            }
        });

        WebSettings ws = wv.getSettings();

        ws.setJavaScriptEnabled(true);
        ClaudeYtWeb.ensureServiceWorkerFilter();
        wv.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void onFullscreen(final boolean active) {
                isBiliFullscreen = active;
            }
            @android.webkit.JavascriptInterface
            public void onMediaProgress(final double curSec, final double durSec, final boolean paused, final boolean hasVideo) {
                wv.post(new Runnable() {
                    @Override public void run() {
                        pageHasVideo = hasVideo;
                        mediaPaused = paused;
                        if (!Double.isNaN(durSec) && !Double.isInfinite(durSec) && durSec > 0) {
                            mediaDurSec = durSec;
                            mediaCurSec = (Double.isNaN(curSec) || Double.isInfinite(curSec) || curSec < 0) ? 0 : Math.min(curSec, durSec);
                        } else {
                            mediaDurSec = 0;
                            mediaCurSec = 0;
                        }
                    }
                });
            }
            @android.webkit.JavascriptInterface
            public void onMediaProgress(final double curSec, final double durSec, final boolean paused) {
                onMediaProgress(curSec, durSec, paused, pageHasVideo);
            }
            @android.webkit.JavascriptInterface
            public void onContentRendered(final int seq) {
                wv.post(new Runnable() {
                    @Override public void run() {
                        dismissLoadingOverlay(seq);
                    }
                });
            }
            @android.webkit.JavascriptInterface
            public void openGoogleAuth(final String url) {
                if (url == null || url.isEmpty()) return;
                String us = url.toLowerCase(Locale.US);
                if (!us.startsWith("https://") && !us.startsWith("http://")) return;      // the bridge is reachable by any frame: web URLs only
                final WebView mainWv = wv;
                mainWv.post(new Runnable() {
                    @Override public void run() {
                        openPopupWithUrl(mainWv, url);
                    }
                });
            }
        }, "StvBiliBridge");

        ws.setDomStorageEnabled(true);

        ws.setDatabaseEnabled(true);

        ws.setMediaPlaybackRequiresUserGesture(false);

        ws.setLoadWithOverviewMode(true);

        ws.setUseWideViewPort(true);

        ws.setSupportZoom(false);

        ws.setBuiltInZoomControls(false);

        ws.setDisplayZoomControls(false);

        ws.setTextZoom(100);

        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        ws.setCacheMode(WebSettings.LOAD_DEFAULT);

        defaultUserAgent = ws.getUserAgentString();
        initChromeVersion(defaultUserAgent);

        ws.setJavaScriptCanOpenWindowsAutomatically(true);
        ws.setSupportMultipleWindows(true);
        ws.setAllowFileAccess(false);          // only http(s) pages are loaded here
        ws.setAllowContentAccess(false);
        ws.setAllowFileAccessFromFileURLs(false);
        ws.setAllowUniversalAccessFromFileURLs(false);
        ws.setGeolocationEnabled(false);
        ws.setSaveFormData(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try { ws.setSafeBrowsingEnabled(true); } catch (Throwable ignore) {}
        }
        try {
            WebView.setWebContentsDebuggingEnabled(false);
        } catch (Throwable ignore) {}
        wv.setFilterTouchesWhenObscured(true);

        wv.setInitialScale(0);

        wv.setBackgroundColor(0xFF141840);

        CookieManager cm = CookieManager.getInstance();

        cm.setAcceptCookie(true);

        cm.setAcceptThirdPartyCookies(wv, true);

        try {
            wv.setLayerType(View.LAYER_TYPE_NONE, null);
        } catch (Throwable ignore) {}
        try {
            ws.setRenderPriority(WebSettings.RenderPriority.HIGH);
        } catch (Throwable ignore) {}

        wv.setWebChromeClient(new WebChromeClient() {

            @Override public boolean onConsoleMessage(ConsoleMessage cm) {
                if (cm != null) {
                    android.util.Log.e("BILI_CONSOLE", "[" + cm.messageLevel() + "] " + cm.message() + " (" + cm.sourceId() + ":" + cm.lineNumber() + ")");
                }
                return true;
            }

            // DRM (Widevine EME) + mic requests: verify origin scheme and grant on UI thread immediately when already there
            @Override public void onPermissionRequest(final android.webkit.PermissionRequest req) {
                if (req == null) return;
                Runnable r = new Runnable() {
                    @Override public void run() {
                        try {
                            Uri origin = req.getOrigin();
                            String scheme = origin != null && origin.getScheme() != null ? origin.getScheme().toLowerCase(Locale.US) : "";
                            boolean webOrigin = "https".equals(scheme) || "http".equals(scheme);
                            java.util.List<String> ok = new ArrayList<String>();
                            for (String res : req.getResources()) {
                                if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)
                                        && webOrigin
                                        && view().getContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                    ok.add(res);
                                }
                                if (android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res) && "https".equals(scheme)) {
                                    ok.add(res);
                                }
                            }
                            if (ok.isEmpty()) req.deny();
                            else req.grant(ok.toArray(new String[0]));
                        } catch (Throwable t) {
                            try { req.deny(); } catch (Throwable ignore) {}
                        }
                    }
                };
                if (Looper.myLooper() == Looper.getMainLooper()) r.run();
                else wv.post(r);
            }

            @Override public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
                if (callback != null) callback.invoke(origin, false, false);
            }

            @Override public void onPermissionRequestCanceled(android.webkit.PermissionRequest req) {
                super.onPermissionRequestCanceled(req);
            }

            private View view() { return wv; }

            @Override public boolean onCreateWindow(final WebView view, boolean isDialog, boolean isUserGesture, final Message resultMsg) {
                WebView.HitTestResult hr = view.getHitTestResult();
                int hitType = hr != null ? hr.getType() : 0;
                String hitUrl = hr != null ? hr.getExtra() : null;
                boolean anchor = hitUrl != null && !hitUrl.isEmpty()
                        && (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE || hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE);
                // Script popups (Google / Facebook sign-in) and auth links: a real child window, linked to its opener,
                // so the login result comes back to the page.
                android.util.Log.i("STVPopup", "onCreateWindow gesture=" + isUserGesture + " hitType=" + hitType + " hit=" + hitUrl + " container=" + (popupContainer != null));
                if (!anchor || isAuthUrl(hitUrl)) {
                    // a popup nobody tapped for (ads, stray scripts): blocked
                    if (!isUserGesture && !isAuthUrl(hitUrl)) { android.util.Log.i("STVPopup", "blocked (no gesture)"); return false; }
                    openPopupWindow(view, resultMsg);
                    return true;
                }
                if (hitUrl != null && !hitUrl.isEmpty()) {
                    if (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE || hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                        String uLow = hitUrl.toLowerCase(Locale.US);
                        if ((uLow.startsWith("http://") || uLow.startsWith("https://")) && !isStaticMedia(uLow)) {
                            if (!handleNavigationUrl(view, hitUrl)) loadUrl(view, hitUrl);
                            return false;
                        }
                    }
                }
                final WebView temp = new WebView(view.getContext());
                setupTempTransportWebView(temp, view);
                if (resultMsg != null && resultMsg.obj != null) {
                    try {
                        WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                        transport.setWebView(temp);
                        resultMsg.sendToTarget();
                    } catch (Throwable ignore) {}
                }
                return true;
            }

            @Override public void onCloseWindow(WebView window) {
                closePopupWindow(true);
            }

            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                try { result.confirm(); } catch (Throwable ignore) {}
                return true;
            }

            @Override public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                String m = message == null ? "" : message.toLowerCase(Locale.US);
                if (m.contains("leave") || m.contains("changes") || m.contains("saved") || m.contains("navigation") || m.contains("unsaved")) {
                    try { result.confirm(); } catch (Throwable ignore) {}
                    return true;
                }
                return super.onJsConfirm(view, url, message, result);
            }

            @Override public void onProgressChanged(WebView view, int newProgress) {
                lastLoadProg = newProgress;
                updateLoadingProgress(newProgress);
                if (newProgress >= 85) {
                    scheduleRenderCheck(view, openSeq);
                } else if (firstPaintCommitted && newProgress >= 65) {
                    scheduleRenderCheck(view, openSeq);
                }
            }

            @Override public void onShowCustomView(View view, CustomViewCallback callback) {

                if (customFullscreenView != null) {

                    callback.onCustomViewHidden();

                    return;

                }

                customFullscreenView = view;
                ClaudeHand.fullscreen = view;          // the hand taps / swipes the full-screen video view

                customViewCallback = callback;

                if (fullscreenContainer != null) {

                    fullscreenContainer.removeAllViews();

                    fullscreenContainer.addView(view, new FrameLayout.LayoutParams(-1, -1));

                    fullscreenContainer.setVisibility(View.VISIBLE);

                    fullscreenContainer.bringToFront();

                }

            }



            @Override public void onHideCustomView() {
                isBiliFullscreen = false;
                if (customFullscreenView == null) return;
                ClaudeHand.fullscreen = null;

                if (fullscreenContainer != null) {

                    fullscreenContainer.removeView(customFullscreenView);

                    fullscreenContainer.setVisibility(View.GONE);

                }

                if (customViewCallback != null) {

                    customViewCallback.onCustomViewHidden();

                    customViewCallback = null;

                }

                customFullscreenView = null;

            }

        });

        wv.setWebViewClient(new WebViewClient() {

            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null && url.startsWith("http")) {
                    currentPageUrl = url;
                    applyUaForUrl(view, url);
                    view.evaluateJavascript(envFixJs(url), null);
                    view.evaluateJavascript(SUPPRESS_APP_JS, null);
                }
                if (isBilibiliUrl(url)) {
                    view.evaluateJavascript(BILI_BYPASS_JS, null);
                } else if (isYtMusicUrl(url)) {
                    view.evaluateJavascript(YT_MUSIC_ADBLOCK_JS, null);
                }
            }

            @Override public void onPageCommitVisible(WebView view, String url) {
                super.onPageCommitVisible(view, url);
                if (url != null && !"about:blank".equals(url)) {
                    firstPaintCommitted = true;
                    updateLoadingProgress(Math.max(lastLoadProg, 65));
                    view.evaluateJavascript(envFixJs(url), null);
                    view.evaluateJavascript(SUPPRESS_APP_JS, null);
                    final int mySeq = openSeq;
                    scheduleRenderCheck(view, mySeq);
                    view.postDelayed(new Runnable() {
                        @Override public void run() { scheduleRenderCheck(webView, mySeq); }
                    }, 350L);
                    view.postDelayed(new Runnable() {
                        @Override public void run() { scheduleRenderCheck(webView, mySeq); }
                    }, 900L);
                }
            }

            @Override public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (url != null && url.startsWith("http")) {
                    currentPageUrl = url;
                    view.evaluateJavascript(envFixJs(url), null);
                    view.evaluateJavascript(SUPPRESS_APP_JS, null);
                    if (isYtMusicUrl(url)) {
                        view.evaluateJavascript(YT_MUSIC_ADBLOCK_JS, null);
                    }
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return true;
                return handleNavigationUrl(view, request.getUrl().toString());
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleNavigationUrl(view, url);
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    if (isBilibiliUrl(request.getUrl().toString())) {
                        WebResourceResponse bRes = handleBilibiliRequest(request);
                        if (bRes != null) return bRes;
                        return super.shouldInterceptRequest(view, request);
                    }
                    WebResourceResponse res = interceptResource(request.getUrl());
                    if (res != null) return res;
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (url != null) {
                    try {
                        if (isBilibiliUrl(url)) {
                            WebResourceResponse bRes = handleBilibiliRequest(url);
                            if (bRes != null) return bRes;
                            return super.shouldInterceptRequest(view, url);
                        }
                        Uri u = Uri.parse(url);
                        WebResourceResponse res = interceptResource(u);
                        if (res != null) return res;
                    } catch (Throwable ignore) {}
                }
                return super.shouldInterceptRequest(view, url);
            }



            @Override public void onPageFinished(WebView view, String url) {

                super.onPageFinished(view, url);

                if (url != null && !"about:blank".equals(url)) {
                    firstPaintCommitted = true;
                    final int finishSeq = openSeq;
                    scheduleRenderCheck(view, finishSeq);
                    view.postDelayed(new Runnable() {
                        @Override public void run() {
                            scheduleRenderCheck(webView, finishSeq);
                        }
                    }, 220L);
                    view.postDelayed(new Runnable() {
                        @Override public void run() {
                            dismissLoadingOverlay(finishSeq);
                        }
                    }, 900L);
                    if (pendingClearHistory && !userInteracted) {
                        final WebView fv = view;
                        final int mySeq = openSeq;
                        final String landUrl = url;
                        fv.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (mySeq == openSeq && !userInteracted && pendingClearHistory && landUrl.equals(fv.getUrl())) {
                                    try { fv.clearHistory(); } catch (Throwable ignore) {}
                                    pendingClearHistory = false;
                                    landingSettled = true;
                                }
                            }
                        }, 650L);
                    } else {
                        landingSettled = true;
                    }
                }

                applyPlayback();
                applyQuality();

                try {
                    CookieManager.getInstance().flush();
                } catch (Throwable ignore) {}

                try {
                    if (url != null && url.startsWith("http")) {
                        view.evaluateJavascript(envFixJs(url), null);
                    }
                    if (isBilibiliUrl(url)) {
                        view.evaluateJavascript(BILI_BYPASS_JS, null);
                        view.evaluateJavascript("(function(){try{function hg(){var sel=['.error-page','.error-container','.geo-block','.unavailable-tip','[class*=\"error-page\"]','[class*=\"unavailable\"]','[class*=\"geo\"]'];for(var i=0;i<sel.length;i++){var el=document.querySelector(sel[i]);if(el){var t=(el.innerText||'').toLowerCase();if(t.indexOf('area')!==-1||t.indexOf('region')!==-1||t.indexOf('copyright')!==-1||t.indexOf('available')!==-1){el.style.setProperty('display','none','important');}}}}hg();setTimeout(hg,1500);}catch(e){}})();", null);
                    } else if (isYtMusicUrl(url)) {
                        view.evaluateJavascript(YT_MUSIC_ADBLOCK_JS, null);
                    }
                    view.evaluateJavascript(SUPPRESS_APP_JS, null);
                    view.evaluateJavascript(MEDIA_PROBE_JS, null);
                    view.evaluateJavascript(ClaudeWebNav.JS_GEN_TYPE, null);      // the hand is native now (ClaudeHand): no page hand any more
                    view.evaluateJavascript("(function(){try{requestAnimationFrame(function(){window.dispatchEvent(new Event('resize'));window.dispatchEvent(new Event('scroll'));});setTimeout(function(){window.dispatchEvent(new Event('resize'));window.dispatchEvent(new Event('scroll'));},350);}catch(e){}})();", null);
                    if (isBilibiliUrl(url)) view.evaluateJavascript("(function(){  if(window.__stvKill)return;window.__stvKill=1;var runs=0;  function kill(){   runs++;   var els=document.querySelectorAll('div,section,aside,dialog');   var removed=false;   for(var i=0;i<els.length;i++){    var el=els[i],cs=window.getComputedStyle(el);    if(cs.position!=='fixed'&&cs.position!=='absolute')continue;    var tx=(el.innerText||'').toLowerCase();    if(tx.indexOf('upgraded our website')>-1&&tx.length<400){el.remove();removed=true;continue;}    if(tx.indexOf('this website uses cookies')>-1&&tx.length<700){     var bs=el.querySelectorAll('button,div,span,a'),hit=false;     for(var j=0;j<bs.length;j++){var bt=(bs[j].innerText||'').toLowerCase().trim();if(bt==='got it'||bt==='accept'||bt==='agree'){try{bs[j].click();hit=true;}catch(e){}break;}}     if(!hit)el.remove();     removed=true;    }   }   if(removed){    var all=document.querySelectorAll('div');    for(var k=0;k<all.length;k++){var e2=all[k],c2=window.getComputedStyle(e2);     if(c2.position==='fixed'&&e2.offsetWidth>=window.innerWidth*0.9&&e2.offsetHeight>=window.innerHeight*0.9&&(e2.innerText||'').trim()===''&&c2.backgroundColor!=='rgba(0, 0, 0, 0)')e2.remove();}    try{document.body.style.overflow='auto';document.documentElement.style.overflow='auto';}catch(e){}   }   if(runs<10)setTimeout(kill,600);  }  kill(); })();", null);        // the 'we have upgraded our website' box and the cookie bar
                } catch (Throwable ignore) {}

            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame() && cur >= 0) {
                    CharSequence d = android.os.Build.VERSION.SDK_INT >= 23 && error != null ? error.getDescription() : null;
                    showLoadingError(d != null ? "Load error: " + d : "Page could not load. Tap Retry or All Apps.");
                }
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                if (request != null && request.isForMainFrame() && errorResponse != null && errorResponse.getStatusCode() >= 500 && cur >= 0) {
                    showLoadingError("Service unavailable (" + errorResponse.getStatusCode() + "). Tap Retry or All Apps.");
                }
            }

            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view != webView) return false;
                final Activity a = hubActivity();
                final int reloadIdx = cur;
                if (webFrame != null) {
                    try { webFrame.removeView(view); } catch (Throwable ignore) {}
                }
                try { view.destroy(); } catch (Throwable ignore) {}
                if (a != null && webFrame != null) {
                    webView = newHubWebView(a);
                    setupWebView(webView);
                    webFrame.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
                    if (reloadIdx >= 0) open(reloadIdx);
                } else {
                    webView = null;
                }
                return true;
            }

            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
            }

        });

    }



    private static final String[] AD_HOSTS = {
        "doubleclick.net", "pubads.g.doubleclick.net", "securepubads.g.doubleclick.net", "ad.doubleclick.net",
        "googlesyndication.com", "pagead2.googlesyndication.com", "googleadservices.com", "googleads.", "adservice.google", "admob.com",
        "imasdk.googleapis.com", "ads.youtube.com", "2mdn.net", "s0.2mdn.net",
        "taboola.com", "outbrain.com", "criteo.", "rubiconproject.com", "pubmatic.com", "scorecardresearch.com",
        "adroll.com", "smartadserver.com", "adsrvr.org", "adnxs.com", "inmobi.com", "popads.net", "popcash.net",
        "propellerads.com", "adsterra.com", "exoclick.com", "adcash.com", "monetag.com", "onclickalgo.com",
        "yllix.com", "clickadu.com", "in-page-push.com", "doubleverify.com", "moatads.com", "adsafeprotected.com",
        "innovid.com", "spotxchange.com", "teads.tv", "amazon-adsystem.com",
        "chartbeat.com", "hotjar.com", "adform.net", "media.net", "appsflyer.com", "adjust.com", "singular.net"
    };



    private static boolean isAdHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        int colon = h.indexOf(':');
        if (colon > 0) h = h.substring(0, colon);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.isEmpty()) return false;
        if (isHostOrSubdomain(h, "bilibili.tv") || isHostOrSubdomain(h, "bilibili.com")
                || isHostOrSubdomain(h, "bstarstatic.com") || isHostOrSubdomain(h, "hdslb.com")
                || isHostOrSubdomain(h, "gaana.com") || isHostOrSubdomain(h, "gaanacdn.com")
                || h.equals("accounts.google.com") || h.startsWith("accounts.google.")
                || isHostOrSubdomain(h, "apis.google.com") || isHostOrSubdomain(h, "gstatic.com")
                || isHostOrSubdomain(h, "facebook.com") || isHostOrSubdomain(h, "apple.com")
                || isHostOrSubdomain(h, "twitter.com") || isHostOrSubdomain(h, "x.com")
                || isHostOrSubdomain(h, "branch.io") || isHostOrSubdomain(h, "app.link")
                || isHostOrSubdomain(h, "omtrdc.net") || isHostOrSubdomain(h, "demdex.net")) {
            return false;
        }
        if (h.startsWith("googleads.") || h.contains(".googleads.")
                || h.startsWith("adservice.google.") || h.contains(".adservice.google.")
                || h.startsWith("criteo.") || h.contains(".criteo.")) {
            return true;
        }
        for (String ad : AD_HOSTS) {
            if (ad.endsWith(".") || "adservice.google".equals(ad)) continue;
            if (isHostOrSubdomain(h, ad)) return true;
        }
        return false;
    }



    private String envFixJs(String url) {
        return buildEnvFixJs(url, uaMode == 1, uaMode == 2);
    }

    private static String buildEnvFixJs(String url) {
        return buildEnvFixJs(url, false, false);
    }

    private static String buildEnvFixJs(String url, boolean forceDesktop, boolean forceTablet) {
        String ul = url == null ? "" : url.toLowerCase(Locale.US);
        boolean spotify = !forceTablet && !forceDesktop && isSpotifyUrl(ul);
        boolean win = forceDesktop || (!forceTablet && needsWinDesktopUa(ul));
        String maj = chromeMajor;
        StringBuilder sb = new StringBuilder();
        sb.append("(function(){try{window.onbeforeunload=null;}catch(e){}");
        sb.append("try{Object.defineProperty(Navigator.prototype,'webdriver',{configurable:true,get:function(){return false;}});}catch(e){}");
        sb.append("try{if(navigator.webdriver!==false)Object.defineProperty(navigator,'webdriver',{configurable:true,get:function(){return false;}});}catch(e){}");
        if (spotify || win) {
            String plat = spotify ? "Linux" : "Windows";
            String navPlat = spotify ? "Linux x86_64" : "Win32";
            sb.append("try{var m='").append(maj).append("';");
            sb.append("var bs=[{brand:'Not(A:Brand',version:'24'},{brand:'Chromium',version:m},{brand:'Google Chrome',version:m}];");
            sb.append("var fvl=bs.map(function(b){return{brand:b.brand,version:b.version+'.0.0.0'};});");
            sb.append("var uad={brands:bs,mobile:false,platform:'").append(plat).append("',");
            sb.append("getHighEntropyValues:function(){return Promise.resolve({brands:bs,mobile:false,platform:'").append(plat).append("',platformVersion:'6.6.0',architecture:'x86',bitness:'64',model:'',uaFullVersion:m+'.0.0.0',fullVersionList:fvl});},");
            sb.append("toJSON:function(){return{brands:bs,mobile:false,platform:'").append(plat).append("'};}};");
            sb.append("Object.defineProperty(Navigator.prototype,'userAgentData',{configurable:true,get:function(){return uad;}});");
            sb.append("Object.defineProperty(Navigator.prototype,'platform',{configurable:true,get:function(){return '").append(navPlat).append("';}});");
            sb.append("if(!window.chrome)window.chrome={runtime:{},app:{isInstalled:false}};");
            sb.append("}catch(e){}");
        } else {
            sb.append("try{var cu=navigator.userAgentData;if(cu&&cu.brands&&!window.__stvUadPatched){window.__stvUadPatched=1;");
            sb.append("var nb=cu.brands.map(function(b){return /webview/i.test(b.brand)?{brand:'Google Chrome',version:b.version}:b;});");
            sb.append("var oh=cu.getHighEntropyValues?cu.getHighEntropyValues.bind(cu):null;");
            sb.append("var pu={brands:nb,mobile:true,platform:cu.platform||'Android',");
            sb.append("getHighEntropyValues:function(h){return oh?oh(h).then(function(r){if(r){if(r.brands)r.brands=nb;if(r.fullVersionList)r.fullVersionList=r.fullVersionList.map(function(x){return /webview/i.test(x.brand)?{brand:'Google Chrome',version:x.version}:x;});r.mobile=true;}return r;}):Promise.resolve({brands:nb,mobile:true,platform:'Android'});},");
            sb.append("toJSON:function(){return{brands:nb,mobile:true,platform:cu.platform||'Android'};}};");
            sb.append("Object.defineProperty(Navigator.prototype,'userAgentData',{configurable:true,get:function(){return pu;}});");
            sb.append("}}catch(e){}");
            sb.append("try{if(!('maxTouchPoints' in navigator)||navigator.maxTouchPoints<5)Object.defineProperty(Navigator.prototype,'maxTouchPoints',{configurable:true,get:function(){return 5;}});}catch(e){}");
            sb.append("try{if(!('ontouchstart' in window))window.ontouchstart=null;}catch(e){}");
        }
        sb.append("})();");
        return sb.toString();
    }

    private static final String SUPPRESS_APP_CSS =
            "[class*=\"install-app\" i],[class*=\"installapp\" i],[class*=\"get-app\" i],[class*=\"getapp\" i],"
            + "[class*=\"open-app\" i],[class*=\"openapp\" i],[class*=\"open-in-app\" i],[class*=\"openinapp\" i],"
            + "[class*=\"download-app\" i],[class*=\"downloadapp\" i],[class*=\"continue-in-app\" i],[class*=\"continueinapp\" i],"
            + "[id*=\"install-app\" i],[id*=\"open-app\" i],[id*=\"get-app\" i],[class*=\"smartbanner\" i],[id*=\"smartbanner\" i],"
            + "[class*=\"app-banner\" i],[class*=\"appbanner\" i],[class*=\"download-banner\" i],[class*=\"app-download\" i],"
            + "[class*=\"appdownload\" i],[class*=\"app-prompt\" i],[class*=\"appprompt\" i],[class*=\"app-install\" i],"
            + "[class*=\"appinstall\" i],[class*=\"open_app\" i],[class*=\"mobile-app-bar\" i],[class*=\"app-cta-banner\" i],"
            + "[class*=\"app-drawer-prompt\" i],[class*=\"app-download-bar\" i],.getAppBtn,.playStore,.appleStore,.appAdTopBox,.appAdBottomBox,"
            + "a[href*=\"play.google.com/store\"],a[href*=\"apps.apple.com\"],a[href*=\"onelink.me\"],a[href*=\".app.link\"],a[href*=\"smart.link\"],a[href*=\"spotify.link\"],a[href*=\"sng.link\"],a[href*=\"adj.st\"],a[href=\"/download\" i],a[href*=\"/download?\" i],a[data-testid*=\"install\" i],button[data-testid*=\"install\" i],a[href^=\"intent://\"],a[href^=\"market://\"],"
            + "[aria-label=\"Open app\" i],[aria-label=\"Get app\" i],[aria-label=\"Get the app\" i],[aria-label=\"Open in app\" i],"
            + "[data-testid*=\"open-app\" i],[data-testid*=\"open_app\" i],[data-testid*=\"get-app\" i],[data-testid*=\"app-banner\" i],"
            + "button[aria-label*=\"open in app\" i],a:not([href*=\"/watch\"]):not([href*=\"/playlist\"])[aria-label*=\"open in app\" i],[role=\"button\"][aria-label*=\"open in app\" i],"
            + "button[aria-label*=\"get the app\" i],a:not([href*=\"/watch\"]):not([href*=\"/playlist\"])[aria-label*=\"get the app\" i],[role=\"button\"][aria-label*=\"get the app\" i],"
            + "[class*=\"app\" i][aria-label*=\"get app\" i],[class*=\"banner\" i][aria-label*=\"get app\" i],[class*=\"upsell\" i][aria-label*=\"get app\" i],"
            + "[aria-label*=\"download the\" i][aria-label*=\"app\" i],[aria-label=\"Get Gaana Plus\" i],a[href*=\"topbar_GetGaanaPlus\" i],"
            + "ytmusic-mealbar-promo-renderer,ytmusic-full-bleed-upsell-dialog-renderer,ytmusic-upsell-dialog-renderer,"
            + "[data-testid=\"ad-slot\" i],[data-testid*=\"masthead-ad\" i],[aria-label=\"Sponsored\" i],[aria-label*=\"Advertisement\" i],.ad-container,.ad-banner,[id^=\"div-gpt-ad\"]"
            + "{display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;margin:0!important;padding:0!important;overflow:hidden!important;pointer-events:none!important;}"
            + "ytmusic-guide-entry-renderer:has(a[href*=\"intent://\"],a[href*=\"play.google.com\"],[aria-label=\"Open App\" i],[aria-label=\"Get App\" i],[aria-label*=\"Open in App\" i],[aria-label*=\"Get the App\" i])"
            + "{display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;margin:0!important;padding:0!important;overflow:hidden!important;pointer-events:none!important;}"
            + "html,body{overscroll-behavior-y:contain;touch-action:pan-x pan-y;}"
            + "input[type=\"range\"],[role=\"slider\"],.ytp-progress-bar,.bstar-progress,[class*=\"seekbar\" i],[class*=\"scrubber\" i]{touch-action:none!important;}"
            + "[role=\"list\"],[class*=\"tray\" i]:not(.slick-track),[class*=\"horizontal\" i],[class*=\"rail\" i],[class*=\"shelf\" i],[data-testid*=\"tray\" i],[data-testid*=\"rail\" i],[data-testid*=\"shelf\" i],[data-testid*=\"list\" i]{touch-action:pan-x pan-y!important;-webkit-overflow-scrolling:touch!important;}"
            + ":fullscreen,:-webkit-full-screen{overflow:hidden!important;}"
            + ":fullscreen *,:-webkit-full-screen *{touch-action:auto!important;}"
            + "::-webkit-scrollbar{display:none!important;width:0!important;height:0!important;}";

    private static final String SUPPRESS_APP_JS =
            "(function(){"
            + "try{window.onbeforeunload=null;}catch(e){}"
            + "try{if(!window.__stvTouchUnlock){window.__stvTouchUnlock=1;window.__stvLastScrollAt=0;window.__stvNoClkUntil=0;"
            + "var _markScr=function(){window.__stvLastScrollAt=Date.now();};"
            + "window.addEventListener('scroll',_markScr,{passive:true,capture:true});"
            + "window.addEventListener('touchmove',_markScr,{passive:true,capture:true});"
            + "var __st=null;"
            + "function findShelfChevron(el,goRight){var words=goRight?['next','right','forward']:['prev','left','back','previous'];var p=el;for(var u=0;p&&p!==document.body&&u<7;u++,p=p.parentElement){var btns=p.querySelectorAll('button,[role=\"button\"]');if(!btns||btns.length>24)continue;for(var i=0;i<btns.length;i++){var b=btns[i];if(b.disabled||b.getAttribute('aria-disabled')==='true')continue;var al=((b.getAttribute('aria-label')||'')+' '+(b.getAttribute('data-testid')||'')+' '+(b.getAttribute('title')||'')).toLowerCase();for(var w=0;w<words.length;w++){if(al.indexOf(words[w])>=0)return b;}}}return null;}"
            + "window.addEventListener('touchstart',function(ev){try{if(document.fullscreenElement||document.webkitFullscreenElement||!ev.touches||ev.touches.length!==1){__st=null;return;}var t=ev.touches[0];__st={x0:t.clientX,y0:t.clientY,el:ev.target};}catch(e){__st=null;}},{passive:true,capture:true});"
            + "window.addEventListener('touchend',function(ev){try{if(!__st)return;var ct=ev.changedTouches&&ev.changedTouches[0];var dx=ct?(ct.clientX-__st.x0):0,dy=ct?(ct.clientY-__st.y0):0;if(Math.abs(dx)>75&&Math.abs(dx)>Math.abs(dy)*1.8){window.__stvNoClkUntil=Date.now()+280;if(Date.now()-(window.__stvLastScrollAt||0)>120){var btn=findShelfChevron(__st.el,dx<0);if(btn){try{btn.click();}catch(e){}}}}__st=null;}catch(e){__st=null;}},{passive:true,capture:true});"
            + "}}catch(e){}"
            + "var CSS='" + SUPPRESS_APP_CSS + "';"
            + "function addStyle(r){try{if(!r)return;var tgt=(r.nodeType===9)?(r.head||r.body):r;if(!tgt||tgt.nodeType===9)return;var id='stv_suppress_app';if(r.getElementById?r.getElementById(id):r.querySelector('#'+id))return;var st=document.createElement('style');st.id=id;st.textContent=CSS;tgt.appendChild(st);}catch(e){}}"
            + "addStyle(document);"
            + "var APP_CTA_RE=/^(open(\\s+(in|on|with|the))?\\s*(mobile\\s*)?app|open\\s+now|get(\\s+(the|our|free))?\\s*app|get\\s+gaana(\\s+(plus|app))?|continue\\s+(in|on|with)\\s+(the\\s+)?app|use\\s+(the\\s+)?(mobile\\s+)?app|switch\\s+to\\s+(the\\s+)?app|download(\\s+(the|our))?\\s*app|install(\\s+(the|our))?\\s*app|watch\\s+(in|on)\\s+(the\\s+)?app|listen\\s+(in|on)\\s+(the\\s+)?app|try\\s+(the\\s+)?app|view\\s+in\\s+app|get\\s+it\\s+on\\s+google\\s+play)(\\s|!|$)/i;"
            + "var STANDALONE_OPEN_RE=/^(open|open\\s+now|install|get\\s+app)$/i;"
            + "var SAFE_UI_RE=/menu|nav|sidebar|drawer|search|filter|sort|setting|fullscreen|expand|more|option|dropdown|accordion|caption|subtitle|audio|quality|episode|season|chapter|share|info|profile|account|login|sign|library|home|queue|lyrics|next|prev|back/i;"
            + "var CONTENT_HREF_RE=/\\/(watch|video|movie|show|episode|track|album|playlist|artist|podcast|browse|search|login|signin|auth)/i;"
            + "var APP_ARIA_RE=/(open\\s+in\\s+app|^open\\s+app$|^install\\s+app$|get\\s+the\\s+app|install\\s+the\\s+app|download\\s+(the\\s+)?(gaana|spotify|hotstar|jiohotstar|saavn|jiosaavn|zee5|sonyliv|prime|netflix|hungama|stage|chaupal|hoichoi|sun\\s*nxt|mx|kukufm|audiomack|pocketfm)?\\s*app|get\\s+gaana\\s+(app|plus)|continue\\s+(in|on)\\s+app)/i;"
            + "var STORE_HREF_RE=/(play\\.google\\.com\\/store|apps\\.apple\\.com|onelink\\.me|\\.app\\.link|smart\\.link|spotify\\.link|sng\\.link|adj\\.st|bnc\\.lt|^intent:\\/\\/|^market:\\/\\/|^spotify:\\/\\/|^gaana:\\/\\/|^hotstar:\\/\\/)/i;"
            + "function isRootShell(n){if(!n||n===document.body||n===document.documentElement)return true;var id=(n.id||'').toLowerCase();if(id==='root'||id==='app'||id==='__next')return true;var tg=(n.tagName||'').toUpperCase();if(tg==='MAIN'||tg==='HEADER'||tg==='NAV')return true;if(n.querySelector&&n.querySelector('#root,#app,#__next,main,header,video,audio,ytmusic-player-bar,input,textarea'))return true;return false;}"
            + "function hideNode(n){if(!n||n.__stvHid||isRootShell(n))return;try{var r=n.getBoundingClientRect();var cs=getComputedStyle(n);var isSheet=(cs&&(cs.position==='fixed'||cs.position==='sticky'));if(r&&((!isSheet&&(r.width>380&&r.height>300))||(r.height>520)))return;}catch(e){}n.__stvHid=1;try{n.style.setProperty('display','none','important');n.style.setProperty('visibility','hidden','important');n.style.setProperty('height','0','important');n.style.setProperty('pointer-events','none','important');}catch(e){}}"
            + "function scanRoot(root){"
            + "  if(!root)return;"
            + "  try{"
            + "    var clickBtns=root.querySelectorAll('button,a,[role=\"button\"],[role=\"dialog\"] span,[class*=\"upsell\" i] span,[class*=\"banner\" i] span,[class*=\"app\" i] span');"
            + "    for(var c=0;c<clickBtns.length;c++){"
            + "      var b=clickBtns[c];if(b.__stvClk)continue;"
            + "      var bt=(b.textContent||'').replace(/\\s+/g,' ').trim().toLowerCase();"
            + "      if(bt==='continue in browser'||bt==='continue on web'||bt==='stay on web'||bt==='use web'||bt==='watch on web'||bt==='listen on web'||bt==='browse without app'||bt==='continue to web'||bt==='use desktop site'"
            + "         ||((bt==='not now'||bt==='dismiss'||bt==='no thanks'||bt==='maybe later')&&b.closest&&b.closest('[class*=\"app\" i],[class*=\"banner\" i],[class*=\"install\" i],[class*=\"smartbanner\" i],[class*=\"upsell\" i],[role=\"dialog\"]'))){"
            + "        b.__stvClk=1;try{b.click();}catch(e){}"
            + "      }"
            + "    }"
            + "    var els=root.querySelectorAll('button,a,[role=\"button\"],[role=\"link\"],yt-button-renderer,ytm-button-renderer,tp-yt-paper-button,yt-chip-cloud-chip-renderer,[class*=\"getApp\" i],[class*=\"openApp\" i],[class*=\"open-app\" i],[class*=\"openInApp\" i],[class*=\"app-banner\" i],[class*=\"appBanner\" i],[class*=\"smartbanner\" i],[id*=\"smartbanner\" i],[class*=\"app-prompt\" i],[class*=\"app-modal\" i],[class*=\"app-dialog\" i],[data-testid*=\"open\" i],ytmusic-mealbar-promo-renderer,ytmusic-full-bleed-upsell-dialog-renderer,ytmusic-upsell-dialog-renderer');"
            + "    for(var i=0;i<els.length;i++){"
            + "      var el=els[i];if(el.__stvHid||isRootShell(el))continue;"
            + "      var tag=el.tagName?el.tagName.toLowerCase():'';"
            + "      var hr=el.getAttribute?(el.getAttribute('href')||''):'';"
            + "      var al=el.getAttribute?(el.getAttribute('aria-label')||''):'';"
            + "      var tt=el.getAttribute?(el.getAttribute('title')||''):'';"
            + "      var cl=(typeof el.className==='string'?el.className:'')+' '+(el.id||'')+' '+(el.getAttribute?(el.getAttribute('data-testid')||''):'');"
            + "      var tx=(el.innerText||el.textContent||'').replace(/[^\\x20-\\x7E\\u0900-\\u097F]+/g,' ').replace(/\\s+/g,' ').trim();"
            + "      if(hr&&!STORE_HREF_RE.test(hr)&&(hr.indexOf('/watch')>-1||hr.indexOf('/playlist')>-1))continue;"
            + "      var hit=false;"
            + "      if(tag.indexOf('upsell')>-1||tag.indexOf('mealbar')>-1)hit=true;"
            + "      else if(STORE_HREF_RE.test(hr))hit=true;"
            + "      else if(APP_ARIA_RE.test(al)||APP_ARIA_RE.test(tt))hit=true;"
            + "      else if(tx.length>0&&tx.length<=48&&APP_CTA_RE.test(tx))hit=true;"
            + "      else if(STANDALONE_OPEN_RE.test(tx)&&!SAFE_UI_RE.test(al+' '+tt+' '+cl)&&(!hr||!CONTENT_HREF_RE.test(hr)))hit=true;"
            + "      else if(/(getapp|openapp|open-app|open-in-app|openinapp|get-app|install-app|smartbanner|app-banner|appbanner|download-app|continue-in-app|playstore|applestore|appadtopbox|appadbottombox)/i.test(cl)){hit=tx.length<240;}"
            + "      if(hit){"
            + "        hideNode(el);"
            + "        var wrap=el.closest?el.closest('[class*=\"banner\" i],[class*=\"smartbanner\" i],[class*=\"app-bar\" i],[class*=\"prompt\" i],[class*=\"upsell\" i],[class*=\"open-app\" i],[class*=\"get-app\" i],[role=\"dialog\"],.appAdTopBox,.appAdBottomBox'):null;"
            + "        if(wrap&&!isRootShell(wrap)){"
            + "          var wr=wrap.getBoundingClientRect();"
            + "          var wt=(wrap.innerText||'').trim();"
            + "          if(wr.height>0&&wr.height<=340&&wt.length<300&&!wrap.querySelector('.wrapper,nav a+a+a'))hideNode(wrap);"
            + "        }"
            + "      }"
            + "    }"
            + "  }catch(e){}"
            + "}"
            + "function unlockScrollOnce(){"
            + "  if(window.__stvInitScr)return;window.__stvInitScr=1;"
            + "  try{"
            + "    if(document.fullscreenElement||document.webkitFullscreenElement)return;"
            + "    if(document.body){"
            + "      var bs=getComputedStyle(document.body);"
            + "      if(bs.overflowY==='hidden'||bs.overflowY==='clip')document.body.style.setProperty('overflow-y','auto','important');"
            + "      if(document.body.style.position==='fixed')document.body.style.setProperty('position','relative','important');"
            + "    }"
            + "    if(document.documentElement){"
            + "      var ds=getComputedStyle(document.documentElement);"
            + "      if(ds.overflowY==='hidden'||ds.overflowY==='clip')document.documentElement.style.setProperty('overflow-y','auto','important');"
            + "    }"
            + "  }catch(e){}"
            + "}"
            + "function purgeAppPrompts(){addStyle(document);scanRoot(document);unlockScrollOnce();}"
            + "purgeAppPrompts();"
            + "if(!window.__stvRescan){window.__stvRescan=1;setTimeout(purgeAppPrompts,1200);setTimeout(purgeAppPrompts,3200);}"
            + "if(!document.head&&!document.body&&!window.__stv_dcl){try{window.__stv_dcl=1;document.addEventListener('DOMContentLoaded',purgeAppPrompts,{once:true});}catch(e){}}"
            + "if(!window.__stv_obs){"
            + "  try{"
            + "    var __stvOt=document.body||document.documentElement||document;"
            + "    if(__stvOt){"
            + "      var __stvT=null,__stvPend=[];"
            + "      var __stvSched=function(delay){"
            + "        if(__stvT)return;"
            + "        __stvT=setTimeout(function(){"
            + "          __stvT=null;"
            + "          if(Date.now()-(window.__stvLastScrollAt||0)<1100){__stvSched(900);return;}"
            + "          addStyle(document);"
            + "          var batch=__stvPend.splice(0,6);"
            + "          for(var i=0;i<batch.length;i++)scanRoot(batch[i]);"
            + "          __stvPend.length=0;"
            + "        },delay);"
            + "      };"
            + "      var __stvMo=new MutationObserver(function(muts){"
            + "        if(Date.now()-(window.__stvLastScrollAt||0)<800)return;"
            + "        var hasEl=false;"
            + "        for(var m=0;m<muts.length;m++){"
            + "          var an=muts[m].addedNodes;"
            + "          if(an&&an.length){for(var k=0;k<an.length;k++){var nd=an[k];if(nd.nodeType===1){if(nd.closest&&nd.closest('[data-testid*=\"tray\" i],[class*=\"tray\" i],[class*=\"carousel\" i]'))continue;if(__stvPend.length<6)__stvPend.push(nd);hasEl=true;}}}"
            + "        }"
            + "        if(hasEl)__stvSched(1400);"
            + "      });"
            + "      __stvMo.observe(__stvOt,{childList:true,subtree:true});"
            + "      window.__stv_obs=__stvMo;"
            + "    }"
            + "  }catch(e){}"
            + "}"
            + "})();";

    private static final String MEDIA_PROBE_JS =
            "(function(){if(window.__stvMediaProbe)return;window.__stvMediaProbe=1;window.__stvLastMp='';"
            + "setInterval(function(){try{"
            + "  var isFs=!!(document.fullscreenElement||document.webkitFullscreenElement);"
            + "  if(!isFs && Date.now()-(window.__stvLastScrollAt||0)<1200)return;"
            + "  var vs=document.querySelectorAll('video'),as=document.querySelectorAll('audio');"
            + "  var hv=false,m=null;"
            + "  for(var i=0;i<vs.length;i++){if(!isFs && (vs[i].paused||vs[i].readyState<1))continue;var r=isFs?null:vs[i].getBoundingClientRect();var realPlay=(!vs[i].muted&&(r?r.width>=200&&r.height>=120:true))||(vs[i].duration>20);if(isFs||realPlay){hv=true;m=vs[i];break;}}"
            + "  if(!m&&as.length>0){for(var j=0;j<as.length;j++){if(!as[j].paused||as[j].duration>0){m=as[j];break;}}if(!m)m=as[0];}"
            + "  if(window.StvBiliBridge&&window.StvBiliBridge.onMediaProgress){"
            + "    var isAd=!!document.querySelector('.ad-showing,.ad-interrupting');"
            + "    var c=(m&&!isAd&&isFinite(m.currentTime))?m.currentTime:0;"
            + "    var d=(m&&!isAd&&isFinite(m.duration))?m.duration:0;"
            + "    var p=m?!!m.paused:true;"
            + "    var sig=Math.floor(c)+'|'+Math.floor(d)+'|'+p+'|'+hv;"
            + "    if(sig!==window.__stvLastMp){window.__stvLastMp=sig;window.StvBiliBridge.onMediaProgress(c,d,p,hv);}"
            + "  }"
            + "}catch(e){}},900);})();";

    private static boolean isYtMusicUrl(String url) {
        return url != null && url.toLowerCase(Locale.US).contains("music.youtube.com");
    }

    private static final String YT_MUSIC_ADBLOCK_JS =
        "(function(){"
        + "if(window.__stvYtmAb)return;window.__stvYtmAb=true;"
        + "if(document._stvAdd===undefined){document._stvAdd=document.addEventListener;document.addEventListener=function(e,n,t){if(e!=='visibilitychange'){return document._stvAdd.apply(this,arguments);}};}"
        + "if(window._stvAdd===undefined){window._stvAdd=window.addEventListener;window.addEventListener=function(e,n,t){if(e==='beforeunload'){return;}return window._stvAdd.apply(this,arguments);};}"
        + "try{window.onbeforeunload=null;Object.defineProperty(window,'onbeforeunload',{configurable:true,get:function(){return null;},set:function(){}});Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return 'visible';}});}catch(x){}"
        + "var AK=['adSlotRenderer','promotedSparklesWebRenderer','promotedVideoRenderer','displayAdRenderer','compactPromotedVideoRenderer','inFeedAdLayoutRenderer','statementBannerRenderer','brandVideoSingletonRenderer','brandVideoShelfRenderer','mealbarPromoRenderer','primetimePromoRenderer','bannerPromoRenderer','promotedSparklesTextSearchRenderer','feedNudgeRenderer','tvAdTileRenderer'];"
        + "function isA(it){if(!it||typeof it!=='object')return false;for(var i=0;i<AK.length;i++){if(it[AK[i]])return true;}if(it.style==='BADGE_STYLE_TYPE_AD'||it.isAd===true)return true;var c=it.richItemRenderer&&it.richItemRenderer.content;if(c){for(var j=0;j<AK.length;j++){if(c[AK[j]])return true;}if(c.style==='BADGE_STYLE_TYPE_AD'||c.isAd===true)return true;}var s=it.richSectionRenderer&&it.richSectionRenderer.content;if(s&&(s.statementBannerRenderer||s.brandVideoShelfRenderer||s.mealbarPromoRenderer))return true;return false;}"
        + "function sf(o,d){if(!o||typeof o!=='object'||d>14)return;if(Array.isArray(o)){for(var i=o.length-1;i>=0;i--){if(isA(o[i]))o.splice(i,1);else sf(o[i],d+1);}return;}for(var k in o){if(o.hasOwnProperty(k)&&o[k]&&typeof o[k]==='object')sf(o[k],d+1);}}"
        + "function stripAdFields(o,d){if(!o||typeof o!=='object'||d>4)return;if(Array.isArray(o)){for(var i=0;i<o.length;i++)stripAdFields(o[i],d+1);return;}if(o.contents||o.onResponseReceivedActions||o.onResponseReceivedCommands||o.continuationContents)sf(o,0);if(o.adPlacements)o.adPlacements=[];if(o.playerAds)o.playerAds=[];if(o.adSlots)o.adSlots=[];if(o.adBreaks)o.adBreaks=[];if(o.adBreakHeartbeatParams)delete o.adBreakHeartbeatParams;if(o.adBreakParams)delete o.adBreakParams;if(o.playerConfig&&o.playerConfig.ssapConfig)delete o.playerConfig.ssapConfig;if(o.playerResponse&&typeof o.playerResponse==='object')stripAdFields(o.playerResponse,d+1);if(o.watchNextResponse&&typeof o.watchNextResponse==='object')stripAdFields(o.watchNextResponse,d+1);if(o.response&&typeof o.response==='object')stripAdFields(o.response,d+1);}"
        + "function ca(data){try{if(data&&typeof data==='object')stripAdFields(data,0);}catch(x){}return data;}"
        + "function hasAdMk(s){return typeof s==='string'&&(s.indexOf('adPlacements')>-1||s.indexOf('adSlots')>-1||s.indexOf('adBreaks')>-1||s.indexOf('playerAds')>-1||s.indexOf('adSlotRenderer')>-1||s.indexOf('adBreakHeartbeatParams')>-1||s.indexOf('adBreakParams')>-1||s.indexOf('ssapConfig')>-1);}"
        + "function stripXssi(s){if(typeof s==='string'&&s.slice(0,4)===\")]}'\"){var nl=s.indexOf('\\n');if(nl>-1)return [s.slice(0,nl+1),s.slice(nl+1)];}return ['',s];}"
        + "function scrubStr(s){if(!hasAdMk(s))return s;var pr=stripXssi(s),xssi=pr[0],body=pr[1];if(body.indexOf('\\n')>-1){var sep=body.indexOf('\\r\\n')>-1?'\\r\\n':'\\n';var lines=body.split(sep),chg=false;for(var i=0;i<lines.length;i++){var ln=lines[i]?lines[i].trim():'';if(ln&&(ln.charAt(0)==='{'||ln.charAt(0)==='[')&&hasAdMk(ln)){try{lines[i]=JSON.stringify(ca(_p(ln)));chg=true;}catch(e){}}}if(chg)return xssi+lines.join(sep);}try{return xssi+JSON.stringify(ca(_p(body)));}catch(e){}return s;}"
        + "var _p=JSON.parse;"
        + "try{JSON.parse=function(s){var r=_p.apply(this,arguments);if(typeof s==='string'&&hasAdMk(s))return ca(r);return r;};}catch(x){}"
        + "try{var _j=Response.prototype.json;Response.prototype.json=function(){return _j.apply(this,arguments).then(ca);};}catch(x){}"
        + "try{var _t=Response.prototype.text;Response.prototype.text=function(){return _t.apply(this,arguments).then(scrubStr);};}catch(x){}"
        + "try{if(window.fetch&&!window.fetch.__stvWrap){var _wf=window.fetch;var isYtmAdUrl=function(u){return u.indexOf('/pagead/')>-1||u.indexOf('/api/stats/ads')>-1||u.indexOf('/ptracking')>-1||u.indexOf('get_midroll')>-1||u.indexOf('ad_break')>-1||u.indexOf('/youtubei/v1/ad_')>-1;};var isYtmApiUrl=function(u){return u.indexOf('/youtubei/v1/player')>-1||u.indexOf('/youtubei/v1/get_watch')>-1||u.indexOf('/youtubei/v1/next')>-1||u.indexOf('/youtubei/v1/browse')>-1||u.indexOf('/youtubei/v1/reel')>-1||u.indexOf('/youtubei/v1/search')>-1;};var wrapRes=function(r){if(!r)return r;var rt=r.text?r.text.bind(r):null,rj=r.json?r.json.bind(r):null,rc=r.clone?r.clone.bind(r):null;if(rt){r.text=function(){return rt().then(scrubStr);};r.json=function(){return rt().then(function(t){var b=stripXssi(scrubStr(t))[1];return ca(_p(b));});};}else if(rj){r.json=function(){return rj().then(ca);};}if(rc){r.clone=function(){return wrapRes(rc());};}return r;};window.fetch=function(req,init){var u=typeof req==='string'?req:(req&&req.url)||'';if(isYtmAdUrl(u)){return Promise.resolve(new Response('{}',{status:200,headers:{'Content-Type':'application/json'}}));}return _wf.apply(this,arguments).then(function(res){if(!res||!u||!isYtmApiUrl(u))return res;try{return wrapRes(res);}catch(e){}return res;});};window.fetch.__stvWrap=1;}}catch(x){}"
        + "try{var _xo=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){this.__su=String(u||'');this.__stvYtmTxt=undefined;this.__stvYtmRs=undefined;return _xo.apply(this,arguments);};var _xs=XMLHttpRequest.prototype.send;XMLHttpRequest.prototype.send=function(){var u=this.__su||'';if(u.indexOf('/pagead/')>-1||u.indexOf('/api/stats/ads')>-1||u.indexOf('/ptracking')>-1||u.indexOf('get_midroll')>-1||u.indexOf('ad_break')>-1||u.indexOf('/youtubei/v1/ad_')>-1){var self=this;setTimeout(function(){try{var rt=self.responseType;var rv=(rt==='json')?{}:(rt==='arraybuffer'&&typeof ArrayBuffer!=='undefined'?new ArrayBuffer(0):(rt==='blob'&&typeof Blob!=='undefined'?new Blob(['{}'],{type:'application/json'}):'{}'));Object.defineProperty(self,'readyState',{configurable:true,get:function(){return 4;}});Object.defineProperty(self,'status',{configurable:true,get:function(){return 200;}});Object.defineProperty(self,'responseText',{configurable:true,get:function(){return '{}';}});Object.defineProperty(self,'response',{configurable:true,get:function(){return rv;}});}catch(e){}try{self.dispatchEvent(new Event('readystatechange'));}catch(e){}if(self.onreadystatechange)try{self.onreadystatechange();}catch(e){}try{self.dispatchEvent(new Event('load'));}catch(e){}if(self.onload)try{self.onload();}catch(e){}try{self.dispatchEvent(new Event('loadend'));}catch(e){}if(self.onloadend)try{self.onloadend();}catch(e){}},0);return;}if(!this.__stvYtmHook&&(u.indexOf('/youtubei/v1/player')>-1||u.indexOf('/youtubei/v1/get_watch')>-1||u.indexOf('/youtubei/v1/next')>-1||u.indexOf('/youtubei/v1/browse')>-1||u.indexOf('/youtubei/v1/reel')>-1||u.indexOf('/youtubei/v1/search')>-1)){this.__stvYtmHook=1;try{var xhr=this,proto=XMLHttpRequest.prototype,td=Object.getOwnPropertyDescriptor(proto,'responseText'),rd=Object.getOwnPropertyDescriptor(proto,'response');if(td&&td.get){Object.defineProperty(xhr,'responseText',{configurable:true,get:function(){var rt=td.get.call(xhr);if(xhr.readyState!==4)return rt;if(xhr.__stvYtmTxt!==undefined)return xhr.__stvYtmTxt;var c=scrubStr(rt);xhr.__stvYtmTxt=c;return c;}});}if(rd&&rd.get){Object.defineProperty(xhr,'response',{configurable:true,get:function(){var rv=rd.get.call(xhr);if(xhr.readyState!==4)return rv;if(xhr.__stvYtmRs!==undefined)return xhr.__stvYtmRs;var c2=rv;if(typeof rv==='string')c2=scrubStr(rv);else if(rv&&typeof rv==='object'&&!(rv instanceof ArrayBuffer)&&!(rv instanceof Blob))c2=ca(rv);xhr.__stvYtmRs=c2;return c2;}});}}catch(e){}}return _xs.apply(this,arguments);};}catch(x){}"
        + "try{var _ipr=window.ytInitialPlayerResponse;Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,get:function(){return _ipr;},set:function(v){_ipr=ca(v);}});if(_ipr)_ipr=ca(_ipr);var _ida=window.ytInitialData;Object.defineProperty(window,'ytInitialData',{configurable:true,get:function(){return _ida;},set:function(v){_ida=ca(v);}});if(_ida)_ida=ca(_ida);if(window.ytplayer&&window.ytplayer.config&&window.ytplayer.config.args){var ag=window.ytplayer.config.args;var pr=ag.player_response;if(typeof pr==='string')ag.player_response=scrubStr(pr);else if(pr&&typeof pr==='object')ca(pr);var rpr=ag.raw_player_response;if(typeof rpr==='string')ag.raw_player_response=scrubStr(rpr);else if(rpr&&typeof rpr==='object')ca(rpr);}}catch(x){}"
        + "try{var st=document.getElementById('__stv_ytm_css');if(!st){st=document.createElement('style');st.id='__stv_ytm_css';st.textContent='ytmusic-mealbar-promo-renderer,ytmusic-statement-banner-renderer,ytmusic-full-bleed-upsell-dialog-renderer,ytmusic-upsell-dialog-renderer,ytmusic-ad-slot-renderer,ytm-ad-slot-renderer,ad-slot-renderer,button[aria-label=\"Open App\" i],button[aria-label=\"Get App\" i],button[aria-label*=\"Open in App\" i],button[aria-label*=\"Get the App\" i],a[href*=\"intent://\"][aria-label*=\"App\" i],a[href*=\"play.google.com\"][aria-label*=\"App\" i],[is-ads],.ytp-ad-module,.video-ads,.ytp-ad-player-overlay,.ytp-ad-overlay-container{display:none!important;}ytmusic-guide-entry-renderer:has(a[href*=\"intent://\"],a[href*=\"play.google.com\"],[aria-label=\"Open App\" i],[aria-label=\"Get App\" i],[aria-label*=\"Open in App\" i],[aria-label*=\"Get the App\" i]){display:none!important;}.ad-showing video{opacity:0!important;}';(document.head||document.documentElement).appendChild(st);}}catch(x){}"
        + "function hideYtmDrawerApp(){try{var ge=document.querySelectorAll('ytmusic-guide-entry-renderer');for(var i=0;i<ge.length;i++){var el=ge[i];if(el.__stvHid)continue;var t=(el.innerText||el.textContent||'').replace(/\\s+/g,' ').trim().toLowerCase();var a=el.querySelector('a[href]');var h=a?(a.getAttribute('href')||''):'';if(t==='open app'||t==='get app'||h.indexOf('intent://')>-1||h.indexOf('play.google.com')>-1){el.__stvHid=1;el.style.setProperty('display','none','important');}}}catch(e){}}"
        + "function skipYtmAd(){try{var mp=document.getElementById('movie_player');var v=(mp&&mp.querySelector('video,audio'))||document.querySelector('#movie_player video,video.html5-main-video,video,audio');var adState=(mp&&mp.getAdState)?mp.getAdState():-1;var isAd=!!document.querySelector('.ad-showing,.ad-interrupting')||adState===1;var sks=document.querySelectorAll('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-slot button,[class*=\"skip-ad-button\"]');for(var i=0;i<sks.length;i++){try{var sb=sks[i];if(!sb||sb.disabled||sb.getAttribute('aria-disabled')==='true')continue;var sl=sb.closest?sb.closest('.ytp-ad-skip-button-slot'):null;if(sb.offsetParent!==null||(isAd&&getComputedStyle(sb).display!=='none'&&(!sl||getComputedStyle(sl).display!=='none')))sb.click();}catch(e){}}if(isAd&&v){window.__stvYtmAd=1;try{if(mp&&mp.skipAd)mp.skipAd();}catch(e){}if(v.__stvWasMuted===undefined)v.__stvWasMuted=!!v.muted;if(v.__stvWasRate===undefined)v.__stvWasRate=(v.playbackRate&&v.playbackRate>0&&v.playbackRate<=4)?v.playbackRate:(window.__stvSpeed||1);v.muted=true;try{if(v.playbackRate!==4)v.playbackRate=4;}catch(e){}var dur=v.duration,hasBuf=false;try{if(v.buffered&&v.buffered.length>0&&isFinite(dur)&&dur>0.5){hasBuf=v.buffered.end(v.buffered.length-1)>=dur-0.5;}}catch(e){}var adKey=(mp&&mp.getVideoData&&mp.getVideoData().video_id?mp.getVideoData().video_id:'')+'|'+Math.round((dur||0)*10);if(adState===1&&v.readyState>=2&&hasBuf&&isFinite(dur)&&dur>0.5&&dur<=180&&v.currentTime<dur-0.35&&v.__stvLastAdKey!==adKey){v.__stvLastAdKey=adKey;try{v.currentTime=Math.max(0,dur-0.15);}catch(e){}}if(v.paused){try{var pp=v.play();if(pp&&pp.catch)pp.catch(function(){});}catch(e){}}}else if(!isAd&&v&&window.__stvYtmAd){window.__stvYtmAd=0;v.__stvLastAdKey='';v.muted=(v.__stvWasMuted!==undefined)?!!v.__stvWasMuted:false;var r=(v.__stvWasRate&&isFinite(v.__stvWasRate)&&v.__stvWasRate<=4)?v.__stvWasRate:(window.__stvSpeed||1);v.__stvWasMuted=undefined;v.__stvWasRate=undefined;try{v.playbackRate=r;}catch(e){}}if(v&&window.StvBiliBridge&&window.StvBiliBridge.onMediaProgress){var cur=(!isAd&&isFinite(v.currentTime))?v.currentTime:0;var dur2=(!isAd&&isFinite(v.duration))?v.duration:0;var sig=Math.floor(cur)+'|'+Math.floor(dur2)+'|'+!!v.paused+'|'+(v.tagName==='VIDEO');if(sig!==window.__stvLastYtmMp){window.__stvLastYtmMp=sig;window.StvBiliBridge.onMediaProgress(cur,dur2,!!v.paused,v.tagName==='VIDEO');}}}catch(e){}}"
        + "hideYtmDrawerApp();"
        + "setInterval(function(){skipYtmAd();hideYtmDrawerApp();},250);"
        + "setInterval(function(){var mp=document.getElementById('movie_player');if(mp&&!mp.__stvYtmObs){mp.__stvYtmObs=1;try{new MutationObserver(function(){if(mp.classList.contains('ad-showing')||mp.classList.contains('ad-interrupting'))skipYtmAd();}).observe(mp,{attributes:true,attributeFilter:['class']});}catch(e){}}},1000);"
        + "})();";

    public static WebResourceResponse interceptSwUri(Uri uri) {
        if (uri == null) return null;
        return interceptResource(uri);
    }

    private static Map<String, String> corsBlockedHeaders() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.put("Access-Control-Allow-Headers", "*");
        h.put("Cache-Control", "no-store");
        return h;
    }

    private static WebResourceResponse interceptResource(Uri uri) {
        if (uri == null) return null;
        String host = uri.getHost();
        if (host == null) return null;
        if (isBilibiliUrl(uri.toString())) return null;
        String hl = host.toLowerCase(Locale.US);
        int colon = hl.indexOf(':');
        if (colon > 0) hl = hl.substring(0, colon);
        while (hl.endsWith(".")) hl = hl.substring(0, hl.length() - 1);
        if (isHostOrSubdomain(hl, "gaana.com") || isHostOrSubdomain(hl, "gaanacdn.com")) return null;
        String path = uri.getPath();
        String pLower = path == null ? "" : path.toLowerCase(Locale.US);
        String qLower = uri.getEncodedQuery() == null ? "" : uri.getEncodedQuery().toLowerCase(Locale.US);
        boolean isAppAsset = pLower.endsWith(".js") || pLower.endsWith(".mjs") || pLower.endsWith(".css")
                || pLower.endsWith(".woff2") || pLower.endsWith(".png") || pLower.endsWith(".jpg")
                || pLower.endsWith(".jpeg") || pLower.endsWith(".webp") || pLower.endsWith(".mp4")
                || pLower.endsWith(".m3u8") || pLower.endsWith(".mpd");
        boolean isVastOrVmap = !isAppAsset && (pLower.endsWith("/vast") || pLower.endsWith("/vast.xml") || pLower.contains("/vast/")
                || pLower.endsWith("/vmap") || pLower.endsWith("/vmap.xml") || pLower.contains("/vmap/"));
        boolean isSafeHost = hl.equals("accounts.google.com") || hl.startsWith("accounts.google.")
                || isHostOrSubdomain(hl, "accounts.youtube.com") || isHostOrSubdomain(hl, "myaccount.google.com")
                || isHostOrSubdomain(hl, "apis.google.com")
                || isHostOrSubdomain(hl, "googlevideo.com") || isHostOrSubdomain(hl, "ytimg.com")
                || isHostOrSubdomain(hl, "googleusercontent.com") || isHostOrSubdomain(hl, "gstatic.com");
        if (!isSafeHost) {
            boolean adPath = (isHostOrSubdomain(hl, "branch.io") && pLower.startsWith("/v1/pageview"))
                    || pLower.contains("/pagead/") || pLower.equals("/pagead")
                    || pLower.contains("/api/stats/ads") || pLower.equals("/ptracking") || pLower.startsWith("/ptracking/")
                    || (isHostOrSubdomain(hl, "youtube.com") && pLower.startsWith("/get_midroll"))
                    || pLower.contains("/ad_break") || pLower.contains("/ad_status")
                    || pLower.contains("/api/stats/atr") || pLower.contains("/youtubei/v1/log_event")
                    || pLower.contains("/youtubei/v1/ad_")
                    || qLower.contains("adformat=");
            if (isAdHost(hl) || adPath || isVastOrVmap) {
                Map<String, String> hdrs = corsBlockedHeaders();
                try {
                    if (pLower.endsWith(".js") || pLower.endsWith(".mjs")) {
                        return new WebResourceResponse("application/javascript", "utf-8", 200, "OK", hdrs, new ByteArrayInputStream("/* */".getBytes("UTF-8")));
                    }
                    if (pLower.contains("/youtubei/v1/") || qLower.contains("format=json")
                            || pLower.contains("/ad_break") || pLower.contains("get_midroll")) {
                        return new WebResourceResponse("application/json", "utf-8", 200, "OK", hdrs, new ByteArrayInputStream("{}".getBytes("UTF-8")));
                    }
                    if (!isAppAsset && (isVastOrVmap || hl.contains("imasdk"))) {
                        return new WebResourceResponse("application/xml", "utf-8", 200, "OK", hdrs, new ByteArrayInputStream("<VAST version=\"3.0\"/>".getBytes("UTF-8")));
                    }
                } catch (Throwable ignore) {}
                return new WebResourceResponse("text/plain", "utf-8", 204, "No Content", hdrs, new ByteArrayInputStream(new byte[0]));
            }
        }
        return null;
    }

    private void setupTempTransportWebView(final WebView temp, final WebView mainWv) {
        WebSettings ws = temp.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        String inheritedUa = mainWv != null ? mainWv.getSettings().getUserAgentString() : null;
        ws.setUserAgentString((inheritedUa != null && !inheritedUa.isEmpty()) ? inheritedUa : tabletUa());
        temp.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                try { result.confirm(); } catch (Throwable ignore) {}
                return true;
            }
        });
        temp.setWebViewClient(new WebViewClient() {
            private boolean handled = false;
            private void handle(String url) {
                if (handled || url == null || url.isEmpty() || url.equals("about:blank") || url.startsWith("data:") || isStaticMedia(url.toLowerCase(Locale.US))) return;
                handled = true;
                if (isAuthUrl(url)) {
                    openPopupWithUrl(mainWv, url);
                } else {
                    loadUrl(mainWv, url);
                }
                temp.post(new Runnable() {
                    @Override public void run() { try { temp.destroy(); } catch (Throwable ignore) {} }
                });
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (req != null && req.getUrl() != null) {
                    handle(req.getUrl().toString());
                    return true;
                }
                return false;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                handle(url);
                return true;
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap favicon) {
                handle(url);
            }
        });
        temp.postDelayed(new Runnable() {
            @Override public void run() { try { temp.destroy(); } catch (Throwable ignore) {} }
        }, 8000);
    }

    void openPopupWithUrl(final WebView parentView, final String url) {
        if (parentView == null || url == null || url.isEmpty()) return;
        final Activity a = activityOf(parentView.getContext());
        if (a == null) return;

        closePopupWindow(true);

        String uLower = url.toLowerCase(Locale.US);
        String parentUa = parentView.getSettings().getUserAgentString();
        if (parentUa == null || parentUa.isEmpty()) {
            parentUa = needsWinDesktopUa(uLower) ? winDesktopUa()
                    : isSpotifyUrl(uLower) ? linuxDesktopUa()
                    : tabletUa();
        }

        popupWebView = newHubWebView(a);
        setupPopupWebView(popupWebView, parentUa);

        if (popupContainer != null && popupContent != null) {
            popupContent.removeAllViews();
            popupContent.addView(popupWebView, new FrameLayout.LayoutParams(-1, -1));
            popupContainer.setAlpha(0f);
            popupContainer.setVisibility(View.VISIBLE);
            popupContainer.bringToFront();
            popupContainer.animate().alpha(1f).setDuration(200).start();
        }

        if (parentUa.contains("Windows NT")) {
            popupWebView.loadUrl(url, getPcHeaders("\"Windows\""));
        } else if (parentUa.contains("Linux x86_64")) {
            popupWebView.loadUrl(url, getPcHeaders("\"Linux\""));
        } else {
            popupWebView.loadUrl(url);
        }
    }

    void openPopupWindow(final WebView parentView, final Message resultMsg) {
        if (parentView == null || resultMsg == null) return;
        final Activity a = activityOf(parentView.getContext());
        if (a == null) return;

        closePopupWindow(true);

        String parentUa = parentView.getSettings().getUserAgentString();
        if (parentUa == null || parentUa.isEmpty()) parentUa = tabletUa();

        popupWebView = newHubWebView(a);
        setupPopupWebView(popupWebView, parentUa);

        // The window is attached but stays hidden until it actually loads a page (see showPopupIfHidden):
        // a script popup that never navigates is never shown as an empty black box.
        if (popupContainer != null && popupContent != null) {
            popupContent.removeAllViews();
            popupContent.addView(popupWebView, new FrameLayout.LayoutParams(-1, -1));
            popupContainer.setAlpha(0f);
            popupContainer.setVisibility(View.INVISIBLE);
        }

        try {
            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            if (transport != null) {
                transport.setWebView(popupWebView);
                resultMsg.sendToTarget();
            }
        } catch (Throwable t) {
            android.util.Log.e("ClaudeWebHub", "openPopupWindow transport error", t);
        }
    }

    private void showPopupIfHidden() {
        if (popupContainer == null || popupContainer.getVisibility() == View.VISIBLE) return;
        popupContainer.setVisibility(View.VISIBLE);
        popupContainer.bringToFront();
        popupContainer.animate().alpha(1f).setDuration(200).start();
    }

    void closePopupWindow() {
        closePopupWindow(true);
    }

    void closePopupWindow(final boolean skipReload) {
        android.util.Log.i("STVPopup", "closePopupWindow vis=" + (popupContainer == null ? "null" : String.valueOf(popupContainer.getVisibility())));
        if (popupContainer != null && popupContainer.getVisibility() == View.INVISIBLE) {      // hidden, never-loaded popup
            popupContainer.setVisibility(View.GONE);
            if (popupContent != null) popupContent.removeAllViews();
            if (popupWebView != null) { ClaudeHand.clearIf(popupWebView); try { popupWebView.destroy(); } catch (Throwable ignore) {} popupWebView = null; }
            return;
        }
        if (popupContainer != null && popupContainer.getVisibility() == View.VISIBLE) {
            final WebView closing = popupWebView;
            ClaudeHand.clearIf(closing);
            popupContainer.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
                @Override public void run() {
                    if (closing != null && popupContent != null) popupContent.removeView(closing);
                    if (popupWebView == closing) {     // a new popup opened meanwhile: leave it alone
                        if (popupContainer != null) popupContainer.setVisibility(View.GONE);
                        popupWebView = null;
                    }
                    if (closing != null) {
                        try {
                            closing.stopLoading();
                            closing.destroy();
                        } catch (Throwable ignore) {}
                    }
                    try {
                        CookieManager.getInstance().flush();
                    } catch (Throwable ignore) {}
                }
            }).start();
        }
    }

    private void setupPopupWebView(final WebView pWv, final String inheritedUa) {
        pWv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (ClaudeHand.isInjectingTouch()) return false;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) ClaudeHand.hide();
                return false;
            }
        });
        WebSettings ws = pWv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        ws.setUserAgentString((inheritedUa != null && !inheritedUa.isEmpty()) ? inheritedUa : tabletUa());
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(100);
        ws.setJavaScriptCanOpenWindowsAutomatically(true);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(pWv, true);

        pWv.setWebChromeClient(new WebChromeClient() {
            @Override public void onCloseWindow(WebView window) {
                closePopupWindow(true);
            }

            @Override public boolean onJsBeforeUnload(WebView view, String url, String message, android.webkit.JsResult result) {
                try { result.confirm(); } catch (Throwable ignore) {}
                return true;
            }

            @Override public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
                String m = message == null ? "" : message.toLowerCase(Locale.US);
                if (m.contains("leave") || m.contains("changes") || m.contains("saved") || m.contains("navigation") || m.contains("unsaved")) {
                    try { result.confirm(); } catch (Throwable ignore) {}
                    return true;
                }
                return super.onJsConfirm(view, url, message, result);
            }
            @Override public void onProgressChanged(WebView view, int newProgress) {
                if (popupProgress != null) {
                    popupProgress.setVisibility(newProgress < 100 ? View.VISIBLE : View.GONE);
                }
            }
            @Override public void onReceivedTitle(WebView view, String title) {
                if (popupTitle != null && title != null && !title.isEmpty()) {
                    popupTitle.setText(title);
                }
            }
        });

        pWv.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    WebResourceResponse wr = interceptResource(request.getUrl());
                    if (wr != null) return wr;
                }
                return super.shouldInterceptRequest(view, request);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String s = request.getUrl().getScheme();
                if (s == null) return false;
                s = s.toLowerCase(Locale.US);
                if (!s.equals("http") && !s.equals("https")) return true;
                return false;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url == null) return false;
                String s = Uri.parse(url).getScheme();
                if (s == null) return false;
                s = s.toLowerCase(Locale.US);
                if (!s.equals("http") && !s.equals("https")) return true;
                return false;
            }
            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                android.util.Log.i("STVPopup", "popup pageStarted " + url);
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    showPopupIfHidden();
                    view.evaluateJavascript(envFixJs(url), null);
                    view.evaluateJavascript(SUPPRESS_APP_JS, null);
                }
                if (url != null) {
                    String u = url.toLowerCase(Locale.US);
                    if ((u.contains("bilibili.tv") || u.contains("bilibili.com"))
                            && !u.contains("/login") && !u.contains("/oauth") && !u.contains("/sns/") && !u.contains("/auth") && !u.contains("/passport")) {
                        view.postDelayed(new Runnable() {
                            @Override public void run() { closePopupWindow(true); }
                        }, 500);
                    }
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (url != null && url.startsWith("http")) {
                    view.evaluateJavascript(envFixJs(url), null);
                    view.evaluateJavascript(SUPPRESS_APP_JS, null);
                }
                try {
                    CookieManager.getInstance().flush();
                } catch (Throwable ignore) {}
                if (url != null) {
                    String u = url.toLowerCase(Locale.US);
                    if (u.contains("login_success") || (u.contains("callback") && (u.contains("bilibili") || u.contains("close")))) {
                        view.postDelayed(new Runnable() {
                            @Override public void run() { closePopupWindow(true); }
                        }, 800);
                    }
                }
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();          // sign-in popup (passwords): never continue past a bad certificate
            }
        });
    }

    private WebView newHubWebView(final Activity a) {
        return new WebView(a) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                if (event != null) {
                    int kc = event.getKeyCode();
                    boolean isMenu = kc == KeyEvent.KEYCODE_MENU || (!ClaudeTv.is(a) && kc == KeyEvent.KEYCODE_SETTINGS);
                    if (isMenu && !ClaudeSet.showing()) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                            clearFocus();
                            ClaudeHand.hide();
                            ClaudeSet.section = section;
                            ClaudeSet.show(a);
                        }
                        return true;
                    }
                }
                return super.dispatchKeyEvent(event);
            }
        };
    }

    void focusInitial(final Activity a) {
        Runnable r = new Runnable() {
            @Override public void run() {
                if (root == null) return;
                if (cur >= 0 && webFrame != null && webFrame.getVisibility() == View.VISIBLE) {
                    if (popupContainer != null && popupContainer.getVisibility() == View.VISIBLE && popupWebView != null) {
                        popupWebView.setFocusable(true);
                        popupWebView.setFocusableInTouchMode(true);
                        popupWebView.requestFocus();
                    } else if (webView != null) {
                        webView.setFocusable(true);
                        webView.setFocusableInTouchMode(true);
                        webView.requestFocus();
                        try {
                            webView.evaluateJavascript(ClaudeWebNav.JS_GEN, null);
                            webView.evaluateJavascript("if(document.body)document.body.classList.remove('stv-touch');", null);
                        } catch (Throwable ignore) {}
                    }
                } else {
                    if (webView != null) {
                        webView.clearFocus();
                        webView.setFocusable(false);
                    }
                    if (launcher != null) {
                        launcher.setVisibility(View.VISIBLE);
                        launcher.setFocusable(true);
                        launcher.setFocusableInTouchMode(false);
                        launcher.requestFocus();
                    }
                    if (hubWheel != null) {
                        hubWheel.setFocusable(true);
                        hubWheel.requestFocus();
                        hubSelected(hubWheel.selected(), true);
                    }
                }
            }
        };
        r.run();
        if (root != null) root.post(r);
    }

    /** Remote arrows / OK inside an open app page (the pages are made for touch). */
    boolean handleKey(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        Activity act = hubActivity();
        if (code == KeyEvent.KEYCODE_MENU || (act != null && !ClaudeTv.is(act) && code == KeyEvent.KEYCODE_SETTINGS)) {
            if (down && e.getRepeatCount() == 0) {
                if (act != null) {
                    if (webView != null) webView.clearFocus();
                    if (popupWebView != null) popupWebView.clearFocus();
                    ClaudeHand.hide();
                    ClaudeSet.section = section;
                    ClaudeSet.show(act);
                }
            }
            return true;
        }
        if (launcher != null && launcher.getVisibility() == View.VISIBLE && cur < 0 && hubWheel != null && (webFrame == null || webFrame.getVisibility() != View.VISIBLE)) {
            boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (down) hubWheel.step(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP) return true;
            if (ok) { if (down && e.getRepeatCount() == 0) open(hubWheel.selected()); return true; }
            return false;
        }
        if (loadingErrorRow != null && loadingErrorRow.getVisibility() == View.VISIBLE) {
            return false;
        }
        userInteracted = true;
        if (popupContainer != null && popupContainer.getVisibility() == View.VISIBLE && popupWebView != null) return ClaudeWebNav.key(popupWebView, e);
        if (webView == null || cur < 0 || webView.getParent() == null) return false;
        return ClaudeWebNav.key(webView, e);
    }

    boolean handleBack(Activity a, boolean up) {
        ClaudeHand.hide();

        if (popupContainer != null && popupContainer.getVisibility() == View.VISIBLE) {
            if (popupWebView != null && popupWebView.canGoBack()) {
                if (up) popupWebView.goBack();
                return true;
            }
            if (up) closePopupWindow(true);
            return true;
        }
        if (popupContainer != null && popupContainer.getVisibility() == View.INVISIBLE) {
            if (up) closePopupWindow(true);
            return true;
        }

        if (customFullscreenView != null) {

            if (up && webView != null && webView.getWebChromeClient() != null) webView.getWebChromeClient().onHideCustomView();

            return true;

        }

        if (cur >= 0 && isBiliFullscreen) {
            if (up) {
                isBiliFullscreen = false;
                toggleFullscreen();
            }
            return true;
        }

        if (webView != null && cur >= 0) {
            if (loadingErrorRow != null && loadingErrorRow.getVisibility() == View.VISIBLE) {
                if (up) showLauncher();
                return true;
            }
            int goSteps = 0;
            if (userInteracted && webView.canGoBack()) {
                try {
                    WebBackForwardList hist = webView.copyBackForwardList();
                    if (hist != null) {
                        int cIdx = hist.getCurrentIndex();
                        String curUrl = hist.getCurrentItem() != null ? hist.getCurrentItem().getUrl() : "";
                        for (int k = cIdx - 1; k >= 0; k--) {
                            WebHistoryItem item = hist.getItemAtIndex(k);
                            String u = item != null ? item.getUrl() : null;
                            if (u == null || u.isEmpty() || "about:blank".equals(u) || u.equals(curUrl)) continue;
                            goSteps = cIdx - k;
                            break;
                        }
                    }
                } catch (Throwable ignore) {}
            }
            if (goSteps > 0) {
                if (up) {
                    String nowUrl = webView.getUrl() != null ? webView.getUrl() : currentPageUrl;
                    long nowMs = System.currentTimeMillis();
                    if (nowUrl != null && nowUrl.equals(lastBackUrl) && (nowMs - lastBackMs) < 3500L) {
                        lastBackUrl = "";
                        showLauncher();
                        return true;
                    }
                    lastBackUrl = nowUrl == null ? "" : nowUrl;
                    lastBackMs = nowMs;
                    try { webView.evaluateJavascript("try{window.onbeforeunload=null;}catch(e){}", null); } catch (Throwable ignore) {}
                    if (goSteps == 1) webView.goBack();
                    else webView.goBackOrForward(-goSteps);
                }
                return true;
            }
            if (up) showLauncher();
            return true;
        }

        if (up) {
            // Keep launcher drawn while ClaudeHome.show(a) builds & replaces layer -> zero black flash
            ClaudeHome.show(a);
            stop();
        }

        return true;

    }



    void bgPause() {
        ClaudeHand.hide();
        if (webView != null && cur >= 0) {
            try {
                webView.evaluateJavascript("(function(){try{document.querySelectorAll('video,audio').forEach(function(e){e.pause();});}catch(x){}})();", null);
                webView.onPause();
            } catch (Throwable ignore) {}
        }
    }

    void bgRelease() {
        if (cur >= 0) showLauncher();
        if (webView != null) {
            try {
                webView.clearCache(false);
                webView.freeMemory();
            } catch (Throwable ignore) {}
        }
    }

    void stop() {
        ClaudeHand.hide();
        openSeq++;
        if (loadingOverlay != null && loadingTimeoutRun != null) loadingOverlay.removeCallbacks(loadingTimeoutRun);
        closePopupWindow(true);
        // leave HTML5 fullscreen too, so the static ClaudeHand.fullscreen / callback do not keep the old video view
        if (customFullscreenView != null && webView != null && webView.getWebChromeClient() != null) {
            try { webView.getWebChromeClient().onHideCustomView(); } catch (Throwable ignore) {}
        }
        if (fullscreenContainer != null) {
            fullscreenContainer.removeAllViews();
            fullscreenContainer.setVisibility(View.GONE);
        }
        customFullscreenView = null;
        ClaudeHand.fullscreen = null;

        if (popupWebView != null) {
            try {
                popupWebView.clearFocus();
                popupWebView.setFocusable(false);
            } catch (Throwable ignore) {}
        }
        if (webView != null) {

            try {
                webView.clearFocus();
                webView.setFocusable(false);
                webView.evaluateJavascript("(function(){try{window.onbeforeunload=null;document.querySelectorAll('video,audio').forEach(function(e){e.pause();e.src='';e.load();});}catch(x){}})();", null);
                webView.stopLoading();
                webView.onPause();
                // no pauseTimers(): it freezes JavaScript in EVERY WebView of the app (YouTube stuck on grey placeholders)
                webView.loadUrl("about:blank");
                webView.clearHistory();
                webView.clearCache(false);
                webView.freeMemory();
            } catch (Throwable ignore) {}

        }
        if (hubWheel != null) hubWheel.clearFocus();
        if (launcher != null) launcher.clearFocus();

        ClaudeHand.release();

        cur = -1;
        currentPageUrl = "";
        mediaCurSec = 0;
        mediaDurSec = 0;
        mediaPaused = true;

    }

}
