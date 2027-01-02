package io.github.mickeygz1313.musequest;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;

/**
 * Musse para Meta Quest 3 (v3.0).
 *
 * Panel cristal minimo de Horizon OS (320x500dp, tema translucido; flota
 * sobre el passthrough del sistema, NO es passthrough inmersivo Spatial
 * SDK ni transparencia garantizada: el compositor puede forzar opaco).
 *  - Hada minimalista (arranque): entidad luminosa, bocadillo efimero.
 *  - «Ei, Musse» (Vosk offline) activa la LLAMADA DE VOZ de la web de
 *    Muse en el WebView (micro abierto = en llamada), NO dicta texto.
 *    Se cuelga con el boton rojo, diciendo «cuelga» (mejor esfuerzo: el
 *    micro lo manda la llamada web) o tocando el ciclo de micro.
 *  - Boton 🎙 verde junto a la hada: dictado de texto aparte, se inserta
 *    en el compositor como un teclado por voz.
 *  - Panel expandido (▦): la web completa.
 *
 * Sin credenciales incrustadas: el login lo hace el usuario en la web.
 */
public class MainActivity extends Activity implements VoiceEngine.Listener {

    private static final String HOME = "https://muse.ai";
    // V5 self-update channel. The public repo is not created yet; until it
    // exists, checks report "channel not live" instead of failing loudly.
    // Keeping the endpoint in this beta means it can fetch the first real
    // release once the repo is published under this name.
    private static final String UPDATE_OWNER = "mickeygz1313-art";
    private static final String UPDATE_REPO = "muse-quest";
    private static final String UPDATE_API_LATEST =
            "https://api.github.com/repos/" + UPDATE_OWNER + "/" + UPDATE_REPO
                    + "/releases/latest";
    // Beta channel: the releases list includes prereleases. Stable
    // channel uses /releases/latest, which GitHub defines as the most
    // recent non-prerelease, non-draft release.
    private static final String UPDATE_API_LIST =
            "https://api.github.com/repos/" + UPDATE_OWNER + "/" + UPDATE_REPO
                    + "/releases?per_page=30";
    private static final int REQ_FILE = 1001;
    private static final int REQ_AUDIO_WEB = 1002;
    private static final int REQ_AUDIO_VOICE = 1003;
    private static final int REQ_CAMERA = 1004;
    private static final int REQ_PROJECTION = 1005;
    private static final int REQ_NOTIFICATIONS = 1006;
    private static final int REQ_SCREENSHOT = 1007;
    private static final String PERM_HEADSET_CAMERA = "horizonos.permission.HEADSET_CAMERA";

    // V5 beta3 design system (Mickey picked Muds' style 1, dark liquid
    // glass, with edits): plain dark black background -- no AI backdrop,
    // no avatar photo -- with polished translucent glass panels, soft
    // top highlights, bright rims and rounded controls floating over
    // the black. Primary Call/Hang up stays large and saturated.
    private static int BG = Color.BLACK;
    private static boolean LIGHT_MODE = false;
    private static final int BG_PANEL = Color.BLACK;
    // Beta9 accent picker: surfaces/stroke are set from the saved
    // accent in onCreate before any UI is built; background stays
    // plain black. Default blue = beta3-8 palette.
    private static int SURFACE = Color.argb(150, 0x0E, 0x1E, 0x3D);
    private static int SURFACE_2 = Color.argb(175, 0x16, 0x2E, 0x57);
    private static int STROKE = Color.argb(115, 0xB9, 0xD6, 0xFF);
    private static int ACCENT_DARK = Color.rgb(0x1E, 0x3A, 0x8A); // Beta10 deep navy default
    private static final String[] ACCENT_NAMES =
            {"Blue", "Purple", "Green", "Orange", "Pink",
                    "Black", "Red", "Cyan", "Gold"};
    private static final int GREEN = Color.rgb(0x22, 0xC5, 0x8D);
    private static int BAR = Color.argb(205, 0x13, 0x20, 0x30);
    private static final int RED = Color.rgb(0xE5, 0x48, 0x4D);
    private static final int PINK = Color.rgb(0x7D, 0xD3, 0xFC);
    private static int FG = Color.rgb(0xF8, 0xFA, 0xFC);
    private static int MUTED = Color.rgb(0xA8, 0xB3, 0xC2);

    private WebView web;
    private FrameLayout rootView;
    // Beta9 onboarding sign-in step: small banner over the panel
    // while muse.ai's own sign-in runs in the WebView. The app
    // never sees or collects credentials.
    private LinearLayout signInBanner;
    private TextView signInBannerText;
    private boolean signInStepActive = false;
    private ProgressBar progress;
    private LinearLayout errorBox;
    private FrameLayout fairyLayer;
    private LinearLayout panelLayer;
    private Button micCycle;
    private Runnable bubbleHide;
    private Runnable replyPoll;
    private String replyBaseline = "";
    private AvatarView fairy;
    private Button btnHangup, btnMode3d, btnCamera, btnCamSettings, btnProjection;
    private TextView infoCard;
    private boolean projectionMode = false;
    private android.media.projection.MediaProjection mediaProjection;
    private android.hardware.display.VirtualDisplay virtualDisplay;
    private android.media.ImageReader projectionReader;
    private android.os.HandlerThread projectionThread;
    private final java.util.List<byte[]> projectionFrames = new java.util.ArrayList<>();
    private Runnable projectionGrab;
    private boolean pendingCamera = false;
    private int camPermStage = 0; // 0 HEADSET_CAMERA, 1 CAMERA
    private TextView subtitle;
    private TextView micStatus;
    private TextView transcript;
    private Button fairyToggle;
    private Button btnOff, btnWake, btnOpen;
    // Beta10: captions removed entirely (Mickey: they never
    // worked). Status feedback uses a transient banner instead.
    private TextView statusBanner;
    private Runnable statusHide;
    // Beta9 quick prompts (editable in Settings).
    private final java.util.List<Button> quickPromptButtons =
            new java.util.ArrayList<>();
    private final java.util.List<LinearLayout> quickPromptRows =
            new java.util.ArrayList<>();
    private static final String[] QUICK_DEFAULTS = {
            "What's on my calendar today?",
            "What should I do next?",
            "Tell me something interesting"};
    private TextView compactStatus;
    private TextView presenceTitle;
    private TextView presenceDot;
    private TextView panelStatus;
    private TextView compactStatusDot;
    private LinearLayout compactStatusPill;
    private LinearLayout panelStatusPill;
    private TextView panelStatusDot;
    private Button btnCompactCall, btnCompactWake, btnCompactChat;
    private Button btnMute, btnCompactMute;
    private boolean micMuted = false;
    private LinearLayout compactContent;
    private boolean thinking = false;
    private Button btnDictate;
    private boolean callActive = false;
    private boolean callStarting = false;
    private boolean dictating = false;
    private Runnable callPoll;
    private Button btnCopy, btnInsert, btnCancelSend;
    private Button btnAutoSendPanel, btnAutoSendCompact;
    // Beta13 resize: refs for collapsing/shrinking secondary UI.
    private LinearLayout compactStage, expandedBar, compactHeader;
    private Button btnReload, btnDictatePanel, btnCameraPanel;
    private Button btnSettingsPanel, btnSettingsCompact;
    private FrameLayout webFrame;
    // Beta13 (Mickey): guided tour overlay (see startTour).
    private FrameLayout tourOverlay;
    private TourDimView tourDim;
    private LinearLayout tourCard;
    private final java.util.List<TourStep> tourSteps =
            new java.util.ArrayList<>();
    private int tourIndex = -1;
    private Button btnScreenshotPanel, btnScreenshotCompact;
    // 1.1.1 Beta1 (Mickey): current secondary-row text size,
    // so Dictate's long listening label can step down from it.
    // Beta2: dialed back midway (Beta1 text was a little too big).
    private int rowTextSize = 20;
    private boolean screenshotBusy = false;
    // Beta8: screenshot taken in a call whose composer was unavailable;
    // sent when the call ends. Null when nothing is held.
    private byte[] heldScreenshot = null;
    private boolean heldScreenshotTextRetry = false;
    private boolean screenshotAwaitingSend = false;
    private boolean activityResumed = false;
    private final java.util.List<TextView> titleViews = new java.util.ArrayList<>();
    private final java.util.List<TextView> versionViews = new java.util.ArrayList<>();
    private final java.util.List<Button> headerToolButtons = new java.util.ArrayList<>();
    // Beta16: top-bar buttons equal-sized, a little larger (Beta15 hug was
    // buttons had way too much space on the sides of the word).
    private LinearLayout expandedTitleBox, compactTitleBox;
    private final java.util.List<View> expandedHeaderViews = new java.util.ArrayList<>();
    private final java.util.List<View> compactHeaderViews = new java.util.ArrayList<>();
    private final java.util.Map<View, Float> headerWeights =
            new java.util.IdentityHashMap<>();
    private int lastResponsiveW = -1, lastResponsiveH = -1;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingAudio;
    private VoiceEngine voice;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String pendingText = "";
    private boolean fairyMode = true;
    private TextView clockBatteryCompact, clockBatteryPanel;
    // 1.2 Beta1: call timer + mute indicator in header pills.
    private TextView callTimerPanel, callTimerCompact;
    private SudsView sudsView;
    // Beta11: compact stage big clock/battery + page-load call gate.
    private TextView compactBigClock, compactBigBattery;
    private boolean pageReady = false;
    private boolean pendingCallAfterLoad = false;
    private long pageLoadStartedAt = 0;
    private Runnable pageLoadFallback;
    private int reconnectAttempts = 0;
    private boolean testingWake = false;
    private TextView wakeTestHeard; // true = hada minimalista (arranque)
    // Modo cámara v3.2: retícula + clip, sin avatar, permanece tras responder
    private boolean cameraMode = false;
    private boolean clipRecording = false;
    private boolean clipSending = false;
    private CameraClipRecorder clipRecorder;
    private ReticleView reticle;
    private TextView recLabel, camStatus, camHint;
    private Button btnCamClose, btnCamSend;
    private LinearLayout topLeftBox, bottomBox;
    private long clipStartMs = 0;
    private Runnable recTimer;
    private java.io.File questionWav;
    private static final long CLIP_MAX_MS = 60000;
    private Runnable sendCountdown;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // Cristal: ventana translucida, sin dim, alpha casi total (la hada
        // no debe lavarse); el alpha bajo va en los fondos de las vistas.
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        getWindow().setDimAmount(0f);
        WindowManager.LayoutParams wlp = getWindow().getAttributes();
        wlp.alpha = 1.0f; // sin atenuar avatar/botones; la transparencia va en los fondos (alpha 0)
        getWindow().setAttributes(wlp);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        prefs = getSharedPreferences("musse", MODE_PRIVATE);
        applyTheme(prefs.getString("accent", "Blue"),
                "Light".equals(prefs.getString("appearance", "Dark")));
        // Beta14 resize fix: remember compact/expanded only.
        // Beta11 also restored the last panel size as an EXACT
        // WindowManager width/height in pixels. That pins the
        // activity window to the old size, so when Mickey drags
        // the Horizon panel smaller the window stays big and the
        // right/bottom are clipped ("that part doesn't exist") --
        // and the root layout never changes size, so the Beta13
        // responsive pass never even runs. Horizon owns panel
        // geometry: window must be MATCH_PARENT and follow it.
        fairyMode = prefs.getBoolean("panelCompact", true);
        prefs.edit().remove("panelW").remove("panelH").apply();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.width = WindowManager.LayoutParams.MATCH_PARENT;
        lp.height = WindowManager.LayoutParams.MATCH_PARENT;
        getWindow().setAttributes(lp);
        voice = new VoiceEngine(this, this);

        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setBackground(glassBackdrop());
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            int w = r - l, h = b - t;
            // Beta14: do NOT persist/re-apply panel size (see above).
            // Beta13: Horizon panel resize does not reliably change
            // Configuration, so adapt from the ACTUAL laid-out size.
            float dens = getResources().getDisplayMetrics().density;
            if (w > 0 && h > 0) applyResponsiveLayout(
                    Math.round(w / dens), Math.round(h / dens));
        });
        panelLayer = new LinearLayout(this);
        panelLayer.setOrientation(LinearLayout.VERTICAL);
        panelLayer.setClipToPadding(false);
        panelLayer.setClipChildren(false);
        panelLayer.setBackground(glassBackdrop());

        // --- V5 expanded header: identity + live state + navigation ---
        LinearLayout bar = new LinearLayout(this);
        expandedBar = bar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(rounded(BAR, 0, 0));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(8), dp(8), dp(8));

        LinearLayout titleBox = new LinearLayout(this);
        expandedTitleBox = titleBox;
        titleBox.setOrientation(LinearLayout.VERTICAL);
        // Beta10 (Mickey): title+version+clock/battery in ONE pill.
        titleBox.setBackground(rounded(SURFACE_2, 28, STROKE));
        titleBox.setPadding(dp(14), dp(6), dp(14), dp(6));
        TextView title = new TextView(this);
        title.setText("Muse Quest 1.2 Beta 6");
        title.setTextColor(FG);
        title.setTextSize(24);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleViews.add(title);
        titleBox.addView(title);
        TextView beta = new TextView(this);
        beta.setText("Muse Quest 1.2 Beta 6");
        beta.setTextColor(MUTED);
        beta.setTextSize(13);
        beta.setSingleLine(true);
        beta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        versionViews.add(beta);
        beta.setVisibility(View.GONE); // title already carries full version (Mickey)
        TextView clockBattery = new TextView(this);
        clockBattery.setTextColor(FG);
        clockBattery.setTextSize(17);
        clockBattery.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        clockBattery.setSingleLine(true);
        clockBattery.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleBox.addView(clockBattery);
        if (clockBatteryPanel == null) clockBatteryPanel = clockBattery;
        else clockBatteryCompact = clockBattery;
        // Beta11 (Mickey): pill hugs its text, no huge empty space.
        bar.addView(titleBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout statusPill = new LinearLayout(this);
        panelStatusPill = statusPill;
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dp(8), dp(8), dp(8), dp(8));
        statusPill.setBackground(rounded(SURFACE_2, 28, STROKE));
        panelStatusDot = new TextView(this);
        panelStatusDot.setText("●");
        panelStatusDot.setTextColor(MUTED);
        panelStatusDot.setTextSize(14);
        statusPill.addView(panelStatusDot);
        panelStatus = new TextView(this);
        panelStatus.setText(" Idle");
        panelStatus.setTextColor(FG);
        panelStatus.setTextSize(15);
        panelStatus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        statusPill.addView(panelStatus);
        callTimerPanel = new TextView(this);
        callTimerPanel.setTextColor(FG);
        callTimerPanel.setTextSize(15);
        callTimerPanel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        callTimerPanel.setSingleLine(true);
        callTimerPanel.setVisibility(View.GONE);
        statusPill.addView(callTimerPanel);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                0, dp(40), 0.55f);
        pillLp.rightMargin = dp(4);
        bar.addView(statusPill, pillLp);

        // Small Wake glass button up top.
        btnWake = modeButton("Wake: Off", v -> cycleVoiceMode());
        btnWake.setContentDescription("Toggle listening for Hey, " + museName());
        btnWake.setTextSize(14);
        LinearLayout.LayoutParams wakeLp =
                new LinearLayout.LayoutParams(0, dp(40), 0.95f);
        wakeLp.rightMargin = dp(4);
        bar.addView(btnWake, wakeLp);

        // Beta17 (Mickey): Mute left the top bar -- it now sits
        // right of the giant Call/Hang up button (buildMicControls).

        // Beta17 (Mickey): Compact moved out of the top menu bar
        // down to the Dictate/Camera row (buildMicControls).
        // Beta16 (Mickey): Auto-send/CC/Settings in top row; no Browser.
        // buttons in this same top row, not a separate big row.
        addHeaderToolsTo(bar, false);
        btnReload = new ReloadButton(this, v -> {
            hideError();
            // Beta10 (Mickey): reloading kills any web call, so
            // reset native call state too -- Hang up used to stay
            // red after a refresh.
            resetCallStateAfterReload();
            if (web.getUrl() == null) web.loadUrl(HOME); else web.reload();
        });
        btnReload.setContentDescription("Reload muse.ai");
        btnReload.setBackground(buttonBackground(SURFACE_2));
        btnReload.setText("");
        btnReload.setPadding(0, 0, 0, 0);
        btnReload.setIncludeFontPadding(false);
        btnReload.setGravity(Gravity.CENTER);
        btnReload.setStateListAnimator(null);
        btnReload.setElevation(0);
        btnReload.setMinWidth(0);
        btnReload.setMinimumWidth(0);
        btnReload.setMinHeight(0);
        btnReload.setMinimumHeight(0);
        btnReload.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(40)));
        bar.addView(btnReload);
        registerHeaderViews(bar, expandedTitleBox, expandedHeaderViews);
        LinearLayout headerWrap = new LinearLayout(this);
        headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setBackground(rounded(BAR, 0, 0));
        headerWrap.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panelLayer.addView(headerWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.getProgressDrawable().setTint(ACCENT_DARK);
        panelLayer.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));

        // Controles completos de micro: solo en el panel expandido
        panelLayer.addView(buildMicControls(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- Ventana de conversación (web) + error ---
        FrameLayout frame = new FrameLayout(this);
        webFrame = frame;
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        frame.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        errorBox = buildErrorBox();
        errorBox.setVisibility(View.GONE);
        frame.addView(errorBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panelLayer.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(panelLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fairyLayer = buildFairyLayer();
        root.addView(fairyLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 1.2 Beta6: Suds mode corner pup, restored (hidden unless
        // enabled, and the toggle only shows when name is "Suds").
        sudsView = new SudsView(this);
        sudsView.setVisibility(View.GONE);
        FrameLayout.LayoutParams sudsLp =
                new FrameLayout.LayoutParams(dp(92), dp(92));
        sudsLp.gravity = Gravity.BOTTOM | Gravity.END;
        sudsLp.setMargins(0, 0, dp(10), dp(10));
        root.addView(sudsView, sudsLp);
        refreshSudsMode();
        // Beta17: glass overlay (Settings/onboarding/dialogs), topmost.
        glassOverlay = new FrameLayout(this);
        glassOverlay.setVisibility(View.GONE);
        root.addView(glassOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Beta10 transient status banner (replaces caption pill
        // as the feedback surface; visible in both views).
        statusBanner = new TextView(this);
        statusBanner.setTextColor(FG);
        statusBanner.setTextSize(16);
        statusBanner.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        statusBanner.setGravity(Gravity.CENTER);
        statusBanner.setPadding(dp(18), dp(12), dp(18), dp(12));
        statusBanner.setBackground(rounded(sheetColor(), 28, STROKE));
        statusBanner.setElevation(dp(20));
        statusBanner.setVisibility(View.GONE);
        // Beta11 (Mickey): banners sit near the top, out of the
        // way of Call/Hang up and the bottom dock (they used to
        // cover Hang up), and dismiss faster (showBubble).
        FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bannerLp.setMargins(dp(16), dp(132), dp(16), 0);
        root.addView(statusBanner, bannerLp);

        // Beta13 (Mickey): guided-tour overlay, topmost. It
        // intercepts every tap while showing, so following the
        // tour can never start a call/screenshot/camera.
        tourOverlay = new FrameLayout(this);
        tourOverlay.setVisibility(View.GONE);
        tourOverlay.setClickable(true);
        tourOverlay.setFocusable(true);
        tourDim = new TourDimView(this);
        tourOverlay.addView(tourDim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(tourOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        setupWebView();
        applyFairyMode();
        applyResponsiveLayout();
        refreshClockBattery();
        ui.removeCallbacks(clockBatteryTick);
        ui.postDelayed(clockBatteryTick, 30000);

        boolean restored = saved != null && web.restoreState(saved) != null;
        if (!restored) web.loadUrl(HOME);

        // Beta9: wake listening on launch (Settings toggle, default
        // ON). When on it wins over the saved mode; mic permission
        // still required -- without it we do not prompt on launch,
        // the Wake button grants it.
        boolean wakeOnLaunch = prefs.getBoolean("wakeOnLaunch", true);
        int savedVoice = wakeOnLaunch ? VoiceEngine.MODE_WAKE
                : prefs.getInt("voiceMode", VoiceEngine.MODE_OFF);
        if (wakeOnLaunch) {
            prefs.edit().putInt("voiceMode", VoiceEngine.MODE_WAKE).apply();
        }
        boolean wakeLaunch = getIntent() != null
                && getIntent().getBooleanExtra(WakeService.EXTRA_WAKE, false);
        if (savedVoice == VoiceEngine.MODE_WAKE
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
            // v4: start the background listener service now, while the
            // panel is foreground (Android 14 mic-FGS rule). It stays
            // paused until the panel backgrounds.
            WakeService.start(this);
            if (!wakeLaunch) voice.setMode(savedVoice);
        }
        if (wakeLaunch) handleWakeLaunch(getIntent());
        refreshVoiceButtons();
        updateMicStatus();
        refreshAutoSendButtons();
        fairy.setMode3d(true);
        // Beta9: quiet update check on launch. Only an available
        // update speaks up (dialog); up-to-date, private-repo 404 and
        // network failures are silent. Nothing auto-downloads.
        ui.postDelayed(() -> {
            launchUpdateCheckDone = true;
            if (!isFinishing()
                    && prefs.getBoolean("onboardingDone", false))
                checkForUpdates(true);
        }, 4000);
        // 1.2 Beta4: also quiet-check at midnight and noon local
        // time while this process is alive (see scheduleUpdateCheck).
        scheduleUpdateCheck();
        // Beta17: polished onboarding, fresh installs only.
        // Upgraders (name already set) are marked done silently.
        maybeShowOnboarding();
    }

    // ------------------------------------------------------------ zona hada

    /** V5 expanded controls, grouped by job: talk and see. */
    private LinearLayout buildMicControls() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackground(rounded(BAR, 0, 0));
        // Beta12 (Mickey): extra top room + no child clipping so
        // Hang up/Mute rounded top corners are fully visible.
        wrap.setPadding(dp(12), dp(14), dp(12), dp(10));
        wrap.setClipToPadding(false);
        wrap.setClipChildren(false);

        // Beta16 (Mickey): one big Start call/Hang up button on the
        // top row; Dictate/Camera equal-sized on the bottom row.
        btnOpen = modeButton("Call", v -> toggleCall());
        btnOpen.setContentDescription("Call or hang up the voice call");
        btnOpen.setTextSize(24); // 1.1.1 Beta2 (Mickey): Beta1 28 was a little too big
        // Beta17 (Mickey): browser view -- Mute immediately right
        // of the giant Call/Hang up button, ~1/8 of the row
        // (weights 7:1), full call-button height so it stays
        // pressable. Red when muted, regular color when live
        // (refreshVoiceButtons, synced with real mic state).
        LinearLayout callRow = new LinearLayout(this);
        callRow.setOrientation(LinearLayout.HORIZONTAL);
        callRow.setGravity(Gravity.CENTER_VERTICAL);
        callRow.setClipToPadding(false);
        callRow.setClipChildren(false);
        LinearLayout.LayoutParams callLp = new LinearLayout.LayoutParams(
                0, dp(60), 7f);
        callLp.setMargins(dp(4), dp(6), dp(4), dp(4));
        callRow.addView(btnOpen, callLp);
        btnMute = modeButton("Mute", v -> toggleMute());
        btnMute.setContentDescription("Mute microphone in call");
        btnMute.setTextSize(17); // 1.1.1 Beta2: midway (1.1: 13, Beta1: 20)
        btnMute.setPadding(dp(2), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams muteLp = new LinearLayout.LayoutParams(
                0, dp(60), 1f);
        muteLp.setMargins(0, dp(6), dp(4), dp(4));
        callRow.addView(btnMute, muteLp);
        wrap.addView(callRow);
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.setGravity(Gravity.CENTER);
        Button dictate = modeButton("Dictate", v -> toggleDictation());
        btnDictatePanel = dictate;
        dictate.setContentDescription("Dictate a text message");
        dictate.setTextSize(20); // 1.1.1 Beta2: midway (1.1: 18, Beta1: 24)
        Button camera = modeButton("Camera", v -> captureAndAsk());
        btnCameraPanel = camera;
        camera.setContentDescription("Ask about what the Quest cameras see");
        camera.setTextSize(20); // 1.1.1 Beta2: midway (1.1: 18, Beta1: 24)
        // Beta17 (Mickey): Compact lives here, next to Dictate and
        // Camera in the middle row, not up in the top menu bar.
        // (Compact view's counterpart, Chat, is already in its
        // Dictate/Camera bottom row.)
        fairyToggle = modeButton("Compact", v -> setFairyMode(true));
        fairyToggle.setContentDescription(
                "Back to compact Muse Quest popup");
        fairyToggle.setTextSize(20); // 1.1.1 Beta2: midway (1.1: 18, Beta1: 24)
        // Beta17 (Mickey confirmed): Compact BETWEEN Dictate and
        // Camera, all three equal size.
        // Beta2 (Mickey): whole-view Screenshot, same pill row.
        Button screenshot = modeButton("Screenshot", v -> requestScreenshot());
        btnScreenshotPanel = screenshot;
        screenshot.setContentDescription(
                "Share a screenshot of your whole Quest view with your Muse");
        screenshot.setTextSize(19); // 1.1.1 Beta2: longest label, midway
        screenshot.setPadding(dp(2), dp(2), dp(2), dp(2));
        addWeighted(modes, dictate); addWeighted(modes, fairyToggle);
        addWeighted(modes, camera); addWeighted(modes, screenshot);
        wrap.addView(modes);

        wrap.addView(buildQuickPromptRow());
        return wrap;
    }


    /** Beta12 (Mickey): auto-send is a small header toggle button
     *  like Wake/Mute, not a checkbox under the call controls. */
    private boolean autoSendEnabled() {
        return prefs.getBoolean("autoSend", true);
    }
    private void toggleAutoSend() {
        boolean next = !autoSendEnabled();
        prefs.edit().putBoolean("autoSend", next).apply();
        refreshAutoSendButtons();
        showBubble("Auto-send dictation after 2 seconds: "
                + (next ? "On" : "Off"), 3500);
    }
    private void refreshAutoSendButtons() {
        String t = "Auto: " + (autoSendEnabled() ? "On" : "Off");
        if (btnAutoSendPanel != null) btnAutoSendPanel.setText(t);
        if (btnAutoSendCompact != null) btnAutoSendCompact.setText(t);
    }
    /** Beta13 (Mickey): Auto-send, CC, Settings are buttons in the
     *  SAME top row as status/Wake/Mute/Compact -- no separate big
     *  tools row. Beta16: Browser button removed entirely (Mickey:
     *  confusing, he does not want it opening a regular browser).
     *  They shrink/ellipsize with the panel instead of clipping. */
    private void addHeaderToolsTo(LinearLayout row, boolean compact) {
        Button auto = modeButton("", v -> toggleAutoSend());
        auto.setContentDescription(
                "Toggle auto-send dictation after 2 seconds");
        auto.setTextSize(14);
        if (compact) btnAutoSendCompact = auto; else btnAutoSendPanel = auto;
        addHeaderTool(row, auto, 1.05f);
        Button settings = modeButton("Settings", v -> showSettingsMenu());
        if (compact) btnSettingsCompact = settings;
        else btnSettingsPanel = settings;
        settings.setContentDescription(
                "Open settings, including Check for updates");
        settings.setTextSize(14);
        addHeaderTool(row, settings, 0.95f);
        refreshAutoSendButtons();
    }
    private void addHeaderTool(LinearLayout row, Button b, float w) {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, dp(40), w);
        lp.setMargins(dp(2), 0, dp(2), 0);
        headerToolButtons.add(b);
        row.addView(b, lp);
    }

    /** Beta9 quick prompts: one row of editable shortcut buttons.
     *  Weighted + ellipsized so portrait/landscape/min sizes stay
     *  sane; a blank prompt hides its button. */
    private LinearLayout buildQuickPromptRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(4), dp(6), dp(4), 0);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = modeButton(quickPrompt(idx),
                    v -> sendQuickPrompt(idx));
            b.setTextSize(13);
            b.setSingleLine(true);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.setContentDescription("Quick prompt: " + quickPrompt(idx));
            quickPromptButtons.add(b);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(0, dp(48), 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            row.addView(b, lp);
        }
        quickPromptRows.add(row);
        refreshQuickPrompts();
        return row;
    }

    /** Beta11: quick prompts off by default (Mickey), incl. upgrades. */
    private boolean quickPromptsEnabled() {
        return prefs.getBoolean("quickPromptsEnabled", false);
    }

    private String quickPrompt(int idx) {
        String v = prefs.getString("quickPrompt" + idx, null);
        return v == null ? QUICK_DEFAULTS[idx] : v;
    }

    private void refreshQuickPrompts() {
        for (LinearLayout row : quickPromptRows) {
            row.setVisibility(quickPromptsEnabled()
                    && lastResponsiveH >= 440
                    ? View.VISIBLE : View.GONE);
        }
        // Buttons were added compact-row then expanded-row (or the
        // reverse depending on build order); index by position % 3.
        for (int i = 0; i < quickPromptButtons.size(); i++) {
            Button b = quickPromptButtons.get(i);
            String text = quickPrompt(i % 3);
            b.setText(text);
            b.setContentDescription("Quick prompt: " + text);
            b.setVisibility(text.trim().isEmpty()
                    ? View.GONE : View.VISIBLE);
        }
    }

    /** Tap = send into muse.ai chat.
     *  Beta10 root cause (Mickey: "literally nothing, not even an
     *  animation"): taps during a call were refused via
     *  showBubble(), which during a call only wrote to the
     *  compact detail line (invisible in expanded view, and
     *  suppressed entirely when captions were off) -- and the
     *  buttons had no pressed state. So a tap looked dead.
     *  Now: press feedback on all buttons, an immediate visible
     *  status banner, and the prompt is actually inserted+sent
     *  (the composer works during a call, same as screenshots).
     *  If the composer cannot be found, the failure banner is
     *  visible in both views and the text stays in pendingText. */
    private void sendQuickPrompt(int idx) {
        String text = quickPrompt(idx).trim();
        if (text.isEmpty()) {
            showBubble("That quick prompt is blank \u2014 edit it in "
                    + "Settings.", 5000);
            return;
        }
        showBubble("Sending quick prompt\u2026", 4000);
        pendingText = text;
        insertPending(false, true);
    }

    private void showQuickPromptDialog() {
        LinearLayout body = glassBody();
        body.addView(glassText("One tap sends the prompt into chat. "
                + "Leave a slot blank to hide its button.",
                16, MUTED, false));
        final EditText[] inputs = new EditText[3];
        for (int i = 0; i < 3; i++) {
            inputs[i] = glassInput(QUICK_DEFAULTS[i], quickPrompt(i));
            body.addView(inputs[i]);
        }
        showGlassSheet("Quick prompts", null, body,
                "Save", () -> {
                    SharedPreferences.Editor ed = prefs.edit();
                    for (int i = 0; i < 3; i++) {
                        String v = inputs[i].getText().toString().trim();
                        if (v.length() > 120) v = v.substring(0, 120).trim();
                        ed.putString("quickPrompt" + i, v);
                    }
                    ed.apply();
                    refreshQuickPrompts();
                    showBubble("Quick prompts saved.", 3500);
                    refreshSettings();
                },
                "Back", () -> refreshSettings(), true);
    }

    /** Beta9 accent palette. Applied before UI build; changing it
     *  in Settings recreates the activity so every glass surface
     *  re-tints. Plain black background never changes. */
    private static void applyAccentPalette(String name) {
        if ("Purple".equals(name)) {
            SURFACE = Color.argb(150, 0x24, 0x16, 0x38);
            SURFACE_2 = Color.argb(175, 0x34, 0x22, 0x4E);
            STROKE = Color.argb(115, 0xD6, 0xB9, 0xFF);
            ACCENT_DARK = Color.rgb(0x6D, 0x28, 0xD9);
        } else if ("Green".equals(name)) {
            SURFACE = Color.argb(150, 0x12, 0x2E, 0x22);
            SURFACE_2 = Color.argb(175, 0x1B, 0x42, 0x31);
            STROKE = Color.argb(115, 0xA7, 0xF3, 0xD0);
            ACCENT_DARK = Color.rgb(0x04, 0x78, 0x57);
        } else if ("Orange".equals(name)) {
            SURFACE = Color.argb(150, 0x38, 0x24, 0x12);
            SURFACE_2 = Color.argb(175, 0x4E, 0x34, 0x1B);
            STROKE = Color.argb(115, 0xFE, 0xD7, 0xAA);
            ACCENT_DARK = Color.rgb(0xC2, 0x41, 0x0C);
        } else if ("Black".equals(name)) {
            // Beta11: near-black accent; lighter stroke + gradient
            // highlight keep buttons visible on the black backdrop.
            SURFACE = Color.argb(150, 0x12, 0x12, 0x14);
            SURFACE_2 = Color.argb(175, 0x20, 0x20, 0x24);
            STROKE = Color.argb(150, 0xC8, 0xC8, 0xCD);
            ACCENT_DARK = Color.rgb(0x2B, 0x2B, 0x30);
        } else if ("Red".equals(name)) {
            SURFACE = Color.argb(150, 0x38, 0x10, 0x12);
            SURFACE_2 = Color.argb(175, 0x4E, 0x16, 0x1A);
            STROKE = Color.argb(115, 0xFF, 0xB4, 0xB4);
            ACCENT_DARK = Color.rgb(0xB9, 0x1C, 0x1C);
        } else if ("Cyan".equals(name)) {
            SURFACE = Color.argb(150, 0x0A, 0x2A, 0x34);
            SURFACE_2 = Color.argb(175, 0x0E, 0x3E, 0x4A);
            STROKE = Color.argb(115, 0xA5, 0xF3, 0xFC);
            ACCENT_DARK = Color.rgb(0x0E, 0x74, 0x90);
        } else if ("Gold".equals(name)) {
            SURFACE = Color.argb(150, 0x34, 0x28, 0x0A);
            SURFACE_2 = Color.argb(175, 0x4A, 0x38, 0x0E);
            STROKE = Color.argb(115, 0xFD, 0xE6, 0x8A);
            ACCENT_DARK = Color.rgb(0x92, 0x40, 0x0E);
        } else if ("Pink".equals(name)) {
            SURFACE = Color.argb(150, 0x38, 0x16, 0x2A);
            SURFACE_2 = Color.argb(175, 0x4E, 0x22, 0x3C);
            STROKE = Color.argb(115, 0xFB, 0xC0, 0xE0);
            ACCENT_DARK = Color.rgb(0xBE, 0x18, 0x5D);
        } else {
            // Beta10 (Mickey): default Blue is a deep navy, not
            // the old greenish teal.
            SURFACE = Color.argb(150, 0x0E, 0x1E, 0x3D);
            SURFACE_2 = Color.argb(175, 0x16, 0x2E, 0x57);
            STROKE = Color.argb(115, 0x93, 0xB8, 0xF5);
            ACCENT_DARK = Color.rgb(0x1E, 0x3A, 0x8A);
        }
    }

    /** Beta11 light mode: pale liquid glass, dark readable text,
     *  accent tint preserved. Dark = beta3-10 palette unchanged.
     *  Existing users default Dark; only first-run onboarding or
     *  Settings changes it. */
    private static void applyTheme(String accent, boolean light) {
        applyAccentPalette(accent);
        LIGHT_MODE = light;
        if (!light) {
            BG = Color.BLACK;
            BAR = Color.argb(205, 0x13, 0x20, 0x30);
            FG = Color.rgb(0xF8, 0xFA, 0xFC);
            MUTED = Color.rgb(0xA8, 0xB3, 0xC2);
            return;
        }
        BG = Color.rgb(0xED, 0xF1, 0xF6);
        BAR = Color.argb(225, 0xFF, 0xFF, 0xFF);
        FG = Color.rgb(0x14, 0x20, 0x2E);
        MUTED = Color.rgb(0x55, 0x65, 0x76);
        SURFACE = paleGlass(SURFACE, 0.86f, 205);
        SURFACE_2 = paleGlass(SURFACE_2, 0.78f, 230);
        STROKE = Color.argb(95, Color.red(ACCENT_DARK),
                Color.green(ACCENT_DARK), Color.blue(ACCENT_DARK));
    }

    private static int paleGlass(int color, float f, int alpha) {
        return Color.argb(alpha, blend(Color.red(color), 255, f),
                blend(Color.green(color), 255, f),
                blend(Color.blue(color), 255, f));
    }

    /** Beta11: swatch color for an accent name (picker chips). */
    private static int accentSwatch(String name) {
        if ("Purple".equals(name)) return Color.rgb(0x6D, 0x28, 0xD9);
        if ("Green".equals(name)) return Color.rgb(0x04, 0x78, 0x57);
        if ("Orange".equals(name)) return Color.rgb(0xC2, 0x41, 0x0C);
        if ("Pink".equals(name)) return Color.rgb(0xBE, 0x18, 0x5D);
        if ("Black".equals(name)) return Color.rgb(0x2B, 0x2B, 0x30);
        if ("Red".equals(name)) return Color.rgb(0xB9, 0x1C, 0x1C);
        if ("Cyan".equals(name)) return Color.rgb(0x0E, 0x74, 0x90);
        if ("Gold".equals(name)) return Color.rgb(0x92, 0x40, 0x0E);
        return Color.rgb(0x1E, 0x3A, 0x8A); // Blue (deep navy)
    }

    /** Beta11 (Mickey): accent picker shared by Settings and
     *  onboarding step 3 -- same names, same saved preference. */
    private LinearLayout buildAccentChips(
            java.util.function.Consumer<String> onPick) {
        String current = prefs.getString("accent", "Blue");
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < ACCENT_NAMES.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                wrap.addView(row);
            }
            final String name = ACCENT_NAMES[i];
            Button chip = modeButton(
                    (name.equals(current) ? "\u2713 " : "") + name,
                    v -> onPick.accept(name));
            chip.setTextSize(15);
            chip.setTextColor(Color.WHITE);
            chip.setBackground(rounded(accentSwatch(name), 28,
                    name.equals(current) ? FG : STROKE));
            chip.setContentDescription("Accent color: " + name);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(48), 1f);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(chip, lp);
        }
        return wrap;
    }

    private void showAccentDialog() {
        String current = prefs.getString("accent", "Blue");
        LinearLayout body = glassBody();
        for (String name : ACCENT_NAMES) {
            glassRow(body, name, name.equals(current) ? "\u2713" : null,
                    () -> {
                        prefs.edit().putString("accent", name).apply();
                        closeGlassSheet();
                        recreate();
                    });
        }
        showGlassSheet("Accent color", null, body,
                null, null, "Back", () -> refreshSettings(), true);
    }

    private void addWeighted(LinearLayout row, View child) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(child, lp);
    }

    /** Liquid-glass surface: soft white highlight at the top edge
     *  refracting down into the tint, bright rim stroke, big radius. */
    private GradientDrawable rounded(int color, int radiusDp, int strokeColor) {
        int a = Color.alpha(color);
        int top = Color.argb(Math.min(255, a + 26),
                blend(Color.red(color), 255, 0.30f),
                blend(Color.green(color), 255, 0.30f),
                blend(Color.blue(color), 255, 0.30f));
        int mid = Color.argb(a, blend(Color.red(color), 255, 0.10f),
                blend(Color.green(color), 255, 0.10f),
                blend(Color.blue(color), 255, 0.10f));
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, mid, color});
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private static int blend(int from, int to, float f) {
        return Math.round(from + (to - from) * f);
    }

    /** Beta3: plain dark black background (Mickey: no AI backdrop,
     *  not user-pickable). The glass panels provide all the depth. */
    private GradientDrawable glassBackdrop() {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                LIGHT_MODE ? new int[]{Color.rgb(0xF7, 0xF9, 0xFC),
                        Color.rgb(0xE3, 0xEA, 0xF2)}
                        : new int[]{Color.BLACK, Color.BLACK});
        return g;
    }

    /** Beta10: transient status banner. This is the ONLY
     *  feedback surface now that captions are removed; it shows
     *  in both compact and expanded views and auto-hides. */
    private void showStatus(String speaker, String text) {
        if (text == null || text.trim().isEmpty()
                || statusBanner == null) return;
        String shown = text.trim();
        if (speaker != null && !"SYSTEM".equals(speaker)) {
            shown = speaker + ": " + shown;
        }
        statusBanner.setText(shown);
        statusBanner.setVisibility(View.VISIBLE);
        statusBanner.bringToFront();
        if (statusHide != null) ui.removeCallbacks(statusHide);
        statusHide = () -> statusBanner.setVisibility(View.GONE);
        ui.postDelayed(statusHide, 3000); // Beta11: faster
    }

    /**
     * V5 compact popup. This is intentionally not the old floating-fairy
     * layout: header/status, presence card (no avatar photo),
     * then two rows of large labelled controls.
     */
    private FrameLayout buildFairyLayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackground(glassBackdrop());

        compactContent = new LinearLayout(this);
        compactContent.setOrientation(LinearLayout.VERTICAL);
        compactContent.setPadding(dp(10), dp(10), dp(10), dp(10));
        compactContent.setClipToPadding(false);
        compactContent.setClipChildren(false);
        compactContent.setMinimumWidth(0);
        compactContent.setMinimumHeight(0);
        layer.addView(compactContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header: who this is and what state it is in.
        LinearLayout header = new LinearLayout(this);
        compactHeader = header;
        topLeftBox = header;
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleBox = new LinearLayout(this);
        compactTitleBox = titleBox;
        titleBox.setOrientation(LinearLayout.VERTICAL);
        // Beta10 (Mickey): title+version+clock/battery in ONE pill.
        titleBox.setBackground(rounded(SURFACE_2, 28, STROKE));
        titleBox.setPadding(dp(14), dp(6), dp(14), dp(6));
        TextView title = new TextView(this);
        title.setText("Muse Quest 1.2 Beta 6");
        title.setTextColor(FG);
        title.setTextSize(26);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleViews.add(title);
        titleBox.addView(title);
        TextView beta = new TextView(this);
        beta.setText("Muse Quest 1.2 Beta 6");
        beta.setTextColor(MUTED);
        beta.setTextSize(13);
        beta.setSingleLine(true);
        beta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        versionViews.add(beta);
        beta.setVisibility(View.GONE); // title already carries full version (Mickey)
        TextView clockBattery = new TextView(this);
        clockBattery.setTextColor(FG);
        clockBattery.setTextSize(17);
        clockBattery.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        clockBattery.setSingleLine(true);
        clockBattery.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleBox.addView(clockBattery);
        if (clockBatteryPanel == null) clockBatteryPanel = clockBattery;
        else clockBatteryCompact = clockBattery;
        header.addView(titleBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout pill = new LinearLayout(this);
        compactStatusPill = pill;
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(8), dp(7), dp(8), dp(7));
        pill.setBackground(rounded(SURFACE_2, 28, STROKE));
        compactStatusDot = new TextView(this);
        compactStatusDot.setText("●");
        compactStatusDot.setTextColor(MUTED);
        compactStatusDot.setTextSize(14);
        pill.addView(compactStatusDot);
        compactStatus = new TextView(this);
        compactStatus.setText(" Idle");
        compactStatus.setTextColor(FG);
        compactStatus.setTextSize(15);
        compactStatus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        pill.addView(compactStatus);
        callTimerCompact = new TextView(this);
        callTimerCompact.setTextColor(FG);
        callTimerCompact.setTextSize(15);
        callTimerCompact.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        callTimerCompact.setSingleLine(true);
        callTimerCompact.setVisibility(View.GONE);
        pill.addView(callTimerCompact);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                0, dp(40), 0.55f);
        pillLp.rightMargin = dp(4);
        header.addView(pill, pillLp);

        // Small Wake glass button up top,
        // next to CC; the dock below keeps the big Call target.
        btnCompactWake = modeButton("Wake: Off", v -> cycleVoiceMode());
        btnCompactWake.setContentDescription("Toggle listening for Hey, " + museName());
        btnCompactWake.setTextSize(14);
        LinearLayout.LayoutParams wakeLp =
                new LinearLayout.LayoutParams(0, dp(40), 0.95f);
        wakeLp.rightMargin = dp(4);
        header.addView(btnCompactWake, wakeLp);


        // Beta17 (Mickey): Mute left the top bar -- small mute now
        // sits right of the compact Hang up button (dock below).
        // Beta16: Auto/Settings in this same top row; no Browser.
        addHeaderToolsTo(header, true);
        registerHeaderViews(header, compactTitleBox, compactHeaderViews);
        compactContent.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Beta3 presence card: no avatar photo (other users can't
        // supply one). A polished glass card with a live status dot,
        // big state word and detail line. It is the only weighted
        // (flexible) region, so resizing portrait/landscape and
        // bigger/smaller grows/shrinks this card first and never
        // squeezes the button dock.
        LinearLayout stage = new LinearLayout(this);
        compactStage = stage;
        stage.setMinimumHeight(0);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setGravity(Gravity.CENTER);
        stage.setPadding(dp(24), dp(18), dp(24), dp(18));
        stage.setBackground(rounded(SURFACE, 32, STROKE));
        stage.setElevation(dp(8));
        presenceDot = new TextView(this);
        presenceDot.setText("\u25CF");
        presenceDot.setTextColor(MUTED);
        presenceDot.setTextSize(20);
        presenceDot.setGravity(Gravity.CENTER);
        stage.addView(presenceDot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        presenceTitle = new TextView(this);
        presenceTitle.setText("Idle");
        presenceTitle.setTextColor(FG);
        presenceTitle.setTextSize(34);
        presenceTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        presenceTitle.setGravity(Gravity.CENTER);
        presenceTitle.setPadding(0, dp(6), 0, dp(4));
        stage.addView(presenceTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        micStatus = new TextView(this);
        micStatus.setTextColor(MUTED);
        micStatus.setTextSize(16);
        micStatus.setGravity(Gravity.CENTER);
        micStatus.setMaxLines(3);
        stage.addView(micStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Beta11 (Mickey): fill the compact stage's empty space
        // with useful info -- big clock + battery/date under the
        // call state (presenceTitle/micStatus above).
        compactBigClock = new TextView(this);
        compactBigClock.setTextColor(FG);
        compactBigClock.setTextSize(46);
        compactBigClock.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        compactBigClock.setGravity(Gravity.CENTER);
        compactBigClock.setPadding(0, dp(18), 0, 0);
        stage.addView(compactBigClock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        compactBigBattery = new TextView(this);
        compactBigBattery.setTextColor(MUTED);
        compactBigBattery.setTextSize(18);
        compactBigBattery.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        compactBigBattery.setGravity(Gravity.CENTER);
        compactBigBattery.setPadding(0, dp(4), 0, 0);
        stage.addView(compactBigBattery, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        stageLp.topMargin = dp(12);
        stageLp.bottomMargin = dp(12);
        compactContent.addView(stage, stageLp);
        // AvatarView kept off-screen only so legacy state calls stay
        // valid; nothing of it is drawn in beta3.
        fairy = new AvatarView(this);
        fairy.setVisibility(View.GONE);
        layer.addView(fairy, new FrameLayout.LayoutParams(1, 1));

        // Legacy views kept only so older camera/status paths cannot NPE.
        transcript = new TextView(this);
        transcript.setVisibility(View.GONE);
        layer.addView(transcript);
        infoCard = new TextView(this);
        infoCard.setVisibility(View.GONE);
        layer.addView(infoCard);

        LinearLayout quickRow = buildQuickPromptRow();
        LinearLayout.LayoutParams quickLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        quickLp.bottomMargin = dp(8);
        compactContent.addView(quickRow, quickLp);

        // Dictation actions appear only when there is text to act on.
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        btnInsert = modeButton("Insert", v -> insertPending(false));
        btnCopy = modeButton("Copy", v -> copyPending());
        btnCancelSend = modeButton("Cancel send", v -> cancelCountdown());
        btnInsert.setVisibility(View.GONE);
        btnCopy.setVisibility(View.GONE);
        btnCancelSend.setVisibility(View.GONE);
        addWeighted(actions, btnInsert);
        addWeighted(actions, btnCopy);
        addWeighted(actions, btnCancelSend);
        compactContent.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Beta16 (Mickey): one big Start call/Hang up button on the
        // top row; Dictate/Camera/Chat equal-sized and centered on
        // the bottom row (was: off-center, Hang up slightly larger).
        LinearLayout dock = new LinearLayout(this);
        bottomBox = dock;
        dock.setOrientation(LinearLayout.VERTICAL);
        // Beta12 (Mickey): same no-clip/top-room fix as expanded.
        dock.setPadding(0, dp(6), 0, 0);
        dock.setClipToPadding(false);
        dock.setClipChildren(false);
        btnCompactCall = modeButton("Call " + museName(), v -> toggleCall());
        btnCompactCall.setContentDescription("Start or end the voice call");
        btnCompactCall.setTextSize(24); // 1.1.1 Beta2 (Mickey): Beta1 28 was a little too big
        // Beta17 (Mickey): regular/compact view -- little Mute
        // button right of Hang up, about 1/8 of the row (weights
        // 7:1), same height as Hang up so it stays pressable.
        // Red when muted, regular color when live.
        LinearLayout callRow = new LinearLayout(this);
        callRow.setOrientation(LinearLayout.HORIZONTAL);
        callRow.setGravity(Gravity.CENTER_VERTICAL);
        callRow.setClipToPadding(false);
        callRow.setClipChildren(false);
        LinearLayout.LayoutParams callLp = new LinearLayout.LayoutParams(
                0, dp(64), 7f);
        callLp.setMargins(dp(4), dp(6), dp(4), dp(4));
        callRow.addView(btnCompactCall, callLp);
        btnCompactMute = modeButton("Mute", v -> toggleMute());
        btnCompactMute.setContentDescription("Mute microphone in call");
        btnCompactMute.setTextSize(17); // 1.1.1 Beta2: midway (1.1: 13, Beta1: 20)
        btnCompactMute.setPadding(dp(2), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams cmLp = new LinearLayout.LayoutParams(
                0, dp(64), 1f);
        cmLp.setMargins(0, dp(6), dp(4), dp(4));
        callRow.addView(btnCompactMute, cmLp);
        dock.addView(callRow);

        LinearLayout secondary = new LinearLayout(this);
        secondary.setOrientation(LinearLayout.HORIZONTAL);
        secondary.setGravity(Gravity.CENTER);
        btnDictate = modeButton("Dictate", v -> toggleDictation());
        btnDictate.setContentDescription("Dictate a text message");
        btnDictate.setTextSize(20); // 1.1.1 Beta2: midway (1.1: 18, Beta1: 24)
        btnCamera = modeButton("Camera", v -> captureAndAsk());
        btnCamera.setContentDescription("Ask about what the Quest cameras see");
        btnCamera.setTextSize(20); // 1.1.1 Beta2: midway (1.1: 18, Beta1: 24)
        btnCompactChat = modeButton("Chat", v -> setFairyMode(false));
        btnCompactChat.setContentDescription("Open the full muse.ai chat panel");
        btnCompactChat.setTextSize(20); // 1.1.1 Beta2: midway (1.1: 18, Beta1: 24)
        btnScreenshotCompact = modeButton("Screenshot", v -> requestScreenshot());
        btnScreenshotCompact.setContentDescription(
                "Share a screenshot of your whole Quest view with your Muse");
        btnScreenshotCompact.setTextSize(19); // 1.1.1 Beta2: longest label, midway
        btnScreenshotCompact.setPadding(dp(2), dp(2), dp(2), dp(2));
        addWeighted(secondary, btnDictate);
        addWeighted(secondary, btnCamera);
        addWeighted(secondary, btnScreenshotCompact);
        addWeighted(secondary, btnCompactChat);
        dock.addView(secondary);
        compactContent.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Compatibility aliases for existing state code. The visible
        // compact call button is the hang-up control during a call.
        micCycle = btnCompactWake;
        btnHangup = btnCompactCall;

        // Camera permission recovery / projection fallback overlays.
        btnCamSettings = horizonButton("Open settings", v -> openAppSettings());
        btnCamSettings.setContentDescription("Open Muse Quest settings to grant the camera permission");
        btnCamSettings.setVisibility(View.GONE);
        btnCamSettings.setElevation(dp(24));
        FrameLayout.LayoutParams splp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        splp.topMargin = dp(76);
        layer.addView(btnCamSettings, splp);

        btnProjection = horizonButton("Share screen (plan B)", v -> requestProjection());
        btnProjection.setContentDescription("MediaProjection fallback: share the MR screen");
        btnProjection.setVisibility(View.GONE);
        btnProjection.setElevation(dp(25));
        FrameLayout.LayoutParams pblp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pblp.topMargin = dp(140);
        layer.addView(btnProjection, pblp);

        // Camera mode: reticle + recording controls over a clean layer.
        reticle = new ReticleView(this);
        reticle.setVisibility(View.GONE);
        layer.addView(reticle, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        recLabel = new TextView(this);
        recLabel.setTextColor(Color.rgb(0xFF, 0x5C, 0x6E));
        recLabel.setTextSize(17);
        recLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        recLabel.setPadding(dp(12), dp(8), dp(12), dp(8));
        recLabel.setBackground(rounded(Color.argb(210, 0x0B, 0x0E, 0x14), 18, STROKE));
        recLabel.setVisibility(View.GONE);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        rlp.topMargin = dp(14); rlp.leftMargin = dp(14);
        layer.addView(recLabel, rlp);

        btnCamClose = horizonButton("Exit camera", v -> exitCameraMode());
        btnCamClose.setContentDescription("Exit camera mode and go back to Muse Quest");
        btnCamClose.setVisibility(View.GONE);
        FrameLayout.LayoutParams xlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56), Gravity.TOP | Gravity.END);
        xlp.topMargin = dp(12); xlp.rightMargin = dp(12);
        layer.addView(btnCamClose, xlp);

        camStatus = new TextView(this);
        camStatus.setTextColor(FG);
        camStatus.setTextSize(17);
        camStatus.setGravity(Gravity.CENTER);
        camStatus.setPadding(dp(18), dp(14), dp(18), dp(14));
        camStatus.setBackground(rounded(Color.argb(235, 0x17, 0x1D, 0x28), 24, STROKE));
        camStatus.setVisibility(View.GONE);
        FrameLayout.LayoutParams cslp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cslp.leftMargin = dp(16); cslp.rightMargin = dp(16); cslp.bottomMargin = dp(142);
        layer.addView(camStatus, cslp);

        camHint = new TextView(this);
        camHint.setTextColor(Color.rgb(0xBA, 0xE6, 0xFD));
        camHint.setTextSize(18);
        camHint.setGravity(Gravity.CENTER);
        camHint.setMaxLines(3);
        camHint.setPadding(dp(16), dp(10), dp(16), dp(10));
        camHint.setBackground(rounded(Color.argb(220, 0x0B, 0x0E, 0x14), 20, STROKE));
        camHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams chlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        chlp.leftMargin = dp(16); chlp.rightMargin = dp(16); chlp.bottomMargin = dp(78);
        layer.addView(camHint, chlp);

        btnCamSend = horizonButton("Send now", v -> {
            if (!clipRecording) return;
            if (callActive || callStarting) finishClip("");
            else voice.finishDictation();
        });
        btnCamSend.setContentDescription("Finish the clip and send it now");
        btnCamSend.setVisibility(View.GONE);
        FrameLayout.LayoutParams bslp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bslp.bottomMargin = dp(14);
        layer.addView(btnCamSend, bslp);
        return layer;
    }

    /**
     * Beta13 responsive pass (Mickey: shrinking the panel cut content
     * off -- that part of the screen "didn't exist"). Root causes:
     * manifest min 320x500 cropped smaller Horizon frames, fixed-width
     * header buttons overflowed, fixed vertical heights overflowed,
     * and this pass keyed off Configuration which Horizon panel
     * resize does not reliably update. Now: min 240x320, every header
     * control weighted/shrinkable in ONE top row, and this runs from
     * the root layout listener with the actual panel size. Secondary
     * UI collapses first (presence stage, clock, version line, quick
     * prompts); Call/Dictate/Camera/Chat stay visible.
     */
    /** Beta15: remember each top-row control + its Beta14 shrink
     *  weight, and give buttons minimal side padding so wrap-content
     *  really is just the word plus a little breathing room. */
    private void registerHeaderViews(LinearLayout row, View titleBox,
            java.util.List<View> out) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            if (v == titleBox) continue;
            out.add(v);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            headerWeights.put(v, lp instanceof LinearLayout.LayoutParams
                    ? ((LinearLayout.LayoutParams) lp).weight : 0f);
            if (v instanceof Button && v != btnReload)
                v.setPadding(dp(12), dp(8), dp(12), dp(8));
        }
    }

    /** Beta16 (Mickey): top-bar buttons a little larger than
     *  Beta15, ALL the same size as each other, easy to press, not
     *  so big they condense, with a bit more space between the
     *  Muse Quest/version title and the buttons. When equal-width
     *  buttons + title fit, each button gets the widest label's
     *  width (min 68dp); when they do not fit (narrow panel), they
     *  fall back to equal weights so they stay the same size as
     *  each other while shrinking/ellipsizing -- resize never
     *  clips. The status pill is not a button: it hugs its text. */
    private void applyHeaderHug(java.util.List<View> views,
            LinearLayout titleBox, int wDp) {
        if (views.isEmpty() || titleBox == null) return;
        int unspecified = View.MeasureSpec.makeMeasureSpec(
                0, View.MeasureSpec.UNSPECIFIED);
        titleBox.measure(unspecified, unspecified);
        int titleW = titleBox.getMeasuredWidth();
        int widest = dp(68);
        int pillW = 0, buttons = 0;
        for (View v : views) {
            if (v.getVisibility() == View.GONE) continue;
            v.measure(unspecified, unspecified);
            if (v == btnReload) {
                // Beta11: icon button hugs the glyph, not equal width.
                pillW += dp(48) + dp(6);
            } else if (v instanceof Button) {
                buttons++;
                widest = Math.max(widest, v.getMeasuredWidth());
            } else {
                pillW += v.getMeasuredWidth() + dp(6);
            }
        }
        // Title + extra title gap + pill + equal buttons + gaps.
        int need = titleW + dp(16) + pillW
                + buttons * (widest + dp(6));
        boolean equal = need <= dp(wDp) - dp(16);
        for (View v : views) {
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) v.getLayoutParams();
            if (lp == null) continue;
            lp.setMargins(dp(3), 0, dp(3), 0);
            if (v == btnReload) {
                lp.width = dp(48);
                lp.weight = 0f;
                v.setPadding(0, 0, 0, 0);
            } else if (v instanceof Button) {
                if (equal) {
                    lp.width = widest;
                    lp.weight = 0f;
                } else {
                    lp.width = 0;
                    lp.weight = 1f; // same size as each other
                }
            } else {
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                lp.weight = 0f;
            }
            v.setLayoutParams(lp);
        }
        LinearLayout.LayoutParams tlp =
                (LinearLayout.LayoutParams) titleBox.getLayoutParams();
        if (tlp != null) {
            // Beta11 (Mickey): header pill shrinks to fit its text
            // when everything fits; only on narrow panels does it
            // take leftover space and ellipsize instead of clipping.
            if (equal) {
                tlp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                tlp.weight = 0f;
            } else {
                tlp.width = 0;
                tlp.weight = 1f;
            }
            tlp.rightMargin = dp(14); // space before the buttons
            titleBox.setLayoutParams(tlp);
        }
    }

    private void applyResponsiveLayout() {
        android.content.res.Configuration cfg =
                getResources().getConfiguration();
        applyResponsiveLayout(cfg.screenWidthDp, cfg.screenHeightDp);
    }

    private void setLpHeight(View v, int hDp) {
        if (v == null) return;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null && lp.height != dp(hDp)) {
            lp.height = dp(hDp);
            v.setLayoutParams(lp);
        }
    }

    private void applyResponsiveLayout(int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (w == lastResponsiveW && h == lastResponsiveH) return;
        lastResponsiveW = w; lastResponsiveH = h;
        boolean narrow = w < 520;
        boolean veryNarrow = w < 380;
        boolean shortH = h < 560;
        boolean veryShort = h < 440;
        // Status pill collapses to its dot when narrow.
        if (compactStatus != null)
            compactStatus.setVisibility(narrow ? View.GONE : View.VISIBLE);
        if (panelStatus != null)
            panelStatus.setVisibility(narrow ? View.GONE : View.VISIBLE);
        // Title/version/clock shrink, then secondary lines collapse.
        for (TextView t : titleViews)
            t.setTextSize(veryNarrow ? 14 : narrow ? 16 : 20);
        for (TextView t : versionViews) {
            t.setTextSize(veryNarrow ? 10 : 12);
            t.setVisibility(veryShort ? View.GONE : View.VISIBLE);
        }
        int clockVis = veryNarrow ? View.GONE : View.VISIBLE;
        if (clockBatteryCompact != null)
            clockBatteryCompact.setVisibility(clockVis);
        if (clockBatteryPanel != null)
            clockBatteryPanel.setVisibility(clockVis);
        // One top row: all controls smaller + shrinkable.
        int headH = veryShort ? 38 : 46;
        Button[] head = {btnWake, btnCompactWake};
        for (Button b : head) {
            setLpHeight(b, headH);
            if (b != null) b.setTextSize(veryNarrow ? 11 : 14);
        }
        // Beta12: reload icon is drawn at fixed size; only the
        // button height follows the header.
        setLpHeight(btnReload, headH);
        for (Button b : headerToolButtons) {
            setLpHeight(b, headH);
            b.setTextSize(veryNarrow ? 11 : 14);
        }
        if (compactStatusPill != null) setLpHeight(compactStatusPill, headH);
        if (panelStatusPill != null) setLpHeight(panelStatusPill, headH);
        if (expandedBar != null)
            expandedBar.setPadding(dp(8), dp(veryShort ? 4 : 8),
                    dp(6), dp(veryShort ? 4 : 8));
        if (compactContent != null) {
            int pad = veryShort ? 6 : 10;
            compactContent.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        }
        // Presence stage is secondary: shrink, then collapse entirely
        // on short panels so the dock always fits.
        if (compactStage != null)
            compactStage.setVisibility(h < 520 ? View.GONE : View.VISIBLE);
        if (micStatus != null) {
            micStatus.setMaxLines(shortH ? 2 : 3);
            micStatus.setVisibility(h < 600 ? View.GONE : View.VISIBLE);
        }
        if (presenceTitle != null) presenceTitle.setTextSize(shortH ? 24 : 34);
        if (compactBigClock != null) compactBigClock.setTextSize(shortH ? 32 : 46);
        if (presenceDot != null) presenceDot.setTextSize(shortH ? 14 : 20);
        // Quick prompts are optional: collapse on very short panels.
        for (LinearLayout row : quickPromptRows)
            row.setVisibility(quickPromptsEnabled() && !veryShort
                    ? View.VISIBLE : View.GONE);
        // Primary controls stay visible, just shorter.
        setLpHeight(btnCompactCall, veryShort ? 46 : shortH ? 54 : 64);
        setLpHeight(btnCompactMute, veryShort ? 46 : shortH ? 54 : 64);
        if (btnCompactMute != null)
            btnCompactMute.setTextSize(veryNarrow ? 12 : narrow ? 14 : 17);
        // Beta16: bottom row Dictate/Camera/Chat one equal height.
        setLpHeight(btnDictate, veryShort ? 42 : shortH ? 50 : 56);
        setLpHeight(btnCamera, veryShort ? 42 : shortH ? 50 : 56);
        setLpHeight(btnCompactChat, veryShort ? 42 : shortH ? 50 : 56);
        setLpHeight(btnScreenshotCompact, veryShort ? 42 : shortH ? 50 : 56);
        setLpHeight(btnOpen, veryShort ? 46 : shortH ? 54 : 60);
        setLpHeight(btnMute, veryShort ? 46 : shortH ? 54 : 60);
        if (btnMute != null) btnMute.setTextSize(veryNarrow ? 12 : narrow ? 14 : 17);
        setLpHeight(btnDictatePanel, veryShort ? 42 : shortH ? 50 : 56);
        setLpHeight(btnCameraPanel, veryShort ? 42 : shortH ? 50 : 56);
        // Beta17: Compact sits in that same row, same height.
        setLpHeight(fairyToggle, veryShort ? 42 : shortH ? 50 : 56);
        setLpHeight(btnScreenshotPanel, veryShort ? 42 : shortH ? 50 : 56);
        // 1.1.1 Beta2 (Mickey): Beta1 text was a little too
        // big, so midway sizes in both views (Call/Hang up
        // 24, row 20); step down on narrow panels so labels fit.
        int bigText = veryNarrow ? 18 : narrow ? 21 : 24;
        int rowText = veryNarrow ? 15 : narrow ? 17 : 20;
        rowTextSize = rowText;
        if (btnOpen != null) btnOpen.setTextSize(bigText);
        if (btnCompactCall != null) btnCompactCall.setTextSize(bigText);
        for (Button b : new Button[]{btnDictatePanel, btnCameraPanel,
                fairyToggle, btnDictate, btnCamera, btnCompactChat,
                btnScreenshotPanel, btnScreenshotCompact}) {
            if (b != null) b.setTextSize(rowText);
        }
        int shotText = veryNarrow ? 14 : narrow ? 16 : 19;
        if (btnScreenshotPanel != null) btnScreenshotPanel.setTextSize(shotText);
        if (btnScreenshotCompact != null) btnScreenshotCompact.setTextSize(shotText);
        // 1.1.1 Beta1/Beta2: keep Dictate listening label stepped down.
        if (dictating) {
            int listenText = Math.max(13, rowText * 2 / 3);
            if (btnDictatePanel != null) btnDictatePanel.setTextSize(listenText);
            if (btnDictate != null) btnDictate.setTextSize(listenText);
        }
        setLpHeight(btnInsert, veryShort ? 38 : 48);
        setLpHeight(btnCopy, veryShort ? 38 : 48);
        setLpHeight(btnCancelSend, veryShort ? 38 : 48);
        // Beta16: equal-size top buttons; equal-weight shrink when narrow.
        applyHeaderHug(expandedHeaderViews, expandedTitleBox, w);
        applyHeaderHug(compactHeaderViews, compactTitleBox, w);
    }

    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        lastResponsiveW = -1; lastResponsiveH = -1;
        applyResponsiveLayout(newConfig.screenWidthDp,
                newConfig.screenHeightDp);
    }

    private void toggleMode3d() {
        boolean on = !fairy.isMode3d();
        fairy.setMode3d(on);
        prefs.edit().putBoolean("mode3d", on).apply();
        showBubble(on ? "3D avatar on" : "2D avatar on", 3500);
    }

    /**
     * Beta3 settings menu: updates live here (Mickey asked for a
     * settings menu where updates can go), alongside the CC and Wake
     * toggles and auto-send. The small Wake button stays up top in
     * both headers; this menu mirrors it for discoverability.
     */
    /** Beta8: the user's own Muse name (default "Muse"). */
    private String museName() { return MuseName.get(this); }

    private String speakerLabel() { return MuseName.speakerLabel(this); }

    /**
     * Beta8 first-run setup / Settings edit: "What's your Muse's name?"
     * Typed name only -- no preset toggle. Save stores it (blank saves
     * the default "Muse"); Skip on first run also stores "Muse" so the
     * setup shows once. The name drives Call <name>, status
     * text, and the "Hey, <name>" wake phrase.
     */
    private void showMuseNameDialog(boolean firstRun) {
        if (firstRun) { showOnboarding(2); return; }
        LinearLayout body = glassBody();
        body.addView(glassText("Used on the Call button, status text, "
                + "and the wake phrase \u201cHey, <name>\u201d. "
                + "\u201cHey, Muse\u201d always works as a fallback. "
                + "If the name is spelled unusually, add how it "
                + "sounds in the pronunciation field.", 16, MUTED, false));
        EditText input = glassInput("Muse", museName());
        body.addView(input);
        EditText pron = glassInput(
                "Wake pronunciation (optional, e.g. soods)",
                MuseName.pronunciation(this));
        body.addView(pron);
        showGlassSheet("What's your Muse's name?", null, body,
                "Save", () -> {
                    applyMuseName(input.getText().toString(),
                            pron.getText().toString());
                    refreshSettings();
                },
                "Back", () -> refreshSettings(), true);
    }

    private void applyMuseName(String raw, String pronunciation) {
        String oldName = museName();
        MuseName.set(this, raw);
        MuseName.setPronunciation(this, pronunciation);
        String name = museName();
        if (btnCompactCall != null && !callActive && !callStarting)
            btnCompactCall.setText("Call " + name);
        if (btnWake != null)
            btnWake.setContentDescription("Toggle listening for Hey, " + name);
        if (btnCompactWake != null)
            btnCompactWake.setContentDescription("Toggle listening for Hey, " + name);
        if (!oldName.equals(name) && micStatus != null
                && micStatus.getText() != null) {
            micStatus.setText(micStatus.getText().toString()
                    .replace(oldName, name));
        }
        refreshVoiceButtons();
        updateMicStatus();
        // Rebuild the wake grammar with the new name if listening is on.
        if (!callActive && !callStarting
                && prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE) {
            voice.setMode(VoiceEngine.MODE_OFF);
            voice.setMode(VoiceEngine.MODE_WAKE);
            WakeService.start(this);
            WakeService.command(this, WakeService.ACTION_FOREGROUND);
        }
        showBubble("Your Muse is \u201c" + name + "\u201d. Say \u201cHey, "
                + name + "\u201d to call.", 6000);
    }

    /** Beta9: edit only the wake pronunciation. Blank = use name. */
    private void showPronunciationDialog() {
        LinearLayout body = glassBody();
        body.addView(glassText("How \u201c" + museName()
                + "\u201d sounds, spelled with common English words. "
                + "The wake phrase becomes \u201cHey, "
                + "<pronunciation>\u201d; the display name does not "
                + "change. Leave blank to use the name itself.",
                16, MUTED, false));
        EditText input = glassInput("e.g. soods (blank uses the name)",
                MuseName.pronunciation(this));
        body.addView(input);
        showGlassSheet("Wake pronunciation", null, body,
                "Save", () -> {
                    MuseName.setPronunciation(this,
                            input.getText().toString());
                    applyMuseName(museName(),
                            MuseName.pronunciation(this));
                    refreshSettings();
                },
                "Back", () -> refreshSettings(), true);
    }

    /** Beta11 appearance picker: two preview cards, glass sheet.
     *  Onboarding appearance is onboarding step 3. */
    private void showAppearanceDialog(boolean onboarding) {
        if (onboarding) { showOnboarding(3); return; }
        String current = prefs.getString("appearance", "Dark");
        LinearLayout body = glassBody();
        body.addView(buildAppearanceCards(current, mode -> {
            prefs.edit().putString("appearance", mode)
                    .putBoolean("appearancePending", false).apply();
            closeGlassSheet();
            if (!mode.equals(current)) recreate();
            else showSettingsMenu();
        }));
        showGlassSheet("Appearance", "Pick how Muse Quest looks.", body,
                null, null, "Back", () -> refreshSettings(), true);
    }

    private void refreshClockBattery() {
        boolean show = prefs.getBoolean("showClockBattery", true);
        String text = "";
        if (show) {
            String time = java.text.DateFormat.getTimeInstance(
                    java.text.DateFormat.SHORT).format(new java.util.Date());
            int pct = -1;
            try {
                android.content.Intent batt = registerReceiver(null,
                        new android.content.IntentFilter(
                                android.content.Intent.ACTION_BATTERY_CHANGED));
                if (batt != null) {
                    int level = batt.getIntExtra(
                            android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = batt.getIntExtra(
                            android.os.BatteryManager.EXTRA_SCALE, 100);
                    if (level >= 0 && scale > 0) pct = level * 100 / scale;
                }
            } catch (Throwable ignored) {}
            text = time + (pct >= 0 ? "  \u2022  " + pct + "%" : "");
        }
        for (TextView tv : new TextView[]{clockBatteryPanel, clockBatteryCompact}) {
            if (tv != null) {
                tv.setText(text);
                tv.setVisibility(show ? View.VISIBLE : View.GONE);
            }
        }
        // Beta11 compact stage: big clock + battery/date.
        if (compactBigClock != null) {
            String time = java.text.DateFormat.getTimeInstance(
                    java.text.DateFormat.SHORT).format(new java.util.Date());
            compactBigClock.setText(show ? time : "");
            compactBigClock.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (compactBigBattery != null) {
            String date = java.text.DateFormat.getDateInstance(
                    java.text.DateFormat.MEDIUM).format(new java.util.Date());
            String batt = text.contains("\u2022")
                    ? text.substring(text.indexOf("\u2022") + 1).trim() : "";
            compactBigBattery.setText(show
                    ? (batt.isEmpty() ? date : "Battery " + batt + "  \u2022  " + date)
                    : "");
            compactBigBattery.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    /** Beta11: test the wake word without starting a call. */
    private void showWakeTestDialog() {
        if (callActive || callStarting) {
            showBubble("Hang up first to test the wake word.", 4000);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            showBubble("Microphone permission needed \u2014 tap Wake first.", 5000);
            return;
        }
        testingWake = true;
        wakeTestHeard = glassText("Listening\u2026 say \u201cHey, "
                + museName() + "\u201d", 18, FG, false);
        LinearLayout body = glassBody();
        body.addView(wakeTestHeard);
        showGlassSheet("Test wake word", null, body,
                "Done", () -> refreshSettings(), null, null, true);
        glassOnClose = () -> testingWake = false;
        chooseVoiceMode(VoiceEngine.MODE_WAKE);
        ui.postDelayed(() -> {
            if (testingWake && glassSheetShowing()) {
                wakeTestHeard.setText("Didn't hear it yet. Try again, "
                        + "or check the pronunciation in Settings.");
            }
        }, 15000);
    }

// ------------------------------------------------ Beta17 glass sheets
    // Mickey: Settings/onboarding/dialogs must look like the app --
    // dark/light liquid glass, pill controls -- not stock Android
    // AlertDialogs. One in-app overlay sheet powers all of them.
    private FrameLayout glassOverlay;
    private ScrollView glassScroll;
    private String glassTitle;
    private int settingsScrollY = 0;
    private boolean glassCancelable = true;
    private Runnable glassOnClose;
    private String onboardingAppearance;

    private int sheetColor() {
        return LIGHT_MODE ? Color.argb(248, 0xF7, 0xF9, 0xFC)
                : Color.argb(248, 0x10, 0x18, 0x26);
    }

    private void closeGlassSheet() {
        if (glassOverlay == null) return;
        if ("Settings".equals(glassTitle) && glassScroll != null) {
            settingsScrollY = glassScroll.getScrollY();
        }
        glassOverlay.setVisibility(View.GONE);
        glassOverlay.removeAllViews();
        Runnable r = glassOnClose;
        glassOnClose = null;
        if (r != null) r.run();
    }

    private boolean glassSheetShowing() {
        return glassOverlay != null
                && glassOverlay.getVisibility() == View.VISIBLE;
    }

    /** Glass sheet: scrim + rounded sheet + scrollable body + pill
     *  footer buttons. Footer actions run after the sheet closes,
     *  so an action may immediately open the next sheet/step. */
    private void showGlassSheet(String title, String subtitle, View body,
            String primaryLabel, Runnable primaryAction,
            String secondaryLabel, Runnable secondaryAction,
            boolean cancelable) {
        if (glassOverlay == null) return;
        // Beta8: remember Settings scroll before rebuilding the sheet
        // (every toggle rebuilds it; it used to jump back to the top).
        if ("Settings".equals(glassTitle) && glassScroll != null
                && glassSheetShowing()) {
            settingsScrollY = glassScroll.getScrollY();
        }
        glassTitle = title;
        glassOnClose = null;
        glassCancelable = cancelable;
        glassOverlay.removeAllViews();
        glassOverlay.setBackgroundColor(LIGHT_MODE
                ? Color.argb(120, 0x3A, 0x47, 0x5A)
                : Color.argb(165, 0, 0, 0));
        glassOverlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        glassOverlay.setOnClickListener(v -> {
            if (glassCancelable) closeGlassSheet();
        });
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(rounded(sheetColor(), 32, STROKE));
        sheet.setElevation(dp(16));
        sheet.setPadding(dp(22), dp(20), dp(22), dp(18));
        sheet.setOnClickListener(v -> { /* absorb scrim taps */ });
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(FG);
        t.setTextSize(25);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        sheet.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = new TextView(this);
            st.setText(subtitle);
            st.setTextColor(MUTED);
            st.setTextSize(15);
            st.setPadding(0, dp(6), 0, dp(4));
            sheet.addView(st);
        }
        // Beta8 (Mickey): only shrink pop-ups that don't need the
        // space. Settings uses all of it and stays full size;
        // low-text sheets (update/screenshot prompts etc.) wrap
        // their content instead of showing a huge empty panel.
        final boolean fullSizeSheet = "Settings".equals(title);
        if (body != null) {
            final int maxScrollH = Math.min(dp(560),
                    (int) (getResources().getDisplayMetrics().heightPixels
                            * 0.68f));
            ScrollView scroll = new ScrollView(this) {
                @Override protected void onMeasure(int wSpec, int hSpec) {
                    if (fullSizeSheet) {
                        super.onMeasure(wSpec, hSpec);
                        return;
                    }
                    int cap = MeasureSpec.makeMeasureSpec(
                            maxScrollH, MeasureSpec.AT_MOST);
                    super.onMeasure(wSpec, cap);
                }
            };
            scroll.setFillViewport(fullSizeSheet);
            glassScroll = scroll;
            scroll.addView(body);
            LinearLayout.LayoutParams slp = fullSizeSheet
                    ? new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                    : new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(10);
            slp.bottomMargin = dp(10);
            sheet.addView(scroll, slp);
        } else {
            glassScroll = null;
        }
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER);
        if (secondaryLabel != null) {
            Button sec = modeButton(secondaryLabel, v -> {
                closeGlassSheet();
                if (secondaryAction != null) secondaryAction.run();
            });
            sec.setTextSize(17);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(58), 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            footer.addView(sec, lp);
        }
        if (primaryLabel != null) {
            Button pri = modeButton(primaryLabel, v -> {
                closeGlassSheet();
                if (primaryAction != null) primaryAction.run();
            });
            pri.setTextSize(18);
            styleButton(pri, ACCENT_DARK);
            pri.setTextColor(Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(58), secondaryLabel == null ? 1f : 1.4f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            footer.addView(pri, lp);
        }
        sheet.addView(footer);
        int sheetW = ViewGroup.LayoutParams.MATCH_PARENT;
        if (!fullSizeSheet) {
            int avail = getResources().getDisplayMetrics().widthPixels
                    - dp(32);
            if (avail > dp(600)) sheetW = dp(600);
        }
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                sheetW,
                fullSizeSheet ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT);
        sheetLp.gravity = Gravity.CENTER;
        glassOverlay.addView(sheet, sheetLp);
        glassOverlay.setVisibility(View.VISIBLE);
        glassOverlay.bringToFront();
        // Beta8: restore Settings scroll after the rebuild lays out.
        if ("Settings".equals(title) && glassScroll != null
                && settingsScrollY > 0) {
            final ScrollView sv = glassScroll;
            final int y = settingsScrollY;
            sv.post(() -> sv.scrollTo(0, y));
        }
    }

    private LinearLayout glassBody() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        return body;
    }

    private TextView glassText(String text, int size, int color,
            boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(2), dp(6), dp(2), dp(6));
        return tv;
    }

    private void glassSection(LinearLayout body, String label) {
        TextView tv = glassText(label.toUpperCase(), 13, MUTED, true);
        tv.setLetterSpacing(0.12f);
        tv.setPadding(dp(6), dp(16), dp(6), dp(4));
        body.addView(tv);
    }

    private void glassRow(LinearLayout body, String label, String value,
            Runnable action) {
        Button b = modeButton(value == null || value.isEmpty()
                ? label : label + "   \u00b7   " + value,
                v -> { if (action != null) action.run(); });
        b.setTextSize(17);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(18), dp(4), dp(14), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        lp.setMargins(0, dp(4), 0, dp(4));
        body.addView(b, lp);
    }

    private void glassToggle(LinearLayout body, String label, String desc,
            boolean on, java.util.function.Consumer<Boolean> action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(rounded(SURFACE, 28, STROKE));
        row.setPadding(dp(18), dp(10), dp(12), dp(10));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView l = glassText(label, 17, FG, true);
        l.setPadding(0, 0, 0, 0);
        texts.addView(l);
        if (desc != null && !desc.isEmpty()) {
            TextView d = glassText(desc, 13, MUTED, false);
            d.setPadding(0, dp(2), dp(8), 0);
            texts.addView(d);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button pill = modeButton(on ? "On" : "Off",
                v -> action.accept(!on));
        pill.setTextSize(16);
        if (on) {
            styleButton(pill, ACCENT_DARK);
            pill.setTextColor(Color.WHITE);
        }
        row.addView(pill, new LinearLayout.LayoutParams(dp(92), dp(48)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        body.addView(row, lp);
    }

    private EditText glassInput(String hint, String text) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(FG);
        e.setTextSize(18);
        e.setSingleLine(true);
        e.setText(text);
        e.setSelection(e.getText().length());
        e.setBackground(rounded(SURFACE_2, 28, STROKE));
        e.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        e.setLayoutParams(lp);
        return e;
    }

    /** Light/Dark preview cards (Beta11 design), shared by
     *  onboarding and Settings appearance. */
    private LinearLayout buildAppearanceCards(String current,
            java.util.function.Consumer<String> onPick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (String mode : new String[]{"Light", "Dark"}) {
            boolean light = "Light".equals(mode);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(14), dp(16), dp(14), dp(14));
            card.setBackground(rounded(light
                    ? Color.rgb(0xF4, 0xF7, 0xFB) : Color.rgb(0x0B, 0x10, 0x18),
                    26, mode.equals(current) ? ACCENT_DARK
                            : Color.argb(90, 0x80, 0x8C, 0x9A)));
            card.setElevation(dp(6));
            TextView t = new TextView(this);
            t.setText("Muse Quest 1.2 Beta 6");
            t.setTextSize(15);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setTextColor(light ? Color.rgb(0x14, 0x20, 0x2E) : Color.WHITE);
            card.addView(t);
            TextView pill = new TextView(this);
            pill.setText("\u25cf  Idle");
            pill.setTextSize(13);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(10), dp(5), dp(10), dp(5));
            pill.setTextColor(light ? Color.rgb(0x14, 0x20, 0x2E) : Color.WHITE);
            pill.setBackground(rounded(light
                    ? Color.argb(230, 0xE2, 0xEC, 0xF7)
                    : Color.argb(200, 0x22, 0x34, 0x4E), 20,
                    Color.argb(90, 0x80, 0x8C, 0x9A)));
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            pillLp.topMargin = dp(10);
            card.addView(pill, pillLp);
            TextView cap = new TextView(this);
            cap.setText("Listening\u2026");
            cap.setTextSize(13);
            cap.setGravity(Gravity.CENTER);
            cap.setPadding(dp(10), dp(8), dp(10), dp(8));
            cap.setTextColor(Color.rgb(0x11, 0x18, 0x27));
            cap.setBackground(rounded(Color.argb(246, 0xEE, 0xF4, 0xFA),
                    18, Color.argb(120, 0xFF, 0xFF, 0xFF)));
            LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            capLp.topMargin = dp(10);
            card.addView(cap, capLp);
            TextView call = new TextView(this);
            call.setText("Call " + museName());
            call.setTextSize(14);
            call.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            call.setGravity(Gravity.CENTER);
            call.setPadding(dp(10), dp(8), dp(10), dp(8));
            call.setTextColor(Color.WHITE);
            call.setBackground(rounded(ACCENT_DARK, 28, 0));
            LinearLayout.LayoutParams callLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            callLp.topMargin = dp(10);
            card.addView(call, callLp);
            TextView label = new TextView(this);
            label.setText((mode.equals(current) ? "\u2713 " : "") + mode);
            label.setTextSize(18);
            label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(12), 0, 0);
            label.setTextColor(light ? Color.rgb(0x14, 0x20, 0x2E) : Color.WHITE);
            card.addView(label);
            card.setContentDescription("Appearance: " + mode);
            card.setOnClickListener(v -> onPick.accept(mode));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            row.addView(card, lp);
        }
        return row;
    }

    // ------------------------------------------------ Beta17 onboarding
    // Fresh installs only; upgraders are marked done silently.
    // Same glass UI as the app. Quick prompts are deliberately NOT
    // mentioned here (Mickey: hidden feature, Settings only).
    private void maybeShowOnboarding() {
        // Beta6 default change migration: anyone who already
        // finished onboarding (or is an upgrader) and never
        // saved a wake-opens choice keeps Panel only.
        if (!prefs.contains("wakeOpensCall")
                && (prefs.getBoolean("onboardingDone", false)
                        || MuseName.isSet(this))) {
            prefs.edit().putBoolean("wakeOpensCall", false).apply();
        }
        // Beta12 (Mickey): Settings "Run onboarding again" replays
        // the full flow for testing without clearing data/sign-in.
        if (prefs.getBoolean("onboardingReplay", false)) {
            int step = prefs.getInt("onboardingStep", 1);
            if (step < 1 || step > 6) step = 1;
            final int s = step;
            ui.postDelayed(() -> {
                if (!isFinishing()) showOnboarding(s);
            }, 600);
            return;
        }
        if (prefs.getBoolean("onboardingDone", false)) return;
        boolean fresh = !MuseName.isSet(this)
                || prefs.getBoolean("appearancePending", false)
                || prefs.getInt("onboardingStep", 0) > 0;
        if (!fresh) {
            prefs.edit().putBoolean("onboardingDone", true).apply();
            return;
        }
        int step = prefs.getInt("onboardingStep", 1);
        if (step < 1 || step > 6) step = 1;
        final int s = step;
        ui.postDelayed(() -> {
            if (!isFinishing()) showOnboarding(s);
        }, 600);
    }

    private boolean onboardingReplay() {
        return prefs.getBoolean("onboardingReplay", false);
    }

    /** Beta12: start (or cancel) an onboarding replay. Cancelling
     *  restores done state; nothing is cleared either way. */
    private void startOnboardingReplay() {
        onboardingAppearance = null;
        prefs.edit().putBoolean("onboardingReplay", true)
                .putBoolean("onboardingDone", false)
                .putInt("onboardingStep", 1).apply();
        showOnboarding(1);
    }

    private void cancelOnboardingReplay() {
        cleanupSignInBanner();
        prefs.edit().putBoolean("onboardingDone", true)
                .remove("onboardingReplay")
                .remove("onboardingStep").apply();
        showBubble("Onboarding replay cancelled \u2014 nothing "
                + "was cleared.", 4000);
    }

    /** Beta14 (Mickey): finish onboarding from the "You're set"
     *  screen, with or without the guided tour. Both paths mark
     *  onboarding done, clear replay/step state, and arm wake
     *  listening when enabled; only the tour differs. The sheet
     *  is already closed by the caller (footer handler or the
     *  Skip tour row). */
    private void finishOnboarding(boolean withTour) {
        prefs.edit().putBoolean("onboardingDone", true)
                .putBoolean("appearancePending", false)
                .remove("onboardingReplay")
                .remove("onboardingStep").apply();
        if (prefs.getBoolean("wakeOnLaunch", true)) {
            chooseVoiceMode(VoiceEngine.MODE_WAKE);
        }
        if (withTour) startTour();
    }

    private void showOnboarding(int step) {
        cleanupSignInBanner();
        prefs.edit().putInt("onboardingStep", step).apply();
        String dots = "Step " + step + " of 6";
        if (step == 1) {
            LinearLayout body = glassBody();
            body.addView(glassText("Muse Quest puts your Muse in a "
                    + "Quest panel: say \u201cHey, <name>\u201d to start "
                    + "a voice call, use the compact popup, and open "
                    + "the full chat whenever you want.",
                    17, FG, false));
            body.addView(glassText("A few quick questions, then sign "
                    + "in to muse.ai in the panel. Everything here can "
                    + "be changed later in Settings.", 16, MUTED, false));
            showGlassSheet("Welcome to Muse Quest", dots, body,
                    "Continue", () -> showOnboarding(2),
                    onboardingReplay() ? "Cancel" : null,
                    onboardingReplay()
                            ? () -> cancelOnboardingReplay() : null,
                    false);
        } else if (step == 2) {
            LinearLayout body = glassBody();
            body.addView(glassText("It'll be used on the Call button, "
                    + "status text, and the wake phrase \u201cHey, <name>\u201d. "
                    + "Leave it blank to just use \u201cMuse\u201d. "
                    + "\u201cHey, Muse\u201d always works as a fallback.",
                    16, MUTED, false));
            EditText input = glassInput("Muse",
                    MuseName.isSet(this) ? museName() : "");
            body.addView(input);
            EditText pron = glassInput(
                    "Wake pronunciation (optional, e.g. soods)",
                    MuseName.pronunciation(this));
            body.addView(pron);
            showGlassSheet("What's your Muse's name?", dots, body,
                    "Continue", () -> {
                        applyMuseName(input.getText().toString(),
                                pron.getText().toString());
                        showOnboarding(3);
                    },
                    "Skip", () -> {
                        // Beta12 replay: Skip keeps the current
                        // name instead of clearing it.
                        if (!onboardingReplay()) applyMuseName("", "");
                        showOnboarding(3);
                    }, false);
        } else if (step == 3) {
            if (onboardingAppearance == null)
                onboardingAppearance = prefs.getString("appearance", "Dark");
            LinearLayout body = glassBody();
            body.addView(buildAppearanceCards(onboardingAppearance,
                    mode -> {
                        onboardingAppearance = mode;
                        showOnboarding(3);
                    }));
            body.addView(glassText("Pick how Muse Quest looks. You "
                    + "can change this any time in Settings.",
                    16, MUTED, false));
            // Beta11 (Mickey): accent color picker in onboarding,
            // same picker/preference as Settings.
            body.addView(glassText("Accent color", 16, FG, true));
            body.addView(buildAccentChips(name -> {
                if (!name.equals(prefs.getString("accent", "Blue"))) {
                    prefs.edit().putString("accent", name)
                            .putInt("onboardingStep", 3).apply();
                    recreate(); // re-tint; onboarding resumes at step 3
                }
            }));
            showGlassSheet("Light or Dark?", dots, body,
                    "Continue", () -> {
                        String mode = onboardingAppearance;
                        boolean changed = mode != null
                                && !mode.equals(prefs.getString(
                                        "appearance", "Dark"));
                        prefs.edit().putString("appearance", mode)
                                .putBoolean("appearancePending", false)
                                .putInt("onboardingStep", 4).apply();
                        if (changed) recreate();
                        else showOnboarding(4);
                    },
                    "Back", () -> showOnboarding(2), false);
        } else if (step == 4) {
            LinearLayout body = glassBody();
            body.addView(glassText("Your current settings are "
                    + "shown. Change any of them now, or later in "
                    + "Settings.", 16, MUTED, false));
            glassToggle(body, "Wake listening on launch",
                    "Listen for \u201cHey, " + museName() + "\u201d when "
                            + "the app opens",
                    prefs.getBoolean("wakeOnLaunch", true), next -> {
                        prefs.edit().putBoolean("wakeOnLaunch", next).apply();
                        showOnboarding(4);
                    });
            // Beta6 (Mickey): important wake settings in
            // onboarding. Beta channel and quick prompts stay
            // Settings-only / out of onboarding, as before.
            glassToggle(body, "Background listening",
                    "Keep listening for \u201cHey, " + museName()
                            + "\u201d when this panel is minimized",
                    WakeService.backgroundListeningEnabled(this), next -> {
                        prefs.edit().putBoolean(
                                WakeService.PREF_BACKGROUND_LISTENING,
                                next).apply();
                        if (!next) WakeService.stop(this);
                        showOnboarding(4);
                    });
            glassToggle(body, "Wake phrase opens straight into call",
                    "On by default. Off: background \u201cHey, "
                            + museName() + "\u201d opens the panel only",
                    wakeOpensCall(), next -> {
                        prefs.edit().putBoolean("wakeOpensCall", next)
                                .apply();
                        showOnboarding(4);
                    });
            glassToggle(body, "Auto hang-up watchdog",
                    "Force-end a call that stays stuck 5 seconds "
                            + "after hang-up",
                    hangupWatchdogEnabled(), next -> {
                        prefs.edit().putBoolean("hangupWatchdog", next)
                                .apply();
                        showOnboarding(4);
                    });
            showGlassSheet("Default settings", dots, body,
                    "Continue", () -> showOnboarding(5),
                    "Back", () -> showOnboarding(3), false);
        } else if (step == 5) {
            // Beta9 (Mickey): signing in is a real onboarding step,
            // not just a line of text at the end. muse.ai's own
            // sign-in runs in the panel WebView; the app never sees
            // or collects credentials.
            LinearLayout body = glassBody();
            body.addView(glassText("Sign in to your Muse account "
                    + "so this panel is your Muse, with your memory "
                    + "and conversations.", 17, FG, false));
            body.addView(glassText("You'll sign in on muse.ai "
                    + "itself, right here in the panel \u2014 Muse "
                    + "Quest never sees your password. You can also "
                    + "skip and sign in later.", 16, MUTED, false));
            showGlassSheet("Sign in to Muse", dots, body,
                    "Sign in to Muse", () -> beginOnboardingSignIn(),
                    "Skip for now", () -> showOnboarding(6), false);
        } else {
            LinearLayout body = glassBody();
            body.addView(glassText("Say \u201cHey, " + museName()
                    + "\u201d to call, or tap the big Call button. "
                    + "Next, a quick tour points at each button "
                    + "and says what it does (you can skip it).",
                    17, FG, false));
            body.addView(glassText("Name: " + museName()
                    + "\nAppearance: "
                    + prefs.getString("appearance", "Dark")
                    + "\nAccent color: "
                    + prefs.getString("accent", "Blue")
                    + "\nWake on launch: "
                    + (prefs.getBoolean("wakeOnLaunch", true) ? "On" : "Off")
                    + "\nBackground listening: "
                    + (WakeService.backgroundListeningEnabled(this)
                            ? "On" : "Off")
                    + "\nWake phrase opens: "
                    + (wakeOpensCall() ? "Straight into call"
                            : "Panel only")
                    + "\nAuto hang-up watchdog: "
                    + (hangupWatchdogEnabled() ? "On" : "Off"),
                    16, MUTED, false));
            // Beta14 (Mickey): skip the tour before it starts.
            // Full-width body row, so Back / Start the tour keep
            // the footer and nothing cramps on small panels.
            // Replay the tour any time from Settings.
            glassRow(body, "Skip tour",
                    "Finish without it", () -> {
                        closeGlassSheet();
                        finishOnboarding(false);
                    });
            showGlassSheet("You're set", dots, body,
                    // Beta13 (Mickey): guided tour right after
                    // onboarding (incl. replay).
                    "Start the tour", () -> finishOnboarding(true),
                    "Back", () -> showOnboarding(5), false);
        }
    }

    // ------------------------------------------------ sign-in step
    // Onboarding step 5: muse.ai's own sign-in in the existing
    // WebView (credentials never touch this app), with a small
    // glass banner at the bottom of the panel. Beta10 (Mickey):
    // NO auto-advance polling -- the banner buttons ("I'm signed
    // in" / "Skip for now") are the only way forward.
    private void beginOnboardingSignIn() {
        signInStepActive = true;
        prefs.edit().putInt("onboardingStep", 5).apply();
        // Sign-in needs the full panel, not the compact popup.
        if (fairyMode) setFairyMode(false);
        String url = web != null ? web.getUrl() : null;
        boolean onMuse = url != null && (url.equals(HOME)
                || url.startsWith(HOME + "/")
                || url.startsWith(HOME + "?")
                || url.startsWith(HOME + "#"));
        if (web != null && !onMuse) web.loadUrl(HOME);
        showSignInBanner();
    }

    private void showSignInBanner() {
        if (rootView == null) return;
        if (signInBanner != null && signInBanner.getParent() != null) {
            ((ViewGroup) signInBanner.getParent())
                    .removeView(signInBanner);
        }
        LinearLayout banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setBackground(rounded(sheetColor(), 28, STROKE));
        banner.setElevation(dp(16));
        banner.setPadding(dp(18), dp(12), dp(18), dp(12));
        banner.setOnClickListener(v -> { /* absorb taps */ });
        signInBannerText = glassText("Finish signing in to muse.ai "
                + "in the panel, then tap I'm signed in. "
                + "(Step 5 of 6)", 15, FG, false);
        signInBannerText.setPadding(0, 0, 0, dp(8));
        banner.addView(signInBannerText);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        Button skip = modeButton("Skip for now",
                v -> finishOnboardingSignIn());
        skip.setTextSize(16);
        LinearLayout.LayoutParams skipLp = new LinearLayout.LayoutParams(
                0, dp(50), 1f);
        skipLp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(skip, skipLp);
        Button done = modeButton("I'm signed in",
                v -> finishOnboardingSignIn());
        done.setTextSize(16);
        styleButton(done, ACCENT_DARK);
        done.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                0, dp(50), 1.2f);
        doneLp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(done, doneLp);
        banner.addView(row);
        int avail = getResources().getDisplayMetrics().widthPixels
                - dp(28);
        int bannerW = Math.min(dp(600), avail);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                bannerW, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.setMargins(dp(14), 0, dp(14), dp(14));
        signInBanner = banner;
        rootView.addView(banner, lp);
        banner.bringToFront();
    }

    private void finishOnboardingSignIn() {
        cleanupSignInBanner();
        showOnboarding(6);
    }

    private void cleanupSignInBanner() {
        signInStepActive = false;
        if (signInBanner != null) {
            if (signInBanner.getParent() != null) {
                ((ViewGroup) signInBanner.getParent())
                        .removeView(signInBanner);
            }
            signInBanner = null;
            signInBannerText = null;
        }
    }

    /** Beta17: glass Settings panel (see framework above). */
    // ---- 1.2 Beta1 helpers ----
    private boolean wakeOpensCall() {
        // Beta6 (Mickey): fresh-install default is Straight into
        // call. Existing users keep their saved choice; users
        // who never chose get the old Panel-only default pinned
        // by the migration in maybeShowOnboarding.
        return prefs.getBoolean("wakeOpensCall", true);
    }
    private void showWakeOpensDialog() {
        LinearLayout body = glassBody();
        body.addView(glassText("When background listening hears "
                + "\u201cHey, " + museName() + "\u201d while the panel "
                + "is minimized:", 16, MUTED, false));
        glassRow(body, "Panel only",
                !wakeOpensCall() ? "\u2713" : null, () -> {
                    prefs.edit().putBoolean("wakeOpensCall", false).apply();
                    refreshSettings();
                });
        glassRow(body, "Straight into call",
                wakeOpensCall() ? "\u2713" : null, () -> {
                    prefs.edit().putBoolean("wakeOpensCall", true).apply();
                    refreshSettings();
                });
        showGlassSheet("Wake phrase opens", null, body,
                null, null, "Back", () -> refreshSettings(), true);
    }
    private String panelSizePreset() {
        return prefs.getString("panelSizePreset", "Medium");
    }
    private void showPanelSizeDialog() {
        LinearLayout body = glassBody();
        String[][] presets = {{"Small", "640 \u00d7 500"},
                {"Medium", "800 \u00d7 620"}, {"Large", "1024 \u00d7 720"}};
        for (String[] pr : presets) {
            final String name = pr[0];
            glassRow(body, name, pr[1]
                    + (name.equals(panelSizePreset()) ? "  \u2713" : ""),
                    () -> {
                        prefs.edit().putString("panelSizePreset", name).apply();
                        applyPanelSizePreset(name);
                        refreshSettings();
                    });
        }
        showGlassSheet("Panel size", null, body,
                null, null, "Back", () -> refreshSettings(), true);
    }
    /** 1.2 Beta1, restored Beta6: ask Horizon for the preset panel
     *  size, then hand geometry back to Horizon (MATCH_PARENT) so
     *  dragging the panel still works. Horizon may ignore/clamp. */
    private void applyPanelSizePreset(String name) {
        int w = "Small".equals(name) ? 640 : "Large".equals(name) ? 1024 : 800;
        int h = "Small".equals(name) ? 500 : "Large".equals(name) ? 720 : 620;
        try {
            getWindow().setLayout(dp(w), dp(h));
            ui.postDelayed(() -> {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.width = WindowManager.LayoutParams.MATCH_PARENT;
                lp.height = WindowManager.LayoutParams.MATCH_PARENT;
                getWindow().setAttributes(lp);
            }, 1500);
            showBubble("Panel size: " + name, 3000);
        } catch (Throwable ignored) {}
    }
    private void refreshSudsMode() {
        if (sudsView == null) return;
        boolean on = prefs.getBoolean("sudsMode", false)
                && "suds".equalsIgnoreCase(museName().trim());
        if (sudsView.getVisibility() != (on ? View.VISIBLE : View.GONE))
            sudsView.setVisibility(on ? View.VISIBLE : View.GONE);
    }
    /** 1.2 Beta1: mm:ss (h:mm:ss past an hour) + mute dot in the
     *  header status pills while a call is live.
     *  Beta4 fix: the Beta1 tick re-armed itself AND refreshCallTimer
     *  created a fresh chain each tick, doubling the posted
     *  runnables every second -- the panel froze ~16 s into a call.
     *  Now exactly one chain: a single Runnable, armed once,
     *  removed when the timer hides. Text only updates on change. */
    private String lastCallTimerText = null;
    private boolean lastTimerMuted = false;
    private final Runnable callTimerTickRunnable = new Runnable() {
        @Override public void run() {
            callTimerArmed = false;
            refreshCallTimer();
        }
    };
    private boolean callTimerArmed = false;
    private void refreshCallTimer() {
        boolean show = (callActive || callStarting)
                && callStartedElapsed > 0;
        String text = "";
        if (show) {
            long sec = Math.max(0,
                    (android.os.SystemClock.elapsedRealtime()
                            - callStartedElapsed) / 1000);
            text = "  " + (sec >= 3600
                    ? String.format(java.util.Locale.US, "%d:%02d:%02d",
                            sec / 3600, (sec / 60) % 60, sec % 60)
                    : String.format(java.util.Locale.US, "%d:%02d",
                            sec / 60, sec % 60))
                    + (micMuted ? "  \u25cf muted" : "");
        }
        // Beta5: setText on a wrap-content pill re-measures the
        // whole header tree. Only touch a timer view when its own
        // text differs (also re-syncs the hidden layer on a
        // compact/expanded switch), and only recolor on a mute
        // change. One visible setText per second, nothing else.
        if (!text.equals(lastCallTimerText)
                || micMuted != lastTimerMuted) {
            lastCallTimerText = text;
            lastTimerMuted = micMuted;
            TextView visTimer = fairyMode ? callTimerCompact
                    : callTimerPanel;
            if (visTimer != null
                    && !text.contentEquals(visTimer.getText())) {
                visTimer.setText(text);
                visTimer.setTextColor(micMuted ? RED : FG);
            }
        }
        int vis = show ? View.VISIBLE : View.GONE;
        if (callTimerPanel != null
                && callTimerPanel.getVisibility() != vis)
            callTimerPanel.setVisibility(vis);
        if (callTimerCompact != null
                && callTimerCompact.getVisibility() != vis)
            callTimerCompact.setVisibility(vis);
        if (show && !callTimerArmed) {
            callTimerArmed = true;
            // Beta6: align the tick to the next whole second of
            // call time instead of a flat 1000 ms from whenever
            // this ran. A flat delay drifts and, under main-
            // thread load, lands late so the display jumps
            // several seconds at once; aligning flips the text
            // exactly once per second, live.
            long elapsed = android.os.SystemClock.elapsedRealtime()
                    - callStartedElapsed;
            long delay = 1000L - (elapsed % 1000L);
            if (delay < 50L) delay += 1000L;
            ui.postDelayed(callTimerTickRunnable, delay);
        } else if (!show && callTimerArmed) {
            callTimerArmed = false;
            ui.removeCallbacks(callTimerTickRunnable);
        }
    }

    // Beta6 (Mickey): Settings as expandable categories, like
    // phone settings. Tap a category for its sub-settings; Back
    // returns to the category list. No settings lost, defaults
    // unchanged; beta channel + quick prompts stay Settings-only.
    private String settingsCategory = null;
    private void refreshSettings() {
        if (settingsCategory != null) showSettingsCategory(settingsCategory);
        else showSettingsMenu();
    }
    private void showSettingsMenu() {
        settingsCategory = null;
        LinearLayout body = glassBody();
        glassRow(body, "Your Muse", museName(),
                () -> showSettingsCategory("Your Muse"));
        glassRow(body, "Wake phrase",
                wakeOpensCall() ? "Straight into call" : "Panel only",
                () -> showSettingsCategory("Wake phrase"));
        glassRow(body, "Panel", panelSizePreset(),
                () -> showSettingsCategory("Panel"));
        glassRow(body, "Calls", null,
                () -> showSettingsCategory("Calls"));
        glassRow(body, "Updates",
                (betaChannelEnabled() ? "Beta" : "Stable") + " channel",
                () -> showSettingsCategory("Updates"));
        glassRow(body, "About", currentVersionName(),
                () -> showSettingsCategory("About"));
        showGlassSheet("Settings",
                "Muse Quest " + currentVersionName() + " \u2022 "
                        + (betaChannelEnabled() ? "Beta" : "Stable")
                        + " channel",
                body, "Close", null, null, null, true);
    }
    private void showSettingsCategory(String category) {
        settingsCategory = category;
        boolean wakeOn = voice.getMode() == VoiceEngine.MODE_WAKE
                || prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE;
        LinearLayout body = glassBody();
        if ("Your Muse".equals(category)) {
        glassRow(body, "Muse name", museName(),
                () -> showMuseNameDialog(false));
        String pron = MuseName.pronunciation(this);
        glassRow(body, "Wake pronunciation",
                pron.isEmpty() ? "(uses name)" : pron,
                () -> showPronunciationDialog());
        // 1.2 Beta6 easter egg: only visible when named Suds.
        if ("suds".equalsIgnoreCase(museName().trim())) {
            glassToggle(body, "Suds mode",
                    "A little bull terrier in the corner",
                    prefs.getBoolean("sudsMode", false), next -> {
                        prefs.edit().putBoolean("sudsMode", next).apply();
                        refreshSudsMode();
                        refreshSettings();
                    });
        }
        } else if ("Wake phrase".equals(category)) {
        glassToggle(body, "Wake word (Hey, " + museName() + ")",
                "Listen for the wake phrase",
                wakeOn, next -> { cycleVoiceMode(); refreshSettings(); });
        glassToggle(body, "Wake listening on launch", null,
                prefs.getBoolean("wakeOnLaunch", true), next -> {
                    prefs.edit().putBoolean("wakeOnLaunch", next).apply();
                    if (next) chooseVoiceMode(VoiceEngine.MODE_WAKE);
                    refreshSettings();
                });
        // Beta5 (Mickey): turn off background listening. Default ON
        // (current behavior). OFF stops WakeService cleanly; the wake
        // word still works while the panel is open.
        glassToggle(body, "Background listening",
                "Keep listening for Hey, " + museName()
                        + " when this panel is minimized",
                WakeService.backgroundListeningEnabled(this), next -> {
                    prefs.edit().putBoolean(
                            WakeService.PREF_BACKGROUND_LISTENING, next)
                            .apply();
                    if (!next) {
                        // Beta8: stopService only -- never start the
                        // FGS just to disable it (pill flash).
                        WakeService.stop(this);
                        showBubble("Background listening off \u2014 Hey, "
                                + museName()
                                + " still works with the panel open.", 6000);
                    } else if (prefs.getInt("voiceMode",
                                    VoiceEngine.MODE_OFF)
                                    == VoiceEngine.MODE_WAKE
                            && checkSelfPermission(
                                    Manifest.permission.RECORD_AUDIO)
                                    == PackageManager.PERMISSION_GRANTED
                            && !callActive && !callStarting) {
                        WakeService.start(this);
                        WakeService.command(this,
                                WakeService.ACTION_FOREGROUND);
                        showBubble("Background listening on \u2014 I'll keep "
                                + "listening if you minimize this panel.",
                                6000);
                    } else {
                        showBubble("Background listening on.", 4000);
                    }
                    refreshSettings();
                });
        glassRow(body, "Test wake word", null,
                () -> showWakeTestDialog());
        // 1.2 Beta1: what a background wake hit does.
        glassRow(body, "Wake phrase opens",
                wakeOpensCall() ? "Straight into call" : "Panel only",
                () -> showWakeOpensDialog());
        } else if ("Panel".equals(category)) {
        glassRow(body, "Appearance",
                prefs.getString("appearance", "Dark"),
                () -> showAppearanceDialog(false));
        glassRow(body, "Accent color", prefs.getString("accent", "Blue"),
                () -> showAccentDialog());
        glassToggle(body, "Battery + clock", null,
                prefs.getBoolean("showClockBattery", true), next -> {
                    prefs.edit().putBoolean("showClockBattery", next)
                            .apply();
                    refreshClockBattery();
                    refreshSettings();
                });
        glassRow(body, "Panel size", panelSizePreset(),
                () -> showPanelSizeDialog());
        glassToggle(body, "Quick prompts",
                "One-tap prompt buttons in the panel",
                quickPromptsEnabled(), next -> {
                    prefs.edit().putBoolean("quickPromptsEnabled", next)
                            .apply();
                    refreshQuickPrompts();
                    refreshSettings();
                });
        glassRow(body, "Edit quick prompts", null,
                () -> showQuickPromptDialog());
        } else if ("Calls".equals(category)) {
        glassToggle(body, "Auto hang-up watchdog",
                "Force-end a call stuck 5 seconds after hang-up",
                hangupWatchdogEnabled(), next -> {
                    prefs.edit().putBoolean("hangupWatchdog", next).apply();
                    showBubble("Auto hang-up watchdog "
                            + (next ? "on" : "off"), 4000);
                    refreshSettings();
                });
        glassToggle(body, "Auto-send dictation",
                "Send dictated text after 2 seconds",
                prefs.getBoolean("autoSend", true), next -> {
                    prefs.edit().putBoolean("autoSend", next).apply();
                    refreshAutoSendButtons();
                    refreshSettings();
                });
        } else if ("Updates".equals(category)) {
        glassRow(body, "Check for updates",
                (betaChannelEnabled() ? "Beta" : "Stable") + " channel",
                () -> { closeGlassSheet(); checkForUpdates(); });
        glassToggle(body, "Beta channel",
                "Get beta prereleases in the updater",
                betaChannelEnabled(), next -> {
                    prefs.edit().putBoolean("betaChannel", next).apply();
                    showBubble("Beta channel " + (next ? "on" : "off")
                            + ". Nothing downloads until you tap Update.",
                            6000);
                    refreshSettings();
                });
        } else { // About
            body.addView(glassText("Muse Quest "
                    + currentVersionName() + " \u2022 "
                    + (betaChannelEnabled() ? "Beta" : "Stable")
                    + " channel", 17, FG, false));
        glassRow(body, "Open muse.ai in browser", null,
                () -> { closeGlassSheet(); openInBrowser(); });
        // Beta12 (Mickey): replay onboarding for testing; keeps
        // sign-in and current settings (prefilled in the flow).
        glassRow(body, "Run onboarding again", "Replay setup",
                () -> startOnboardingReplay());
        // Beta13 (Mickey): replay just the button tour.
        glassRow(body, "Take the tour", "What each button does",
                () -> { closeGlassSheet(); startTour(); });
        }
        showGlassSheet(category, "Settings", body,
                "Close", null, "Back", () -> showSettingsMenu(), true);
    }
    private void showSubtitle(String text) {
        showStatus(speakerLabel(), text);
    }

    private void showTranscriptDirect(String text, long millis) {
        showStatus("SYSTEM", text);
    }

    /** v3.4 intento de aislar el avatar animado real de la llamada web:
     *  busca video/canvas grande en el DOM; si aparece, lo escala a
     *  pantalla y oculta el resto de la interfaz web (la capa nativa
     *  transparente queda encima con bocadillo/botones). Si la web no
     *  lo expone, devuelve 'none' y se usa el asset de frames vivo. */
    private void tryIsolateWebAvatar() {
        if (!fairyMode) return; // expanded view needs the real web UI/controls
        String js = "(function(){try{var best=null,area=0;"
            +"document.querySelectorAll('video,canvas').forEach(function(e){"
            +"var r=e.getBoundingClientRect(),a=r.width*r.height;"
            +"if(a>area&&r.width>80){area=a;best=e;}});"
            +"if(!best)return 'none';"
            +"if(best.dataset&&best.dataset.mqOrig===undefined)best.dataset.mqOrig=best.style.cssText;"
            +"best.style.cssText+=';position:fixed;inset:0;width:100vw;height:100vh;"
            +"object-fit:contain;z-index:2147483646;background:transparent;';"
            +"document.body.style.background='transparent';"
            +"return best.tagName+':'+Math.round(area);}catch(e){return 'err';}})()";
        web.evaluateJavascript(js, v -> {
            if (v != null && v.contains("VIDEO") || v != null && v.contains("CANVAS"))
                showBubble("Web avatar found.", 5000);
        });
    }

    /** Undo tryIsolateWebAvatar so expanded view shows the full web UI. */
    private void restoreWebAvatar() {
        String js = "(function(){try{document.querySelectorAll('video,canvas')"
            +".forEach(function(e){if(e.dataset&&e.dataset.mqOrig!==undefined)"
            +"{e.style.cssText=e.dataset.mqOrig;delete e.dataset.mqOrig;}});"
            +"return 'ok';}catch(e){return 'err';}})()";
        try { web.evaluateJavascript(js, null); } catch (Throwable ignored) {}
    }


    /** 📷 Modo cámara v3.2 (retícula + clip, como gafas inteligentes):
     *  al pulsar, el avatar desaparece, aparece la retícula 4:3 que
     *  delimita qué entra en cuadro y empieza a grabar un clip del
     *  passthrough mientras Z pregunta; al callarse (~2,8 s de
     *  silencio) para, envía el clip al chat con su pregunta transcrita
     *  y SIGUE en modo cámara viendo a través para seguir preguntando.
     *  Salida solo manual (✕ Exit). Máx. 60 s por clip.
     *  Permisos de uno en uno (v3.1): HEADSET_CAMERA, luego CAMERA,
     *  y si ambos se deniegan botón directo a ajustes. */
    private void captureAndAsk() {
        if (cameraMode) { exitCameraMode(); return; }
        boolean granted = checkSelfPermission(PERM_HEADSET_CAMERA) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            pendingCamera = true;
            camPermStage = 0;
            showBubble("Asking for the headset camera permission: accept the system dialog.", 8000);
            requestPermissions(new String[]{PERM_HEADSET_CAMERA}, REQ_CAMERA);
            return;
        }
        pendingCamera = false;
        if (btnCamSettings != null) btnCamSettings.setVisibility(View.GONE);
        enterCameraMode();
    }

    // Beta14: never set an exact window size -- Horizon owns the
    // panel geometry and an exact size clips on shrink. Kept as a
    // no-op so no caller can reintroduce the Beta11 bug.
    private void resizePanel(int wDp, int hDp) {}
    private void enterCameraMode() {
        cameraMode = true;
        // v3.5 correccion Z: SIN redimensionar; reticula al tamano actual
        setFairyMode(true);
        if (compactContent != null) compactContent.setVisibility(View.GONE);
        if (btnProjection != null) btnProjection.setVisibility(View.GONE);
        if (btnCamSettings != null) btnCamSettings.setVisibility(View.GONE);
        reticle.setVisibility(View.VISIBLE);
        recLabel.setVisibility(View.VISIBLE);
        btnCamClose.setVisibility(View.VISIBLE);
        btnCamSend.setVisibility(View.VISIBLE);
        camStatus.setVisibility(View.VISIBLE);
        camHint.setVisibility(View.VISIBLE);
        reticle.bringToFront();
        recLabel.bringToFront();
        btnCamClose.bringToFront();
        camStatus.bringToFront();
        camHint.bringToFront();
        btnCamSend.bringToFront();
        setCamStatus("Seeing through. Whatever is in the reticle is what I see. "
                + "Ask me: \"what are you seeing?\", \"what do you think of this?\"…");
        camHint.setText("Listening…");
        startClip();
    }

    private void exitCameraMode() {
        if (!cameraMode) return;
        cameraMode = false;
        // v3.5: sin resize al salir tampoco
        clipRecording = false;
        clipSending = false;
        if (recTimer != null) ui.removeCallbacks(recTimer);
        if (clipRecorder != null) { clipRecorder.discard(); clipRecorder = null; }
        stopProjectionCapture();
        voice.setMode(VoiceEngine.MODE_OFF);
        reticle.setVisibility(View.GONE);
        recLabel.setVisibility(View.GONE);
        btnCamClose.setVisibility(View.GONE);
        btnCamSend.setVisibility(View.GONE);
        camStatus.setVisibility(View.GONE);
        camHint.setVisibility(View.GONE);
        if (compactContent != null) compactContent.setVisibility(View.VISIBLE);
        refreshVoiceButtons();
        restoreWake();
        updateMicStatus();
        showBubble("Back again.", 4000);
    }

    private void setCamStatus(String text) {
        if (camStatus != null) {
            camStatus.setText(text);
            camStatus.setVisibility(View.VISIBLE);
            camStatus.bringToFront();
        }
    }

    /** Empieza un clip nuevo (al entrar y tras cada respuesta, sin salir). */
    private void startClip() {
        if (!cameraMode || clipRecording) return;
        if (projectionMode) { startProjectionClip(); return; }
        clipSending = false;
        questionWav = new java.io.File(getCacheDir(),
                "quest-question-" + System.currentTimeMillis() + ".wav");
        clipRecorder = new CameraClipRecorder(this);
        clipRecorder.start(new CameraClipRecorder.Callback() {
            @Override public void onStarted() {
                ui.post(() -> {
                    if (!cameraMode) return;
                    clipRecording = true;
                    clipStartMs = System.currentTimeMillis();
                    startRecTimer();
                    // Escucha la pregunta y detecta el silencio final.
                    // En llamada web el micro lo manda la llamada: clip sin
                    // transcripción y parada manual/máximo (documentado).
                    if (!callActive && !callStarting
                            && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                                    == PackageManager.PERMISSION_GRANTED) {
                        voice.setQuestionWav(questionWav);
                        voice.setPaused(false);
                        voice.setMode(VoiceEngine.MODE_QUESTION);
                    } else {
                        camHint.setText("In a call: ask out loud, then tap Send now.");
                    }
                });
            }
            @Override public void onStopped(java.io.File mp4,
                    java.util.List<byte[]> keyframes, long durationMs) {
                ui.post(() -> sendClipToChat(mp4, keyframes, durationMs));
            }
            @Override public void onError(String msg) {
                ui.post(() -> {
                    clipRecording = false;
                    if (recTimer != null) ui.removeCallbacks(recTimer);
                    recLabel.setText("● REC —");
                    setCamStatus(msg + " Plan B: tap Share screen."); if (btnProjection != null) { btnProjection.setVisibility(View.VISIBLE); btnProjection.bringToFront(); }
                });
            }
        });
    }

    private void startRecTimer() {
        if (recTimer != null) ui.removeCallbacks(recTimer);
        recTimer = new Runnable() {
            @Override public void run() {
                if (!cameraMode || !clipRecording) return;
                long elapsed = System.currentTimeMillis() - clipStartMs;
                long sec = elapsed / 1000;
                recLabel.setText(String.format("● REC %d:%02d / 1:00", sec / 60, sec % 60));
                if (elapsed >= CLIP_MAX_MS) {
                    setCamStatus("60-second clip complete: sending it and still seeing through.");
                    finishClip("");
                    return;
                }
                if (elapsed >= CLIP_MAX_MS - 5000)
                    camHint.setText("" + (60 - sec) + "s of clip left…");
                ui.postDelayed(this, 500);
            }
        };
        ui.post(recTimer);
    }

    private String pendingQuestion = "";

    /** Para el clip (silencio, ⏹ o máximo) y lo envía; el modo sigue. */
    private void finishClip(String question) {
        if (!clipRecording || clipSending) return;
        clipSending = true;
        clipRecording = false;
        pendingQuestion = question == null ? "" : question.trim();
        if (recTimer != null) ui.removeCallbacks(recTimer);
        recLabel.setText("● Sending…");
        setCamStatus("Sending the clip to " + museName() + "… Still seeing through, staying in this mode.");
        voice.setMode(VoiceEngine.MODE_OFF);
        if (projectionMode) {
            stopProjectionGrab();
            java.util.List<byte[]> frames = new java.util.ArrayList<>(projectionFrames);
            String q = pendingQuestion.isEmpty() ? "What are you seeing? Describe it and keep it in context." : pendingQuestion;
            attachKeyframes(frames, "This is my MR screen captured with MediaProjection (passthrough + virtual elements, clean center crop). My question: \"" + q + "\" Analyze the real and virtual together, answer me in context, and keep it in mind. I'm still seeing through.", "MR screen frames sent (plan B MediaProjection).");
            return;
        }
        if (clipRecorder != null) clipRecorder.stop();
    }

    private void sendClipToChat(java.io.File mp4, java.util.List<byte[]> keyframes,
                                long durationMs) {
        // Mezcla la pregunta (WAV) dentro del MP4 como AAC si se puede
        new Thread(() -> {
            java.io.File finalMp4 = mp4;
            boolean audioInside = false;
            if (questionWav != null && questionWav.exists() && questionWav.length() > 4000) {
                java.io.File mixed = AudioMuxer.mux(mp4, questionWav, getCacheDir());
                if (mixed != null) { finalMp4 = mixed; audioInside = true; }
            }
            final java.io.File toSend = finalMp4;
            final boolean inside = audioInside;
            ui.post(() -> attachClip(toSend, keyframes, inside));
        }, "musse-mux").start();
    }

    private void attachClip(java.io.File mp4, java.util.List<byte[]> keyframes,
                            boolean audioInside) {
        String question = pendingQuestion.isEmpty()
                ? "What are you seeing? Describe it, give me your take or a pointer, "
                  + "and keep it in context."
                : pendingQuestion;
        String prompt = "This is a clip of what I'm seeing through the cameras "
                + "of my Meta Quest 3 (whatever was inside the reticle). My question: \""
                + question + "\" Answer me and keep it in context. I'm staying in camera mode, "
                + "seeing through in case I ask you more.";
        byte[] bytes = null;
        try {
            if (mp4 != null && mp4.exists() && mp4.length() < 12_000_000) {
                bytes = java.nio.file.Files.readAllBytes(mp4.toPath());
            }
        } catch (Throwable ignored) {}
        if (bytes == null) {
            attachKeyframes(keyframes, prompt,
                    "The clip was too big to attach: sending key frames instead.");
            return;
        }
        String b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
        String js = attachFilesJs(new String[][]{
                {b64, "quest-clip.mp4", "video/mp4"}});
        web.evaluateJavascript(js, value -> {
            String v = value == null ? "" : value;
            if (v.contains("ok")) {
                pendingText = prompt;
                ui.postDelayed(() -> { insertPending(false); forceSendSoon(); }, 1200);
                setCamStatus("Clip sent" + (audioInside ? " with your question in it" : "")
                        + ". " + museName() + " will answer in the chat; still seeing through: "
                        + "ask something else or tap Exit camera.");
                restartClipSoon();
            } else {
                attachKeyframes(keyframes, prompt,
                        "The web won't accept video here (" + v
                        + "): sending key frames + your transcribed question.");
            }
        });
    }

    /** Fallback: fotogramas clave JPEG + transcripción, avisando en pantalla. */
    private void attachKeyframes(java.util.List<byte[]> keyframes, String prompt, String notice) {
        setCamStatus(notice);
        if (keyframes == null || keyframes.isEmpty()) {
            pendingText = prompt;
            ui.postDelayed(() -> { insertPending(false); forceSendSoon(); }, 600);
            restartClipSoon();
            return;
        }
        String[][] files = new String[keyframes.size()][3];
        for (int i = 0; i < keyframes.size(); i++) {
            files[i][0] = android.util.Base64.encodeToString(
                    keyframes.get(i), android.util.Base64.NO_WRAP);
            files[i][1] = "quest-view-" + (i + 1) + ".jpg";
            files[i][2] = "image/jpeg";
        }
        web.evaluateJavascript(attachFilesJs(files), value -> {
            pendingText = prompt;
            ui.postDelayed(() -> { insertPending(false); forceSendSoon(); }, 1200);
            setCamStatus(notice + " Still seeing through: ask something else or exit camera.");
            restartClipSoon();
        });
    }

    /** Tras enviar, graba el siguiente clip sin salir del modo cámara. */
    private void restartClipSoon() {
        clipSending = false;
        clipRecording = false;
        pendingQuestion = "";
        camHint.setText("Listening…");
        ui.postDelayed(this::startClip, 1500);
    }

    private void forceSendSoon() {
        // En modo cámara el envío no depende del checkbox de dictado
        ui.postDelayed(() -> {
            if (!autoSendEnabled()) sendInWeb();
        }, 2600);
    }

    /** JS: adjunta archivos al input de la web si su accept lo permite. */
    private String attachFilesJs(String[][] files) {
        StringBuilder arr = new StringBuilder("[");
        for (int i = 0; i < files.length; i++) {
            if (i > 0) arr.append(",");
            arr.append("{b:").append(org.json.JSONObject.quote(files[i][0]))
               .append(",n:").append(org.json.JSONObject.quote(files[i][1]))
               .append(",t:").append(org.json.JSONObject.quote(files[i][2])).append("}");
        }
        arr.append("]");
        return "(function(){try{"
            + "var files=" + arr + ";"
            + "var inputs=document.querySelectorAll('input[type=file]');"
            + "var inp=null;"
            + "for(var j=0;j<inputs.length;j++){var ac=(inputs[j].accept||'').toLowerCase();"
            + "var ok=true;"
            + "for(var k=0;k<files.length;k++){var fam=files[k].t.split('/')[0];"
            + "if(ac&&ac.indexOf(fam)<0&&ac.indexOf('*/*')<0)ok=false;}"
            + "if(ok){inp=inputs[j];break;}}"
            + "if(!inp)return 'noinput-accept';"
            + "var dt=new DataTransfer();"
            + "for(var i=0;i<files.length;i++){var bin=atob(files[i].b);"
            + "var a=new Uint8Array(bin.length);"
            + "for(var m=0;m<bin.length;m++)a[m]=bin.charCodeAt(m);"
            + "dt.items.add(new File([a],files[i].n,{type:files[i].t}));}"
            + "inp.files=dt.files;"
            + "inp.dispatchEvent(new Event('change',{bubbles:true}));"
            + "inp.dispatchEvent(new Event('input',{bubbles:true}));"
            + "return 'ok';}catch(e){return 'err:'+e;}})()";
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            showBubble("In Settings: Permissions → Camera / Headset cameras → Allow. "
                    + "Horizon path: Settings → Privacy and security → App permissions → "
                    + "Headset cameras → Muse Quest. Then come back and tap Camera.", 14000);
        } catch (Exception e) {
            showBubble("Couldn't open Settings. Path: Settings → Privacy and security → "
                    + "App permissions → Headset cameras → Muse Quest → Allow.", 14000);
        }
    }

    private void cycleVoiceMode() {
        if (callActive || callStarting) { hangupCall(); return; }
        int m = voice.getMode();
        chooseVoiceMode(m == VoiceEngine.MODE_WAKE
                ? VoiceEngine.MODE_OFF : VoiceEngine.MODE_WAKE);
    }

    /** 🎙 verde: dictado de texto de una frase; tocar otra vez lo termina. */
    private void toggleDictation() {
        if (callActive || callStarting) {
            showBubble("You're in a call. Hang up to dictate text.", 5000);
            return;
        }
        if (dictating) { voice.finishDictation(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putInt("voiceMode", VoiceEngine.MODE_WAKE).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_AUDIO_VOICE);
            showBubble("Accept the mic and tap Dictate again to dictate.", 6000);
            return;
        }
        dictating = true;
        voice.setPaused(false);
        voice.setMode(VoiceEngine.MODE_DICTATE);
        fairy.setState(AvatarView.STATE_DICTATING);
        updateMicStatus();
        showBubble("Dictate your message…", 6000);
        refreshVoiceButtons();
    }

    /** Beta10: every status message goes to the transient
     *  banner, visible in both views -- including during a call
     *  and regardless of any old captions preference. (Before,
     *  call-time bubbles only wrote to the compact detail line
     *  and captions-off suppressed them entirely, so taps like
     *  quick prompts looked dead.) */
    private void showBubble(String text, long millis) {
        if (text == null || text.isEmpty()) return;
        if (cameraMode) { setCamStatus(text); return; }
        if (statusBanner == null) return;
        statusBanner.setText(text);
        statusBanner.setVisibility(View.VISIBLE);
        statusBanner.bringToFront();
        if (statusHide != null) ui.removeCallbacks(statusHide);
        statusHide = () -> statusBanner.setVisibility(View.GONE);
        // Beta11 (Mickey): banners dismiss a little faster;
        // long instructions still get time to be read.
        long shownMs = millis > 8000 ? 6000 : Math.min(millis, 2800);
        ui.postDelayed(statusHide, Math.max(1200, shownMs));
        if (micStatus != null) micStatus.setText(text);
    }

    /** V5 beta2 button: rounded liquid-glass control, 56dp minimum. */
    /** Beta10: visible press/focus feedback on every pill button
     *  (quick prompts had none, so taps looked dead). */
    private android.graphics.drawable.StateListDrawable buttonBackground(int color) {
        int pressed = Color.argb(255,
                blend(Color.red(color), 255, 0.35f),
                blend(Color.green(color), 255, 0.35f),
                blend(Color.blue(color), 255, 0.35f));
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                rounded(pressed, 28, FG));
        states.addState(new int[]{android.R.attr.state_focused},
                rounded(color, 28, FG));
        states.addState(new int[]{}, rounded(color, 28, STROKE));
        return states;
    }

    private Button horizonButton(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTextColor(FG);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setBackground(buttonBackground(SURFACE_2)); // Beta17 pill + Beta10 press feedback
        // Beta13: no theme minimums -- weighted buttons must be
        // able to shrink below their text instead of clipping.
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(6), dp(6), dp(6), dp(6));
        // Beta12 (Mickey): default Button elevation/shadow made
        // Hang up/Mute tops look clipped/flat against the header.
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setOnClickListener(click);
        return b;
    }

    private Button modeButton(String text, View.OnClickListener click) {
        return horizonButton(text, click);
    }

    private void setFairyMode(boolean on) {
        fairyMode = on;
        prefs.edit().putBoolean("panelCompact", on).apply();
        applyFairyMode();
    }

    private void applyFairyMode() {
        fairyLayer.setVisibility(fairyMode ? View.VISIBLE : View.GONE);
        panelLayer.setVisibility(fairyMode ? View.GONE : View.VISIBLE);
        if (!fairyMode) restoreWebAvatar();
        if (voice.isPaused() && pendingAudio == null && !dictating) {
            voice.setPaused(false);
        }
        // Beta10: switching compact/expanded also re-arms wake
        // if it should be on (same reopen bug).
        if (activityResumed) restoreWake();
        updateMicStatus();
    }

    // ------------------------------------------------------------------ voz

    private void chooseVoiceMode(int mode) {
        if ((callActive || callStarting) && mode == VoiceEngine.MODE_WAKE) {
            // In a call the web call owns the mic: no wake/hangup/camera
            // phrase listening at all. Keep the preference so listening
            // resumes by itself when the call ends.
            prefs.edit().putInt("voiceMode", VoiceEngine.MODE_WAKE).apply();
            voice.setMode(VoiceEngine.MODE_OFF);
            WakeService.command(this, WakeService.ACTION_FOREGROUND);
            showBubble("\uD83D\uDCDE In a call \u2014 voice commands are off until "
                    + "the call ends. Tap \u2715 to hang up.", 6000);
            refreshVoiceButtons();
            updateMicStatus();
            return;
        }
        if (mode != VoiceEngine.MODE_OFF
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putInt("voiceMode", mode).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_AUDIO_VOICE);
            return;
        }
        prefs.edit().putInt("voiceMode", mode).apply();
        if (mode == VoiceEngine.MODE_WAKE) {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                            != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{"android.permission.POST_NOTIFICATIONS"},
                        REQ_NOTIFICATIONS);
            }
            WakeService.start(this); // foreground start; pauses until backgrounded
            // (start() is a no-op when Beta5 background listening is off)
            showBubble(WakeService.backgroundListeningEnabled(this)
                    ? "\u2726 Hey, " + museName() + " is on \u2014 I'll keep listening if you "
                            + "minimize this panel. Tap Wake: On to stop."
                    : "\u2726 Hey, " + museName() + " is on while this panel is open. "
                            + "Background listening is off in Settings.", 7000);
        } else if (mode == VoiceEngine.MODE_OFF) {
            WakeService.stop(this);
        }
        if (voice.isPaused()) voice.setPaused(false);
        voice.setMode(mode);
        refreshVoiceButtons();
        updateMicStatus();
    }

    private void styleButton(Button b, int color) {
        if (b != null) b.setBackground(buttonBackground(color));
    }

    private void refreshVoiceButtons() {
        int m = voice.getMode();
        boolean wakeOn = m == VoiceEngine.MODE_WAKE
                || prefs.getInt("voiceMode", VoiceEngine.MODE_OFF) == VoiceEngine.MODE_WAKE;
        if (btnWake != null) {
            btnWake.setText(wakeOn ? "Wake: On" : "Wake: Off");
            styleButton(btnWake, wakeOn ? ACCENT_DARK : SURFACE_2);
            btnWake.setTextColor(wakeOn ? Color.WHITE : FG);
        }
        if (btnCompactWake != null) {
            btnCompactWake.setText(wakeOn ? "Wake: On" : "Wake: Off");
            styleButton(btnCompactWake, wakeOn ? ACCENT_DARK : SURFACE_2);
            btnCompactWake.setTextColor(wakeOn ? Color.WHITE : FG);
        }
        // Beta11: page still loading -> Call shows Loading state
        // (tap queues/cancels; wake queues too). Hang up unaffected.
        boolean loading = !pageReady && !callActive && !callStarting;
        String callLabel = callActive ? "Hang up" : callStarting ? "Calling…"
                : pendingCallAfterLoad ? "Loading… tap to cancel"
                : loading ? "Loading…" : "Call " + museName();
        if (btnOpen != null) {
            btnOpen.setText(callActive || callStarting ? "Hang up" : callLabel);
            styleButton(btnOpen, callActive || callStarting ? RED
                    : loading ? SURFACE_2 : ACCENT_DARK);
            btnOpen.setTextColor(loading ? MUTED : Color.WHITE);
            btnOpen.setAlpha(loading && !pendingCallAfterLoad ? 0.65f : 1f);
        }
        if (btnCompactCall != null) {
            btnCompactCall.setText(callLabel);
            btnCompactCall.setVisibility(View.VISIBLE);
            styleButton(btnCompactCall, callActive || callStarting ? RED
                    : loading ? SURFACE_2 : ACCENT_DARK);
            btnCompactCall.setTextColor(loading ? MUTED : Color.WHITE);
            btnCompactCall.setAlpha(loading && !pendingCallAfterLoad ? 0.65f : 1f);
        }
        // Beta10 (Mickey): expanded Dictate never lit up -- only
        // the compact button was refreshed. Both now show a clear
        // red "Listening… Finish" state while dictating.
        for (Button b : new Button[]{btnDictate, btnDictatePanel}) {
            if (b == null) continue;
            b.setText(dictating ? "\u25cf Listening\u2026 Finish" : "Dictate");
            // 1.1.1 Beta1: long listening label steps down to fit.
            b.setTextSize(dictating
                    ? Math.max(13, rowTextSize * 2 / 3) : rowTextSize);
            styleButton(b, dictating ? RED : SURFACE_2);
            b.setTextColor(dictating ? Color.WHITE : FG);
            b.setContentDescription(dictating
                    ? "Listening. Tap to finish dictation"
                    : "Dictate a text message");
        }
        for (Button b : new Button[]{btnMute, btnCompactMute}) {
            if (b == null) continue;
            b.setText(micMuted ? "Muted" : "Mute"); // Beta17: fits 1/8-width button; red = muted
            b.setContentDescription(micMuted
                    ? "Unmute microphone in call" : "Mute microphone in call");
            styleButton(b, micMuted ? RED : SURFACE_2);
            b.setTextColor(micMuted ? Color.WHITE : FG);
            b.setAlpha(callActive || callStarting ? 1f : 0.55f);
        }
    }

    private void setStatus(String label, int dotColor, String detail) {
        if (presenceTitle != null) presenceTitle.setText(label);
        if (presenceDot != null) presenceDot.setTextColor(dotColor);
        if (compactStatus != null) compactStatus.setText(" " + label);
        if (panelStatus != null) panelStatus.setText(" " + label);
        if (compactStatusDot != null) compactStatusDot.setTextColor(dotColor);
        if (panelStatusDot != null) panelStatusDot.setTextColor(dotColor);
        if (micStatus != null && detail != null) micStatus.setText(detail);
    }

    private final Runnable clockBatteryTick = new Runnable() {
        @Override public void run() {
            refreshClockBattery();
            ui.postDelayed(this, 30000);
        }
    };
    private String lastMicStatusKey = null;
    private void updateMicStatus() {
        String label;
        String detail;
        int dot;
        int fairyState;
        if (cameraMode) {
            label = "Camera";
            detail = "Camera mode — ask about what you see.";
            dot = PINK;
            fairyState = AvatarView.STATE_DICTATING;
        } else if (callActive && micMuted) {
            label = "Muted";
            detail = "Mic muted \u2014 tap Unmute to talk. Call still connected.";
            dot = RED;
            fairyState = AvatarView.STATE_DICTATING;
        } else if (callActive && thinking) {
            label = "Thinking";
            detail = "In a call — waiting for " + museName() + ".";
            dot = Color.rgb(0xFB, 0xBF, 0x24);
            fairyState = AvatarView.STATE_SENDING;
        } else if (callActive) {
            label = "In call";
            detail = "Voice commands are off. Tap Hang up to end the call.";
            dot = GREEN;
            fairyState = AvatarView.STATE_DICTATING;
        } else if (callStarting) {
            label = "Calling";
            detail = "Starting the muse.ai voice call…";
            dot = Color.rgb(0xFB, 0xBF, 0x24);
            fairyState = AvatarView.STATE_SENDING;
        } else if (dictating) {
            label = "Listening";
            detail = "Dictating — tap Finish when you're done.";
            dot = GREEN;
            fairyState = AvatarView.STATE_DICTATING;
        } else if (thinking) {
            label = "Thinking";
            detail = "Waiting for " + museName() + " to reply…";
            dot = Color.rgb(0xFB, 0xBF, 0x24);
            fairyState = AvatarView.STATE_SENDING;
        } else if (pendingCallAfterLoad || !pageReady) {
            label = "Loading";
            detail = pendingCallAfterLoad
                    ? "Waiting for muse.ai to finish loading, then calling…"
                    : "muse.ai is still loading…";
            dot = Color.rgb(0xFB, 0xBF, 0x24);
            fairyState = AvatarView.STATE_SENDING;
        } else if (voice.getMode() == VoiceEngine.MODE_WAKE) {
            label = "Listening";
            detail = "Say \u201cHey, " + museName() + "\u201d to start a call.";
            dot = GREEN;
            fairyState = AvatarView.STATE_WAKE_WAIT;
        } else {
            label = "Idle";
            detail = "Wake word is off. Tap Call or turn Wake on.";
            dot = MUTED;
            fairyState = AvatarView.STATE_IDLE;
        }
        // Beta5: identical status refreshes are no-ops. Rebuilding
        // button backgrounds (refreshVoiceButtons) on every call
        // is pure allocation/layout churn on the main thread.
        String key = label + '|' + detail + '|' + dot + '|'
                + fairyState + '|' + callActive + '|' + callStarting
                + '|' + micMuted + '|' + dictating + '|'
                + pendingCallAfterLoad + '|' + pageReady + '|'
                + voice.getMode() + '|' + museName() + '|'
                + prefs.getInt("voiceMode", VoiceEngine.MODE_OFF);
        if (!key.equals(lastMicStatusKey)) {
            lastMicStatusKey = key;
            setStatus(label, dot, detail);
            if (fairy != null) fairy.setState(fairyState);
            refreshVoiceButtons();
        }
        refreshCallTimer();
        refreshSudsMode();
        if (sudsView != null && sudsView.getVisibility() == View.VISIBLE)
            sudsView.setCallState(callActive, micMuted);
    }

    @Override public void onModelProgress(String msg, int percent) {
        if (msg != null && !msg.isEmpty()) showBubble(msg, 8000);
    }

    @Override public void onListeningState(String state) {
        // hangup-unavailable: la llamada manda en el micro; queda el botón.
        updateMicStatus();
    }

    @Override public void onWake() {
        // Beta8: panel engine must not wake from the background while
        // background listening is off (e.g. restoreWake after a call
        // ended while minimized). Panel-open wake is unaffected.
        if (!activityResumed
                && !WakeService.backgroundListeningEnabled(this)) {
            voice.setPaused(true);
            return;
        }
        if (testingWake) {
            testingWake = false;
            if (wakeTestHeard != null) wakeTestHeard.setText(
                    "\u2713 Heard \u201cHey, " + museName()
                            + "\u201d \u2014 wake word works!");
            // Keep listening for the real thing.
            chooseVoiceMode(VoiceEngine.MODE_WAKE);
            return;
        }
        // No app beep (beta4): muse.ai plays its own call-start sound.
        fairy.flash();
        showBubble("Heard you! Calling you…", 6000);
        startCall();
    }

    @Override public void onCameraPhrase() {
        if (!activityResumed
                && !WakeService.backgroundListeningEnabled(this)) {
            voice.setPaused(true);
            return;
        }
        fairy.flash();
        captureAndAsk();
    }

    @Override public void onHangupPhrase() {
        showBubble("Hanging up.", 5000);
        hangupCall();
    }

    @Override public void onPartial(String text) {
        if (testingWake && wakeTestHeard != null && text != null
                && !text.trim().isEmpty()) {
            wakeTestHeard.setText("Heard: \u201c" + text.trim() + "\u201d");
        } else if (cameraMode) {
            if (camHint != null) camHint.setText("\"" + text + "…\"");
        } else if (dictating) showStatus("YOU", text + "…");
    }

    @Override public void onFinal(String text) {
        if (cameraMode) {
            // Silencio tras la pregunta (o ⏹): para el clip y lo envía,
            // sin salir del modo cámara.
            finishClip(text == null ? "" : text);
            return;
        }
        dictating = false;
        refreshVoiceButtons();
        // Tras dictar, vuelve a escuchar «Ei, Musse» si estaba activado
        if (prefs.getInt("voiceMode", VoiceEngine.MODE_OFF) == VoiceEngine.MODE_WAKE
                && !callActive) {
            voice.setMode(VoiceEngine.MODE_WAKE);
        } else {
            voice.setMode(VoiceEngine.MODE_OFF);
        }
        if (text == null || text.trim().isEmpty()) {
            showBubble("I didn't hear you dictate anything", 5000);
            updateMicStatus();
            return;
        }
        pendingText = text.trim();
        showStatus("YOU", pendingText);
        btnInsert.setVisibility(View.VISIBLE);
        btnCopy.setVisibility(View.VISIBLE);
        insertPending(true);
        updateMicStatus();
    }

    @Override public void onLevel(float level) {
        fairy.setLevel(level);
        if (sudsView != null && sudsView.getVisibility() == View.VISIBLE)
            sudsView.setLevel(level);
    }

    @Override public void onError(String msg) {
        dictating = false;
        refreshVoiceButtons();
        showBubble(msg, 8000);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        updateMicStatus();
    }

    // ------------------------------------------- llamada de voz web (muse.ai)

    private void toggleCall() {
        if (pendingCallAfterLoad) {
            pendingCallAfterLoad = false;
            showBubble("Call cancelled — page still loading.", 3000);
            updateMicStatus();
        } else if (callActive || callStarting) hangupCall();
        else startCall();
    }

    /** Beta11 (Mickey): don't start a call until muse.ai has
     *  finished loading. Wake listening itself is untouched; a
     *  wake/tap during load queues the call. A 20s fallback marks
     *  the page ready anyway so a stuck load can't block calls
     *  forever (startCall's own button search still retries). */
    private boolean pageLoadGateBlocksCall() {
        if (pageReady) return false;
        long age = System.currentTimeMillis() - pageLoadStartedAt;
        if (pageLoadStartedAt > 0 && age > 20000) {
            pageReady = true;
            return false;
        }
        return true;
    }

    private void armPageLoadFallback() {
        if (pageLoadFallback != null) ui.removeCallbacks(pageLoadFallback);
        pageLoadFallback = () -> {
            if (!pageReady) {
                pageReady = true;
                if (pendingCallAfterLoad) {
                    pendingCallAfterLoad = false;
                    startCall();
                } else {
                    updateMicStatus();
                }
            }
        };
        ui.postDelayed(pageLoadFallback, 20000);
    }

    /**
     * Activa la llamada de voz de Muse pulsando por JS su botón en la web
     * del WebView. Mejor esfuerzo verificable: busca botones visibles por
     * aria-label/título/texto/testid (voice call / llamada de voz / call /
     * llamada / hablar), excluyendo colgar, silenciar, enviar y adjuntar.
     * Reintenta unos segundos por si la página aún carga o pide login; si
     * no lo encuentra, lo dice y deja el panel para tocarlo a mano. El
     * permiso de micro del WebView se concede en onPermissionRequest.
     */
    /**
     * Beta9 mute: disable the web call's audio tracks through the
     * getUserMedia hook (enabled=false sends silence, call stays up,
     * track readyState stays live so hangup detection is unaffected),
     * and click muse.ai's own mute/unmute control when its label
     * shows the opposite state so the web UI agrees. Wake listening
     * is never started while muted in a call (voice stays off for
     * the whole call, muted or not).
     */
    private void toggleMute() {
        if (!callActive && !callStarting) {
            showBubble("Start a call first \u2014 Mute works during a call.", 5000);
            return;
        }
        final boolean target = !micMuted;
        String js = "(function(){try{var target=" + target + ";var tracks=0;"
            + "var h=window.__mqCallHook;"
            + "if(h){h.streams.forEach(function(st){st.getAudioTracks()"
            + ".forEach(function(t){if(t.readyState==='live'){"
            + "t.enabled=!target;tracks++;}});});"
            + "h.pcs.forEach(function(pc){try{pc.getSenders().forEach("
            + "function(sd){if(sd.track&&sd.track.kind==='audio'"
            + "&&sd.track.readyState==='live'){sd.track.enabled=!target;"
            + "tracks++;}});}catch(e){}});}"
            + "var clicked=false,webMuted=null;"
            + "var els=document.querySelectorAll('button,[role=\"button\"]');"
            + "for(var i=0;i<els.length;i++){var e=els[i];"
            + "var l=((e.getAttribute('aria-label')||'')+' '+(e.title||'')"
            + "+' '+(e.innerText||'')).toLowerCase();"
            + "if(/\\bunmute\\b/.test(l)){webMuted=true;"
            + "if(!target){e.click();clicked=true;}break;}"
            + "if(/\\bmute\\b/.test(l)){webMuted=false;"
            + "if(target){e.click();clicked=true;}break;}}"
            + "return JSON.stringify({tracks:tracks,clicked:clicked,"
            + "webMuted:webMuted});}catch(e){return JSON.stringify("
            + "{tracks:0,clicked:false});}})()";
        web.evaluateJavascript(js, value -> {
            int tracks = 0; boolean clicked = false;
            try {
                String json = new JSONObject("{\"v\":" + value + "}")
                        .getString("v");
                JSONObject st = new JSONObject(json);
                tracks = st.optInt("tracks");
                clicked = st.optBoolean("clicked");
            } catch (Throwable ignored) {}
            if (tracks == 0 && !clicked) {
                showBubble("Couldn't find the call mic to "
                        + (target ? "mute" : "unmute")
                        + " \u2014 try the mute button in Chat.", 7000);
                return;
            }
            micMuted = target;
            // Re-assert track state after any web click settles.
            ui.postDelayed(() -> setTrackMuted(target), 400);
            showBubble(target ? "Mic muted. Tap Unmute to talk."
                    : "Mic unmuted.", 4000);
            refreshVoiceButtons();
            updateMicStatus();
        });
    }

    private void setTrackMuted(boolean muted) {
        try {
            web.evaluateJavascript("(function(){try{var h="
                + "window.__mqCallHook;if(h){h.streams.forEach(function(st){"
                + "st.getAudioTracks().forEach(function(t){"
                + "if(t.readyState==='live')t.enabled=" + (!muted) + ";});});}"
                + "return 'ok';}catch(e){return 'err';}})()", null);
        } catch (Throwable ignored) {}
    }

    private void startCall() {
        if (callActive || callStarting) return;
        if (pageLoadGateBlocksCall()) {
            pendingCallAfterLoad = true;
            showBubble("muse.ai is still loading — I'll call when it's ready.", 4000);
            updateMicStatus();
            return;
        }
        hangupGeneration++; // a new call cancels any old watchdog
        if (hangupWatchdog != null) ui.removeCallbacks(hangupWatchdog);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putInt("voiceMode", VoiceEngine.MODE_WAKE).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_AUDIO_VOICE);
            showBubble("Accept the mic and say \"Hey, " + museName() + "\" again so I can call you.", 7000);
            voice.setMode(VoiceEngine.MODE_WAKE);
            return;
        }
        dictating = false;
        thinking = true;
        micMuted = false;
        setTrackMuted(false);
        callStarting = true;
        installCallHooks();
        resetCallHook();
        voice.setMode(VoiceEngine.MODE_OFF); // libera el micro para la web
        updateMicStatus();
        showBubble("Starting the voice call…", 8000);
        final long deadline = System.currentTimeMillis() + 25000;
        final int gen = hangupGeneration; // Beta5: stale-chain guard
        if (callPoll != null) ui.removeCallbacks(callPoll);
        callPoll = new Runnable() {
            @Override public void run() {
                web.evaluateJavascript(callButtonJs(true), value -> {
                    if (gen != hangupGeneration) return;
                    String v = value == null ? "" : value;
                    if (v.contains("clicked") || v.contains("already")) {
                        // La web pedirá el micro: onPermissionRequest marca
                        // callActive y arranca la vigilancia de «cuelga».
                        ui.postDelayed(() -> {
                            if (callStarting && !callActive) {
                                callStarting = false;
                                callActive = true;
                                startHangupWatch(); startCallStatePoll();
                                showBubble("In call. Voice commands off \u2014 tap Hang up.", 8000); tryIsolateWebAvatar();
                                updateMicStatus();
                            }
                        }, 4000);
                        return;
                    }
                    if (System.currentTimeMillis() < deadline && callStarting) {
                        ui.postDelayed(this, 2000);
                    } else if (callStarting) {
                        callStarting = false;
                        showBubble("Can't find the call button on the web. "
                                + "Open Chat, sign in if needed, and tap "
                                + "the voice call button; then come back to the compact popup.", 12000);
                        restoreWake();
                        updateMicStatus();
                    }
                });
            }
        };
        ui.post(callPoll);
    }

    private Runnable callStatePoll;
    // Beta16 hang-up watchdog (Mickey): if a hang-up was requested
    // (tap / hang-up phrase) or the remote side ended the call and
    // the web call is STILL live 5 seconds later, force-end it
    // locally. Never armed by mute or a normal call.
    private Runnable hangupWatchdog;
    private int hangupGeneration = 0;
    private int callMissingChecks = 0;
    private int callBlankChecks = 0;
    private boolean seenCallUi = false;
    private int callUiGoneChecks = 0;
    private int callDiscChecks = 0;
    private long callStartedAt = 0;
    private long callStartedElapsed = 0; // elapsedRealtime base for timer
    private boolean callStatePolling = false;
    private int callPollGeneration = 0;

    private static final String CALL_HOOK_JS =
        "(function(){try{var "
        +"h=window.__mqCallHook;if(!h){h=window.__mqCallHook={streams:[],pcs:[],endedAt:0,disconnectedAt:0};}if(navigator.mediaDevices&&navigator.mediaDevices.getUserMedia&&!navigator.mediaDevices.__mqWrapped){var"
        +" "
        +"orig=navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);navigator.mediaDevices.getUserMedia=function(c){return"
        +" "
        +"orig(c).then(function(stream){h.streams.push(stream);h.endedAt=0;h.disconnectedAt=0;stream.getTracks().forEach(function(t){t.addEventListener('ended',function(){var"
        +" live=h.streams.some(function(st){return st.getTracks().some(function(x){return "
        +"x.readyState==='live';});});if(!live)h.endedAt=Date.now();});});return "
        +"stream;});};navigator.mediaDevices.__mqWrapped=true;}if(window.RTCPeerConnection&&!window.__mqRtcWrapped){var"
        +" Orig=window.RTCPeerConnection;var Wrapped=function(cfg){var pc=new "
        +"Orig(cfg);h.pcs.push(pc);var "
        +"check=function(){var cs=pc.connectionState,is=pc.iceConnectionState;if(cs==='closed'||cs==='failed'||is==='closed'||is==='failed')h.endedAt=Date.now();else if(cs==='disconnected'||is==='disconnected'){if(!h.disconnectedAt)h.disconnectedAt=Date.now();}else if(cs==='connected'||is==='connected'||is==='completed')h.disconnectedAt=0;};pc.addEventListener('connectionstatechange',check);pc.addEventListener('iceconnectionstatechange',check);try{var oc=pc.close.bind(pc);pc.close=function(){h.endedAt=Date.now();return oc();};}catch(e){}return"
        +" "
        +"pc;};Wrapped.prototype=Orig.prototype;try{Object.setPrototypeOf(Wrapped,Orig);}catch(e){}window.RTCPeerConnection=Wrapped;window.__mqRtcWrapped=true;}return"
        +" 'hooked';}catch(e){return 'err';}})()";

    // Beta5: light poll JS. The old version ran getComputedStyle +
    // getBoundingClientRect on EVERY button and scanned the last
    // 400 div/span/p nodes every 2 s, forcing synchronous page
    // layout each poll during a live WebRTC call. Now: match labels
    // first (no layout), visibility-check only matches, and scan
    // for "call ended" text only when no in-call signal exists.
    private static final String CALL_STATE_JS =
        "(function(){try{var vis=function(e){var "
        +"r=e.getBoundingClientRect();if(r.width<8||r.height<8)return false;var "
        +"cs=getComputedStyle(e);return "
        +"cs.display!=='none'&&cs.visibility!=='hidden'&&Number(cs.opacity)>=0.05;};var "
        +"end=false,mute=false,start=false;var "
        +"els=document.querySelectorAll('button,[role=\"button\"]');for(var "
        +"i=0;i<els.length;i++){var e=els[i];var "
        +"l=((e.getAttribute('aria-label')||'')+' '+(e.title||'')+' "
        +"'+(e.getAttribute('data-testid')||'')+' "
        +"'+(e.innerText||'')).toLowerCase().replace(/\\s+/g,' ');var "
        +"kind=/end call|hang ?up|hangup|disconnect|colgar|finalizar llamada/.test(l)?1"
        +":/\\b(un)?mute\\b|silenciar/.test(l)?2"
        +":/voice call|start call|llamada de voz|iniciar llamada/.test(l)?3:0;"
        +"if(!kind||!vis(e))continue;"
        +"if(kind===1)end=true;else if(kind===2)mute=true;else start=true;"
        +"if(end&&mute&&start)break;}var composer=false;var "
        +"tas=document.querySelectorAll('textarea,[contenteditable=\"true\"]');for(var "
        +"j=0;j<tas.length;j++){var "
        +"tr=tas[j].getBoundingClientRect();if(tr.width>80&&tr.height>10&&vis(tas[j])){composer=true;break;}}var"
        +" callUi=false;var uis=document.querySelectorAll('[class*=\"voice-call\" "
        +"i],[class*=\"call-overlay\" i],[class*=\"call-controls\" i],[class*=\"in-call\" "
        +"i],[data-testid*=\"voice-call\" i],[data-testid*=\"call-controls\" i]');for(var "
        +"k=0;k<uis.length;k++){if(vis(uis[k])){callUi=true;break;}}var "
        +"h=window.__mqCallHook||{streams:[],pcs:[],endedAt:0};var "
        +"hookLive=h.streams.some(function(st){return st.getTracks().some(function(x){return "
        +"x.readyState==='live';});})||h.pcs.some(function(pc){return "
        +"pc.connectionState==='connected'||pc.connectionState==='connecting'||pc.iceConnectionState==='connected'||pc.iceConnectionState==='checking';});var "
        +"endedText=false;if(!end&&!mute&&!callUi&&!hookLive){var "
        +"tx=document.querySelectorAll('div,span,p');var tstart=Math.max(0,tx.length-400);for(var "
        +"m=tstart;m<tx.length;m++){var te=tx[m];if(te.childElementCount>0)continue;var "
        +"tt=(te.innerText||'').trim();if(tt.length>0&&tt.length<80&&/call (has )?ended|voice call"
        +" ended|call disconnected|you hung up|call "
        +"finished/i.test(tt)&&vis(te)){endedText=true;break;}}}var "
        +"pcDisc=h.pcs.length>0&&!h.pcs.some(function(pc){return pc.connectionState==='connected'||pc.connectionState==='connecting'||pc.iceConnectionState==='connected'||pc.iceConnectionState==='checking'||pc.iceConnectionState==='completed';})&&h.pcs.some(function(pc){return pc.connectionState==='disconnected'||pc.iceConnectionState==='disconnected';});var "
        +"aLive=0,aOff=0;h.streams.forEach(function(st){st.getAudioTracks().forEach(function(t){if(t.readyState==='live'){aLive++;if(!t.enabled)aOff++;}});});return "
        +"JSON.stringify({end:end,mute:mute,start:start,composer:composer,callUi:callUi,endedText:endedText,hookEnded:!!h.endedAt&&!hookLive,hookLive:hookLive,pcDisc:pcDisc,discMs:h.disconnectedAt?Date.now()-h.disconnectedAt:0,trackMuted:aLive>0&&aOff===aLive,audioLive:aLive});}catch(e){return"
        +" JSON.stringify({err:true});}})()";

    /** Wrap getUserMedia / RTCPeerConnection so a remote hangup (your Muse
     *  ending the call via voice.end_call) is observable even if the
     *  muse.ai call UI lingers: mic tracks end and the peer
     *  connection closes. Installed on page finish and before a call
     *  starts; harmless if the page never calls. */
    private void installCallHooks() {
        try { web.evaluateJavascript(CALL_HOOK_JS, null); }
        catch (Throwable ignored) {}
    }

    private void resetCallHook() {
        try {
            web.evaluateJavascript("(function(){try{var h="
                    + "window.__mqCallHook;if(h){h.endedAt=0;h.disconnectedAt=0;}"
                    + "return 'ok';}catch(e){return 'err';}})()", null);
        } catch (Throwable ignored) {}
    }

    /**
     * Remote-hangup detection (beta2). Beta1 only declared the call
     * over when a start-call button was visible AND no end button
     * existed, 3 checks at 5 s intervals after a 20 s grace -- too
     * narrow and too slow, so a remote hangup left the app showing
     * Hang up with wake listening off.
     *
     * Now, every 2 s: in-call signals are an end/mute button, a call
     * UI container, or a live mic track / peer connection from the
     * hooks above. Ended signals are "call ended" text or hook
     * track/PC closure (strong: one check, after 3 s), or no in-call
     * signal while the idle chat UI (start button or composer) is
     * back (two checks, after 6 s). A blank/loading page is
     * inconclusive and only counts after 30 s + 10 s of blanks, so
     * thinking/speaking (call UI present throughout) cannot false-
     * trigger. On detection the UI resets and wake listening resumes if
     * wake was on; no wake listening ever runs during the call.
     */
    private void startCallStatePoll() {
        if (callStatePolling && callActive) return; // keep original start
        final int gen = ++callPollGeneration; // Beta5: kill stale chains
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        callStatePolling = true;
        callMissingChecks = 0;
        callBlankChecks = 0;
        seenCallUi = false;
        callUiGoneChecks = 0;
        callDiscChecks = 0;
        callStartedAt = System.currentTimeMillis();
        callStartedElapsed = android.os.SystemClock.elapsedRealtime();
        installCallHooks();
        callStatePoll = new Runnable() {
            @Override public void run() {
                if (gen != callPollGeneration) return;
                if (!callActive) { callStatePolling = false; return; }
                web.evaluateJavascript(CALL_STATE_JS, value -> {
                    if (gen != callPollGeneration) return;
                    if (!callActive) { callStatePolling = false; return; }
                    try {
                        String json = new JSONObject("{\"v\":" + value + "}")
                                .getString("v");
                        JSONObject st = new JSONObject(json);
                        if (st.optBoolean("err")) {
                            ui.postDelayed(this, 2000);
                            return;
                        }
                        // Sync Mute button with real track state
                        // (covers muting from the web UI itself).
                        if (st.optInt("audioLive") > 0
                                && st.optBoolean("trackMuted") != micMuted) {
                            micMuted = st.optBoolean("trackMuted");
                            refreshVoiceButtons();
                            updateMicStatus();
                        }
                        boolean domCallUi = st.optBoolean("end")
                                || st.optBoolean("mute")
                                || st.optBoolean("callUi");
                        if (domCallUi) seenCallUi = true;
                        boolean inCall = domCallUi
                                || st.optBoolean("hookLive");
                        boolean strongEnded = st.optBoolean("endedText")
                                || st.optBoolean("hookEnded");
                        boolean idleUi = st.optBoolean("start")
                                || st.optBoolean("composer");
                        long age = System.currentTimeMillis() - callStartedAt;
                        // Beta12: call UI we actually saw is gone and the
                        // start-call button is back = remote hangup, even
                        // if the site left the mic track live (hookLive).
                        // 3 consecutive 1s checks; mute keeps domCallUi,
                        // so muting can never trip this.
                        if (seenCallUi && !domCallUi
                                && st.optBoolean("start") && age > 8000) {
                            if (++callUiGoneChecks >= 3)
                                callMissingChecks += 2;
                        } else callUiGoneChecks = 0;
                        // Sustained WebRTC disconnect (can recover, so
                        // require 6s in JS + no DOM call UI / idle back).
                        if (st.optBoolean("pcDisc")
                                && st.optLong("discMs") > 6000
                                && (!domCallUi || idleUi) && age > 8000) {
                            if (++callDiscChecks >= 3)
                                callMissingChecks += 2;
                        } else callDiscChecks = 0;
                        if (strongEnded && age > 3000) {
                            callMissingChecks += 2;
                        } else if (inCall && callUiGoneChecks == 0
                                && callDiscChecks == 0) {
                            callMissingChecks = 0;
                            callBlankChecks = 0;
                        } else if (!inCall && idleUi && age > 6000) {
                            callMissingChecks++;
                            callBlankChecks = 0;
                        } else if (!inCall && !idleUi && age > 30000) {
                            if (++callBlankChecks >= 10)
                                callMissingChecks += 2;
                        }
                        if (callMissingChecks >= 2 && callActive) {
                            handleRemoteCallEnded();
                            return;
                        }
                    } catch (Throwable ignored) {}
                    if (callActive) ui.postDelayed(this, 2000);
                    else callStatePolling = false;
                });
            }
        };
        ui.postDelayed(callStatePoll, 2000);
    }

    /** The web call ended without the user tapping Hang up (e.g. their Muse
     *  hung up remotely): reset to idle and resume wake listening. Never
     *  clicks anything on the page -- the start button may be back. */
    private void handleRemoteCallEnded() {
        if (!callActive && !callStarting) return;
        micMuted = false;
        callActive = false;
        callStarting = false;
        thinking = false;
        callStatePolling = false;
        callPollGeneration++;
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        if (callPoll != null) ui.removeCallbacks(callPoll);
        restoreWebAvatar();
        showStatus("SYSTEM",
                "Call ended. Say \u201cHey, " + museName() + "\u201d for another.");
        restoreWake();
        updateMicStatus();
        // Beta16 watchdog: remote hang-up expected -- if the web
        // call somehow stays live, force-end it after 5 seconds.
        armHangupWatchdog();
    }

    /** Beta10: a page reload ends any web call. Clear native
     *  call state so Call/Hang up, status and wake all agree. */
    private void resetCallStateAfterReload() {
        pageReady = false;
        pendingCallAfterLoad = false;
        pageLoadStartedAt = System.currentTimeMillis();
        armPageLoadFallback();
        boolean wasInCall = callActive || callStarting;
        callActive = false;
        callStarting = false;
        micMuted = false;
        thinking = false;
        callStatePolling = false;
        hangupGeneration++; // cancel any hang-up watchdog
        callPollGeneration++;
        if (callPoll != null) ui.removeCallbacks(callPoll);
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        if (hangupWatchdog != null) ui.removeCallbacks(hangupWatchdog);
        restoreWebAvatar();
        updateMicStatus();
        refreshVoiceButtons();
        if (wasInCall) {
            showBubble("Reloaded \u2014 call ended. Say \u201cHey, "
                    + museName() + "\u201d for another.", 6000);
            // Mic is free once the page reloads; wake resumes.
            ui.postDelayed(this::restoreWake, 1200);
        }
    }

    private void hangupCall() {
        pendingCallAfterLoad = false;
        if (callPoll != null) ui.removeCallbacks(callPoll);
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        callStatePolling = false;
        callPollGeneration++;
        callStarting = false;
        thinking = false;
        boolean was = callActive;
        micMuted = false;
        callActive = false;
        voice.setMode(VoiceEngine.MODE_OFF);
        web.evaluateJavascript(callButtonJs(false), value -> {
            String v = value == null ? "" : value;
            if (was && !v.contains("clicked")) {
                showBubble("Couldn't find the hang-up button on the web: "
                        + "open Chat and hang up from there.", 9000);
            } else {
                showBubble("Call ended. Say \"Hey, " + museName() + "\" for another.", 6000);
            }
        });
        updateMicStatus();
        // Beta16 watchdog (Mickey): hang-up requested. Wake resumes
        // once the web call is confirmed over; if it is still live
        // after 5 seconds the app force-ends it (see below).
        if (was) armHangupWatchdog();
        else restoreWake();
    }

    /** Beta16 hang-up watchdog. Polls the web call state each
     *  second after a hang-up request / remote hang-up. Confirmed
     *  over -> resume wake listening. Still live at 5 seconds ->
     *  click muse.ai's end-call control again, close every peer
     *  connection, stop every mic track, reset to not-in-call and
     *  resume wake listening. A new call (generation change)
     *  cancels it, so it can never kill a fresh call, and it is
     *  never armed during a normal or muted call. */
    /** Beta17 (Mickey): Settings toggle, default ON. Off = the
     *  watchdog never force-ends a stuck call after 5 seconds
     *  (it still notices a real hang-up and resumes wake). */
    private boolean hangupWatchdogEnabled() {
        return prefs.getBoolean("hangupWatchdog", true);
    }

    private void armHangupWatchdog() {
        final int gen = ++hangupGeneration;
        final long armedAt = System.currentTimeMillis();
        if (hangupWatchdog != null) ui.removeCallbacks(hangupWatchdog);
        hangupWatchdog = new Runnable() {
            @Override public void run() {
                if (gen != hangupGeneration || callActive
                        || callStarting) return;
                web.evaluateJavascript(CALL_STATE_JS, value -> {
                    if (gen != hangupGeneration || callActive
                            || callStarting) return;
                    boolean live = true;
                    try {
                        String json = new JSONObject(
                                "{\"v\":" + value + "}").getString("v");
                        JSONObject st = new JSONObject(json);
                        live = st.optBoolean("end")
                                || st.optBoolean("mute")
                                || st.optBoolean("callUi")
                                || st.optBoolean("hookLive");
                        if (st.optBoolean("endedText")
                                || st.optBoolean("hookEnded"))
                            live = false;
                    } catch (Throwable ignored) {}
                    long waited = System.currentTimeMillis() - armedAt;
                    if (!live) {
                        restoreWake();
                        updateMicStatus();
                        return;
                    }
                    if (waited < 5000) {
                        ui.postDelayed(this, 1000);
                        return;
                    }
                    if (!hangupWatchdogEnabled()) {
                        // Beta17: watchdog off in Settings -- never
                        // force-end. Keep watching so wake resumes
                        // when the call really does end.
                        ui.postDelayed(this, 1000);
                        return;
                    }
                    // 5 seconds and still in a call: force-end it.
                    web.evaluateJavascript(callButtonJs(false), null);
                    web.evaluateJavascript(
                        "(function(){try{var h=window.__mqCallHook;"
                        + "if(h){h.pcs.forEach(function(pc){try{pc.close();}"
                        + "catch(e){}});h.streams.forEach(function(st){"
                        + "st.getTracks().forEach(function(t){try{t.stop();}"
                        + "catch(e){}});});h.endedAt=Date.now();}"
                        + "return 'forced';}catch(e){return 'err';}})()",
                        null);
                    micMuted = false;
                    callActive = false;
                    callStarting = false;
                    thinking = false;
                    callStatePolling = false;
                    callPollGeneration++;
                    if (callStatePoll != null)
                        ui.removeCallbacks(callStatePoll);
                    restoreWebAvatar();
                    showBubble("Call force-ended after 5 seconds. Say \""
                            + "Hey, " + museName() + "\" for another.", 7000);
                    showStatus("SYSTEM", "Call ended.");
                    restoreWake();
                    updateMicStatus();
                });
            }
        };
        ui.postDelayed(hangupWatchdog, 1000);
    }

    private void startHangupWatch() {
        // v4: deliberately NO native mic listener during a web call.
        // Opening a second AudioRecord (Vosk hangup watch) fights WebRTC
        // for the headset mic/audio route and can mute or drop the call.
        // The web call owns the mic outright; hang up with the \u2715 / \uD83D\uDCDE
        // button. Wake listening (panel + background service) also stays
        // paused for the whole call and resumes after hangup.
        voice.setMode(VoiceEngine.MODE_OFF);
        WakeService.command(this, WakeService.ACTION_FOREGROUND);
    }

    private void restoreWake() {
        flushHeldScreenshot();
        if (!callActive && !callStarting && !dictating
                && prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE) {
            if (activityResumed) {
                WakeService.start(this); // no-op if background off
                if (WakeService.backgroundListeningEnabled(this)) {
                    WakeService.command(this,
                            WakeService.ACTION_FOREGROUND);
                } else {
                    WakeService.stop(this);
                }
                voice.setPaused(false);
                voice.setMode(VoiceEngine.MODE_WAKE);
            } else if (WakeService.backgroundListeningEnabled(this)) {
                // Minimized + background on: service owns listening.
                voice.setPaused(true);
                WakeService.start(this);
                WakeService.command(this, WakeService.ACTION_BACKGROUND);
            } else {
                // Minimized + background OFF: nothing listens.
                // Beta8 fix: this used to unpause the panel engine,
                // so "Hey, <name>" woke the app while toggled off.
                voice.setPaused(true);
                WakeService.stop(this);
            }
        }
    }

    /** Beta8: send a screenshot held from during a call, once the
     *  call is over and the composer is back. */
    private void flushHeldScreenshot() {
        if (callActive || callStarting) return;
        if (heldScreenshot != null) {
            byte[] shot = heldScreenshot;
            heldScreenshot = null;
            ui.postDelayed(() -> {
                if (!callActive && !callStarting) attachScreenshot(shot);
                else heldScreenshot = shot;
            }, 1500);
        } else if (heldScreenshotTextRetry) {
            heldScreenshotTextRetry = false;
            ui.postDelayed(() -> {
                if (!callActive && !callStarting) {
                    insertPending(false, true);
                } else {
                    heldScreenshotTextRetry = true;
                }
            }, 1500);
        }
    }

    /** JS: pulsa el botón de iniciar (start=true) o colgar (false) llamada. */
    private String callButtonJs(boolean start) {
        return "(function(){try{"
            + "var els=document.querySelectorAll('button,[role=\"button\"]');"
            + "var best=null,bestScore=0;"
            + "for(var i=0;i<els.length;i++){var e=els[i];"
            + "var r=e.getBoundingClientRect();"
            + "if(r.width<8||r.height<8||e.disabled)continue;"
            + "var cs=getComputedStyle(e);"
            + "if(cs.visibility==='hidden'||cs.display==='none')continue;"
            + "var l=((e.getAttribute('aria-label')||'')+' '+(e.title||'')+' '"
            + "+(e.getAttribute('data-testid')||'')+' '+(e.innerText||''))"
            + ".toLowerCase().replace(/\\s+/g,' ');"
            + "var score=0;"
            + (start
                ? "if(/end call|hang ?up|colgar|finalizar|terminar llamada|disconnect|mute|silenciar|send|enviar|attach|adjuntar|dictat|microphone|micr/.test(l))continue;"
                  + "if(l.indexOf('voice call')>=0||l.indexOf('llamada de voz')>=0)score=100;"
                  + "else if(l.indexOf('start call')>=0||l.indexOf('iniciar llamada')>=0||l.indexOf('llamar')>=0)score=90;"
                  + "else if(/\\bcall\\b/.test(l)||l.indexOf('llamada')>=0)score=70;"
                  + "else if(l.indexOf('talk')>=0||l.indexOf('hablar')>=0)score=50;"
                  + "else if(l.indexOf('voice')>=0||l.indexOf('voz')>=0)score=40;"
                : "if(/mute|silenciar|send|enviar/.test(l))continue;"
                  + "if(l.indexOf('end call')>=0||l.indexOf('hang up')>=0||l.indexOf('hangup')>=0||l.indexOf('colgar')>=0)score=100;"
                  + "else if(l.indexOf('finalizar llamada')>=0||l.indexOf('terminar llamada')>=0||l.indexOf('disconnect')>=0||l.indexOf('desconectar')>=0)score=90;"
                  + "else if(l.indexOf('end')>=0&&(l.indexOf('call')>=0||l.indexOf('llamada')>=0))score=80;")
            + "if(score>bestScore){bestScore=score;best=e;}}"
            + "if(best&&bestScore>=40){best.click();return 'clicked:'+bestScore;}"
            + "return 'notfound';}catch(e){return 'err';}})()";
    }

    // ------------------------------------------------- dictado -> compositor

    private void insertPending(boolean fromVoice) {
        insertPending(fromVoice, false);
    }

    private void insertPending(boolean fromVoice, boolean forceSend) {
        if (pendingText == null || pendingText.isEmpty()) return;
        String text = pendingText;
        // Beta10: composer finder hardened -- any contenteditable
        // (not just ="true"), text inputs, visible + bottom-most
        // wins (the chat composer sits at the bottom; search boxes
        // sit at the top), and React-style input events are fired
        // so the send button actually enables.
        String js = "(function(){try{"
                + "var els=document.querySelectorAll('textarea,"
                + "input[type=text],[contenteditable]');"
                + "var el=null,best=-1;"
                + "for(var i=0;i<els.length;i++){var e=els[i];"
                + "if(e.getAttribute&&e.getAttribute('contenteditable')"
                + "==='false')continue;"
                + "var r=e.getBoundingClientRect();"
                + "if(r.width<80||r.height<10)continue;"
                + "var cs=getComputedStyle(e);"
                + "if(cs.display==='none'||cs.visibility==='hidden')"
                + "continue;"
                + "var score=r.bottom+(e.tagName==='TEXTAREA'?50:0)"
                + "+(((e.getAttribute('placeholder')||'')+' '"
                + "+(e.getAttribute('aria-label')||'')).toLowerCase()"
                + ".indexOf('message')>=0?200:0);"
                + "if(score>best){best=score;el=e;}}"
                + "if(!el)return 'no';"
                + "el.focus();"
                + "var cur=(el.value!==undefined?el.value:el.innerText)||'';"
                + "var add=(cur.trim()?(/\\s$/.test(cur)?'':' '):'')"
                + "+" + JSONObject.quote(text) + ";"
                + "var ok=false;"
                + "try{ok=document.execCommand&&document.execCommand("
                + "'insertText',false,add);}catch(e2){}"
                + "if(!ok){if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){"
                + "var s=Object.getOwnPropertyDescriptor("
                + "Object.getPrototypeOf(el),'value');"
                + "var v=cur+add;"
                + "if(s&&s.set)s.set.call(el,v);else el.value=v;}"
                + "else{el.textContent=cur+add;}}"
                + "try{el.dispatchEvent(new InputEvent('beforeinput',"
                + "{bubbles:true,inputType:'insertText',data:add}));"
                + "}catch(e3){}"
                + "try{el.dispatchEvent(new InputEvent('input',"
                + "{bubbles:true,inputType:'insertText',data:add}));"
                + "}catch(e4){el.dispatchEvent(new Event('input',"
                + "{bubbles:true}));}"
                + "el.dispatchEvent(new Event('change',{bubbles:true}));"
                + "return 'ok';}catch(e){return 'err';}})()";
        web.evaluateJavascript(js, value -> {
            if (value != null && value.contains("ok")) {
                screenshotAwaitingSend = false;
                showBubble("\"" + text + "\"  ✓", 5000);
                if (forceSend) {
                    // Quick prompt: send now (composer filled ok).
                    ui.postDelayed(this::sendInWeb, 700);
                } else if (autoSendEnabled()) startSendCountdown();
            } else if (screenshotAwaitingSend && callActive) {
                // Attached mid-call but composer text box unavailable:
                // retry the send when the call ends.
                heldScreenshotTextRetry = true;
                showBubble("Screenshot held \u2014 I'll send it when "
                        + "the call ends.", 8000);
            } else {
                screenshotAwaitingSend = false;
                showBubble("\"" + text + "\"\nCan't find the text box: open Chat and paste or copy it.", 9000);
            }
        });
    }

    private void startSendCountdown() {
        cancelCountdown();
        fairy.setState(AvatarView.STATE_SENDING);
        btnCancelSend.setVisibility(View.VISIBLE);
        showBubble("Sending in 2 seconds…", 4000);
        sendCountdown = () -> {
            btnCancelSend.setVisibility(View.GONE);
            sendInWeb();
            pendingText = "";
            btnInsert.setVisibility(View.GONE);
            btnCopy.setVisibility(View.GONE);
            updateMicStatus();
        };
        ui.postDelayed(sendCountdown, 2000);
    }

    private void cancelCountdown() {
        if (sendCountdown != null) {
            ui.removeCallbacks(sendCountdown);
            sendCountdown = null;
        }
        if (btnCancelSend != null) btnCancelSend.setVisibility(View.GONE);
    }

    private void sendInWeb() {
        // Beta10: broader send-button match (label/title/text/
        // testid, role=button), and Enter now includes keypress.
        String js = "(function(){try{"
                + "var btns=document.querySelectorAll("
                + "'button,[role=\"button\"]');"
                + "for(var i=btns.length-1;i>=0;i--){var b=btns[i];"
                + "if(b.disabled||b.getAttribute('aria-disabled')"
                + "==='true')continue;"
                + "var r=b.getBoundingClientRect();"
                + "if(r.width<8||r.height<8)continue;"
                + "var l=((b.getAttribute('aria-label')||'')+' '"
                + "+(b.title||'')+' '+(b.getAttribute('data-testid')"
                + "||'')+' '+(b.innerText||'')).toLowerCase();"
                + "if(l.indexOf('send')>=0||l.indexOf('enviar')>=0)"
                + "{b.click();return 'btn';}}"
                + "var el=document.activeElement;"
                + "if(el&&el!==document.body){"
                + "['keydown','keypress','keyup'].forEach(function(t){"
                + "el.dispatchEvent(new KeyboardEvent(t,{key:'Enter',"
                + "code:'Enter',keyCode:13,which:13,bubbles:true,"
                + "cancelable:true}));});return 'enter';}"
                + "return 'no';}catch(e){return 'err';}})()";
        web.evaluateJavascript(js, value -> {
            if (value == null || value.contains("no") || value.contains("err")) {
                showBubble("I couldn't send it myself: open Chat and hit send.", 8000);
            } else {
                thinking = true;
                updateMicStatus();
                showBubble("Sent. Thinking…", 12000);
                watchForReply();
            }
        });
    }

    /**
     * Mejor esfuerzo: tras enviar, mira si aparece una respuesta nueva en
     * la propia web (tu sesión, en tu visor) y la resume en el bocadillo.
     * Si la estructura de la web no se reconoce, no pasa nada: la respuesta
     * completa sigue en el panel.
     */
    private void watchForReply() {
        if (replyPoll != null) ui.removeCallbacks(replyPoll);
        final long deadline = System.currentTimeMillis() + 90000;
        replyPoll = new Runnable() {
            @Override public void run() {
                String js = "(function(){try{"
                        + "var sels=['[data-message-author-role=\"assistant\"]',"
                        + "'[data-testid*=\"assistant\"]','[class*=\"assistant\"]'];"
                        + "for(var k=0;k<sels.length;k++){var els=document.querySelectorAll(sels[k]);"
                        + "for(var i=els.length-1;i>=0;i--){var t=(els[i].innerText||'').trim();"
                        + "if(t.length>2)return t.substring(0,400);}}"
                        + "return '';}catch(e){return '';}})()";
                web.evaluateJavascript(js, value -> {
                    String t = "";
                    try {
                        if (value != null && !"null".equals(value)) {
                            t = new JSONObject("{\"v\":" + value + "}").getString("v").trim();
                        }
                    } catch (Throwable ignored) {}
                    if (!t.isEmpty() && !t.equals(replyBaseline)) {
                        replyBaseline = t;
                        thinking = false;
                                                String brief = t.length() > 160 ? t.substring(0, 160) + "…" : t;
                        showBubble(brief, 14000);
                        return;
                    }
                    if (System.currentTimeMillis() < deadline) ui.postDelayed(this, 3000);
                });
            }
        };
        ui.postDelayed(replyPoll, 3000);
    }

    private void copyPending() {
        if (pendingText == null || pendingText.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Muse dictation", pendingText));
        Toast.makeText(this, "Dictation copied", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------- v1: panel

    /** Beta13 (Mickey): reload icon, third try, done properly.
     *  Beta11's glyph sat right/high (font metrics). Beta12's
     *  hand-drawn arc+arrowhead was worse: measured in a 24dp
     *  box its ink bbox was y -0.97..21.38 (center 10.2, not
     *  12) -- the arrowhead poked above the arc, cramming the
     *  icon to the top -- and compound-drawable placement in a
     *  Button adds its own baseline offset on top of that.
     *  Now: the standard filled refresh path (24x24 design
     *  box, ink bbox exactly x 4..20, y 4..20, center 12,12)
     *  drawn directly in onDraw, scaled and translated so the
     *  design-box center lands on the button's exact center.
     *  No text, no compound drawable, nothing to misalign. */
    private class ReloadButton extends Button {
        private final android.graphics.Paint paint =
                new android.graphics.Paint(
                        android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path icon = buildIconPath();
        // Filled refresh outline in a 24x24 design box: outer
        // arc r8, inner arc r6, arrowhead triangle at top
        // right. Ink bbox is exactly x 4..20, y 4..20.
        private android.graphics.Path buildIconPath() {
            android.graphics.Path path = new android.graphics.Path();
            // Outer arc from -45deg the long way round (top,
            // left, bottom) to (20,12).
            path.arcTo(new android.graphics.RectF(4, 4, 20, 20),
                    -45f, -315f, true);
            path.lineTo(18, 12);
            // Inner arc back (bottom, left, top) to -45deg.
            path.arcTo(new android.graphics.RectF(6, 6, 18, 18),
                    0f, 315f, false);
            path.lineTo(13, 11);
            path.lineTo(20, 11);
            path.lineTo(20, 4);
            path.close();
            return path;
        }
        ReloadButton(Context ctx, View.OnClickListener click) {
            super(ctx);
            paint.setColor(FG);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            setOnClickListener(click);
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            // Background is drawn by the framework before this;
            // deliberately no super.onDraw (there is no text).
            float size = Math.min(getWidth(), getHeight()) * 0.62f;
            if (size <= 0) return;
            float scale = size / 24f;
            c.save();
            c.translate(getWidth() / 2f - 12f * scale,
                    getHeight() / 2f - 12f * scale);
            c.scale(scale, scale);
            c.drawPath(icon, paint);
            c.restore();
        }
    }

    // ------------------------------------------------ Beta13 tour
    // Mickey: after onboarding, point at the real buttons and
    // explain each one. Dim everything except the highlighted
    // control (accent outline), tooltip card placed so it does
    // not cover the control, Next/Back/Skip/Done + progress.
    // The overlay eats all taps: the tour itself can never
    // start a call, screenshot, or camera.
    private static class TourStep {
        final View view; final String title; final String body;
        final boolean topStrip;
        TourStep(View v, String t, String b) { this(v, t, b, false); }
        TourStep(View v, String t, String b, boolean strip) {
            view = v; title = t; body = b; topStrip = strip;
        }
    }

    /** Dim layer with a clear rounded-rect hole + accent ring
     *  around the current tour target. */
    private class TourDimView extends View {
        private final android.graphics.Paint dimPaint =
                new android.graphics.Paint(
                        android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint ringPaint =
                new android.graphics.Paint(
                        android.graphics.Paint.ANTI_ALIAS_FLAG);
        private android.graphics.RectF hole;
        TourDimView(Context ctx) {
            super(ctx);
            dimPaint.setColor(LIGHT_MODE
                    ? Color.argb(150, 0x2A, 0x34, 0x44)
                    : Color.argb(175, 0, 0, 0));
            dimPaint.setStyle(android.graphics.Paint.Style.FILL);
            ringPaint.setColor(ACCENT_DARK);
            ringPaint.setStyle(android.graphics.Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(3));
        }
        void setHole(android.graphics.RectF r) {
            hole = r;
            invalidate();
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            android.graphics.Path path = new android.graphics.Path();
            path.setFillType(android.graphics.Path.FillType.EVEN_ODD);
            path.addRect(0, 0, getWidth(), getHeight(),
                    android.graphics.Path.Direction.CW);
            if (hole != null) {
                path.addRoundRect(hole, dp(24), dp(24),
                        android.graphics.Path.Direction.CW);
            }
            c.drawPath(path, dimPaint);
            if (hole != null) {
                // Bright ring just outside the hole; a white
                // under-ring keeps it visible on any accent.
                ringPaint.setColor(Color.WHITE);
                ringPaint.setStrokeWidth(dp(5));
                c.drawRoundRect(hole, dp(24), dp(24), ringPaint);
                ringPaint.setColor(ACCENT_DARK);
                ringPaint.setStrokeWidth(dp(3));
                c.drawRoundRect(hole, dp(24), dp(24), ringPaint);
            }
        }
    }

    private boolean tourShowing() {
        return tourOverlay != null
                && tourOverlay.getVisibility() == View.VISIBLE;
    }

    private void startTour() {
        if (tourOverlay == null || isFinishing()) return;
        // Tour runs on the expanded panel, where every control
        // it explains actually lives.
        if (fairyMode) setFairyMode(false);
        // Let the expanded layout settle before measuring.
        ui.postDelayed(() -> {
            if (isFinishing()) return;
            buildTourSteps();
            if (tourSteps.isEmpty()) {
                showBubble("Say \u201cHey, " + museName()
                        + "\u201d to call.", 5000);
                return;
            }
            tourIndex = 0;
            tourOverlay.setVisibility(View.VISIBLE);
            tourOverlay.bringToFront();
            showTourStep();
        }, 400);
    }

    private void buildTourSteps() {
        tourSteps.clear();
        String name = museName();
        addTourStep(expandedTitleBox, "Clock + battery",
                "This pill is Muse Quest, the time, and your "
                        + "Quest battery at a glance.");
        addTourStep(btnWake, "Wake + Auto",
                "Wake listens for \u201cHey, " + name + "\u201d so "
                        + "you can call hands-free. Auto (next to "
                        + "it) sends dictated text by itself after "
                        + "2 seconds.");
        addTourStep(btnSettingsPanel, "Settings",
                "Name, wake word, appearance, accent color, "
                        + "updates, and replaying this tour all "
                        + "live in Settings.");
        addTourStep(btnReload, "Reload",
                "This round arrow reloads the Muse page if it "
                        + "ever looks stuck. Reloading ends a call.");
        addTourStep(btnOpen, "Call " + name,
                "The big button starts a voice call with " + name
                        + " (or just say \u201cHey, " + name
                        + "\u201d). In a call it turns red to hang "
                        + "up; Mute beside it mutes your mic.");
        addTourStep(btnDictatePanel, "Dictate",
                "Tap Dictate and speak to type a message "
                        + "instead of using the keyboard.");
        addTourStep(fairyToggle, "Compact",
                "Compact shrinks Muse Quest to a small popup "
                        + "with a big clock. Its Chat button "
                        + "brings this full view back.");
        addTourStep(btnCameraPanel, "Camera",
                "Camera lets " + name + " see through the Quest "
                        + "cameras and answer about what's in "
                        + "front of you.");
        addTourStep(btnScreenshotPanel, "Screenshot",
                "Screenshot shares one picture of your whole "
                        + "Quest view with " + name + " \u2014 "
                        + "handy for showing what you see. It "
                        + "asks permission first.");
        if (webFrame != null && webFrame.isShown()
                && webFrame.getWidth() > 0) {
            tourSteps.add(new TourStep(webFrame, "Chat",
                    "This big area is muse.ai itself: your "
                            + "chats, memory, and sign-in. "
                            + "Everything above is Muse Quest's "
                            + "controls around it.", true));
        }
    }

    private void addTourStep(View v, String title, String body) {
        // Adapt to state: a control that isn't on screen in
        // this layout simply isn't toured.
        if (v == null || !v.isShown() || v.getWidth() <= 0
                || v.getHeight() <= 0) return;
        tourSteps.add(new TourStep(v, title, body));
    }

    private void showTourStep() {
        if (tourIndex < 0 || tourIndex >= tourSteps.size()) {
            endTour(true);
            return;
        }
        final TourStep step = tourSteps.get(tourIndex);
        // Measure after layout so the hole lands on the real
        // button even right after a mode switch/resize.
        tourOverlay.post(() -> {
            if (!tourShowing() || tourIndex < 0
                    || tourIndex >= tourSteps.size()
                    || tourSteps.get(tourIndex) != step) return;
            int[] rootLoc = new int[2];
            int[] loc = new int[2];
            rootView.getLocationInWindow(rootLoc);
            step.view.getLocationInWindow(loc);
            float left = loc[0] - rootLoc[0];
            float top = loc[1] - rootLoc[1];
            float right = left + step.view.getWidth();
            float bottom = top + step.view.getHeight();
            if (step.topStrip) {
                // Chat area is huge: highlight its top strip
                // and put the card below it.
                bottom = Math.min(bottom, top + dp(120));
            }
            int pad = dp(6);
            android.graphics.RectF hole = new android.graphics.RectF(
                    Math.max(dp(4), left - pad),
                    Math.max(dp(4), top - pad),
                    Math.min(rootView.getWidth() - dp(4), right + pad),
                    Math.min(rootView.getHeight() - dp(4), bottom + pad));
            tourDim.setHole(hole);
            buildTourCard(step, hole);
        });
    }

    private void buildTourCard(TourStep step,
            android.graphics.RectF hole) {
        if (tourCard != null) tourOverlay.removeView(tourCard);
        LinearLayout card = new LinearLayout(this);
        tourCard = card;
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(sheetColor(), 28, STROKE));
        card.setElevation(dp(18));
        card.setPadding(dp(20), dp(16), dp(20), dp(14));
        card.setOnClickListener(v -> { /* absorb taps */ });

        TextView title = glassText(step.title, 21, FG, true);
        title.setPadding(0, 0, 0, dp(2));
        card.addView(title);
        TextView body = glassText(step.body, 16, MUTED, false);
        body.setPadding(0, 0, 0, dp(10));
        card.addView(body);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView progress = glassText(
                (tourIndex + 1) + " of " + tourSteps.size(),
                14, MUTED, true);
        progress.setPadding(0, 0, dp(8), 0);
        row.addView(progress, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        boolean last = tourIndex == tourSteps.size() - 1;
        if (tourIndex > 0) {
            Button back = modeButton("Back", v -> {
                tourIndex--;
                showTourStep();
            });
            back.setTextSize(16);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(92), dp(50));
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(back, lp);
        }
        if (!last) {
            Button skip = modeButton("Skip", v -> endTour(false));
            skip.setTextSize(16);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(92), dp(50));
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(skip, lp);
        }
        Button next = modeButton(last ? "Done" : "Next", v -> {
            if (last) endTour(true);
            else {
                tourIndex++;
                showTourStep();
            }
        });
        next.setTextSize(17);
        styleButton(next, ACCENT_DARK);
        next.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                dp(112), dp(50));
        nlp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(next, nlp);
        card.addView(row);

        int rootW = rootView.getWidth();
        int rootH = rootView.getHeight();
        int cardW = Math.min(dp(520), rootW - dp(32));
        card.measure(View.MeasureSpec.makeMeasureSpec(
                        cardW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(
                        0, View.MeasureSpec.UNSPECIFIED));
        int cardH = card.getMeasuredHeight();
        // Below the highlighted control if it fits there,
        // otherwise above it; never covering the control.
        int gap = dp(16);
        int y;
        if (hole.bottom + gap + cardH <= rootH - dp(12)) {
            y = (int) hole.bottom + gap;
        } else if (hole.top - gap - cardH >= dp(12)) {
            y = (int) hole.top - gap - cardH;
        } else {
            // No clear side (very short panel): bottom of the
            // panel, clear of the header controls.
            y = Math.max(dp(12), rootH - dp(12) - cardH);
        }
        int x = (int) ((hole.left + hole.right) / 2 - cardW / 2);
        x = Math.max(dp(12), Math.min(x, rootW - dp(12) - cardW));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = x;
        lp.topMargin = y;
        tourOverlay.addView(card, lp);
    }

    private void endTour(boolean completed) {
        tourIndex = -1;
        tourSteps.clear();
        if (tourCard != null) {
            tourOverlay.removeView(tourCard);
            tourCard = null;
        }
        if (tourDim != null) tourDim.setHole(null);
        if (tourOverlay != null) tourOverlay.setVisibility(View.GONE);
        if (completed) {
            showBubble("That's the tour. Say \u201cHey, "
                    + museName() + "\u201d to call.", 5000);
        }
    }

    private Button barButton(String glyph, String desc, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(glyph);
        b.setTextSize(20);
        b.setTextColor(FG);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setContentDescription(desc);
        b.setBackground(buttonBackground(SURFACE_2));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setSingleLine(true);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(52));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout buildErrorBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(BG);
        box.setPadding(dp(32), dp(32), dp(32), dp(32));
        TextView t = new TextView(this);
        t.setText("Couldn't load Muse");
        t.setTextColor(FG);
        t.setTextSize(26);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        TextView s = new TextView(this);
        s.setText("Check the headset Wi-Fi connection and try again.\n"
                + "If it's a sign-in problem, open it in the Quest browser.");
        s.setTextColor(MUTED);
        s.setTextSize(17);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, dp(16), 0, dp(28));
        box.addView(s);
        Button retry = bigButton("Retry");
        retry.setOnClickListener(v -> {
            hideError();
            String url = web.getUrl();
            web.loadUrl(url != null ? url : HOME);
        });
        box.addView(retry);
        Button browser = bigButton("Open in browser");
        browser.setOnClickListener(v -> openInBrowser());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        lp.topMargin = dp(16);
        browser.setLayoutParams(lp);
        box.addView(browser);
        return box;
    }

    private Button bigButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(19);
        b.setTextColor(FG);
        b.setBackground(buttonBackground(ACCENT_DARK));
        b.setTextColor(Color.WHITE);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        return b;
    }

    private void hideError() {
        if (errorBox != null) errorBox.setVisibility(View.GONE);
    }

    private void scheduleReconnect(WebView view) {
        reconnectAttempts++;
        long delay = reconnectAttempts == 1 ? 5000
                : reconnectAttempts == 2 ? 15000 : 30000;
        showBubble("Connection dropped \u2014 reconnecting\u2026", 5000);
        ui.postDelayed(() -> {
            if (!callActive && !callStarting && !isFinishing()) {
                hideError();
                view.reload();
            }
        }, delay);
    }

    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSafeBrowsingEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        // User-agent honesto: no se falsea para saltar políticas de login.

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);

        if (android.os.Build.VERSION.SDK_INT >= 26) {
            // Don't let the renderer be deprioritized/killed when the
            // panel is minimized mid-call.
            web.setRendererPriorityPolicy(
                    WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri uri = req.getUrl();
                String scheme = uri.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) return false;
                try {
                    Intent intent;
                    if ("intent".equals(scheme)) {
                        intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
                    } else {
                        intent = new Intent(Intent.ACTION_VIEW, uri);
                    }
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                            "No app available to open that link", Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                hideError();
                // Beta11 load gate: main-frame muse.ai load started.
                if (url != null && url.contains("muse.ai")) {
                    pageReady = false;
                    pageLoadStartedAt = System.currentTimeMillis();
                    armPageLoadFallback();
                    if (!callActive && !callStarting) updateMicStatus();
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                reconnectAttempts = 0;
                installCallHooks();
                // Beta11: page finished -> release the call gate.
                if (url != null && url.contains("muse.ai")) {
                    pageReady = true;
                    if (pageLoadFallback != null)
                        ui.removeCallbacks(pageLoadFallback);
                    if (pendingCallAfterLoad
                            && !callActive && !callStarting) {
                        pendingCallAfterLoad = false;
                        startCall();
                    } else if (!callActive && !callStarting) {
                        updateMicStatus();
                    }
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view,
                    android.webkit.RenderProcessGoneDetail detail) {
                if (!callActive && !callStarting) scheduleReconnect(view);
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    progress.setVisibility(View.INVISIBLE);
                    // Beta11 auto-reconnect; never reload mid-call.
                    if (!callActive && !callStarting
                            && reconnectAttempts < 3) {
                        scheduleReconnect(view);
                    } else {
                        errorBox.setVisibility(View.VISIBLE);
                    }
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.INVISIBLE : View.VISIBLE);
                // Beta11 fallback: progress 100 also releases gate
                // if onPageFinished is delayed for subresources.
                if (newProgress >= 100 && !pageReady
                        && view.getUrl() != null
                        && view.getUrl().contains("muse.ai")) {
                    pageReady = true;
                    if (pendingCallAfterLoad
                            && !callActive && !callStarting) {
                        pendingCallAfterLoad = false;
                        startCall();
                    } else if (!callActive && !callStarting) {
                        updateMicStatus();
                    }
                }
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                boolean trusted = isMuseOrigin(request.getOrigin());
                boolean audioOnly = true;
                boolean wantsAudio = false;
                for (String r : request.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) wantsAudio = true;
                    else audioOnly = false;
                }
                if (!trusted || !audioOnly || !wantsAudio) {
                    request.deny();
                    return;
                }
                // La web pide el micro: es la llamada de voz. Se concede
                // (solo origen muse.ai, solo audio) y se marca en llamada.
                voice.setMode(VoiceEngine.MODE_OFF);
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    request.grant(request.getResources());
                    callStarting = false;
                    callActive = true;
                    showBubble("In call. Voice commands off \u2014 tap Hang up.", 8000); tryIsolateWebAvatar();
                    startHangupWatch(); startCallStatePoll();
                    updateMicStatus();
                } else {
                    pendingAudio = request;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                            REQ_AUDIO_WEB);
                }
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingAudio == request) pendingAudio = null;
                if (callActive) handleRemoteCallEnded();
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent;
                try {
                    intent = params.createIntent();
                } catch (Exception e) {
                    intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                }
                try {
                    startActivityForResult(intent, REQ_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    Toast.makeText(MainActivity.this,
                            "No file picker available", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }
        });

        web.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String disposition,
                                        String mime, long length) {
                try {
                    String name = URLUtil.guessFileName(url, disposition, mime);
                    name = name.replaceAll("[^A-Za-z0-9._-]", "_");
                    if (name.isEmpty() || name.startsWith(".")) name = "download-" + name;
                    DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                    req.setMimeType(mime);
                    req.addRequestHeader("User-Agent", userAgent);
                    String cookie = CookieManager.getInstance().getCookie(url);
                    if (cookie != null) req.addRequestHeader("Cookie", cookie);
                    req.setTitle(name);
                    req.setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    req.setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS, name);
                    DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    dm.enqueue(req);
                    Toast.makeText(MainActivity.this,
                            "Downloading " + name, Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                            "Couldn't start the download", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private boolean isMuseOrigin(Uri origin) {
        try {
            if (origin == null || !"https".equals(origin.getScheme())) return false;
            String host = new URI(origin.toString()).getHost();
            return host != null && (host.equals("muse.ai") || host.endsWith(".muse.ai"));
        } catch (Exception e) {
            return false;
        }
    }



    // ===== Beta2 Screenshot: WHOLE headset view only (Mickey) =====
    // Hard constraint: if this could only capture the Muse Quest
    // panel itself, it must not exist. So the consent intent is
    // built with MediaProjectionConfig.createConfigForDefaultDisplay()
    // (API 34+), which requests the entire default display and does
    // NOT offer the single-app/panel choice. Pre-34 there is no
    // single-app choice at all: createScreenCaptureIntent() is
    // whole-display. Meta Horizon docs (checked 2026-12-29):
    // MediaProjection can "capture the user's whole view or a single
    // panel"; we deliberately pick whole view. One frame only: the
    // projection is stopped as soon as the frame is grabbed, and
    // the image is shared into the muse.ai chat (screen sharing
    // to your own Muse, per Meta's MediaProjection policy scope).
    /** Beta6: screenshot outcomes must be VISIBLE. Beta2-5 sent
     *  them to the caption pill, which is hidden in expanded view
     *  (same bug class as the Beta4 updater), and only caught
     *  Exception -- an Error (e.g. a MediaProjection API class
     *  missing on Horizon OS, or OOM) crashed the whole app.
     *  Every screenshot path now catches Throwable and reports
     *  on a glass sheet instead of dying. */
    private void screenshotSheet(String title, String message) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            ui.post(() -> screenshotSheet(title, message));
            return;
        }
        try {
            showUpdateSheet(title, message, null, null);
        } catch (Throwable t) {
            try {
                Toast.makeText(this, title + ": " + message,
                        Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {}
        }
    }

    private static String errText(Throwable t) {
        String m = t.getMessage();
        return t.getClass().getSimpleName()
                + (m == null || m.isEmpty() ? "" : ": " + m);
    }

    private void requestScreenshot() {
        if (screenshotBusy) {
            showBubble("Screenshot already in progress…", 4000);
            return;
        }
        if (callStarting) {
            screenshotSheet("Screenshot",
                    "Call is still connecting \u2014 try again in a moment.");
            return;
        }
        // Beta8: screenshot during an active call is allowed. The
        // consent dialog pauses us, but onPause already protects the
        // WebRTC call (no web.onPause while callActive).
        if (cameraMode || projectionMode) {
            screenshotSheet("Screenshot",
                    "Exit camera mode first to take a screenshot.");
            return;
        }
        try {
            android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager)
                    getSystemService(MEDIA_PROJECTION_SERVICE);
            Intent intent;
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                // Whole default display only -- no single-panel option.
                intent = mpm.createScreenCaptureIntent(
                    android.media.projection.MediaProjectionConfig
                        .createConfigForDefaultDisplay());
            } else {
                intent = mpm.createScreenCaptureIntent();
            }
            screenshotBusy = true;
            refreshScreenshotButtons();
            showBubble("Sharing your whole Quest view: approve the "
                    + "system dialog (whole screen, not a single app).", 9000);
            startActivityForResult(intent, REQ_SCREENSHOT);
        } catch (Throwable t) {
            // Beta6: was catch(Exception) -- an Error here (missing
            // MediaProjectionConfig on this Horizon build, etc.)
            // crashed the app on tap. No silent fallback to the
            // plain intent either: on API 34+ that can offer
            // single-panel capture, which Mickey ruled out.
            screenshotBusy = false;
            refreshScreenshotButtons();
            screenshotSheet("Screenshot unavailable",
                    "Couldn't open whole-view screen sharing ("
                    + errText(t) + "). Nothing was shared.");
        }
    }

    private void refreshScreenshotButtons() {
        String t = screenshotBusy ? "Sharing…" : "Screenshot";
        if (btnScreenshotPanel != null) {
            btnScreenshotPanel.setText(t);
            btnScreenshotPanel.setEnabled(!screenshotBusy);
        }
        if (btnScreenshotCompact != null) {
            btnScreenshotCompact.setText(t);
            btnScreenshotCompact.setEnabled(!screenshotBusy);
        }
    }

    private void finishScreenshot(String bubble) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            ui.post(() -> finishScreenshot(bubble));
            return;
        }
        screenshotBusy = false;
        refreshScreenshotButtons();
        if (bubble == null) return;
        String low = bubble.toLowerCase();
        if (low.contains("failed") || low.contains("cancelled")
                || low.contains("couldn't") || low.contains("unavailable")) {
            screenshotSheet("Screenshot", bubble);
        } else {
            showBubble(bubble, 8000);
        }
    }

    /** Consent granted: grab exactly one whole-view frame, stop the
     *  projection, attach the JPEG to the muse.ai composer + send. */
    private void captureScreenshotFrame(int result, Intent data) {
        // Beta6: whole setup runs off the main thread. Waiting for
        // the FGS latch on main would block the very thread that
        // delivers the service lifecycle.
        new Thread(() -> {
            try {
                captureScreenshotFrameWorker(result, data);
            } catch (Throwable t) {
                finishScreenshot("Screenshot failed: " + errText(t));
            }
        }, "musequest-shot-setup").start();
    }

    private void captureScreenshotFrameWorker(int result, Intent data) {
        final android.media.projection.MediaProjection[] proj =
                new android.media.projection.MediaProjection[1];
        final android.hardware.display.VirtualDisplay[] vd =
                new android.hardware.display.VirtualDisplay[1];
        final android.media.ImageReader[] reader =
                new android.media.ImageReader[1];
        final android.os.HandlerThread[] thread =
                new android.os.HandlerThread[1];
        Runnable cleanup = () -> {
            try { if (vd[0] != null) vd[0].release(); } catch (Throwable ignored) {}
            try { if (reader[0] != null) reader[0].close(); } catch (Throwable ignored) {}
            try { if (proj[0] != null) proj[0].stop(); } catch (Throwable ignored) {}
            try { if (thread[0] != null) thread[0].quitSafely(); } catch (Throwable ignored) {}
            try { stopService(new Intent(this, ProjectionService.class)); }
            catch (Throwable ignored) {}
        };
        try {
            // Beta6: startForegroundService is async. Beta2-5 called
            // getMediaProjection/createVirtualDisplay immediately,
            // racing ProjectionService.onCreate/startForeground --
            // on Android 14+ that throws (no mediaProjection FGS
            // running yet). Wait for the service to signal it is
            // actually foreground before touching the token. The
            // consent result is single-use, so it is only consumed
            // after the FGS is up.
            ProjectionService.resetForegroundSignal();
            Intent svc = new Intent(this, ProjectionService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26)
                startForegroundService(svc); else startService(svc);
            if (!ProjectionService.awaitForeground(3000)) {
                throw new IllegalStateException(
                        "screen-sharing service didn't start"
                        + (ProjectionService.lastError == null ? ""
                           : " (" + ProjectionService.lastError + ")"));
            }
            android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager)
                    getSystemService(MEDIA_PROJECTION_SERVICE);
            proj[0] = mpm.getMediaProjection(result, data);
            if (proj[0] == null) throw new IllegalStateException("no projection token");
            // Android 14+: a callback must be registered before
            // createVirtualDisplay, and the FGS must be running.
            proj[0].registerCallback(
                new android.media.projection.MediaProjection.Callback() {
                    @Override public void onStop() { /* one-frame; handled below */ }
                }, ui);
            thread[0] = new android.os.HandlerThread("musequest-screenshot");
            thread[0].start();
            // 16:9 whole-view frame; Horizon compositor scales the
            // headset view onto this surface (may letterbox).
            reader[0] = android.media.ImageReader.newInstance(
                    1920, 1080, android.graphics.PixelFormat.RGBA_8888, 3);
            vd[0] = proj[0].createVirtualDisplay("MuseQuestScreenshot",
                    1920, 1080, 320,
                    android.hardware.display.DisplayManager
                            .VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader[0].getSurface(), null,
                    new Handler(thread[0].getLooper()));
            if (vd[0] == null) throw new IllegalStateException("no virtual display");
        } catch (Throwable t) {
            cleanup.run();
            finishScreenshot("Screenshot failed: " + errText(t));
            return;
        }
        ui.post(() -> showBubble("Capturing your whole view\u2026", 6000));
        new Thread(() -> {
            byte[] jpeg = null;
            String error = null;
            try {
                // Let the compositor deliver real frames; skip early
                // black frames, give up after ~6s rather than hang.
                long deadline = System.currentTimeMillis() + 6000;
                android.graphics.Bitmap best = null;
                while (System.currentTimeMillis() < deadline) {
                    Thread.sleep(350);
                    android.media.Image img = null;
                    try { img = reader[0].acquireLatestImage(); }
                    catch (Throwable ignored) {}
                    if (img == null) continue;
                    try {
                        android.media.Image.Plane plane = img.getPlanes()[0];
                        java.nio.ByteBuffer buf = plane.getBuffer();
                        int ps = plane.getPixelStride();
                        int rs = plane.getRowStride();
                        int w = img.getWidth(), h = img.getHeight();
                        android.graphics.Bitmap bmp =
                            android.graphics.Bitmap.createBitmap(
                                rs / ps, h,
                                android.graphics.Bitmap.Config.ARGB_8888);
                        bmp.copyPixelsFromBuffer(buf);
                        if (bmp.getWidth() != w) {
                            android.graphics.Bitmap cropped =
                                android.graphics.Bitmap.createBitmap(bmp, 0, 0, w, h);
                            bmp.recycle();
                            bmp = cropped;
                        }
                        if (best != null) best.recycle();
                        best = bmp;
                        // Non-black check on a coarse sample grid.
                        long sum = 0; int samples = 0;
                        for (int y = h / 8; y < h; y += h / 8) {
                            for (int x = w / 8; x < w; x += w / 8) {
                                int px = best.getPixel(x, y);
                                sum += ((px >> 16) & 0xff)
                                     + ((px >> 8) & 0xff) + (px & 0xff);
                                samples++;
                            }
                        }
                        if (samples > 0 && sum / samples > 12) break;
                    } finally {
                        try { img.close(); } catch (Throwable ignored) {}
                    }
                }
                if (best == null) {
                    error = "no frame arrived from Horizon OS";
                } else {
                    java.io.ByteArrayOutputStream out =
                            new java.io.ByteArrayOutputStream();
                    best.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out);
                    best.recycle();
                    jpeg = out.toByteArray();
                    if (jpeg.length < 8000)
                        error = "captured frame looked empty";
                }
            } catch (Throwable t) {
                // Beta6: OOM/Error in the frame thread used to kill
                // the process (uncaught thread exception).
                error = errText(t);
            }
            try { cleanup.run(); } catch (Throwable ignored) {}
            final byte[] shot = jpeg;
            final String err = error;
            ui.post(() -> {
                if (shot == null) {
                    finishScreenshot("Screenshot failed: " + err);
                    return;
                }
                attachScreenshot(shot);
            });
        }, "musequest-shot").start();
    }

    private void attachScreenshot(byte[] jpeg) {
      try {
        if (web == null) {
            if (callActive) {
                heldScreenshot = jpeg;
                finishScreenshot("Screenshot held — I'll send it to "
                        + museName() + " when the call ends.");
            } else {
                finishScreenshot(
                        "Couldn't attach the screenshot: chat not ready.");
            }
            return;
        }
        String b64 = android.util.Base64.encodeToString(
                jpeg, android.util.Base64.NO_WRAP);
        String js = attachFilesJs(new String[][]{
                {b64, "quest-screenshot.jpg", "image/jpeg"}});
        web.evaluateJavascript(js, value -> {
            String v = value == null ? "" : value;
            if (v.contains("ok")) {
                pendingText = "Screenshot of my whole Quest view, shared "
                        + "from Muse Quest. Take a look and keep it in context.";
                screenshotAwaitingSend = true;
                ui.postDelayed(() -> insertPending(false, true), 1200);
                finishScreenshot(callActive
                        ? "Screenshot attached — sending to " + museName()
                                + " during the call…"
                        : "Screenshot attached — sending to "
                                + museName() + "…");
            } else if (callActive) {
                // Beta8 fallback: composer hidden mid-call. Hold the
                // shot and send it when the call ends.
                heldScreenshot = jpeg;
                finishScreenshot("Screenshot held — I'll send it to "
                        + museName() + " when the call ends.");
            } else {
                finishScreenshot("Couldn't attach the screenshot in chat ("
                        + v + "). Open Chat and try again.");
            }
        });
      } catch (Throwable t) {
        finishScreenshot("Couldn't attach the screenshot: " + errText(t));
      }
    }

    // ===== Fallback MediaProjection (Skarred Ghost / Julian Triveri) =====
    // Captura la pantalla MR (passthrough + virtuales), recorta el centro
    // limpio (HUD en periferia no contamina) y envía fotogramas al chat.
    // Pegas: imagen con virtuales, puede impedir grabación Horizon.
    private void requestProjection() {
        try {
            android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
        } catch (Exception e) { showBubble("MediaProjection not available: " + e.getMessage(), 8000); }
    }
    private void startProjection(int result, Intent data) {
        try {
            Intent svc = new Intent(this, ProjectionService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(svc); else startService(svc);
            android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            mediaProjection = mpm.getMediaProjection(result, data);
            projectionMode = true; pendingCamera = false;
            if (btnProjection != null) btnProjection.setVisibility(View.GONE);
            if (btnCamSettings != null) btnCamSettings.setVisibility(View.GONE);
            showBubble("MR screen shared: clean center, HUD at the edges.", 6000);
            if (cameraMode) { clipRecording = false; startClip(); } else enterCameraMode();
        } catch (Exception e) { showBubble("MediaProjection failed: " + e.getMessage(), 9000); }
    }
    private void startProjectionClip() {
        projectionFrames.clear();
        try {
            if (projectionReader == null) {
                projectionThread = new android.os.HandlerThread("musse-projection");
                projectionThread.start();
                projectionReader = android.media.ImageReader.newInstance(1024, 1024,
                    android.graphics.PixelFormat.RGBA_8888, 2);
                virtualDisplay = mediaProjection.createVirtualDisplay("MusseMR", 1024, 1024, 320,
                    android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    projectionReader.getSurface(), null, new Handler(projectionThread.getLooper()));
            }
        } catch (Exception e) { setCamStatus("Couldn't create the screen capture: " + e.getMessage()); return; }
        clipRecording = true; clipSending = false; clipStartMs = System.currentTimeMillis();
        startRecTimer();
        if (!callActive && !callStarting && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.setQuestionWav(questionWav); voice.setPaused(false); voice.setMode(VoiceEngine.MODE_QUESTION);
        }
        projectionGrab = new Runnable() { @Override public void run() {
            if (!cameraMode || !clipRecording || !projectionMode) return;
            grabProjectionFrame();
            ui.postDelayed(this, 900);
        }};
        ui.post(projectionGrab);
    }
    private void grabProjectionFrame() {
        new Thread(() -> {
            try {
                android.media.Image img = projectionReader.acquireLatestImage();
                if (img == null) return;
                android.media.Image.Plane plane = img.getPlanes()[0];
                java.nio.ByteBuffer buf = plane.getBuffer();
                int ps = plane.getPixelStride(), rs = plane.getRowStride();
                android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    rs / ps, img.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
                bmp.copyPixelsFromBuffer(buf); img.close();
                // Recorte centro limpio 75%: fuera HUD periférico
                int cw = bmp.getWidth() * 3 / 4, ch = bmp.getHeight() * 3 / 4;
                android.graphics.Bitmap crop = android.graphics.Bitmap.createBitmap(
                    bmp, (bmp.getWidth()-cw)/2, (bmp.getHeight()-ch)/2, cw, ch);
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                crop.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out);
                synchronized (projectionFrames) {
                    if (projectionFrames.size() >= 6) projectionFrames.remove(0);
                    projectionFrames.add(out.toByteArray());
                }
            } catch (Throwable ignored) {}
        }, "musse-grab").start();
    }
    private void stopProjectionGrab() { if (projectionGrab != null) ui.removeCallbacks(projectionGrab); }
    private void stopProjectionCapture() {
        stopProjectionGrab();
        // La proyección sigue viva para el siguiente clip; se libera al salir del todo en onDestroy
    }
    private void releaseProjection() {
        stopProjectionGrab();
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Throwable ignored) {}
        try { if (projectionReader != null) projectionReader.close(); } catch (Throwable ignored) {}
        try { if (mediaProjection != null) mediaProjection.stop(); } catch (Throwable ignored) {}
        virtualDisplay = null; projectionReader = null; mediaProjection = null; projectionMode = false;
        try { stopService(new Intent(this, ProjectionService.class)); } catch (Throwable ignored) {}
    }


    // ------------------------------------------------------------ V5 updates

    private boolean updateBusy = false;

    private String currentVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.1.1";
        }
    }

    private long currentVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return android.os.Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return 29;
        }
    }

    /**
     * Compare dotted versions; a release outranks its beta
     * (1.0 > 1.0-beta12). Legacy pre-rename tags 5.0-betaN are the
     * same builds as 1.0-betaN, so normalize them first; otherwise
     * an old v5.0-beta10 release would outrank every 1.0 build and
     * the beta channel would keep offering the old release.
     */
    static String normalizeVersion(String v) {
        String s = v.trim().replaceFirst("^[vV]", "");
        if (s.matches("5\\.0-beta\\d+")) return "1.0" + s.substring(3);
        return s;
    }

    static int compareVersions(String a, String b) {
        String[] pa = normalizeVersion(a).split("[-+]", 2);
        String[] pb = normalizeVersion(b).split("[-+]", 2);
        String[] na = pa[0].split("\\.");
        String[] nb = pb[0].split("\\.");
        int len = Math.max(na.length, nb.length);
        for (int i = 0; i < len; i++) {
            int x = i < na.length ? parseLeadingInt(na[i]) : 0;
            int y = i < nb.length ? parseLeadingInt(nb[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        String sa = pa.length > 1 ? pa[1].toLowerCase() : "";
        String sb = pb.length > 1 ? pb[1].toLowerCase() : "";
        if (sa.isEmpty() && !sb.isEmpty()) return 1;
        if (!sa.isEmpty() && sb.isEmpty()) return -1;
        String[] ta = sa.split("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)");
        String[] tb = sb.split("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)");
        int tlen = Math.max(ta.length, tb.length);
        for (int i = 0; i < tlen; i++) {
            String x = i < ta.length ? ta[i] : "";
            String y = i < tb.length ? tb[i] : "";
            int cmp = x.matches("\\d+") && y.matches("\\d+")
                    ? Integer.compare(Integer.parseInt(x), Integer.parseInt(y))
                    : x.compareTo(y);
            if (cmp != 0) return cmp;
        }
        return 0;
    }


    /**
     * 1.0.1 selection guard (only updater change from Beta 8; sheets,
     * download, verify and installer code are Beta 8's unchanged).
     * Marketing version alone misorders this release: 1.0.1
     * (versionCode 41, contains all 1.1 Beta 8 fixes) compares BELOW
     * 1.1-beta8 (versionCode 40), so without this the beta channel
     * on a 1.0.1 install would offer Beta 8 back -- a code downgrade
     * the verifier then rejects. Selection/offer therefore use
     * versionCode when known: a "versionCode: N" line in release
     * notes (include in future releases) or the legacy tag map.
     * Unknown-code releases fall back to version-name comparison.
     * Already-installed Beta 8 predates this and will not offer
     * 1.0.1 in-app; it installs manually once (code 41 > 40).
     */
    static long releaseVersionCode(JSONObject release) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("versionCode[:\\s]+(\\d+)")
                .matcher(release.optString("body", ""));
        if (m.find()) {
            try { return Long.parseLong(m.group(1)); } catch (Exception ignored) {}
        }
        String tag = normalizeVersion(release.optString("tag_name", "").trim());
        if (tag.equals("1.0")) return 32;
        if (tag.equals("1.0.1")) return 41;
        // Beta 9-14 are codes 42-47, not 32+N (1.0.1 took 41).
        if (tag.equals("1.1-beta9")) return 42;
        if (tag.equals("1.1-beta10")) return 43;
        if (tag.equals("1.1-beta11")) return 44;
        if (tag.equals("1.1-beta12")) return 45;
        if (tag.equals("1.1-beta13")) return 46;
        if (tag.equals("1.1-beta14")) return 47;
        if (tag.equals("1.1")) return 48;
        if (tag.equals("1.1.1-beta1")) return 49;
        if (tag.equals("1.1.1-beta2")) return 50;
        if (tag.equals("1.1.1")) return 51;
        if (tag.equals("1.2-beta1")) return 52;
        if (tag.equals("1.2-beta2")) return 53;
        if (tag.equals("1.2-beta3")) return 55;
        if (tag.equals("1.2-beta4")) return 56;
        if (tag.equals("1.2-beta6")) return 58;
        if (tag.equals("1.2-beta5")) return 57;
        java.util.regex.Matcher b = java.util.regex.Pattern
                .compile("1\\.1-beta(\\d+)").matcher(tag);
        if (b.matches()) return 32 + Long.parseLong(b.group(1));
        return -1;
    }

    static int compareReleases(JSONObject a, JSONObject b) {
        long ca = releaseVersionCode(a), cb = releaseVersionCode(b);
        if (ca >= 0 && cb >= 0 && ca != cb) return Long.compare(ca, cb);
        if (ca >= 0 && cb < 0) return 1;
        if (ca < 0 && cb >= 0) return -1;
        return compareVersions(a.optString("tag_name", "").trim(),
                b.optString("tag_name", "").trim());
    }

    private static int parseLeadingInt(String text) {
        String digits = text.replaceFirst("^(\\d+).*$", "$1");
        try { return Integer.parseInt(digits); } catch (Exception e) { return 0; }
    }

    /**
     * Beta channel preference. Hardcoded default OFF for every build,
     * including beta builds: users opt in themselves via the Settings
     * toggle (not shown in onboarding). An explicit existing choice is
     * preserved on upgrade.
     */
    private boolean betaChannelEnabled() {
        return prefs.getBoolean("betaChannel", false);
    }

    private static JSONObject apkAssetOf(JSONObject release) {
        JSONArray assets = release.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "").toLowerCase();
            if (name.endsWith(".apk")) return asset;
        }
        return null;
    }


    /** Beta4: dedicated, always-visible update status sheet. */
    private void showUpdateSheet(String title, String message,
            String primaryLabel, Runnable primaryAction) {
        LinearLayout body = glassBody();
        body.addView(glassText(message, 16, FG, false));
        showGlassSheet(title, null, body,
                primaryLabel == null ? "Close" : primaryLabel, primaryAction,
                primaryLabel == null ? null : "Later", null, true);
        Toast.makeText(this, title, Toast.LENGTH_SHORT).show();
    }

    private boolean canInstallUpdates() {
        return android.os.Build.VERSION.SDK_INT < 26
                || getPackageManager().canRequestPackageInstalls();
    }

    private void promptInstallPermission() {
        showUpdateSheet("Allow installs first",
                "Android needs Muse Quest allowed to install updates before "
                        + "the installer can open.\n\nTap Open settings, turn on "
                        + "\u201cAllow from this source\u201d for Muse Quest, come back, "
                        + "then tap Check for updates again.",
                "Open settings", () -> {
                    try {
                        startActivity(new Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        Toast.makeText(this,
                                "Couldn't open install settings: " + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    // 1.2 Beta4 scheduled update checks: midnight + noon local.
    // A plain Handler on the main looper -- no alarm permission, no
    // wakeups of a dead process. If the process/panel was gone at
    // the boundary, onResume catches up (last check older than the
    // most recent boundary). Quiet: only an available update
    // surfaces, same sheet as the launch check.
    private boolean launchUpdateCheckDone = false;
    private final Runnable scheduledUpdateCheck = () -> {
        if (isFinishing()) return;
        if (callActive || callStarting) {
            // Don't drop an update sheet over a live call; retry
            // shortly, still inside this boundary's window.
            ui.postDelayed(this.scheduledUpdateCheck, 5 * 60 * 1000L);
            return;
        }
        if (prefs.getBoolean("onboardingDone", false))
            checkForUpdates(true);
        scheduleUpdateCheck();
    };
    private void scheduleUpdateCheck() {
        // Beta6 fix: this used to also removeCallbacks(
        // clockBatteryTick) and (callTimerTickRunnable) -- stray
        // copy-paste. onResume calls this, so returning to the
        // panel mid-call killed the timer tick while
        // callTimerArmed stayed true and refreshCallTimer never
        // re-armed: timer stuck (seen at 39 s), call fine.
        ui.removeCallbacks(scheduledUpdateCheck);
        long delay = nextUpdateBoundaryMs() - System.currentTimeMillis();
        ui.postDelayed(scheduledUpdateCheck, Math.max(1000L, delay));
    }
    /** Next local 00:00 or 12:00 strictly after now. */
    private long nextUpdateBoundaryMs() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        int h = c.get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 12) c.set(java.util.Calendar.HOUR_OF_DAY, 12);
        else {
            c.set(java.util.Calendar.HOUR_OF_DAY, 0);
            c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }
    /** Most recent local 00:00/12:00 at or before now. */
    private long lastUpdateBoundaryMs() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        c.set(java.util.Calendar.HOUR_OF_DAY,
                c.get(java.util.Calendar.HOUR_OF_DAY) < 12 ? 0 : 12);
        return c.getTimeInMillis();
    }
    private void maybeCatchUpUpdateCheck() {
        if (!launchUpdateCheckDone || isFinishing()
                || callActive || callStarting
                || !prefs.getBoolean("onboardingDone", false)) return;
        long last = prefs.getLong("lastUpdateCheckAt", 0L);
        if (last < lastUpdateBoundaryMs()) checkForUpdates(true);
    }

    private void checkForUpdates() { checkForUpdates(false); }

    /** Beta9 quiet=true: launch check. Only an available update
     *  speaks up; everything else (up to date, private-repo 404,
     *  offline) is silent. No auto download/install either way. */
    private void checkForUpdates(boolean quiet) {
        if (updateBusy) {
            if (!quiet) showUpdateSheet("Checking for updates", "Already checking GitHub Releases\u2026", null, null);
            return;
        }
        prefs.edit().putLong("lastUpdateCheckAt",
                System.currentTimeMillis()).apply();
        final boolean betaChannel = betaChannelEnabled();
        final String channel = betaChannel ? "Beta" : "Stable";
        updateBusy = true;
        // Beta4 fix (Mickey: "tapping update does nothing"): manual
        // feedback used to go through showBubble(), which writes to
        // the caption pill -- hidden in expanded view unless
        // "Captions in chat view" is on, and suppressed entirely
        // when captions are off. So the tap closed Settings and
        // showed literally nothing. Manual checks now use a real
        // glass sheet for every outcome.
        if (!quiet) showUpdateSheet("Checking for updates",
                "Checking GitHub Releases (" + channel + " channel)\u2026\n\nInstalled: "
                        + currentVersionName() + " (" + currentVersionCode() + ")",
                null, null);
        new Thread(() -> {
            try {
                JSONObject release;
                if (betaChannel) {
                    // Releases list includes prereleases; pick the
                    // newest applicable one (highest version tag with
                    // an APK asset, newest publish date breaks ties).
                    JSONArray releases = fetchJsonArray(UPDATE_API_LIST);
                    release = null;
                    for (int i = 0; i < releases.length(); i++) {
                        JSONObject candidate = releases.optJSONObject(i);
                        if (candidate == null
                                || candidate.optBoolean("draft", false)) {
                            continue;
                        }
                        String tag = candidate.optString("tag_name", "").trim();
                        if (tag.isEmpty() || apkAssetOf(candidate) == null) {
                            continue;
                        }
                        if (release == null) {
                            release = candidate;
                            continue;
                        }
                        int cmp = compareReleases(candidate, release);
                        if (cmp > 0 || (cmp == 0 && candidate
                                .optString("published_at", "")
                                .compareTo(release.optString(
                                        "published_at", "")) > 0)) {
                            release = candidate;
                        }
                    }
                } else {
                    // /releases/latest is stable-only by GitHub's
                    // definition (excludes prereleases and drafts).
                    release = fetchJson(UPDATE_API_LATEST);
                }
                if (release == null) {
                    ui.post(() -> {
                        updateBusy = false;
                        if (!quiet) showUpdateSheet("No update found",
                                "No installable " + channel + " release was found on GitHub yet.",
                                null, null);
                    });
                    return;
                }
                String tag = release.optString("tag_name", "").trim();
                String notes = release.optString("body", "").trim();
                boolean prerelease = release.optBoolean("prerelease", false);
                JSONObject apkAsset = apkAssetOf(release);
                if (tag.isEmpty() || apkAsset == null) {
                    ui.post(() -> {
                        updateBusy = false;
                        if (!quiet) showUpdateSheet("No update found",
                                "The newest " + channel + " release has no installable APK asset yet.",
                                null, null);
                    });
                    return;
                }
                String current = currentVersionName();
                long releaseCode = releaseVersionCode(release);
                boolean newer = releaseCode >= 0
                        ? releaseCode > currentVersionCode()
                        : compareVersions(tag, current) > 0;
                if (!newer) {
                    ui.post(() -> {
                        updateBusy = false;
                        if (!quiet) showUpdateSheet("You're up to date",
                                "Installed: " + current + "\nNewest on the " + channel
                                        + " channel: " + tag
                                        + (betaChannel && !prerelease
                                                ? "\n\nNo beta prerelease is published right now; "
                                                        + "the newest release is the stable one above."
                                                : "")
                                        + "\n\nNothing to download.",
                                null, null);
                    });
                    return;
                }
                final JSONObject chosen = apkAsset;
                ui.post(() -> {
                    updateBusy = false;
                    String shortNotes = notes.length() > 700
                            ? notes.substring(0, 700) + "\u2026" : notes;
                    LinearLayout body = glassBody();
                    body.addView(glassText("Installed: " + current
                            + "\nChannel: " + channel
                            + (prerelease ? " (prerelease)" : "")
                            + "\n\n"
                            + (shortNotes.isEmpty()
                                    ? "A newer Muse Quest build is on GitHub Releases."
                                    : shortNotes)
                            + "\n\nDownload happens only if you tap Update. "
                            + "Android will still ask you to confirm installation.",
                            16, FG, false));
                    showGlassSheet("Update available: " + tag, null, body,
                            "Update", () -> downloadUpdate(chosen),
                            "Later", null, true);
                });
            } catch (java.io.FileNotFoundException e) {
                ui.post(() -> {
                    updateBusy = false;
                    if (!quiet) showUpdateSheet("Update check failed",
                            "GitHub returned 404 for " + UPDATE_OWNER + "/" + UPDATE_REPO
                                    + " releases. The update channel may not be live yet.",
                            null, null);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    updateBusy = false;
                    if (!quiet) showUpdateSheet("Update check failed",
                            "Couldn't reach GitHub Releases. Check Wi-Fi and try again."
                                    + "\n\nDetail: " + e.getClass().getSimpleName()
                                    + (e.getMessage() == null ? "" : ": " + e.getMessage()),
                            null, null);
                });
            }
        }, "mq-update-check").start();
    }

    private String fetchJsonText(String url) throws Exception {
        java.net.HttpURLConnection conn =
                (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "Muse-Quest");
        int code = conn.getResponseCode();
        if (code == 404) throw new java.io.FileNotFoundException(url);
        if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code);
        try (java.io.InputStream in = conn.getInputStream();
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private JSONObject fetchJson(String url) throws Exception {
        return new JSONObject(fetchJsonText(url));
    }

    private JSONArray fetchJsonArray(String url) throws Exception {
        return new JSONArray(fetchJsonText(url));
    }

    private void downloadUpdate(JSONObject asset) {
        if (updateBusy) return;
        if (!canInstallUpdates()) { promptInstallPermission(); return; }
        updateBusy = true;
        String url = asset.optString("browser_download_url", "");
        long expectedSize = asset.optLong("size", -1);
        String digest = asset.optString("digest", "").trim().toLowerCase();
        if (digest.startsWith("sha256:")) digest = digest.substring(7);
        final String expectedDigest = digest;
        showUpdateSheet("Downloading update", "Downloading the verified release APK from GitHub\u2026", null, null);
        new Thread(() -> {
            try {
                java.io.File dir = new java.io.File(getCacheDir(), "updates");
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                java.io.File apk = new java.io.File(dir, "mq-update.apk");
                java.net.HttpURLConnection conn =
                        (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", "Muse-Quest");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code);
                try (java.io.InputStream in = conn.getInputStream();
                     java.io.FileOutputStream out = new java.io.FileOutputStream(apk)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                } finally {
                    conn.disconnect();
                }
                String problem = verifyUpdateApk(apk, expectedSize, expectedDigest);
                if (problem != null) {
                    //noinspection ResultOfMethodCallIgnored
                    apk.delete();
                    ui.post(() -> {
                        updateBusy = false;
                        showUpdateSheet("Update rejected", problem
                                + "\n\nNothing was installed.", null, null);
                    });
                    return;
                }
                ui.post(() -> {
                    updateBusy = false;
                    if (!canInstallUpdates()) { promptInstallPermission(); return; }
                    showUpdateSheet("Update verified",
                            "Android will ask you to confirm installation.", null, null);
                    installUpdateApk(apk);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    updateBusy = false;
                    showUpdateSheet("Download failed",
                            "Nothing was installed.\n\nDetail: "
                                    + e.getClass().getSimpleName()
                                    + (e.getMessage() == null ? "" : ": " + e.getMessage()),
                            null, null);
                });
            }
        }, "mq-update-download").start();
    }

    /** Verify size/hash when provided, package, newer version, same signer. */
    private String verifyUpdateApk(java.io.File apk, long expectedSize,
                                   String expectedDigest) {
        try {
            if (expectedSize > 0 && apk.length() != expectedSize)
                return "downloaded size does not match the release.";
            if (expectedDigest != null && expectedDigest.matches("[0-9a-f]{64}")) {
                String actual = sha256Hex(apk);
                if (!actual.equals(expectedDigest))
                    return "SHA-256 does not match the release digest.";
            }
            PackageManager pm = getPackageManager();
            int flags = android.os.Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES
                    : PackageManager.GET_SIGNATURES;
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (archive == null) return "downloaded file is not a readable APK.";
            if (!getPackageName().equals(archive.packageName))
                return "package name does not match Muse Quest.";
            long archiveCode = android.os.Build.VERSION.SDK_INT >= 28
                    ? archive.getLongVersionCode() : archive.versionCode;
            if (archiveCode <= currentVersionCode())
                return "release APK is not newer than the installed build.";
            PackageInfo installed = pm.getPackageInfo(getPackageName(), flags);
            java.util.Set<String> installedCerts = certDigests(installed);
            java.util.Set<String> archiveCerts = certDigests(archive);
            if (installedCerts.isEmpty() || !installedCerts.equals(archiveCerts))
                return "signing certificate does not match the installed Muse Quest. "
                        + "Updates must use the same signing key.";
            return null;
        } catch (Exception e) {
            return "verification failed (" + e.getClass().getSimpleName() + ").";
        }
    }

    private java.util.Set<String> certDigests(PackageInfo info) throws Exception {
        java.util.Set<String> out = new java.util.HashSet<>();
        Signature[] signatures;
        if (android.os.Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
            signatures = info.signingInfo.getApkContentsSigners();
        } else {
            signatures = info.signatures;
        }
        if (signatures == null) return out;
        for (Signature sig : signatures) {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray());
            out.add(hex(hash));
        }
        return out;
    }

    private String sha256Hex(java.io.File file) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (java.io.InputStream in = new java.io.FileInputStream(file)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return hex(md.digest());
    }

    private String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /** Hand the verified APK to PackageInstaller; user confirms there. */
    private void installUpdateApk(java.io.File apk) {
        // Beta7 fix (Mickey Beta4->Beta5 test): "Installer didn't open /
        // SecurityException: Files still open". Beta2-6 called
        // session.commit() INSIDE the try-with-resources that owned the
        // openWrite() stream, so the stream was still open at commit --
        // Android throws SecurityException("Files still open") for that
        // (Session.commit contract: all openWrite streams must be
        // closed first). The download/verify/permission gate were fine;
        // no FileProvider is involved in this path at all.
        // Now: write + fsync in an inner try (stream closed on exit),
        // then commit. Staging also moves off the UI thread (45 MB copy).
        new Thread(() -> {
            PackageInstaller installer = getPackageManager().getPackageInstaller();
            int sessionId = -1;
            boolean committed = false;
            try {
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(getPackageName());
                params.setSize(apk.length());
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    // Explicit: user confirmation required (never silent).
                    params.setRequireUserAction(
                            PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                }
                sessionId = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                    try (java.io.InputStream in = new java.io.FileInputStream(apk);
                         java.io.OutputStream out = session.openWrite(
                                 "mq-update.apk", 0, apk.length())) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        session.fsync(out);
                    } // openWrite stream CLOSED here, before commit
                    Intent status = new Intent(this, UpdateInstallReceiver.class);
                    int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
                    if (android.os.Build.VERSION.SDK_INT >= 31)
                        flags |= android.app.PendingIntent.FLAG_MUTABLE;
                    android.app.PendingIntent pending = android.app.PendingIntent.getBroadcast(
                            this, sessionId, status, flags);
                    session.commit(pending.getIntentSender());
                    committed = true;
                }
            } catch (Throwable e) {
                if (!committed && sessionId >= 0) {
                    try { installer.abandonSession(sessionId); } catch (Throwable ignored) {}
                }
                ui.post(() -> showUpdateSheet("Installer didn't open",
                        "The verified update was not installed.\n\nDetail: "
                                + e.getClass().getSimpleName()
                                + (e.getMessage() == null ? "" : ": " + e.getMessage()),
                        null, null));
            }
        }, "mq-update-install").start();
    }

    private void openInBrowser() {
        String url = web.getUrl();
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            url = HOME;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Browser not found", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        boolean granted = results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED;
        if (code == REQ_AUDIO_WEB && pendingAudio != null) {
            if (granted) {
                pendingAudio.grant(pendingAudio.getResources());
                callStarting = false;
                callActive = true;
                startHangupWatch(); startCallStatePoll();
            } else {
                pendingAudio.deny();
                callStarting = false;
                restoreWake();
            }
            updateMicStatus();
            pendingAudio = null;
        } else if (code == REQ_CAMERA) {
            boolean any = false;
            for (int r : results) if (r == PackageManager.PERMISSION_GRANTED) any = true;
            if (any) {
                captureAndAsk();
            } else if (camPermStage == 0) {
                camPermStage = 1;
                showBubble("That one didn't work. Trying the standard camera permission…", 6000);
                requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            } else {
                pendingCamera = true;
                if (btnCamSettings != null) { btnCamSettings.setVisibility(View.VISIBLE); btnCamSettings.bringToFront(); }
                if (btnProjection != null) { btnProjection.setVisibility(View.VISIBLE); btnProjection.bringToFront(); }
                showBubble("No official permission: tap \"Open settings\" or plan B \"Share screen\" (MediaProjection) "
                        + "and grant Camera / Headset cameras. Path: Settings → Privacy "
                        + "and security → App permissions → Headset cameras → Muse Quest. "
                        + "SideQuest can't grant this permission.", 16000);
            }
        } else if (code == REQ_AUDIO_VOICE) {
            if (granted) {
                int mode = prefs.getInt("voiceMode", VoiceEngine.MODE_WAKE);
                if (mode == VoiceEngine.MODE_WAKE) WakeService.start(this);
                // Never start phrase listening mid-call; restoreWake()
                // after hangup picks it up from the saved preference.
                voice.setMode(callActive || callStarting
                        ? VoiceEngine.MODE_OFF : mode);
            } else {
                prefs.edit().putInt("voiceMode", VoiceEngine.MODE_OFF).apply();
                Toast.makeText(this, "Without mic permission I can't hear you",
                        Toast.LENGTH_LONG).show();
            }
            refreshVoiceButtons();
            updateMicStatus();
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == REQ_PROJECTION) {
            if (result == RESULT_OK && data != null) startProjection(result, data);
            else showBubble("Without screen sharing there's no camera plan B.", 7000);
        } else if (code == REQ_SCREENSHOT) {
            try {
                if (result == RESULT_OK && data != null)
                    captureScreenshotFrame(result, data);
                else finishScreenshot(
                        "Screenshot cancelled \u2014 nothing was shared.");
            } catch (Throwable t) {
                finishScreenshot("Screenshot failed: " + errText(t));
            }
        } else if (code == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(
                    WebChromeClient.FileChooserParams.parseResult(result, data));
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (tourShowing()) {
            endTour(false);
        } else if (glassSheetShowing()) {
            if (glassCancelable) closeGlassSheet();
        } else if (cameraMode) {
            exitCameraMode();
        } else if (errorBox.getVisibility() == View.VISIBLE) {
            hideError();
        } else if (web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(WakeService.EXTRA_WAKE, false)) {
            handleWakeLaunch(intent);
        }
    }

    /** Background service heard the wake phrase and brought us forward. */
    private void handleWakeLaunch(Intent intent) {
        boolean camera = intent.getBooleanExtra(WakeService.EXTRA_CAMERA, false);
        intent.removeExtra(WakeService.EXTRA_WAKE);
        intent.removeExtra(WakeService.EXTRA_CAMERA);
        if (!WakeService.backgroundListeningEnabled(this)) {
            // Wake hit in flight when toggled off: ignore it.
            WakeService.stop(this);
            return;
        }
        WakeService.command(this, WakeService.ACTION_FOREGROUND);
        ui.postDelayed(() -> {
            if (camera) onCameraPhrase();
            // 1.2 Beta1: "Wake phrase opens" -- Panel only (default)
            // just brings the panel up; Straight into call also calls.
            else if (wakeOpensCall()) onWake();
            else {
                fairy.flash();
                showBubble("Heard you! Tap Call when you're ready.", 5000);
                if (prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE && !callActive
                        && !callStarting) {
                    voice.setPaused(false);
                    voice.setMode(VoiceEngine.MODE_WAKE);
                }
                updateMicStatus();
            }
        }, 600);
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        // Beta6: no timer ticks while panel hidden; onResume's
        // updateMicStatus -> refreshCallTimer re-arms one chain.
        ui.removeCallbacks(callTimerTickRunnable);
        callTimerArmed = false;
        if (cameraMode && clipRecorder != null) clipRecorder.discard();
        CookieManager.getInstance().flush();
        cancelCountdown();
        if (!callActive && !callStarting) {
            voice.setPaused(true);
            // v4: hand wake listening to the background service.
            if (!dictating && !cameraMode
                    && prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                            == VoiceEngine.MODE_WAKE
                    && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                            == PackageManager.PERMISSION_GRANTED) {
                if (WakeService.backgroundListeningEnabled(this)) {
                    WakeService.command(this, WakeService.ACTION_BACKGROUND);
                } else {
                    // Toggle off: no background listening, no stray
                    // service. Beta8: stopService only (no FGS flash).
                    WakeService.stop(this);
                }
            }
            web.onPause();
        }
        // In a call: do NOT web.onPause() (it pauses WebView timers/JS
        // and can drop the WebRTC call when the panel is minimized),
        // and do NOT start background wake listening (mic is the call's).
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        web.onResume();
        // Panel foreground again: background listener yields the mic.
        // Beta8: if background listening is off, kill any stray
        // service instead of poking it via FGS.
        if (WakeService.backgroundListeningEnabled(this)) {
            WakeService.command(this, WakeService.ACTION_FOREGROUND);
        } else {
            WakeService.stop(this);
        }
        flushHeldScreenshot();
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            nm.cancel(WakeService.NOTIF_ALERT);
        } catch (Throwable ignored) {}
        // If listening was stopped from the notification while we were
        // away, reflect that instead of silently resuming.
        if (prefs.getInt("voiceMode", VoiceEngine.MODE_OFF) == VoiceEngine.MODE_OFF
                && voice.getMode() == VoiceEngine.MODE_WAKE
                && !callActive && !dictating) {
            voice.setMode(VoiceEngine.MODE_OFF);
        }
        if (pendingCamera
                && (checkSelfPermission(PERM_HEADSET_CAMERA) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)) {
            if (btnCamSettings != null) btnCamSettings.setVisibility(View.GONE);
            captureAndAsk();
        }
        if (pendingAudio == null && !callActive) voice.setPaused(false);
        // Beta10 (Mickey): reopening the app did not turn wake
        // back on until a button tap + view switch. If wake is
        // the saved mode, actually re-arm the panel engine here
        // (hang-up-while-minimized leaves it OFF/paused).
        if (!callActive && !callStarting && !dictating && !cameraMode
                && prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
            voice.setPaused(false);
            if (voice.getMode() != VoiceEngine.MODE_WAKE) {
                voice.setMode(VoiceEngine.MODE_WAKE);
            }
            if (WakeService.backgroundListeningEnabled(this)) {
                WakeService.start(this);
                WakeService.command(this, WakeService.ACTION_FOREGROUND);
            }
        }
        refreshVoiceButtons();
        updateMicStatus();
        // 1.2 Beta4: missed midnight/noon while away -> catch up;
        // re-arm in case the clock/timezone moved.
        maybeCatchUpUpdateCheck();
        scheduleUpdateCheck();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(scheduledUpdateCheck);
        cleanupSignInBanner();
        if (clipRecorder != null) clipRecorder.discard();
        releaseProjection();
        cancelCountdown();
        voice.shutdown();
        if (web != null) {
            ViewGroup parent = (ViewGroup) web.getParent();
            if (parent != null) parent.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}
