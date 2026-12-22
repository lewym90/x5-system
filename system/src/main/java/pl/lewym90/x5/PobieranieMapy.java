package pl.lewym90.x5;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

/**
 * Pobieranie mapy Polski z GitHuba (wydanie „mapa-polska” w repo x5-system) systemowym menedżerem pobierania:
 * idzie w tle, wznawia się po zerwaniu internetu, pokazuje postęp w powiadomieniu. Po pobraniu plik zastępuje starą mapę.
 */
final class PobieranieMapy {
    private PobieranieMapy() {}

    /** Opis wydania z GitHuba (mapa.json): {wersja, rozmiar, sha256, …}. null = brak (jeszcze nie zbudowana albo brak internetu). */
    static volatile JSONObject opis;
    static volatile long opisPobrany = 0;

    static void pobierzOpis(Runnable potem) {
        if (System.currentTimeMillis() - opisPobrany < 10 * 60_000L && opis != null) { if (potem != null) potem.run(); return; }
        new Thread(() -> {
            try {
                byte[] d = Dane.pobierz(MapaOffline.ADRES_OPISU, 15000);
                opis = new JSONObject(new String(d, java.nio.charset.StandardCharsets.UTF_8));
            } catch (Throwable e) { opis = null; }
            opisPobrany = System.currentTimeMillis();
            if (potem != null) potem.run();
        }, "mapa-opis").start();
    }

    private static File tymczasowy(Context c) { return new File(MapaOffline.katalog(c), "polska.mbtiles.pobieranie"); }

    static boolean start(Context c) {
        try {
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            File t = tymczasowy(c);
            if (t.exists()) t.delete();
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(MapaOffline.ADRES_PLIKU))
                    .setTitle("Mapa Polski dla X5 System")
                    .setDescription("mapa bez internetu na ekran Start")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(true)
                    .setDestinationUri(Uri.fromFile(t));
            long id = dm.enqueue(r);
            JSONObject o = opis;
            Motyw.prefs(c).edit().putLong("mapa_dl", id).putString("mapa_dl_wersja", o == null ? "" : o.optString("wersja")).apply();
            return true;
        } catch (Throwable e) { return false; }
    }

    static void anuluj(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        long id = p.getLong("mapa_dl", -1);
        if (id >= 0) try { ((DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE)).remove(id); } catch (Throwable ignored) { }
        p.edit().remove("mapa_dl").apply();
        tymczasowy(c).delete();
    }

    static void usun(Context c) {
        anuluj(c);
        MapaOffline.zamknij();
        MapaOffline.plik(c).delete();
        MapaOffline.odswiez();
        Motyw.prefs(c).edit().remove("mapa_wersja").apply();
    }

    /** Stan pobierania: {status DownloadManager albo -1 gdy nic się nie pobiera, pobrane bajty, wszystkie bajty}. Kończy pobieranie, gdy gotowe. */
    static long[] stan(Context c) {
        SharedPreferences p = Motyw.prefs(c);
        long id = p.getLong("mapa_dl", -1);
        if (id < 0) return new long[] { -1, 0, 0 };
        try (Cursor k = ((DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE)).query(new DownloadManager.Query().setFilterById(id))) {
            if (k == null || !k.moveToFirst()) { p.edit().remove("mapa_dl").apply(); return new long[] { -1, 0, 0 }; }
            int st = k.getInt(k.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long ile = k.getLong(k.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long razem = k.getLong(k.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            if (st == DownloadManager.STATUS_SUCCESSFUL) {
                File t = tymczasowy(c);
                if (t.exists() && t.length() > 1024) {
                    MapaOffline.zamknij();
                    File cel = MapaOffline.plik(c);
                    cel.delete();
                    if (t.renameTo(cel)) p.edit().putString("mapa_wersja", p.getString("mapa_dl_wersja", "")).apply();
                    MapaOffline.odswiez();
                    DrogaPrzed.wyczysc();
                    Zagrozenia.pobierzWTle(c, true);   // razem z mapą: najnowsze fotoradary, odcinkowe, kamery i głos ostrzeżeń
                    Punkty.pobierzWTle(c, true, null);
                }
                p.edit().remove("mapa_dl").apply();
                return new long[] { DownloadManager.STATUS_SUCCESSFUL, ile, razem };
            }
            if (st == DownloadManager.STATUS_FAILED) p.edit().remove("mapa_dl").apply();
            return new long[] { st, ile, razem };
        } catch (Throwable e) { return new long[] { -1, 0, 0 }; }
    }

    static String mb(long b) { return b <= 0 ? "?" : b >= 1_000_000_000L ? String.format(new Locale("pl"), "%.1f GB", b / 1e9) : (b / 1_000_000) + " MB"; }
}
