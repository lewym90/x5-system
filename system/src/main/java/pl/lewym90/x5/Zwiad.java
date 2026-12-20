package pl.lewym90.x5;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Zwiad radia (od 1.10, krok do własnego radia FM i danych z auta): wysyła na Serwer X5 listę aplikacji producenta z ich
 * składnikami (usługi, odbiorniki, akcje) i same pliki APK aplikacji radia, DAB, informacji o aucie i usług MCU/CAN.
 * Z nich da się wyczytać, jak producent steruje tunerem i skąd bierze dane auta – bez dotykania /dev/mcu.
 * Na serwerze trafiają do pliki/<data>/ (i do prywatnego repozytorium GitHub, gdy ustawione).
 */
final class Zwiad {
    private Zwiad() {}

    interface Postep { void krok(String s); }

    /** Pakiety producenta: tych szukamy (radio, CAN, MCU, auto, bluetooth producenta, głos, ustawienia). */
    static final String[] PRODUCENT = { "com.imotor", "com.qf.", "com.clw", "com.txznet", "com.ex.", "com.syu", "com.fyt", "com.ts.", "com.microntek",
            "com.carletter", "com.autochips", "com.mediatek.car", "com.rockchip", "com.android.car", "com.yf.", "com.zjinnova", "com.zxw", "com.tw." };
    static final String[] SLOWA = { "radio", "fm", "dab", "tuner", "can", "mcu", "car", "vehicle", "canbus", "bt", "phone", "settings", "service", "launcher", "media", "music" };
    static final long LIMIT = 90L << 20;

    static boolean producenta(String p) {
        for (String x : PRODUCENT) if (p.startsWith(x)) return true;
        return false;
    }

    static int waga(String p) {   // im mniej, tym wcześniej wysyłamy
        String l = p.toLowerCase(Locale.ROOT);
        if (l.contains("fmam") || l.contains("radio") || l.contains("tuner")) return 0;
        if (l.contains("dab")) return 1;
        if (l.contains("vehicle") || l.contains("canbus") || l.contains("mcu") || l.contains(".can")) return 2;
        for (String s : SLOWA) if (l.contains(s)) return 3;
        return 5;
    }

    /** Synchronicznie (wątek w tle). Zwraca opis do dziennika. */
    static String wyslij(Context c, Postep p) throws Exception {
        PackageManager pm = c.getPackageManager();
        List<PackageInfo> wszystkie = pm.getInstalledPackages(0);
        StringBuilder lista = new StringBuilder("X5 SYSTEM " + BuildConfig.VERSION_NAME + " – ZWIAD RADIA\n" + Build.MANUFACTURER + " / " + Build.MODEL
                + " / " + Build.DISPLAY + " / API " + Build.VERSION.SDK_INT + "\n\n=== WSZYSTKIE APLIKACJE (pakiet | wersja | systemowa | plik | MB) ===\n");
        List<PackageInfo> producent = new ArrayList<>();
        Collections.sort(wszystkie, (a, b) -> a.packageName.compareTo(b.packageName));
        for (PackageInfo i : wszystkie) {
            ApplicationInfo a = i.applicationInfo;
            if (a == null) continue;
            long mb = new File(a.sourceDir).length();
            lista.append(i.packageName).append(" | ").append(i.versionName).append(" | ").append((a.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? "tak" : "nie")
                    .append(" | ").append(a.sourceDir).append(" | ").append(String.format(Locale.ROOT, "%.1f", mb / 1048576.0)).append('\n');
            if (producenta(i.packageName)) producent.add(i);
        }
        lista.append("\n=== SKŁADNIKI APLIKACJI PRODUCENTA ===\n");
        for (PackageInfo i : producent) {
            p.krok("Składniki: " + i.packageName);
            lista.append("\n# ").append(i.packageName).append('\n').append(Raport.manifest(c, i.packageName));
        }
        lista.append("\n=== USTAWIENIA SYSTEMU (System, Global – producent trzyma tu bywa pasmo, częstotliwość, CAN) ===\n");
        lista.append(ustawienia(c, android.provider.Settings.System.CONTENT_URI, "system"));
        lista.append(ustawienia(c, android.provider.Settings.Global.CONTENT_URI, "global"));
        lista.append("\n=== /dev ===\n").append(Raport.wykonaj("ls -la /dev"));
        lista.append("\n=== getprop ===\n").append(Raport.wykonaj("getprop"));
        p.krok("Wysyłam listę aplikacji");
        SerwerX5.plik(c, "zwiad-lista.txt", SerwerX5.gzip(lista.toString().getBytes(StandardCharsets.UTF_8)), false);
        // APK: najpierw radio, DAB, auto/CAN/MCU, potem reszta producenta – do limitu
        Collections.sort(producent, (a, b) -> waga(a.packageName) != waga(b.packageName) ? waga(a.packageName) - waga(b.packageName) : a.packageName.compareTo(b.packageName));
        long razem = 0; int wyslane = 0; StringBuilder pominiete = new StringBuilder();
        List<File[]> doWyslania = new ArrayList<>();
        for (PackageInfo i : producent) {
            ApplicationInfo a = i.applicationInfo;
            List<File> pliki = new ArrayList<>();
            pliki.add(new File(a.sourceDir));
            if (a.splitSourceDirs != null) for (String s : a.splitSourceDirs) pliki.add(new File(s));
            long r = 0; for (File f : pliki) r += f.length();
            if (r > 40L << 20 || razem + r > LIMIT) { pominiete.append(i.packageName).append(' '); continue; }
            razem += r;
            doWyslania.add(pliki.toArray(new File[0]));
        }
        for (int k = 0; k < doWyslania.size(); k++) {
            File[] pl = doWyslania.get(k);
            for (int s = 0; s < pl.length; s++) {
                if (!pl[s].canRead()) continue;
                p.krok("Wysyłam " + pl[s].getName() + " (" + (pl[s].length() >> 20) + " MB)");
                boolean ost = k == doWyslania.size() - 1 && s == pl.length - 1;
                if (SerwerX5.plik(c, apkNazwa(doWyslania, producent, k, s, pl[s]), pl[s], ost)) wyslane++;
            }
        }
        if (doWyslania.isEmpty()) SerwerX5.plik(c, "zwiad-koniec.txt", "brak APK".getBytes(StandardCharsets.UTF_8), true);
        return "ZWIAD: wysłano listę i " + wyslane + " plików APK (" + (razem >> 20) + " MB)" + (pominiete.length() > 0 ? ", pominięte (limit): " + pominiete : "");
    }

    private static final java.util.regex.Pattern TAJNE = java.util.regex.Pattern.compile("(?i)pass|token|secret|key|ssid|mac|address|account|imei|serial|android_id|bssid");

    /** Klucz = wartość z tabeli ustawień; nic, co wygląda na hasło, adres MAC czy identyfikator. */
    static String ustawienia(Context c, android.net.Uri uri, String nazwa) {
        StringBuilder b = new StringBuilder();
        try (android.database.Cursor k = c.getContentResolver().query(uri, new String[] { "name", "value" }, null, null, "name")) {
            if (k == null) return "[" + nazwa + "] brak dostępu\n";
            while (k.moveToNext()) {
                String n = k.getString(0), v = k.getString(1);
                if (n == null) continue;
                b.append('[').append(nazwa).append("] ").append(n).append(" = ")
                        .append(TAJNE.matcher(n).find() ? "(ukryte)" : v == null ? "" : v.length() > 200 ? v.substring(0, 200) + "…" : v).append('\n');
            }
        } catch (Throwable t) { b.append('[').append(nazwa).append("] błąd: ").append(t).append('\n'); }
        return b.toString();
    }

    private static String apkNazwa(List<File[]> d, List<PackageInfo> producent, int k, int s, File f) {
        // nazwa pakietu z listy, z której pochodzi plik (kolejność sortowania jak w doWyslania)
        String pkg = "pakiet" + k;
        for (PackageInfo i : producent) if (i.applicationInfo != null && f.getPath().equals(i.applicationInfo.sourceDir)) { pkg = i.packageName; break; }
        if (pkg.startsWith("pakiet")) for (PackageInfo i : producent) if (i.applicationInfo != null && i.applicationInfo.splitSourceDirs != null)
            for (String x : i.applicationInfo.splitSourceDirs) if (f.getPath().equals(x)) pkg = i.packageName;
        return pkg + (s == 0 ? "" : "-" + f.getName().replace(".apk", "")) + ".apk";
    }
}
