package pl.lewym90.x5;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

/**
 * Serwer X5 na Twoim serwerze (od 1.10): radio łączy się z nim raz – kodem z `sudo x5 paruj` – i dostaje klucz.
 * Potem wysyła punkty z jazdy (kilometrówka, „gdzie zaparkowałem”), raporty diagnostyki i pliki zwiadu radia.
 * Wszystko w tle, nigdy na wątku ekranu.
 */
final class SerwerX5 {
    private SerwerX5() {}

    /** Adres serwera (Caddy → usługa x5). Ten sam serwer co Kalendarz i Goniec. */
    static final String DOMYSLNY = "https://188-68-247-201.sslip.io/x5-api";

    interface Wynik { void gotowe(boolean ok, String odp); }

    private static final Handler H = new Handler(Looper.getMainLooper());

    static SharedPreferences p(Context c) { return Motyw.prefs(c); }
    static String adres(Context c) { return p(c).getString("sx_adres", DOMYSLNY); }
    static String klucz(Context c) { return p(c).getString("sx_klucz", ""); }
    static boolean polaczony(Context c) { return !klucz(c).isEmpty(); }
    static String link(Context c) { return p(c).getString("sx_www", ""); }

    /** Kod 6 cyfr z serwera → klucz radia. */
    static void paruj(Context c, String kod, Wynik w) {
        final Context a = c.getApplicationContext();
        new Thread(() -> {
            try {
                JSONObject j = new JSONObject().put("kod", kod.trim()).put("urzadzenie", Build.MANUFACTURER + " " + Build.MODEL);
                String[] r = wyslij(a, "/paruj", j.toString().getBytes(StandardCharsets.UTF_8), "application/json", false, null);
                JSONObject o = new JSONObject(r[1]);
                if ("200".equals(r[0]) && o.optString("klucz").length() > 10) {
                    p(a).edit().putString("sx_klucz", o.getString("klucz")).putString("sx_www", o.optString("www")).apply();
                    H.post(() -> w.gotowe(true, "Połączone"));
                } else H.post(() -> w.gotowe(false, o.optString("blad", "Serwer nie przyjął kodu")));
            } catch (Throwable t) { H.post(() -> w.gotowe(false, opis(t))); }
        }, "x5-paruj").start();
    }

    static void rozlacz(Context c) { p(c).edit().remove("sx_klucz").remove("sx_www").apply(); }

    /** Raport tekstowy (diagnostyka, test w aucie) → kod raportu na serwerze. */
    static void raport(Context c, String tekst, Wynik w) {
        final Context a = c.getApplicationContext();
        new Thread(() -> {
            try {
                String[] r = wyslij(a, "/raport", gzip(tekst.getBytes(StandardCharsets.UTF_8)), "text/plain; charset=utf-8", true, null);
                JSONObject o = new JSONObject(r[1]);
                boolean ok = "200".equals(r[0]);
                H.post(() -> w.gotowe(ok, ok ? o.optString("kod") : o.optString("blad", "błąd " + r[0])));
            } catch (Throwable t) { H.post(() -> w.gotowe(false, opis(t))); }
        }, "x5-raport").start();
    }

    /** Wysyła plik (synchronicznie – wołać z wątku w tle). koniec = ostatni plik paczki (serwer robi wtedy kopię do GitHuba). */
    static boolean plik(Context c, String nazwa, File f, boolean koniec) throws Exception {
        String[] r = wyslij(c, "/plik?nazwa=" + URLEncoder.encode(nazwa, "UTF-8") + (koniec ? "&koniec=1" : ""), null, "application/octet-stream", false, f);
        return "200".equals(r[0]);
    }

    static boolean plik(Context c, String nazwa, byte[] dane, boolean koniec) throws Exception {
        String[] r = wyslij(c, "/plik?nazwa=" + URLEncoder.encode(nazwa, "UTF-8") + (koniec ? "&koniec=1" : ""), dane, "application/octet-stream", false, null);
        return "200".equals(r[0]);
    }

    /** POST JSON z kluczem (synchronicznie). Zwraca {kod HTTP, treść}. */
    static String[] json(Context c, String sciezka, String json) throws Exception {
        return wyslij(c, sciezka, gzip(json.getBytes(StandardCharsets.UTF_8)), "application/json", true, null);
    }

    static String[] pobierz(Context c, String sciezka) throws Exception {
        HttpURLConnection k = (HttpURLConnection) new URL(adres(c) + sciezka).openConnection();
        k.setConnectTimeout(10000); k.setReadTimeout(30000);
        k.setRequestProperty("Authorization", "Bearer " + klucz(c));
        int kod = k.getResponseCode();
        InputStream in = kod < 400 ? k.getInputStream() : k.getErrorStream();
        return new String[] { String.valueOf(kod), in == null ? "" : tekst(in) };
    }

    private static String[] wyslij(Context c, String sciezka, byte[] dane, String typ, boolean gz, File plik) throws Exception {
        HttpURLConnection k = (HttpURLConnection) new URL(adres(c) + sciezka).openConnection();
        k.setConnectTimeout(10000);
        k.setReadTimeout(plik != null ? 300000 : 30000);
        k.setDoOutput(true);
        k.setRequestMethod("POST");
        k.setRequestProperty("Content-Type", typ);
        if (gz) k.setRequestProperty("Content-Encoding", "gzip");
        String kl = klucz(c);
        if (!kl.isEmpty()) k.setRequestProperty("Authorization", "Bearer " + kl);
        if (plik != null) {
            k.setFixedLengthStreamingMode(plik.length());
            try (InputStream in = new FileInputStream(plik); OutputStream o = k.getOutputStream()) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            }
        } else {
            byte[] d = dane == null ? new byte[0] : dane;
            k.setFixedLengthStreamingMode(d.length);
            try (OutputStream o = k.getOutputStream()) { o.write(d); }
        }
        int kod = k.getResponseCode();
        InputStream in = kod < 400 ? k.getInputStream() : k.getErrorStream();
        String odp = in == null ? "{}" : tekst(in);
        return new String[] { String.valueOf(kod), odp.isEmpty() ? "{}" : odp };
    }

    static byte[] gzip(byte[] d) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(o)) { g.write(d); }
        return o.toByteArray();
    }

    private static String tekst(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        in.close();
        return o.toString("UTF-8");
    }

    static String opis(Throwable t) {
        if (t instanceof java.net.UnknownHostException) return "brak internetu (hotspot iPhone'a?)";
        if (t instanceof java.net.SocketTimeoutException) return "serwer nie odpowiada";
        return t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
    }
}
