package io.github.mickeygz1313.musequest;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
    private static final String PERM_HEADSET_CAMERA = "horizonos.permission.HEADSET_CAMERA";

    // V5 beta3 design system (dark liquid
    // glass, with edits): plain dark black background -- no AI backdrop,
    // no avatar photo -- with polished translucent glass panels, soft
    // top highlights, bright rims and rounded controls floating over
    // the black. Caption pill stays near-opaque light glass for
    // contrast; primary Call/Hang up stays large and saturated.
    private static final int BG = Color.BLACK;
    private static final int BG_PANEL = Color.BLACK;
    // Beta9 accent picker: surfaces/stroke are set from the saved
    // accent in onCreate before any UI is built; background stays
    // plain black. Default blue = beta3-8 palette.
    private static int SURFACE = Color.argb(150, 0x16, 0x24, 0x38);
    private static int SURFACE_2 = Color.argb(175, 0x22, 0x34, 0x4E);
    private static int STROKE = Color.argb(115, 0xB9, 0xD6, 0xFF);
    private static int ACCENT_DARK = Color.rgb(0x0F, 0x76, 0x6E);
    private static final String[] ACCENT_NAMES =
            {"Blue", "Purple", "Green", "Orange", "Pink"};
    private static final int GREEN = Color.rgb(0x22, 0xC5, 0x8D);
    private static final int BAR = Color.argb(205, 0x13, 0x20, 0x30);
    private static final int RED = Color.rgb(0xE5, 0x48, 0x4D);
    private static final int PINK = Color.rgb(0x7D, 0xD3, 0xFC);
    private static final int FG = Color.rgb(0xF8, 0xFA, 0xFC);
    private static final int MUTED = Color.rgb(0xA8, 0xB3, 0xC2);

    private WebView web;
    private ProgressBar progress;
    private LinearLayout errorBox;
    private FrameLayout fairyLayer;
    private LinearLayout panelLayer;
    private Button micCycle;
    private Runnable bubbleHide;
    private Runnable replyPoll;
    private String replyBaseline = "";
    private AvatarView fairy;
    private Button btnHangup, btnMode3d, btnSubs, btnCamera, btnCamSettings, btnProjection;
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
    private int subsMode = 0; // 0 casual (efímero), 1 permanente, 2 apagado
    private TextView micStatus;
    private TextView transcript;
    private Button fairyToggle;
    private Button btnOff, btnWake, btnOpen;
    private Button btnSubsPanel;
    private TextView panelCaption; // expanded-view caption dock (V5)
    private TextView compactCaption; // compact popup caption pill (V5)
    private TextView compactCaptionSpeaker;
    private TextView panelCaptionSpeaker;
    private LinearLayout compactCaptionCard;
    private LinearLayout panelCaptionCard;
    // Beta7: expanded chat-view caption dock, off by default.
    private boolean captionsInChatView = false;
    // Beta9 caption history (session only; clears on restart).
    private final java.util.List<String> captionHistory =
            new java.util.ArrayList<>();
    // Beta9 quick prompts (editable in Settings).
    private final java.util.List<Button> quickPromptButtons =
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
    private String lastCaptionSpeaker = "MUSE";
    private String lastCaptionText = "Captions will appear here.";
    private long lastAssistantCaptionAt = 0;
    private boolean thinking = false;
    private Button btnDictate;
    private boolean callActive = false;
    private boolean callStarting = false;
    private boolean dictating = false;
    private Runnable callPoll;
    private Button btnCopy, btnInsert, btnCancelSend;
    private CheckBox autoSendBox;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingAudio;
    private VoiceEngine voice;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String pendingText = "";
    private boolean fairyMode = true; // true = hada minimalista (arranque)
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
        applyAccentPalette(prefs.getString("accent", "Blue"));
        fairyMode = true; // arranque siempre en hada minimalista, sin ventana de chat
        voice = new VoiceEngine(this, this);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(glassBackdrop());
        panelLayer = new LinearLayout(this);
        panelLayer.setOrientation(LinearLayout.VERTICAL);
        panelLayer.setBackground(glassBackdrop());

        // --- V5 expanded header: identity + live state + navigation ---
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(rounded(BAR, 0, 0));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(10), dp(12), dp(10));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Muse Quest");
        title.setTextColor(FG);
        title.setTextSize(24);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleBox.addView(title);
        TextView beta = new TextView(this);
        beta.setText("Muse Quest V5 beta10");
        beta.setTextColor(MUTED);
        beta.setTextSize(13);
        titleBox.addView(beta);
        bar.addView(titleBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout statusPill = new LinearLayout(this);
        panelStatusPill = statusPill;
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dp(12), dp(8), dp(12), dp(8));
        statusPill.setBackground(rounded(SURFACE_2, 26, STROKE));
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
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        pillLp.rightMargin = dp(8);
        bar.addView(statusPill, pillLp);

        // Small Wake glass button up top.
        btnWake = modeButton("Wake: Off", v -> cycleVoiceMode());
        btnWake.setContentDescription("Toggle listening for Hey, " + museName());
        btnWake.setTextSize(14);
        LinearLayout.LayoutParams wakeLp =
                new LinearLayout.LayoutParams(dp(108), dp(48));
        wakeLp.rightMargin = dp(8);
        bar.addView(btnWake, wakeLp);

        // Beta9: small Mute glass button up top (header).
        btnMute = modeButton("Mute", v -> toggleMute());
        btnMute.setContentDescription("Mute microphone in call");
        btnMute.setTextSize(14);
        LinearLayout.LayoutParams muteLp =
                new LinearLayout.LayoutParams(dp(88), dp(48));
        muteLp.rightMargin = dp(8);
        bar.addView(btnMute, muteLp);

        fairyToggle = barButton("Compact", "Back to compact Muse Quest popup",
                v -> setFairyMode(true));
        fairyToggle.setTextSize(15);
        fairyToggle.setLayoutParams(new LinearLayout.LayoutParams(dp(96), dp(52)));
        bar.addView(fairyToggle);
        bar.addView(barButton("↻", "Reload muse.ai", v -> {
            hideError();
            if (web.getUrl() == null) web.loadUrl(HOME); else web.reload();
        }));
        panelLayer.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.getProgressDrawable().setTint(GREEN);
        panelLayer.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));

        // Controles completos de micro: solo en el panel expandido
        panelLayer.addView(buildMicControls(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- Ventana de conversación (web) + error ---
        FrameLayout frame = new FrameLayout(this);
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
        panelCaptionCard = buildCaptionCard(false);
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dockLp.setMargins(dp(14), dp(10), dp(14), dp(14));
        panelLayer.addView(panelCaptionCard, dockLp);
        root.addView(panelLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fairyLayer = buildFairyLayer();
        root.addView(fairyLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        setupWebView();
        applyFairyMode();
        applyResponsiveLayout();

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
        subsMode = prefs.getInt("subsMode", 1) == 2 ? 2 : 1; // V5: captions on/off
        // Beta7: chat-view caption dock defaults OFF; compact pill unaffected.
        captionsInChatView = prefs.getBoolean("captionsInChatView", false);
        fairy.setMode3d(true);
        refreshHorizonButtons();
        refreshCaptionCards();
        if (subsMode == 1) showCaption(speakerLabel(), "Captions on. Web speech will appear here.", true);
        else showCaption(speakerLabel(), "Captions off. Tap CC to turn them on.", true);
        startCaptionPoll();
        // Beta9: quiet update check on launch. Only an available
        // update speaks up (dialog); up-to-date, private-repo 404 and
        // network failures are silent. Nothing auto-downloads.
        ui.postDelayed(() -> {
            if (!isFinishing()) checkForUpdates(true);
        }, 4000);
        // Beta8: first launch (including upgrade from beta7, where the
        // name was never set) asks for the Muse's name once.
        if (!MuseName.isSet(this)) {
            ui.postDelayed(() -> {
                if (!isFinishing()) showMuseNameDialog(true);
            }, 600);
        }
    }

    // ------------------------------------------------------------ zona hada

    /** V5 expanded controls, grouped by job: talk, see, captions. */
    private LinearLayout buildMicControls() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackground(rounded(BAR, 0, 0));
        wrap.setPadding(dp(12), dp(8), dp(12), dp(10));

        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.setGravity(Gravity.CENTER);
        btnOpen = modeButton("Call", v -> toggleCall());
        btnOpen.setContentDescription("Call or hang up the voice call");
        Button dictate = modeButton("Dictate", v -> toggleDictation());
        dictate.setContentDescription("Dictate a text message");
        Button camera = modeButton("Camera", v -> captureAndAsk());
        camera.setContentDescription("Ask about what the Quest cameras see");
        LinearLayout.LayoutParams callLp =
                new LinearLayout.LayoutParams(0, dp(60), 1.45f);
        callLp.setMargins(dp(4), 0, dp(4), 0);
        modes.addView(btnOpen, callLp);
        addWeighted(modes, dictate); addWeighted(modes, camera);
        wrap.addView(modes);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(dp(4), dp(6), dp(4), 0);
        btnSubsPanel = modeButton("CC On", v -> cycleSubs());
        btnSubsPanel.setContentDescription("Toggle captions pulled from the web app");
        row2.addView(btnSubsPanel, new LinearLayout.LayoutParams(dp(112), dp(52)));
        autoSendBox = new CheckBox(this);
        autoSendBox.setText("Auto-send dictation after 2 seconds");
        autoSendBox.setTextColor(FG);
        autoSendBox.setTextSize(15);
        autoSendBox.setChecked(prefs.getBoolean("autoSend", true));
        autoSendBox.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean("autoSend", checked).apply());
        row2.addView(autoSendBox, new LinearLayout.LayoutParams(0, dp(52), 1f));
        Button updates = modeButton("Settings", v -> showSettingsMenu());
        updates.setContentDescription("Open settings, including Check for updates");
        row2.addView(updates, new LinearLayout.LayoutParams(dp(104), dp(52)));
        Button browser = modeButton("Browser", v -> openInBrowser());
        browser.setContentDescription("Open muse.ai in the Quest browser");
        row2.addView(browser, new LinearLayout.LayoutParams(dp(104), dp(52)));
        wrap.addView(row2);
        wrap.addView(buildQuickPromptRow());
        return wrap;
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
        refreshQuickPrompts();
        return row;
    }

    private String quickPrompt(int idx) {
        String v = prefs.getString("quickPrompt" + idx, null);
        return v == null ? QUICK_DEFAULTS[idx] : v;
    }

    private void refreshQuickPrompts() {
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

    /** Tap = send into muse.ai chat. During a call the web call
     *  owns the composer/mic, so quick prompts refuse with a bubble
     *  instead of typing into the call UI. If the composer cannot
     *  be found, insertPending's bubble says so and the text stays
     *  in pendingText for Insert/Copy. */
    private void sendQuickPrompt(int idx) {
        String text = quickPrompt(idx).trim();
        if (text.isEmpty()) return;
        if (callActive || callStarting) {
            showBubble("You're in a call \u2014 hang up to send a "
                    + "quick prompt.", 5000);
            return;
        }
        pendingText = text;
        insertPending(false, true);
    }

    private void showQuickPromptDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, dp(8));
        final EditText[] inputs = new EditText[3];
        for (int i = 0; i < 3; i++) {
            EditText e = new EditText(this);
            e.setHint(QUICK_DEFAULTS[i]);
            e.setSingleLine(true);
            e.setText(quickPrompt(i));
            e.setSelection(e.getText().length());
            inputs[i] = e;
            box.addView(e);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("Quick prompts")
                .setMessage("One tap sends the prompt into chat. "
                        + "Leave a slot blank to hide its button.")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> {
                    SharedPreferences.Editor ed = prefs.edit();
                    for (int i = 0; i < 3; i++) {
                        String v = inputs[i].getText().toString().trim();
                        if (v.length() > 120) v = v.substring(0, 120).trim();
                        ed.putString("quickPrompt" + i, v);
                    }
                    ed.apply();
                    refreshQuickPrompts();
                    showBubble("Quick prompts saved.", 3500);
                })
                .setNegativeButton("Cancel", null)
                .show();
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
        } else if ("Pink".equals(name)) {
            SURFACE = Color.argb(150, 0x38, 0x16, 0x2A);
            SURFACE_2 = Color.argb(175, 0x4E, 0x22, 0x3C);
            STROKE = Color.argb(115, 0xFB, 0xC0, 0xE0);
            ACCENT_DARK = Color.rgb(0xBE, 0x18, 0x5D);
        } else {
            SURFACE = Color.argb(150, 0x16, 0x24, 0x38);
            SURFACE_2 = Color.argb(175, 0x22, 0x34, 0x4E);
            STROKE = Color.argb(115, 0xB9, 0xD6, 0xFF);
            ACCENT_DARK = Color.rgb(0x0F, 0x76, 0x6E);
        }
    }

    private void showAccentDialog() {
        String current = prefs.getString("accent", "Blue");
        int checked = 0;
        for (int i = 0; i < ACCENT_NAMES.length; i++) {
            if (ACCENT_NAMES[i].equals(current)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Accent color")
                .setSingleChoiceItems(ACCENT_NAMES, checked, (d, which) -> {
                    prefs.edit().putString("accent",
                            ACCENT_NAMES[which]).apply();
                    d.dismiss();
                    recreate();
                })
                .setNegativeButton("Cancel", null)
                .show();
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

    /** Beta3: plain dark black background (no AI backdrop,
     *  not user-pickable). The glass panels provide all the depth. */
    private GradientDrawable glassBackdrop() {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.BLACK, Color.BLACK});
        return g;
    }

    /**
     * One caption component used as the compact popup pill and, in a
     * wider form, as the expanded dock. It is part of the layout (not an
     * overlay), so expanded captions cannot hide behind another layer
     * and the compact pill stays reserved instead of jumping around.
     */
    private LinearLayout buildCaptionCard(boolean compact) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(12), dp(18), dp(14));
        card.setBackground(rounded(Color.argb(246, 0xEE, 0xF4, 0xFA), 28,
                Color.argb(160, 0xFF, 0xFF, 0xFF)));
        card.setElevation(dp(10));
        TextView speaker = new TextView(this);
        speaker.setText(speakerLabel());
        speaker.setTextColor(ACCENT_DARK);
        speaker.setTextSize(12);
        speaker.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        speaker.setLetterSpacing(0.12f);
        card.addView(speaker);
        TextView text = new TextView(this);
        text.setText(lastCaptionText);
        text.setTextColor(Color.rgb(0x11, 0x18, 0x27));
        text.setTextSize(compact ? 19 : 20);
        text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        text.setLineSpacing(dp(2), 1.08f);
        text.setMaxLines(compact ? 4 : 3);
        text.setEllipsize(android.text.TextUtils.TruncateAt.START);
        text.setMinHeight(dp(compact ? 76 : 58));
        card.addView(text);
        // Beta9: tap pill/dock for caption history.
        card.setOnClickListener(v -> showCaptionHistory());
        card.setContentDescription("Captions. Tap for recent lines.");
        if (compact) {
            compactCaptionSpeaker = speaker;
            compactCaption = text;
            subtitle = text; // legacy camera/status paths stay in sync
        } else {
            panelCaptionSpeaker = speaker;
            panelCaption = text;
        }
        return card;
    }

    private void refreshCaptionCards() {
        boolean on = subsMode != 2;
        if (compactCaptionCard != null)
            compactCaptionCard.setVisibility(on ? View.VISIBLE : View.GONE);
        // Beta7: master Captions toggle still overrides both surfaces;
        // the expanded dock additionally needs its own toggle (default off),
        // so the full web chat gets the whole height by default.
        if (panelCaptionCard != null)
            panelCaptionCard.setVisibility(on && captionsInChatView
                    ? View.VISIBLE : View.GONE);
        if (compactCaption != null) compactCaption.setText(lastCaptionText);
        if (panelCaption != null) panelCaption.setText(lastCaptionText);
        if (compactCaptionSpeaker != null) compactCaptionSpeaker.setText(lastCaptionSpeaker);
        if (panelCaptionSpeaker != null) panelCaptionSpeaker.setText(lastCaptionSpeaker);
    }

    /** Show a caption in both compact and expanded surfaces. */
    private void showCaption(String speaker, String text, boolean force) {
        if (text == null || text.trim().isEmpty()) return;
        if (!force && subsMode == 2) return;
        lastCaptionSpeaker = speaker == null ? speakerLabel() : speaker;
        lastCaptionText = text.trim();
        // Beta9 history: real speech lines only (assistant/user),
        // not SYSTEM bubbles or the captions on/off notices.
        if (!"SYSTEM".equals(lastCaptionSpeaker)
                && !lastCaptionText.startsWith("Captions on.")
                && !lastCaptionText.startsWith("Captions off.")) {
            String line = lastCaptionSpeaker + ": " + lastCaptionText;
            if (captionHistory.isEmpty()
                    || !captionHistory.get(captionHistory.size() - 1)
                            .equals(line)) {
                captionHistory.add(line);
                while (captionHistory.size() > 12) {
                    captionHistory.remove(0);
                }
            }
        }
        refreshCaptionCards();
    }

    /** Beta9: last caption lines, newest last. Session-only. */
    private void showCaptionHistory() {
        String body = captionHistory.isEmpty()
                ? "No caption lines yet this session. Lines appear "
                        + "here as captions come in."
                : String.join("\n\n", captionHistory);
        TextView tv = new TextView(this);
        tv.setText(body);
        tv.setTextSize(16);
        int pad = dp(20);
        tv.setPadding(pad, dp(12), pad, dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("Recent captions")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .show();
    }

    /**
     * V5 compact popup. This is intentionally not the old floating-fairy
     * layout: header/status, presence card (no avatar photo), caption pill,
     * then two rows of large labelled controls. The caption pill is in
     * the layout, so the latest text pulled from muse.ai remains visible
     * whenever this compact panel is on screen.
     */
    private FrameLayout buildFairyLayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackground(glassBackdrop());

        compactContent = new LinearLayout(this);
        compactContent.setOrientation(LinearLayout.VERTICAL);
        compactContent.setPadding(dp(14), dp(12), dp(14), dp(14));
        layer.addView(compactContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header: who this is, what state it is in, captions toggle.
        LinearLayout header = new LinearLayout(this);
        topLeftBox = header;
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Muse Quest");
        title.setTextColor(FG);
        title.setTextSize(26);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleBox.addView(title);
        TextView beta = new TextView(this);
        beta.setText("Muse Quest V5 beta10");
        beta.setTextColor(MUTED);
        beta.setTextSize(13);
        titleBox.addView(beta);
        header.addView(titleBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout pill = new LinearLayout(this);
        compactStatusPill = pill;
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(11), dp(7), dp(11), dp(7));
        pill.setBackground(rounded(SURFACE_2, 26, STROKE));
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
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        pillLp.rightMargin = dp(8);
        header.addView(pill, pillLp);

        // Small Wake glass button up top,
        // next to CC; the dock below keeps the big Call target.
        btnCompactWake = modeButton("Wake: Off", v -> cycleVoiceMode());
        btnCompactWake.setContentDescription("Toggle listening for Hey, " + museName());
        btnCompactWake.setTextSize(14);
        LinearLayout.LayoutParams wakeLp =
                new LinearLayout.LayoutParams(dp(108), dp(48));
        wakeLp.rightMargin = dp(8);
        header.addView(btnCompactWake, wakeLp);

        btnSubs = horizonButton("CC On", v -> cycleSubs());
        btnSubs.setContentDescription("Toggle captions pulled from the web app");
        btnSubs.setTextSize(14);
        LinearLayout.LayoutParams ccLp =
                new LinearLayout.LayoutParams(dp(80), dp(48));
        ccLp.rightMargin = dp(8);
        header.addView(btnSubs, ccLp);

        // Beta9: small Mute glass button up top (compact).
        btnCompactMute = modeButton("Mute", v -> toggleMute());
        btnCompactMute.setContentDescription("Mute microphone in call");
        btnCompactMute.setTextSize(14);
        header.addView(btnCompactMute,
                new LinearLayout.LayoutParams(dp(80), dp(48)));
        compactContent.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Beta3 presence card: no avatar photo (other users can't
        // supply one). A polished glass card with a live status dot,
        // big state word and detail line. It is the only weighted
        // (flexible) region, so resizing portrait/landscape and
        // bigger/smaller grows/shrinks this card first and never
        // squeezes the caption pill or the button dock.
        LinearLayout stage = new LinearLayout(this);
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

        // The little popup's caption pill: latest speaker text pulled
        // from the live muse.ai WebView (or local Vosk for dictation).
        compactCaptionCard = buildCaptionCard(true);
        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capLp.bottomMargin = dp(12);
        compactContent.addView(compactCaptionCard, capLp);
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

        // Primary actions.
        LinearLayout dock = new LinearLayout(this);
        bottomBox = dock;
        dock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout primary = new LinearLayout(this);
        primary.setOrientation(LinearLayout.HORIZONTAL);
        btnCompactCall = modeButton("Call " + museName(), v -> toggleCall());
        btnCompactCall.setContentDescription("Start or end the voice call");
        btnDictate = modeButton("Dictate", v -> toggleDictation());
        btnDictate.setContentDescription("Dictate a text message");
        LinearLayout.LayoutParams callLp = new LinearLayout.LayoutParams(0, dp(64), 1.35f);
        callLp.setMargins(dp(4), dp(4), dp(4), dp(4));
        primary.addView(btnCompactCall, callLp);
        LinearLayout.LayoutParams dictLp = new LinearLayout.LayoutParams(0, dp(64), 1f);
        dictLp.setMargins(dp(4), dp(4), dp(4), dp(4));
        primary.addView(btnDictate, dictLp);
        dock.addView(primary);

        // Secondary actions.
        LinearLayout secondary = new LinearLayout(this);
        secondary.setOrientation(LinearLayout.HORIZONTAL);
        btnCamera = modeButton("Camera", v -> captureAndAsk());
        btnCamera.setContentDescription("Ask about what the Quest cameras see");
        btnCompactChat = modeButton("Chat", v -> setFairyMode(false));
        btnCompactChat.setContentDescription("Open the full muse.ai chat panel");
        addWeighted(secondary, btnCamera);
        addWeighted(secondary, btnCompactChat);
        dock.addView(secondary);
        Button update = modeButton("Settings", v -> showSettingsMenu());
        update.setContentDescription("Open settings, including Check for updates");
        LinearLayout.LayoutParams updateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        updateLp.setMargins(dp(4), dp(2), dp(4), 0);
        dock.addView(update, updateLp);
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
     * Beta3 responsive pass. Quest window resizing is preserved exactly
     * as beta1 (manifest layout min/default unchanged, resizeable
     * activity, same configChanges); this only adapts the glass UI
     * inside whatever size the panel is dragged to -- compact and
     * expanded, portrait or landscape, min/default/large. Narrow:
     * status pill collapses to its dot so Wake + CC stay up top.
     * Short/landscape: status detail and caption reserve shrink so
     * the presence card and big Call target keep room. Everything
     * else is weighted layout that already stretches.
     */
    private void applyResponsiveLayout() {
        android.content.res.Configuration cfg =
                getResources().getConfiguration();
        int w = cfg.screenWidthDp;
        int h = cfg.screenHeightDp;
        boolean narrow = w > 0 && w < 460;
        boolean shortH = h > 0 && h < 560;
        if (compactStatus != null)
            compactStatus.setVisibility(narrow ? View.GONE : View.VISIBLE);
        if (panelStatus != null)
            panelStatus.setVisibility(narrow ? View.GONE : View.VISIBLE);
        if (btnCompactWake != null) {
            ViewGroup.LayoutParams lp = btnCompactWake.getLayoutParams();
            if (lp != null) { lp.width = dp(narrow ? 96 : 108); btnCompactWake.setLayoutParams(lp); }
        }
        if (btnWake != null) {
            ViewGroup.LayoutParams lp = btnWake.getLayoutParams();
            if (lp != null) { lp.width = dp(narrow ? 96 : 108); btnWake.setLayoutParams(lp); }
        }
        if (btnSubs != null) {
            ViewGroup.LayoutParams lp = btnSubs.getLayoutParams();
            if (lp != null) { lp.width = dp(narrow ? 68 : 80); btnSubs.setLayoutParams(lp); }
        }
        if (btnCompactMute != null) {
            ViewGroup.LayoutParams lp = btnCompactMute.getLayoutParams();
            if (lp != null) { lp.width = dp(narrow ? 68 : 80); btnCompactMute.setLayoutParams(lp); }
        }
        if (btnMute != null) {
            ViewGroup.LayoutParams lp = btnMute.getLayoutParams();
            if (lp != null) { lp.width = dp(narrow ? 76 : 88); btnMute.setLayoutParams(lp); }
        }
        if (micStatus != null) micStatus.setMaxLines(shortH ? 2 : 3);
        if (presenceTitle != null) presenceTitle.setTextSize(shortH ? 26 : 34);
        if (presenceDot != null) presenceDot.setTextSize(shortH ? 15 : 20);
        if (compactCaption != null)
            compactCaption.setMinHeight(dp(shortH ? 48 : 76));
        if (panelCaption != null)
            panelCaption.setMinHeight(dp(shortH ? 40 : 58));
    }

    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyResponsiveLayout();
    }

    private void toggleMode3d() {
        boolean on = !fairy.isMode3d();
        fairy.setMode3d(on);
        prefs.edit().putBoolean("mode3d", on).apply();
        refreshHorizonButtons();
        showBubble(on ? "3D avatar on" : "2D avatar on", 3500);
    }

    /**
     * Beta3 settings menu: updates live here (asked for a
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
     * setup shows once. The name drives Call <name>, the caption
     * speaker label, status text, and the "Hey, <name>" wake phrase.
     */
    private void showMuseNameDialog(boolean firstRun) {
        final EditText input = new EditText(this);
        input.setHint("Muse");
        input.setSingleLine(true);
        input.setText(firstRun ? "" : museName());
        input.setSelection(input.getText().length());
        // Beta9: optional wake pronunciation, separate from spelling.
        final EditText pron = new EditText(this);
        pron.setHint("Wake pronunciation (optional, e.g. soods)");
        pron.setSingleLine(true);
        pron.setText(firstRun ? "" : MuseName.pronunciation(this));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, dp(8));
        box.addView(input);
        box.addView(pron);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("What's your Muse's name?")
                .setMessage("Type your Muse's name. It will be used on the "
                        + "Call button, captions, and the wake phrase "
                        + "\u201cHey, <name>\u201d. Leave it blank to just "
                        + "use \u201cMuse\u201d. Heads up: the offline voice "
                        + "model only knows common English words, so an "
                        + "unusual name may not trigger by voice \u2014 "
                        + "\u201cHey, Muse\u201d always works as a fallback. "
                        + "You can change this any time in Settings. "
                        + "If the name is spelled unusually, add how "
                        + "it sounds in the pronunciation field.")
                .setView(box)
                .setPositiveButton("Save", (d, w) ->
                        applyMuseName(input.getText().toString(),
                                pron.getText().toString()))
                .setCancelable(!firstRun);
        if (firstRun) {
            b.setNegativeButton("Skip", (d, w) -> applyMuseName("", ""));
        } else {
            b.setNegativeButton("Cancel", null);
        }
        b.show();
    }

    private void applyMuseName(String raw, String pronunciation) {
        // Beta9 audit: capture the old name so every already-rendered
        // surface (caption pill/dock text, caption history, presence
        // detail line) can be rewritten -- otherwise e.g. renaming
        // left the old name sitting in the
        // top prompt and history until the next state change.
        String oldName = museName();
        String oldLabel = speakerLabel();
        MuseName.set(this, raw);
        MuseName.setPronunciation(this, pronunciation);
        String name = museName();
        // Refresh every surface that shows the name.
        if (btnCompactCall != null && !callActive && !callStarting)
            btnCompactCall.setText("Call " + name);
        if (btnWake != null)
            btnWake.setContentDescription("Toggle listening for Hey, " + name);
        if (btnCompactWake != null)
            btnCompactWake.setContentDescription("Toggle listening for Hey, " + name);
        if (lastCaptionSpeaker != null && !"YOU".equals(lastCaptionSpeaker)
                && !"SYSTEM".equals(lastCaptionSpeaker)) {
            lastCaptionSpeaker = speakerLabel();
        }
        if (!oldName.equals(name)) {
            lastCaptionText = lastCaptionText.replace(oldName, name);
            for (int i = 0; i < captionHistory.size(); i++) {
                String line = captionHistory.get(i);
                if (line.startsWith(oldLabel + ": ")) {
                    line = speakerLabel() + line.substring(oldLabel.length());
                }
                captionHistory.set(i, line.replace(oldName, name));
            }
            if (micStatus != null && micStatus.getText() != null) {
                micStatus.setText(micStatus.getText().toString()
                        .replace(oldName, name));
            }
        }
        refreshCaptionCards();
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
        final EditText input = new EditText(this);
        input.setHint("e.g. soods (blank uses the name)");
        input.setSingleLine(true);
        input.setText(MuseName.pronunciation(this));
        input.setSelection(input.getText().length());
        int pad = dp(20);
        input.setPadding(pad, dp(12), pad, dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Wake pronunciation")
                .setMessage("How \u201c" + museName() + "\u201d sounds, "
                        + "spelled with common English words. The wake "
                        + "phrase becomes \u201cHey, <pronunciation>\u201d; "
                        + "the display name does not change. Leave blank "
                        + "to use the name itself.")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    MuseName.setPronunciation(this,
                            input.getText().toString());
                    applyMuseName(museName(),
                            MuseName.pronunciation(this));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSettingsMenu() {
        boolean wakeOn = voice.getMode() == VoiceEngine.MODE_WAKE
                || prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE;
        boolean autoSend = prefs.getBoolean("autoSend", true);
        boolean betaChannel = betaChannelEnabled();
        boolean wakeOnLaunch = prefs.getBoolean("wakeOnLaunch", true);
        String pron = MuseName.pronunciation(this);
        final String[] items = {
                "Check for updates (" + (betaChannel ? "Beta" : "Stable")
                        + " channel)",
                "Beta channel: " + (betaChannel ? "On" : "Off"),
                "Captions: " + (subsMode == 2 ? "Off" : "On"),
                "Captions in chat view: " + (captionsInChatView ? "On" : "Off"),
                "Muse name: " + museName(),
                "Wake pronunciation: "
                        + (pron.isEmpty() ? "(uses name)" : pron),
                "Wake word (Hey, " + museName() + "): " + (wakeOn ? "On" : "Off"),
                "Wake listening on launch: " + (wakeOnLaunch ? "On" : "Off"),
                "Quick prompts\u2026",
                "Accent color: " + prefs.getString("accent", "Blue"),
                "Auto-send dictation: " + (autoSend ? "On" : "Off"),
                "Open muse.ai in browser",
        };
        new AlertDialog.Builder(this)
                // Version/channel in the title: AlertDialog cannot
                // reliably show both a message and an item list.
                .setTitle("Settings \u2014 Muse Quest " + currentVersionName()
                        + " \u2022 " + (betaChannel ? "Beta" : "Stable"))
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0: checkForUpdates(); break;
                        case 1: {
                            boolean next = !betaChannelEnabled();
                            prefs.edit().putBoolean("betaChannel", next).apply();
                            showBubble("Beta channel " + (next ? "on" : "off")
                                    + ". Check for updates will use the "
                                    + (next ? "Beta" : "Stable")
                                    + " channel. Nothing downloads until "
                                    + "you tap Update.", 7000);
                            showSettingsMenu();
                            break;
                        }
                        case 2: cycleSubs(); break;
                        case 3: {
                            captionsInChatView = !captionsInChatView;
                            prefs.edit().putBoolean("captionsInChatView",
                                    captionsInChatView).apply();
                            refreshCaptionCards();
                            showBubble("Captions in chat view "
                                    + (captionsInChatView ? "on" : "off")
                                    + ". Compact popup captions are unchanged"
                                    + (captionsInChatView && subsMode == 2
                                            ? "; turn Captions on to see them."
                                            : "."), 5000);
                            showSettingsMenu();
                            break;
                        }
                        case 4: showMuseNameDialog(false); break;
                        case 5: showPronunciationDialog(); break;
                        case 6: cycleVoiceMode(); break;
                        case 7: {
                            boolean next = !prefs.getBoolean(
                                    "wakeOnLaunch", true);
                            prefs.edit().putBoolean("wakeOnLaunch", next)
                                    .apply();
                            if (next) {
                                chooseVoiceMode(VoiceEngine.MODE_WAKE);
                            } else {
                                showBubble("Wake listening on launch off. "
                                        + "Current listening is unchanged.",
                                        5000);
                            }
                            showSettingsMenu();
                            break;
                        }
                        case 8: showQuickPromptDialog(); break;
                        case 9: showAccentDialog(); break;
                        case 10: {
                            boolean next = !prefs.getBoolean("autoSend", true);
                            prefs.edit().putBoolean("autoSend", next).apply();
                            if (autoSendBox != null) autoSendBox.setChecked(next);
                            showBubble("Auto-send dictation "
                                    + (next ? "on" : "off"), 3500);
                            break;
                        }
                        case 11: openInBrowser(); break;
                        default: break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void cycleSubs() {
        subsMode = subsMode == 2 ? 1 : 2;
        prefs.edit().putInt("subsMode", subsMode).apply();
        refreshHorizonButtons();
        refreshCaptionCards();
        if (subsMode == 1) {
            showCaption(speakerLabel(), "Captions on. Web speech will appear here.", true);
            startCaptionPoll();
        } else {
            // Keep the last caption stored; turning CC back on restores it.
            refreshCaptionCards();
        }
        updateMicStatus();
    }

    /** Legacy name: all assistant/system text now goes to the V5 pill/dock. */
    private void showSubtitle(String text) {
        if (subsMode == 2) return;
        showCaption(speakerLabel(), text, false);
    }

    private void showTranscriptDirect(String text, long millis) {
        // V5 captions are reserved layout, not timed bubbles. Keeping the
        // last line visible is deliberate: it can be read after looking away.
        if (subsMode == 2) return;
        showCaption("SYSTEM", text, false);
    }

    /**
     * Pull captions from the live muse.ai page in the WebView.
     *
     * There is no public Muse caption API for this wrapper, so this is a
     * scored DOM reader, not a fragile single selector. Beta2 fix:
     * beta1 ranked aria-live/role=status regions first, so status text
     * like "<name> is working" beat real speech. Now:
     *  1. assistant/user message regions;
     *  2. explicit caption/transcript/subtitle regions;
     *  3. aria-live (never role=status) as a weak fallback;
     *  4. visible text blocks in <main> as a last resort.
     * Status/working/thinking/tool/investigating strings are filtered
     * in JS and again in Java. Only elements whose text changed since
     * the last scan (or new elements with non-baseline text) can emit,
     * so old chat is never replayed and streaming partials that grow
     * in place emit as they grow. If muse.ai does not expose call
     * speech as DOM text, no caption is invented.
     *
     * Limits: this only works while this Activity/WebView process is
     * alive. If the panel is minimized during a call, polling can keep
     * collecting the latest line for when the popup returns, subject to
     * Horizon OS keeping the process/WebView alive. If the app is closed,
     * killed, or the call ends with it, WakeService has no WebView, call
     * audio, or caption source to pull from.
     */
    private Runnable captionPoll;
    private String captionBaseline = "";
    private static final String CAPTION_JS =
        "(function(){try{var clean=function(x){return (x||'').replace(/\\s+/g,' ').trim();};var "
        +"bad=/^(send|call|voice call|hang up|end call|mute|unmute|captions?|settings|new "
        +"chat|attach|dictate|microphone|stop|back|reload|home)$/i;var "
        +"statusRe=/^(?:muse|assistant)?\\s*(?:is\\s+)?(?:i'?m\\s+|i "
        +"am\\s+)?(?:working|thinking|investigating|searching|checking|looking "
        +"into|looking|reading|writing|typing|listening|speaking|calling|connecting|loading|processing|generating|waiting|using|running|fetching|browsing|analy[sz]ing|preparing|starting|ending|hanging"
        +" up)\\b[^.!?]{0,70}(?:\\.\\.\\.|…)?$/i;var statusHas=/\\b(?:is working|working on "
        +"it|investigating|using (?:a |the )?\\w+ tool|tool call|searching the web|checking "
        +"(?:your|the)|looking into (?:that|it|this)|one moment|just a "
        +"(?:sec|second|moment))\\b/i;var isStatus=function(t){return "
        +"t.length<=140&&(statusRe.test(t)||statusHas.test(t));};var speakerFor=function(e){var "
        +"a=((e.getAttribute('data-message-author-role')||'')+' "
        +"'+(e.getAttribute('aria-label')||'')+' '+(e.className||'')+' "
        +"'+(e.id||'')).toLowerCase();if(/\\buser\\b|user-message|human/.test(a))return 'YOU';return"
        +" 'ASSISTANT';};var "
        +"groups=[['[data-message-author-role=\"assistant\"],[data-message-author-role=\"user\"],[data-testid*=\"assistant\""
        +" i],[data-testid*=\"user-message\" i],[class*=\"assistant-message\" "
        +"i],[class*=\"user-message\" i]',150],['[class*=\"caption\" i],[id*=\"caption\" "
        +"i],[class*=\"transcript\" i],[id*=\"transcript\" i],[class*=\"subtitle\" "
        +"i],[data-testid*=\"caption\" i],[data-testid*=\"transcript\" "
        +"i]',140],['[aria-live=\"polite\"],[aria-live=\"assertive\"],[role=\"log\"]',70],['main "
        +"article,main [role=\"article\"],main p,main li',40]];var scan=function(){var out=[];var "
        +"order=0;for(var g=0;g<groups.length;g++){var "
        +"els=document.querySelectorAll(groups[g][0]);var start=Math.max(0,els.length-90);for(var "
        +"i=start;i<els.length;i++){var "
        +"e=els[i];order++;if(e.getAttribute&&e.getAttribute('role')==='status')continue;if(e.closest&&e.closest('button,nav,header,footer,form,textarea,[contenteditable=\"true\"],[role=\"status\"],[class*=\"composer\""
        +" i],[class*=\"status\" i],[class*=\"working\" i],[class*=\"thinking\" i],[class*=\"tool-call\" "
        +"i],[class*=\"activity\" i],[class*=\"progress\" i]'))continue;var "
        +"r=e.getBoundingClientRect();if(r.width<24||r.height<10)continue;var "
        +"cs=getComputedStyle(e);if(cs.display==='none'||cs.visibility==='hidden'||Number(cs.opacity)<0.05)continue;var"
        +" "
        +"t=clean(e.innerText||e.textContent);if(t.length<2||t.length>900||bad.test(t)||isStatus(t))continue;var"
        +" "
        +"score=groups[g][1]+Math.min(t.length,220)/18+order/40;if(e.childElementCount===0)score+=8;if(t.length>520)score-=18;out.push({el:e,text:t,speaker:speakerFor(e),score:score,order:order});}}return"
        +" out;};var st=window.__mqCapV2;if(!st){st=window.__mqCapV2={seen:new "
        +"WeakMap(),base:{},latest:null,primed:false,seq:0};}var "
        +"cands=scan();if(!st.primed){for(var "
        +"i=0;i<cands.length;i++){st.seen.set(cands[i].el,cands[i].text);st.base[cands[i].text]=1;}st.primed=true;return"
        +" JSON.stringify(st.latest||{speaker:'',text:'',at:0,seq:0});}var changed=[];for(var "
        +"j=0;j<cands.length;j++){var c=cands[j];var "
        +"prev=st.seen.get(c.el);st.seen.set(c.el,c.text);if(prev===c.text)continue;if(st.base[c.text]&&prev===undefined)continue;if(st.base[c.text]&&prev!==undefined&&c.text.length<=prev.length)continue;changed.push(c);}if(Object.keys(st.base).length>600){st.base={};}for(var"
        +" "
        +"k=0;k<cands.length;k++)st.base[cands[k].text]=1;if(changed.length){changed.sort(function(a,b){return"
        +" (b.score-a.score)||(b.order-a.order);});var "
        +"best=changed[0];st.seq++;st.latest={speaker:best.speaker,text:best.text,at:Date.now(),seq:st.seq};}return"
        +" JSON.stringify(st.latest||{speaker:'',text:'',at:0,seq:0});}catch(e){return "
        +"JSON.stringify({speaker:'',text:'',at:0,seq:0});}})()";

    private void startCaptionPoll() {
        if (captionPoll != null) ui.removeCallbacks(captionPoll);
        captionPoll = new Runnable() {
            @Override public void run() {
                if (subsMode == 2) return;
                if (web != null) {
                    web.evaluateJavascript(CAPTION_JS, value -> {
                        try {
                            if (value == null || "null".equals(value)) return;
                            String json = new JSONObject("{\"v\":" + value + "}")
                                    .getString("v");
                            JSONObject cap = new JSONObject(json);
                            String text = cap.optString("text", "").trim();
                            String speaker = cap.optString("speaker", "ASSISTANT");
                            if (text.isEmpty()) return;
                            if (isStatusCaption(text)) {
                                // "<name> is working" etc. is state, not
                                // speech: drive the Thinking pill, never
                                // the caption pill.
                                if (callActive) thinking = true;
                                updateMicStatus();
                                return;
                            }
                            String key = speaker + "\n" + text;
                            if (key.equals(captionBaseline)) return;
                            captionBaseline = key;
                            String shown = text.length() > 360
                                    ? "…" + text.substring(text.length() - 360) : text;
                            showCaption("ASSISTANT".equals(speaker)
                                    ? speakerLabel() : speaker, shown, false);
                            if ("ASSISTANT".equals(speaker)) {
                                lastAssistantCaptionAt = System.currentTimeMillis();
                                thinking = false;
                            }
                            updateMicStatus();
                        } catch (Exception ignored) {}
                    });
                }
                ui.postDelayed(this, 450);
            }
        };
        ui.postDelayed(captionPoll, 350);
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
        try { web.evaluateJavascript(js, null); } catch (Exception ignored) {}
    }

    private void refreshHorizonButtons() {
        String cc = subsMode == 2 ? "CC Off" : "CC On";
        if (btnSubs != null) btnSubs.setText(cc);
        if (btnSubsPanel != null) btnSubsPanel.setText(cc);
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

    private void resizePanel(int wDp, int hDp) {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.width = dp(wDp); lp.height = dp(hDp);
            getWindow().setAttributes(lp);
        } catch (Exception ignored) {}
    }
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
        refreshCaptionCards();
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
        } catch (Exception ignored) {}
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
            if (!autoSendBox.isChecked()) sendInWeb();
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

    private static final java.util.regex.Pattern STATUS_CAPTION =
            java.util.regex.Pattern.compile(
            "^(muse|assistant)?\\s*(is\\s+)?(i'?m\\s+|i am\\s+)?"
            + "(working|thinking|investigating|searching|checking|"
            + "looking into|looking|reading|writing|typing|listening|"
            + "speaking|calling|connecting|loading|processing|"
            + "generating|waiting|using|running|fetching|browsing|"
            + "analy[sz]ing|preparing|starting|ending|hanging up)"
            + "\\b[^.!?]{0,70}(\\.\\.\\.|\u2026)?$",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern STATUS_HAS =
            java.util.regex.Pattern.compile(
            "\\b(is working|working on it|investigating|"
            + "using (a |the )?\\w+ tool|tool call|searching the web|"
            + "checking (your|the)|looking into (that|it|this)|"
            + "one moment|just a (sec|second|moment))\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    private boolean isStatusCaption(String text) {
        if (text == null || text.length() > 140) return false;
        String t = text.trim();
        // "<name> is working/thinking/..." is state, not speech.
        String n = museName();
        if (t.length() > n.length()
                && t.regionMatches(true, 0, n, 0, n.length())) {
            String rest = t.substring(n.length()).trim();
            if (isStatusCaption(rest)) return true;
        }
        // Any leading name + status verb (old-name status after a
        // rename to Muse) is state, not speech.
        if (t.matches("(?i)^[\\p{L}][\\p{L} '\\-]{0,30} is "
                + "(working|thinking|investigating|searching|checking|"
                + "reading|writing|typing|listening|speaking|calling|"
                + "connecting|loading|processing|generating|waiting|"
                + "preparing|starting|ending)\\b.*")) return true;
        return STATUS_CAPTION.matcher(t).matches()
                || STATUS_HAS.matcher(t).find();
    }

    /** System/status messages share the caption surface, labelled SYSTEM. */
    private void showBubble(String text, long millis) {
        if (text == null || text.isEmpty()) return;
        if (cameraMode) { setCamStatus(text); return; }
        if (subsMode == 2) return;
        // Beta2: during a call the caption pill belongs to speech.
        // Routine notices go to the status line instead of overwriting
        // captions; only problems still take the pill.
        if (callActive && !text.toLowerCase().matches(
                ".*(couldn't|can't|error|failed|denied|permission).*")) {
            if (micStatus != null) micStatus.setText(text);
            // Beta9 audit: restore the real state detail afterwards,
            // or a transient bubble (e.g. "Hey, <old name> is on")
            // sticks under the Thinking/Speaking title indefinitely.
            if (bubbleHide != null) ui.removeCallbacks(bubbleHide);
            bubbleHide = this::updateMicStatus;
            ui.postDelayed(bubbleHide, Math.max(1500, millis));
            return;
        }
        showCaption("SYSTEM", text, false);
    }

    /** V5 beta2 button: rounded liquid-glass control, 56dp minimum. */
    private Button horizonButton(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTextColor(FG);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setBackground(rounded(SURFACE_2, 24, STROKE));
        b.setMinHeight(dp(56));
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setOnClickListener(click);
        return b;
    }

    private Button modeButton(String text, View.OnClickListener click) {
        return horizonButton(text, click);
    }

    private void setFairyMode(boolean on) {
        fairyMode = on;
        applyFairyMode();
    }

    private void applyFairyMode() {
        fairyLayer.setVisibility(fairyMode ? View.VISIBLE : View.GONE);
        panelLayer.setVisibility(fairyMode ? View.GONE : View.VISIBLE);
        if (!fairyMode) restoreWebAvatar();
        refreshCaptionCards();
        startCaptionPoll();
        if (voice.isPaused() && pendingAudio == null && !dictating) {
            voice.setPaused(false);
        }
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
            showBubble("\u2726 Hey, " + museName() + " is on \u2014 I'll keep listening if you "
                    + "minimize this panel. Tap Wake: On to stop.", 7000);
        } else if (mode == VoiceEngine.MODE_OFF) {
            WakeService.stop(this);
        }
        if (voice.isPaused()) voice.setPaused(false);
        voice.setMode(mode);
        refreshVoiceButtons();
        updateMicStatus();
    }

    private void styleButton(Button b, int color) {
        if (b != null) b.setBackground(rounded(color, 24, STROKE));
    }

    private void refreshVoiceButtons() {
        int m = voice.getMode();
        boolean wakeOn = m == VoiceEngine.MODE_WAKE
                || prefs.getInt("voiceMode", VoiceEngine.MODE_OFF) == VoiceEngine.MODE_WAKE;
        if (btnWake != null) {
            btnWake.setText(wakeOn ? "Wake: On" : "Wake: Off");
            styleButton(btnWake, wakeOn ? Color.rgb(0x0F, 0x76, 0x6E) : SURFACE_2);
        }
        if (btnCompactWake != null) {
            btnCompactWake.setText(wakeOn ? "Wake: On" : "Wake: Off");
            styleButton(btnCompactWake, wakeOn ? Color.rgb(0x0F, 0x76, 0x6E) : SURFACE_2);
        }
        String callLabel = callActive ? "Hang up" : callStarting ? "Calling…" : "Call " + museName();
        if (btnOpen != null) {
            btnOpen.setText(callActive || callStarting ? "Hang up" : "Call " + museName());
            styleButton(btnOpen, callActive || callStarting ? RED : GREEN);
            btnOpen.setTextColor(callActive || callStarting ? Color.WHITE : Color.rgb(0x06, 0x2E, 0x22));
        }
        if (btnCompactCall != null) {
            btnCompactCall.setText(callLabel);
            btnCompactCall.setVisibility(View.VISIBLE);
            styleButton(btnCompactCall, callActive || callStarting ? RED : GREEN);
            btnCompactCall.setTextColor(callActive || callStarting ? Color.WHITE : Color.rgb(0x06, 0x2E, 0x22));
        }
        if (btnDictate != null) {
            btnDictate.setText(dictating ? "Finish" : "Dictate");
            styleButton(btnDictate, dictating ? RED : SURFACE_2);
        }
        for (Button b : new Button[]{btnMute, btnCompactMute}) {
            if (b == null) continue;
            b.setText(micMuted ? "Unmute" : "Mute");
            b.setContentDescription(micMuted
                    ? "Unmute microphone in call" : "Mute microphone in call");
            styleButton(b, micMuted ? RED : SURFACE_2);
            b.setTextColor(micMuted ? Color.WHITE : FG);
            b.setAlpha(callActive || callStarting ? 1f : 0.55f);
        }
        refreshHorizonButtons();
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

    private void updateMicStatus() {
        String label;
        String detail;
        int dot;
        int fairyState;
        long sinceCaption = System.currentTimeMillis() - lastAssistantCaptionAt;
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
        } else if (callActive && sinceCaption < 6000 && lastAssistantCaptionAt > 0) {
            label = "Speaking";
            detail = "In a call — captions are pulled from muse.ai.";
            dot = GREEN;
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
        setStatus(label, dot, detail);
        if (fairy != null) fairy.setState(fairyState);
        refreshVoiceButtons();
    }

    @Override public void onModelProgress(String msg, int percent) {
        if (msg != null && !msg.isEmpty()) showBubble(msg, 8000);
    }

    @Override public void onListeningState(String state) {
        // hangup-unavailable: la llamada manda en el micro; queda el botón.
        updateMicStatus();
    }

    @Override public void onWake() {
        // No app beep (beta4): muse.ai plays its own call-start sound.
        fairy.flash();
        showBubble("Heard you! Calling you…", 6000);
        startCall();
    }

    @Override public void onCameraPhrase() {
        fairy.flash();
        captureAndAsk();
    }

    @Override public void onHangupPhrase() {
        showBubble("Hanging up.", 5000);
        hangupCall();
    }

    @Override public void onPartial(String text) {
        if (cameraMode) {
            if (camHint != null) camHint.setText("\"" + text + "…\"");
        } else if (dictating) showCaption("YOU", text + "…", false);
    }

    @Override public void onFinal(String text) {
        if (cameraMode) {
            // Silencio tras la pregunta (o ⏹): para el clip y lo envía,
            // sin salir del modo cámara.
            finishClip(text == null ? "" : text);
            return;
        }
        dictating = false;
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
        showCaption("YOU", pendingText, false);
        btnInsert.setVisibility(View.VISIBLE);
        btnCopy.setVisibility(View.VISIBLE);
        insertPending(true);
        updateMicStatus();
    }

    @Override public void onLevel(float level) {
        fairy.setLevel(level);
    }

    @Override public void onError(String msg) {
        dictating = false;
        showBubble(msg, 8000);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        updateMicStatus();
    }

    // ------------------------------------------- llamada de voz web (muse.ai)

    private void toggleCall() {
        if (callActive || callStarting) hangupCall();
        else startCall();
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
            } catch (Exception ignored) {}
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
        } catch (Exception ignored) {}
    }

    private void startCall() {
        if (callActive || callStarting) return;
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
        if (callPoll != null) ui.removeCallbacks(callPoll);
        callPoll = new Runnable() {
            @Override public void run() {
                web.evaluateJavascript(callButtonJs(true), value -> {
                    String v = value == null ? "" : value;
                    if (v.contains("clicked") || v.contains("already")) {
                        // La web pedirá el micro: onPermissionRequest marca
                        // callActive y arranca la vigilancia de «cuelga».
                        ui.postDelayed(() -> {
                            if (callStarting && !callActive) {
                                callStarting = false;
                                callActive = true;
                                startHangupWatch(); startCallStatePoll();
                                showBubble("In call. Voice commands off \u2014 tap Hang up.", 8000); tryIsolateWebAvatar(); startCaptionPoll();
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
    private int callMissingChecks = 0;
    private int callBlankChecks = 0;
    private long callStartedAt = 0;
    private boolean callStatePolling = false;

    private static final String CALL_HOOK_JS =
        "(function(){try{var "
        +"h=window.__mqCallHook;if(!h){h=window.__mqCallHook={streams:[],pcs:[],endedAt:0};}if(navigator.mediaDevices&&navigator.mediaDevices.getUserMedia&&!navigator.mediaDevices.__mqWrapped){var"
        +" "
        +"orig=navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);navigator.mediaDevices.getUserMedia=function(c){return"
        +" "
        +"orig(c).then(function(stream){h.streams.push(stream);h.endedAt=0;stream.getTracks().forEach(function(t){t.addEventListener('ended',function(){var"
        +" live=h.streams.some(function(st){return st.getTracks().some(function(x){return "
        +"x.readyState==='live';});});if(!live)h.endedAt=Date.now();});});return "
        +"stream;});};navigator.mediaDevices.__mqWrapped=true;}if(window.RTCPeerConnection&&!window.__mqRtcWrapped){var"
        +" Orig=window.RTCPeerConnection;var Wrapped=function(cfg){var pc=new "
        +"Orig(cfg);h.pcs.push(pc);var "
        +"check=function(){if(pc.connectionState==='closed'||pc.connectionState==='failed'||pc.iceConnectionState==='closed'||pc.iceConnectionState==='failed')h.endedAt=Date.now();};pc.addEventListener('connectionstatechange',check);pc.addEventListener('iceconnectionstatechange',check);return"
        +" "
        +"pc;};Wrapped.prototype=Orig.prototype;try{Object.setPrototypeOf(Wrapped,Orig);}catch(e){}window.RTCPeerConnection=Wrapped;window.__mqRtcWrapped=true;}return"
        +" 'hooked';}catch(e){return 'err';}})()";

    private static final String CALL_STATE_JS =
        "(function(){try{var vis=function(e){var "
        +"r=e.getBoundingClientRect();if(r.width<8||r.height<8)return false;var "
        +"cs=getComputedStyle(e);return "
        +"cs.display!=='none'&&cs.visibility!=='hidden'&&Number(cs.opacity)>=0.05;};var "
        +"end=false,mute=false,start=false;var "
        +"els=document.querySelectorAll('button,[role=\"button\"]');for(var "
        +"i=0;i<els.length;i++){var e=els[i];if(!vis(e))continue;var "
        +"l=((e.getAttribute('aria-label')||'')+' '+(e.title||'')+' "
        +"'+(e.getAttribute('data-testid')||'')+' "
        +"'+(e.innerText||'')).toLowerCase().replace(/\\s+/g,' ');if(/end call|hang "
        +"?up|hangup|disconnect|colgar|finalizar llamada/.test(l))end=true;else "
        +"if(/\\b(un)?mute\\b|silenciar/.test(l))mute=true;else if(/voice call|start call|llamada de"
        +" voz|iniciar llamada/.test(l))start=true;}var composer=false;var "
        +"tas=document.querySelectorAll('textarea,[contenteditable=\"true\"]');for(var "
        +"j=0;j<tas.length;j++){var "
        +"tr=tas[j].getBoundingClientRect();if(tr.width>80&&tr.height>10&&vis(tas[j])){composer=true;break;}}var"
        +" callUi=false;var uis=document.querySelectorAll('[class*=\"voice-call\" "
        +"i],[class*=\"call-overlay\" i],[class*=\"call-controls\" i],[class*=\"in-call\" "
        +"i],[data-testid*=\"voice-call\" i],[data-testid*=\"call-controls\" i]');for(var "
        +"k=0;k<uis.length;k++){if(vis(uis[k])){callUi=true;break;}}var endedText=false;var "
        +"tx=document.querySelectorAll('div,span,p');var tstart=Math.max(0,tx.length-400);for(var "
        +"m=tstart;m<tx.length;m++){var te=tx[m];if(te.childElementCount>0)continue;var "
        +"tt=(te.innerText||'').trim();if(tt.length>0&&tt.length<80&&/call (has )?ended|voice call"
        +" ended|call disconnected|you hung up|call "
        +"finished/i.test(tt)&&vis(te)){endedText=true;break;}}var "
        +"h=window.__mqCallHook||{streams:[],pcs:[],endedAt:0};var "
        +"hookLive=h.streams.some(function(st){return st.getTracks().some(function(x){return "
        +"x.readyState==='live';});})||h.pcs.some(function(pc){return "
        +"pc.connectionState==='connected'||pc.connectionState==='connecting'||pc.iceConnectionState==='connected'||pc.iceConnectionState==='checking';});return"
        +" "
        +"var aLive=0,aOff=0;h.streams.forEach(function(st){st.getAudioTracks().forEach(function(t){if(t.readyState==='live'){aLive++;if(!t.enabled)aOff++;}});});return "
        +"JSON.stringify({end:end,mute:mute,start:start,composer:composer,callUi:callUi,endedText:endedText,hookEnded:!!h.endedAt&&!hookLive,hookLive:hookLive,trackMuted:aLive>0&&aOff===aLive,audioLive:aLive});}catch(e){return"
        +" JSON.stringify({err:true});}})()";

    /** Wrap getUserMedia / RTCPeerConnection so a remote hangup (your Muse
     *  ending the call via voice.end_call) is observable even if the
     *  muse.ai call UI lingers: mic tracks end and the peer
     *  connection closes. Installed on page finish and before a call
     *  starts; harmless if the page never calls. */
    private void installCallHooks() {
        try { web.evaluateJavascript(CALL_HOOK_JS, null); }
        catch (Exception ignored) {}
    }

    private void resetCallHook() {
        try {
            web.evaluateJavascript("(function(){try{var h="
                    + "window.__mqCallHook;if(h)h.endedAt=0;"
                    + "return 'ok';}catch(e){return 'err';}})()", null);
        } catch (Exception ignored) {}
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
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        callStatePolling = true;
        callMissingChecks = 0;
        callBlankChecks = 0;
        callStartedAt = System.currentTimeMillis();
        installCallHooks();
        callStatePoll = new Runnable() {
            @Override public void run() {
                if (!callActive) { callStatePolling = false; return; }
                web.evaluateJavascript(CALL_STATE_JS, value -> {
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
                        boolean inCall = st.optBoolean("end")
                                || st.optBoolean("mute")
                                || st.optBoolean("callUi")
                                || st.optBoolean("hookLive");
                        boolean strongEnded = st.optBoolean("endedText")
                                || st.optBoolean("hookEnded");
                        boolean idleUi = st.optBoolean("start")
                                || st.optBoolean("composer");
                        long age = System.currentTimeMillis() - callStartedAt;
                        if (inCall && !strongEnded) {
                            callMissingChecks = 0;
                            callBlankChecks = 0;
                        } else if (strongEnded && age > 3000) {
                            callMissingChecks += 2;
                        } else if (!inCall && idleUi && age > 6000) {
                            callMissingChecks++;
                            callBlankChecks = 0;
                        } else if (!inCall && !idleUi && age > 30000) {
                            if (++callBlankChecks >= 5) callMissingChecks += 2;
                        }
                        if (callMissingChecks >= 2 && callActive) {
                            handleRemoteCallEnded();
                            return;
                        }
                    } catch (Exception ignored) {}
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
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        if (callPoll != null) ui.removeCallbacks(callPoll);
        restoreWebAvatar();
        showCaption("SYSTEM",
                "Call ended. Say \u201cHey, " + museName() + "\u201d for another.", false);
        restoreWake();
        updateMicStatus();
    }

    private void hangupCall() {
        if (callPoll != null) ui.removeCallbacks(callPoll);
        if (callStatePoll != null) ui.removeCallbacks(callStatePoll);
        callStatePolling = false;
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
        restoreWake();
        updateMicStatus();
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
        if (!callActive && !callStarting && !dictating
                && prefs.getInt("voiceMode", VoiceEngine.MODE_OFF)
                        == VoiceEngine.MODE_WAKE) {
            WakeService.start(this);
            WakeService.command(this, WakeService.ACTION_FOREGROUND);
            voice.setPaused(false);
            voice.setMode(VoiceEngine.MODE_WAKE);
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
        String js = "(function(){try{"
                + "var els=document.querySelectorAll('textarea,[contenteditable=\"true\"]');"
                + "var el=null;"
                + "for(var i=els.length-1;i>=0;i--){var r=els[i].getBoundingClientRect();"
                + "if(r.width>80&&r.height>10){el=els[i];break;}}"
                + "if(!el)return 'no';"
                + "el.focus();"
                + "var ok=document.execCommand&&document.execCommand('insertText',false,"
                + JSONObject.quote(text) + ");"
                + "if(!ok){if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){"
                + "var s=Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el),'value');"
                + "var v=(el.value?el.value+' ':'')+" + JSONObject.quote(text) + ";"
                + "if(s&&s.set)s.set.call(el,v);else el.value=v;"
                + "el.dispatchEvent(new Event('input',{bubbles:true}));}"
                + "else{el.textContent=(el.textContent?el.textContent+' ':'')+"
                + JSONObject.quote(text) + ";"
                + "el.dispatchEvent(new InputEvent('input',{bubbles:true}));}}"
                + "return 'ok';}catch(e){return 'err';}})()";
        web.evaluateJavascript(js, value -> {
            if (value != null && value.contains("ok")) {
                showBubble("\"" + text + "\"  ✓", 5000);
                if (forceSend) {
                    // Quick prompt: send now (composer filled ok).
                    ui.postDelayed(this::sendInWeb, 700);
                } else if (autoSendBox.isChecked()) startSendCountdown();
            } else {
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
        String js = "(function(){try{"
                + "var btns=document.querySelectorAll('button');"
                + "for(var i=btns.length-1;i>=0;i--){"
                + "var l=(btns[i].getAttribute('aria-label')||'').toLowerCase();"
                + "if((l.indexOf('send')>=0||l.indexOf('enviar')>=0)&&!btns[i].disabled)"
                + "{btns[i].click();return 'btn';}}"
                + "var el=document.activeElement;"
                + "if(el){['keydown','keyup'].forEach(function(t){"
                + "el.dispatchEvent(new KeyboardEvent(t,{key:'Enter',code:'Enter',"
                + "keyCode:13,which:13,bubbles:true}));});return 'enter';}"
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
                    } catch (Exception ignored) {}
                    if (!t.isEmpty() && !t.equals(replyBaseline)) {
                        replyBaseline = t;
                        thinking = false;
                        lastAssistantCaptionAt = System.currentTimeMillis();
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

    private Button barButton(String glyph, String desc, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(glyph);
        b.setTextSize(20);
        b.setTextColor(FG);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setContentDescription(desc);
        b.setBackground(rounded(SURFACE_2, 18, STROKE));
        b.setMinWidth(dp(56));
        b.setMinHeight(dp(52));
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
        b.setBackground(rounded(GREEN, 20, STROKE));
        b.setTextColor(Color.rgb(0x06, 0x2E, 0x22));
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        return b;
    }

    private void hideError() {
        if (errorBox != null) errorBox.setVisibility(View.GONE);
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
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                installCallHooks();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    progress.setVisibility(View.INVISIBLE);
                    errorBox.setVisibility(View.VISIBLE);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.INVISIBLE : View.VISIBLE);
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
                    showBubble("In call. Voice commands off \u2014 tap Hang up.", 8000); tryIsolateWebAvatar(); startCaptionPoll();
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
            } catch (Exception ignored) {}
        }, "musse-grab").start();
    }
    private void stopProjectionGrab() { if (projectionGrab != null) ui.removeCallbacks(projectionGrab); }
    private void stopProjectionCapture() {
        stopProjectionGrab();
        // La proyección sigue viva para el siguiente clip; se libera al salir del todo en onDestroy
    }
    private void releaseProjection() {
        stopProjectionGrab();
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Exception ignored) {}
        try { if (projectionReader != null) projectionReader.close(); } catch (Exception ignored) {}
        try { if (mediaProjection != null) mediaProjection.stop(); } catch (Exception ignored) {}
        virtualDisplay = null; projectionReader = null; mediaProjection = null; projectionMode = false;
        try { stopService(new Intent(this, ProjectionService.class)); } catch (Exception ignored) {}
    }


    // ------------------------------------------------------------ V5 updates

    private boolean updateBusy = false;

    private String currentVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "5.0-beta10";
        }
    }

    private long currentVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return android.os.Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return 23;
        }
    }

    /** Compare dotted versions; a release outranks its beta (5.0 > 5.0-beta9). */
    static int compareVersions(String a, String b) {
        String[] pa = a.replaceFirst("^[vV]", "").split("[-+]", 2);
        String[] pb = b.replaceFirst("^[vV]", "").split("[-+]", 2);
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

    private static int parseLeadingInt(String text) {
        String digits = text.replaceFirst("^(\\d+).*$", "$1");
        try { return Integer.parseInt(digits); } catch (Exception e) { return 0; }
    }

    /**
     * Beta channel preference. Persisted once toggled; before that, a
     * beta/alpha/rc build defaults to the Beta channel and a stable
     * build defaults to Stable, so testers keep getting betas.
     */
    private boolean betaChannelEnabled() {
        if (prefs.contains("betaChannel")) {
            return prefs.getBoolean("betaChannel", false);
        }
        String v = currentVersionName().toLowerCase();
        return v.contains("-beta") || v.contains("-alpha")
                || v.contains("-rc");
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

    private void checkForUpdates() { checkForUpdates(false); }

    /** Beta9 quiet=true: launch check. Only an available update
     *  speaks up; everything else (up to date, private-repo 404,
     *  offline) is silent. No auto download/install either way. */
    private void checkForUpdates(boolean quiet) {
        if (updateBusy) {
            if (!quiet) showBubble("Already checking for updates\u2026", 4000);
            return;
        }
        final boolean betaChannel = betaChannelEnabled();
        final String channel = betaChannel ? "Beta" : "Stable";
        updateBusy = true;
        if (!quiet) showBubble("Checking GitHub Releases (" + channel
                + " channel) for updates\u2026", 6000);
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
                        int cmp = compareVersions(tag,
                                release.optString("tag_name", "").trim());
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
                        if (!quiet) showBubble("No installable " + channel
                                + " release found yet.", 7000);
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
                        if (!quiet) showBubble(
                                "No installable update release found yet.", 7000);
                    });
                    return;
                }
                String current = currentVersionName();
                if (compareVersions(tag, current) <= 0) {
                    ui.post(() -> {
                        updateBusy = false;
                        if (!quiet) showBubble("Muse Quest " + current
                                + " is up to date on the " + channel
                                + " channel.", 7000);
                    });
                    return;
                }
                final JSONObject chosen = apkAsset;
                ui.post(() -> {
                    updateBusy = false;
                    String shortNotes = notes.length() > 700
                            ? notes.substring(0, 700) + "\u2026" : notes;
                    new AlertDialog.Builder(this)
                            .setTitle("Update available: " + tag)
                            .setMessage("Installed: " + current
                                    + "\nChannel: " + channel
                                    + (prerelease ? " (prerelease)" : "")
                                    + "\n\n"
                                    + (shortNotes.isEmpty()
                                            ? "A newer Muse Quest build is on GitHub Releases."
                                            : shortNotes)
                                    + "\n\nDownload happens only if you tap Update. "
                                    + "Android will still ask you to confirm installation.")
                            .setNegativeButton("Later", null)
                            .setPositiveButton("Update", (d, w) -> downloadUpdate(chosen))
                            .show();
                });
            } catch (java.io.FileNotFoundException e) {
                ui.post(() -> {
                    updateBusy = false;
                    if (!quiet) showBubble("Update channel is not live yet ("
                            + UPDATE_OWNER + "/" + UPDATE_REPO
                            + "). This beta is ready once the repo exists.", 9000);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    updateBusy = false;
                    if (!quiet) showBubble("Couldn't check for updates. "
                            + "Check Wi-Fi and try again.", 8000);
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
        conn.setRequestProperty("User-Agent", "Muse-Quest-V5");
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
        updateBusy = true;
        String url = asset.optString("browser_download_url", "");
        long expectedSize = asset.optLong("size", -1);
        String digest = asset.optString("digest", "").trim().toLowerCase();
        if (digest.startsWith("sha256:")) digest = digest.substring(7);
        final String expectedDigest = digest;
        showBubble("Downloading update…", 8000);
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
                conn.setRequestProperty("User-Agent", "Muse-Quest-V5");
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
                        showBubble("Update rejected: " + problem, 10000);
                    });
                    return;
                }
                ui.post(() -> {
                    updateBusy = false;
                    showBubble("Update verified. Android will ask you to confirm installation.", 8000);
                    installUpdateApk(apk);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    updateBusy = false;
                    showBubble("Update download failed. Nothing was installed.", 8000);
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
        try {
            PackageInstaller installer = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(getPackageName());
            params.setSize(apk.length());
            int sessionId = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(sessionId);
                 java.io.InputStream in = new java.io.FileInputStream(apk);
                 java.io.OutputStream out = session.openWrite("mq-update", 0, apk.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
                Intent status = new Intent(this, UpdateInstallReceiver.class);
                int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
                if (android.os.Build.VERSION.SDK_INT >= 31)
                    flags |= android.app.PendingIntent.FLAG_MUTABLE;
                android.app.PendingIntent pending = android.app.PendingIntent.getBroadcast(
                        this, sessionId, status, flags);
                session.commit(pending.getIntentSender());
            }
        } catch (Exception e) {
            showBubble("Couldn't open Android's installer. The verified update "
                    + "was not installed.", 9000);
        }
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
        } else if (code == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(
                    WebChromeClient.FileChooserParams.parseResult(result, data));
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (cameraMode) {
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
        WakeService.command(this, WakeService.ACTION_FOREGROUND);
        ui.postDelayed(() -> {
            if (camera) onCameraPhrase();
            else onWake();
        }, 600);
    }

    @Override
    protected void onPause() {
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
                WakeService.command(this, WakeService.ACTION_BACKGROUND);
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
        web.onResume();
        // Panel foreground again: background listener yields the mic.
        WakeService.command(this, WakeService.ACTION_FOREGROUND);
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            nm.cancel(WakeService.NOTIF_ALERT);
        } catch (Exception ignored) {}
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
        // Beta9 audit: name-bearing surfaces re-render on resume.
        if (lastCaptionSpeaker != null && !"YOU".equals(lastCaptionSpeaker)
                && !"SYSTEM".equals(lastCaptionSpeaker)) {
            lastCaptionSpeaker = speakerLabel();
        }
        refreshCaptionCards();
        refreshVoiceButtons();
        updateMicStatus();
    }

    @Override
    protected void onDestroy() {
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
