package pl.lewym90.x5zwiad;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * Tylko do testu muzyki: Android pozwala odczytać, co gra (tytuł, wykonawca), aplikacji,
 * której użytkownik dał „dostęp do powiadomień”. Niczego nie wysyła i nie zmienia.
 */
public class Sluchacz extends NotificationListenerService {

    static final ArrayDeque<String> OSTATNIE = new ArrayDeque<>();
    static volatile boolean polaczony = false;

    @Override public void onListenerConnected() { polaczony = true; }
    @Override public void onListenerDisconnected() { polaczony = false; }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn.getPackageName().equals(getPackageName())) return;
        Bundle e = sbn.getNotification().extras;
        String tytul = String.valueOf(e.getCharSequence(Notification.EXTRA_TITLE));
        String tekst = String.valueOf(e.getCharSequence(Notification.EXTRA_TEXT));
        String kat = sbn.getNotification().category;
        boolean media = e.containsKey(Notification.EXTRA_MEDIA_SESSION);
        String wpis = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + sbn.getPackageName()
                + (media ? " [MEDIA]" : "") + (kat != null ? " [" + kat + "]" : "") + "  „" + tytul + "” / „" + tekst + "”";
        synchronized (OSTATNIE) {
            OSTATNIE.addFirst(wpis);
            while (OSTATNIE.size() > 30) OSTATNIE.removeLast();
        }
    }
}
