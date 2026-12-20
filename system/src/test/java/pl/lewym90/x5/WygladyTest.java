package pl.lewym90.x5;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;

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
import java.util.ArrayList;
import java.util.List;

import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;
import static pl.lewym90.x5.EkranyTest.zapisz;

/** Zrzuty pięciu wyglądów Startu: bez prowadzenia i z prowadzeniem, z muzyką i bez, różne manewry („Szyba”). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class WygladyTest {

    /** Wymyślona okładka (do zrzutów): barwne tło, słońce i linie. */
    static Bitmap okladka() {
        Bitmap b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 400, 400, new int[] { 0xFF1F7A8C, 0xFF3B2A6B, 0xFF9A2C6E }, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 400, 400, p);
        p.setShader(null); p.setColor(0xFFF6E7D0);
        c.drawCircle(256, 150, 60, p);
        for (int i = 0; i < 3; i++) { p.setAlpha(180 - i * 55); c.drawRect(0, 290 + i * 22, 400, 296 + i * 22, p); }
        return b;
    }

    static void mapyBezAnimacji(View v) {
        if (v instanceof MapaView) ((MapaView) v).bezAnimacji();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) mapyBezAnimacji(((ViewGroup) v).getChildAt(i));
    }

    static void zrzut(Glowna a, String nazwa) throws Exception {
        ShadowLooper.idleMainLooper();
        mapyBezAnimacji(a.getWindow().getDecorView());
        for (int i = 0; i < 3; i++) { zapisz(a, nazwa); Thread.sleep(900); ShadowLooper.idleMainLooper(); mapyBezAnimacji(a.getWindow().getDecorView()); }
        zapisz(a, nazwa);
    }

    @Test public void piecWygladow() throws Exception {
        new File("build/ekrany").mkdirs();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = c.get();
        ustaw(a, "pobieraPogode", true);
        c.start().resume().visible();
        ShadowLooper.idleMainLooper();
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("tlo", "bmw").putInt("kolor", 1).putString("kalendarz", "https://example.org/widget/abc").commit();

        // pogoda: spokojna noc
        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = 6; p.odcz = 2; p.kod = 3; p.status = "SUCHO"; p.poziom = 0; p.linia2 = "Bez opadów 12 godz."; p.linia3 = "Jutro 5° / 10°";
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25;
        ustaw(a, "pogoda", p);
        // Kalendarz: kolacja za 1 godz. 17 min
        List<Dane.Wpis> w = new ArrayList<>();
        Dane.Wpis x = new Dane.Wpis();
        x.data = new java.text.SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date());
        x.startMs = System.currentTimeMillis() + 77 * 60_000L; x.koniecMs = x.startMs + 2 * 3600_000L;
        x.start = new java.text.SimpleDateFormat("H:mm").format(new java.util.Date(x.startMs)); x.koniec = "21:30";
        x.tytul = "Kolacja u rodziców"; x.miejsce = "Grodzka 7, Lublin";
        w.add(x);
        ustaw(a, "wpisy", w);

        // mapa w radiu (większy wycinek, gdy jest) i pozycja: Głęboka, 48 km/h na wschód-południowy wschód
        File mp = MapaOffline.plik(a);
        File wieksza = new File("/tmp/mapa/makieta.mbtiles");
        if (wieksza.exists()) java.nio.file.Files.copy(wieksza.toPath(), mp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        else try (java.io.InputStream in = getClass().getResourceAsStream("/mapa-test.mbtiles"); java.io.FileOutputStream out = new java.io.FileOutputStream(mp)) {
            byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        MapaOffline.odswiez();
        double lat = 51.240136, lon = 22.548792;
        android.location.Location l = new android.location.Location("gps");
        l.setLatitude(lat); l.setLongitude(lon); l.setSpeed(13.4f); l.setBearing(115.5f); l.setTime(System.currentTimeMillis());
        wywolaj(a, "nowaPozycja", l);

        // ostatnie cele z nawigacji
        Nawigacja n = a.nawi;
        n.cele.clear();
        n.cele.add(new String[] { "Dom", "Lipowa 3", "51.24", "22.55", "home" });
        n.cele.add(new String[] { "Galeria Olimp", "Al. Spółdzielczości Pracy 34", "51.268", "22.548", "recent" });
        n.cele.add(new String[] { "Stare Miasto", "Lublin", "51.248", "22.568", "recent" });

        // trasa: Głęboka → w prawo w Nadbystrzycką (z makiety, gdy jest), inaczej prosto
        double[] trasa;
        File tm = new File("/tmp/trasa-makieta.json");
        if (tm.exists()) {
            org.json.JSONArray ja = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(tm.toPath()), "UTF-8")).getJSONArray("trasa");
            trasa = new double[ja.length()];
            for (int i = 0; i < trasa.length; i++) trasa[i] = ja.getDouble(i);
        } else trasa = new double[] { lon, lat, lon + 0.004, lat - 0.0015, lon + 0.008, lat - 0.004 };

        String[] style = { "ceramika", "mapa", "zegary", "nastroj", "szyba", "klasyczny" };
        for (int z = 0; z < 2; z++) {   // 0 = bez muzyki (dostęp jest, nic nie gra), 1 = gra muzyka
            Object o = a.odt;
            java.lang.reflect.Field fd = o.getClass().getDeclaredField("dziala"); fd.setAccessible(true); fd.set(o, true);
            if (z == 1) {
                android.media.session.MediaSession ses = new android.media.session.MediaSession(a, "test");
                android.media.session.MediaController mc = ses.getController();
                org.robolectric.shadows.ShadowMediaController smc = org.robolectric.Shadows.shadowOf(mc);
                smc.setPackageName("com.android.bluetooth");
                smc.setMetadata(new android.media.MediaMetadata.Builder()
                        .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "Długa prosta")
                        .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "Pasmo Ruchu")
                        .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, okladka())
                        .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 238000).build());
                smc.setPlaybackState(new android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PLAYING, 102000, 0f).build());
                java.lang.reflect.Field fk = o.getClass().getDeclaredField("kontroler"); fk.setAccessible(true); fk.set(o, mc);
            }
            for (String s : style) {
                a.getSharedPreferences("x5", 0).edit().putString("styl_startu", s).commit();
                n.prowadzi = false; MapaView.trasa(null);
                wywolaj(a, "pokaz", "start");
                zrzut(a, "wyglad-" + s + "-bez" + (z == 1 ? "" : "-cisza"));
                if (z == 0) continue;
                n.prowadzi = true; n.ikona = "right"; n.dyst = "350 m"; n.tekst = "Skręć w prawo w ulicę Nadbystrzycką"; n.znak = "";
                n.eta = "18:27"; n.zostalo = "6,7 km"; n.czas = "14 min"; n.lim = "50"; n.kmStart = 8.0; n.pasy = new int[][] { { 0, -90 }, { 0, 0 }, { 0, 0 }, { 1, 90 } };
                MapaView.trasa(trasa);
                wywolaj(a, "pokaz", "start");
                zrzut(a, "wyglad-" + s + "-nawi");
            }
        }
        // jasny motyw: wszystkie wyglądy bez prowadzenia i z prowadzeniem
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").commit();
        for (String s : style) {
            a.getSharedPreferences("x5", 0).edit().putString("styl_startu", s).commit();
            n.prowadzi = false; MapaView.trasa(null);
            wywolaj(a, "pokaz", "start");
            zrzut(a, "wyglad-" + s + "-jasny-bez");
            n.prowadzi = true; n.ikona = "right"; n.dyst = "350 m"; n.tekst = "Skręć w prawo w ulicę Nadbystrzycką"; n.znak = "";
            n.eta = "18:27"; n.zostalo = "6,7 km"; n.czas = "14 min"; n.lim = "50"; n.kmStart = 8.0; n.pasy = new int[][] { { 0, -90 }, { 0, 0 }, { 0, 0 }, { 1, 90 } };
            MapaView.trasa(trasa);
            wywolaj(a, "pokaz", "start");
            zrzut(a, "wyglad-" + s + "-jasny-nawi");
        }
        n.prowadzi = false; MapaView.trasa(null);
        ustaw(a, "sekcja", "wyglad");
        wywolaj(a, "pokaz", "ustawienia");
        zrzut(a, "wyglad-ustawienia-jasny");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").commit();
        // „Szyba”: inne manewry
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "szyba").commit();
        String[][] man = { { "left", "120 m", "Skręć w lewo w ulicę Diamentową" }, { "roundabout", "1,2 km", "Na rondzie zjedź drugim zjazdem" },
                { "slight-right", "800 m", "Zjedź lekko w prawo na S17" }, { "uturn", "60 m", "Zawróć" }, { "straight", "2,4 km", "Jedź prosto" } };
        for (String tr : new String[] { "ciemny", "jasny" }) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).commit();
            for (String[] q : man) {
                n.prowadzi = true; n.ikona = q[0]; n.dyst = q[1]; n.tekst = q[2];
                wywolaj(a, "pokaz", "start");
                zrzut(a, "wyglad-szyba-" + (tr.equals("jasny") ? "jasny-" : "") + q[0]);
            }
        }
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").commit();
        n.prowadzi = false; MapaView.trasa(null);
        // Ustawienia → Wygląd z wyborem wyglądu Startu
        ustaw(a, "sekcja", "wyglad");
        wywolaj(a, "pokaz", "ustawienia");
        zrzut(a, "wyglad-ustawienia");
        a.getSharedPreferences("x5", 0).edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit();
        c.pause().stop().destroy();
    }
}
