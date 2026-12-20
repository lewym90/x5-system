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
        z.setOnClickListener(v -> zamknij(z));
        karta.setClickable(true);
        z.addView(karta, new FrameLayout.LayoutParams(szer, Ui.WRAP, Gravity.CENTER));
        Ui.w(g.ekran, z, 0, 0, Styl.W, Styl.H);
        if (g.m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(z);
        return z;
    }

    static void zamknij(View z) { ViewGroup p = (ViewGroup) z.getParent(); if (p != null) p.removeView(z); }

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
}
