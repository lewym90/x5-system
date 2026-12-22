package pl.lewym90.x5;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Mowa bez internetu (od 1.14.2): Vosk z małym polskim modelem. Model (50 MB) pobiera się raz, osobno od aplikacji.
 * Nasłuch idzie tylko, gdy ktoś go włączy (na razie test asystenta) – dźwięk nie wychodzi z radia i nigdzie się nie zapisuje.
 */
final class Mowa {
    static final String MODEL = "vosk-model-small-pl-0.22";
    static final String[] ADRESY = { "https://raw.githubusercontent.com/lewym90/x5-system/main/pobierz/glos/" + MODEL + ".zip",
            "https://alphacephei.com/vosk/models/" + MODEL + ".zip" };
    static final String SUMA = "c4cd16498ea544f446f9e9a55cbd602b71cfe5a2b6f2b0834d81e1b6fce15f0d";
    static final long ROZMIAR = 52979372L;
    static final String HASLO = "hej bmw";
    static final String[] GRAM_HASLO = { HASLO, "hej", "bmw", "[unk]" };

    interface Sluchacz { void uslyszal(String tekst, boolean koniec); }

    static final Handler H = new Handler(Looper.getMainLooper());
    static volatile int procent = -1;
    static volatile boolean pobiera = false;
    static volatile String blad = null;
    private static org.vosk.Model model;
    private static volatile Sesja sesja;

    private Mowa() { }

    // ================================================================== model
    static File katalog(Context c) { return new File(c.getFilesDir(), "mowa/" + MODEL); }

    static boolean jest(Context c) { return new File(katalog(c), "gotowe").exists(); }

    /** Pobiera i rozpakowuje w tle; gdy jeden adres zawiedzie – drugi. */
    static synchronized void pobierz(Context cx) {
        if (pobiera || jest(cx)) return;
        final Context c = cx.getApplicationContext();
        pobiera = true; procent = 0; blad = null;
        new Thread(() -> {
            File zip = new File(c.getCacheDir(), "mowa.zip");
            String b = null;
            for (String a : ADRESY) {
                try { sciagnij(a, zip); rozpakuj(zip, katalog(c)); b = null; break; }
                catch (Throwable t) { b = t instanceof IllegalStateException ? t.getMessage() : SerwerX5.opis(t); Sterowanie.log("  model mowy: " + a.substring(8, a.indexOf('/', 8)) + " – " + t); }
            }
            //noinspection ResultOfMethodCallIgnored
            zip.delete();
            blad = b; procent = -1; pobiera = false;
        }, "mowa-model").start();
    }

    private static void sciagnij(String adres, File f) throws Exception {
        HttpURLConnection k = (HttpURLConnection) new URL(adres).openConnection();
        k.setConnectTimeout(15000); k.setReadTimeout(30000);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = k.getInputStream(); OutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[65536]; long ile = 0;
            for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); md.update(b, 0, n); ile += n; procent = (int) Math.min(99, ile * 100 / ROZMIAR); }
        } finally { k.disconnect(); }
        if (!SUMA.equals(Aktualizacja.hex(md.digest()))) throw new IllegalStateException("plik się nie zgadza");
    }

    static void rozpakuj(File zip, File kat) throws Exception {
        String baza = kat.getParentFile().getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(zip))) {
            byte[] b = new byte[65536];
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                File f = new File(kat.getParentFile(), e.getName());
                if (!f.getCanonicalPath().startsWith(baza)) throw new IllegalStateException("zły plik w paczce");
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(f)) { for (int n; (n = z.read(b)) > 0; ) o.write(b, 0, n); }
            }
        }
        if (!new File(kat, "am/final.mdl").exists()) throw new IllegalStateException("w paczce brakuje modelu");
        new FileOutputStream(new File(kat, "gotowe")).close();
    }

    private static synchronized org.vosk.Model model(Context c) throws Exception {
        if (model == null) {
            long t = System.currentTimeMillis();
            System.setProperty("jna.encoding", "UTF-8");   // polskie litery w poleceniach niezależnie od ustawień radia
            model = new org.vosk.Model(katalog(c).getPath());
            Sterowanie.log("  model mowy wczytany w " + (System.currentTimeMillis() - t) + " ms");
        }
        return model;
    }

    static synchronized void zwolnij() {
        stop();
        final org.vosk.Model m = model;
        model = null;
        if (m != null) new Thread(() -> { try { Thread.sleep(1500); m.close(); } catch (Throwable ignored) { } }, "mowa-zwolnij").start();
    }

    // ================================================================== nasłuch
    /** Ustawienie mikrofonu: źródło, częstotliwość, kanały (z testu mikrofonu), wejście (typ urządzenia albo null). */
    static final class Mikro {
        int zrodlo = 6, hz = 16000, kanaly = 1; android.media.AudioDeviceInfo urz;
        static Mikro z(Sterowanie.Nagranie n) { Mikro m = new Mikro(); if (n != null) { m.zrodlo = n.zrodlo; m.hz = n.hz; m.kanaly = n.kanaly; m.urz = n.urz; } return m; }
        @Override public String toString() { return "źródło " + zrodlo + ", " + hz + " Hz, kanały " + kanaly; }
    }

    static final class Sesja {
        volatile boolean stop;
        volatile int poziom;
        volatile String blad;
        volatile long gotowaMs = -1;
        long cpu0, t0, dzwiekMs, liczenieNs;
        /** Ile procent czasu rzeczywistego zajmuje samo rozpoznawanie (100 = radio nie nadąża). */
        int obciazenie() { return dzwiekMs <= 0 ? 0 : (int) (liczenieNs / 10_000 / dzwiekMs); }
        /** Ile procent jednego rdzenia zajmuje cały X5. */
        int procesor() { long t = System.currentTimeMillis() - t0; return t <= 0 ? 0 : (int) ((android.os.Process.getElapsedCpuTime() - cpu0) * 100 / t); }
    }

    static Sesja sesja() { return sesja; }

    static synchronized void stop() { Sesja s = sesja; sesja = null; if (s != null) s.stop = true; }

    /** Słucha w tle, aż do stop(). gramatyka = null → dowolna mowa. Wyniki na wątku ekranu. */
    static synchronized Sesja sluchaj(Context cx, Mikro mik, String[] gramatyka, Sluchacz s) {
        stop();
        final Context c = cx.getApplicationContext();
        final Sesja z = new Sesja();
        sesja = z;
        new Thread(() -> {
            AudioRecord ar = null;
            org.vosk.Recognizer r = null;
            try {
                org.vosk.Model m = model(c);
                r = gramatyka == null ? new org.vosk.Recognizer(m, mik.hz) : new org.vosk.Recognizer(m, mik.hz, new JSONArray(java.util.Arrays.asList(gramatyka)).toString());
                int kan = mik.kanaly == 1 ? AudioFormat.CHANNEL_IN_MONO : AudioFormat.CHANNEL_IN_STEREO;
                int min = AudioRecord.getMinBufferSize(mik.hz, kan, AudioFormat.ENCODING_PCM_16BIT);
                for (int proba = 0; proba < 5 && !z.stop; proba++) {   // poprzedni nasłuch mógł jeszcze nie oddać mikrofonu
                    ar = new AudioRecord(mik.zrodlo, mik.hz, kan, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, mik.hz * mik.kanaly * 2 * 2));
                    if (ar.getState() == AudioRecord.STATE_INITIALIZED) break;
                    ar.release(); ar = null;
                    Thread.sleep(300);
                }
                if (ar == null) { if (!z.stop) z.blad = "mikrofon się nie otworzył"; return; }
                if (mik.urz != null) ar.setPreferredDevice(mik.urz);
                ar.startRecording();
                z.t0 = System.currentTimeMillis(); z.cpu0 = android.os.Process.getElapsedCpuTime();
                z.gotowaMs = z.t0;
                short[] b = new short[mik.hz * mik.kanaly / 10];
                short[] mono = new short[mik.hz / 10];
                String ost = "";
                while (!z.stop) {
                    int n = ar.read(b, 0, b.length);
                    if (n < 0) { z.blad = "odczyt mikrofonu " + n; break; }
                    if (n == 0) continue;
                    int k = n / mik.kanaly;
                    long suma = 0;
                    for (int i = 0; i < k; i++) { int v = mik.kanaly == 1 ? b[i] : (b[2 * i] + b[2 * i + 1]) / 2; mono[i] = (short) v; suma += Math.abs(v); }
                    z.poziom = k == 0 ? 0 : (int) (suma / k);
                    long t = System.nanoTime();
                    boolean koniec = r.acceptWaveForm(mono, k);
                    String tx = tekst(koniec ? r.getResult() : r.getPartialResult(), koniec ? "text" : "partial");
                    z.liczenieNs += System.nanoTime() - t;
                    z.dzwiekMs += k * 1000L / mik.hz;
                    if (tx.isEmpty() || !koniec && tx.equals(ost)) { if (koniec) ost = ""; continue; }
                    ost = koniec ? "" : tx;
                    final String w = tx; final boolean kon = koniec;
                    H.post(() -> { if (!z.stop) s.uslyszal(w, kon); });
                }
            } catch (Throwable t) { z.blad = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage()); }
            finally {
                if (z.blad != null) Sterowanie.log("  MOWA BEZ INTERNETU: " + z.blad);
                if (ar != null) try { ar.stop(); } catch (Throwable ignored) { }
                if (ar != null) ar.release();
                if (r != null) r.close();
            }
        }, "mowa").start();
        return z;
    }

    interface Miernik { void poziom(int p); }
    interface Koniec { boolean juz(); }

    /** Jedno nagranie (mono) – najpierw nagrywa, liczy potem, więc wolny procesor niczego nie ucina. null = mikrofon zajęty. */
    static short[] nagraj(int zrodlo, int hz, int ms, Miernik m, Koniec k) throws InterruptedException {
        AudioRecord ar = null;
        try {
            int min = AudioRecord.getMinBufferSize(hz, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            for (int i = 0; i < 5; i++) {
                ar = new AudioRecord(zrodlo, hz, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, hz * 2));
                if (ar.getState() == AudioRecord.STATE_INITIALIZED) break;
                ar.release(); ar = null; Thread.sleep(300);
            }
            if (ar == null) return null;
            ar.startRecording();
            short[] w = new short[hz * ms / 1000];
            int n = 0;
            long t0 = System.currentTimeMillis();
            while (n < w.length && System.currentTimeMillis() - t0 < ms + 2000 && !k.juz()) {
                int r = ar.read(w, n, Math.min(hz / 10, w.length - n));
                if (r < 0) return null;
                long s = 0; for (int i = n; i < n + r; i++) s += Math.abs(w[i]);
                if (r > 0) m.poziom((int) (s / r));
                n += r;
            }
            return n == 0 ? null : java.util.Arrays.copyOf(w, n);
        } catch (InterruptedException e) { throw e; }
        catch (Throwable t) { Sterowanie.log("  nagranie: " + t); return null; }
        finally { if (ar != null) { try { ar.stop(); } catch (Throwable ignored) { } ar.release(); } }
    }

    /** Dowolna mowa z nagrania. */
    static String rozpoznaj(Context c, short[] d, int hz) throws Exception {
        try (org.vosk.Recognizer r = new org.vosk.Recognizer(model(c.getApplicationContext()), hz)) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < d.length; i += 4000) {
                short[] x = java.util.Arrays.copyOfRange(d, i, Math.min(d.length, i + 4000));
                if (r.acceptWaveForm(x, x.length)) s.append(tekst(r.getResult(), "text")).append(' ');
            }
            return s.append(tekst(r.getFinalResult(), "text")).toString().replaceAll("\\s+", " ").trim();
        }
    }

    static String tekst(String json, String pole) {
        try { return new JSONObject(json).optString(pole).replace("[unk]", " ").replaceAll("\\s+", " ").trim(); } catch (Throwable t) { return ""; }
    }

    // ================================================================== dopasowanie
    static String bezOgonkow(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** 0…1: jak bardzo słowo z rozpoznania (odmienione: „Anny”) przypomina słowo z kontaktu („Anna”) – koniec liczy się mniej. */
    static double podobne(String a, String b) {
        int n = Math.max(a.length(), b.length());
        if (n == 0) return 0;
        String x = a, y = b;
        if (a.length() > 3 && b.length() > 3) {   // porównujemy tematy słów
            int k = Math.max(2, Math.min(a.length(), b.length()) - 1);
            x = a.substring(0, Math.min(a.length(), k)); y = b.substring(0, Math.min(b.length(), k));
        }
        int m = Math.max(x.length(), y.length());
        return 1.0 - odleglosc(x, y) / (double) m - (Math.abs(a.length() - b.length()) > 3 ? 0.1 : 0);
    }

    private static int odleglosc(String a, String b) {
        int[] p = new int[b.length() + 1];
        for (int j = 0; j < p.length; j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int l = p[0]; p[0] = i;
            for (int j = 1; j <= b.length(); j++) { int t = p[j]; p[j] = Math.min(Math.min(p[j], p[j - 1]) + 1, l + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); l = t; }
        }
        return p[b.length()];
    }

    /** Numer najlepiej pasującego kontaktu do „zadzwoń do …”; -1, gdy żaden nie pasuje wystarczająco. */
    static int kontakt(String mowa, List<String> nazwy) {
        String m = bezOgonkow(mowa).replaceFirst("^.*?zadzwon (do )?", "");
        if (m.isEmpty()) return -1;
        String[] s = m.split(" ");
        int naj = -1; double w = 0.6;
        for (int i = 0; i < nazwy.size(); i++) {
            String b = bezOgonkow(nazwy.get(i));
            if (b.isEmpty()) continue;
            String[] t = b.split(" ");
            double suma = 0;
            for (String x : t) { double q = 0; for (String y : s) q = Math.max(q, podobne(y, x)); suma += q; }
            double oc = suma / t.length - 0.12 * Math.max(0, s.length - t.length);
            if (oc > w) { w = oc; naj = i; }
        }
        return naj;
    }
}
