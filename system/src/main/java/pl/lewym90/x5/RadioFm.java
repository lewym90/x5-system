package pl.lewym90.x5;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tuner FM radia (od 1.22): co gra, jak odbiera, strojenie, szukanie i antena. Rozmawia z usługą im_radio_service (ILocalRadio).
 * Radio NIE podaje siły sygnału (sprawdzone w aucie 22 i 23.12). Podaje co sekundę dwa znaczniki: stereo złapane (bit 31 „radiostatus”)
 * i nazwę RDS. Czysta stacja trzyma stereo prawie cały czas, trzeszcząca traci je co chwilę – z ostatnich 20 s liczymy odbiór 1–5.
 */
final class RadioFm {
    interface Zmiana { void radio(); }
    private static final class Probka { long t; boolean stereo, rds; }
    static final int STEREO = 0x80000000;
    static final String P_ANTENA = "radio_antena_auto", P_TRZYMAJ = "radio_trzymaj";
    private static final long OKNO = 20_000;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final ExecutorService ROB = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "x5-radio"); t.setDaemon(true); return t; });
    private static final List<Probka> PROBKI = new ArrayList<>();
    private static final List<String> NAZWY = Collections.synchronizedList(new ArrayList<>());
    static volatile int f = 0, pasmo = 0;                    // częstotliwość ×100
    static volatile Zmiana zmiana;
    private static volatile String psPrzed = "", psTeraz = "";
    private static volatile long strojone = 0, moje = 0, ostPaczka = 0, slaboOd = 0;
    private static Context app;
    private static Nasluch nasluch;
    private static BroadcastReceiver odb;
    static long zegar = -1;                                  // testy
    private static long teraz() { return zegar >= 0 ? zegar : System.currentTimeMillis(); }

    private RadioFm() { }

    static void log(String s) { Context c = app; if (c != null) try { Mozliwosci.zdarzenie(c, "RADIO FM: " + s); } catch (Throwable ignored) { } synchronized (HIST) { HIST.add(Diagnostyka.czas().substring(0, 8) + "  " + s); if (HIST.size() > 120) HIST.remove(0); } }
    private static final List<String> HIST = new ArrayList<>();

    // ================================================================== nasłuch
    private static final class Nasluch extends Binder {
        Nasluch() { attachInterface(null, Sterowanie.RADIO_CB); }
        @Override protected boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            if (code == INTERFACE_TRANSACTION) { if (r != null) r.writeString(Sterowanie.RADIO_CB); return true; }
            try {
                d.enforceInterface(Sterowanie.RADIO_CB);
                if (code == 1) { int co = d.readInt(); if (d.readInt() != 0) { Bundle b = Bundle.CREATOR.createFromParcel(d); H.post(() -> status(co, b)); } }
            } catch (Throwable ignored) { }
            if ((flags & FLAG_ONEWAY) == 0 && r != null) r.writeNoException();
            return true;
        }
    }

    static void start(Context c) {
        app = c.getApplicationContext();
        Stacje.wczytaj(app);
        if (odb != null) return;
        odb = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) {
                Bundle e = i.getExtras();
                if (e == null || e.getInt("Media_Type", -1) != 1) return;
                try {
                    int nf = (int) Math.round(Double.parseDouble(String.valueOf(e.get("Media_Title")).trim().replace(',', '.')) * 100);
                    if (nf >= 8700 && nf <= 10800) czestotliwosc(nf);
                    if (teraz() - ostPaczka > 5000) nazwa(String.valueOf(e.get("Media_PsName")));   // zapas, gdy usługa milczy
                } catch (Throwable ignored) { }
            }
        };
        IntentFilter fi = new IntentFilter("com.imotor.intent.MEDIA_INFO");
        try { if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(odb, fi, Context.RECEIVER_EXPORTED); else app.registerReceiver(odb, fi); } catch (Throwable t) { log("nasłuch komunikatów: " + t); }
        nasluch = new Nasluch();
        ROB.execute(() -> {
            log("nasłuch radia: " + Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "registerCallback", app.getPackageName() + ".radio", nasluch));
            Integer g = Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "getPlayingFreq").liczba();
            if (g != null && g >= 8700 && g <= 10800) H.post(() -> czestotliwosc(g));
        });
    }

    static void stop() {
        if (odb == null) return;
        try { app.unregisterReceiver(odb); } catch (Throwable ignored) { }
        odb = null; final Nasluch n = nasluch; nasluch = null; szukanieStop = true;
        ROB.execute(() -> { Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "unregisterCallback", app.getPackageName() + ".radio", n); antenaFabryczna(); });
    }

    /** Paczka z radia: 1 = częstotliwość, 11 = RDS i znaczniki odbioru. */
    static void status(int co, Bundle b) {
        if (co == 1) { pasmo = b.getInt("band", pasmo); int n = b.getInt("freq", 0); if (n >= 8700 && n <= 10800) czestotliwosc(n); }
        else if (co == 11) {
            ostPaczka = teraz();
            Probka p = new Probka(); p.t = ostPaczka; p.stereo = (b.getInt("radiostatus", 0) & STEREO) != 0;
            String ps = b.getString("psName"); p.rds = ps != null && !ps.trim().isEmpty() && !stara(ps);
            synchronized (PROBKI) { PROBKI.add(p); while (!PROBKI.isEmpty() && p.t - PROBKI.get(0).t > OKNO) PROBKI.remove(0); }
            nazwa(ps);
            zmienione();
        }
    }

    /** Tuż po przestrojeniu radio jeszcze chwilę podaje nazwę poprzedniej stacji. */
    private static boolean stara(String ps) { return teraz() - strojone < 4000 && ps.trim().equals(psPrzed); }

    private static void nazwa(String ps) {
        if (ps == null) return;
        ps = ps.trim();
        if (ps.isEmpty() || ps.equals("null") || stara(ps) || ps.equals(psTeraz)) return;
        psTeraz = ps;
        synchronized (NAZWY) { NAZWY.remove(ps); NAZWY.add(ps); if (NAZWY.size() > 12) NAZWY.remove(0); }
        zmienione();
    }

    private static void czestotliwosc(int n) {
        if (n == f) return;
        int stara = f; f = n;
        boolean my = teraz() - moje < 3500 || szuka;
        int j0 = stara == 0 ? -1 : jakosc();
        psPrzed = psTeraz; psTeraz = ""; strojone = teraz(); slaboOd = 0; proba = 0;
        synchronized (PROBKI) { PROBKI.clear(); }
        NAZWY.clear();
        if (!my) samoPrzeszlo(stara, n, j0);
        zmienione();
    }

    // ---- radio samo przeskoczyło
    static volatile long klawisz = 0;                        // ostatni klawisz (kierownica, panel) – to kierowca zmienił stację
    private static final List<Long> POWROTY = new ArrayList<>();
    /**
     * Fabryczne radio przy słabym sygnale potrafi samo przejść na inną częstotliwość. Wracamy tylko wtedy, gdy na pewno nie zrobił tego kierowca:
     * X5 jest na ekranie, nikt nic nie nacisnął, a poprzednia stacja właśnie słabła. Najwyżej 2 razy na minutę.
     */
    private static void samoPrzeszlo(int stara, int nowa, int j0) {
        if (stara == 0 || app == null) return;
        long t = teraz();
        boolean samo = Glowna.widoczna && t - klawisz > 2500 && j0 >= 1 && j0 <= 3 && Motyw.prefs(app).getBoolean(P_TRZYMAJ, true);
        log("częstotliwość " + Stacje.mhz(stara) + " → " + Stacje.mhz(nowa) + " nie z X5, odbiór był " + j0 + (samo ? " – wracam" : ""));
        if (!samo) return;
        while (!POWROTY.isEmpty() && t - POWROTY.get(0) > 60_000) POWROTY.remove(0);
        if (POWROTY.size() >= 2) return;
        POWROTY.add(t);
        H.postDelayed(() -> { if (f == nowa) nastaw(stara); }, 700);
    }

    private static void zmienione() { Zmiana z = zmiana; if (z != null) z.radio(); }

    // ================================================================== odbiór
    /** Udziały z ostatnich 20 s: {stereo, RDS, liczba próbek}. */
    private static double[] udzialy(long od) {
        int n = 0, s = 0, r = 0; long t = teraz();
        synchronized (PROBKI) { for (Probka p : PROBKI) { if (p.t < od || t - p.t > OKNO) continue; n++; if (p.stereo) s++; if (p.rds) r++; } }
        return new double[] { n == 0 ? 0 : s / (double) n, n == 0 ? 0 : r / (double) n, n };
    }

    static int ocena(double stereo, double rds) {
        if (rds < .3) return stereo >= .85 ? 4 : stereo >= .4 ? 2 : 1;      // stacja bez RDS też bywa czysta
        if (stereo >= .85) return 5;
        if (stereo >= .7) return 4;
        if (stereo >= .35) return 3;
        return stereo < .08 && rds >= .9 ? 3 : 2;                           // równe RDS bez stereo = stacja mono
    }

    /** 1–5; −1 = jeszcze nie wiadomo (pierwsze sekundy po zmianie stacji). */
    static int jakosc() {
        double[] u = udzialy(strojone + 2500);
        return u[2] < 5 ? -1 : ocena(u[0], u[1]);
    }

    static String opisOdbioru(int j) { return j < 0 ? "Sprawdzam odbiór" : j == 5 ? "Czysty odbiór" : j == 4 ? "Dobry odbiór" : j == 3 ? "Odbiór się waha" : "Słaby odbiór"; }

    /** Od ilu ms odbiór jest wyraźnie gorszy (3 albo mniej). */
    static long slaboOd() { return slaboOd == 0 ? 0 : teraz() - slaboOd; }

    static List<String> nazwyRds() { synchronized (NAZWY) { return new ArrayList<>(NAZWY); } }
    static Stacje.Stacja stacja() { return f == 0 || app == null ? null : Stacje.stacja(app, f, nazwyRds()); }

    /** Co sekundę z Glownej, gdy gra FM: czas słabego odbioru, zapis pomiaru, dobór anteny. */
    static void tik(boolean graFm) {
        if (!graFm || szuka || f == 0) { slaboOd = 0; return; }
        int j = jakosc(); long t = teraz();
        if (j < 0) return;
        if (j <= 3) { if (slaboOd == 0) slaboOd = t; } else slaboOd = 0;
        if (t - strojone > 15_000) Stacje.zmierzono(app, f, j, nazwaDoZapisu());
        if (!nadajnik(j, t)) antena(j, t);
    }

    private static String nazwaDoZapisu() { List<String> n = nazwyRds(); for (int i = n.size() - 1; i >= 0; i--) { Stacje.Stacja s = Stacje.poRds(n.get(i)); if (s != null) return n.get(i); } return n.size() == 1 ? n.get(0) : ""; }

    // ================================================================== ta sama stacja z mocniejszego nadajnika (od 1.24)
    private static int nadZ = 0, nadNa = 0; private static long nadOd = 0; private static double nadBylo; private static String nadId = "";
    private static final java.util.Map<String, Long> NAD_NIE = new java.util.HashMap<>();
    private static String przeszlo = ""; private static long przeszloKiedy = 0;
    /** „RMF FM z mocniejszego nadajnika…” – przez 8 s po przejściu. */
    static String przeszlo() { return teraz() - przeszloKiedy < 8000 ? przeszlo : ""; }

    /**
     * To radio nie ma w menu przełączania nadajników (AF), a X5 zna wszystkie z wykazu UKE. Gdy stacja słabnie od 8 s, a tutaj mocniejszy jest inny jej nadajnik,
     * przechodzi na niego i po 7 s sprawdza: ta sama stacja i lepiej – zostaje, inaczej wraca i przez 10 minut już nie próbuje. true = próba trwa.
     */
    private static boolean nadajnik(int j, long t) {
        if (nadNa != 0) {
            if (f != nadNa) { if (t - nadOd < 4000) return true; nadNa = 0; return false; }   // kierowca zmienił stację
            if (t - nadOd < 7500) return true;
            double[] u = udzialy(strojone + 2000); Stacje.Stacja s = null; List<String> n = nazwyRds();
            for (int i = n.size() - 1; i >= 0 && s == null; i--) s = Stacje.poRds(n.get(i));
            boolean ta = s == null || s.id.equals(nadId), ok = ta && u[2] >= 3 && u[0] + .5 * u[1] > nadBylo + .1;
            log("nadajnik " + Stacje.mhz(nadZ) + " → " + Stacje.mhz(nadNa) + ": było " + Math.round(nadBylo * 100) + ", jest " + Math.round((u[0] + .5 * u[1]) * 100) + (ta ? "" : ", inna stacja") + (ok ? " – zostaje" : " – wracam"));
            if (ok) { Stacje.Stacja k = stacja(); przeszlo = (k == null ? "" : k.nazwa) + " z mocniejszego nadajnika, " + Stacje.mhz(nadNa) + " MHz"; przeszloKiedy = t; zmienione(); }
            else { NAD_NIE.put(nadZ + ">" + nadNa, t); nastaw(nadZ); }
            nadNa = 0; return !ok;
        }
        if (j > 3 || slaboOd == 0 || t - slaboOd < 8000 || proba == 1 || !Motyw.prefs(app).getBoolean(P_TRZYMAJ, true)) return false;
        Stacje.Stacja s = stacja(); if (s == null || !s.znana()) return false;
        int na = Stacje.lepszyNadajnik(s.id, f); if (na == 0) return false;
        Long nie = NAD_NIE.get(f + ">" + na); if (nie != null && t - nie < 10 * 60_000L) return false;
        double[] u = udzialy(strojone + 2500); nadBylo = u[0] + .5 * u[1]; nadZ = f; nadNa = na; nadId = s.id; nadOd = t;
        nastaw(na); return true;
    }

    // ================================================================== antena
    /** Wzmocnienie anteny raz pomaga, raz przeszkadza (test 23.12: 89,9 lepiej bez, 92,9 lepiej z) – przy słabym odbiorze X5 sprawdza drugie ustawienie. */
    private static volatile int proba = 0;                   // 0 nic, 1 mierzę drugie ustawienie, 2 sprawdzone
    private static volatile long probaOd = 0; private static double bylo; private static boolean anTeraz, anFabr; private static Boolean anFabryczne = null;
    private static volatile int probaF = 0; private static final java.util.Map<Integer, Long> SPRAWDZONE = new java.util.HashMap<>();

    private static void antena(int j, long t) {
        if (!Motyw.prefs(app).getBoolean(P_ANTENA, true)) return;
        if (proba == 0) {
            Long s = SPRAWDZONE.get(f);
            if (j > 3 || slaboOd == 0 || t - slaboOd < 12_000 || s != null && t - s < 10 * 60_000L) return;
            double[] u = udzialy(strojone + 2500); bylo = u[0] + .5 * u[1]; proba = 1; probaOd = t; probaF = f; SPRAWDZONE.put(f, t);
            ROB.execute(() -> { Boolean b = Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "isRadioANT").tak(); if (b == null) { proba = 2; return; } if (anFabryczne == null) anFabryczne = b; anTeraz = !b; Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "setRadioANT", !b); });
        } else if (proba == 1 && t - probaOd > 12_000) {
            double[] u = udzialy(probaOd + 1500);
            if (u[2] < 5) { if (t - probaOd > 25_000) proba = 2; return; }
            boolean lepiej = u[0] + .5 * u[1] > bylo + .12; proba = 2;
            log("antena na " + Stacje.mhz(f) + ": wzmocnienie " + (anTeraz ? "włączone" : "wyłączone") + " daje " + Math.round((u[0] + .5 * u[1]) * 100) + ", było " + Math.round(bylo * 100) + (lepiej ? " – zostaje" : " – cofam"));
            if (lepiej) Motyw.prefs(app).edit().putInt("radio_ant_" + f, anTeraz ? 1 : 0).apply();
            else { final boolean w = !anTeraz; ROB.execute(() -> Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "setRadioANT", w)); }
        }
    }

    /** Przed przestrojeniem: ustawienie, które sprawdziło się na tej stacji, inaczej fabryczne. (wątek ROB) */
    private static void antenaDla(int fr) {
        if (app == null || !Motyw.prefs(app).getBoolean(P_ANTENA, true)) return;
        int z = Motyw.prefs(app).getInt("radio_ant_" + fr, -1);
        if (z < 0 && anFabryczne == null) return;
        Boolean b = Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "isRadioANT").tak();
        if (b == null) return;
        if (anFabryczne == null) anFabryczne = b;
        boolean ma = z < 0 ? anFabryczne : z == 1;
        if (b != ma) Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "setRadioANT", ma);
    }
    private static void antenaFabryczna() { if (anFabryczne != null) Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "setRadioANT", anFabryczne); }
    static void antenaAuto(boolean wl) { Motyw.prefs(app).edit().putBoolean(P_ANTENA, wl).apply(); proba = 0; SPRAWDZONE.clear(); if (!wl) ROB.execute(RadioFm::antenaFabryczna); }

    // ================================================================== strojenie
    static void nastaw(int fr) {
        moje = teraz();
        ROB.execute(() -> {
            antenaDla(fr);
            for (int i = 0; i < 3; i++) {
                moje = teraz();
                Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "playRadio", pasmo, fr);
                try { Thread.sleep(450); } catch (InterruptedException e) { return; }
                Integer g = Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "getPlayingFreq").liczba();
                if (g == null || g == fr) break;
            }
        });
    }

    // ================================================================== szukanie stacji
    static volatile boolean szuka = false, szukanieStop = false;
    static volatile int postep = 0, znalezione = 0; static volatile String sprawdzam = "";

    /** Kolejne częstotliwości do sprawdzenia: znane w okolicy; całe pasmo = co 0,1 MHz. */
    static List<Integer> doSprawdzenia(Context c, boolean cale) {
        java.util.TreeSet<Integer> s = new java.util.TreeSet<>();
        if (cale) for (int x = 8750; x <= 10800; x += 10) s.add(x);
        else for (Stacje.Stacja x : Stacje.wOkolicy(c)) s.add(x.f);
        return new ArrayList<>(s);
    }

    /** Po kolei, po cichu: na każdej częstotliwości czeka na nazwę RDS (do 3 s, w całym paśmie 1,6 s) i zapisuje odbiór. */
    static void szukaj(boolean cale) {
        if (szuka) return;
        szuka = true; szukanieStop = false; postep = 0; znalezione = 0; zmienione();
        ROB.execute(() -> {
            final int f0 = f; Integer v = null;
            try {
                List<Integer> l = doSprawdzenia(app, cale);
                v = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolume").liczba();
                if (v != null && v > 0) { Sterowanie.zapamietaj(app, Sterowanie.usl(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", v)); Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", 0); }
                for (int i = 0; i < l.size() && !szukanieStop && Glowna.widoczna; i++) {
                    int x = l.get(i); sprawdzam = Stacje.mhz(x); postep = i * 100 / l.size(); H.post(RadioFm::zmienione);
                    moje = teraz();
                    Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "playRadio", pasmo, x);
                    long t0 = System.currentTimeMillis(), max = cale ? 1600 : 3000;
                    while (System.currentTimeMillis() - t0 < max && !szukanieStop) {
                        Thread.sleep(150);
                        if (System.currentTimeMillis() - t0 > 900 && f == x && !NAZWY.isEmpty()) break;
                    }
                    if (szukanieStop) break;
                    boolean rds = f == x && !NAZWY.isEmpty(); double[] u = udzialy(strojone + 500);
                    String n = rds ? nazwyRds().get(nazwyRds().size() - 1) : "";
                    if (rds && cale && i + 1 < l.size()) {   // sygnał słychać też 0,1 MHz obok – zostaje środek stacji
                        moje = teraz(); Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "playRadio", pasmo, l.get(i + 1)); Thread.sleep(1600); i++;
                        double o = udzialy(strojone + 500)[0]; if (o > u[0] + .2) { x = l.get(i); u[0] = o; }
                    }
                    if (rds) { znalezione++; Stacje.zmierzono(app, x, u[0] >= .5 ? 4 : 3, n); }
                    else if (!cale) Stacje.zmierzono(app, x, 1, "");
                }
                log("szukanie " + (cale ? "całego pasma" : "stacji w okolicy") + ": znalezione " + znalezione + " z " + l.size() + (szukanieStop ? " (przerwane)" : ""));
            } catch (InterruptedException ignored) { }
            catch (Throwable t) { log("szukanie: " + t); }
            finally {
                moje = teraz();
                if (f0 > 0) Sterowanie.wolaj(Sterowanie.U_RADIO, Sterowanie.RADIO, "playRadio", pasmo, f0);
                try { Thread.sleep(350); } catch (InterruptedException ignored) { }
                if (v != null && v > 0) { Integer jest = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolume").liczba(); if (jest == null || jest == 0) Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", v); }
                try { Sterowanie.zapomnij(app); } catch (Throwable ignored) { }
                moje = teraz(); szuka = false; postep = 100;
                H.post(RadioFm::zmienione);
            }
        });
    }

    /** Testy: czysty stan. */
    static void wyczysc() { f = 0; synchronized (PROBKI) { PROBKI.clear(); } NAZWY.clear(); psPrzed = psTeraz = ""; strojone = moje = ostPaczka = slaboOd = 0; proba = 0; szuka = false; POWROTY.clear(); nadNa = 0; NAD_NIE.clear(); przeszlo = ""; zegar = -1; }

    static String raport() {
        StringBuilder s = new StringBuilder("\n=== RADIO FM (od 1.22) ===\n");
        double[] u = udzialy(strojone + 2500); Stacje.Stacja st = stacja();
        s.append("teraz ").append(f == 0 ? "?" : Stacje.mhz(f)).append(" MHz ").append(st == null ? "" : st.nazwa).append(", RDS ").append(nazwyRds()).append(", odbiór ").append(jakosc()).append(" (stereo ").append(Math.round(u[0] * 100)).append("%, RDS ").append(Math.round(u[1] * 100)).append("%, próbek ").append((int) u[2]).append("), okolica ").append(Stacje.miasto()).append(", wykaz UKE z ").append(Stacje.wykazZ).append('\n');
        synchronized (HIST) { for (String h : HIST) s.append("  ").append(h).append('\n'); }
        return s.append(RadioInternet.raport()).toString();
    }
}
