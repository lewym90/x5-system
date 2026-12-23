package pl.lewym90.x5;

import android.content.Context;
import android.location.Location;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Komputer (od 1.16): liczenie jazdy z GPS, tankowania, serwis i wydatki. Wszystko w radiu, bez internetu.
 *
 * Pozycje podaje usługa Jazda – cały czas, gdy radio jest włączone, także bez prowadzenia. „Ta jazda” zaczyna się od nowa po postoju
 * z wyłączonym radiem dłuższym niż 15 min, więc tankowanie jej nie dzieli. Przebieg = ostatnio wpisany z licznika + kilometry z GPS.
 * Stan bieżący: filesDir/komputer-stan.json (co 10 s jazdy i od razu po zatrzymaniu), reszta: filesDir/komputer.json.
 */
final class Komputer {
    private Komputer() {}

    static final double BAK = 93;                      // litry, X5 E53
    static final long NOWA_JAZDA = 15 * 60_000L;
    static final int KM = 0, DATA = 1, OPONY = 2;
    private static final long DOBA = 86_400_000L;

    /** Liczy zawsze, gdy radio jest włączone (GPS i tak pracuje dla fotoradarów). */
    static boolean wlaczony(Context c) { return true; }

    static final class Etap { double km, maks; long sek, postoj; }
    static final class Dzien { double km, maks, naj; long sek, postoj; }
    static final class Tank { long t; double l, cena, km; boolean pelno; String gdzie = ""; double razem() { return Math.round(l * cena * 100) / 100.0; } }
    static final class Koszt { long t; String rodzaj, co = ""; double kw, km; }   // rodzaj: "serwis" albo "oplaty"
    static final class Serwis {
        String id, nazwa; int typ, coKm, coMies; double ostKm = -1; long ostT, doT; boolean zimowe, wlasny;
        boolean ustawiony() { return typ == DATA ? doT > 0 : typ == OPONY ? ostT > 0 : (coKm > 0 && ostKm >= 0) || (coMies > 0 && ostT > 0); }
    }
    static final class Stacja { double lat, lon; String nazwa = "", adres = ""; long t; boolean poPrzerwie; long pokazanaPo; }

    // stan bieżący
    static Etap ta = new Etap(), odT = new Etap();
    private static final TreeMap<String, Dzien> DNI = new TreeMap<>();
    private static double licznik = -1;                // przebieg teraz; -1 = jeszcze nigdy nie wpisany
    private static long ostT = 0; private static double ostLat = Double.NaN, ostLon = Double.NaN;
    static double ost100 = 0, naj100 = 0;              // 0–100 km/h: ostatnio i najlepiej (s)
    static volatile double wysokosc = Double.NaN;      // n.p.m., z NMEA (GGA); bez zapisu
    static float predkosc = -1;
    private static Stacja kand; private static boolean pasek = false;
    private static double zalLat = Double.NaN, zalLon;
    // zapisy właściciela
    private static final List<Tank> TANK = new ArrayList<>();
    private static final List<Koszt> KOSZT = new ArrayList<>();
    private static final List<Serwis> SERWIS = new ArrayList<>();
    private static boolean wczytane = false;
    static Runnable sluchacz;                          // pasek „Tankujesz?” pojawił się albo zniknął

    // ================================================================== GPS
    private static long zapisano = 0, stoiOd = 0, rozT0 = 0, rozT1 = 0;
    private static float vPop = -1, rozV1 = 0;

    /** Każda dokładna pozycja z usługi Jazda; m = metry już oczyszczone ze skoków i „pływania” na postoju. */
    static synchronized void pozycja(Context c, Location l, float v, double m) {
        wczytaj(c);
        long t = l.getTime();
        boolean pierwsza = vPop < 0;
        long dt = ostT == 0 ? 0 : t - ostT;
        if (dt < 0) { dt = 0; }
        if (pierwsza && m == 0 && !Double.isNaN(ostLat)) {   // radio wstało: GPS łapie po kilkunastu sekundach – brakujący kawałek w linii prostej
            double d = Zagrozenia.odl(ostLat, ostLon, l.getLatitude(), l.getLongitude());
            if (d > 30 && d < 3000) m = d;
        }
        if (pierwsza) Punkty.stacje(c, l.getLatitude(), l.getLongitude(), 1, null);   // wczytuje stacje w tle, zanim auto przy którejś stanie
        boolean przerwa = dt > 90_000;
        if (dt > NOWA_JAZDA || ostT == 0) ta = new Etap();
        Dzien d = dzien(t);
        if (m > 0) {
            double km = m / 1000;
            ta.km += km; odT.km += km; d.km += km;
            if (licznik >= 0) licznik += km;
            if (ta.km > d.naj) d.naj = ta.km;
        }
        // czas: zwykłe sekundy, a dłuższa dziura tylko wtedy, gdy auto wtedy jechało (tunel), nie gdy stało zgaszone
        double sek = dt / 1000.0;
        boolean liczCzas = ta.km > 0 && (dt <= 10_000 || (dt < NOWA_JAZDA && m / Math.max(1, sek) > 3));
        if (liczCzas) {
            long s = Math.round(sek);
            ta.sek += s; odT.sek += s; d.sek += s;
            if (v < 3 && dt <= 10_000) { ta.postoj += s; odT.postoj += s; d.postoj += s; }
        }
        if (v < 260 && (vPop < 0 || dt > 10_000 || v - vPop <= 35 * Math.max(1, sek))) {
            if (v > ta.maks) ta.maks = v;
            if (v > odT.maks) odT.maks = v;
            if (v > d.maks) d.maks = v;
        }
        setka(t, v, dt);
        stacja(c, l, v, t, przerwa);
        boolean stanal = v < 3 && vPop >= 3;
        predkosc = v; vPop = v; ostT = t; ostLat = l.getLatitude(); ostLon = l.getLongitude();
        if (stanal || (v >= 3 && Math.abs(t - zapisano) > 10_000)) { zapisano = t; zapiszStan(c); }
    }

    /** 0–100 km/h: start wyliczony z dwóch pierwszych pomiarów w ruchu, koniec między pomiarami (GPS mierzy co sekundę). */
    private static void setka(long t, float v, long dt) {
        if (v < 2) { rozT0 = t; rozT1 = 0; return; }
        if (rozT0 == 0 || dt > 2500 || dt <= 0 || v < vPop - 4) { rozT0 = 0; return; }
        if (rozT1 == 0) { rozT1 = t; rozV1 = v; }
        else if (rozT1 > 0 && rozV1 > 0 && t > rozT1) {   // drugi pomiar: przyspieszenie → chwila ruszenia
            double a = (v - rozV1) / (double) (t - rozT1);
            long start = a > 0 ? Math.round(rozT1 - rozV1 / a) : rozT1;
            rozT0 = Math.max(rozT0, Math.min(rozT1, start));
            rozT1 = -1;
        }
        if (v >= 100 && vPop < 100) {
            double s = (t - dt + dt * (100.0 - vPop) / (v - vPop) - rozT0) / 1000.0;
            if (s >= 4 && s <= 40) { ost100 = Math.round(s * 10) / 10.0; if (naj100 == 0 || ost100 < naj100) naj100 = ost100; }
            rozT0 = 0;
        }
    }

    // ================================================================== „Tankujesz?”
    /**
     * Postój przy stacji paliw po jeździe: po 50 s z włączonym radiem albo – bo przy tankowaniu gasi się silnik – zaraz po odpaleniu.
     * Znika po odjechaniu; dwa zamknięcia przy tej samej stacji = więcej tam nie pyta (np. stacja pod domem).
     */
    private static void stacja(Context c, Location l, float v, long t, boolean przerwa) {
        double la = l.getLatitude(), lo = l.getLongitude();
        if (!Double.isNaN(zalLat) && Zagrozenia.odl(zalLat, zalLon, la, lo) > 400) zalLat = Double.NaN;
        if (kand != null) {
            double d = Zagrozenia.odl(kand.lat, kand.lon, la, lo);
            if (przerwa && t - kand.t < 45 * 60_000L && d < 800) { kand.poPrzerwie = true; if (!pasek) { pasek = true; kand.pokazanaPo = t; powiadom(); } }
            else if (t - kand.t > 45 * 60_000L || (kand.poPrzerwie ? t - kand.pokazanaPo > 3 * 60_000L && v > 15 : v > 15 || d > 150)) { kand = null; if (pasek) { pasek = false; powiadom(); } zapiszStan(c); }
            else if (!pasek && t - kand.t >= 50_000) { pasek = true; kand.pokazanaPo = t; powiadom(); }
            return;
        }
        if (v >= 3) { stoiOd = 0; return; }
        if (stoiOd == 0) stoiOd = t;
        if (t - stoiOd < 4000 || ta.km < 0.3 || !Double.isNaN(zalLat)) return;
        List<Punkty.Punkt> s = Punkty.stacje(c, la, lo, 70, null);
        if (s == null || s.isEmpty()) return;
        Punkty.Punkt p = s.get(0);
        if (Motyw.prefs(c).getInt(klucz(p.lat, p.lon), 0) >= 2) return;
        kand = new Stacja();
        kand.lat = p.lat; kand.lon = p.lon; kand.nazwa = p.nazwa; kand.adres = p.adres; kand.t = stoiOd;
        zapiszStan(c);   // zaraz może zgasnąć silnik
    }
    private static String klucz(double la, double lo) { return "tank_nie_" + Math.round(la * 1e4) + "_" + Math.round(lo * 1e4); }
    private static void powiadom() { if (sluchacz != null) sluchacz.run(); }

    static synchronized Stacja naStacji() { return pasek ? kand : null; }

    /** Pasek zamknięty krzyżykiem (nie = true) albo tankowanie zapisane. */
    static synchronized void zalatwione(Context c, boolean nie) {
        if (kand == null) return;
        if (nie) { String k = klucz(kand.lat, kand.lon); Motyw.prefs(c).edit().putInt(k, Motyw.prefs(c).getInt(k, 0) + 1).apply(); }
        zalLat = kand.lat; zalLon = kand.lon;
        kand = null; pasek = false;
        zapiszStan(c);
        powiadom();
    }

    /** Wysokość n.p.m. ze zdania NMEA $..GGA (GPS w Androidzie podaje wysokość nad elipsoidą – w Polsce o 30–40 m za dużo). */
    static void nmea(String z) {
        if (z == null || z.length() < 7 || !z.startsWith("GGA", 3)) return;
        String[] p = z.split(",");
        try { if (p.length > 9 && !p[6].equals("0") && !p[9].isEmpty()) wysokosc = Double.parseDouble(p[9]); } catch (Throwable ignored) { }
    }

    // ================================================================== przebieg i dni
    static synchronized double przebieg(Context c) { wczytaj(c); return licznik; }
    static String data(long t) { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t)); }
    private static Dzien dzien(long t) { String k = data(t); Dzien d = DNI.get(k); if (d == null) DNI.put(k, d = new Dzien()); return d; }

    static synchronized Etap etap(Context c, int ktory) {
        wczytaj(c);
        if (ktory == 0) return ta;
        if (ktory == 2) return odT;
        Etap e = new Etap(); Dzien d = DNI.get(data(System.currentTimeMillis()));
        if (d != null) { e.km = d.km; e.sek = d.sek; e.maks = d.maks; e.postoj = d.postoj; }
        return e;
    }

    // ================================================================== tankowania
    static synchronized List<Tank> tankowania(Context c) { wczytaj(c); return new ArrayList<>(TANK); }

    /** Nowe tankowanie: licznik i „od tankowania” ustawiają się na nowo. stare != null = poprawka wpisu. */
    static synchronized void zapiszTank(Context c, Tank n, Tank stare) {
        wczytaj(c);
        boolean ostatnie = stare == null || (!TANK.isEmpty() && TANK.get(TANK.size() - 1) == stare);
        if (stare != null) TANK.remove(stare);
        TANK.add(n);
        Collections.sort(TANK, (a, b) -> Long.compare(a.t, b.t));
        if (stare == null) { licznik = n.km; odT = new Etap(); if (n.gdzie.isEmpty() && kand != null) n.gdzie = nazwa(kand); zalatwione(c, false); }
        else if (ostatnie) licznik = n.km + odT.km;
        zapisz(c); zapiszStan(c);
    }
    static synchronized void usunTank(Context c, Tank x) { wczytaj(c); TANK.remove(x); zapisz(c); }
    static String nazwa(Stacja s) { return (s.nazwa.isEmpty() ? "Stacja paliw" : s.nazwa) + (s.adres.isEmpty() ? "" : ", " + s.adres); }

    /** null = w porządku; inaczej co się nie zgadza (właściciel może mimo to zapisać). */
    static synchronized String sprawdz(Context c, Tank n, Tank stare) {
        wczytaj(c);
        if (n.l > BAK + 7) return "Do baku wchodzi ok. " + Math.round(BAK) + " l. Na pewno tyle litrów?";
        if (n.cena < 3 || n.cena > 15) return "Nietypowa cena za litr. Sprawdź przecinek.";
        Tank przed = null, po = null;
        for (Tank x : TANK) if (x != stare) { if (x.t <= n.t) przed = x; else if (po == null) po = x; }
        if (przed != null && n.km <= przed.km) return "Ostatnio było " + liczba(przed.km) + " km. Licznik nie mógł się cofnąć.";
        if (po != null && n.km >= po.km) return "Przy następnym tankowaniu jest " + liczba(po.km) + " km, mniej niż teraz wpisujesz.";
        if (stare == null && licznik >= 0) {
            double r = Math.abs(n.km - licznik);
            if (r > 100 + odT.km * 0.15) return "Według GPS powinno być ok. " + liczba(licznik) + " km. Sprawdź licznik.";
        }
        return null;
    }

    /** Spalanie między tankowaniami do pełna: {l/100 km, km, czas}. Dolewki „nie do pełna” wliczone; odcinki bez sensu (zapomniane tankowanie) pominięte. */
    static List<double[]> spalania(List<Tank> l) {
        List<double[]> w = new ArrayList<>();
        Tank baza = null; double litry = 0;
        for (Tank x : l) {
            if (baza != null) litry += x.l;
            if (!x.pelno) continue;
            if (baza != null) {
                double km = x.km - baza.km, s = km > 0 ? litry / km * 100 : 0;
                if (km >= 50 && s >= 3 && s <= 35) w.add(new double[] { s, km, x.t });
            }
            baza = x; litry = 0;
        }
        return w;
    }
    /** Średnie spalanie z ostatnich 5 odcinków (ważone kilometrami); 0 = jeszcze nie wiadomo. */
    static double spalanie(List<Tank> l) {
        List<double[]> s = spalania(l); double lt = 0, km = 0;
        for (int i = Math.max(0, s.size() - 5); i < s.size(); i++) { lt += s.get(i)[0] * s.get(i)[1] / 100; km += s.get(i)[1]; }
        return km == 0 ? 0 : lt / km * 100;
    }
    /** Na ile km starczy paliwa (do 10 km); -1 = jeszcze nie wiadomo. */
    static double zasieg(Context c) {
        List<Tank> l = tankowania(c);
        double b = wBaku(l, przebieg(c)), s = spalanie(l);
        return b < 0 || s <= 0 ? -1 : Math.round(b / s * 10) * 10;
    }
    /** Ile litrów powinno być w baku; -1 = nie wiadomo (brak spalania albo tankowania do pełna). */
    static double wBaku(List<Tank> l, double przebieg) {
        double s = spalanie(l), stan = -1, km = 0;
        if (s <= 0) return -1;
        for (Tank x : l) {
            if (x.pelno) stan = BAK; else if (stan >= 0) stan = Math.min(BAK, Math.max(0, stan - Math.max(0, x.km - km) * s / 100) + x.l);
            km = x.km;
        }
        return stan < 0 ? -1 : Math.max(0, stan - Math.max(0, przebieg - km) * s / 100);
    }

    // ================================================================== serwis
    static synchronized List<Serwis> serwis(Context c) { wczytaj(c); return new ArrayList<>(SERWIS); }
    static synchronized void zapiszSerwis(Context c, Serwis s) { wczytaj(c); if (!SERWIS.contains(s)) SERWIS.add(s); zapisz(c); }
    static synchronized void usunSerwis(Context c, Serwis s) { wczytaj(c); SERWIS.remove(s); zapisz(c); }
    static void koszt(Context c, long t, String rodzaj, String co, double kw) { koszt(c, t, rodzaj, co, kw, 0); }
    static synchronized void koszt(Context c, long t, String rodzaj, String co, double kw, double km) {
        if (kw <= 0) return;
        wczytaj(c);
        Koszt k = new Koszt(); k.t = t; k.rodzaj = rodzaj; k.co = co; k.kw = kw; k.km = km; KOSZT.add(k); zapisz(c);
    }
    static Serwis nowy(String id, String nazwa, int typ, int coKm, int coMies) { Serwis s = new Serwis(); s.id = id; s.nazwa = nazwa; s.typ = typ; s.coKm = coKm; s.coMies = coMies; return s; }

    static final class Termin { String kiedy = "wpisz", opis = "Stuknij i podaj, kiedy było ostatnio"; double ile = 0; int alarm = 0; }   // alarm: 1 = niedługo, 2 = po terminie

    /** Najbliższa zmiana opon: zimowe → 20 marca, letnie → 1 listopada. */
    private static long zmianaOpon(Serwis s) {
        Calendar n = Calendar.getInstance(); n.setTimeInMillis(s.ostT);
        n.set(Calendar.DAY_OF_MONTH, s.zimowe ? 20 : 1); n.set(Calendar.MONTH, s.zimowe ? Calendar.MARCH : Calendar.NOVEMBER);
        if (n.getTimeInMillis() <= s.ostT + 14 * DOBA) n.add(Calendar.YEAR, 1);
        return n.getTimeInMillis();
    }

    static Termin termin(Serwis s, double przebieg, long teraz) {
        Termin w = new Termin();
        if (s.typ == DATA) w.opis = "Stuknij i podaj, do kiedy ważne";
        if (s.typ == OPONY) w.opis = "Stuknij i podaj, które są założone";
        if (!s.ustawiony()) return w;
        if (s.typ == OPONY) {
            long nast = zmianaOpon(s), zost = nast - teraz;
            w.kiedy = (zost < 0 ? "czas na " + (s.zimowe ? "letnie" : "zimowe") : s.zimowe ? "letnie w marcu" : "zimowe w listopadzie");
            w.opis = (s.zimowe ? "zimowe" : "letnie") + " od " + dataSlownie(s.ostT);
            w.ile = 1 - zost / (double) Math.max(DOBA, nast - s.ostT);
            w.alarm = zost < 0 ? 2 : zost < 21 * DOBA ? 1 : 0;
        } else if (s.typ == DATA) {
            long dni = dni(teraz, s.doT);
            czas(w, dni); w.opis = "do " + dataSlownie(s.doT);
            w.ile = 1 - dni / (s.coMies > 0 ? s.coMies * 30.4 : 365);
        } else {
            boolean maKm = s.coKm > 0 && s.ostKm >= 0 && przebieg >= 0, maCzas = s.coMies > 0 && s.ostT > 0;
            double zKm = maKm ? s.ostKm + s.coKm - przebieg : 0, uKm = maKm ? 1 - zKm / s.coKm : -1;
            long zD = maCzas ? dni(teraz, plusMies(s.ostT, s.coMies)) : 0; double uD = maCzas ? 1 - zD / (s.coMies * 30.4) : -1;
            if (maKm && uKm >= uD) {
                w.ile = uKm; w.alarm = zKm < 0 ? 2 : zKm <= 2000 ? 1 : 0;
                w.kiedy = zKm < 0 ? "spóźnione " + liczba(-zKm) + " km" : "za " + liczba(zKm >= 1000 ? Math.floor(zKm / 100) * 100 : zKm) + " km";
            } else if (maCzas) { w.ile = uD; czas(w, zD); }
            else { w.kiedy = "co " + liczba(s.coKm) + " km"; }   // przebieg jeszcze nieznany
            w.opis = "ostatnio " + (s.ostKm >= 0 ? "przy " + liczba(s.ostKm) + " km" : "") + (s.ostKm >= 0 && s.ostT > 0 ? ", " : "") + (s.ostT > 0 ? dataSlownie(s.ostT) : "");
        }
        w.ile = Math.max(0, Math.min(1, w.ile));
        return w;
    }
    private static void czas(Termin w, long dni) {
        w.alarm = dni < 0 ? 2 : dni <= 30 ? 1 : 0;
        w.kiedy = dni < 0 ? "po terminie" : dni == 0 ? "dzisiaj" : dni == 1 ? "jutro" : dni <= 150 ? "za " + dni + " dni" : "za " + Math.round(dni / 30.4) + " " + odmiana(Math.round(dni / 30.4), "miesiąc", "miesiące", "miesięcy");
    }
    static String odmiana(long n, String j, String k, String w) { long d = n % 10, s = n % 100; return n == 1 ? j : d >= 2 && d <= 4 && (s < 12 || s > 14) ? k : w; }
    private static long dni(long od, long d) { return Math.round((polnoc(d) - polnoc(od)) / (double) DOBA); }
    static long polnoc(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); return k.getTimeInMillis(); }
    static long plusMies(long t, int m) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); k.add(Calendar.MONTH, m); return k.getTimeInMillis(); }
    static String dataSlownie(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return k.get(Calendar.DAY_OF_MONTH) + " " + MIES[k.get(Calendar.MONTH)] + " " + k.get(Calendar.YEAR); }
    static final String[] MIES = { "stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia" };
    static final String[] SKR = { "sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru" };

    /** „Zrobione”: nowy początek odliczania (opony: zmiana na drugie; OC i przegląd: nowa data ważności). */
    static synchronized void zrobione(Context c, Serwis s, double km, long kiedy, double koszt) {
        wczytaj(c);
        if (s.typ == OPONY) { s.zimowe = s.ostT > 0 ? !s.zimowe : s.zimowe; s.ostT = kiedy; }
        else if (s.typ == DATA) s.doT = kiedy;
        else { s.ostKm = km; s.ostT = kiedy; }
        zapisz(c);
        koszt(c, s.typ == DATA ? System.currentTimeMillis() : kiedy, s.typ == DATA ? "oplaty" : "serwis", s.nazwa, koszt, s.typ == KM && km > 0 ? km : 0);
    }

    // ================================================================== na telefon
    /** Ile jest do wysłania: {tankowania, wydatki, ustawione terminy}. */
    static synchronized int[] doWyslania(Context c) { wczytaj(c); int n = 0; for (Serwis s : SERWIS) if (s.ustawiony()) n++; return new int[] { TANK.size(), KOSZT.size(), n }; }

    /**
     * Wszystkie tankowania, wydatki i ustawione terminy (kiedy następny raz: dzień i/lub przebieg) w krótkim JSON-ie dla Dziennika Auta (kody robi Kilometrowka.kody – ten sam sposób co jazdy).
     * Zawsze całość: telefon rozpoznaje wpis po czasie zapisu, więc niczego nie dubluje, a poprawki z radia przenosi.
     */
    static synchronized String eksport(Context c) {
        wczytaj(c);
        try {
            JSONObject j = new JSONObject().put("v", 1).put("k", 1).put("nr", Motyw.prefs(c).getString("kil_nr", ""));
            JSONArray f = new JSONArray(), w = new JSONArray();
            for (Tank x : TANK) f.put(new JSONArray().put(x.t / 1000).put(Math.round(x.l * 100)).put(Math.round(x.cena * 1000)).put(Math.round(x.km)).put(x.pelno ? 1 : 0).put(x.gdzie));
            for (Koszt x : KOSZT) w.put(new JSONArray().put(x.t / 1000).put(x.rodzaj.equals("oplaty") ? 1 : 0).put(x.co).put(Math.round(x.kw * 100)).put(Math.round(x.km)));
            JSONArray t = new JSONArray();
            for (Serwis x : SERWIS) {
                if (!x.ustawiony()) continue;
                boolean km = x.typ == KM && x.coKm > 0 && x.ostKm >= 0;
                long d = x.typ == DATA ? x.doT : x.typ == OPONY ? zmianaOpon(x) : x.coMies > 0 && x.ostT > 0 ? plusMies(x.ostT, x.coMies) : 0;
                t.put(new JSONArray().put(x.id).put(x.typ == OPONY ? "Zmiana opon na " + (x.zimowe ? "letnie" : "zimowe") : x.nazwa).put(d / 1000)
                        .put(km ? Math.round(x.ostKm) + x.coKm : 0).put(x.typ == OPONY ? 6 : x.coMies).put(km ? x.coKm : 0).put(x.ostKm >= 0 ? Math.round(x.ostKm) : 0));
            }
            return j.put("f", f).put("w", w).put("s", t).toString();
        } catch (Throwable e) { return "{}"; }
    }

    // ================================================================== statystyki
    static final class Stat { String[] et; double[] km; int teraz = -1; double suma, naj, paliwo, serwis, oplaty; double wydatki() { return paliwo + serwis + oplaty; } }

    /** okres: 0 = ten miesiąc (dni), 1 = ten rok (miesiące), 2 = od początku (miesiące, a po dwóch latach – lata). */
    static synchronized Stat statystyki(Context c, int okres, long teraz) {
        wczytaj(c);
        Stat s = new Stat();
        String dz = data(teraz), rok = dz.substring(0, 4), mies = dz.substring(0, 7);
        List<String> kub = new ArrayList<>(); List<String> et = new ArrayList<>();
        if (okres == 0) {
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(teraz);
            for (int i = 1; i <= k.getActualMaximum(Calendar.DAY_OF_MONTH); i++) { kub.add(String.format(Locale.ROOT, "%s-%02d", mies, i)); et.add(i == 1 || i % 5 == 0 ? String.valueOf(i) : ""); }
        } else if (okres == 1) for (int i = 1; i <= 12; i++) { kub.add(String.format(Locale.ROOT, "%s-%02d", rok, i)); et.add(SKR[i - 1]); }
        else {
            String p = DNI.isEmpty() ? dz : DNI.firstKey();
            int a = Integer.parseInt(p.substring(0, 4)) * 12 + Integer.parseInt(p.substring(5, 7)) - 1, b = Integer.parseInt(rok) * 12 + Integer.parseInt(dz.substring(5, 7)) - 1;
            if (b - a < 24) for (int i = Math.min(a, b - 5); i <= b; i++) { kub.add(String.format(Locale.ROOT, "%04d-%02d", i / 12, i % 12 + 1)); et.add(b - a < 12 || i % 3 == 0 ? SKR[i % 12] : ""); }
            else for (int i = a / 12; i <= b / 12; i++) { kub.add(String.valueOf(i)); et.add(String.valueOf(i)); }
        }
        s.et = et.toArray(new String[0]); s.km = new double[kub.size()];
        for (int i = 0; i < kub.size(); i++) if (dz.startsWith(kub.get(i))) s.teraz = i;
        String pref = okres == 0 ? mies : okres == 1 ? rok : "";
        for (Map.Entry<String, Dzien> e : DNI.entrySet()) {
            if (!e.getKey().startsWith(pref)) continue;
            s.suma += e.getValue().km; s.naj = Math.max(s.naj, e.getValue().naj);
            for (int i = 0; i < kub.size(); i++) if (e.getKey().startsWith(kub.get(i))) { s.km[i] += e.getValue().km; break; }
        }
        for (Tank x : TANK) if (data(x.t).startsWith(pref)) s.paliwo += x.razem();
        for (Koszt x : KOSZT) if (data(x.t).startsWith(pref)) { if (x.rodzaj.equals("oplaty")) s.oplaty += x.kw; else s.serwis += x.kw; }
        return s;
    }
    static double paliwoWMiesiacu(List<Tank> l, long teraz) { double s = 0; String m = data(teraz).substring(0, 7); for (Tank x : l) if (data(x.t).startsWith(m)) s += x.razem(); return s; }

    // ================================================================== napisy
    static String liczba(double x) { return String.format(new Locale("pl", "PL"), "%,d", Math.round(x)).replace('\u00a0', ' ').replace('\u202f', ' '); }
    static String zl(double x) { return (Math.abs(x) >= 10000 ? liczba(x) : String.format(new Locale("pl", "PL"), "%,.2f", x).replace('\u00a0', ' ').replace('\u202f', ' ')); }
    static String litry(double l) { String s = ulamek(l, 2); return s.endsWith(",00") ? s.substring(0, s.length() - 3) : s.endsWith("0") ? s.substring(0, s.length() - 1) : s; }
    static String ulamek(double x, int m) { String s = String.format(new Locale("pl", "PL"), "%." + m + "f", x); return m > 1 || !s.endsWith(",0") ? s : s.substring(0, s.length() - 2); }

    // ================================================================== zapis
    private static File plik(Context c, String n) { return new File(c.getFilesDir(), n); }

    static synchronized void odNowa() { wczytane = false; TANK.clear(); KOSZT.clear(); SERWIS.clear(); DNI.clear(); ta = new Etap(); odT = new Etap(); licznik = -1; ostT = 0; ostLat = Double.NaN; ost100 = naj100 = 0; kand = null; pasek = false; zalLat = Double.NaN; vPop = -1; predkosc = -1; stoiOd = zapisano = rozT0 = rozT1 = 0; }

    private static void wczytaj(Context c) {
        if (wczytane) return;
        wczytane = true;
        try {
            JSONObject j = json(plik(c, "komputer.json"));
            if (j != null) {
                JSONArray a = j.optJSONArray("tank");
                for (int i = 0; a != null && i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Tank x = new Tank(); x.t = o.getLong("t"); x.l = o.getDouble("l"); x.cena = o.getDouble("c"); x.km = o.getDouble("km"); x.pelno = o.optBoolean("p", true); x.gdzie = o.optString("g"); TANK.add(x); }
                a = j.optJSONArray("koszt");
                for (int i = 0; a != null && i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Koszt x = new Koszt(); x.t = o.getLong("t"); x.rodzaj = o.getString("r"); x.co = o.optString("co"); x.kw = o.getDouble("kw"); x.km = o.optDouble("km", 0); KOSZT.add(x); }
                a = j.optJSONArray("serwis");
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i); Serwis x = nowy(o.getString("id"), o.getString("n"), o.optInt("typ"), o.optInt("ck"), o.optInt("cm"));
                    x.ostKm = o.optDouble("ok", -1); x.ostT = o.optLong("ot"); x.doT = o.optLong("dt"); x.zimowe = o.optBoolean("z"); x.wlasny = o.optBoolean("w"); SERWIS.add(x);
                }
                JSONObject d = j.optJSONObject("dni");
                if (d != null) for (java.util.Iterator<String> i = d.keys(); i.hasNext(); ) { String k = i.next(); DNI.put(k, dzienZ(d.getJSONArray(k))); }
            }
        } catch (Throwable e) { kopia(c, "komputer.json"); }
        if (SERWIS.isEmpty()) {   // na start; odstępy właściciel zmienia, stukając pozycję
            SERWIS.add(nowy("olej", "Olej i filtr", KM, 15000, 12)); SERWIS.add(nowy("przeglad", "Przegląd", DATA, 0, 12)); SERWIS.add(nowy("oc", "OC", DATA, 0, 12));
            SERWIS.add(nowy("opony", "Opony", OPONY, 0, 0)); SERWIS.add(nowy("fpaliwa", "Filtr paliwa", KM, 30000, 0)); SERWIS.add(nowy("hamulcowy", "Płyn hamulcowy", KM, 0, 24));
        }
        try {
            JSONObject j = json(plik(c, "komputer-stan.json"));
            if (j == null) return;
            ta = etapZ(j.getJSONArray("ta")); odT = etapZ(j.getJSONArray("ot"));
            licznik = j.optDouble("lic", -1); ostT = j.optLong("t"); ostLat = j.optDouble("la", Double.NaN); ostLon = j.optDouble("lo", Double.NaN);
            ost100 = j.optDouble("s1", 0); naj100 = j.optDouble("s2", 0);
            if (j.has("d")) DNI.put(j.getString("d"), dzienZ(j.getJSONArray("dz")));
            JSONObject k = j.optJSONObject("st");
            if (k != null) { kand = new Stacja(); kand.t = k.getLong("t"); kand.lat = k.getDouble("la"); kand.lon = k.getDouble("lo"); kand.nazwa = k.optString("n"); kand.adres = k.optString("a"); }
        } catch (Throwable ignored) { }
    }
    private static JSONObject json(File f) throws Exception { return f.exists() ? new JSONObject(Zagrozenia.tekst(f)) : null; }
    /** Nieczytelnego pliku nie nadpisujemy – zostaje obok, żeby dało się odzyskać wpisy. */
    private static void kopia(Context c, String n) { try { plik(c, n).renameTo(plik(c, n + ".zepsuty-" + System.currentTimeMillis())); } catch (Throwable ignored) { } }

    private static JSONArray j(Etap e) throws Exception { return new JSONArray().put(r(e.km)).put(e.sek).put(e.postoj).put(r(e.maks)); }
    private static Etap etapZ(JSONArray a) throws Exception { Etap e = new Etap(); e.km = a.getDouble(0); e.sek = a.getLong(1); e.postoj = a.getLong(2); e.maks = a.getDouble(3); return e; }
    private static JSONArray j(Dzien d) throws Exception { return new JSONArray().put(r(d.km)).put(d.sek).put(r(d.maks)).put(r(d.naj)).put(d.postoj); }
    private static Dzien dzienZ(JSONArray a) throws Exception { Dzien d = new Dzien(); d.km = a.getDouble(0); d.sek = a.getLong(1); d.maks = a.getDouble(2); d.naj = a.getDouble(3); d.postoj = a.optLong(4); return d; }
    private static double r(double x) { return Math.round(x * 1000) / 1000.0; }

    private static String zapisanyDzien = "";
    private static void zapiszStan(Context c) {
        try {
            String d = DNI.isEmpty() ? "" : DNI.lastKey();
            if (!d.equals(zapisanyDzien)) { if (!zapisanyDzien.isEmpty()) zapisz(c); zapisanyDzien = d; }   // nowy dzień: poprzednie do dużego pliku
            JSONObject o = new JSONObject().put("ta", j(ta)).put("ot", j(odT)).put("lic", r(licznik)).put("t", ostT).put("s1", ost100).put("s2", naj100);
            if (!Double.isNaN(ostLat)) o.put("la", ostLat).put("lo", ostLon);
            if (!d.isEmpty()) o.put("d", d).put("dz", j(DNI.get(d)));
            if (kand != null) o.put("st", new JSONObject().put("t", kand.t).put("la", kand.lat).put("lo", kand.lon).put("n", kand.nazwa).put("a", kand.adres));
            naDysk(plik(c, "komputer-stan.json"), o.toString());
        } catch (Throwable ignored) { }
    }

    private static void zapisz(Context c) {
        try {
            JSONArray t = new JSONArray(), k = new JSONArray(), s = new JSONArray();
            for (Tank x : TANK) t.put(new JSONObject().put("t", x.t).put("l", x.l).put("c", x.cena).put("km", x.km).put("p", x.pelno).put("g", x.gdzie));
            for (Koszt x : KOSZT) k.put(new JSONObject().put("t", x.t).put("r", x.rodzaj).put("co", x.co).put("kw", x.kw).put("km", x.km));
            for (Serwis x : SERWIS) s.put(new JSONObject().put("id", x.id).put("n", x.nazwa).put("typ", x.typ).put("ck", x.coKm).put("cm", x.coMies).put("ok", x.ostKm).put("ot", x.ostT).put("dt", x.doT).put("z", x.zimowe).put("w", x.wlasny));
            JSONObject d = new JSONObject();
            for (Map.Entry<String, Dzien> e : DNI.entrySet()) d.put(e.getKey(), j(e.getValue()));
            naDysk(plik(c, "komputer.json"), new JSONObject().put("tank", t).put("koszt", k).put("serwis", s).put("dni", d).toString());
        } catch (Throwable ignored) { }
    }

    /** Zapis przez plik tymczasowy z wymuszeniem na dysk – radio może zgasnąć w dowolnej chwili. */
    private static void naDysk(File f, String t) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(t.getBytes(StandardCharsets.UTF_8)); o.flush(); o.getFD().sync(); }
        if (!tmp.renameTo(f)) throw new IllegalStateException("zapis");
    }
}
