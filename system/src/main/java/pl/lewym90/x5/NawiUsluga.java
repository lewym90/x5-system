package pl.lewym90.x5;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

/**
 * Usługa „Nawigacja prowadzi”: gdy nawigacja prowadzi, a na ekranie jest inna aplikacja (YouTube, radio producenta),
 * Android nie usypia X5 System i dalej daje pełny GPS – wskazówki głosowe i kafelek działają bez przerwy.
 */
public class NawiUsluga extends Service {
    private static final int ID = 5;
    private static final String KANAL = "nawigacja";
    static volatile boolean dziala = false;
    private static String tekst = "Nawigacja prowadzi";
    private static long ostatnio = 0;

    static void start(Context c, String t) {
        tekst = t;
        try {
            Intent i = new Intent(c, NawiUsluga.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Throwable ignored) { }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, NawiUsluga.class)); } catch (Throwable ignored) { }
    }

    /** Odświeża tekst powiadomienia (najczęściej co 3 s – częściej nie ma sensu). */
    static void odswiez(Context c, String t) {
        if (t.equals(tekst) || !dziala) { tekst = t; return; }
        tekst = t;
        long teraz = SystemClock.elapsedRealtime();
        if (teraz - ostatnio < 3000) return;
        ostatnio = teraz;
        try { ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).notify(ID, powiadomienie(c)); } catch (Throwable ignored) { }
    }

    private static Notification powiadomienie(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            if (nm.getNotificationChannel(KANAL) == null) {
                NotificationChannel k = new NotificationChannel(KANAL, "Nawigacja", NotificationManager.IMPORTANCE_LOW);
                k.setShowBadge(false);
                nm.createNotificationChannel(k);
            }
            b = new Notification.Builder(c, KANAL);
        } else b = new Notification.Builder(c);
        Intent otworz = new Intent(c, Glowna.class).putExtra("ekran", "nawigacja").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 5, otworz, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return b.setSmallIcon(R.drawable.ic_nav).setContentTitle("X5 System – nawigacja prowadzi").setContentText(tekst)
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi).build();
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        Notification n = powiadomienie(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(ID, n);
            dziala = true;
        } catch (Throwable t) { dziala = false; stopSelf(); }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        dziala = false;
        try { stopForeground(true); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
