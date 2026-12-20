package pl.lewym90.x5;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * „Sprawdź możliwości radia” (od 1.11.1): co radio potrafi, a czego nie – zanim X5 zacznie się sam pokazywać po odpaleniu auta.
 * W czasie testu zapisuje w pliku mozliwosci.txt: sygnały z radia, uśpienie i obudzenie, okna na ekranie, zmiany ustawień
 * i właściwości systemu. W kroku 4 po obudzeniu radia sam próbuje pokazać X5. Niczego w radiu nie zmienia.
 * Nagrywa usługa Jazda (działa też, gdy radio śpi i gdy X5 nie jest na ekranie); stan testu jest w ustawieniach,
 * więc test wraca w to samo miejsce nawet po pełnym restarcie radia.
 */
final class Mozliwosci {
    // ------------------------------------------------------------------ stan testu (w ustawieniach X5)
    static final String P_KROK = "moz_krok", P_OD = "moz_od", P_ETAP = "moz_etap", P_ODP = "moz_odp";
    static final String P_T0 = "moz_t0", P_SEN0 = "moz_sen0", P_EL0 = "moz_el0", P_OFF = "moz_off", P_PROBA = "moz_proba";
    static final String P_WAKE = "moz_wake", P_WAKE_JAK = "moz_wake_jak", P_SPAL = "moz_spal", P_RESTART = "moz_restart";
    static final String P_POKAZ = "moz_pokaz", P_POKAZ_JAK = "moz_pokaz_jak", P_PIERWSZE = "moz_pierwsze";
    static final String P_GPS = "moz_gps", P_ZEGAR = "moz_zegar", P_WIFI = "moz_wifi", P_NET = "moz_net", P_BT = "moz_bt", P_SYGNALY = "moz_sygnaly";
    static final String P_TLO = "moz_tlo";
    private static final String[] PO_ZGASZENIU = { P_OFF, P_WAKE, P_WAKE_JAK, P_SPAL, P_RESTART, P_POKAZ, P_POKAZ_JAK, P_PIERWSZE,
            P_GPS, P_ZEGAR, P_WIFI, P_NET, P_BT, P_SYGNALY };
    private static final String[] WSZYSTKIE = { P_KROK, P_OD, P_ETAP, P_ODP, P_T0, P_SEN0, P_EL0, P_PROBA, P_TLO };
    /** Po tylu godzinach niedokończony test sam się kończy (żeby X5 nie wracał do niego w nieskończoność). */
    private static final long WAZNY_MS = 3 * 3600_000L;

    /** Sygnały, których usługa Jazda słucha zawsze (budzenie radia, ekran, zapłon) – do przyszłego „X5 po odpaleniu”. */
    static final String[] STALE = { Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT,
            "imotor.intent.action.WAKEUP_START", "imotor.intent.action.WAKEUP_FINISHED", "imotor.intent.ACTION_BOOT",
            "imotor.intent.action.FROM_BACK", "com.qf.action.ACC_ON", "com.qf.action.ACC_OFF", "com.mediatek.intent.action.ACTION_BOOT_IPO",
            Intent.ACTION_DREAMING_STARTED, Intent.ACTION_DREAMING_STOPPED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED };
    /** Dodatkowe w czasie testu (obok wszystkich akcji z aplikacji producenta). */
    private static final String[] TESTOWE = { "android.media.VOLUME_CHANGED_ACTION", Intent.ACTION_CONFIGURATION_CHANGED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_HEADSET_PLUG, BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED,
            BluetoothAdapter.ACTION_STATE_CHANGED, "android.net.wifi.STATE_CHANGE", "android.net.wifi.WIFI_STATE_CHANGED",
            "android.net.conn.CONNECTIVITY_CHANGE", "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED",
            "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED", Intent.ACTION_SHUTDOWN, Intent.ACTION_REBOOT };

    private static final Handler H = new Handler(Looper.getMainLooper());
    static volatile Rejestrator rej;

    private Mozliwosci() { }

    // ------------------------------------------------------------------ czas
    /** Ile radio spało od włączenia (ms). Rośnie tylko w głębokim uśpieniu. */
    static long sen() { return SystemClock.elapsedRealtime() - SystemClock.uptimeMillis(); }

    static String sek(long ms) {
        if (ms < 0) ms = 0;
        if (ms < 60_000) return String.format(Locale.ROOT, "%.1f s", ms / 1000.0).replace('.', ',');
        long s = ms / 1000;
        if (s < 3600) return (s / 60) + " min " + (s % 60) + " s";
        return (s / 3600) + " godz. " + (s % 3600 / 60) + " min";
    }

    static String opisCzasu() {
        long el = SystemClock.elapsedRealtime();
        return "Radio włączone od " + sek(el) + ", z tego spało " + sek(sen()) + "; zegar radia: "
                + new SimpleDateFormat("d.MM.yyyy HH:mm:ss", Locale.ROOT).format(new Date());
    }

    // ------------------------------------------------------------------ stan
    static boolean trwa(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        if (p.getInt(P_KROK, -1) < 0) return false;
        return System.currentTimeMillis() - p.getLong(P_OD, 0) < WAZNY_MS;
    }

    static int krok(Context c) { return Motyw.prefs(c).getInt(P_KROK, -1); }

    /** Kiedy radio wstało po „Gaszę auto” (0 = jeszcze nie). */
    static long wstalo(Context c) { return Motyw.prefs(c).getLong(P_WAKE, 0); }

    static void zacznij(Context c) {
        synchronized (PLIK) { //noinspection ResultOfMethodCallIgnored
            plik(c).delete(); }
        synchronized (ZDARZENIA) { ZDARZENIA.clear(); }
        SharedPreferences.Editor e = Motyw.prefs(c).edit();
        for (String k : WSZYSTKIE) e.remove(k);
        for (String k : PO_ZGASZENIU) e.remove(k);
        e.putInt(P_KROK, TestWAucie.M_AUTO).putLong(P_OD, System.currentTimeMillis()).commit();
        zapisz(c, "=== SPRAWDZAM MOŻLIWOŚCI RADIA – X5 System " + BuildConfig.VERSION_NAME + " ===");
        zapisz(c, opisCzasu());
        Jazda.start(c);
        Rejestrator r = rej;
        if (r != null) r.testowy(true);
    }

    static void koniec(Context c) {
        SharedPreferences.Editor e = Motyw.prefs(c).edit();
        for (String k : WSZYSTKIE) e.remove(k);
        e.commit();
        zapisz(c, "=== KONIEC TESTU ===");
        Rejestrator r = rej;
        if (r != null) r.testowy(false);
        Jazda.stopJesliNiepotrzebna(c);
    }

    /** Krok 2 i 4: kierowca stuknął „Gaszę auto”. */
    static void gasze(Context c, boolean proba) {
        SharedPreferences.Editor e = Motyw.prefs(c).edit();
        for (String k : PO_ZGASZENIU) e.remove(k);
        e.putLong(P_T0, System.currentTimeMillis()).putLong(P_SEN0, sen()).putLong(P_EL0, SystemClock.elapsedRealtime())
                .putBoolean(P_PROBA, proba).commit();
        ostatniaProba = 0;
        zapisz(c, "▶ " + (proba ? "KROK 4: kierowca gasi auto, X5 schowany – po starcie radia X5 spróbuje się pokazać sam"
                : "KROK 2: kierowca gasi auto, X5 zostaje na ekranie") + ". " + opisCzasu());
        final Context a = c.getApplicationContext();
        new Thread(() -> zapiszWlasciwosci(a), "moz-prop").start();
    }

    /** Czy radio spało (albo uruchomiło się od nowa) od „Gaszę auto”. */
    static boolean spalo(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        if (p.getLong(P_T0, 0) == 0) return false;
        if (SystemClock.elapsedRealtime() < p.getLong(P_EL0, 0)) return true;              // pełny restart
        return sen() - p.getLong(P_SEN0, sen()) > 15_000;
    }

    /** Kierowca stuknął „Już odpaliłem”, a X5 nie zauważył zaśnięcia radia. */
    static void juzOdpalilem(Context c) {
        zapisz(c, "KIEROWCA: „Już odpaliłem” – X5 sam nie zauważył, że radio gasło; " + opisCzasu());
        obudzono(c, "kierowca stuknął „Już odpaliłem” (żaden sygnał nie przyszedł)");
    }

    private static synchronized void obudzono(Context c, String jak) {
        SharedPreferences p = Motyw.prefs(c);
        if (p.getLong(P_WAKE, 0) > 0 || p.getLong(P_T0, 0) == 0) return;
        long t = System.currentTimeMillis();
        boolean restart = SystemClock.elapsedRealtime() < p.getLong(P_EL0, 0);
        long spal = restart ? -1 : sen() - p.getLong(P_SEN0, sen());
        p.edit().putLong(P_WAKE, t).putString(P_WAKE_JAK, jak).putLong(P_SPAL, spal).putBoolean(P_RESTART, restart).commit();
        zapisz(c, "★ RADIO WSTAŁO – rozpoznane po: " + jak + "; " + (restart ? "radio uruchomiło się od nowa (pełny restart)" : "radio spało " + sek(spal))
                + "; od „Gaszę auto” minęło " + sek(t - p.getLong(P_T0, t)) + "; na ekranie: " + Klawisze.naEkranie + "; " + opisCzasu());
        final Context a = c.getApplicationContext();
        if (p.getBoolean(P_PROBA, false)) H.post(() -> pokazX5(a, 0));
        H.postDelayed(() -> new Thread(() -> porownajWlasciwosci(a), "moz-prop").start(), 8000);
    }

    // ------------------------------------------------------------------ krok 4: X5 sam się pokazuje po starcie radia
    private static final long[] PROBY = { 0, 2000, 5000, 10_000, 20_000, 40_000 };
    static volatile long ostatniaProba = 0;
    static volatile int ostatniaProbaNr = 0;

    private static void pokazX5(Context c, int nr) {
        SharedPreferences p = Motyw.prefs(c);
        if (!trwa(c) || !p.getBoolean(P_PROBA, false) || p.getLong(P_POKAZ, 0) > 0 || Glowna.widoczna) return;
        long wake = p.getLong(P_WAKE, System.currentTimeMillis());
        zapisz(c, "PRÓBA " + (nr + 1) + ": X5 próbuje się pokazać – " + sek(System.currentTimeMillis() - wake) + " od startu radia, na ekranie teraz: " + Klawisze.naEkranie);
        ostatniaProba = System.currentTimeMillis();
        ostatniaProbaNr = nr + 1;
        otworzX5(c, "PRÓBA " + (nr + 1));
        if (nr + 1 < PROBY.length) H.postDelayed(() -> pokazX5(c, nr + 1), PROBY[nr + 1] - PROBY[nr]);
        else H.postDelayed(() -> { if (p.getLong(P_POKAZ, 0) == 0) zapisz(c, "KROK 4: po 6 próbach X5 nie pokazał się sam"); }, 5000);
    }

    /** Otwiera X5 z tła (z usługi albo schowanej aktywności) – tak jak miałoby to działać po odpaleniu auta. */
    static void otworzX5(Context c, String kto) {
        try {
            c.getApplicationContext().startActivity(new Intent(c.getApplicationContext(), Glowna.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Throwable t) { zapisz(c, kto + ": błąd " + t); }
    }

    /** Glowna.onResume – X5 jest na ekranie. */
    static void x5Widoczny(Context c) {
        if (!trwa(c)) return;
        SharedPreferences p = Motyw.prefs(c);
        if (p.getLong(P_T0, 0) == 0) return;
        if (p.getLong(P_WAKE, 0) == 0 && spalo(c)) obudzono(c, "X5 znów na ekranie (bez sygnału z radia)");
        long wake = p.getLong(P_WAKE, 0);
        if (wake == 0 || p.getLong(P_POKAZ, 0) > 0) return;
        long t = System.currentTimeMillis();
        String pierwsze = p.getString(P_PIERWSZE, "");
        String jak;
        if (ostatniaProba > 0 && t - ostatniaProba < 3000) jak = "pokazał się po próbie " + ostatniaProbaNr;
        else if (pierwsze.isEmpty() || pierwsze.startsWith(c.getPackageName())) jak = p.getBoolean(P_PROBA, false) ? "pokazał się sam (radio go przywróciło)" : "radio samo przywróciło X5";
        else jak = "przed nim na ekranie było: " + pierwsze + " – X5 otwarty ręcznie albo przez radio";
        p.edit().putLong(P_POKAZ, t).putString(P_POKAZ_JAK, jak).commit();
        zapisz(c, "★ X5 NA EKRANIE po " + sek(t - wake) + " od startu radia – " + jak);
    }

    // ------------------------------------------------------------------ zdarzenia (z usługi Jazda, Klawisze, Start)
    static void sygnal(Context c, String akcja) {
        zdarzenie(c, "SYGNAŁ: " + akcja);
        if (!trwa(c)) return;
        SharedPreferences p = Motyw.prefs(c);
        long t0 = p.getLong(P_T0, 0), t = System.currentTimeMillis();
        if (t0 == 0 || t < t0) return;
        if (Intent.ACTION_SCREEN_OFF.equals(akcja)) { if (p.getLong(P_OFF, 0) == 0) p.edit().putLong(P_OFF, t).apply(); return; }
        boolean budzi = akcja.contains("WAKEUP") || akcja.contains("ACC_ON") || akcja.contains("BOOT")
                || (Intent.ACTION_SCREEN_ON.equals(akcja) && p.getLong(P_OFF, 0) > 0);
        if (p.getLong(P_WAKE, 0) == 0 && (budzi || spalo(c))) obudzono(c, "sygnał " + krotko(akcja));
        po(c, krotko(akcja));
    }

    /** Zapamiętuje, co przyszło w pierwszych 2 minutach po starcie radia (do wyniku na ekranie). */
    private static void po(Context c, String co) {
        SharedPreferences p = Motyw.prefs(c);
        long wake = p.getLong(P_WAKE, 0), t = System.currentTimeMillis();
        if (wake == 0 || t - wake > 120_000) return;
        String s = p.getString(P_SYGNALY, "");
        if (s.length() < 1500) p.edit().putString(P_SYGNALY, s + co + " (" + sek(t - wake) + ")\n").apply();
    }

    static void okno(Context c, String pkg, String cls) {
        zdarzenie(c, "NA EKRANIE: " + pkg + (cls == null ? "" : " / " + cls));
        if (!trwa(c)) return;
        SharedPreferences p = Motyw.prefs(c);
        if (p.getLong(P_T0, 0) == 0) return;
        if (p.getLong(P_WAKE, 0) == 0 && spalo(c)) obudzono(c, "okno na ekranie: " + pkg);
        long wake = p.getLong(P_WAKE, 0);
        if (wake > 0 && !p.contains(P_PIERWSZE)) p.edit().putString(P_PIERWSZE, pkg + " (" + sek(System.currentTimeMillis() - wake) + ")").commit();
    }

    static void gps(Context c, Location l) {
        if (!trwa(c)) return;
        SharedPreferences p = Motyw.prefs(c);
        long wake = p.getLong(P_WAKE, 0), t = System.currentTimeMillis();
        if (wake == 0 || p.getLong(P_GPS, 0) > 0) return;
        long roznica = (t - l.getTime()) / 1000;
        p.edit().putLong(P_GPS, t).putLong(P_ZEGAR, roznica).apply();
        zapisz(c, "GPS złapany " + sek(t - wake) + " od startu radia; zegar radia " + (Math.abs(roznica) <= 2 ? "zgadza się z GPS"
                : "różni się od GPS o " + roznica + " s"));
    }

    /** Co sekundę w czasie testu (usługa Jazda): obudzenie bez żadnego sygnału, Wi-Fi i internet po starcie. */
    private static void tikTestu(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        if (p.getLong(P_T0, 0) == 0) return;
        if (p.getLong(P_WAKE, 0) == 0 && spalo(c)) obudzono(c, "czas snu (żaden sygnał nie przyszedł)");
        long wake = p.getLong(P_WAKE, 0), t = System.currentTimeMillis();
        if (wake == 0 || t - wake > 300_000) return;
        int net = StatusIkony.internet(c);
        if (net >= 1 && p.getLong(P_WIFI, 0) == 0) { p.edit().putLong(P_WIFI, t).apply(); zapisz(c, "Wi-Fi połączone " + sek(t - wake) + " od startu radia"); }
        if (net == 2 && p.getLong(P_NET, 0) == 0) { p.edit().putLong(P_NET, t).apply(); zapisz(c, "Internet działa " + sek(t - wake) + " od startu radia"); }
    }

    // ------------------------------------------------------------------ dziennik
    static final class Zdarzenie {
        final long t; final String opis;
        Zdarzenie(long t, String opis) { this.t = t; this.opis = opis; }
    }
    private static final ArrayList<Zdarzenie> ZDARZENIA = new ArrayList<>();
    private static final Object PLIK = new Object();

    static File plik(Context c) { return new File(c.getFilesDir(), "mozliwosci.txt"); }

    static void zdarzenie(Context c, String opis) {
        synchronized (ZDARZENIA) {
            ZDARZENIA.add(new Zdarzenie(System.currentTimeMillis(), opis));
            if (ZDARZENIA.size() > 600) ZDARZENIA.subList(0, 200).clear();
        }
        if (trwa(c)) zapisz(c, opis);
    }

    static List<Zdarzenie> zdarzeniaOd(long od) {
        List<Zdarzenie> w = new ArrayList<>();
        synchronized (ZDARZENIA) { for (Zdarzenie z : ZDARZENIA) if (z.t >= od) w.add(z); }
        return w;
    }

    static void zapisz(Context c, String s) {
        String l = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()) + "  " + s + "\n";
        synchronized (PLIK) {
            File f = plik(c);
            if (f.length() > 700_000) return;
            try (FileWriter w = new FileWriter(f, true)) { w.write(l); } catch (Throwable ignored) { }
        }
    }

    static String dziennik(Context c) {
        StringBuilder s = new StringBuilder();
        synchronized (PLIK) {
            try (BufferedReader r = new BufferedReader(new FileReader(plik(c)))) { for (String l; (l = r.readLine()) != null; ) s.append(l).append('\n'); }
            catch (Throwable ignored) { }
        }
        return s.toString();
    }

    /** Krótka nazwa akcji do ekranu: „imotor.intent.action.WAKEUP_FINISHED” → „WAKEUP_FINISHED (imotor)”. */
    static String krotko(String akcja) {
        if (akcja == null) return "?";
        int i = akcja.lastIndexOf('.');
        String k = i >= 0 ? akcja.substring(i + 1) : akcja;
        String z = akcja.startsWith("android.") ? "" : akcja.split("\\.").length > 1 ? " (" + akcja.split("\\.")[akcja.startsWith("com.") ? 1 : 0] + ")" : "";
        return k + z;
    }

    // ------------------------------------------------------------------ właściwości systemu (getprop) – przed i po
    static Map<String, String> wlasciwosci() {
        Map<String, String> m = new TreeMap<>();
        for (String l : Raport.wykonaj("getprop").split("\n")) {
            int a = l.indexOf("]: [");
            if (!l.startsWith("[") || a < 0 || !l.endsWith("]")) continue;
            String k = l.substring(1, a), v = l.substring(a + 4, l.length() - 1);
            if (Diagnostyka.wrazliwe(k)) continue;
            m.put(k, v);
        }
        return m;
    }

    private static void zapiszWlasciwosci(Context c) {
        Map<String, String> m = wlasciwosci();
        synchronized (PRZED) { PRZED.clear(); PRZED.putAll(m); }
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "mozliwosci-prop.txt"))) {
            for (Map.Entry<String, String> e : m.entrySet()) w.write(e.getKey() + "=" + e.getValue() + "\n");
        } catch (Throwable ignored) { }
    }

    private static void porownajWlasciwosci(Context c) {
        Map<String, String> przed = new TreeMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "mozliwosci-prop.txt")))) {
            for (String l; (l = r.readLine()) != null; ) { int i = l.indexOf('='); if (i > 0) przed.put(l.substring(0, i), l.substring(i + 1)); }
        } catch (Throwable ignored) { }
        List<String> zm = roznice(przed, wlasciwosci());
        zapisz(c, "WŁAŚCIWOŚCI SYSTEMU zmienione od „Gaszę auto”: " + (zm.isEmpty() ? "żadna" : zm.size()));
        for (int i = 0; i < Math.min(80, zm.size()); i++) zapisz(c, "   " + zm.get(i));
    }

    private static List<String> roznice(Map<String, String> a, Map<String, String> b) {
        List<String> w = new ArrayList<>();
        if (a.isEmpty() || b.isEmpty()) return w;
        for (Map.Entry<String, String> e : b.entrySet()) {
            String s = a.get(e.getKey());
            if (s == null) w.add("właściwość " + e.getKey() + ": nowa = " + skroc(e.getValue()));
            else if (!s.equals(e.getValue())) w.add("właściwość " + e.getKey() + ": " + skroc(s) + " → " + skroc(e.getValue()));
        }
        for (String k : a.keySet()) if (!b.containsKey(k)) w.add("właściwość " + k + ": zniknęła");
        return w;
    }

    private static String skroc(String s) { return s.length() > 50 ? s.substring(0, 50) + "…" : s; }

    // ------------------------------------------------------------------ kroki 5–6: jedna czynność w aucie (wsteczny, światła…)
    private static final Map<String, String> PRZED = new HashMap<>();
    private static volatile long akcjaOd = 0;

    interface Gotowe { void wynik(String krotko, List<String> wszystko); }

    /** Kierowca widzi polecenie – od teraz zbieramy, co się zmieni. */
    static void akcjaStart(Context c, String nazwa) {
        akcjaOd = System.currentTimeMillis();
        zapisz(c, "▶ CZYNNOŚĆ: " + nazwa + " – czekam, aż kierowca to zrobi");
        new Thread(() -> { Map<String, String> m = wlasciwosci(); synchronized (PRZED) { PRZED.clear(); PRZED.putAll(m); } }, "moz-prop").start();
    }

    /** Kierowca stuknął „Zrobione” i minęły 4 s: co radio zauważyło. */
    static void akcjaKoniec(Context c, String nazwa, Gotowe g) {
        final long od = akcjaOd;
        final String my = c.getPackageName();
        new Thread(() -> {
            Map<String, String> przed;
            synchronized (PRZED) { przed = new HashMap<>(PRZED); }
            List<String> w = new ArrayList<>();
            Set<String> krotkie = new LinkedHashSet<>();
            for (Zdarzenie z : zdarzeniaOd(od)) {
                if (z.opis.startsWith("NA EKRANIE: " + my)) continue;
                w.add(z.opis);
                krotkie.add(naEkran(z.opis));
            }
            for (String r : roznice(przed, wlasciwosci())) { w.add(r); krotkie.add(naEkran(r)); }
            zapisz(c, "◀ CZYNNOŚĆ: " + nazwa + " – radio zauważyło: " + (w.isEmpty() ? "nic" : w.size() + " zmian"));
            for (String s : w) zapisz(c, "   " + s);
            StringBuilder k = new StringBuilder();
            int n = 0;
            for (String s : krotkie) { if (n == 2) break; if (k.length() > 0) k.append(", "); k.append(s); n++; }
            if (krotkie.size() > 2) k.append(" (+").append(krotkie.size() - 2).append(')');
            String wynik = k.toString();
            H.post(() -> g.wynik(wynik, w));
        }, "moz-akcja").start();
    }

    /** Zdarzenie z dziennika → krótko, po polsku, na ekran testu. */
    static String naEkran(String z) {
        if (z.startsWith("SYGNAŁ: ")) return "sygnał " + krotko(z.substring(8));
        if (z.startsWith("KOMUNIKAT: ")) { String a = z.substring(11); int i = a.indexOf(' '); return "komunikat " + krotko(i > 0 ? a.substring(0, i) : a); }
        if (z.startsWith("USTAWIENIE: ")) {
            String a = z.substring(12);
            int i = a.indexOf("  [");
            if (i > 0) a = a.substring(0, i);
            return "ustawienie " + (a.length() > 34 ? a.substring(0, 34) + "…" : a);
        }
        if (z.startsWith("NA EKRANIE: ")) { String a = z.substring(12); int i = a.indexOf(' '); return "otworzyło się " + (i > 0 ? a.substring(0, i) : a); }
        if (z.startsWith("właściwość ")) { String a = z.substring(11); int i = a.indexOf(':'); return "właściwość " + (i > 0 ? a.substring(0, i) : a); }
        return z.length() > 40 ? z.substring(0, 40) + "…" : z;
    }

    // ------------------------------------------------------------------ krok 1: sprawdzenie bez dotykania
    static final class Wynik {
        final String nazwa, opis; final int stan;   // 1 = tak, 0 = nie, -1 = nie wiadomo
        Wynik(String nazwa, int stan, String opis) { this.nazwa = nazwa; this.stan = stan; this.opis = opis; }
        String raport() { return (stan == 1 ? "TAK" : stan == 0 ? "NIE" : "NIE WIEM") + " – " + opis; }
    }

    /** Ostatnie sprawdzenie (pełny opis do raportu). */
    static volatile String tekstAuto = "";

    /** Sprawdza bez niczego zmieniać (do 10 s – czeka na Bluetooth i moduł auta). Wołać w osobnym wątku. */
    static List<Wynik> sprawdz(Context c, Diagnostyka.Log log) {
        List<Wynik> w = new ArrayList<>();
        StringBuilder s = new StringBuilder("\n=== MOŻLIWOŚCI RADIA (od 1.11.1) ===\n");
        PackageManager pm = c.getPackageManager();
        ContentResolver cr = c.getContentResolver();

        log.dopisz("Ekran główny…");
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo dom = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        String domyslny = dom == null || dom.activityInfo == null ? "brak" : dom.activityInfo.packageName;
        boolean rola = false;
        if (Build.VERSION.SDK_INT >= 29) try { rola = ((android.app.role.RoleManager) c.getSystemService(Context.ROLE_SERVICE)).isRoleAvailable(android.app.role.RoleManager.ROLE_HOME); }
        catch (Throwable ignored) { }
        s.append("Ekran główny teraz: ").append(domyslny).append(", rola HOME dostępna: ").append(rola).append('\n');
        for (ResolveInfo r : pm.queryIntentActivities(home, 0)) s.append("  kandydat: ").append(r.activityInfo.packageName).append('/').append(r.activityInfo.name).append('\n');
        w.add(new Wynik("Ekran główny", rola ? 1 : 0, rola ? "radio pozwala wybrać inny ekran główny" : "radio nie pozwala zmienić ekranu głównego"));

        boolean nak = Settings.canDrawOverlays(c);
        s.append("Nakładka (wyświetlanie nad innymi): ").append(nak).append('\n');
        w.add(new Wynik("Pokazywanie się z tła", nak ? 1 : 0, nak ? "X5 ma zgodę „Wyświetlanie nad innymi”" : "brak zgody „Wyświetlanie nad innymi”"));

        long sp = sen(), el = SystemClock.elapsedRealtime();
        s.append(opisCzasu()).append('\n');
        long st = Motyw.prefs(c).getLong("start_radia", 0);
        s.append("Ostatni sygnał startu (odbiornik w manifeście): ").append(st == 0 ? "nigdy" : new Date(st) + " – " + Motyw.prefs(c).getString("start_akcja", "")).append('\n');
        w.add(new Wynik("Usypianie radia", sp > 60_000 ? 1 : -1, sp > 60_000 ? "usypia – włączone " + sek(el) + ", spało " + sek(sp)
                : "nie spało od włączenia (" + sek(el) + ")"));

        boolean bateria = false;
        try { bateria = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName()); } catch (Throwable ignored) { }
        s.append("Usługa w tle (Jazda) działa: ").append(Jazda.dziala).append(", bez oszczędzania baterii: ").append(bateria).append('\n');
        w.add(new Wynik("X5 w tle", Jazda.dziala ? 1 : 0, (Jazda.dziala ? "usługa X5 działa" : "usługa X5 nie działa") + (bateria ? ", bez oszczędzania" : ", system może ją uśpić")));

        int net = StatusIkony.internet(c);
        s.append("Internet: ").append(net == 2 ? "jest" : net == 1 ? "Wi-Fi bez internetu" : "brak Wi-Fi").append('\n');
        w.add(new Wynik("Internet z iPhone'a", net == 2 ? 1 : 0, net == 2 ? "jest – przez Wi-Fi (Hotspot)" : net == 1 ? "Wi-Fi jest, ale bez internetu" : "brak – radio nie jest w Wi-Fi"));

        log.dopisz("Bluetooth…");
        int pan = bluetooth(c, s);
        w.add(new Wynik("Internet przez Bluetooth", pan, pan == 1 ? "radio umie brać internet przez Bluetooth (PAN)" : pan == 0 ? "radio nie ma tej funkcji (PAN)" : "nie dało się sprawdzić"));

        log.dopisz("Moduł auta…");
        String poj = pojazd(c);
        s.append("Moduł auta (com.clw.vehicleinfos): ").append(poj).append('\n');
        w.add(new Wynik("Moduł auta (CAN)", poj.startsWith("TAK") ? 1 : poj.startsWith("NIE") ? 0 : -1,
                poj.startsWith("TAK") ? "odpowiada – da się z nim rozmawiać" : poj.startsWith("NIE") ? "nie wpuszcza X5" : "nie odpowiedział w 3 s"));

        boolean pisze = Settings.System.canWrite(c);
        int jas = -1, tryb = -1;
        try { jas = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1); tryb = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, -1); } catch (Throwable ignored) { }
        s.append("Jasność: ").append(jas).append(" (tryb ").append(tryb == 1 ? "automatyczny" : tryb == 0 ? "ręczny" : "?").append("), X5 może zmieniać: ").append(pisze).append('\n');
        File[] pod = new File("/sys/class/backlight").listFiles();
        if (pod != null) for (File f : pod) s.append("  podświetlenie ").append(f.getName()).append(": ").append(Raport.czytaj(f.getPath() + "/brightness").trim())
                .append(" / ").append(Raport.czytaj(f.getPath() + "/max_brightness").trim()).append('\n');
        w.add(new Wynik("Jasność ekranu", pisze ? 1 : 0, (pisze ? "X5 może ją zmieniać" : "X5 nie ma zgody na zmianę") + (jas >= 0 ? " – teraz " + jas : "")));

        String zeg = zegar(c);
        s.append("Zegar radia a GPS: ").append(zeg).append('\n');
        w.add(new Wynik("Zegar radia", zeg.startsWith("zgadza") ? 1 : zeg.startsWith("różni") ? 0 : -1, zeg));

        boolean kam = pm.getLaunchIntentForPackage("com.imotor.backcar") != null;
        boolean kamPak = zainstalowana(pm, "com.imotor.backcar");
        s.append("Kamera cofania (com.imotor.backcar): ").append(kamPak ? "zainstalowana" : "brak").append(kam ? ", ma ikonę" : "").append('\n');
        w.add(new Wynik("Kamera cofania", kamPak ? 1 : 0, kamPak ? "aplikacja kamery jest w radiu" : "brak aplikacji kamery"));

        s.append("Sygnały w czasie działania X5 (od ostatniego startu procesu):\n");
        for (Zdarzenie z : zdarzeniaOd(0)) if (z.opis.startsWith("SYGNAŁ")) s.append("  ").append(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date(z.t))).append(' ').append(z.opis).append('\n');
        s.append("PODSUMOWANIE:\n");
        for (Wynik x : w) s.append("  ").append(x.nazwa).append(": ").append(x.raport()).append('\n');
        tekstAuto = s.toString();
        return w;
    }

    private static boolean zainstalowana(PackageManager pm, String pkg) {
        try { pm.getPackageInfo(pkg, 0); return true; } catch (Throwable t) { return false; }
    }

    /** Profil PAN (internet przez Bluetooth) i stan profili, przez które łączy się iPhone. 1 = jest PAN, 0 = nie ma, -1 = nie wiadomo. */
    private static int bluetooth(Context c, StringBuilder s) {
        BluetoothAdapter a;
        try { a = BluetoothAdapter.getDefaultAdapter(); } catch (Throwable t) { a = null; }
        if (a == null) { s.append("Bluetooth: brak\n"); return -1; }
        final BluetoothAdapter ad = a;
        String[][] profile = { { "1", "słuchawka (HFP)" }, { "2", "muzyka A2DP" }, { "5", "internet PAN" }, { "11", "muzyka z telefonu (A2DP sink)" },
                { "12", "sterowanie muzyką (AVRCP)" }, { "16", "telefon (HFP client)" }, { "17", "kontakty (PBAP client)" }, { "18", "SMS (MAP client)" } };
        try {
            s.append("Bluetooth włączony: ").append(ad.isEnabled()).append('\n');
            for (String[] p : profile) {
                int st = ad.getProfileConnectionState(Integer.parseInt(p[0]));
                s.append("  profil ").append(p[0]).append(' ').append(p[1]).append(": ").append(st == 2 ? "połączony" : st == 1 ? "łączy się" : st == 0 ? "rozłączony" : String.valueOf(st)).append('\n');
            }
        } catch (Throwable t) { s.append("Bluetooth: ").append(t).append('\n'); }
        final CountDownLatch l = new CountDownLatch(1);
        final boolean[] jest = { false };
        boolean ruszyl;
        try {
            ruszyl = ad.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int p, BluetoothProfile prof) {
                    jest[0] = true;
                    try { ad.closeProfileProxy(p, prof); } catch (Throwable ignored) { }
                    l.countDown();
                }
                @Override public void onServiceDisconnected(int p) { }
            }, 5);
        } catch (Throwable t) { s.append("PAN: ").append(t).append('\n'); return -1; }
        if (ruszyl) try { l.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        s.append("Profil PAN: ").append(!ruszyl ? "system odmówił" : jest[0] ? "dostępny" : "brak odpowiedzi w 3 s").append('\n');
        return jest[0] ? 1 : ruszyl ? -1 : 0;
    }

    /** Usługa modułu auta (CAN) – tylko połączenie i nazwa interfejsu, nic nie wysyłamy. */
    private static String pojazd(Context c) {
        Intent i = new Intent("imotor.intent.action.VEHICLE_SERVICE").setPackage("com.clw.vehicleinfos");
        final CountDownLatch l = new CountDownLatch(1);
        final String[] w = { null };
        ServiceConnection sc = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, IBinder b) {
                try { w[0] = n.getClassName() + ", interfejs: " + (b == null ? "brak" : b.getInterfaceDescriptor()); } catch (Throwable t) { w[0] = n.getClassName() + ", interfejs: " + t.getClass().getSimpleName(); }
                l.countDown();
            }
            @Override public void onServiceDisconnected(ComponentName n) { }
        };
        boolean ok;
        try { ok = c.getApplicationContext().bindService(i, sc, Context.BIND_AUTO_CREATE); }
        catch (Throwable t) { return "NIE – " + t.getClass().getSimpleName() + ": " + t.getMessage(); }
        if (!ok) { try { c.getApplicationContext().unbindService(sc); } catch (Throwable ignored) { } return "NIE – nie da się połączyć"; }
        try { l.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        try { c.getApplicationContext().unbindService(sc); } catch (Throwable ignored) { }
        return w[0] == null ? "? – brak odpowiedzi w 3 s" : "TAK – " + w[0];
    }

    /** Zegar radia a czas z satelitów (ostatni świeży fix GPS). */
    private static String zegar(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return "nie wiem – brak zgody na lokalizację";
        try {
            Location l = ((LocationManager) c.getSystemService(Context.LOCATION_SERVICE)).getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l == null) return "nie wiem – GPS jeszcze nic nie złapał";
            long wiek = SystemClock.elapsedRealtime() - l.getElapsedRealtimeNanos() / 1_000_000;
            if (wiek > 120_000 || wiek < 0) return "nie wiem – GPS nie łapie od " + sek(Math.max(0, wiek));
            long r = (System.currentTimeMillis() - wiek - l.getTime()) / 1000;
            return Math.abs(r) <= 3 ? "zgadza się z GPS" : "różni się od GPS o " + (Math.abs(r) < 120 ? r + " s" : (r / 60) + " min");
        } catch (Throwable t) { return "nie wiem – " + t.getClass().getSimpleName(); }
    }

    // ------------------------------------------------------------------ raport
    /** Wynik po zgaszeniu i odpaleniu (kroki 2 i 4) – linie na ekran i do raportu. */
    static List<String[]> wynikBudzenia(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        List<String[]> w = new ArrayList<>();
        long wake = p.getLong(P_WAKE, 0);
        if (wake == 0) { w.add(new String[] { "Radio", "nie zasnęło – X5 nie zauważył zgaszenia" }); return w; }
        long spal = p.getLong(P_SPAL, -1);
        w.add(new String[] { "Radio", p.getBoolean(P_RESTART, false) ? "uruchomiło się od nowa (pełny restart)"
                : spal < 15_000 ? "nie zasnęło – najwyżej zgasł ekran" : "spało " + sek(spal) + " – nie wyłączało się" });
        w.add(new String[] { "Start rozpoznany", "po: " + p.getString(P_WAKE_JAK, "?") });
        String syg = p.getString(P_SYGNALY, "").trim();
        w.add(new String[] { "Sygnały po starcie", syg.isEmpty() ? "żaden" : syg.replace("\n", "  ·  ") });
        long pok = p.getLong(P_POKAZ, 0);
        w.add(new String[] { "X5 na ekranie", pok == 0 ? "jeszcze nie" : "po " + sek(pok - wake) + " – " + p.getString(P_POKAZ_JAK, "") });
        StringBuilder okna = new StringBuilder();
        int n = 0;
        for (Zdarzenie z : zdarzeniaOd(wake - 1000)) {
            if (!z.opis.startsWith("NA EKRANIE: ") || n >= 6) continue;
            String pk = z.opis.substring(12);
            int sp = pk.indexOf(' ');
            if (sp > 0) pk = pk.substring(0, sp);
            pk = pk.equals(c.getPackageName()) ? "X5" : pk.substring(pk.lastIndexOf('.') + 1);
            okna.append(n++ == 0 ? "" : "  →  ").append(pk).append(" (").append(sek(z.t - wake)).append(')');
        }
        String pierw = p.getString(P_PIERWSZE, "");
        if (okna.length() > 0) w.add(new String[] { "Okna po starcie", okna.toString() });
        else if (!pierw.isEmpty()) w.add(new String[] { "Pierwsze okno", pierw });
        long gps = p.getLong(P_GPS, 0), wifi = p.getLong(P_WIFI, 0), net = p.getLong(P_NET, 0), bt = p.getLong(P_BT, 0);
        w.add(new String[] { "GPS", gps == 0 ? "jeszcze nie złapał" : "po " + sek(gps - wake) + (Math.abs(p.getLong(P_ZEGAR, 0)) > 2 ? " – zegar radia różnił się o " + p.getLong(P_ZEGAR, 0) + " s" : "") });
        w.add(new String[] { "Telefon i internet", "Bluetooth " + (bt == 0 ? "–" : "po " + sek(bt - wake)) + "  ·  Wi-Fi " + (wifi == 0 ? "jeszcze nie" : "po " + sek(wifi - wake))
                + "  ·  internet " + (net == 0 ? "jeszcze nie" : "po " + sek(net - wake)) });
        return w;
    }

    /** Pełny raport testu: sprawdzenie automatyczne i cały dziennik. */
    static String raport(Context c) {
        // sprawdzenie automatyczne (krok 1) jest w dzienniku – przetrwa nawet restart radia
        return "\n=== DZIENNIK TESTU MOŻLIWOŚCI (z usługi w tle, także w czasie snu radia) ===\n" + dziennik(c);
    }

    // ------------------------------------------------------------------ nagrywanie (w usłudze Jazda)
    /** Lista akcji z aplikacji producenta do nasłuchu – zapisana w pliku, bo po restarcie radia lista w pamięci jest pusta. */
    static void zapiszAkcje(Context c) {
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "mozliwosci-akcje.txt"))) {
            synchronized (Raport.AKCJE_PRODUCENTA) { for (String a : Raport.AKCJE_PRODUCENTA) w.write(a + "\n"); }
        } catch (Throwable ignored) { }
        Rejestrator r = rej;
        if (r != null) H.post(() -> r.testowy(true));
    }

    /** Przegląda aplikacje producenta (bez otwierania) i zbiera akcje, które wysyłają i odbierają. Kilkanaście sekund. */
    static void zbierzAkcje(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            for (PackageInfo pi : pm.getInstalledPackages(0)) {
                String n = pi.packageName;
                if (n.startsWith("com.google.") || n.startsWith("com.android.vending") || n.startsWith("com.android.providers.") || n.equals("android")
                        || n.startsWith("com.android.overlay") || n.startsWith("android.") || n.equals(c.getPackageName())) continue;
                synchronized (Raport.AKCJE_PRODUCENTA) { Raport.manifest(c, n); }
            }
        } catch (Throwable ignored) { }
        zapiszAkcje(c);
    }

    private static Set<String> akcjeZPliku(Context c) {
        Set<String> w = new LinkedHashSet<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "mozliwosci-akcje.txt")))) {
            for (String l; (l = r.readLine()) != null; ) if (!l.trim().isEmpty()) w.add(l.trim());
        } catch (Throwable ignored) { }
        synchronized (Raport.AKCJE_PRODUCENTA) { w.addAll(Raport.AKCJE_PRODUCENTA); }
        return w;
    }

    static String wartosc(String klucz, Object v) {
        if (v == null) return "null";
        if (Diagnostyka.wrazliwe(klucz) || v instanceof BluetoothDevice) return "(ukryte)";
        if (v instanceof String || v instanceof Number || v instanceof Boolean) {
            String s = String.valueOf(v);
            if (s.matches(".*([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}.*")) return "(ukryte)";
            return s.length() > 60 ? s.substring(0, 60) + "…" : s;
        }
        return "(" + v.getClass().getSimpleName() + ")";
    }

    /** Nagrywa w usłudze Jazda: zawsze – budzenie i ekran; w czasie testu – wszystko inne. */
    static final class Rejestrator {
        private final Context c;
        private final Handler h = new Handler(Looper.getMainLooper());
        private BroadcastReceiver staly, testowy;
        private ContentObserver ustawienia;
        private final Map<String, Long> ostatnio = new HashMap<>();
        private final Map<String, Integer> pominiete = new HashMap<>();

        Rejestrator(Context c) { this.c = c; }

        void start() {
            rej = this;
            IntentFilter f = new IntentFilter();
            for (String a : STALE) f.addAction(a);
            staly = new BroadcastReceiver() { @Override public void onReceive(Context cx, Intent i) { if (i.getAction() != null) sygnal(cx, i.getAction()); } };
            zarejestruj(staly, f);
            if (trwa(c)) {
                zapisz(c, "Usługa X5 w tle (Jazda) uruchomiona – " + opisCzasu());
                testowy(true);
            }
            h.post(tik);
        }

        void stop() {
            h.removeCallbacksAndMessages(null);
            testowy(false);
            try { if (staly != null) c.unregisterReceiver(staly); } catch (Throwable ignored) { }
            staly = null;
            if (rej == this) rej = null;
        }

        private void zarejestruj(BroadcastReceiver r, IntentFilter f) {
            try {
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, Context.RECEIVER_EXPORTED); else c.registerReceiver(r, f);
            } catch (Throwable t) { zapisz(c, "Nasłuch: błąd " + t); }
        }

        void testowy(boolean wl) {
            try { if (testowy != null) c.unregisterReceiver(testowy); } catch (Throwable ignored) { }
            testowy = null;
            try { if (ustawienia != null) c.getContentResolver().unregisterContentObserver(ustawienia); } catch (Throwable ignored) { }
            ustawienia = null;
            if (!wl) return;
            IntentFilter f = new IntentFilter();
            Set<String> stale = new java.util.HashSet<>(java.util.Arrays.asList(STALE));
            int n = 0;
            for (String a : TESTOWE) { f.addAction(a); n++; }
            for (String a : akcjeZPliku(c)) { if (stale.contains(a) || n++ > 900) continue; f.addAction(a); }
            testowy = new BroadcastReceiver() { @Override public void onReceive(Context cx, Intent i) { komunikat(cx, i); } };
            zarejestruj(testowy, f);
            ustawienia = new ContentObserver(h) { @Override public void onChange(boolean sam, Uri u) { ustawienie(u); } };
            try {
                ContentResolver cr = c.getContentResolver();
                cr.registerContentObserver(Settings.System.CONTENT_URI, true, ustawienia);
                cr.registerContentObserver(Settings.Global.CONTENT_URI, true, ustawienia);
                cr.registerContentObserver(Settings.Secure.CONTENT_URI, true, ustawienia);
            } catch (Throwable t) { zapisz(c, "Ustawienia: nie da się obserwować – " + t); }
            zapisz(c, "Nasłuchuję " + f.countActions() + " rodzajów komunikatów (zawsze: " + STALE.length + "), zmian ustawień, okien na ekranie i GPS");
        }

        /** Ta sama akcja częściej niż co 1,5 s – zapisujemy raz i liczymy powtórki. */
        private boolean zaCzesto(String klucz) {
            long t = System.currentTimeMillis();
            Long o = ostatnio.get(klucz);
            if (o != null && t - o < 1500) { pominiete.put(klucz, (pominiete.containsKey(klucz) ? pominiete.get(klucz) : 0) + 1); return true; }
            ostatnio.put(klucz, t);
            return false;
        }

        private String powtorki(String klucz) {
            Integer p = pominiete.remove(klucz);
            return p == null ? "" : "  (+" + p + " takich samych wcześniej)";
        }

        private void komunikat(Context cx, Intent i) {
            String a = i.getAction();
            if (a == null || zaCzesto(a)) return;
            StringBuilder s = new StringBuilder("KOMUNIKAT: ").append(a);
            Bundle e = null;
            try { e = i.getExtras(); } catch (Throwable ignored) { }
            if (e != null && !e.isEmpty()) {
                s.append("  {");
                for (String k : e.keySet()) {
                    Object v;
                    try { v = e.get(k); } catch (Throwable t) { v = "?"; }
                    s.append(k).append('=').append(wartosc(k, v)).append("; ");
                }
                s.append('}');
            }
            zdarzenie(cx, s.append(powtorki(a)).toString());
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(a) && trwa(cx)) {
                SharedPreferences p = Motyw.prefs(cx);
                long wake = p.getLong(P_WAKE, 0), t = System.currentTimeMillis();
                if (wake > 0 && p.getLong(P_BT, 0) == 0 && t - wake < 300_000) { p.edit().putLong(P_BT, t).apply(); zapisz(cx, "Bluetooth (iPhone) połączony " + sek(t - wake) + " od startu radia"); }
            }
            po(cx, krotko(a));
        }

        private void ustawienie(Uri u) {
            if (u == null) return;
            List<String> seg = u.getPathSegments();
            String tabela = seg.isEmpty() ? "?" : seg.get(0), klucz = seg.size() > 1 ? seg.get(1) : null;
            if (klucz == null || zaCzesto(tabela + "/" + klucz)) return;
            String v;
            try {
                ContentResolver cr = c.getContentResolver();
                v = tabela.equals("global") ? Settings.Global.getString(cr, klucz) : tabela.equals("secure") ? Settings.Secure.getString(cr, klucz) : Settings.System.getString(cr, klucz);
                v = wartosc(klucz, v);
            } catch (Throwable t) { v = "(nie do odczytu)"; }
            zdarzenie(c, "USTAWIENIE: " + klucz + " = " + v + "  [" + tabela + "]" + powtorki(tabela + "/" + klucz));
        }

        private final Runnable tik = new Runnable() {
            @Override public void run() {
                boolean t = trwa(c);
                if (t) try { tikTestu(c); } catch (Throwable ignored) { }
                h.postDelayed(this, t ? 1000 : 10_000);
            }
        };
    }
}
