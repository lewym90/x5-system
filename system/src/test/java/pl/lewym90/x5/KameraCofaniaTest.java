package pl.lewym90.x5;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.provider.Settings;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowApplication;

import static org.junit.Assert.*;

/** 1.11.2: blokada pustego ekranu kamery cofania – zatrzymanie usługi com.imotor.backcar.RVCService. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class KameraCofaniaTest {

    private static void zainstaluj(Application a) {
        PackageInfo pi = new PackageInfo();
        pi.packageName = KameraCofania.PAKIET;
        pi.applicationInfo = new ApplicationInfo();
        pi.applicationInfo.packageName = KameraCofania.PAKIET;
        Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
    }

    @Test public void bezAplikacjiKameryNicNieRobi() {
        Application a = RuntimeEnvironment.getApplication();
        assertFalse(KameraCofania.jest(a));
        assertFalse(KameraCofania.blokada(a));
        KameraCofania.zablokuj(a, "test");
        assertNull(Shadows.shadowOf(a).getNextStoppedService());
        assertEquals("w tym radiu nie ma aplikacji kamery", KameraCofania.opis(a));
    }

    @Test public void wstecznyZatrzymujeUslugeKamery() {
        Application a = RuntimeEnvironment.getApplication();
        zainstaluj(a);
        assertTrue("domyślnie włączona – właściciel nie ma kamery", KameraCofania.blokada(a));
        assertFalse(KameraCofania.wsteczny(a));
        Settings.System.putInt(a.getContentResolver(), KameraCofania.USTAWIENIE_WSTECZNY, 1);
        assertTrue(KameraCofania.wsteczny(a));

        KameraCofania.ostatnio = 0;
        KameraCofania.zablokuj(a, "wsteczny (sygnał radia)");
        ShadowApplication sa = Shadows.shadowOf(a);
        Intent st = sa.getNextStoppedService();
        assertNotNull(st);
        assertEquals(KameraCofania.USLUGA, st.getComponent());
        String w = Motyw.prefs(a).getString(KameraCofania.P_WYNIK, "");
        assertTrue(w, w.contains("wsteczny (sygnał radia) → "));
        assertTrue(KameraCofania.opis(a), KameraCofania.opis(a).startsWith("włączona"));
        String r = KameraCofania.raport(a);
        assertTrue(r, r.contains("blokada: true"));
        assertTrue(r, r.contains("wsteczny teraz: true"));

        // wyłączenie: X5 oddaje radiu usługę i więcej jej nie zatrzymuje
        KameraCofania.ustaw(a, false);
        assertFalse(KameraCofania.blokada(a));
        Intent start = sa.getNextStartedService();
        while (start != null && !KameraCofania.USLUGA.equals(start.getComponent())) start = sa.getNextStartedService();
        assertNotNull("usługa kamery uruchomiona z powrotem", start);
        KameraCofania.ostatnio = 0;
        KameraCofania.zablokuj(a, "wsteczny (sygnał radia)");
        assertNull(sa.getNextStoppedService());
        assertTrue(KameraCofania.opis(a).startsWith("wyłączona"));
        KameraCofania.ustaw(a, true);
        assertTrue(KameraCofania.blokada(a));
    }
}
