package pl.lewym90.x5;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** Fotoradary 1.10: scalanie źródeł, droga przed autem z mapy, kierunek bez mapy, odcinkowy pomiar, ostrzeżenia na ekranie. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class FotoradaryTest {
    private Context c;
    private final List<Fotoradary.Alert> alerty = new ArrayList<>();

    @Before public void przygotuj() {
        c = RuntimeEnvironment.getApplication();
        Fotoradary.reset();
        alerty.clear();
        Fotoradary.ekran = alerty::add;
        Fotoradary.prowadzenie = false;
    }

    @After public void sprzatnij() throws Exception { Zagrozenia.ustawDoTestu(new JSONObject[0], null, null); Fotoradary.ekran = null; Fotoradary.reset(); }

    private static JSONObject kamera(String id, String typ, double lat, double lng, Integer limit, String zr) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("type", typ).put("lat", lat).put("lng", lng).put("source", zr);
        o.put("limit", limit == null ? JSONObject.NULL : limit);
        return o;
    }

    private static JSONObject warstwa(JSONArray kam, JSONArray odc) throws Exception {
        return new JSONObject().put("cameras", kam == null ? new JSONArray() : kam).put("sections", odc == null ? new JSONArray() : odc);
    }

    @Test public void scalanieZrodelJakWNawigacji() throws Exception {
        JSONObject osm = warstwa(new JSONArray()
                .put(kamera("osm:1", "camera", 51.0, 22.0, null, "osm"))
                .put(kamera("osm:2", "redlight", 51.0003, 22.0, null, "osm")), null);
        JSONObject gitd = warstwa(new JSONArray()
                .put(kamera("gitd:1", "camera", 51.0005, 22.0004, 70, "gitd"))          // ~65 m od osm:1 – ten sam fotoradar
                .put(kamera("gitd:2", "camera", 51.01, 22.0, 50, "gitd")),
                new JSONArray().put(new JSONObject().put("id", "gitd:s1").put("type", "section").put("start", new JSONArray().put(22.1).put(51.1))
                        .put("end", new JSONArray().put(22.15).put(51.12)).put("limit", 100).put("source", "gitd")));
        JSONObject osm2 = warstwa(null, new JSONArray().put(new JSONObject().put("id", "osm:r1").put("type", "section")
                .put("start", new JSONArray().put(22.1502).put(51.1201)).put("end", new JSONArray().put(22.1001).put(51.1001)).put("limit", JSONObject.NULL).put("source", "osm")));
        JSONObject local = new JSONObject().put("suppress", new JSONArray().put("gitd:2")).put("cameras", new JSONArray()).put("sections", new JSONArray());
        JSONArray zg = new JSONArray().put(new JSONObject().put("id", "x5:1").put("type", "camera").put("lat", 50.0).put("lng", 20.0).put("t", 5));
        Zagrozenia.ustawDoTestu(new JSONObject[] { osm, gitd, osm2 }, local, zg);
        assertEquals("osm:1 + gitd:1 to jeden fotoradar, gitd:2 wyciszony, zgłoszenie z radia", 2, Zagrozenia.ileFotoradarow());
        assertEquals(1, Zagrozenia.ileCzerwonych());
        assertEquals("odcinek z OSM w drugą stronę to ten sam co z GITD (GITD mierzy w obie strony)", 1, Zagrozenia.ileOdcinkow());
        List<Zagrozenia.Punkt> b = Zagrozenia.wPoblizu(51.0, 22.0, 200);
        Zagrozenia.Punkt f = null;
        for (Zagrozenia.Punkt p : b) if (p.typ == Zagrozenia.FOTORADAR) f = p;
        assertNotNull(f);
        assertEquals("limit dopełniony z GITD", 70, f.limit);
    }

    // ------------------------------------------------------------------ droga przed autem
    private static DrogaPrzed.Linia linia(double... latLon) {
        DrogaPrzed.Linia l = new DrogaPrzed.Linia();
        int n = latLon.length / 2;
        l.x = new double[n]; l.y = new double[n];
        for (int i = 0; i < n; i++) { l.y[i] = DrogaPrzed.my(latLon[2 * i]); l.x[i] = DrogaPrzed.mx(latLon[2 * i + 1]); }
        l.ramka();
        return l;
    }

    @Test public void drogaPrzedAutemZMapy() {
        List<DrogaPrzed.Linia> d = new ArrayList<>();
        d.add(linia(51.0, 21.99, 51.0, 22.01));                     // droga na wschód…
        d.add(linia(51.0, 22.01, 51.0005, 22.03));                  // …dalej lekko w lewo (inny kawałek, np. kafel obok)
        d.add(linia(51.0, 22.005, 51.01, 22.005));                  // boczna na północ
        d.add(linia(51.0009, 21.99, 51.0009, 22.03));               // równoległa 100 m dalej
        DrogaPrzed.Sciezka p = DrogaPrzed.sciezka(d, 51.0, 22.001, 90, 1500);
        assertNotNull(p);
        assertTrue("droga idzie dalej przez łączenie: " + p.dlugosc(), p.dlugosc() > 1400);
        Fotoradary.reset();
        // na drodze, 10 m z boku – ok. 490 m przed autem
        double przed = Fotoradary.przed(p, 51.0, 22.001, 51.00009, 22.008, Float.NaN);
        assertTrue("fotoradar na drodze: " + przed, przed > 450 && przed < 530);
        // za łączeniem kawałków drogi (ok. 1,3 km)
        assertTrue(Fotoradary.przed(p, 51.0, 22.001, 51.00009, 22.0185, Float.NaN) > 1200);
        // na bocznej i na równoległej – nie
        assertEquals(-1, Fotoradary.przed(p, 51.0, 22.001, 51.002, 22.005, Float.NaN), 0.01);
        assertEquals(-1, Fotoradary.przed(p, 51.0, 22.001, 51.0009, 22.008, Float.NaN), 0.01);
        // kierunek z OSM w poprzek drogi – nie
        assertEquals(-1, Fotoradary.przed(p, 51.0, 22.001, 51.00009, 22.008, 0f), 0.01);
        // jadąc na zachód fotoradar jest za autem
        DrogaPrzed.Sciezka w = DrogaPrzed.sciezka(d, 51.0, 22.001, 270, 1000);
        assertNotNull(w);
        assertTrue(Fotoradary.przed(w, 51.0, 22.001, 51.00009, 22.008, Float.NaN) < 0);
        // auto nie na drodze (parking 200 m obok) – brak drogi, ostrzeganie po kierunku
        assertNull(DrogaPrzed.sciezka(d, 51.0035, 22.02, 90, 1000));
    }

    @Test public void odcinkowyLiczy() {
        // znana długość 5 km, 2 km w 60 s (120 km/h), limit 100: na resztę maks. 90 km/h
        double[] w = Fotoradary.liczOdcinek(2000, 60, 2900, 2000, 5000, 100);
        assertEquals(3000, w[0], 0.1);
        assertEquals(120, w[1], 0.1);
        assertEquals(90, w[2], 0.1);
        // bez znanej długości: z linii prostej i krętości tego, co już przejechane
        double[] b = Fotoradary.liczOdcinek(1000, 40, 2000, 950, 0, 70);
        assertTrue(b[0] > 2000 && b[0] < 2200);
        assertEquals("szybko przez 4 km z 5 – na resztę 45", 45, Fotoradary.liczOdcinek(4000, 100, 900, 3900, 5000, 100)[2], 0.1);
        assertTrue("100 m przed końcem po bardzo szybkiej jeździe – już się nie da", Fotoradary.liczOdcinek(4900, 120, 100, 4800, 5000, 100)[2] < 30);
        assertTrue("wolno – na resztę dowolnie", Double.isInfinite(Fotoradary.liczOdcinek(2000, 200, 2900, 2000, 5000, 100)[2]));
        assertEquals("do80", Komunikaty.zwolnijDo(87.9));
        assertNull(Komunikaty.zwolnijDo(25));
        assertEquals("do130", Komunikaty.zwolnijDo(131));
        assertNull("bez sensu mówić „zwolnij do 150”", Komunikaty.zwolnijDo(160));
        assertEquals("lim50", Komunikaty.limit(50));
        assertNull(Komunikaty.limit(45));
    }

    @Test public void ostrzezeniaBezMapy() throws Exception {
        Zagrozenia.ustawDoTestu(new JSONObject[] { warstwa(new JSONArray()
                .put(kamera("f1", "camera", 51.0, 22.007, 50, "gitd"))
                .put(kamera("c1", "redlight", 51.0, 22.02, null, "gitd")), null) }, null, null);
        // jedzie na wschód 63 km/h, fotoradar ~420 m przed autem (mapy w teście brak – po kierunku)
        Fotoradary.przetworz(c, 51.0, 22.001, 90, 63, true);
        ShadowLooper.idleMainLooper();
        Fotoradary.Alert a = alerty.get(alerty.size() - 1);
        assertNotNull(a);
        assertEquals('f', a.typ);
        assertEquals(50, a.limit);
        assertTrue(a.tytul, a.tytul.startsWith("Fotoradar · "));
        assertTrue("za szybko", a.alarm);
        // jedzie na zachód – nic przed autem
        Fotoradary.przetworz(c, 51.0, 22.001, 270, 63, true);
        ShadowLooper.idleMainLooper();
        assertNull(alerty.get(alerty.size() - 1));
        // kamera na czerwonym 300 m przed – sama pigułka
        Fotoradary.przetworz(c, 51.0, 22.016, 90, 45, true);
        ShadowLooper.idleMainLooper();
        assertEquals('c', alerty.get(alerty.size() - 1).typ);
    }

    @Test public void odcinkowyNaEkranie() throws Exception {
        Zagrozenia.ustawDoTestu(new JSONObject[] { warstwa(null, new JSONArray().put(new JSONObject().put("id", "s1").put("type", "section")
                .put("start", new JSONArray().put(22.0).put(51.0)).put("end", new JSONArray().put(22.06).put(51.0)).put("limit", 100).put("source", "osm"))) }, null, null);
        // zapowiedź przed początkiem
        Fotoradary.przetworz(c, 51.0, 21.995, 90, 100, true);
        ShadowLooper.idleMainLooper();
        assertTrue(alerty.get(alerty.size() - 1).tytul.startsWith("Odcinkowy pomiar za"));
        // wjazd i jazda 120 km/h przez ~2 km
        long t0 = System.currentTimeMillis();
        Fotoradary.przetworz(c, 51.0, 22.0002, 90, 120, true);
        assertTrue(Fotoradary.odcinekTrwa());
        for (int i = 1; i <= 60; i++) {
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1));
            Fotoradary.przetworz(c, 51.0, 22.0002 + i * 0.000475, 90, 120, true);
        }
        ShadowLooper.idleMainLooper();
        Fotoradary.Alert a = alerty.get(alerty.size() - 1);
        assertTrue(a.tytul, a.tytul.startsWith("Odcinkowy · zostało"));
        assertTrue(a.opis, a.opis.contains("średnia"));
    }
}
