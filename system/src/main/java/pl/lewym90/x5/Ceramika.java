package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * Wygląd „Ceramika” (od 1.9): matowa ceramika (jasna albo grafitowa) i jeden miedziany akcent.
 * Karty i przyciski unoszą się nad tłem: miękki cień pod spodem i jasna krawędź u góry.
 * Cień leży poza obrysem widoku – rodzice nie przycinają dzieci (bezPrzycinania), a sam cień jest gotowym obrazkiem
 * (maska alfa liczona raz na rozmiar), więc radio tylko go kopiuje – bez rozmywania w każdej klatce.
 */
final class Ceramika {
    private Ceramika() {}

    static final int KARTA = 0, KAFEL = 1, AKCENT = 2, OWAL = 3, OWAL_AKCENT = 4, WGLEBIENIE = 5;

    /** Barwy stałe wyglądu (miedź nie zależy od koloru z Ustawień – to znak tego wyglądu). */
    static int miedz1(boolean ciemny) { return ciemny ? 0xFFE3A46F : 0xFFC98B57; }
    static int miedz2(boolean ciemny) { return ciemny ? 0xFFB06A35 : 0xFF9A5C2C; }
    static int miedz(boolean ciemny) { return ciemny ? 0xFFD18C55 : 0xFFA96737; }

    // ================================================================== tło karty / przycisku z cieniem
    /** Maski cieni (alfa 8 bitów) dla rozmiarów, które już były – wiersze listy mają ten sam rozmiar, więc jedną. */
    private static final LruCache<String, Bitmap> CIENIE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    static final class Tlo extends Drawable {
        final int typ;
        final boolean ciemny;
        final float r;
        private final Paint pCien = new Paint(Paint.FILTER_BITMAP_FLAG), pCialo = new Paint(Paint.ANTI_ALIAS_FLAG), pKrawedz = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF o = new RectF();
        private Bitmap cien;
        private int margines, dy;
        private int alfa = 255;

        Tlo(int typ, boolean ciemny, float r) {
            this.typ = typ; this.ciemny = ciemny; this.r = r;
            boolean ak = typ == AKCENT || typ == OWAL_AKCENT;
            pCien.setColor(ak ? (ciemny ? 0xFF000000 : 0xFF6E3E1A) : ciemny ? 0xFF000000 : 0xFF5C442E);
            pKrawedz.setStyle(Paint.Style.STROKE);
            pKrawedz.setStrokeWidth(1.5f);
        }

        boolean owal() { return typ == OWAL || typ == OWAL_AKCENT; }

        @Override protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            cien = null;
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0 || typ == WGLEBIENIE) return;
            // parametry cienia: duży, miękki i bliski, ostrzejszy przy krawędzi
            float duzy, bliski; float aD, aB;
            switch (typ) {
                case KARTA: duzy = 20; bliski = 3; dy = 12; aD = ciemny ? 0.62f : 0.22f; aB = ciemny ? 0.45f : 0.12f; break;
                case AKCENT: case OWAL_AKCENT: duzy = 12; bliski = 2.5f; dy = 8; aD = ciemny ? 0.6f : 0.36f; aB = ciemny ? 0.4f : 0.22f; break;
                default: duzy = 10; bliski = 2.5f; dy = 6; aD = ciemny ? 0.55f : 0.18f; aB = ciemny ? 0.4f : 0.12f;
            }
            margines = Math.round(duzy * 2 + dy + 2);
            String k = typ + "|" + ciemny + "|" + w + "x" + h + "|" + r;
            Bitmap c = CIENIE.get(k);
            if (c == null) {
                try {
                    c = Bitmap.createBitmap(w + 2 * margines, h + 2 * margines, Bitmap.Config.ALPHA_8);
                    Canvas cv = new Canvas(c);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    RectF q = new RectF();
                    // duży: trochę węższy od karty i niżej – światło z góry
                    p.setMaskFilter(new BlurMaskFilter(duzy, BlurMaskFilter.Blur.NORMAL));
                    p.setAlpha(Math.round(aD * 255));
                    q.set(margines + duzy * 0.45f, margines + dy * 0.6f, margines + w - duzy * 0.45f, margines + h + dy * 0.4f);
                    rysujKsztalt(cv, q, p);
                    p.setMaskFilter(new BlurMaskFilter(bliski, BlurMaskFilter.Blur.NORMAL));
                    p.setAlpha(Math.round(aB * 255));
                    q.set(margines + 1, margines + 2, margines + w - 1, margines + h + 1.5f);
                    rysujKsztalt(cv, q, p);
                    CIENIE.put(k, c);
                } catch (Throwable e) { c = null; }
            }
            cien = c;
            // ciało i jasna krawędź u góry
            int g1, g2;
            switch (typ) {
                case AKCENT: case OWAL_AKCENT: g1 = miedz1(ciemny); g2 = miedz2(ciemny); break;
                case KAFEL: case OWAL: g1 = ciemny ? 0xFF38332F : 0xFFFAF8F5; g2 = ciemny ? 0xFF2D2926 : 0xFFEFEBE6; break;
                default: g1 = ciemny ? 0xFF322E2B : 0xFFF8F6F3; g2 = ciemny ? 0xFF2A2724 : 0xFFEFEBE7;
            }
            pCialo.setShader(new LinearGradient(0, b.top, 0, b.bottom, g1, g2, Shader.TileMode.CLAMP));
            int kr = typ == AKCENT || typ == OWAL_AKCENT ? 0x5CFFFFFF : ciemny ? 0x17FFF5EB : 0xF2FFFFFF;
            pKrawedz.setShader(new LinearGradient(0, b.top, 0, b.top + Math.min(h, Math.max(14, r)), kr, kr & 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        private void rysujKsztalt(Canvas c, RectF q, Paint p) {
            if (owal()) c.drawOval(q, p);
            else c.drawRoundRect(q, r, r, p);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (typ == WGLEBIENIE) { rysujWglebienie(c, b); return; }
            if (cien != null) {
                pCien.setAlpha(alfa);
                c.drawBitmap(cien, b.left - margines, b.top - margines, pCien);
            }
            o.set(b);
            pCialo.setAlpha(alfa);
            rysujKsztalt(c, o, pCialo);
            o.inset(0.75f, 0.75f);
            pKrawedz.setAlpha(alfa);
            if (owal()) c.drawOval(o, pKrawedz); else c.drawRoundRect(o, r - 0.75f, r - 0.75f, pKrawedz);
        }

        /** Wgłębienie (pole, w którym leży mapa albo okładka): ciemniejszy brzeg u góry, jaśniejszy u dołu. */
        private void rysujWglebienie(Canvas c, Rect b) {
            o.set(b);
            Paint p = pKrawedz;
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 6; i++) {
                float a = (6 - i) / 6f;
                p.setStrokeWidth(1.4f);
                p.setColor(((ciemny ? 0x000000 : 0x5C442E)) | (Math.round(a * (ciemny ? 70 : 34)) << 24));
                RectF q = new RectF(o.left + i * 0.9f, o.top + i * 1.3f, o.right - i * 0.9f, o.bottom);
                c.drawRoundRect(q, r, r, p);
            }
            p.setColor(ciemny ? 0x0DFFF5EB : 0xCCFFFFFF);
            p.setStrokeWidth(1.2f);
            c.drawLine(o.left + r, o.bottom - 0.6f, o.right - r, o.bottom - 0.6f, p);
            p.setStrokeWidth(1.5f);
        }

        @Override public void setAlpha(int a) { alfa = a; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void getOutline(android.graphics.Outline out) {
            Rect b = getBounds();
            if (owal()) out.setOval(b); else out.setRoundRect(b, r);
            out.setAlpha(0f);
        }
    }

    static Drawable karta(boolean ciemny) { return new Tlo(KARTA, ciemny, 26); }
    static Drawable karta(boolean ciemny, float r) { return new Tlo(KARTA, ciemny, r); }
    static Drawable kafel(boolean ciemny) { return new Tlo(KAFEL, ciemny, 18); }
    static Drawable kafel(boolean ciemny, float r) { return new Tlo(KAFEL, ciemny, r); }
    static Drawable akcent(boolean ciemny) { return new Tlo(AKCENT, ciemny, 18); }
    static Drawable akcent(boolean ciemny, float r) { return new Tlo(AKCENT, ciemny, r); }
    static Drawable owal(boolean ciemny) { return new Tlo(OWAL, ciemny, 0); }
    static Drawable owalAkcent(boolean ciemny) { return new Tlo(OWAL_AKCENT, ciemny, 0); }
    static Drawable wglebienie(boolean ciemny, float r) { return new Tlo(WGLEBIENIE, ciemny, r); }

    /**
     * Cienie kart wychodzą poza ich obrys: wyłącza przycinanie dzieci w całym drzewie widoków ekranu.
     * Przewijane listy przycinają dalej – same, do swoich brzegów (bez tego treść długiej listy wyszłaby poza kartę,
     * bo przycinał ją dotąd rodzic). Lista bez marginesu wewnętrznego dostaje 1 px – dopiero wtedy przycina do siebie.
     */
    static void bezPrzycinania(View v) {
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        boolean przewijany = g instanceof ScrollView || g instanceof HorizontalScrollView || g instanceof AbsListView;
        if (przewijany) {
            if (g.getPaddingLeft() == 0 && g.getPaddingTop() == 0 && g.getPaddingRight() == 0 && g.getPaddingBottom() == 0) {
                if (g instanceof HorizontalScrollView) g.setPadding(1, 0, 1, 0); else g.setPadding(0, 1, 0, 1);
            }
            g.setClipToPadding(true);
            return;
        }
        g.setClipChildren(false);
        for (int i = 0; i < g.getChildCount(); i++) bezPrzycinania(g.getChildAt(i));
    }

    // ================================================================== tło ekranu z miedzianym wcięciem
    /** Tło całego ekranu: ciepła, matowa biel albo grafit, jaśniejsze u góry; u góry na środku wcięcie z miedzianą poświatą. */
    static final class TloEkranu extends View {
        private final boolean ciemny, wciecie;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path sc = new Path();

        TloEkranu(Context c, boolean ciemny, boolean wciecie) { super(c); this.ciemny = ciemny; this.wciecie = wciecie; }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            p.setShader(new RadialGradient(w / 2f, 0, Math.max(w, h) * 1.05f,
                    ciemny ? new int[] { 0xFF2C2926, 0xFF221F1D, 0xFF1B1917 } : new int[] { 0xFFF6F3F0, 0xFFEEEAE6, 0xFFE7E2DD },
                    new float[] { 0f, 0.6f, 1f }, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            if (!wciecie) return;
            float sx = w / 2f, a = 240, g = 44;
            sc.rewind();
            sc.moveTo(sx - a, 0);
            sc.cubicTo(sx - a + 70, 0, sx - a + 80, g, sx - 80, g);
            sc.lineTo(sx + 80, g);
            sc.cubicTo(sx + a - 80, g, sx + a - 70, 0, sx + a, 0);
            p.setStyle(Paint.Style.FILL);
            p.setColor(ciemny ? 0x38000000 : 0x0F785F46);
            c.drawPath(sc, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            int m1 = miedz1(ciemny);
            p.setShader(new LinearGradient(sx - a, 0, sx + a, 0, new int[] { m1 & 0x00FFFFFF, m1, m1, m1 & 0x00FFFFFF }, new float[] { 0f, 0.25f, 0.75f, 1f }, Shader.TileMode.CLAMP));
            // poświata: kilka szerokich, przezroczystych pociągnięć (bez rozmywania)
            for (int i = 0; i < 3; i++) {
                p.setStrokeWidth(10 - i * 3);
                p.setAlpha(ciemny ? 34 + i * 26 : 26 + i * 20);
                c.drawPath(sc, p);
            }
            p.setAlpha(255);
            p.setStrokeWidth(2);
            c.drawPath(sc, p);
            p.setShader(null);
        }
    }

    // ================================================================== okno (mapa, okładka) z zaokrąglonymi rogami
    /** Przycina dzieci do zaokrąglonego prostokąta – działa też przy rysowaniu programowym (zrzuty), w odróżnieniu od obrysu widoku. */
    static final class Okno extends android.widget.FrameLayout {
        private final Path p = new Path();
        private final float r;
        Okno(Context c, float r) { super(c); this.r = r; }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            p.rewind();
            p.addRoundRect(new RectF(0, 0, w, h), r, r, Path.Direction.CW);
        }
        @Override protected void dispatchDraw(Canvas c) {
            int s = c.save();
            c.clipPath(p);
            super.dispatchDraw(c);
            c.restoreToCount(s);
        }
    }

    // ================================================================== fala muzyki (postęp utworu)
    /** Słupki jak przebieg dźwięku: do miejsca, w którym jest utwór, miedziane, dalej szare. Kształt stały dla utworu. */
    static final class Fala extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int on, off;
        private float czesc = 0;
        private int ziarno = 7;

        Fala(Context c, int on, int off) { super(c); this.on = on; this.off = off; }

        void utwor(String klucz) { int z = klucz == null ? 7 : klucz.hashCode(); if (z != ziarno) { ziarno = z; invalidate(); } }
        void czesc(float f) { f = Math.max(0, Math.min(1, f)); if (Math.abs(f - czesc) > 0.004f) { czesc = f; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float krok = 7f, sz = 4f;
            int n = (int) ((w + krok - sz) / krok);
            long z = ziarno;
            for (int i = 0; i < n; i++) {
                z = (z * 6364136223846793005L + 1442695040888963407L);
                float los = ((z >>> 33) & 0xFFFF) / 65535f;
                float fala = (float) Math.pow(Math.sin(i * 0.37 + (ziarno & 7)) * 0.5 + 0.5, 1.5);
                float v = h * (0.2f + 0.8f * fala * (0.45f + 0.55f * los));
                p.setColor(i < n * czesc ? on : off);
                float x = i * krok;
                c.drawRoundRect(x, (h - v) / 2f, x + sz, (h + v) / 2f, 2, 2, p);
            }
        }
    }
}
