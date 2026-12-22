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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * „Test w aucie” – prowadzi krok po kroku, jeden ekran = jedna rzecz do zrobienia.
 * Sam otwiera aplikacje producenta i sam wraca do X5 System; na końcu pokazuje kod QR do pobrania raportu.
 */
final class TestWAucie {
    // od 1.8.1: jeden przejazd sprawdza wszystko, co nowe (Kalendarz, źródła bez aplikacji producenta, Telefon, nawigacja z pasami,
    // wygląd); kierownica (wyniki znane z 1.3.1, przyciski zostają jak są) tylko z Ustawień → Samochód → „Sprawdź przyciski”
    static final int K_START = 0, K_ZGODY = 1, K_AUTO = 2, K_KAL = 3, K_ZRODLA = 4, K_TEL = 5, K_NAWI = 6, K_WYGLAD = 7,
            K_KONIEC = 8, K_KIEROWNICA = 9;
    // od 1.11.1: „Sprawdź możliwości radia” – osobny test (Ustawienia → Diagnostyka albo Do zrobienia); stan w ustawieniach X5,
    // więc po zaśnięciu albo restarcie radia test wraca w to samo miejsce
    static final int M_START = 10, M_AUTO = 11, M_GASZE = 12, M_TLO = 13, M_GASZE2 = 14, M_WSTECZ = 15, M_SWIATLA = 16, M_KONIEC = 17;
    // od 1.12.1: „Sprawdź przyciski radia” (Ustawienia → System albo Do zrobienia) – jeden ekran, niczego nie zmienia
    static final int K_RADIO = 18;
    // od 1.13: „Co zrobimy sami” – badanie radia pod własne aplikacje (Ustawienia → Diagnostyka albo Do zrobienia);
    // tylko odczyt i obserwacja – X5 niczego w radiu nie zmienia
    static final int B_START = 20, B_AUTO = 21, B_FM = 22, B_DAB = 23, B_BT = 24, B_ZRODLA = 25, B_EQ = 26, B_EKRAN = 27,
            B_MIKRO = 28, B_TEL = 29, B_POJAZD = 30, B_KONIEC = 31;
    // od 1.14: „Sterowanie radiem” – odczyt, jedno polecenie na kilka sekund, powrót (zgoda właściciela 21.12)
    static final int S_START = 40, S_AUTO = 41, S_FM = 42, S_EQ = 43, S_EKRAN = 44, S_APL = 45, S_TEL = 46, S_IPHONE = 47, S_MIKRO = 48, S_KONIEC = 49;
    private static final String[] NAZWY = { "Start", "Zgody", "Sprawdzam radio", "Kalendarz", "Źródła muzyki", "Telefon",
            "Nawigacja", "Wygląd", "Raport", "Kierownica",
            "Możliwości – start", "Sprawdzam radio", "Zgaś i odpal (X5 na ekranie)", "Powrót z tła", "Zgaś i odpal (X5 schowany)",
            "Wsteczny bieg", "Światła, drzwi, kierunkowskaz", "Raport", "Przyciski radia", "–",
            "Co zrobimy sami – start", "Czytam radio", "Radio FM", "DAB+", "Muzyka z iPhone'a", "AUX i AV IN", "Korektor", "Jasność ekranu",
            "Mikrofon", "Telefon", "Auto", "Raport", "–", "–", "–", "–", "–", "–", "–", "–",
            "Sterowanie – start", "Czytam radio", "Radio FM", "Korektor i dźwięk", "Ekran, głośność, wiadomości", "Otwarte aplikacje", "Telefon", "iPhone wygrywa", "Mikrofon i asystent", "Raport" };
    private static final String K2 = "2. Zgaś i odpal (X5 na ekranie)", K3 = "3. X5 wraca sam z tła", K4 = "4. Zgaś i odpal (X5 schowany)";
    private static final String[][] WSTECZ = {
            { "Wsteczny wrzucony", "Wciśnij hamulec i wrzuć „wsteczny” bieg.", "Wrzuciłem" },
            { "Wsteczny wyłączony", "Wróć na „luz” (w automacie na „P”).", "Zrobione" } };
    private static final String[][] SWIATLA = {
            { "Światła włączone", "Włącz światła mijania.", "Zrobione" },
            { "Światła wyłączone", "Wyłącz światła.", "Zrobione" },
            { "Drzwi otwarte", "Otwórz drzwi kierowcy.", "Zrobione" },
            { "Drzwi zamknięte", "Zamknij drzwi kierowcy.", "Zrobione" },
            { "Kierunkowskaz włączony", "Włącz lewy kierunkowskaz.", "Zrobione" },
            { "Kierunkowskaz wyłączony", "Wyłącz kierunkowskaz.", "Zrobione" } };
    private static final String[][] PRZYCISKI = {
            { "▲", "strzałkę w górę  ▲" }, { "▼", "strzałkę w dół  ▼" }, { "głosowy", "przycisk głosowy" },
            { "R/T", "przycisk R/T" }, { "+", "głośniej  +" }, { "−", "ciszej  −" } };

    private final Glowna g;
    private final boolean tylkoKierownica;
    private final boolean tylkoNawigacja;     // „Sprawdź nawigację” z Ustawień: tylko krok nawigacji i raport
    private final boolean mozliwosci;         // „Sprawdź możliwości radia”
    private final boolean tylkoRadio;         // „Sprawdź przyciski radia”
    private final boolean badanie;            // „Co zrobimy sami”
    private final boolean sterowanie;         // „Sterowanie radiem” (od 1.14)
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
        this.mozliwosci = krok >= M_START && krok <= M_KONIEC;
        this.tylkoRadio = krok == K_RADIO;
        this.badanie = krok >= B_START && krok <= B_KONIEC;
        this.sterowanie = krok >= S_START && krok <= S_KONIEC;
        if (tylkoRadio) {
            synchronized (EkranGlowny.PRZYCISKI) { EkranGlowny.PRZYCISKI.clear(); }
            EkranGlowny.sprawdzam = true;
            EkranGlowny.zapisz(g, "── Sprawdzam przyciski radia ──");
        }
        if (mozliwosci && krok > M_START && krok < M_KONIEC && Mozliwosci.trwa(g)) {   // powrót po zaśnięciu / restarcie radia
            etap = Motyw.prefs(g).getInt(Mozliwosci.P_ETAP, 0);
            try {
                org.json.JSONObject j = new org.json.JSONObject(Motyw.prefs(g).getString(Mozliwosci.P_ODP, "{}"));
                for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) { String k = it.next(); odp.put(k, j.getString(k)); }
            } catch (Throwable ignored) { }
            if (krok == M_TLO && etap == 1) etap = 0;
        }
    }

    // ------------------------------------------------------------------ zdarzenia z Glowna
    boolean chceKlawisze() { return ProbyNowe.przejmijGlosnosc || (krok == K_KIEROWNICA && klawNr < PRZYCISKI.length) || krok == K_RADIO; }

    boolean klawisz(KeyEvent e, boolean zUslugi) {
        int k = e.getKeyCode();
        boolean glosnosc = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (ProbyNowe.przejmijGlosnosc) {   // próba własnego paska: głośność z przycisków radia zmienia X5, reszta działa jak zawsze
            if (k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) ProbyNowe.glosnosc(k == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1);
            return true;
        }
        if (krok == K_RADIO) {
            // zapisuje każdy przycisk; głośność działa dalej jak zawsze, reszta nie przełącza niczego w czasie sprawdzania
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                EkranGlowny.przycisk("przycisk: " + nazwaKlawisza(k));
                EkranGlowny.zapisz(g, "PRZYCISK RADIA: " + KeyEvent.keyCodeToString(k) + " (kod " + k + ", scan " + e.getScanCode() + ", "
                        + (zUslugi ? "usługa dostępności" : "okno") + ")");
                g.h.post(g::zbuduj);
            }
            return !glosnosc;
        }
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

    /** Glowna.onPause: w „Przyciskach radia” przycisk otworzył coś radia – X5 wraca po 4 s i zapisuje, co to było. */
    void schowano() {
        if (krok != K_RADIO) return;
        g.h.postDelayed(() -> {
            if (g.naWierzchu() || g.test != this) return;
            String na = Klawisze.naEkranie;
            boolean wiem = Klawisze.dziala && !na.isEmpty() && !na.equals(g.getPackageName());
            EkranGlowny.przycisk(wiem ? krotko(na) + " na ekranie – X5 wrócił" : "X5 zniknął z ekranu – X5 wrócił");
            EkranGlowny.zapisz(g, "PRZYCISKI RADIA: " + (wiem ? "na ekranie " + EkranGlowny.nazwa(g, na) : "X5 schowany (nie wiem, co radio otworzyło)") + " – X5 wraca");
            g.wrocNaWierzch();
        }, 4000);
    }

    private String krotko(String pkg) {
        String n = EkranGlowny.nazwa(g, pkg);
        int i = n.indexOf(" (");
        return i > 0 ? n.substring(0, i) : n;
    }

    private static String nazwaKlawisza(int k) {
        String n;
        switch (k) {
            case KeyEvent.KEYCODE_BACK: n = "Wstecz"; break;
            case KeyEvent.KEYCODE_VOLUME_UP: n = "głośniej"; break;
            case KeyEvent.KEYCODE_VOLUME_DOWN: n = "ciszej"; break;
            case KeyEvent.KEYCODE_VOLUME_MUTE: n = "wycisz"; break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: n = "następny"; break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: n = "poprzedni"; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: n = "graj / pauza"; break;
            case KeyEvent.KEYCODE_CALL: n = "zadzwoń"; break;
            case KeyEvent.KEYCODE_ENDCALL: n = "rozłącz"; break;
            case KeyEvent.KEYCODE_MENU: n = "menu"; break;
            default: n = KeyEvent.keyCodeToString(k).replace("KEYCODE_", "");
        }
        return n + " · kod " + k;
    }

    void wrocono() {
        if (badanie) { bWrocono(); return; }
        if (sterowanie) { if (krok == S_EKRAN || krok == S_MIKRO) g.zbuduj(); return; }
        if (!mozliwosci) return;
        if (krok == M_TLO && etap == 1) tloWrocil();
        if ((krok == M_GASZE || krok == M_GASZE2) && etap == 1 && Mozliwosci.wstalo(g) > 0) { etap = 2; etap2Od = System.currentTimeMillis(); zapiszStan(); }
    }

    void tik() {
        if (mozliwosci) { tikMozliwosci(); return; }
        if (badanie) { bTik(); return; }
        if (sterowanie) { sTik(); return; }
        String st = krok == K_KAL ? g.adresKalendarza().isEmpty() + "|" + (g.wpisy == null ? -1 : g.wpisy.size()) + "|" + g.bladKalendarza
                : krok == K_ZRODLA ? g.zrodla.stan() + "|" + coWidac()
                : krok == K_TEL ? (Telefon.kontakty == null ? -1 : Telefon.kontakty.size()) + "|" + (Telefon.ostatnie == null ? -1 : Telefon.ostatnie.size())
                : krok == K_RADIO ? ostatniPrzycisk() : "";
        if (!st.equals(stan)) { boolean pierwszy = stan.isEmpty(); stan = st; if (!pierwszy) { g.zbuduj(); return; } }
        if (tvCzas == null) return;
        if (krok == K_AUTO) tvCzas.setText("Minęło " + (System.currentTimeMillis() - autoStart) / 1000 + " s  (zwykle około 60 s)");
        else if (czekamDo > 0) tvCzas.setText("X5 System wróci tu za " + Math.max(0, (czekamDo - System.currentTimeMillis() + 999) / 1000) + " s");
    }

    void zgodyTelefonu() { g.h.post(g::zbuduj); }

    private static String ostatniPrzycisk() {
        List<String> l = EkranGlowny.przyciski();
        return l.size() + "|" + (l.isEmpty() ? "" : l.get(l.size() - 1));
    }

    void przerwij() {
        if (tylkoRadio) { koniecPrzyciskow(false, null); return; }
        if (badanie) { bKoniec(true); return; }
        if (sterowanie) { Sterowanie.wrocTeraz(); sKoniec(true); return; }
        if (mozliwosci) {
            if (krok > M_START && krok < M_KONIEC) {
                Mozliwosci.zapisz(g, "TEST PRZERWANY na kroku: " + NAZWY[krok]);
                odp.put("Przerwano na kroku", NAZWY[krok]);
                Mozliwosci.koniec(g);
                g.raportDiag = Mozliwosci.raport(g);
                g.zlozRaport(podsumowanie());
            }
            g.koniecTestu("diagnostyka");
            return;
        }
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
        if (badanie) { bDalej(); return; }
        if (sterowanie) { sDalej(); return; }
        g.dopiszDiag("── KROK: " + NAZWY[krok] + " ──");
        if (mozliwosci) {
            Mozliwosci.zapisz(g, "── KROK: " + NAZWY[krok] + " ──");
            akcWynik = null; czekamDo = 0;
            if (krok == M_KONIEC) {
                Motyw.prefs(g).edit().putLong("moz_zrobione", System.currentTimeMillis()).apply();
                Mozliwosci.koniec(g);
                g.raportDiag = Mozliwosci.raport(g);
                g.zlozRaport(podsumowanie());
            } else zapiszStan();
            g.zbuduj();
            return;
        }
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
        int nr = krok;
        if (mozliwosci) { nr = krok - M_START; wszystkie = M_KONIEC - M_START; }
        if (badanie) { nr = krok - B_START; wszystkie = B_KONIEC - B_START; }
        if (sterowanie) { nr = krok - S_START; wszystkie = S_KONIEC - S_START; }
        TextView nag = Ui.tekst(g, tylkoKierownica ? "PRZYCISKI NA KIEROWNICY" : tylkoRadio ? "PRZYCISKI RADIA"
                : badanie ? (krok == B_START ? "CO ZROBIMY SAMI" : "CO ZROBIMY SAMI  ·  KROK " + nr + " Z " + wszystkie)
                : sterowanie ? (krok == S_START ? "STEROWANIE RADIEM" : "STEROWANIE RADIEM  ·  KROK " + nr + " Z " + wszystkie) : tylkoNawigacja ? "SPRAWDZAM MOJĄ NAWIGACJĘ"
                : mozliwosci ? (krok == M_START ? "MOŻLIWOŚCI RADIA" : "MOŻLIWOŚCI RADIA  ·  KROK " + nr + " Z " + wszystkie)
                : krok == K_START ? "TEST W AUCIE" : "TEST W AUCIE  ·  KROK " + krok + " Z " + wszystkie, 19, m.txt, Ui.J400);
        nag.setLetterSpacing(0.25f);
        Ui.w(ekran, nag, 214, 30, 800, 28);
        if (!tylkoKierownica && !tylkoNawigacja && !tylkoRadio) {
            Ui.w(ekran, Ui.kreska(g, m.ciemny ? 0x24FFFFFF : 0x1A000000), 20, 84, 1240, 4);
            Ui.w(ekran, Ui.kreska(g, m.akcent), 20, 84, Math.round(1240f * nr / wszystkie), 4);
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
            case M_START: krokMStart(); break;
            case M_AUTO: krokMAuto(); break;
            case M_GASZE: krokMGasze(false); break;
            case M_TLO: krokMTlo(); break;
            case M_GASZE2: krokMGasze(true); break;
            case M_WSTECZ: krokAkcje("Wsteczny bieg", WSTECZ, M_SWIATLA, "5. "); break;
            case M_SWIATLA: krokAkcje("Światła, drzwi, kierunkowskaz", SWIATLA, M_KONIEC, "6. "); break;
            case K_RADIO: krokPrzyciskiRadia(); break;
            case B_START: bStart(); break;
            case B_AUTO: bAuto(); break;
            case B_FM: case B_DAB: case B_ZRODLA: case B_EQ: case B_EKRAN: case B_POJAZD: bWizyta(); break;
            case B_BT: bBt(); break;
            case B_MIKRO: bMikro(); break;
            case B_TEL: bTel(); break;
            case B_KONIEC: krokKoniec(); break;
            case S_START: sStart(); break;
            case S_AUTO: sAuto(); break;
            case S_FM: case S_EQ: case S_EKRAN: case S_APL: sProby(); break;
            case S_TEL: bTel(); break;
            case S_IPHONE: sIphone(); break;
            case S_MIKRO: sMikro(); break;
            case S_KONIEC: krokKoniec(); break;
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
        c.setOnClickListener(v -> {
            odp.put(klucz, o); g.dopiszDiag("ODPOWIEDŹ – " + klucz + ": " + o);
            if (sterowanie) Sterowanie.log("  ODPOWIEDŹ – " + klucz + ": " + o);
            if (mozliwosci) { Mozliwosci.zapisz(g, "ODPOWIEDŹ – " + klucz + ": " + o); zapiszStan(); }
            g.zbuduj();
        });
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
            if (tylkoKierownica) przycisk(dol, "Gotowe", true, () -> g.koniecTestu("samochod"));
            else przycisk(dol, "Dalej", true, () -> dalej(K_KAL));
        }
    }

    // ------------------------------------------------------------------ przyciski radia (od 1.12.1)
    private void krokPrzyciskiRadia() {
        Motyw m = g.m;
        tytul("Przyciski radia");
        LinearLayout kolumny = Ui.poziom(g, 40), lewa = Ui.pion(g, 0), prawa = Ui.pion(g, 6);
        kolumny.setGravity(Gravity.TOP);
        kolumny.addView(lewa, Ui.lpW(0, Ui.WRAP, 1));
        kolumny.addView(prawa, Ui.lpW(0, Ui.WRAP, 1));
        instrukcja(lewa,
                "Naciśnij jeden przycisk na radiu (nie na kierownicy).",
                "Po prawej zobaczysz, co zrobił.",
                "Radio otworzyło coś swojego? X5 wróci sam za 4 s.",
                "Tak każdy przycisk po kolei, „domek” na końcu.");
        prawa.addView(Ui.tekst(g, "Co X5 zobaczył", 21, m.sub, Ui.J500), Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 4));
        List<String> l = EkranGlowny.przyciski();
        if (l.isEmpty()) {
            TextView t = Ui.tekst(g, "Na razie nic – naciśnij przycisk na radiu.", 21, m.dim, Ui.J400);
            t.setSingleLine(false); t.setEllipsize(null);
            prawa.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        for (int i = Math.max(0, l.size() - 6); i < l.size(); i++) {
            TextView t = Ui.tekst(g, l.get(i), 21, i == l.size() - 1 ? m.txt : m.sub, i == l.size() - 1 ? Ui.J500 : Ui.J400);
            t.setSingleLine(false); t.setEllipsize(null); t.setMaxLines(2);
            prawa.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        tresc.addView(kolumny, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 0, 0, 0));
        if (l.isEmpty()) przycisk(dol, "Radio nie ma przycisków", false, () -> koniecPrzyciskow(true, "radio nie ma przycisków (kierowca)"));
        else przycisk(dol, "Jeszcze raz", false, () -> { synchronized (EkranGlowny.PRZYCISKI) { EkranGlowny.PRZYCISKI.clear(); } g.zbuduj(); });
        przycisk(dol, "Gotowe", true, () -> koniecPrzyciskow(true, null));
    }

    private void koniecPrzyciskow(boolean gotowe, String uwaga) {
        EkranGlowny.sprawdzam = false;
        List<String> l = EkranGlowny.przyciski();
        StringBuilder w = new StringBuilder();
        if (uwaga != null) w.append(uwaga).append('\n');
        for (String s : l) w.append(s).append('\n');
        SharedPreferences.Editor e = Motyw.prefs(g).edit();
        if (w.length() > 0) e.putString(EkranGlowny.P_PRZ, w.toString());
        if (gotowe && w.length() > 0) e.putLong(EkranGlowny.P_PRZ_ZROBIONE, System.currentTimeMillis());
        e.apply();
        EkranGlowny.zapisz(g, "── Przyciski radia: " + (gotowe ? "gotowe" : "przerwane") + ", wpisów " + l.size() + " ──");
        g.koniecTestu("system");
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

    // ================================================================== CO ZROBIMY SAMI (od 1.13) – tylko odczyt i obserwacja
    private static final class Wiz {
        String tytul, przycisk, pakiet, grupa, klucz, pytanie; String[] linie, opcje; int sek; Runnable otworz; boolean reczne;
        Wiz(String tytul, String przycisk, String pakiet, String grupa, int sek, String... linie) {
            this.tytul = tytul; this.przycisk = przycisk; this.pakiet = pakiet; this.grupa = grupa; this.sek = sek; this.linie = linie;
        }
        Wiz pyt(String klucz, String pytanie, String... opcje) { this.klucz = klucz; this.pytanie = pytanie; this.opcje = opcje; return this; }
    }

    private int bWiz = 0;
    private long bT0 = 0, bOtwarto = 0;
    private Map<String, String> bPrzed;
    private final List<String> bWynik = new java.util.ArrayList<>();
    private String bInfo = null, bInfo2 = null, bStanTik = "";
    private int bZmian = 0, bZdarzen = 0;
    private boolean bLiczy = false;
    private volatile boolean bAutoStart = false, bAutoGotowe = false;
    private long bAutoOd = 0;

    /** Wizyty kroku (FM ma trzy, AUX/AV IN dwie); null = koniec kroku. */
    private Wiz bWizyty(int k, int nr) {
        switch (k) {
            case B_FM:
                if (nr == 0) return new Wiz("Radio FM – włącz stację", "Otwórz radio", "com.imotor.fmam", "fm", 40,
                        "Stuknij „Otwórz radio”.", "Włącz w radiu stację, którą znasz.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 40 s.")
                        .pyt("FM – X5 widzi stację", "Czy niżej widać częstotliwość albo nazwę stacji, która gra?", "Tak", "Nie", "Nie wiem");
                if (nr == 1) return new Wiz("Radio FM – zmień stację", "Otwórz radio", "com.imotor.fmam", "fm", 40,
                        "Stuknij „Otwórz radio”.", "Przełącz na inną stację.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 40 s.")
                        .pyt("FM – X5 widzi zmianę stacji", "Czy niżej widać nową stację?", "Tak", "Nie", "Nie wiem");
                if (nr == 2) return new Wiz("Radio FM – pasmo", "Otwórz radio", "com.imotor.fmam", "fm", 45,
                        "Stuknij „Otwórz radio”.", "Przełącz pasmo na AM, potem z powrotem na tę samą stację FM.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 45 s.")
                        .pyt("FM – pasmo AM i z powrotem", "Udało się przełączyć na AM i z powrotem?", "Tak", "Nie", "Radio nie ma AM");
                return null;
            case B_DAB: return null;   // DAB+ usunięty z X5 (1.14) – krok pomijany
            case B_ZRODLA:
                if (nr == 0) return new Wiz("AUX", "Otwórz AUX", "com.imotor.aux", "zrodla", 20,
                        "Stuknij „Otwórz AUX”.", "Nic nie podłączaj – poczekaj 5 s.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 20 s.");
                if (nr == 1) return new Wiz("AV IN", "Otwórz AV IN", "com.imotor.avin", "zrodla", 20,
                        "Stuknij „Otwórz AV IN”.", "Nic nie podłączaj – poczekaj 5 s.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 20 s.")
                        .pyt("Muzyka wróciła po AUX", "Stuknij „Muzyka z iPhone'a”. Gra znowu?", "Tak", "Nie");
                return null;
            case B_EQ:
                if (nr == 0) { Wiz w = new Wiz("Korektor", "Otwórz korektor", null, null, 45,
                        "Stuknij „Otwórz korektor”.", "Przesuń jeden suwak (np. bas) o 2 kreski w górę, potem z powrotem.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 45 s.");
                    w.otworz = () -> { g.zewnetrzna = true; g.korektor(); }; return w; }
                return null;
            case B_EKRAN:
                if (nr == 0) { Wiz w = new Wiz("Jasność ekranu", "Otwórz ustawienia ekranu", null, "inne", 40,
                        "Stuknij „Otwórz ustawienia ekranu”.", "Przesuń „Jasność” trochę w dół, potem z powrotem.", "Wróć do X5 „domkiem” – albo X5 wróci sam za 40 s.")
                        .pyt("Jasność – suwak Androida działa", "Czy ekran ściemniał przy przesuwaniu?", "Tak", "Nie", "Nie znalazłem suwaka");
                    w.otworz = () -> { try { g.zewnetrzna = true; g.startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } catch (Throwable t) { g.zewnetrzna = false; g.toast("Nie udało się otworzyć"); } };
                    return w; }
                return null;
            case B_POJAZD:
                if (nr == 0) { Wiz w = new Wiz("Auto – drzwi, światła, hamulec", "Zaczynam", null, "auto", 0,
                        "Stuknij „Zaczynam”.", "Otwórz i zamknij drzwi kierowcy.", "Włącz i wyłącz światła mijania.", "Wciśnij i puść hamulec, potem stuknij „Gotowe”.");
                    w.reczne = true; return w; }
                return null;
            default: return null;
        }
    }

    private void bDalej() {
        if (krok == B_DAB) krok = B_BT;   // DAB+ usunięty z X5 (1.14)
        bWiz = 0; bPrzed = null; bWynik.clear(); bInfo = null; bInfo2 = null; bLiczy = false; czekamDo = 0; bOtwarto = 0;
        telStop();
        g.dopiszDiag("── KROK: " + NAZWY[krok] + " ──");
        Badanie.log("\n--- KROK: " + NAZWY[krok] + " ---");
        if (krok == B_KONIEC) { bKoniec(false); return; }
        g.zbuduj();
    }

    private void bNastepna(boolean pomin) {
        Wiz w = bWizyty(krok, bWiz);
        if (pomin && w != null) { odp.put(w.tytul, "pominięte"); Badanie.log("  POMINIĘTE: " + w.tytul); }
        bWiz++; bPrzed = null; bWynik.clear(); bInfo = null; bInfo2 = null; bLiczy = false; czekamDo = 0; bOtwarto = 0; etap = 0;
        if (bWizyty(krok, bWiz) == null) dalej(krok + 1); else g.zbuduj();
    }

    private void bKoniec(boolean przerwane) {
        telStop();
        if (przerwane) { odp.put("Przerwano na kroku", NAZWY[krok]); Badanie.log("\nPRZERWANO na kroku: " + NAZWY[krok]); }
        Badanie.log("\n=== ODPOWIEDZI ===\n" + odpowiedzi());
        Badanie.koniec(g);
        if (!przerwane) Motyw.prefs(g).edit().putLong(Badanie.P_ZROBIONE, System.currentTimeMillis()).apply();
        // jeden plik na wszystko z dzisiejszego wyjazdu: badanie + ekran główny, przyciski radia, start po odpaleniu, kamera, dzwonienie
        StringBuilder r = new StringBuilder(Badanie.raport());
        try { r.append(EkranGlowny.raport(g)); } catch (Throwable t) { r.append("EKRAN GŁÓWNY: ").append(t).append('\n'); }
        try { r.append(PoOdpaleniu.raport(g)); } catch (Throwable t) { r.append("PO ODPALENIU: ").append(t).append('\n'); }
        try { r.append(KameraCofania.raport(g)); } catch (Throwable t) { r.append("KAMERA: ").append(t).append('\n'); }
        try { r.append(Telefon.raport()); } catch (Throwable t) { r.append("DZWONIENIE: ").append(t).append('\n'); }
        g.raportDiag = r.toString();
        g.zlozRaport("=== CO ZROBIMY SAMI – ODPOWIEDZI ===\n" + odpowiedzi());
        if (przerwane) g.koniecTestu("diagnostyka"); else g.zbuduj();
    }

    private void bStart() {
        tytul("Co zrobimy sami – sprawdzamy radio");
        instrukcja(
                "Stań w bezpiecznym miejscu. Silnik pracuje, iPhone połączony z radiem.",
                "Po kolei: radio FM, muzyka z iPhone'a, AUX, korektor, ekran, mikrofon, telefon i auto.",
                "W radiu robisz to, co zwykle – X5 tylko patrzy i czyta, niczego nie zmienia.",
                "Stuknij „Zaczynam”.");
        uwaga("Ok. 20–25 minut. Każdy krok możesz pominąć. Wynik to raport na końcu.");
        przycisk(dol, "Zaczynam", true, () -> { Badanie.start(g); Jazda.start(g); dalej(B_AUTO); });
    }

    private void bAuto() {
        if (!bAutoStart) {
            bAutoStart = true; bAutoOd = System.currentTimeMillis();
            final android.content.Context a = g.getApplicationContext();
            new Thread(() -> { Badanie.automatycznie(a); bAutoGotowe = true; }, "badanie").start();
        }
        if (!bAutoGotowe) {
            tytul("Czekaj – X5 czyta aplikacje radia");
            opis("Zwykle 1–3 minuty. W radiu niczego nie dotykaj.", 24);
            for (String l : Badanie.postep()) {
                TextView t = Ui.auto(Ui.tekst(g, l, 19, g.m.dim, Ui.J400), 13);
                tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
            }
            tvCzas = Ui.tekst(g, "", 26, g.m.akcent, Ui.J400);
            tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 18, 0, 0));
            bTik();
            return;
        }
        tytul("Przeczytane");
        instrukcja(
                "Aplikacje radia przeczytane: " + Badanie.liczbaPakietow + ".",
                "Usługi znalezione w ich kodzie: " + Badanie.liczbaAidl + ".",
                "Usługi producenta, które odpowiadają: " + Badanie.odpowiadaUslug + " z " + Badanie.liczbaUslug + ".");
        uwaga("Szczegóły są w raporcie. Teraz kroki, w których coś robisz w radiu.");
        przycisk(dol, "Dalej", true, () -> dalej(B_FM));
    }

    private void bWizyta() {
        Wiz w = bWizyty(krok, bWiz);
        if (w == null) { dalej(krok + 1); return; }
        if (etap == 0) {
            tytul(w.tytul);
            instrukcja(w.linie);
            przycisk(dol, "Pomiń", false, () -> bNastepna(true));
            przycisk(dol, w.przycisk, true, () -> bOtworz(w));
            return;
        }
        if (etap == 1) {
            if (bLiczy) { czekaj("X5 zapisuje stan radia – zaraz otworzy aplikację."); return; }
            tytul(w.tytul);
            instrukcja(w.linie);
            if (w.reczne) { przycisk(dol, "Gotowe", true, () -> bPo(w)); return; }
            tvCzas = Ui.tekst(g, "", 26, g.m.akcent, Ui.J400);
            tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 18, 0, 0));
            przycisk(dol, "Już wróciłem", true, () -> bPo(w));
            return;
        }
        if (etap == 2) { czekaj("X5 sprawdza, co się zmieniło."); return; }
        tytul(w.tytul);
        String s = bZmian == 0 && bZdarzen == 0 ? "X5 nie zauważył żadnej zmiany." : "X5 zauważył zmian: " + bZmian + ", komunikatów: " + bZdarzen + ". Najważniejsze:";
        opis(s, 22);
        int n = 0;
        for (String l : bWynik) {
            if (n++ >= 5) break;
            TextView t = Ui.auto(Ui.tekst(g, l, 19, g.m.txt, Ui.J400), 12);
            tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
        }
        if (bInfo != null) { TextView t = Ui.auto(Ui.tekst(g, bInfo, 19, g.m.sub, Ui.J400), 12); tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0)); }
        if (w.klucz != null) pytanie(w.klucz, w.pytanie, w.opcje);
        if (krok == B_ZRODLA && bWiz == 1) przycisk(dol, "Muzyka z iPhone'a", false, () -> { g.zrodla.wlacz(Zrodla.LISTA[0]); Badanie.log("  X5 włącza z powrotem muzykę z iPhone'a"); });
        przycisk(dol, "Dalej", true, () -> bNastepna(false));
    }

    private void bOtworz(Wiz w) {
        etap = 1; bLiczy = true; bT0 = System.currentTimeMillis(); bOtwarto = 0;
        Badanie.log("\n  ▶ " + w.tytul);
        g.zbuduj();
        final android.content.Context a = g.getApplicationContext();
        final int k = krok, nr = bWiz;
        new Thread(() -> {
            Map<String, String> m = Badanie.migawka(a, w.grupa);
            g.h.post(() -> {
                if (g.test != this || krok != k || bWiz != nr) return;
                bPrzed = m; bLiczy = false;
                if (w.reczne) { g.zbuduj(); return; }
                boolean ok = true;
                if (w.otworz != null) w.otworz.run(); else ok = g.uruchomCicho(w.pakiet);
                if (!ok) { bInfo = "Nie udało się otworzyć " + w.pakiet; Badanie.log("  " + bInfo); etap = 3; g.zbuduj(); return; }
                bOtwarto = System.currentTimeMillis();
                czekamDo = bOtwarto + w.sek * 1000L;
                g.zbuduj();
                g.h.postDelayed(() -> { if (g.test == this && krok == k && bWiz == nr && etap == 1 && !g.naWierzchu()) g.wrocNaWierzch(); }, w.sek * 1000L);
            });
        }, "badanie-przed").start();
    }

    private void bWrocono() {
        if (krok == B_TEL) return;
        Wiz w = bWizyty(krok, bWiz);
        if (w != null && etap == 1 && !bLiczy && bOtwarto > 0 && System.currentTimeMillis() - bOtwarto > 1500) bPo(w);
    }

    private void bPo(Wiz w) {
        etap = 2; bOtwarto = 0; czekamDo = 0;
        g.zbuduj();
        final android.content.Context a = g.getApplicationContext();
        final int k = krok, nr = bWiz;
        final Map<String, String> przed = bPrzed == null ? new java.util.TreeMap<>() : bPrzed;
        final long t0 = bT0;
        new Thread(() -> {
            Map<String, String> po = Badanie.migawka(a, w.grupa);
            List<String> r = Badanie.roznice(przed, po);
            List<Mozliwosci.Zdarzenie> z = Mozliwosci.zdarzeniaOd(t0);
            String info = null;
            Badanie.log("  ZMIANY (" + r.size() + "):");
            for (String x : r) Badanie.log("    " + x);
            Badanie.log("  ZDARZENIA (" + z.size() + "):");
            for (Mozliwosci.Zdarzenie x : z) Badanie.log("    " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date(x.t)) + "  " + x.opis);
            List<String> ekran = new java.util.ArrayList<>();
            for (int faza = 0; faza < 4; faza++) for (String x : r) {
                int f = x.startsWith("sesja/") ? 1 : x.startsWith("dźwięk/") ? 2 : x.startsWith("ust/") ? 3 : 0;
                if (f == faza) ekran.add(Badanie.naEkran(x));
            }
            for (Mozliwosci.Zdarzenie x : z) if (x.opis.startsWith("KOMUNIKAT") || x.opis.startsWith("USŁUGA")) ekran.add(Mozliwosci.naEkran(x.opis));
            final String inf = info;
            g.h.post(() -> {
                if (g.test != this || krok != k || bWiz != nr) return;
                bWynik.clear(); bWynik.addAll(ekran); bZmian = r.size(); bZdarzen = z.size(); bInfo = inf;
                etap = 3; g.zbuduj();
            });
        }, "badanie-po").start();
    }

    private void bBt() {
        if (etap == 0) {
            tytul("Muzyka z iPhone'a");
            instrukcja("Włącz muzykę na iPhonie – ma grać przez radio.", "Stuknij „Sprawdź”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Muzyka z iPhone'a", "pominięte"); dalej(B_ZRODLA); });
            przycisk(dol, "Sprawdź", true, () -> {
                etap = 1; g.zbuduj();
                final android.content.Context a = g.getApplicationContext();
                new Thread(() -> {
                    String l = Badanie.przegladaj(a, new android.content.ComponentName("com.android.bluetooth", "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService"), 15_000);
                    Map<String, String> s = Badanie.sesje(a);
                    StringBuilder m = new StringBuilder();
                    for (Map.Entry<String, String> e : s.entrySet()) if (e.getKey().startsWith("sesja/com.android.bluetooth")) { m.append(e.getKey().substring(28)).append(" = ").append(e.getValue()).append('\n'); }
                    Badanie.log("  ODTWARZACZ iPhone'a:\n    " + m.toString().trim().replace("\n", "\n    "));
                    final String info = l, met = m.toString();
                    g.h.post(() -> { if (g.test != this || krok != B_BT) return; bInfo = info; bInfo2 = met; etap = 2; g.zbuduj(); });
                }, "badanie-bt").start();
            });
            return;
        }
        if (etap == 1) { czekaj("X5 przegląda Twoją muzykę na iPhonie (do 15 s)."); return; }
        tytul("Muzyka z iPhone'a");
        int n = 0;
        for (String l : (bInfo == null ? "" : bInfo).split("\n")) {
            if (l.trim().isEmpty() || n++ >= 4) continue;
            tresc.addView(Ui.auto(Ui.tekst(g, l.trim(), 19, g.m.txt, Ui.J400), 12), Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
        }
        boolean okl = bInfo2 != null && bInfo2.contains("(obraz");
        opis("Okładka z iPhone'a: " + (okl ? "jest" : "brak") + (bInfo2 != null && bInfo2.contains("TITLE") ? ", tytuł: jest" : ""), 20);
        pytanie("Muzyka z iPhone'a grała", "Czy grała muzyka z iPhone'a?", "Tak", "Nie");
        przycisk(dol, "Dalej", true, () -> dalej(B_ZRODLA));
    }

    private void bMikro() {
        if (g.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            tytul("Mikrofon");
            instrukcja("Stuknij „Zezwól”.", "Android zapyta o mikrofon – wybierz „Zezwól”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Mikrofon", "pominięty"); dalej(B_TEL); });
            przycisk(dol, "Zezwól", true, () -> g.requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 11));
            return;
        }
        switch (etap) {
            case 0:
                tytul("Mikrofon – nagranie");
                instrukcja("Stuknij „Nagraj”.", "Powiedz głośno: „raz, dwa, trzy, cztery”.", "X5 od razu odtworzy nagranie – posłuchaj.");
                przycisk(dol, "Pomiń", false, () -> { odp.put("Mikrofon", "pominięty"); dalej(B_TEL); });
                przycisk(dol, "Nagraj", true, () -> {
                    etap = 1; g.zbuduj();
                    final android.content.Context a = g.getApplicationContext();
                    new Thread(() -> {
                        String w = Badanie.nagraj(a, 4000);
                        g.h.post(() -> { if (g.test != this || krok != B_MIKRO) return; bInfo = w; Badanie.odtworz(); etap = 2; g.zbuduj(); });
                    }, "badanie-mikro").start();
                });
                return;
            case 1:
                tytul("Mów teraz: „raz, dwa, trzy, cztery”");
                tvCzas = Ui.tekst(g, "", 30, g.m.akcent, Ui.J400);
                tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 30, 0, 0));
                bTik();
                return;
            case 2:
                tytul("Mikrofon – nagranie");
                opis(bInfo == null ? "" : bInfo, 21);
                pytanie("Mikrofon – słychać nagranie", "Słychać było nagranie?", "Tak", "Cicho", "Nie");
                przycisk(dol, "Odtwórz jeszcze raz", false, Badanie::odtworz);
                przycisk(dol, "Dalej", true, () -> { etap = 3; g.zbuduj(); });
                return;
            case 3:
                tytul("Mikrofon – rozpoznawanie mowy");
                instrukcja("Stuknij „Słuchaj”.", "Powiedz: „Jedziemy do domu”.");
                przycisk(dol, "Pomiń", false, () -> { odp.put("Mowa", "pominięta"); dalej(B_TEL); });
                przycisk(dol, "Słuchaj", true, () -> {
                    etap = 4; g.zbuduj();
                    Badanie.sluchajMowy(g, t -> g.h.post(() -> { if (g.test != this || krok != B_MIKRO) return; bInfo2 = t; etap = 5; g.zbuduj(); }));
                });
                return;
            case 4:
                tytul("Mów teraz: „Jedziemy do domu”");
                tvCzas = Ui.tekst(g, "", 30, g.m.akcent, Ui.J400);
                tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 30, 0, 0));
                bTik();
                return;
            default:
                tytul("X5 usłyszał:");
                TextView t = Ui.auto(Ui.tekst(g, "„" + (bInfo2 == null ? "" : bInfo2) + "”", 34, g.m.txt, Ui.J500), 16);
                tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
                pytanie("Mowa – X5 zrozumiał", "Czy X5 dobrze zrozumiał?", "Tak", "Częściowo", "Nie");
                pytanie("Mowa – PODOFO się wtrącił", "Czy asystent radia (PODOFO) się odezwał?", "Tak", "Nie");
                przycisk(dol, "Jeszcze raz", false, () -> { etap = 3; g.zbuduj(); });
                przycisk(dol, "Dalej", true, () -> { Badanie.koniecMowy(); dalej(B_TEL); });
        }
    }

    // ------------------------------------------------------------------ telefon: odbieranie i rozłączanie przez X5
    private android.view.View telOkno;
    private boolean telDzwoni = false, telRozmowa = false;
    private long telDo = 0;
    private final Runnable telTik = new Runnable() {
        @Override public void run() {
            if (g.test != TestWAucie.this || krok != B_TEL && krok != S_TEL) { telStop(); return; }
            int st = Badanie.stanTelefonu(g);
            long t = System.currentTimeMillis();
            if (st > 0 && !telDzwoni) {
                telDzwoni = true;
                if (st == 1) telRozmowa = true;
                Badanie.log("  DZWONI – na ekranie: " + EkranGlowny.nazwa(g, Klawisze.naEkranie));
                if (krok == S_TEL) Sterowanie.log("  " + Sterowanie.czas() + "  DZWONI – na ekranie: " + EkranGlowny.nazwa(g, Klawisze.naEkranie));
                telPokaz(telRozmowa);
                if (krok == S_TEL) telKto();
            } else if (st == 1 && telDzwoni && !telRozmowa) {
                telRozmowa = true;
                Badanie.log("  ROZMOWA trwa – na ekranie: " + EkranGlowny.nazwa(g, Klawisze.naEkranie));
                if (krok == S_TEL) Sterowanie.log("  " + Sterowanie.czas() + "  ROZMOWA trwa");
                telPokaz(true);
                if (krok == S_TEL) telKto();
            } else if (st == 0 && telDzwoni) {
                Badanie.log("  KONIEC połączenia");
                if (krok == S_TEL) Sterowanie.log("  " + Sterowanie.czas() + "  KONIEC połączenia");
                if (krok == S_TEL) { final android.content.Context a = g.getApplicationContext(); g.h.postDelayed(() -> new Thread(() -> Sterowanie.poRozmowie(a)).start(), 3000); }
                telStop(); etap = 2; g.wrocNaWierzch(); g.zbuduj(); return;
            }
            if (t > telDo) { Badanie.log("  nikt nie zadzwonił w 3 min"); telStop(); etap = 2; g.zbuduj(); return; }
            g.h.postDelayed(this, 300);
        }
    };

    private void telPokaz(boolean rozmowa) {
        telUsun();
        if (!Settings.canDrawOverlays(g)) { Badanie.log("  brak zgody na nakładkę – przycisków X5 nie będzie"); return; }
        try {
            android.content.Context a = g.getApplicationContext();
            android.view.WindowManager wm = (android.view.WindowManager) a.getSystemService(android.content.Context.WINDOW_SERVICE);
            LinearLayout r = Ui.poziom(a, 24);
            android.view.View okno = r;
            if (krok == S_TEL) { telPelny(a, wm, rozmowa); return; }   // od 1.14.2: cały ekran, jak w przyszłym ekranie połączenia
            {
                r.setPadding(24, 18, 24, 18);
                r.setBackground(Ui.pelne(0xF0141618, 26, 0x40FFFFFF, 2));
            }
            if (!rozmowa) {
                r.addView(telPrzycisk(a, "Odbierz (X5)", 0xFF2FA66A, () -> { Badanie.log("  stuknięto Odbierz → " + Badanie.odbierz(g)); }), Ui.lp(300, 96));
                r.addView(telPrzycisk(a, "Odrzuć (X5)", 0xFFD9453A, () -> { Badanie.log("  stuknięto Odrzuć → " + Badanie.rozlaczRozmowe(g)); }), Ui.lp(300, 96));
            } else r.addView(telPrzycisk(a, "Rozłącz (X5)", 0xFFD9453A, () -> { Badanie.log("  stuknięto Rozłącz → " + Badanie.rozlaczRozmowe(g)); }), Ui.lp(360, 96));
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = 24;
            wm.addView(okno, lp);
            telOkno = okno;
            Badanie.log("  przyciski X5 na ekranie (" + (rozmowa ? "Rozłącz" : "Odbierz / Odrzuć") + ")");
        } catch (Throwable t) { Badanie.log("  nakładka: " + t); }
    }

    /** Próbny ekran połączenia na cały ekran (test „Sterowanie radiem”): czy przykryje fabryczne okno i czy wszystko działa. */
    private void telPelny(android.content.Context a, android.view.WindowManager wm, boolean rozmowa) {
        LinearLayout k = Ui.pion(a, 0);
        k.setPadding(40, 40, 40, 36);
        k.setBackgroundColor(0xFF191715);
        LinearLayout gora = Ui.poziom(a, 20);
        gora.setGravity(Gravity.CENTER_VERTICAL);
        sTelKto = Ui.auto(Ui.tekst(a, (rozmowa ? "Rozmowa: " : "Dzwoni: ") + "sprawdzam kto…", 46, 0xFFFFFFFF, Ui.J600), 24);
        gora.addView(sTelKto, Ui.lpW(0, Ui.WRAP, 1));
        gora.addView(telPrzycisk(a, "Schowaj X5", 0xFF3A3633, () -> { Sterowanie.log("  schowano ekran X5"); telUsun(); }), Ui.lp(230, 76));
        k.addView(gora, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView o = Ui.tekst(a, rozmowa ? "Sprawdź po kolei i pytaj rozmówcę, co słyszał." : "Próbny ekran X5. Czy widać spod niego okno radia?", 24, 0xB3FFFFFF, Ui.J400);
        k.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
        k.addView(new android.view.View(a), Ui.lpW(Ui.MATCH, 0, 1));
        if (rozmowa) {
            LinearLayout r = Ui.poziom(a, 16);
            r.addView(telPrzycisk(a, "Wycisz mnie 3 s", 0xFF3A4A66, () -> telWTle("WYCISZENIE", () -> Sterowanie.wyciszMnie(a))), Ui.lpW(0, 130, 1));
            r.addView(telPrzycisk(a, "Głośniej 3 s", 0xFF3A4A66, () -> telWTle("GŁOŚNIEJ ROZMOWA", () -> Sterowanie.glosniejRozmowa(a))), Ui.lpW(0, 130, 1));
            r.addView(telPrzycisk(a, "Na telefon 8 s", 0xFF3A4A66, () -> telWTle("NA TELEFON", ProbyNowe::naTelefon)), Ui.lpW(0, 130, 1));
            r.addView(telPrzycisk(a, "Klawisze 1 2 3", 0xFF3A4A66, () -> telWTle("KLAWISZE", ProbyNowe::klawisze)), Ui.lpW(0, 130, 1));
            k.addView(r, Ui.lp(Ui.MATCH, 130));
        }
        LinearLayout d = Ui.poziom(a, 20);
        if (rozmowa) d.addView(telPrzycisk(a, "Rozłącz", 0xFFB93A33, () -> Badanie.log("  stuknięto Rozłącz → " + Badanie.rozlaczRozmowe(g))), Ui.lpW(0, 170, 1));
        else {
            d.addView(telPrzycisk(a, "Odrzuć", 0xFFB93A33, () -> Badanie.log("  stuknięto Odrzuć → " + Badanie.rozlaczRozmowe(g))), Ui.lpW(0, 210, 1));
            d.addView(telPrzycisk(a, "Odbierz", 0xFF2F8F57, () -> Badanie.log("  stuknięto Odbierz → " + Badanie.odbierz(g))), Ui.lpW(0, 210, 1));
        }
        k.addView(d, Ui.lpM(Ui.MATCH, rozmowa ? 170 : 210, 0, 20, 0, 0));
        android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(1280, 720,
                android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, android.graphics.PixelFormat.OPAQUE);
        lp.gravity = Gravity.TOP | Gravity.START;
        wm.addView(k, lp);
        telOkno = k;
        Sterowanie.log("  ekran połączenia X5 na całym ekranie (" + (rozmowa ? "rozmowa" : "dzwoni") + ")");
        new Thread(() -> { try { Thread.sleep(1500); } catch (InterruptedException e) { return; } ProbyNowe.opiszOkno(); }, "ster-okno").start();
    }

    private volatile boolean telZajete = false;
    private void telWTle(String co, java.util.concurrent.Callable<String> z) {
        if (telZajete) return;   // jedna rzecz naraz
        telZajete = true;
        new Thread(() -> { String w; try { w = z.call(); } catch (Throwable t) { w = "błąd: " + t; } Sterowanie.log("  " + Sterowanie.czas() + "  " + co + ": " + w); telZajete = false; }, "ster-tel").start();
    }

    /** Kto dzwoni (w tle) – na nakładkę. */
    private void telKto() {
        final android.content.Context a = g.getApplicationContext();
        final boolean rozm = telRozmowa;
        new Thread(() -> {
            String k = null;   // numer potrafi przyjść chwilę po dzwonku – pytamy kilka razy
            for (int i = 0; i < 6 && k == null && g.test == this; i++) { if (i > 0) try { Thread.sleep(700); } catch (InterruptedException e) { return; } k = Sterowanie.ktoDzwoni(a); }
            final String kto = k;
            g.h.post(() -> { if (sTelKto != null) sTelKto.setText((rozm ? "Rozmowa: " : "Dzwoni: ") + (kto == null ? "X5 nie wie kto" : kto)); });
        }, "ster-kto").start();
    }

    private TextView telPrzycisk(android.content.Context a, String t, int kolor, Runnable r) {
        TextView v = Ui.tekst(a, t, 28, 0xFFFFFFFF, Ui.J600);
        v.setSingleLine(false);
        v.setGravity(Gravity.CENTER);
        v.setBackground(Ui.pelne(kolor, 22, 0, 0));
        v.setOnClickListener(x -> r.run());
        return v;
    }

    private void telUsun() {
        if (telOkno == null) return;
        try { ((android.view.WindowManager) g.getApplicationContext().getSystemService(android.content.Context.WINDOW_SERVICE)).removeView(telOkno); } catch (Throwable ignored) { }
        telOkno = null;
    }

    private void telStop() { g.h.removeCallbacks(telTik); telUsun(); }

    private void bTel() {
        final int nast = krok == S_TEL ? S_IPHONE : B_POJAZD;
        final String[] potrzebne = krok == S_TEL
                ? new String[] { Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS }
                : new String[] { Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE };
        boolean zgody = true;
        for (String z : potrzebne) zgody &= g.checkSelfPermission(z) == PackageManager.PERMISSION_GRANTED;
        if (!zgody) {
            tytul("Telefon – odbieranie przez X5");
            instrukcja("Stuknij „Zezwól”.", "Android zapyta o połączenia telefoniczne – wybierz „Zezwól”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Telefon", "pominięty"); dalej(nast); });
            przycisk(dol, "Zezwól", true, () -> g.requestPermissions(potrzebne, 12));
            return;
        }
        if (etap == 0) {
            tytul("Telefon – odbieranie przez X5");
            if (krok == S_TEL) instrukcja("Poproś kogoś, żeby do Ciebie zadzwonił, i stuknij „Czekam na telefon”.",
                    "Gdy zadzwoni – NIE odbieraj na iPhonie. X5 zakryje cały ekran i pokaże, kto dzwoni. Stuknij „Odbierz”.",
                    "W rozmowie stukaj po kolei 4 niebieskie przyciski i za każdym razem pytaj rozmówcę, co słyszał.",
                    "Na koniec „Rozłącz”. Coś nie działa? „Schowaj X5” pokaże okno radia.");
            else instrukcja("Poproś kogoś, żeby do Ciebie zadzwonił, i stuknij „Czekam na telefon”.",
                    "Gdy zadzwoni – NIE odbieraj na iPhonie. U góry radia pojawią się przyciski X5.",
                    "Stuknij „Odbierz (X5)”, powiedz kilka słów, potem „Rozłącz (X5)”.");
            uwaga("Nie masz kogo poprosić? Stuknij „Pomiń”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Telefon", "pominięty"); dalej(nast); });
            przycisk(dol, "Czekam na telefon", true, () -> {
                etap = 1; telDzwoni = false; telRozmowa = false; telDo = System.currentTimeMillis() + 180_000; Sterowanie.numer = null;
                Badanie.log("  czekam na telefon (do 3 min)");
                g.h.removeCallbacks(telTik); g.h.post(telTik); g.zbuduj();
            });
            return;
        }
        if (etap == 1) {
            tytul("Czekam na telefon…");
            opis(krok == S_TEL ? "Gdy zadzwoni, X5 zakryje cały ekran. Nie odbieraj na iPhonie." : "Gdy zadzwoni, u góry radia pojawią się przyciski X5. Nie odbieraj na iPhonie.", 24);
            tvCzas = Ui.tekst(g, "", 26, g.m.akcent, Ui.J400);
            tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 18, 0, 0));
            przycisk(dol, "Pomiń", false, () -> { telStop(); odp.put("Telefon", "pominięty"); dalej(nast); });
            bTik();
            return;
        }
        if (krok == S_TEL && etap == 2) {
            tytul("Telefon – jak poszło?");
            opis(telDzwoni ? "X5 widział dzwonienie" + (telRozmowa ? " i rozmowę." : ", rozmowy nie.") : "X5 nie widział dzwonienia.", 22);
            pytanie("Telefon – X5 pokazał kto dzwoni", "X5 pokazał, kto dzwoni?", "Tak, nazwę", "Tak, numer", "Nie");
            pytanie("Telefon – przyciski X5 działały", "Czy przyciski Odbierz i Rozłącz działały?", "Oba", "Tylko Odbierz", "Tylko Rozłącz", "Żaden");
            przycisk(dol, "Dalej", true, () -> { etap = 3; g.zbuduj(); });
            return;
        }
        if (krok == S_TEL && etap == 3) {
            tytul("Telefon – ekran, telefon, klawisze");
            pytanie("Telefon – cały ekran", "Ekran X5 zakrył okno radia?", "Tak, całe", "Częściowo", "Nie było go widać");
            pytanie("Telefon – na telefon", "Po „Na telefon” rozmowa przeszła do iPhone'a i wróciła?", "Tak", "Tylko przeszła", "Nie");
            pytanie("Telefon – klawisze", "Po „Klawisze” rozmówca słyszał piknięcia?", "Tak", "Nie", "Nie sprawdzałem");
            przycisk(dol, "Dalej", true, () -> { etap = 4; g.zbuduj(); });
            return;
        }
        if (krok == S_TEL) {
            tytul("Telefon – wyciszenie i głośność");
            pytanie("Telefon – wycisz mnie", "Po „Wycisz mnie 3 s” rozmówca Cię nie słyszał?", "Nie słyszał", "Słyszał", "Nie sprawdzałem");
            pytanie("Telefon – głośniej", "Po „Głośniej 3 s” rozmówca był głośniej?", "Tak", "Nie", "Nie sprawdzałem");
            przycisk(dol, "Dalej", true, () -> dalej(nast));
            return;
        }
        tytul("Telefon – jak poszło?");
        opis(telDzwoni ? "X5 widział dzwonienie" + (telRozmowa ? " i rozmowę." : ", rozmowy nie.") : "X5 nie widział dzwonienia.", 22);
        pytanie("Telefon – przyciski X5 działały", "Czy przyciski X5 działały?", "Oba", "Tylko Odbierz", "Tylko Rozłącz", "Żaden");
        pytanie("Telefon – przyciski X5 widoczne", "Czy było je widać nad ekranem rozmowy?", "Tak", "Nie");
        przycisk(dol, "Dalej", true, () -> dalej(nast));
    }

    private void bTik() {
        long t = System.currentTimeMillis();
        if (krok == B_AUTO) {
            List<String> p = Badanie.postep();
            String st = bAutoGotowe + "|" + (p.isEmpty() ? "" : p.get(p.size() - 1));
            if (!st.equals(bStanTik)) { boolean pierwszy = bStanTik.isEmpty(); bStanTik = st; if (!pierwszy) { g.zbuduj(); return; } }
            if (tvCzas != null) tvCzas.setText("Minęło " + (t - bAutoOd) / 1000 + " s");
            return;
        }
        if (tvCzas == null) return;
        if (krok == B_MIKRO) {
            int n = Math.min(24, Badanie.poziom / 600);
            StringBuilder s = new StringBuilder("Poziom  ");
            for (int i = 0; i < 24; i++) s.append(i < n ? '█' : '·');
            tvCzas.setText(s);
        } else if (krok == B_TEL && etap == 1) tvCzas.setText("Czekam jeszcze " + Math.max(0, (telDo - t + 999) / 1000) + " s");
        else if (czekamDo > 0) tvCzas.setText("X5 wróci tu za " + Math.max(0, (czekamDo - t + 999) / 1000) + " s");
    }

    // ================================================================== STEROWANIE RADIEM (od 1.14) – zmiana na kilka sekund i powrót
    private List<Sterowanie.Proba> sProby;
    private volatile boolean sAutoStart = false, sAutoGotowe = false;
    private long sAutoOd = 0, sIphoneDo = 0, sIphoneOd = 0;
    private boolean sPauza = false;          // X5 zatrzymał iPhone'a na czas nagrań mikrofonu
    private String sStanTik = "";
    private String sMowa = null;
    private android.widget.TextView sTelKto;

    private static final String[] S_SEKCJE = { "", "", "Radio FM", "Korektor i dźwięk", "Ekran, głośność, wiadomości", "Otwarte aplikacje", "", "", "", "" };

    /** Od 1.14.2: test można zrobić na raty – wybrane części. */
    private final java.util.Set<Integer> czesci = new java.util.TreeSet<>(java.util.Arrays.asList(S_FM, S_EQ, S_EKRAN, S_APL, S_TEL, S_IPHONE, S_MIKRO));

    private void sDalej() {
        while (krok > S_AUTO && krok < S_KONIEC && !czesci.contains(krok)) krok++;
        Mowa.stop(); aSlucha = false;
        sProby = null; czekamDo = 0;
        telStop();
        g.dopiszDiag("── KROK: " + NAZWY[krok] + " ──");
        Sterowanie.log("\n--- KROK: " + NAZWY[krok] + " ---");
        if (krok == S_FM) sProby = Sterowanie.probyFm(g);
        else if (krok == S_EQ) sProby = Sterowanie.probyDzwiek(g);
        else if (krok == S_EKRAN) { sProby = new ArrayList<>(); sProby.add(Sterowanie.probaJasnosc(g)); sProby.add(Sterowanie.probaJasnoscOkna(g)); sProby.add(sOdczytEkranu()); ProbyNowe.ekran(g, sProby); }
        else if (krok == S_APL) sProby = Sterowanie.probyAplikacje(g);
        else if (krok == S_TEL || krok == S_MIKRO) Sterowanie.przygotujTelefon(g);
        if (krok == S_KONIEC) { sKoniec(false); return; }
        g.zbuduj();
    }

    private Sterowanie.Proba sOdczytEkranu() {
        Sterowanie.Proba p = new Sterowanie.Proba("Odczyt z usługi ekranu", "Tylko odczyt: jasność, kontrast, barwy i podświetlenie – X5 nic nie zmienia.", 0);
        p.zrob = Sterowanie::opisEkranu;
        return p;
    }

    private void sKoniec(boolean przerwane) {
        telStop(); Mowa.stop(); aSlucha = false;
        if (sPauza) { sPauza = false; g.odt.graj(); }
        if (przerwane) { odp.put("Przerwano na kroku", NAZWY[krok]); Sterowanie.log("\nPRZERWANO na kroku: " + NAZWY[krok]); }
        Sterowanie.log("\n=== ODPOWIEDZI ===\n" + odpowiedzi());
        final List<Sterowanie.Nagranie> naj = new ArrayList<>(Sterowanie.najlepsze());   // koniec() czyści nagrania
        Sterowanie.koniec(g);
        String mik = odp.get("Mikrofon – najlepsze nagranie");
        if (mik != null && mik.matches("[123]") && Integer.parseInt(mik) <= naj.size()) {
            Sterowanie.Nagranie n = naj.get(Integer.parseInt(mik) - 1);
            Motyw.prefs(g).edit().putString(Sterowanie.P_MIKRO, n.zrodlo + "|" + n.hz + "|" + n.kanaly + "|" + (n.urz == null ? "" : n.urz.getType())).apply();
            Sterowanie.log("Mikrofon do asystenta: " + n.opis);
        }
        if (!przerwane && czesci.size() == S_CZESCI.length) Motyw.prefs(g).edit().putLong(Sterowanie.P_ZROBIONE, System.currentTimeMillis()).apply();
        StringBuilder r = new StringBuilder(Sterowanie.raport());
        try { r.append(IphonePierwszy.raport(g)); } catch (Throwable t) { r.append("IPHONE: ").append(t).append('\n'); }
        try { r.append(OtwarteAplikacje.raport(g)); } catch (Throwable t) { r.append("OTWARTE APLIKACJE: ").append(t).append('\n'); }
        try { r.append(Telefon.raport()); } catch (Throwable t) { r.append("DZWONIENIE: ").append(t).append('\n'); }
        g.raportDiag = r.toString();
        g.zlozRaport("=== STEROWANIE RADIEM – ODPOWIEDZI ===\n" + odpowiedzi());
        if (przerwane) g.koniecTestu("diagnostyka"); else g.zbuduj();
    }

    private void sStart() {
        if (etap == 1) { sCzesci(); return; }
        tytul("Sterowanie radiem – czym X5 może sterować");
        instrukcja(
                "Stań w bezpiecznym miejscu. Silnik pracuje, iPhone połączony z radiem, hotspot włączony.",
                "Najpierw X5 sam czyta radio (ok. 3 min) – niczego nie dotykaj.",
                "Potem po kolei próby. Każda zmiana trwa kilka sekund i X5 sam wraca do tego, co było.",
                "Słuchasz i odpowiadasz. Na końcu jest jeden raport do wysłania.");
        uwaga("Całość ok. 90 minut. Nie musisz naraz: „Wybierz części”. Każdą próbę możesz pominąć. Przycisków kierownicy X5 nie rusza.");
        przycisk(dol, "Wybierz części", false, () -> { etap = 1; g.zbuduj(); });
        przycisk(dol, "Zaczynam", true, this::sZaczynam);
    }

    private void sZaczynam() {
        Sterowanie.start(g); Jazda.start(g);
        if (czesci.contains(S_MIKRO)) Mowa.pobierz(g);   // 50 MB – do kroku z asystentem zdąży
        dalej(S_AUTO);
    }

    private static final String[][] S_CZESCI = { { "42", "Radio FM", "ok. 30 min" }, { "43", "Korektor i subwoofer", "ok. 20 min" }, { "44", "Ekran, głośność, SMS-y", "ok. 10 min" },
            { "45", "Zamykanie aplikacji", "ok. 3 min" }, { "46", "Telefon", "ok. 8 min, ktoś musi zadzwonić" }, { "47", "iPhone wygrywa", "ok. 3 min" }, { "48", "Mikrofon i asystent", "ok. 15 min" } };

    private void sCzesci() {
        tytul("Co sprawdzamy dzisiaj?");
        opis("Stuknij części, które chcesz zrobić. Resztę zrobisz innym razem.", 22);
        LinearLayout r = null;
        for (int i = 0; i < S_CZESCI.length; i++) {
            if (i % 2 == 0) { r = Ui.poziom(g, 14); tresc.addView(r, Ui.lpM(Ui.MATCH, 68, 0, i == 0 ? 14 : 10, 0, 0)); }
            final int k = Integer.parseInt(S_CZESCI[i][0]);
            boolean jest = czesci.contains(k);
            LinearLayout w = Ui.poziom(g, 14);
            w.setGravity(Gravity.CENTER_VERTICAL); w.setPadding(24, 0, 20, 0);
            w.setBackground(jest ? Ui.kafelAkcent(g.m) : Ui.kafel(g.m));
            int kol = jest ? g.m.naAkc : g.m.txt;
            w.addView(Ui.tekst(g, jest ? "✓" : "–", 24, kol, Ui.J600), Ui.lp(28, Ui.WRAP));
            LinearLayout t = Ui.pion(g, 0);
            t.addView(Ui.auto(Ui.tekst(g, S_CZESCI[i][1], 22, kol, Ui.J500), 15), Ui.lp(Ui.MATCH, Ui.WRAP));
            t.addView(Ui.auto(Ui.tekst(g, S_CZESCI[i][2], 16, jest ? g.m.naAkc : g.m.sub, Ui.J400), 13), Ui.lp(Ui.MATCH, Ui.WRAP));
            w.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            w.setOnClickListener(v -> { if (!czesci.remove(k)) czesci.add(k); g.zbuduj(); });
            r.addView(w, Ui.lpW(0, 68, 1));
        }
        if (S_CZESCI.length % 2 == 1) r.addView(new android.view.View(g), Ui.lpW(0, 68, 1));
        final boolean pelne = czesci.size() == S_CZESCI.length;
        przycisk(dol, pelne ? "Odznacz wszystkie" : "Zaznacz wszystkie", false, () -> {
            czesci.clear();
            if (!pelne) for (String[] x : S_CZESCI) czesci.add(Integer.parseInt(x[0]));
            g.zbuduj();
        });
        przycisk(dol, "Zaczynam", true, () -> { if (czesci.isEmpty()) g.toast("Zaznacz chociaż jedną część"); else sZaczynam(); });
    }

    private void sAuto() {
        if (!sAutoStart) {
            sAutoStart = true; sAutoOd = System.currentTimeMillis();
            final android.content.Context a = g.getApplicationContext();
            new Thread(() -> { try { Sterowanie.automatycznie(a); } catch (Throwable t) { Sterowanie.log("BŁĄD części automatycznej: " + t); } sAutoGotowe = true; }, "sterowanie-auto").start();
        }
        if (!sAutoGotowe) {
            tytul("Czekaj – X5 czyta radio");
            opis("Zwykle 2–3 minuty. Niczego nie dotykaj – X5 tylko pyta, niczego nie zmienia.", 24);
            for (String l : Sterowanie.postep()) tresc.addView(Ui.auto(Ui.tekst(g, l, 19, g.m.dim, Ui.J400), 13), Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
            tvCzas = Ui.tekst(g, "", 26, g.m.akcent, Ui.J400);
            tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 18, 0, 0));
            sTik();
            return;
        }
        tytul("Przeczytane");
        instrukcja(
                "Usługi radia znane z kodu: " + Sterowanie.AIDL.size() + ", klas ze stałymi: " + Sterowanie.STALE.size() + ".",
                "Nasłuch radia, dźwięku i aplikacji – włączony do końca testu.",
                "Teraz próby: X5 coś zmienia na kilka sekund i wraca. Ty słuchasz i odpowiadasz.");
        przycisk(dol, "Dalej", true, () -> dalej(S_FM));
    }

    /** Kroki z próbami: etap 0 – wstęp, etap k – próba k. */
    private void sProby() {
        if (sProby == null) { dalej(krok + 1); return; }
        if (etap == 0) { sWstep(); return; }
        if (etap > sProby.size()) { dalej(krok + 1); return; }
        Sterowanie.Proba p = sProby.get(etap - 1);
        Motyw m = g.m;
        TextView sek = Ui.tekst(g, S_SEKCJE[krok - S_START] + (p.zapas != null ? "  ·  próba zapasowa: " + p.zapas : "  ·  próba " + etap + " z " + sProby.size()), 18, m.dim, Ui.J400);
        tresc.addView(sek, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 0, 0, 4));
        tytul(p.tytul);
        if (p.stan < 4 || p.klucz2 == null) opis(p.opis, 22);   // przy dwóch pytaniach opis już niepotrzebny, a miejsca mało
        if (p.stan == 0) {
            przycisk(dol, "Pomiń", false, () -> { odp.put(p.tytul, "pominięte"); Sterowanie.log("  POMINIĘTE: " + p.tytul); sNastepna(); });
            przycisk(dol, p.potwierdz ? "Zapisz tę samą" : p.cofnij == null ? "Sprawdź" : "Zrób", true, () -> Sterowanie.uruchom(g, p, this::sOdswiez));
            return;
        }
        if (p.stan < 4) {
            tvCzas = Ui.tekst(g, p.stan == 1 ? "Robię…" : p.stan == 3 ? "Wracam do tego, co było…" : "", 30, m.akcent, Ui.J500);
            tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 0));
            if (p.stan == 1 && p.mozeStop) przycisk(dol, "Zakończ", true, () -> p.stop = true);
            if (p.stan == 2) {
                if (p.wynik != null) sWynik(p.wynik);
                przycisk(dol, "Wróć teraz", false, Sterowanie::wrocTeraz);
            }
            sTik();
            return;
        }
        sWynik(p.wynik + (p.powrot == null ? "" : "\n" + p.powrot));
        if (p.klucz != null && p.wynik != null && !p.wynik.startsWith("pominięte")) {
            pytanie(p.klucz, p.pytanie, p.opcje);
            if (p.klucz2 != null) pytanie(p.klucz2, p.pytanie2, p.opcje2);
        }
        przycisk(dol, "Jeszcze raz", false, () -> { p.stan = 0; g.zbuduj(); });
        przycisk(dol, "Dalej", true, this::sNastepna);
    }

    private void sOdswiez() { if (g.test == this) g.zbuduj(); }

    private void sNastepna() {
        etap++;
        while (sProby != null && etap <= sProby.size()) {   // próby zapasowe tylko, gdy główna droga zawiodła
            Sterowanie.Proba p = sProby.get(etap - 1);
            if (p.potrzebna == null || p.potrzebna.sprawdz(odp)) break;
            Sterowanie.log("  zapasowa niepotrzebna: " + p.tytul);
            etap++;
        }
        sNastepnaPokaz();
    }

    private void sNastepnaPokaz() { if (sProby == null || etap > sProby.size()) dalej(krok + 1); else g.zbuduj(); }

    private void sWynik(String s) {
        TextView v = Ui.tekst(g, s, 18, g.m.sub, Ui.J400);
        v.setSingleLine(false); v.setMaxLines(8); v.setEllipsize(android.text.TextUtils.TruncateAt.END); v.setLineSpacing(3, 1);
        tresc.addView(v, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
    }

    private void sWstep() {
        switch (krok) {
            case S_FM:
                tytul("Radio FM");
                instrukcja("Stuknij „Włącz radio FM” – X5 włączy radio.", "Zostaw stację, którą znasz (albo ustaw ją w radiu).", "Stuknij „Dalej” – X5 będzie na chwilę stroił i zawsze wróci na nią.");
                String st = Sterowanie.stacja();
                uwaga(st.isEmpty() ? "Radio jeszcze nie podało stacji – włącz radio FM." : "Teraz gra: " + st);
                przycisk(dol, "Pomiń radio", false, () -> { odp.put("Radio FM", "pominięte"); dalej(S_EQ); });
                przycisk(dol, "Włącz radio FM", false, () -> g.zrodla.wlacz(Zrodla.LISTA[1]));
                break;
            case S_EQ:
                tytul("Korektor i dźwięk");
                instrukcja("Stuknij „Muzyka z iPhone'a” – X5 włączy muzykę z iPhone'a.", "Ustaw zwykłą głośność.", "Stuknij „Dalej” – X5 będzie na chwilę zmieniał dźwięk i zawsze wróci.");
                przycisk(dol, "Pomiń dźwięk", false, () -> { odp.put("Korektor i dźwięk", "pominięte"); dalej(S_EKRAN); });
                przycisk(dol, "Muzyka z iPhone'a", false, () -> g.zrodla.wlacz(Zrodla.LISTA[0]));
                break;
            case S_EKRAN:
                tytul("Ekran");
                boolean moze = Settings.System.canWrite(g);
                if (!moze) {
                    instrukcja("Stuknij „Zezwól”.", "Włącz przełącznik „Zezwalaj na modyfikowanie ustawień systemu”.", "Wróć do X5 „domkiem”.");
                    przycisk(dol, "Pomiń ekran", false, () -> { odp.put("Ekran", "pominięty"); dalej(S_APL); });
                    przycisk(dol, "Zezwól", false, () -> {
                        try { g.zewnetrzna = true; g.startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + g.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                        catch (Throwable t) { g.zewnetrzna = false; g.toast("Nie udało się otworzyć"); }
                    });
                    przycisk(dol, "Dalej", true, () -> { odp.put("Ekran – zgoda", "brak"); etap = 1; g.zbuduj(); });
                    return;
                }
                instrukcja("Najpierw jasność i wygaszenie ekranu.", "Potem własny pasek głośności: poproszę, żebyś ponaciskał głośniej i ciszej.", "Na końcu SMS-y z iPhone'a oraz przełączniki Wi-Fi i Bluetooth.");
                przycisk(dol, "Pomiń ekran", false, () -> { odp.put("Ekran", "pominięty"); dalej(S_APL); });
                break;
            case S_APL:
                tytul("Zamykanie aplikacji");
                instrukcja("X5 sam otworzy Galerię i po chwili wróci tutaj.", "Raz zamknie ją sposobem Androida, raz poleceniem radia.", "Patrzymy, ile pamięci radia się zwolni – lepszy sposób dostanie panel „Otwarte aplikacje”.");
                przycisk(dol, "Pomiń", false, () -> { odp.put("Zamykanie aplikacji", "pominięte"); dalej(S_TEL); });
                break;
        }
        przycisk(dol, "Dalej", true, () -> { etap = 1; g.zbuduj(); });
    }

    // ------------------------------------------------------------------ iPhone wygrywa
    private void sIphone() {
        switch (etap) {
            case 0:
                tytul("iPhone wygrywa");
                instrukcja("Stuknij „Zaczynam” – X5 włączy radio FM.", "Gdy zagra radio, X5 poprosi: puść utwór na iPhonie (np. w YouTube albo Muzyce).", "Nic więcej nie rób – patrz, czy radio samo przełączy się na iPhone'a.");
                uwaga("Od tej wersji X5 robi to sam: puszczasz muzykę na iPhonie – gra iPhone, nawet gdy grało radio.");
                przycisk(dol, "Pomiń", false, () -> { odp.put("iPhone wygrywa", "pominięte"); dalej(S_MIKRO); });
                przycisk(dol, "Zaczynam", true, () -> {
                    etap = 1; sIphoneOd = System.currentTimeMillis();
                    Sterowanie.log("  " + Sterowanie.czas() + "  X5 włącza radio FM");
                    g.zrodla.wlacz(Zrodla.LISTA[1]);
                    g.zbuduj();
                });
                return;
            case 1:
                czekaj("X5 włącza radio FM.");
                return;
            case 2:
                tytul("Teraz puść utwór na iPhonie");
                opis("Na iPhonie: YouTube albo Muzyka → stuknij dowolny utwór. Patrz, czy radio samo się przełączy.", 22);
                tvCzas = Ui.tekst(g, "", 26, g.m.akcent, Ui.J400);
                tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 18, 0, 0));
                przycisk(dol, "Gotowe", true, () -> { etap = 3; g.zbuduj(); });
                sTik();
                return;
            default:
                tytul("iPhone wygrywa – jak poszło?");
                List<String> h = new ArrayList<>();
                for (String l : IphonePierwszy.raport(g).split("\n")) if (l.startsWith("  ")) h.add(l.trim().replaceFirst("^\\d+\\.\\d+ ", ""));
                sWynik(h.isEmpty() ? "X5 nie zobaczył startu iPhone'a." : String.join("\n", h.subList(Math.max(0, h.size() - 5), h.size())));
                pytanie("iPhone – przełączyło się samo", "Radio samo przełączyło się na iPhone'a?", "Tak, od razu", "Tak, po chwili", "Nie");
                przycisk(dol, "Jeszcze raz", false, () -> { etap = 0; g.zbuduj(); });
                if ("Nie".equals(odp.get("iPhone – przełączyło się samo"))) przycisk(dol, "Spróbuj innych dróg", true, this::sIphoneDrogi);
                else przycisk(dol, "Dalej", true, () -> dalej(S_MIKRO));
                return;
            case 4:
                czekaj("X5 próbuje po kolei innych dróg na iPhone'a (do 20 s). Zostaw utwór włączony na iPhonie.");
                return;
            case 5:
                tytul("Inne drogi na iPhone'a");
                sWynik(sDrogi);
                pytanie("iPhone – inna droga", "Gra teraz iPhone?", "Tak", "Nie");
                uwaga("Drogę, która zadziałała, X5 zapamiętał i od teraz jej używa.");
                przycisk(dol, "Jeszcze raz", false, () -> { etap = 0; g.zbuduj(); });
                przycisk(dol, "Dalej", true, () -> dalej(S_MIKRO));
        }
    }

    private String sDrogi = "";
    private void sIphoneDrogi() {
        etap = 4; g.zbuduj();
        new Thread(() -> {
            String w;
            try { w = Sterowanie.iphoneInneDrogi(g); } catch (Throwable t) { w = "błąd: " + t; }
            final String x = w;
            g.h.post(() -> { if (g.test != this || krok != S_IPHONE) return; sDrogi = x; etap = 5; g.zbuduj(); });
        }, "sterowanie-drogi").start();
    }

    // ------------------------------------------------------------------ mikrofon: drogi zapasowe
    static final int KOD_MOWY = 43;
    private boolean sInnyMikro = false;

    /** Po nagraniach: nic wyraźnego → inny rodzaj mikrofonu radia (raz), potem asystent. */
    private void sPoNagraniach(boolean nic) {
        if (nic && !sInnyMikro) { sInnyMikro = true; odp.remove("Mikrofon – najlepsze nagranie"); etap = 6; } else etap = 10;
        g.zbuduj();
    }

    private void sNagrajInny() {
        etap = 1; g.zbuduj();
        final android.content.Context a = g.getApplicationContext();
        new Thread(() -> {
            try { Sterowanie.mikroInnyRodzaj(a); } catch (Throwable t) { Sterowanie.log("MIKROFON: " + t); }
            g.h.post(() -> { if (g.test != this || krok != S_MIKRO) return; etap = 2; g.zbuduj(); });
        }, "sterowanie-mikro2").start();
    }

    /** Wynik z okna Google (mowa). */
    void mowaZOkna(Intent d) {
        List<String> l = d == null ? null : d.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        sMowa = l == null || l.isEmpty() ? "(okno Google nic nie oddało)" : l.get(0);
        Sterowanie.log("  MOWA z okna Google: " + sMowa);
        if (krok == S_MIKRO) { etap = 5; g.zbuduj(); }
    }

    /** Fokus dźwięku radia co sekundę przez czas próby iPhone'a (zmiany do dziennika). */
    private void sIphoneSledz() {
        final long koniec = sIphoneDo;
        new Thread(() -> {
            String ost = "";
            while (System.currentTimeMillis() < koniec && g.test == this && krok == S_IPHONE) {
                String f = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getTopAudioFocusPkg").tekst;
                if (!f.equals(ost)) { Sterowanie.log("  " + Sterowanie.czas() + "  fokus dźwięku radia: " + f); ost = f; }
                try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
            }
        }, "sterowanie-iphone").start();
    }

    // ------------------------------------------------------------------ mikrofon: wiele ustawień, 3 najlepsze, Google
    private void sMikro() {
        if (g.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            tytul("Mikrofon");
            instrukcja("Stuknij „Zezwól”.", "Android zapyta o mikrofon – wybierz „Zezwól”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put("Mikrofon", "pominięty"); dalej(S_KONIEC); });
            przycisk(dol, "Zezwól", true, () -> g.requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 11));
            return;
        }
        switch (etap) {
            case 0:
                tytul("Mikrofon – nagrania");
                instrukcja("Stuknij „Nagrywaj” – X5 zatrzyma muzykę na czas nagrań.",
                        "Mów głośno i wyraźnie, cały czas: „raz, dwa, trzy, cztery…” – aż X5 skończy (ok. 1,5 min).",
                        "X5 nagra Cię w różnych ustawieniach mikrofonu i odtworzy 3 najlepsze.");
                przycisk(dol, "Pomiń", false, () -> { odp.put("Mikrofon", "pominięty"); etap = 10; g.zbuduj(); });
                przycisk(dol, "Nagrywaj", true, () -> {
                    if (g.odt.jest() && g.odt.gra() && !g.odt.radio()) { g.odt.pauza(); sPauza = true; }
                    etap = 1; g.zbuduj();
                    final android.content.Context a = g.getApplicationContext();
                    new Thread(() -> {
                        try { Thread.sleep(1200); Sterowanie.mikroMacierz(a); } catch (Throwable t) { Sterowanie.log("MIKROFON: " + t); }
                        g.h.post(() -> { if (g.test != this || krok != S_MIKRO) return; etap = 2; g.zbuduj(); });
                    }, "sterowanie-mikro").start();
                });
                return;
            case 1:
                tytul("Mów cały czas: „raz, dwa, trzy…”");
                tvCzas = Ui.tekst(g, "", 28, g.m.akcent, Ui.J400);
                tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 30, 0, 0));
                sTik();
                return;
            case 2: {
                tytul("Posłuchaj 3 nagrań");
                List<Sterowanie.Nagranie> naj = Sterowanie.najlepsze();
                if (naj.isEmpty()) { opis("Żadne ustawienie nie nagrało głosu – w raporcie jest, co odpowiedziało.", 22); przycisk(dol, "Dalej", true, () -> sPoNagraniach(true)); return; }
                opis("Stuknij po kolei „1”, „2”, „3” i posłuchaj. Nagrania są wzmocnione.", 22);
                LinearLayout r = Ui.poziom(g, 14);
                for (int i = 0; i < naj.size(); i++) {
                    final Sterowanie.Nagranie n = naj.get(i);
                    przycisk(r, "▶  " + (i + 1), false, () -> { Sterowanie.log("  odtwarzam: " + n.opis); Sterowanie.odtworz(n); });
                }
                tresc.addView(r, Ui.lpM(Ui.MATCH, 64, 0, 16, 0, 0));
                String[] op = new String[naj.size() + 1];
                for (int i = 0; i < naj.size(); i++) op[i] = String.valueOf(i + 1);
                op[naj.size()] = "Żadne";
                pytanie("Mikrofon – najlepsze nagranie", "Które było słychać wyraźnie?", op);
                przycisk(dol, "Dalej", true, () -> sPoNagraniach("Żadne".equals(odp.get("Mikrofon – najlepsze nagranie"))));
                return;
            }
            case 3:
                tytul("Rozpoznawanie mowy – zgoda dla Google");
                instrukcja("Stuknij „Otwórz Google”.", "Wybierz „Uprawnienia” → „Mikrofon” → „Zezwalaj”.", "Wróć do X5 „domkiem”, stuknij „Słuchaj” i powiedz: „Jedziemy do domu”.");
                przycisk(dol, "Pomiń", false, () -> { odp.put("Mowa", "pominięta"); sMikroKoniec(); });
                przycisk(dol, "Otwórz Google", false, () -> {
                    try { g.zewnetrzna = true; g.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:com.google.android.googlequicksearchbox")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                    catch (Throwable t) { g.zewnetrzna = false; g.toast("Nie udało się otworzyć"); }
                });
                przycisk(dol, "Słuchaj", true, () -> {
                    etap = 4; sMowa = null; g.zbuduj();
                    Badanie.mowaBezInternetu = !Badanie.mowaBezInternetu;   // na zmianę: przez internet i bez
                    Sterowanie.log("  MOWA: próba " + (Badanie.mowaBezInternetu ? "bez internetu" : "przez internet"));
                    Badanie.sluchajMowy(g, t -> g.h.post(() -> { Sterowanie.log("  MOWA: " + t); if (g.test != this || krok != S_MIKRO) return; sMowa = t; etap = 5; g.zbuduj(); }));
                });
                return;
            case 4:
                tytul("Mów teraz: „Jedziemy do domu”");
                tvCzas = Ui.tekst(g, "", 28, g.m.akcent, Ui.J400);
                tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 30, 0, 0));
                sTik();
                return;
            case 6:
                tytul("Inny mikrofon radia");
                instrukcja("Nic nie było wyraźne – X5 przełączy na chwilę radio na inny rodzaj mikrofonu.", "Stuknij „Nagrywaj” i mów cały czas: „raz, dwa, trzy…” (ok. 15 s).", "Potem X5 wróci do poprzedniego mikrofonu i odtworzy nagrania.");
                przycisk(dol, "Pomiń", false, () -> { etap = 10; g.zbuduj(); });
                przycisk(dol, "Nagrywaj", true, this::sNagrajInny);
                return;
            case 10: case 11: case 12: case 13: case 14: case 15: case 16: case 17:
                asystent();
                return;
            default:
                tytul("X5 usłyszał:");
                tresc.addView(Ui.auto(Ui.tekst(g, "„" + (sMowa == null ? "" : sMowa) + "”", 34, g.m.txt, Ui.J500), 16), Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
                pytanie("Mowa – X5 zrozumiał", "Czy X5 dobrze zrozumiał?", "Tak", "Częściowo", "Nie");
                przycisk(dol, "Okno Google", false, () -> {
                    try { g.startActivityForResult(new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, "free_form").putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pl-PL"), KOD_MOWY); }
                    catch (Throwable t) { Sterowanie.log("  okno Google: " + t.getClass().getSimpleName()); g.toast("Radio nie ma okna Google"); }
                });
                uwaga("Nie zrozumiał? Stuknij „Jeszcze raz” (druga droga), a potem „Okno Google”.");
                przycisk(dol, "Jeszcze raz", false, () -> { etap = 3; g.zbuduj(); });
                przycisk(dol, "Dalej", true, this::sMikroKoniec);
        }
    }

    // ------------------------------------------------------------------ asystent „Hej BMW” (od 1.14.2) – Vosk, bez internetu
    private boolean aSlucha = false;
    private int aNr = 0, aLicz = 0, aInny = 0;
    private long aDo = 0, aOst = 0, aPrzerwa = 0, aTikOst = 0;
    private String aSlysz = "", aStan = "";
    private final List<String> aWyniki = new ArrayList<>();
    private final Map<String, String> aPodsum = new LinkedHashMap<>();
    private List<String> aKontakty, aPytane;
    private static final String[] A_NAZWY = { "", "Hej BMW w ciszy", "Hej BMW przy muzyce", "Polecenia", "Nazwiska", "Fałszywe włączenia", "Hej BMW w jeździe" };

    private Mowa.Mikro aMikro() {
        List<Sterowanie.Nagranie> n = Sterowanie.najlepsze();
        if (n.isEmpty()) return new Mowa.Mikro();
        int i = 0;
        String o = odp.get("Mikrofon – najlepsze nagranie");
        if (o != null && o.matches("[123]")) i = Integer.parseInt(o) - 1;
        return Mowa.Mikro.z(n.get((i + aInny) % n.size()));
    }

    private void aEtap(int e) { Mowa.stop(); aSlucha = false; aLicz = 0; aNr = 0; aSlysz = ""; aStan = ""; aWyniki.clear(); etap = e; g.zbuduj(); }

    private void aStart(String[] gram, long ms) {
        aLicz = 0; aNr = 0; aSlysz = ""; aOst = 0; aPrzerwa = 0; aWyniki.clear();
        aTikOst = System.currentTimeMillis();
        aDo = aTikOst + ms;
        Mowa.Mikro m = aMikro();
        Sterowanie.log("\n--- ASYSTENT, " + A_NAZWY[etap - 10] + ": " + m + " ---");
        Mowa.sluchaj(g, m, gram, this::aUslyszal);
        aSlucha = true;
        g.zbuduj();
    }

    private void aUslyszal(String t, boolean koniec) {
        if (g.test != this || krok != S_MIKRO || !aSlucha) return;
        long teraz = System.currentTimeMillis();
        if (etap == 13 || etap == 14) {
            if (teraz < aPrzerwa) return;   // reszta poprzedniego zdania
            aSlysz = t;
            if (etap == 13) {
                String p = ProbyNowe.POLECENIA[aNr];
                boolean ok = ProbyNowe.trafione(p, t);
                if (ok || koniec) aNastepne((ok ? "✓ " : "✕ ") + p + (ok ? "" : " (usłyszał: " + t + ")"));
            } else if (koniec) {
                int i = Mowa.kontakt(t, aKontakty);
                boolean ok = i >= 0 && aKontakty.get(i).equals(aPytane.get(aNr));
                aNastepne((ok ? "✓ " : "✕ ") + aPytane.get(aNr));
            }
            return;
        }
        aSlysz = t;
        if (ProbyNowe.haslo(t) && teraz - aOst > 2500) {
            aOst = teraz; aLicz++;
            Sterowanie.log("  " + Sterowanie.czas() + "  „Hej BMW” nr " + aLicz);
            if (etap != 15) g.nawi.powiedz("Słucham");
        }
    }

    /** Wynik jednego polecenia i następne; do raportu bez nazwisk. */
    private void aNastepne(String w) {
        aWyniki.add(w);
        Sterowanie.log("  " + (etap == 14 ? "kontakt " + (aNr + 1) + ": " + w.charAt(0) : w));
        aNr++; aSlysz = "";
        long t = System.currentTimeMillis();
        aPrzerwa = t + 900; aDo = t + 9000;
        if (aNr >= (etap == 13 ? ProbyNowe.POLECENIA.length : aPytane.size())) aGotowe();
        else g.zbuduj();
    }

    private int aTrafione() { int n = 0; for (String x : aWyniki) if (x.startsWith("✓")) n++; return n; }

    private void aGotowe() {
        Mowa.Sesja s = Mowa.sesja();
        String n = A_NAZWY[etap - 10];
        String w = etap == 13 || etap == 14 ? aTrafione() + " z " + (etap == 13 ? ProbyNowe.POLECENIA.length : aPytane.size()) : etap == 15 || etap == 16 ? String.valueOf(aLicz) : aLicz + " z 5";
        String ob = s == null ? "brak nasłuchu" : s.blad != null ? s.blad : "rozpoznawanie zajmuje " + s.obciazenie() + "% czasu, cały X5 " + s.procesor() + "% rdzenia";
        if (etap == 15) { android.os.Debug.MemoryInfo mi = new android.os.Debug.MemoryInfo(); android.os.Debug.getMemoryInfo(mi); ob += ", pamięć X5 " + mi.getTotalPss() / 1024 + " MB"; }
        aPodsum.put(n, w);
        odp.put("Asystent – " + n, w + "; " + ob);
        Sterowanie.log("  WYNIK " + n + ": " + w + "; " + ob);
        Mowa.stop(); aSlucha = false; aSlysz = s != null && s.blad != null ? s.blad : "";
        aNr = -1;   // pokaż wynik
        g.zbuduj();
    }

    private void aTik(long t) {
        if (etap == 10) {
            String st = Mowa.jest(g) + "|" + Mowa.pobiera + "|" + Mowa.procent + "|" + Mowa.blad;
            if (!st.equals(aStan)) { boolean p = aStan.isEmpty(); aStan = st; if (!p) g.zbuduj(); }
            return;
        }
        if (etap == 14 && !aSlucha && aKontakty != null && aStan.equals("kontakty")) { aStan = ""; g.zbuduj(); return; }
        if (!aSlucha) return;
        Mowa.Sesja s = Mowa.sesja();
        if (s != null && s.blad != null) { aGotowe(); return; }
        long minelo = Math.max(0, t - aTikOst);
        aTikOst = t;
        if (s == null || s.gotowaMs < 0) {   // pierwszy raz radio wczytuje model kilka sekund – czas jeszcze nie leci
            aDo += minelo;
            if (tvCzas != null) tvCzas.setText("Chwila, wczytuję… jeszcze nie mów");
            return;
        }
        if (t > aDo) {
            if (etap == 13) aNastepne("✕ " + ProbyNowe.POLECENIA[aNr] + " (nic nie usłyszał)");
            else if (etap == 14) aNastepne("✕ " + aPytane.get(aNr));
            else aGotowe();
            return;
        }
        if (etap <= 12 && aLicz >= 5 && t - aOst > 2000) { aGotowe(); return; }
        if (tvCzas == null) return;
        int n = Math.min(16, s.poziom / 300);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 16; i++) b.append(i < n ? '█' : '·');
        String c = etap == 13 || etap == 14 ? "" : "Usłyszałem: " + aLicz + (etap <= 12 ? " z 5" : "") + ", " + (etap == 16 ? "" : "zostało " + (aDo - t + 999) / 1000 + " s   ");
        tvCzas.setText(c + b + (aSlysz.isEmpty() ? "" : "   „" + aSlysz + "”"));
    }

    private void aPasek() {
        tvCzas = Ui.auto(Ui.tekst(g, "Chwila, wczytuję… jeszcze nie mów", 26, g.m.akcent, Ui.J400), 16);
        tresc.addView(tvCzas, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 30, 0, 0));
        sTik();
    }

    private String aProblem() { return aSlysz.isEmpty() ? "" : " Problem: " + aSlysz; }

    private void asystent() {
        final boolean wynik = aNr == -1;
        final int e = etap;
        final boolean kilka = Sterowanie.najlepsze().size() > 1;
        switch (e) {
            case 10:
                tytul("Asystent „Hej BMW”");
                przycisk(dol, "Pomiń asystenta", false, () -> { odp.put("Asystent", "pominięty"); aEtap(3); });
                if (Mowa.jest(g)) {
                    instrukcja("Sprawdzimy, czy radio słyszy „Hej BMW” i rozumie polecenia. Bez internetu.", "Mów normalnie, siedząc jak do jazdy.", "X5 tylko pokazuje, co zrozumiał. Niczego nie włącza i do nikogo nie dzwoni.");
                    przycisk(dol, "Dalej", true, () -> aEtap(11));
                } else {
                    opis(Mowa.pobiera ? "Pobieram polską mowę (50 MB): " + Math.max(0, Mowa.procent) + "%. Poczekaj chwilę."
                            : Mowa.blad != null ? "Nie udało się pobrać: " + Mowa.blad + ". Sprawdź hotspot i stuknij „Pobierz”." : "Trzeba raz pobrać polską mowę (50 MB). Włącz hotspot i stuknij „Pobierz”.", 24);
                    if (!Mowa.pobiera) przycisk(dol, "Pobierz", true, () -> { Mowa.pobierz(g); g.zbuduj(); });
                }
                sTik();
                return;
            case 11: case 12: {
                final boolean muz = e == 12;
                tytul(muz ? "„Hej BMW” przy muzyce" : "„Hej BMW” w ciszy");
                if (wynik) {
                    opis("Usłyszałem: " + aPodsum.get(A_NAZWY[e - 10]) + "." + aProblem(), 28);
                    if (aLicz < 4 && kilka) uwaga("Słabo? „Inny mikrofon” powtórzy to z następnym ustawieniem.");
                    if (kilka) przycisk(dol, "Inny mikrofon", false, () -> { aInny++; aEtap(e); });
                    przycisk(dol, "Jeszcze raz", false, () -> aEtap(e));
                    final boolean gluche = aLicz == 0 && !muz;
                    przycisk(dol, "Dalej", true, () -> aEtap(gluche ? 17 : e + 1));
                } else if (!aSlucha) {
                    instrukcja(muz ? "Stuknij „Włącz muzykę” i ustaw głośność jak w czasie jazdy." : "Zamknij szyby. Muzykę X5 zatrzyma sam.",
                            "Stuknij „Słuchaj” i powiedz 5 razy „Hej BMW”, za każdym razem poczekaj na „Słucham”.", "Masz na to 40 sekund.");
                    przycisk(dol, "Pomiń", false, () -> aEtap(e + 1));
                    if (muz) przycisk(dol, "Włącz muzykę", false, () -> { sPauza = false; if (g.odt.jest()) g.odt.graj(); else g.zrodla.wlacz(Zrodla.LISTA[0]); });
                    przycisk(dol, "Słuchaj", true, () -> { if (!muz && g.odt.jest() && g.odt.gra()) { g.odt.pauza(); sPauza = true; } aStart(Mowa.GRAM_HASLO, 40_000); });
                } else { opis("Mów: „Hej BMW”, poczekaj na „Słucham” i znowu.", 26); aPasek(); przycisk(dol, "Zakończ", false, this::aGotowe); }
                return;
            }
            case 13: case 14: {
                final boolean pol = e == 13;
                tytul(pol ? "Polecenia" : "Nazwiska z kontaktów");
                if (wynik) {
                    opis("Zrozumiałem " + aPodsum.get(A_NAZWY[e - 10]) + "." + aProblem(), 26);
                    LinearLayout r = null;
                    for (int i = 0; i < aWyniki.size(); i++) {
                        if (i % 2 == 0) { r = Ui.poziom(g, 20); tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, i == 0 ? 16 : 8, 0, 0)); }
                        r.addView(Ui.auto(Ui.tekst(g, aWyniki.get(i), 20, aWyniki.get(i).startsWith("✓") ? g.m.txt : g.m.akcent, Ui.J400), 13), Ui.lpW(0, Ui.WRAP, 1));
                    }
                    if (r != null && aWyniki.size() % 2 == 1) r.addView(new android.view.View(g), Ui.lpW(0, 1, 1));
                    przycisk(dol, "Jeszcze raz", false, () -> aEtap(e));
                    przycisk(dol, "Dalej", true, () -> aEtap(e + 1));
                } else if (!aSlucha) {
                    if (pol) instrukcja("Możesz zostawić cichą muzykę.", "Stuknij „Słuchaj”. X5 pokaże " + ProbyNowe.POLECENIA.length + " poleceń po kolei.", "Przeczytaj każde na głos. Następne pokaże się samo.");
                    else if (aKontakty == null) { opis("Wczytuję kontakty…", 24); if (!aStan.equals("kontakty")) { aStan = "kontakty"; aWczytajKontakty(); } }
                    else if (aPytane.isEmpty()) opis("Radio nie ma kontaktów z iPhone'a albo X5 nie ma do nich zgody.", 24);
                    else instrukcja("Stuknij „Słuchaj”. X5 pokaże kilka osób z Twoich kontaktów.", "Mów pełnym zdaniem, np. „Zadzwoń do Anny Nowak”.", "Nigdzie nie zadzwoni, a nazwisk nie ma w raporcie.");
                    przycisk(dol, "Pomiń", false, () -> aEtap(e + 1));
                    if (pol || aPytane != null && !aPytane.isEmpty()) przycisk(dol, "Słuchaj", true, () -> aStart(pol ? ProbyNowe.gramatyka() : null, 9000));
                    if (!pol) sTik();
                } else {
                    opis((aNr + 1) + " z " + (pol ? ProbyNowe.POLECENIA.length : aPytane.size()) + ". Powiedz:", 22);
                    TextView t = Ui.auto(Ui.tekst(g, pol ? "„" + ProbyNowe.POLECENIA[aNr] + "”" : "„Zadzwoń do…”  " + aPytane.get(aNr), 48, g.m.txt, Ui.J600), 22);
                    tresc.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 26, 0, 0));
                    aPasek();
                    if (!aWyniki.isEmpty()) opis("Poprzednie: " + aWyniki.get(aWyniki.size() - 1), 20);
                }
                return;
            }
            case 15:
                tytul("Czy włącza się bez wołania?");
                if (wynik) {
                    opis("Tyle razy włączył się bez wołania: " + aPodsum.get(A_NAZWY[5]) + "." + aProblem(), 28);
                    pytanie("Asystent – płynność radia", "Radio działało w tym czasie normalnie?", "Tak", "Trochę wolniej", "Zacinało się");
                    przycisk(dol, "Dalej", true, () -> aEtap(16));
                } else if (!aSlucha) {
                    instrukcja("Włącz muzykę albo radio, w którym gadają.", "Stuknij „Słuchaj” i przez 2 minuty gadaj normalnie, ale NIE mów „Hej BMW”.");
                    przycisk(dol, "Pomiń", false, () -> aEtap(16));
                    przycisk(dol, "Słuchaj", true, () -> aStart(Mowa.GRAM_HASLO, 120_000));
                } else { opis("Mów o czymkolwiek, tylko nie „Hej BMW”.", 26); aPasek(); przycisk(dol, "Zakończ", true, this::aGotowe); }
                return;
            case 16:
                tytul("„Hej BMW” w czasie jazdy");
                if (wynik) {
                    opis("Tyle razy usłyszałem „Hej BMW”: " + aPodsum.get(A_NAZWY[6]) + "." + aProblem(), 28);
                    pytanie("Asystent – jazda", "Odpowiadał, gdy wołałeś?", "Prawie zawsze", "Co drugi raz", "Rzadko");
                    przycisk(dol, "Dalej", true, () -> aEtap(17));
                } else if (!aSlucha) {
                    instrukcja("To możesz pominąć i zrobić kiedy indziej.", "Stuknij „Słuchaj” i dopiero potem rusz. Jedź 5–10 minut, muzyka jak zwykle.",
                            "Co jakiś czas powiedz „Hej BMW” i posłuchaj, czy odpowie „Słucham”. NIE dotykaj ekranu.", "Zatrzymaj się i stuknij „Zakończ”.");
                    przycisk(dol, "Pomiń", false, () -> aEtap(17));
                    przycisk(dol, "Słuchaj", true, () -> aStart(Mowa.GRAM_HASLO, 20 * 60_000L));
                } else { opis("Jedź i co jakiś czas mów „Hej BMW”.", 26); aPasek(); przycisk(dol, "Zakończ", true, this::aGotowe); }
                return;
            default:
                tytul("Asystent – podsumowanie");
                if (aPodsum.isEmpty()) opis("Nic nie sprawdzone.", 24);
                for (Map.Entry<String, String> x : aPodsum.entrySet()) opis(x.getKey() + ": " + x.getValue(), 24);
                final boolean slabo = !aPodsum.containsKey("Polecenia") || String.valueOf(aPodsum.get(A_NAZWY[1])).startsWith("0");
                if (slabo) uwaga("„Dalej” sprawdzi drugą drogę: rozpoznawanie mowy Google.");
                przycisk(dol, "Dalej", true, () -> { if (slabo) aEtap(3); else sMikroKoniec(); });
        }
    }

    private void aWczytajKontakty() {
        final android.content.Context a = g.getApplicationContext();
        new Thread(() -> {
            java.util.Set<String> l = new java.util.LinkedHashSet<>();
            try (android.database.Cursor k = a.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI, new String[] { android.provider.ContactsContract.Contacts.DISPLAY_NAME }, null, null, null)) {
                while (k != null && k.moveToNext()) { String n = k.getString(0); if (n != null && !n.trim().isEmpty()) l.add(n.trim()); }
            } catch (Throwable t) { Sterowanie.log("  kontakty: " + t.getClass().getSimpleName()); }
            List<String> w = new ArrayList<>(l), p = new ArrayList<>(), los = new ArrayList<>(w);
            java.util.Collections.shuffle(los);
            for (String n : los) if (p.size() < 6 && n.matches("\\p{L}{3,14}( \\p{L}{3,16})?")) p.add(n);
            g.h.post(() -> { aPytane = p; aKontakty = w; });
        }, "asystent-kontakty").start();
    }

    private void sMikroKoniec() {
        Badanie.koniecMowy();
        if (sPauza) { sPauza = false; g.odt.graj(); }
        dalej(S_KONIEC);
    }

    private void sTik() {
        long t = System.currentTimeMillis();
        if (krok == S_AUTO) {
            List<String> p = Sterowanie.postep();
            String st = sAutoGotowe + "|" + (p.isEmpty() ? "" : p.get(p.size() - 1));
            if (!st.equals(sStanTik)) { boolean pierwszy = sStanTik.isEmpty(); sStanTik = st; if (!pierwszy) { g.zbuduj(); return; } }
            if (tvCzas != null) tvCzas.setText("Minęło " + (t - sAutoOd) / 1000 + " s");
            return;
        }
        if (krok == S_IPHONE) {
            if (etap == 1 && (g.odt.jest() && g.odt.radio() && g.odt.gra() || t - sIphoneOd > 10_000)) {
                IphonePierwszy.wybranoInne = 0;   // FM włączył test, nie kierowca – blokada „przed chwilą wybrałeś” zdjęta
                Sterowanie.log("  " + Sterowanie.czas() + "  radio FM " + (g.odt.radio() && g.odt.gra() ? "gra" : "nie gra po 10 s") + " – proszę o utwór na iPhonie");
                etap = 2; sIphoneDo = t + 45_000; sIphoneSledz(); g.zbuduj(); return;
            }
            if (etap == 2) {
                String gra = g.odt.jest() ? (g.odt.radio() ? "radio FM" : g.odt.pakiet().equals(Odtwarzacz.P_BT) ? "iPhone" : g.odt.pakiet()) + (g.odt.gra() ? " gra" : " nie gra") : "nic";
                if (!gra.equals(sStanTik)) { sStanTik = gra; Sterowanie.log("  " + Sterowanie.czas() + "  X5 widzi: " + gra); }
                if (tvCzas != null) tvCzas.setText("Teraz: " + gra + "  ·  " + Math.max(0, (sIphoneDo - t + 999) / 1000) + " s");
                if (t > sIphoneDo) { etap = 3; g.zbuduj(); }
            }
            return;
        }
        if (krok == S_MIKRO && etap >= 10) { aTik(t); return; }
        if (tvCzas == null) return;
        if (krok == S_MIKRO) {
            int n = Math.min(20, Sterowanie.poziom / 500);
            StringBuilder s = new StringBuilder(etap == 1 ? "Nagranie " + Sterowanie.mikroNr + " z " + Math.max(Sterowanie.mikroNr, Sterowanie.mikroIle) + "   " : "");
            for (int i = 0; i < 20; i++) s.append(i < n ? '█' : '·');
            tvCzas.setText(s);
            return;
        }
        if (krok == S_TEL && etap == 1) { tvCzas.setText("Czekam jeszcze " + Math.max(0, (telDo - t + 999) / 1000) + " s"); return; }
        if (sProby != null && etap >= 1 && etap <= sProby.size()) {
            Sterowanie.Proba p = sProby.get(etap - 1);
            if (p.stan == 1 && p.postep != null) tvCzas.setText(p.postep);
            if (p.stan == 2) tvCzas.setText("Słuchaj – wracam za " + Math.max(0, (p.trzymaDo - t + 999) / 1000) + " s");
        }
    }

    // ================================================================== SPRAWDŹ MOŻLIWOŚCI RADIA (od 1.11.1)
    private List<Mozliwosci.Wynik> wyniki;
    private boolean mAutoTrwa = false;
    private long etap2Od = 0, tloStart = 0, tloProba = 0;
    private int akcNr = 0, akcStartNr = -1;
    private boolean akcCzeka = false;
    private String[] akcWynik;

    private void zapiszStan() {
        if (!mozliwosci || krok <= M_START || krok >= M_KONIEC) return;
        org.json.JSONObject j = new org.json.JSONObject();
        try { for (Map.Entry<String, String> e : odp.entrySet()) j.put(e.getKey(), e.getValue()); } catch (Throwable ignored) { }
        Motyw.prefs(g).edit().putInt(Mozliwosci.P_KROK, krok).putInt(Mozliwosci.P_ETAP, etap).putString(Mozliwosci.P_ODP, j.toString()).apply();
    }

    private String podsumowanie() {
        return "=== MOŻLIWOŚCI RADIA – PODSUMOWANIE ===\n" + odpowiedzi();
    }

    private void tikMozliwosci() {
        long t = System.currentTimeMillis();
        boolean gasze = krok == M_GASZE || krok == M_GASZE2;
        if (gasze && etap == 1 && Mozliwosci.wstalo(g) > 0) { g.zbuduj(); return; }
        if (gasze && etap == 2) {
            long koniec = Math.max(Mozliwosci.wstalo(g) + 30_000, etap2Od + 8_000);
            if (t >= koniec) { etap = 3; zapiszStan(); g.zbuduj(); return; }
            if (tvCzas != null) tvCzas.setText("Zostało " + (koniec - t + 999) / 1000 + " s");
            return;
        }
        if (tvCzas == null) return;
        if (krok == M_AUTO) tvCzas.setText("Minęło " + (t - autoStart) / 1000 + " s  (zwykle około 30 s)");
        else if (gasze && etap == 1) tvCzas.setText("Od „Gaszę auto” minęło " + Mozliwosci.sek(t - Motyw.prefs(g).getLong(Mozliwosci.P_T0, t)) + " – czekam, aż radio zaśnie");
        else if (czekamDo > 0) tvCzas.setText("Patrzę jeszcze " + Math.max(0, (czekamDo - t + 999) / 1000) + " s");
    }

    /** Pytanie w wybranej kolumnie (pytanie() dodaje do treści karty). */
    private void pytanieW(LinearLayout gdzie, String klucz, String tekst, String... opcje) {
        LinearLayout stare = tresc;
        tresc = gdzie;
        pytanie(klucz, tekst, opcje);
        tresc = stare;
    }

    /** Ekran główny radia na wierzch (X5 się chowa) – tak, jak po odpaleniu auta bez X5. */
    private void pokazEkranRadia() {
        Mozliwosci.zapisz(g, "X5 chowa się – na ekran idzie ekran główny radia");
        // od 1.12.1 po nazwie: domek może już prowadzić do X5 (X5 jako ekran główny)
        if (!EkranGlowny.otworzEkranRadia(g)) {
            try { g.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable t) { Mozliwosci.zapisz(g, "Ekran główny radia: " + t); g.moveTaskToBack(true); }
        }
        g.zbuduj();
    }

    // ------------------------------------------------------------------ start
    private void krokMStart() {
        tytul("Co potrafi radio – sprawdzimy wszystko");
        instrukcja(
                "Stań w bezpiecznym miejscu. Silnik pracuje.",
                "Połącz iPhone'a z radiem przez Bluetooth i włącz w nim „Hotspot”.",
                "Zarezerwuj około 10 minut – dwa razy zgasisz i odpalisz auto.",
                "Na każdym ekranie zrób to, co jest napisane, i stuknij przycisk w prawym dolnym rogu.");
        uwaga("X5 niczego w radiu nie zmienia – tylko patrzy i zapisuje. Na końcu pokaże kod do raportu dla Claude. Przerwać możesz w każdej chwili – „✕ Przerwij” u góry.");
        przycisk(dol, "Zaczynamy", true, () -> { Mozliwosci.zacznij(g); dalej(M_AUTO); });
    }

    // ------------------------------------------------------------------ 1. sprawdzenie bez dotykania
    private void krokMAuto() {
        if (wyniki == null) {
            tytul("Sprawdzam radio");
            czekaj("X5 sprawdza radio sam i niczego nie zmienia. Gdy skończy, pokaże wynik.");
            if (!mAutoTrwa) {
                mAutoTrwa = true;
                autoStart = System.currentTimeMillis();
                final android.content.Context a = g.getApplicationContext();
                new Thread(() -> {
                    List<Mozliwosci.Wynik> w;
                    try { Mozliwosci.zbierzAkcje(a); w = Mozliwosci.sprawdz(a, x -> { }); }
                    catch (Throwable t) { w = new java.util.ArrayList<>(); Mozliwosci.zapisz(a, "Sprawdzenie: błąd " + t); }
                    Mozliwosci.zapisz(a, Mozliwosci.tekstAuto);
                    final List<Mozliwosci.Wynik> ww = w;
                    g.h.post(() -> {
                        wyniki = ww; mAutoTrwa = false;
                        for (Mozliwosci.Wynik x : ww) odp.put("1. " + x.nazwa, x.raport());
                        zapiszStan();
                        if (krok == M_AUTO) g.zbuduj();
                    });
                }, "moz-auto").start();
            }
            return;
        }
        tytul("Radio sprawdzone");
        LinearLayout kolumny = Ui.poziom(g, 40), l = Ui.pion(g, 0), p = Ui.pion(g, 0);
        int pol = (wyniki.size() + 1) / 2;
        for (int i = 0; i < wyniki.size(); i++) wynikWiersz(i < pol ? l : p, wyniki.get(i));
        kolumny.addView(l, Ui.lpW(0, Ui.WRAP, 1));
        kolumny.addView(p, Ui.lpW(0, Ui.WRAP, 1));
        tresc.addView(kolumny, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
        uwaga("✕ nie znaczy, że coś jest zepsute – tylko że radio tego nie ma albo trzeba to włączyć. Stuknij „Dalej”.");
        przycisk(dol, "Dalej", true, () -> dalej(M_GASZE));
    }

    private void wynikWiersz(LinearLayout gdzie, Mozliwosci.Wynik x) {
        Motyw m = g.m;
        LinearLayout w = Ui.poziom(g, 14);
        w.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = Ui.tekst(g, x.stan == 1 ? "✓" : x.stan == 0 ? "✕" : "?", 26, x.stan == 1 ? 0xFF3DBE87 : x.stan == 0 ? 0xFFFF6B5A : m.akcent, Ui.J600);
        w.addView(st, Ui.lp(34, Ui.WRAP));
        LinearLayout t = Ui.pion(g, 1);
        t.addView(Ui.auto(Ui.tekst(g, x.nazwa, 21, m.txt, Ui.J500), 16), Ui.lp(Ui.MATCH, Ui.WRAP));
        t.addView(Ui.auto(Ui.tekst(g, x.opis, 16, m.dim, Ui.J400), 12), Ui.lp(Ui.MATCH, Ui.WRAP));
        w.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        gdzie.addView(w, Ui.lpM(Ui.MATCH, 62, 0, 4, 0, 0));
    }

    // ------------------------------------------------------------------ 2 i 4. zgaś i odpal
    private void krokMGasze(boolean schowany) {
        String klucz = schowany ? K4 : K2;
        int nastepny = schowany ? M_WSTECZ : M_TLO;
        if (etap == 1 && Mozliwosci.wstalo(g) > 0) { etap = 2; etap2Od = System.currentTimeMillis(); zapiszStan(); }
        if (etap == 0) {
            tytul(schowany ? "Drugi raz: zgaś i odpal – X5 schowany" : "Zgaś i odpal auto");
            if (schowany) instrukcja(
                    "Stuknij „Gaszę auto”. X5 schowa się i zobaczysz ekran radia.",
                    "Zgaś silnik i wyjmij kluczyk. Gdy ekran radia zgaśnie, odczekaj jeszcze 1 minutę.",
                    "Odpal auto i przez 30 sekund nic nie dotykaj – patrz na ekran.",
                    "X5 nie pokazał się sam? Otwórz go ikonką „X5 System”.");
            else instrukcja(
                    "Stuknij „Gaszę auto”. X5 zostaje na ekranie.",
                    "Zgaś silnik i wyjmij kluczyk. Gdy ekran radia zgaśnie, odczekaj jeszcze 1 minutę.",
                    "Odpal auto i przez 30 sekund nic nie dotykaj – patrz na ekran.",
                    "Nie widać X5 System? Otwórz go ikonką „X5 System”.");
            uwaga(schowany ? "Tym razem X5 sam spróbuje się pokazać zaraz po starcie radia – tak, jak miałoby to działać na co dzień."
                    : "Sprawdzamy, czy radio się wyłącza, czy tylko zasypia, co wysyła przy starcie i co pokazuje po odpaleniu.");
            przycisk(dol, "Pomiń", false, () -> { odp.put(klucz, "pominięte"); dalej(nastepny); });
            przycisk(dol, "Gaszę auto", true, () -> {
                Mozliwosci.gasze(g, schowany);
                etap = 1;
                zapiszStan();
                if (schowany) pokazEkranRadia(); else g.zbuduj();
            });
            return;
        }
        if (etap == 1) {
            tytul("Zgaś teraz auto");
            instrukcja(
                    "Zgaś silnik i wyjmij kluczyk.",
                    "Gdy ekran radia zgaśnie, odczekaj jeszcze 1 minutę.",
                    "Odpal auto i przez 30 sekund nic nie dotykaj.");
            tvCzas = Ui.tekst(g, "", 24, g.m.akcent, Ui.J400);
            tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 24, 0, 0));
            uwaga("Ekran radia nie gaśnie? Wysiądź, zamknij auto i odczekaj minutę. Odpaliłeś, a ten ekran się nie zmienia? Stuknij „Już odpaliłem”.");
            przycisk(dol, "Pomiń", false, () -> { odp.put(klucz, "pominięte – radio nie zgasło"); dalej(nastepny); });
            if (schowany) przycisk(dol, "Schowaj X5", false, this::pokazEkranRadia);
            przycisk(dol, "Już odpaliłem", true, () -> { Mozliwosci.juzOdpalilem(g); g.zbuduj(); });
            tik();
            return;
        }
        if (etap == 2) {
            tytul("Radio wstało – patrzę jeszcze chwilę");
            czekaj("Zbieram, co radio robi po starcie: sygnały, Bluetooth, GPS i internet.");
            return;
        }
        tytul("Wynik");
        List<String[]> w = Mozliwosci.wynikBudzenia(g);
        StringBuilder r = new StringBuilder();
        LinearLayout l = Ui.pion(g, 5);
        for (String[] x : w) {
            r.append(r.length() == 0 ? "" : " | ").append(x[0]).append(": ").append(x[1]);
            LinearLayout wr = Ui.poziom(g, 16);
            wr.addView(Ui.tekst(g, x[0], 18, g.m.dim, Ui.J400), Ui.lp(210, Ui.WRAP));
            TextView t = Ui.tekst(g, x[1], 18, g.m.txt, Ui.J400);
            t.setSingleLine(false); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            wr.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            l.addView(wr, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        odp.put(klucz, r.toString());
        tresc.addView(l, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
        if (schowany) pytanie(klucz + " – co widziałeś", "Co pokazało radio po odpaleniu?", "Od razu X5", "Ekran radia, potem X5", "X5 nie przyszedł sam", "Coś innego");
        else pytanie(klucz + " – co widziałeś", "Co pokazało radio po odpaleniu?", "X5 System", "Ekran radia", "CarPlay", "Coś innego");
        przycisk(dol, "Jeszcze raz", false, () -> { etap = 0; zapiszStan(); g.zbuduj(); });
        przycisk(dol, "Dalej", true, () -> dalej(nastepny));
    }

    // ------------------------------------------------------------------ 3. czy X5 wraca sam z tła
    private void krokMTlo() {
        Motyw m = g.m;
        if (etap == 0) {
            tytul("Czy X5 umie sam wrócić na ekran");
            instrukcja(
                    "Stuknij „Sprawdź”. X5 zniknie i zobaczysz ekran radia.",
                    "Nic nie dotykaj. Po 10 sekundach X5 spróbuje sam wrócić.",
                    "Jeśli po 25 sekundach X5 nie wróci – otwórz go ikonką „X5 System”.");
            uwaga("Od tego zależy, czy X5 będzie mógł sam pokazać się po odpaleniu auta.");
            przycisk(dol, "Sprawdź", true, () -> {
                etap = 1; tloStart = System.currentTimeMillis(); tloProba = 0;
                zapiszStan();
                Mozliwosci.zapisz(g, "KROK 3: X5 chowa się, za 10 s spróbuje sam wrócić");
                pokazEkranRadia();
                g.h.postDelayed(() -> {
                    if (krok != M_TLO || etap != 1) return;
                    String na = Klawisze.naEkranie;
                    if (Glowna.widoczna) {
                        Mozliwosci.zapisz(g, "KROK 3: X5 się nie schował (ekran radia się nie otworzył)");
                        odp.put(K3, "NIE WIEM – X5 nie dał się schować, ekran radia się nie otworzył");
                        etap = 2; zapiszStan(); g.zbuduj();
                        return;
                    }
                    tloProba = System.currentTimeMillis();
                    Mozliwosci.zapisz(g, "KROK 3: próba powrotu z tła, na ekranie teraz: " + na);
                    odp.put("3. Na ekranie, gdy X5 był schowany", na.isEmpty() ? "nie wiem" : na);
                    Mozliwosci.otworzX5(g, "KROK 3");
                    g.h.postDelayed(() -> { if (krok == M_TLO && etap == 1 && !Glowna.widoczna) Mozliwosci.zapisz(g, "KROK 3: po 4 s X5 dalej nie na ekranie, na ekranie: " + Klawisze.naEkranie); }, 4000);
                }, 10_000);
            });
            return;
        }
        if (etap == 1) {   // tylko gdy ekran zbudował się przed powrotem (np. ekran radia się nie otworzył)
            tytul("Czekam na próbę…");
            czekaj("X5 spróbuje sam wrócić 10 sekund po stuknięciu „Sprawdź”.");
            return;
        }
        String w = odp.get(K3);
        boolean ok = w != null && w.startsWith("TAK"), nw = w == null || w.startsWith("NIE WIEM");
        tytul("Wynik");
        TextView big = Ui.tekst(g, ok ? "✓  X5 wrócił sam" : nw ? "?  Nie udało się sprawdzić" : "✕  X5 nie wrócił sam", 34,
                ok ? 0xFF3DBE87 : nw ? m.akcent : 0xFFFF6B5A, Ui.J500);
        tresc.addView(big, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 24, 0, 0));
        if (w != null) opis(w.replaceFirst("^(TAK|NIE WIEM|NIE) – ", ""), 22);
        if (ok) uwaga("Dobra wiadomość: X5 umie sam się pokazać. W kroku 4 sprawdzimy to naprawdę – po zgaszeniu i odpaleniu auta.");
        else if (nw) uwaga("Stuknij „Jeszcze raz” i tym razem poczekaj 25 sekund, zanim otworzysz X5.");
        else uwaga("W kroku 4 sprawdzimy jeszcze, jak jest po odpaleniu auta – czasem zaraz po starcie radia działa to inaczej.");
        przycisk(dol, "Jeszcze raz", false, () -> { etap = 0; odp.remove(K3); zapiszStan(); g.zbuduj(); });
        przycisk(dol, "Dalej", true, () -> dalej(M_GASZE2));
    }

    /** Glowna.onResume w kroku 3 – X5 wrócił: sam (zaraz po próbie) albo ręcznie. */
    private void tloWrocil() {
        long t = System.currentTimeMillis();
        if (t - tloStart < 1500) return;   // jeszcze nie zdążył się schować
        String w;
        if (tloProba == 0) w = "NIE WIEM – X5 otwarty ręcznie po " + Mozliwosci.sek(t - tloStart) + ", zanim spróbował sam (próba jest po 10 s)";
        else if (t - tloProba < 4000) w = "TAK – wrócił sam " + Mozliwosci.sek(t - tloProba) + " po próbie, bez dotykania";
        else w = "NIE – po próbie nic się nie stało; otworzyłeś go ręcznie " + Mozliwosci.sek(t - tloProba) + " później";
        odp.put(K3, w);
        Mozliwosci.zapisz(g, "KROK 3: wynik – " + w);
        etap = 2;
        zapiszStan();
    }

    // ------------------------------------------------------------------ 5 i 6. jedna czynność w aucie naraz
    private void krokAkcje(String tytul, String[][] akcje, int nastepny, String nr) {
        Motyw m = g.m;
        if (akcWynik == null || akcWynik.length != akcje.length) { akcWynik = new String[akcje.length]; akcNr = 0; akcStartNr = -1; akcCzeka = false; }
        tytul(tytul);
        LinearLayout kolumny = Ui.poziom(g, 40), lewa = Ui.pion(g, 0), prawa = Ui.pion(g, 0);
        kolumny.setGravity(Gravity.TOP);
        if (akcNr < akcje.length) {
            final int i = akcNr;
            if (akcStartNr != i) { akcStartNr = i; Mozliwosci.akcjaStart(g, akcje[i][0]); }
            if (!akcCzeka) {
                instrukcja(lewa, akcje[i][1], "Potem stuknij „" + akcje[i][2] + "”.");
                TextView u = Ui.tekst(g, "", 19, m.dim, Ui.J400);
                u.setSingleLine(false); u.setLineSpacing(4, 1);
                u.setText(wyroznij("ⓘ  Nie możesz tego zrobić (np. brak tej funkcji)? Stuknij „Pomiń”."));
                lewa.addView(u, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 0));
                przycisk(dol, "Pomiń", false, () -> {
                    akcWynik[i] = null; odp.put(nr + akcje[i][0], "pominięte");
                    Mozliwosci.zapisz(g, "◀ CZYNNOŚĆ: " + akcje[i][0] + " – pominięta");
                    akcNr++; zapiszStan(); g.zbuduj();
                });
                przycisk(dol, akcje[i][2], true, () -> {
                    akcCzeka = true;
                    czekamDo = System.currentTimeMillis() + 4000;
                    Mozliwosci.zapisz(g, "KIEROWCA: „" + akcje[i][2] + "” – " + akcje[i][0]);
                    g.zbuduj();
                    g.h.postDelayed(() -> Mozliwosci.akcjaKoniec(g, akcje[i][0], (krotko, wszystko) -> {
                        if (akcWynik == null || akcWynik.length != akcje.length) return;
                        akcWynik[i] = krotko;
                        StringBuilder s = new StringBuilder();
                        for (int k = 0; k < Math.min(12, wszystko.size()); k++) s.append(k == 0 ? "" : "; ").append(wszystko.get(k));
                        if (wszystko.size() > 12) s.append("; … razem ").append(wszystko.size());
                        odp.put(nr + akcje[i][0], wszystko.isEmpty() ? "radio nic nie zauważyło" : "radio zauważyło: " + s);
                        akcNr = i + 1; akcCzeka = false; czekamDo = 0;
                        zapiszStan();
                        g.zbuduj();
                    }), 4000);
                });
            } else {
                TextView t = Ui.tekst(g, "Patrzę, co radio zauważyło…", 30, m.txt, Ui.J500);
                lewa.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 26, 0, 0));
                TextView o = Ui.tekst(g, "Zostaw tak, jak jest – nic nie dotykaj.", 22, m.sub, Ui.J400);
                o.setSingleLine(false);
                lewa.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 12, 0, 0));
                tvCzas = Ui.tekst(g, "", 26, m.akcent, Ui.J400);
                lewa.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 20, 0, 0));
                tik();
            }
        } else {
            TextView ok = Ui.tekst(g, "✓  Gotowe", 30, 0xFF3DBE87, Ui.J500);
            lewa.addView(ok, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 22, 0, 0));
            if (akcje == WSTECZ) pytanieW(lewa, "5. Kamera cofania – obraz", "Pokazał się obraz z kamery cofania?", "Tak", "Nie", "Nie mam kamery");
            else {
                TextView u = Ui.tekst(g, "Stuknij „Dalej”. Coś poszło nie tak – „Jeszcze raz”.", 22, m.sub, Ui.J400);
                u.setSingleLine(false);
                lewa.addView(u, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
            }
            przycisk(dol, "Jeszcze raz", false, () -> { akcWynik = null; for (String[] a : akcje) odp.remove(nr + a[0]); zapiszStan(); g.zbuduj(); });
            przycisk(dol, "Dalej", true, () -> dalej(nastepny));
        }
        for (int i = 0; i < akcje.length; i++) {
            LinearLayout w = Ui.pion(g, 1);
            boolean teraz = i == akcNr;
            w.addView(Ui.tekst(g, akcje[i][0], 21, teraz ? m.txt : m.sub, teraz ? Ui.J500 : Ui.J400));
            String st; int kol;
            if (i < akcNr) {
                if (akcWynik[i] == null) { st = "— pominięte"; kol = m.dim; }
                else if (akcWynik[i].isEmpty()) { st = "— radio nic nie zauważyło"; kol = m.dim; }
                else { st = "✓  " + akcWynik[i]; kol = 0xFF3DBE87; }
            } else if (teraz) { st = akcCzeka ? "patrzę…" : "← teraz"; kol = m.akcent; }
            else { st = " "; kol = m.dim; }
            TextView tw = Ui.tekst(g, st, 16, kol, Ui.J400);
            tw.setSingleLine(false); tw.setMaxLines(2); tw.setEllipsize(android.text.TextUtils.TruncateAt.END);
            w.addView(tw, Ui.lp(Ui.MATCH, Ui.WRAP));
            prawa.addView(w, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, i == 0 ? 0 : 10, 0, 0));
        }
        kolumny.addView(lewa, Ui.lp(560, Ui.WRAP));
        kolumny.addView(prawa, Ui.lpW(0, Ui.WRAP, 1));
        tresc.addView(kolumny, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
    }
}
