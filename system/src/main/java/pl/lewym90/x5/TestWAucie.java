package pl.lewym90.x5;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * „Test w aucie” – prowadzi krok po kroku, jeden ekran = jedna rzecz do zrobienia.
 * Sam otwiera aplikacje producenta i sam wraca do X5 System; na końcu pokazuje kod QR do pobrania raportu.
 */
final class TestWAucie {
    static final int K_START = 0, K_ZGODY = 1, K_AUTO = 2, K_KIEROWNICA = 3, K_FM = 4, K_DAB = 5, K_BT = 6,
            K_NAWI = 7, K_CAN = 8, K_KONIEC = 9;
    private static final String[] NAZWY = { "Start", "Zgody", "Sprawdzam radio", "Kierownica", "Radio FM", "DAB+",
            "Muzyka z iPhone'a", "Nawigacja", "Drzwi i światła", "Raport" };
    private static final String[][] PRZYCISKI = {
            { "▲", "strzałkę w górę  ▲" }, { "▼", "strzałkę w dół  ▼" }, { "głosowy", "przycisk głosowy" },
            { "R/T", "przycisk R/T" }, { "+", "głośniej  +" }, { "−", "ciszej  −" } };

    private final Glowna g;
    private final boolean tylkoKierownica;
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

    TestWAucie(Glowna g, int krok) {
        this.g = g;
        this.krok = krok;
        this.tylkoKierownica = krok == K_KIEROWNICA;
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
        if (krok == K_AUTO && tvCzas != null) tvCzas.setText("Minęło " + (System.currentTimeMillis() - autoStart) / 1000 + " s");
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
        krok = nastepny; etap = 0;
        g.dopiszDiag("── KROK: " + NAZWY[krok] + " ──");
        if (krok == K_DAB && !g.zainstalowana(Odtwarzacz.P_DAB)) { odp.put("DAB+", "aplikacja nie jest zainstalowana"); krok = K_BT; }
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
        TextView nag = Ui.tekst(g, tylkoKierownica ? "PRZYCISKI NA KIEROWNICY" : krok == K_START ? "TEST W AUCIE" : "TEST W AUCIE  ·  KROK " + krok + " Z " + wszystkie, 19, m.txt, Ui.J400);
        nag.setLetterSpacing(0.25f);
        Ui.w(ekran, nag, 214, 30, 800, 28);
        if (!tylkoKierownica) {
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
            case K_FM: krokFm(); break;
            case K_DAB: krokAplikacja("DAB+", Odtwarzacz.P_DAB, "Stuknij przycisk – włączy się DAB+. Nic nie rób: po 8 sekundach X5 System wróci sam.",
                    "Włącz DAB+", "Czy DAB+ grało (słychać było stację)?", K_BT, 8000); break;
            case K_BT: krokAplikacja("Muzyka z iPhone'a", Odtwarzacz.P_BT_APL,
                    "Najpierw na iPhonie włącz dowolną muzykę (Spotify albo Apple Music). Potem stuknij przycisk – radio przełączy się na iPhone'a, po 6 sekundach X5 System wróci sam.",
                    "Przełącz na iPhone'a", "Czy słychać muzykę z iPhone'a?", K_NAWI, 6000); break;
            case K_NAWI: krokNawigacja(); break;
            case K_CAN: krokCan(); break;
            default: krokKoniec();
        }
    }

    // ------------------------------------------------------------------ pomocnicze widoki
    private void tytul(String t) { tresc.addView(Ui.tekst(g, t, 40, g.m.txt, Ui.J500)); }

    private TextView opis(String t, int px) {
        TextView v = Ui.tekst(g, t, px, g.m.sub, Ui.J400);
        v.setSingleLine(false); v.setEllipsize(null); v.setLineSpacing(6, 1);
        tresc.addView(v, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
        return v;
    }

    private TextView przycisk(LinearLayout gdzie, String t, boolean glowny, Runnable r) {
        Motyw m = g.m;
        TextView b = Ui.tekst(g, t, glowny ? 24 : 20, glowny && m.ciemny ? 0xFFF6EEE6 : m.txt, glowny ? Ui.J500 : Ui.J400);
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
        TextView q = Ui.tekst(g, tekst, 22, m.txt, Ui.J400);
        q.setSingleLine(false);
        tresc.addView(q, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 10));
        LinearLayout r = Ui.poziom(g, 12);
        String wybrana = odp.get(klucz);
        for (String o : opcje) {
            boolean akt = o.equals(wybrana);
            TextView c = Ui.tekst(g, (akt ? "✓  " : "") + o, 20, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
            c.setGravity(Gravity.CENTER); c.setPadding(26, 0, 26, 0);
            c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 26, m.akcent, 2) : Ui.pelne(0, 26, m.ciemny ? 0x33FFFFFF : 0x2E000000, 1));
            c.setOnClickListener(v -> { odp.put(klucz, o); g.dopiszDiag("ODPOWIEDŹ – " + klucz + ": " + o); g.zbuduj(); });
            r.addView(c, Ui.lp(Ui.WRAP, 56));
        }
        tresc.addView(r);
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
        g.dopiszDiag(nazwa + ": otwieram");
        otworz.run();
        g.h.postDelayed(() -> g.dopiszDiag(nazwa + ": po 3 s na ekranie " + Klawisze.naEkranie), 3000);
        g.h.postDelayed(() -> {
            g.dopiszDiag(nazwa + ": na ekranie " + Klawisze.naEkranie + "; odtwarzacze:\n" + DiagDodatki.sesje(g) + g.odt.opisWszystkich());
            if (!g.naWierzchu()) g.wrocNaWierzch();
            etap = 2;
            g.zbuduj();
            g.h.postDelayed(() -> { if (!g.naWierzchu()) g.dopiszDiag("UWAGA: " + nazwa + " – X5 System nie wrócił sam na ekran"); }, 2500);
        }, ms);
        g.zbuduj();
    }

    // ------------------------------------------------------------------ kroki
    private void krokStart() {
        tytul("Test w aucie");
        opis("Zajmie około 5–7 minut. Na każdym ekranie jest jedna rzecz do zrobienia – rób dokładnie to, co jest napisane, "
                + "a resztę X5 System zrobi sam (także otworzy i zamknie inne aplikacje).", 24);
        opis("Przygotuj: iPhone połączony z radiem przez Bluetooth, hotspot w iPhonie włączony. "
                + "Auto może stać – wystarczy włączony zapłon.", 24);
        przycisk(dol, "Zaczynamy", true, () -> {
            g.diagLog.setLength(0);
            g.dopiszDiag("=== TEST W AUCIE – X5 System " + BuildConfig.VERSION_NAME + " ===");
            g.startNasluchu();
            dalej(K_ZGODY);
        });
    }

    private void krokZgody() {
        tytul("Zgody");
        opis("Przy czerwonym ✕ stuknij „Włącz”: znajdź na liście „X5 System”, włącz przełącznik (potwierdź „Zezwól”) i wróć strzałką ◁.", 21);
        boolean dost = Klawisze.dziala, pow = Sluchacz.polaczony, nak = Settings.canDrawOverlays(g);
        boolean tel = g.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                && g.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
                && g.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
        wiersz("Przyciski na kierownicy", "Ułatwienia dostępu → X5 System", dost, () -> otworz(Settings.ACTION_ACCESSIBILITY_SETTINGS, false));
        wiersz("Muzyka i to, co gra", "Dostęp do powiadomień → X5 System", pow, () -> otworz(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false));
        wiersz("Powrót do X5 System", "Wyświetlanie nad innymi aplikacjami → X5 System", nak, () -> otworz(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true));
        wiersz("Telefon i kontakty", "do raportu trafiają tylko liczby, bez nazwisk i numerów", tel, this::zapytajTelefon);
        if (!tel && !pytanoTelefon) g.h.postDelayed(this::zapytajTelefon, 600);
        boolean wszystko = dost && pow && nak && tel;
        przycisk(dol, wszystko ? "Dalej" : "Dalej bez tego", true, () -> {
            g.dopiszDiag("ZGODY: dostępność=" + Klawisze.dziala + ", powiadomienia=" + Sluchacz.polaczony + ", nakładka=" + Settings.canDrawOverlays(g)
                    + ", telefon=" + (g.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED));
            dalej(K_AUTO);
        });
    }

    private void zapytajTelefon() {
        pytanoTelefon = true;
        g.requestPermissions(new String[] { Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_STATE }, 2);
    }

    private void otworz(String akcja, boolean zPakietem) {
        Intent i = new Intent(akcja);
        if (zPakietem) i.setData(android.net.Uri.parse("package:" + g.getPackageName()));
        try { g.startActivity(i); g.dopiszDiag("ZGODY: otwarto " + akcja); }
        catch (Throwable e) { g.dopiszDiag("ZGODY: nie da się otworzyć " + akcja + ": " + e.getClass().getSimpleName()); g.toast("To radio nie pozwala otworzyć tych ustawień"); }
    }

    private void krokAuto() {
        tytul("Sprawdzam radio");
        opis("Nic nie rób – potrwa to około minuty. Potem test sam przejdzie dalej.", 24);
        tvCzas = Ui.tekst(g, "", 30, g.m.akcent, Ui.J400);
        tresc.addView(tvCzas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 30, 0, 0));
        if (autoGotowe) { tvCzas.setText("✓ Gotowe"); przycisk(dol, "Dalej", true, () -> dalej(K_KIEROWNICA)); return; }
        if (!autoTrwa) {
            autoTrwa = true;
            autoStart = System.currentTimeMillis();
            g.testyAutomatyczne(() -> { autoGotowe = true; autoTrwa = false; if (krok == K_AUTO) dalej(K_KIEROWNICA); });
        }
        tik();
    }

    private void krokKierownica() {
        Motyw m = g.m;
        tytul("Przyciski na kierownicy");
        if (klawNr < PRZYCISKI.length) {
            LinearLayout r = Ui.poziom(g, 16);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(Ui.tekst(g, "Naciśnij raz:", 28, m.sub, Ui.J400));
            r.addView(Ui.tekst(g, PRZYCISKI[klawNr][1], 40, m.akcent, Ui.J500));
            tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 8));
            if (!Klawisze.dziala) opis("(Przyciski na kierownicy w zgodach są wyłączone – test zadziała, ale radio może przy tym coś otworzyć. X5 System wtedy sam wróci.)", 18);
        } else opis("✓ Zapamiętane. Od teraz te przyciski działają w X5 System tak, jak w Ustawieniach → Kierownica.", 22);
        LinearLayout lista = Ui.pion(g, 0);
        for (int i = 0; i < PRZYCISKI.length; i++) {
            LinearLayout w = Ui.poziom(g, 0);
            boolean teraz = i == klawNr;
            w.addView(Ui.tekst(g, PRZYCISKI[i][1], 21, teraz ? m.txt : m.sub, teraz ? Ui.J500 : Ui.J400), Ui.lp(360, Ui.WRAP));
            String st = i < klawNr ? (klawOpis[i] == null ? "— pominięty" : "✓  " + klawOpis[i]) : teraz ? "← teraz" : "";
            w.addView(Ui.tekst(g, st, 21, i < klawNr && klawOpis[i] != null ? 0xFF3DBE87 : teraz ? m.akcent : m.dim, Ui.J400));
            lista.addView(w, Ui.lp(Ui.MATCH, 40));
        }
        tresc.addView(lista, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
        if (klawNr < PRZYCISKI.length) {
            przycisk(dol, "Nic się nie dzieje – pomiń", false, () -> {
                g.dopiszDiag("KIEROWNICA " + PRZYCISKI[klawNr][0] + " → brak sygnału (pominięty)");
                klawOpis[klawNr] = null; klawKody[klawNr] = 0; klawNr++;
                if (klawNr == PRZYCISKI.length) zapiszKlawisze();
                g.zbuduj();
            });
        } else {
            przycisk(dol, "Jeszcze raz", false, () -> { klawNr = 0; g.zbuduj(); });
            if (tylkoKierownica) przycisk(dol, "Gotowe", true, () -> g.koniecTestu("kierownica"));
            else przycisk(dol, "Dalej", true, () -> dalej(K_FM));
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

    private void krokFm() {
        tytul("Radio FM");
        if (etap == 0) {
            opis("Stuknij przycisk – włączy się radio. Nic nie rób: po 6 sekundach X5 System wróci sam.", 24);
            przycisk(dol, "Włącz radio FM", true, () -> otworzIWroc("RADIO FM", () -> {
                if (!g.uruchomCicho(Odtwarzacz.P_FM)) g.dopiszDiag("RADIO FM: nie da się uruchomić");
            }, 6000));
            przycisk(dol, "Pomiń", false, () -> dalej(K_DAB));
        } else if (etap == 1) {
            opis("Czekaj… X5 System zaraz wróci.", 24);
        } else {
            opis("Słuchaj radia. Stuknij przycisk, posłuchaj i odpowiedz.   X5 System widzi teraz: " + coWidac(), 20);
            sprawdzStacje("Następna stacja – sposób 1", "Radio FM – sposób 1 (polecenie dla radia)",
                    () -> g.dopiszDiag("RADIO FM sposób 1: " + DiagDodatki.radio(g, "com.imotor.radio.ACITON_NEXT_STATION")));
            sprawdzStacje("Następna stacja – sposób 2", "Radio FM – sposób 2 (przez odtwarzacz)",
                    () -> g.dopiszDiag("RADIO FM sposób 2: " + g.odt.nastepnyPrzez(Odtwarzacz.P_FM)));
            przycisk(dol, "Dalej", true, () -> { odp.put("Radio FM – X5 widział", coWidac()); dalej(K_DAB); });
        }
    }

    /** Wiersz: [przycisk]  Zmieniła się?  [Tak] [Nie] */
    private void sprawdzStacje(String guzik, String klucz, Runnable akcja) {
        Motyw m = g.m;
        LinearLayout r = Ui.poziom(g, 14);
        r.setGravity(Gravity.CENTER_VERTICAL);
        przycisk(r, guzik, false, () -> { akcja.run(); odp.put(klucz + " – stuknięto", "tak"); });
        r.addView(Ui.tekst(g, "Stacja się zmieniła?", 21, m.txt, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 18, 0, 4, 0));
        String wybrana = odp.get(klucz);
        for (String o : new String[] { "Tak", "Nie" }) {
            boolean akt = o.equals(wybrana);
            TextView c = Ui.tekst(g, (akt ? "✓  " : "") + o, 20, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
            c.setGravity(Gravity.CENTER); c.setPadding(26, 0, 26, 0);
            c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 26, m.akcent, 2) : Ui.pelne(0, 26, m.ciemny ? 0x33FFFFFF : 0x2E000000, 1));
            c.setOnClickListener(v -> { odp.put(klucz, o); g.dopiszDiag("ODPOWIEDŹ – " + klucz + ": " + o); g.zbuduj(); });
            r.addView(c, Ui.lp(Ui.WRAP, 56));
        }
        tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 0));
    }

    private void krokAplikacja(String nazwa, String pkg, String instrukcja, String guzik, String pytanieTxt, int nastepny, long ms) {
        tytul(nazwa);
        if (etap == 0) {
            opis(instrukcja, 24);
            przycisk(dol, guzik, true, () -> otworzIWroc(nazwa.toUpperCase(), () -> {
                if (!g.uruchomCicho(pkg)) g.dopiszDiag(nazwa + ": nie da się uruchomić " + pkg);
            }, ms));
            przycisk(dol, "Pomiń", false, () -> dalej(nastepny));
        } else if (etap == 1) {
            opis("Czekaj… X5 System zaraz wróci.", 24);
        } else {
            opis("X5 System widzi teraz: " + coWidac(), 20);
            pytanie(nazwa, pytanieTxt, "Tak", "Nie", "Nie wiem");
            przycisk(dol, "Dalej", true, () -> { odp.put(nazwa + " – X5 widział", coWidac()); dalej(nastepny); });
        }
    }

    private void krokCan() {
        tytul("Drzwi i światła");
        opis("Zrób po kolei, spokojnie:\n1.  Otwórz i zamknij drzwi kierowcy.\n2.  Włącz i wyłącz światła mijania.\n3.  Wciśnij i puść hamulec.\n\nPotem stuknij „Zrobione”.", 24);
        przycisk(dol, "Pomiń", false, () -> { odp.put("Drzwi i światła", "pominięte"); dalej(K_KONIEC); });
        przycisk(dol, "Zrobione", true, () -> { odp.put("Drzwi i światła", "zrobione"); g.dopiszDiag("DRZWI/ŚWIATŁA: koniec"); dalej(K_KONIEC); });
    }

    /** Nawigacja: otwieramy ją, kierowca ustawia dowolny cel; gdy przyjdą wskazówki, X5 System wraca i pokazuje, co dostał. */
    private void krokNawigacja() {
        Motyw m = g.m;
        tytul("Nawigacja");
        String pkg = g.nawiPakiet();
        String nazwa = pkg.isEmpty() ? "" : g.nazwaAplikacji(pkg);
        if (pkg.isEmpty()) {
            opis("Na radiu nie ma aplikacji do nawigacji. Zainstaluj OsmAnd (przycisk niżej otworzy Sklep Play), potem wróć do testu.", 24);
            przycisk(dol, "Pomiń", false, () -> { odp.put("Nawigacja", "brak aplikacji"); dalej(K_CAN); });
            przycisk(dol, "Zainstaluj OsmAnd", true, () -> g.sklep("net.osmand"));
            return;
        }
        if (etap == 0) {
            opis("Stuknij przycisk – otworzy się " + nazwa + ". Wpisz dowolny cel (np. „Zamek Lublin”) i włącz prowadzenie. "
                    + "Nic więcej nie rób: X5 System sam wróci, gdy nawigacja zacznie prowadzić.", 24);
            przycisk(dol, "Pomiń", false, () -> { odp.put("Nawigacja", "pominięta"); dalej(K_CAN); });
            przycisk(dol, "Otwórz " + nazwa, true, () -> {
                etap = 1;
                nawiStart = System.currentTimeMillis();
                g.dopiszDiag("NAWIGACJA: otwieram " + pkg);
                g.uruchomCicho(pkg);
                czekajNaNawigacje();
                g.zbuduj();
            });
        } else if (etap == 1) {
            opis("Ustaw cel w nawigacji i włącz prowadzenie – X5 System wróci sam.", 24);
            przycisk(dol, "Wróciłem ręcznie – dalej", true, () -> { etap = 2; g.zbuduj(); });
        } else {
            String[] n = Sluchacz.nawigacja;
            if (n == null) {
                opis("X5 System nie dostał z nawigacji żadnych wskazówek (" + nazwa + " ich nie wysyła albo prowadzenie się nie zaczęło).", 22);
            } else {
                opis("Tak X5 System pokaże to na Starcie, w kafelku mapy:", 22);
                LinearLayout pod = Ui.pion(g, 6);
                pod.setPadding(22, 16, 22, 16);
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
                tresc.addView(pod, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 12, 0, 0));
            }
            pytanie("Nawigacja – zgadza się z aplikacją", "Czy to zgadza się z tym, co pokazywała nawigacja?", "Tak", "Nie", "Nic nie było");
            opis("Po teście zakończ prowadzenie: stuknij mapę na Starcie → w nawigacji „Zakończ”.", 18);
            przycisk(dol, "Dalej", true, () -> dalej(K_CAN));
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
        tytul("Gotowe – raport");
        LinearLayout r = Ui.poziom(g, 36);
        r.setGravity(Gravity.TOP);
        String ip = Serwer.adres();
        ImageView qr = new ImageView(g);
        if (ip != null) qr.setImageBitmap(g.kodQR("http://" + ip + ":" + Serwer.PORT + "/", 300));
        r.addView(qr, Ui.lp(300, 300));
        LinearLayout k = Ui.pion(g, 14);
        String[] kroki = ip == null
                ? new String[] { "Radio nie ma Wi-Fi – połącz je z hotspotem iPhone'a i wejdź tu jeszcze raz (Ustawienia → Diagnostyka → Pokaż kod)." }
                : new String[] { "1.  Zeskanuj kod aparatem iPhone'a.", "2.  Otworzy się strona „X5 System " + BuildConfig.VERSION_NAME + "” – stuknij „Pobierz raport”.",
                        "3.  Plik x5-diagnostyka.txt wyślij do Claude w czacie.", "Kod znajdziesz też później: Ustawienia → Diagnostyka." };
        for (String s : kroki) {
            TextView t = Ui.tekst(g, s, 23, m.sub, Ui.J400);
            t.setSingleLine(false);
            k.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        if (Serwer.blad != null) k.addView(Ui.tekst(g, "Strona w radiu nie działa: " + Serwer.blad, 20, 0xFFFF6B5A, Ui.J400));
        r.addView(k, Ui.lpW(0, Ui.WRAP, 1));
        tresc.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 20, 0, 0));
        przycisk(dol, "Zakończ", true, () -> g.koniecTestu("diagnostyka"));
    }
}
