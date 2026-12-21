package pl.lewym90.x5;

import android.os.IBinder;
import android.os.Parcel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.*;

/** 1.13: czytnik kodu (Dex) na prawdziwym pliku dex z usługą w stylu radia, ocena napisów, różnice migawek, odczyt odpowiedzi. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class BadanieTest {

    private static byte[] plik(String nazwa) throws Exception {
        try (InputStream in = BadanieTest.class.getResourceAsStream(nazwa)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    @Test public void czytaUsluge() throws Exception {
        byte[] d = plik("/aidl-test.dex");
        Dex x = Dex.czytaj(d, 0);
        assertNotNull(x);
        // dex osadzony dalej w pliku (jak w .vdex)
        byte[] z = new byte[d.length + 64];
        System.arraycopy(d, 0, z, 64, d.length);
        assertNotNull(Dex.czytaj(z, 64));
        assertNull(Dex.czytaj(z, 0));

        List<Dex.Aidl> a = x.aidl();
        Dex.Aidl radio = null, cb = null;
        for (Dex.Aidl i : a) { if (i.deskryptor.equals("com.imotor.radio.IRadio")) radio = i; if (i.deskryptor.equals("com.imotor.radio.IRadioCallback")) cb = i; }
        assertNotNull("interfejs radia", radio);
        assertNotNull("interfejs słuchacza", cb);
        assertEquals("Lcom/imotor/radio/IRadio;", radio.klasa);
        assertEquals(7, radio.metody.size());
        Dex.Metoda f = radio.metoda(1);
        assertEquals("getCurrentFreq", f.nazwa);
        assertEquals("I", f.zwraca);
        assertEquals(0, f.parametry.length);
        assertTrue(Badanie.pytanie(f));
        assertEquals("getRdsPs", radio.metoda(2).nazwa);
        assertEquals("Ljava/lang/String;", radio.metoda(2).zwraca);
        assertTrue(Badanie.pytanie(radio.metoda(3)));                     // isStereo
        assertFalse("setFreq to polecenie, nie pytanie", Badanie.pytanie(radio.metoda(4)));
        assertFalse("getPresetList ma parametr", Badanie.pytanie(radio.metoda(7)));
        assertEquals("Lcom/imotor/radio/IRadioCallback;", radio.metoda(5).parametry[0]);
        assertEquals("getPresetList(int) → int[]  [7]", radio.metoda(7).podpis());
        assertEquals("onFreqChanged", cb.metoda(1).nazwa);

        // napisy z kodu: komunikat, klucz ustawienia, adres, plik urządzenia
        List<String> oc = new ArrayList<>();
        for (int i = 0; i < x.ileNapisow(); i++) { String o = Badanie.ocenNapis(x.napis(i)); if (o != null) oc.add(o); }
        assertTrue(oc.toString(), oc.contains("[komunikat] com.imotor.radio.ACTION_FREQ_CHANGED"));
        assertTrue(oc.toString(), oc.contains("[klucz] radio_last_freq"));
        assertTrue(oc.toString(), oc.contains("[adres] content://isettings/radio/last_freq"));
        assertTrue(oc.toString(), oc.contains("[plik] /dev/mcu"));
        assertFalse(oc.toString(), oc.contains("[komunikat] android.intent.action.MAIN"));
    }

    @Test public void duzyPlikBezBledow() throws Exception {
        java.io.File apk = new java.io.File("build/outputs/apk/release/system-release.apk");
        if (!apk.exists()) return;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
            java.util.zip.ZipEntry e = z.getEntry("classes.dex");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (InputStream in = z.getInputStream(e)) { byte[] b = new byte[1 << 16]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); }
            Dex x = Dex.czytaj(o.toByteArray(), 0);
            assertNotNull(x);
            assertTrue(x.ileNapisow() > 1000);
            assertTrue(x.klasy().size() > 50);
            x.aidl();
            for (int i = 0; i < x.ileNapisow(); i++) Badanie.ocenNapis(x.napis(i));
        }
    }

    @Test public void rozniceIOdczyt() {
        Map<String, String> a = new TreeMap<>(), b = new TreeMap<>();
        a.put("fmam/RadioService.getCurrentFreq", "8940"); b.put("fmam/RadioService.getCurrentFreq", "10120");
        a.put("sesja/com.imotor.fmam/stan", "3 akcje 0x237 poz 100"); b.put("sesja/com.imotor.fmam/stan", "3 akcje 0x237 poz 5100");
        b.put("ust/system/radio_last_freq", "10120");
        List<String> r = Badanie.roznice(a, b);
        assertEquals(r.toString(), 2, r.size());
        assertTrue(r.contains("fmam/RadioService.getCurrentFreq: 8940 → 10120"));
        assertTrue(r.contains("ust/system/radio_last_freq: – → 10120"));

        Parcel p = Parcel.obtain();
        p.writeInt(8940); p.writeString("RMF FM"); p.writeIntArray(new int[] { 1, 2 });
        p.setDataPosition(0);
        assertEquals("8940", Badanie.odczyt(p, "I"));
        assertEquals("RMF FM", Badanie.odczyt(p, "Ljava/lang/String;"));
        assertEquals("[1, 2]", Badanie.odczyt(p, "[I"));
        p.recycle();
        assertEquals("(MAC) / (VIN)", Badanie.bezpieczny("00:11:22:33:44:55 / WBAFA51060LT12345"));
        assertTrue(Badanie.producenta("com.imotor.fmam"));
        assertFalse(Badanie.producenta("com.spotify.music"));
        IBinder nic = null;
        assertNull(Badanie.deskryptor(nic));
    }

    @Test public void raportNaKoniec() throws Exception {
        org.robolectric.android.controller.ActivityController<Glowna> c = org.robolectric.Robolectric.buildActivity(Glowna.class).create();
        Glowna a = StyleEkranowTest.przygotuj(c, false);
        a.startTestu(TestWAucie.B_START);
        Object t = a.test;
        EkranyTest.ustaw(t, "bAutoStart", true);
        Badanie.start(a);
        EkranyTest.ustaw(t, "krok", TestWAucie.B_POJAZD);
        EkranyTest.wywolaj(t, "dalej", TestWAucie.B_KONIEC);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS);
        String r = (String) EkranyTest.pole(EkranyTest.pole(a, "serwer"), "raport");
        assertTrue(r.contains("CO ZROBIMY SAMI – BADANIE RADIA"));
        assertTrue(r.contains("X5 JAKO EKRAN GŁÓWNY"));
        assertTrue(r.contains("PO ODPALENIU I SEN RADIA"));
        assertTrue(a.getSharedPreferences("x5", 0).getLong(Badanie.P_ZROBIONE, 0) > 0);
        assertFalse(Badanie.trwa);
        a.koniecTestu("diagnostyka");
        c.pause().stop().destroy();
    }
}
