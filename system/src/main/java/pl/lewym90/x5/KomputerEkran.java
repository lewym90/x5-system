package pl.lewym90.x5;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** Ekran „Komputer” (od 1.16): Jazda, Paliwo, Serwis, Statystyki i wpisywanie tankowania klawiaturą liczbową. Liczy klasa Komputer. */
final class KomputerEkran {
    static final String[] KARTY = { "Jazda", "Paliwo", "Serwis", "Statystyki" };
    private static final int[] IKONY = { R.drawable.ic_predkosc, R.drawable.ic_paliwo, R.drawable.ic_klucz, R.drawable.ic_wykres };
    // wybór zostaje po przebudowie ekranu (np. zmiana na noc)
    static int karta = 0, etap = 0, okres = 1;
    static boolean wyborZrobione = false;
    static Formularz form = null;

    private final Glowna g;
    private final Motyw m;
    private FrameLayout e;
    private int x, y, w, hh;
    private final int ODS = 12;

    // Jazda na żywo
    private Luk luk;
    private TextView tPred, tWys, tSetka;
    private final TextView[] tJ = new TextView[6];
    private int szerJ;

    KomputerEkran(Glowna g) { this.g = g; this.m = g.m; }

    static String tytul() { return form != null ? form.tytul : "Komputer"; }

    void buduj(FrameLayout e, int x, int y, int w, int hh) {
        this.e = e; this.x = x; this.y = y; this.w = w; this.hh = hh;
        if (form != null) { formularz(); return; }
        zakladki();
        switch (karta) {
            case 1: paliwo(); break;
            case 2: serwis(); break;
            case 3: statystyki(); break;
            default: jazda();
        }
    }

    // ================================================================== klocki
    private void zakladki() {
        LinearLayout r = Ui.poziom(g, 8);
        for (int i = 0; i < 4; i++) {
            final int nr = i; boolean akt = karta == i;
            LinearLayout b = Ui.poziom(g, 9);
            b.setGravity(Gravity.CENTER);
            b.setPadding(10, 0, 10, 0);
            b.setBackground(akt ? Ui.kafelAkcent(m) : Ui.kafel(m));
            int k = akt ? m.naAkc : m.txt;
            b.addView(Ui.ikona(g, IKONY[i], k, 24), Ui.lp(24, 24));
            TextView t = Ui.tekst(g, "", 20, k, akt ? Ui.J500 : Ui.J400);
            Ui.dopasuj(t, KARTY[i], 96, 20, 14, 1);
            b.addView(t);
            b.setOnClickListener(v -> { karta = nr; wyborZrobione = false; g.zbuduj(); });
            r.addView(b, Ui.lpW(0, Ui.MATCH, 1));
        }
        if (m.klasyczny()) Ui.w(e, r, 296, 12, 644, 52); else Ui.w(e, r, 262, 17, 612, 52);
    }

    private FrameLayout pole(int px, int py, int pw, int ph, boolean kafel) {
        FrameLayout f = Ui.w(e, new FrameLayout(g), x + px, y + py, pw, ph);
        f.setBackground(kafel ? Ui.kafel(m) : Ui.karta(m));
        return f;
    }

    /** Napis z mniejszą, spokojniejszą jednostką: „42,6 km”. */
    private CharSequence zJedn(String war, String jedn) {
        SpannableStringBuilder s = new SpannableStringBuilder(war);
        if (jedn.isEmpty() || war.equals("–")) return s;
        s.append(" ").append(jedn);
        s.setSpan(new Mniejszy(0.5f, Ui.J400), war.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(m.sub), war.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }
    private static final class Mniejszy extends MetricAffectingSpan {
        final float r; final Typeface f;
        Mniejszy(float r, Typeface f) { this.r = r; this.f = f; }
        @Override public void updateMeasureState(TextPaint p) { p.setTextSize(p.getTextSize() * r); p.setTypeface(f); }
        @Override public void updateDrawState(TextPaint p) { updateMeasureState(p); }
    }

    /** Kafelek z podpisem i dużą liczbą; oddaje pole liczby (do odświeżania na żywo). */
    private TextView liczba(int px, int py, int pw, int ph, String et, CharSequence war, float f) {
        FrameLayout k = pole(px, py, pw, ph, false);
        LinearLayout l = Ui.pion(g, 0);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(22, 0, 12, 0);
        TextView n = Ui.tekst(g, "", 19, m.sub, Ui.J400);
        Ui.dopasuj(n, et, pw - 36, 19, 14, 1);
        l.addView(n);
        TextView t = Ui.tekst(g, "", f, m.txt, Ui.J500);
        t.setFontFeatureSettings("tnum,lnum");
        Ui.dopasuj(t, war, pw - 36, f, 20, 1);
        l.addView(t, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 5, 0, 0));
        k.addView(l, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        return t;
    }

    private View przycisk(int px, int py, int pw, int ph, String t, int ikona, boolean glowny, float f, Runnable co) {
        LinearLayout b = Ui.poziom(g, 14);
        b.setGravity(Gravity.CENTER);
        b.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
        int k = glowny ? m.naAkc : m.txt;
        if (ikona != 0) b.addView(Ui.ikona(g, ikona, k, Math.round(f * 1.15f)), Ui.lp(Math.round(f * 1.15f), Math.round(f * 1.15f)));
        TextView n = Ui.tekst(g, "", f, k, glowny ? Ui.J500 : Ui.J400);
        Ui.dopasuj(n, t, pw - 24 - (ikona != 0 ? Math.round(f * 1.15f) + 14 : 0), f, 15, 1);
        b.addView(n);
        b.setOnClickListener(v -> co.run());
        Ui.w(e, b, x + px, y + py, pw, ph);
        return b;
    }

    private void wybor(String[] nazwy, int akt, int px, int py, int pw, int ph, java.util.function.IntConsumer co) {
        int s = (pw - (nazwy.length - 1) * 10) / nazwy.length;
        for (int i = 0; i < nazwy.length; i++) { final int nr = i; przycisk(px + i * (s + 10), py, s, ph, nazwy[i], 0, i == akt, 20, () -> { co.accept(nr); g.zbuduj(); }); }
    }

    private int szary() { return m.ciemny ? 0x38FFFFFF : 0x24000000; }
    private static int alarm(boolean ciemny, int a, int zwykly) { return a == 2 ? (ciemny ? 0xFFFF7A6B : 0xFFC0261A) : a == 1 ? (ciemny ? 0xFFFFB03B : 0xFFB35A00) : zwykly; }

    // ================================================================== Jazda
    private void jazda() {
        int lw = Math.round(w * 0.485f), px = lw + ODS, pw = w - px;
        FrameLayout k = pole(0, 0, lw, hh, false);
        int r = Math.min(lw - 60, hh - 96);
        luk = new Luk(g, szary(), m.akcent);
        Ui.w(k, luk, (lw - r) / 2, 22, r, r);
        tPred = Ui.tekst(g, "", 118, m.txt, Ui.J500);
        tPred.setGravity(Gravity.CENTER); tPred.setFontFeatureSettings("tnum,lnum");
        Ui.w(k, tPred, 0, 22 + r / 2 - 84, lw, 130);
        TextView j = Ui.tekst(g, "km/h", 22, m.sub, Ui.J400);
        j.setGravity(Gravity.CENTER);
        Ui.w(k, j, 0, 22 + r / 2 + 50, lw, 30);
        LinearLayout d = Ui.poziom(g, 0);
        tWys = Ui.tekst(g, "", 22, m.txt, Ui.J500); tSetka = Ui.tekst(g, "", 22, m.txt, Ui.J500);
        tWys.setGravity(Gravity.CENTER); tSetka.setGravity(Gravity.CENTER);
        d.addView(tWys, Ui.lpW(0, Ui.WRAP, 1)); d.addView(tSetka, Ui.lpW(0, Ui.WRAP, 1));
        Ui.w(k, d, 16, hh - 58, lw - 32, 36);

        wybor(new String[] { "Ta jazda", "Dziś", "Od tankowania" }, etap, px, 0, pw, 58, i -> etap = i);
        String[] et = { "Dystans", "Czas", "Średnia", "Najszybciej", "Postój", "Koszt paliwa" };
        szerJ = (pw - ODS) / 2; int wys = (hh - 58 - 3 * ODS) / 3;
        for (int i = 0; i < 6; i++) tJ[i] = liczba(px + (i % 2) * (szerJ + ODS), 58 + ODS + (i / 2) * (wys + ODS), szerJ, wys, et[i], "–", 44);
        odswiez();
    }

    /** Co sekundę z nową pozycją GPS (tylko karta Jazda). */
    void odswiez() {
        if (luk == null) return;
        int v = Math.round(g.predkoscTeraz());
        luk.ustaw(v);
        tPred.setText(v < 0 ? "–" : String.valueOf(v));
        tWys.setText(podpis("Wysokość ", Double.isNaN(Komputer.wysokosc) ? "–" : Math.round(Komputer.wysokosc) + " m"));
        tSetka.setText(podpis("0–100 ", Komputer.naj100 > 0 ? Komputer.ulamek(Komputer.naj100, 1) + " s" : "–"));
        Komputer.Etap s = Komputer.etap(g, etap);
        List<Komputer.Tank> tk = Komputer.tankowania(g);
        double sp = Komputer.spalanie(tk);
        war(0, Komputer.ulamek(s.km, s.km < 1000 ? 1 : 0), "km");
        war(1, s.sek >= 3600 ? String.format(Glowna.PL, "%d:%02d", s.sek / 3600, s.sek / 60 % 60) : String.valueOf(s.sek / 60), s.sek >= 3600 ? "h" : "min");
        war(2, s.sek >= 60 && s.km >= 0.2 ? String.valueOf(Math.round(s.km / (s.sek / 3600.0))) : "–", "km/h");
        war(3, s.maks >= 3 ? String.valueOf(Math.round(s.maks)) : "–", "km/h");
        long po = s.postoj;
        war(4, po >= 3600 ? String.format(Glowna.PL, "%d:%02d", po / 3600, po / 60 % 60) : String.valueOf(po / 60), po >= 3600 ? "h" : "min");
        war(5, sp > 0 && !tk.isEmpty() ? "ok. " + Komputer.ulamek(s.km * sp / 100 * tk.get(tk.size() - 1).cena, 0) : "–", "zł");
    }
    private void war(int i, String v, String j) { Ui.dopasuj(tJ[i], zJedn(v, j), szerJ - 36, 44, 20, 1); }
    private CharSequence podpis(String et, String v) {
        SpannableStringBuilder s = new SpannableStringBuilder(et).append(v);
        s.setSpan(new Mniejszy(1, Ui.J400), 0, et.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(m.sub), 0, et.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    // ================================================================== Paliwo
    private void paliwo() {
        List<Komputer.Tank> tk = Komputer.tankowania(g);
        double sp = Komputer.spalanie(tk), prz = Komputer.przebieg(g), bak = Komputer.wBaku(tk, prz);
        long teraz = System.currentTimeMillis();
        int lw = Math.round(w * 0.375f), px = lw + ODS, pw = w - px;
        FrameLayout k = pole(0, 0, lw, hh, false);
        LinearLayout l = Ui.pion(g, 0);
        l.setPadding(28, 26, 24, 0);
        if (bak >= 0) {
            l.addView(Ui.tekst(g, "Starczy jeszcze na ok.", 20, m.sub, Ui.J400));
            TextView t = Ui.tekst(g, "", 96, m.txt, Ui.J500);
            Ui.dopasuj(t, zJedn(String.valueOf(Math.round(bak / sp * 100 / 10) * 10), "km"), lw - 54, 96, 50, 1);
            l.addView(t, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 4, 0, 0));
            Pasek p = new Pasek(g, szary(), bak / Komputer.BAK < 0.12 ? alarm(m.ciemny, 1, 0) : m.akcent, (float) (bak / Komputer.BAK));
            l.addView(p, Ui.lpM(Ui.MATCH, 14, 0, 14, 6, 0));
            opis(l, "W baku ok. " + Math.round(bak) + " l, licząc z Twojego spalania i tankowań", lw - 54, 18, 3);
        } else {
            l.addView(Ui.tekst(g, tk.isEmpty() ? "Zasięg i spalanie" : "Zasięg", 24, m.txt, Ui.J500));
            boolean pelne = false; for (Komputer.Tank t : tk) pelne |= t.pelno;
            opis(l, pelne ? "Pierwsze tankowanie do pełna jest. Po następnym do pełna policzę spalanie i na ile starczy paliwa."
                    : "Policzę je po dwóch tankowaniach do pełna. Zapisuj litry, cenę i stan licznika przy każdym tankowaniu.", lw - 54, 20, 6);
        }
        k.addView(l, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        przycisk(24, hh - 124, lw - 48, 100, "Tankuję", R.drawable.ic_paliwo, true, 34, () -> tankuje(null));

        int s3 = (pw - 2 * ODS) / 3, h1 = 116;
        liczba(px, 0, s3, h1, "Spalanie", zJedn(sp > 0 ? Komputer.ulamek(sp, 1) : "–", "l/100 km"), 38);
        liczba(px + s3 + ODS, 0, s3, h1, "100 km kosztuje", zJedn(sp > 0 ? String.valueOf(Math.round(sp * tk.get(tk.size() - 1).cena)) : "–", "zł"), 38);
        liczba(px + 2 * (s3 + ODS), 0, pw - 2 * (s3 + ODS), h1, "W tym miesiącu", zJedn(Komputer.liczba(Komputer.paliwoWMiesiacu(tk, teraz)), "zł"), 38);

        int y2 = h1 + ODS, h2 = Math.round((hh - y2 - ODS) * 0.5f), y3 = y2 + h2 + ODS;
        FrameLayout c = pole(px, y2, pw, h2, false);
        LinearLayout n = Ui.poziom(g, 0);
        n.addView(Ui.tekst(g, "Cena litra", 20, m.sub, Ui.J400), Ui.lpW(0, Ui.WRAP, 1));
        if (!tk.isEmpty()) n.addView(Ui.tekst(g, Komputer.ulamek(tk.get(tk.size() - 1).cena, 2) + " zł", 20, m.txt, Ui.J500));
        Ui.w(c, n, 24, 16, pw - 48, 28);
        double[] ceny = new double[Math.min(10, tk.size())];
        for (int i = 0; i < ceny.length; i++) ceny[i] = tk.get(tk.size() - ceny.length + i).cena;
        if (ceny.length >= 2) Ui.w(c, new Linia(g, m.akcent, ceny), 24, 50, pw - 48, h2 - 66);
        else { TextView t = Ui.tekst(g, "Wykres pojawi się po dwóch tankowaniach.", 19, m.dim, Ui.J400); Ui.auto(t, 14); Ui.w(c, t, 24, h2 / 2 - 6, pw - 48, 30); }

        FrameLayout li = pole(px, y3, pw, hh - y3, false);
        if (tk.isEmpty()) { TextView t = Ui.tekst(g, "Tu będą Twoje tankowania. Stuknięcie pozwala poprawić wpis.", 19, m.dim, Ui.J400); Ui.auto(t, 14); t.setGravity(Gravity.CENTER_VERTICAL); Ui.w(li, t, 24, 0, pw - 48, hh - y3); return; }
        ScrollView sv = new ScrollView(g); sv.setVerticalScrollBarEnabled(false);
        LinearLayout ls = Ui.pion(g, 0);
        for (int i = tk.size() - 1; i >= 0; i--) {
            Komputer.Tank t = tk.get(i);
            LinearLayout r = Ui.poziom(g, 12);
            Calendar q = Calendar.getInstance(); q.setTimeInMillis(t.t);
            r.addView(Ui.tekst(g, q.get(Calendar.DAY_OF_MONTH) + " " + Komputer.SKR[q.get(Calendar.MONTH)], 20, m.sub, Ui.J400), Ui.lp(88, Ui.WRAP));
            r.addView(Ui.auto(Ui.tekst(g, Komputer.litry(t.l) + " l po " + Komputer.ulamek(t.cena, 2) + " zł" + (t.pelno ? "" : ", nie do pełna") + (t.gdzie.isEmpty() ? "" : ", " + t.gdzie), 20, m.txt, Ui.J400), 15), Ui.lpW(0, Ui.WRAP, 1));
            r.addView(Ui.tekst(g, Komputer.zl(t.razem()) + " zł", 20, m.txt, Ui.J500));
            r.setOnClickListener(v -> tankuje(t));
            ls.addView(r, Ui.lp(Ui.MATCH, 48));
        }
        sv.addView(ls);
        Ui.w(li, sv, 24, 6, pw - 48, hh - y3 - 12);
    }
    private void opis(LinearLayout l, String t, int szer, float f, int linie) {
        TextView o = Ui.tekst(g, "", f, m.sub, Ui.J400);
        o.setLineSpacing(3, 1);
        Ui.dopasuj(o, t, szer, f, 15, linie);
        l.addView(o, Ui.lpM(szer, Ui.WRAP, 0, 14, 0, 0));
    }

    // ================================================================== Serwis
    private void serwis() {
        List<Komputer.Serwis> l = Komputer.serwis(g);
        double prz = Komputer.przebieg(g); long teraz = System.currentTimeMillis();
        List<Object[]> z = new ArrayList<>();
        for (Komputer.Serwis s : l) z.add(new Object[] { s, Komputer.termin(s, prz, teraz) });
        Collections.sort(z, (a, b) -> { boolean u = ((Komputer.Serwis) a[0]).ustawiony(), v = ((Komputer.Serwis) b[0]).ustawiony(); return u != v ? (u ? -1 : 1) : Double.compare(((Komputer.Termin) b[1]).ile, ((Komputer.Termin) a[1]).ile); });
        int hp = 80, hl = hh - hp - ODS, wk = (hl - 2 * ODS) / 3, sk = (w - ODS) / 2;
        ScrollView sv = new ScrollView(g); sv.setVerticalScrollBarEnabled(false);
        FrameLayout f = new FrameLayout(g);
        for (int i = 0; i < z.size(); i++) {
            Komputer.Serwis s = (Komputer.Serwis) z.get(i)[0]; Komputer.Termin t = (Komputer.Termin) z.get(i)[1];
            LinearLayout k = Ui.pion(g, 0);
            k.setGravity(Gravity.CENTER_VERTICAL);
            k.setPadding(24, 0, 24, 0);
            k.setBackground(Ui.karta(m));
            LinearLayout r = Ui.poziom(g, 14);
            TextView n = Ui.tekst(g, "", 23, m.txt, Ui.J400), kd = Ui.tekst(g, "", 27, s.ustawiony() ? alarm(m.ciemny, t.alarm, m.txt) : m.akcent, Ui.J500);
            Ui.dopasuj(n, s.nazwa, (sk - 62) * 45 / 100, 23, 16, 1);
            Ui.dopasuj(kd, t.kiedy, (sk - 62) * 55 / 100, 27, 16, 1);
            kd.setGravity(Gravity.END);
            r.addView(n, Ui.lpW(0, Ui.WRAP, 1)); r.addView(kd);
            k.addView(r, Ui.lp(Ui.MATCH, 36));
            k.addView(new Pasek(g, szary(), alarm(m.ciemny, t.alarm, m.akcent), (float) t.ile), Ui.lpM(Ui.MATCH, 9, 0, 9, 0, 9));
            k.addView(Ui.auto(Ui.tekst(g, t.opis, 18, m.sub, Ui.J400), 14), Ui.lp(Ui.MATCH, 24));
            k.setOnClickListener(v -> { if (wyborZrobione) { wyborZrobione = false; zrobione(s); } else ustawSerwis(s); });
            Ui.w(f, k, (i % 2) * (sk + ODS), (i / 2) * (wk + ODS), sk, wk);
        }
        sv.addView(f);
        Ui.w(e, sv, x, y, w, hl);
        if (wyborZrobione) {
            TextView t = Ui.tekst(g, "", 23, m.txt, Ui.J500); t.setGravity(Gravity.CENTER_VERTICAL);
            Ui.dopasuj(t, "Stuknij na liście to, co zostało zrobione", sk - 10, 23, 16, 2);
            Ui.w(e, t, x + 10, y + hh - hp, sk - 10, hp);
            przycisk(sk + ODS, hh - hp, sk, hp, "Anuluj", R.drawable.ic_x, false, 24, () -> { wyborZrobione = false; g.zbuduj(); });
        } else {
            przycisk(0, hh - hp, sk, hp, "Zrobione, zapisz", R.drawable.ic_check, true, 26, () -> { wyborZrobione = true; g.zbuduj(); });
            przycisk(sk + ODS, hh - hp, sk, hp, "Dodaj własne", R.drawable.ic_plus, false, 24, () -> Okna.tekst(g, "Co dodać do serwisu?", "np. rozrząd, świece, klimatyzacja", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, n -> {
                if (n.trim().isEmpty()) return;
                Komputer.Serwis s = Komputer.nowy("w" + System.currentTimeMillis(), n.trim(), Komputer.KM, 0, 12); s.wlasny = true;
                ustawSerwis(s);
            }));
        }
    }

    private void ustawSerwis(Komputer.Serwis s) {
        Formularz f = new Formularz(s.nazwa);
        double prz = Komputer.przebieg(g);
        if (s.typ == Komputer.DATA) {
            f.pola.add(new Pole("Ważne do", "", Pole.DATA, s.doT > 0 ? Pole.data(s.doT) : "", false));
            f.pola.add(new Pole("Powtarza się co", "mies.", Pole.CALA, String.valueOf(s.coMies), true));
        } else if (s.typ == Komputer.OPONY) {
            f.a = "Zimowe"; f.b = "Letnie"; f.aWybrane = s.ostT == 0 || s.zimowe;
            f.pola.add(new Pole("Założone dnia", "", Pole.DATA, s.ostT > 0 ? Pole.data(s.ostT) : "", false));
        } else {
            f.pola.add(new Pole("Ostatnio przy", "km", Pole.CALA, s.ostKm >= 0 ? String.valueOf(Math.round(s.ostKm)) : "", true));
            f.pola.add(new Pole("Ostatnio dnia", "", Pole.DATA, s.ostT > 0 ? Pole.data(s.ostT) : "", true));
            f.pola.add(new Pole("Wymiana co", "km", Pole.CALA, s.coKm > 0 ? String.valueOf(s.coKm) : "", true));
            f.pola.add(new Pole("albo co", "mies.", Pole.CALA, s.coMies > 0 ? String.valueOf(s.coMies) : "", true));
        }
        f.zapisz = () -> {
            if (s.typ == Komputer.DATA) { s.doT = f.pola.get(0).czas(); s.coMies = (int) f.pola.get(1).liczba(); }
            else if (s.typ == Komputer.OPONY) { s.ostT = f.pola.get(0).czas(); s.zimowe = f.aWybrane; }
            else {
                boolean km = !f.pola.get(0).w.isEmpty(), d = !f.pola.get(1).w.isEmpty(); int ck = (int) f.pola.get(2).liczba(), cm = (int) f.pola.get(3).liczba();
                if (!(km && ck > 0) && !(d && cm > 0)) return "Podaj parę: przebieg i „co ile km” albo dzień i „co ile miesięcy”.";
                if (km && prz >= 0 && f.pola.get(0).liczba() > prz + 50 && !f.mimoTo) { f.mimoTo = true; return "To więcej niż obecny przebieg (" + Komputer.liczba(prz) + " km). Stuknij jeszcze raz, żeby zapisać mimo to."; }
                s.ostKm = km ? f.pola.get(0).liczba() : -1; s.ostT = d ? f.pola.get(1).czas() : 0; s.coKm = ck; s.coMies = cm;
            }
            Komputer.zapiszSerwis(g, s);
            return null;
        };
        if (Komputer.serwis(g).contains(s) && s.wlasny) f.usun = () -> Komputer.usunSerwis(g, s);
        otworz(f);
    }

    private void zrobione(Komputer.Serwis s) {
        Formularz f = new Formularz(s.nazwa + ": zrobione");
        double prz = Komputer.przebieg(g); long dzis = System.currentTimeMillis();
        if (s.typ == Komputer.DATA) f.pola.add(new Pole("Ważne do", "", Pole.DATA, Pole.data(Komputer.plusMies(Math.max(dzis, s.doT), s.coMies > 0 ? s.coMies : 12)), false));
        else f.pola.add(new Pole("Kiedy", "", Pole.DATA, Pole.data(dzis), false));
        if (s.typ == Komputer.KM) f.pola.add(0, new Pole("Przebieg", prz >= 0 ? "km, podpowiada GPS" : "km", Pole.CALA, prz >= 0 ? String.valueOf(Math.round(prz)) : "", false));
        f.pola.add(new Pole("Koszt", "zł, możesz pominąć", Pole.ULAMEK, "", true));
        f.zapisz = () -> {
            int n = f.pola.size();
            Komputer.zrobione(g, s, s.typ == Komputer.KM ? f.pola.get(0).liczba() : -1, f.pola.get(n - 2).czas(), f.pola.get(n - 1).liczba());
            g.toast("Zapisane: " + s.nazwa);
            if (s.typ == Komputer.KM && !s.ustawiony()) ustawSerwis(s);   // nie ma jeszcze „co ile” – od razu pytamy
            return null;
        };
        otworz(f);
    }

    // ================================================================== Statystyki
    private void statystyki() {
        long teraz = System.currentTimeMillis();
        Komputer.Stat s = Komputer.statystyki(g, okres, teraz);
        double sluzb = 0;
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(teraz); Calendar q = Calendar.getInstance();
        for (Kilometrowka.Trasa t : Kilometrowka.wszystkie(g)) { q.setTimeInMillis(t.start); if (okres == 2 || q.get(Calendar.YEAR) == c.get(Calendar.YEAR) && (okres == 1 || q.get(Calendar.MONTH) == c.get(Calendar.MONTH))) sluzb += t.km; }
        sluzb = Math.min(sluzb, s.suma);
        int lw = Math.round(w * 0.61f), px = lw + ODS, pw = w - px;
        wybor(new String[] { "Miesiąc", "Rok", "Od początku" }, okres, 0, 0, Math.min(lw - 180, 570), 54, i -> okres = i);
        int[] nt = Komputer.doWyslania(g);
        if (nt[0] + nt[1] + nt[2] > 0) przycisk(lw - 168, 0, 168, 54, "Na telefon", R.drawable.ic_qr, false, 19, () -> Okna.kodyKomputera(g));
        FrameLayout k = pole(0, 54 + ODS, lw, hh - 54 - ODS, false);
        LinearLayout n = Ui.poziom(g, 0);
        n.addView(Ui.tekst(g, "Kilometry", 20, m.sub, Ui.J400), Ui.lpW(0, Ui.WRAP, 1));
        n.addView(Ui.tekst(g, Komputer.liczba(s.suma) + " km", 32, m.txt, Ui.J500));
        Ui.w(k, n, 26, 16, lw - 52, 44);
        if (s.suma < 1) { TextView t = Ui.tekst(g, "", 20, m.dim, Ui.J400); t.setGravity(Gravity.CENTER); Ui.dopasuj(t, "Kilometry liczą się same od pierwszej jazdy z tą wersją.", lw - 120, 20, 16, 2); Ui.w(k, t, 60, (hh - 54) / 2 - 20, lw - 120, 60); }
        else Ui.w(k, new Slupki(g, m, s), 20, 68, lw - 40, hh - 54 - ODS - 82);

        int s2 = (pw - ODS) / 2, h1 = 124, h2 = 122;
        liczba(px, 0, s2, h1, "Kilometr kosztuje", zJedn(s.suma >= 100 && s.wydatki() > 0 ? Komputer.ulamek(s.wydatki() / s.suma, 2) : "–", "zł"), 40);
        liczba(px + s2 + ODS, 0, pw - s2 - ODS, h1, "Wydatki", zJedn(Komputer.liczba(s.wydatki()), "zł"), 40);
        FrameLayout p = pole(px, h1 + ODS, pw, h2, false);
        LinearLayout r = Ui.poziom(g, 8);
        TextView sl = Ui.auto(Ui.tekst(g, "Służbowo " + Komputer.liczba(sluzb) + " km", 20, m.txt, Ui.J500), 14), pr = Ui.auto(Ui.tekst(g, "Prywatnie " + Komputer.liczba(s.suma - sluzb) + " km", 20, m.sub, Ui.J400), 14);
        pr.setGravity(Gravity.END);
        r.addView(sl, Ui.lpW(0, Ui.WRAP, 1)); r.addView(pr, Ui.lpW(0, Ui.WRAP, 1));
        Ui.w(p, r, 24, 24, pw - 48, 30);
        Ui.w(p, new Pasek(g, szary(), m.akcent, s.suma > 0 ? (float) (sluzb / s.suma) : 0), 24, 74, pw - 48, 16);
        int y3 = h1 + h2 + 2 * ODS, hw = hh - y3;
        FrameLayout d = pole(px, y3, pw, hw, false);
        String[][] wi = { { "Paliwo", Komputer.liczba(s.paliwo) + " zł" }, { "Serwis i części", Komputer.liczba(s.serwis) + " zł" }, { "OC i przegląd", Komputer.liczba(s.oplaty) + " zł" }, { "Najdłuższa jazda", Komputer.liczba(s.naj) + " km" } };
        LinearLayout l = Ui.pion(g, 0);
        for (String[] a : wi) {
            LinearLayout z = Ui.poziom(g, 10);
            z.addView(Ui.auto(Ui.tekst(g, a[0], 20, m.sub, Ui.J400), 14), Ui.lpW(0, Ui.WRAP, 1)); z.addView(Ui.tekst(g, a[1], 20, m.txt, Ui.J500));
            l.addView(z, Ui.lpW(Ui.MATCH, 0, 1));
        }
        Ui.w(d, l, 24, 10, pw - 48, hw - 20);
    }

    // ================================================================== wpisywanie
    static final class Pole {
        static final int CALA = 0, ULAMEK = 1, DATA = 2;
        final String et, jedn; final int typ; final boolean mozePuste; String w; boolean swieze = true;   // swieze: pierwsza cyfra zastępuje podpowiedź
        Pole(String et, String jedn, int typ, String w, boolean mozePuste) { this.et = et; this.jedn = jedn; this.typ = typ; this.w = w; this.mozePuste = mozePuste; }
        static String data(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return String.format(java.util.Locale.ROOT, "%02d%02d%04d", k.get(Calendar.DAY_OF_MONTH), k.get(Calendar.MONTH) + 1, k.get(Calendar.YEAR)); }
        double liczba() { try { return w.isEmpty() ? 0 : Double.parseDouble(w.replace(',', '.')); } catch (Throwable e) { return 0; } }
        /** Południe wpisanego dnia; 0 = niepełna albo nieistniejąca data. */
        long czas() {
            if (w.length() != 8) return 0;
            try {
                Calendar k = Calendar.getInstance(); k.setLenient(false); k.clear();
                k.set(Integer.parseInt(w.substring(4)), Integer.parseInt(w.substring(2, 4)) - 1, Integer.parseInt(w.substring(0, 2)), 12, 0);
                int r = Integer.parseInt(w.substring(4)); long t = k.getTimeInMillis();
                return r < 2000 || r > 2060 ? 0 : t;
            } catch (Throwable e) { return 0; }
        }
        void klawisz(String z) {
            if (z.equals("<")) { if (swieze) w = ""; else if (!w.isEmpty()) w = w.substring(0, w.length() - 1); swieze = false; return; }
            if (swieze) { w = ""; swieze = false; }
            if (z.equals(",")) { if (typ == ULAMEK && !w.contains(",")) w = (w.isEmpty() ? "0" : w) + ","; return; }
            int prz = w.indexOf(',');
            if (typ == DATA ? w.length() >= 8 : typ == ULAMEK ? (prz >= 0 ? w.length() - prz > 2 : w.length() >= 5) : w.length() >= 7) return;
            w = typ != DATA && w.equals("0") ? z : w + z;
        }
        String widac() {
            if (typ == DATA) { StringBuilder b = new StringBuilder(); for (int i = 0; i < w.length(); i++) { if (i == 2 || i == 4) b.append('.'); b.append(w.charAt(i)); } return b.toString(); }
            return typ == CALA && !w.isEmpty() ? Komputer.liczba(liczba()) : w;
        }
        boolean dobre() { return w.isEmpty() ? mozePuste : typ == DATA ? czas() > 0 : liczba() > 0 || mozePuste; }
    }
    interface Zapis { String zapisz(); }   // null = zapisane, inaczej co poprawić
    static final class Formularz {
        final String tytul; final List<Pole> pola = new ArrayList<>(); int akt = 0;
        String a, b; boolean aWybrane = true, mimoTo = false; String uwaga = "";
        Zapis zapisz; Runnable usun; java.util.function.Supplier<String> razem;
        Formularz(String t) { tytul = t; }
    }

    private void otworz(Formularz f) {
        for (int i = f.pola.size() - 1; i >= 0; i--) if (f.pola.get(i).w.isEmpty()) f.akt = i;
        form = f; g.zbuduj();
    }

    /** Tankowanie: nowe (przebieg podpowiada GPS) albo poprawka wpisu z listy. */
    void tankuje(Komputer.Tank stare) { tankuje(stare, ""); }
    void tankuje(Komputer.Tank stare, String litry) {
        Formularz f = new Formularz(stare == null ? "Tankuję" : "Popraw tankowanie");
        List<Komputer.Tank> tk = Komputer.tankowania(g);
        double prz = Komputer.przebieg(g);
        f.pola.add(new Pole("Litry", "l", Pole.ULAMEK, stare == null ? litry : Komputer.litry(stare.l), false));
        f.pola.add(new Pole("Cena za litr", "zł", Pole.ULAMEK, stare == null ? (tk.isEmpty() ? "" : Komputer.ulamek(tk.get(tk.size() - 1).cena, 2)) : Komputer.ulamek(stare.cena, 2), false));
        f.pola.add(new Pole("Przebieg", stare == null && prz >= 0 ? "km, podpowiada GPS" : "km z licznika", Pole.CALA, stare == null ? (prz >= 0 ? String.valueOf(Math.round(prz)) : "") : String.valueOf(Math.round(stare.km)), false));
        f.a = "Do pełna"; f.b = "Nie do pełna"; f.aWybrane = stare == null || stare.pelno;
        f.razem = () -> Komputer.zl(Math.round(f.pola.get(0).liczba() * f.pola.get(1).liczba() * 100) / 100.0) + " zł";
        f.zapisz = () -> {
            Komputer.Tank n = new Komputer.Tank();
            n.t = stare == null ? System.currentTimeMillis() : stare.t; n.l = f.pola.get(0).liczba(); n.cena = f.pola.get(1).liczba(); n.km = f.pola.get(2).liczba(); n.pelno = f.aWybrane; n.gdzie = stare == null ? "" : stare.gdzie;
            String zle = f.mimoTo ? null : Komputer.sprawdz(g, n, stare);
            if (zle != null) { f.mimoTo = true; return zle + " Dobrze jest? Stuknij Zapisz jeszcze raz."; }
            Komputer.zapiszTank(g, n, stare);
            g.toast("Zapisane: " + Komputer.zl(n.razem()) + " zł");
            return null;
        };
        if (stare != null) f.usun = () -> Komputer.usunTank(g, stare);
        karta = 1;
        otworz(f);
    }

    private void formularz() {
        final Formularz f = form;
        int lw = Math.round(w * 0.485f), px = lw + ODS, pw = w - px, dol = 66, prz = f.a != null ? 66 : 0;
        int n = f.pola.size(), wys = Math.min(104, (hh - dol - ODS - (prz > 0 ? prz + ODS : 0) - (n - 1) * ODS) / n);
        final TextView[] tw = new TextView[n]; final FrameLayout[] ram = new FrameLayout[n];
        for (int i = 0; i < n; i++) {
            final int nr = i; Pole p = f.pola.get(i);
            FrameLayout k = pole(0, i * (wys + ODS), lw, wys, false);
            LinearLayout l = Ui.pion(g, 0);
            l.setGravity(Gravity.CENTER_VERTICAL); l.setPadding(26, 0, 20, 0);
            l.addView(Ui.auto(Ui.tekst(g, p.et, 19, m.sub, Ui.J400), 14), Ui.lp(Ui.MATCH, 25));
            tw[i] = Ui.tekst(g, "", 42, m.txt, Ui.J500); tw[i].setFontFeatureSettings("tnum,lnum");
            l.addView(tw[i], Ui.lpM(Ui.MATCH, 50, 0, 1, 0, 0)); tw[i].setGravity(Gravity.CENTER_VERTICAL);
            k.addView(l, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            ram[i] = new FrameLayout(g); k.addView(ram[i], new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            k.setOnClickListener(v -> { f.akt = nr; f.pola.get(nr).swieze = true; f.uwaga = ""; pokazPola(f, tw, ram, lw); });
        }
        int yy = n * (wys + ODS);
        if (prz > 0) {
            int s = (lw - ODS) / 2;
            przycisk(0, yy, s, prz, f.a, f.aWybrane ? R.drawable.ic_check : 0, f.aWybrane, 21, () -> { f.aWybrane = true; g.zbuduj(); });
            przycisk(s + ODS, yy, lw - s - ODS, prz, f.b, f.aWybrane ? 0 : R.drawable.ic_check, !f.aWybrane, 21, () -> { f.aWybrane = false; g.zbuduj(); });
        }
        // dół: razem albo uwaga, obok Anuluj (i Usuń przy poprawianiu)
        int gz = f.usun != null ? 264 : 140;
        tDol = Ui.tekst(g, "", 24, m.txt, Ui.J500); tDol.setGravity(Gravity.CENTER_VERTICAL);
        Ui.w(e, tDol, x + 10, y + hh - dol, lw - gz - 20, dol);
        if (f.usun != null) przycisk(lw - 264, hh - dol, 126, dol, "Usuń", 0, false, 20, () -> {
            if (!f.uwaga.startsWith("Usunąć")) { f.uwaga = "Usunąć ten wpis? Stuknij Usuń jeszcze raz."; pokazPola(f, tw, ram, lw); return; }
            f.usun.run(); form = null; g.zbuduj(); });
        przycisk(lw - 126, hh - dol, 126, dol, "Anuluj", 0, false, 20, () -> { form = null; g.zbuduj(); });

        String[] z = { "1", "2", "3", "4", "5", "6", "7", "8", "9", ",", "0", "<" };
        int hz = 94, ks = (pw - 2 * ODS) / 3, kw = (hh - hz - 4 * ODS) / 4;
        for (int i = 0; i < 12; i++) {
            final String zn = z[i];
            FrameLayout b = pole(px + (i % 3) * (ks + ODS), (i / 3) * (kw + ODS), ks, kw, true);
            if (zn.equals("<")) b.addView(Ui.ikona(g, R.drawable.ic_backspace, m.txt, 38), new FrameLayout.LayoutParams(38, 38, Gravity.CENTER));
            else { TextView t = Ui.tekst(g, zn, 38, m.txt, Ui.J500); t.setGravity(Gravity.CENTER); b.addView(t, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)); }
            b.setOnClickListener(v -> { f.pola.get(f.akt).klawisz(zn); f.uwaga = ""; f.mimoTo = false; pokazPola(f, tw, ram, lw); });
        }
        FrameLayout zb = pole(px, hh - hz, pw, hz, true);
        zb.setBackground(Ui.kafelAkcent(m));
        tZapisz = Ui.tekst(g, "", 34, m.naAkc, Ui.J500); tZapisz.setGravity(Gravity.CENTER);
        zb.addView(tZapisz, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        zb.setOnClickListener(v -> {
            int nast = nastepne(f);
            if (nast >= 0) {
                Pole p = f.pola.get(nast);
                if (nast == f.akt) f.uwaga = p.w.isEmpty() ? "Wpisz: " + p.et.toLowerCase(Glowna.PL) : p.typ == Pole.DATA ? "Taka data nie istnieje. Wpisz dzień, miesiąc i rok, np. 06.03.2027" : "Popraw: " + p.et.toLowerCase(Glowna.PL);
                f.akt = nast; p.swieze = !p.w.isEmpty(); pokazPola(f, tw, ram, lw); return;
            }
            String zle = f.zapisz.zapisz();
            if (zle != null) { f.uwaga = zle; pokazPola(f, tw, ram, lw); return; }
            if (form == f) form = null;   // zapis mógł otworzyć następny formularz
            g.zbuduj();
        });
        pokazPola(f, tw, ram, lw);
    }
    private TextView tDol, tZapisz;

    /** Pierwsze pole do uzupełnienia, najpierw aktywne; -1 = można zapisać. */
    private static int nastepne(Formularz f) {
        if (!f.pola.get(f.akt).dobre()) return f.akt;
        for (int i = 0; i < f.pola.size(); i++) if (!f.pola.get(i).dobre()) return i;
        return -1;
    }
    private void pokazPola(Formularz f, TextView[] tw, FrameLayout[] ram, int lw) {
        for (int i = 0; i < tw.length; i++) {
            Pole p = f.pola.get(i); boolean akt = i == f.akt; String s = p.widac();
            if (s.isEmpty()) { tw[i].setTextColor(m.dim); Ui.dopasuj(tw[i], p.typ == Pole.DATA ? "dd.mm.rrrr" : zJedn("0", p.jedn), lw - 46, 42, 22, 1); }
            else { tw[i].setTextColor(akt && p.swieze ? m.akcent : m.txt); Ui.dopasuj(tw[i], zJedn(s, p.jedn), lw - 46, 42, 22, 1); }
            ram[i].setBackground(akt ? Ui.pelne(0, m.styl.equals(StartNowy.NASTROJ) ? 30 : 24, m.akcent, 3) : null);
        }
        int sz = ((ViewGroup.LayoutParams) tDol.getLayoutParams()).width;
        if (!f.uwaga.isEmpty()) { tDol.setTextColor(alarm(m.ciemny, 1, 0)); Ui.dopasuj(tDol, f.uwaga, sz, 17, 12, 3); }
        else { tDol.setTextColor(m.txt); Ui.dopasuj(tDol, f.razem == null ? "" : podpis("Razem  ", f.razem.get()), sz, 28, 16, 1); }
        int inne = -1; for (int i = 0; i < f.pola.size() && inne < 0; i++) if (i != f.akt && !f.pola.get(i).dobre()) inne = i;
        tZapisz.setText(inne >= 0 ? "Dalej" : "Zapisz");
    }

    // ================================================================== pasek „Tankujesz?”
    /** Na dole każdego ekranu, zamiast doku, dopóki auto stoi przy stacji. null = nie ma czego pokazać. */
    static View pasek(Glowna g) {
        Komputer.Stacja s = Komputer.naStacji();
        if (s == null || form != null) return null;
        Motyw m = g.m;
        LinearLayout p = Ui.poziom(g, 22);
        p.setPadding(30, 0, 18, 0);
        FrameLayout tlo = new FrameLayout(g);
        tlo.setBackgroundColor(0xFF000000 | m.bg);   // karty w „Nastroju” i „Szybie” są półprzezroczyste – dok nie może przebijać
        p.setBackground(Ui.karta(m));
        p.addView(Ui.ikona(g, R.drawable.ic_paliwo, m.akcent, 56), Ui.lp(56, 56));
        LinearLayout t = Ui.pion(g, 4);
        t.addView(Ui.tekst(g, s.poPrzerwie ? "Tankowałeś?" : "Tankujesz?", 32, m.txt, Ui.J500));
        t.addView(Ui.auto(Ui.tekst(g, Komputer.nazwa(s), 21, m.sub, Ui.J400), 15), Ui.lp(Ui.MATCH, Ui.WRAP));
        p.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        TextView b = Ui.tekst(g, s.poPrzerwie ? "Zapisz" : "Tankuję", 29, m.naAkc, Ui.J500);
        b.setGravity(Gravity.CENTER); b.setBackground(Ui.kafelAkcent(m));
        b.setOnClickListener(v -> g.tankuje());
        p.addView(b, Ui.lp(250, 96));
        FrameLayout x = new FrameLayout(g); x.setBackground(Ui.kafel(m)); x.setContentDescription("Zamknij");
        x.addView(Ui.ikona(g, R.drawable.ic_x, m.txt, 32), new FrameLayout.LayoutParams(32, 32, Gravity.CENTER));
        x.setOnClickListener(v -> Komputer.zalatwione(g, true));
        p.addView(x, Ui.lp(96, 96));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.MATCH, 128); lp.setMargins(16, 8, 16, 8);
        tlo.addView(p, lp);
        tlo.setClickable(true);
        return tlo;
    }

    // ================================================================== rysunki
    /** Łuk prędkości 0–220 km/h. */
    static final class Luk extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF r = new RectF(); private final int tlo, kolor; private float v = 0;
        Luk(android.content.Context c, int tlo, int kolor) { super(c); this.tlo = tlo; this.kolor = kolor; p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(15); }
        void ustaw(float x) { x = Math.max(0, Math.min(220, x)); if (x != v) { v = x; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            r.set(10, 10, getWidth() - 10, getHeight() - 10);
            p.setColor(tlo); c.drawArc(r, 140, 260, false, p);
            if (v >= 1) { p.setColor(kolor); c.drawArc(r, 140, 260 * v / 220, false, p); }
        }
    }
    static final class Pasek extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final int tlo, kolor; private final float ile;
        Pasek(android.content.Context c, int tlo, int kolor, float ile) { super(c); this.tlo = tlo; this.kolor = kolor; this.ile = Math.max(0, Math.min(1, ile)); }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth();
            p.setColor(tlo); c.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
            if (ile > 0) { p.setColor(kolor); c.drawRoundRect(0, 0, Math.max(h, w * ile), h, h / 2, h / 2, p); }
        }
    }
    static final class Linia extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final double[] d; private final int kolor;
        Linia(android.content.Context c, int kolor, double[] d) { super(c); this.kolor = kolor; this.d = d; }
        @Override protected void onDraw(Canvas c) {
            double mn = Double.MAX_VALUE, mx = 0; for (double x : d) { mn = Math.min(mn, x); mx = Math.max(mx, x); }
            double z = Math.max(0.2, mx - mn), sr = (mx + mn) / 2; Path s = new Path();
            float[] xs = new float[d.length], ys = new float[d.length];
            for (int i = 0; i < d.length; i++) { xs[i] = 10 + (getWidth() - 20f) * i / (d.length - 1); ys[i] = (float) (getHeight() / 2f - (d[i] - sr) / z * (getHeight() - 22)); if (i == 0) s.moveTo(xs[i], ys[i]); else s.lineTo(xs[i], ys[i]); }
            p.setColor(kolor); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setStrokeJoin(Paint.Join.ROUND); c.drawPath(s, p);
            p.setStyle(Paint.Style.FILL); for (int i = 0; i < d.length; i++) c.drawCircle(xs[i], ys[i], 7, p);
        }
    }
    static final class Slupki extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final Motyw m; private final Komputer.Stat s;
        Slupki(android.content.Context c, Motyw m, Komputer.Stat s) { super(c); this.m = m; this.s = s; }
        @Override protected void onDraw(Canvas c) {
            int n = s.km.length; double mx = 1; for (double k : s.km) mx = Math.max(mx, k);
            float pole = getWidth() / (float) n, sz = Math.min(38, pole * 0.62f), hS = getHeight() - 32;
            p.setTextSize(16); p.setTypeface(Ui.J400); p.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < n; i++) {
                float cx = pole * (i + 0.5f), h = (float) (s.km[i] / mx * hS);
                p.setColor(i == s.teraz ? m.akcent : (m.akcent & 0xFFFFFF) | 0x8C000000);
                if (s.km[i] > 0) { h = Math.max(h, 4); float r = Math.min(sz / 4, h / 2); c.drawRoundRect(cx - sz / 2, hS - h, cx + sz / 2, hS, r, r, p); }
                p.setColor(m.sub); if (!s.et[i].isEmpty()) c.drawText(s.et[i], cx, getHeight() - 6, p);
            }
        }
    }
}
