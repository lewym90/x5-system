package pl.lewym90.x5;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Aktualizacja jednym stuknięciem (od 1.10): X5 System sam sprawdza na GitHubie (pobierz/wersja.json), czy jest nowsza wersja,
 * pobiera APK, sprawdza sumę SHA-256 i instaluje przez instalator Androida (jedno „Zainstaluj”). Po aktualizacji sam się uruchamia.
 */
final class Aktualizacja {
    private Aktualizacja() {}

    static final String WERSJA_URL = "https://raw.githubusercontent.com/lewym90/x5-system/main/pobierz/wersja.json";
    static final String APK_URL = "https://raw.githubusercontent.com/lewym90/x5-system/main/pobierz/x5-system.apk";

    interface Zmiana { void zmiana(); }
    static volatile Zmiana sluchacz;

    /** Stan dla ekranu: null = nic nowego; inaczej opis („1.10 – …”). */
    static volatile String nowa = null, opis = "", blad = null;
    static volatile int nowaKod = 0, procent = -1;
    static volatile boolean pobiera = false;
    private static String sha = "";
    private static long sprawdzone = 0;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private static void zmiana() { Zmiana z = sluchacz; if (z != null) H.post(z::zmiana); }

    /** Co 6 godzin (albo od razu, gdy reczne). Bez internetu po cichu nic. */
    static void sprawdz(Context c, boolean reczne) {
        long t = System.currentTimeMillis();
        if (!reczne && t - sprawdzone < 6 * 3600_000L) return;
        if ("robolectric".equals(android.os.Build.FINGERPRINT)) return;   // testy ekranów: bez sieci
        sprawdzone = t;
        final Context a = c.getApplicationContext();
        new Thread(() -> {
            try {
                HttpURLConnection k = (HttpURLConnection) new URL(WERSJA_URL + "?t=" + (t / 60000)).openConnection();
                k.setConnectTimeout(10000); k.setReadTimeout(15000);
                k.setUseCaches(false);
                JSONObject j = new JSONObject(tekst(k.getInputStream()));
                int kod = j.getInt("versionCode");
                if (kod > BuildConfig.VERSION_CODE) {
                    nowa = j.optString("versionName", "?"); nowaKod = kod; opis = j.optString("opis", ""); sha = j.optString("sha256", "");
                } else nowa = null;
                blad = null;
            } catch (Throwable e) { if (reczne) blad = SerwerX5.opis(e); }
            zmiana();
        }, "x5-wersja").start();
    }

    /** Pobiera i instaluje. Gdy Android nie pozwala jeszcze instalować z X5 System – otwiera to ustawienie. */
    static void instaluj(Glowna g) {
        if (pobiera || nowa == null) return;
        if (Build.VERSION.SDK_INT >= 26 && !g.getPackageManager().canRequestPackageInstalls()) {
            Motyw.prefs(g).edit().putBoolean("akt_po_zgodzie", true).apply();
            try {
                g.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + g.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                g.toast("Włącz „Zezwalaj z tego źródła” i wróć – instalacja ruszy sama");
            } catch (Throwable t) { g.toast("Nie mogę otworzyć ustawienia instalacji"); }
            return;
        }
        Motyw.prefs(g).edit().remove("akt_po_zgodzie").apply();
        pobiera = true; procent = 0; blad = null;
        zmiana();
        final Context a = g.getApplicationContext();
        new Thread(() -> {
            File f = new File(a.getCacheDir(), "aktualizacja.apk");
            try {
                HttpURLConnection k = (HttpURLConnection) new URL(APK_URL + "?v=" + nowaKod).openConnection();
                k.setConnectTimeout(15000); k.setReadTimeout(60000);
                long dl = k.getContentLengthLong();
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                try (InputStream in = k.getInputStream(); OutputStream o = new FileOutputStream(f)) {
                    byte[] b = new byte[65536]; long ile = 0; int ostP = -1;
                    for (int n; (n = in.read(b)) > 0; ) {
                        o.write(b, 0, n); md.update(b, 0, n); ile += n;
                        int p = dl > 0 ? (int) (ile * 100 / dl) : -1;
                        if (p != ostP) { ostP = p; procent = p; zmiana(); }
                    }
                }
                String suma = hex(md.digest());
                if (!sha.isEmpty() && !sha.equalsIgnoreCase(suma)) throw new IllegalStateException("plik się nie zgadza – spróbuj jeszcze raz");
                zainstaluj(a, f);
            } catch (Throwable e) {
                blad = e instanceof IllegalStateException ? e.getMessage() : SerwerX5.opis(e);
                pobiera = false; procent = -1;
                zmiana();
            }
        }, "x5-aktualizacja").start();
    }

    /** Po powrocie z ustawienia „Zezwalaj z tego źródła”. */
    static void poZgodzie(Glowna g) {
        if (Motyw.prefs(g).getBoolean("akt_po_zgodzie", false) && Build.VERSION.SDK_INT >= 26 && g.getPackageManager().canRequestPackageInstalls())
            instaluj(g);
    }

    private static void zainstaluj(Context c, File f) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream o = s.openWrite("x5-system.apk", 0, f.length())) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                s.fsync(o);
            }
            Intent i = new Intent(c, Odbiornik.class).setAction("pl.lewym90.x5.AKTUALIZACJA");
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, 7, i, fl).getIntentSender());
        }
    }

    /** Wynik instalatora: prośba o potwierdzenie („Zainstaluj”) albo błąd. Sukcesu nie zobaczymy – Android zamyka starą wersję. */
    public static class Odbiornik extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent potw = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (potw != null) try { c.startActivity(potw.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                return;
            }
            if (st != PackageInstaller.STATUS_SUCCESS) {
                String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                blad = st == PackageInstaller.STATUS_FAILURE_ABORTED ? "instalacja przerwana" : "instalator: " + (m == null ? "błąd " + st : m);
                pobiera = false; procent = -1;
                zmiana();
            }
        }
    }

    /** Po aktualizacji Android wysyła to nowej wersji – uruchamiamy ekran (radio nie ma kogo zapytać). */
    public static class PoAktualizacji extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            Motyw.prefs(c).edit().putLong("akt_kiedy", System.currentTimeMillis()).apply();
            try { c.startActivity(new Intent(c, Glowna.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
        }
    }

    private static String tekst(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        in.close();
        return o.toString("UTF-8");
    }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
}
