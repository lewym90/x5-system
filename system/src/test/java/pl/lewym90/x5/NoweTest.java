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

import static org.junit.Assert.assertTrue;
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

    /** 1.11.1: „Sprawdź możliwości radia” – każdy krok i stan, we wszystkich wyglądach, jasne i ciemne (zrzuty n1111-*). */
    @Test public void mozliwosci1111() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        java.util.List<Mozliwosci.Wynik> w = new java.util.ArrayList<>();
        w.add(new Mozliwosci.Wynik("Ekran główny", 1, "radio pozwala wybrać inny ekran główny"));
        w.add(new Mozliwosci.Wynik("Pokazywanie się z tła", 1, "X5 ma zgodę „Wyświetlanie nad innymi”"));
        w.add(new Mozliwosci.Wynik("Usypianie radia", 1, "usypia – włączone 3 godz. 12 min, spało 2 godz. 51 min"));
        w.add(new Mozliwosci.Wynik("X5 w tle", 1, "usługa X5 działa, system może ją uśpić"));
        w.add(new Mozliwosci.Wynik("Internet z iPhone'a", 0, "Wi-Fi jest, ale bez internetu"));
        w.add(new Mozliwosci.Wynik("Internet przez Bluetooth", 0, "radio nie ma tej funkcji (PAN)"));
        w.add(new Mozliwosci.Wynik("Moduł auta (CAN)", 1, "odpowiada – da się z nim rozmawiać"));
        w.add(new Mozliwosci.Wynik("Jasność ekranu", 0, "X5 nie ma zgody na zmianę – teraz 102"));
        w.add(new Mozliwosci.Wynik("Zegar radia", -1, "nie wiem – GPS nie łapie od 4 min 12 s"));
        w.add(new Mozliwosci.Wynik("Kamera cofania", 1, "aplikacja kamery jest w radiu"));
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "n1111-" + s + "-" + tr + "-";
            wywolaj(a, "startTestu", TestWAucie.M_START);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "00-start", false);
            Object t = a.getClass().getDeclaredField("test").get(a);
            // 1. sprawdzanie i wynik
            ustaw(t, "krok", TestWAucie.M_AUTO); ustaw(t, "etap", 0); ustaw(t, "mAutoTrwa", true); ustaw(t, "autoStart", System.currentTimeMillis() - 12_000);
            ekran(a, pf + "01-auto");
            ustaw(t, "wyniki", w);
            ekran(a, pf + "01-auto-wynik");
            // 2. zgaś i odpal: przed, czekam, po starcie, wynik
            long teraz = System.currentTimeMillis();
            ustaw(t, "krok", TestWAucie.M_GASZE); ustaw(t, "etap", 0);
            ekran(a, pf + "02-gasze");
            p.edit().putLong(Mozliwosci.P_T0, teraz - 75_000).remove(Mozliwosci.P_WAKE).commit();
            ustaw(t, "etap", 1);
            ekran(a, pf + "02-gasze-czekam");
            p.edit().putLong(Mozliwosci.P_WAKE, teraz - 6000).commit();
            ustaw(t, "etap", 2); ustaw(t, "etap2Od", teraz);
            ekran(a, pf + "02-gasze-po-starcie");
            p.edit().putLong(Mozliwosci.P_SPAL, 3 * 60_000 + 12_000).putString(Mozliwosci.P_WAKE_JAK, "sygnał WAKEUP_START (imotor)")
                    .putString(Mozliwosci.P_SYGNALY, "WAKEUP_START (imotor) (0,0 s)\nSCREEN_ON (0,4 s)\nWAKEUP_FINISHED (imotor) (1,2 s)\nACL_CONNECTED (4,8 s)\nVOLUME_CHANGED_ACTION (5,1 s)\n")
                    .putLong(Mozliwosci.P_POKAZ, teraz - 4000).putString(Mozliwosci.P_POKAZ_JAK, "radio samo przywróciło X5")
                    .putString(Mozliwosci.P_PIERWSZE, "com.android.launcher3 (0,9 s)")
                    .putLong(Mozliwosci.P_GPS, teraz - 1000).putLong(Mozliwosci.P_ZEGAR, 43).putLong(Mozliwosci.P_WIFI, teraz - 2000).commit();
            ustaw(t, "etap", 3);
            ekran(a, pf + "02-gasze-wynik");
            // 3. powrót z tła
            ustaw(t, "krok", TestWAucie.M_TLO); ustaw(t, "etap", 0);
            ekran(a, pf + "03-tlo");
            @SuppressWarnings("unchecked") java.util.Map<String, String> odp = (java.util.Map<String, String>) EkranyTest.pole(t, "odp");
            odp.put("3. X5 wraca sam z tła", "TAK – wrócił sam 0,6 s po próbie, bez dotykania");
            ustaw(t, "etap", 2);
            ekran(a, pf + "03-tlo-wynik");
            odp.put("3. X5 wraca sam z tła", "NIE – po próbie nic się nie stało; otworzyłeś go ręcznie 14,2 s później");
            ekran(a, pf + "03-tlo-nie");
            // 4. drugi raz, X5 schowany
            ustaw(t, "krok", TestWAucie.M_GASZE2); ustaw(t, "etap", 0);
            ekran(a, pf + "04-gasze2");
            p.edit().putString(Mozliwosci.P_POKAZ_JAK, "pokazał się po próbie 2").putLong(Mozliwosci.P_NET, teraz - 500).commit();
            ustaw(t, "etap", 3);
            ekran(a, pf + "04-gasze2-wynik");
            // 5. wsteczny: pierwsza czynność zrobiona, potem pytanie o kamerę
            ustaw(t, "krok", TestWAucie.M_WSTECZ); ustaw(t, "akcWynik", new String[] { "komunikat FROM_BACK (imotor), otworzyło się com.imotor.backcar (+3)", null });
            ustaw(t, "akcNr", 1); ustaw(t, "akcStartNr", 1); ustaw(t, "akcCzeka", false);
            ekran(a, pf + "05-wstecz");
            ustaw(t, "akcCzeka", true); ustaw(t, "czekamDo", System.currentTimeMillis() + 3000);
            ekran(a, pf + "05-wstecz-patrze");
            ustaw(t, "akcWynik", new String[] { "komunikat FROM_BACK (imotor), otworzyło się com.imotor.backcar (+3)", "" });
            ustaw(t, "akcNr", 2); ustaw(t, "akcCzeka", false); ustaw(t, "czekamDo", 0L);
            ekran(a, pf + "05-wstecz-koniec");
            // 6. światła, drzwi, kierunkowskaz
            ustaw(t, "krok", TestWAucie.M_SWIATLA);
            ustaw(t, "akcWynik", new String[] { "ustawienie screen_brightness = 64, właściwość sys.imotor.ill (+1)", "", null, "", "", "" });
            ustaw(t, "akcNr", 3); ustaw(t, "akcStartNr", 3);
            ekran(a, pf + "06-swiatla");
            ustaw(t, "akcNr", 6);
            ekran(a, pf + "06-swiatla-koniec");
            // raport
            ustaw(t, "krok", TestWAucie.M_KONIEC);
            ekran(a, pf + "07-koniec");
            wywolaj(a, "koniecTestu", "diagnostyka");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "08-diagnostyka", false);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe1111.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        Mozliwosci.koniec(a);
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
            // sprawdzanie przycisków: pusto i z wpisami
            wywolaj(a, "startTestu", TestWAucie.K_RADIO);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "przyciski", false);
            EkranGlowny.przycisk("przycisk: Wstecz · kod 4");
            EkranGlowny.przycisk("przycisk: NAVI · kod 291");
            EkranGlowny.przycisk("Nawigować na ekranie – X5 wrócił");
            EkranGlowny.przycisk("przycisk: głośniej · kod 24");
            EkranGlowny.przycisk("radio na ekranie – X5 wrócił");
            EkranGlowny.przycisk("przycisk: MEDIA_MODE · kod 292");
            EkranGlowny.przycisk("Domek → X5 System ✓");
            wywolaj(a, "zbuduj");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "przyciski-wpisy", false);
            Object t = a.getClass().getDeclaredField("test").get(a);
            wywolaj(t, "przerwij");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe1121.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").remove(EkranGlowny.P_WL).remove(EkranGlowny.P_PRZ).remove(EkranGlowny.P_PRZ_ZROBIONE).commit();
        c.pause().stop().destroy();
    }

    /** 1.13: „Co zrobimy sami” – wszystkie kroki badania radia we wszystkich wyglądach (zrzuty n113-*). */
    @Test public void badanie113() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        org.robolectric.shadows.ShadowApplication sa = org.robolectric.Shadows.shadowOf(a.getApplication());
        for (String l : new String[] { "Czytam aplikacje radia 12 z 41: com.imotor.fmam", "Czytam aplikacje radia 13 z 41: com.imotor.help",
                "Czytam aplikacje radia 14 z 41: com.imotor.imtsmartadapter", "Czytam aplikacje radia 15 z 41: com.imotor.launcher3" }) Badanie.postep(l);
        Badanie.liczbaPakietow = 41; Badanie.liczbaAidl = 37; Badanie.odpowiadaUslug = 5; Badanie.liczbaUslug = 12;
        java.util.List<String> wynik = java.util.Arrays.asList(
                "fmam/RadioService.getCurrentFreq: 8940 → 10120", "fmam/RadioService.getRdsPs: RMF FM → Radio Lublin",
                "com.imotor.fmam/extra.freq: 89.4 → 101.2", "dźwięk/gra: false → true", "radio_last_freq: 8940 → 10120 (bardzo długa wartość, żeby sprawdzić, czy się zmieści w jednej linii)",
                "STATION_CHANGED (imotor)  freq=10120", "jeszcze jedna");
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "n113-" + s + "-" + tr + "-";
            sa.denyPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.ANSWER_PHONE_CALLS);
            wywolaj(a, "startTestu", TestWAucie.B_START);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "00-start", false);
            Object t = a.getClass().getDeclaredField("test").get(a);
            ustaw(t, "bAutoStart", true); ustaw(t, "bAutoOd", System.currentTimeMillis() - 47_000);
            ustaw(t, "krok", TestWAucie.B_AUTO); ustaw(t, "etap", 0); ustaw(t, "bAutoGotowe", false);
            ekran(a, pf + "01-czyta");
            ustaw(t, "bAutoGotowe", true);
            ekran(a, pf + "01-przeczytane");
            ustaw(t, "krok", TestWAucie.B_FM); ustaw(t, "bWiz", 0); ustaw(t, "etap", 0);
            ekran(a, pf + "02-fm");
            ustaw(t, "etap", 1); ustaw(t, "czekamDo", System.currentTimeMillis() + 31_000);
            ekran(a, pf + "02-fm-czekam");
            ustaw(t, "etap", 3); ustaw(t, "czekamDo", 0L); ustaw(t, "bZmian", 6); ustaw(t, "bZdarzen", 3);
            java.util.List<String> bw = (java.util.List<String>) EkranyTest.pole(t, "bWynik"); bw.clear(); bw.addAll(wynik);
            ekran(a, pf + "02-fm-wynik");
            ustaw(t, "bWiz", 2); bw.clear(); ustaw(t, "bZmian", 0); ustaw(t, "bZdarzen", 0);
            ekran(a, pf + "02-fm3-wynik-pusto");
            bw.addAll(wynik.subList(0, 3)); ustaw(t, "bZmian", 3);
            ustaw(t, "krok", TestWAucie.B_BT); ustaw(t, "etap", 0);
            ekran(a, pf + "04-bt");
            ustaw(t, "etap", 2);
            ustaw(t, "bInfo", "połączono, korzeń „__ROOT__”\n„__ROOT__”: 3 pozycji – Teraz gra [folder]; Biblioteka [folder]; Szukaj [folder]\n  „Teraz gra”: 12 pozycji – Pasmo Ruchu [graj]; Długa prosta [graj]");
            ustaw(t, "bInfo2", "TITLE = Długa prosta\nART = (obraz 300×300)\n");
            ekran(a, pf + "04-bt-wynik");
            ustaw(t, "bInfo", null); ustaw(t, "bInfo2", null);
            ustaw(t, "krok", TestWAucie.B_ZRODLA); ustaw(t, "bWiz", 1); ustaw(t, "etap", 3); ustaw(t, "bZmian", 3);
            ekran(a, pf + "05-avin-wynik");
            ustaw(t, "krok", TestWAucie.B_EQ); ustaw(t, "bWiz", 0); ustaw(t, "etap", 0);
            ekran(a, pf + "06-korektor");
            ustaw(t, "krok", TestWAucie.B_EKRAN); ustaw(t, "etap", 3);
            ekran(a, pf + "07-ekran-wynik");
            ustaw(t, "krok", TestWAucie.B_MIKRO); ustaw(t, "etap", 0);
            ekran(a, pf + "08-mikro-zgoda");
            sa.grantPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.ANSWER_PHONE_CALLS, android.Manifest.permission.READ_PHONE_STATE);
            ekran(a, pf + "08-mikro");
            ustaw(t, "etap", 1); Badanie.poziom = 9000;
            ekran(a, pf + "08-mikro-nagrywa");
            ustaw(t, "etap", 2); ustaw(t, "bInfo", "nagrane 4,0 s, szczyt -6 dB, średnio 1840, innych nagrywających: 1");
            ekran(a, pf + "08-mikro-wynik");
            ustaw(t, "etap", 5); ustaw(t, "bInfo2", "jedziemy do domu");
            ekran(a, pf + "08-mowa-wynik");
            ustaw(t, "krok", TestWAucie.B_TEL); ustaw(t, "etap", 0);
            ekran(a, pf + "09-tel");
            ustaw(t, "etap", 1); ustaw(t, "telDo", System.currentTimeMillis() + 150_000);
            ekran(a, pf + "09-tel-czekam");
            ustaw(t, "etap", 2); ustaw(t, "telDzwoni", true); ustaw(t, "telRozmowa", true);
            ekran(a, pf + "09-tel-wynik");
            ustaw(t, "krok", TestWAucie.B_POJAZD); ustaw(t, "bWiz", 0); ustaw(t, "etap", 1); ustaw(t, "bLiczy", false);
            ekran(a, pf + "10-auto");
            ustaw(t, "krok", TestWAucie.B_KONIEC); ustaw(t, "etap", 0);
            ekran(a, pf + "11-koniec");
            wywolaj(a, "koniecTestu", "diagnostyka");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe113.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        c.pause().stop().destroy();
    }

    /** 1.14: panel „Otwarte aplikacje”, „Sterowanie radiem” krok po kroku, nowe wpisy w Ustawieniach – we wszystkich wyglądach (zrzuty n114-*). */
    @SuppressWarnings("unchecked")
    /** Próba przed i po (z dwoma pytaniami) – czy wszystko się mieści. */
    private void nowaProba(Glowna a, Object t, Sterowanie.Proba p, int j, String nazwa) throws Exception {
        ustaw(t, "etap", j + 1);
        ekran(a, nazwa);
        p.stan = 1; p.postep = "Jeszcze niepołączone. Czekam na SMS-a: 118 s"; ekran(a, nazwa + "-robi");
        p.stan = 4; p.wynik = "poziom 5 → 0 → 8, włączony: true, fabryczny 5; radio odpowiada średnio w 12 ms, najdłużej 41 ms, dźwięk miał: com.android.bluetooth → pl.lewym90.x5system → com.android.bluetooth";
        p.powrot = "z powrotem → 5";
        ekran(a, nazwa + "-wynik");
        p.stan = 0; p.wynik = null; p.powrot = null; p.postep = null;
    }

    private void asystent(Glowna a, Object t, String pf) throws Exception {
        java.util.List<String> w = (java.util.List<String>) pole(t, "aWyniki");
        java.util.Map<String, String> s = (java.util.Map<String, String>) pole(t, "aPodsum");
        s.clear(); w.clear(); ustaw(t, "aNr", 0); ustaw(t, "aSlucha", false); ustaw(t, "aSlysz", "");
        Mowa.katalog(a).mkdirs();
        File gotowe = new File(Mowa.katalog(a), "gotowe"); gotowe.delete();
        Mowa.pobiera = true; Mowa.procent = 42;
        ustaw(t, "etap", 10); ekran(a, pf + "08-as-pobiera");
        Mowa.pobiera = false; Mowa.blad = "brak internetu"; ekran(a, pf + "08-as-blad");
        Mowa.blad = null; gotowe.createNewFile(); ekran(a, pf + "08-as-start");
        ustaw(t, "aPytane", new java.util.ArrayList<>(java.util.Arrays.asList("Anna Nowak", "Marcin Brzęczyszczykiewicz", "Mama")));
        ustaw(t, "aKontakty", new java.util.ArrayList<>(java.util.Arrays.asList("Anna Nowak", "Marcin Brzęczyszczykiewicz", "Mama", "Tata")));
        for (int e = 11; e <= 16; e++) {
            ustaw(t, "etap", e); ustaw(t, "aNr", 0); ustaw(t, "aSlucha", false); w.clear();
            ekran(a, pf + "08-as-" + e);
            ustaw(t, "aDo", System.currentTimeMillis() + 60_000); ustaw(t, "aSlucha", true); ustaw(t, "aNr", e == 14 ? 1 : 0);
            ekran(a, pf + "08-as-" + e + "-slucha");
            ustaw(t, "aSlucha", false);
            s.put(((String[]) pole(t, "A_NAZWY"))[e - 10], e == 13 ? "11 z 12" : e == 14 ? "2 z 3" : e == 15 ? "1" : "4 z 5");
            if (e == 13) for (String p : ProbyNowe.POLECENIA) w.add("✓ " + p);
            if (e == 13) w.set(4, "✕ więcej basu (usłyszał: [włącz radio eska])");
            if (e == 14) { w.add("✓ Anna Nowak"); w.add("✕ Marcin Brzęczyszczykiewicz"); w.add("✓ Mama"); }
            ustaw(t, "aNr", -1); ustaw(t, "aLicz", 2);
            ekran(a, pf + "08-as-" + e + "-wynik");
        }
        ustaw(t, "etap", 17); ustaw(t, "aNr", 0); ekran(a, pf + "08-as-koniec");
        s.clear(); w.clear(); ustaw(t, "aSlucha", false);
    }

    @Test public void sterowanie114() throws Exception {
        SkrajneTest.RAPORT.clear();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        org.robolectric.shadows.ShadowApplication sa = org.robolectric.Shadows.shadowOf(a.getApplication());
        org.robolectric.shadows.ShadowPackageManager spm = org.robolectric.Shadows.shadowOf(a.getPackageManager());
        String[][] apl = { { "com.google.android.youtube", "YouTube" }, { "com.google.android.apps.maps", "Mapy" }, { "com.spotify.music", "Spotify" },
                { "com.android.chrome", "Chrome" }, { "com.imotor.fmam", "FMAM" }, { "com.android.gallery3d", "Galeria" }, { "com.netflix.mediaclient", "Netflix z bardzo długą nazwą aplikacji do sprawdzenia" } };
        for (String[] x : apl) {
            android.content.pm.PackageInfo pi = new android.content.pm.PackageInfo(); pi.packageName = x[0];
            pi.applicationInfo = new android.content.pm.ApplicationInfo(); pi.applicationInfo.packageName = x[0]; pi.applicationInfo.nonLocalizedLabel = x[1];
            spm.installPackage(pi);
            android.content.ComponentName cn = new android.content.ComponentName(x[0], x[0] + ".Start");
            spm.addActivityIfNotPresent(cn);
            android.content.IntentFilter f = new android.content.IntentFilter(android.content.Intent.ACTION_MAIN); f.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
            spm.addIntentFilterForActivity(cn, f);
        }
        android.os.Bundle fm = new android.os.Bundle();
        fm.putString("Media_Title", "95.60"); fm.putString("Media_PsName", "Przeboje"); fm.putInt("Media_Album", 0); fm.putInt("Media_Type", 1);
        Sterowanie.fm = fm;
        for (String l : new String[] { "Czytam com.imotor.framework.jar", "Czytam com.imotor.services.jar", "Pytam im_audio_service", "Pytam o pasma, style korektora, kanały i sygnały auta" }) Sterowanie.postep(l);
        for (String l : new String[] { "iPhone: stan pauza → gra", "iPhone zaczął grać → X5 przełącza na iPhone'a („graj”)", "po 2,5 s: iPhone GRA ✓" }) IphonePierwszy.zapisz(a, l);
        java.util.Random rnd = new java.util.Random(3);
        String[] op = { "VOICE_RECOGNITION 16 kHz mono", "MIC 48 kHz stereo", "VOICE_COMMUNICATION 16 kHz mono · wejście 15 „bottom”" };
        synchronized (Sterowanie.NAGRANIA) {
            Sterowanie.NAGRANIA.clear();
            for (int i = 0; i < 3; i++) { Sterowanie.Nagranie n = new Sterowanie.Nagranie(); n.opis = op[i]; n.hz = 16000; n.kanaly = 1; n.probki = new short[16]; n.ocena = 9 - i * 2; n.szczyt = 8000; Sterowanie.NAGRANIA.add(n); }
        }
        File wf = new File("/tmp/x5-nowe.txt");
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        for (String tr : tryby) for (String s : style) {
            p.edit().putString("tryb", tr).putString("styl_startu", s).remove(Sterowanie.P_ZROBIONE).commit();
            String pf = "n114-" + s + "-" + tr + "-";
            ustaw(a, "sekcja", "dozrobienia");
            wywolaj(a, "pokaz", "ustawienia");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "dozrobienia", false);
            ustaw(a, "sekcja", "system");
            ekran(a, pf + "system");
            // panel „Otwarte aplikacje”
            wywolaj(a, "pokaz", "start");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            OtwarteAplikacje.wyczysc();
            wywolaj(a, "pokazOtwarte");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "panel-pusty", false);
            long t0 = System.currentTimeMillis();
            long[] kiedy = { 95, 47, 12, 6, 3, 1, 0 };
            for (int i = 0; i < apl.length; i++) OtwarteAplikacje.okno(a, apl[i][0], t0 - kiedy[i] * 60_000L);
            OtwarteAplikacje.okno(a, "com.carletter.car", t0 - 30_000L);
            ekran(a, pf + "panel");
            wywolaj(a, "pokaz", "muzyka");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "panel-muzyka", false);
            wywolaj(pole(a, "otwarte"), "zamknijPanel");
            // test „Sterowanie radiem”
            sa.denyPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.ANSWER_PHONE_CALLS);
            wywolaj(a, "startTestu", TestWAucie.S_START);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            SkrajneTest.zrob(a, pf + "00-start", false);
            Object t = a.getClass().getDeclaredField("test").get(a);
            ustaw(t, "etap", 1);
            ((java.util.Set<Integer>) pole(t, "czesci")).remove(TestWAucie.S_FM);
            ekran(a, pf + "00-czesci");
            ((java.util.Set<Integer>) pole(t, "czesci")).add(TestWAucie.S_FM);
            ustaw(t, "sAutoStart", true); ustaw(t, "sAutoOd", System.currentTimeMillis() - 63_000);
            ustaw(t, "krok", TestWAucie.S_AUTO); ustaw(t, "etap", 0); ustaw(t, "sAutoGotowe", false);
            ekran(a, pf + "01-czyta");
            ustaw(t, "sAutoGotowe", true);
            ekran(a, pf + "01-przeczytane");
            wywolaj(t, "dalej", TestWAucie.S_FM);
            ekran(a, pf + "02-fm");
            java.util.List<Sterowanie.Proba> l = (java.util.List<Sterowanie.Proba>) pole(t, "sProby");
            ustaw(t, "etap", 1);
            ekran(a, pf + "02-fm-1");
            Sterowanie.Proba p0 = l.get(0);
            p0.stan = 1; ekran(a, pf + "02-fm-1-robi");
            p0.stan = 2; p0.trzymaDo = System.currentTimeMillis() + 4200;
            p0.wynik = "było 95,60 MHz (pasmo 0, 1 MHz = 100), nastawiam 89,30 → ok, kolejność: (pasmo, częstotliwość)";
            ekran(a, pf + "02-fm-1-trzyma");
            p0.stan = 4; p0.powrot = "wracam na 95,60 → ok";
            ekran(a, pf + "02-fm-1-wynik");
            p0.stan = 0; p0.wynik = null; p0.powrot = null;
            Sterowanie.Proba z = l.get(5);
            ustaw(t, "etap", 6);
            ekran(a, pf + "02-fm-6-zapis");
            z.stan = 4; z.wynik = "pominięte: radio nie podało listy ulubionych – nie wiem, w którym miejscu jest ta stacja";
            ekran(a, pf + "02-fm-6-pominiete");
            z.stan = 0; z.wynik = null;
            Sterowanie.Proba r = l.get(6);
            ustaw(t, "etap", 7); r.stan = 4;
            r.wynik = "Gra 95,60 MHz – 95.60 MHz  „Przeboje”\nRDS: true, czułość szukania FM 2, AM 1, tuner 3, region 4\nStany radia ≠ 0: 1=2, 5=1, 9=8930, 12=1, 13=0, 17=4, 21=1, 22=3, 23=5, 24=6, 25=7, 26=9";
            ekran(a, pf + "02-fm-7-odczyt");
            r.stan = 0; r.wynik = null;
            ustaw(t, "etap", 8); ekran(a, pf + "02-fm-8-zapasowa");
            for (int i = 0; i < l.size(); i++) if (i >= 10) { ustaw(t, "etap", i + 1); ekran(a, pf + "02-fm-" + (i + 1)); }
            Sterowanie.Proba jz = l.get(l.size() - 2); if (!jz.mozeStop) jz = l.get(l.size() - 1);
            assertTrue(jz.mozeStop);
            ustaw(t, "etap", l.indexOf(jz) + 1); jz.stan = 1; ekran(a, pf + "02-fm-jazda"); jz.stan = 0;
            wywolaj(t, "dalej", TestWAucie.S_EQ);
            ekran(a, pf + "03-eq");
            l = (java.util.List<Sterowanie.Proba>) pole(t, "sProby");
            Sterowanie.Proba e = l.get(1);
            ustaw(t, "etap", 2); e.stan = 4;
            e.wynik = "styl 2, pasma [0, 1, 2, 3, 4, 5, 6, 7, 8] (zakres -10…10) → [5, 6, 7, 3, 4, 5, 6, 7, 8], teraz [5, 6, 7, 3, 4, 5, 6, 7, 8], styl 2";
            e.powrot = "pasma z powrotem [0, 1, 2, 3, 4, 5, 6, 7, 8], styl 2 ✓";
            ekran(a, pf + "03-eq-2-wynik");
            e.stan = 0; e.wynik = null; e.powrot = null;
            Sterowanie.Proba b = l.get(2);
            ustaw(t, "etap", 3);
            ekran(a, pf + "03-eq-3-balans");
            for (int i = 0; i < l.size(); i++) if (l.get(i).tytul.equals("Subwoofer – poziom")) {   // od 1.14.2
                for (int j = i; j < l.size(); j++) nowaProba(a, t, l.get(j), j, pf + "03-nowe-" + (j - i));
                break;
            }
            wywolaj(t, "dalej", TestWAucie.S_EKRAN);
            ekran(a, pf + "04-ekran-zgoda");
            ustaw(t, "etap", 3);
            l = (java.util.List<Sterowanie.Proba>) pole(t, "sProby");
            l.get(2).stan = 4; l.get(2).wynik = "Jasność: 7  (1…10)\nKontrast: 50  (0…100)\nNasycenie: 50  (0…100)\nOdcień: 50  (0…100)\nTemperatura barw: 6500  (2700…9300)\nPodświetlenie: 180  (0…255)\nTemperatura procesora: 54";
            ekran(a, pf + "04-ekran-odczyt");
            l.get(2).stan = 0; l.get(2).wynik = null;
            for (int j = 3; j < l.size(); j++) nowaProba(a, t, l.get(j), j, pf + "04-nowe-" + (j - 3));
            wywolaj(t, "dalej", TestWAucie.S_APL);
            ekran(a, pf + "05-aplikacje");
            l = (java.util.List<Sterowanie.Proba>) pole(t, "sProby");
            ustaw(t, "etap", 2); l.get(1).stan = 4;
            l.get(1).wynik = "wolna pamięć: przed 0,8 GB, z otwartą Galerią 0,7 GB, po zamknięciu 0,8 GB (96 MB odzyskane); radio killApp: true → panel będzie używał polecenia radia";
            ekran(a, pf + "05-aplikacje-2-wynik");
            l.get(1).stan = 0; l.get(1).wynik = null;
            wywolaj(t, "dalej", TestWAucie.S_TEL);
            ekran(a, pf + "06-tel-zgoda");
            sa.grantPermissions(android.Manifest.permission.ANSWER_PHONE_CALLS, android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_CONTACTS);
            ekran(a, pf + "06-tel");
            ustaw(t, "etap", 1); ustaw(t, "telDo", System.currentTimeMillis() + 150_000);
            ekran(a, pf + "06-tel-czekam");
            wywolaj(t, "telStop");
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
            for (boolean rozm : new boolean[] { false, true }) {   // próbny ekran połączenia (nakładka na całe radio)
                java.lang.reflect.Method mp = t.getClass().getDeclaredMethod("telPokaz", boolean.class); mp.setAccessible(true); mp.invoke(t, rozm);
                android.view.View o = (android.view.View) pole(t, "telOkno");
                assertTrue("nakładka jest", o != null);
                o.measure(android.view.View.MeasureSpec.makeMeasureSpec(1280, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY));
                o.layout(0, 0, 1280, 720);
                android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888);
                o.draw(new android.graphics.Canvas(bm));
                new File("build/ekrany").mkdirs();
                try (java.io.FileOutputStream fo = new java.io.FileOutputStream("build/ekrany/" + pf + "06-tel-pelny-" + rozm + ".png")) { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fo); }
            }
            wywolaj(t, "telStop");
            ustaw(t, "etap", 2); ustaw(t, "telDzwoni", true); ustaw(t, "telRozmowa", true);
            ekran(a, pf + "06-tel-wynik");
            ustaw(t, "etap", 3);
            ekran(a, pf + "06-tel-wynik2");
            ustaw(t, "etap", 4);
            ekran(a, pf + "06-tel-wynik3");
            wywolaj(t, "dalej", TestWAucie.S_IPHONE);
            ekran(a, pf + "07-iphone");
            ustaw(t, "etap", 1); ustaw(t, "sIphoneOd", System.currentTimeMillis());
            ekran(a, pf + "07-iphone-czekaj");
            ustaw(t, "etap", 2); ustaw(t, "sIphoneDo", System.currentTimeMillis() + 31_000);
            ekran(a, pf + "07-iphone-pusc");
            ustaw(t, "etap", 3);
            ekran(a, pf + "07-iphone-wynik");
            ustaw(t, "etap", 5); ustaw(t, "sDrogi", "X5 przejmuje dźwięk i „graj”: nie\npauza radia FM i „graj”: GRA ✓");
            ekran(a, pf + "07-iphone-drogi");
            wywolaj(t, "dalej", TestWAucie.S_MIKRO);
            ekran(a, pf + "08-mikro-zgoda");
            sa.grantPermissions(android.Manifest.permission.RECORD_AUDIO);
            ekran(a, pf + "08-mikro");
            ustaw(t, "etap", 1); Sterowanie.mikroNr = 7; Sterowanie.mikroIle = 28; Sterowanie.poziom = 6000;
            ekran(a, pf + "08-mikro-nagrywa");
            ustaw(t, "etap", 2);
            ekran(a, pf + "08-mikro-trzy");
            ustaw(t, "etap", 3);
            ekran(a, pf + "08-mikro-google");
            ustaw(t, "etap", 4);
            ekran(a, pf + "08-mikro-mow");
            ustaw(t, "etap", 6); ekran(a, pf + "08-mikro-inny");
            asystent(a, t, pf);
            ustaw(t, "etap", 5); ustaw(t, "sMowa", "jedziemy do domu");
            ekran(a, pf + "08-mikro-wynik");
            ustaw(t, "krok", TestWAucie.S_KONIEC); ustaw(t, "etap", 0);
            ekran(a, pf + "09-koniec");
            wywolaj(a, "koniecTestu", "diagnostyka");
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        }
        new File("build/ekrany").mkdirs();
        try (java.io.FileWriter f = new java.io.FileWriter("build/ekrany/nowe114.txt")) { for (String x : SkrajneTest.RAPORT) f.write(x); }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        OtwarteAplikacje.wyczysc();
        c.pause().stop().destroy();
    }

    /** 1.15: ekran „W pobliżu” (najbliższe, po drodze, bez danych, filtr bez wyników), stacje paliw na mapie, kafelek i wiersz w Ustawieniach. */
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
}
