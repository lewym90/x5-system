package pl.lewym90.x5;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;
import static pl.lewym90.x5.WygladyTest.zrzut;

/** Karta Kalendarza (kafelek „Kalendarz” w doku) w pięciu wyglądach Startu, jasna i ciemna, plus stany i Ustawienia → Samochód. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class KalendarzTest {

    static Dane.Wpis wpis(long start, long koniec, String tytul, String miejsce, int kolor) {
        Dane.Wpis x = new Dane.Wpis();
        x.data = new SimpleDateFormat("yyyy-MM-dd").format(new Date(start));
        x.startMs = start; x.koniecMs = koniec;
        x.start = new SimpleDateFormat("H:mm").format(new Date(start)); x.koniec = new SimpleDateFormat("H:mm").format(new Date(koniec));
        x.tytul = tytul; x.miejsce = miejsce; x.kolor = kolor;
        return x;
    }

    static long dzien(int za, int godz, int min) {
        Calendar k = Calendar.getInstance();
        k.add(Calendar.DAY_OF_MONTH, za);
        k.set(Calendar.HOUR_OF_DAY, godz); k.set(Calendar.MINUTE, min); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    static Dane.Wpis calyDzien(int za, String tytul, int kolor, boolean zadanie) {
        Dane.Wpis x = wpis(dzien(za, 0, 0), dzien(za, 23, 59), tytul, "", kolor);
        x.calyDzien = true; x.zadanie = zadanie; x.start = ""; x.koniec = "";
        return x;
    }

    static List<Dane.Wpis> plan() {
        long t = System.currentTimeMillis();
        List<Dane.Wpis> w = new ArrayList<>();
        w.add(wpis(t + 50 * 60_000L, t + 140 * 60_000L, "Kolacja u rodziców", "Grodzka 7, Lublin", 0xFFFF3B30));
        w.add(calyDzien(1, "Urodziny Kasi", 0xFFAF52DE, false));
        w.add(wpis(dzien(1, 9, 30), dzien(1, 10, 30), "Oglądanie mieszkania na Kazimierzu", "Józefa 12, Kraków", 0xFF0A84FF));
        w.add(wpis(dzien(1, 13, 0), dzien(1, 14, 0), "Notariusz – umowa przedwstępna", "Rynek Główny 28, Kraków", 0xFFFF9500));
        w.add(wpis(dzien(2, 10, 0), dzien(2, 11, 30), "Przegląd X5", "BMW Serwis, Lublin", 0xFF34C759));
        w.add(calyDzien(2, "Zapłacić OC", 0xFFFF3B30, true));
        w.add(wpis(dzien(3, 18, 0), dzien(3, 19, 30), "Siłownia", "", 0xFF34C759));
        return w;
    }

    static void otworz(Glowna a) throws Exception {
        wywolaj(a, "pokazKalendarz");
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
    }

    @Test public void kartaKalendarza() throws Exception {
        new File("build/ekrany").mkdirs();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = c.get();
        ustaw(a, "pobieraPogode", true);
        c.start().resume().visible();
        ShadowLooper.idleMainLooper();
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("tlo", "bmw").putInt("kolor", 1).putString("kalendarz", "https://example.org/widget/abc").commit();

        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = 6; p.odcz = 2; p.kod = 3; p.status = "SUCHO"; p.poziom = 0; p.linia2 = "Bez opadów 12 godz."; p.linia3 = "Jutro 5° / 10°";
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25;
        ustaw(a, "pogoda", p);
        ustaw(a, "wpisy", plan());
        ustaw(a, "kalendarzPobrany", System.currentTimeMillis());

        File mp = MapaOffline.plik(a);
        File wieksza = new File("/tmp/mapa/makieta.mbtiles");
        if (wieksza.exists()) java.nio.file.Files.copy(wieksza.toPath(), mp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        else try (java.io.InputStream in = getClass().getResourceAsStream("/mapa-test.mbtiles"); java.io.FileOutputStream out = new java.io.FileOutputStream(mp)) {
            byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        MapaOffline.odswiez();
        android.location.Location l = new android.location.Location("gps");
        l.setLatitude(51.240136); l.setLongitude(22.548792); l.setSpeed(13.4f); l.setBearing(115.5f); l.setTime(System.currentTimeMillis());
        wywolaj(a, "nowaPozycja", l);
        Nawigacja n = a.nawi;
        n.cele.clear();
        n.cele.add(new String[] { "Galeria Olimp", "Al. Spółdzielczości Pracy 34", "51.268", "22.548", "recent" });
        n.cele.add(new String[] { "Stare Miasto", "Lublin", "51.248", "22.568", "recent" });

        String[] style = { "klasyczny", "mapa", "zegary", "nastroj", "szyba", "ceramika" };
        for (String tr : new String[] { "ciemny", "jasny" }) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).commit();
            for (String s : style) {
                a.getSharedPreferences("x5", 0).edit().putString("styl_startu", s).commit();
                wywolaj(a, "pokaz", "start");
                otworz(a);
                assertNotNull("karta otwarta: " + s, a.karta);
                zrzut(a, "kal-" + s + "-" + tr);
                // drugie stuknięcie w „Kalendarz” zamyka kartę
                wywolaj(a, "pokazKalendarz");
                assertNull(a.karta);
            }
        }
        // z innego ekranu: kafelek w doku przechodzi na Start i otwiera kartę
        wywolaj(a, "pokaz", "muzyka");
        wywolaj(a, "pokazKalendarz");
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertEquals("start", a.biezacy);
        assertNotNull(a.karta);
        wywolaj(a, "pokaz", "ustawienia");
        assertNull(a.karta);

        // stany: tylko jeden wpis, wolne, niepołączony
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").putString("styl_startu", "mapa").commit();
        List<Dane.Wpis> jeden = new ArrayList<>(); jeden.add(plan().get(0));
        ustaw(a, "wpisy", jeden);
        wywolaj(a, "pokaz", "start"); otworz(a); zrzut(a, "kal-stan-jeden");
        ustaw(a, "wpisy", new ArrayList<Dane.Wpis>());
        wywolaj(a, "pokaz", "start"); otworz(a); zrzut(a, "kal-stan-wolne");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("styl_startu", "szyba").remove("kalendarz").commit();
        wywolaj(a, "pokaz", "start"); otworz(a); zrzut(a, "kal-stan-niepolaczony");
        a.getSharedPreferences("x5", 0).edit().putString("kalendarz", "https://example.org/widget/abc").commit();

        // Ustawienia → Samochód
        for (String tr : new String[] { "ciemny", "jasny" }) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).commit();
            ustaw(a, "sekcja", "samochod");
            wywolaj(a, "pokaz", "ustawienia");
            zrzut(a, "ustawienia-samochod-" + tr);
        }
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        c.pause().stop().destroy();
    }
}
