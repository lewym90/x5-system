package pl.lewym90.x5;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Okna na środku ekranu (od 1.10): kod do połączenia z Serwerem X5 (klawiatura cyfr) i kod QR do otwarcia na iPhonie. */
final class Okna {
    private Okna() {}

    private static FrameLayout zaslona(Glowna g, int szer, LinearLayout karta) {
        FrameLayout z = new FrameLayout(g);
        z.setBackgroundColor(g.m.ciemny ? 0xB3000000 : 0x8C3C3530);
        z.setClickable(true);
        z.setTranslationZ(500);
        z.setTag("okno");
        z.setOnClickListener(v -> zamknij(z));
        karta.setClickable(true);
        z.addView(karta, new FrameLayout.LayoutParams(szer, Ui.WRAP, Gravity.CENTER));
        Ui.w(g.ekran, z, 0, 0, Styl.W, Styl.H);
        if (g.m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(z);
        return z;
    }

    static void zamknij(View z) { ViewGroup p = (ViewGroup) z.getParent(); if (p != null) p.removeView(z); }

    /** Czy na ekranie jest otwarte okno (wtedy nie przebudowujemy ekranu pod nim). */
    static boolean otwarte(Glowna g) {
        if (g.ekran == null) return false;
        for (int i = 0; i < g.ekran.getChildCount(); i++) if ("okno".equals(g.ekran.getChildAt(i).getTag())) return true;
        return false;
    }

    private static LinearLayout karta(Glowna g, String tytul, String opis) {
        Motyw m = g.m;
        LinearLayout k = Ui.pion(g, 0);
        k.setPadding(34, 28, 34, 28);
        k.setBackground(Ui.karta(m));
        k.addView(Ui.tekst(g, tytul, 28, m.txt, Ui.J500));
        if (!opis.isEmpty()) {
            TextView o = Ui.tekst(g, opis, 18, m.sub, Ui.J400);
            o.setSingleLine(false); o.setMaxLines(3);
            k.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
        }
        return k;
    }

    private static TextView klawisz(Glowna g, String t, boolean glowny) {
        Motyw m = g.m;
        TextView b = Ui.tekst(g, t, 30, glowny ? m.naAkc : m.txt, Ui.J500);
        b.setGravity(Gravity.CENTER);
        b.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
        StartNowy.nacisk(b);
        return b;
    }

    /** Kod 6 cyfr z `sudo x5 paruj` → klucz radia. */
    static void kod(Glowna g) {
        Motyw m = g.m;
        LinearLayout k = karta(g, "Połącz z Serwerem X5", "Na serwerze wpisz: sudo x5 paruj – i przepisz tu 6 cyfr.");
        StringBuilder kod = new StringBuilder();
        TextView pole = Ui.tekst(g, "", 44, m.txt, Ui.J600);
        pole.setGravity(Gravity.CENTER);
        pole.setLetterSpacing(0.3f);
        k.addView(pole, Ui.lpM(Ui.MATCH, 70, 0, 16, 0, 6));
        TextView stan = Ui.tekst(g, "", 18, 0xFFE0533F, Ui.J400);
        stan.setGravity(Gravity.CENTER);
        k.addView(stan, Ui.lp(Ui.MATCH, Ui.WRAP));
        Runnable pokaz = () -> {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 6; i++) s.append(i < kod.length() ? kod.charAt(i) : '·');
            pole.setText(s);
        };
        pokaz.run();
        FrameLayout[] z = new FrameLayout[1];
        String[] kl = { "1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "Połącz" };
        for (int r = 0; r < 4; r++) {
            LinearLayout w = Ui.poziom(g, 12);
            for (int c = 0; c < 3; c++) {
                String t = kl[r * 3 + c];
                TextView b = klawisz(g, t, t.equals("Połącz"));
                if (t.equals("Połącz")) b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 22);
                b.setOnClickListener(v -> {
                    stan.setText("");
                    if (t.equals("⌫")) { if (kod.length() > 0) kod.setLength(kod.length() - 1); }
                    else if (t.equals("Połącz")) {
                        if (kod.length() < 6) { stan.setText("Wpisz 6 cyfr"); return; }
                        stan.setTextColor(m.sub); stan.setText("Łączę…");
                        SerwerX5.paruj(g, kod.toString(), (ok, odp) -> {
                            if (ok) {
                                zamknij(z[0]);
                                g.toast("Radio połączone z Serwerem X5");
                                g.dopiszDiag("SERWER X5: połączone");
                                Jazda.start(g);
                                g.zbuduj();
                            } else { stan.setTextColor(0xFFE0533F); stan.setText(odp); }
                        });
                        return;
                    } else if (kod.length() < 6) kod.append(t);
                    pokaz.run();
                });
                w.addView(b, Ui.lpW(0, 74, 1));
            }
            k.addView(w, Ui.lpM(Ui.MATCH, 74, 0, r == 0 ? 14 : 12, 0, 0));
        }
        z[0] = zaslona(g, 520, k);
    }

    /** Kod QR adresu – do zeskanowania aparatem iPhone'a (strona kilometrówki itp.). */
    static void qr(Glowna g, String tytul, String opis, String url) {
        LinearLayout k = karta(g, tytul, opis);
        ImageView iv = new ImageView(g);
        iv.setImageBitmap(g.kodQR(url, 300));
        LinearLayout.LayoutParams lp = Ui.lpM(300, 300, 0, 18, 0, 0);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        k.addView(iv, lp);
        TextView zam = klawisz(g, "Zamknij", false);
        zam.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 20);
        k.addView(zam, Ui.lpM(Ui.MATCH, 58, 0, 18, 0, 0));
        FrameLayout z = zaslona(g, 520, k);
        zam.setOnClickListener(v -> zamknij(z));
    }

    // ================================================================== kilometrówka (od 1.11)
    /** Stuknięcie świecącej teczki: koniec jazdy służbowej (albo jedziemy dalej). */
    static void koniecJazdy(Glowna g) {
        Motyw m = g.m;
        double km = Kilometrowka.kmTeraz(g);
        long od = Kilometrowka.odKiedy(g);
        String opis = "od " + new java.text.SimpleDateFormat("H:mm", Glowna.PL).format(new java.util.Date(od)) + "  ·  "
                + String.format(Glowna.PL, "%.1f km", km) + " do tej pory";
        LinearLayout k = karta(g, "Jazda służbowa", opis);
        TextView o = Ui.tekst(g, "Jazda kończy się też sama, gdy zgasisz auto.", 17, m.dim, Ui.J400);
        o.setSingleLine(false); o.setMaxLines(2);
        k.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
        LinearLayout r = Ui.poziom(g, 12);
        TextView dalej = klawisz(g, "Jadę dalej", false), koniec = klawisz(g, "Zakończ jazdę", true);
        dalej.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 21);
        koniec.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 21);
        r.addView(dalej, Ui.lpW(0, 64, 1));
        r.addView(koniec, Ui.lpW(0, 64, 1));
        k.addView(r, Ui.lpM(Ui.MATCH, 64, 0, 22, 0, 0));
        FrameLayout z = zaslona(g, 560, k);
        dalej.setOnClickListener(v -> zamknij(z));
        koniec.setOnClickListener(v -> {
            zamknij(z);
            Kilometrowka.Trasa t = Kilometrowka.zakoncz(g, false);
            if (t == null) g.toast("Nic nie zapisano – auto nie ruszyło");
            else g.toast(String.format(Glowna.PL, "Zapisano: %.1f km", t.km) + (t.dokad.isEmpty() ? "" : " – " + t.dokad));
            if (g.status != null) g.status.odswiez();
        });
    }

    /** Pole tekstowe z klawiaturą radia (cel wyjazdu, numer rejestracyjny…). */
    static void tekst(Glowna g, String tytul, String opis, String wartosc, int typ, java.util.function.Consumer<String> zapisz) {
        Motyw m = g.m;
        LinearLayout k = karta(g, tytul, opis);
        android.widget.EditText pole = new android.widget.EditText(g);
        pole.setText(wartosc);
        pole.setSelection(pole.getText().length());
        pole.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 26);
        pole.setTextColor(m.txt);
        pole.setHintTextColor(m.dim);
        pole.setTypeface(Ui.J400);
        pole.setSingleLine(true);
        pole.setInputType(typ);
        pole.setPadding(20, 0, 20, 0);
        pole.setBackground(Ui.pelne(0xFF000000 | m.bg, 14, m.akcentA(0x99), 2));   // nieprzezroczyste – w „Nastroju” karta jest szklana
        k.addView(pole, Ui.lpM(Ui.MATCH, 68, 0, 18, 0, 0));
        LinearLayout r = Ui.poziom(g, 12);
        TextView anuluj = klawisz(g, "Anuluj", false), ok = klawisz(g, "Zapisz", true);
        anuluj.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 21);
        ok.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 21);
        r.addView(anuluj, Ui.lpW(0, 62, 1));
        r.addView(ok, Ui.lpW(0, 62, 1));
        k.addView(r, Ui.lpM(Ui.MATCH, 62, 0, 18, 0, 0));
        FrameLayout z = zaslona(g, 640, k);
        // okno wyżej – pod nim wysuwa się klawiatura radia
        ((FrameLayout.LayoutParams) k.getLayoutParams()).gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        ((FrameLayout.LayoutParams) k.getLayoutParams()).topMargin = 40;
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) g.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        Runnable chowaj = () -> { try { imm.hideSoftInputFromWindow(pole.getWindowToken(), 0); } catch (Throwable ignored) { } };
        anuluj.setOnClickListener(v -> { chowaj.run(); zamknij(z); });
        ok.setOnClickListener(v -> { chowaj.run(); zamknij(z); zapisz.accept(pole.getText().toString().trim()); });
        pole.requestFocus();
        pole.post(() -> { try { imm.showSoftInput(pole, 0); } catch (Throwable ignored) { } });
    }

    /** Kody QR kilometrówki (miesiąc jazd służbowych). */
    static void kodyKilometrowki(Glowna g, String miesiac, java.util.List<String> kody, int tras, double km) {
        kodyNaTelefon(g, "Kilometrówka na telefon – " + miesiac,
                tras + " " + Komputer.odmiana(tras, "jazda", "jazdy", "jazd") + ", " + String.format(Glowna.PL, "%.1f km", km), kody, "Kilometrówka → „Skanuj z radia”", "jazdy same trafią");
    }

    /** Tankowania i wydatki z Komputera (od 1.19), terminy z Serwisu (od 1.20). */
    static void kodyKomputera(Glowna g) {
        int[] n = Komputer.doWyslania(g);
        String o = n[0] == 0 ? "" : n[0] + " " + Komputer.odmiana(n[0], "tankowanie", "tankowania", "tankowań");
        if (n[1] > 0) o += (o.isEmpty() ? "" : ", ") + n[1] + " " + Komputer.odmiana(n[1], "wydatek", "wydatki", "wydatków");
        if (n[2] > 0) o += (o.isEmpty() ? "" : ", ") + n[2] + " " + Komputer.odmiana(n[2], "termin", "terminy", "terminów");
        kodyNaTelefon(g, "Komputer na telefon", o, Kilometrowka.kody(Komputer.eksport(g)), "Paliwo → „Z radia”", "wpisy same trafią");
    }

    /** Kody zmieniają się same co 2 s; aparat iPhone'a łapie pierwszy, resztę zbiera Dziennik Auta. */
    private static void kodyNaTelefon(Glowna g, String tytul, String opis, java.util.List<String> kody, String gdzie, String co) {
        Motyw m = g.m;
        int ile = kody.size();
        LinearLayout k = karta(g, tytul, opis + (ile > 1 ? ". " + ile + " " + Komputer.odmiana(ile, "kod", "kody", "kodów") + (Komputer.odmiana(ile, "", "a", "").isEmpty() ? " zmienia się samo." : " zmieniają się same.") : "."));
        LinearLayout r = Ui.poziom(g, 26);
        r.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(g);
        r.addView(iv, Ui.lp(420, 420));
        LinearLayout kroki = Ui.pion(g, 12);
        String[] t = {
                "1. Na iPhonie otwórz Dziennik Auta → " + gdzie + ".",
                ile > 1 ? "2. Trzymaj iPhone'a przy tym ekranie, aż zbierze wszystkie kody (" + ile + ")"+ " – zmieniają się same." : "2. Skieruj aparat na kod – " + co + " do Dziennika.",
                "Możesz też użyć zwykłego aparatu: stuknij żółty link, otworzy się Dziennik Auta.",
        };
        for (String x : t) {
            TextView tv = Ui.tekst(g, x, 18, m.sub, Ui.J400);
            tv.setSingleLine(false); tv.setMaxLines(4);
            kroki.addView(tv, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        TextView licz = Ui.tekst(g, "", 22, m.txt, Ui.J500);
        kroki.addView(licz, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
        r.addView(kroki, Ui.lpW(0, Ui.WRAP, 1));
        k.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
        TextView zam = klawisz(g, "Zamknij", false);
        zam.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 20);
        k.addView(zam, Ui.lpM(Ui.MATCH, 58, 0, 16, 0, 0));
        FrameLayout z = zaslona(g, 900, k);
        android.graphics.Bitmap[] b = new android.graphics.Bitmap[ile];
        for (int i = 0; i < ile; i++) b[i] = g.kodQR(kody.get(i), 420);
        int[] nr = { 0 };
        Runnable[] krok = new Runnable[1];
        krok[0] = () -> {
            if (z.getParent() == null) return;
            iv.setImageBitmap(b[nr[0]]);
            licz.setText(ile > 1 ? "Kod " + (nr[0] + 1) + " z " + ile : "");
            nr[0] = (nr[0] + 1) % ile;
            if (ile > 1) iv.postDelayed(krok[0], 2000);
        };
        krok[0].run();
        zam.setOnClickListener(v -> zamknij(z));
    }
}
