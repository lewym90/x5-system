package pl.lewym90.x5;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.os.PowerManager;
import android.os.Process;

/**
 * „Hej BMW” (od 1.25): czuwanie z mikrofonem tylko wtedy, gdy X5 jest na ekranie, ekran świeci, nikt nie rozmawia i nie trwa test ani polecenie.
 * Dźwięk żyje w pamięci przez chwilę i nigdzie się nie zapisuje. Wątek ma niski priorytet – nawigacja i muzyka idą pierwsze.
 */
final class Haslo {
    static final String P_WL = "asystent_haslo";
    private static volatile Watek watek;
    static volatile String blad = ""; static int uslyszane = 0; static volatile int obciazenie = 0;
    private static long bladKiedy = 0;
    private Haslo() { }

    static boolean wlaczone(Context c) { return Motyw.prefs(c).getBoolean(P_WL, true); }
    static boolean mikrofon(Context c) { return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    static boolean gotowe(Context c) { return Mowa.jest(c) && mikrofon(c); }

    private static boolean wolno(Glowna g) {
        if (!wlaczone(g) || !gotowe(g) || !g.naWierzchu() || Asystent.zajety() || g.rozmowa() || Rozmowa.stan != Rozmowa.BRAK || Rozmowa.kamera) return false;
        if (g.biezacy.equals("sprawdzian") || Sprawdzian.czesc >= 0 || g.biezacy.equals("kierownica") || RadioFm.szuka) return false;
        if (System.currentTimeMillis() - bladKiedy < 30_000) return false;
        PowerManager p = (PowerManager) g.getSystemService(Context.POWER_SERVICE);
        return p == null || p.isInteractive();
    }

    /** Co sekundę i przy każdej zmianie ekranu. */
    static void sprawdz(Glowna g) {
        if (Mowa.TEST) return;
        boolean ma = wolno(g); Watek w = watek;
        if (!ma) { stop(); return; }
        if (w != null && w.isAlive()) return;
        watek = w = new Watek(g.getApplicationContext()); w.start();
    }

    static void stop() { Watek w = watek; watek = null; if (w != null) w.stop = true; }

    /** Czeka, aż mikrofon będzie wolny (nie na wątku ekranu). */
    static void oddaj() throws InterruptedException { Watek w = watek; stop(); if (w != null) w.join(800); }

    static boolean slucha() { Watek w = watek; return w != null && w.isAlive() && w.nadaje; }

    private static final class Watek extends Thread {
        private final Context c; volatile boolean stop, nadaje;
        Watek(Context c) { super("x5-hej-bmw"); this.c = c; }
        @Override public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            AudioRecord ar = null; HasloTor t = null;
            try {
                org.vosk.Model m = Mowa.model(c);
                if (stop) return;
                t = new HasloTor(m);
                int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                for (int i = 0; i < 4 && ar == null && !stop; i++) {
                    ar = new AudioRecord(Motyw.prefs(c).getInt(Sluch.P_ZRODLO, 1), 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16000 * 2 * 3));   // 3 s zapasu, gdy radio jest zajęte
                    if (ar.getState() != AudioRecord.STATE_INITIALIZED) { ar.release(); ar = null; Thread.sleep(400); }
                }
                if (ar == null) { if (!stop) blad("mikrofon się nie otworzył"); return; }
                ar.startRecording();
                short[] b = new short[1600]; int zera = 0;
                while (!stop) {
                    int jest = 0;
                    while (jest < b.length && !stop) { int n = ar.read(b, jest, b.length - jest); if (n < 0) { blad("mikrofon przestał nadawać (" + n + ")"); return; } jest += n; }
                    if (stop) return;
                    nadaje = true;
                    if (b[0] == 0 && b[799] == 0 && b[1599] == 0 && b[333] == 0) { if (++zera == 100) { blad("mikrofon nadaje ciszę"); return; } } else zera = 0;
                    boolean ok = t.daj(b);
                    if (t.kawalkow % 300 == 0) obciazenie = t.obciazenie();
                    if (ok) {
                        uslyszane++; Asystent.log("„Hej BMW”: " + t.ostatnio + ", liczenie " + t.obciazenie() + "% czasu");
                        stop = true; if (watek == this) watek = null;
                        try { ar.stop(); } catch (Throwable ignored) { } ar.release(); ar = null;
                        Mowa.H.post(() -> { Glowna g = Glowna.ja; if (g != null && g.naWierzchu()) Asystent.zacznij(g, "hasło"); });
                        return;
                    }
                }
            } catch (InterruptedException ignored) {
            } catch (Throwable e) { blad(e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage())); }
            finally { nadaje = false; if (ar != null) { try { ar.stop(); } catch (Throwable ignored) { } ar.release(); } if (t != null) t.close(); }
        }
        private void blad(String s) { blad = s; bladKiedy = System.currentTimeMillis(); Asystent.log("czuwanie: " + s); }
    }
}
