package pl.lewym90.x5;

import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Bundle;
import android.os.Parcel;


import org.json.JSONArray;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/**
 * 1.14: „Sterowanie radiem” na udawanych usługach radia (w procesie testu) – strojenie i powrót, kolejność liczb,
 * szukanie, korektor, blokada poleceń spoza listy, słuchacz radia, ocena nagrań, przywracanie po awarii,
 * i „iPhone wygrywa”.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class SterowanieTest {

    /** Udawana usługa radia: częstotliwość w jednostkach 10 kHz, kolejność playRadio (pasmo, częstotliwość) albo odwrotna. */
    static final class Radio extends Binder {
        int freq = 9560; final boolean pasmoPierwsze; final List<String> wolania = new ArrayList<>();
        Radio(boolean pasmoPierwsze) { this.pasmoPierwsze = pasmoPierwsze; }
        @Override protected boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            d.enforceInterface(Sterowanie.RADIO);
            int w = 0;
            switch (code) {
                case 3: { int c = d.readInt(); wolania.add("radioCmd " + c); if (c == 21) freq = 10120; else if (c == 22) freq = 8930; else if (c == 23) freq += 5; else if (c == 24) freq -= 5; break; }
                case 4: w = freq; break;
                case 5: { int a = d.readInt(), b = d.readInt(); wolania.add("playRadio " + a + "," + b); int band = pasmoPierwsze ? a : b, f = pasmoPierwsze ? b : a; if (band <= 5 && f > 6000) freq = f; else w = -1; break; }
                case 14: wolania.add("stopSeek"); break;
                default: wolania.add("#" + code);
            }
            r.writeNoException(); r.writeInt(w);
            return true;
        }
    }

    /** Udawany korektor: bas, zakres, pasma, balans, loudness, głośność. */
    static final class Audio extends Binder {
        int bas = 3, vol = 12, sub = 5, lpf = 80, sop = 1, navi = 5; boolean loud = false; int[] eq = { 0, 1, 2, 3, 4, 5, 6, 7, 8 }; int[] bal = { 10, 10 };
        @Override protected boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            d.enforceInterface(Sterowanie.AUDIO);
            r.writeNoException();
            switch (code) {
                case 8: case 42: case 54: r.writeInt(1); r.writeInt(code == 8 ? 0 : -10); r.writeInt(code == 8 ? 40 : 10); break;
                case 9: vol = d.readInt(); break;
                case 11: r.writeInt(vol); break;
                case 36: r.writeIntArray(new int[] { 20, 20 }); break;
                case 37: r.writeIntArray(bal); break;
                case 39: bal = new int[] { d.readInt(), d.readInt() }; r.writeStringArray(new String[] { "ok" }); break;
                case 43: r.writeInt(2); break;
                case 45: { int s = d.readInt(); eq = d.createIntArray(); assertEquals(2, s); break; }
                case 46: r.writeIntArray(eq); break;
                case 55: bas = d.readInt(); break;
                case 56: r.writeInt(bas); break;
                case 81: loud = d.readInt() != 0; break;
                case 82: r.writeInt(loud ? 1 : 0); break;
                case 84: r.writeInt(5); break;
                case 21: navi = d.readInt(); break;
                case 22: r.writeInt(navi); break;
                case 74: r.writeInt(1); r.writeInt(-10); r.writeInt(10); break;
                case 75: sop = d.readInt(); break;
                case 76: r.writeInt(sop); break;
                case 93: r.writeInt(sub); break;
                case 94: sub = Math.min(7, d.readInt()); r.writeInt(1); break;
                case 109: lpf = d.readInt(); r.writeInt(1); break;
                case 110: r.writeInt(lpf); break;
                default: r.writeInt(0);
            }
            return true;
        }
    }

    private Context c;

    @Before public void przygotuj() {
        c = org.robolectric.RuntimeEnvironment.getApplication();
        Sterowanie.BINDERY.clear();
        synchronized (Sterowanie.STALE) { Sterowanie.STALE.clear(); }
        synchronized (Sterowanie.NAZWY) { Sterowanie.NAZWY.clear(); }
        Sterowanie.kolejnosc = null; Sterowanie.pasmoStrojenia = null;
        synchronized (Sterowanie.PACZKI_RADIA) { Sterowanie.PACZKI_RADIA.clear(); }
        Bundle fm = new Bundle();
        fm.putString("Media_Title", "95.60"); fm.putString("Media_PsName", "Przeboje"); fm.putInt("Media_Album", 0); fm.putInt("Media_Type", 1);
        Sterowanie.fm = fm;
        Sterowanie.zapomnij(c);
    }

    private static byte[] plik(String nazwa) throws Exception {
        try (InputStream in = SterowanieTest.class.getResourceAsStream(nazwa)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    private void wczytajKod() throws Exception {
        Dex x = Dex.czytaj(plik("/radio114-test.dex"), 0);
        assertNotNull(x);
        Sterowanie.STALE.putAll(x.stale(Pattern.compile("com\\.imotor\\.framework\\..*")));
        Sterowanie.NAZWY.putAll(x.nazwyParametrow(Pattern.compile("com\\.imotor\\.framework\\..*")));
    }

    @Test public void staleINazwyParametrow() throws Exception {
        wczytajKod();
        Map<String, Object> st = Sterowanie.STALE.get("com.imotor.framework.radio.RadioManager");
        assertNotNull(st);
        assertEquals(21, st.get("RADIO_CMD_SEEK_UP"));
        assertEquals("com.imotor.radio.X", st.get("ACTION"));
        assertArrayEquals(new String[] { "band", "freq" }, Sterowanie.NAZWY.get("com.imotor.framework.radio.ILocalRadio$Stub$Proxy.playRadio/2"));
        assertArrayEquals(new String[] { "band", "index", "freq" }, Sterowanie.nazwyParametrow("saveFreqToBand", 3));
        assertEquals(Boolean.TRUE, Sterowanie.pasmoPierwsze());
        assertEquals(Integer.valueOf(22), Sterowanie.stala("\\.radio\\.", "(?i).*SEEK.*(DOWN|PREV|BACK|DEC|SUB).*").getValue());
        assertEquals("RadioManager.RADIO_CMD_STEP_UP", Sterowanie.stala("\\.radio\\.", "(?i).*(STEP|TUNE|FINE).*(UP|NEXT|INC|ADD|FORWARD).*").getKey());
    }

    @Test public void strojenieSzukanieKrokIPowrot() throws Exception {
        wczytajKod();
        Radio r = new Radio(true);
        Sterowanie.BINDERY.put(Sterowanie.U_RADIO, r);
        List<Sterowanie.Proba> l = Sterowanie.probyFm(c);
        assertEquals("7 prób + zapasowa, ulubione X5, korektor na FM, 12 prób odbioru", 22, l.size());

        Sterowanie.Proba p = l.get(0);
        String w = p.zrob.zrob();
        assertTrue(w, p.zmiana);
        assertEquals(8930, r.freq);
        assertTrue(w, w.contains("95,60") && w.contains("89,30") && w.contains("(pasmo, częstotliwość)"));
        assertTrue("zapamiętane do powrotu po awarii", Motyw.prefs(c).getString(Sterowanie.P_COFNIJ, "").contains("playRadio"));
        p.cofnij.zrob();
        assertEquals(9560, r.freq);

        Sterowanie.Proba s = l.get(1);
        w = s.zrob.zrob();
        assertEquals(10120, r.freq);
        assertTrue(w, w.contains("RADIO_CMD_SEEK_UP = 21"));
        s.cofnij.zrob();
        assertEquals(9560, r.freq);
        assertTrue(r.wolania.contains("stopSeek"));

        Sterowanie.Proba k = l.get(4);   // krok w dół
        k.zrob.zrob();
        assertEquals(9555, r.freq);
        k.cofnij.zrob();
        assertEquals(9560, r.freq);

        // zapasowa „następna”: niepotrzebna, gdy strojenie i szukanie działają; potrzebna, gdy kierowca nic nie słyszał
        for (int i = 0; i < 3; i++) { l.get(i).stan = 4; l.get(i).wynik = "ok"; }
        java.util.Map<String, String> odp = new java.util.HashMap<>();
        assertFalse(l.get(7).potrzebna.sprawdz(odp));
        odp.put("FM – strojenie", "Nic się nie zmieniło");
        assertTrue(l.get(7).potrzebna.sprawdz(odp));
        w = l.get(8).zrob.zrob();
        assertTrue(w, w.contains("6 z 6"));
        l.get(8).cofnij.zrob();
        assertEquals(9560, r.freq);

        // zapis ulubionej: radio nie podało listy – pomijamy, nic nie wysyłamy
        try { l.get(5).zrob.zrob(); fail("powinno pominąć"); } catch (Sterowanie.Pomin e) { assertTrue(e.getMessage(), e.getMessage().contains("listy ulubionych")); }
        for (String x : r.wolania) assertFalse(x, x.startsWith("#16"));
    }

    @Test public void odwrotnaKolejnoscBezNazw() throws Exception {
        Radio r = new Radio(false);
        Sterowanie.BINDERY.put(Sterowanie.U_RADIO, r);
        Sterowanie.Proba p = Sterowanie.probyFm(c).get(0);
        String w = p.zrob.zrob();
        assertEquals(8930, r.freq);
        assertEquals(Boolean.FALSE, Sterowanie.kolejnosc);
        assertTrue(w, w.contains("odwrotna"));
        assertTrue(Motyw.prefs(c).getString(Sterowanie.P_COFNIJ, "").contains("[9560,0]"));
        // awaria w trakcie próby: przy następnym starcie X5 wraca na stację
        Sterowanie.przywroc(c, new JSONArray(Motyw.prefs(c).getString(Sterowanie.P_COFNIJ, "[]")));
        assertEquals(9560, r.freq);
        // bez stałych szukania – próba pominięta, a radio nietknięte
        try { Sterowanie.probyFm(c).get(1).zrob.zrob(); fail(); } catch (Sterowanie.Pomin e) { assertEquals(9560, r.freq); }
    }

    @Test public void dzwiekZmianaIPowrot() throws Exception {
        Audio a = new Audio();
        Sterowanie.BINDERY.put(Sterowanie.U_AUDIO, a);
        List<Sterowanie.Proba> l = Sterowanie.probyDzwiek(c);
        Sterowanie.Proba b = l.get(0);
        String w = b.zrob.zrob();
        assertEquals(9, a.bas);
        assertTrue(w, w.contains("-10…10"));
        b.cofnij.zrob();
        assertEquals(3, a.bas);

        Sterowanie.Proba e = l.get(1);
        e.zrob.zrob();
        assertEquals(5, a.eq[0]);
        assertEquals(3, a.eq[3]);
        e.cofnij.zrob();
        assertArrayEquals(new int[] { 0, 1, 2, 3, 4, 5, 6, 7, 8 }, a.eq);

        Sterowanie.Proba bl = l.get(2);
        bl.zrob.zrob();
        assertArrayEquals(new int[] { 4, 10 }, a.bal);
        bl.cofnij.zrob();
        assertArrayEquals(new int[] { 10, 10 }, a.bal);

        Sterowanie.Proba ld = l.get(3);
        ld.zrob.zrob(); assertTrue(a.loud); ld.cofnij.zrob(); assertFalse(a.loud);

        Sterowanie.Proba g = l.get(4);
        g.zrob.zrob(); assertEquals(15, a.vol); g.cofnij.zrob(); assertEquals(12, a.vol);
    }

    @Test public void czestotliwoscZKomunikatuGdyUslugaMilczy() {
        assertEquals(Integer.valueOf(9560), Sterowanie.freq());
    }

    @Test public void innyRodzajMikrofonuWraca() {
        final List<Integer> typy = new ArrayList<>();
        Sterowanie.BINDERY.put(Sterowanie.U_SPRZET, new Binder() {
            int typ = 1;
            @Override protected boolean onTransact(int code, Parcel d, Parcel r, int f) {
                d.enforceInterface(Sterowanie.SPRZET);
                if (code == 35) { typ = d.readInt(); typy.add(typ); } else assertEquals(36, code);
                r.writeNoException(); r.writeInt(typ);
                return true;
            }
        });
        Sterowanie.mikroInnyRodzaj(c);
        assertEquals(Arrays.asList(0, 1), typy);
        assertNull(Motyw.prefs(c).getString(Sterowanie.P_COFNIJ, null));
    }

    /** Odbiór: zasilanie anteny wraca, przełącznik tylko ze stałej z kodu, siła sygnału rozpoznana. */
    @Test public void odbiorFm() throws Exception {
        final List<String> w = new ArrayList<>();
        final boolean[] ant = { false };
        final int[] stan = new int[32]; stan[7] = 1;
        final int[] freq = { 9560 };
        Sterowanie.BINDERY.put(Sterowanie.U_SPRZET, new Binder() {
            @Override protected boolean onTransact(int code, Parcel d, Parcel r, int f) {
                d.enforceInterface(Sterowanie.SPRZET);
                if (code == 32) { ant[0] = d.readInt() != 0; w.add("ant " + ant[0]); }
                r.writeNoException(); r.writeInt(ant[0] ? 1 : 0); return true;
            }
        });
        Sterowanie.BINDERY.put(Sterowanie.U_RADIO, new Binder() {
            @Override protected boolean onTransact(int code, Parcel d, Parcel r, int f) {
                d.enforceInterface(Sterowanie.RADIO);
                int o = 0;
                if (code == 4) o = freq[0]; else if (code == 5) { d.readInt(); freq[0] = d.readInt(); }
                else if (code == 22) o = stan[d.readInt()]; else if (code == 23) { int n = d.readInt(); stan[n] = d.readInt(); w.add("stan " + n + "=" + stan[n]); }
                else if (code == 3) w.add("cmd " + d.readInt());
                r.writeNoException(); r.writeInt(o); return true;
            }
        });
        Sterowanie.kolejnosc = true;
        List<Sterowanie.Proba> l = Sterowanie.probyFm(c);
        Sterowanie.Proba a = l.get(10);
        String x = a.zrob.zrob();
        assertTrue(x, x.contains("WYŁĄCZONE") && ant[0]);
        assertEquals(10360, freq[0]);
        a.cofnij.zrob();
        assertFalse(ant[0]);
        assertEquals(9560, freq[0]);

        Sterowanie.Proba af = Sterowanie.przelacznikRadia(c, "t", "o", "AF", "(?i)(.*_)?AF(_.*)?");
        w.clear();
        try { af.zrob.zrob(); fail(); } catch (Sterowanie.Pomin e) { assertTrue("bez stałej nic nie wysyłamy", w.isEmpty()); }
        java.util.Map<String, Object> st = new java.util.HashMap<>();
        st.put("STATE_AF", 7); st.put("CMD_AUTO_STORE_AF", 99);
        Sterowanie.STALE.put("com.imotor.framework.radio.RadioConst", st);
        af.zrob.zrob();
        assertEquals(0, stan[7]);
        af.cofnij.zrob();
        assertEquals(1, stan[7]);
        assertEquals(Arrays.asList("stan 7=0", "stan 7=1"), w);

        List<int[]> p = new ArrayList<>();
        for (int i = 0; i < 40; i++) { int[] s = new int[32]; s[3] = i % 2; s[12] = 20 + i; s[4] = 8750 + i * 10; p.add(s); }
        assertEquals(12, Sterowanie.stanSygnalu(p));
    }

    @Test public void poleceniaSpozaListyZablokowane() {
        Sterowanie.BINDERY.put(Sterowanie.U_SPRZET, new Binder() {
            @Override protected boolean onTransact(int code, Parcel d, Parcel r, int f) { fail("nie wolno nic wysłać: " + code); return true; }
        });
        assertTrue(Sterowanie.wolaj(Sterowanie.U_SPRZET, Sterowanie.SPRZET, "setVcom", 1).tekst.startsWith("ZABLOKOWANE"));
        for (String n : new String[] { "setAvdd", "saveLcdConfig", "writePersistentBytes", "setDispPlayResolution", "setArea", "switchWaveband",
                "setFanMode", "setSource", "setSignalState", "setCanData", "setOuterAMPMute", "setRadioMode", "hardwareInit", "setIntAMPMute" })
            assertFalse(n, Sterowanie.dozwolona(n));
        assertTrue(Sterowanie.dozwolona("getVcom"));
        assertTrue(Sterowanie.dozwolona("playRadio"));
    }

    @Test public void sluchaczRadiaIUlubione() throws Exception {
        Sterowanie.Sluch s = new Sterowanie.Sluch(Sterowanie.RADIO_CB, "RADIO");
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        d.writeInterfaceToken(Sterowanie.RADIO_CB);
        d.writeInt(5);
        Bundle b = new Bundle();
        b.putInt("freq", 8930);
        b.putIntArray("presets", new int[] { 8750, 8930, 9560, 10120, 10700, 10790 });
        b.putString("ps", "tel 600123456");
        d.writeInt(1); b.writeToParcel(d, 0);
        d.setDataPosition(0);
        s.transact(1, d, r, 0);
        List<String> z = Sterowanie.zdarzenia(1);
        assertTrue(z.toString(), z.get(0).contains("RADIO: onStatus(5, {freq=8930"));
        assertFalse("numer ukryty", z.get(0).contains("600123456"));
        assertArrayEquals(new int[] { 8750, 8930, 9560, 10120, 10700, 10790 }, Sterowanie.ulubione(100));
    }

    @Test public void ocenaNagran() {
        Sterowanie.Nagranie szum = new Sterowanie.Nagranie(), glos = new Sterowanie.Nagranie();
        java.util.Random rnd = new java.util.Random(1);
        szum.hz = glos.hz = 16000; szum.kanaly = glos.kanaly = 1;
        szum.probki = new short[32000]; glos.probki = new short[32000];
        for (int i = 0; i < 32000; i++) {
            szum.probki[i] = (short) (rnd.nextGaussian() * 4500);
            boolean mowa = (i / 4000) % 2 == 0;
            glos.probki[i] = (short) (rnd.nextGaussian() * 200 + (mowa ? Math.sin(i * 0.12) * 9000 : 0));
        }
        Sterowanie.ocen(szum); Sterowanie.ocen(glos);
        assertTrue(szum.ocena + " < 2", szum.ocena < 2);
        assertTrue(glos.ocena + " > 10", glos.ocena > 10);
    }

    @Test public void iphoneWygrywa() {
        MediaSession ses = new MediaSession(c, "bt");
        final int[] graj = { 0 };
        ses.setCallback(new MediaSession.Callback() { @Override public void onPlay() { graj[0]++; } });
        ses.setActive(true);
        MediaController bt = ses.getController();
        Motyw.prefs(c).edit().putBoolean(IphonePierwszy.P_WL, true).commit();
        // kierowca przed chwilą wybrał radio FM – nie przełączamy
        IphonePierwszy.wybrano(c, Odtwarzacz.P_FM, "test");
        IphonePierwszy.stan(c, bt, PlaybackState.STATE_PAUSED);
        IphonePierwszy.stan(c, bt, PlaybackState.STATE_PLAYING);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(0, graj[0]);
        assertTrue(IphonePierwszy.raport(c), IphonePierwszy.raport(c).contains("nie przełączam"));
        // po chwili: iPhone zaczyna grać → X5 „graj”
        IphonePierwszy.wybranoInne = 0; IphonePierwszy.x5Steruje = 0; IphonePierwszy.ostatnio = 0;
        IphonePierwszy.stan(c, bt, PlaybackState.STATE_PAUSED);
        IphonePierwszy.stan(c, bt, PlaybackState.STATE_PLAYING);
        ShadowLooper.idleMainLooper(800, TimeUnit.MILLISECONDS);
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        assertTrue("X5 wysłał „graj”: " + IphonePierwszy.raport(c), graj[0] >= 1 || IphonePierwszy.raport(c).contains("przełącza na iPhone'a"));
        // wyłączone w Ustawieniach – nic
        IphonePierwszy.ustaw(c, false);
        IphonePierwszy.ostatnio = 0; IphonePierwszy.x5Steruje = 0;
        int przed = graj[0];
        IphonePierwszy.stan(c, bt, PlaybackState.STATE_PAUSED);
        IphonePierwszy.stan(c, bt, PlaybackState.STATE_PLAYING);
        ShadowLooper.idleMainLooper(4, TimeUnit.SECONDS);
        assertEquals(przed, graj[0]);
        IphonePierwszy.ustaw(c, true);
        ses.release();
    }

    @Test public void otwarteAplikacjeLista() {
        OtwarteAplikacje.okno(c, "com.android.systemui");
        OtwarteAplikacje.okno(c, c.getPackageName());
        OtwarteAplikacje.okno(c, "com.google.android.inputmethod.latin");
        assertTrue(OtwarteAplikacje.lista(c).isEmpty());
        assertEquals("Radio FM", OtwarteAplikacje.nazwa(c, Odtwarzacz.P_FM));
        assertTrue(OtwarteAplikacje.gb(3L * 1073741824 / 2).equals("1,5 GB"));
    }

    private static Sterowanie.Proba proba(List<Sterowanie.Proba> l, String tytul) { for (Sterowanie.Proba p : l) if (p.tytul.equals(tytul)) return p; throw new AssertionError("brak próby " + tytul); }

    /** 1.14.2: nowe próby dźwięku zmieniają i wracają; powrót zapisany na wypadek awarii. */
    @Test public void noweProbyDzwieku() throws Exception {
        Audio a = new Audio();
        Sterowanie.BINDERY.put(Sterowanie.U_AUDIO, a);
        List<Sterowanie.Proba> l = Sterowanie.probyDzwiek(c);
        String[] n = { "Subwoofer – poziom", "Subwoofer – granica basu", "Gdzie jest podpięty subwoofer", "Które brzmienie lepsze?", "Suwak na żywo" };
        for (String x : n) {
            Sterowanie.zapomnij(c);
            Sterowanie.Proba p = proba(l, x);
            String w = p.zrob.zrob();
            assertFalse(x + ": " + w, w.contains("NIE UDAŁO"));
            assertTrue(x, p.zmiana);
            assertTrue(x, Motyw.prefs(c).getString(Sterowanie.P_COFNIJ, "").contains("set"));
            p.cofnij.zrob();
            assertEquals(x, 5, a.sub); assertEquals(x, 80, a.lpf); assertEquals(x, 3, a.bas); assertArrayEquals(x, new int[] { 10, 10 }, a.bal);
        }
        // zgaszenie auta: radio nie zasnęło i kierowca kończy – soprany wracają
        Sterowanie.Proba q = proba(l, "Czy ustawienia przetrwają zgaszenie auta");
        q.stop = true;
        assertTrue(q.zrob.zrob().contains("nie zasnęło"));
        assertEquals(3, a.sop);
        q.cofnij.zrob();
        assertEquals(1, a.sop);
    }

    @Test public void tonCzysty() {
        short[] p = ProbyNowe.probkiTonu(40, 1000, 44100);
        int max = 0; for (short x : p) max = Math.max(max, Math.abs(x));
        assertTrue("najwyżej 1/3 skali: " + max, max > 9000 && max <= 10813);
        assertTrue(Math.abs(p[0]) < 5 && Math.abs(p[p.length - 1]) < 5);
    }

    /** Błąd z 1.14/1.14.1: komentarz połknął trzy polecenia i nasłuch radia był zablokowany. */
    @Test public void nasluchRadiaDozwolony() {
        for (String n : new String[] { "registerCallback", "unregisterCallback", "saveFreqToBand", "setState", "setSubwooferLevel", "setSubwooferLPFValue", "setNaviAudioRate" }) assertTrue(n, Sterowanie.dozwolona(n));
        for (String n : new String[] { "setSubwooferEnabled", "setMaxOutputPower", "setSpeakersState", "selectOutputDevice", "initAudioSettings" }) assertFalse(n, Sterowanie.dozwolona(n));
    }

    @Test public void hasloIPolecenia() {
        assertTrue(ProbyNowe.haslo("hej bmw")); assertTrue(ProbyNowe.haslo("no hej bmw następna stacja"));
        assertFalse(ProbyNowe.haslo("hej")); assertFalse(ProbyNowe.haslo("nowe bmw")); assertFalse(ProbyNowe.haslo("hej mam nowe bmw"));
        assertTrue(ProbyNowe.trafione("głośniej", "hej bmw głośniej")); assertFalse(ProbyNowe.trafione("graj", "nie grają"));
        assertEquals("hej bmw", Mowa.tekst("{\"partial\" : \"[unk] hej  bmw [unk]\"}", "partial"));
        List<String> g = Arrays.asList(ProbyNowe.gramatyka());
        for (String p : ProbyNowe.POLECENIA) assertTrue(p, g.contains(p));
    }

    /** Prawdziwe wyniki Voska (syntetyczne głosy, cisza / jazda / muzyka) → właściwy kontakt. */
    @Test public void kontaktyZeSluchu() {
        String[][] d = {
                {"zadzwoń do anny nowak", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz i", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń do grześka", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazura", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyka", "Adam Krawczyk"},
                {"zadzwoń do michała włoskiego", "Michał Górski"},
                {"zadzwoń do roberta lewandowskiego", "Robert Lewicki"},
                {"zadzwoń do wanny woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowak", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz i", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń do grześka", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazura", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyka", "Adam Krawczyk"},
                {"zadzwoń do michała górskiego", "Michał Górski"},
                {"zadzwoń do roberta lewandowskiego", "Robert Lewicki"},
                {"zadzwoń do anne woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowa", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz m", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń do grześka", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazurach", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyka", "Adam Krawczyk"},
                {"zadzwoń do michała włoskiego", "Michał Górski"},
                {"zadzwoń do roberta lewandowskiego", "Robert Lewicki"},
                {"zadzwoń do wanny woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowak", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz i", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń do grześka", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazurach", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyka", "Adam Krawczyk"},
                {"zadzwoń do michała górskiego", "Michał Górski"},
                {"zadzwoń do roberta lewandowskiego", "Robert Lewicki"},
                {"zadzwoń do anny woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowak", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń dobrześ co", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazurach", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyk", "Adam Krawczyk"},
                {"zadzwoń do michała górskiego", "Michał Górski"},
                {"zadzwoń do roberta lewandowskiego", "Robert Lewicki"},
                {"zadzwoń do wanny woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowak", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz i", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń do grześka", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazura", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyka", "Adam Krawczyk"},
                {"zadzwoń do michała górskiego", "Michał Górski"},
                {"zadzwoń do roberta lewicki jego", "Robert Lewicki"},
                {"zadzwoń do joanny woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowak", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofowi śmierć w jego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła zielińskiego", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz", "Marcin Brzęczyszczykiewicz"},
                {"za złe dobrześ co", "Grzesiek"},
                {"zadzwoń do ewy przybylski", "Ewa Przybylska"},
                {"zadzwoń do piotra mazur", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyk", "Adam Krawczyk"},
                {"ze względu michała górskiego", "Michał Górski"},
                {"zadzwoń do roberta lewickiej", "Robert Lewicki"},
                {"zadzwoń do wanny woźniak", "Joanna Woźniak"},
                {"zadzwoń do anny nowa", "Anna Nowak"},
                {"zadzwoń do tomasza kowalskiego", "Tomasz Kowalski"},
                {"zadzwoń do krzysztofa wiśniewskiego", "Krzysztof Wiśniewski"},
                {"zadzwoń do mamy", "Mama"},
                {"zadzwoń do pawła dziewięć", "Paweł Zieliński"},
                {"zadzwoń do magdy szymański", "Magda Szymańska"},
                {"zadzwoń do marcina brzęczyszczykiewicz", "Marcin Brzęczyszczykiewicz"},
                {"zadzwoń do brześcia", "Grzesiek"},
                {"zadzwoń do ewy przybylskiej", "Ewa Przybylska"},
                {"zadzwoń do piotra mazur", "Piotr Mazur"},
                {"zadzwoń do hydraulika", "Hydraulik"},
                {"zadzwoń do kasi", "Kasia"},
                {"zadzwoń do adama krawczyka", "Adam Krawczyk"},
                {"zadzwoń do michała górskiego", "Michał Górski"},
                {"zadzwoń do roberta lewandowskiego", "Robert Lewicki"},
                {"zadzwoń do anny woźniak", "Joanna Woźniak"},
        };
        List<String> k = new ArrayList<>(new java.util.TreeSet<>(Arrays.asList("Anna Nowak", "Anna Woźniak", "Tomasz Kowalski", "Krzysztof Wiśniewski", "Mama", "Paweł Zieliński", "Magda Szymańska", "Marcin Brzęczyszczykiewicz",
                "Grzesiek", "Ewa Przybylska", "Piotr Mazur", "Hydraulik", "Kasia", "Adam Krawczyk", "Michał Górski", "Robert Lewicki", "Joanna Woźniak", "Tata", "Marta Nowak", "Kasia Mazur", "Tomek Praca", "Adam Kowalczyk", "Paweł Wójcik", "Robert")));
        k.remove("Anna Woźniak");   // z nią „Anny Woźniak” byłoby naprawdę niejednoznaczne
        int ok = 0; StringBuilder zle = new StringBuilder();
        for (String[] x : d) { int i = Mowa.kontakt(x[0], k); if (i >= 0 && k.get(i).equals(x[1])) ok++; else zle.append(x[0]).append(" → ").append(i < 0 ? "nic" : k.get(i)).append('\n'); }
        assertTrue(ok + " z " + d.length + "\n" + zle, ok >= d.length * 9 / 10);
        assertEquals(-1, Mowa.kontakt("włącz radio", k));
    }
}
