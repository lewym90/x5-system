package pl.lewym90.x5;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pobieranie danych z internetu: pogoda (Open-Meteo), plan z Kalendarza, okładki (iTunes). Wywoływać poza wątkiem ekranu. */
final class Dane {

    static byte[] pobierz(String adres, int limitMs) throws Exception {
        HttpURLConnection k = (HttpURLConnection) new URL(adres).openConnection();
        k.setConnectTimeout(limitMs);
        k.setReadTimeout(limitMs);
        k.setRequestProperty("User-Agent", "X5System/1.0 (radio samochodowe; kontakt: github.com/lewym90)");
        try {
            int kod = k.getResponseCode();
            if (kod < 200 || kod >= 300) throw new Exception("HTTP " + kod);
            try (InputStream in = k.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return o.toByteArray();
            }
        } finally { k.disconnect(); }
    }

    static String tekst(String adres) throws Exception { return new String(pobierz(adres, 12000), StandardCharsets.UTF_8); }

    // ------------------------------------------------------------ pogoda
    static final class Pogoda {
        double temp, odcz, wiatr, wilg, opad;
        int kod;
        long wschod, zachod;          // dziś, ms
        double jutroMin, jutroMax;
        String status = "SUCHO"; int poziom = 0;   // 0 ok, 1 uwaga, 2 niebezpiecznie
        String linia2 = "", linia3 = "";
        long czas;
        boolean noc(long teraz) { return wschod > 0 && (teraz < wschod || teraz >= zachod); }
    }

    static Pogoda pogoda(double lat, double lon) throws Exception {
        String u = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                + "&current=temperature_2m,apparent_temperature,weather_code,precipitation,relative_humidity_2m,wind_speed_10m"
                + "&hourly=temperature_2m,precipitation,weather_code&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset"
                + "&timezone=auto&forecast_days=3&timeformat=unixtime", lat, lon);
        JSONObject j = new JSONObject(tekst(u));
        Pogoda p = new Pogoda();
        JSONObject c = j.getJSONObject("current");
        p.temp = c.getDouble("temperature_2m"); p.odcz = c.getDouble("apparent_temperature");
        p.kod = c.getInt("weather_code"); p.opad = c.optDouble("precipitation", 0);
        p.wilg = c.optDouble("relative_humidity_2m", 0); p.wiatr = c.optDouble("wind_speed_10m", 0);
        JSONObject d = j.getJSONObject("daily");
        p.wschod = d.getJSONArray("sunrise").getLong(0) * 1000; p.zachod = d.getJSONArray("sunset").getLong(0) * 1000;
        p.jutroMin = d.getJSONArray("temperature_2m_min").getDouble(1); p.jutroMax = d.getJSONArray("temperature_2m_max").getDouble(1);
        JSONObject h = j.getJSONObject("hourly");
        JSONArray ht = h.getJSONArray("time"), tt = h.getJSONArray("temperature_2m"), pp = h.getJSONArray("precipitation"), wc = h.getJSONArray("weather_code");
        long teraz = System.currentTimeMillis();
        // najbliższy poranek 8:00
        Calendar k = Calendar.getInstance();
        if (k.get(Calendar.HOUR_OF_DAY) >= 8) k.add(Calendar.DAY_OF_MONTH, 1);
        k.set(Calendar.HOUR_OF_DAY, 8); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
        long rano = k.getTimeInMillis();
        double minNoc = 99; boolean opadBlisko = false; long deszczOd = 0;
        for (int i = 0; i < ht.length(); i++) {
            long t = ht.getLong(i) * 1000;
            if (t < teraz - 3600_000L) continue;
            if (t <= rano) minNoc = Math.min(minNoc, tt.getDouble(i));
            if (t <= teraz + 3 * 3600_000L && pp.getDouble(i) > 0.05) opadBlisko = true;
            if (deszczOd == 0 && t > teraz && t <= teraz + 12 * 3600_000L && pp.getDouble(i) > 0.1) deszczOd = t;
        }
        int kod = p.kod;
        boolean snieg = (kod >= 71 && kod <= 77) || kod == 85 || kod == 86;
        boolean marz = kod == 56 || kod == 57 || kod == 66 || kod == 67;
        boolean mgla = kod == 45 || kod == 48;
        boolean deszcz = (kod >= 51 && kod <= 67) || (kod >= 80 && kod <= 82) || kod >= 95;
        if (marz) { p.status = "MARZNĄCY DESZCZ"; p.poziom = 2; }
        else if (snieg) { p.status = "ŚNIEG"; p.poziom = 2; }
        else if (p.temp <= 1.5 && (opadBlisko || p.wilg >= 90 || p.opad > 0)) { p.status = "UWAGA ŚLISKO"; p.poziom = 2; }
        else if (mgla) { p.status = "MGŁA"; p.poziom = 1; }
        else if (deszcz || p.opad > 0) { p.status = "MOKRO"; p.poziom = 1; }
        else if (p.wiatr >= 50) { p.status = "SILNY WIATR"; p.poziom = 1; }
        else { p.status = "SUCHO"; p.poziom = 0; }
        if (minNoc <= 0 && minNoc < 99) {
            String co = minNoc <= -3 ? "lód na szybach +15 min" : "skrobanie +10 min";
            p.linia2 = (k.get(Calendar.DAY_OF_MONTH) == Calendar.getInstance().get(Calendar.DAY_OF_MONTH) ? "Rano " : "Noc ") + minus(Math.round(minNoc)) + "° · " + co;
        } else if (deszczOd > 0) {
            p.linia2 = "Opady od " + new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(deszczOd));
        } else p.linia2 = "Bez opadów 12 godz.";
        p.linia3 = "Jutro " + minus(Math.round(p.jutroMin)) + "° / " + minus(Math.round(p.jutroMax)) + "°";
        p.czas = teraz;
        return p;
    }

    static String minus(long v) { return v < 0 ? "−" + (-v) : String.valueOf(v); }

    static int ikonaPogody(int kod, boolean noc) {
        if (kod == 0 || kod == 1) return noc ? R.drawable.pg_ksiezyc : R.drawable.pg_slonce;
        if (kod == 2) return noc ? R.drawable.pg_chmura_ksiezyc : R.drawable.pg_chmura_slonce;
        if (kod == 3) return R.drawable.pg_chmura;
        if (kod == 45 || kod == 48) return R.drawable.pg_mgla;
        if ((kod >= 71 && kod <= 77) || kod == 85 || kod == 86) return R.drawable.pg_snieg;
        if (kod >= 95) return R.drawable.pg_burza;
        return R.drawable.pg_deszcz;
    }

    // ------------------------------------------------------------ kalendarz
    static final class Wpis {
        String data;   // yyyy-MM-dd
        boolean calyDzien, zadanie;
        String start = "", koniec = "", tytul = "", miejsce = "";
        String telefon = "";   // od 1.10: numer klienta z wpisu (pole „n” planu Kalendarza)
        int kolor;
        long startMs, koniecMs;
    }

    static List<Wpis> kalendarz(String adres) throws Exception { return kalendarzZTekstu(tekst(adres)); }

    /** Plan z tekstu JSON (z sieci albo z kopii w radiu – od 1.11 plan działa też bez internetu). */
    static List<Wpis> kalendarzZTekstu(String tekst) throws Exception {
        JSONObject j = new JSONObject(tekst);
        JSONArray dni = j.getJSONArray("days");
        List<Wpis> w = new ArrayList<>();
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        SimpleDateFormat fd = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        for (int i = 0; i < dni.length(); i++) {
            JSONObject d = dni.getJSONObject(i);
            String data = d.getString("d");
            JSONArray it = d.getJSONArray("items");
            for (int k = 0; k < it.length(); k++) {
                JSONObject x = it.getJSONObject(k);
                if (x.optInt("done", 0) == 1) continue;
                Wpis p = new Wpis();
                p.data = data; p.calyDzien = x.optInt("ad", 0) == 1; p.zadanie = "t".equals(x.optString("k"));
                p.start = x.optString("s", ""); p.koniec = x.optString("e", "");
                p.tytul = x.optString("t", ""); p.miejsce = x.optString("l", ""); p.telefon = x.optString("n", "");
                p.kolor = kolor(x.optString("c", ""));
                try {
                    if (!p.start.isEmpty()) p.startMs = f.parse(data + " " + p.start).getTime();
                    else p.startMs = fd.parse(data).getTime();
                    if (!p.koniec.isEmpty()) p.koniecMs = f.parse(data + " " + p.koniec).getTime();
                    else p.koniecMs = fd.parse(data).getTime() + 86_399_000L;
                } catch (Exception e) { continue; }
                w.add(p);
            }
        }
        return w;
    }

    static int kolor(String c) {
        try { if (c != null && c.startsWith("#") && c.length() == 7) return 0xFF000000 | Integer.parseInt(c.substring(1), 16); } catch (Exception ignored) { }
        return 0;
    }

    // ------------------------------------------------------------ okładki
    private static final Map<String, Bitmap> OKLADKI = new HashMap<>();
    private static final Map<String, Boolean> BRAK = new HashMap<>();

    static Bitmap okladkaZPamieci(String klucz) { synchronized (OKLADKI) { return OKLADKI.get(klucz); } }
    static boolean okladkiBrak(String klucz) { synchronized (OKLADKI) { return BRAK.containsKey(klucz); } }

    static Bitmap okladka(String wykonawca, String tytul) {
        String klucz = wykonawca + "|" + tytul;
        synchronized (OKLADKI) { if (OKLADKI.containsKey(klucz)) return OKLADKI.get(klucz); if (BRAK.containsKey(klucz)) return null; }
        Bitmap b = null; boolean odpowiedz = false;
        try {
            String q = URLEncoder.encode((wykonawca + " " + tytul).trim(), "UTF-8");
            JSONObject j = new JSONObject(tekst("https://itunes.apple.com/search?media=music&entity=song&limit=3&country=PL&term=" + q));
            JSONArray r = j.getJSONArray("results");
            odpowiedz = true;
            if (r.length() > 0) {
                String art = r.getJSONObject(0).optString("artworkUrl100", "");
                if (!art.isEmpty()) {
                    byte[] dane = pobierz(art.replace("100x100bb", "600x600bb"), 12000);
                    b = BitmapFactory.decodeByteArray(dane, 0, dane.length);
                }
            }
        } catch (Exception ignored) { }
        synchronized (OKLADKI) {
            if (b != null) { if (OKLADKI.size() > 30) OKLADKI.clear(); OKLADKI.put(klucz, b); } else if (odpowiedz) BRAK.put(klucz, true);
        }
        return b;
    }

    private Dane() {}
}
