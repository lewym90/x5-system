package pl.lewym90.x5;

import android.Manifest;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Asystent „Hej BMW” (od 1.25, wygląd przyjęty 24.12.2026): panel na dole ekranu, nad którym dalej widać manewr, pasy i prędkość.
 * Słucham → Usłyszałem (samo po 3 s, stuknięcie = od razu) albo wybór z trzech, albo „Nie jestem pewien”. Muzyka cichnie tylko na czas słuchania.
 */
final class Asystent {
    static final int NIC = 0, START = 1, SLUCHAM = 2, LICZE = 3, USLYSZALEM = 4, WYBOR = 5, NIEPEWNY = 6, ODPOWIEDZ = 7;
    static final int X = 16, Y = 434, SZER = 1248, WYS = 272, ODLICZANIE = 3000;
    static final ExecutorService ROB = Executors.newSingleThreadExecutor();

    static int stan = NIC;
    private static volatile int nr = 0;                       // każde słuchanie i każda zmiana ekranu ma swój numer – spóźnione wyniki przepadają
    private static FrameLayout panel; private static Rozkazy.Czyn czyn; private static String slyszy = "";
    private static Fala fala; private static TextView naZywo; private static volatile int poziom = 0;
    private static String wyglad = "";
    private static int prob = 0;
    private static final java.util.ArrayDeque<String> DZIENNIK = new java.util.ArrayDeque<>();
    private Asystent() { }

    static boolean zajety() { return stan != NIC; }

    static void log(String s) {
        synchronized (DZIENNIK) { DZIENNIK.add(new java.text.SimpleDateFormat("d.MM HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date()) + "  " + s); while (DZIENNIK.size() > 60) DZIENNIK.poll(); }
    }
    /** Do raportu: przebieg słuchania i zrozumiane polecenia. Nazwisk ani numerów tu nie ma. */
    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== ASYSTENT „HEJ BMW” ===\n  czuwanie " + (Haslo.wlaczone(c) ? Haslo.slucha() ? "działa" : "włączone, teraz nie słucha" : "wyłączone") + ", hasło usłyszane " + Haslo.uslyszane + " razy, liczenie " + Haslo.obciazenie + "% czasu" + (Haslo.blad.isEmpty() ? "" : ", ostatni błąd: " + Haslo.blad) + "\n");
        synchronized (DZIENNIK) { for (String x : DZIENNIK) s.append("  ").append(x).append('\n'); }
        return s.toString();
    }

    // ================================================================== słuchanie
    /** Przycisk mikrofonu albo „Hej BMW”. */
    static void zacznij(Glowna g, String skad) {
        if (g.rozmowa() || Rozmowa.stan != Rozmowa.BRAK) { g.toast("W czasie rozmowy nie słucham"); return; }
        if (!Haslo.mikrofon(g)) { g.requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 9); return; }
        if (!Mowa.jest(g)) { brakModelu(g); return; }
        prob = 0; log("start: " + skad); sluchaj(g, null);
    }

    private static void brakModelu(Glowna g) {
        if (Mowa.pobiera) { pokazCzyn(g, Rozkazy.odp(R.drawable.ic_mik, "Pobieram rozumienie mowy, " + Math.max(0, Mowa.procent) + "%", "Potem działa bez internetu")); return; }
        Rozkazy.Czyn c = Rozkazy.odp(R.drawable.ic_mik, "Pobierz rozumienie mowy", "Raz, 53 MB. Potem działa bez internetu"); c.przycisk = "Pobierz"; c.co = () -> { Mowa.pobierz(g); brakModelu(g); };
        pokazCzyn(g, c);
    }

    private static final String WYBOR_JSON = "{\"polecenia\":[[\"1\",\"\",[\"pierwsza\",\"pierwszy\",\"pierwszą\",\"jeden\",\"numer jeden\",\"najbliższa\",\"pierwsze\"]],[\"2\",\"\",[\"druga\",\"drugi\",\"drugą\",\"dwa\",\"numer dwa\",\"drugie\"]],[\"3\",\"\",[\"trzecia\",\"trzeci\",\"trzecią\",\"trzy\",\"numer trzy\",\"trzecie\"]],[\"nie\",\"\",[\"nie\",\"żadna\",\"żaden\",\"anuluj\",\"nieważne\",\"zamknij\"]]]}";
    private static Polecenia wybor;

    /** doWyboru != null: ekran wyboru zostaje, X5 słucha tylko numeru. */
    private static void sluchaj(Glowna g, Rozkazy.Czyn doWyboru) {
        final int moj = ++nr; final Context c = g.getApplicationContext();
        if (doWyboru == null) { czyn = null; slyszy = ""; ustaw(g, START); }
        Haslo.stop();
        if (Mowa.TEST) return;
        Thread t = new Thread(() -> {
            Integer v = null; Sluch.Wynik w = null; Rozkazy.Czyn gotowy = null;
            try {
                Haslo.oddaj();
                if (moj != nr) return;
                v = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolume").liczba();
                if (v != null && v > 0) {
                    Sterowanie.zapamietaj(c, Sterowanie.usl(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", v));   // gdyby X5 padł w tej chwili, głośność wróci przy starcie
                    PasekGlosnosci.cicho(); Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", 0); Thread.sleep(250);
                }
                Polecenia slownik = null; if (doWyboru != null) { if (wybor == null) wybor = new Polecenia(WYBOR_JSON); slownik = wybor; }
                w = Sluch.sluchaj(c, Motyw.prefs(c).getInt(Sluch.P_ZRODLO, 6), slownik, doWyboru == null ? 70 : 50, new Sluch.Stan() {
                    @Override public void mow() { Mowa.H.post(() -> { if (moj == nr && doWyboru == null) ustaw(g, SLUCHAM); }); }
                    @Override public void poziom(int p) { poziom = p; }
                    @Override public void slysze(String s) { Mowa.H.post(() -> { if (moj == nr && naZywo != null) naZywo.setText(s); }); }
                    @Override public boolean przerwane() { return moj != nr; }
                    @Override public void licze() { Mowa.H.post(() -> { if (moj == nr && doWyboru == null) ustaw(g, LICZE); }); }
                    @Override public Nazwy nazwy(String s) { return doWyboru != null ? null : Polecenia.oDzwonieniu(s) ? Adresy.kontakty : Polecenia.oJezdzie(s) || Polecenia.oTrasie(s) ? Adresy.miejsca : null; }
                });
                poziom = 0;
            } catch (InterruptedException e) { return; } catch (Throwable e) { log("błąd: " + e); }
            finally { poziom = 0; if (v != null && v > 0) { PasekGlosnosci.cicho(); Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", v); Sterowanie.zapomnij(c); } }
            if (moj != nr) return;
            final Sluch.Wynik fw = w;
            if (doWyboru == null) try { gotowy = zrozum(new Rozkazy(g), fw); } catch (Throwable e) { log("błąd: " + e); }
            final Rozkazy.Czyn fg = gotowy;
            Mowa.H.post(() -> { if (moj != nr) return; if (doWyboru != null) numer(g, doWyboru, fw); else if (fg == null) zamknij(g); else pokazCzyn(g, fg); });
        }, "x5-asystent");
        t.start();
    }

    /** Z wyniku słuchania robi to, co pokazać. null = kierowca się wycofał („nieważne”). */
    static Rozkazy.Czyn zrozum(Rozkazy r, Sluch.Wynik w) {
        if (w == null || w.blad != null && !w.blad.isEmpty()) return nieUslyszalem(w == null ? "" : w.blad);
        String t = w.mowa.tekst; Polecenia.Wynik p = w.mowa.polecenie;
        boolean dzwoni = Polecenia.oDzwonieniu(t);
        boolean tajne = dzwoni || Polecenia.prosto(w.opis + " " + t).matches(".*\\b(zadzwon|dzwon|oddzwon|polacz|telefon)\\w*.*");      // któreś słuchanie mogło usłyszeć nazwisko
        log((tajne ? "zadzwoń do…" : "„" + t + "”") + " → " + p + ", ocena " + Math.round(w.mowa.ocena() * 100) + ", odpowiedź po " + w.odpowiedzMs + " ms\n" + (tajne ? w.opis.replaceAll("„[^”]*”", "„…”") : w.opis));
        if (t.isEmpty() || p.id == null) return nieUslyszalem("");
        if (p.id.equals("asystent.nic") && w.mowa.pewny()) return null;
        Rozkazy.Czyn c = null;
        if (w.trasa != null && !dzwoni && (w.trasa.pewna || !w.mowa.pewny() || p.id.startsWith("nawi.do"))) { Rozkazy.Czyn t1 = r.trasa(w.trasa); if (t1 != null) return w.trasa.pewna || t1.odpowiedz ? t1 : pytanie(t1, w.trasa.tekst); }
        if (w.nazwa != null && (dzwoni || Polecenia.oJezdzie(t) || !w.mowa.pewny())) c = dzwoni ? r.osoba(w.nazwa) : r.miejsce(w.nazwa, p, w.mowa.ocena() >= .9);
        if (c == null && w.mowa.pewny()) c = r.dla(p.id, t);
        return c != null ? c : niepewny(r, p, t);
    }

    private static Rozkazy.Czyn nieUslyszalem(String blad) {
        Rozkazy.Czyn c = new Rozkazy.Czyn(); c.niepewny = true; c.tytul = "Nie usłyszałem polecenia"; c.opis = blad.isEmpty() ? "Mów zwyczajnie, na przykład:" : blad;
        c.wybor.add(new Rozkazy.Wybor("Jedź do domu", "", R.drawable.ic_nav, null)); c.wybor.add(new Rozkazy.Wybor("Włącz RMF FM", "", R.drawable.ic_radio, null));
        return c;
    }

    /** Trasa złożona z niepewnych słów: X5 pokazuje, co zrozumiał, i czeka na stuknięcie. */
    private static Rozkazy.Czyn pytanie(Rozkazy.Czyn d, String t) {
        Rozkazy.Czyn c = new Rozkazy.Czyn(); c.niepewny = true; c.tytul = "Dobrze zrozumiałem?"; c.opis = "Usłyszałem „" + t + "”.";
        c.wybor.add(new Rozkazy.Wybor(d.tytul + (d.opis.isEmpty() ? "" : ", " + Rozkazy.male(d.opis)), "", d.ikona, () -> { Glowna g = Glowna.ja; if (g != null) wykonaj(g, d); })); return c;
    }

    private static Rozkazy.Czyn niepewny(Rozkazy r, Polecenia.Wynik p, String t) {
        Rozkazy.Czyn c = new Rozkazy.Czyn(); c.niepewny = true; c.tytul = "Nie jestem pewien. O co chodziło?"; c.opis = "Usłyszałem „" + t + "”.";
        for (String[] x : new String[][] { { p.id, p.nazwa }, { p.id2, p.nazwa2 } }) {
            if (x[0] == null || x[0].startsWith("asystent")) continue;
            final Rozkazy.Czyn d; try { d = r.dla(x[0], t); } catch (Throwable e) { continue; }
            if (d == null) continue;
            c.wybor.add(new Rozkazy.Wybor(d.tytul.isEmpty() ? x[1] : d.tytul, "", d.ikona, () -> { Glowna g = Glowna.ja; if (g == null) return; if (d.odpowiedz || !d.wybor.isEmpty()) pokazCzyn(g, d); else wykonaj(g, d); }));
        }
        return c.wybor.isEmpty() ? nieUslyszalem("") : c;
    }

    private static void numer(Glowna g, Rozkazy.Czyn c, Sluch.Wynik w) {
        if (stan != WYBOR || czyn != c || w == null || w.mowa == null || w.mowa.polecenie.id == null) return;
        String id = w.mowa.polecenie.id; if (w.mowa.pewnoscSlow < .7) return;
        if (id.equals("nie")) { zamknij(g); return; }
        int i = Integer.parseInt(id) - 1; if (i < c.wybor.size()) wybrano(g, c.wybor.get(i));
    }

    // ================================================================== wykonanie
    static void pokazCzyn(Glowna g, Rozkazy.Czyn c) {
        ++nr; czyn = c;
        if (c.niepewny) { ustaw(g, NIEPEWNY); poczekaj(g, 12_000); }
        else if (!c.wybor.isEmpty()) { ustaw(g, WYBOR); poczekaj(g, 20_000); sluchajNumeru(g, c); }
        else if (c.odpowiedz) { ustaw(g, ODPOWIEDZ); poczekaj(g, c.co == null ? 6000 : 9000); }
        else { ustaw(g, USLYSZALEM); final int moj = nr; Mowa.H.postDelayed(() -> { if (moj == nr && stan == USLYSZALEM) wykonaj(g, c); }, ODLICZANIE); }
    }
    private static void sluchajNumeru(Glowna g, Rozkazy.Czyn c) { if (Mowa.jest(g) && Haslo.mikrofon(g)) { sluchaj(g, c); poczekaj(g, 20_000); } }
    private static void poczekaj(Glowna g, int ms) { final int moj = nr; Mowa.H.postDelayed(() -> { if (moj == nr) zamknij(g); }, ms); }

    static void wykonaj(Glowna g, Rozkazy.Czyn c) {
        zamknij(g); log("wykonuję: " + (c.ikona == R.drawable.ic_phone ? "telefon" : c.tytul));
        try {
            if (c.co != null) c.co.run();
            Nawigacja.Wynik po = w -> { if (stan == NIC && (w == null || !w.isEmpty())) odpowiedz(g, w == null ? "Nawigacja tego nie przyjęła" : w); };
            if (c.trasa != null) g.nawi.trasa(c.trasa, c.zapytaj, po); else if (c.przezNawigacje) g.nawi.polecenie(c.zapytaj, po);
        } catch (Throwable t) { log("błąd wykonania: " + t); g.toast("Nie udało się"); }
    }
    static void odpowiedz(Glowna g, String t) { pokazCzyn(g, Rozkazy.odp(R.drawable.ic_nav, t, "")); }

    private static void wybrano(Glowna g, Rozkazy.Wybor w) { zamknij(g); log("wybrane z listy"); if (w.co != null) try { w.co.run(); } catch (Throwable t) { log("błąd wykonania: " + t); g.toast("Nie udało się"); } }

    static void zamknij(Glowna g) { nr++; stan = NIC; czyn = null; zdejmij(); if (g != null) Haslo.sprawdz(g); }
    private static void zdejmij() { if (panel != null && panel.getParent() instanceof FrameLayout) ((FrameLayout) panel.getParent()).removeView(panel); panel = null; fala = null; naZywo = null; }

    /** X5 schodzi z ekranu albo dzwoni telefon: przerwij bez wykonywania. */
    static void przerwij(Glowna g) { if (stan != NIC) zamknij(g); }

    /** Po przebudowie ekranu: te same treści w nowych barwach. */
    static void odswiez(Glowna g) { if (stan != NIC && !(g.m.styl + g.m.ciemny + g.m.kolor).equals(wyglad)) ustaw(g, stan); }

    // ================================================================== panel
    static void ustaw(Glowna g, int s) {
        stan = s; zdejmij();
        Motyw m = g.m; wyglad = m.styl + m.ciemny + m.kolor;
        FrameLayout k = new FrameLayout(g); panel = k;
        Drawable tlo = Ui.karta(m);
        if (!m.styl.equals(StartNowy.CERAMIKA)) tlo = new LayerDrawable(new Drawable[] { Ui.pelne(0xFF000000 | m.bg, OtwarteAplikacje.promien(m.styl), 0, 0), tlo });
        k.setBackground(tlo); k.setClickable(true); k.setTranslationZ(1500);
        if (s <= LICZE) slucham(g, k, s); else if (s == USLYSZALEM) uslyszalem(g, k); else if (s == ODPOWIEDZ) odpowiedz(g, k); else wybierz(g, k);
        View x = okragly(g, R.drawable.ic_x, 76, false); x.setContentDescription("Zamknij"); x.setOnClickListener(v -> zamknij(g));
        Ui.w(k, x, SZER - 96, 20, 76, 76);
        float sk = Math.min(g.root.getWidth() / (float) Styl.W, g.root.getHeight() / (float) Styl.H); if (sk <= 0) sk = 1;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(SZER, WYS, Gravity.TOP | Gravity.START);
        k.setPivotX(0); k.setPivotY(0); k.setScaleX(sk); k.setScaleY(sk);
        lp.leftMargin = Math.round((g.root.getWidth() - Styl.W * sk) / 2 + X * sk); lp.topMargin = Math.round((g.root.getHeight() - Styl.H * sk) / 2 + Y * sk);
        if (g.root.getWidth() == 0) { lp.leftMargin = X; lp.topMargin = Y; }
        g.root.addView(k, lp);
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(k);
    }

    private static TextView napis(Glowna g, String t, float px, int kol, boolean gruby) { return Ui.tekst(g, t, px, kol, gruby ? Ui.J500 : Ui.J400); }

    private static FrameLayout okragly(Glowna g, int ik, int r, boolean akcent) {
        Motyw m = g.m; FrameLayout b = new FrameLayout(g); boolean cer = m.styl.equals(StartNowy.CERAMIKA);
        b.setBackground(cer ? akcent ? Ceramika.owalAkcent(m.ciemny) : Ceramika.owal(m.ciemny) : akcent ? StartNowy.owal(m.akcent, 0, 0) : StartNowy.owal(m.ciemny ? 0x1FFFFFFF : 0x12000000, m.ciemny ? 0x33FFFFFF : 0x24000000, 1));
        int a = Math.round(r * .46f); b.addView(Ui.ikona(g, ik, akcent ? naKole(m) : m.txt, a), new FrameLayout.LayoutParams(a, a, Gravity.CENTER)); StartNowy.nacisk(b); return b;
    }
    /** Ikona na kole w kolorze akcentu: biała albo ciemna, zależnie od jasności akcentu. */
    private static int naKole(Motyw m) { if (m.styl.equals(StartNowy.CERAMIKA)) return 0xFFFFFFFF; int a = m.akcent; double l = .3 * ((a >> 16) & 255) + .59 * ((a >> 8) & 255) + .11 * (a & 255); return l < 150 ? 0xFFFFFFFF : 0xFF17120C; }

    private static void slucham(Glowna g, FrameLayout k, int s) {
        Motyw m = g.m;
        Ui.w(k, okragly(g, R.drawable.ic_mik, 76, true), 28, 20, 76, 76);
        Ui.w(k, napis(g, s == SLUCHAM ? "Słucham" : s == START ? "Chwila…" : "Sprawdzam…", 48, m.txt, true), 128, 26, 420, 64);
        naZywo = napis(g, "", 25, m.sub, false); naZywo.setGravity(Gravity.END | Gravity.CENTER_VERTICAL); naZywo.setSingleLine(true); naZywo.setEllipsize(android.text.TextUtils.TruncateAt.START);
        Ui.w(k, naZywo, 560, 30, 560, 56);
        fala = new Fala(g, m, s); Ui.w(k, fala, 39, 100, 1168, 74);
        Object[][] p = { { R.drawable.ic_nav, "Prowadź do Biedronki" }, { R.drawable.ic_radio, "Włącz Radio ZET" }, { R.drawable.ic_phone, "Zadzwoń do Anny" }, { R.drawable.ic_paliwo, "Najbliższa stacja" } };
        for (int i = 0; i < 4; i++) {
            LinearLayout b = Ui.poziom(g, 14); b.setPadding(18, 0, 10, 0); b.setGravity(Gravity.CENTER_VERTICAL); b.setBackground(Ui.kafel(m));
            b.addView(Ui.ikona(g, (Integer) p[i][0], m.akcent, 28), Ui.lp(28, 28)); b.addView(Ui.auto(napis(g, (String) p[i][1], 22, m.txt, false), 15), Ui.lpW(0, Ui.WRAP, 1));
            Ui.w(k, b, 28 + i * 299, 186, 291, 68);
        }
    }

    private static void uslyszalem(Glowna g, FrameLayout k) {
        Motyw m = g.m; final Rozkazy.Czyn c = czyn; boolean o = !c.opis.isEmpty();
        naglowek(g, k, c, "Usłyszałem", o);
        guzik(g, k, "Nie, powiem jeszcze raz", 28, false, () -> jeszczeRaz(g));
        Odliczanie b = new Odliczanie(g, m, c.przycisk); b.setContentDescription(c.przycisk); b.setOnClickListener(v -> wykonaj(g, c)); StartNowy.nacisk(b);
        Ui.w(k, b, 630, 164, 590, 90);
    }

    private static void odpowiedz(Glowna g, FrameLayout k) {
        final Rozkazy.Czyn c = czyn; naglowek(g, k, c, "", !c.opis.isEmpty());
        guzik(g, k, "Zapytaj o coś innego", 28, false, () -> jeszczeRaz(g));
        if (c.co != null) guzik(g, k, c.przycisk, 630, true, () -> { zamknij(g); c.co.run(); }); else guzik(g, k, "Dzięki", 630, false, () -> zamknij(g));
    }

    private static void jeszczeRaz(Glowna g) { prob++; log("jeszcze raz (" + prob + ")"); if (!Haslo.gotowe(g)) { zacznij(g, "przycisk"); return; } sluchaj(g, null); }

    private static void naglowek(Glowna g, FrameLayout k, Rozkazy.Czyn c, String nad, boolean o) {
        Motyw m = g.m;
        FrameLayout i = new FrameLayout(g); i.setBackground(m.styl.equals(StartNowy.CERAMIKA) ? Ui.kafelAkcent(m) : Ui.pelne(m.akcent, 26, 0, 0));
        i.addView(ikonaCzynu(g, c.ikona, naKole(m), 56), new FrameLayout.LayoutParams(56, 56, Gravity.CENTER));
        Ui.w(k, i, 28, 28, 108, 108);
        boolean n = !nad.isEmpty(); int y = n ? 24 : o ? 34 : 50, w = 960;
        if (n) { Ui.w(k, napis(g, nad, 25, m.sub, false), 164, y, 500, 32); y += o ? 30 : 38; }
        TextView t = napis(g, "", 46, m.txt, true); Ui.dopasuj(t, c.tytul, w, 46, 24, 1); t.setGravity(Gravity.CENTER_VERTICAL); Ui.w(k, t, 162, y, w, 60);
        if (o) { TextView d = napis(g, "", 25, m.sub, false); Ui.dopasuj(d, c.opis, w, 25, 18, 1); Ui.w(k, d, 164, y + 60, w, 36); }
    }
    private static ImageView ikonaCzynu(Glowna g, int res, int kol, int r) {
        return Ui.ikona(g, res, kol, r);
    }

    private static void guzik(Glowna g, FrameLayout k, String t, int x, boolean akcent, Runnable co) {
        Motyw m = g.m; TextView b = napis(g, "", 31, akcent ? m.naAkc : m.txt, true); Ui.dopasuj(b, t, 550, 31, 20, 1); b.setGravity(Gravity.CENTER); b.setBackground(akcent ? Ui.kafelAkcent(m) : Ui.kafel(m));
        b.setOnClickListener(v -> co.run()); StartNowy.nacisk(b); Ui.w(k, b, x, 164, 590, 90);
    }

    private static void wybierz(Glowna g, FrameLayout k) {
        Motyw m = g.m; final Rozkazy.Czyn c = czyn; boolean nie = c.niepewny;
        TextView t = napis(g, "", 40, m.txt, true); Ui.dopasuj(t, c.tytul, 1090, 40, 24, 1); Ui.w(k, t, 30, 20, 1100, 52);
        TextView o = napis(g, "", 23, m.sub, false); Ui.dopasuj(o, c.opis, 1090, 23, 17, 1); Ui.w(k, o, 32, 74, 1100, 32);
        int n = c.wybor.size();
        for (int i = 0; i < 3; i++) {
            final boolean raz = nie && i == n; if (i > n || i == n && !nie) break;
            LinearLayout b = Ui.poziom(g, nie ? 18 : 20); b.setBackground(Ui.kafel(m)); b.setPadding(22, 0, 18, 0); b.setGravity(nie ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
            if (raz) { b.addView(Ui.ikona(g, R.drawable.ic_mik, m.akcent, 42), Ui.lp(42, 42)); TextView r = napis(g, "", 27, m.txt, true); Ui.dopasuj(r, "Powiem jeszcze raz", 270, 27, 18, 2); b.addView(r, Ui.lp(Ui.WRAP, Ui.WRAP)); b.setOnClickListener(v -> jeszczeRaz(g)); StartNowy.nacisk(b); }
            else {
                final Rozkazy.Wybor w = c.wybor.get(i);
                if (nie) { b.addView(Ui.ikona(g, w.ikona, m.akcent, 42), Ui.lp(42, 42)); TextView r = napis(g, "", 27, m.txt, w.co != null); Ui.dopasuj(r, w.co == null ? "„" + w.tytul + "”" : w.tytul, 270, 27, 18, 2); b.addView(r, Ui.lp(Ui.WRAP, Ui.WRAP)); }
                else {
                    TextView l = napis(g, String.valueOf(i + 1), 32, naKole(m), true); l.setGravity(Gravity.CENTER); l.setBackground(m.styl.equals(StartNowy.CERAMIKA) ? Ceramika.owalAkcent(m.ciemny) : StartNowy.owal(m.akcent, 0, 0)); b.addView(l, Ui.lp(64, 64));
                    LinearLayout p = Ui.pion(g, 4); TextView a = napis(g, "", 27, m.txt, true); Ui.dopasuj(a, w.tytul, 260, 27, 18, 2); p.addView(a, Ui.lp(Ui.MATCH, Ui.WRAP));
                    if (!w.opis.isEmpty()) { TextView d = napis(g, "", 22, m.sub, false); Ui.dopasuj(d, w.opis, 260, 22, 16, 2); p.addView(d, Ui.lp(Ui.MATCH, Ui.WRAP)); }
                    b.addView(p, Ui.lpW(0, Ui.WRAP, 1));
                }
                if (w.co != null) { b.setOnClickListener(v -> wybrano(g, w)); StartNowy.nacisk(b); }
            }
            Ui.w(k, b, 28 + i * 400, 116, 392, 138);
        }
    }

    // ================================================================== rysowane
    /** Przycisk, na którym widać uciekające 3 sekundy. */
    private static final class Odliczanie extends View {
        private final Drawable tlo; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), c = new Paint(); private final Path ks = new Path(); private final RectF rk = new RectF(); private final long od = SystemClock.uptimeMillis(); private final String t; private final float r;
        Odliczanie(Glowna g, Motyw m, String t) {
            super(g); this.t = t; tlo = Ui.kafelAkcent(m); r = m.styl.equals(StartNowy.CERAMIKA) ? 20 : m.styl.equals(StartNowy.NASTROJ) ? 26 : m.styl.equals(StartNowy.ZEGARY) ? 14 : 16;
            p.setColor(m.naAkc); p.setTypeface(Ui.J500); p.setTextSize(31); p.setTextAlign(Paint.Align.CENTER);
            double l = .3 * ((m.naAkc >> 16) & 255) + .59 * ((m.naAkc >> 8) & 255) + .11 * (m.naAkc & 255); c.setColor(l > 128 ? 0x40000000 : 0x40FFFFFF);
        }
        @Override protected void onDraw(Canvas k) {
            int w = getWidth(), h = getHeight(); long ms = Math.min(ODLICZANIE, SystemClock.uptimeMillis() - od); float cz = ms / (float) ODLICZANIE;
            tlo.setBounds(0, 0, w, h); tlo.draw(k);
            k.save(); rk.set(1, 1, w - 1, h - 1); ks.reset(); ks.addRoundRect(rk, r, r, Path.Direction.CW); k.clipPath(ks); k.drawRect(0, 0, w * cz, h, c); k.restore();
            float y = h / 2f - (p.ascent() + p.descent()) / 2; String n = t + "  " + Math.max(1, (int) Math.ceil((ODLICZANIE - ms) / 1000.0)); float sz = p.measureText(n); if (sz > w - 40) p.setTextSize(p.getTextSize() * (w - 40) / sz);
            k.drawText(n, w / 2f, y, p);
            if (ms < ODLICZANIE) postInvalidateDelayed(33);
        }
    }

    /** Fala głosu: spokojna, gdy cicho, rośnie z głosem; przy liczeniu przebiega po niej światło. */
    private static final class Fala extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final int s; private final long od = SystemClock.uptimeMillis(); private float v = 0; private static final int N = 97;
        Fala(Glowna g, Motyw m, int s) { super(g); this.s = s; p.setColor(m.akcent); }
        @Override protected void onDraw(Canvas c) {
            float t = (SystemClock.uptimeMillis() - od) / 1000f, w = getWidth(), h = getHeight(); if (Mowa.TEST) { t = 1.3f; v = .8f; } else v += (Math.min(1f, poziom / 2200f) - v) * .35f;
            float moc = s == SLUCHAM ? .12f + .88f * v : .12f; int a0 = p.getColor() & 0xFFFFFF;
            for (int i = 0; i < N; i++) {
                float x = i / (N - 1f), g = (float) Math.exp(-Math.pow((x - .5) / .27, 2)), f = (float) Math.abs(Math.sin(i * .83 + t * 3.1) * Math.cos(i * .31 - t * 2.3));
                float a = g * (.35f + .65f * f) * moc, hh = 6 + (h - 6) * a, j = .3f + .7f * Math.min(1, g * 1.2f * (s == SLUCHAM ? 1 : .5f));
                if (s == LICZE) j = .25f + .75f * (float) Math.exp(-Math.pow((x - (t * .8f % 1.3f - .15f)) / .09, 2));
                p.setColor(Math.round(255 * Math.min(1, j)) << 24 | a0); c.drawRoundRect(x * (w - 6), (h - hh) / 2, x * (w - 6) + 6, (h + hh) / 2, 3, 3, p);
            }
            p.setColor(0xFF000000 | a0);
            if (!Mowa.TEST) postInvalidateDelayed(33);
        }
    }

    // ================================================================== testy
    static FrameLayout widok() { return panel; }
    static Rozkazy.Czyn teraz() { return czyn; }
}
