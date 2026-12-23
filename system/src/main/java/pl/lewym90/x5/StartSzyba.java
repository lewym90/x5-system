package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * D. „Szyba” – jak wyświetlacz przezierny: droga w perspektywie, świecąca wstęga pokazuje, gdzie skręcić
 * (wg rodzaju manewru; skrzyżowanie przybliża się, gdy zostaje mniej niż 600 m), horyzont z łuną miasta,
 * cienkie jasnobłękitne litery. Bez prowadzenia wielki zegar wisi nad drogą.
 */
final class StartSzyba extends StartNowy {
    // noc: jasnobłękitne litery na granatowym niebie; dzień (jasny motyw): granatowe na jasnym niebie
    final int LOD, LOD2, SUB, DIM, BURSZTYN, LINIA, CIEN;
    private Typeface e2, e4, e6;
    private Droga droga;
    private LinearLayout kal, zegRog, srodek, predk, prawyDol, dokadP;
    private Widoki.Pasy mPasy;
    private TextView kKiedy, kTyt, kOpis, rZeg, rData, sDuzy, sJedn, sLinia, vPred, znak, eGodz, eOpis, cele;
    private TextView mTyt, mWyk;
    private ImageView ivGrajD;
    private View postep, postepTlo;

    StartSzyba(Glowna g) {
        super(g);
        LOD = jasny ? 0xFF0B2545 : 0xFFD6F4FF; LOD2 = jasny ? 0xFF1F6FD1 : 0xFF8FE6FF;
        SUB = jasny ? 0x9E0B2545 : 0x94D6F4FF; DIM = jasny ? 0x600B2545 : 0x57D6F4FF;
        BURSZTYN = jasny ? 0xFFC2651A : 0xFFFFB14A;
        LINIA = jasny ? 0x0B2545 : 0xD6F4FF;   // kolor kresek bez kanału alfa
        CIEN = jasny ? 0xB3FFFFFF : 0x738FE6FF;
    }

    @Override int tlo() { return jasny ? 0xFFC9D2DC : 0xFF03050B; }

    @Override void buduj() {
        e2 = Ui.font(g, "enc200"); e4 = Ui.font(g, "enc400"); e6 = Ui.font(g, "enc600");
        droga = new Droga(g, g.nocTeraz(), jasny);
        droga.setOnClickListener(v -> g.otworzNawigacje());
        Ui.w(e, droga, 0, 0, W, H);

        // lewy górny róg: wpis z Kalendarza (bez prowadzenia) albo zegar (gdy prowadzi)
        kal = Ui.pion(g, 0);
        kKiedy = t("", 16, BURSZTYN, e4); kKiedy.setLetterSpacing(0.06f);
        kTyt = Ui.auto(t("", 24, LOD, e4), 18);
        kOpis = t("", 15, SUB, e4);
        kal.addView(kKiedy); kal.addView(kTyt, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0)); kal.addView(kOpis, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
        kal.setOnClickListener(v -> { if (!man().on) kalendarzKarta(); });
        Ui.w(e, kal, 40, 30, 450, Ui.WRAP);   // do x 490 – dalej jest duży zegar
        zegRog = Ui.pion(g, 0);
        rZeg = t("", 64, LOD, e2); rZeg.setLetterSpacing(0.03f);
        rData = t("", 15, SUB, e4); rData.setLetterSpacing(0.08f);
        zegRog.addView(rZeg); zegRog.addView(rData, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 10, 0, 0));
        Ui.w(e, zegRog, 40, 28, 520, Ui.WRAP);
        g.status.przy(rZeg, false, false);

        // prawy górny róg: muzyka
        LinearLayout mt = Ui.pion(g, 4);
        mt.setGravity(Gravity.END);
        mTyt = Ui.auto(t("", 22, LOD, e4), 17); mTyt.setGravity(Gravity.END);
        mWyk = Ui.auto(t("", 15, SUB, e4), 13); mWyk.setGravity(Gravity.END);
        mt.addView(mTyt, Ui.lp(Ui.MATCH, Ui.WRAP)); mt.addView(mWyk, Ui.lp(Ui.MATCH, Ui.WRAP));
        mt.setOnClickListener(v -> g.pokaz("muzyka"));
        ImageView prev = guzik(R.drawable.ic_prev, 54, 0, LOD, 0x47000000 | LINIA, 0.3f);
        prev.setOnClickListener(v -> g.odt.poprzedni());
        ivGrajD = guzik(R.drawable.ic_pause, 54, LOD, jasny ? 0xFFFFFFFF : 0xFF03050B, 0, 0.3f);
        ivGrajD.setOnClickListener(v -> { if (g.odt.gra()) g.nawi.glos.uzytkownik(); g.odt.przelacz(); });
        ImageView next = guzik(R.drawable.ic_next, 54, 0, LOD, 0x47000000 | LINIA, 0.3f);
        next.setOnClickListener(v -> g.odt.nastepny());
        LinearLayout k = Ui.poziom(g, 6);
        k.addView(prev, Ui.lp(54, 54)); k.addView(ivGrajD, Ui.lp(54, 54)); k.addView(next, Ui.lp(54, 54));
        Ui.w(e, k, W - 40 - 174, 30, 174, 54);
        Ui.w(e, mt, W - 40 - 174 - 18 - 400, 30, 400, 56);
        postepTlo = Ui.kreska(g, 0x26000000 | LINIA);
        Ui.w(e, postepTlo, W - 40 - 354, 98, 354, 2);
        postep = Ui.kreska(g, LOD2);
        Ui.w(e, postep, W - 40 - 354, 98, 0, 2);

        // środek: odległość do manewru albo zegar
        srodek = Ui.pion(g, 0);
        srodek.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout r = Ui.poziom(g, 8);
        r.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sDuzy = t("", 118, LOD, e2); sDuzy.setLetterSpacing(-0.02f);
        sDuzy.setShadowLayer(24, 0, 0, CIEN);
        sDuzy.setPadding(28, 20, 28, 20);   // miejsce na poświatę (inaczej ucina się w prostokąt)
        g.status.przy(sDuzy, false, false, () -> !man().on);   // bez prowadzenia duża liczba to zegar
        sJedn = t("", 40, SUB, e2);
        r.addView(sDuzy); r.addView(sJedn, Ui.lpM(Ui.WRAP, Ui.WRAP, -24, 0, 0, 34));
        srodek.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        sLinia = Ui.auto(t("", 26, LOD, e4), 19); sLinia.setGravity(Gravity.CENTER);
        sLinia.setOnClickListener(v -> { if (!man().on) g.pokaz("pogoda"); });
        g.doPogody(rData);
        srodek.addView(sLinia, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, -12, 0, 0));
        mPasy = new Widoki.Pasy(g, 52, 58, LOD2, (LOD & 0xFFFFFF) | 0x4D000000, (LOD & 0xFFFFFF) | 0x33000000, (LOD2 & 0xFFFFFF) | 0x1F000000, e4);
        srodek.addView(mPasy, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 14, 0, 0));
        srodek.setOnClickListener(v -> g.otworzNawigacje());
        Ui.w(e, srodek, 160, 76, W - 320, Ui.WRAP);

        // lewy dół: prędkość i ograniczenie
        predk = Ui.poziom(g, 18);
        predk.setGravity(Gravity.BOTTOM);
        znak = t("", 22, BURSZTYN, e6);
        znak.setGravity(Gravity.CENTER);
        znak.setBackground(owal(0, BURSZTYN, 4));
        predk.addView(znak, Ui.lpM(58, 58, 0, 0, 0, 6));
        vPred = t("", 96, LOD, e2);
        predk.addView(vPred);
        predk.addView(t("km/h", 16, SUB, e4), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 0, 0, 8));
        predk.setOnClickListener(x -> g.otworzKomputer());
        Ui.w(e, predk, 40, H - 104 - 128, 520, 128);

        // prawy dół: przyjazd albo „Dokąd jedziemy?”
        prawyDol = Ui.pion(g, 0);
        prawyDol.setGravity(Gravity.END);
        eGodz = Ui.auto(t("", 44, LOD, e2), 22); eGodz.setGravity(Gravity.END);
        eOpis = t("", 16, SUB, e4); eOpis.setGravity(Gravity.END);
        prawyDol.addView(eGodz, Ui.lp(Ui.MATCH, Ui.WRAP)); prawyDol.addView(eOpis, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
        prawyDol.setOnClickListener(v -> g.otworzNawigacje());
        Ui.w(e, prawyDol, W - 40 - 520, H - 116 - 82, 520, 82);
        dokadP = Ui.pion(g, 8);
        dokadP.setGravity(Gravity.END);
        LinearLayout pole = Ui.poziom(g, 14);
        pole.setGravity(Gravity.CENTER_VERTICAL);
        pole.setPadding(26, 0, 26, 0);
        pole.setBackground(szklo(jasny ? 0xA6FFFFFF : 0x14D6F4FF, 30, 0x66000000 | LINIA));
        pole.addView(Ui.ikona(g, R.drawable.ic_nav, LOD, 22));
        pole.addView(t("Dokąd jedziemy?", 20, LOD, e4));
        pole.setOnClickListener(v -> dokad());
        nacisk(pole);
        dokadP.addView(pole, Ui.lp(Ui.WRAP, 60));
        cele = t("", 16, SUB, e4); cele.setGravity(Gravity.END);
        dokadP.addView(cele, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.w(e, dokadP, W - 40 - 520, H - 116 - 92, 520, 96);

        // dok: cienki pasek z napisami
        FrameLayout dok = Ui.w(e, new FrameLayout(g), 0, H - 88, W, 88);
        dok.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, jasny ? new int[] { 0x99FFFFFF, 0xF2F4F7FA } : new int[] { 0x9903050B, 0xF203050B }));
        Ui.w(dok, Ui.kreska(g, 0x24000000 | LINIA), 0, 0, W, 1);
        int sz = W / 6;
        for (int i = 0; i < 6; i++) {
            LinearLayout b = Ui.poziom(g, 12);
            b.setGravity(Gravity.CENTER);
            boolean dom = i == 0;
            b.addView(Ui.ikona(g, DOK_IK[i], dom ? LOD : SUB, 24));
            TextView tt = t(DOK[i], 17, dom ? LOD : SUB, e4);
            tt.setLetterSpacing(0.04f);
            b.addView(tt);
            final int nr = i;
            b.setOnClickListener(v -> g.akcjaDoku(nr));
            nacisk(b);
            Ui.w(dok, b, i * sz, 0, sz, 88);
            if (i > 0) Ui.w(dok, Ui.kreska(g, 0x1F000000 | LINIA), i * sz, 26, 1, 36);
            if (dom) { View l = Ui.kreska(g, LOD2); Ui.w(dok, l, Math.round(sz * 0.3f), 0, Math.round(sz * 0.4f), 2); }
        }
        odswiez(WSZYSTKO);
    }

    @Override void odswiez(int co) {
        Man x = man();
        if ((co & (NAWI | ZEGAR)) != 0) {
            kal.setVisibility(x.on ? View.GONE : View.VISIBLE);
            zegRog.setVisibility(x.on ? View.VISIBLE : View.GONE);
            prawyDol.setVisibility(x.on ? View.VISIBLE : View.GONE);
            dokadP.setVisibility(x.on ? View.GONE : View.VISIBLE);
        }
        if ((co & (ZEGAR | POGODA)) != 0) droga.noc(g.nocTeraz());
        if ((co & (ZEGAR | POGODA | NAWI)) != 0) {
            rZeg.setText(godzina());
            rData.setText(data() + (g.pogoda == null ? "" : ", " + temp()));
            mPasy.ustaw(x.on ? x.pasy : null, x.pasyMij);
            if (!x.on) {
                sDuzy.setText(godzina()); sJedn.setText("");
                Dane.Pogoda p = g.pogoda;
                int ko = kolorOstrzezenia();
                SpannableStringBuilder sb = new SpannableStringBuilder();
                dopisz(sb, data() + ", ", SUB);
                if (p == null) dopisz(sb, "pobieram pogodę…", SUB);
                else dopisz(sb, temp() + ", " + (ko != 0 ? zdanie(p.status).toLowerCase(PL) : p.linia2.replace(" · ", ", ").toLowerCase(PL)), ko != 0 ? ko : LOD);
                sLinia.setText(sb);
            }
        }
        if ((co & (KAL | ZEGAR)) != 0) {
            Object[] k = kalendarz();
            kKiedy.setText((String) k[0]); kTyt.setText((String) k[1]); kOpis.setText((String) k[2]);
            kKiedy.setTextColor(k[3] != null ? BURSZTYN : SUB);
            kOpis.setVisibility(((String) k[2]).isEmpty() ? View.GONE : View.VISIBLE);
        }
        if ((co & MUZ) != 0) {
            Glowna.Muz s = g.muzyka();
            mTyt.setText(s.jest ? (s.tytul.isEmpty() ? "—" : krotkiTytul(s.tytul)) : s.dostep ? "Nic nie gra" : "Muzyka");
            mWyk.setText(s.jest ? (s.wyk.isEmpty() ? (s.zrodlo.equalsIgnoreCase(s.tytul) ? "" : s.zrodlo) : s.wyk + ", " + s.zrodlo) : s.dostep ? "stuknij, żeby wybrać źródło" : "włącz dostęp do powiadomień");
            ivGrajD.setImageResource(s.jest && s.gra ? R.drawable.ic_pause : R.drawable.ic_play);
            ((View) mTyt.getParent()).setOnClickListener(v -> { if (s.dostep) g.pokaz("muzyka"); else dostepPowiadomien(); });
        }
        if ((co & (MUZ | POSTEP)) != 0) {
            long d = g.odt.jest() ? g.odt.dlugosc() : 0, p = g.odt.jest() ? g.odt.pozycja() : 0;
            boolean ma = d > 0;
            postepTlo.setVisibility(ma ? View.VISIBLE : View.INVISIBLE); postep.setVisibility(ma ? View.VISIBLE : View.INVISIBLE);
            if (ma) { FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) postep.getLayoutParams(); int nw = Math.round(354 * Math.min(1f, p / (float) d)); if (lp.width != nw) { lp.width = nw; postep.setLayoutParams(lp); } }
        }
        if ((co & NAWI) != 0) {
            if (x.on) {
                String[] l = liczba(x.dyst);
                sDuzy.setText(l[0]); sJedn.setText(l[1]);
                String[] ku = StartZegary.kierunekIUlica(x.tekst);
                SpannableStringBuilder sb = new SpannableStringBuilder();
                if (!ku[0].isEmpty()) { dopisz(sb, ku[0] + " w ", SUB); dopisz(sb, ku[1], LOD); } else dopisz(sb, ku[1], LOD);
                if (!x.znak.isEmpty()) dopisz(sb, "  " + x.znak, SUB);
                sLinia.setText(sb);
                eGodz.setText(x.eta.isEmpty() ? (x.linia.isEmpty() ? "" : x.linia) : x.eta);
                StringBuilder o = new StringBuilder(x.eta.isEmpty() ? "" : "przyjazd");
                if (!x.zostalo.isEmpty()) o.append(o.length() > 0 ? ", " : "").append(x.zostalo);
                if (!x.czas.isEmpty()) o.append(o.length() > 0 ? ", " : "").append(x.czas);
                eOpis.setText(o);
                droga.manewr(x.wlasna ? x.ikona : zgadnij(x.tekst), Nawigacja.metry(x.dyst));
            } else {
                droga.manewr(null, -1);
                List<String[]> c = szybkieCele(3);
                StringBuilder sb = new StringBuilder();
                for (String[] a : c) sb.append(sb.length() > 0 ? ", " : "").append(a[0]);
                cele.setText(sb);
                cele.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
            }
        }
        if ((co & (POZ | NAWI)) != 0) {
            int v = kmh();
            predk.setVisibility(v < 0 ? View.INVISIBLE : View.VISIBLE);
            vPred.setText(String.valueOf(Math.max(0, v)));
            znak.setText(x.lim);
            znak.setVisibility(x.lim.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private static void dopisz(SpannableStringBuilder sb, String s, int kol) {
        int a = sb.length();
        sb.append(s);
        sb.setSpan(new ForegroundColorSpan(kol), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Rodzaj manewru z tekstu powiadomienia (OsmAnd, Google…), gdy nie ma nazwy strzałki. */
    static String zgadnij(String t) {
        String s = t == null ? "" : t.toLowerCase(PL);
        if (s.contains("rondo")) return "roundabout";
        if (s.contains("zawr")) return "uturn";
        if (s.contains("lekko w prawo") || s.contains("trzymaj się prawej")) return "slight-right";
        if (s.contains("lekko w lewo") || s.contains("trzymaj się lewej")) return "slight-left";
        if (s.contains("w prawo")) return "right";
        if (s.contains("w lewo")) return "left";
        if (s.contains("cel") || s.contains("dotar")) return "arrive";
        return "straight";
    }

    // ================================================================== scena drogi
    static final class Droga extends View {
        private boolean noc;
        private final boolean jasny;
        private final int lod, lod2, kreski;   // napis, wstęga, linie drogi (bez alfy)
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[][] gwiazdy = new float[90][3];
        private final Path sylwetka = new Path();
        private final float[][] okna = new float[40][3];
        private String typ = null;
        private int metry = -1;
        private static final float HOR = 330, F = 640, CX = 640, CAM = 3.4f, L = -5.4f, R = 3.6f;

        Droga(Context c, boolean noc, boolean jasny) {
            super(c);
            this.noc = noc; this.jasny = jasny;
            lod = jasny ? 0xFF0B2545 : 0xFFD6F4FF; lod2 = jasny ? 0xFF1F6FD1 : 0xFF8FE6FF; kreski = jasny ? 0x0B2545 : 0xD6F4FF;
            Random r = new Random(7);
            for (float[] s : gwiazdy) { s[0] = r.nextFloat() * W; s[1] = r.nextFloat() * (HOR - 90); s[2] = r.nextFloat(); }
            float x = 0;
            sylwetka.moveTo(0, HOR);
            while (x < W) {
                float w = 14 + r.nextFloat() * 40, h = 4 + r.nextFloat() * (Math.abs(x - 760) < 260 ? 30 : 12);
                sylwetka.lineTo(x, HOR - h); sylwetka.lineTo(x + w, HOR - h);
                x += w;
            }
            sylwetka.lineTo(W, HOR); sylwetka.close();
            for (float[] o : okna) { o[0] = 480 + r.nextFloat() * 600; o[1] = HOR - 4 - r.nextFloat() * 24; o[2] = 0.2f + r.nextFloat() * 0.6f; }
        }

        void noc(boolean n) { if (n != noc) { noc = n; invalidate(); } }

        void manewr(String typ, int metry) {
            if ((typ == null ? "" : typ).equals(this.typ == null ? "" : this.typ) && Math.abs(metry - this.metry) < 10) return;
            this.typ = typ; this.metry = metry; invalidate();
        }

        private float px(float x, float z) { return CX + F * x / z; }
        private float py(float z) { return HOR + F * CAM / z; }

        private Path wielokat(List<float[]> a) {
            Path s = new Path();
            for (int i = 0; i < a.size(); i++) { float[] q = a.get(i); if (i == 0) s.moveTo(q[0], q[1]); else s.lineTo(q[0], q[1]); }
            s.close();
            return s;
        }

        private List<float[]> brzeg(float x, float z0, float z1, int n) {
            List<float[]> l = new ArrayList<>();
            for (int i = 0; i <= n; i++) { float z = (float) (z0 * Math.pow(z1 / z0, i / (double) n)); l.add(new float[] { px(x, z), py(z) }); }
            return l;
        }

        private void linia(Canvas c, List<float[]> pts, int kol, float w) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setColor(kol); p.setStrokeCap(Paint.Cap.ROUND);
            Path s = new Path();
            for (int i = 0; i < pts.size(); i++) { float[] q = pts.get(i); if (i == 0) s.moveTo(q[0], q[1]); else s.lineTo(q[0], q[1]); }
            c.drawPath(s, p);
        }

        @Override protected void onDraw(Canvas c) {
            p.setShader(null);
            boolean gw = noc && !jasny;   // gwiazdy i okna tylko nocą w ciemnym motywie
            // niebo
            p.setStyle(Paint.Style.FILL);
            int[] nb = jasny ? new int[] { 0xFF5E95CF, 0xFF8FB8E3, 0xFFC9DEF2, 0xFFE4EEF7 }
                    : noc ? new int[] { 0xFF02040A, 0xFF071029, 0xFF141E46, 0xFF2A2350 } : new int[] { 0xFF0A1B3E, 0xFF163262, 0xFF2D5590, 0xFF5D7FB0 };
            p.setShader(new LinearGradient(0, 0, 0, HOR, nb, new float[] { 0, 0.55f, 0.86f, 1 }, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, HOR, p);
            p.setShader(null);
            if (gw) for (float[] s : gwiazdy) { p.setColor(lod); p.setAlpha(Math.round(25 + s[2] * 130)); c.drawCircle(s[0], s[1], 0.3f + s[2] * 1.1f, p); }
            p.setAlpha(255);
            if (jasny) {   // słońce za mgiełką nad miastem
                p.setShader(new RadialGradient(990, HOR - 46, 230, new int[] { 0xCCFFFFFF, 0x55FFF4DC, 0x00FFF4DC }, new float[] { 0, 0.35f, 1 }, Shader.TileMode.CLAMP));
                c.drawCircle(990, HOR - 46, 230, p);
                p.setShader(null);
            }
            // łuna miasta
            p.setShader(new RadialGradient(640, HOR, 700, new int[] { jasny ? 0x66FFFFFF : noc ? 0x8C3B2A5E : 0x667D93C0, 0x003B2A5E }, null, Shader.TileMode.CLAMP));
            c.save(); c.scale(1f, 0.12f, 640, HOR); c.drawCircle(640, HOR, 700, p); c.restore();
            if (!jasny) {
                p.setShader(new RadialGradient(820, HOR, 260, new int[] { noc ? 0x29FFB14A : 0x1AFFE2B0, 0x00FFB14A }, null, Shader.TileMode.CLAMP));
                c.save(); c.scale(1f, 0.14f, 820, HOR); c.drawCircle(820, HOR, 260, p); c.restore();
            }
            p.setShader(null);
            p.setColor(jasny ? 0xFF93A7C2 : noc ? 0xFF060A18 : 0xFF14203A);
            c.drawPath(sylwetka, p);
            if (gw) for (float[] o : okna) { p.setColor(0xFFFFD08A); p.setAlpha(Math.round(o[2] * 255)); c.drawRect(o[0], o[1], o[0] + 1.6f, o[1] + 1.6f, p); }
            p.setAlpha(255);
            // ziemia
            p.setShader(new LinearGradient(0, HOR, 0, H, jasny ? new int[] { 0xFFE8EDF2, 0xFFDCE3EA, 0xFFCAD3DD } : new int[] { noc ? 0xFF0B1024 : 0xFF141C33, noc ? 0xFF060914 : 0xFF0B1122, 0xFF03050B }, new float[] { 0, 0.25f, 1 }, Shader.TileMode.CLAMP));
            c.drawRect(0, HOR, W, H, p);
            p.setShader(null);

            float zt = metry < 0 ? 30 : 12 + Math.min(metry, 600) / 600f * 18;   // skrzyżowanie przybliża się z odległością
            // jezdnia
            List<float[]> j = brzeg(L, 2.2f, 400, 40);
            List<float[]> jp = brzeg(R, 2.2f, 400, 40);
            for (int i = jp.size() - 1; i >= 0; i--) j.add(jp.get(i));
            p.setStyle(Paint.Style.FILL); p.setColor(jasny ? 0xFF9AA7B6 : 0xE60A1020);
            c.drawPath(wielokat(j), p);
            // poprzeczna ulica
            List<float[]> pop = new ArrayList<>();
            pop.add(new float[] { px(-60, zt - 5), py(zt - 5) }); pop.add(new float[] { px(60, zt - 5), py(zt - 5) });
            pop.add(new float[] { px(60, zt + 5), py(zt + 5) }); pop.add(new float[] { px(-60, zt + 5), py(zt + 5) });
            p.setColor(jasny ? 0xFFA4AFBC : 0xFF0C1326);
            c.drawPath(wielokat(pop), p);
            // krawędzie
            linia(c, brzeg(L, 2.2f, zt - 5, 30), 0x80000000 | kreski, 2.4f);
            linia(c, brzeg(R, 2.2f, zt - 5, 30), 0x80000000 | kreski, 2.4f);
            linia(c, brzeg(L, zt + 5, 400, 30), 0x47000000 | kreski, 1.4f);
            linia(c, brzeg(R, zt + 5, 400, 30), 0x47000000 | kreski, 1.4f);
            for (float zz : new float[] { zt - 5, zt + 5 }) {
                List<float[]> a = new ArrayList<>(); a.add(new float[] { px(-60, zz), py(zz) }); a.add(new float[] { px(L, zz), py(zz) }); linia(c, a, 0x4D000000 | kreski, 1.4f);
                List<float[]> b = new ArrayList<>(); b.add(new float[] { px(R, zz), py(zz) }); b.add(new float[] { px(60, zz), py(zz) }); linia(c, b, 0x4D000000 | kreski, 1.4f);
            }
            // przerywana środkowa
            p.setColor(0x73000000 | kreski);
            for (float z = 3; z < zt - 6; z *= 1.32f) {
                p.setStrokeWidth(Math.max(1, 27 / z));
                c.drawLine(px(-0.9f, z), py(z), px(-0.9f, z * 1.14f), py(z * 1.14f), p);
            }
            if (typ == null) {
                // bez prowadzenia: delikatnie podświetlony pas, którym jedziesz
                List<float[]> a = brzeg(0.75f, 2.6f, 380, 40), b = brzeg(2.9f, 2.6f, 380, 40);
                for (int i = b.size() - 1; i >= 0; i--) a.add(b.get(i));
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0, HOR, 0, H, lod2 & 0xFFFFFF, (lod2 & 0xFFFFFF) | (jasny ? 0x33000000 : 0x29000000), Shader.TileMode.CLAMP));
                c.drawPath(wielokat(a), p);
                p.setShader(null);
                return;
            }
            // wstęga trasy według rodzaju manewru
            List<float[]> os = new ArrayList<>();
            float x0 = 1.4f;
            for (int i = 0; i <= 50; i++) os.add(new float[] { x0, (float) (2.6 * Math.pow((zt - 3) / 2.6, i / 50.0)) });
            String t = typ;
            boolean prawo = t.contains("right"), lewo = t.contains("left");
            if (t.equals("roundabout")) {
                float rr = 4.6f, zc = zt + 2;
                os.clear();
                for (int i = 0; i <= 50; i++) os.add(new float[] { x0, (float) (2.6 * Math.pow((zc - rr) / 2.6, i / 50.0)) });
                // rondo: objazd prawą stroną (w Polsce przeciwnie do wskazówek zegara), zjazd prosto
                for (int i = 1; i <= 24; i++) { double a = -Math.PI / 2 + i / 24.0 * Math.PI; os.add(new float[] { (float) (Math.cos(a) * rr * 0.9 + 0.3), zc + (float) Math.sin(a) * rr }); }
                for (int i = 1; i <= 16; i++) os.add(new float[] { 0.3f, zc + rr + i * 4f });
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(0x59000000 | kreski);
                Path ring = new Path();
                for (int i = 0; i <= 48; i++) { double a = i / 48.0 * Math.PI * 2; float x = (float) Math.cos(a) * (rr + 1.6f), z = zc + (float) Math.sin(a) * (rr + 1.6f); if (i == 0) ring.moveTo(px(x, z), py(z)); else ring.lineTo(px(x, z), py(z)); }
                c.drawPath(ring, p);
            } else if (t.equals("uturn")) {
                float rr = 1.6f;
                for (int i = 1; i <= 24; i++) { double a = i / 24.0 * Math.PI; os.add(new float[] { x0 - rr + (float) Math.cos(a) * rr, zt - 3 + (float) Math.sin(a) * rr * 1.6f }); }
                for (int i = 1; i <= 20; i++) { float z = zt - 3 - i * ((zt - 5.5f) / 20); os.add(new float[] { x0 - 2 * rr, Math.max(2.8f, z) }); }
            } else if (t.startsWith("slight")) {
                float s = prawo ? 1 : -1;
                for (int i = 1; i <= 30; i++) { float z = zt - 3 + i * 2.2f; float dz = z - (zt - 3); os.add(new float[] { x0 + s * dz * dz * 0.012f, z }); }
            } else if (prawo || lewo) {
                float rr = prawo ? 4.2f : 6.8f, s = prawo ? 1 : -1;
                for (int i = 1; i <= 24; i++) { double a = i / 24.0 * Math.PI / 2; os.add(new float[] { x0 + s * (rr - rr * (float) Math.cos(a)), zt - 3 + rr * (float) Math.sin(a) }); }
                float[] k = os.get(os.size() - 1);
                for (int i = 1; i <= 30; i++) os.add(new float[] { k[0] + s * i * 2, k[1] });
            } else {
                for (int i = 1; i <= 30; i++) os.add(new float[] { x0, zt - 3 + i * (t.equals("arrive") ? 0.5f : 12f) });
            }
            List<float[]> lw = new ArrayList<>(), pw = new ArrayList<>(), lg = new ArrayList<>(), pg = new ArrayList<>();
            for (int i = 0; i < os.size(); i++) {
                float[] a = os.get(Math.max(0, i - 1)), b = os.get(Math.min(os.size() - 1, i + 1));
                float dx = b[0] - a[0], dz = b[1] - a[1], n = (float) Math.hypot(dx, dz);
                if (n < 1e-4) { dx = 0; dz = 1; n = 1; }
                dx /= n; dz /= n;
                float[] q = os.get(i);
                if (q[1] < 0.5f) continue;
                lw.add(new float[] { px(q[0] - dz * 0.62f, q[1] + dx * 0.62f), py(q[1] + dx * 0.62f) });
                pw.add(new float[] { px(q[0] + dz * 0.62f, q[1] - dx * 0.62f), py(q[1] - dx * 0.62f) });
                lg.add(new float[] { px(q[0] - dz * 1.3f, q[1] + dx * 1.3f), py(q[1] + dx * 1.3f) });
                pg.add(new float[] { px(q[0] + dz * 1.3f, q[1] - dx * 1.3f), py(q[1] - dx * 1.3f) });
            }
            for (int i = pw.size() - 1; i >= 0; i--) lw.add(pw.get(i));
            for (int i = pg.size() - 1; i >= 0; i--) lg.add(pg.get(i));
            p.setStyle(Paint.Style.FILL);
            int w2 = lod2 & 0xFFFFFF;
            p.setShader(new LinearGradient(0, HOR, 0, H, w2 | 0x1F000000, w2 | 0x26000000, Shader.TileMode.CLAMP));
            c.drawPath(wielokat(lg), p);   // poświata
            p.setShader(new LinearGradient(0, HOR, 0, H, w2 | (jasny ? 0x73000000 : 0x59000000), w2 | (jasny ? 0xC7000000 : 0x9E000000), Shader.TileMode.CLAMP));
            c.drawPath(wielokat(lw), p);
            p.setShader(null);
            // strzałki na wstędze
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(jasny ? 0xE6FFFFFF : 0xCC03050B);
            for (float z : new float[] { 7, 13, 21 }) {
                if (z > zt - 4) continue;
                float cx = px(x0, z), cy = py(z), sz = 70 / z;
                p.setStrokeWidth(Math.max(1.5f, 24 / z));
                Path a = new Path(); a.moveTo(cx - sz, cy + sz * 0.5f); a.lineTo(cx, cy - sz * 0.35f); a.lineTo(cx + sz, cy + sz * 0.5f);
                c.drawPath(a, p);
            }
            // znacznik miejsca manewru
            float mx = px(prawo ? 6 : lewo ? -6 : x0, zt), my = py(zt);
            p.setStyle(Paint.Style.FILL); p.setColor(w2 | 0x59000000); c.drawCircle(mx, my - 30, 11, p);
            p.setColor(lod2); c.drawCircle(mx, my - 30, 5, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); p.setColor(w2 | 0xB3000000); c.drawLine(mx, my - 26, mx, my - 6, p);
        }
    }
}
