package pl.lewym90.x5;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * Ekran Pogoda (od 1.18, projekt przyjęty 22.12): żywe niebo na cały ekran, wielka temperatura, jedno ostrzeżenie dla kierowcy,
 * pogoda u celu na godzinę przyjazdu (tylko gdy moja nawigacja prowadzi) i panel „24 godziny” / „7 dni”.
 */
final class PogodaEkran {
    /** Pogoda u celu trasy (Glowna.pobierzCel). */
    static final class Cel { double lat, lon; String nazwa = ""; Dane.Pogoda p; }

    private static boolean tydzien = false;
    private final Glowna g;
    private final Motyw m;
    private final Dane.Pogoda p;
    private final long t = System.currentTimeMillis();
    private final boolean jas;
    private final int pt, ps, blekit;
    private final float r;
    NieboZywe niebo;
    private FrameLayout panel, uCelu, ekran;
    private TextView gdzie;

    PogodaEkran(Glowna g) {
        this.g = g; m = g.m; p = g.pogoda;
        jas = !m.ciemny;
        pt = jas ? 0xFF1D1F24 : 0xFFFFFFFF; ps = jas ? 0xC41C1F28 : 0xD1FFFFFF; blekit = jas ? 0xFF0B5CAB : 0xFF9BD8FF;
        r = m.styl.equals(StartNowy.NASTROJ) ? 32 : m.styl.equals(StartNowy.KLASYCZNY) || m.styl.equals(StartNowy.ZEGARY) ? 20 : 26;
    }

    /** Zwraca zegar w nagłówku. */
    TextView buduj(FrameLayout e) {
        ekran = e;
        niebo = new NieboZywe(g, Prognoza.scena(p, t), Prognoza.szron(p));
        Ui.w(e, niebo, 0, 0, Styl.W, Styl.H);

        FrameLayout dom = new FrameLayout(g);
        dom.setBackground(StartNowy.owal(0x570A0E18, 0x42FFFFFF, 1));
        dom.addView(Ui.ikona(g, R.drawable.ic_home, 0xFFFFFFFF, 28), new FrameLayout.LayoutParams(28, 28, Gravity.CENTER));
        dom.setOnClickListener(v -> g.pokaz("start"));
        dom.setContentDescription("Start");
        StartNowy.nacisk(dom);
        Ui.w(e, dom, 24, 14, 60, 60);
        Ui.w(e, bialy("Pogoda", 30, Ui.J500), 106, 22, 420, 44);
        TextView z = bialy("", 46, Ui.J500);
        z.setFontFeatureSettings("lnum");
        z.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        z.setEllipsize(null);
        Ui.w(e, z, Styl.W - 24 - 220, 8, 220, 72);

        LinearLayout mi = Ui.poziom(g, 9);
        ImageView pin = Ui.ikona(g, R.drawable.ic_pin, 0xFFFFFFFF, 25);
        mi.addView(pin, Ui.lp(25, 25));
        gdzie = bialy("", 24, Ui.J400);
        mi.addView(gdzie);
        Ui.w(e, mi, 44, 90, 620, 36);
        podpis();

        if (p == null) {
            Ui.w(e, bialy("Pobieram pogodę", 40, Ui.J500), 44, 300, 700, 52);
            TextView o = bialy(StatusIkony.internet(g) == 2 ? "Zaraz będzie." : "Pokażę ją, gdy radio połączy się z internetem.", 23, Ui.J400);
            Ui.w(e, o, 44, 356, 800, 34);
            return z;
        }
        TextView st = bialy(Prognoza.st(p.temp), 168, m.styl.equals(StartNowy.CERAMIKA) ? Ui.J400 : Ui.J300);
        st.setLetterSpacing(-0.03f);
        st.setFontFeatureSettings("lnum");
        st.setEllipsize(null);
        st.setGravity(Gravity.TOP);
        st.setPadding(6, 0, 30, 0);   // cień i kółko stopnia nie są ucinane
        // każda czcionka ma inną wysokość pudełka – ustawiamy podstawę cyfr, zawsze tyle samo nad opisem
        st.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        Ui.w(e, st, 32, 266 - st.getBaseline(), 640, st.getMeasuredHeight());
        Ui.w(e, bialy(Prognoza.opis(p.kod, p.noc(t), p.temp), 36, Ui.J500), 44, 290, 760, 48);
        Ui.w(e, Ui.auto(bialy(Prognoza.zdanie(p, t), 23, Ui.J400), 18), 44, 338, 800, 34);

        String u = Prognoza.ostrzezenie(p, t);
        if (u != null) {
            LinearLayout o = Ui.poziom(g, 12);
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setPadding(18, 0, 24, 0);
            o.setBackground(Ui.gradient(0xFFFFC35A, 0xFFF0962A, 28, 0, 0));
            o.addView(Ui.ikona(g, R.drawable.ic_warn, 0xFF2B1500, 28), Ui.lp(28, 28));
            o.addView(Ui.tekst(g, u, 22, 0xFF2B1500, Ui.J500));
            Ui.w(e, o, 36, 391, Ui.WRAP, 56);
        }
        pokazCel();

        panel = Ui.w(e, new FrameLayout(g), 24, 470, 1232, 230);
        panel.setBackground(szklo(24, 470));
        wypelnij();
        return z;
    }

    private Drawable szklo(int x, int y) { return niebo.szklo(x, y, r, jas ? 0xBDFAF8F6 : 0x750E121C, jas ? 0xBFFFFFFF : 0x33FFFFFF); }

    private TextView bialy(String s, float px, android.graphics.Typeface f) {
        TextView v = Ui.tekst(g, s, px, 0xFFFFFFFF, f);
        v.setShadowLayer(12, 0, 2, 0x80000000);
        v.setPadding(0, 0, 14, 0);
        return v;
    }

    /** Miejscowość; gdy dane są stare (brak internetu) – z której są godziny. */
    void podpis() {
        boolean stare = p != null && t - p.czas > 90 * 60_000L;
        gdzie.setText((g.miasto.isEmpty() ? "Tutaj" : g.miasto) + (stare ? ", dane z " + Prognoza.godz(p.czas) : ""));
    }

    /** Nowe dane w Glowna – ekran buduje się od nowa tylko wtedy, gdy naprawdę przyszły. */
    boolean nowe() { return g.pogoda != p; }

    // ================================================================== u celu
    void pokazCel() {
        if (uCelu != null) { ekran.removeView(uCelu); uCelu = null; }
        Cel c = g.celPogoda;
        if (p == null || c == null || c.p == null || !g.nawi.prowadzi) return;
        long kiedy = Prognoza.przyjazd(g.nawi.eta, System.currentTimeMillis());
        Dane.Godz h = kiedy == 0 ? null : Prognoza.o(c.p, kiedy);
        if (h == null) return;
        boolean noc = c.p.nocO(kiedy);
        LinearLayout w = Ui.poziom(g, 14);
        w.setGravity(Gravity.CENTER_VERTICAL);
        w.setPadding(16, 0, 20, 0);
        ImageView ik = new ImageView(g);
        ik.setImageResource(Prognoza.ikona(h.kod, noc, h.temp, jas));
        w.addView(ik, Ui.lp(54, 54));
        LinearLayout n = Ui.pion(g, 0);
        n.addView(Ui.tekst(g, "U celu o " + Prognoza.godz(kiedy), 18, ps, Ui.J400));
        String o = Prognoza.opis(h.kod, noc, h.temp).toLowerCase(StartNowy.PL);
        TextView tn = Ui.tekst(g, c.nazwa.isEmpty() ? Character.toUpperCase(o.charAt(0)) + o.substring(1) : c.nazwa + ", " + o, 22, pt, Ui.J500);
        tn.setMaxWidth(400);
        n.addView(tn);
        w.addView(n);
        w.addView(Ui.tekst(g, Prognoza.st(h.temp), 34, pt, Ui.J500), Ui.lpM(Ui.WRAP, Ui.WRAP, 6, 0, 0, 0));
        uCelu = new FrameLayout(g);
        w.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(78, View.MeasureSpec.EXACTLY));
        int sz = w.getMeasuredWidth(), x = Styl.W - 24 - sz;
        uCelu.setBackground(szklo(x, 377));
        uCelu.addView(w, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Ui.w(ekran, uCelu, x, 377, sz, 78);
    }

    // ================================================================== panel
    private void wypelnij() {
        panel.removeAllViews();
        boolean ma = p.godziny.size() > 3;
        if (ma) { zakladka("24 godziny", !tydzien, 16, false); zakladka("7 dni", tydzien, 176, true); }
        TextView sz = Ui.auto(Ui.tekst(g, Prognoza.szczegoly(p), 20, ps, Ui.J400), 14);
        sz.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        Ui.w(panel, sz, ma ? 350 : 26, 12, ma ? 856 : 1180, 48);
        if (!ma) {
            TextView o = Ui.tekst(g, p.linia2.replace(" · ", ", ").replaceAll("\\.$", "") + ". " + p.linia3 + ".", 26, pt, Ui.J500);
            Ui.w(panel, o, 26, 110, 1180, 40);
        } else if (tydzien) dni(); else godziny();
    }

    private void zakladka(String n, boolean on, int x, boolean co) {
        TextView v = Ui.tekst(g, n, 20, on ? m.naAkc : ps, on ? Ui.J500 : Ui.J400);
        v.setGravity(Gravity.CENTER);
        if (on) v.setBackground(m.styl.equals(StartNowy.CERAMIKA) ? Ceramika.akcent(m.ciemny, 23) : Ui.kafelAkcent(m));
        v.setOnClickListener(k -> { if (tydzien != co) { tydzien = co; wypelnij(); } });
        Ui.w(panel, v, x, 12, 152, 48);
    }

    private void godziny() {
        List<Prognoza.Kol> l = Prognoza.kolumny(p, t);
        int n = l.size(), dx = 100, x0 = 66;
        double[] te = new double[n];
        for (int i = 0; i < n; i++) te[i] = l.get(i).temp;
        Ui.w(panel, new Krzywa(g, te, x0, dx, 144, 24), 0, 0, 1232, 230);
        for (int i = 0; i < n; i++) {
            Prognoza.Kol k = l.get(i);
            int x = x0 + i * dx - 49;
            pole(k.et, 18, ps, Ui.J400, x, 64, 98, 24);
            ImageView ik = new ImageView(g);
            ik.setImageResource(Prognoza.ikona(k.kod, k.noc, k.temp, jas));
            Ui.w(panel, ik, x + 27, 88, 44, 44);
            pole(Prognoza.st(k.temp), 23, pt, Ui.J500, x, 172, 98, 28);
            if (k.szansa >= 0) pole(k.szansa + "%", 17, k.szansa >= 20 ? blekit : ps, Ui.J400, x, 200, 98, 22);
        }
    }

    private void dni() {
        int n = Math.min(7, p.dni.size());
        double lo = 99, hi = -99;
        for (int i = 0; i < n; i++) { lo = Math.min(lo, p.dni.get(i).min); hi = Math.max(hi, p.dni.get(i).max); }
        double sk = 131 / Math.max(1, hi - lo);
        SimpleDateFormat f = new SimpleDateFormat("EEEE", StartNowy.PL);
        for (int i = 0; i < n; i++) {
            Dane.Dzien d = p.dni.get(i);
            int x = 16 + Math.round(i * 171.5f);
            if (i > 0) Ui.w(panel, Ui.kreska(g, jas ? 0x24000000 : 0x2EFFFFFF), x, 72, 1, 142);
            String nz = i == 0 ? "Dziś" : i == 1 ? "Jutro" : f.format(new Date(d.t));
            TextView tn = pole(Character.toUpperCase(nz.charAt(0)) + nz.substring(1), 20, pt, Ui.J500, x + 20, 66, 146, 28);
            tn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            ImageView ik = new ImageView(g);
            ik.setImageResource(Prognoza.ikona(d.kod, false, d.max, jas));
            Ui.w(panel, ik, x + 14, 96, 64, 64);
            pole(Prognoza.st(d.max), 31, pt, Ui.J500, x + 78, 96, 76, 38).setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            pole(Prognoza.st(d.min), 21, ps, Ui.J400, x + 78, 134, 76, 28).setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            Ui.w(panel, kreska(jas ? 0x1F000000 : 0x2EFFFFFF, 0), x + 20, 172, 131, 7);
            Ui.w(panel, kreska(Prognoza.barwa(d.min), Prognoza.barwa(d.max)), x + 20 + (int) Math.round((d.min - lo) * sk), 172, Math.max(10, (int) Math.round((d.max - d.min) * sk)), 7);
            if (d.szansa >= 0) pole("opady " + d.szansa + "%", 18, d.szansa >= 20 ? blekit : ps, Ui.J400, x + 20, 188, 146, 26).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        }
    }

    private View kreska(int a, int b) {
        View v = new View(g);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[] { a, b == 0 ? a : b });
        d.setCornerRadius(4);
        v.setBackground(d);
        return v;
    }

    private TextView pole(String s, float px, int kolor, android.graphics.Typeface f, int x, int y, int sz, int wy) {
        TextView v = Ui.auto(Ui.tekst(g, s, px, kolor, f), 13);
        v.setGravity(Gravity.CENTER);
        v.setFontFeatureSettings("lnum");
        return Ui.w(panel, v, x, y, sz, wy);
    }

    /** Gładka linia temperatury w barwach od mrozu do upału; kółko = teraz. */
    static final class Krzywa extends View {
        private final Paint l = new Paint(Paint.ANTI_ALIAS_FLAG), c = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path s = new Path();
        private float kx, ky; private int kol;
        Krzywa(android.content.Context x, double[] t, float x0, float dx, float y0, float h) {
            super(x);
            int n = t.length;
            if (n < 2) return;
            double lo = 99, hi = -99;
            for (double v : t) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
            double z = Math.max(hi - lo, 4);
            float[] px = new float[n], py = new float[n], po = new float[n]; int[] ba = new int[n];
            for (int i = 0; i < n; i++) { px[i] = x0 + i * dx; py[i] = (float) (y0 + h - (t[i] - lo) / z * h); po[i] = i / (float) (n - 1); ba[i] = Prognoza.barwa(t[i]); }
            s.moveTo(px[0], py[0]);
            for (int i = 0; i < n - 1; i++) {
                int a = Math.max(0, i - 1), d = Math.min(n - 1, i + 2);
                s.cubicTo(px[i] + (px[i + 1] - px[a]) / 6, py[i] + (py[i + 1] - py[a]) / 6, px[i + 1] - (px[d] - px[i]) / 6, py[i + 1] - (py[d] - py[i]) / 6, px[i + 1], py[i + 1]);
            }
            l.setStyle(Paint.Style.STROKE); l.setStrokeWidth(5); l.setStrokeCap(Paint.Cap.ROUND);
            l.setShader(new LinearGradient(px[0], 0, px[n - 1], 0, ba, po, Shader.TileMode.CLAMP));
            kx = px[0]; ky = py[0]; kol = ba[0];
        }
        @Override protected void onDraw(Canvas k) {
            if (s.isEmpty()) return;
            k.translate(0, 2); c.setStyle(Paint.Style.STROKE); c.setStrokeWidth(5); c.setColor(0x33000000); k.drawPath(s, c); k.translate(0, -2);
            k.drawPath(s, l);
            c.setStyle(Paint.Style.FILL); c.setColor(kol); k.drawCircle(kx, ky, 10, c); c.setColor(0xFFFFFFFF); k.drawCircle(kx, ky, 6, c);
        }
    }
}
