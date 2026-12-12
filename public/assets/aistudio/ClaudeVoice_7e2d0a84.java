package com.jio.jioplay.jiotvplustwo;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Voice Search for every section. The listening happens inside the app (no white Google pop-up): a glossy card with a
 * live microphone, the words as they are heard, and Cancel; the result goes straight to the section's search.
 */
public final class ClaudeVoice {
    public static final int VOICE_REQ_CODE = 4712;
    public static final int PERM_REQ_CODE = 4713;

    public interface VoiceCallback {
        void onResult(String text);
        void onError(String msg);
    }

    private static VoiceCallback activeCallback;
    private static SpeechRecognizer activeRecognizer;
    private static FrameLayout overlay;
    private static MicView mic;
    private static TextView words, hint;

    private ClaudeVoice() {}

    /** The pulsing microphone: rings grow with the loudness of the voice. */
    private static final class MicView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float level;                       // 0..1
        private final long t0 = android.os.SystemClock.uptimeMillis();

        MicView(android.content.Context c) {
            super(c);
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, R = Math.min(w, h) * 0.30f;
            float t = (android.os.SystemClock.uptimeMillis() - t0) / 1000f;
            for (int i = 0; i < 3; i++) {
                float ph = ((t * 0.8f + i / 3f) % 1f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.08f);
                p.setColor(((int) (150 * (1f - ph)) << 24) | 0xffd24d);
                cv.drawCircle(cx, cy, R * (1.05f + 0.9f * ph + 0.35f * level), p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, cy - R, 0, cy + R, new int[] {0xffff7ab8, 0xffec4899, 0xff9d174d}, null, android.graphics.Shader.TileMode.CLAMP));
            p.setShadowLayer(R * 0.3f, 0, R * 0.08f, 0xaaec4899);
            cv.drawCircle(cx, cy, R * (1f + 0.07f * level), p);
            p.setShadowLayer(0, 0, 0, 0);
            p.setShader(new android.graphics.LinearGradient(0, cy - R, 0, cy, 0x88ffffff, 0x00ffffff, android.graphics.Shader.TileMode.CLAMP));
            cv.drawOval(new android.graphics.RectF(cx - R * 0.78f, cy - R * 0.95f, cx + R * 0.78f, cy), p);
            p.setShader(null);
            // microphone glyph
            p.setColor(0xffffffff);
            cv.drawRoundRect(new android.graphics.RectF(cx - R * 0.20f, cy - R * 0.50f, cx + R * 0.20f, cy + R * 0.12f), R * 0.2f, R * 0.2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(R * 0.09f);
            p.setStrokeCap(Paint.Cap.ROUND);
            cv.drawArc(new android.graphics.RectF(cx - R * 0.36f, cy - R * 0.34f, cx + R * 0.36f, cy + R * 0.34f), 20, 140, false, p);
            cv.drawLine(cx, cy + R * 0.34f, cx, cy + R * 0.52f, p);
            cv.drawLine(cx - R * 0.16f, cy + R * 0.52f, cx + R * 0.16f, cy + R * 0.52f, p);
            if (overlay != null) postInvalidateOnAnimation();
        }
    }

    private static void show(final Activity a) {
        dismiss();
        float dn = a.getResources().getDisplayMetrics().density;
        overlay = new FrameLayout(a);
        overlay.setBackgroundColor(0x99000000);
        overlay.setClickable(true);
        overlay.setElevation(500f);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xff3b1d12, 0xff1f7a55, 0xffc2547f});
        bg.setCornerRadius(28 * dn);
        bg.setStroke(Math.max(1, Math.round(dn * 1.5f)), 0xaaffffff);
        card.setBackground(bg);
        card.setPadding(Math.round(28 * dn), Math.round(20 * dn), Math.round(28 * dn), Math.round(22 * dn));
        mic = new MicView(a);
        card.addView(mic, new LinearLayout.LayoutParams(Math.round(190 * dn), Math.round(190 * dn)));
        hint = new TextView(a);
        hint.setText("Voice Search · Listening…");
        hint.setTextColor(0xffffffff);
        hint.setTextSize(18);
        hint.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        hint.setShadowLayer(4f, 0, 1f, 0xaa000000);
        card.addView(hint);
        words = new TextView(a);
        words.setTextColor(0xffffe08a);
        words.setTextSize(22);
        words.setGravity(Gravity.CENTER);
        words.setMinHeight(Math.round(40 * dn));
        words.setMaxLines(2);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(Math.round(380 * dn), -2);
        wp.topMargin = Math.round(6 * dn);
        card.addView(words, wp);
        TextView cancel = new TextView(a);
        cancel.setText("Cancel");
        cancel.setTextColor(0xffffffff);
        cancel.setTextSize(16);
        cancel.setTypeface(Typeface.DEFAULT_BOLD);
        cancel.setGravity(Gravity.CENTER);
        cancel.setShadowLayer(3f, 0, 1f, 0xaa000000);
        cancel.setBackground(new ClaudeDomeDrawable(0xfff59e0b, 0xffb45309, false, 22 * dn));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                stop();
            }
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Math.round(150 * dn), Math.round(44 * dn));
        cp.topMargin = Math.round(12 * dn);
        card.addView(cancel, cp);
        overlay.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        ((ViewGroup) a.getWindow().getDecorView()).addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.bringToFront();
    }

    private static void dismiss() {
        if (overlay != null) {
            try {
                ViewGroup pr = (ViewGroup) overlay.getParent();
                if (pr != null) pr.removeView(overlay);
            } catch (Throwable ignore) {
            }
        }
        overlay = null;
        mic = null;
        words = null;
        hint = null;
    }

    private static void stop() {
        try {
            if (activeRecognizer != null) {
                activeRecognizer.cancel();
                activeRecognizer.destroy();
            }
        } catch (Throwable ignore) {
        }
        activeRecognizer = null;
        dismiss();
    }

    private static void fail(String why, boolean showCard) {
        VoiceCallback cb = activeCallback;
        if (showCard && hint != null) {
            hint.setText(why);
            if (words != null) words.setText("");
            if (overlay != null) overlay.postDelayed(new Runnable() {
                @Override public void run() {
                    dismiss();
                }
            }, 1600);
        } else {
            dismiss();
        }
        if (cb != null) cb.onError(why);
    }

    /** Starts listening in the app's own card; the words are handed to the callback as soon as they are heard. */
    public static void startListening(final Activity a, final VoiceCallback cb) {
        if (a == null || a.isFinishing()) return;
        activeCallback = cb;

        if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission("android.permission.RECORD_AUDIO") != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[] {"android.permission.RECORD_AUDIO"}, PERM_REQ_CODE);
            android.widget.Toast.makeText(a, "Allow the microphone, then tap Voice Search again", android.widget.Toast.LENGTH_LONG).show();
            if (cb != null) cb.onError("Permission required");
            return;
        }

        a.runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    stop();
                    show(a);
                    SpeechRecognizer sr = null;
                    try {
                        if (SpeechRecognizer.isRecognitionAvailable(a)) sr = SpeechRecognizer.createSpeechRecognizer(a);
                    } catch (Throwable ignore) {
                        sr = null;
                    }
                    if (sr == null) {
                        try {
                            sr = SpeechRecognizer.createSpeechRecognizer(a, new ComponentName("com.google.android.tts", "com.google.android.apps.speech.tts.googletts.service.GoogleTTSRecognitionService"));
                        } catch (Throwable ignore) {
                            sr = null;
                        }
                    }
                    if (sr == null) {
                        try {
                            sr = SpeechRecognizer.createSpeechRecognizer(a, new ComponentName("com.google.android.katniss", "com.google.android.apps.tv.voice.recognition.service.TvRecognitionService"));
                        } catch (Throwable ignore) {
                            sr = null;
                        }
                    }
                    if (sr == null) {
                        try {
                            dismiss();
                            Intent vi = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                            vi.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                            vi.putExtra(RecognizerIntent.EXTRA_PROMPT, "Search with Voice Assistant…");
                            a.startActivityForResult(vi, VOICE_REQ_CODE);
                            return;
                        } catch (Throwable tf) {
                            try {
                                Intent vi2 = new Intent("android.intent.action.VOICE_ASSIST");
                                a.startActivity(vi2);
                                return;
                            } catch (Throwable ignore2) {}
                        }
                        fail("Voice assistant is not ready", true);
                        return;
                    }
                    activeRecognizer = sr;
                    final SpeechRecognizer cur = sr;
                    sr.setRecognitionListener(new RecognitionListener() {
                        @Override public void onReadyForSpeech(Bundle params) {
                            if (hint != null) hint.setText("Voice Search · Listening…");
                        }

                        @Override public void onBeginningOfSpeech() {}

                        @Override public void onRmsChanged(float rms) {
                            if (mic != null) mic.level = Math.max(0f, Math.min(1f, (rms + 2f) / 12f));
                        }

                        @Override public void onBufferReceived(byte[] buffer) {}

                        @Override public void onEndOfSpeech() {
                            if (hint != null) hint.setText("Searching…");
                        }

                        @Override public void onError(int error) {
                            android.util.Log.w("STVVOICE", "recognizer error " + error);
                            try {
                                cur.destroy();
                            } catch (Throwable ignore) {
                            }
                            if (activeRecognizer == cur) activeRecognizer = null;
                            try {
                                dismiss();
                                Intent vi = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                                vi.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                                vi.putExtra(RecognizerIntent.EXTRA_PROMPT, "Search with Voice Assistant…");
                                a.startActivityForResult(vi, VOICE_REQ_CODE);
                                return;
                            } catch (Throwable ignore) {}
                            String m = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "Could not hear you, tap Voice Search again"
                                    : error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "Voice needs the internet"
                                    : error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "Allow the microphone for this app"
                                    : "Voice error " + error + ", try again";
                            fail(m, true);
                        }

                        @Override public void onResults(Bundle results) {
                            try {
                                cur.destroy();
                            } catch (Throwable ignore) {
                            }
                            if (activeRecognizer == cur) activeRecognizer = null;
                            ArrayList<String> m = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (m != null && !m.isEmpty()) {
                                String spoken = m.get(0);
                                if (words != null) words.setText(spoken);
                                final VoiceCallback done = activeCallback;
                                dismiss();
                                if (done != null) done.onResult(spoken);
                            } else {
                                fail("Could not hear you, tap Voice Search again", true);
                            }
                        }

                        @Override public void onPartialResults(Bundle partial) {
                            ArrayList<String> m = partial == null ? null : partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (m != null && !m.isEmpty() && words != null) words.setText(m.get(0));
                        }

                        @Override public void onEvent(int eventType, Bundle params) {}
                    });
                    Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
                    it.putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", new String[] {"hi-IN", "en-IN", "hi"});
                    it.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                    it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
                    it.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, a.getPackageName());
                    sr.startListening(it);
                } catch (Throwable t) {
                    android.util.Log.w("STVVOICE", "start failed: " + t);
                    fail("Voice is not available right now", true);
                }
            }
        });
    }

    /** Kept for the MainActivity hook: the old pop-up is no longer used. */
    public static void onActivityResult(Activity a, int requestCode, int resultCode, Intent data) {
        if (requestCode == VOICE_REQ_CODE && data != null && resultCode == Activity.RESULT_OK) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty() && activeCallback != null) activeCallback.onResult(results.get(0));
        }
    }
}
