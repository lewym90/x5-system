package pl.lewym90.x5;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import android.view.MotionEvent;
import java.io.File;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;
import static pl.lewym90.x5.EkranyTest.pole;

/** Od 1.18: prognoza (dane, zdania, ostrzeżenia), ekran Pogoda, dwie strony Aplikacji i Szybkie ustawienia. Zrzuty n118-*.png, raport nowe118.txt. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class PogodaTest {
    static final long H = 3600_000L;

    @After public void koniec() { NieboZywe.stalyCzas = -1; Glowna.aplStrona = 0; }

    static long godzina(int h, int m) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, m); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    /** Prognoza od północy na 8 dni: stały kod i temperatura z falą dobową; słońce 7:00–17:00 względem chwili t. */
    static Dane.Pogoda prognoza(int kod, double temp, long t, boolean noc) {
        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = temp; p.odcz = temp - 4; p.kod = kod; p.wiatr = 9; p.wiatrKier = 90; p.wilg = 78; p.poryw = 20; p.czas = t;
        p.linia2 = "Bez opadów 12 godz."; p.linia3 = "Jutro 5° / 10°";
        long pocz = t - t % H - 24 * H;
        for (int i = 0; i < 24 * 9; i++) {
            Dane.Godz g = new Dane.Godz();
            g.t = pocz + i * H; g.temp = Math.round(temp + 4 * Math.sin((g.t - t) / (double) H / 24 * 2 * Math.PI)); g.kod = i % 9 < 4 ? 2 : i % 9 < 7 ? 1 : 3; g.szansa = i % 7 * 3; g.wilg = 70; g.poryw = 20; g.widz = 20000;
            p.godziny.add(g);
        }
        // dzień zaczyna się tak, żeby chwila t wypadła w dzień (3 godz. po wschodzie) albo w noc (5 godz. po zachodzie)
        long wsch = noc ? t - 15 * H : t - 3 * H;
        int[] kody = { kod, 3, 61, 73, 2, 0, 45, 95 };
        for (int i = -1; i < 8; i++) {
            Dane.Dzien d = new Dane.Dzien();
            d.wschod = wsch + i * 24 * H; d.zachod = d.wschod + 10 * H; d.t = d.wschod - 7 * H;
            d.kod = kody[Math.max(0, i)]; d.min = temp - 3 - i; d.max = temp + 5 - i; d.szansa = i * 12 % 90;
            if (i >= 0) p.dni.add(d);
        }
        p.wschod = wsch; p.zachod = wsch + 10 * H;
        return p;
    }
    static void godz(Dane.Pogoda p, long t, int od, int doo, int kod, double opad, double snieg, int szansa) {
        List<Dane.Godz> l = Prognoza.odTeraz(p, t);
        for (int i = od; i < doo; i++) { Dane.Godz g = l.get(i); g.kod = kod; g.opad = opad; g.snieg = snieg; g.szansa = szansa; }
    }

    @Test public void daneZSerwera() throws Exception {
        long pol = godzina(0, 0) / 1000;
        JSONArray ti = new JSONArray(), te = new JSONArray(), op = new JSONArray(), ko = new JSONArray(), sz = new JSONArray(), sn = new JSONArray(), wi = new JSONArray(), vi = new JSONArray(), po = new JSONArray();
        for (int i = 0; i < 192; i++) { ti.put(pol + i * 3600); boolean k = i >= 186; te.put(k ? JSONObject.NULL : -3 + i % 5); op.put(k ? JSONObject.NULL : 0.0); ko.put(k ? JSONObject.NULL : 3); sz.put(i % 50); sn.put(0.0); wi.put(80); vi.put(i == 5 ? JSONObject.NULL : 9000); po.put(25.2); }
        JSONArray dt = new JSONArray(), dx = new JSONArray(), dn = new JSONArray(), ws = new JSONArray(), za = new JSONArray(), dk = new JSONArray(), ds = new JSONArray();
        for (int i = 0; i < 8; i++) { dt.put(pol + i * 86400); dx.put(i == 7 ? JSONObject.NULL : 2.4); dn.put(i == 7 ? JSONObject.NULL : -6.1); ws.put(pol + i * 86400 + 27000); za.put(pol + i * 86400 + 55000); dk.put(3); ds.put(i == 6 ? JSONObject.NULL : 40); }
        JSONObject c = new JSONObject().put("temperature_2m", -3.2).put("apparent_temperature", -7.4).put("weather_code", 3).put("precipitation", 0).put("relative_humidity_2m", 88).put("wind_speed_10m", 9.4).put("wind_direction_10m", 92).put("wind_gusts_10m", 24.1);
        JSONObject j = new JSONObject().put("current", c)
                .put("hourly", new JSONObject().put("time", ti).put("temperature_2m", te).put("precipitation", op).put("weather_code", ko).put("precipitation_probability", sz).put("snowfall", sn).put("relative_humidity_2m", wi).put("visibility", vi).put("wind_gusts_10m", po))
                .put("daily", new JSONObject().put("time", dt).put("temperature_2m_max", dx).put("temperature_2m_min", dn).put("sunrise", ws).put("sunset", za).put("weather_code", dk).put("precipitation_probability_max", ds));
        Dane.Pogoda p = Dane.pogodaZTekstu(j.toString());
        assertEquals(186, p.godziny.size()); assertEquals(7, p.dni.size()); assertEquals(-1, p.dni.get(6).szansa); assertTrue(Double.isNaN(p.godziny.get(5).widz));
        assertTrue(Prognoza.szczegoly(p), Prognoza.szczegoly(p).startsWith("Wiatr 9 km/h ze wschodu, wilgotność 88%, wschód 7:30"));
        assertEquals(12, Prognoza.kolumny(p, System.currentTimeMillis()).size());
        // skrócona odpowiedź (jak do 1.17) też działa
        for (String k : new String[] { "precipitation_probability", "snowfall", "relative_humidity_2m", "visibility", "wind_gusts_10m" }) j.getJSONObject("hourly").remove(k);
        j.getJSONObject("daily").remove("weather_code"); c.remove("wind_direction_10m"); c.remove("wind_gusts_10m");
        p = Dane.pogodaZTekstu(j.toString());
        assertEquals(0, p.godziny.size()); assertEquals("SUCHO", p.status);
        assertEquals("Wiatr 9 km/h, wilgotność 88%, wschód 7:30, zachód 15:16", Prognoza.szczegoly(p));
        assertNotNull(Prognoza.zdanie(p, System.currentTimeMillis()));
    }

    @Test public void scenyIZdania() {
        long t = godzina(10, 20);
        assertEquals("slonce-dzien", Prognoza.scena(prognoza(0, 12, t, false), t));
        assertEquals("slisko", Prognoza.scena(prognoza(1, -3, t, false), t));
        assertEquals("czysta-noc", Prognoza.scena(prognoza(0, 12, t, true), t));
        assertEquals("chmury-noc", Prognoza.scena(prognoza(2, -3, t, true), t));
        assertEquals("pochmurno-noc", Prognoza.scena(prognoza(3, 5, t, true), t));
        assertEquals("burza", Prognoza.scena(prognoza(95, 20, t, true), t));
        assertEquals("snieg-noc", Prognoza.scena(prognoza(85, -2, t, true), t));
        Dane.Pogoda w = prognoza(2, 12, t, false); w.zachod = t + H / 2; assertEquals("slonce-wieczor", Prognoza.scena(w, t));
        assertTrue(Prognoza.szron(prognoza(3, -1, t, false))); assertFalse(Prognoza.szron(prognoza(73, -1, t, false)));

        Dane.Pogoda p = prognoza(61, 6, t, false);
        godz(p, t, 0, 5, 61, 1.2, 0, 95); godz(p, t, 5, 12, 3, 0, 0, 10);
        assertEquals("Odczuwalna 2°, przestanie padać około 15:00", Prognoza.zdanie(p, t));
        assertNull(Prognoza.ostrzezenie(p, t));
        p = prognoza(73, -4, t, false); godz(p, t, 0, 20, 73, 1, 1, 95);
        assertEquals("Odczuwalna −8°, w 12 godzin spadnie około 12 cm", Prognoza.zdanie(p, t));
        assertEquals("Śnieg na drodze", Prognoza.ostrzezenie(p, t));
        p = prognoza(3, 7, t, false); godz(p, t, 1, 13, 3, 0, 0, 10); godz(p, t, 6, 8, 80, 2, 0, 70);
        assertEquals("Odczuwalna 3°, deszcz od około 16:00", Prognoza.zdanie(p, t));
        p = prognoza(45, 3, t, false); godz(p, t, 0, 3, 45, 0, 0, 0); Prognoza.odTeraz(p, t).get(0).widz = 160;
        assertEquals("Widoczność około 150 m", Prognoza.ostrzezenie(p, t));
        assertTrue(Prognoza.zdanie(p, t).endsWith("mgła zniknie około 13:00"));
        // ślisko teraz, od 13:00 plusowa temperatura
        p = prognoza(1, 0, t, false); p.status = "UWAGA ŚLISKO"; List<Dane.Godz> l = Prognoza.odTeraz(p, t);
        for (int i = 0; i < 12; i++) { l.get(i).temp = i < 3 ? 0 : 5; l.get(i).wilg = 95; }
        assertEquals("Do 13:00 ślisko na drodze", Prognoza.ostrzezenie(p, t));
        p.status = "SUCHO"; p.temp = 4; for (int i = 0; i < 12; i++) l.get(i).temp = i < 5 ? 4 : 0;
        assertEquals("Od 15:00 może być ślisko", Prognoza.ostrzezenie(p, t));
        p = prognoza(95, 24, t, false); p.poryw = 74; assertEquals("Porywy wiatru do 75 km/h", Prognoza.ostrzezenie(p, t));
        p = prognoza(66, -1, t, false); assertEquals("Marznący deszcz, bardzo ślisko", Prognoza.ostrzezenie(p, t));
        assertEquals("Marznący deszcz", Prognoza.opis(66, false, -1)); assertEquals("Bezchmurna noc", Prognoza.opis(0, true, 3));
        // przyjazd po północy = jutro; daleki cel poza prognozą = brak
        long wiecz = godzina(23, 10);
        assertEquals(godzina(1, 30) + 24 * H, Prognoza.przyjazd("1:30", wiecz));
        assertEquals(godzina(23, 55), Prognoza.przyjazd("23:55", wiecz)); assertEquals(0, Prognoza.przyjazd("", wiecz));
        assertNull(Prognoza.o(p, t + 40 * 24 * H)); assertNotNull(Prognoza.o(p, t + 5 * H));
    }

    private static void zrob(Glowna a, String n) throws Exception { ShadowLooper.idleMainLooper(120, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, n, false); }

    @Test public void ekrany118() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, true);
        NoweTest.jazdy(a);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        ustaw(a, "miasto", "Lublin");
        NieboZywe.stalyCzas = 26_000;
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        long t = System.currentTimeMillis();
        PogodaEkran.Cel cel = new PogodaEkran.Cel();
        cel.nazwa = "Kraków"; cel.p = prognoza(3, -1, t, false); cel.lat = 50.06; cel.lon = 19.94;
        for (Dane.Godz g : cel.p.godziny) g.kod = 73;
        int nr = 0;
        Object[][] sc = { { 1, -3.0, false }, { 61, 6.0, false }, { 95, 24.0, false }, { 73, -4.0, false }, { 0, -1.0, true }, { 0, 21.0, false }, { 45, 3.0, false }, { 2, 15.0, false }, { 3, 7.0, false }, { 2, 4.0, true }, { 63, 6.0, true }, { 73, -4.0, true } };
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "n118-" + s + "-" + tr + "-";
            Object[] x = sc[nr++ % sc.length];
            Dane.Pogoda po = prognoza((Integer) x[0], (Double) x[1], t, (Boolean) x[2]);
            if (Prognoza.opad(po.kod)) godz(po, t, 0, 5, po.kod, 1, 1, 95);
            ustaw(a, "pogoda", po); ustaw(a, "pogodaPobrana", t);
            a.nawi.prowadzi = true; a.nawi.eta = Prognoza.godz(t + 3 * H); ustaw(a, "celPogoda", cel); ustaw(a, "pobieraCel", true);
            MapaView.trasa(new double[] { 22.5, 51.2, 21, 50.5, 19.94, 50.06 });
            ustaw(a, "celPobrany", t);
            wywolaj(a, "pokaz", "pogoda"); zrob(a, pf + "pogoda");
            java.lang.reflect.Field f = PogodaEkran.class.getDeclaredField("tydzien"); f.setAccessible(true); f.set(null, true);
            a.nawi.prowadzi = false; ustaw(a, "celPogoda", null); MapaView.trasa(null);
            wywolaj(a, "zbuduj"); zrob(a, pf + "pogoda-7dni");
            f.set(null, false);
            Glowna.aplStrona = 0; wywolaj(a, "pokaz", "aplikacje"); zrob(a, pf + "aplikacje-1");
            Glowna.aplStrona = 1; wywolaj(a, "zbuduj"); zrob(a, pf + "aplikacje-2");
            wywolaj(a, "pokaz", "start"); zrob(a, pf + "start");
            a.pokazSzybkie(); ShadowLooper.idleMainLooper(120, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, pf + "szybkie", true);
            a.szybkie.zamknij();
        }
        // wszystkie sceny nieba w jednym wyglądzie + brak danych i stare dane
        p.edit().putString("tryb", "ciemny").putString("styl_startu", "ceramika").commit();
        if (!wf.exists()) for (int i = 0; i < sc.length; i++) { ustaw(a, "pogoda", prognoza((Integer) sc[i][0], (Double) sc[i][1], t, (Boolean) sc[i][2])); wywolaj(a, "pokaz", "pogoda"); zrob(a, "n118-scena-" + i); }
        ustaw(a, "pogoda", null); ustaw(a, "pobieraPogode", true); wywolaj(a, "pokaz", "pogoda"); zrob(a, "n118-brak");
        Dane.Pogoda st = prognoza(3, -12, t, true); st.czas = t - 5 * H; st.godziny.clear(); st.dni.clear(); ustaw(a, "pogoda", st); wywolaj(a, "zbuduj"); zrob(a, "n118-stare");
        try (java.io.FileWriter fw = new java.io.FileWriter("build/ekrany/nowe118.txt")) { for (String x : SkrajneTest.RAPORT) fw.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        c.pause().stop().destroy();
    }

    /** Trzy ikonki przy zegarze nie nachodzą na nic, także o 20:48, gdy zegar jest najszerszy – każdy wygląd, każdy ekran. */
    @Test public void ikonkiNieNachodza() throws Exception {
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, true);
        NieboZywe.stalyCzas = 5000;
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        List<String> zle = new java.util.ArrayList<>();
        java.lang.reflect.Field fg = StatusIkony.class.getDeclaredField("grupa"), fa = StatusIkony.class.getDeclaredField("aktywna"); fg.setAccessible(true); fa.setAccessible(true);
        for (String s : StartNowy.STYLE) {
            p.edit().putString("tryb", "ciemny").putString("styl_startu", s).commit();
            for (String ek : new String[] { "start", "start-prowadzi", "muzyka", "telefon", "poblize", "komputer", "pogoda", "radio", "aplikacje", "ustawienia" }) {
                a.nawi.prowadzi = ek.endsWith("prowadzi"); a.nawi.eta = "23:48";
                KomputerEkran.karta = 3; KomputerEkran.form = null;
                wywolaj(a, "pokaz", ek.split("-")[0]); ShadowLooper.idleMainLooper(120, TimeUnit.MILLISECONDS);
                Object k = fa.get(a.status); android.view.View gr = (android.view.View) fg.get(a.status);
                if (k == null || gr == null) { zle.add(s + " " + ek + ": brak ikonek"); continue; }
                java.lang.reflect.Field fv = k.getClass().getDeclaredField("v"); fv.setAccessible(true);
                ((android.widget.TextView) fv.get(k)).setText("20:48");
                android.view.View d = a.getWindow().getDecorView();
                d.measure(android.view.View.MeasureSpec.makeMeasureSpec(1280, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY)); d.layout(0, 0, 1280, 720);
                android.graphics.Rect r = prost(gr);
                if (r.left < 0 || r.top < 0 || r.right > 1280) zle.add(s + " " + ek + ": poza ekranem " + r);
                nachodza(a.ekran, gr, r, s + " " + ek, zle);
                java.lang.reflect.Field fm = StatusIkony.class.getDeclaredField("mik"); fm.setAccessible(true); android.view.View mi = (android.view.View) fm.get(a.status); if (mi.getParent() != gr) nachodza(a.ekran, mi, prost(mi), s + " " + ek + " mikrofon", zle);
                if (ek.startsWith("start")) SkrajneTest.zrob(a, "n125-ikonki-" + s + "-" + ek, true);
            }
        }
        assertTrue(String.join("\n", zle), zle.isEmpty());
        c.pause().stop().destroy();
    }
    private static android.graphics.Rect prost(android.view.View v) { int[] w = new int[2]; v.getLocationInWindow(w); return new android.graphics.Rect(w[0], w[1], w[0] + v.getWidth(), w[1] + v.getHeight()); }
    private static void nachodza(android.view.View v, android.view.View gr, android.graphics.Rect r, String gdzie, List<String> zle) {
        if (v == gr || v.getVisibility() != android.view.View.VISIBLE) return;
        android.graphics.Rect q = prost(v);
        String co = null;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).length() > 0) {
            android.widget.TextView t = (android.widget.TextView) v; int sz = (int) Math.min(t.getWidth(), t.getPaint().measureText(t.getText().toString()));
            int g = android.view.Gravity.getAbsoluteGravity(t.getGravity(), 0) & android.view.Gravity.HORIZONTAL_GRAVITY_MASK;
            int l = g == android.view.Gravity.RIGHT ? q.right - t.getPaddingRight() - sz : g == android.view.Gravity.CENTER_HORIZONTAL ? q.centerX() - sz / 2 : q.left + t.getPaddingLeft();
            int sr = q.top + t.getBaseline(); q = new android.graphics.Rect(l, (int) (sr - t.getTextSize() * 0.72f), l + sz, sr); co = t.getText().toString();
        } else if (v.isClickable() && v.getBackground() != null && v.getWidth() < 500 && v.getHeight() < 120) co = "przycisk";
        if (co != null && android.graphics.Rect.intersects(q, r)) zle.add(gdzie + ": „" + co + "” " + q + " / ikonki " + r);
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) nachodza(((android.view.ViewGroup) v).getChildAt(i), gr, r, gdzie, zle);
    }

    private static void palec(android.view.View v, int akcja, float x, long t) { MotionEvent e = MotionEvent.obtain(1000, 1000 + t, akcja, x, 300, 0); v.dispatchTouchEvent(e); e.recycle(); }

    @Test public void dzialanie118() throws Exception {
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        NieboZywe.stalyCzas = 5000;
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        p.edit().putString("styl_startu", "ceramika").putString("tryb", "ciemny").commit();
        // Aplikacje: przesunięcie palcem zmienia stronę, stuknięcie otwiera, z powrotem w prawo wraca
        wywolaj(a, "pokaz", "aplikacje"); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        Strony s = null;
        for (int i = 0; i < a.ekran.getChildCount(); i++) if (a.ekran.getChildAt(i) instanceof Strony) s = (Strony) a.ekran.getChildAt(i);
        assertNotNull(s);
        palec(s, MotionEvent.ACTION_DOWN, 1000, 0); for (int i = 1; i <= 8; i++) palec(s, MotionEvent.ACTION_MOVE, 1000 - i * 100, i * 16); palec(s, MotionEvent.ACTION_UP, 200, 140);
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        assertEquals(1, Glowna.aplStrona); assertEquals("aplikacje", pole(a, "biezacy")); assertEquals(android.view.View.INVISIBLE, s.strona(0).getVisibility()); assertEquals(0f, s.strona(1).getTranslationX(), 0.5f);
        palec(s, MotionEvent.ACTION_DOWN, 1000, 0); for (int i = 1; i <= 8; i++) palec(s, MotionEvent.ACTION_MOVE, 1000 - i * 50, i * 16); palec(s, MotionEvent.ACTION_UP, 600, 140);   // dalej nie ma strony
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS); assertEquals(1, Glowna.aplStrona);
        palec(s, MotionEvent.ACTION_DOWN, 200, 0); for (int i = 1; i <= 8; i++) palec(s, MotionEvent.ACTION_MOVE, 200 + i * 100, i * 16); palec(s, MotionEvent.ACTION_UP, 1000, 140);
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS); assertEquals(0, Glowna.aplStrona);
        s.strona(0).getChildAt(2).performClick(); assertEquals("pogoda", pole(a, "biezacy"));
        assertEquals("deszcz", Prognoza.scena(prognoza(61, 5, System.currentTimeMillis(), false), System.currentTimeMillis()));
        a.onBackPressed(); assertEquals("start", pole(a, "biezacy"));

        // Szybkie ustawienia: jasność zapisuje się osobno na dzień i noc, wygaszenie wraca dotknięciem i nie przepuszcza go niżej
        a.pokazSzybkie(); assertTrue(a.szybkie.otwarty());
        SzybkieUstawienia.Suwak[] su = { null }; szukaj(a.ekran, su); assertNotNull(su[0]);
        su[0].layout(0, 0, 760, 76);
        palec(su[0], MotionEvent.ACTION_DOWN, 417, 0); palec(su[0], MotionEvent.ACTION_UP, 417, 50);
        assertEquals(0.5f, a.getWindow().getAttributes().screenBrightness, 0.01f);
        assertEquals(0.5f, p.getFloat(a.nocTeraz() ? "jasnosc_noc" : "jasnosc_dzien", -1), 0.01f); assertFalse(p.contains(a.nocTeraz() ? "jasnosc_dzien" : "jasnosc_noc"));
        palec(su[0], MotionEvent.ACTION_DOWN, -50, 0); palec(su[0], MotionEvent.ACTION_UP, -50, 50);
        assertEquals("nigdy całkiem ciemno z suwaka", 0.05f, a.getWindow().getAttributes().screenBrightness, 0.001f);
        a.zbuduj(); assertTrue("panel zostaje po zmianie wyglądu", a.szybkie.otwarty());
        a.onBackPressed(); assertFalse(a.szybkie.otwarty()); assertEquals("start", pole(a, "biezacy"));
        int dzieci = a.root.getChildCount();
        a.szybkie.wygas(); assertTrue(a.szybkie.wygaszony()); assertEquals(0f, a.getWindow().getAttributes().screenBrightness, 0f);
        a.zbuduj(); assertEquals("zmiana w tle nie rozjaśnia", 0f, a.getWindow().getAttributes().screenBrightness, 0f);
        android.view.View cz = a.root.getChildAt(a.root.getChildCount() - 1);
        palec(cz, MotionEvent.ACTION_DOWN, 300, 0); assertTrue(a.szybkie.wygaszony()); palec(cz, MotionEvent.ACTION_UP, 300, 40);
        assertFalse(a.szybkie.wygaszony()); assertEquals(dzieci, a.root.getChildCount()); assertEquals(0.05f, a.getWindow().getAttributes().screenBrightness, 0.001f);
        a.szybkie.wygas(); c.pause(); assertFalse("wyjście z X5 zawsze oddaje ekran", a.szybkie.wygaszony()); c.resume();

        // ruch nieba: 40 sekund każdej sceny bez błędu
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888);
        for (String n : new String[] { "burza", "deszcz", "snieg", "mgla", "czysta-noc", "slisko", "slonce-dzien" }) {
            NieboZywe v = new NieboZywe(a, n, n.equals("czysta-noc")); v.layout(0, 0, 1280, 720);
            for (long t = 0; t < 40_000; t += 330) { NieboZywe.stalyCzas = t; v.draw(new android.graphics.Canvas(b)); }
        }
        c.pause().stop().destroy();
    }
    private static void szukaj(android.view.View v, SzybkieUstawienia.Suwak[] w) {
        if (v instanceof SzybkieUstawienia.Suwak && "Jasność ekranu".contentEquals(v.getContentDescription())) w[0] = (SzybkieUstawienia.Suwak) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) szukaj(((android.view.ViewGroup) v).getChildAt(i), w);
    }
}
