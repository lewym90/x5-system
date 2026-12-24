package pl.lewym90.x5;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

/**
 * Czekanie na „Hej BMW” (od 1.25): dostaje dźwięk 16 kHz po 0,1 s. Gdy w aucie nic nie wystaje ponad szum, rozpoznawanie stoi i nie zajmuje procesora;
 * rusza dopiero z głosem, z zapasem ostatnich 0,6 s, żeby nie uciąć „hej”. Słowa wokół hasła są po to, żeby zwykła rozmowa nie udawała „Hej BMW”.
 */
final class HasloTor implements AutoCloseable {
    static final String GRAM = "[\"hej be em wu\",\"hej bmw\",\"hej\",\"be em wu\",\"nie\",\"tak\",\"no\",\"jest\",\"byłem\",\"będę\",\"temu\",\"[unk]\"]";
    private static final int ZAPAS = 6, TRZYMAJ = 12;
    private final Recognizer r;
    private final java.util.ArrayDeque<short[]> zapas = new java.util.ArrayDeque<>();
    private double tlo = -1; private int glos = 0, wZdaniu = 0;
    long kawalkow, liczonych, liczenieNs; double pewnosc; String ostatnio = "";

    HasloTor(Model m) throws java.io.IOException { r = new Recognizer(m, 16000, GRAM); r.setWords(true); }

    private static double energia(short[] x) { double s = 0; for (int i = 1; i < x.length; i++) { double d = x[i] - .95 * x[i - 1]; s += d * d; } return Math.sqrt(s / x.length) + 1; }

    /** true = padło „Hej BMW”. */
    boolean daj(short[] x) throws Exception {
        kawalkow++;
        double e = energia(x);
        if (tlo < 0) tlo = e;
        boolean glosno = e > tlo * 1.35;
        tlo = e < tlo ? .7 * tlo + .3 * e : tlo * 1.006 + .0005 * e;      // w dół szybko, w górę ok. 6% na sekundę
        if (glosno) glos = TRZYMAJ; else if (glos > 0) glos--;
        if (glos == 0) {
            if (wZdaniu > 0) { r.reset(); wZdaniu = 0; }
            zapas.add(x.clone()); if (zapas.size() > ZAPAS) zapas.poll();
            return false;
        }
        long t = System.nanoTime();
        try {
            while (!zapas.isEmpty()) { short[] z = zapas.poll(); r.acceptWaveForm(z, z.length); }
            liczonych++; wZdaniu++;
            boolean koniec = r.acceptWaveForm(x, x.length);
            if (koniec) { wZdaniu = 0; return sprawdz(r.getResult()); }
            if (new JSONObject(r.getPartialResult()).optString("partial").matches("(.* )?hej (be em wu|bmw)")) {
                // jeszcze 0,2 s ciszy, żeby ostatnia głoska weszła cała, i liczymy pewność
                short[] c = new short[3200]; r.acceptWaveForm(c, c.length); boolean ok = sprawdz(r.getFinalResult()); r.reset(); wZdaniu = 0;
                return ok;
            }
            if (wZdaniu > 150) { r.reset(); wZdaniu = 0; }                   // muzyka bez przerw: co 15 s od nowa, żeby pamięć nie rosła
            return false;
        } finally { liczenieNs += System.nanoTime() - t; }
    }

    private boolean sprawdz(String json) throws Exception {
        JSONArray a = new JSONObject(json).optJSONArray("result"); if (a == null) return false;
        for (int i = 0; i + 1 < a.length(); i++) {
            if (!a.getJSONObject(i).getString("word").equals("hej")) continue;
            int k = a.getJSONObject(i + 1).getString("word").equals("bmw") ? 1 : 3;
            if (i + k >= a.length() || k == 3 && !(a.getJSONObject(i + 1).getString("word") + a.getJSONObject(i + 2).getString("word") + a.getJSONObject(i + 3).getString("word")).equals("beemwu")) continue;
            pewnosc = 1; double sr = 0; for (int j = i; j <= i + k; j++) { double p = a.getJSONObject(j).optDouble("conf", 0); pewnosc = Math.min(pewnosc, p); sr += p / (k + 1); }
            double dl = a.getJSONObject(i + k).optDouble("end") - a.getJSONObject(i + 1).optDouble("start"), przerwa = a.getJSONObject(i + 1).optDouble("start") - a.getJSONObject(i).optDouble("end");
            ostatnio = String.format(java.util.Locale.ROOT, "%s, pewność %.2f (średnia %.2f), „BMW” %.2f s, przerwa %.2f s", k == 1 ? "bmw" : "be em wu", pewnosc, sr, dl, przerwa);
            if (sr >= PROG && dl >= .3 && dl < 1.3 && przerwa < .6) return true;
        }
        return false;
    }
    static final double PROG = .6;

    /** Ile procent czasu liczyło rozpoznawanie. */
    int obciazenie() { return kawalkow == 0 ? 0 : (int) (liczenieNs / 1_000_000 / kawalkow); }

    @Override public void close() { r.close(); }
}
