package io.github.mickeygz1313.musequest;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Background "Hey, <name>" wake listener.
 *
 * A microphone foreground service started while the Muse Quest panel is in the
 * foreground (user tap / panel open). While the panel is foreground the
 * service stays alive but its VoiceEngine is paused, so the panel owns the
 * mic exactly as before. When the panel backgrounds, MainActivity sends
 * ACTION_BACKGROUND and this service takes over wake-word listening.
 * On a wake hit it pauses its engine (freeing the mic), tries to
 * bring MainActivity to front with EXTRA_WAKE, and also posts a
 * full-screen-intent notification as a fallback in case Horizon OS /
 * Android background-activity-launch rules block the direct launch.
 * If the panel never comes forward, listening re-arms after 45 s.
 *
 * Honest limits: a sideloaded panel app cannot pop over immersive apps
 * like "Hey Meta"; Horizon OS may suspend the panel/service in immersive
 * apps or headset sleep, and Android 14 restricts starting a microphone
 * FGS from the background (hence: always started from the foreground).
 */
public class WakeService extends Service implements VoiceEngine.Listener {

    public static final String ACTION_START = "io.github.mickeygz1313.musequest.WAKE_START";
    public static final String ACTION_FOREGROUND = "io.github.mickeygz1313.musequest.WAKE_FOREGROUND";
    public static final String ACTION_BACKGROUND = "io.github.mickeygz1313.musequest.WAKE_BACKGROUND";
    public static final String ACTION_STOP = "io.github.mickeygz1313.musequest.WAKE_STOP";
    public static final String EXTRA_WAKE = "io.github.mickeygz1313.musequest.EXTRA_WAKE";
    public static final String EXTRA_CAMERA = "io.github.mickeygz1313.musequest.EXTRA_CAMERA";

    private static final String CH_LISTEN = "musequest-wake";
    private static final String CH_ALERT = "musequest-wake-alert";
    private static final int NOTIF_LISTEN = 41;
    public static final int NOTIF_ALERT = 42;
    private static final long REARM_MS = 45000;

    public static volatile boolean running = false;

    private VoiceEngine engine;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean wantBackground = false;
    private int errorRetries = 0;
    private PowerManager.WakeLock wakeLock;

    private final Runnable rearm = () -> {
        if (wantBackground) startListening();
    };

    /** Start (or poke) the service. Must be called while panel is foreground. */
    public static void start(Context ctx) {
        Intent i = new Intent(ctx, WakeService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) {
            // Background FGS start restrictions etc.: panel listening still works.
        }
    }

    public static void command(Context ctx, String action) {
        if (!running && !ACTION_BACKGROUND.equals(action)) return;
        Intent i = new Intent(ctx, WakeService.class).setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) {}
    }

    public static void stop(Context ctx) {
        try { ctx.stopService(new Intent(ctx, WakeService.class)); }
        catch (Exception ignored) {}
    }

    @Override public void onCreate() {
        super.onCreate();
        engine = new VoiceEngine(this, this);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(
                CH_LISTEN, "Muse Quest wake word", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel alert = new NotificationChannel(
                CH_ALERT, "Muse Quest heard you", NotificationManager.IMPORTANCE_HIGH);
        // No app sound on wake/call start (beta4): muse.ai makes its own
        // call-start noise. Note: Android keeps existing channel settings
        // on update-over-install, so this applies to fresh installs.
        alert.setSound(null, null);
        nm.createNotificationChannel(alert);
        try {
            Notification n = listenNotification("Listening for \u201cHey, " + MuseName.get(this) + "\u201d in the background");
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIF_LISTEN, n,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_LISTEN, n);
            }
            running = true;
        } catch (Exception e) {
            // e.g. mic FGS started from background on Android 14+, or no
            // RECORD_AUDIO yet. Don't crash the app; panel mode still works.
            running = false;
            stopSelf();
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            SharedPreferences prefs = getSharedPreferences("musse", MODE_PRIVATE);
            prefs.edit().putInt("voiceMode", VoiceEngine.MODE_OFF).apply();
            wantBackground = false;
            ui.removeCallbacks(rearm);
            releaseWakeLock();
            if (engine != null) engine.shutdown();
            running = false;
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!running) { stopSelf(); return START_NOT_STICKY; }
        if (ACTION_BACKGROUND.equals(action)) {
            wantBackground = true;
            errorRetries = 0;
            ui.removeCallbacks(rearm);
            startListening();
        } else if (ACTION_FOREGROUND.equals(action)) {
            wantBackground = false;
            ui.removeCallbacks(rearm);
            releaseWakeLock();
            engine.setMode(VoiceEngine.MODE_OFF);
            updateNotification("Muse Quest panel is open \u2014 listening there");
        }
        // ACTION_START / null (sticky restart): stay alive, paused, until
        // MainActivity tells us the panel backgrounded. On a sticky restart
        // after process death we cannot legally grab the mic from the
        // background on Android 14+, so paused is the honest state; opening
        // the panel re-arms everything.
        return START_STICKY;
    }

    private void startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            updateNotification("Mic permission needed \u2014 open Muse Quest and tap Wake");
            return;
        }
        acquireWakeLock();
        engine.setPaused(false);
        engine.setMode(VoiceEngine.MODE_WAKE);
        updateNotification("Listening for \u201cHey, " + MuseName.get(this) + "\u201d in the background");
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                        "musequest:wake-listening");
                wakeLock.setReferenceCounted(false);
            }
            if (!wakeLock.isHeld()) wakeLock.acquire(6 * 60 * 60 * 1000L);
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); }
        catch (Exception ignored) {}
    }

    private PendingIntent openPanelIntent(boolean wake, boolean camera, int code) {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (wake) i.putExtra(EXTRA_WAKE, true);
        if (camera) i.putExtra(EXTRA_CAMERA, true);
        return PendingIntent.getActivity(this, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification listenNotification(String text) {
        Intent stop = new Intent(this, WakeService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 43, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH_LISTEN)
                .setContentTitle("Muse Quest")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.presence_audio_online)
                .setContentIntent(openPanelIntent(false, false, 44))
                .addAction(android.R.drawable.ic_media_pause, "Stop listening", stopPi)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        try {
            NotificationManager nm =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(NOTIF_LISTEN, listenNotification(text));
        } catch (Exception ignored) {}
    }

    private void bringPanelForward(boolean camera) {
        wantBackground = false;
        ui.removeCallbacks(rearm);
        releaseWakeLock();
        engine.setMode(VoiceEngine.MODE_OFF); // free the mic for the call

        PendingIntent pi = openPanelIntent(true, camera, camera ? 46 : 45);
        // Fallback alert: full-screen intent + heads-up. If the direct
        // launch below works, MainActivity cancels this on resume.
        try {
            Notification alert = new Notification.Builder(this, CH_ALERT)
                    .setContentTitle("Muse Quest heard you")
                    .setContentText(camera ? "Opening Muse Quest camera\u2026"
                            : "Opening Muse Quest and starting the call\u2026")
                    .setSmallIcon(android.R.drawable.presence_audio_online)
                    .setCategory(Notification.CATEGORY_CALL)
                    .setContentIntent(pi)
                    .setFullScreenIntent(pi, true)
                    .setAutoCancel(true)
                    .build();
            NotificationManager nm =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(NOTIF_ALERT, alert);
        } catch (Exception ignored) {}

        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra(EXTRA_WAKE, true);
            if (camera) i.putExtra(EXTRA_CAMERA, true);
            startActivity(i);
        } catch (Exception ignored) {
            // Background-activity-launch blocked: the notification tap is
            // the way in, and listening re-arms below if unused.
        }
        updateNotification("Heard you \u2014 opening Muse Quest");
        // If the panel never came forward (launch blocked / ignored),
        // resume background listening instead of going deaf. MainActivity
        // onResume sends ACTION_FOREGROUND, which cancels this.
        wantBackground = true;
        ui.postDelayed(rearm, REARM_MS);
    }

    @Override public void onDestroy() {
        running = false;
        ui.removeCallbacks(rearm);
        releaseWakeLock();
        if (engine != null) engine.shutdown();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    // ------------------------------------------------ VoiceEngine.Listener
    @Override public void onWake() { bringPanelForward(false); }
    @Override public void onCameraPhrase() { bringPanelForward(true); }
    @Override public void onHangupPhrase() {}
    @Override public void onPartial(String text) {}
    @Override public void onFinal(String text) {}
    @Override public void onLevel(float level) {}

    @Override public void onModelProgress(String msg, int percent) {
        if (msg != null && !msg.isEmpty()) updateNotification(msg);
    }

    @Override public void onListeningState(String state) {
        if ("waiting".equals(state)) errorRetries = 0;
    }

    @Override public void onError(String msg) {
        // Mic may be momentarily taken by another app / Horizon. Retry a
        // few times while background listening is wanted, then stay alive
        // (notification explains) rather than crash-looping.
        if (!wantBackground) return;
        if (errorRetries < 5) {
            errorRetries++;
            ui.postDelayed(() -> { if (wantBackground) startListening(); }, 8000);
            updateNotification("Mic busy \u2014 retrying wake listening\u2026");
        } else {
            updateNotification("Couldn't open the mic \u2014 open Muse Quest to re-arm");
        }
    }
}
