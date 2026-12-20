package pl.lewym90.x5;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.zip.Inflater;

/** Kilometrówka 1.11: jazda od stuknięcia do stuknięcia albo do zgaszenia, cel z Kalendarza, ulica z mapy, kody QR. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class KilometrowkaTest {
    private Context c;

    @Before public void przygotuj() throws Exception {
        c = RuntimeEnvironment.getApplication();
        Motyw.prefs(c).edit().clear().commit();
        //noinspection ResultOfMethodCallIgnored
        new File(c.getFilesDir(), "kilometrowka.json").delete();
        java.lang.reflect.Field f = Kilometrowka.class.getDeclaredField("wczytany");
        f.setAccessible(true); f.set(null, false);
        Kilometrowka.plan = null;
    }

    private static Location loc(double lat, double lon, float v) {
        Location l = new Location("gps");
        l.setLatitude(lat); l.setLongitude(lon); l.setSpeed(v / 3.6f); l.setAccuracy(5); l.setTime(System.currentTimeMillis());
        return l;
    }

    /** Jazda po prostej: co krok pozycja i metry (jak w Jeździe). */
    private void jedz(double lat0, double lon0, double lat1, double lon1, int kroki) {
        double pla = lat0, plo = lon0;
        for (int i = 1; i <= kroki; i++) {
            double la = lat0 + (lat1 - lat0) * i / kroki, lo = lon0 + (lon1 - lon0) * i / kroki;
            Kilometrowka.pozycja(c, loc(la, lo, 50), 50);
            Kilometrowka.metry(c, Zagrozenia.odl(pla, plo, la, lo));
            pla = la; plo = lo;
        }
    }

    @Test public void jazdaOdStuknieciaDoStuknieciaZCelemZKalendarza() {
        SharedPreferences pr = Motyw.prefs(c);
        pr.edit().putLong("dom_lat", Double.doubleToLongBits(51.2000)).putLong("dom_lon", Double.doubleToLongBits(22.5000)).commit();
        // auto stoi pod domem – GPS zna miejsce, potem stuknięcie teczki
        Kilometrowka.pozycja(c, loc(51.2000, 22.5000, 0), 0);
        assertFalse(Kilometrowka.trwa(c));
        Kilometrowka.zacznij(c);
        assertTrue(Kilometrowka.trwa(c));
        // wpis z Kalendarza za 30 min z adresem
        Dane.Wpis w = new Dane.Wpis();
        w.data = "2026-12-21"; w.start = "10:00"; w.tytul = "Prezentacja mieszkania – Pani Nowak"; w.miejsce = "Dietla 14, Kraków";
        w.startMs = System.currentTimeMillis() + 30 * 60_000L;
        List<Dane.Wpis> plan = new ArrayList<>(); plan.add(w);
        Kilometrowka.plan = plan;
        jedz(51.2000, 22.5000, 51.2900, 22.5000, 100);   // ~10 km na północ
        Kilometrowka.Trasa t = Kilometrowka.zakoncz(c, false);
        assertNotNull(t);
        assertFalse(Kilometrowka.trwa(c));
        assertEquals(10.0, t.km, 0.2);
        assertEquals("Dom", t.skad);
        assertEquals("Dietla 14, Kraków", t.dokad);
        assertEquals("Prezentacja mieszkania – Pani Nowak", t.cel);
        Calendar k = Calendar.getInstance();
        List<Kilometrowka.Trasa> m = Kilometrowka.miesiac(c, k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1);
        assertEquals(1, m.size());
        assertEquals(10.0, Kilometrowka.suma(m), 0.2);
        // kilometry poza jazdą się nie liczą
        jedz(51.2900, 22.5000, 51.3000, 22.5000, 10);
        assertEquals(0, Kilometrowka.kmTeraz(c), 0.001);
    }

    @Test public void zgaszenieAutaKonczyJazdeWMiejscuOstatniegoRuchu() {
        Kilometrowka.pozycja(c, loc(51.0, 22.0, 0), 0);
        Kilometrowka.zacznij(c);
        jedz(51.0, 22.0, 51.02, 22.0, 20);   // ~2,2 km
        Kilometrowka.pozycja(c, loc(51.02, 22.0, 0), 0);   // stoi z pracującym silnikiem
        long ruch = Motyw.prefs(c).getLong("kil_ruch_t", 0);
        assertNull(Kilometrowka.bicie(c));     // radio żyje – jazda trwa
        assertTrue(Kilometrowka.trwa(c));
        // radio zgasło: ostatnie bicie 5 min temu
        Motyw.prefs(c).edit().putLong("kil_bicie", System.currentTimeMillis() - 300_000L).commit();
        Kilometrowka.Trasa t = Kilometrowka.bicie(c);
        assertNotNull(t);
        assertFalse(Kilometrowka.trwa(c));
        assertEquals("zgaszenie", t.jak);
        assertEquals(2.2, t.km, 0.15);
        assertEquals(51.02, t.kLat, 0.001);
        assertTrue(Math.abs(t.koniec - ruch) < 2000);
    }

    @Test public void przypadkoweStukniecieNicNieZapisuje() {
        Kilometrowka.pozycja(c, loc(51.0, 22.0, 0), 0);
        Kilometrowka.zacznij(c);
        assertNull(Kilometrowka.zakoncz(c, false));
        assertFalse(Kilometrowka.trwa(c));
        assertTrue(Kilometrowka.wszystkie(c).isEmpty());
    }

    @Test public void startZanimGpsZlapieLiczyOdMiejscaPostoju() throws Exception {
        // ostatnie miejsce sprzed zgaszenia, GPS jeszcze nie ma fixa po odpaleniu
        SharedPreferences.Editor e = Motyw.prefs(c).edit();
        e.putLong("ost_lat", Double.doubleToLongBits(51.0)).putLong("ost_lon", Double.doubleToLongBits(22.0)).putLong("ost_t", System.currentTimeMillis() - 3_600_000L).commit();
        java.lang.reflect.Field f = Kilometrowka.class.getDeclaredField("wczytany");
        f.setAccessible(true); f.set(null, false);
        Kilometrowka.zacznij(c);
        // pierwszy fix 900 m dalej
        Kilometrowka.pozycja(c, loc(51.0081, 22.0, 40), 40);
        assertEquals(0.9, Kilometrowka.kmTeraz(c), 0.05);
        jedz(51.0081, 22.0, 51.0261, 22.0, 20);   // + 2 km
        Kilometrowka.Trasa t = Kilometrowka.zakoncz(c, false);
        assertEquals(2.9, t.km, 0.1);
        assertEquals(51.0, t.sLat, 1e-6);
    }

    @Test public void wpisZKalendarzaTylkoWOknieCzasu() {
        long przyjazd = 1_800_000_000_000L;
        List<Dane.Wpis> plan = new ArrayList<>();
        String[] tyt = { "za wcześnie", "pasuje", "za późno", "cały dzień" };
        long[] start = { przyjazd - 60 * 60_000L, przyjazd + 20 * 60_000L, przyjazd + 120 * 60_000L, przyjazd };
        for (int i = 0; i < 4; i++) {
            Dane.Wpis w = new Dane.Wpis();
            w.tytul = tyt[i]; w.startMs = start[i]; w.start = i == 3 ? "" : "10:00"; w.calyDzien = i == 3;
            plan.add(w);
        }
        assertEquals("pasuje", Kilometrowka.wpisDla(plan, przyjazd).tytul);
        plan.remove(1);
        assertNull(Kilometrowka.wpisDla(plan, przyjazd));
    }

    @Test public void ulicaZMapyWRadiu() throws Exception {
        File mp = MapaOffline.plik(c);
        try (java.io.InputStream in = getClass().getResourceAsStream("/mapa-test.mbtiles"); java.io.FileOutputStream out = new java.io.FileOutputStream(mp)) {
            byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        MapaOffline.odswiez();
        // Lublin, Stare Miasto – ulica Grodzka (punkt przy niej)
        String u = Kilometrowka.ulica(c, 51.24872, 22.56795);
        assertNotNull(u);
        assertFalse(u.isEmpty());
        System.out.println("ULICA: " + u);
        // poza mapą – nic
        assertNull(Kilometrowka.ulica(c, 50.0, 19.0));
    }

    @Test public void kodyQrSkladajaSieZPowrotem() throws Exception {
        Motyw.prefs(c).edit().putString("kil_nr", "LU 12345").putString("kil_kier", "Jan Kowalski").putLong("kil_licznik", 287450).putLong("kil_licznik_t", 1_798_000_000_000L).commit();
        List<Kilometrowka.Trasa> w = new ArrayList<>();
        Calendar k = Calendar.getInstance();
        k.set(2026, Calendar.DECEMBER, 1, 8, 0, 0);
        String[] ulice = { "Dietla 14, Kraków", "Wielicka 120, Kraków", "Krakowska 7, Wieliczka", "Bronowicka 33, Kraków", "Dom" };
        for (int i = 0; i < 60; i++) {
            Kilometrowka.Trasa t = new Kilometrowka.Trasa();
            t.start = k.getTimeInMillis() + i * 4L * 3_600_000L; t.koniec = t.start + 1_800_000L;
            t.sLat = 50.05 + i * 0.001; t.sLon = 19.94; t.kLat = 50.06; t.kLon = 19.95 + i * 0.001;
            t.km = 3 + (i % 17) * 1.3; t.skad = ulice[i % 5]; t.dokad = ulice[(i + 2) % 5]; t.cel = i % 3 == 0 ? "Prezentacja mieszkania – klient " + i : "";
            w.add(t);
        }
        Kilometrowka.zapisz(c, w);
        String json = Kilometrowka.eksport(c, 2026, 12);
        JSONObject j = new JSONObject(json);
        assertEquals("LU 12345", j.getString("nr"));
        assertEquals(60, j.getJSONArray("t").length());
        List<String> kody = Kilometrowka.kody(json);
        System.out.println("KODY: " + kody.size() + " (json " + json.length() + " znaków)");
        System.out.println("KOD1: " + kody.get(0).substring(0, 80));
        // telefon: kawałki w dowolnej kolejności → całość
        String[] kaw = new String[kody.size()];
        String zestaw = null;
        for (int i = kody.size() - 1; i >= 0; i--) {
            String u = kody.get(i);
            assertTrue(u.startsWith(Kilometrowka.ADRES + "#km="));
            assertTrue(u.length() < Kilometrowka.ADRES.length() + Kilometrowka.KAWALEK + 30);
            String[] cz = u.substring(u.indexOf("#km=") + 4).split("\\.", 4);
            if (zestaw == null) zestaw = cz[0]; else assertEquals(zestaw, cz[0]);
            assertEquals(kody.size(), Integer.parseInt(cz[2]));
            kaw[Integer.parseInt(cz[1]) - 1] = cz[3];
        }
        byte[] z = Base64.decode(String.join("", kaw), Base64.URL_SAFE | Base64.NO_PADDING);
        Inflater inf = new Inflater(true);
        inf.setInput(z);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!inf.finished()) { int n = inf.inflate(buf); if (n == 0 && inf.needsInput()) break; o.write(buf, 0, n); }
        assertEquals(json, o.toString("UTF-8"));
        // próbka do testu strony w telefonie
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/kilometrowka-kody.txt")) { for (String u : kody) { f.write(u); f.write('\n'); } }
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/kilometrowka-json.txt")) { f.write(json); }
        JSONArray r = j.getJSONArray("t").getJSONArray(0);
        assertEquals(10, r.length());
    }
}
