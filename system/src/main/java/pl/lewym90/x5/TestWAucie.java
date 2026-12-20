package pl.lewym90.x5;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * „Test w aucie” – prowadzi krok po kroku, jeden ekran = jedna rzecz do zrobienia.
 * Sam otwiera aplikacje producenta i sam wraca do X5 System; na końcu pokazuje kod QR do pobrania raportu.
 */
final class TestWAucie {
    // od 1.8.1: jeden przejazd sprawdza wszystko, co nowe (Kalendarz, źródła bez aplikacji producenta, Telefon, nawigacja z pasami,
    // wygląd); kierownica (wyniki znane z 1.3.1, przyciski zostają jak są) tylko z Ustawień → Kierownica → „Sprawdź przyciski”
    static final int K_START = 0, K_ZGODY = 1, K_AUTO = 2, K_KAL = 3, K_ZRODLA = 4, K_TEL = 5, K_NAWI = 6, K_WYGLAD = 7,
            K_KONIEC = 8, K_KIEROWNICA = 9;
    private static final String[] NAZWY = { "Start", "Zgody", "Sprawdzam radio", "Kalendarz", "Źródła muzyki", "Telefon",
            "Nawigacja", "Wygląd", "Raport", "Kierownica" };
    private static final String[][] PRZYCISKI = {
            { "▲", "strzałkę w górę  ▲" }, { "▼", "strzałkę w dół  ▼" }, { "głosowy", "przycisk głosowy" },
            { "R/T", "przycisk R/T" }, { "+", "głośniej  +" }, { "−", "ciszej  −" } };

    private final Glowna g;
    private final boolean tylkoKierownica;
    private final boolean tylkoNawigacja;     // „Sprawdź nawigację” z Ustawień: tylko krok nawigacji i raport
    private int krok;
    private int etap = 0;                      // w krokach z aplikacją: 0 przed, 1 czekamy, 2 po powrocie
    private final Map<String, String> odp = new LinkedHashMap<>();
    private boolean autoGotowe = false, autoTrwa = false, pytanoTelefon = false;
    private long autoStart = 0;
    private int klawNr = 0;
    private final int[] klawKody = new int[PRZYCISKI.length];
    private final String[] klawOpis = new String[PRZYCISKI.length];
    private TextView tvCzas;
    private long nawiStart = 0;
    private long czekamDo = 0;                 // odliczanie „X5 System wróci za … s”
    private String stan = "";                  // kroki Kalendarz / Źródła / Telefon: ekran odświeża się, gdy to się zmieni

    TestWAucie(Glowna g, int krok) {
        this.g = g;
        this.krok = krok;
        this.tylkoKierownica = krok == K_KIEROWNICA;
        this.tylkoNawigacja = krok == K_NAWI;
    }

    // ------------------------------------------------------------------ zdarzenia z Glowna
    boolean chceKlawisze() { return krok == K_KIEROWNICA && klawNr < PRZYCISKI.length; }

    boolean klawisz(KeyEvent e, boolean zUslugi) {
        int k = e.getKeyCode();
        boolean glosnosc = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && klawNr < PRZYCISKI.length) {
            final int nr = klawNr;
            klawKody[nr] = k;
            klawOpis[nr] = KeyEvent.keyCodeToString(k).replace("KEYCODE_", "") + " · kod " + k;
            g.dopiszDiag("KIEROWNICA " + PRZYCISKI[nr][0] + " → " + KeyEvent.keyCodeToString(k) + " (kod " + k + ", scan " + e.getScanCode()
                    + ", " + (zUslugi ? "usługa dostępności – zabrany radiu" : "okno") + ")");
            klawNr++;
            g.h.postDelayed(() -> {
                if (!g.naWierzchu()) {
                    g.dopiszDiag("UWAGA: po przycisku " + PRZYCISKI[nr][0] + " radio otworzyło: " + Klawisze.naEkranie + " – wracam");
                    odp.put("Przycisk " + PRZYCISKI[nr][0] + " otwiera w radiu", Klawisze.naEkranie);
                    g.wrocNaWierzch();
                }
            }, 1500);
            if (klawNr == PRZYCISKI.length) zapiszKlawisze();
            g.h.post(g::zbuduj);
        }
        return !glosnosc;
    }

    void wrocono() { }

    void tik() {
        String st = krok == K_KAL ? g.adresKalendarza().isEmpty() + "|" + (g.wpisy == null ? -1 : g.wpisy.size()) + "|" + g.bladKalendarza
                : krok == K_ZRODLA ? g.zrodla.stan() + "|" + coWidac()
                : krok == K_TEL ? (Telefon.kontakty == null ? -1 : Telefon.kontakty.size()) + "|" + (Telefon.ostatnie == null ? -1 : Telefon.ostatnie.size()) : "";
        if (!st.equals(stan)) { boolean pierwszy = stan.isEmpty(); stan = st; if (!pierwszy) { g.zbuduj(); return; } }
        if (tvCzas == null) return;
        if (krok == K_AUTO) tvCzas.setText("Minęło " + (System.currentTimeMillis() - autoStart) / 1000 + " s  (zwykle około 60 s)");
        else if (czekamDo > 0) tvCzas.setText("X5 System wróci tu za " + Math.max(0, (czekamDo - System.currentTimeMillis() + 999) / 1000) + " s");
    }

    void zgodyTelefonu() { g.h.post(g::zbuduj); }

    void przerwij() {
        g.dopiszDiag("TEST PRZERWANY na kroku: " + NAZWY[krok]);
        if (!tylkoKierownica) {
            g.zakonczNasluch();
            odp.put("Przerwano na kroku", NAZWY[krok]);
            g.zlozRaport(odpowiedzi());
        }
        g.koniecTestu(tylkoKierownica ? "kierownica" : "diagnostyka");
    }

    private void dalej(int nastepny) {
        krok = nastepny; etap = 0; stan = "";
        g.dopiszDiag("── KROK: " + NAZWY[krok] + " ──");
        if (krok == K_KONIEC) {
            g.zakonczNasluch();
            g.zlozRaport(odpowiedzi());
        }
        g.zbuduj();
    }

    private String odpowiedzi() {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : odp.entrySet()) s.append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        return s.toString();
    }

    // ------------------------------------------------------------------ budowa ekranu
    private LinearLayout tresc, dol;

    void buduj() {
        Motyw m = g.m;
        FrameLayout ekran = g.ekran;
        int wszystkie = K_KONIEC;
        // nagłówek: przerwij, nazwa kroku, postęp
        TextView przerwij = Ui.tekst(g, "✕  Przerwij", 19, m.txt, Ui.J400);
        przerwij.setGravity(Gravity.CENTER); przerwij.setBackground(Ui.kafel(m));
        przerwij.setOnClickListener(v -> przerwij());
        Ui.w(ekran, przerwij, 20, 14, 170, 54);
        TextView nag = Ui.tekst(g, tylkoKierownica ? "PRZYCISKI NA KIEROWNICY" : tylkoNawigacja ? "SPRAWDZAM MOJĄ NAWIGACJĘ" : krok == K_START ? "TEST W AUCIE" : "TEST W AUCIE  ·  KROK " + krok + " Z " + wszystkie, 19, m.txt, Ui.J400);
        nag.setLetterSpacing(0.25f);
        Ui.w(ekran, nag, 214, 30, 800, 28);
        if (!tylkoKierownica && !tylkoNawigacja) {
            Ui.w(ekran, Ui.kreska(g, m.ciemny ? 0x24FFFFFF : 0x1A000000), 20, 84, 1240, 4);
            Ui.w(ekran, Ui.kreska(g, m.akcent), 20, 84, Math.round(1240f * krok / wszystkie), 4);
        }
        FrameLayout karta = Ui.w(ekran, new FrameLayout(g), 20, 104, 1240, 596);
        karta.setBackground(Ui.karta(m));
        tresc = Ui.pion(g, 0);
        tresc.setPadding(40, 34, 40, 0);
        karta.addView(tresc, new FrameLayout.LayoutParams(Ui.MATCH, 480));
        dol = Ui.poziom(g, 14);
        dol.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        dol.setPadding(40, 0, 40, 0);
        FrameLayout.LayoutParams ld = new FrameLayout.LayoutParams(Ui.MATCH, 76);
        ld.topMargin = 596 - 76 - 26;
        karta.addView(dol, ld);
        tvCzas = null;
        switch (krok) {
            case K_START: krokStart(); break;
            case K_ZGODY: krokZgody(); break;
            case K_AUTO: krokAuto(); break;
            case K_KIEROWNICA: krokKierownica(); break;
            case K_KAL: krokKalendarz(); break;
            case K_ZRODLA: krokZrodla(); break;
            case K_TEL: krokTelefon(); break;
            case K_NAWI: krokNawigacja(); break;
            case K_WYGLAD: krokWyglad(); break;
            default: krokKoniec();
        }
    }

    // ------------------------------------------------------------------ pomocnicze widoki
    private void tytul(String t) { tresc.addView(Ui.tekst(g, t, 40, g.m.txt, Ui.J500)); }

    private TextView opis(String t, int px) {
        TextView v = Ui.tekst(g, "", px, g.m.sub, Ui.J400);
        v.setSingleLine(false); v.setEllipsize(null); v.setLineSpacing(6, 1);
        v.setText(wyroznij(t));
        tresc.addView(v, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
        return v;
    }

    /** Mała podpowiedź pod instrukcją. */
    private void uwaga(String t) {
        TextView v = Ui.tekst(g, "", 19, g.m.dim, Ui.J400);
        v.setSingleLine(false); v.setEllipsize(null); v.setLineSpacing(4, 1);
        v.setText(wyroznij("ⓘ  " + t));
        tresc.addView(v, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 18, 0, 0));
    }

    /** Ponumerowane kroki: numer w kółku i jedno polecenie w linii; to, co trzeba stuknąć („…”), jest wyróżnione. */
    private void instrukcja(String... linie) { instrukcja(tresc, linie); }

    private void instrukcja(LinearLayout gdzie, String... linie) {
        Motyw m = g.m;
        LinearLayout l = Ui.pion(g, 12);
        for (int i = 0; i < linie.length; i++) {
            LinearLayout w = Ui.poziom(g, 18);
            w.setGravity(Gravity.CENTER_VERTICAL);
            TextView n = Ui.tekst(g, String.valueOf(i + 1), 22, m.ciemny ? 0xFF15120F : 0xFFFFFFFF, Ui.J600);
            n.setGravity(Gravity.CENTER);
            GradientDrawable k = new GradientDrawable();
            k.setShape(GradientDrawable.OVAL); k.setColor(m.akcent);
            n.setBackground(k);
            w.addView(n, Ui.lp(42, 42));
            TextView t = Ui.tekst(g, "", 25, m.txt, Ui.J400);
            t.setSingleLine(false); t.setEllipsize(null); t.setLineSpacing(2, 1);
            t.setText(wyroznij(linie[i]));
            w.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            l.addView(w, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        gdzie.addView(l, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 0));
    }

    /** Ekran „czekaj”: duży napis i odliczanie. */
    private void czekaj(String co) {
        TextView t = Ui.tekst(g, "Czekaj – nic nie dotykaj", 34, g.m.txt, Ui.J500);
        tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 40, 0, 0));
        opis(co, 24);
        tvCzas = Ui.tekst(g, "", 30, g.m.akcent, Ui.J400);
        tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 26, 0, 0));
        tik();
    }

    private static final class Gruby extends MetricAffectingSpan {
        @Override public void updateDrawState(TextPaint p) { p.setTypeface(Ui.J600); }
        @Override public void updateMeasureState(TextPaint p) { p.setTypeface(Ui.J600); }
    }

    /** Tekst w cudzysłowie „…” = przycisk albo napis do znalezienia – pogrubiony, w kolorze motywu. */
    private CharSequence wyroznij(String s) {
        SpannableStringBuilder b = new SpannableStringBuilder(s);
        int i = 0;
        while ((i = s.indexOf('„', i)) >= 0) {
            int j = s.indexOf('”', i + 1);
            if (j < 0) break;
            b.setSpan(new ForegroundColorSpan(g.m.akcent), i, j + 1, 0);
            b.setSpan(new Gruby(), i, j + 1, 0);
            i = j + 1;
        }
        return b;
    }

    private TextView przycisk(LinearLayout gdzie, String t, boolean glowny, Runnable r) {
        Motyw m = g.m;
        TextView b = Ui.tekst(g, glowny ? t + "   →" : t, glowny ? 25 : 20, glowny ? m.naAkc : m.txt, glowny ? Ui.J500 : Ui.J400);   // naAkc: na jasnym przycisku (Nastrój, Szyba, Mapa) ciemny napis
        b.setGravity(Gravity.CENTER);
        b.setPadding(glowny ? 44 : 28, 0, glowny ? 44 : 28, 0);
        b.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
        b.setOnClickListener(v -> r.run());
        gdzie.addView(b, Ui.lp(Ui.WRAP, glowny ? 76 : 64));
        return b;
    }

    /** Pytanie z kilkoma odpowiedziami do stuknięcia; odpowiedź trafia do raportu. */
    private void pytanie(String klucz, String tekst, String... opcje) {
        Motyw m = g.m;
        TextView q = Ui.tekst(g, tekst, 25, m.txt, Ui.J500);
        q.setSingleLine(false);
        tresc.addView(q, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 24, 0, 12));
        LinearLayout r = Ui.poziom(g, 14);
        String wybrana = odp.get(klucz);
        for (String o : opcje) r.addView(odpowiedz(klucz, o, wybrana), Ui.lp(Ui.WRAP, 62));
        tresc.addView(r);
    }

    private TextView odpowiedz(String klucz, String o, String wybrana) {
        Motyw m = g.m;
        boolean akt = o.equals(wybrana);
        TextView c = Ui.tekst(g, (akt ? "✓  " : "") + o, 22, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
        c.setGravity(Gravity.CENTER); c.setPadding(26, 0, 26, 0);
        c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 31, m.akcent, 2) : Ui.pelne(0, 31, m.ciemny ? 0x40FFFFFF : 0x38000000, 2));
        c.setOnClickListener(v -> { odp.put(klucz, o); g.dopiszDiag("ODPOWIEDŹ – " + klucz + ": " + o); g.zbuduj(); });
        return c;
    }

    private void wiersz(String nazwa, String gdzie, boolean ok, Runnable wlacz) {
        Motyw m = g.m;
        LinearLayout w = Ui.poziom(g, 18);
        w.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = Ui.tekst(g, ok ? "✓" : "✕", 30, ok ? 0xFF3DBE87 : 0xFFFF6B5A, Ui.J600);
        st.setGravity(Gravity.CENTER);
        w.addView(st, Ui.lp(40, Ui.WRAP));
        LinearLayout t = Ui.pion(g, 2);
        t.addView(Ui.tekst(g, nazwa, 23, m.txt, Ui.J500));
        t.addView(Ui.tekst(g, gdzie, 17, m.dim, Ui.J400));
        w.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        if (!ok && wlacz != null) przycisk(w, "Włącz", false, wlacz);
        tresc.addView(w, Ui.lpM(Ui.MATCH, 64, 0, 6, 0, 0));
    }

    private String coWidac() {
        if (!g.odt.jest()) return "nic";
        String z = Odtwarzacz.zrodlo(g.odt.pakiet());
        return (z == null ? g.odt.pakiet() : z) + (g.odt.gra() ? " (gra)" : " (pauza)");
    }

    /** Otwiera aplikację, po czasie wraca do X5 System i zapisuje, co było widać. */
    private void otworzIWroc(String nazwa, Runnable otworz, long ms) {
        etap = 1;
        czekamDo = System.currentTimeMillis() + ms;
        g.dopiszDiag(nazwa + ": otwieram");
        otworz.run();
        g.h.postDelayed(() -> g.dopiszDiag(nazwa + ": po 3 s na ekranie " + Klawisze.naEkranie), 3000);
        g.h.postDelayed(() -> {
            g.dopiszDiag(nazwa + ": na ekranie " + Klawisze.naEkranie + "; odtwarzacze:\n" + DiagDodatki.sesje(g) + g.odt.opisWszystkich());
            if (!g.naWierzchu()) g.wrocNaWierzch();
            etap = 2;
            czekamDo = 0;
            g.zbuduj();
            g.h.postDelayed(() -> { if (!g.naWierzchu()) g.dopiszDiag("UWAGA: " + nazwa + " – X5 System nie wrócił sam na ekran"); }, 2500);
        }, ms);
        g.zbuduj();
    }

    // ------------------------------------------------------------------ kroki
    private void krokStart() {
        tytul("Zanim zaczniesz");
        instrukcja(
                "Włącz zapłon. Silnik może być wyłączony.",
                "Połącz iPhone'a z radiem przez Bluetooth – tak jak zwykle.",
                "Włącz w iPhonie „Hotspot” – radio ma z niego internet.",
                "Miej pod ręką iPhone'a z dowolną muzyką.");
        uwaga("Na każdym ekranie jest napisane, co zrobić – po kolei, punkt po punkcie. Przycisk w prawym dolnym rogu zawsze prowadzi dalej. Cały test trwa około 10 minut (z tego 2–3 minuty jazdy z nawigacją).");
        przycisk(dol, "Zaczynamy", true, () -> {
            g.diagLog.setLength(0);
            g.dopiszDiag("=== TEST W AUCIE – X5 System " + BuildConfig.VERSION_NAME + " ===");
            g.startNasluchu();
            dalej(K_ZGODY);
        });
    }

    private void krokZgody() {
        tytul("Zgody dla X5 System");
        boolean dost = Klawisze.dziala, pow = Sluchacz.polaczony, nak = Settings.canDrawOverlays(g);
        boolean tel = g.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                && g.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
                && g.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                && g.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        boolean wszystko = dost && pow && nak && tel;
        LinearLayout r = Ui.poziom(g, 40);
        LinearLayout lewa = Ui.pion(g, 0), prawa = Ui.pion(g, 0);
        if (wszystko) {
            TextView ok = Ui.tekst(g, "✓  Wszystko włączone", 30, 0xFF3DBE87, Ui.J500);
            lewa.addView(ok, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 24, 0, 0));
            instrukcja(lewa, "Stuknij „Dalej” w prawym dolnym rogu.");
        } else {
            instrukcja(lewa,
                    "Stuknij „Włącz” przy czerwonym ✕.",
                    "Na liście stuknij „X5 System”.",
                    "Włącz przełącznik („Zezwól” / „OK”).",
                    "Wróć strzałką „◁” – będzie zielony ✓. Tak samo przy każdym ✕.");
        }
        r.addView(lewa, Ui.lp(600, Ui.WRAP));
        LinearLayout stare = tresc;
        tresc = prawa;
        wiersz("Przyciski na kierownicy", "Ułatwienia dostępu", dost, () -> otworz(Settings.ACTION_ACCESSIBILITY_SETTINGS, false));
        wiersz("Muzyka – co gra", "Dostęp do powiadomień", pow, () -> otworz(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false));
        wiersz("Przycisk powrotu „X5”", "Wyświetlanie nad innymi", nak, () -> otworz(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true));
        wiersz("Telefon i kontakty", "okienka „Zezwól” – kilka razy", tel, this::zapytajTelefon);
        tresc = stare;
        r.addView(prawa, Ui.lpW(0, Ui.WRAP, 1));
        tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
        przycisk(dol, wszystko ? "Dalej" : "Dalej – bez reszty", true, () -> {
            g.dopiszDiag("ZGODY: dostępność=" + Klawisze.dziala + ", powiadomienia=" + Sluchacz.polaczony + ", nakładka=" + Settings.canDrawOverlays(g)
                    + ", telefon=" + (g.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED));
            dalej(K_AUTO);
        });
    }

    private void zapytajTelefon() {
        pytanoTelefon = true;
        g.requestPermissions(new String[] { Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.CALL_PHONE }, 2);
    }

    private void otworz(String akcja, boolean zPakietem) {
        Intent i = new Intent(akcja);
        if (zPakietem) i.setData(android.net.Uri.parse("package:" + g.getPackageName()));
        try { g.startActivity(i); g.dopiszDiag("ZGODY: otwarto " + akcja); }
        catch (Throwable e) { g.dopiszDiag("ZGODY: nie da się otworzyć " + akcja + ": " + e.getClass().getSimpleName()); g.toast("To radio nie pozwala otworzyć tych ustawień"); }
    }

    private void krokAuto() {
        tytul("Sprawdzam radio");
        TextView t = Ui.tekst(g, "Czekaj – nic nie dotykaj", 34, g.m.txt, Ui.J500);
        tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 40, 0, 0));
        opis("X5 System sprawdza teraz radio sam. Gdy skończy, sam przejdzie do następnego kroku.", 24);
        tvCzas = Ui.tekst(g, "", 30, g.m.akcent, Ui.J400);
        tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 26, 0, 0));
        if (autoGotowe) { tvCzas.setText("✓ Gotowe"); przycisk(dol, "Dalej", true, () -> dalej(K_KAL)); return; }
        if (!autoTrwa) {
            autoTrwa = true;
            autoStart = System.currentTimeMillis();
            g.testyAutomatyczne(() -> { autoGotowe = true; autoTrwa = false; if (krok == K_AUTO) dalej(K_KAL); });
        }
        tik();
    }

    private void krokKierownica() {
        Motyw m = g.m;
        tytul("Przyciski na kierownicy");
        if (klawNr < PRZYCISKI.length) {
            LinearLayout r = Ui.poziom(g, 18);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(26, 14, 26, 14);
            r.setBackground(Ui.pelne(m.akcentA(0x1F), 16, m.akcent, 2));
            r.addView(Ui.tekst(g, "Naciśnij teraz na kierownicy:", 25, m.sub, Ui.J400));
            r.addView(Ui.tekst(g, PRZYCISKI[klawNr][1], 38, m.akcent, Ui.J600));
            tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 20, 0, 6));
            uwaga("Naciśnij raz i puść – przy przycisku pojawi się zielony ✓. Nic się nie zmienia? Stuknij „Ten przycisk nie działa”.");
        } else {
            TextView ok = Ui.tekst(g, "✓  Gotowe – przyciski zapamiętane", 30, 0xFF3DBE87, Ui.J500);
            tresc.addView(ok, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 22, 0, 0));
            uwaga("Stuknij „Dalej” w prawym dolnym rogu. Jeśli coś poszło nie tak – „Jeszcze raz”.");
        }
        LinearLayout lista = Ui.pion(g, 0), kol2 = Ui.pion(g, 0), kolumny = Ui.poziom(g, 40);
        kolumny.addView(lista, Ui.lpW(0, Ui.WRAP, 1));
        kolumny.addView(kol2, Ui.lpW(0, Ui.WRAP, 1));
        for (int i = 0; i < PRZYCISKI.length; i++) {
            LinearLayout w = Ui.poziom(g, 0);
            boolean teraz = i == klawNr;
            w.addView(Ui.tekst(g, PRZYCISKI[i][1], 21, teraz ? m.txt : m.sub, teraz ? Ui.J500 : Ui.J400), Ui.lp(270, Ui.WRAP));
            String st = i < klawNr ? (klawOpis[i] == null ? "— nie działa" : "✓  działa") : teraz ? "← teraz" : "";
            w.addView(Ui.tekst(g, st, 21, i < klawNr && klawOpis[i] != null ? 0xFF3DBE87 : teraz ? m.akcent : m.dim, Ui.J400));
            (i < 3 ? lista : kol2).addView(w, Ui.lp(Ui.MATCH, 38));
        }
        tresc.addView(kolumny, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
        if (klawNr < PRZYCISKI.length) {
            przycisk(dol, "Ten przycisk nie działa", false, () -> {
                g.dopiszDiag("KIEROWNICA " + PRZYCISKI[klawNr][0] + " → brak sygnału (pominięty)");
                klawOpis[klawNr] = null; klawKody[klawNr] = 0; klawNr++;
                if (klawNr == PRZYCISKI.length) zapiszKlawisze();
                g.zbuduj();
            });
        } else {
            przycisk(dol, "Jeszcze raz", false, () -> { klawNr = 0; g.zbuduj(); });
            if (tylkoKierownica) przycisk(dol, "Gotowe", true, () -> g.koniecTestu("kierownica"));
            else przycisk(dol, "Dalej", true, () -> dalej(K_KAL));
        }
    }

    private void zapiszKlawisze() {
        SharedPreferences.Editor e = Motyw.prefs(g).edit();
        String[] klucze = { "klaw_gora", "klaw_dol", "klaw_glos" };
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            int k = klawKody[i];
            boolean ok = k > 0 && k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN && k != KeyEvent.KEYCODE_BACK;
            for (int j = 0; j < 3; j++) if (j != i && klawKody[j] == k) ok = false;   // dwa przyciski z tym samym kodem – nie ruszamy
            if (ok) { e.putInt(klucze[i], k); s.append(PRZYCISKI[i][0]).append('=').append(k).append(' '); }
        }
        e.apply();
        String wynik = s.length() == 0 ? "nic nie zmieniono" : s.toString().trim();
        odp.put("Kierownica", wynik + " | wszystkie: " + java.util.Arrays.toString(klawKody));
        g.dopiszDiag("KIEROWNICA zapisano: " + wynik);
    }

    // ------------------------------------------------------------------ Kalendarz (od 1.8.1)
    private void krokKalendarz() {
        Motyw m = g.m;
        tytul("Kalendarz");
        String adres = g.adresKalendarza();
        if (!adres.isEmpty() && g.wpisy != null) {
            List<Dane.Wpis> n = g.nadchodzace();
            TextView ok = Ui.tekst(g, "✓  Kalendarz połączony", 30, 0xFF3DBE87, Ui.J500);
            tresc.addView(ok, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 22, 0, 0));
            opis(n == null || n.isEmpty() ? "Na najbliższe 5 tygodni nie ma żadnych wpisów." : "Najbliższy wpis: " + n.get(0).tytul + " – " + g.kiedy(n.get(0)) + ".  Wszystkich wpisów: " + n.size() + ".", 24);
            instrukcja("Stuknij „Dalej” w prawym dolnym rogu.");
            odp.put("Kalendarz", "połączony, wpisów: " + (n == null ? 0 : n.size()));
            przycisk(dol, "Dalej", true, () -> dalej(K_ZRODLA));
            return;
        }
        LinearLayout r = Ui.poziom(g, 36);
        r.setGravity(Gravity.TOP);
        String ip = Serwer.adres();
        ImageView qr = new ImageView(g);
        if (ip != null) qr.setImageBitmap(g.kodQR("http://" + ip + ":" + Serwer.PORT + "/", 300));
        r.addView(qr, Ui.lpM(300, 300, 0, 22, 0, 0));
        LinearLayout k = Ui.pion(g, 0);
        if (ip == null) instrukcja(k, "Radio nie ma internetu z iPhone'a – włącz w iPhonie „Hotspot” i poczekaj chwilę.");
        else instrukcja(k,
                "Na iPhonie otwórz „Aparat” i nakieruj go na kod obok.",
                "Stuknij żółty napis z adresem, który pojawi się w aparacie.",
                "Na stronie wklej adres kalendarza z czatu z Claude.",
                "Stuknij „Zapisz w radiu” – ten ekran sam się zmieni.");
        if (!adres.isEmpty()) {
            TextView t = Ui.tekst(g, g.bladKalendarza != null ? "Adres zapisany, ale pobieranie nie działa: " + g.bladKalendarza : "Adres zapisany – pobieram plan…", 21,
                    g.bladKalendarza != null ? 0xFFFF6B5A : m.akcent, Ui.J400);
            t.setSingleLine(false); t.setMaxLines(2);
            k.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 18, 0, 0));
        }
        r.addView(k, Ui.lpW(0, Ui.WRAP, 1));
        tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
        przycisk(dol, "Pomiń", false, () -> {
            odp.put("Kalendarz", g.adresKalendarza().isEmpty() ? "niepołączony (pominięte)" : "adres jest, plan się nie pobrał: " + g.bladKalendarza);
            dalej(K_ZRODLA);
        });
    }

    // ------------------------------------------------------------------ Źródła muzyki bez aplikacji producenta (od 1.8.1)
    private void krokZrodla() {
        Motyw m = g.m;
        tytul("Źródła muzyki");
        instrukcja(
                "Na iPhonie włącz dowolną piosenkę. Potem przy każdym źródle stuknij „Włącz”.",
                "Posłuchaj chwilę i zaznacz „Słychać” albo „Cisza”.");
        for (String[] z : Zrodla.LISTA) {
            if (z[1].equals(Odtwarzacz.P_YT) || !g.zrodla.jest(z)) continue;
            LinearLayout w = Ui.poziom(g, 14);
            w.setGravity(Gravity.CENTER_VERTICAL);
            w.addView(Ui.tekst(g, z[0], 24, m.txt, Ui.J500), Ui.lp(150, Ui.WRAP));
            String st = g.zrodla.wynik(z[1]);
            boolean ok = st.startsWith("gra"), zle = st.startsWith("nie");
            TextView tw = Ui.tekst(g, st.isEmpty() ? "jeszcze nie włączane" : st, 18, ok ? 0xFF3DBE87 : zle ? 0xFFFF6B5A : st.isEmpty() ? m.dim : m.akcent, Ui.J400);
            tw.setSingleLine(false); tw.setMaxLines(2);
            w.addView(tw, Ui.lpW(0, Ui.WRAP, 1));
            przycisk(w, "Włącz", false, () -> g.zrodla.wlacz(z)).getLayoutParams().height = 54;
            String klucz = "Źródło " + z[0] + " – słychać";
            String wybrana = odp.get(klucz);
            for (String o : new String[] { "Słychać", "Cisza" }) w.addView(odpowiedz(klucz, o, wybrana), Ui.lp(Ui.WRAP, 54));
            tresc.addView(w, Ui.lpM(Ui.MATCH, 56, 0, 6, 0, 0));
        }
        przycisk(dol, "Dalej", true, () -> {
            for (String[] z : Zrodla.LISTA)
                if (!z[1].equals(Odtwarzacz.P_YT) && g.zrodla.jest(z)) odp.put("Źródło " + z[0] + " – X5", g.zrodla.wynik(z[1]).isEmpty() ? "nie włączane" : g.zrodla.wynik(z[1]));
            odp.put("Źródła – na koniec X5 widział", coWidac());
            dalej(K_TEL);
        });
    }

    // ------------------------------------------------------------------ Telefon (od 1.8.1)
    private void krokTelefon() {
        tytul("Telefon");
        if (!Telefon.zgoda(g) || g.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            instrukcja(
                    "Stuknij „Zezwól” w prawym dolnym rogu.",
                    "W każdym okienku radia stuknij „Zezwól” – kontakty, historia, dzwonienie.");
            uwaga("X5 System czyta kontakty i historię tylko w radiu, nic nie wysyła. W raporcie są same liczby.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Telefon", "bez zgód (pominięte)"); dalej(K_NAWI); });
            przycisk(dol, "Zezwól", true, this::zapytajTelefon);
            return;
        }
        Telefon t = new Telefon(g);
        t.wczytajJesliTrzeba();
        List<Telefon.Kontakt> kon = Telefon.kontakty;
        Boolean pol = t.polaczony();
        opis("X5 System widzi: " + (kon == null ? "wczytuję kontakty…" : kon.size() + " kontaktów") + ", "
                + (Telefon.ostatnie == null ? "…" : Telefon.ostatnie.size() + " połączeń w historii") + ", iPhone "
                + (pol == null ? "– nie wiadomo" : pol ? "połączony" : "NIE jest połączony") + ".", 22);
        ObdBt.Wynik bt = ObdBt.sprawdz(g);   // od 1.10: czy przejściówka OBD po Bluetooth podłączy się obok iPhone'a
        odp.put("Bluetooth dla przejściówki OBD", bt.krotko);
        TextView tb = Ui.tekst(g, "Przejściówka OBD po Bluetooth: " + bt.krotko, 20,
                bt.werdykt == ObdBt.TAK || bt.werdykt == ObdBt.CHYBA ? g.m.akcent : bt.werdykt == ObdBt.NIE ? 0xFFE0533F : g.m.sub, Ui.J400);
        tb.setSingleLine(false); tb.setMaxLines(3);
        tresc.addView(tb, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
        if (kon != null && !kon.isEmpty()) {
            instrukcja(
                    "Stuknij osobę poniżej, do której możesz zadzwonić na próbę (albo pomiń).",
                    "Gdy zacznie dzwonić – rozłącz się na ekranie radia. Wrócisz tu sam.");
            LinearLayout r = Ui.poziom(g, 14);
            List<Telefon.Kontakt> cz = Telefon.czeste(kon, Telefon.ostatnie, 4);
            if (cz.isEmpty()) cz = kon.subList(0, Math.min(4, kon.size()));
            for (Telefon.Kontakt k : cz) {
                TextView b = przycisk(r, k.nazwa, false, () -> {
                    odp.put("Telefon – próbne połączenie", "tak");
                    g.dopiszDiag("TELEFON (test): dzwonię na próbę");
                    t.polacz(k.nazwa, k.numery.get(0).numer);
                });
                b.setSingleLine(true);
            }
            tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 18, 0, 0));
        }
        pytanieWiersz("Telefon – dzwoni przez iPhone'a", "Połączenie poszło przez iPhone'a?", "Tak", "Nie", "Nie dzwoniłem");
        pytanieWiersz("Telefon – kontakty jak w iPhonie", "Kontakty i historia jak w iPhonie?", "Tak", "Nie");
        przycisk(dol, "Dalej", true, () -> {
            odp.put("Telefon – X5 widzi", (Telefon.kontakty == null ? "?" : Telefon.kontakty.size()) + " kontaktów, "
                    + (Telefon.ostatnie == null ? "?" : Telefon.ostatnie.size()) + " połączeń, iPhone połączony: " + t.polaczony());
            dalej(K_NAWI);
        });
    }

    // ------------------------------------------------------------------ Wygląd (od 1.8.1)
    private void krokWyglad() {
        tytul("Wygląd – trzy pytania");
        opis("Wygląd zmienisz zawsze w Ustawieniach → Wygląd – wszystkie zostają.", 22);
        odp.put("Wygląd w czasie testu", g.m.styl + ", motyw " + g.m.tryb + (g.m.ciemny ? " (ciemny)" : " (jasny)"));
        pytanieWiersz("Wygląd na co dzień", "Na co dzień", StartNowy.NAZWY);
        pytanieWiersz("Napisy w jeździe", "Napisy w jeździe", "Czytelne", "Za małe", "Za duże");
        pytanieWiersz("Karta Kalendarza", "Karta Kalendarza", "Otwiera się szybko", "Wolno", "Nie otwierałem");
        przycisk(dol, "Dalej", true, () -> dalej(K_KONIEC));
    }

    /** Przycisk „X5” w mojej nawigacji wrócił do testu. */
    void zNawigacji() {
        if (krok != K_NAWI || etap != 1) return;
        etap = 2;
        long ile = (System.currentTimeMillis() - nawiStart) / 1000;
        g.dopiszDiag("NAWIGACJA (moja): powrót do testu po " + ile + " s; prowadzi " + g.nawi.prowadzi + " – " + g.nawi.krotko());
        odp.put("Moja nawigacja – czas w nawigacji", ile + " s");
        odp.put("Moja nawigacja – X5 widział", g.nawi.prowadzi ? g.nawi.krotko() : "nie prowadziła");
    }

    /** Moja nawigacja: kierowca ustawia cel i jedzie; po powrocie (przycisk „X5”) pytamy o płynność, głos i muzykę. */
    private void krokMojaNawigacja() {
        Motyw m = g.m;
        tytul("Moja nawigacja");
        if (etap == 0) {
            instrukcja(
                    "Stuknij „Otwórz nawigację” w prawym dolnym rogu.",
                    "Wpisz dowolny cel (np. Zamek Lublin), wybierz go i stuknij „Start”.",
                    "Jedź normalnie 2–3 minuty. Niech gra muzyka – posłuchaj, czy nawigacja mówi.",
                    "Stuknij okrągły „X5” w prawym górnym rogu – wrócisz tutaj.");
            uwaga("Nawigacja prowadzi dalej pod spodem. X5 System sam mierzy, jak płynnie działa.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Moja nawigacja", "pominięta"); dalej(tylkoNawigacja ? K_KONIEC : K_WYGLAD); });
            przycisk(dol, "Otwórz nawigację", true, () -> {
                etap = 1;
                nawiStart = System.currentTimeMillis();
                g.dopiszDiag("NAWIGACJA (moja): otwieram; strona " + (g.nawi.gotowa ? "gotowa" : "jeszcze się wczytuje"));
                g.otworzNawigacje();
            });
        } else if (etap == 1) {
            opis("Wróć do nawigacji i ustaw cel – albo, jeśli już jechałeś, stuknij „Dalej”.", 24);
            przycisk(dol, "Wróć do nawigacji", false, g::otworzNawigacje);
            przycisk(dol, "Dalej", true, () -> { zNawigacji(); etap = 2; g.zbuduj(); });
        } else {
            String st = (g.nawi.prowadzi ? "Na Starcie w kafelku: " + g.nawi.krotko() + "." : "Nawigacja teraz nie prowadzi (nie było trasy albo już dojechałeś).")
                    + " Zaznacz odpowiedzi, potem „Dalej”.";
            opis(st, 21);
            pytanieWiersz("Moja nawigacja – płynność", "Mapa w jeździe", "Płynnie", "Tnie się", "Bardzo wolno");
            pytanieWiersz("Moja nawigacja – głos", "Słychać wskazówki?", "Tak", "Nie");
            pytanieWiersz("Moja nawigacja – muzyka", "Muzyka przy wskazówce", "Ścisza się", "Staje", "Nie grała");
            pytanieWiersz("Moja nawigacja – pasy ruchu", "Pasy ruchu na Starcie", "Widać", "Nie było pasów");
            przycisk(dol, "Dalej", true, () -> dalej(tylkoNawigacja ? K_KONIEC : K_WYGLAD));
        }
    }

    /** Pytanie w jednym wierzchu: tekst po lewej, odpowiedzi po prawej (mieszczą się trzy na ekranie). */
    private void pytanieWiersz(String klucz, String tekst, String... opcje) {
        Motyw m = g.m;
        LinearLayout r = Ui.poziom(g, 12);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.tekst(g, tekst, 23, m.txt, Ui.J500), Ui.lpW(0, Ui.WRAP, 1));
        String wybrana = odp.get(klucz);
        for (String o : opcje) r.addView(odpowiedz(klucz, o, wybrana), Ui.lp(Ui.WRAP, 58));
        tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 18, 0, 0));
    }

    /** Nawigacja: otwieramy ją, kierowca ustawia dowolny cel; gdy przyjdą wskazówki, X5 System wraca i pokazuje, co dostał. */
    private void krokNawigacja() {
        if (g.nawiWlasna()) { krokMojaNawigacja(); return; }
        Motyw m = g.m;
        tytul("Nawigacja");
        String pkg = g.nawiPakiet();
        String nazwa = pkg.isEmpty() ? "" : g.nazwaAplikacji(pkg);
        if (pkg.isEmpty()) {
            opis("Na radiu nie ma jeszcze nawigacji OsmAnd.", 25);
            instrukcja(
                    "Stuknij „Zainstaluj OsmAnd” – otworzy się Sklep Play.",
                    "W Sklepie stuknij „Zainstaluj” i poczekaj do końca.",
                    "Wróć do X5 System (okrągły „X5” albo ikona X5 System) – ten ekran sam się zmieni.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Nawigacja", "brak aplikacji"); dalej(K_WYGLAD); });
            przycisk(dol, "Zainstaluj OsmAnd", true, () -> g.sklep("net.osmand"));
            return;
        }
        if (etap == 0) {
            instrukcja(
                    "Stuknij „Otwórz " + nazwa + "” w prawym dolnym rogu.",
                    "W nawigacji wyszukaj dowolny cel, np. Zamek Lublin.",
                    "Wybierz wynik i włącz prowadzenie (jak zawsze: trasa → start).",
                    "Nic więcej nie rób – gdy nawigacja zacznie prowadzić, X5 System sam tu wróci.");
            uwaga("Jeśli po 3 minutach dalej jesteś w nawigacji, stuknij okrągły przycisk „X5”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Nawigacja", "pominięta"); dalej(K_WYGLAD); });
            przycisk(dol, "Otwórz " + nazwa, true, () -> {
                etap = 1;
                nawiStart = System.currentTimeMillis();
                g.dopiszDiag("NAWIGACJA: otwieram " + pkg);
                g.uruchomCicho(pkg);
                czekajNaNawigacje();
                g.zbuduj();
            });
        } else if (etap == 1) {
            opis("Ustaw cel w nawigacji i włącz prowadzenie – X5 System wróci sam. Jeśli wróciłeś tu ręcznie, stuknij przycisk w prawym dolnym rogu.", 24);
            przycisk(dol, "Wróciłem ręcznie – dalej", true, () -> { etap = 2; g.zbuduj(); });
        } else {
            String[] n = Sluchacz.nawigacja;
            if (n == null) {
                opis("X5 System nie dostał z nawigacji żadnych wskazówek (" + nazwa + " ich nie wysyła albo prowadzenie się nie zaczęło).", 22);
            } else {
                opis("Tak będzie to widać na Starcie, w kafelku mapy:", 22);
                LinearLayout pod = Ui.pion(g, 6);
                pod.setPadding(22, 12, 22, 12);
                pod.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
                LinearLayout r = Ui.poziom(g, 14);
                r.setGravity(Gravity.CENTER_VERTICAL);
                ImageView iv = new ImageView(g);
                if (Sluchacz.nawigacjaIkona != null) iv.setImageBitmap(Sluchacz.nawigacjaIkona);
                else { iv.setImageResource(R.drawable.ic_turn); iv.setColorFilter(m.txt); }
                r.addView(iv, Ui.lp(52, 52));
                r.addView(Ui.tekst(g, n[0], 40, m.txt, Ui.J300));
                pod.addView(r);
                if (!n[1].isEmpty()) pod.addView(Ui.tekst(g, n[1], 20, m.sub, Ui.J400));
                if (!n[2].isEmpty()) pod.addView(Ui.tekst(g, n[2], 20, m.akcent, Ui.J400));
                tresc.addView(pod, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 10, 0, 0));
            }
            pytanie("Nawigacja – zgadza się z aplikacją", "Zgadza się z tym, co pokazywała nawigacja?", "Tak", "Nie", "Nic nie było");
            ((LinearLayout.LayoutParams) tresc.getChildAt(tresc.getChildCount() - 2).getLayoutParams()).topMargin = 16;
            uwaga("Po teście zakończ prowadzenie: stuknij mapę na Starcie, potem w nawigacji „Zakończ”.");
            przycisk(dol, "Dalej", true, () -> dalej(K_WYGLAD));
        }
    }

    private void czekajNaNawigacje() {
        g.h.postDelayed(new Runnable() {
            long pierwsza = 0;
            @Override public void run() {
                if (krok != K_NAWI || etap != 1) return;
                long t = System.currentTimeMillis();
                boolean jest = Sluchacz.nawigacja != null && Sluchacz.nawigacjaCzas >= nawiStart;
                if (jest && pierwsza == 0) { pierwsza = t; g.dopiszDiag("NAWIGACJA prowadzi: " + Sluchacz.nawigacjaSurowe); }
                // po pierwszych wskazówkach czekamy 6 s (pierwsza zapowiedź głosowa), najdłużej 3 minuty
                if ((pierwsza > 0 && t - pierwsza > 6000) || t - nawiStart > 180_000) {
                    g.dopiszDiag("NAWIGACJA: " + (pierwsza > 0 ? "ostatnie: " + Sluchacz.nawigacjaSurowe : "brak wskazówek po 3 min") + "; na ekranie " + Klawisze.naEkranie);
                    odp.put("Nawigacja – powiadomienie", Sluchacz.nawigacjaSurowe.isEmpty() ? "brak" : Sluchacz.nawigacjaSurowe);
                    etap = 2;
                    if (!g.naWierzchu()) g.wrocNaWierzch(); else g.zbuduj();
                    return;
                }
                g.h.postDelayed(this, 1000);
            }
        }, 1000);
    }

    private void krokKoniec() {
        Motyw m = g.m;
        if (g.raportKod != null) {   // od 1.10: raport sam poszedł na Serwer X5
            tytul("Gotowe – raport jest na serwerze");
            instrukcja("W czacie z Claude napisz: „raport X5 " + g.raportKod + "”.", "Nic więcej nie musisz robić.");
            przycisk(dol, "Zakończ", true, () -> g.koniecTestu("diagnostyka"));
            return;
        }
        tytul("Gotowe – wyślij mi raport");
        LinearLayout r = Ui.poziom(g, 40);
        r.setGravity(Gravity.TOP);
        String ip = Serwer.adres();
        ImageView qr = new ImageView(g);
        if (ip != null) qr.setImageBitmap(g.kodQR("http://" + ip + ":" + Serwer.PORT + "/", 320));
        r.addView(qr, Ui.lpM(320, 320, 0, 22, 0, 0));
        LinearLayout k = Ui.pion(g, 0);
        if (ip == null) instrukcja(k,
                "Radio nie ma internetu z iPhone'a – włącz w iPhonie „Hotspot”.",
                "Potem wejdź tu: Ustawienia → Diagnostyka → „Pokaż kod do pobrania raportu”.");
        else instrukcja(k,
                "Na iPhonie otwórz „Aparat” i nakieruj go na kod obok.",
                "Stuknij żółty napis z adresem, który pojawi się w aparacie.",
                "Na stronie stuknij „Pobierz raport”, potem „Pobierz”.",
                "W czacie z Claude stuknij „+” → „Pliki” → „Pobrane” → x5-diagnostyka.txt i wyślij.");
        if (Serwer.blad != null) k.addView(Ui.tekst(g, "Strona w radiu nie działa: " + Serwer.blad, 20, 0xFFFF6B5A, Ui.J400));
        r.addView(k, Ui.lpW(0, Ui.WRAP, 1));
        tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
        przycisk(dol, "Zakończ", true, () -> g.koniecTestu("diagnostyka"));
    }
}
