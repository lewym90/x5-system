package pl.lewym90.x5;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Blokada ekranu kamery cofania (od 1.11.2). Bez podłączonej kamery radio po wrzuceniu wstecznego pokazuje na cały ekran
 * „brak podłączonego urządzenia” i nie da się z niego wyjść, dopóki nie zmieni się biegu. Z testu możliwości (21.12):
 * ten ekran to okno usługi com.imotor.backcar.RVCService (bez aktywności), a wsteczny radio ogłasza komunikatem
 * com.txznet.smartadapter.recv (status=reverse.enter) i ustawieniem carletter_reserve_state = 1 – ok. 0,3 s przed oknem.
 * X5 zatrzymuje tę usługę: na sygnał wstecznego, gdy jej okno pokaże się na ekranie, po starcie radia i po starcie X5.
 * Niczego w radiu nie zmienia na stałe – po wyłączeniu blokady (Ustawienia → Samochód) usługa wraca najpóźniej przy
 * następnym odpaleniu auta (uruchamia ją samo radio).
 */
final class KameraCofania {
    static final String PAKIET = "com.imotor.backcar";
    static final ComponentName USLUGA = new ComponentName(PAKIET, "com.imotor.backcar.RVCService");
    static final String AKCJA_RADIA = "com.txznet.smartadapter.recv";
    static final String USTAWIENIE_WSTECZNY = "carletter_reserve_state";
    static final String P_BLOKADA = "kamera_blokada", P_WYNIK = "kamera_wynik";

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<String> HISTORIA = new ArrayList<>();
    static volatile long ostatnio = 0, przykryte = 0, zniknelo = 0;
    static volatile int prob = 0, zatrzyman = 0, odmow = 0;
    private static long seriaOd = 0, startPlan = 0;
    private static int wSerii = 0;

    private KameraCofania() { }

    static boolean jest(Context c) {
        try { c.getPackageManager().getPackageInfo(PAKIET, 0); return true; } catch (Throwable t) { return false; }
    }

    /** Domyślnie włączona: właściciel nie ma kamery (21.12). */
    static boolean blokada(Context c) { return Motyw.prefs(c).getBoolean(P_BLOKADA, true) && jest(c); }

    static void ustaw(Context c, boolean wl) {
        Motyw.prefs(c).edit().putBoolean(P_BLOKADA, wl).apply();
        zapisz(c, wl ? "Blokada włączona" : "Blokada wyłączona");
        if (wl) { Jazda.start(c); zablokuj(c, "włączona blokada"); }
        else odblokuj(c);
    }

    /** Po wyłączeniu blokady próbujemy od razu oddać radiu jego usługę; jak się nie da – wróci przy następnym odpaleniu. */
    private static void odblokuj(Context c) {
        try {
            c.getApplicationContext().startService(new Intent("com.imotor.action.START_RVC_SERVICE").setComponent(USLUGA));
            zapisz(c, "Usługa kamery uruchomiona z powrotem");
        } catch (Throwable t) { zapisz(c, "Usługa kamery wróci przy następnym odpaleniu auta (" + t.getClass().getSimpleName() + ")"); }
    }

    static boolean wsteczny(Context c) {
        try { return Settings.System.getInt(c.getContentResolver(), USTAWIENIE_WSTECZNY, 0) == 1; } catch (Throwable t) { return false; }
    }

    /** Zatrzymuje usługę kamery. Seria = 10 s, w niej najwyżej 6 prób – bez zapętlenia, gdyby radio uparcie ją wznawiało. */
    static void zablokuj(Context c, String powod) {
        if (!blokada(c)) return;
        long t = System.currentTimeMillis();
        if (t - ostatnio < 500) return;
        if (t - seriaOd > 10_000) { seriaOd = t; wSerii = 0; }
        if (++wSerii > 6) return;
        ostatnio = t;
        prob++;
        String w;
        try {
            boolean ok = c.getApplicationContext().stopService(new Intent().setComponent(USLUGA));
            if (ok) zatrzyman++;
            w = ok ? "usługa kamery zatrzymana" : "usługa kamery nie działała";
        } catch (Throwable e) {
            odmow++;
            w = "radio nie pozwala zatrzymać usługi kamery (" + e.getClass().getSimpleName() + ")";
        }
        zapisz(c, powod + " → " + w);
        Motyw.prefs(c).edit().putString(P_WYNIK, czas(t) + " · " + powod + " → " + w).apply();
        final Context a = c.getApplicationContext();
        // wsteczny dalej wrzucony – jeszcze raz za 1,5 s (gdyby radio wznowiło usługę)
        H.postDelayed(() -> { if (wsteczny(a)) zablokuj(a, "wsteczny dalej wrzucony"); }, 1500);
    }

    /** Glowna.onWindowFocusChanged – okno kamery przykryło X5 albo zniknęło (tylko do raportu). */
    static void fokusX5(Context c, boolean ma) {
        long t = System.currentTimeMillis();
        if (!ma) { if (wsteczny(c)) { przykryte = t; zapisz(c, "Coś przykryło X5 przy wstecznym, na ekranie: " + Klawisze.naEkranie); } return; }
        if (przykryte > 0 && t - przykryte < 30_000 && zniknelo < przykryte) {
            zniknelo = t;
            zapisz(c, "X5 znów na wierzchu po " + Mozliwosci.sek(t - przykryte) + (ostatnio >= przykryte - 1000 ? " – blokada zadziałała" : ""));
        }
    }

    private static String czas(long t) { return new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date(t)); }

    static void zapisz(Context c, String s) {
        synchronized (HISTORIA) {
            HISTORIA.add(czas(System.currentTimeMillis()) + "  " + s);
            if (HISTORIA.size() > 40) HISTORIA.remove(0);
        }
        Mozliwosci.zdarzenie(c, "KAMERA COFANIA: " + s);
    }

    /** Wiersz w Ustawieniach → Samochód. */
    static String opis(Context c) {
        if (!jest(c)) return "w tym radiu nie ma aplikacji kamery";
        if (!blokada(c)) return "wyłączona – przy wstecznym radio pokazuje ekran kamery";
        return "włączona – przy wstecznym X5 zamyka pusty ekran kamery";
    }

    /** Ostatnia próba (do Ustawień), pusta, gdy jeszcze nie było. */
    static String ostatnio(Context c) { return Motyw.prefs(c).getString(P_WYNIK, ""); }

    /** Sekcja raportu diagnostyki. */
    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== KAMERA COFANIA – BLOKADA (od 1.11.2) ===\n");
        s.append("Aplikacja kamery: ").append(jest(c) ? "jest" : "brak").append(", blokada: ").append(blokada(c))
                .append(", wsteczny teraz: ").append(wsteczny(c)).append('\n');
        s.append("Próby: ").append(prob).append(", zatrzymana: ").append(zatrzyman).append(", odmowy: ").append(odmow).append('\n');
        s.append("Ostatnio: ").append(Motyw.prefs(c).getString(P_WYNIK, "–")).append('\n');
        synchronized (HISTORIA) { for (String h : HISTORIA) s.append("  ").append(h).append('\n'); }
        return s.toString();
    }

    /** Pilnuje wstecznego w usłudze Jazda (działa też, gdy X5 nie jest na ekranie). */
    static final class Straznik {
        private final Context c;
        private BroadcastReceiver odbiornik;
        private ContentObserver obserwator;

        Straznik(Context c) { this.c = c; }

        void start() {
            IntentFilter f = new IntentFilter(AKCJA_RADIA);
            f.addAction("imotor.intent.action.WAKEUP_FINISHED");
            odbiornik = new BroadcastReceiver() {
                @Override public void onReceive(Context cx, Intent i) {
                    String a = i.getAction();
                    if (AKCJA_RADIA.equals(a)) {
                        String st = null;
                        try { st = i.getStringExtra("status"); } catch (Throwable ignored) { }
                        if ("reverse.enter".equals(st)) zablokuj(cx, "wsteczny (sygnał radia)");
                        else if ("car.on".equals(st) || "wakeup".equals(st)) poStarcie();
                    } else poStarcie();
                }
            };
            try {
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(odbiornik, f, Context.RECEIVER_EXPORTED); else c.registerReceiver(odbiornik, f);
            } catch (Throwable t) { zapisz(c, "Nie da się słuchać sygnału wstecznego: " + t); }
            obserwator = new ContentObserver(H) {
                @Override public void onChange(boolean sam) { if (wsteczny(c)) zablokuj(c, "wsteczny (ustawienie radia)"); }
            };
            try { c.getContentResolver().registerContentObserver(Settings.System.getUriFor(USTAWIENIE_WSTECZNY), false, obserwator); }
            catch (Throwable t) { zapisz(c, "Nie da się obserwować ustawienia wstecznego: " + t); }
            H.postDelayed(() -> zablokuj(c, "start X5"), 8000);
        }

        /** Po starcie radia (zapłon, obudzenie) – raz na 10 s, 4 s po sygnale. */
        private void poStarcie() {
            long t = System.currentTimeMillis();
            if (t - startPlan < 10_000) return;
            startPlan = t;
            H.postDelayed(() -> zablokuj(c, "start radia"), 4000);
        }

        void stop() {
            try { if (odbiornik != null) c.unregisterReceiver(odbiornik); } catch (Throwable ignored) { }
            try { if (obserwator != null) c.getContentResolver().unregisterContentObserver(obserwator); } catch (Throwable ignored) { }
            odbiornik = null;
            obserwator = null;
        }
    }
}
