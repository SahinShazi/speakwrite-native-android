package com.speakwrite.sahinshazi;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.media.MediaRecorder;
import java.io.File;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Floating bubble + processing panel (SYSTEM_ALERT_WINDOW overlay).
 * Tap bubble: start/stop native Android speech recognition using the preset saved in the app
 * (capture mode / Original-Refine-Learner / language). Result is refined with Gemini (unless
 * Original) and shown in the panel; tapping the result copies it and closes the panel.
 * The bubble itself stays alive. Long-press the bubble to turn floating off.
 */
public class FloatingService extends Service {
    public static volatile boolean isRunning = false;

    Store store;
    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    WindowManager wm;
    FrameLayout bubble;
    LinearLayout panel;
    TextView panelStatus, panelResult, panelHint;
    WindowManager.LayoutParams bubbleParams, panelParams, controlParams;
    LinearLayout controlPill;
    final ArrayList<android.animation.Animator> waveAnims = new ArrayList<>();
    final ArrayList<View> waveBars = new ArrayList<>();
    float voiceLevel = 0f;
    float recordPeakF = 1000f;
    long lastRmsMs = 0;
    Runnable floatWaveDecayRunnable, floatRecordPollRunnable;
    boolean recordingMode = false;
    Typeface fReg, fMed, fSemi, fBold;

    SpeechRecognizer recognizer;
    boolean wantListening = false, processing = false, suppressProcess = false;
    String finalText = "", interimText = "";
    Runnable forceFinish;
    MediaRecorder recorder;
    File recorderFile;
    Runnable partialFinalizeTimer;

    float density() { return getResources().getDisplayMetrics().density; }
    int dp(float v) { return (int) (v * density() + 0.5f); }

    @Override public void onCreate() {
        super.onCreate();
        isRunning = true;
        store = new Store(this);
        store.fb = new FirebaseClient(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        fReg = Typeface.createFromAsset(getAssets(), "fonts/HindSiliguri-Regular.ttf");
        fMed = Typeface.createFromAsset(getAssets(), "fonts/HindSiliguri-Medium.ttf");
        fSemi = Typeface.createFromAsset(getAssets(), "fonts/HindSiliguri-SemiBold.ttf");
        fBold = Typeface.createFromAsset(getAssets(), "fonts/HindSiliguri-Bold.ttf");
        startAsForeground();
        showBubble();
    }

    void startAsForeground() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm != null) {
                NotificationChannel ch = new NotificationChannel("floating", "ফ্লোটিং ভয়েস", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "floating") : new Notification.Builder(this);
            Notification n = b.setSmallIcon(R.drawable.i_mic)
                .setContentTitle("SpeakWrite AI")
                .setContentText("ফ্লোটিং মাইক চালু আছে")
                .build();
            try {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } catch (Exception e) {
                startForeground(1, n);
            }
        } catch (Exception ignored) {}
    }

    GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(radiusDp));
        g.setColor(color);
        return g;
    }

    void showBubble() {
        bubble = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF4F46E5, 0xFF7C3AED});
        bg.setShape(GradientDrawable.OVAL);
        bubble.setBackground(bg);
        bubble.setElevation(dp(8));
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.i_mic);
        iv.setColorFilter(0xFFFFFFFF);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setPadding(dp(11), dp(11), dp(11), dp(11));
        bubble.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bubbleParams = new WindowManager.LayoutParams(
            dp(44), dp(44),
            Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = dp(16); bubbleParams.y = dp(180);
        attachBubbleTouch();
        try { wm.addView(bubble, bubbleParams); } catch (Exception e) { stopSelf(); }
    }

    void clampBubblePosition() {
        int size = dp(44);
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        bubbleParams.x = Math.max(dp(8), Math.min(bubbleParams.x, sw - size - dp(8)));
        bubbleParams.y = Math.max(dp(8), Math.min(bubbleParams.y, sh - size - dp(8)));
    }
    void snapBubbleToEdge() {
        clampBubblePosition();
        int sw = getResources().getDisplayMetrics().widthPixels;
        int size = dp(44);
        int mid = sw / 2;
        bubbleParams.x = bubbleParams.x + size / 2 < mid ? dp(10) : sw - size - dp(10);
        try { wm.updateViewLayout(bubble, bubbleParams); } catch (Exception ignored) {}
    }
    void attachBubbleTouch() {
        final float[] down = new float[4]; // rawX, rawY, paramsX, paramsY
        final boolean[] longPressed = {false};
        final Runnable longPress = () -> {
            longPressed[0] = true;
            try { Toast.makeText(this, "ফ্লোটিং বন্ধ হয়েছে", Toast.LENGTH_SHORT).show(); } catch (Exception ignored) {}
            stopSelf();
        };
        bubble.setOnTouchListener((v, ev) -> {
            switch (ev.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = ev.getRawX(); down[1] = ev.getRawY();
                    down[2] = bubbleParams.x; down[3] = bubbleParams.y;
                    longPressed[0] = false;
                    main.postDelayed(longPress, 650);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - down[0], dy = ev.getRawY() - down[1];
                    if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) main.removeCallbacks(longPress);
                        bubbleParams.x = (int) (down[2] + dx);
                    bubbleParams.y = (int) (down[3] + dy);
                    clampBubblePosition();
                    try { wm.updateViewLayout(bubble, bubbleParams); } catch (Exception ignored) {}
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    main.removeCallbacks(longPress);
                    snapBubbleToEdge();
                    if (!longPressed[0] && Math.abs(ev.getRawX() - down[0]) < dp(10) && Math.abs(ev.getRawY() - down[1]) < dp(10)) {
                        onBubbleTap();
                    }
                    return true;
            }
            return false;
        });
    }

    void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        boolean dark = "dark".equals(store.getSettings().optString("theme"));
        int surface = dark ? 0xFF1E1E1E : 0xFFFFFFFF;
        int border = dark ? 0xFF343434 : 0xFFE6E6EB;
        int text = dark ? 0xFFE6E6E6 : 0xFF111114;
        int muted = dark ? 0xFFABABAB : 0xFF6B6B76;
        int primary = dark ? 0xFFA5B4FC : 0xFF4F46E5;
        GradientDrawable pbg = round(surface, 20);
        pbg.setStroke(dp(1), border);
        panel.setBackground(pbg);
        panel.setElevation(dp(10));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        panelStatus = new TextView(this);
        panelStatus.setText("শুনছি...");
        panelStatus.setTextSize(14);
        panelStatus.setTextColor(primary);
        panelStatus.setTypeface(fBold);
        panelStatus.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(panelStatus);
        ImageButton close = new ImageButton(this);
        close.setImageResource(R.drawable.i_close);
        close.setColorFilter(muted);
        close.setBackground(round(0x00000000, 10));
        close.setPadding(dp(8), dp(8), dp(8), dp(8));
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        close.setContentDescription("বন্ধ করুন");
        close.setOnClickListener(v -> hidePanelCancel());
        head.addView(close);
        panel.addView(head);

        ScrollView sv = new ScrollView(this);
        panelResult = new TextView(this);
        panelResult.setTextSize(15);
        panelResult.setTextColor(text);
        panelResult.setTypeface(fReg);
        panelResult.setLineSpacing(0, 1.3f);
        panelResult.setPadding(dp(4), dp(8), dp(4), dp(8));
        panelResult.setMaxLines(Integer.MAX_VALUE);
        panelResult.setMinHeight(dp(80));
        panelResult.setClickable(true);
        panelResult.setOnClickListener(v -> copyResultAndClose());
        sv.addView(panelResult);
        sv.setVerticalScrollBarEnabled(true);
        int resultH = dp(96); // compact popup: exactly about 3–4 text lines
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, resultH);
        svlp.topMargin = dp(4); svlp.bottomMargin = dp(4);
        sv.setLayoutParams(svlp);
        panel.addView(sv);

        panelHint = new TextView(this);
        panelHint.setTextSize(12);
        panelHint.setTextColor(muted);
        panelHint.setTypeface(fMed);
        panelHint.setVisibility(View.GONE);
        panel.addView(panelHint);

        int w = Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(340));
        panelParams = new WindowManager.LayoutParams(
            w, WindowManager.LayoutParams.WRAP_CONTENT,
            Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        panelParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        panelParams.y = dp(96);
    }

    void buildControlPill() {
        if (controlPill != null) return;
        controlPill = new LinearLayout(this);
        controlPill.setOrientation(LinearLayout.HORIZONTAL);
        controlPill.setGravity(Gravity.CENTER_VERTICAL);
        controlPill.setPadding(dp(7), dp(6), dp(7), dp(6));
        GradientDrawable bg = round(0xF7FFFFFF, 999);
        bg.setStroke(dp(1), 0xFFE6E6EB);
        controlPill.setBackground(bg);
        controlPill.setElevation(dp(12));

        ImageButton cancel = new ImageButton(this);
        cancel.setImageResource(R.drawable.i_close);
        cancel.setColorFilter(0xFF6B6B76);
        cancel.setBackground(round(0xFFF4F4F6, 999));
        cancel.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        cancel.setLayoutParams(cLp);
        cancel.setContentDescription("বাতিল");
        cancel.setOnClickListener(v -> cancelCapture());
        controlPill.addView(cancel);

        LinearLayout wave = new LinearLayout(this);
        wave.setOrientation(LinearLayout.HORIZONTAL);
        wave.setGravity(Gravity.CENTER);
        wave.setBackground(round(0xFFF8F7FF, 999));
        wave.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        waveLp.setMargins(dp(7), 0, dp(7), 0);
        wave.setLayoutParams(waveLp);
        for (int i = 0; i < 13; i++) {
            View bar = new View(this);
            GradientDrawable barBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF4F46E5, 0xFF38BDF8});
            barBg.setCornerRadius(dp(3));
            bar.setBackground(barBg);
            bar.setAlpha(0.45f);
            bar.setScaleY(0.55f); // baseline; driven by real voice level (RMS / recorder amplitude)
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(4), dp(7 + (i % 4) * 2));
            bp.setMargins(dp(2), 0, dp(2), 0);
            bar.setLayoutParams(bp);
            wave.addView(bar);
            waveBars.add(bar);
        }
        controlPill.addView(wave);

        ImageButton done = new ImageButton(this);
        done.setImageResource(R.drawable.i_check);
        done.setColorFilter(0xFFFFFFFF);
        done.setBackground(round(0xFF8B5CF6, 999));
        done.setPadding(dp(8), dp(8), dp(8), dp(8));
        done.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        done.setContentDescription("সম্পন্ন");
        done.setOnClickListener(v -> {
            if (recordingMode) stopRecordAndProcess();
            else stopListeningAndProcess();
        });
        controlPill.addView(done);

        controlParams = new WindowManager.LayoutParams(
            Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(270)), dp(52),
            Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        controlParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        controlParams.y = (int) (getResources().getDisplayMetrics().heightPixels * 0.40f);
    }
    static float clamp01f(float v) { return v < 0f ? 0f : Math.min(1f, v); }
    void applyFloatWaveLevel() {
        for (int i = 0; i < waveBars.size(); i++) {
            View bar = waveBars.get(i);
            float factor = 0.72f + (((i * 37) % 10) / 10f) * 0.55f;
            bar.setScaleY(0.55f + voiceLevel * factor * 2.6f);
            bar.setAlpha(0.45f + 0.55f * voiceLevel);
        }
    }
    void updateFloatWaveLevel(float target) {
        float t = clamp01f(target);
        float alpha = t > voiceLevel ? 0.55f : 0.28f;
        voiceLevel += (t - voiceLevel) * alpha;
        applyFloatWaveLevel();
    }
    void startFloatWaveDecay() {
        if (floatWaveDecayRunnable != null) return;
        floatWaveDecayRunnable = new Runnable() {
            public void run() {
                if (controlPill == null || !wantListening) { floatWaveDecayRunnable = null; return; }
                if (!recordingMode && android.os.SystemClock.uptimeMillis() - lastRmsMs > 700) updateFloatWaveLevel(0f);
                main.postDelayed(this, 90);
            }
        };
        main.postDelayed(floatWaveDecayRunnable, 90);
    }
    void startFloatRecordPolling() {
        stopFloatRecordPolling();
        recordPeakF = 1000f;
        floatRecordPollRunnable = new Runnable() {
            public void run() {
                if (!recordingMode || !wantListening || recorder == null) { floatRecordPollRunnable = null; return; }
                try {
                    int amp = recorder.getMaxAmplitude();
                    lastRmsMs = android.os.SystemClock.uptimeMillis();
                    if (amp < 150) {
                        recordPeakF = Math.max(150f, recordPeakF * 0.94f);
                        updateFloatWaveLevel(0f);
                    } else {
                        recordPeakF = Math.max((float) amp, recordPeakF * 0.94f);
                        float lvl = (float) Math.pow(amp / recordPeakF, 0.6);
                        updateFloatWaveLevel(Math.min(1f, lvl * 1.2f));
                    }
                } catch (Exception ignored) {}
                main.postDelayed(this, 90);
            }
        };
        main.post(floatRecordPollRunnable);
    }
    void stopFloatRecordPolling() {
        if (floatRecordPollRunnable != null) { main.removeCallbacks(floatRecordPollRunnable); floatRecordPollRunnable = null; }
    }
    void showControlPill() {
        buildControlPill();
        voiceLevel = 0f;
        lastRmsMs = android.os.SystemClock.uptimeMillis();
        applyFloatWaveLevel();
        startFloatWaveDecay();
        if (controlPill.getParent() == null) try { wm.addView(controlPill, controlParams); } catch (Exception ignored) {}
    }
    void hideControlPill() {
        stopFloatRecordPolling();
        if (floatWaveDecayRunnable != null) { main.removeCallbacks(floatWaveDecayRunnable); floatWaveDecayRunnable = null; }
        voiceLevel = 0f;
        for (android.animation.Animator a : waveAnims) try { a.cancel(); } catch (Exception ignored) {}
        waveAnims.clear();
        waveBars.clear();
        if (controlPill != null && controlPill.getParent() != null) try { wm.removeView(controlPill); } catch (Exception ignored) {}
        controlPill = null;
    }
    void cancelCapture() {
        suppressProcess = true; wantListening = false;
        if (recognizer != null) { try { recognizer.cancel(); } catch (Exception ignored) {} }
        cleanupRecognizer(); cleanupRecorder();
        if (recorderFile != null) { try { recorderFile.delete(); } catch (Exception ignored) {} recorderFile = null; }
        hideControlPill(); hidePanel(); processing = false;
    }

    void showPanel() {
        if (panel == null) buildPanel();
        if (panel.getParent() == null) {
            try { wm.addView(panel, panelParams); } catch (Exception ignored) {}
        }
    }
    void hidePanel() {
        if (panel != null && panel.getParent() != null) {
            try { wm.removeView(panel); } catch (Exception ignored) {}
        }
    }
    void startRecordSession() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showPanel(); setStatus("মাইক পারমিশন নেই"); setResultText("মাইক পারমিশন নেই"); return;
        }
        try {
            wantListening = true;
            File dir = new File(getCacheDir(), "floating"); if (!dir.exists()) dir.mkdirs();
            recorderFile = new File(dir, "voice_" + System.currentTimeMillis() + ".m4a");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setOutputFile(recorderFile.getAbsolutePath());
            recorder.prepare(); recorder.start();
            hidePanel(); showControlPill();
            startFloatRecordPolling();
        } catch (Exception e) {
            wantListening = false; hideControlPill(); showPanel(); setStatus("রেকর্ড শুরু হয়নি"); setResultText("মাইক/রেকর্ডার চালু করা যায়নি");
            cleanupRecorder();
        }
    }
    void stopRecordAndProcess() {
        wantListening = false;
        stopFloatRecordPolling();
        File file = stopRecorderFile();
        if (file == null || !file.exists() || file.length() == 0 || file.length() > 20L * 1024 * 1024) {
            hideControlPill(); showPanel(); setStatus("কিছু শোনা যায়নি"); setResultText("কিছু শোনা যায়নি"); return;
        }
        processing = true;
        hideControlPill();
        showPanel(); setStatus("অডিও প্রসেস হচ্ছে..."); setResultText("");
        bg.execute(() -> {
            try {
                byte[] bytes = Store.readFile(file);
                if (bytes == null || bytes.length == 0) throw new Exception("audio");
                if (bytes.length > 20 * 1024 * 1024) throw new Exception("ফাইল ২০ MB-এর নিচে হতে হবে");
                String targetName = Store.langMeta(targetLangCode())[2];
                String text = Gemini.transcribeAudio(store, bytes, "audio/mp4", targetName);
                main.post(() -> {
                    finalText = text; interimText = "";
                    setStatus("প্রসেস হচ্ছে..."); setResultText(text);
                    processTranscriptFromFloating(text, file);
                });
            } catch (Exception e) {
                main.post(() -> {
                    processing = false;
                    hideControlPill();
                    setStatus("অডিও প্রসেস হয়নি");
                    String m = Gemini.normalizeGeminiError(e);
                    if (e.getMessage() != null && e.getMessage().contains("ফাইল")) m = e.getMessage();
                    setResultText(m);
                    if (panelHint != null) { panelHint.setText("API Key/ইন্টারনেট/অডিও ফাইল পরীক্ষা করুন"); panelHint.setVisibility(View.VISIBLE); }
                });
            }
        });
    }
    File stopRecorderFile() {
        if (recorder == null) return recorderFile;
        try {
            if (recorder != null) recorder.stop();
        } catch (Exception e) {
            try { if (recorderFile != null) recorderFile.delete(); } catch (Exception ignored) {}
            recorderFile = null;
        }
        try { recorder.reset(); recorder.release(); } catch (Exception ignored) {}
        recorder = null;
        return recorderFile;
    }
    void cleanupRecorder() {
        try { if (recorder != null) recorder.release(); } catch (Exception ignored) {}
        recorder = null;
    }

    void hidePanelCancel() {
        suppressProcess = true;
        wantListening = false;
        if (recognizer != null) { try { recognizer.cancel(); } catch (Exception ignored) {} }
        cleanupRecognizer(); cleanupRecorder();
        hideControlPill();
        hidePanel();
    }
    void setStatus(String s) { if (panelStatus != null) panelStatus.setText(s); }
    void setResultText(String s) {
        if (panelResult == null) return;
        panelResult.setText(s == null ? "" : s);
        final ScrollView owner = (ScrollView) panelResult.getParent();
        if (owner != null) owner.post(() -> owner.fullScroll(View.FOCUS_DOWN));
    }

    void onBubbleTap() {
        if (processing) return;
        if (wantListening) {
            if (recordingMode) stopRecordAndProcess();
            else stopListeningAndProcess();
            return;
        }
        String source = store.lsGet("sw_floating_source");
        if (source == null || source.isEmpty()) source = store.getSettings().optString("voiceMethod", "live");
        recordingMode = "record".equals(source);
        if (recordingMode) startRecordSession();
        else startListeningSession();
    }

    String targetLangCode() {
        JSONObject s = store.getSettings();
        String pref = store.lsGet("sw_floating_lang");
        if ("slot1".equals(pref)) return s.optString("langSlot1", "bn-BD");
        if ("slot2".equals(pref)) return s.optString("langSlot2", "en-US");
        return s.optInt("activeSlot", 1) == 2 ? s.optString("langSlot2", "en-US") : s.optString("langSlot1", "bn-BD");
    }
    String spokenLangCode() {
        JSONObject s = store.getSettings();
        String pref = store.lsGet("sw_floating_lang");
        if ("slot1".equals(pref)) return s.optString("langSlot1", "bn-BD");
        if ("slot2".equals(pref)) return s.optString("langSlot2", "en-US");
        String mic = s.optString("micInputLang", "auto");
        return (mic == null || mic.isEmpty() || "auto".equals(mic)) ? targetLangCode() : mic;
    }

    void startListeningSession() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showPanel(); setStatus("মাইক পারমিশন নেই"); setResultText("মাইক পারমিশন নেই"); return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showPanel(); setStatus("ভয়েস সাপোর্ট নেই"); setResultText("ভয়েস সাপোর্ট নেই"); return;
        }
        suppressProcess = false;
        wantListening = true;
        finalText = ""; interimText = "";
        if (partialFinalizeTimer != null) main.removeCallbacks(partialFinalizeTimer);
        hidePanel();
        showControlPill();
        startListeningNow();
    }

    void startListeningNow() {
        if (recognizer != null) { try { recognizer.destroy(); } catch (Exception ignored) {} }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle p) { setStatus("শুনছি..."); }
            public void onBeginningOfSpeech() { setStatus("শুনছি..."); }
            public void onRmsChanged(float r) {
                lastRmsMs = android.os.SystemClock.uptimeMillis();
                updateFloatWaveLevel(clamp01f((r + 2f) / 10f));
            }
            public void onBufferReceived(byte[] b) {}
            public void onEndOfSpeech() {
                String partial = interimText == null ? "" : interimText.trim();
                if (!partial.isEmpty()) {
                    mergeRecognitionFinal(partial);
                    interimText = "";
                    setResultText(finalText);
                }
                if (partialFinalizeTimer != null) main.removeCallbacks(partialFinalizeTimer);
                partialFinalizeTimer = () -> {
                    if (!wantListening && !processing) processFinal();
                };
                main.postDelayed(partialFinalizeTimer, 220);
            }
            public void onError(int code) { handleRecError(code); }
            public void onResults(Bundle results) {
                String t = bestRecognition(results);
                if (!t.isEmpty()) mergeRecognitionFinal(t);
                interimText = "";
                setResultText(getFullText());
                if (suppressProcess) { showPanelIdle(); return; }
                if (wantListening) { restartDelayed(); return; }
                processFinal();
            }
            public void onPartialResults(Bundle results) {
                ArrayList<String> m = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                interimText = (m != null && !m.isEmpty() && m.get(0) != null) ? m.get(0).trim() : "";
                setResultText(getFullText());
                if (wantListening) {
                    if (partialFinalizeTimer != null) main.removeCallbacks(partialFinalizeTimer);
                    partialFinalizeTimer = () -> {
                        // While listening, keep last partial visible; only restart recognizer is handled elsewhere.
                    };
                }
            }
            public void onEvent(int t, Bundle b) {}
        });
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, spokenLangCode());
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, spokenLangCode());
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false); // allow online recognition for better Bengali accuracy
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try { recognizer.startListening(intent); }
        catch (Exception e) { wantListening = false; hideControlPill(); showPanel(); setStatus("ভয়েস সমস্যা"); setResultText("শুরু করা যায়নি"); }
    }

    String bestRecognition(Bundle results) {
        ArrayList<String> candidates = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (candidates == null || candidates.isEmpty()) return "";
        float[] confidence = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
        int best = 0;
        if (confidence != null && confidence.length == candidates.size())
            for (int i = 1; i < confidence.length; i++) if (confidence[i] > confidence[best]) best = i;
        String s = candidates.get(Math.min(best, candidates.size() - 1));
        return s == null ? "" : s.trim();
    }
    void mergeRecognitionFinal(String clean) {
        clean = clean == null ? "" : clean.trim();
        if (clean.isEmpty()) return;
        if (finalText.isEmpty()) { finalText = clean; return; }
        String base = finalText.trim();
        if (base.equals(clean) || clean.startsWith(base)) { finalText = clean; return; }
        if (base.startsWith(clean)) { finalText = base; return; }
        int max = Math.min(base.length(), clean.length()), overlap = 0;
        for (int i = 1; i <= max; i++) if (base.endsWith(clean.substring(0, i))) overlap = i;
        finalText = overlap > 0 ? base + clean.substring(overlap) : base + " " + clean;
    }
    String getFullText() {
        if (finalText == null || finalText.isEmpty()) return interimText == null ? "" : interimText.trim();
        if (interimText == null || interimText.isEmpty()) return finalText;
        return (finalText + " " + interimText).trim();
    }

    void restartDelayed() {
        main.postDelayed(() -> { if (wantListening && !processing) startListeningNow(); }, 120);
    }

    void handleRecError(int code) {
        if (code == 5 || code == 6 || code == 7) { // timeout/no-speech/client: keep session alive until user taps stop
            if (suppressProcess) { wantListening = false; showPanelIdle(); return; }
            if (wantListening) { restartDelayed(); return; }
            processFinal();
            return;
        }
        wantListening = false;
        if (suppressProcess) { hideControlPill(); showPanelIdle(); return; }
        hideControlPill();
        String msg;
        if (code == 9) msg = "মাইক পারমিশন নেই";
        else if (code == 1 || code == 2) msg = "নেটওয়ার্ক সমস্যা";
        else if (code == 3) msg = "মাইক্রোফোন পাওয়া যায়নি";
        else if (code == 4) msg = "মাইক পারমিশন ব্লক";
        else msg = "ভয়েস সমস্যা";
        showPanel(); setStatus(msg); setResultText(msg);
    }

    void showPanelIdle() {
        wantListening = false;
        setStatus("শুনছি...");
        String full = getFullText();
        if (!full.isEmpty()) { setStatus("হয়েছে"); setResultText(full); if (panelHint != null) { panelHint.setText("কপি করতে টেক্সটে ট্যাপ করুন"); panelHint.setVisibility(View.VISIBLE); } }
        else setResultText("");
    }

    void stopListeningAndProcess() {
        wantListening = false;
        if (forceFinish != null) main.removeCallbacks(forceFinish);
        forceFinish = () -> {
            if (!processing) {
                String partial = interimText == null ? "" : interimText.trim();
                if (!partial.isEmpty()) {
                    mergeRecognitionFinal(partial);
                    interimText = "";
                }
                processFinal();
            }
        };
        main.postDelayed(forceFinish, 1500);
        try { if (recognizer != null) recognizer.stopListening(); else processFinal(); }
        catch (Exception e) { processFinal(); }
    }

    String modeDisplayName(String mode) {
        String fallback = mode;
        switch (mode == null ? "" : mode) {
            case "original": fallback = "Original"; break;
            case "professional": fallback = "Refine"; break;
            case "grammar": fallback = "Learner"; break;
            case "organize": fallback = "Organize"; break;
            case "prompt": fallback = "Prompt Maker"; break;
            case "translate-bn": fallback = "বাংলা"; break;
            case "translate-en": fallback = "English"; break;
            case "casual": fallback = "Casual"; break;
            case "shorten": fallback = "Shorten"; break;
            case "expand": fallback = "Expand"; break;
            case "summarize": fallback = "Summarize"; break;
            case "translate": fallback = "Translate"; break;
            case "custom": fallback = "Custom"; break;
        }
        return store == null ? fallback : store.getModeName(mode, fallback);
    }

    String resolveFloatingMode() {
        String mode = store.lsGet("sw_floating_mode");
        if (mode == null || mode.trim().isEmpty()) mode = store.lsGet("sw_tab_mode");
        if (mode == null || mode.trim().isEmpty()) mode = store.getSettings().optString("defaultMode", "professional");
        return mode.trim();
    }

    static class FloatingTransform {
        String result;
        boolean refined;
        String status;
        String hint;
        String saveMode;
    }

    /** Runs on a background thread. Every transform request goes through Gemini.processText,
     *  which sends GLOBAL_RULES + the selected mode prompt (system) + user text (contents). */
    FloatingTransform runFloatingTransform(String sourceText) {
        FloatingTransform out = new FloatingTransform();
        out.result = sourceText;
        out.saveMode = "live";
        String mode = resolveFloatingMode();
        boolean refineEnabled = !"0".equals(store.lsGet("sw_floating_refine"));
        boolean isOriginal = "original".equals(mode);
        if (!store.hasApiKey()) {
            out.status = "API Key নেই";
            out.hint = "Gemini API Key দিন, তারপর আবার চেষ্টা করুন";
            return out;
        }
        if (!refineEnabled && !isOriginal) {
            out.status = "হয়েছে (রিফাইন বন্ধ)";
            out.hint = "Settings-এ “Gemini দিয়ে রিফাইন করুন” চালু করলে নির্বাচিত mode অনুযায়ী refine হবে";
            return out;
        }
        try {
            String target = isOriginal ? "Bangla (বাংলা)" : Store.langMeta(targetLangCode())[2];
            out.result = Gemini.processText(store, sourceText, mode, "", target);
            out.refined = true;
            out.status = "হয়েছে • " + modeDisplayName(mode);
            out.hint = "কপি করতে টেক্সটে ট্যাপ করুন";
            out.saveMode = mode;
        } catch (Exception e) {
            out.result = sourceText;
            out.refined = false;
            out.status = "প্রসেস হয়নি";
            out.hint = Gemini.normalizeGeminiError(e);
        }
        return out;
    }

    void applyFloatingTransform(FloatingTransform t, String sourceText) {
        applyFloatingTransform(t, sourceText, null);
    }

    void applyFloatingTransform(FloatingTransform t, String sourceText, File audioFile) {
        processing = false;
        hideControlPill();
        setStatus(t.status);
        setResultText(t.result);
        if (panelHint != null) {
            panelHint.setText(t.hint);
            panelHint.setVisibility(t.hint == null || t.hint.isEmpty() ? View.GONE : View.VISIBLE);
        }
        saveToHistory(sourceText, t.result, t.saveMode);
        // Voice history keeps only actually recorded audio that was sent to the model
        // (record mode, audioFile != null). Live dictation has no audio recording, so
        // no voice-log entry is kept for it. Store retains only the newest 10.
        if (audioFile != null) {
            try {
                String resultText = (t.result == null || t.result.trim().isEmpty()) ? sourceText : t.result;
                if (resultText != null && !resultText.trim().isEmpty()) {
                    JSONObject entry = new JSONObject();
                    entry.put("id", "v_" + Long.toString(System.currentTimeMillis(), 36));
                    entry.put("duration", "");
                    entry.put("text", resultText);
                    entry.put("mode", t.saveMode == null || t.saveMode.isEmpty() ? "live" : t.saveMode);
                    entry.put("createdAt", System.currentTimeMillis());
                    store.voiceLogSave(entry, audioFile);
                }
            } catch (Exception ignored) {}
        }
    }

    void processFinal() {
        if (processing) return;
        if (forceFinish != null) main.removeCallbacks(forceFinish);
        String transcript = (finalText != null && !finalText.trim().isEmpty()) ? finalText.trim() : getFullText();
        cleanupRecognizer();
        if (suppressProcess) { showPanelIdle(); return; }
        if (transcript.trim().isEmpty()) {
            hideControlPill(); showPanel(); setStatus("কিছু শোনা যায়নি"); setResultText("কিছু শোনা যায়নি"); return;
        }
        processing = true;
        hideControlPill();
        showPanel();
        setStatus(modeDisplayName(resolveFloatingMode()) + " • প্রসেস হচ্ছে...");
        setResultText(transcript);
        if (panelHint != null) panelHint.setVisibility(View.GONE);
        final String text = transcript;
        bg.execute(() -> {
            FloatingTransform t = runFloatingTransform(text);
            main.post(() -> applyFloatingTransform(t, text));
        });
    }

    void saveToHistory(String original, String output, String mode) {
        try {
            if (!store.getSettings().optBoolean("autoSave", true)) return;
            JSONObject item = new JSONObject();
            item.put("id", Store.makeId());
            item.put("original", original == null ? "" : original.trim());
            item.put("output", output == null ? "" : output.trim());
            item.put("mode", mode == null || mode.isEmpty() ? "live" : mode);
            item.put("language", targetLangCode());
            item.put("createdAt", System.currentTimeMillis());
            item.put("favorite", false);
            store.dbPut(item);
        } catch (Exception ignored) {}
    }

    void processTranscriptFromFloating(final String transcript) {
        processTranscriptFromFloating(transcript, null);
    }

    void processTranscriptFromFloating(final String transcript, final File audioFile) {
        if (transcript == null || transcript.trim().isEmpty()) {
            processing = false;
            setStatus("কিছু শোনা যায়নি"); setResultText("কিছু শোনা যায়নি"); return;
        }
        processing = true;
        final String sourceText = transcript.trim();
        setStatus(modeDisplayName(resolveFloatingMode()) + " • প্রসেস হচ্ছে..."); setResultText(sourceText);
        bg.execute(() -> {
            FloatingTransform t = runFloatingTransform(sourceText);
            main.post(() -> applyFloatingTransform(t, sourceText, audioFile));
        });
    }

    void copyResultAndClose() {
        String t = panelResult == null ? "" : panelResult.getText().toString().trim();
        if (t.isEmpty()) return;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("SpeakWrite AI", t));
            setStatus("কপি হয়েছে");
            if (panelHint != null) panelHint.setVisibility(View.GONE);
            main.postDelayed(this::hidePanel, 700);
        } catch (Exception ignored) {
            setStatus("কপি করা যায়নি");
        }
    }

    void cleanupRecognizer() {
        if (recognizer != null) {
            try { recognizer.cancel(); } catch (Exception ignored) {}
            try { recognizer.destroy(); } catch (Exception ignored) {}
            recognizer = null;
        }
    }

    @Override public void onDestroy() {
        isRunning = false;
        wantListening = false;
        hideControlPill();
        main.removeCallbacksAndMessages(null);
        if (partialFinalizeTimer != null) { main.removeCallbacks(partialFinalizeTimer); partialFinalizeTimer = null; }
        cleanupRecognizer();
        cleanupRecorder();
        hidePanel();
        if (bubble != null && bubble.getParent() != null) {
            try { wm.removeView(bubble); } catch (Exception ignored) {}
        }
        bg.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
