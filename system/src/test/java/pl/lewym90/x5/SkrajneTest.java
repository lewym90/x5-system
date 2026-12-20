package pl.lewym90.x5;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;
import static pl.lewym90.x5.WygladyTest.zrzut;

/**
 * Skrajne dane we wszystkich wyglądach, jasne i ciemne: bardzo długie tytuły, wykonawcy, wpisy Kalendarza, ulice i cele,
 * trzycyfrowa prędkość i ograniczenie, 6 pasów, ostrzeżenie pogodowe, mróz. Oprócz zrzutów (skr-*.png) zapisuje
 * build/ekrany/skrajne.txt: napisy nachodzące na siebie i wystające z karty (uciete.txt dopisuje EkranyTest.zapisz).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class SkrajneTest {

    static final String TYTUL = "Bohemian Rhapsody (Live at Wembley Stadium, 13 July 1986) – Remastered 2011";
    static final String WYKONAWCA = "Florence + The Machine feat. Kendrick Lamar & The Weeknd";
    static final String ALBUM = "Wielkie przeboje lat osiemdziesiątych i dziewięćdziesiątych – wydanie kolekcjonerskie";

    static void muzyka(Glowna a, String tytul, String wyk, String album, String pakiet, boolean okladka, long dl) throws Exception {
        android.media.session.MediaSession ses = new android.media.session.MediaSession(a, "skr");
        android.media.session.MediaController mc = ses.getController();
        org.robolectric.shadows.ShadowMediaController smc = org.robolectric.Shadows.shadowOf(mc);
        smc.setPackageName(pakiet);
        android.media.MediaMetadata.Builder b = new android.media.MediaMetadata.Builder();
        if (tytul != null) b.putString(android.media.MediaMetadata.METADATA_KEY_TITLE, tytul);
        if (wyk != null) b.putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, wyk);
        if (album != null) b.putString(android.media.MediaMetadata.METADATA_KEY_ALBUM, album);
        if (okladka) b.putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, WygladyTest.okladka());
        if (dl > 0) b.putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, dl);
        smc.setMetadata(b.build());
        smc.setPlaybackState(new android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PLAYING, dl > 0 ? dl * 2 / 3 : 0, 0f).build());
        Object o = a.odt;
        java.lang.reflect.Field fk = o.getClass().getDeclaredField("kontroler"); fk.setAccessible(true); fk.set(o, mc);
    }

    static List<Dane.Wpis> planSkrajny() {
        long t = System.currentTimeMillis();
        List<Dane.Wpis> w = new ArrayList<>();
        w.add(KalendarzTest.wpis(t + 50 * 60_000L, t + 140 * 60_000L, "Spotkanie z klientem w sprawie sprzedaży mieszkania na Kazimierzu – podpisanie umowy przedwstępnej u notariusza",
                "ul. Księcia Józefa Poniatowskiego 128/14, 31-542 Kraków, klatka B, domofon 14", 0xFFFF3B30));
        w.add(KalendarzTest.calyDzien(1, "Urodziny Kasi – kupić kwiaty, tort i prezent (perfumy z listy w notatkach)", 0xFFAF52DE, false));
        w.add(KalendarzTest.wpis(KalendarzTest.dzien(1, 9, 30), KalendarzTest.dzien(1, 10, 30), "Oglądanie mieszkania trzypokojowego z balkonem na Kazimierzu z dwojgiem kupujących",
                "Józefa Dietla 112/7, Kraków-Stare Miasto", 0xFF0A84FF));
        w.add(KalendarzTest.wpis(KalendarzTest.dzien(1, 23, 0), KalendarzTest.dzien(2, 1, 0), "Notariusz", "Rynek Główny 28, Kraków", 0xFFFF9500));
        w.add(KalendarzTest.calyDzien(2, "Zapłacić OC i AC za BMW X5 – termin mija o północy, przelew z konta firmowego", 0xFFFF3B30, true));
        for (int i = 3; i < 9; i++) w.add(KalendarzTest.wpis(KalendarzTest.dzien(i, 18, 0), KalendarzTest.dzien(i, 19, 30), "Siłownia – trening nóg i pleców", "Zdrofit Kraków Bonarka, Puszkarska 7H", 0xFF34C759));
        return w;
    }

    static void prowadzenie(Nawigacja n) {
        n.prowadzi = true; n.ikona = "slight-right"; n.dyst = "1,2 km";
        n.tekst = "Zjedź lekko w prawo na drogę ekspresową S17 w kierunku Warszawy i Garwolina";
        n.znak = "S17 / E372 – Warszawa, Garwolin, Ryki";
        n.eta = "23:59"; n.zostalo = "1 234 km"; n.czas = "13 godz. 47 min"; n.lim = "120"; n.kmStart = 1400.0;
        n.pasy = new int[][] { { 0, -90 }, { 0, -90, 0 }, { 0, 0 }, { 0, 0 }, { 1, 0, 45 }, { 1, 45 } };
        n.pasyMij = false;
    }

    // ------------------------------------------------------------------ wykrywanie
    static final List<String> RAPORT = new ArrayList<>();

    static Rect tekstNaEkranie(TextView t) {
        android.text.Layout l = t.getLayout();
        int[] xy = new int[2]; t.getLocationInWindow(xy);
        if (l == null) return new Rect(xy[0], xy[1], xy[0] + t.getWidth(), xy[1] + t.getHeight());
        float lewo = Float.MAX_VALUE, prawo = 0;
        for (int i = 0; i < l.getLineCount(); i++) { lewo = Math.min(lewo, l.getLineLeft(i)); prawo = Math.max(prawo, l.getLineRight(i)); }
        int x0 = xy[0] + t.getTotalPaddingLeft() + Math.round(lewo), x1 = xy[0] + t.getTotalPaddingLeft() + Math.round(prawo);
        int y0 = xy[1] + t.getTotalPaddingTop(), y1 = y0 + l.getHeight();
        return new Rect(x0, y0, Math.max(x0 + 1, x1), y1);
    }

    static void zbierz(View v, List<TextView> l) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f) return;
        if (v instanceof ViewGroup) {
            if (v instanceof android.widget.ScrollView || v instanceof android.widget.AbsListView || v instanceof android.widget.HorizontalScrollView) return;   // listy przewijane – osobno
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) zbierz(((ViewGroup) v).getChildAt(i), l);
        } else if (v instanceof TextView && ((TextView) v).getText() != null && ((TextView) v).getText().toString().trim().length() > 0) l.add((TextView) v);
    }

    /** Najbliższy przodek z tłem (karta, pigułka, przycisk) – napis ma się w nim mieścić. */
    static View karta(View t) {
        android.view.ViewParent p = t.getParent();
        if (t.getBackground() != null) return t;
        while (p instanceof View) {
            View v = (View) p;
            if (v.getBackground() != null && v.getWidth() < 1280) return v;
            p = v.getParent();
        }
        return null;
    }

    static void sprawdz(Glowna a, String nazwa, boolean nakladka) {
        List<TextView> l = new ArrayList<>();
        zbierz(a.getWindow().getDecorView(), l);
        StringBuilder u = new StringBuilder();
        List<Rect> r = new ArrayList<>();
        for (TextView t : l) r.add(tekstNaEkranie(t));
        if (!nakladka) for (int i = 0; i < l.size(); i++) for (int j = i + 1; j < l.size(); j++) {
            Rect x = new Rect(r.get(i));
            if (x.intersect(r.get(j)) && x.width() > 3 && x.height() > 3)
                u.append("  NACHODZI  \"").append(l.get(i).getText()).append("\" ").append(r.get(i).toShortString()).append("  na  \"").append(l.get(j).getText()).append("\" ").append(r.get(j).toShortString()).append('\n');
        }
        for (int i = 0; i < l.size(); i++) {
            TextView t = l.get(i);
            View k = karta(t);
            if (k == null || k == t) continue;
            int[] xy = new int[2]; k.getLocationInWindow(xy);
            Rect kr = new Rect(xy[0] - 2, xy[1] - 2, xy[0] + k.getWidth() + 2, xy[1] + k.getHeight() + 2);
            if (!kr.contains(r.get(i))) u.append("  WYSTAJE Z KARTY  \"").append(t.getText()).append("\" ").append(r.get(i).toShortString()).append(" karta ").append(kr.toShortString()).append('\n');
        }
        // napisy pomniejszone przez dopasuj() poniżej 15 px – za małe do czytania w jeździe
        for (TextView t : l) if (t.getTextSize() < 14.5f) u.append("  MAŁY ").append(Math.round(t.getTextSize())).append("px  \"").append(t.getText()).append("\"\n");
        RAPORT.add("== " + nazwa + "\n" + u);
    }

    static void zrob(Glowna a, String nazwa, boolean nakladka) throws Exception {
        zrzut(a, nazwa);
        sprawdz(a, nazwa, nakladka);
    }

    @Test public void skrajneDane() throws Exception {
        EkranyTest.SKRAJNE[0] = true;
        new File("build/ekrany/skrajne-uciete.txt").delete();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = -12; p.odcz = -19; p.kod = 66; p.status = "OSTRZEŻENIE: MARZNĄCY DESZCZ I GOŁOLEDŹ"; p.poziom = 2;
        p.linia2 = "Noc −16° · skrobanie szyb +15 min · ślisko na mostach"; p.linia3 = "Jutro −14° / −8°, śnieg 12 cm";
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25;
        ustaw(a, "pogoda", p);
        ustaw(a, "wpisy", planSkrajny());
        ustaw(a, "kalendarzPobrany", System.currentTimeMillis());
        android.location.Location loc = new android.location.Location("gps");
        loc.setLatitude(51.240136); loc.setLongitude(22.548792); loc.setSpeed(39.5f); loc.setBearing(115.5f); loc.setTime(System.currentTimeMillis());
        wywolaj(a, "nowaPozycja", loc);
        Nawigacja n = a.nawi;
        n.cele.clear();
        n.cele.add(new String[] { "Dom – Lipowa 3, Lublin-Czechów Północny", "Lipowa 3", "50.06", "19.94", "home" });
        n.cele.add(new String[] { "Centrum Handlowe Galeria Krakowska – parking podziemny P2", "Pawia 5", "50.067", "19.945", "recent" });
        n.cele.add(new String[] { "Biuro AM Nieruchomości", "Kraków", "49.0", "20.0", "work" });
        n.cele.add(new String[] { "Stare Miasto", "Lublin", "51.248", "22.568", "recent" });
        muzyka(a, TYTUL, WYKONAWCA, ALBUM, "com.spotify.music", true, 5_999_000L);

        File wf = new File("/tmp/x5-skrajne.txt");   // opcjonalnie: 1. linia – wyglądy, 2. – motywy
        String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] l = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (l.length > 0 && !l[0].trim().isEmpty()) style = l[0].trim().split(","); if (l.length > 1 && !l[1].trim().isEmpty()) tryby = l[1].trim().split(","); }

        for (String tr : tryby) for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
            String pf = "skr-" + s + "-" + tr + "-";
            n.prowadzi = false; MapaView.trasa(null); Sluchacz.nawigacja = null;
            wywolaj(a, "pokaz", "start");
            zrob(a, pf + "bez", false);
            prowadzenie(n);
            wywolaj(a, "pokaz", "start");
            zrob(a, pf + "nawi", false);
            // obca nawigacja (powiadomienie Google / OsmAnd) – bez kolumn przyjazdu, z linią
            n.prowadzi = false;
            Sluchacz.nawigacja = new String[] { "2,4 km", "Kieruj się na Aleję Generała Władysława Andersa w stronę Ronda Ofiar Katynia", "Przyjazd 23:59 · 1 234 km · 13 godz. 47 min" };
            wywolaj(a, "pokaz", "start");
            zrob(a, pf + "obca", false);
            Sluchacz.nawigacja = null;
            wywolaj(a, "pokaz", "muzyka");
            zrob(a, pf + "muzyka", false);
            wywolaj(a, "pokaz", "start");
            wywolaj(a, "pokazKalendarz");
            ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
            zrob(a, pf + "kal", true);
            wywolaj(a, "pokazKalendarz");
            ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        }
        // radio FM bez opisu i nic nie gra – tylko Start
        muzyka(a, null, null, null, "com.imotor.fmam", false, 0);
        for (String tr : tryby) for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
            wywolaj(a, "pokaz", "start");
            zrob(a, "skr-" + s + "-" + tr + "-fm", false);
        }
        // pusto: zaraz po uruchomieniu – bez pogody, bez GPS, Kalendarz niepołączony, nic nie gra
        ustaw(a, "pogoda", null);
        ustaw(a, "wpisy", null);
        ustaw(a, "maFix", false);
        n.cele.clear();
        java.lang.reflect.Field fk = a.odt.getClass().getDeclaredField("kontroler"); fk.setAccessible(true); fk.set(a.odt, null);
        a.getSharedPreferences("x5", 0).edit().remove("kalendarz").commit();
        for (String tr : tryby) for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
            wywolaj(a, "pokaz", "start");
            zrob(a, "skr-" + s + "-" + tr + "-pusto", false);
        }
        // Test w aucie w każdym wyglądzie (ciemny i jasny): start, źródła muzyki, wygląd
        DiagDodatki.pominDab = true;
        for (String tr : tryby) for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).putString("styl_startu", s).commit();
            wywolaj(a, "startTestu", 0);
            ShadowLooper.idleMainLooper();
            Object t = a.getClass().getDeclaredField("test").get(a);
            for (int k : new int[] { 0, 4, 7 }) {
                ustaw(t, "krok", k); ustaw(t, "etap", 0);
                wywolaj(a, "zbuduj"); ShadowLooper.idleMainLooper();
                EkranyTest.zapisz(a, "skr-" + s + "-" + tr + "-test" + k);
                sprawdz(a, "skr-" + s + "-" + tr + "-test" + k, false);
            }
            wywolaj(a, "koniecTestu", "diagnostyka");
            ShadowLooper.idleMainLooper();
        }
        try (FileWriter f = new FileWriter("build/ekrany/skrajne.txt")) { for (String x : RAPORT) f.write(x); }
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        c.pause().stop().destroy();
        EkranyTest.SKRAJNE[0] = false;
    }
}
