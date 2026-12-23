package pl.lewym90.x5;

/**
 * Filtr stałego szumu (dmuchawa, silnik, opony) – od 1.21. Uczy się szumu z pierwszej pół sekundy, gdy kierowca jeszcze nie mówi,
 * i potem na bieżąco. Pracuje na próbkach 16 kHz, kawałek po kawałku; opóźnienie 24 ms.
 * Wzór algorytmu i pomiary: narzedzia/mowa/ocena.py.
 */
final class Odszum {
    private static final int N = 512, H = 128, K = N / 2 + 1, HIST = 190;
    private static final float SILA = 1.5f * 1.6f, DOL = 0.15f * 0.15f;
    static final int NAUKA = 60;                                   // ramek po 8 ms
    private static final float[] OKNO = new float[N], CO = new float[N / 2], SI = new float[N / 2];
    static {
        for (int i = 0; i < N; i++) OKNO[i] = (float) Math.sqrt(0.5 - 0.5 * Math.cos(2 * Math.PI * i / N));
        for (int i = 0; i < N / 2; i++) { CO[i] = (float) Math.cos(2 * Math.PI * i / N); SI[i] = (float) -Math.sin(2 * Math.PI * i / N); }
    }

    private final float[] wej = new float[N], wyj = new float[N], re = new float[N], im = new float[N];
    private final float[] p = new float[K], s = new float[K], gl = new float[K], g0 = new float[K], g = new float[K], gp = new float[K];
    private final float[] szum = new float[K], min = new float[K];
    private final float[][] hist = new float[HIST][K];
    private int jest = 0, ramka = 0;
    /** Ile razy głośniej niż szum jest teraz w paśmie głosu (wygładzone). */
    volatile float nadSzumem = 1;

    /** Oczyszcza n próbek z x (w miejscu). */
    void licz(float[] x, int n) {
        for (int i = 0; i < n; i++) {
            wej[N - H + jest] = x[i];
            x[i] = wyj[jest] / (N / H / 2f);
            if (++jest == H) { ramka(); jest = 0; }
        }
    }

    private void ramka() {
        for (int i = 0; i < N; i++) { re[i] = wej[i] * OKNO[i]; im[i] = 0; }
        fft(re, im);
        for (int k = 0; k < K; k++) p[k] = re[k] * re[k] + im[k] * im[k];
        for (int k = 0; k < K; k++) s[k] = .5f * p[k] + .25f * (k > 0 ? p[k - 1] : 0) + .25f * (k < K - 1 ? p[k + 1] : 0);
        ramka++;
        if (ramka == 1) { System.arraycopy(s, 0, szum, 0, K); System.arraycopy(s, 0, gl, 0, K); }
        for (int k = 0; k < K; k++) gl[k] = .8f * gl[k] + .2f * s[k];
        if (ramka <= NAUKA) for (int k = 0; k < K; k++) szum[k] += (s[k] - szum[k]) / ramka;
        else {
            int h = ramka - NAUKA - 1;
            System.arraycopy(gl, 0, hist[h % HIST], 0, K);
            if (ramka % 8 == 0 && h + 1 > 100) {
                int ile = Math.min(h + 1, HIST);
                System.arraycopy(hist[0], 0, min, 0, K);
                for (int i = 1; i < ile; i++) { float[] w = hist[i]; for (int k = 0; k < K; k++) if (w[k] < min[k]) min[k] = w[k]; }
                for (int k = 0; k < K; k++) {
                    float cel = min[k] * 1.7f, n = szum[k];
                    szum[k] = cel > n ? .9f * n + .1f * Math.min(cel, n * 3) : .8f * n + .2f * Math.max(cel, n * .5f);
                }
            }
        }
        double a = 0, b = 0;
        for (int k = 10; k < 110; k++) { a += s[k]; b += szum[k]; }        // 300–3400 Hz
        nadSzumem = .7f * nadSzumem + .3f * (float) (a / Math.max(1e-3, b));
        for (int k = 0; k < K; k++) g0[k] = (float) Math.sqrt(Math.max(1 - SILA * szum[k] / Math.max(s[k], 1e-9f), DOL));
        for (int k = 0; k < K; k++) {
            float q = .5f * g0[k] + .25f * (k > 0 ? g0[k - 1] : 0) + .25f * (k < K - 1 ? g0[k + 1] : 0);
            if (ramka > 1) q = q > gp[k] ? .3f * gp[k] + .7f * q : .6f * gp[k] + .4f * q;
            g[k] = q;
        }
        System.arraycopy(g, 0, gp, 0, K);
        for (int k = 0; k < K; k++) {
            float w = k < 4 ? 0 : g[k];
            re[k] *= w; im[k] *= w;
            if (k > 0 && k < N / 2) { re[N - k] = re[k]; im[N - k] = -im[k]; }
        }
        for (int i = 0; i < N; i++) im[i] = -im[i];                         // odwrotna przez sprzężenie
        fft(re, im);
        System.arraycopy(wyj, H, wyj, 0, N - H);
        for (int i = N - H; i < N; i++) wyj[i] = 0;
        for (int i = 0; i < N; i++) wyj[i] += re[i] / N * OKNO[i];
        System.arraycopy(wej, H, wej, 0, N - H);
    }

    private static void fft(float[] a, float[] b) {
        for (int i = 1, j = 0; i < N; i++) {
            int bit = N >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { float t = a[i]; a[i] = a[j]; a[j] = t; t = b[i]; b[i] = b[j]; b[j] = t; }
        }
        for (int d = 2; d <= N; d <<= 1) {
            int h = d / 2, kr = N / d;
            for (int i = 0; i < N; i += d) for (int k = 0; k < h; k++) {
                float c = CO[k * kr], s = SI[k * kr];
                int u = i + k, v = u + h;
                float x = a[v] * c - b[v] * s, y = a[v] * s + b[v] * c;
                a[v] = a[u] - x; b[v] = b[u] - y; a[u] += x; b[u] += y;
            }
        }
    }
}
