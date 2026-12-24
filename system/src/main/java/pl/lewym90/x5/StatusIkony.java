package pl.lewym90.x5;

import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Ikonki przy zegarze na każdym ekranie (od 1.11, cztery od 1.25 – doszedł mikrofon asystenta):
 *  • dwa suwaki – „Szybkie ustawienia” (jasność, wygląd, wygaszenie, Bluetooth),
 *  • stos aplikacji (od 1.12.1, zamiast Wi-Fi – radio łączy się z hotspotem samo) – otwiera panel „Otwarte aplikacje” (od 1.14 własny, OtwarteAplikacje)
 *    (karty, zamykanie przesunięciem, „Wyczyść wszystko”); radio nie ma takiego przycisku, był tylko na jego pulpicie,
 *  • teczka – jazda służbowa: stuknięcie zaczyna zapis trasy (teczka w kolorze akcentu), drugie stuknięcie pyta o koniec.
 * Ekran wskazuje zegar (kotwicę); ikonki same stają obok jego cyfr – z prawej albo z lewej, w rzędzie albo dwa na dwa –
 * i w kolorze zegara, więc pasują do każdego wyglądu. Przesuwają się, gdy zmienia się szerokość godziny.
 */
final class StatusIkony {
    interface Warunek { boolean teraz(); }

    private static final class Kotwica {
        TextView v; boolean zLewej, pion; Warunek kiedy;
    }

    private final Glowna g;
    private final List<Kotwica> kotwice = new ArrayList<>();
    private FrameLayout grupa;
    private FrameLayout szybkie, stos, teczka, mik;
    /** Ekran Pogoda: ciemne szkło pod ikonkami zamiast barw wyglądu – leżą na niebie. */
    boolean naNiebie = false;
    private ImageView ivSzybkie, ivStos, ivTeczka, ivMik;
    private static final int MIK_X = 1050;
    private int rozm = 42, odst = 10, ileIkon = 4;
    /** Ciaśniejsze ikonki – gdy obok zegara jest mało miejsca (karta w „Mapie”). */
    StatusIkony male() { rozm = 38; odst = 6; return this; }
    private Kotwica aktywna;
    private int kolor = 0xFFFFFFFF;
    /** Przezroczysta warstwa na całym ekranie – w swoim onLayout (po zegarach) stawia ikonki obok cyfr. */
    private FrameLayout nakladka;

    StatusIkony(Glowna g) { this.g = g; }

    /** Ikonki obok tego zegara. zLewej – przed cyframi (zegar wyrównany do prawej); pion – dwa na dwa. */
    StatusIkony przy(TextView zegar, boolean zLewej, boolean pion) { return przy(zegar, zLewej, pion, null); }

    /** Jak wyżej, ale tylko gdy warunek jest spełniony (np. duża liczba w „Szybie” to zegar tylko bez prowadzenia). */
    StatusIkony przy(TextView zegar, boolean zLewej, boolean pion, Warunek kiedy) {
        if (zegar == null) return this;
        Kotwica k = new Kotwica();
        k.v = zegar; k.zLewej = zLewej; k.pion = pion; k.kiedy = kiedy;
        kotwice.add(k);
        zegar.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (nakladka != null) nakladka.requestLayout(); }
        });
        return this;
    }

    /** Wołane na końcu budowania ekranu: dokłada ikonki do ekranu i ustawia je przy pierwszym widocznym zegarze. */
    void dodaj() {
        FrameLayout e = g.ekran;
        if (kotwice.isEmpty() || e == null) return;
        if (kotwice.get(0).pion) { rozm = 40; odst = 6; }
        grupa = new FrameLayout(g);
        szybkie = new FrameLayout(g);
        ivSzybkie = new ImageView(g);
        szybkie.addView(ivSzybkie, new FrameLayout.LayoutParams(24, 24, Gravity.CENTER));
        szybkie.setOnClickListener(v -> g.pokazSzybkie());
        StartNowy.nacisk(szybkie);
        stos = new FrameLayout(g);
        ivStos = new ImageView(g);
        stos.addView(ivStos, new FrameLayout.LayoutParams(24, 24, Gravity.CENTER));
        stos.setOnClickListener(v -> stos());
        teczka = new FrameLayout(g);
        ivTeczka = new ImageView(g);
        teczka.addView(ivTeczka, new FrameLayout.LayoutParams(24, 24, Gravity.CENTER));
        teczka.setOnClickListener(v -> teczka());
        mik = new FrameLayout(g); ivMik = new ImageView(g);
        boolean osobno = g.biezacy.equals("start") && g.m.styl.equals(StartNowy.CERAMIKA);   // „Ceramika”: obok daty jest wcięcie, mikrofon stoi przy pogodzie
        mik.addView(ivMik, new FrameLayout.LayoutParams(osobno ? 30 : 24, osobno ? 30 : 24, Gravity.CENTER));
        mik.setOnClickListener(v -> Asystent.zacznij(g, "przycisk")); StartNowy.nacisk(mik);
        StartNowy.nacisk(stos);
        StartNowy.nacisk(teczka);
        // większe pole dotyku niż widać (radio w jeździe)
        grupa.addView(szybkie, new FrameLayout.LayoutParams(rozm, rozm));
        grupa.addView(stos, new FrameLayout.LayoutParams(rozm, rozm));
        grupa.addView(teczka, new FrameLayout.LayoutParams(rozm, rozm));
        if (osobno) Ui.w(e, mik, MIK_X, 12, 58, 58); else grupa.addView(mik, new FrameLayout.LayoutParams(rozm, rozm));
        ileIkon = osobno ? 3 : 4;
        grupa.setVisibility(View.INVISIBLE);
        nakladka = new FrameLayout(g) {
            @Override protected void onMeasure(int w, int h) { kierunek(); super.onMeasure(w, h); }
            @Override protected void onLayout(boolean zm, int l, int t, int r, int b) { ustaw(); super.onLayout(zm, l, t, r, b); }
        };
        nakladka.addView(grupa, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        e.addView(nakladka, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        odswiez();
    }

    /** Ekran się przebudowuje – stare ikonki znikają razem z nim. */
    void usun() {
        nakladka = null;
        grupa = null;
        kotwice.clear();
    }

    /** Przed mierzeniem: przy którym zegarze stoją ikonki – od tego zależy, czy w rzędzie, czy dwa na dwa, i ich kolor. */
    private void kierunek() {
        Kotwica k = wybierz();
        if (k == null || k == aktywna) return;
        aktywna = k;
        for (int i = 0; i < grupa.getChildCount(); i++) {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) grupa.getChildAt(i).getLayoutParams();
            p.leftMargin = (kwadrat(k) ? i % 2 : i) * (rozm + odst); p.topMargin = kwadrat(k) ? i / 2 * (rozm + odst) : 0; grupa.getChildAt(i).setLayoutParams(p);
        }
        int kol = k.v.getCurrentTextColor();
        if (kol != kolor) { kolor = kol; odswiez(); }
    }

    /** Cztery ikonki dwa na dwa tam, gdzie obok zegara jest wąsko. */
    private boolean kwadrat(Kotwica k) { return k.pion || ileIkon == 4 && !k.zLewej && g.m.styl.equals(StartNowy.MAPA); }

    private Kotwica wybierz() {
        for (Kotwica k : kotwice) {
            if (!k.v.isShown() || k.v.getText().length() == 0) continue;
            if (k.kiedy != null && !k.kiedy.teraz()) continue;
            return k;
        }
        return null;
    }

    /** Położenie ikonek: obok cyfr zegara, w połowie ich wysokości (z onLayout warstwy – zegary są już ułożone). */
    private void ustaw() {
        if (grupa == null) return;
        Kotwica k = wybierz();
        if (k == null || k.v.getWidth() == 0) { grupa.setVisibility(View.INVISIBLE); return; }
        if (k != aktywna) kierunek();
        TextView v = k.v;
        float x = 0, y = 0;
        View w = v;
        while (w != null && w != g.ekran) {
            x += w.getLeft() - (w == v ? 0 : w.getScrollX()) + w.getTranslationX();
            y += w.getTop() - (w == v ? 0 : w.getScrollY()) + w.getTranslationY();
            ViewParent p = w.getParent();
            w = p instanceof View ? (View) p : null;
        }
        if (w == null) { grupa.setVisibility(View.INVISIBLE); return; }
        // szerokość cyfr z pomiaru, położenie z wyrównania – nie z Layout: jednoliniowy zegar bez skracania układa tekst
        // w bardzo szerokim pasie (VERY_WIDE) i przesuwa go dopiero przy rysowaniu
        float sz = v.getPaint().measureText(v.getText().toString());
        float od = v.getCompoundPaddingLeft(), doo = v.getWidth() - v.getCompoundPaddingRight();
        int poz = Gravity.getAbsoluteGravity(v.getGravity(), v.getLayoutDirection()) & Gravity.HORIZONTAL_GRAVITY_MASK;
        float lewy = poz == Gravity.RIGHT ? doo - sz : poz == Gravity.CENTER_HORIZONTAL ? (od + doo - sz) / 2 : od;
        float prawy = lewy + sz;
        Rect cyfra = new Rect();
        v.getPaint().getTextBounds("0", 0, 1, cyfra);
        float srodek = v.getBaseline() + (cyfra.top + cyfra.bottom) / 2f;
        int odstep = Math.round(Math.max(12, v.getTextSize() * 0.14f));
        int gw = kwadrat(k) ? 2 * rozm + odst : rozm * ileIkon + (ileIkon - 1) * odst, gh = kwadrat(k) ? gw : rozm;
        int nx = Math.round(k.zLewej ? x + lewy - odstep - gw : x + prawy + odstep);
        int ny = Math.round(y + srodek - gh / 2f);
        // w trakcie układania warstwy – same marginesy, bez ponownego requestLayout
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) grupa.getLayoutParams();
        lp.leftMargin = nx; lp.topMargin = ny;
        if (grupa.getVisibility() != View.VISIBLE) grupa.setVisibility(View.VISIBLE);
    }

    /** Kiedy po starcie radia pojawił się internet (do raportu – czy hotspot iPhone'a łączy się sam). */
    static final StringBuilder HISTORIA = new StringBuilder();
    private static int ostatniStan = -1;

    static void zapiszZmiane(android.content.Context c) {
        int n = internet(c);
        if (n == ostatniStan) return;
        ostatniStan = n;
        long s = android.os.SystemClock.elapsedRealtime() / 1000;
        if (HISTORIA.length() > 4000) HISTORIA.setLength(0);
        HISTORIA.append("  ").append(s / 60).append(" min ").append(s % 60).append(" s od włączenia radia: ")
                .append(n == 2 ? "internet jest" : n == 1 ? "Wi-Fi bez internetu" : "brak internetu").append('\n');
    }

    // ================================================================== stan
    /** Stan internetu: 2 = jest, 1 = Wi-Fi bez internetu, 0 = brak. */
    static int internet(android.content.Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            if (n == null) return 0;
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc == null) return 0;
            return nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? 2 : 1;
        } catch (Throwable e) { return 0; }
    }

    void odswiez() {
        if (grupa == null) return;
        Motyw m = g.m;
        boolean cer = m.styl.equals(StartNowy.CERAMIKA);
        if (naNiebie) cer = false;
        ivSzybkie.setImageResource(R.drawable.ic_szybkie);
        ivSzybkie.setColorFilter(kolor);
        szybkie.setBackground(cer ? Ceramika.owal(m.ciemny) : tlo(false));
        szybkie.setContentDescription("Szybkie ustawienia");
        ivStos.setImageResource(R.drawable.ic_stos);
        ivStos.setColorFilter(kolor);
        ivStos.setAlpha(1f);
        stos.setBackground(cer ? Ceramika.owal(m.ciemny) : tlo(false));
        stos.setContentDescription("Otwarte aplikacje");
        ivMik.setImageResource(R.drawable.ic_mik); ivMik.setColorFilter(ileIkon == 3 ? m.akcent : kolor);
        mik.setBackground(cer ? Ceramika.owal(m.ciemny) : tlo(false)); mik.setContentDescription("Powiedz polecenie");
        boolean trwa = Kilometrowka.trwa(g);
        ivTeczka.setImageResource(R.drawable.ic_teczka);
        ivTeczka.setColorFilter(trwa ? m.naAkc : kolor);
        ivTeczka.setAlpha(1f);
        teczka.setBackground(trwa ? (cer ? Ceramika.owalAkcent(m.ciemny) : StartNowy.owal(m.akcent, 0, 0)) : cer ? Ceramika.owal(m.ciemny) : tlo(false));
        teczka.setContentDescription(trwa ? "Jazda służbowa – trwa" : "Jazda służbowa");
        if (cer) Ceramika.bezPrzycinania(grupa);
    }

    /** Delikatne kółko w kolorze zegara – widać je na zdjęciu, drodze i plamach okładki, w jasnym i ciemnym. */
    private Drawable tlo(boolean pelne) {
        if (naNiebie) return StartNowy.owal(0x570A0E18, 0x42FFFFFF, 1);
        int a = kolor & 0x00FFFFFF;
        return StartNowy.owal(0x1A000000 | a, 0x40000000 | a, 1);
    }

    // ================================================================== stuknięcia
    /** Własny panel „Otwarte aplikacje” (od 1.14) – systemowej listy ostatnich aplikacji to radio nie pokazuje (test 1.13.1). */
    private void stos() {
        OtwarteAplikacje.zapisz("panel otwarty, na liście " + OtwarteAplikacje.lista(g).size());
        g.pokazOtwarte();
    }

    private void teczka() {
        if (Kilometrowka.trwa(g)) { Okna.koniecJazdy(g); return; }
        if (g.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            g.toast("Najpierw zezwól na lokalizację – bez niej radio nie policzy kilometrów");
            g.requestPermissions(new String[] { android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION }, 1);
            return;
        }
        Kilometrowka.zacznij(g);
        Jazda.start(g);
        g.toast("Jazda służbowa – zapisuję trasę");
        odswiez();
    }
}
