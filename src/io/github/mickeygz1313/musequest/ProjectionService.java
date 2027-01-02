package io.github.mickeygz1313.musequest;
import android.app.*;
import android.content.Intent;
import android.os.IBinder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
/** FGS mediaProjection requerido en Android 14+ para el fallback del post.
 *
 * Beta6 crash hardening: Beta2-5 called startForeground() in
 * onCreate() and returned START_STICKY. A sticky restart (system
 * kill / memory pressure) recreates the service with no fresh
 * screen-capture consent, and startForeground with type
 * mediaProjection then throws SecurityException inside onCreate --
 * an uncaught crash of the whole app. Now: START_NOT_STICKY,
 * startForeground in onStartCommand wrapped in catch(Throwable)
 * (stopSelf on failure, never crash), and a latch so callers can
 * wait until the FGS is actually foreground before consuming the
 * single-use MediaProjection consent token / creating the
 * virtual display (startForegroundService is asynchronous). */
public class ProjectionService extends Service {
    private static volatile CountDownLatch foregroundLatch =
            new CountDownLatch(1);
    public static volatile String lastError = null;

    public static void resetForegroundSignal() {
        lastError = null;
        foregroundLatch = new CountDownLatch(1);
    }

    public static boolean awaitForeground(long millis) {
        try {
            return foregroundLatch.await(millis, TimeUnit.MILLISECONDS)
                    && lastError == null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        try {
            NotificationManager nm = (NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(
                    "musse-mr", "Screen sharing",
                    NotificationManager.IMPORTANCE_LOW));
            Notification n = new Notification.Builder(this, "musse-mr")
                .setContentTitle("Muse Quest")
                .setContentText("Sharing your Quest view")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .build();
            if (android.os.Build.VERSION.SDK_INT >= 29)
                startForeground(7, n,
                    android.content.pm.ServiceInfo
                        .FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(7, n);
            lastError = null;
        } catch (Throwable t) {
            String m = t.getMessage();
            lastError = t.getClass().getSimpleName()
                    + (m == null || m.isEmpty() ? "" : ": " + m);
            try { stopSelf(); } catch (Throwable ignored) {}
        } finally {
            foregroundLatch.countDown();
        }
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
