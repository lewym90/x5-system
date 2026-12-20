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

import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;
import static pl.lewym90.x5.WygladyTest.zrzut;

/** Ekrany poza Startem (Muzyka, Telefon, Aplikacje, Ustawienia) w pięciu wyglądach, jasne i ciemne – zrzuty styl-*.png. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class StyleEkranowTest {

    /** Wspólne przygotowanie: pogoda, Kalendarz, mapa i pozycja, muzyka z okładką. */
    static Glowna przygotuj(ActivityController<Glowna> c, boolean muzyka) throws Exception {
        new File("build/ekrany").mkdirs();
        Glowna a = c.get();
        ustaw(a, "pobieraPogode", true);
        c.start().resume().visible();
        ShadowLooper.idleMainLooper();
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("tlo", "bmw").putInt("kolor", 1).putString("kalendarz", "https://example.org/widget/abc").commit();
        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = 6; p.odcz = 2; p.kod = 3; p.status = "SUCHO"; p.poziom = 0; p.linia2 = "Bez opadów 12 godz."; p.linia3 = "Jutro 5° / 10°";
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25;
        ustaw(a, "pogoda", p);
        ustaw(a, "wpisy", KalendarzTest.plan());
        ustaw(a, "kalendarzPobrany", System.currentTimeMillis());
        File mp = MapaOffline.plik(a);
        File wieksza = new File("/tmp/mapa/makieta.mbtiles");
        if (wieksza.exists()) java.nio.file.Files.copy(wieksza.toPath(), mp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        else try (java.io.InputStream in = StyleEkranowTest.class.getResourceAsStream("/mapa-test.mbtiles"); java.io.FileOutputStream out = new java.io.FileOutputStream(mp)) {
            byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        MapaOffline.odswiez();
        android.location.Location l = new android.location.Location("gps");
        l.setLatitude(51.240136); l.setLongitude(22.548792); l.setSpeed(13.4f); l.setBearing(115.5f); l.setTime(System.currentTimeMillis());
        wywolaj(a, "nowaPozycja", l);
        // telefon: zgody, przykładowa książka i historia (wymyślone osoby)
        org.robolectric.Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.READ_CALL_LOG,
                android.Manifest.permission.CALL_PHONE);
        java.util.List<Telefon.Kontakt> kon = new java.util.ArrayList<>();
        String[][] osoby = { { "Mama", "+48 601 234 567" }, { "Tata", "+48 602 345 678" }, { "Ania Kowalska", "+48 603 111 222" }, { "Bartek Nowak", "+48 604 222 333" },
                { "Biuro AM Nieruchomości", "+48 12 345 67 89" }, { "Czesiek Mechanik", "+48 605 333 444" }, { "Dentysta Kraków", "+48 12 222 33 44" },
                { "Ewa Zielińska", "+48 606 444 555" }, { "Grzegorz Wiśniewski", "+48 607 555 666" }, { "Kasia", "+48 608 666 777" }, { "Krzysztof Lewandowski", "+48 609 777 888" },
                { "Łukasz Wójcik", "+48 610 888 999" }, { "Magda", "+48 611 999 000" }, { "Marek Kamiński", "+48 612 000 111" }, { "Notariusz Rynek", "+48 12 421 00 00" },
                { "Ola Dąbrowska", "+48 613 121 212" }, { "Piotr Mazur", "+48 614 232 323" }, { "Serwis BMW Lublin", "+48 81 444 55 66" }, { "Tomek", "+48 615 343 434" },
                { "Wojtek Krawczyk", "+48 616 454 545" }, { "Zosia", "+48 617 565 656" }, { "Żaneta Pawlak", "+48 618 676 767" } };
        for (String[] x : osoby) { Telefon.Kontakt k = new Telefon.Kontakt(); k.nazwa = x[0]; k.numery.add(new Telefon.Numer(x[1], "komórka")); k.litera = Telefon.litera(x[0]); kon.add(k); }
        kon.get(0).numery.add(new Telefon.Numer("+48 81 532 10 10", "dom"));
        java.util.List<Telefon.Polaczenie> his = new java.util.ArrayList<>();
        Object[][] pol = { { "Mama", "+48 601 234 567", 2, 25L }, { "Biuro AM Nieruchomości", "+48 12 345 67 89", 1, 95L }, { "", "+48 500 600 700", 3, 180L },
                { "Kasia", "+48 608 666 777", 2, 60 * 26L }, { "Mama", "+48 601 234 567", 1, 60 * 28L }, { "Serwis BMW Lublin", "+48 81 444 55 66", 2, 60 * 50L },
                { "Tomek", "+48 615 343 434", 3, 60 * 75L }, { "Mama", "+48 601 234 567", 2, 60 * 24 * 3L }, { "Kasia", "+48 608 666 777", 1, 60 * 24 * 4L } };
        for (Object[] x : pol) { Telefon.Polaczenie p2 = new Telefon.Polaczenie(); p2.nazwa = (String) x[0]; p2.numer = (String) x[1]; p2.typ = (Integer) x[2]; p2.czas = System.currentTimeMillis() - (Long) x[3] * 60_000L; p2.typNumeru = "komórka"; his.add(p2); }
        Telefon.kontakty = kon; Telefon.ostatnie = his; Telefon.wczytano = System.currentTimeMillis() + 3600_000L;
        // aplikacje źródeł muzyki (chipy na ekranie Muzyka)
        for (String pk : new String[] { "com.imotor.btmusic", "com.imotor.fmam", "com.ex.dabplayer.pad", "com.spotify.music", "com.google.android.youtube" }) {
            android.content.pm.PackageInfo pi = new android.content.pm.PackageInfo(); pi.packageName = pk;
            pi.applicationInfo = new android.content.pm.ApplicationInfo(); pi.applicationInfo.packageName = pk;
            org.robolectric.Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
        }
        Object o = a.odt;
        java.lang.reflect.Field fd = o.getClass().getDeclaredField("dziala"); fd.setAccessible(true); fd.set(o, true);
        if (muzyka) {
            android.media.session.MediaSession ses = new android.media.session.MediaSession(a, "test");
            android.media.session.MediaController mc = ses.getController();
            org.robolectric.shadows.ShadowMediaController smc = org.robolectric.Shadows.shadowOf(mc);
            smc.setPackageName("com.android.bluetooth");
            smc.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "Długa prosta")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "Pasmo Ruchu")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ALBUM, "Nocne trasy")
                    .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, WygladyTest.okladka())
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 238000).build());
            smc.setPlaybackState(new android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PLAYING, 102000, 0f).build());
            java.lang.reflect.Field fk = o.getClass().getDeclaredField("kontroler"); fk.setAccessible(true); fk.set(o, mc);
        }
        return a;
    }

    /** Przewija panel Ustawień na sam dół; false, gdy wszystko i tak się mieści. */
    static boolean przewinUstawienia(Glowna a) {
        java.util.ArrayDeque<android.view.View> q = new java.util.ArrayDeque<>();
        q.add(a.getWindow().getDecorView());
        android.widget.ScrollView naj = null; int zapas = 0;
        while (!q.isEmpty()) {
            android.view.View v = q.poll();
            if (v instanceof android.widget.ScrollView && ((android.widget.ScrollView) v).getChildCount() > 0) {
                android.widget.ScrollView sv = (android.widget.ScrollView) v;
                int z = sv.getChildAt(0).getHeight() - sv.getHeight();
                if (z > zapas) { zapas = z; naj = sv; }
            }
            if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) q.add(((android.view.ViewGroup) v).getChildAt(i));
        }
        if (naj == null || zapas < 24) return false;
        naj.scrollTo(0, zapas);
        ShadowLooper.idleMainLooper();
        return true;
    }

    @Test public void ekranyWeWszystkichWygladach() throws Exception {
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = przygotuj(c, true);
        // /tmp/x5-ekrany.txt (opcjonalnie, do szybkich prób): 1. linia – wyglądy, 2. – ekrany, 3. – motywy (po przecinku)
        String[] wybor = { "klasyczny,mapa,zegary,nastroj,szyba,ceramika", "muzyka,telefon,aplikacje,ustawienia-dozrobienia,ustawienia-wyglad,ustawienia-mapa,ustawienia-fotoradary,ustawienia-kalendarz,ustawienia-telefon,ustawienia-samochod,ustawienia-kilometrowka,ustawienia-system,ustawienia-diagnostyka", "ciemny,jasny" };
        File wf = new File("/tmp/x5-ekrany.txt");
        if (wf.exists()) { String[] l = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); for (int i = 0; i < Math.min(3, l.length); i++) if (!l[i].trim().isEmpty()) wybor[i] = l[i].trim(); }
        String[] style = wybor[0].split(","), ekrany = wybor[1].split(",");
        for (String tr : wybor[2].split(",")) {
            for (String s : style) {
                a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
                for (String ek : ekrany) {
                    if (ek.startsWith("ustawienia-")) { ustaw(a, "sekcja", ek.substring(11)); wywolaj(a, "pokaz", "ustawienia"); }
                    else wywolaj(a, "pokaz", ek);
                    zrzut(a, "styl-" + s + "-" + tr + "-" + ek);
                    // dłuższa sekcja Ustawień: też jej dół (przewinięta palcem)
                    if (ek.startsWith("ustawienia-") && przewinUstawienia(a)) zrzut(a, "styl-" + s + "-" + tr + "-" + ek + "-dol");
                }
            }
        }
        // okna Telefonu: „Dzwonię do…” (odliczanie) i wybór numeru
        if (wybor[1].contains("telefon")) for (String s : new String[] { "zegary", "nastroj", "szyba", "ceramika" }) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", s.equals("nastroj") ? "jasny" : "ciemny").putString("styl_startu", s).commit();
            wywolaj(a, "pokaz", "telefon");
            a.telefon.dzwon("Kasia", "+48 608 666 777", "komórka");
            ShadowLooper.idleMainLooper(800, java.util.concurrent.TimeUnit.MILLISECONDS);
            EkranyTest.zapisz(a, "styl-" + s + "-telefon-dzwonie");
            a.telefon.zamknijNakladke();
            java.lang.reflect.Method wb = Telefon.class.getDeclaredMethod("wybierz", Telefon.Kontakt.class); wb.setAccessible(true);
            wb.invoke(a.telefon, Telefon.kontakty.get(0));
            EkranyTest.zapisz(a, "styl-" + s + "-telefon-numery");
            a.telefon.zamknijNakladke();
        }
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        c.pause().stop().destroy();
    }
}
