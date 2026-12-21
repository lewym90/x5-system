package pl.lewym90.x5;

import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** 1.12: X5 sam po odpaleniu (na sygnały radia, bez sprawdzania co chwilę) i zapis postojów (akumulator). */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class PoOdpaleniuTest {

    private static Intent txz(String status) { return new Intent(SygnalyRadia.TXZ).putExtra("action", "system.status").putExtra("status", status); }

    private static Intent nastepnyX5(ShadowApplication sa) {
        Intent i;
        while ((i = sa.getNextStartedActivity()) != null)
            if (i.getComponent() != null && i.getComponent().getClassName().equals(Glowna.class.getName())) return i;
        return null;
    }

    @Test public void zgaszenieSenStart() {
        Application a = RuntimeEnvironment.getApplication();
        ShadowApplication sa = Shadows.shadowOf(a);
        SharedPreferences p = Motyw.prefs(a);
        PoOdpaleniu.start = 0;
        Glowna.widoczna = false;
        Klawisze.naEkranie = "com.android.launcher3";
        Klawisze.naEkranieOd = System.currentTimeMillis() - 60_000;
        assertTrue("domyślnie włączone", PoOdpaleniu.wlaczone(a));

        // zgaszenie (dwa sygnały radia – jeden postój), radio ogłasza sen
        SygnalyRadia.odebrano(a, txz("car.off"));
        long off = p.getLong(PoOdpaleniu.P_OFF, 0);
        assertTrue(off > 0);
        SygnalyRadia.odebrano(a, txz("car.off"));
        assertEquals(off, p.getLong(PoOdpaleniu.P_OFF, 0));
        SygnalyRadia.odebrano(a, txz("sleep"));
        assertTrue(p.getLong(PoOdpaleniu.P_ZASNIE, 0) > 0);
        // postój dłuższy niż 5 min (cofamy chwilę zgaszenia)
        p.edit().putLong(PoOdpaleniu.P_OFF, off - 20 * 60_000L).putLong(PoOdpaleniu.P_ZASNIE, off - 20 * 60_000L + 35_000).commit();

        // zapłon → X5 na ekran
        SygnalyRadia.odebrano(a, txz("car.on"));
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        assertNotNull("X5 nie próbował się pokazać", nastepnyX5(sa));
        assertTrue("po długim postoju – Start", PoOdpaleniu.doStartu);
        String post = PoOdpaleniu.postoje(a).get(0);
        System.out.println(post);
        assertTrue(post, post.contains("postój 20 min"));
        assertTrue(post, post.contains("zasnęło po 35,0 s"));
        assertEquals(0, p.getLong(PoOdpaleniu.P_OFF, 0));
        // kolejne sygnały tego samego startu nic nie dublują
        SygnalyRadia.odebrano(a, new Intent("imotor.intent.action.WAKEUP_FINISHED"));
        assertEquals(1, PoOdpaleniu.postoje(a).size());
        // X5 się pokazał – dalsze próby nic nie otwierają
        Glowna.widoczna = true;
        PoOdpaleniu.x5Widoczny(a);
        assertTrue(PoOdpaleniu.pokazany > 0);
        while (sa.getNextStartedActivity() != null) { }
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertNull(nastepnyX5(sa));
        Glowna.widoczna = false;
        String r = PoOdpaleniu.raport(a);
        assertTrue(r, r.contains("X5 sam po odpaleniu: true"));
        assertTrue(r, r.contains("START RADIA – zapłon (sygnał radia)"));
    }

    @Test public void nieZaslaniaWyboruKierowcyIWylaczone() {
        Application a = RuntimeEnvironment.getApplication();
        ShadowApplication sa = Shadows.shadowOf(a);
        Glowna.widoczna = false;
        // po starcie kierowca sam otworzył inną aplikację – X5 jej nie przykrywa
        PoOdpaleniu.start = 0;
        PoOdpaleniu.zaplon(a, "test");
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        Klawisze.naEkranie = "com.carletter.car";
        Klawisze.naEkranieOd = System.currentTimeMillis() + 10;
        assertEquals("po starcie otworzyłeś com.carletter.car", PoOdpaleniu.przeszkoda(a));
        Klawisze.naEkranie = "com.android.launcher3";
        assertNull(PoOdpaleniu.przeszkoda(a));

        // wyłączone – po zapłonie nic się nie otwiera, ale postój dalej się zapisuje
        PoOdpaleniu.ustaw(a, false);
        while (sa.getNextStartedActivity() != null) { }
        PoOdpaleniu.start = 0;
        PoOdpaleniu.zgaszenie(a, "test");
        PoOdpaleniu.zaplon(a, "test");
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertNull(nastepnyX5(sa));
        assertFalse(PoOdpaleniu.postoje(a).isEmpty());
        PoOdpaleniu.ustaw(a, true);

        // zapłon z ustawienia radia (acc_state) też liczy się jako start
        Settings.System.putInt(a.getContentResolver(), SygnalyRadia.USTAWIENIE_ZAPLON, 1);
        assertEquals(1, SygnalyRadia.ustawienie(a, SygnalyRadia.USTAWIENIE_ZAPLON));
    }

    @Test public void alarmAkumulatora() {
        Application a = RuntimeEnvironment.getApplication();
        SharedPreferences p = Motyw.prefs(a);
        p.edit().putString(PoOdpaleniu.P_HIST, "21.12 18:02 · postój 13 godz. 0 min · zasnęło po 35,0 s · spało 12 godz. 59 min\n").commit();
        assertEquals("", PoOdpaleniu.alarm(a));
        assertTrue(PoOdpaleniu.opisSnu(a).startsWith("ostatni postój 13 godz."));
        p.edit().putString(PoOdpaleniu.P_HIST, "22.12 18:02 · postój 2 godz. 0 min · nie spało · UWAGA: czuwało 2 godz. 0 min\n").commit();
        assertTrue(PoOdpaleniu.alarm(a).contains("UWAGA"));
    }
}
