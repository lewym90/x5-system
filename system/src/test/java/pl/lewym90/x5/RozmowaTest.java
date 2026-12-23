package pl.lewym90.x5;

import android.app.Application;
import android.content.Intent;
import android.os.IBinder;
import android.os.Parcel;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static pl.lewym90.x5.EkranyTest.ustaw;
import static pl.lewym90.x5.EkranyTest.wywolaj;

/** Od 1.23: ekran rozmowy i pasek głośności – kolejność zdarzeń jak w raportach z auta, przyciski, zrzuty n123-*.png. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class RozmowaTest {
    private final Application c = RuntimeEnvironment.getApplication();

    /** Usługa dźwięku radia: mikrofon i głośność. */
    static final class Dzwiek extends android.os.Binder {
        volatile boolean mik = false; volatile int vol = 7; volatile IBinder sluchacz; final List<Boolean> zmiany = java.util.Collections.synchronizedList(new ArrayList<>());
        @Override protected boolean onTransact(int kod, Parcel d, Parcel r, int f) {
            d.enforceInterface(Sterowanie.AUDIO); r.writeNoException();
            if (kod == 12) { mik = d.readInt() != 0; zmiany.add(mik); } else if (kod == 13) r.writeInt(mik ? 1 : 0); else if (kod == 11) r.writeInt(vol); else if (kod == 9) vol = d.readInt();
            else if (kod == 8) { r.writeInt(1); r.writeInt(0); r.writeInt(30); } else if (kod == 33) { sluchacz = d.readStrongBinder(); r.writeInt(1); } else r.writeInt(0);
            return true;
        }
        void powiedz(int kod, int v) throws Exception { Parcel p = Parcel.obtain(), r = Parcel.obtain(); p.writeInterfaceToken(Sterowanie.AUDIO_CB); p.writeInt(v); sluchacz.transact(kod, p, r, IBinder.FLAG_ONEWAY); ShadowLooper.idleMainLooper(); }
    }
    private final Dzwiek dz = new Dzwiek();

    @Before public void przed() {
        Sterowanie.BINDERY.put(Sterowanie.U_AUDIO, dz);
        Shadows.shadowOf(c).grantPermissions(android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.ANSWER_PHONE_CALLS);
        Rozmowa.odNowaNasluch(); Rozmowa.start(c); Rozmowa.zegar = 1_000_000; Klawisze.naEkranie = ""; Klawisze.ja = null;
        Motyw.prefs(c).edit().putString("hfp_kod_android", android.os.Build.FINGERPRINT).putInt("hfp_kod_sendDTMF", 19).putInt("hfp_kod_rejectCall", 14).commit();
    }
    @After public void po() { Rozmowa.odNowa(); Rozmowa.zegar = -1; Sterowanie.BINDERY.clear(); PasekGlosnosci.stop(); Hfp.testUsluga = null; }

    private static void cicho(long ms) throws Exception { for (int i = 0; i < 6; i++) { Thread.sleep(25); ShadowLooper.idleMainLooper(ms / 6, TimeUnit.MILLISECONDS); } }
    private static void linia(int id, int stan, String nr, boolean wych) { Rozmowa.Linia l = new Rozmowa.Linia(); l.id = id; l.stan = stan; l.numer = nr; l.wychodzace = wych; Rozmowa.linia(l); }
    private static void napisy(View v, List<String> o) { if (v == null || v.getVisibility() != View.VISIBLE) return; if (v instanceof TextView) o.add(((TextView) v).getText().toString()); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) napisy(((ViewGroup) v).getChildAt(i), o); }
    private static List<String> napisy() { List<String> o = new ArrayList<>(); napisy(RozmowaEkran.widok, o); return o; }
    private static void ma(String t) { for (String x : napisy()) if (x.contains(t)) return; fail("brak „" + t + "” w " + napisy()); }
    private static View z(View v, String t) { if (v instanceof TextView && ((TextView) v).getText().toString().equals(t)) return v; if (t.equals(v.getContentDescription())) return v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View w = z(((ViewGroup) v).getChildAt(i), t); if (w != null) return w; } return null; }
    private static void stuk(String t) throws Exception { View v = z(RozmowaEkran.widok, t); assertNotNull("brak przycisku " + t + " w " + napisy(), v); while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); cicho(120); }

    @Test public void przychodzaceJakWAucie() throws Exception {
        // raport 22.12, 19:18: Bluetooth 1 s przed Androidem, numer dopiero w drugim komunikacie
        linia(1, Rozmowa.L_PRZYCHODZI, "", false); assertEquals(Rozmowa.DZWONI, Rozmowa.stan); ma("Numer ukryty");
        Rozmowa.telefon(1, null); Rozmowa.telefon(1, "+48600100200"); assertEquals(Rozmowa.DZWONI, Rozmowa.stan); ma("600 100 200"); ma("Odbierz");
        Rozmowa.telefon(2, "+48600100200"); assertEquals("Android bywa szybszy przy odebraniu", Rozmowa.TRWA, Rozmowa.stan);
        linia(1, Rozmowa.L_TRWA, "600100200", false); assertEquals(Rozmowa.TRWA, Rozmowa.stan);
        Rozmowa.zegar += 167_000; RozmowaEkran.tik(); ma("02:47"); ma("Rozłącz"); ma("600 100 200");
        linia(1, Rozmowa.L_KONIEC, "600100200", false); Rozmowa.telefon(0, ""); assertEquals(Rozmowa.KONIEC, Rozmowa.stan); ma("Rozłączono");
        cicho(1000); assertEquals(Rozmowa.BRAK, Rozmowa.stan); assertNull(RozmowaEkran.widok); assertNull("odebrane", Rozmowa.nieodebrane);
    }

    @Test public void wychodzaceINieodebrane() throws Exception {
        linia(1, Rozmowa.L_WYBIERA, "600100200", true); Rozmowa.telefon(2, "600100200"); assertEquals(Rozmowa.WYBIERA, Rozmowa.stan); ma("Dzwonię…");
        linia(1, Rozmowa.L_DZWONI_TAM, "600100200", true); Rozmowa.zegar += 9000; linia(1, Rozmowa.L_TRWA, "600100200", true); RozmowaEkran.tik(); ma("00:00");
        linia(1, Rozmowa.L_KONIEC, "", true); Rozmowa.telefon(0, ""); cicho(1000); assertNull(Rozmowa.nieodebrane);
        Rozmowa.telefon(1, "501 200 300"); Rozmowa.telefon(0, ""); cicho(1000); assertNotNull(Rozmowa.nieodebrane); assertEquals("501 200 300", Rozmowa.nieodebrane.numer);
        assertNull("X5 nie na ekranie – bez paska", RozmowaEkran.widok);
        // sam Android, bez Bluetooth
        Rozmowa.odNowa(); Rozmowa.telefon(2, "600100200"); assertEquals(Rozmowa.TRWA, Rozmowa.stan); Rozmowa.telefon(0, ""); cicho(1000); assertEquals(Rozmowa.BRAK, Rozmowa.stan);
    }

    @Test public void drugaRozmowa() throws Exception {
        final List<Integer> kody = java.util.Collections.synchronizedList(new ArrayList<>());
        Hfp.testUsluga = new android.os.Binder() { @Override public String getInterfaceDescriptor() { return "android.bluetooth.IBluetoothHeadsetClient"; } @Override protected boolean onTransact(int kod, Parcel d, Parcel r, int f) { kody.add(kod); r.writeNoException(); r.writeInt(1); return true; } };
        linia(1, Rozmowa.L_PRZYCHODZI, "600100200", false); Rozmowa.telefon(1, "600100200"); linia(1, Rozmowa.L_TRWA, "600100200", false); Rozmowa.telefon(2, ""); long od = Rozmowa.od;
        linia(2, Rozmowa.L_DRUGA, "501200300", false); Rozmowa.telefon(1, "501200300"); assertTrue(Rozmowa.druga); ma("Dzwoni druga osoba"); ma("501 200 300"); ma("Tamta rozmowa poczeka");
        stuk("Odrzuć"); cicho(300); assertEquals("pierwsza trwa dalej, Android jeszcze mówi „dzwoni”", Rozmowa.TRWA, Rozmowa.stan); ma("600 100 200"); assertEquals("czas leci dalej", od, Rozmowa.od);
        linia(2, Rozmowa.L_KONIEC, "", false); Rozmowa.telefon(2, "");
        linia(3, Rozmowa.L_DRUGA, "501200300", false); linia(1, Rozmowa.L_CZEKA, "600100200", false); linia(3, Rozmowa.L_TRWA, "501200300", false); ma("501 200 300"); ma("Czeka: 600 100 200");
        linia(3, Rozmowa.L_KONIEC, "", false); linia(1, Rozmowa.L_TRWA, "600100200", false); ma("600 100 200"); assertNull(Rozmowa.czekajaca);
        Rozmowa.telefon(0, ""); cicho(1000); assertEquals(Rozmowa.BRAK, Rozmowa.stan);
    }

    @Test public void przyciski() throws Exception {
        // mikrofon wyciszony przed rozmową (np. po awarii) – rozmowa zaczyna się z głosem
        dz.mik = true; Rozmowa.telefon(2, "600100200"); cicho(600); assertFalse(dz.mik);
        stuk("Wycisz mnie"); cicho(300); assertTrue(dz.mik); ma("Włącz mikrofon"); assertTrue(Motyw.prefs(c).getBoolean(Rozmowa.P_WYCISZ, false));
        stuk("Klawiatura"); stuk("1"); stuk("#"); ma("1#"); stuk("Schowaj cyfry"); ma("Głośność rozmowy");
        stuk("Zwiń rozmowę do paska"); assertTrue(Rozmowa.pasek); ma("Włącz mikrofon"); stuk("Pokaż całą rozmowę"); assertFalse(Rozmowa.pasek);
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService("audio"); Rozmowa.ustawGlos(3); cicho(200); assertEquals(3, am.getStreamVolume(0));
        Rozmowa.telefon(0, ""); cicho(1200); assertFalse("po rozmowie mikrofon wraca", dz.mik); assertFalse(Motyw.prefs(c).getBoolean(Rozmowa.P_WYCISZ, true));
        // radio nie odbiera ani nie rozłącza → X5 schodzi, zostaje ekran radia
        Rozmowa.telefon(1, "600100200"); stuk("Odbierz"); ma("Odbieram…");
        for (int i = 0; i < 80 && !Rozmowa.pomin; i++) cicho(100); assertTrue(Rozmowa.pomin); assertNull(RozmowaEkran.widok);
        Rozmowa.telefon(0, ""); cicho(1000); Rozmowa.telefon(1, "600100200"); assertNotNull("następne połączenie znów w X5", RozmowaEkran.widok);
        // CarPlay ma własny ekran
        Rozmowa.odNowa(); Klawisze.naEkranie = "com.imotor.phoneconnect"; Rozmowa.telefon(1, "600100200"); assertNull(RozmowaEkran.widok);
        // wyłączone w Ustawieniach
        Rozmowa.odNowa(); Klawisze.naEkranie = ""; Motyw.prefs(c).edit().putBoolean(Rozmowa.P_WL, false).commit(); Rozmowa.telefon(1, "600100200"); assertNull(RozmowaEkran.widok); Motyw.prefs(c).edit().remove(Rozmowa.P_WL).commit();
    }

    @Test public void klawiszeIPolaczenieZBluetooth() throws Exception {
        // numery poleceń z prawdziwego pliku dex
        java.util.Map<String, Integer> w = new java.util.HashMap<>(); java.io.InputStream in = getClass().getResourceAsStream("/hfp-test.dex");
        Hfp.kody(Dex.czytaj(Badanie.wszystko(in, 0), 0), w); assertEquals(Integer.valueOf(19), w.get("sendDTMF")); assertEquals(Integer.valueOf(14), w.get("rejectCall"));
        android.bluetooth.BluetoothDevice d = android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice("00:11:22:33:44:55");
        final List<String> szlo = new ArrayList<>();
        Hfp.testUsluga = new android.os.Binder() { @Override public String getInterfaceDescriptor() { return "android.bluetooth.IBluetoothHeadsetClient"; }
            @Override protected boolean onTransact(int kod, Parcel p, Parcel r, int f) { p.enforceInterface("android.bluetooth.IBluetoothHeadsetClient"); assertEquals(1, p.readInt()); String a = android.bluetooth.BluetoothDevice.CREATOR.createFromParcel(p).getAddress(); szlo.add(kod + " " + a + " " + (char) p.readByte()); r.writeNoException(); r.writeInt(1); return true; } };
        assertNull(Hfp.klawisz(c, d, '#')); assertEquals("19 00:11:22:33:44:55 #", szlo.get(0));
        Motyw.prefs(c).edit().putInt("hfp_kod_sendDTMF", -1).commit(); assertNotNull(Hfp.klawisz(c, d, '1')); assertEquals("bez znanego numeru nic nie wysyła", 1, szlo.size());
        // prawdziwa klasa Androida 11 z komunikatu
        Class<?> k = Class.forName("android.bluetooth.BluetoothHeadsetClientCall");
        Object x = k.getConstructor(android.bluetooth.BluetoothDevice.class, int.class, int.class, String.class, boolean.class, boolean.class, boolean.class).newInstance(d, 3, 2, "600100200", false, true, false);
        Rozmowa.Linia l = Hfp.linia((android.os.Parcelable) x); assertEquals(3, l.id); assertEquals(2, l.stan); assertEquals("600100200", l.numer); assertTrue(l.wychodzace);
        c.sendBroadcast(new Intent("android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED").putExtra("android.bluetooth.headsetclient.extra.CALL", (android.os.Parcelable) x)); cicho(100);
        assertEquals(Rozmowa.WYBIERA, Rozmowa.stan); ma("600 100 200");
    }

    @Test public void spotkanieZKalendarza() {
        List<Dane.Wpis> pl = new ArrayList<>(); long t = System.currentTimeMillis();
        Dane.Wpis a = KalendarzTest.wpis(KalendarzTest.dzien(1, 14, 0), KalendarzTest.dzien(1, 15, 0), "Oglądanie mieszkania", "ul. Lipowa 12, Lublin", 0); a.telefon = "600-100-200";
        Dane.Wpis b = KalendarzTest.wpis(KalendarzTest.dzien(4, 9, 0), KalendarzTest.dzien(4, 10, 0), "Podpisanie", "", 0); b.telefon = "+48 600100200";
        pl.add(b); pl.add(a); Kilometrowka.plan = pl;
        Rozmowa.Osoba o = new Rozmowa.Osoba(); o.numer = "+48600100200"; Rozmowa.spotkanie(o); assertEquals("Spotkanie jutro o 14:00", o.spotkanie); assertEquals("Oglądanie mieszkania, ul. Lipowa 12, Lublin", o.opis);
        o = new Rozmowa.Osoba(); o.numer = "112"; Rozmowa.spotkanie(o); assertEquals("", o.spotkanie); Kilometrowka.plan = null;
    }

    @Test public void pasekGlosnosci() throws Exception {
        Klawisze k = Robolectric.setupService(Klawisze.class); Klawisze.ja = k; PasekGlosnosci.start(k); cicho(300);
        assertEquals(7, PasekGlosnosci.glosnosc); assertEquals(30, PasekGlosnosci.max); assertNotNull(dz.sluchacz); assertFalse(PasekGlosnosci.widac());
        dz.powiedz(1, 8); assertTrue("od razu", PasekGlosnosci.widac()); cicho(3000); assertTrue(PasekGlosnosci.widac()); cicho(1500); assertFalse(PasekGlosnosci.widac());
        dz.powiedz(1, 8); assertFalse("bez zmiany nic", PasekGlosnosci.widac());
        Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", 0); dz.powiedz(1, 0); assertFalse("X5 sam ściszył", PasekGlosnosci.widac());
        Thread.sleep(1600); dz.powiedz(2, 1); assertTrue(PasekGlosnosci.widac()); cicho(4000);
        // w rozmowie zwiniętej do paska: głośność rozmowy; na całym ekranie wystarczy suwak
        Rozmowa.telefon(2, "600100200"); cicho(100); int p = PasekGlosnosci.pokazan; Rozmowa.glosnosc(k, 0, 9); assertEquals(p, PasekGlosnosci.pokazan); assertTrue(napisy().contains("9"));
        Rozmowa.zwin(true); Rozmowa.glosnosc(k, 0, 10); assertEquals(p + 1, PasekGlosnosci.pokazan);
    }

    // ================================================================== zrzuty
    private static void zrob(Glowna a, String n, boolean pasek) throws Exception {
        View v = RozmowaEkran.widok; assertNotNull(n, v); if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        v.setTranslationZ(900); Ui.w(a.ekran, (View) v, 0, pasek ? RozmowaEkran.paskaY(a.m) : 0, 1280, pasek ? 720 - RozmowaEkran.paskaY(a.m) : 720); ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS);
        EkranyTest.zapisz(a, n);
        // kontrola samych napisów okna: nic nie nachodzi i nie wystaje
        List<TextView> l = new ArrayList<>(); SkrajneTest.zbierz(v, l);
        for (int i = 0; i < l.size(); i++) for (int j = i + 1; j < l.size(); j++) { android.graphics.Rect r = new android.graphics.Rect(SkrajneTest.tekstNaEkranie(l.get(i))), q = SkrajneTest.tekstNaEkranie(l.get(j)); if (r.intersect(q) && r.width() > 3 && r.height() > 8) fail(n + ": „" + l.get(i).getText() + "” nachodzi na „" + l.get(j).getText() + "”"); }
        for (TextView t : l) { View k = SkrajneTest.karta(t); if (k == null || k == t || SkrajneTest.tekstNaEkranie(t).left > 100_000) continue; int[] xy = new int[2]; k.getLocationInWindow(xy); android.graphics.Rect q = new android.graphics.Rect(xy[0] - 2, xy[1] - 2, xy[0] + k.getWidth() + 2, xy[1] + k.getHeight() + 2); assertTrue(n + ": wystaje „" + t.getText() + "”", q.contains(SkrajneTest.tekstNaEkranie(t))); assertTrue(n + ": za małe „" + t.getText() + "”", t.getTextSize() > 16); }
        a.ekran.removeView(v);
    }
    private static void osoba(String n, String typ, String sp, String op) { Rozmowa.osoba.nazwa = n; Rozmowa.osoba.typ = typ; Rozmowa.osoba.spotkanie = sp; Rozmowa.osoba.opis = op; Rozmowa.odswiez(); }

    @Test public void ekrany123() throws Exception {
        ActivityController<Glowna> ac = Robolectric.buildActivity(Glowna.class).create(); Glowna a = StyleEkranowTest.przygotuj(ac, true);
        android.content.SharedPreferences p = a.getSharedPreferences("x5", 0);
        File wf = new File("/tmp/x5-nowe.txt"); String[] style = StartNowy.STYLE, tryby = { "ciemny", "jasny" };
        if (wf.exists()) { String[] ln = new String(java.nio.file.Files.readAllBytes(wf.toPath()), "UTF-8").split("\n"); if (ln.length > 0 && !ln[0].trim().isEmpty()) style = ln[0].trim().split(","); if (ln.length > 1 && !ln[1].trim().isEmpty()) tryby = ln[1].trim().split(","); }
        String sp = "Spotkanie dziś o 14:00", op = "Oglądanie mieszkania, ul. Lipowa 12, Lublin";
        for (String tr : tryby) for (String s : style) {
            String pf = "n123-" + s + "-" + tr + "-"; Rozmowa.odNowa(); a.nawi.prowadzi = false;
            p.edit().putString("tryb", tr).putString("styl_startu", s).commit(); wywolaj(a, "pokaz", "start");
            linia(1, Rozmowa.L_PRZYCHODZI, "600100200", false); Rozmowa.telefon(1, "600100200"); assertFalse(Rozmowa.pasek); osoba("Anna Nowak", "komórka", sp, op); zrob(a, pf + "1-dzwoni", false);
            osoba("Aleksandra Wiśniewska-Kowalczyk z Biura Nieruchomości", "praca", "Spotkanie poniedziałek, 28 grudnia o 14:00", "Oglądanie mieszkania trzypokojowego z balkonem na Kazimierzu, ul. Księcia Józefa Poniatowskiego 128/14, Kraków"); zrob(a, pf + "1-dlugie", false);
            osoba("", "", "", ""); zrob(a, pf + "1-nieznany", false);
            Rozmowa.telefon(2, ""); linia(1, Rozmowa.L_TRWA, "600100200", false); Rozmowa.zegar += 167_000; Rozmowa.glos = 10; Rozmowa.glosMax = 15; RozmowaEkran.suwak(); osoba("Anna Nowak", "komórka", sp, op); zrob(a, pf + "2-rozmowa", false);
            Rozmowa.klawiatura = true; Rozmowa.wybrane = "12#"; Rozmowa.odswiez(); zrob(a, pf + "3-klawiatura", false); Rozmowa.klawiatura = false;
            Rozmowa.dzwiek = 0; Rozmowa.wyciszony = true; Rozmowa.zegar += 3_600_000; Rozmowa.odswiez(); zrob(a, pf + "4-iphone", false); Rozmowa.wyciszony = false;
            // prowadzenie: pasek
            Rozmowa.odNowa(); SkrajneTest.prowadzenie(a.nawi); wywolaj(a, "pokaz", "start");
            linia(1, Rozmowa.L_PRZYCHODZI, "600100200", false); assertTrue("przy prowadzeniu pasek", Rozmowa.pasek); osoba("Anna Nowak", "komórka", sp, op); zrob(a, pf + "5-pasek", true);
            Rozmowa.telefon(2, ""); linia(1, Rozmowa.L_TRWA, "600100200", false); Rozmowa.zegar += 59_000; osoba("Anna Nowak", "komórka", sp, op); zrob(a, pf + "6-pasek-rozmowa", true);
            // pasek głośności nad Startem
            a.nawi.prowadzi = false; Rozmowa.odNowa(); wywolaj(a, "pokaz", "start");
            android.widget.LinearLayout w = PasekGlosnosci.widok(a, a.m); PasekGlosnosci.ustaw(R.drawable.ic_glos, "Głośność", 12, 30); w.setTranslationZ(900); Ui.w(a.ekran, w, 261, 94, 758, 114); ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS); EkranyTest.zapisz(a, pf + "8-glosnosc"); a.ekran.removeView(w);
            // nieodebrane
            Rozmowa.telefon(1, "600100200"); osoba("Anna Nowak", "komórka", "", ""); Rozmowa.telefon(0, ""); cicho(1000); assertNotNull(RozmowaEkran.widok); Rozmowa.nieodebraneKiedy -= 125_000; Rozmowa.odswiez(); ma("Nieodebrane, 2 min temu"); ma("Oddzwoń"); zrob(a, pf + "7-nieodebrane", true);
            stuk("Zamknij"); assertNull(RozmowaEkran.widok);
        }
        p.edit().putString("styl_startu", "klasyczny").putString("tryb", "auto").commit(); a.nawi.prowadzi = false;
        ac.pause().stop().destroy(); assertNull(Glowna.ja);
    }
}
