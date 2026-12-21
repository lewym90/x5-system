package pl.lewym90.x5;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** 1.12.1: X5 jako ekran główny radia – Dom (domek → X5), powrót nad ekran radia, bezpiecznik po awariach. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class EkranGlownyTest {

    private static Intent nastepnyX5(ShadowApplication sa) {
        Intent i;
        while ((i = sa.getNextStartedActivity()) != null)
            if (i.getComponent() != null && i.getComponent().getClassName().equals(Glowna.class.getName())) return i;
        return null;
    }

    private static void wyczysc(ShadowApplication sa) { while (sa.getNextStartedActivity() != null) { } }

    @Test public void wlaczPrzywrocIDomek() throws Exception {
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create();
        Glowna g = StyleEkranowTest.przygotuj(c, false);
        PackageManager pm = g.getPackageManager();
        ComponentName dom = EkranGlowny.skladnikDomu(g);
        assertFalse("domyślnie wyłączone", EkranGlowny.wlaczone(g));
        assertNotEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(dom));

        EkranGlowny.wlacz(g);
        assertTrue(EkranGlowny.wlaczone(g));
        assertTrue("Dom włączony", EkranGlowny.domWlaczony(g));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);   // po 0,7 s okno zgody Androida (albo ustawienia)

        // domek: Dom przekazuje do X5 i znika
        ShadowApplication sa = Shadows.shadowOf(RuntimeEnvironment.getApplication());
        wyczysc(sa);
        ActivityController<Dom> d = Robolectric.buildActivity(Dom.class, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)).create();
        assertTrue("Dom znika", d.get().isFinishing());
        Intent x5 = Shadows.shadowOf(d.get()).getNextStartedActivity();
        assertNotNull(x5);
        assertEquals(Glowna.class.getName(), x5.getComponent().getClassName());
        assertEquals(EkranGlowny.AKCJA_DOM, x5.getAction());

        // domek z innego ekranu X5 → Start
        g.pokaz("muzyka");
        g.onNewIntent(new Intent(g, Glowna.class).setAction(EkranGlowny.AKCJA_DOM));
        assertEquals("start", g.biezacy);
        // ...ale nie, gdy auto przed chwilą zgaszone (radio przed snem)
        g.pokaz("muzyka");
        Motyw.prefs(g).edit().putLong(PoOdpaleniu.P_OFF, System.currentTimeMillis() - 20_000).commit();
        g.onNewIntent(new Intent(g, Glowna.class).setAction(EkranGlowny.AKCJA_DOM));
        assertEquals("muzyka", g.biezacy);
        Motyw.prefs(g).edit().remove(PoOdpaleniu.P_OFF).commit();

        // przycisk przy zegarze (od 1.14): własny panel „Otwarte aplikacje”, także bez usługi dostępności; domek i Wstecz go zamykają
        Klawisze.ja = null; Klawisze.dziala = false;
        java.lang.reflect.Method m = StatusIkony.class.getDeclaredMethod("stos");
        m.setAccessible(true);
        m.invoke(g.status);
        assertTrue(g.otwarte != null && g.otwarte.otwarty());
        g.zbuduj();
        assertTrue("panel przetrwa przebudowę ekranu", g.otwarte != null && g.otwarte.otwarty());
        g.onNewIntent(new Intent(g, Glowna.class).setAction(EkranGlowny.AKCJA_DOM));
        assertFalse(g.otwarte.otwarty());
        assertEquals("muzyka", g.biezacy);
        m.invoke(g.status);
        g.onBackPressed();
        assertFalse(g.otwarte.otwarty());
        assertTrue(OtwarteAplikacje.raport(g).contains("panel otwarty"));

        EkranGlowny.przywroc(g, "test");
        assertFalse(EkranGlowny.wlaczone(g));
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(dom));
        assertTrue(EkranGlowny.raport(g).contains("X5 JAKO EKRAN GŁÓWNY"));
        c.pause().stop().destroy();
    }

    @Test public void powrotNadEkranRadia() {
        Application a = RuntimeEnvironment.getApplication();
        ShadowApplication sa = Shadows.shadowOf(a);
        SharedPreferences p = Motyw.prefs(a);
        p.edit().putBoolean(EkranGlowny.P_WL, true).remove(PoOdpaleniu.P_OFF).commit();
        Glowna.widoczna = false;
        EkranGlowny.fabrycznyOd = 0;
        EkranGlowny.sprawdzam = false;
        wyczysc(sa);

        // radio pokazuje launcher3 → X5 wraca po ¼ s
        Klawisze.naEkranie = EkranGlowny.LAUNCHER;
        EkranGlowny.okno(a, EkranGlowny.LAUNCHER);
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertNotNull("X5 wraca nad ekran radia", nastepnyX5(sa));

        // inna aplikacja (np. Radio FM) – zostaje
        Klawisze.naEkranie = "com.imotor.fmam";
        EkranGlowny.okno(a, "com.imotor.fmam");
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertNull(nastepnyX5(sa));

        // ekran radia otwarty przez kierowcę z X5 – zostaje
        EkranGlowny.fabrycznyOd = System.currentTimeMillis();
        Klawisze.naEkranie = EkranGlowny.LAUNCHER;
        EkranGlowny.okno(a, EkranGlowny.LAUNCHER);
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertNull(nastepnyX5(sa));
        EkranGlowny.x5Widoczny(a);
        assertEquals(0, EkranGlowny.fabrycznyOd);

        // auto zgaszone przed chwilą – radio przed snem, X5 nie wraca
        p.edit().putLong(PoOdpaleniu.P_OFF, System.currentTimeMillis() - 10_000).commit();
        EkranGlowny.okno(a, EkranGlowny.LAUNCHER);
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertNull(nastepnyX5(sa));
        p.edit().remove(PoOdpaleniu.P_OFF).commit();

        // wyłączone – nic
        p.edit().putBoolean(EkranGlowny.P_WL, false).commit();
        EkranGlowny.okno(a, EkranGlowny.LAUNCHER);
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertNull(nastepnyX5(sa));
    }

    @Test public void bezpiecznikPoAwariach() {
        Application a = RuntimeEnvironment.getApplication();
        SharedPreferences p = Motyw.prefs(a);
        p.edit().putBoolean(EkranGlowny.P_WL, true).remove(EkranGlowny.P_AWARIE).commit();
        a.getPackageManager().setComponentEnabledSetting(EkranGlowny.skladnikDomu(a), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        EkranGlowny.awaria(a, new IllegalStateException("1"));
        EkranGlowny.awaria(a, new IllegalStateException("2"));
        assertTrue("2 awarie – zostaje", EkranGlowny.wlaczone(a));
        EkranGlowny.awaria(a, new IllegalStateException("3"));
        assertFalse("3 awarie w 3 min – ekran radia wraca", EkranGlowny.wlaczone(a));
        assertFalse(EkranGlowny.domWlaczony(a));
    }
}
