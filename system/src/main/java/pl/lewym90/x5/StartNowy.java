package pl.lewym90.x5;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Nowe wyglądy Startu (od 1.6), do wyboru w Ustawieniach → Wygląd:
 *   „Mapa w tle” (A), „Zegary X5” (B, StartZegary), „Nastrój” (C), „Szyba” (D, StartSzyba), „Ceramika” (od 1.9, StartCeramika). „Obecny” buduje Glowna jak dotąd.
 * Każdy wygląd sam przechodzi z widoku bez prowadzenia na widok z manewrem, gdy nawigacja zaczyna prowadzić, i z powrotem.
 * Dane (pogoda, Kalendarz, muzyka, GPS, nawigacja) bierze z Glowna; Glowna woła odswiez(…) przy każdej zmianie.
 */
abstract class StartNowy {
    static final String KLASYCZNY = "klasyczny", MAPA = "mapa", ZEGARY = "zegary", NASTROJ = "nastroj", SZYBA = "szyba", CERAMIKA = "ceramika";
    static final String[] STYLE = { KLASYCZNY, MAPA, ZEGARY, NASTROJ, SZYBA, CERAMIKA };
    static final String[] NAZWY = { "Obecny", "Mapa w tle", "Zegary X5", "Nastrój", "Szyba", "Ceramika" };
    static final int ZEGAR = 1, POGODA = 2, KAL = 4, MUZ = 8, POSTEP = 16, NAWI = 32, POZ = 64, WSZYSTKO = 127;
    static final int W = 1280, H = 720;
    static final Locale PL = new Locale("pl", "PL");

    static String styl(Context c) {
        String s = Motyw.prefs(c).getString("styl_startu", KLASYCZNY);
        for (String x : STYLE) if (x.equals(s)) return s;
        return KLASYCZNY;
    }

    static StartNowy utworz(Glowna g, String styl) {
        switch (styl) {
            case ZEGARY: return new StartZegary(g);
            case NASTROJ: return new Nastroj(g);
            case SZYBA: return new StartSzyba(g);
            case CERAMIKA: return new StartCeramika(g);
            default: return new MapaWTle(g);
        }
    }

    final Glowna g;
    final FrameLayout e;
    final Motyw m;
    /** Jasny motyw (Ustawienia → Wygląd → Motyw: jasny albo automatyczny w dzień). */
    final boolean jasny;
    /** Kolor akcentu z Ustawień w wersji na tło wyglądu. */
    final int akcent;

    StartNowy(Glowna g) {
        this.g = g; this.e = g.ekran; this.m = g.m;
        jasny = !m.ciemny;
        akcent = jasny ? m.akcent : Motyw.akcentCiemny(m.kolor);
    }

    /** Ikony pogody są narysowane na ciemne tło (jasna chmura) – na jasnym je przyciemniamy. */
    void ikonaPogody(ImageView v) {
        if (g.pogoda == null) { v.setImageDrawable(null); return; }   // zanim przyjdzie pogoda – puste miejsce (nie zastępcza ikona)
        v.setImageResource(ikonaPogody());
        if (jasny) v.setColorFilter(0xFFB3BAC4, android.graphics.PorterDuff.Mode.MULTIPLY); else v.clearColorFilter();
    }

    abstract int tlo();
    abstract void buduj();
    abstract void odswiez(int co);

    // ================================================================== wspólne dane
    /** Stan prowadzenia: moja nawigacja albo powiadomienie OsmAnd / HERE / Google. */
    static final class Man {
        boolean on, wlasna;
        String dyst = "", tekst = "", znak = "", eta = "", zostalo = "", czas = "", lim = "", ikona = "", linia = "";
        Bitmap ik;
        float postep = -1;
        int[][] pasy;          // pasy ruchu z mojej nawigacji (null = brak)
        boolean pasyMij;
    }

    Man man() {
        Man x = new Man();
        Nawigacja n = g.nawi;
        if (n.prowadzi) {
            x.on = x.wlasna = true;
            x.dyst = n.dyst; x.tekst = n.tekst; x.znak = n.znak; x.eta = n.eta; x.zostalo = n.zostalo; x.czas = n.czas; x.lim = n.lim; x.ikona = n.ikona;
            x.pasy = n.pasy; x.pasyMij = n.pasyMij;
            double k = Nawigacja.km(n.zostalo);
            if (n.kmStart > 0 && k > 0) x.postep = (float) Math.max(0, Math.min(1, 1 - k / n.kmStart));
            x.czas = krotko(x.czas);
            return x;
        }
        String[] s = Sluchacz.nawigacja;
        if (s != null && !(s[0].isEmpty() && s[1].isEmpty())) { x.on = true; x.dyst = s[0]; x.tekst = s[1]; x.linia = krotko(s[2]); x.ik = Sluchacz.nawigacjaIkona; }
        return x;
    }

    /** „13 godz. 47 min” → „13 h 47 min” – krótsze, mieści się w kolumnie (na radiu liczy się każdy piksel). */
    static String krotko(String s) {
        if (s == null) return "";
        return s.replace(" godz. ", " h ").replace(" godz.", " h").replace(" godz ", " h ").replace("godz.", "h");
    }

    private static final java.util.regex.Pattern DOPISEK = java.util.regex.Pattern.compile(
            "\\s*(?:[-–—]\\s*|[(\\[]\\s*)(?:\\d{4}\\s+)?(?:digital\\s+)?(?:remaster(?:ed)?(?:\\s+version)?|radio\\s+edit|single\\s+version|album\\s+version|original\\s+mix|mono(?:\\s+version)?|stereo(?:\\s+version)?|explicit|bonus\\s+track)(?:\\s+\\d{4})?(?:\\s+version)?\\s*[)\\]]?",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Tytuł na kartach Startu bez dopisków wydania („– Remastered 2011”, „(Radio Edit)”); pełny jest na ekranie Muzyka. */
    static String krotkiTytul(String t) {
        if (t == null || t.isEmpty()) return "";
        String k = DOPISEK.matcher(t).replaceAll("").trim();
        return k.isEmpty() ? t : k;
    }

    Bitmap strzalka(Man x, int rozm, int kolor) {
        if (!x.wlasna && x.ik != null) return x.ik;
        return Widoki.strzalka(x.ikona, x.tekst, rozm, kolor);
    }

    /** „350 m” → {„350”, „m”}; „1,2 km” → {„1,2”, „km”}; inne napisy w całości. */
    static String[] liczba(String d) {
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("^\\s*([0-9]+(?:[.,][0-9]+)?)\\s*(km|m)\\s*$").matcher(d == null ? "" : d.replace('\u00a0', ' '));
        if (r.find()) return new String[] { r.group(1), r.group(2) };
        return new String[] { d == null || d.isEmpty() ? "–" : d, "" };
    }

    /** Prędkość w km/h albo -1 (brak GPS albo postój – na postoju GPS „pływa”). */
    int kmh() {
        if (!g.maFix) return -1;
        int v = Math.round(g.predkosc * 3.6f);
        return v >= 4 ? v : -1;
    }

    String godzina() { return new SimpleDateFormat("H:mm", PL).format(new Date()); }
    String data() { return new SimpleDateFormat("EEEE, d MMMM", PL).format(new Date()); }

    String temp() { return g.pogoda == null ? "–" : Dane.minus(Math.round(g.pogoda.temp)) + "°"; }
    String odczuwalna() { return g.pogoda == null ? "pobieram pogodę…" : "odczuwalna " + Dane.minus(Math.round(g.pogoda.odcz)) + "°"; }
    int ikonaPogody() { return g.pogoda == null ? R.drawable.ic_spot : Dane.ikonaPogody(g.pogoda.kod, g.pogoda.noc(System.currentTimeMillis())); }
    /** Kolor ostrzeżenia drogowego (ślisko, mróz) albo 0, gdy spokojnie. */
    int kolorOstrzezenia() { return g.pogoda == null || g.pogoda.poziom == 0 ? 0 : g.pogoda.poziom == 2 ? (jasny ? 0xFFC2311E : 0xFFFF8A78) : (jasny ? 0xFFA45F00 : 0xFFFFC46B); }
    /** „Bez opadów 12 godz.” + „Jutro 5° / 10°” → jedno zdanie po drugim, bez podwójnych kropek. */
    static String polacz(String a, String b) {
        a = a == null ? "" : a.replace(" · ", ", ").trim(); b = b == null ? "" : b.replace(" · ", ", ").trim();
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        return a + (a.endsWith(".") ? " " : ". ") + b + (b.endsWith(".") ? "" : ".");
    }

    static String zdanie(String s) { return s == null || s.isEmpty() ? "" : s.charAt(0) + s.substring(1).toLowerCase(PL); }

    /** Cele dla szybkich przycisków: ostatnie i zapisane miejsca z nawigacji (bez domu – dom jest w doku). */
    List<String[]> szybkieCele(int ile) {
        List<String[]> l = new ArrayList<>();
        for (String[] c : g.nawi.cele) if (!"home".equals(c[4]) && l.size() < ile) l.add(c);
        return l;
    }

    // ================================================================== wspólne akcje
    void dokad() {
        g.otworzNawigacje();
        if (g.nawiWlasna()) g.nawi.szukaj("");
    }

    void jedzDo(String[] c) {
        if (!g.nawiWlasna()) { g.otworzNawigacje(); return; }
        double la, lo;
        try { la = Double.parseDouble(c[2]); lo = Double.parseDouble(c[3]); } catch (Throwable t) { dokad(); return; }
        g.otworzNawigacje();
        g.nawi.jedz(la, lo, c[0], c[1], w -> {
            if (w.equals("ok") || w.equals("prowadzi")) return;
            g.toast(w.equals("brak-gps") ? "Czekam na sygnał GPS – stuknij za chwilę" : w.equals("brak-trasy") ? "Nie udało się wyznaczyć trasy – sprawdź internet" : "Nawigacja nie przyjęła celu (" + w + ")");
        });
    }

    void prowadzDo(Dane.Wpis a) {
        g.otworzNawigacje();
        if (g.nawiWlasna() && a != null && !a.miejsce.isEmpty()) g.nawi.szukaj(a.miejsce);
    }

    void kalendarzUstawienia() { g.sekcja = "kalendarz"; g.pokaz("ustawienia"); }

    /** Stuknięcie wpisu z Kalendarza na Starcie: karta Kalendarza (albo połączenie, gdy niepołączony). */
    void kalendarzKarta() { if (g.adresKalendarza().isEmpty()) kalendarzUstawienia(); else g.pokazKalendarz(); }

    void dostepPowiadomien() {
        try { g.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Throwable t) { g.toast("Nie udało się otworzyć"); }
    }

    /** Akcje doku: 0 Do domu, 1 Telefon, 2 Radio, 3 Korektor, 4 Kalendarz (karta), 5 Aplikacje. Samochód jest w Ustawieniach. */
    static final String[] DOK = { "Do domu", "Telefon", "Radio", "Korektor", "Kalendarz", "Aplikacje" };
    static final int[] DOK_IK = { R.drawable.ic_home, R.drawable.ic_phone, R.drawable.ic_radio, R.drawable.ic_eq, R.drawable.ic_calendar, R.drawable.ic_apps };

    // ================================================================== klocki
    TextView t(String s, float px, int kol, Typeface f) { return Ui.tekst(g, s, px, kol, f); }

    TextView wiele(String s, float px, int kol, Typeface f, int linie) {
        TextView v = t(s, px, kol, f);
        v.setSingleLine(false); v.setMaxLines(linie);
        return v;
    }

    static GradientDrawable szklo(int kolor, float r, int ramka) { return Ui.pelne(kolor, r, ramka, 1); }

    static GradientDrawable owal(int kolor, int ramka, int gr) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(kolor);
        if (ramka != 0) d.setStroke(gr, ramka);
        return d;
    }

    ImageView guzik(int ikona, int rozm, int tloKol, int ikKol, int ramka, float wypelnienie) {
        ImageView v = new ImageView(g);
        v.setImageResource(ikona);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Math.round(rozm * wypelnienie);
        v.setPadding(pad, pad, pad, pad);
        v.setBackground(owal(tloKol, ramka, 1));
        v.setColorFilter(ikKol);
        nacisk(v);
        return v;
    }

    /** Lekkie wciśnięcie pod palcem – odpowiedź na dotyk. */
    @SuppressLint("ClickableViewAccessibility")
    static void nacisk(View v) {
        v.setOnTouchListener((x, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            return false;
        });
    }

    /** Znak ograniczenia prędkości (biały, czerwona obwódka). */
    TextView znak(int rozm) {
        TextView v = t("", rozm * 0.42f, 0xFF111111, Ui.J600);
        v.setGravity(Gravity.CENTER);
        v.setBackground(owal(0xFFFFFFFF, 0xFFE0392B, Math.max(4, rozm / 11)));
        return v;
    }

    // ================================================================== barwy z okładki
    /** Trzy wyraźne barwy okładki (najbardziej nasycone, różne odcienie) albo null. */
    static int[] barwy(Bitmap b) {
        if (b == null) return null;
        Bitmap s;
        try { s = Bitmap.createScaledBitmap(b, 18, 18, true); } catch (Throwable t) { return null; }
        int[] px = new int[18 * 18];
        s.getPixels(px, 0, 18, 0, 0, 18, 18);
        float[] hsv = new float[3];
        int n = px.length;
        float[] h = new float[n], sc = new float[n];
        for (int i = 0; i < n; i++) {
            android.graphics.Color.colorToHSV(px[i], hsv);
            h[i] = hsv[0];
            sc[i] = hsv[2] < 0.14f ? -1 : hsv[1] * (0.35f + hsv[2]);
        }
        int[] wyb = new int[3];
        int ile = 0;
        for (int k = 0; k < 3; k++) {
            int naj = -1;
            for (int i = 0; i < n; i++) {
                if (sc[i] < 0.08f) continue;
                boolean blisko = false;
                for (int j = 0; j < ile; j++) { float d = Math.abs(h[i] - h[wyb[j]]); if (Math.min(d, 360 - d) < 38) blisko = true; }
                if (blisko) continue;
                if (naj < 0 || sc[i] > sc[naj]) naj = i;
            }
            if (naj < 0) break;
            wyb[ile++] = naj;
        }
        if (ile == 0) return null;
        int[] w = new int[3];
        for (int k = 0; k < 3; k++) w[k] = px[wyb[Math.min(k, ile - 1)]] | 0xFF000000;
        if (ile < 3) { w[2] = przyciemnij(w[0], 0.55f); if (ile < 2) w[1] = przesun(w[0], 40); }
        return w;
    }

    static int przyciemnij(int c, float k) {
        return 0xFF000000 | (Math.round(((c >> 16) & 255) * k) << 16) | (Math.round(((c >> 8) & 255) * k) << 8) | Math.round((c & 255) * k);
    }

    static int przesun(int c, float o) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        hsv[0] = (hsv[0] + o) % 360;
        return android.graphics.Color.HSVToColor(hsv);
    }

    /** Barwy zastępcze (gdy brak okładki): akcent, granat i fiolet – nocą ciemniej. */
    int[] barwyZastepcze(boolean noc) {
        return noc ? new int[] { przyciemnij(akcent, 0.8f), 0xFF2F2A6B, 0xFF1F5F7A } : new int[] { akcent, 0xFF3D6FB0, 0xFF7A5BB0 };
    }

    /** Na jasne tło: barwy rozjaśnione (pastelowe), żeby tło nie biło po oczach, a ciemny tekst był czytelny. */
    static int[] pastel(int[] k) {
        int[] w = new int[k.length];
        for (int i = 0; i < k.length; i++) w[i] = mieszaj(k[i], 0xFFFFFFFF, 0.5f);
        return w;
    }

    static int mieszaj(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), gg = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bb = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (gg << 8) | bb;
    }

    /**
     * Mała bitmapa z miękkimi plamami barw (64×36). Rozciągnięta na ekran z wygładzaniem daje rozmyte tło
     * bez kosztownego rozmywania w czasie rzeczywistym (Android 11 w radiu nie ma RenderEffect).
     */
    static Bitmap plamy(int[] k, int w, int h, int baza) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(baza);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float[][] m = { { 0.18f, 0.72f, 0.48f }, { 0.48f, 0.16f, 0.52f }, { 0.80f, 0.86f, 0.46f }, { 0.30f, 0.30f, 0.26f } };
        for (int i = 0; i < 4; i++) {
            int kol = i < 3 ? k[i] : jasniej(k[0]);
            float r = m[i][2] * w;
            p.setShader(new RadialGradient(m[i][0] * w, m[i][1] * h, r, new int[] { (kol & 0xFFFFFF) | (i < 3 ? 0xE6000000 : 0x55000000), kol & 0xFFFFFF }, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
        }
        return b;
    }

    static int jasniej(int c) {
        int r = (c >> 16) & 255, gg = (c >> 8) & 255, b = c & 255;
        return 0xFF000000 | ((r + (255 - r) / 2) << 16) | ((gg + (255 - gg) / 2) << 8) | (b + (255 - b) / 2);
    }

    /** Płynna zmiana obrazu (nowa okładka = nowe barwy). */
    static void zmienObraz(ImageView v, Bitmap b) {
        if (v.getDrawable() == null) { v.setImageBitmap(b); return; }
        android.graphics.drawable.TransitionDrawable td = new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[] {
                v.getDrawable(), new android.graphics.drawable.BitmapDrawable(v.getResources(), b) });
        td.setCrossFadeEnabled(true);
        v.setImageDrawable(td);
        td.startTransition(700);
    }

    /** Pionowy gradient (do winiet i przyciemnień). */
    static View gradient(Context c, GradientDrawable.Orientation o, int... kolory) {
        View v = new View(c);
        v.setBackground(new GradientDrawable(o, kolory));
        return v;
    }

    // ================================================================== karta „co gra” (wspólna dla A i C)
    /** Widoki muzyki zbudowane przez wygląd; uzupełnia je pokazMuzyke(). */
    ImageView ivOkl, ivGraj;
    TextView tvZr, tvTyt, tvWyk, tvT1, tvT2;
    Widoki.Pasek pasek;
    View muzTresc, muzBrak;
    TextView tvBrak, tvBrakOpis;
    int szerTyt = 300, maksTyt = 25, minTyt = 18;
    String ostatniaOkladka = "";

    /** Uzupełnia widoki muzyki; zwraca stan (do barw tła). */
    Glowna.Muz pokazMuzyke() {
        Glowna.Muz s = g.muzyka();
        if (muzTresc == null) return s;
        if (!s.jest) {
            muzTresc.setVisibility(View.INVISIBLE);
            if (muzBrak != null) {
                muzBrak.setVisibility(View.VISIBLE);
                tvBrak.setText(s.dostep ? "Nic nie gra" : "Muzyka");
                tvBrakOpis.setText(s.dostep ? "Stuknij, żeby wybrać iPhone albo Radio FM." : "Stuknij i włącz „X5 System” w dostępie do powiadomień.");
                muzBrak.setOnClickListener(v -> { if (s.dostep) g.pokaz("muzyka"); else dostepPowiadomien(); });
            }
            return s;
        }
        muzTresc.setVisibility(View.VISIBLE);
        if (muzBrak != null) muzBrak.setVisibility(View.GONE);
        if (tvZr != null) tvZr.setText(s.zrodlo.equalsIgnoreCase(s.tytul) ? "" : s.zrodlo);   // Radio FM bez opisu: nie dwa razy „Radio FM”
        Ui.dopasuj(tvTyt, s.tytul.isEmpty() ? "—" : krotkiTytul(s.tytul), szerTyt, maksTyt, minTyt, 2);
        if (tvWyk != null) { tvWyk.setText(s.wyk); tvWyk.setVisibility(s.wyk.isEmpty() ? View.GONE : View.VISIBLE); }
        if (ivGraj != null) ivGraj.setImageResource(s.gra ? R.drawable.ic_pause : R.drawable.ic_play);
        if (ivOkl != null) {
            String k = s.klucz + (s.okladka == null ? "" : "#" + s.okladka.getGenerationId());
            if (!k.equals(ostatniaOkladka)) { ostatniaOkladka = k; ivOkl.setImageBitmap(s.okladka != null ? s.okladka : g.obraz("tla/winyl.jpg")); }
        }
        pokazPostep(s);
        return s;
    }

    void pokazPostep(Glowna.Muz s) {
        if (pasek == null) return;
        if (s == null) { if (!g.odt.jest()) return; s = new Glowna.Muz(); s.jest = true; s.dl = g.odt.dlugosc(); s.poz = g.odt.pozycja(); }
        boolean ma = s.jest && s.dl > 0;
        pasek.setVisibility(ma ? View.VISIBLE : View.INVISIBLE);
        if (tvT1 != null) { tvT1.setVisibility(ma ? View.VISIBLE : View.INVISIBLE); tvT2.setVisibility(ma ? View.VISIBLE : View.INVISIBLE); }
        if (!ma) return;
        pasek.czesc(s.poz / (float) s.dl);
        if (tvT1 != null) { tvT1.setText(Glowna.czasUtworu(s.poz)); tvT2.setText(Glowna.czasUtworu(s.dl)); }
    }

    /** prev / graj / następny. */
    LinearLayout sterowanie(int maly, int duzy, int odstep, int jasny, int ciemny, int ramka) { return sterowanie(maly, duzy, odstep, jasny, ciemny, ramka, false); }

    /** rowno = przyciski rozłożone na całą szerokość (równe odstępy). */
    LinearLayout sterowanie(int maly, int duzy, int odstep, int jasny, int ciemny, int ramka, boolean rowno) {
        LinearLayout r = Ui.poziom(g, rowno ? 0 : odstep);
        r.setGravity(Gravity.CENTER_VERTICAL);
        ImageView prev = guzik(R.drawable.ic_prev, maly, 0, jasny, ramka, 0.3f);
        prev.setOnClickListener(v -> g.odt.poprzedni());
        ivGraj = guzik(R.drawable.ic_pause, duzy, jasny, ciemny, 0, 0.3f);
        ivGraj.setOnClickListener(v -> { if (g.odt.gra()) g.nawi.glos.uzytkownik(); g.odt.przelacz(); });
        ImageView next = guzik(R.drawable.ic_next, maly, 0, jasny, ramka, 0.3f);
        next.setOnClickListener(v -> g.odt.nastepny());
        r.addView(prev, Ui.lp(maly, maly));
        if (rowno) r.addView(new View(g), Ui.lpW(0, 1, 1));
        r.addView(ivGraj, Ui.lp(duzy, duzy));
        if (rowno) r.addView(new View(g), Ui.lpW(0, 1, 1));
        r.addView(next, Ui.lp(maly, maly));
        return r;
    }

    // ================================================================== kalendarz (wspólne napisy)
    /** [nagłówek, tytuł, opis] najbliższego wpisu albo stanu Kalendarza; wpis = null, gdy brak. */
    Object[] kalendarz() {
        if (g.adresKalendarza().isEmpty()) return new Object[] { "Kalendarz", "Połącz z iPhone'em", "Stuknij – pokażę kod do zeskanowania.", null };
        List<Dane.Wpis> n = g.nadchodzace();
        if (n == null) return new Object[] { "Kalendarz", g.bladKalendarza != null ? "Nie mogę pobrać planu" : "Pobieram plan…", g.bladKalendarza != null ? g.bladKalendarza : "", null };
        if (n.isEmpty()) return new Object[] { "Kalendarz", "Brak planów", "na najbliższe 5 tygodni", null };
        Dane.Wpis a = n.get(0);
        String o = Glowna.odliczanie(a, System.currentTimeMillis());
        String opis = a.miejsce.isEmpty() ? o : a.miejsce + ", " + o;
        return new Object[] { g.kiedy(a), a.tytul, opis, a };
    }

    // ================================================================== A. MAPA W TLE
    static final class MapaWTle extends StartNowy {
        final int TXT, SUB, SZKLO, KRAWEDZ, MGLA, KRESKA, POLE, NA_AKCENCIE, GRAJ, GRAJ_IK;
        private MapaView mapa;
        private TextView gps;
        private LinearLayout lewa, prawa;
        private View pulpit, kal, manewr, eta, czasRog, dokadP;
        private TextView tvZeg, tvData, tvTemp, tvOdcz, tvPog2, tvOstrz, kKiedy, kTyt, kOpis, kJedz;
        private ImageView ivPog, ivMan, tloMuz;
        private TextView mDyst, mJedn, mTekst, mZnak, eDoj, eZost, eCzas, eLinia, rZeg, rTemp;
        private LinearLayout eKolumny, szybkie;
        private View ePasek, ePasekTlo;
        private LinearLayout predk;
        private TextView vPred, znak;
        private Widoki.Pasy mPasy;
        private Dane.Wpis wpis;
        private String barwyKlucz = "";

        MapaWTle(Glowna g) {
            super(g);
            TXT = jasny ? 0xFF1A1D23 : 0xFFEEF1F5; SUB = jasny ? 0xFF5B6472 : 0xFFA3ACB9;
            SZKLO = jasny ? 0xDBFFFFFF : 0xBD0B0E14; KRAWEDZ = jasny ? 0x1A0F172A : 0x17FFFFFF;
            MGLA = jasny ? 0xF4F6F9 : 0x060910;   // kolor winiety (bez kanału alfa)
            KRESKA = jasny ? 0x17000000 : 0x14FFFFFF; POLE = jasny ? 0x0D000000 : 0x0FFFFFFF;
            NA_AKCENCIE = jasny ? 0xFFFFFFFF : 0xFF1A1006;
            GRAJ = jasny ? 0xFF1A1D23 : 0xFFFFFFFF; GRAJ_IK = jasny ? 0xFFFFFFFF : 0xFF0B0D11;
        }

        @Override int tlo() { return jasny ? 0xFFE9ECEF : 0xFF0B0D11; }

        @Override void buduj() {
            mapa = new MapaView(g, jasny ? MapaOffline.JASNA : MapaOffline.GRANAT, akcent, true);
            mapa.auto(0.547f, 0.70f);
            mapa.setOnClickListener(v -> g.otworzNawigacje());
            Ui.w(e, mapa, 0, 0, W, H);
            // winieta: ciemniej pod panelami po lewej, na dole i z prawej – tekst czytelny, środek mapy jasny
            Ui.w(e, gradient(g, GradientDrawable.Orientation.LEFT_RIGHT, 0xE0000000 | MGLA, 0x80000000 | MGLA, MGLA), 0, 0, 620, H);
            Ui.w(e, gradient(g, GradientDrawable.Orientation.RIGHT_LEFT, 0x99000000 | MGLA, MGLA), W - 340, 0, 340, H);
            Ui.w(e, gradient(g, GradientDrawable.Orientation.BOTTOM_TOP, 0xE6000000 | MGLA, MGLA), 0, H - 180, W, 180);

            gps = t("Szukam sygnału GPS…", 18, SUB, Ui.J400);
            gps.setPadding(18, 10, 18, 10);
            gps.setBackground(szklo(SZKLO, 18, KRAWEDZ));
            Ui.w(e, gps, 560, 470, Ui.WRAP, Ui.WRAP);

            lewa = Ui.pion(g, 14);
            Ui.w(e, lewa, 28, 24, 456, Ui.WRAP);
            pulpit = budujPulpit(); kal = budujKalendarz(); manewr = budujManewr(); eta = budujEta();
            for (View v : new View[] { pulpit, kal, manewr, eta }) lewa.addView(v, Ui.lp(456, Ui.WRAP));

            prawa = Ui.pion(g, 14);
            Ui.w(e, prawa, W - 28 - 330, 24, 330, Ui.WRAP);
            czasRog = budujCzasRog(); prawa.addView(czasRog, Ui.lp(330, Ui.WRAP));
            // ikonki przy zegarze: bez prowadzenia obok dużej godziny, z prowadzeniem przed godziną w rogu
            g.status.male().przy(tvZeg, false, false).przy(rTemp, true, false).przy(rZeg, true, false);
            prawa.addView(budujMuzyke(), Ui.lp(330, Ui.WRAP));
            dokadP = budujDokad(); prawa.addView(dokadP, Ui.lp(330, Ui.WRAP));

            predk = Ui.poziom(g, 14);
            predk.setGravity(Gravity.CENTER_VERTICAL);
            predk.setPadding(12, 10, 22, 10);
            predk.setBackground(szklo(SZKLO, 40, KRAWEDZ));
            znak = znak(56);
            predk.addView(znak, Ui.lp(56, 56));
            LinearLayout pv = Ui.poziom(g, 8);
            pv.setGravity(Gravity.BOTTOM);
            vPred = t("", 46, TXT, Ui.J500);
            pv.addView(vPred);
            pv.addView(t("km/h", 16, SUB, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 0, 0, 6));
            predk.addView(pv);
            predk.setOnClickListener(x -> g.otworzKomputer());
            Ui.w(e, predk, 28, H - 26 - 76, Ui.WRAP, 76);

            budujDok();
            odswiez(WSZYSTKO);
        }

        private LinearLayout panel(int padL, int padT, int padR, int padB) {
            LinearLayout p = Ui.pion(g, 0);
            p.setPadding(padL, padT, padR, padB);
            p.setBackground(szklo(SZKLO, 22, KRAWEDZ));
            return p;
        }

        private View budujPulpit() {
            LinearLayout p = panel(26, 20, 26, 22);
            tvZeg = t("", 112, TXT, Ui.J300);
            tvZeg.setLetterSpacing(-0.02f);
            p.addView(tvZeg);
            tvData = t("", 21, SUB, Ui.J400);
            p.addView(tvData, Ui.lpM(Ui.WRAP, Ui.WRAP, 4, -18, 0, 0));
            p.addView(Ui.kreska(g, KRESKA), Ui.lpM(Ui.MATCH, 1, 0, 18, 0, 16));
            LinearLayout r = Ui.poziom(g, 16);
            r.setGravity(Gravity.CENTER_VERTICAL);
            ivPog = new ImageView(g);
            r.addView(ivPog, Ui.lp(56, 46));
            LinearLayout c = Ui.pion(g, 4);
            LinearLayout r1 = Ui.poziom(g, 12);
            r1.setGravity(Gravity.BOTTOM);
            tvTemp = t("", 40, TXT, Ui.J400);
            tvOdcz = t("", 18, SUB, Ui.J400);
            r1.addView(tvTemp); r1.addView(tvOdcz, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 0, 0, 5));
            c.addView(r1);
            tvPog2 = Ui.auto(t("", 18, SUB, Ui.J400), 14);
            c.addView(tvPog2);
            r.addView(c, Ui.lpW(0, Ui.WRAP, 1));
            p.addView(r);
            g.doPogody(r);
            tvOstrz = Ui.auto(t("", 19, jasny ? 0xFFA45F00 : 0xFFFFC46B, Ui.J500), 14);
            p.addView(tvOstrz, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 12, 0, 0));
            return p;
        }

        private View budujKalendarz() {
            LinearLayout p = panel(26, 18, 26, 20);
            kKiedy = t("", 18, akcent, Ui.J500);
            p.addView(kKiedy);
            kTyt = wiele("", 30, TXT, Ui.J500, 2);
            p.addView(kTyt, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
            kOpis = t("", 18, SUB, Ui.J400);
            p.addView(kOpis, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
            kJedz = t("Prowadź", 19, akcent, Ui.J500);
            kJedz.setGravity(Gravity.CENTER_VERTICAL);
            kJedz.setPadding(20, 0, 22, 0);
            kJedz.setCompoundDrawablePadding(10);
            android.graphics.drawable.Drawable ik = g.getDrawable(R.drawable.ic_nav);
            if (ik != null) { ik = ik.mutate(); ik.setTint(akcent); ik.setBounds(0, 0, 22, 22); kJedz.setCompoundDrawables(ik, null, null, null); }
            kJedz.setBackground(szklo((akcent & 0xFFFFFF) | 0x1F000000, 26, (akcent & 0xFFFFFF) | 0x80000000));
            kJedz.setOnClickListener(v -> prowadzDo(wpis));
            nacisk(kJedz);
            p.addView(kJedz, Ui.lpM(Ui.WRAP, 52, 0, 14, 0, 0));
            p.setOnClickListener(v -> kalendarzKarta());
            return p;
        }

        private View budujManewr() {
            LinearLayout p = panel(24, 22, 26, 22);
            LinearLayout r = Ui.poziom(g, 18);
            r.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout kaf = new FrameLayout(g);
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { jasniej(akcent), akcent });
            gd.setCornerRadius(20);
            kaf.setBackground(gd);
            ivMan = new ImageView(g);
            kaf.addView(ivMan, new FrameLayout.LayoutParams(60, 60, Gravity.CENTER));
            r.addView(kaf, Ui.lp(92, 92));
            mDyst = t("", 64, TXT, Ui.J500);
            r.addView(mDyst);
            mJedn = t("", 30, SUB, Ui.J400);
            r.addView(mJedn, Ui.lpM(Ui.WRAP, Ui.WRAP, -12, 18, 0, 0));
            p.addView(r);
            mTekst = wiele("", 26, TXT, Ui.J500, 2);
            p.addView(mTekst, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
            mZnak = t("", 18, SUB, Ui.J400);
            p.addView(mZnak, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 8, 0, 0));
            mPasy = new Widoki.Pasy(g, 54, 62, TXT, (TXT & 0xFFFFFF) | 0x47000000, (TXT & 0xFFFFFF) | 0x33000000, (akcent & 0xFFFFFF) | (jasny ? 0x26000000 : 0x38000000), Ui.J400);
            p.addView(mPasy, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 16, 0, 0));
            p.setOnClickListener(v -> g.otworzNawigacje());
            return p;
        }

        private View budujEta() {
            FrameLayout f = new FrameLayout(g);
            f.setBackground(szklo(SZKLO, 22, KRAWEDZ));
            eKolumny = Ui.poziom(g, 0);
            eKolumny.setPadding(24, 18, 24, 22);
            eDoj = kolumna(eKolumny, "Przyjazd"); eZost = kolumna(eKolumny, "Zostało"); eCzas = kolumna(eKolumny, "Czas");
            f.addView(eKolumny, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            eLinia = Ui.auto(t("", 24, TXT, Ui.J400), 16);
            eLinia.setPadding(24, 22, 24, 22);
            f.addView(eLinia, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            ePasekTlo = Ui.kreska(g, KRESKA);
            FrameLayout.LayoutParams lt = new FrameLayout.LayoutParams(456 - 48, 3, Gravity.BOTTOM); lt.leftMargin = 24; lt.bottomMargin = 10;
            f.addView(ePasekTlo, lt);
            ePasek = Ui.kreska(g, akcent);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(0, 3, Gravity.BOTTOM); lp.leftMargin = 24; lp.bottomMargin = 10;
            f.addView(ePasek, lp);
            f.setOnClickListener(v -> g.otworzNawigacje());
            return f;
        }

        private TextView kolumna(LinearLayout r, String etyk) {
            LinearLayout c = Ui.pion(g, 2);
            c.setPadding(0, 0, 14, 0);   // odstęp między kolumnami, gdy wartości są długie („1 234 km” obok „13 h 47 min”)
            c.addView(t(etyk, 16, SUB, Ui.J400));
            TextView v = Ui.auto(t("", 38, TXT, Ui.J500), 22);   // „1 234 km”, „13 h 47 min” – mniejsze litery zamiast „…”
            c.addView(v, Ui.lp(Ui.MATCH, Ui.WRAP));
            r.addView(c, Ui.lpW(0, Ui.WRAP, 1));
            return v;
        }

        private View budujCzasRog() {
            LinearLayout r = Ui.poziom(g, 18);
            r.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            rTemp = t("", 24, TXT, Ui.J400);
            r.addView(rTemp);
            rZeg = t("", 58, TXT, Ui.J300);
            r.addView(rZeg);
            return r;
        }

        private View budujMuzyke() {
            FrameLayout f = new FrameLayout(g);
            f.setBackground(szklo(SZKLO, 22, KRAWEDZ));
            Ui.zaokraglij(f, 22);
            tloMuz = new ImageView(g);
            tloMuz.setScaleType(ImageView.ScaleType.FIT_XY);
            tloMuz.setAlpha(0.55f);
            f.addView(tloMuz, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            LinearLayout p = Ui.pion(g, 0);
            p.setPadding(18, 18, 18, 16);
            LinearLayout r = Ui.poziom(g, 16);
            r.setGravity(Gravity.CENTER_VERTICAL);
            ivOkl = new ImageView(g);
            ivOkl.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.zaokraglij(ivOkl, 14);
            r.addView(ivOkl, Ui.lp(96, 96));
            LinearLayout tx = Ui.pion(g, 2);
            tvZr = t("", 15, SUB, Ui.J400);
            tvTyt = wiele("", 25, TXT, Ui.J500, 2);
            tvWyk = t("", 18, SUB, Ui.J400);
            tx.addView(tvZr); tx.addView(tvTyt); tx.addView(tvWyk);
            r.addView(tx, Ui.lpW(0, Ui.WRAP, 1));
            p.addView(r);
            szerTyt = 330 - 36 - 96 - 16; maksTyt = 25; minTyt = 18;
            pasek = new Widoki.Pasek(g, GRAJ, jasny ? 0x1F000000 : 0x1FFFFFFF, GRAJ);
            p.addView(pasek, Ui.lpM(Ui.MATCH, 20, 0, 12, 0, 0));
            LinearLayout st = sterowanie(64, 74, 0, GRAJ, GRAJ_IK, 0, true);
            st.setPadding(18, 0, 18, 0);
            p.addView(st, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
            muzTresc = p;
            f.addView(p, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            LinearLayout brak = Ui.pion(g, 6);
            brak.setPadding(22, 22, 22, 22);
            brak.setGravity(Gravity.CENTER_VERTICAL);
            tvBrak = t("", 26, TXT, Ui.J500);
            tvBrakOpis = wiele("", 18, SUB, Ui.J400, 2);
            brak.addView(tvBrak); brak.addView(tvBrakOpis);
            muzBrak = brak;
            f.addView(brak, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            f.setOnClickListener(v -> g.pokaz("muzyka"));
            return f;
        }

        private View budujDokad() {
            LinearLayout p = panel(14, 14, 14, 14);
            LinearLayout pole = Ui.poziom(g, 12);
            pole.setGravity(Gravity.CENTER_VERTICAL);
            pole.setPadding(16, 0, 16, 0);
            pole.setBackground(szklo(POLE, 16, 0));
            pole.addView(Ui.ikona(g, R.drawable.ic_nav, SUB, 22));
            pole.addView(t("Dokąd jedziemy?", 20, SUB, Ui.J400));
            pole.setOnClickListener(v -> dokad());
            nacisk(pole);
            p.addView(pole, Ui.lp(Ui.MATCH, 58));
            szybkie = Ui.poziom(g, 10);
            p.addView(szybkie, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
            return p;
        }

        private void pokazSzybkie() {
            szybkie.removeAllViews();
            List<String[]> l = szybkieCele(2);
            szybkie.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
            for (String[] c : l) {
                LinearLayout b = Ui.pion(g, 2);
                b.setPadding(14, 12, 14, 12);
                b.setBackground(szklo(jasny ? 0x09000000 : 0x0AFFFFFF, 14, 0));
                LinearLayout r = Ui.poziom(g, 8);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setGravity(Gravity.TOP);
                r.addView(Ui.ikona(g, "work".equals(c[4]) ? R.drawable.ic_car : R.drawable.ic_pin, akcent, 20), Ui.lpM(20, 20, 0, 2, 0, 0));
                TextView n = wiele("", 18, TXT, Ui.J500, 2);
                Ui.dopasuj(n, c[0], (330 - 28 - 10) / 2 - 28 - 28, 18, 14, 2);
                r.addView(n, Ui.lpW(0, Ui.WRAP, 1));
                b.addView(r);
                b.addView(t("work".equals(c[4]) ? "Praca" : "recent".equals(c[4]) ? "ostatni cel" : "zapisany", 15, SUB, Ui.J400));
                b.setOnClickListener(v -> jedzDo(c));
                nacisk(b);
                szybkie.addView(b, Ui.lpW(0, Ui.WRAP, 1));
            }
        }

        private void budujDok() {
            LinearLayout d = Ui.poziom(g, 6);
            d.setGravity(Gravity.CENTER_VERTICAL);
            d.setPadding(8, 8, 8, 8);
            d.setBackground(szklo(SZKLO, 48, KRAWEDZ));
            LinearLayout dom = Ui.poziom(g, 12);
            dom.setGravity(Gravity.CENTER);
            dom.setPadding(26, 0, 26, 0);
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { jasniej(akcent), akcent });
            gd.setCornerRadius(36);
            dom.setBackground(gd);
            dom.addView(Ui.ikona(g, R.drawable.ic_home, NA_AKCENCIE, 28));
            dom.addView(t("Do domu", 20, NA_AKCENCIE, Ui.J500));
            dom.setOnClickListener(v -> g.akcjaDoku(0));
            nacisk(dom);
            d.addView(dom, Ui.lp(Ui.WRAP, 72));
            d.addView(Ui.kreska(g, jasny ? 0x1F000000 : 0x1FFFFFFF), Ui.lpM(1, 36, 4, 0, 4, 0));
            for (int i = 1; i < 6; i++) {
                FrameLayout b = new FrameLayout(g);
                b.addView(Ui.ikona(g, DOK_IK[i], TXT, 30), new FrameLayout.LayoutParams(30, 30, Gravity.CENTER));
                final int nr = i;
                b.setOnClickListener(v -> g.akcjaDoku(nr));
                b.setBackground(owal(0x00000000, 0, 0));
                nacisk(b);
                d.addView(b, Ui.lp(72, 72));
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.WRAP, 88);
            lp.gravity = Gravity.BOTTOM | Gravity.END; lp.rightMargin = 28; lp.bottomMargin = 22;
            e.addView(d, lp);
        }

        /**
         * Lewa kolumna bez prowadzenia (zegar z pogodą + Kalendarz) kończy się nad prędkością. Przy długim wpisie
         * i ostrzeżeniu pogodowym po kolei: bez drugiej linii pogody, mniejszy zegar, bez opisu wpisu.
         */
        private void zmiescLewa() {
            int max = H - 26 - 76 - 16 - 24;
            tvZeg.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 112);
            tvPog2.setVisibility(tvPog2.getText().length() == 0 ? View.GONE : View.VISIBLE);
            kOpis.setVisibility(kOpis.getText().length() == 0 ? View.GONE : View.VISIBLE);
            if (Ui.miesci(lewa, 456, max)) return;
            tvPog2.setVisibility(View.GONE);
            if (Ui.miesci(lewa, 456, max)) return;
            tvZeg.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 88);
            if (Ui.miesci(lewa, 456, max)) return;
            kOpis.setVisibility(View.GONE);
        }

        @Override void odswiez(int co) {
            Man x = man();
            if ((co & (NAWI | ZEGAR)) != 0) {
                pulpit.setVisibility(x.on ? View.GONE : View.VISIBLE);
                kal.setVisibility(x.on ? View.GONE : View.VISIBLE);
                manewr.setVisibility(x.on ? View.VISIBLE : View.GONE);
                eta.setVisibility(x.on ? View.VISIBLE : View.GONE);
                czasRog.setVisibility(x.on ? View.VISIBLE : View.GONE);
                dokadP.setVisibility(x.on ? View.GONE : View.VISIBLE);
            }
            if ((co & ZEGAR) != 0) { tvZeg.setText(godzina()); tvData.setText(data()); rZeg.setText(godzina()); }
            if ((co & POGODA) != 0) {
                ikonaPogody(ivPog);
                tvTemp.setText(temp()); tvOdcz.setText(odczuwalna());
                Dane.Pogoda p = g.pogoda;
                tvPog2.setText(p == null ? "" : polacz(p.linia2, p.linia3));
                int ko = kolorOstrzezenia();
                tvOstrz.setVisibility(ko == 0 ? View.GONE : View.VISIBLE);
                if (p != null) { tvOstrz.setText(zdanie(p.status)); tvOstrz.setTextColor(ko); }
                rTemp.setText(temp());
            }
            if ((co & (KAL | ZEGAR)) != 0) {
                Object[] k = kalendarz();
                kKiedy.setText((String) k[0]); Ui.dopasuj(kTyt, (String) k[1], 456 - 52, 30, 22, 2); kOpis.setText((String) k[2]);
                kOpis.setVisibility(((String) k[2]).isEmpty() ? View.GONE : View.VISIBLE);
                wpis = (Dane.Wpis) k[3];
                kJedz.setVisibility(wpis != null && !wpis.miejsce.isEmpty() ? View.VISIBLE : View.GONE);
            }
            if ((co & (NAWI | ZEGAR | POGODA | KAL)) != 0 && !x.on) zmiescLewa();
            if ((co & MUZ) != 0) {
                Glowna.Muz s = pokazMuzyke();
                String kl = s.jest ? s.klucz + (s.zastepcza ? "" : "#" + (s.okladka == null ? 0 : s.okladka.getGenerationId())) : "-";
                if (!kl.equals(barwyKlucz)) {
                    barwyKlucz = kl;
                    int[] b = s.jest && !s.zastepcza ? barwy(s.okladka) : null;
                    int[] k = b != null ? b : barwyZastepcze(!jasny);
                    zmienObraz(tloMuz, plamy(jasny ? pastel(k) : k, 33, 24, jasny ? 0xFFF7F8FA : 0xFF0B0E14));
                }
            }
            if ((co & POSTEP) != 0) pokazPostep(null);
            if ((co & NAWI) != 0) {
                if (x.on) {
                    ivMan.setImageBitmap(strzalka(x, 120, NA_AKCENCIE));
                    if (!x.wlasna && x.ik != null) ivMan.clearColorFilter();
                    String[] l = liczba(x.dyst);
                    Ui.dopasuj(mDyst, l[0], 456 - 50 - 92 - 18 - 70, 64, 30, 1);
                    mJedn.setText(l[1]);
                    Ui.dopasuj(mTekst, x.tekst, 456 - 50, 26, 19, 2);
                    mZnak.setText(x.znak); mZnak.setVisibility(x.znak.isEmpty() ? View.GONE : View.VISIBLE);
                    mPasy.ustaw(x.pasy, x.pasyMij);
                    boolean kol = x.wlasna && !(x.eta.isEmpty() && x.zostalo.isEmpty());
                    eKolumny.setVisibility(kol ? View.VISIBLE : View.GONE);
                    eLinia.setVisibility(kol ? View.GONE : View.VISIBLE);
                    eDoj.setText(x.eta.isEmpty() ? "–" : x.eta); eZost.setText(x.zostalo.isEmpty() ? "–" : x.zostalo); eCzas.setText(x.czas.isEmpty() ? "–" : x.czas);
                    eLinia.setText(x.linia.isEmpty() ? "Prowadzi " + (x.wlasna ? "moja nawigacja" : "nawigacja") : x.linia);
                    boolean pas = kol && x.postep >= 0;
                    ePasek.setVisibility(pas ? View.VISIBLE : View.GONE); ePasekTlo.setVisibility(pas ? View.VISIBLE : View.GONE);
                    if (pas) { FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) ePasek.getLayoutParams(); lp.width = Math.round((456 - 48) * x.postep); ePasek.setLayoutParams(lp); }
                } else pokazSzybkie();
                mapa.invalidate();
            }
            if ((co & (POZ | NAWI)) != 0) {
                if (g.maFix && !Double.isNaN(g.lat)) { mapa.pozycja(g.lat, g.lon, g.kurs); gps.setVisibility(View.GONE); }
                int v = kmh();
                predk.setVisibility(v < 0 ? View.GONE : View.VISIBLE);
                vPred.setText(String.valueOf(v));
                znak.setText(x.lim); znak.setVisibility(x.lim.isEmpty() ? View.GONE : View.VISIBLE);
                predk.setPadding(x.lim.isEmpty() ? 22 : 12, 10, 22, 10);
            }
        }
    }

    // ================================================================== C. NASTRÓJ (barwy z okładki)
    static final class Nastroj extends StartNowy {
        final int TXT, SUB, DIM, CIEMNY, PIG, PIG_RAMKA, DOK_TLO, DOK_RAMKA;
        private ImageView tloObraz;
        private TextView tvZeg, tvData, tvPog;
        private ImageView ivPog;
        private MapaView mapa;
        private TextView gps;
        private LinearLayout gora, dol, szukajP, manP, etaP, kalP, szybkie;
        private ImageView ivMan;
        private TextView mDyst, mJedn, mTekst, eDoj, eZost, eCzas, eLinia, kKiedy, kTyt, kOpis, kJedz;
        private LinearLayout eKol, pasyP;
        private Widoki.Pasy mPasy;
        private Dane.Wpis wpis;
        private String barwyKlucz = "";
        Nastroj(Glowna g) {
            super(g);
            // TXT = litery i jasne przyciski, CIEMNY = to, co leży na przyciskach w kolorze TXT
            TXT = jasny ? 0xFF15121E : 0xFFFFFFFF; SUB = jasny ? 0xA815121E : 0xA8FFFFFF; DIM = jasny ? 0x7015121E : 0x6BFFFFFF;
            CIEMNY = jasny ? 0xFFFFFFFF : 0xFF1A1430;
            PIG = jasny ? 0xD9FFFFFF : 0x2E1A1F2E; PIG_RAMKA = jasny ? 0x1A000000 : 0x33FFFFFF;
            DOK_TLO = jasny ? 0x99FFFFFF : 0x1AFFFFFF; DOK_RAMKA = jasny ? 0x1A000000 : 0x24FFFFFF;
        }

        @Override int tlo() { return jasny ? 0xFFEEF0F5 : 0xFF0D0B1A; }

        @Override void buduj() {
            tloObraz = new ImageView(g);
            tloObraz.setScaleType(ImageView.ScaleType.FIT_XY);
            Ui.w(e, tloObraz, 0, 0, W, H);
            View ciem = jasny ? gradient(g, GradientDrawable.Orientation.TOP_BOTTOM, 0x33FFFFFF, 0x8CF4F5F8) : gradient(g, GradientDrawable.Orientation.TOP_BOTTOM, 0x5905040C, 0xA605040C);
            Ui.w(e, ciem, 0, 0, W, H);

            tvZeg = t("", 168, TXT, Ui.ZEGAR);
            tvZeg.setFontFeatureSettings("lnum");
            tvZeg.setLetterSpacing(-0.01f);
            Ui.w(e, tvZeg, 42, 18, 600, 176);
            g.status.przy(tvZeg, false, false);
            LinearLayout dz = Ui.poziom(g, 22);
            dz.setGravity(Gravity.CENTER_VERTICAL);
            tvData = t("", 22, SUB, Ui.J400);
            dz.addView(tvData);
            LinearLayout pg = Ui.poziom(g, 8);
            pg.setGravity(Gravity.CENTER_VERTICAL);
            ivPog = new ImageView(g);
            pg.addView(ivPog, Ui.lp(28, 24));
            tvPog = t("", 22, SUB, Ui.J400);
            pg.addView(tvPog);
            dz.addView(pg);
            g.doPogody(pg);
            Ui.w(e, dz, 50, 200, 600, 30);

            // co gra
            LinearLayout muz = Ui.poziom(g, 24);
            muz.setGravity(Gravity.CENTER_VERTICAL);
            ivOkl = new ImageView(g);
            ivOkl.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.zaokraglij(ivOkl, 18);
            ivOkl.setElevation(14);
            muz.addView(ivOkl, Ui.lp(148, 148));
            LinearLayout tx = Ui.pion(g, 4);
            tvTyt = wiele("", 46, TXT, Ui.J500, 2);
            tvWyk = t("", 24, SUB, Ui.J400);
            tvZr = t("", 17, DIM, Ui.J400);
            tx.addView(tvTyt); tx.addView(tvWyk); tx.addView(tvZr, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 6, 0, 0));
            muz.addView(tx, Ui.lpW(0, Ui.WRAP, 1));
            szerTyt = 600 - 148 - 24; maksTyt = 46; minTyt = 30;
            muz.setOnClickListener(v -> g.pokaz("muzyka"));
            FrameLayout obszar = Ui.w(e, new FrameLayout(g), 44, 270, 600, 330);
            obszar.addView(muz, new FrameLayout.LayoutParams(Ui.MATCH, 160));
            LinearLayout st = Ui.poziom(g, 26);
            st.setGravity(Gravity.CENTER_VERTICAL);
            st.addView(sterowanie(64, 76, 18, TXT, CIEMNY, 0));
            LinearLayout prz = Ui.pion(g, 6);
            pasek = new Widoki.Pasek(g, TXT, jasny ? 0x24000000 : 0x2EFFFFFF, TXT);
            prz.addView(pasek, Ui.lp(300, 20));
            LinearLayout cz = Ui.poziom(g, 0);
            tvT1 = t("", 16, DIM, Ui.J400); tvT2 = t("", 16, DIM, Ui.J400);
            cz.addView(tvT1, Ui.lpW(0, Ui.WRAP, 1)); cz.addView(tvT2);
            prz.addView(cz, Ui.lp(300, Ui.WRAP));
            st.addView(prz);
            FrameLayout.LayoutParams ls = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP); ls.topMargin = 222;
            obszar.addView(st, ls);
            muzTresc = new View(g);   // treść to dwa wiersze (opis i sterowanie) – przełącza je pokazMuzyke() niżej
            LinearLayout brak = Ui.pion(g, 8);
            tvBrak = t("", 46, TXT, Ui.J500);
            tvBrakOpis = wiele("", 22, SUB, Ui.J400, 2);
            brak.addView(tvBrak); brak.addView(tvBrakOpis);
            muzBrak = brak;
            obszar.addView(brak, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            this.muzWiersze = new View[] { muz, st };

            // karta mapy
            FrameLayout karta = Ui.w(e, new FrameLayout(g), W - 36 - 560, 36, 560, 566);
            karta.setBackground(szklo(jasny ? 0xFFEEF0F2 : 0xFF0C111E, 34, jasny ? 0x1F000000 : 0x24FFFFFF));
            Ui.zaokraglij(karta, 34);
            mapa = new MapaView(g, jasny ? MapaOffline.JASNA : MapaOffline.GRANAT, akcent, true);
            mapa.auto(0.5f, 0.62f);
            mapa.setOnClickListener(v -> g.otworzNawigacje());
            karta.addView(mapa, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            int mg = jasny ? 0xFFFFFF : 0x000000;
            karta.addView(gradient(g, GradientDrawable.Orientation.TOP_BOTTOM, 0x73000000 | mg, mg), new FrameLayout.LayoutParams(Ui.MATCH, 170));
            FrameLayout.LayoutParams ld = new FrameLayout.LayoutParams(Ui.MATCH, 170, Gravity.BOTTOM);
            karta.addView(gradient(g, GradientDrawable.Orientation.BOTTOM_TOP, 0x8C000000 | mg, mg), ld);
            for (int i = 1; i < karta.getChildCount(); i++) karta.getChildAt(i).setClickable(false);
            gps = t("Szukam sygnału GPS…", 18, SUB, Ui.J400);
            gps.setGravity(Gravity.CENTER);
            karta.addView(gps, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));

            gora = Ui.pion(g, 0);
            FrameLayout.LayoutParams lg = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP); lg.setMargins(18, 18, 18, 0);
            karta.addView(gora, lg);
            szukajP = pigulka(22, 0, 22, 0);
            szukajP.setGravity(Gravity.CENTER_VERTICAL);
            szukajP.addView(Ui.ikona(g, R.drawable.ic_nav, TXT, 26));
            szukajP.addView(t("Dokąd jedziemy?", 22, jasny ? 0xCC15121E : 0xCCFFFFFF, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 14, 0, 0, 0));
            szukajP.setOnClickListener(v -> dokad());
            nacisk(szukajP);
            gora.addView(szukajP, Ui.lp(Ui.MATCH, 70));
            manP = pigulka(16, 14, 22, 14);
            manP.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout kaf = new FrameLayout(g);
            kaf.setBackground(szklo(TXT, 16, 0));
            ivMan = new ImageView(g);
            kaf.addView(ivMan, new FrameLayout.LayoutParams(40, 40, Gravity.CENTER));
            manP.addView(kaf, Ui.lp(60, 60));
            mDyst = t("", 44, TXT, Ui.J500);
            manP.addView(mDyst, Ui.lpM(Ui.WRAP, Ui.WRAP, 14, 0, 0, 0));
            mJedn = t("", 22, SUB, Ui.J400);
            manP.addView(mJedn, Ui.lpM(Ui.WRAP, Ui.WRAP, 4, 12, 0, 0));
            mTekst = wiele("", 20, TXT, Ui.J400, 2);
            manP.addView(mTekst, Ui.lpM(0, Ui.WRAP, 16, 0, 0, 0));
            ((LinearLayout.LayoutParams) mTekst.getLayoutParams()).weight = 1;
            manP.setOnClickListener(v -> g.otworzNawigacje());
            gora.addView(manP, Ui.lp(Ui.MATCH, Ui.WRAP));
            pasyP = pigulka(18, 10, 18, 10);
            pasyP.setGravity(Gravity.CENTER);
            mPasy = new Widoki.Pasy(g, 50, 56, TXT, (TXT & 0xFFFFFF) | 0x4D000000, (TXT & 0xFFFFFF) | 0x33000000, (TXT & 0xFFFFFF) | 0x1A000000, Ui.J400);
            pasyP.addView(mPasy);
            pasyP.setOnClickListener(v -> g.otworzNawigacje());
            gora.addView(pasyP, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 10, 0, 0));
            ((LinearLayout.LayoutParams) pasyP.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;

            dol = Ui.pion(g, 0);
            FrameLayout.LayoutParams lb = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM); lb.setMargins(18, 0, 18, 18);
            karta.addView(dol, lb);
            etaP = pigulka(22, 12, 22, 12);
            eKol = Ui.poziom(g, 0);
            eDoj = wartosc(eKol, "przyjazd"); eZost = wartosc(eKol, ""); eCzas = wartosc(eKol, "");
            etaP.addView(eKol, Ui.lp(Ui.MATCH, Ui.WRAP));
            eLinia = Ui.auto(t("", 20, TXT, Ui.J400), 15);
            etaP.addView(eLinia, Ui.lp(Ui.MATCH, Ui.WRAP));
            etaP.setOnClickListener(v -> g.otworzNawigacje());
            dol.addView(etaP, Ui.lp(Ui.MATCH, Ui.WRAP));
            kalP = pigulka(22, 16, 16, 16);
            kalP.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout kt = Ui.pion(g, 2);
            kKiedy = t("", 16, SUB, Ui.J400);
            kTyt = t("", 26, TXT, Ui.J500);
            kOpis = t("", 16, SUB, Ui.J400);
            kt.addView(kKiedy); kt.addView(kTyt); kt.addView(kOpis);
            kalP.addView(kt, Ui.lpW(0, Ui.WRAP, 1));
            kJedz = t("Prowadź", 20, CIEMNY, Ui.J500);
            kJedz.setGravity(Gravity.CENTER);
            kJedz.setPadding(24, 0, 24, 0);
            kJedz.setBackground(szklo(TXT, 30, 0));
            kJedz.setOnClickListener(v -> prowadzDo(wpis));
            nacisk(kJedz);
            kalP.addView(kJedz, Ui.lp(Ui.WRAP, 60));
            kalP.setOnClickListener(v -> kalendarzKarta());
            dol.addView(kalP, Ui.lp(Ui.MATCH, Ui.WRAP));
            szybkie = Ui.poziom(g, 10);
            dol.addView(szybkie, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));

            // dok
            LinearLayout d = Ui.poziom(g, 8);
            for (int i = 0; i < 6; i++) {
                LinearLayout b = Ui.poziom(g, 12);
                b.setGravity(Gravity.CENTER);
                boolean dom = i == 0;
                b.setBackground(szklo(dom ? TXT : DOK_TLO, 33, dom ? 0 : DOK_RAMKA));
                b.addView(Ui.ikona(g, DOK_IK[i], dom ? CIEMNY : TXT, 26));
                b.addView(t(DOK[i], 20, dom ? CIEMNY : TXT, dom ? Ui.J500 : Ui.J400));
                final int nr = i;
                b.setOnClickListener(v -> g.akcjaDoku(nr));
                nacisk(b);
                d.addView(b, Ui.lpW(0, 66, 1));
            }
            Ui.w(e, d, 44, H - 26 - 66, W - 44 - 36, 66);
            odswiez(WSZYSTKO);
        }

        private View[] muzWiersze;

        private LinearLayout pigulka(int l, int tp, int r, int b) {
            LinearLayout p = Ui.poziom(g, 0);
            p.setPadding(l, tp, r, b);
            p.setBackground(szklo(PIG, 22, PIG_RAMKA));
            return p;
        }

        private TextView wartosc(LinearLayout r, String opis) {
            LinearLayout c = Ui.poziom(g, 6);
            c.setGravity(Gravity.BOTTOM);
            TextView v = t("", 26, TXT, Ui.J500);
            c.addView(v);
            TextView o = t(opis, 17, SUB, Ui.J400);
            o.setTag("opis");
            c.addView(o, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 0, 0, 3));
            r.addView(c, Ui.lpW(0, Ui.WRAP, 1));
            return v;
        }

        private void jednostka(TextView wart, String co) {
            LinearLayout c = (LinearLayout) wart.getParent();
            ((TextView) c.getChildAt(1)).setText(co);
        }

        @Override Glowna.Muz pokazMuzyke() {
            Glowna.Muz s = super.pokazMuzyke();
            for (View v : muzWiersze) v.setVisibility(s.jest ? View.VISIBLE : View.INVISIBLE);
            return s;
        }

        @Override void odswiez(int co) {
            Man x = man();
            if ((co & ZEGAR) != 0) { tvZeg.setText(godzina()); tvData.setText(data()); }
            if ((co & POGODA) != 0) {
                ivPog.setImageResource(ikonaPogody());
                ivPog.setColorFilter(SUB);   // tu ikona w kolorze liter (oba motywy)
                Dane.Pogoda p = g.pogoda;
                int ko = kolorOstrzezenia();
                tvPog.setText(p == null ? "pobieram pogodę…" : temp() + ", " + (ko != 0 ? zdanie(p.status).toLowerCase(PL) : odczuwalna()));
                tvPog.setTextColor(ko != 0 ? ko : SUB);
            }
            if ((co & MUZ) != 0) {
                Glowna.Muz s = pokazMuzyke();
                String kl = s.jest ? s.klucz + (s.zastepcza ? "" : "#" + (s.okladka == null ? 0 : s.okladka.getGenerationId())) : "-";
                if (!kl.equals(barwyKlucz)) {
                    barwyKlucz = kl;
                    int[] b = s.jest && !s.zastepcza ? barwy(s.okladka) : null;
                    int[] k = b != null ? b : barwyZastepcze(!jasny);
                    zmienObraz(tloObraz, plamy(jasny ? pastel(k) : k, 64, 36, jasny ? 0xFFEEF0F5 : 0xFF0D0B1A));
                }
            }
            if ((co & POSTEP) != 0) pokazPostep(null);
            if ((co & (NAWI | KAL | ZEGAR)) != 0) {
                szukajP.setVisibility(x.on ? View.GONE : View.VISIBLE);
                manP.setVisibility(x.on ? View.VISIBLE : View.GONE);
                if (!x.on) pasyP.setVisibility(View.GONE);
                etaP.setVisibility(x.on ? View.VISIBLE : View.GONE);
                Object[] k = kalendarz();
                wpis = (Dane.Wpis) k[3];
                boolean kalWidac = !x.on && !(wpis == null && !g.adresKalendarza().isEmpty() && !szybkieCele(2).isEmpty());
                kalP.setVisibility(kalWidac ? View.VISIBLE : View.GONE);
                kKiedy.setText((String) k[0]); kTyt.setText((String) k[1]); kOpis.setText((String) k[2]);
                kOpis.setVisibility(((String) k[2]).isEmpty() ? View.GONE : View.VISIBLE);
                kJedz.setVisibility(wpis != null && !wpis.miejsce.isEmpty() ? View.VISIBLE : View.GONE);
                szybkie.removeAllViews();
                if (!x.on && !kalWidac) for (String[] c : szybkieCele(2)) {
                    LinearLayout b = pigulka(18, 12, 18, 12);
                    b.setGravity(Gravity.CENTER_VERTICAL);
                    b.addView(Ui.ikona(g, R.drawable.ic_pin, TXT, 20));
                    b.addView(t(c[0], 19, TXT, Ui.J500), Ui.lpM(0, Ui.WRAP, 10, 0, 0, 0));
                    ((LinearLayout.LayoutParams) b.getChildAt(1).getLayoutParams()).weight = 1;
                    b.setOnClickListener(v -> jedzDo(c));
                    nacisk(b);
                    szybkie.addView(b, Ui.lpW(0, Ui.WRAP, 1));
                }
                if (x.on) {
                    ivMan.setImageBitmap(strzalka(x, 80, CIEMNY));
                    String[] l = liczba(x.dyst);
                    mDyst.setText(l[0]); mJedn.setText(l[1]);
                    Ui.dopasuj(mTekst, x.tekst, 230, 20, 16, 2);
                    pasyP.setVisibility(mPasy.ustaw(x.pasy, x.pasyMij) ? View.VISIBLE : View.GONE);
                    boolean kol = x.wlasna && !(x.eta.isEmpty() && x.zostalo.isEmpty());
                    eKol.setVisibility(kol ? View.VISIBLE : View.GONE);
                    eLinia.setVisibility(kol ? View.GONE : View.VISIBLE);
                    eDoj.setText(x.eta.isEmpty() ? "–" : x.eta);
                    String[] z = liczba(x.zostalo); eZost.setText(z[0]); jednostka(eZost, z[1]);
                    eCzas.setText(x.czas.isEmpty() ? "–" : x.czas); jednostka(eCzas, "");
                    eLinia.setText(x.linia.isEmpty() ? "Prowadzi nawigacja" : x.linia);
                }
                mapa.invalidate();
            }
            if ((co & (POZ | NAWI)) != 0 && g.maFix && !Double.isNaN(g.lat)) { mapa.pozycja(g.lat, g.lon, g.kurs); gps.setVisibility(View.GONE); }
        }
    }
}
