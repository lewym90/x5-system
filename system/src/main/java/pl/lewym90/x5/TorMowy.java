package pl.lewym90.x5;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.util.concurrent.LinkedBlockingQueue;

/**
 * Jeden tor rozpoznawania (od 1.21): dźwięk 16 kHz → (opcjonalnie filtr szumu) → słownik poleceń. Liczy w swoim wątku już w trakcie mówienia,
 * dlatego odpowiedź jest zaraz po ostatnim słowie. X5 puszcza dwa tory naraz – surowy i oczyszczony – i bierze pewniejszy.
 */
final class TorMowy extends Thread {
    static final class Wynik {
        String tekst = ""; double pewnoscSlow; Polecenia.Wynik polecenie = new Polecenia.Wynik(); boolean oczyszczony, dowolna; Boolean zgoda; long liczenieMs; String blad;
        double ocena() { return polecenie.id == null ? 0 : polecenie.pewnosc * pewnoscSlow * (oczyszczony ? 1.05 : 1); }
        /** Poniżej tego X5 prosi o powtórzenie zamiast zgadywać. */
        boolean pewny() { return zgoda != null ? zgoda : polecenie.id != null && !polecenie.remis && ocena() >= 0.7; }
        @Override public String toString() { return (dowolna ? "dyktowanie" : oczyszczony ? "oczyszczony" : "surowy") + " „" + tekst + "” → " + polecenie + ", słowa " + Math.round(pewnoscSlow * 100) + "%, ocena " + Math.round(ocena() * 100) + ", liczenie " + liczenieMs + " ms" + (blad == null ? "" : ", BŁĄD " + blad); }
    }

    /** Kierowca skończył: coś powiedział, od 0,9 s nie dochodzą nowe słowa i głos opadł do szumu. Pytany co 100 ms. */
    static final class KoniecZdania {
        private int glosno = 0, bezZmian = 0; String ost = "";
        boolean juz(String t, float nadSzumem) {
            if (nadSzumem > 2f) glosno++;
            if (t.equals(ost)) bezZmian++; else { bezZmian = 0; ost = t; }
            return glosno >= 2 && !t.isEmpty() && bezZmian >= 9 && nadSzumem < 2.5f;
        }
    }

    private static final float[] KONIEC = new float[0];
    private final LinkedBlockingQueue<float[]> kolejka = new LinkedBlockingQueue<>();
    private final Model model; private final Polecenia pol; private final String gram;
    private final Wynik w = new Wynik();
    final Odszum filtr;
    volatile String czesciowy = "";

    TorMowy(Model m, Polecenia p, boolean oczyszczony) { super(oczyszczony ? "mowa-czysty" : "mowa-surowy"); model = m; pol = p; gram = p == null ? null : p.gramatyka; w.oczyszczony = oczyszczony; filtr = oczyszczony ? new Odszum() : null; }

    /** Inny słownik niż polecenia (nazwiska, ulice); null = dowolna mowa. */
    TorMowy(Model m, String gramatyka, boolean oczyszczony) { super("mowa-nazwy"); model = m; pol = null; gram = gramatyka; w.oczyszczony = oczyszczony; filtr = oczyszczony ? new Odszum() : null; }

    /** Dyktowanie: dowolne słowa zamiast listy, a znaczenie i tak z poleceń. Luźne zdania słyszy lepiej niż lista, w hałasie gorzej – dlatego głosują razem (Rozum). */
    static TorMowy dyktowanie(Model m, Polecenia p) { return new TorMowy(m, p, p, null); }
    private TorMowy(Model m, Polecenia p, Polecenia znaczenie, String g) { super("mowa-dowolna"); model = m; pol = znaczenie; gram = g; w.oczyszczony = true; w.dowolna = true; filtr = new Odszum(); }

    /** Już niepotrzebny: kończy bez liczenia reszty. */
    void porzuc() { porzucony = true; kolejka.clear(); kolejka.add(KONIEC); }
    private volatile boolean porzucony = false;
    /** Wynik, jeśli zdąży; null = nie zdążył. */
    Wynik koniec(long ms) throws InterruptedException { kolejka.add(KONIEC); join(ms); if (isAlive()) { porzuc(); return null; } return w; }

    void daj(float[] x) { kolejka.add(x); }

    Wynik koniec() throws InterruptedException { kolejka.add(KONIEC); join(); return w; }

    @Override public void run() {
        StringBuilder t = new StringBuilder();
        double[] pew = new double[2];
        try (Recognizer r = gram == null ? new Recognizer(model, 16000) : new Recognizer(model, 16000, gram)) {
            r.setWords(true);
            for (float[] x; (x = kolejka.take()) != KONIEC && !porzucony; ) {
                long n0 = System.nanoTime();
                float[] y = x.clone();
                if (filtr != null) filtr.licz(y, y.length);
                short[] s = new short[y.length];
                for (int i = 0; i < s.length; i++) s[i] = (short) Math.max(-32767, Math.min(32767, y[i]));
                if (r.acceptWaveForm(s, s.length)) { dodaj(r.getResult(), t, pew); czesciowy = t.toString().trim(); }
                else czesciowy = (t + " " + new JSONObject(r.getPartialResult()).optString("partial").replace("[unk]", " ")).replaceAll("\\s+", " ").trim();
                w.liczenieMs += (System.nanoTime() - n0) / 1_000_000;
            }
            if (porzucony) return;
            dodaj(r.getFinalResult(), t, pew);
            w.tekst = t.toString().trim();
            w.pewnoscSlow = pew[1] == 0 ? 0 : pew[0] / pew[1];
            if (pol != null) w.polecenie = pol.rozumiej(w.tekst);
        } catch (Throwable e) { w.blad = e.getClass().getSimpleName() + " " + e.getMessage(); }
    }

    private static void dodaj(String json, StringBuilder t, double[] pew) throws Exception {
        JSONArray a = new JSONObject(json).optJSONArray("result");
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.getString("word").equals("[unk]")) continue;
            if (t.length() > 0) t.append(' ');
            t.append(o.getString("word")); pew[0] += o.optDouble("conf", 1); pew[1]++;
        }
    }

    static Wynik lepszy(Wynik a, Wynik b) { return b.ocena() > a.ocena() ? b : a; }

    /** To samo nagranie z innym słownikiem: {surowy, oczyszczony}. */
    static Wynik[] nazwy(Model m, String gram, float[] x) throws InterruptedException {
        TorMowy a = new TorMowy(m, gram, false), b = new TorMowy(m, gram, true);
        a.start(); b.start();
        for (int i = 0; i < x.length; i += 1600) { float[] k = java.util.Arrays.copyOfRange(x, i, Math.min(x.length, i + 1600)); a.daj(k); b.daj(k); }
        return new Wynik[] { a.koniec(), b.koniec() };
    }

    /** Całe nagranie naraz (np. z drugiego kanału mikrofonu). */
    static Wynik policz(Model m, Polecenia p, float[] x) throws InterruptedException {
        TorMowy a = new TorMowy(m, p, false), b = new TorMowy(m, p, true);
        a.start(); b.start();
        for (int i = 0; i < x.length; i += 1600) { float[] k = java.util.Arrays.copyOfRange(x, i, Math.min(x.length, i + 1600)); a.daj(k); b.daj(k); }
        return lepszy(a.koniec(), b.koniec());
    }
}
