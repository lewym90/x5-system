package pl.lewym90.x5;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.TelecomManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * X5 sam na ekranie po odpaleniu auta (od 1.12) i pilnowanie akumulatora.
 * Z testu możliwości (21.12): radio po zgaszeniu ok. 35 s czuwa, potem usypia (nie wyłącza się); po odpaleniu pokazuje
 * swój ekran główny (launcher3); X5 z tła pokazał się 0,6 s po starcie radia za pierwszą próbą.
 * Akumulator: X5 nie trzyma blokad uśpienia, nie ustawia budzików i nie sprawdza niczego co chwilę – reaguje tylko na
 * sygnały, które radio samo wysyła po starcie. Każdy postój zapisuje: po ilu sekundach radio zasnęło i ile spało –
 * gdyby kiedyś nie zasnęło, Ustawienia → System pokażą ostrzeżenie.
 */
final class PoOdpaleniu {
    static final String P_WL = "po_odpaleniu";
    static final String P_OFF = "sen_off", P_OFF_SEN = "sen_off_sen", P_OFF_EL = "sen_off_el", P_ZASNIE = "sen_zasypia", P_HIST = "sen_historia";
    /** Ekrany radia, które X5 może przykryć po starcie (wszystko inne otwarte po starcie zostaje – to wybór kierowcy). */
    static final Set<String> EKRAN_RADIA = new HashSet<>(Arrays.asList("com.android.launcher3", "com.android.settings", "android",
            "com.android.systemui", "com.imotor.ams", "com.google.android.gms", "com.imotor.bootlogo", "com.imotor.bootguide",
            KameraCofania.PAKIET, "com.txznet.txz", "com.txznet.smartadapter"));
    private static final long[] PROBY = { 0, 1500, 4000, 8000, 15_000 };
    /** Postój dłuższy niż tyle – po starcie X5 pokazuje Start (a nie ostatni ekran). */
    private static final long DLUGI_POSTOJ = 5 * 60_000L;
    /** Radio czuwało dłużej niż tyle na postoju – ostrzeżenie o akumulatorze. */
    static final long ALARM_CZUWANIE = 5 * 60_000L;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<String> HISTORIA = new ArrayList<>();
    static volatile long start = 0, pokazany = 0;
    static volatile boolean doStartu = false;
    private static long ostatniSen = -1;

    private PoOdpaleniu() { }

    static boolean wlaczone(Context c) { return Motyw.prefs(c).getBoolean(P_WL, true); }

    static void ustaw(Context c, boolean wl) {
        Motyw.prefs(c).edit().putBoolean(P_WL, wl).apply();
        zapisz(c, wl ? "Włączone – X5 sam po odpaleniu" : "Wyłączone – po odpaleniu radio pokazuje swój ekran");
    }

    // ------------------------------------------------------------------ zgaszenie i sen (akumulator)
    static void zgaszenie(Context c, String skad) {
        SharedPreferences p = Motyw.prefs(c);
        long t = System.currentTimeMillis(), off = p.getLong(P_OFF, 0);
        if (off > 0 && t - off < 120_000) return;   // ten sam postój (radio podaje zgaszenie dwa razy)
        p.edit().putLong(P_OFF, t).putLong(P_OFF_SEN, Mozliwosci.sen()).putLong(P_OFF_EL, SystemClock.elapsedRealtime()).remove(P_ZASNIE).apply();
        zapisz(c, skad);
    }

    /** Radio ogłasza, że zasypia (status=sleep) – od zgaszenia do tej chwili radio czuwało. */
    static void zasypia(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        long off = p.getLong(P_OFF, 0);
        if (off == 0 || p.contains(P_ZASNIE)) return;
        long t = System.currentTimeMillis();
        p.edit().putLong(P_ZASNIE, t).commit();
        zapisz(c, "radio zasypia " + Mozliwosci.sek(t - off) + " po zgaszeniu");
    }

    /** Po starcie: jedna linijka o postoju – ile trwał, po ilu sekundach radio zasnęło, ile spało. */
    private static void zapiszPostoj(Context c, long t) {
        SharedPreferences p = Motyw.prefs(c);
        long off = p.getLong(P_OFF, 0);
        if (off == 0) return;
        long postoj = Math.max(0, t - off);
        boolean restart = SystemClock.elapsedRealtime() < p.getLong(P_OFF_EL, 0);
        long spal = restart ? -1 : Math.max(0, Mozliwosci.sen() - p.getLong(P_OFF_SEN, Mozliwosci.sen()));
        long zasnie = p.getLong(P_ZASNIE, 0);
        long czuwalo = restart ? -1 : Math.max(0, postoj - spal);
        StringBuilder l = new StringBuilder(new SimpleDateFormat("d.MM HH:mm", Locale.ROOT).format(new Date(off)));
        l.append(" · postój ").append(Mozliwosci.sek(postoj));
        if (restart) l.append(" · radio uruchomiło się od nowa");
        else {
            if (zasnie > 0) l.append(" · zasnęło po ").append(Mozliwosci.sek(zasnie - off));
            l.append(spal < 15_000 ? " · nie spało" : " · spało " + Mozliwosci.sek(spal));
            if (postoj > 2 * ALARM_CZUWANIE && czuwalo > ALARM_CZUWANIE) l.append(" · UWAGA: czuwało ").append(Mozliwosci.sek(czuwalo));
        }
        String h = l + "\n" + p.getString(P_HIST, "");
        String[] linie = h.split("\n");
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < Math.min(12, linie.length); i++) if (!linie[i].isEmpty()) w.append(linie[i]).append('\n');
        p.edit().putString(P_HIST, w.toString()).remove(P_OFF).remove(P_OFF_SEN).remove(P_OFF_EL).remove(P_ZASNIE).apply();
        zapisz(c, "POSTÓJ: " + l);
        if (postoj > DLUGI_POSTOJ) doStartu = true;
    }

    static List<String> postoje(Context c) {
        List<String> w = new ArrayList<>();
        for (String l : Motyw.prefs(c).getString(P_HIST, "").split("\n")) if (!l.trim().isEmpty()) w.add(l);
        return w;
    }

    /** Ostatni postój, w którym radio nie zasnęło (albo pusty). */
    static String alarm(Context c) {
        List<String> p = postoje(c);
        return !p.isEmpty() && p.get(0).contains("UWAGA") ? p.get(0) : "";
    }

    // ------------------------------------------------------------------ start radia → X5 na ekranie
    static void zaplon(Context c, String skad) {
        long t = System.currentTimeMillis();
        if (t - start < 60_000) return;   // jeden start na odpalenie (radio wysyła kilka sygnałów)
        start = t;
        pokazany = 0;
        ostatniSen = Mozliwosci.sen();
        zapiszPostoj(c, t);
        zapisz(c, "START RADIA – " + skad);
        if (Mozliwosci.trwa(c)) { zapisz(c, "trwa test możliwości radia – X5 się nie pokazuje sam"); return; }
        if (!wlaczone(c)) return;
        final Context a = c.getApplicationContext();
        H.removeCallbacksAndMessages(null);
        H.post(() -> proba(a, 0));
    }

    /** SCREEN_ON / USER_PRESENT: start tylko wtedy, gdy radio naprawdę spało albo auto było zgaszone. */
    static void ekran(Context c, String skad) {
        long s = Mozliwosci.sen();
        boolean spalo = ostatniSen >= 0 && s - ostatniSen > 10_000;
        ostatniSen = s;
        if (spalo || Motyw.prefs(c).getLong(P_OFF, 0) > 0) zaplon(c, skad);
    }

    private static void proba(Context c, int nr) {
        if (Glowna.widoczna || !wlaczone(c)) return;
        String nie = przeszkoda(c);
        if (nie != null) { zapisz(c, "X5 się nie pokazuje: " + nie); return; }
        zapisz(c, "próba " + (nr + 1) + ": X5 na ekran (" + Mozliwosci.sek(System.currentTimeMillis() - start) + " od startu, na ekranie: "
                + (Klawisze.naEkranie.isEmpty() ? "?" : Klawisze.naEkranie) + ")");
        Mozliwosci.otworzX5(c, "PO ODPALENIU");
        if (nr + 1 < PROBY.length) H.postDelayed(() -> proba(c, nr + 1), PROBY[nr + 1] - PROBY[nr]);
    }

    /** Kiedy X5 nie przykrywa ekranu: rozmowa, wsteczny z kamerą, kierowca sam coś otworzył po starcie. */
    static String przeszkoda(Context c) {
        try {
            TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null && tm.isInCall()) return "trwa rozmowa";
        } catch (Throwable ignored) { }
        if (KameraCofania.wsteczny(c) && !KameraCofania.blokada(c)) return "wsteczny – kamera cofania";
        String na = Klawisze.naEkranie;
        if (!na.isEmpty() && Klawisze.naEkranieOd > start && !EKRAN_RADIA.contains(na) && !na.equals(c.getPackageName()))
            return "po starcie otworzyłeś " + na;
        return null;
    }

    /** Glowna.onResume. */
    static void x5Widoczny(Context c) {
        long t = System.currentTimeMillis();
        if (start > 0 && pokazany == 0 && t - start < 60_000) {
            pokazany = t;
            zapisz(c, "X5 na ekranie " + Mozliwosci.sek(t - start) + " od startu radia");
        }
    }

    // ------------------------------------------------------------------ dziennik
    static void zapisz(Context c, String s) {
        synchronized (HISTORIA) {
            HISTORIA.add(new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s);
            if (HISTORIA.size() > 60) HISTORIA.remove(0);
        }
        Mozliwosci.zdarzenie(c, "PO ODPALENIU: " + s);
    }

    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== PO ODPALENIU I SEN RADIA (od 1.12) ===\n");
        s.append("X5 sam po odpaleniu: ").append(wlaczone(c)).append(", ostatni start: ")
                .append(start == 0 ? "–" : new Date(start).toString()).append(", X5 na ekranie: ")
                .append(pokazany == 0 ? "–" : Mozliwosci.sek(pokazany - start)).append('\n');
        s.append(Mozliwosci.opisCzasu()).append('\n');
        s.append("Postoje (ostatnie na górze):\n");
        for (String l : postoje(c)) s.append("  ").append(l).append('\n');
        synchronized (HISTORIA) { for (String h : HISTORIA) s.append("  ").append(h).append('\n'); }
        return s.toString();
    }

    /** Wiersz „Akumulator” w Ustawieniach → System. */
    static String opisSnu(Context c) {
        List<String> p = postoje(c);
        if (p.isEmpty()) return "po pierwszym postoju zobaczysz tu, po ilu sekundach radio zasypia";
        String l = p.get(0);
        int i = l.indexOf(" · ");
        return "ostatni " + (i > 0 ? l.substring(i + 3) : l);
    }
}
