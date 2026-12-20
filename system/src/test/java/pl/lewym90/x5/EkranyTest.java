package pl.lewym90.x5;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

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
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class EkranyTest {

    static void zapisz(Activity a, String nazwa) throws Exception {
        View v = a.getWindow().getDecorView();
        v.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1280, 720);
        Bitmap b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File("build/ekrany").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/ekrany/" + nazwa + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        // każdy ucięty tekst („…”) albo wystający poza ekran trafia do build/ekrany/uciete.txt
        StringBuilder u = new StringBuilder();
        szukajUcietych(v, u);
        // SkrajneTest (celowo za długie dane) pisze do skrajne-uciete.txt – uciete.txt ma być pusty przed wydaniem
        String plik = SKRAJNE[0] ? "build/ekrany/skrajne-uciete.txt" : "build/ekrany/uciete.txt";
        try (java.io.FileWriter f = new java.io.FileWriter(plik, true)) { f.write("== " + nazwa + " (teksty: " + SPRAWDZONE[0] + ")\n" + u); }
        SPRAWDZONE[0] = 0;
    }

    static final int[] SPRAWDZONE = { 0 };
    static final boolean[] SKRAJNE = { false };
    static void szukajUcietych(View v, StringBuilder u) { szukajUcietych(v, u, false); }
    /** przewijany = tekst w przewijanym panelu (ScrollView dłuższy od okna) – poza widokiem jest, bo da się do niego przewinąć. */
    static void szukajUcietych(View v, StringBuilder u, boolean przewijany) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f) return;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            boolean p = przewijany || (v instanceof android.widget.ScrollView && g.getChildCount() > 0 && g.getChildAt(0).getHeight() > v.getHeight())
                    || v instanceof android.widget.AbsListView;   // lista (np. kontakty) też się przewija
            for (int i = 0; i < g.getChildCount(); i++) szukajUcietych(g.getChildAt(i), u, p);
        } else if (v instanceof android.widget.TextView) {
            android.widget.TextView t = (android.widget.TextView) v;
            android.text.Layout l = t.getLayout();
            CharSequence tx = t.getText();
            if (l == null || tx == null || tx.length() == 0 || v.getWidth() == 0) return;
            SPRAWDZONE[0]++;
            boolean uciety = false;
            for (int i = 0; i < l.getLineCount(); i++) if (l.getEllipsisCount(i) > 0) uciety = true;
            int[] xy = new int[2]; v.getLocationInWindow(xy);
            boolean poza = xy[0] + v.getWidth() > 1281 || xy[1] + v.getHeight() > 721;
            boolean zaWaski = l.getLineCount() > 0 && l.getLineWidth(0) > v.getWidth() - v.getPaddingLeft() - v.getPaddingRight() + 1 && t.getMaxLines() == 1;
            android.graphics.Rect r = new android.graphics.Rect();
            boolean widac = v.getGlobalVisibleRect(r);
            boolean schowany = !widac || (long) r.width() * r.height() < (long) v.getWidth() * v.getHeight() * 9 / 10;
            if (przewijany) { poza = false; schowany = false; }
            if (uciety || poza || zaWaski || schowany) u.append(uciety ? "  UCIĘTY  " : poza ? "  POZA EKRANEM  " : zaWaski ? "  ZA WĄSKI  " : "  ZASŁONIĘTY/PRZYCIĘTY  ").append('"').append(tx).append("\" ").append(v.getWidth()).append("px @").append(xy[0]).append(',').append(xy[1]).append('\n');
        }
    }

    /** Przewija pierwszy przewijany panel na dół (do zrzutu dolnej części Ustawień). */
    static void przewin(Glowna a) {
        java.util.ArrayDeque<View> q = new java.util.ArrayDeque<>();
        q.add(a.getWindow().getDecorView());
        while (!q.isEmpty()) {
            View v = q.poll();
            if (v instanceof android.widget.ScrollView) { ((android.widget.ScrollView) v).fullScroll(View.FOCUS_DOWN); ShadowLooper.idleMainLooper(); return; }
            if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) q.add(((android.view.ViewGroup) v).getChildAt(i));
        }
    }

    static byte[] kafelZPliku(java.io.File f) {
        android.database.sqlite.SQLiteDatabase db = android.database.sqlite.SQLiteDatabase.openDatabase(f.getPath(), null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY);
        // środkowy z 3×3 kafli (zapis próbki: 3×3 wokół miasta)
        try (android.database.Cursor k = db.rawQuery("select tile_data from tiles order by tile_column, tile_row limit 1 offset 4", null)) { k.moveToFirst(); return k.getBlob(0); } finally { db.close(); }
    }

    static void wywolaj(Object o, String metoda, Object... arg) throws Exception {
        for (Method m : o.getClass().getDeclaredMethods()) if (m.getName().equals(metoda) && m.getParameterCount() == arg.length) { m.setAccessible(true); m.invoke(o, arg); return; }
        throw new NoSuchMethodException(metoda);
    }
    static void ustaw(Object o, String pole, Object w) throws Exception { Field f = o.getClass().getDeclaredField(pole); f.setAccessible(true); f.set(o, w); }
    static Object pole(Object o, String pole) throws Exception { Field f = o.getClass().getDeclaredField(pole); f.setAccessible(true); return f.get(o); }

    @Test public void wszystkieEkrany() throws Exception {
        new File("build/ekrany").mkdirs();
        new File("build/ekrany/uciete.txt").delete();
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna a = c.get();
        ustaw(a, "pobieraPogode", true);   // bez prawdziwej pogody z internetu – zrzuty mają być powtarzalne
        c.start().resume().visible();
        ShadowLooper.idleMainLooper();
        // dane przykładowe zamiast internetu
        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = 1; p.odcz = -3; p.kod = 2; p.status = "UWAGA ŚLISKO"; p.poziom = 2; p.linia2 = "Noc −6° · skrobanie +10 min"; p.linia3 = "Jutro −4° / 2°";
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25; // noc
        ustaw(a, "pogoda", p);
        java.util.List<Dane.Wpis> w = new java.util.ArrayList<>();
        String dzis = new java.text.SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date());
        Dane.Wpis x = new Dane.Wpis(); x.data = dzis; x.start = "23:59"; x.koniec = "23:59"; x.tytul = "Spotkanie u notariusza"; x.miejsce = "Krakowskie Przedmieście 12";
        x.startMs = System.currentTimeMillis() + 80 * 60_000L; x.koniecMs = x.startMs + 3600_000L; w.add(x);
        Dane.Wpis y = new Dane.Wpis(); y.data = "2099-01-01"; y.start = "09:00"; y.tytul = "Bank – podpisanie umowy"; y.startMs = 4070908800000L; y.koniecMs = y.startMs + 3600_000L; w.add(y);
        ustaw(a, "wpisy", w);
        a.getSharedPreferences("x5", 0).edit().putString("kalendarz", "https://example.org/widget/abc").commit();
        String[][] sceny = { { "start", "" }, { "muzyka", "" }, { "aplikacje", "" }, { "ustawienia", "wyglad" }, { "ustawienia", "kalendarz" }, { "ustawienia", "mapa" }, { "ustawienia", "fotoradary" }, { "ustawienia", "dozrobienia" }, { "ustawienia", "samochod" }, { "ustawienia", "system" }, { "ustawienia", "diagnostyka" } };
        for (String[] s : sceny) {
            if (!s[1].isEmpty()) ustaw(a, "sekcja", s[1]);
            wywolaj(a, "pokaz", s[0]);
            ShadowLooper.idleMainLooper();
            zapisz(a, s[0] + (s[1].isEmpty() ? "" : "-" + s[1]));
        }
        // motyw jasny: wszystkie tła pasa; niebo w nocy (motyw jasny wybrany ręcznie)
        for (String tlo : new String[] { "niebo", "bmw", "x5", "droga" }) {
            a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").putString("tlo", tlo).putInt("kolor", tlo.equals("x5") ? 2 : 1).commit();
            wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-jasny-" + tlo);
        }
        // dzień: niebo jasne nawet w ciemnym motywie
        p.wschod = System.currentTimeMillis() - 3600_000L * 3; p.zachod = System.currentTimeMillis() + 3600_000L * 3;
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("tlo", "niebo").putInt("kolor", 1).commit();
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-ciemny-niebo-dzien");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").putString("tlo", "bmw").commit();
        wywolaj(a, "pokaz", "muzyka"); ShadowLooper.idleMainLooper(); zapisz(a, "muzyka-jasny");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("tlo", "x5").putInt("kolor", 4).commit();
        wywolaj(a, "pokaz", "ustawienia"); ShadowLooper.idleMainLooper(); zapisz(a, "ustawienia-szmaragd");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "auto").putString("tlo", "bmw").putInt("kolor", 1).commit();
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25; // noc

        // udajemy zainstalowany OsmAnd (do kroku Nawigacja i ustawień)
        android.content.pm.PackageInfo pi = new android.content.pm.PackageInfo();
        pi.packageName = "net.osmand"; pi.applicationInfo = new android.content.pm.ApplicationInfo();
        pi.applicationInfo.packageName = "net.osmand"; pi.applicationInfo.nonLocalizedLabel = "OsmAnd";
        org.robolectric.Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
        // test w aucie – każdy krok
        DiagDodatki.pominDab = true;
        wywolaj(a, "startTestu", 0);
        ShadowLooper.idleMainLooper();
        zapisz(a, "test-00-start");
        Object t = a.getClass().getDeclaredField("test").get(a);
        String[] nazwy = { "start", "zgody", "auto", "kalendarz", "zrodla", "telefon", "nawigacja", "wyglad", "koniec", "kierownica" };
        for (String pk : new String[] { "com.imotor.btmusic", "com.imotor.fmam", "com.ex.dabplayer.pad", "com.spotify.music" }) {
            android.content.pm.PackageInfo pz = new android.content.pm.PackageInfo(); pz.packageName = pk;
            pz.applicationInfo = new android.content.pm.ApplicationInfo(); pz.applicationInfo.packageName = pk;
            org.robolectric.Shadows.shadowOf(a.getPackageManager()).installPackage(pz);
        }
        for (int k = 1; k <= 9; k++) {
            if (k == 2) continue;   // testy automatyczne – niżej osobno
            ustaw(t, "krok", k); ustaw(t, "etap", 0);
            if (k == 8) { wywolaj(a, "zlozRaport", "test"); }
            wywolaj(a, "zbuduj"); ShadowLooper.idleMainLooper();
            zapisz(a, String.format("test-%02d-%s", k, nazwy[k]));
            if (k == 4) {   // źródła po próbach: jedno gra, jedno się nie udało, jedno w toku
                java.lang.reflect.Field fw = Zrodla.class.getDeclaredField("wyniki"); fw.setAccessible(true);
                @SuppressWarnings("unchecked") java.util.Map<String, String> wz = (java.util.Map<String, String>) fw.get(a.zrodla);
                wz.put(Odtwarzacz.P_BT, "gra – bez aplikacji producenta, sposób 2 (usługa muzyczna)");
                wz.put(Odtwarzacz.P_FM, "gra – przez aplikację producenta (zapas)");
                wz.put(Odtwarzacz.P_DAB, "nie udało się – nie gra nawet po otwarciu aplikacji producenta");
                wz.put(Odtwarzacz.P_SPOTIFY, "włączam…");
                wywolaj(a, "zbuduj"); ShadowLooper.idleMainLooper();
                zapisz(a, "test-04-zrodla-po");
            }
            if (k == 6) {
                Sluchacz.nawigacja = Sluchacz.rozbierz("300 m • Skręć w prawo", "ul. Lipowa 1,2 km\n12 km • 15 min • 14:32", "", "net.osmand");
                ustaw(t, "etap", 2);
                wywolaj(a, "zbuduj"); ShadowLooper.idleMainLooper();
                zapisz(a, String.format("test-%02d-%s-po", k, nazwy[k]));
            }
        }
        // kierownica: dwa przyciski naciśnięte, trzeci w toku
        ustaw(t, "krok", 9);
        a.dispatchKeyEvent(new android.view.KeyEvent(1000, 1000, android.view.KeyEvent.ACTION_DOWN, 5, 0));
        a.dispatchKeyEvent(new android.view.KeyEvent(1000, 1001, android.view.KeyEvent.ACTION_UP, 5, 0));
        a.dispatchKeyEvent(new android.view.KeyEvent(2000, 2000, android.view.KeyEvent.ACTION_DOWN, 292, 0));
        ShadowLooper.idleMainLooper();
        zapisz(a, "test-03-kierownica-2");
        wywolaj(a, "koniecTestu", "diagnostyka");
        ShadowLooper.idleMainLooper();

        // Start z prowadzącą nawigacją (manewr z OsmAnd) + ustawienia nawigacji
        Sluchacz.nawigacja = Sluchacz.rozbierz("300 m • Skręć w prawo", "ul. Lipowa 1,2 km\n12 km • 15 min • 14:32", "", "net.osmand");
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-nawigacja");
        Sluchacz.nawigacja = Sluchacz.rozbierz("200 m", "Skręć w lewo w Lipowa", "14:32 · 12 min · 4,1 km", "com.google.android.apps.maps");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").commit();
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-nawigacja-google-jasny");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "auto").commit();
        Sluchacz.nawigacja = null;
        ustaw(a, "sekcja", "mapa"); wywolaj(a, "pokaz", "ustawienia"); ShadowLooper.idleMainLooper(); zapisz(a, "ustawienia-nawigacja");
        przewin(a); zapisz(a, "ustawienia-nawigacja-dol");

        // muzyka gra: długi tytuł i wykonawca mają być widoczne w całości
        try {
            android.media.session.MediaSession ses = new android.media.session.MediaSession(a, "test");
            ses.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "$UICIDEBOY$ Ft. Yelawolf & Travis Barker – Rotten Flesh (Remix)")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "$uicideboy$, Yelawolf, Travis Barker")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ALBUM, "Long Term Effects of SUFFERING")
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 297000).build());
            ses.setPlaybackState(new android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PLAYING, 75000, 1f).build());
            Object o = a.odt;
            android.media.session.MediaController mc = ses.getController();
            org.robolectric.shadows.ShadowMediaController smc = org.robolectric.Shadows.shadowOf(mc);
            smc.setPackageName("com.android.bluetooth");
            smc.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "$UICIDEBOY$ Ft. Yelawolf & Travis Barker – Rotten Flesh (Remix)")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "$uicideboy$, Yelawolf, Travis Barker")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ALBUM, "Long Term Effects of SUFFERING")
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 297000).build());
            smc.setPlaybackState(new android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PLAYING, 75000, 1f).build());
            java.lang.reflect.Field fk = o.getClass().getDeclaredField("kontroler"); fk.setAccessible(true); fk.set(o, mc);
            java.lang.reflect.Field fd = o.getClass().getDeclaredField("dziala"); fd.setAccessible(true); fd.set(o, true);
            for (String tr : new String[] { "jasny", "ciemny" }) {
                a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).commit();
                wywolaj(a, "pokaz", "muzyka"); ShadowLooper.idleMainLooper(); zapisz(a, "muzyka-gra-" + tr);
                wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-muzyka-gra-" + tr);
            }
            smc.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "Lato")
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "Sanah").putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 200000).build());
            wywolaj(a, "pokaz", "muzyka"); ShadowLooper.idleMainLooper(); zapisz(a, "muzyka-gra-krotki");
            fk.set(o, null);
            a.getSharedPreferences("x5", 0).edit().putString("tryb", "auto").commit();
        } catch (Throwable blad) { System.out.println("MUZYKA TEST: " + blad); }

        // mapa Polski w radiu (sztuczny kafel z Lublina): kafelek mapy bez internetu, oba motywy
        java.io.File mp = MapaOffline.plik(a);
        try (java.io.InputStream in = getClass().getResourceAsStream("/mapa-test.mbtiles"); java.io.FileOutputStream out = new java.io.FileOutputStream(mp)) {
            byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        MapaOffline.odswiez();
        System.out.println("MAPA OFFLINE: jest=" + MapaOffline.jest(a) + " kafel16=" + MapaOffline.kafel16(a, MapaOffline.CIEMNA, (9219 << 2) + 1, (5467 << 2) + 1));
        {
            android.location.Location l0 = new android.location.Location("gps");
            l0.setLatitude(51.2465); l0.setLongitude(22.5684); l0.setTime(System.currentTimeMillis());
            wywolaj(a, "nowaPozycja", l0);
            // prawdziwe kafle (Lublin z mapy Polski; Kraków i Warszawa tylko gdy leżą w /tmp/mapa – podgląd przy budowaniu)
            String[][] miasta = { { mp.getPath(), "lublin" }, { "/tmp/mapa/krakow.mbtiles", "krakow" }, { "/tmp/mapa/warszawa.mbtiles", "warszawa" } };
            for (String[] mi : miasta) {
                if (!new java.io.File(mi[0]).exists()) continue;
                for (boolean ciem : new boolean[] { true, false }) {
                    long t0 = System.nanoTime();
                    Bitmap duzy = MapaOffline.rysuj(MapaOffline.Mvt.czytaj(kafelZPliku(new java.io.File(mi[0]))), ciem);
                    System.out.println("MAPA RYSOWANIE " + mi[1] + (ciem ? " ciemny " : " jasny ") + (System.nanoTime() - t0) / 1_000_000 + " ms");
                    try (FileOutputStream o = new FileOutputStream("build/ekrany/mapa-offline-" + mi[1] + (ciem ? "-ciemny" : "-jasny") + ".png")) { duzy.compress(Bitmap.CompressFormat.PNG, 100, o); }
                }
            }
            for (String tr : new String[] { "ciemny", "jasny" }) {
                a.getSharedPreferences("x5", 0).edit().putString("tryb", tr).commit();
                wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper();
                zapisz(a, "start-mapa-offline-" + tr);           // pierwsze rysowanie zamawia kafle
                Thread.sleep(2500); ShadowLooper.idleMainLooper();
                zapisz(a, "start-mapa-offline-" + tr);
            }
            // podgląd do projektów wyglądu: sama mapa w kilku rozmiarach (tylko gdy jest /tmp/trasa-makieta.json)
            java.io.File tm = new java.io.File("/tmp/trasa-makieta.json");
            if (tm.exists()) {
                java.io.File wieksza = new java.io.File("/tmp/mapa/makieta.mbtiles");   // 7×7 kafli wokół Lublina (wycinek mapy Polski)
                if (wieksza.exists()) { java.nio.file.Files.copy(wieksza.toPath(), mp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); MapaOffline.odswiez(); }
                org.json.JSONObject jo = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(tm.toPath()), "UTF-8"));
                org.json.JSONArray ja = jo.getJSONArray("trasa");
                double[] trm = new double[ja.length()];
                for (int i = 0; i < trm.length; i++) trm[i] = ja.getDouble(i);
                MapaView.trasa(trm);
                org.json.JSONArray car = jo.getJSONArray("car");
                int[][] rozm = { { 1520, 720 }, { 560, 440 }, { 480, 470 } };
                for (boolean zTrasa : new boolean[] { true, false }) for (boolean ciem : new boolean[] { true }) for (int[] wh : rozm) {
                    MapaView.trasa(zTrasa ? trm : null);
                    MapaView mv = new MapaView(a, ciem, 0xFFFF9A3C);
                    mv.measure(View.MeasureSpec.makeMeasureSpec(wh[0], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(wh[1], View.MeasureSpec.EXACTLY));
                    mv.layout(0, 0, wh[0], wh[1]);
                    mv.pozycja(car.getDouble(1), car.getDouble(0), (float) jo.getDouble("kurs"));
                    mv.bezAnimacji();
                    Bitmap bm = Bitmap.createBitmap(wh[0], wh[1], Bitmap.Config.ARGB_8888);
                    mv.draw(new android.graphics.Canvas(bm));
                    for (int i = 0; i < 4; i++) { Thread.sleep(2500); ShadowLooper.idleMainLooper(); mv.draw(new android.graphics.Canvas(bm)); }
                    try (FileOutputStream o = new FileOutputStream("build/ekrany/makieta-mapa-" + (ciem ? "c-" : "j-") + (zTrasa ? "" : "bez-") + wh[0] + "x" + wh[1] + ".png")) { bm.compress(Bitmap.CompressFormat.PNG, 100, o); }
                }
                MapaView.trasa(null);
                if (wieksza.exists()) {
                    try (java.io.InputStream in = getClass().getResourceAsStream("/mapa-test.mbtiles"); java.io.FileOutputStream out = new java.io.FileOutputStream(mp)) {
                        byte[] buf = new byte[8192]; for (int n2; (n2 = in.read(buf)) > 0; ) out.write(buf, 0, n2);
                    }
                    MapaOffline.odswiez();
                }
            }
            // 1.5: mapa obraca się w kierunku jazdy (jedzie na południowy wschód i na zachód), napisy zawsze czytelne
            for (int kurs : new int[] { 135, 250 }) {
                a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").commit();
                android.location.Location lk = new android.location.Location("gps");
                lk.setLatitude(51.2465); lk.setLongitude(22.5684); lk.setSpeed(12); lk.setBearing(kurs); lk.setTime(System.currentTimeMillis());
                wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper();
                wywolaj(a, "nowaPozycja", lk);
                java.lang.reflect.Field fm = Glowna.class.getDeclaredField("mapa"); fm.setAccessible(true);
                MapaView mv = (MapaView) fm.get(a);
                mv.bezAnimacji(); ShadowLooper.idleMainLooper();
                zapisz(a, "start-mapa-obrot-" + kurs);
                Thread.sleep(2500); ShadowLooper.idleMainLooper(); mv.bezAnimacji(); ShadowLooper.idleMainLooper();
                Thread.sleep(800); ShadowLooper.idleMainLooper();
                zapisz(a, "start-mapa-obrot-" + kurs);
            }
            a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").commit();
            ustaw(a, "sekcja", "mapa"); wywolaj(a, "pokaz", "ustawienia"); ShadowLooper.idleMainLooper(); zapisz(a, "ustawienia-mapa-offline");
            a.getSharedPreferences("x5", 0).edit().putString("tryb", "auto").commit();
        }

        // moja nawigacja prowadzi: manewr, czas dojazdu i linia trasy na kafelku mapy
        android.location.Location loc = new android.location.Location("gps");
        loc.setLatitude(51.2465); loc.setLongitude(22.5684); loc.setSpeed(12); loc.setBearing(10); loc.setTime(System.currentTimeMillis());
        wywolaj(a, "nowaPozycja", loc);
        double[] tr = new double[80];
        for (int i = 0; i < 20; i++) { tr[2 * i] = 22.5684; tr[2 * i + 1] = 51.2465 + i * 0.0002; }
        for (int i = 20; i < 40; i++) { tr[2 * i] = 22.5684 + (i - 19) * 0.0003; tr[2 * i + 1] = 51.2465 + 19 * 0.0002; }
        MapaView.trasa(tr);
        Nawigacja n = a.nawi;
        n.prowadzi = true; n.ikona = "right"; n.dyst = "300 m"; n.tekst = "Skręć w prawo w aleję Kraśnicką"; n.eta = "14:32"; n.zostalo = "12 km"; n.czas = "15 min";
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-moja-nawigacja");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").commit();
        n.ikona = ""; n.tekst = "Zjedź lekko w lewo na S17"; n.dyst = "1,2 km";
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-moja-nawigacja-jasny");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "auto").commit();
        n.prowadzi = false; MapaView.trasa(null);
        wywolaj(a, "pokaz", "nawigacja"); ShadowLooper.idleMainLooper(); zapisz(a, "nawigacja-ekran");
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper();

        // żywe niebo: oba motywy, różne pory i pogoda
        Object[][] nieba = { { "ciemny", 0, false }, { "ciemny", 61, false }, { "ciemny", 0, true }, { "jasny", 2, false }, { "jasny", 71, false }, { "jasny", 0, true } };
        for (Object[] q : nieba) {
            boolean noc = (Boolean) q[2];
            p.kod = (Integer) q[1];
            if (noc) { p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25; }
            else { p.wschod = System.currentTimeMillis() - 3600_000L * 3; p.zachod = System.currentTimeMillis() + 3600_000L * 5; }
            a.getSharedPreferences("x5", 0).edit().putString("tryb", (String) q[0]).putString("tlo", "niebo").putInt("kolor", 1).commit();
            ustaw(a, "pogoda", p); ustaw(a, "pogodaPobrana", System.currentTimeMillis());
            wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper();
            zapisz(a, "niebo-" + q[0] + "-" + (noc ? "noc" : "dzien") + "-" + q[1]);
        }
        p.kod = 2; p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25;
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "auto").putString("tlo", "bmw").commit();

        // diagnostyka: testy statyczne i nasłuch nie mogą się wysypać
        final StringBuilder wynik = new StringBuilder();
        Thread th = new Thread(() -> {
            try {
                wynik.append(DiagDodatki.statyczne(a.getApplicationContext(), q -> { }));
                wynik.append(Diagnostyka.testy(a.getApplicationContext(), q -> { }));
            } catch (Throwable e) { wynik.append("WYJATEK ").append(android.util.Log.getStackTraceString(e)); }
        });
        th.start();
        while (th.isAlive()) { ShadowLooper.idleMainLooper(); Thread.sleep(50); }
        new File("build/ekrany").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/ekrany/raport.txt")) { o.write(wynik.toString().getBytes("UTF-8")); }
        if (wynik.indexOf("WYJATEK") >= 0) throw new AssertionError(wynik.toString());
        ustaw(a, "raportDiag", wynik.toString());
        wywolaj(a, "startNasluchu");
        ShadowLooper.idleMainLooper();
        wywolaj(a, "zakonczNasluch");
        wywolaj(a, "zlozRaport", "odpowiedzi testowe");
        ustaw(a, "sekcja", "diagnostyka");
        wywolaj(a, "pokaz", "ustawienia");
        ShadowLooper.idleMainLooper();
        zapisz(a, "diagnostyka-po-tescie");
        c.pause().stop().destroy();
    }
}
