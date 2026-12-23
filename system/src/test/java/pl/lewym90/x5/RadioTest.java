package pl.lewym90.x5;

import android.graphics.Bitmap;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;

/** Od 1.22: Radio FM – rozpoznawanie stacji, odbiór ze znaczników radia, ulubione, tytuły ze strumienia, ekrany. Zrzuty n122-*.png. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class RadioTest {
    private final android.app.Application c = RuntimeEnvironment.getApplication();

    @After public void koniec() { RadioFm.wyczysc(); Stacje.zapomnijMiejsce(); RadioInternet.ustawTytul("", "", ""); RadioInternet.stan = RadioInternet.NIC; RadioInternet.stacja = null; RadioInternet.komunikat = ""; RadioEkran.widok = 0; ustawInternet(true); }

    private static void ustawInternet(boolean jest) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) RuntimeEnvironment.getApplication().getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        android.net.NetworkCapabilities nc = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
        if (jest) org.robolectric.Shadows.shadowOf(nc).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(cm.getActiveNetwork(), nc);
    }

    private static void strojenie(int f) { Bundle b = new Bundle(); b.putInt("band", 0); b.putInt("freq", f); RadioFm.status(1, b); }
    private static void paczka(String ps, boolean stereo) { Bundle b = new Bundle(); b.putString("psName", ps); b.putInt("radiostatus", (stereo ? 0x88800000 : 0x08800000) | (ps.isEmpty() ? 0 : 0x00200000)); RadioFm.status(11, b); }
    /** n sekund nadawania: stereo co „co” paczek gubione (0 = nigdy). */
    private static void nadaje(String ps, int n, int co) { for (int i = 0; i < n; i++) { RadioFm.zegar += 1000; paczka(ps, co == 0 || i % co != 0); } }

    @Test public void rozpoznawanieStacji() {
        Stacje.wczytaj(c); Stacje.zapomnijMiejsce(); Stacje.pozycja(c, 51.24, 22.55);
        assertEquals("Lublin", Stacje.miasto());
        // nazwy dokładnie takie, jakie radio pokazało w raportach z auta
        String[][] r = { { "R.Freee ", "freee" }, { "RMF FM", "rmf" }, { "RadioZET", "zet" }, { "> ESKA <", "eska" }, { "JEDYNKA", "jedynka" }, { "+PLUS+", "plus" }, { "R MARYJA", "maryja" }, { "TOK FM", "tok" }, { "VOX FM", "vox" }, { "R.Lublin", "lublin" }, { "Zlote", "zlote" }, { "Przeboje", "zlote" } };
        for (String[] x : r) { Stacje.Stacja s = Stacje.poRds(x[0]); assertNotNull(x[0], s); assertEquals(x[1], s.id); }
        assertNull(Stacje.poRds("Edyta")); assertNull(Stacje.poRds("Dzien w")); assertNull(Stacje.poRds(""));
        // przewijany tekst na 95,6 → z wykazu; bez RDS też
        assertEquals("zlote", Stacje.stacja(c, 9560, Arrays.asList("Edyta", "Gorniak")).id);
        assertEquals("Radio ZET", Stacje.stacja(c, 10700, new ArrayList<>()).nazwa);
        assertEquals("Stacja 94,4", Stacje.stacja(c, 9440, new ArrayList<>()).nazwa);
        // ulubiona to stacja: w Krakowie inna częstotliwość, RMF MAXX i ESKA ROCK są tam na FM
        assertEquals(8930, ulub("rmf").f); assertEquals(0, ulub("maxx").f);
        assertTrue(Stacje.pozycja(c, 50.06, 19.95));
        assertEquals(9600, ulub("rmf").f); assertEquals(9670, ulub("maxx").f); assertEquals(10490, ulub("eskarock").f); assertEquals(0, ulub("freee").f);
        assertTrue(Stacje.pozycja(c, 50.87, 20.63)); assertNull(Stacje.miasto()); assertTrue(Stacje.wOkolicy(c).isEmpty()); assertEquals(0, ulub("rmf").f);
        // w trasie zapamiętuje, co usłyszał
        Stacje.zmierzono(c, 8820, 5, "RMF FM"); assertEquals(8820, ulub("rmf").f); assertEquals(1, Stacje.wOkolicy(c).size());
        Stacje.pozycja(c, 51.24, 22.55); assertEquals(8930, ulub("rmf").f);
        Stacje.zapomnijPomiary(c);
    }
    private Stacje.Stacja ulub(String id) { for (Stacje.Stacja s : Stacje.ulubione(c)) if (s.id.equals(id)) return s; throw new AssertionError(id); }

    @Test public void odbiorZeZnacznikow() {
        RadioFm.wyczysc(); RadioFm.zegar = 1_000_000; Stacje.wczytaj(c); Stacje.pozycja(c, 51.24, 22.55);
        strojenie(8990); assertEquals(-1, RadioFm.jakosc());
        nadaje("R.Freee ", 24, 17); assertEquals("czysta stacja z auta: stereo ok. 94%", 5, RadioFm.jakosc());
        assertEquals("freee", Stacje.stacja(c, 8990, RadioFm.nazwyRds()).id);
        strojenie(8930); paczka("R.Freee ", true); assertTrue("stara nazwa tuż po przestrojeniu", RadioFm.nazwyRds().isEmpty());
        RadioFm.zegar += 3000; nadaje("RMF FM", 24, 2); assertEquals("trzeszczące RMF z auta: stereo ok. 55%", 3, RadioFm.jakosc()); assertEquals("Odbiór się waha", RadioFm.opisOdbioru(3));
        strojenie(9290); nadaje("", 24, 1); assertEquals(1, RadioFm.jakosc());
        assertEquals("mono, ale równo", 3, RadioFm.ocena(0, 1)); assertEquals("bez RDS, czysto", 4, RadioFm.ocena(1, 0));
    }

    @Test public void ulubione() {
        Stacje.wczytaj(c); Stacje.pozycja(c, 51.24, 22.55); c.getSharedPreferences("x5", 0).edit().remove("radio_ulubione").commit();
        assertEquals(6, Stacje.ulubione(c).size());
        int z = Stacje.usun(c, "eska"); assertEquals(2, z); assertFalse(Stacje.ulubiona(c, "eska"));
        assertTrue(Stacje.dodaj(c, Stacje.katalog("eska"), z)); assertEquals("eska", Stacje.ulubione(c).get(2).id);
        assertTrue(Stacje.dodaj(c, Stacje.nieznana(9440, "Moje FM"), -1)); assertEquals("Moje FM", Stacje.ulubione(c).get(6).nazwa); assertEquals(9440, Stacje.ulubione(c).get(6).f);
        assertFalse("tylko 7 miejsc", Stacje.dodaj(c, Stacje.katalog("tok"), -1));
        c.getSharedPreferences("x5", 0).edit().remove("radio_ulubione").commit();
    }

    @Test public void tytulyIStrumienie() throws Exception {
        Stacje.wczytaj(c); Stacje.Stacja rmf = Stacje.katalog("rmf"), eska = Stacje.katalog("eska");
        assertArrayEquals(new String[] { "Długa prosta", "Zespół Testowy" }, RadioInternet.rozbierz("StreamTitle='Zespół Testowy - Długa prosta';StreamUrl='';", rmf));
        assertArrayEquals(new String[] { "Don't Go", "Ktoś" }, RadioInternet.rozbierz("StreamTitle='Ktoś - Don't Go';", rmf));
        assertArrayEquals(new String[] { "Światła Na Moście", "ABBA" }, RadioInternet.rozbierz("StreamTitle='ABBA - ŚWIATŁA NA MOŚCIE';", rmf));
        assertArrayEquals(new String[] { "Touch", "Little Mix" }, RadioInternet.rozbierz("StreamTitle='ESKA Warszawa: Little Mix - Touch';", eska));
        assertArrayEquals(new String[] { "Dzień Jeden w Roku", "Czerwone Gitary" }, RadioInternet.rozbierz("StreamTitle='VOX FM: Czerwone Gitary - Dzień Jeden w Roku';", Stacje.katalog("vox")));
        assertArrayEquals(new String[] { "Worlds Greatest!", "Lil Nas X" }, RadioInternet.rozbierz("StreamTitle='LIL NAS X / WORLDS GREATEST!';", Stacje.katalog("rock")));
        assertNull(RadioInternet.rozbierz("StreamTitle='ZLOTE PRZEBOJE / ZLOTE PRZEBOJE';", Stacje.katalog("zlote"))); assertNull(RadioInternet.rozbierz("StreamTitle='RADIO POGODA / RADIO POGODA';", Stacje.katalog("pogoda")));
        for (String x : new String[] { "StreamTitle='';", "StreamTitle='RMF FM';", "StreamTitle='RMF FM - Najlepsza muzyka';", "StreamTitle='REKLAMA - spot 12';", "brak" }) assertNull(x, RadioInternet.rozbierz(x, rmf));
        assertEquals("Żółć", RadioInternet.tekst("Żółć".getBytes("UTF-8"))); assertEquals("Żółć", RadioInternet.tekst("Żółć".getBytes("windows-1250")));
        String j = "[{\"name\":\"RMF FM\",\"url_resolved\":\"http://a/48\",\"codec\":\"AAC+\",\"bitrate\":48,\"lastcheckok\":1,\"favicon\":\"\"},{\"name\":\"RMF Fmaxx inne\",\"url_resolved\":\"http://zly\",\"codec\":\"MP3\",\"bitrate\":128},"
                + "{\"name\":\"RMF FM \",\"url_resolved\":\"http://b/128\",\"codec\":\"MP3\",\"bitrate\":128,\"lastcheckok\":1,\"favicon\":\"https://x/logo.png\"},{\"name\":\"rmf fm\",\"url_resolved\":\"http://c/x.pls\",\"codec\":\"MP3\",\"bitrate\":128},{\"name\":\"RMF FM\",\"url_resolved\":\"http://d\",\"codec\":\"MP3\",\"bitrate\":128,\"lastcheckok\":0}]";
        String[] logo = { "" };
        assertEquals(Arrays.asList("http://b/128", "http://a/48"), Stacje.wybierz(j, rmf.szukaj, logo)); assertEquals("https://x/logo.png", logo[0]);
        String e = "[{\"name\":\"Radio Eska Warszawa\",\"url_resolved\":\"http://waw\",\"codec\":\"MP3\",\"bitrate\":128},{\"name\":\"Radio ESKA Lublin\",\"url_resolved\":\"http://lub\",\"codec\":\"MP3\",\"bitrate\":128}]";
        assertEquals("http://lub", Stacje.wybierz(e, eska.szukaj, null).get(0));
    }

    @Test public void opisZPrawdziwegoStrumienia() throws Exception {
        // mały serwer ICY: 64 bajty dźwięku, pusty opis, znowu dźwięk, opis
        java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> { try (java.net.Socket k = s.accept()) { byte[] b = new byte[2048]; k.getInputStream().read(b); java.io.OutputStream o = k.getOutputStream(); o.write("HTTP/1.1 200 OK\r\nicy-metaint: 64\r\nContent-Type: audio/mpeg\r\nConnection: close\r\n\r\n".getBytes()); o.write(new byte[64]); o.write(0); o.write(new byte[64]); byte[] m = Arrays.copyOf("StreamTitle='Ktoś - Coś';".getBytes("UTF-8"), 32); o.write(2); o.write(m); o.flush(); Thread.sleep(200); } catch (Exception ignored) { } });
        t.start();
        String x = RadioInternet.icy("http://127.0.0.1:" + s.getLocalPort() + "/"); s.close();
        assertArrayEquals(new String[] { "Coś", "Ktoś" }, RadioInternet.rozbierz(x, Stacje.katalogDo(c, "rmf")));
    }

    // ================================================================== ekran
    /** Udawane fabryczne radio: sesja com.imotor.fmam, która gra. */
    static void fmGra(Glowna a, boolean gra) throws Exception {
        MediaSession ms = new MediaSession(a, "fm"); MediaController k = ms.getController();
        org.robolectric.shadows.ShadowMediaController sk = org.robolectric.Shadows.shadowOf(k); sk.setPackageName(Odtwarzacz.P_FM);
        sk.setPlaybackState(new PlaybackState.Builder().setState(gra ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0, 1).build());
        wywolaj(a.odt, "nowaLista", Collections.singletonList(k));
    }
    private static void napisy(View v, List<String> o) { if (v.getVisibility() != View.VISIBLE) return; if (v instanceof TextView && ((TextView) v).length() > 0) o.add(((TextView) v).getText().toString().replace('\n', ' ')); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) napisy(((ViewGroup) v).getChildAt(i), o); }
    private static List<String> napisy(Glowna a) { List<String> o = new ArrayList<>(); napisy(a.ekran, o); return o; }
    private static View opisany(View v, String o) { if (o.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View w = opisany(((ViewGroup) v).getChildAt(i), o); if (w != null) return w; } return null; }
    private static void stuk(Glowna a, String opis) { View v = opisany(a.ekran, opis); assertNotNull("brak przycisku: " + opis, v); v.performClick(); ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); }
    private static void ma(Glowna a, String t) { List<String> n = napisy(a); for (String x : n) if (x.contains(t)) return; fail("brak „" + t + "” w " + n); }
    private static void zrob(Glowna a, String n) throws Exception { ShadowLooper.idleMainLooper(120, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, n, false); }

    @Test public void ekrany122() throws Exception {
        java.lang.reflect.Field py = RadioInternet.class.getDeclaredField("pyta"); py.setAccessible(true); py.set(null, true);   // bez prawdziwych tytułów z sieci
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(ac, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        p.edit().remove("radio_ulubione").remove("radio_pomiary").putLong("radio_logo_t_rmf", Long.MAX_VALUE / 2).commit();
        for (String id : new String[] { "zet", "eska", "maxx", "freee", "eskarock", "jedynka", "lublin", "trojka", "zlote", "maryja", "vox", "classic", "wnet", "tok", "dwojka", "pr24", "centrum", "radio929", "plus", "krp", "rdc" }) p.edit().putLong("radio_logo_t_" + id, Long.MAX_VALUE / 2).commit();
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        Stacje.pozycja(a, 51.24, 22.55);
        for (String tr : tryby) for (String s : style) {
            String pf = "n122-" + s + "-" + tr + "-";
            p.edit().putString("tryb", tr).putString("styl_startu", s).remove("radio_ulubione").commit();
            RadioInternet.stan = RadioInternet.NIC; RadioInternet.stacja = null; RadioFm.wyczysc(); RadioFm.zegar = 1_000_000; fmGra(a, true); ustawInternet(true); RadioEkran.widok = 0;
            strojenie(8930); nadaje("RMF FM", 24, 0);
            RadioInternet.ustawTytul("rmf", "Długa prosta do domu (wersja koncertowa z orkiestrą)", "Pasmo Ruchu i Goście");
            wywolaj(a, "pokaz", "radio"); ma(a, "Czysty odbiór"); ma(a, "Długa prosta"); ma(a, "89,3 MHz"); zrob(a, pf + "1-gra");
            // trzeszczy: po 8 s podpowiedź internetu
            RadioInternet.ustawTytul("", "", ""); strojenie(10360); nadaje("> ESKA <", 24, 2); for (int i = 0; i < 12; i++) { RadioFm.tik(true); RadioFm.zegar += 1000; paczka("> ESKA <", i % 2 == 0); }
            a.radioEkran.odswiez(); ma(a, "Odbiór się waha"); ma(a, "Słuchaj przez internet"); zrob(a, pf + "2-slabo");
            // serduszko i cofnij
            strojenie(8990); nadaje("R.Freee ", 24, 0); RadioInternet.ustawTytul("freee", "Światła na moście", "Północna Strona"); a.radioEkran.odswiez();
            stuk(a, "Usuń z ulubionych"); assertFalse(Stacje.ulubiona(a, "freee")); ma(a, "usunięte z ulubionych"); zrob(a, pf + "3-cofnij");
            View cof = tekstem(a.ekran, "Cofnij"); cof.performClick(); assertEquals("freee", Stacje.ulubione(a).get(4).id); assertNull(tekstem(a.ekran, "Cofnij"));
            // przez internet
            RadioInternet.stacja = ulubA(a, "rmf"); RadioInternet.stan = RadioInternet.GRA; RadioInternet.ustawTytul("rmf", "Światła na moście", "Północna Strona"); a.radioEkran.odswiez(); ma(a, "Gra przez internet"); ma(a, "Wróć na FM 89,3"); zrob(a, pf + "4-internet");
            RadioInternet.stan = RadioInternet.NIC; RadioInternet.stacja = null;
            // wszystkie stacje
            Stacje.zapomnijPomiary(a); Stacje.zmierzono(a, 10700, 5, "RadioZET"); Stacje.zmierzono(a, 8930, 3, "RMF FM"); Stacje.zmierzono(a, 9820, 1, "");
            RadioEkran.widok = RadioEkran.STACJE; a.radioEkran.odswiez(); ma(a, "Wszystkie stacje w okolicy"); ma(a, "Radio Lublin"); assertTrue("najlepsza pierwsza", napisy(a).indexOf("107,0 MHz") < napisy(a).indexOf("89,3 MHz")); zrob(a, pf + "5-stacje");
            stuk(a, "Wróć do radia");
            stuk(a, "Odbiór radia"); ma(a, "Trzymaj moją stację"); zrob(a, pf + "6-odbior");
            a.onBackPressed(); assertEquals(RadioEkran.GLOWNY, RadioEkran.widok); ma(a, "Wszystkie stacje");
            // nic nie gra
            fmGra(a, false); a.radioEkran.odswiez(); ma(a, "Pauza"); zrob(a, pf + "7-pauza");
            fmGra(a, true); strojenie(8930); nadaje("RMF FM", 6, 0); RadioInternet.ustawTytul("rmf", "Światła na moście", "Północna Strona"); wywolaj(a, "pokaz", "start"); ma(a, "Światła na moście"); zrob(a, pf + "8-start");
            wywolaj(a, "pokaz", "muzyka"); ma(a, "Północna Strona"); zrob(a, pf + "9-muzyka");
        }
        // trasa: nieznana okolica
        Stacje.pozycja(a, 50.87, 20.63); RadioEkran.widok = RadioEkran.STACJE; wywolaj(a, "pokaz", "radio"); ma(a, "Szukaj stacji"); zrob(a, "n122-trasa");
        // skrajne: długa nazwa, wielkie logo
        Stacje.pozycja(a, 51.24, 22.55); RadioEkran.widok = 0; strojenie(10170); nadaje("KRP", 24, 0); RadioInternet.ustawTytul("krp", "Bardzo długi tytuł audycji o wszystkim i o niczym, część dwunasta (powtórka z zeszłego tygodnia)", "Wykonawca z bardzo długą nazwą i jego przyjaciele z całej okolicy, gościnnie orkiestra"); a.radioEkran.odswiez(); zrob(a, "n122-dlugie");
        List<String> r = new ArrayList<>(SkrajneTest.RAPORT);
        try (java.io.FileWriter fw = new java.io.FileWriter("build/ekrany/nowe122.txt")) { for (String x : r) fw.write(x); }
        py.set(null, false);
        ac.pause().stop().destroy();
    }
    private static View tekstem(View v, String t) { if (v instanceof TextView && t.contentEquals(((TextView) v).getText())) return v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View w = tekstem(((ViewGroup) v).getChildAt(i), t); if (w != null) return w; } return null; }
    private static Stacje.Stacja ulubA(Glowna a, String id) { for (Stacje.Stacja s : Stacje.ulubione(a)) if (s.id.equals(id)) return s; return null; }

    @Test public void logoNaKafelku() {
        Bitmap b = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFFFFFFF); Bitmap k = Stacje.kwadrat(b);
        assertEquals(320, k.getWidth()); assertEquals(0xFFFFFFFF, k.getPixel(5, 5));
        Bitmap j = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888); for (int y = 60; y < 140; y++) for (int x = 60; x < 140; x++) j.setPixel(x, y, 0xFFFFFFFF);
        assertEquals("białe logo na przezroczystym dostaje ciemne tło", 0xFF23262C, Stacje.kwadrat(j).getPixel(5, 5));
    }
}
