package pl.lewym90.x5;

import android.content.Context;
import android.location.Location;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Komputer: jazda z GPS, zasięg i spalanie, serwis, statystyki, wykrywanie tankowania i zapis po zgaszeniu radia. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class KomputerTest {
    private Context c;
    private long t;
    private double lat = 51.2, lon = 22.5;

    @Before public void czysto() {
        c = RuntimeEnvironment.getApplication();
        for (String n : new String[] { "komputer.json", "komputer-stan.json" }) new File(c.getFilesDir(), n).delete();
        Komputer.odNowa(); Punkty.ustawStacje(null);
        Calendar k = Calendar.getInstance(); k.set(2026, Calendar.DECEMBER, 22, 10, 0, 0); t = k.getTimeInMillis();
    }
    @After public void sprzatnij() { Komputer.odNowa(); Punkty.ustawStacje(null); }

    /** sek sekund jazdy na północ z prędkością v. */
    private void jedz(int sek, float v) { for (int i = 0; i < sek; i++) { t += 1000; double m = v / 3.6; if (v >= 3) lat += m / 111195; poz(v, v >= 3 ? m : 0); } }
    private void poz(float v, double m) { Location l = new Location("gps"); l.setLatitude(lat); l.setLongitude(lon); l.setTime(t); Komputer.pozycja(c, l, v, m); }
    /** Zgaszenie: radio traci pamięć, czyta z dysku. */
    private void zgas(long ms) { t += ms; Komputer.odNowa(); }

    @Test public void jazdaLiczyDystansCzasSredniaIPostoj() {
        jedz(30, 0);                      // stoi z włączonym radiem, zanim ruszy – nie liczy się do jazdy
        jedz(1800, 72);                   // 36 km
        jedz(300, 0);                     // 5 min postoju
        jedz(600, 36);                    // 6 km
        Komputer.Etap e = Komputer.etap(c, 0);
        assertEquals(42, e.km, 0.05); assertEquals(2700, e.sek, 5); assertEquals(300, e.postoj, 3); assertEquals(72, e.maks, 0.1);
    }

    @Test public void krotkiPostojNieDzieliJazdyDlugiTak() {
        jedz(600, 60);
        double km = Komputer.etap(c, 0).km;
        jedz(1, 0); zgas(8 * 60_000L); jedz(60, 60);
        assertEquals(km + 1, Komputer.etap(c, 0).km, 0.05);
        assertEquals(662, Komputer.etap(c, 0).sek, 4);          // 8 min zgaszonego silnika nie jest czasem jazdy
        jedz(1, 0); zgas(3 * 3600_000L); jedz(60, 60);
        assertEquals(1, Komputer.etap(c, 0).km, 0.05);
        assertEquals(12, Komputer.statystyki(c, 0, t).suma, 0.1);   // dzień zbiera wszystko
        assertEquals(11, Komputer.statystyki(c, 0, t).naj, 0.1);
    }

    @Test public void kilometryPrzedZlapaniemGpsITunel() {
        jedz(60, 60); jedz(1, 0);
        double km = Komputer.etap(c, 0).km;
        zgas(120_000); lat += 200 / 111195.0; poz(40, 0);
        assertEquals(km + 0.2, Komputer.etap(c, 0).km, 0.01);
        long s = Komputer.etap(c, 0).sek;
        t += 60_000; lat += 1000 / 111195.0; poz(60, 1000);        // minuta w tunelu
        assertEquals(s + 60, Komputer.etap(c, 0).sek, 1);
    }

    @Test public void setka() {
        jedz(5, 0);
        double a = 100 / 10.4;                                      // równo 100 km/h w 10,4 s, start 0,3 s po pomiarze
        for (int i = 1; i <= 14; i++) { t += 1000; poz((float) Math.min(140, Math.max(0, (i - 0.3) * a)), 5); }
        assertEquals(10.4, Komputer.ost100, 0.25);
        double byl = Komputer.naj100;
        jedz(5, 0); for (int i = 1; i <= 60; i++) { t += 1000; poz(i * 2.5f > 60 && i < 40 ? 60 : i * 2.5f, 5); }   // spokojna jazda – to nie jest pomiar
        assertEquals(byl, Komputer.naj100, 0.001);
    }

    private Komputer.Tank tank(int dzien, double l, double cena, double km, boolean p) { Komputer.Tank x = new Komputer.Tank(); x.t = t - (100 - dzien) * 86_400_000L; x.l = l; x.cena = cena; x.km = km; x.pelno = p; return x; }

    @Test public void spalanieIZasieg() {
        List<Komputer.Tank> l = new ArrayList<>();
        assertEquals(-1, Komputer.wBaku(l, 0), 0);
        l.add(tank(1, 80, 7.5, 240000, true)); assertEquals(0, Komputer.spalanie(l), 0); assertEquals(-1, Komputer.wBaku(l, 240100), 0);
        l.add(tank(9, 20, 7.6, 240300, false)); l.add(tank(20, 50, 7.4, 240700, true));
        assertEquals(10, Komputer.spalanie(l), 1e-6);               // (20 + 50) l na 700 km
        assertEquals(73, Komputer.wBaku(l, 240900), 1e-6);          // 93 − 20
        l.add(tank(30, 30, 7.4, 241300, false));                    // 93 − 60 + 30
        assertEquals(53, Komputer.wBaku(l, 241400), 1e-6);
        l.add(tank(40, 70, 7.4, 244300, true));                     // zapomniane tankowanie: 2,8 l/100 – nie psuje średniej
        assertEquals(10, Komputer.spalanie(l), 1e-6);
    }

    @Test public void licznikIdzieZGpsIWykrywaPomylki() {
        assertEquals(-1, Komputer.przebieg(c), 0);
        Komputer.Tank a = tank(100, 70, 7.62, 240700, true);
        assertNull(Komputer.sprawdz(c, a, null));
        Komputer.zapiszTank(c, a, null);
        jedz(3600, 100); jedz(1, 0); zgas(5 * 3600_000L);
        assertEquals(240800, Komputer.przebieg(c), 0.5);
        assertEquals(100, Komputer.etap(c, 2).km, 0.5);
        Komputer.Tank b = tank(100, 12, 7.5, 240795, true); b.t = t;
        assertNull(Komputer.sprawdz(c, b, null));
        b.km = 240600; assertTrue(Komputer.sprawdz(c, b, null).contains("cofnąć"));
        b.km = 248000; assertTrue(Komputer.sprawdz(c, b, null).contains("GPS"));
        b.km = 240800; b.cena = 76.2; assertNotNull(Komputer.sprawdz(c, b, null));
        b.cena = 7.62; b.l = 170; assertNotNull(Komputer.sprawdz(c, b, null));
        assertEquals(533.40, Komputer.tankowania(c).get(0).razem(), 0.001);
    }

    private void stacjaObok() throws Exception {
        Punkty.ustawStacje(Punkty.rozpakuj(new org.json.JSONObject("{n:['Orlen'],a:['Kraśnicka 5, Lublin'],h:[''],la:[" + Math.round(lat * 1e5 + 30) + "],lo:[" + Math.round(lon * 1e5) + "],ni:[0],ai:[0],hi:[0],f:[0]}")));
    }

    @Test public void tankujeszPoMinucieAlboPoOdpaleniu() throws Exception {
        jedz(120, 50); stacjaObok();
        jedz(30, 0); assertNull(Komputer.naStacji());
        jedz(40, 0); assertNotNull(Komputer.naStacji()); assertFalse(Komputer.naStacji().poPrzerwie);
        jedz(10, 40); assertNull(Komputer.naStacji());              // odjechał bez tankowania
        // zgaszony silnik po 10 s postoju, odpalenie po 6 min
        jedz(200, 50); stacjaObok(); jedz(10, 0); assertNull(Komputer.naStacji());
        zgas(6 * 60_000L); stacjaObok(); lat += 60 / 111195.0; poz(20, 0);
        assertNotNull(Komputer.naStacji()); assertTrue(Komputer.naStacji().poPrzerwie);
        jedz(60, 50); assertNotNull(Komputer.naStacji());           // po ruszeniu jest jeszcze chwila na zapisanie
        Komputer.Tank n = tank(100, 70, 7.62, 240700, true);
        Komputer.zapiszTank(c, n, null);
        assertNull(Komputer.naStacji()); assertEquals("Orlen, Kraśnicka 5, Lublin", n.gdzie);
    }

    @Test public void postojNaNocPrzyStacjiNiePytaIDwaRazyNieTeZ() throws Exception {
        jedz(120, 50); stacjaObok(); jedz(10, 0);
        zgas(9 * 3600_000L); stacjaObok(); poz(0, 0); jedz(5, 0);
        assertNull(Komputer.naStacji());
        double la0 = lat;
        for (int i = 0; i < 2; i++) { jedz(120, 50); lat = la0; stacjaObokStala(la0); jedz(70, 0); assertNotNull("raz " + i, Komputer.naStacji()); Komputer.zalatwione(c, true); jedz(120, 50); }
        lat = la0; jedz(90, 0); assertNull(Komputer.naStacji());
    }
    private void stacjaObokStala(double la) throws Exception { double z = lat; lat = la; stacjaObok(); lat = z; }

    @Test public void serwisTerminy() {
        long d = 86_400_000L;
        Komputer.Serwis o = Komputer.nowy("olej", "Olej", Komputer.KM, 15000, 12);
        assertFalse(o.ustawiony()); assertEquals("wpisz", Komputer.termin(o, 240700, t).kiedy);
        o.ostKm = 227500; o.ostT = t - 60 * d;
        Komputer.Termin w = Komputer.termin(o, 240700, t); assertEquals("za 1 800 km", w.kiedy); assertEquals(1, w.alarm);
        assertEquals("spóźnione 200 km", Komputer.termin(o, 242700, t).kiedy); assertEquals(2, Komputer.termin(o, 242700, t).alarm);
        o.ostT = t - 350 * d; o.ostKm = 238000; assertEquals("za 15 dni", Komputer.termin(o, 240700, t).kiedy);   // liczy się to, co wcześniej
        Komputer.Serwis p = Komputer.nowy("p", "Przegląd", Komputer.DATA, 0, 12); p.doT = t + 74 * d;
        assertEquals("za 74 dni", Komputer.termin(p, -1, t).kiedy); p.doT = t - d; assertEquals("po terminie", Komputer.termin(p, -1, t).kiedy); p.doT = t + 1000; assertEquals("dzisiaj", Komputer.termin(p, -1, t).kiedy);
        Komputer.Serwis h = Komputer.nowy("h", "Płyn", Komputer.KM, 0, 24); h.ostT = Komputer.plusMies(t, -15); assertEquals("za 9 miesięcy", Komputer.termin(h, 240700, t).kiedy);
        Komputer.Serwis z = Komputer.nowy("z", "Opony", Komputer.OPONY, 0, 0); z.zimowe = true; z.ostT = t - 43 * d;
        assertEquals("letnie w marcu", Komputer.termin(z, -1, t).kiedy); assertEquals(0, Komputer.termin(z, -1, t).alarm);
        assertEquals("czas na letnie", Komputer.termin(z, -1, t + 95 * d).kiedy);
        Komputer.zrobione(c, z, -1, t, 200); assertFalse(z.zimowe);
        assertEquals("2 miesiące", 2 + " " + Komputer.odmiana(2, "miesiąc", "miesiące", "miesięcy")); assertEquals("miesięcy", Komputer.odmiana(12, "miesiąc", "miesiące", "miesięcy"));
    }

    @Test public void statystykiIZapisPrzezywajaZgaszenie() {
        jedz(3600, 60); jedz(1, 0);
        t += 86_400_000L; jedz(1800, 60); jedz(1, 0);
        Komputer.Tank n = tank(100, 70, 7.62, 240700, true); n.t = t; Komputer.zapiszTank(c, n, null);
        Komputer.koszt(c, t, "serwis", "Olej", 450); Komputer.koszt(c, t, "oplaty", "OC", 800);
        zgas(1000);
        Komputer.Stat s = Komputer.statystyki(c, 1, t);
        assertEquals(90, s.suma, 0.2); assertEquals(60, s.naj, 0.2); assertEquals(533.4, s.paliwo, 0.01); assertEquals(450, s.serwis, 0); assertEquals(800, s.oplaty, 0);
        assertEquals(90, s.km[11], 0.2); assertEquals(11, s.teraz); assertEquals(12, s.et.length);
        assertEquals(31, Komputer.statystyki(c, 0, t).km.length); assertEquals(6, Komputer.statystyki(c, 2, t).km.length);
        assertEquals(1, Komputer.tankowania(c).size()); assertEquals(6, Komputer.serwis(c).size());
    }

    @Test public void wysokoscNadPoziomemMorza() {
        Komputer.wysokosc = Double.NaN;
        Komputer.nmea("$GPGSV,3,1,11"); assertTrue(Double.isNaN(Komputer.wysokosc));
        Komputer.nmea("$GNGGA,101530.00,5114.4,N,02234.1,E,1,09,0.9,197.4,M,33.1,M,,*5C"); assertEquals(197.4, Komputer.wysokosc, 0.001);
        Komputer.wysokosc = Double.NaN;
    }

    @Test public void eksportNaTelefon() throws Exception {
        Motyw.prefs(c).edit().putString("kil_nr", "LU 12345").commit();
        assertEquals(0, Komputer.doWyslania(c)[0]);
        for (int i = 0; i < 60; i++) { Komputer.Tank n = new Komputer.Tank(); n.t = t - (60 - i) * 6L * 86_400_000L; n.l = 58 + i % 13 * 1.17; n.cena = 7.09 + i % 9 * 0.07; n.km = 210000 + i * 690; n.pelno = i % 11 != 5; n.gdzie = i % 3 == 0 ? "Orlen, Kraśnicka 5, Lublin" : i % 3 == 1 ? "BP, al. Solidarności 12, Lublin" : ""; Komputer.zapiszTank(c, n, null); }
        Komputer.zrobione(c, Komputer.serwis(c).get(0), 250000, t, 640.5);
        for (Komputer.Serwis x : Komputer.serwis(c)) if (x.id.equals("oc")) Komputer.zrobione(c, x, -1, t + 300L * 86_400_000L, 940);
        for (Komputer.Serwis x : Komputer.serwis(c)) { if (x.id.equals("opony")) { x.zimowe = true; x.ostT = t; Komputer.zapiszSerwis(c, x); } if (x.id.equals("fpaliwa")) { x.ostKm = 231000; Komputer.zapiszSerwis(c, x); } }
        Komputer.koszt(c, t, "serwis", "Opony", 160); Komputer.koszt(c, t, "serwis", "Opony", 160);
        zgas(1000);   // km przy wydatku przeżywa zgaszenie radia
        assertEquals(60, Komputer.doWyslania(c)[0]); assertEquals(4, Komputer.doWyslania(c)[1]); assertEquals(4, Komputer.doWyslania(c)[2]);
        String js = Komputer.eksport(c);
        org.json.JSONObject j = new org.json.JSONObject(js);
        assertEquals("LU 12345", j.getString("nr")); assertEquals(1, j.getInt("k"));
        assertEquals(5800, j.getJSONArray("f").getJSONArray(0).getInt(1)); assertEquals(7090, j.getJSONArray("f").getJSONArray(0).getInt(2)); assertEquals(0, j.getJSONArray("f").getJSONArray(5).getInt(4));
        assertEquals(250000, j.getJSONArray("w").getJSONArray(0).getInt(4)); assertEquals(1, j.getJSONArray("w").getJSONArray(1).getInt(1));
        java.util.Map<String, org.json.JSONArray> te = new java.util.HashMap<>();
        for (int i = 0; i < 4; i++) te.put(j.getJSONArray("s").getJSONArray(i).getString(0), j.getJSONArray("s").getJSONArray(i));
        assertEquals(265000, te.get("olej").getInt(3)); assertEquals("2027-12-22", Komputer.data(te.get("olej").getLong(2) * 1000));
        assertEquals("2027-10-18", Komputer.data(te.get("oc").getLong(2) * 1000)); assertEquals("2027-03-20", Komputer.data(te.get("opony").getLong(2) * 1000));
        assertEquals("Zmiana opon na letnie", te.get("opony").getString(1)); assertEquals(261000, te.get("fpaliwa").getInt(3)); assertEquals(0, te.get("fpaliwa").getLong(2));
        java.util.List<String> kody = Kilometrowka.kody(js);
        System.out.println("KODY KOMPUTERA: " + kody.size());
        assertTrue(kody.size() <= 5);
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/komputer-kody.txt")) { for (String u : kody) { f.write(u); f.write('\n'); } }
    }

    @Test public void klawiatura() {
        KomputerEkran.Pole p = new KomputerEkran.Pole("Cena", "zł", KomputerEkran.Pole.ULAMEK, "7,55", false);
        for (String k : "7 , 6 2 9".split(" ")) p.klawisz(k); assertEquals("7,62", p.widac()); assertEquals(7.62, p.liczba(), 1e-9);
        KomputerEkran.Pole d = new KomputerEkran.Pole("Data", "", KomputerEkran.Pole.DATA, "", false);
        for (String k : "3 1 0 2 2 0 2 7".split(" ")) d.klawisz(k); assertEquals("31.02.2027", d.widac()); assertFalse(d.dobre());
        d.swieze = true; for (String k : "0 6 0 3 2 0 2 7".split(" ")) d.klawisz(k); assertTrue(d.dobre()); assertEquals("6 marca 2027", Komputer.dataSlownie(d.czas()));
        KomputerEkran.Pole km = new KomputerEkran.Pole("km", "km", KomputerEkran.Pole.CALA, "240700", false); km.swieze = false; km.klawisz("<"); assertEquals("24 070", km.widac());
    }
}
