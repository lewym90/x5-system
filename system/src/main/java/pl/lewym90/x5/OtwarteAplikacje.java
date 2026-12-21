package pl.lewym90.x5;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Panel „Otwarte aplikacje” (od 1.14) pod przyciskiem przy zegarze – zamiast systemowej listy ostatnich aplikacji,
 * której to radio nie pokazuje. Właściciel (21.12): „porządnie, przejrzyście i czytelnie, żebym mógł pozamykać otwarte
 * w tle aplikacje, żeby nie zjadały zasobów radia”.
 * Lista = aplikacje, które były na ekranie od startu radia (widzi je usługa dostępności Klawisze), najnowsze na górze.
 * Stuknięcie przełącza; „Zamknij” – grająca najpierw dostaje pauzę, potem Android zamyka jej procesy w tle;
 * polecenie radia „zamknij aplikację” tylko wtedy, gdy test sterowania pokazał, że działa (Sterowanie.P_KILL).
 */
final class OtwarteAplikacje {
    /** pakiet → kiedy ostatnio był na ekranie. */
    private static final Map<String, Long> UZYTE = new LinkedHashMap<>();
    private static final List<String> HISTORIA = new ArrayList<>();
    /** Nie pokazujemy: X5, ekran radia, okna systemu, klawiatury, nakładki asystenta, ekran rozmowy, kamera. */
    static final Set<String> POMIN = new HashSet<>(Arrays.asList("android", "com.android.systemui", "com.android.launcher3", "com.imotor.launcher3",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.imotor.backcar", "com.txznet.txz",
            "com.txznet.smartadapter", "com.imotor.ams", "com.imotor.dialer", "com.android.server.telecom", "com.imotor.bootguide",
            "com.imotor.bootlogo", "com.imotor.disclaimer", "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.imotor.oneinstall", "com.android.settings.FallbackHome"));

    // ================================================================== dane
    static void okno(Context c, String pkg) { okno(c, pkg, System.currentTimeMillis()); }

    static void okno(Context c, String pkg, long kiedy) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(c.getPackageName()) || POMIN.contains(pkg) || pkg.contains("inputmethod")) return;
        synchronized (UZYTE) { UZYTE.remove(pkg); UZYTE.put(pkg, kiedy); }
    }

    static void wyczysc() { synchronized (UZYTE) { UZYTE.clear(); } }

    /** Najnowsze na górze; tylko zainstalowane aplikacje, które da się otworzyć (albo znane aplikacje radia). */
    static List<String> lista(Context c) {
        List<String> w = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        List<Map.Entry<String, Long>> kol;
        synchronized (UZYTE) { kol = new ArrayList<>(UZYTE.entrySet()); }
        java.util.Collections.sort(kol, (x, y) -> Long.compare(y.getValue(), x.getValue()));
        for (Map.Entry<String, Long> e : kol) {
            String p = e.getKey();
            boolean ok;
            try { ok = pm.getLaunchIntentForPackage(p) != null || p.equals("com.carletter.car") || p.equals("com.imotor.soundequalizer"); } catch (Throwable t) { ok = false; }
            if (ok) w.add(p);
        }
        return w;
    }

    static long kiedy(String pkg) { synchronized (UZYTE) { Long t = UZYTE.get(pkg); return t == null ? 0 : t; } }

    static String nazwa(Context c, String pkg) {
        switch (pkg) {
            case Odtwarzacz.P_FM: return "Radio FM";
            case Odtwarzacz.P_BT_APL: return "Muzyka BT";
            case "com.imotor.music": return "Muzyka";
            case "com.carletter.car": case "com.imotor.phoneconnect": return "CarPlay";
            case "com.imotor.soundequalizer": return "Korektor";
            case "com.imotor.contacts": return "BT Telefon";
            default:
                try { ApplicationInfo ai = c.getPackageManager().getApplicationInfo(pkg, 0); return String.valueOf(c.getPackageManager().getApplicationLabel(ai)); }
                catch (Throwable t) { return pkg; }
        }
    }

    /** {wolne, wszystkie} w bajtach. */
    static long[] pamiec(Context c) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return new long[] { mi.availMem, mi.totalMem };
        } catch (Throwable t) { return new long[] { 0, 0 }; }
    }

    static String gb(long b) { return String.format(Locale.ROOT, "%.1f GB", b / 1073741824.0).replace('.', ','); }

    /** Zamyka aplikację: grającą najpierw pauzuje, potem zamyka jej procesy w tle. */
    static void zamknij(Glowna g, String pkg) {
        MediaController m = g.odt.kontrolerDla(pkg);
        boolean gra = m != null && g.odt.graPakiet(pkg);
        if (gra) try { m.getTransportControls().pause(); } catch (Throwable ignored) { }
        synchronized (UZYTE) { UZYTE.remove(pkg); }
        long przed = pamiec(g)[0];
        final Context a = g.getApplicationContext();
        g.h.postDelayed(() -> {
            String w = zamknijTeraz(a, pkg);
            long po = pamiec(a)[0];
            zapisz("zamknięto " + pkg + (gra ? " (grała – najpierw pauza)" : "") + " – " + w + ", wolna pamięć " + gb(przed) + " → " + gb(po));
        }, gra ? 700 : 0);
    }

    static String zamknijTeraz(Context c, String pkg) {
        String w;
        try {
            ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(pkg);
            w = "Android: zamknięte w tle";
        } catch (Throwable t) { w = "Android: " + t.getClass().getSimpleName(); }
        if (Sterowanie.zamykanieRadiem(c)) w += ", radio: " + Sterowanie.zamknijAplikacje(pkg);
        return w;
    }

    static void zapisz(String s) {
        synchronized (HISTORIA) {
            HISTORIA.add(new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s);
            if (HISTORIA.size() > 40) HISTORIA.remove(0);
        }
    }

    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== OTWARTE APLIKACJE (od 1.14) ===\n");
        long[] p = pamiec(c);
        s.append("Pamięć: wolne ").append(gb(p[0])).append(" z ").append(gb(p[1])).append(", zamykanie poleceniem radia: ").append(Sterowanie.zamykanieRadiem(c)).append('\n');
        for (String x : lista(c)) s.append("  ").append(x).append(" – ostatnio ").append(new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(kiedy(x)))).append('\n');
        synchronized (HISTORIA) { for (String h : HISTORIA) s.append("  ").append(h).append('\n'); }
        return s.toString();
    }

    // ================================================================== panel
    private final Glowna g;
    private FrameLayout warstwa;
    private boolean otwarty = false;

    OtwarteAplikacje(Glowna g) { this.g = g; }

    boolean otwarty() { return otwarty; }

    void pokaz() {
        otwarty = true;
        g.aplOtwarte = true;
        if (warstwa != null && warstwa.getParent() instanceof FrameLayout) ((FrameLayout) warstwa.getParent()).removeView(warstwa);
        buduj();
    }

    void zamknijPanel() {
        otwarty = false;
        g.aplOtwarte = false;
        if (warstwa != null && warstwa.getParent() instanceof FrameLayout) ((FrameLayout) warstwa.getParent()).removeView(warstwa);
        warstwa = null;
    }

    private void buduj() {
        Motyw m = g.m;
        FrameLayout e = g.ekran;
        warstwa = new FrameLayout(g);
        warstwa.setTranslationZ(450);
        View zas = new View(g);
        zas.setBackgroundColor(m.ciemny ? 0xC8000000 : 0xC4DDE1E6);
        zas.setOnClickListener(v -> zamknijPanel());
        warstwa.addView(zas, new FrameLayout.LayoutParams(Styl.W, Styl.H));
        FrameLayout karta = Ui.w(warstwa, new FrameLayout(g), 190, 34, 900, 652);
        // szkło (Mapa, Nastrój, Szyba) przepuszcza Start – pod kartą pełne tło, żeby lista była czytelna
        android.graphics.drawable.Drawable tlo = Ui.karta(m);
        if (!m.styl.equals(StartNowy.CERAMIKA)) tlo = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] { Ui.pelne(0xFF000000 | m.bg, promien(m.styl), 0, 0), tlo });
        karta.setBackground(tlo);
        karta.setClickable(true);
        LinearLayout p = Ui.pion(g, 0);
        p.setPadding(40, 30, 40, 30);
        karta.addView(p, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        // nagłówek
        LinearLayout nag = Ui.poziom(g, 16);
        nag.setGravity(Gravity.CENTER_VERTICAL);
        nag.addView(Ui.auto(Ui.tekst(g, "Otwarte aplikacje", 34, m.txt, Ui.J500), 22), Ui.lpW(0, Ui.WRAP, 1));
        TextView x = Ui.tekst(g, "✕", 28, m.txt, Ui.J400);
        x.setGravity(Gravity.CENTER);
        x.setBackground(Ui.kafel(m));
        x.setContentDescription("Zamknij panel");
        x.setOnClickListener(v -> zamknijPanel());
        nag.addView(x, Ui.lp(64, 64));
        p.addView(nag, Ui.lp(Ui.MATCH, 64));

        // pamięć radia
        long[] pm = pamiec(g);
        float zajete = pm[1] > 0 ? 1f - pm[0] / (float) pm[1] : 0;
        TextView tp = Ui.auto(Ui.tekst(g, pm[1] > 0 ? "Pamięć radia: wolne " + gb(pm[0]) + " z " + gb(pm[1]) : "Pamięć radia: nie wiem", 21, m.sub, Ui.J400), 14);
        p.addView(tp, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 8));
        FrameLayout pasek = new FrameLayout(g);
        pasek.setBackground(Ui.pelne(m.ciemny ? 0x26FFFFFF : 0x1A000000, 5, 0, 0));
        View pel = new View(g);
        pel.setBackground(Ui.pelne(zajete > 0.85f ? g.kolorUwaga() : m.akcent, 5, 0, 0));
        pasek.addView(pel, new FrameLayout.LayoutParams(Math.round(820 * Math.max(0.02f, Math.min(1f, zajete))), 10));
        p.addView(pasek, Ui.lpM(Ui.MATCH, 10, 0, 0, 0, 16));

        List<String> lista = lista(g);
        if (!Klawisze.dziala) {
            TextView u = Ui.tekst(g, "Włącz X5 System w Ułatwieniach dostępu – bez tego X5 nie widzi, co otwierasz.", 20, g.kolorUwaga(), Ui.J400);
            u.setSingleLine(false); u.setMaxLines(2);
            p.addView(u, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 0, 0, 10));
        }
        if (lista.isEmpty()) {
            LinearLayout pusto = Ui.pion(g, 10);
            pusto.setGravity(Gravity.CENTER);
            TextView nic = Ui.tekst(g, "Nic nie działa w tle", 30, m.txt, Ui.J500);
            nic.setGravity(Gravity.CENTER);
            pusto.addView(nic, Ui.lp(Ui.MATCH, Ui.WRAP));
            TextView o = Ui.tekst(g, "Aplikacje, które otworzysz, pojawią się tutaj – możesz je stąd zamknąć.", 20, m.dim, Ui.J400);
            o.setSingleLine(false); o.setMaxLines(2); o.setGravity(Gravity.CENTER);
            pusto.addView(o, Ui.lp(Ui.MATCH, Ui.WRAP));
            p.addView(pusto, Ui.lpW(Ui.MATCH, 0, 1));
        } else {
            ScrollView sv = new ScrollView(g);
            sv.setVerticalScrollBarEnabled(false);
            LinearLayout rzedy = Ui.pion(g, 0);
            for (int i = 0; i < lista.size(); i++) {
                if (i > 0) rzedy.addView(Ui.kreska(g, m.ciemny ? 0x1AFFFFFF : 0x14000000), Ui.lp(Ui.MATCH, 1));
                rzedy.addView(rzad(lista.get(i)), Ui.lp(Ui.MATCH, 82));
            }
            sv.addView(rzedy);
            p.addView(sv, Ui.lpW(Ui.MATCH, 0, 1));
        }

        // stopka
        LinearLayout st = Ui.poziom(g, 18);
        st.setGravity(Gravity.CENTER_VERTICAL);
        TextView uw = Ui.tekst(g, "Zamknięta aplikacja otworzy się od nowa przy następnym użyciu.", 17, m.dim, Ui.J400);
        uw.setSingleLine(false); uw.setMaxLines(2);
        st.addView(uw, Ui.lpW(0, Ui.WRAP, 1));
        if (!lista.isEmpty()) {
            TextView wsz = Ui.tekst(g, "Zamknij wszystkie (" + lista.size() + ")", 23, m.naAkc, Ui.J500);
            wsz.setGravity(Gravity.CENTER); wsz.setPadding(34, 0, 34, 0);
            wsz.setBackground(Ui.kafelAkcent(m));
            wsz.setOnClickListener(v -> { for (String pkg : lista(g)) zamknij(g, pkg); odswiez(900); });
            st.addView(wsz, Ui.lp(Ui.WRAP, 68));
        }
        p.addView(st, Ui.lpM(Ui.MATCH, 76, 0, 14, 0, 0));
        Ui.w(e, warstwa, 0, 0, Styl.W, Styl.H);
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(warstwa);
    }

    private static float promien(String styl) {
        switch (styl) { case StartNowy.MAPA: return 26; case StartNowy.ZEGARY: return 24; case StartNowy.NASTROJ: return 30; case StartNowy.SZYBA: return 24; default: return 18; }
    }

    private LinearLayout rzad(String pkg) {
        Motyw m = g.m;
        LinearLayout r = Ui.poziom(g, 20);
        r.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ik = new ImageView(g);
        try { Drawable d = g.getPackageManager().getApplicationIcon(pkg); ik.setImageDrawable(d); } catch (Throwable ignored) { }
        r.addView(ik, Ui.lp(58, 58));
        LinearLayout t = Ui.pion(g, 2);
        t.addView(Ui.auto(Ui.tekst(g, nazwa(g, pkg), 25, m.txt, Ui.J500), 16), Ui.lp(Ui.MATCH, Ui.WRAP));
        boolean gra = g.odt.graPakiet(pkg);
        long ile = (System.currentTimeMillis() - kiedy(pkg)) / 60_000;
        String opis = gra ? "gra teraz" : ile < 1 ? "używana przed chwilą" : ile < 60 ? "używana " + ile + " min temu" : "używana " + ile / 60 + " godz. temu";
        t.addView(Ui.auto(Ui.tekst(g, opis, 18, gra ? m.akcent : m.dim, Ui.J400), 13), Ui.lp(Ui.MATCH, Ui.WRAP));
        r.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        r.setOnClickListener(v -> { zamknijPanel(); if (!g.uruchomCicho(pkg)) g.toast("Nie udało się otworzyć"); });
        TextView z = Ui.tekst(g, "Zamknij", 21, m.txt, Ui.J400);
        z.setGravity(Gravity.CENTER); z.setPadding(30, 0, 30, 0);
        z.setBackground(Ui.kafel(m));
        z.setOnClickListener(v -> { zamknij(g, pkg); odswiez(700); });
        r.addView(z, Ui.lp(Ui.WRAP, 58));
        return r;
    }

    /** Lista od razu bez zamkniętej, pamięć jeszcze raz po chwili (zwalnia się z opóźnieniem). */
    private void odswiez(long po) {
        if (!otwarty) return;
        pokaz();
        g.h.postDelayed(() -> { if (otwarty) pokaz(); }, po + 600);
    }
}
