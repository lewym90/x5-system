package pl.lewym90.x5;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Ekran „W pobliżu” (od 1.15): po lewej 23 kategorie miejsc, po prawej najbliższe (albo po drodze, gdy jest trasa) z kierunkiem
 * względem auta, odległością i „Prowadź”. Szukanie działa bez internetu, z plików w radiu (Punkty).
 */
final class WPoblizu {
    private final Glowna g;
    private final Motyw m;
    private FrameLayout karta;
    private LinearLayout lista;
    private String kat;
    private boolean poDrodze;
    private final Punkty.Filtr filtr = new Punkty.Filtr();
    private int pytanie = 0;
    private double szLat = Double.NaN, szLon;
    private final List<Object[]> wiersze = new ArrayList<>();   // {punkt, strzałka, pole odległości}
    private int szer;

    WPoblizu(Glowna g) {
        this.g = g; this.m = g.m;
        kat = Motyw.prefs(g).getString("pkt_kat", "paliwo");
        if (Slowa.kategoria(g, kat) == null) kat = "paliwo";
        poDrodze = MapaView.maTrase();
    }

    void buduj(FrameLayout e, int x, int y, int w, int hh) {
        int lw = 384;
        ScrollView sv = new ScrollView(g);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout l = Ui.pion(g, 10);
        l.setPadding(0, 0, 0, 12);
        String grupa = "";
        LinearLayout rzad = null;
        View wybrany = null;
        for (Slowa.Kat k : Slowa.kategorie(g)) {
            if (!k.grupa.equals(grupa)) {
                grupa = k.grupa;
                TextView t = Ui.tekst(g, grupa, 18, m.sub, Ui.J500);
                l.addView(t, Ui.lpM(Ui.WRAP, Ui.WRAP, 4, rzad == null ? 2 : 10, 0, 0));
                rzad = null;
            }
            if (rzad == null || rzad.getChildCount() == 2) { rzad = Ui.poziom(g, 10); l.addView(rzad, Ui.lp(Ui.MATCH, 64)); }
            boolean akt = k.id.equals(kat);
            LinearLayout b = Ui.poziom(g, 12);
            b.setPadding(18, 0, 12, 0);
            b.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 18, m.akcent, 2) : Ui.kafel(m));
            View kr = new View(g);
            kr.setBackground(StartNowy.owal(k.kolor, m.ciemny ? 0x59FFFFFF : 0, m.ciemny ? 1 : 0));
            b.addView(kr, Ui.lp(16, 16));
            b.addView(Ui.auto(Ui.tekst(g, k.krotko, 20, m.txt, akt ? Ui.J500 : Ui.J400), 14), Ui.lpW(0, Ui.WRAP, 1));
            b.setOnClickListener(v -> { kat = k.id; filtr.calodobowe = filtr.lpg = filtr.darmowy = false; Motyw.prefs(g).edit().putString("pkt_kat", kat).apply(); przewin = sv.getScrollY(); g.zbuduj(); });
            if (akt) wybrany = rzad;
            rzad.addView(b, Ui.lpW(0, Ui.MATCH, 1));
        }
        // nieparzysta liczba kafelków w grupie: puste miejsce, żeby ostatni nie rozciągnął się na całą szerokość
        for (int i = 0; i < l.getChildCount(); i++) if (l.getChildAt(i) instanceof LinearLayout && ((LinearLayout) l.getChildAt(i)).getChildCount() == 1) ((LinearLayout) l.getChildAt(i)).addView(new View(g), Ui.lpW(0, 1, 1));
        sv.addView(l);
        Ui.w(e, sv, x, y, lw, hh);
        final View wyb = wybrany;
        sv.post(() -> { if (przewin >= 0) sv.scrollTo(0, przewin); else if (wyb != null && wyb.getBottom() > sv.getHeight()) sv.scrollTo(0, wyb.getTop() - 40); przewin = -1; });

        szer = w - lw - 20;
        karta = Ui.w(e, new FrameLayout(g), x + lw + 20, y, szer, hh);
        karta.setBackground(Ui.karta(m));
        naglowek();
        ScrollView sl = new ScrollView(g);
        sl.setVerticalScrollBarEnabled(false);
        lista = Ui.pion(g, 0);
        sl.addView(lista);
        Ui.w(karta, sl, 26, 74, szer - 52, hh - 74 - 8);
        szukaj();
    }
    /** Miejsce przewinięcia listy kategorii – po stuknięciu kategorii ekran buduje się od nowa. */
    private static int przewin = -1;

    /** Tytuł i przełączniki: w okolicy / po drodze, całą dobę, LPG, darmowe. */
    private void naglowek() {
        Slowa.Kat k = Slowa.kategoria(g, kat);
        LinearLayout r = Ui.poziom(g, 10);
        r.addView(Ui.auto(Ui.tekst(g, k == null ? "" : k.tytul, 26, m.txt, Ui.J500), 17), Ui.lpW(0, Ui.WRAP, 1));
        if (MapaView.maTrase()) r.addView(przelacznik("Po drodze", poDrodze, () -> poDrodze = !poDrodze), Ui.lp(Ui.WRAP, 48));
        if ("paliwo apteka market fastfood myjnia warsztat gumy bankomat".contains(kat)) r.addView(przelacznik("Całą dobę", filtr.calodobowe, () -> filtr.calodobowe = !filtr.calodobowe), Ui.lp(Ui.WRAP, 48));
        if (kat.equals("paliwo")) r.addView(przelacznik("LPG", filtr.lpg, () -> filtr.lpg = !filtr.lpg), Ui.lp(Ui.WRAP, 48));
        if (kat.equals("parking") || kat.equals("wc")) r.addView(przelacznik("Darmowe", filtr.darmowy, () -> filtr.darmowy = !filtr.darmowy), Ui.lp(Ui.WRAP, 48));
        View st = karta.findViewWithTag("pobliz-nag");
        if (st != null) karta.removeView(st);
        r.setTag("pobliz-nag");
        Ui.w(karta, r, 26, 14, szer - 46, 52);
    }

    private TextView przelacznik(String t, boolean akt, Runnable co) {
        TextView c = Ui.tekst(g, (akt ? "✓ " : "") + t, 18, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
        c.setGravity(Gravity.CENTER);
        c.setPadding(18, 0, 18, 0);
        c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 24, m.akcent, 2) : Ui.pelne(0, 24, m.ciemny ? 0x33FFFFFF : 0x2E000000, 1));
        c.setOnClickListener(v -> { co.run(); naglowek(); szukaj(); });
        return c;
    }

    // ================================================================== szukanie
    void szukaj() {
        if (lista == null) return;
        if (!Punkty.jest(g, kat)) { brakDanych(); return; }
        final double la = g.lat, lo = g.lon;
        if (Double.isNaN(la)) { komunikat("Czekam na GPS", "Gdy radio złapie pozycję, pokażę najbliższe miejsca.", null, null); return; }
        final int nr = ++pytanie;
        final String k = kat;
        final double[] trasa = poDrodze ? MapaView.trasaLonLat() : null;
        final Punkty.Filtr f = new Punkty.Filtr();
        f.calodobowe = filtr.calodobowe; f.lpg = filtr.lpg; f.darmowy = filtr.darmowy;
        final android.content.Context c = g.getApplicationContext();
        if (lista.getChildCount() == 0) komunikat("Szukam…", "", null, null);
        szLat = la; szLon = lo;
        Runnable r = () -> {
            Punkty.Zbior z = Punkty.zbior(c, k);
            List<Punkty.Punkt> l = z == null ? null : trasa != null ? Punkty.naTrasie(z, trasa, la, lo, 20, f) : Punkty.najblizsze(z, la, lo, 40000, 20, f);
            g.h.post(() -> { if (nr == pytanie && lista != null && lista.isAttachedToWindow()) pokaz(l, trasa != null); });
        };
        new Thread(r, "x5-pobliz").start();
    }

    /** Zamiast listy: krótki opis i ewentualnie przycisk. */
    private void komunikat(String tytul, String opis, String guzik, Runnable co) {
        lista.removeAllViews(); wiersze.clear();
        LinearLayout p = Ui.pion(g, 14);
        p.setPadding(0, 40, 0, 0);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = Ui.tekst(g, tytul, 26, m.txt, Ui.J500);
        t.setGravity(Gravity.CENTER);
        p.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView o = Ui.tekst(g, "", 20, m.sub, Ui.J400);
        o.setGravity(Gravity.CENTER);
        Ui.dopasuj(o, opis, szer - 120, 20, 16, 3);
        p.addView(o, Ui.lp(szer - 120, Ui.WRAP));
        if (guzik != null) {
            TextView b = Ui.tekst(g, guzik, 22, m.naAkc, Ui.J500);
            b.setGravity(Gravity.CENTER); b.setPadding(40, 0, 40, 0);
            b.setBackground(Ui.kafelAkcent(m));
            b.setOnClickListener(v -> co.run());
            p.addView(b, Ui.lpM(Ui.WRAP, 66, 0, 12, 0, 0));
        }
        lista.addView(p, Ui.lp(Ui.MATCH, Ui.WRAP));
    }

    private void brakDanych() {
        if (Punkty.pobiera) {
            komunikat("Pobieram miejsca z całej Polski", "Gotowe " + Punkty.postep + " z " + Slowa.kategorie(g).size() + ". Potem działają bez internetu.", null, null);
            g.h.postDelayed(() -> { if (lista != null && lista.isAttachedToWindow()) szukaj(); }, 1000);
            return;
        }
        komunikat("Miejsca nie są jeszcze w radiu", (Punkty.blad == null ? "Pobierz je raz, najlepiej przez Wi-Fi albo hotspot z iPhone'a (ok. 9 MB). Potem działają bez internetu."
                : "Ostatnio się nie udało: " + Punkty.blad + ". Sprawdź internet i spróbuj jeszcze raz."), "Pobierz", () -> { Punkty.pobierzWTle(g, true, null); szukaj(); });
    }

    void pokaz(List<Punkty.Punkt> l, boolean trasa) {
        if (l == null || l.isEmpty()) {
            boolean f = filtr.calodobowe || filtr.lpg || filtr.darmowy;
            komunikat(trasa ? "Przy trasie nic takiego nie ma" : "W promieniu 40 km nic takiego nie ma", f ? "Wyłącz filtr u góry, żeby zobaczyć wszystkie." : trasa ? "Wyłącz „Po drodze”, żeby zobaczyć najbliższe." : "", null, null);
            return;
        }
        lista.removeAllViews(); wiersze.clear();
        Slowa.Kat k = Slowa.kategoria(g, kat);
        Calendar teraz = Calendar.getInstance();
        boolean postoj = g.nawi.prowadzi && g.nawiWlasna();
        for (Punkty.Punkt p : l) {
            LinearLayout r = Ui.poziom(g, 18);
            Kierunek st = new Kierunek(g, k.kolor);
            r.addView(st, Ui.lp(54, 54));
            LinearLayout t = Ui.pion(g, 5);
            String naz = p.nazwa.isEmpty() ? Character.toUpperCase(k.jeden.charAt(0)) + k.jeden.substring(1) : p.nazwa;
            t.addView(Ui.auto(Ui.tekst(g, naz, 22, m.txt, Ui.J500), 17), Ui.lp(Ui.MATCH, Ui.WRAP));
            String op = Punkty.opis(p, teraz);
            if (!op.isEmpty()) t.addView(Ui.auto(Ui.tekst(g, op, 17, m.sub, Ui.J400), 14), Ui.lp(Ui.MATCH, Ui.WRAP));
            r.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            TextView od = Ui.tekst(g, "", 22, m.txt, Ui.J500);
            od.setGravity(Gravity.END);
            od.setFontFeatureSettings("tnum,lnum");
            r.addView(od, Ui.lp(104, Ui.WRAP));
            TextView b = Ui.auto(Ui.tekst(g, postoj ? "Zajedź" : "Prowadź", 19, m.naAkc, Ui.J500), 14);
            b.setGravity(Gravity.CENTER); b.setPadding(8, 0, 8, 0);
            b.setBackground(Ui.kafelAkcent(m));
            Runnable jedz = () -> g.prowadzDoPunktu(p.lat, p.lon, naz, p.adres.isEmpty() ? k.jeden : k.jeden + ", " + p.adres);
            b.setOnClickListener(v -> jedz.run());
            r.setOnClickListener(v -> jedz.run());
            r.addView(b, Ui.lp(126, 56));
            lista.addView(r, Ui.lp(Ui.MATCH, 84));
            lista.addView(Ui.kreska(g, m.ramka), Ui.lp(Ui.MATCH, 1));
            wiersze.add(new Object[] { p, st, od, trasa });
        }
        TextView z = Ui.tekst(g, (trasa ? "Odległość wzdłuż trasy" : "Odległość w linii prostej") + ". Dane: © OpenStreetMap", 15, m.dim, Ui.J400);
        lista.addView(z, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 12, 0, 14));
        odswiez();
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(lista);
    }

    /** Nowa pozycja GPS: strzałki i odległości na bieżąco, a co 300 m szukanie od nowa. */
    void odswiez() {
        if (Double.isNaN(g.lat)) return;
        if (lista != null && Double.isNaN(szLat)) { szukaj(); return; }
        for (Object[] w : wiersze) {
            Punkty.Punkt p = (Punkty.Punkt) w[0];
            ((Kierunek) w[1]).kat(Zagrozenia.namiar(g.lat, g.lon, p.lat, p.lon) - g.kurs);
            double m = (Boolean) w[3] ? Math.max(0, p.m - Zagrozenia.odl(szLat, szLon, g.lat, g.lon)) : Zagrozenia.odl(g.lat, g.lon, p.lat, p.lon);
            ((TextView) w[2]).setText(Punkty.metry(m));
        }
        if (Zagrozenia.odl(szLat, szLon, g.lat, g.lon) > 300) szukaj();
    }

    /** Kółko w kolorze kategorii ze strzałką: gdzie jest to miejsce, patrząc zza kierownicy (góra = przed autem). */
    static final class Kierunek extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path s = new Path();
        private final int kolor;
        private float kat = 0;
        Kierunek(android.content.Context c, int kolor) { super(c); this.kolor = kolor; s.moveTo(0, -14); s.lineTo(10, 11); s.lineTo(0, 5); s.lineTo(-10, 11); s.close(); }
        void kat(float k) { if (Math.abs(k - kat) > 2) { kat = k; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f;
            c.translate(getWidth() / 2f, getHeight() / 2f);
            p.setColor(kolor); c.drawCircle(0, 0, r - 1, p);
            c.rotate(kat); p.setColor(0xFFFFFFFF); c.drawPath(s, p);
        }
    }
}
