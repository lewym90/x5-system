package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/** Małe rysowane widoki: pasek postępu utworu, żywe niebo, strzałki manewrów. */
final class Widoki {

    /**
     * Pasy ruchu jak na karcie manewru w nawigacji: pas = strzałki (kąt 0 = prosto, ujemny = w lewo, −180 = zawracanie),
     * pasy do jazdy jasne, pozostałe przygaszone, między pasami przerywane linie jak na jezdni.
     * mij = pasy mijanego skrzyżowania (nad nimi mały podpis, żeby nie przeczyły dużej strzałce).
     */
    static final class Pasy extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path sc = new Path();
        private int[][] pasy;
        private boolean mij;
        private final int on, off, linia, podsw;
        private final int szer, wys;
        static final int PODPIS = 24;

        /** szer, wys – jeden pas; on – kolor pasów do jazdy, off – pozostałych; podsw – tło pasa do jazdy (0 = brak). */
        Pasy(Context c, int szer, int wys, int on, int off, int linia, int podsw, android.graphics.Typeface f) {
            super(c);
            this.szer = szer; this.wys = wys; this.on = on; this.off = off; this.linia = linia; this.podsw = podsw;
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            tx.setTypeface(f); tx.setTextSize(17); tx.setColor(off); tx.setTextAlign(Paint.Align.CENTER);
        }

        /** Zwraca true, gdy jest co pokazać. */
        boolean ustaw(int[][] pasy, boolean mij) {
            boolean jest = pasy != null && pasy.length >= 2;
            if (!java.util.Arrays.deepEquals(this.pasy, pasy) || this.mij != mij) {
                this.pasy = pasy; this.mij = mij;
                requestLayout(); invalidate();
            }
            setVisibility(jest ? VISIBLE : GONE);
            return jest;
        }

        @Override protected void onMeasure(int ws, int hs) {
            int n = pasy == null ? 0 : pasy.length;
            setMeasuredDimension(Math.max(1, n * szer), wys + (mij ? PODPIS : 0));
        }

        @Override protected void onDraw(Canvas c) {
            if (pasy == null) return;
            int n = pasy.length;
            float y0 = mij ? PODPIS : 0, w = getWidth();
            float x0 = (w - n * szer) / 2f;
            if (mij) c.drawText("na najbliższym skrzyżowaniu", w / 2f, 16, tx);
            for (int i = 0; i < n; i++) {
                float lx = x0 + i * szer;
                boolean akt = pasy[i].length > 0 && pasy[i][0] == 1;
                if (akt && podsw != 0) {
                    p.setStyle(Paint.Style.FILL); p.setColor(podsw);
                    c.drawRoundRect(lx + 3, y0 + 2, lx + szer - 3, y0 + wys - 2, 10, 10, p);
                }
                if (i > 0) {   // przerywana linia między pasami
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(linia);
                    for (float y = y0 + 6; y < y0 + wys - 6; y += 12) c.drawLine(lx, y, lx, Math.min(y + 6, y0 + wys - 6), p);
                }
                p.setColor(akt ? on : off);
                strzalki(c, lx + szer / 2f, y0, pasy[i]);
            }
        }

        /** Cały pas jedną ścieżką – przy półprzezroczystym kolorze złączenia nie robią się ciemniejsze kropki. */
        private void strzalki(Canvas c, float cx, float y0, int[] pas) {
            float h = wys, baza = y0 + h * 0.88f, staw = y0 + h * 0.50f, dl = h * 0.34f, grot = h * 0.15f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(3f, h * 0.085f));
            sc.reset();
            sc.moveTo(cx, baza); sc.lineTo(cx, staw);
            for (int k = 1; k < pas.length; k++) {
                int a = pas[k];
                if (a <= -170 || a >= 170) {   // zawracanie: łuk w lewo i w dół
                    float r = szer * 0.17f;
                    sc.moveTo(cx, staw);
                    sc.arcTo(cx - 2 * r, staw - r, cx, staw + r, 0, -180, false);
                    sc.lineTo(cx - 2 * r, staw + h * 0.16f);
                    grot(cx - 2 * r, staw + h * 0.16f, 180, grot);
                    continue;
                }
                double r = Math.toRadians(a);
                float tx2 = cx + (float) Math.sin(r) * dl * (Math.abs(a) >= 90 ? 0.9f : 1f), ty2 = staw - (float) Math.cos(r) * dl;
                if (a == 0) ty2 = y0 + h * 0.12f;
                sc.moveTo(cx, staw);
                if (Math.abs(a) >= 90) sc.quadTo(cx, ty2, tx2, ty2); else sc.lineTo(tx2, ty2);
                grot(tx2, ty2, Math.abs(a) >= 90 ? (a > 0 ? 90 : -90) : a, grot);
            }
            c.drawPath(sc, p);
        }

        private void grot(float x, float y, float kat, float d) {
            double r = Math.toRadians(kat);
            double b1 = r + Math.PI - Math.toRadians(40), b2 = r + Math.PI + Math.toRadians(40);
            sc.moveTo(x + (float) Math.sin(b1) * d, y - (float) Math.cos(b1) * d);
            sc.lineTo(x, y);
            sc.lineTo(x + (float) Math.sin(b2) * d, y - (float) Math.cos(b2) * d);
        }
    }

    static final class Pasek extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int akcent, tor, galka;
        private float czesc = 0;
        Pasek(Context c, int akcent, int tor, int galka) { super(c); this.akcent = akcent; this.tor = tor; this.galka = galka; }
        void czesc(float f) { f = Math.max(0, Math.min(1, f)); if (Math.abs(f - czesc) > 0.001f) { czesc = f; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), y = h / 2f, gr = 4, k = 7;
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(gr);
            p.setColor(tor); c.drawLine(k, y, w - k, y, p);
            float x = k + (w - 2 * k) * czesc;
            p.setColor(akcent); c.drawLine(k, y, x, y, p);
            p.setColor(galka); c.drawCircle(x, y, k, p);
        }
    }

    /**
     * „Żywe niebo” na pasie Startu: wyraźna grafika (bez rozmycia), jasna w jasnym motywie i ciemna w ciemnym.
     * Pokazuje prawdziwą porę dnia i pogodę: słońce albo księżyc wędruje po łuku od wschodu do zachodu,
     * chmury, deszcz, śnieg i mgła według kodu pogody (Open-Meteo). Wszystko w prawej części – lewa jest na zegar.
     */
    static final class Niebo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean ciemny;
        private boolean noc, zloto;
        private int kod;
        private float postep;
        private final float[] gw = new float[3 * 150];
        private static final int[][] PALETA = {
                { 0xFF5E9BD6, 0xFF93BFE6, 0xFFCFE0F0, 0xFFECEEF1 },   // jasny: dzień
                { 0xFF7E9CCB, 0xFFC9B9C4, 0xFFF0D2B6, 0xFFECEEF1 },   // jasny: wschód / zachód
                { 0xFF6F84A8, 0xFFA2B1C9, 0xFFD6DDE8, 0xFFECEEF1 },   // jasny: noc
                { 0xFF98A5B5, 0xFFBAC3CE, 0xFFDADFE5, 0xFFECEEF1 },   // jasny: pochmurno
                { 0xFF1B4A7A, 0xFF143558, 0xFF0D1C2E, 0xFF07080A },   // ciemny: dzień
                { 0xFF243C68, 0xFF4A3550, 0xFF2C1C22, 0xFF07080A },   // ciemny: wschód / zachód
                { 0xFF050914, 0xFF0A1020, 0xFF0A0D15, 0xFF07080A },   // ciemny: noc
                { 0xFF2A3442, 0xFF1C232D, 0xFF10141A, 0xFF07080A } }; // ciemny: pochmurno

        Niebo(Context c, boolean ciemny, boolean noc, int kod, float postep, boolean zloto) {
            super(c); this.ciemny = ciemny;
            Random r = new Random(351);
            for (int i = 0; i < gw.length; i += 3) { gw[i] = r.nextFloat(); gw[i + 1] = r.nextFloat() * 0.62f; gw[i + 2] = r.nextFloat(); }
            ustaw(noc, kod, postep, zloto);
        }

        /** Zmiana pory / pogody / miejsca słońca – przerysowuje tylko wtedy, gdy coś widocznie się zmieniło. */
        void ustaw(boolean noc, int kod, float postep, boolean zloto) {
            postep = Math.max(0f, Math.min(1f, postep));
            if (noc == this.noc && kod == this.kod && zloto == this.zloto && Math.abs(postep - this.postep) < 0.01f) return;
            this.noc = noc; this.kod = kod; this.postep = postep; this.zloto = zloto;
            invalidate();
        }

        private boolean pochmurno() { return kod >= 3; }
        private boolean deszcz() { return (kod >= 51 && kod <= 67) || (kod >= 80 && kod <= 82) || kod >= 95; }
        private boolean snieg() { return (kod >= 71 && kod <= 77) || kod == 85 || kod == 86; }
        private boolean mgla() { return kod == 45 || kod == 48; }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int pora = pochmurno() && !noc ? 3 : noc ? 2 : zloto ? 1 : 0;
            int[] st = PALETA[(ciemny ? 4 : 0) + pora];
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h, st, new float[] { 0f, 0.45f, 0.8f, 1f }, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float k = w / 1280f;
            // gwiazdy (tylko w bezchmurną noc)
            if (noc && !pochmurno()) {
                int n = ciemny ? gw.length : 40 * 3;
                for (int i = 0; i < n; i += 3) {
                    float r = 0.7f + (int) (gw[i + 2] * 4) * 0.23f;
                    int a = (int) (255 * (ciemny ? 0.35f + gw[i + 2] * 0.55f : 0.45f + gw[i + 2] * 0.4f));
                    p.setColor((a << 24) | 0xFFFFFF);
                    c.drawCircle(gw[i] * w, gw[i + 1] * h, r, p);
                }
                if (ciemny) {
                    p.setColor(0xE6FFFFFF); p.setStrokeWidth(1.2f);
                    for (float[] g : new float[][] { { 1010, 32 }, { 1185, 66 }, { 760, 24 }, { 612, 58 } }) {
                        float x = g[0] * k, y = g[1];
                        c.drawLine(x - 5, y, x + 5, y, p); c.drawLine(x, y - 5, x, y + 5, p); c.drawCircle(x, y, 1.4f, p);
                    }
                }
            }
            // słońce albo księżyc na łuku w prawej części pasa (rano z lewej, w południe najwyżej, wieczorem z prawej)
            float sx = (960 + 250 * postep) * k, sy = 150 - (float) Math.sin(postep * Math.PI) * 98;
            if (!pochmurno() && !noc) {
                int slonce = ciemny ? 0xFFF2B33D : 0xFFFFC94D, poswiata = ciemny ? 0xF2B33D : 0xFFF4C8;
                p.setColor(0x1A000000 | poswiata); c.drawCircle(sx, sy, 62, p);
                p.setColor(0x2E000000 | poswiata); c.drawCircle(sx, sy, 44, p);
                p.setColor(slonce); c.drawCircle(sx, sy, 28, p);
            } else if (!pochmurno()) {
                int ks = ciemny ? 0xF2EADB : 0xFFFFFF;
                p.setColor((ciemny ? 0x0F000000 : 0x40000000) | ks); c.drawCircle(sx, sy, ciemny ? 34 : 40, p);
                Path o = new Path(); o.addCircle(sx, sy, 22, Path.Direction.CW);
                Path cien = new Path(); cien.addCircle(sx + 10, sy - 7, 19, Path.Direction.CW);
                o.op(cien, Path.Op.DIFFERENCE);
                p.setColor(0xFF000000 | ks); c.drawPath(o, p);
            }
            // chmury: płaskie, z kół – ich liczba według pogody
            float[][] miejsca = pochmurno()
                    ? new float[][] { { 1010, 92, 1.45f }, { 1170, 120, 1.2f }, { 1232, 58, 0.9f }, { 945, 52, 0.8f }, { 1110, 40, 0.75f } }
                    : new float[][] { { 1080, 118, 1.15f }, { 1210, 52, 0.75f }, { 950, 66, 0.8f } };
            int ile = kod == 0 ? 0 : kod == 1 ? 1 : kod == 2 ? 2 : mgla() ? 3 : 5;
            int wypel = ciemny ? (noc ? 0xF51A2233 : 0xF52B3A50) : (pochmurno() ? 0xE6FFFFFF : 0xF7FFFFFF);
            int cienCh = ciemny ? 0x40000000 : 0x386F86A3;
            for (int i = 0; i < Math.min(ile, miejsca.length); i++) chmura(c, miejsca[i][0] * k, miejsca[i][1], miejsca[i][2], wypel, cienCh);
            // opady i mgła
            Random r = new Random(7 + kod);
            if (deszcz()) {
                p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(2);
                p.setColor(ciemny ? 0x8C8FB4E0 : 0x8C4A78B0);
                for (int i = 0; i < 26; i++) { float x = (900 + r.nextFloat() * 360) * k, y = 128 + r.nextFloat() * 40; c.drawLine(x, y, x - 5, y + 12, p); }
                if (kod >= 95) {
                    Path b = new Path();
                    float x = 1060 * k, y = 112;
                    b.moveTo(x, y); b.lineTo(x - 12, y + 26); b.lineTo(x - 2, y + 26); b.lineTo(x - 9, y + 48); b.lineTo(x + 12, y + 18); b.lineTo(x + 2, y + 18); b.lineTo(x + 8, y); b.close();
                    p.setColor(0xFFFFC94D); c.drawPath(b, p);
                }
            }
            if (snieg()) {
                p.setColor(ciemny ? 0xE6FFFFFF : 0xF2FFFFFF);
                for (int i = 0; i < 30; i++) c.drawCircle((880 + r.nextFloat() * 390) * k, 125 + r.nextFloat() * 48, 2.2f, p);
            }
            if (mgla()) {
                p.setColor(ciemny ? 0x33C8D2DE : 0x99FFFFFF);
                for (int i = 0; i < 3; i++) { float y = 108 + i * 18, x0 = (900 + i * 30) * k; c.drawRoundRect(x0, y, x0 + 340 * k, y + 9, 5, 5, p); }
            }
        }

        private void chmura(Canvas c, float x, float y, float s, int wypel, int cien) {
            Path d = new Path();
            d.addCircle(x - 34 * s, y, 16 * s, Path.Direction.CW);
            d.addCircle(x - 8 * s, y - 14 * s, 24 * s, Path.Direction.CW);
            d.addCircle(x + 22 * s, y - 6 * s, 19 * s, Path.Direction.CW);
            d.addCircle(x + 44 * s, y + 2 * s, 13 * s, Path.Direction.CW);
            float h2 = 8.5f * s;
            d.addRoundRect(x - 50 * s, y - 2 * s, x + 57 * s, y + 15 * s, h2, h2, Path.Direction.CW);
            c.save(); c.translate(0, 3 * s); p.setColor(cien); c.drawPath(d, p); c.restore();
            p.setColor(wypel); c.drawPath(d, p);
        }
    }

    /**
     * Strzałka manewru jak w mojej nawigacji (te same kształty co icons.js, siatka 46×46, gruba kreska).
     * ikona: straight, right, left, slight-…, sharp-…, uturn, roundabout, merge, arrive; pusta = zgadujemy z tekstu.
     */
    /** Gotowe strzałki (nawigacja podaje manewr co sekundę – ta sama strzałka nie jest rysowana od nowa). */
    private static final android.util.LruCache<String, android.graphics.Bitmap> STRZALKI = new android.util.LruCache<>(24);

    static android.graphics.Bitmap strzalka(String ikona, String tekst, int rozm, int kolor) {
        String n = ikona == null || ikona.isEmpty() ? ikonaZTekstu(tekst) : ikona;
        String k = n + "|" + rozm + "|" + kolor;
        android.graphics.Bitmap b = STRZALKI.get(k);
        if (b == null) { b = rysujStrzalke(n, rozm, kolor); STRZALKI.put(k, b); }
        return b;
    }

    private static android.graphics.Bitmap rysujStrzalke(String n, int rozm, int kolor) {
        boolean lewo = n.startsWith("left") || n.startsWith("slight-left") || n.startsWith("sharp-left");
        String baza = n.replace("sharp-left", "sharp-right").replace("slight-left", "slight-right").replaceFirst("^left", "right");
        Path p = new Path();
        switch (baza) {
            case "right": p.moveTo(12, 40); p.lineTo(12, 24); p.quadTo(12, 16, 20, 16); p.lineTo(32, 16); p.moveTo(26, 8); p.lineTo(34, 16); p.lineTo(26, 24); break;
            case "slight-right": p.moveTo(14, 40); p.lineTo(14, 30); p.quadTo(14, 25, 19, 21); p.lineTo(33, 9); p.moveTo(23, 9); p.lineTo(33, 9); p.lineTo(33, 19); break;
            case "sharp-right": p.moveTo(12, 4); p.lineTo(12, 18); p.quadTo(12, 26, 20, 26); p.lineTo(32, 26); p.moveTo(25, 16); p.lineTo(33, 26); p.lineTo(25, 36); break;
            case "uturn": p.moveTo(34, 40); p.lineTo(34, 18); p.arcTo(new android.graphics.RectF(14, 8, 34, 28), 0, -180, false); p.lineTo(14, 38); p.moveTo(8, 32); p.lineTo(14, 40); p.lineTo(20, 32); break;
            case "roundabout": p.addCircle(23, 26, 9, Path.Direction.CW); p.moveTo(23, 42); p.lineTo(23, 35); p.moveTo(23, 17); p.lineTo(23, 6); p.moveTo(17, 11); p.lineTo(23, 5); p.lineTo(29, 11); break;
            case "merge": p.moveTo(12, 40); p.lineTo(12, 28); p.lineTo(23, 16); p.lineTo(23, 8); p.moveTo(34, 40); p.lineTo(34, 28); p.lineTo(23, 16); p.moveTo(17, 13); p.lineTo(23, 7); p.lineTo(29, 13); break;
            case "arrive":
                p.moveTo(23, 42); p.cubicTo(23, 42, 11, 31, 11, 21); p.arcTo(new android.graphics.RectF(11, 9, 35, 33), 180, 180, false);
                p.cubicTo(35, 31, 23, 42, 23, 42); p.close(); p.addCircle(23, 21, 4.5f, Path.Direction.CW); break;
            default: p.moveTo(23, 40); p.lineTo(23, 10); p.moveTo(12, 21); p.lineTo(23, 10); p.lineTo(34, 21);
        }
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(rozm, rozm, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float k = rozm / 46f;
        c.scale(k, k);
        if (lewo) { c.translate(46, 0); c.scale(-1, 1); }
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setStyle(Paint.Style.STROKE); f.setStrokeWidth(5); f.setStrokeCap(Paint.Cap.ROUND); f.setStrokeJoin(Paint.Join.ROUND); f.setColor(kolor);
        c.drawPath(p, f);
        return b;
    }

    /** Gdy strona nie podała kształtu strzałki – zgadujemy z polskiego opisu manewru. */
    static String ikonaZTekstu(String t) {
        String s = t == null ? "" : t.toLowerCase(new java.util.Locale("pl", "PL"));
        if (s.contains("zawróć") || s.contains("zawroc")) return "uturn";
        if (s.contains("rond")) return "roundabout";
        if (s.contains("cel") || s.contains("dotar") || s.contains("na miejscu")) return "arrive";
        String k = s.contains("lewo") ? "left" : s.contains("prawo") ? "right" : "straight";
        if (!k.equals("straight")) {
            if (s.contains("lekko") || s.contains("trzymaj") || s.contains("zjedź") || s.contains("zjazd")) k = "slight-" + k;
            else if (s.contains("ostro")) k = "sharp-" + k;
        }
        return k;
    }

    private Widoki() {}
}
