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

import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;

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
}
