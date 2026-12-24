package pl.lewym90.x5;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

/**
 * Jedno polecenie głosem (od 1.21): mikrofon → oba kanały osobno → lepszy z nich → dwa tory rozpoznawania (TorMowy) już w trakcie mówienia.
 * Najpierw pół sekundy słucha samego szumu auta (muzyka już ucichła), potem daje znak „mów”, a kończy sam, gdy kierowca skończy.
 * Raz zapamiętuje, który kanał i które ustawienie mikrofonu słyszy kierowcę najlepiej. Dźwięk zostaje w pamięci i znika,
 * chyba że w teście kierowca sam zgodzi się dołączyć nagrania do raportu.
 */
final class Sluch {
    static final String P_ZRODLO = "mowa_zrodlo", P_KANAL = "mowa_kanal";
    static final int[] ZRODLA = { 6, 1, 7 };                       // rozpoznawanie mowy, zwykły, rozmowa (z tłumieniem szumu)
    static final int L = 0, P = 1, SREDNIA = 2;
    private static final int HZ = 16000, KAWALEK = HZ / 10, CISZA = 6, NAJDLUZEJ = 70;
    private static final String[] KANAL = { "lewy", "prawy", "oba" };

    interface Stan { void mow(); void poziom(int p); void slysze(String t); boolean przerwane();
        /** Druga lista słów dla tego samego nagrania („zadzwoń do…” → kontakty, „jedź na…” → ulice i miasta); null = polecenie wystarczy. */
        default Nazwy nazwy(String tekst) { return null; }
        /** Kierowca skończył mówić, X5 liczy. */
        default void licze() { }
    }

    static final class Wynik {
        TorMowy.Wynik mowa; String blad, opis = ""; double[] odstep = new double[3]; int kanal = SREDNIA; short[][] nagranie; long odpowiedzMs; Nazwy slownik; Nazwy.Razem nazwa; Trasa.Wybrana trasa;
        boolean pewny() { return mowa != null && mowa.pewny(); }
        double najlepszyOdstep() { return odstep[kanal]; }
    }

    private static Polecenia polecenia;
    private Sluch() { }

    static synchronized Polecenia polecenia(Context c) throws Exception {
        if (polecenia == null) try (InputStream in = c.getAssets().open("glos/polecenia.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            polecenia = new Polecenia(new String(o.toByteArray(), StandardCharsets.UTF_8));
        }
        return polecenia;
    }

    static String zrodlo(int z) { return z == 6 ? "rozpoznawanie" : z == 7 ? "rozmowa" : "zwykły"; }

    /** Wczytuje model i słownik zawczasu (na radiu ok. 8 s), żeby po „mów” nic już nie czekało. */
    static void przygotuj(Context c) throws Exception { polecenia(c); Mowa.model(c); }

    private static AudioRecord otworz(int zrodlo, int hz, int kan) {
        int min = AudioRecord.getMinBufferSize(hz, kan, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return null;
        try {
            AudioRecord ar = new AudioRecord(zrodlo, hz, kan, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, hz * 4 * 2));   // 2 s zapasu
            if (ar.getState() == AudioRecord.STATE_INITIALIZED) return ar;
            ar.release();
        } catch (Throwable ignored) { }
        return null;
    }

    /** Czeka na polecenie (nie na wątku ekranu). */
    static Wynik sluchaj(Context c, int zrodlo, Stan s) { return sluchaj(c, zrodlo, null, NAJDLUZEJ, s); }

    /** inne: krótki słownik zamiast wszystkich poleceń („pierwsza”, „druga”…); najdluzej w 0,1 s. */
    static Wynik sluchaj(Context c, int zrodlo, Polecenia inne, int najdluzej, Stan s) {
        Wynik w = new Wynik();
        AudioRecord ar = null;
        TorMowy a = null, b = null, d = null;
        try {
            org.vosk.Model m = Mowa.model(c);
            Polecenia pol = inne != null ? inne : polecenia(c);
            int hz = 48000, kan = 2;
            for (int i = 0; i < 4 && ar == null && !s.przerwane(); i++) {      // mikrofon mógł jeszcze nie być oddany
                hz = 48000; kan = 2; ar = otworz(zrodlo, hz, AudioFormat.CHANNEL_IN_STEREO);
                if (ar == null) { kan = 1; hz = HZ; ar = otworz(zrodlo, hz, AudioFormat.CHANNEL_IN_MONO); }
                if (ar == null) Thread.sleep(300);
            }
            if (ar == null) { w.blad = "Mikrofon się nie otworzył."; return w; }
            Probki pr = new Probki(hz, kan);
            int wybrany = kan == 1 ? L : Motyw.prefs(c).getInt(P_KANAL, SREDNIA);
            a = new TorMowy(m, pol, false); b = new TorMowy(m, pol, true);
            if (inne == null) { d = TorMowy.dyktowanie(m, pol); d.setPriority(Thread.NORM_PRIORITY - 1); }      // dyktowanie ustępuje listom, gdy procesor nie nadąża
            a.start(); b.start(); if (d != null) d.start();
            ar.startRecording();
            short[] we = new short[hz / 10 * kan];
            List<float[][]> wszystko = new ArrayList<>();
            TorMowy.KoniecZdania kz = new TorMowy.KoniecZdania();
            long koniec = 0;
            for (int i = 0; i < najdluzej && !s.przerwane(); i++) {
                int jest = 0; long t0 = System.currentTimeMillis();
                while (jest < we.length && System.currentTimeMillis() - t0 < 2000) {
                    int r = ar.read(we, jest, we.length - jest);
                    if (r < 0) { w.blad = "Mikrofon przestał nadawać (" + r + ")."; return w; }
                    jest += r;
                }
                if (jest < we.length) { w.blad = "Mikrofon nic nie nadaje."; return w; }
                float[][] k = pr.dodaj(we);
                wszystko.add(k);
                a.daj(k[wybrany]); b.daj(k[wybrany]); if (d != null) d.daj(k[wybrany]);
                if (i == CISZA - 1) s.mow();
                if (i < CISZA) continue;
                float nad = b.filtr.nadSzumem;
                s.poziom(Math.round(Math.min(3000, Math.max(0, nad - 1) * 700)));
                String t = b.czesciowy.length() >= a.czesciowy.length() ? b.czesciowy : a.czesciowy;
                String dt = d == null ? "" : d.czesciowy; if (dt.length() > t.length()) t = dt;
                if (!t.equals(kz.ost)) s.slysze(t);
                if (kz.juz(t, nad)) break;
            }
            koniec = System.currentTimeMillis();
            ar.stop(); ar.release(); ar = null;
            if (s.przerwane()) { w.blad = ""; return w; }
            s.licze();
            TorMowy.Wynik wa = a.koniec(), wb = b.koniec();
            a = b = null;
            TorMowy.Wynik wd = null; boolean nazwy = d != null && (nazw(s, wa.tekst) != null || nazw(s, wb.tekst) != null);
            if (d != null) { if (!nazwy && Rozum.oczywiste(wa, wb)) d.porzuc(); else { wd = d.koniec(5000); if (wd != null && wd.blad != null) wd = null; } }
            final TorMowy.Wynik fd = wd; d = null;
            w.mowa = inne != null ? TorMowy.lepszy(wa, wb) : Rozum.glosuj(wa, wb, wd);
            w.kanal = wybrany;
            float[][] ca = polacz(wszystko);
            for (int i = 0; i < 3; i++) w.odstep[i] = odstep(ca[i]);
            StringBuilder o = new StringBuilder(String.format(Locale.US, "    mikrofon „%s” %d Hz ×%d, kanał %s; nagranie %.1f s", zrodlo(zrodlo), hz, kan, KANAL[wybrany], ca[0].length / 16000.0));
            for (int i = 0; i < (kan == 1 ? 1 : 3); i++) o.append(String.format(Locale.US, "\n    %s: szum %d, mowa ponad szum %.1f dB, przesterowane %.1f%%", KANAL[i], Math.round(szum(ca[i])), w.odstep[i], pr.ucieteProc(i)));
            o.append("\n    ").append(wa).append("\n    ").append(wb); if (wd != null) o.append("\n    ").append(wd); else if (inne == null) o.append("\n    dyktowanie niepotrzebne albo nie zdążyło");
            int naj = wybrany;
            if (kan == 2) for (int i = 0; i < 3; i++) if (w.odstep[i] > w.odstep[naj] + (naj == wybrany ? 2 : 0)) naj = i;
            if (naj != wybrany) {                                         // drugi kanał słyszy wyraźnie lepiej – liczymy z niego i tak już zostaje
                TorMowy.Wynik dr = TorMowy.policz(m, pol, ca[naj]);
                o.append("\n    kanał ").append(KANAL[naj]).append(" lepszy: ").append(dr);
                if (dr.ocena() >= w.mowa.ocena()) w.mowa = dr;
                w.kanal = naj;
                Motyw.prefs(c).edit().putInt(P_KANAL, naj).apply();
            }
            Nazwy nz = null; if (w.mowa.blad == null && !s.przerwane()) { nz = s.nazwy(w.mowa.tekst); if (nz == null && !w.mowa.pewny()) for (TorMowy.Wynik x : new TorMowy.Wynik[] { wa, wb, fd }) if (nz == null && x != null) nz = s.nazwy(x.tekst); }
            if (nz != null) {
                w.slownik = nz; TorMowy.Wynik[] nt = TorMowy.nazwy(m, nz.gramatyka, ca[w.kanal]); nt = new TorMowy.Wynik[] { nt[0], nt[1], fd }; w.nazwa = nz.razem(nt); if (nz == Adresy.miejsca) { w.trasa = Trasa.zloz(nz, nt, Adresy.gdzie, Adresy.pozycja()); if (w.trasa != null) o.append("\n    trasa: ").append(w.trasa); }
                o.append("\n    nazwy (").append(nz.ile()).append("): ").append(w.nazwa.l.size()).append(w.nazwa.pewne ? " pewna" : " niepewna");
            }
            w.odpowiedzMs = System.currentTimeMillis() - koniec;
            w.opis = o.append("\n    odpowiedź po ").append(w.odpowiedzMs).append(" ms od końca nagrania").toString();
            w.nagranie = kan == 1 ? new short[][] { krotkie(ca[0]) } : new short[][] { krotkie(ca[0]), krotkie(ca[1]) };
            if (w.mowa.blad != null) w.blad = "Rozpoznawanie nie ruszyło (" + w.mowa.blad + ").";
        } catch (Throwable t) { w.blad = "Rozpoznawanie nie ruszyło (" + t.getClass().getSimpleName() + ")."; w.opis = "    " + t; }
        finally {
            if (ar != null) { try { ar.stop(); } catch (Throwable ignored) { } ar.release(); }
            if (d != null) d.porzuc(); try { if (a != null) a.koniec(); if (b != null) b.koniec(); } catch (InterruptedException ignored) { }
        }
        return w;
    }

    private static Nazwy nazw(Stan s, String t) { return s.nazwy(t); }

    // ================================================================== próbki
    /** 48 kHz stereo (albo 16 kHz mono) → 16 kHz osobno: lewy, prawy, średnia. */
    static final class Probki {
        private static final int ILE = 48;
        private final int co, kan; private final float[] f = new float[ILE]; private final float[][] pam;
        private final long[] uciete = new long[2]; private long razem = 0;
        Probki(int hz, int kan) {
            co = hz / HZ; this.kan = kan; pam = new float[kan][ILE];
            double s = 0;
            for (int i = 0; i < ILE; i++) { double x = i - (ILE - 1) / 2.0, fc = 7200.0 / hz; f[i] = (float) (Math.sin(2 * Math.PI * fc * x) / (Math.PI * x) * (0.54 - 0.46 * Math.cos(2 * Math.PI * i / (ILE - 1)))); s += f[i]; }
            for (int i = 0; i < ILE; i++) f[i] /= s;
        }
        float[][] dodaj(short[] we) {
            int n = we.length / kan / co;
            float[][] o = new float[3][n];
            for (int k = 0; k < kan; k++) {
                if (co == 1) { for (int i = 0; i < n; i++) { short v = we[i * kan + k]; o[k][i] = v; if (Math.abs((int) v) > 32000) uciete[k]++; } continue; }
                float[] x = new float[ILE + n * co];
                System.arraycopy(pam[k], 0, x, 0, ILE);
                for (int i = 0; i < n * co; i++) { short v = we[i * kan + k]; x[ILE + i] = v; if (Math.abs((int) v) > 32000) uciete[k]++; }
                for (int i = 0; i < n; i++) { float s = 0; int p = i * co + 1; for (int j = 0; j < ILE; j++) s += f[j] * x[p + j]; o[k][i] = s; }
                System.arraycopy(x, n * co, pam[k], 0, ILE);
            }
            razem += we.length / kan;
            if (kan == 1) { o[1] = o[0]; o[2] = o[0]; } else for (int i = 0; i < n; i++) o[2][i] = (o[0][i] + o[1][i]) / 2;
            return o;
        }
        double ucieteProc(int k) { return razem == 0 ? 0 : 100.0 * (k < 2 ? uciete[Math.min(k, kan - 1)] : Math.max(uciete[0], uciete[kan - 1])) / razem; }
    }

    private static float[][] polacz(List<float[][]> l) {
        float[][] o = new float[3][l.size() * KAWALEK];
        for (int i = 0; i < l.size(); i++) for (int k = 0; k < 3; k++) System.arraycopy(l.get(i)[k], 0, o[k], i * KAWALEK, KAWALEK);
        return o;
    }

    private static short[] krotkie(float[] x) { short[] s = new short[x.length]; for (int i = 0; i < s.length; i++) s[i] = (short) Math.max(-32767, Math.min(32767, x[i])); return s; }

    /** Energia ramek 50 ms bez dudnienia (pierwsza różnica tłumi basy silnika i dmuchawy). */
    private static double[] ramki(float[] x) {
        int n = HZ / 20; double[] r = new double[x.length / n];
        for (int i = 0; i < r.length; i++) { double s = 0; for (int j = Math.max(1, i * n); j < (i + 1) * n; j++) { double d = x[j] - .95 * x[j - 1]; s += d * d; } r[i] = s / n + 1e-3; }
        return r;
    }

    static double szum(float[] x) { double s = 0; int n = Math.min(x.length, HZ / 2); for (int i = 0; i < n; i++) s += (double) x[i] * x[i]; return n == 0 ? 0 : Math.sqrt(s / n); }

    /** O ile dB mowa jest głośniejsza od szumu z pierwszej pół sekundy. */
    static double odstep(float[] x) {
        double[] r = ramki(x);
        int c = CISZA * 2 - 2;
        if (r.length < c + 6) return 0;
        double[] a = Arrays.copyOfRange(r, 1, c), b = Arrays.copyOfRange(r, c, r.length);
        Arrays.sort(a); Arrays.sort(b);
        return 10 * Math.log10(b[b.length * 9 / 10] / a[a.length / 2]);
    }

    // ================================================================== nagrania do raportu (tylko za zgodą, z testu)
    static File katalogProb(Context c) { return new File(c.getFilesDir(), "mowa-proby"); }

    static void usunProby(Context c) { File[] f = katalogProb(c).listFiles(); if (f != null) for (File x : f) //noinspection ResultOfMethodCallIgnored
        x.delete(); }

    /** Nagrania sprzed ponad 3 dni znikają same (start X5). */
    static void posprzataj(Context c) { File[] f = katalogProb(c).listFiles(); if (f != null) for (File x : f) if (System.currentTimeMillis() - x.lastModified() > 3 * 86_400_000L) //noinspection ResultOfMethodCallIgnored
        x.delete(); }

    static void zapiszProbe(Context c, String nazwa, short[][] kanaly) {
        File k = katalogProb(c); k.mkdirs();
        try (GZIPOutputStream o = new GZIPOutputStream(new FileOutputStream(new File(k, nazwa + ".gz")))) {
            byte[] b = new byte[kanaly[0].length];
            for (short[] s : kanaly) { for (int i = 0; i < b.length; i++) b[i] = ulaw(s[i]); o.write(b); }
        } catch (Throwable ignored) { }
    }

    static byte ulaw(short v) {
        int z = v < 0 ? 0x80 : 0, x = Math.min(32635, Math.abs((int) v)) + 132, e = 7;
        for (int m = 0x4000; e > 0 && (x & m) == 0; m >>= 1) e--;
        return (byte) ~(z | e << 4 | x >> e + 3 & 15);
    }

    /** Nagrania jako tekst na koniec pobieranego raportu; pusty, gdy kierowca nie wyraził zgody. */
    static String proby(Context c) {
        File[] f = katalogProb(c).listFiles();
        if (f == null || f.length == 0) return "";
        Arrays.sort(f);
        StringBuilder s = new StringBuilder("\n=== NAGRANIA Z TESTU MIKROFONU (za zgodą kierowcy; mu-law 16 kHz, kanały po kolei, gzip, base64) ===\n");
        for (File x : f) try (InputStream i = new java.io.FileInputStream(x)) { s.append("NAGRANIE ").append(x.getName()).append(' ').append(android.util.Base64.encodeToString(Badanie.wszystko(i, (int) x.length()), android.util.Base64.NO_WRAP)).append('\n'); } catch (Throwable ignored) { }
        return s.toString();
    }
}
