package pl.lewym90.x5;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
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

/**
 * „Szybkie ustawienia” (od 1.18) pod ikonką przy zegarze, na każdym ekranie: jasność X5 (osobno na dzień i na noc),
 * wygląd jasny / ciemny / automatyczny, wygaszenie ekranu, Bluetooth i dwa skróty. Wi-Fi radio nie pozwala przełączać
 * aplikacjom – kafelek pokazuje stan i otwiera jego ustawienia. Od 1.25 osobne głośności: muzyka, nawigacja, rozmowy.
 */
final class SzybkieUstawienia {
    private final Glowna g;
    private FrameLayout warstwa, czern;
    private TextView btOpis; private LinearLayout btKafel;
    private Suwak muzyka;

    SzybkieUstawienia(Glowna g) { this.g = g; }

    // ================================================================== jasność okna X5
    private static String klucz(Glowna g) { return g.nocTeraz() ? "jasnosc_noc" : "jasnosc_dzien"; }

    /** Zapisana jasność 0,05–1; −1 = nieustawiona (rządzi radio). */
    static float zapisana(Glowna g) { return Motyw.prefs(g).getFloat(klucz(g), -1f); }

    static float teraz(Glowna g) {
        float z = zapisana(g);
        if (z > 0) return z;
        try { return Math.max(0.05f, Math.min(1f, Settings.System.getInt(g.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f)); } catch (Throwable t) { return 0.7f; }
    }

    static void okno(Glowna g, float j) {
        WindowManager.LayoutParams a = g.getWindow().getAttributes();
        if (a.screenBrightness == j) return;
        a.screenBrightness = j;
        g.getWindow().setAttributes(a);
    }

    /** Przy każdej budowie ekranu: jasność właściwa dla dnia albo nocy. */
    static void zastosuj(Glowna g) { if (g.szybkie == null || g.szybkie.czern == null) okno(g, zapisana(g)); }

    // ================================================================== wygaszenie
    boolean wygaszony() { return czern != null; }

    void wygas() {
        if (czern != null) return;
        zamknij();
        czern = new FrameLayout(g);
        czern.setBackgroundColor(0xFF000000);
        czern.setTranslationZ(2000);
        czern.setClickable(true);
        czern.setContentDescription("Ekran wygaszony – dotknij, żeby wrócić");
        czern.setOnTouchListener((v, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_UP) obudz(); return true; });
        g.root.addView(czern, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        okno(g, 0f);
    }

    void obudz() {
        if (czern == null) return;
        g.root.removeView(czern);
        czern = null;
        okno(g, zapisana(g));
    }

    // ================================================================== panel
    boolean otwarty() { return warstwa != null; }

    void zamknij() {
        g.szybkieOtwarte = false;
        if (warstwa != null && warstwa.getParent() instanceof FrameLayout) ((FrameLayout) warstwa.getParent()).removeView(warstwa);
        warstwa = null; muzyka = null;
    }

    /** Pokrętło albo kierownica przy otwartym panelu. */
    void glosnosc(int v, int max) { if (otwarty() && muzyka != null) muzyka.ustaw(v / (float) Math.max(1, max)); }

    void pokaz() {
        zamknij();
        g.szybkieOtwarte = true;
        Motyw m = g.m;
        warstwa = new FrameLayout(g);
        warstwa.setTranslationZ(450);
        View zas = new View(g);
        zas.setBackgroundColor(m.ciemny ? 0xA6000000 : 0x8C2A2D33);
        zas.setOnClickListener(v -> zamknij());
        warstwa.addView(zas, new FrameLayout.LayoutParams(Styl.W, Styl.H));
        FrameLayout k = Ui.w(warstwa, new FrameLayout(g), 60, 92, 1160, 536);
        Drawable tlo = Ui.karta(m);
        if (!m.styl.equals(StartNowy.CERAMIKA)) tlo = new LayerDrawable(new Drawable[] { Ui.pelne(0xFF000000 | m.bg, OtwarteAplikacje.promien(m.styl), 0, 0), tlo });
        k.setBackground(tlo);
        k.setClickable(true);

        // lewa strona: głośności (od 1.25)
        final int mx = Math.max(1, PasekGlosnosci.max), mr = Math.max(1, Rozmowa.maksGlos(g));
        muzyka = suwak(k, 32, 22, 536, "Muzyka", R.drawable.ic_music, Math.max(0, PasekGlosnosci.glosnosc) / (float) mx, 0, mx, v -> String.valueOf(Math.round(v * mx)), (v, koniec) -> Glosnosci.muzyka(g, Math.round(v * mx)));
        if (PasekGlosnosci.glosnosc < 0 || !PasekGlosnosci.widzi()) Glosnosci.czytaj(g, () -> { if (otwarty() && muzyka != null) muzyka.ustaw(PasekGlosnosci.glosnosc / (float) Math.max(1, PasekGlosnosci.max)); });
        suwak(k, 32, 146, 536, "Nawigacja", R.drawable.ic_nav, Glosnosci.nawigacja(g), .1f, 20, v -> Math.round(v * 100) + "%", (v, koniec) -> { Glosnosci.nawigacja(g, v); if (koniec) g.nawi.powiedz("Tak głośno mówi nawigacja"); });
        suwak(k, 32, 270, 536, "Rozmowy", R.drawable.ic_phone, Rozmowa.czytajGlos(g) / (float) mr, 1f / mr, mr, v -> String.valueOf(Math.round(v * mr)), (v, koniec) -> Rozmowa.ustawGlos(g, Math.round(v * mr)));

        suwak(k, 596, 22, 532, "Jasność ekranu", R.drawable.ic_slonce, teraz(g), .05f, 100, v -> Math.round(v * 100) + "%", (v, koniec) -> { okno(g, v); if (koniec) Motyw.prefs(g).edit().putFloat(klucz(g), v).apply(); });
        Ui.w(k, Ui.tekst(g, "Wygląd", 24, m.txt, Ui.J500), 596, 146, 400, 34);
        String[][] w = { { "jasny", "Jasny" }, { "ciemny", "Ciemny" }, { "auto", "Auto" } };
        for (int i = 0; i < 3; i++) {
            String[] x = w[i];
            boolean on = m.tryb.equals(x[0]);
            LinearLayout b = Ui.poziom(g, 12);
            b.setGravity(Gravity.CENTER);
            b.setBackground(on ? Ui.kafelAkcent(m) : Ui.kafel(m));
            int kol = on ? m.naAkc : m.txt;
            if (i < 2) b.addView(Ui.ikona(g, i == 0 ? R.drawable.ic_slonce : R.drawable.ic_ksiezyc, kol, 28), Ui.lp(28, 28));
            b.addView(Ui.tekst(g, x[1], 22, kol, on ? Ui.J500 : Ui.J400));
            b.setOnClickListener(v -> { if (!g.m.tryb.equals(x[0])) { Motyw.prefs(g).edit().putString("tryb", x[0]).apply(); g.zbuduj(); } });
            StartNowy.nacisk(b);
            Ui.w(k, b, 596 + i * 181, 186, 170, 70);
        }

        kafel(k, 596, 286, 261, R.drawable.ic_ekran, "Wygaś ekran", "dotknij, by wrócić", false, this::wygas);
        btKafel = kafel(k, 867, 286, 261, R.drawable.ic_bt, "Bluetooth", bt(), wlaczony(), this::przelaczBt);
        LinearLayout bo = (LinearLayout) btKafel.getChildAt(1);
        btOpis = (TextView) bo.getChildAt(1);
        int n = StatusIkony.internet(g);
        kafel(k, 32, 410, 536, R.drawable.ic_wifi, "Wi-Fi", n == 2 ? "internet działa" : n == 1 ? "bez internetu" : "niepołączone", false, () -> {
            zamknij();
            try { g.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); g.zewnetrzna = true; } catch (Throwable t) { g.toast("Nie udało się otworzyć"); }
        });
        kafel(k, 596, 410, 532, R.drawable.ic_sliders, "Ustawienia", "wszystkie", false, () -> { zamknij(); g.pokaz("ustawienia"); });
        Ui.w(g.ekran, warstwa, 0, 0, Styl.W, Styl.H);
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(warstwa);
    }

    private interface Tekst { String z(float v); }
    interface Napis { void z(float v); }

    private Suwak suwak(FrameLayout k, int x, int y, int sz, String nazwa, int ik, float v, float min, int krokow, Tekst n, Zmiana z) {
        Motyw m = g.m;
        Ui.w(k, Ui.tekst(g, nazwa, 24, m.txt, Ui.J500), x, y, sz - 130, 34);
        TextView pr = Ui.tekst(g, n.z(v), 24, m.akcent, Ui.J500); pr.setGravity(Gravity.END); pr.setFontFeatureSettings("tnum,lnum");
        Ui.w(k, pr, x + sz - 130, y, 130, 34);
        Suwak s = new Suwak(g, v, ik, nazwa, min, krokow, (q, koniec) -> { pr.setText(n.z(q)); z.zmiana(q, koniec); });
        s.napis = q -> pr.setText(n.z(q));
        Ui.w(k, s, x, y + 40, sz, 70);
        return s;
    }

    private LinearLayout kafel(FrameLayout k, int x, int y, int sz, int ik, String n, String o, boolean on, Runnable co) {
        Motyw m = g.m;
        LinearLayout t = Ui.poziom(g, 16);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(18, 0, 10, 0);
        t.setBackground(on ? Ui.kafelAkcent(m) : Ui.kafel(m));
        t.addView(Ui.ikona(g, ik, on ? m.naAkc : m.akcent, 34), Ui.lp(34, 34));
        LinearLayout p = Ui.pion(g, 2);
        p.addView(Ui.auto(Ui.tekst(g, n, 22, on ? m.naAkc : m.txt, Ui.J500), 15), Ui.lp(Ui.MATCH, Ui.WRAP));
        p.addView(Ui.auto(Ui.tekst(g, o, 18, on ? (m.naAkc & 0xFFFFFF) | 0xE0000000 : m.sub, Ui.J400), 13), Ui.lp(Ui.MATCH, Ui.WRAP));
        t.addView(p, Ui.lpW(0, Ui.WRAP, 1));
        t.setOnClickListener(v -> co.run());
        StartNowy.nacisk(t);
        Ui.w(k, t, x, y, sz, 94);
        return t;
    }

    /** Głosem: „jaśniej”, „ciemniej”. */
    static void zmienJasnosc(Glowna g, float o) { float v = Math.max(.05f, Math.min(1f, teraz(g) + o)); Motyw.prefs(g).edit().putFloat(klucz(g), v).apply(); okno(g, v); }

    // ================================================================== Bluetooth
    private static BluetoothAdapter adapter() { try { return BluetoothAdapter.getDefaultAdapter(); } catch (Throwable t) { return null; } }
    private static boolean wlaczony() { try { BluetoothAdapter a = adapter(); return a != null && a.isEnabled(); } catch (Throwable t) { return false; } }

    private static String bt() {
        BluetoothAdapter a = adapter();
        if (a == null) return "niedostępny";
        try {
            int s = a.getState();
            if (s == BluetoothAdapter.STATE_TURNING_ON) return "włączam…";
            if (s == BluetoothAdapter.STATE_TURNING_OFF) return "wyłączam…";
            if (!a.isEnabled()) return "wyłączony";
            // radio jest dla telefonu słuchawką i głośnikiem: 16 = HEADSET_CLIENT, 11 = A2DP_SINK
            for (int p : new int[] { 16, 11 }) if (a.getProfileConnectionState(p) == BluetoothProfile.STATE_CONNECTED) return "telefon połączony";
        } catch (Throwable ignored) { }
        return "włączony";
    }

    private void przelaczBt() {
        BluetoothAdapter a = adapter();
        if (a == null) { g.toast("Radio nie udostępnia Bluetooth"); return; }
        if (g.rozmowa()) { g.toast("Trwa rozmowa – Bluetooth zostaje włączony"); return; }
        boolean wl = wlaczony(), ok = false;
        try { ok = wl ? a.disable() : a.enable(); } catch (Throwable ignored) { }
        if (!ok) { g.toast("Radio nie pozwoliło przełączyć Bluetooth"); return; }
        btOpis.setText(wl ? "wyłączam…" : "włączam…");
        // przełączanie trwa parę sekund – panel sam pokaże wynik
        for (int i = 1; i <= 6; i++) g.h.postDelayed(() -> { if (otwarty() && btKafel.isAttachedToWindow() && wlaczony() != wl) pokaz(); else if (otwarty() && wlaczony() == wl) return; }, i * 1500L);
    }

    // ================================================================== suwak
    interface Zmiana { void zmiana(float v, boolean koniec); }

    /** Szeroki suwak: łapie się w dowolnym miejscu i przesuwa bez celowania. */
    static final class Suwak extends View {
        private final Drawable tlo, pel, ikona;
        private final Zmiana zm; private final Path ks = new Path(); private final RectF rk = new RectF();
        private final android.graphics.Paint u = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float r, min; private final int krokow; private boolean trzyma = false;
        float v; Napis napis;
        Suwak(Glowna g, float v, int ik, String opis, float min, int krokow, Zmiana z) {
            super(g);
            this.v = Math.max(min, Math.min(1, v)); zm = z; this.min = min; this.krokow = krokow;
            Motyw m = g.m;
            tlo = Ui.kafel(m);
            r = m.styl.equals(StartNowy.ZEGARY) ? 14 : m.styl.equals(StartNowy.NASTROJ) ? 26 : m.styl.equals(StartNowy.KLASYCZNY) ? 16 : 18;
            int a = m.akcent;
            pel = m.styl.equals(StartNowy.CERAMIKA) ? Ui.gradient(Ceramika.miedz1(m.ciemny), Ceramika.miedz2(m.ciemny), 0, 0, 0) : Ui.gradient(StartNowy.jasniej(a), a, 0, 0, 0);
            double lum = 0.3 * ((a >> 16) & 255) + 0.59 * ((a >> 8) & 255) + 0.11 * (a & 255);
            int kol = m.styl.equals(StartNowy.CERAMIKA) || lum < 140 ? 0xFFFFFFFF : 0xFF20160C;
            ikona = g.getDrawable(ik).mutate();
            ikona.setTint(kol); u.setColor((kol & 0xFFFFFF) | 0xE6000000);
            setContentDescription(opis);
        }
        /** Zmiana z zewnątrz (pokrętło, kierownica); palec na suwaku ma pierwszeństwo. */
        void ustaw(float x) { if (trzyma) return; v = Math.max(min, Math.min(1, x)); if (napis != null) napis.z(v); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(), x = Math.round(74 + (w - 74) * v);
            tlo.setBounds(0, 0, w, h); tlo.draw(c);
            c.save();
            rk.set(0, 0, w, h); ks.reset(); ks.addRoundRect(rk, r, r, Path.Direction.CW); c.clipPath(ks);
            pel.setBounds(0, 0, x, h); pel.draw(c);
            c.restore();
            ikona.setBounds(20, h / 2 - 17, 54, h / 2 + 17); ikona.draw(c);
            rk.set(x - 14, h / 2f - 18, x - 8, h / 2f + 18); c.drawRoundRect(rk, 3, 3, u);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_CANCEL) { trzyma = false; zm.zmiana(v, true); return true; }
            trzyma = a != MotionEvent.ACTION_UP;
            float n = Math.max(min, Math.min(1f, Math.round((e.getX() - 74) / (getWidth() - 74) * krokow) / (float) krokow));
            if (n == v && a == MotionEvent.ACTION_MOVE) return true;
            v = n; zm.zmiana(v, a == MotionEvent.ACTION_UP);
            invalidate();
            return true;
        }
    }
}
