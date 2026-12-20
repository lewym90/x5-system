package pl.lewym90.x5;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** 1.11.1: test możliwości radia – stan, rozpoznanie zaśnięcia i startu radia, czynności w aucie, ukrywanie danych. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class MozliwosciTest {

    @Test public void startPoZgaszeniu() {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(Mozliwosci.trwa(c));
        Mozliwosci.zacznij(c);
        assertTrue(Mozliwosci.trwa(c));
        assertEquals(TestWAucie.M_AUTO, Mozliwosci.krok(c));
        assertTrue(Jazda.potrzebna(c));

        // przed „Gaszę auto” sygnały niczego nie budzą
        Mozliwosci.sygnal(c, Intent.ACTION_SCREEN_ON);
        assertEquals(0, Mozliwosci.wstalo(c));

        Mozliwosci.gasze(c, false);
        assertEquals(0, Mozliwosci.wstalo(c));
        // samo włączenie ekranu bez wcześniejszego zgaszenia to nie start radia
        Mozliwosci.sygnal(c, Intent.ACTION_SCREEN_ON);
        assertEquals(0, Mozliwosci.wstalo(c));
        Mozliwosci.sygnal(c, Intent.ACTION_SCREEN_OFF);
        assertEquals(0, Mozliwosci.wstalo(c));
        Mozliwosci.sygnal(c, "imotor.intent.action.WAKEUP_START");
        assertTrue(Mozliwosci.wstalo(c) > 0);
        Mozliwosci.sygnal(c, Intent.ACTION_SCREEN_ON);

        SharedPreferences p = Motyw.prefs(c);
        assertTrue(p.getString(Mozliwosci.P_WAKE_JAK, "").contains("WAKEUP_START"));
        String syg = p.getString(Mozliwosci.P_SYGNALY, "");
        assertTrue(syg, syg.startsWith("WAKEUP_START (imotor)"));
        assertTrue(syg, syg.contains("SCREEN_ON"));

        Mozliwosci.okno(c, "com.android.launcher3", "com.android.launcher3.Launcher");
        assertTrue(p.getString(Mozliwosci.P_PIERWSZE, "").startsWith("com.android.launcher3"));
        Mozliwosci.x5Widoczny(c);
        assertTrue(p.getLong(Mozliwosci.P_POKAZ, 0) > 0);
        assertTrue(p.getString(Mozliwosci.P_POKAZ_JAK, ""), p.getString(Mozliwosci.P_POKAZ_JAK, "").contains("launcher3"));

        List<String[]> w = Mozliwosci.wynikBudzenia(c);
        StringBuilder s = new StringBuilder();
        for (String[] x : w) s.append(x[0]).append(": ").append(x[1]).append('\n');
        System.out.println(s);
        assertTrue(s.toString(), s.toString().contains("Okna po starcie: launcher3"));
        assertTrue(s.toString(), s.toString().contains("X5 na ekranie: po"));

        String d = Mozliwosci.dziennik(c);
        assertTrue(d, d.contains("★ RADIO WSTAŁO"));
        assertTrue(d, d.contains("★ X5 NA EKRANIE"));

        Mozliwosci.koniec(c);
        assertFalse(Mozliwosci.trwa(c));
        assertTrue(Mozliwosci.dziennik(c).contains("KONIEC TESTU"));
    }

    @Test public void juzOdpalilemIStaryTest() {
        Context c = RuntimeEnvironment.getApplication();
        Mozliwosci.zacznij(c);
        Mozliwosci.gasze(c, true);
        Mozliwosci.juzOdpalilem(c);
        assertTrue(Mozliwosci.wstalo(c) > 0);
        assertEquals("Radio", Mozliwosci.wynikBudzenia(c).get(0)[0]);
        assertTrue(Mozliwosci.wynikBudzenia(c).get(0)[1].startsWith("nie zasnęło"));
        // niedokończony test sprzed kilku godzin – już nie wraca
        Motyw.prefs(c).edit().putLong(Mozliwosci.P_OD, System.currentTimeMillis() - 4 * 3600_000L).commit();
        assertFalse(Mozliwosci.trwa(c));
        Mozliwosci.koniec(c);
    }

    @Test public void czynnoscWAucie() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Mozliwosci.zacznij(c);
        Mozliwosci.akcjaStart(c, "Wsteczny wrzucony");
        Thread.sleep(5);
        Mozliwosci.zdarzenie(c, "KOMUNIKAT: imotor.intent.action.FROM_BACK  {stan=1; }");
        Mozliwosci.zdarzenie(c, "NA EKRANIE: " + c.getPackageName() + " / pl.lewym90.x5.Glowna");
        Mozliwosci.zdarzenie(c, "USTAWIENIE: screen_brightness = 64  [system]");
        Mozliwosci.okno(c, "com.imotor.backcar", "com.imotor.backcar.MainActivity");
        AtomicReference<String> k = new AtomicReference<>();
        AtomicReference<List<String>> all = new AtomicReference<>();
        Mozliwosci.akcjaKoniec(c, "Wsteczny wrzucony", (krotko, wszystko) -> { k.set(krotko); all.set(wszystko); });
        for (int i = 0; i < 100 && k.get() == null; i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS); }
        assertNotNull(k.get());
        System.out.println(k.get() + " / " + all.get());
        assertTrue(k.get(), k.get().startsWith("komunikat FROM_BACK (imotor), ustawienie screen_brightness = 64"));
        assertTrue(k.get(), k.get().endsWith("(+1)"));
        assertEquals(3, all.get().size());   // własne okno X5 się nie liczy
        Mozliwosci.koniec(c);
    }

    @Test public void ukrywanieINazwy() {
        assertEquals("(ukryte)", Mozliwosci.wartosc("android.bluetooth.device.extra.NAME", "AA:BB:CC:DD:EE:FF"));
        assertEquals("(ukryte)", Mozliwosci.wartosc("bluetooth_address", "x"));
        assertEquals("(ukryte)", Mozliwosci.wartosc("android_id", "1234"));
        assertEquals("64", Mozliwosci.wartosc("screen_brightness", "64"));
        assertEquals("(Bundle)", Mozliwosci.wartosc("cos", new android.os.Bundle()));
        assertEquals("WAKEUP_FINISHED (imotor)", Mozliwosci.krotko("imotor.intent.action.WAKEUP_FINISHED"));
        assertEquals("ACC_ON (qf)", Mozliwosci.krotko("com.qf.action.ACC_ON"));
        assertEquals("SCREEN_ON", Mozliwosci.krotko(Intent.ACTION_SCREEN_ON));
        assertEquals("sygnał ACC_ON (qf)", Mozliwosci.naEkran("SYGNAŁ: com.qf.action.ACC_ON"));
        assertEquals("otworzyło się com.imotor.backcar", Mozliwosci.naEkran("NA EKRANIE: com.imotor.backcar / x.Y"));
        assertEquals("właściwość sys.imotor.ill", Mozliwosci.naEkran("właściwość sys.imotor.ill: 0 → 1"));
        assertEquals("1,5 s", Mozliwosci.sek(1500));
        assertEquals("3 min 12 s", Mozliwosci.sek(192_000));
    }
}
