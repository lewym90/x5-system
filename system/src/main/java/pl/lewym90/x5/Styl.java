package pl.lewym90.x5;

import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Wygląd ekranów poza Startem (Muzyka, Telefon, Aplikacje, Ustawienia, test) w wybranym wyglądzie Startu (od 1.8):
 * tło, nagłówek z zegarem, dok i przyciski. Barwy i karty są w Motywie i Ui (karta, kafel, kafelAkcent),
 * czcionki zmienia Ui.czcionkiStylu. „Obecny” buduje dalej Glowna po staremu.
 *   Mapa w tle – mapa za szkłem, dok-pigułka;  Zegary X5 – lakier, chrom, klawisze z pomarańczowym podświetleniem;
 *   Nastrój – barwy okładki w tle, mleczne karty i pigułki;  Szyba – droga za szybą, cienkie linie, poświata.
 */
final class Styl {
    static final int W = 1280, H = 720;
    final Glowna g;
    final Motyw m;
    final String s;
    final boolean jasny;
    /** Góra dokum (treść ekranu kończy się nad nim). */
    final int dokGora;
    MapaView mapa;            // tło „Mapy w tle” (Glowna przesuwa ją z GPS)
    private ImageView plamy;  // tło „Nastroju”
    private String barwyKlucz = "";

    Styl(Glowna g) {
        this.g = g; this.m = g.m; this.s = m.styl; jasny = !m.ciemny;
        switch (s) {
            case StartNowy.ZEGARY: dokGora = H - 20 - 84; break;
            case StartNowy.NASTROJ: dokGora = H - 26 - 66; break;
            case StartNowy.SZYBA: dokGora = H - 88; break;
            case StartNowy.MAPA: dokGora = H - 22 - 88; break;
            case StartNowy.CERAMIKA: dokGora = 584; break;
            default: dokGora = 610;
        }
    }

    boolean klasyczny() { return s.equals(StartNowy.KLASYCZNY); }

    // ================================================================== tło
    void tlo(FrameLayout e) {
        switch (s) {
            case StartNowy.MAPA: {
                mapa = new MapaView(g, jasny ? MapaOffline.JASNA : MapaOffline.GRANAT, m.akcent, false);
                mapa.auto(0.5f, 0.905f);   // auto schowane pod dokiem – mapa jest tłem, nie ma udawać nawigacji
                Ui.w(e, mapa, 0, 0, W, H);
                int mg = jasny ? 0xF4F6F9 : 0x060910;
                View v = new View(g);
                v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { 0xD9000000 | mg, 0xB8000000 | mg, 0xE0000000 | mg }));
                Ui.w(e, v, 0, 0, W, H);
                break;
            }
            case StartNowy.ZEGARY: {
                View lak = new View(g);
                GradientDrawable lg = new GradientDrawable();
                lg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
                lg.setGradientCenter(0.5f, 1f);
                lg.setGradientRadius(900);
                lg.setColors(jasny ? new int[] { 0xFFF6F7F9, 0xFFD5D8DD } : new int[] { 0xFF111215, 0xFF000000 });
                lak.setBackground(lg);
                Ui.w(e, lak, 0, 0, W, H);
                break;
            }
            case StartNowy.NASTROJ: {
                plamy = new ImageView(g);
                plamy.setScaleType(ImageView.ScaleType.FIT_XY);
                Ui.w(e, plamy, 0, 0, W, H);
                View c = new View(g);
                c.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, jasny ? new int[] { 0x4DFFFFFF, 0x99F4F5F8 } : new int[] { 0x7305040C, 0xB305040C }));
                Ui.w(e, c, 0, 0, W, H);
                barwyKlucz = "";
                odswiezTlo();
                break;
            }
            case StartNowy.CERAMIKA:
                Ui.w(e, new Ceramika.TloEkranu(g, !jasny, false), 0, 0, W, H);   // wcięcie tylko na Starcie – tu w nagłówku są tytuł i przyciski
                break;
            case StartNowy.SZYBA: {
                Ui.w(e, new StartSzyba.Droga(g, g.nocTeraz(), jasny), 0, 0, W, H);
                View c = new View(g);
                c.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, jasny ? new int[] { 0xA6EEF2F7, 0xD9E6ECF3 } : new int[] { 0xB303050B, 0xE603050B }));
                Ui.w(e, c, 0, 0, W, H);
                break;
            }
            default:
        }
    }

    /** „Nastrój”: barwy tła z okładki tego, co gra (płynnie, przy zmianie utworu). */
    void odswiezTlo() {
        if (plamy == null) return;
        Glowna.Muz mz = g.muzyka();
        String kl = mz.jest ? mz.klucz + (mz.zastepcza ? "" : "#" + (mz.okladka == null ? 0 : mz.okladka.getGenerationId())) : "-";
        if (kl.equals(barwyKlucz)) return;
        barwyKlucz = kl;
        int[] b = mz.jest && !mz.zastepcza ? StartNowy.barwy(mz.okladka) : null;
        int ak = Motyw.akcentCiemny(m.kolor);
        int[] k = b != null ? b : (jasny ? new int[] { ak, 0xFF3D6FB0, 0xFF7A5BB0 } : new int[] { StartNowy.przyciemnij(ak, 0.8f), 0xFF2F2A6B, 0xFF1F5F7A });
        Bitmap p = StartNowy.plamy(jasny ? StartNowy.pastel(k) : k, 64, 36, jasny ? 0xFFEEF0F5 : 0xFF0D0B1A);
        StartNowy.zmienObraz(plamy, p);
    }

    // ================================================================== nagłówek
    /** Przycisk Start, tytuł ekranu i zegar (zwraca pole zegara – Glowna odświeża je co minutę). */
    TextView naglowek(FrameLayout e, String tytul) {
        int mx = margines();
        View dom = guzik(R.drawable.ic_home, 60, false);
        dom.setOnClickListener(v -> g.pokaz("start"));
        Ui.w(e, dom, mx, 14, 60, 60);
        TextView t = Ui.tekst(g, tytul, s.equals(StartNowy.SZYBA) ? 24 : 30, m.txt, Ui.J500);
        if (s.equals(StartNowy.SZYBA)) t.setLetterSpacing(0.06f);
        Ui.w(e, t, mx + 82, s.equals(StartNowy.SZYBA) ? 28 : 24, 420, 44);
        if (s.equals(StartNowy.ZEGARY)) {
            Ui.w(e, Ui.kreska(g, m.akcent), mx + 84, 66, 44, 3);
            View ch = new View(g);   // chromowana kreska pod nagłówkiem
            ch.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { 0x00FFFFFF, jasny ? 0x66000000 : 0x59FFFFFF, 0x00FFFFFF }));
            Ui.w(e, ch, 0, 86, W, 1);
        }
        boolean cer = s.equals(StartNowy.CERAMIKA);
        Typeface fz = s.equals(StartNowy.NASTROJ) ? Ui.ZEGAR : cer ? Ui.J600 : Ui.J300;
        TextView z = Ui.tekst(g, "", s.equals(StartNowy.NASTROJ) ? 58 : cer ? 44 : 50, m.txt, fz);
        if (cer) z.setLetterSpacing(-0.02f);
        z.setFontFeatureSettings("lnum");
        z.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        z.setEllipsize(null);
        if (s.equals(StartNowy.SZYBA)) { z.setShadowLayer(22, 0, 0, jasny ? 0xB3FFFFFF : 0x738FE6FF); z.setPadding(24, 0, 0, 0); }
        Ui.w(e, z, W - mx - 260, 8, 260, 72);
        if (s.equals(StartNowy.SZYBA)) Ui.w(e, Ui.kreska(g, (jasny ? 0x24000000 : 0x29000000) | (m.txt & 0xFFFFFF)), 0, 86, W, 1);
        return z;
    }

    int margines() {
        switch (s) {
            case StartNowy.NASTROJ: return 44;
            case StartNowy.SZYBA: return 40;
            case StartNowy.MAPA: return 28;
            default: return 24;
        }
    }

    // ================================================================== dok
    /** Dok jak na Starcie danego wyglądu; aktywny = nazwa bieżącego ekranu („Telefon”, „Aplikacje”…) albo null. */
    void dok(FrameLayout e, String aktywny) {
        switch (s) {
            case StartNowy.MAPA: dokMapa(e, aktywny); break;
            case StartNowy.ZEGARY: dokZegary(e, aktywny); break;
            case StartNowy.NASTROJ: dokNastroj(e, aktywny); break;
            case StartNowy.SZYBA: dokSzyba(e, aktywny); break;
            case StartNowy.CERAMIKA: dokCeramika(e, aktywny); break;
            default:
        }
    }

    private void dokMapa(FrameLayout e, String akt) {
        int txt = m.txt, ak = m.akcent;
        LinearLayout d = Ui.poziom(g, 6);
        d.setGravity(Gravity.CENTER_VERTICAL);
        d.setPadding(8, 8, 8, 8);
        d.setBackground(Ui.pelne(jasny ? 0xEBFFFFFF : 0xE60B0E14, 48, m.ramka, 1));
        LinearLayout dom = Ui.poziom(g, 12);
        dom.setGravity(Gravity.CENTER);
        dom.setPadding(26, 0, 26, 0);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { StartNowy.jasniej(ak), ak });
        gd.setCornerRadius(36);
        dom.setBackground(gd);
        dom.addView(Ui.ikona(g, R.drawable.ic_home, m.naAkc, 28));
        dom.addView(Ui.tekst(g, "Do domu", 20, m.naAkc, Ui.J500));
        dom.setOnClickListener(v -> g.akcjaDoku(0));
        StartNowy.nacisk(dom);
        d.addView(dom, Ui.lp(Ui.WRAP, 72));
        d.addView(Ui.kreska(g, jasny ? 0x1F000000 : 0x1FFFFFFF), Ui.lpM(1, 36, 4, 0, 4, 0));
        for (int i = 1; i < 6; i++) {
            boolean a = StartNowy.DOK[i].equals(akt);
            LinearLayout b = Ui.poziom(g, 10);
            b.setGravity(Gravity.CENTER);
            b.setPadding(a ? 22 : 0, 0, a ? 24 : 0, 0);
            b.addView(Ui.ikona(g, StartNowy.DOK_IK[i], a ? ak : txt, 30));
            if (a) { b.addView(Ui.tekst(g, StartNowy.DOK[i], 19, txt, Ui.J500)); b.setBackground(Ui.pelne((ak & 0xFFFFFF) | 0x26000000, 36, 0, 0)); }
            final int nr = i;
            b.setOnClickListener(v -> g.akcjaDoku(nr));
            StartNowy.nacisk(b);
            d.addView(b, Ui.lp(a ? Ui.WRAP : 72, 72));
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.WRAP, 88);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL; lp.bottomMargin = 22;
        e.addView(d, lp);
    }

    private void dokZegary(FrameLayout e, String akt) {
        int sz = (W - 48 - 5 * 10);
        int domW = Math.round(sz * 1.35f / 6.35f), kW = Math.round(sz / 6.35f);
        int x = 24;
        for (int i = 0; i < 6; i++) {
            boolean a = i == 0 || StartNowy.DOK[i].equals(akt);
            FrameLayout k = new FrameLayout(g);
            k.setBackground(klawisz(14));
            LinearLayout r = Ui.poziom(g, 12);
            r.setGravity(Gravity.CENTER);
            r.addView(Ui.ikona(g, StartNowy.DOK_IK[i], m.akcent, 28));
            r.addView(Ui.tekst(g, StartNowy.DOK[i], 21, i > 0 && a ? m.akcent : jasny ? 0xFF2A2D31 : 0xFFD9DBDF, Ui.J400));
            k.addView(r, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            if (a) {
                View led = Ui.kreska(g, m.akcent);
                FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(Ui.MATCH, 3); ll.setMargins(22, 9, 22, 0);
                k.addView(led, ll);
            }
            final int nr = i;
            k.setOnClickListener(v -> g.akcjaDoku(nr));
            StartNowy.nacisk(k);
            int ww = i == 0 ? domW : kW;
            Ui.w(e, k, x, H - 20 - 84, ww, 84);
            x += ww + 10;
        }
    }

    private void dokNastroj(FrameLayout e, String akt) {
        int pig = jasny ? 0x99FFFFFF : 0x1AFFFFFF, ramka = jasny ? 0x1A000000 : 0x24FFFFFF;
        LinearLayout d = Ui.poziom(g, 8);
        for (int i = 0; i < 6; i++) {
            LinearLayout b = Ui.poziom(g, 12);
            b.setGravity(Gravity.CENTER);
            boolean dom = i == 0, a = StartNowy.DOK[i].equals(akt);
            b.setBackground(Ui.pelne(dom ? m.txt : pig, 33, dom ? 0 : a ? m.txt : ramka, a ? 2 : 1));
            b.addView(Ui.ikona(g, StartNowy.DOK_IK[i], dom ? m.naAkc : m.txt, 26));
            b.addView(Ui.tekst(g, StartNowy.DOK[i], 20, dom ? m.naAkc : m.txt, dom || a ? Ui.J500 : Ui.J400));
            final int nr = i;
            b.setOnClickListener(v -> g.akcjaDoku(nr));
            StartNowy.nacisk(b);
            d.addView(b, Ui.lpW(0, 66, 1));
        }
        Ui.w(e, d, 44, H - 26 - 66, W - 44 - 36, 66);
    }

    private void dokSzyba(FrameLayout e, String akt) {
        int lin = m.txt & 0xFFFFFF;
        FrameLayout dok = Ui.w(e, new FrameLayout(g), 0, H - 88, W, 88);
        dok.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, jasny ? new int[] { 0x99FFFFFF, 0xF2F4F7FA } : new int[] { 0x9903050B, 0xF203050B }));
        Ui.w(dok, Ui.kreska(g, 0x24000000 | lin), 0, 0, W, 1);
        int sz = W / 6;
        for (int i = 0; i < 6; i++) {
            LinearLayout b = Ui.poziom(g, 12);
            b.setGravity(Gravity.CENTER);
            boolean dom = i == 0, a = StartNowy.DOK[i].equals(akt);
            b.addView(Ui.ikona(g, StartNowy.DOK_IK[i], dom || a ? m.txt : m.sub, 24));
            TextView tt = Ui.tekst(g, StartNowy.DOK[i], 17, dom || a ? m.txt : m.sub, Ui.J400);
            tt.setLetterSpacing(0.04f);
            b.addView(tt);
            final int nr = i;
            b.setOnClickListener(v -> g.akcjaDoku(nr));
            StartNowy.nacisk(b);
            Ui.w(dok, b, i * sz, 0, sz, 88);
            if (i > 0) Ui.w(dok, Ui.kreska(g, 0x1F000000 | lin), i * sz, 26, 1, 36);
            if (dom || a) Ui.w(dok, Ui.kreska(g, m.akcent), i * sz + Math.round(sz * 0.3f), 0, Math.round(sz * 0.4f), 2);
        }
    }

    /** „Ceramika”: jedna uniesiona listwa; „Do domu” jako miedziany, wypukły klawisz, aktywny ekran – miedziane podświetlenie. */
    private void dokCeramika(FrameLayout e, String akt) {
        FrameLayout d = Ui.w(e, new FrameLayout(g), 26, dokGora, W - 52, H - 20 - dokGora);
        d.setBackground(Ceramika.karta(!jasny, 30));
        LinearLayout r = Ui.poziom(g, 0);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(10, 10, 10, 10);
        r.setClipChildren(false);
        for (int i = 0; i < 6; i++) {
            boolean dom = i == 0, a = StartNowy.DOK[i].equals(akt);
            if (i >= 2) r.addView(Ui.kreska(g, m.ramka), Ui.lpM(2, 58, 0, 0, 0, 0));
            LinearLayout b = Ui.pion(g, 8);
            b.setGravity(Gravity.CENTER);
            if (dom) b.setBackground(Ceramika.akcent(!jasny, 22));
            else if (a) b.setBackground(Ui.pelne(m.akcentA(jasny ? 0x1F : 0x2E), 22, 0, 0));
            int kol = dom ? 0xFFFFFFFF : a ? m.akcent : m.txt;
            ImageView ik = Ui.ikona(g, StartNowy.DOK_IK[i], kol, 34);
            b.addView(ik, Ui.lp(34, 34));
            TextView et = Ui.tekst(g, StartNowy.DOK[i], 22, kol, dom || a ? Ui.J500 : Ui.J400);
            et.setGravity(Gravity.CENTER);
            b.addView(et);
            final int nr = i;
            b.setOnClickListener(v -> g.akcjaDoku(nr));
            StartNowy.nacisk(b);
            LinearLayout.LayoutParams lp = Ui.lpW(0, Ui.MATCH, dom ? 1.15f : 1f);
            if (dom) lp.rightMargin = 12;
            r.addView(b, lp);
        }
        d.addView(r, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    // ================================================================== przyciski
    /** Tło z obwódką (pierścień) na wierzchu – miedziany pierścień „graj” w „Ceramice”. */
    static Drawable pierscien(Drawable spod, int kolor, int gr) {
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(0);
        o.setStroke(gr, kolor);
        return new LayerDrawable(new Drawable[] { spod, o });
    }

    /** Klawisz jak w konsoli E53 (czarny albo srebrny). */
    Drawable klawisz(float r) {
        GradientDrawable kg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                jasny ? new int[] { 0xFFFFFFFF, 0xFFE9EBEE, 0xFFD7DADF } : new int[] { 0xFF2B2D31, 0xFF17181B, 0xFF101113 });
        kg.setCornerRadius(r);
        kg.setStroke(1, jasny ? 0x33000000 : 0x1FFFFFFF);
        return kg;
    }

    /** Okrągły przycisk (Start w nagłówku, poprzedni / następny…); glowny = graj (wypełniony). */
    View guzik(int ikona, int rozm, boolean glowny) {
        ImageView v = new ImageView(g);
        v.setImageResource(ikona);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Math.round(rozm * (glowny ? 0.32f : 0.30f));
        v.setPadding(pad, pad, pad, pad);
        int ik;
        if (glowny) {
            switch (s) {
                case StartNowy.MAPA: {
                    GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { StartNowy.jasniej(m.akcent), m.akcent });
                    gd.setShape(GradientDrawable.OVAL);
                    v.setBackground(gd); ik = m.naAkc; break;
                }
                case StartNowy.ZEGARY: {
                    GradientDrawable kg = (GradientDrawable) klawisz(0);
                    kg.setShape(GradientDrawable.OVAL);
                    kg.setStroke(3, m.akcent);
                    v.setBackground(kg); ik = m.akcent; break;
                }
                case StartNowy.CERAMIKA: {   // jak „graj” w makiecie: wypukłe kółko z miedzianym pierścieniem
                    v.setBackground(pierscien(Ceramika.owal(!jasny), m.akcent, 3));
                    ik = m.akcent; break;
                }
                default: v.setBackground(StartNowy.owal(m.txt, 0, 0)); ik = m.naAkc;
            }
        } else {
            if (s.equals(StartNowy.CERAMIKA)) { v.setBackground(Ceramika.owal(!jasny)); ik = m.txt; }
            else if (s.equals(StartNowy.ZEGARY)) { GradientDrawable kg = (GradientDrawable) klawisz(0); kg.setShape(GradientDrawable.OVAL); v.setBackground(kg); ik = m.txt; }
            else { v.setBackground(StartNowy.owal(s.equals(StartNowy.SZYBA) ? (jasny ? 0x80FFFFFF : 0x0FD6F4FF) : m.kafel1, m.ramka, 1)); ik = m.txt; }
        }
        v.setColorFilter(ik);
        StartNowy.nacisk(v);
        return v;
    }
}
