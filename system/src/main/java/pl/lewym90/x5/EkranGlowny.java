package pl.lewym90.x5;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * X5 jako ekran główny radia (od 1.12.1). Dwie drogi naraz, bo nie wiadomo, jak radio wraca na swój ekran:
 * 1) Ekran główny Androida (rola HOME): domek i każdy powrót „do ekranu głównego” trafia do aktywności Dom, która
 *    od razu przekazuje do X5 (jedna kopia X5 – Glowna zostaje zwykłą aplikacją). Dom jest wyłączony, dopóki kierowca
 *    nie włączy tego w Ustawieniach → System; „Przywróć ekran radia” znów go wyłącza i Android wraca do launcher3.
 * 2) Gdy radio mimo to pokaże swój ekran (launcher3 otwarty po nazwie), X5 wraca na wierzch po ¼ s – chyba że kierowca
 *    sam otworzył ekran radia z X5, trwa rozmowa, wsteczny z kamerą, test możliwości albo auto właśnie zgaszone.
 * Bezpiecznik: 3 awarie X5 w 3 minuty – ekran radia wraca sam.
 */
final class EkranGlowny {
    static final String P_WL = "ekran_glowny", P_AWARIE = "eg_awarie", P_ROLA = "eg_rola", P_PRZ = "prz_wynik", P_PRZ_ZROBIONE = "prz_zrobione";
    static final String LAUNCHER = "com.android.launcher3";
    static final String AKCJA_DOM = "pl.lewym90.x5.DOM";
    static final int KOD_ROLI = 41;
    /** Ile razy w ciągu minuty X5 może wrócić nad ekran radia (gdyby radio uparcie go pokazywało). */
    private static final int MAKS_POWROTOW = 3;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<String> HISTORIA = new ArrayList<>();
    /** Na żywo w „Sprawdź przyciski radia”. */
    static final List<String> PRZYCISKI = new ArrayList<>();
    static volatile boolean sprawdzam = false;
    static volatile long fabrycznyOd = 0, ekranRadiaOd = 0, domOd = 0;
    private static long seriaOd = 0, odpuszczoneDo = 0;
    private static int wSerii = 0;
    private static volatile boolean bezpiecznik = false;

    private EkranGlowny() { }

    // ------------------------------------------------------------------ stan
    static boolean wlaczone(Context c) { return Motyw.prefs(c).getBoolean(P_WL, false); }

    static ComponentName skladnikDomu(Context c) { return new ComponentName(c, Dom.class); }

    static boolean domWlaczony(Context c) {
        try { return c.getPackageManager().getComponentEnabledSetting(skladnikDomu(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED; }
        catch (Throwable t) { return false; }
    }

    /** Pakiet, który Android otworzy po naciśnięciu domku. */
    static String domyslny(Context c) {
        try {
            ResolveInfo r = c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null || r.activityInfo == null) return "";
            return r.activityInfo.packageName + "/" + r.activityInfo.name;
        } catch (Throwable t) { return ""; }
    }

    static boolean x5Domyslny(Context c) {
        if (Build.VERSION.SDK_INT >= 29) try {
            android.app.role.RoleManager rm = (android.app.role.RoleManager) c.getSystemService(Context.ROLE_SERVICE);
            if (rm != null && rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) return true;
        } catch (Throwable ignored) { }
        return domyslny(c).startsWith(c.getPackageName() + "/");
    }

    // ------------------------------------------------------------------ włącz / przywróć
    static void wlacz(Activity a) {
        Motyw.prefs(a).edit().putBoolean(P_WL, true).remove(P_AWARIE).apply();
        ustawDom(a, true);
        zapisz(a, "Włączone przez kierowcę – Dom włączony: " + domWlaczony(a));
        // Android potrzebuje chwili, żeby zobaczyć nowy ekran główny
        H.postDelayed(() -> { if (!a.isFinishing()) zatwierdz(a); }, 700);
    }

    /** Okno Androida „Ustawić X5 System jako aplikację ekranu głównego?”; gdy go nie ma – ustawienia domyślnych aplikacji. */
    static void zatwierdz(Activity a) {
        if (x5Domyslny(a)) { zapisz(a, "X5 już jest ekranem głównym Androida"); return; }
        if (Build.VERSION.SDK_INT >= 29) try {
            android.app.role.RoleManager rm = (android.app.role.RoleManager) a.getSystemService(Context.ROLE_SERVICE);
            if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                a.startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), KOD_ROLI);
                zapisz(a, "Android pyta o zgodę (okno roli ekranu głównego)");
                return;
            }
        } catch (Throwable t) { zapisz(a, "Okno roli: " + t.getClass().getSimpleName()); }
        ustawieniaDomu(a);
    }

    static void wynikRoli(Activity a, int wynik) {
        boolean ok = x5Domyslny(a);
        Motyw.prefs(a).edit().putString(P_ROLA, (ok ? "TAK" : "NIE") + " (" + (wynik == Activity.RESULT_OK ? "zgoda" : "odmowa albo zamknięte") + ")").apply();
        zapisz(a, ok ? "★ X5 jest ekranem głównym Androida – domek prowadzi do X5" : "Android nie ustawił X5 (" + (wynik == Activity.RESULT_OK ? "zgoda, ale bez zmiany" : "odmowa albo okno zamknięte")
                + ") – X5 i tak wraca, gdy radio pokaże swój ekran");
        if (!ok && wynik == Activity.RESULT_OK) ustawieniaDomu(a);
    }

    private static void ustawieniaDomu(Activity a) {
        for (String akcja : new String[] { Settings.ACTION_HOME_SETTINGS, "android.settings.MANAGE_DEFAULT_APPS_SETTINGS" }) {
            try {
                Intent i = new Intent(akcja).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (a.getPackageManager().resolveActivity(i, 0) == null) continue;
                a.startActivity(i);
                android.widget.Toast.makeText(a, "Wybierz „X5 System” jako ekran główny", android.widget.Toast.LENGTH_LONG).show();
                zapisz(a, "Otwarte ustawienia Androida: " + akcja);
                return;
            } catch (Throwable ignored) { }
        }
        zapisz(a, "Radio nie ma ustawień ekranu głównego – zostaje powrót X5 nad ekran radia");
    }

    static void przywroc(Context c, String powod) {
        Motyw.prefs(c).edit().putBoolean(P_WL, false).commit();
        ustawDom(c, false);
        H.removeCallbacksAndMessages(null);
        zapisz(c, "Przywrócony ekran radia – " + powod + " (domek prowadzi teraz do: " + domyslny(c) + ")");
    }

    private static void ustawDom(Context c, boolean wl) {
        try {
            c.getPackageManager().setComponentEnabledSetting(skladnikDomu(c), wl ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Throwable t) { zapisz(c, "Dom: błąd " + t); }
    }

    // ------------------------------------------------------------------ domek (aktywność Dom)
    static void dom(Context c) {
        long t = System.currentTimeMillis();
        domOd = t;
        String kiedy = Glowna.widoczna ? "X5 był na ekranie" : "na ekranie było: " + nazwa(c, Klawisze.naEkranie);
        if (autoZgaszone(c)) kiedy += ", auto zgaszone – to radio przed snem";
        zapisz(c, "DOMEK → X5 (" + kiedy + ")");
        if (sprawdzam) przycisk("Domek → X5 System ✓");
    }

    /** Auto zgaszone przed chwilą (radio za moment zaśnie) – wtedy X5 niczego nie przestawia. */
    static boolean autoZgaszone(Context c) {
        long off = Motyw.prefs(c).getLong(PoOdpaleniu.P_OFF, 0);
        return off > 0 && System.currentTimeMillis() - off < 3 * 60_000L;
    }

    // ------------------------------------------------------------------ radio pokazało swój ekran (usługa Klawisze)
    static void okno(Context c, String pkg) {
        if (pkg == null || pkg.equals(c.getPackageName())) return;
        if (!LAUNCHER.equals(pkg) || !wlaczone(c)) return;
        long t = System.currentTimeMillis();
        if (fabrycznyOd > 0) { zapisz(c, "ekran radia – otworzyłeś go z X5, zostaje"); return; }
        if (sprawdzam || Mozliwosci.trwa(c)) return;
        if (autoZgaszone(c)) { zapisz(c, "radio przed snem pokazało swój ekran – X5 pokaże się po odpaleniu"); return; }
        String nie = PoOdpaleniu.przeszkoda(c);
        if (nie != null) { zapisz(c, "ekran radia – X5 nie wraca: " + nie); return; }
        if (t < odpuszczoneDo) return;
        if (t - seriaOd > 60_000) { seriaOd = t; wSerii = 0; }
        if (++wSerii > MAKS_POWROTOW) {
            odpuszczoneDo = t + 2 * 60_000L;
            zapisz(c, "UWAGA: radio uparcie pokazuje swój ekran – X5 odpuszcza na 2 min");
            return;
        }
        ekranRadiaOd = t;
        final Context a = c.getApplicationContext();
        H.postDelayed(() -> {
            if (Glowna.widoczna || fabrycznyOd > 0 || !LAUNCHER.equals(Klawisze.naEkranie)) return;
            zapisz(a, "radio pokazało swój ekran – X5 wraca");
            Mozliwosci.otworzX5(a, "EKRAN GŁÓWNY");
        }, 250);
    }

    /** Glowna.onResume. */
    static void x5Widoczny(Context c) {
        fabrycznyOd = 0;
        long t = System.currentTimeMillis();
        if (ekranRadiaOd > 0 && t - ekranRadiaOd < 10_000) zapisz(c, "X5 z powrotem na ekranie po " + Mozliwosci.sek(t - ekranRadiaOd));
        ekranRadiaOd = 0;
    }

    /** Ekran radia na życzenie (Ustawienia → Ekran fabryczny, krok testu): po nazwie, bo domek prowadzi już do X5. */
    static boolean otworzEkranRadia(Context c) {
        for (String pkg : new String[] { LAUNCHER, "com.imotor.launcher3" }) {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (c.getPackageManager().resolveActivity(i, 0) == null) continue;
                fabrycznyOd = System.currentTimeMillis();
                c.startActivity(i);
                zapisz(c, "Ekran radia otwarty z X5 (" + pkg + ")");
                return true;
            } catch (Throwable ignored) { }
        }
        fabrycznyOd = 0;
        return false;
    }

    // ------------------------------------------------------------------ bezpiecznik
    /** Glowna.onCreate: gdyby X5 padał raz za razem, ekran radia wraca sam (inaczej domek ciągle otwierałby X5). */
    static void pilnujAwarii(Context c) {
        if (bezpiecznik) return;
        bezpiecznik = true;
        final Context a = c.getApplicationContext();
        final Thread.UncaughtExceptionHandler stary = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, e) -> {
            try { awaria(a, e); } catch (Throwable ignored) { }
            if (stary != null) stary.uncaughtException(th, e);
        });
    }

    static void awaria(Context c, Throwable e) {
        SharedPreferences p = Motyw.prefs(c);
        long t = System.currentTimeMillis();
        StringBuilder w = new StringBuilder().append(t);
        int ile = 1;
        for (String s : p.getString(P_AWARIE, "").split(",")) {
            try { long x = Long.parseLong(s.trim()); if (t - x < 3 * 60_000L) { w.append(',').append(x); ile++; } } catch (Throwable ignored) { }
        }
        p.edit().putString(P_AWARIE, w.toString()).commit();
        if (ile >= 3 && wlaczone(c)) przywroc(c, "X5 " + ile + " razy zamknął się z błędem (" + (e == null ? "?" : e.getClass().getSimpleName()) + ")");
    }

    // ------------------------------------------------------------------ przyciski radia
    static void przycisk(String s) {
        synchronized (PRZYCISKI) {
            PRZYCISKI.add(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s);
            if (PRZYCISKI.size() > 40) PRZYCISKI.remove(0);
        }
    }

    static List<String> przyciski() { synchronized (PRZYCISKI) { return new ArrayList<>(PRZYCISKI); } }

    static String nazwa(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "?";
        if (LAUNCHER.equals(pkg)) return "ekran radia";
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai) + " (" + pkg + ")";
        } catch (Throwable t) { return pkg; }
    }

    // ------------------------------------------------------------------ dziennik
    static void zapisz(Context c, String s) {
        synchronized (HISTORIA) {
            HISTORIA.add(new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s);
            if (HISTORIA.size() > 60) HISTORIA.remove(0);
        }
        try { Mozliwosci.zdarzenie(c, "EKRAN GŁÓWNY: " + s); } catch (Throwable ignored) { }
    }

    /** Wiersz w Ustawieniach → System. */
    static String opis(Context c) {
        if (!wlaczone(c)) return "wyłączone – domek prowadzi do ekranu radia";
        return x5Domyslny(c) ? "włączone – domek i powrót radia prowadzą do X5"
                : "włączone, ale Android jeszcze nie zatwierdził – X5 i tak wraca, gdy radio pokaże swój ekran";
    }

    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== X5 JAKO EKRAN GŁÓWNY (od 1.12.1) ===\n");
        SharedPreferences p = Motyw.prefs(c);
        s.append("Włączone: ").append(wlaczone(c)).append(", Dom włączony: ").append(domWlaczony(c)).append(", X5 ekranem głównym Androida: ")
                .append(x5Domyslny(c)).append(", zgoda Androida: ").append(p.getString(P_ROLA, "–")).append('\n');
        s.append("Domek prowadzi do: ").append(domyslny(c)).append('\n');
        try {
            for (ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
                s.append("  kandydat: ").append(r.activityInfo.packageName).append('/').append(r.activityInfo.name).append('\n');
        } catch (Throwable ignored) { }
        s.append("Przyciski radia (ostatnie sprawdzenie):\n");
        String prz = p.getString(P_PRZ, "");
        if (prz.isEmpty()) s.append("  jeszcze nie sprawdzone\n");
        else for (String l : prz.split("\n")) if (!l.isEmpty()) s.append("  ").append(l).append('\n');
        synchronized (HISTORIA) { for (String h : HISTORIA) s.append("  ").append(h).append('\n'); }
        return s.toString();
    }
}
