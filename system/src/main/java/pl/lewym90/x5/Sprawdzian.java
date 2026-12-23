package pl.lewym90.x5;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static pl.lewym90.x5.Sterowanie.AUDIO;
import static pl.lewym90.x5.Sterowanie.H;
import static pl.lewym90.x5.Sterowanie.SPRZET;
import static pl.lewym90.x5.Sterowanie.U_AUDIO;
import static pl.lewym90.x5.Sterowanie.U_SPRZET;
import static pl.lewym90.x5.Sterowanie.audio;
import static pl.lewym90.x5.Sterowanie.log;
import static pl.lewym90.x5.Sterowanie.sprzet;
import static pl.lewym90.x5.Sterowanie.usl;
import static pl.lewym90.x5.Sterowanie.wolaj;
import static pl.lewym90.x5.Sterowanie.zapamietaj;

/**
 * „Sprawdź w aucie” (od 1.17) – zastąpił test „Sterowanie radiem”. Pięć niezależnych części: Antena, Dźwięk, Pasek głośności,
 * Rozmowa, Mikrofon. Zasady (ustalone z kierowcą 22.12):
 * – jeden ekran = jedna rzecz; to, co się sprawdza, działa, aż kierowca sam przełączy (nie „przez 3 sekundy”);
 * – pytanie jest od razu przy tej rzeczy, odpowiedź można zmienić, a „Inaczej” pozwala wpisać własne słowa;
 * – gdy radio odrzuci zmianę, X5 mówi to sam i o nic nie pyta;
 * – z każdego ekranu można wyjść do radia albo ustawień i wrócić dokładnie tu („Wróć do testu”);
 * – po każdej części wszystko wraca do ustawień kierowcy (także po awarii – Sterowanie.zapamietaj).
 */
final class Sprawdzian {
    static final int ANTENA = 0, DZWIEK = 1, PASEK = 2, ROZMOWA = 3, MIKROFON = 4;
    static final String[] NAZWY = { "Antena", "Dźwięk", "Pasek głośności", "Rozmowa", "Mikrofon" };
    private static final String[] OPISY = { "czy wzmocnienie anteny pomaga na trzeszczącą stację i co radio odbiera · 5 min", "bas, soprany, subwoofer, przód i tył na Twojej muzyce · 10 min",
            "czy widać już tylko jeden pasek · 2 min", "wyciszenie, głośność i przejście na iPhone'a · 5 min, ktoś musi odebrać", "czy X5 rozumie, co mówisz, także przy dmuchawie · 3 min" };
    private static final int[] IKONY = { R.drawable.ic_radio, R.drawable.ic_sliders, R.drawable.ic_eq, R.drawable.ic_phone, R.drawable.ic_pulse };
    static final String P_ODP = "spr_odp", P_ZROBIONE = "spr_zrobione_", PLIK = "sprawdzian.txt";

    // stan zostaje po przebudowie ekranu i po wyjściu do innej aplikacji
    static int czesc = -1, krok = 0;
    static boolean raport = false;
    static volatile String komunikat = null;       // co powiedziało radio (np. odmowa)
    static volatile boolean zajete = false;
    private static final ExecutorService TLO = Executors.newSingleThreadExecutor();

    /** Testy: poczekaj, aż radio odpowie na wszystko, co w kolejce. */
    static void poczekaj() throws Exception { TLO.submit(() -> { }).get(20, java.util.concurrent.TimeUnit.SECONDS); }

    private final Glowna g;
    private final Motyw m;
    private FrameLayout karta;
    private TextView zywy;                          // napis odświeżany co sekundę
    private Poziom poziom;

    Sprawdzian(Glowna g) { this.g = g; this.m = g.m; }

    // ================================================================== odpowiedzi i dziennik
    static Map<String, String> odpowiedzi(Context c) {
        Map<String, String> o = new LinkedHashMap<>();
        try { JSONArray a = new JSONArray(Motyw.prefs(c).getString(P_ODP, "[]")); for (int i = 0; i < a.length(); i++) o.put(a.getJSONArray(i).getString(0), a.getJSONArray(i).getString(1)); } catch (Throwable ignored) { }
        return o;
    }

    static void odpowiedz(Context c, String k, String v) {
        Map<String, String> o = odpowiedzi(c);
        o.put(k, v);
        JSONArray a = new JSONArray();
        for (Map.Entry<String, String> e : o.entrySet()) a.put(new JSONArray(Arrays.asList(e.getKey(), e.getValue())));
        Motyw.prefs(c).edit().putString(P_ODP, a.toString()).apply();
        log("  ODPOWIEDŹ – " + k + ": " + v);
    }

    private static File plik(Context c) { return new File(c.getFilesDir(), PLIK); }

    /** Dziennik części trafia do pliku od razu po jej zakończeniu – zgaszenie auta niczego nie kasuje. */
    static void zapiszDziennik(Context c) {
        String s = Sterowanie.zabierz();
        if (s.trim().isEmpty()) return;
        try (FileOutputStream o = new FileOutputStream(plik(c), plik(c).length() < 6_000_000)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } catch (Throwable ignored) { }
    }

    static String dziennik(Context c) {
        try (FileInputStream i = new FileInputStream(plik(c))) { return new String(Badanie.wszystko(i, (int) plik(c).length()), StandardCharsets.UTF_8); } catch (Throwable t) { return ""; }
    }

    static boolean cokolwiek(Context c) { for (int i = 0; i < 5; i++) if (kiedy(c, i) > 0) return true; return false; }
    static boolean wszystko(Context c) { for (int i = 0; i < 5; i++) if (kiedy(c, i) == 0) return false; return true; }
    static long kiedy(Context c, int i) { return Motyw.prefs(c).getLong(P_ZROBIONE + i, 0); }

    // ================================================================== wejście i wyjście z części
    private void wejdz(int nr) {
        if (kiedy(g, nr) > 0) {   // powtórka: stare odpowiedzi nie udają nowych (w dzienniku zostają)
            Map<String, String> o = odpowiedzi(g);
            for (String k : o.keySet().toArray(new String[0])) if (k.startsWith(NAZWY[nr].split(" ")[0])) o.remove(k);
            JSONArray a = new JSONArray();
            for (Map.Entry<String, String> x : o.entrySet()) a.put(new JSONArray(Arrays.asList(x.getKey(), x.getValue())));
            Motyw.prefs(g).edit().putString(P_ODP, a.toString()).apply();
        }
        if (nr == ANTENA) { przegladProc = -1; przegladStop = false; }
        if (nr == MIKROFON) mikrofonOdNowa();
        uzyte = false;
        czesc = nr; krok = 0; komunikat = null; zajete = false;
        Sterowanie.trwa = true;
        log("\n=== SPRAWDŹ W AUCIE – " + NAZWY[nr].toUpperCase(Glowna.PL) + " (" + new SimpleDateFormat("d.MM HH:mm", Glowna.PL).format(new Date()) + ", X5 " + BuildConfig.VERSION_NAME + ") ===");
        TLO.execute(() -> {
            Sterowanie.sluchaj(g.getApplicationContext());
            H.post(() -> { if (czesc == nr) start(nr); });
        });
        g.zbuduj();
    }

    private void start(int nr) {
        if (nr == ANTENA) antenaStart();
        if (nr == DZWIEK && Odblokuj.jest(g)) dzwiekStart();
        if (nr == PASEK) pasekStart();
        if (nr == ROZMOWA) Sterowanie.przygotujTelefon(g);
    }

    /** Koniec części (także przerwanej): wszystko wraca do ustawień kierowcy. */
    static void opusc(Glowna g, boolean zrobiona) {
        final int nr = czesc;
        if (nr < 0) return;
        final Context c = g.getApplicationContext();
        czesc = -1; krok = 0; komunikat = null; zajete = false;
        if (zrobiona) Motyw.prefs(c).edit().putLong(P_ZROBIONE + nr, System.currentTimeMillis()).apply();
        Odblokuj.przerwij(); przewodnikStop();
        pasekStop();
        nagrywa = false; przegladStop = true; przegladProc = -1;
        TLO.execute(() -> {
            if (nr == ANTENA && antenaByla != null) { sprzet("setRadioANT", antenaByla); log("  wzmocnienie anteny z powrotem: " + sprzet("isRadioANT")); antenaByla = null; }
            if (nr == DZWIEK) dzwiekWroc();
            if (nr == ROZMOWA) rozmowaWroc(c);
            if (nr == MIKROFON) { glosnoscWroc(); modelGotowy = false; Mowa.zwolnij(); }
            Sterowanie.zapomnij(c);
            Sterowanie.przestan(c);
            Sterowanie.trwa = false;
            log(zrobiona ? "  KONIEC części" : "  wyjście przed końcem części");
            zapiszDziennik(c);
        });
    }

    private void lista(boolean zrobiona) { opusc(g, zrobiona); g.zbuduj(); }

    void wstecz() {
        if (raport) { raport = false; g.zbuduj(); return; }
        if (czesc >= 0) { if (czesc == ANTENA && zajete && krok == 1) { przegladStop = true; return; } if (krok > 0 && !(czesc == ROZMOWA) && !zajete) { krok--; komunikat = null; g.zbuduj(); } else lista(false); return; }
        g.sekcja = "diagnostyka"; g.pokaz("ustawienia");
    }

    private static boolean uzyte = false;           // „Rozmowa”: pytanie dopiero po użyciu przycisku

    private void dalej() { uzyte = false; krok++; komunikat = null; g.zbuduj(); }

    // ================================================================== budowa
    void buduj(FrameLayout e) {
        zywy = null; poziom = null;
        TextView wr = napis(czesc < 0 && !raport ? "‹   Ustawienia" : czesc >= 0 && krok > 0 && czesc != ROZMOWA ? "‹   Wstecz" : "‹   Lista", 21, m.txt, Ui.J500);
        wr.setGravity(Gravity.CENTER); wr.setBackground(Ui.kafel(m));
        wr.setOnClickListener(v -> wstecz());
        Ui.w(e, wr, 20, 14, 190, 58);
        int z = ile();
        TextView t = napis("", 28, m.txt, Ui.J500);
        Ui.dopasuj(t, czesc < 0 ? "Sprawdź w aucie" : NAZWY[czesc] + (z > 1 && krok < z ? "   " + (krok + 1) + " z " + z : ""), 700, 28, 20, 1);
        t.setGravity(Gravity.CENTER_VERTICAL);
        Ui.w(e, t, 236, 14, 700, 58);
        if (czesc >= 0) {
            TextView w = napis("Wyjdź na chwilę", 21, m.txt, Ui.J500);
            w.setGravity(Gravity.CENTER); w.setBackground(Ui.kafel(m));
            w.setOnClickListener(v -> wyjdz(e));
            Ui.w(e, w, 1010, 14, 250, 58);
        }
        if (czesc < 0 && !raport) { listaCzesci(e); return; }
        karta = Ui.w(e, new FrameLayout(g), 20, 88, 1240, 612);
        karta.setBackground(Ui.karta(m));
        if (raport) { ekranRaportu(); return; }
        switch (czesc) {
            case ANTENA: antena(); break;
            case DZWIEK: if (Odblokuj.jest(g)) dzwiek(); else odblokowanie(); break;
            case PASEK: pasek(); break;
            case ROZMOWA: rozmowa(); break;
            default: mikrofon();
        }
    }

    private int ile() {
        switch (czesc) { case ANTENA: return 2; case DZWIEK: return Odblokuj.jest(g) ? REG.length : 1; case PASEK: return 3; case ROZMOWA: return 4; case MIKROFON: return ZDANIA.length + 1; default: return 1; }
    }

    private TextView napis(String t, float px, int k, android.graphics.Typeface f) { return Ui.tekst(g, t, px, k, f); }

    private void listaCzesci(FrameLayout e) {
        TextView o = napis("", 21, m.sub, Ui.J400);
        Ui.dopasuj(o, "Każda część jest osobno. Zrób tyle, ile chcesz – reszta poczeka. Każdą możesz powtórzyć.", 1240, 21, 16, 1);
        Ui.w(e, o, 24, 84, 1232, 30);
        for (int i = 0; i < 5; i++) {
            final int nr = i;
            long k = kiedy(g, i);
            LinearLayout w = Ui.poziom(g, 22);
            w.setGravity(Gravity.CENTER_VERTICAL); w.setPadding(26, 0, 16, 0);
            w.setBackground(Ui.karta(m));
            w.addView(Ui.ikona(g, IKONY[i], m.akcent, 36), Ui.lp(36, 36));
            LinearLayout s = Ui.pion(g, 5);
            s.addView(Ui.auto(napis(NAZWY[i], 25, m.txt, Ui.J500), 18), Ui.lp(Ui.MATCH, Ui.WRAP));
            s.addView(Ui.auto(napis(OPISY[i], 18, m.sub, Ui.J400), 13), Ui.lp(Ui.MATCH, Ui.WRAP));
            w.addView(s, Ui.lpW(0, Ui.WRAP, 1));
            if (k > 0) w.addView(napis("✓  zrobione " + new SimpleDateFormat("d.MM", Glowna.PL).format(new Date(k)), 19, zielony(), Ui.J500), Ui.lp(Ui.WRAP, Ui.WRAP));
            TextView b = napis(k > 0 ? "Powtórz" : "Zacznij", 21, k > 0 ? m.txt : m.naAkc, Ui.J500);
            b.setGravity(Gravity.CENTER); b.setBackground(k > 0 ? Ui.kafel(m) : Ui.kafelAkcent(m));
            w.addView(b, Ui.lp(170, 62));
            View.OnClickListener l = v -> wejdz(nr);
            w.setOnClickListener(l); b.setOnClickListener(l);
            Ui.w(e, w, 20, 122 + i * 96, 1240, 86);
        }
        boolean jest = cokolwiek(g);
        TextView r = napis(jest ? "Wyślij wynik" : "Wynik wyślesz po pierwszej zrobionej części", 22, jest ? m.naAkc : m.dim, Ui.J500);
        r.setGravity(Gravity.CENTER);
        if (jest) { r.setBackground(Ui.kafelAkcent(m)); r.setOnClickListener(v -> wyslij()); }
        Ui.w(e, r, jest ? 860 : 20, 612, jest ? 400 : 1240, 72);
    }

    private int zielony() { return m.ciemny ? 0xFF3DBE87 : 0xFF14804F; }
    private int czerwony() { return m.ciemny ? 0xFFFF7B6B : 0xFFC2311E; }

    // ------------------------------------------------------------------ klocki: lewa strona (co zrobić), prawa (sterowanie), dół (pytanie)
    private int nizej = 0;                          // treść niżej – góra ekranu wolna na pasek głośności
    private static final int LX = 40, LS = 560, PX = 650, PS = 550;

    private static final class Gruby extends MetricAffectingSpan {
        @Override public void updateDrawState(TextPaint p) { p.setTypeface(Ui.J600); }
        @Override public void updateMeasureState(TextPaint p) { p.setTypeface(Ui.J600); }
    }

    private CharSequence wyroznij(String s) {
        SpannableStringBuilder b = new SpannableStringBuilder(s);
        for (int i = 0; (i = s.indexOf('„', i)) >= 0; ) {
            int j = s.indexOf('”', i);
            if (j < 0) break;
            b.setSpan(new ForegroundColorSpan(m.akcent), i, j + 1, 0); b.setSpan(new Gruby(), i, j + 1, 0);
            i = j + 1;
        }
        return b;
    }

    /** Tytuł i kroki po kolei; zwraca y pod spodem. */
    private void zrob(String tytul, String uwaga, String... kroki) {
        LinearLayout l = Ui.pion(g, 0);
        TextView t = napis("", 34, m.txt, Ui.J500);
        Ui.dopasuj(t, tytul, LS, 34, 26, 2);
        l.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        for (int i = 0; i < kroki.length; i++) {
            LinearLayout w = Ui.poziom(g, 16);
            w.setGravity(Gravity.TOP); w.setBaselineAligned(false);   // inaczej drugi wiersz ucina się na dole
            if (kroki.length > 1) {
                TextView n = napis(String.valueOf(i + 1), 21, m.ciemny ? 0xFF15120F : 0xFFFFFFFF, Ui.J600);
                n.setGravity(Gravity.CENTER);
                GradientDrawable k = new GradientDrawable(); k.setShape(GradientDrawable.OVAL); k.setColor(m.akcent);
                n.setBackground(k);
                w.addView(n, Ui.lp(38, 38));
            }
            TextView x = napis("", 23, m.txt, Ui.J400);
            Ui.dopasuj(x, wyroznij(kroki[i]), kroki.length > 1 ? LS - 54 : LS, 23, 18, 4);
            x.setLineSpacing(3, 1);
            w.addView(x, Ui.lpM(0, Ui.WRAP, 0, kroki.length > 1 ? 5 : 0, 0, 0)); ((LinearLayout.LayoutParams) x.getLayoutParams()).weight = 1;
            l.addView(w, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, i == 0 ? 22 : 14, 0, 0));
        }
        if (uwaga != null) {
            TextView u = napis("", 18, m.sub, Ui.J400);
            Ui.dopasuj(u, wyroznij(uwaga), LS, 18, 15, 4); u.setLineSpacing(3, 1);
            l.addView(u, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 20, 0, 0));
        }
        Ui.w(karta, l, LX, 30 + nizej, LS, 370 - nizej);
    }

    private TextView guzik(String t, boolean glowny, int x, int y, int sz, int wy, Runnable r) {
        TextView b = napis("", 23, glowny ? m.naAkc : m.txt, Ui.J500);
        Ui.dopasuj(b, t, sz - 28, 23, 16, 1);
        b.setGravity(Gravity.CENTER); b.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
        b.setOnClickListener(v -> r.run());
        return Ui.w(karta, b, x, y, sz, wy);
    }

    private TextView stan(String t, int kolor, int y) {
        TextView s = napis("", 21, kolor, Ui.J500);
        Ui.dopasuj(s, t, PS, 21, 16, 3);
        s.setGravity(Gravity.CENTER_HORIZONTAL); s.setLineSpacing(3, 1);
        return Ui.w(karta, s, PX, y, PS, 84);
    }

    /** Duży przełącznik: dwa pola, wybrane świeci. */
    private void przelacznik(String lewo, String prawo, Boolean prawe, int y, java.util.function.Consumer<Boolean> r) {
        LinearLayout l = Ui.poziom(g, 10);
        l.setPadding(8, 8, 8, 8);
        l.setBackground(Ui.pelne(m.ciemny ? 0x22FFFFFF : 0x12000000, 26, 0, 0));
        for (int i = 0; i < 2; i++) {
            final boolean p = i == 1;
            boolean akt = prawe != null && prawe == p;
            TextView b = napis("", 25, akt ? m.naAkc : m.sub, akt ? Ui.J600 : Ui.J400);
            Ui.dopasuj(b, p ? prawo : lewo, PS / 2 - 40, 25, 17, 2);
            b.setGravity(Gravity.CENTER);
            if (akt) b.setBackground(Ui.kafelAkcent(m));
            b.setOnClickListener(v -> { if (!zajete && (prawe == null || prawe != p)) r.accept(p); });
            l.addView(b, Ui.lpW(0, Ui.MATCH, 1));
        }
        Ui.w(karta, l, PX, y, PS, 118);
    }

    /** Pytanie na dole karty; „Inaczej” = własne słowa. poOdp: co dalej, gdy odpowiedź coś zmienia (null = tylko „Dalej”). */
    private void pytanie(String klucz, String tekst, String dalejTekst, Runnable dal, java.util.function.Consumer<String> poOdp, String... opcje) {
        Ui.w(karta, Ui.kreska(g, m.ciemny ? 0x24FFFFFF : 0x1A000000), 40, 408, 1160, 1);
        TextView q = napis("", 25, m.txt, Ui.J500);
        Ui.dopasuj(q, tekst, 1160, 25, 19, 1);
        Ui.w(karta, q, LX, 424, 1160, 34);
        String w = odpowiedzi(g).get(klucz);
        boolean swoja = w != null && !Arrays.asList(opcje).contains(w);
        LinearLayout r = Ui.poziom(g, 12);
        for (int i = 0; i <= opcje.length; i++) {
            final boolean wlasna = i == opcje.length;
            final String o = wlasna ? null : opcje[i];
            boolean akt = wlasna ? swoja : o.equals(w);
            TextView c = napis("", 21, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
            Ui.dopasuj(c, (akt ? "✓  " : "") + (wlasna ? (swoja ? "„" + w + "”" : "Inaczej…") : o), 1160 / (opcje.length + 1) - 38, 21, wlasna ? 14 : 12, wlasna ? 2 : 1);
            c.setGravity(Gravity.CENTER); c.setPadding(12, 0, 12, 0);
            c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 30, m.akcent, 2) : Ui.pelne(0, 30, m.ciemny ? 0x40FFFFFF : 0x38000000, 2));
            c.setOnClickListener(v -> {
                if (!wlasna) { odpowiedz(g, klucz, o); if (poOdp != null) poOdp.accept(o); g.zbuduj(); return; }
                Okna.tekst(g, "Napisz własnymi słowami", tekst, swoja ? w : "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                        s -> { if (!s.isEmpty()) { odpowiedz(g, klucz, s); g.zbuduj(); } });
            });
            r.addView(c, Ui.lpW(0, Ui.MATCH, 1));
        }
        Ui.w(karta, r, LX, 466, 1160, 60);
        if (w != null) guzik(dalejTekst, true, 900, 538, 300, 60, dal);
        TextView p = napis(w == null ? "Odpowiedz, gdy sprawdzisz. Nie śpiesz się – nic samo nie zniknie." : "Zapisane. Możesz jeszcze zmienić.", 18, w == null ? m.dim : zielony(), Ui.J400);
        Ui.w(karta, p, LX, 556, 820, 26);
    }

    /** Zamiast pytania: informacja i „Dalej” (np. radio odrzuciło zmianę – nie ma o co pytać). */
    private void bezPytania(String tekst, String dalejTekst, Runnable dal) {
        Ui.w(karta, Ui.kreska(g, m.ciemny ? 0x24FFFFFF : 0x1A000000), 40, 408, 1160, 1);
        TextView q = napis("", 22, m.sub, Ui.J400);
        Ui.dopasuj(q, tekst, 1160, 22, 16, 3); q.setLineSpacing(3, 1);
        Ui.w(karta, q, LX, 430, 1160, 100);
        if (dal != null) guzik(dalejTekst, !dalejTekst.startsWith("Pomiń"), 900, 538, 300, 60, dal);
    }

    private void wTle(Runnable r) {
        if (zajete) return;
        zajete = true;
        TLO.execute(() -> { try { r.run(); } catch (Throwable t) { log("  błąd: " + t); komunikat = "Coś poszło nie tak: " + t.getClass().getSimpleName(); } finally { zajete = false; H.post(this::odswiez); } });
    }

    private void odswiez() { if (g.biezacy.equals("sprawdzian") && g.naWierzchu() && !Okna.otwarte(g)) g.zbuduj(); }

    // ------------------------------------------------------------------ wyjście do radia i z powrotem
    private void wyjdz(FrameLayout e) {
        FrameLayout z = new FrameLayout(g);
        z.setBackgroundColor(m.ciemny ? 0xCC000000 : 0x99000000);
        z.setOnClickListener(v -> e.removeView(z));
        FrameLayout k = Ui.w(z, new FrameLayout(g), 290, 150, 700, 420);
        k.setBackground(Ui.pelne(0xFF000000 | m.bg, 28, m.ramka, 1));
        k.setClickable(true);
        Ui.w(k, napis("Dokąd?", 32, m.txt, Ui.J500), 40, 32, 620, 44);
        TextView o = napis("", 20, m.sub, Ui.J400);
        Ui.dopasuj(o, wyroznij("Test czeka w tym miejscu. Wrócisz przyciskiem „Wróć do testu”, który zostaje na ekranie."), 620, 20, 16, 2);
        Ui.w(k, o, 40, 84, 620, 60);
        String[][] d = { { "Radio FM", Odtwarzacz.P_FM }, { "Muzyka z iPhone'a", Odtwarzacz.P_BT }, { "Ustawienia radia", "com.android.settings" } };
        for (int i = 0; i < 3; i++) {
            final String p = d[i][1];
            TextView b = napis(d[i][0], 24, m.txt, Ui.J500);
            b.setGravity(Gravity.CENTER); b.setBackground(Ui.kafel(m));
            b.setOnClickListener(v -> { e.removeView(z); otworz(p); });
            Ui.w(k, b, 40, 158 + i * 80, 620, 68);
        }
        e.addView(z, new FrameLayout.LayoutParams(Glowna.W, Glowna.H));
        z.setTranslationZ(40);
    }

    private void otworz(String pakiet) {
        Intent i = pakiet.equals("com.android.settings") ? new Intent(Settings.ACTION_SETTINGS) : g.getPackageManager().getLaunchIntentForPackage(pakiet);
        otworz(i);
    }

    private boolean otworz(Intent i) {
        if (i == null) { g.toast("Radio nie ma tej aplikacji"); return false; }
        g.zewnetrzna = true;   // X5 zostawia na ekranie „Wróć do testu”
        try { g.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        catch (Throwable t) { g.zewnetrzna = false; g.toast("Nie udało się otworzyć"); log("  otwieranie: " + t); return false; }
    }

    // ================================================================== 1. ANTENA
    static volatile Boolean antenaByla = null, antena = null;
    private static boolean antenaTam = false, antenaTu = false;   // słuchał z i bez
    private static int antenaNr = 1;

    private void antenaStart() {
        antenaTam = antenaTu = false; antenaNr = 1;
        wTle(() -> {
            antenaByla = antena = sprzet("isRadioANT").tak();
            if (antenaByla == null) komunikat = "Radio nie podaje, czy zasila antenę.";
            else zapamietaj(g, usl(U_SPRZET, SPRZET, "setRadioANT", antenaByla));
        });
    }

    private void antenaUstaw(boolean wl) {
        wTle(() -> {
            log("  stan odbioru przed: " + Sterowanie.opisStanow(Sterowanie.stany()) + ", częstotliwość " + Sterowanie.freq());
            sprzet("setRadioANT", wl);
            Boolean po = sprzet("isRadioANT").tak();
            antena = po;
            if (po == null || po != wl) { komunikat = "Radio nie przyjęło zmiany."; return; }
            komunikat = null;
            if (wl) antenaTam = true; else antenaTu = true;
            try { Thread.sleep(900); } catch (InterruptedException ignored) { }
            log("  stan odbioru po: " + Sterowanie.opisStanow(Sterowanie.stany()));
        });
    }

    private void antena() {
        if (krok == 1) { przeglad(); return; }
        zrob("Czy wzmocnienie anteny pomaga?", "To zwykła funkcja radia: zasila wzmacniacz w antenie. Niczego nie uszkodzi. Po teście wraca tak, jak było.",
                "Stuknij „Otwórz radio” i ustaw stację, która teraz trzeszczy albo szumi.", "Stuknij „Wróć do testu”. Stacja gra dalej.", "Przełączaj obok tam i z powrotem i słuchaj. Ile razy chcesz.");
        Integer f = Sterowanie.wiadomoFreq;
        zywy = stan(f == null ? "" : "Radio FM: " + Sterowanie.mhz(f, Sterowanie.skala(f)) + " MHz", m.sub, 40);
        guzik("Otwórz radio", !(antenaTam && antenaTu), PX, 84, PS, 76, () -> otworz(Odtwarzacz.P_FM));
        TextView n = napis("Wzmocnienie anteny", 21, m.sub, Ui.J400); n.setGravity(Gravity.CENTER);
        Ui.w(karta, n, PX, 186, PS, 28);
        przelacznik("Wyłączone", "Włączone", antena, 222, this::antenaUstaw);
        if (komunikat != null) { stan(komunikat, czerwony(), 354); bezPytania("Nie ma o co pytać – zapisałem, co odpowiedziało radio.", "Dalej", () -> { odpowiedz(g, "Antena", komunikat); dalej(); }); return; }
        if (!(antenaTam && antenaTu)) { bezPytania(antenaTam || antenaTu ? "Teraz przełącz z powrotem i porównaj." : "Pytanie pojawi się, gdy posłuchasz stacji ze wzmocnieniem i bez.", null, null); return; }
        final String k = "Antena – stacja " + antenaNr;
        pytanie(k, "Kiedy ta stacja grała czyściej?", "Dalej", () -> { zapiszStacje(k); dalej(); }, null, "Ze wzmocnieniem", "Bez wzmocnienia", "Tak samo");
        if (odpowiedzi(g).get(k) != null) guzik("Sprawdź inną stację", false, 560, 538, 320, 60, () -> { zapiszStacje(k); antenaNr++; antenaTam = antenaTu = false; g.zbuduj(); });
    }

    // drugi krok: siła sygnału w całym paśmie – z tego powstaną kreski zasięgu i lista stacji w Radiu FM
    static volatile int przegladProc = -1;          // -1 nie zaczęty, 0–100 trwa, 101 gotowy
    static volatile boolean przegladStop = false;

    private void przeglad() {
        zrob("Co odbiera Twoje radio", "Po wszystkim wraca Twoja stacja i głośność.", "Stuknij „Zacznij”. X5 wyciszy radio i sam przejdzie po całym paśmie. Trwa to około 2 minut.");
        if (przegladProc >= 0 && przegladProc <= 100) {
            zywy = napis(przegladProc + "%", 72, m.txt, Ui.J500); zywy.setSingleLine(false); zywy.setGravity(Gravity.CENTER);
            Ui.w(karta, zywy, PX, 110, PS, 100);
            stan("Nic nie dotykaj – pracuję", m.akcent, 230);
            bezPytania("Możesz przerwać w każdej chwili przyciskiem „Wstecz”.", null, null);
            return;
        }
        if (przegladProc == 101) { stan(komunikat != null ? komunikat : "✓  Gotowe, zapisane", komunikat != null ? czerwony() : zielony(), 150); bezPytania("O nic nie pytam – resztę odczytam z wyniku.", "Gotowe", () -> lista(true)); return; }
        guzik("Zacznij", true, PX, 130, PS, 84, () -> { przegladProc = 0; przegladStop = false; komunikat = null; wTle(this::przejdzPasmo); g.zbuduj(); });
        bezPytania("Tu nie ma pytań.", "Pomiń", () -> lista(true));
    }

    private void przejdzPasmo() {
        Integer f0 = Sterowanie.freq();
        if (f0 == null) { komunikat = "Radio nie podaje stacji. Włącz radio FM i spróbuj jeszcze raz."; przegladProc = 101; return; }
        int pasmo = Sterowanie.pasmo(), sk = Sterowanie.skala(f0), dobrych = 0;
        Integer v = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
        if (v != null) { glosPrzed = v; zapamietaj(g, usl(U_AUDIO, AUDIO, "setMasterVolume", v)); }
        zapamietaj(g, usl(Sterowanie.U_RADIO, Sterowanie.RADIO, "playRadio", pasmo, f0));
        log("  PRZEGLĄD PASMA (wzmocnienie anteny " + sprzet("isRadioANT") + "): częstotliwość, radiostatus, stany");
        if (v != null) audio("setMasterVolume", 0);
        try {
            for (int d = 875; d <= 1080 && !przegladStop; d++) {
                int f = Math.round(d * (sk / 10f));
                synchronized (Sterowanie.PACZKI_RADIA) { Sterowanie.PACZKI_RADIA.clear(); }
                Sterowanie.szybko(pasmo, f);
                Thread.sleep(420);
                Integer jest = Sterowanie.freq(), rs = Sterowanie.radiostatus();
                if (jest != null && jest == f) dobrych++;
                log("  P " + d / 10 + "," + d % 10 + (jest != null && jest == f ? "" : " (radio: " + jest + ")") + "  " + (rs == null ? "brak" : "0x" + Integer.toHexString(rs)) + "  " + Sterowanie.opisStanow(Sterowanie.stany()));
                if (d == 885 && dobrych == 0) { komunikat = "Radio nie przyjmuje strojenia. Włącz radio FM i spróbuj jeszcze raz."; break; }
                przegladProc = (d - 875) * 100 / 206;
            }
        } catch (InterruptedException ignored) { }
        finally {
            Sterowanie.szybko(pasmo, f0);
            try { Thread.sleep(600); } catch (InterruptedException ignored) { }
            glosnoscWroc();
            log("  koniec przeglądu, dostrojonych " + dobrych + " z 206, wracam na " + Sterowanie.mhz(f0, sk) + " → " + Sterowanie.freq());
            przegladProc = przegladStop ? -1 : 101;
        }
    }

    private void zapiszStacje(String k) { Integer f = Sterowanie.wiadomoFreq; log("  " + k + ": " + (f == null ? "?" : Sterowanie.mhz(f, Sterowanie.skala(f)) + " MHz") + " → " + odpowiedzi(g).get(k)); }

    // ================================================================== 2. DŹWIĘK – odblokowanie
    private void odblokowanie() {
        int k = Odblokuj.krok(g);
        zrob("Najpierw odblokujmy korektor", "Radio nie wpuszcza innych aplikacji do korektora, dlatego w ostatnim teście nic się nie zmieniało. Tę zgodę daje sam Android. Robisz to raz, a X5 wyłączy potem to, co włączyłeś.",
                "Stuknij „" + (k == Odblokuj.WIFI ? "Ustawienia Wi-Fi" : "Dalej w ustawieniach") + "”. X5 na każdym ekranie pokaże, co stuknąć.");
        String[] n = { "Radio połączone z hotspotem iPhone'a", "Opcje programisty włączone", "Debugowanie bezprzewodowe włączone", "Radio sparowane z X5" };
        for (int i = 0; i < 4; i++) {
            boolean ok = i == 0 ? k > 0 || Odblokuj.wifi(g) : k > i, teraz = i == Math.min(k, 3);
            LinearLayout w = Ui.poziom(g, 16);
            w.setGravity(Gravity.CENTER_VERTICAL); w.setPadding(20, 0, 16, 0);
            if (teraz) w.setBackground(Ui.pelne(m.akcentA(0x22), 20, m.akcent, 2));
            TextView s = napis(ok ? "✓" : String.valueOf(i + 1), 23, ok ? zielony() : teraz ? m.akcent : m.dim, Ui.J600); s.setGravity(Gravity.CENTER);
            w.addView(s, Ui.lp(30, Ui.WRAP));
            w.addView(Ui.auto(napis(n[i], 21, ok || teraz ? m.txt : m.dim, teraz ? Ui.J500 : Ui.J400), 15), Ui.lpW(0, Ui.WRAP, 1));
            Ui.w(karta, w, PX, 34 + i * 68, PS, 60);
        }
        if (Odblokuj.lacze) { stan("Łączę się z radiem… chwilę", m.akcent, 322); bezPytania("Niczego nie dotykaj. To trwa do minuty.", null, null); return; }
        if (Odblokuj.blad != null) stan("Nie udało się: " + Odblokuj.blad, czerwony(), 316);
        bezPytania(Odblokuj.blad != null ? "Spróbuj jeszcze raz. Nic się nie zepsuło – w radiu nic się nie zmieniło."
                : "Pytań tu nie ma. Gdy skończysz, X5 sam wróci na ekran i pokaże suwaki.", k == Odblokuj.WIFI ? "Ustawienia Wi-Fi" : "Dalej w ustawieniach", this::prowadz);
        guzik("Zrobię to później", false, 560, 538, 320, 60, () -> lista(false));
    }

    private void prowadz() {
        Odblokuj.zacznij(g);
        Intent[] i;
        switch (Odblokuj.krok(g)) {
            case Odblokuj.WIFI: i = new Intent[] { new Intent(Settings.ACTION_WIFI_SETTINGS) }; break;
            case Odblokuj.PROGRAMISTA: i = new Intent[] { new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), new Intent(Settings.ACTION_SETTINGS) }; break;
            default: i = opcjeProgramisty();
        }
        for (Intent x : i) if (x.resolveActivity(g.getPackageManager()) != null || x == i[i.length - 1]) { if (otworz(x)) { przewodnikStart(g); return; } }
        Odblokuj.przerwij();
    }

    private static Intent[] opcjeProgramisty() {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        android.os.Bundle b = new android.os.Bundle();
        b.putString(":settings:fragment_args_key", "toggle_adb_wireless");   // Android sam przewija i podświetla ten wiersz
        i.putExtra(":settings:fragment_args_key", "toggle_adb_wireless").putExtra(":settings:show_fragment_args", b);
        return new Intent[] { i };
    }

    // karta nad ustawieniami Androida: jedno zdanie, co stuknąć teraz
    private static LinearLayout przewodnik;
    private static android.view.WindowManager.LayoutParams przewodnikLp;
    private static android.view.WindowManager przewodnikWm;
    private static String przewodnikStan = "";
    private static boolean przewodnikGora = false, przewodnikKod = false, przewodnikRecznie = false;
    private static final StringBuilder KOD = new StringBuilder();

    static void przewodnikStart(Glowna g) {
        przewodnikStan = ""; przewodnikKod = false; przewodnikRecznie = false; KOD.setLength(0);
        H.removeCallbacksAndMessages("przewodnik");
        przewodnikTik(g);
    }

    private static int przewodnikKrok = -1;

    private static void przewodnikTik(Glowna g) {
        if (!Odblokuj.aktywne) { przewodnikStop(); return; }
        Odblokuj.tik(g, () -> {
            if (Odblokuj.jest(g)) { przewodnikStop(); if (czesc == DZWIEK) { krok = 0; new Sprawdzian(g).dzwiekStart(); } if (g.naWierzchu()) g.zbuduj(); else g.wrocNaWierzch(); }
        });
        if (!Odblokuj.aktywne) { przewodnikStop(); return; }
        int k = Odblokuj.krok(g);
        if (k != przewodnikKrok) {
            // krok zrobiony – następny ekran ustawień otwiera się sam
            if (przewodnikKrok == Odblokuj.WIFI || przewodnikKrok == Odblokuj.PROGRAMISTA) {
                Intent i = k == Odblokuj.PROGRAMISTA ? new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS) : k > Odblokuj.PROGRAMISTA && k <= Odblokuj.PAROWANIE ? opcjeProgramisty()[0] : null;
                if (i != null && !g.naWierzchu()) try { g.zewnetrzna = true; g.getApplicationContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { log("  otwieranie ustawień: " + t); }
            }
            przewodnikKrok = k;
            if (!przewodnikRecznie) przewodnikGora = k == Odblokuj.PROGRAMISTA;   // „Numer kompilacji” jest na samym dole listy
        }
        String st = k + "|" + Odblokuj.blad + "|" + g.naWierzchu() + "|" + przewodnikGora + "|" + przewodnikKod + "|" + KOD;
        if (!st.equals(przewodnikStan)) { przewodnikStan = st; if (g.naWierzchu()) przewodnikZdejmij(); else przewodnikRysuj(g, k); }
        H.postAtTime(() -> przewodnikTik(g), "przewodnik", android.os.SystemClock.uptimeMillis() + 700);
    }

    static String coStuknac(int k) {
        switch (k) {
            case Odblokuj.WIFI: return "Połącz radio z hotspotem iPhone'a.";
            case Odblokuj.PROGRAMISTA: return "Zjedź na sam dół i stuknij 7 razy „Numer kompilacji”.";
            case Odblokuj.DEBUGOWANIE: return "Znajdź „Debugowanie bezprzewodowe” i włącz. Android zapyta – „Zezwól”.";
            case Odblokuj.PAROWANIE: return "Stuknij napis „Debugowanie bezprzewodowe”, potem „Sparuj urządzenie za pomocą kodu parowania”. Kod X5 przeczyta sam.";
            default: return "Mam kod – łączę. Nie zamykaj okienka.";
        }
    }

    private static void przewodnikRysuj(Glowna g, int k) {
        przewodnikZdejmij();
        Context a = Klawisze.ja != null ? Klawisze.ja : g.getApplicationContext();
        if (Klawisze.ja == null && !Settings.canDrawOverlays(g)) return;
        przewodnik = widokPrzewodnika(g, a, k);
        android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(1240, przewodnikKod ? 214 : 128,
                Klawisze.ja != null ? android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY : android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL | (przewodnikGora ? Gravity.TOP : Gravity.BOTTOM);
        lp.y = 8;
        try { przewodnikWm = (android.view.WindowManager) a.getSystemService(Context.WINDOW_SERVICE); przewodnikWm.addView(przewodnik, lp); }
        catch (Throwable t) { log("  karta nad ustawieniami: " + t); przewodnik = null; }
    }

    static LinearLayout widokPrzewodnika(Glowna g, Context a, int k) {
        Motyw m = g.m;
        LinearLayout w = Ui.pion(a, 10);
        w.setPadding(26, 14, 18, 14);
        w.setGravity(Gravity.CENTER_VERTICAL);
        w.setBackground(Ui.pelne(0xFF000000 | m.bg, 26, m.akcent, 3));
        LinearLayout r = Ui.poziom(a, 14);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout t = Ui.pion(a, 4);
        TextView n = Ui.tekst(a, k == Odblokuj.LACZE ? "X5 pracuje" : "Krok " + (k + 1) + " z 4", 17, m.akcent, Ui.J600);
        TextView x = Ui.tekst(a, "", 24, m.txt, Ui.J500);
        String b = Odblokuj.blad;
        int przyciski = k == Odblokuj.PAROWANIE ? 3 : 2;
        Ui.dopasuj(x, b != null && k == Odblokuj.PAROWANIE ? "Nie wyszło: " + b + ". Zamknij okienko i stuknij „Sparuj…” jeszcze raz." : coStuknac(k), 1240 - 60 - przyciski * 164, 24, 17, 2);
        t.addView(n); t.addView(x, Ui.lp(Ui.MATCH, Ui.WRAP));
        r.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        if (k == Odblokuj.PAROWANIE) r.addView(maly(g, a, przewodnikKod ? "Schowaj cyfry" : "Wpiszę kod sam", () -> { przewodnikKod = !przewodnikKod; KOD.setLength(0); przewodnikStan = ""; }), Ui.lp(150, 62));
        r.addView(maly(g, a, przewodnikGora ? "Przesuń w dół" : "Przesuń w górę", () -> { przewodnikGora = !przewodnikGora; przewodnikRecznie = true; }), Ui.lp(150, 62));
        r.addView(maly(g, a, "Wróć do testu", () -> { Odblokuj.przerwij(); przewodnikStop(); g.wrocNaWierzch(); }), Ui.lp(150, 62));
        w.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        if (przewodnikKod && k == Odblokuj.PAROWANIE) {
            LinearLayout c = Ui.poziom(a, 8);
            TextView kod = Ui.tekst(a, (KOD + "––––––").substring(0, 6), 30, m.txt, Ui.J600); kod.setGravity(Gravity.CENTER); kod.setLetterSpacing(0.2f);
            c.addView(kod, Ui.lp(210, 64));
            for (int i = 1; i <= 10; i++) { final int d = i % 10; c.addView(maly(g, a, String.valueOf(d), () -> { if (KOD.length() < 6) KOD.append(d); if (KOD.length() == 6) { Odblokuj.kodReczny = KOD.toString(); przewodnikKod = false; KOD.setLength(0); } }), Ui.lpW(0, 64, 1)); }
            c.addView(maly(g, a, "⌫", () -> { if (KOD.length() > 0) KOD.setLength(KOD.length() - 1); }), Ui.lpW(0, 64, 1));
            w.addView(c, Ui.lp(Ui.MATCH, 64));
        }
        return w;
    }

    private static TextView maly(Glowna g, Context a, String t, Runnable r) {
        TextView b = Ui.tekst(a, "", 18, g.m.txt, Ui.J500);
        Ui.dopasuj(b, t, 130, 18, 13, 2);
        b.setGravity(Gravity.CENTER); b.setBackground(Ui.pelne(g.m.ciemny ? 0x26FFFFFF : 0x14000000, 18, 0, 0));
        b.setOnClickListener(v -> r.run());
        return b;
    }

    private static void przewodnikZdejmij() { if (przewodnik != null) { try { przewodnikWm.removeView(przewodnik); } catch (Throwable ignored) { } przewodnik = null; } }
    static void przewodnikStop() { H.removeCallbacksAndMessages("przewodnik"); przewodnikZdejmij(); przewodnikKrok = -1; }

    // ================================================================== 2. DŹWIĘK – suwaki
    /** Jedna rzecz do sprawdzenia. typ: 0 suwak, 1 przełącznik, 2 przód/tył, 3 gotowe brzmienia. */
    static final class Reg {
        final String klucz, tytul, opis, czytaj, ustaw, zakres; final int typ, min, max;
        Reg(String k, String t, String o, int typ, String cz, String us, String z, int min, int max) { klucz = k; tytul = t; opis = o; this.typ = typ; czytaj = cz; ustaw = us; zakres = z; this.min = min; this.max = max; }
    }

    static final Reg[] REG = {
            new Reg("Bas", "Bas", "Puść swoją muzykę z mocnym basem. Przesuwaj suwak i słuchaj.", 0, "getBass", "setBass", "getBassRange", -7, 7),
            new Reg("Soprany", "Soprany", "Zostaw muzykę. Przesuwaj i słuchaj talerzy i głosu.", 0, "getTreble", "setTreble", "getTrebleRange", -7, 7),
            new Reg("Środek", "Środek", "Zostaw muzykę. Przesuwaj i słuchaj wokalu.", 0, "getMiddle", "setMiddle", "getMiddleRange", -15, 15),
            new Reg("Loudness", "Loudness", "Dodaje basu i sopranów, gdy grasz cicho. Ścisz muzykę i przełączaj.", 1, "isLoudnessOn", "setLoudnessOn", null, 0, 1),
            new Reg("Subwoofer – siła", "Subwoofer – siła", "Słuchaj tylko subwoofera z bagażnika. Bas w drzwiach ma zostać taki sam.", 0, "getSubwooferLevel", "setSubwooferLevel", null, -7, 7),
            new Reg("Subwoofer – zakres", "Subwoofer – jak wysoko gra", "Mniej: tylko najniższy pomruk. Więcej: także wyższy bas. Przesuwaj i słuchaj bagażnika.", 0, "getSubwooferLPFValue", "setSubwooferLPFValue", null, 0, 6),
            new Reg("Przód i tył", "Przód i tył", "Przesuń suwak i słuchaj, skąd gra muzyka.", 2, "getBalancePos", "setBalance", null, 0, 40),
            new Reg("Dokładny korektor", "Dokładny korektor", "Trzy gotowe brzmienia. Przełączaj i słuchaj różnicy.", 3, "getEqValues", "setEqValues", null, 0, 2) };

    static final int[] byloWart = new int[8], jestWart = new int[8], minWart = new int[8], maxWart = new int[8];
    static final boolean[] czytelne = new boolean[8], ruszone = new boolean[8], odmowa = new boolean[8];
    static volatile boolean dzwiekGotowy = false;
    private static int balX = 20, eqStyl = 3;
    private static int[] eqBylo = null;

    private void dzwiekStart() {
        dzwiekGotowy = false;
        Arrays.fill(ruszone, false); Arrays.fill(odmowa, false);
        wTle(() -> {
            log("  zgoda na zmiany dźwięku: " + Odblokuj.jest(g));
            for (int i = 0; i < 8; i++) {
                Reg r = REG[i];
                minWart[i] = r.min; maxWart[i] = r.max; czytelne[i] = false;
                if (r.typ == 0) {
                    Integer v = audio(r.czytaj).liczba();
                    if (v == null) continue;
                    if (r.zakres != null) { int[] z = audio(r.zakres).zakres(); if (z != null) { minWart[i] = z[0]; maxWart[i] = z[1]; } }
                    minWart[i] = Math.min(minWart[i], v); maxWart[i] = Math.max(maxWart[i], v);   // bas kierowcy bywa o 1 ponad zakres radia
                    byloWart[i] = jestWart[i] = v; czytelne[i] = true;
                    zapamietaj(g, usl(U_AUDIO, AUDIO, r.ustaw, v));
                } else if (r.typ == 1) {
                    Boolean b = audio(r.czytaj).tak();
                    if (b == null) continue;
                    byloWart[i] = jestWart[i] = b ? 1 : 0; czytelne[i] = true;
                    zapamietaj(g, usl(U_AUDIO, AUDIO, r.ustaw, b));
                } else if (r.typ == 2) {
                    int[] p = audio(r.czytaj).tablica(), w = audio("getBalanceRectWidthHeight").tablica();
                    if (p == null || p.length < 2) continue;
                    if (w != null && w.length > 1) maxWart[i] = w[1];
                    balX = p[0]; byloWart[i] = jestWart[i] = p[1]; czytelne[i] = true;
                    zapamietaj(g, usl(U_AUDIO, AUDIO, r.ustaw, p[0], p[1]));
                } else {
                    Integer s = audio("getCurrentEqStyle").liczba();
                    if (s == null) continue;
                    eqStyl = s; eqBylo = audio("getEqValues", s).tablica();
                    if (eqBylo == null || eqBylo.length < 10) continue;
                    byloWart[i] = jestWart[i] = 0; czytelne[i] = true;
                    zapamietaj(g, usl(U_AUDIO, AUDIO, "setEqValues", s, eqBylo));
                }
            }
            dzwiekGotowy = true;
        });
    }

    /** Brzmienia do porównania: 0 = kierowcy, 1 = więcej dołu, 2 = więcej góry (każde pasmo w zakresie radia −15…15). */
    static int[] brzmienie(int[] moje, int nr) {
        int[] w = moje.clone();
        int n = w.length;
        for (int i = 0; i < n; i++) {
            double x = i / (double) (n - 1);
            if (nr == 1) w[i] += (int) Math.round(6 * Math.max(0, 1 - x * 3)); else if (nr == 2) w[i] += (int) Math.round(6 * Math.max(0, x * 3 - 2));
            if (nr == 1) w[i] -= (int) Math.round(3 * Math.max(0, x * 2 - 1)); else if (nr == 2) w[i] -= (int) Math.round(3 * Math.max(0, 1 - x * 2));
            w[i] = Math.max(-15, Math.min(15, w[i]));
        }
        return w;
    }

    /** Ustawia i od razu czyta z radia – na ekranie jest zawsze to, co radio naprawdę ma. */
    private static void nastaw(int i, int v) {
        Reg r = REG[i];
        if (r.typ == 0) { audio(r.ustaw, v); Integer x = audio(r.czytaj).liczba(); if (x != null) jestWart[i] = x; }
        else if (r.typ == 1) { audio(r.ustaw, v == 1); Boolean b = audio(r.czytaj).tak(); if (b != null) jestWart[i] = b ? 1 : 0; }
        else if (r.typ == 2) { audio(r.ustaw, balX, v); int[] p = audio(r.czytaj).tablica(); if (p != null && p.length > 1) jestWart[i] = p[1]; }
        else {
            int[] cel = brzmienie(eqBylo, v);
            audio(r.ustaw, eqStyl, cel);
            int[] x = audio(r.czytaj, eqStyl).tablica();
            if (Arrays.equals(x, cel)) jestWart[i] = v;
        }
    }

    private static final AtomicInteger OSTATNIE = new AtomicInteger();

    private void ustaw(int i, int v) {
        final int bilet = OSTATNIE.incrementAndGet();
        TLO.execute(() -> {
            if (bilet != OSTATNIE.get()) return;   // palec jest już dalej – liczy się ostatnie położenie
            int przed = jestWart[i];
            nastaw(i, v);
            if (v != przed) { ruszone[i] = true; odmowa[i] = jestWart[i] == przed; }
            H.post(() -> { if (bilet == OSTATNIE.get()) odswiez(); });
        });
    }

    private static void dzwiekWroc() {
        if (!dzwiekGotowy) return;
        dzwiekGotowy = false;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) if (czytelne[i] && ruszone[i]) { nastaw(i, byloWart[i]); s.append(REG[i].klucz).append(jestWart[i] == byloWart[i] ? " ✓  " : " ZOSTAŁO " + jestWart[i] + "  "); }
        log("  brzmienie kierowcy z powrotem: " + (s.length() == 0 ? "nic nie było ruszane" : s));
    }

    private static String wartosc(int i, int v) {
        if (REG[i].typ != 2) return (v > 0 && minWart[i] < 0 ? "+" : "") + (v < 0 ? "−" + -v : String.valueOf(v));
        int sr = maxWart[i] / 2;
        return v == sr ? "Środek" : v < sr ? "Przód " + (sr - v) : "Tył " + (v - sr);
    }

    private void dzwiek() {
        if (!dzwiekGotowy) { zrob("Czytam Twoje ustawienia…", null, "Chwilę. Po teście wrócą co do jednego."); return; }
        if (krok >= REG.length) {
            zrob("To wszystko", null, "Gdy stukniesz „Gotowe”, wróci dokładnie Twoje brzmienie sprzed testu.");
            LinearLayout l = Ui.pion(g, 7);
            Map<String, String> o = odpowiedzi(g);
            for (Reg r : REG) { String w = o.get("Dźwięk – " + r.klucz); l.addView(Ui.auto(napis(r.klucz + ":  " + (w == null ? "–" : w), 20, m.txt, Ui.J400), 14), Ui.lp(Ui.MATCH, 34)); }
            Ui.w(karta, l, PX, 36, PS, 350);
            bezPytania("Odpowiedzi możesz jeszcze poprawić przyciskiem „Wstecz”.", "Gotowe", () -> lista(true));
            return;
        }
        final int i = krok; final Reg r = REG[i];
        final String k = "Dźwięk – " + r.klucz;
        zrob(r.tytul, "Zmiana działa od razu i zostaje, aż przesuniesz znowu. „Moje” przywraca to, co miałeś.", r.opis);
        boolean gra = g.odt.jest() && g.odt.gra();
        TextView mz = napis("", 19, m.sub, Ui.J400);
        Ui.dopasuj(mz, gra ? "Gra: " + g.odt.tytul() : "Nic teraz nie gra", 330, 19, 14, 1);
        mz.setGravity(Gravity.CENTER_VERTICAL);
        Ui.w(karta, mz, LX, 338, 340, 52);
        guzik(gra ? "Pauza" : "Graj", false, LX + 356, 338, 170, 52, () -> { g.odt.przelacz(); g.h.postDelayed(this::odswiez, 900); });
        if (!czytelne[i]) { stan("Radio nie podaje tego ustawienia.", czerwony(), 150); bezPytania("Nie ma o co pytać. Zapisałem to.", "Dalej", () -> { odpowiedz(g, k, "radio nie podaje"); dalej(); }); return; }
        if (r.typ == 1) przelacznik("Wyłączony", "Włączony", jestWart[i] == 1, 130, b -> ustaw(i, b ? 1 : 0));
        else if (r.typ == 3) {
            String[] n = { "Moje", "Więcej dołu", "Więcej góry" };
            for (int x = 0; x < 3; x++) { final int v = x; guzik((jestWart[i] == x ? "✓  " : "") + n[x], jestWart[i] == x, PX, 60 + x * 88, PS, 76, () -> ustaw(i, v)); }
        } else {
            TextView w = napis(wartosc(i, jestWart[i]), 58, m.txt, Ui.J500); w.setGravity(Gravity.CENTER);
            Ui.w(karta, w, PX, 34, PS, 76);
            guzik("−", false, PX, 128, 84, 84, () -> ustaw(i, Math.max(minWart[i], jestWart[i] - 1)));
            guzik("+", false, PX + PS - 84, 128, 84, 84, () -> ustaw(i, Math.min(maxWart[i], jestWart[i] + 1)));
            Suwak s = new Suwak(g, m, minWart[i], maxWart[i], jestWart[i], byloWart[i], v -> w.setText(wartosc(i, v)), v -> ustaw(i, v));
            Ui.w(karta, s, PX + 96, 128, PS - 192, 84);
            if (r.typ == 2) { Ui.w(karta, napis("Przód", 19, m.sub, Ui.J400), PX + 108, 216, 100, 26); TextView t = napis("Tył", 19, m.sub, Ui.J400); t.setSingleLine(false); t.setGravity(Gravity.END); Ui.w(karta, t, PX + PS - 208, 216, 100, 26); }
        }
        if (r.typ != 3) guzik("Moje" + (r.typ == 1 ? "" : ":  " + wartosc(i, byloWart[i])), false, PX + PS / 2 - 130, 262, 260, 58, () -> ustaw(i, byloWart[i]));
        if (odmowa[i]) {
            stan("Radio nie przyjęło tej zmiany – zostało to, co było.", czerwony(), 336);
            bezPytania("To nie Twoja wina i nie ma o co pytać. Zapisałem odpowiedź radia. Możesz spróbować innej wartości albo iść dalej.", "Dalej", () -> { odpowiedz(g, k, "radio odrzuciło zmianę"); dalej(); });
            return;
        }
        if (!ruszone[i]) { bezPytania(r.typ == 1 || r.typ == 3 ? "Przełącz obok – wtedy pojawi się pytanie." : "Przesuń suwak – wtedy pojawi się pytanie.", "Pomiń", this::dalej); return; }
        pytanie(k, "Co słyszysz, gdy to zmieniasz?", "Dalej", () -> { if (jestWart[i] != byloWart[i]) ustaw(i, byloWart[i]); dalej(); }, null, "Działa, brzmi dobrze", "Nic się nie zmienia", "Psuje dźwięk");
    }

    /** Suwak na palec: szyna, kropka „moje” i gałka; w trakcie przesuwania woła zmiana, po puszczeniu i co skok – ustaw. */
    static final class Suwak extends View {
        final int min, max, moje; int v; final Motyw m; final java.util.function.IntConsumer pokaz, ustaw;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Suwak(Context c, Motyw m, int min, int max, int v, int moje, java.util.function.IntConsumer pokaz, java.util.function.IntConsumer ustaw) {
            super(c); this.m = m; this.min = min; this.max = Math.max(min + 1, max); this.v = v; this.moje = moje; this.pokaz = pokaz; this.ustaw = ustaw;
        }
        private float x(int w) { return 24 + (getWidth() - 48f) * (w - min) / (max - min); }
        @Override protected void onDraw(Canvas c) {
            float y = getHeight() / 2f;
            p.setColor(m.ciemny ? 0x33FFFFFF : 0x22000000); c.drawRoundRect(12, y - 7, getWidth() - 12, y + 7, 7, 7, p);
            p.setColor(m.akcent); c.drawRoundRect(12, y - 7, x(v), y + 7, 7, 7, p);
            p.setColor(m.txt); c.drawRect(x(moje) - 2, y + 20, x(moje) + 2, y + 34, p);
            p.setColor(m.ciemny ? 0xFFFFFFFF : 0xFF1A1D23); c.drawCircle(x(v), y, 21, p);
            p.setColor(m.akcent); c.drawCircle(x(v), y, 9, p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            int n = Math.max(min, Math.min(max, min + Math.round((e.getX() - 24) / (getWidth() - 48f) * (max - min))));
            boolean kon = e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL;
            if (n != v || kon) { v = n; invalidate(); pokaz.accept(n); if (kon) ustaw.accept(n); }
            return true;
        }
    }

    // ================================================================== 3. PASEK GŁOŚNOŚCI
    static volatile int glosTeraz = -1, zmianGlosnosci = 0, sposobPaska = 0;
    private static volatile Thread pasekWatek;
    private static PasekGlosnosci pasekOkno;

    private void pasekStart() {
        zmianGlosnosci = 0; sposobPaska = 0;
        if (Klawisze.ja == null) { odswiez(); return; }
        pasekUruchom(g);
        odswiez();
    }

    private static void pasekUruchom(Glowna g) {
        pasekStop();
        int[] z = wolaj(U_AUDIO, AUDIO, "getMasterVolumeRange").zakres();
        final PasekGlosnosci p = pasekOkno = new PasekGlosnosci(g, z == null ? 30 : z[1], sposobPaska == 1);
        Integer g0 = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
        glosTeraz = g0 == null ? -1 : g0;
        Thread w = new Thread(() -> {
            java.util.Set<String> okna = new java.util.LinkedHashSet<>();
            int ost = glosTeraz;
            while (pasekWatek == Thread.currentThread()) {
                try { Thread.sleep(50); } catch (InterruptedException e) { break; }
                Integer x = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
                if (x == null || x == ost) continue;
                p.pokaz(x);
                ost = glosTeraz = x; zmianGlosnosci++;
                if (okna.size() < 12) { String o = ProbyNowe.okna(null); if (okna.add(o)) log("  okna przy zmianie głośności: " + o); }
                H.post(() -> { Sprawdzian s = g.sprawdzian; if (s != null) s.odswiez(); });
            }
        }, "pasek-glosnosci");
        pasekWatek = w; w.start();
    }

    static void pasekStop() {
        Thread w = pasekWatek; pasekWatek = null;
        if (w != null) w.interrupt();
        PasekGlosnosci p = pasekOkno; pasekOkno = null;
        if (p != null) p.usun();
    }

    private void pasek() {
        final String[][] e = { { "Naciskaj „głośniej” i „ciszej” na kierownicy.", "Pasek – kierownica" }, { "Teraz to samo przyciskami na radiu.", "Pasek – przyciski radia" },
                { "Stuknij „Otwórz radio” i tam jeszcze raz naciskaj na kierownicy. Potem „Wróć do testu”.", "Pasek – nad inną aplikacją" } };
        if (Klawisze.ja == null) {
            zrob("Ile pasków głośności widzisz?", "Bez tego X5 nie może zakryć paska radia.", "Stuknij „Włącz”.", "Na liście wybierz „X5 System” i włącz przełącznik.", "Stuknij „Wróć do testu”.");
            bezPytania("Gdy wrócisz, test ruszy sam.", "Włącz", () -> otworz(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            return;
        }
        if (pasekOkno == null && !zajete) pasekUruchom(g);
        final int i = Math.min(krok, 2);
        nizej = 118;   // u góry (100–202 px) pokazują się paski
        zrob("Ile pasków głośności widzisz?", "Patrz na górę ekranu. Ma być tylko jeden pasek, z napisem „Głośność” po lewej.", e[i][0]);
        nizej = 0;
        TextView w = napis(glosTeraz < 0 ? "–" : String.valueOf(glosTeraz), 86, m.txt, Ui.J500); w.setGravity(Gravity.CENTER);
        Ui.w(karta, w, PX, 136, PS, 100);
        stan(zmianGlosnosci == 0 ? "Czekam na Twoje naciśnięcie" : "X5 widzi zmianę głośności ✓", zmianGlosnosci == 0 ? m.sub : zielony(), 246);
        if (i == 2) guzik("Otwórz radio", true, PX, 308, PS, 76, () -> otworz(Odtwarzacz.P_FM));
        if (zmianGlosnosci < 2) { bezPytania("Naciśnij kilka razy – wtedy pojawi się pytanie.", null, null); return; }
        pytanie(e[i][1] + (sposobPaska == 1 ? " (sposób 2)" : ""), "Co było widać?", i == 2 ? "Gotowe" : "Dalej", () -> { if (i == 2) lista(true); else { zmianGlosnosci = 0; dalej(); } }, o -> {
            if (sposobPaska == 0 && !o.startsWith("Jeden")) { sposobPaska = 1; zmianGlosnosci = 0; pasekUruchom(g); g.toast("Zapisane. Sprawdźmy większy pasek – naciskaj jeszcze raz"); }
        }, "Jeden pasek", "Dwa paski", "Drugi tylko mignął", "Żadnego");
    }

    // ================================================================== 4. ROZMOWA
    static boolean wyciszony = false, naIphonie = false;
    static int sposobGlosnosci = 0, naprawa = 0;
    private static int rozmowaGlos = -1, rozmowaMax = 30, rozmowaByla = -1, masterByl = -1;
    private static boolean rozmowaTrwala = false;

    private boolean wRozmowie() {
        try { return ((TelephonyManager) g.getSystemService(Context.TELEPHONY_SERVICE)).getCallState() == TelephonyManager.CALL_STATE_OFFHOOK; } catch (Throwable t) { return false; }
    }

    private void rozmowa() {
        String[] zg = { Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG };
        for (String z : zg) if (g.checkSelfPermission(z) != PackageManager.PERMISSION_GRANTED) {
            zrob("Zgoda na telefon", null, "Android zapyta o telefon. Wybierz „Zezwól”.");
            bezPytania("Bez tego X5 nie wie, że trwa rozmowa.", "Zezwól", () -> g.requestPermissions(zg, 12));
            return;
        }
        if (!wRozmowie() && krok >= 4) { zrob("Gotowe", null, "Rozmowa skończona, wszystko sprawdzone."); bezPytania("Odpowiedzi są zapisane.", "Zakończ część", () -> lista(true)); return; }
        if (!wRozmowie()) {
            zrob(rozmowaTrwala ? "Rozmowa się skończyła" : "Zadzwoń do kogoś", "Uprzedź go, że będziesz pytać, czy Cię słyszy. To jedna rozmowa, około 3 minuty.",
                    "Zadzwoń do kogoś albo odbierz telefon. Tak jak zawsze.", "Gdy się połączycie, X5 sam wróci na ekran i poprowadzi Cię dalej.");
            stan("Czekam na rozmowę…", m.akcent, 150);
            if (rozmowaTrwala && krok > 0) bezPytania("Odpowiedzi są zapisane. Zadzwoń jeszcze raz, żeby dokończyć – wrócisz w to samo miejsce.", "Zakończ część", () -> lista(false));
            else bezPytania("Nie rozłączaj się, aż X5 napisze, że to koniec.", null, null);
            return;
        }
        rozmowaTrwala = true;
        switch (krok) {
            case 0:
                zrob("Wyciszenie", null, "Stuknij „Wyciszony” i powiedz kilka słów.", "Stuknij „Słychać mnie” i powiedz jeszcze raz.", "Zapytaj rozmówcę, kiedy Cię słyszał.");
                przelacznik("Słychać mnie", "Wyciszony", wyciszony, 130, b -> { uzyte = true; wTle(() -> wycisz(b)); });
                stan(wyciszony ? "Rozmówca nie powinien Cię teraz słyszeć" : "Rozmówca powinien Cię słyszeć", m.sub, 270);
                if (!uzyte) { bezPytania("Pytanie pojawi się, gdy użyjesz przycisku obok.", "Pomiń", this::dalej); break; }
                pytanie("Rozmowa – wyciszenie", "Co powiedział rozmówca?", "Dalej", () -> { if (wyciszony) wTle(() -> wycisz(false)); dalej(); }, null, "Znikałem i wracałem", "Cały czas mnie słyszał", "Zniknąłem i nie wróciłem");
                break;
            case 1: {
                if (rozmowaGlos < 0) glosCzytaj();
                String k = "Rozmowa – głośność (sposób " + (sposobGlosnosci + 1) + ")";
                zrob("Głośność rozmówcy", sposobGlosnosci == 0 ? null : "Poprzedni sposób nie zadziałał, więc X5 próbuje drugiego.", "Poproś rozmówcę, żeby mówił bez przerwy.", "Przesuwaj suwak. Ma być słychać głośniej i ciszej.");
                TextView w = napis(String.valueOf(rozmowaGlos), 58, m.txt, Ui.J500); w.setGravity(Gravity.CENTER);
                Ui.w(karta, w, PX, 34, PS, 76);
                guzik("−", false, PX, 128, 84, 84, () -> glosUstaw(rozmowaGlos - 1));
                guzik("+", false, PX + PS - 84, 128, 84, 84, () -> glosUstaw(rozmowaGlos + 1));
                Ui.w(karta, new Suwak(g, m, 0, rozmowaMax, rozmowaGlos, sposobGlosnosci == 0 ? rozmowaByla : Math.max(0, masterByl), v -> w.setText(String.valueOf(v)), this::glosUstaw), PX + 96, 128, PS - 192, 84);
                stan("Sposób " + (sposobGlosnosci + 1) + " z 2", m.sub, 250);
                if (!uzyte) { bezPytania("Pytanie pojawi się, gdy przesuniesz suwak.", "Pomiń", this::dalej); break; }
                pytanie(k, "Rozmówca robił się głośniejszy i cichszy?", "Dalej", this::dalej, o -> { if (o.startsWith("Nic") && sposobGlosnosci == 0) { sposobGlosnosci = 1; rozmowaGlos = -1; uzyte = false; } }, "Tak, działa", "Nic się nie zmienia");
                break;
            }
            case 2:
                zrob("Rozmowa na iPhonie", null, "Stuknij „Na iPhonie”.", "Przyłóż iPhone'a do ucha i powiedz kilka słów.");
                przelacznik("W aucie", "Na iPhonie", naIphonie, 130, b -> { uzyte = true; wTle(() -> przenies(b)); });
                if (komunikat != null) stan(komunikat, czerwony(), 270);
                if (!uzyte) { bezPytania("Pytanie pojawi się, gdy użyjesz przycisku obok.", "Pomiń", this::dalej); break; }
                pytanie("Rozmowa – na iPhone'a", "Rozmawiacie teraz przez iPhone'a?", "Dalej", this::dalej, null, "Tak, słyszymy się", "Nie, dalej gra w aucie", "Cisza");
                break;
            case 3: {
                String k = "Rozmowa – powrót do auta" + (naprawa == 0 ? "" : " (naprawa " + naprawa + ")");
                zrob("Z powrotem do auta", naprawa == 0 ? "Ostatnio po powrocie rozmówca Cię nie słyszał. Gdy to się powtórzy, X5 spróbuje to naprawić na 3 sposoby." : "Naprawa " + naprawa + " z 3 zrobiona. Sprawdźcie jeszcze raz.",
                        "Stuknij „W aucie”.", "Powiedz coś i zapytaj rozmówcę, czy Cię słyszy.");
                przelacznik("W aucie", "Na iPhonie", naIphonie, 130, b -> { uzyte = true; wTle(() -> przenies(b)); });
                if (naIphonie) { bezPytania("Najpierw stuknij „W aucie”.", null, null); break; }
                pytanie(k, "Słyszycie się?", "Dalej", this::dalej, o -> { if (o.startsWith("Tak") || naprawa >= 3) return; naprawa++; final int n = naprawa; wTle(() -> napraw(n)); g.toast("Zapisane. Próbuję naprawić – sposób " + n + " z 3"); },
                        "Tak, obaj", "On mnie nie słyszy", "Ja jego nie słyszę");
                break;
            }
            default:
                zrob("Gotowe, możesz się rozłączyć", null, "Podziękuj rozmówcy i rozłącz się tak jak zawsze.");
                bezPytania("Wszystko zapisane.", "Zakończ część", () -> lista(true));
        }
    }

    private void wycisz(boolean w) {
        AudioManager am = (AudioManager) g.getSystemService(Context.AUDIO_SERVICE);
        if (w) try { zapamietaj(g, new JSONObject().put("mik", false)); zapamietaj(g, usl(U_AUDIO, AUDIO, "setMicMuted", false)); } catch (Throwable ignored) { }
        audio("setMicMuted", w); am.setMicrophoneMute(w);
        wyciszony = Boolean.TRUE.equals(audio("isMicMuted").tak()) || am.isMicrophoneMute();
        log("  wyciszenie " + w + " → radio " + audio("isMicMuted") + ", Android " + am.isMicrophoneMute() + ", tryb dźwięku " + am.getMode());
    }

    private void glosCzytaj() {
        AudioManager am = (AudioManager) g.getSystemService(Context.AUDIO_SERVICE);
        if (sposobGlosnosci == 0) { rozmowaGlos = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL); rozmowaMax = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL); if (rozmowaByla < 0) rozmowaByla = rozmowaGlos; }
        else { Integer x = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba(); rozmowaGlos = x == null ? 0 : x; int[] z = wolaj(U_AUDIO, AUDIO, "getMasterVolumeRange").zakres(); rozmowaMax = z == null ? 30 : z[1]; if (masterByl < 0) { masterByl = rozmowaGlos; zapamietaj(g, usl(U_AUDIO, AUDIO, "setMasterVolume", rozmowaGlos)); } }
    }

    private void glosUstaw(int v) {
        final int cel = Math.max(0, Math.min(rozmowaMax, v)); uzyte = true;
        wTle(() -> {
            AudioManager am = (AudioManager) g.getSystemService(Context.AUDIO_SERVICE);
            if (sposobGlosnosci == 0) for (int s : new int[] { AudioManager.STREAM_VOICE_CALL, 6 }) try { am.setStreamVolume(s, Math.max(1, cel), 0); } catch (Throwable t) { log("  głośność rozmowy " + s + ": " + t); }
            else audio("setMasterVolume", cel);
            glosCzytaj();
            log("  głośność rozmowy, sposób " + (sposobGlosnosci + 1) + ": " + cel + " → " + rozmowaGlos + " (rozmowa " + am.getStreamVolume(0) + ", Bluetooth " + am.getStreamVolume(6) + ", główna " + wolaj(U_AUDIO, AUDIO, "getMasterVolume") + ")");
        });
    }

    private void przenies(boolean iphone) {
        String w = ProbyNowe.dzwiekRozmowy(!iphone);
        naIphonie = "w telefonie".equals(w);
        komunikat = naIphonie == iphone ? null : "Radio nie przeniosło rozmowy.";
        log("  rozmowa " + (iphone ? "na iPhone'a" : "do auta") + " → " + w);
        if (!iphone) { AudioManager am = (AudioManager) g.getSystemService(Context.AUDIO_SERVICE); log("  po powrocie: mikrofon wyciszony radio " + audio("isMicMuted") + ", Android " + am.isMicrophoneMute() + ", tryb " + am.getMode()); }
    }

    /** Trzy drogi po kolei: odciszenie na nowo, przeniesienie dźwięku jeszcze raz, przycisk w fabrycznym oknie rozmowy. */
    private void napraw(int n) {
        log("  NAPRAWA " + n);
        try {
            if (n == 1) { wycisz(true); Thread.sleep(500); wycisz(false); }
            else if (n == 2) { ProbyNowe.dzwiekRozmowy(false); Thread.sleep(1500); log("  → " + ProbyNowe.dzwiekRozmowy(true)); Thread.sleep(1500); wycisz(false); }
            else {
                H.post(() -> { try { g.zewnetrzna = true; g.startActivity(g.getPackageManager().getLaunchIntentForPackage("com.imotor.dialer")); } catch (Throwable ignored) { } });
                Thread.sleep(2500); ProbyNowe.opiszOkno();
                String a = ProbyNowe.stuknijPrzeniesienie(); Thread.sleep(2500);
                String b = a == null ? null : ProbyNowe.stuknijPrzeniesienie(); Thread.sleep(1500);
                log("  przycisk fabryczny: " + a + " / " + b);
                H.post(g::wrocNaWierzch);
            }
        } catch (InterruptedException ignored) { }
    }

    private static void rozmowaWroc(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (wyciszony) { audio("setMicMuted", false); am.setMicrophoneMute(false); }
        if (rozmowaByla >= 0) for (int s : new int[] { 0, 6 }) try { am.setStreamVolume(s, Math.max(1, rozmowaByla), 0); } catch (Throwable ignored) { }
        if (masterByl >= 0) audio("setMasterVolume", masterByl);
        wyciszony = naIphonie = rozmowaTrwala = false; sposobGlosnosci = naprawa = 0; rozmowaGlos = rozmowaByla = masterByl = -1;
    }

    // ================================================================== 5. MIKROFON
    static final String[] ZDANIA = { "zadzwoń do mamy", "prowadź do domu", "następna piosenka", "jaka będzie jutro pogoda", "zatankowałem siedemdziesiąt litrów" };
    static final String[] SENS = { "tel.zadzwon", "nawi.dom", "muzyka.nastepna", "pogoda", "auto.tankowanie" };
    static final int SWOJE = ZDANIA.length;          // ostatni krok: dowolne polecenie własnymi słowami
    static volatile boolean nagrywa = false, rozpoznaje = false, modelGotowy = false;
    static Boolean zgodaNagran = null;               // nagrania w raporcie – kierowca decyduje za każdym razem
    static final Sluch.Wynik[] glosy = new Sluch.Wynik[ZDANIA.length + 1];
    private static final double[] odstepy = new double[Sluch.ZRODLA.length];
    private static volatile int glosPrzed = -1;
    static volatile int poziomMowy = 0;
    static volatile String naZywo = "";
    private TextView napisNaZywo;

    private static void glosnoscWroc() { if (glosPrzed >= 0) { audio("setMasterVolume", glosPrzed); glosPrzed = -1; } }

    /** Pierwsze trzy zdania słuchają trzema ustawieniami mikrofonu; dalej idzie to, w którym głos najbardziej wystaje ponad szum. */
    static int ustawienieMikrofonu(int nr) {
        if (nr < odstepy.length) return nr;
        int naj = 0;
        for (int i = 1; i < odstepy.length; i++) if (odstepy[i] > odstepy[naj]) naj = i;
        return naj;
    }

    static boolean trafione(int nr) { return glosy[nr] != null && glosy[nr].pewny() && (nr == SWOJE || SENS[nr].equals(glosy[nr].mowa.polecenie.id)); }

    private static void mikrofonOdNowa() {
        Arrays.fill(glosy, null); Arrays.fill(odstepy, 0); zgodaNagran = null; modelGotowy = false; naZywo = "";
    }

    private void przygotujMowe() {
        wTle(() -> {
            try { long t = System.currentTimeMillis(); Sluch.przygotuj(g.getApplicationContext()); modelGotowy = true; log("  mowa gotowa po " + (System.currentTimeMillis() - t) + " ms"); }
            catch (Throwable t) { komunikat = "Rozumienie mowy nie ruszyło (" + t.getClass().getSimpleName() + ")."; log("  mowa: " + t); }
        });
    }

    private void mikrofon() {
        napisNaZywo = null;
        if (g.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            zrob("Zgoda na mikrofon", null, "Android zapyta o nagrywanie dźwięku. Wybierz „Zezwól”.");
            bezPytania("X5 słucha tylko po stuknięciu „Mów”.", "Zezwól", () -> g.requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 12));
            return;
        }
        if (!Mowa.jest(g)) {
            Mowa.pobierz(g);
            zrob("Pobieram rozumienie mowy", null, "50 MB z internetu, tylko raz. Potem działa bez zasięgu.");
            zywy = stan(Mowa.blad != null ? "Nie udało się: " + Mowa.blad : Math.max(0, Mowa.procent) + "%", Mowa.blad != null ? czerwony() : m.akcent, 150);
            bezPytania(Mowa.blad != null ? "Sprawdź hotspot w iPhonie." : "Poczekaj chwilę, test ruszy sam.", Mowa.blad != null ? "Spróbuj jeszcze raz" : null, Mowa.blad != null ? () -> { Mowa.pobierz(g); g.zbuduj(); } : null);
            return;
        }
        if (!modelGotowy && !zajete && komunikat == null) przygotujMowe();
        if (zgodaNagran == null) {
            zrob("Dołączyć nagrania do raportu?", null, "Dzięki nim Claude dostroi X5 do Twojego głosu i dmuchawy.", "Nagrywa się tylko od stuknięcia „Mów” do końca zdania.", "Plik zostaje w radiu, aż sam wyślesz raport. Po 3 dniach znika.");
            guzik("Dołącz nagrania", true, PX, 60, PS, 84, () -> { zgodaNagran = true; Sluch.usunProby(g); log("  nagrania w raporcie: tak"); g.zbuduj(); });
            guzik("Bez nagrań", false, PX, 164, PS, 84, () -> { zgodaNagran = false; Sluch.usunProby(g); log("  nagrania w raporcie: nie"); g.zbuduj(); });
            bezPytania("Bez nagrań test działa tak samo, w raporcie będą tylko słowa i pomiary.", null, null);
            return;
        }
        if (!modelGotowy) {
            zrob("Przygotowuję rozumienie mowy", null, "Trwa kilka sekund i dzieje się tylko raz.");
            if (komunikat != null) stan(komunikat, czerwony(), 150); else stan("Wczytuję…", m.akcent, 150);
            bezPytania(komunikat != null ? "Spróbuj jeszcze raz." : "Test ruszy sam.", komunikat != null ? "Spróbuj jeszcze raz" : null, komunikat != null ? () -> { komunikat = null; g.zbuduj(); } : null);
            return;
        }
        if (krok > SWOJE) {
            zrob("To wszystko", null, "Tyle X5 zrozumiał. " + (zgodaNagran ? "Nagrania są dołączone do raportu." : "Raport jest bez nagrań."));
            LinearLayout l = Ui.pion(g, 10);
            for (int i = 0; i <= SWOJE; i++) l.addView(Ui.auto(napis((glosy[i] == null ? "–   " : trafione(i) ? "✓   " : "✗   ") + (i == SWOJE ? "Twoje własne słowa" : "„" + ZDANIA[i] + "”") + (glosy[i] == null ? "  pominięte" : ""), 21, glosy[i] == null ? m.sub : trafione(i) ? zielony() : czerwony(), Ui.J400), 14), Ui.lp(Ui.MATCH, 40));
            Ui.w(karta, l, PX, 40, PS, 330);
            bezPytania("Wynik jest zapisany.", "Gotowe", () -> lista(true));
            return;
        }
        final int i = krok;
        boolean swoje = i == SWOJE;
        if (swoje) zrob("Teraz własnymi słowami", "Możesz próbować, ile razy chcesz.", "Stuknij „Mów” i powiedz dowolne polecenie.", "Na przykład „puść coś innego”, „chce mi się kawy” albo „ile jeszcze przejadę”.");
        else zrob("Powiedz jedno zdanie", "Dmuchawa i muzyka mogą grać jak zwykle.", "Stuknij „Mów”. X5 uciszy muzykę.", "Gdy zobaczysz „Mów teraz”, powiedz zdanie zwykłym głosem.", "Nic więcej nie stukaj, X5 sam pozna koniec.");
        TextView z = napis("", 32, m.akcent, Ui.J600);
        Ui.dopasuj(z, swoje ? "Dowolne polecenie" : "„" + ZDANIA[i] + "”", PS, 32, 20, 2); z.setGravity(Gravity.CENTER);
        Ui.w(karta, z, PX, 30, PS, 84);
        if (nagrywa) {
            TextView t = napis("Mów teraz", 44, m.txt, Ui.J600); t.setGravity(Gravity.CENTER);
            Ui.w(karta, t, PX, 130, PS, 60);
            poziom = Ui.w(karta, new Poziom(g, m), PX, 208, PS, 40);
            napisNaZywo = napis("", 24, m.sub, Ui.J400); napisNaZywo.setGravity(Gravity.CENTER); napisNaZywo.setMaxLines(2);
            napisNaZywo.setText(naZywo);
            Ui.w(karta, napisNaZywo, PX, 270, PS, 76);
            bezPytania("Muzyka wróci sama.", null, null);
            return;
        }
        if (rozpoznaje || zajete) { stan(rozpoznaje ? "Chwila…" : "Uciszam muzykę i słucham szumu auta…", m.akcent, 170); bezPytania("Jeszcze nie mów.", null, null); return; }
        Sluch.Wynik w = glosy[i];
        guzik(w == null ? "Mów" : "Powtórz", w == null, PX, 130, PS, 84, () -> mow(i));
        if (w == null) { if (komunikat != null) stan(komunikat, czerwony(), 240); bezPytania("Zaraz po zdaniu X5 pokaże, co zrozumiał.", swoje ? "Pomiń" : "Pomiń zdanie", this::dalej); return; }
        boolean ok = trafione(i);
        TextView p = napis("", 26, ok ? zielony() : czerwony(), Ui.J600); p.setGravity(Gravity.CENTER);
        Ui.dopasuj(p, ok ? "✓  " + w.mowa.polecenie.nazwa : w.pewny() ? "Zrozumiał inaczej: " + w.mowa.polecenie.nazwa : "Nie zrozumiał. Powiedz jeszcze raz.", PS, 26, 18, 2);
        Ui.w(karta, p, PX, 236, PS, 68);
        TextView u = napis("", 21, m.sub, Ui.J400); u.setGravity(Gravity.CENTER);
        Ui.dopasuj(u, w.mowa.tekst.isEmpty() ? "Nie usłyszał żadnego słowa" : "Usłyszał: „" + w.mowa.tekst + "”", PS, 21, 15, 2);
        Ui.w(karta, u, PX, 312, PS, 60);
        if (swoje && w.pewny()) pytanie("Mikrofon – własne słowa", "Czy o to Ci chodziło?", "Dalej", this::dalej, null, "Tak", "Nie, o coś innego");
        else bezPytania(ok ? "Zgadza się. Muzyka już wróciła." : "Możesz powtórzyć albo iść dalej. Wszystko jest w raporcie.", "Dalej", this::dalej);
    }

    private void mow(int nr) {
        final int u = ustawienieMikrofonu(nr);
        komunikat = null; glosy[nr] = null; naZywo = ""; poziomMowy = 0;
        final Context c = g.getApplicationContext();
        wTle(() -> {
            Integer v = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
            Sluch.Wynik w;
            try {
                if (v != null) { glosPrzed = v; zapamietaj(g, usl(U_AUDIO, AUDIO, "setMasterVolume", v)); audio("setMasterVolume", 0); }
                Thread.sleep(350);
                w = Sluch.sluchaj(c, Sluch.ZRODLA[u], new Sluch.Stan() {
                    @Override public void mow() { nagrywa = true; H.post(Sprawdzian.this::odswiez); }
                    @Override public void poziom(int p) { poziomMowy = p; }
                    @Override public void slysze(String t) { naZywo = t; H.post(() -> { if (napisNaZywo != null) napisNaZywo.setText(t); }); }
                    @Override public boolean przerwane() { return czesc != MIKROFON; }
                });
            } catch (InterruptedException e) { return; }
            finally { nagrywa = false; glosnoscWroc(); }
            if (czesc != MIKROFON) return;
            if (w.blad != null) { komunikat = w.blad + " Spróbuj jeszcze raz."; log("  mikrofon: " + w.blad + "\n" + w.opis); return; }
            if (nr < odstepy.length) odstepy[nr] = w.najlepszyOdstep();
            glosy[nr] = w;
            if (nr >= odstepy.length - 1) Motyw.prefs(c).edit().putInt(Sluch.P_ZRODLO, Sluch.ZRODLA[ustawienieMikrofonu(odstepy.length)]).apply();
            String cel = nr == SWOJE ? "własne słowa" : "„" + ZDANIA[nr] + "”";
            log("  " + cel + " → " + (trafione(nr) ? "ZROZUMIANE" : w.pewny() ? "INACZEJ" : "NIE") + ", głośność przed " + v + "\n" + w.opis);
            odpowiedz(g, "Mikrofon – " + (nr == SWOJE ? "własne słowa, usłyszane" : "zdanie " + (nr + 1)), (trafione(nr) ? "zrozumiane" : w.pewny() ? "zrozumiane inaczej" : "niezrozumiane") + " („" + w.mowa.tekst + "” → " + w.mowa.polecenie + ")");
            if (Boolean.TRUE.equals(zgodaNagran) && w.nagranie != null) Sluch.zapiszProbe(c, (nr == SWOJE ? "wlasne" : "zdanie" + (nr + 1)) + "-" + Sluch.ZRODLA[u] + "-" + System.currentTimeMillis() % 100000, w.nagranie);
            w.nagranie = null;
        });
        g.zbuduj();
    }

    /** Pasek poziomu mikrofonu. */
    static final class Poziom extends View {
        final Motyw m; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); float v = 0;
        Poziom(Context c, Motyw m) { super(c); this.m = m; }
        @Override protected void onDraw(Canvas c) {
            v += (Math.min(1f, poziomMowy / 3000f) - v) * 0.35f;
            int n = 28; float w = getWidth() / (float) n;
            for (int i = 0; i < n; i++) { p.setColor(i < v * n ? m.akcent : m.ciemny ? 0x33FFFFFF : 0x22000000); c.drawRoundRect(i * w + 3, 0, (i + 1) * w - 3, getHeight(), 5, 5, p); }
            if (nagrywa) postInvalidateDelayed(80);
        }
    }

    // ================================================================== odświeżanie co sekundę
    private String tikStan = "";
    private boolean tikCzyta = false;

    void tik() {
        if (czesc == ANTENA && krok == 1 && zywy != null && przegladProc >= 0 && przegladProc <= 100) zywy.setText(przegladProc + "%");
        if (czesc == ANTENA && krok == 0 && !tikCzyta) {
            tikCzyta = true;
            TLO.execute(() -> { Integer f = Sterowanie.freq(); boolean inna = f != null && !f.equals(Sterowanie.wiadomoFreq); if (f != null) Sterowanie.wiadomoFreq = f; tikCzyta = false; if (inna) H.post(this::odswiez); });
        }
        String s = czesc == ROZMOWA ? String.valueOf(wRozmowie()) : czesc == MIKROFON && !Mowa.jest(g) ? "" : czesc == MIKROFON ? "jest" : czesc == DZWIEK && !Odblokuj.jest(g) ? Odblokuj.krok(g) + "|" + Odblokuj.blad : czesc == DZWIEK ? g.odt.gra() + g.odt.tytul() : "";
        if (czesc == MIKROFON && zywy != null && Mowa.pobiera) zywy.setText(Math.max(0, Mowa.procent) + "%");
        if (tikStan.isEmpty()) tikStan = s;
        if (!s.equals(tikStan)) { tikStan = s; odswiez(); }
    }

    /** X5 nie jest na ekranie, a trwa część „Rozmowa”: gdy zacznie się rozmowa, X5 wraca sam. */
    static void pilnujRozmowy(Glowna g) {
        H.removeCallbacksAndMessages("rozmowa");
        if (czesc != ROZMOWA) return;
        H.postAtTime(new Runnable() {
            int jest = 0;
            @Override public void run() {
                if (czesc != ROZMOWA || g.naWierzchu()) return;
                Sprawdzian s = g.sprawdzian;
                jest = s != null && s.wRozmowie() ? jest + 1 : 0;
                if (jest == 3 && !g.zewnetrzna) { log("  rozmowa trwa – X5 wraca na ekran"); g.wrocNaWierzch(); }   // 3 s: okno rozmowy radia zdążyło się pokazać
                H.postAtTime(this, "rozmowa", android.os.SystemClock.uptimeMillis() + 1000);
            }
        }, "rozmowa", android.os.SystemClock.uptimeMillis() + 1000);
    }

    // ================================================================== wynik
    private void wyslij() {
        raport = true;
        TLO.execute(() -> {   // po zapisaniu dziennika ostatniej części
            final String d = dziennik(g);
            StringBuilder o = new StringBuilder("=== SPRAWDŹ W AUCIE – ODPOWIEDZI ===\n");
            for (Map.Entry<String, String> x : odpowiedzi(g).entrySet()) o.append(x.getKey()).append(": ").append(x.getValue()).append('\n');
            final String n = Sluch.proby(g);
            H.post(() -> { g.raportDiag = d; g.zlozRaport(o.toString()); g.serwer.nagrania = n; odswiez(); });
        });
        g.zbuduj();
    }

    private void ekranRaportu() {
        String ip = Serwer.adres();
        if (g.raportKod != null) { zrob("Wynik jest na serwerze", null, "W czacie z Claude napisz: „raport X5 " + g.raportKod + "”."); }
        else if (ip == null) zrob("Radio nie ma internetu", null, "Włącz w iPhonie „Hotspot osobisty”.", "Poczekaj, aż radio się połączy, i stuknij „Spróbuj jeszcze raz”.");
        else {
            zrob("Wyślij mi wynik", null, "Na iPhonie otwórz „Aparat” i skieruj go na kod.", "Stuknij żółty napis, który się pojawi.", "Na stronie stuknij „Pobierz raport”.", "W czacie z Claude: „+” → „Pliki” → x5-diagnostyka.txt.");
            ImageView qr = new ImageView(g);
            qr.setImageBitmap(g.kodQR("http://" + ip + ":" + Serwer.PORT + "/", 350));
            Ui.w(karta, qr, PX + 100, 30, 350, 350);
        }
        bezPytania("Po wysłaniu zostaje na radiu. Możesz wrócić i dorobić kolejne części.", "Gotowe", () -> { raport = false; g.zbuduj(); });
        if (ip == null) guzik("Spróbuj jeszcze raz", false, 560, 538, 320, 60, this::wyslij);
    }
}
