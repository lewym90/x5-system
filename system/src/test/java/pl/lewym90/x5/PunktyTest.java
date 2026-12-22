package pl.lewym90.x5;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Miejsca „W pobliżu” i słownik dowolnych słów: te same zdania i dane co w testach nawigacji (test/punkty.test.mjs). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class PunktyTest {
    static byte[] plik(String n) throws Exception {
        try (InputStream in = PunktyTest.class.getResourceAsStream("/punkty/" + n)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192];
            for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k);
            return o.toByteArray();
        }
    }
    static JSONObject json(String n) throws Exception { return new JSONObject(new String(plik(n), StandardCharsets.UTF_8)); }

    /** Okolice Lublina ze wszystkich kategorii do pamięci radia. */
    static void wgraj(android.content.Context c) throws Exception {
        JSONObject k = json("index.json").getJSONObject("kat");
        for (Iterator<String> i = k.keys(); i.hasNext(); ) { String id = i.next(); java.nio.file.Files.write(new File(Punkty.katalog(c), id + ".json").toPath(), plik(id + ".json")); }
        java.nio.file.Files.write(new File(Punkty.katalog(c), "index.json").toPath(), plik("index.json"));
    }

    @Before public void slownik() { Slowa.wczytaj(RuntimeEnvironment.getApplication(), true); }

    @Test public void dowolneSlowaJakWNawigacji() throws Exception {
        JSONObject z = json("zdania.json");
        List<String> zle = new ArrayList<>();
        for (String typ : new String[] { "punkty", "polecenia" }) {
            JSONObject o = z.getJSONObject(typ);
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next(); JSONArray l = o.getJSONArray(k);
                for (int n = 0; n < l.length(); n++) {
                    Slowa.Wynik w = Slowa.rozumiej(l.getString(n));
                    if (w == null || !k.equals(w.id) || !w.typ.equals(typ.equals("punkty") ? "punkty" : "polecenie")) zle.add(l.getString(n) + " -> " + w + " (miało być " + k + ")");
                }
            }
        }
        JSONObject c = z.getJSONObject("cele");
        for (Iterator<String> i = c.keys(); i.hasNext(); ) { String k = i.next(); Slowa.Wynik w = Slowa.rozumiej(k); if (w == null || !"cel".equals(w.typ) || !c.getString(k).equals(w.tekst)) zle.add(k + " -> " + w); }
        assertEquals(new ArrayList<String>(), zle);
        Slowa.Wynik w = Slowa.rozumiej("Orlen po drodze");
        assertTrue(w.podrodze && w.marka.equals("Orlen") && !w.lpg);
        assertTrue(Slowa.rozumiej("stacja z gazem").lpg);
        assertTrue(Slowa.rozumiej("całodobowa apteka").calodobowe);
        assertNull(Slowa.rozumiej("ładna dziś pogoda"));
    }

    @Test public void najblizszeZFiltrem() throws Exception {
        Punkty.Zbior z = Punkty.rozpakuj(json("paliwo.json"));
        List<Punkty.Punkt> l = Punkty.najblizsze(z, 51.2465, 22.5684, 40000, 20, null);
        assertEquals(20, l.size());
        for (int i = 1; i < l.size(); i++) assertTrue(l.get(i).m >= l.get(i - 1).m);
        assertEquals(Zagrozenia.odl(51.2465, 22.5684, l.get(0).lat, l.get(0).lon), l.get(0).m, 5);
        Punkty.Filtr f = new Punkty.Filtr(); f.marka = "Orlen"; f.lpg = true;
        for (Punkty.Punkt p : Punkty.najblizsze(z, 51.2465, 22.5684, 40000, 20, f)) assertTrue(p.nazwa.toLowerCase().contains("orlen") && (p.f & Punkty.LPG) != 0);
    }

    @Test public void poDrodzeTylkoPrzedAutemIBliskoTrasy() throws Exception {
        double[] t = new double[202];
        for (int i = 0; i <= 100; i++) { t[2 * i] = 22.5; t[2 * i + 1] = 51 + i * 0.005; }
        Punkty.Zbior z = Punkty.rozpakuj(new JSONObject("{n:['X'],a:[''],h:[''],la:[5105000,15000,10000,10000],lo:[2251000,200,1800,-2900],ni:[0,0,0,0],ai:[0,0,0,0],hi:[0,0,0,0],f:[0,0,0,0]}"));
        List<Punkty.Punkt> l = Punkty.naTrasie(z, t, 51.108, 22.5, 20, null);
        assertEquals(2, l.size());                       // 51,05 za nami, 51,3 za daleko w bok
        assertEquals(51.2, l.get(0).lat, 1e-6); assertEquals(51.4, l.get(1).lat, 1e-6);
        assertEquals(838, l.get(0).bok, 15); assertEquals(10230, l.get(0).m, 60);
    }

    @Test public void godzinyOtwarcia() {
        Calendar sr = Calendar.getInstance(), nd = Calendar.getInstance();
        sr.set(2026, Calendar.DECEMBER, 23, 10, 0); nd.set(2026, Calendar.DECEMBER, 27, 10, 0);
        String h = "Mo-Fr 08:00-20:00; Sa 08:00-14:00";
        assertEquals(1, Punkty.otwarte("24/7", sr)); assertEquals(1, Punkty.otwarte(h, sr)); assertEquals(0, Punkty.otwarte(h, nd));
        sr.set(Calendar.HOUR_OF_DAY, 21); assertEquals(0, Punkty.otwarte(h, sr));
        sr.set(Calendar.HOUR_OF_DAY, 1); assertEquals(1, Punkty.otwarte("Mo-Su 18:00-02:00", sr));
        sr.set(Calendar.HOUR_OF_DAY, 23); assertEquals(0, Punkty.otwarte("Mo-Su,PH 06:00-22:00", sr));
        assertEquals(-1, Punkty.otwarte("sunrise-sunset", sr)); assertEquals(-1, Punkty.otwarte("", sr));
    }
}
