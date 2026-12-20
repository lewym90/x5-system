package pl.lewym90.x5;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;

/**
 * Kilometrówka w radiu (od 1.11) – tylko jazdy służbowe, bez internetu.
 *
 * Jazdę zaczyna właściciel stuknięciem teczki przy zegarze; kończy ją drugie stuknięcie („Zakończ”) albo zgaszenie auta
 * (radio przestaje żyć – Jazda co 10 s „bije serce”, a przerwa > 90 s znaczy, że radio było wyłączone albo uśpione).
 * Kilometry z GPS (ten sam filtr co licznik w Jazdzie), początek = miejsce postoju, gdy GPS jeszcze nie złapał.
 * Cel i adres docelowy z Kalendarza (wpis zaczynający się od 45 min przed do 90 min po przyjeździe), „Dom”, a poza tym
 * nazwa ulicy z mapy w radiu. Miejscowość i numer dopisuje telefon przy imporcie (on ma internet).
 * Trasy w filesDir/kilometrowka.json; na telefon idą kodami QR (kody()).
 */
final class Kilometrowka {
    private Kilometrowka() {}

    static final String ADRES = "https://lewym90.github.io/dziennik_auta/";
    /** Ile znaków danych w jednym kodzie QR – ok. wersja 19 (93 × 93 moduły): aparat iPhone'a łapie ją z ekranu radia bez trudu. */
    static final int KAWALEK = 700;
    /** Przerwa w biciu serca, po której uznajemy, że auto było zgaszone. */
    static final long PRZERWA_MS = 90_000;

    static final class Trasa {
        long start, koniec;
        double sLat = Double.NaN, sLon = Double.NaN, kLat = Double.NaN, kLon = Double.NaN, km;
        String skad = "", dokad = "", cel = "", jak = "";
    }

    interface Zmiana { void zmiana(); }
    static volatile Zmiana sluchacz;
    /** Plan z Kalendarza (Glowna wstawia po pobraniu; bez niej – z kopii w pliku). */
    static volatile List<Dane.Wpis> plan;

    private static SharedPreferences p(Context c) { return Motyw.prefs(c); }
    private static double d(SharedPreferences p, String k) { return Double.longBitsToDouble(p.getLong(k, Double.doubleToLongBits(Double.NaN))); }
    private static void d(SharedPreferences.Editor e, String k, double v) { e.putLong(k, Double.doubleToLongBits(v)); }
    private static void zmiana() { Zmiana z = sluchacz; if (z != null) z.zmiana(); }

    static boolean trwa(Context c) { return p(c).getBoolean("kil_trwa", false); }
    static double kmTeraz(Context c) { if (!trwa(c)) return 0; synchronized (ZAMEK) { wczytajStan(c); return km; } }
    static long odKiedy(Context c) { return p(c).getLong("kil_start", 0); }

    // ================================================================== start i koniec
    /** Stuknięcie teczki: zaczyna jazdę służbową. Początek = świeża pozycja GPS albo miejsce, gdzie auto stało. */
    static synchronized void zacznij(Context c) {
        if (trwa(c)) return;
        long teraz = System.currentTimeMillis();
        synchronized (ZAMEK) {
            wczytajStan(c);
            boolean swieza = teraz - oT < 20_000 && !Double.isNaN(oLat);
            km = 0; fix = swieza; rLat = oLat; rLon = oLon; rT = teraz;
            SharedPreferences.Editor e = p(c).edit().putBoolean("kil_trwa", true).putLong("kil_start", teraz).putLong("kil_bicie", teraz);
            d(e, "kil_slat", oLat); d(e, "kil_slon", oLon);
            e.apply();
            zapiszStan(c);
        }
        zmiana();
    }

    /** Koniec jazdy (przycisk albo zgaszenie). null = nic nie zapisano (auto nie ruszyło). */
    static synchronized Trasa zakoncz(Context c, boolean zgaszenie) {
        SharedPreferences pr = p(c);
        if (!pr.getBoolean("kil_trwa", false)) return null;
        Trasa t = new Trasa();
        t.start = pr.getLong("kil_start", System.currentTimeMillis());
        t.sLat = d(pr, "kil_slat"); t.sLon = d(pr, "kil_slon");
        synchronized (ZAMEK) {
            wczytajStan(c);
            t.km = km;
            if (zgaszenie) {   // koniec tam, gdzie auto ostatni raz jechało
                t.koniec = rT > 0 ? rT : pr.getLong("kil_bicie", t.start);
                t.kLat = rLat; t.kLon = rLon;
            } else {
                t.koniec = System.currentTimeMillis();
                boolean swieza = t.koniec - oT < 60_000;
                t.kLat = swieza ? oLat : rLat;
                t.kLon = swieza ? oLon : rLon;
            }
            km = 0; fix = false;
        }
        if (Double.isNaN(t.sLat)) { t.sLat = t.kLat; t.sLon = t.kLon; }
        if (t.koniec < t.start) t.koniec = t.start;
        t.jak = zgaszenie ? "zgaszenie" : "przycisk";
        pr.edit().putBoolean("kil_trwa", false).apply();
        synchronized (ZAMEK) { zapiszStan(c); }
        if (t.km < 0.1) { zmiana(); return null; }   // przypadkowe stuknięcie – auto nie jechało
        t.km = Math.round(t.km * 10) / 10.0;
        opisz(c, t);
        List<Trasa> w = wszystkie(c);
        w.add(t);
        zapisz(c, w);
        zmiana();
        return t;
    }

    // ================================================================== GPS i bicie serca (z usługi Jazda)
    // Stan bieżący trzymamy w pamięci (GPS co sekundę), a do ustawień zapisujemy co 10 s przy biciu serca –
    // bez zapisu pliku ustawień co sekundę (pamięć flash radia).
    private static final Object ZAMEK = new Object();
    private static boolean wczytany = false, fix;
    private static double km, rLat = Double.NaN, rLon = Double.NaN, oLat = Double.NaN, oLon = Double.NaN;
    private static long rT, oT;

    private static void wczytajStan(Context c) {
        if (wczytany) return;
        SharedPreferences pr = p(c);
        km = Math.max(0, d(pr, "kil_km")); fix = pr.getBoolean("kil_fix", false);
        rLat = d(pr, "kil_rlat"); rLon = d(pr, "kil_rlon"); rT = pr.getLong("kil_ruch_t", 0);
        oLat = d(pr, "ost_lat"); oLon = d(pr, "ost_lon"); oT = pr.getLong("ost_t", 0);
        wczytany = true;
    }

    private static void zapiszStan(Context c) {
        SharedPreferences.Editor e = p(c).edit();
        d(e, "kil_km", km); e.putBoolean("kil_fix", fix);
        d(e, "kil_rlat", rLat); d(e, "kil_rlon", rLon); e.putLong("kil_ruch_t", rT);
        d(e, "ost_lat", oLat); d(e, "ost_lon", oLon); e.putLong("ost_t", oT);
        e.apply();
    }

    /** Każda dokładna pozycja GPS: ostatnie miejsce (początek następnej jazdy) i ruch w trwającej jeździe. */
    static void pozycja(Context c, Location l, float v) {
        synchronized (ZAMEK) {
            wczytajStan(c);
            long teraz = System.currentTimeMillis();
            boolean trwa = trwa(c);
            oLat = l.getLatitude(); oLon = l.getLongitude();
            boolean zapisz = teraz - oT >= 15_000 && !trwa;   // poza jazdą: ostatnie miejsce raz na 15 s
            oT = teraz;
            if (trwa) {
                if (!fix) {
                    // pierwszy fix po starcie: odcinek od miejsca postoju (GPS po odpaleniu łapie z opóźnieniem)
                    SharedPreferences pr = p(c);
                    double sla = d(pr, "kil_slat"), slo = d(pr, "kil_slon");
                    if (Double.isNaN(sla)) { SharedPreferences.Editor e = pr.edit(); d(e, "kil_slat", oLat); d(e, "kil_slon", oLon); e.apply(); }
                    else {
                        double od = Zagrozenia.odl(sla, slo, oLat, oLon);
                        if (od > 30 && od < 3000) km += od / 1000.0;
                    }
                    fix = true;
                }
                if (v >= 3) { rT = teraz; rLat = oLat; rLon = oLon; }
            }
            if (zapisz) zapiszStan(c);
        }
    }

    /** Przejechane metry (licznik Jazdy już odfiltrował skoki i „pływanie” na postoju). */
    static void metry(Context c, double m) {
        synchronized (ZAMEK) {
            wczytajStan(c);
            if (fix && trwa(c)) km += m / 1000.0;
        }
    }

    /** Co 10 s z Jazdy (i przy starcie radia). Przerwa = radio było wyłączone → jazda kończy się w miejscu ostatniego ruchu. */
    static Trasa bicie(Context c) {
        SharedPreferences pr = p(c);
        if (!pr.getBoolean("kil_trwa", false)) return null;
        long teraz = System.currentTimeMillis(), ost = pr.getLong("kil_bicie", teraz);
        // zegar radia po starcie bywa przestawiony – przerwa w obie strony liczy się tak samo
        if (Math.abs(teraz - ost) > PRZERWA_MS) return zakoncz(c, true);
        synchronized (ZAMEK) { wczytajStan(c); zapiszStan(c); }
        pr.edit().putLong("kil_bicie", teraz).apply();
        return null;
    }

    // ================================================================== opis trasy
    static void opisz(Context c, Trasa t) {
        SharedPreferences pr = p(c);
        double dla = Double.NaN, dlo = Double.NaN;
        if (pr.contains("dom_lat")) { dla = Double.longBitsToDouble(pr.getLong("dom_lat", 0)); dlo = Double.longBitsToDouble(pr.getLong("dom_lon", 0)); }
        Dane.Wpis w = wpisDla(planDo(c), t.koniec);
        if (w != null) {
            t.cel = (w.tytul == null ? "" : w.tytul.trim());
            if (w.miejsce != null && !w.miejsce.trim().isEmpty()) t.dokad = w.miejsce.trim();
        }
        if (t.skad.isEmpty()) t.skad = miejsce(c, t.sLat, t.sLon, dla, dlo);
        if (t.dokad.isEmpty()) t.dokad = miejsce(c, t.kLat, t.kLon, dla, dlo);
    }

    private static String miejsce(Context c, double la, double lo, double dla, double dlo) {
        if (Double.isNaN(la)) return "";
        if (!Double.isNaN(dla) && Zagrozenia.odl(la, lo, dla, dlo) < 150) return "Dom";
        String u = ulica(c, la, lo);
        return u == null ? "" : u;
    }

    /** Wpis z Kalendarza, na który zdążaliśmy: zaczyna się od 45 min przed do 90 min po przyjeździe (jak na Serwerze X5). */
    static Dane.Wpis wpisDla(List<Dane.Wpis> plan, long przyjazd) {
        if (plan == null) return null;
        Dane.Wpis naj = null;
        long roznica = Long.MAX_VALUE;
        for (Dane.Wpis w : plan) {
            if (w.calyDzien || w.zadanie || w.start == null || w.start.isEmpty()) continue;
            long delta = (w.startMs - przyjazd) / 60_000;
            if (delta < -45 || delta > 90) continue;
            if (Math.abs(delta) < roznica) { roznica = Math.abs(delta); naj = w; }
        }
        return naj;
    }

    private static List<Dane.Wpis> planDo(Context c) {
        List<Dane.Wpis> pl = plan;
        if (pl != null) return pl;
        try {
            File f = new File(c.getFilesDir(), "kalendarz.json");
            if (f.exists()) return Dane.kalendarzZTekstu(new String(czytaj(f), StandardCharsets.UTF_8));
        } catch (Throwable ignored) { }
        return null;
    }

    /** Nazwa najbliższej ulicy (do 80 m) z mapy Polski w radiu; null = brak mapy albo nic w pobliżu. */
    static String ulica(Context c, double lat, double lon) {
        try {
            double n = 1 << DrogaPrzed.Z;
            double fx = (lon + 180) / 360 * n;
            double r = Math.toRadians(lat);
            double fy = (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * n;
            int tx = (int) Math.floor(fx), ty = (int) Math.floor(fy);
            byte[] d = MapaOffline.kafel14(c, tx, ty);
            if (d == null) return null;
            return najblizsza(MapaOffline.Mvt.czytaj(d), fx - tx, fy - ty, lat);
        } catch (Throwable e) { return null; }
    }

    /** Najbliższa nazwana droga z warstwy transportation_name; (ux, uy) = miejsce w kaflu 0..1. */
    static String najblizsza(List<MapaOffline.Mvt.Cecha> cechy, double ux, double uy, double lat) {
        // metry na jednostkę kafla 14 na tej szerokości
        double mNaKafel = DrogaPrzed.C * Math.cos(Math.toRadians(lat)) / (1 << DrogaPrzed.Z);
        String naj = null;
        double najD = 80;
        for (MapaOffline.Mvt.Cecha f : cechy) {
            if (!"transportation_name".equals(f.warstwa) || f.typ != 2 || f.nazwa == null || f.nazwa.isEmpty()) continue;
            int[] g = f.geom;
            int x = 0, y = 0, i = 0;
            double px = Double.NaN, py = Double.NaN;
            while (i < g.length) {
                int cmd = g[i] & 7, cnt = g[i] >>> 3;
                i++;
                if (cmd == 1 || cmd == 2) {
                    for (int k = 0; k < cnt && i + 1 < g.length; k++) {
                        x += (g[i] >>> 1) ^ -(g[i] & 1); i++;
                        y += (g[i] >>> 1) ^ -(g[i] & 1); i++;
                        double qx = x / (double) f.extent, qy = y / (double) f.extent;
                        if (cmd == 2 && !Double.isNaN(px)) {
                            double dm = odcinek(ux, uy, px, py, qx, qy) * mNaKafel;
                            if (dm < najD) { najD = dm; naj = f.nazwa; }
                        }
                        px = qx; py = qy;
                    }
                } else if (cmd != 7) break;
            }
        }
        return naj;
    }

    private static double odcinek(double x, double y, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy;
        double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l));
        double cx = ax + t * dx - x, cy = ay + t * dy - y;
        return Math.sqrt(cx * cx + cy * cy);
    }

    // ================================================================== zapis
    private static File plik(Context c) { return new File(c.getFilesDir(), "kilometrowka.json"); }

    static synchronized List<Trasa> wszystkie(Context c) {
        List<Trasa> w = new ArrayList<>();
        try {
            File f = plik(c);
            if (!f.exists()) return w;
            JSONArray a = new JSONArray(new String(czytaj(f), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Trasa t = new Trasa();
                t.start = o.getLong("s"); t.koniec = o.optLong("k", t.start);
                t.sLat = o.optDouble("sa", Double.NaN); t.sLon = o.optDouble("so", Double.NaN);
                t.kLat = o.optDouble("ka", Double.NaN); t.kLon = o.optDouble("ko", Double.NaN);
                t.km = o.optDouble("km", 0);
                t.skad = o.optString("z", ""); t.dokad = o.optString("d", ""); t.cel = o.optString("c", ""); t.jak = o.optString("j", "");
                w.add(t);
            }
        } catch (Throwable ignored) { }
        return w;
    }

    static synchronized void zapisz(Context c, List<Trasa> w) {
        try {
            JSONArray a = new JSONArray();
            for (Trasa t : w) {
                JSONObject o = new JSONObject().put("s", t.start).put("k", t.koniec).put("km", t.km)
                        .put("z", t.skad).put("d", t.dokad).put("c", t.cel).put("j", t.jak);
                if (!Double.isNaN(t.sLat)) o.put("sa", t.sLat).put("so", t.sLon);
                if (!Double.isNaN(t.kLat)) o.put("ka", t.kLat).put("ko", t.kLon);
                a.put(o);
            }
            File f = plik(c), tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(a.toString().getBytes(StandardCharsets.UTF_8)); }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        } catch (Throwable ignored) { }
    }

    /** Zmiana opisu jednej trasy (cel, skąd, dokąd) – z Ustawień. */
    static void zmien(Context c, long start, String pole, String wartosc) {
        List<Trasa> w = wszystkie(c);
        for (Trasa t : w) if (t.start == start) {
            if ("cel".equals(pole)) t.cel = wartosc; else if ("skad".equals(pole)) t.skad = wartosc; else if ("dokad".equals(pole)) t.dokad = wartosc;
        }
        zapisz(c, w);
        zmiana();
    }

    static void usun(Context c, long start) {
        List<Trasa> w = wszystkie(c);
        for (int i = w.size() - 1; i >= 0; i--) if (w.get(i).start == start) w.remove(i);
        zapisz(c, w);
        zmiana();
    }

    /** Trasy jednego miesiąca (mies 1–12), od najstarszej. */
    static List<Trasa> miesiac(Context c, int rok, int mies) {
        List<Trasa> w = new ArrayList<>();
        Calendar k = Calendar.getInstance();
        for (Trasa t : wszystkie(c)) {
            k.setTimeInMillis(t.start);
            if (k.get(Calendar.YEAR) == rok && k.get(Calendar.MONTH) + 1 == mies) w.add(t);
        }
        java.util.Collections.sort(w, (a, b) -> Long.compare(a.start, b.start));
        return w;
    }

    static double suma(List<Trasa> w) { double s = 0; for (Trasa t : w) s += t.km; return Math.round(s * 10) / 10.0; }

    static int dni(List<Trasa> w) {
        java.util.Set<String> d = new java.util.HashSet<>();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        for (Trasa t : w) d.add(f.format(new java.util.Date(t.start)));
        return d.size();
    }

    // ================================================================== na telefon
    /** Dane miesiąca w krótkim JSON-ie (współrzędne ×1e5, km ×10, czasy w sekundach – koniec jako różnica). */
    static String eksport(Context c, int rok, int mies) {
        try {
            SharedPreferences pr = p(c);
            JSONObject j = new JSONObject().put("v", 1).put("m", String.format(Locale.ROOT, "%04d-%02d", rok, mies))
                    .put("nr", pr.getString("kil_nr", "")).put("kier", pr.getString("kil_kier", ""));
            if (pr.contains("kil_licznik")) j.put("lic", new JSONArray().put(pr.getLong("kil_licznik", 0)).put(pr.getLong("kil_licznik_t", 0) / 1000));
            JSONArray a = new JSONArray();
            for (Trasa t : miesiac(c, rok, mies)) {
                JSONArray r = new JSONArray().put(t.start / 1000).put((t.koniec - t.start) / 1000)
                        .put(Double.isNaN(t.sLat) ? 0 : Math.round(t.sLat * 1e5)).put(Double.isNaN(t.sLon) ? 0 : Math.round(t.sLon * 1e5))
                        .put(Double.isNaN(t.kLat) ? 0 : Math.round(t.kLat * 1e5)).put(Double.isNaN(t.kLon) ? 0 : Math.round(t.kLon * 1e5))
                        .put(Math.round(t.km * 10)).put(t.skad).put(t.dokad).put(t.cel);
                a.put(r);
            }
            j.put("t", a);
            return j.toString();
        } catch (Throwable e) { return "{}"; }
    }

    /**
     * Adresy do kodów QR: ADRES#km=<zestaw>.<nr>.<ile>.<kawałek>. Dane: deflate (bez nagłówka) + base64url, pocięte na KAWALEK znaków.
     * Telefon składa kawałki z jednego zestawu w dowolnej kolejności.
     */
    static List<String> kody(String json) {
        List<String> w = new ArrayList<>();
        byte[] we = json.getBytes(StandardCharsets.UTF_8);
        Deflater def = new Deflater(9, true);
        def.setInput(we);
        def.finish();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!def.finished()) { int n = def.deflate(buf); o.write(buf, 0, n); }
        def.end();
        String b = Base64.encodeToString(o.toByteArray(), Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        String zestaw = Integer.toString((int) ((System.currentTimeMillis() / 1000) % 1679616), 36);
        int ile = Math.max(1, (b.length() + KAWALEK - 1) / KAWALEK);
        for (int i = 0; i < ile; i++)
            w.add(ADRES + "#km=" + zestaw + "." + (i + 1) + "." + ile + "." + b.substring(i * KAWALEK, Math.min(b.length(), (i + 1) * KAWALEK)));
        return w;
    }

    private static byte[] czytaj(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }
}
