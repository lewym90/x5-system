package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Karta Kalendarza (od 1.7): otwiera ją kafelek „Kalendarz” w doku albo stuknięcie wpisu na Starcie.
 * Po lewej najbliższy wpis (duża godzina, odliczanie, „Prowadź”), po prawej to, co potem, dzień po dniu.
 * Wygląd idzie za wybranym wyglądem Startu (Obecny, Mapa w tle, Zegary X5, Nastrój, Szyba, Ceramika) i za motywem.
 * Dok pod kartą zostaje – „Kalendarz” w doku, ✕ albo stuknięcie obok karty ją zamyka.
 */
final class KartaKalendarza {
    static final Locale PL = new Locale("pl", "PL");
    private static final int MATCH = Ui.MATCH, WRAP = Ui.WRAP;

    final Glowna g;
    final Motyw m;
    final String styl;
    final boolean jasny;
    final int akcent;

    // miejsce: karta (x, y, w, h); zasłona od góry ekranu do „dol” (dok zostaje odkryty)
    int x, y, w, h, dol;
    int zaslona;
    // barwy: TXT tekst, SUB drugi plan, DIM trzeci plan, AKC ikony i akcenty, KIEDY odliczanie, DZIEN nagłówki dni, LINIA kreski
    int TXT, SUB, DIM, AKC, KIEDY, DZIEN, LINIA;
    Typeface fR, fM, fGodz;
    float godzPx;
    int szerBohatera = 440;
    boolean tloBohatera = true;

    // barwy z wyglądów (do przycisków)
    private int LOD, LIN, CIEN, PIG, PIG_RAMKA, CIEMNY, KLAW1, KLAW2, KLAW3, KLAW_RAMKA, KLAW_TXT;

    private FrameLayout warstwa;
    private LinearLayout tresc;

    KartaKalendarza(Glowna g, String styl) {
        this.g = g; this.m = g.m; this.styl = styl;
        jasny = !m.ciemny;
        akcent = m.akcent;
        switch (styl) {
            case StartNowy.MAPA:
                x = 28; y = 24; w = 1224; h = 568; dol = 604;
                zaslona = jasny ? 0x8CE9ECEF : 0x99060910;
                TXT = jasny ? 0xFF1A1D23 : 0xFFEEF1F5; SUB = jasny ? 0xFF5B6472 : 0xFFA3ACB9; DIM = jasny ? 0xFF7D8694 : 0xFF77808C;
                AKC = KIEDY = akcent; DZIEN = SUB; LINIA = jasny ? 0x14000000 : 0x14FFFFFF;
                fR = Ui.J400; fM = Ui.J500; fGodz = Ui.J300; godzPx = 96;
                break;
            case StartNowy.ZEGARY:
                x = 24; y = 22; w = 1232; h = 574; dol = 606;
                zaslona = jasny ? 0xA6D5D8DD : 0xD9000000;
                TXT = jasny ? 0xFF16181C : 0xFFF2F3F5; SUB = jasny ? 0xFF5E636B : 0xFF9A9EA6; DIM = jasny ? 0xFF878C94 : 0xFF6E7279;
                AKC = StartZegary.led(jasny); KIEDY = DZIEN = jasny ? AKC : 0xFFFF8A5C; LINIA = jasny ? 0x1F000000 : 0x1AFFFFFF;
                KLAW1 = jasny ? 0xFFFFFFFF : 0xFF2B2D31; KLAW2 = jasny ? 0xFFE9EBEE : 0xFF17181B; KLAW3 = jasny ? 0xFFD7DADF : 0xFF101113;
                KLAW_RAMKA = jasny ? 0x33000000 : 0x1FFFFFFF; KLAW_TXT = jasny ? 0xFF2A2D31 : 0xFFD9DBDF;
                fR = Ui.font(g, "barlow400"); fM = Ui.font(g, "barlow500"); fGodz = Ui.font(g, "barlow300"); godzPx = 0;
                szerBohatera = 460; tloBohatera = false;
                break;
            case StartNowy.NASTROJ:
                x = 44; y = 30; w = 1192; h = 578; dol = 618;
                zaslona = jasny ? 0x66FFFFFF : 0x8C05040C;
                TXT = jasny ? 0xFF15121E : 0xFFFFFFFF; SUB = jasny ? 0xB315121E : 0xB3FFFFFF; DIM = jasny ? 0x8015121E : 0x80FFFFFF;
                AKC = KIEDY = TXT; DZIEN = SUB; LINIA = jasny ? 0x1A15121E : 0x1FFFFFFF;
                CIEMNY = jasny ? 0xFFFFFFFF : 0xFF1A1430;
                PIG = jasny ? 0xD9FFFFFF : 0x2EFFFFFF; PIG_RAMKA = jasny ? 0x1A000000 : 0x33FFFFFF;
                fR = Ui.J400; fM = Ui.J500; fGodz = Ui.ZEGAR; godzPx = 108;
                break;
            case StartNowy.SZYBA:
                x = 40; y = 26; w = 1200; h = 584; dol = 624;
                zaslona = jasny ? 0x73E4EAF1 : 0xB303050B;
                LOD = jasny ? 0xFF0B2545 : 0xFFD6F4FF; LIN = jasny ? 0x0B2545 : 0xD6F4FF; CIEN = jasny ? 0xB3FFFFFF : 0x738FE6FF;
                TXT = LOD; SUB = jasny ? 0xB30B2545 : 0xA8D6F4FF; DIM = jasny ? 0x800B2545 : 0x73D6F4FF;
                AKC = DZIEN = jasny ? 0xFF1F6FD1 : 0xFF8FE6FF; KIEDY = jasny ? 0xFFC2651A : 0xFFFFB14A; LINIA = (jasny ? 0x24000000 : 0x24000000) | LIN;
                fR = Ui.font(g, "enc400"); fM = Ui.font(g, "enc600"); fGodz = Ui.font(g, "enc200"); godzPx = 92;
                tloBohatera = false;
                break;
            case StartNowy.CERAMIKA:
                x = 16; y = 18; w = 1248; h = 548; dol = 584;
                zaslona = jasny ? 0x8CEEEAE6 : 0xA61B1917;
                TXT = m.txt; SUB = m.sub; DIM = m.dim; AKC = KIEDY = m.akcent; DZIEN = m.sub; LINIA = m.ramka;
                fR = Ui.J400; fM = Ui.J500; fGodz = Ui.J300; godzPx = 92;
                break;
            default:   // Obecny
                x = 20; y = 20; w = 1240; h = 572; dol = 600;
                zaslona = m.ciemny ? 0xC7000000 : 0x8CD9DDE3;
                TXT = m.txt; SUB = m.sub; DIM = m.dim; AKC = KIEDY = m.akcent; DZIEN = m.sub; LINIA = m.ciemny ? 0x17FFFFFF : 0x14000000;
                fR = Ui.J400; fM = Ui.J500; fGodz = Ui.ZEGAR; godzPx = 100;
        }
    }

    boolean otwarta() { return warstwa != null; }

    void pokaz() {
        FrameLayout e = g.ekran;
        warstwa = new FrameLayout(g);
        warstwa.setTranslationZ(200);   // nad wszystkim na Starcie (ramka mapy w „Zegarach” ma własne uniesienie)
        View zas = new View(g);
        zas.setBackgroundColor(zaslona);
        zas.setOnClickListener(v -> zamknij());
        warstwa.addView(zas, new FrameLayout.LayoutParams(MATCH, MATCH));
        FrameLayout karta = new FrameLayout(g);
        karta.setBackground(tloKarty());
        karta.setClickable(true);   // stuknięcie w kartę jej nie zamyka
        if (jasny && !styl.equals(StartNowy.ZEGARY) && !styl.equals(StartNowy.CERAMIKA)) karta.setElevation(18);   // Ceramika rysuje własny cień
        if (styl.equals(StartNowy.ZEGARY)) karta.setElevation(18);
        tresc = Ui.pion(g, 0);
        int px = styl.equals(StartNowy.ZEGARY) ? 34 : 32;
        tresc.setPadding(px, 22, px, 28);
        karta.addView(tresc, new FrameLayout.LayoutParams(MATCH, MATCH));
        Ui.w(warstwa, karta, x, y, w, h);
        Ui.w(e, warstwa, 0, 0, StartNowy.W, dol);
        buduj();
        if (styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(warstwa);
        // wejście: krótko, w odpowiedzi na stuknięcie
        zas.setAlpha(0f); zas.animate().alpha(1f).setDuration(180).start();
        karta.setAlpha(0f); karta.setTranslationY(16); karta.animate().alpha(1f).translationY(0).setDuration(200).start();
    }

    void zamknij() {
        if (warstwa == null) return;
        final View w0 = warstwa;
        warstwa = null; tresc = null;
        w0.animate().alpha(0f).setDuration(140).withEndAction(() -> { ViewGroup p = (ViewGroup) w0.getParent(); if (p != null) p.removeView(w0); }).start();
        g.kartaZamknieta(this);
    }

    void odswiez() { if (tresc != null) { buduj(); if (styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(warstwa); } }

    // ================================================================== treść
    private void buduj() {
        tresc.removeAllViews();
        tresc.addView(naglowek(), Ui.lp(MATCH, 64));
        FrameLayout cialo = new FrameLayout(g);
        LinearLayout.LayoutParams lc = Ui.lpW(MATCH, 0, 1); lc.topMargin = 18;
        tresc.addView(cialo, lc);

        if (g.adresKalendarza().isEmpty()) {
            stan(cialo, R.drawable.ic_calendar, "Kalendarz nie jest połączony",
                    "Połączysz go w Ustawieniach → Kalendarz: zeskanujesz kod iPhone'em i wkleisz adres kalendarza.",
                    "Połącz kalendarz", R.drawable.ic_qr, () -> { zamknij(); g.sekcja = "kalendarz"; g.pokaz("ustawienia"); });
            return;
        }
        List<Dane.Wpis> n = g.nadchodzace();
        if (n == null) {
            if (g.bladKalendarza != null)
                stan(cialo, R.drawable.ic_warn, "Nie udało się pobrać kalendarza",
                        "Radio potrzebuje internetu z hotspotu iPhone'a. Odpowiedź: " + g.bladKalendarza + ".",
                        "Spróbuj ponownie", R.drawable.ic_calendar, g::pobierzKalendarzTeraz);
            else stan(cialo, R.drawable.ic_calendar, "Pobieram kalendarz…", "Plan pojawi się za chwilę.", null, 0, null);
            return;
        }
        if (n.isEmpty()) {
            stan(cialo, R.drawable.ic_check, "Wolne", "W kalendarzu nic nie ma na najbliższe 5 tygodni.", null, 0, null);
            return;
        }
        LinearLayout dwa = Ui.poziom(g, 0);
        dwa.setClipChildren(false); cialo.setClipChildren(false); tresc.setClipChildren(false); tresc.setClipToPadding(false);   // poświata godziny w „Szybie” wychodzi poza kolumnę
        // najbliższy wpis: przy długim tytule i adresie po kolei mniejsze litery, mniejsza godzina – „Prowadź” zawsze w całości
        int wysBoh = h - 22 - 28 - 64 - 18 - 2;
        View boh = null;
        for (int poz = 0; poz < 4; poz++) { boh = bohater(n.get(0), poz); if (Ui.miesci(boh, szerBohatera, wysBoh)) break; }
        dwa.addView(boh, Ui.lp(szerBohatera, MATCH));
        if (!tloBohatera) dwa.addView(Ui.kreska(g, LINIA), Ui.lpM(1, MATCH, 30, 6, 0, 6));
        LinearLayout.LayoutParams ll = Ui.lpW(0, MATCH, 1); ll.leftMargin = tloBohatera ? 34 : 30;
        dwa.addView(n.size() > 1 ? lista(n) : potemWolne(), ll);
        cialo.addView(dwa, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private View naglowek() {
        LinearLayout r = Ui.poziom(g, 14);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.ikona(g, R.drawable.ic_calendar, AKC, 30));
        r.addView(Ui.tekst(g, "Kalendarz", 30, TXT, fM));
        TextView d = Ui.tekst(g, new SimpleDateFormat("EEEE, d MMMM", PL).format(new Date()), 20, SUB, fR);
        r.addView(d, Ui.lpM(WRAP, WRAP, 6, 4, 0, 0));
        r.addView(new View(g), Ui.lpW(0, 1, 1));
        if (g.bladKalendarza != null && g.wpisy != null) r.addView(Ui.tekst(g, "nie mogę odświeżyć planu", 17, DIM, fR), Ui.lpM(WRAP, WRAP, 0, 0, 10, 0));
        View z = guzik(R.drawable.ic_x, false);
        z.setOnClickListener(v -> zamknij());
        r.addView(z, Ui.lp(60, 60));
        return r;
    }

    /** Najbliższy wpis: dzień, duża godzina, odliczanie, tytuł, miejsce i „Prowadź”. */
    private View bohater(Dane.Wpis a, int poz) {
        long t = System.currentTimeMillis();
        boolean trwa = !a.calyDzien && a.startMs <= t;
        String godz = a.calyDzien ? (a.zadanie ? "Zadanie" : "Cały dzień") : trwa ? "Teraz" : a.start;
        String odl = a.calyDzien ? "" : trwa ? "trwa do " + a.koniec : Glowna.odliczanie(a, t);
        LinearLayout p = Ui.pion(g, 0);
        if (tloBohatera) { p.setBackground(tloBohatera()); p.setPadding(28, 24, 28, 26); }
        else p.setPadding(0, 4, 0, 2);

        if (styl.equals(StartNowy.ZEGARY)) {
            p.setGravity(Gravity.CENTER_HORIZONTAL);
            TarczaCzasu tc = new TarczaCzasu(g, jasny, fGodz, fM);
            tc.dzien = etykietaDnia(a.data); tc.godz = godz; tc.odl = odl;
            if (!a.calyDzien) { tc.od = trwa ? t : t; tc.doo = trwa ? a.koniecMs : a.startMs; }
            int tr = poz >= 2 ? 196 : 246;
            p.addView(tc, Ui.lp(tr, tr));
            TextView ty = wiele("", 28, TXT, fM, 2);
            Ui.dopasuj(ty, a.tytul, szerBohatera - (tloBohatera ? 56 : 0), poz == 0 ? 28 : 24, poz == 0 ? 28 : 20, poz >= 3 ? 1 : 2);
            ty.setGravity(Gravity.CENTER);
            p.addView(ty, Ui.lpM(MATCH, WRAP, 0, poz >= 2 ? 10 : 16, 0, 0));
            if (!a.miejsce.isEmpty()) {
                TextView mj = wiele(a.miejsce, 19, SUB, fR, 1);
                mj.setGravity(Gravity.CENTER);
                p.addView(mj, Ui.lpM(MATCH, WRAP, 0, 6, 0, 0));
            }
        } else {
            p.addView(Ui.tekst(g, etykietaDnia(a.data), 21, SUB, fM));
            boolean slowo = !Character.isDigit(godz.charAt(0));
            float gp = poz >= 2 ? godzPx * 0.72f : godzPx;
            TextView gz = Ui.tekst(g, godz, slowo ? Math.round(gp * 0.6f) : gp, TXT, fGodz);
            gz.setFontFeatureSettings("lnum");
            gz.setEllipsize(null);
            int mx = -3, my = slowo ? 10 : 4;
            if (styl.equals(StartNowy.SZYBA)) {   // poświata jak na Starcie „Szyby”; margines, żeby nie ucinało jej do prostokąta
                gz.setShadowLayer(26, 0, 0, CIEN);
                gz.setPadding(30, 22, 30, 22); mx -= 30; my -= 22;
                p.setClipChildren(false); p.setClipToPadding(false);
            }
            p.addView(gz, Ui.lpM(WRAP, WRAP, mx, my, 0, styl.equals(StartNowy.SZYBA) ? -22 : 0));
            if (!odl.isEmpty()) p.addView(Ui.tekst(g, odl, 22, KIEDY, fM), Ui.lpM(WRAP, WRAP, 0, 6, 0, 0));
            TextView ty = wiele("", 29, TXT, fM, 2);
            Ui.dopasuj(ty, a.tytul, szerBohatera - (tloBohatera ? 56 : 0), poz == 0 ? 29 : 24, poz == 0 ? 29 : 20, poz >= 3 ? 1 : 2);
            p.addView(ty, Ui.lpM(MATCH, WRAP, 0, poz >= 1 ? 12 : 20, 0, 0));
            if (!a.miejsce.isEmpty()) {
                LinearLayout mj = Ui.poziom(g, 8);
                mj.setGravity(Gravity.TOP);
                mj.addView(Ui.ikona(g, R.drawable.ic_pin, SUB, 20), Ui.lpM(20, 20, 0, 2, 0, 0));
                mj.addView(wiele(a.miejsce, 20, SUB, fR, poz >= 1 ? 1 : 2), Ui.lpW(0, WRAP, 1));
                p.addView(mj, Ui.lpM(MATCH, WRAP, 0, 8, 0, 0));
            }
        }
        p.addView(new View(g), Ui.lpW(1, 0, 1));
        boolean tel = !a.telefon.isEmpty();
        if (!a.miejsce.isEmpty() || tel) {
            // od 1.10: obok „Prowadź” telefon klienta z wpisu – „Zadzwoń” przez iPhone'a
            LinearLayout rz = Ui.poziom(g, 12);
            rz.setClipChildren(false);
            if (!a.miejsce.isEmpty()) {
                View b = przycisk("Prowadź", R.drawable.ic_nav);
                b.setOnClickListener(v -> prowadz(a));
                rz.addView(b, Ui.lpW(0, 64, 1));
            }
            if (tel) {
                View z;
                if (a.miejsce.isEmpty()) { z = przycisk("Zadzwoń", R.drawable.ic_phone); rz.addView(z, Ui.lpW(0, 64, 1)); }
                else { z = guzik(R.drawable.ic_phone, true); rz.addView(z, Ui.lp(64, 64)); }
                z.setOnClickListener(v -> { zamknij(); g.zadzwon(a.telefon, a.tytul); });
            }
            p.addView(rz, Ui.lp(MATCH, 64));
        }
        return p;
    }

    /** Pozostałe wpisy, dzień po dniu. Przewija się palcem, gdy jest ich dużo. */
    private View lista(List<Dane.Wpis> n) {
        ScrollView sv = new ScrollView(g);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(36);
        LinearLayout l = Ui.pion(g, 0);
        // w obrębie dnia najpierw wpisy na cały dzień (jak w Kalendarzu iPhone'a), potem według godziny
        List<Dane.Wpis> r = new java.util.ArrayList<>(n.subList(1, Math.min(n.size(), 41)));
        java.util.Collections.sort(r, (p, q) -> {
            int c = p.data.compareTo(q.data);
            if (c != 0) return c;
            if (p.calyDzien != q.calyDzien) return p.calyDzien ? -1 : 1;
            return Long.compare(p.startMs, q.startMs);
        });
        String ost = null;
        for (Dane.Wpis a : r) {
            if (!a.data.equals(ost)) {
                ost = a.data;
                l.addView(Ui.tekst(g, etykietaDnia(a.data), 19, DZIEN, fM), Ui.lpM(MATCH, WRAP, 0, l.getChildCount() == 0 ? 4 : 24, 0, 4));
            } else l.addView(Ui.kreska(g, LINIA), Ui.lp(MATCH, 1));
            l.addView(wiersz(a), Ui.lp(MATCH, WRAP));
        }
        sv.addView(l, new FrameLayout.LayoutParams(MATCH, WRAP));
        return sv;
    }

    private View wiersz(Dane.Wpis a) {
        LinearLayout r = Ui.poziom(g, 0);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, 12, 0, 12);
        LinearLayout cz = Ui.pion(g, 3);
        if (a.calyDzien) cz.addView(Ui.tekst(g, a.zadanie ? "zadanie" : "cały dzień", 17, SUB, fR));
        else {
            TextView s = Ui.tekst(g, a.start, 24, TXT, fR);
            s.setFontFeatureSettings("lnum");
            cz.addView(s);
            if (!a.koniec.isEmpty()) { TextView k = Ui.tekst(g, a.koniec, 17, DIM, fR); k.setFontFeatureSettings("lnum"); cz.addView(k); }
        }
        r.addView(cz, Ui.lp(styl.equals(StartNowy.SZYBA) ? 118 : 100, WRAP));
        View kr = new View(g);
        kr.setBackground(Ui.pelne(a.kolor != 0 ? a.kolor : AKC, 3, 0, 0));
        r.addView(kr, Ui.lpM(5, 46, 0, 0, 18, 0));
        LinearLayout tx = Ui.pion(g, 4);
        tx.addView(wiele(a.tytul, 23, TXT, fM, 2), Ui.lp(MATCH, WRAP));
        if (!a.miejsce.isEmpty()) tx.addView(Ui.tekst(g, a.miejsce, 17, SUB, fR), Ui.lp(MATCH, WRAP));
        r.addView(tx, Ui.lpW(0, WRAP, 1));
        if (!a.miejsce.isEmpty()) {
            View b = guzik(R.drawable.ic_nav, true);
            b.setOnClickListener(v -> prowadz(a));
            r.addView(b, Ui.lpM(58, 58, 16, 0, 0, 0));
        }
        return r;
    }

    private View potemWolne() {
        LinearLayout p = Ui.pion(g, 0);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.addView(Ui.tekst(g, "Potem wolne", 26, TXT, fM));
        TextView o = wiele("Nic więcej w kalendarzu na najbliższe 5 tygodni.", 20, SUB, fR, 2);
        p.addView(o, Ui.lpM(MATCH, WRAP, 0, 8, 0, 0));
        return p;
    }

    /** Cała karta jednym komunikatem: niepołączony, pobieranie, błąd, wolne. */
    private void stan(FrameLayout c, int ik, String tyt, String opis, String napis, int ikPrz, Runnable r) {
        LinearLayout p = Ui.pion(g, 0);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.addView(Ui.ikona(g, ik, AKC, 64));
        TextView t = Ui.tekst(g, tyt, 32, TXT, fM);
        t.setGravity(Gravity.CENTER);
        p.addView(t, Ui.lpM(WRAP, WRAP, 0, 22, 0, 0));
        TextView o = wiele(opis, 20, SUB, fR, 3);
        o.setGravity(Gravity.CENTER);
        p.addView(o, Ui.lpM(700, WRAP, 0, 12, 0, 0));
        if (napis != null) {
            View b = przycisk(napis, ikPrz);
            b.setOnClickListener(v -> r.run());
            p.addView(b, Ui.lpM(WRAP, 64, 0, 30, 0, 0));
        }
        c.addView(p, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER));
    }

    private void prowadz(Dane.Wpis a) {
        zamknij();
        g.prowadzDoWpisu(a);
    }

    // ================================================================== wygląd zależny od Startu
    private Drawable tloKarty() {
        switch (styl) {
            case StartNowy.MAPA:
                return Ui.pelne(jasny ? 0xFFFFFFFF : 0xFF0B0E14, 32, jasny ? 0x1A0F172A : 0x1FFFFFFF, 1);
            case StartNowy.ZEGARY: {
                GradientDrawable ch = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { 0xFFE9ECEF, 0xFF6B7077, 0xFF2A2D31, 0xFF8D9298, 0xFFF4F6F8 });
                ch.setCornerRadius(26);
                GradientDrawable in = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, jasny ? new int[] { 0xFFFCFCFD, 0xFFE3E5E9 } : new int[] { 0xFF1B1C20, 0xFF08080A });
                in.setCornerRadius(23);
                LayerDrawable l = new LayerDrawable(new Drawable[] { ch, in });
                l.setLayerInset(1, 3, 3, 3, 3);
                return l;
            }
            case StartNowy.NASTROJ:
                return Ui.pelne(jasny ? 0xFFFFFFFF : 0xFF151124, 36, jasny ? 0x1A000000 : 0x29FFFFFF, 1);
            case StartNowy.SZYBA: {
                GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, jasny ? new int[] { 0xFFF7FAFD, 0xFFE6ECF3 } : new int[] { 0xFF070B16, 0xFF03050B });
                d.setCornerRadius(28);
                d.setStroke(1, (jasny ? 0x2E000000 : 0x40000000) | LIN);
                return d;
            }
            case StartNowy.CERAMIKA: return Ceramika.karta(!jasny, 30);
            default:
                return Ui.gradient(m.karta1, m.karta2, 22, m.ciemny ? m.akcentA(0x42) : 0x14000000, 1);
        }
    }

    private Drawable tloBohatera() {
        switch (styl) {
            case StartNowy.MAPA: return Ui.pelne((akcent & 0xFFFFFF) | (jasny ? 0x14000000 : 0x1A000000), 24, (akcent & 0xFFFFFF) | 0x33000000, 1);
            case StartNowy.NASTROJ: return Ui.pelne(jasny ? 0x0D15121E : 0x14FFFFFF, 28, 0, 0);
            case StartNowy.CERAMIKA: return new LayerDrawable(new Drawable[] { Ui.pelne(jasny ? 0x0D5C442E : 0x1F000000, 22, 0, 0), Ceramika.wglebienie(!jasny, 22) });
            default: return Ui.gradient(m.akcentTint1, m.akcentTint2, 18, m.akcentA(0x59), 1);
        }
    }

    /** Duży przycisk („Prowadź”, „Połącz kalendarz”). */
    private View przycisk(String tekst, int ikona) {
        LinearLayout b = Ui.poziom(g, 12);
        b.setGravity(Gravity.CENTER);
        b.setPadding(34, 0, 36, 0);
        int kol, ik;
        switch (styl) {
            case StartNowy.MAPA: {
                GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { StartNowy.jasniej(akcent), akcent });
                gd.setCornerRadius(32);
                b.setBackground(gd);
                kol = ik = jasny ? 0xFFFFFFFF : 0xFF1A1006;
                break;
            }
            case StartNowy.ZEGARY: {
                GradientDrawable kg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { KLAW1, KLAW2, KLAW3 });
                kg.setCornerRadius(14);
                kg.setStroke(1, KLAW_RAMKA);
                kol = KLAW_TXT; ik = AKC;
                b.addView(Ui.ikona(g, ikona, ik, 26));
                b.addView(Ui.tekst(g, tekst, 23, kol, fM));
                FrameLayout k = new FrameLayout(g);
                k.setBackground(kg);
                k.addView(b, new FrameLayout.LayoutParams(MATCH, MATCH));
                View led = Ui.kreska(g, AKC);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(MATCH, 3); lp.setMargins(30, 9, 30, 0);
                k.addView(led, lp);
                StartNowy.nacisk(k);
                return k;
            }
            case StartNowy.NASTROJ:
                b.setBackground(Ui.pelne(TXT, 32, 0, 0));
                kol = ik = CIEMNY;
                break;
            case StartNowy.SZYBA:
                b.setBackground(Ui.pelne(LOD, 32, 0, 0));
                kol = ik = jasny ? 0xFFFFFFFF : 0xFF03050B;
                break;
            case StartNowy.CERAMIKA:
                b.setBackground(Ceramika.akcent(!jasny, 20));
                kol = ik = 0xFFFFFFFF;
                break;
            default:
                b.setBackground(Ui.kafelAkcent(m));
                kol = ik = m.ciemny ? 0xFFF6EEE6 : m.txt;
        }
        b.addView(Ui.ikona(g, ikona, ik, 26));
        b.addView(Ui.tekst(g, tekst, 22, kol, fM));
        StartNowy.nacisk(b);
        return b;
    }

    /** Okrągły (albo jak klawisz) mały przycisk: ✕ albo „prowadź” przy wpisie. */
    private View guzik(int ikona, boolean nawi) {
        FrameLayout b = new FrameLayout(g);
        int ik;
        switch (styl) {
            case StartNowy.MAPA:
                b.setBackground(StartNowy.owal(jasny ? 0x0F000000 : 0x14FFFFFF, jasny ? 0x1A0F172A : 0x1FFFFFFF, 1));
                ik = nawi ? akcent : TXT;
                break;
            case StartNowy.ZEGARY: {
                GradientDrawable kg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { KLAW1, KLAW2, KLAW3 });
                kg.setCornerRadius(12);
                kg.setStroke(1, KLAW_RAMKA);
                b.setBackground(kg);
                ik = nawi ? AKC : KLAW_TXT;
                break;
            }
            case StartNowy.NASTROJ:
                b.setBackground(StartNowy.owal(PIG, PIG_RAMKA, 1));
                ik = TXT;
                break;
            case StartNowy.SZYBA:
                b.setBackground(StartNowy.owal(jasny ? 0x80FFFFFF : 0x0FD6F4FF, 0x66000000 | LIN, 1));
                ik = nawi ? AKC : LOD;
                break;
            case StartNowy.CERAMIKA:
                b.setBackground(Ceramika.owal(!jasny));
                ik = nawi ? AKC : TXT;
                break;
            default:
                b.setBackground(Ui.kafel(m));
                ik = nawi ? m.akcent : m.txt;
        }
        b.addView(Ui.ikona(g, ikona, ik, 26), new FrameLayout.LayoutParams(26, 26, Gravity.CENTER));
        StartNowy.nacisk(b);
        return b;
    }

    private TextView wiele(String s, float px, int kol, Typeface f, int linie) {
        TextView v = Ui.tekst(g, s, px, kol, f);
        v.setSingleLine(false); v.setMaxLines(linie);
        v.setLineSpacing(0, 1.06f);
        return v;
    }

    /** „Dziś”, „Jutro”, „Poniedziałek, 21 grudnia”. */
    static String etykietaDnia(String data) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        Calendar k = Calendar.getInstance();
        if (data.equals(f.format(k.getTime()))) return "Dziś";
        k.add(Calendar.DAY_OF_MONTH, 1);
        if (data.equals(f.format(k.getTime()))) return "Jutro";
        try {
            String s = new SimpleDateFormat("EEEE, d MMMM", PL).format(f.parse(data));
            return s.substring(0, 1).toUpperCase(PL) + s.substring(1);
        } catch (Exception e) { return data; }
    }

    // ================================================================== tarcza czasu („Zegary X5”)
    /**
     * Zegar 12-godzinny w chromowanej lunecie: świecący łuk od teraz do początku wpisu (albo do końca, gdy trwa),
     * w środku dzień, godzina i odliczanie. Gdy wpis jest dalej niż 12 godz., łuku nie ma.
     */
    static final class TarczaCzasu extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF o = new RectF();
        private final boolean jasny;
        private final Typeface f3, f5;
        private final int led, txt, sub, kreska, kreskaM;
        String dzien = "", godz = "", odl = "";
        long od = 0, doo = 0;

        TarczaCzasu(Context c, boolean jasny, Typeface f3, Typeface f5) {
            super(c);
            this.jasny = jasny; this.f3 = f3; this.f5 = f5;
            led = StartZegary.led(jasny);
            txt = jasny ? 0xFF16181C : 0xFFF2F3F5; sub = jasny ? 0xFF5E636B : 0xFF9A9EA6;
            kreska = jasny ? 0xFF3A3D42 : 0xFF8A8E95; kreskaM = jasny ? 0x803A3D42 : 0x808A8E95;
            tx.setTextAlign(Paint.Align.CENTER);
        }

        private static float kat(long ms) {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(ms);
            float hh = (k.get(Calendar.HOUR_OF_DAY) % 12) + k.get(Calendar.MINUTE) / 60f;
            return hh * 30f - 90f;
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(getWidth(), getHeight()) / 2f - 2;
            StartZegary.luneta(c, cx, cy, r, p, jasny);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 60; i++) {
                boolean gg = i % 5 == 0;
                double a = Math.toRadians(i * 6 - 90);
                float r1 = r * 0.90f, r2 = r * (gg ? 0.80f : 0.86f);
                p.setStrokeWidth(gg ? 3.5f : 1.5f);
                p.setColor(gg ? kreska : kreskaM);
                c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, p);
            }
            if (doo > od && doo - od <= 43_200_000L) {
                float a0 = kat(od), sw = Math.max(4f, (doo - od) / 43_200_000f * 360f);
                float ra = r * 0.73f;
                o.set(cx - ra, cy - ra, cx + ra, cy + ra);
                p.setColor((led & 0xFFFFFF) | (jasny ? 0x2E000000 : 0x40000000));
                p.setStrokeWidth(18);
                c.drawArc(o, a0, sw, false, p);
                p.setColor(led);
                p.setStrokeWidth(6);
                c.drawArc(o, a0, sw, false, p);
                // „teraz” (mała kropka) i początek wpisu (większa)
                p.setStyle(Paint.Style.FILL);
                double t0 = Math.toRadians(a0), t1 = Math.toRadians(a0 + sw);
                p.setColor(txt);
                c.drawCircle(cx + (float) Math.cos(t0) * ra, cy + (float) Math.sin(t0) * ra, 5, p);
                p.setColor(led);
                c.drawCircle(cx + (float) Math.cos(t1) * ra, cy + (float) Math.sin(t1) * ra, 9, p);
            }
            p.setStyle(Paint.Style.FILL);
            tx.setTypeface(f5); tx.setTextSize(r * 0.16f); tx.setColor(sub);
            c.drawText(dzien, cx, cy - r * 0.31f, tx);
            tx.setTypeface(f3);
            float s = r * 0.54f;
            tx.setTextSize(s);
            float sz = tx.measureText(godz);
            if (sz > r * 1.15f) { s = s * r * 1.15f / sz; tx.setTextSize(s); }
            tx.setColor(txt);
            c.drawText(godz, cx, cy + s * 0.36f, tx);
            if (!odl.isEmpty()) {
                tx.setTypeface(f5); tx.setTextSize(r * 0.155f); tx.setColor(jasny ? led : 0xFFFF8A5C);
                c.drawText(odl, cx, cy + r * 0.47f, tx);
            }
        }
    }
}
