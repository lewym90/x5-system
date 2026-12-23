package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Wygląd ekranu rozmowy (od 1.23): cały ekran, pasek na dole przy prowadzeniu, „Nieodebrane”. Stan trzyma Rozmowa. */
final class RozmowaEkran {
    private static final int W = Styl.W, HE = Styl.H;
    /** Góra doku w każdym wyglądzie: pasek leży dokładnie na doku i nie zasłania prędkości, ograniczenia ani manewru. */
    static int dok(String styl) { switch (styl) { case StartNowy.CERAMIKA: return 574; case StartNowy.NASTROJ: return 614; case StartNowy.SZYBA: return 608; default: return 604; } }
    static int paskaY(Motyw m) { return dok(m.styl) - 14; }
    static View widok;                                         // to, co teraz na ekranie (testy: zrzuty)
    private static WindowManager wm; private static View wOknie; private static Context wCzym;
    private static String klucz = "";
    private static TextView czas; private static String przedCzasem = ""; private static Suwak suwak; private static TextView suwakLiczba;

    private final Context c; private final Motyw m;
    private RozmowaEkran(Context c, Motyw m) { this.c = c; this.m = m; }

    // ================================================================== okno
    static boolean widac() { return wOknie != null; }

    /** Buduje i pokazuje to, co wynika ze stanu; gdy nic się nie zmieniło – nic nie robi. */
    static void pokaz(Context app) {
        boolean nieod = Rozmowa.pokazNieodebrane();
        boolean ma = Rozmowa.wlaczony(app) && !Rozmowa.kamera && (nieod || Rozmowa.stan != Rozmowa.BRAK && !Rozmowa.pomin);
        if (!ma) { zdejmij(); return; }
        boolean pelny = !nieod && !Rozmowa.pasek;
        Motyw m = Motyw.teraz(app);
        Rozmowa.Osoba o = nieod ? Rozmowa.nieodebrane : Rozmowa.osoba;
        String k = nieod + "|" + pelny + "|" + Rozmowa.stan + Rozmowa.druga + Rozmowa.klawiatura + Rozmowa.wyciszony + Rozmowa.naIphonie() + "|" + o.numer + o.nazwa + o.typ + o.spotkanie + (o.zdjecie != null) + "|" + Rozmowa.uwaga + Rozmowa.robi + "|"
                + (Rozmowa.klawiatura ? Rozmowa.wybrane : "") + (nieod ? Rozmowa.kiedyNieodebrane() : "") + (Rozmowa.czekajaca == null ? "" : Rozmowa.czekajaca.kto()) + m.styl + m.ciemny + m.kolor;
        if (k.equals(klucz) && widok != null) return;
        Ui.czcionkiStylu(app, m.styl);
        czas = null; suwak = null; suwakLiczba = null;
        Context cx = Klawisze.ja != null ? Klawisze.ja : app;
        RozmowaEkran e = new RozmowaEkran(cx, m);
        FrameLayout w = pelny ? e.pelny(o) : e.pasek(o, nieod);
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(w);
        klucz = k; widok = w; tik();
        naEkran(cx, w, pelny, paskaY(m));
    }

    private static void naEkran(Context cx, View w, boolean pelny, int py) {
        View stary = wOknie; WindowManager swm = wm;
        int typ = Klawisze.ja != null ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY : android.os.Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        wOknie = null;
        if (Klawisze.ja != null || Settings.canDrawOverlays(cx)) try {
            WindowManager n = (WindowManager) cx.getSystemService(Context.WINDOW_SERVICE);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(W, pelny ? HE : HE - py, typ,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    pelny ? PixelFormat.OPAQUE : PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START; lp.x = 0; lp.y = pelny ? 0 : py;
            n.addView(w, lp);
            wm = n; wOknie = w; wCzym = cx;
        } catch (Throwable t) { Rozmowa.log("okno: " + t.getClass().getSimpleName() + " " + t.getMessage()); }
        // stare schodzi dopiero, gdy nowe jest na miejscu – inaczej mignąłby fabryczny ekran
        if (stary != null) { final View s = stary; s.postDelayed(() -> { try { swm.removeView(s); } catch (Throwable ignored) { } }, wOknie == null ? 0 : 60); }
    }

    static void zdejmij() {
        View s = wOknie; wOknie = null; widok = null; klucz = ""; czas = null; suwak = null; suwakLiczba = null;
        if (s != null) try { wm.removeView(s); } catch (Throwable ignored) { }
    }

    /** Co sekundę: tylko czas rozmowy. */
    static void tik() { if (czas != null) { String t = przedCzasem + (Rozmowa.od > 0 ? Rozmowa.czas() : ""); if (!t.contentEquals(czas.getText())) czas.setText(t); } }

    static void suwak() { if (suwak != null) { suwak.ustaw(Rozmowa.glos); suwakLiczba.setText(String.valueOf(Rozmowa.glos)); } }

    // ================================================================== cały ekran
    private FrameLayout pelny(Rozmowa.Osoba o) {
        FrameLayout e = new FrameLayout(c);
        GradientDrawable t = new GradientDrawable(); t.setGradientType(GradientDrawable.RADIAL_GRADIENT); t.setGradientRadius(950); t.setGradientCenter(0.25f, 0.2f);
        int bg = 0xFF000000 | m.bg; t.setColors(new int[] { mieszaj(bg, m.ciemny ? 0xFFFFFFFF : 0xFFFFFFFF, m.ciemny ? 0.10f : 0.55f), bg });
        t.setDither(true); e.setBackground(t); e.setClickable(true);
        if (Rozmowa.stan == Rozmowa.DZWONI) dzwoni(e, o); else rozmowa(e, o);
        return e;
    }

    private void dzwoni(FrameLayout e, Rozmowa.Osoba o) {
        boolean sp = !o.spotkanie.isEmpty(); int y = sp ? 0 : 44;
        Ui.w(e, zdjecie(o, 230), 70, 72 + y, 230, 230);
        Ui.w(e, tekst(!Rozmowa.robi.isEmpty() ? Rozmowa.robi : Rozmowa.druga ? "Dzwoni druga osoba" : "Dzwoni", 28, m.akcent, Ui.J500), 350, 70 + y, 860, 36);
        TextView n = tekst("", 78, m.txt, Ui.J500); nazwisko(n, o.kto(), 870, 78, 44, 32); n.setGravity(Gravity.CENTER_VERTICAL);
        Ui.w(e, n, 348, 112 + y, 880, 96);
        String pod = (o.nazwa.isEmpty() ? "" : Telefon.ladny(o.numer)) + (o.typ.isEmpty() ? "" : (o.nazwa.isEmpty() ? "" : ", ") + o.typ);
        if (Rozmowa.druga) pod = pod.isEmpty() ? "Tamta rozmowa poczeka" : pod + ". Tamta rozmowa poczeka";
        Ui.w(e, Ui.auto(tekst(pod, 32, m.sub, Ui.J400), 20), 352, 216 + y, 870, 42);
        if (sp) {
            LinearLayout k = Ui.poziom(c, 24); k.setPadding(30, 0, 30, 0); k.setBackground(Ui.karta(m));
            k.addView(Ui.ikona(c, R.drawable.ic_calendar, m.akcent, 46), Ui.lp(46, 46));
            LinearLayout s = Ui.pion(c, 4);
            s.addView(Ui.auto(tekst(o.spotkanie, 29, m.txt, Ui.J500), 20), Ui.lp(Ui.MATCH, Ui.WRAP)); s.addView(Ui.auto(tekst(o.opis, 23, m.sub, Ui.J400), 18), Ui.lp(Ui.MATCH, Ui.WRAP));
            k.addView(s, Ui.lpW(0, Ui.WRAP, 1));
            Ui.w(e, k, 350, 292, 860, 120);
        }
        boolean rob = !Rozmowa.robi.isEmpty();
        Ui.w(e, kolorowy("Odrzuć", true, 46, 66, 36, rob, Rozmowa::odrzuc), 40, 468, 590, 208);
        Ui.w(e, kolorowy("Odbierz", false, 46, 66, 36, rob, Rozmowa::odbierz), 650, 468, 590, 208);
    }

    private void rozmowa(FrameLayout e, Rozmowa.Osoba o) {
        boolean kon = Rozmowa.stan == Rozmowa.KONIEC, wyb = Rozmowa.stan == Rozmowa.WYBIERA, tel = Rozmowa.naIphonie();
        Ui.w(e, zdjecie(o, 150), 48, 44, 150, 150);
        String cz = Rozmowa.stan == Rozmowa.TRWA && Rozmowa.od > 0 ? "" : kon ? "Koniec" : wyb ? "Dzwonię…" : "Trwa";
        int sz = 540;
        TextView n = tekst("", 56, m.txt, Ui.J500); Ui.dopasuj(n, o.kto(), sz, 56, 28, 1); n.setGravity(Gravity.CENTER_VERTICAL);
        Ui.w(e, n, 232, 48, sz + 6, 72);
        String pod = !Rozmowa.uwaga.isEmpty() ? Rozmowa.uwaga : !Rozmowa.robi.isEmpty() ? Rozmowa.robi : Rozmowa.czekajaca != null ? "Czeka: " + Rozmowa.czekajaca.kto() : !o.spotkanie.isEmpty() ? o.spotkanie + (o.opis.isEmpty() ? "" : ", " + o.opis) : (o.nazwa.isEmpty() ? "" : Telefon.ladny(o.numer)) + (o.typ.isEmpty() ? "" : (o.nazwa.isEmpty() ? "" : ", ") + o.typ);
        TextView p = tekst("", 28, Rozmowa.uwaga.isEmpty() ? m.sub : m.akcent, Ui.J400); Ui.dopasuj(p, pod, sz, 26, 20, 2);
        Ui.w(e, p, 235, 124, sz + 6, 80);
        czas = tekst(cz, 72, m.akcent, Ui.J500); czas.setFontFeatureSettings("tnum"); czas.setGravity(Gravity.END | Gravity.CENTER_VERTICAL); przedCzasem = cz;
        Ui.auto(czas, 30);
        Ui.w(e, czas, 790, 62, 280, 92);
        LinearLayout z = Ui.pion(c, 2); z.setGravity(Gravity.CENTER); z.setBackground(Ui.kafel(m)); z.setContentDescription("Zwiń rozmowę do paska");
        z.addView(Ui.ikona(c, R.drawable.ic_zwin, m.txt, 38), Ui.lp(38, 38)); z.addView(tekst("Zwiń", 22, m.txt, Ui.J500), Ui.lp(Ui.WRAP, Ui.WRAP));
        z.setOnClickListener(v -> Rozmowa.zwin(true)); StartNowy.nacisk(z);
        Ui.w(e, z, 1104, 52, 136, 112);
        if (Rozmowa.klawiatura) { klawiatura(e, kon); return; }
        LinearLayout[] b = { duzy(Rozmowa.wyciszony ? R.drawable.ic_mik : R.drawable.ic_mik_nie, Rozmowa.wyciszony ? "Włącz mikrofon" : "Wycisz mnie", Rozmowa.wyciszony, () -> Rozmowa.wycisz(!Rozmowa.wyciszony)),
                duzy(R.drawable.ic_klaw, "Klawiatura", false, () -> { Rozmowa.wybrane = ""; Rozmowa.klawiatura = true; Rozmowa.odswiez(); }),
                duzy(tel ? R.drawable.ic_car : R.drawable.ic_komorka, tel ? "Do auta" : "Na telefon", tel, () -> Rozmowa.przenies(!Rozmowa.naIphonie())) };
        for (int i = 0; i < 3; i++) { if (kon || wyb && i == 2) { b[i].setAlpha(.45f); b[i].setClickable(false); } Ui.w(e, b[i], 40 + i * 404, 232, 392, 148); }
        LinearLayout g = Ui.poziom(c, 28); g.setPadding(34, 0, 34, 0); g.setBackground(Ui.kafel(m));
        if (tel) { g.setGravity(Gravity.CENTER); g.addView(Ui.ikona(c, R.drawable.ic_komorka, m.akcent, 40), Ui.lp(40, 40)); g.addView(tekst("Rozmawiasz przez iPhone'a", 27, m.txt, Ui.J500)); }
        else {
            g.addView(Ui.ikona(c, R.drawable.ic_glos, m.akcent, 44), Ui.lp(44, 44)); g.addView(tekst("Głośność rozmowy", 27, m.txt, Ui.J400));
            suwakLiczba = tekst(String.valueOf(Math.max(0, Rozmowa.glos)), 27, m.txt, Ui.J500); suwakLiczba.setGravity(Gravity.END);
            final TextView l = suwakLiczba;
            suwak = new Suwak(c, m, Rozmowa.glos, Rozmowa.glosMax, v -> { l.setText(String.valueOf(v)); Rozmowa.ustawGlos(v); });
            g.addView(suwak, Ui.lpW(0, 100, 1)); g.addView(suwakLiczba, Ui.lp(46, Ui.WRAP));
        }
        Ui.w(e, g, 40, 398, 1200, 112);
        Ui.w(e, kolorowy(kon ? "Rozłączono" : "Rozłącz", true, 42, 58, 32, kon || Rozmowa.robi.equals("Rozłączam…"), Rozmowa::rozlacz), 40, 530, 1200, 150);
    }

    private void klawiatura(FrameLayout e, boolean kon) {
        TextView w = tekst("", 46, m.txt, Ui.J500); Ui.dopasuj(w, Rozmowa.wybrane.isEmpty() ? "Wybierz cyfry" : Rozmowa.wybrane, 380, Rozmowa.wybrane.isEmpty() ? 28 : 46, 24, 1);
        if (Rozmowa.wybrane.isEmpty()) w.setTextColor(m.dim);
        w.setGravity(Gravity.CENTER); w.setBackground(Ui.kafel(m)); w.setPadding(16, 0, 16, 0);
        Ui.w(e, w, 40, 226, 430, 108);
        Ui.w(e, duzy(R.drawable.ic_zwin, "Schowaj cyfry", false, () -> { Rozmowa.klawiatura = false; Rozmowa.odswiez(); }), 40, 350, 430, 148);
        Ui.w(e, kolorowy("Rozłącz", true, 36, 48, 32, kon || Rozmowa.robi.equals("Rozłączam…"), Rozmowa::rozlacz), 40, 530, 430, 150);
        String kl = "123456789*0#";
        for (int i = 0; i < 12; i++) {
            final char x = kl.charAt(i);
            TextView b = tekst(String.valueOf(x), 44, m.txt, Ui.J500); b.setGravity(Gravity.CENTER); b.setBackground(Ui.kafel(m));
            b.setOnClickListener(v -> Rozmowa.klawisz(x)); StartNowy.nacisk(b);
            Ui.w(e, b, 494 + (i % 3) * 252, 226 + (i / 3) * 115, 242, 109);
        }
    }

    // ================================================================== pasek
    private FrameLayout pasek(Rozmowa.Osoba o, boolean nieod) {
        FrameLayout e = new FrameLayout(c); e.setClipChildren(false);
        LinearLayout k = Ui.poziom(c, 20); k.setPadding(24, 0, 18, 0);
        Drawable karta = Ui.karta(m);
        k.setBackground(m.styl.equals(StartNowy.CERAMIKA) ? karta : new LayerDrawable(new Drawable[] { Ui.pelne(0xFF000000 | m.bg, OtwarteAplikacje.promien(m.styl), 0, 0), karta }));
        int wys = Math.min(134, 708 - dok(m.styl)), s = Math.min(nieod ? 82 : 92, wys - 22), g = Math.min(100, wys - 18);
        k.addView(zdjecie(o, s), Ui.lp(s, s));
        LinearLayout t = Ui.pion(c, 2);
        TextView n = tekst("", nieod ? 29 : 36, m.txt, Ui.J500); Ui.dopasuj(n, o.kto(), nieod ? 700 : 560, nieod ? 29 : wys < 110 ? 32 : 36, 24, 1); t.addView(n, Ui.lp(Ui.MATCH, Ui.WRAP));
        boolean dz = Rozmowa.stan == Rozmowa.DZWONI;
        String pod = nieod ? Rozmowa.kiedyNieodebrane() : !Rozmowa.uwaga.isEmpty() ? Rozmowa.uwaga : !Rozmowa.robi.isEmpty() ? Rozmowa.robi : dz ? (Rozmowa.druga ? "Dzwoni druga osoba" : "Dzwoni") + (o.spotkanie.isEmpty() ? "" : ". " + o.spotkanie)
                : Rozmowa.stan == Rozmowa.KONIEC ? "Koniec rozmowy" : Rozmowa.stan == Rozmowa.WYBIERA ? "Dzwonię…" : Rozmowa.naIphonie() ? "Przez iPhone'a  " : "Rozmowa  ";
        TextView p = Ui.auto(tekst(pod, nieod ? 21 : 23, m.sub, Ui.J400), 17); t.addView(p, Ui.lp(Ui.MATCH, 30));
        if (!nieod && Rozmowa.stan == Rozmowa.TRWA && Rozmowa.uwaga.isEmpty() && Rozmowa.robi.isEmpty()) { czas = p; przedCzasem = pod; }
        k.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        if (nieod) {
            if (!o.numer.isEmpty()) k.addView(kolorowy("Oddzwoń", false, 25, 32, 24, false, Rozmowa::oddzwon), Ui.lp(200, Math.min(82, g)));
            FrameLayout x = new FrameLayout(c); x.setBackground(Ui.kafel(m)); x.setContentDescription("Zamknij"); x.addView(Ui.ikona(c, R.drawable.ic_x, m.txt, 32), new FrameLayout.LayoutParams(32, 32, Gravity.CENTER));
            x.setOnClickListener(v -> Rozmowa.zamknijNieodebrane()); StartNowy.nacisk(x); k.addView(x, Ui.lp(82, Math.min(82, g)));
        } else {
            if (dz) {
                boolean rob = !Rozmowa.robi.isEmpty();
                k.addView(kolorowy("Odrzuć", true, 27, 38, 24, rob, Rozmowa::odrzuc), Ui.lp(218, g)); k.addView(kolorowy("Odbierz", false, 27, 38, 24, rob, Rozmowa::odbierz), Ui.lp(218, g));
            } else {
                boolean kon = Rozmowa.stan == Rozmowa.KONIEC;
                LinearLayout w = maly(Rozmowa.wyciszony ? R.drawable.ic_mik : R.drawable.ic_mik_nie, Rozmowa.wyciszony ? "Włącz mikrofon" : "Wycisz mnie", Rozmowa.wyciszony, () -> Rozmowa.wycisz(!Rozmowa.wyciszony));
                if (kon) { w.setAlpha(.45f); w.setClickable(false); }
                k.addView(w, Ui.lp(218, g)); k.addView(kolorowy(kon ? "Koniec" : "Rozłącz", true, 27, 38, 24, kon || Rozmowa.robi.equals("Rozłączam…"), Rozmowa::rozlacz), Ui.lp(218, g));
                if (!kon) { k.setContentDescription("Pokaż całą rozmowę"); k.setOnClickListener(v -> Rozmowa.zwin(false)); }
            }
        }
        Ui.w(e, k, 16, 14, 1248, wys);
        return e;
    }

    // ================================================================== klocki
    private TextView tekst(String t, float px, int k, Typeface f) { return Ui.tekst(c, t, px, k, f); }

    /** Imię jak największe w jednej linii; długie – w dwóch, zamiast „…”. */
    private static void nazwisko(TextView n, String t, int szer, int maks, int min, int wDwoch) {
        android.text.TextPaint p = new android.text.TextPaint(n.getPaint()); p.setTextSize(min);
        if (p.measureText(t) <= szer) Ui.dopasuj(n, t, szer, maks, min, 1); else Ui.dopasuj(n, t, szer, wDwoch, 28, 2);
    }

    static int mieszaj(int a, int b, float x) { int w = 0xFF; for (int s = 16; s >= 0; s -= 8) w = w << 8 | Math.round(((a >> s) & 255) * (1 - x) + ((b >> s) & 255) * x); return w; }

    private int promien(int r) { return m.styl.equals(StartNowy.ZEGARY) ? Math.min(r, 18) : m.styl.equals(StartNowy.KLASYCZNY) || m.styl.equals(StartNowy.SZYBA) ? Math.min(r, 22) : r; }

    /** Zielony albo czerwony przycisk ze słuchawką – kolory i napis te same w każdym wyglądzie, bo to najważniejsza decyzja na ekranie. */
    private LinearLayout kolorowy(String t, boolean zly, float px, int ik, int r, boolean zajety, Runnable co) {
        LinearLayout b = Ui.poziom(c, Math.round(px * .55f)); b.setGravity(Gravity.CENTER);
        b.setBackground(zly ? Ui.gradient(0xFFD0483F, 0xFF9E2C26, promien(r), 0, 0) : Ui.gradient(0xFF33915A, 0xFF236B42, promien(r), 0, 0));
        ImageView i = Ui.ikona(c, zly ? R.drawable.ic_rozlacz : R.drawable.ic_phone, 0xFFFFFFFF, ik);
        b.addView(i, Ui.lp(ik, ik)); b.addView(tekst(t, px, 0xFFFFFFFF, Ui.J500));
        if (zajety) b.setAlpha(.5f); else { b.setOnClickListener(v -> co.run()); StartNowy.nacisk(b); }
        return b;
    }

    private LinearLayout duzy(int ik, String t, boolean on, Runnable co) { return kafel(ik, t, on, co, 29, 50, 22, 270); }
    private LinearLayout maly(int ik, String t, boolean on, Runnable co) { return kafel(ik, t, on, co, 24, 36, 12, 140); }
    private LinearLayout kafel(int ik, String t, boolean on, Runnable co, float px, int i, int gap, int szer) {
        LinearLayout b = Ui.poziom(c, gap); b.setGravity(Gravity.CENTER); b.setPadding(12, 0, 12, 0); b.setBackground(on ? Ui.kafelAkcent(m) : Ui.kafel(m));
        int k = on ? m.naAkc : m.txt; b.addView(Ui.ikona(c, ik, k, i), Ui.lp(i, i));
        TextView n = tekst("", px, k, Ui.J500); Ui.dopasuj(n, t, szer, px, 18, 2); b.addView(n);
        b.setOnClickListener(v -> co.run()); StartNowy.nacisk(b);
        return b;
    }

    /** Zdjęcie z kontaktów, a bez niego kółko z inicjałami (nieznany numer – słuchawka). */
    private View zdjecie(Rozmowa.Osoba o, int s) {
        FrameLayout f = new FrameLayout(c);
        if (o.zdjecie != null) { f.addView(new Kolo(c, o.zdjecie), new FrameLayout.LayoutParams(s, s)); return f; }
        boolean cer = m.styl.equals(StartNowy.CERAMIKA);
        int a = cer ? Ceramika.miedz1(m.ciemny) : StartNowy.jasniej(m.akcent), b = cer ? Ceramika.miedz2(m.ciemny) : m.akcent;
        f.setBackground(Ui.gradient(a, b, s / 2f, 0, 0));
        double lum = (0.3 * ((b >> 16) & 255) + 0.59 * ((b >> 8) & 255) + 0.11 * (b & 255));
        int k = cer || lum < 140 ? 0xFFFFFFFF : 0xFF1E150C;
        String in = o.nazwa.isEmpty() ? "" : Telefon.inicjaly(o.nazwa);
        if (in.isEmpty() || !Character.isLetter(in.charAt(0))) f.addView(Ui.ikona(c, R.drawable.ic_phone, k, s / 2), new FrameLayout.LayoutParams(s / 2, s / 2, Gravity.CENTER));
        else { TextView t = tekst(in, s * .38f, k, Ui.J600); t.setGravity(Gravity.CENTER); f.addView(t, new FrameLayout.LayoutParams(s, s, Gravity.CENTER)); }
        return f;
    }

    private static final class Kolo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final Bitmap b;
        Kolo(Context c, Bitmap b) { super(c); this.b = b; }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); float k = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
            Matrix x = new Matrix(); x.setScale(k, k); x.postTranslate((w - b.getWidth() * k) / 2, (h - b.getHeight() * k) / 2); s.setLocalMatrix(x); p.setShader(s);
        }
        @Override protected void onDraw(Canvas c) { c.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f, p); }
    }

    /** Suwak głośności: łapie się w dowolnym miejscu, zmiana idzie od razu. */
    static final class Suwak extends View {
        private final Drawable tlo, pel; private final Paint k = new Paint(Paint.ANTI_ALIAS_FLAG); private final int max; private int v; private final java.util.function.IntConsumer co;
        Suwak(Context c, Motyw m, int v, int max, java.util.function.IntConsumer co) {
            super(c); this.v = Math.max(0, v); this.max = Math.max(2, max); this.co = co;
            tlo = Ui.pelne(m.ciemny ? 0x2EFFFFFF : 0x26000000, 6, 0, 0); pel = Ui.pelne(m.akcent, 6, 0, 0);
            k.setColor(m.ciemny ? 0xFFFFFFFF : m.akcent); setContentDescription("Głośność rozmowy");
        }
        void ustaw(int x) { v = Math.max(0, x); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), y = getHeight() / 2, r = 19; float x = r + (w - 2f * r) * Math.min(1, v / (float) max);
            tlo.setBounds(r, y - 6, w - r, y + 6); tlo.draw(c); pel.setBounds(r, y - 6, Math.round(x), y + 6); pel.draw(c); c.drawCircle(x, y, r, k);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) return true;
            int n = Math.max(1, Math.min(max, Math.round((e.getX() - 19) / Math.max(1, getWidth() - 38f) * max)));
            if (n != v) { v = n; invalidate(); co.accept(n); }
            return true;
        }
    }
}
