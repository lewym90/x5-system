package pl.lewym90.x5;

import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Warstwa nad każdym ekranem (od 1.10): pigułka „Nowa wersja – zainstaluj”, ostrzeżenie o fotoradarze / odcinkowym pomiarze
 * i karta SMS-a z iPhone'a. Stan trzyma tu – po przebudowie ekranu (zmiana wyglądu, motywu) wraca na swoje miejsce.
 */
final class Wierzch {
    private final Glowna g;
    private FrameLayout warstwa;
    // stan
    private Fotoradary.Alert foto;
    private String smsKto, smsNumer, smsTekst;
    private int odlozona = 0;   // wersja, którą właściciel odłożył („Później”)
    private final Runnable schowajSms = () -> { smsKto = null; rysuj(); };

    Wierzch(Glowna g) { this.g = g; }

    /** Po każdej przebudowie ekranu. */
    void doEkranu() {
        warstwa = new FrameLayout(g);
        warstwa.setTranslationZ(400);
        Ui.w(g.ekran, warstwa, 0, 0, Styl.W, Styl.H);
        rysuj();
    }

    void aktualizacja() { rysuj(); }

    void alert(Fotoradary.Alert a) {
        boolean bylo = foto != null;
        foto = a;
        if (a == null && !bylo) return;
        rysuj();
    }

    void sms(String kto, String numer, String tekst) {
        smsKto = kto; smsNumer = numer; smsTekst = tekst;
        g.h.removeCallbacks(schowajSms);
        g.h.postDelayed(schowajSms, 30000);
        rysuj();
        if (Motyw.prefs(g).getBoolean("sms_czytaj", true)) g.nawi.powiedz("Wiadomość od " + kto + ". " + tekst);
        g.dopiszDiag("SMS: od " + (numer.isEmpty() ? "nieznany" : "numer") + ", " + tekst.length() + " znaków");
    }

    private void rysuj() {
        if (warstwa == null || warstwa.getParent() == null) return;
        warstwa.removeAllViews();
        Motyw m = g.m;
        boolean start = "start".equals(g.biezacy);
        int y = start ? 10 : 92;
        // 1. nowa wersja
        String nowa = Aktualizacja.nowa;
        // w Ustawieniach → Do zrobienia / System nowa wersja jest już na liście z przyciskiem – pigułka by ją dublowała
        boolean naLiscie = "ustawienia".equals(g.biezacy) && ("dozrobienia".equals(g.sekcja) || "system".equals(g.sekcja));
        if ((nowa != null && Aktualizacja.nowaKod != odlozona && !naLiscie) || Aktualizacja.pobiera) {
            String t = Aktualizacja.pobiera ? "Pobieram X5 System " + nowa + (Aktualizacja.procent >= 0 ? " – " + Aktualizacja.procent + "%" : "…")
                    : Aktualizacja.blad != null ? "Aktualizacja: " + Aktualizacja.blad : "Nowa wersja " + nowa + " – stuknij, żeby zainstalować";
            LinearLayout p = pigulka(m, true);
            p.addView(Ui.ikona(g, R.drawable.ic_store, m.naAkc, 24), Ui.lp(24, 24));
            TextView tv = Ui.auto(Ui.tekst(g, t, 19, m.naAkc, Ui.J500), 14);
            p.addView(tv, Ui.lpW(0, Ui.WRAP, 1));
            if (!Aktualizacja.pobiera) {
                TextView x = Ui.tekst(g, "Później", 17, m.naAkc, Ui.J400);
                x.setAlpha(0.8f);
                x.setPadding(14, 8, 4, 8);
                x.setOnClickListener(v -> { odlozona = Aktualizacja.nowaKod; Aktualizacja.blad = null; rysuj(); });
                p.addView(x);
            }
            p.setOnClickListener(v -> Aktualizacja.instaluj(g));
            dodaj(p, 560, y, 52);
            y += 62;
        }
        // 2. fotoradar / odcinkowy / kamera na czerwonym / zgłoszenie
        if (foto != null) {
            Fotoradary.Alert a = foto;
            int czer = 0xFFD8322A, ramka = a.typ == 'c' ? 0xFFE89B1C : a.typ == 'z' ? m.akcent : czer;
            LinearLayout p = new LinearLayout(g);
            p.setOrientation(LinearLayout.HORIZONTAL);
            p.setGravity(Gravity.CENTER_VERTICAL);
            p.setPadding(12, 0, 26, 0);
            p.setBackground(a.alarm ? Ui.pelne(czer, 40, 0, 0) : Ui.pelne(m.ciemny ? 0xF5151515 : 0xFAFFFFFF, 40, (ramka & 0xFFFFFF) | 0xE6000000, 3));
            p.addView(new Znak(g, a.typ, a.limit, a.alarm), Ui.lpM(58, 58, 0, 0, 14, 0));
            int kol = a.alarm ? 0xFFFFFFFF : m.txt;
            LinearLayout tx = Ui.pion(g, 0);
            tx.addView(Ui.auto(Ui.tekst(g, a.tytul, 18, a.alarm ? 0xEBFFFFFF : m.sub, Ui.J500), 14), Ui.lp(Ui.MATCH, Ui.WRAP));
            tx.addView(Ui.auto(Ui.tekst(g, a.opis, 25, kol, Ui.J600), 16), Ui.lp(Ui.MATCH, Ui.WRAP));
            p.addView(tx, Ui.lpW(0, Ui.WRAP, 1));
            if (a.typ == 'z' && a.idZgloszenia != null) { final String id = a.idZgloszenia; p.setOnClickListener(v -> Fotoradary.cofnij(g, id)); StartNowy.nacisk(p); }
            dodaj(p, 560, y, 80);
            y += 90;
        }
        // 3. SMS
        if (smsKto != null) {
            LinearLayout k = Ui.pion(g, 0);
            k.setPadding(28, 22, 28, 20);
            k.setBackground(Ui.karta(m));
            LinearLayout gl = Ui.poziom(g, 12);
            gl.setGravity(Gravity.CENTER_VERTICAL);
            gl.addView(Ui.ikona(g, R.drawable.ic_phone, m.akcent, 24), Ui.lp(24, 24));
            gl.addView(Ui.auto(Ui.tekst(g, "Wiadomość · " + smsKto, 22, m.txt, Ui.J500), 16), Ui.lpW(0, Ui.WRAP, 1));
            k.addView(gl);
            TextView t = Ui.tekst(g, "", 24, m.txt, Ui.J400);
            Ui.dopasuj(t, smsTekst, 640 - 56, 24, 18, 4);
            k.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 12, 0, 0));
            LinearLayout r = Ui.poziom(g, 12);
            r.setGravity(Gravity.END);
            final String nr = smsNumer, kto = smsKto;
            if (!nr.isEmpty()) r.addView(przycisk("Zadzwoń", true, () -> { smsKto = null; rysuj(); g.zadzwon(nr, kto); }), Ui.lp(Ui.WRAP, 58));
            r.addView(przycisk("Zamknij", false, () -> { smsKto = null; rysuj(); }), Ui.lp(Ui.WRAP, 58));
            k.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(640, Ui.WRAP);
            lp.leftMargin = (Styl.W - 640) / 2; lp.topMargin = Math.max(y, 150);
            warstwa.addView(k, lp);
        }
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(warstwa);
    }

    private LinearLayout pigulka(Motyw m, boolean akcent) {
        LinearLayout p = new LinearLayout(g);
        p.setOrientation(LinearLayout.HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(22, 0, 18, 0);
        p.setBackground(akcent ? Ui.kafelAkcent(m) : Ui.kafel(m));
        ((LinearLayout) p).setDividerPadding(0);
        StartNowy.nacisk(p);
        return p;
    }

    private void dodaj(View v, int szer, int y, int wys) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(szer, wys);
        lp.leftMargin = (Styl.W - szer) / 2; lp.topMargin = y;
        warstwa.addView(v, lp);
        if (v instanceof LinearLayout) ((LinearLayout) v).setDividerPadding(0);
        if (v instanceof LinearLayout && ((LinearLayout) v).getChildCount() > 1) {
            View a = ((LinearLayout) v).getChildAt(0);
            ((LinearLayout.LayoutParams) a.getLayoutParams()).rightMargin = 12;
        }
    }

    private View przycisk(String t, boolean glowny, Runnable r) {
        Motyw m = g.m;
        TextView b = Ui.tekst(g, t, 20, glowny ? m.naAkc : m.txt, Ui.J500);
        b.setGravity(Gravity.CENTER);
        b.setPadding(28, 0, 28, 0);
        b.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
        b.setOnClickListener(v -> r.run());
        StartNowy.nacisk(b);
        return b;
    }

    static Intent dzwon(String numer) { return new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + numer)); }

    /**
     * Znak w pigułce: fotoradar / odcinkowy – tarcza ograniczenia (czerwony pierścień, liczba; odcinkowy z paskiem „Ø”),
     * bez limitu – aparat; kamera na czerwonym – sygnalizator; zgłoszenie – znaczek „+”. Rysowany, bez obrazków.
     */
    static final class Znak extends View {
        private final char typ; private final int limit; private final boolean alarm;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Znak(android.content.Context c, char typ, int limit, boolean alarm) { super(c); this.typ = typ; this.limit = limit; this.alarm = alarm; }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f, cx = w / 2f, cy = h / 2f;
            if (typ == 'c') {
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(0xFF222222);
                c.drawRoundRect(cx - r * 0.42f, cy - r * 0.95f, cx + r * 0.42f, cy + r * 0.95f, r * 0.3f, r * 0.3f, p);
                int[] kol = { 0xFFFF3B30, 0xFF5A4A1A, 0xFF1F4A2A };
                for (int i = 0; i < 3; i++) { p.setColor(kol[i]); c.drawCircle(cx, cy - r * 0.58f + i * r * 0.58f, r * 0.22f, p); }
                return;
            }
            if (typ == 'z') {
                p.setStyle(android.graphics.Paint.Style.FILL); p.setColor(0xFF2E9E5B);
                c.drawCircle(cx, cy, r * 0.96f, p);
                p.setColor(0xFFFFFFFF); p.setStrokeWidth(r * 0.16f); p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                c.drawLine(cx - r * 0.42f, cy, cx + r * 0.42f, cy, p); c.drawLine(cx, cy - r * 0.42f, cx, cy + r * 0.42f, p);
                return;
            }
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, r * 0.97f, p);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setColor(alarm ? 0xFFB01E18 : 0xFFE0261E);
            p.setStrokeWidth(r * 0.2f);
            c.drawCircle(cx, cy, r * 0.86f, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xFF111111);
            if (limit > 0) {
                p.setTypeface(Ui.J600); p.setTextAlign(android.graphics.Paint.Align.CENTER);
                p.setTextSize(r * (limit >= 100 ? 0.78f : 0.95f));
                android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(String.valueOf(limit), cx, cy - (fm.ascent + fm.descent) / 2f - (typ == 'o' ? r * 0.12f : 0), p);
                if (typ == 'o') { p.setStrokeWidth(r * 0.1f); c.drawLine(cx - r * 0.38f, cy + r * 0.42f, cx + r * 0.38f, cy + r * 0.42f, p); }
            } else {   // aparat
                c.drawRoundRect(cx - r * 0.45f, cy - r * 0.22f, cx + r * 0.45f, cy + r * 0.32f, r * 0.1f, r * 0.1f, p);
                c.drawRect(cx - r * 0.18f, cy - r * 0.36f, cx + r * 0.12f, cy - r * 0.2f, p);
                p.setColor(0xFFFFFFFF); c.drawCircle(cx, cy + r * 0.05f, r * 0.15f, p);
            }
        }
    }
}
