package pl.lewym90.x5;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Ekran Radio FM (od 1.22, projekt przyjęty 22.12): co gra i jak odbiera, 7 ulubionych, wszystkie stacje w okolicy, odbiór radia.
 * Zastępuje fabryczne radio pod przyciskiem „Radio”.
 */
final class RadioEkran {
    static final int GLOWNY = 0, STACJE = 1, ODBIOR = 2;
    static int widok = GLOWNY;
    private static Stacje.Stacja usunieta; private static int usunietaZ = -1; private static long usunietaKiedy = 0;
    private static String uwaga = ""; private static long uwagaKiedy = 0;
    private static int przewin = 0;

    private final Glowna g; private final Motyw m; private final int x0, w, dol;
    private FrameLayout pole; private String klucz = ""; private Slupki slupki; private TextView opis;

    RadioEkran(Glowna g) { this.g = g; m = g.m; x0 = m.klasyczny() || m.styl.equals(StartNowy.CERAMIKA) ? 20 : g.wyglad.margines(); w = Styl.W - 2 * x0; dol = Math.min(600, g.dolTresci() + 2); }

    void buduj(FrameLayout e) {
        pole = Ui.w(e, new FrameLayout(g), 0, 0, Styl.W, dol + 4);
        pole.setClipChildren(false);
        klucz = ""; odswiez();
        Stacje.pobierzLoga(g, Stacje.ulubione(g), () -> { klucz = ""; odswiez(); });
    }

    // ================================================================== co teraz
    /** Stacja na ekranie: przez internet albo z tunera. */
    static Stacje.Stacja teraz() { return RadioInternet.aktywne() ? RadioInternet.stacja : RadioFm.stacja(); }
    private boolean internetem() { return RadioInternet.aktywne(); }
    private boolean graFm() { return !internetem() && g.odt.graPakiet(Odtwarzacz.P_FM); }

    /** Co sekundę i po każdej zmianie: przebudowa tylko wtedy, gdy zmieniło się coś, co widać. */
    void odswiez() {
        if (pole == null) return;
        StringBuilder k = new StringBuilder().append(widok).append('|').append(StatusIkony.internet(g) == 2);
        Stacje.Stacja s = teraz(); int j = internetem() ? 0 : RadioFm.jakosc();
        if (widok == GLOWNY) {
            k.append(s == null ? "-" : s.id + s.f + s.nazwa).append(internetem()).append(RadioInternet.stan).append(RadioInternet.komunikat).append(graFm()).append(g.zrodla.wlaczane()).append(slabo(s));
            if (RadioInternet.maTytul(s)) k.append(RadioInternet.tytul).append(RadioInternet.wykonawca);
            for (Stacje.Stacja u : Stacje.ulubione(g)) k.append(u.id).append(u.f);
            k.append(cofnij()).append(uwaga());
        } else if (widok == STACJE) k.append(s == null ? "" : s.id + s.f).append(RadioFm.szuka).append(Stacje.miasto()).append(RadioFm.szuka ? RadioFm.znalezione : 0).append(Stacje.ulubione(g).size()).append(uwaga());
        if (!k.toString().equals(klucz)) {
            klucz = k.toString(); slupki = null; opis = null; postep = null;
            pole.removeAllViews();
            if (widok == STACJE) stacje(s); else if (widok == ODBIOR) odbior(); else glowny(s, j);
            if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(pole);
        }
        if (slupki != null) { slupki.ustaw(j); opis.setText(RadioFm.opisOdbioru(j)); }
        if (postep != null) postep.setText("Sprawdzam " + RadioFm.sprawdzam + " MHz, " + RadioFm.postep + "%");
    }

    private boolean slabo(Stacje.Stacja s) { return !internetem() && graFm() && s != null && s.internet() && RadioFm.slaboOd() > 8000 && StatusIkony.internet(g) == 2 && Motyw.prefs(g).getBoolean(RadioInternet.P_PODPOWIEDZ, true); }
    private static boolean cofnij() { return usunieta != null && System.currentTimeMillis() - usunietaKiedy < 8000; }
    private static String uwaga() { return System.currentTimeMillis() - uwagaKiedy < 6000 ? uwaga : RadioFm.przeszlo(); }
    private void uwaga(String t) { uwaga = t; uwagaKiedy = System.currentTimeMillis(); odswiez(); g.h.postDelayed(this::odswiez, 6100); }

    // ================================================================== główny
    private void glowny(Stacje.Stacja s, int j) {
        int dod = Math.max(0, dol - 570), kh = 312 + dod;
        FrameLayout k = Ui.w(pole, new FrameLayout(g), x0, 92, w, kh);
        k.setBackground(Ui.karta(m)); k.setClipChildren(false);
        int gy = dod / 2, xs = 312, ws = w - xs - 340;                       // ws: do przycisków po prawej
        if (s == null) {
            boolean wl = !g.zrodla.wlaczane().isEmpty();
            Ui.w(k, tekst(wl ? "Włączam radio FM" : "Radio FM jest wyłączone", 38, m.txt, true), 48, 84 + gy, w - 400, 50);
            Ui.w(k, tekst("Stuknij stację na dole albo „graj”.", 24, m.sub, false), 48, 146 + gy, w - 400, 36);
        } else {
            Ui.w(k, kafel(s, 248), 28, 32 + gy, 248, 248);
            TextView n = tekst("", 46, m.txt, true); Ui.dopasuj(n, s.nazwa, w - xs - 210, 46, 28, 1); n.setGravity(Gravity.CENTER_VERTICAL);
            Ui.w(k, n, xs, 22 + gy, w - xs - 210, 58);
            LinearLayout r = Ui.poziom(g, 16);
            if (internetem()) {
                r.addView(Ui.ikona(g, R.drawable.ic_glob, m.akcent, 28));
                r.addView(tekst(!RadioInternet.komunikat.isEmpty() ? RadioInternet.komunikat : RadioInternet.stan == RadioInternet.LACZY ? "Łączę…" : RadioInternet.stan == RadioInternet.PAUZA ? "Pauza" : "Gra przez internet", 25, m.sub, false));
            } else {
                r.addView(tekst(Stacje.mhz(s.f) + " MHz", 25, m.sub, false));
                if (graFm()) { slupki = new Slupki(g, m.akcent); r.addView(slupki, Ui.lp(46, 26)); opis = tekst("", 25, m.sub, false); r.addView(opis); }
                else r.addView(tekst("Pauza", 25, m.sub, false));
            }
            Ui.w(k, r, xs + 2, 86 + gy, w - xs - 210, 36);
            srodek(k, s, xs, gy, ws);
            boolean ul = Stacje.ulubiona(g, s.id);
            View se = guzik(ul ? R.drawable.ic_serce_pelne : R.drawable.ic_serce, 80, false, ul ? m.akcent : m.sub);
            se.setContentDescription(ul ? "Usuń z ulubionych" : "Dodaj do ulubionych");
            se.setOnClickListener(v -> serce(s)); Ui.w(k, se, w - 100, 20, 80, 80);
        }
        View od = guzik(R.drawable.ic_sliders, 80, false, 0); od.setContentDescription("Odbiór radia"); od.setOnClickListener(v -> { widok = ODBIOR; odswiez(); });
        Ui.w(k, od, w - 192, 20, 80, 80);
        // poprzednia / graj / następna ulubiona; przytrzymanie = następna stacja w okolicy
        int by = 162 + dod;
        boolean gra = internetem() ? RadioInternet.stan != RadioInternet.PAUZA : graFm();
        View pp = guzik(R.drawable.ic_prev, 84, false, 0), gr = glowny(gra ? R.drawable.ic_pause : R.drawable.ic_play, 104), nn = guzik(R.drawable.ic_next, 84, false, 0);
        pp.setContentDescription("Poprzednia ulubiona"); nn.setContentDescription("Następna ulubiona"); gr.setContentDescription(gra ? "Pauza" : "Graj");
        pp.setOnClickListener(v -> skok(g, -1)); nn.setOnClickListener(v -> skok(g, 1));
        pp.setOnLongClickListener(v -> { wOkolicy(-1); return true; }); nn.setOnLongClickListener(v -> { wOkolicy(1); return true; });
        gr.setOnClickListener(v -> graj());
        Ui.w(k, pp, w - 320, by + 10, 84, 84); Ui.w(k, gr, w - 223, by, 104, 104); Ui.w(k, nn, w - 106, by + 10, 84, 84);

        // ulubione
        List<Stacje.Stacja> l = Stacje.ulubione(g);
        float sz = (w - 7 * 10.9f) / 8;
        for (int i = 0; i < 8; i++) {
            int x = Math.round(x0 + i * (sz + 10.9f)), y = 418 + dod, ww = Math.round(sz);
            LinearLayout b = Ui.pion(g, 8); b.setGravity(Gravity.CENTER);
            if (i == 7) {
                b.setBackground(Ui.kafel(m)); b.addView(Ui.ikona(g, R.drawable.ic_search, m.txt, 38));
                TextView t = tekst("Wszystkie\nstacje", 19, m.txt, false); t.setSingleLine(false); t.setGravity(Gravity.CENTER); b.addView(t);
                b.setOnClickListener(v -> { widok = STACJE; przewin = 0; odswiez(); });
            } else if (i < l.size()) {
                final Stacje.Stacja u = l.get(i); boolean akt = s != null && s.id.equals(u.id);
                b.setBackground(akt ? obwodka(Ui.kafel(m), m.akcent) : Ui.kafel(m));
                b.addView(kafel(u, 84), Ui.lp(84, 84));
                LinearLayout r = Ui.poziom(g, 6); r.setGravity(Gravity.CENTER);
                int kol = akt ? m.akcent : m.sub;
                if (u.f == 0) { r.addView(Ui.ikona(g, R.drawable.ic_glob, kol, 18)); r.addView(tekst("internet", 18, kol, false)); }
                else r.addView(tekst(Stacje.mhz(u.f), 19, kol, akt));
                b.addView(r); b.setContentDescription(u.nazwa);
                b.setOnClickListener(v -> wybierz(g, u));
            } else {
                b.setBackground(new Przerywana(m.ciemny ? 0x4DFFFFFF : 0x4D000000));
                b.addView(Ui.ikona(g, R.drawable.ic_serce, m.dim, 30)); b.addView(Ui.auto(tekst("wolne miejsce", 17, m.dim, false), 12), Ui.lp(ww - 16, 24));
                ((TextView) b.getChildAt(1)).setGravity(Gravity.CENTER);
                b.setOnClickListener(v -> uwaga("Serduszko u góry doda tu stację, której słuchasz"));
            }
            StartNowy.nacisk(b); Ui.w(pole, b, x, y, ww, 152);
        }
    }

    /** Środek karty: „Teraz gra”, podpowiedź internetu przy słabym odbiorze, „Cofnij” po serduszku. */
    private void srodek(FrameLayout k, Stacje.Stacja s, int xs, int gy, int ws) {
        String u = uwaga(); boolean pasek = cofnij() || !u.isEmpty();
        if (slabo(s) && !pasek) {
            LinearLayout b = Ui.poziom(g, 18); b.setPadding(24, 0, 18, 0); b.setBackground(Ui.kafel(m));
            LinearLayout t = Ui.pion(g, 5);
            t.addView(Ui.auto(tekst("Bez trzasków?", 25, m.txt, true), 18), Ui.lp(Ui.MATCH, 32));
            TextView o = tekst("", 19, m.sub, false); Ui.dopasuj(o, "Ta sama stacja przez internet, ok. 60 MB na godzinę", ws - 330, 19, 15, 2); t.addView(o, Ui.lp(Ui.MATCH, Ui.WRAP));
            b.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            LinearLayout i = Ui.poziom(g, 12); i.setGravity(Gravity.CENTER); i.setBackground(Ui.kafelAkcent(m)); i.setPadding(16, 0, 18, 0);
            i.addView(Ui.ikona(g, R.drawable.ic_glob, m.naAkc, 28));
            TextView n = tekst("Słuchaj\nprzez internet", 21, m.naAkc, true); n.setSingleLine(false); i.addView(n);
            i.setOnClickListener(v -> RadioInternet.graj(g, s)); StartNowy.nacisk(i);
            b.addView(i, Ui.lp(Ui.WRAP, 76));
            Ui.w(k, b, xs, 144 + gy, ws, 134);
            return;
        }
        boolean wroc = internetem() && s.f > 0;
        int dolna = pasek || wroc ? 236 + gy : 292 + 2 * gy;
        if (RadioInternet.maTytul(s)) {
            Ui.w(k, tekst("Teraz gra", 19, m.dim, false), xs + 2, 132 + gy, ws, 26);
            LinearLayout t = Ui.pion(g, 4); boolean ciasno = pasek || wroc;
            TextView a = tekst("", 33, m.txt, true); Ui.dopasuj(a, RadioInternet.tytul, ws, ciasno ? 29 : 33, 21, ciasno ? 1 : 2); t.addView(a, Ui.lp(ws, Ui.WRAP));
            TextView b = tekst("", 25, m.sub, false); Ui.dopasuj(b, RadioInternet.wykonawca, ws, ciasno ? 22 : 25, 17, 1); t.addView(b, Ui.lp(ws, Ui.WRAP));
            Ui.w(k, t, xs, 160 + gy, ws, dolna - 160 - gy);
        }
        if (cofnij() || !u.isEmpty()) {
            LinearLayout b = Ui.poziom(g, 14); b.setPadding(24, 0, 10, 0); b.setBackground(Ui.kafel(m));
            boolean c = cofnij();
            b.addView(Ui.auto(tekst(c ? usunieta.nazwa + " – usunięte z ulubionych" : u, 21, m.txt, false), 14), Ui.lpW(0, 30, 1));
            if (c) {
                TextView z = tekst("Cofnij", 20, m.naAkc, true); z.setGravity(Gravity.CENTER); z.setBackground(Ui.kafelAkcent(m)); z.setPadding(22, 0, 22, 0);
                z.setOnClickListener(v -> { Stacje.dodaj(g, usunieta, usunietaZ); usunieta = null; odswiez(); }); b.addView(z, Ui.lp(Ui.WRAP, 44));
            }
            Ui.w(k, b, xs, 238 + gy, ws, 58);
        } else if (wroc) {
            LinearLayout b = Ui.poziom(g, 12); b.setGravity(Gravity.CENTER); b.setBackground(Ui.kafel(m)); b.setPadding(24, 0, 26, 0);
            b.addView(Ui.ikona(g, R.drawable.ic_radio, m.txt, 26)); b.addView(tekst("Wróć na FM " + Stacje.mhz(s.f), 21, m.txt, true));
            b.setOnClickListener(v -> naFm(g, s.f)); StartNowy.nacisk(b);
            Ui.w(k, b, xs, 238 + gy, Ui.WRAP, 58);
        } else if (RadioInternet.stan == RadioInternet.BLAD) Ui.w(k, Ui.auto(tekst(RadioInternet.komunikat, 22, m.sub, false), 15), xs + 2, 254 + gy, ws, 32);
    }

    // ================================================================== sterowanie (też z kart Muzyki)
    static void wybierz(Glowna g, Stacje.Stacja s) {
        if (s.f > 0) { naFm(g, s.f); return; }
        if (StatusIkony.internet(g) == 0) { if (g.radioEkran != null) g.radioEkran.uwaga(s.nazwa + " nie nadaje tu na FM, a nie ma internetu"); else g.toast("Brak internetu"); return; }
        RadioInternet.graj(g, s);
    }

    static void naFm(Glowna g, int f) {
        RadioInternet.zatrzymaj();
        IphonePierwszy.wybrano(g, Odtwarzacz.P_FM, "X5: Radio FM");
        if (!g.odt.graPakiet(Odtwarzacz.P_FM)) { g.zrodla.wlacz(Zrodla.LISTA[1]); g.h.postDelayed(() -> RadioFm.nastaw(f), 1500); }
        RadioFm.nastaw(f);
    }

    /** Następna / poprzednia ulubiona; false = nie ma ulubionych. */
    static boolean skok(Glowna g, int o) {
        List<Stacje.Stacja> l = new ArrayList<>(); boolean net = StatusIkony.internet(g) != 0;
        for (Stacje.Stacja s : Stacje.ulubione(g)) if (s.f > 0 || net) l.add(s);
        if (l.isEmpty()) return false;
        Stacje.Stacja t = teraz(); int i = -1;
        for (int k = 0; k < l.size(); k++) if (t != null && l.get(k).id.equals(t.id)) i = k;
        wybierz(g, l.get(i < 0 ? (o > 0 ? 0 : l.size() - 1) : (i + o + l.size()) % l.size()));
        return true;
    }

    /** Przytrzymana strzałka: następna częstotliwość, na której w okolicy coś nadaje. */
    private void wOkolicy(int o) {
        int f = RadioFm.f, naj = 0, kraniec = 0;
        for (Stacje.Stacja s : Stacje.wOkolicy(g)) {
            if (s.sila == 1) { Stacje.Pomiar p = Stacje.pomiar(g, s.f); if (p == null || p.jakosc < 2) continue; }
            if (o > 0 ? s.f > f && (naj == 0 || s.f < naj) : s.f < f && s.f > naj) naj = s.f;
            if (kraniec == 0 || (o > 0 ? s.f < kraniec : s.f > kraniec)) kraniec = s.f;
        }
        if (naj == 0) naj = kraniec;
        if (naj == 0) { widok = STACJE; odswiez(); } else naFm(g, naj);
    }

    private void graj() {
        if (internetem()) { RadioInternet.przelacz(); return; }
        if (graFm()) { g.nawi.glos.uzytkownik(); g.odt.przelacz(); return; }
        if (RadioFm.f > 0) naFm(g, RadioFm.f); else { IphonePierwszy.wybrano(g, Odtwarzacz.P_FM, "X5: Radio FM"); g.zrodla.wlacz(Zrodla.LISTA[1]); }
        odswiez();
    }

    private void serce(Stacje.Stacja s) {
        if (Stacje.ulubiona(g, s.id)) { usunietaZ = Stacje.usun(g, s.id); usunieta = s; usunietaKiedy = System.currentTimeMillis(); g.h.postDelayed(this::odswiez, 8100); }
        else { usunieta = null; if (!Stacje.dodaj(g, s, -1)) { uwaga("Wszystkie 7 miejsc zajęte – najpierw usuń którąś"); return; } Stacje.pobierzLoga(g, Stacje.ulubione(g), () -> { klucz = ""; odswiez(); }); }
        odswiez();
    }

    // ================================================================== wszystkie stacje
    private TextView postep;
    private void stacje(Stacje.Stacja teraz) {
        FrameLayout k = panel("Wszystkie stacje w okolicy");
        String mi = Stacje.miasto(), u = uwaga(); boolean szuka = RadioFm.szuka;
        List<Stacje.Stacja> l = Stacje.wOkolicy(g);
        TextView o = tekst(!u.isEmpty() ? u : szuka ? "" : mi != null ? "Od najlepiej odbieranej. Serduszko dodaje do ulubionych." : l.isEmpty() ? "Tu jeszcze nie znam stacji." : "Stacje, które radio usłyszało w tej okolicy.", 19, m.sub, false);
        Ui.w(k, Ui.auto(o, 14), 112, 56, w - 440, 28);
        if (szuka) postep = o;
        TextView b = tekst(szuka ? "Przerwij" : mi != null ? "Sprawdź odbiór, ok. " + Math.max(1, Math.round(l.size() * 3.2f / 60)) + " min" : "Szukaj stacji, ok. 6 min", 20, m.txt, false); b.setGravity(Gravity.CENTER); b.setBackground(Ui.kafel(m));
        b.setOnClickListener(v -> {
            if (RadioFm.szuka) { RadioFm.szukanieStop = true; return; }
            RadioInternet.zatrzymaj();
            if (!g.odt.graPakiet(Odtwarzacz.P_FM)) { g.zrodla.wlacz(Zrodla.LISTA[1]); g.h.postDelayed(() -> RadioFm.szukaj(mi == null), 2500); } else RadioFm.szukaj(mi == null);
        });
        StartNowy.nacisk(b); Ui.w(k, b, w - 318, 20, 296, 60);
        if (l.isEmpty()) {
            TextView t = tekst("Stuknij „Szukaj stacji”. Radio na ten czas ucichnie, a potem wróci do tego, czego słuchasz.\nW trasie X5 sam zapamiętuje stacje, których słuchasz.", 23, m.sub, false); t.setSingleLine(false); t.setGravity(Gravity.CENTER); t.setLineSpacing(8, 1);
            Ui.w(k, t, 100, 200, w - 200, 140); return;
        }
        ScrollView sv = new ScrollView(g); sv.setVerticalScrollBarEnabled(false); sv.setPadding(0, 1, 0, 1); LinearLayout li = Ui.pion(g, 10); li.setPadding(0, 2, 0, 10); LinearLayout r = null;
        for (Stacje.Stacja s : l) {
            if (r == null || r.getChildCount() == 2) { r = Ui.poziom(g, 14); li.addView(r, Ui.lp(Ui.MATCH, 84)); }
            boolean akt = teraz != null && !internetem() && teraz.f == s.f;
            LinearLayout z = Ui.poziom(g, 16); z.setPadding(12, 0, 8, 0); z.setBackground(akt ? obwodka(Ui.kafel(m), m.akcent) : Ui.kafel(m));
            z.addView(kafel(s, 62), Ui.lp(62, 62));
            LinearLayout t = Ui.pion(g, 3); t.addView(Ui.auto(tekst(s.nazwa, 23, m.txt, true), 16), Ui.lp(Ui.MATCH, 30)); t.addView(tekst(Stacje.mhz(s.f) + " MHz", 18, m.sub, false));
            z.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            Stacje.Pomiar p = Stacje.pomiar(g, s.f);
            if (p != null) { Slupki q = new Slupki(g, m.akcent); q.ustaw(p.jakosc); z.addView(q, Ui.lp(46, 26)); }
            boolean ul = Stacje.ulubiona(g, s.id);
            FrameLayout h = new FrameLayout(g); h.addView(Ui.ikona(g, ul ? R.drawable.ic_serce_pelne : R.drawable.ic_serce, ul ? m.akcent : m.sub, 32), new FrameLayout.LayoutParams(32, 32, Gravity.CENTER));
            h.setContentDescription(ul ? "Usuń z ulubionych" : "Dodaj do ulubionych");
            h.setOnClickListener(v -> { przewin = sv.getScrollY(); if (ul) Stacje.usun(g, s.id); else if (!Stacje.dodaj(g, s, -1)) { uwaga("Wszystkie 7 miejsc zajęte – najpierw usuń którąś z ulubionych"); return; } klucz = ""; odswiez(); });
            z.addView(h, Ui.lp(72, Ui.MATCH));
            z.setOnClickListener(v -> { if (RadioFm.szuka) return; przewin = sv.getScrollY(); naFm(g, s.f); }); StartNowy.nacisk(z);
            r.addView(z, Ui.lpW(0, Ui.MATCH, 1));
        }
        if (r != null && r.getChildCount() == 1) r.addView(new View(g), Ui.lpW(0, 1, 1));
        sv.addView(li); Ui.w(k, sv, 20, 98, w - 40, dol - 92 - 98 - 14);
        sv.post(() -> sv.scrollTo(0, przewin));
        Stacje.pobierzLoga(g, l, () -> { przewin = sv.getScrollY(); klucz = ""; odswiez(); });
    }

    // ================================================================== odbiór radia – tylko to, co w tym radiu naprawdę działa
    private void odbior() {
        FrameLayout k = panel("Odbiór radia");
        String[][] o = {
                { "Trzymaj moją stację", "W trasie X5 przejdzie na mocniejszy nadajnik tej samej stacji i nie da jej zgubić.", RadioFm.P_TRZYMAJ },
                { "Dobieraj antenę do stacji", "Przy trzaskach X5 sprawdzi drugie ustawienie anteny i zostawi lepsze.", RadioFm.P_ANTENA },
                { "Podpowiadaj internet", "Gdy odbiór słabnie, pojawi się przycisk „Słuchaj przez internet”.", RadioInternet.P_PODPOWIEDZ },
                { "Pokazuj, co teraz gra", "Tytuł i wykonawca z internetu, ok. 5 MB na godzinę.", RadioInternet.P_TYTULY } };
        int wys = (dol - 92 - 92 - 4 * 10 - 12) / 5, y = 92;
        for (String[] x : o) {
            boolean wl = Motyw.prefs(g).getBoolean(x[2], true);
            LinearLayout r = wiersz(k, y, wys, x[0], x[1]); y += wys + 10;
            r.addView(new Przelacznik(g, m, wl), Ui.lp(76, 42));
            r.setContentDescription(x[0] + (wl ? ", włączone" : ", wyłączone"));
            r.setOnClickListener(v -> { if (x[2].equals(RadioFm.P_ANTENA)) RadioFm.antenaAuto(!wl); else Motyw.prefs(g).edit().putBoolean(x[2], !wl).apply(); klucz = ""; odswiez(); });
        }
        LinearLayout r = wiersz(k, y, wys, "Radio producenta", "Fabryczny ekran radia, gdyby był potrzebny.");
        r.addView(tekst("Otwórz", 21, m.akcent, true)); r.setOnClickListener(v -> g.uruchom("com.imotor.fmam", "Radio"));
    }

    private LinearLayout wiersz(FrameLayout k, int y, int wys, String t, String o) {
        LinearLayout r = Ui.poziom(g, 20); r.setPadding(24, 0, 24, 0); r.setBackground(Ui.kafel(m));
        LinearLayout n = Ui.pion(g, 3); n.addView(tekst(t, 23, m.txt, true)); n.addView(Ui.auto(tekst(o, 19, m.sub, false), 14), Ui.lp(Ui.MATCH, 26));
        r.addView(n, Ui.lpW(0, Ui.WRAP, 1)); StartNowy.nacisk(r); Ui.w(k, r, 20, y, w - 40, wys); return r;
    }

    // ================================================================== klocki
    private FrameLayout panel(String tytul) {
        FrameLayout k = Ui.w(pole, new FrameLayout(g), x0, 92, w, dol - 92); k.setBackground(Ui.karta(m));
        View b = guzik(R.drawable.ic_back, 64, false, 0); b.setContentDescription("Wróć do radia"); b.setOnClickListener(v -> { widok = GLOWNY; odswiez(); });
        Ui.w(k, b, 24, 18, 64, 64);
        Ui.w(k, tekst(tytul, 29, m.txt, true), 112, widok == ODBIOR ? 32 : 18, w - 450, 38);
        return k;
    }
    /** Domek i Wstecz: z listy najpierw do radia. */
    static boolean wstecz() { if (widok == GLOWNY) return false; widok = GLOWNY; return true; }

    private TextView tekst(String t, float px, int kol, boolean gruby) { return Ui.tekst(g, t, px, kol, gruby ? Ui.J500 : Ui.J400); }
    private View guzik(int ik, int r, boolean gl, int kol) { ImageView v = g.przyciskOkragly(ik, r, gl); if (kol != 0) v.setColorFilter(kol); StartNowy.nacisk(v); return v; }
    private View glowny(int ik, int r) {
        View v = guzik(ik, r, true, 0);
        if (m.styl.equals(StartNowy.CERAMIKA)) {   // jak w projekcie: pełna miedź
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { m.akcentTint1, m.akcentTint2 });
            d.setShape(android.graphics.drawable.GradientDrawable.OVAL); v.setBackground(d); ((ImageView) v).setColorFilter(0xFFFFFFFF);
        }
        return v;
    }

    /** Logo stacji albo jej nazwa na kafelku. */
    private View kafel(Stacje.Stacja s, int r) {
        Bitmap b = Stacje.logo(g, s);
        if (b != null) { ImageView i = new ImageView(g); i.setScaleType(ImageView.ScaleType.FIT_CENTER); i.setImageDrawable(new Zaokraglone(b)); i.setTag("logo"); return i; }
        TextView t = tekst("", 20, m.txt, true); t.setGravity(Gravity.CENTER); t.setLineSpacing(0, .98f);
        int naj = 1; String[] c = s.kafel.split("\n"); for (String x : c) naj = Math.max(naj, x.length());
        t.setBackground(Ui.pelne(m.ciemny ? 0x12FFFFFF : 0x0D000000, r * .2f, m.ciemny ? 0x24FFFFFF : 0x1F000000, 1));
        int sz = Math.round(r * .84f); float px = r * (naj <= 4 ? .27f : naj <= 6 ? .215f : .17f);
        t.setTypeface(Ui.J500); t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px);
        for (String x : c) while (t.getPaint().measureText(x) > sz && px > 8) t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px -= .5f);
        t.setSingleLine(false); t.setMaxLines(3); t.setEllipsize(null); t.setText(s.kafel);
        return t;
    }

    private static Drawable obwodka(Drawable d, int kol) { return new android.graphics.drawable.LayerDrawable(new Drawable[] { d, Ui.pelne(0, 20, kol, 3) }); }

    /** Pięć słupków odbioru. */
    static final class Slupki extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final int kol; private int ile = -1;
        Slupki(android.content.Context c, int kol) { super(c); this.kol = kol; }
        void ustaw(int n) { if (n != ile) { ile = n; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float s = getWidth() / 46f, h = getHeight();
            for (int i = 0; i < 5; i++) { p.setColor(kol); p.setAlpha(i < ile ? 255 : 56); float y = h - h * (i + 1) / 5; c.drawRoundRect(i * 10 * s, y, (i * 10 + 6) * s, h, 2, 2, p); }
        }
    }

    private static final class Przelacznik extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final Motyw m; private final boolean wl;
        Przelacznik(android.content.Context c, Motyw m, boolean wl) { super(c); this.m = m; this.wl = wl; }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(); p.setColor(wl ? m.akcent : m.ciemny ? 0x40FFFFFF : 0x33000000); c.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
            p.setColor(0xFFFFFFFF); c.drawCircle(wl ? w - h / 2 : h / 2, h / 2, h / 2 - 5, p);
        }
    }

    /** Logo z rogami jak pozostałe kafelki. */
    private static final class Zaokraglone extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final Bitmap b;
        Zaokraglone(Bitmap b) { this.b = b; p.setShader(new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)); }
        @Override public int getIntrinsicWidth() { return b.getWidth(); }
        @Override public int getIntrinsicHeight() { return b.getHeight(); }
        @Override public void draw(Canvas c) { RectF r = new RectF(getBounds()); c.drawRoundRect(r, r.width() * .2f, r.width() * .2f, p); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Puste miejsce na ulubioną: przerywana ramka. */
    private static final class Przerywana extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Przerywana(int kol) { p.setColor(kol); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setPathEffect(new DashPathEffect(new float[] { 9, 7 }, 0)); }
        @Override public void draw(Canvas c) { RectF r = new RectF(getBounds()); r.inset(1.5f, 1.5f); c.drawRoundRect(r, 18, 18, p); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
