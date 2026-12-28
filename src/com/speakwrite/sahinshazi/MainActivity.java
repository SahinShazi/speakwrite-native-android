package com.speakwrite.sahinshazi;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.os.Build;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * SpeakWrite AI — native Android port of the web app (no WebView).
 * UI/behaviour/strings follow index.html; Firebase (REST, same project) and Gemini (REST) as in web.
 */
public class MainActivity extends Activity {
    // ---------- core ----------
    Store store;
    FirebaseClient fb;
    Ui ui;
    final ExecutorService bg = Executors.newCachedThreadPool();
    final Handler main = new Handler(Looper.getMainLooper());

    // ---------- state (mirrors JS state) ----------
    String currentView = "voice";      // voice/tools/history/settings
    String currentScreen = "welcome";  // welcome/auth/apikey/app
    String userUid = "", userName = "", userEmail = "";
    String captureMode = "live";
    String selectedTabMode = "professional";
    String selectedModel = "gemini-3.5-flash-lite";
    List<String> availableModels = new ArrayList<>();
    String editingApiKeyId = "";
    String lastOriginal = "", lastMode = "original", lastOutput = "", processModeCompat = "organize", outputCompat = "";
    boolean showingAiResult = false, pendingAutoAI = false, isProcessing = false, useCloud = false;
    int timerSeconds = 0;
    String historyFilter = "all", historySearch = "";
    List<JSONObject> historyItems = new ArrayList<>();

    // ---------- root / screens ----------
    FrameLayout root;
    View welcomeV, authV, apikeyV, appV, introV;
    TextView toastView;
    Runnable toastHide;
    Dialog openDialog;

    // auth refs
    TextView authTitle, tabLoginBtn, tabRegisterBtn, authStatusMsg, loginSubmitBtn;
    LinearLayout loginForm, registerForm, forgotForm, authTabsBox;
    EditText loginEmailEt, loginPassEt, regNameEt, regEmailEt, regPassEt, forgotEmailEt;

    // apikey refs
    ImageButton btnApiBack;
    EditText apiNameEt, apiKeyEt;
    TextView selectedModelTv, connStatusTv;
    View connDot;
    TextView btnSaveKeyTv, btnTestLabelTv;
    LinearLayout apiKeysListLayout;
    TextView savedKeysCountTv;

    // app refs
    LinearLayout headerWrap, bottomNav;
    TextView modePillText, floatingButtonLabel;
    ImageView avatarView;
    ImageView modePillIcon;
    View modePill, notifDot, vlogDot;
    LinearLayout[] navItems = new LinearLayout[4];
    ImageView[] navIcons = new ImageView[4];
    TextView[] navLabels = new TextView[4];
    View[] navIconBg = new View[4];

    // voice refs
    View voiceV, toolsV, historyV, settingsV;
    ImageButton uploadBtn, muteBtn;
    Ui.Segmented modeSeg, langSeg;
    FrameLayout micHalo;
    View haloRing1, haloRing2, haloWave1, haloWave2, haloSoft;
    Ui.ProcessingRing processingRing;
    ImageButton micBtn;
    TextView micHint, timerText, interimTv, transcriptCountTv, voiceAiStatusTv;
    LinearLayout timerBadge, waveformBox, editorPanel, modeRow, micStage, voiceBottomAction;
    AiLoadingBox aiLoadingBox;
    TextView aiLoadingText;
    EditText transcriptEt;
    View waveDot;
    boolean segSilent = false;

    // tools refs
    TextView toolsSourceInfo, toolsResultLabel, toolsCountTv;
    AiLoadingBox toolsLoadingBox;
    LinearLayout toolsGridBox;
    EditText toolsOutputEt, toolsCustomEt;

    // history refs
    EditText historySearchEt;
    TextView filterAllBtn, filterFavBtn, histEmptyTitle, histEmptyDesc;
    LinearLayout histListBox, histEmptyBox;
    ScrollView historyScroll;
    List<JSONObject> histFiltered = new ArrayList<>();
    int histRendered = 0;

    // settings refs
    Spinner slot1Sp, slot2Sp, micLangSp, defaultModeSp, voiceMethodSp;
    Spinner floatingSourceSp, floatingModeSp, floatingLangSp;
    Ui.Toggle darkSw, autoSaveSw, floatingRefineSw, floatingOriginalSw;
    TextView settingsApiKeyStatus, settingsConnStatus;
    boolean settingsSilent = false;

    // ---------- speech / record ----------
    static final int ST_IDLE = 0, ST_LISTENING = 1, ST_REQUESTING = 2, ST_ERROR = 3;
    int speechState = ST_IDLE;
    SpeechRecognizer recognizer;
    boolean shouldRestart = false, stopRequested = false, sessionFinished = true, pendingMicStart = false;
    String finalTranscript = "", interimTranscript = "", speechLang = "bn-BD";
    Handler timerHandler = new Handler(Looper.getMainLooper());
    Runnable timerRunnable;
    List<Animator> micAnimators = new ArrayList<>();
    AnimatorSet waveAnim;
    MediaRecorder recorder;
    File recorderFile;
    long recStartMs = 0;
    boolean cloudOn = false, cloudBusy = false;
    MediaPlayer mediaPlayer;
    boolean programmaticText = false;
    String noteId = ""; long noteAt = 0;
    Runnable noteRunnable;
    boolean kbOpenVoice = false;
    Runnable forceFinishRunnable;

    static final int REQ_PERM = 101, REQ_AUDIO = 2001, REQ_OVERLAY = 2026;

    // ============================================================ lifecycle
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        fb = new FirebaseClient(this);
        store.fb = fb;
        fb.cloudErrorListener = () -> showToast("ক্লাউডে সেভ হয়নি, Firebase Rules দেখুন", "error", 4000);
        initTts();
        themeApplyWindowFlags();
        // Decide the first screen synchronously from the local session: returning users must land
        // straight in the app/auth, never flash the welcome screen while token refresh is in flight.
        currentScreen = fb.isLoggedIn() ? "app" : (store.getOnboarded() ? "auth" : "welcome");
        buildAll();
        applySettings();
        refreshSettingsUI();
        refreshApiStatus();
        refreshNotificationBadge();
        refreshVoiceLogBadge();
        restoreDraft();
        setMicUI("idle", null);
        fetchNotificationsRemote();
        // intro (first launch only)
        if (!"1".equals(store.lsGet(Store.K_INTRO)) && introV != null) introV.setVisibility(View.VISIBLE);
        if (fb.isLoggedIn()) {
            fb.refreshSession(new FirebaseClient.Cb<FirebaseClient.AuthResult>() {
                public void ok(FirebaseClient.AuthResult a) { onAuthUser(a.uid, a.email, a.displayName); }
                public void err(String m) { signedOutFlow(); }
            });
        } else signedOutFlow();
    }

    @Override protected void onResume() {
        super.onResume();
        if (fb != null && fb.isLoggedIn() && !userUid.isEmpty()) {
            if (!store.cloudReady) syncFromCloud();
            else { syncHistoryRemote(); fetchNotificationsRemote(); }
        }
    }

    @Override protected void onDestroy() {
        stopRecordAmplitudePolling();
        if (waveDecayRunnable != null) { main.removeCallbacks(waveDecayRunnable); waveDecayRunnable = null; }
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} }
        cleanupSpeech(true);
        stopRecorderCancel();
        if (mediaPlayer != null) { try { mediaPlayer.release(); } catch (Exception ignored) {} }
        bg.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (kbOpenVoice) { dismissKeyboardAndRestore(); return; }
        if (introV != null && introV.getVisibility() == View.VISIBLE) { introDone(); return; }
        if ("apikey".equals(currentScreen)) { showScreen("app"); showView("settings"); return; }
        super.onBackPressed();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == REQ_OVERLAY) {
            if (Build.VERSION.SDK_INT >= 23 && Settings.canDrawOverlays(this)) startFloatingService();
            else showToast("অন্যান্য অ্যাপের উপরে দেখানোর অনুমতি দিন", "error", 3200);
            return;
        }
        if (code != REQ_AUDIO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (!requireApiKey()) return;
        handleAudioUri(uri);
    }
    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] grants) {
        super.onRequestPermissionsResult(code, perms, grants);
        if (code == REQ_PERM) {
            boolean ok = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
            if (ok && pendingMicStart) { pendingMicStart = false; handleMicToggle(); }
            else if (!ok) { pendingMicStart = false; showToast("মাইক পারমিশন নেই", "error", 3200); setMicUI("error", "মাইক পারমিশন নেই"); }
        }
    }

    void themeApplyWindowFlags() {
        JSONObject s = store.getSettings();
        boolean dark = "dark".equals(s.optString("theme"));
        getWindow().setStatusBarColor(dark ? 0xFF121212 : 0xFFF5F5F7);
        getWindow().setNavigationBarColor(dark ? 0xFF1E1E1E : 0xFFFFFFFF);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR; else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    // ============================================================ build
    void buildAll() {
        JSONObject s = store.getSettings();
        ui = new Ui(this, "dark".equals(s.optString("theme")));
        themeApplyWindowFlags();
        root = new FrameLayout(this);
        root.setBackground(ui.bgGradient());
        final FrameLayout rootRef = root;
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            try {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    int imeBottom = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom;
                    if (imeBottom > ui.dp(100)) main.post(() -> setKeyboardOpen(true));
                    else if (imeBottom == 0 && kbOpenVoice) main.post(() -> setKeyboardOpen(false));
                }
            } catch (Exception ignored) {}
            return insets;
        });
        FrameLayout host = new FrameLayout(this);
        host.setClipChildren(true); // MUST clip: otherwise ScrollView content draws over header/nav (screenshot bug)
        root.addView(host, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        welcomeV = buildWelcome();
        authV = buildAuth();
        apikeyV = buildApiKey();
        appV = buildApp();
        host.addView(welcomeV); host.addView(authV); host.addView(apikeyV); host.addView(appV);
        introV = buildIntro();
        introV.setVisibility(View.GONE);
        root.addView(introV, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        toastView = buildToast();
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tp.topMargin = ui.dp(14);
        root.addView(toastView, tp);
        setContentView(root);
        registerImeControllerListener();
        registerGlobalFocusListener();
        showScreen(currentScreen);
        if (!"welcome".equals(currentScreen)) { /* keep */ }
        showView(currentView);
        rootRef.requestApplyInsets();
    }

    /** .ai-loading: 4px gradient bar sliding across + spinner row (bar 42% width, -120% -> 320%, 1.05s) */
    class AiLoadingBox extends LinearLayout {
        final TextView textView;
        final View barTrack, barInner;
        ObjectAnimator barAnim;
        AiLoadingBox() {
            super(MainActivity.this);
            setOrientation(VERTICAL);
            FrameLayout trackWrap = new FrameLayout(MainActivity.this);
            trackWrap.setBackground(ui.round(ui.dark ? 0xFF1E2E4A : 0xFFE0E7FF, 999));
            trackWrap.setClipChildren(true);
            barInner = new View(MainActivity.this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF4F46E5, 0xFFA855F7, 0xFF3B82F6});
            g.setCornerRadius(ui.dp(999));
            barInner.setBackground(g);
            barInner.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(140), ui.dp(4)));
            trackWrap.addView(barInner);
            barTrack = trackWrap;
            addView(trackWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4)));
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            ProgressBar pb = new ProgressBar(MainActivity.this);
            pb.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(14), ui.dp(14)));
            try { pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.dark ? 0xFF818CF8 : 0xFF4F46E5)); } catch (Exception ignored) {}
            row.addView(pb);
            textView = ui.txt("প্রসেস হচ্ছে...", 12, ui.dark ? 0xFFA5B4FC : 0xFF4F46E5, ui.fBold);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = ui.dp(8); textView.setLayoutParams(tlp);
            row.addView(textView);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = ui.dp(5); row.setLayoutParams(rlp);
            addView(row);
            setVisibility(GONE);
        }
        @Override public void setVisibility(int visibility) {
            super.setVisibility(visibility);
            if (visibility == VISIBLE) {
                post(() -> {
                    int trackW = barTrack.getWidth();
                    if (trackW <= 0) return;
                    float innerW = barInner.getWidth() > 0 ? barInner.getWidth() : ui.dp(140);
                    if (barAnim != null) barAnim.cancel();
                    barAnim = ObjectAnimator.ofFloat(barInner, "translationX", -1.2f * innerW, 3.2f * innerW);
                    barAnim.setDuration(1050);
                    barAnim.setRepeatCount(ValueAnimator.INFINITE);
                    barAnim.setRepeatMode(ValueAnimator.RESTART);
                    barAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                    barAnim.start();
                });
            } else if (barAnim != null) { barAnim.cancel(); barAnim = null; }
        }
    }
    TextView buildToast() {
        TextView t = ui.txt("", 13, 0xFFFFFFFF, ui.fSemi);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(10));
        t.setVisibility(View.GONE);
        t.setElevation(ui.dp(6));
        return t;
    }
    void showToast(String msg, String type) { showToast(msg, type, 2400); }
    void showToast(String msg, String type, int ms) {
        if (toastView == null || msg == null) return;
        int bg = "success".equals(type) ? 0xFF15803D : "error".equals(type) ? 0xFFB91C1C : "info".equals(type) ? 0xFF1D4ED8 : 0xFF0F172A;
        toastView.setText(msg);
        toastView.setBackground(ui.round(bg, 14));
        toastView.setVisibility(View.VISIBLE);
        if (toastHide != null) main.removeCallbacks(toastHide);
        toastHide = () -> toastView.setVisibility(View.GONE);
        main.postDelayed(toastHide, ms);
    }

    ScrollView scrollHost(View content) {
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sv.addView(content);
        return sv;
    }
    LinearLayout vcol(int pad) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(ui.dp(pad), ui.dp(pad), ui.dp(pad), ui.dp(pad));
        return l;
    }
    ImageView logoView(int sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.logo);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(sizeDp), ui.dp(sizeDp)));
        return iv;
    }
    TextView pill(String s, int bg, int fg, float size) {
        TextView t = ui.txt(s, size, fg, ui.fBold);
        t.setBackground(ui.round(bg, 999));
        t.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        return t;
    }

    // ---------- welcome ----------
    View buildWelcome() {
        LinearLayout col = vcol(22);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout card = ui.card();
        card.setBackground(ui.roundStroke(ui.dark ? 0xF011192C : 0xEBFFFFFF, 28, ui.dark ? 0xFF2A2A31 : 0xF5FFFFFF));
        card.setElevation(ui.dp(8));
        card.setPadding(ui.dp(20), ui.dp(26), ui.dp(20), ui.dp(22));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = ui.dp(46);
        col.addView(card, cardLp);
        // Gradient hero with logo medallion + decorative circles (welcome redesign)
        FrameLayout hero = new FrameLayout(this);
        hero.setClipChildren(true);
        GradientDrawable heroBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF4F46E5, 0xFF7C3AED, 0xFF9333EA});
        heroBg.setCornerRadius(ui.dp(20));
        hero.setBackground(heroBg);
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(178));
        heroLp.bottomMargin = ui.dp(18);
        card.addView(hero, heroLp);
        ImageView heroImg = new ImageView(this);
        heroImg.setImageResource(R.drawable.welcome_hero);
        heroImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroImg.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        heroImg.setContentDescription("SpeakWrite AI");
        hero.addView(heroImg);
        LinearLayout logoRow = new LinearLayout(this); logoRow.setGravity(Gravity.CENTER_HORIZONTAL); logoRow.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.topMargin = 0;
        TextView badge = ui.txt("AI ভয়েস অ্যাসিস্ট্যান্ট", 11.5f, ui.PRIMARY, ui.fBold);
        badge.setBackground(ui.roundStroke(ui.PRIMARY_SOFT, 999, 0xFFBFDBFE, 1.5f));
        badge.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
        logoRow.addView(badge, badgeLp);
        card.addView(logoRow);
        SpannableString title = new SpannableString("SpeakWrite AI");
        title.setSpan(new ForegroundColorSpan(ui.PRIMARY), 5, 10, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView t = ui.txt(title.toString(), 34, ui.TEXT, ui.fBold);
        t.setText(title); t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = ui.dp(14); card.addView(t, tLp);
        TextView tag = ui.txt("Speak Naturally. Write Brilliantly.", 14.5f, ui.PRIMARY, ui.fBold);
        tag.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagLp.topMargin = ui.dp(4); card.addView(tag, tagLp);
        tagLp.bottomMargin = ui.dp(16);
        LinearLayout stepsBox = new LinearLayout(this); stepsBox.setOrientation(LinearLayout.VERTICAL);
        stepsBox.setBackground(ui.roundStroke(ui.SURFACE2, 18, ui.BORDER));
        stepsBox.setPadding(ui.dp(13), ui.dp(13), ui.dp(13), ui.dp(13));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.bottomMargin = ui.dp(18);
        card.addView(stepsBox, sbLp);
        String[][] steps = {
            {"1", "অ্যাকাউন্ট লগইন / রেজিস্ট্রেশন"}, {"2", "Live বা AI Mode বেছে নিন"}, {"3", "বলুন এবং কপি করুন"}};
        int stepIdx = 0;
        for (String[] st : steps) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            TextView num = ui.txt(st[0], 12.5f, 0xFFFFFFFF, ui.fBold);
            GradientDrawable numBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF3B82F6, 0xFF2563EB});
            numBg.setCornerRadius(ui.dp(9));
            num.setGravity(Gravity.CENTER); num.setBackground(numBg);
            num.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)));
            row.addView(num);
            TextView label = ui.txt(st[1], 13.5f, ui.TEXT, ui.fBold);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ll.leftMargin = ui.dp(11); row.addView(label, ll);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (stepIdx++ > 0) rlp.topMargin = ui.dp(10);
            stepsBox.addView(row, rlp);
        }
        LinearLayout pills = new LinearLayout(this); pills.setGravity(Gravity.CENTER); pills.setOrientation(LinearLayout.HORIZONTAL);
        Object[][] feats = {
            {"লাইভ ভয়েস", R.drawable.i_mic}, {"অডিও আপলোড", R.drawable.i_upload}, {"AI রিফাইন", R.drawable.i_sparkle_s}};
        for (int fi = 0; fi < feats.length; fi++) {
            LinearLayout tile = new LinearLayout(this); tile.setOrientation(LinearLayout.VERTICAL); tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setBackground(ui.roundStroke(ui.SURFACE2, 16, ui.BORDER));
            tile.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
            tile.addView(ui.iconView((Integer) feats[fi][1], ui.PRIMARY, 20));
            TextView fl = ui.txt((String) feats[fi][0], 11.5f, ui.TEXT, ui.fBold);
            fl.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams fllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fllp.topMargin = ui.dp(6); fl.setLayoutParams(fllp);
            tile.addView(fl);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (fi > 0) plp.leftMargin = ui.dp(8);
            if (fi < feats.length - 1) plp.rightMargin = ui.dp(0);
            tile.setLayoutParams(plp);
            pills.addView(tile);
        }
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp2.topMargin = 0; plp2.bottomMargin = ui.dp(18); card.addView(pills, plp2);
        LinearLayout startBtn = new LinearLayout(this);
        startBtn.setOrientation(LinearLayout.HORIZONTAL); startBtn.setGravity(Gravity.CENTER);
        startBtn.setBackground(ui.round(0xFF4F46E5, 15)); startBtn.setPadding(ui.dp(24), 0, ui.dp(24), 0);
        startBtn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
        startBtn.addView(ui.txt("শুরু করুন", 16, 0xFFFFFFFF, ui.fBold));
        ImageView arr = ui.iconView(R.drawable.i_arrow, 0xFFFFFFFF, 19);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(arr.getLayoutParams());
        alp.leftMargin = ui.dp(8); arr.setLayoutParams(alp); startBtn.addView(arr);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50));
        blp.topMargin = ui.dp(18); card.addView(startBtn, blp);
        ui.pressScale(startBtn);
        startBtn.setOnClickListener(v -> {
            store.setOnboarded(true);
            if (!userUid.isEmpty()) { showScreen("app"); showView("voice"); }
            else { setAuthMode("login"); showScreen("auth"); }
        });
        return scrollHost(col);
    }

    // ---------- auth ----------
    View buildAuth() {
        LinearLayout col = vcol(20);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout card = ui.card();
        card.setBackground(ui.roundStroke(ui.dark ? 0xF011192C : 0xEBFFFFFF, 28, ui.dark ? 0xFF2A2A31 : 0xF5FFFFFF));
        card.setElevation(ui.dp(8));
        card.setPadding(ui.dp(20), ui.dp(26), ui.dp(20), ui.dp(22));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = ui.dp(40); col.addView(card, clp);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setGravity(Gravity.CENTER_HORIZONTAL);
        head.addView(logoView(62));
        authTitle = ui.txt("অ্যাকাউন্ট লগইন", 22, ui.TEXT, ui.fBold);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atlp.topMargin = ui.dp(10); authTitle.setGravity(Gravity.CENTER); head.addView(authTitle, atlp);
        card.addView(head);
        authTabsBox = new LinearLayout(this); authTabsBox.setOrientation(LinearLayout.HORIZONTAL);
        authTabsBox.setBackground(ui.roundStroke(ui.SURFACE2, 14, ui.BORDER));
        authTabsBox.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        tabLoginBtn = ui.txt("লগইন", 13.5f, ui.MUTED, ui.fBold);
        tabRegisterBtn = ui.txt("রেজিস্ট্রেশন", 13.5f, ui.MUTED, ui.fBold);
        for (TextView t : new TextView[]{tabLoginBtn, tabRegisterBtn}) {
            t.setGravity(Gravity.CENTER); t.setPadding(ui.dp(10), 0, ui.dp(10), 0);
            t.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(38), 1f));
            t.setClickable(true);
            authTabsBox.addView(t);
        }
        tabLoginBtn.setOnClickListener(v -> setAuthMode("login"));
        tabRegisterBtn.setOnClickListener(v -> setAuthMode("register"));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = ui.dp(16); card.addView(authTabsBox, tlp);

        // login form
        loginForm = authForm();
        loginEmailEt = labelledInput(loginForm, "ইমেইল", "name@email.com", android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        loginPassEt = labelledInput(loginForm, "পাসওয়ার্ড", "••••••••", android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView forgot = ui.txt("পাসওয়ার্ড ভুলে গেছেন?", 13, ui.PRIMARY, ui.fSemi);
        forgot.setGravity(Gravity.END); forgot.setClickable(true); forgot.setPadding(0, ui.dp(6), 0, ui.dp(2));
        forgot.setOnClickListener(v -> setAuthMode("forgot"));
        loginForm.addView(forgot);
        loginSubmitBtn = ui.primaryBtn("লগইন করুন");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = ui.dp(8); loginForm.addView(loginSubmitBtn, slp);
        loginSubmitBtn.setOnClickListener(v -> doLogin());
        card.addView(loginForm);

        registerForm = authForm();
        regNameEt = labelledInput(registerForm, "নাম", "আপনার নাম", android.text.InputType.TYPE_CLASS_TEXT);
        regEmailEt = labelledInput(registerForm, "ইমেইল", "name@email.com", android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        regPassEt = labelledInput(registerForm, "পাসওয়ার্ড (কমপক্ষে ৬ অক্ষর)", "••••••••", android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView regBtn = ui.primaryBtn("রেজিস্ট্রেশন করুন");
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = ui.dp(10); registerForm.addView(regBtn, rlp);
        regBtn.setOnClickListener(v -> doRegister());
        card.addView(registerForm);

        forgotForm = authForm();
        forgotEmailEt = labelledInput(forgotForm, "আপনার রেজিস্টার্ড ইমেইল", "name@email.com", android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        TextView forgotBtn = ui.primaryBtn("রিসেট ইমেইল পাঠান");
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = ui.dp(10); forgotForm.addView(forgotBtn, flp);
        forgotBtn.setOnClickListener(v -> doForgot());
        TextView backLogin = ui.softBtn("লগইনে ফিরে যান");
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = ui.dp(8); forgotForm.addView(backLogin, blp);
        backLogin.setOnClickListener(v -> setAuthMode("login"));
        card.addView(forgotForm);

        authStatusMsg = ui.txt("", 13, ui.MUTED, ui.fMed);
        authStatusMsg.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams aslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aslp.topMargin = ui.dp(12); card.addView(authStatusMsg, aslp);
        setAuthMode("login");
        return scrollHost(col);
    }
    LinearLayout authForm() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(14); l.setLayoutParams(lp);
        return l;
    }
    EditText labelledInput(LinearLayout parent, String label, String hint, int type) {
        TextView lb = ui.label(label);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.bottomMargin = ui.dp(6); if (parent.getChildCount() > 0) llp.topMargin = ui.dp(10);
        parent.addView(lb, llp);
        EditText e = ui.input(hint, type);
        parent.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }
    void setAuthMode(String mode) {
        if (authStatusMsg != null) { authStatusMsg.setText(""); authStatusMsg.setTextColor(ui.MUTED); }
        authTabsBox.setVisibility("forgot".equals(mode) ? View.GONE : View.VISIBLE);
        loginForm.setVisibility("login".equals(mode) ? View.VISIBLE : View.GONE);
        registerForm.setVisibility("register".equals(mode) ? View.VISIBLE : View.GONE);
        forgotForm.setVisibility("forgot".equals(mode) ? View.VISIBLE : View.GONE);
        tabLoginBtn.setBackground("login".equals(mode) ? ui.round(ui.SURFACE, 10) : ui.round(0, 10));
        tabLoginBtn.setTextColor("login".equals(mode) ? ui.PRIMARY : ui.MUTED);
        tabRegisterBtn.setBackground("register".equals(mode) ? ui.round(ui.SURFACE, 10) : ui.round(0, 10));
        tabRegisterBtn.setTextColor("register".equals(mode) ? ui.PRIMARY : ui.MUTED);
        authTitle.setText("register".equals(mode) ? "নতুন অ্যাকাউন্ট" : "forgot".equals(mode) ? "পাসওয়ার্ড রিসেট" : "অ্যাকাউন্ট লগইন");
    }
    void doLogin() {
        String email = loginEmailEt.getText().toString().trim(), pass = loginPassEt.getText().toString();
        loginSubmitBtn.setEnabled(false); loginSubmitBtn.setAlpha(0.6f);
        authStatusMsg.setTextColor(ui.MUTED); authStatusMsg.setText("লগইন হচ্ছে...");
        fb.signIn(email, pass, new FirebaseClient.Cb<FirebaseClient.AuthResult>() {
            public void ok(FirebaseClient.AuthResult a) {
                loginSubmitBtn.setEnabled(true); loginSubmitBtn.setAlpha(1f);
                store.setOnboarded(true);
                onAuthUser(a.uid, a.email, a.displayName);
            }
            public void err(String m) {
                loginSubmitBtn.setEnabled(true); loginSubmitBtn.setAlpha(1f);
                authStatusMsg.setTextColor(ui.ERRORC); authStatusMsg.setText(m);
            }
        });
    }
    void doRegister() {
        final String name = regNameEt.getText().toString().trim(), email = regEmailEt.getText().toString().trim(), pass = regPassEt.getText().toString();
        authStatusMsg.setTextColor(ui.MUTED); authStatusMsg.setText("অ্যাকাউন্ট তৈরি হচ্ছে...");
        fb.signUp(email, pass, name, new FirebaseClient.Cb<FirebaseClient.AuthResult>() {
            public void ok(FirebaseClient.AuthResult a) {
                store.setOnboarded(true);
                String displayName = name.isEmpty() ? email.split("@")[0] : name;
                showToast("স্বাগতম!", "success");
                onAuthUser(a.uid, email, displayName);
            }
            public void err(String m) { authStatusMsg.setTextColor(ui.ERRORC); authStatusMsg.setText(m); }
        });
    }
    void doForgot() {
        String email = forgotEmailEt.getText().toString().trim();
        authStatusMsg.setTextColor(ui.MUTED); authStatusMsg.setText("ইমেইল পাঠানো হচ্ছে...");
        fb.sendReset(email, new FirebaseClient.Cb<Boolean>() {
            public void ok(Boolean v) {
                authStatusMsg.setTextColor(ui.SUCCESS);
                authStatusMsg.setText("পাসওয়ার্ড রিসেট ইমেইল পাঠানো হয়েছে! ইনবক্স/স্প্যাম চেক করুন।");
            }
            public void err(String m) { authStatusMsg.setTextColor(ui.ERRORC); authStatusMsg.setText(m); }
        });
    }

    // ---------- api key screen ----------
    View buildApiKey() {
        LinearLayout col = vcol(16);
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        btnApiBack = ui.plainIcon(R.drawable.i_back, ui.TEXT, 40);
        btnApiBack.setOnClickListener(v -> { showScreen("app"); showView("settings"); });
        top.addView(btnApiBack);
        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = ui.dp(8); titles.setLayoutParams(tlp);
        titles.addView(ui.txt("API ও মডেল ম্যানেজার", 11, ui.PRIMARY, ui.fBold));
        titles.addView(ui.txt("Gemini API Keys", 22, ui.TEXT, ui.fBold));
        top.addView(titles);
        col.addView(top);

        LinearLayout card1 = ui.card();
        LinearLayout.LayoutParams c1lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c1lp.topMargin = ui.dp(14); card1.setLayoutParams(c1lp);
        apiNameEt = labelledInput(card1, "কী-এর নাম", "যেমন: Personal, Backup 1", android.text.InputType.TYPE_CLASS_TEXT);
        TextView keyLabel = ui.label("Gemini API Key");
        LinearLayout.LayoutParams kllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kllp.topMargin = ui.dp(12); kllp.bottomMargin = ui.dp(6); card1.addView(keyLabel, kllp);
        LinearLayout keyRow = new LinearLayout(this); keyRow.setOrientation(LinearLayout.HORIZONTAL); keyRow.setGravity(Gravity.CENTER_VERTICAL);
        keyRow.setBackground(ui.roundStroke(ui.FIELD, 13, ui.BORDER, 1.5f));
        keyRow.setPadding(ui.dp(14), 0, ui.dp(4), 0);
        keyRow.addView(ui.iconView(R.drawable.i_key, ui.MUTED, 17));
        apiKeyEt = ui.input("AIza...", android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKeyEt.setBackground(null);
        apiKeyEt.setPadding(ui.dp(10), 0, ui.dp(4), 0);
        apiKeyEt.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(46), 1f));
        keyRow.addView(apiKeyEt);
        ImageButton eyeBtn = ui.plainIcon(R.drawable.i_eye, ui.MUTED, 38);
        eyeBtn.setOnClickListener(v -> {
            boolean show = apiKeyEt.getInputType() != android.text.InputType.TYPE_CLASS_TEXT;
            // toggle password visibility
            int inp = apiKeyEt.getInputType();
            boolean isPw = (inp & android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0;
            if (isPw) { apiKeyEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT); eyeBtn.setImageResource(R.drawable.i_eyeoff); }
            else { apiKeyEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); eyeBtn.setImageResource(R.drawable.i_eye); }
            apiKeyEt.setSelection(apiKeyEt.getText().length());
        });
        keyRow.addView(eyeBtn);
        ImageButton pasteBtn = ui.plainIcon(R.drawable.i_paste, ui.MUTED, 38);
        pasteBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0) {
                    CharSequence cs = cd.getItemAt(0).coerceToText(this);
                    if (cs != null && cs.length() > 0) { apiKeyEt.setText(cs.toString().trim()); showToast("পেস্ট হয়েছে", "success"); }
                }
            } catch (Exception e) { showToast("পেস্ট করা যায়নি", "error"); }
        });
        keyRow.addView(pasteBtn);
        card1.addView(keyRow);
        TextView modelLabel = ui.label("মডেল নির্বাচন");
        LinearLayout.LayoutParams mllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mllp.topMargin = ui.dp(12); mllp.bottomMargin = ui.dp(6); card1.addView(modelLabel, mllp);
        LinearLayout modelBtn = new LinearLayout(this); modelBtn.setOrientation(LinearLayout.HORIZONTAL); modelBtn.setGravity(Gravity.CENTER_VERTICAL);
        modelBtn.setBackground(ui.roundStroke(ui.FIELD, 14, ui.BORDER));
        modelBtn.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
        selectedModelTv = ui.txt(selectedModel, 13.5f, ui.TEXT, ui.fBold);
        selectedModelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        modelBtn.addView(selectedModelTv);
        modelBtn.addView(ui.iconView(R.drawable.i_chevd, ui.MUTED, 18));
        modelBtn.setClickable(true);
        modelBtn.setOnClickListener(v -> openModelPicker());
        card1.addView(modelBtn);
        LinearLayout conn = new LinearLayout(this); conn.setOrientation(LinearLayout.HORIZONTAL); conn.setGravity(Gravity.CENTER_VERTICAL);
        conn.setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(9));
        connDot = new View(this); connDot.setBackground(ui.oval(0xFF94A3B8));
        connDot.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)));
        conn.addView(connDot);
        connStatusTv = ui.txt("সংযোগ পরীক্ষিত নয়", 13, ui.MUTED, ui.fSemi);
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cslp.leftMargin = ui.dp(8); connStatusTv.setLayoutParams(cslp); conn.addView(connStatusTv);
        conn.setBackground(ui.roundStroke(ui.SURFACE2, 12, ui.BORDER));
        LinearLayout.LayoutParams conlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        conlp.topMargin = ui.dp(12); conn.setLayoutParams(conlp);
        // keep reference to container for recolour via tag index 0 child of card1? store in field through view parent later
        card1.addView(conn);
        ((ViewGroup) conn.getParent()).getChildAt(((ViewGroup) conn.getParent()).indexOfChild(conn)); // no-op
        connHolder = conn;

        btnSaveKeyTv = ui.primaryBtn("সেভ ও অ্যাক্টিভ করুন");
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svlp.topMargin = ui.dp(14); btnSaveKeyTv.setLayoutParams(svlp);
        btnSaveKeyTv.setOnClickListener(v -> handleSaveApiKey());
        card1.addView(btnSaveKeyTv);
        LinearLayout row2 = new LinearLayout(this); row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = ui.dp(10); row2.setLayoutParams(r2lp);
        btnTestLabelTv = ui.secondaryBtn("Test Key");
        btnTestLabelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnTestLabelTv.setOnClickListener(v -> handleTestConnection());
        row2.addView(btnTestLabelTv);
        TextView skipBtn = ui.softBtn("অ্যাপে যান");
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sklp.leftMargin = ui.dp(10); skipBtn.setLayoutParams(sklp);
        skipBtn.setOnClickListener(v -> { showScreen("app"); showView("voice"); });
        row2.addView(skipBtn);
        card1.addView(row2);
        col.addView(card1);

        LinearLayout card2 = ui.card();
        LinearLayout.LayoutParams c2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c2lp.topMargin = ui.dp(12); card2.setLayoutParams(c2lp);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(ui.txt("সেভ করা API Keys", 16, ui.TEXT, ui.fBold));
        savedKeysCountTv = ui.txt("0 টি", 12.5f, ui.MUTED, ui.fMed);
        savedKeysCountTv.setGravity(Gravity.END);
        savedKeysCountTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(savedKeysCountTv);
        card2.addView(head);
        apiKeysListLayout = new LinearLayout(this); apiKeysListLayout.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.topMargin = ui.dp(10); apiKeysListLayout.setLayoutParams(klp);
        card2.addView(apiKeysListLayout);
        col.addView(card2);

        LinearLayout card3 = ui.card();
        LinearLayout.LayoutParams c3lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c3lp.topMargin = ui.dp(12); card3.setLayoutParams(c3lp);
        String[] steps = {"Google AI Studio খুলুন", "API Key ও পছন্দের মডেল বেছে টেস্ট করুন", "সেভ ও অ্যাক্টিভ চাপুন"};
        for (int i = 0; i < 3; i++) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            TextView n = ui.txt(String.valueOf(i + 1), 11.5f, ui.PRIMARY, ui.fBold);
            n.setGravity(Gravity.CENTER); n.setBackground(ui.round(ui.PRIMARY_SOFT, 7));
            n.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
            row.addView(n);
            TextView t = ui.txt(steps[i], 13.5f, ui.TEXT, ui.fMed);
            LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp2.leftMargin = ui.dp(10); t.setLayoutParams(tlp2); row.addView(t);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = ui.dp(10); row.setLayoutParams(rlp);
            card3.addView(row);
        }
        LinearLayout getKey = new LinearLayout(this); getKey.setOrientation(LinearLayout.HORIZONTAL); getKey.setGravity(Gravity.CENTER);
        getKey.setBackground(ui.roundStroke(ui.SURFACE, 10, 0xFFBFDBFE, 1.5f));
        getKey.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        getKey.addView(ui.txt("Get API Key", 14, ui.PRIMARY, ui.fSemi));
        ImageView ext = ui.iconView(R.drawable.i_external, ui.PRIMARY, 16);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ext.getLayoutParams()); elp.leftMargin = ui.dp(6); ext.setLayoutParams(elp);
        getKey.addView(ext);
        LinearLayout.LayoutParams gklp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(36));
        gklp.topMargin = ui.dp(14); getKey.setLayoutParams(gklp);
        getKey.setClickable(true);
        getKey.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))); }
            catch (Exception ignored) {}
        });
        card3.addView(getKey);
        col.addView(card3);
        return scrollHost(col);
    }
    View connHolder;
    void setConnectionStatus(String state, String msg) {
        if (connStatusTv == null) return;
        connStatusTv.setText(msg);
        int dotC, txtC, bgC, bdC;
        switch (state) {
            case "loading":
                dotC = 0xFF3B82F6; txtC = ui.dark ? 0xFF93C5FD : 0xFF1D4ED8;
                bgC = ui.dark ? 0x2E2563EB : 0xFFEFF6FF; bdC = ui.dark ? 0x5960A5FA : 0xFFBFDBFE; break;
            case "success":
                dotC = ui.SUCCESS; txtC = ui.dark ? 0xFF86EFAC : 0xFF166534;
                bgC = ui.dark ? 0x2E16A34A : 0xFFECFDF5; bdC = ui.dark ? 0x594ADE80 : 0xFFBBF7D0; break;
            case "error":
                dotC = ui.ERRORC; txtC = ui.dark ? 0xFFFCA5A5 : 0xFFB91C1C;
                bgC = ui.dark ? 0x2EDC2626 : 0xFFFEF2F2; bdC = ui.dark ? 0x59F87171 : 0xFFFECACA; break;
            default: dotC = 0xFF94A3B8; txtC = ui.MUTED; bgC = ui.SURFACE2; bdC = ui.BORDER; break;
        }
        connDot.setBackground(ui.oval(dotC));
        connStatusTv.setTextColor(txtC);
        if (connHolder != null) connHolder.setBackground(ui.roundStroke(bgC, 12, bdC));
    }
    void resetApiForm() {
        editingApiKeyId = "";
        apiNameEt.setText(""); apiKeyEt.setText("");
        apiKeyEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        selectedModel = Gemini.getModel(store);
        selectedModelTv.setText(selectedModel);
        btnSaveKeyTv.setText("সেভ ও অ্যাক্টিভ করুন");
    }
    void openApiSetup(boolean fromSettings) {
        resetApiForm();
        renderApiKeysList();
        setConnectionStatus("idle", store.hasApiKey() ? "অ্যাক্টিভ: " + Gemini.getModel(store) : "কী ও মডেল বেছে টেস্ট করুন");
        btnApiBack.setVisibility((fromSettings || store.getOnboarded()) ? View.VISIBLE : View.GONE);
        showScreen("apikey");
    }
    void handleSaveApiKey() {
        String key = apiKeyEt.getText().toString().trim(), name = apiNameEt.getText().toString().trim();
        if (key.isEmpty()) { showToast("API Key লিখুন", "error"); apiKeyEt.requestFocus(); return; }
        JSONObject saved = store.addOrUpdateApiKey(editingApiKeyId, name, key, selectedModel);
        resetApiForm(); renderApiKeysList(); refreshApiStatus();
        setConnectionStatus("success", "\"" + saved.optString("name") + "\" (" + saved.optString("model") + ") অ্যাক্টিভ হয়েছে");
        showToast(saved.optString("name") + " অ্যাক্টিভ", "success");
    }
    void handleTestConnection() {
        String key = apiKeyEt.getText().toString().trim();
        if (key.isEmpty()) key = store.getApiKey();
        if (key.isEmpty()) { setConnectionStatus("error", "আগে API Key লিখুন"); showToast("আগে API Key লিখুন", "error"); apiKeyEt.requestFocus(); return; }
        final String model = selectedModel.isEmpty() ? Store.DEFAULT_FREE_MODELS[0] : selectedModel;
        final String useKey = key;
        setConnectionStatus("loading", model + " টেস্ট হচ্ছে...");
        btnTestLabelTv.setText("টেস্ট হচ্ছে..."); btnTestLabelTv.setEnabled(false);
        bg.execute(() -> {
            try {
                Gemini.testSpecificModel(store, useKey, model);
                main.post(() -> {
                    setConnectionStatus("success", "কাজ করছে! মডেল: " + model);
                    showToast(model + " সফল!", "success");
                    if (settingsConnStatus != null) settingsConnStatus.setText("সফল (" + model + ")");
                });
            } catch (Exception e) {
                String m = Gemini.normalizeGeminiError(e);
                main.post(() -> {
                    setConnectionStatus("error", m); showToast(m, "error", 3600);
                    if (settingsConnStatus != null) settingsConnStatus.setText("ব্যর্থ");
                });
            } finally { main.post(() -> { btnTestLabelTv.setText("Test Key"); btnTestLabelTv.setEnabled(true); }); }
        });
    }
    void renderApiKeysList() {
        if (apiKeysListLayout == null) return;
        apiKeysListLayout.removeAllViews();
        List<JSONObject> list = store.getApiKeys();
        JSONObject activeObj = store.getActiveApiKeyObj();
        String activeId = activeObj != null ? activeObj.optString("id") : "";
        savedKeysCountTv.setText(list.size() + " টি");
        if (list.isEmpty()) {
            TextView empty = ui.txt("কোনো API Key সেভ নেই", 13, ui.MUTED, ui.fMed);
            empty.setGravity(Gravity.CENTER); empty.setPadding(0, ui.dp(14), 0, ui.dp(14));
            apiKeysListLayout.addView(empty);
            return;
        }
        for (JSONObject item : list) {
            final String id = item.optString("id");
            final boolean isActive = id.equals(activeId);
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(ui.roundStroke(isActive ? (ui.dark ? 0x263B82F6 : ui.PRIMARY_SOFT) : ui.SURFACE2, 15,
                isActive ? (ui.dark ? 0xFF3B82F6 : 0xFF60A5FA) : ui.BORDER, 1.5f));
            row.setPadding(ui.dp(13), ui.dp(12), ui.dp(13), ui.dp(12));
            LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout nameRow = new LinearLayout(this); nameRow.setOrientation(LinearLayout.HORIZONTAL); nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(ui.txt(item.optString("name"), 14, ui.TEXT, ui.fBold));
            if (isActive) {
                TextView b = pill("Active", ui.SUCCESS, 0xFFFFFFFF, 10);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.leftMargin = ui.dp(6); b.setLayoutParams(blp); nameRow.addView(b);
            }
            TextView mb = pill(item.optString("model", Store.DEFAULT_FREE_MODELS[0]), ui.PRIMARY_SOFT, ui.PRIMARY, 10);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.leftMargin = ui.dp(6); mb.setLayoutParams(mlp); nameRow.addView(mb);
            info.addView(nameRow);
            TextView mask = ui.txt(Ui.maskKey(item.optString("key")), 12, ui.MUTED, ui.fMed);
            LinearLayout.LayoutParams mklp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mklp.topMargin = ui.dp(3); mask.setLayoutParams(mklp); info.addView(mask);
            row.addView(info);
            if (!isActive) {
                TextView on = ui.txt("চালু", 12, ui.PRIMARY, ui.fBold);
                on.setGravity(Gravity.CENTER);
                on.setBackground(ui.roundStroke(ui.SURFACE, 10, ui.BORDER));
                on.setPadding(ui.dp(11), 0, ui.dp(11), 0);
                on.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(32)));
                on.setClickable(true);
                on.setOnClickListener(v -> {
                    store.setActiveApiKey(id);
                    String mdl = item.optString("model");
                    if (!mdl.isEmpty()) { selectedModel = mdl; selectedModelTv.setText(mdl); }
                    renderApiKeysList(); refreshApiStatus();
                    setConnectionStatus("success", "\"" + item.optString("name") + "\" (" + (mdl.isEmpty() ? Gemini.getModel(store) : mdl) + ") অ্যাক্টিভ");
                    showToast(item.optString("name") + " চালু হয়েছে", "success");
                });
                row.addView(on);
            }
            ImageButton edit = ui.plainIcon(R.drawable.i_edit, ui.MUTED, 38);
            edit.setOnClickListener(v -> {
                editingApiKeyId = id;
                apiNameEt.setText(item.optString("name")); apiKeyEt.setText(item.optString("key"));
                selectedModel = item.optString("model", Store.DEFAULT_FREE_MODELS[0]);
                selectedModelTv.setText(selectedModel);
                btnSaveKeyTv.setText("আপডেট করুন");
                apiNameEt.requestFocus();
            });
            row.addView(edit);
            ImageButton del = ui.plainIcon(R.drawable.i_trash, ui.ERRORC, 38);
            del.setOnClickListener(v -> confirmModal("API Key মুছবেন?", "\"" + item.optString("name") + "\" মুছে যাবে।", "মুছুন", ok -> {
                if (!ok) return;
                store.deleteApiKeyById(id);
                if (editingApiKeyId.equals(id)) resetApiForm();
                renderApiKeysList(); refreshApiStatus();
                showToast("মুছে ফেলা হয়েছে", "info");
            }));
            row.addView(del);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = ui.dp(8); row.setLayoutParams(rlp);
            apiKeysListLayout.addView(row);
        }
    }

    // ---------- app shell ----------
    View buildApp() {
        // Overlay shell: content fills the whole area; header + bottom nav float transparently on top.
        FrameLayout shell = new FrameLayout(this);
        shell.setClipChildren(true);
        // header
        LinearLayout headerBar = new LinearLayout(this); headerBar.setOrientation(LinearLayout.HORIZONTAL); headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackground(ui.roundStroke(ui.GLASS, 29, ui.BORDER)); // fully rounded pill (58dp height / 2)
        headerBar.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        ui.roundOutline(headerBar, 29);
        headerBar.setElevation(0); // no elevation shadow: avoids any square/rectangular halo around the pill
        modePill = buildModePill();
        LinearLayout.LayoutParams mplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40));
        modePill.setLayoutParams(mplp);
        headerBar.addView(modePill);
        View spacer = new View(this); spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f)); headerBar.addView(spacer);
        ImageButton themeBtn = ui.roundTool(R.drawable.i_sun, ui.dark ? 0xFFFBBF24 : 0xFFD97706, 38);
        themeBtn.setContentDescription("থিম");
        themeBtn.setOnClickListener(v -> {
            String next = "dark".equals(store.getSettings().optString("theme")) ? "light" : "dark";
            store.saveSettings(store.patch("theme", next));
            rebuildInPlace();
        });
        headerBar.addView(themeBtn);
        FrameLayout bellWrap = new FrameLayout(this);
        bellWrap.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        ImageButton bellBtn = ui.roundTool(R.drawable.i_bell, ui.dark ? 0xFFCBD5E1 : 0xFF475569, 38);
        bellBtn.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(38), ui.dp(38), Gravity.CENTER));
        bellBtn.setContentDescription("নোটিফিকেশন");
        bellBtn.setOnClickListener(v -> openNotificationsSheet());
        bellWrap.addView(bellBtn);
        notifDot = new View(this); notifDot.setBackground(ui.ovalStroke(0xFFEF4444, ui.dark ? 0xFF2A2A2A : 0xFFFFFFFF)); notifDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams ndp = new FrameLayout.LayoutParams(ui.dp(7), ui.dp(7), Gravity.TOP | Gravity.END);
        ndp.topMargin = ui.dp(6); ndp.rightMargin = ui.dp(7); notifDot.setLayoutParams(ndp);
        bellWrap.addView(notifDot);
        LinearLayout.LayoutParams bwl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bwl.leftMargin = ui.dp(6); bellWrap.setLayoutParams(bwl);
        headerBar.addView(bellWrap);
        FrameLayout avatarBox = new FrameLayout(this);
        avatarBox.setBackground(ui.ovalStroke(ui.BG, ui.PRIMARY));
        ImageView avatarImg = new ImageView(this);
        avatarImg.setImageResource(R.drawable.avatar_face);
        avatarImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatarImg.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(36), ui.dp(36), Gravity.CENTER));
        avatarBox.addView(avatarImg);
        avatarBox.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout.LayoutParams avlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        avlp.leftMargin = ui.dp(6); avatarBox.setLayoutParams(avlp);
        avatarBox.setClickable(true); avatarBox.setContentDescription("প্রোফাইল");
        avatarView = avatarImg;
        avatarBox.setOnClickListener(v -> openProfileSheet());
        headerBar.addView(avatarBox);
        headerWrap = new LinearLayout(this); headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setBackground(null); // fully transparent outer container — only the pill has a background
        headerWrap.setElevation(0);
        headerWrap.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setEmpty(); }
        });
        headerWrap.addView(headerBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(58)));

        FrameLayout mainHost = new FrameLayout(this);
        mainHost.setClipChildren(true); // clips ScrollViews to the full shell; pills overlay on top
        shell.addView(mainHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        voiceV = buildVoice();
        toolsV = buildTools();
        historyV = buildHistory();
        settingsV = buildSettings();
        mainHost.addView(voiceV); mainHost.addView(toolsV); mainHost.addView(historyV); mainHost.addView(settingsV);

        bottomNav = buildBottomNav();
        FrameLayout.LayoutParams bnlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(68), Gravity.BOTTOM);
        bnlp.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(10));
        shell.addView(bottomNav, bnlp);

        // Header pill last => drawn on top; its outer container stays fully transparent.
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hlp.setMargins(ui.dp(12), ui.dp(10), ui.dp(12), 0);
        shell.addView(headerWrap, hlp);
        appV = shell;
        return shell;
    }
    View buildModePill() {
        LinearLayout pill = new LinearLayout(this); pill.setOrientation(LinearLayout.HORIZONTAL); pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(ui.dp(13), 0, ui.dp(13), 0);
        pill.setClickable(true); pill.setContentDescription("Live Mode ও AI Mode বদলান");
        View dot = new View(this); dot.setBackground(ui.oval(0xFF10B981));
        dot.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(7), ui.dp(7)));
        dot.setTag("dot"); pill.addView(dot);
        modePillIcon = ui.iconView(R.drawable.i_mic, ui.PRIMARY, 16);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(modePillIcon.getLayoutParams());
        ilp.leftMargin = ui.dp(6); modePillIcon.setLayoutParams(ilp);
        pill.addView(modePillIcon);
        modePillText = ui.txt("Live Mode", 13, ui.PRIMARY, ui.fBold);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = ui.dp(6); modePillText.setLayoutParams(tlp);
        pill.addView(modePillText);
        pill.setOnClickListener(v -> toggleCaptureMode());
        pill.setTag(dot);
        return pill;
    }
    LinearLayout buildBottomNav() {
        LinearLayout nav = new LinearLayout(this); nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackground(ui.roundStroke(ui.GLASS, 34, ui.BORDER)); // fully rounded floating pill (68dp height / 2)
        ui.roundOutline(nav, 34);
        nav.setElevation(0); // no elevation shadow: avoids any square/rectangular halo around the pill
        nav.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        String[] labels = {"Voice", "AI Tools", "History", "Settings"};
        int[] icons = {R.drawable.i_mic, R.drawable.i_sparkle, R.drawable.i_clock, R.drawable.i_sliders_v};
        String[] views = {"voice", "tools", "history", "settings"};
        for (int i = 0; i < 4; i++) {
            LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL); item.setGravity(Gravity.CENTER);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            item.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            item.setClickable(true);
            FrameLayout iconBg = new FrameLayout(this);
            iconBg.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(28)));
            ImageView iv = ui.iconView(icons[i], ui.MUTED, 22);
            iv.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
            iconBg.addView(iv);
            item.addView(iconBg);
            TextView lb = ui.txt(labels[i], 11, ui.MUTED, ui.fSemi);
            lb.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblp.topMargin = ui.dp(4);
            item.addView(lb, lblp);
            final String view = views[i];
            item.setOnClickListener(v -> showView(view));
            navIcons[i] = iv; navLabels[i] = lb; navIconBg[i] = iconBg; navItems[i] = item;
            nav.addView(item);
        }
        return nav;
    }

    // ---------- voice ----------
    View buildVoice() {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(ui.dp(12), ui.dp(76), ui.dp(12), 0); // clear the floating header pill (58dp + margins)
        modeRow = new LinearLayout(this); modeRow.setOrientation(LinearLayout.HORIZONTAL); modeRow.setGravity(Gravity.CENTER_VERTICAL);
        uploadBtn = squareBtn(R.drawable.i_upload, ui.dark ? 0xFF93C5FD : 0xFF4F46E5);
        uploadBtn.setContentDescription("অডিও আপলোড");
        uploadBtn.setOnClickListener(v -> pickAudio());
        modeRow.addView(uploadBtn);
        modeSeg = new Ui.Segmented(ui);
        modeSeg.addButton(modeLabel("original")); modeSeg.addButton(modeLabel("professional")); modeSeg.addButton(modeLabel("grammar"));
        modeSeg.setClickListener(idx -> {
            if (segSilent) return;
            onModeSegment(idx);
        });
        LinearLayout.LayoutParams seglp = new LinearLayout.LayoutParams(0, ui.dp(42), 1f);
        seglp.setMargins(ui.dp(8), 0, ui.dp(8), 0);
        modeSeg.setLayoutParams(seglp);
        modeRow.addView(modeSeg);
        muteBtn = squareBtn(R.drawable.i_volume, ui.dark ? 0xFF93C5FD : 0xFF4F46E5);
        muteBtn.setContentDescription("সাউন্ড");
        muteBtn.setOnClickListener(v -> onSoundBtnClick());
        modeRow.addView(muteBtn);
        col.addView(modeRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        micStage = new LinearLayout(this); micStage.setOrientation(LinearLayout.VERTICAL); micStage.setGravity(Gravity.CENTER_HORIZONTAL);
        micStage.setClipChildren(false);
        micStage.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setEmpty(); }
        });
        micStage.setTranslationZ(ui.dp(12)); // stage (incl. overflowing waves) draws above editor/mode sections
        micStage.setPadding(0, ui.dp(16), 0, ui.dp(12));
        micHalo = new FrameLayout(this);
        micHalo.setClipChildren(false);
        micHalo.setClipToOutline(false);
        micHalo.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setEmpty(); }
        });
        micHalo.setTranslationZ(ui.dp(12)); // waves draw above neighbouring sections instead of being cut by them
        micHalo.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(192), ui.dp(192))); // frame >= max wave diameter (100dp x 1.9): waves can never hit the frame edge
        haloSoft = new View(this);
        haloSoft.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(120), ui.dp(120), Gravity.CENTER));
        micHalo.addView(haloSoft);
        haloRing2 = new View(this);
        haloRing2.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(120), ui.dp(120), Gravity.CENTER));
        micHalo.addView(haloRing2);
        haloRing1 = new View(this);
        haloRing1.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(102), ui.dp(102), Gravity.CENTER));
        micHalo.addView(haloRing1);
        haloWave1 = new View(this); haloWave1.setBackground(ui.oval(0xFFE5484D)); haloWave1.setVisibility(View.GONE);
        haloWave1.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(100), ui.dp(100), Gravity.CENTER));
        micHalo.addView(haloWave1);
        haloWave2 = new View(this); haloWave2.setBackground(ui.oval(0xFFE5484D)); haloWave2.setVisibility(View.GONE);
        haloWave2.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(100), ui.dp(100), Gravity.CENTER));
        micHalo.addView(haloWave2);
        processingRing = new Ui.ProcessingRing(ui);
        processingRing.setVisibility(View.GONE);
        processingRing.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(124), ui.dp(124), Gravity.CENTER));
        micHalo.addView(processingRing);
        micBtn = new ImageButton(this);
        micBtn.setImageResource(R.drawable.i_mic);
        micBtn.setColorFilter(0xFFFFFFFF);
        micBtn.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);
        micBtn.setBackground(ui.oval(0xFF4F46E5));
        micBtn.setPadding(ui.dp(32), ui.dp(32), ui.dp(32), ui.dp(32));
        micBtn.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(100), ui.dp(100), Gravity.CENTER));
        micBtn.setContentDescription("মাইক");
        micBtn.setOnClickListener(v -> handleMicToggle());
        micHalo.addView(micBtn);
        micStage.addView(micHalo);
        micHint = ui.txt("লাইভ ভয়েস টু টেক্সট", 13, ui.TEXT, ui.fBold);
        micHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mhl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhl.topMargin = ui.dp(12); micHint.setLayoutParams(mhl);
        micStage.addView(micHint);
        timerBadge = new LinearLayout(this); timerBadge.setOrientation(LinearLayout.HORIZONTAL); timerBadge.setGravity(Gravity.CENTER_VERTICAL);
        timerBadge.setBackground(ui.round(0xFFFEE2E2, 999)); timerBadge.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        View tdot = new View(this); tdot.setBackground(ui.oval(0xFFEF4444));
        tdot.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(7), ui.dp(7)));
        timerBadge.addView(tdot);
        timerText = ui.txt("00:00", 12, ui.ERRORC, ui.fBold);
        LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttlp.leftMargin = ui.dp(6); timerText.setLayoutParams(ttlp); timerBadge.addView(timerText);
        timerBadge.setVisibility(View.GONE); // hidden in final CSS (#voiceTimerBadge)
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbl.topMargin = ui.dp(6); timerBadge.setLayoutParams(tbl);
        micStage.addView(timerBadge);
        waveformBox = new LinearLayout(this); waveformBox.setOrientation(LinearLayout.HORIZONTAL); waveformBox.setGravity(Gravity.CENTER);
        waveformBox.setClipChildren(false);
        waveformBox.setVisibility(View.GONE);
        for (int i = 0; i < 16; i++) {
            View bar = new View(this);
            GradientDrawable barBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF60A5FA, 0xFF2563EB});
            barBg.setCornerRadius(ui.dp(2));
            bar.setBackground(barBg);
            bar.setAlpha(0.5f);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Math.max(1, (int) (3.5f * getResources().getDisplayMetrics().density)), ui.dp(6));
            bl.setMargins(ui.dp(2), 0, ui.dp(2), 0);
            bar.setLayoutParams(bl);
            waveformBox.addView(bar);
        }
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36));
        wlp.topMargin = ui.dp(10); waveformBox.setLayoutParams(wlp);
        micStage.addView(waveformBox);
        LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        col.addView(micStage, mslp);

        // editor panel
        editorPanel = ui.card();
        editorPanel.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        int editorH = Math.max(ui.dp(180), Math.min(ui.dp(260), (int) (getResources().getDisplayMetrics().heightPixels * 0.30f)));
        LinearLayout.LayoutParams eplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, editorH);
        eplp.bottomMargin = ui.dp(6);
        editorPanel.setLayoutParams(eplp);
        LinearLayout toolsRow = new LinearLayout(this); toolsRow.setOrientation(LinearLayout.HORIZONTAL); toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        langSeg = new Ui.Segmented(ui);
        langSeg.addButton("BN"); langSeg.addButton("EN");
        if (!ui.dark) { langSeg.setThumbColor(ui.SURFACE); langSeg.setActiveTextColor(ui.PRIMARY); }
        else { langSeg.setThumbColor(0xFF4F46E5); langSeg.setActiveTextColor(0xFFF5F5F5); }
        for (int li = 0; li < langSeg.buttons.size(); li++) {
            langSeg.buttonAt(li).setTextSize(12);
            langSeg.buttonAt(li).setTypeface(ui.fBold);
        }
        langSeg.setClickListener(idx -> { if (!segSilent) onLangSlot(idx + 1); });
        langSeg.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(96), ui.dp(38)));
        toolsRow.addView(langSeg);
        View sp = new View(this); sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f)); toolsRow.addView(sp);
        FrameLayout waveWrap = new FrameLayout(this);
        waveWrap.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        ImageButton waveBtn = ui.plainIcon(R.drawable.i_wave, ui.MUTED, 32);
        waveBtn.setContentDescription("সাম্প্রতিক ভয়েস");
        waveBtn.setOnClickListener(v -> openVoiceLogsPopup());
        waveWrap.addView(waveBtn);
        waveDot = new View(this); waveDot.setBackground(ui.oval(ui.PRIMARY)); waveDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams wdp = new FrameLayout.LayoutParams(ui.dp(6), ui.dp(6), Gravity.TOP | Gravity.END);
        wdp.topMargin = ui.dp(5); wdp.rightMargin = ui.dp(5); waveDot.setLayoutParams(wdp);
        waveWrap.addView(waveDot);
        toolsRow.addView(waveWrap);
        ImageButton editBtn = ui.plainIcon(R.drawable.i_edit, ui.MUTED, 32);
        editBtn.setContentDescription("এডিট");
        editBtn.setOnClickListener(v -> { transcriptEt.requestFocus(); transcriptEt.setSelection(transcriptEt.getText().length()); });
        toolsRow.addView(editBtn);
        ImageButton clearBtn = ui.plainIcon(R.drawable.i_trash, ui.MUTED, 32);
        clearBtn.setContentDescription("মুছুন");
        clearBtn.setOnClickListener(v -> instantClearEditor());
        toolsRow.addView(clearBtn);
        ImageButton copyBtn = ui.plainIcon(R.drawable.i_copy, ui.MUTED, 32);
        copyBtn.setContentDescription("কপি");
        copyBtn.setOnClickListener(v -> copyToClipboard(transcriptEt.getText().toString()));
        toolsRow.addView(copyBtn);
        editorPanel.addView(toolsRow);

        aiLoadingBox = new AiLoadingBox();
        aiLoadingText = aiLoadingBox.textView;
        LinearLayout.LayoutParams alb = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alb.topMargin = ui.dp(8); aiLoadingBox.setLayoutParams(alb);
        editorPanel.addView(aiLoadingBox);

        transcriptEt = ui.area("বলুন বা লিখুন...", 3, 0);
        transcriptEt.setBackground(null);
        transcriptEt.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        LinearLayout.LayoutParams telp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        telp.topMargin = ui.dp(4); transcriptEt.setLayoutParams(telp);
        transcriptEt.setContentDescription("টেক্সট বক্স");
        transcriptEt.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) {
                if (programmaticText) return;
                cancelTextReveal();
                String val = e.toString();
                displayedText = val;
                finalTranscript = val; interimTranscript = "";
                if (!showingAiResult) lastOriginal = val;
                else if (val.trim().isEmpty()) { showingAiResult = false; lastOriginal = ""; updateVoiceAiStatus("Original"); }
                updateCount(val, transcriptCountTv);
                saveDraft();
            }
        });
        transcriptEt.setOnFocusChangeListener((v, hasFocus) -> {
            // Hide AI button + bottom nav as soon as typing starts (kb-open); IME-hide signals restore them.
            setKeyboardOpen(hasFocus && "voice".equals(currentView));
        });
        editorPanel.addView(transcriptEt);
        interimTv = ui.txt("", 12, ui.PRIMARY, ui.fReg);
        interimTv.setTypeface(ui.fReg, android.graphics.Typeface.ITALIC);
        interimTv.setLineSpacing(0, 1.3f);
        interimTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams ilp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp2.topMargin = ui.dp(4); interimTv.setLayoutParams(ilp2);
        editorPanel.addView(interimTv);
        View footDiv = new View(this); footDiv.setBackgroundColor(ui.BORDER_LIGHT);
        LinearLayout.LayoutParams fdLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
        fdLp.topMargin = ui.dp(6); footDiv.setLayoutParams(fdLp);
        editorPanel.addView(footDiv);
        LinearLayout footer = new LinearLayout(this); footer.setOrientation(LinearLayout.HORIZONTAL);
        transcriptCountTv = ui.txt("0 শব্দ • 0 অক্ষর", 12, ui.MUTED, ui.fMed);
        transcriptCountTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(transcriptCountTv);
        voiceAiStatusTv = ui.txt("Original", 12, ui.PRIMARY, ui.fSemi);
        footer.addView(voiceAiStatusTv);
        LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp2.topMargin = ui.dp(6); footer.setLayoutParams(flp2);
        editorPanel.addView(footer);
        col.addView(editorPanel);

        voiceBottomAction = new LinearLayout(this); voiceBottomAction.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vbalp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vbalp.setMargins(0, ui.dp(4), 0, ui.dp(86)); // clear the floating bottom pill (68dp + margins)
        voiceBottomAction.setLayoutParams(vbalp);
        LinearLayout aiBtn = new LinearLayout(this); aiBtn.setOrientation(LinearLayout.HORIZONTAL); aiBtn.setGravity(Gravity.CENTER);
        GradientDrawable aiBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF4F46E5, 0xFF7C3AED, 0xFF9333EA});
        aiBg.setCornerRadius(ui.dp(16));
        aiBtn.setBackground(aiBg); aiBtn.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        LinearLayout.LayoutParams aiLp = new LinearLayout.LayoutParams(0, ui.dp(48), 1f);
        aiLp.rightMargin = ui.dp(4);
        aiBtn.setLayoutParams(aiLp);
        aiBtn.addView(ui.iconView(R.drawable.i_sparkle_s, 0xFFFFFFFF, 18));
        TextView aiBtnTxt = ui.txt("AI রূপান্তর", 14.5f, 0xFFFFFFFF, ui.fBold);
        LinearLayout.LayoutParams abtlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abtlp.leftMargin = ui.dp(9); aiBtnTxt.setLayoutParams(abtlp); aiBtn.addView(aiBtnTxt);
        aiBtn.setClickable(true);
        aiBtn.setTag("aiProcessBtn");
        aiBtn.setOnClickListener(v -> openAiSheet());
        ui.pressScale(aiBtn);
        voiceBottomAction.addView(aiBtn);

        LinearLayout floatingBtn = new LinearLayout(this); floatingBtn.setOrientation(LinearLayout.HORIZONTAL); floatingBtn.setGravity(Gravity.CENTER);
        floatingBtn.setBackground(ui.roundStroke(ui.GLASS, 16, ui.BORDER));
        floatingBtn.setElevation(ui.dp(2));
        LinearLayout.LayoutParams floatLp = new LinearLayout.LayoutParams(0, ui.dp(48), 1f);
        floatLp.leftMargin = ui.dp(4);
        floatingBtn.setLayoutParams(floatLp);
        floatingBtn.addView(ui.iconView(R.drawable.i_mic, ui.PRIMARY, 18));
        TextView floatTxt = ui.txt(FloatingService.isRunning ? "ফ্লোটিং অফ করুন" : "ফ্লোটিং চালু করুন", 14, ui.TEXT, ui.fBold);
        floatingButtonLabel = floatTxt;
        floatTxt.setTag("floating-button-label");
        LinearLayout.LayoutParams ftlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ftlp.leftMargin = ui.dp(8); floatTxt.setLayoutParams(ftlp); floatingBtn.addView(floatTxt);
        floatingBtn.setClickable(true); floatingBtn.setFocusable(true);
        floatingBtn.setContentDescription("ফ্লোটিং চালু করুন");
        floatingBtn.setOnClickListener(v -> toggleFloatingService());
        ui.pressScale(floatingBtn);
        voiceBottomAction.addView(floatingBtn);
        col.addView(voiceBottomAction);
        voiceV = col;
        return col;
    }
    ImageButton squareBtn(int icon, int tint) {
        ImageButton b = ui.plainIcon(icon, tint, 42);
        b.setBackground(ui.roundStroke(ui.SURFACE, 14, ui.BORDER));
        b.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        return b;
    }
    boolean imeControllerRegistered = false;
    boolean globalFocusRegistered = false;
    void registerGlobalFocusListener() {
        if (globalFocusRegistered) return;
        globalFocusRegistered = true;
        try {
            getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
                if (newF instanceof EditText) setKeyboardOpen(true);
                else if (!(newF instanceof android.widget.Spinner)) setKeyboardOpen(false);
            });
        } catch (Exception ignored) {}
    }
    void registerImeControllerListener() {
        if (imeControllerRegistered || android.os.Build.VERSION.SDK_INT < 30) return;
        try {
            getWindow().getInsetsController().addOnControllableInsetsChangedListener((controller, typesMask) -> {
                if ((typesMask & android.view.WindowInsets.Type.ime()) != 0) {
                    main.postDelayed(() -> {
                        try {
                            android.view.WindowInsets wi = getWindow().getDecorView().getRootWindowInsets();
                            if (wi == null || wi.getInsets(android.view.WindowInsets.Type.ime()).bottom == 0) setKeyboardOpen(false);
                        } catch (Exception ignored) { setKeyboardOpen(false); }
                    }, 60);
                }
            });
            imeControllerRegistered = true;
        } catch (Exception ignored) {}
    }
    void dismissKeyboardAndRestore() {
        if (transcriptEt != null) transcriptEt.clearFocus();
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignored) {}
        setKeyboardOpen(false);
    }
    void setKeyboardOpen(boolean open) {
        // NOTE: editor keeps its fixed clamp height — it must NOT jump/enlarge on tap.
        // Only the bottom nav + AI button hide while the IME is actually up (web kb-open, minus the resize).
        if (kbOpenVoice == open) return;
        kbOpenVoice = open;
        if (voiceBottomAction != null) voiceBottomAction.setVisibility(open ? View.GONE : View.VISIBLE);
        if (bottomNav != null) bottomNav.setVisibility(open ? View.GONE : View.VISIBLE);
    }

    // ---------- tools ----------
    static final Object[][] TOOLS = {
        {"professional", "Refine", "গুছানো লেখা", R.drawable.i_sparkle_s},
        {"prompt", "Prompt Maker", "AI প্রম্পট", R.drawable.i_prompt},
        {"grammar", "Learner", "ব্যাকরণ ঠিক", R.drawable.i_checkfile},
        {"organize", "Organize", "পরিষ্কার প্যারা", R.drawable.i_lines},
        {"translate-bn", "বাংলা", "বাংলা অনুবাদ", R.drawable.i_lang},
        {"translate-en", "English", "ইংরেজি অনুবাদ", R.drawable.i_globe_s},
        {"casual", "Casual", "সহজ টোন", R.drawable.i_smile},
        {"shorten", "Shorten", "সংক্ষিপ্ত", R.drawable.i_minus},
        {"expand", "Expand", "বিস্তারিত", R.drawable.i_plus},
        {"summarize", "Summarize", "সারসংক্ষেপ", R.drawable.i_file},
    };
    View buildTools() {
        LinearLayout col = vcol(16);
        col.setPadding(ui.dp(16), ui.dp(76), ui.dp(16), ui.dp(88)); // clear floating header (top) and bottom pill (bottom)
        col.addView(ui.txt("AI টুলস", 22, ui.TEXT, ui.fBold));
        LinearLayout srcPill = new LinearLayout(this); srcPill.setOrientation(LinearLayout.HORIZONTAL); srcPill.setGravity(Gravity.CENTER_VERTICAL);
        srcPill.setBackground(ui.roundStroke(ui.PRIMARY_SOFT, 11, 0xFFBFDBFE));
        srcPill.setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7));
        srcPill.addView(ui.iconView(R.drawable.i_file, ui.PRIMARY, 15));
        toolsSourceInfo = ui.txt("হোম টেক্সট (0 শব্দ)", 12.5f, ui.PRIMARY, ui.fBold);
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.leftMargin = ui.dp(7); toolsSourceInfo.setLayoutParams(tslp);
        srcPill.addView(toolsSourceInfo);
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        splp.topMargin = ui.dp(10); splp.bottomMargin = ui.dp(12); srcPill.setLayoutParams(splp);
        col.addView(srcPill);
        toolsGridBox = new LinearLayout(this); toolsGridBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < TOOLS.length; i += 2) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + 2, TOOLS.length); j++) {
                final String mode = (String) TOOLS[j][0];
                LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.HORIZONTAL); card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(ui.roundStroke(ui.SURFACE, 15, ui.BORDER));
                card.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j == i) clp.rightMargin = ui.dp(9); else clp.leftMargin = ui.dp(0);
                card.setLayoutParams(clp);
                FrameLayout ico = new FrameLayout(this);
                ico.setBackground(ui.round(ui.PRIMARY_SOFT, 12));
                ico.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
                ImageView iv = ui.iconView((Integer) TOOLS[j][3], ui.PRIMARY, 19);
                iv.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(19), ui.dp(19), Gravity.CENTER));
                ico.addView(iv);
                card.addView(ico);
                LinearLayout txts = new LinearLayout(this); txts.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tlp.leftMargin = ui.dp(10); txts.setLayoutParams(tlp);
                txts.addView(ui.txt(modeLabel(mode), 13.5f, ui.TEXT, ui.fBold));
                txts.addView(ui.txt((String) TOOLS[j][2], 11.5f, ui.MUTED, ui.fReg));
                card.addView(txts);
                card.setClickable(true);
                ui.pressScale(card);
                card.setOnClickListener(v -> handleToolRun(mode, ""));
                row.addView(card);
            }
            if (row.getChildCount() == 1) {
                View sp = new View(this);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                row.addView(sp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = ui.dp(9); row.setLayoutParams(rlp);
            toolsGridBox.addView(row);
        }
        col.addView(toolsGridBox);
        LinearLayout resultCard = ui.card();
        LinearLayout.LayoutParams rclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rclp.topMargin = ui.dp(4); rclp.bottomMargin = ui.dp(12); resultCard.setLayoutParams(rclp);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headTxt = new LinearLayout(this); headTxt.setOrientation(LinearLayout.VERTICAL);
        headTxt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        headTxt.addView(ui.txt("ফলাফল", 16, ui.TEXT, ui.fBold));
        toolsResultLabel = ui.txt("মোড সিলেক্ট করুন", 12, ui.MUTED, ui.fReg);
        headTxt.addView(toolsResultLabel);
        head.addView(headTxt);
        ImageButton tCopy = ui.plainIcon(R.drawable.i_copy, ui.MUTED, 38);
        tCopy.setContentDescription("কপি");
        tCopy.setOnClickListener(v -> copyToClipboard(toolsOutputEt.getText().toString()));
        head.addView(tCopy);
        ImageButton tShare = ui.plainIcon(R.drawable.i_share, ui.MUTED, 38);
        tShare.setContentDescription("শেয়ার");
        tShare.setOnClickListener(v -> shareText(toolsOutputEt.getText().toString()));
        head.addView(tShare);
        resultCard.addView(head);
        toolsLoadingBox = new AiLoadingBox();
        LinearLayout.LayoutParams tlb = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlb.topMargin = ui.dp(8); toolsLoadingBox.setLayoutParams(tlb);
        resultCard.addView(toolsLoadingBox);
        toolsOutputEt = ui.area("ফলাফল...", 5, 150);
        toolsOutputEt.setBackground(ui.roundStroke(ui.SURFACE2, 13, ui.BORDER, 1.5f));
        LinearLayout.LayoutParams tolp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tolp.topMargin = ui.dp(10); toolsOutputEt.setLayoutParams(tolp);
        toolsOutputEt.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { updateCount(e.toString(), toolsCountTv); }
        });
        resultCard.addView(toolsOutputEt);
        LinearLayout meta = new LinearLayout(this); meta.setOrientation(LinearLayout.HORIZONTAL); meta.setGravity(Gravity.CENTER_VERTICAL);
        toolsCountTv = ui.txt("0 শব্দ • 0 অক্ষর", 12, ui.MUTED, ui.fMed);
        toolsCountTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        meta.addView(toolsCountTv);
        TextView sendHome = ui.txt("হোমে পাঠান", 13, ui.PRIMARY, ui.fBold);
        sendHome.setClickable(true); sendHome.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        sendHome.setOnClickListener(v -> {
            String t = toolsOutputEt.getText().toString().trim();
            if (t.isEmpty()) { showToast("ফলাফল নেই", "error"); return; }
            lastOriginal = getActiveText().isEmpty() ? t : getActiveText();
            lastOutput = t; outputCompat = t; showingAiResult = true;
            setEditorText(t); processModeCompat = processModeCompat;
            updateCount(t, transcriptCountTv); updateVoiceAiStatus("✨ AI Tools");
            showView("voice");
        });
        meta.addView(sendHome);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = ui.dp(8); meta.setLayoutParams(mlp);
        resultCard.addView(meta);
        col.addView(resultCard);

        LinearLayout customCard = ui.card();
        customCard.addView(ui.txt("কাস্টম নির্দেশনা", 16, ui.TEXT, ui.fBold));
        toolsCustomEt = ui.area("নির্দেশনা লিখুন...", 2, 76);
        toolsCustomEt.setBackground(ui.roundStroke(ui.FIELD, 14, ui.BORDER));
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tclp.topMargin = ui.dp(8); toolsCustomEt.setLayoutParams(tclp);
        customCard.addView(toolsCustomEt);
        TextView runBtn = ui.primaryBtn("চালান");
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(ui.dp(110), ViewGroup.LayoutParams.WRAP_CONTENT);
        rblp.topMargin = ui.dp(10); runBtn.setLayoutParams(rblp);
        runBtn.setOnClickListener(v -> handleToolRun("custom", toolsCustomEt.getText().toString()));
        customCard.addView(runBtn);
        col.addView(customCard);
        toolsV = scrollHost(col);
        return toolsV;
    }

    // ---------- history ----------
    View buildHistory() {
        LinearLayout col = vcol(16);
        col.setPadding(ui.dp(16), ui.dp(76), ui.dp(16), ui.dp(88));
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.txt("হিস্টোরি", 22, ui.TEXT, ui.fBold);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);
        TextView clearBtn = ui.dangerPill("সব মুছুন");
        clearBtn.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        clearBtn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)));
        clearBtn.setOnClickListener(v -> clearAllHistory());
        head.addView(clearBtn);
        col.addView(head);
        LinearLayout searchCard = ui.card();
        searchCard.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = ui.dp(12); sclp.bottomMargin = ui.dp(12); searchCard.setLayoutParams(sclp);
        LinearLayout searchRow = new LinearLayout(this); searchRow.setOrientation(LinearLayout.HORIZONTAL); searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setBackground(ui.roundStroke(ui.FIELD, 12, ui.BORDER));
        searchRow.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        searchRow.addView(ui.iconView(R.drawable.i_search, ui.MUTED, 18));
        historySearchEt = ui.input("খুঁজুন...", android.text.InputType.TYPE_CLASS_TEXT);
        historySearchEt.setBackground(ui.round(0, 0));
        historySearchEt.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(42), 1f));
        historySearchEt.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { historySearch = e.toString(); renderHistory(); }
        });
        searchRow.addView(historySearchEt);
        searchCard.addView(searchRow);
        LinearLayout filterRow = new LinearLayout(this); filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterAllBtn = chip("সব (0)", true);
        filterFavBtn = chip("Favorites (0)", false);
        filterAllBtn.setOnClickListener(v -> { historyFilter = "all"; styleChips(); renderHistory(); });
        filterFavBtn.setOnClickListener(v -> { historyFilter = "favorites"; styleChips(); renderHistory(); });
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frlp.topMargin = ui.dp(10); filterRow.setLayoutParams(frlp);
        filterRow.addView(filterAllBtn); 
        LinearLayout.LayoutParams f2 = new LinearLayout.LayoutParams(filterFavBtn.getLayoutParams()); f2.leftMargin = ui.dp(8); filterFavBtn.setLayoutParams(f2);
        filterRow.addView(filterFavBtn);
        searchCard.addView(filterRow);
        col.addView(searchCard);
        histListBox = new LinearLayout(this); histListBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(histListBox);
        histEmptyBox = new LinearLayout(this); histEmptyBox.setOrientation(LinearLayout.VERTICAL); histEmptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        histEmptyBox.setBackground(ui.roundStroke(ui.SURFACE, 20, ui.BORDER));
        histEmptyBox.setPadding(ui.dp(20), ui.dp(32), ui.dp(20), ui.dp(32));
        histEmptyBox.setVisibility(View.GONE);
        FrameLayout eico = new FrameLayout(this);
        eico.setBackground(ui.round(ui.PRIMARY_SOFT, 18));
        eico.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(60), ui.dp(60)));
        ImageView eiv = ui.iconView(R.drawable.i_history, ui.PRIMARY, 26);
        eiv.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(26), ui.dp(26), Gravity.CENTER));
        eico.addView(eiv);
        histEmptyBox.addView(eico);
        histEmptyTitle = ui.txt("হিস্টোরি খালি", 16, ui.TEXT, ui.fBold);
        histEmptyTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams het = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        het.topMargin = ui.dp(12); histEmptyTitle.setLayoutParams(het); histEmptyBox.addView(histEmptyTitle);
        histEmptyDesc = ui.txt("সেভ করা লেখা এখানে থাকবে", 13, ui.MUTED, ui.fReg);
        histEmptyDesc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hed = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hed.topMargin = ui.dp(4); histEmptyDesc.setLayoutParams(hed); histEmptyBox.addView(histEmptyDesc);
        col.addView(histEmptyBox);
        historyV = scrollHost(col);
        historyScroll = (ScrollView) historyV;
        historyScroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
            if (histRendered >= histFiltered.size()) return;
            View child = historyScroll.getChildAt(0);
            if (child == null) return;
            if (sy + historyScroll.getHeight() >= child.getHeight() - ui.dp(400)) renderHistChunk();
        });
        return historyV;
    }
    TextView chip(String s, boolean active) {
        TextView t = ui.txt(s, 12.5f, active ? ui.PRIMARY : ui.MUTED, ui.fBold);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ui.roundStroke(active ? ui.PRIMARY_SOFT : ui.SURFACE2, 999, active ? ui.PRIMARY : ui.BORDER));
        t.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        t.setClickable(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }
    void styleChips() {
        boolean fav = "favorites".equals(historyFilter);
        filterAllBtn.setBackground(ui.roundStroke(fav ? ui.SURFACE2 : ui.PRIMARY_SOFT, 999, fav ? ui.BORDER : ui.PRIMARY));
        filterAllBtn.setTextColor(fav ? ui.MUTED : ui.PRIMARY);
        filterFavBtn.setBackground(ui.roundStroke(fav ? ui.PRIMARY_SOFT : ui.SURFACE2, 999, fav ? ui.PRIMARY : ui.BORDER));
        filterFavBtn.setTextColor(fav ? ui.PRIMARY : ui.MUTED);
    }
    String modeLabel(String mode) {
        if (mode == null) return "AI";
        String fallback;
        switch (mode) {
            case "original": fallback = "Original"; break;
            case "grammar": fallback = "Learner"; break;
            case "organize": fallback = "Organize"; break;
            case "professional": fallback = "Refine"; break;
            case "prompt": fallback = "Prompt Maker"; break;
            case "casual": fallback = "Casual"; break;
            case "translate": fallback = "Translate"; break;
            case "translate-en": fallback = "English"; break;
            case "translate-bn": fallback = "বাংলা"; break;
            case "shorten": fallback = "Shorten"; break;
            case "expand": fallback = "Expand"; break;
            case "summarize": fallback = "Summarize"; break;
            case "custom": fallback = "Custom"; break;
            case "audio": return "Audio";
            case "live": return "Live";
            default: return mode.isEmpty() ? "AI" : mode;
        }
        return store == null ? fallback : store.getModeName(mode, fallback);
    }
    static String formatDateBn(long ts) {
        try {
            String[] months = {"জানু", "ফেব্রু", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্ট", "অক্টো", "নভে", "ডিসে"};
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTimeInMillis(ts);
            int h24 = cal.get(java.util.Calendar.HOUR_OF_DAY);
            int h12 = h24 % 12; if (h12 == 0) h12 = 12;
            String ampm = h24 < 12 ? "AM" : "PM";
            String s = cal.get(java.util.Calendar.DAY_OF_MONTH) + " " + months[cal.get(java.util.Calendar.MONTH)]
                + ", " + h12 + ":" + String.format(Locale.US, "%02d", cal.get(java.util.Calendar.MINUTE)) + " " + ampm;
            return toBnDigits(s);
        } catch (Exception e) { return ""; }
    }
    static String toBnDigits(String s) {
        String[] bn = {"০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"};
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) sb.append(c >= '0' && c <= '9' ? bn[c - '0'] : c);
        return sb.toString();
    }
    void loadHistory() {
        store.trimHistory(); // retention: newest 100 only, older deleted locally + Firebase
        historyItems = store.dbGetAll();
        renderHistory();
    }
    void renderHistory() {
        if (histListBox == null) return;
        List<JSONObject> all = historyItems;
        List<JSONObject> favs = new ArrayList<>();
        for (JSONObject i : all) if (i.optBoolean("favorite")) favs.add(i);
        filterAllBtn.setText("সব (" + all.size() + ")");
        filterFavBtn.setText("Favorites (" + favs.size() + ")");
        List<JSONObject> items = "favorites".equals(historyFilter) ? new ArrayList<>(favs) : new ArrayList<>(all);
        String q = historySearch == null ? "" : historySearch.trim().toLowerCase(Locale.ROOT);
        if (!q.isEmpty()) {
            List<JSONObject> f = new ArrayList<>();
            for (JSONObject i : items) {
                if (i.optString("output").toLowerCase(Locale.ROOT).contains(q)
                    || i.optString("original").toLowerCase(Locale.ROOT).contains(q)
                    || i.optString("mode").toLowerCase(Locale.ROOT).contains(q)) f.add(i);
            }
            items = f;
        }
        if (items.isEmpty()) {
            histEmptyTitle.setText("favorites".equals(historyFilter) ? "কোনো Favorite নেই" : "হিস্টোরি খালি");
            histEmptyDesc.setText("favorites".equals(historyFilter) ? "☆ আইকনে ট্যাপ করে যোগ করুন" : "সেভ করা লেখা এখানে থাকবে");
        }
        histEmptyBox.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        histListBox.removeAllViews();
        histFiltered = items;
        histRendered = 0;
        renderHistChunk();
    }
    /** Render history in chunks of 30 (opening the tab must not build hundreds of cards at once). */
    void renderHistChunk() {
        if (histListBox == null) return;
        int to = Math.min(histFiltered.size(), histRendered + 15);
        for (int i = histRendered; i < to; i++) histListBox.addView(historyCard(histFiltered.get(i)));
        histRendered = to;
    }
    View historyCard(final JSONObject item) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.roundStroke(ui.SURFACE, 17, ui.BORDER));
        card.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = ui.dp(8); card.setLayoutParams(clp);
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView modePill = pill(modeLabel(item.optString("mode")), ui.PRIMARY_SOFT, ui.PRIMARY, 11);
        top.addView(modePill);
        TextView date = ui.txt(formatDateBn(item.optLong("createdAt")), 11.5f, ui.MUTED, ui.fReg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dlp.leftMargin = ui.dp(8); date.setLayoutParams(dlp); top.addView(date);
        final boolean fav = item.optBoolean("favorite");
        TextView star = ui.txt(fav ? "★" : "☆", 20, fav ? ui.WARN : ui.MUTED, ui.fReg);
        star.setGravity(Gravity.CENTER);
        star.setBackground(ui.roundStroke(fav ? 0xFFFFFBEB : 0x00000000, 11, fav ? 0xFFFDE68A : 0x00000000));
        star.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        star.setClickable(true);
        star.setOnClickListener(v -> {
            try { item.put("favorite", !item.optBoolean("favorite")); } catch (Exception ignored) {}
            store.dbPut(item);
            loadHistory();
        });
        top.addView(star);
        card.addView(top);
        String out = item.optString("output");
        TextView body = ui.txt(out.isEmpty() ? "(খালি)" : out, 14, ui.TEXT, ui.fReg);
        body.setLineSpacing(0, 1.25f);
        body.setMaxLines(3); body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = ui.dp(4); body.setLayoutParams(blp);
        card.addView(body);
        final String original = item.optString("original");
        if (!original.isEmpty()) {
            View div = ui.dashedDivider();
            LinearLayout.LayoutParams dv = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(9));
            dv.topMargin = ui.dp(6); div.setLayoutParams(dv); card.addView(div);
            final TextView origBody = ui.txt(original, 12.5f, ui.MUTED, ui.fReg);
            origBody.setVisibility(View.GONE);
            LinearLayout.LayoutParams obl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            obl.topMargin = ui.dp(5); origBody.setLayoutParams(obl);
            TextView summary = ui.txt("Original", 12, ui.MUTED, ui.fSemi);
            summary.setClickable(true); summary.setPadding(0, ui.dp(4), 0, ui.dp(2));
            summary.setOnClickListener(v -> origBody.setVisibility(origBody.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
            card.addView(summary);
            card.addView(origBody);
        }
        LinearLayout actions = new LinearLayout(this); actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView openB = ui.secondaryBtn("Open");
        openB.setPadding(ui.dp(11), ui.dp(7), ui.dp(11), ui.dp(7));
        openB.setOnClickListener(v -> {
            String display = item.optString("output").isEmpty() ? item.optString("original") : item.optString("output");
            lastOriginal = item.optString("original").isEmpty() ? display : item.optString("original");
            lastOutput = item.optString("output"); outputCompat = item.optString("output");
            showingAiResult = !item.optString("output").isEmpty();
            setEditorText(display);
            updateCount(display, transcriptCountTv);
            updateVoiceAiStatus(!item.optString("output").isEmpty() ? "✨ " + modeLabel(item.optString("mode")) : "Original");
            String tm = "professional".equals(item.optString("mode")) ? "professional"
                : "grammar".equals(item.optString("mode")) ? "grammar" : "original";
            selectedTabMode = tm; segModeSet(tm);
            showView("voice");
        });
        actions.addView(openB);
        TextView copyB = ui.ghostBtn("Copy", ui.MUTED);
        copyB.setTextSize(12); copyB.setPadding(ui.dp(11), ui.dp(8), ui.dp(11), ui.dp(8));
        copyB.setOnClickListener(v -> copyToClipboard(item.optString("output").isEmpty() ? item.optString("original") : item.optString("output")));
        actions.addView(copyB);
        TextView delB = ui.ghostBtn("Delete", ui.ERRORC);
        delB.setTextSize(12); delB.setPadding(ui.dp(11), ui.dp(8), ui.dp(11), ui.dp(8));
        delB.setOnClickListener(v -> confirmModal("মুছবেন?", "হিস্টোরি আইটেম মুছে যাবে।", "মুছুন", ok -> {
            if (!ok) return;
            store.dbDelete(item.optString("id"));
            loadHistory();
            showToast("মুছে ফেলা হয়েছে", "success");
        }));
        actions.addView(delB);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = ui.dp(6); actions.setLayoutParams(alp);
        card.addView(actions);
        return card;
    }
    void clearAllHistory() {
        confirmModal("সব হিস্টোরি মুছবেন?", "সব সেভ করা লেখা মুছে যাবে।", "সব মুছুন", ok -> {
            if (!ok) return;
            store.dbClear();
            loadHistory();
            showToast("সব মুছে ফেলা হয়েছে", "success");
        });
    }
    long lastHistSyncMs = 0;
    void syncHistoryRemote() {
        if (userUid.isEmpty() || !fb.isLoggedIn()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastHistSyncMs < 30000) return; // tab switching must not re-GET + re-render every time
        lastHistSyncMs = now;
        fb.execute(() -> {
            try {
                Object remote = fb.getSync("users/" + userUid + "/history");
                List<JSONObject> remoteItems = Store.arrayLike(remote);
                java.util.Set<String> remoteIds = new java.util.HashSet<>();
                java.util.Map<String, String> localBefore = new java.util.HashMap<>();
                for (JSONObject l : store.dbGetAll()) localBefore.put(l.optString("id"), l.toString());
                boolean changed = false;
                for (JSONObject it : remoteItems) {
                    if (it == null || it.optString("id").isEmpty()) continue;
                    remoteIds.add(it.optString("id"));
                    if (!it.toString().equals(localBefore.get(it.optString("id")))) changed = true;
                }
                store.dbPutAll(remoteItems, true);
                for (JSONObject local : store.dbGetAll())
                    if (!remoteIds.contains(local.optString("id"))) fb.putSync("users/" + userUid + "/history/" + local.optString("id"), local);
                if (changed) main.post(() -> { if ("history".equals(currentView)) loadHistory(); });
            } catch (Exception ignored) {}
        });
    }

    // ---------- settings ----------
    Spinner makeSpinner(String[] labels) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            @Override public View getView(int pos, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, convertView, parent);
                t.setTextColor(ui.TEXT); t.setTextSize(14); t.setTypeface(ui.fReg);
                return t;
            }
            @Override public View getDropDownView(int pos, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, convertView, parent);
                t.setTextColor(ui.TEXT); t.setTextSize(14); t.setTypeface(ui.fReg);
                t.setBackgroundColor(ui.SURFACE);
                t.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
                return t;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setBackground(ui.roundStroke(ui.FIELD, 12, ui.BORDER));
        sp.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        return sp;
    }
    void setSpinnerValue(Spinner sp, String[] codes, String value) {
        if (sp == null || codes == null) return;
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(value)) {
            if (sp.getSelectedItemPosition() != i) sp.setSelection(i);
            return;
        }
    }
    String spinnerValue(Spinner sp, String[] codes) {
        int p = sp.getSelectedItemPosition();
        return (p >= 0 && codes != null && p < codes.length) ? codes[p] : "";
    }
    String[] langCodes() {
        String[] c = new String[Store.WORLD_LANGUAGES.length];
        for (int i = 0; i < c.length; i++) c[i] = Store.WORLD_LANGUAGES[i][0];
        return c;
    }
    String[] langNames() {
        String[] c = new String[Store.WORLD_LANGUAGES.length];
        for (int i = 0; i < c.length; i++) c[i] = Store.WORLD_LANGUAGES[i][2];
        return c;
    }
    LinearLayout settingRow(LinearLayout parent, String labelText) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
        row.addView(ui.txt(labelText, 13.5f, ui.TEXT, ui.fSemi));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8); row.setLayoutParams(lp);
        parent.addView(row);
        return row;
    }
    View buildSettings() {
        settingsSilent = true; // suppress initial spinner dispatch; primed by refreshSettingsUI()
        LinearLayout col = vcol(16);
        col.setPadding(ui.dp(16), ui.dp(76), ui.dp(16), ui.dp(88));
        col.addView(ui.txt("সেটিংস", 22, ui.TEXT, ui.fBold));
        LinearLayout c1 = ui.card();
        LinearLayout.LayoutParams c1lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c1lp.topMargin = ui.dp(12); c1.setLayoutParams(c1lp);
        c1.addView(ui.txt("API Keys", 13.5f, ui.TEXT, ui.fBold));
        LinearLayout r1 = new LinearLayout(this); r1.setOrientation(LinearLayout.HORIZONTAL); r1.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout r1t = new LinearLayout(this); r1t.setOrientation(LinearLayout.VERTICAL);
        r1t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r1t.addView(ui.txt("অ্যাক্টিভ API Key", 13.5f, ui.TEXT, ui.fSemi));
        settingsApiKeyStatus = ui.txt("সেট নেই", 11.5f, ui.MUTED, ui.fReg);
        r1t.addView(settingsApiKeyStatus);
        r1.addView(r1t);
        TextView manage = ui.secondaryBtn("Manage");
        manage.setOnClickListener(v -> openApiSetup(true));
        r1.addView(manage);
        LinearLayout.LayoutParams r1lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1lp.topMargin = ui.dp(10); r1.setLayoutParams(r1lp);
        c1.addView(r1);
        c1.addView(dividerWithMargin(10));
        LinearLayout r2 = new LinearLayout(this); r2.setOrientation(LinearLayout.HORIZONTAL); r2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout r2t = new LinearLayout(this); r2t.setOrientation(LinearLayout.VERTICAL);
        r2t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r2t.addView(ui.txt("কানেকশন টেস্ট", 13.5f, ui.TEXT, ui.fSemi));
        settingsConnStatus = ui.txt("অপরীক্ষিত", 11.5f, ui.MUTED, ui.fReg);
        r2t.addView(settingsConnStatus);
        r2.addView(r2t);
        TextView testB = ui.ghostBtn("Test", ui.PRIMARY);
        testB.setOnClickListener(v -> settingsTest());
        r2.addView(testB);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = ui.dp(10); r2.setLayoutParams(r2lp);
        c1.addView(r2);
        col.addView(c1);

        LinearLayout c2 = ui.card();
        LinearLayout.LayoutParams c2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c2lp.topMargin = ui.dp(12); col.addView(c2, c2lp);
        c2.addView(ui.txt("ভাষা সেটআপ", 13.5f, ui.TEXT, ui.fBold));
        LinearLayout g1 = settingRow(c2, "প্রথম ভাষা (Slot 1)");
        slot1Sp = makeSpinner(langNames());
        slot1Sp.setLayoutParams(spinnerLp()); g1.addView(slot1Sp);
        slot1Sp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.saveSettings(store.patch("langSlot1", spinnerValue(slot1Sp, langCodes())));
            syncHomeLanguageButtons(); updateIdleCaption();
        }));
        c2.addView(dividerWithMargin(10));
        LinearLayout g2 = settingRow(c2, "দ্বিতীয় ভাষা (Slot 2)");
        slot2Sp = makeSpinner(langNames());
        slot2Sp.setLayoutParams(spinnerLp()); g2.addView(slot2Sp);
        slot2Sp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.saveSettings(store.patch("langSlot2", spinnerValue(slot2Sp, langCodes())));
            syncHomeLanguageButtons(); updateIdleCaption();
        }));
        c2.addView(dividerWithMargin(10));
        LinearLayout g3 = settingRow(c2, "ভয়েস ইনপুট");
        String[] micLabels = new String[Store.WORLD_LANGUAGES.length + 1];
        String[] micCodes = new String[Store.WORLD_LANGUAGES.length + 1];
        micLabels[0] = "Auto"; micCodes[0] = "auto";
        for (int i = 0; i < Store.WORLD_LANGUAGES.length; i++) { micLabels[i + 1] = Store.WORLD_LANGUAGES[i][2]; micCodes[i + 1] = Store.WORLD_LANGUAGES[i][0]; }
        micLangCodes = micCodes;
        micLangSp = makeSpinner(micLabels);
        micLangSp.setLayoutParams(spinnerLp()); g3.addView(micLangSp);
        micLangSp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.saveSettings(store.patch("micInputLang", spinnerValue(micLangSp, micLangCodes)));
            speechLang = getMicSpokenLangCode();
        }));

        LinearLayout c3 = ui.card();
        LinearLayout.LayoutParams c3lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c3lp.topMargin = ui.dp(12); col.addView(c3, c3lp);
        c3.addView(ui.txt("পছন্দ", 13.5f, ui.TEXT, ui.fBold));
        LinearLayout g4 = settingRow(c3, "ডিফল্ট AI মোড");
        defaultModeCodes = new String[]{"original", "professional", "grammar", "organize", "prompt"};
        defaultModeSp = makeSpinner(new String[]{modeLabel("original") + " (হুবহু)", modeLabel("professional"), modeLabel("grammar"), modeLabel("organize"), modeLabel("prompt")});
        defaultModeSp.setLayoutParams(spinnerLp()); g4.addView(defaultModeSp);
        defaultModeSp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            String v = spinnerValue(defaultModeSp, defaultModeCodes);
            store.saveSettings(store.patch("defaultMode", v));
            processModeCompat = v; selectedTabMode = v; segModeSet(v); updateIdleCaption();
        }));
        c3.addView(dividerWithMargin(10));
        LinearLayout g5 = settingRow(c3, "ভয়েস প্রসেসিং");
        voiceMethodCodes = new String[]{"live", "record"};
        voiceMethodSp = makeSpinner(new String[]{"সরাসরি লাইভ লেখা", "রেকর্ড করে AI মডেল"});
        voiceMethodSp.setLayoutParams(spinnerLp()); g5.addView(voiceMethodSp);
        voiceMethodSp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.saveSettings(store.patch("voiceMethod", spinnerValue(voiceMethodSp, voiceMethodCodes)));
        }));

        c3.addView(dividerWithMargin(10));
        LinearLayout drow = switchRow(c3, "Dark Mode");
        darkSw = (Ui.Toggle) drow.getTag();
        c3.addView(dividerWithMargin(10));
        LinearLayout arow = switchRow(c3, "Auto Save");
        autoSaveSw = (Ui.Toggle) arow.getTag();
        LinearLayout crow = new LinearLayout(this); crow.setOrientation(LinearLayout.HORIZONTAL); crow.setGravity(Gravity.CENTER_VERTICAL);
        TextView cl = ui.txt("হিস্টোরি মুছুন", 13.5f, ui.TEXT, ui.fSemi);
        cl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        crow.addView(cl);
        TextView clearB = ui.dangerPill("Clear");
        clearB.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        clearB.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)));
        clearB.setOnClickListener(v -> clearAllHistory());
        crow.addView(clearB);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crlp.topMargin = ui.dp(12); crow.setLayoutParams(crlp);
        c3.addView(crow);
        darkSw.setOnToggle(checked -> {
            if (settingsSilent) return;
            store.saveSettings(store.patch("theme", checked ? "dark" : "light"));
            rebuildInPlace();
        });
        autoSaveSw.setOnToggle(checked -> {
            if (settingsSilent) return;
            store.saveSettings(store.patch("autoSave", checked));
        });

        // ---------- Floating voice controls (same native Android SpeechRecognizer; no WebView) ----------
        LinearLayout fcard = ui.card();
        fcard.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) fcard.getLayoutParams()).topMargin = ui.dp(12);
        fcard.addView(ui.txt("ফ্লোটিং ভয়েস", 13.5f, ui.TEXT, ui.fBold));

        LinearLayout fg1 = settingRow(fcard, "ভয়েস ইনপুট মাধ্যম");
        final String[] floatingSources = {"live", "record"};
        floatingSourceSp = makeSpinner(new String[]{"সরাসরি লাইভ লেখা", "রেকর্ড করে AI মডেল"});
        floatingSourceSp.setLayoutParams(spinnerLp()); fg1.addView(floatingSourceSp);
        setSpinnerValue(floatingSourceSp, floatingSources, store.lsGet("sw_floating_source") == null
            ? store.getSettings().optString("voiceMethod", "live") : store.lsGet("sw_floating_source"));
        floatingSourceSp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.lsSet("sw_floating_source", spinnerValue(floatingSourceSp, floatingSources));
        }));

        fcard.addView(dividerWithMargin(10));
        LinearLayout fg2 = settingRow(fcard, "ফ্লোটিং AI মোড");
        final String[] floatingModes = {"original", "professional", "grammar", "organize", "prompt"};
        floatingModeSp = makeSpinner(new String[]{modeLabel("original") + " (হুবহু)", modeLabel("professional"), modeLabel("grammar"), modeLabel("organize"), modeLabel("prompt")});
        floatingModeSp.setLayoutParams(spinnerLp()); fg2.addView(floatingModeSp);
        String savedFloatingMode = store.lsGet("sw_floating_mode");
        setSpinnerValue(floatingModeSp, floatingModes,
            savedFloatingMode == null || savedFloatingMode.isEmpty() ? selectedTabMode : savedFloatingMode);
        floatingModeSp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.lsSet("sw_floating_mode", spinnerValue(floatingModeSp, floatingModes));
        }));

        fcard.addView(dividerWithMargin(10));
        LinearLayout fg3 = settingRow(fcard, "ফ্লোটিং ভাষা");
        final String[] floatingLangCodes = {"auto", "slot1", "slot2"};
        floatingLangSp = makeSpinner(new String[]{"অটোমেটিক (Active Slot)", "প্রথম ভাষা (Slot 1)", "দ্বিতীয় ভাষা (Slot 2)"});
        floatingLangSp.setLayoutParams(spinnerLp()); fg3.addView(floatingLangSp);
        setSpinnerValue(floatingLangSp, floatingLangCodes,
            store.lsGet("sw_floating_lang") == null ? "auto" : store.lsGet("sw_floating_lang"));
        floatingLangSp.setOnItemSelectedListener(sel(() -> {
            if (settingsSilent) return;
            store.lsSet("sw_floating_lang", spinnerValue(floatingLangSp, floatingLangCodes));
        }));

        fcard.addView(dividerWithMargin(10));
        LinearLayout fg4 = switchRow(fcard, "Gemini দিয়ে রিফাইন করুন");
        Ui.Toggle floatingRefineToggle = (Ui.Toggle) fg4.getTag();
        floatingRefineToggle.setCheckedSilent(!"0".equals(store.lsGet("sw_floating_refine")));
        floatingRefineToggle.setOnToggle(checked -> {
            if (settingsSilent) return;
            store.lsSet("sw_floating_refine", checked ? "1" : "0");
        });
        col.addView(fcard);

        LinearLayout customModesCard = ui.card();
        LinearLayout.LayoutParams cmLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cmLp.topMargin = ui.dp(12); customModesCard.setLayoutParams(cmLp);
        customModesCard.addView(ui.txt("AI মোড কাস্টমাইজেশন", 13.5f, ui.TEXT, ui.fBold));
        TextView cmDesc = ui.txt("প্রতিটি মোডের নাম ও Gemini নির্দেশনা নিজের মতো বদলান", 12, ui.MUTED, ui.fReg);
        LinearLayout.LayoutParams cmdLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cmdLp.topMargin = ui.dp(3); cmDesc.setLayoutParams(cmdLp); customModesCard.addView(cmDesc);
        String[][] editableModes = {
            {"original", "Original"}, {"professional", "Refine"}, {"prompt", "Prompt Maker"}, {"grammar", "Learner"},
            {"organize", "Organize"}, {"translate-bn", "বাংলা"}, {"translate-en", "English"},
            {"translate", "Translate"}, {"casual", "Casual"}, {"shorten", "Shorten"},
            {"expand", "Expand"}, {"summarize", "Summarize"}, {"custom", "Custom"}
        };
        for (String[] modeInfo : editableModes) {
            final String mode = modeInfo[0], fallback = modeInfo[1];
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            TextView nm = ui.txt(store.getModeName(mode, fallback), 13, ui.TEXT, ui.fSemi);
            nm.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(40), 1f));
            row.addView(nm);
            TextView edit = ui.secondaryBtn("নাম / Prompt");
            edit.setPadding(ui.dp(10), 0, ui.dp(10), 0);
            edit.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(36)));
            edit.setOnClickListener(v -> showModeCustomizationDialog(mode, fallback));
            row.addView(edit);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = ui.dp(5); row.setLayoutParams(rlp);
            customModesCard.addView(row);
            if (!mode.equals("summarize")) customModesCard.addView(dividerWithMargin(4));
        }
        col.addView(customModesCard);
        settingsV = scrollHost(col);
        return settingsV;
    }
    void showModeCustomizationDialog(String mode, String fallbackName) {
        Dialog d = new Dialog(this, R.style.ModalTheme);
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setBackground(ui.roundStroke(ui.SURFACE, 22, ui.BORDER));
        form.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(18));
        TextView title = ui.txt("AI মোড কাস্টমাইজ করুন", 17, ui.TEXT, ui.fBold);
        title.setGravity(Gravity.CENTER);
        form.addView(title);
        TextView modeNameLabel = ui.label("মোডের নাম");
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = ui.dp(14); modeNameLabel.setLayoutParams(nl); form.addView(modeNameLabel);
        EditText nameInput = ui.input("মোডের নাম", android.text.InputType.TYPE_CLASS_TEXT);
        nameInput.setText(store.getModeName(mode, fallbackName));
        LinearLayout.LayoutParams nilp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46));
        nilp.topMargin = ui.dp(5); form.addView(nameInput, nilp);
        TextView promptLabel = ui.label("Gemini Prompt / নির্দেশনা");
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.topMargin = ui.dp(12); promptLabel.setLayoutParams(pl); form.addView(promptLabel);
        EditText promptInput = ui.area("নির্দেশনা লিখুন...", 4, 112);
        promptInput.setBackground(ui.roundStroke(ui.FIELD, 13, ui.BORDER, 1.5f));
        if ("original".equals(mode)) {
            promptInput.setText("Original মোডে Gemini prompt ব্যবহার হয় না; বক্তব্য হুবহু রাখা হয়।");
            promptInput.setEnabled(false);
            promptInput.setAlpha(0.65f);
        } else {
            promptInput.setText(store.getModePrompt(mode).isEmpty() ? Gemini.defaultTaskPrompt(mode) : store.getModePrompt(mode));
        }
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(124));
        prlp.topMargin = ui.dp(5); form.addView(promptInput, prlp);
        TextView note = ui.txt("Output-only safety rules অপরিবর্তিত থাকবে।", 11.5f, ui.MUTED, ui.fReg);
        LinearLayout.LayoutParams notelp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        notelp.topMargin = ui.dp(5); form.addView(note, notelp);
        LinearLayout actions = new LinearLayout(this); actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = ui.softBtn("বাতিল");
        cancel.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(44), 1f));
        actions.addView(cancel);
        TextView save = ui.primaryBtn("সেভ করুন");
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(0, ui.dp(44), 1f);
        svlp.leftMargin = ui.dp(8); save.setLayoutParams(svlp); actions.addView(save);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = ui.dp(16); actions.setLayoutParams(alp); form.addView(actions);
        d.setContentView(form);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams wp = d.getWindow().getAttributes();
            wp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.90f);
            wp.gravity = Gravity.CENTER;
            d.getWindow().setAttributes(wp);
        }
        cancel.setOnClickListener(v -> d.dismiss());
        save.setOnClickListener(v -> {
            String newName = nameInput.getText().toString().trim();
            String prompt = promptInput.getText().toString().trim();
            if (newName.isEmpty()) newName = fallbackName;
            if ("original".equals(mode)) prompt = "";
            else if (prompt.isEmpty()) prompt = Gemini.defaultTaskPrompt(mode);
            store.saveModeCustomization(mode, newName, prompt);
            d.dismiss();
            rebuildInPlace();
            showToast("মোড কাস্টমাইজেশন সেভ হয়েছে", "success");
        });
        d.show();
    }

    String[] micLangCodes, defaultModeCodes, voiceMethodCodes;
    LinearLayout.LayoutParams spinnerLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46));
        p.topMargin = ui.dp(6); return p;
    }
    View dividerWithMargin(int top) {
        View v = ui.divider();
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
        p.topMargin = ui.dp(top); p.bottomMargin = ui.dp(2);
        v.setLayoutParams(p);
        return v;
    }
    LinearLayout switchRow(LinearLayout parent, String label) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lb = ui.txt(label, 13.5f, ui.TEXT, ui.fSemi);
        lb.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(lb);
        Ui.Toggle sw = new Ui.Toggle(ui);
        row.addView(sw);
        row.setTag(sw);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(12); row.setLayoutParams(lp);
        parent.addView(row);
        return row;
    }
    AdapterView.OnItemSelectedListener sel(Runnable r) {
        return new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { r.run(); }
            public void onNothingSelected(AdapterView<?> p) {}
        };
    }
    void settingsTest() {
        String key = store.getApiKey();
        if (key.isEmpty()) { openApiSetup(true); return; }
        final String m = Gemini.getModel(store);
        settingsConnStatus.setText("টেস্ট হচ্ছে...");
        bg.execute(() -> {
            try {
                Gemini.testSpecificModel(store, key, m);
                main.post(() -> { settingsConnStatus.setText("সফল (" + m + ")"); showToast("সংযোগ সফল", "success"); });
            } catch (Exception e) {
                main.post(() -> { settingsConnStatus.setText("ব্যর্থ"); showToast(Gemini.normalizeGeminiError(e), "error"); });
            }
        });
    }
    void refreshSettingsUI() {
        if (slot1Sp == null) return;
        JSONObject s = store.getSettings();
        settingsSilent = true;
        setSpinnerValue(slot1Sp, langCodes(), s.optString("langSlot1", "bn-BD"));
        setSpinnerValue(slot2Sp, langCodes(), s.optString("langSlot2", "en-US"));
        setSpinnerValue(micLangSp, micLangCodes, s.optString("micInputLang", "auto"));
        setSpinnerValue(defaultModeSp, defaultModeCodes, s.optString("defaultMode", "professional"));
        setSpinnerValue(voiceMethodSp, voiceMethodCodes, s.optString("voiceMethod", "live"));
        darkSw.setCheckedSilent("dark".equals(s.optString("theme")));
        autoSaveSw.setCheckedSilent(s.optBoolean("autoSave", true));
        // Floating spinners refresh under the same silent guard so Spinner's initial dispatch
        // can never overwrite the saved floating preset (e.g. forcing Original).
        if (floatingSourceSp != null) {
            String src = store.lsGet("sw_floating_source");
            setSpinnerValue(floatingSourceSp, new String[]{"live", "record"},
                src == null || src.isEmpty() ? s.optString("voiceMethod", "live") : src);
        }
        if (floatingModeSp != null) {
            String fm = store.lsGet("sw_floating_mode");
            setSpinnerValue(floatingModeSp, new String[]{"original", "professional", "grammar", "organize", "prompt"},
                fm == null || fm.isEmpty() ? selectedTabMode : fm);
        }
        if (floatingLangSp != null) {
            String fl = store.lsGet("sw_floating_lang");
            setSpinnerValue(floatingLangSp, new String[]{"auto", "slot1", "slot2"}, fl == null || fl.isEmpty() ? "auto" : fl);
        }
        settingsSilent = false;
        refreshApiStatus();
    }
    void refreshApiStatus() {
        if (settingsApiKeyStatus == null) return;
        JSONObject active = store.getActiveApiKeyObj();
        settingsApiKeyStatus.setText(active != null ? active.optString("name") + " (" + active.optString("model", Gemini.getModel(store)) + ")" : "সেট নেই");
    }

    // ---------- Floating native voice overlay ----------
    void toggleFloatingService() {
        store.lsSet("sw_capture_mode", captureMode);
        store.lsSet("sw_tab_mode", selectedTabMode);
        if (FloatingService.isRunning) {
            stopService(new Intent(this, FloatingService.class));
            updateFloatingButtonLabel(false);
            showToast("ফ্লোটিং বন্ধ হয়েছে", "info");
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName()));
                startActivityForResult(i, REQ_OVERLAY);
                showToast("অন্যান্য অ্যাপের উপরে দেখানোর অনুমতি দিন", "info", 3600);
            } catch (Exception e) { showToast("Overlays অনুমতি খোলা যায়নি", "error"); }
            return;
        }
        startFloatingService();
    }
    void startFloatingService() {
        if (!ensureMicPermission()) return;
        store.lsSet("sw_capture_mode", captureMode);
        store.lsSet("sw_tab_mode", selectedTabMode);
        Intent i = new Intent(this, FloatingService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Exception e) { showToast("ফ্লোটিং শুরু করা যায়নি", "error"); return; }
        updateFloatingButtonLabel(true);
        showToast("ফ্লোটিং মাইক চালু হয়েছে", "success");
    }
    void updateFloatingButtonLabel(boolean running) {
        if (floatingButtonLabel != null) floatingButtonLabel.setText(running ? "ফ্লোটিং অফ করুন" : "ফ্লোটিং চালু করুন");
    }

    // ---------- navigation / theme ----------
    boolean animEnabled() {
        try {
            float s = android.provider.Settings.Global.getFloat(getContentResolver(),
                android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
            return s > 0;
        } catch (Exception e) { return true; }
    }
    /** Screen/view entrance: short fade + rise (230ms), honours system remove-animations. */
    void animateViewIn(View v) {
        if (v == null) return;
        v.animate().cancel();
        if (!animEnabled()) { v.setAlpha(1f); v.setTranslationY(0f); return; }
        v.setAlpha(0f);
        v.setTranslationY(ui.dp(10));
        v.animate().alpha(1f).translationY(0f).setDuration(230)
            .setInterpolator(new DecelerateInterpolator()).start();
    }
    void showScreen(String name) {
        currentScreen = name;
        welcomeV.setVisibility("welcome".equals(name) ? View.VISIBLE : View.GONE);
        authV.setVisibility("auth".equals(name) ? View.VISIBLE : View.GONE);
        apikeyV.setVisibility("apikey".equals(name) ? View.VISIBLE : View.GONE);
        appV.setVisibility("app".equals(name) ? View.VISIBLE : View.GONE);
        if ("app".equals(name)) setKeyboardOpen(false); // never carry a stuck keyboard-hidden state into the app
        if (root != null) { root.scrollTo(0, 0); }
        animateViewIn("welcome".equals(name) ? welcomeV : "auth".equals(name) ? authV : "apikey".equals(name) ? apikeyV : appV);
    }
    void showView(String name) {
        currentView = name;
        if (voiceV != null) voiceV.setVisibility("voice".equals(name) ? View.VISIBLE : View.GONE);
        if (toolsV != null) toolsV.setVisibility("tools".equals(name) ? View.VISIBLE : View.GONE);
        if (historyV != null) historyV.setVisibility("history".equals(name) ? View.VISIBLE : View.GONE);
        if (settingsV != null) settingsV.setVisibility("settings".equals(name) ? View.VISIBLE : View.GONE);
        String[] order = {"voice", "tools", "history", "settings"};
        for (int i = 0; i < 4; i++) {
            boolean a = order[i].equals(name);
            if (navIcons[i] != null) {
                navIcons[i].setColorFilter(a ? ui.PRIMARY : ui.MUTED);
                navLabels[i].setTextColor(a ? ui.PRIMARY : ui.MUTED);
                navIconBg[i].setBackground(a ? ui.round(ui.PRIMARY_SOFT, 10) : ui.round(0, 10));
                if (a) { // swPop: icon pops on becoming active
                    final ImageView iv = navIcons[i];
                    iv.animate().cancel(); iv.setScaleX(1f); iv.setScaleY(1f);
                    iv.animate().scaleX(1.18f).scaleY(1.18f).setDuration(150)
                        .withEndAction(() -> iv.animate().scaleX(1f).scaleY(1f).setDuration(150).start()).start();
                }
            }
        }
        animateViewIn("voice".equals(name) ? voiceV : "tools".equals(name) ? toolsV : "history".equals(name) ? historyV : settingsV);
        if ("tools".equals(name) && toolsSourceInfo != null)
            toolsSourceInfo.setText("হোম টেক্সট (" + countWords(getActiveText()) + " শব্দ)");
        if ("history".equals(name)) { loadHistory(); syncHistoryRemote(); }
        if ("settings".equals(name)) refreshSettingsUI();
        if (!"voice".equals(name)) setKeyboardOpen(false);
    }
    void rebuildInPlace() {
        // preserve editor text via draft before tearing down (theme toggle)
        try { if (transcriptEt != null) saveDraft(); } catch (Exception ignored) {}
        if (openDialog != null && openDialog.isShowing()) openDialog.dismiss();
        stopTimer();
        cleanupSpeech(true);
        stopRecorderCancel();
        cloudOn = false;
        buildAll();
        applySettings();
        refreshSettingsUI();
        refreshApiStatus();
        refreshNotificationBadge();
        refreshVoiceLogBadge();
        restoreDraft();
        setMicUI("idle", null);
        showScreen(currentScreen);
        showView(currentView);
        updateAvatar();
    }

    // ---------- settings application (applySettings port) ----------
    void applySettings() {
        JSONObject s = store.getSettings();
        try {
            if (store.lsGet("sw_model_v2") == null) {
                store.lsSet("sw_model_v2", "1");
                s = store.saveSettings(store.patch("geminiModel", "gemini-3.5-flash-lite"));
                List<JSONObject> ks = store.getApiKeys();
                if (!ks.isEmpty()) {
                    for (JSONObject k : ks) k.put("model", "gemini-3.5-flash-lite");
                    store.saveApiKeys(ks);
                }
            }
            if (store.lsGet("sw_live_v1") == null) {
                store.lsSet("sw_live_v1", "1");
                s = store.saveSettings(store.patch("voiceMethod", "live"));
            }
        } catch (Exception ignored) {}
        captureMode = "ai".equals(s.optString("captureMode")) ? "ai" : "live";
        store.lsSet("sw_capture_mode", captureMode);
        selectedModel = Gemini.getModel(store);
        if (selectedModelTv != null) selectedModelTv.setText(selectedModel);
        syncHomeLanguageButtons();
        selectedTabMode = s.optString("defaultMode", "professional");
        segModeSet(selectedTabMode);
        store.lsSet("sw_tab_mode", selectedTabMode);
        if (voiceMethodSp != null) setSpinnerValue(voiceMethodSp, voiceMethodCodes, s.optString("voiceMethod", "live"));
        if (!s.optString("defaultMode").isEmpty()) processModeCompat = s.optString("defaultMode");
        syncCaptureModeUI();
        applySoundMutedUI();
    }
    // ---------- TTS: speaker button reads the editor text aloud ----------
    TextToSpeech tts;
    boolean ttsReady = false, ttsSpeaking = false;
    void initTts() {
        try {
            tts = new TextToSpeech(getApplicationContext(), status -> {
                if (status != TextToSpeech.SUCCESS) return;
                ttsReady = true;
                try { tts.setLanguage(Locale.forLanguageTag(getActiveTargetLangCode())); } catch (Exception ignored) {}
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    public void onStart(String id) {}
                    public void onDone(String id) { main.post(() -> { ttsSpeaking = false; applySoundMutedUI(); }); }
                    public void onError(String id) { main.post(() -> { ttsSpeaking = false; applySoundMutedUI(); }); }
                    @Override public void onError(String id, int code) { main.post(() -> { ttsSpeaking = false; applySoundMutedUI(); }); }
                });
            });
        } catch (Exception ignored) {}
    }
    void stopTts() {
        try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
        ttsSpeaking = false;
        applySoundMutedUI();
    }
    void onSoundBtnClick() {
        if (ttsSpeaking) { stopTts(); return; }
        String t = getActiveText();
        if (t.isEmpty()) { // no text to read: fall back to the original mute toggle
            boolean muted = !store.getSettings().optBoolean("soundMuted", false);
            store.saveSettings(store.patch("soundMuted", muted));
            applySoundMutedUI();
            return;
        }
        if (tts == null || !ttsReady) { showToast("ভয়েস তৈরি হচ্ছে, একটু অপেক্ষা করুন", "info"); return; }
        try {
            Locale loc = Locale.forLanguageTag(getActiveTargetLangCode());
            int res = tts.setLanguage(loc);
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                int r2 = tts.setLanguage(Locale.ENGLISH);
                if (r2 == TextToSpeech.LANG_MISSING_DATA || r2 == TextToSpeech.LANG_NOT_SUPPORTED) {
                    showToast("এই ভাষায় শোনানো যাবে না", "error");
                    return;
                }
            }
            ttsSpeaking = true;
            applySoundMutedUI();
            tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "speakwrite-tts");
        } catch (Exception e) { ttsSpeaking = false; applySoundMutedUI(); }
    }
    void applySoundMutedUI() {
        boolean m = store.getSettings().optBoolean("soundMuted", false);
        if (muteBtn != null) {
            if (ttsSpeaking) {
                muteBtn.setImageResource(R.drawable.i_stop);
                muteBtn.setBackground(ui.roundStroke(ui.dark ? 0xFF3A2224 : 0xFFFEF2F2, 14, ui.dark ? 0xFF5C3034 : 0xFFFECACA));
                muteBtn.setColorFilter(ui.dark ? 0xFFFCA5A5 : ui.ERRORC);
                return;
            }
            muteBtn.setImageResource(m ? R.drawable.i_voloff : R.drawable.i_volume);
            if (m) {
                muteBtn.setBackground(ui.roundStroke(ui.dark ? 0xFF3A2224 : 0xFFFEF2F2, 14, ui.dark ? 0xFF5C3034 : 0xFFFECACA));
                muteBtn.setColorFilter(ui.dark ? 0xFFFCA5A5 : ui.ERRORC);
            } else {
                muteBtn.setBackground(ui.roundStroke(ui.SURFACE, 14, ui.BORDER));
                muteBtn.setColorFilter(ui.dark ? 0xFF93C5FD : 0xFF4F46E5);
            }
        }
    }
    void syncHomeLanguageButtons() {
        if (langSeg == null) return;
        JSONObject s = store.getSettings();
        String[] m1 = Store.langMeta(s.optString("langSlot1", "bn-BD"));
        String[] m2 = Store.langMeta(s.optString("langSlot2", "en-US"));
        langSeg.buttonAt(0).setText(m1[1]);
        langSeg.buttonAt(1).setText(m2[1]);
        int active = s.optInt("activeSlot", 1) == 2 ? 1 : 0;
        segSilent = true; langSeg.setActive(active, true); segSilent = false;
        speechLang = getMicSpokenLangCode();
    }
    String getActiveTargetLangCode() {
        JSONObject s = store.getSettings();
        return s.optInt("activeSlot", 1) == 2 ? s.optString("langSlot2", "en-US") : s.optString("langSlot1", "bn-BD");
    }
    String getMicSpokenLangCode() {
        JSONObject s = store.getSettings();
        String mic = s.optString("micInputLang", "auto");
        return (mic == null || mic.isEmpty() || "auto".equals(mic)) ? getActiveTargetLangCode() : mic;
    }

    // ---------- tones / counts / clipboard ----------
    void playTone(final int freq, final float durationSec) {
        if (store.getSettings().optBoolean("soundMuted", false)) return;
        bg.execute(() -> {
            try {
                int sr = 44100;
                int frames = (int) (sr * durationSec);
                short[] buf = new short[frames];
                for (int i = 0; i < frames; i++)
                    buf[i] = (short) (Math.sin(2 * Math.PI * freq * i / sr) * 0.06 * Short.MAX_VALUE * (1 - (double) i / frames));
                AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, buf.length * 2, AudioTrack.MODE_STATIC);
                track.write(buf, 0, buf.length);
                track.play();
                Thread.sleep((long) (durationSec * 1000) + 30);
                track.release();
            } catch (Exception ignored) {}
        });
    }
    void playSuccessChime() { playTone(660, 0.07f); main.postDelayed(() -> playTone(880, 0.09f), 75); }
    static int countWords(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return 0;
        return t.split("\\s+").length;
    }
    void updateCount(String text, TextView target) {
        if (target != null) target.setText(countWords(text) + " শব্দ • " + (text == null ? 0 : text.length()) + " অক্ষর");
    }
    void copyToClipboard(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) { showToast("টেক্সট খালি", "error"); return; }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("SpeakWrite AI", t));
            showToast("কপি হয়েছে", "success");
        } catch (Exception e) { showToast("কপি ব্যর্থ", "error"); }
    }
    void shareText(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) { showToast("টেক্সট খালি", "error"); return; }
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TITLE, "SpeakWrite AI");
            i.putExtra(Intent.EXTRA_TEXT, t);
            startActivity(Intent.createChooser(i, "SpeakWrite AI"));
        } catch (Exception e) { copyToClipboard(t); }
    }
    String getActiveText() { return transcriptEt == null ? "" : transcriptEt.getText().toString().trim(); }
    boolean requireApiKey() {
        if (store.hasApiKey()) return true;
        showToast("API Key সেট করুন", "error");
        openApiSetup(true);
        return false;
    }
    void updateVoiceAiStatus(String label) { if (voiceAiStatusTv != null) voiceAiStatusTv.setText(label == null || label.isEmpty() ? "Original" : label); }
    String displayedText = "";
    ValueAnimator textRevealAnim;
    void cancelTextReveal() {
        if (textRevealAnim != null) { textRevealAnim.cancel(); textRevealAnim = null; }
    }
    void setEditorText(String t) {
        if (transcriptEt == null) return;
        String s = t == null ? "" : t;
        displayedText = s;
        if (s.equals(transcriptEt.getText().toString())) return; // avoid redundant relayout on every partial
        programmaticText = true;
        transcriptEt.setText(s);
        transcriptEt.setSelection(transcriptEt.getText().length());
        programmaticText = false;
    }

    // ---------- draft / auto-note ----------
    Runnable draftCloudRunnable;
    JSONObject pendingCloudDraft;
    void saveDraft() {
        queueNote();
        JSONObject d = new JSONObject();
        try {
            d.put("transcript", transcriptEt == null ? "" : transcriptEt.getText().toString());
            d.put("output", outputCompat == null ? "" : outputCompat);
            d.put("mode", processModeCompat == null ? "organize" : processModeCompat);
            d.put("lastOriginal", lastOriginal == null ? "" : lastOriginal);
            d.put("showingAiResult", showingAiResult);
        } catch (Exception ignored) {}
        store.saveDraftLocal(d);
        // Cloud draft: debounce so we don't PUT to Firebase on every keystroke / speech partial (lag fix).
        pendingCloudDraft = d;
        if (draftCloudRunnable != null) main.removeCallbacks(draftCloudRunnable);
        draftCloudRunnable = () -> { if (pendingCloudDraft != null) store.fbWriteDraft(pendingCloudDraft); };
        main.postDelayed(draftCloudRunnable, 2500);
    }
    void queueNote() {
        if (noteRunnable != null) main.removeCallbacks(noteRunnable);
        String text = transcriptEt == null ? "" : transcriptEt.getText().toString();
        if (text.trim().isEmpty()) { noteId = ""; return; }
        if (showingAiResult || !store.getSettings().optBoolean("autoSave", true)) return;
        noteRunnable = () -> {
            String t = transcriptEt == null ? "" : transcriptEt.getText().toString().trim();
            if (t.isEmpty()) return;
            if (noteId.isEmpty()) { noteId = Store.makeId(); noteAt = System.currentTimeMillis(); }
            boolean fav = false;
            for (JSONObject x : store.dbGetAll()) if (x.optString("id").equals(noteId)) { fav = x.optBoolean("favorite"); break; }
            JSONObject item = new JSONObject();
            try {
                item.put("id", noteId); item.put("original", t); item.put("output", t);
                item.put("mode", "live"); item.put("language", getActiveTargetLangCode());
                item.put("createdAt", noteAt); item.put("favorite", fav);
            } catch (Exception ignored) {}
            store.dbPut(item);
            if ("history".equals(currentView)) loadHistory();
        };
        main.postDelayed(noteRunnable, 1500);
    }
    void restoreDraft() {
        JSONObject d = store.getDraft();
        if (d.length() == 0) return;
        String tr = d.optString("transcript");
        if (!tr.isEmpty()) { setEditorText(tr); finalTranscript = tr; }
        if (!d.optString("output").isEmpty()) { outputCompat = d.optString("output"); lastOutput = outputCompat; }
        if (!d.optString("mode").isEmpty()) processModeCompat = d.optString("mode");
        if (!d.optString("lastOriginal").isEmpty()) lastOriginal = d.optString("lastOriginal");
        if (d.optBoolean("showingAiResult") && !outputCompat.isEmpty()) {
            showingAiResult = true;
            updateVoiceAiStatus("✨ " + modeLabel(processModeCompat));
        } else updateVoiceAiStatus("Original");
        updateCount(transcriptEt == null ? "" : transcriptEt.getText().toString(), transcriptCountTv);
    }

    // ---------- mic UI ----------
    void syncCaptureModeUI() {
        boolean isAI = "ai".equals(captureMode);
        if (modePillText != null) {
            modePillText.setText(isAI ? "AI Mode" : "Live Mode");
            int fg = isAI ? 0xFFFFFFFF : (ui.dark ? 0xFFC7D2FE : 0xFF1D4ED8);
            modePillText.setTextColor(fg);
            modePillIcon.setImageResource(isAI ? R.drawable.i_sparkle_s : R.drawable.i_mic);
            modePillIcon.setColorFilter(fg);
            if (modePill instanceof View) {
                GradientDrawable g;
                if (isAI) {
                    g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        ui.dark ? new int[]{0xFF5B21B6, 0xFF7C3AED} : new int[]{0xFF6366F1, 0xFF8B5CF6});
                    g.setStroke(ui.dp(1.5f), ui.dark ? 0x8CA78BFA : 0xFFC4B5FD);
                } else if (ui.dark) {
                    g = ui.roundStroke(0xFF2B2D42, 20, 0xFF474A6B, 1.5f);
                } else {
                    g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFEFF6FF, 0xFFDBEAFE});
                    g.setStroke(ui.dp(1.5f), 0xFF93C5FD);
                }
                if (g.getShape() == GradientDrawable.RECTANGLE) g.setCornerRadius(ui.dp(20));
                modePill.setBackground(g);
                View dot = (View) modePill.getTag();
                if (dot != null) dot.setBackground(ui.oval(isAI ? 0xFFFDE047 : 0xFF10B981));
            }
            if (micBtn != null && speechState != ST_LISTENING) {
                micBtn.setBackground(ui.oval(isAI ? ui.AI : 0xFF4F46E5));
            }
            updateHaloRings(false);
        }
        if (speechState == ST_IDLE) updateIdleCaption();
    }
    void toggleCaptureMode() {
        if (kbOpenVoice) dismissKeyboardAndRestore();
        captureMode = "ai".equals(captureMode) ? "live" : "ai";
        store.lsSet("sw_capture_mode", captureMode);
        JSONObject p = new JSONObject();
        try { p.put("captureMode", captureMode); } catch (Exception ignored) {}
        store.saveSettings(p);
        syncCaptureModeUI();
    }
    void updateIdleCaption() {
        if (micHint == null) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this) && !store.hasApiKey()) {
            micHint.setText("লিখুন বা অডিও আপলোড করুন"); return;
        }
        String[] target = Store.langMeta(getActiveTargetLangCode());
        if ("ai".equals(captureMode)) {
            String n = "original".equals(selectedTabMode) ? "Original" : "professional".equals(selectedTabMode) ? "Refine" : "grammar".equals(selectedTabMode) ? "Learner" : "AI";
            micHint.setText("AI মোড • " + n + " (" + target[1] + ")");
        } else micHint.setText("লাইভ ভয়েস টু টেক্সট (" + target[1] + ")");
    }
    void updateHaloRings(boolean listening) {
        if (haloRing1 == null) return;
        boolean ai = "ai".equals(captureMode);
        int r1Fill, r1Stroke, r2Stroke;
        if (ui.dark) {
            r1Fill = ai ? 0x297C3AED : 0x242563EB;
            r2Stroke = ai ? 0x297C3AED : 0x243B82F6;
        } else {
            r1Fill = ai ? 0x61EDE9FE : 0x47DBEAFE;
            r2Stroke = ai ? 0x297C3AED : 0x243B82F6;
        }
        r1Stroke = ui.dark ? (ai ? 0x4D7C3AED : 0x473B82F6) : (ai ? 0x407C3AED : 0x383B82F6);
        if (listening) {
            r1Stroke = 0x59EF4444;
            r2Stroke = 0x33EF4444;
        }
        haloRing1.setBackground(ui.ovalStroke(r1Fill, r1Stroke));
        haloRing2.setBackground(ui.ovalStroke(0x00000000, r2Stroke));
        if (haloSoft != null) {
            haloSoft.setVisibility(ui.dark ? View.GONE : View.VISIBLE);
            haloSoft.setBackground(ui.oval(listening ? 0x2EE5484D : 0x246366F1));
        }
    }
    boolean haloRunning = false;
    void setMicUI(String status, String detail) {
        if (micBtn == null) return;
        boolean isAI = "ai".equals(captureMode);
        boolean listeningStatus = "listening".equals(status) || "no-speech".equals(status);
        boolean wasListening = speechState == ST_LISTENING;
        if (!(listeningStatus && wasListening)) stopMicAnimations();
        if ("listening".equals(status) || "no-speech".equals(status)) {
            speechState = ST_LISTENING;
            micBtn.setBackground(ui.oval(ui.MICRED));
            micBtn.setImageResource(R.drawable.i_stop);
            micBtn.setColorFilter(0xFFFFFFFF);
            // JS hint: when cloud recording starts it sets 'বলুন, শেষ হলে আবার ট্যাপ করুন' right after; keep শুনছি... generally
            if (!cloudOn) micHint.setText("শুনছি...");
            waveformBox.setVisibility(View.VISIBLE);
            updateHaloRings(true);
            haloWave1.setVisibility(View.VISIBLE); haloWave2.setVisibility(View.VISIBLE);
            if (!wasListening) { startWaveAnimation(); startHaloAnimation(); }
            startTimer(false);
        } else if ("requesting".equals(status)) {
            speechState = ST_REQUESTING;
            micBtn.setBackground(ui.oval(isAI ? ui.AI : 0xFF4F46E5));
            micBtn.setImageResource(R.drawable.i_mic); micBtn.setColorFilter(0xFFFFFFFF);
            micHint.setText("চালু হচ্ছে...");
            waveformBox.setVisibility(View.GONE);
            updateHaloRings(false);
            if (haloWave1 != null) { haloWave1.setVisibility(View.GONE); haloWave2.setVisibility(View.GONE); }
        } else if ("error".equals(status)) {
            speechState = ST_ERROR;
            micBtn.setBackground(ui.oval(isAI ? ui.AI : 0xFF4F46E5));
            micBtn.setImageResource(R.drawable.i_mic); micBtn.setColorFilter(0xFFFFFFFF);
            micHint.setText(detail != null ? detail : "সমস্যা হয়েছে");
            waveformBox.setVisibility(View.GONE);
            updateHaloRings(false);
            if (haloWave1 != null) { haloWave1.setVisibility(View.GONE); haloWave2.setVisibility(View.GONE); }
            stopTimer();
        } else {
            speechState = ST_IDLE;
            micBtn.setBackground(ui.oval(isAI ? ui.AI : 0xFF4F46E5));
            micBtn.setImageResource(R.drawable.i_mic); micBtn.setColorFilter(0xFFFFFFFF);
            waveformBox.setVisibility(View.GONE);
            updateHaloRings(false);
            if (haloWave1 != null) { haloWave1.setVisibility(View.GONE); haloWave2.setVisibility(View.GONE); }
            stopTimer();
            updateIdleCaption();
        }
    }
    void startTimer(boolean reset) {
        stopTimer();
        if (reset) { timerSeconds = 0; renderTimer(); }
        timerRunnable = new Runnable() {
            public void run() { timerSeconds++; renderTimer(); timerHandler.postDelayed(this, 1000); }
        };
        timerHandler.postDelayed(timerRunnable, 1000);
    }
    void stopTimer() { if (timerRunnable != null) timerHandler.removeCallbacks(timerRunnable); timerRunnable = null; }
    String formatDuration(int sec) { return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60); }
    void renderTimer() { if (timerText != null) timerText.setText(formatDuration(timerSeconds)); }
    void startHaloAnimation() {
        if (haloRunning) return;
        haloRunning = true;
        // red waves (::before/::after): scale 1 -> 1.9, opacity .4 -> 0, 1.6s, second delayed .8s
        for (int i = 0; i < 2; i++) {
            View wave = i == 0 ? haloWave1 : haloWave2;
            ObjectAnimator sx = ObjectAnimator.ofFloat(wave, "scaleX", 1f, 1.9f);
            ObjectAnimator sy = ObjectAnimator.ofFloat(wave, "scaleY", 1f, 1.9f);
            ObjectAnimator al = ObjectAnimator.ofFloat(wave, "alpha", 0.4f, 0f);
            sx.setRepeatCount(ValueAnimator.INFINITE); sx.setRepeatMode(ValueAnimator.RESTART);
            sy.setRepeatCount(ValueAnimator.INFINITE); sy.setRepeatMode(ValueAnimator.RESTART);
            al.setRepeatCount(ValueAnimator.INFINITE); al.setRepeatMode(ValueAnimator.RESTART);
            AnimatorSet set = new AnimatorSet();
            set.playTogether(sx, sy, al);
            set.setDuration(1600); set.setStartDelay(i * 800);
            set.start();
            micAnimators.add(set);
        }
        // static rings haloPulse: scale .88 -> 1.24, opacity .9 -> 0 (1.6s / .4s delay)
        for (int i = 0; i < 2; i++) {
            View ring = i == 0 ? haloRing1 : haloRing2;
            ObjectAnimator sx = ObjectAnimator.ofFloat(ring, "scaleX", 0.88f, 1.24f);
            ObjectAnimator sy = ObjectAnimator.ofFloat(ring, "scaleY", 0.88f, 1.24f);
            ObjectAnimator al = ObjectAnimator.ofFloat(ring, "alpha", 0.9f, 0f);
            sx.setRepeatCount(ValueAnimator.INFINITE); sx.setRepeatMode(ValueAnimator.RESTART);
            sy.setRepeatCount(ValueAnimator.INFINITE); sy.setRepeatMode(ValueAnimator.RESTART);
            al.setRepeatCount(ValueAnimator.INFINITE); al.setRepeatMode(ValueAnimator.RESTART);
            AnimatorSet set = new AnimatorSet();
            set.playTogether(sx, sy, al);
            set.setDuration(1600); set.setStartDelay(i * 400);
            set.start();
            micAnimators.add(set);
        }
        // Mic scale is now driven by real voice level (see updateWaveVoiceLevel), not a fixed beat loop.
    }
    float voiceLevel = 0f;
    float recordPeak = 1000f;
    long lastRmsMs = 0;
    Runnable waveDecayRunnable, recordLevelRunnable;
    static float clamp01(float v) { return v < 0f ? 0f : Math.min(1f, v); }
    void applyWaveLevel() {
        if (waveformBox != null) {
            for (int i = 0; i < waveformBox.getChildCount(); i++) {
                View bar = waveformBox.getChildAt(i);
                float factor = 0.6f + (((i * 37) % 10) / 10f) * 0.85f;
                bar.setScaleY(0.35f + voiceLevel * factor * 5.2f);
                bar.setAlpha(0.4f + 0.6f * voiceLevel);
            }
        }
        if (micBtn != null && speechState == ST_LISTENING) {
            float ms = 1f + 0.22f * voiceLevel;
            micBtn.setScaleX(ms); micBtn.setScaleY(ms);
        }
    }
    void updateWaveVoiceLevel(float target) {
        float t = clamp01(target);
        float alpha = t > voiceLevel ? 0.7f : 0.3f; // faster attack so peaks show, gentle release
        voiceLevel += (t - voiceLevel) * alpha;
        applyWaveLevel();
    }
    void startWaveAnimation() {
        voiceLevel = 0f;
        lastRmsMs = android.os.SystemClock.uptimeMillis();
        applyWaveLevel();
        if (waveDecayRunnable == null) {
            waveDecayRunnable = new Runnable() {
                public void run() {
                    // No RMS for a while (silence, or a service that stopped reporting) -> settle to still.
                    if (speechState == ST_LISTENING && !cloudOn
                            && android.os.SystemClock.uptimeMillis() - lastRmsMs > 700) updateWaveVoiceLevel(0f);
                    if (speechState == ST_LISTENING || cloudOn) main.postDelayed(this, 90);
                    else waveDecayRunnable = null;
                }
            };
            main.postDelayed(waveDecayRunnable, 90);
        }
    }
    void startRecordAmplitudePolling() {
        stopRecordAmplitudePolling();
        recordPeak = 1000f;
        recordLevelRunnable = new Runnable() {
            public void run() {
                if (!cloudOn || recorder == null) { recordLevelRunnable = null; return; }
                try {
                    int amp = recorder.getMaxAmplitude();
                    lastRmsMs = android.os.SystemClock.uptimeMillis();
                    if (amp < 150) {
                        recordPeak = Math.max(150f, recordPeak * 0.94f);
                        updateWaveVoiceLevel(0f);
                    } else {
                        // AGC: normalize against the decaying recent peak so even quiet speech
                        // produces a clearly visible waveform excursion, like live RMS does.
                        recordPeak = Math.max((float) amp, recordPeak * 0.94f);
                        float lvl = (float) Math.pow(amp / recordPeak, 0.6);
                        updateWaveVoiceLevel(Math.min(1f, lvl * 1.2f));
                    }
                } catch (Exception ignored) {}
                main.postDelayed(this, 90);
            }
        };
        main.post(recordLevelRunnable);
    }
    void stopRecordAmplitudePolling() {
        if (recordLevelRunnable != null) { main.removeCallbacks(recordLevelRunnable); recordLevelRunnable = null; }
    }
    void stopMicAnimations() {
        haloRunning = false;
        if (waveDecayRunnable != null) { main.removeCallbacks(waveDecayRunnable); waveDecayRunnable = null; }
        voiceLevel = 0f;
        for (Animator a : micAnimators) { try { a.cancel(); } catch (Exception ignored) {} }
        micAnimators.clear();
        if (waveAnim != null) { try { waveAnim.cancel(); } catch (Exception ignored) {} waveAnim = null; }
        if (haloRing1 != null) { haloRing1.setScaleX(1); haloRing1.setScaleY(1); haloRing1.setAlpha(1); }
        if (haloRing2 != null) { haloRing2.setScaleX(1); haloRing2.setScaleY(1); haloRing2.setAlpha(1); }
        if (haloWave1 != null) { haloWave1.setScaleX(1); haloWave1.setScaleY(1); haloWave1.setAlpha(1); }
        if (haloWave2 != null) { haloWave2.setScaleX(1); haloWave2.setScaleY(1); haloWave2.setAlpha(1); }
        if (micBtn != null) { micBtn.setScaleX(1); micBtn.setScaleY(1); }
        if (waveformBox != null) for (int i = 0; i < waveformBox.getChildCount(); i++) {
            View bar = waveformBox.getChildAt(i); bar.setScaleY(1); bar.setAlpha(0.5f);
        }
    }
    void setProcessingUI(boolean on) {
        if (processingRing == null) return;
        processingRing.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            ObjectAnimator rot = ObjectAnimator.ofFloat(processingRing, "rotation", 0f, 360f);
            rot.setDuration(900); rot.setRepeatCount(ValueAnimator.INFINITE); rot.setRepeatMode(ValueAnimator.RESTART);
            rot.setInterpolator(new LinearInterpolator()); rot.start();
            micAnimators.add(rot);
            ObjectAnimator br = ObjectAnimator.ofFloat(micBtn, "scaleX", 1f, 0.9f);
            ObjectAnimator br2 = ObjectAnimator.ofFloat(micBtn, "scaleY", 1f, 0.9f);
            br.setRepeatCount(ValueAnimator.INFINITE); br.setRepeatMode(ValueAnimator.REVERSE);
            br2.setRepeatCount(ValueAnimator.INFINITE); br2.setRepeatMode(ValueAnimator.REVERSE);
            AnimatorSet set = new AnimatorSet(); set.playTogether(br, br2);
            set.setDuration(1200);
            set.start(); micAnimators.add(set);
        } else stopMicAnimations();
    }

    // ---------- speech ----------
    boolean speechSupported() { return SpeechRecognizer.isRecognitionAvailable(this); }
    String getFullText() {
        if (finalTranscript == null || finalTranscript.isEmpty()) return interimTranscript == null ? "" : interimTranscript.trim();
        if (interimTranscript == null || interimTranscript.isEmpty()) return finalTranscript;
        return (finalTranscript + " " + interimTranscript).trim();
    }
    void startListeningNow() {
        if (recognizer != null) { try { recognizer.destroy(); } catch (Exception ignored) {} }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle p) { setMicUI("listening", null); }
            public void onBeginningOfSpeech() { setMicUI("listening", null); }
            public void onRmsChanged(float r) {
                lastRmsMs = android.os.SystemClock.uptimeMillis();
                updateWaveVoiceLevel(clamp01((r + 1f) / 6f)); // more sensitive: normal speech peaks reach full height
            }
            public void onBufferReceived(byte[] b) {}
            public void onEndOfSpeech() {}
            public void onError(int code) { handleSpeechError(code); }
            public void onResults(Bundle results) {
                String text = bestRecognition(results);
                if (text != null && !text.trim().isEmpty()) appendFinal(text.trim());
                interimTranscript = "";
                syncTranscriptToUI();
                if (stopRequested) finishSpeechSession();
                else if (shouldRestart) restartRecognizerDelayed();
            }
            public void onPartialResults(Bundle results) {
                ArrayList<String> m = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                interimTranscript = (m != null && !m.isEmpty() && m.get(0) != null) ? m.get(0).trim() : "";
                syncTranscriptThrottled();
            }
            public void onEvent(int t, Bundle b) {}
        });
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLang == null || speechLang.isEmpty() ? "bn-BD" : speechLang);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLang == null || speechLang.isEmpty() ? "bn-BD" : speechLang);
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try {
            recognizer.startListening(intent);
        } catch (Exception e) {
            shouldRestart = false;
            pendingAutoAI = false;
            showToast("শুরু করা যায়নি", "error", 3200);
            setMicUI("error", "শুরু করা যায়নি");
            finishSpeechSession();
        }
    }
    void restartRecognizerDelayed() {
        main.postDelayed(() -> {
            if (!shouldRestart || stopRequested || speechState == ST_ERROR) return;
            try { startListeningNow(); } catch (Exception e) { shouldRestart = false; setMicUI("idle", null); finishSpeechSession(); }
        }, 120);
    }
    /** Merge Android recognizer final/partial outputs without duplication.
     *  One recognition session may return a final text that already contains the last partial; 
     *  in that case replace it, not append it.
     */
    String bestRecognition(Bundle results) {
        ArrayList<String> candidates = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (candidates == null || candidates.isEmpty()) return "";
        float[] confidence = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
        int best = 0;
        if (confidence != null && confidence.length == candidates.size()) {
            for (int i = 1; i < confidence.length; i++) if (confidence[i] > confidence[best]) best = i;
        }
        String s = candidates.get(Math.min(best, candidates.size() - 1));
        return s == null ? "" : s.trim();
    }
    void appendFinal(String text) {
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) return;
        if (finalTranscript == null || finalTranscript.isEmpty()) { finalTranscript = clean; return; }
        String base = finalTranscript.trim();
        if (base.equals(clean) || clean.startsWith(base)) { finalTranscript = clean; return; }
        if (base.startsWith(clean)) { finalTranscript = base; return; }
        int max = Math.min(base.length(), clean.length());
        int overlap = 0;
        for (int i = 1; i <= max; i++) {
            if (base.endsWith(clean.substring(0, i))) overlap = i;
        }
        if (overlap > 0) { finalTranscript = base + clean.substring(overlap); return; }
        finalTranscript = base + " " + clean;
    }
    void commitInterim() {
        String t = interimTranscript == null ? "" : interimTranscript.trim();
        if (!t.isEmpty()) {
            String base = finalTranscript.trim();
            finalTranscript = base.isEmpty() ? t : base + " " + t;
        }
        interimTranscript = "";
    }
    long lastPartialSyncMs = 0;
    Runnable trailingSync;
    /** Partial results can arrive many times/sec — coalesce UI+draft work to ~12fps, trailing edge keeps latest. */
    void syncTranscriptThrottled() {
        long now = android.os.SystemClock.uptimeMillis();
        long since = now - lastPartialSyncMs;
        if (since >= 80) {
            lastPartialSyncMs = now;
            syncTranscriptAnimated();
        } else {
            if (trailingSync != null) main.removeCallbacks(trailingSync);
            trailingSync = () -> { lastPartialSyncMs = android.os.SystemClock.uptimeMillis(); syncTranscriptAnimated(); };
            main.postDelayed(trailingSync, 80 - since);
        }
    }
    void applySyncSideEffects(String full) {
        if (interimTv != null) {
            interimTv.setText(interimTranscript == null ? "" : interimTranscript);
            interimTv.setVisibility(interimTranscript == null || interimTranscript.isEmpty() ? View.GONE : View.VISIBLE);
        }
        lastOriginal = (finalTranscript != null && !finalTranscript.isEmpty()) ? finalTranscript : full;
        showingAiResult = false;
        updateVoiceAiStatus("Original");
        updateCount(full, transcriptCountTv);
        saveDraft();
    }
    void syncTranscriptToUI() {
        cancelTextReveal();
        String full = getFullText();
        setEditorText(full);
        applySyncSideEffects(full);
    }
    static int commonPrefixLen(String a, String b) {
        int n = Math.min(a.length(), b.length()), i = 0;
        while (i < n && a.charAt(i) == b.charAt(i)) i++;
        return i;
    }
    /** Live partials appear with a smooth typing reveal instead of popping in all at once. */
    void syncTranscriptAnimated() {
        if (!animEnabled()) { syncTranscriptToUI(); return; }
        String full = getFullText();
        applySyncSideEffects(full);
        cancelTextReveal();
        int common = commonPrefixLen(displayedText, full);
        if (common >= full.length()) { setEditorText(full); return; }
        final String target = full;
        setEditorText(full.substring(0, common));
        int dur = (int) Math.min(450, Math.max(90, (full.length() - common) * 16L));
        textRevealAnim = ValueAnimator.ofInt(common, full.length());
        textRevealAnim.setDuration(dur);
        textRevealAnim.setInterpolator(new DecelerateInterpolator());
        textRevealAnim.addUpdateListener(a -> {
            int len = (Integer) a.getAnimatedValue();
            if (target.equals(displayedText)) return;
            setEditorText(target.substring(0, len));
        });
        textRevealAnim.start();
    }
    void handleSpeechError(int code) {
        // 6=timeout, 7=no match -> keep listening across pauses (restart)
        if (code == 6 || code == 7) {
            setMicUI("no-speech", null);
            if (stopRequested) { finishSpeechSession(); return; }
            if (shouldRestart) { restartRecognizerDelayed(); return; }
            finishSpeechSession();
            return;
        }
        String webCode; String msg;
        if (code == 9) { webCode = "not-allowed"; msg = "মাইক পারমিশন নেই"; }
        else if (code == 1 || code == 2) { webCode = "network"; msg = "নেটওয়ার্ক সমস্যা"; }
        else if (code == 3) { webCode = "audio-capture"; msg = "মাইক্রোফোন পাওয়া যায়নি"; }
        else if (code == 4) { webCode = "service-not-allowed"; msg = "মাইক পারমিশন ব্লক"; }
        else if (code == 10) { webCode = "language-not-supported"; msg = "ভয়েস সমস্যা (language-not-supported)"; }
        else { webCode = "error-" + code; msg = "ভয়েস সমস্যা (" + webCode + ")"; }
        boolean cloudFallback = "network".equals(webCode) || "service-not-allowed".equals(webCode) || "language-not-supported".equals(webCode);
        pendingAutoAI = false;
        shouldRestart = false;
        if (cloudFallback && store.hasApiKey()) { useCloud = true; msg = "AI ভয়েস মোড চালু হলো, আবার ট্যাপ করুন"; }
        if (stopRequested) { finishSpeechSession(); return; }
        showToast(msg, "error", 3200);
        setMicUI("error", msg);
        main.postDelayed(() -> { if (speechState == ST_ERROR) { setMicUI("idle", null); cleanupSpeech(false); } }, 2500);
    }
    void stopListening() {
        shouldRestart = false;
        stopRequested = true;
        if (forceFinishRunnable != null) main.removeCallbacks(forceFinishRunnable);
        forceFinishRunnable = () -> finishSpeechSession();
        main.postDelayed(forceFinishRunnable, 1200);
        try { if (recognizer != null) recognizer.stopListening(); else finishSpeechSession(); }
        catch (Exception e) { finishSpeechSession(); }
    }
    void finishSpeechSession() {
        if (sessionFinished) return;
        sessionFinished = true;
        cancelTextReveal();
        if (trailingSync != null) main.removeCallbacks(trailingSync);
        if (forceFinishRunnable != null) main.removeCallbacks(forceFinishRunnable);
        commitInterim();
        if (interimTv != null) interimTv.setVisibility(View.GONE);
        String fin = (finalTranscript != null && !finalTranscript.trim().isEmpty()) ? finalTranscript.trim() : getActiveText();
        setEditorText(fin);
        lastOriginal = fin;
        updateCount(fin, transcriptCountTv);
        saveDraft();
        setMicUI("idle", null);
        cleanupSpeech(false);
        // Live dictation receives text only from SpeechRecognizer — no audio is recorded,
        // so no voice-log entry is kept for it. Only actually recorded audio (record/upload
        // paths, which are sent to the model) is saved in Recent Voice.
        if (!pendingAutoAI || fin.isEmpty()) { pendingAutoAI = false; return; }
        pendingAutoAI = false;
        String targetCode = getActiveTargetLangCode();
        String[] targetMeta = Store.langMeta(targetCode);
        String micCode = getMicSpokenLangCode();
        boolean needsLangConvert = store.hasApiKey()
            && (!micCode.split("-")[0].equals(targetCode.split("-")[0]) || detectTextMismatch(fin, targetCode));
        if ("ai".equals(captureMode)) {
            final String tm = selectedTabMode;
            handleVoiceAI(tm, "", "original".equals(tm) ? "Bangla (বাংলা)" : targetMeta[2]);
        } else if ("original".equals(selectedTabMode)) {
            // Original mode contract: keep Bengali speech exact; translate non-Bengali speech to Bengali.
            if (detectTextMismatch(fin, "bn-BD") && store.hasApiKey()) handleVoiceAI("original", "", "Bangla (বাংলা)");
        } else if (needsLangConvert) {
            handleVoiceAI("translate", "", targetMeta[2]);
        }
    }
    boolean detectTextMismatch(String text, String targetCode) {
        boolean hasBangla = text.matches("(?s).*[\u0980-\u09FF].*");
        boolean isBanglaTarget = targetCode.startsWith("bn");
        String noSpace = text.replaceAll("\\s+", "");
        boolean asciiOnly = noSpace.matches("[\\x00-\\x7F]*");
        if (!isBanglaTarget && hasBangla) return true;
        return isBanglaTarget && asciiOnly && text.matches("(?s).*[a-zA-Z]{2,}.*");
    }
    void cleanupSpeech(boolean force) {
        shouldRestart = false;
        if (recognizer != null) { try { recognizer.cancel(); } catch (Exception ignored) {} try { recognizer.destroy(); } catch (Exception ignored) {} recognizer = null; }
        if (force) { sessionFinished = true; }
    }
    boolean ensureMicPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true;
        pendingMicStart = true;
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERM);
        float s = timerSeconds; // no-op keep
        return false;
    }

    void handleMicToggle() {
        if (ttsSpeaking) stopTts();
        if (kbOpenVoice) dismissKeyboardAndRestore();
        if (cloudOn || cloudBusy) { cloudToggle(); return; }
        boolean record = "record".equals(store.getSettings().optString("voiceMethod", "live"));
        if (speechState == ST_IDLE && (record || ((useCloud || !speechSupported()) && store.hasApiKey()))) {
            if (!ensureMicPermission()) return;
            if (requireApiKey()) cloudToggle();
            return;
        }
        if (speechState == ST_LISTENING) { playTone(440, 0.08f); stopListening(); return; }
        if (!speechSupported()) {
            if (store.hasApiKey() && requireApiKey()) { if (ensureMicPermission()) cloudToggle(); return; }
            showToast("ভয়েস সাপোর্ট নেই", "error");
            setMicUI("error", "ভয়েস সাপোর্ট নেই");
            return;
        }
        if (!ensureMicPermission()) return;
        pendingAutoAI = true;
        sessionFinished = false;
        stopRequested = false; shouldRestart = true;
        finalTranscript = transcriptEt == null ? "" : transcriptEt.getText().toString();
        interimTranscript = "";
        speechLang = getMicSpokenLangCode();
        playTone(660, 0.09f);
        setMicUI("requesting", null);
        startTimer(true);
        startListeningNow();
    }

    // ---------- record (cloud) mode ----------
    void cloudToggle() {
        if (cloudBusy) return;
        if (!cloudOn) {
            if (!ensureMicPermission()) return;
            if (!startRecorder()) { showToast("মাইক চালু করা যায়নি, পারমিশন দিন", "error", 3200); return; }
            cloudOn = true; recStartMs = System.currentTimeMillis();
            setMicUI("listening", null);
            if (micHint != null) micHint.setText("বলুন, শেষ হলে আবার ট্যাপ করুন");
            startTimer(true);
            startRecordAmplitudePolling();
            return;
        }
        cloudOn = false;
        stopRecordAmplitudePolling();
        File file = stopRecorderFile();
        setMicUI("idle", null);
        if (file == null || !file.exists() || file.length() == 0) return;
        cloudBusy = true;
        if (micHint != null) micHint.setText("লেখায় রূপান্তর হচ্ছে...");
        setProcessingUI(true);
        final long durMs = System.currentTimeMillis() - recStartMs;
        bg.execute(() -> {
            try {
                byte[] bytes = Store.readFile(file);
                String targetName = Store.langMeta(getActiveTargetLangCode())[2];
                final String text = Gemini.transcribeAudio(store, bytes, "audio/mp4", targetName);
                main.post(() -> {
                    String joined = getActiveText().isEmpty() ? text : (getActiveText() + " " + text);
                    setEditorText(joined);
                    lastOriginal = joined; showingAiResult = false;
                    finalTranscript = joined;
                    updateCount(joined, transcriptCountTv); saveDraft(); updateIdleCaption();
                    final String tm = selectedTabMode;
                    final String vlogId = "v_" + Long.toString(System.currentTimeMillis(), 36);
                    JSONObject entry = new JSONObject();
                    try {
                        entry.put("id", vlogId);
                        entry.put("duration", formatDuration((int) Math.round(durMs / 1000.0)));
                        entry.put("text", lastOriginal); entry.put("mode", "audio");
                        entry.put("createdAt", System.currentTimeMillis());
                    } catch (Exception ignored) {}
                    bg.execute(() -> {
                        store.voiceLogSave(entry, file);
                        main.post(() -> {
                            refreshVoiceLogBadge();
                            if ("ai".equals(captureMode)) {
                                handleVoiceAI(tm, "", "original".equals(tm) ? "Bangla (বাংলা)" : Store.langMeta(getActiveTargetLangCode())[2], out -> {
                                    if (out != null && !out.isEmpty()) store.voiceLogUpdateText(vlogId, out, tm);
                                });
                            }
                        });
                    });
                });
            } catch (Exception e) {
                main.post(() -> { showToast("রূপান্তর হয়নি, API Key ও ইন্টারনেট দেখুন", "error", 3500); updateIdleCaption(); });
            } finally {
                main.post(() -> { cloudBusy = false; setProcessingUI(false); });
            }
        });
    }
    boolean startRecorder() {
        try {
            File dir = new File(getCacheDir(), "recordings"); if (!dir.exists()) dir.mkdirs();
            recorderFile = new File(dir, "rec_" + System.currentTimeMillis() + ".m4a");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setOutputFile(recorderFile.getAbsolutePath());
            recorder.prepare(); recorder.start();
            return true;
        } catch (Exception e) { stopRecorderCancel(); return false; }
    }
    File stopRecorderFile() {
        if (recorder == null) return recorderFile;
        try { recorder.stop(); } catch (Exception ignored) {}
        try { recorder.reset(); recorder.release(); } catch (Exception ignored) {}
        recorder = null;
        return recorderFile;
    }
    void stopRecorderCancel() {
        if (recorder != null) { try { recorder.stop(); } catch (Exception ignored) {} try { recorder.release(); } catch (Exception ignored) {} recorder = null; }
    }

    // ---------- audio upload ----------
    void pickAudio() {
        if (kbOpenVoice) dismissKeyboardAndRestore();
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            startActivityForResult(i, REQ_AUDIO);
        } catch (Exception e) { showToast("অডিও পাওয়া যায়নি", "error"); }
    }
    void handleAudioUri(Uri uri) {
        bg.execute(() -> {
            String name = "audio";
            long size = -1;
            try {
                Cursor c = getContentResolver().query(uri, null, null, null, null);
                if (c != null && c.moveToFirst()) {
                    int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int si = c.getColumnIndex(OpenableColumns.SIZE);
                    if (ni >= 0) name = c.getString(ni);
                    if (si >= 0) size = c.getLong(si);
                }
                if (c != null) c.close();
            } catch (Exception ignored) {}
            final String fileName = name;
            if (size > 20L * 1024 * 1024) { main.post(() -> showToast("ফাইল ২০ MB-এর নিচে হতে হবে", "error")); return; }
            main.post(() -> {
                uploadBtn.setAlpha(0.5f);
                aiLoadingBox.setVisibility(View.VISIBLE);
                aiLoadingText.setText("অডিও প্রসেস হচ্ছে...");
                if (micHalo != null) setProcessingUI(true);
            });
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("no stream");
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                    if (bos.size() > 20 * 1024 * 1024) { in.close(); main.post(() -> showToast("ফাইল ২০ MB-এর নিচে হতে হবে", "error")); cleanupUploadUI(); return; }
                }
                in.close();
                byte[] bytes = bos.toByteArray();
                String mime = getContentResolver().getType(uri);
                if (mime == null || mime.isEmpty()) {
                    String ext = "";
                    int dot = fileName.lastIndexOf('.');
                    if (dot >= 0) ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
                    if (ext.equals("mp3")) mime = "audio/mpeg";
                    else if (ext.equals("wav")) mime = "audio/wav";
                    else if (ext.equals("m4a")) mime = "audio/mp4";
                    else if (ext.equals("ogg")) mime = "audio/ogg";
                    else if (ext.equals("webm")) mime = "audio/webm";
                    else if (ext.equals("aac")) mime = "audio/aac";
                    else if (ext.equals("flac")) mime = "audio/flac";
                    else if (ext.equals("amr")) mime = "audio/amr";
                    else mime = "audio/mp3";
                }
                final byte[] audioBytes = bytes;
                final String useMime = mime;
                String[] targetMeta = Store.langMeta(getActiveTargetLangCode());
                String text = Gemini.transcribeAudio(store, audioBytes, useMime, targetMeta[2]);
                boolean originalToBengali = "original".equals(selectedTabMode)
                    && detectTextMismatch(text, "bn-BD") && store.hasApiKey();
                boolean aiMode = "ai".equals(captureMode) || originalToBengali;
                String displayText = text;
                if (aiMode) {
                    lastOriginal = text;
                    displayText = Gemini.processText(store, text, selectedTabMode, "",
                        "original".equals(selectedTabMode) ? "Bangla (বাংলা)" : targetMeta[2]);
                }
                final String finalText = displayText;
                final String transcribed = text;
                main.post(() -> {
                    if (aiMode) { showingAiResult = true; updateVoiceAiStatus("✨ " + modeLabel(selectedTabMode)); }
                    else { showingAiResult = false; updateVoiceAiStatus("🎵 অডিও (" + targetMeta[1] + ")"); }
                    setEditorText(finalText);
                    finalTranscript = finalText;
                    updateCount(finalText, transcriptCountTv);
                    saveDraft(); playSuccessChime();
                    // save voice log with a temp copy
                    bg.execute(() -> {
                        try {
                            String ext = ".m4a";
                            int dot = fileName.lastIndexOf('.');
                            if (dot >= 0) ext = fileName.substring(dot);
                            File tmp = new File(getCacheDir(), "upload_" + System.currentTimeMillis() + ext);
                            FileOutputStream fos = new FileOutputStream(tmp); fos.write(audioBytes); fos.close();
                            JSONObject entry = new JSONObject();
                            entry.put("id", "v_" + Long.toString(System.currentTimeMillis(), 36));
                            entry.put("duration", ""); entry.put("text", finalText); entry.put("mode", "audio");
                            entry.put("createdAt", System.currentTimeMillis());
                            store.voiceLogSave(entry, tmp);
                            tmp.delete();
                        } catch (Exception ignored) {}
                        main.post(MainActivity.this::refreshVoiceLogBadge);
                    });
                    if (store.getSettings().optBoolean("autoSave", true)) {
                        saveHistoryItem(fileName, finalText, "audio", targetMeta[0]);
                    }
                    cleanupUploadUI();
                });
            } catch (Exception e) {
                main.post(() -> { showToast(Gemini.normalizeGeminiError(e), "error", 3800); cleanupUploadUI(); });
            }
        });
    }
    void cleanupUploadUI() {
        if (uploadBtn != null) uploadBtn.setAlpha(1f);
        if (aiLoadingBox != null) aiLoadingBox.setVisibility(View.GONE);
        setProcessingUI(false);
    }

    // ---------- AI processing ----------
    interface AiCb { void done(String result); }
    void processWithAI(String text, String mode, String custom, String targetLangName, boolean toEditor, boolean toTools, AiCb cb) {
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) { showToast("টেক্সট খালি", "error"); if (cb != null) cb.done(null); return; }
        if (!requireApiKey() || isProcessing) { if (cb != null) cb.done(null); return; }
        isProcessing = true; lastMode = mode;
        if (toEditor) {
            aiLoadingBox.setVisibility(View.VISIBLE);
            aiLoadingText.setText("প্রসেস হচ্ছে...");
            setProcessingUI(true);
            setAiButtonEnabled(false);
        }
        if (toTools) {
            toolsLoadingBox.setVisibility(View.VISIBLE);
            toolsResultLabel.setText(modeLabel(mode) + " প্রসেস হচ্ছে...");
            setAiButtonEnabled(false);
        }
        bg.execute(() -> {
            try {
                final String result = Gemini.processText(store, clean, mode, custom, targetLangName);
                main.post(() -> {
                    isProcessing = false;
                    aiLoadingBox.setVisibility(View.GONE); toolsLoadingBox.setVisibility(View.GONE);
                    setProcessingUI(false); setAiButtonEnabled(true);
                    if (toTools) {
                        setToolsOutput(result);
                        toolsResultLabel.setText(modeLabel(mode));
                    } else { lastOutput = result; outputCompat = result; }
                    if (toEditor) {
                        showingAiResult = true;
                        setEditorText(result);
                        finalTranscript = result;
                        updateCount(result, transcriptCountTv);
                        updateVoiceAiStatus("✨ " + modeLabel(mode));
                    }
                    saveDraft(); playSuccessChime();
                    if (store.getSettings().optBoolean("autoSave", true))
                        saveHistoryItem(clean, result, mode, getActiveTargetLangCode());
                    if (cb != null) cb.done(result);
                });
            } catch (Exception e) {
                final String msg = Gemini.normalizeGeminiError(e);
                main.post(() -> {
                    isProcessing = false;
                    aiLoadingBox.setVisibility(View.GONE); toolsLoadingBox.setVisibility(View.GONE);
                    setProcessingUI(false); setAiButtonEnabled(true);
                    showToast(msg, "error", 4000);
                    if (toTools) toolsResultLabel.setText(msg);
                    if (cb != null) cb.done(null);
                });
            }
        });
    }
    void setAiButtonEnabled(boolean enabled) {
        View b = voiceV == null ? null : findByTag(voiceV, "aiProcessBtn");
        if (b != null) { b.setEnabled(enabled); b.setAlpha(enabled ? 1f : 0.6f); }
    }
    View findByTag(View v, Object tag) {
        if (tag.equals(v.getTag())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View r = findByTag(g.getChildAt(i), tag); if (r != null) return r; }
        }
        return null;
    }
    void setToolsOutput(String t) {
        if (toolsOutputEt == null) return;
        int len = toolsCountTv == null ? 0 : 0;
        toolsOutputEt.setText(t);
        updateCount(t, toolsCountTv);
    }
    void handleVoiceAI(String mode, String custom, String targetLangName) {
        handleVoiceAI(mode, custom, targetLangName, null);
    }
    void handleVoiceAI(String mode, String custom, String targetLangName, AiCb cb) {
        String current = getActiveText();
        if (current.isEmpty()) { showToast("টেক্সট লিখুন বা বলুন", "error"); if (transcriptEt != null) transcriptEt.requestFocus(); if (cb != null) cb.done(null); return; }
        if (!showingAiResult || lastOriginal == null || lastOriginal.isEmpty()) lastOriginal = current;
        processModeCompat = mode;
        processWithAI(lastOriginal, mode, custom, targetLangName, true, false, cb);
    }
    void handleToolRun(String mode, String custom) {
        String text = getActiveText();
        if (text.isEmpty()) { showToast("হোম পেজে টেক্সট নেই", "error"); return; }
        if ("custom".equals(mode) && (custom == null || custom.trim().isEmpty())) { showToast("নির্দেশনা লিখুন", "error"); if (toolsCustomEt != null) toolsCustomEt.requestFocus(); return; }
        lastOriginal = text;
        processWithAI(text, mode, custom, "", false, true, null);
    }
    void saveHistoryItem(String original, String output, String mode, String language) {
        String o = original == null ? "" : original.trim();
        String ou = output == null ? "" : output.trim();
        if (ou.isEmpty() && o.isEmpty()) return;
        JSONObject item = new JSONObject();
        try {
            item.put("id", Store.makeId()); item.put("original", o); item.put("output", ou);
            item.put("mode", mode == null || mode.isEmpty() ? "organize" : mode);
            item.put("language", language == null || language.isEmpty() ? getActiveTargetLangCode() : language);
            item.put("createdAt", System.currentTimeMillis()); item.put("favorite", false);
        } catch (Exception ignored) {}
        store.dbPut(item);
        if ("history".equals(currentView)) loadHistory();
    }

    // ---------- mode segment / language ----------
    void segModeSet(String mode) {
        store.lsSet("sw_tab_mode", mode == null ? "professional" : mode);
        if (modeSeg == null) return;
        int idx = "original".equals(mode) ? 0 : "professional".equals(mode) ? 1 : "grammar".equals(mode) ? 2 : -1;
        segSilent = true; modeSeg.setActive(idx, true); segSilent = false;
    }
    void onModeSegment(int idx) {
        if (kbOpenVoice) dismissKeyboardAndRestore();
        String mode = idx == 0 ? "original" : idx == 1 ? "professional" : "grammar";
        selectedTabMode = mode;
        if (speechState == ST_IDLE) updateIdleCaption();
        if ("original".equals(mode)) { restoreOriginalInEditor(); return; }
        if (!getActiveText().isEmpty()) handleVoiceAI(mode, "", Store.langMeta(getActiveTargetLangCode())[2]);
        else updateVoiceAiStatus("professional".equals(mode) ? "Refine" : "Learner");
    }
    void restoreOriginalInEditor() {
        selectedTabMode = "original"; segModeSet("original"); updateIdleCaption();
        String source = (lastOriginal == null || lastOriginal.trim().isEmpty()) ? getActiveText() : lastOriginal;
        if (source == null || source.trim().isEmpty()) { updateVoiceAiStatus("Original • বাংলা"); return; }
        // User-requested behavior: Original mode keeps Bengali exactly; non-Bengali is translated to Bengali.
        lastOriginal = source;
        handleVoiceAI("original", "", "Bangla (বাংলা)");
    }
    void instantClearEditor() {
        setEditorText("");
        lastOriginal = ""; lastOutput = ""; outputCompat = ""; showingAiResult = false;
        finalTranscript = ""; interimTranscript = "";
        if (interimTv != null) interimTv.setVisibility(View.GONE);
        updateVoiceAiStatus("Original");
        updateCount("", transcriptCountTv);
        saveDraft();
    }
    void onLangSlot(int slot) {
        store.lsSet("sw_active_slot", String.valueOf(slot));
        JSONObject p = new JSONObject();
        try { p.put("activeSlot", slot); } catch (Exception ignored) {}
        store.saveSettings(p);
        syncHomeLanguageButtons(); updateIdleCaption();
        if (!getActiveText().isEmpty() && store.hasApiKey())
            handleVoiceAI("translate", "", Store.langMeta(getActiveTargetLangCode())[2]);
    }

    // ---------- auth / cloud sync ----------
    void signedOutFlow() {
        userUid = ""; userName = ""; userEmail = "";
        updateAvatar();
        if (store.getOnboarded()) { setAuthMode("login"); showScreen("auth"); }
        else showScreen("welcome");
    }
    void onAuthUser(String uid, String email, String name) {
        userUid = uid == null ? "" : uid; userEmail = email == null ? "" : email;
        userName = (name == null || name.isEmpty()) ? (userEmail.isEmpty() ? "User" : userEmail.split("@")[0]) : name;
        store.setOnboarded(true);
        updateAvatar();
        showScreen("app"); showView(currentView == null ? "voice" : currentView);
        syncFromCloud();
        fetchNotificationsRemote();
    }
    void updateAvatar() {
        // web avatar is a fixed cartoon SVG for every user (now avatar_face vector) — nothing to update
    }
    void syncFromCloud() {
        if (userUid.isEmpty() || !fb.isLoggedIn()) return;
        final String uid = userUid;
        fb.execute(() -> {
            boolean isDiff = false;
            try {
                String prevUid = store.getLastUid();
                isDiff = !prevUid.isEmpty() && !prevUid.equals(uid);
                store.setLastUid(uid);
                if (isDiff) {
                    store.saveApiKeys(new ArrayList<>(), true);
                    store.setActiveApiKey("", true);
                    store.lsDel(Store.K_DRAFT);
                    store.dbClear(true);
                    store.voiceLogClear(true);
                }
                JSONObject profile = new JSONObject();
                profile.put("name", userName.isEmpty() ? (userEmail.isEmpty() ? "User" : userEmail.split("@")[0]) : userName);
                profile.put("email", userEmail); profile.put("updatedAt", System.currentTimeMillis());
                try { fb.putSync("users/" + uid + "/profile", profile); } catch (Exception ignored) {}
                Object raw = fb.getSync("users/" + uid);
                JSONObject data = raw instanceof JSONObject ? (JSONObject) raw : new JSONObject();
                store.cloudReady = true; store.cloudReadyUid = uid;
                Object settingsO = data.opt("settings");
                if (settingsO instanceof JSONObject) store.saveSettings((JSONObject) settingsO, true);
                else store.saveSettings(new JSONObject(), false);
                List<JSONObject> localKeys = isDiff ? new ArrayList<>() : store.getApiKeys();
                List<JSONObject> remoteKeys = Store.arrayLike(data.opt("apiKeys"));
                List<JSONObject> keys = Store.mergeById(localKeys, remoteKeys);
                if (!keys.isEmpty()) {
                    store.saveApiKeys(keys, true);
                    JSONArray keysArr = new JSONArray();
                    for (JSONObject k : keys) keysArr.put(k);
                    store.fbWrite("apiKeys", keysArr);
                    String act = data.optString("activeApiId");
                    if (act.isEmpty()) act = store.getActiveApiId();
                    if (act.isEmpty()) act = keys.get(0).optString("id");
                    store.setActiveApiKey(act, true);
                    // fbWrite activeApiId through generic path
                    fb.writeAsync("activeApiId", act);
                }
                Object draftO = data.opt("draft");
                if (draftO instanceof JSONObject) store.lsSet(Store.K_DRAFT, draftO.toString());
                List<JSONObject> remoteHist = Store.arrayLike(data.opt("history"));
                java.util.Set<String> remoteHistIds = new java.util.HashSet<>();
                for (JSONObject it : remoteHist) if (it != null && !it.optString("id").isEmpty()) remoteHistIds.add(it.optString("id"));
                store.dbPutAll(remoteHist, true);
                if (!isDiff) {
                    for (JSONObject local : store.dbGetAll())
                        if (!remoteHistIds.contains(local.optString("id"))) {
                            try { fb.putSync("users/" + uid + "/history/" + local.optString("id"), local); } catch (Exception ignored) {}
                        }
                }
                List<JSONObject> remoteLogs = Store.arrayLike(data.opt("voiceLogs"));
                Collections.sort(remoteLogs, (a, b) -> Long.compare(b.optLong("createdAt"), a.optLong("createdAt")));
                if (remoteLogs.size() > 10) remoteLogs = remoteLogs.subList(0, 10);
                for (JSONObject vl : remoteLogs) {
                    if (vl == null || vl.optString("id").isEmpty()) continue;
                    byte[] audio = Store.decodeDataUrl(vl.optString("audioDataUrl"));
                    File tmp = null;
                    if (audio != null && audio.length > 0) {
                        tmp = new File(getCacheDir(), "remote_vl_" + vl.optString("id") + ".m4a");
                        Store.writeFile(tmp, audio);
                    }
                    JSONObject entry = new JSONObject();
                    entry.put("id", vl.optString("id")); entry.put("duration", vl.optString("duration"));
                    entry.put("text", vl.optString("text")); entry.put("mode", vl.optString("mode", "live"));
                    entry.put("createdAt", vl.optLong("createdAt", System.currentTimeMillis()));
                    store.voiceLogSaveRemote(entry, tmp);
                    if (tmp != null) tmp.delete();
                }
            } catch (Exception e) {
                // retry on next resume (online listener equivalent)
                store.cloudReady = false;
            }
            main.post(() -> {
                if (currentScreen == null) return;
                applySettings(); refreshApiStatus(); restoreDraft(); refreshVoiceLogBadge();
                if ("history".equals(currentView)) loadHistory();
                if ("settings".equals(currentView)) refreshSettingsUI();
                syncHomeLanguageButtons();
            });
        });
    }
    void fetchNotificationsRemote() {
        if (!fb.isLoggedIn()) return;
        fb.fetchNotifications(new FirebaseClient.SaturCb() {
            public void ok(Object v) {
                List<JSONObject> remote = FirebaseClient.notifList(v);
                if (remote.isEmpty() && !(v instanceof JSONObject)) return;
                java.util.Map<String, Boolean> readMap = new java.util.HashMap<>();
                for (JSONObject n : store.getNotifications()) readMap.put(n.optString("id"), n.optBoolean("read"));
                for (JSONObject n : remote) {
                    try { n.put("read", readMap.containsKey(n.optString("id")) ? readMap.get(n.optString("id")) : false); } catch (Exception ignored) {}
                }
                store.setNotifications(remote);
                refreshNotificationBadge();
            }
            public void err() {}
        });
    }
    void refreshNotificationBadge() {
        if (notifDot == null) return;
        boolean show = false;
        for (JSONObject n : store.getNotifications()) if (!n.optBoolean("read")) show = true;
        notifDot.setVisibility(show ? View.VISIBLE : View.GONE);
    }
    void refreshVoiceLogBadge() {
        if (waveDot != null) waveDot.setVisibility(store.voiceLogGetAll().isEmpty() ? View.GONE : View.VISIBLE);
    }
    void doLogout() {
        fb.signOut();
        store.cloudReady = false;
        userUid = ""; userName = ""; userEmail = "";
        updateAvatar();
        showToast("লগআউট হয়েছে", "info");
        if (store.getOnboarded()) { setAuthMode("login"); showScreen("auth"); }
        else showScreen("welcome");
    }

    // ---------- sheets & dialogs ----------
    Dialog makeSheet(String title, View content, View... headerActions) {
        Dialog d = new Dialog(this, R.style.SheetTheme);
        openDialog = d;
        LinearLayout rootL = new LinearLayout(this); rootL.setOrientation(LinearLayout.VERTICAL);
        rootL.setBackground(ui.sheetBg());
        rootL.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(22));
        View handle = new View(this);
        handle.setBackground(ui.round(ui.BORDER, 999));
        LinearLayout hl = new LinearLayout(this); hl.setGravity(Gravity.CENTER); hl.addView(handle);
        handle.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(42), ui.dp(5)));
        rootL.addView(hl);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = ui.txt(title, 17, ui.TEXT, ui.fBold);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(t);
        for (View a : headerActions) head.addView(a);
        ImageButton close = ui.plainIcon(R.drawable.i_close, ui.MUTED, 38);
        close.setContentDescription("বন্ধ করুন");
        close.setOnClickListener(v -> d.dismiss());
        head.addView(close);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = ui.dp(14); headLp.bottomMargin = ui.dp(12); head.setLayoutParams(headLp);
        rootL.addView(head);
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        rootL.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.post(() -> {
            int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.72f);
            if (content.getHeight() > maxH) {
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) sv.getLayoutParams();
                p.height = maxH;
                sv.setLayoutParams(p);
            }
        });
        d.setContentView(rootL);
        Window w = d.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams wp = w.getAttributes();
            wp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            wp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            w.setAttributes(wp);
            w.setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.setCanceledOnTouchOutside(true);
        d.setOnDismissListener(dialog -> { if (openDialog == d) openDialog = null; stopAudioPlayback(); });
        return d;
    }
    interface ConfirmCb { void onResult(boolean ok); }
    void confirmModal(String title, String body, String confirmText, ConfirmCb cb) {
        Dialog d = new Dialog(this, R.style.ModalTheme);
        openDialog = d;
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(ui.roundStroke(ui.SURFACE, 22, ui.BORDER));
        col.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(18));
        FrameLayout ico = new FrameLayout(this);
        ico.setBackground(ui.round(ui.dark ? 0x33DC2626 : 0xFFFEF2F2, 15));
        ico.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(50), ui.dp(50)));
        LinearLayout icoWrap = new LinearLayout(this); icoWrap.setGravity(Gravity.CENTER); icoWrap.addView(ico);
        ImageView alert = ui.iconView(R.drawable.i_alert, ui.dark ? 0xFFFCA5A5 : ui.ERRORC, 24);
        alert.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER));
        ico.addView(alert);
        col.addView(icoWrap);
        TextView t = ui.txt(title, 18, ui.TEXT, ui.fBold); t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = ui.dp(12); t.setLayoutParams(tlp); col.addView(t);
        TextView b = ui.txt(body, 13.5f, ui.MUTED, ui.fReg); b.setGravity(Gravity.CENTER); b.setLineSpacing(0, 1.35f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = ui.dp(6); b.setLayoutParams(blp); col.addView(b);
        LinearLayout actions = new LinearLayout(this); actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = ui.softBtn("বাতিল");
        cancel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cancel.setOnClickListener(v -> { d.dismiss(); cb.onResult(false); });
        actions.addView(cancel);
        TextView okBtn = ui.txt(confirmText, 14.5f, 0xFFFCA5A5, ui.fBold);
        okBtn.setGravity(Gravity.CENTER); okBtn.setBackground(ui.roundStroke(0xFF3A2224, 14, 0xFF5C3034));
        okBtn.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        olp.leftMargin = ui.dp(10); okBtn.setLayoutParams(olp);
        okBtn.setOnClickListener(v -> { d.dismiss(); cb.onResult(true); });
        actions.addView(okBtn);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = ui.dp(16); actions.setLayoutParams(alp);
        col.addView(actions);
        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams wp = w.getAttributes();
            wp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.86f);
            wp.gravity = Gravity.CENTER;
            w.setAttributes(wp);
        }
        d.setCanceledOnTouchOutside(true);
        d.setOnCancelListener(dialog -> cb.onResult(false));
        d.setOnDismissListener(dialog -> { if (openDialog == d) openDialog = null; });
        d.show();
    }
    void openProfileSheet() {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView av = new ImageView(this);
        av.setImageResource(R.drawable.avatar_face);
        av.setScaleType(ImageView.ScaleType.FIT_CENTER);
        av.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
        col.addView(av);
        TextView nm = ui.txt(userName.isEmpty() ? "User" : userName, 18, ui.TEXT, ui.fBold); nm.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = ui.dp(10); nm.setLayoutParams(nlp); col.addView(nm);
        TextView em = ui.txt(userEmail.isEmpty() ? "—" : userEmail, 13, ui.MUTED, ui.fReg); em.setGravity(Gravity.CENTER);
        col.addView(em);
        TextView sync = pill("● Firebase Synced", ui.dark ? 0x2E16A34A : 0xFFECFDF5, ui.dark ? 0xFF86EFAC : 0xFF15803D, 11);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = ui.dp(8); sync.setLayoutParams(slp); col.addView(sync);
        View heroDiv = ui.divider();
        LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1)));
        hdLp.topMargin = ui.dp(14); hdLp.bottomMargin = ui.dp(14); heroDiv.setLayoutParams(hdLp);
        col.addView(heroDiv);
        LinearLayout stats = new LinearLayout(this); stats.setOrientation(LinearLayout.HORIZONTAL);
        JSONObject active = store.getActiveApiKeyObj();
        stats.addView(statBox(String.valueOf(store.getApiKeys().size()), "মোট API Key"));
        View gap = new View(this); gap.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(10), 1)); stats.addView(gap);
        stats.addView(statBox(active != null ? active.optString("name") : "নেই", "অ্যাক্টিভ কী"));
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stats.setLayoutParams(stlp);
        col.addView(stats);
        TextView manage = ui.secondaryBtn("API Keys ম্যানেজ করুন");
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46));
        mlp.topMargin = ui.dp(14); manage.setLayoutParams(mlp);
        Dialog[] holder = new Dialog[1];
        manage.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); openApiSetup(true); });
        col.addView(manage);
        TextView logout = ui.txt("লগআউট", 14.5f, 0xFFFCA5A5, ui.fBold);
        logout.setGravity(Gravity.CENTER);
        logout.setBackground(ui.roundStroke(0xFF3A2224, 14, 0xFF5C3034));
        logout.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        LinearLayout.LayoutParams lolp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46));
        lolp.topMargin = ui.dp(9); logout.setLayoutParams(lolp);
        logout.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); doLogout(); });
        col.addView(logout);
        Dialog d = makeSheet("প্রোফাইল", col);
        holder[0] = d;
        d.show();
    }
    View statBox(String value, String label) {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setBackground(ui.roundStroke(ui.SURFACE2, 15, ui.BORDER));
        col.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = ui.txt(value, 17, ui.PRIMARY, ui.fBold); v.setGravity(Gravity.CENTER); col.addView(v);
        TextView l = ui.txt(label, 11.5f, ui.MUTED, ui.fSemi); l.setGravity(Gravity.CENTER); col.addView(l);
        return col;
    }
    void openModelPicker() {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        TextView refresh = ui.secondaryBtn("লাইভ লোড");
        refresh.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        Dialog d = makeSheet("মডেল সিলেক্ট করুন", col, refresh);
        renderModelList(col, d);
        refresh.setOnClickListener(v -> {
            String key = apiKeyEt == null ? "" : apiKeyEt.getText().toString().trim();
            if (key.isEmpty()) key = store.getApiKey();
            if (key.isEmpty()) { showToast("আগে API Key লিখুন", "error"); return; }
            final String useKey = key;
            refresh.setText("লোড হচ্ছে..."); refresh.setEnabled(false);
            bg.execute(() -> {
                List<String> live = Gemini.listAvailableModels(store, useKey);
                main.post(() -> {
                    refresh.setText("লাইভ লোড"); refresh.setEnabled(true);
                    if (!live.isEmpty()) {
                        availableModels = live;
                        renderModelList(col, d);
                        showToast(live.size() + "টি মডেল পাওয়া গেছে", "success");
                    } else showToast("অতিরিক্ত মডেল পাওয়া যায়নি", "info");
                });
            });
        });
        d.show();
    }
    void renderModelList(LinearLayout col, Dialog d) {
        col.removeAllViews();
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        Collections.addAll(set, Store.DEFAULT_FREE_MODELS);
        set.addAll(availableModels);
        for (final String m : set) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
            boolean active = m.equals(selectedModel);
            row.setBackground(ui.roundStroke(active ? ui.PRIMARY_SOFT : ui.SURFACE2, 14, active ? 0xFF3B82F6 : ui.BORDER, 1.5f));
            row.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
            TextView name = ui.txt(m, 14, ui.TEXT, ui.fSemi);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(name);
            if (active) row.addView(pill("Selected", ui.PRIMARY, 0xFFFFFFFF, 10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = ui.dp(8); row.setLayoutParams(rlp);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                selectedModel = m;
                if (selectedModelTv != null) selectedModelTv.setText(m);
                d.dismiss();
            });
            col.addView(row);
        }
    }
    void openNotificationsSheet() {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        List<JSONObject> notifs = store.getNotifications();
        if (notifs.isEmpty()) {
            TextView e = ui.txt("কোনো নতুন নোটিফিকেশন নেই", 14, ui.MUTED, ui.fReg);
            e.setGravity(Gravity.CENTER); e.setPadding(0, ui.dp(18), 0, ui.dp(18));
            col.addView(e);
        } else {
            for (JSONObject n : notifs) {
                LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL);
                item.setBackground(ui.roundStroke(ui.SURFACE2, 14, ui.BORDER));
                item.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
                item.addView(ui.txt(n.optString("title", "নোটিফিকেশন"), 13.5f, ui.TEXT, ui.fBold));
                String msg = n.optString("message");
                if (!msg.isEmpty()) {
                    TextView m = ui.txt(msg, 12.5f, ui.MUTED, ui.fReg);
                    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    mlp.topMargin = ui.dp(4); m.setLayoutParams(mlp); item.addView(m);
                }
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.bottomMargin = ui.dp(10); item.setLayoutParams(ilp);
                col.addView(item);
            }
            store.markAllNotificationsRead();
            refreshNotificationBadge();
        }
        Dialog d = makeSheet("নোটিফিকেশন", col);
        d.show();
        fetchNotificationsRemote();
    }
    void openAiSheet() {
        if (getActiveText().isEmpty()) { showToast("আগে বলুন বা লিখুন", "error"); if (transcriptEt != null) transcriptEt.requestFocus(); return; }
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        Object[][] modes = {
            {"professional", "Refine", "গুছানো লেখা", R.drawable.i_sparkle_s},
            {"prompt", "Prompt Maker", "AI প্রম্পট", R.drawable.i_prompt},
            {"organize", "Organize", "পরিষ্কার প্যারা", R.drawable.i_lines},
            {"grammar", "Learner", "ব্যাকরণ ঠিক", R.drawable.i_checkfile},
            {"translate-en", "English", "ইংরেজি অনুবাদ", R.drawable.i_globe_s},
            {"translate-bn", "বাংলা", "বাংলা অনুবাদ", R.drawable.i_lang},
            {"shorten", "Shorten", "সংক্ষিপ্ত", R.drawable.i_minus},
            {"summarize", "Summarize", "সারসংক্ষেপ", R.drawable.i_file},
        };
        Dialog[] holder = new Dialog[1];
        for (int i = 0; i < modes.length; i += 2) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + 2, modes.length); j++) {
                final String mode = (String) modes[j][0];
                LinearLayout opt = new LinearLayout(this); opt.setOrientation(LinearLayout.HORIZONTAL); opt.setGravity(Gravity.CENTER_VERTICAL);
                opt.setBackground(ui.roundStroke(ui.SURFACE2, 14, ui.BORDER));
                opt.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j == i) olp.rightMargin = ui.dp(9);
                opt.setLayoutParams(olp);
                FrameLayout ico = new FrameLayout(this);
                ico.setBackground(ui.round(ui.PRIMARY_SOFT, 10));
                ico.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
                ImageView iv = ui.iconView((Integer) modes[j][3], ui.PRIMARY, 17);
                iv.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(17), ui.dp(17), Gravity.CENTER));
                ico.addView(iv);
                opt.addView(ico);
                LinearLayout txts = new LinearLayout(this); txts.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tlp.leftMargin = ui.dp(10); txts.setLayoutParams(tlp);
                txts.addView(ui.txt(modeLabel(mode), 13.5f, ui.TEXT, ui.fBold));
                txts.addView(ui.txt((String) modes[j][2], 11, ui.MUTED, ui.fReg));
                opt.addView(txts);
                opt.setClickable(true);
                opt.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    if ("professional".equals(mode) || "grammar".equals(mode)) { selectedTabMode = mode; segModeSet(mode); }
                    handleVoiceAI(mode, "", "");
                });
                row.addView(opt);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = ui.dp(9); row.setLayoutParams(rlp);
            col.addView(row);
        }
        col.addView(dividerWithMargin(3));
        TextView cl = ui.label("কাস্টম নির্দেশনা");
        LinearLayout.LayoutParams cllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cllp.topMargin = ui.dp(12); cllp.bottomMargin = ui.dp(6); cl.setLayoutParams(cllp);
        col.addView(cl);
        LinearLayout crow = new LinearLayout(this); crow.setOrientation(LinearLayout.HORIZONTAL);
        EditText customEt = ui.input("নির্দেশনা লিখুন...", android.text.InputType.TYPE_CLASS_TEXT);
        customEt.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(42), 1f));
        crow.addView(customEt);
        TextView runBtn = ui.primaryBtn("চালান");
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(42));
        rblp.leftMargin = ui.dp(8); runBtn.setLayoutParams(rblp);
        runBtn.setOnClickListener(v -> {
            String instr = customEt.getText().toString().trim();
            if (instr.isEmpty()) { showToast("নির্দেশনা লিখুন", "error"); customEt.requestFocus(); return; }
            if (holder[0] != null) holder[0].dismiss();
            handleVoiceAI("custom", instr, "");
        });
        crow.addView(runBtn);
        col.addView(crow);
        Dialog d = makeSheet("AI রূপান্তর", col);
        holder[0] = d;
        d.show();
    }
    void openVoiceLogsPopup() {
        stopAudioPlayback();
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        List<JSONObject> logs = store.voiceLogGetAll();
        TextView clearBtn = ui.dangerPill("সব মুছুন");
        Dialog[] holder = new Dialog[1];
        clearBtn.setOnClickListener(v -> {
            store.voiceLogClear();
            refreshVoiceLogBadge();
            if (holder[0] != null) holder[0].dismiss();
            openVoiceLogsPopup();
        });
        if (logs.isEmpty()) {
            TextView e = ui.txt("কোনো সাম্প্রতিক ভয়েস অ্যাক্টিভিটি নেই", 14, ui.MUTED, ui.fReg);
            e.setGravity(Gravity.CENTER); e.setPadding(0, ui.dp(18), 0, ui.dp(18));
            col.addView(e);
        } else {
            for (final JSONObject log : logs.subList(0, Math.min(10, logs.size()))) {
                col.addView(voiceLogCard(log, () -> { if (holder[0] != null) holder[0].dismiss(); }));
            }
        }
        Dialog d = makeSheet("সাম্প্রতিক ভয়েস (১০টি)", col, clearBtn);
        holder[0] = d;
        d.show();
    }
    TextView vlogBtn(String s) {
        TextView b = ui.txt(s, 12, ui.TEXT, ui.fBold);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ui.roundStroke(ui.SURFACE, 9, ui.BORDER));
        b.setPadding(ui.dp(11), 0, ui.dp(11), 0);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(30)));
        b.setClickable(true);
        return b;
    }
    View voiceLogCard(final JSONObject log, Runnable afterUse) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.roundStroke(ui.SURFACE2, 16, ui.BORDER));
        card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = ui.dp(8); card.setLayoutParams(clp);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView vlogBadge = pill(modeLabel(log.optString("mode", "live")), ui.PRIMARY_SOFT, ui.PRIMARY, 10.5f);
        vlogBadge.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
        head.addView(vlogBadge);
        TextView meta = ui.txt(formatDateBn(log.optLong("createdAt")) + (log.optString("duration").isEmpty() ? "" : " • " + log.optString("duration")), 11.5f, ui.MUTED, ui.fReg);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = ui.dp(8); meta.setLayoutParams(mlp); head.addView(meta);
        card.addView(head);
        final String fname = log.optString("audioFile");
        final File audioFile = fname.isEmpty() ? null : new File(store.vlogDir(), fname);
        if (audioFile != null && audioFile.exists()) {
            LinearLayout prow = new LinearLayout(this); prow.setOrientation(LinearLayout.HORIZONTAL); prow.setGravity(Gravity.CENTER_VERTICAL);
            final ImageButton play = ui.plainIcon(R.drawable.i_play, ui.PRIMARY, 32);
            play.setBackground(ui.round(ui.PRIMARY_SOFT, 999));
            play.setOnClickListener(v -> toggleVlogPlayback(audioFile, play));
            prow.addView(play);
            SeekBar seek = new SeekBar(this);
            seek.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(32), 1f));
            prow.addView(seek);
            TextView cur = ui.txt("0:00 / 0:00", 11.5f, ui.MUTED, ui.fMed);
            LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp2.leftMargin = ui.dp(8); cur.setLayoutParams(clp2); prow.addView(cur);
            play.setTag(new Object[]{cur, seek});
            LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prlp.topMargin = ui.dp(6); prow.setLayoutParams(prlp);
            card.addView(prow);
        } else {
            TextView na = ui.txt("অডিও পাওয়া যায়নি", 11.5f, ui.MUTED, ui.fReg);
            na.setTypeface(ui.fReg, android.graphics.Typeface.ITALIC);
            LinearLayout.LayoutParams nalp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nalp.topMargin = ui.dp(6); na.setLayoutParams(nalp); card.addView(na);
        }
        TextView body = ui.txt(log.optString("text").isEmpty() ? "(খালি)" : log.optString("text"), 13.5f, ui.TEXT, ui.fReg);
        body.setLineSpacing(0, 1.3f);
        body.setBackground(ui.roundStroke(ui.SURFACE, 11, ui.BORDER_LIGHT));
        body.setPadding(ui.dp(10), ui.dp(7), ui.dp(10), ui.dp(7));
        body.setMaxHeight(ui.dp(86));
        body.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = ui.dp(8); body.setLayoutParams(blp);
        card.addView(body);
        LinearLayout actions = new LinearLayout(this); actions.setOrientation(LinearLayout.HORIZONTAL); actions.setGravity(Gravity.END);
        TextView use = vlogBtn("হোমে নিন");
        use.setOnClickListener(v -> {
            String t = log.optString("text").trim();
            setEditorText(t);
            finalTranscript = t; lastOriginal = t; showingAiResult = false;
            updateVoiceAiStatus(modeLabel(log.optString("mode", "original")));
            updateCount(t, transcriptCountTv);
            saveDraft();
            afterUse.run();
        });
        actions.addView(use);
        TextView copy = vlogBtn("কপি");
        LinearLayout.LayoutParams cplp = new LinearLayout.LayoutParams(copy.getLayoutParams());
        cplp.leftMargin = ui.dp(6); copy.setLayoutParams(cplp);
        copy.setOnClickListener(v -> copyToClipboard(log.optString("text")));
        actions.addView(copy);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = ui.dp(6); actions.setLayoutParams(alp);
        card.addView(actions);
        return card;
    }
    ImageButton playingBtn;
    SeekBar vlogSeek;
    TextView vlogTime;
    Runnable vlogTick;
    void stopVlogTick() { if (vlogTick != null) { main.removeCallbacks(vlogTick); vlogTick = null; } }
    void startVlogTick() {
        stopVlogTick();
        vlogTick = new Runnable() {
            public void run() {
                try {
                    if (mediaPlayer != null && mediaPlayer.isPlaying() && vlogSeek != null) {
                        int pos = mediaPlayer.getCurrentPosition(), dur = Math.max(1, mediaPlayer.getDuration());
                        vlogSeek.setMax(dur); vlogSeek.setProgress(pos);
                        if (vlogTime != null) vlogTime.setText(formatDuration(pos / 1000) + " / " + formatDuration(dur / 1000));
                        main.postDelayed(this, 250);
                        return;
                    }
                } catch (Exception ignored) {}
                vlogTick = null;
            }
        };
        main.post(vlogTick);
    }
    void toggleVlogPlayback(File file, ImageButton btn) {
        try {
            Object[] tag = btn.getTag() instanceof Object[] ? (Object[]) btn.getTag() : null;
            TextView cur = tag != null && tag[0] instanceof TextView ? (TextView) tag[0] : null;
            SeekBar seek = tag != null && tag[1] instanceof SeekBar ? (SeekBar) tag[1] : null;
            if (mediaPlayer != null && mediaPlayer.isPlaying() && playingBtn == btn) {
                mediaPlayer.pause();
                btn.setImageResource(R.drawable.i_play);
                playingBtn = null; vlogSeek = null; vlogTime = null;
                stopVlogTick();
                return;
            }
            if (playingBtn != null && playingBtn != btn) playingBtn.setImageResource(R.drawable.i_play);
            if (mediaPlayer == null) mediaPlayer = new MediaPlayer();
            else { mediaPlayer.reset(); }
            mediaPlayer.setDataSource(file.getAbsolutePath());
            mediaPlayer.prepare();
            final SeekBar seekF = seek; final TextView curF = cur;
            mediaPlayer.setOnCompletionListener(mp -> {
                btn.setImageResource(R.drawable.i_play); playingBtn = null; stopVlogTick();
                if (seekF != null) seekF.setProgress(seekF.getMax());
            });
            mediaPlayer.start();
            btn.setImageResource(R.drawable.i_stop);
            playingBtn = btn; vlogSeek = seek; vlogTime = cur;
            if (seek != null) {
                seek.setMax(Math.max(1, mediaPlayer.getDuration()));
                seek.setProgress(mediaPlayer.getCurrentPosition());
                seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar s, int p, boolean fromUser) {}
                    public void onStartTrackingTouch(SeekBar s) {}
                    public void onStopTrackingTouch(SeekBar s) {
                        try { if (mediaPlayer != null) mediaPlayer.seekTo(s.getProgress()); } catch (Exception ignored) {}
                    }
                });
            }
            if (cur != null) cur.setText(formatDuration(mediaPlayer.getCurrentPosition() / 1000) + " / " + formatDuration(mediaPlayer.getDuration() / 1000));
            startVlogTick();
        } catch (Exception e) { showToast("অডিও পাওয়া যায়নি", "error"); }
    }
    void stopAudioPlayback() {
        stopVlogTick();
        try { if (mediaPlayer != null && mediaPlayer.isPlaying()) mediaPlayer.pause(); } catch (Exception ignored) {}
        if (playingBtn != null) { playingBtn.setImageResource(R.drawable.i_play); playingBtn = null; }
        vlogSeek = null; vlogTime = null;
    }

    // ---------- intro ----------
    View buildIntro() {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(ui.BG);
        col.setPadding(0, ui.dp(12), 0, ui.dp(18));
        TextView skip = ui.txt("এড়িয়ে যান", 14, ui.MUTED, ui.fSemi);
        skip.setGravity(Gravity.END); skip.setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(8));
        skip.setClickable(true);
        skip.setOnClickListener(v -> introDone());
        LinearLayout skipRow = new LinearLayout(this); skipRow.setGravity(Gravity.END);
        skipRow.addView(skip);
        col.addView(skipRow);
        final int screenW = getResources().getDisplayMetrics().widthPixels;
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout track = new LinearLayout(this); track.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(track);
        Object[][] pages = {
            {"logo", "SpeakWrite AI-তে স্বাগতম", "টাইপ করার ঝামেলা ছাড়াই মনের কথা লিখে ফেলুন।",
                new String[]{"বাংলা ও ইংরেজিতে বলে লিখুন", "মেসেজ, নোট, ইমেইল বা পোস্টের খসড়া বানান"}},
            {"mic", "তিন ধাপে লেখা", "",
                new String[]{"BN বা EN ভাষা বেছে নিন", "মাইকে ট্যাপ করে স্পষ্টভাবে বলুন", "আবার ট্যাপ করুন, তারপর কপি বা শেয়ার করুন"}},
            {"sparkle", "AI দিয়ে লেখা গুছিয়ে নিন", "",
                new String[]{"Original: যা বলেছেন হুবহু তাই", "Refine: গুছানো ও পেশাদার লেখা", "Learner: ব্যাকরণ ঠিক করা", "AI Tools: অনুবাদ ও প্রম্পট তৈরি"}},
            {"key", "শুরু করার আগে", "AI ফিচারের জন্য একটি Gemini API Key লাগবে।",
                new String[]{"Google AI Studio থেকে Key তৈরি করুন", "অ্যাপের সেটিংসে API Key যোগ করুন", "আপনার লেখা History-তে পাবেন"}},
        };
        for (Object[] pg : pages) {
            LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
            page.setPadding(ui.dp(28), ui.dp(6), ui.dp(28), ui.dp(10));
            page.setLayoutParams(new LinearLayout.LayoutParams(screenW, ViewGroup.LayoutParams.MATCH_PARENT));
            if ("logo".equals(pg[0])) {
                LinearLayout art = new LinearLayout(this); art.setGravity(Gravity.CENTER);
                FrameLayout ring = new FrameLayout(this);
                ring.setBackground(ui.oval(ui.PRIMARY_SOFT));
                ring.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(210), ui.dp(210)));
                art.addView(ring);
                FrameLayout inner = new FrameLayout(this);
                inner.setBackground(ui.oval(0xFFFFFFFF));
                inner.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(168), ui.dp(168), Gravity.CENTER));
                ring.addView(inner);
                ImageView lg = logoView(140);
                lg.setLayoutParams(new FrameLayout.LayoutParams(ui.dp(140), ui.dp(140), Gravity.CENTER));
                inner.addView(lg);
                page.addView(art);
            } else {
                int artRes = "mic".equals(pg[0]) ? R.drawable.intro_steps : "sparkle".equals(pg[0]) ? R.drawable.intro_ai : R.drawable.intro_key;
                LinearLayout artWrap = new LinearLayout(this); artWrap.setGravity(Gravity.CENTER);
                ImageView artImg = new ImageView(this);
                artImg.setImageResource(artRes);
                artImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
                artImg.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View v, android.graphics.Outline o) {
                        o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), ui.dp(24));
                    }
                });
                artImg.setClipToOutline(true);
                artImg.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(252), ui.dp(252)));
                artWrap.addView(artImg);
                page.addView(artWrap);
            }
            TextView h = ui.txt((String) pg[1], 23, ui.TEXT, ui.fBold); h.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = ui.dp(14); h.setLayoutParams(hlp); page.addView(h);
            if (!((String) pg[2]).isEmpty()) {
                TextView p = ui.txt((String) pg[2], 14.5f, ui.MUTED, ui.fReg); p.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plp.topMargin = ui.dp(6); p.setLayoutParams(plp); page.addView(p);
            }
            for (String li : (String[]) pg[3]) {
                TextView item = ui.txt(li, 14, ui.TEXT, ui.fReg);
                item.setBackground(ui.roundStroke(ui.SURFACE, 14, ui.BORDER));
                item.setPadding(ui.dp(14), ui.dp(11), ui.dp(14), ui.dp(11));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = ui.dp(8); item.setLayoutParams(ilp);
                if (li.contains("Google AI Studio") && ((String) pg[1]).contains("শুরু")) {
                    item.setTextColor(ui.PRIMARY);
                    item.setOnClickListener(v -> {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))); } catch (Exception ignored) {}
                    });
                }
                page.addView(item);
            }
            ScrollView psv = new ScrollView(this); psv.addView(page);
            track.addView(psv, new LinearLayout.LayoutParams(screenW, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        hsv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        col.addView(hsv);
        LinearLayout dotsRow = new LinearLayout(this); dotsRow.setGravity(Gravity.CENTER); dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        final View[] dots = new View[4];
        for (int i = 0; i < 4; i++) {
            View d = new View(this); d.setBackground(ui.oval(ui.BORDER));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ui.dp(8), ui.dp(8));
            dlp.setMargins(ui.dp(3), 0, ui.dp(3), 0); d.setLayoutParams(dlp);
            dots[i] = d; dotsRow.addView(d);
        }
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drlp.topMargin = ui.dp(10); drlp.bottomMargin = ui.dp(10); dotsRow.setLayoutParams(drlp);
        col.addView(dotsRow);
        final TextView nextBtn = ui.txt("পরবর্তী", 16, 0xFFFFFFFF, ui.fBold);
        nextBtn.setGravity(Gravity.CENTER);
        nextBtn.setBackground(ui.round(0xFF4F46E5, 16));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52));
        nlp.setMargins(ui.dp(24), 0, ui.dp(24), 0);
        nextBtn.setLayoutParams(nlp);
        nextBtn.setClickable(true);
        final int[] introPage = {0};
        hsv.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
            int p = Math.round((float) sx / Math.max(1, screenW));
            if (p < 0) p = 0; if (p > 3) p = 3;
            if (p != introPage[0]) {
                introPage[0] = p;
                for (int i = 0; i < 4; i++) {
                    LinearLayout.LayoutParams dl = (LinearLayout.LayoutParams) dots[i].getLayoutParams();
                    dl.width = ui.dp(8); // all dots stay round circles; only the active colour changes
                    dots[i].setBackground(ui.oval(i == p ? 0xFF4F46E5 : ui.BORDER));
                    dots[i].setLayoutParams(dl);
                }
                nextBtn.setText(p == 3 ? "শুরু করুন" : "পরবর্তী");
            }
        });
        nextBtn.setOnClickListener(v -> {
            if (introPage[0] >= 3) introDone();
            else hsv.smoothScrollTo((introPage[0] + 1) * screenW, 0);
        });
        col.addView(nextBtn);
        return col;
    }
    void introDone() {
        store.lsSet(Store.K_INTRO, "1");
        if (introV != null) introV.setVisibility(View.GONE);
    }
}
