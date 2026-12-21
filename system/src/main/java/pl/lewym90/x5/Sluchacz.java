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
 * oraz pokazać na Starcie najbliższy manewr z nawigacji (OsmAnd, HERE WeGo, Mapy Google…). Niczego nie wysyła.
 */
public class Sluchacz extends NotificationListenerService {

    static volatile boolean polaczony = false;
    private static volatile Sluchacz ja;

    /** Kto dzwoni – z powiadomienia telefonu radia (tytuł), albo null. */
    static String ktoDzwoni() {
        Sluchacz s = ja;
        if (s == null || !polaczony) return null;
        try {
            for (StatusBarNotification n : s.getActiveNotifications()) {
                String p = n.getPackageName();
                if (!p.equals("com.imotor.dialer") && !p.equals("com.android.server.telecom") && !p.equals("com.android.dialer") && !p.equals("com.imotor.contacts")) continue;
                String t = tekst(n.getNotification().extras, Notification.EXTRA_TITLE);
                if (!t.isEmpty()) return t;
            }
        } catch (Throwable ignored) { }
        return null;
    }
    /** Aplikacje nawigacji, z których czytamy manewry (powiadomienie „w trakcie prowadzenia”). */
    static final String[] NAWIGACJE = { "net.osmand.plus", "net.osmand", "com.here.app.maps", "com.google.android.apps.maps",
            "com.waze", "pl.neptis.yanosik.mobi.android", "app.organicmaps", "com.sygic.aura" };
    /** Manewr: [odległość albo nagłówek, opis manewru i ulicy, dystans/czas/przyjazd, aplikacja], albo null. */
    static volatile String[] nawigacja = null;
    static volatile android.graphics.Bitmap nawigacjaIkona = null;   // strzałka skrętu z aplikacji (OsmAnd ją podaje)
    static volatile long nawigacjaCzas = 0;
    static volatile String nawigacjaKlucz = null;
    /** Surowa treść ostatniego powiadomienia nawigacji – do raportu. */
    static volatile String nawigacjaSurowe = "";
    static Runnable zmiana;
    /** Dziennik do diagnostyki (ostatnie 60 powiadomień, bez treści wiadomości – tylko nazwa aplikacji i tytuł). */
    static final ArrayDeque<String> DZIENNIK = new ArrayDeque<>();

    /** Czy „X5 System” jest włączony w dostępie do powiadomień (niezależnie od tego, czy Android już podłączył usługę). */
    static boolean wlaczony(android.content.Context c) {
        try {
            String s = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            return s != null && s.contains(c.getPackageName() + "/");
        } catch (Throwable e) { return false; }
    }

    /** Po aktualizacji aplikacji radio potrafi nie podłączyć usługi z powrotem, choć dostęp jest włączony – prosimy o to. */
    static void przypnij(android.content.Context c) {
        if (polaczony || !wlaczony(c)) return;
        try { requestRebind(new android.content.ComponentName(c, Sluchacz.class)); } catch (Throwable ignored) { }
    }

    @Override public void onListenerConnected() {
        polaczony = true; ja = this;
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
        if (nawigacjaPakiet(pkg)) {
            Notification n = sbn.getNotification();
            String duzy = tekst(e, Notification.EXTRA_BIG_TEXT);
            if (duzy.isEmpty()) duzy = tresc;
            boolean ciagle = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            boolean prowadzi = Notification.CATEGORY_NAVIGATION.equals(n.category) || (ciagle && odleglosc(tytul + " " + duzy));
            if (jest && prowadzi) {
                nawigacja = rozbierz(tytul, duzy, pod, pkg);
                nawigacjaIkona = ikona(n);
                nawigacjaKlucz = sbn.getKey();
                nawigacjaSurowe = pkg + " | kategoria " + n.category + " | ciągłe " + ciagle + " | tytuł „" + tytul + "” | tekst „"
                        + duzy.replace("\n", " ⏎ ") + "” | podtekst „" + pod + "” | strzałka: " + (nawigacjaIkona != null);
            } else if (!jest && sbn.getKey().equals(nawigacjaKlucz)) {
                nawigacja = null; nawigacjaIkona = null; nawigacjaKlucz = null;
            }
            nawigacjaCzas = System.currentTimeMillis();
            Runnable r = zmiana; if (r != null) r.run();
        }
        if (jest) synchronized (DZIENNIK) {
            DZIENNIK.addFirst(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + pkg
                    + (e.containsKey(Notification.EXTRA_MEDIA_SESSION) ? " [MEDIA]" : "")
                    + (sbn.getNotification().category != null ? " [" + sbn.getNotification().category + "]" : "")
                    + ((sbn.getNotification().flags & Notification.FLAG_ONGOING_EVENT) != 0 ? " [ciągłe]" : "")
                    + "  tytuł: „" + skrot(tytul) + "”" + (pkg.startsWith("com.imotor") || nawigacjaPakiet(pkg) ? "  tekst: „" + skrot(tresc) + "”" : ""));
            while (DZIENNIK.size() > 60) DZIENNIK.removeLast();
        }
    }

    static boolean nawigacjaPakiet(String p) { for (String x : NAWIGACJE) if (x.equals(p)) return true; return false; }

    private static final java.util.regex.Pattern ODL = java.util.regex.Pattern.compile("\\d\\s*(m|km|min)\\b");
    private static boolean odleglosc(String s) { return ODL.matcher(s).find(); }

    /**
     * OsmAnd: tytuł „300 m • Skręć w prawo”, tekst „ul. Lipowa 1,2 km⏎12 km • 15 min • 14:32”.
     * Mapy Google: tytuł = odległość/manewr, tekst = ulica, podtekst = czas i przyjazd. Inne – podobnie.
     */
    static String[] rozbierz(String tytul, String tekst, String pod, String pkg) {
        String[] t = tytul.split("\\s+[•·]\\s+", 2);
        String glowny = t[0].trim(), manewr = t.length > 1 ? t[1].trim() : "";
        java.util.List<String> linie = new java.util.ArrayList<>();
        for (String l : tekst.split("\n")) if (!l.trim().isEmpty()) linie.add(l.trim());
        String eta = pod.trim();
        if (eta.isEmpty() && linie.size() >= 2) eta = linie.remove(linie.size() - 1);
        String opis = manewr;
        if (!linie.isEmpty() && !linie.get(0).equals(eta)) opis = opis.isEmpty() ? linie.get(0) : opis + " · " + linie.get(0);
        return new String[] { glowny, opis, eta.replace(" • ", " · "), pkg };
    }

    private android.graphics.Bitmap ikona(Notification n) {
        try {
            android.graphics.drawable.Icon i = n.getLargeIcon();
            if (i == null) return null;
            android.graphics.drawable.Drawable d = i.loadDrawable(this);
            if (d == null) return null;
            if (d instanceof android.graphics.drawable.BitmapDrawable) return ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
            int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, w, h); d.draw(new android.graphics.Canvas(b));
            return b;
        } catch (Throwable t) { return null; }
    }

    private static String skrot(String s) { return s.length() > 60 ? s.substring(0, 60) + "…" : s; }
    private static String tekst(Bundle e, String k) { CharSequence c = e.getCharSequence(k); return c == null ? "" : c.toString(); }
}
