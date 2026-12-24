package pl.lewym90.x5;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static pl.lewym90.x5.EkranyTest.wywolaj;

/** Od 1.25: asystent „Hej BMW” – polecenia, nazwiska, ulice, odliczanie, wybór – i osobne głośności. Zrzuty n125-*.png. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class AsystentTest {
    private final android.app.Application c = RuntimeEnvironment.getApplication();
    @After public void po() { Asystent.zamknij(null); Adresy.wyczysc(); RadioFm.wyczysc(); Stacje.zapomnijMiejsce(); Telefon.kontakty = null; PasekGlosnosci.glosnosc = -1; }

    private static void napisy(View v, List<String> o) { if (v == null || v.getVisibility() != View.VISIBLE) return; if (v instanceof TextView) o.add(((TextView) v).getText().toString()); if (v.getContentDescription() != null) o.add(v.getContentDescription().toString()); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) napisy(((ViewGroup) v).getChildAt(i), o); }
    private static void ma(String t) { List<String> o = new ArrayList<>(); napisy(Asystent.widok(), o); for (String x : o) if (x.contains(t)) return; fail("brak „" + t + "” w " + o); }
    private static View z(View v, String t) { if (v instanceof TextView && t.contentEquals(((TextView) v).getText()) || t.equals(String.valueOf(v.getContentDescription()))) return v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View w = z(((ViewGroup) v).getChildAt(i), t); if (w != null) return w; } return null; }
    private static void stuk(View w, String t) { View v = z(w, t); assertNotNull("brak przycisku " + t, v); while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); }

    private Sluch.Wynik mowa(String tekst, double pew) throws Exception {
        Sluch.Wynik w = new Sluch.Wynik(); w.mowa = new TorMowy.Wynik(); w.mowa.tekst = tekst; w.mowa.pewnoscSlow = pew; w.mowa.polecenie = Sluch.polecenia(c).rozumiej(tekst);
        Nazwy n = Polecenia.oDzwonieniu(tekst) ? Adresy.kontakty : Polecenia.oJezdzie(tekst) || Polecenia.oTrasie(tekst) ? Adresy.miejsca : null;
        if (n != null) { w.slownik = n; w.nazwa = n.razem(new TorMowy.Wynik[] { w.mowa, w.mowa }); if (n == Adresy.miejsca) w.trasa = Trasa.zloz(n, new TorMowy.Wynik[] { w.mowa, w.mowa, w.mowa }, Adresy.gdzie, Adresy.pozycja()); }
        return w;
    }
    private static Telefon.Kontakt osoba(String n, String nr) { Telefon.Kontakt k = new Telefon.Kontakt(); k.nazwa = n; k.numery.add(new Telefon.Numer(nr, "komórka")); return k; }

    private Glowna start(ActivityController<Glowna> ac) throws Exception {
        Glowna a = StyleEkranowTest.przygotuj(ac, true);
        org.robolectric.Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        // słownik testowy: zna wszystkie formy oprócz jednej ulicy
        Adresy.zna = w -> !w.startsWith("nałęczows");
        Adresy.kontakty(a, Arrays.asList(osoba("Anna Nowak", "600100200"), osoba("Piotr Wiśniewski", "600100201"), osoba("Kasia Zielińska", "600100202"), osoba("Kasia Lis", "600100203"), osoba("Marek", "600100204")));
        Adresy.miejsca(a, 51.2465, 22.5684);
        JSONObject j = new JSONObject("{\"n\":[\"Biedronka\",\"Lidl\"],\"a\":[\"Nadbystrzycka 40, Lublin\",\"Zana 19, Lublin\",\"\"],\"h\":[\"\"],\"la\":[5123000,1000,2000],\"lo\":[2254000,900,1000],\"ni\":[0,0,1],\"ai\":[0,1,2],\"hi\":[0,0,0],\"f\":[0,0,0]}");
        for (String k : new String[] { "market", "apteka" }) try (java.io.FileWriter w = new java.io.FileWriter(new File(Punkty.katalog(a), k + ".json"))) { w.write(j.toString()); }
        return a;
    }

    /** Każde z ponad stu poleceń coś robi albo odpowiada; żadne nie zostaje bez reakcji. */
    @Test public void kazdePolecenieMaReakcje() throws Exception {
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create(); Glowna a = start(ac);
        Stacje.pozycja(a, 51.24, 22.55); Rozkazy r = new Rozkazy(a);
        JSONArray p = new JSONObject(new String(Badanie.wszystko(a.getAssets().open("glos/polecenia.json"), 0), "UTF-8")).getJSONArray("polecenia"); assertTrue(p.length() >= 105);
        for (int i = 0; i < p.length(); i++) {
            String id = p.getJSONArray(i).getString(0), t = p.getJSONArray(i).getJSONArray(2).getString(0); if (id.equals("asystent.nic")) continue;
            Rozkazy.Czyn x = r.dla(id, t); assertNotNull(id, x); assertFalse(id, x.tytul.isEmpty());
            assertTrue(id + " nic nie robi", x.odpowiedz || x.co != null || x.zapytaj != null || !x.wybor.isEmpty());
        }
        assertEquals("Włącz RMF FM", r.dla("radio.rmf", "").tytul); assertEquals("89,3 MHz", r.dla("radio.rmf", "").opis);
        assertEquals("Zapisz tankowanie: 52 l", r.dla("auto.tankowanie", "zatankować pięćdziesiąt dwa litry").tytul);
        ac.pause().stop().destroy();
    }

    @Test public void nazwiskaUliceMiasta() throws Exception {
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create(); Glowna a = start(ac); Rozkazy r = new Rozkazy(a);
        assertEquals("Zadzwoń: Anna Nowak", Asystent.zrozum(r, mowa("zadzwoń do anny nowak", 1)).tytul);
        assertEquals("Zadzwoń: Piotr Wiśniewski", Asystent.zrozum(r, mowa("zadzwoń do piotra wiśniewskiego", 1)).tytul);
        assertEquals("Zadzwoń: Marek", Asystent.zrozum(r, mowa("dzwoń do marka", 1)).tytul);
        Rozkazy.Czyn k = Asystent.zrozum(r, mowa("zadzwoń do kasi", 1)); assertEquals("dwie Kasie – X5 pyta", 2, k.wybor.size()); assertEquals("Do kogo zadzwonić?", k.tytul);
        assertEquals("Prowadź: Kraków", Asystent.zrozum(r, mowa("prowadź do krakowa", 1)).tytul);
        assertEquals("Prowadź: Łódź", Asystent.zrozum(r, mowa("jedź do łodzi", 1)).tytul);
        assertEquals("Prowadź do domu", Asystent.zrozum(r, mowa("jedź do domu", 1)).tytul);
        Rozkazy.Czyn b = Asystent.zrozum(r, mowa("prowadź do biedronki", 1)); assertEquals("Prowadź: Biedronka", b.tytul); assertTrue(b.opis, b.opis.contains("Najbliższe z 2"));
        Rozkazy.Czyn ap = Asystent.zrozum(r, mowa("jedź do apteki", 1)); assertEquals(3, ap.wybor.size());
        // ulice: nazwa z numerem, adresy złożone, słowo nieznane modelowi
        List<String> n = Arrays.asList("Lipowa", "Aleja Wincentego Witosa", "Jana Pawła II", "Nałęczowska", "Lublin"); List<Integer> ro = Arrays.asList(1, 1, 1, 1, 2);
        Nazwy z = new Nazwy(w -> !w.startsWith("nałęczows"), n, ro);
        Object[][] t = { { "jedź na lipową dwanaście", 0, 12 }, { "prowadź na witosa trzydzieści dwa", 1, 32 }, { "jedź na jana pawła sto pięć", 2, 105 }, { "jedź na nałęczowa dwadzieścia cztery", 3, 24 }, { "bieli do lublina", 4, 0 } };
        for (Object[] x : t) { Nazwy.Wynik w = z.rozumiej((String) x[0], 1); assertNotNull((String) x[0], w.pierwsze()); assertEquals((String) x[0], x[1], w.pierwsze().nr); assertEquals((String) x[0], x[2], w.numer); }
        // tory się nie zgadzają → pytanie zamiast zgadywania
        TorMowy.Wynik w1 = new TorMowy.Wynik(), w2 = new TorMowy.Wynik(); w1.tekst = "jedź na lipową"; w1.pewnoscSlow = 1; w2.tekst = "jedź na witosa"; w2.pewnoscSlow = 1; assertFalse(z.razem(new TorMowy.Wynik[] { w1, w2 }).pewne);
        // „jak dojechać”, „zakończ trasę” i „wyłącz nawigację” to nie cele
        for (String x : new String[] { "zakończ trasę", "wyłącz nawigację", "ile jeszcze jedziemy", "omijaj autostrady" }) assertFalse(x, Polecenia.oJezdzie(x));
        // niepewne: dwie propozycje; nic: podpowiedzi; „nieważne”: koniec
        assertTrue(Asystent.zrozum(r, mowa("włącz radio", .4)).niepewny); assertEquals("Nie usłyszałem polecenia", Asystent.zrozum(r, mowa("", 0)).tytul); assertNull(Asystent.zrozum(r, mowa("nieważne", 1)));
        ac.pause().stop().destroy();
    }

    /** Zdania mówione po ludzku, których nie ma na liście zwrotów (od 1.26). */
    @Test public void luzneZdania() throws Exception {
        Polecenia p = Sluch.polecenia(c); int n = 0, ok = 0; StringBuilder zle = new StringBuilder();
        for (String f : new String[] { "luzne.txt", "luzne2.txt" }) for (String l : java.nio.file.Files.readAllLines(new File("../narzedzia/mowa/" + f).toPath())) {
            if (l.trim().isEmpty()) continue; String[] x = l.split(" \\| "); Polecenia.Wynik w = p.rozumiej(x[1]); n++; if (x[0].equals(w.id) && w.pewnosc >= .7 && !w.remis) ok++; else zle.append(l).append(" -> ").append(w).append('\n');
        }
        assertTrue(n > 380); assertTrue(ok + " z " + n + "\n" + zle, ok >= n * .99);
        assertEquals(93300, Polecenia.czestotliwosc("ustaw dziewięćdziesiąt trzy i trzy")); assertEquals(101500, Polecenia.czestotliwosc("włącz sto jeden przecinek pięć")); assertEquals(88000, Polecenia.czestotliwosc("częstotliwość osiemdziesiąt osiem")); assertEquals(0, Polecenia.czestotliwosc("zatankowałem pięćdziesiąt i pięć")); assertEquals(0, Polecenia.czestotliwosc("jedź na lipową sto pięć"));
        assertNull(p.rozumiej("trochę proszę").id);
    }

    private static String opis(Trasa t) { return t == null ? "nic" : t.toString(); }
    @Test public void zdaniaOTrasie() {
        String[][] t = { { "jedź do krakowa przez rzeszów", "[C:krakowa, P:rzeszów]" }, { "jedź na rzeszów i kraków", "[P:rzeszów, C:kraków]" }, { "do krakowa trasą es dziewiętnaście", "[C:krakowa] D[S19]" }, { "siódemką do gdańska omijając warszawę", "[C:gdańska, O:warszawę] D[7]" },
            { "do wrocławia autostradą a cztery", "[C:wrocławia] D[A4]" }, { "do krakowa drogą krajową siedemdziesiąt cztery", "[C:krakowa] D[74]" }, { "do krakowa ale nie przez radom", "[C:krakowa, O:radom]" }, { "do krakowa tylko nie siódemką", "[C:krakowa] OD[7]" }, { "zawsze jeźdź do krakowa przez rzeszów", "[C:krakowa, P:rzeszów] ZAP" },
            { "do domu trasą es siedemnaście", "DOM [] D[S17]" }, { "przez rzeszów", "[P:rzeszów]" }, { "do krakowa przez stalową wolę potem rzeszów", "[C:krakowa, P:stalową wolę, P:rzeszów]" }, { "omiń korki", "nic" }, { "jedź na lipową dwanaście", "nic" }, { "jedź do lublina na lipową dwanaście", "nic" }, { "wyłącz radio", "nic" }, { "omijaj płatne drogi", "nic" }, { "", "nic" } };
        for (String[] x : t) assertEquals(x[0], x[1], opis(Trasa.rozbierz(x[0])));
    }

    @Test public void trasaPoSwojemu() throws Exception {
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create(); Glowna a = start(ac); a.getSharedPreferences("x5", 0).edit().putString("nawigacja", "moja").commit(); Rozkazy r = new Rozkazy(a); assertTrue(a.nawiWlasna());
        Rozkazy.Czyn x = Asystent.zrozum(r, mowa("jedź do krakowa przez rzeszów trasą es dziewiętnaście", 1)); assertEquals("Prowadź: Kraków", x.tytul); assertEquals("Przez Rzeszów, trasą S19", x.opis); assertEquals("Prowadź", x.przycisk);
        JSONObject j = new JSONObject(x.trasa); assertEquals("Kraków", j.getJSONObject("cel").getString("main")); assertEquals(50.06, j.getJSONObject("cel").getDouble("lat"), .1); assertEquals("Rzeszów", j.getJSONArray("przez").getJSONObject(0).getString("nazwa")); assertEquals("S19", j.getJSONArray("drogi").getString(0)); assertEquals("jedź do Kraków przez Rzeszów, trasą S19", x.zapytaj);
        x = Asystent.zrozum(r, mowa("jedź na rzeszów i kraków", 1)); assertEquals("Prowadź: Kraków", x.tytul); assertEquals("Przez Rzeszów", x.opis);
        x = Asystent.zrozum(r, mowa("jedź do krakowa omijając radom", 1)); assertEquals("Omijając Radom", x.opis);
        x = Asystent.zrozum(r, mowa("zawsze jedź do krakowa przez rzeszów", 1)); assertEquals("Zapamiętaj trasę: Kraków", x.tytul); assertNull(x.co); assertTrue(new JSONObject(x.trasa).getBoolean("zapamietaj"));
        x = Asystent.zrozum(r, mowa("jedź do domu przez lubartów", 1)); assertEquals("Prowadź do domu", x.tytul); assertEquals("Przez Lubartów", x.opis);
        x = Asystent.zrozum(r, mowa("jedź przez rzeszów", 1)); assertEquals("bez celu X5 pyta, dokąd", "Dokąd jedziemy?", x.tytul);
        a.nawi.prowadzi = true; x = Asystent.zrozum(r, mowa("omiń radom", 1)); assertEquals("Omijając Radom", x.tytul); assertEquals("Zmień trasę", x.przycisk);
        a.nawi.tekst = "Skręć w prawo"; a.nawi.dyst = "350 m"; x = r.dla("nawi.powtorz", "powtórz"); assertEquals("Skręć w prawo", x.tytul); assertEquals("Za 350 m", x.opis);
        // miasto zupełnie nie po drodze to przesłyszenie: X5 pyta zamiast jechać
        x = Asystent.zrozum(r, mowa("jedź do krakowa przez szczecin", 1)); assertTrue(x.tytul, x.niepewny);
        // zwykłe rzeczy zostają zwykłe
        assertEquals("Omiń korki", Asystent.zrozum(r, mowa("omiń korki", 1)).tytul); assertEquals("Prowadź: Kraków", Asystent.zrozum(r, mowa("jedź do krakowa", 1)).tytul);
        ac.pause().stop().destroy();
    }

    @Test public void glosowanie() throws Exception {
        TorMowy.Wynik[] t = new TorMowy.Wynik[3]; Object[][] z = { { "głośniej", 1.0 }, { "głośniej", .9 }, { "ciszej", .5 } };
        for (int i = 0; i < 3; i++) { t[i] = new TorMowy.Wynik(); t[i].tekst = (String) z[i][0]; t[i].pewnoscSlow = (Double) z[i][1]; t[i].polecenie = Sluch.polecenia(c).rozumiej(t[i].tekst); }
        assertTrue(Rozum.oczywiste(t[0], t[1])); assertEquals("glos.wiecej", Rozum.glosuj(t).polecenie.id); assertTrue(Rozum.glosuj(t).pewny());
        assertFalse("sprzeczne – X5 pyta", Rozum.glosuj(t[0], null, zmien(t[2])).pewny()); assertFalse(Rozum.glosuj(new TorMowy.Wynik(), new TorMowy.Wynik(), null).pewny());
    }
    private static TorMowy.Wynik zmien(TorMowy.Wynik w) { w.pewnoscSlow = .85; return w; }

    @Test public void odliczanieWyborZamykanie() throws Exception {
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create(); Glowna a = start(ac); final int[] ile = { 0 };
        Rozkazy.Czyn x = new Rozkazy.Czyn(); x.tytul = "Próba"; x.co = () -> ile[0]++;
        Asystent.pokazCzyn(a, x); ma("Usłyszałem"); ma("Próba"); ShadowLooper.idleMainLooper(2900, TimeUnit.MILLISECONDS); assertEquals(0, ile[0]); ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS); assertEquals("samo po 3 s", 1, ile[0]); assertFalse(Asystent.zajety()); assertNull(Asystent.widok());
        Asystent.pokazCzyn(a, x); stuk(Asystent.widok(), "Zrób to"); assertEquals(2, ile[0]); ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS); assertEquals("tylko raz", 2, ile[0]);
        Asystent.pokazCzyn(a, x); stuk(Asystent.widok(), "Zamknij"); ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS); assertEquals(2, ile[0]);
        Asystent.pokazCzyn(a, x); a.onBackPressed(); ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS); assertEquals("wstecz", 2, ile[0]); assertEquals("start", a.biezacy);
        Asystent.pokazCzyn(a, x); ac.pause(); ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS); assertEquals("X5 zszedł z ekranu – nic się nie wykonuje", 2, ile[0]); ac.resume();
        // zmiana wyglądu w trakcie nie wykonuje podwójnie
        Asystent.pokazCzyn(a, x); a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").commit(); a.zbuduj(); ma("Próba"); ShadowLooper.idleMainLooper(4, TimeUnit.SECONDS); assertEquals(3, ile[0]);
        // odpowiedź znika sama
        Asystent.odpowiedz(a, "Zostało 5 km"); ma("Zostało 5 km"); ShadowLooper.idleMainLooper(7, TimeUnit.SECONDS); assertFalse(Asystent.zajety());
        Rozkazy.Czyn w = new Rozkazy.Czyn(); w.tytul = "Która?"; for (int i = 0; i < 3; i++) { final int k = i; w.wybor.add(new Rozkazy.Wybor("Nr " + i, "", 0, () -> ile[0] = 10 + k)); }
        Asystent.pokazCzyn(a, w); stuk(Asystent.widok(), "Nr 1"); assertEquals(11, ile[0]);
        // głośności: nawigacja osobno
        assertEquals(1f, Glosnosci.mnoznik(a), 0); assertEquals(0, Glosnosci.wzmocnienie(a)); Glosnosci.nawigacja(a, 1f); assertEquals(900, Glosnosci.wzmocnienie(a)); Glosnosci.nawigacja(a, .35f); assertTrue(Glosnosci.mnoznik(a) < .5f); assertEquals(0, Glosnosci.wzmocnienie(a));
        ac.pause().stop().destroy();
    }

    @Test public void ekrany125() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create(); Glowna a = start(ac);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0); Stacje.pozycja(a, 51.24, 22.55); PasekGlosnosci.glosnosc = 16; PasekGlosnosci.max = 30;
        File wf = new File("/tmp/x5-nowe.txt"); String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        Rozkazy r = new Rozkazy(a);
        for (String tr : tryby) for (String s : style) {
            String pf = "n125-" + s + "-" + tr + "-"; p.edit().putString("tryb", tr).putString("styl_startu", s).commit(); wywolaj(a, "pokaz", "start");
            zrob(a, pf + "0-start");
            Asystent.ustaw(a, Asystent.SLUCHAM); ma("Słucham"); zrob(a, pf + "1-slucham");
            Asystent.pokazCzyn(a, Asystent.zrozum(r, mowa("prowadź do biedronki", 1))); ma("Usłyszałem"); zrob(a, pf + "2-uslyszalem");
            Asystent.pokazCzyn(a, Asystent.zrozum(r, mowa("jedź do apteki", 1))); ma("Lidl"); zrob(a, pf + "3-wybor");
            Asystent.pokazCzyn(a, Asystent.zrozum(r, mowa("włącz radio", .4))); ma("Nie jestem pewien"); zrob(a, pf + "4-niepewny");
            Asystent.pokazCzyn(a, Asystent.zrozum(r, mowa("jedź do krakowa przez rzeszów trasą es dziewiętnaście", 1))); ma("Przez Rzeszów, trasą S19"); zrob(a, pf + "8-trasa");
            Asystent.pokazCzyn(a, Asystent.zrozum(r, mowa("jedź do krakowa przez szczecin", 1))); ma("Dobrze zrozumiałem?"); zrob(a, pf + "9-pytanie");
            Asystent.pokazCzyn(a, r.dla("pogoda", "jaka pogoda")); zrob(a, pf + "5-odpowiedz"); Asystent.zamknij(a);
            a.pokazSzybkie(); zrob(a, pf + "6-szybkie"); a.szybkie.zamknij();
            wywolaj(a, "pokaz", "radio"); zrob(a, pf + "7-podstrona");
        }
        Asystent.pokazCzyn(a, r.dla("asystent.pomoc", "")); zrob(a, "n125-pomoc");
        Rozkazy.Czyn d = Rozkazy.odp(R.drawable.ic_calendar, "Bardzo długi tytuł spotkania z klientem w sprawie mieszkania na sprzedaż przy parku", "Jutro 14:00, Aleja Profesora Bardzo Długiego Nazwiska 123/45, Lublin-Czechów Północny, klatka druga"); Asystent.pokazCzyn(a, d); zrob(a, "n125-dlugie"); Asystent.zamknij(a);
        try (java.io.FileWriter fw = new java.io.FileWriter("build/ekrany/nowe125.txt")) { for (String x : SkrajneTest.RAPORT) fw.write(x); }
        ac.pause().stop().destroy();
    }
    private static void zrob(Glowna a, String n) throws Exception {
        ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, n, true);
        // panel leży na całym oknie, nie na samym ekranie X5
        if (Asystent.widok() != null) { android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888); a.root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)); a.root.layout(0, 0, 1280, 720); a.root.draw(new android.graphics.Canvas(b)); try (java.io.FileOutputStream o = new java.io.FileOutputStream("build/ekrany/" + n + ".png")) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); } }
    }
}
