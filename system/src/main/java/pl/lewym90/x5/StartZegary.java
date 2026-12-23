package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * B. „Zegary X5” – nawiązanie do zegarów BMW E53: chromowane tarcze (prędkościomierz i muzyka z okładką i łukiem postępu),
 * mapa w chromowanej ramce, klawisze jak w konsoli z pomarańczowym podświetleniem.
 */
final class StartZegary extends StartNowy {
    /** Podświetlenie jak w konsoli E53; w jasnym motywie ciemniejsze, żeby było widać na białym. */
    static int led(boolean jasny) { return jasny ? 0xFFE0480C : 0xFFFF5B1F; }
    final int LED, TXT, SUB, KLAW1, KLAW2, KLAW3, KLAW_RAMKA, KLAW_TXT;
    private Typeface b3, b4, b5, b6;
    private TextView tvZeg, tvData, tvTemp, tvPog, lA, lB;
    private Tarcza predk;
    private TarczaMuzyki muzT;
    private MapaView mapa;
    private TextView gps;
    private LinearLayout manRow, celRow, szuk, klawCele;
    private ImageView ivMan;
    private TextView mDyst, mJedn, mKier, mUl, cMin, cKm, cEta;
    private TextView tyt, wyk;
    private Widoki.Pasy mPasy;
    private FrameLayout pasyP;
    private Dane.Wpis wpis;

    StartZegary(Glowna g) {
        super(g);
        LED = led(jasny);
        TXT = jasny ? 0xFF16181C : 0xFFF2F3F5; SUB = jasny ? 0xFF5E636B : 0xFF9A9EA6;
        // klawisze: czarne jak w konsoli albo srebrne (jasny motyw)
        KLAW1 = jasny ? 0xFFFFFFFF : 0xFF2B2D31; KLAW2 = jasny ? 0xFFE9EBEE : 0xFF17181B; KLAW3 = jasny ? 0xFFD7DADF : 0xFF101113;
        KLAW_RAMKA = jasny ? 0x33000000 : 0x1FFFFFFF; KLAW_TXT = jasny ? 0xFF2A2D31 : 0xFFD9DBDF;
    }

    @Override int tlo() { return jasny ? 0xFFE3E5E9 : 0xFF000000; }

    @Override void buduj() {
        b3 = Ui.font(g, "barlow300"); b4 = Ui.font(g, "barlow400"); b5 = Ui.font(g, "barlow500"); b6 = Ui.font(g, "barlow600");
        View lak = new View(g);
        GradientDrawable lg = new GradientDrawable();
        lg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        lg.setGradientCenter(0.5f, 1f);
        lg.setGradientRadius(900);
        lg.setColors(jasny ? new int[] { 0xFFF6F7F9, 0xFFD5D8DD } : new int[] { 0xFF111215, 0xFF000000 });
        lak.setBackground(lg);
        Ui.w(e, lak, 0, 0, W, H);

        // górny pas: Twoje zdjęcie (ciemna wersja) albo żywe niebo
        FrameLayout pas = Ui.w(e, new FrameLayout(g), 0, 0, W, 210);
        if (m.tloZdjecie()) {
            ImageView iv = new ImageView(g);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setImageBitmap(g.obraz(m.plikTla()));
            pas.addView(iv, new FrameLayout.LayoutParams(W, 210));
        } else {
            float[] sn = g.stanNieba();
            pas.addView(new Widoki.Niebo(g, !jasny, sn[0] > 0, g.pogoda == null ? 1 : g.pogoda.kod, sn[1], sn[2] > 0), new FrameLayout.LayoutParams(W, 210));
        }
        int tl = jasny ? 0xF6F7F9 : 0x000000;
        pas.addView(gradient(g, GradientDrawable.Orientation.LEFT_RIGHT, 0xD9000000 | tl, tl), new FrameLayout.LayoutParams(700, 210));
        FrameLayout.LayoutParams lpd = new FrameLayout.LayoutParams(W, 120, Gravity.BOTTOM);
        pas.addView(gradient(g, GradientDrawable.Orientation.BOTTOM_TOP, 0xFF000000 | tl, tl), lpd);

        tvZeg = t("", 92, TXT, b3);
        tvZeg.setLetterSpacing(0.01f);
        Ui.w(e, tvZeg, 38, 20, 260, 96);
        g.status.przy(tvZeg, false, true);
        tvData = t("", 19, SUB, b4);
        Ui.w(e, tvData, 41, 118, 300, 24);
        tvTemp = t("", 34, TXT, b4);
        Ui.w(e, tvTemp, 330, 62, 200, 40);
        tvPog = Ui.auto(t("", 17, SUB, b4), 14);
        Ui.w(e, tvPog, 331, 106, 440, 22);
        View dot = new View(g);   // całe pole pogody – większe niż same litery
        g.doPogody(dot);
        Ui.w(e, dot, 320, 52, 440, 84);

        predk = new Tarcza(g, b5, jasny);
        Ui.w(e, predk, 40, 150, 352, 352);
        predk.setOnClickListener(v -> g.otworzKomputer());
        lA = Ui.auto(t("", 25, TXT, b5), 17); lA.setGravity(Gravity.CENTER);
        lB = Ui.auto(t("", 18, SUB, b4), 14); lB.setGravity(Gravity.CENTER);
        Ui.w(e, lA, 40, 510, 352, 30);
        Ui.w(e, lB, 40, 544, 352, 24);
        lA.setOnClickListener(v -> { if (!man().on) kalendarzKarta(); });
        lB.setOnClickListener(v -> { if (!man().on) kalendarzKarta(); });

        // mapa w chromowanej ramce
        FrameLayout ramka = Ui.w(e, new FrameLayout(g), 420, 156, 440, 420);
        GradientDrawable ch = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { 0xFFE9ECEF, 0xFF6B7077, 0xFF2A2D31, 0xFF8D9298, 0xFFF4F6F8 });
        ch.setCornerRadius(26);
        ramka.setBackground(ch);
        ramka.setPadding(3, 3, 3, 3);
        ramka.setElevation(18);
        FrameLayout w = new FrameLayout(g);
        w.setBackgroundColor(jasny ? 0xFFEEF0F2 : 0xFF000000);
        Ui.zaokraglij(w, 23);
        ramka.addView(w, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        mapa = new MapaView(g, jasny ? MapaOffline.JASNA : MapaOffline.CIEMNA, LED, true);
        mapa.auto(0.5f, 0.70f);
        mapa.setOnClickListener(v -> g.otworzNawigacje());
        w.addView(mapa, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        int mg = jasny ? 0xFFFFFF : 0x000000;
        w.addView(gradient(g, GradientDrawable.Orientation.TOP_BOTTOM, 0xC0000000 | mg, mg), new FrameLayout.LayoutParams(Ui.MATCH, 150));
        w.addView(gradient(g, GradientDrawable.Orientation.BOTTOM_TOP, 0xD9000000 | mg, mg), new FrameLayout.LayoutParams(Ui.MATCH, 120, Gravity.BOTTOM));
        gps = t("Szukam sygnału GPS…", 18, SUB, b4);
        gps.setGravity(Gravity.CENTER);
        w.addView(gps, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));

        manRow = Ui.poziom(g, 16);
        manRow.setGravity(Gravity.CENTER_VERTICAL);
        manRow.setPadding(22, 16, 22, 0);
        ivMan = new ImageView(g);
        manRow.addView(ivMan, Ui.lp(58, 58));
        mDyst = t("", 58, TXT, b5);
        manRow.addView(mDyst);
        mJedn = t("", 26, SUB, b4);
        manRow.addView(mJedn, Ui.lpM(Ui.WRAP, Ui.WRAP, -12, 16, 0, 0));
        LinearLayout ul = Ui.pion(g, 0);
        mKier = t("", 20, SUB, b4);
        mUl = wiele("", 25, TXT, b5, 2);
        ul.addView(mKier); ul.addView(mUl);
        manRow.addView(ul, Ui.lpW(0, Ui.WRAP, 1));
        manRow.setOnClickListener(v -> g.otworzNawigacje());
        w.addView(manRow, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        // pasy ruchu pod manewrem: podświetlone jak klawisze
        pasyP = new FrameLayout(g);
        pasyP.setBackground(szklo(jasny ? 0xE6FFFFFF : 0xCC000000, 14, jasny ? 0xFFC3C7CD : 0xFF3A3D42));
        pasyP.setPadding(14, 8, 14, 8);
        mPasy = new Widoki.Pasy(g, 46, 52, LED, jasny ? 0x592A2D31 : 0x59D9DBDF, jasny ? 0x332A2D31 : 0x33D9DBDF, 0, b4);
        pasyP.addView(mPasy, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        FrameLayout.LayoutParams lpp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER_HORIZONTAL); lpp.topMargin = 112;
        w.addView(pasyP, lpp);

        celRow = Ui.poziom(g, 0);
        celRow.setPadding(22, 0, 22, 16);
        cMin = wart(celRow, "min"); cKm = wart(celRow, "km"); cEta = wart(celRow, "");
        w.addView(celRow, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));

        szuk = Ui.poziom(g, 14);
        szuk.setGravity(Gravity.CENTER_VERTICAL);
        szuk.setPadding(18, 0, 18, 0);
        szuk.setBackground(szklo(jasny ? 0xE6FFFFFF : 0xB8000000, 14, jasny ? 0xFFC3C7CD : 0xFF3A3D42));
        szuk.addView(Ui.ikona(g, R.drawable.ic_nav, SUB, 24));
        szuk.addView(t("Dokąd jedziemy?", 22, SUB, b4));
        szuk.setOnClickListener(v -> dokad());
        nacisk(szuk);
        FrameLayout.LayoutParams ls = new FrameLayout.LayoutParams(Ui.MATCH, 62); ls.setMargins(16, 16, 16, 0);
        w.addView(szuk, ls);
        klawCele = Ui.poziom(g, 8);
        FrameLayout.LayoutParams lk = new FrameLayout.LayoutParams(Ui.MATCH, 64, Gravity.BOTTOM); lk.setMargins(12, 0, 12, 12);
        w.addView(klawCele, lk);

        // muzyka jako tarcza
        muzT = new TarczaMuzyki(g, b4, jasny);
        Ui.w(e, muzT, 888, 150, 352, 352);
        muzT.setOnLongClickListener(v -> { g.pokaz("muzyka"); return true; });
        LinearLayout pod = Ui.poziom(g, 10);
        pod.setGravity(Gravity.CENTER_VERTICAL);
        int gt = jasny ? 0xFFFFFFFF : 0xFF141518, gr = jasny ? 0xFFC3C7CD : 0xFF3A3D42;
        ImageView prev = guzik(R.drawable.ic_prev, 52, gt, TXT, gr, 0.3f);
        prev.setOnClickListener(v -> g.odt.poprzedni());
        ImageView next = guzik(R.drawable.ic_next, 52, gt, TXT, gr, 0.3f);
        next.setOnClickListener(v -> g.odt.nastepny());
        LinearLayout tx = Ui.pion(g, 2);
        tx.setGravity(Gravity.CENTER_HORIZONTAL);
        tyt = Ui.auto(t("", 25, TXT, b5), 18); tyt.setGravity(Gravity.CENTER);
        wyk = Ui.auto(t("", 18, SUB, b4), 14); wyk.setGravity(Gravity.CENTER);
        tx.addView(tyt, Ui.lp(Ui.MATCH, Ui.WRAP)); tx.addView(wyk, Ui.lp(Ui.MATCH, Ui.WRAP));
        pod.addView(prev, Ui.lp(52, 52));
        pod.addView(tx, Ui.lpW(0, Ui.WRAP, 1));
        pod.addView(next, Ui.lp(52, 52));
        Ui.w(e, pod, 880, 512, 368, 60);

        // klawisze jak w konsoli: czarne, podświetlone na pomarańczowo
        int sz = (W - 48 - 5 * 10);
        int domW = Math.round(sz * 1.35f / 6.35f), kW = Math.round(sz / 6.35f);
        int x = 24;
        for (int i = 0; i < 6; i++) {
            FrameLayout k = new FrameLayout(g);
            GradientDrawable kg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { KLAW1, KLAW2, KLAW3 });
            kg.setCornerRadius(14);
            kg.setStroke(1, KLAW_RAMKA);
            k.setBackground(kg);
            LinearLayout r = Ui.poziom(g, 12);
            r.setGravity(Gravity.CENTER);
            r.addView(Ui.ikona(g, DOK_IK[i], LED, 28));
            r.addView(t(DOK[i], 21, KLAW_TXT, b4));
            k.addView(r, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            if (i == 0) {
                View led = Ui.kreska(g, LED);
                FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(Ui.MATCH, 3); ll.setMargins(22, 9, 22, 0);
                k.addView(led, ll);
            }
            final int nr = i;
            k.setOnClickListener(v -> g.akcjaDoku(nr));
            nacisk(k);
            int ww = i == 0 ? domW : kW;
            Ui.w(e, k, x, H - 20 - 84, ww, 84);
            x += ww + 10;
        }
        odswiez(WSZYSTKO);
    }

    private TextView wart(LinearLayout r, String jedn) {
        LinearLayout c = Ui.poziom(g, 6);
        c.setGravity(Gravity.BOTTOM);
        TextView v = t("", 26, TXT, b5);
        c.addView(v);
        if (!jedn.isEmpty()) c.addView(t(jedn, 19, SUB, b4), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 0, 0, 3));
        LinearLayout.LayoutParams lp = Ui.lpW(0, Ui.WRAP, 1);
        r.addView(c, lp);
        if (r.getChildCount() == 2) c.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        if (r.getChildCount() == 3) c.setGravity(Gravity.BOTTOM | Gravity.END);
        return v;
    }

    @Override void odswiez(int co) {
        Man x = man();
        if ((co & ZEGAR) != 0) { tvZeg.setText(godzina()); tvData.setText(data()); }
        if ((co & POGODA) != 0) {
            Dane.Pogoda p = g.pogoda;
            tvTemp.setText(p == null ? "–" : Dane.minus(Math.round(p.temp)) + "°C");
            int ko = kolorOstrzezenia();
            // przy ostrzeżeniu samo ostrzeżenie – czytelne w jeździe; szczegóły (noc, skrobanie) i tak się nie mieściły
            tvPog.setText(p == null ? "pobieram pogodę…" : ko != 0 ? zdanie(p.status) : odczuwalna() + ", " + p.linia2.replace(" · ", ", ").toLowerCase(PL));
            tvPog.setTextColor(ko != 0 ? ko : SUB);
        }
        if ((co & MUZ) != 0) {
            Glowna.Muz s = g.muzyka();
            if (s.jest) {
                tyt.setText(s.tytul.isEmpty() ? "—" : krotkiTytul(s.tytul));
                wyk.setText(s.wyk.isEmpty() ? (s.zrodlo.equalsIgnoreCase(s.tytul) ? "" : s.zrodlo) : s.wyk + ", " + s.zrodlo);
            } else {
                tyt.setText(s.dostep ? "Nic nie gra" : "Muzyka");
                wyk.setText(s.dostep ? "stuknij tarczę i wybierz źródło" : "włącz dostęp do powiadomień");
            }
            muzT.ustaw(s.jest ? s.okladka : null, s.jest && s.dl > 0 ? s.poz / (float) s.dl : -1, s.jest && s.dl > 0 ? Glowna.czasUtworu(s.poz) + " / " + Glowna.czasUtworu(s.dl) : "", s.jest && s.gra);
            if (!s.dostep) muzT.setOnClickListener(v -> dostepPowiadomien());
            else if (!s.jest) muzT.setOnClickListener(v -> g.pokaz("muzyka"));
            else muzT.setOnClickListener(v -> { if (g.odt.gra()) g.nawi.glos.uzytkownik(); g.odt.przelacz(); });
        }
        if ((co & POSTEP) != 0 && g.odt.jest()) {
            long d = g.odt.dlugosc(), p = g.odt.pozycja();
            muzT.postep(d > 0 ? p / (float) d : -1, d > 0 ? Glowna.czasUtworu(p) + " / " + Glowna.czasUtworu(d) : "");
        }
        if ((co & (NAWI | KAL | ZEGAR)) != 0) {
            manRow.setVisibility(x.on ? View.VISIBLE : View.GONE);
            pasyP.setVisibility(x.on && mPasy.ustaw(x.pasy, x.pasyMij) ? View.VISIBLE : View.GONE);
            celRow.setVisibility(x.on ? View.VISIBLE : View.GONE);
            szuk.setVisibility(x.on ? View.GONE : View.VISIBLE);
            klawCele.setVisibility(x.on ? View.GONE : View.VISIBLE);
            Object[] k = kalendarz();
            wpis = (Dane.Wpis) k[3];
            if (x.on) {
                ivMan.setImageBitmap(strzalka(x, 116, LED));
                String[] l = liczba(x.dyst);
                mDyst.setText(l[0]); mJedn.setText(l[1]);
                String[] ku = kierunekIUlica(x.tekst);
                mKier.setText(ku[0]); mKier.setVisibility(ku[0].isEmpty() ? View.GONE : View.VISIBLE);
                Ui.dopasuj(mUl, ku[1], 200, 25, 18, 2);
                lA.setText(x.eta.isEmpty() ? (x.linia.isEmpty() ? "Prowadzi nawigacja" : x.linia) : "Przyjazd " + x.eta);
                lB.setText(x.zostalo.isEmpty() ? "" : x.zostalo + " do celu");
                boolean kol = x.wlasna && !x.eta.isEmpty();
                celRow.setVisibility(kol ? View.VISIBLE : View.GONE);
                cMin.setText(x.czas.replace(" min", "").replace("min", "").trim());
                ((LinearLayout) cMin.getParent()).getChildAt(1).setVisibility(x.czas.contains("min") && !x.czas.contains("godz") ? View.VISIBLE : View.GONE);
                if (x.czas.contains("godz")) cMin.setText(x.czas);
                cKm.setText(liczba(x.zostalo)[0]);
                ((TextView) ((LinearLayout) cKm.getParent()).getChildAt(1)).setText(liczba(x.zostalo)[1]);
                cEta.setText(x.eta);
            } else {
                lA.setText((String) k[0]);
                lA.setTextColor(wpis != null ? (jasny ? LED : 0xFFFF8A5C) : TXT);
                lB.setText(wpis != null ? wpis.tytul + (wpis.miejsce.isEmpty() ? "" : ", " + wpis.miejsce) : (String) k[1]);
                lB.setTextColor(wpis != null ? TXT : SUB);
                klawCele.removeAllViews();
                if (wpis != null && !wpis.miejsce.isEmpty()) klawisz(wpis.tytul, "z Kalendarza", v -> prowadzDo(wpis));
                for (String[] c : szybkieCele(3 - klawCele.getChildCount())) klawisz(c[0], "recent".equals(c[4]) ? "ostatni cel" : "zapisany", v -> jedzDo(c));
                klawCele.setVisibility(klawCele.getChildCount() == 0 ? View.GONE : View.VISIBLE);
            }
            if (x.on) lA.setTextColor(TXT);
            predk.limit(x.lim);
            mapa.invalidate();
        }
        if ((co & (POZ | NAWI)) != 0) {
            if (g.maFix && !Double.isNaN(g.lat)) { mapa.pozycja(g.lat, g.lon, g.kurs); gps.setVisibility(View.GONE); }
            predk.ustaw(g.maFix ? Math.round(g.predkosc * 3.6f) : 0);
        }
    }

    private void klawisz(String a, String b, View.OnClickListener l) {
        LinearLayout k = Ui.pion(g, 0);
        k.setGravity(Gravity.CENTER);
        GradientDrawable kg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { KLAW1, KLAW3 });
        kg.setCornerRadius(12); kg.setStroke(1, KLAW_RAMKA);
        k.setBackground(kg);
        TextView ta = t(a, 19, TXT, b5); ta.setGravity(Gravity.CENTER);
        Ui.dopasuj(ta, a, 112, 19, 14, 1);
        TextView tb = t(b, 15, SUB, b4); tb.setGravity(Gravity.CENTER);
        k.addView(ta, Ui.lp(Ui.MATCH, Ui.WRAP)); k.addView(tb, Ui.lp(Ui.MATCH, Ui.WRAP));
        k.setPadding(8, 0, 8, 0);
        k.setOnClickListener(l);
        nacisk(k);
        klawCele.addView(k, Ui.lpW(0, Ui.MATCH, 1));
    }

    /** „Skręć w prawo w ulicę Nadbystrzycką” → {„w prawo”, „Nadbystrzycką”}; gdy się nie da – {„”, całość}. */
    static String[] kierunekIUlica(String t) {
        if (t == null) return new String[] { "", "" };
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("^(.*?)\\s+(?:w ulicę|w aleję|w plac|na rondo|w|na)\\s+(\\p{Lu}.*)$").matcher(t);
        if (r.find()) {
            String k = r.group(1).replaceFirst("^(Skręć|Skręcaj|Zjedź|Jedź|Trzymaj się)\\s+", "");
            return new String[] { k, r.group(2) };
        }
        return new String[] { "", t };
    }

    // ================================================================== tarcze
    /** Chromowana luneta i czarna tarcza – wspólne dla obu zegarów. */
    static void luneta(Canvas c, float cx, float cy, float r, Paint p, boolean jasny) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, new int[] { 0xFFF3F5F7, 0xFF7B8087, 0xFF25282C, 0xFF9AA0A6, 0xFFF6F8FA }, new float[] { 0, 0.25f, 0.5f, 0.75f, 1 }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
        // tarcza: czarna (jak w E53 nocą) albo biała (sportowe białe zegary)
        p.setShader(new RadialGradient(cx, cy - r * 0.16f, r * 1.05f, jasny ? new int[] { 0xFFFFFFFF, 0xFFE2E5E9 } : new int[] { 0xFF16171A, 0xFF050506 }, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 0.954f, p);
        p.setShader(null);
    }

    /** Prędkościomierz 0–160 km/h: wskazówka i świecący łuk do bieżącej prędkości, cyfry w środku, znak ograniczenia. */
    static final class Tarcza extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF luk = new RectF();
        private final Typeface f;
        private float cel = 0, teraz = 0;
        private long t0 = 0;
        private String lim = "";
        private final boolean jasny;
        private final int led, txt, sub, kreska, cyfra, cyfraSwieci;

        Tarcza(Context c, Typeface f, boolean jasny) {
            super(c); this.f = f; this.jasny = jasny; tx.setTypeface(f); tx.setTextAlign(Paint.Align.CENTER);
            led = led(jasny); txt = jasny ? 0xFF16181C : 0xFFF2F3F5; sub = jasny ? 0xFF5E636B : 0xFF9A9EA6;
            kreska = jasny ? 0xFF3A3D42 : 0xFF8A8E95; cyfra = jasny ? 0xFF2A2D31 : 0xFF9A9EA6; cyfraSwieci = jasny ? 0xFFB8380A : 0xFFFFD2BF;
        }

        void ustaw(int kmh) {
            float v = Math.max(0, Math.min(170, kmh));
            if (t0 == 0) teraz = v;   // pierwszy odczyt od razu, bez przejazdu wskazówki od zera
            if (Math.abs(v - cel) >= 0.5f || t0 == 0) { cel = v; t0 = SystemClock.uptimeMillis(); invalidate(); }
        }
        void limit(String l) { if (!l.equals(lim)) { lim = l; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cx = w / 2, cy = getHeight() / 2f, r = w / 2 - 2;
            // wskazówka dogania prędkość w ~0,4 s
            float d = cel - teraz;
            teraz = Math.abs(d) < 0.3f ? cel : teraz + d * 0.28f;
            luneta(c, cx, cy, r, p, jasny);
            float a0 = -135, a1 = 135;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int v = 0; v <= 160; v += 5) {
                double a = Math.toRadians(a0 + (a1 - a0) * v / 160.0);
                boolean duza = v % 20 == 0, swieci = v <= teraz;
                float r0 = r * (duza ? 0.80f : 0.84f), r1 = r * 0.89f;
                p.setStrokeWidth(duza ? 3 : 1.5f);
                p.setColor(swieci ? led : kreska);
                c.drawLine(cx + (float) Math.sin(a) * r0, cy - (float) Math.cos(a) * r0, cx + (float) Math.sin(a) * r1, cy - (float) Math.cos(a) * r1, p);
                if (duza) {
                    tx.setTextSize(r * 0.115f);
                    tx.setColor(swieci ? cyfraSwieci : cyfra);
                    float rr = r * 0.68f;
                    c.drawText(String.valueOf(v), cx + (float) Math.sin(a) * rr, cy - (float) Math.cos(a) * rr + r * 0.04f, tx);
                }
            }
            float kat = (a1 - a0) * teraz / 160f;
            luk.set(cx - r * 0.92f, cy - r * 0.92f, cx + r * 0.92f, cy + r * 0.92f);
            if (kat > 0.5f) {
                p.setStrokeWidth(12); p.setColor((led & 0xFFFFFF) | 0x33000000); c.drawArc(luk, a0 - 90, kat, false, p);
                p.setStrokeWidth(4); p.setColor(led); c.drawArc(luk, a0 - 90, kat, false, p);
            }
            double an = Math.toRadians(a0 + kat);
            float n0 = r * 0.59f, n1 = r * 0.90f;
            p.setStrokeWidth(12); p.setColor((led & 0xFFFFFF) | 0x40000000);
            c.drawLine(cx + (float) Math.sin(an) * n0, cy - (float) Math.cos(an) * n0, cx + (float) Math.sin(an) * n1, cy - (float) Math.cos(an) * n1, p);
            p.setStrokeWidth(5); p.setColor(led);
            c.drawLine(cx + (float) Math.sin(an) * n0, cy - (float) Math.cos(an) * n0, cx + (float) Math.sin(an) * n1, cy - (float) Math.cos(an) * n1, p);
            tx.setColor(txt); tx.setTextSize(r * 0.59f);
            c.drawText(String.valueOf(Math.round(teraz)), cx, cy + r * 0.13f, tx);
            tx.setColor(sub); tx.setTextSize(r * 0.108f);
            c.drawText("km/h", cx, cy + r * 0.32f, tx);
            if (!lim.isEmpty()) {
                float zy = cy + r * 0.58f, zr = r * 0.155f;
                p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); c.drawCircle(cx, zy, zr, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(zr * 0.2f); p.setColor(0xFFE0392B); c.drawCircle(cx, zy, zr - zr * 0.1f, p);
                tx.setColor(0xFF111111); tx.setTextSize(zr * 0.85f);
                c.drawText(lim, cx, zy + zr * 0.3f, tx);
            }
            if (teraz != cel) postInvalidateOnAnimation();
        }
    }

    /** Muzyka jako tarcza: okładka w kole, łuk postępu utworu, czas na dole. */
    static final class TarczaMuzyki extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG), ok = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF luk = new RectF();
        private Bitmap okl;
        private float czesc = -1;
        private String czas = "";
        private boolean gra = false;
        private final boolean jasny;
        private final int led;

        TarczaMuzyki(Context c, Typeface f, boolean jasny) { super(c); this.jasny = jasny; led = led(jasny); tx.setTypeface(f); tx.setTextAlign(Paint.Align.CENTER); }

        void ustaw(Bitmap b, float cz, String czasTxt, boolean gra) {
            if (b != okl) { okl = b; ok.setShader(null); }
            czesc = cz; czas = czasTxt; this.gra = gra;
            invalidate();
        }

        void postep(float cz, String czasTxt) { if (Math.abs(cz - czesc) > 0.001f || !czasTxt.equals(czas)) { czesc = cz; czas = czasTxt; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cx = w / 2, cy = getHeight() / 2f, r = w / 2 - 2;
            luneta(c, cx, cy, r, p, jasny);
            float ro = r * 0.73f;
            if (okl != null) {
                if (ok.getShader() == null) {
                    BitmapShader s = new BitmapShader(okl, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    Matrix mx = new Matrix();
                    float sk = 2 * ro / Math.min(okl.getWidth(), okl.getHeight());
                    mx.setScale(sk, sk);
                    mx.postTranslate(cx - okl.getWidth() * sk / 2, cy - okl.getHeight() * sk / 2);
                    s.setLocalMatrix(mx);
                    ok.setShader(s);
                }
                c.drawCircle(cx, cy, ro, ok);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(cx, cy, ro, jasny ? new int[] { 0xFFF4F5F7, 0xFFD9DCE0 } : new int[] { 0xFF2A2C30, 0xFF121315 }, null, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, ro, p);
                p.setShader(null);
                tx.setColor(led); tx.setTextSize(r * 0.3f);
                c.drawText("♪", cx, cy + r * 0.1f, tx);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3); p.setColor(jasny ? 0x40000000 : 0x99000000);
            c.drawCircle(cx, cy, ro, p);
            luk.set(cx - r * 0.84f, cy - r * 0.84f, cx + r * 0.84f, cy + r * 0.84f);
            p.setStrokeWidth(6); p.setColor(jasny ? 0xFFD2D5DA : 0xFF2A2C30);
            c.drawArc(luk, 0, 360, false, p);
            if (czesc >= 0) {
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(14); p.setColor((led & 0xFFFFFF) | 0x33000000); c.drawArc(luk, -90, 360 * czesc, false, p);
                p.setStrokeWidth(6); p.setColor(led); c.drawArc(luk, -90, 360 * czesc, false, p);
            }
            if (!czas.isEmpty() || okl != null) {
                String napis = czas.isEmpty() ? (gra ? "gra" : "pauza") : czas;
                tx.setTextSize(17);
                float zn = 22, tw = tx.measureText(napis) + 28 + zn, y = getHeight() - 22;
                p.setStyle(Paint.Style.FILL); p.setColor(jasny ? 0xFFFFFFFF : 0xFF0B0B0C);
                c.drawRoundRect(cx - tw / 2, y - 14, cx + tw / 2, y + 14, 14, 14, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(jasny ? 0xFFC3C7CD : 0xFF3A3D42);
                c.drawRoundRect(cx - tw / 2, y - 14, cx + tw / 2, y + 14, 14, 14, p);
                // znak: ❚❚ gdy gra (stuknij – pauza), ▶ gdy pauza
                float zx = cx - tw / 2 + 16;
                p.setStyle(Paint.Style.FILL); p.setColor(led);
                if (gra) { c.drawRect(zx, y - 6, zx + 4, y + 6, p); c.drawRect(zx + 8, y - 6, zx + 12, y + 6, p); }
                else { android.graphics.Path tr = new android.graphics.Path(); tr.moveTo(zx, y - 7); tr.lineTo(zx + 11, y); tr.lineTo(zx, y + 7); tr.close(); c.drawPath(tr, p); }
                tx.setColor(jasny ? 0xFF3A3D42 : 0xFFC9CCD1);
                c.drawText(napis, cx + zn / 2, y + 6, tx);
            }
        }
    }
}
