package pl.lewym90.x5;

import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * „Sprawdź przyciski” (Ustawienia → Samochód): kierowca naciska po kolei przyciski kierownicy, X5 uczy się ich kodów.
 * Tyle zostało z dawnego „Testu w aucie” – pozostałe testy zrobiły swoje i od 1.18 ich nie ma.
 */
final class SprawdzKierownice {
    private static final String[][] PRZYCISKI = {
            { "▲", "strzałkę w górę  ▲" }, { "▼", "strzałkę w dół  ▼" }, { "głosowy", "przycisk głosowy" },
            { "R/T", "przycisk R/T" }, { "+", "głośniej  +" }, { "−", "ciszej  −" } };

    private final Glowna g;
    private int klawNr = 0;
    private final int[] klawKody = new int[PRZYCISKI.length];
    private final String[] klawOpis = new String[PRZYCISKI.length];
    private LinearLayout tresc, dol;

    SprawdzKierownice(Glowna g) { this.g = g; }

    boolean chceKlawisze() { return klawNr < PRZYCISKI.length; }

    boolean klawisz(KeyEvent e, boolean zUslugi) {
        int k = e.getKeyCode();
        boolean glosnosc = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && klawNr < PRZYCISKI.length) {
            final int nr = klawNr;
            klawKody[nr] = k;
            klawOpis[nr] = KeyEvent.keyCodeToString(k).replace("KEYCODE_", "") + " · kod " + k;
            g.dopiszDiag("KIEROWNICA " + PRZYCISKI[nr][0] + " → " + KeyEvent.keyCodeToString(k) + " (kod " + k + ", scan " + e.getScanCode() + ", " + (zUslugi ? "usługa dostępności" : "okno") + ")");
            klawNr++;
            g.h.postDelayed(() -> {
                if (g.naWierzchu() || g.kierownica != this) return;
                g.dopiszDiag("UWAGA: po przycisku " + PRZYCISKI[nr][0] + " radio otworzyło: " + Klawisze.naEkranie + " – wracam");
                g.wrocNaWierzch();
            }, 1500);
            if (klawNr == PRZYCISKI.length) zapiszKlawisze();
            g.h.post(g::zbuduj);
        }
        return !glosnosc;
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
        g.dopiszDiag("KIEROWNICA zapisano: " + wynik);
    }

    void buduj() {
        Motyw m = g.m;
        TextView wroc = Ui.tekst(g, "‹   Ustawienia", 21, m.txt, Ui.J500);
        wroc.setGravity(Gravity.CENTER); wroc.setBackground(Ui.kafel(m));
        wroc.setOnClickListener(v -> g.koniecKierownicy());
        Ui.w(g.ekran, wroc, 20, 14, 190, 58);
        FrameLayout karta = Ui.w(g.ekran, new FrameLayout(g), 20, 88, 1240, 612);
        karta.setBackground(Ui.karta(m));
        tresc = Ui.pion(g, 0); tresc.setPadding(40, 34, 40, 0);
        karta.addView(tresc, new FrameLayout.LayoutParams(Ui.MATCH, 490));
        dol = Ui.poziom(g, 14); dol.setGravity(Gravity.CENTER_VERTICAL | Gravity.END); dol.setPadding(40, 0, 40, 0);
        FrameLayout.LayoutParams ld = new FrameLayout.LayoutParams(Ui.MATCH, 76); ld.topMargin = 512;
        karta.addView(dol, ld);
        krokKierownica();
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
            uwaga("Stuknij „Gotowe”. Jeśli coś poszło nie tak – „Jeszcze raz”.");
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
            przycisk(dol, "Gotowe", true, () -> g.koniecKierownicy());
        }
    }

    private void tytul(String t) { tresc.addView(Ui.tekst(g, t, 40, g.m.txt, Ui.J500)); }

    /** Mała podpowiedź pod instrukcją. */
    private void uwaga(String t) {
        TextView v = Ui.tekst(g, "", 19, g.m.dim, Ui.J400);
        v.setSingleLine(false); v.setEllipsize(null); v.setLineSpacing(4, 1);
        v.setText(wyroznij("ⓘ  " + t));
        tresc.addView(v, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 18, 0, 0));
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
}
