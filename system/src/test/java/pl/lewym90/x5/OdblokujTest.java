package pl.lewym90.x5;

import static org.junit.Assert.*;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.security.cert.X509Certificate;
import java.util.Arrays;

import io.github.muntashirakon.adb.UdawaneRadio;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class OdblokujTest {
    private UdawaneRadio radio(Application a) throws Exception { Odblokuj.Klucz k = Odblokuj.klucz(a); return new UdawaneRadio(k.prywatny, (X509Certificate) k.cert); }

    @Test public void certyfikatKlucza() throws Exception {
        Application a = RuntimeEnvironment.getApplication();
        Odblokuj.Klucz k = Odblokuj.klucz(a), drugi = Odblokuj.klucz(a);
        ((X509Certificate) k.cert).checkValidity();
        k.cert.verify(k.cert.getPublicKey());
        assertEquals("klucz zostaje ten sam", k.cert, drugi.cert);
    }

    @Test public void parowanieIPolecenie() throws Exception {
        Application a = RuntimeEnvironment.getApplication();
        Odblokuj.Klucz k = Odblokuj.klucz(a);
        UdawaneRadio r = radio(a);
        Thread t = r.paruj("482913");
        Odblokuj.paruj("127.0.0.1", r.s.getLocalPort(), "482913", k);
        t.join(5000);
        assertNull(r.blad); assertTrue(r.sparowane);
        assertTrue(r.gosc, r.gosc.endsWith("X5System"));

        r = radio(a);
        t = r.paruj("482913");
        try { Odblokuj.paruj("127.0.0.1", r.s.getLocalPort(), "111111", k); fail("zły kod przeszedł"); } catch (Exception ok) { }
        t.join(5000);
        assertFalse(r.sparowane);

        r = radio(a);
        t = r.polaczenie("KONIEC\n", () -> { });
        assertEquals("", Odblokuj.polecenie("127.0.0.1", r.s.getLocalPort(), k, "pm grant pl.lewym90.x5system " + Odblokuj.ZGODA));
        t.join(5000);
        assertNull(r.blad);
        assertEquals("shell:pm grant pl.lewym90.x5system android.permission.WRITE_SECURE_SETTINGS 2>&1; echo KONIEC", r.polecenie);
    }

    /** Bardzo szybka odpowiedź (zgoda i zamknięcie strumienia jedno po drugim) to nadal sukces – 60 razy z rzędu. */
    @Test public void szybkaOdpowiedz() throws Exception {
        Application a = RuntimeEnvironment.getApplication();
        Odblokuj.Klucz k = Odblokuj.klucz(a);
        for (int i = 0; i < 60; i++) {
            UdawaneRadio r = radio(a);
            Thread t = r.polaczenie("KONIEC\n", () -> { });
            assertEquals("próba " + i, "", Odblokuj.polecenie("127.0.0.1", r.s.getLocalPort(), k, "pm grant x " + Odblokuj.ZGODA));
            t.join(5000);
        }
    }

    /** Prawdziwy program adb od Google (gdy jest na komputerze) musi się sparować z tą samą matematyką co X5. */
    @Test public void prawdziweAdb() throws Exception {
        File adb = new File("/tmp/pt/platform-tools/adb");
        org.junit.Assume.assumeTrue(adb.canExecute());
        UdawaneRadio r = radio(RuntimeEnvironment.getApplication());
        Thread t = r.paruj("730164");
        ProcessBuilder b = new ProcessBuilder(adb.getPath(), "pair", "127.0.0.1:" + r.s.getLocalPort(), "730164");
        b.environment().put("HOME", "/tmp"); b.environment().put("ANDROID_ADB_SERVER_PORT", "5939");
        b.redirectErrorStream(true); b.redirectOutput(new File("/tmp/adb-pair.txt"));
        b.start().waitFor(25, java.util.concurrent.TimeUnit.SECONDS);
        t.join(5000);
        String w = new String(java.nio.file.Files.readAllBytes(new File("/tmp/adb-pair.txt").toPath()));
        System.out.println("ADB: " + w);
        assertNull(r.blad + " / " + w, r.blad);
        assertTrue(w, r.sparowane && w.contains("Successfully paired"));
    }

    @Test public void kodZEkranu() {
        Odblokuj.Okno o = Odblokuj.zNapisow(Arrays.asList("Sparuj z urządzeniem", "Kod parowania Wi-Fi", "482913", "Adres IP i port", "172.20.10.3:41237", "Anuluj"));
        assertEquals("482913", o.kod); assertEquals(41237, o.port);
        o = Odblokuj.zNapisow(Arrays.asList("482 913", "192.168.1.7:37099"));
        assertEquals("482913", o.kod); assertEquals(37099, o.port);
        o = Odblokuj.zNapisow(Arrays.asList("Debugowanie bezprzewodowe", "Nazwa urządzenia", "PX30", "Adres IP i port", "172.20.10.3:38555"));
        assertNull(o.kod); assertEquals(0, o.port); assertEquals(38555, o.portGlowny);
        assertNull(Odblokuj.zNapisow(Arrays.asList("Numer kompilacji", "PX30-userdebug 11 1234567", "20261222")).kod);
    }

    @Test public void szukaniePortow() throws Exception {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
            int p = s.getLocalPort();
            assertTrue(Odblokuj.otwarte("127.0.0.1", p - 5, p + 5).contains(p));
        }
    }

    /** Całość: udawane radio paruje, dostaje „pm grant”, X5 widzi zgodę i wyłącza debugowanie. */
    @Test public void caleOdblokowanie() throws Exception {
        Application a = RuntimeEnvironment.getApplication();
        android.provider.Settings.Global.putInt(a.getContentResolver(), "adb_wifi_enabled", 1);
        android.provider.Settings.Global.putInt(a.getContentResolver(), android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        Shadows.shadowOf(a).denyPermissions(Odblokuj.ZGODA);
        assertFalse(Odblokuj.jest(a));
        Odblokuj.zacznij(a);
        android.provider.Settings.Global.putInt(a.getContentResolver(), android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
        UdawaneRadio r = radio(a), l = radio(a);
        java.lang.reflect.Field f = Odblokuj.class.getDeclaredField("portLaczenia"); f.setAccessible(true); f.set(null, l.s.getLocalPort());
        r.paruj("482913"); l.polaczenie("KONIEC\n", () -> Shadows.shadowOf(a).grantPermissions(Odblokuj.ZGODA));
        assertNull(Odblokuj.wykonaj(a, "482913", r.s.getLocalPort()));
        assertTrue(Odblokuj.jest(a));
        assertFalse("debugowanie wyłączone", Odblokuj.debugowanie(a));
        assertFalse("opcje programisty jak przedtem", Odblokuj.programista(a));
        Odblokuj.przerwij();
    }
}
