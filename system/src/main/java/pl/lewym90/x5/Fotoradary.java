package pl.lewym90.x5;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ostrzeżenia o fotoradarach, odcinkowych pomiarach i kamerach na czerwonym (od 1.10) – bez prowadzenia i bez internetu.
 *
 * Co sekundę (pozycja z usługi Jazda):
 *  1. „droga przed autem” z mapy offline (DrogaPrzed): ostrzegamy tylko o tym, co leży na tej drodze; bez mapy – po kierunku
 *     jazdy (stożek ±25° i najwyżej 40 m w bok);
 *  2. fotoradar ok. 28 s przed (350–1000 m): gong + „Uwaga, fotoradar. Ograniczenie do …”; za szybko 250 m przed: „Zwolnij!”;
 *  3. odcinkowy: zapowiedź przed początkiem, potem na ekranie ile zostało, średnia i do ilu zwolnić, gdy średnia za wysoka;
 *     na końcu wynik. Długość odcinka zapamiętujemy po pierwszym przejeździe;
 *  4. kamera na czerwonym: sama pigułka, bez dźwięku.
 * Gdy prowadzi nawigacja, głos daje nawigacja – tu zostaje tylko ekran.
 */
final class Fotoradary {
    private Fotoradary() {}

    /** Co pokazać na ekranie: f – fotoradar, c – kamera na czerwonym, o – odcinkowy, z – zgłoszenie (do cofnięcia). */
    static final class Alert {
        char typ;
        int limit;
        String tytul = "", opis = "", idZgloszenia;
        boolean alarm;
        boolean taki(Alert a) { return a != null && a.typ == typ && a.limit == limit && a.tytul.equals(tytul) && a.opis.equals(opis) && a.alarm == alarm; }
    }

    interface Ekran { void alert(Alert a); }   // null = schowaj
    static volatile Ekran ekran;
    static volatile boolean prowadzenie = false;   // nawigacja prowadzi – głos ostrzeżeń daje ona

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static Handler W;
    private static synchronized Handler w() {
        if (W == null) { HandlerThread t = new HandlerThread("x5-fotoradary"); t.start(); W = new Handler(t.getLooper()); }
        return W;
    }

    // stan (tylko wątek x5-fotoradary)
    private static final Map<String, Integer> ETAP = new HashMap<>();
    private static final Map<String, Long> KIEDY = new HashMap<>();
    private static float kurs = Float.NaN;
    private static double ostLat = Double.NaN, ostLon;
    private static Alert pokazany;
    private static long koniecZgloszenia = 0;
    private static Alert zgloszenie;
    private static long ostatniePobranie = 0;
    static volatile String stan = "";          // do raportu: „droga z mapy” / „kierunek” / …
    static volatile double ostV = 0;

    // odcinkowy w toku
    private static Zagrozenia.Odcinek odc;
    private static boolean odwr;
    private static long odcT0, odcZwolnij;
    private static double odcPrzejechane, odcZnana;
    private static boolean odcPrzekroczona;
    private static long wynikDo = 0;
    private static Alert wynik;

    static boolean wlaczone(Context c) { return Motyw.prefs(c).getBoolean("fotoradary", true); }

    /** Każda pozycja GPS (z usługi Jazda, wątek ekranu). */
    static void pozycja(Context c, Location l, float vKmh) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        final double la = l.getLatitude(), lo = l.getLongitude();
        final float br = l.hasBearing() ? l.getBearing() : Float.NaN;
        final boolean dokl = !l.hasAccuracy() || l.getAccuracy() <= 40;
        w().post(() -> { try { przetworz(a, la, lo, br, vKmh, dokl); } catch (Throwable e) { stan = "błąd: " + e; } });
    }

    static void przetworz(Context c, double lat, double lon, float br, float v, boolean dokl) {
        long teraz = android.os.SystemClock.elapsedRealtime();
        ostV = v;
        if (!wlaczone(c)) { pokaz(null); return; }
        if (!Zagrozenia.jest()) Zagrozenia.wczytaj(c);
        if (teraz - ostatniePobranie > 10 * 60_000L) { ostatniePobranie = teraz; Zagrozenia.pobierzWTle(c, false); }
        // przejechana droga na odcinkowym (z GPS, między odczytami)
        if (!Double.isNaN(ostLat) && dokl) {
            double d = Zagrozenia.odl(ostLat, ostLon, lat, lon);
            if (odc != null && d < 200) odcPrzejechane += d;
        }
        if (dokl) { ostLat = lat; ostLon = lon; }
        if (!Float.isNaN(br) && v >= 8) kurs = br;
        sprzatnij(teraz);
        if (odc != null) sledzOdcinek(c, lat, lon, v, teraz);
        if (Float.isNaN(kurs) || v < 8) {   // postój: nic nowego, ale odcinkowy i wynik zostają na ekranie
            pokaz(odc != null ? kartaOdcinka(lat, lon, v, teraz) : biezacyWynik(teraz));
            return;
        }
        double zasieg = Math.max(350, Math.min(1000, v / 3.6 * 28));
        DrogaPrzed.Sciezka p = null;
        try { p = DrogaPrzed.sciezka(c, lat, lon, kurs, zasieg + 150); } catch (Throwable ignored) { }
        stan = p != null ? "droga z mapy (" + Math.round(p.dlugosc()) + " m)" : "kierunek jazdy";

        // 1. najbliższe urządzenie przed autem
        Zagrozenia.Punkt cel = null; double celOdl = Double.MAX_VALUE;
        for (Zagrozenia.Punkt z : Zagrozenia.wPoblizu(lat, lon, zasieg + 250)) {
            double przed = przed(p, lat, lon, z.lat, z.lon, z.kier);
            double ile = z.typ == Zagrozenia.CZERWONE ? Math.min(300, zasieg) : zasieg;
            if (przed > 5 && przed <= ile && przed < celOdl) { cel = z; celOdl = przed; }
        }
        // 2. początek odcinkowego przed autem (zapowiedź) i wjazd na odcinek
        Zagrozenia.Odcinek celOdc = null; boolean celOdw = false; double odcOdl = Double.MAX_VALUE;
        if (odc == null) for (Zagrozenia.Odcinek s : Zagrozenia.odcinki()) {
            for (int k = 0; k < (s.obie ? 2 : 1); k++) {
                boolean od = k == 1;
                double sLa = od ? s.bLat : s.aLat, sLo = od ? s.bLon : s.aLon, eLa = od ? s.aLat : s.bLat, eLo = od ? s.aLon : s.bLon;
                double dS = Zagrozenia.odl(lat, lon, sLa, sLo);
                if (dS > zasieg + 300) continue;
                float kierOdc = Zagrozenia.namiar(sLa, sLo, eLa, eLo);
                if (dS <= 60 && DrogaPrzed.roznica(kurs, Zagrozenia.namiar(lat, lon, eLa, eLo)) <= 60
                        && Zagrozenia.odl(lat, lon, eLa, eLo) < Zagrozenia.odl(sLa, sLo, eLa, eLo) + 30) {
                    zacznijOdcinek(c, s, od, s.limit, teraz);
                    break;
                }
                double przed = przed(p, lat, lon, sLa, sLo, Float.NaN);
                if (przed > 5 && przed <= zasieg && DrogaPrzed.roznica(kurs, kierOdc) <= 60 && przed < odcOdl) { celOdc = s; celOdw = od; odcOdl = przed; }
            }
            if (odc != null) break;
        }
        if (odc != null) { pokaz(cel != null && celOdl < 300 ? kartaPunktu(c, cel, celOdl, v) : kartaOdcinka(lat, lon, v, teraz)); return; }
        if (celOdc != null && (cel == null || odcOdl < celOdl)) {
            String id = celOdc.id + (celOdw ? "~" : "");
            if (etap(id) == 0) { ustawEtap(id, 1); mow(c, 1, Komunikaty.ODCINEK, "odcinek", Komunikaty.limit(celOdc.limit)); }
            Alert al = new Alert();
            al.typ = 'o'; al.limit = celOdc.limit;
            al.tytul = "Odcinkowy pomiar za " + metry(odcOdl);
            al.opis = (celOdc.limit > 0 ? "ograniczenie " + celOdc.limit + " · " : "") + "jedziesz " + Math.round(v);
            al.alarm = celOdc.limit > 0 && v > celOdc.limit + 3;
            pokaz(al);
            return;
        }
        if (cel != null) { pokaz(kartaPunktu(c, cel, celOdl, v)); return; }
        pokaz(biezacyWynik(teraz));
    }

    /**
     * Ile metrów przed autem leży punkt na jego drodze (−1 = nie na drodze / za autem).
     * Z mapą: do 25 m od osi drogi (40 m na autostradach i krajowych); bez mapy: stożek ±25° i najwyżej 40 m w bok.
     * Kierunek z OSM (gdy jest): urządzenie musi patrzeć wzdłuż drogi (w jedną albo drugą stronę), nie w poprzek.
     */
    static double przed(DrogaPrzed.Sciezka p, double lat, double lon, double zLat, double zLon, float kier) {
        if (p != null) {
            double[] r = DrogaPrzed.rzut(p, zLat, zLon);
            if (r[0] > (r[3] > 0 ? 40 : 25)) return -1;
            if (!Float.isNaN(kier)) { float d = DrogaPrzed.roznica((float) r[2], kier); if (d > 70 && d < 110) return -1; }
            return r[1] < p.dlugosc() - 1 || r[0] < 10 ? r[1] : -1;
        }
        double d = Zagrozenia.odl(lat, lon, zLat, zLon);
        float roz = DrogaPrzed.roznica(kurs, Zagrozenia.namiar(lat, lon, zLat, zLon));
        if (roz > 25 || d * Math.sin(Math.toRadians(roz)) > 40) return -1;
        if (!Float.isNaN(kier)) { float k = DrogaPrzed.roznica(kurs, kier); if (k > 70 && k < 110) return -1; }
        return d * Math.cos(Math.toRadians(roz));
    }

    private static Alert kartaPunktu(Context c, Zagrozenia.Punkt z, double odl, float v) {
        Alert a = new Alert();
        a.limit = z.limit;
        boolean za = z.limit > 0 && v > z.limit + 3;
        if (z.typ == Zagrozenia.CZERWONE) {
            a.typ = 'c';
            a.tytul = "Kamera na czerwonym · " + metry(odl);
            a.opis = "zwolnij przed światłami";
        } else {
            a.typ = z.typ == Zagrozenia.ODCINEK ? 'o' : 'f';
            a.tytul = (z.typ == Zagrozenia.ODCINEK ? "Odcinkowy pomiar · " : "Fotoradar · ") + metry(odl);
            a.opis = (z.limit > 0 ? "ograniczenie " + z.limit + " · " : "") + "jedziesz " + Math.round(v);
            a.alarm = za;
            int e = etap(z.id);
            if (e == 0) {
                ustawEtap(z.id, 1);
                if (z.typ == Zagrozenia.ODCINEK) mow(c, 1, Komunikaty.ODCINEK, "odcinek", Komunikaty.limit(z.limit));
                else mow(c, 1, Komunikaty.GONG, "fotoradar", Komunikaty.limit(z.limit));
            } else if (e == 1 && za && odl <= 250) {
                ustawEtap(z.id, 2);
                mow(c, 2, Komunikaty.ALARM, "zwolnij");
            }
        }
        if (z.typ == Zagrozenia.CZERWONE) ustawEtap(z.id, Math.max(1, etap(z.id)));
        return a;
    }

    // ================================================================== odcinkowy pomiar
    private static void zacznijOdcinek(Context c, Zagrozenia.Odcinek s, boolean od, int limit, long teraz) {
        odc = s; odwr = od; odcT0 = teraz; odcPrzejechane = 0; odcZwolnij = 0; odcPrzekroczona = false;
        odcZnana = Motyw.prefs(c).getFloat("opp_dl_" + s.id + (od ? "~" : ""), 0);
        String id = s.id + (od ? "~" : "");
        if (etap(id) == 0) { ustawEtap(id, 1); mow(c, 1, Komunikaty.ODCINEK, "odcinek", Komunikaty.limit(limit)); }
    }

    private static double[] koniecOdc() { return odwr ? new double[] { odc.aLat, odc.aLon } : new double[] { odc.bLat, odc.bLon }; }
    private static double[] poczatekOdc() { return odwr ? new double[] { odc.bLat, odc.bLon } : new double[] { odc.aLat, odc.aLon }; }

    /** {pozostało m, średnia km/h, maks. km/h na resztę odcinka (∞ = dowolnie; poniżej 30 – praktycznie się nie da), długość m}. */
    static double[] liczOdcinek(double przejechane, double sekundy, double prostaDoKonca, double prostaOdPoczatku, double znanaDlugosc, int limit) {
        double pozostalo;
        if (znanaDlugosc > 0) pozostalo = Math.max(0, znanaDlugosc - przejechane);
        else {
            double k = przejechane > 300 ? Math.max(1.0, Math.min(1.4, przejechane / Math.max(1, prostaOdPoczatku))) : 1.03;
            pozostalo = prostaDoKonca * k;
        }
        double dl = przejechane + pozostalo;
        double sr = sekundy >= 5 ? przejechane / sekundy * 3.6 : 0;
        double maks = Double.NaN;   // bez limitu – nie wiadomo
        if (limit > 0) {
            double budzet = dl / (limit / 3.6) - sekundy;   // ile sekund musi jeszcze trwać przejazd, żeby średnia nie przekroczyła limitu
            maks = budzet > 0 ? pozostalo / budzet * 3.6 : Double.POSITIVE_INFINITY;
        }
        return new double[] { pozostalo, sr, maks, dl };
    }

    private static String kluczDl() { return "opp_dl_" + odc.id + (odwr ? "~" : ""); }

    private static void sledzOdcinek(Context c, double lat, double lon, float v, long teraz) {
        double[] e = koniecOdc(), s = poczatekOdc();
        double doKonca = Zagrozenia.odl(lat, lon, e[0], e[1]), calosc = Zagrozenia.odl(s[0], s[1], e[0], e[1]);
        double sek = (teraz - odcT0) / 1000.0;
        double[] w = liczOdcinek(odcPrzejechane, sek, doKonca, Zagrozenia.odl(s[0], s[1], lat, lon), odcZnana, odc.limit);
        if (doKonca <= 50 || (odcPrzejechane > 200 && doKonca < 120 && v < 5)) {   // koniec odcinka
            boolean ok = odc.limit <= 0 || w[1] <= odc.limit;
            mow(c, 0, Komunikaty.KONIEC, "koniec", odc.limit > 0 ? (ok ? "norma" : "przekroczona") : null);
            if (odcPrzejechane > 0.8 * calosc && odcPrzejechane < 2.5 * calosc) Motyw.prefs(c).edit().putFloat(kluczDl(), (float) odcPrzejechane).apply();
            wynik = new Alert();
            wynik.typ = 'o'; wynik.limit = odc.limit;
            wynik.tytul = "Koniec odcinkowego pomiaru";
            wynik.opis = "średnia " + Math.round(w[1]) + " km/h" + (odc.limit > 0 ? (ok ? " – w normie" : " – przekroczona") : "");
            wynik.alarm = !ok;
            wynikDo = teraz + 8000;
            odc = null;
            return;
        }
        if (doKonca > calosc + 600 || odcPrzejechane > w[3] + 2000 || sek > 2 * 3600) { odc = null; return; }   // zjechał z odcinka
        if (odc.limit > 0 && sek > 20 && w[1] > odc.limit && w[0] > 400 && teraz - odcZwolnij > 45_000) {
            odcZwolnij = teraz;
            String dok = Komunikaty.zwolnijDo(w[2]);
            if (dok != null) mow(c, 2, Komunikaty.ALARM, dok);
            else if (!odcPrzekroczona) { odcPrzekroczona = true; mow(c, 2, Komunikaty.ALARM, "przekroczona"); }
        }
    }

    private static Alert kartaOdcinka(double lat, double lon, float v, long teraz) {
        if (odc == null) return null;
        double[] e = koniecOdc(), s = poczatekOdc();
        double sek = (teraz - odcT0) / 1000.0;
        double[] w = liczOdcinek(odcPrzejechane, sek, Zagrozenia.odl(lat, lon, e[0], e[1]), Zagrozenia.odl(s[0], s[1], lat, lon), odcZnana, odc.limit);
        Alert a = new Alert();
        a.typ = 'o'; a.limit = odc.limit;
        a.tytul = "Odcinkowy · zostało " + metry(w[0]);
        boolean za = odc.limit > 0 && sek >= 5 && w[1] > odc.limit;
        a.opis = (sek >= 5 ? "średnia " + Math.round(w[1]) + " km/h" : "liczę średnią…")
                + (za ? (w[2] >= 30 ? " · jedź maks. " + (int) Math.floor(w[2]) : " · średnia przekroczona") : odc.limit > 0 ? " · limit " + odc.limit : "");
        a.alarm = za;
        return a;
    }

    private static Alert biezacyWynik(long teraz) { return teraz < wynikDo ? wynik : null; }

    static String metry(double m) {
        if (m >= 1000) return String.format(new Locale("pl", "PL"), "%.1f km", m / 1000.0);
        return (Math.round(m / 10.0) * 10) + " m";
    }

    // ================================================================== pamięć ostrzeżeń
    private static int etap(String id) { Integer e = ETAP.get(id); return e == null ? 0 : e; }
    private static void ustawEtap(String id, int e) { ETAP.put(id, e); KIEDY.put(id, android.os.SystemClock.elapsedRealtime()); }
    private static void sprzatnij(long teraz) {
        for (Iterator<Map.Entry<String, Long>> it = KIEDY.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Long> e = it.next();
            if (teraz - e.getValue() > 8 * 60_000L) { ETAP.remove(e.getKey()); it.remove(); }
        }
    }

    private static void mow(Context c, int priorytet, String... el) {
        if (prowadzenie) return;
        Komunikaty.powiedz(c, priorytet, el);
    }

    private static void pokaz(Alert a) {
        long teraz = android.os.SystemClock.elapsedRealtime();
        if (a == null && zgloszenie != null && teraz < koniecZgloszenia) a = zgloszenie;
        if (a == null ? pokazany == null : a.taki(pokazany)) return;
        pokazany = a;
        final Alert x = a;
        UI.post(() -> { Ekran e = ekran; if (e != null) e.alert(x); });
    }

    // ================================================================== zgłoszenie z radia
    /** Fotoradar tutaj (pozycja auta). Komunikat i pigułka „stuknij, żeby cofnąć” na 8 s. */
    static void zglos(Context c, int limitZNawigacji) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        w().post(() -> {
            if (Double.isNaN(ostLat)) { UI.post(() -> { Ekran e = ekran; Alert al = new Alert(); al.typ = 'z'; al.tytul = "Nie znam jeszcze pozycji"; al.opis = "zgłoś, gdy GPS złapie sygnał"; if (e != null) e.alert(al); }); return; }
            String id = Zagrozenia.zglos(a, ostLat, ostLon, kurs, limitZNawigacji);
            Komunikaty.powiedz(a, 1, Komunikaty.ZGLOSZONE, "zgloszony");
            Alert al = new Alert();
            al.typ = 'z'; al.idZgloszenia = id;
            al.tytul = "Fotoradar zgłoszony";
            al.opis = "stuknij, żeby cofnąć";
            zgloszenie = al;
            koniecZgloszenia = android.os.SystemClock.elapsedRealtime() + 8000;
            pokazany = null;
            pokaz(al);
            w().postDelayed(() -> { if (zgloszenie == al) { zgloszenie = null; pokaz(biezacyWynik(android.os.SystemClock.elapsedRealtime())); } }, 8200);
        });
    }

    static void cofnij(Context c, String id) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        w().post(() -> { Zagrozenia.cofnij(a, id); zgloszenie = null; pokazany = null; pokaz(null); });
    }

    static String opis() {
        return "Fotoradary: " + Zagrozenia.ileFotoradarow() + " fotoradarów, " + Zagrozenia.ileOdcinkow() + " odcinkowych, " + Zagrozenia.ileCzerwonych()
                + " kamer na czerwonym; tryb: " + stan + "; odcinkowy w toku: " + (odc != null) + "; komunikaty: " + Komunikaty.zagrane + " (błędy " + Komunikaty.bledy + ")";
    }

    /** Do testów: wyczyść stan. */
    static void reset() { ETAP.clear(); KIEDY.clear(); kurs = Float.NaN; ostLat = Double.NaN; pokazany = null; odc = null; wynik = null; wynikDo = 0; zgloszenie = null; }

    static boolean odcinekTrwa() { return odc != null; }
}
