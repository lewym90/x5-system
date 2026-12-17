package pl.lewym90.x5;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * „Dostęp do powiadomień”: dzięki niemu Android pozwala odczytać, co gra (tytuł, wykonawca) i sterować muzyką,
 * oraz pokazać na Starcie najbliższy manewr z nawigacji Google Maps. Niczego nie wysyła.
 */
public class Sluchacz extends NotificationListenerService {

    static volatile boolean polaczony = false;
    /** Manewr z Map Google: [tytuł, tekst, podtekst], albo null. */
    static volatile String[] nawigacja = null;
    static volatile long nawigacjaCzas = 0;
    static Runnable zmiana;
    /** Dziennik do diagnostyki (ostatnie 60 powiadomień, bez treści wiadomości – tylko nazwa aplikacji i tytuł). */
    static final ArrayDeque<String> DZIENNIK = new ArrayDeque<>();

    @Override public void onListenerConnected() {
        polaczony = true;
        try { for (StatusBarNotification s : getActiveNotifications()) przetworz(s, true); } catch (Throwable ignored) { }
    }
    @Override public void onListenerDisconnected() { polaczony = false; }

    @Override public void onNotificationPosted(StatusBarNotification sbn) { przetworz(sbn, true); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { przetworz(sbn, false); }

    private void przetworz(StatusBarNotification sbn, boolean jest) {
        String pkg = sbn.getPackageName();
        if (pkg.equals(getPackageName())) return;
        Bundle e = sbn.getNotification().extras;
        String tytul = tekst(e, Notification.EXTRA_TITLE), tresc = tekst(e, Notification.EXTRA_TEXT), pod = tekst(e, Notification.EXTRA_SUB_TEXT);
        if (pkg.equals("com.google.android.apps.maps")) {
            boolean ciagle = (sbn.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0;
            if (jest && ciagle) nawigacja = new String[] { tytul, tresc, pod };
            else if (!jest && ciagle) nawigacja = null;
            nawigacjaCzas = System.currentTimeMillis();
            Runnable r = zmiana; if (r != null) r.run();
        }
        if (jest) synchronized (DZIENNIK) {
            DZIENNIK.addFirst(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + pkg
                    + (e.containsKey(Notification.EXTRA_MEDIA_SESSION) ? " [MEDIA]" : "")
                    + (sbn.getNotification().category != null ? " [" + sbn.getNotification().category + "]" : "")
                    + ((sbn.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0 ? " [ciągłe]" : "")
                    + "  tytuł: „" + skrot(tytul) + "”" + (pkg.startsWith("com.imotor") || pkg.contains("maps") ? "  tekst: „" + skrot(tresc) + "”" : ""));
            while (DZIENNIK.size() > 60) DZIENNIK.removeLast();
        }
    }

    private static String skrot(String s) { return s.length() > 60 ? s.substring(0, 60) + "…" : s; }
    private static String tekst(Bundle e, String k) { CharSequence c = e.getCharSequence(k); return c == null ? "" : c.toString(); }
}
