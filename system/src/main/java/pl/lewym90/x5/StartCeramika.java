package pl.lewym90.x5;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Start „Ceramika” (od 1.9): matowa ceramika – jasna albo grafitowa – i jedna miedź. Cztery karty unoszą się nad tłem:
 *   lewa – manewr (strzałka, odległość, ulica, pasy, przyjazd) albo, bez prowadzenia, Kalendarz i ulubione cele;
 *   środek – mapa w zagłębieniu (bryły budynków, drzewa, miedziana trasa);  prawa – prędkość z ograniczeniem i muzyka.
 * Na dole jedna listwa doku (Styl.dok). Wszystko płaskie poza cieniami – cienie są gotowymi obrazkami (Ceramika.Tlo).
 */
final class StartCeramika extends StartNowy {
    private static final int LX = 16, LW = 376, MX = 400, MW = 458, PX = 872, PW = 392, Y = 86, HK = 480, HP = 154, YM = Y + HP + 14, HM = HK - HP - 14;
    final int TXT, SUB, DIM, LINIA, MIEDZ;

    private MapaView mapa;
    private TextView gps, tvZeg, tvData, tvTemp, tvOstrz, kKiedy, kTyt, kOpis, kJedz;
    private ImageView ivPog, ivMan, ivPogP;
    private View dokadP, prawyPog, kartaKal, kartaMan, linieCele, kreskaPred;
    private LinearLayout cele, eKol;
    private TextView mDyst, mJedn, mTekst, mZnak, eDoj, eCzas, eZost, eLinia, vPred, vJedn, znak, tPogP, tPogP2;
    private Widoki.Pasy mPasy;
    private View mPasyRama;
    private Ceramika.Fala fala;
    private Dane.Wpis wpis;
    private String celeKlucz = "";
    private boolean ostatnioNawi;

    StartCeramika(Glowna g) {
        super(g);
        TXT = m.txt; SUB = m.sub; DIM = m.dim; LINIA = m.ramka; MIEDZ = m.akcent;
    }

    @Override int tlo() { return jasny ? 0xFFEEEAE6 : 0xFF221F1D; }

    @Override void buduj() {
        Ui.w(e, new Ceramika.TloEkranu(g, !jasny, true), 0, 0, W, H);
        budujGore();
        kartaKal = budujKalendarz();
        kartaMan = budujManewr();
        budujMape();
        budujPredkosc();
        budujMuzyke();
        g.wyglad.dok(e, null);
        Ceramika.bezPrzycinania(e);
        odswiez(WSZYSTKO);
    }

    // ================================================================== góra: zegar, data, pogoda
    private void budujGore() {
        LinearLayout r = Ui.poziom(g, 0);
        r.setGravity(Gravity.CENTER_VERTICAL);
        tvZeg = t("", 44, TXT, Ui.J600);
        tvZeg.setLetterSpacing(-0.03f);
        tvZeg.setFontFeatureSettings("tnum");
        r.addView(tvZeg);
        r.addView(Ui.kreska(g, LINIA), Ui.lpM(2, 34, 22, 4, 22, 0));
        tvData = t("", 22, SUB, Ui.J400);
        r.addView(tvData, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 4, 0, 0));
        g.status.przy(tvData, false, false);
        Ui.w(e, r, 34, 6, 520, 64);

        LinearLayout p = Ui.poziom(g, 12);
        p.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        tvOstrz = Ui.auto(t("", 18, SUB, Ui.J500), 13);   // ostrzeżenie zajmuje tyle, ile zostanie – temperatura zawsze cała
        tvOstrz.setGravity(Gravity.END);
        p.addView(tvOstrz, Ui.lpM(0, Ui.WRAP, 0, 4, 10, 0));
        ((LinearLayout.LayoutParams) tvOstrz.getLayoutParams()).weight = 1;
        ivPog = new ImageView(g);
        ivPog.setScaleType(ImageView.ScaleType.FIT_CENTER);
        p.addView(ivPog, Ui.lp(40, 34));
        tvTemp = t("", 24, TXT, Ui.J400);
        p.addView(tvTemp, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 2, 0, 0));
        Ui.w(e, p, W - 34 - 440, 6, 440, 64);
        g.doPogody(p);
    }

    // ================================================================== lewa karta: Kalendarz + cele (bez prowadzenia)
    private View budujKalendarz() {
        LinearLayout k = Ui.pion(g, 0);
        k.setPadding(28, 26, 28, 18);
        k.setBackground(Ceramika.karta(!jasny));
        LinearLayout naglowek = Ui.poziom(g, 10);
        naglowek.setGravity(Gravity.CENTER_VERTICAL);
        naglowek.addView(Ui.ikona(g, R.drawable.ic_calendar, MIEDZ, 20), Ui.lp(20, 20));
        kKiedy = t("", 18, SUB, Ui.J400);
        naglowek.addView(kKiedy, Ui.lpW(0, Ui.WRAP, 1));
        k.addView(naglowek);
        kTyt = wiele("", 30, TXT, Ui.J600, 2);
        kTyt.setLetterSpacing(-0.01f);
        k.addView(kTyt, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
        kOpis = wiele("", 19, SUB, Ui.J400, 2);
        k.addView(kOpis, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
        kJedz = t("Prowadź", 20, 0xFFFFFFFF, Ui.J600);
        kJedz.setGravity(Gravity.CENTER);
        kJedz.setPadding(24, 0, 28, 0);
        kJedz.setCompoundDrawablePadding(10);
        android.graphics.drawable.Drawable ik = g.getDrawable(R.drawable.ic_pin);
        if (ik != null) { ik = ik.mutate(); ik.setTint(0xFFFFFFFF); ik.setBounds(0, 0, 22, 22); kJedz.setCompoundDrawables(ik, null, null, null); }
        kJedz.setBackground(Ceramika.akcent(!jasny, 18));
        kJedz.setOnClickListener(v -> prowadzDo(wpis));
        nacisk(kJedz);
        k.addView(kJedz, Ui.lpM(Ui.WRAP, 56, 0, 18, 0, 0));
        linieCele = Ui.kreska(g, LINIA);
        k.addView(linieCele, Ui.lpM(Ui.MATCH, 2, 0, 22, 0, 0));
        cele = Ui.pion(g, 0);
        k.addView(cele, Ui.lp(Ui.MATCH, Ui.WRAP));
        k.setOnClickListener(v -> kalendarzKarta());
        Ui.w(e, k, LX, Y, LW, HK);
        return k;
    }

    /** Ulubione i ostatnie cele z nawigacji (z domem – „Do domu” jest też w doku) z odległością w linii prostej. */
    private void pokazCele() {
        List<String[]> l = new ArrayList<>();
        for (String[] c : g.nawi.cele) if ("home".equals(c[4]) && l.isEmpty()) l.add(c);
        for (String[] c : g.nawi.cele) if (!"home".equals(c[4]) && l.size() < 3) l.add(c);
        int ile = wpis == null || wpis.miejsce.isEmpty() ? 4 : 3;   // bez przycisku „Prowadź” mieści się czwarty
        StringBuilder kl = new StringBuilder();
        for (String[] c : l) kl.append(c[0]).append('|');
        kl.append(ile).append('|').append(g.maFix ? Math.round(g.lat * 200) + ":" + Math.round(g.lon * 200) : "-");
        if (kl.toString().equals(celeKlucz)) return;
        celeKlucz = kl.toString();
        cele.removeAllViews();
        linieCele.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
        if (l.isEmpty()) return;   // „Dokąd jedziemy?” jest na mapie obok – bez powtórki
        for (int i = 0; i < l.size() && i < ile; i++) {
            String[] c = l.get(i);
            if (i > 0) cele.addView(Ui.kreska(g, LINIA), Ui.lp(Ui.MATCH, 1));
            boolean dom = "home".equals(c[4]);
            LinearLayout r = wiersz(dom ? R.drawable.ic_home : "recent".equals(c[4]) ? R.drawable.ic_pin : R.drawable.ic_star, c[0], odleglosc(c), TXT);
            r.setOnClickListener(v -> jedzDo(c));
            cele.addView(r, Ui.lp(Ui.MATCH, 57));
        }
    }

    private LinearLayout wiersz(int ikona, String nazwa, String prawo, int kol) {
        LinearLayout r = Ui.poziom(g, 16);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.ikona(g, ikona, SUB, 24), Ui.lp(24, 24));
        TextView n = t(nazwa, 21, kol, Ui.J400);
        r.addView(n, Ui.lpW(0, Ui.WRAP, 1));
        if (!prawo.isEmpty()) r.addView(t(prawo, 18, SUB, Ui.J400));
        nacisk(r);
        return r;
    }

    private String odleglosc(String[] c) {
        if (!g.maFix || Double.isNaN(g.lat)) return "";
        try {
            double la = Double.parseDouble(c[2]), lo = Double.parseDouble(c[3]);
            float[] w = new float[1];
            android.location.Location.distanceBetween(g.lat, g.lon, la, lo, w);
            float km = w[0] / 1000f;
            if (km < 1) return Math.round(w[0] / 10f) * 10 + " m";
            return (km < 100 ? String.format(PL, "%.1f", km) : String.valueOf(Math.round(km))) + " km";
        } catch (Throwable t) { return ""; }
    }

    // ================================================================== lewa karta: manewr (prowadzenie)
    private View budujManewr() {
        LinearLayout k = Ui.pion(g, 0);
        k.setPadding(30, 34, 28, 22);
        k.setBackground(Ceramika.karta(!jasny));
        LinearLayout r = Ui.poziom(g, 18);
        r.setGravity(Gravity.CENTER_VERTICAL);
        ivMan = new ImageView(g);
        ivMan.setScaleType(ImageView.ScaleType.FIT_CENTER);
        r.addView(ivMan, Ui.lp(100, 100));
        LinearLayout d = Ui.poziom(g, 6);
        d.setGravity(Gravity.BOTTOM);
        mDyst = t("", 74, TXT, Ui.J600);
        mDyst.setLetterSpacing(-0.03f);
        mDyst.setIncludeFontPadding(false);
        d.addView(mDyst);
        mJedn = t("", 34, TXT, Ui.J600);
        mJedn.setIncludeFontPadding(false);
        d.addView(mJedn, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 0, 0, 8));
        r.addView(d, Ui.lpW(0, Ui.WRAP, 1));
        k.addView(r);
        mTekst = wiele("", 26, TXT, Ui.J500, 3);
        k.addView(mTekst, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 0));
        mZnak = t("", 18, SUB, Ui.J400);
        k.addView(mZnak, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 4, 0, 0));
        k.addView(new View(g), Ui.lpW(Ui.MATCH, 0, 1));
        LinearLayout pr = Ui.pion(g, 0);
        pr.addView(Ui.kreska(g, LINIA), Ui.lp(Ui.MATCH, 2));
        mPasy = new Widoki.Pasy(g, 64, 56, MIEDZ, (SUB & 0xFFFFFF) | 0xB3000000, (TXT & 0xFFFFFF) | 0x40000000, 0, Ui.J400);
        LinearLayout pp = Ui.poziom(g, 0);
        pp.setGravity(Gravity.CENTER);
        pp.addView(mPasy);
        pr.addView(pp, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 12, 0, 12));
        pr.addView(Ui.kreska(g, LINIA), Ui.lp(Ui.MATCH, 2));
        mPasyRama = pr;
        k.addView(pr, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 0, 0, 0));
        // przyjazd | czas, km
        FrameLayout dol = new FrameLayout(g);
        eKol = Ui.poziom(g, 0);
        eKol.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout a = Ui.poziom(g, 12);
        a.setGravity(Gravity.CENTER_VERTICAL);
        a.addView(Ui.ikona(g, R.drawable.ic_flag, TXT, 30), Ui.lp(30, 30));
        LinearLayout ac = Ui.pion(g, 0);
        ac.setGravity(Gravity.CENTER_HORIZONTAL);
        eDoj = t("", 32, TXT, Ui.J600);
        eDoj.setLetterSpacing(-0.02f);
        ac.addView(eDoj, Ui.lp(Ui.WRAP, Ui.WRAP));   // WRAP: przy zmianie godziny kolumna ma urosnąć (MATCH nie przelicza rodzica)
        ac.addView(t("Przyjazd", 17, SUB, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 2, 0, 0));
        a.addView(ac);
        eKol.addView(a, Ui.lpW(0, Ui.WRAP, 1.2f));
        eKol.addView(Ui.kreska(g, LINIA), Ui.lpM(2, 64, 4, 0, 20, 0));
        LinearLayout b = Ui.pion(g, 10);
        eCzas = obokIkony(b, R.drawable.ic_clock);
        eZost = obokIkony(b, R.drawable.ic_pin);
        eKol.addView(b, Ui.lpW(0, Ui.WRAP, 1));
        dol.addView(eKol, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER_VERTICAL));
        eLinia = wiele("", 22, SUB, Ui.J400, 2);
        dol.addView(eLinia, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER_VERTICAL));
        k.addView(dol, Ui.lp(Ui.MATCH, 104));
        k.setOnClickListener(v -> g.otworzNawigacje());
        Ui.w(e, k, LX, Y, LW, HK);
        return k;
    }

    private TextView obokIkony(LinearLayout rodzic, int ikona) {
        LinearLayout r = Ui.poziom(g, 12);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.ikona(g, ikona, SUB, 22), Ui.lp(22, 22));
        TextView v = Ui.auto(t("", 23, TXT, Ui.J500), 16);
        r.addView(v, Ui.lpW(0, Ui.WRAP, 1));
        rodzic.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        return v;
    }

    /** Strzałka manewru w miedzi (gradient od jasnej do ciemnej), jak w makiecie. */
    private Bitmap zrodloStrz, miedzStrz;
    private Bitmap strzalkaMiedz(Man x) {
        Bitmap b = strzalka(x, 120, 0xFFFFFFFF);
        if (b == null) return null;
        if (b == zrodloStrz && miedzStrz != null) return miedzStrz;   // ta sama strzałka co przed chwilą
        zrodloStrz = b;
        Bitmap o = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(o);
        c.drawBitmap(b, 0, 0, null);
        Paint p = new Paint();
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        p.setShader(new LinearGradient(0, 0, b.getWidth() * 0.4f, b.getHeight(), Ceramika.miedz1(!jasny), Ceramika.miedz2(!jasny), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, o.getWidth(), o.getHeight(), p);
        return miedzStrz = o;
    }

    // ================================================================== mapa w zagłębieniu
    private void budujMape() {
        FrameLayout k = new FrameLayout(g);
        k.setBackground(Ceramika.karta(!jasny));
        k.setPadding(6, 6, 6, 6);
        Ceramika.Okno okno = new Ceramika.Okno(g, 21);
        mapa = new MapaView(g, jasny ? MapaOffline.CERAMIKA : MapaOffline.CERAMIKA_NOC, MIEDZ, false);
        mapa.auto(0.5f, 0.62f);
        mapa.setOnClickListener(v -> g.otworzNawigacje());
        okno.addView(mapa, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View wg = new View(g);
        wg.setBackground(Ceramika.wglebienie(!jasny, 21));
        okno.addView(wg, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout pole = Ui.poziom(g, 14);
        pole.setGravity(Gravity.CENTER_VERTICAL);
        pole.setPadding(20, 0, 20, 0);
        pole.setBackground(Ceramika.kafel(!jasny, 16));
        pole.addView(Ui.ikona(g, R.drawable.ic_search, SUB, 22), Ui.lp(22, 22));
        pole.addView(t("Dokąd jedziemy?", 20, SUB, Ui.J400));
        pole.setOnClickListener(v -> dokad());
        nacisk(pole);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.MATCH, 56);
        lp.leftMargin = lp.rightMargin = 18; lp.topMargin = 18;
        okno.addView(pole, lp);
        dokadP = pole;

        gps = t("Szukam sygnału GPS…", 17, SUB, Ui.J400);
        gps.setPadding(18, 10, 18, 10);
        gps.setBackground(Ceramika.kafel(!jasny, 18));
        FrameLayout.LayoutParams lg = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lg.bottomMargin = 20;
        okno.addView(gps, lg);

        k.addView(okno, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Ui.w(e, k, MX, Y, MW, HK);
    }

    // ================================================================== prędkość i ograniczenie
    private void budujPredkosc() {
        LinearLayout k = Ui.poziom(g, 0);
        k.setGravity(Gravity.CENTER_VERTICAL);
        k.setPadding(20, 10, 20, 10);
        k.setBackground(Ceramika.karta(!jasny));
        LinearLayout v = Ui.pion(g, 0);
        v.setGravity(Gravity.CENTER);
        vPred = t("", 78, TXT, Ui.J600);
        vPred.setLetterSpacing(-0.03f);
        vPred.setIncludeFontPadding(false);
        vPred.setGravity(Gravity.CENTER);
        v.addView(vPred);
        vJedn = t("km/h", 20, SUB, Ui.J400);
        v.addView(vJedn, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 2, 0, 0));
        k.setOnClickListener(x -> g.otworzKomputer());   // karta prędkości otwiera Komputer
        k.addView(v, Ui.lpW(0, Ui.WRAP, 1));
        kreskaPred = Ui.kreska(g, LINIA);
        k.addView(kreskaPred, Ui.lp(2, 84));
        FrameLayout pr = new FrameLayout(g);
        znak = t("", 40, 0xFF161311, Ui.font(g, "inter700"));
        znak.setGravity(Gravity.CENTER);
        znak.setBackground(StartNowy.owal(0xFFFFFFFF, 0xFFD8322A, 10));
        znak.setElevation(0);
        pr.addView(znak, new FrameLayout.LayoutParams(94, 94, Gravity.CENTER));
        LinearLayout pg = Ui.poziom(g, 12);
        pg.setGravity(Gravity.CENTER);
        ivPogP = new ImageView(g);
        ivPogP.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pg.setPadding(14, 0, 0, 0);
        pg.addView(ivPogP, Ui.lp(46, 40));
        LinearLayout pt = Ui.pion(g, 0);
        tPogP = Ui.auto(t("", 34, TXT, Ui.J600), 24);
        tPogP2 = Ui.auto(t("", 16, SUB, Ui.J400), 12);
        pt.addView(tPogP, Ui.lp(Ui.MATCH, Ui.WRAP)); pt.addView(tPogP2, Ui.lp(Ui.MATCH, Ui.WRAP));
        pg.addView(pt, Ui.lpW(0, Ui.WRAP, 1));
        prawyPog = pg;
        g.doPogody(pg);
        pr.addView(pg, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        k.addView(pr, Ui.lpW(0, Ui.MATCH, 1));
        Ui.w(e, k, PX, Y, PW, HP);
    }

    // ================================================================== muzyka
    private void budujMuzyke() {
        FrameLayout k = new FrameLayout(g);
        k.setBackground(Ceramika.karta(!jasny));
        k.setOnClickListener(v -> g.pokaz("muzyka"));
        LinearLayout p = Ui.pion(g, 0);
        p.setPadding(20, 22, 20, 18);
        LinearLayout r = Ui.poziom(g, 18);
        r.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout okl = new FrameLayout(g);
        okl.setBackground(Ceramika.kafel(!jasny, 14));
        Ceramika.Okno ok = new Ceramika.Okno(g, 14);
        ivOkl = new ImageView(g);
        ivOkl.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ok.addView(ivOkl, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        okl.addView(ok, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        r.addView(okl, Ui.lp(116, 116));
        LinearLayout tx = Ui.pion(g, 2);
        tx.setGravity(Gravity.CENTER_VERTICAL);
        tvTyt = wiele("", 26, TXT, Ui.J600, 2);
        tvTyt.setLetterSpacing(-0.01f);
        tvWyk = t("", 20, SUB, Ui.J400);
        tx.addView(tvTyt); tx.addView(tvWyk);
        fala = new Ceramika.Fala(g, MIEDZ, jasny ? 0x40463C34 : 0x4DFFF0E1);
        tx.addView(fala, Ui.lpM(Ui.MATCH, 34, 0, 10, 0, 0));
        r.addView(tx, Ui.lpW(0, Ui.WRAP, 1));
        p.addView(r, Ui.lp(Ui.MATCH, 116));
        szerTyt = PW - 40 - 116 - 18; maksTyt = 26; minTyt = 19;
        pasek = new Widoki.Pasek(g, MIEDZ, jasny ? 0x1F3C2D23 : 0x1FFFF0E1, MIEDZ);
        p.addView(pasek, Ui.lpM(Ui.MATCH, 22, -6, 22, -6, 0));
        LinearLayout cz = Ui.poziom(g, 0);
        tvT1 = t("", 16, SUB, Ui.J400);
        tvZr = t("", 15, DIM, Ui.J400);
        tvZr.setGravity(Gravity.CENTER);
        tvT2 = t("", 16, SUB, Ui.J400);
        cz.addView(tvT1); cz.addView(tvZr, Ui.lpW(0, Ui.WRAP, 1)); cz.addView(tvT2);
        p.addView(cz, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 2, 0, 0));
        LinearLayout st = Ui.poziom(g, 0);
        st.setGravity(Gravity.CENTER_VERTICAL);
        View prev = g.wyglad.guzik(R.drawable.ic_prev, 56, false);
        prev.setOnClickListener(v -> g.odt.poprzedni());
        View graj = g.wyglad.guzik(R.drawable.ic_pause, 72, true);
        ivGraj = (ImageView) graj;
        graj.setOnClickListener(v -> { if (g.odt.gra()) g.nawi.glos.uzytkownik(); g.odt.przelacz(); });
        View next = g.wyglad.guzik(R.drawable.ic_next, 56, false);
        next.setOnClickListener(v -> g.odt.nastepny());
        st.addView(new View(g), Ui.lpW(0, 1, 1));
        st.addView(prev, Ui.lp(56, 56));
        st.addView(new View(g), Ui.lpW(0, 1, 1.3f));
        st.addView(graj, Ui.lp(72, 72));
        st.addView(new View(g), Ui.lpW(0, 1, 1.3f));
        st.addView(next, Ui.lp(56, 56));
        st.addView(new View(g), Ui.lpW(0, 1, 1));
        p.addView(new View(g), Ui.lpW(Ui.MATCH, 0, 1));
        p.addView(st, Ui.lp(Ui.MATCH, Ui.WRAP));
        muzTresc = p;
        k.addView(p, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout brak = Ui.pion(g, 10);
        brak.setPadding(28, 26, 28, 26);
        brak.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout ikb = new FrameLayout(g);
        ikb.setBackground(Ceramika.owal(!jasny));
        ikb.addView(Ui.ikona(g, R.drawable.ic_music, MIEDZ, 30), new FrameLayout.LayoutParams(30, 30, Gravity.CENTER));
        brak.addView(ikb, Ui.lpM(64, 64, 0, 0, 0, 8));
        tvBrak = t("", 26, TXT, Ui.J600);
        tvBrakOpis = wiele("", 19, SUB, Ui.J400, 3);
        brak.addView(tvBrak); brak.addView(tvBrakOpis);
        muzBrak = brak;
        k.addView(brak, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Ui.w(e, k, PX, YM, PW, HM);
    }

    // ================================================================== odświeżanie
    @Override void odswiez(int co) {
        Man x = man();
        if ((co & (NAWI | ZEGAR)) != 0) {
            kartaKal.setVisibility(x.on ? View.GONE : View.VISIBLE);
            kartaMan.setVisibility(x.on ? View.VISIBLE : View.GONE);
            dokadP.setVisibility(x.on ? View.GONE : View.VISIBLE);
            if (x.on != ostatnioNawi) { ostatnioNawi = x.on; mapa.auto(0.5f, x.on ? 0.8f : 0.62f); }
        }
        if ((co & ZEGAR) != 0) {
            tvZeg.setText(godzina());
            String d = new SimpleDateFormat("EEE, d MMM", PL).format(new Date());
            tvData.setText(d.isEmpty() ? d : Character.toUpperCase(d.charAt(0)) + d.substring(1));
        }
        if ((co & POGODA) != 0) {
            ikonaPogody(ivPog);
            tvTemp.setText(g.pogoda == null ? "" : temp() + "C");
            ivPog.setVisibility(g.pogoda == null ? View.GONE : View.VISIBLE);
            int ko = kolorOstrzezenia();
            Dane.Pogoda p = g.pogoda;
            tvOstrz.setVisibility(ko == 0 || p == null ? View.GONE : View.VISIBLE);
            if (p != null && ko != 0) { tvOstrz.setText(zdanie(p.status)); tvOstrz.setTextColor(ko); }
            ikonaPogody(ivPogP);
            tPogP.setText(temp());
            tPogP2.setText(g.pogoda == null ? "pobieram…" : "odcz. " + Dane.minus(Math.round(g.pogoda.odcz)) + "°");
        }
        if ((co & (KAL | ZEGAR)) != 0) {
            Object[] k = kalendarz();
            kKiedy.setText((String) k[0]);
            Ui.dopasuj(kTyt, (String) k[1], LW - 56, 30, 22, 2);
            kOpis.setText((String) k[2]);
            kOpis.setVisibility(((String) k[2]).isEmpty() ? View.GONE : View.VISIBLE);
            wpis = (Dane.Wpis) k[3];
            kJedz.setVisibility(wpis != null && !wpis.miejsce.isEmpty() ? View.VISIBLE : View.GONE);
            celeKlucz = "";
        }
        if ((co & (KAL | ZEGAR | NAWI | POZ)) != 0 && !x.on) pokazCele();
        if ((co & MUZ) != 0) {
            Glowna.Muz s = pokazMuzyke();
            fala.utwor(s.klucz);
            if (s.jest) fala.czesc(s.dl > 0 ? s.poz / (float) s.dl : s.gra ? 1 : 0);   // radio na żywo (bez długości) – cała fala w miedzi, gdy gra
        }
        if ((co & POSTEP) != 0) {
            pokazPostep(null);
            if (g.odt.jest() && g.odt.dlugosc() > 0) fala.czesc(g.odt.pozycja() / (float) g.odt.dlugosc());
        }
        if ((co & NAWI) != 0) {
            if (x.on) {
                if (!x.wlasna && x.ik != null) { ivMan.setImageBitmap(x.ik); ivMan.setColorFilter(MIEDZ); }
                else { ivMan.clearColorFilter(); ivMan.setImageBitmap(strzalkaMiedz(x)); }
                String[] l = liczba(x.dyst);
                Ui.dopasuj(mDyst, l[0], LW - 58 - 100 - 18 - 60, 74, 36, 1);
                mJedn.setText(l[1]);
                Ui.dopasuj(mTekst, x.tekst, LW - 58, 26, 19, 3);
                mZnak.setText(x.znak); mZnak.setVisibility(x.znak.isEmpty() ? View.GONE : View.VISIBLE);
                mPasy.ustaw(x.pasy, x.pasyMij);
                mPasyRama.setVisibility(x.pasy == null || x.pasy.length == 0 ? View.INVISIBLE : View.VISIBLE);
                boolean kol = x.wlasna && !(x.eta.isEmpty() && x.zostalo.isEmpty());
                eKol.setVisibility(kol ? View.VISIBLE : View.GONE);
                eLinia.setVisibility(kol ? View.GONE : View.VISIBLE);
                eDoj.setText(x.eta.isEmpty() ? "–" : x.eta);
                eCzas.setText(x.czas.isEmpty() ? "–" : x.czas);
                eZost.setText(x.zostalo.isEmpty() ? "–" : x.zostalo);
                eLinia.setText(x.linia.isEmpty() ? "Prowadzi " + (x.wlasna ? "moja nawigacja" : "nawigacja") : x.linia);
            }
            mapa.invalidate();
        }
        if ((co & (POZ | NAWI | POGODA)) != 0) {
            if (g.maFix && !Double.isNaN(g.lat)) { mapa.pozycja(g.lat, g.lon, g.kurs); gps.setVisibility(View.GONE); }
            int v = kmh();
            vPred.setText(v >= 0 ? String.valueOf(v) : g.maFix ? "0" : "–");
            boolean lim = !x.lim.isEmpty();
            znak.setText(x.lim);
            Ui.dopasuj(znak, x.lim, 76, 40, 26, 1);
            znak.setVisibility(lim ? View.VISIBLE : View.GONE);
            prawyPog.setVisibility(lim ? View.GONE : View.VISIBLE);
            // bez ograniczenia i bez pogody (zaraz po uruchomieniu) – sama prędkość na środku karty
            boolean prawa = lim || g.pogoda != null;
            ((View) znak.getParent()).setVisibility(prawa ? View.VISIBLE : View.GONE);
            kreskaPred.setVisibility(prawa ? View.VISIBLE : View.GONE);
        }
    }
}
