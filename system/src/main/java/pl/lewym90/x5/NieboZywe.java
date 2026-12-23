package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Żywe niebo ekranu Pogoda (od 1.18). Widok gór i jeziora jest gotowym obrazem (assets/niebo, policzonym własnym programem),
 * a radio rysuje na nim tylko ruch: krople spływające po szybie, smugi deszczu, płatki, błyskawice, mgłę, migotanie gwiazd
 * i kołysanie odbicia w wodzie. Około 30 klatek na sekundę i tylko wtedy, gdy ekran jest widoczny.
 */
final class NieboZywe extends View {
    static final int W = 1280, HP = 720, BRZEG = 405;
    /** Tylko do zrzutów w testach: stały czas zamiast zegara (ms); −1 = normalnie. */
    static long stalyCzas = -1;

    private final Glowna g;
    final String scena;
    final Bitmap tlo;
    private volatile Bitmap blysk1, blysk2;
    private final Paint pb = new Paint(Paint.FILTER_BITMAP_FLAG), p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long start = SystemClock.uptimeMillis();
    private final Random los = new Random(7);
    private final Rect rs = new Rect(), rd = new Rect();
    private final RectF rf = new RectF();
    private final boolean deszcz, burza, snieg, mgla, gwiazdy, lod, woda;

    static Bitmap obraz(Context c, String n) {
        try (InputStream in = c.getAssets().open("niebo/" + n + ".webp")) { return BitmapFactory.decodeStream(in); }
        catch (Throwable t) { return null; }
    }

    NieboZywe(Glowna g, String scena, boolean szron) {
        super(g);
        this.g = g; this.scena = scena;
        burza = scena.equals("burza");
        deszcz = burza || scena.startsWith("deszcz");
        snieg = scena.startsWith("snieg");
        mgla = scena.startsWith("mgla");
        lod = scena.equals("slisko");
        gwiazdy = scena.equals("czysta-noc") || scena.equals("chmury-noc");
        woda = !snieg && !lod && !szron && !deszcz;
        Bitmap b = obraz(g, burza ? "burza0" : scena);
        if (b == null) { b = Bitmap.createBitmap(W, HP, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF2A3A52); }
        if (szron) {   // szron raz na zawsze w obraz – bez drugiej dużej warstwy przy każdej klatce
            Bitmap s = obraz(g, "szron");
            if (s != null) { Bitmap m = b.copy(Bitmap.Config.ARGB_8888, true); new Canvas(m).drawBitmap(s, null, new Rect(0, 0, W, HP), pb); b = m; s.recycle(); }
        }
        tlo = b;
        if (burza) new Thread(() -> { blysk1 = obraz(g, "burza"); blysk2 = obraz(g, "burza2"); }, "x5-blysk").start();
        if (deszcz) krople();
        if (snieg) platki();
        if (gwiazdy || lod) iskry();
        if (mgla) pasma();
    }

    // ================================================================== płynność
    /** Do raportu i do oszczędzania: średni odstęp klatek (ms); gdy radio nie nadąża, niebo rusza się skromniej. */
    static volatile float odstep = 0; static volatile String odstepSceny = ""; static volatile boolean oszczednie = false;
    private long ostKl = 0, sumaKl = 0; private int ileKl = 0;
    private void zmierz() {
        long n = SystemClock.uptimeMillis(), d = n - ostKl;
        if (ostKl > 0 && d < 1000) { sumaKl += d; ileKl++; }
        ostKl = n;
        if (ileKl < 90) return;
        odstep = sumaKl / (float) ileKl; odstepSceny = scena; sumaKl = ileKl = 0;
        if (odstep > 62) oszczednie = true;   // poniżej 16 klatek na sekundę
    }
    static String raport() {
        return "\n=== POGODA (od 1.18) ===\nNiebo: " + (odstep == 0 ? "ekran Pogoda jeszcze nie był otwarty dłużej" : String.format(java.util.Locale.ROOT, "%.0f klatek/s (%s)", 1000 / odstep, odstepSceny) + (oszczednie ? ", tryb oszczędny" : "")) + "\n";
    }

    // ================================================================== klatka
    @Override protected void onDraw(Canvas c) {
        long t = stalyCzas >= 0 ? stalyCzas : SystemClock.uptimeMillis() - start;
        rd.set(0, 0, W, HP);
        pb.setAlpha(255);
        c.drawBitmap(tlo, null, rd, pb);
        if (woda && !oszczednie) fala(c, t);
        if (burza) blyskawica(c, t);
        if (gwiazdy || lod) rysujIskry(c, t);
        if (gwiazdy) spadajaca(c, t);
        if (mgla) rysujMgle(c, t);
        if (snieg) rysujSnieg(c, t);
        if (deszcz) { rysujSmugi(c, t); rysujKrople(c, t); }
        if (stalyCzas < 0 && isShown() && g.naWierzchu) { zmierz(); postInvalidateDelayed(oszczednie ? 60 : 26); }
    }

    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) invalidate(); }

    /** Odbicie w wodzie kołysze się: paski obrazu przesunięte o 1–4 px, przy brzegu spokojnie, bliżej mocniej. */
    private void fala(Canvas c, long t) {
        for (int y = BRZEG + 6; y < 476; y += 3) {
            float d = (y - BRZEG) / 70f, x = (float) (Math.sin(t * 0.0011 + y * 0.31) + Math.sin(t * 0.0017 - y * 0.17) * 0.6) * (0.5f + 2.2f * d);
            rs.set(4, y, W - 4, y + 3);
            rf.set(4 + x, y, W - 4 + x, y + 3);
            c.drawBitmap(tlo, rs, rf, pb);
        }
    }

    // ================================================================== burza
    private long blyskOd = 500; private boolean drugi;
    private void blyskawica(Canvas c, long t) {
        long d = t - blyskOd;
        if (d > 900) { blyskOd = t + 7000 + los.nextInt(9000); drugi = !drugi; return; }
        if (d < 0) return;
        float a = d < 50 ? d / 50f : d < 120 ? 1f - 0.65f * (d - 50) / 70f : d < 170 ? 0.35f + 0.65f * (d - 120) / 50f : Math.max(0, 1f - (d - 170) / 700f);
        Bitmap b = drugi ? blysk2 : blysk1;
        if (b == null) return;
        pb.setAlpha(Math.round(255 * a * a));
        rd.set(0, 0, W, HP);
        c.drawBitmap(b, null, rd, pb);
        pb.setAlpha(255);
    }

    // ================================================================== deszcz
    private static final int[] ILE = { 120, 64, 26 };
    private static final float[] DL = { 26, 44, 66 }, V = { 0.95f, 1.35f, 1.9f }, GR = { 1f, 1.5f, 2.4f };
    private float[][] smugi;
    private static final class Kropla { float x, y, k; Rect z; int prze; Bitmap wlasna; float vy; long od; int szer, wys; float ox, oy; }
    private final List<Kropla> krople = new ArrayList<>();
    private Bitmap atlas;
    private int[] male;                       // obraz w połowie rozmiaru – do załamania światła w kroplach
    private static final int MW = 640, MH = 360;
    private final List<Kropla> splywa = new ArrayList<>();
    private long nastepna = 900, poprzednia = 0;

    private void krople() {
        smugi = new float[3][];
        for (int w = 0; w < 3; w++) { smugi[w] = new float[ILE[w] * 3]; for (int i = 0; i < smugi[w].length; i++) smugi[w][i] = los.nextFloat(); }
        Bitmap m = Bitmap.createScaledBitmap(tlo, MW, MH, true);
        male = new int[MW * MH];
        m.getPixels(male, 0, MW, 0, 0, MW, MH);
        m.recycle();
        // wszystkie nieruchome krople w jednym obrazku (atlasie) – karta graficzna rysuje je jednym ruchem
        int aw = 512, ah = 512, x = 0, y = 0, rz = 0;
        atlas = Bitmap.createBitmap(aw, ah, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 210; i++) {
            float k = Math.min(19, 2f + (float) (3.0 * (Math.pow(1 - los.nextFloat(), -1 / 2.2) - 1)) * 1.5f);
            Kropla o = nowa(los.nextFloat() * W, los.nextFloat() * 480, k);
            if (x + o.szer > aw) { x = 0; y += rz; rz = 0; }
            if (y + o.wys > ah) break;
            atlas.setPixels(piksele(o), 0, o.szer, x, y, o.szer, o.wys);
            o.z = new Rect(x, y, x + o.szer, y + o.wys);
            x += o.szer; rz = Math.max(rz, o.wys);
            krople.add(o);
        }
    }

    private Kropla nowa(float x, float y, float k) {
        Kropla o = new Kropla();
        o.x = x; o.y = y; o.k = k;
        o.szer = (int) (k * 3f) + 6; o.wys = (int) (k * 3.5f) + 8; o.ox = o.szer / 2f; o.oy = o.wys * 0.46f;
        return o;
    }

    /** Kropla jak soczewka: odwrócony obraz za szybą, ciemniejszy brzeg u góry, błysk światła i cień pod spodem. */
    private int[] piksele(Kropla o) {
        int[] w = new int[o.szer * o.wys];
        float k = o.k, ug = k * 6.5f + 34;
        for (int j = 0; j < o.wys; j++) for (int i = 0; i < o.szer; i++) {
            float u = (i + 0.5f - o.ox) / k, v = (j + 0.5f - o.oy) / (k * 1.16f);
            float r = (float) Math.sqrt(u * u + v * v);
            if (r > 1.6f) continue;
            float q = r;
            if (k > 4) { double f = Math.atan2(v, u); q = r / (float) (1 + .07 * Math.sin(3 * f + o.x) + .05 * Math.sin(5 * f + o.y)); }
            if (v < 0) q *= 1 - .10f * v;
            float s = Math.max(0, Math.min(1, (1.02f - q) * k * .8f));
            float cien = v > -.35f ? .26f * Math.max(0, Math.min(1, 1 - (q - 1) / .38f)) * Math.min(1, v + .35f) : 0;
            if (s <= 0) { if (cien > 0.01f) w[j * o.szer + i] = Math.round(cien * 255) << 24; continue; }
            float gg = Math.min(1, q), roz = ug * (.35f + .65f * gg);
            int px = Math.max(0, Math.min(MW - 1, (int) ((o.x - u * roz) / 2))), py = Math.max(0, Math.min((int) (HP * .92f / 2), (int) ((o.y - v * roz) / 2)));
            int kol = male[py * MW + px];
            float kr = Math.max(0, (gg - .72f) / .28f); kr = kr * kr * (.35f + .65f * Math.max(0, Math.min(1, -v + .15f)));
            float a1 = (u + .36f) / .20f, a2 = (v + .44f) / .15f, a3 = (gg - .80f) / .10f;
            float bl = (float) (Math.exp(-(a1 * a1 + a2 * a2)) + Math.exp(-a3 * a3) * Math.max(0, Math.min(1, v - .1f)) * .42) * (k > 3.2f ? 1 : .5f) * 158;
            float m = 1.12f * (1 - kr * .62f);
            int R = (int) Math.min(255, ((kol >> 16) & 255) * m + 4 + bl), G = (int) Math.min(255, ((kol >> 8) & 255) * m + 4 + bl), B = (int) Math.min(255, (kol & 255) * m + 4 + bl);
            float al = s + cien * (1 - s);
            w[j * o.szer + i] = Math.round(al * 255) << 24 | R << 16 | G << 8 | B;
        }
        return w;
    }

    private void rysujSmugi(Canvas c, long t) {
        float kat = burza ? 0.30f : 0.16f;
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int w = 0; w < 3; w++) {
            float[] s = smugi[w];
            int n = s.length / 3;
            float[] l = new float[n * 4];
            for (int i = 0; i < n; i++) {
                float dl = DL[w] * (0.7f + 0.6f * s[i * 3 + 2]) * (burza ? 1.35f : 1);
                float y = (s[i * 3 + 1] * 640 + t * V[w] * (0.85f + 0.3f * s[i * 3 + 2])) % 640 - 90, x = s[i * 3] * (W + 200) - y * kat;
                l[i * 4] = x; l[i * 4 + 1] = y; l[i * 4 + 2] = x - dl * kat; l[i * 4 + 3] = y + dl;
            }
            p.setStrokeWidth(GR[w]);
            p.setColor((w == 0 ? 0x24 : w == 1 ? 0x2E : 0x26) << 24 | 0xE6EEF7);
            c.drawLines(l, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void rysujKrople(Canvas c, long t) {
        float dt = Math.min(60, Math.max(0, t - poprzednia)); poprzednia = t;
        for (Kropla o : krople) {
            float a = o.od == 0 ? 1 : Math.min(1, (t - o.od) / 500f);
            pb.setAlpha(Math.round(255 * Math.max(0, a)));
            rf.set(o.x - o.ox, o.y - o.oy, o.x - o.ox + o.szer, o.y - o.oy + o.wys);
            c.drawBitmap(atlas, o.z, rf, pb);
        }
        pb.setAlpha(255);
        if (t > nastepna && splywa.size() < (oszczednie ? 1 : burza ? 4 : 3)) {
            nastepna = t + (burza ? 500 : 900) + los.nextInt(1800);
            Kropla o = nowa(20 + los.nextFloat() * (W - 40), -20, 9 + los.nextFloat() * 5);
            o.vy = 0.05f; o.wlasna = Bitmap.createBitmap(o.szer, o.wys, Bitmap.Config.ARGB_8888);
            splywa.add(o);
        }
        for (int i = splywa.size() - 1; i >= 0; i--) {
            Kropla o = splywa.get(i);
            // spływa zrywami: raz szybciej, raz prawie staje – jak na prawdziwej szybie
            float cel = Math.max(0.02f, (float) (0.17 + 0.17 * Math.sin(o.y * 0.021 + o.k * 9) + 0.08 * Math.sin(o.y * 0.083)));
            o.vy += (cel - o.vy) * Math.min(1, dt / 160f);
            float stare = o.y;
            o.y += o.vy * dt; o.x += Math.sin(o.y * 0.045 + o.k) * o.vy * dt * 0.10;
            for (int q = krople.size() - 1; q >= 0; q--) {   // zbiera krople, na które najedzie
                Kropla x = krople.get(q);
                if (Math.abs(x.x - o.x) < o.k + x.k * 0.5f && x.y > stare && x.y < o.y + o.k) { x.y = los.nextFloat() * 470; x.x = los.nextFloat() * W; x.od = t + 700 + los.nextInt(5000); }
            }
            // ślad: co kawałek zostaje mała kropla (bierze jedną z najmniejszych i stawia ją za sobą)
            if ((int) (stare / 13) != (int) (o.y / 13) && los.nextInt(3) > 0) {
                Kropla x = krople.get(los.nextInt(krople.size()));
                if (x.k < 4.2f) { x.x = o.x + (los.nextFloat() - .5f) * 4; x.y = o.y - o.k * 1.9f; x.od = 0; }
            }
            if (o.y > 500) { splywa.remove(i); o.wlasna.recycle(); continue; }
            o.wlasna.setPixels(piksele(o), 0, o.szer, 0, 0, o.szer, o.wys);
            c.drawBitmap(o.wlasna, o.x - o.ox, o.y - o.oy, pb);
        }
    }

    // ================================================================== śnieg
    private float[] pl; private Bitmap miekki;
    private static final int P1 = 420, P2 = 170, P3 = 46, P4 = 11;
    private void platki() {
        pl = new float[(P1 + P2 + P3 + P4) * 4];
        for (int i = 0; i < pl.length; i++) pl[i] = los.nextFloat();
        miekki = plama(48, 0xFFFFFFFF);
    }
    static Bitmap plama(int r, int kolor) {
        Bitmap b = Bitmap.createBitmap(r, r, Bitmap.Config.ARGB_8888);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        int k = kolor & 0xFFFFFF;
        q.setShader(new RadialGradient(r / 2f, r / 2f, r / 2f, new int[] { 0xFF000000 | k, 0xC0000000 | k, 0x40000000 | k, k }, new float[] { 0, .35f, .7f, 1 }, Shader.TileMode.CLAMP));
        new Canvas(b).drawRect(0, 0, r, r, q);
        return b;
    }
    private void rysujSnieg(Canvas c, long t) {
        int o = 0;
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        int jas = scena.endsWith("noc") ? 0xDEE8F6 : 0xFFFFFF;
        for (int w = 0; w < 2; w++) {
            int n = w == 0 ? P1 : P2;
            float[] q = new float[n * 2];
            for (int i = 0; i < n; i++, o += 4) { q[i * 2] = sx(o, t, w == 0 ? 6 : 12); q[i * 2 + 1] = sy(o, t, w == 0 ? 0.035f : 0.055f); }
            p.setStrokeWidth(w == 0 ? 2.2f : 4f);
            p.setColor((w == 0 ? 0xA6 : 0xB8) << 24 | jas);
            c.drawPoints(q, p);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < P3 + P4; i++, o += 4) {
            boolean b = i >= P3;
            float r = b ? 20 + 16 * pl[o + 2] : 7 + 6 * pl[o + 2], x = sx(o, t, b ? 34 : 20), y = sy(o, t, b ? 0.15f : 0.09f);
            pb.setAlpha(b ? 70 : 150);
            rf.set(x - r, y - r, x + r, y + r);
            c.drawBitmap(miekki, null, rf, pb);
        }
        pb.setAlpha(255);
    }
    private float sx(int o, long t, float a) { return pl[o] * (W + 80) - 40 + (float) Math.sin(t * 0.0006 * (0.6 + pl[o + 3]) + pl[o + 3] * 40) * a; }
    private float sy(int o, long t, float v) { return (pl[o + 1] * 800 + t * v * (0.75f + 0.5f * pl[o + 2])) % 800 - 40; }

    // ================================================================== gwiazdy i iskry na lodzie
    private float[] is; private Bitmap iskra;
    private void iskry() {
        // najjaśniejsze punkty obrazu – migoczą prawdziwe gwiazdy, a nie dorysowane
        int n = 46, y0 = lod ? 330 : 4, y1 = lod ? 466 : 270, h = y1 - y0;
        int[] q = new int[W * h];
        try { tlo.getPixels(q, 0, W, 0, y0, W, h); } catch (Throwable t) { is = new float[0]; return; }
        is = new float[n * 4];
        for (int i = 0; i < n; i++) {
            int bx = 0, by = 0, bj = -1;
            for (int k = 0; k < 260; k++) {
                int x = 6 + los.nextInt(W - 12), y = los.nextInt(h), v = q[y * W + x], j = ((v >> 16) & 255) + ((v >> 8) & 255) + (v & 255);
                int v2 = q[y * W + x - 5], j2 = ((v2 >> 16) & 255) + ((v2 >> 8) & 255) + (v2 & 255);
                if (j - j2 > bj) { bj = j - j2; bx = x; by = y; }
            }
            is[i * 4] = bx + .5f; is[i * 4 + 1] = by + y0 + .5f; is[i * 4 + 2] = los.nextFloat(); is[i * 4 + 3] = los.nextFloat();
        }
        int r = 32;
        iskra = Bitmap.createBitmap(r, r, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(iskra);
        Paint z = new Paint(Paint.ANTI_ALIAS_FLAG);
        z.setShader(new RadialGradient(16, 16, 16, new int[] { 0xFFFFFFFF, 0x66FFFFFF, 0x00FFFFFF }, new float[] { 0, .18f, .8f }, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, r, r, z);
        z.setStrokeWidth(1.2f);
        z.setShader(new LinearGradient(0, 0, r, 0, new int[] { 0, 0xE6FFFFFF, 0 }, null, Shader.TileMode.CLAMP)); c.drawLine(0, 16, r, 16, z);
        z.setShader(new LinearGradient(0, 0, 0, r, new int[] { 0, 0xE6FFFFFF, 0 }, null, Shader.TileMode.CLAMP)); c.drawLine(16, 0, 16, r, z);
    }
    private void rysujIskry(Canvas c, long t) {
        for (int i = 0; i + 3 < is.length; i += 4) {
            double s = Math.sin(t * (0.0006 + 0.0011 * is[i + 2]) + is[i + 3] * 44);
            if (s <= 0) continue;
            float a = (float) (s * s * s), r = (lod ? 5 : 6) + 6 * is[i + 2];
            pb.setAlpha(Math.round(230 * a));
            rf.set(is[i] - r, is[i + 1] - r, is[i] + r, is[i + 1] + r);
            c.drawBitmap(iskra, null, rf, pb);
        }
        pb.setAlpha(255);
    }

    private long gwOd = 9000; private float gwX = 300, gwY = 60;
    private void spadajaca(Canvas c, long t) {
        long d = t - gwOd;
        if (d > 800) { gwOd = t + 24_000 + los.nextInt(30_000); gwX = 380 + los.nextInt(420); gwY = 20 + los.nextInt(90); return; }
        if (d < 0) return;
        float u = d / 800f, x = gwX + 250 * u, y = gwY + 105 * u, a = (float) Math.sin(Math.PI * u);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f); p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(x, y, x - 120, y - 50, Math.round(235 * a) << 24 | 0xFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawLine(x, y, x - 120, y - 50, p);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
    }

    // ================================================================== mgła
    private Bitmap pas;
    private void pasma() {
        int pw = 256, ph = 64;
        pas = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(pas);
        int k = scena.endsWith("noc") ? 0x8390AA : 0xE6E5E0;
        Bitmap m = plama(64, k);
        for (int i = 0; i < 26; i++) {
            float x = los.nextFloat() * pw, y = 22 + los.nextFloat() * 20, r = 26 + los.nextFloat() * 40, rr = 9 + los.nextFloat() * 10;
            pb.setAlpha(38 + los.nextInt(40));
            for (int z = -1; z <= 1; z++) { rf.set(x - r + z * pw, y - rr, x + r + z * pw, y + rr); c.drawBitmap(m, null, rf, pb); }
        }
        pb.setAlpha(255);
        m.recycle();
    }
    private void rysujMgle(Canvas c, long t) {
        float[][] w = { { 318, 120, 0.012f, 1500, 150 }, { 372, 130, -0.018f, 1900, 190 }, { 290, 90, 0.007f, 2300, 95 } };
        for (float[] q : w) {
            float x = (t * q[2]) % q[3]; if (x > 0) x -= q[3];
            pb.setAlpha((int) q[4]);
            for (; x < W; x += q[3]) { rf.set(x, q[0], x + q[3], q[0] + q[1]); c.drawBitmap(pas, null, rf, pb); }
        }
        pb.setAlpha(255);
    }

    // ================================================================== szkło
    private Bitmap rozmyte;
    /** Matowe szkło: rozmyty kawałek tego samego nieba w tle panelu (liczone raz, w małym rozmiarze). */
    Drawable szklo(float x, float y, float r, int barwa, int ramka) {
        if (rozmyte == null) {
            int w = 160, h = 90;
            Bitmap m = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(tlo, 640, 360, true), w, h, true);
            int[] a = new int[w * h], b = new int[w * h];
            m.getPixels(a, 0, w, 0, 0, w, h);
            for (int i = 0; i < 3; i++) { rozmyj(a, b, w, h, 1, w); rozmyj(b, a, h, w, w, 1); }
            rozmyte = Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888);
        }
        return new Szklo(rozmyte, x, y, r, barwa, ramka);
    }
    /** Średnia z 7 sąsiadów wzdłuż wierszy (krok k) – trzy przebiegi dają gładkie rozmycie. */
    private static void rozmyj(int[] z, int[] d, int n, int m, int k, int l) {
        for (int j = 0; j < m; j++) for (int i = 0; i < n; i++) {
            int r = 0, gg = 0, b = 0;
            for (int q = -3; q <= 3; q++) { int v = z[j * l + Math.max(0, Math.min(n - 1, i + q)) * k]; r += (v >> 16) & 255; gg += (v >> 8) & 255; b += v & 255; }
            d[j * l + i * k] = 0xFF000000 | r / 7 << 16 | gg / 7 << 8 | b / 7;
        }
    }

    private static final class Szklo extends Drawable {
        private final Paint a = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), b = new Paint(Paint.ANTI_ALIAS_FLAG), o = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float r; private final RectF k = new RectF();
        Szklo(Bitmap m, float x, float y, float r, int barwa, int ramka) {
            this.r = r;
            BitmapShader s = new BitmapShader(m, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix q = new Matrix(); q.setScale(W / (float) m.getWidth(), HP / (float) m.getHeight()); q.postTranslate(-x, -y);
            s.setLocalMatrix(q);
            a.setShader(s); b.setColor(barwa); o.setColor(ramka); o.setStyle(Paint.Style.STROKE); o.setStrokeWidth(1.2f);
        }
        @Override public void draw(Canvas c) {
            k.set(getBounds());
            c.drawRoundRect(k, r, r, a); c.drawRoundRect(k, r, r, b);
            k.inset(0.6f, 0.6f); c.drawRoundRect(k, r, r, o);
        }
        @Override public void setAlpha(int x) { } @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
