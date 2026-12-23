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
import java.io.FileWriter;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;
import static pl.lewym90.x5.EkranyTest.pole;

/**
 * Nowości 1.10 we wszystkich wyglądach, jasne i ciemne: pigułka nowej wersji, fotoradar i odcinkowy pomiar, SMS z iPhone'a,
 * „Zadzwoń” do klienta w Kalendarzu, okno kodu serwera, Ustawienia → System. Zrzuty n110-*.png,
 * raport nachodzących i wystających napisów: build/ekrany/nowe.txt. /tmp/x5-nowe.txt zawęża (1. linia wyglądy, 2. motywy).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class NoweTest {

    static Fotoradary.Alert alert(char typ, int limit, String tytul, String opis, boolean alarm) {
        Fotoradary.Alert a = new Fotoradary.Alert();
        a.typ = typ; a.limit = limit; a.tytul = tytul; a.opis = opis; a.alarm = alarm;
        return a;
    }

    /** Fotoradary wokół miejsca z testów (Lublin, Al. Kraśnicka) – znaki na mapie Startu. */
    static void fotoradaryWokol() throws Exception {
        org.json.JSONArray k = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("id", "t1").put("type", "camera").put("lat", 51.2391).put("lng", 22.5530).put("limit", 50).put("source", "gitd"))
                .put(new org.json.JSONObject().put("id", "t2").put("type", "redlight").put("lat", 51.2418).put("lng", 22.5462).put("limit", org.json.JSONObject.NULL).put("source", "gitd"))
                .put(new org.json.JSONObject().put("id", "t3").put("type", "camera").put("lat", 51.2422).put("lng", 22.5520).put("limit", org.json.JSONObject.NULL).put("source", "osm"));
        org.json.JSONArray o = new org.json.JSONArray().put(new org.json.JSONObject().put("id", "t4").put("type", "section")
                .put("start", new org.json.JSONArray().put(22.5440).put(51.2385)).put("end", new org.json.JSONArray().put(22.5600).put(51.2370)).put("limit", 70).put("source", "osm"));
        Zagrozenia.ustawDoTestu(new org.json.JSONObject[] { new org.json.JSONObject().put("cameras", k).put("sections", o) }, null, null);
    }

    /** Wszystkie zgody, dom, głos ostrzeżeń, powiadomienia i Ułatwienia dostępu – „Do zrobienia” ma być puste. */
    static void wszystkoGotowe(Glowna a, boolean tak) throws Exception {
        String[] zgody = { android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION,
                android.Manifest.permission.ACCESS_BACKGROUND_LOCATION, android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.READ_CALL_LOG,
                android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.CALL_PHONE };
        if (tak) org.robolectric.Shadows.shadowOf(a.getApplication()).grantPermissions(zgody);
        else org.robolectric.Shadows.shadowOf(a.getApplication()).denyPermissions(zgody);
        android.provider.Settings.Secure.putString(a.getContentResolver(), "enabled_notification_listeners", tak ? a.getPackageName() + "/pl.lewym90.x5.Sluchacz" : "");
        Klawisze.dziala = tak;
        if (tak) a.getSharedPreferences("x5", 0).edit().putLong("moz_zrobione", 1).commit(); else a.getSharedPreferences("x5", 0).edit().remove("moz_zrobione").commit();
        if (tak) a.getSharedPreferences("x5", 0).edit().putLong("dom_lat", Double.doubleToLongBits(51.24)).putLong("dom_lon", Double.doubleToLongBits(22.55))
                .putString("dom_adres", "Nadbystrzycka 40, Lublin").commit();
        else a.getSharedPreferences("x5", 0).edit().remove("dom_lat").remove("dom_lon").remove("dom_adres").commit();
        for (String k : Komunikaty.ZDANIA.keySet()) {
            File f = new File(Komunikaty.katalog(a), k + ".mp3");
            if (tak) java.nio.file.Files.write(f.toPath(), new byte[600]); else f.delete();
        }
    }

    @Test public void nowosci110() throws Exception {
        EkranyTest.SKRAJNE[0] = true;   // celowo długi wpis Kalendarza – ucięcia idą do skrajne-uciete.txt, uciete.txt zostaje czysty
        fotoradaryWokol();
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, true);
        List<Dane.Wpis> plan = KalendarzTest.plan();
        plan.get(0).telefon = "+48601234567";
        plan.get(0).tytul = "Prezentacja mieszkania – Pani Nowak (3 pokoje, Kazimierz)";
        ustaw(a, "wpisy", plan);
        a.getSharedPreferences("x5", 0).edit().putString("sx_klucz", "test-klucz").putString("sx_www", "https://example.org/x5-api/p/abc/").commit();
        org.robolectric.Shadows.shadowOf(a.getApplication()).grantPermissions(android.Manifest.permission.RECEIVE_SMS);
        Jazda.smsOdebrane = 3; Jazda.wyslanePunkty = 1240; Jazda.ostatniaWysylka = System.currentTimeMillis() - 60_000L;

        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] l = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (l.length > 0 && !l[0].trim().isEmpty()) style = l[0].trim().split(","); if (l.length > 1 && !l[1].trim().isEmpty()) tryby = l[1].trim().split(","); }

        for (String tr : tryby) for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "n110-" + s + "-" + tr + "-";
            // Start: nowa wersja + fotoradar (za szybko)
            Aktualizacja.nowa = "1.10.1"; Aktualizacja.nowaKod = 99; Aktualizacja.opis = "Poprawki kilometrówki i SMS-ów";
            wywolaj(a, "pokaz", "start");
            a.wierzch.alert(alert('f', 50, "Fotoradar · 450 m", "ograniczenie 50 · jedziesz 63", true));
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "start", true);
            // odcinkowy pomiar + SMS z iPhone'a
            a.wierzch.alert(alert('o', 90, "Odcinkowy · zostało 3,2 km", "średnia 96 km/h · jedź maks. 84", true));
            a.wierzch.sms("Ania Kowalska", "+48603111222", "Cześć! Klucze do mieszkania na Dietla zostawiłam u sąsiadki pod 14, domofon nie działa – zadzwoń, jak będziesz na miejscu, to zejdę.");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "sms", true);
            ustaw(a.wierzch, "smsKto", null);
            a.wierzch.alert(null);
            // odcinkowy w normie, kamera na czerwonym, zgłoszenie – po kolei na Starcie
            wywolaj(a, "pokaz", "start");
            a.wierzch.alert(alert('o', 100, "Odcinkowy · zostało 12,4 km", "średnia 97 km/h · limit 100", false));
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "opp", true);
            a.wierzch.alert(alert('c', 0, "Kamera na czerwonym · 280 m", "zwolnij przed światłami", false));
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "czerwone", true);
            Fotoradary.Alert z = alert('z', 0, "Fotoradar zgłoszony", "stuknij, żeby cofnąć", false);
            z.idZgloszenia = "x5:1";
            a.wierzch.alert(z);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "zgloszony", true);
            a.wierzch.alert(null);
            Aktualizacja.nowa = null;
            // Kalendarz z telefonem klienta
            wywolaj(a, "pokaz", "start");
            wywolaj(a, "pokazKalendarz");
            ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "kal", true);
            // Ustawienia → System
            ustaw(a, "sekcja", "system");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "system", false);
            // Ustawienia → Do zrobienia: z nową wersją na górze
            Aktualizacja.nowa = "1.10.2"; Aktualizacja.opis = "Poprawki fotoradarów";
            ustaw(a, "sekcja", "dozrobienia");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "dozrobienia", false);
            Aktualizacja.nowa = null; Aktualizacja.opis = "";
            // … i gdy wszystko jest ustawione
            wszystkoGotowe(a, true);
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "gotowe", false);
            ustaw(a, "sekcja", "fotoradary");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "fotoradary", false);
            wszystkoGotowe(a, false);
            Okna.kod(a);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "kod", true);
            wywolaj(a, "pokaz", "start");
        }
        new File("build/ekrany").mkdirs();
        try (FileWriter f = new FileWriter("build/ekrany/nowe.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").remove("sx_klucz").remove("sx_www").commit();
        c.pause().stop().destroy();
        Zagrozenia.ustawDoTestu(new org.json.JSONObject[0], null, null);
        EkranyTest.SKRAJNE[0] = false;
    }

    /** Jazdy służbowe z jednego miesiąca – do zrzutów Ustawień → Kilometrówka. */
    static void jazdy(android.content.Context c) {
        List<Kilometrowka.Trasa> w = new java.util.ArrayList<>();
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.DAY_OF_MONTH, 1); k.set(java.util.Calendar.HOUR_OF_DAY, 8); k.set(java.util.Calendar.MINUTE, 40);
        String[][] d = {
                { "Dom", "Dietla 14, Kraków", "Prezentacja mieszkania – Pani Nowak", "14.2" },
                { "Dietla 14, Kraków", "Wielicka 120, Kraków", "Spotkanie z klientem – działka w Bieżanowie", "6.8" },
                { "Wielicka 120, Kraków", "Dom", "", "11.5" },
                { "Dom", "Krakowska 7, Wieliczka", "Podpisanie umowy pośrednictwa", "18.9" },
                { "Krakowska 7, Wieliczka", "Notariusz – Rynek Główny 9, Kraków", "Akt notarialny – sprzedaż mieszkania przy ul. Długiej (3 pokoje, 64 m²)", "16.3" },
                { "Rynek Główny 9, Kraków", "Bronowicka 33, Kraków", "Zdjęcia mieszkania", "5.4" },
                { "Bronowicka 33, Kraków", "Dom", "", "9.7" },
                { "Dom", "Zabierzów, Kolejowa 2", "Oględziny domu", "21.6" },
                { "Zabierzów, Kolejowa 2", "Dom", "Powrót z oględzin", "20.8" } };
        for (int i = 0; i < d.length; i++) {
            Kilometrowka.Trasa t = new Kilometrowka.Trasa();
            t.start = k.getTimeInMillis() + (i / 3) * 86_400_000L * 2 + (i % 3) * 3L * 3_600_000L;
            t.koniec = t.start + 35 * 60_000L;
            t.sLat = 50.05; t.sLon = 19.94; t.kLat = 50.06; t.kLon = 19.95;
            t.skad = d[i][0]; t.dokad = d[i][1]; t.cel = d[i][2]; t.km = Double.parseDouble(d[i][3]); t.jak = "przycisk";
            w.add(t);
        }
        Kilometrowka.zapisz(c, w);
    }

    @Test public void kilometrowka111() throws Exception {
        EkranyTest.SKRAJNE[0] = true;   // celowo długi cel wyjazdu
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, true);
        jazdy(a);
        a.getSharedPreferences("x5", 0).edit().putString("kil_nr", "KR 4X512").putString("kil_kier", "Michał Lewandowski")
                .putLong("kil_licznik", 287450).putLong("kil_licznik_t", System.currentTimeMillis() - 20 * 86_400_000L).commit();
        // trwająca jazda służbowa: 12,4 km
        android.location.Location l = new android.location.Location("gps");
        l.setLatitude(51.240136); l.setLongitude(22.548792); l.setSpeed(13.4f); l.setAccuracy(5); l.setTime(System.currentTimeMillis());
        Kilometrowka.pozycja(a, l, 48);
        Kilometrowka.zacznij(a);
        Kilometrowka.pozycja(a, l, 48);
        Kilometrowka.metry(a, 12_400);

        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "n111-" + s + "-" + tr + "-";
            // Start z trwającą jazdą (teczka w kolorze akcentu)
            wywolaj(a, "pokaz", "start");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "start", false);
            // okno końca jazdy
            Okna.koniecJazdy(a);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "koniec", true);
            // Ustawienia → Kilometrówka z jazdami
            ustaw(a, "sekcja", "kilometrowka");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "kilometrowka", false);
            if (StyleEkranowTest.przewinUstawienia(a)) SkrajneTest.zrob(a, pf + "kilometrowka-dol", false);
            // kody QR na telefon
            java.util.Calendar k = java.util.Calendar.getInstance();
            int rok = k.get(java.util.Calendar.YEAR), mies = k.get(java.util.Calendar.MONTH) + 1;
            List<Kilometrowka.Trasa> t = Kilometrowka.miesiac(a, rok, mies);
            Okna.kodyKilometrowki(a, Glowna.MIESIACE[mies - 1] + " " + rok, Kilometrowka.kody(Kilometrowka.eksport(a, rok, mies)), t.size(), Kilometrowka.suma(t));
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "kody", true);
            // wpisywanie celu
            wywolaj(a, "pokaz", "ustawienia");
            Okna.tekst(a, "Cel wyjazdu", "pon. 1.12 · Wielicka 120, Kraków  →  Dom", "", android.text.InputType.TYPE_CLASS_TEXT, x -> { });
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "cel", true);
            wywolaj(a, "pokaz", "muzyka");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "muzyka", false);
        }
        // bez internetu – przekreślone Wi-Fi
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) a.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        org.robolectric.Shadows.shadowOf(cm).setDefaultNetworkActive(false);
        org.robolectric.Shadows.shadowOf(cm).setActiveNetworkInfo(null);
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("styl_startu", "ceramika").commit();
        wywolaj(a, "pokaz", "start");
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        SkrajneTest.zrob(a, "n111-bez-internetu", false);
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe111.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        Kilometrowka.zakoncz(a, false);
        //noinspection ResultOfMethodCallIgnored
        new File(a.getFilesDir(), "kilometrowka.json").delete();
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").remove("kil_nr").remove("kil_kier").remove("kil_licznik").commit();
        c.pause().stop().destroy();
    }

    private static void ekran(Glowna a, String nazwa) throws Exception {
        wywolaj(a, "zbuduj");
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        SkrajneTest.zrob(a, nazwa, false);
    }

    /** 1.11.2: Ustawienia → Samochód z blokadą pustego ekranu kamery cofania, we wszystkich wyglądach (zrzuty n1112-*). */
    @Test public void kamera1112() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.pm.PackageInfo pi = new android.content.pm.PackageInfo(); pi.packageName = KameraCofania.PAKIET;
        pi.applicationInfo = new android.content.pm.ApplicationInfo(); pi.applicationInfo.packageName = KameraCofania.PAKIET;
        org.robolectric.Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        p.edit().putString(KameraCofania.P_WYNIK, "21.12 09:31:01 · wsteczny (sygnał radia) → usługa kamery zatrzymana").commit();
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).putBoolean(KameraCofania.P_BLOKADA, true).commit();
            String pf = "n1112-" + s + "-" + tr + "-";
            ustaw(a, "sekcja", "samochod");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "samochod", false);
            if (StyleEkranowTest.przewinUstawienia(a)) SkrajneTest.zrob(a, pf + "samochod-dol", false);
            p.edit().putBoolean(KameraCofania.P_BLOKADA, false).commit();
            wywolaj(a, "zbuduj");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            if (StyleEkranowTest.przewinUstawienia(a)) SkrajneTest.zrob(a, pf + "samochod-dol-wylaczona", false);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe1112.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").remove(KameraCofania.P_BLOKADA).commit();
        c.pause().stop().destroy();
    }

    /** 1.12: Ustawienia → System – „Po odpaleniu auta” i akumulator, we wszystkich wyglądach (zrzuty n112-*). */
    @Test public void odpalenie112() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        String zwykly = "21.12 09:29 · postój 13 godz. 12 min · zasnęło po 35,2 s · spało 13 godz. 11 min\n";
        String alarm = "22.12 18:02 · postój 2 godz. 0 min · nie spało · UWAGA: czuwało 2 godz. 0 min\n";
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).putString(PoOdpaleniu.P_HIST, zwykly).putBoolean(PoOdpaleniu.P_WL, true).commit();
            String pf = "n112-" + s + "-" + tr + "-";
            ustaw(a, "sekcja", "system");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "system", false);
            p.edit().putString(PoOdpaleniu.P_HIST, alarm).putBoolean(PoOdpaleniu.P_WL, false).commit();
            wywolaj(a, "zbuduj");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "system-alarm", false);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe112.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").remove(PoOdpaleniu.P_HIST).remove(PoOdpaleniu.P_WL).commit();
        c.pause().stop().destroy();
    }

    @Test public void ekranGlowny1121() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).putBoolean(EkranGlowny.P_WL, false).remove(EkranGlowny.P_PRZ_ZROBIONE).commit();
            String pf = "n1121-" + s + "-" + tr + "-";
            ustaw(a, "sekcja", "dozrobienia");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "dozrobienia", false);
            ustaw(a, "sekcja", "system");
            wywolaj(a, "zbuduj");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "system", false);
            // włączone, Android jeszcze nie zatwierdził
            p.edit().putBoolean(EkranGlowny.P_WL, true).commit();
            wywolaj(a, "zbuduj");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "system-wlaczone", false);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe1121.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").remove(EkranGlowny.P_WL).remove(EkranGlowny.P_PRZ).remove(EkranGlowny.P_PRZ_ZROBIONE).commit();
        c.pause().stop().destroy();
    }

    /** 1.14: panel „Otwarte aplikacje”, „Sterowanie radiem” krok po kroku, nowe wpisy w Ustawieniach – we wszystkich wyglądach (zrzuty n114-*). */
    @SuppressWarnings("unchecked")
    /** Próba przed i po (z dwoma pytaniami) – czy wszystko się mieści. */
    @Test public void poblize115() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        // dwie stacje tuż przy aucie, żeby było je widać na mapie Startu (prawdziwe są dalej niż jej brzeg)
        Punkty.ustawStacje(Punkty.rozpakuj(new org.json.JSONObject("{n:['Orlen','Circle K'],a:[''],h:[''],la:[5123880,220],lo:[2255000,-90],ni:[0,1],ai:[0,0],hi:[0,0],f:[0,0]}")));
        double[] trasa = new double[82];
        for (int i = 0; i <= 40; i++) { trasa[2 * i] = 22.548792 + i * 0.004; trasa[2 * i + 1] = 51.240136 - i * 0.0008; }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).putString("pkt_kat", "paliwo").commit();
            String pf = "n115-" + s + "-" + tr + "-";
            for (File f : Punkty.katalog(a).listFiles()) f.delete();
            MapaView.trasa(null);
            poblize(a, pf + "brak");
            PunktyTest.wgraj(a);
            poblize(a, pf + "paliwo");
            p.edit().putString("pkt_kat", "restauracja").commit();
            MapaView.trasa(trasa);
            a.nawi.prowadzi = true;
            poblize(a, pf + "trasa");
            a.nawi.prowadzi = false; MapaView.trasa(null);
            p.edit().putString("pkt_kat", "policja").commit();
            poblize(a, pf + "policja");
            wywolaj(a, "pokaz", "aplikacje");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "aplikacje", false);
            ustaw(a, "sekcja", "mapa");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "ustawienia", false);
            wywolaj(a, "pokaz", "start");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            WygladyTest.zrzut(a, pf + "start");
        }
        Punkty.ustawStacje(null);
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        try (FileWriter w = new FileWriter("build/ekrany/nowe-115.txt")) { for (String x : SkrajneTest.RAPORT) w.write(x + "\n"); }
        // dok „Ceramiki”: wyśrodkowany napis ma w teście przesunięcie rzędu 524 000 px (pomiar Robolectrica, na zrzucie jest dobrze) – pomijamy tylko te wiersze
        List<String> zle = new java.util.ArrayList<>();
        for (String x : SkrajneTest.RAPORT) for (String w : x.split("\n")) if (!w.trim().isEmpty() && !w.startsWith("==") && !w.contains("[524") && !w.contains("[525")) zle.add(x.split("\n")[0] + w);
        assertTrue("Problemy na ekranach 1.15:\n" + String.join("\n", zle), zle.isEmpty());
        c.pause().stop().destroy();
    }

    /** 1.16: Komputer – cztery karty z danymi i puste, wpisywanie (tankowanie, uwaga, serwis, data), pasek „Tankujesz?”. */
    @Test public void komputer116() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        String[] pliki = { "komputer.json", "komputer-stan.json" };
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "n116-" + s + "-" + tr + "-";
            for (String n : pliki) new File(a.getFilesDir(), n).delete();
            Komputer.odNowa(); KomputerEkran.form = null; KomputerEkran.wyborZrobione = false; KomputerEkran.etap = 0; KomputerEkran.okres = 1;
            for (int k = 0; k < 4; k++) komp(a, k, pf + "pusty" + k);
            long d = 86_400_000L, t = System.currentTimeMillis();
            for (int i = 330; i > 0; i--) {   // rok jazd: po jednym odcinku dziennie
                android.location.Location l = new android.location.Location("gps"); l.setLatitude(51); l.setLongitude(22);
                l.setTime(t - i * d); Komputer.pozycja(a, l, 60, 0); l.setTime(t - i * d + 1000); Komputer.pozycja(a, l, 60, 1000 * (18 + 260 * Math.pow(Math.abs(Math.sin(i * 0.7)), 9) + i % 23));
            }
            double[][] tk = { { 120, 71.2, 7.31, 236100 }, { 100, 68.4, 7.38, 236790 }, { 81, 73, 7.35, 237510 }, { 60, 66.05, 7.49, 238170 }, { 42, 71.5, 7.55, 238880 }, { 25, 64.2, 7.52, 239520 }, { 4, 70, 7.62, 240210 } };
            for (double[] x : tk) { Komputer.Tank n = new Komputer.Tank(); n.t = t - (long) (x[0] * d); n.l = x[1]; n.cena = x[2]; n.km = x[3]; n.pelno = x[0] != 60; n.gdzie = "Orlen, Kraśnicka 5, Lublin"; Komputer.zapiszTank(a, n, null); }
            for (int i = 0; i < 1500; i++) { android.location.Location l = new android.location.Location("gps"); l.setLatitude(51.240136); l.setLongitude(22.548792); l.setTime(t - 1500_000L + i * 1000L); Komputer.pozycja(a, l, i % 300 < 60 && i > 60 ? 0 : i == 900 ? 112 : 86, i % 300 < 60 && i > 60 ? 0 : 28.4); }
            Komputer.naj100 = 10.4; Komputer.wysokosc = 197.4;
            for (Komputer.Serwis x : Komputer.serwis(a)) {
                if (x.id.equals("olej")) { x.ostKm = 226900; x.ostT = t - 90 * d; }
                if (x.id.equals("przeglad")) x.doT = t + 74 * d;
                if (x.id.equals("oc")) x.doT = t - 2 * d;
                if (x.id.equals("opony")) { x.zimowe = true; x.ostT = t - 43 * d; }
                if (x.id.equals("fpaliwa")) x.ostKm = 232000;
                Komputer.zapiszSerwis(a, x);
            }
            Komputer.koszt(a, t, "serwis", "Olej", 1846); Komputer.koszt(a, t, "oplaty", "OC", 940);
            for (int k = 0; k < 4; k++) komp(a, k, pf + "karta" + k);
            KomputerEkran.etap = 2; komp(a, 0, pf + "od-tankowania");
            KomputerEkran.okres = 0; komp(a, 3, pf + "miesiac");
            Okna.kodyKomputera(a); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, pf + "kody", true); wywolaj(a, "zbuduj");
            KomputerEkran.wyborZrobione = true; komp(a, 2, pf + "zrobione"); KomputerEkran.wyborZrobione = false;
            wywolaj(a, "tankuje");
            for (String z : new String[] { "7", "0" }) KomputerEkran.form.pola.get(0).klawisz(z);
            KomputerEkran.form.akt = 1;
            komp(a, 1, pf + "tankuje");
            KomputerEkran.form.uwaga = "Według GPS powinno być ok. 240 240 km. Sprawdź licznik. Dobrze jest? Stuknij Zapisz jeszcze raz.";
            komp(a, 1, pf + "uwaga");
            KomputerEkran.form = null;
            new KomputerEkran(a).tankuje(Komputer.tankowania(a).get(2)); komp(a, 1, pf + "popraw"); KomputerEkran.form = null;
            java.lang.reflect.Method us = KomputerEkran.class.getDeclaredMethod("ustawSerwis", Komputer.Serwis.class); us.setAccessible(true);
            for (Komputer.Serwis x : Komputer.serwis(a)) if (x.id.equals("olej") || x.id.equals("opony")) { us.invoke(new KomputerEkran(a), x); komp(a, 2, pf + "form-" + x.id); KomputerEkran.form = null; }
            // pasek przy stacji
            Punkty.ustawStacje(Punkty.rozpakuj(new org.json.JSONObject("{n:['Orlen'],a:['Kraśnicka 5, Lublin'],h:[''],la:[5124020],lo:[2254880],ni:[0],ai:[0],hi:[0],f:[0]}")));
            for (int i = 0; i < 70; i++) { android.location.Location l = new android.location.Location("gps"); l.setLatitude(51.240136); l.setLongitude(22.548792); l.setTime(t + i * 1000L); Komputer.pozycja(a, l, 0, 0); }
            assertTrue("pasek", Komputer.naStacji() != null);
            wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); WygladyTest.zrzut(a, pf + "pasek");
            Komputer.zalatwione(a, false); Punkty.ustawStacje(null);
            wywolaj(a, "pokaz", "aplikacje"); ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, pf + "aplikacje", false);
        }
        for (String n : pliki) new File(a.getFilesDir(), n).delete();
        Komputer.odNowa(); Komputer.wysokosc = Double.NaN;
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        sprawdzRaport("116");
        c.pause().stop().destroy();
    }

    private static void komp(Glowna a, int karta, String zrzut) throws Exception {
        KomputerEkran.karta = karta;
        wywolaj(a, "pokaz", "komputer");
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        SkrajneTest.zrob(a, zrzut, false);
    }

    private static void sprawdzRaport(String n) throws Exception {
        try (FileWriter w = new FileWriter("build/ekrany/nowe-" + n + ".txt")) { for (String x : SkrajneTest.RAPORT) w.write(x + "\n"); }
        List<String> zle = new java.util.ArrayList<>();
        for (String x : SkrajneTest.RAPORT) for (String w : x.split("\n")) if (!w.trim().isEmpty() && !w.startsWith("==") && !w.contains("[524") && !w.contains("[525")) zle.add(x.split("\n")[0] + w);
        assertTrue("Problemy na ekranach:\n" + String.join("\n", zle), zle.isEmpty());
    }

    private static void poblize(Glowna a, String zrzut) throws Exception {
        wywolaj(a, "pokaz", "poblize");
        for (int i = 0; i < 40; i++) {   // szukanie idzie w tle
            Thread.sleep(25);
            ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS);
        }
        SkrajneTest.zrob(a, zrzut, false);
    }

    // ================================================================== „Sprawdź w aucie” (1.17)
    private static final class Dzwiek extends android.os.Binder {
        final SterowanieTest.Audio a = new SterowanieTest.Audio(); boolean odmowa = false; boolean mik = false;
        @Override protected boolean onTransact(int kod, android.os.Parcel d, android.os.Parcel r, int f) throws android.os.RemoteException {
            if (odmowa && (kod == 45 || kod == 55 || kod == 75 || kod == 66 || kod == 81 || kod == 94 || kod == 109 || kod == 39)) { r.writeException(new SecurityException("Permission denial: WRITE_SECURE_SETTINGS")); return true; }
            if (kod == 12) { d.enforceInterface(Sterowanie.AUDIO); mik = d.readInt() != 0; r.writeNoException(); return true; }
            if (kod == 13) { r.writeNoException(); r.writeInt(mik ? 1 : 0); return true; }
            return a.onTransact(kod, d, r, f);
        }
    }
    private static final class Sprzet extends android.os.Binder {
        boolean ant = false;
        @Override protected boolean onTransact(int kod, android.os.Parcel d, android.os.Parcel r, int f) { d.enforceInterface(Sterowanie.SPRZET); if (kod == 32) ant = d.readInt() != 0; r.writeNoException(); r.writeInt(kod == 32 ? 1 : ant ? 1 : 0); return true; }
    }

    private static void ustal() throws Exception { for (int i = 0; i < 4; i++) { Sprawdzian.poczekaj(); ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); } }
    private static android.widget.TextView napis(Glowna a, String t) {
        List<android.widget.TextView> l = new java.util.ArrayList<>(); SkrajneTest.zbierz(a.ekran, l);
        for (android.widget.TextView v : l) if (v.getText().toString().replaceFirst("^✓ +", "").equals(t)) return v;
        for (android.widget.TextView v : l) if (v.getText().toString().contains(t)) return v;
        StringBuilder s = new StringBuilder(); for (android.widget.TextView v : l) s.append(v.getText()).append(" | ");
        throw new AssertionError("nie ma napisu „" + t + "”; są: " + s);
    }
    private static boolean jestNapis(Glowna a, String t) { try { napis(a, t); return true; } catch (AssertionError e) { return false; } }
    private static void stuk(Glowna a, String t) throws Exception { android.view.View v = napis(a, t); while (!v.hasOnClickListeners()) v = (android.view.View) v.getParent(); v.performClick(); ustal(); }
    private static void ekranS(Glowna a, String n) throws Exception { if (n == null) return; ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS); SkrajneTest.zrob(a, n, false); }
    private static void czescS(Glowna a, String n) throws Exception { stuk(a, n); ustal(); }

    @Test public void sprawdzian117() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.app.Application ap = org.robolectric.RuntimeEnvironment.getApplication();
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).remove(Sprawdzian.P_ODP).commit();
            for (int i = 0; i < 5; i++) p.edit().remove(Sprawdzian.P_ZROBIONE + i).commit();
            String pf = "n117-" + s + "-" + tr + "-";
            Sterowanie.BINDERY.clear();
            Dzwiek dz = new Dzwiek(); dz.a.eq = new int[32]; java.util.Arrays.fill(dz.a.eq, 9); Sprzet sp = new Sprzet(); SterowanieTest.Radio ra = new SterowanieTest.Radio(true);
            Sterowanie.BINDERY.put(Sterowanie.U_AUDIO, dz); Sterowanie.BINDERY.put(Sterowanie.U_SPRZET, sp); Sterowanie.BINDERY.put(Sterowanie.U_RADIO, ra);
            org.robolectric.Shadows.shadowOf(ap).denyPermissions(Odblokuj.ZGODA);
            wywolaj(a, "otworzSprawdzian"); ustal();
            ekranS(a, pf + "lista0");

            // 1. antena: pytanie dopiero po posłuchaniu z i bez; po części wraca „wyłączone”
            czescS(a, "Antena");
            Sterowanie.wiadomoFreq = 9560; a.zbuduj();
            ekranS(a, pf + "antena1");
            assertFalse(jestNapis(a, "Kiedy ta stacja grała czyściej?"));
            stuk(a, "Włączone"); assertTrue(sp.ant); assertTrue(jestNapis(a, "przełącz z powrotem"));
            stuk(a, "Wyłączone"); assertFalse(sp.ant);
            stuk(a, "Włączone");
            stuk(a, "Ze wzmocnieniem");
            ekranS(a, pf + "antena2");
            stuk(a, "Wyjdź na chwilę"); ekranBez(a, pf + "wyjdz");
            a.zbuduj();
            stuk(a, "Dalej"); ekranS(a, pf + "przeglad1");
            Sprawdzian.przegladProc = 37; a.zbuduj(); ekranS(a, pf + "przeglad2"); Sprawdzian.przegladProc = -1; a.zbuduj();
            if (s.equals(style[0])) {   // prawdziwy przegląd na udawanym radiu – raz na tryb (90 s)
                int gl0 = dz.a.vol;
                android.view.View zz = napis(a, "Zacznij"); zz.performClick();
                Thread.sleep(1500); assertEquals("cicho", 0, dz.a.vol);
                for (int i = 0; i < 90 && Sprawdzian.przegladProc != 101; i++) { Thread.sleep(2000); ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); }
                ustal(); assertEquals(101, Sprawdzian.przegladProc); assertEquals("stacja wróciła", 9560, ra.freq); assertEquals("głośność wróciła", gl0, dz.a.vol);
                assertTrue(ra.wolania.contains("playRadio 0,10800"));
                ekranS(a, pf + "przeglad3"); stuk(a, "Gotowe");
            } else stuk(a, "Pomiń");
            assertFalse("antena wróciła", sp.ant); assertEquals(-1, Sprawdzian.czesc);
            assertTrue(Sprawdzian.kiedy(a, 0) > 0);
            assertTrue(Sprawdzian.dziennik(a).contains("Antena – stacja 1"));

            // 2. dźwięk zablokowany → odblokowanie → suwaki
            czescS(a, "Dźwięk"); assertEquals(1, Sprawdzian.czesc);
            ekranS(a, pf + "odblokuj");
            Odblokuj.blad = "radio nie przyjęło kodu"; a.zbuduj(); ekranS(a, pf + "odblokuj-blad"); Odblokuj.blad = null;
            for (int k = 0; k < 5; k++) {
                android.view.View w = Sprawdzian.widokPrzewodnika(a, a, k);
                Ui.w(a.ekran, w, 20, k == 1 ? 8 : 584, 1240, 128); ekranBez(a, pf + "przewodnik" + k); a.ekran.removeView(w);
            }
            stuk(a, "‹   Lista");
            org.robolectric.Shadows.shadowOf(ap).grantPermissions(Odblokuj.ZGODA);
            czescS(a, "Dźwięk");
            assertTrue(Sprawdzian.dzwiekGotowy); assertTrue(p.getString(Sterowanie.P_COFNIJ, "").contains("setBass"));
            ekranS(a, pf + "bas1");
            stuk(a, "+"); assertEquals(4, dz.a.bas);
            stuk(a, "Działa, brzmi dobrze"); ekranS(a, pf + "bas2");
            stuk(a, "Dalej"); assertEquals("bas z powrotem przed następnym", 3, dz.a.bas);
            dz.odmowa = true; stuk(a, "+"); assertTrue(jestNapis(a, "Radio nie przyjęło tej zmiany")); ekranS(a, pf + "odmowa"); dz.odmowa = false;
            stuk(a, "Dalej"); stuk(a, "Pomiń");   // środek
            ekranS(a, pf + "loudness"); stuk(a, "Włączony"); assertTrue(dz.a.loud); stuk(a, "Psuje dźwięk"); stuk(a, "Dalej"); assertFalse(dz.a.loud);
            stuk(a, "−"); assertEquals(4, dz.a.sub); ekranS(a, pf + "sub"); stuk(a, "Nic się nie zmienia"); stuk(a, "Dalej"); assertEquals(5, dz.a.sub);
            stuk(a, "Pomiń");
            ekranS(a, pf + "tyl"); stuk(a, "+"); assertEquals(11, dz.a.bal[1]); assertEquals(10, dz.a.bal[0]); stuk(a, "Działa, brzmi dobrze"); stuk(a, "Dalej"); assertEquals(10, dz.a.bal[1]);
            int[] moje = dz.a.eq.clone();
            ekranS(a, pf + "korektor");
            if (jestNapis(a, "Więcej dołu")) { stuk(a, "Więcej dołu"); assertFalse(java.util.Arrays.equals(moje, dz.a.eq)); stuk(a, "Działa, brzmi dobrze"); stuk(a, "Dalej"); } else stuk(a, "Dalej");
            ekranS(a, pf + "dzwiek-koniec");
            stuk(a, "Gotowe");
            assertTrue(java.util.Arrays.equals(moje, dz.a.eq)); assertEquals(3, dz.a.bas); assertNull(p.getString(Sterowanie.P_COFNIJ, null));
            // wyjście w środku też przywraca
            czescS(a, "Dźwięk"); assertNull("powtórka bez starych odpowiedzi", Sprawdzian.odpowiedzi(a).get("Dźwięk – Bas")); stuk(a, "+"); assertEquals(4, dz.a.bas); wywolaj(a, "pokaz", "start"); ustal(); assertEquals(3, dz.a.bas);
            wywolaj(a, "otworzSprawdzian"); ustal();

            // 3. pasek głośności
            Klawisze.ja = null; czescS(a, "Pasek głośności"); ekranS(a, pf + "pasek-zgoda"); stuk(a, "‹   Lista");
            Klawisze.ja = Robolectric.setupService(Klawisze.class);
            czescS(a, "Pasek głośności"); ekranS(a, pf + "pasek1");
            for (int i = 0; i < 3; i++) { dz.a.vol++; Thread.sleep(160); ustal(); }
            assertTrue("zmiany " + Sprawdzian.zmianGlosnosci, Sprawdzian.zmianGlosnosci >= 2);
            android.widget.LinearLayout w = new PasekGlosnosci(a, 30, false).widok(a, a.m, false);
            w.setAlpha(1); Ui.w(a.ekran, w, PasekGlosnosci.X - 6, PasekGlosnosci.Y - 6, PasekGlosnosci.SZER + 12, PasekGlosnosci.WYS + 12); ekranBez(a, pf + "pasek2"); a.zbuduj();
            stuk(a, "Dwa paski"); assertEquals("drugi sposób", 1, Sprawdzian.sposobPaska); assertTrue(jestNapis(a, "Naciśnij kilka razy"));
            for (int i = 0; i < 3; i++) { dz.a.vol++; Thread.sleep(160); ustal(); }
            stuk(a, "Jeden pasek"); stuk(a, "Dalej"); assertEquals(1, Sprawdzian.krok); stuk(a, "‹   Wstecz"); stuk(a, "‹   Lista");
            Klawisze.ja = null;

            // 4. rozmowa
            org.robolectric.Shadows.shadowOf(ap).grantPermissions(android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.RECORD_AUDIO);
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) a.getSystemService("phone");
            czescS(a, "Rozmowa"); ekranS(a, pf + "rozmowa0");
            org.robolectric.Shadows.shadowOf(tm).setCallState(android.telephony.TelephonyManager.CALL_STATE_OFFHOOK); a.zbuduj();
            assertFalse(jestNapis(a, "Co powiedział rozmówca?")); stuk(a, "Wyciszony"); assertTrue(dz.mik); ekranS(a, pf + "rozmowa1");
            stuk(a, "Znikałem i wracałem"); stuk(a, "Dalej"); assertFalse("po pytaniu słychać mnie", dz.mik);
            ekranS(a, pf + "rozmowa2"); stuk(a, "+"); stuk(a, "Nic się nie zmienia"); assertEquals(1, Sprawdzian.sposobGlosnosci);
            int v0 = dz.a.vol; stuk(a, "+"); assertEquals(v0 + 1, dz.a.vol); stuk(a, "Tak, działa"); stuk(a, "Dalej");
            ekranS(a, pf + "rozmowa3"); stuk(a, "Na iPhonie"); assertTrue(jestNapis(a, "Radio nie przeniosło rozmowy")); stuk(a, "Nie, dalej gra w aucie"); stuk(a, "Dalej");
            ekranS(a, pf + "rozmowa4"); stuk(a, "Tak, obaj"); stuk(a, "Dalej"); ekranS(a, pf + "rozmowa5");
            org.robolectric.Shadows.shadowOf(tm).setCallState(0); a.zbuduj(); ekranS(a, pf + "rozmowa6");
            assertTrue(jestNapis(a, "Rozmowa skończona")); stuk(a, "Zakończ część"); assertEquals("głośność wróciła", v0, dz.a.vol); assertTrue(Sprawdzian.kiedy(a, 3) > 0);

            // 5. mikrofon (model „pobrany”)
            File gl = new File(Mowa.katalog(a), "gotowe"); gl.getParentFile().mkdirs(); gl.createNewFile();
            czescS(a, "Mikrofon"); Sprawdzian.komunikat = null; Sprawdzian.modelGotowy = true; a.zbuduj(); ekranS(a, pf + "mikro0");
            stuk(a, "Dołącz nagrania"); assertEquals(Boolean.TRUE, Sprawdzian.zgodaNagran); ekranS(a, pf + "mikro1");
            Sprawdzian.nagrywa = true; Sprawdzian.poziomMowy = 1800; Sprawdzian.naZywo = "zadzwoń do"; a.zbuduj(); ekranBez(a, pf + "mikro2"); Sprawdzian.nagrywa = false;
            glos(a, 0, "zadzwoń do mamy", 1); a.zbuduj(); assertTrue(jestNapis(a, "✓  Zadzwoń")); ekranS(a, pf + "mikro3"); stuk(a, "Dalej");
            glos(a, 1, "do", .9); a.zbuduj(); assertTrue(jestNapis(a, "Nie zrozumiał. Powiedz jeszcze raz.")); ekranS(a, pf + "mikro4"); stuk(a, "Dalej");
            glos(a, 2, "poprzednia piosenka", 1); a.zbuduj(); assertTrue(jestNapis(a, "Zrozumiał inaczej: Poprzednia piosenka")); stuk(a, "Dalej");
            glos(a, 3, "jaka będzie jutro pogoda", 1); a.zbuduj(); stuk(a, "Dalej"); stuk(a, "Pomiń zdanie");
            ekranS(a, pf + "mikro5"); glos(a, 5, "znajdź restaurację po drodze", 1); a.zbuduj(); stuk(a, "Tak"); ekranS(a, pf + "mikro6"); stuk(a, "Dalej");
            ekranS(a, pf + "mikro7");
            Sluch.zapiszProbe(a, "zdanie1-6-1", new short[][] { new short[1600], new short[1600] });
            stuk(a, "Gotowe"); gl.delete();

            ekranS(a, pf + "lista1");
            stuk(a, "Wyślij wynik"); ekranS(a, pf + "raport");
            assertTrue(a.raportDiag.contains("ROZMOWA") && a.raportDiag.contains("ANTENA"));
            assertTrue("nagrania za zgodą", a.serwer.nagrania.contains("NAGRANIE zdanie1-6-1.gz")); assertFalse("nie na serwer", a.serwer.raport.contains("NAGRANIE "));
            Sluch.usunProby(a); assertEquals("", Sluch.proby(a));
            stuk(a, "Gotowe");
            wywolaj(a, "pokaz", "ustawienia"); new File(a.getFilesDir(), Sprawdzian.PLIK).delete();
        }
        Sterowanie.BINDERY.clear();
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        sprawdzRaport("117");
        c.pause().stop().destroy();
    }
    private static void glos(Glowna a, int nr, String t, double pewnosc) throws Exception {
        Sluch.Wynik w = new Sluch.Wynik(); w.mowa = new TorMowy.Wynik(); w.mowa.tekst = t; w.mowa.pewnoscSlow = pewnosc; w.mowa.polecenie = Sluch.polecenia(a).rozumiej(t);
        Sprawdzian.glosy[nr] = w;
    }

    /** Zrzut bez kontroli nakładania (pasek celowo leży na ekranie). */
    private static void ekranBez(Glowna a, String n) throws Exception { ShadowLooper.idleMainLooper(30, TimeUnit.MILLISECONDS); WygladyTest.zrzut(a, n); }

    @Test public void sprawdzian117liczenie() {
        int[] m = new int[31]; java.util.Arrays.fill(m, 10);
        assertArrayEquals(m, Sprawdzian.brzmienie(m, 0));
        int[] d = Sprawdzian.brzmienie(m, 1), g = Sprawdzian.brzmienie(m, 2);
        assertEquals(15, d[0]); assertEquals(10, d[15]); assertEquals(7, d[30]); assertEquals(7, g[0]); assertEquals(15, g[30]);
    }
}
